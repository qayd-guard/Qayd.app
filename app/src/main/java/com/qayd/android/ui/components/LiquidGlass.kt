package com.qayd.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qayd.android.ui.theme.LocalQaydPalette

@Composable
fun AuroraBackdrop(modifier: Modifier = Modifier) {
    val p = LocalQaydPalette.current
    val inf = rememberInfiniteTransition(label = "aurora")
    val drift1 by inf.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(14000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d1"
    )
    val drift2 by inf.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(18000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d2"
    )

    Box(modifier = modifier.fillMaxSize().background(p.bgBase)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(p.orb1.copy(alpha = p.orbAlpha), Color.Transparent),
                    center = Offset(w * (0.85f - 0.25f * drift1), h * (0.08f + 0.14f * drift1)),
                    radius = w * 0.78f
                ),
                radius = w * 0.78f,
                center = Offset(w * (0.85f - 0.25f * drift1), h * (0.08f + 0.14f * drift1))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(p.orb2.copy(alpha = p.orbAlpha), Color.Transparent),
                    center = Offset(w * (0.12f + 0.22f * drift2), h * (0.88f - 0.16f * drift2)),
                    radius = w * 0.80f
                ),
                radius = w * 0.80f,
                center = Offset(w * (0.12f + 0.22f * drift2), h * (0.88f - 0.16f * drift2))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(p.orb3.copy(alpha = p.orbAlpha * 0.72f), Color.Transparent),
                    center = Offset(w * (0.28f + 0.30f * drift1), h * (0.38f - 0.10f * drift2)),
                    radius = w * 0.68f
                ),
                radius = w * 0.68f,
                center = Offset(w * (0.28f + 0.30f * drift1), h * (0.38f - 0.10f * drift2))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(p.orb4.copy(alpha = p.orbAlpha * 0.55f), Color.Transparent),
                    center = Offset(w * (0.78f - 0.18f * drift2), h * (0.75f - 0.12f * drift1)),
                    radius = w * 0.60f
                ),
                radius = w * 0.60f,
                center = Offset(w * (0.78f - 0.18f * drift2), h * (0.75f - 0.12f * drift1))
            )
        }
    }
}

@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    strong: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalQaydPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = Brush.linearGradient(
        colors = if (strong) listOf(p.glassStrongTop, p.glassStrongBottom)
        else listOf(p.glassTop, p.glassBottom)
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (p.isDark) 10.dp else 14.dp,
                shape = shape,
                ambientColor = p.glassShadow,
                spotColor = p.glassShadow
            )
            .clip(shape)
            .background(bgBrush)
            .border(width = 1.dp, color = p.glassBorder, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun LiquidIconBadge(
    icon: ImageVector,
    tint: Color,
    size: Dp = 40.dp,
    content: (@Composable BoxScope.() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(13.dp))
            .background(tint.copy(alpha = 0.15f))
            .border(1.dp, tint.copy(alpha = 0.28f), RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (content != null) content()
        else Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.54f))
    }
}

@Composable
fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val p = LocalQaydPalette.current
    val trackW = 50.dp
    val trackH = 29.dp
    val thumbSize = 23.dp
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) (trackW - thumbSize - 3.dp) else 3.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f),
        label = "sw_offset"
    )
    val trackBrush = if (checked) {
        Brush.horizontalGradient(listOf(p.accentSky, p.accentEmerald))
    } else {
        Brush.horizontalGradient(listOf(p.switchOff, p.switchOff))
    }

    // Force LTR layout inside the switch pill for predictable thumb slide
    Box(
        modifier = modifier
            .size(trackW, trackH)
            .clip(CircleShape)
            .background(trackBrush)
            .border(
                1.dp,
                if (checked) Color.White.copy(alpha = 0.4f) else p.glassBorderSoft,
                CircleShape
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(thumbSize)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

enum class PillTone { PRIMARY, SOFT, DANGER, EMERALD }

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: PillTone = PillTone.PRIMARY,
    compact: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val p = LocalQaydPalette.current
    val bgBrush = when (tone) {
        PillTone.PRIMARY -> Brush.horizontalGradient(listOf(p.accentSky, p.accentEmerald))
        PillTone.EMERALD -> Brush.horizontalGradient(listOf(p.accentEmerald, Color(0xFF14B8A6)))
        PillTone.DANGER -> Brush.horizontalGradient(listOf(p.danger, Color(0xFFF43F5E)))
        PillTone.SOFT -> Brush.horizontalGradient(listOf(p.chipBg, p.chipBg))
    }
    val fg = if (tone == PillTone.SOFT) p.textPrimary else Color.White
    val borderColor = if (tone == PillTone.SOFT) p.glassBorder else Color.White.copy(alpha = 0.35f)

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (enabled) bgBrush else Brush.horizontalGradient(listOf(p.switchOff, p.switchOff)))
            .border(1.dp, borderColor, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(
                horizontal = if (compact) 12.dp else 18.dp,
                vertical = if (compact) 7.dp else 11.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(if (compact) 15.dp else 18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = if (enabled) fg else p.textMuted,
            fontSize = if (compact) 12.sp else 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GlassChip(
    label: String,
    accent: Color? = null,
    onRemove: (() -> Unit)? = null
) {
    val p = LocalQaydPalette.current
    val border = accent?.copy(alpha = 0.45f) ?: p.glassBorder
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(accent?.copy(alpha = 0.14f) ?: p.chipBg)
            .border(1.dp, border, CircleShape)
            .padding(start = 12.dp, end = if (onRemove != null) 6.dp else 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = accent ?: p.textPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (onRemove != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(p.textMuted.copy(alpha = 0.16f))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "حذف",
                    tint = p.textSecondary,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
fun SegmentedGlass(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalQaydPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(p.chipBg)
            .border(1.dp, p.glassBorder, CircleShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) p.navActivePill else Color.Transparent,
                label = "seg_bg"
            )
            val fg by animateColorAsState(
                targetValue = if (selected) p.textPrimary else p.textSecondary,
                label = "seg_fg"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable { onSelect(idx) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun QaydToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    badge: String? = null
) {
    val p = LocalQaydPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = p.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (!badge.isNullOrBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.accentEmerald.copy(alpha = 0.16f))
                            .border(1.dp, p.accentEmerald.copy(alpha = 0.35f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(badge, color = p.accentEmerald, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = p.textMuted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )
        }
        LiquidSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

data class NavTabItem(val id: String, val label: String, val icon: ImageVector)

@Composable
fun FloatingNavCapsule(
    items: List<NavTabItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalQaydPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .shadow(elevation = 20.dp, shape = CircleShape, ambientColor = p.glassShadow, spotColor = p.glassShadow)
            .clip(CircleShape)
            .background(p.navBg)
            .border(1.dp, p.glassBorder, CircleShape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val active = item.id == selectedId
            val bg by animateColorAsState(if (active) p.navActivePill else Color.Transparent, label = "nav_bg")
            val fg by animateColorAsState(if (active) p.accentSky else p.textSecondary, label = "nav_fg")
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable { onSelect(item.id) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(item.icon, contentDescription = item.label, tint = fg, modifier = Modifier.size(21.dp))
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.label,
                    color = fg,
                    fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
