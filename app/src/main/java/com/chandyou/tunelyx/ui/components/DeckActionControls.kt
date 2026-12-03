package com.chandyou.tunelyx.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import com.chandyou.tunelyx.model.HapticIntensity
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.viewmodel.TunelyxHapticStyle
import com.chandyou.tunelyx.ui.animations.CinematicSkipButton
import com.chandyou.tunelyx.ui.animations.ConstructBookmarkButton
import com.chandyou.tunelyx.ui.animations.ElasticLikeButton
import com.chandyou.tunelyx.ui.animations.FluidDislikeButton
import com.chandyou.tunelyx.ui.animations.MusicInteractionPalette
import com.chandyou.tunelyx.ui.animations.RewindUndoButton
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal fun triggerControlHaptic(
    view: View,
    isHapticEnabled: Boolean,
    intensity: HapticIntensity,
    style: TunelyxHapticStyle
) {
    if (!isHapticEnabled) return
    val constant = when (intensity) {
        HapticIntensity.LITE -> when (style) {
            TunelyxHapticStyle.TICK, TunelyxHapticStyle.CLICK -> HapticFeedbackConstants.CLOCK_TICK
            TunelyxHapticStyle.CONFIRM, TunelyxHapticStyle.REJECT -> HapticFeedbackConstants.KEYBOARD_TAP
        }
        HapticIntensity.NORMAL -> when (style) {
            TunelyxHapticStyle.TICK -> HapticFeedbackConstants.CLOCK_TICK
            TunelyxHapticStyle.CLICK -> HapticFeedbackConstants.KEYBOARD_TAP
            TunelyxHapticStyle.CONFIRM -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.KEYBOARD_TAP
            }
            TunelyxHapticStyle.REJECT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
        }
    }
    view.performHapticFeedback(constant)
}

@Composable
fun DeckActionControls(
    currentTrack: Track?,
    activeDragDirection: SwipeDirection?,
    dragIntensity: Float,
    canUndo: Boolean = false,
    isHapticEnabled: Boolean = true,
    hapticIntensity: HapticIntensity = HapticIntensity.LITE,
    isAutoScrollEnabled: Boolean = false,
    onToggleAutoScroll: (() -> Unit)? = null,
    onActionUndo: () -> Unit = {},
    onActionDislike: () -> Unit,
    onActionSkip: () -> Unit,
    onActionBookmark: () -> Unit,
    onActionLike: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .shadow(
                elevation = if (colors.isDark) 18.dp else 10.dp,
                shape = CircleShape,
                ambientColor = if (colors.isDark) Color(0xA0000000) else Color(0x22000000),
                spotColor = if (colors.isDark) Color(0xFF000000) else Color(0x38000000)
            )
            .clip(CircleShape)
            .background(colors.bgGlass)
            .border(
                width = 1.dp,
                color = colors.borderSubtle,
                shape = CircleShape
            )
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        DiscoveryActionButtonRow(
            currentTrack = currentTrack,
            activeDragDirection = activeDragDirection,
            dragIntensity = dragIntensity,
            canUndo = canUndo,
            isHapticEnabled = isHapticEnabled,
            hapticIntensity = hapticIntensity,
            isAutoScrollEnabled = isAutoScrollEnabled,
            onToggleAutoScroll = onToggleAutoScroll,
            onActionUndo = onActionUndo,
            onActionDislike = onActionDislike,
            onActionSkip = onActionSkip,
            onActionBookmark = onActionBookmark,
            onActionLike = onActionLike
        )
    }
}

/**
 * Shared reusable row of action buttons (Undo, Bookmark, Like, Dislike, Skip)
 * shared by both Bar mode ([DeckActionControls]) and Dock mode ([ImmersiveDock]).
 */
@Composable
fun DiscoveryActionButtonRow(
    currentTrack: Track?,
    activeDragDirection: SwipeDirection?,
    dragIntensity: Float,
    canUndo: Boolean,
    isHapticEnabled: Boolean,
    hapticIntensity: HapticIntensity = HapticIntensity.LITE,
    neutralButtonBg: Color? = null,
    neutralButtonBorder: Color? = null,
    neutralIconTint: Color? = null,
    likeFillColor: Color? = null,
    centerButtonSizeDp: Int = 48,
    secondaryButtonSizeDp: Int = 42,
    undoButtonSizeDp: Int = 42,
    showCenterButton: Boolean = true,
    outerButtonsAlpha: Float = 1.0f,
    outerButtonsScale: Float = 1.0f,
    isAutoScrollEnabled: Boolean = false,
    onToggleAutoScroll: (() -> Unit)? = null,
    onActionUndo: () -> Unit,
    onActionDislike: () -> Unit,
    onActionSkip: () -> Unit,
    onActionBookmark: () -> Unit,
    onActionLike: () -> Unit
) {
    val colors = TunelyxTheme.colors
    val view = LocalView.current
    val resolvedNeutralBg = neutralButtonBg ?: if (colors.isDark) Color(0x1AFFFFFF) else colors.bgSurfaceElevated
    val resolvedNeutralIcon = neutralIconTint ?: colors.textPrimary

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val outerModifier = Modifier
            .scale(outerButtonsScale)
            .graphicsLayer { alpha = outerButtonsAlpha }
        val outerEnabled = outerButtonsAlpha > 0.5f

        // 0. Undo Button (Far Left)
        RewindUndoButton(
            onUndo = {
                triggerControlHaptic(view, isHapticEnabled, hapticIntensity, TunelyxHapticStyle.CLICK)
                onActionUndo()
            },
            enabled = canUndo && outerEnabled,
            touchSize = undoButtonSizeDp.dp,
            iconSize = (undoButtonSizeDp * 0.52f).dp,
            palette = MusicInteractionPalette(
                active = resolvedNeutralIcon,
                inactive = resolvedNeutralIcon.copy(alpha = 0.35f),
                ripple = colors.accentGreenGlow
            ),
            modifier = outerModifier
                .clip(CircleShape)
                .background(if (canUndo) resolvedNeutralBg else Color.Transparent)
                .let { mod ->
                    if (canUndo && neutralButtonBorder != null) {
                        mod.border(0.8.dp, neutralButtonBorder, CircleShape)
                    } else mod
                }
        )

        // 1. Bookmark / Add to Collection
        val isBookmarkActive = activeDragDirection == SwipeDirection.BOOKMARK_INAPP
        val bookmarkScale by animateFloatAsState(
            targetValue = if (isBookmarkActive) 1f + 0.18f * dragIntensity else 1.0f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            label = "bookmarkScale"
        )
        ConstructBookmarkButton(
            isSaved = isBookmarkActive,
            onToggle = {
                triggerControlHaptic(view, isHapticEnabled, hapticIntensity, TunelyxHapticStyle.CLICK)
                onActionBookmark()
            },
            enabled = outerEnabled,
            touchSize = secondaryButtonSizeDp.dp,
            iconSize = (secondaryButtonSizeDp * 0.55f).dp,
            palette = MusicInteractionPalette(
                active = colors.bookmarkPurple,
                inactive = resolvedNeutralIcon,
                ripple = colors.bookmarkPurpleGlow,
                sparkle = colors.bookmarkPurple
            ),
            modifier = outerModifier
                .scale(bookmarkScale)
                .shadow(
                    elevation = if (isBookmarkActive) 8.dp else (if (colors.isDark) 6.dp else 4.dp),
                    shape = CircleShape,
                    spotColor = if (isBookmarkActive) colors.bookmarkPurpleGlow else Color(0x20000000)
                )
                .clip(CircleShape)
                .background(if (isBookmarkActive) colors.bookmarkPurple.copy(alpha = 0.22f) else resolvedNeutralBg)
                .border(
                    width = 1.dp,
                    color = if (isBookmarkActive) colors.bookmarkPurple else (neutralButtonBorder ?: colors.borderSubtle),
                    shape = CircleShape
                )
        )

        // 2. Center Like Button
        if (showCenterButton) {
            val isLikeActive = activeDragDirection == SwipeDirection.LIKE
            val dynamicTrackColor = currentTrack?.glowColor ?: colors.accentGreen

            val resolvedLikeBg by animateColorAsState(
                targetValue = if (isLikeActive) dynamicTrackColor else (likeFillColor ?: dynamicTrackColor),
                animationSpec = tween(180),
                label = "likeBg"
            )

            val likeScale by animateFloatAsState(
                targetValue = if (isLikeActive) 1f + 0.22f * dragIntensity else 1.0f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "likeScale"
            )

            Box(
                modifier = Modifier
                    .scale(likeScale)
                    .size(centerButtonSizeDp.dp)
                    .shadow(
                        elevation = if (isLikeActive) 8.dp else 4.dp,
                        shape = CircleShape,
                        spotColor = colors.accentGreenGlow
                    )
                    .clip(CircleShape)
                    .background(resolvedLikeBg),
                contentAlignment = Alignment.Center
            ) {
                ElasticLikeButton(
                    isLiked = isLikeActive,
                    onToggle = {
                        if (currentTrack != null) {
                            triggerControlHaptic(view, isHapticEnabled, hapticIntensity, TunelyxHapticStyle.CONFIRM)
                            onActionLike()
                        }
                    },
                    touchSize = centerButtonSizeDp.dp,
                    iconSize = (centerButtonSizeDp * 0.52f).dp,
                    palette = MusicInteractionPalette(
                        active = colors.onAccent,
                        inactive = colors.onAccent,
                        ripple = colors.accentGreenGlow,
                        sparkle = Color.White
                    )
                )
            }
        } else {
            Spacer(modifier = Modifier.size(centerButtonSizeDp.dp))
        }

        // 3. Dislike
        val isDislikeActive = activeDragDirection == SwipeDirection.DISLIKE
        val dislikeScale by animateFloatAsState(
            targetValue = if (isDislikeActive) 1f + 0.18f * dragIntensity else 1.0f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            label = "dislikeScale"
        )
        FluidDislikeButton(
            isDisliked = isDislikeActive,
            onToggle = {
                triggerControlHaptic(view, isHapticEnabled, hapticIntensity, TunelyxHapticStyle.REJECT)
                onActionDislike()
            },
            enabled = outerEnabled,
            touchSize = secondaryButtonSizeDp.dp,
            iconSize = (secondaryButtonSizeDp * 0.55f).dp,
            palette = MusicInteractionPalette(
                active = colors.dislikeRed,
                inactive = resolvedNeutralIcon,
                ripple = colors.dislikeRedGlow
            ),
            modifier = outerModifier
                .scale(dislikeScale)
                .shadow(
                    elevation = if (isDislikeActive) 8.dp else (if (colors.isDark) 6.dp else 4.dp),
                    shape = CircleShape,
                    spotColor = if (isDislikeActive) colors.dislikeRedGlow else Color(0x20000000)
                )
                .clip(CircleShape)
                .background(if (isDislikeActive) colors.dislikeRed.copy(alpha = 0.22f) else resolvedNeutralBg)
                .border(
                    width = 1.dp,
                    color = if (isDislikeActive) colors.dislikeRed else (neutralButtonBorder ?: colors.borderSubtle),
                    shape = CircleShape
                )
        )

        // 4. Skip (Hold + drag up toggles Auto Scroll)
        val isSkipActive = activeDragDirection == SwipeDirection.SKIP_NEUTRAL
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val viewConfig = LocalViewConfiguration.current
        val latestOnSkip by rememberUpdatedState(onActionSkip)
        val latestOnToggleAutoScroll by rememberUpdatedState(onToggleAutoScroll)
        val latestIsAutoScroll by rememberUpdatedState(isAutoScrollEnabled)
        val latestIsHaptic by rememberUpdatedState(isHapticEnabled)
        val latestHapticIntensity by rememberUpdatedState(hapticIntensity)

        var externalSkipTrigger by remember { mutableIntStateOf(0) }
        var isSkipHolding by remember { mutableStateOf(false) }
        var holdDragUpPx by remember { mutableFloatStateOf(0f) }
        val dragTriggerPx = with(density) { 26.dp.toPx() }
        val isAutoScrollReady = isSkipHolding && holdDragUpPx >= dragTriggerPx

        val skipScale by animateFloatAsState(
            targetValue = when {
                isSkipActive -> 1f + 0.18f * dragIntensity
                isAutoScrollReady -> 1.12f
                isSkipHolding -> 0.94f
                else -> 1.0f
            },
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            label = "skipScale"
        )

        val supportsHoldGesture = onToggleAutoScroll != null && outerEnabled
        val skipBorderColor = when {
            isAutoScrollReady -> colors.accentGreen
            isSkipActive -> colors.skipAmber
            isAutoScrollEnabled -> colors.accentGreen.copy(alpha = 0.72f)
            else -> neutralButtonBorder ?: colors.borderSubtle
        }
        val skipBgColor = when {
            isSkipActive -> colors.skipAmber.copy(alpha = 0.22f)
            isAutoScrollReady -> colors.accentGreen.copy(alpha = 0.22f)
            isAutoScrollEnabled -> colors.accentGreen.copy(alpha = 0.12f)
            else -> resolvedNeutralBg
        }

        Box(contentAlignment = Alignment.Center) {
            if (isSkipHolding && latestOnToggleAutoScroll != null) {
                val arrowLiftDp by animateDpAsState(
                    targetValue = if (isAutoScrollReady) (-6).dp else 0.dp,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "autoScrollArrowLift"
                )
                val targetOn = !latestIsAutoScroll
                val indicatorAccent = if (targetOn) colors.accentGreen else colors.textSecondary
                Popup(
                    alignment = Alignment.TopCenter,
                    offset = IntOffset(0, with(density) { (-56).dp.roundToPx() })
                ) {
                    Row(
                        modifier = Modifier
                            .offset(y = arrowLiftDp)
                            .shadow(10.dp, RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.bgSurfaceElevated)
                            .border(
                                width = 1.dp,
                                color = if (isAutoScrollReady) indicatorAccent else colors.borderSubtle,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = TunelyxIcons.ArrowUp,
                            contentDescription = null,
                            tint = if (isAutoScrollReady) indicatorAccent else colors.textPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (targetOn) "Auto Scroll" else "Auto Scroll Off",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isAutoScrollReady) indicatorAccent else colors.textPrimary
                        )
                    }
                }
            }

            CinematicSkipButton(
                onSkip = {
                    triggerControlHaptic(view, isHapticEnabled, hapticIntensity, TunelyxHapticStyle.TICK)
                    onActionSkip()
                },
                enabled = outerEnabled,
                externalTrigger = externalSkipTrigger,
                enableClickable = !supportsHoldGesture,
                touchSize = secondaryButtonSizeDp.dp,
                iconSize = (secondaryButtonSizeDp * 0.55f).dp,
                palette = MusicInteractionPalette(
                    active = when {
                        isSkipActive -> colors.skipAmber
                        isAutoScrollEnabled -> colors.accentGreen
                        else -> resolvedNeutralIcon
                    },
                    inactive = resolvedNeutralIcon,
                    ripple = colors.skipAmberGlow
                ),
                modifier = outerModifier
                    .scale(skipScale)
                    .shadow(
                        elevation = if (isSkipActive || isAutoScrollReady) 8.dp else (if (colors.isDark) 6.dp else 4.dp),
                        shape = CircleShape,
                        spotColor = if (isSkipActive) colors.skipAmberGlow else Color(0x20000000)
                    )
                    .clip(CircleShape)
                    .background(skipBgColor)
                    .border(
                        width = if (isAutoScrollEnabled || isAutoScrollReady || isSkipActive) 1.2.dp else 1.dp,
                        color = skipBorderColor,
                        shape = CircleShape
                    )
                    .let { mod ->
                        if (!supportsHoldGesture) {
                            mod
                        } else {
                            mod.pointerInput(supportsHoldGesture, dragTriggerPx) {
                                while (currentCoroutineContext().isActive) {
                                    awaitPointerEventScope {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val startPos = down.position
                                        var holdTriggered = false
                                        var triggeredDragUp = false
                                        holdDragUpPx = 0f

                                        val holdJob = scope.launch {
                                            delay(240L)
                                            holdTriggered = true
                                            isSkipHolding = true
                                        }

                                        var pointerUp = false
                                        var movedOutsideTap = false
                                        while (!pointerUp) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (change.changedToUpIgnoreConsumed()) {
                                                pointerUp = true
                                            } else {
                                                val dyUp = startPos.y - change.position.y
                                                val totalDist = (change.position - startPos).getDistance()
                                                if (totalDist > viewConfig.touchSlop) {
                                                    movedOutsideTap = true
                                                }
                                                if (holdTriggered) {
                                                    holdDragUpPx = dyUp.coerceAtLeast(0f)
                                                    if (dyUp >= dragTriggerPx && !triggeredDragUp) {
                                                        triggeredDragUp = true
                                                        triggerControlHaptic(
                                                            view,
                                                            latestIsHaptic,
                                                            latestHapticIntensity,
                                                            TunelyxHapticStyle.TICK
                                                        )
                                                    } else if (dyUp < dragTriggerPx) {
                                                        triggeredDragUp = false
                                                    }
                                                    change.consume()
                                                } else if (movedOutsideTap && dyUp < dragTriggerPx) {
                                                    holdJob.cancel()
                                                }
                                            }
                                        }

                                        holdJob.cancel()
                                        val finalReady = holdTriggered && (triggeredDragUp || holdDragUpPx >= dragTriggerPx)
                                        isSkipHolding = false
                                        holdDragUpPx = 0f

                                        if (holdTriggered) {
                                            if (finalReady) {
                                                triggerControlHaptic(
                                                    view,
                                                    latestIsHaptic,
                                                    latestHapticIntensity,
                                                    TunelyxHapticStyle.CONFIRM
                                                )
                                                latestOnToggleAutoScroll?.invoke()
                                            }
                                        } else if (pointerUp && !movedOutsideTap) {
                                            externalSkipTrigger++
                                            triggerControlHaptic(
                                                view,
                                                latestIsHaptic,
                                                latestHapticIntensity,
                                                TunelyxHapticStyle.TICK
                                            )
                                            latestOnSkip()
                                        }
                                    }
                                }
                            }
                        }
                    }
            )
        }
    }
}
