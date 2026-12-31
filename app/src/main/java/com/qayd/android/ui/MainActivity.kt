package com.qayd.android.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.qayd.android.core.security.DeviceAdminPolicyHelper
import com.qayd.android.service.QaydFirebaseMessagingService
import com.qayd.android.ui.screens.QaydAppRoot
import com.qayd.android.ui.theme.QaydLiquidTheme

class MainActivity : ComponentActivity() {
    private val vm: QaydViewModel by viewModels()
    private val openPartnerHubCounter = mutableIntStateOf(0)

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        vm.refreshHealth()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (intent?.getBooleanExtra(QaydFirebaseMessagingService.EXTRA_OPEN_PARTNER_HUB, false) == true) {
            openPartnerHubCounter.intValue += 1
        }
        handleDeepLinkIfPresent(intent)

        setContent {
            val cfg by vm.config.collectAsState()
            val hubTrigger by openPartnerHubCounter
            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !cfg.darkTheme
                controller.isAppearanceLightNavigationBars = !cfg.darkTheme
            }
            QaydLiquidTheme(darkTheme = cfg.darkTheme) {
                QaydAppRoot(
                    vm = vm,
                    openPartnerHubTrigger = hubTrigger,
                    onRequestAccessibility = ::openAccessibilitySettings,
                    onRequestDeviceAdmin = ::openDeviceAdminPrompt,
                    onRequestBatteryIgnore = ::requestIgnoreBattery,
                    onRequestOverlay = ::openOverlaySettings,
                    onRequestNotifications = ::requestNotificationsIfNeeded
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(QaydFirebaseMessagingService.EXTRA_OPEN_PARTNER_HUB, false)) {
            openPartnerHubCounter.intValue += 1
        }
        handleDeepLinkIfPresent(intent)
    }

    private fun handleDeepLinkIfPresent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme.equals("qayd", ignoreCase = true) && data.host.equals("auth", ignoreCase = true)) {
            vm.handleAuthDeepLink(data.toString())
            intent.data = null
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshHealth()
        vm.loadInstalledApps()
        vm.syncProtectedDeviceSilent()
        vm.refreshPartnerOverviewIfSignedIn()
    }

    private fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    private fun openAccessibilitySettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }

    private fun openDeviceAdminPrompt() {
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, DeviceAdminPolicyHelper.adminComponent(this@MainActivity))
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "تفعيل صلاحية مدير الجهاز يمنع إلغاء تثبيت تطبيق قَيد بسهولة ويحميك في لحظات الاندفاع."
            )
        }
        runCatching { startActivity(intent) }
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBattery() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }
    }

    private fun openOverlaySettings() {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }
    }
}
