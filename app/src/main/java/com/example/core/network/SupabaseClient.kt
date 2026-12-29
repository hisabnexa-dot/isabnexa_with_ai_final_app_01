package com.example.core.network

import android.util.Base64
import com.example.core.config.PreferencesManager
import com.example.core.config.SupabaseConfig
import com.example.core.model.AuthRefreshRequest
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Authenticator
import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

class SupabaseClient(private val prefs: PreferencesManager) {

    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val refreshMutex = Mutex()

    // Keep idle REST sockets shorter than Cloudflare/Supabase/mobile NAT timeouts so dead sockets aren't reused
    private val sharedConnectionPool = ConnectionPool(6, 10, TimeUnit.SECONDS)

    // Auth endpoints (login, signup, token refresh) ALWAYS use fresh HTTP/1.1 sockets with zero stale reuse
    private val authConnectionPool = ConnectionPool(0, 1, TimeUnit.SECONDS)

    // Cap parallel bursts against Supabase to prevent server-side resets during full syncs
    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 12
        maxRequestsPerHost = 6
    }

    private val authDispatcher = Dispatcher().apply {
        maxRequests = 4
        maxRequestsPerHost = 2
    }

    fun resetAuthConnectionPool() {
        runCatching { authConnectionPool.evictAll() }
    }

    fun resetConnectionPool() {
        runCatching { sharedConnectionPool.evictAll() }
        runCatching { authConnectionPool.evictAll() }
    }

    private fun responseCount(response: Response): Int {
        var result = 1
        var prior = response.priorResponse
        while (prior != null) {
            result++
            prior = prior.priorResponse
        }
        return result
    }

    fun extractJwtUserId(jwt: String): String {
        if (jwt.isBlank()) return ""
        return try {
            val parts = jwt.split(".")
            if (parts.size < 2) return ""
            val payloadBytes = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            JSONObject(String(payloadBytes, Charsets.UTF_8)).optString("sub").trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun isJwtExpiringSoon(jwt: String): Boolean {
        if (jwt.isBlank()) return true
        return try {
            val parts = jwt.split(".")
            if (parts.size < 2) return false
            val payloadBytes = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val exp = JSONObject(String(payloadBytes, Charsets.UTF_8)).optLong("exp", 0L)
            if (exp <= 0L) false else (System.currentTimeMillis() / 1000L) >= (exp - 120L)
        } catch (_: Exception) {
            false
        }
    }

    fun isAccessTokenUsableForUser(jwt: String, expectedUserId: String): Boolean {
        if (jwt.isBlank() || expectedUserId.isBlank()) return false
        val sub = extractJwtUserId(jwt)
        if (sub.isNotBlank() && sub != expectedUserId) return false
        return !isJwtExpiringSoon(jwt)
    }

    suspend fun ensureValidAccessToken(forceRefresh: Boolean = false, failedToken: String? = null): Boolean {
        if (!SupabaseConfig.isConfigured) return false
        return refreshMutex.withLock {
            val current = prefs.current()
            val startUid = current.userId
            if (startUid.isBlank()) return@withLock false
            if (failedToken != null && current.accessToken.isNotBlank() && current.accessToken != failedToken) {
                val curSub = extractJwtUserId(current.accessToken)
                return@withLock curSub.isBlank() || curSub == startUid
            }
            val tokenSub = extractJwtUserId(current.accessToken)
            val tokenMatchesUser = tokenSub.isBlank() || tokenSub == startUid
            if (!forceRefresh && tokenMatchesUser && current.accessToken.isNotBlank() && !isJwtExpiringSoon(current.accessToken)) {
                return@withLock true
            }
            val refreshTok = current.refreshToken.ifBlank {
                current.savedAccounts.firstOrNull { it.userId == startUid }?.refreshToken.orEmpty()
            }
            if (refreshTok.isBlank()) {
                return@withLock tokenMatchesUser && current.accessToken.isNotBlank()
            }
            return@withLock try {
                val resp = anonAuthApi.refreshToken(AuthRefreshRequest(refreshTok))
                val body = resp.body()
                val newAccess = body?.accessToken
                if (resp.isSuccessful && !newAccess.isNullOrBlank()) {
                    val newRefresh = body.refreshToken?.takeIf { it.isNotBlank() } ?: refreshTok
                    val newSub = extractJwtUserId(newAccess)
                    val uid = body.user?.id?.takeIf { it.isNotBlank() } ?: newSub.ifBlank { startUid }
                    // Guard against cross-account overwrite if the user switched shops mid-refresh
                    if (newSub.isNotBlank() && newSub != startUid) {
                        prefs.updateSavedAccountTokens(uid, "", newAccess, newRefresh)
                        return@withLock false
                    }
                    val latest = prefs.current()
                    if (latest.userId == startUid) {
                        prefs.saveSession(newAccess, newRefresh, startUid, latest.phone.ifBlank { current.phone })
                        true
                    } else {
                        // Still preserve the rotated token in savedAccounts so single-use refresh token is never lost
                        prefs.updateSavedAccountTokens(startUid, current.phone, newAccess, newRefresh)
                        false
                    }
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun isSafeToRetryRequest(request: Request): Boolean {
        val method = request.method.uppercase()
        if (method in setOf("GET", "HEAD", "PATCH", "PUT", "DELETE", "OPTIONS")) {
            return true
        }
        val path = request.url.encodedPath
        if (path.contains("/rest/v1/profiles") &&
            request.header("Prefer").orEmpty().contains("resolution=merge-duplicates", ignoreCase = true)
        ) {
            return true
        }
        return path.contains("/auth/v1/token") ||
            path.contains("/rest/v1/rpc/get_") ||
            path.contains("/rest/v1/rpc/check_") ||
            path.contains("/rest/v1/rpc/is_") ||
            path.contains("/rest/v1/rpc/admin_get_") ||
            path.contains("/rest/v1/rpc/reconcile_")
    }

    private fun isGuaranteedUnsentIoError(e: IOException): Boolean {
        var cur: Throwable? = e
        while (cur != null) {
            if (cur is ConnectException ||
                cur is UnknownHostException ||
                cur is NoRouteToHostException ||
                cur is SSLHandshakeException
            ) {
                return true
            }
            val simpleName = cur.javaClass.simpleName
            val msg = cur.message.orEmpty().lowercase()
            if (simpleName == "ConnectionShutdownException" ||
                (simpleName == "StreamResetException" && msg.contains("refused_stream")) ||
                msg.contains("broken pipe") ||
                msg.contains("epipe")
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    private fun isRetryableConnectionError(e: IOException): Boolean {
        var cur: Throwable? = e
        while (cur != null) {
            if (cur is ConnectException ||
                cur is UnknownHostException ||
                cur is NoRouteToHostException ||
                cur is SSLHandshakeException ||
                cur is SocketException ||
                cur is EOFException ||
                cur is ProtocolException ||
                cur is SocketTimeoutException
            ) {
                return true
            }
            val simpleName = cur.javaClass.simpleName
            if (simpleName == "StreamResetException" || simpleName == "ConnectionShutdownException") {
                return true
            }
            val msg = cur.message.orEmpty().lowercase()
            if (cur is SSLException && (
                    msg.contains("reset") ||
                        msg.contains("closed") ||
                        msg.contains("broken") ||
                        msg.contains("abort") ||
                        msg.contains("eof") ||
                        msg.contains("pipe")
                    )
            ) {
                return true
            }
            if (msg.contains("connection reset") ||
                msg.contains("broken pipe") ||
                msg.contains("econnreset") ||
                msg.contains("epipe") ||
                msg.contains("unexpected end of stream") ||
                msg.contains("stream was reset") ||
                msg.contains("software caused connection abort") ||
                msg.contains("connection closed")
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    private fun isRetryableHttpStatus(code: Int): Boolean = code in setOf(502, 503, 504, 520, 522, 524)

    private fun createTransientRetryInterceptor(
        alwaysFreshSocket: Boolean,
        evictPool: () -> Unit
    ): Interceptor = Interceptor { chain ->
        val original = chain.request()
        val safeMethod = isSafeToRetryRequest(original)
        val maxRetries = 3
        val backoffsMs = longArrayOf(300L, 700L, 1400L)

        var attempt = 0
        var forceFreshSocket = alwaysFreshSocket
        var lastError: IOException? = null

        while (attempt <= maxRetries) {
            val req = if (forceFreshSocket) {
                original.newBuilder().header("Connection", "close").build()
            } else {
                original
            }
            try {
                val response = chain.proceed(req)
                if (safeMethod && isRetryableHttpStatus(response.code) && attempt < maxRetries) {
                    response.close()
                    evictPool()
                    val delayMs = backoffsMs[attempt.coerceAtMost(backoffsMs.lastIndex)]
                    attempt++
                    forceFreshSocket = true
                    try {
                        Thread.sleep(delayMs)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw IOException("Request interrupted during retry")
                    }
                    continue
                }
                return@Interceptor response
            } catch (e: IOException) {
                lastError = e
                val retryableIo = isRetryableConnectionError(e)
                val canRetry = retryableIo && (safeMethod || isGuaranteedUnsentIoError(e)) && attempt < maxRetries
                if (retryableIo) {
                    // Always evict dead pooled sockets so subsequent requests open a healthy connection
                    evictPool()
                }
                if (!canRetry) {
                    throw e
                }
                val delayMs = backoffsMs[attempt.coerceAtMost(backoffsMs.lastIndex)]
                attempt++
                forceFreshSocket = true
                try {
                    Thread.sleep(delayMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw e
                }
            }
        }
        throw lastError ?: IOException("Request failed after retries")
    }

    private val restRetryInterceptor = createTransientRetryInterceptor(
        alwaysFreshSocket = false,
        evictPool = { runCatching { sharedConnectionPool.evictAll() } }
    )

    private val authRetryInterceptor = createTransientRetryInterceptor(
        alwaysFreshSocket = true,
        evictPool = { runCatching { authConnectionPool.evictAll() } }
    )

    private val authHeaderInterceptor = Interceptor { chain ->
        val original = chain.request()
        val token = (prefs.peekAccessToken() ?: runBlocking { prefs.current().accessToken }).trim()
        val builder = original.newBuilder()
            .removeHeader("Cookie")
            .header("apikey", SupabaseConfig.anonKey)
        if (original.method.equals("GET", ignoreCase = true) ||
            original.url.encodedPath.contains("/rest/v1/rpc/get_")
        ) {
            builder.header("Cache-Control", "no-cache, no-store, must-revalidate")
            builder.header("Pragma", "no-cache")
        }
        if (original.header("Content-Type") == null) {
            builder.header("Content-Type", "application/json")
        }
        val isTokenSafe = token.isNotBlank() && token.length <= 6000 && token.none { it.isWhitespace() }
        if (isTokenSafe) {
            builder.header("Authorization", "Bearer $token")
        } else {
            if (token.length > 6000) {
                android.util.Log.w("SupabaseClient", "Ignoring oversized access token (${token.length} chars) to prevent Cloudflare 400")
            }
            if (SupabaseConfig.anonKey.isNotBlank()) {
                builder.header("Authorization", "Bearer ${SupabaseConfig.anonKey}")
            }
        }
        chain.proceed(builder.build())
    }

    private val tokenAuthenticator = Authenticator { _, response ->
        val path = response.request.url.encodedPath
        if (path.contains("/auth/v1/token") || path.contains("/auth/v1/signup") || path.contains("/auth/v1/logout")) {
            return@Authenticator null
        }
        if (responseCount(response) >= 2) {
            return@Authenticator null
        }
        val failedToken = response.request.header("Authorization")
            ?.removePrefix("Bearer ")
            ?.trim()
            ?.takeIf { it.isNotBlank() && it != SupabaseConfig.anonKey }
            ?: return@Authenticator null

        val refreshed = runBlocking {
            ensureValidAccessToken(forceRefresh = true, failedToken = failedToken)
        }
        if (!refreshed) return@Authenticator null
        val updatedToken = runBlocking { prefs.current().accessToken }
        if (updatedToken.isBlank()) return@Authenticator null

        response.request.newBuilder()
            .header("Authorization", "Bearer $updatedToken")
            .build()
    }

    private val nonNullStringKeys = setOf(
        "category_name", "name", "description", "sku", "barcode", "qr_code",
        "unit", "status", "note", "notes", "email", "address", "phone",
        "company_name", "reference_note", "reason", "rejection_reason",
        "customer_name", "customer_phone", "supplier_name", "supplier_phone",
        "business_name", "business_address", "business_phone", "product_name",
        "party_name", "receipt_number", "staff_name", "staff_phone",
        "sender_number", "transaction_id", "title", "message", "category"
    )

    private val nonNullInvoiceNumberKeys = setOf(
        "quantity", "unit_price", "discount", "line_total",
        "subtotal", "discount_total", "vat_amount", "grand_total",
        "paid_amount", "due_amount"
    )

    private val webColorFieldKeys = listOf(
        "color", "colors", "colour", "colours",
        "product_color", "product_colors", "variant_color", "variant_colors",
        "available_colors", "color_name", "colour_name", "color_label", "color_options",
        "selected_color", "chosen_color", "sale_color", "sold_color", "shade", "finish"
    )
    private val webColorStockFieldKeys = listOf(
        "color_stock", "colorStock", "colour_stock", "colours_stock", "color_stocks",
        "color_quantities", "color_breakdown", "stock_by_color", "colors_stock", "variant_stock",
        "color_stock_map", "colorStockMap", "color_variants", "color_stock_list",
        "variant_quantities", "color_counts", "stock_details", "color_stock_details",
        "color_wise_stock", "color_qty", "color_qty_map", "stock_map", "stock_breakdown",
        "color_stock_json", "color_info", "stock_colors", "color_distribution",
        "selected_colors", "sold_colors", "qty_by_color", "variants_stock", "color_stock_qty",
        "variant_stock_map", "color_wise_qty"
    )
    private val webRamFieldKeys = listOf("ram", "ram_gb", "memory", "product_ram")
    private val webRomFieldKeys = listOf("rom", "rom_gb", "storage", "internal_storage", "storage_gb", "product_rom")
    private val webBrandFieldKeys = listOf("brand", "brand_name", "company", "manufacturer")
    private val webModelFieldKeys = listOf("model", "model_name")
    private val webImeiFieldKeys = listOf("imei", "emei", "imei_number", "imei_numbers", "serial", "serial_number")
    private val webNestedSpecKeys = listOf(
        "metadata", "attributes", "specs", "specifications", "details_json", "meta", "extra", "details",
        "variant", "variation", "product_variation", "extra_info", "custom_fields", "custom_data",
        "data", "payload", "config", "properties", "options", "product_details", "product_meta",
        "stock_info", "stock_data", "inventory", "variants_data", "color_data", "color_details"
    )
    private val webArrayColorStockKeys = listOf(
        "colors", "color_options", "available_colors", "variants", "options",
        "product_variants", "variants_json", "color_stocks", "color_stock_list",
        "stock_variants", "product_colors", "product_options", "items", "entries",
        "color_entries", "variant_list", "skus", "imeis", "imei_list", "units"
    )

    private fun parseQtyInt(raw: Any?): Int? {
        return when (raw) {
            is Number -> raw.toDouble().toInt().takeIf { it >= 0 }
            is String -> {
                val norm = com.example.core.util.ProductSpecUtils.normalizeBengaliDigits(raw.trim())
                Regex("(-?\\d+(?:\\.\\d+)?)").find(norm)?.groupValues?.get(1)?.toDoubleOrNull()?.toInt()?.takeIf { it >= 0 }
            }
            else -> null
        }
    }

    private fun extractColorStockFromJsonAny(raw: Any?): Map<String, Int> {
        val result = linkedMapOf<String, Int>()
        when (raw) {
            null, JSONObject.NULL -> return emptyMap()
            is String -> {
                val t = raw.trim()
                when {
                    t.startsWith("{") && t.endsWith("}") ->
                        runCatching { JSONObject(t) }.getOrNull()?.let { result.putAll(extractColorStockFromJsonAny(it)) }
                    t.startsWith("[") && t.endsWith("]") ->
                        runCatching { JSONArray(t) }.getOrNull()?.let { result.putAll(extractColorStockFromJsonAny(it)) }
                    else -> result.putAll(
                        com.example.core.util.ProductSpecUtils.parseColorStock(t)
                            .filterKeys { com.example.core.util.ProductSpecUtils.isPlausibleColorStockKey(it) }
                    )
                }
            }
            is JSONObject -> {
                val keys = raw.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim()
                    if (k.isBlank()) continue
                    val value = raw.opt(k)
                    when (value) {
                        is Number -> {
                            val qty = value.toDouble().toInt().takeIf { it >= 0 }
                            if (qty != null && com.example.core.util.ProductSpecUtils.isPlausibleColorStockKey(k)) {
                                result[k] = qty
                            }
                        }
                        is String -> {
                            val t = value.trim()
                            if ((t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]"))) {
                                result.putAll(extractColorStockFromJsonAny(t))
                            } else {
                                val qty = parseQtyInt(t)
                                if (qty != null && com.example.core.util.ProductSpecUtils.isPlausibleColorStockKey(k)) {
                                    result[k] = qty
                                }
                            }
                        }
                        is JSONArray -> result.putAll(extractColorStockFromJsonAny(value))
                        is JSONObject -> {
                            val nQty = listOf(
                                "stock_quantity", "stock", "quantity", "qty", "count", "pcs", "available",
                                "stock_count", "available_qty", "available_stock", "remaining_stock",
                                "in_stock", "on_hand", "quantity_on_hand", "current_stock", "qty_on_hand",
                                "balance", "units", "pieces", "total_qty"
                            ).firstNotNullOfOrNull { qk -> parseQtyInt(value.opt(qk)) }
                            if (nQty != null && com.example.core.util.ProductSpecUtils.isPlausibleColorStockKey(k)) {
                                result[k] = nQty
                            } else {
                                result.putAll(extractColorStockFromJsonAny(value))
                            }
                        }
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until raw.length()) {
                    val elem = raw.opt(i)
                    when (elem) {
                        is JSONObject -> {
                            val nestedAttr = elem.optJSONObject("attributes")
                                ?: elem.optJSONObject("metadata")
                                ?: elem.optJSONObject("specs")
                            val cName = listOf(
                                "color", "colour", "product_color", "variant_color", "color_name",
                                "colour_name", "color_label", "variant_name", "variant", "shade",
                                "finish", "name", "label", "title"
                            ).firstNotNullOfOrNull { ck ->
                                elem.optString(ck).trim().takeIf { it.isNotBlank() && !it.equals("null", true) }
                                    ?: nestedAttr?.optString(ck)?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", true) }
                            }
                            val cQty = listOf(
                                "stock_quantity", "stock", "quantity", "qty", "count", "pcs", "available",
                                "stock_count", "available_qty", "available_stock", "remaining_stock",
                                "in_stock", "on_hand", "quantity_on_hand", "current_stock", "qty_on_hand",
                                "balance", "units", "pieces", "total_qty", "quantity_delta", "delta"
                            ).firstNotNullOfOrNull { qk ->
                                parseQtyInt(elem.opt(qk)) ?: nestedAttr?.let { parseQtyInt(it.opt(qk)) }
                            } ?: when (val valRaw = elem.opt("value")) {
                                is Number -> valRaw.toDouble().toInt().takeIf { it >= 0 }
                                is String -> parseQtyInt(valRaw)
                                else -> null
                            }
                            val statusLow = elem.optString("status").trim().lowercase()
                            val isSoldOut = elem.optBoolean("is_sold", false) ||
                                elem.optBoolean("sold", false) ||
                                statusLow in setOf("sold", "returned", "deleted", "inactive", "damaged")
                            val hasUnitSerial = webImeiFieldKeys.any { sk ->
                                val sv = elem.optString(sk).trim()
                                sv.isNotBlank() && !sv.equals("null", true)
                            }
                            if (!cName.isNullOrBlank() && cQty != null &&
                                com.example.core.util.ProductSpecUtils.isPlausibleColorStockKey(cName)
                            ) {
                                result[cName] = (result[cName] ?: 0) + kotlin.math.abs(cQty)
                            } else if (!cName.isNullOrBlank() && cQty == null && hasUnitSerial && !isSoldOut &&
                                com.example.core.util.ProductSpecUtils.isPlausibleColorStockKey(cName)
                            ) {
                                result[cName] = (result[cName] ?: 0) + 1
                            }
                        }
                        is String -> {
                            result.putAll(
                                com.example.core.util.ProductSpecUtils.parseColorStock(elem)
                                    .filterKeys { com.example.core.util.ProductSpecUtils.isPlausibleColorStockKey(it) }
                            )
                        }
                    }
                }
            }
        }
        return result
    }

    private fun extractWebColorStockFromObject(obj: JSONObject, depth: Int = 0): Map<String, Int> {
        if (depth > 3) return emptyMap()
        val merged = linkedMapOf<String, Int>()
        // 1. Direct color_stock / colorStock keys
        for (k in webColorStockFieldKeys) {
            if (obj.has(k)) {
                merged.putAll(extractColorStockFromJsonAny(obj.opt(k)))
            }
        }
        // 2. colors / color_options / product_variants / imeis / units arrays containing per-color qty
        for (k in webArrayColorStockKeys) {
            val raw = obj.opt(k) ?: continue
            if (raw is JSONArray || (raw is String && raw.trim().startsWith("["))) {
                merged.putAll(extractColorStockFromJsonAny(raw))
            }
        }
        // 3. Nested metadata / attributes / specs / details_json / data / inventory (bounded recursion)
        for (containerKey in webNestedSpecKeys) {
            val rawContainer = obj.opt(containerKey) ?: continue
            val nestedObj = when (rawContainer) {
                is JSONObject -> rawContainer
                is String -> {
                    val t = rawContainer.trim()
                    if (t.startsWith("{") && t.endsWith("}")) runCatching { JSONObject(t) }.getOrNull() else null
                }
                else -> null
            } ?: continue
            extractWebColorStockFromObject(nestedObj, depth + 1).forEach { (c, q) ->
                if (merged.keys.none { it.equals(c, true) } && q >= 0) merged[c] = q
            }
            extractColorStockFromJsonAny(nestedObj).forEach { (c, q) ->
                if (merged.keys.none { it.equals(c, true) } && q >= 0) merged[c] = q
            }
        }
        // 4. Dynamic fallback: catch any custom web key like color_stocks, variant_stock_map, color_qty_list, etc.
        scanDynamicColorStockKeys(obj, merged)
        return merged
    }

    private fun scanDynamicColorStockKeys(obj: JSONObject, out: MutableMap<String, Int>) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val low = k.trim().lowercase()
            val looksColor = low.contains("color") || low.contains("colour") || low.contains("variant") ||
                low.contains("shade") || low.contains("swatch")
            val looksStock = low.contains("stock") || low.contains("qty") || low.contains("quant") ||
                low.contains("count") || low.contains("map") || low.contains("break") ||
                low.contains("detail") || low.contains("info") || low.contains("list") ||
                low.contains("option") || low.contains("available") || low.contains("swatch")
            if (looksColor && looksStock) {
                val extracted = extractColorStockFromJsonAny(obj.opt(k))
                extracted.forEach { (c, q) ->
                    if (!out.containsKey(c) && q >= 0) out[c] = q
                }
            }
        }
    }

    private fun extractWebFieldValue(raw: Any?, nestedKeys: List<String> = webColorFieldKeys): String {
        return when (raw) {
            null, JSONObject.NULL -> ""
            is String -> raw.trim().takeUnless { it.equals("null", ignoreCase = true) || it == "[]" || it == "{}" }.orEmpty()
            is Number -> raw.toString().trim()
            is JSONArray -> buildList {
                for (i in 0 until raw.length()) {
                    val v = extractWebFieldValue(raw.opt(i), nestedKeys)
                    if (v.isNotBlank()) add(v)
                }
            }.distinctBy { it.lowercase() }.joinToString(", ")
            is JSONObject -> {
                nestedKeys.firstNotNullOfOrNull { k ->
                    extractWebFieldValue(raw.opt(k), nestedKeys).takeIf { it.isNotBlank() }
                } ?: extractWebFieldValue(raw.opt("name"), nestedKeys)
                    .ifBlank { extractWebFieldValue(raw.opt("value"), nestedKeys) }
                    .ifBlank { extractWebFieldValue(raw.opt("label"), nestedKeys) }
            }
            else -> ""
        }
    }

    private fun extractWebFieldFromObject(obj: JSONObject, keys: List<String>, checkVariants: Boolean): String {
        // 1. Direct top-level keys
        val direct = keys.asSequence()
            .map { extractWebFieldValue(obj.opt(it), keys) }
            .firstOrNull { it.isNotBlank() }
        if (!direct.isNullOrBlank()) return direct

        // 2. Nested JSON objects (or JSON-stringified objects) like metadata / attributes / specs
        for (containerKey in webNestedSpecKeys) {
            val rawContainer = obj.opt(containerKey) ?: continue
            val nestedObj = when (rawContainer) {
                is JSONObject -> rawContainer
                is String -> {
                    val t = rawContainer.trim()
                    if (t.startsWith("{") && t.endsWith("}")) runCatching { JSONObject(t) }.getOrNull() else null
                }
                else -> null
            } ?: continue
            val found = keys.asSequence()
                .map { extractWebFieldValue(nestedObj.opt(it), keys) }
                .firstOrNull { it.isNotBlank() }
            if (!found.isNullOrBlank()) return found
        }

        // 3. Variants array (e.g. [{color: "Black", ram: "6GB", rom: "128GB"}, ...])
        if (checkVariants) {
            val variantsRaw = obj.opt("variants")
            val variantsArr = when (variantsRaw) {
                is JSONArray -> variantsRaw
                is String -> {
                    val t = variantsRaw.trim()
                    if (t.startsWith("[") && t.endsWith("]")) runCatching { JSONArray(t) }.getOrNull() else null
                }
                else -> null
            }
            if (variantsArr != null) {
                val vals = buildList {
                    for (i in 0 until variantsArr.length()) {
                        val item = variantsArr.optJSONObject(i) ?: continue
                        val v = keys.asSequence()
                            .map { extractWebFieldValue(item.opt(it), keys) }
                            .firstOrNull { it.isNotBlank() }
                        if (!v.isNullOrBlank()) add(v)
                    }
                }.distinctBy { it.lowercase() }
                if (vals.isNotEmpty()) return vals.joinToString(", ")
            }
        }
        return ""
    }

    private fun descHasNonEmptyKey(desc: String, keyRegex: String): Boolean {
        val m = Regex("(?:^|[|\\n•;])\\s*(?:$keyRegex)\\s*[:=]\\s*([^|\\n•;]+)", RegexOption.IGNORE_CASE).find(desc)
        val v = m?.groupValues?.getOrNull(1)?.trim().orEmpty()
        return v.isNotBlank() && v != "{}" && v != "[]" && !v.equals("null", ignoreCase = true) && v != "-"
    }

    private fun normalizeWebProductColor(obj: JSONObject, targetTextKey: String = "description") {
        val currentDesc = obj.optString(targetTextKey).trim()
        val isJsonDesc = currentDesc.startsWith("{") && currentDesc.endsWith("}")
        val extractedColorStock = linkedMapOf<String, Int>()
        extractedColorStock.putAll(extractWebColorStockFromObject(obj))
        // Also extract color stock if description/note is raw JSON OR contains an embedded JSON block
        if (isJsonDesc) {
            runCatching { JSONObject(currentDesc) }.getOrNull()?.let { descJson ->
                extractWebColorStockFromObject(descJson).forEach { (c, q) ->
                    if (extractedColorStock.keys.none { it.equals(c, true) }) extractedColorStock[c] = q
                }
            }
        } else if (currentDesc.contains("{") && currentDesc.contains("}")) {
            Regex("\\{[^{}]{3,400}\\}").findAll(currentDesc).forEach { m ->
                runCatching { JSONObject(m.value) }.getOrNull()?.let { frag ->
                    extractColorStockFromJsonAny(frag).forEach { (c, q) ->
                        if (extractedColorStock.keys.none { it.equals(c, true) }) extractedColorStock[c] = q
                    }
                }
            }
        }
        val existingParsedSpec = com.example.core.util.ProductSpecUtils.parseSpec(currentDesc)

        // Merge extractedColorStock with any existing parsed colorStock (do not drop partial maps)
        val mergedColorStock = linkedMapOf<String, Int>().apply {
            putAll(existingParsedSpec.colorStock)
            extractedColorStock.forEach { (c, q) ->
                val existingKey = keys.firstOrNull { it.equals(c, ignoreCase = true) }
                if (existingKey == null) put(c, q)
            }
        }
        val colorStockChanged = mergedColorStock.size > existingParsedSpec.colorStock.size ||
            (existingParsedSpec.colorStock.isEmpty() && mergedColorStock.isNotEmpty())

        val color = existingParsedSpec.color.ifBlank {
            extractWebFieldFromObject(obj, webColorFieldKeys, checkVariants = true)
                .ifBlank { mergedColorStock.keys.joinToString(", ") }
        }
        val ram = existingParsedSpec.ram.ifBlank {
            extractWebFieldFromObject(obj, webRamFieldKeys, checkVariants = true)
        }
        val rom = existingParsedSpec.rom.ifBlank {
            extractWebFieldFromObject(obj, webRomFieldKeys, checkVariants = true)
        }
        val brand = existingParsedSpec.brand.ifBlank {
            extractWebFieldFromObject(obj, webBrandFieldKeys, checkVariants = false)
        }
        val model = existingParsedSpec.model.ifBlank {
            extractWebFieldFromObject(obj, webModelFieldKeys, checkVariants = false)
        }

        // Never append pipe text onto raw JSON descriptions (that would break JSON parsing)
        if (isJsonDesc && (colorStockChanged ||
                (existingParsedSpec.color.isBlank() && color.isNotBlank()) ||
                (existingParsedSpec.ram.isBlank() && ram.isNotBlank()) ||
                (existingParsedSpec.rom.isBlank() && rom.isNotBlank()) ||
                (existingParsedSpec.brand.isBlank() && brand.isNotBlank()) ||
                (existingParsedSpec.model.isBlank() && model.isNotBlank()))
        ) {
            obj.put(
                targetTextKey,
                com.example.core.util.ProductSpecUtils.encodeDescription(
                    brand = brand,
                    model = model,
                    color = color,
                    ram = ram,
                    rom = rom,
                    details = existingParsedSpec.details,
                    date = existingParsedSpec.date,
                    imei = existingParsedSpec.imei,
                    colorStock = mergedColorStock,
                    includeRamRom = ram.isNotBlank() || rom.isNotBlank()
                )
            )
            return
        }

        val partsToAppend = mutableListOf<String>()
        if (existingParsedSpec.color.isBlank() && color.isNotBlank()) {
            partsToAppend.add("Color: $color")
        }
        if (colorStockChanged) {
            val encoded = com.example.core.util.ProductSpecUtils.encodeColorStock(mergedColorStock)
            if (encoded.isNotBlank()) partsToAppend.add("ColorStock: $encoded")
        }
        if (!descHasNonEmptyKey(currentDesc, "ram|র‍্যাম|র্যাম") && ram.isNotBlank()) {
            partsToAppend.add("RAM: $ram")
        }
        if (!descHasNonEmptyKey(currentDesc, "rom|storage|internal_storage|রম|স্টোরেজ") && rom.isNotBlank()) {
            partsToAppend.add("ROM: $rom")
        }
        if (!descHasNonEmptyKey(currentDesc, "brand|company|ব্র্যান্ড|কোম্পানি") && brand.isNotBlank()) {
            partsToAppend.add("Brand: $brand")
        }
        if (!descHasNonEmptyKey(currentDesc, "model|মডেল") && model.isNotBlank()) {
            partsToAppend.add("Model: $model")
        }

        if (partsToAppend.isNotEmpty()) {
            val baseDesc = if (colorStockChanged && currentDesc.contains("ColorStock:", ignoreCase = true)) {
                currentDesc.replace(Regex("\\s*\\|?\\s*ColorStock\\s*[:=][^|]*", RegexOption.IGNORE_CASE), "").trim()
            } else currentDesc
            val suffix = partsToAppend.joinToString(" | ")
            val nextDesc = if (baseDesc.isBlank()) suffix else "$baseDesc | $suffix"
            obj.put(targetTextKey, nextDesc)
        }
    }

    private fun pickWebItemProductName(item: JSONObject): String {
        val nameKeys = listOf(
            "product_name", "name", "title", "product_title", "item_name",
            "item_title", "custom_name", "custom_product_name", "custom_item_name",
            "display_name", "product_label", "label", "variant_name", "model_name"
        )
        fun validCandidate(raw: String?): String {
            val trimmed = raw.orEmpty().trim()
            if (trimmed.isBlank() || trimmed.equals("null", true) || trimmed.equals("undefined", true)) return ""
            return trimmed
        }
        val candidates = mutableListOf<String>()
        nameKeys.forEach { k ->
            val v = validCandidate(item.optString(k))
            if (v.isNotEmpty()) candidates += v
        }
        listOf("product", "item", "variant", "product_details", "meta", "metadata").forEach { nk ->
            val nested = item.optJSONObject(nk) ?: return@forEach
            nameKeys.forEach { k ->
                val v = validCandidate(nested.optString(k))
                if (v.isNotEmpty()) candidates += v
            }
        }
        val nonGeneric = candidates.firstOrNull { !com.example.core.util.InvoiceSyncUtils.isGenericProductName(it) }
        if (!nonGeneric.isNullOrBlank()) return nonGeneric

        // Try extracting a product name from note/description/notes
        listOf("description", "note", "notes", "item_note", "details").forEach { tk ->
            val txt = validCandidate(item.optString(tk))
            if (txt.isNotEmpty()) {
                val extracted = com.example.core.util.InvoiceSyncUtils.extractProductNameFromNote(txt)
                if (extracted.isNotBlank() && !com.example.core.util.InvoiceSyncUtils.isGenericProductName(extracted)) {
                    return extracted
                }
            }
        }
        return candidates.firstOrNull().orEmpty()
    }

    private fun enrichWebItemProductName(item: JSONObject) {
        val rawName = pickWebItemProductName(item)
        if (rawName.isBlank()) return

        val extractedColorStock = linkedMapOf<String, Int>()
        extractedColorStock.putAll(extractWebColorStockFromObject(item))

        val descText = item.optString("description").trim()
        val noteText = item.optString("note").trim()
        val notesText = item.optString("notes").trim()
        val variantText = item.optString("variant").trim()
        listOf(descText, noteText, notesText, variantText).forEach { txt ->
            if (txt.isNotBlank() && !txt.equals("null", true)) {
                val parsed = com.example.core.util.ProductSpecUtils.parseSpec(txt)
                if (parsed.colorStock.isNotEmpty()) {
                    extractedColorStock.putAll(parsed.colorStock)
                }
            }
        }

        val parsedInline = com.example.core.util.ProductSpecUtils.parseSpec(
            listOf(rawName, descText, noteText, notesText, variantText)
                .filter { it.isNotBlank() && !it.equals("null", true) }
                .joinToString(" | ")
        )
        val color = extractWebFieldFromObject(item, webColorFieldKeys, checkVariants = true)
            .ifBlank { extractedColorStock.keys.joinToString(", ") }
            .ifBlank { parsedInline.color }
        val ram = extractWebFieldFromObject(item, webRamFieldKeys, checkVariants = true)
            .ifBlank { parsedInline.ram }
        val rom = extractWebFieldFromObject(item, webRomFieldKeys, checkVariants = true)
            .ifBlank { parsedInline.rom }
        val imei = extractWebFieldFromObject(item, webImeiFieldKeys, checkVariants = true)
            .ifBlank { parsedInline.imei }

        var enrichedName = com.example.core.util.ProductSpecUtils.formatLineNameWithSpecs(
            baseName = rawName,
            color = color,
            ram = ram,
            rom = rom,
            includeRamRom = true,
            imei = imei
        )
        if (extractedColorStock.isNotEmpty() && !enrichedName.contains("ColorStock:", ignoreCase = true)) {
            val encoded = com.example.core.util.ProductSpecUtils.encodeColorStock(extractedColorStock)
            if (encoded.isNotBlank()) {
                enrichedName = "$enrichedName | ColorStock: $encoded"
            }
        }
        item.put("product_name", enrichedName)
    }

    private fun normalizeWebInvoice(obj: JSONObject) {
        val toRemove = mutableListOf<String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.opt(key)
            if (value == null || value === JSONObject.NULL) {
                if (key in nonNullInvoiceNumberKeys || key == "items_snapshot") {
                    toRemove += key
                }
            }
        }
        toRemove.forEach { obj.remove(it) }

        // Handle string-encoded items_snapshot JSON array if sent by web
        var itemsArr = obj.optJSONArray("items_snapshot")
        if (itemsArr == null) {
            val rawSnap = obj.optString("items_snapshot").trim()
            if (rawSnap.startsWith("[")) {
                itemsArr = runCatching { JSONArray(rawSnap) }.getOrNull()
                if (itemsArr != null) {
                    obj.put("items_snapshot", itemsArr)
                }
            }
        }
        if (itemsArr == null || itemsArr.length() == 0) {
            for (altKey in listOf("items", "line_items", "sale_items", "cart_items", "products")) {
                val altArr = obj.optJSONArray(altKey)
                    ?: obj.optString(altKey).trim().takeIf { it.startsWith("[") }?.let {
                        runCatching { JSONArray(it) }.getOrNull()
                    }
                if (altArr != null && altArr.length() > 0) {
                    obj.put("items_snapshot", altArr)
                    itemsArr = altArr
                    break
                }
            }
        }
        if (itemsArr == null) return
        for (i in 0 until itemsArr.length()) {
            val item = itemsArr.optJSONObject(i) ?: continue
            val itemRemove = mutableListOf<String>()
            val iKeys = item.keys()
            while (iKeys.hasNext()) {
                val k = iKeys.next()
                val v = item.opt(k)
                if ((v == null || v === JSONObject.NULL) && (k in nonNullInvoiceNumberKeys || k in nonNullStringKeys)) {
                    itemRemove += k
                }
            }
            itemRemove.forEach { item.remove(it) }
            enrichWebItemProductName(item)
        }
    }

    private fun stripNullStringFields(obj: JSONObject, path: String = "", isRoot: Boolean = true) {
        val toRemove = mutableListOf<String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.opt(key)
            when {
                value == null || value === JSONObject.NULL -> {
                    if (key in nonNullStringKeys) toRemove += key
                }
                value is JSONObject -> stripNullStringFields(value, path, isRoot = false)
                value is JSONArray -> stripNullStringFieldsInArray(value, path)
            }
        }
        toRemove.forEach { obj.remove(it) }
        if (!isRoot) return
        if (path.contains("/rest/v1/products") || path.contains("/rest/v1/rpc/get_products_secure")) {
            logUnknownSchemaKeys("products", obj, knownProductJsonKeys)
            normalizeWebProductColor(obj, "description")
        } else if (path.contains("/rest/v1/stock_movements")) {
            logUnknownSchemaKeys("stock_movements", obj, knownMovementJsonKeys)
            normalizeWebProductColor(obj, "note")
        } else if (path.contains("/rest/v1/inventory")) {
            logUnknownSchemaKeys("inventory", obj, knownInventoryJsonKeys)
            normalizeWebProductColor(obj, "hn_color_stock_note")
        } else if (path.contains("/rest/v1/purchase_items")) {
            logUnknownSchemaKeys("purchase_items", obj, knownPurchaseItemJsonKeys)
            enrichWebItemProductName(obj)
        } else if (path.contains("/rest/v1/purchases")) {
            logUnknownSchemaKeys("purchases", obj, knownPurchaseJsonKeys)
            normalizeWebProductColor(obj, "notes")
        } else if (path.contains("/rest/v1/sales")) {
            logUnknownSchemaKeys("sales", obj, knownSaleJsonKeys)
            normalizeWebProductColor(obj, "notes")
        } else if (path.contains("/rest/v1/invoices")) {
            logUnknownSchemaKeys("invoices", obj, knownInvoiceJsonKeys)
            normalizeWebInvoice(obj)
        } else if (path.contains("/rest/v1/sale_items")) {
            logUnknownSchemaKeys("sale_items", obj, knownSaleItemJsonKeys)
            enrichWebItemProductName(obj)
        }
    }

    private val loggedUnknownKeySets = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val knownProductJsonKeys = setOf(
        "id", "business_id", "category_id", "category_name", "name", "sku", "barcode", "qr_code",
        "image_url", "description", "purchase_price", "selling_price", "stock_quantity", "unit",
        "min_stock", "status", "can_view_purchase_price", "created_at", "updated_at", "created_by"
    )
    private val knownMovementJsonKeys = setOf(
        "id", "business_id", "product_id", "movement_type", "quantity_delta", "stock_after",
        "note", "created_at", "created_by", "reference_id", "reference_type"
    )
    private val knownInventoryJsonKeys = setOf(
        "id", "business_id", "product_id", "quantity_on_hand", "damaged_quantity",
        "last_restocked_at", "updated_at", "hn_color_stock_note"
    )
    private val knownPurchaseItemJsonKeys = setOf(
        "id", "business_id", "purchase_id", "product_id", "product_name", "quantity",
        "purchase_price", "line_total"
    )
    private val knownPurchaseJsonKeys = setOf(
        "id", "business_id", "supplier_id", "supplier_name", "supplier_phone", "purchase_number",
        "subtotal", "discount_amount", "grand_total", "paid_amount", "due_amount", "payment_method",
        "status", "notes", "purchased_by", "created_at"
    )
    private val knownSaleJsonKeys = setOf(
        "id", "business_id", "customer_id", "customer_name", "customer_phone", "invoice_number",
        "subtotal", "item_discount_total", "overall_discount", "vat_percent", "vat_amount",
        "grand_total", "paid_amount", "due_amount", "cost_of_goods_sold", "total_profit",
        "payment_method", "status", "notes", "sold_by", "created_at"
    )
    private val knownInvoiceJsonKeys = setOf(
        "id", "business_id", "sale_id", "invoice_number", "business_name", "business_address",
        "business_phone", "business_logo_url", "customer_name", "customer_phone", "items_snapshot",
        "subtotal", "discount_total", "vat_amount", "grand_total", "paid_amount", "due_amount",
        "payment_method", "issued_at"
    )
    private val knownSaleItemJsonKeys = setOf(
        "id", "business_id", "sale_id", "product_id", "product_name", "sku", "quantity",
        "unit_price", "discount_amount", "line_total", "unit_cost_snapshot"
    )

    private fun logUnknownSchemaKeys(table: String, obj: JSONObject, knownKeys: Set<String>) {
        val unknown = buildList {
            val it = obj.keys()
            while (it.hasNext()) {
                val k = it.next()
                if (k !in knownKeys) add(k)
            }
        }.sorted()
        if (unknown.isNotEmpty()) {
            val sig = "$table:${unknown.joinToString(",")}"
            if (loggedUnknownKeySets.add(sig)) {
                android.util.Log.d("HisabNexaColorSync", "Extra keys in $table: $unknown")
            }
        }
    }

    private fun stripNullStringFieldsInArray(arr: JSONArray, path: String = "") {
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is JSONObject -> stripNullStringFields(item, path, isRoot = true)
                is JSONArray -> stripNullStringFieldsInArray(item, path)
            }
        }
    }

    private val jsonNullSanitizerInterceptor = Interceptor { chain ->
        val response = chain.proceed(chain.request())
        val path = response.request.url.encodedPath
        val body = response.body
        val mediaType = body?.contentType()
        val isJson = mediaType?.subtype?.contains("json", ignoreCase = true) == true
        if (!response.isSuccessful || !isJson || !path.contains("/rest/v1/") || body == null) {
            return@Interceptor response
        }
        // Let IOException propagate so transientRetryInterceptor can cleanly retry mid-body resets
        val raw = body.string()
        val trimmed = raw.trimStart()
        val sanitized = try {
            when {
                trimmed.startsWith("[") -> JSONArray(raw).also { stripNullStringFieldsInArray(it, path) }.toString()
                trimmed.startsWith("{") -> JSONObject(raw).also { stripNullStringFields(it, path) }.toString()
                else -> raw
            }
        } catch (_: Exception) {
            raw
        }
        response.newBuilder()
            .body(sanitized.toResponseBody(mediaType))
            .build()
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
    }

    // Use HTTP/1.1 to avoid HTTP/2 StreamResetException / broken pipe / ignored Connection: close behind NAT & proxies
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectionPool(sharedConnectionPool)
        .dispatcher(sharedDispatcher)
        .retryOnConnectionFailure(true)
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .cache(null)
        .cookieJar(CookieJar.NO_COOKIES)
        .addInterceptor(restRetryInterceptor)
        .addInterceptor(authHeaderInterceptor)
        .addInterceptor(jsonNullSanitizerInterceptor)
        .authenticator(tokenAuthenticator)
        .addInterceptor(loggingInterceptor)
        .build()

    // Dedicated clean HTTP/1.1 client for login, signup, and token refresh with zero stale socket reuse
    private val anonAuthClient: OkHttpClient = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectionPool(authConnectionPool)
        .dispatcher(authDispatcher)
        .retryOnConnectionFailure(true)
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .cache(null)
        .cookieJar(CookieJar.NO_COOKIES)
        .addInterceptor(authRetryInterceptor)
        .addInterceptor { chain ->
            val builder = chain.request().newBuilder()
                .removeHeader("Cookie")
                .header("apikey", SupabaseConfig.anonKey)
                .header("Content-Type", "application/json")
                .header("Connection", "close")
            if (SupabaseConfig.anonKey.isNotBlank()) {
                builder.header("Authorization", "Bearer ${SupabaseConfig.anonKey}")
            }
            chain.proceed(builder.build())
        }
        .addInterceptor(loggingInterceptor)
        .build()

    // Dedicated single-attempt upload client: prevents silent re-uploads on 413 / mid-stream socket close
    private val uploadOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectionPool(sharedConnectionPool)
            .dispatcher(sharedDispatcher)
            .retryOnConnectionFailure(false)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(2, TimeUnit.MINUTES)
            .callTimeout(3, TimeUnit.MINUTES)
            .cache(null)
            .cookieJar(CookieJar.NO_COOKIES)
            .addInterceptor(authHeaderInterceptor)
            .authenticator(tokenAuthenticator)
            .addInterceptor(loggingInterceptor)
            .build()
    }

    private val primaryRetrofit: Retrofit by lazy { buildRetrofit(okHttpClient) }
    private val anonRetrofit: Retrofit by lazy { buildRetrofit(anonAuthClient) }
    private val uploadRetrofit: Retrofit by lazy { buildRetrofit(uploadOkHttpClient) }

    private fun buildRetrofit(client: OkHttpClient = okHttpClient): Retrofit {
        val baseUrl = if (SupabaseConfig.url.startsWith("https://")) {
            "${SupabaseConfig.url}/"
        } else {
            "https://unconfigured.supabase.co/"
        }
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
    }

    val authApi: SupabaseAuthApi by lazy { primaryRetrofit.create(SupabaseAuthApi::class.java) }

    val anonAuthApi: SupabaseAuthApi by lazy { anonRetrofit.create(SupabaseAuthApi::class.java) }

    val restApi: SupabaseRestApi by lazy { primaryRetrofit.create(SupabaseRestApi::class.java) }

    val storageUploadApi: SupabaseRestApi by lazy { uploadRetrofit.create(SupabaseRestApi::class.java) }

    fun publicStorageUrl(bucket: String, path: String): String {
        return "${SupabaseConfig.url}/storage/v1/object/public/$bucket/$path"
    }
}

