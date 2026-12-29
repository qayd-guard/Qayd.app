package com.qayd.android.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import com.qayd.android.QaydApplication
import com.qayd.android.core.security.DeviceAdminPolicyHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class QaydBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val um = context.getSystemService(UserManager::class.java)
        if (um != null && !um.isUserUnlocked) return

        val app = context.applicationContext as? QaydApplication ?: return
        val cfg = app.configStore.get()

        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_USER_UNLOCKED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                DeviceAdminPolicyHelper.applyMaximumLockIfOwner(context, cfg)
            }
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                if (cfg.strictTamperLock && (app.configStore.pending.value.isNotEmpty() || cfg.uninstallProtectionExpireAtMs > 0L)) {
                    CoroutineScope(Dispatchers.IO).launch {
                        app.accountabilityManager.sendTamperAlert(
                            "رُصد تغيير في ساعة أو منطقة الهاتف الزمنية أثناء تفعيل مؤقت الحماية في قَيد."
                        )
                    }
                }
            }
        }
    }
}
