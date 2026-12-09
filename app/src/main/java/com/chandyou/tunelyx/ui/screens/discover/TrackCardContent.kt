package com.chandyou.tunelyx.ui.screens.discover

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.chandyou.tunelyx.audio.AudioPreviewEngine
import com.chandyou.tunelyx.data.LyricLine
import com.chandyou.tunelyx.data.LyricsTranslateTarget
import com.chandyou.tunelyx.data.LyricsTransliterator
import com.chandyou.tunelyx.data.TimedLyricWord
import com.chandyou.tunelyx.data.TrackLyrics
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.formatDuration
import com.chandyou.tunelyx.ui.animations.MorphPlayPauseButton
import com.chandyou.tunelyx.ui.animations.MusicInteractionPalette
import com.chandyou.tunelyx.ui.animations.rememberReducedMotionEnabled
import com.chandyou.tunelyx.ui.components.BlurStrength
import com.chandyou.tunelyx.ui.components.artworkFrostBlur
import com.chandyou.tunelyx.ui.components.frostedGlass
import com.chandyou.tunelyx.ui.theme.ArtworkAmbientHelper
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import com.chandyou.tunelyx.viewmodel.TunelyxHapticStyle
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun CardItem(
    track: Track,
    isImmersive: Boolean,
    viewModel: DiscoverViewModel,
    modifier: Modifier = Modifier,
    isFront: Boolean,
    showSongInfo: Boolean = false,
    cardColorOverlay: Color? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    landscapeSharedScope: SharedTransitionScope? = null,
    landscapeAnimatedScope: AnimatedVisibilityScope? = null,
    onOpenDetails: () -> Unit = {},
    onShare: () -> Unit = {}
) {
    val colors = TunelyxTheme.colors
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val separatedArtists = remember(track.id, track.artist, track.artists) { track.displayArtists() }
    val displayArtistLine = remember(separatedArtists) { separatedArtists.joinToString(", ") }
    var sampledAmbientColor by remember(track.id) {
        mutableStateOf(ArtworkAmbientHelper.getCachedColor(track.artworkUrl))
    }

    val ambientColor by animateColorAsState(
        targetValue = sampledAmbientColor ?: track.coverGradient.first(),
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "ambientColor"
    )

    val artworkRequest = remember(track.id, track.artworkUrl, context) {
        track.artworkUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(640)
                .allowHardware(false)
                .crossfade(false)
                .build()
        }
    }

    val isBlurEnabled by viewModel.isBlurEnabled.collectAsState()
    val blurStrength by viewModel.blurStrength.collectAsState()
    val isArtworkBlurred = isFront && showSongInfo && isBlurEnabled

    val infoOverlayAlpha by animateFloatAsState(
        targetValue = if (showSongInfo && isFront) {
            if (isBlurEnabled) 0.56f else 0.78f
        } else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "infoOverlayAlpha"
    )

    val ambientCardBorder = if (isFront) {
        ambientColor.copy(alpha = if (colors.isDark) 0.28f else 0.18f)
    } else {
        colors.borderSubtle
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .shadow(
                elevation = if (isFront) 18.dp else 6.dp,
                shape = RoundedCornerShape(26.dp),
                ambientColor = if (isFront) ambientColor.copy(alpha = 0.45f) else Color.Black,
                spotColor = if (isFront) ambientColor.copy(alpha = 0.55f) else if (colors.isDark) Color.Black else Color(0x33000000)
            )
            .clip(RoundedCornerShape(26.dp))
            .background(colors.bgSurfaceElevated)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ambientColor.copy(alpha = if (colors.isDark) 0.18f else 0.09f),
                        ambientColor.copy(alpha = if (colors.isDark) 0.05f else 0.02f),
                        Color.Transparent
                    )
                )
            )
            .border(1.dp, ambientCardBorder, RoundedCornerShape(26.dp))
    ) {
        val useHorizontalCard = maxHeight < 410.dp && maxWidth >= 290.dp
        if (cardColorOverlay != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(cardColorOverlay)
            )
        }

        if (useHorizontalCard) {
            CompactLandscapeTrackCardContent(
                track = track,
                displayArtistLine = displayArtistLine,
                artworkRequest = artworkRequest,
                ambientColor = ambientColor,
                isImmersive = isImmersive,
                isFront = isFront,
                showSongInfo = showSongInfo,
                blurStrength = blurStrength,
                isArtworkBlurred = isArtworkBlurred,
                infoOverlayAlpha = infoOverlayAlpha,
                viewModel = viewModel,
                onAmbientExtracted = { sampledAmbientColor = it },
                onOpenDetails = onOpenDetails,
                onShare = onShare,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                landscapeSharedScope = landscapeSharedScope,
                landscapeAnimatedScope = landscapeAnimatedScope
            )
        } else if (isImmersive) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .sharedKeyElement("art_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
                        .sharedKeyElement("landscape_art_${track.id}", isFront, landscapeSharedScope, landscapeAnimatedScope)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(track.coverGradient))
                ) {
                    if (artworkRequest != null) {
                        AsyncImage(
                            model = artworkRequest,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            onSuccess = { state ->
                                scope.launch {
                                    val sampled = ArtworkAmbientHelper.extractDominantColor(
                                        drawable = state.result.drawable,
                                        cacheKey = track.artworkUrl
                                    )
                                    if (sampled != null) sampledAmbientColor = sampled
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .artworkFrostBlur(
                                    enabled = isArtworkBlurred,
                                    strength = blurStrength,
                                    factor = 0.88f
                                )
                        )
                    }

                    if (infoOverlayAlpha > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Black.copy(alpha = (infoOverlayAlpha * 0.85f).coerceIn(0f, 0.86f)),
                                        0.5f to Color.Black.copy(alpha = infoOverlayAlpha),
                                        1f to Color.Black.copy(alpha = (infoOverlayAlpha * 1.15f).coerceIn(0f, 0.92f))
                                    )
                                )
                        )
                    }

                    val currentLyrics by if (isFront) viewModel.currentTrackLyrics.collectAsState() else remember { mutableStateOf(null) }
                    val isHighlightClip by if (isFront) viewModel.audioEngine.activeStreamIsHighlightClip.collectAsState() else remember { mutableStateOf(false) }
                    val resolvedDurSec by if (isFront) viewModel.audioEngine.resolvedAudioDurationSec.collectAsState() else remember { mutableStateOf(track.durationSeconds) }
                    val effectiveDurSec = if (resolvedDurSec > 0) resolvedDurSec else track.durationSeconds
                    val hasPlayableLyrics = remember(currentLyrics, track.id, effectiveDurSec, track.provider, isHighlightClip) {
                        currentLyrics.hasAlignedSyncedPreviewLyrics(track, isHighlightClip, effectiveDurSec)
                    }
                    var isHinglishTranslated by remember(track.id) { mutableStateOf(false) }

                    ArtworkBottomLiveLyricOverlay(
                        track = track,
                        isFront = isFront && !showSongInfo,
                        viewModel = viewModel,
                        usePillSurface = false,
                        isHinglishTranslated = isHinglishTranslated,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )

                    this@Column.AnimatedVisibility(
                        visible = showSongInfo && isFront,
                        enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(190, easing = FastOutSlowInEasing)) { it / 8 },
                        exit = fadeOut(tween(130, easing = FastOutSlowInEasing)) +
                            slideOutVertically(tween(140, easing = FastOutSlowInEasing)) { it / 8 },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        if (hasPlayableLyrics) {
                            CardPlayableLyricsList(
                                track = track,
                                viewModel = viewModel,
                                activeColor = Color.White,
                                inactiveColor = Color.White.copy(alpha = 0.35f),
                                isHinglishTranslated = isHinglishTranslated,
                                onToggleTranslate = { isHinglishTranslated = !isHinglishTranslated },
                                translateButtonOnDarkArtwork = true,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                CardLinerDetails(
                                    track = track,
                                    audioEngine = viewModel.audioEngine,
                                    accentColor = colors.accentGreen,
                                    textColor = Color(0xE0FFFFFF),
                                    mutedColor = Color(0xB3FFFFFF),
                                    dividerColor = Color(0x40FFFFFF)
                                )
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isFront && !(showSongInfo && hasPlayableLyrics),
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(120)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 12.dp, end = 12.dp)
                    ) {
                        CardTopActionsRow(
                            onShare = onShare,
                            onOpenDetails = onOpenDetails
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 2.dp, start = 2.dp, end = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontSize = 22.sp,
                                lineHeight = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.4).sp,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.sharedKeyBounds("title_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
                            )
                            Text(
                                text = displayArtistLine,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.sharedKeyBounds("artist_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
                            )
                        }

                        FrontCardPlayPauseButton(
                            isFront = isFront,
                            audioEngine = viewModel.audioEngine,
                            sizeDp = 36,
                            iconSizeDp = 18,
                            onHaptic = { viewModel.performHaptic(view, TunelyxHapticStyle.CLICK) }
                        )
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CardTagPill(
                            text = track.genre.displayName,
                            textColor = colors.textPrimary,
                            accentColor = ambientColor,
                            isEmphasized = true
                        )
                        if (!track.language.isNullOrBlank()) {
                            Text(
                                text = "• ${track.language}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textTertiary,
                                maxLines = 1
                            )
                        }
                    }

                    FrontCardAudioScrubber(
                        track = track,
                        isFront = isFront,
                        audioEngine = viewModel.audioEngine
                    )
                }
            }
        } else {
            // Minimalist Vinyl Turntable Mode
            MinimalistVinylCardContent(
                track = track,
                displayArtistLine = displayArtistLine,
                artworkRequest = artworkRequest,
                ambientColor = ambientColor,
                isFront = isFront,
                showSongInfo = showSongInfo,
                viewModel = viewModel,
                onAmbientExtracted = { sampledAmbientColor = it },
                onOpenDetails = onOpenDetails,
                onShare = onShare,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                landscapeSharedScope = landscapeSharedScope,
                landscapeAnimatedScope = landscapeAnimatedScope
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun CompactLandscapeTrackCardContent(
    track: Track,
    displayArtistLine: String,
    artworkRequest: ImageRequest?,
    ambientColor: Color,
    isImmersive: Boolean,
    isFront: Boolean,
    showSongInfo: Boolean,
    blurStrength: BlurStrength,
    isArtworkBlurred: Boolean,
    infoOverlayAlpha: Float,
    viewModel: DiscoverViewModel,
    onAmbientExtracted: (Color) -> Unit,
    onOpenDetails: () -> Unit,
    onShare: () -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    landscapeSharedScope: SharedTransitionScope? = null,
    landscapeAnimatedScope: AnimatedVisibilityScope? = null
) {
    val colors = TunelyxTheme.colors
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val currentLyrics by if (isFront) viewModel.currentTrackLyrics.collectAsState() else remember { mutableStateOf(null) }
    val isHighlightClip by if (isFront) viewModel.audioEngine.activeStreamIsHighlightClip.collectAsState() else remember { mutableStateOf(false) }
    val resolvedDurSec by if (isFront) viewModel.audioEngine.resolvedAudioDurationSec.collectAsState() else remember { mutableStateOf(track.durationSeconds) }
    val effectiveDurSec = if (resolvedDurSec > 0) resolvedDurSec else track.durationSeconds
    val hasPlayableLyrics = remember(currentLyrics, track.id, effectiveDurSec, track.provider, isHighlightClip) {
        currentLyrics.hasAlignedSyncedPreviewLyrics(track, isHighlightClip, effectiveDurSec)
    }
    var isHinglishTranslated by remember(track.id) { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Left square cover + synced live lyrics / full tap-lyrics pane
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(1f)
                .sharedKeyElement("art_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
                .sharedKeyElement("landscape_art_${track.id}", isFront, landscapeSharedScope, landscapeAnimatedScope)
                .shadow(
                    elevation = if (isImmersive) 0.dp else 10.dp,
                    shape = RoundedCornerShape(18.dp),
                    spotColor = Color(0x40000000)
                )
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(track.coverGradient))
                .let { mod ->
                    if (!isImmersive) mod.border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)) else mod
                }
        ) {
            if (artworkRequest != null) {
                AsyncImage(
                    model = artworkRequest,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    onSuccess = { state ->
                        scope.launch {
                            val sampled = ArtworkAmbientHelper.extractDominantColor(
                                drawable = state.result.drawable,
                                cacheKey = track.artworkUrl
                            )
                            if (sampled != null) onAmbientExtracted(sampled)
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .artworkFrostBlur(
                            enabled = isArtworkBlurred,
                            strength = blurStrength,
                            factor = 0.88f
                        )
                )
            }

            if (infoOverlayAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = (infoOverlayAlpha * 0.85f).coerceIn(0f, 0.86f)),
                                0.5f to Color.Black.copy(alpha = infoOverlayAlpha),
                                1f to Color.Black.copy(alpha = (infoOverlayAlpha * 1.15f).coerceIn(0f, 0.92f))
                            )
                        )
                )
            }

            ArtworkBottomLiveLyricOverlay(
                track = track,
                isFront = isFront && !showSongInfo,
                viewModel = viewModel,
                usePillSurface = false,
                isHinglishTranslated = isHinglishTranslated,
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = showSongInfo && isFront,
                enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(130, easing = FastOutSlowInEasing)),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                if (hasPlayableLyrics) {
                    CardPlayableLyricsList(
                        track = track,
                        viewModel = viewModel,
                        activeColor = Color.White,
                        inactiveColor = Color.White.copy(alpha = 0.35f),
                        isHinglishTranslated = isHinglishTranslated,
                        onToggleTranslate = { isHinglishTranslated = !isHinglishTranslated },
                        translateButtonOnDarkArtwork = true,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CardLinerDetails(
                            track = track,
                            audioEngine = viewModel.audioEngine,
                            accentColor = colors.accentGreen,
                            textColor = Color(0xE0FFFFFF),
                            mutedColor = Color(0xB3FFFFFF),
                            dividerColor = Color(0x40FFFFFF)
                        )
                    }
                }
            }
        }

        // Right metadata + actions + play/pause & scrubber pane
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CardTagPill(
                        text = track.genre.displayName,
                        textColor = colors.textPrimary,
                        accentColor = if (isImmersive) ambientColor else track.genre.baseColor,
                        isEmphasized = true
                    )
                    if (!track.language.isNullOrBlank()) {
                        Text(
                            text = "• ${track.language}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary,
                            maxLines = 1
                        )
                    }
                }

                if (isFront) {
                    CardTopActionsRow(
                        onShare = onShare,
                        onOpenDetails = onOpenDetails
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.sharedKeyBounds("title_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
                )
                Text(
                    text = displayArtistLine,
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.sharedKeyBounds("artist_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FrontCardPlayPauseButton(
                    isFront = isFront,
                    audioEngine = viewModel.audioEngine,
                    sizeDp = 34,
                    iconSizeDp = 17,
                    onHaptic = { viewModel.performHaptic(view, TunelyxHapticStyle.CLICK) }
                )
                Box(modifier = Modifier.weight(1f)) {
                    FrontCardAudioScrubber(
                        track = track,
                        isFront = isFront,
                        audioEngine = viewModel.audioEngine
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MinimalistVinylCardContent(
    track: Track,
    displayArtistLine: String,
    artworkRequest: ImageRequest?,
    ambientColor: Color,
    isFront: Boolean,
    showSongInfo: Boolean,
    viewModel: DiscoverViewModel,
    onAmbientExtracted: (Color) -> Unit,
    onOpenDetails: () -> Unit,
    onShare: () -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    landscapeSharedScope: SharedTransitionScope? = null,
    landscapeAnimatedScope: AnimatedVisibilityScope? = null
) {
    val colors = TunelyxTheme.colors
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val isPlaying by if (isFront) viewModel.audioEngine.isPlaying.collectAsState() else remember { mutableStateOf(false) }
    val isActivelySpinning = isPlaying && isFront
    val reducedMotion = rememberReducedMotionEnabled()

    val currentLyrics by if (isFront) viewModel.currentTrackLyrics.collectAsState() else remember { mutableStateOf(null) }
    val isHighlightClip by if (isFront) viewModel.audioEngine.activeStreamIsHighlightClip.collectAsState() else remember { mutableStateOf(false) }
    val resolvedDurSec by if (isFront) viewModel.audioEngine.resolvedAudioDurationSec.collectAsState() else remember { mutableStateOf(track.durationSeconds) }
    val effectiveDurSec = if (resolvedDurSec > 0) resolvedDurSec else track.durationSeconds
    val hasPlayableLyrics = remember(currentLyrics, track.id, effectiveDurSec, track.provider, isHighlightClip) {
        currentLyrics.hasAlignedSyncedPreviewLyrics(track, isHighlightClip, effectiveDurSec)
    }
    var isHinglishTranslated by remember(track.id) { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val compactTopSpacer = if (maxHeight < 480.dp) 18.dp else 34.dp
        val sleeveMaxSize = (maxHeight * 0.44f).coerceIn(132.dp, 208.dp)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(compactTopSpacer))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = true),
                contentAlignment = Alignment.Center
            ) {
                val sleeveScale by animateFloatAsState(
                    targetValue = if (isActivelySpinning && !reducedMotion) 1.02f else 1.0f,
                    animationSpec = if (reducedMotion) snap() else spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                    label = "sleeveScale"
                )
                val artShape = RoundedCornerShape(22.dp)
                Box(
                    modifier = Modifier
                        .scale(sleeveScale)
                        .size(sleeveMaxSize)
                        .sharedKeyElement("art_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
                        .sharedKeyElement("landscape_art_${track.id}", isFront, landscapeSharedScope, landscapeAnimatedScope)
                        .shadow(elevation = 14.dp, shape = artShape, spotColor = Color(0x40000000))
                        .clip(artShape)
                        .background(Brush.linearGradient(track.coverGradient))
                        .border(1.dp, colors.borderSubtle, artShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (artworkRequest != null) {
                        AsyncImage(
                            model = artworkRequest,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            onSuccess = { state ->
                                scope.launch {
                                    val sampled = ArtworkAmbientHelper.extractDominantColor(
                                        drawable = state.result.drawable,
                                        cacheKey = track.artworkUrl
                                    )
                                    if (sampled != null) onAmbientExtracted(sampled)
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    ArtworkBottomLiveLyricOverlay(
                        track = track,
                        isFront = isFront && !showSongInfo,
                        viewModel = viewModel,
                        usePillSurface = false,
                        isHinglishTranslated = isHinglishTranslated,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {

                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontSize = 22.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.sharedKeyBounds("title_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = displayArtistLine,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .sharedKeyBounds("artist_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
                    )

                    FrontCardPlayPauseButton(
                        isFront = isFront,
                        audioEngine = viewModel.audioEngine,
                        sizeDp = 32,
                        iconSizeDp = 16,
                        onHaptic = { viewModel.performHaptic(view, TunelyxHapticStyle.CLICK) }
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CardTagPill(
                        text = track.genre.displayName,
                        textColor = colors.textPrimary,
                        accentColor = track.genre.baseColor,
                        isEmphasized = true
                    )
                    if (!track.language.isNullOrBlank()) {
                        Text(
                            text = "• ${track.language}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary,
                            maxLines = 1
                        )
                    }
                }

                FrontCardAudioScrubber(
                    track = track,
                    isFront = isFront,
                    audioEngine = viewModel.audioEngine
                )
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showSongInfo && isFront,
            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(140, easing = FastOutSlowInEasing)),
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(26.dp))
                .background(colors.bgSurfaceElevated)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            ambientColor.copy(alpha = if (colors.isDark) 0.16f else 0.08f),
                            Color.Transparent
                        )
                    )
                )
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            if (hasPlayableLyrics) {
                CardPlayableLyricsList(
                    track = track,
                    viewModel = viewModel,
                    activeColor = colors.textPrimary,
                    inactiveColor = colors.textSecondary.copy(alpha = 0.40f),
                    isHinglishTranslated = isHinglishTranslated,
                    onToggleTranslate = { isHinglishTranslated = !isHinglishTranslated },
                    translateButtonOnDarkArtwork = false,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CardLinerDetails(
                        track = track,
                        audioEngine = viewModel.audioEngine,
                        accentColor = colors.accentGreen,
                        textColor = colors.textPrimary,
                        mutedColor = colors.textSecondary,
                        dividerColor = colors.borderSubtle
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = isFront && !(showSongInfo && hasPlayableLyrics),
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 14.dp, end = 14.dp)
        ) {
            CardTopActionsRow(
                onShare = onShare,
                onOpenDetails = onOpenDetails
            )
        }
    }
}

@Composable
private fun CardTopActionsRow(
    onShare: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val pillBg = if (colors.isDark) Color(0x66000000) else Color(0x990F172A)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(pillBg)
                .border(0.5.dp, Color(0x38FFFFFF), CircleShape)
                .clickable(onClick = onShare),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TunelyxIcons.Share,
                contentDescription = "Share",
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(pillBg)
                .border(0.5.dp, Color(0x38FFFFFF), CircleShape)
                .clickable(onClick = onOpenDetails),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TunelyxIcons.Info,
                contentDescription = "Track Details",
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun CardLinerDetails(
    track: Track,
    audioEngine: AudioPreviewEngine,
    accentColor: Color,
    textColor: Color,
    mutedColor: Color,
    dividerColor: Color,
    modifier: Modifier = Modifier
) {
    val previewDurationMs by audioEngine.previewDurationMs.collectAsState()
    val fullStr = formatDuration(track.durationSeconds)
    val previewSec = (previewDurationMs / 1000L).toInt().coerceIn(0, 30)
    val previewStr = if (previewSec > 0) "${previewSec}s preview" else "30s preview"
    val durationLabel = listOf(fullStr, previewStr).filter { it.isNotEmpty() }.joinToString(" • ")

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(dividerColor)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "${track.genre.displayName} • ${track.provider.displayName}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = accentColor
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Album: ${track.album ?: "Single"}",
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Text(
                text = durationLabel,
                style = MaterialTheme.typography.labelSmall,
                color = textColor
            )
        }
        if (!track.language.isNullOrBlank()) {
            Text(
                text = "Language: ${track.language}",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = mutedColor
            )
        }
    }
}

internal fun TrackLyrics?.hasAlignedSyncedPreviewLyrics(
    track: Track,
    isHighlightClip: Boolean = (track.provider == MusicProvider.ITUNES),
    effectiveDurationSec: Int = track.durationSeconds
): Boolean {
    val lyr = this ?: return false
    if (lyr.trackId != track.id || !lyr.isSynced || !lyr.isAvailable) {
        return false
    }
    return lyr.alignedPreviewLines(
        trackDurationSeconds = effectiveDurationSec,
        windowEndMs = AudioPreviewEngine.MAX_PREVIEW_MS,
        provider = track.provider,
        isHighlightClip = isHighlightClip
    ).isNotEmpty()
}

private data class TranslatedLyricsUiState(
    val lines: List<LyricLine>,
    val isTranslating: Boolean = false,
    val errorMessage: String? = null
)

@Composable
private fun rememberTranslatedLyricsState(
    trackId: String,
    rawLines: List<LyricLine>,
    isTranslated: Boolean,
    target: LyricsTranslateTarget
): TranslatedLyricsUiState {
    var translated by remember(trackId, rawLines, target) { mutableStateOf<List<LyricLine>?>(null) }
    var isTranslating by remember(trackId, rawLines, target) { mutableStateOf(false) }
    var errorMessage by remember(trackId, rawLines, target) { mutableStateOf<String?>(null) }

    LaunchedEffect(trackId, rawLines, isTranslated, target) {
        if (!isTranslated || rawLines.isEmpty()) {
            isTranslating = false
            errorMessage = null
            return@LaunchedEffect
        }
        isTranslating = true
        errorMessage = null
        val res = LyricsTransliterator.translateLines(trackId, rawLines, target)
        isTranslating = false
        res.onSuccess { mapped ->
            translated = mapped
        }.onFailure { err ->
            errorMessage = err.localizedMessage ?: "Translation unavailable right now."
        }
    }

    val effectiveLines = if (isTranslated && translated != null) translated!! else rawLines
    return TranslatedLyricsUiState(
        lines = effectiveLines,
        isTranslating = isTranslating,
        errorMessage = errorMessage
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArtworkBottomLiveLyricOverlay(
    track: Track,
    isFront: Boolean,
    viewModel: DiscoverViewModel,
    usePillSurface: Boolean,
    isHinglishTranslated: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val lyrics by if (isFront) viewModel.currentTrackLyrics.collectAsState() else remember { mutableStateOf(null) }
    val translateTarget by viewModel.lyricsTranslateTarget.collectAsState()
    val lyricsOffsetMs by viewModel.lyricsOffsetMs.collectAsState()
    val positionMsState = if (isFront) viewModel.audioEngine.currentPositionMs.collectAsState() else remember { mutableStateOf(0L) }
    val isPlaying by if (isFront) viewModel.audioEngine.isPlaying.collectAsState() else remember { mutableStateOf(false) }
    val isBlurEnabled by viewModel.isBlurEnabled.collectAsState()
    val isHighlightClip by if (isFront) viewModel.audioEngine.activeStreamIsHighlightClip.collectAsState() else remember { mutableStateOf(false) }
    val resolvedDurSec by if (isFront) viewModel.audioEngine.resolvedAudioDurationSec.collectAsState() else remember { mutableStateOf(track.durationSeconds) }
    val effectiveDurSec = if (resolvedDurSec > 0) resolvedDurSec else track.durationSeconds

    val validLyrics = lyrics?.takeIf {
        it.trackId == track.id &&
            it.isSynced &&
            it.isAvailable
    }
    val rawPlayableLines = remember(validLyrics, effectiveDurSec, track.provider, isHighlightClip) {
        validLyrics?.alignedPreviewLines(
            trackDurationSeconds = effectiveDurSec,
            windowEndMs = AudioPreviewEngine.MAX_PREVIEW_MS,
            provider = track.provider,
            isHighlightClip = isHighlightClip
        ).orEmpty()
    }
    val translatedState = rememberTranslatedLyricsState(
        trackId = track.id,
        rawLines = rawPlayableLines,
        isTranslated = isHinglishTranslated,
        target = translateTarget
    )
    val playableLines = translatedState.lines
    val hasSynced = validLyrics != null && playableLines.isNotEmpty()

    val adjustedPositionMs = (positionMsState.value + lyricsOffsetMs).coerceAtLeast(0L)
    val activeIdx by remember(validLyrics, playableLines, lyricsOffsetMs) {
        derivedStateOf {
            if (validLyrics != null && playableLines.isNotEmpty()) {
                validLyrics.activeLineIndex((positionMsState.value + lyricsOffsetMs).coerceAtLeast(0L), playableLines)
            } else -1
        }
    }
    val activeLine = playableLines.getOrNull(activeIdx)
    val activeLineWords = remember(activeIdx, activeLine, playableLines, validLyrics) {
        if (validLyrics != null && activeLine != null && activeIdx in playableLines.indices) {
            validLyrics.resolvedWordsForLine(activeIdx, playableLines)
        } else emptyList()
    }
    val inInstrumentalOrIntroGap = remember(activeIdx, activeLine, activeLineWords, playableLines, adjustedPositionMs, hasSynced) {
        if (!hasSynced) {
            false
        } else if (activeLine == null || activeIdx < 0) {
            true
        } else if (isMusicOnlyLyricText(activeLine.text)) {
            true
        } else {
            val vocalEndMs = activeLineWords.lastOrNull()?.endMs
                ?: activeLine.endTimestampMs
                ?: ((activeLine.timestampMs ?: 0L) + 3_500L)
            val nextStartMs = playableLines.getOrNull(activeIdx + 1)?.timestampMs
            when {
                nextStartMs != null -> (nextStartMs - vocalEndMs) >= 1_500L && adjustedPositionMs > vocalEndMs + 350L
                activeIdx == playableLines.lastIndex -> adjustedPositionMs > vocalEndMs + 850L
                else -> false
            }
        }
    }

    val showMusicIndicator = isFront && hasSynced && inInstrumentalOrIntroGap && isPlaying
    val currentVocalLine = if (isFront && hasSynced && !inInstrumentalOrIntroGap) activeLine else null
    val isOverlayVisible = showMusicIndicator || currentVocalLine != null

    var lastShownLine by remember(track.id) { mutableStateOf<LyricLine?>(null) }
    var lastShownIndex by remember(track.id) { mutableIntStateOf(-1) }
    var lastWasMusicIndicator by remember(track.id) { mutableStateOf(false) }
    if (currentVocalLine != null) {
        lastShownLine = currentVocalLine
        lastShownIndex = activeIdx
        lastWasMusicIndicator = false
    } else if (showMusicIndicator) {
        lastWasMusicIndicator = true
    }

    val liveContentState: Pair<Int, LyricLine?> = when {
        showMusicIndicator -> -2 to null
        currentVocalLine != null -> activeIdx to currentVocalLine
        lastWasMusicIndicator -> -2 to null
        else -> lastShownIndex to lastShownLine
    }

    AnimatedVisibility(
        visible = isOverlayVisible,
        enter = fadeIn(tween(340, easing = FastOutSlowInEasing)) +
            expandVertically(
                animationSpec = tween(320, easing = FastOutSlowInEasing),
                expandFrom = Alignment.Bottom
            ) +
            slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it / 2 },
        exit = fadeOut(tween(260, easing = FastOutSlowInEasing)) +
            shrinkVertically(
                animationSpec = tween(260, easing = FastOutSlowInEasing),
                shrinkTowards = Alignment.Bottom
            ) +
            slideOutVertically(tween(240, easing = FastOutSlowInEasing)) { it / 3 },
        modifier = modifier.fillMaxWidth()
    ) {
        val pillShape = RoundedCornerShape(14.dp)
        val containerModifier = if (usePillSurface) {
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .clip(pillShape)
                .background(colors.bgGlass.copy(alpha = if (isBlurEnabled) 0.80f else 0.94f))
                .border(0.8.dp, colors.borderSubtle, pillShape)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        } else {
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.30f to Color(0x94000000),
                        1f to Color(0xD2000000)
                    )
                )
                .padding(start = 14.dp, end = 14.dp, top = 26.dp, bottom = 12.dp)
        }

        val activeWordColor = if (usePillSurface) colors.accentGreen else Color.White
        val upcomingColor = if (usePillSurface) colors.textSecondary.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.44f)
        val maxWordFlowChars = if (usePillSurface) 34 else 48

        Box(
            modifier = containerModifier.clipToBounds(),
            contentAlignment = Alignment.CenterStart
        ) {
            AnimatedContent(
                targetState = liveContentState,
                contentAlignment = Alignment.CenterStart,
                transitionSpec = {
                    (fadeIn(tween(300, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it / 3 } +
                        scaleIn(initialScale = 0.96f, animationSpec = tween(260)))
                        .togetherWith(
                            fadeOut(tween(210, easing = FastOutSlowInEasing)) +
                                slideOutVertically(tween(210, easing = FastOutSlowInEasing)) { -it / 3 } +
                                scaleOut(targetScale = 0.96f, animationSpec = tween(200))
                        )
                },
                label = "artworkLiveLyricLine",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
            ) { (lineIdx, animatedLine) ->
                if (lineIdx == -2 || animatedLine == null) {
                    AnimatedMusicNotesIndicator(
                        tint = activeWordColor,
                        isPlaying = isPlaying,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    )
                } else {
                    val resolvedWords = remember(lineIdx, animatedLine, playableLines, validLyrics) {
                        if (validLyrics != null && lineIdx in playableLines.indices) {
                            validLyrics.resolvedWordsForLine(lineIdx, playableLines)
                        } else emptyList()
                    }
                    if (resolvedWords.isNotEmpty() && animatedLine.text.length <= maxWordFlowChars) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.Start),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            resolvedWords.forEach { word ->
                                AnimatedLyricWord(
                                    word = word,
                                    currentTimeProvider = { (positionMsState.value + lyricsOffsetMs).coerceAtLeast(0L) },
                                    activeColor = activeWordColor,
                                    inactiveColor = upcomingColor,
                                    fontSize = 15.5.sp,
                                    lineHeight = 20.sp,
                                    liftDp = 1.5.dp,
                                    popAmount = 0.025f
                                )
                            }
                        }
                    } else {
                        Text(
                            text = animatedLine.text,
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 15.5.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = activeWordColor,
                            textAlign = TextAlign.Start,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

internal fun isMusicOnlyLyricText(raw: String): Boolean {
    val trimmed = raw.trim().lowercase()
    if (trimmed.isEmpty()) return true
    if (trimmed in setOf("[music]", "(music)", "music", "[instrumental]", "(instrumental)", "instrumental", "[interlude]", "(interlude)")) {
        return true
    }
    return trimmed.none { it.isLetterOrDigit() }
}

@Composable
private fun AnimatedMusicNotesIndicator(
    tint: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val phaseA: Float
    val phaseB: Float
    if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "musicWaitNotes")
        val a by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "noteBobA"
        )
        val b by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "noteBobB"
        )
        phaseA = a
        phaseB = b
    } else {
        phaseA = 0.5f
        phaseB = 0.5f
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start)
    ) {
        Icon(
            imageVector = TunelyxIcons.MusicNote,
            contentDescription = "Music playing",
            tint = tint.copy(alpha = 0.72f + 0.28f * phaseA),
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer {
                    translationY = (-3.dp.toPx()) * (phaseA - 0.5f)
                    rotationZ = -6f + 12f * phaseA
                }
        )
        Icon(
            imageVector = TunelyxIcons.MusicNote,
            contentDescription = null,
            tint = tint.copy(alpha = 0.52f + 0.34f * phaseB),
            modifier = Modifier
                .size(13.dp)
                .graphicsLayer {
                    translationY = (-2.5.dp.toPx()) * (phaseB - 0.5f)
                    rotationZ = 6f - 12f * phaseB
                }
        )
    }
}

@Composable
internal fun CardPlayableLyricsList(
    track: Track,
    viewModel: DiscoverViewModel,
    activeColor: Color,
    inactiveColor: Color,
    isHinglishTranslated: Boolean,
    onToggleTranslate: () -> Unit,
    translateButtonOnDarkArtwork: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val view = LocalView.current
    val lyrics by viewModel.currentTrackLyrics.collectAsState()
    val translateTarget by viewModel.lyricsTranslateTarget.collectAsState()
    val lyricsOffsetMs by viewModel.lyricsOffsetMs.collectAsState()
    val positionMsState = viewModel.audioEngine.currentPositionMs.collectAsState()
    val isHighlightClip by viewModel.audioEngine.activeStreamIsHighlightClip.collectAsState()
    val resolvedDurSec by viewModel.audioEngine.resolvedAudioDurationSec.collectAsState()
    val effectiveDurSec = if (resolvedDurSec > 0) resolvedDurSec else track.durationSeconds

    val validLyrics = lyrics?.takeIf {
        it.trackId == track.id &&
            it.isAvailable &&
            it.isSynced
    } ?: return

    val rawPlayableLines = remember(validLyrics, effectiveDurSec, track.provider, isHighlightClip) {
        validLyrics.alignedPreviewLines(
            trackDurationSeconds = effectiveDurSec,
            windowEndMs = AudioPreviewEngine.MAX_PREVIEW_MS,
            provider = track.provider,
            isHighlightClip = isHighlightClip
        )
    }
    if (rawPlayableLines.isEmpty()) return

    val canTranslate = remember(rawPlayableLines, translateTarget) {
        LyricsTransliterator.supportsTranslationForTarget(rawPlayableLines, translateTarget)
    }
    val translatedState = rememberTranslatedLyricsState(
        trackId = track.id,
        rawLines = rawPlayableLines,
        isTranslated = isHinglishTranslated && canTranslate,
        target = translateTarget
    )
    val displayLines = translatedState.lines

    Box(modifier = modifier) {
        FlowyLyricsView(
            validLyrics = validLyrics,
            lyrics = displayLines,
            currentTimeProvider = { (positionMsState.value + lyricsOffsetMs).coerceAtLeast(0L) },
            activeColor = activeColor,
            inactiveColor = inactiveColor,
            modifier = Modifier.fillMaxSize()
        )

        if (isHinglishTranslated && translatedState.errorMessage != null) {
            Text(
                text = translatedState.errorMessage,
                style = MaterialTheme.typography.labelSmall,
                color = colors.accentRed,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (translateButtonOnDarkArtwork) Color(0xBB000000) else colors.bgSurfaceElevated)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        if (canTranslate) {
            val btnBg = when {
                isHinglishTranslated -> colors.accentGreen.copy(alpha = 0.20f)
                translateButtonOnDarkArtwork -> Color(0x66000000)
                else -> colors.bgSurface
            }
            val btnBorder = if (isHinglishTranslated) {
                colors.accentGreen.copy(alpha = 0.72f)
            } else if (translateButtonOnDarkArtwork) {
                Color(0x38FFFFFF)
            } else {
                colors.borderSubtle
            }
            val btnInk = when {
                isHinglishTranslated -> colors.accentGreen
                translateButtonOnDarkArtwork -> Color.White
                else -> colors.textPrimary
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 2.dp)
                    .clip(CircleShape)
                    .background(btnBg)
                    .border(0.7.dp, btnBorder, CircleShape)
                    .clickable {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        onToggleTranslate()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = TunelyxIcons.Translate,
                    contentDescription = "Translate Lyrics",
                    tint = btnInk,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = when {
                        translatedState.isTranslating -> "..."
                        isHinglishTranslated -> "Original"
                        else -> translateTarget.displayName
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = btnInk
                )
            }
        }
    }
}

@Composable
private fun FlowyLyricsView(
    validLyrics: TrackLyrics,
    lyrics: List<LyricLine>,
    currentTimeProvider: () -> Long,
    isWordByWordEnabled: Boolean = true,
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.White.copy(alpha = 0.35f),
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    var isBlurDisabled by remember(validLyrics.trackId) { mutableStateOf(false) }

    LaunchedEffect(listState.interactionSource, validLyrics.trackId) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                isBlurDisabled = true
            }
        }
    }

    val activeLineIndex by remember(lyrics, validLyrics) {
        derivedStateOf {
            val time = currentTimeProvider()
            validLyrics.activeLineIndex(time, lyrics).coerceAtLeast(0)
        }
    }

    LaunchedEffect(activeLineIndex, lyrics) {
        if (lyrics.isNotEmpty() && activeLineIndex in lyrics.indices) {
            val targetOffsetPx = with(density) { -68.dp.roundToPx() }
            listState.animateScrollToItem(
                index = activeLineIndex,
                scrollOffset = targetOffsetPx
            )
        }
    }

    val tapUnblurModifier = if (!isBlurDisabled) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) {
            isBlurDisabled = true
        }
    } else {
        Modifier
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = 56.dp, bottom = 150.dp, start = 8.dp, end = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier
            .fillMaxSize()
            .then(tapUnblurModifier)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.12f to Color.Black,
                        0.85f to Color.Black,
                        1.0f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        itemsIndexed(
            items = lyrics,
            key = { index, item -> "${index}_${item.timestampMs ?: -1L}" }
        ) { index, line ->
            val isActive = index == activeLineIndex
            val distanceFromActive = kotlin.math.abs(index - activeLineIndex)
            val resolvedWords = remember(index, line, lyrics, validLyrics) {
                validLyrics.resolvedWordsForLine(index, lyrics)
            }

            LyricLineItem(
                line = line,
                words = resolvedWords,
                isActive = isActive,
                distanceFromActive = distanceFromActive,
                isBlurDisabled = isBlurDisabled,
                isWordByWordEnabled = isWordByWordEnabled && resolvedWords.isNotEmpty(),
                currentTimeProvider = currentTimeProvider,
                activeColor = activeColor,
                inactiveColor = inactiveColor
            )
        }
    }
}

@Composable
private fun LyricLineItem(
    line: LyricLine,
    words: List<TimedLyricWord>,
    isActive: Boolean,
    distanceFromActive: Int,
    isBlurDisabled: Boolean,
    isWordByWordEnabled: Boolean,
    currentTimeProvider: () -> Long,
    activeColor: Color,
    inactiveColor: Color
) {
    val scale by animateFloatAsState(
        targetValue = if (isActive) 1.04f else 0.96f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "lineScale"
    )

    val blurRadius by animateDpAsState(
        targetValue = when {
            isBlurDisabled || isActive -> 0.dp
            distanceFromActive == 1 -> 1.dp
            else -> 2.5.dp
        },
        animationSpec = tween(durationMillis = if (isBlurDisabled) 220 else 400),
        label = "lineBlur"
    )

    val alpha by animateFloatAsState(
        targetValue = if (isActive) 1f else if (isBlurDisabled) 0.72f else 0.55f,
        animationSpec = tween(durationMillis = if (isBlurDisabled) 240 else 400),
        label = "lineAlpha"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .then(if (blurRadius > 0.05.dp) Modifier.blur(blurRadius) else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .padding(vertical = 4.dp, horizontal = 4.dp)
    ) {
        if (isWordByWordEnabled && isActive) {
            WordByWordLine(
                words = words,
                currentTimeProvider = currentTimeProvider,
                activeColor = activeColor,
                inactiveColor = inactiveColor
            )
        } else {
            val textColor by animateColorAsState(
                targetValue = if (isActive) activeColor else inactiveColor,
                animationSpec = tween(durationMillis = 350),
                label = "lineColor"
            )

            Text(
                text = line.text,
                color = textColor,
                fontSize = 20.sp,
                lineHeight = 27.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordByWordLine(
    words: List<TimedLyricWord>,
    currentTimeProvider: () -> Long,
    activeColor: Color,
    inactiveColor: Color
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        words.forEach { word ->
            AnimatedLyricWord(
                word = word,
                currentTimeProvider = currentTimeProvider,
                activeColor = activeColor,
                inactiveColor = inactiveColor
            )
        }
    }
}

@Composable
private fun AnimatedLyricWord(
    word: TimedLyricWord,
    currentTimeProvider: () -> Long,
    activeColor: Color,
    inactiveColor: Color,
    fontSize: TextUnit = 20.sp,
    lineHeight: TextUnit = 27.sp,
    liftDp: Dp = 3.dp,
    popAmount: Float = 0.04f
) {
    val featherWidth = 0.2f

    Text(
        text = word.text,
        color = Color.White,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen

                val time = currentTimeProvider()
                val duration = (word.endMs - word.startMs).coerceAtLeast(1L)
                val progress = ((time - word.startMs).toFloat() / duration).coerceIn(0f, 1f)

                val liftAmount = -liftDp.toPx()
                val wave = sin(progress * PI).toFloat()
                translationY = liftAmount * wave

                val wordScale = 1f + (popAmount * wave)
                scaleX = wordScale
                scaleY = wordScale
            }
            .drawWithContent {
                drawContent()

                val time = currentTimeProvider()
                val duration = (word.endMs - word.startMs).coerceAtLeast(1L)
                val progress = ((time - word.startMs).toFloat() / duration).coerceIn(0f, 1f)

                when {
                    progress <= 0f -> {
                        drawRect(color = inactiveColor, blendMode = BlendMode.SrcIn)
                    }
                    progress >= 1f -> {
                        drawRect(color = activeColor, blendMode = BlendMode.SrcIn)
                    }
                    else -> {
                        val center = -featherWidth + progress * (1f + 2 * featherWidth)
                        val start = (center - featherWidth).coerceIn(0f, 1f)
                        val end = (center + featherWidth).coerceIn(0f, 1f)

                        drawRect(
                            brush = Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    start to activeColor,
                                    end to inactiveColor
                                )
                            ),
                            blendMode = BlendMode.SrcIn
                        )
                    }
                }
            }
    )
}

@Composable
private fun FrontCardPlayPauseButton(
    isFront: Boolean,
    audioEngine: AudioPreviewEngine,
    sizeDp: Int,
    iconSizeDp: Int,
    onHaptic: () -> Unit = {}
) {
    val colors = TunelyxTheme.colors
    val isPlaying by if (isFront) audioEngine.isPlaying.collectAsState() else remember { mutableStateOf(false) }
    val isCardPlaying = isPlaying && isFront
    val playPauseScale by animateFloatAsState(
        targetValue = if (isCardPlaying) 1.0f else 0.90f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "playPauseScale"
    )
    Box(
        modifier = Modifier
            .scale(playPauseScale)
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(if (colors.isDark) Color(0x1EFFFFFF) else colors.bgSurface)
            .border(0.8.dp, colors.borderSubtle, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        MorphPlayPauseButton(
            isPlaying = isCardPlaying,
            onToggle = {
                if (isFront) {
                    onHaptic()
                    audioEngine.togglePlayPause()
                }
            },
            touchSize = sizeDp.dp,
            iconSize = iconSizeDp.dp,
            palette = MusicInteractionPalette(
                active = colors.textPrimary,
                inactive = colors.textPrimary,
                ripple = colors.accentGreenGlow
            )
        )
    }
}

/**
 * Isolated leaf composable collecting 10Hz playback progress ONLY for the front card
 * so background cards in the 3-card stack never recompose during playback.
 */
@Composable
private fun FrontCardAudioScrubber(
    track: Track,
    isFront: Boolean,
    audioEngine: AudioPreviewEngine
) {
    val colors = TunelyxTheme.colors
    val previewDurationMs by if (isFront) audioEngine.previewDurationMs.collectAsState() else remember { mutableStateOf(0L) }
    val currentPositionMs by if (isFront) audioEngine.currentPositionMs.collectAsState() else remember { mutableStateOf(0L) }
    val playbackProgress by if (isFront) audioEngine.playbackProgress.collectAsState() else remember { mutableStateOf(0f) }
    var activeScrubFraction by remember(track.id) { mutableStateOf<Float?>(null) }

    val cappedTrackSec = if (track.durationSeconds in 1..30) track.durationSeconds else 30
    val previewTotalSec = if (isFront) {
        val engineSec = (previewDurationMs / 1000L).toInt()
        if (engineSec > 0) engineSec.coerceAtMost(30) else cappedTrackSec
    } else {
        cappedTrackSec
    }
    val totalLabel = formatDuration(previewTotalSec)
    val elapsedSec = when {
        !isFront -> 0
        activeScrubFraction != null -> (activeScrubFraction!! * previewTotalSec).toInt().coerceIn(0, previewTotalSec)
        else -> (currentPositionMs / 1000L).toInt().coerceIn(0, previewTotalSec)
    }
    val elapsedLabel = if (elapsedSec <= 0) "0:00" else formatDuration(elapsedSec)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        SeekablePreviewProgressBar(
            trackKey = track.id,
            isInteractive = isFront,
            progress = playbackProgress,
            barHeightDp = 3,
            trackColor = if (colors.isDark) Color(0x28FFFFFF) else Color(0x1A000000),
            fillColor = colors.accentGreen,
            onSeekFraction = { audioEngine.seekToFraction(it) },
            onScrubFractionChange = { activeScrubFraction = it }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = elapsedLabel,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary
            )
            Text(
                text = totalLabel,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary
            )
        }
    }
}

@Composable
internal fun SeekablePreviewProgressBar(
    trackKey: String,
    isInteractive: Boolean,
    progress: Float,
    barHeightDp: Int = 3,
    trackColor: Color,
    fillColor: Color,
    onSeekFraction: (Float) -> Unit,
    onScrubFractionChange: (Float?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isScrubbing by remember(trackKey) { mutableStateOf(false) }
    var scrubFraction by remember(trackKey) { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableIntStateOf(1) }

    val displayedFraction = when {
        !isInteractive -> 0f
        isScrubbing -> scrubFraction.coerceIn(0f, 1f)
        else -> progress.coerceIn(0f, 1f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(20.dp)
            .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
            .then(
                if (isInteractive) {
                    Modifier
                        .pointerInput(trackKey) {
                            detectTapGestures { offset ->
                                val fraction = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                onSeekFraction(fraction)
                                onScrubFractionChange(null)
                            }
                        }
                        .pointerInput(trackKey) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    isScrubbing = true
                                    val fraction = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                    scrubFraction = fraction
                                    onScrubFractionChange(fraction)
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val fraction = (change.position.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                    scrubFraction = fraction
                                    onScrubFractionChange(fraction)
                                },
                                onDragEnd = {
                                    onSeekFraction(scrubFraction)
                                    isScrubbing = false
                                    onScrubFractionChange(null)
                                },
                                onDragCancel = {
                                    isScrubbing = false
                                    onScrubFractionChange(null)
                                }
                            )
                        }
                } else Modifier
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        val visualHeight = if (isScrubbing) (barHeightDp + 2).dp else barHeightDp.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(visualHeight)
                .clip(CircleShape)
                .background(trackColor)
        ) {
            if (displayedFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(displayedFraction)
                        .clip(CircleShape)
                        .background(fillColor)
                )
            }
        }
    }
}

@Composable
private fun CardTagPill(
    text: String,
    textColor: Color,
    accentColor: Color? = null,
    isEmphasized: Boolean = false
) {
    val colors = TunelyxTheme.colors
    val pillBg = when {
        isEmphasized && accentColor != null -> accentColor.copy(alpha = if (colors.isDark) 0.14f else 0.10f)
        colors.isDark -> Color(0x14FFFFFF)
        else -> colors.bgSurface
    }
    val pillBorder = when {
        isEmphasized && accentColor != null -> accentColor.copy(alpha = if (colors.isDark) 0.34f else 0.28f)
        else -> colors.borderSubtle
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(pillBg)
            .border(0.8.dp, pillBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isEmphasized) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedKeyBounds(
    key: String,
    enabled: Boolean,
    sharedScope: SharedTransitionScope?,
    animScope: AnimatedVisibilityScope?
): Modifier {
    if (!enabled || sharedScope == null || animScope == null) return this
    return with(sharedScope) {
        this@sharedKeyBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animScope,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedKeyElement(
    key: String,
    enabled: Boolean,
    sharedScope: SharedTransitionScope?,
    animScope: AnimatedVisibilityScope?
): Modifier {
    if (!enabled || sharedScope == null || animScope == null) return this
    return with(sharedScope) {
        this@sharedKeyElement.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animScope
        )
    }
}
