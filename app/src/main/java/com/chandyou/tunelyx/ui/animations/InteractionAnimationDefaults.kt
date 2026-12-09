package com.chandyou.tunelyx.ui.animations

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

@Immutable
data class MusicInteractionPalette(
    val active: Color = Color(0xFFF3F3ED),
    val inactive: Color = Color(0xFFD6D6D0),
    val ripple: Color = Color(0xFFF3F3ED),
    val sparkle: Color = Color(0xFFFFFFFF),
    val cutoutContrast: Color = Color(0xFF101014),
    val disabledAlpha: Float = 0.34f
)

internal object MusicInteractionDefaults {
    val TouchTargetSize: Dp = 52.dp
    val IconSize: Dp = 26.dp
    const val VectorViewport: Float = 24f
    const val StrokeWidth24: Float = 1.85f
    const val PressScale: Float = 0.88f

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.58f,
        stiffness = 540f
    )

    fun <T> settleSpring() = spring<T>(
        dampingRatio = 0.72f,
        stiffness = 380f
    )
}

internal val LocalPowerSaveMode = staticCompositionLocalOf { false }

@Composable
internal fun rememberReducedMotionEnabled(override: Boolean? = null): Boolean {
    if (override != null) return override
    if (LocalPowerSaveMode.current) return true
    val context = LocalContext.current
    return remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Throwable) {
            false
        }
    }
}

internal fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

internal fun clamp01(value: Float): Float = value.coerceIn(0f, 1f)

internal fun lerpColor(start: Color, stop: Color, fraction: Float): Color {
    val t = clamp01(fraction)
    return Color(
        red = lerpFloat(start.red, stop.red, t),
        green = lerpFloat(start.green, stop.green, t),
        blue = lerpFloat(start.blue, stop.blue, t),
        alpha = lerpFloat(start.alpha, stop.alpha, t)
    )
}

@Composable
internal fun TactileActionContainer(
    onClick: () -> Unit,
    enabled: Boolean,
    selected: Boolean?,
    contentDesc: String,
    touchSize: Dp,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    enableClickable: Boolean = true,
    content: @Composable BoxScope.(pressScale: Float) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale = remember { Animatable(1f) }

    LaunchedEffect(isPressed, enabled, reducedMotion) {
        val target = if (isPressed && enabled) MusicInteractionDefaults.PressScale else 1f
        if (reducedMotion) {
            pressScale.snapTo(target)
        } else {
            pressScale.animateTo(
                targetValue = target,
                animationSpec = if (isPressed) {
                    tween(durationMillis = 75, easing = FastOutSlowInEasing)
                } else {
                    MusicInteractionDefaults.snappySpring()
                }
            )
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(touchSize)
            .semantics {
                contentDescription = contentDesc
                if (selected != null) {
                    semanticsSelected = selected
                }
            }
            .then(
                if (enableClickable) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        role = if (selected != null) Role.Tab else Role.Button,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .graphicsLayer { clip = false }
    ) {
        content(pressScale.value)
    }
}

internal inline fun DrawScope.inIconViewport(
    iconSizePx: Float,
    block: DrawScope.() -> Unit
) {
    val scale = iconSizePx / MusicInteractionDefaults.VectorViewport
    val offsetX = (size.width - iconSizePx) * 0.5f
    val offsetY = (size.height - iconSizePx) * 0.5f
    withTransform({
        translate(left = offsetX, top = offsetY)
        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
    }) {
        block()
    }
}

internal fun DrawScope.drawCircularRipple(
    progress: Float,
    color: Color,
    maxRadius: Float,
    strokeWidth: Float,
    alphaPeak: Float = 0.40f
) {
    if (progress <= 0.001f || progress >= 0.999f) return
    val eased = 1f - (1f - progress) * (1f - progress)
    val radius = lerpFloat(maxRadius * 0.28f, maxRadius, eased)
    val alpha = (1f - progress) * alphaPeak
    drawCircle(
        color = color.copy(alpha = alpha),
        radius = radius,
        center = center,
        style = Stroke(width = strokeWidth * (1f - progress * 0.45f))
    )
}

internal fun DrawScope.drawFourPointSpark(
    progress: Float,
    cx: Float,
    cy: Float,
    maxArm: Float,
    color: Color,
    alphaFactor: Float
) {
    if (progress <= 0.001f || progress >= 0.999f) return
    val pulse = sin(progress * PI).toFloat()
    val arm = maxArm * pulse * 1.15f
    val alpha = pulse * alphaFactor
    drawLine(
        color = color.copy(alpha = alpha),
        start = Offset(cx - arm, cy),
        end = Offset(cx + arm, cy),
        strokeWidth = 1.25f,
        cap = androidx.compose.ui.graphics.StrokeCap.Round
    )
    drawLine(
        color = color.copy(alpha = alpha),
        start = Offset(cx, cy - arm),
        end = Offset(cx, cy + arm),
        strokeWidth = 1.25f,
        cap = androidx.compose.ui.graphics.StrokeCap.Round
    )
}
