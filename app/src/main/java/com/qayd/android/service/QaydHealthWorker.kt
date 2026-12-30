package com.qayd.android.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.qayd.android.QaydApplication
import com.qayd.android.core.model.AppRole
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.core.security.DeviceAdminPolicyHelper

/**
 * Periodic self-health check (every 15 min):
 * - Skips Device Owner checks when user chose PARTNER_ONLY role.
 * - Syncs protected Android device state & heartbeat with Supabase (prevents 7-day free-tier pause).
 * - Auto-expires immediate Deep Focus when its countdown ends.
 */
class QaydHealthWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? QaydApplication ?: return Result.success()
        val cfg = app.configStore.get()

        if (cfg.appRole != AppRole.PARTNER_ONLY) {
            DeviceAdminPolicyHelper.applyMaximumLockIfOwner(applicationContext, cfg)
        }

        // Sync offline recovery alert + partner link state + keep-alive heartbeat if registered
        if (cfg.accountability.pendingRecoveryConsumedAlert) {
            runCatching {
                app.partnerCloudManager.notifyRecoveryConsumed()
                app.configStore.updateConfig {
                    it.copy(accountability = it.accountability.copy(pendingRecoveryConsumedAlert = false))
                }
            }
        }
        if (cfg.accountability.deviceTokenEnc.isNotBlank()) {
            runCatching {
                val resp = app.partnerCloudManager.syncProtectedDevice()
                if (resp.ok && resp.json.optBoolean("ok", false)) {
                    val link = resp.json.optJSONObject("link")
                    if (link != null) {
                        val transition = app.partnerCloudManager.applyLinkUpdateFromSync(link)
                        if (transition == "activated" && app.configStore.get().appRole != AppRole.PARTNER_ONLY) {
                            DeviceAdminPolicyHelper.applyMaximumLockIfOwner(applicationContext, app.configStore.get())
                        }
                    }
                }
            }
        }

        if (cfg.appRole == AppRole.PARTNER_ONLY) {
            return Result.success()
        }

        val trustedNet = ClockGuard.fetchTrustedNetworkEpochSec()
        val nowEp = trustedNet ?: ClockGuard.nowEpochSec()
        if (trustedNet != null && trustedNet > cfg.lastTrustedWallEpochSec) {
            app.configStore.updateConfig { c ->
                c.copy(lastTrustedWallEpochSec = maxOf(c.lastTrustedWallEpochSec, trustedNet))
            }
        }

        if (cfg.focusModeForceEnabled && cfg.focusActiveUntilEpochSec > 0L && nowEp >= cfg.focusActiveUntilEpochSec) {
            app.configStore.updateConfig {
                it.copy(focusModeForceEnabled = false, focusActiveUntilEpochSec = 0L)
            }
        }

        return Result.success()
    }
}
