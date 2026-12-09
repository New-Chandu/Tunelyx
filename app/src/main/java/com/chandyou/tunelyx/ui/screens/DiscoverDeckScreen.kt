package com.chandyou.tunelyx.ui.screens

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.imageLoader
import coil.request.ImageRequest
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.ui.animations.AlertToLoadingStateIcon
import com.chandyou.tunelyx.ui.animations.FluidRefreshButton
import com.chandyou.tunelyx.ui.animations.MusicInteractionPalette
import com.chandyou.tunelyx.ui.components.LocalTunelyxWindowSpec
import com.chandyou.tunelyx.ui.screens.discover.CardItem
import com.chandyou.tunelyx.ui.screens.discover.DiscoverGenreSelectorColumn
import com.chandyou.tunelyx.ui.screens.discover.DiscoverGenreSelectorRow
import com.chandyou.tunelyx.ui.screens.discover.DiscoverSearchPanel
import com.chandyou.tunelyx.ui.screens.discover.SongSharePopupDialog
import com.chandyou.tunelyx.ui.screens.discover.SwipeableFrontCard
import com.chandyou.tunelyx.ui.screens.discover.TrackDetailsCardOverlay
import com.chandyou.tunelyx.ui.theme.TunelyxIcons
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import com.chandyou.tunelyx.viewmodel.TunelyxHapticStyle
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun DiscoverDeckScreen(
    viewModel: DiscoverViewModel,
    modifier: Modifier = Modifier,
    landscapeSharedScope: androidx.compose.animation.SharedTransitionScope? = null,
    landscapeAnimatedScope: androidx.compose.animation.AnimatedVisibilityScope? = null
) {
    val colors = TunelyxTheme.colors
    val view = LocalView.current
    val context = LocalContext.current
    val activeDeck by viewModel.activeDeck.collectAsState()
    val currentIndex by viewModel.currentIndex.collectAsState()
    val currentTrack = activeDeck.getOrNull(currentIndex)
    val nextTrack = activeDeck.getOrNull(currentIndex + 1)
    val thirdTrack = activeDeck.getOrNull(currentIndex + 2)
    val isImmersive by viewModel.isImmersiveMode.collectAsState()
    val availableGenres by viewModel.availableDiscoverGenres.collectAsState()
    val selectedDiscoverGenre by viewModel.selectedDiscoverGenre.collectAsState()
    val activeArtistSeed by viewModel.activeArtistSeed.collectAsState()
    val deckGeneration by viewModel.deckGeneration.collectAsState()
    val isLoadingDeck by viewModel.isLoadingDeck.collectAsState()
    val apiErrorMessage by viewModel.apiErrorMessage.collectAsState()
    val vmNetworkWarning by viewModel.networkWarning.collectAsState()
    val audioNetworkWarning by viewModel.audioEngine.networkWarning.collectAsState()
    val activeWarning = vmNetworkWarning ?: audioNetworkWarning
    val streamingError by viewModel.audioEngine.streamingError.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()
    val isImmersiveDockEnabled by viewModel.isImmersiveDockEnabled.collectAsState()
    val pendingProgrammaticSwipe by viewModel.pendingProgrammaticSwipe.collectAsState()
    val activeProvider by viewModel.musicProvider.collectAsState()
    val shouldAnimateDeckEntrance by viewModel.shouldAnimateDeckEntrance.collectAsState()
    val searchState by viewModel.discoverSearch.collectAsState()
    val playingTrack by viewModel.audioEngine.currentTrack.collectAsState()
    val isPlaying by viewModel.audioEngine.isPlaying.collectAsState()
    val isHapticEnabled by viewModel.isHapticEnabled.collectAsState()
    val windowSpec = LocalTunelyxWindowSpec.current

    // Pre-cache artwork in Coil memory immediately for visible stacked cards
    LaunchedEffect(currentTrack?.id, nextTrack?.id, thirdTrack?.id) {
        listOfNotNull(currentTrack, nextTrack, thirdTrack).forEach { trackItem ->
            trackItem.artworkUrl?.let { url ->
                val req = ImageRequest.Builder(context)
                    .data(url)
                    .size(640)
                    .allowHardware(false)
                    .build()
                context.imageLoader.enqueue(req)
            }
        }
    }

    var programmaticSwipeDirection by remember { mutableStateOf<SwipeDirection?>(null) }
    var showTrackDetailsSheet by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(pendingProgrammaticSwipe) {
        val requested = pendingProgrammaticSwipe ?: return@LaunchedEffect
        viewModel.consumeProgrammaticSwipe()
        if (showTrackDetailsSheet) {
            showTrackDetailsSheet = false
            programmaticSwipeDirection = null
            viewModel.onSwipe(requested)
        } else {
            programmaticSwipeDirection = requested
        }
    }

    var songToShare by remember { mutableStateOf<Track?>(null) }

    BackHandler(enabled = searchState.isOpen) {
        viewModel.closeDiscoverSearch()
    }
    BackHandler(enabled = !searchState.isOpen && showTrackDetailsSheet && currentTrack != null) {
        showTrackDetailsSheet = false
    }

    SharedTransitionLayout(modifier = modifier.fillMaxSize()) {
        val sharedScope = this

        val centerStage: @Composable (Modifier) -> Unit = { stageModifier ->
            AnimatedContent(
                targetState = searchState.isOpen,
                transitionSpec = {
                    (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(240, easing = FastOutSlowInEasing)) { -it / 10 } +
                        scaleIn(initialScale = 0.96f, animationSpec = tween(220)))
                        .togetherWith(
                            fadeOut(tween(170, easing = FastOutSlowInEasing)) +
                                slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { -it / 12 } +
                                scaleOut(targetScale = 0.97f, animationSpec = tween(170))
                        )
                },
                label = "SearchPanelTransition",
                modifier = stageModifier
            ) { isSearchOpen ->
                if (isSearchOpen) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        DiscoverSearchPanel(
                            state = searchState,
                            playingTrackId = playingTrack?.id,
                            isPlaying = isPlaying,
                            onQueryChange = { viewModel.updateDiscoverSearchQuery(it) },
                            onSearch = { viewModel.executeDiscoverSearch() },
                            onPreviewGroup = { viewModel.previewSearchGroup(it) },
                            onPlayOnDeck = { viewModel.playSearchTrackOnDeck(it) },
                            onSeedRadio = { viewModel.seedDiscoverFromTrack(it.primaryTrack) },
                            onClose = { viewModel.closeDiscoverSearch() },
                            modifier = Modifier
                                .widthIn(max = if (windowSpec.useSideChrome) 820.dp else Dp.Unspecified)
                                .fillMaxSize()
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (!windowSpec.useSideChrome) {
                            Spacer(modifier = Modifier.height(if (isImmersiveDockEnabled) 22.dp else 4.dp))
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (windowSpec.useSideChrome) {
                                        if (windowSpec.isCompactHeight) 10.dp else 22.dp
                                    } else 20.dp
                                )
                                .padding(
                                    bottom = if (windowSpec.useSideChrome && windowSpec.isCompactHeight) 4.dp else 12.dp,
                                    top = if (windowSpec.useSideChrome && windowSpec.isCompactHeight) 2.dp else 0.dp
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val stageWidthCap = if (!windowSpec.useSideChrome) {
                                Dp.Unspecified
                            } else if (showTrackDetailsSheet) {
                                if (windowSpec.isWideWindow) 640.dp else 540.dp
                            } else if (windowSpec.isCompactHeight) {
                                490.dp
                            } else {
                                windowSpec.maxCardWidth
                            }
                            val stageHeightCap = if (windowSpec.useSideChrome && !windowSpec.isCompactHeight) {
                                600.dp
                            } else {
                                Dp.Unspecified
                            }

                            Box(
                                modifier = Modifier
                                    .let { mod ->
                                        if (stageWidthCap != Dp.Unspecified) mod.widthIn(max = stageWidthCap) else mod
                                    }
                                    .let { mod ->
                                        if (stageHeightCap != Dp.Unspecified) mod.heightIn(max = stageHeightCap) else mod
                                    }
                                    .fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                val showDeckCards = currentTrack != null
                                AnimatedContent(
                                    targetState = showDeckCards,
                                    transitionSpec = {
                                        (fadeIn(tween(240, easing = FastOutSlowInEasing)) + scaleIn(initialScale = 0.96f, animationSpec = tween(240)))
                                            .togetherWith(fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(180)))
                                    },
                                    label = "DeckOrStatusTransition",
                                    modifier = Modifier.fillMaxSize()
                                ) { hasCards ->
                                    if (hasCards && currentTrack != null) {
                                        AnimatedContent(
                                            targetState = showTrackDetailsSheet,
                                            transitionSpec = {
                                                (fadeIn(spring(dampingRatio = 0.86f, stiffness = 400f)) +
                                                    scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = 0.84f, stiffness = 400f)))
                                                    .togetherWith(
                                                        fadeOut(spring(dampingRatio = 0.90f, stiffness = 460f)) +
                                                            scaleOut(targetScale = 0.96f, animationSpec = spring(dampingRatio = 0.90f, stiffness = 460f))
                                                    )
                                            },
                                            label = "TrackDetailsTransition",
                                            modifier = Modifier.fillMaxSize()
                                        ) { isShowingDetails ->
                                            val detailsAnimScope = this
                                            if (isShowingDetails) {
                                                TrackDetailsCardOverlay(
                                                    track = currentTrack,
                                                    viewModel = viewModel,
                                                    onDismiss = { showTrackDetailsSheet = false },
                                                    sharedTransitionScope = sharedScope,
                                                    animatedVisibilityScope = detailsAnimScope,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                DeckStackStage(
                                                    currentTrack = currentTrack,
                                                    nextTrack = nextTrack,
                                                    thirdTrack = thirdTrack,
                                                    currentIndex = currentIndex,
                                                    isImmersive = isImmersive,
                                                    shouldAnimateDeckEntrance = shouldAnimateDeckEntrance,
                                                    deckGeneration = deckGeneration,
                                                    programmaticSwipeDirection = programmaticSwipeDirection,
                                                    dragIntensityFlow = viewModel.deckDragIntensity,
                                                    viewModel = viewModel,
                                                    view = view,
                                                    sharedScope = sharedScope,
                                                    animatedVisibilityScope = detailsAnimScope,
                                                    landscapeSharedScope = landscapeSharedScope,
                                                    landscapeAnimatedScope = landscapeAnimatedScope,
                                                    onProgrammaticSwipeHandled = { programmaticSwipeDirection = null },
                                                    onOpenTrackDetails = { showTrackDetailsSheet = true },
                                                    onShareTrack = { songToShare = currentTrack }
                                                )
                                            }
                                        }
                                    } else {
                                        val statusIsLoading = isLoadingDeck
                                        val statusTitle: String
                                        val statusColor: Color
                                        val statusMessage: String
                                        val retryHandler: (() -> Unit)?
                                        if (statusIsLoading) {
                                            statusMessage = when {
                                                !isOnline -> "Waiting for connection..."
                                                activeWarning != null && activeWarning.contains("slow", ignoreCase = true) ->
                                                    "Slow connection, loading songs..."
                                                activeArtistSeed != null ->
                                                    "Searching songs by $activeArtistSeed..."
                                                selectedDiscoverGenre != null ->
                                                    "Searching ${selectedDiscoverGenre!!.displayName} songs..."
                                                else ->
                                                    "Loading songs from ${activeProvider.displayName}..."
                                            }
                                            statusTitle = activeArtistSeed ?: selectedDiscoverGenre?.displayName ?: "Discover"
                                            statusColor = colors.accentGreen
                                            retryHandler = null
                                        } else if (apiErrorMessage != null) {
                                            val errTitle = parseStatusCardMessage(apiErrorMessage)
                                            statusTitle = errTitle
                                            statusColor = if (errTitle.contains("rate limit", ignoreCase = true) ||
                                                errTitle.contains("slow", ignoreCase = true) ||
                                                errTitle.contains("offline", ignoreCase = true)
                                            ) {
                                                colors.skipAmber
                                            } else {
                                                colors.accentRed
                                            }
                                            statusMessage = errTitle
                                            retryHandler = { viewModel.rebuildDeck() }
                                        } else {
                                            statusTitle = "No songs ready"
                                            statusColor = colors.skipAmber
                                            statusMessage = "No songs ready"
                                            retryHandler = { viewModel.rebuildDeck() }
                                        }

                                        DiscoverStatusCard(
                                            isLoading = statusIsLoading,
                                            title = statusTitle,
                                            accentColor = statusColor,
                                            onRetry = retryHandler,
                                            statusText = statusMessage
                                        )
                                    }
                                }

                                // Floating status overlay anchored inside the deck container so appearing/dismissing
                                // never resizes or shifts the song card underneath
                                val floatingAlert: Triple<String, ImageVector, Pair<Color, (() -> Unit)?>>? = when {
                                    currentTrack == null -> null
                                    !isOnline -> Triple(
                                        "Offline — waiting for connection",
                                        TunelyxIcons.WifiOff,
                                        colors.skipAmber to null
                                    )
                                    apiErrorMessage != null -> Triple(
                                        apiErrorMessage!!,
                                        TunelyxIcons.Warning,
                                        colors.accentRed to { viewModel.dismissApiError() }
                                    )
                                    streamingError != null -> Triple(
                                        streamingError!!,
                                        TunelyxIcons.Warning,
                                        colors.accentRed to { viewModel.audioEngine.clearStreamingError() }
                                    )
                                    activeWarning != null -> Triple(
                                        activeWarning,
                                        TunelyxIcons.Warning,
                                        colors.skipAmber to {
                                            viewModel.dismissNetworkWarning()
                                            viewModel.audioEngine.clearNetworkWarning()
                                        }
                                    )
                                    else -> null
                                }

                                var lastFloatingAlert by remember { mutableStateOf(floatingAlert) }
                                if (floatingAlert != null) {
                                    lastFloatingAlert = floatingAlert
                                }

                                androidx.compose.animation.AnimatedVisibility(
                                    visible = floatingAlert != null && !showTrackDetailsSheet,
                                    enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                                        slideInVertically(tween(220, easing = FastOutSlowInEasing)) { -it / 2 },
                                    exit = fadeOut(tween(150, easing = FastOutSlowInEasing)) +
                                        slideOutVertically(tween(170, easing = FastOutSlowInEasing)) { -it / 2 },
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .zIndex(4f)
                                        .padding(top = 10.dp, start = 12.dp, end = 12.dp)
                                ) {
                                    val rendered = floatingAlert ?: lastFloatingAlert
                                    if (rendered != null) {
                                        StatusBanner(
                                            message = rendered.first,
                                            icon = rendered.second,
                                            accentColor = rendered.third.first,
                                            onDismiss = rendered.third.second
                                        )
                                    }
                                }
                            }
                        }

                        if (!windowSpec.useSideChrome) {
                            Spacer(modifier = Modifier.height(22.dp))
                        }
                    }
                }
            }
        }

        if (windowSpec.useSideChrome) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(end = windowSpec.rightRailWidth + 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DiscoverGenreSelectorColumn(
                    genres = availableGenres,
                    selectedGenre = selectedDiscoverGenre,
                    activeArtistSeed = activeArtistSeed,
                    isSearchOpen = searchState.isOpen,
                    isPlaying = isPlaying,
                    isHapticEnabled = isHapticEnabled,
                    onGenreSelected = { genre ->
                        viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                        viewModel.closeDiscoverSearch()
                        viewModel.selectDiscoverGenre(genre)
                    },
                    onOpenSearch = {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        if (searchState.isOpen) {
                            viewModel.closeDiscoverSearch()
                        } else {
                            viewModel.openDiscoverSearch()
                        }
                    },
                    onClearRadioSeed = { viewModel.clearArtistRadioSeed() },
                    modifier = Modifier
                        .width(windowSpec.leftRailWidth)
                        .fillMaxHeight()
                )

                centerStage(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .let { mod ->
                        if (isImmersiveDockEnabled) {
                            mod.navigationBarsPadding().padding(bottom = 146.dp)
                        } else {
                            mod.navigationBarsPadding().padding(bottom = 138.dp)
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DiscoverGenreSelectorRow(
                    genres = availableGenres,
                    selectedGenre = selectedDiscoverGenre,
                    isSearchOpen = searchState.isOpen,
                    isPlaying = isPlaying,
                    isHapticEnabled = isHapticEnabled,
                    onGenreSelected = { genre ->
                        viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                        viewModel.closeDiscoverSearch()
                        viewModel.selectDiscoverGenre(genre)
                    },
                    onOpenSearch = {
                        viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                        viewModel.openDiscoverSearch()
                    }
                )

                if (activeArtistSeed != null) {
                    Row(
                        modifier = Modifier
                            .padding(bottom = 4.dp)
                            .clip(CircleShape)
                            .background(colors.accentGreenGlow)
                            .border(1.dp, colors.accentGreen, CircleShape)
                            .clickable { viewModel.clearArtistRadioSeed() }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = TunelyxIcons.Radio,
                            contentDescription = null,
                            tint = colors.accentGreen,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Radio: $activeArtistSeed",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Icon(
                            imageVector = TunelyxIcons.Close,
                            contentDescription = "Exit Radio",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                centerStage(Modifier.weight(1f))
            }
        }
    }

    songToShare?.let { track ->
        val preferredAppPackage by viewModel.preferredExternalPlayerPackage.collectAsState()
        SongSharePopupDialog(
            track = track,
            onDismiss = { songToShare = null },
            preferredExternalPlayerPackage = preferredAppPackage,
            onSetPreferredExternalPlayer = { pkg -> viewModel.setPreferredExternalPlayerPackage(pkg) }
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DeckStackStage(
    currentTrack: Track,
    nextTrack: Track?,
    thirdTrack: Track?,
    currentIndex: Int,
    isImmersive: Boolean,
    shouldAnimateDeckEntrance: Boolean,
    deckGeneration: Long,
    programmaticSwipeDirection: SwipeDirection?,
    dragIntensityFlow: StateFlow<Float>,
    viewModel: DiscoverViewModel,
    view: View,
    sharedScope: androidx.compose.animation.SharedTransitionScope,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope,
    landscapeSharedScope: androidx.compose.animation.SharedTransitionScope? = null,
    landscapeAnimatedScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    onProgrammaticSwipeHandled: () -> Unit,
    onOpenTrackDetails: () -> Unit,
    onShareTrack: () -> Unit
) {
    // Scope 120Hz drag intensity reads strictly inside the card stack stage
    val dragIntensity by dragIntensityFlow.collectAsState()
    val deckTransitionSpec = spring<Float>(dampingRatio = 0.94f, stiffness = Spring.StiffnessMedium)
    val deckDpTransitionSpec = spring<Dp>(dampingRatio = 0.94f, stiffness = Spring.StiffnessMedium)

    val middleScale by animateFloatAsState(
        targetValue = 0.96f + (0.04f * dragIntensity),
        animationSpec = deckTransitionSpec,
        label = "middleScale"
    )
    val middleOffset by animateDpAsState(
        targetValue = (20f * (1f - dragIntensity)).dp,
        animationSpec = deckDpTransitionSpec,
        label = "middleOffset"
    )
    val middleRotation by animateFloatAsState(
        targetValue = -3.8f * (1f - dragIntensity),
        animationSpec = deckTransitionSpec,
        label = "middleRotation"
    )

    val backScale by animateFloatAsState(
        targetValue = 0.92f + (0.04f * dragIntensity),
        animationSpec = deckTransitionSpec,
        label = "backScale"
    )
    val backOffset by animateDpAsState(
        targetValue = (38f - (18f * dragIntensity)).dp,
        animationSpec = deckDpTransitionSpec,
        label = "backOffset"
    )
    val backRotation by animateFloatAsState(
        targetValue = 4.6f - (8.4f * dragIntensity),
        animationSpec = deckTransitionSpec,
        label = "backRotation"
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        thirdTrack?.let {
            CardItem(
                track = it,
                isImmersive = isImmersive,
                viewModel = viewModel,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(backScale)
                    .offset(y = backOffset)
                    .rotate(backRotation),
                isFront = false
            )
        }

        nextTrack?.let {
            CardItem(
                track = it,
                isImmersive = isImmersive,
                viewModel = viewModel,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(middleScale)
                    .offset(y = middleOffset)
                    .rotate(middleRotation),
                isFront = false
            )
        }

        key(currentTrack.id) {
            SwipeableFrontCard(
                track = currentTrack,
                isImmersive = isImmersive,
                viewModel = viewModel,
                animateOnAppear = (currentIndex == 0 && shouldAnimateDeckEntrance),
                deckGeneration = deckGeneration,
                programmaticSwipe = programmaticSwipeDirection,
                onProgrammaticSwipeHandled = onProgrammaticSwipeHandled,
                sharedTransitionScope = sharedScope,
                animatedVisibilityScope = animatedVisibilityScope,
                landscapeSharedScope = landscapeSharedScope,
                landscapeAnimatedScope = landscapeAnimatedScope,
                onDragUpdate = { dir, intensity ->
                    viewModel.updateDeckDragFeedback(dir, intensity)
                },
                onSwipeComplete = { dir, isProgrammatic ->
                    onProgrammaticSwipeHandled()
                    if (!isProgrammatic) {
                        val hapticStyle = when (dir) {
                            SwipeDirection.LIKE -> TunelyxHapticStyle.CONFIRM
                            SwipeDirection.DISLIKE -> TunelyxHapticStyle.REJECT
                            SwipeDirection.BOOKMARK_INAPP, SwipeDirection.SKIP_NEUTRAL -> TunelyxHapticStyle.CLICK
                        }
                        viewModel.performHaptic(view, hapticStyle)
                    }
                    viewModel.onSwipe(dir)
                    viewModel.updateDeckDragFeedback(null, 0f)
                },
                onOpenTrackDetails = onOpenTrackDetails,
                onShareTrack = onShareTrack
            )
        }
    }
}

@Composable
private fun StatusBanner(
    message: String,
    icon: ImageVector,
    accentColor: Color,
    onDismiss: (() -> Unit)?
) {
    val colors = TunelyxTheme.colors
    Row(
        modifier = Modifier
            .shadow(
                elevation = if (colors.isDark) 12.dp else 6.dp,
                shape = RoundedCornerShape(16.dp),
                spotColor = if (colors.isDark) Color.Black else Color(0x33000000)
            )
            .clip(RoundedCornerShape(16.dp))
            .background(colors.bgSurfaceElevated.copy(alpha = 0.96f))
            .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
            .padding(start = 12.dp, end = if (onDismiss != null) 6.dp else 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(13.dp)
            )
        }
        Text(
            text = message,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (onDismiss != null) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TunelyxIcons.Close,
                    contentDescription = "Dismiss",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

private fun parseStatusCardMessage(rawMessage: String?): String {
    val msg = rawMessage?.trim().orEmpty()
    if (msg.isEmpty()) return "Unable to load songs"
    return when {
        msg.contains("rate limit", ignoreCase = true) || msg.contains("cooling down", ignoreCase = true) ->
            "Rate limited"
        msg.contains("no internet", ignoreCase = true) || msg.contains("wi-fi", ignoreCase = true) || msg.contains("offline", ignoreCase = true) ->
            "Offline"
        msg.contains("timed out", ignoreCase = true) || msg.contains("not responding", ignoreCase = true) ->
            "Server not responding"
        msg.contains("slow", ignoreCase = true) ->
            "Slow internet"
        msg.contains("no fresh", ignoreCase = true) || msg.contains("no new", ignoreCase = true) ->
            "No new songs"
        msg.contains("internal", ignoreCase = true) ->
            "Catalog error"
        else -> "Unable to load songs"
    }
}

@Composable
private fun DiscoverStatusCard(
    isLoading: Boolean,
    title: String,
    accentColor: Color,
    onRetry: (() -> Unit)?,
    statusText: String = "",
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val animatedAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "statusCardAccent"
    )
    val travelFraction = if (isLoading) {
        val infiniteTransition = rememberInfiniteTransition(label = "statusCardProgress")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "loadingTravel"
        ).value
    } else 0f

    Box(
        modifier = modifier
            .fillMaxSize()
            .shadow(
                elevation = 14.dp,
                shape = RoundedCornerShape(26.dp),
                spotColor = if (colors.isDark) Color.Black else Color(0x33000000)
            )
            .clip(RoundedCornerShape(26.dp))
            .background(colors.bgSurfaceElevated)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(26.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                animatedAccent.copy(alpha = if (colors.isDark) 0.16f else 0.10f),
                                colors.cardBg
                            )
                        )
                    )
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.animateContentSize(animationSpec = tween(220)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isLoading && title == "Offline") {
                        Icon(
                            imageVector = TunelyxIcons.WifiOff,
                            contentDescription = title,
                            tint = animatedAccent,
                            modifier = Modifier.size(48.dp)
                        )
                    } else {
                        AlertToLoadingStateIcon(
                            isLoading = isLoading,
                            palette = MusicInteractionPalette(
                                active = animatedAccent,
                                inactive = animatedAccent,
                                ripple = animatedAccent.copy(alpha = 0.45f)
                            ),
                            touchSize = 68.dp,
                            iconSize = 44.dp,
                            contentDescription = if (isLoading) "Loading songs" else title
                        )
                    }
                    AnimatedVisibility(
                        visible = isLoading,
                        enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(150)) + shrinkVertically(tween(150))
                    ) {
                        Text(
                            text = statusText.ifBlank { "Retrieving song info..." },
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary.copy(alpha = 0.95f),
                            textAlign = TextAlign.Center
                        )
                    }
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
                        AnimatedContent(
                            targetState = title,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                            label = "statusCardTitle"
                        ) { targetTitle ->
                            Text(
                                text = targetTitle,
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = !isLoading && onRetry != null,
                        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.85f, animationSpec = tween(180)),
                        exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.85f, animationSpec = tween(130))
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (colors.isDark) Color(0x1EFFFFFF) else colors.bgSurface)
                                .border(0.8.dp, animatedAccent.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            FluidRefreshButton(
                                onRefresh = { onRetry?.invoke() },
                                isRefreshing = isLoading,
                                palette = MusicInteractionPalette(
                                    active = animatedAccent,
                                    inactive = animatedAccent,
                                    ripple = animatedAccent.copy(alpha = 0.45f)
                                ),
                                touchSize = 36.dp,
                                iconSize = 18.dp,
                                contentDescription = "Retry"
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = isLoading,
                    enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(if (colors.isDark) Color(0x28FFFFFF) else Color(0x1A000000))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = travelFraction.coerceIn(0f, 1f)
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .clip(CircleShape)
                                .background(animatedAccent)
                        )
                    }
                }
            }
        }
    }
}
