package com.qayd.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.qayd.android.ui.theme.LocalQaydPalette
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Unified Apple/iOS-inspired rounded glass text field used across all Qayd screens & dialogs.
 * Renders a crisp single-line label cleanly ABOVE the rounded pill input (zero Material cutout
 * border gap, zero 2-line Arabic label clipping, and respects caller's Modifier.weight(1f)!).
 */
@Composable
fun QaydTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: String? = null,
    singleLine: Boolean = true,
    isPassword: Boolean = false,
    forceLtr: Boolean = false,
    leadingIcon: ImageVector? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    isError: Boolean = false,
    enabled: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4
) {
    val p = LocalQaydPalette.current
    var passwordVisible by remember { mutableStateOf(false) }
    val parentDir = LocalLayoutDirection.current
    val inputDir = if (forceLtr) LayoutDirection.Ltr else parentDir

    Column(modifier = modifier) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                color = if (isError) p.danger else p.textSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
        CompositionLocalProvider(LocalLayoutDirection provides inputDir) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = placeholder?.let {
                    {
                        Text(
                            it,
                            fontSize = 13.sp,
                            color = p.textMuted.copy(alpha = 0.65f),
                            maxLines = 1
                        )
                    }
                },
                leadingIcon = leadingIcon?.let {
                    { Icon(it, contentDescription = null, tint = p.textMuted, modifier = Modifier.size(18.dp)) }
                },
                trailingIcon = if (isPassword) {
                    {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (passwordVisible) "إخفاء كلمة المرور" else "إظهار كلمة المرور",
                            tint = p.textMuted,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .clickable { passwordVisible = !passwordVisible }
                        )
                    }
                } else null,
                visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
                singleLine = singleLine,
                maxLines = maxLines,
                isError = isError,
                enabled = enabled,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = p.textPrimary,
                    unfocusedTextColor = p.textPrimary,
                    disabledTextColor = p.textMuted,
                    focusedContainerColor = if (p.isDark) Color(0xAA0C1426) else Color(0xEBFFFFFF),
                    unfocusedContainerColor = if (p.isDark) Color(0x880B1324) else Color(0xCCFFFFFF),
                    disabledContainerColor = p.inputBg.copy(alpha = 0.55f),
                    focusedBorderColor = p.accentSky,
                    unfocusedBorderColor = if (p.isDark) Color(0x36FFFFFF) else Color(0x220F172A),
                    errorBorderColor = p.danger,
                    cursorColor = p.accentSky
                )
            )
        }
    }
}

/**
 * Polished iOS-inspired animated rounded squircle checkbox with bouncy checkmark & haptic tick.
 */
@Composable
fun QaydCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    accent: Color? = null,
    enabled: Boolean = true
) {
    val p = LocalQaydPalette.current
    val haptics = LocalHapticFeedback.current
    val activeColor = accent ?: p.accentSky
    val fill by animateColorAsState(
        targetValue = if (checked) activeColor else if (p.isDark) Color(0x1EFFFFFF) else Color(0x120F172A),
        animationSpec = androidx.compose.animation.core.spring(stiffness = 500f),
        label = "cb_fill"
    )
    val border by animateColorAsState(
        targetValue = if (checked) activeColor else if (p.isDark) Color(0x45FFFFFF) else Color(0x330F172A),
        animationSpec = androidx.compose.animation.core.spring(stiffness = 500f),
        label = "cb_border"
    )
    val checkScale by animateFloatAsState(
        targetValue = if (checked) 1f else 0.01f,
        animationSpec = QaydSprings.BouncyFloat,
        label = "cb_scale"
    )

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(fill)
            .border(1.5.dp, border, RoundedCornerShape(8.dp))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(size * 0.66f)
                .graphicsLayer {
                    scaleX = checkScale
                    scaleY = checkScale
                    alpha = if (checked) 1f else 0f
                }
        )
    }
}

/**
 * Sleek inline badge shown directly on an item/toggle that has a pending cancellation/change request,
 * featuring a clickable X button so users can cancel from the item itself OR from Pending Requests.
 */
@Composable
fun PendingCancelBadge(
    label: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalQaydPalette.current
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(p.amber.copy(alpha = 0.14f))
            .border(1.dp, p.amber.copy(alpha = 0.42f), CircleShape)
            .padding(start = 8.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.HourglassTop,
            contentDescription = null,
            tint = p.amber,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = label,
            color = p.amber,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(p.amber.copy(alpha = 0.24f))
                .liquidClickable(pressedScale = 0.85f) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCancel()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "إلغاء الطلب",
                tint = p.textPrimary,
                modifier = Modifier.size(11.dp)
            )
        }
    }
}

/**
 * Frosted Apple-inspired rounded modal dialog container replacing harsh default AlertDialogs.
 */
@Composable
fun QaydGlassDialog(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    maxContentHeight: Dp = 520.dp,
    footer: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalQaydPalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val shape = RoundedCornerShape(28.dp)
        val bgBrush = Brush.verticalGradient(
            if (p.isDark) listOf(Color(0xF5111B2E), Color(0xF80B1220))
            else listOf(Color(0xFAFFFFFF), Color(0xF5F3F7FD))
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .shadow(28.dp, shape, ambientColor = p.glassShadow, spotColor = p.glassShadow)
                .clip(shape)
                .background(bgBrush)
                .border(1.dp, p.glassBorder, shape)
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = p.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            color = p.textMuted,
                            fontSize = 11.5.sp
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(p.chipBg)
                        .border(1.dp, p.glassBorderSoft, CircleShape)
                        .liquidClickable(pressedScale = 0.88f, onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = p.textSecondary, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxContentHeight),
                content = content
            )
            Spacer(Modifier.height(14.dp))
            footer()
        }
    }
}

/**
 * Silky iOS-style snapping 12-hour wheel time picker (Hour 01–12 / Minute 00–59 / ص - م).
 * Internally converts to and from minutes since midnight (0..1439).
 */
@Composable
fun QaydWheelTimePicker(
    minutesOfDay: Int,
    onMinutesChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalQaydPalette.current
    val safeMins = ((minutesOfDay % 1440) + 1440) % 1440
    val hour24 = safeMins / 60
    val minute = safeMins % 60
    val isPm = hour24 >= 12
    val hour12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }

    fun emit(newHour12: Int, newMinute: Int, newIsPm: Boolean) {
        val h24 = when {
            newIsPm && newHour12 == 12 -> 12
            newIsPm -> newHour12 + 12
            !newIsPm && newHour12 == 12 -> 0
            else -> newHour12
        }
        onMinutesChange(h24 * 60 + newMinute.coerceIn(0, 59))
    }

    val hours = remember { (1..12).toList() }
    val minutes = remember { (0..59).toList() }

    val wheelHeight = 126.dp
    val itemHeight = 42.dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (p.isDark) Color(0x55080E1C) else Color(0x88E8F0FB))
            .border(1.dp, p.glassBorder, RoundedCornerShape(20.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // AM / PM smooth sliding pill toggle
        Column(
            modifier = Modifier
                .width(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(p.chipBg)
                .border(1.dp, p.glassBorderSoft, RoundedCornerShape(14.dp))
                .padding(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            AmPmPill(label = "ص", selected = !isPm) { if (isPm) emit(hour12, minute, false) }
            AmPmPill(label = "م", selected = isPm) { if (!isPm) emit(hour12, minute, true) }
        }

        // Force LTR ordering inside the numeric clock wheels (HH : MM)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(modifier = Modifier.weight(1f).height(wheelHeight)) {
                // Center highlight glass lens
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .height(itemHeight)
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.navActivePill)
                        .border(1.dp, p.accentSky.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NumericWheelColumn(
                        values = hours,
                        selectedValue = hour12,
                        itemHeight = itemHeight,
                        modifier = Modifier.weight(1f),
                        onValueSelected = { h -> emit(h, minute, isPm) }
                    )
                    Text(
                        text = ":",
                        color = p.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                    NumericWheelColumn(
                        values = minutes,
                        selectedValue = minute,
                        itemHeight = itemHeight,
                        modifier = Modifier.weight(1f),
                        onValueSelected = { m -> emit(hour12, m, isPm) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AmPmPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalQaydPalette.current
    val bg by animateColorAsState(
        targetValue = if (selected) p.accentSky else Color.Transparent,
        animationSpec = androidx.compose.animation.core.spring(stiffness = 460f),
        label = "ampm_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) Color.White else p.textSecondary,
        label = "ampm_fg"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .liquidClickable(pressedScale = 0.92f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NumericWheelColumn(
    values: List<Int>,
    selectedValue: Int,
    itemHeight: Dp,
    modifier: Modifier = Modifier,
    onValueSelected: (Int) -> Unit
) {
    val p = LocalQaydPalette.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val initialIdx = values.indexOf(selectedValue).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIdx)
    val snapFling = rememberSnapFlingBehavior(lazyListState = listState)

    val centerIndex by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo
                .minByOrNull { abs((it.offset + it.size / 2) - viewportCenter) }
                ?.index
                ?.coerceIn(0, values.lastIndex) ?: initialIdx
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .map { scrolling -> scrolling to centerIndex }
            .collect { (scrolling, idx) ->
                if (!scrolling) {
                    val v = values.getOrElse(idx) { values.first() }
                    if (v != selectedValue) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onValueSelected(v)
                    }
                }
            }
    }

    LazyColumn(
        state = listState,
        flingBehavior = snapFling,
        contentPadding = PaddingValues(vertical = itemHeight),
        modifier = modifier.height(itemHeight * 3)
    ) {
        items(values.size) { index ->
            val v = values[index]
            val isCentered = index == centerIndex
            val scale by animateFloatAsState(
                targetValue = if (isCentered) 1.08f else 0.84f,
                animationSpec = QaydSprings.GentleDetent,
                label = "wheel_scale"
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        scope.launch {
                            listState.animateScrollToItem(index)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onValueSelected(v)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = String.format(Locale.ENGLISH, "%02d", v),
                    color = if (isCentered) p.textPrimary else p.textMuted.copy(alpha = 0.55f),
                    fontSize = if (isCentered) 22.sp else 17.sp,
                    fontWeight = if (isCentered) FontWeight.ExtraBold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                )
            }
        }
    }
}

fun formatMinutes12h(m: Int): String {
    val safe = ((m % 1440) + 1440) % 1440
    val h24 = safe / 60
    val min = safe % 60
    val period = if (h24 >= 12) "م" else "ص"
    val h12 = when {
        h24 == 0 -> 12
        h24 > 12 -> h24 - 12
        else -> h24
    }
    return String.format(Locale.ENGLISH, "%02d:%02d %s", h12, min, period)
}

fun formatDurationRange(startMins: Int, endMins: Int): String {
    val s = ((startMins % 1440) + 1440) % 1440
    val e = ((endMins % 1440) + 1440) % 1440
    var diff = e - s
    if (diff <= 0) diff += 1440
    val h = diff / 60
    val m = diff % 60
    return when {
        h > 0 && m > 0 -> "$h س و $m د"
        h > 0 -> "$h س"
        else -> "$m د"
    }
}
