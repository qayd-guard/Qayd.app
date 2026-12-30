package com.qayd.android.core.cloud

import java.net.URLDecoder

data class AuthDeepLinkData(
    val isAuthLink: Boolean,
    val accessToken: String = "",
    val refreshToken: String = "",
    val type: String = "",
    val error: String = "",
    val errorCode: String = "",
    val errorDescription: String = ""
)

/**
 * Pure-Kotlin parser for Supabase Auth deep links such as:
 *   qayd://auth/confirm#access_token=...&refresh_token=...&type=signup
 *   qayd://auth/confirm?error=access_denied&error_code=otp_expired&error_description=...
 */
object AuthDeepLinkParser {
    fun parse(rawUri: String?): AuthDeepLinkData {
        if (rawUri.isNullOrBlank()) return AuthDeepLinkData(isAuthLink = false)
        val trimmed = rawUri.trim()
        if (!trimmed.startsWith("qayd://auth", ignoreCase = true)) {
            return AuthDeepLinkData(isAuthLink = false)
        }
        val beforeHash = trimmed.substringBefore('#')
        val fragment = trimmed.substringAfter('#', "")
        val query = beforeHash.substringAfter('?', "")

        val params = LinkedHashMap<String, String>()
        // Query first, then fragment (Supabase implicit flow returns tokens in fragment)
        parsePairs(query, params)
        parsePairs(fragment, params)

        return AuthDeepLinkData(
            isAuthLink = true,
            accessToken = params["access_token"].orEmpty(),
            refreshToken = params["refresh_token"].orEmpty(),
            type = params["type"].orEmpty().lowercase(),
            error = params["error"].orEmpty(),
            errorCode = params["error_code"].orEmpty().lowercase(),
            errorDescription = params["error_description"].orEmpty()
        )
    }

    private fun parsePairs(raw: String, out: MutableMap<String, String>) {
        if (raw.isBlank()) return
        raw.split('&').forEach { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) return@forEach
            val k = decode(part.substring(0, eq)).lowercase()
            val v = decode(part.substring(eq + 1))
            if (k.isNotBlank() && v.isNotBlank()) out[k] = v
        }
    }

    private fun decode(s: String): String =
        runCatching { URLDecoder.decode(s, Charsets.UTF_8.name()) }.getOrDefault(s)
}
