package com.example.core.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ParsedQrLoginPayload(
    val token: String,
    val rawContent: String
)

object QrLoginPayloadParser {

    private val UUID_REGEX = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    )

    // Product barcodes are strictly numeric 8..14 digits (EAN-8 / UPC / EAN-13 / ITF-14)
    private val NUMERIC_BARCODE_REGEX = Regex("^\\d{1,14}$")

    private val JSON_TOKEN_KEYS = listOf(
        "session_token",
        "sessionToken",
        "qr_token",
        "qrToken",
        "login_token",
        "loginToken",
        "session_id",
        "sessionId",
        "qr_id",
        "qrId",
        "session_key",
        "sessionKey",
        "session",
        "token",
        "code",
        "key",
        "secret",
        "uuid",
        "id"
    )

    private val URL_QUERY_KEYS = listOf(
        "session_token",
        "sessionToken",
        "qr_token",
        "qrToken",
        "login_token",
        "loginToken",
        "session_id",
        "sessionId",
        "qr_id",
        "qrId",
        "session",
        "token",
        "code",
        "key",
        "id"
    )

    fun parse(rawInput: String): ParsedQrLoginPayload? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        // 1. JSON payload e.g. {"session_token":"..."} or {"token":"..."}
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            val fromJson = runCatching {
                val obj = Json.parseToJsonElement(trimmed).jsonObject
                JSON_TOKEN_KEYS.firstNotNullOfOrNull { key ->
                    obj[key]?.jsonPrimitive?.contentOrNull?.trim()
                        ?.takeIf { isAcceptableToken(it, strictRaw = false) }
                }
            }.getOrNull()
            if (fromJson != null) {
                return ParsedQrLoginPayload(token = fromJson, rawContent = trimmed)
            }
            return null
        }

        // 2. URL or custom scheme deep link e.g. https://.../qr-login?token=abc or hisabnexa://qr/<uuid>
        if (trimmed.contains("://") || (trimmed.contains("?") && trimmed.contains("="))) {
            val fromQuery = extractFromUrlQuery(trimmed)
            if (fromQuery != null) {
                return ParsedQrLoginPayload(token = fromQuery, rawContent = trimmed)
            }
            val pathCandidate = trimmed.substringBefore("?").substringBefore("#")
                .trimEnd('/')
                .substringAfterLast('/')
                .trim()
            if (isAcceptableToken(pathCandidate, strictRaw = true)) {
                return ParsedQrLoginPayload(token = pathCandidate, rawContent = trimmed)
            }
            return null
        }

        // 3. Raw token string (UUID or web QR token >= 8 chars, not a plain numeric barcode)
        if (isAcceptableToken(trimmed, strictRaw = true)) {
            return ParsedQrLoginPayload(token = trimmed, rawContent = trimmed)
        }

        return null
    }

    private fun extractFromUrlQuery(url: String): String? {
        val query = url.substringAfter("?", missingDelimiterValue = "").substringBefore("#")
        if (query.isBlank()) return null
        val pairs = query.split("&").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else part.substring(0, idx).trim() to decodePercent(part.substring(idx + 1).trim())
        }.toMap()

        return URL_QUERY_KEYS.firstNotNullOfOrNull { key ->
            pairs[key]?.trim()?.takeIf { isAcceptableToken(it, strictRaw = false) }
        }
    }

    private fun decodePercent(value: String): String {
        return runCatching {
            java.net.URLDecoder.decode(value, Charsets.UTF_8.name())
        }.getOrDefault(value)
    }

    private fun isAcceptableToken(candidate: String, strictRaw: Boolean): Boolean {
        if (candidate.isBlank()) return false
        if (candidate.any { it.isWhitespace() }) return false
        if (UUID_REGEX.matches(candidate)) return true
        if (NUMERIC_BARCODE_REGEX.matches(candidate)) return false
        val minLen = if (strictRaw) 8 else 6
        return candidate.length in minLen..256
    }
}
