package com.qayd.android.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.qayd.android.QaydApplication
import com.qayd.android.core.model.BlockLogEntry
import com.qayd.android.core.model.DomainRules
import com.qayd.android.core.security.ClockGuard

/**
 * Dynamically registered inside QaydAccessibilityService (works reliably on Android 8–15).
 * Automatically blocks newly installed apps when blockNewApps is enabled (BlockerHero feature parity).
 */
class QaydPackageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pkg = intent.data?.schemeSpecificPart ?: return
        if (pkg in DomainRules.PROTECTED_SYSTEM_PACKAGES) return
        val app = context.applicationContext as? QaydApplication ?: return
        val cfg = app.configStore.get()

        // Keep cached browser packages fresh immediately on any install/remove
        com.qayd.android.service.QaydAccessibilityService.instance?.requestPackageCacheRefresh()

        when (action) {
            Intent.ACTION_PACKAGE_ADDED -> {
                if (!cfg.protectionEnabled || !cfg.blockNewApps) return
                val isFreshInstall = isFreshInstall(context, pkg)
                if (!isFreshInstall) return
                if (pkg in cfg.approvedApps || pkg in cfg.blockedApps) return

                val appLabel = resolveAppLabel(context, pkg)
                app.configStore.updateConfig {
                    it.copy(blockedApps = (it.blockedApps + pkg).distinct())
                }
                app.configStore.appendLog(
                    BlockLogEntry(
                        timestampEpochSec = ClockGuard.nowEpochSec(),
                        packageName = pkg,
                        appName = appLabel,
                        category = "تطبيق جديد",
                        detail = "تم حظر التطبيق المثبّت حديثاً تلقائياً: $appLabel"
                    )
                )
            }
            Intent.ACTION_PACKAGE_REMOVED -> {
                val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                if (!replacing) {
                    app.configStore.updateConfig {
                        it.copy(approvedApps = it.approvedApps.filterNot { p -> p == pkg })
                    }
                }
            }
        }
    }

    private fun isFreshInstall(context: Context, pkg: String): Boolean = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, 0)
        }
        info.firstInstallTime == info.lastUpdateTime
    }.getOrDefault(false)

    private fun resolveAppLabel(context: Context, pkg: String): String = runCatching {
        val ai = context.packageManager.getApplicationInfo(pkg, 0)
        context.packageManager.getApplicationLabel(ai).toString()
    }.getOrDefault(pkg)
}
