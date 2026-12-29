package com.qayd.android.core.security

import android.content.Context
import com.qayd.android.core.model.DomainRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class BlocklistUpdateResult(val ok: Boolean, val domainCount: Int, val error: String = "")

/**
 * Local adult-domain blocklist cache backed by StevenBlack's open-source adult hosts list
 * (exact same source as Qayd Windows), seeded with assets/starter_adult_domains.txt.
 */
class BlocklistUpdater(private val context: Context) {
    private val cacheFile = File(context.filesDir, "adult_domains.txt")

    @Volatile
    private var cachedDomains: Set<String> = emptySet()

    fun getDomains(): Set<String> {
        val current = cachedDomains
        if (current.isNotEmpty()) return current
        return synchronized(this) {
            if (cachedDomains.isNotEmpty()) return@synchronized cachedDomains
            val loaded = loadFromDisk()
            cachedDomains = loaded
            loaded
        }
    }

    fun getDomainCount(): Int = getDomains().size

    private fun loadFromDisk(): Set<String> {
        val result = HashSet<String>(4096)
        // Always include minimal starter seed
        runCatching {
            context.assets.open("starter_adult_domains.txt").bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    val d = raw.trim()
                    if (d.isNotEmpty() && !d.startsWith("#")) {
                        result.add(DomainRules.normalizeHost(d))
                    }
                }
            }
        }
        // Merge downloaded list if available
        if (cacheFile.exists()) {
            runCatching {
                cacheFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { raw ->
                        val d = raw.trim()
                        if (d.isNotEmpty() && !d.startsWith("#")) {
                            result.add(d)
                        }
                    }
                }
            }
        }
        return result
    }

    suspend fun updateFromStevenBlack(): BlocklistUpdateResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL("https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn/hosts")
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "QaydAndroid/1.0")
            }
            if (conn.responseCode != 200) {
                return@withContext BlocklistUpdateResult(false, getDomainCount(), "HTTP ${conn.responseCode}")
            }

            val parsed = HashSet<String>(80_000)
            var bytesRead = 0L
            conn.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (raw in lines) {
                    bytesRead += raw.length
                    if (bytesRead > 25L * 1024L * 1024L) break
                    val noComment = raw.substringBefore('#').trim()
                    if (noComment.startsWith("0.0.0.0 ") || noComment.startsWith("127.0.0.1 ")) {
                        val host = noComment.substringAfter(' ').trim().substringAfter('\t').trim()
                        val norm = DomainRules.normalizeHost(host)
                        if (norm.contains('.') && norm != "localhost" && norm != "0.0.0.0") {
                            parsed.add(norm)
                        }
                    }
                }
            }
            if (parsed.size < 100) {
                return@withContext BlocklistUpdateResult(false, getDomainCount(), "القائمة المنزّلة فارغة أو غير مكتملة.")
            }

            val tmp = File(context.filesDir, "adult_domains.txt.tmp")
            tmp.bufferedWriter(Charsets.UTF_8).use { writer ->
                parsed.forEach { d ->
                    writer.write(d)
                    writer.newLine()
                }
            }
            if (!tmp.renameTo(cacheFile)) {
                tmp.copyTo(cacheFile, overwrite = true)
                tmp.delete()
            }
            val merged = loadFromDisk()
            cachedDomains = merged
            BlocklistUpdateResult(true, merged.size)
        } catch (ex: Exception) {
            BlocklistUpdateResult(false, getDomainCount(), ex.message ?: "فشل التحديث.")
        } finally {
            conn?.disconnect()
        }
    }
}
