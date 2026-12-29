package com.qayd.android.receiver

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import com.qayd.android.QaydApplication
import com.qayd.android.R
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.core.security.DeviceAdminPolicyHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class QaydDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        val app = context.applicationContext as? QaydApplication ?: return
        val cfg = app.configStore.get()
        if (cfg.uninstallProtectionDays > 0 && cfg.uninstallProtectionExpireAtMs <= System.currentTimeMillis()) {
            val now = System.currentTimeMillis()
            val expire = now + cfg.uninstallProtectionDays * 86_400_000L
            app.configStore.updateConfig {
                it.copy(
                    uninstallProtectionStartedAtMs = now,
                    uninstallProtectionExpireAtMs = expire,
                    uninstallProtectionElapsedAtStartMs = ClockGuard.elapsedMs(),
                    uninstallProtectionBootCount = ClockGuard.currentBootCount(context)
                )
            }
        }
        DeviceAdminPolicyHelper.applyMaximumLockIfOwner(context, app.configStore.get())
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        val app = context.applicationContext as? QaydApplication
        if (app != null) {
            CoroutineScope(Dispatchers.IO).launch {
                app.accountabilityManager.sendTamperAlert(
                    "تمت محاولة تعطيل صلاحية مدير الجهاز (حماية الحذف) لتطبيق قَيد."
                )
            }
        }
        return context.getString(R.string.device_admin_disable_warning)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        val app = context.applicationContext as? QaydApplication ?: return
        CoroutineScope(Dispatchers.IO).launch {
            app.accountabilityManager.sendTamperAlert(
                "تم تعطيل صلاحية مدير الجهاز لتطبيق قَيد بالفعل!"
            )
        }
    }
}
