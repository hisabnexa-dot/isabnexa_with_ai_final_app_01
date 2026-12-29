package com.example.core.config

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.HomeCardShape
import com.example.ui.theme.InvoicePaperFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import android.util.Base64
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom

private val Context.hisabNexaStore: DataStore<Preferences> by preferencesDataStore(name = "hisabnexa_prefs")

@Serializable
data class SavedVoiceQuestion(
    val text: String,
    val count: Int = 1,
    val lastAskedAt: Long = 0L
)

object SavedVoiceQuestionsHelper {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val EXCLUDED_EXACT = setOf(
        "বাদ দাও", "বাদ", "বাতিল", "না", "হ্যাঁ", "জি", "আচ্ছা", "ঠিক আছে",
        "cancel", "stop", "skip", "no", "yes", "ok", "okay", "দরকার নেই"
    )

    fun normalizeQuestionKey(raw: String): String =
        raw.trim()
            .lowercase()
            .replace(Regex("[\\s।?!,;:\"'()\\[\\]]+"), " ")
            .trim()

    fun shouldAutoSaveQuestion(raw: String, hasActiveDraft: Boolean): Boolean {
        if (hasActiveDraft) return false
        val clean = raw.trim().replace(Regex("\\s+"), " ")
        if (clean.length < 3) return false
        val key = normalizeQuestionKey(clean)
        if (key.isBlank() || key in EXCLUDED_EXACT) return false
        // Must contain at least one letter (avoid bare amounts or phone numbers)
        return clean.any { it.isLetter() }
    }

    fun sortByFrequency(list: List<SavedVoiceQuestion>): List<SavedVoiceQuestion> =
        list.sortedWith(
            compareByDescending<SavedVoiceQuestion> { it.count }
                .thenByDescending { it.lastAskedAt }
        )

    fun recordQuestion(
        existing: List<SavedVoiceQuestion>,
        questionText: String,
        nowMs: Long = System.currentTimeMillis(),
        maxItems: Int = 25
    ): List<SavedVoiceQuestion> {
        val clean = questionText.trim().replace(Regex("\\s+"), " ")
        val key = normalizeQuestionKey(clean)
        if (key.isBlank()) return existing

        val mutable = existing.toMutableList()
        val matchIdx = mutable.indexOfFirst { normalizeQuestionKey(it.text) == key }
        if (matchIdx >= 0) {
            val prev = mutable[matchIdx]
            mutable[matchIdx] = prev.copy(
                text = clean,
                count = prev.count + 1,
                lastAskedAt = nowMs
            )
        } else {
            mutable.add(
                SavedVoiceQuestion(
                    text = clean,
                    count = 1,
                    lastAskedAt = nowMs
                )
            )
        }
        return sortByFrequency(mutable).take(maxItems)
    }

    fun encode(list: List<SavedVoiceQuestion>): String =
        runCatching { json.encodeToString(list) }.getOrDefault("[]")

    fun decode(raw: String?): List<SavedVoiceQuestion> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            sortByFrequency(json.decodeFromString<List<SavedVoiceQuestion>>(raw))
                .distinctBy { normalizeQuestionKey(it.text) }
        }.getOrDefault(emptyList())
    }
}

@Serializable
data class SavedShopAccount(
    val userId: String,
    val phone: String,
    val shopName: String = "",
    val shopPhone: String = "",
    val shopLogoUrl: String = "",
    val businessId: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val lastUsedAt: Long = 0L
)

object SavedShopAccountsHelper {
    const val MAX_ACCOUNTS = 5

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(list: List<SavedShopAccount>): String =
        runCatching { json.encodeToString(list) }.getOrDefault("[]")

    fun decode(raw: String?): List<SavedShopAccount> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<SavedShopAccount>>(raw)
                .filter { it.userId.isNotBlank() }
                .distinctBy { it.userId }
                .sortedByDescending { it.lastUsedAt }
                .take(MAX_ACCOUNTS)
        }.getOrDefault(emptyList())
    }

    /**
     * Upserts a shop account while preserving existing shop metadata if incoming fields are blank.
     * Returns null when trying to add a brand-new account beyond MAX_ACCOUNTS.
     */
    fun upsert(
        existing: List<SavedShopAccount>,
        incoming: SavedShopAccount,
        nowMs: Long = System.currentTimeMillis()
    ): List<SavedShopAccount>? {
        if (incoming.userId.isBlank()) return existing
        val idx = existing.indexOfFirst { it.userId == incoming.userId }
        val mutable = existing.toMutableList()
        if (idx >= 0) {
            val prev = mutable[idx]
            mutable[idx] = prev.copy(
                phone = incoming.phone.ifBlank { prev.phone },
                shopName = incoming.shopName.ifBlank { prev.shopName },
                shopPhone = incoming.shopPhone.ifBlank { prev.shopPhone },
                shopLogoUrl = incoming.shopLogoUrl.ifBlank { prev.shopLogoUrl },
                businessId = incoming.businessId.ifBlank { prev.businessId },
                accessToken = incoming.accessToken.ifBlank { prev.accessToken },
                refreshToken = incoming.refreshToken.ifBlank { prev.refreshToken },
                lastUsedAt = nowMs
            )
        } else {
            if (mutable.size >= MAX_ACCOUNTS) return null
            mutable.add(incoming.copy(lastUsedAt = nowMs))
        }
        return mutable.sortedByDescending { it.lastUsedAt }.take(MAX_ACCOUNTS)
    }
}

data class UserPreferences(
    val accessToken: String = "",
    val refreshToken: String = "",
    val userId: String = "",
    val phone: String = "",
    val activeBusinessId: String = "",
    val isDarkMode: Boolean = false,
    val accentPreset: AccentPreset = AccentPreset.DEEP_BLUE,
    val homeCardShape: HomeCardShape = HomeCardShape.FLOWER,
    val defaultInvoiceThermal: Boolean = false,
    val defaultInvoiceFormat: InvoicePaperFormat = InvoicePaperFormat.A4,
    val languageCode: String = "bn",
    val voiceGender: String = "female",
    val savedVoiceQuestions: List<SavedVoiceQuestion> = emptyList(),
    val savedAccounts: List<SavedShopAccount> = emptyList()
)

class PreferencesManager(private val context: Context) {

    private object Keys {
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val USER_ID = stringPreferencesKey("user_id")
        val PHONE = stringPreferencesKey("user_phone")
        val EMAIL_LEGACY = stringPreferencesKey("user_email")
        val BUSINESS_ID = stringPreferencesKey("active_business_id")
        val DARK_MODE = booleanPreferencesKey("is_dark_mode")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val HOME_CARD_SHAPE = stringPreferencesKey("home_card_shape")
        val DEFAULT_INVOICE_THERMAL = booleanPreferencesKey("default_invoice_thermal")
        val DEFAULT_INVOICE_FORMAT = stringPreferencesKey("default_invoice_format")
        val LANGUAGE = stringPreferencesKey("language_code")
        val VOICE_GENDER = stringPreferencesKey("voice_gender")
        val SAVED_VOICE_QUESTIONS = stringPreferencesKey("saved_voice_questions_json")
        val SAVED_SHOP_ACCOUNTS = stringPreferencesKey("saved_shop_accounts_json")
        val ADJUSTMENT_PASSWORD_HASH = stringPreferencesKey("adjustment_password_hash")
        val ADJUSTMENT_PASSWORD_SALT = stringPreferencesKey("adjustment_password_salt")
    }

    @Volatile
    private var cachedAccessToken: String? = null

    fun peekAccessToken(): String? = cachedAccessToken

    val preferencesFlow: Flow<UserPreferences> = context.hisabNexaStore.data.map { prefs ->
        val accentKey = prefs[Keys.ACCENT_COLOR] ?: AccentPreset.DEEP_BLUE.key
        val storedVoiceGender = prefs[Keys.VOICE_GENDER]
        val normalizedVoiceGender = if (storedVoiceGender.equals("male", ignoreCase = true)) "male" else "female"
        val token = prefs[Keys.ACCESS_TOKEN].orEmpty()
        cachedAccessToken = token
        val shapeKey = prefs[Keys.HOME_CARD_SHAPE] ?: HomeCardShape.FLOWER.key
        val legacyThermal = prefs[Keys.DEFAULT_INVOICE_THERMAL] ?: false
        val formatKey = prefs[Keys.DEFAULT_INVOICE_FORMAT]
        val resolvedFormat = if (!formatKey.isNullOrBlank()) {
            InvoicePaperFormat.fromKey(formatKey)
        } else if (legacyThermal) {
            InvoicePaperFormat.RECEIPT_80MM
        } else {
            InvoicePaperFormat.A4
        }
        UserPreferences(
            accessToken = token,
            refreshToken = prefs[Keys.REFRESH_TOKEN].orEmpty(),
            userId = prefs[Keys.USER_ID].orEmpty(),
            phone = prefs[Keys.PHONE].orEmpty(),
            activeBusinessId = prefs[Keys.BUSINESS_ID].orEmpty(),
            isDarkMode = prefs[Keys.DARK_MODE] ?: false,
            accentPreset = AccentPreset.entries.find { it.key == accentKey } ?: AccentPreset.DEEP_BLUE,
            homeCardShape = HomeCardShape.entries.find { it.key == shapeKey } ?: HomeCardShape.FLOWER,
            defaultInvoiceThermal = resolvedFormat == InvoicePaperFormat.RECEIPT_80MM,
            defaultInvoiceFormat = resolvedFormat,
            languageCode = prefs[Keys.LANGUAGE] ?: "bn",
            voiceGender = normalizedVoiceGender,
            savedVoiceQuestions = SavedVoiceQuestionsHelper.decode(prefs[Keys.SAVED_VOICE_QUESTIONS]),
            savedAccounts = SavedShopAccountsHelper.decode(prefs[Keys.SAVED_SHOP_ACCOUNTS])
        )
    }

    suspend fun current(): UserPreferences = preferencesFlow.first()

    suspend fun saveSession(accessToken: String, refreshToken: String, userId: String, phone: String) {
        cachedAccessToken = accessToken
        context.hisabNexaStore.edit { prefs ->
            val previousUserId = prefs[Keys.USER_ID].orEmpty()
            val existingAccounts = SavedShopAccountsHelper.decode(prefs[Keys.SAVED_SHOP_ACCOUNTS])
            prefs[Keys.ACCESS_TOKEN] = accessToken
            prefs[Keys.REFRESH_TOKEN] = refreshToken
            prefs[Keys.USER_ID] = userId
            prefs[Keys.PHONE] = phone
            prefs.remove(Keys.EMAIL_LEGACY)

            // Strictly isolate active_business_id per user so one shop's ID never leaks into another account
            if (previousUserId != userId) {
                val targetSavedBiz = existingAccounts.firstOrNull { it.userId == userId }?.businessId.orEmpty()
                if (targetSavedBiz.isNotBlank()) {
                    prefs[Keys.BUSINESS_ID] = targetSavedBiz
                } else {
                    prefs.remove(Keys.BUSINESS_ID)
                }
            }

            // Keep rotated tokens synced inside the saved shop switcher entry automatically
            if (userId.isNotBlank()) {
                val updated = SavedShopAccountsHelper.upsert(
                    existing = existingAccounts,
                    incoming = SavedShopAccount(
                        userId = userId,
                        phone = phone,
                        accessToken = accessToken,
                        refreshToken = refreshToken
                    )
                )
                if (updated != null) {
                    prefs[Keys.SAVED_SHOP_ACCOUNTS] = SavedShopAccountsHelper.encode(updated)
                }
            }
        }
    }

    suspend fun saveSessionAndBusinessAtomically(
        accessToken: String,
        refreshToken: String,
        userId: String,
        phone: String,
        businessId: String
    ) {
        cachedAccessToken = accessToken
        context.hisabNexaStore.edit { prefs ->
            val existingAccounts = SavedShopAccountsHelper.decode(prefs[Keys.SAVED_SHOP_ACCOUNTS])
            val prevSaved = existingAccounts.firstOrNull { it.userId == userId }
            val resolvedBizId = businessId.ifBlank { prevSaved?.businessId.orEmpty() }
            val resolvedPhone = phone.ifBlank { prevSaved?.phone.orEmpty() }

            prefs[Keys.ACCESS_TOKEN] = accessToken
            prefs[Keys.REFRESH_TOKEN] = refreshToken
            prefs[Keys.USER_ID] = userId
            prefs[Keys.PHONE] = resolvedPhone
            prefs.remove(Keys.EMAIL_LEGACY)

            if (resolvedBizId.isNotBlank()) {
                prefs[Keys.BUSINESS_ID] = resolvedBizId
            } else {
                prefs.remove(Keys.BUSINESS_ID)
            }

            if (userId.isNotBlank()) {
                val updated = SavedShopAccountsHelper.upsert(
                    existing = existingAccounts,
                    incoming = SavedShopAccount(
                        userId = userId,
                        phone = resolvedPhone,
                        businessId = resolvedBizId,
                        accessToken = accessToken,
                        refreshToken = refreshToken
                    )
                )
                if (updated != null) {
                    prefs[Keys.SAVED_SHOP_ACCOUNTS] = SavedShopAccountsHelper.encode(updated)
                }
            }
        }
    }

    suspend fun updateActivePhone(userId: String, phone: String) {
        if (userId.isBlank() || phone.isBlank()) return
        context.hisabNexaStore.edit { prefs ->
            if (prefs[Keys.USER_ID] == userId) {
                prefs[Keys.PHONE] = phone
            }
            val existing = SavedShopAccountsHelper.decode(prefs[Keys.SAVED_SHOP_ACCOUNTS])
            val updated = SavedShopAccountsHelper.upsert(
                existing = existing,
                incoming = SavedShopAccount(
                    userId = userId,
                    phone = phone
                )
            )
            if (updated != null) {
                prefs[Keys.SAVED_SHOP_ACCOUNTS] = SavedShopAccountsHelper.encode(updated)
            }
        }
    }

    /**
     * Updates rotated auth tokens for a specific saved account WITHOUT disturbing the currently active session.
     * Prevents cross-account overwrites when a background token refresh completes mid-switch.
     */
    suspend fun updateSavedAccountTokens(
        userId: String,
        phone: String,
        accessToken: String,
        refreshToken: String
    ) {
        if (userId.isBlank() || (accessToken.isBlank() && refreshToken.isBlank())) return
        context.hisabNexaStore.edit { prefs ->
            val existing = SavedShopAccountsHelper.decode(prefs[Keys.SAVED_SHOP_ACCOUNTS])
            val updated = SavedShopAccountsHelper.upsert(
                existing = existing,
                incoming = SavedShopAccount(
                    userId = userId,
                    phone = phone,
                    accessToken = accessToken,
                    refreshToken = refreshToken
                )
            )
            if (updated != null) {
                prefs[Keys.SAVED_SHOP_ACCOUNTS] = SavedShopAccountsHelper.encode(updated)
            }
        }
    }

    suspend fun upsertSavedAccount(account: SavedShopAccount): Boolean {
        var saved = false
        context.hisabNexaStore.edit { prefs ->
            val existing = SavedShopAccountsHelper.decode(prefs[Keys.SAVED_SHOP_ACCOUNTS])
            val updated = SavedShopAccountsHelper.upsert(existing, account)
            if (updated != null) {
                prefs[Keys.SAVED_SHOP_ACCOUNTS] = SavedShopAccountsHelper.encode(updated)
                saved = true
            }
        }
        return saved
    }

    suspend fun updateSavedAccountShopMeta(
        userId: String,
        shopName: String,
        shopPhone: String,
        shopLogoUrl: String,
        businessId: String,
        accountPhone: String = ""
    ) {
        if (userId.isBlank()) return
        context.hisabNexaStore.edit { prefs ->
            val existing = SavedShopAccountsHelper.decode(prefs[Keys.SAVED_SHOP_ACCOUNTS])
            val curAccess = if (prefs[Keys.USER_ID] == userId) prefs[Keys.ACCESS_TOKEN].orEmpty() else ""
            val curRefresh = if (prefs[Keys.USER_ID] == userId) prefs[Keys.REFRESH_TOKEN].orEmpty() else ""
            val resolvedPhone = accountPhone.ifBlank {
                if (prefs[Keys.USER_ID] == userId) prefs[Keys.PHONE].orEmpty() else ""
            }
            val updated = SavedShopAccountsHelper.upsert(
                existing = existing,
                incoming = SavedShopAccount(
                    userId = userId,
                    phone = resolvedPhone,
                    shopName = shopName,
                    shopPhone = shopPhone,
                    shopLogoUrl = shopLogoUrl,
                    businessId = businessId,
                    accessToken = curAccess,
                    refreshToken = curRefresh
                )
            )
            if (updated != null) {
                prefs[Keys.SAVED_SHOP_ACCOUNTS] = SavedShopAccountsHelper.encode(updated)
            }
        }
    }

    suspend fun removeSavedAccount(userId: String) {
        context.hisabNexaStore.edit { prefs ->
            val existing = SavedShopAccountsHelper.decode(prefs[Keys.SAVED_SHOP_ACCOUNTS])
            val filtered = existing.filterNot { it.userId == userId }
            prefs[Keys.SAVED_SHOP_ACCOUNTS] = SavedShopAccountsHelper.encode(filtered)
        }
    }

    suspend fun saveActiveBusiness(businessId: String) {
        context.hisabNexaStore.edit { prefs ->
            prefs[Keys.BUSINESS_ID] = businessId
        }
    }

    suspend fun clearSession() {
        cachedAccessToken = ""
        context.hisabNexaStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN)
            prefs.remove(Keys.REFRESH_TOKEN)
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.PHONE)
            prefs.remove(Keys.EMAIL_LEGACY)
            prefs.remove(Keys.BUSINESS_ID)
        }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.hisabNexaStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.hisabNexaStore.edit { it[Keys.ACCENT_COLOR] = preset.key }
    }

    suspend fun setHomeCardShape(shape: HomeCardShape) {
        context.hisabNexaStore.edit { it[Keys.HOME_CARD_SHAPE] = shape.key }
    }

    suspend fun setDefaultInvoiceThermal(thermal: Boolean) {
        val format = if (thermal) InvoicePaperFormat.RECEIPT_80MM else InvoicePaperFormat.A4
        context.hisabNexaStore.edit {
            it[Keys.DEFAULT_INVOICE_THERMAL] = thermal
            it[Keys.DEFAULT_INVOICE_FORMAT] = format.key
        }
    }

    suspend fun setDefaultInvoiceFormat(format: InvoicePaperFormat) {
        context.hisabNexaStore.edit {
            it[Keys.DEFAULT_INVOICE_FORMAT] = format.key
            it[Keys.DEFAULT_INVOICE_THERMAL] = format == InvoicePaperFormat.RECEIPT_80MM
        }
    }

    suspend fun setLanguage(code: String) {
        context.hisabNexaStore.edit { it[Keys.LANGUAGE] = code }
    }

    suspend fun setVoiceGender(gender: String) {
        val normalized = if (gender.equals("male", ignoreCase = true)) "male" else "female"
        context.hisabNexaStore.edit { it[Keys.VOICE_GENDER] = normalized }
    }

    suspend fun recordVoiceQuestion(questionText: String) {
        context.hisabNexaStore.edit { prefs ->
            val current = SavedVoiceQuestionsHelper.decode(prefs[Keys.SAVED_VOICE_QUESTIONS])
            val updated = SavedVoiceQuestionsHelper.recordQuestion(current, questionText)
            prefs[Keys.SAVED_VOICE_QUESTIONS] = SavedVoiceQuestionsHelper.encode(updated)
        }
    }

    val hasAdjustmentPasswordFlow: Flow<Boolean> = context.hisabNexaStore.data.map { prefs ->
        !prefs[Keys.ADJUSTMENT_PASSWORD_HASH].isNullOrBlank() &&
            !prefs[Keys.ADJUSTMENT_PASSWORD_SALT].isNullOrBlank()
    }

    suspend fun hasAdjustmentPassword(): Boolean = hasAdjustmentPasswordFlow.first()

    suspend fun setAdjustmentPassword(rawPassword: String) {
        val clean = rawPassword.trim()
        require(clean.length >= 4) { "Password must be at least 4 characters" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashWithSalt(clean, salt)
        context.hisabNexaStore.edit { prefs ->
            prefs[Keys.ADJUSTMENT_PASSWORD_SALT] = Base64.encodeToString(salt, Base64.NO_WRAP)
            prefs[Keys.ADJUSTMENT_PASSWORD_HASH] = Base64.encodeToString(hash, Base64.NO_WRAP)
        }
    }

    suspend fun verifyAdjustmentPassword(rawPassword: String): Boolean {
        val clean = rawPassword.trim()
        if (clean.isEmpty()) return false
        val prefs = context.hisabNexaStore.data.first()
        val saltB64 = prefs[Keys.ADJUSTMENT_PASSWORD_SALT].orEmpty()
        val hashB64 = prefs[Keys.ADJUSTMENT_PASSWORD_HASH].orEmpty()
        if (saltB64.isBlank() || hashB64.isBlank()) return false
        return runCatching {
            val salt = Base64.decode(saltB64, Base64.NO_WRAP)
            val expectedHash = Base64.decode(hashB64, Base64.NO_WRAP)
            val actualHash = hashWithSalt(clean, salt)
            MessageDigest.isEqual(expectedHash, actualHash)
        }.getOrDefault(false)
    }

    private fun hashWithSalt(password: String, salt: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        digest.update(password.toByteArray(Charsets.UTF_8))
        return digest.digest()
    }
}
