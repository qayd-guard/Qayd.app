package com.qayd.android.core.security

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import com.qayd.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Process-local, short-lived allow window so Qayd's own anti-uninstall guard lets
 * ONLY Qayd's cryptographically verified self-update dialog (and its one-time
 * "Install unknown apps" permission screen) pass through — while STILL blocking
 * every uninstall / delete / disable / force-stop / clear-data attempt instantly!
 */
object SelfUpdateGuard {
    private const val DEFAULT_WINDOW_MS = 120_000L

    @Volatile
    private var selfUpdateAllowedUntilElapsedMs: Long = 0L

    @Volatile
    private var unknownSourcesAllowedUntilElapsedMs: Long = 0L

    private val UNINSTALL_REJECT_CUES = listOf(
        "الغاء التثبيت", "الغاء تثبيت", "uninstall",
        "حذف", "delete", "ازاله", "remove",
        "تعطيل", "disable", "ايقاف اجباري", "force stop",
        "مسح البيانات", "clear data", "clear storage"
    )

    private val UNKNOWN_SOURCES_REJECT_CUES = listOf(
        "الغاء التثبيت", "الغاء تثبيت", "uninstall",
        "حذف", "delete", "ايقاف اجباري", "force stop",
        "مسح البيانات", "clear data", "clear storage"
    )

    private val UPDATE_INSTALL_ALLOW_CUES = listOf(
        "تحديث", "update", "تثبيت", "install",
        "تحضير", "staging", "preparing",
        "تم تثبيت", "تم تحديث"
    )

    private val UNKNOWN_SOURCES_ALLOW_CUES = listOf(
        "مصادر غير معروفه", "تطبيقات غير معروفه", "التطبيقات غير المعروفه",
        "من هذا المصدر", "unknown apps", "unknown sources", "this source"
    )

    fun allowSelfUpdateWindow(durationMs: Long = DEFAULT_WINDOW_MS) {
        selfUpdateAllowedUntilElapsedMs = SystemClock.elapsedRealtime() + durationMs
    }

    fun allowUnknownSourcesWindow(durationMs: Long = DEFAULT_WINDOW_MS) {
        unknownSourcesAllowedUntilElapsedMs = SystemClock.elapsedRealtime() + durationMs
    }

    fun clear() {
        selfUpdateAllowedUntilElapsedMs = 0L
        unknownSourcesAllowedUntilElapsedMs = 0L
    }

    fun isSelfUpdateWindowActive(
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        allowedUntilElapsedMs: Long = selfUpdateAllowedUntilElapsedMs
    ): Boolean = allowedUntilElapsedMs > 0L && nowElapsedMs < allowedUntilElapsedMs

    fun isUnknownSourcesWindowActive(
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        allowedUntilElapsedMs: Long = unknownSourcesAllowedUntilElapsedMs
    ): Boolean = allowedUntilElapsedMs > 0L && nowElapsedMs < allowedUntilElapsedMs

    fun isSelfUpdateDialogAllowed(
        screenTextNorm: String,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        allowedUntilElapsedMs: Long = selfUpdateAllowedUntilElapsedMs
    ): Boolean {
        if (allowedUntilElapsedMs <= 0L || nowElapsedMs >= allowedUntilElapsedMs) return false
        if (screenTextNorm.isBlank()) return false
        if (UNINSTALL_REJECT_CUES.any { screenTextNorm.contains(it) }) return false
        return UPDATE_INSTALL_ALLOW_CUES.any { screenTextNorm.contains(it) }
    }

    fun isUnknownSourcesSettingsAllowed(
        screenTextNorm: String,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        allowedUntilElapsedMs: Long = unknownSourcesAllowedUntilElapsedMs
    ): Boolean {
        if (allowedUntilElapsedMs <= 0L || nowElapsedMs >= allowedUntilElapsedMs) return false
        if (screenTextNorm.isBlank()) return false
        if (UNKNOWN_SOURCES_REJECT_CUES.any { screenTextNorm.contains(it) }) return false
        return UNKNOWN_SOURCES_ALLOW_CUES.any { screenTextNorm.contains(it) }
    }
}

data class UpdateStatus(
    val checked: Boolean = false,
    val checking: Boolean = false,
    val updateAvailable: Boolean = false,
    val verified: Boolean = false,
    val downloading: Boolean = false,
    val readyToInstall: Boolean = false,
    val progressPct: Int = 0,
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val latestVersion: String = "",
    val latestVersionCode: Int = 0,
    val apkSize: Long = 0L,
    val apkSha256: String = "",
    val apkUrl: String = "",
    val notes: String = "",
    val error: String = "",
    val downloadedApkPath: String = ""
)

/**
 * Signed GitHub Releases self-updater for Qayd Android (mirrors Qayd Windows UpdateManager!).
 * Security guarantees:
 *   1. Hardcoded official GitHub repo: qayd-guard/Qayd.app
 *   2. Asset URLs must start with https://github.com/qayd-guard/Qayd.app/releases/download/
 *   3. Manifest JSON is verified with ECDSA P-256 (IEEE P1363) against embedded public key BEFORE parsing
 *   4. Anti-downgrade check on SemVer (and versionCode when present)
 *   5. Downloaded APK is verified for exact byte size AND SHA-256 before opening Package Installer
 */
object AndroidUpdateManager {
    const val GITHUB_REPO = "qayd-guard/Qayd.app"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/qayd-guard/Qayd.app/releases/latest"
    const val ALLOWED_DOWNLOAD_PREFIX = "https://github.com/qayd-guard/Qayd.app/releases/download/"
    const val MANIFEST_ASSET_NAME = "qayd-android-manifest.json"
    const val SIG_ASSET_NAME = "qayd-android-manifest.sig"
    const val APK_ASSET_NAME = "Qayd-Android.apk"
    const val MAX_MANIFEST_BYTES = 1024 * 1024L
    const val MAX_SIG_BYTES = 16 * 1024L
    const val MAX_APK_BYTES = 200L * 1024L * 1024L

    // Embedded ECDSA P-256 public key (raw 64-byte X || Y hex) — matches Windows kUpdatePublicKeyXY!
    const val UPDATE_PUBLIC_KEY_XY_HEX =
        "13c842f0a4caf69f036109da1e3ffed088cabb90052e1ebfbf478ceed7aa3d3e" +
            "af4bb035d6ebb0e478776e341bc2f9827f81923c16e778226ad753bad0cf8e7f"

    fun parseSemVer(raw: String): Triple<Int, Int, Int> {
        val clean = raw.trim().trimStart('v', 'V')
        val parts = clean.split('.')
        val major = parts.getOrNull(0)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
        val minor = parts.getOrNull(1)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
        val patch = parts.getOrNull(2)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
        return Triple(major, minor, patch)
    }

    /** Returns +1 if a > b, -1 if a < b, 0 if equal. */
    fun compareVersions(a: String, b: String): Int {
        val (a1, a2, a3) = parseSemVer(a)
        val (b1, b2, b3) = parseSemVer(b)
        return when {
            a1 != b1 -> a1.compareTo(b1)
            a2 != b2 -> a2.compareTo(b2)
            else -> a3.compareTo(b3)
        }
    }

    fun isAllowedDownloadUrl(url: String): Boolean =
        url.startsWith(ALLOWED_DOWNLOAD_PREFIX) && url.length > ALLOWED_DOWNLOAD_PREFIX.length

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE
    ): UpdateStatus = withContext(Dispatchers.IO) {
        val apiResp = httpsGetText(LATEST_RELEASE_API, MAX_MANIFEST_BYTES, isGitHubApi = true)
            ?: return@withContext UpdateStatus(
                checked = true,
                currentVersion = currentVersion,
                error = "تعذّر الاتصال بخادم التحديثات على GitHub."
            )

        val release = runCatching { JSONObject(apiResp) }.getOrNull()
            ?: return@withContext UpdateStatus(
                checked = true,
                currentVersion = currentVersion,
                error = "استجابة غير صالحة من GitHub Releases."
            )

        val tag = release.optString("tag_name").trim()
        val ghBody = release.optString("body").trim()
        if (tag.isEmpty()) {
            return@withContext UpdateStatus(checked = true, currentVersion = currentVersion)
        }
        if (compareVersions(tag, currentVersion) <= 0) {
            return@withContext UpdateStatus(
                checked = true,
                currentVersion = currentVersion,
                latestVersion = tag,
                updateAvailable = false
            )
        }

        val assets = release.optJSONArray("assets")
        var manifestUrl = ""
        var sigUrl = ""
        var apkUrl = ""
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name")
                val url = a.optString("browser_download_url")
                if (!isAllowedDownloadUrl(url)) continue
                when (name) {
                    MANIFEST_ASSET_NAME -> manifestUrl = url
                    SIG_ASSET_NAME -> sigUrl = url
                    APK_ASSET_NAME -> apkUrl = url
                }
            }
        }
        if (manifestUrl.isBlank() || sigUrl.isBlank() || apkUrl.isBlank()) {
            return@withContext UpdateStatus(
                checked = true,
                currentVersion = currentVersion,
                latestVersion = tag,
                error = "الإصدار الجديد ($tag) لا يحتوي على ملفات التحديث الموقّعة رقمياً بعد."
            )
        }

        val manifestRaw = httpsGetText(manifestUrl, MAX_MANIFEST_BYTES, isGitHubApi = false)
            ?: return@withContext UpdateStatus(checked = true, currentVersion = currentVersion, error = "تعذّر تنزيل بيان التحديث.")
        val sigB64 = httpsGetText(sigUrl, MAX_SIG_BYTES, isGitHubApi = false)?.trim()
            ?: return@withContext UpdateStatus(checked = true, currentVersion = currentVersion, error = "تعذّر تنزيل التوقيع الرقمي للتحديث.")

        // Verify ECDSA P-256 signature BEFORE trusting manifest contents!
        if (!PartnerCrypto.verifyP1363WithXYHex(manifestRaw, sigB64, UPDATE_PUBLIC_KEY_XY_HEX)) {
            return@withContext UpdateStatus(
                checked = true,
                currentVersion = currentVersion,
                error = "فشل التحقق من التوقيع الرقمي للتحديث — تم رفضه لحماية الجهاز!"
            )
        }

        val manifest = runCatching { JSONObject(manifestRaw) }.getOrNull()
            ?: return@withContext UpdateStatus(checked = true, currentVersion = currentVersion, error = "ملف بيان التحديث غير صالح.")

        val mVer = manifest.optString("version").trim()
        val mCode = manifest.optInt("versionCode", 0)
        val mApkName = manifest.optString("apkName").trim()
        val mSize = manifest.optLong("apkSize", 0L)
        val mSha = manifest.optString("apkSha256").trim().lowercase()
        val mNotes = manifest.optString("notes").trim()

        if (mApkName != APK_ASSET_NAME || mSize <= 0L || mSize > MAX_APK_BYTES ||
            mSha.length != 64 || compareVersions(mVer, currentVersion) <= 0 ||
            (mCode > 0 && mCode <= currentVersionCode)
        ) {
            return@withContext UpdateStatus(
                checked = true,
                currentVersion = currentVersion,
                error = "بيانات التحديث غير مطابقة أو تشير إلى إصدار أقدم — تم الرفض."
            )
        }

        UpdateStatus(
            checked = true,
            updateAvailable = true,
            verified = true,
            currentVersion = currentVersion,
            latestVersion = mVer,
            latestVersionCode = mCode,
            apkSize = mSize,
            apkSha256 = mSha,
            apkUrl = apkUrl,
            notes = mNotes.ifBlank { ghBody }
        )
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        status: UpdateStatus,
        onProgress: (Int) -> Unit
    ): Pair<File?, String> = withContext(Dispatchers.IO) {
        if (!status.verified || !isAllowedDownloadUrl(status.apkUrl)) {
            return@withContext null to "رابط التحديث غير موثوق."
        }
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val tmpFile = File(updatesDir, "Qayd-Android.apk.tmp")
        val finalFile = File(updatesDir, "Qayd-Android.apk")
        tmpFile.delete()

        var conn: HttpURLConnection? = null
        try {
            var targetUrl = status.apkUrl
            var redirects = 0
            while (redirects < 5) {
                conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "QaydAndroid/${BuildConfig.VERSION_NAME}")
                }
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location") ?: break
                    conn.disconnect()
                    if (!loc.startsWith("https://")) {
                        return@withContext null to "تم رفض إعادة توجيه غير مشفّرة."
                    }
                    targetUrl = loc
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    return@withContext null to "فشل تنزيل التحديث (HTTP $code)."
                }
                break
            }
            val activeConn = conn ?: return@withContext null to "تعذّر فتح الاتصال."
            val md = MessageDigest.getInstance("SHA-256")
            var totalRead = 0L
            var lastPct = -1
            val buf = ByteArray(16 * 1024)

            BufferedInputStream(activeConn.inputStream).use { input ->
                FileOutputStream(tmpFile).use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        totalRead += n
                        if (totalRead > status.apkSize || totalRead > MAX_APK_BYTES) {
                            throw IllegalStateException("حجم الملف أكبر من المتوقع!")
                        }
                        md.update(buf, 0, n)
                        output.write(buf, 0, n)
                        val pct = ((totalRead * 100L) / status.apkSize).toInt().coerceIn(0, 99)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
            }
            val actualSha = CryptoPrimitives.toHex(md.digest()).lowercase()
            if (totalRead != status.apkSize || !CryptoPrimitives.constantTimeEquals(actualSha, status.apkSha256)) {
                tmpFile.delete()
                return@withContext null to "فشل التحقق من بصمة الملف (SHA-256) — تم حذف التحديث لحمايتك!"
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            onProgress(100)
            finalFile to ""
        } catch (e: Exception) {
            tmpFile.delete()
            null to "تعذّر تنزيل التحديث: ${e.message ?: "تحقق من الإنترنت"}"
        } finally {
            conn?.disconnect()
        }
    }

    /** Returns true if installer launched, false if user must first enable "Install unknown apps". */
    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            SelfUpdateGuard.allowUnknownSourcesWindow()
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        // Only called after ECDSA P-256 signature + SHA-256 verification succeeded!
        SelfUpdateGuard.allowSelfUpdateWindow()
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
        return true
    }

    private fun httpsGetText(urlStr: String, maxBytes: Long, isGitHubApi: Boolean): String? {
        if (!urlStr.startsWith("https://")) return null
        var conn: HttpURLConnection? = null
        return try {
            var target = urlStr
            var redirects = 0
            while (redirects < 5) {
                conn = (URL(target).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7_000
                    readTimeout = 10_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "QaydAndroid/${BuildConfig.VERSION_NAME}")
                    if (isGitHubApi) {
                        setRequestProperty("Accept", "application/vnd.github+json")
                    }
                }
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location") ?: return null
                    conn.disconnect()
                    if (!loc.startsWith("https://")) return null
                    target = loc
                    redirects++
                    continue
                }
                if (code !in 200..299) return null
                break
            }
            val activeConn = conn ?: return null
            val bytes = activeConn.inputStream.use { input ->
                val out = ArrayList<Byte>()
                val buf = ByteArray(4096)
                var count = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    count += n
                    if (count > maxBytes) return null
                    for (i in 0 until n) out.add(buf[i])
                }
                out.toByteArray()
            }
            String(bytes, Charsets.UTF_8)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
