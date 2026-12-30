package com.qayd.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.core.model.FocusSchedule
import com.qayd.android.core.model.PendingChallenge
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.ui.InstalledAppItem
import com.qayd.android.ui.PendingMatcher
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.LiquidIconBadge
import com.qayd.android.ui.components.LiquidSwitch
import com.qayd.android.ui.components.PendingCancelBadge
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.components.QaydCheckbox
import com.qayd.android.ui.components.QaydGlassDialog
import com.qayd.android.ui.components.QaydSprings
import com.qayd.android.ui.components.QaydTextField
import com.qayd.android.ui.components.QaydWheelTimePicker
import com.qayd.android.ui.components.formatDurationRange
import com.qayd.android.ui.components.formatMinutes12h
import com.qayd.android.ui.components.liquidClickable
import com.qayd.android.ui.theme.LocalQaydPalette
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(
    cfg: QaydConfig,
    apps: List<InstalledAppItem>,
    pending: List<PendingChallenge>,
    onToggleForce: (Boolean) -> Unit,
    onSetDefaultMins: (Int) -> Unit,
    onAddSchedule: (FocusSchedule) -> Unit,
    onEnableSchedule: (String) -> Unit,
    onDisableSchedule: (String, String) -> Unit,
    onDeleteSchedule: (String, String, Boolean) -> Unit,
    onCancelChallenge: (String) -> Unit,
    newId: () -> String
) {
    val p = LocalQaydPalette.current
    var showAddDialog by remember { mutableStateOf(false) }
    var customMins by remember(cfg.focusDefaultMinutes) { mutableStateOf(cfg.focusDefaultMinutes.toString()) }
    var nowSec by remember { mutableStateOf(ClockGuard.nowEpochSec()) }

    LaunchedEffect(cfg.focusModeForceEnabled, cfg.focusActiveUntilEpochSec) {
        while (cfg.focusModeForceEnabled) {
            nowSec = ClockGuard.nowEpochSec()
            delay(1000)
        }
    }

    val remSec = if (cfg.focusModeForceEnabled && cfg.focusActiveUntilEpochSec > 0L) {
        (cfg.focusActiveUntilEpochSec - nowSec).coerceAtLeast(0L)
    } else 0L

    val deepFocusPending = PendingMatcher.findForFlag(pending, "focusModeForceEnabled")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "focus_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("وضع التركيز والروتين اليومي", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("حدّد أوقات النوم أو الدراسة لتبقى التطبيقات الضرورية فقط.", color = p.textMuted, fontSize = 12.sp)
                }
                PillButton("+ جدول", onClick = { showAddDialog = true }, compact = true)
            }
        }

        // Immediate Deep Focus Card
        item(key = "focus_deep") {
            LiquidGlassCard(strong = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        LiquidIconBadge(Icons.Rounded.Schedule, p.accentViolet)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (cfg.focusModeForceEnabled) "التركيز العميق نشط الآن" else "التركيز العميق غير مفعّل",
                                color = p.textPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (cfg.focusModeForceEnabled) {
                                    val m = remSec / 60; val s = remSec % 60
                                    "المتبقي: %02d:%02d — تُسمح تطبيقات الاتصال والنظام فقط".format(m, s)
                                } else "فعّله فوراً لإبعاد المشتّتات لمدة ${cfg.focusDefaultMinutes} دقيقة.",
                                color = if (cfg.focusModeForceEnabled) p.accentEmerald else p.textMuted,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                    LiquidSwitch(checked = cfg.focusModeForceEnabled, onCheckedChange = onToggleForce)
                }
                AnimatedVisibility(
                    visible = deepFocusPending != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    deepFocusPending?.let { ch ->
                        Box(modifier = Modifier.padding(top = 8.dp)) {
                            PendingCancelBadge(
                                label = PendingMatcher.badgeLabel(ch),
                                onCancel = { onCancelChallenge(ch.requestId) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15 to "15 د", 30 to "30 د", 60 to "ساعة", 90 to "90 د", 120 to "ساعتان").forEach { (m, lbl) ->
                        val sel = cfg.focusDefaultMinutes == m
                        val bg by animateColorAsState(if (sel) p.accentSky else p.chipBg, label = "fm_bg")
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(bg)
                                .border(1.dp, if (sel) Color.Transparent else p.glassBorder, CircleShape)
                                .liquidClickable(pressedScale = 0.92f) { onSetDefaultMins(m) }
                                .padding(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Text(lbl, color = if (sel) Color.White else p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QaydTextField(
                        value = customMins,
                        onValueChange = { customMins = it.filter(Char::isDigit).take(4) },
                        label = "مدة مخصصة (بالدقائق)",
                        forceLtr = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    PillButton(
                        "تطبيق",
                        onClick = { customMins.toIntOrNull()?.let(onSetDefaultMins) },
                        tone = PillTone.SOFT,
                        compact = true,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
        }

        // Daily Schedules
        item(key = "focus_list_header") {
            Text("جداولك اليومية (${cfg.focusSchedules.size})", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }

        if (cfg.focusSchedules.isEmpty()) {
            item(key = "focus_empty") {
                LiquidGlassCard {
                    Text("لا توجد جداول تركيز يومية بعد. اضغط «+ جدول» لإنشاء روتين النوم أو الدراسة.", color = p.textMuted, fontSize = 12.5.sp)
                }
            }
        } else {
            items(cfg.focusSchedules, key = { it.id }) { fs ->
                val schPending = PendingMatcher.findForSchedule(pending, fs.id)
                val daySummary = formatDaysMask(fs.daysMask)
                LiquidGlassCard(modifier = Modifier.animateItem()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(fs.name, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${formatMinutes12h(fs.startMinutes)} ← ${formatMinutes12h(fs.endMinutes)} • ${formatDurationRange(fs.startMinutes, fs.endMinutes)}",
                                color = p.accentSky,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "$daySummary • ${fs.whitelistedPackages.size} تطبيق مسموح",
                                color = p.textMuted,
                                fontSize = 11.sp
                            )
                        }
                        LiquidSwitch(
                            checked = fs.enabled,
                            onCheckedChange = { enable ->
                                if (enable) onEnableSchedule(fs.id)
                                else onDisableSchedule(fs.id, fs.name)
                            }
                        )
                    }
                    AnimatedVisibility(
                        visible = schPending != null,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        schPending?.let { ch ->
                            Box(modifier = Modifier.padding(top = 8.dp)) {
                                PendingCancelBadge(
                                    label = PendingMatcher.badgeLabel(ch),
                                    onCancel = { onCancelChallenge(ch.requestId) }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { onDeleteSchedule(fs.id, fs.name, fs.enabled) }) {
                            Text(if (fs.enabled) "حذف الجدول" else "حذف (مباشر)", color = p.danger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        item(key = "focus_spacer") { Spacer(Modifier.height(12.dp)) }
    }

    if (showAddDialog) {
        AddFocusScheduleDialog(
            apps = apps,
            onDismiss = { showAddDialog = false },
            onSave = { name, startM, endM, daysMask, allowed ->
                onAddSchedule(FocusSchedule(newId(), name, true, daysMask, startM, endM, allowed))
                showAddDialog = false
            }
        )
    }
}

private fun formatDaysMask(mask: Int): String {
    if ((mask and 0x7F) == 0x7F) return "يومياً"
    val names = listOf("أحد", "إثن", "ثلا", "أرب", "خمي", "جمع", "سبت")
    val active = names.filterIndexed { i, _ -> (mask and (1 shl i)) != 0 }
    return active.ifEmpty { listOf("بدون أيام") }.joinToString("، ")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddFocusScheduleDialog(
    apps: List<InstalledAppItem>,
    onDismiss: () -> Unit,
    onSave: (String, Int, Int, Int, List<String>) -> Unit
) {
    val p = LocalQaydPalette.current
    var name by remember { mutableStateOf("وقت النوم") }
    var startMinutes by remember { mutableIntStateOf(22 * 60 + 30) }
    var endMinutes by remember { mutableIntStateOf(6 * 60) }
    var daysMask by remember { mutableIntStateOf(0x7F) }
    var allowed by remember { mutableStateOf(setOf<String>()) }
    var searchQuery by remember { mutableStateOf("") }
    var showOnlySelected by remember { mutableStateOf(false) }

    val dayNames = listOf("أحد", "إثن", "ثلا", "أرب", "خمي", "جمع", "سبت")

    // ALL installed apps shown (NO .take(40) limit!), sorted Arabic first then English!
    val filteredApps = remember(apps, searchQuery, showOnlySelected, allowed) {
        val q = searchQuery.trim()
        apps.filter { app ->
            val matchQuery = q.isEmpty() ||
                app.label.contains(q, ignoreCase = true) ||
                app.packageName.contains(q, ignoreCase = true)
            val matchSelected = !showOnlySelected || app.packageName in allowed
            matchQuery && matchSelected
        }
    }

    QaydGlassDialog(
        title = "إنشاء جدول تركيز جديد",
        subtitle = "المدة: ${formatDurationRange(startMinutes, endMinutes)} (${formatMinutes12h(startMinutes)} ← ${formatMinutes12h(endMinutes)})",
        maxContentHeight = 560.dp,
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PillButton(
                    text = "إلغاء",
                    onClick = onDismiss,
                    tone = PillTone.SOFT,
                    modifier = Modifier.weight(1f)
                )
                PillButton(
                    text = "حفظ الجدول",
                    onClick = {
                        val cleanMask = if (daysMask == 0) 0x7F else daysMask
                        onSave(name.trim().ifBlank { "جدول تركيز" }, startMinutes, endMinutes, cleanMask, allowed.toList())
                    },
                    tone = PillTone.PRIMARY,
                    modifier = Modifier.weight(1.4f)
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QaydTextField(
                value = name,
                onValueChange = { name = it },
                label = "اسم الجدول (مثال: وقت النوم / المذاكرة)",
                leadingIcon = Icons.Rounded.Label
            )

            // Start Time Wheel Picker
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("وقت البدء", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(formatMinutes12h(startMinutes), color = p.accentSky, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                QaydWheelTimePicker(
                    minutesOfDay = startMinutes,
                    onMinutesChange = { startMinutes = it }
                )
            }

            // End Time Wheel Picker
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("وقت الانتهاء", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(formatMinutes12h(endMinutes), color = p.accentEmerald, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                QaydWheelTimePicker(
                    minutesOfDay = endMinutes,
                    onMinutesChange = { endMinutes = it }
                )
            }

            // Days Selector + quick presets
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("أيام التكرار", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniPresetPill("الكل", daysMask == 0x7F) { daysMask = 0x7F }
                        MiniPresetPill("أسبوع العمل", daysMask == 0x1F) { daysMask = 0x1F }
                        MiniPresetPill("الويكند", daysMask == 0x60) { daysMask = 0x60 }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    dayNames.forEachIndexed { idx, lbl ->
                        val bit = 1 shl idx
                        val active = (daysMask and bit) != 0
                        val bg by animateColorAsState(
                            targetValue = if (active) p.accentSky else p.chipBg,
                            label = "day_bg"
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(bg)
                                .border(1.dp, if (active) Color.Transparent else p.glassBorder, CircleShape)
                                .liquidClickable(pressedScale = 0.90f) { daysMask = daysMask xor bit }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = lbl,
                                color = if (active) Color.White else p.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // ALL Installed Apps Picker (Searchable, Arabic first, NO cap!)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "التطبيقات المسموح بها (${allowed.size} / ${apps.size})",
                        color = p.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (allowed.isNotEmpty()) {
                        MiniPresetPill(
                            text = if (showOnlySelected) "عرض الكل" else "المحددة فقط",
                            active = showOnlySelected
                        ) { showOnlySelected = !showOnlySelected }
                    }
                }
                QaydTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = "ابحث بين جميع التطبيقات (${apps.size})",
                    leadingIcon = Icons.Rounded.Search
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 230.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (p.isDark) Color(0x44080E1C) else Color(0x77FFFFFF))
                        .border(1.dp, p.glassBorderSoft, RoundedCornerShape(18.dp))
                ) {
                    if (filteredApps.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            Text("لا توجد تطبيقات مطابقة للبحث.", color = p.textMuted, fontSize = 12.sp)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().height(220.dp).animateContentSize(QaydSprings.SizeSmooth),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            items(filteredApps, key = { it.packageName }) { app ->
                                val isChecked = app.packageName in allowed
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .liquidClickable(pressedScale = 0.985f) {
                                            allowed = if (isChecked) allowed - app.packageName else allowed + app.packageName
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    QaydCheckbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            allowed = if (checked) allowed + app.packageName else allowed - app.packageName
                                        },
                                        accent = p.accentEmerald
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            color = p.textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = if (isChecked) FontWeight.Bold else FontWeight.Medium
                                        )
                                        Text(
                                            text = app.packageName,
                                            color = p.textMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPresetPill(text: String, active: Boolean, onClick: () -> Unit) {
    val p = LocalQaydPalette.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) p.accentEmerald.copy(alpha = 0.2f) else p.chipBg)
            .border(1.dp, if (active) p.accentEmerald.copy(alpha = 0.55f) else p.glassBorderSoft, CircleShape)
            .liquidClickable(pressedScale = 0.92f, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = if (active) p.accentEmerald else p.textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
