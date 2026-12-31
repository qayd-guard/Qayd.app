package com.qayd.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.qayd.android.ui.components.QaydTextField
import androidx.compose.runtime.Composable
import com.qayd.android.service.QaydFirebaseMessagingService
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.core.cloud.IncomingApprovalRequest
import com.qayd.android.core.cloud.LinkedDeviceItem
import com.qayd.android.core.cloud.PartnerOverview
import com.qayd.android.core.model.AppRole
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.LiquidIconBadge
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.components.QaydGlassDialog
import com.qayd.android.ui.theme.LocalQaydPalette

/**
 * Accountability Partner Dashboard — supports multiple linked Windows & Android devices simultaneously.
 * Per user decision: NO extra biometric/PIN lock screen on PartnerHub.
 */
@Composable
fun PartnerHubScreen(
    cfg: QaydConfig,
    overview: PartnerOverview,
    busy: Boolean,
    isPartnerOnlyShell: Boolean,
    accountLocked: Boolean = false,
    onLogin: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit,
    onResetPassword: (String) -> Unit,
    onLogout: () -> Unit,
    onRefresh: () -> Unit,
    onSilentRefresh: () -> Unit = onRefresh,
    onRotateKeyNow: () -> Unit,
    onRespondInvite: (String, Boolean) -> Unit,
    onDecideRequest: (IncomingApprovalRequest, Boolean) -> Unit,
    onShowRecoveryCode: (String, (String) -> Unit) -> Unit,
    onUnlinkDevice: (String) -> Unit,
    onRenameDevice: (String, String) -> Unit = { _, _ -> },
    onDeleteAlert: (String) -> Unit = {},
    onDeleteAllAlerts: () -> Unit = {},
    onUpgradeToBoth: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val p = LocalQaydPalette.current
    val clipboard = LocalClipboardManager.current
    val signedIn = cfg.accountability.ownerAccountEmail.isNotBlank()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmCriticalReq by remember { mutableStateOf<IncomingApprovalRequest?>(null) }
    var unlinkTarget by remember { mutableStateOf<LinkedDeviceItem?>(null) }
    var renameTarget by remember { mutableStateOf<LinkedDeviceItem?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var confirmDeleteAllAlerts by remember { mutableStateOf(false) }
    var recoveryDialogCode by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(signedIn) {
        if (signedIn) onRefresh()
    }

    // Instant refresh on incoming FCM push even while PartnerHub stays open on screen
    LaunchedEffect(signedIn) {
        if (!signedIn) return@LaunchedEffect
        QaydFirebaseMessagingService.pushEvents.collect {
            onSilentRefresh()
        }
    }

    // Gentle foreground poll so Samsung/Doze FCM delays never stall incoming requests
    LaunchedEffect(signedIn) {
        while (signedIn) {
            delay(3_500)
            onSilentRefresh()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "لوحة شريك الأمان",
                        color = p.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        if (signedIn) cfg.accountability.ownerAccountEmail else "سجّل الدخول لمتابعة الأجهزة المرتبطة بك",
                        color = p.textMuted,
                        fontSize = 11.5.sp
                    )
                }
                if (signedIn) {
                    PillButton(
                        text = if (busy) "..." else "تحديث",
                        onClick = onRefresh,
                        tone = PillTone.SOFT,
                        compact = true,
                        enabled = !busy
                    )
                }
            }
        }

        if (!signedIn) {
            item {
                LiquidGlassCard(strong = true) {
                    Text("حساب قَيد", color = p.textPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "سجّل الدخول أو أنشئ حساباً جديداً لتصلك طلبات السماح والرفض من الأجهزة المرتبطة بك.",
                        color = p.textMuted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    QaydTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = "البريد الإلكتروني",
                        leadingIcon = Icons.Rounded.PhoneAndroid
                    )
                    Spacer(Modifier.height(8.dp))
                    QaydTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "كلمة المرور (6 خانات فأكثر)",
                        isPassword = true,
                        leadingIcon = Icons.Rounded.Key
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("تسجيل الدخول", onClick = { onLogin(email, password) }, enabled = !busy)
                        PillButton("إنشاء حساب", onClick = { onSignUp(email, password) }, tone = PillTone.SOFT, enabled = !busy)
                    }
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { onResetPassword(email) }) {
                        Text("نسيت كلمة المرور؟", color = p.accentSky, fontSize = 12.sp)
                    }
                }
            }
        } else {
            if (overview.needsKeyRotation) {
                item {
                    LiquidGlassCard(strong = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LiquidIconBadge(Icons.Rounded.Warning, p.amber)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("هاتف جديد مسجّل لهذا الحساب", color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    "انقل صلاحية التوقيع لهذا الهاتف لإيقاف الهاتف القديم فوراً والتمكن من قبول أو رفض الطلبات.",
                                    color = p.textSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        PillButton(
                            "نقل الصلاحية لهذا الهاتف فوراً",
                            onClick = onRotateKeyNow,
                            tone = PillTone.EMERALD,
                            compact = true,
                            enabled = !busy
                        )
                    }
                }
            }

            // Incoming Link Invites
            if (overview.invites.isNotEmpty()) {
                item {
                    Text("دعوات الربط الواردة (${overview.invites.size})", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                items(overview.invites, key = { it.linkId }) { inv ->
                    LiquidGlassCard(strong = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LiquidIconBadge(
                                if (inv.platform == "android") Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer,
                                p.accentViolet
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(inv.deviceName, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                Text("${inv.ownerEmail} · ${if (inv.platform == "android") "أندرويد" else "ويندوز"}", color = p.textMuted, fontSize = 11.5.sp)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton("قبول الربط", onClick = { onRespondInvite(inv.linkId, true) }, tone = PillTone.EMERALD, compact = true, enabled = !busy)
                            PillButton("رفض", onClick = { onRespondInvite(inv.linkId, false) }, tone = PillTone.DANGER, compact = true, enabled = !busy)
                        }
                    }
                }
            }

            // Pending Approval Requests
            item {
                Text(
                    "الطلبات المنتظرة قرارك (${overview.pendingRequests.size})",
                    color = p.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (overview.pendingRequests.isEmpty()) {
                item {
                    LiquidGlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LiquidIconBadge(Icons.Rounded.CheckCircle, p.accentEmerald)
                            Spacer(Modifier.width(10.dp))
                            Text("لا توجد طلبات بانتظار موافقتك حالياً.", color = p.textSecondary, fontSize = 13.sp)
                        }
                    }
                }
            } else {
                items(overview.pendingRequests, key = { it.id }) { req ->
                    val isCritical = req.actionType == "UNINSTALL" ||
                        req.actionType == "UNLINK_PARTNER" ||
                        req.actionType == "SWITCH_ACCOUNTABILITY_MODE"
                    LiquidGlassCard(strong = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LiquidIconBadge(
                                if (req.platform == "android") Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer,
                                if (isCritical) p.danger else p.accentSky
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(req.deviceName, color = p.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(req.actionLabel, color = p.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                Text("رقم الطلب: ${req.requestCode}", color = p.textMuted, fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PillButton(
                                text = "سماح",
                                onClick = {
                                    if (isCritical) confirmCriticalReq = req
                                    else onDecideRequest(req, true)
                                },
                                tone = PillTone.EMERALD,
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            )
                            PillButton(
                                text = "رفض",
                                onClick = { onDecideRequest(req, false) },
                                tone = PillTone.DANGER,
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Linked Devices (Windows + Android)
            item {
                Text(
                    "الأجهزة المرتبطة بك (${overview.linkedDevices.size})",
                    color = p.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (overview.linkedDevices.isEmpty()) {
                item {
                    LiquidGlassCard {
                        Text(
                            "لا توجد أجهزة مرتبطة بعد. اطلب من صاحب الجهاز إرسال دعوة ربط إلى بريدك: ${cfg.accountability.ownerAccountEmail}",
                            color = p.textMuted,
                            fontSize = 12.5.sp
                        )
                    }
                }
            } else {
                items(overview.linkedDevices, key = { it.linkId }) { dev ->
                    LiquidGlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LiquidIconBadge(
                                if (dev.platform == "android") Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer,
                                p.accentEmerald
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.deviceName, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                Text(
                                    "${if (dev.platform == "android") "أندرويد" else "ويندوز"} · ${dev.ownerEmail}",
                                    color = p.textMuted,
                                    fontSize = 11.5.sp
                                )
                            }
                            IconButton(
                                onClick = {
                                    renameTarget = dev
                                    renameInput = dev.alias
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "تسمية الجهاز",
                                    tint = p.accentSky
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (dev.hasRecoveryCode) {
                                PillButton(
                                    text = "رمز الطوارئ",
                                    onClick = { onShowRecoveryCode(dev.linkId) { code -> recoveryDialogCode = code } },
                                    tone = PillTone.SOFT,
                                    compact = true,
                                    enabled = !busy
                                )
                            }
                            PillButton(
                                text = "فك الارتباط",
                                onClick = { unlinkTarget = dev },
                                tone = PillTone.DANGER,
                                compact = true,
                                enabled = !busy
                            )
                        }
                    }
                }
            }

            // Security Alerts
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "سجل التنبيهات (${overview.alerts.size})",
                        color = p.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (overview.alerts.isNotEmpty()) {
                        TextButton(onClick = { confirmDeleteAllAlerts = true }) {
                            Text("حذف الكل", color = p.danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (overview.alerts.isEmpty()) {
                item {
                    LiquidGlassCard {
                        Text("لا توجد تنبيهات عبث أو مخالفات.", color = p.textMuted, fontSize = 12.sp)
                    }
                }
            } else {
                items(overview.alerts.take(25), key = { it.id }) { a ->
                    val tint = when (a.severity) {
                        "critical" -> p.danger
                        "info" -> p.accentSky
                        else -> p.amber
                    }
                    LiquidGlassCard {
                        Row(verticalAlignment = Alignment.Top) {
                            LiquidIconBadge(Icons.Rounded.NotificationsActive, tint, size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${a.title} · ${a.deviceName}", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(a.body, color = p.textSecondary, fontSize = 11.5.sp)
                            }
                            IconButton(onClick = { onDeleteAlert(a.id) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "حذف التنبيه",
                                    tint = p.danger
                                )
                            }
                        }
                    }
                }
            }

            // Account Actions
            item {
                LiquidGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isPartnerOnlyShell) {
                            PillButton(
                                text = "تفعيل حماية هذا الهاتف أيضاً",
                                onClick = onUpgradeToBoth,
                                tone = PillTone.EMERALD,
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (!accountLocked) {
                            PillButton(
                                text = "تسجيل الخروج",
                                onClick = onLogout,
                                tone = PillTone.SOFT,
                                compact = true
                            )
                        }
                    }
                    if (accountLocked) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "لا يمكن تسجيل الخروج أو تغيير الحساب أثناء ارتباط هذا الجهاز بشريك الأمان — اطلب فك الارتباط أولاً.",
                            color = p.textMuted,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        }

        if (overview.error.isNotBlank() && signedIn) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.danger.copy(alpha = 0.12f))
                        .border(1.dp, p.danger.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text(overview.error, color = p.danger, fontSize = 12.sp)
                }
            }
        }

        item { Spacer(Modifier.height(14.dp)) }
    }

    confirmCriticalReq?.let { req ->
        AlertDialog(
            onDismissRequest = { confirmCriticalReq = null },
            title = { Text("تأكيد السماح بإجراء حساس", fontWeight = FontWeight.Bold) },
            text = { Text("هل أنت متأكد من السماح لـ «${req.deviceName}» بتنفيذ:\n${req.actionLabel}؟") },
            confirmButton = {
                TextButton(onClick = {
                    val r = req
                    confirmCriticalReq = null
                    onDecideRequest(r, true)
                }) { Text("نعم، سماح", color = p.accentEmerald, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmCriticalReq = null }) { Text("إلغاء") } }
        )
    }

    renameTarget?.let { dev ->
        QaydGlassDialog(
            title = "تسمية الجهاز المرتبط",
            subtitle = dev.ownerEmail,
            onDismiss = { renameTarget = null },
            footer = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(
                        text = "إلغاء",
                        onClick = { renameTarget = null },
                        tone = PillTone.SOFT,
                        modifier = Modifier.weight(1f)
                    )
                    PillButton(
                        text = "حفظ الاسم",
                        onClick = {
                            val id = dev.linkId
                            val clean = renameInput.trim().take(60)
                            renameTarget = null
                            onRenameDevice(id, clean)
                        },
                        tone = PillTone.EMERALD,
                        modifier = Modifier.weight(1.3f)
                    )
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "سيظهر هذا الاسم بدلاً من الاسم الأصلي في لوحة الشريك والطلبات والتنبيهات والإشعارات. اتركه فارغاً للعودة لاسم الجهاز الأصلي.",
                    color = p.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
                QaydTextField(
                    value = renameInput,
                    onValueChange = { if (it.length <= 60) renameInput = it },
                    label = "الاسم المخصص (حتى 60 حرفاً)",
                    leadingIcon = Icons.Rounded.Edit
                )
            }
        }
    }

    unlinkTarget?.let { dev ->
        AlertDialog(
            onDismissRequest = { unlinkTarget = null },
            title = { Text("فك ارتباط الجهاز", fontWeight = FontWeight.Bold) },
            text = { Text("هل تريد إيقاف شراكة الأمان مع «${dev.deviceName}»؟") },
            confirmButton = {
                TextButton(onClick = {
                    val id = dev.linkId
                    unlinkTarget = null
                    onUnlinkDevice(id)
                }) { Text("نعم، فك الارتباط", color = p.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { unlinkTarget = null }) { Text("إلغاء") } }
        )
    }

    if (confirmDeleteAllAlerts) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAllAlerts = false },
            title = { Text("حذف جميع التنبيهات", fontWeight = FontWeight.Bold) },
            text = { Text("هل تريد حذف جميع الإشعارات والتنبيهات من سجل الشريك نهائياً؟") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteAllAlerts = false
                    onDeleteAllAlerts()
                }) { Text("نعم، حذف الكل", color = p.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAllAlerts = false }) { Text("إلغاء") } }
        )
    }

    recoveryDialogCode?.let { code ->
        AlertDialog(
            onDismissRequest = { recoveryDialogCode = null },
            title = { Text("رمز الطوارئ الأوفلاين", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("يُستخدم لمرة واحدة فقط إذا انقطع الإنترنت تماماً عن الجهاز المحمي. لا تشاركه إلا عند الضرورة القصوى.", fontSize = 12.5.sp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.inputBg)
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(code, color = p.textPrimary, fontSize = 16.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(code))
                    onShowToast("تم نسخ رمز الطوارئ.")
                    recoveryDialogCode = null
                }) { Text("نسخ وإغلاق", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { recoveryDialogCode = null }) { Text("إغلاق") } }
        )
    }
}
