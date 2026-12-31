package com.qayd.android.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.qayd.android.core.model.DomainRules
import com.qayd.android.core.model.PendingChallenge
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.ui.HealthState
import com.qayd.android.ui.PendingMatcher
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.LiquidIconBadge
import com.qayd.android.ui.components.PendingCancelBadge
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.components.QaydTextField
import com.qayd.android.ui.components.QaydToggleRow
import com.qayd.android.ui.components.liquidClickable
import com.qayd.android.ui.theme.LocalQaydPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    cfg: QaydConfig,
    health: HealthState,
    pending: List<PendingChallenge>,
    busy: Boolean,
    onToggle: (field: String, value: Boolean, label: String) -> Unit,
    onCancelChallenge: (String) -> Unit,
    onUpdateBlocklist: () -> Unit,
    onSaveQuote: (String) -> Unit,
    onSetShowBlockScreen: (Boolean) -> Unit,
    onSetCountdown: (Int) -> Unit,
    onSaveRedirect: (String) -> Unit,
    onStartUninstallDays: (Int) -> Unit,
    onRequestAccessibility: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onRequestBatteryIgnore: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRestoreProtection: () -> Unit
) {
    val p = LocalQaydPalette.current
    var quoteDraft by remember(cfg.motivationalMessage) { mutableStateOf(cfg.motivationalMessage) }
    var redirectDraft by remember(cfg.redirectUrlOnBlock) { mutableStateOf(cfg.redirectUrlOnBlock) }

    @Composable
    fun pendingSlot(field: String): (@Composable () -> Unit)? {
        val ch = PendingMatcher.findForFlag(pending, field) ?: return null
        return {
            PendingCancelBadge(
                label = PendingMatcher.badgeLabel(ch),
                onCancel = { onCancelChallenge(ch.requestId) }
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!health.protectionEnabled) {
            item(key = "home_protection_paused") {
                LiquidGlassCard(strong = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidIconBadge(Icons.Rounded.ErrorOutline, p.danger)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("الحماية متوقفة حالياً", color = p.danger, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                "التطبيقات والمواقع المحظورة لن تُمنع حتى تُعيد تفعيل الحماية.",
                                color = p.textSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    PillButton(
                        text = "إعادة تفعيل الحماية الآن",
                        onClick = onRestoreProtection,
                        tone = PillTone.EMERALD,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Permissions & Protection Readiness Banner
        item(key = "home_health") {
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
        item(key = "home_content") {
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
                    onCheckedChange = { onToggle("blockAdultSites", it, "تصفية المواقع الإباحية") },
                    pendingContent = pendingSlot("blockAdultSites")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر الكلمات أثناء الكتابة",
                    subtitle = "يرصد ويحظر الكلمات فوراً داخل حقول البحث والإدخال (يستثني كلمات المرور)",
                    checked = cfg.blockWhileTyping,
                    onCheckedChange = { onToggle("blockWhileTyping", it, "حظر الكلمات أثناء الكتابة") },
                    pendingContent = pendingSlot("blockWhileTyping")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "البحث الآمن في محركات البحث",
                    subtitle = "يشمل جميع نطاقات Google الإقليمية:\n\u200EGoogle · Bing · DuckDuckGo · Brave · Ecosia · Qwant · Yahoo\u200E",
                    checked = cfg.enforceSafeSearch,
                    onCheckedChange = { onToggle("enforceSafeSearch", it, "البحث الآمن") },
                    pendingContent = pendingSlot("enforceSafeSearch")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر بحث الصور والفيديوهات",
                    subtitle = "يحوّل البحث تلقائياً لتبويب «الكل» لنفس الكلمة لمنع التكرار",
                    checked = cfg.blockImageVideoSearch,
                    onCheckedChange = { onToggle("blockImageVideoSearch", it, "حظر بحث الصور والفيديو") },
                    pendingContent = pendingSlot("blockImageVideoSearch")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر YouTube Shorts",
                    subtitle = "يشمل YouTube الرسمي وVanced وReVanced وRVX والمتصفحات",
                    checked = cfg.blockYouTubeShorts,
                    onCheckedChange = { onToggle("blockYouTubeShorts", it, "حظر YouTube Shorts") },
                    pendingContent = pendingSlot("blockYouTubeShorts")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر Instagram Reels",
                    subtitle = "منع مقاطع الريلز داخل التطبيق والمتصفح",
                    checked = cfg.blockInstagramReels,
                    onCheckedChange = { onToggle("blockInstagramReels", it, "حظر Instagram Reels") },
                    pendingContent = pendingSlot("blockInstagramReels")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر بحث واستكشاف Instagram",
                    subtitle = "منع تبويب البحث والاستكشاف (بالعربية والإنجليزية ولغات أخرى)",
                    checked = cfg.blockInstagramSearch,
                    onCheckedChange = { onToggle("blockInstagramSearch", it, "حظر بحث Instagram") },
                    pendingContent = pendingSlot("blockInstagramSearch")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر Facebook Reels",
                    subtitle = "منع مقاطع الريلز داخل Facebook والمتصفح",
                    checked = cfg.blockFacebookReels,
                    onCheckedChange = { onToggle("blockFacebookReels", it, "حظر Facebook Reels") },
                    pendingContent = pendingSlot("blockFacebookReels")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر TikTok",
                    subtitle = "يمنع التطبيق ونطاقات TikTok داخل المتصفحات",
                    checked = cfg.blockTikTok,
                    onCheckedChange = { onToggle("blockTikTok", it, "حظر TikTok") },
                    pendingContent = pendingSlot("blockTikTok")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر Snapchat Stories و Spotlight",
                    subtitle = "يمنع قصص وأضواء سناب شات داخل التطبيق والمتصفح",
                    checked = cfg.blockSnapchatStories,
                    onCheckedChange = { onToggle("blockSnapchatStories", it, "حظر قصص Snapchat") },
                    pendingContent = pendingSlot("blockSnapchatStories")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر قنوات واتساب",
                    subtitle = "يشمل واتساب العادي وواتساب الأعمال مع إبقاء الدردشات والحالة",
                    checked = cfg.blockWhatsAppChannels,
                    onCheckedChange = { onToggle("blockWhatsAppChannels", it, "حظر قنوات واتساب") },
                    pendingContent = pendingSlot("blockWhatsAppChannels")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر البحث العام في تيليجرام",
                    subtitle = "يمنع القنوات والمنشورات العامة مع محاولة إبقاء البحث داخل محادثاتك",
                    checked = cfg.blockTelegramSearch,
                    onCheckedChange = { onToggle("blockTelegramSearch", it, "حظر بحث تيليجرام") },
                    pendingContent = pendingSlot("blockTelegramSearch")
                )
            }
        }

        // SECTION 2: Advanced Blocking & Anti-Uninstall Protection
        item(key = "home_advanced") {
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
                    subtitle = "تغطي شاشة معلومات التطبيق وإلغاء التثبيت ومدير الجهاز فوراً بتراكب حاجب",
                    checked = cfg.strictTamperLock,
                    onCheckedChange = { onToggle("strictTamperLock", it, "الحماية القصوى من الحذف") },
                    pendingContent = pendingSlot("strictTamperLock")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "منع المتصفحات غير المدعومة",
                    subtitle = "يسمح فقط بالمتصفحات المستقلة الخاضعة لمراقبة قيد (${DomainRules.SUPPORTED_BROWSERS.size} متصفحاً مدعوماً)",
                    checked = cfg.blockUnsupportedBrowsers,
                    onCheckedChange = { onToggle("blockUnsupportedBrowsers", it, "منع المتصفحات غير المدعومة") },
                    pendingContent = pendingSlot("blockUnsupportedBrowsers")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر المتصفحات الداخلية",
                    subtitle = "صارم: يحظر التبويبات المخصّصة (Custom Tabs) حتى داخل Chrome وDuckDuckGo وFirefox، وأي WebView يملأ الشاشة داخل التطبيقات مثل تيليجرام وتابي وإنستجرام",
                    checked = cfg.blockInAppBrowsers,
                    onCheckedChange = { onToggle("blockInAppBrowsers", it, "حظر المتصفحات الداخلية") },
                    pendingContent = pendingSlot("blockInAppBrowsers")
                )
                DividerSoft()
                QaydToggleRow(
                    title = "حظر التطبيقات المثبّتة حديثاً",
                    subtitle = "يعتمد تطبيقاتك الحالية تلقائياً ويحظر أي تطبيق جديد فور تثبيته",
                    checked = cfg.blockNewApps,
                    onCheckedChange = { onToggle("blockNewApps", it, "حظر التطبيقات الجديدة") },
                    pendingContent = pendingSlot("blockNewApps")
                )
                if (health.deviceOwnerActive) {
                    DividerSoft()
                    QaydToggleRow(
                        title = "منع حذف التطبيقات الأخرى (Device Owner)",
                        subtitle = "خيار صارم إضافي عند تفعيل وضع Device Owner",
                        checked = cfg.blockUninstallOtherAppsWhenDeviceOwner,
                        onCheckedChange = { onToggle("blockUninstallOtherAppsWhenDeviceOwner", it, "منع حذف التطبيقات") },
                        pendingContent = pendingSlot("blockUninstallOtherAppsWhenDeviceOwner")
                    )
                    DividerSoft()
                    QaydToggleRow(
                        title = "قفل تصحيح USB / ADB (Device Owner)",
                        subtitle = "تحذير: لا تفعّله إلا بعد ربط شريك الأمان والتحقق منه",
                        checked = cfg.blockAdbWhenDeviceOwner,
                        onCheckedChange = { onToggle("blockAdbWhenDeviceOwner", it, "قفل تصحيح ADB") },
                        pendingContent = pendingSlot("blockAdbWhenDeviceOwner")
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
        item(key = "home_quote") {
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
                QaydTextField(
                    value = quoteDraft,
                    onValueChange = { quoteDraft = it },
                    label = "العبارة التحفيزية",
                    singleLine = false,
                    maxLines = 3
                )
                Spacer(Modifier.height(10.dp))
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
                                    .liquidClickable(pressedScale = 0.92f) { onSetCountdown(s) }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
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
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QaydTextField(
                        value = redirectDraft,
                        onValueChange = { redirectDraft = it },
                        label = "رابط توجيه آمن اختياري",
                        placeholder = "https://...",
                        forceLtr = true,
                        modifier = Modifier.weight(1f)
                    )
                    PillButton(
                        "حفظ",
                        onClick = { onSaveRedirect(redirectDraft) },
                        tone = PillTone.SOFT,
                        compact = true,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
        }

        item(key = "home_spacer") { Spacer(Modifier.height(12.dp)) }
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
            .liquidClickable(pressedScale = 0.93f, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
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
