package com.chandyou.tunelyx.ui.animations

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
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
fun ElasticLikeButton(
    isLiked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = if (isLiked) "Unlike song" else "Like song"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var hasInitialized by remember { mutableStateOf(false) }

    val scale = remember { Animatable(1f) }
    val fillMorph = remember { Animatable(if (isLiked) 1f else 0f) }
    val rippleProgress = remember { Animatable(0f) }
    val particleProgress = remember { Animatable(0f) }

    val heartPath = remember { buildHeartPath() }
    val particleAngles = remember { floatArrayOf(-90f, -38f, 18f, 68f, 118f, 168f, 222f) }

    LaunchedEffect(isLiked, reducedMotion) {
        if (!hasInitialized) {
            hasInitialized = true
            fillMorph.snapTo(if (isLiked) 1f else 0f)
            scale.snapTo(1f)
            rippleProgress.snapTo(0f)
            particleProgress.snapTo(0f)
            return@LaunchedEffect
        }

        if (reducedMotion) {
            scale.snapTo(1f)
            rippleProgress.snapTo(0f)
            particleProgress.snapTo(0f)
            fillMorph.animateTo(if (isLiked) 1f else 0f, tween(120))
            return@LaunchedEffect
        }

        if (isLiked) {
            rippleProgress.snapTo(0f)
            particleProgress.snapTo(0f)

            coroutineScope {
                launch {
                    scale.animateTo(1.26f, spring(dampingRatio = 0.52f, stiffness = 620f))
                    scale.animateTo(0.96f, tween(85, easing = FastOutSlowInEasing))
                    scale.animateTo(1.09f, tween(95, easing = FastOutSlowInEasing))
                    scale.animateTo(1f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    fillMorph.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(25)
                    rippleProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(35)
                    particleProgress.animateTo(1f, tween(460, easing = FastOutSlowInEasing))
                }
            }
        } else {
            particleProgress.snapTo(0f)
            rippleProgress.snapTo(0f)
            coroutineScope {
                launch {
                    scale.animateTo(0.86f, tween(80, easing = FastOutSlowInEasing))
                    scale.animateTo(1f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    fillMorph.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                }
            }
        }
    }

    TactileActionContainer(
        onClick = onToggle,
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

            drawCircularRipple(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.56f,
                strokeWidth = 1.6.dp.toPx()
            )

            val p = particleProgress.value
            if (p > 0.001f && p < 0.999f) {
                val pEase = 1f - (1f - p) * (1f - p)
                val pAlpha = if (p < 0.3f) p / 0.3f else 1f - ((p - 0.3f) / 0.7f)
                val minR = iconPx * 0.42f
                val maxR = iconPx * 0.96f
                particleAngles.forEachIndexed { idx, deg ->
                    val rad = (deg * PI / 180.0).toFloat()
                    val distJitter = if (idx % 2 == 0) 1f else 0.84f
                    val dist = lerpFloat(minR, maxR * distJitter, pEase)
                    val dotRadius = (if (idx % 2 == 0) 2.2.dp.toPx() else 1.6.dp.toPx()) *
                        (1f - p * 0.75f)
                    drawCircle(
                        color = palette.active.copy(alpha = pAlpha * 0.9f * alphaFactor),
                        radius = dotRadius.coerceAtLeast(0.4f),
                        center = Offset(
                            x = center.x + cos(rad) * dist,
                            y = center.y + sin(rad) * dist
                        )
                    )
                }
            }

            val totalScale = pressScale * scale.value
            val morph = fillMorph.value
            val tint = lerpColor(palette.inactive, palette.active, morph)
                .copy(alpha = alphaFactor)

            inIconViewport(iconPx) {
                withTransform({
                    scale(scaleX = totalScale, scaleY = totalScale, pivot = Offset(12f, 12f))
                }) {
                    if (morph > 0.01f) {
                        clipPath(heartPath) {
                            drawCircle(
                                color = tint.copy(alpha = tint.alpha * clamp01(morph * 1.15f)),
                                radius = lerpFloat(1.5f, 13.5f, morph),
                                center = Offset(12f, 11.8f)
                            )
                        }
                    }
                    drawPath(
                        path = heartPath,
                        color = tint,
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

@Composable
fun FluidDislikeButton(
    isDisliked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = if (isDisliked) "Remove dislike" else "Dislike song"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var hasInitialized by remember { mutableStateOf(false) }

    val scaleXAnim = remember { Animatable(1f) }
    val scaleYAnim = remember { Animatable(1f) }
    val translateY = remember { Animatable(0f) }
    val rotation = remember { Animatable(0f) }
    val fillProgress = remember { Animatable(if (isDisliked) 1f else 0f) }
    val rippleProgress = remember { Animatable(0f) }

    val cuffPath = remember { buildThumbCuffPath(isDown = true) }
    val handPath = remember { buildThumbHandPath(isDown = true) }

    LaunchedEffect(isDisliked, reducedMotion) {
        if (!hasInitialized) {
            hasInitialized = true
            fillProgress.snapTo(if (isDisliked) 1f else 0f)
            return@LaunchedEffect
        }

        if (reducedMotion) {
            scaleXAnim.snapTo(1f)
            scaleYAnim.snapTo(1f)
            translateY.snapTo(0f)
            rotation.snapTo(0f)
            rippleProgress.snapTo(0f)
            fillProgress.animateTo(if (isDisliked) 1f else 0f, tween(120))
            return@LaunchedEffect
        }

        if (isDisliked) {
            rippleProgress.snapTo(0f)
            coroutineScope {
                launch {
                    scaleXAnim.animateTo(0.80f, tween(85, easing = FastOutSlowInEasing))
                    scaleXAnim.animateTo(1f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    scaleYAnim.animateTo(1.09f, tween(85, easing = FastOutSlowInEasing))
                    scaleYAnim.animateTo(1f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    translateY.animateTo(3.4f, tween(135, easing = FastOutSlowInEasing))
                    translateY.animateTo(0f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    rotation.animateTo(-11f, tween(135, easing = FastOutSlowInEasing))
                    rotation.animateTo(0f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    delay(45)
                    fillProgress.animateTo(1f, tween(190, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(35)
                    rippleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                }
            }
        } else {
            rippleProgress.snapTo(0f)
            coroutineScope {
                launch {
                    translateY.animateTo(-1.8f, tween(85, easing = FastOutSlowInEasing))
                    translateY.animateTo(0f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    rotation.animateTo(5f, tween(85, easing = FastOutSlowInEasing))
                    rotation.animateTo(0f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    scaleXAnim.animateTo(1f, MusicInteractionDefaults.settleSpring())
                    scaleYAnim.animateTo(1f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    fillProgress.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
                }
            }
        }
    }

    TactileActionContainer(
        onClick = onToggle,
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

            drawCircularRipple(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = 0.72f * alphaFactor),
                maxRadius = size.minDimension * 0.50f,
                strokeWidth = 1.4.dp.toPx()
            )

            val fill = fillProgress.value
            val strokeColor = lerpColor(palette.inactive, palette.active, fill)
                .copy(alpha = alphaFactor)

            inIconViewport(iconPx) {
                withTransform({
                    translate(left = 0f, top = translateY.value)
                    rotate(degrees = rotation.value, pivot = Offset(12f, 12f))
                    scale(
                        scaleX = pressScale * scaleXAnim.value,
                        scaleY = pressScale * scaleYAnim.value,
                        pivot = Offset(12f, 12f)
                    )
                }) {
                    if (fill > 0.01f) {
                        drawPath(
                            path = cuffPath,
                            color = palette.active.copy(alpha = clamp01(fill * 0.9f) * alphaFactor)
                        )
                    }
                    drawPath(
                        path = cuffPath,
                        color = strokeColor,
                        style = Stroke(
                            width = MusicInteractionDefaults.StrokeWidth24,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    if (fill > 0.01f) {
                        clipPath(handPath) {
                            val fillBottom = lerpFloat(3f, 22f, fill)
                            drawRect(
                                color = palette.active.copy(alpha = alphaFactor),
                                topLeft = Offset(0f, 0f),
                                size = Size(24f, fillBottom)
                            )
                        }
                    }
                    drawPath(
                        path = handPath,
                        color = strokeColor,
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

@Composable
fun ConstructBookmarkButton(
    isSaved: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = if (isSaved) "Remove from saved" else "Save song"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var hasInitialized by remember { mutableStateOf(false) }

    val outlineDraw = remember { Animatable(1f) }
    val liquidLevel = remember { Animatable(if (isSaved) 1f else 0f) }
    val wavePhase = remember { Animatable(0f) }
    val scaleXAnim = remember { Animatable(1f) }
    val scaleYAnim = remember { Animatable(1f) }
    val sparkleProgress = remember { Animatable(0f) }

    val bookmarkBody = remember { buildBookmarkBodyPath() }
    val bodyMeasure = remember { PathMeasure().apply { setPath(bookmarkBody, false) } }
    val partialBodyPath = remember { Path() }
    val liquidWavePath = remember { Path() }

    LaunchedEffect(isSaved, reducedMotion) {
        if (!hasInitialized) {
            hasInitialized = true
            outlineDraw.snapTo(1f)
            liquidLevel.snapTo(if (isSaved) 1f else 0f)
            sparkleProgress.snapTo(0f)
            return@LaunchedEffect
        }

        if (reducedMotion) {
            outlineDraw.snapTo(1f)
            scaleXAnim.snapTo(1f)
            scaleYAnim.snapTo(1f)
            sparkleProgress.snapTo(0f)
            liquidLevel.animateTo(if (isSaved) 1f else 0f, tween(120))
            return@LaunchedEffect
        }

        if (isSaved) {
            outlineDraw.snapTo(0.18f)
            sparkleProgress.snapTo(0f)
            wavePhase.snapTo(0f)

            coroutineScope {
                launch {
                    outlineDraw.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(85)
                    liquidLevel.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(85)
                    wavePhase.animateTo(PI.toFloat() * 2.5f, tween(340, easing = LinearEasing))
                }
                launch {
                    delay(75)
                    scaleYAnim.animateTo(1.13f, tween(150, easing = FastOutSlowInEasing))
                    scaleYAnim.animateTo(1f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    delay(75)
                    scaleXAnim.animateTo(0.93f, tween(150, easing = FastOutSlowInEasing))
                    scaleXAnim.animateTo(1f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    delay(355)
                    sparkleProgress.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
                }
            }
        } else {
            outlineDraw.snapTo(1f)
            sparkleProgress.snapTo(0f)
            wavePhase.snapTo(0f)

            coroutineScope {
                launch {
                    liquidLevel.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
                }
                launch {
                    wavePhase.animateTo(-PI.toFloat() * 1.8f, tween(260, easing = LinearEasing))
                }
                launch {
                    scaleYAnim.animateTo(0.92f, tween(110, easing = FastOutSlowInEasing))
                    scaleYAnim.animateTo(1f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    scaleXAnim.animateTo(1.05f, tween(110, easing = FastOutSlowInEasing))
                    scaleXAnim.animateTo(1f, MusicInteractionDefaults.settleSpring())
                }
            }
        }
    }

    TactileActionContainer(
        onClick = onToggle,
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
            val fill = liquidLevel.value
            val strokeColor = lerpColor(palette.inactive, palette.active, fill)
                .copy(alpha = alphaFactor)

            inIconViewport(iconPx) {
                withTransform({
                    scale(
                        scaleX = pressScale * scaleXAnim.value,
                        scaleY = pressScale * scaleYAnim.value,
                        pivot = Offset(12f, 13f)
                    )
                }) {
                    if (fill > 0.01f) {
                        val surfaceY = lerpFloat(21.2f, 2.8f, fill)
                        val waveAmp = sin(fill * PI).toFloat() * 1.35f
                        val phase = wavePhase.value

                        liquidWavePath.reset()
                        liquidWavePath.moveTo(4f, 22f)
                        liquidWavePath.lineTo(4f, surfaceY)
                        val steps = 8
                        for (i in 0..steps) {
                            val x = lerpFloat(4f, 20f, i / steps.toFloat())
                            val y = surfaceY + sin((x * 0.65f) + phase) * waveAmp
                            liquidWavePath.lineTo(x, y)
                        }
                        liquidWavePath.lineTo(20f, 22f)
                        liquidWavePath.close()

                        clipPath(bookmarkBody) {
                            drawPath(
                                path = liquidWavePath,
                                color = palette.active.copy(alpha = alphaFactor)
                            )
                            if (fill > 0.72f) {
                                val capAlpha = ((fill - 0.72f) / 0.28f) * 0.22f * alphaFactor
                                drawRect(
                                    color = Color.Black.copy(alpha = capAlpha),
                                    topLeft = Offset(5f, 7.6f),
                                    size = Size(14f, 13.5f)
                                )
                            }
                        }
                    }

                    val drawFraction = clamp01(outlineDraw.value)
                    if (drawFraction >= 0.995f) {
                        drawPath(
                            path = bookmarkBody,
                            color = strokeColor,
                            style = Stroke(
                                width = MusicInteractionDefaults.StrokeWidth24,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    } else {
                        partialBodyPath.reset()
                        bodyMeasure.getSegment(
                            0f,
                            bodyMeasure.length * drawFraction,
                            partialBodyPath,
                            true
                        )
                        drawPath(
                            path = partialBodyPath,
                            color = strokeColor,
                            style = Stroke(
                                width = MusicInteractionDefaults.StrokeWidth24,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    val capProgress = clamp01((drawFraction - 0.35f) / 0.65f)
                    if (capProgress > 0.01f && fill < 0.95f) {
                        val halfSpan = 6.6f * capProgress
                        drawLine(
                            color = strokeColor.copy(alpha = strokeColor.alpha * (1f - fill * 0.7f)),
                            start = Offset(12f - halfSpan, 7.6f),
                            end = Offset(12f + halfSpan, 7.6f),
                            strokeWidth = MusicInteractionDefaults.StrokeWidth24 * 0.85f,
                            cap = StrokeCap.Round
                        )
                    }

                    drawFourPointSpark(
                        progress = sparkleProgress.value,
                        cx = 19.6f,
                        cy = 3.6f,
                        maxArm = 2.6f,
                        color = palette.sparkle,
                        alphaFactor = alphaFactor
                    )
                }
            }
        }
    }
}

@Composable
fun CinematicSkipButton(
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalTrigger: Int = 0,
    enableClickable: Boolean = true,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "Skip song"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var localTrigger by remember { mutableIntStateOf(0) }
    val combinedTrigger = localTrigger + externalTrigger

    val triangleShift = remember { Animatable(0f) }
    val barShift = remember { Animatable(0f) }
    val echoProgress = remember { Animatable(0f) }

    val trianglePath = remember { buildSkipTrianglePath() }
    val barPath = remember { buildSkipBarPath() }

    LaunchedEffect(combinedTrigger) {
        if (combinedTrigger == 0) return@LaunchedEffect
        if (reducedMotion) {
            triangleShift.snapTo(0f)
            barShift.snapTo(0f)
            echoProgress.snapTo(0f)
            return@LaunchedEffect
        }

        echoProgress.snapTo(0f)
        coroutineScope {
            launch {
                triangleShift.animateTo(3.1f, tween(110, easing = FastOutSlowInEasing))
                triangleShift.animateTo(0f, MusicInteractionDefaults.snappySpring())
            }
            launch {
                delay(35)
                barShift.animateTo(1.7f, tween(105, easing = FastOutSlowInEasing))
                barShift.animateTo(0f, MusicInteractionDefaults.settleSpring())
            }
            launch {
                echoProgress.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
            }
        }
    }

    TactileActionContainer(
        onClick = {
            localTrigger++
            onSkip()
        },
        enabled = enabled,
        selected = null,
        contentDesc = contentDescription,
        touchSize = touchSize,
        reducedMotion = reducedMotion,
        enableClickable = enableClickable,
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
                    val echo = echoProgress.value
                    if (echo > 0.01f && echo < 0.99f) {
                        withTransform({
                            translate(left = lerpFloat(-2.2f, 2.2f, echo), top = 0f)
                        }) {
                            drawPath(
                                path = trianglePath,
                                color = iconColor.copy(alpha = (1f - echo) * 0.35f * alphaFactor),
                                style = Stroke(
                                    width = MusicInteractionDefaults.StrokeWidth24 * 0.85f,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }

                    withTransform({
                        translate(left = triangleShift.value, top = 0f)
                    }) {
                        drawPath(path = trianglePath, color = iconColor)
                        drawPath(
                            path = trianglePath,
                            color = iconColor,
                            style = Stroke(
                                width = 0.8f,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    withTransform({
                        translate(left = barShift.value, top = 0f)
                    }) {
                        drawPath(path = barPath, color = iconColor)
                    }
                }
            }
        }
    }
}

@Composable
fun RewindUndoButton(
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    externalTrigger: Int = 0,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "Undo last action"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var localTrigger by remember { mutableIntStateOf(0) }
    val combinedTrigger = localTrigger + externalTrigger

    val rotation = remember { Animatable(0f) }
    val arcReveal = remember { Animatable(1f) }
    val rippleProgress = remember { Animatable(0f) }

    val undoArcPath = remember { buildUndoArcPath() }
    val undoHeadPath = remember { buildUndoArrowHeadPath() }
    val arcMeasure = remember { PathMeasure().apply { setPath(undoArcPath, false) } }
    val partialArcPath = remember { Path() }

    LaunchedEffect(combinedTrigger) {
        if (combinedTrigger == 0) return@LaunchedEffect
        if (reducedMotion) {
            rotation.snapTo(0f)
            arcReveal.snapTo(1f)
            rippleProgress.snapTo(0f)
            return@LaunchedEffect
        }

        rippleProgress.snapTo(0f)
        arcReveal.snapTo(0.25f)

        coroutineScope {
            launch {
                rotation.animateTo(-42f, tween(135, easing = FastOutSlowInEasing))
                rotation.animateTo(0f, spring(dampingRatio = 0.54f, stiffness = 420f))
            }
            launch {
                arcReveal.animateTo(1f, tween(270, easing = FastOutSlowInEasing))
            }
            launch {
                rippleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            }
        }
    }

    TactileActionContainer(
        onClick = {
            localTrigger++
            onUndo()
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
                color = palette.ripple.copy(alpha = 0.72f * alphaFactor),
                maxRadius = size.minDimension * 0.48f,
                strokeWidth = 1.4.dp.toPx()
            )

            inIconViewport(iconPx) {
                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12.2f))
                    rotate(degrees = rotation.value, pivot = Offset(12.2f, 12.6f))
                }) {
                    val reveal = clamp01(arcReveal.value)
                    if (reveal >= 0.995f) {
                        drawPath(
                            path = undoArcPath,
                            color = iconColor,
                            style = Stroke(
                                width = MusicInteractionDefaults.StrokeWidth24,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    } else {
                        partialArcPath.reset()
                        val totalLen = arcMeasure.length
                        arcMeasure.getSegment(
                            totalLen * (1f - reveal),
                            totalLen,
                            partialArcPath,
                            true
                        )
                        drawPath(
                            path = partialArcPath,
                            color = iconColor,
                            style = Stroke(
                                width = MusicInteractionDefaults.StrokeWidth24,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    drawPath(
                        path = undoHeadPath,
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

private fun buildHeartPath(): Path = Path().apply {
    moveTo(12f, 20.1f)
    cubicTo(11.6f, 19.75f, 3.2f, 13.8f, 3.2f, 8.6f)
    cubicTo(3.2f, 5.45f, 5.65f, 3.6f, 8.3f, 3.6f)
    cubicTo(10.0f, 3.6f, 11.35f, 4.45f, 12.0f, 5.55f)
    cubicTo(12.65f, 4.45f, 14.0f, 3.6f, 15.7f, 3.6f)
    cubicTo(18.35f, 3.6f, 20.8f, 5.45f, 20.8f, 8.6f)
    cubicTo(20.8f, 13.8f, 12.4f, 19.75f, 12f, 20.1f)
    close()
}

private fun buildThumbCuffPath(isDown: Boolean): Path = Path().apply {
    val top = if (isDown) 4.2f else 10.6f
    val bottom = if (isDown) 13.4f else 19.8f
    addRoundRect(
        RoundRect(
            left = 3.2f,
            top = top,
            right = 6.4f,
            bottom = bottom,
            cornerRadius = CornerRadius(1.6f, 1.6f)
        )
    )
}

private fun buildThumbHandPath(isDown: Boolean): Path = Path().apply {
    fun y(upY: Float): Float = if (isDown) 24f - upY else upY

    moveTo(8.6f, y(10.6f))
    lineTo(11.7f, y(4.7f))
    cubicTo(12.2f, y(3.75f), 13.5f, y(3.6f), 14.2f, y(4.3f))
    cubicTo(14.7f, y(4.8f), 14.7f, y(5.6f), 14.4f, y(6.5f))
    lineTo(13.5f, y(9.4f))
    lineTo(18.0f, y(9.4f))
    cubicTo(19.6f, y(9.4f), 20.7f, y(10.8f), 20.3f, y(12.4f))
    lineTo(19.0f, y(17.6f))
    cubicTo(18.65f, y(18.95f), 17.45f, y(19.8f), 16.05f, y(19.8f))
    lineTo(10.2f, y(19.8f))
    cubicTo(9.2f, y(19.8f), 8.6f, y(19.1f), 8.6f, y(18.1f))
    close()
}

private fun buildBookmarkBodyPath(): Path = Path().apply {
    moveTo(5.4f, 6.2f)
    cubicTo(5.4f, 4.65f, 6.65f, 3.6f, 8.2f, 3.6f)
    lineTo(15.8f, 3.6f)
    cubicTo(17.35f, 3.6f, 18.6f, 4.65f, 18.6f, 6.2f)
    lineTo(18.6f, 19.1f)
    cubicTo(18.6f, 20.15f, 17.45f, 20.75f, 16.6f, 20.15f)
    lineTo(12.8f, 17.45f)
    cubicTo(12.32f, 17.1f, 11.68f, 17.1f, 11.2f, 17.45f)
    lineTo(7.4f, 20.15f)
    cubicTo(6.55f, 20.75f, 5.4f, 20.15f, 5.4f, 19.1f)
    close()
}

private fun buildSkipTrianglePath(): Path = Path().apply {
    moveTo(5.6f, 6.6f)
    cubicTo(5.6f, 5.55f, 6.75f, 4.9f, 7.65f, 5.45f)
    lineTo(14.55f, 10.85f)
    cubicTo(15.35f, 11.4f, 15.35f, 12.6f, 14.55f, 13.15f)
    lineTo(7.65f, 18.55f)
    cubicTo(6.75f, 19.1f, 5.6f, 18.45f, 5.6f, 17.4f)
    close()
}

private fun buildSkipBarPath(): Path = Path().apply {
    addRoundRect(
        RoundRect(
            left = 16.6f,
            top = 5.5f,
            right = 18.8f,
            bottom = 18.5f,
            cornerRadius = CornerRadius(1.1f, 1.1f)
        )
    )
}

private fun buildUndoArcPath(): Path = Path().apply {
    moveTo(16.6f, 17.4f)
    cubicTo(19.2f, 15.1f, 19.6f, 10.9f, 17.4f, 8.0f)
    cubicTo(15.1f, 5.1f, 10.8f, 4.7f, 7.9f, 7.0f)
    cubicTo(6.9f, 7.8f, 6.2f, 8.8f, 5.8f, 10.0f)
}

private fun buildUndoArrowHeadPath(): Path = Path().apply {
    moveTo(4.1f, 6.8f)
    lineTo(5.6f, 10.3f)
    lineTo(9.2f, 9.3f)
}
