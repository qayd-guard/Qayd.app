package com.qayd.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.qayd.android.R
import com.qayd.android.core.cloud.PartnerOverview
import com.qayd.android.core.model.AccountabilityMode
import com.qayd.android.core.model.AppRole
import com.qayd.android.core.security.UpdateStatus
import com.qayd.android.service.QaydFirebaseMessagingService
import com.qayd.android.ui.PendingSendConfirm
import com.qayd.android.ui.QaydViewModel
import com.qayd.android.ui.components.AuroraBackdrop
import com.qayd.android.ui.components.FloatingNavCapsule
import com.qayd.android.ui.components.LiquidIconBadge
import com.qayd.android.ui.components.NavTabItem
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.components.QaydGlassDialog
import com.qayd.android.ui.components.liquidClickable
import com.qayd.android.ui.components.qaydSheetEnter
import com.qayd.android.ui.components.qaydSheetExit
import com.qayd.android.ui.components.qaydTabTransition
import com.qayd.android.ui.theme.LocalQaydPalette
import kotlinx.coroutines.delay

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun QaydAppRoot(
    vm: QaydViewModel,
    openPartnerHubTrigger: Int = 0,
    onRequestAccessibility: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onRequestBatteryIgnore: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotifications: () -> Unit
) {
    val p = LocalQaydPalette.current
    val cfg by vm.config.collectAsState()
    val health by vm.health.collectAsState()
    val pending by vm.pending.collectAsState()
    val apps by vm.installedApps.collectAsState()
    val toast by vm.toast.collectAsState()
    val busy by vm.busy.collectAsState()
    val overview by vm.partnerOverview.collectAsState()
    val authUiState by vm.authUiState.collectAsState()
    val openAuthTrigger by vm.openAuthScreenTrigger.collectAsState()
    val updateStatus by vm.updateStatus.collectAsState()
    val showUpdateDialog by vm.showUpdateDialog.collectAsState()
    val pendingSendConfirm by vm.pendingSendConfirm.collectAsState()

    if (cfg.appRole == AppRole.UNSET) {
        RoleSelectionScreen(
            onSelectRole = { role ->
                vm.selectAppRole(role)
                if (role == AppRole.PARTNER_ONLY) {
                    onRequestNotifications()
                }
            }
        )
        return
    }

    val isPartnerOnly = cfg.appRole == AppRole.PARTNER_ONLY
    var selectedTab by remember(isPartnerOnly) { mutableStateOf(if (isPartnerOnly) "partner_hub" else "home") }
    var previousTab by remember(isPartnerOnly) { mutableStateOf(selectedTab) }
    var showPartnerAuthScreen by remember { mutableStateOf(false) }
    var showNotificationsDialog by remember { mutableStateOf(false) }
    var showGuide by remember(cfg.appRole, cfg.onboardingCompleted) {
        mutableStateOf(!isPartnerOnly && !cfg.onboardingCompleted)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val isSignedIn = cfg.accountability.ownerAccountEmail.isNotBlank()
    val hasDeviceToken = cfg.accountability.deviceTokenEnc.isNotBlank()
    val fastSyncNeeded = !isPartnerOnly && hasDeviceToken && (
        cfg.accountability.partnerLinkStatus == "pending" ||
            (cfg.accountability.mode == AccountabilityMode.MOBILE_APP && pending.isNotEmpty())
        )
    val idleActiveSync = !isPartnerOnly && hasDeviceToken && cfg.accountability.partnerLinkStatus == "active"
    val unreadAlertsCount = overview.alerts.count { !it.isRead }
    val notificationCount = overview.invites.size + overview.pendingRequests.size + unreadAlertsCount

    LaunchedEffect(isSignedIn, lifecycleOwner) {
        if (!isSignedIn) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                vm.refreshPartnerOverviewIfSignedIn()
                delay(20_000L)
            }
        }
    }

    // Instant automatic sync for protected device decisions & link status across ALL tabs
    LaunchedEffect(hasDeviceToken, fastSyncNeeded, idleActiveSync, lifecycleOwner) {
        if (isPartnerOnly || !hasDeviceToken || (!fastSyncNeeded && !idleActiveSync)) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val intervalMs = if (fastSyncNeeded) 2_500L else 15_000L
            while (true) {
                vm.syncProtectedDeviceSilent()
                delay(intervalMs)
            }
        }
    }

    // Immediately pull partner decisions/link changes whenever an FCM push arrives
    LaunchedEffect(hasDeviceToken, isPartnerOnly) {
        if (isPartnerOnly || !hasDeviceToken) return@LaunchedEffect
        QaydFirebaseMessagingService.pushEvents.collect {
            vm.syncProtectedDeviceSilent()
        }
    }

    val tabOrder = remember { listOf("home", "blocks", "focus", "partner", "partner_hub") }

    LaunchedEffect(openPartnerHubTrigger) {
        if (openPartnerHubTrigger > 0) {
            previousTab = selectedTab
            selectedTab = "partner_hub"
            vm.refreshPartnerOverview()
        }
    }

    LaunchedEffect(openAuthTrigger) {
        if (openAuthTrigger > 0 && !isPartnerOnly) {
            previousTab = selectedTab
            selectedTab = "partner"
            showPartnerAuthScreen = true
        }
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(3600)
            vm.clearToast()
        }
    }

    // Clean, minimal shell for PARTNER_ONLY phones (zero Accessibility/Device Admin prompts!)
    if (isPartnerOnly) {
        Box(modifier = Modifier.fillMaxSize()) {
            AuroraBackdrop()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.qayd_app_icon),
                            contentDescription = "قَيد",
                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("قيد — شريك الأمان", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            Text("وضع استقبال الطلبات فقط", color = p.accentEmerald, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        NotificationsGlassBtn(
                            count = notificationCount,
                            onClick = {
                                if (isSignedIn) vm.refreshPartnerOverviewIfSignedIn()
                                showNotificationsDialog = true
                            }
                        )
                        UpdateGlassBtn(
                            status = updateStatus,
                            onClick = { vm.checkForAppUpdate(silent = false) }
                        )
                        CircleGlassBtn(
                            icon = if (cfg.darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "المظهر",
                            onClick = { vm.toggleTheme() }
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    PartnerHubScreen(
                        cfg = cfg,
                        overview = overview,
                        busy = busy,
                        isPartnerOnlyShell = true,
                        accountLocked = vm.isAccountChangeLocked(),
                        onLogin = vm::loginAccount,
                        onSignUp = vm::signUpAccount,
                        onResetPassword = vm::resetAccountPassword,
                        onLogout = vm::logoutAccount,
                        onRefresh = vm::refreshPartnerOverview,
                        onSilentRefresh = vm::refreshPartnerOverviewIfSignedIn,
                        onRotateKeyNow = vm::rotatePartnerKeyNow,
                        onRespondInvite = vm::respondToInvite,
                        onDecideRequest = vm::decideIncomingRequest,
                        onShowRecoveryCode = vm::loadRecoveryCodeForPartner,
                        onUnlinkDevice = vm::unlinkDeviceAsPartner,
                        onRenameDevice = vm::renameLinkedDevice,
                        onDeleteAlert = vm::deleteAlert,
                        onDeleteAllAlerts = vm::deleteAllAlerts,
                        onUpgradeToBoth = vm::upgradePartnerOnlyToBoth,
                        onShowToast = vm::showToast
                    )
                }
            }
            AnimatedVisibility(
                visible = toast != null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp, start = 20.dp, end = 20.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (p.isDark) Color(0xE6111B2E) else Color(0xF20F172A))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                        .clickable { vm.clearToast() }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(toast.orEmpty(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
            if (showUpdateDialog) {
                UpdateAvailableDialog(
                    status = updateStatus,
                    onUpdateNow = vm::installAvailableUpdate,
                    onDismiss = vm::dismissUpdateDialog
                )
            }
            if (showNotificationsDialog) {
                NotificationsDialog(
                    overview = overview,
                    signedIn = isSignedIn,
                    onDismiss = { showNotificationsDialog = false },
                    onRefresh = { vm.refreshPartnerOverview() },
                    onMarkAllRead = vm::markAllAlertsRead,
                    onDeleteAlert = vm::deleteAlert,
                    onDeleteAllAlerts = vm::deleteAllAlerts,
                    onOpenPartnerHub = {
                        showNotificationsDialog = false
                        vm.refreshPartnerOverview()
                    }
                )
            }
        }
        return
    }

    val navItems = remember {
        listOf(
            NavTabItem("home", "الرئيسية", Icons.Rounded.Home),
            NavTabItem("blocks", "الحظر", Icons.Rounded.Shield),
            NavTabItem("focus", "التركيز", Icons.Rounded.Schedule),
            NavTabItem("partner", "شريك الأمان", Icons.Rounded.Groups)
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AuroraBackdrop()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .then(if (showPartnerAuthScreen) Modifier.semantics { invisibleToUser() } else Modifier)
        ) {
            // Floating Glass Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.qayd_app_icon),
                        contentDescription = "قيد",
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "قيد",
                            color = p.textPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        val activeText = when {
                            !health.protectionEnabled -> "الحماية متوقفة مؤقتاً"
                            health.deviceOwnerActive && health.accessibilityEnabled -> "قفل أقصى + حارس نشط"
                            health.accessibilityEnabled && health.deviceAdminActive -> "الحماية نشطة ومحصّنة"
                            health.accessibilityEnabled -> "الحارس نشط"
                            else -> "يتطلب تفعيل الأذونات"
                        }
                        val dotColor = when {
                            !health.protectionEnabled -> p.danger
                            health.accessibilityEnabled -> p.accentEmerald
                            else -> p.danger
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(activeText, color = p.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val lockText = if (pending.isNotEmpty()) "${pending.size} معلّق" else if (health.lockArmed) "مقفلة" else "مفتوحة"
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.chipBg)
                            .border(1.dp, p.glassBorder, CircleShape)
                            .clickable { selectedTab = "partner" }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (health.lockArmed) p.accentEmerald else p.amber)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(lockText, color = p.textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    }

                    NotificationsGlassBtn(
                        count = notificationCount,
                        onClick = {
                            if (isSignedIn) vm.refreshPartnerOverviewIfSignedIn()
                            showNotificationsDialog = true
                        }
                    )
                    UpdateGlassBtn(
                        status = updateStatus,
                        onClick = { vm.checkForAppUpdate(silent = false) }
                    )
                    CircleGlassBtn(
                        icon = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = "دليل",
                        onClick = { showGuide = true }
                    )
                    CircleGlassBtn(
                        icon = if (cfg.darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "المظهر",
                        onClick = { vm.toggleTheme() }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val forward = tabOrder.indexOf(selectedTab) >= tabOrder.indexOf(previousTab)
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = { qaydTabTransition(forward = forward) },
                    label = "tab_content"
                ) { tab ->
                    when (tab) {
                        "home" -> HomeScreen(
                            cfg = cfg,
                            health = health,
                            pending = pending,
                            busy = busy,
                            onToggle = { field, value, label -> vm.setBoolToggle(field, value, label) },
                            onCancelChallenge = vm::cancelChallenge,
                            onUpdateBlocklist = vm::updateAdultBlocklist,
                            onSaveQuote = vm::updateMotivationalMessage,
                            onSetShowBlockScreen = vm::setShowBlockScreen,
                            onSetCountdown = vm::setCountdownSeconds,
                            onSaveRedirect = vm::setRedirectUrl,
                            onStartUninstallDays = vm::startUninstallProtection,
                            onRequestAccessibility = onRequestAccessibility,
                            onRequestDeviceAdmin = onRequestDeviceAdmin,
                            onRequestBatteryIgnore = onRequestBatteryIgnore,
                            onRequestOverlay = onRequestOverlay,
                            onRestoreProtection = vm::restoreProtectionNow
                        )
                        "blocks" -> BlocksScreen(
                            cfg = cfg,
                            apps = apps,
                            pending = pending,
                            onSaveKeywordRule = vm::addOrUpdateKeywordRule,
                            onToggleKeywordRule = vm::requestToggleKeywordRule,
                            onDeleteKeywordRule = vm::requestDeleteKeywordRule,
                            onAddDomain = vm::addDomainImmediate,
                            onRemoveDomain = vm::requestRemoveDomain,
                            onAddApp = vm::addBlockedAppImmediate,
                            onRemoveApp = vm::requestRemoveApp,
                            onAddBrowser = vm::addAllowedBrowserImmediate,
                            onRemoveBrowser = vm::requestRemoveAllowedBrowser,
                            onAddDomainEx = vm::requestAddDomainException,
                            onRemoveDomainEx = vm::requestRemoveDomainException,
                            onAddAppEx = vm::requestAddAppException,
                            onRemoveAppEx = vm::requestRemoveAppException,
                            onCancelChallenge = vm::cancelChallenge
                        )
                        "focus" -> FocusScreen(
                            cfg = cfg,
                            apps = apps,
                            pending = pending,
                            onToggleForce = { enable ->
                                if (enable) vm.enableDeepFocusNow()
                                else vm.setBoolToggle("focusModeForceEnabled", false, "إيقاف التركيز العميق")
                            },
                            onSetDefaultMins = vm::setFocusDefaultMinutes,
                            onAddSchedule = vm::addFocusScheduleImmediate,
                            onEnableSchedule = vm::enableFocusSchedule,
                            onDisableSchedule = vm::requestDisableFocusSchedule,
                            onDeleteSchedule = vm::requestDeleteFocusSchedule,
                            onCancelChallenge = vm::cancelChallenge,
                            newId = vm::newScheduleId
                        )
                        "partner_hub" -> PartnerHubScreen(
                            cfg = cfg,
                            overview = overview,
                            busy = busy,
                            isPartnerOnlyShell = false,
                            accountLocked = vm.isAccountChangeLocked(),
                            onLogin = vm::loginAccount,
                            onSignUp = vm::signUpAccount,
                            onResetPassword = vm::resetAccountPassword,
                            onLogout = vm::logoutAccount,
                            onRefresh = vm::refreshPartnerOverview,
                            onSilentRefresh = vm::refreshPartnerOverviewIfSignedIn,
                            onRotateKeyNow = vm::rotatePartnerKeyNow,
                            onRespondInvite = vm::respondToInvite,
                            onDecideRequest = vm::decideIncomingRequest,
                            onShowRecoveryCode = vm::loadRecoveryCodeForPartner,
                            onUnlinkDevice = vm::unlinkDeviceAsPartner,
                            onRenameDevice = vm::renameLinkedDevice,
                            onDeleteAlert = vm::deleteAlert,
                            onDeleteAllAlerts = vm::deleteAllAlerts,
                            onUpgradeToBoth = {},
                            onShowToast = vm::showToast
                        )
                        else -> PartnerScreen(
                            cfg = cfg,
                            health = health,
                            pending = pending,
                            busy = busy,
                            onOpenAuthScreen = {
                                vm.resetPartnerAuthUiState()
                                showPartnerAuthScreen = true
                            },
                            onSendPartnerInvite = vm::sendPartnerInviteFromThisPhone,
                            onCancelPartnerInvite = vm::cancelPartnerInviteFromThisPhone,
                            onSyncNow = vm::syncProtectedDeviceNow,
                            onRegenerateRecoveryCode = vm::regenerateRecoveryCodeToPartner,
                            onRequestUnlinkPartner = vm::requestUnlinkPartner,
                            onRequestSwitchMode = vm::requestSwitchAccountabilityMode,
                            onOpenPartnerHub = {
                                previousTab = selectedTab
                                selectedTab = "partner_hub"
                            },
                            onSaveAndArmPin = vm::savePartnerPinAndArm,
                            onActivateAndArmDelay = vm::activateTimeDelayAndArm,
                            onToggleTamperAlert = { vm.setBoolToggle("notifyPartnerOnTamper", it, "تنبيه الشريك عند العبث") },
                            onVerifyChallenge = vm::verifyChallenge,
                            onCancelChallenge = vm::cancelChallenge,
                            onUseRecoveryCode = vm::useRecoveryCode,
                            onRequestUninstall = vm::requestUninstall,
                            onShowToast = vm::showToast
                        )
                    }
                }
            }

            Box(modifier = Modifier.navigationBarsPadding()) {
                FloatingNavCapsule(
                    items = navItems,
                    selectedId = selectedTab,
                    onSelect = {
                        previousTab = selectedTab
                        selectedTab = it
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = toast != null,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp, start = 20.dp, end = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (p.isDark) Color(0xE6111B2E) else Color(0xF20F172A))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                    .clickable { vm.clearToast() }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = toast.orEmpty(),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (showGuide) {
            SetupWizardDialog(
                health = health,
                onRequestAccessibility = onRequestAccessibility,
                onRequestDeviceAdmin = onRequestDeviceAdmin,
                onRequestBatteryIgnore = onRequestBatteryIgnore,
                onDismiss = {
                    showGuide = false
                    vm.completeOnboarding()
                    onRequestNotifications()
                }
            )
        }

        if (showUpdateDialog) {
            UpdateAvailableDialog(
                status = updateStatus,
                onUpdateNow = vm::installAvailableUpdate,
                onDismiss = vm::dismissUpdateDialog
            )
        }

        if (showNotificationsDialog) {
            NotificationsDialog(
                overview = overview,
                signedIn = isSignedIn,
                onDismiss = { showNotificationsDialog = false },
                onRefresh = { vm.refreshPartnerOverview() },
                onMarkAllRead = vm::markAllAlertsRead,
                onDeleteAlert = vm::deleteAlert,
                onDeleteAllAlerts = vm::deleteAllAlerts,
                onOpenPartnerHub = {
                    showNotificationsDialog = false
                    previousTab = selectedTab
                    selectedTab = "partner_hub"
                    vm.refreshPartnerOverview()
                }
            )
        }

        pendingSendConfirm?.let { reqConfirm ->
            ConfirmSendRequestDialog(
                request = reqConfirm,
                mode = cfg.accountability.mode,
                partnerEmail = cfg.accountability.partnerAccountEmail,
                onConfirm = vm::confirmPendingSend,
                onDismiss = vm::dismissPendingSendConfirm
            )
        }

        // Separate full-screen account sign-in, sign-up & confirmation modal sheet
        AnimatedVisibility(
            visible = showPartnerAuthScreen,
            enter = qaydSheetEnter(),
            exit = qaydSheetExit(),
            modifier = Modifier.fillMaxSize()
        ) {
            PartnerAccountAuthScreen(
                authState = authUiState,
                busy = busy,
                initialEmail = cfg.accountability.ownerAccountEmail,
                onLogin = vm::loginAccount,
                onSignUp = vm::signUpAccount,
                onResetPassword = vm::resetAccountPassword,
                onResetState = vm::resetPartnerAuthUiState,
                onCancel = {
                    vm.resetPartnerAuthUiState()
                    showPartnerAuthScreen = false
                },
                onCompleted = {
                    vm.resetPartnerAuthUiState()
                    showPartnerAuthScreen = false
                }
            )
        }
    }
}

@Composable
private fun NotificationsGlassBtn(
    count: Int,
    onClick: () -> Unit
) {
    val p = LocalQaydPalette.current
    val hasNotifications = count > 0
    val pulseTransition = rememberInfiniteTransition(label = "notif_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "notif_pulse_val"
    )

    Box(
        modifier = Modifier.size(34.dp),
        contentAlignment = Alignment.Center
    ) {
        // Soft pulsing emerald halo ring when notifications exist
        if (hasNotifications) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .graphicsLayer {
                        val s = 1f + pulse * 0.24f
                        scaleX = s
                        scaleY = s
                        alpha = 0.55f * (1f - pulse * 0.7f)
                    }
                    .clip(CircleShape)
                    .background(p.accentEmerald.copy(alpha = 0.45f))
            )
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(
                    if (hasNotifications) p.accentEmerald.copy(alpha = 0.14f + pulse * 0.18f) else p.chipBg
                )
                .border(
                    width = if (hasNotifications) 1.5.dp else 1.dp,
                    color = if (hasNotifications) p.accentEmerald.copy(alpha = 0.55f + pulse * 0.45f) else p.glassBorder,
                    shape = CircleShape
                )
                .liquidClickable(pressedScale = 0.90f, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (hasNotifications) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications,
                contentDescription = "الإشعارات",
                tint = if (hasNotifications) p.accentEmerald else p.textPrimary,
                modifier = Modifier.size(17.dp)
            )
        }
        if (hasNotifications) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(CircleShape)
                    .background(p.accentEmerald)
                    .border(1.dp, if (p.isDark) Color(0xFF0A1424) else Color.White, CircleShape)
                    .padding(horizontal = 4.dp, vertical = 0.5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (count > 9) "9+" else count.toString(),
                    color = Color.White,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun NotificationsDialog(
    overview: PartnerOverview,
    signedIn: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onMarkAllRead: () -> Unit,
    onDeleteAlert: (String) -> Unit,
    onDeleteAllAlerts: () -> Unit,
    onOpenPartnerHub: () -> Unit
) {
    val p = LocalQaydPalette.current
    val unreadAlerts = overview.alerts.filter { !it.isRead }
    val totalCount = overview.invites.size + overview.pendingRequests.size + unreadAlerts.size
    var confirmClearAll by remember { mutableStateOf(false) }

    QaydGlassDialog(
        title = "الإشعارات والتنبيهات",
        subtitle = if (totalCount > 0) "لديك $totalCount إشعار غير مقروء" else "لا توجد إشعارات جديدة",
        onDismiss = onDismiss,
        maxContentHeight = 460.dp,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PillButton("إغلاق", onClick = onDismiss, tone = PillTone.SOFT, modifier = Modifier.weight(1f))
                if (signedIn) {
                    PillButton("لوحة الشريك", onClick = onOpenPartnerHub, tone = PillTone.EMERALD, modifier = Modifier.weight(1.3f))
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!signedIn) {
                Text(
                    "سجّل الدخول بحساب قيد من صفحة شريك الأمان لتصلك إشعارات الطلبات والتنبيهات هنا.",
                    color = p.textSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp
                )
            } else if (overview.invites.isEmpty() && overview.pendingRequests.isEmpty() && overview.alerts.isEmpty()) {
                Text(
                    "كل شيء هادئ الآن — لا توجد دعوات أو طلبات أو تنبيهات.",
                    color = p.textMuted,
                    fontSize = 12.5.sp
                )
                PillButton("تحديث الآن", onClick = onRefresh, tone = PillTone.SOFT, compact = true)
            } else {
                if (overview.invites.isNotEmpty()) {
                    Text("دعوات الربط (${overview.invites.size})", color = p.accentViolet, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    overview.invites.forEach { inv ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.accentViolet.copy(alpha = 0.12f))
                                .border(1.dp, p.accentViolet.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                                .liquidClickable(pressedScale = 0.98f, onClick = onOpenPartnerHub)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LiquidIconBadge(Icons.Rounded.Groups, p.accentViolet, size = 32.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(inv.deviceName, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(inv.ownerEmail, color = p.textMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }

                if (overview.pendingRequests.isNotEmpty()) {
                    Text("طلبات تنتظر قرارك (${overview.pendingRequests.size})", color = p.accentEmerald, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    overview.pendingRequests.forEach { req ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.accentEmerald.copy(alpha = 0.12f))
                                .border(1.dp, p.accentEmerald.copy(alpha = 0.32f), RoundedCornerShape(14.dp))
                                .liquidClickable(pressedScale = 0.98f, onClick = onOpenPartnerHub)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LiquidIconBadge(Icons.Rounded.NotificationsActive, p.accentEmerald, size = 32.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(req.actionLabel, color = p.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                Text("${req.deviceName} · ${req.requestCode}", color = p.textMuted, fontSize = 10.5.sp)
                            }
                        }
                    }
                }

                if (overview.alerts.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("التنبيهات الأمنية (${overview.alerts.size})", color = p.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (unreadAlerts.isNotEmpty()) {
                                TextButton(onClick = onMarkAllRead) {
                                    Text("تحديد كمقروء", color = p.accentEmerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            TextButton(onClick = { confirmClearAll = true }) {
                                Text("حذف الكل", color = p.danger, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    overview.alerts.take(15).forEach { a ->
                        val tint = if (a.severity == "critical") p.danger else if (a.severity == "info") p.accentSky else p.amber
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (!a.isRead) p.accentEmerald.copy(alpha = 0.08f) else p.chipBg)
                                .border(1.dp, if (!a.isRead) p.accentEmerald.copy(alpha = 0.32f) else p.glassBorderSoft, RoundedCornerShape(14.dp))
                                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            LiquidIconBadge(Icons.Rounded.NotificationsActive, tint, size = 30.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(a.title, color = p.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                Text("${a.deviceName}: ${a.body}", color = p.textSecondary, fontSize = 11.sp, lineHeight = 16.sp)
                            }
                            IconButton(
                                onClick = { onDeleteAlert(a.id) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "حذف الإشعار",
                                    tint = p.danger,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("حذف جميع الإشعارات", fontWeight = FontWeight.Bold) },
            text = { Text("هل تريد حذف جميع الإشعارات والتنبيهات نهائياً؟") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAll = false
                    onDeleteAllAlerts()
                }) { Text("نعم، حذف الكل", color = p.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmClearAll = false }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun UpdateGlassBtn(
    status: UpdateStatus,
    onClick: () -> Unit
) {
    val p = LocalQaydPalette.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(p.chipBg)
            .border(
                width = 1.dp,
                color = if (status.updateAvailable && status.verified) p.accentEmerald.copy(alpha = 0.7f) else p.glassBorder,
                shape = CircleShape
            )
            .liquidClickable(enabled = !status.checking, pressedScale = 0.90f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (status.checking) {
            CircularProgressIndicator(
                color = p.accentEmerald,
                strokeWidth = 2.dp,
                modifier = Modifier.size(15.dp)
            )
        } else {
            Icon(
                Icons.Rounded.SystemUpdateAlt,
                contentDescription = "التحقق من التحديثات",
                tint = if (status.updateAvailable && status.verified) p.accentEmerald else p.textPrimary,
                modifier = Modifier.size(17.dp)
            )
        }
        if (status.updateAvailable && status.verified && !status.checking) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(p.accentEmerald)
                    .border(1.dp, p.chipBg, CircleShape)
            )
        }
    }
}

@Composable
private fun UpdateAvailableDialog(
    status: UpdateStatus,
    onUpdateNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalQaydPalette.current
    val sizeMb = if (status.apkSize > 0L) String.format("%.1f MB", status.apkSize / (1024.0 * 1024.0)) else ""
    AlertDialog(
        onDismissRequest = { if (!status.downloading) onDismiss() },
        containerColor = if (p.isDark) Color(0xF2101A2C) else Color(0xF7FFFFFF),
        titleContentColor = p.textPrimary,
        textContentColor = p.textSecondary,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.SystemUpdateAlt,
                    contentDescription = null,
                    tint = p.accentEmerald,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "تحديث جديد متاح",
                    color = p.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "الإصدار الحالي: ${status.currentVersion}  ←  الجديد: ${status.latestVersion}" +
                        if (sizeMb.isNotBlank()) "  ($sizeMb)" else "",
                    color = p.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )

                if (status.verified) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(p.accentEmerald.copy(alpha = 0.14f))
                            .border(1.dp, p.accentEmerald.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = p.accentEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "تم التحقق من التوقيع الرقمي الرسمي (ECDSA P-256)",
                            color = p.accentEmerald,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (status.notes.isNotBlank()) {
                    Text(
                        status.notes,
                        color = p.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }

                if (status.downloading) {
                    Spacer(Modifier.height(2.dp))
                    LinearProgressIndicator(
                        progress = { (status.progressPct / 100f).coerceIn(0f, 1f) },
                        color = p.accentEmerald,
                        trackColor = p.glassBorder,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                    )
                    Text(
                        "جارٍ التنزيل والتحقق من البصمة... ${status.progressPct}%",
                        color = p.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (status.readyToInstall && !status.downloading) {
                    Text(
                        "تم تنزيل ملف التحديث والتحقق من سلامته بنجاح ✓",
                        color = p.accentEmerald,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (status.error.isNotBlank()) {
                    Text(
                        status.error,
                        color = p.danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onUpdateNow,
                enabled = !status.downloading,
                colors = ButtonDefaults.buttonColors(containerColor = p.accentEmerald, contentColor = Color.White)
            ) {
                Text(
                    when {
                        status.downloading -> "جارٍ التنزيل..."
                        status.readyToInstall -> "تثبيت التحديث الآن"
                        status.error.isNotBlank() -> "إعادة المحاولة"
                        else -> "تحديث الآن"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !status.downloading) {
                Text("لاحقاً", color = p.textSecondary)
            }
        }
    )
}

@Composable
private fun ConfirmSendRequestDialog(
    request: PendingSendConfirm,
    mode: AccountabilityMode,
    partnerEmail: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalQaydPalette.current
    val isInvite = request is PendingSendConfirm.PartnerInvite
    val isDestructive = request is PendingSendConfirm.Challenge &&
        (request.action == "UNINSTALL" || request.action == "UNLINK_PARTNER")
    val accent = when {
        isDestructive -> p.danger
        request.isCritical -> p.amber
        else -> p.accentEmerald
    }
    val title = when {
        isInvite -> "تأكيد إرسال دعوة الربط"
        request.isCritical -> "تأكيد إرسال طلب حساس"
        else -> "هل تريد إرسال هذا الطلب؟"
    }
    val subtitle = when {
        isInvite -> "سيُرسل طلب ربط إلى بريد شريك الأمان"
        mode == AccountabilityMode.MOBILE_APP && partnerEmail.isNotBlank() ->
            "سيُرسل إلى شريك الأمان ($partnerEmail)"
        mode == AccountabilityMode.MOBILE_APP ->
            "سيُرسل الطلب إلى شريك الأمان للموافقة أو الرفض"
        mode == AccountabilityMode.PARTNER_PIN ->
            "سيُضاف للطلبات المعلّقة بانتظار رمز الشريك"
        else -> "سيبدأ مؤقت التهدئة المحمي لهذا الطلب"
    }
    val confirmLabel = when {
        isInvite -> "نعم، إرسال الدعوة"
        else -> "نعم، إرسال الطلب"
    }
    val hint = if (isInvite) {
        "تأكد من صحة البريد الإلكتروني قبل الإرسال."
    } else {
        "لن يتغيّر أي خيار الآن — ويمكنك إلغاء الطلب في أي وقت قبل الموافقة."
    }

    QaydGlassDialog(
        title = title,
        subtitle = subtitle,
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PillButton(
                    text = "تراجع",
                    onClick = onDismiss,
                    tone = PillTone.SOFT,
                    modifier = Modifier.weight(1f)
                )
                PillButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    tone = if (isDestructive) PillTone.DANGER else PillTone.EMERALD,
                    modifier = Modifier.weight(1.4f)
                )
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.5.dp, accent.copy(alpha = 0.42f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (request.isCritical) Icons.Rounded.GppMaybe else Icons.AutoMirrored.Rounded.Send,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(28.dp)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.copy(alpha = 0.08f))
                    .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = request.detail,
                    color = p.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )
            }
            Text(
                text = hint,
                color = p.textMuted,
                fontSize = 11.5.sp,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun CircleGlassBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val p = LocalQaydPalette.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(p.chipBg)
            .border(1.dp, p.glassBorder, CircleShape)
            .liquidClickable(pressedScale = 0.90f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = p.textPrimary, modifier = Modifier.size(17.dp))
    }
}
