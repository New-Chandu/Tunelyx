package com.chandyou.tunelyx.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.chandyou.tunelyx.model.HapticIntensity
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.ui.animations.LocalPowerSaveMode
import com.chandyou.tunelyx.viewmodel.TunelyxHapticStyle
import com.chandyou.tunelyx.ui.animations.DiscoverTabButton
import com.chandyou.tunelyx.ui.animations.LibraryTabButton
import com.chandyou.tunelyx.ui.animations.LikePlayPauseMode
import com.chandyou.tunelyx.ui.animations.MorphLikePlayPauseButton
import com.chandyou.tunelyx.ui.animations.MusicInteractionPalette
import com.chandyou.tunelyx.ui.animations.YouTabButton
import com.chandyou.tunelyx.ui.theme.ArtworkAmbientHelper
import com.chandyou.tunelyx.ui.theme.SpotifyGreen
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

private enum class DockUpperMode {
    DISCOVER_ACTIONS,
    MINI_PLAYER,
    COLLAPSED
}

/**
 * Unified adaptive floating dock integrating the discovery/mini-player tray (extending cleanly
 * underneath the nav bar corners), the 66.dp rounded navigation capsule in front, and
 * leaf-scoped drag feedback collection so 120Hz card drags never recompose the entire dock.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ImmersiveDock(
    currentTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    activeTrack: Track?,
    isPlaying: Boolean,
    hasActiveAudioSession: Boolean,
    activeDragDirectionFlow: StateFlow<SwipeDirection?>? = null,
    dragIntensityFlow: StateFlow<Float>? = null,
    canUndo: Boolean,
    isHapticEnabled: Boolean,
    hapticIntensity: HapticIntensity = HapticIntensity.LITE,
    sharedTransitionScope: SharedTransitionScope? = null,
    isPopupOpen: Boolean = false,
    isAutoScrollEnabled: Boolean = false,
    onToggleAutoScroll: (() -> Unit)? = null,
    onActionUndo: () -> Unit,
    onActionDislike: () -> Unit,
    onActionSkip: () -> Unit,
    onActionBookmark: () -> Unit,
    onActionLike: () -> Unit,
    onMiniPlayerTogglePlayPause: () -> Unit,
    onMiniPlayerMetaClick: () -> Unit = onMiniPlayerTogglePlayPause,
    showLabels: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val reducedMotion = LocalPowerSaveMode.current || remember(context) { ArtworkAmbientHelper.isReducedMotionEnabled(context) }

    // Keep MINI_PLAYER visible on Library/You whenever a track session is active (even while paused)
    val upperMode = when {
        currentTab == MainTab.DISCOVER -> DockUpperMode.DISCOVER_ACTIONS
        (currentTab == MainTab.LIBRARY || currentTab == MainTab.YOU) && activeTrack != null && (isPlaying || hasActiveAudioSession) ->
            DockUpperMode.MINI_PLAYER
        else -> DockUpperMode.COLLAPSED
    }

    var lastExpandedMode by remember { mutableStateOf(DockUpperMode.DISCOVER_ACTIONS) }
    if (upperMode != DockUpperMode.COLLAPSED) {
        lastExpandedMode = upperMode
    }

    var extractedAmbientColor by remember(activeTrack?.id) {
        mutableStateOf(ArtworkAmbientHelper.getCachedColor(activeTrack?.artworkUrl))
    }

    LaunchedEffect(activeTrack?.id, activeTrack?.artworkUrl) {
        val url = activeTrack?.artworkUrl
        if (url.isNullOrBlank()) {
            extractedAmbientColor = null
            return@LaunchedEffect
        }
        ArtworkAmbientHelper.getCachedColor(url)?.let { cached ->
            extractedAmbientColor = cached
            return@LaunchedEffect
        }
        val req = ImageRequest.Builder(context)
            .data(url)
            .size(120)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(req)
        if (result is SuccessResult) {
            val sampled = ArtworkAmbientHelper.extractDominantColor(result.drawable, cacheKey = url)
            if (sampled != null) {
                extractedAmbientColor = sampled
            }
        }
    }

    val hasLoadedTrack = activeTrack != null
    val targetAmbient = if (hasLoadedTrack) {
        extractedAmbientColor ?: activeTrack?.coverGradient?.firstOrNull() ?: colors.accentGreen
    } else {
        colors.accentGreen
    }
    val ambientColor by animateColorAsState(
        targetValue = targetAmbient,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "dockAmbientColor"
    )

    val upperSurfaceTarget = ArtworkAmbientHelper.computeDockUpperSurfaceColor(
        ambientColor = ambientColor,
        isDark = colors.isDark,
        paletteAccent = colors.accentGreen,
        hasLoadedTrack = hasLoadedTrack
    )
    val upperSurfaceColor by animateColorAsState(
        targetValue = upperSurfaceTarget,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "dockUpperSurface"
    )

    val navHeight = 66.dp
    val navCornerRadius = 30.dp
    val trayBottomExtension = 16.dp

    val traySheetProgress by animateFloatAsState(
        targetValue = if (upperMode == DockUpperMode.COLLAPSED) 0f else 1f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 330, easing = FastOutSlowInEasing),
        label = "traySheetProgress"
    )

    val playerMorph by animateFloatAsState(
        targetValue = if (lastExpandedMode == DockUpperMode.MINI_PLAYER) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "sharedPlayerMorph"
    )

    val trayHeight by animateDpAsState(
        targetValue = if (lastExpandedMode == DockUpperMode.MINI_PLAYER) 114.dp else 122.dp,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "trayHeight"
    )

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        // A. CLIPPED SHEET HOST FOR UPPER TRAY
        if (traySheetProgress > 0.005f) {
            val trayShape = RoundedCornerShape(
                topStart = navCornerRadius,
                topEnd = navCornerRadius,
                bottomStart = 18.dp,
                bottomEnd = 18.dp
            )
            val trayBorderColor = if (colors.isDark) {
                ambientColor.copy(alpha = 0.35f)
            } else {
                Color(0x60FFFFFF)
            }

            Box(
                modifier = Modifier
                    .zIndex(1f)
                    .align(Alignment.BottomCenter)
                    .padding(bottom = trayBottomExtension)
                    .padding(top = 24.dp, start = 16.dp, end = 16.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 396.dp)
                        .fillMaxWidth()
                        .height(trayHeight)
                        .graphicsLayer {
                            val fullSlidePx = (trayHeight + trayBottomExtension).toPx()
                            translationY = fullSlidePx * (1f - traySheetProgress)
                            alpha = (traySheetProgress * 1.15f).coerceIn(0f, 1f)
                        }
                        .shadow(
                            elevation = if (colors.isDark) 24.dp else 16.dp,
                            shape = trayShape,
                            ambientColor = if (colors.isDark) Color(0xA0000000) else Color(0x250F172A),
                            spotColor = if (colors.isDark) Color(0xFF000000) else Color(0x400F172A)
                        )
                        .frostedGlass(
                            shape = trayShape,
                            tint = upperSurfaceColor.copy(alpha = if (colors.isDark) 0.40f else 0.58f),
                            fallbackTint = upperSurfaceColor,
                            borderColor = trayBorderColor,
                            borderWidth = 1.dp,
                            radiusScale = 1.0f
                        )
                        .padding(top = 6.dp, bottom = 50.dp, start = 14.dp, end = 14.dp)
                ) {
                    val neutralBtnBg = if (colors.isDark) Color(0x24FFFFFF) else Color(0x140E2A1F)
                    val neutralTint = if (colors.isDark) Color(0xFFF1F5F9) else Color(0xFF1F2D36)
                    val likeBg = if (!colors.isDark && colors.accentGreen == SpotifyGreen) {
                        Color(0xFF14DC6E)
                    } else {
                        colors.accentGreen
                    }
                    val likeContent = if (!colors.isDark && colors.accentGreen == SpotifyGreen) {
                        Color(0xFF0E1D17)
                    } else {
                        colors.onAccent
                    }

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        val outerAlpha = (1f - playerMorph * 2.1f).coerceIn(0f, 1f)
                        val outerScale = 1f - 0.24f * (1f - outerAlpha)
                        if (outerAlpha > 0.01f) {
                            ImmersiveDiscoverOuterRow(
                                activeTrack = activeTrack,
                                activeDragDirectionFlow = activeDragDirectionFlow,
                                dragIntensityFlow = dragIntensityFlow,
                                canUndo = canUndo,
                                isHapticEnabled = isHapticEnabled,
                                hapticIntensity = hapticIntensity,
                                isAutoScrollEnabled = isAutoScrollEnabled,
                                neutralBtnBg = neutralBtnBg,
                                neutralTint = neutralTint,
                                likeBg = likeBg,
                                outerAlpha = outerAlpha,
                                outerScale = outerScale,
                                onToggleAutoScroll = onToggleAutoScroll,
                                onActionUndo = onActionUndo,
                                onActionDislike = onActionDislike,
                                onActionSkip = onActionSkip,
                                onActionBookmark = onActionBookmark,
                                onActionLike = onActionLike
                            )
                        }

                        val metaProgress = ((playerMorph - 0.12f) / 0.88f).coerceIn(0f, 1f)
                        if (metaProgress > 0.01f && activeTrack != null) {
                            val slideOffsetPx = with(density) { (-40.dp).toPx() * (1f - metaProgress) }
                            ImmersiveMiniPlayerMeta(
                                track = activeTrack,
                                isDark = colors.isDark,
                                textPrimary = if (colors.isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A),
                                textSecondary = if (colors.isDark) Color(0xFFB6C2CF) else Color(0xFF475569),
                                sharedTransitionScope = sharedTransitionScope,
                                isPopupOpen = isPopupOpen,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 46.dp)
                                    .graphicsLayer {
                                        alpha = metaProgress
                                        translationX = slideOffsetPx
                                    }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onMiniPlayerMetaClick
                                    )
                            )
                        }

                        ImmersiveSharedPrimaryButton(
                            activeTrack = activeTrack,
                            playerMorph = playerMorph,
                            isPlaying = isPlaying,
                            hasActiveAudioSession = hasActiveAudioSession,
                            isHapticEnabled = isHapticEnabled,
                            hapticIntensity = hapticIntensity,
                            reducedMotion = reducedMotion,
                            likeBg = likeBg,
                            likeContent = likeContent,
                            activeDragDirectionFlow = activeDragDirectionFlow,
                            dragIntensityFlow = dragIntensityFlow,
                            onActionLike = onActionLike,
                            onMiniPlayerTogglePlayPause = onMiniPlayerTogglePlayPause,
                            modifier = Modifier.align(Alignment.CenterStart)
                        )
                    }
                }
            }
        }

        // B. LOWER NAVIGATION CAPSULE
        Box(
            modifier = Modifier
                .zIndex(2f)
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            val lowerShape = RoundedCornerShape(navCornerRadius)
            val lowerSurfaceColor = if (colors.isDark) Color(0xF5111614) else Color(0xFFFCFEFD)
            val lowerBorderColor = if (colors.isDark) Color(0x24FFFFFF) else Color(0x140F172A)
            val isMonochromeLight = !colors.isDark && colors.accentGreen == Color(0xFF18181B)
            val selectionPillBg = when {
                colors.isDark -> colors.accentGreen.copy(alpha = if (colors.accentGreen == Color.White) 0.18f else 0.22f)
                isMonochromeLight -> Color(0x1618181B)
                else -> lerp(Color.White, colors.accentGreen, 0.18f)
            }
            val selectionPillBorder = if (colors.isDark) colors.accentGreen.copy(alpha = 0.38f) else Color.Transparent
            val activeNavIconTint = when {
                colors.isDark -> if (colors.accentGreen == Color.White) Color.White else Color(0xFFECFDF5)
                isMonochromeLight -> Color(0xFF18181B)
                else -> Color(0xFF0E1D17)
            }
            val activeNavLabelTint = when {
                colors.isDark -> colors.accentGreen
                isMonochromeLight -> Color(0xFF18181B)
                else -> lerp(colors.accentGreen, Color(0xFF0F172A), 0.36f)
            }

            BoxWithConstraints(
                modifier = Modifier
                    .widthIn(max = 396.dp)
                    .fillMaxWidth()
                    .height(navHeight)
                    .shadow(
                        elevation = if (colors.isDark) 20.dp else 14.dp,
                        shape = lowerShape,
                        ambientColor = if (colors.isDark) Color(0xA0000000) else Color(0x25000000),
                        spotColor = if (colors.isDark) Color(0xFF000000) else Color(0x40000000)
                    )
                    .frostedGlass(
                        shape = lowerShape,
                        tint = if (colors.isDark) Color(0x6B111614) else Color(0x9EF8FAFC),
                        fallbackTint = lowerSurfaceColor,
                        borderColor = lowerBorderColor,
                        borderWidth = 0.8.dp,
                        radiusScale = 1.05f
                    )
                    .padding(5.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val tabWidth = maxWidth / 3
                val targetTabIndex = when (currentTab) {
                    MainTab.DISCOVER -> 0f
                    MainTab.LIBRARY -> 1f
                    MainTab.YOU -> 2f
                }
                val animatedTabIndex by animateFloatAsState(
                    targetValue = targetTabIndex,
                    animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.84f, stiffness = 360f),
                    label = "immersiveNavPillIndex"
                )

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset((animatedTabIndex * tabWidth.toPx()).roundToInt(), 0)
                        }
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(25.dp))
                        .background(selectionPillBg)
                        .border(0.8.dp, selectionPillBorder, RoundedCornerShape(25.dp))
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    ImmersiveNavItem(
                        label = "Discover",
                        tab = MainTab.DISCOVER,
                        isSelected = currentTab == MainTab.DISCOVER,
                        isDark = colors.isDark,
                        showLabels = showLabels,
                        activeIconTint = activeNavIconTint,
                        activeLabelTint = activeNavLabelTint,
                        modifier = Modifier.weight(1f),
                        onClick = { onTabSelected(MainTab.DISCOVER) }
                    )
                    ImmersiveNavItem(
                        label = "Library",
                        tab = MainTab.LIBRARY,
                        isSelected = currentTab == MainTab.LIBRARY,
                        isDark = colors.isDark,
                        showLabels = showLabels,
                        activeIconTint = activeNavIconTint,
                        activeLabelTint = activeNavLabelTint,
                        modifier = Modifier.weight(1f),
                        onClick = { onTabSelected(MainTab.LIBRARY) }
                    )
                    ImmersiveNavItem(
                        label = "You",
                        tab = MainTab.YOU,
                        isSelected = currentTab == MainTab.YOU,
                        isDark = colors.isDark,
                        showLabels = showLabels,
                        activeIconTint = activeNavIconTint,
                        activeLabelTint = activeNavLabelTint,
                        modifier = Modifier.weight(1f),
                        onClick = { onTabSelected(MainTab.YOU) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ImmersiveDiscoverOuterRow(
    activeTrack: Track?,
    activeDragDirectionFlow: StateFlow<SwipeDirection?>?,
    dragIntensityFlow: StateFlow<Float>?,
    canUndo: Boolean,
    isHapticEnabled: Boolean,
    hapticIntensity: HapticIntensity,
    isAutoScrollEnabled: Boolean,
    neutralBtnBg: Color,
    neutralTint: Color,
    likeBg: Color,
    outerAlpha: Float,
    outerScale: Float,
    onToggleAutoScroll: (() -> Unit)?,
    onActionUndo: () -> Unit,
    onActionDislike: () -> Unit,
    onActionSkip: () -> Unit,
    onActionBookmark: () -> Unit,
    onActionLike: () -> Unit
) {
    val dragDir = activeDragDirectionFlow?.collectAsState()?.value
    val dragIntensity = dragIntensityFlow?.collectAsState()?.value ?: 0f

    DiscoveryActionButtonRow(
        currentTrack = activeTrack,
        activeDragDirection = dragDir,
        dragIntensity = dragIntensity,
        canUndo = canUndo,
        isHapticEnabled = isHapticEnabled,
        hapticIntensity = hapticIntensity,
        neutralButtonBg = neutralBtnBg,
        neutralButtonBorder = Color.Transparent,
        neutralIconTint = neutralTint,
        likeFillColor = likeBg,
        centerButtonSizeDp = 48,
        secondaryButtonSizeDp = 42,
        undoButtonSizeDp = 42,
        showCenterButton = false,
        outerButtonsAlpha = outerAlpha,
        outerButtonsScale = outerScale,
        isAutoScrollEnabled = isAutoScrollEnabled,
        onToggleAutoScroll = onToggleAutoScroll,
        onActionUndo = onActionUndo,
        onActionDislike = onActionDislike,
        onActionSkip = onActionSkip,
        onActionBookmark = onActionBookmark,
        onActionLike = onActionLike
    )
}

@Composable
private fun ImmersiveSharedPrimaryButton(
    activeTrack: Track?,
    playerMorph: Float,
    isPlaying: Boolean,
    hasActiveAudioSession: Boolean,
    isHapticEnabled: Boolean,
    hapticIntensity: HapticIntensity,
    reducedMotion: Boolean,
    likeBg: Color,
    likeContent: Color,
    activeDragDirectionFlow: StateFlow<SwipeDirection?>?,
    dragIntensityFlow: StateFlow<Float>?,
    onActionLike: () -> Unit,
    onMiniPlayerTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val view = LocalView.current
    val dragDir = activeDragDirectionFlow?.collectAsState()?.value
    val dragIntensity = dragIntensityFlow?.collectAsState()?.value ?: 0f

    val buttonSize = lerp(48.dp, 36.dp, playerMorph)
    val iconSize = lerp(22.dp, 18.dp, playerMorph)
    val isPlayerMode = playerMorph >= 0.5f

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val isLikeDragActive = !isPlayerMode && dragDir == SwipeDirection.LIKE
    val dragScale by animateFloatAsState(
        targetValue = if (isLikeDragActive) 1f + 0.22f * dragIntensity else 1.0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
        label = "sharedCircleDragScale"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1.0f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "sharedCirclePressScale"
    )

    Box(
        modifier = modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val containerWidth = constraints.maxWidth
                val centerLeftX = (containerWidth - placeable.width) / 2f
                val rightLeftX = (containerWidth - placeable.width).toFloat()
                val targetX = (centerLeftX * (1f - playerMorph) + rightLeftX * playerMorph).roundToInt()
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(targetX, 0)
                }
            }
            .scale(dragScale * pressScale)
            .size(buttonSize)
            .shadow(
                elevation = if (isLikeDragActive) 14.dp else 5.dp,
                shape = CircleShape,
                spotColor = colors.accentGreenGlow
            )
            .clip(CircleShape)
            .background(likeBg),
        contentAlignment = Alignment.Center
    ) {
        val currentMode = if (isPlayerMode) {
            if (isPlaying && hasActiveAudioSession) LikePlayPauseMode.PAUSE else LikePlayPauseMode.PLAY
        } else {
            LikePlayPauseMode.HEART
        }

        MorphLikePlayPauseButton(
            mode = currentMode,
            isLiked = isLikeDragActive,
            onClick = {
                if (isPlayerMode) {
                    triggerControlHaptic(view, isHapticEnabled, hapticIntensity, TunelyxHapticStyle.CLICK)
                    onMiniPlayerTogglePlayPause()
                } else if (activeTrack != null) {
                    triggerControlHaptic(view, isHapticEnabled, hapticIntensity, TunelyxHapticStyle.CONFIRM)
                    onActionLike()
                }
            },
            touchSize = buttonSize,
            iconSize = iconSize,
            palette = MusicInteractionPalette(
                active = likeContent,
                inactive = likeContent,
                ripple = colors.accentGreenGlow,
                cutoutContrast = colors.bgBase
            )
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ImmersiveMiniPlayerMeta(
    track: Track,
    isDark: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    sharedTransitionScope: SharedTransitionScope? = null,
    isPopupOpen: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val artworkRequest = remember(track.id, track.artworkUrl, context) {
        track.artworkUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(128)
                .crossfade(false)
                .build()
        }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(40.dp)) {
            androidx.compose.animation.AnimatedVisibility(
                visible = !isPopupOpen,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(120)),
                modifier = Modifier.fillMaxSize()
            ) {
                val artModifier = if (sharedTransitionScope != null) {
                    with(sharedTransitionScope) {
                        Modifier.sharedElement(
                            sharedContentState = rememberSharedContentState(key = "mini_player_art_${track.id}"),
                            animatedVisibilityScope = this@AnimatedVisibility
                        )
                    }
                } else Modifier

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(artModifier)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Brush.linearGradient(track.coverGradient))
                        .border(0.6.dp, if (isDark) Color(0x30FFFFFF) else Color(0x18000000), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (artworkRequest != null) {
                        AsyncImage(
                            model = artworkRequest,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.displayArtists().joinToString(", "),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ImmersiveNavItem(
    label: String,
    tab: MainTab,
    isSelected: Boolean,
    isDark: Boolean,
    showLabels: Boolean = true,
    activeIconTint: Color,
    activeLabelTint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val inactiveTint = if (isDark) Color(0xFF9CA3AF) else Color(0xFF3E4A59)
    val navIconSize = if (showLabels) 23.dp else 25.dp
    val navTouchSize = if (showLabels) 25.dp else 30.dp

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(25.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when (tab) {
                MainTab.DISCOVER -> {
                    DiscoverTabButton(
                        selected = isSelected,
                        onClick = onClick,
                        touchSize = navTouchSize,
                        iconSize = navIconSize,
                        palette = MusicInteractionPalette(
                            active = activeIconTint,
                            inactive = inactiveTint,
                            ripple = activeIconTint.copy(alpha = 0.25f),
                            sparkle = activeIconTint
                        )
                    )
                }
                MainTab.LIBRARY -> {
                    LibraryTabButton(
                        selected = isSelected,
                        onClick = onClick,
                        touchSize = navTouchSize,
                        iconSize = navIconSize,
                        palette = MusicInteractionPalette(
                            active = activeIconTint,
                            inactive = inactiveTint,
                            ripple = activeIconTint.copy(alpha = 0.25f)
                        )
                    )
                }
                MainTab.YOU -> {
                    YouTabButton(
                        selected = isSelected,
                        onClick = onClick,
                        touchSize = navTouchSize,
                        iconSize = navIconSize,
                        palette = MusicInteractionPalette(
                            active = activeIconTint,
                            inactive = inactiveTint,
                            ripple = activeIconTint.copy(alpha = 0.25f),
                            sparkle = activeIconTint
                        )
                    )
                }
            }
            if (showLabels) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) activeLabelTint else inactiveTint,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Right-side navigation rail + vertical action bar / mini-player for landscape phones,
 * tablets, foldables, and wide/desktop windows.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AdaptiveSideRailChrome(
    currentTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    isImmersiveDockEnabled: Boolean,
    showLabels: Boolean,
    windowSpec: TunelyxWindowSpec,
    activeTrack: Track?,
    isPlaying: Boolean,
    hasActiveAudioSession: Boolean,
    activeDragDirectionFlow: StateFlow<SwipeDirection?>?,
    dragIntensityFlow: StateFlow<Float>?,
    canUndo: Boolean,
    isHapticEnabled: Boolean,
    hapticIntensity: HapticIntensity = HapticIntensity.LITE,
    sharedTransitionScope: SharedTransitionScope? = null,
    isPopupOpen: Boolean = false,
    isAutoScrollEnabled: Boolean = false,
    onToggleAutoScroll: (() -> Unit)? = null,
    onActionUndo: () -> Unit,
    onActionDislike: () -> Unit,
    onActionSkip: () -> Unit,
    onActionBookmark: () -> Unit,
    onActionLike: () -> Unit,
    onMiniPlayerTogglePlayPause: () -> Unit,
    onMiniPlayerMetaClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val context = LocalContext.current
    val view = LocalView.current
    val reducedMotion = LocalPowerSaveMode.current || remember(context) {
        ArtworkAmbientHelper.isReducedMotionEnabled(context)
    }

    var extractedAmbientColor by remember(activeTrack?.id) {
        mutableStateOf(ArtworkAmbientHelper.getCachedColor(activeTrack?.artworkUrl))
    }

    LaunchedEffect(activeTrack?.id, activeTrack?.artworkUrl) {
        val url = activeTrack?.artworkUrl
        if (url.isNullOrBlank()) {
            extractedAmbientColor = null
            return@LaunchedEffect
        }
        ArtworkAmbientHelper.getCachedColor(url)?.let { cached ->
            extractedAmbientColor = cached
            return@LaunchedEffect
        }
        val req = ImageRequest.Builder(context)
            .data(url)
            .size(120)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(req)
        if (result is SuccessResult) {
            val sampled = ArtworkAmbientHelper.extractDominantColor(result.drawable, cacheKey = url)
            if (sampled != null) extractedAmbientColor = sampled
        }
    }

    val hasLoadedTrack = activeTrack != null
    val targetAmbient = if (hasLoadedTrack) {
        extractedAmbientColor ?: activeTrack?.coverGradient?.firstOrNull() ?: colors.accentGreen
    } else {
        colors.accentGreen
    }
    val ambientColor by animateColorAsState(
        targetValue = targetAmbient,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "sideRailAmbient"
    )
    val upperSurfaceColor = if (isImmersiveDockEnabled) {
        ArtworkAmbientHelper.computeDockUpperSurfaceColor(
            ambientColor = ambientColor,
            isDark = colors.isDark,
            paletteAccent = colors.accentGreen,
            hasLoadedTrack = hasLoadedTrack
        )
    } else {
        colors.cardBg
    }

    val neutralBtnBg = if (colors.isDark) Color(0x24FFFFFF) else Color(0x140E2A1F)
    val neutralTint = if (colors.isDark) Color(0xFFF1F5F9) else Color(0xFF1F2D36)
    val likeBg = if (!colors.isDark && colors.accentGreen == SpotifyGreen) {
        Color(0xFF14DC6E)
    } else {
        colors.accentGreen
    }
    val isCompactHeight = windowSpec.isCompactHeight
    val isLandscape = windowSpec.isLandscape
    val landscapeCenterDp = remember(windowSpec.heightDp, windowSpec.widthDp, isLandscape, isCompactHeight) {
        if (!isLandscape) {
            if (isCompactHeight) 40 else 46
        } else if (isCompactHeight) {
            (windowSpec.heightDp * 0.132f).toInt().coerceIn(48, 58)
        } else {
            (windowSpec.heightDp * 0.086f).toInt().coerceIn(52, 64)
        }
    }
    val landscapeSecondaryDp = remember(windowSpec.heightDp, windowSpec.widthDp, isLandscape, isCompactHeight) {
        if (!isLandscape) {
            if (isCompactHeight) 35 else 40
        } else if (isCompactHeight) {
            (windowSpec.heightDp * 0.112f).toInt().coerceIn(40, 48)
        } else {
            (windowSpec.heightDp * 0.072f).toInt().coerceIn(44, 54)
        }
    }
    val landscapeNavIconDp = remember(windowSpec.heightDp, windowSpec.widthDp, isLandscape, isCompactHeight) {
        if (!isLandscape) {
            if (isCompactHeight) 20.dp else 21.dp
        } else if (isCompactHeight) {
            (windowSpec.heightDp * 0.056f).toInt().coerceIn(22, 26).dp
        } else {
            (windowSpec.heightDp * 0.036f).toInt().coerceIn(23, 27).dp
        }
    }
    val showMiniPlayer = !isLandscape &&
        (currentTab == MainTab.LIBRARY || currentTab == MainTab.YOU) &&
        activeTrack != null &&
        (isPlaying || hasActiveAudioSession)

    val actionPillContent: @Composable () -> Unit = {
        val dragDir = activeDragDirectionFlow?.collectAsState()?.value
        val dragIntensity = dragIntensityFlow?.collectAsState()?.value ?: 0f
        val pillShape = RoundedCornerShape(if (isCompactHeight && !isLandscape) 24.dp else 28.dp)
        val trayBorderColor = if (isImmersiveDockEnabled && colors.isDark) {
            ambientColor.copy(alpha = 0.35f)
        } else {
            colors.borderSubtle
        }

        Box(
            modifier = Modifier
                .shadow(
                    elevation = if (colors.isDark) 20.dp else 12.dp,
                    shape = pillShape,
                    ambientColor = if (colors.isDark) Color(0xA0000000) else Color(0x250F172A),
                    spotColor = if (colors.isDark) Color(0xFF000000) else Color(0x380F172A)
                )
                .frostedGlass(
                    shape = pillShape,
                    tint = upperSurfaceColor.copy(alpha = if (colors.isDark) 0.42f else 0.60f),
                    fallbackTint = upperSurfaceColor,
                    borderColor = trayBorderColor,
                    borderWidth = 1.dp,
                    radiusScale = 1.0f
                )
                .padding(
                    horizontal = if (isCompactHeight && !isLandscape) 8.dp else 12.dp,
                    vertical = if (isCompactHeight && !isLandscape) 10.dp else 12.dp
                ),
            contentAlignment = Alignment.Center
        ) {
            DiscoveryActionButtonColumn(
                currentTrack = activeTrack,
                activeDragDirection = dragDir,
                dragIntensity = dragIntensity,
                canUndo = canUndo,
                isHapticEnabled = isHapticEnabled,
                hapticIntensity = hapticIntensity,
                neutralButtonBg = neutralBtnBg,
                neutralButtonBorder = if (isImmersiveDockEnabled) Color.Transparent else colors.borderSubtle,
                neutralIconTint = neutralTint,
                likeFillColor = likeBg,
                centerButtonSizeDp = landscapeCenterDp,
                secondaryButtonSizeDp = landscapeSecondaryDp,
                undoButtonSizeDp = landscapeSecondaryDp,
                spacingDp = if (isLandscape) (if (isCompactHeight) 8 else 11) else (if (isCompactHeight) 6 else 9),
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

    val navRailContent: @Composable (Boolean) -> Unit = { horizontalCompact ->
        val navShape = RoundedCornerShape(24.dp)
        val navSurface = if (isImmersiveDockEnabled) {
            if (colors.isDark) Color(0xF5111614) else Color(0xFFFCFEFD)
        } else {
            colors.bgGlass
        }
        val lowerBorder = if (colors.isDark) Color(0x24FFFFFF) else Color(0x140F172A)
        val isMonochromeLight = !colors.isDark && colors.accentGreen == Color(0xFF18181B)
        val selectionPillBg = when {
            colors.isDark -> colors.accentGreen.copy(alpha = if (colors.accentGreen == Color.White) 0.18f else 0.22f)
            isMonochromeLight -> Color(0x1618181B)
            else -> lerp(Color.White, colors.accentGreen, 0.18f)
        }
        val activeNavIconTint = when {
            colors.isDark -> if (colors.accentGreen == Color.White) Color.White else Color(0xFFECFDF5)
            isMonochromeLight -> Color(0xFF18181B)
            else -> Color(0xFF0E1D17)
        }
        val activeNavLabelTint = when {
            colors.isDark -> colors.accentGreen
            isMonochromeLight -> Color(0xFF18181B)
            else -> lerp(colors.accentGreen, Color(0xFF0F172A), 0.36f)
        }
        val navContainerWidth = when {
            horizontalCompact && isLandscape -> if (showLabels) 74.dp else 62.dp
            horizontalCompact -> if (showLabels) 66.dp else 54.dp
            isLandscape -> if (windowSpec.widthDp >= 960) 158.dp else 148.dp
            else -> 142.dp
        }
        val expandedRowHeight = if (isLandscape && windowSpec.heightDp >= 640) 48.dp else 42.dp

        Column(
            modifier = Modifier
                .width(navContainerWidth)
                .shadow(
                    elevation = if (colors.isDark) 20.dp else 12.dp,
                    shape = navShape,
                    ambientColor = if (colors.isDark) Color(0xA0000000) else Color(0x22000000),
                    spotColor = if (colors.isDark) Color(0xFF000000) else Color(0x38000000)
                )
                .frostedGlass(
                    shape = navShape,
                    tint = navSurface.copy(alpha = if (colors.isDark) 0.56f else 0.72f),
                    fallbackTint = navSurface,
                    borderColor = lowerBorder,
                    borderWidth = 1.dp,
                    radiusScale = 1.0f
                )
                .padding(if (horizontalCompact) 6.dp else 7.dp),
            verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            listOf(
                MainTab.DISCOVER to "Discover",
                MainTab.LIBRARY to "Library",
                MainTab.YOU to "You"
            ).forEach { (tab, label) ->
                val isSelected = currentTab == tab
                val inactiveTint = if (colors.isDark) Color(0xFF9CA3AF) else Color(0xFF3E4A59)
                val itemShape = RoundedCornerShape(18.dp)

                if (horizontalCompact) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(itemShape)
                            .background(if (isSelected) selectionPillBg else Color.Transparent)
                            .clickable { onTabSelected(tab) }
                            .padding(vertical = if (showLabels) 8.dp else 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            SideRailTabIcon(
                                tab = tab,
                                isSelected = isSelected,
                                activeTint = activeNavIconTint,
                                inactiveTint = inactiveTint,
                                iconSize = landscapeNavIconDp,
                                onClick = { onTabSelected(tab) }
                            )
                            if (showLabels) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = if (isLandscape) 10.sp else 9.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) activeNavLabelTint else inactiveTint,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(expandedRowHeight)
                            .clip(itemShape)
                            .background(if (isSelected) selectionPillBg else Color.Transparent)
                            .clickable { onTabSelected(tab) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SideRailTabIcon(
                            tab = tab,
                            isSelected = isSelected,
                            activeTint = activeNavIconTint,
                            inactiveTint = inactiveTint,
                            iconSize = landscapeNavIconDp,
                            onClick = { onTabSelected(tab) }
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = if (isLandscape) 14.sp else 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) activeNavLabelTint else inactiveTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    val miniPlayerCard: @Composable (Track) -> Unit = { track ->
        val shape = RoundedCornerShape(22.dp)
        val borderCol = if (colors.isDark) ambientColor.copy(alpha = 0.35f) else colors.borderSubtle
        Row(
            modifier = Modifier
                .width(if (isCompactHeight) 146.dp else 142.dp)
                .shadow(
                    elevation = if (colors.isDark) 18.dp else 10.dp,
                    shape = shape,
                    spotColor = Color(0x28000000)
                )
                .frostedGlass(
                    shape = shape,
                    tint = upperSurfaceColor.copy(alpha = if (colors.isDark) 0.48f else 0.68f),
                    fallbackTint = upperSurfaceColor,
                    borderColor = borderCol,
                    borderWidth = 1.dp,
                    radiusScale = 1.0f
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onMiniPlayerMetaClick
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ImmersiveMiniPlayerMeta(
                track = track,
                isDark = colors.isDark,
                textPrimary = colors.textPrimary,
                textSecondary = colors.textSecondary,
                sharedTransitionScope = sharedTransitionScope,
                isPopupOpen = isPopupOpen,
                modifier = Modifier.weight(1f)
            )
            val playSize = 32.dp
            Box(
                modifier = Modifier
                    .size(playSize)
                    .clip(CircleShape)
                    .background(likeBg),
                contentAlignment = Alignment.Center
            ) {
                MorphLikePlayPauseButton(
                    mode = if (isPlaying && hasActiveAudioSession) LikePlayPauseMode.PAUSE else LikePlayPauseMode.PLAY,
                    isLiked = false,
                    onClick = {
                        triggerControlHaptic(view, isHapticEnabled, hapticIntensity, TunelyxHapticStyle.CLICK)
                        onMiniPlayerTogglePlayPause()
                    },
                    touchSize = playSize,
                    iconSize = 16.dp,
                    palette = MusicInteractionPalette(
                        active = colors.onAccent,
                        inactive = colors.onAccent,
                        ripple = colors.accentGreenGlow,
                        cutoutContrast = colors.bgBase
                    )
                )
            }
        }
    }

    Box(
        modifier = modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(end = 12.dp, top = 6.dp, bottom = 8.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        if (isCompactHeight) {
            // Side-by-side action + vertical nav capsules so 360dp-tall landscape phones never clip vertically
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (currentTab == MainTab.DISCOVER) {
                    actionPillContent()
                } else if (showMiniPlayer) {
                    activeTrack?.let { miniPlayerCard(it) }
                }
                navRailContent(true)
            }
        } else {
            // Tablet / foldable / tall window: single unified vertical stack on the right
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                navRailContent(false)
                if (currentTab == MainTab.DISCOVER) {
                    actionPillContent()
                } else if (showMiniPlayer) {
                    activeTrack?.let { miniPlayerCard(it) }
                }
            }
        }
    }
}

@Composable
private fun SideRailTabIcon(
    tab: MainTab,
    isSelected: Boolean,
    activeTint: Color,
    inactiveTint: Color,
    iconSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val touchSize = iconSize + 4.dp
    when (tab) {
        MainTab.DISCOVER -> DiscoverTabButton(
            selected = isSelected,
            onClick = onClick,
            touchSize = touchSize,
            iconSize = iconSize,
            palette = MusicInteractionPalette(
                active = activeTint,
                inactive = inactiveTint,
                ripple = activeTint.copy(alpha = 0.25f),
                sparkle = activeTint
            )
        )
        MainTab.LIBRARY -> LibraryTabButton(
            selected = isSelected,
            onClick = onClick,
            touchSize = touchSize,
            iconSize = iconSize,
            palette = MusicInteractionPalette(
                active = activeTint,
                inactive = inactiveTint,
                ripple = activeTint.copy(alpha = 0.25f)
            )
        )
        MainTab.YOU -> YouTabButton(
            selected = isSelected,
            onClick = onClick,
            touchSize = touchSize,
            iconSize = iconSize,
            palette = MusicInteractionPalette(
                active = activeTint,
                inactive = inactiveTint,
                ripple = activeTint.copy(alpha = 0.25f),
                sparkle = activeTint
            )
        )
    }
}

/**
 * Landscape-only bottom-center floating player pill shown on Library/You,
 * sharing artwork geometry smoothly with the Discover card cover.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LandscapeFloatingPlayerDock(
    track: Track,
    isPlaying: Boolean,
    hasActiveAudioSession: Boolean,
    isImmersiveDockEnabled: Boolean,
    isHapticEnabled: Boolean,
    hapticIntensity: HapticIntensity = HapticIntensity.LITE,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onTogglePlayPause: () -> Unit,
    onOpenPopup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val context = LocalContext.current
    val view = LocalView.current
    val reducedMotion = LocalPowerSaveMode.current || remember(context) {
        ArtworkAmbientHelper.isReducedMotionEnabled(context)
    }
    var extractedAmbientColor by remember(track.id) {
        mutableStateOf(ArtworkAmbientHelper.getCachedColor(track.artworkUrl))
    }
    LaunchedEffect(track.id, track.artworkUrl) {
        val url = track.artworkUrl
        if (url.isNullOrBlank()) {
            extractedAmbientColor = null
            return@LaunchedEffect
        }
        ArtworkAmbientHelper.getCachedColor(url)?.let { cached ->
            extractedAmbientColor = cached
            return@LaunchedEffect
        }
        val req = ImageRequest.Builder(context)
            .data(url)
            .size(120)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(req)
        if (result is SuccessResult) {
            ArtworkAmbientHelper.extractDominantColor(result.drawable, cacheKey = url)?.let {
                extractedAmbientColor = it
            }
        }
    }

    val targetAmbient = extractedAmbientColor ?: track.coverGradient.firstOrNull() ?: colors.accentGreen
    val ambientColor by animateColorAsState(
        targetValue = targetAmbient,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "landscapeDockAmbient"
    )
    val dockSurface = if (isImmersiveDockEnabled) {
        ArtworkAmbientHelper.computeDockUpperSurfaceColor(
            ambientColor = ambientColor,
            isDark = colors.isDark,
            paletteAccent = colors.accentGreen,
            hasLoadedTrack = true
        )
    } else {
        colors.bgSurfaceElevated
    }
    val dockShape = CircleShape
    val dockBorder = if (colors.isDark) ambientColor.copy(alpha = 0.42f) else colors.borderSubtle.copy(alpha = 0.45f)
    val dockInteraction = remember { MutableInteractionSource() }
    val dockPressed by dockInteraction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (dockPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 560f),
        label = "landscapeDockPress"
    )
    val artworkRequest = remember(track.id, track.artworkUrl, context) {
        track.artworkUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(144)
                .crossfade(false)
                .build()
        }
    }
    val playBtnBg = if (!colors.isDark && colors.accentGreen == SpotifyGreen) {
        Color(0xFF14DC6E)
    } else {
        colors.accentGreen
    }
    val artistsDisplay = remember(track.id, track.artist, track.artists) {
        track.displayArtists().joinToString(", ")
    }

    Row(
        modifier = modifier
            .scale(pressScale)
            .widthIn(min = 248.dp, max = 380.dp)
            .shadow(
                elevation = if (colors.isDark) 20.dp else 12.dp,
                shape = dockShape,
                ambientColor = if (colors.isDark) ambientColor.copy(alpha = 0.36f) else Color(0x28000000),
                spotColor = if (colors.isDark) Color.Black else Color(0x36000000)
            )
            .frostedGlass(
                shape = dockShape,
                tint = dockSurface.copy(alpha = if (colors.isDark) 0.62f else 0.78f),
                fallbackTint = dockSurface,
                borderColor = dockBorder,
                borderWidth = 1.dp,
                radiusScale = 1.0f
            )
            .clickable(
                interactionSource = dockInteraction,
                indication = null,
                onClick = onOpenPopup
            )
            .padding(start = 8.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val artSharedMod = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    sharedContentState = rememberSharedContentState(key = "landscape_art_${track.id}"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = BoundsTransform { _, _ ->
                        spring(dampingRatio = 0.84f, stiffness = 360f)
                    }
                )
            }
        } else Modifier

        Box(
            modifier = Modifier
                .size(40.dp)
                .then(artSharedMod)
                .clip(CircleShape)
                .background(Brush.linearGradient(track.coverGradient)),
            contentAlignment = Alignment.Center
        ) {
            if (artworkRequest != null) {
                AsyncImage(
                    model = artworkRequest,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = artistsDisplay,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.5.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(playBtnBg),
            contentAlignment = Alignment.Center
        ) {
            MorphLikePlayPauseButton(
                mode = if (isPlaying && hasActiveAudioSession) LikePlayPauseMode.PAUSE else LikePlayPauseMode.PLAY,
                isLiked = false,
                onClick = {
                    triggerControlHaptic(view, isHapticEnabled, hapticIntensity, TunelyxHapticStyle.CLICK)
                    onTogglePlayPause()
                },
                touchSize = 36.dp,
                iconSize = 18.dp,
                palette = MusicInteractionPalette(
                    active = colors.onAccent,
                    inactive = colors.onAccent,
                    ripple = colors.accentGreenGlow,
                    cutoutContrast = colors.bgBase
                )
            )
        }
    }
}
