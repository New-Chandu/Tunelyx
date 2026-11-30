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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun MorphPlayPauseButton(
    isPlaying: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = if (isPlaying) "Pause" else "Play"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var hasInitialized by remember { mutableStateOf(false) }

    val morph = remember { Animatable(if (isPlaying) 1f else 0f) }
    val tilt = remember { Animatable(0f) }
    val nudgeX = remember { Animatable(0f) }
    val rippleProgress = remember { Animatable(0f) }

    val leftShapePath = remember { Path() }
    val rightShapePath = remember { Path() }

    LaunchedEffect(isPlaying, reducedMotion) {
        if (!hasInitialized) {
            hasInitialized = true
            morph.snapTo(if (isPlaying) 1f else 0f)
            return@LaunchedEffect
        }

        if (reducedMotion) {
            tilt.snapTo(0f)
            nudgeX.snapTo(0f)
            rippleProgress.snapTo(0f)
            morph.animateTo(if (isPlaying) 1f else 0f, tween(110))
            return@LaunchedEffect
        }

        rippleProgress.snapTo(0f)
        coroutineScope {
            if (isPlaying) {
                launch {
                    morph.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f)
                    )
                }
                launch {
                    tilt.animateTo(-10f, tween(95, easing = FastOutSlowInEasing))
                    tilt.animateTo(0f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    nudgeX.animateTo(0f, MusicInteractionDefaults.settleSpring())
                }
            } else {
                launch {
                    morph.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f)
                    )
                }
                launch {
                    tilt.animateTo(8f, tween(95, easing = FastOutSlowInEasing))
                    tilt.animateTo(0f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    nudgeX.animateTo(1.5f, tween(110, easing = FastOutSlowInEasing))
                    nudgeX.animateTo(0f, MusicInteractionDefaults.snappySpring())
                }
            }
            launch {
                rippleProgress.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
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
            val iconColor = palette.active.copy(alpha = alphaFactor)

            drawCircularRipple(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.54f,
                strokeWidth = 1.5.dp.toPx()
            )

            val m = morph.value
            val clampedM = clamp01(m)

            inIconViewport(iconPx) {
                withTransform({
                    translate(left = nudgeX.value, top = 0f)
                    rotate(degrees = tilt.value, pivot = Offset(12f, 12f))
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                }) {
                    leftShapePath.reset()
                    leftShapePath.moveTo(lerpFloat(7.0f, 6.4f, m), lerpFloat(5.2f, 5.0f, clampedM))
                    leftShapePath.lineTo(lerpFloat(13.15f, 9.6f, m), lerpFloat(8.6f, 5.0f, clampedM))
                    leftShapePath.lineTo(lerpFloat(13.15f, 9.6f, m), lerpFloat(15.4f, 19.0f, clampedM))
                    leftShapePath.lineTo(lerpFloat(7.0f, 6.4f, m), lerpFloat(18.8f, 19.0f, clampedM))
                    leftShapePath.close()

                    rightShapePath.reset()
                    rightShapePath.moveTo(lerpFloat(12.85f, 14.4f, m), lerpFloat(8.6f, 5.0f, clampedM))
                    rightShapePath.lineTo(lerpFloat(19.0f, 17.6f, m), lerpFloat(11.9f, 5.0f, clampedM))
                    rightShapePath.lineTo(lerpFloat(19.0f, 17.6f, m), lerpFloat(12.1f, 19.0f, clampedM))
                    rightShapePath.lineTo(lerpFloat(12.85f, 14.4f, m), lerpFloat(15.4f, 19.0f, clampedM))
                    rightShapePath.close()

                    val roundJoinStroke = Stroke(
                        width = 1.65f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )

                    drawPath(path = leftShapePath, color = iconColor, style = Fill)
                    drawPath(path = leftShapePath, color = iconColor, style = roundJoinStroke)

                    drawPath(path = rightShapePath, color = iconColor, style = Fill)
                    drawPath(path = rightShapePath, color = iconColor, style = roundJoinStroke)
                }
            }
        }
    }
}

enum class LikePlayPauseMode {
    HEART,
    PLAY,
    PAUSE
}

@Composable
fun MorphLikePlayPauseButton(
    mode: LikePlayPauseMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLiked: Boolean = true,
    enabled: Boolean = true,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = when (mode) {
        LikePlayPauseMode.HEART -> if (isLiked) "Liked" else "Like"
        LikePlayPauseMode.PLAY -> "Play"
        LikePlayPauseMode.PAUSE -> "Pause"
    }
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)

    val heartLeftPts = remember { buildHeartLeftLoopPoints() }
    val heartRightPts = remember { buildHeartRightLoopPoints() }
    val playLeftPts = remember { buildPlayLeftLoopPoints() }
    val playRightPts = remember { buildPlayRightLoopPoints() }
    val pauseLeftPts = remember { buildPauseLeftLoopPoints() }
    val pauseRightPts = remember { buildPauseRightLoopPoints() }

    fun leftTargetFor(m: LikePlayPauseMode) = when (m) {
        LikePlayPauseMode.HEART -> heartLeftPts
        LikePlayPauseMode.PLAY -> playLeftPts
        LikePlayPauseMode.PAUSE -> pauseLeftPts
    }

    fun rightTargetFor(m: LikePlayPauseMode) = when (m) {
        LikePlayPauseMode.HEART -> heartRightPts
        LikePlayPauseMode.PLAY -> playRightPts
        LikePlayPauseMode.PAUSE -> pauseRightPts
    }

    fun targetFillFor(m: LikePlayPauseMode, liked: Boolean): Float =
        if (m == LikePlayPauseMode.HEART && !liked) 0f else 1f

    var hasInitialized by remember { mutableStateOf(false) }
    val fromLeft = remember { leftTargetFor(mode).copyOf() }
    val toLeft = remember { leftTargetFor(mode).copyOf() }
    val fromRight = remember { rightTargetFor(mode).copyOf() }
    val toRight = remember { rightTargetFor(mode).copyOf() }

    var fromFill by remember { mutableFloatStateOf(targetFillFor(mode, isLiked)) }
    var toFill by remember { mutableFloatStateOf(targetFillFor(mode, isLiked)) }
    var fromOutlineMix by remember { mutableFloatStateOf(if (mode == LikePlayPauseMode.HEART && !isLiked) 1f else 0f) }
    var toOutlineMix by remember { mutableFloatStateOf(fromOutlineMix) }

    val morphProgress = remember { Animatable(1f) }
    val popScale = remember { Animatable(1f) }
    val rippleProgress = remember { Animatable(0f) }

    val leftPath = remember { Path() }
    val rightPath = remember { Path() }
    val seamlessHeartPath = remember { buildSeamlessHeartPath() }

    LaunchedEffect(mode, isLiked, reducedMotion) {
        if (!hasInitialized) {
            hasInitialized = true
            leftTargetFor(mode).copyInto(fromLeft)
            leftTargetFor(mode).copyInto(toLeft)
            rightTargetFor(mode).copyInto(fromRight)
            rightTargetFor(mode).copyInto(toRight)
            val initFill = targetFillFor(mode, isLiked)
            fromFill = initFill
            toFill = initFill
            val initOut = if (mode == LikePlayPauseMode.HEART && !isLiked) 1f else 0f
            fromOutlineMix = initOut
            toOutlineMix = initOut
            morphProgress.snapTo(1f)
            return@LaunchedEffect
        }

        val currentT = morphProgress.value
        for (i in 0 until 24) {
            fromLeft[i] = lerpFloat(fromLeft[i], toLeft[i], currentT)
            fromRight[i] = lerpFloat(fromRight[i], toRight[i], currentT)
        }
        fromFill = lerpFloat(fromFill, toFill, clamp01(currentT))
        fromOutlineMix = lerpFloat(fromOutlineMix, toOutlineMix, clamp01(currentT))

        leftTargetFor(mode).copyInto(toLeft)
        rightTargetFor(mode).copyInto(toRight)
        toFill = targetFillFor(mode, isLiked)
        toOutlineMix = if (mode == LikePlayPauseMode.HEART && !isLiked) 1f else 0f

        morphProgress.snapTo(0f)

        if (reducedMotion) {
            popScale.snapTo(1f)
            rippleProgress.snapTo(0f)
            morphProgress.animateTo(1f, tween(130))
            return@LaunchedEffect
        }

        rippleProgress.snapTo(0f)
        coroutineScope {
            launch {
                morphProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.66f, stiffness = 430f)
                )
            }
            launch {
                popScale.animateTo(1.14f, tween(105, easing = FastOutSlowInEasing))
                popScale.animateTo(1f, MusicInteractionDefaults.snappySpring())
            }
            launch {
                rippleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            }
        }
    }

    TactileActionContainer(
        onClick = onClick,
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
            val t = morphProgress.value
            val ct = clamp01(t)

            drawCircularRipple(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.54f,
                strokeWidth = 1.5.dp.toPx(),
                alphaPeak = 0.38f
            )

            val fillAlpha = lerpFloat(fromFill, toFill, ct) * alphaFactor
            val outlineMix = lerpFloat(fromOutlineMix, toOutlineMix, ct)
            val tint = palette.active.copy(alpha = alphaFactor)

            inIconViewport(iconPx) {
                withTransform({
                    val totalScale = pressScale * popScale.value
                    scale(scaleX = totalScale, scaleY = totalScale, pivot = Offset(12f, 12f))
                }) {
                    writeInterpolatedCubicLoop(fromLeft, toLeft, t, leftPath)
                    writeInterpolatedCubicLoop(fromRight, toRight, t, rightPath)

                    if (fillAlpha > 0.01f) {
                        val roundStroke = Stroke(
                            width = 1.45f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                        val filledColor = tint.copy(alpha = fillAlpha)
                        drawPath(path = leftPath, color = filledColor, style = Fill)
                        drawPath(path = leftPath, color = filledColor, style = roundStroke)
                        drawPath(path = rightPath, color = filledColor, style = Fill)
                        drawPath(path = rightPath, color = filledColor, style = roundStroke)
                    }

                    if (outlineMix > 0.01f) {
                        drawPath(
                            path = seamlessHeartPath,
                            color = palette.inactive.copy(alpha = outlineMix * alphaFactor),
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
}

private fun buildSeamlessHeartPath(): Path = Path().apply {
    moveTo(12f, 20.0f)
    cubicTo(9.0f, 17.6f, 3.3f, 13.4f, 3.3f, 8.8f)
    cubicTo(3.3f, 5.6f, 5.7f, 3.7f, 8.3f, 3.7f)
    cubicTo(10.1f, 3.7f, 11.4f, 4.5f, 12.0f, 5.6f)
    cubicTo(12.6f, 4.5f, 13.9f, 3.7f, 15.7f, 3.7f)
    cubicTo(18.3f, 3.7f, 20.7f, 5.6f, 20.7f, 8.8f)
    cubicTo(20.7f, 13.4f, 15.0f, 17.6f, 12f, 20.0f)
    close()
}

private fun linearQuadLoop(
    ax0: Float, ay0: Float,
    ax1: Float, ay1: Float,
    ax2: Float, ay2: Float,
    ax3: Float, ay3: Float
): FloatArray = floatArrayOf(
    ax0, ay0, lerpFloat(ax0, ax1, 1f / 3f), lerpFloat(ay0, ay1, 1f / 3f), lerpFloat(ax0, ax1, 2f / 3f), lerpFloat(ay0, ay1, 2f / 3f),
    ax1, ay1, lerpFloat(ax1, ax2, 1f / 3f), lerpFloat(ay1, ay2, 1f / 3f), lerpFloat(ax1, ax2, 2f / 3f), lerpFloat(ay1, ay2, 2f / 3f),
    ax2, ay2, lerpFloat(ax2, ax3, 1f / 3f), lerpFloat(ay2, ay3, 1f / 3f), lerpFloat(ax2, ax3, 2f / 3f), lerpFloat(ay2, ay3, 2f / 3f),
    ax3, ay3, lerpFloat(ax3, ax0, 1f / 3f), lerpFloat(ay3, ay0, 1f / 3f), lerpFloat(ax3, ax0, 2f / 3f), lerpFloat(ay3, ay0, 2f / 3f)
)

private fun buildHeartLeftLoopPoints(): FloatArray = floatArrayOf(
    12.05f, 5.6f, 12.05f, 10.4f, 12.05f, 15.2f,
    12.05f, 20.0f, 9.0f, 17.6f, 3.3f, 13.4f,
    3.3f, 8.8f, 3.3f, 5.6f, 5.7f, 3.7f,
    8.3f, 3.7f, 10.1f, 3.7f, 11.4f, 4.5f
)

private fun buildHeartRightLoopPoints(): FloatArray = floatArrayOf(
    11.95f, 5.6f, 12.6f, 4.5f, 13.9f, 3.7f,
    15.7f, 3.7f, 18.3f, 3.7f, 20.7f, 5.6f,
    20.7f, 8.8f, 20.7f, 13.4f, 15.0f, 17.6f,
    11.95f, 20.0f, 11.95f, 15.2f, 11.95f, 10.4f
)

private fun buildPlayLeftLoopPoints(): FloatArray = linearQuadLoop(
    13.15f, 8.6f,
    13.15f, 15.4f,
    7.0f, 18.8f,
    7.0f, 5.2f
)

private fun buildPlayRightLoopPoints(): FloatArray = linearQuadLoop(
    12.85f, 8.6f,
    19.0f, 11.9f,
    19.0f, 12.1f,
    12.85f, 15.4f
)

private fun buildPauseLeftLoopPoints(): FloatArray = linearQuadLoop(
    9.6f, 5.0f,
    9.6f, 19.0f,
    6.4f, 19.0f,
    6.4f, 5.0f
)

private fun buildPauseRightLoopPoints(): FloatArray = linearQuadLoop(
    14.4f, 5.0f,
    17.6f, 5.0f,
    17.6f, 19.0f,
    14.4f, 19.0f
)

private fun writeInterpolatedCubicLoop(
    from: FloatArray,
    to: FloatArray,
    t: Float,
    outPath: Path
) {
    fun p(idx: Int): Float = lerpFloat(from[idx], to[idx], t)
    outPath.reset()
    outPath.moveTo(p(0), p(1))
    outPath.cubicTo(p(2), p(3), p(4), p(5), p(6), p(7))
    outPath.cubicTo(p(8), p(9), p(10), p(11), p(12), p(13))
    outPath.cubicTo(p(14), p(15), p(16), p(17), p(18), p(19))
    outPath.cubicTo(p(20), p(21), p(22), p(23), p(0), p(1))
    outPath.close()
}
