package com.chandyou.tunelyx.ui.animations

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AppearanceSettingsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalTrigger: Int = 0,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "Appearance settings"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var localTrigger by remember { mutableIntStateOf(0) }
    val combinedTrigger = localTrigger + externalTrigger

    val coreRotation = remember { Animatable(0f) }
    var targetCoreAngle by remember { mutableFloatStateOf(0f) }
    val rayExpansion = remember { Animatable(0f) }
    val raySpin = remember { Animatable(0f) }
    val rippleProgress = remember { Animatable(0f) }

    val innerOrbPath = remember {
        Path().apply { addOval(Rect(7.4f, 7.4f, 16.6f, 16.6f)) }
    }

    LaunchedEffect(combinedTrigger) {
        if (combinedTrigger == 0) return@LaunchedEffect
        targetCoreAngle += 180f
        if (reducedMotion) {
            coreRotation.snapTo(targetCoreAngle)
            rayExpansion.snapTo(0f)
            raySpin.snapTo(0f)
            rippleProgress.snapTo(0f)
            return@LaunchedEffect
        }

        rippleProgress.snapTo(0f)
        raySpin.snapTo(0f)
        coroutineScope {
            launch {
                coreRotation.animateTo(
                    targetValue = targetCoreAngle,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f)
                )
            }
            launch {
                rayExpansion.animateTo(1.7f, tween(120, easing = FastOutSlowInEasing))
                rayExpansion.animateTo(0f, MusicInteractionDefaults.snappySpring())
            }
            launch {
                raySpin.animateTo(90f, tween(340, easing = FastOutSlowInEasing))
            }
            launch {
                rippleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            }
        }
    }

    TactileActionContainer(
        onClick = {
            localTrigger++
            onClick()
        },
        enabled = enabled,
        selected = null,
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

            drawCircularRipple(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.52f,
                strokeWidth = 1.4.dp.toPx(),
                alphaPeak = 0.38f
            )

            inIconViewport(iconPx) {
                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                }) {
                    val rayOut = rayExpansion.value
                    withTransform({
                        rotate(degrees = raySpin.value, pivot = Offset(12f, 12f))
                    }) {
                        val rayStart = 7.4f + rayOut
                        val rayEnd = 9.0f + rayOut
                        for (i in 0 until 4) {
                            withTransform({
                                rotate(degrees = i * 90f, pivot = Offset(12f, 12f))
                            }) {
                                drawLine(
                                    color = iconColor,
                                    start = Offset(12f, 12f - rayStart),
                                    end = Offset(12f, 12f - rayEnd),
                                    strokeWidth = MusicInteractionDefaults.StrokeWidth24 * 0.9f,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }

                    withTransform({
                        rotate(degrees = coreRotation.value, pivot = Offset(12f, 12f))
                    }) {
                        clipPath(innerOrbPath) {
                            drawRect(
                                color = iconColor,
                                topLeft = Offset(12f, 7f),
                                size = Size(6f, 10f)
                            )
                        }
                        drawCircle(
                            color = iconColor,
                            radius = 4.6f,
                            center = Offset(12f, 12f),
                            style = Stroke(width = MusicInteractionDefaults.StrokeWidth24)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlaybackSettingsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalTrigger: Int = 0,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "Playback settings"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var localTrigger by remember { mutableIntStateOf(0) }
    val combinedTrigger = localTrigger + externalTrigger

    val speakerRecoilX = remember { Animatable(0f) }
    val wave1Pulse = remember { Animatable(0f) }
    val wave2Pulse = remember { Animatable(0f) }
    val speakerFillFlash = remember { Animatable(0f) }

    val speakerPath = remember { buildSpeakerPath() }
    val waveInnerPath = remember { buildWaveArcPath(radius = 3.4f) }
    val waveOuterPath = remember { buildWaveArcPath(radius = 6.2f) }

    LaunchedEffect(combinedTrigger) {
        if (combinedTrigger == 0) return@LaunchedEffect
        if (reducedMotion) {
            speakerRecoilX.snapTo(0f)
            wave1Pulse.snapTo(0f)
            wave2Pulse.snapTo(0f)
            speakerFillFlash.snapTo(0f)
            return@LaunchedEffect
        }

        coroutineScope {
            launch {
                speakerRecoilX.animateTo(-1.3f, tween(85, easing = FastOutSlowInEasing))
                speakerRecoilX.animateTo(0f, MusicInteractionDefaults.snappySpring())
            }
            launch {
                speakerFillFlash.animateTo(1f, tween(110, easing = FastOutSlowInEasing))
                speakerFillFlash.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
            }
            launch {
                wave1Pulse.animateTo(1f, tween(130, easing = FastOutSlowInEasing))
                wave1Pulse.animateTo(0f, MusicInteractionDefaults.settleSpring())
            }
            launch {
                delay(55)
                wave2Pulse.animateTo(1f, tween(145, easing = FastOutSlowInEasing))
                wave2Pulse.animateTo(0f, MusicInteractionDefaults.settleSpring())
            }
        }
    }

    TactileActionContainer(
        onClick = {
            localTrigger++
            onClick()
        },
        enabled = enabled,
        selected = null,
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

            inIconViewport(iconPx) {
                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                }) {
                    withTransform({
                        translate(left = speakerRecoilX.value, top = 0f)
                    }) {
                        val flash = speakerFillFlash.value
                        if (flash > 0.01f) {
                            drawPath(
                                path = speakerPath,
                                color = iconColor.copy(alpha = flash * 0.85f * alphaFactor)
                            )
                        }
                        drawPath(
                            path = speakerPath,
                            color = iconColor,
                            style = Stroke(
                                width = MusicInteractionDefaults.StrokeWidth24,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    val w1 = wave1Pulse.value
                    withTransform({
                        translate(left = w1 * 1.1f, top = 0f)
                        scale(scaleX = 1f + w1 * 0.12f, scaleY = 1f + w1 * 0.12f, pivot = Offset(13.5f, 12f))
                    }) {
                        drawPath(
                            path = waveInnerPath,
                            color = iconColor.copy(alpha = (0.88f + w1 * 0.12f) * alphaFactor),
                            style = Stroke(
                                width = MusicInteractionDefaults.StrokeWidth24,
                                cap = StrokeCap.Round
                            )
                        )
                    }

                    val w2 = wave2Pulse.value
                    withTransform({
                        translate(left = w2 * 1.6f, top = 0f)
                        scale(scaleX = 1f + w2 * 0.14f, scaleY = 1f + w2 * 0.14f, pivot = Offset(13.5f, 12f))
                    }) {
                        drawPath(
                            path = waveOuterPath,
                            color = iconColor.copy(alpha = (0.72f + w2 * 0.28f) * alphaFactor),
                            style = Stroke(
                                width = MusicInteractionDefaults.StrokeWidth24,
                                cap = StrokeCap.Round
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FilterListSettingsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalTrigger: Int = 0,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "Filter list"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var localTrigger by remember { mutableIntStateOf(0) }
    val combinedTrigger = localTrigger + externalTrigger

    val row1Shift = remember { Animatable(0f) }
    val row2Shift = remember { Animatable(0f) }
    val row3Shift = remember { Animatable(0f) }
    val nodePop = remember { Animatable(0f) }
    val rippleProgress = remember { Animatable(0f) }

    LaunchedEffect(combinedTrigger) {
        if (combinedTrigger == 0) return@LaunchedEffect
        if (reducedMotion) {
            row1Shift.snapTo(0f); row2Shift.snapTo(0f); row3Shift.snapTo(0f)
            nodePop.snapTo(0f); rippleProgress.snapTo(0f)
            return@LaunchedEffect
        }

        rippleProgress.snapTo(0f)
        coroutineScope {
            launch {
                row1Shift.animateTo(-2.6f, tween(95, easing = FastOutSlowInEasing))
                row1Shift.animateTo(0f, MusicInteractionDefaults.snappySpring())
            }
            launch {
                delay(40)
                row2Shift.animateTo(2.6f, tween(95, easing = FastOutSlowInEasing))
                row2Shift.animateTo(0f, MusicInteractionDefaults.snappySpring())
            }
            launch {
                delay(80)
                row3Shift.animateTo(-1.8f, tween(95, easing = FastOutSlowInEasing))
                row3Shift.animateTo(0f, MusicInteractionDefaults.snappySpring())
            }
            launch {
                nodePop.animateTo(1f, tween(130, easing = FastOutSlowInEasing))
                nodePop.animateTo(0f, MusicInteractionDefaults.settleSpring())
            }
            launch {
                rippleProgress.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
            }
        }
    }

    TactileActionContainer(
        onClick = {
            localTrigger++
            onClick()
        },
        enabled = enabled,
        selected = null,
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

            drawCircularRipple(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.50f,
                strokeWidth = 1.4.dp.toPx(),
                alphaPeak = 0.38f
            )

            inIconViewport(iconPx) {
                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                }) {
                    val pop = nodePop.value
                    withTransform({ translate(left = row1Shift.value, top = 0f) }) {
                        drawLine(
                            color = iconColor,
                            start = Offset(4.2f, 7.2f),
                            end = Offset(19.8f, 7.2f),
                            strokeWidth = MusicInteractionDefaults.StrokeWidth24,
                            cap = StrokeCap.Round
                        )
                        drawCircle(
                            color = palette.cutoutContrast.copy(alpha = alphaFactor),
                            radius = 0.7f * pop,
                            center = Offset(15.6f, 7.2f)
                        )
                    }
                    withTransform({ translate(left = row2Shift.value, top = 0f) }) {
                        drawLine(
                            color = iconColor,
                            start = Offset(6.8f, 12.0f),
                            end = Offset(17.2f, 12.0f),
                            strokeWidth = MusicInteractionDefaults.StrokeWidth24,
                            cap = StrokeCap.Round
                        )
                        drawCircle(
                            color = palette.cutoutContrast.copy(alpha = alphaFactor),
                            radius = 0.7f * pop,
                            center = Offset(9.2f, 12.0f)
                        )
                    }
                    withTransform({ translate(left = row3Shift.value, top = 0f) }) {
                        drawLine(
                            color = iconColor,
                            start = Offset(9.6f, 16.8f),
                            end = Offset(14.4f, 16.8f),
                            strokeWidth = MusicInteractionDefaults.StrokeWidth24,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AboutSettingsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalTrigger: Int = 0,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "About"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var localTrigger by remember { mutableIntStateOf(0) }
    val combinedTrigger = localTrigger + externalTrigger

    val dotHopY = remember { Animatable(0f) }
    val stemDraw = remember { Animatable(1f) }
    val ringScale = remember { Animatable(1f) }
    val rippleProgress = remember { Animatable(0f) }

    LaunchedEffect(combinedTrigger) {
        if (combinedTrigger == 0) return@LaunchedEffect
        if (reducedMotion) {
            dotHopY.snapTo(0f); stemDraw.snapTo(1f)
            ringScale.snapTo(1f); rippleProgress.snapTo(0f)
            return@LaunchedEffect
        }

        stemDraw.snapTo(0.15f)
        rippleProgress.snapTo(0f)
        coroutineScope {
            launch {
                stemDraw.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
            }
            launch {
                delay(45)
                dotHopY.animateTo(-2.1f, tween(110, easing = FastOutSlowInEasing))
                dotHopY.animateTo(0f, spring(dampingRatio = 0.48f, stiffness = 520f))
            }
            launch {
                ringScale.animateTo(1.09f, tween(110, easing = FastOutSlowInEasing))
                ringScale.animateTo(1f, MusicInteractionDefaults.settleSpring())
            }
            launch {
                rippleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            }
        }
    }

    TactileActionContainer(
        onClick = {
            localTrigger++
            onClick()
        },
        enabled = enabled,
        selected = null,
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

            drawCircularRipple(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.52f,
                strokeWidth = 1.4.dp.toPx(),
                alphaPeak = 0.38f
            )

            inIconViewport(iconPx) {
                val rScale = pressScale * ringScale.value
                withTransform({
                    scale(scaleX = rScale, scaleY = rScale, pivot = Offset(12f, 12f))
                }) {
                    drawCircle(
                        color = iconColor,
                        radius = 8.4f,
                        center = Offset(12f, 12f),
                        style = Stroke(width = MusicInteractionDefaults.StrokeWidth24)
                    )
                }

                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                }) {
                    val sFrac = clamp01(stemDraw.value)
                    drawLine(
                        color = iconColor,
                        start = Offset(12f, 16.0f),
                        end = Offset(12f, lerpFloat(15.6f, 11.4f, sFrac)),
                        strokeWidth = MusicInteractionDefaults.StrokeWidth24,
                        cap = StrokeCap.Round
                    )

                    drawCircle(
                        color = iconColor,
                        radius = 1.15f,
                        center = Offset(12f, 8.1f + dotHopY.value)
                    )
                }
            }
        }
    }
}

@Composable
fun GearSettingsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalTrigger: Int = 0,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "Settings"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var localTrigger by remember { mutableIntStateOf(0) }
    val combinedTrigger = localTrigger + externalTrigger

    val gearAngle = remember { Animatable(0f) }
    var targetAngle by remember { mutableFloatStateOf(0f) }
    val innerPulse = remember { Animatable(0f) }
    val rippleProgress = remember { Animatable(0f) }

    val gearPath = remember { buildRoundedGearPath() }

    LaunchedEffect(combinedTrigger) {
        if (combinedTrigger == 0) return@LaunchedEffect
        targetAngle += 60f
        if (reducedMotion) {
            gearAngle.snapTo(targetAngle)
            innerPulse.snapTo(0f)
            rippleProgress.snapTo(0f)
            return@LaunchedEffect
        }

        rippleProgress.snapTo(0f)
        coroutineScope {
            launch {
                gearAngle.animateTo(
                    targetValue = targetAngle,
                    animationSpec = spring(dampingRatio = 0.56f, stiffness = 420f)
                )
            }
            launch {
                innerPulse.animateTo(1f, tween(115, easing = FastOutSlowInEasing))
                innerPulse.animateTo(0f, MusicInteractionDefaults.settleSpring())
            }
            launch {
                rippleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            }
        }
    }

    TactileActionContainer(
        onClick = {
            localTrigger++
            onClick()
        },
        enabled = enabled,
        selected = null,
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

            drawCircularRipple(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.54f,
                strokeWidth = 1.4.dp.toPx(),
                alphaPeak = 0.38f
            )

            inIconViewport(iconPx) {
                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                    rotate(degrees = gearAngle.value, pivot = Offset(12f, 12f))
                }) {
                    drawPath(
                        path = gearPath,
                        color = iconColor,
                        style = Stroke(
                            width = MusicInteractionDefaults.StrokeWidth24,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    val pulse = innerPulse.value
                    if (pulse > 0.01f) {
                        drawCircle(
                            color = iconColor.copy(alpha = pulse * 0.85f * alphaFactor),
                            radius = lerpFloat(1.2f, 2.75f, pulse),
                            center = Offset(12f, 12f)
                        )
                    }
                    drawCircle(
                        color = iconColor,
                        radius = 2.75f * (1f + pulse * 0.14f),
                        center = Offset(12f, 12f),
                        style = Stroke(width = MusicInteractionDefaults.StrokeWidth24 * 0.92f)
                    )
                }
            }
        }
    }
}

private fun buildSpeakerPath(): Path = Path().apply {
    moveTo(4.6f, 10.2f)
    cubicTo(4.6f, 9.5f, 5.15f, 9.0f, 5.85f, 9.0f)
    lineTo(8.1f, 9.0f)
    lineTo(11.9f, 5.8f)
    cubicTo(12.65f, 5.2f, 13.6f, 5.7f, 13.6f, 6.65f)
    lineTo(13.6f, 17.35f)
    cubicTo(13.6f, 18.3f, 12.65f, 18.8f, 11.9f, 18.2f)
    lineTo(8.1f, 15.0f)
    lineTo(5.85f, 15.0f)
    cubicTo(5.15f, 15.0f, 4.6f, 14.5f, 4.6f, 13.8f)
    close()
}

private fun buildWaveArcPath(radius: Float): Path = Path().apply {
    val cx = 13.4f
    val cy = 12.0f
    addArc(
        oval = Rect(cx - radius, cy - radius, cx + radius, cy + radius),
        startAngleDegrees = -42f,
        sweepAngleDegrees = 84f
    )
}

private fun buildRoundedGearPath(): Path = Path().apply {
    val cx = 12f
    val cy = 12f
    val rValley = 6.25f
    val rShoulder = 8.65f
    val rCrest = 8.95f

    fun px(deg: Float, r: Float): Float = cx + cos(deg * PI / 180.0).toFloat() * r
    fun py(deg: Float, r: Float): Float = cy + sin(deg * PI / 180.0).toFloat() * r

    for (i in 0 until 6) {
        val c = i * 60f - 90f
        val vStart = c - 30f
        val rBase = c - 17f
        val lShoulder = c - 11f
        val crest = c
        val rShoulderDeg = c + 11f
        val fBase = c + 17f

        if (i == 0) {
            moveTo(px(vStart, rValley), py(vStart, rValley))
        } else {
            lineTo(px(vStart, rValley), py(vStart, rValley))
        }
        lineTo(px(rBase, rValley + 0.25f), py(rBase, rValley + 0.25f))
        quadraticTo(
            px(lShoulder, rShoulder), py(lShoulder, rShoulder),
            px(crest, rCrest), py(crest, rCrest)
        )
        quadraticTo(
            px(rShoulderDeg, rShoulder), py(rShoulderDeg, rShoulder),
            px(fBase, rValley + 0.25f), py(fBase, rValley + 0.25f)
        )
    }
    close()
}
