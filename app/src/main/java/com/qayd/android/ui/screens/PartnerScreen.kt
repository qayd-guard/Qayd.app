package com.qayd.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.core.model.AccountabilityMode
import com.qayd.android.core.model.PendingChallenge
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.core.security.AccountabilityManager
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.ui.HealthState
import com.qayd.android.ui.PendingMatcher
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.LiquidIconBadge
import com.qayd.android.ui.components.PendingCancelBadge
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.components.QaydGlassDialog
import com.qayd.android.ui.components.QaydSprings
import com.qayd.android.ui.components.QaydTextField
import com.qayd.android.ui.components.QaydToggleRow
import com.qayd.android.ui.components.liquidClickable
import com.qayd.android.ui.theme.LocalQaydPalette
import kotlinx.coroutines.delay

/**
 * Protected Device Accountability Screen — 3 modes:
 *   1. MOBILE_APP (dedicated full-screen account sign-in/sign-up/confirmation!)
 *   2. PARTNER_PIN (offline PBKDF2 PIN)
 *   3. TIME_DELAY (offline monotonic cooldown timer)
 *
 * Clean, uncluttered UX:
 * - While UNARMED: shows all 3 mode cards to choose and explicitly confirm one.
 * - Once ARMED: hides the other 2 unselected methods completely and displays ONLY the active
 *   method's calm status card + a single "تغيير طريقة الأمان" button that opens a dialog
 *   to request switching via the CURRENT armed method!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartnerScreen(
    cfg: QaydConfig,
    health: HealthState,
    pending: List<PendingChallenge>,
    busy: Boolean,
    onOpenAuthScreen: () -> Unit,
    onSendPartnerInvite: (String, String) -> Unit,
    onCancelPartnerInvite: () -> Unit,
    onSyncNow: () -> Unit,
    onRegenerateRecoveryCode: () -> Unit,
    onRequestUnlinkPartner: () -> Unit,
    onRequestSwitchMode: (AccountabilityMode) -> Unit,
    onOpenPartnerHub: () -> Unit,
    onSaveAndArmPin: (String, String) -> Unit,
    onActivateAndArmDelay: (Int) -> Unit,
    onToggleTamperAlert: (Boolean) -> Unit,
    onVerifyChallenge: (String, String) -> Unit,
    onCancelChallenge: (String) -> Unit,
    onUseRecoveryCode: (String) -> Unit,
    onRequestUninstall: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val p = LocalQaydPalette.current
    val ctx = LocalContext.current
    val acc = cfg.accountability

    var draftMode by remember(health.lockArmed, acc.mode) { mutableStateOf(acc.mode) }
    var inviteEmail by remember(acc.partnerAccountEmail) { mutableStateOf(acc.partnerAccountEmail) }
    var partnerName by remember(acc.partnerName) { mutableStateOf(acc.partnerName) }
    var partnerPin by remember { mutableStateOf("") }
    var selectedDelay by remember(acc.timeDelayMinutes) { mutableIntStateOf(acc.timeDelayMinutes) }
    var confirmDelayDialog by remember { mutableStateOf(false) }
    var confirmPinDialog by remember { mutableStateOf(false) }
    var confirmUninstallDialog by remember { mutableStateOf(false) }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var showSwitchMethodDialog by remember { mutableStateOf(false) }
    var showExtendDelayRow by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(pending.size) {
        while (pending.isNotEmpty()) {
            delay(1000)
            tick++
        }
    }

    // Auto-poll Supabase while waiting for partner invite acceptance or pending decisions
    val shouldAutoSync = acc.deviceTokenEnc.isNotBlank() && (
        acc.partnerLinkStatus == "pending" ||
            (acc.mode == AccountabilityMode.MOBILE_APP && pending.isNotEmpty())
        )
    LaunchedEffect(shouldAutoSync) {
        while (shouldAutoSync) {
            delay(8_000)
            onSyncNow()
        }
    }

    fun modeTitle(m: AccountabilityMode): String = when (m) {
        AccountabilityMode.MOBILE_APP -> "تطبيق قَيد"
        AccountabilityMode.PARTNER_PIN -> "رمز شريك الأمان"
        AccountabilityMode.TIME_DELAY -> "مؤقت التهدئة"
    }

    fun modeIcon(m: AccountabilityMode): ImageVector = when (m) {
        AccountabilityMode.MOBILE_APP -> Icons.Rounded.PhoneAndroid
        AccountabilityMode.PARTNER_PIN -> Icons.Rounded.Key
        AccountabilityMode.TIME_DELAY -> Icons.Rounded.Timer
    }

    fun modeSubtitle(m: AccountabilityMode): String = when (m) {
        AccountabilityMode.MOBILE_APP -> "طلبات فورية بـ سماح / رفض من جوال شريكك"
        AccountabilityMode.PARTNER_PIN -> "رمز سري محفوظ لدى الشريك (يعمل بدون إنترنت)"
        AccountabilityMode.TIME_DELAY -> "مهلة تهدئة محمية ضد تغيير الساعة"
    }

    val unlinkPending = PendingMatcher.findForAction(pending, "UNLINK_PARTNER")
    val uninstallPending = PendingMatcher.findForAction(pending, "UNINSTALL")
    val switchPending = PendingMatcher.findForAction(pending, "SWITCH_ACCOUNTABILITY_MODE")
    val tamperAlertPending = PendingMatcher.findForFlag(pending, "notifyPartnerOnTamper")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "partner_header") {
            Text("شريك الأمان وفك القفل", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                if (health.lockArmed) "تم قفل طريقة الأمان النشطة وإخفاء الطرق الأخرى للحفاظ على البساطة والأمان."
                else "اختر طريقة أمان واحدة وفعّلها صراحةً لحماية إعداداتك.",
                color = p.textMuted,
                fontSize = 12.sp
            )
        }

        if (health.lockArmed) {
            // ==================== ARMED: ONLY the active method card! ====================
            item(key = "partner_armed_only") {
                val activeSubtitle = when (acc.mode) {
                    AccountabilityMode.MOBILE_APP -> acc.partnerAccountEmail.ifBlank { "شريك مرتبط" }
                    AccountabilityMode.PARTNER_PIN -> acc.partnerName.ifBlank { "رمز سري محفوظ لدى شريك الأمان" }
                    AccountabilityMode.TIME_DELAY -> "المهلة الحالية: ${AccountabilityManager.formatDuration(acc.timeDelayMinutes * 60L)}"
                }
                LiquidGlassCard(strong = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidIconBadge(modeIcon(acc.mode), p.accentEmerald, size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = modeTitle(acc.mode),
                                    color = p.textPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.accentEmerald.copy(alpha = 0.16f))
                                        .border(1.dp, p.accentEmerald.copy(alpha = 0.4f), CircleShape)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Lock, null, tint = p.accentEmerald, modifier = Modifier.size(11.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text("مفعّلة ومقفلة", color = p.accentEmerald, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(activeSubtitle, color = p.textSecondary, fontSize = 12.5.sp)
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    when (acc.mode) {
                        AccountabilityMode.MOBILE_APP -> {
                            Text(
                                "أي تعطيل أو حذف أو تعديل مخفّف يرسل طلباً فورياً إلى شريك الأمان للموافقة أو الرفض.",
                                color = p.textMuted,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                            Spacer(Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PillButton("مزامنة الآن", onClick = onSyncNow, tone = PillTone.SOFT, compact = true, enabled = !busy)
                                PillButton("تجديد رمز الطوارئ", onClick = onRegenerateRecoveryCode, tone = PillTone.SOFT, compact = true, enabled = !busy)
                                PillButton("طلب فك الارتباط", onClick = onRequestUnlinkPartner, tone = PillTone.DANGER, compact = true, enabled = !busy)
                            }
                            AnimatedVisibility(
                                visible = unlinkPending != null,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                unlinkPending?.let { ch ->
                                    Box(modifier = Modifier.padding(top = 8.dp)) {
                                        PendingCancelBadge(
                                            label = PendingMatcher.badgeLabel(ch),
                                            onCancel = { onCancelChallenge(ch.requestId) }
                                        )
                                    }
                                }
                            }
                        }

                        AccountabilityMode.PARTNER_PIN -> {
                            Text(
                                "يُطلب رمز شريك الأمان السري عند أي تعطيل أو حذف أو تحويل لطريقة أخرى. تم إخفاء الطرق الأخرى للحفاظ على ترتيب الواجهة.",
                                color = p.textMuted,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }

                        AccountabilityMode.TIME_DELAY -> {
                            Text(
                                "أي تعطيل أو حذف أو تحويل لطريقة أخرى يتطلب انتظار انتهاء المهلة المحمية ضد تغيير الساعة.",
                                color = p.textMuted,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                            Spacer(Modifier.height(10.dp))
                            PillButton(
                                text = if (showExtendDelayRow) "إخفاء خيارات زيادة المهلة" else "زيادة مدة المهلة (أطول فقط)",
                                onClick = { showExtendDelayRow = !showExtendDelayRow },
                                tone = PillTone.SOFT,
                                compact = true
                            )
                            AnimatedVisibility(
                                visible = showExtendDelayRow,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Column(modifier = Modifier.padding(top = 10.dp)) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(60 to "ساعة", 360 to "6 ساعات", 1440 to "24 ساعة", 4320 to "3 أيام")
                                            .filter { it.first > acc.timeDelayMinutes }
                                            .forEach { (m, lbl) ->
                                                val active = selectedDelay == m
                                                val bg by animateColorAsState(if (active) p.accentSky else p.chipBg, label = "td_ext_bg")
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(bg)
                                                        .border(1.dp, if (active) Color.Transparent else p.glassBorder, CircleShape)
                                                        .liquidClickable(pressedScale = 0.92f) { selectedDelay = m }
                                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                                ) {
                                                    Text(lbl, color = if (active) Color.White else p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                    }
                                    if (selectedDelay > acc.timeDelayMinutes) {
                                        Spacer(Modifier.height(10.dp))
                                        PillButton(
                                            text = "تأكيد رفع المهلة إلى ${AccountabilityManager.formatDuration(selectedDelay * 60L)}",
                                            onClick = { confirmDelayDialog = true },
                                            compact = true
                                        )
                                    } else {
                                        Text(
                                            "أنت بالفعل على أعلى مدة متاحة.",
                                            color = p.textMuted,
                                            fontSize = 11.5.sp,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    DividerSoft()
                    Spacer(Modifier.height(12.dp))

                    // Single clean action to switch method later (requires verifying current armed method!)
                    if (switchPending != null) {
                        PendingCancelBadge(
                            label = PendingMatcher.badgeLabel(switchPending),
                            onCancel = { onCancelChallenge(switchPending.requestId) }
                        )
                    } else {
                        PillButton(
                            text = "تغيير طريقة الأمان",
                            icon = Icons.Rounded.SwapHoriz,
                            onClick = { showSwitchMethodDialog = true },
                            tone = PillTone.SOFT,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        } else {
            // ==================== UNARMED: Clean setup selector ====================
            item(key = "partner_status") {
                LiquidGlassCard(strong = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiquidIconBadge(Icons.Rounded.LockOpen, p.amber)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("غير مفعّل بعد — وضع الاختيار الحر", color = p.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("اختر الطريقة المناسبة بالأسفل ثم فعّلها صراحةً، وبعدها ستُخفى الطرق الأخرى لترتيب الواجهة.", color = p.textSecondary, fontSize = 11.5.sp)
                        }
                    }
                }
            }

            item(key = "partner_modes") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeCard(
                        title = "تطبيق قَيد",
                        sub = "الافتراضي",
                        icon = Icons.Rounded.PhoneAndroid,
                        selected = draftMode == AccountabilityMode.MOBILE_APP,
                        modifier = Modifier.weight(1f),
                        onClick = { draftMode = AccountabilityMode.MOBILE_APP }
                    )
                    ModeCard(
                        title = "رمز الشريك",
                        sub = "بدون إنترنت",
                        icon = Icons.Rounded.Key,
                        selected = draftMode == AccountabilityMode.PARTNER_PIN,
                        modifier = Modifier.weight(1f),
                        onClick = { draftMode = AccountabilityMode.PARTNER_PIN }
                    )
                    ModeCard(
                        title = "مؤقت تهدئة",
                        sub = "مؤقت محمي",
                        icon = Icons.Rounded.Timer,
                        selected = draftMode == AccountabilityMode.TIME_DELAY,
                        modifier = Modifier.weight(1f),
                        onClick = { draftMode = AccountabilityMode.TIME_DELAY }
                    )
                }
            }

            item(key = "partner_mode_panel") {
                LiquidGlassCard {
                    AnimatedContent(
                        targetState = draftMode,
                        transitionSpec = {
                            fadeIn(QaydSprings.SmoothFloat) togetherWith fadeOut(QaydSprings.SmoothFloat)
                        },
                        label = "partner_mode_content"
                    ) { targetMode ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            when (targetMode) {
                                AccountabilityMode.MOBILE_APP -> {
                                    Text("الربط بتطبيق قَيد على جوال شريكك", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(4.dp))
                                    val signedIn = acc.ownerAccountEmail.isNotBlank() && acc.deviceTokenEnc.isNotBlank()
                                    if (!signedIn) {
                                        Text(
                                            "سيتم فتح شاشة مستقلة لتسجيل الدخول أو إنشاء الحساب وتأكيده بالكامل قبل العودة إلى هنا. يمكنك استخدام نفس البريد لحماية أكثر من جوال أو لابتوب مع بقاء جهاز شريك واحد معتمد للموافقة.",
                                            color = p.textMuted,
                                            fontSize = 12.sp,
                                            lineHeight = 18.sp
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        PillButton(
                                            text = "تسجيل الدخول / إنشاء وتأكيد حساب",
                                            icon = Icons.Rounded.PhoneAndroid,
                                            onClick = onOpenAuthScreen,
                                            enabled = !busy,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else if (acc.partnerLinkStatus == "pending") {
                                        Text("بانتظار قبول الشريك: ${acc.partnerAccountEmail}", color = p.amber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text("يتحقق التطبيق تلقائياً كل ثوانٍ — فور قبول الشريك من جواله سيُقفل هذا الهاتف.", color = p.textMuted, fontSize = 11.5.sp)
                                        Spacer(Modifier.height(10.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            PillButton("تحقق الآن", onClick = onSyncNow, compact = true, enabled = !busy)
                                            PillButton("إلغاء الدعوة", onClick = onCancelPartnerInvite, tone = PillTone.SOFT, compact = true)
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "الحساب المؤكّد: ${acc.ownerAccountEmail}",
                                                color = p.accentEmerald,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (acc.partnerLinkStatus != "active") {
                                                PillButton(
                                                    text = "تغيير الحساب",
                                                    onClick = onOpenAuthScreen,
                                                    tone = PillTone.SOFT,
                                                    compact = true,
                                                    enabled = !busy
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        QaydTextField(
                                            value = inviteEmail,
                                            onValueChange = { inviteEmail = it },
                                            label = "بريد شريك الأمان (حساب آخر)",
                                            leadingIcon = Icons.Rounded.AlternateEmail,
                                            forceLtr = true
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        QaydTextField(
                                            value = partnerName,
                                            onValueChange = { partnerName = it },
                                            label = "اسم الشريك (اختياري)",
                                            leadingIcon = Icons.Rounded.Person
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        PillButton(
                                            text = "إرسال طلب الربط",
                                            onClick = { onSendPartnerInvite(inviteEmail, partnerName) },
                                            enabled = !busy,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }

                                AccountabilityMode.PARTNER_PIN -> {
                                    Text("إعداد رمز شريك الأمان (بدون إنترنت)", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text("أعطِ هاتفك لصديقك أو أحد والديك ليكتب رمزاً سرياً خاصاً به.", color = p.textMuted, fontSize = 11.5.sp)
                                    Spacer(Modifier.height(10.dp))
                                    QaydTextField(
                                        value = partnerName,
                                        onValueChange = { partnerName = it },
                                        label = "اسم الشريك (اختياري)",
                                        leadingIcon = Icons.Rounded.Person
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    QaydTextField(
                                        value = partnerPin,
                                        onValueChange = { partnerPin = it },
                                        label = "الرمز السري للشريك (6 خانات فأكثر)",
                                        isPassword = true,
                                        forceLtr = true,
                                        leadingIcon = Icons.Rounded.Key
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    PillButton(
                                        text = "حفظ وتفعيل رمز الشريك",
                                        onClick = {
                                            if (partnerPin.length < 6) onShowToast("يجب أن يتكون رمز الشريك من 6 خانات على الأقل.")
                                            else confirmPinDialog = true
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                AccountabilityMode.TIME_DELAY -> {
                                    Text("مؤقت التهدئة المحمي ضد تغيير الساعة", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text("مجرد تصفح هذه الصفحة لا يفعّل المؤقت — لن يُقفل التطبيق إلا عند ضغط زر التفعيل والتأكيد.", color = p.textMuted, fontSize = 11.5.sp)
                                    Spacer(Modifier.height(10.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(60 to "ساعة", 360 to "6 ساعات", 1440 to "24 ساعة", 4320 to "3 أيام").forEach { (m, lbl) ->
                                            val active = selectedDelay == m
                                            val bg by animateColorAsState(if (active) p.accentSky else p.chipBg, label = "td_bg")
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(bg)
                                                    .border(1.dp, if (active) Color.Transparent else p.glassBorder, CircleShape)
                                                    .liquidClickable(pressedScale = 0.92f) { selectedDelay = m }
                                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                                            ) {
                                                Text(lbl, color = if (active) Color.White else p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    PillButton(
                                        text = "تفعيل مؤقت التهدئة الآن",
                                        onClick = { confirmDelayDialog = true },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Tamper alert switch (shown when using Qayd App partner mode or unarmed)
        if (!health.lockArmed || acc.mode == AccountabilityMode.MOBILE_APP) {
            item(key = "partner_tamper") {
                LiquidGlassCard {
                    QaydToggleRow(
                        title = "تنبيه الشريك بالعبث داخل تطبيقه",
                        subtitle = "يرسل إشعاراً فورياً عند محاولة التعطيل أو 3 مخالفات خلال دقيقتين",
                        checked = cfg.notifyPartnerOnTamper,
                        onCheckedChange = onToggleTamperAlert,
                        pendingContent = tamperAlertPending?.let { ch ->
                            {
                                PendingCancelBadge(
                                    label = PendingMatcher.badgeLabel(ch),
                                    onCancel = { onCancelChallenge(ch.requestId) }
                                )
                            }
                        }
                    )
                }
            }
        }

        // Quick switch to Partner Hub (so a protected user can ALSO act as partner for others!)
        item(key = "partner_hub_link") {
            LiquidGlassCard(strong = false) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        LiquidIconBadge(Icons.Rounded.Groups, p.accentViolet, size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("هل أنت شريك أمان لغيرك؟", color = p.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text("افتح لوحة الأجهزة المرتبطة بك للرد بـ سماح / رفض", color = p.textMuted, fontSize = 11.sp)
                        }
                    }
                    PillButton("لوحة الشريك", onClick = onOpenPartnerHub, tone = PillTone.SOFT, compact = true)
                }
            }
        }

        // Pending Requests & Uninstall
        item(key = "partner_pending") {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("الطلبات المعلّقة وإزالة التطبيق", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("يمكنك إلغاء أي طلب من هنا أو من علامة X بجانب الخيار نفسه.", color = p.textMuted, fontSize = 11.5.sp)
                    }
                    PillButton("طلب إزالة قَيد", onClick = {
                        if (health.lockArmed) onRequestUninstall() else confirmUninstallDialog = true
                    }, tone = PillTone.DANGER, compact = true)
                }
                AnimatedVisibility(
                    visible = uninstallPending != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    uninstallPending?.let { ch ->
                        Box(modifier = Modifier.padding(top = 8.dp)) {
                            PendingCancelBadge(
                                label = PendingMatcher.badgeLabel(ch),
                                onCancel = { onCancelChallenge(ch.requestId) }
                            )
                        }
                    }
                }
                if (health.lockArmed && health.hasRecoveryCode) {
                    Spacer(Modifier.height(8.dp))
                    PillButton("انقطع الإنترنت؟ استخدام رمز الإنقاذ الاحتياطي", onClick = {
                        recoveryInput = ""
                        showRecoveryDialog = true
                    }, tone = PillTone.SOFT, compact = true)
                }
                Spacer(Modifier.height(10.dp))
                if (pending.isEmpty()) {
                    Text("لا توجد طلبات معلّقة حالياً.", color = p.textMuted, fontSize = 12.5.sp)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        pending.forEach { ch ->
                            var codeInput by remember(ch.requestId) { mutableStateOf("") }
                            val rem = remember(ch.requestId, tick) {
                                ClockGuard.remainingSeconds(ctx, ch.bootCountAtCreation, ch.readyAfterElapsedMs, ch.readyAtEpochSec)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(p.accentSky.copy(alpha = 0.08f))
                                    .border(1.dp, p.accentSky.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
                                    .padding(12.dp)
                            ) {
                                Text(ch.detail, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("رقم الطلب: ${ch.requestId}", color = p.textMuted, fontSize = 11.sp)
                                if (rem > 0L) {
                                    Text("المهلة المتبقية: ${AccountabilityManager.formatDuration(rem)}", color = p.amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                if (acc.mode == AccountabilityMode.MOBILE_APP) {
                                    Spacer(Modifier.height(6.dp))
                                    Text("بانتظار ضغط الشريك على «سماح» أو «رفض» في جواله.", color = p.accentSky, fontSize = 11.5.sp)
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PillButton("تحقق من القرار", onClick = onSyncNow, compact = true, enabled = !busy)
                                        PillButton("إلغاء الطلب", onClick = { onCancelChallenge(ch.requestId) }, tone = PillTone.SOFT, compact = true)
                                    }
                                } else {
                                    if (acc.mode == AccountabilityMode.PARTNER_PIN) {
                                        Spacer(Modifier.height(8.dp))
                                        QaydTextField(
                                            value = codeInput,
                                            onValueChange = { codeInput = it },
                                            label = "رمز الشريك السري الحالي",
                                            isPassword = true,
                                            forceLtr = true,
                                            leadingIcon = Icons.Rounded.Key
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PillButton("تأكيد وتنفيذ", onClick = { onVerifyChallenge(ch.requestId, codeInput) }, compact = true, enabled = rem == 0L)
                                        PillButton("إلغاء الطلب", onClick = { onCancelChallenge(ch.requestId) }, tone = PillTone.SOFT, compact = true)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "partner_spacer") { Spacer(Modifier.height(12.dp)) }
    }

    if (showSwitchMethodDialog) {
        val otherModes = AccountabilityMode.entries.filter { it != acc.mode }
        QaydGlassDialog(
            title = "تغيير طريقة الأمان",
            subtitle = "الطريقة الحالية: ${modeTitle(acc.mode)}",
            onDismiss = { showSwitchMethodDialog = false },
            footer = {
                PillButton("إلغاء", onClick = { showSwitchMethodDialog = false }, tone = PillTone.SOFT, modifier = Modifier.fillMaxWidth())
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "لتغيير طريقة الأمان، يجب تأكيد الطلب عبر «${modeTitle(acc.mode)}» أولاً. بعد الموافقة سيُفك القفل مؤقتاً لإعداد الطريقة الجديدة.",
                    color = p.textSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp
                )
                otherModes.forEach { target ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.chipBg)
                            .border(1.dp, p.glassBorder, RoundedCornerShape(16.dp))
                            .liquidClickable(pressedScale = 0.97f) {
                                showSwitchMethodDialog = false
                                onRequestSwitchMode(target)
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidIconBadge(modeIcon(target), p.accentSky, size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(modeTitle(target), color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(modeSubtitle(target), color = p.textMuted, fontSize = 11.sp)
                        }
                        Icon(Icons.Rounded.SwapHoriz, null, tint = p.accentSky, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }

    if (confirmDelayDialog) {
        QaydGlassDialog(
            title = "تأكيد تفعيل مؤقت التهدئة",
            onDismiss = { confirmDelayDialog = false },
            footer = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("إلغاء", onClick = { confirmDelayDialog = false }, tone = PillTone.SOFT, modifier = Modifier.weight(1f))
                    PillButton("نعم، فعّل القفل", onClick = {
                        confirmDelayDialog = false
                        showExtendDelayRow = false
                        onActivateAndArmDelay(selectedDelay)
                    }, modifier = Modifier.weight(1.3f))
                }
            }
        ) {
            Text(
                "بعد التفعيل، سيحتاج أي تعطيل أو حذف أو تحويل لطريقة أخرى إلى انتظار ${AccountabilityManager.formatDuration(selectedDelay * 60L)}. هل أنت متأكد؟",
                color = p.textSecondary,
                fontSize = 13.sp,
                lineHeight = 20.sp
            )
        }
    }

    if (confirmPinDialog) {
        QaydGlassDialog(
            title = "تأكيد تفعيل رمز الشريك",
            onDismiss = { confirmPinDialog = false },
            footer = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("إلغاء", onClick = { confirmPinDialog = false }, tone = PillTone.SOFT, modifier = Modifier.weight(1f))
                    PillButton("نعم، فعّل القفل", onClick = {
                        confirmPinDialog = false
                        onSaveAndArmPin(partnerName, partnerPin)
                        partnerPin = ""
                    }, modifier = Modifier.weight(1.3f))
                }
            }
        ) {
            Text(
                "تأكد أن شريك الأمان وحده يعرف هذا الرمز. بعد التفعيل سيُطلب هذا الرمز عند أي تعطيل أو حذف أو تحويل لطريقة أخرى.",
                color = p.textSecondary,
                fontSize = 13.sp,
                lineHeight = 20.sp
            )
        }
    }

    if (confirmUninstallDialog) {
        QaydGlassDialog(
            title = "فك الحماية وإزالة قَيد",
            onDismiss = { confirmUninstallDialog = false },
            footer = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("إلغاء", onClick = { confirmUninstallDialog = false }, tone = PillTone.SOFT, modifier = Modifier.weight(1f))
                    PillButton("نعم، فك الحماية", onClick = {
                        confirmUninstallDialog = false
                        onRequestUninstall()
                    }, tone = PillTone.DANGER, modifier = Modifier.weight(1.3f))
                }
            }
        ) {
            Text(
                "هل تريد حقاً فك صلاحية مدير الجهاز وإيقاف الحماية لتتمكن من حذف تطبيق قَيد؟",
                color = p.textSecondary,
                fontSize = 13.sp,
                lineHeight = 20.sp
            )
        }
    }

    if (showRecoveryDialog) {
        QaydGlassDialog(
            title = "رمز الإنقاذ الاحتياطي (طوارئ)",
            onDismiss = { showRecoveryDialog = false },
            footer = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("إلغاء", onClick = { showRecoveryDialog = false }, tone = PillTone.SOFT, modifier = Modifier.weight(1f))
                    PillButton("تحقق وفك الارتباط", onClick = {
                        val code = recoveryInput.trim()
                        showRecoveryDialog = false
                        if (code.isNotBlank()) onUseRecoveryCode(code)
                    }, tone = PillTone.DANGER, modifier = Modifier.weight(1.4f))
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "إذا انقطع الإنترنت، اطلب من شريك الأمان رمز الإنقاذ المكوّن من 16 حرفاً الظاهر داخل تطبيقه. يُستخدم مرة واحدة فقط.",
                    color = p.textSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp
                )
                QaydTextField(
                    value = recoveryInput,
                    onValueChange = { recoveryInput = it.uppercase() },
                    label = "XXXX-XXXX-XXXX-XXXX",
                    forceLtr = true,
                    leadingIcon = Icons.Rounded.Key
                )
            }
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    sub: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = LocalQaydPalette.current
    val bg by animateColorAsState(
        targetValue = if (selected) p.navActivePill else p.chipBg,
        label = "mode_card_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) p.accentSky else p.glassBorder,
        label = "mode_card_border"
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
            .liquidClickable(pressedScale = 0.94f, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) p.accentSky else p.textSecondary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(title, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(sub, color = p.textMuted, fontSize = 10.sp, maxLines = 1)
    }
}
