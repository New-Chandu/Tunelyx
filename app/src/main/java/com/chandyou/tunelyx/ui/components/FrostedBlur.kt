package com.chandyou.tunelyx.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

enum class BlurStrength(val displayName: String, val radiusDp: Float) {
    SUBTLE("Subtle", 10f),
    BALANCED("Balanced", 18f),
    DEEP("Deep", 26f)
}

@Stable
class FrostedBackdropState(
    val hazeState: HazeState?,
    val enabled: Boolean,
    val radiusDp: Float,
    val isDark: Boolean,
    val fallbackBackground: Color
)

val LocalFrostedBackdrop = compositionLocalOf<FrostedBackdropState?> { null }

/**
 * Creates a hardware-accelerated backdrop blur coordinator powered by Haze (RenderEffect on API 33+).
 * Leaves Haze inactive when [enabled] is false so zero offscreen backdrop work runs.
 */
@Composable
fun rememberFrostedBackdropState(
    enabled: Boolean,
    strength: BlurStrength,
    isDark: Boolean,
    fallbackBackground: Color = if (isDark) Color.Black else Color(0xFFF8FAFC)
): FrostedBackdropState {
    val hazeState = rememberHazeState()
    return remember(hazeState, enabled, strength, isDark, fallbackBackground) {
        FrostedBackdropState(
            hazeState = if (enabled) hazeState else null,
            enabled = enabled,
            radiusDp = strength.radiusDp,
            isDark = isDark,
            fallbackBackground = fallbackBackground
        )
    }
}

/**
 * Marks the root background + screen content container as the visual source sampled by
 * [frostedGlass] overlays via Haze. Must wrap an opaque background (e.g. bgBase).
 */
fun Modifier.recordFrostedBackdrop(state: FrostedBackdropState?): Modifier {
    if (state == null || !state.enabled || state.hazeState == null) return this
    return this.hazeSource(state = state.hazeState)
}

/**
 * Applies a hardware-optimized frosted glass blur behind this surface via Haze using downscaled
 * input sampling ([inputScaleFactor]), glass tint, lightweight film noise, optional top highlight,
 * and border. Falls back cleanly to solid [fallbackTint] when blur is disabled.
 */
@OptIn(ExperimentalHazeApi::class)
fun Modifier.frostedGlass(
    shape: Shape,
    tint: Color,
    fallbackTint: Color = tint,
    borderColor: Color = Color.Unspecified,
    borderWidth: Dp = 0.8.dp,
    radiusScale: Float = 1f,
    noiseFactor: Float? = null,
    specularHighlight: Boolean = true,
    inputScaleFactor: Float = 0.5f
): Modifier = composed {
    val backdrop = LocalFrostedBackdrop.current
    if (backdrop == null || !backdrop.enabled || backdrop.hazeState == null) {
        return@composed this
            .clip(shape)
            .background(fallbackTint)
            .then(
                if (borderColor != Color.Unspecified) Modifier.border(borderWidth, borderColor, shape)
                else Modifier
            )
    }

    val blurRadius = (backdrop.radiusDp * radiusScale).coerceAtLeast(4f).dp
    val effectiveNoise = noiseFactor ?: if (backdrop.isDark) 0.06f else 0.05f
    val clampedScale = inputScaleFactor.coerceIn(0.25f, 1f)
    val style = remember(backdrop.fallbackBackground, tint, blurRadius, effectiveNoise) {
        HazeStyle(
            backgroundColor = backdrop.fallbackBackground,
            tint = HazeTint(color = tint),
            blurRadius = blurRadius,
            noiseFactor = effectiveNoise
        )
    }

    this
        .clip(shape)
        .hazeEffect(
            state = backdrop.hazeState,
            style = style
        ) {
            inputScale = HazeInputScale.Fixed(clampedScale)
        }
        .then(
            if (specularHighlight) {
                Modifier.drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = if (backdrop.isDark) 0.06f else 0.22f),
                            0.28f to Color.Transparent
                        )
                    )
                }
            } else {
                Modifier
            }
        )
        .then(
            if (borderColor != Color.Unspecified) Modifier.border(borderWidth, borderColor, shape)
            else Modifier
        )
}

/**
 * Self-contained hardware RenderEffect blur for static background artwork behind foreground overlays.
 * Never attach this modifier to foreground text or interactive containers.
 */
fun Modifier.artworkFrostBlur(
    enabled: Boolean,
    strength: BlurStrength,
    factor: Float = 0.85f
): Modifier {
    if (!enabled) return this
    return this.graphicsLayer {
        val radiusPx = (strength.radiusDp * factor).dp.toPx().coerceAtLeast(1f)
        renderEffect = BlurEffect(radiusPx, radiusPx, TileMode.Clamp)
        clip = true
    }
}
