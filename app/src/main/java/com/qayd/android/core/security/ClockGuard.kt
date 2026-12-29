package com.qayd.android.core.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Guards time-based locks (Time Delay & Uninstall Protection) against clock-jump tampering
 * by anchoring deadlines to bootCount + elapsedRealtime, monotonic watermark, AND trusted HTTPS Date.
 */
object ClockGuard {
    private val TRUSTED_TIME_URLS = listOf(
        "https://www.google.com/generate_204",
        "https://www.cloudflare.com/cdn-cgi/trace"
    )

    fun currentBootCount(context: Context): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    }.getOrDefault(0)

    fun elapsedMs(): Long = SystemClock.elapsedRealtime()

    fun nowEpochSec(): Long = System.currentTimeMillis() / 1000L

    /**
     * Fetches UTC epoch seconds from a trusted HTTPS response Date header (zero tracking, 4s timeout).
     * Returns null if offline or unreachable.
     */
    fun fetchTrustedNetworkEpochSec(): Long? {
        for (target in TRUSTED_TIME_URLS) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(target).openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 4_000
                    readTimeout = 4_000
                    instanceFollowRedirects = false
                }
                conn.connect()
                val dateHeader = conn.getHeaderField("Date")
                if (!dateHeader.isNullOrBlank()) {
                    val epoch = ZonedDateTime.parse(dateHeader.trim(), DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toEpochSecond()
                    if (epoch > 1_700_000_000L) return epoch
                }
            } catch (_: Exception) {
                // try next source
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    /**
     * Returns true ONLY if the required deadline has elapsed safely.
     * - Same boot session: strictly trusts monotonic elapsedRealtime so moving wall clock forward fails.
     * - Across reboot: trusts HTTPS Date header when provided; if offline, guards against suspicious rollback.
     */
    fun isReady(
        context: Context,
        bootCountAtCreation: Int,
        readyAfterElapsedMs: Long,
        readyAtEpochSec: Long,
        trustedNowEpochSec: Long? = null,
        lastTrustedWallEpochSec: Long = 0L
    ): Boolean {
        val bootNow = currentBootCount(context)
        if (bootNow == bootCountAtCreation && readyAfterElapsedMs > 0L) {
            return elapsedMs() >= readyAfterElapsedMs
        }
        if (trustedNowEpochSec != null) {
            return trustedNowEpochSec >= readyAtEpochSec
        }
        val wallNow = nowEpochSec()
        if (lastTrustedWallEpochSec > 0L && wallNow + 300L < lastTrustedWallEpochSec) {
            // Clock was rolled back after reboot -> stay locked!
            return false
        }
        return wallNow >= readyAtEpochSec
    }

    fun remainingSeconds(
        context: Context,
        bootCountAtCreation: Int,
        readyAfterElapsedMs: Long,
        readyAtEpochSec: Long,
        trustedNowEpochSec: Long? = null
    ): Long {
        val bootNow = currentBootCount(context)
        val remMs = if (bootNow == bootCountAtCreation && readyAfterElapsedMs > 0L) {
            readyAfterElapsedMs - elapsedMs()
        } else {
            val nowSec = trustedNowEpochSec ?: nowEpochSec()
            (readyAtEpochSec - nowSec) * 1000L
        }
        return (remMs / 1000L).coerceAtLeast(0L)
    }

    fun isUninstallProtectionActive(
        context: Context,
        startedAtMs: Long,
        expireAtMs: Long,
        elapsedAtStartMs: Long,
        bootCountAtStart: Int,
        trustedNowEpochSec: Long? = null,
        lastTrustedWallEpochSec: Long = 0L
    ): Boolean {
        if (startedAtMs <= 0L || expireAtMs <= startedAtMs) return false
        val durationMs = expireAtMs - startedAtMs
        val bootNow = currentBootCount(context)
        if (bootNow == bootCountAtStart && elapsedAtStartMs > 0L) {
            val elapsedSinceStart = elapsedMs() - elapsedAtStartMs
            return elapsedSinceStart in 0L..durationMs
        }
        val nowMs = if (trustedNowEpochSec != null) trustedNowEpochSec * 1000L else System.currentTimeMillis()
        // If user rolled clock backwards before start or last-trusted watermark after reboot, stay locked!
        if (nowMs < startedAtMs) return true
        if (trustedNowEpochSec == null && lastTrustedWallEpochSec > 0L && nowMs + 300_000L < lastTrustedWallEpochSec * 1000L) {
            return true
        }
        return nowMs <= expireAtMs
    }
}
