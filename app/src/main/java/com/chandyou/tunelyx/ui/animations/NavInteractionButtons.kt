package com.chandyou.tunelyx.ui.animations

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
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
import kotlin.math.sin

@Composable
fun DiscoverTabButton(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "Discover"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var hasInitialized by remember { mutableStateOf(false) }

    val frontShiftX = remember { Animatable(0f) }
    val frontTilt = remember { Animatable(0f) }
    val backFan = remember { Animatable(0f) }
    val fillProgress = remember { Animatable(if (selected) 1f else 0f) }
    val sparkProgress = remember { Animatable(0f) }
    val rippleProgress = remember { Animatable(0f) }

    val frontCardPath = remember { buildDiscoverFrontCardPath() }
    val backCardPath = remember { buildDiscoverBackCardPath() }

    LaunchedEffect(selected, reducedMotion) {
        if (!hasInitialized) {
            hasInitialized = true
            fillProgress.snapTo(if (selected) 1f else 0f)
            return@LaunchedEffect
        }

        if (reducedMotion) {
            frontShiftX.snapTo(0f)
            frontTilt.snapTo(0f)
            backFan.snapTo(0f)
            sparkProgress.snapTo(0f)
            rippleProgress.snapTo(0f)
            fillProgress.animateTo(if (selected) 1f else 0f, tween(120))
            return@LaunchedEffect
        }

        if (selected) {
            sparkProgress.snapTo(0f)
            rippleProgress.snapTo(0f)
            coroutineScope {
                launch {
                    frontShiftX.animateTo(-2.5f, tween(115, easing = FastOutSlowInEasing))
                    frontShiftX.animateTo(0f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    frontTilt.animateTo(-9.5f, tween(115, easing = FastOutSlowInEasing))
                    frontTilt.animateTo(0f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    backFan.animateTo(1f, tween(135, easing = FastOutSlowInEasing))
                    backFan.animateTo(0f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    delay(40)
                    fillProgress.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(175)
                    sparkProgress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(30)
                    rippleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                }
            }
        } else {
            sparkProgress.snapTo(0f)
            rippleProgress.snapTo(0f)
            coroutineScope {
                launch {
                    frontTilt.animateTo(3.5f, tween(80, easing = FastOutSlowInEasing))
                    frontTilt.animateTo(0f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    fillProgress.animateTo(0f, tween(170, easing = FastOutSlowInEasing))
                }
            }
        }
    }

    TactileActionContainer(
        onClick = onClick,
        enabled = enabled,
        selected = selected,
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
            val fill = fillProgress.value
            val tint = lerpColor(palette.inactive, palette.active, fill).copy(alpha = alphaFactor)

            drawCircularRipple(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.52f,
                strokeWidth = 1.4.dp.toPx()
            )

            inIconViewport(iconPx) {
                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                }) {
                    val fan = backFan.value
                    withTransform({
                        translate(left = fan * 1.9f, top = -fan * 0.8f)
                        rotate(degrees = 7.5f + fan * 6.5f, pivot = Offset(13.5f, 11.5f))
                    }) {
                        drawPath(
                            path = backCardPath,
                            color = tint.copy(alpha = tint.alpha * lerpFloat(0.62f, 0.85f, fill)),
                            style = Stroke(
                                width = MusicInteractionDefaults.StrokeWidth24 * 0.9f,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    withTransform({
                        translate(left = frontShiftX.value, top = 0f)
                        rotate(degrees = frontTilt.value, pivot = Offset(10f, 15f))
                    }) {
                        if (fill > 0.01f) {
                            drawPath(
                                path = frontCardPath,
                                color = palette.cutoutContrast.copy(alpha = clamp01(fill * 1.2f))
                            )
                            clipPath(frontCardPath) {
                                val topY = lerpFloat(21f, 5.5f, fill)
                                drawRect(
                                    color = palette.active.copy(alpha = alphaFactor),
                                    topLeft = Offset(3.5f, topY),
                                    size = Size(14f, 22f - topY)
                                )
                            }
                        }

                        drawPath(
                            path = frontCardPath,
                            color = tint,
                            style = Stroke(
                                width = MusicInteractionDefaults.StrokeWidth24,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )

                        val detailColor = lerpColor(
                            tint.copy(alpha = tint.alpha * 0.85f),
                            palette.cutoutContrast.copy(alpha = alphaFactor),
                            fill
                        )
                        drawCircle(
                            color = detailColor,
                            radius = 2.0f,
                            center = Offset(10.0f, 11.4f),
                            style = if (fill > 0.55f) Fill else Stroke(width = 1.45f)
                        )
                        drawLine(
                            color = detailColor,
                            start = Offset(7.5f, 16.0f),
                            end = Offset(12.5f, 16.0f),
                            strokeWidth = 1.55f,
                            cap = StrokeCap.Round
                        )
                    }

                    drawFourPointSpark(
                        progress = sparkProgress.value,
                        cx = 19.8f,
                        cy = 3.8f,
                        maxArm = 2.3f,
                        color = palette.sparkle,
                        alphaFactor = alphaFactor
                    )
                }
            }
        }
    }
}

@Composable
fun LibraryTabButton(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "Library"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var hasInitialized by remember { mutableStateOf(false) }

    val lift1 = remember { Animatable(0f) }
    val lift2 = remember { Animatable(0f) }
    val lift3 = remember { Animatable(0f) }
    val leanKick = remember { Animatable(0f) }
    val fillProgress = remember { Animatable(if (selected) 1f else 0f) }
    val rippleProgress = remember { Animatable(0f) }

    val spine1 = remember { buildLibrarySpinePath(left = 3.6f, top = 5.6f, right = 7.2f, bottom = 19.2f) }
    val spine2 = remember { buildLibrarySpinePath(left = 8.9f, top = 4.2f, right = 12.5f, bottom = 19.2f) }
    val spine3 = remember { buildLibrarySpinePath(left = 14.4f, top = 5.6f, right = 18.0f, bottom = 19.2f) }

    LaunchedEffect(selected, reducedMotion) {
        if (!hasInitialized) {
            hasInitialized = true
            fillProgress.snapTo(if (selected) 1f else 0f)
            return@LaunchedEffect
        }

        if (reducedMotion) {
            lift1.snapTo(0f); lift2.snapTo(0f); lift3.snapTo(0f)
            leanKick.snapTo(0f); rippleProgress.snapTo(0f)
            fillProgress.animateTo(if (selected) 1f else 0f, tween(120))
            return@LaunchedEffect
        }

        if (selected) {
            rippleProgress.snapTo(0f)
            coroutineScope {
                launch {
                    lift1.animateTo(-2.4f, tween(95, easing = FastOutSlowInEasing))
                    lift1.animateTo(0f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    delay(45)
                    lift2.animateTo(-2.8f, tween(95, easing = FastOutSlowInEasing))
                    lift2.animateTo(0f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    delay(90)
                    lift3.animateTo(-2.2f, tween(95, easing = FastOutSlowInEasing))
                    lift3.animateTo(0f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    delay(65)
                    leanKick.animateTo(-7.5f, tween(115, easing = FastOutSlowInEasing))
                    leanKick.animateTo(0f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    delay(35)
                    fillProgress.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(25)
                    rippleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                }
            }
        } else {
            rippleProgress.snapTo(0f)
            coroutineScope {
                launch {
                    lift2.animateTo(1.2f, tween(80, easing = FastOutSlowInEasing))
                    lift2.animateTo(0f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    fillProgress.animateTo(0f, tween(175, easing = FastOutSlowInEasing))
                }
            }
        }
    }

    TactileActionContainer(
        onClick = onClick,
        enabled = enabled,
        selected = selected,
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
            val fill = fillProgress.value
            val tint = lerpColor(palette.inactive, palette.active, fill).copy(alpha = alphaFactor)

            drawCircularRipple(
                progress = rippleProgress.value,
                color = palette.ripple.copy(alpha = alphaFactor),
                maxRadius = size.minDimension * 0.52f,
                strokeWidth = 1.4.dp.toPx()
            )

            inIconViewport(iconPx) {
                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                }) {
                    drawLibrarySpine(
                        path = spine1,
                        liftY = lift1.value,
                        capY = 8.4f,
                        leftX = 3.6f,
                        rightX = 7.2f,
                        fill = fill,
                        tint = tint,
                        activeColor = palette.active.copy(alpha = alphaFactor)
                    )
                    drawLibrarySpine(
                        path = spine2,
                        liftY = lift2.value,
                        capY = 7.2f,
                        leftX = 8.9f,
                        rightX = 12.5f,
                        fill = fill,
                        tint = tint,
                        activeColor = palette.active.copy(alpha = alphaFactor)
                    )
                    withTransform({
                        rotate(
                            degrees = -12f + leanKick.value,
                            pivot = Offset(14.6f, 19.0f)
                        )
                    }) {
                        drawLibrarySpine(
                            path = spine3,
                            liftY = lift3.value,
                            capY = 8.4f,
                            leftX = 14.4f,
                            rightX = 18.0f,
                            fill = fill,
                            tint = tint,
                            activeColor = palette.active.copy(alpha = alphaFactor)
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawLibrarySpine(
    path: Path,
    liftY: Float,
    capY: Float,
    leftX: Float,
    rightX: Float,
    fill: Float,
    tint: Color,
    activeColor: Color
) {
    withTransform({
        translate(left = 0f, top = liftY)
    }) {
        if (fill > 0.01f) {
            clipPath(path) {
                val fillTop = lerpFloat(20.5f, 3.5f, fill)
                drawRect(
                    color = activeColor,
                    topLeft = Offset(leftX - 1f, fillTop),
                    size = Size(rightX - leftX + 2f, 21f - fillTop)
                )
            }
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(
                width = MusicInteractionDefaults.StrokeWidth24 * 0.9f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
        if (fill < 0.85f) {
            drawLine(
                color = tint.copy(alpha = tint.alpha * (1f - fill)),
                start = Offset(leftX + 0.3f, capY),
                end = Offset(rightX - 0.3f, capY),
                strokeWidth = 1.35f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun YouTabButton(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    touchSize: Dp = MusicInteractionDefaults.TouchTargetSize,
    iconSize: Dp = MusicInteractionDefaults.IconSize,
    palette: MusicInteractionPalette = MusicInteractionPalette(),
    reducedMotionOverride: Boolean? = null,
    contentDescription: String = "You"
) {
    val reducedMotion = rememberReducedMotionEnabled(reducedMotionOverride)
    var hasInitialized by remember { mutableStateOf(false) }

    val headLift = remember { Animatable(0f) }
    val shoulderScaleX = remember { Animatable(1f) }
    val fillProgress = remember { Animatable(if (selected) 1f else 0f) }
    val orbitProgress = remember { Animatable(0f) }
    val sparkProgress = remember { Animatable(0f) }

    val shouldersPath = remember { buildYouShouldersPath() }
    val orbitArcPath = remember { buildYouOrbitArcPath() }
    val orbitMeasure = remember { PathMeasure().apply { setPath(orbitArcPath, false) } }
    val partialOrbitPath = remember { Path() }

    LaunchedEffect(selected, reducedMotion) {
        if (!hasInitialized) {
            hasInitialized = true
            fillProgress.snapTo(if (selected) 1f else 0f)
            return@LaunchedEffect
        }

        if (reducedMotion) {
            headLift.snapTo(0f)
            shoulderScaleX.snapTo(1f)
            orbitProgress.snapTo(0f)
            sparkProgress.snapTo(0f)
            fillProgress.animateTo(if (selected) 1f else 0f, tween(120))
            return@LaunchedEffect
        }

        if (selected) {
            orbitProgress.snapTo(0f)
            sparkProgress.snapTo(0f)
            coroutineScope {
                launch {
                    headLift.animateTo(-1.8f, tween(105, easing = FastOutSlowInEasing))
                    headLift.animateTo(0f, MusicInteractionDefaults.snappySpring())
                }
                launch {
                    shoulderScaleX.animateTo(1.10f, tween(115, easing = FastOutSlowInEasing))
                    shoulderScaleX.animateTo(1f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    fillProgress.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(40)
                    orbitProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(190)
                    sparkProgress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
                }
            }
        } else {
            orbitProgress.snapTo(0f)
            sparkProgress.snapTo(0f)
            coroutineScope {
                launch {
                    headLift.animateTo(1.0f, tween(80, easing = FastOutSlowInEasing))
                    headLift.animateTo(0f, MusicInteractionDefaults.settleSpring())
                }
                launch {
                    fillProgress.animateTo(0f, tween(175, easing = FastOutSlowInEasing))
                }
            }
        }
    }

    TactileActionContainer(
        onClick = onClick,
        enabled = enabled,
        selected = selected,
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
            val fill = fillProgress.value
            val tint = lerpColor(palette.inactive, palette.active, fill).copy(alpha = alphaFactor)

            inIconViewport(iconPx) {
                withTransform({
                    scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(12f, 12f))
                }) {
                    val orb = orbitProgress.value
                    if (orb > 0.01f && orb < 0.99f) {
                        val segStart = clamp01((orb - 0.45f) / 0.55f) * orbitMeasure.length
                        val segEnd = clamp01(orb / 0.72f) * orbitMeasure.length
                        if (segEnd > segStart) {
                            partialOrbitPath.reset()
                            orbitMeasure.getSegment(segStart, segEnd, partialOrbitPath, true)
                            val orbAlpha = sin(orb * PI).toFloat() * 0.7f * alphaFactor
                            drawPath(
                                path = partialOrbitPath,
                                color = palette.active.copy(alpha = orbAlpha),
                                style = Stroke(width = 1.4f, cap = StrokeCap.Round)
                            )
                        }
                    }

                    withTransform({
                        translate(left = 0f, top = headLift.value)
                    }) {
                        if (fill > 0.01f) {
                            drawCircle(
                                color = palette.active.copy(alpha = fill * alphaFactor),
                                radius = lerpFloat(0.6f, 3.35f, fill),
                                center = Offset(12f, 7.6f)
                            )
                        }
                        drawCircle(
                            color = tint,
                            radius = 3.35f,
                            center = Offset(12f, 7.6f),
                            style = Stroke(width = MusicInteractionDefaults.StrokeWidth24)
                        )
                    }

                    withTransform({
                        scale(
                            scaleX = shoulderScaleX.value,
                            scaleY = 1f,
                            pivot = Offset(12f, 17f)
                        )
                    }) {
                        if (fill > 0.01f) {
                            clipPath(shouldersPath) {
                                val topY = lerpFloat(21.0f, 12.6f, fill)
                                drawRect(
                                    color = palette.active.copy(alpha = alphaFactor),
                                    topLeft = Offset(4f, topY),
                                    size = Size(16f, 21.5f - topY)
                                )
                            }
                        }
                        drawPath(
                            path = shouldersPath,
                            color = tint,
                            style = Stroke(
                                width = MusicInteractionDefaults.StrokeWidth24,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    drawFourPointSpark(
                        progress = sparkProgress.value,
                        cx = 18.8f,
                        cy = 5.2f,
                        maxArm = 2.1f,
                        color = palette.sparkle,
                        alphaFactor = alphaFactor
                    )
                }
            }
        }
    }
}

private fun buildDiscoverFrontCardPath(): Path = Path().apply {
    addRoundRect(
        RoundRect(
            left = 4.6f,
            top = 6.4f,
            right = 15.6f,
            bottom = 19.8f,
            cornerRadius = CornerRadius(2.2f, 2.2f)
        )
    )
}

private fun buildDiscoverBackCardPath(): Path = Path().apply {
    addRoundRect(
        RoundRect(
            left = 8.4f,
            top = 4.2f,
            right = 18.8f,
            bottom = 17.0f,
            cornerRadius = CornerRadius(2.1f, 2.1f)
        )
    )
}

private fun buildLibrarySpinePath(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float
): Path = Path().apply {
    addRoundRect(
        RoundRect(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            cornerRadius = CornerRadius(1.35f, 1.35f)
        )
    )
}

private fun buildYouShouldersPath(): Path = Path().apply {
    moveTo(5.2f, 18.4f)
    cubicTo(5.2f, 14.9f, 8.1f, 13.2f, 12.0f, 13.2f)
    cubicTo(15.9f, 13.2f, 18.8f, 14.9f, 18.8f, 18.4f)
    cubicTo(18.8f, 19.55f, 17.95f, 20.2f, 16.8f, 20.2f)
    lineTo(7.2f, 20.2f)
    cubicTo(6.05f, 20.2f, 5.2f, 19.55f, 5.2f, 18.4f)
    close()
}

private fun buildYouOrbitArcPath(): Path = Path().apply {
    moveTo(4.0f, 14.0f)
    cubicTo(3.2f, 8.4f, 7.2f, 3.4f, 12.6f, 3.2f)
    cubicTo(16.2f, 3.1f, 19.4f, 5.2f, 20.6f, 8.8f)
}
