package com.qayd.android.core.security

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.UserManager
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.receiver.QaydDeviceAdminReceiver

/**
 * Manages standard Device Admin AND optional Device Owner OS-level anti-uninstall lock.
 * DNS VPN removed in v2.0.0 — adds DISALLOW_CONFIG_PRIVATE_DNS (API 29+) in Device Owner mode
 * to prevent tampering with system Private DNS settings (inspired by warleysr/dechainer).
 */
object DeviceAdminPolicyHelper {
    fun adminComponent(context: Context): ComponentName =
        ComponentName(context, QaydDeviceAdminReceiver::class.java)

    fun dpm(context: Context): DevicePolicyManager =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    fun isDeviceAdminActive(context: Context): Boolean = runCatching {
        dpm(context).isAdminActive(adminComponent(context))
    }.getOrDefault(false)

    fun isDeviceOwner(context: Context): Boolean = runCatching {
        dpm(context).isDeviceOwnerApp(context.packageName)
    }.getOrDefault(false)

    fun applyMaximumLockIfOwner(context: Context, cfg: QaydConfig) {
        if (!isDeviceOwner(context)) return
        val manager = dpm(context)
        val admin = adminComponent(context)
        val timerActive = ClockGuard.isUninstallProtectionActive(
            context,
            cfg.uninstallProtectionStartedAtMs,
            cfg.uninstallProtectionExpireAtMs,
            cfg.uninstallProtectionElapsedAtStartMs,
            cfg.uninstallProtectionBootCount
        )
        val locked = cfg.protectionEnabled && (cfg.strictTamperLock || timerActive)

        runCatching {
            manager.setUninstallBlocked(admin, context.packageName, locked)
        }
        runCatching {
            if (locked) {
                manager.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)
                manager.addUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET)
                manager.addUserRestriction(admin, UserManager.DISALLOW_ADD_USER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    manager.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_DATE_TIME)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    manager.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
                }
            } else {
                manager.clearUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)
                manager.clearUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET)
                manager.clearUserRestriction(admin, UserManager.DISALLOW_ADD_USER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    manager.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_DATE_TIME)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    manager.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
                }
            }
        }
        runCatching {
            if (locked && cfg.blockUninstallOtherAppsWhenDeviceOwner) {
                manager.addUserRestriction(admin, UserManager.DISALLOW_UNINSTALL_APPS)
            } else {
                manager.clearUserRestriction(admin, UserManager.DISALLOW_UNINSTALL_APPS)
            }
        }
        runCatching {
            if (locked && cfg.blockAdbWhenDeviceOwner) {
                manager.addUserRestriction(admin, UserManager.DISALLOW_DEBUGGING_FEATURES)
            } else {
                manager.clearUserRestriction(admin, UserManager.DISALLOW_DEBUGGING_FEATURES)
            }
        }
    }

    fun releaseAllLocksForUninstall(context: Context) {
        val manager = dpm(context)
        val admin = adminComponent(context)
        if (isDeviceOwner(context)) {
            runCatching { manager.setUninstallBlocked(admin, context.packageName, false) }
            buildList {
                add(UserManager.DISALLOW_SAFE_BOOT)
                add(UserManager.DISALLOW_FACTORY_RESET)
                add(UserManager.DISALLOW_ADD_USER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(UserManager.DISALLOW_CONFIG_DATE_TIME)
                }
                add(UserManager.DISALLOW_UNINSTALL_APPS)
                add(UserManager.DISALLOW_DEBUGGING_FEATURES)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
                }
            }.forEach { restriction ->
                runCatching { manager.clearUserRestriction(admin, restriction) }
            }
            @Suppress("DEPRECATION")
            runCatching { manager.clearDeviceOwnerApp(context.packageName) }
        }
        if (isDeviceAdminActive(context)) {
            runCatching { manager.removeActiveAdmin(admin) }
        }
    }

    const val DEVICE_OWNER_ADB_COMMAND =
        "adb shell dpm set-device-owner com.qayd.android/.receiver.QaydDeviceAdminReceiver"
}
