package com.chandyou.tunelyx.ui.screens.discover

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SwipeableFrontCard(
    track: Track,
    isImmersive: Boolean,
    viewModel: DiscoverViewModel,
    animateOnAppear: Boolean = false,
    deckGeneration: Long = 0L,
    programmaticSwipe: SwipeDirection? = null,
    onProgrammaticSwipeHandled: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onDragUpdate: (SwipeDirection?, Float) -> Unit,
    onSwipeComplete: (SwipeDirection, Boolean) -> Unit,
    onOpenTrackDetails: () -> Unit,
    onShareTrack: () -> Unit
) {
    val offsetX = remember(track.id) { Animatable(0f) }
    val offsetY = remember(track.id) { Animatable(0f) }
    val rotation = remember(track.id) { Animatable(0f) }
    val cardScale = remember(track.id) { Animatable(1f) }
    val flashAlpha = remember(track.id) { Animatable(0f) }
    var flashColor by remember(track.id) { mutableStateOf<Color?>(null) }
    var showSongInfo by remember(track.id) { mutableStateOf(false) }
    var isSwipingOut by remember(track.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val swipeThresholdPx = with(density) { 115.dp.toPx() }
    val flingVelocityThresholdPx = with(density) { 650.dp.toPx() }
    val horizontalExitPx = with(density) { (configuration.screenWidthDp.dp + 220.dp).toPx() }
    val verticalExitPx = with(density) { (configuration.screenHeightDp.dp + 260.dp).toPx() }
    val exitTween = remember {
        tween<Float>(
            durationMillis = 230,
            easing = CubicBezierEasing(0.32f, 0f, 0.85f, 0.55f)
        )
    }

    LaunchedEffect(track.id, deckGeneration, animateOnAppear) {
        if (animateOnAppear) {
            cardScale.snapTo(0.96f)
            cardScale.animateTo(1f, tween(160, easing = FastOutSlowInEasing))
            viewModel.consumeDeckEntranceAnimation()
        } else {
            cardScale.snapTo(1f)
        }
    }

    LaunchedEffect(programmaticSwipe) {
        val dir = programmaticSwipe ?: return@LaunchedEffect
        if (isSwipingOut) return@LaunchedEffect
        isSwipingOut = true
        flashColor = flashColorForDirection(dir)
        scope.launch { flashAlpha.animateTo(1f, tween(100)) }

        val progressJob = scope.launch {
            val steps = 10
            for (i in 1..steps) {
                delay(16)
                onDragUpdate(dir, i.toFloat() / steps)
            }
        }

        coroutineScope {
            when (dir) {
                SwipeDirection.LIKE -> {
                    launch { rotation.animateTo(14f, exitTween) }
                    launch { offsetX.animateTo(horizontalExitPx, exitTween) }
                }
                SwipeDirection.DISLIKE -> {
                    launch { rotation.animateTo(-14f, exitTween) }
                    launch { offsetX.animateTo(-horizontalExitPx, exitTween) }
                }
                SwipeDirection.BOOKMARK_INAPP -> {
                    launch { offsetY.animateTo(verticalExitPx, exitTween) }
                }
                SwipeDirection.SKIP_NEUTRAL -> {
                    launch { offsetY.animateTo(-verticalExitPx, exitTween) }
                }
            }
        }
        progressJob.cancel()
        onProgrammaticSwipeHandled()
        onSwipeComplete(dir, true)
    }

    // Properly prefixed ARGB colors so drag edge washes render crisply
    val dragTint = when {
        offsetX.value > 60f -> Color(0xFF1DB954).copy(alpha = ((offsetX.value - 60f) / 300f).coerceIn(0f, 0.35f))
        offsetX.value < -60f -> Color(0xFFE53935).copy(alpha = ((-offsetX.value - 60f) / 300f).coerceIn(0f, 0.35f))
        offsetY.value > 60f -> Color(0xFF8A2BE2).copy(alpha = ((offsetY.value - 60f) / 300f).coerceIn(0f, 0.35f))
        offsetY.value < -60f -> Color(0xFFFFFFFF).copy(alpha = ((-offsetY.value - 60f) / 300f).coerceIn(0f, 0.20f))
        else -> null
    }

    val activeCardTint = if (flashColor != null && flashAlpha.value > 0f) {
        flashColor!!.copy(alpha = flashColor!!.alpha * flashAlpha.value)
    } else {
        dragTint
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
            .rotate(rotation.value)
            .scale(cardScale.value)
            .graphicsLayer {
                rotationY = (offsetX.value * 0.025f).coerceIn(-10f, 10f)
                cameraDistance = 16f * density.density
                if (isSwipingOut) {
                    val travelFraction = maxOf(
                        abs(offsetX.value) / horizontalExitPx,
                        abs(offsetY.value) / verticalExitPx
                    ).coerceIn(0f, 1f)
                    alpha = (1f - ((travelFraction - 0.55f) / 0.45f)).coerceIn(0f, 1f)
                }
            }
            .pointerInput(track.id) {
                detectTapGestures(
                    onTap = {
                        if (!isSwipingOut) {
                            showSongInfo = !showSongInfo
                        }
                    }
                )
            }
            .pointerInput(track.id) {
                val velocityTracker = VelocityTracker()
                val resetCard: () -> Unit = {
                    velocityTracker.resetTracking()
                    scope.launch {
                        val rubberBandSpring = spring<Float>(
                            dampingRatio = 0.68f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                        launch { offsetX.animateTo(0f, rubberBandSpring) }
                        launch { offsetY.animateTo(0f, rubberBandSpring) }
                        launch { rotation.animateTo(0f, rubberBandSpring) }
                        onDragUpdate(null, 0f)
                    }
                }
                detectDragGestures(
                    onDragStart = { velocityTracker.resetTracking() },
                    onDrag = { change, dragAmount ->
                        if (isSwipingOut) return@detectDragGestures
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        scope.launch {
                            offsetX.snapTo(offsetX.value + dragAmount.x)
                            offsetY.snapTo(offsetY.value + dragAmount.y)
                            rotation.snapTo(offsetX.value * 0.08f)
                        }

                        val distance = sqrt(offsetX.value * offsetX.value + offsetY.value * offsetY.value)
                        val intensity = (distance / swipeThresholdPx).coerceIn(0f, 1f)
                        val dir = resolveDragDirection(offsetX.value, offsetY.value, minDisplacementPx = 60f)
                        onDragUpdate(dir, intensity)
                    },
                    onDragCancel = {
                        if (!isSwipingOut) resetCard()
                    },
                    onDragEnd = {
                        if (isSwipingOut) return@detectDragGestures
                        val velocity = velocityTracker.calculateVelocity()
                        val vx = velocity.x
                        val vy = velocity.y

                        val decidedDirection = resolveDragDirection(offsetX.value, offsetY.value, minDisplacementPx = swipeThresholdPx)
                            ?: when {
                                abs(vx) > abs(vy) && abs(vx) > flingVelocityThresholdPx && abs(offsetX.value) > 30f ->
                                    if (vx > 0f) SwipeDirection.LIKE else SwipeDirection.DISLIKE
                                abs(vy) > abs(vx) && abs(vy) > flingVelocityThresholdPx && abs(offsetY.value) > 30f ->
                                    if (vy > 0f) SwipeDirection.BOOKMARK_INAPP else SwipeDirection.SKIP_NEUTRAL
                                else -> null
                            }
                        velocityTracker.resetTracking()

                        if (decidedDirection != null) {
                            isSwipingOut = true
                            scope.launch {
                                flashColor = flashColorForDirection(decidedDirection)
                                launch { flashAlpha.animateTo(1f, tween(100)) }
                                coroutineScope {
                                    when (decidedDirection) {
                                        SwipeDirection.LIKE -> {
                                            launch { rotation.animateTo(14f, exitTween) }
                                            launch { offsetX.animateTo(horizontalExitPx, exitTween) }
                                        }
                                        SwipeDirection.DISLIKE -> {
                                            launch { rotation.animateTo(-14f, exitTween) }
                                            launch { offsetX.animateTo(-horizontalExitPx, exitTween) }
                                        }
                                        SwipeDirection.BOOKMARK_INAPP -> {
                                            launch { offsetY.animateTo(verticalExitPx, exitTween) }
                                        }
                                        SwipeDirection.SKIP_NEUTRAL -> {
                                            launch { offsetY.animateTo(-verticalExitPx, exitTween) }
                                        }
                                    }
                                }
                                onDragUpdate(null, 0f)
                                onSwipeComplete(decidedDirection, false)
                            }
                        } else {
                            resetCard()
                        }
                    }
                )
            }
    ) {
        CardItem(
            track = track,
            isImmersive = isImmersive,
            viewModel = viewModel,
            isFront = true,
            showSongInfo = showSongInfo,
            cardColorOverlay = activeCardTint,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            onOpenDetails = onOpenTrackDetails,
            onShare = onShareTrack,
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun resolveDragDirection(dx: Float, dy: Float, minDisplacementPx: Float): SwipeDirection? {
    return if (abs(dx) > abs(dy)) {
        when {
            dx > minDisplacementPx -> SwipeDirection.LIKE
            dx < -minDisplacementPx -> SwipeDirection.DISLIKE
            else -> null
        }
    } else {
        when {
            dy > minDisplacementPx -> SwipeDirection.BOOKMARK_INAPP
            dy < -minDisplacementPx -> SwipeDirection.SKIP_NEUTRAL
            else -> null
        }
    }
}

private fun flashColorForDirection(dir: SwipeDirection): Color = when (dir) {
    SwipeDirection.LIKE -> Color(0x661DB954)
    SwipeDirection.DISLIKE -> Color(0x66E53935)
    SwipeDirection.BOOKMARK_INAPP -> Color(0x668A2BE2)
    SwipeDirection.SKIP_NEUTRAL -> Color(0x40FFFFFF)
}
