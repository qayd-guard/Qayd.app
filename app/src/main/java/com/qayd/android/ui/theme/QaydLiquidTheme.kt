package com.qayd.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

@Immutable
data class QaydPalette(
    val isDark: Boolean,
    val bgBase: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val glassStrongTop: Color,
    val glassStrongBottom: Color,
    val glassBorder: Color,
    val glassBorderSoft: Color,
    val glassShadow: Color,
    val navBg: Color,
    val navActivePill: Color,
    val chipBg: Color,
    val inputBg: Color,
    val accentSky: Color,
    val accentEmerald: Color,
    val accentViolet: Color,
    val danger: Color,
    val amber: Color,
    val switchOff: Color,
    val orb1: Color,
    val orb2: Color,
    val orb3: Color,
    val orb4: Color,
    val orbAlpha: Float
)

val LightQaydPalette = QaydPalette(
    isDark = false,
    bgBase = Color(0xFFEEF4FB),
    textPrimary = Color(0xF00F172A),
    textSecondary = Color(0xD6334155),
    textMuted = Color(0xCC475569),
    glassTop = Color(0xB8FFFFFF),
    glassBottom = Color(0x6EFFFFFF),
    glassStrongTop = Color(0xE6FFFFFF),
    glassStrongBottom = Color(0xAAFFFFFF),
    glassBorder = Color(0xEBFFFFFF),
    glassBorderSoft = Color(0x140F172A),
    glassShadow = Color(0x1E2563EB),
    navBg = Color(0xCCFFFFFF),
    navActivePill = Color(0xFFFFFFFF),
    chipBg = Color(0x99FFFFFF),
    inputBg = Color(0xC2FFFFFF),
    accentSky = Color(0xFF0284C7),
    accentEmerald = Color(0xFF059669),
    accentViolet = Color(0xFF6366F1),
    danger = Color(0xFFE11D48),
    amber = Color(0xFFD97706),
    switchOff = Color(0x1F0F172A),
    orb1 = Color(0xFF7DD3FC),
    orb2 = Color(0xFF6EE7B7),
    orb3 = Color(0xFFC4B5FD),
    orb4 = Color(0xFFBAE6FD),
    orbAlpha = 0.56f
)

val DarkQaydPalette = QaydPalette(
    isDark = true,
    bgBase = Color(0xFF060A14),
    textPrimary = Color(0xF5FFFFFF),
    textSecondary = Color(0xB8E2E8F0),
    textMuted = Color(0xC794A3B8),
    glassTop = Color(0x26FFFFFF),
    glassBottom = Color(0x0FFFFFFF),
    glassStrongTop = Color(0x36FFFFFF),
    glassStrongBottom = Color(0x18FFFFFF),
    glassBorder = Color(0x38FFFFFF),
    glassBorderSoft = Color(0x1EFFFFFF),
    glassShadow = Color(0x66000000),
    navBg = Color(0xB812192A),
    navActivePill = Color(0x38FFFFFF),
    chipBg = Color(0x1EFFFFFF),
    inputBg = Color(0x88080E1C),
    accentSky = Color(0xFF38BDF8),
    accentEmerald = Color(0xFF34D399),
    accentViolet = Color(0xFF818CF8),
    danger = Color(0xFFFB7185),
    amber = Color(0xFFFBBF24),
    switchOff = Color(0x26FFFFFF),
    orb1 = Color(0xFF0EA5E9),
    orb2 = Color(0xFF10B981),
    orb3 = Color(0xFF6366F1),
    orb4 = Color(0xFF14B8A6),
    orbAlpha = 0.42f
)

val LocalQaydPalette = staticCompositionLocalOf { LightQaydPalette }

@Composable
fun QaydLiquidTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkQaydPalette else LightQaydPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accentSky,
            onPrimary = Color.White,
            secondary = palette.accentEmerald,
            tertiary = palette.accentViolet,
            background = palette.bgBase,
            onBackground = palette.textPrimary,
            surface = Color(0xFF0E172A),
            onSurface = palette.textPrimary,
            surfaceVariant = Color(0xFF162238),
            onSurfaceVariant = palette.textSecondary,
            outline = palette.glassBorder,
            error = palette.danger
        )
    } else {
        lightColorScheme(
            primary = palette.accentSky,
            onPrimary = Color.White,
            secondary = palette.accentEmerald,
            tertiary = palette.accentViolet,
            background = palette.bgBase,
            onBackground = palette.textPrimary,
            surface = Color(0xFFF6F9FE),
            onSurface = palette.textPrimary,
            surfaceVariant = Color(0xFFE6EEF9),
            onSurfaceVariant = palette.textSecondary,
            outline = Color(0x330F172A),
            error = palette.danger
        )
    }
    CompositionLocalProvider(
        LocalQaydPalette provides palette,
        LocalLayoutDirection provides LayoutDirection.Rtl
    ) {
        MaterialTheme(colorScheme = colorScheme) {
            content()
        }
    }
}
