package com.chandyou.tunelyx.ui.screens.discover

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.chandyou.tunelyx.data.ExternalPlayerHelper
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.formatDuration
import com.chandyou.tunelyx.ui.animations.LocalPowerSaveMode
import com.chandyou.tunelyx.ui.animations.MorphPlayPauseButton
import com.chandyou.tunelyx.ui.animations.MusicInteractionPalette
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.components.artworkFrostBlur
import com.chandyou.tunelyx.ui.components.frostedGlass
import com.chandyou.tunelyx.ui.theme.ArtworkAmbientHelper
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import com.chandyou.tunelyx.viewmodel.TunelyxHapticStyle
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun PlayingSongPopupOverlay(
    visible: Boolean,
    track: Track?,
    viewModel: DiscoverViewModel,
    canRemoveFromLibrary: Boolean,
    onSeedRadio: (Track) -> Unit,
    onRemoveFromLibrary: (Track) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val isPowerSave = LocalPowerSaveMode.current

    var retainedTrack by remember { mutableStateOf(track) }
    if (track != null) {
        retainedTrack = track
    }
    val openProgress = remember { Animatable(if (visible) 1f else 0f) }
    var isOverlayMounted by remember { mutableStateOf(visible) }
    val dragOffsetY = remember { Animatable(0f) }

    LaunchedEffect(visible, isPowerSave) {
        if (visible) {
            isOverlayMounted = true
            if (isPowerSave) {
                dragOffsetY.snapTo(0f)
                openProgress.snapTo(1f)
            } else {
                launch {
                    dragOffsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f))
                }
                openProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f)
                )
            }
        } else {
            if (isPowerSave) {
                openProgress.snapTo(0f)
                dragOffsetY.snapTo(0f)
            } else {
                openProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f)
                )
                dragOffsetY.snapTo(0f)
            }
            isOverlayMounted = false
        }
    }

    val displayedTrack = track ?: retainedTrack
    if (!isOverlayMounted && !visible) return
    if (displayedTrack == null) return

    BackHandler(enabled = visible) {
        onDismiss()
    }

    val isPlaying by viewModel.audioEngine.isPlaying.collectAsState()
    val playingTrack by viewModel.audioEngine.currentTrack.collectAsState()
    val previewDurationMs by viewModel.audioEngine.previewDurationMs.collectAsState()
    val currentPositionMs by viewModel.audioEngine.currentPositionMs.collectAsState()
    val playbackProgress by viewModel.audioEngine.playbackProgress.collectAsState()
    val currentLyrics by viewModel.currentTrackLyrics.collectAsState()
    val isHighlightClip by viewModel.audioEngine.activeStreamIsHighlightClip.collectAsState()
    val resolvedDurSec by viewModel.audioEngine.resolvedAudioDurationSec.collectAsState()
    val preferredAppPackage by viewModel.preferredExternalPlayerPackage.collectAsState()
    val isBlurEnabled by viewModel.isBlurEnabled.collectAsState()
    val blurStrength by viewModel.blurStrength.collectAsState()

    val isTrackPlaying = isPlaying && playingTrack?.id == displayedTrack.id
    val effectiveDurSec = if (resolvedDurSec > 0 && playingTrack?.id == displayedTrack.id) {
        resolvedDurSec
    } else {
        displayedTrack.durationSeconds
    }
    val hasPlayableLyrics = remember(currentLyrics, displayedTrack.id, effectiveDurSec, displayedTrack.provider, isHighlightClip) {
        currentLyrics.hasAlignedSyncedPreviewLyrics(displayedTrack, isHighlightClip, effectiveDurSec)
    }

    var showLyrics by remember(displayedTrack.id) { mutableStateOf(false) }
    var isHinglishTranslated by remember(displayedTrack.id) { mutableStateOf(false) }
    var showAppChooser by remember { mutableStateOf(false) }
    var activeScrubFraction by remember(displayedTrack.id) { mutableStateOf<Float?>(null) }

    val installedMusicApps = remember(context) { ExternalPlayerHelper.detectInstalledMusicApps(context) }
    val validPreferredOption = remember(preferredAppPackage) {
        ExternalPlayerHelper.findPlayerOption(preferredAppPackage)
    }

    var sampledAmbientColor by remember(displayedTrack.id, displayedTrack.artworkUrl) {
        mutableStateOf(ArtworkAmbientHelper.getCachedColor(displayedTrack.artworkUrl))
    }
    val ambientColor by animateColorAsState(
        targetValue = sampledAmbientColor ?: displayedTrack.coverGradient.first(),
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "popupPlayerAmbient"
    )

    val artworkRequest = remember(displayedTrack.id, displayedTrack.artworkUrl, context) {
        displayedTrack.artworkUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(640)
                .allowHardware(false)
                .crossfade(false)
                .build()
        }
    }

    val handlePlayInApp = {
        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
        when {
            validPreferredOption != null -> {
                ExternalPlayerHelper.launchTrackInApp(context, displayedTrack, validPreferredOption.packageName)
                onDismiss()
            }
            installedMusicApps.size == 1 -> {
                ExternalPlayerHelper.launchTrackInApp(context, displayedTrack, installedMusicApps.first().packageName)
                onDismiss()
            }
            installedMusicApps.isEmpty() -> {
                ExternalPlayerHelper.openGoogleSearchFallback(context, displayedTrack)
                onDismiss()
            }
            else -> {
                showAppChooser = true
            }
        }
    }

    val dismissThresholdPx = with(density) { 118.dp.toPx() }
    val flingVelocityThresholdPx = with(density) { 680.dp.toPx() }
    val dragDismissFraction = (dragOffsetY.value / dismissThresholdPx).coerceIn(0f, 1.15f)
    val openFraction = openProgress.value.coerceIn(0f, 1.04f)
    val arcWave = if (isPowerSave) 0f else sin(openFraction.coerceIn(0f, 1f) * PI).toFloat()
    val slideTravelPx = with(density) { 210.dp.toPx() }

    Box(modifier = modifier.fillMaxSize()) {
        val scrimShape = RoundedCornerShape(0.dp)
        val scrimAlphaMultiplier = (1f - dragDismissFraction * 0.52f).coerceIn(0.25f, 1f) * openFraction.coerceIn(0f, 1f)
        val scrimColor = Color.Black.copy(alpha = (if (isBlurEnabled) 0.24f else 0.56f) * scrimAlphaMultiplier)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = openFraction.coerceIn(0f, 1f)
                }
                .frostedGlass(
                    shape = scrimShape,
                    tint = scrimColor,
                    fallbackTint = scrimColor,
                    radiusScale = 1.0f,
                    noiseFactor = 0f,
                    specularHighlight = false,
                    inputScaleFactor = 0.35f
                )
                .clickable(
                    enabled = openFraction > 0.04f,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        val windowSpec = LocalTunelyxWindowSpec.current
        val cardShape = RoundedCornerShape(26.dp)
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(
                    max = if (windowSpec.useTwoPanePopup) {
                        if (windowSpec.isWideWindow) 720.dp else 620.dp
                    } else {
                        440.dp
                    }
                )
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .offset { IntOffset(0, dragOffsetY.value.roundToInt()) }
                .graphicsLayer {
                    val arcSign = if (visible) -1f else 0.75f
                    translationX = (arcSign * 14f * density.density) * arcWave
                    translationY = (1f - openFraction) * slideTravelPx
                    rotationZ = (arcSign * 1.6f) * arcWave
                    val baseScale = 0.86f + (0.14f * openFraction)
                    val dragScale = (1f - dragDismissFraction * 0.14f).coerceIn(0.84f, 1.03f)
                    scaleX = baseScale * dragScale
                    scaleY = baseScale * dragScale
                    alpha = (openFraction * 1.16f).coerceIn(0f, 1f)
                    rotationX = if (isPowerSave) 0f else -(dragDismissFraction * 6f).coerceIn(-2.5f, 7f)
                    cameraDistance = 18f * density.density
                }
                    .pointerInput(displayedTrack.id) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val current = dragOffsetY.value
                                // Smooth downward drag with upward rubber-band resistance
                                val dampedDelta = if (current + dragAmount < 0f) dragAmount * 0.24f else dragAmount
                                scope.launch {
                                    dragOffsetY.snapTo((current + dampedDelta).coerceAtLeast(with(density) { -42.dp.toPx() }))
                                }
                            },
                            onDragCancel = {
                                velocityTracker.resetTracking()
                                scope.launch {
                                    dragOffsetY.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium)
                                    )
                                }
                            },
                            onDragEnd = {
                                val vy = velocityTracker.calculateVelocity().y
                                velocityTracker.resetTracking()
                                val shouldDismiss = dragOffsetY.value > dismissThresholdPx ||
                                    (vy > flingVelocityThresholdPx && dragOffsetY.value > with(density) { 24.dp.toPx() })
                                if (shouldDismiss) {
                                    viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                                    onDismiss()
                                } else {
                                    scope.launch {
                                        dragOffsetY.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium)
                                        )
                                    }
                                }
                            }
                        )
                    }
                    .shadow(
                        elevation = 24.dp,
                        shape = cardShape,
                        ambientColor = ambientColor.copy(alpha = 0.40f),
                        spotColor = if (colors.isDark) Color.Black else Color(0x44000000)
                    )
                    .frostedGlass(
                        shape = cardShape,
                        tint = colors.bgSurfaceElevated.copy(alpha = if (colors.isDark) 0.54f else 0.72f),
                        fallbackTint = colors.bgSurfaceElevated,
                        borderColor = ambientColor.copy(alpha = if (colors.isDark) 0.36f else 0.24f),
                        borderWidth = 1.dp,
                        radiusScale = 1.05f,
                        noiseFactor = 0.06f,
                        inputScaleFactor = 0.5f
                    )
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ambientColor.copy(alpha = if (colors.isDark) 0.16f else 0.08f),
                                ambientColor.copy(alpha = if (colors.isDark) 0.04f else 0.01f),
                                Color.Transparent
                            )
                        )
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(16.dp)
            ) {
                val isPopupArtworkBlurred = showLyrics && hasPlayableLyrics && isBlurEnabled

                val artworkPane: @Composable (Modifier) -> Unit = { artModifier ->
                    Box(
                        modifier = artModifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Brush.linearGradient(displayedTrack.coverGradient))
                            .clickable(enabled = hasPlayableLyrics) {
                                viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                                showLyrics = !showLyrics
                            }
                    ) {
                        if (artworkRequest != null) {
                            AsyncImage(
                                model = artworkRequest,
                                contentDescription = displayedTrack.title,
                                contentScale = ContentScale.Crop,
                                onSuccess = { state ->
                                    scope.launch {
                                        val sampled = ArtworkAmbientHelper.extractDominantColor(
                                            drawable = state.result.drawable,
                                            cacheKey = displayedTrack.artworkUrl
                                        )
                                        if (sampled != null) sampledAmbientColor = sampled
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .artworkFrostBlur(
                                        enabled = isPopupArtworkBlurred,
                                        strength = blurStrength,
                                        factor = 0.88f
                                    )
                            )
                        }

                        if (!showLyrics && hasPlayableLyrics) {
                            ArtworkBottomLiveLyricOverlay(
                                track = displayedTrack,
                                isFront = true,
                                viewModel = viewModel,
                                usePillSurface = false,
                                isHinglishTranslated = isHinglishTranslated,
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = showLyrics && hasPlayableLyrics,
                            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
                            exit = fadeOut(tween(140, easing = FastOutSlowInEasing)),
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color(if (isBlurEnabled) 0x99000000 else 0xCC000000),
                                        0.5f to Color(if (isBlurEnabled) 0xB2000000 else 0xDD000000),
                                        1f to Color(if (isBlurEnabled) 0xCA000000 else 0xEC000000)
                                    )
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            CardPlayableLyricsList(
                                track = displayedTrack,
                                viewModel = viewModel,
                                activeColor = Color.White,
                                inactiveColor = Color.White.copy(alpha = 0.35f),
                                isHinglishTranslated = isHinglishTranslated,
                                onToggleTranslate = { isHinglishTranslated = !isHinglishTranslated },
                                translateButtonOnDarkArtwork = true,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = visible,
                            enter = fadeIn(tween(220, delayMillis = 90, easing = FastOutSlowInEasing)) +
                                scaleIn(initialScale = 0.88f, animationSpec = tween(220, delayMillis = 90, easing = FastOutSlowInEasing)),
                            exit = ExitTransition.None,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (hasPlayableLyrics) {
                                    Box(
                                        modifier = Modifier
                                            .height(30.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (showLyrics) colors.accentGreen
                                                else Color(0x88000000)
                                            )
                                            .border(
                                                0.8.dp,
                                                if (showLyrics) colors.accentGreen else Color(0x44FFFFFF),
                                                CircleShape
                                            )
                                            .clickable {
                                                viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                                                showLyrics = !showLyrics
                                            }
                                            .padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (showLyrics) "Cover" else "Lyrics",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (showLyrics) colors.onAccent else Color.White
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x88000000))
                                        .border(0.8.dp, Color(0x44FFFFFF), CircleShape)
                                        .clickable {
                                            viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                                            onSeedRadio(displayedTrack)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = TunelyxIcons.Radio,
                                        contentDescription = "Seed Radio",
                                        tint = colors.accentGreen,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x88000000))
                                        .border(0.8.dp, Color(0x44FFFFFF), CircleShape)
                                        .clickable {
                                            viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                                            val shareUrl = displayedTrack.platformShareUrl()
                                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                action = Intent.ACTION_SEND
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, "${displayedTrack.title} - ${displayedTrack.artist}")
                                                putExtra(Intent.EXTRA_TEXT, "${displayedTrack.title} by ${displayedTrack.artist}\n$shareUrl")
                                            }
                                            context.startActivity(Intent.createChooser(sendIntent, "Share Link"))
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = TunelyxIcons.Share,
                                        contentDescription = "Share",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                val cappedTrackSec = if (displayedTrack.durationSeconds in 1..30) displayedTrack.durationSeconds else 30
                val engineSec = (previewDurationMs / 1000L).toInt()
                val previewTotalSec = if (playingTrack?.id == displayedTrack.id && engineSec > 0) {
                    engineSec.coerceAtMost(30)
                } else {
                    cappedTrackSec
                }
                val elapsedSec = when {
                    playingTrack?.id != displayedTrack.id -> 0
                    activeScrubFraction != null -> (activeScrubFraction!! * previewTotalSec).toInt().coerceIn(0, previewTotalSec)
                    else -> (currentPositionMs / 1000L).toInt().coerceIn(0, previewTotalSec)
                }
                val effectiveProgress = if (playingTrack?.id == displayedTrack.id) playbackProgress else 0f

                val controlsPane: @Composable (Modifier) -> Unit = { ctrlMod ->
                    Column(
                        modifier = ctrlMod,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AnimatedVisibility(
                            visible = visible,
                            enter = fadeIn(tween(240, delayMillis = 55, easing = FastOutSlowInEasing)) +
                                slideInVertically(tween(260, delayMillis = 55, easing = FastOutSlowInEasing)) { it / 3 },
                            exit = ExitTransition.None
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = displayedTrack.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary,
                                        maxLines = if (windowSpec.useTwoPanePopup) 2 else 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = displayedTrack.displayArtists().joinToString(", "),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontSize = 13.5.sp,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                val playPauseScale by animateFloatAsState(
                                    targetValue = if (isTrackPlaying) 1.0f else 0.92f,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                                    label = "popupPlayScale"
                                )
                                Box(
                                    modifier = Modifier
                                        .scale(playPauseScale)
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(colors.accentGreen),
                                    contentAlignment = Alignment.Center
                                ) {
                                    MorphPlayPauseButton(
                                        isPlaying = isTrackPlaying,
                                        onToggle = {
                                            viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                                            if (playingTrack?.id == displayedTrack.id) {
                                                viewModel.audioEngine.togglePlayPause()
                                            } else {
                                                viewModel.audioEngine.playTrack(displayedTrack)
                                            }
                                        },
                                        touchSize = 40.dp,
                                        iconSize = 20.dp,
                                        palette = MusicInteractionPalette(
                                            active = colors.onAccent,
                                            inactive = colors.onAccent,
                                            ripple = colors.accentGreenGlow
                                        )
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = visible,
                            enter = fadeIn(tween(240, delayMillis = 90, easing = FastOutSlowInEasing)) +
                                slideInVertically(tween(260, delayMillis = 90, easing = FastOutSlowInEasing)) { it / 3 },
                            exit = ExitTransition.None
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                SeekablePreviewProgressBar(
                                    trackKey = "popup_${displayedTrack.id}",
                                    isInteractive = playingTrack?.id == displayedTrack.id,
                                    progress = effectiveProgress,
                                    barHeightDp = 3,
                                    trackColor = if (colors.isDark) Color(0x28FFFFFF) else Color(0x1A000000),
                                    fillColor = colors.accentGreen,
                                    onSeekFraction = { viewModel.audioEngine.seekToFraction(it) },
                                    onScrubFractionChange = { activeScrubFraction = it }
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (elapsedSec <= 0) "0:00" else formatDuration(elapsedSec),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textTertiary
                                    )
                                    Text(
                                        text = formatDuration(previewTotalSec),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textTertiary
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = visible,
                            enter = fadeIn(tween(240, delayMillis = 125, easing = FastOutSlowInEasing)) +
                                slideInVertically(tween(260, delayMillis = 125, easing = FastOutSlowInEasing)) { it / 2 },
                            exit = ExitTransition.None
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PopupPlayerActionChip(
                                    icon = TunelyxIcons.Play,
                                    label = validPreferredOption?.displayName ?: "Play in App",
                                    accentTint = colors.accentGreen,
                                    onClick = handlePlayInApp,
                                    modifier = Modifier.weight(1f)
                                )
                                if (canRemoveFromLibrary) {
                                    PopupPlayerActionChip(
                                        icon = TunelyxIcons.Delete,
                                        label = "Remove",
                                        accentTint = colors.accentRed,
                                        onClick = {
                                            viewModel.performHaptic(view, TunelyxHapticStyle.REJECT)
                                            onRemoveFromLibrary(displayedTrack)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                if (windowSpec.useTwoPanePopup) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        artworkPane(
                            Modifier
                                .weight(0.46f)
                                .heightIn(max = if (windowSpec.isCompactHeight) 244.dp else 316.dp)
                                .aspectRatio(1f)
                        )
                        controlsPane(
                            Modifier
                                .weight(0.54f)
                                .let { mod ->
                                    if (windowSpec.isCompactHeight) mod.verticalScroll(rememberScrollState()) else mod
                                }
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        artworkPane(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                        )
                        controlsPane(Modifier.fillMaxWidth())
                    }
                }
        }
    }

    if (showAppChooser && installedMusicApps.isNotEmpty()) {
        ExternalMusicAppChooserDialog(
            track = displayedTrack,
            apps = installedMusicApps,
            onDismiss = { showAppChooser = false },
            onJustOnce = { app ->
                showAppChooser = false
                ExternalPlayerHelper.launchTrackInApp(context, displayedTrack, app.packageName)
                onDismiss()
            },
            onAlways = { app ->
                showAppChooser = false
                viewModel.setPreferredExternalPlayerPackage(app.packageName)
                ExternalPlayerHelper.launchTrackInApp(context, displayedTrack, app.packageName)
                onDismiss()
            }
        )
    }
}

@Composable
private fun PopupPlayerActionChip(
    icon: ImageVector,
    label: String,
    accentTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 580f),
        label = "popupActionChipPress"
    )
    Row(
        modifier = modifier
            .scale(pressScale)
            .clip(RoundedCornerShape(14.dp))
            .background(if (colors.isDark) Color(0x16FFFFFF) else colors.bgSurface)
            .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accentTint,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
