package com.qayd.android.ui.components

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Apple / iOS-inspired spring physics tuned for fluid, viscous, zero-jank motion at 60/120fps.
 */
object QaydSprings {
    val SnappyFloat = spring<Float>(dampingRatio = 0.80f, stiffness = 460f)
    val SmoothFloat = spring<Float>(dampingRatio = 0.86f, stiffness = 300f)
    val BouncyFloat = spring<Float>(dampingRatio = 0.62f, stiffness = 380f)
    val DpSnappy = spring<Dp>(dampingRatio = 0.78f, stiffness = 460f)
    val DpSmooth = spring<Dp>(dampingRatio = 0.82f, stiffness = 340f)
    val OffsetSmooth = spring<IntOffset>(dampingRatio = 0.88f, stiffness = 310f)
    val SizeSmooth = spring<IntSize>(dampingRatio = 0.86f, stiffness = 330f)
    val GentleDetent = spring<Float>(dampingRatio = 0.74f, stiffness = 400f)
}

/**
 * Adds a silky, tactile spring press-scale bounce without stealing click events.
 */
fun Modifier.liquidPressScale(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f
): Modifier = composed {
    if (!enabled) return@composed this
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = QaydSprings.BouncyFloat,
        label = "press_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(enabled) {
            awaitPointerEventScope {
                while (true) {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    waitForUpOrCancellation()
                    pressed = false
                }
            }
        }
}

/**
 * Clickable modifier with viscous spring compression + subtle iOS-style haptic feedback.
 */
fun Modifier.liquidClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    haptic: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = QaydSprings.BouncyFloat,
        label = "lc_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null
        ) {
            if (haptic) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        }
}

/**
 * Smooth directional slide + subtle depth scale transition for main tabs (iOS push/pop feel).
 */
fun qaydTabTransition(forward: Boolean): ContentTransform {
    val enterOffset: (Int) -> Int = { w -> if (forward) (w * 0.10f).toInt() else -(w * 0.10f).toInt() }
    val exitOffset: (Int) -> Int = { w -> if (forward) -(w * 0.08f).toInt() else (w * 0.08f).toInt() }
    return (slideInHorizontally(animationSpec = QaydSprings.OffsetSmooth, initialOffsetX = enterOffset) +
        fadeIn(animationSpec = QaydSprings.SmoothFloat) +
        scaleIn(initialScale = 0.975f, animationSpec = QaydSprings.SmoothFloat)) togetherWith
        (slideOutHorizontally(animationSpec = QaydSprings.OffsetSmooth, targetOffsetX = exitOffset) +
            fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
            scaleOut(targetScale = 0.98f, animationSpec = QaydSprings.SmoothFloat))
}

/**
 * Fluid iOS-style vertical sheet rise & settle for full-screen modals (e.g. Partner Auth screen).
 */
fun qaydSheetEnter() =
    slideInVertically(animationSpec = QaydSprings.OffsetSmooth, initialOffsetY = { (it * 0.92f).toInt() }) +
        fadeIn(animationSpec = QaydSprings.SmoothFloat)

fun qaydSheetExit() =
    slideOutVertically(animationSpec = QaydSprings.OffsetSmooth, targetOffsetY = { (it * 0.92f).toInt() }) +
        fadeOut(animationSpec = QaydSprings.SmoothFloat)
