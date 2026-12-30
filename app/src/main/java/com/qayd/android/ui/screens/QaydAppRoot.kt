package com.qayd.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.R
import com.qayd.android.core.model.AppRole
import com.qayd.android.core.security.UpdateStatus
import com.qayd.android.ui.QaydViewModel
import com.qayd.android.ui.components.AuroraBackdrop
import com.qayd.android.ui.components.FloatingNavCapsule
import com.qayd.android.ui.components.NavTabItem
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
    var showGuide by remember(cfg.appRole, cfg.onboardingCompleted) {
        mutableStateOf(!isPartnerOnly && !cfg.onboardingCompleted)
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
                            Text("قَيد — شريك الأمان", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            Text("وضع استقبال الطلبات فقط", color = p.accentEmerald, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                        onLogin = vm::loginAccount,
                        onSignUp = vm::signUpAccount,
                        onResetPassword = vm::resetAccountPassword,
                        onLogout = vm::logoutAccount,
                        onRefresh = vm::refreshPartnerOverview,
                        onRotateKeyNow = vm::rotatePartnerKeyNow,
                        onRespondInvite = vm::respondToInvite,
                        onDecideRequest = vm::decideIncomingRequest,
                        onShowRecoveryCode = vm::loadRecoveryCodeForPartner,
                        onUnlinkDevice = vm::unlinkDeviceAsPartner,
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
                        contentDescription = "قَيد",
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "قَيد",
                            color = p.textPrimary,
                            fontSize = 18.sp,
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val lockText = if (pending.isNotEmpty()) "${pending.size} معلّق" else if (health.lockArmed) "مقفلة" else "مفتوحة"
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.chipBg)
                            .border(1.dp, p.glassBorder, CircleShape)
                            .clickable { selectedTab = "partner" }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (health.lockArmed) p.accentEmerald else p.amber)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(lockText, color = p.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }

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
                            onLogin = vm::loginAccount,
                            onSignUp = vm::signUpAccount,
                            onResetPassword = vm::resetAccountPassword,
                            onLogout = vm::logoutAccount,
                            onRefresh = vm::refreshPartnerOverview,
                            onRotateKeyNow = vm::rotatePartnerKeyNow,
                            onRespondInvite = vm::respondToInvite,
                            onDecideRequest = vm::decideIncomingRequest,
                            onShowRecoveryCode = vm::loadRecoveryCodeForPartner,
                            onUnlinkDevice = vm::unlinkDeviceAsPartner,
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
private fun UpdateGlassBtn(
    status: UpdateStatus,
    onClick: () -> Unit
) {
    val p = LocalQaydPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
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
                modifier = Modifier.size(16.dp)
            )
        } else {
            Icon(
                Icons.Rounded.SystemUpdateAlt,
                contentDescription = "التحقق من التحديثات",
                tint = if (status.updateAvailable && status.verified) p.accentEmerald else p.textPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
        if (status.updateAvailable && status.verified && !status.checking) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(8.dp)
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
private fun CircleGlassBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val p = LocalQaydPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(p.chipBg)
            .border(1.dp, p.glassBorder, CircleShape)
            .liquidClickable(pressedScale = 0.90f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = p.textPrimary, modifier = Modifier.size(18.dp))
    }
}
