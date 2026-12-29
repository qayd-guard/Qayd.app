package com.qayd.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.core.model.AccountabilityMode
import com.qayd.android.core.model.BlockLogEntry
import com.qayd.android.core.model.PendingChallenge
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.core.security.AccountabilityManager
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.core.security.DeviceAdminPolicyHelper
import com.qayd.android.ui.HealthState
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.LiquidIconBadge
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.components.QaydToggleRow
import com.qayd.android.ui.theme.LocalQaydPalette
import kotlinx.coroutines.delay

/**
 * Protected Device Accountability Screen — 3 modes:
 *   1. MOBILE_APP (default — replaces Email/SMTP with Qayd Partner App approval!)
 *   2. PARTNER_PIN (offline)
 *   3. TIME_DELAY (offline)
 * Browsing tabs NEVER arms the lock!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartnerScreen(
    cfg: QaydConfig,
    health: HealthState,
    pending: List<PendingChallenge>,
    logs: List<BlockLogEntry>,
    busy: Boolean,
    onLogin: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit,
    onSendPartnerInvite: (String, String) -> Unit,
    onCancelPartnerInvite: () -> Unit,
    onSyncNow: () -> Unit,
    onRegenerateRecoveryCode: () -> Unit,
    onRequestUnlinkPartner: () -> Unit,
    onOpenPartnerHub: () -> Unit,
    onSaveAndArmPin: (String, String) -> Unit,
    onActivateAndArmDelay: (Int) -> Unit,
    onToggleTamperAlert: (Boolean) -> Unit,
    onVerifyChallenge: (String, String) -> Unit,
    onCancelChallenge: (String) -> Unit,
    onUseRecoveryCode: (String) -> Unit,
    onRequestUninstall: () -> Unit,
    onClearLogs: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val p = LocalQaydPalette.current
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val acc = cfg.accountability

    var draftMode by remember(health.lockArmed, acc.mode) { mutableStateOf(acc.mode) }
    var authEmail by remember { mutableStateOf("") }
    var authPass by remember { mutableStateOf("") }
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("شريك الأمان وفك القفل", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text("يمكنك تصفح الخيارات الثلاثة بحرية — لا يتفعّل القفل إلا بعد تأكيد الربط أو التفعيل الصريح.", color = p.textMuted, fontSize = 12.sp)
        }

        // Quick switch to Partner Hub (so a protected user can ALSO act as partner for others!)
        item {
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
        item {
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

        // 3 Mode Cards (preview only!)
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeCard(
                    title = "تطبيق قَيد",
                    sub = "الافتراضي",
                    icon = Icons.Rounded.PhoneAndroid,
                    selected = draftMode == AccountabilityMode.MOBILE_APP,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (health.lockArmed && acc.mode != AccountabilityMode.MOBILE_APP) {
                            onShowToast("القفل مفعّل بطريقة أخرى حالياً.")
                        } else draftMode = AccountabilityMode.MOBILE_APP
                    }
                )
                ModeCard(
                    title = "رمز الشريك",
                    sub = "بدون إنترنت",
                    icon = Icons.Rounded.Key,
                    selected = draftMode == AccountabilityMode.PARTNER_PIN,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (health.lockArmed && acc.mode != AccountabilityMode.PARTNER_PIN) {
                            onShowToast("القفل مفعّل بطريقة أخرى حالياً.")
                        } else draftMode = AccountabilityMode.PARTNER_PIN
                    }
                )
                ModeCard(
                    title = "مؤقت تهدئة",
                    sub = "معاينة / اختيار",
                    icon = Icons.Rounded.Timer,
                    selected = draftMode == AccountabilityMode.TIME_DELAY,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (health.lockArmed && acc.mode != AccountabilityMode.TIME_DELAY) {
                            onShowToast("القفل مفعّل بطريقة أخرى حالياً.")
                        } else draftMode = AccountabilityMode.TIME_DELAY
                    }
                )
            }
        }

        // Mode-Specific Config Panel
        item {
            LiquidGlassCard {
                when (draftMode) {
                    AccountabilityMode.MOBILE_APP -> {
                        Text("الربط بتطبيق قَيد على جوال شريكك", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        val signedIn = acc.ownerAccountEmail.isNotBlank() && acc.deviceTokenEnc.isNotBlank()
                        if (!signedIn) {
                            Text("سجّل دخولك بحسابك أولاً ثم أرسل دعوة لحساب شريك الأمان.", color = p.textMuted, fontSize = 11.5.sp)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = authEmail, onValueChange = { authEmail = it },
                                label = { Text("بريدك الإلكتروني") }, singleLine = true,
                                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = qaydTextFieldColors()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = authPass, onValueChange = { authPass = it },
                                label = { Text("كلمة المرور") }, visualTransformation = PasswordVisualTransformation(), singleLine = true,
                                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = qaydTextFieldColors()
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PillButton("دخول", onClick = { onLogin(authEmail, authPass) }, compact = true, enabled = !busy)
                                PillButton("حساب جديد", onClick = { onSignUp(authEmail, authPass) }, tone = PillTone.SOFT, compact = true, enabled = !busy)
                            }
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
                                OutlinedTextField(
                                    value = inviteEmail, onValueChange = { inviteEmail = it },
                                    label = { Text("بريد شريك الأمان (حساب آخر)") }, singleLine = true,
                                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = qaydTextFieldColors()
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = partnerName, onValueChange = { partnerName = it },
                                    label = { Text("اسم الشريك (اختياري)") }, singleLine = true,
                                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = qaydTextFieldColors()
                                )
                                Spacer(Modifier.height(10.dp))
                                PillButton("إرسال طلب الربط", onClick = { onSendPartnerInvite(inviteEmail, partnerName) }, enabled = !busy)
                            }
                        }
                    }
                    AccountabilityMode.PARTNER_PIN -> {
                        Text("إعداد رمز شريك الأمان (بدون إنترنت)", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("أعطِ هاتفك لصديقك أو أحد والديك ليكتب رمزاً سرياً خاصاً به.", color = p.textMuted, fontSize = 11.5.sp)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = partnerName, onValueChange = { partnerName = it },
                            label = { Text("اسم الشريك (اختياري)") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = qaydTextFieldColors()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = partnerPin, onValueChange = { partnerPin = it },
                            label = { Text("الرمز السري للشريك (6 خانات فأكثر)") },
                            visualTransformation = PasswordVisualTransformation(), singleLine = true,
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = qaydTextFieldColors()
                        )
                        Spacer(Modifier.height(10.dp))
                        PillButton("حفظ وتفعيل رمز الشريك", onClick = {
                            if (partnerPin.length < 6) onShowToast("يجب أن يتكون رمز الشريك من 6 خانات على الأقل.")
                            else confirmPinDialog = true
                        })
                    }
                    AccountabilityMode.TIME_DELAY -> {
                        Text("مؤقت التهدئة المحمي ضد تغيير الساعة", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("مجرد تصفح هذه الصفحة لا يفعّل المؤقت — لن يُقفل التطبيق إلا عند ضغط زر التفعيل والتأكيد.", color = p.textMuted, fontSize = 11.5.sp)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(60 to "ساعة", 360 to "6 ساعات", 1440 to "24 ساعة", 4320 to "3 أيام").forEach { (m, lbl) ->
                                val active = selectedDelay == m
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) p.accentSky else p.chipBg)
                                        .border(1.dp, if (active) Color.Transparent else p.glassBorder, CircleShape)
                                        .clickable { selectedDelay = m }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(lbl, color = if (active) Color.White else p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        PillButton("تفعيل مؤقت التهدئة الآن", onClick = { confirmDelayDialog = true })
                    }
                }
            }
        }

        // Tamper alert switch
        item {
            LiquidGlassCard {
                QaydToggleRow(
                    title = "تنبيه الشريك بالعبث داخل تطبيقه",
                    subtitle = "يرسل إشعاراً فورياً عند محاولة التعطيل أو 3 مخالفات خلال دقيقتين",
                    checked = cfg.notifyPartnerOnTamper,
                    onCheckedChange = onToggleTamperAlert
                )
            }
        }

        // Pending Requests & Uninstall
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("الطلبات المعلّقة وإزالة التطبيق", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("كل موافقة مخصصة لإجراء واحد محدد فقط.", color = p.textMuted, fontSize = 11.5.sp)
                    }
                    PillButton("طلب إزالة قَيد", onClick = {
                        if (health.lockArmed) onRequestUninstall() else confirmUninstallDialog = true
                    }, tone = PillTone.DANGER, compact = true)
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
                                        PillButton("إلغاء", onClick = { onCancelChallenge(ch.requestId) }, tone = PillTone.SOFT, compact = true)
                                    }
                                } else {
                                    if (acc.mode == AccountabilityMode.PARTNER_PIN) {
                                        Spacer(Modifier.height(6.dp))
                                        OutlinedTextField(
                                            value = codeInput, onValueChange = { codeInput = it },
                                            label = { Text("رمز الشريك السري") },
                                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp), colors = qaydTextFieldColors()
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PillButton("تأكيد وتنفيذ", onClick = { onVerifyChallenge(ch.requestId, codeInput) }, compact = true, enabled = rem == 0L)
                                        PillButton("إلغاء", onClick = { onCancelChallenge(ch.requestId) }, tone = PillTone.SOFT, compact = true)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Optional Maximum Protection (Device Owner via ADB)
        item {
            LiquidGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiquidIconBadge(Icons.Rounded.Lock, if (health.deviceOwnerActive) p.accentEmerald else p.accentViolet)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (health.deviceOwnerActive) "وضع القفل الأقصى مفعّل (Device Owner)" else "وضع القفل الأقصى المطلق (Device Owner)",
                            color = p.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold
                        )
                        Text(
                            "الحماية الوحيدة على مستوى نواة أندرويد التي تمنع الحذف تماماً + الوضع الآمن + إعادة ضبط المصنع + المستخدم الضيف + Private DNS + تغيير الساعة.",
                            color = p.textMuted, fontSize = 11.5.sp
                        )
                    }
                }
                if (!health.deviceOwnerActive) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.inputBg)
                            .border(1.dp, p.glassBorderSoft, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = DeviceAdminPolicyHelper.DEVICE_OWNER_ADB_COMMAND,
                            color = p.textPrimary,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = "نسخ",
                            tint = p.accentSky,
                            modifier = Modifier.size(20.dp).clickable {
                                clipboard.setText(AnnotatedString(DeviceAdminPolicyHelper.DEVICE_OWNER_ADB_COMMAND))
                                onShowToast("تم نسخ أمر ADB لتفعيل Device Owner.")
                            }
                        )
                    }
                }
            }
        }

        // Local Block Log
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiquidIconBadge(Icons.Rounded.History, p.accentSky)
                        Spacer(Modifier.width(10.dp))
                        Text("السجل المحلي (${logs.size})", color = p.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                    if (logs.isNotEmpty()) {
                        PillButton("مسح", onClick = onClearLogs, tone = PillTone.SOFT, compact = true)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (logs.isEmpty()) {
                    Text("لا توجد أحداث حظر مسجّلة محلياً.", color = p.textMuted, fontSize = 12.sp)
                } else {
                    logs.take(20).forEach { entry ->
                        Text(
                            "• [${entry.category}] ${entry.detail}",
                            color = p.textSecondary,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    if (confirmDelayDialog) {
        AlertDialog(
            onDismissRequest = { confirmDelayDialog = false },
            title = { Text("تأكيد تفعيل مؤقت التهدئة", fontWeight = FontWeight.Bold) },
            text = { Text("بعد التفعيل، سيحتاج أي تعطيل أو حذف إلى انتظار ${AccountabilityManager.formatDuration(selectedDelay * 60L)}. هل أنت متأكد؟") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelayDialog = false
                    onActivateAndArmDelay(selectedDelay)
                }) { Text("نعم، فعّل القفل", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmDelayDialog = false }) { Text("إلغاء") } }
        )
    }

    if (confirmPinDialog) {
        AlertDialog(
            onDismissRequest = { confirmPinDialog = false },
            title = { Text("تأكيد تفعيل رمز الشريك", fontWeight = FontWeight.Bold) },
            text = { Text("تأكد أن شريك الأمان وحده يعرف هذا الرمز. بعد التفعيل سيُطلب هذا الرمز عند أي تعطيل أو حذف.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmPinDialog = false
                    onSaveAndArmPin(partnerName, partnerPin)
                    partnerPin = ""
                }) { Text("نعم، فعّل القفل", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmPinDialog = false }) { Text("إلغاء") } }
        )
    }

    if (confirmUninstallDialog) {
        AlertDialog(
            onDismissRequest = { confirmUninstallDialog = false },
            title = { Text("فك الحماية وإزالة قَيد", fontWeight = FontWeight.Bold) },
            text = { Text("هل تريد حقاً فك صلاحية مدير الجهاز وإيقاف الحماية لتتمكن من حذف تطبيق قَيد؟") },
            confirmButton = {
                TextButton(onClick = {
                    confirmUninstallDialog = false
                    onRequestUninstall()
                }) { Text("نعم، فك الحماية", color = p.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmUninstallDialog = false }) { Text("إلغاء") } }
        )
    }

    if (showRecoveryDialog) {
        AlertDialog(
            onDismissRequest = { showRecoveryDialog = false },
            title = { Text("رمز الإنقاذ الاحتياطي (طوارئ)", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "إذا انقطع الإنترنت، اطلب من شريك الأمان رمز الإنقاذ المكوّن من 16 حرفاً الظاهر داخل تطبيقه. يُستخدم مرة واحدة فقط.",
                        fontSize = 12.5.sp
                    )
                    OutlinedTextField(
                        value = recoveryInput,
                        onValueChange = { recoveryInput = it.uppercase() },
                        label = { Text("XXXX-XXXX-XXXX-XXXX") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val code = recoveryInput.trim()
                    showRecoveryDialog = false
                    if (code.isNotBlank()) onUseRecoveryCode(code)
                }) { Text("تحقق وفك الارتباط", color = p.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showRecoveryDialog = false }) { Text("إلغاء") } }
        )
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
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) p.navActivePill else p.chipBg)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) p.accentSky else p.glassBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) p.accentSky else p.textSecondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(title, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(sub, color = p.textMuted, fontSize = 10.sp, maxLines = 1)
    }
}
