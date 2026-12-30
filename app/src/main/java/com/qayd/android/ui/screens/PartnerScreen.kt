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
 *   1. MOBILE_APP (opens a dedicated full-screen Account Auth & Confirmation page!)
 *   2. PARTNER_PIN (offline PBKDF2 PIN)
 *   3. TIME_DELAY (offline monotonic cooldown timer)
 *
 * Users can switch from ANY armed method to ANY other method via the CURRENT armed method.
 * (Removed "وضع القفل الأقصى المطلق" and "السجل المحلي" cards per user request.)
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
    var recoveryInput by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(pending.size) {
        while (pending.isNotEmpty()) {
            delay(1000)
            tick++
        }
    }

    fun modeTitle(m: AccountabilityMode): String = when (m) {
        AccountabilityMode.MOBILE_APP -> "تطبيق قَيد"
        AccountabilityMode.PARTNER_PIN -> "رمز شريك الأمان"
        AccountabilityMode.TIME_DELAY -> "مؤقت التهدئة"
    }

    val unlinkPending = PendingMatcher.findForAction(pending, "UNLINK_PARTNER")
    val uninstallPending = PendingMatcher.findForAction(pending, "UNINSTALL")
    val tamperAlertPending = PendingMatcher.findForFlag(pending, "notifyPartnerOnTamper")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "partner_header") {
            Text("شريك الأمان وفك القفل", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text("يمكنك تصفح الخيارات الثلاثة بحرية أو تغيير الطريقة الحالية عبر موافقة طريقة الأمان النشطة.", color = p.textMuted, fontSize = 12.sp)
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

        // Status Banner
        item(key = "partner_status") {
            val activeLabel = when (acc.mode) {
                AccountabilityMode.MOBILE_APP -> "تطبيق قَيد (${acc.partnerAccountEmail})"
                AccountabilityMode.PARTNER_PIN -> "رمز شريك الأمان"
                AccountabilityMode.TIME_DELAY -> "مؤقت التهدئة (${AccountabilityManager.formatDuration(acc.timeDelayMinutes * 60L)})"
            }
            val color = if (health.lockArmed) p.accentEmerald else p.amber
            LiquidGlassCard(strong = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiquidIconBadge(
                        icon = if (health.lockArmed) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        tint = color
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (health.lockArmed) "القفل مفعّل ومحصّن الآن" else "غير مفعّل بعد — وضع الاختيار الحر",
                            color = p.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (health.lockArmed) "الطريقة النشطة: $activeLabel"
                            else "اختر الطريقة المناسبة بالأسفل ثم فعّلها صراحةً.",
                            color = p.textSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        }

        // 3 Mode Cards (always selectable to preview or request switching!)
        item(key = "partner_modes") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeCard(
                    title = "تطبيق قَيد",
                    sub = if (health.lockArmed && acc.mode == AccountabilityMode.MOBILE_APP) "نشط الآن" else "الافتراضي",
                    icon = Icons.Rounded.PhoneAndroid,
                    selected = draftMode == AccountabilityMode.MOBILE_APP,
                    isActiveArmed = health.lockArmed && acc.mode == AccountabilityMode.MOBILE_APP,
                    modifier = Modifier.weight(1f),
                    onClick = { draftMode = AccountabilityMode.MOBILE_APP }
                )
                ModeCard(
                    title = "رمز الشريك",
                    sub = if (health.lockArmed && acc.mode == AccountabilityMode.PARTNER_PIN) "نشط الآن" else "بدون إنترنت",
                    icon = Icons.Rounded.Key,
                    selected = draftMode == AccountabilityMode.PARTNER_PIN,
                    isActiveArmed = health.lockArmed && acc.mode == AccountabilityMode.PARTNER_PIN,
                    modifier = Modifier.weight(1f),
                    onClick = { draftMode = AccountabilityMode.PARTNER_PIN }
                )
                ModeCard(
                    title = "مؤقت تهدئة",
                    sub = if (health.lockArmed && acc.mode == AccountabilityMode.TIME_DELAY) "نشط الآن" else "مؤقت محمي",
                    icon = Icons.Rounded.Timer,
                    selected = draftMode == AccountabilityMode.TIME_DELAY,
                    isActiveArmed = health.lockArmed && acc.mode == AccountabilityMode.TIME_DELAY,
                    modifier = Modifier.weight(1f),
                    onClick = { draftMode = AccountabilityMode.TIME_DELAY }
                )
            }
        }

        // Mode-Specific Config Panel OR Switch-Via-Current-Method Panel
        item(key = "partner_mode_panel") {
            LiquidGlassCard {
                AnimatedContent(
                    targetState = draftMode to (health.lockArmed && draftMode != acc.mode),
                    transitionSpec = {
                        fadeIn(QaydSprings.SmoothFloat) togetherWith fadeOut(QaydSprings.SmoothFloat)
                    },
                    label = "partner_mode_content"
                ) { (targetMode, needsSwitchApproval) ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (needsSwitchApproval) {
                            val switchPending = PendingMatcher.findForModeSwitch(pending, targetMode)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LiquidIconBadge(Icons.Rounded.SwapHoriz, p.accentSky, size = 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "التحويل إلى ${modeTitle(targetMode)}",
                                        color = p.textPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "الطريقة الحالية النشطة: ${modeTitle(acc.mode)}",
                                        color = p.accentEmerald,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "يمكنك تحويل طريقة شريك الأمان إلى «${modeTitle(targetMode)}» عبر التحقق بطريقة الأمان الحالية (${modeTitle(acc.mode)}). بعد الموافقة سيُفك القفل مؤقتاً لتتمكن من ضبط الطريقة الجديدة وتفعيلها بنفسك.",
                                color = p.textSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp
                            )
                            Spacer(Modifier.height(12.dp))
                            if (switchPending != null) {
                                PendingCancelBadge(
                                    label = PendingMatcher.badgeLabel(switchPending),
                                    onCancel = { onCancelChallenge(switchPending.requestId) }
                                )
                            } else {
                                PillButton(
                                    text = "طلب التحويل عبر ${modeTitle(acc.mode)}",
                                    icon = Icons.Rounded.SwapHoriz,
                                    onClick = { onRequestSwitchMode(targetMode) },
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            when (targetMode) {
                                AccountabilityMode.MOBILE_APP -> {
                                    Text("الربط بتطبيق قَيد على جوال شريكك", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(4.dp))
                                    val signedIn = acc.ownerAccountEmail.isNotBlank() && acc.deviceTokenEnc.isNotBlank()
                                    if (!signedIn) {
                                        Text(
                                            "سيتم فتح شاشة مستقلة لتسجيل الدخول أو إنشاء الحساب وتأكيده بالكامل قبل العودة إلى هنا.",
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
                                    } else when (acc.partnerLinkStatus) {
                                        "active" -> {
                                            Text("مرتبط ومقفل بشريك الأمان ✓", color = p.accentEmerald, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                            Text("الشريك: ${acc.partnerAccountEmail}", color = p.textSecondary, fontSize = 12.sp)
                                            Spacer(Modifier.height(10.dp))
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                        "pending" -> {
                                            Text("بانتظار قبول الشريك: ${acc.partnerAccountEmail}", color = p.amber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            Text("لن يُقفل الهاتف إلا بعد قبول الشريك للدعوة من تطبيقه.", color = p.textMuted, fontSize = 11.5.sp)
                                            Spacer(Modifier.height(10.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                PillButton("تحقق الآن", onClick = onSyncNow, compact = true, enabled = !busy)
                                                PillButton("إلغاء الدعوة", onClick = onCancelPartnerInvite, tone = PillTone.SOFT, compact = true)
                                            }
                                        }
                                        else -> {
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
                                                if (!health.lockArmed) {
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
                                                leadingIcon = Icons.Rounded.AlternateEmail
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
                                        text = if (health.lockArmed) "رمز الشريك مفعّل حالياً" else "حفظ وتفعيل رمز الشريك",
                                        enabled = !health.lockArmed,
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
                                        text = if (health.lockArmed && selectedDelay <= acc.timeDelayMinutes) "تفعيل مدة أطول فقط" else "تفعيل مؤقت التهدئة الآن",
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

        // Tamper alert switch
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

    if (confirmDelayDialog) {
        QaydGlassDialog(
            title = "تأكيد تفعيل مؤقت التهدئة",
            onDismiss = { confirmDelayDialog = false },
            footer = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("إلغاء", onClick = { confirmDelayDialog = false }, tone = PillTone.SOFT, modifier = Modifier.weight(1f))
                    PillButton("نعم، فعّل القفل", onClick = {
                        confirmDelayDialog = false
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
    isActiveArmed: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = LocalQaydPalette.current
    val bg by animateColorAsState(
        targetValue = if (selected) p.navActivePill else p.chipBg,
        label = "mode_card_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            selected -> p.accentSky
            isActiveArmed -> p.accentEmerald.copy(alpha = 0.65f)
            else -> p.glassBorder
        },
        label = "mode_card_border"
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(if (selected || isActiveArmed) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
            .liquidClickable(pressedScale = 0.94f, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = when {
                isActiveArmed -> p.accentEmerald
                selected -> p.accentSky
                else -> p.textSecondary
            },
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(title, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
            sub,
            color = if (isActiveArmed) p.accentEmerald else p.textMuted,
            fontSize = 10.sp,
            fontWeight = if (isActiveArmed) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
