package com.qayd.android.core.security

import android.content.Context
import com.qayd.android.core.cloud.PartnerCloudManager
import com.qayd.android.core.model.AccountabilityMode
import com.qayd.android.core.model.PendingChallenge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ChallengeCreationResult(
    val ok: Boolean,
    val requestId: String = "",
    val message: String = "",
    val readyDelaySeconds: Long = 0L,
    val alreadyPending: Boolean = false
)

data class ChallengeVerifyResult(
    val ok: Boolean,
    val challenge: PendingChallenge? = null,
    val error: String = ""
)

/**
 * Qayd Android Accountability Protocol (replaces SMTP email with Qayd Mobile Partner App).
 * - MOBILE_APP: sends signed approval request via Supabase/FCM; approved decisions NEVER expire until consumed once!
 * - PARTNER_PIN: offline PBKDF2-HMAC-SHA256 PIN (5-attempt / 15-min lockout).
 * - TIME_DELAY: monotonic elapsedRealtime + HTTPS Date guard against clock rollback.
 * CRITICAL: browsing/selecting a mode NEVER arms the lock!
 */
class AccountabilityManager(
    private val context: Context,
    private val store: SecureConfigStore,
    private val cloudManager: PartnerCloudManager? = null
) {
    private val strikeTimestampsMs = ArrayDeque<Long>()
    private var lastTamperAlertMs = 0L

    fun isUninstallTimerLocked(trustedNowEpochSec: Long? = null): Boolean {
        val cfg = store.get()
        return ClockGuard.isUninstallProtectionActive(
            context = context,
            startedAtMs = cfg.uninstallProtectionStartedAtMs,
            expireAtMs = cfg.uninstallProtectionExpireAtMs,
            elapsedAtStartMs = cfg.uninstallProtectionElapsedAtStartMs,
            bootCountAtStart = cfg.uninstallProtectionBootCount,
            trustedNowEpochSec = trustedNowEpochSec,
            lastTrustedWallEpochSec = cfg.lastTrustedWallEpochSec
        )
    }

    fun isLockArmed(): Boolean {
        val acc = store.get().accountability
        return when (acc.mode) {
            AccountabilityMode.MOBILE_APP ->
                acc.partnerLinkStatus == "active" &&
                    acc.partnerLinkId.isNotBlank() &&
                    acc.partnerSignPubKeyHex.length == 128
            AccountabilityMode.PARTNER_PIN ->
                acc.isArmed && acc.partnerPinHashHex.isNotBlank() && acc.partnerPinSaltHex.isNotBlank()
            AccountabilityMode.TIME_DELAY ->
                acc.isArmed && acc.timeDelayMinutes >= 1
        }
    }

    /**
     * Prevents logging out or swapping accounts on a device that is actively linked to a partner.
     * Note: A PARTNER_ONLY phone has partnerLinkStatus != "active" and isLockArmed() == false,
     * so partners can always switch accounts freely on their own monitoring device.
     */
    fun isAccountChangeLocked(): Boolean {
        val acc = store.get().accountability
        return acc.partnerLinkStatus == "active" ||
            (isLockArmed() && acc.mode == AccountabilityMode.MOBILE_APP)
    }

    fun findExistingPending(action: String, targetJson: String = ""): PendingChallenge? {
        val normalizedTarget = targetJson.ifBlank { "{}" }
        val targetHash = PartnerCrypto.sha256HexLower(normalizedTarget)
        return store.pending.value.firstOrNull {
            it.action == action && it.targetSha256.equals(targetHash, ignoreCase = true)
        }
    }

    suspend fun createChallenge(
        action: String,
        detail: String,
        targetJson: String = ""
    ): ChallengeCreationResult = withContext(Dispatchers.IO) {
        val cfg = store.get()
        val acc = cfg.accountability
        val normalizedTarget = targetJson.ifBlank { "{}" }
        val targetHash = PartnerCrypto.sha256HexLower(normalizedTarget)

        // Prevent duplicate pending requests for the exact same action & target!
        val existing = store.pending.value.firstOrNull {
            it.action == action && it.targetSha256.equals(targetHash, ignoreCase = true)
        }
        if (existing != null) {
            return@withContext ChallengeCreationResult(
                ok = false,
                requestId = existing.requestId,
                alreadyPending = true,
                message = "يوجد طلب معلّق بالفعل لهذا الإجراء — يمكنك إلغاؤه من علامة X بجانبه أو من الطلبات المعلّقة."
            )
        }

        val reqId = CryptoPrimitives.generateRequestId()
        val nowEp = ClockGuard.nowEpochSec()
        val bootCount = ClockGuard.currentBootCount(context)

        if (acc.mode == AccountabilityMode.MOBILE_APP) {
            val mgr = cloudManager
                ?: return@withContext ChallengeCreationResult(false, message = "خدمة المزامنة غير متاحة.")
            val (ok, remoteIdOrErr) = mgr.submitRequestFromThisAndroid(reqId, action, detail, targetHash)
            if (!ok) {
                return@withContext ChallengeCreationResult(false, message = remoteIdOrErr)
            }
            val ch = PendingChallenge(
                requestId = reqId,
                remoteRequestUuid = remoteIdOrErr,
                action = action,
                detail = detail,
                targetJson = normalizedTarget,
                targetSha256 = targetHash,
                createdEpochSec = nowEp,
                expiryEpochSec = nowEp + 86_400L, // Pending unanswered TTL = 24h; approved NEVER expires!
                readyAtEpochSec = nowEp,
                readyAfterElapsedMs = ClockGuard.elapsedMs(),
                bootCountAtCreation = bootCount
            )
            store.savePending(listOf(ch) + store.pending.value)
            return@withContext ChallengeCreationResult(
                ok = true,
                requestId = reqId,
                message = "تم إرسال الطلب إلى تطبيق شريك الأمان — بانتظار قراره (سماح / رفض)."
            )
        }

        if (acc.mode == AccountabilityMode.PARTNER_PIN) {
            if (acc.partnerPinHashHex.isBlank()) {
                return@withContext ChallengeCreationResult(false, message = "لم يتم تعيين رمز شريك الأمان بعد.")
            }
            val ch = PendingChallenge(
                requestId = reqId,
                action = action,
                detail = detail,
                targetJson = normalizedTarget,
                targetSha256 = targetHash,
                createdEpochSec = nowEp,
                expiryEpochSec = nowEp + 3600L,
                readyAtEpochSec = nowEp,
                readyAfterElapsedMs = ClockGuard.elapsedMs(),
                bootCountAtCreation = bootCount
            )
            store.savePending(listOf(ch) + store.pending.value)
            return@withContext ChallengeCreationResult(
                ok = true,
                requestId = reqId,
                message = "أدخل الرمز السري الخاص بشريك الأمان لتنفيذ هذا الإجراء."
            )
        }

        // TIME_DELAY
        val delaySec = acc.timeDelayMinutes.coerceAtLeast(1).toLong() * 60L
        val ch = PendingChallenge(
            requestId = reqId,
            action = action,
            detail = detail,
            targetJson = normalizedTarget,
            targetSha256 = targetHash,
            createdEpochSec = nowEp,
            expiryEpochSec = 0L, // Valid until executed once timer expires
            readyAtEpochSec = nowEp + delaySec,
            readyAfterElapsedMs = ClockGuard.elapsedMs() + delaySec * 1000L,
            bootCountAtCreation = bootCount
        )
        store.savePending(listOf(ch) + store.pending.value)
        ChallengeCreationResult(
            ok = true,
            requestId = reqId,
            readyDelaySeconds = delaySec,
            message = "بدأ مؤقت التهدئة المحمي ضد تغيير الساعة."
        )
    }

    /**
     * Verifies a signed remote decision ("approved" / "denied") from Supabase.
     * Approved decisions NEVER expire before first consumption!
     */
    fun consumeRemoteDecision(
        requestCode: String,
        actionType: String,
        targetSha256: String,
        status: String,
        signatureP1363B64: String,
        decidedAtEpochSec: Long
    ): ChallengeVerifyResult {
        val list = store.pending.value.toMutableList()
        val idx = list.indexOfFirst { it.requestId == requestCode }
        if (idx == -1) return ChallengeVerifyResult(false, error = "Unknown or already consumed request")
        val ch = list[idx]

        if (status == "expired") {
            list.removeAt(idx)
            store.savePending(list)
            return ChallengeVerifyResult(true, challenge = ch)
        }
        if (status != "approved" && status != "denied") {
            return ChallengeVerifyResult(false, error = "Invalid decision status")
        }
        if (actionType != ch.action || targetSha256.lowercase() != ch.targetSha256.lowercase()) {
            return ChallengeVerifyResult(false, error = "Action/target mismatch")
        }
        val acc = store.get().accountability
        if (acc.partnerSignPubKeyHex.length != 128) {
            return ChallengeVerifyResult(false, error = "Missing partner public key")
        }
        val canonical = PartnerCrypto.buildCanonicalDecisionPayload(
            requestCode = requestCode,
            deviceCode = acc.deviceId,
            actionType = actionType,
            targetSha256 = targetSha256,
            decision = status,
            decidedAtEpochSec = decidedAtEpochSec
        )
        if (!PartnerCrypto.verifyP1363WithXYHex(canonical, signatureP1363B64, acc.partnerSignPubKeyHex)) {
            return ChallengeVerifyResult(false, error = "ECDSA signature verification failed")
        }

        list.removeAt(idx)
        store.savePending(list)
        return ChallengeVerifyResult(true, challenge = ch)
    }

    fun verifyAndConsume(
        requestId: String,
        suppliedCode: String,
        trustedNowEpochSec: Long? = null
    ): ChallengeVerifyResult {
        val list = store.pending.value.toMutableList()
        val idx = list.indexOfFirst { it.requestId == requestId }
        if (idx == -1) {
            return ChallengeVerifyResult(false, error = "رقم الطلب غير موجود أو تم تنفيذه مسبقاً.")
        }
        val ch = list[idx]
        val cfg = store.get()
        val acc = cfg.accountability
        val nowEp = trustedNowEpochSec ?: ClockGuard.nowEpochSec()

        if (acc.mode == AccountabilityMode.MOBILE_APP) {
            return ChallengeVerifyResult(
                false,
                error = "هذا الطلب ينتظر قرار شريك الأمان (سماح / رفض) داخل تطبيق قَيد."
            )
        }

        if (acc.verifyLockoutUntilEpochSec > nowEp) {
            val rem = acc.verifyLockoutUntilEpochSec - nowEp
            return ChallengeVerifyResult(
                false,
                error = "تم إيقاف المحاولات مؤقتاً بسبب إدخالات خاطئة متكررة (${formatDuration(rem)} متبقية)."
            )
        }

        if (acc.mode == AccountabilityMode.PARTNER_PIN) {
            if (!CryptoPrimitives.verifyPin(acc.partnerPinSaltHex, acc.partnerPinHashHex, suppliedCode.trim())) {
                val msg = recordFailedVerifyAttempt(nowEp, isRecovery = false)
                return ChallengeVerifyResult(false, error = msg ?: "رمز شريك الأمان غير صحيح.")
            }
        } else {
            // TIME_DELAY
            if (!ClockGuard.isReady(
                    context = context,
                    bootCountAtCreation = ch.bootCountAtCreation,
                    readyAfterElapsedMs = ch.readyAfterElapsedMs,
                    readyAtEpochSec = ch.readyAtEpochSec,
                    trustedNowEpochSec = trustedNowEpochSec,
                    lastTrustedWallEpochSec = cfg.lastTrustedWallEpochSec
                )
            ) {
                val rem = ClockGuard.remainingSeconds(
                    context = context,
                    bootCountAtCreation = ch.bootCountAtCreation,
                    readyAfterElapsedMs = ch.readyAfterElapsedMs,
                    readyAtEpochSec = ch.readyAtEpochSec,
                    trustedNowEpochSec = trustedNowEpochSec
                )
                return ChallengeVerifyResult(false, error = "مؤقت التهدئة ما زال جارياً (${formatDuration(rem)} متبقية).")
            }
        }

        store.updateConfig { c ->
            c.copy(
                lastTrustedWallEpochSec = maxOf(c.lastTrustedWallEpochSec, trustedNowEpochSec ?: c.lastTrustedWallEpochSec),
                accountability = c.accountability.copy(
                    failedVerifyAttempts = 0,
                    verifyLockoutUntilEpochSec = 0L
                )
            )
        }
        list.removeAt(idx)
        store.savePending(list)
        return ChallengeVerifyResult(true, challenge = ch)
    }

    fun generateAndStoreRecoveryCode(): String {
        val plain = CryptoPrimitives.generateRecoveryCode()
        val normalized = plain.replace("-", "").uppercase()
        val saltHex = CryptoPrimitives.toHex(CryptoPrimitives.randomBytes(16))
        val hashHex = CryptoPrimitives.hashPinPbkdf2(saltHex, normalized)
        store.updateConfig { c ->
            c.copy(
                accountability = c.accountability.copy(
                    recoveryCodeSaltHex = saltHex,
                    recoveryCodeHashHex = hashHex,
                    recoveryFailedAttempts = 0,
                    recoveryLockoutUntilEpochSec = 0L
                )
            )
        }
        return plain
    }

    fun hasRecoveryCode(): Boolean {
        val acc = store.get().accountability
        return acc.recoveryCodeSaltHex.isNotBlank() && acc.recoveryCodeHashHex.isNotBlank()
    }

    fun verifyAndConsumeRecoveryCode(
        suppliedCode: String,
        trustedNowEpochSec: Long? = null
    ): Pair<Boolean, String> {
        val acc = store.get().accountability
        val nowEp = trustedNowEpochSec ?: ClockGuard.nowEpochSec()
        if (acc.recoveryLockoutUntilEpochSec > nowEp) {
            val rem = acc.recoveryLockoutUntilEpochSec - nowEp
            return false to "تم إيقاف محاولات رمز الإنقاذ مؤقتاً (${formatDuration(rem)} متبقية)."
        }
        if (acc.recoveryCodeSaltHex.isBlank() || acc.recoveryCodeHashHex.isBlank()) {
            return false to "لا يوجد رمز إنقاذ احتياطي مفعّل."
        }
        val normalized = suppliedCode.trim().replace("-", "").replace(" ", "").uppercase()
        if (!CryptoPrimitives.verifyPin(acc.recoveryCodeSaltHex, acc.recoveryCodeHashHex, normalized)) {
            val msg = recordFailedVerifyAttempt(nowEp, isRecovery = true)
            return false to (msg ?: "رمز الإنقاذ الاحتياطي غير صحيح.")
        }
        store.updateConfig { c ->
            c.copy(
                accountability = c.accountability.copy(
                    recoveryCodeSaltHex = "",
                    recoveryCodeHashHex = "",
                    recoveryFailedAttempts = 0,
                    recoveryLockoutUntilEpochSec = 0L
                )
            )
        }
        return true to ""
    }

    private fun recordFailedVerifyAttempt(nowEp: Long, isRecovery: Boolean): String? {
        runCatching { Thread.sleep(300L) }
        var lockedOut = false
        var attemptsLeft = 0
        store.updateConfig { c ->
            val acc = c.accountability
            if (isRecovery) {
                val next = acc.recoveryFailedAttempts + 1
                if (next >= MAX_VERIFY_ATTEMPTS) {
                    lockedOut = true
                    c.copy(
                        accountability = acc.copy(
                            recoveryFailedAttempts = 0,
                            recoveryLockoutUntilEpochSec = nowEp + VERIFY_LOCKOUT_SEC
                        )
                    )
                } else {
                    attemptsLeft = MAX_VERIFY_ATTEMPTS - next
                    c.copy(accountability = acc.copy(recoveryFailedAttempts = next))
                }
            } else {
                val next = acc.failedVerifyAttempts + 1
                if (next >= MAX_VERIFY_ATTEMPTS) {
                    lockedOut = true
                    c.copy(
                        accountability = acc.copy(
                            failedVerifyAttempts = 0,
                            verifyLockoutUntilEpochSec = nowEp + VERIFY_LOCKOUT_SEC
                        )
                    )
                } else {
                    attemptsLeft = MAX_VERIFY_ATTEMPTS - next
                    c.copy(accountability = acc.copy(failedVerifyAttempts = next))
                }
            }
        }
        if (lockedOut) {
            lastTamperAlertMs = 0L
            return "تم قفل التحقق لمدة 15 دقيقة بسبب 5 محاولات خاطئة متتالية."
        }
        return if (attemptsLeft > 0) "الرمز غير صحيح (المتبقي قبل القفل المؤقت: $attemptsLeft)." else null
    }

    fun cancelChallenge(requestId: String) {
        store.savePending(store.pending.value.filterNot { it.requestId == requestId })
    }

    suspend fun recordBlockAndMaybeAlert(category: String) {
        val cfg = store.get()
        if (!cfg.notifyPartnerOnTamper || cfg.accountability.partnerLinkStatus != "active") return
        val now = System.currentTimeMillis()
        synchronized(strikeTimestampsMs) {
            while (strikeTimestampsMs.isNotEmpty() && now - strikeTimestampsMs.first() > 120_000L) {
                strikeTimestampsMs.removeFirst()
            }
            strikeTimestampsMs.addLast(now)
            if (strikeTimestampsMs.size < 3 || now - lastTamperAlertMs < 180_000L) return
            strikeTimestampsMs.clear()
            lastTamperAlertMs = now
        }
        sendTamperAlert("رُصدت 3 محاولات حظر/تجاوز خلال دقيقتين (آخرها: $category).")
    }

    suspend fun sendTamperAlert(reason: String) = withContext(Dispatchers.IO) {
        val cfg = store.get()
        if (!cfg.notifyPartnerOnTamper || cfg.accountability.partnerLinkStatus != "active") return@withContext
        val now = System.currentTimeMillis()
        if (now - lastTamperAlertMs < 30_000L && !reason.startsWith("رُصدت 3") && !reason.contains("5 محاولات")) return@withContext
        lastTamperAlertMs = now
        cloudManager?.sendAlertFromThisAndroid(
            severity = if (reason.contains("5 محاولات") || reason.contains("عبث")) "critical" else "warning",
            category = "tamper",
            title = "تنبيه أمان من قَيد للأندرويد",
            body = reason
        )
    }

    companion object {
        const val MAX_VERIFY_ATTEMPTS = 5
        const val VERIFY_LOCKOUT_SEC = 900L

        fun formatDuration(seconds: Long): String {
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            val s = seconds % 60
            return when {
                h > 0 -> "${h} س ${m} د"
                m > 0 -> "${m} د ${s} ث"
                else -> "${s} ث"
            }
        }
    }
}
