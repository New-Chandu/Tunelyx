package com.chandyou.tunelyx.ui.animations

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

@Composable
private fun AlertTactileContainer(
    onClick: (() -> Unit)?,
    enabled: Boolean,
    contentDesc: String,
    touchSize: Dp,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(pressScale: Float) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale = remember { Animatable(1f) }

    LaunchedEffect(isPressed, enabled, reducedMotion) {
        val target = if (isPressed && enabled && onClick != null) {
            MusicInteractionDefaults.PressScale
        } else {
            1f
        }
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

    val clickableMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick
        )
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(touchSize)
            .semantics { contentDescription = contentDesc }
            .then(clickableMod)
            .graphicsLayer { clip = false }
    ) {
        content(pressScale.value)
    }
}

private inline fun DrawScope.inViewport24Alert(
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

private fun DrawScope.drawAlertPulseRing(
    progress: Float,
    color: Color,
    maxRadius: Float,
    strokeWidth: Float
) {
    if (progress <= 0.001f || progress >= 0.999f) return
    val eased = 1f - (1f - progress) * (1f - progress)
    val radius = lerpFloat(maxRadius * 0.28f, maxRadius, eased)
    val alpha = (1f - progress) * 0.38f
    drawCircle(
        color = color.copy(alpha = alpha),
        radius = radius,
        center = center,
        style = Stroke(width = strokeWidth * (1f - progress * 0.45f))
    )
}

/**
 * Animated Empty/Error Alert <-> Loading 3-Dots indicator.
 */
@Composable
fun AlertToLoadingStateIcon(
    isLoading: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    touchSize: Dp = 64.dp,
    iconSize: Dp = 40.dp,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = if (isLoading) "Refreshing songs" else "No songs found"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var hasInitialized by remember { mutableStateOf(false) }

    val morph = remember { Animatable(if (isLoading) 1f else 0f) }
    val waveAmp = remember { Animatable(if (isLoading && !reducedMotion) 1f else 0f) }
    val wavePhase = remember { Animatable(0f) }
    val rippleProgress = remember { Animatable(0f) }

    val trianglePath = remember { buildRoundedAlertTrianglePath() }
    val triangleMeasure = remember { PathMeasure().apply { setPath(trianglePath, false) } }
    val partialTrianglePath = remember { Path() }

    LaunchedEffect(isLoading, reducedMotion) {
        if (!hasInitialized) {
            hasInitialized = true
            morph.snapTo(if (isLoading) 1f else 0f)
            waveAmp.snapTo(if (isLoading && !reducedMotion) 1f else 0f)
            if (isLoading && !reducedMotion) {
                while (isActive) {
                    wavePhase.snapTo(wavePhase.value % (2f * PI).toFloat())
                    wavePhase.animateTo(
                        targetValue = wavePhase.value + (2f * PI).toFloat(),
                        animationSpec = tween(durationMillis = 1050, easing = LinearEasing)
                    )
                }
            }
            return@LaunchedEffect
        }

        if (reducedMotion) {
            waveAmp.snapTo(0f)
            rippleProgress.snapTo(0f)
            morph.animateTo(if (isLoading) 1f else 0f, tween(150))
            return@LaunchedEffect
        }

        rippleProgress.snapTo(0f)

        if (isLoading) {
            coroutineScope {
                launch {
                    morph.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 360f)
                    )
                }
                launch {
                    rippleProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(140)
                    waveAmp.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(110)
                    while (isActive) {
                        wavePhase.snapTo(wavePhase.value % (2f * PI).toFloat())
                        wavePhase.animateTo(
                            targetValue = wavePhase.value + (2f * PI).toFloat(),
                            animationSpec = tween(durationMillis = 1050, easing = LinearEasing)
                        )
                    }
                }
            }
        } else {
            coroutineScope {
                launch {
                    waveAmp.animateTo(0f, tween(130, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(50)
                    morph.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 350f)
                    )
                }
                launch {
                    delay(90)
                    rippleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                }
            }
        }
    }

    AlertTactileContainer(
        onClick = onClick,
        enabled = enabled,
        contentDesc = contentDescription,
        touchSize = touchSize,
        reducedMotion = reducedMotion,
        modifier = modifier
    ) { pressScale ->
        val alphaFactor = if (enabled) 1f else palette.disabledAlpha

        Canvas(
            modifier = Modifier
                .size(touchSize)
                .graphicsLayer { clip = false }
        ) {
            val iconPx = iconSize.toPx()
            val t = morph.value
            val ct = clamp01(t)
            val amp = waveAmp.value
            val phase = wavePhase.value
            val color = palette.active.copy(alpha = alphaFactor)

            drawAlertPulseRing(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.56f,
                strokeWidth = 1.5.dp.toPx()
            )

            inViewport24Alert(iconPx) {
                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                }) {
                    val triDraw = clamp01(1f - ct * 1.15f)
                    if (triDraw > 0.01f) {
                        val triScale = lerpFloat(1f, 0.72f, ct)
                        val triTilt = lerpFloat(0f, -22f, ct)
                        withTransform({
                            scale(scaleX = triScale, scaleY = triScale, pivot = Offset(12f, 12.6f))
                            rotate(degrees = triTilt, pivot = Offset(12f, 12.6f))
                        }) {
                            val totalLen = triangleMeasure.length
                            if (triDraw >= 0.995f) {
                                drawPath(
                                    path = trianglePath,
                                    color = color,
                                    style = Stroke(
                                        width = MusicInteractionDefaults.StrokeWidth24,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            } else {
                                partialTrianglePath.reset()
                                triangleMeasure.getSegment(
                                    0f,
                                    totalLen * triDraw,
                                    partialTrianglePath,
                                    true
                                )
                                drawPath(
                                    path = partialTrianglePath,
                                    color = color.copy(alpha = color.alpha * triDraw),
                                    style = Stroke(
                                        width = MusicInteractionDefaults.StrokeWidth24,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }
                    }

                    val arcOffset = sin(ct * PI).toFloat() * 1.45f
                    val w0 = sin(phase) * 2.1f * amp * ct
                    val w1 = sin(phase - 0.85f) * 2.1f * amp * ct
                    val w2 = sin(phase - 1.70f) * 2.1f * amp * ct

                    val leftCenter = Offset(
                        x = lerpFloat(12.0f, 5.8f, t),
                        y = lerpFloat(9.4f, 12.0f, ct) - arcOffset + w0
                    )
                    val centerCenter = Offset(
                        x = 12.0f,
                        y = lerpFloat(16.0f, 12.0f, t) + w1
                    )
                    val rightCenter = Offset(
                        x = lerpFloat(12.0f, 18.2f, t),
                        y = lerpFloat(12.8f, 12.0f, ct) + arcOffset + w2
                    )

                    val stemAlpha = clamp01(1f - ct / 0.38f)
                    if (stemAlpha > 0.01f) {
                        drawLine(
                            color = color.copy(alpha = color.alpha * stemAlpha),
                            start = leftCenter,
                            end = rightCenter,
                            strokeWidth = MusicInteractionDefaults.StrokeWidth24,
                            cap = StrokeCap.Round
                        )
                    }

                    val baseSideR = lerpFloat(0.92f, 1.65f, ct)
                    val baseMidR = lerpFloat(1.12f, 1.65f, ct)

                    val breath0 = 1f + (-w0 / 2.1f) * 0.14f * amp * ct
                    val breath1 = 1f + (-w1 / 2.1f) * 0.14f * amp * ct
                    val breath2 = 1f + (-w2 / 2.1f) * 0.14f * amp * ct

                    val alpha0 = lerpFloat(1f, 0.84f - (w0 / 2.1f) * 0.16f, amp * ct) * alphaFactor
                    val alpha1 = lerpFloat(1f, 0.84f - (w1 / 2.1f) * 0.16f, amp * ct) * alphaFactor
                    val alpha2 = lerpFloat(1f, 0.84f - (w2 / 2.1f) * 0.16f, amp * ct) * alphaFactor

                    if (ct > 0.10f) {
                        drawCircle(
                            color = palette.active.copy(alpha = clamp01(alpha0)),
                            radius = (baseSideR * breath0).coerceAtLeast(0.5f),
                            center = leftCenter
                        )
                        drawCircle(
                            color = palette.active.copy(alpha = clamp01(alpha2)),
                            radius = (baseSideR * breath2).coerceAtLeast(0.5f),
                            center = rightCenter
                        )
                    }
                    drawCircle(
                        color = palette.active.copy(alpha = clamp01(alpha1)),
                        radius = (baseMidR * breath1).coerceAtLeast(0.5f),
                        center = centerCenter
                    )
                }
            }
        }
    }
}

/**
 * Matching rounded Refresh button that pairs with [AlertToLoadingStateIcon].
 */
@Composable
fun FluidRefreshButton(
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    enabled: Boolean = true,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "Refresh"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var localTrigger by remember { mutableIntStateOf(0) }

    val rotation = remember { Animatable(0f) }
    var targetAngle by remember { mutableFloatStateOf(0f) }
    val rippleProgress = remember { Animatable(0f) }

    val refreshArcPath = remember { buildRefreshArcPath() }
    val refreshHeadPath = remember { buildRefreshArrowHeadPath() }

    LaunchedEffect(isRefreshing, localTrigger, reducedMotion) {
        if (localTrigger == 0 && !isRefreshing) return@LaunchedEffect

        if (reducedMotion) {
            rotation.snapTo(0f)
            rippleProgress.snapTo(0f)
            return@LaunchedEffect
        }

        rippleProgress.snapTo(0f)
        launch {
            rippleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        }

        if (isRefreshing) {
            while (isActive) {
                val next = rotation.value + 360f
                rotation.animateTo(
                    targetValue = next,
                    animationSpec = tween(durationMillis = 720, easing = LinearEasing)
                )
            }
        } else {
            val currentMod = rotation.value % 360f
            targetAngle = rotation.value + (360f - currentMod)
            rotation.animateTo(
                targetValue = targetAngle,
                animationSpec = spring(dampingRatio = 0.64f, stiffness = 360f)
            )
            rotation.snapTo(0f)
        }
    }

    AlertTactileContainer(
        onClick = {
            localTrigger++
            onRefresh()
        },
        enabled = enabled && !isRefreshing,
        contentDesc = contentDescription,
        touchSize = touchSize,
        reducedMotion = reducedMotion,
        modifier = modifier
    ) { pressScale ->
        val alphaFactor = if (enabled) 1f else palette.disabledAlpha

        Canvas(
            modifier = Modifier
                .size(touchSize)
                .graphicsLayer { clip = false }
        ) {
            val iconPx = iconSize.toPx()
            val iconColor = palette.active.copy(alpha = alphaFactor)

            drawAlertPulseRing(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.50f,
                strokeWidth = 1.4.dp.toPx()
            )

            inViewport24Alert(iconPx) {
                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                    rotate(degrees = rotation.value, pivot = Offset(11.8f, 12.6f))
                }) {
                    drawPath(
                        path = refreshArcPath,
                        color = iconColor,
                        style = Stroke(
                            width = MusicInteractionDefaults.StrokeWidth24,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                    drawPath(
                        path = refreshHeadPath,
                        color = iconColor,
                        style = Stroke(
                            width = MusicInteractionDefaults.StrokeWidth24,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }
    }
}

private fun buildRoundedAlertTrianglePath(): Path = Path().apply {
    moveTo(13.16f, 6.10f)
    lineTo(19.04f, 16.70f)
    quadraticTo(20.20f, 18.80f, 17.80f, 18.80f)
    lineTo(6.20f, 18.80f)
    quadraticTo(3.80f, 18.80f, 4.96f, 16.70f)
    lineTo(10.84f, 6.10f)
    quadraticTo(12.00f, 4.00f, 13.16f, 6.10f)
    close()
}

private fun buildRefreshArcPath(): Path = Path().apply {
    moveTo(7.4f, 17.4f)
    cubicTo(4.8f, 15.1f, 4.4f, 10.9f, 6.6f, 8.0f)
    cubicTo(8.9f, 5.1f, 13.2f, 4.7f, 16.1f, 7.0f)
    cubicTo(17.1f, 7.8f, 17.8f, 8.8f, 18.2f, 10.0f)
}

private fun buildRefreshArrowHeadPath(): Path = Path().apply {
    moveTo(19.9f, 6.8f)
    lineTo(18.4f, 10.3f)
    lineTo(14.8f, 9.3f)
}
