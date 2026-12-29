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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.core.model.FocusSchedule
import com.qayd.android.core.model.QaydConfig
import com.qayd.android.core.security.ClockGuard
import com.qayd.android.ui.InstalledAppItem
import com.qayd.android.ui.components.LiquidGlassCard
import com.qayd.android.ui.components.LiquidIconBadge
import com.qayd.android.ui.components.LiquidSwitch
import com.qayd.android.ui.components.PillButton
import com.qayd.android.ui.components.PillTone
import com.qayd.android.ui.theme.LocalQaydPalette
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(
    cfg: QaydConfig,
    apps: List<InstalledAppItem>,
    onToggleForce: (Boolean) -> Unit,
    onSetDefaultMins: (Int) -> Unit,
    onAddSchedule: (FocusSchedule) -> Unit,
    onEnableSchedule: (String) -> Unit,
    onDisableSchedule: (String, String) -> Unit,
    onDeleteSchedule: (String, String, Boolean) -> Unit,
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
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
        item {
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
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15 to "15 د", 30 to "30 د", 60 to "ساعة", 90 to "90 د", 120 to "ساعتان").forEach { (m, lbl) ->
                        val sel = cfg.focusDefaultMinutes == m
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (sel) p.accentSky else p.chipBg)
                                .border(1.dp, if (sel) Color.Transparent else p.glassBorder, CircleShape)
                                .clickable { onSetDefaultMins(m) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(lbl, color = if (sel) Color.White else p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customMins,
                        onValueChange = { customMins = it.filter(Char::isDigit) },
                        label = { Text("مدة مخصصة (بالدقائق)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = qaydTextFieldColors()
                    )
                    PillButton("تطبيق", onClick = {
                        customMins.toIntOrNull()?.let(onSetDefaultMins)
                    }, tone = PillTone.SOFT, compact = true)
                }
            }
        }

        // Daily Schedules
        item {
            Text("جداولك اليومية", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }

        if (cfg.focusSchedules.isEmpty()) {
            item {
                LiquidGlassCard {
                    Text("لا توجد جداول تركيز يومية بعد. اضغط «+ جدول» لإنشاء روتين النوم أو الدراسة.", color = p.textMuted, fontSize = 12.5.sp)
                }
            }
        } else {
            items(cfg.focusSchedules, key = { it.id }) { fs ->
                LiquidGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(fs.name, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${formatMins(fs.startMinutes)} ← ${formatMins(fs.endMinutes)} • ${fs.whitelistedPackages.size} تطبيق مسموح",
                                color = p.textMuted,
                                fontSize = 11.5.sp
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
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { onDeleteSchedule(fs.id, fs.name, fs.enabled) }) {
                            Text(if (fs.enabled) "حذف الجدول" else "حذف (مباشر)", color = p.danger, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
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

private fun formatMins(m: Int): String = "%02d:%02d".format((m / 60) % 24, m % 60)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddFocusScheduleDialog(
    apps: List<InstalledAppItem>,
    onDismiss: () -> Unit,
    onSave: (String, Int, Int, Int, List<String>) -> Unit
) {
    var name by remember { mutableStateOf("وقت النوم") }
    var startHour by remember { mutableStateOf("22") }
    var startMin by remember { mutableStateOf("30") }
    var endHour by remember { mutableStateOf("6") }
    var endMin by remember { mutableStateOf("00") }
    var daysMask by remember { mutableIntStateOf(0x7F) }
    var allowed by remember { mutableStateOf(setOf<String>()) }
    val dayNames = listOf("أحد", "إثن", "ثلا", "أرب", "خمي", "جمع", "سبت")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("جدول تركيز جديد", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم الجدول") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = startHour, onValueChange = { startHour = it.filter(Char::isDigit).take(2) }, label = { Text("من (س)") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = startMin, onValueChange = { startMin = it.filter(Char::isDigit).take(2) }, label = { Text("د") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = endHour, onValueChange = { endHour = it.filter(Char::isDigit).take(2) }, label = { Text("إلى (س)") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = endMin, onValueChange = { endMin = it.filter(Char::isDigit).take(2) }, label = { Text("د") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    dayNames.forEachIndexed { idx, lbl ->
                        val bit = 1 shl idx
                        val active = (daysMask and bit) != 0
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) Color(0xFF0284C7) else Color(0x2294A3B8))
                                .clickable { daysMask = daysMask xor bit }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(lbl, color = if (active) Color.White else Color.Unspecified, fontSize = 11.sp)
                        }
                    }
                }
                Text("التطبيقات المسموح بها أثناء الجدول:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                LazyColumn(modifier = Modifier.heightIn(max = 140.dp)) {
                    items(apps.take(40)) { app ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable {
                            allowed = if (app.packageName in allowed) allowed - app.packageName else allowed + app.packageName
                        }) {
                            Checkbox(checked = app.packageName in allowed, onCheckedChange = {
                                allowed = if (it) allowed + app.packageName else allowed - app.packageName
                            })
                            Text(app.label, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val sh = (startHour.toIntOrNull() ?: 22).coerceIn(0, 23)
                val sm = (startMin.toIntOrNull() ?: 30).coerceIn(0, 59)
                val eh = (endHour.toIntOrNull() ?: 6).coerceIn(0, 23)
                val em = (endMin.toIntOrNull() ?: 0).coerceIn(0, 59)
                onSave(name.ifBlank { "جدول تركيز" }, sh * 60 + sm, eh * 60 + em, daysMask, allowed.toList())
            }) { Text("حفظ الجدول") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
