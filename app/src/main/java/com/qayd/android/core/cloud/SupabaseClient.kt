package com.qayd.android.core.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class CloudHttpResponse(
    val ok: Boolean,
    val statusCode: Int,
    val body: String,
    val json: JSONObject = JSONObject(),
    val serverEpochSec: Long? = null,
    val error: String = ""
)

data class AuthSessionResult(
    val ok: Boolean,
    val accessToken: String = "",
    val refreshToken: String = "",
    val userId: String = "",
    val email: String = "",
    val emailConfirmationRequired: Boolean = false,
    val error: String = ""
)

/**
 * Minimal HTTPS JSON client for Supabase Auth & Edge Functions using standard HttpURLConnection.
 */
object SupabaseClient {
    suspend fun postJson(
        path: String,
        body: JSONObject,
        bearerJwt: String = "",
        deviceToken: String = "",
        timeoutMs: Int = 10_000
    ): CloudHttpResponse = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured()) {
            return@withContext CloudHttpResponse(
                ok = false,
                statusCode = 0,
                body = "",
                error = "لم يتم ضبط مفاتيح خادم قَيد (Supabase) في هذا الإصدار بعد."
            )
        }
        var conn: HttpURLConnection? = null
        try {
            val url = URL("${SupabaseConfig.SUPABASE_URL.trimEnd('/')}$path")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5_000
                readTimeout = timeoutMs
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("apikey", SupabaseConfig.SUPABASE_ANON_KEY)
                if (bearerJwt.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearerJwt")
                }
                if (deviceToken.isNotBlank()) {
                    setRequestProperty("X-Qayd-Device-Token", deviceToken)
                }
            }
            val payloadBytes = body.toString().toByteArray(Charsets.UTF_8)
            conn.outputStream.use { it.write(payloadBytes) }

            val code = conn.responseCode
            val dateHeader = conn.getHeaderField("Date")
            val serverEp = dateHeader?.takeIf { it.isNotBlank() }?.let {
                runCatching {
                    ZonedDateTime.parse(it.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond()
                }.getOrNull()
            }

            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else ""
            val parsed = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
            val ok = code in 200..299
            val err = if (!ok) {
                parsed.optString("error")
                    .ifBlank { parsed.optString("error_description") }
                    .ifBlank { parsed.optString("msg") }
                    .ifBlank { parsed.optString("message") }
                    .ifBlank { "HTTP $code" }
            } else ""
            CloudHttpResponse(ok, code, text, parsed, serverEp, err)
        } catch (e: Exception) {
            CloudHttpResponse(
                ok = false,
                statusCode = 0,
                body = "",
                error = "تعذّر الاتصال بخادم قَيد — تحقق من اتصال الإنترنت."
            )
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun signIn(email: String, password: String): AuthSessionResult {
        val req = JSONObject().put("email", email.trim().lowercase()).put("password", password)
        val r = postJson("/auth/v1/token?grant_type=password", req)
        if (!r.ok) return AuthSessionResult(false, error = r.error.ifBlank { "فشل تسجيل الدخول." })
        val access = r.json.optString("access_token")
        val refresh = r.json.optString("refresh_token")
        val u = r.json.optJSONObject("user")
        if (access.isBlank()) return AuthSessionResult(false, error = "تعذّر استلام جلسة الدخول.")
        return AuthSessionResult(
            ok = true,
            accessToken = access,
            refreshToken = refresh,
            userId = u?.optString("id").orEmpty(),
            email = u?.optString("email").orEmpty().ifBlank { email.trim().lowercase() }
        )
    }

    suspend fun signUp(email: String, password: String, displayName: String = ""): AuthSessionResult {
        val req = JSONObject().put("email", email.trim().lowercase()).put("password", password)
        if (displayName.isNotBlank()) {
            req.put("data", JSONObject().put("display_name", displayName.trim()))
        }
        val redirectEnc = URLEncoder.encode(SupabaseConfig.AUTH_REDIRECT_URL, Charsets.UTF_8.name())
        val r = postJson("/auth/v1/signup?redirect_to=$redirectEnc", req)
        if (!r.ok) return AuthSessionResult(false, error = r.error.ifBlank { "فشل إنشاء الحساب." })
        val access = r.json.optString("access_token")
        val refresh = r.json.optString("refresh_token")
        val u = r.json.optJSONObject("user")
        return AuthSessionResult(
            ok = true,
            accessToken = access,
            refreshToken = refresh,
            userId = u?.optString("id").orEmpty().ifBlank { r.json.optString("id") },
            email = u?.optString("email").orEmpty().ifBlank { email.trim().lowercase() },
            emailConfirmationRequired = access.isBlank()
        )
    }

    suspend fun getUser(accessToken: String, refreshToken: String = ""): AuthSessionResult = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured() || accessToken.isBlank()) {
            return@withContext AuthSessionResult(false, error = "تعذّر التحقق من الجلسة.")
        }
        var conn: HttpURLConnection? = null
        try {
            val url = URL("${SupabaseConfig.SUPABASE_URL.trimEnd('/')}/auth/v1/user")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 10_000
                useCaches = false
                setRequestProperty("apikey", SupabaseConfig.SUPABASE_ANON_KEY)
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else ""
            val parsed = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
            if (code !in 200..299) {
                val err = parsed.optString("error_description")
                    .ifBlank { parsed.optString("msg") }
                    .ifBlank { parsed.optString("message") }
                    .ifBlank { "HTTP $code" }
                return@withContext AuthSessionResult(false, error = err)
            }
            val userId = parsed.optString("id")
            val email = parsed.optString("email").trim().lowercase()
            if (userId.isBlank() && email.isBlank()) {
                return@withContext AuthSessionResult(false, error = "تعذّر قراءة بيانات الحساب المؤكّد.")
            }
            AuthSessionResult(
                ok = true,
                accessToken = accessToken,
                refreshToken = refreshToken,
                userId = userId,
                email = email
            )
        } catch (_: Exception) {
            AuthSessionResult(false, error = "تعذّر الاتصال بخادم قَيد — تحقق من اتصال الإنترنت.")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun refreshSession(refreshToken: String): AuthSessionResult {
        if (refreshToken.isBlank()) return AuthSessionResult(false, error = "No refresh token")
        val req = JSONObject().put("refresh_token", refreshToken)
        val r = postJson("/auth/v1/token?grant_type=refresh_token", req)
        if (!r.ok) return AuthSessionResult(false, error = r.error)
        val access = r.json.optString("access_token")
        val nextRefresh = r.json.optString("refresh_token").ifBlank { refreshToken }
        val u = r.json.optJSONObject("user")
        if (access.isBlank()) return AuthSessionResult(false, error = "Empty access token")
        return AuthSessionResult(
            ok = true,
            accessToken = access,
            refreshToken = nextRefresh,
            userId = u?.optString("id").orEmpty(),
            email = u?.optString("email").orEmpty()
        )
    }

    suspend fun resetPassword(email: String): CloudHttpResponse {
        val redirectEnc = URLEncoder.encode(SupabaseConfig.AUTH_REDIRECT_URL, Charsets.UTF_8.name())
        return postJson("/auth/v1/recover?redirect_to=$redirectEnc", JSONObject().put("email", email.trim().lowercase()))
    }
}
