package com.chandyou.tunelyx.ui.screens.discover

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.chandyou.tunelyx.audio.AudioPreviewEngine
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.formatDuration
import com.chandyou.tunelyx.ui.animations.MorphPlayPauseButton
import com.chandyou.tunelyx.ui.animations.MusicInteractionPalette
import com.chandyou.tunelyx.ui.theme.ArtworkAmbientHelper
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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
    onOpenDetails: () -> Unit = {},
    onShare: () -> Unit = {}
) {
    val colors = TunelyxTheme.colors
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

    val infoOverlayAlpha by animateFloatAsState(
        targetValue = if (showSongInfo && isFront) 0.78f else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "infoOverlayAlpha"
    )

    val ambientCardBorder = if (isFront) {
        ambientColor.copy(alpha = if (colors.isDark) 0.28f else 0.18f)
    } else {
        colors.borderSubtle
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .sharedKeyBounds("card_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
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
        if (cardColorOverlay != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(cardColorOverlay)
            )
        }

        if (isImmersive) {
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
                            modifier = Modifier.fillMaxSize()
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
                    val hasPlayableLyrics = remember(currentLyrics, track.id, track.durationSeconds) {
                        val lyr = currentLyrics?.takeIf { it.trackId == track.id && it.isAvailable }
                        lyr?.playableWindowLines(track.durationSeconds, AudioPreviewEngine.MAX_PREVIEW_MS, track.provider)
                            ?.isNotEmpty() == true
                    }

                    this@Column.AnimatedVisibility(
                        visible = showSongInfo && isFront,
                        enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(190, easing = FastOutSlowInEasing)) { it / 8 },
                        exit = fadeOut(tween(130, easing = FastOutSlowInEasing)) +
                            slideOutVertically(tween(140, easing = FastOutSlowInEasing)) { it / 8 },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        if (hasPlayableLyrics) {
                            CardPlayableLyricsList(
                                track = track,
                                viewModel = viewModel,
                                activeColor = Color.White,
                                inactiveColor = Color.White,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = 38.dp, bottom = 6.dp)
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

                    if (isFront) {
                        CardTopActionsRow(
                            onShare = onShare,
                            onOpenDetails = onOpenDetails,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 12.dp, end = 12.dp)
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
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleLarge,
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
                            iconSizeDp = 18
                        )
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CardTagPill(text = track.genre.displayName, textColor = colors.textSecondary)
                        if (!track.language.isNullOrBlank()) {
                            CardTagPill(text = track.language, textColor = colors.textSecondary)
                        }
                    }

                    FrontCardLiveLyricLine(
                        track = track,
                        isFront = isFront,
                        viewModel = viewModel
                    )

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
                isFront = isFront,
                showSongInfo = showSongInfo,
                viewModel = viewModel,
                onAmbientExtracted = { sampledAmbientColor = it },
                onOpenDetails = onOpenDetails,
                onShare = onShare,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MinimalistVinylCardContent(
    track: Track,
    displayArtistLine: String,
    artworkRequest: ImageRequest?,
    isFront: Boolean,
    showSongInfo: Boolean,
    viewModel: DiscoverViewModel,
    onAmbientExtracted: (Color) -> Unit,
    onOpenDetails: () -> Unit,
    onShare: () -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?
) {
    val colors = TunelyxTheme.colors
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val isPlaying by if (isFront) viewModel.audioEngine.isPlaying.collectAsState() else remember { mutableStateOf(false) }
    val isActivelySpinning = isPlaying && isFront

    // Preserves vinyl rotation cleanly when paused without wasting CPU/GPU on hidden infinite transitions
    var vinylAngle by remember(track.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(track.id, isActivelySpinning) {
        if (!isActivelySpinning) return@LaunchedEffect
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    val deltaSec = (nanos - lastNanos) / 1_000_000_000f
                    vinylAngle = (vinylAngle + deltaSec * 48f) % 360f
                }
                lastNanos = nanos
            }
        }
    }

    val tonearmAngle by animateFloatAsState(
        targetValue = if (isActivelySpinning) 0f else -26f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow),
        label = "tonearmAngle"
    )
    val vinylOffset by animateDpAsState(
        targetValue = if (isActivelySpinning) 54.dp else 24.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "vinylOffset"
    )

    val labelThumbRequest = remember(track.id, track.artworkUrl, context) {
        track.artworkUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(128)
                .crossfade(false)
                .build()
        }
    }

    val currentLyrics by if (isFront) viewModel.currentTrackLyrics.collectAsState() else remember { mutableStateOf(null) }
    val hasPlayableLyrics = remember(currentLyrics, track.id, track.durationSeconds) {
        val lyr = currentLyrics?.takeIf { it.trackId == track.id && it.isAvailable }
        lyr?.playableWindowLines(track.durationSeconds, AudioPreviewEngine.MAX_PREVIEW_MS, track.provider)
            ?.isNotEmpty() == true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isFront) {
            CardTopActionsRow(
                onShare = onShare,
                onOpenDetails = onOpenDetails,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 14.dp, end = 14.dp)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(34.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = true),
                contentAlignment = Alignment.Center
            ) {
                if (isActivelySpinning) {
                    val rippleInf = rememberInfiniteTransition(label = "spindleRipple")
                    val rippleWave by rippleInf.animateFloat(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Restart),
                        label = "spindleWave"
                    )
                    Box(
                        modifier = Modifier
                            .offset(x = vinylOffset)
                            .size(150.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val maxRadius = size.width / 2f
                            val currentRadius = maxRadius * (0.35f + 0.65f * rippleWave)
                            val alpha = (1f - rippleWave).coerceIn(0f, 0.45f)
                            drawCircle(
                                color = colors.accentGreen.copy(alpha = alpha),
                                radius = currentRadius,
                                center = center,
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .offset(x = vinylOffset)
                        .size(154.dp)
                        .rotate(vinylAngle)
                        .clip(CircleShape)
                        .background(Color(0xFF0F0F13))
                        .border(1.dp, Color(0x33FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        listOf(26.dp.toPx(), 38.dp.toPx(), 50.dp.toPx(), 62.dp.toPx(), 70.dp.toPx()).forEach { r ->
                            drawCircle(
                                color = Color(0x18FFFFFF),
                                radius = r,
                                center = center,
                                style = Stroke(width = 0.8.dp.toPx())
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(track.coverGradient))
                            .border(1.dp, Color(0x40FFFFFF), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (labelThumbRequest != null) {
                            AsyncImage(
                                model = labelThumbRequest,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFDDDDDD))
                                .border(1.dp, Color(0xFF555555), CircleShape)
                        )
                    }
                }

                val sleeveScale by animateFloatAsState(
                    targetValue = if (isActivelySpinning) 1.02f else 1.0f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                    label = "sleeveScale"
                )
                Box(
                    modifier = Modifier
                        .scale(sleeveScale)
                        .size(160.dp)
                        .sharedKeyElement("art_${track.id}", isFront, sharedTransitionScope, animatedVisibilityScope)
                        .shadow(elevation = 14.dp, shape = RoundedCornerShape(22.dp), spotColor = Color(0x40000000))
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(track.coverGradient))
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp)),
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
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(8.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, Color(0x33000000))
                                )
                            )
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 12.dp)
                        .size(width = 64.dp, height = 120.dp)
                        .graphicsLayer {
                            rotationZ = tonearmAngle
                            transformOrigin = TransformOrigin(0.85f, 0.15f)
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val pivot = Offset(size.width * 0.85f, size.height * 0.15f)
                        val head = Offset(size.width * 0.25f, size.height * 0.88f)
                        drawCircle(color = Color(0xFFCCCCCC), radius = 7.dp.toPx(), center = pivot)
                        drawCircle(color = Color(0xFF666666), radius = 4.dp.toPx(), center = pivot)
                        drawLine(
                            color = Color(0xFFDDDDDD),
                            start = pivot,
                            end = head,
                            strokeWidth = 2.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawRoundRect(
                            color = Color(0xFF222222),
                            topLeft = Offset(head.x - 5.dp.toPx(), head.y - 4.dp.toPx()),
                            size = Size(10.dp.toPx(), 14.dp.toPx()),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        )
                    }
                }

                this@Column.AnimatedVisibility(
                    visible = showSongInfo && isFront && hasPlayableLyrics,
                    enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(140, easing = FastOutSlowInEasing)),
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.bgSurfaceElevated.copy(alpha = 0.94f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    CardPlayableLyricsList(
                        track = track,
                        viewModel = viewModel,
                        activeColor = colors.textPrimary,
                        inactiveColor = colors.textSecondary,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatedVisibility(
                    visible = showSongInfo && isFront && !hasPlayableLyrics,
                    enter = fadeIn(tween(170, easing = FastOutSlowInEasing)) + expandVertically(tween(170, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(130, easing = FastOutSlowInEasing)) + shrinkVertically(tween(140, easing = FastOutSlowInEasing))
                ) {
                    CardLinerDetails(
                        track = track,
                        audioEngine = viewModel.audioEngine,
                        accentColor = colors.accentGreen,
                        textColor = colors.textSecondary,
                        mutedColor = colors.textTertiary,
                        dividerColor = colors.borderSubtle,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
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
                        iconSizeDp = 16
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CardTagPill(text = track.genre.displayName, textColor = colors.textPrimary)
                    if (!track.language.isNullOrBlank()) {
                        CardTagPill(text = track.language, textColor = colors.textSecondary)
                    }
                }

                FrontCardLiveLyricLine(
                    track = track,
                    isFront = isFront,
                    viewModel = viewModel
                )

                FrontCardAudioScrubber(
                    track = track,
                    isFront = isFront,
                    audioEngine = viewModel.audioEngine
                )
            }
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

@Composable
private fun FrontCardLiveLyricLine(
    track: Track,
    isFront: Boolean,
    viewModel: DiscoverViewModel
) {
    if (!isFront) return
    val colors = TunelyxTheme.colors
    val lyrics by viewModel.currentTrackLyrics.collectAsState()
    val positionMs by viewModel.audioEngine.currentPositionMs.collectAsState()

    val validLyrics = lyrics?.takeIf {
        it.trackId == track.id &&
            it.isSynced &&
            track.provider != MusicProvider.ITUNES
    } ?: return
    val playableLines = remember(validLyrics, track.durationSeconds, track.provider) {
        validLyrics.playableWindowLines(
            trackDurationSeconds = track.durationSeconds,
            windowEndMs = AudioPreviewEngine.MAX_PREVIEW_MS,
            provider = track.provider
        )
    }
    if (playableLines.isEmpty()) return

    val activeIdx = validLyrics.activeLineIndex(positionMs, playableLines)
    val currentText = playableLines.getOrNull(activeIdx)?.text ?: return

    AnimatedContent(
        targetState = currentText,
        transitionSpec = {
            (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 })
                .togetherWith(fadeOut(tween(130)) + slideOutVertically(tween(130)) { -it / 3 })
        },
        label = "frontLyricLine",
        modifier = Modifier.fillMaxWidth()
    ) { lineText ->
        Text(
            text = lineText,
            style = MaterialTheme.typography.bodySmall,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.accentGreen,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun CardPlayableLyricsList(
    track: Track,
    viewModel: DiscoverViewModel,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier
) {
    val lyrics by viewModel.currentTrackLyrics.collectAsState()
    val positionMs by viewModel.audioEngine.currentPositionMs.collectAsState()
    val listState = rememberLazyListState()

    val validLyrics = lyrics?.takeIf { it.trackId == track.id && it.isAvailable } ?: return
    val playableLines = remember(validLyrics, track.durationSeconds, track.provider) {
        validLyrics.playableWindowLines(
            trackDurationSeconds = track.durationSeconds,
            windowEndMs = AudioPreviewEngine.MAX_PREVIEW_MS,
            provider = track.provider
        )
    }
    if (playableLines.isEmpty()) return

    val isAlignedSync = validLyrics.isSynced && track.provider != MusicProvider.ITUNES
    val activeIdx = if (isAlignedSync) validLyrics.activeLineIndex(positionMs, playableLines) else -1

    LaunchedEffect(activeIdx) {
        if (isAlignedSync && activeIdx >= 0 && activeIdx < playableLines.size) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 28.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        itemsIndexed(playableLines) { idx, line ->
            val distance = if (activeIdx >= 0) kotlin.math.abs(idx - activeIdx) else -1
            val isActive = isAlignedSync && idx == activeIdx
            val targetColor = when {
                !isAlignedSync -> activeColor.copy(alpha = 0.90f)
                isActive -> activeColor
                distance == 1 -> inactiveColor.copy(alpha = 0.42f)
                else -> inactiveColor.copy(alpha = 0.22f)
            }
            val animatedColor by animateColorAsState(
                targetValue = targetColor,
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                label = "lyricSpotlightColor"
            )
            val animatedScale by animateFloatAsState(
                targetValue = if (!isAlignedSync || isActive) 1.0f else 0.94f,
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                label = "lyricSpotlightScale"
            )

            Text(
                text = line.text,
                style = MaterialTheme.typography.titleMedium,
                fontSize = when {
                    isActive -> 22.sp
                    isAlignedSync -> 17.sp
                    else -> 18.sp
                },
                lineHeight = when {
                    isActive -> 29.sp
                    isAlignedSync -> 24.sp
                    else -> 26.sp
                },
                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = animatedColor,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = animatedScale
                        scaleY = animatedScale
                    }
            )
        }
    }
}

@Composable
private fun FrontCardPlayPauseButton(
    isFront: Boolean,
    audioEngine: AudioPreviewEngine,
    sizeDp: Int,
    iconSizeDp: Int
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
            onToggle = { if (isFront) audioEngine.togglePlayPause() },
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
private fun SeekablePreviewProgressBar(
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
    textColor: Color
) {
    val colors = TunelyxTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (colors.isDark) Color(0x14FFFFFF) else colors.bgSurface)
            .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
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
