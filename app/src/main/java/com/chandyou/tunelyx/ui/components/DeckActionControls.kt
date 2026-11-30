package com.chandyou.tunelyx.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.ui.animations.CinematicSkipButton
import com.chandyou.tunelyx.ui.animations.ConstructBookmarkButton
import com.chandyou.tunelyx.ui.animations.ElasticLikeButton
import com.chandyou.tunelyx.ui.animations.FluidDislikeButton
import com.chandyou.tunelyx.ui.animations.MusicInteractionPalette
import com.chandyou.tunelyx.ui.animations.RewindUndoButton
import com.chandyou.tunelyx.ui.theme.TunelyxTheme

@Composable
fun DeckActionControls(
    currentTrack: Track?,
    activeDragDirection: SwipeDirection?,
    dragIntensity: Float,
    canUndo: Boolean = false,
    isHapticEnabled: Boolean = true,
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
                if (isHapticEnabled) {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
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
                if (isHapticEnabled) {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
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
                            if (isHapticEnabled) {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            }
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
                if (isHapticEnabled) {
                    view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                }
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

        // 4. Skip
        val isSkipActive = activeDragDirection == SwipeDirection.SKIP_NEUTRAL
        val skipScale by animateFloatAsState(
            targetValue = if (isSkipActive) 1f + 0.18f * dragIntensity else 1.0f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            label = "skipScale"
        )
        CinematicSkipButton(
            onSkip = {
                if (isHapticEnabled) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                onActionSkip()
            },
            enabled = outerEnabled,
            touchSize = secondaryButtonSizeDp.dp,
            iconSize = (secondaryButtonSizeDp * 0.55f).dp,
            palette = MusicInteractionPalette(
                active = if (isSkipActive) colors.skipAmber else resolvedNeutralIcon,
                inactive = resolvedNeutralIcon,
                ripple = colors.skipAmberGlow
            ),
            modifier = outerModifier
                .scale(skipScale)
                .shadow(
                    elevation = if (isSkipActive) 8.dp else (if (colors.isDark) 6.dp else 4.dp),
                    shape = CircleShape,
                    spotColor = if (isSkipActive) colors.skipAmberGlow else Color(0x20000000)
                )
                .clip(CircleShape)
                .background(if (isSkipActive) colors.skipAmber.copy(alpha = 0.22f) else resolvedNeutralBg)
                .border(
                    width = 1.dp,
                    color = if (isSkipActive) colors.skipAmber else (neutralButtonBorder ?: colors.borderSubtle),
                    shape = CircleShape
                )
        )
    }
}
