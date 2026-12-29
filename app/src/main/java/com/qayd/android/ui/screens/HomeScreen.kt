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
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.ui.HealthState
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.LiquidIconBadge
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.components.QaydToggleRow
import com.qayd.android.ui.theme.LocalQaydPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    cfg: QaydConfig,
    health: HealthState,
    busy: Boolean,
    onToggle: (field: String, value: Boolean, label: String) -> Unit,
    onUpdateBlocklist: () -> Unit,
    onSaveQuote: (String) -> Unit,
    onSetShowBlockScreen: (Boolean) -> Unit,
    onSetCountdown: (Int) -> Unit,
    onSaveRedirect: (String) -> Unit,
    onStartUninstallDays: (Int) -> Unit,
    onRequestAccessibility: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onRequestBatteryIgnore: () -> Unit,
    onRequestOverlay: () -> Unit
) {
    val p = LocalQaydPalette.current
    var quoteDraft by remember(cfg.motivationalMessage) { mutableStateOf(cfg.motivationalMessage) }
    var redirectDraft by remember(cfg.redirectUrlOnBlock) { mutableStateOf(cfg.redirectUrlOnBlock) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Permissions & Protection Readiness Banner (DNS VPN removed!)
        item {
            LiquidGlassCard(strong = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiquidIconBadge(Icons.Rounded.AdminPanelSettings, p.accentEmerald)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("حالة الحماية والأذونات", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${cfg.keywordRules.count { it.enabled }} قاعدة كلمات • ${health.blocklistCount} نطاق محجوب",
                                color = p.textMuted,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                    if (health.deviceOwnerActive) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.accentEmerald.copy(alpha = 0.18f))
                                .border(1.dp, p.accentEmerald.copy(alpha = 0.4f), CircleShape)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Device Owner", color = p.accentEmerald, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PermPill("إمكانية الوصول", health.accessibilityEnabled, onRequestAccessibility)
                    PermPill("مدير الجهاز", health.deviceAdminActive, onRequestDeviceAdmin)
                    PermPill("تجاهل البطارية", health.batteryIgnored, onRequestBatteryIgnore)
                    PermPill("النوافذ العلوية", health.overlayAllowed, onRequestOverlay)
                }
            }
        }

        // SECTION 1: Content Blocking
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        LiquidIconBadge(Icons.Rounded.Public, p.accentEmerald)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("حظر المحتوى", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text("فحص فوري للمتصفحات والإعدادات والتطبيقات (بدون VPN)", color = p.textMuted, fontSize = 11.5.sp)
                        }
                    }
                    PillButton(
                        text = if (busy) "جاري..." else "تحديث القائمة",
                        onClick = onUpdateBlocklist,
                        tone = PillTone.SOFT,
                        compact = true,
                        enabled = !busy
                    )
                }
                Spacer(Modifier.height(10.dp))
                DividerSoft()
                QaydToggleRow(
                    title = "تصفية المواقع الإباحية",
                    subtitle = "حجب النطاقات الإباحية تلقائياً داخل المتصفحات (${health.blocklistCount} نطاق)",
                    checked = cfg.blockAdultSites,
                    onCheckedChange = { onToggle("blockAdultSites", it, "تصفية المواقع الإباحية") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر الكلمات أثناء الكتابة",
                    subtitle = "يرصد ويحظر الكلمات فوراً داخل حقول البحث والإدخال (يستثني كلمات المرور)",
                    checked = cfg.blockWhileTyping,
                    onCheckedChange = { onToggle("blockWhileTyping", it, "حظر الكلمات أثناء الكتابة") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "البحث الآمن في 8 محركات بحث",
                    subtitle = "Google · Bing · DuckDuckGo · Brave · Ecosia · Qwant · Yandex · Yahoo",
                    checked = cfg.enforceSafeSearch,
                    onCheckedChange = { onToggle("enforceSafeSearch", it, "البحث الآمن") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر بحث الصور والفيديوهات",
                    subtitle = "يدعم العربية والإنجليزية ولغات متعددة لمنع تبويبات الصور والفيديو",
                    checked = cfg.blockImageVideoSearch,
                    onCheckedChange = { onToggle("blockImageVideoSearch", it, "حظر بحث الصور والفيديو") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر YouTube Shorts",
                    subtitle = "يشمل YouTube الرسمي وVanced وReVanced",
                    checked = cfg.blockYouTubeShorts,
                    onCheckedChange = { onToggle("blockYouTubeShorts", it, "حظر YouTube Shorts") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر Instagram Reels",
                    subtitle = "منع مقاطع الريلز داخل التطبيق والمتصفح",
                    checked = cfg.blockInstagramReels,
                    onCheckedChange = { onToggle("blockInstagramReels", it, "حظر Instagram Reels") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر بحث واستكشاف Instagram",
                    subtitle = "منع تبويب البحث والاستكشاف (بالعربية والإنجليزية ولغات أخرى)",
                    checked = cfg.blockInstagramSearch,
                    onCheckedChange = { onToggle("blockInstagramSearch", it, "حظر بحث Instagram") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر Facebook Reels",
                    subtitle = "منع مقاطع الريلز داخل Facebook",
                    checked = cfg.blockFacebookReels,
                    onCheckedChange = { onToggle("blockFacebookReels", it, "حظر Facebook Reels") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر TikTok",
                    subtitle = "يمنع التطبيق ونطاقات TikTok داخل المتصفحات",
                    checked = cfg.blockTikTok,
                    onCheckedChange = { onToggle("blockTikTok", it, "حظر TikTok") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر Snapchat Stories و Spotlight",
                    subtitle = "يمنع قصص وأضواء سناب شات",
                    checked = cfg.blockSnapchatStories,
                    onCheckedChange = { onToggle("blockSnapchatStories", it, "حظر قصص Snapchat") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر قنوات واتساب",
                    subtitle = "يشمل واتساب العادي وواتساب الأعمال",
                    checked = cfg.blockWhatsAppChannels,
                    onCheckedChange = { onToggle("blockWhatsAppChannels", it, "حظر قنوات واتساب") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر بحث تيليجرام",
                    subtitle = "يشمل تيليجرام الرسمي والمشتقات مثل Telegram X",
                    checked = cfg.blockTelegramSearch,
                    onCheckedChange = { onToggle("blockTelegramSearch", it, "حظر بحث تيليجرام") }
                )
            }
        }

        // SECTION 2: Advanced Blocking & Maximum Anti-Uninstall Protection
        item {
            LiquidGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiquidIconBadge(Icons.Rounded.Shield, p.accentSky)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("الحظر المتقدم والحماية القصوى", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("حارس فوري ضد الإلغاء، الإعدادات، والتطبيقات الجديدة", color = p.textMuted, fontSize = 11.5.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                DividerSoft()
                QaydToggleRow(
                    title = "الحماية القصوى ضد الحذف والعبث",
                    subtitle = "تغطي شاشة معلومات التطبيق وإلغاء التثبيت ومدير الجهاز والوقت بتراكب فوري",
                    checked = cfg.strictTamperLock,
                    onCheckedChange = { onToggle("strictTamperLock", it, "الحماية القصوى من الحذف") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "منع المتصفحات غير المدعومة",
                    subtitle = "يسمح فقط بالمتصفحات الخاضعة لمراقبة قَيد (${com.qayd.android.core.model.DomainRules.SUPPORTED_BROWSERS.size} حزمة مدعومة)",
                    checked = cfg.blockUnsupportedBrowsers,
                    onCheckedChange = { onToggle("blockUnsupportedBrowsers", it, "منع المتصفحات غير المدعومة") }
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر التطبيقات المثبّتة حديثاً",
                    subtitle = "يعتمد تطبيقاتك الحالية تلقائياً ويحظر أي تطبيق جديد فور تثبيته",
                    checked = cfg.blockNewApps,
                    onCheckedChange = { onToggle("blockNewApps", it, "حظر التطبيقات الجديدة") }
                )
                if (health.deviceOwnerActive) {
                    DividerSoft()
                    QaydToggleRow(
                        title = "منع حذف التطبيقات الأخرى (Device Owner)",
                        subtitle = "خيار صارم إضافي عند تفعيل وضع Device Owner",
                        checked = cfg.blockUninstallOtherAppsWhenDeviceOwner,
                        onCheckedChange = { onToggle("blockUninstallOtherAppsWhenDeviceOwner", it, "منع حذف التطبيقات") }
                    )
                    DividerSoft()
                    QaydToggleRow(
                        title = "قفل تصحيح USB / ADB (Device Owner)",
                        subtitle = "تحذير: لا تفعّله إلا بعد ربط شريك الأمان والتحقق منه",
                        checked = cfg.blockAdbWhenDeviceOwner,
                        onCheckedChange = { onToggle("blockAdbWhenDeviceOwner", it, "قفل تصحيح ADB") }
                    )
                }
                DividerSoft()
                QaydToggleRow(
                    title = "إظهار شاشة الحظر",
                    subtitle = "أوقفه لإغلاق الموقع أو التطبيق مباشرة بصمت بدون رسالة",
                    checked = cfg.showBlockScreen,
                    onCheckedChange = onSetShowBlockScreen,
                    badge = "متاح دائماً"
                )
                Spacer(Modifier.height(10.dp))
                Text("مؤقت حماية الإلغاء الإضافي", color = p.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                if (health.uninstallLockRemainingSec > 0L) {
                    val days = health.uninstallLockRemainingSec / 86400
                    val hrs = (health.uninstallLockRemainingSec % 86400) / 3600
                    Text(
                        "نشط الآن — المتبقي: $days يوم و $hrs ساعة",
                        color = p.accentEmerald,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1 to "يوم", 7 to "7 أيام", 30 to "30 يوماً", 90 to "90 يوماً").forEach { (d, lbl) ->
                            PillButton(text = lbl, onClick = { onStartUninstallDays(d) }, tone = PillTone.SOFT, compact = true)
                        }
                    }
                }
            }
        }

        // SECTION 3: Customize Block Screen
        item {
            LiquidGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiquidIconBadge(Icons.Rounded.Edit, p.accentViolet)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("تخصيص شاشة الحظر", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("تعديل العبارة التحفيزية والعد التنازلي ورابط التوجيه (متاح دائماً)", color = p.textMuted, fontSize = 11.5.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = quoteDraft,
                    onValueChange = { quoteDraft = it },
                    label = { Text("العبارة التحفيزية") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = qaydTextFieldColors()
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("عد تنازلي:", color = p.textSecondary, fontSize = 12.sp)
                        listOf(0, 3, 5).forEach { s ->
                            val sel = cfg.blockScreenCountdownSeconds == s
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (sel) p.accentSky else p.chipBg)
                                    .border(1.dp, if (sel) Color.Transparent else p.glassBorder, CircleShape)
                                    .clickable { onSetCountdown(s) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("${s}ث", color = if (sel) Color.White else p.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    PillButton("حفظ العبارة", onClick = { onSaveQuote(quoteDraft) }, compact = true)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = redirectDraft,
                        onValueChange = { redirectDraft = it },
                        label = { Text("رابط توجيه اختياري عند الإغلاق") },
                        placeholder = { Text("https://...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp),
                        colors = qaydTextFieldColors()
                    )
                    PillButton("حفظ", onClick = { onSaveRedirect(redirectDraft) }, tone = PillTone.SOFT, compact = true)
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun PermPill(label: String, granted: Boolean, onClick: () -> Unit) {
    val p = LocalQaydPalette.current
    val color = if (granted) p.accentEmerald else p.amber
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(label, color = p.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun DividerSoft() {
    val p = LocalQaydPalette.current
    HorizontalDivider(color = p.glassBorderSoft, thickness = 0.8.dp)
}

@Composable
fun qaydTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = LocalQaydPalette.current.textPrimary,
    unfocusedTextColor = LocalQaydPalette.current.textPrimary,
    focusedContainerColor = LocalQaydPalette.current.inputBg,
    unfocusedContainerColor = LocalQaydPalette.current.inputBg,
    focusedBorderColor = LocalQaydPalette.current.accentSky,
    unfocusedBorderColor = LocalQaydPalette.current.glassBorder,
    focusedLabelColor = LocalQaydPalette.current.accentSky,
    unfocusedLabelColor = LocalQaydPalette.current.textMuted
)
