package com.chandyou.tunelyx

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.chandyou.tunelyx.model.HapticIntensity
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.ui.screens.discover.PlayingSongPopupOverlay
import com.chandyou.tunelyx.ui.animations.GearSettingsButton
import com.chandyou.tunelyx.ui.animations.LikePlayPauseMode
import com.chandyou.tunelyx.ui.animations.MorphLikePlayPauseButton
import com.chandyou.tunelyx.ui.animations.MusicInteractionPalette
import com.chandyou.tunelyx.ui.components.DiscoveryActionButtonRow
import com.chandyou.tunelyx.ui.components.FloatingBottomNav
import com.chandyou.tunelyx.ui.components.ImmersiveDock
import com.chandyou.tunelyx.ui.components.MainTab
import com.chandyou.tunelyx.ui.components.triggerControlHaptic
import com.chandyou.tunelyx.ui.screens.AboutScreen
import com.chandyou.tunelyx.ui.screens.AppearanceScreen
import com.chandyou.tunelyx.ui.screens.DiscordScreen
import com.chandyou.tunelyx.ui.screens.DiscoverDeckScreen
import com.chandyou.tunelyx.ui.screens.FilterListScreen
import com.chandyou.tunelyx.ui.screens.LibraryScreen
import com.chandyou.tunelyx.ui.screens.PlaybackScreen
import com.chandyou.tunelyx.ui.screens.PreferencesScreen
import com.chandyou.tunelyx.ui.screens.SettingsScreen
import com.chandyou.tunelyx.ui.screens.YouScreen
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.ActiveSubScreen
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import com.chandyou.tunelyx.viewmodel.TunelyxHapticStyle
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val viewModel: DiscoverViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val isDarkTheme by viewModel.isDarkTheme.collectAsState()
            val accentPreset by viewModel.accentPreset.collectAsState()

            TunelyxTheme(
                darkTheme = isDarkTheme,
                accentPreset = accentPreset
            ) {
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> viewModel.setDiscordForegroundActive(true)
                            Lifecycle.Event.ON_PAUSE -> viewModel.audioEngine.pause()
                            Lifecycle.Event.ON_STOP -> {
                                viewModel.audioEngine.pause()
                                viewModel.setDiscordForegroundActive(false)
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                val isFirstBootCompleted by viewModel.isFirstBootCompleted.collectAsState()
                val isEditingPreferences by viewModel.isEditingPreferences.collectAsState()
                val songLanguages by viewModel.songLanguages.collectAsState()
                val appLanguage by viewModel.appLanguage.collectAsState()
                val musicProvider by viewModel.musicProvider.collectAsState()
                val userName by viewModel.userName.collectAsState()

                if (isEditingPreferences) {
                    BackHandler {
                        viewModel.closePreferencesEditor()
                    }
                }

                AnimatedContent(
                    targetState = when {
                        !isFirstBootCompleted || isEditingPreferences -> "ONBOARDING"
                        else -> "MAIN"
                    },
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "bootNavigation"
                ) { screenState ->
                    when (screenState) {
                        "ONBOARDING" -> {
                            PreferencesScreen(
                                initialSongLanguages = songLanguages,
                                initialAppLanguage = appLanguage,
                                initialGenres = viewModel.prefs.selectedGenres,
                                initialMusicProvider = musicProvider,
                                initialUsername = userName,
                                onSaveUsername = { viewModel.setUserName(it) },
                                onComplete = { langs, appLang, genres, provider ->
                                    viewModel.completeOnboarding(langs, appLang, genres, provider)
                                },
                                onBack = if (isEditingPreferences) {
                                    { viewModel.closePreferencesEditor() }
                                } else null
                            )
                        }
                        else -> {
                            MainAppScaffold(viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainAppScaffold(viewModel: DiscoverViewModel) {
    val colors = TunelyxTheme.colors
    val view = LocalView.current
    var currentTab by remember { mutableStateOf(MainTab.DISCOVER) }
    val isPlaying by viewModel.audioEngine.isPlaying.collectAsState()
    val activeSubScreen by viewModel.activeSubScreen.collectAsState()
    val canUndoSwipe by viewModel.canUndoSwipe.collectAsState()
    val isHapticEnabled by viewModel.isHapticEnabled.collectAsState()
    val hapticIntensity by viewModel.hapticIntensity.collectAsState()
    val audioCacheUsageBytes by viewModel.audioCacheUsageBytes.collectAsState()
    val showBootGreeting by viewModel.showBootGreeting.collectAsState()
    val bootGreetingText by viewModel.bootGreetingText.collectAsState()
    val userName by viewModel.userName.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.triggerBootGreetingIfNeeded()
    }

    LaunchedEffect(currentTab) {
        viewModel.setDiscoverTabActive(currentTab == MainTab.DISCOVER)
    }

    LaunchedEffect(activeSubScreen) {
        if (activeSubScreen == ActiveSubScreen.SETTINGS) {
            viewModel.refreshAudioCacheUsage()
        }
    }

    val keepScreenAwake = currentTab == MainTab.DISCOVER && isPlaying
    DisposableEffect(keepScreenAwake) {
        view.keepScreenOn = keepScreenAwake
        onDispose {
            view.keepScreenOn = false
        }
    }

    val isImmersiveDockEnabled by viewModel.isImmersiveDockEnabled.collectAsState()
    val isDockShowLabelsEnabled by viewModel.isDockShowLabelsEnabled.collectAsState()
    val isAutoScrollEnabled by viewModel.isAutoAdvanceEnabled.collectAsState()
    val activeDeck by viewModel.activeDeck.collectAsState()
    val currentIndex by viewModel.currentIndex.collectAsState()
    val discoverTrack = activeDeck.getOrNull(currentIndex)
    val playingTrack by viewModel.audioEngine.currentTrack.collectAsState()
    val inAppSaved by viewModel.inAppSaved.collectAsState()
    val historyRecords by viewModel.history.collectAsState()
    val activeDockTrack = playingTrack ?: discoverTrack
    var showPlayingSongPopup by remember { mutableStateOf(false) }

    val navEasing = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    val showSettingsLayer = activeSubScreen != ActiveSubScreen.NONE
    val activeCategory = activeSubScreen.takeIf { it != ActiveSubScreen.NONE && it != ActiveSubScreen.SETTINGS }
    var retainedCategory by remember { mutableStateOf<ActiveSubScreen?>(null) }
    if (activeCategory != null) {
        retainedCategory = activeCategory
    }

    val settingsOffsetFraction = remember { Animatable(if (showSettingsLayer) 0f else 1f) }
    val categoryOffsetFraction = remember { Animatable(if (activeCategory != null) 0f else 1f) }
    var settingsLayerMounted by remember { mutableStateOf(showSettingsLayer) }
    var categoryLayerMounted by remember { mutableStateOf(activeCategory != null) }

    val homeParallaxFraction = if (settingsLayerMounted) {
        1f - settingsOffsetFraction.value.coerceIn(0f, 1f)
    } else 0f
    val settingsParallaxFraction = if (categoryLayerMounted) {
        1f - categoryOffsetFraction.value.coerceIn(0f, 1f)
    } else 0f

    LaunchedEffect(showSettingsLayer) {
        if (showSettingsLayer) {
            settingsLayerMounted = true
            settingsOffsetFraction.animateTo(0f, tween(durationMillis = 270, easing = navEasing))
        } else {
            settingsOffsetFraction.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
            settingsLayerMounted = false
        }
    }

    LaunchedEffect(activeCategory) {
        if (activeCategory != null) {
            categoryLayerMounted = true
            categoryOffsetFraction.animateTo(0f, tween(durationMillis = 260, easing = navEasing))
        } else {
            categoryOffsetFraction.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
            categoryLayerMounted = false
            retainedCategory = null
        }
    }

    PredictiveBackHandler(enabled = activeSubScreen != ActiveSubScreen.NONE) { progressFlow ->
        val isCategoryOnTop = activeCategory != null
        val targetAnimatable = if (isCategoryOnTop) categoryOffsetFraction else settingsOffsetFraction
        try {
            progressFlow.collect { backEvent ->
                targetAnimatable.snapTo((backEvent.progress * 0.44f).coerceIn(0f, 0.44f))
            }
            targetAnimatable.animateTo(1f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
            viewModel.closeSubScreen()
        } catch (_: CancellationException) {
            targetAnimatable.animateTo(0f, tween(durationMillis = 180, easing = navEasing))
        }
    }

    BackHandler(enabled = activeSubScreen == ActiveSubScreen.NONE && currentTab != MainTab.DISCOVER) {
        currentTab = MainTab.DISCOVER
        if (isImmersiveDockEnabled && discoverTrack != null && playingTrack?.id == discoverTrack.id) {
            if (!isPlaying) viewModel.audioEngine.resume()
        } else {
            viewModel.audioEngine.stop()
            discoverTrack?.let { viewModel.audioEngine.playTrack(it) }
        }
    }

    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        val rootSharedScope = this

        Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = -size.width * 0.22f * homeParallaxFraction
                },
            containerColor = colors.bgBase,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val headerState = if (currentTab == MainTab.DISCOVER && showBootGreeting && bootGreetingText.isNotBlank()) {
                            "GREETING:$bootGreetingText"
                        } else {
                            "TAB:${currentTab.name}"
                        }
                        AnimatedContent(
                            targetState = headerState,
                            transitionSpec = {
                                val greetingTransition = initialState.startsWith("GREETING:") || targetState.startsWith("GREETING:")
                                if (greetingTransition) {
                                    (slideInVertically(
                                        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                                        initialOffsetY = { -it / 2 }
                                    ) + fadeIn(tween(durationMillis = 420, easing = FastOutSlowInEasing))) togetherWith
                                        (slideOutVertically(
                                            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                                            targetOffsetY = { it / 2 }
                                        ) + fadeOut(tween(durationMillis = 280)))
                                } else {
                                    fadeIn(tween(durationMillis = 180)) togetherWith fadeOut(tween(durationMillis = 140))
                                }
                            },
                            label = "discoverHeaderTitle",
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) { stateKey ->
                            val isGreeting = stateKey.startsWith("GREETING:")
                            val titleText = if (isGreeting) {
                                stateKey.removePrefix("GREETING:")
                            } else {
                                when (currentTab) {
                                    MainTab.DISCOVER -> "Discover"
                                    MainTab.LIBRARY -> "Library"
                                    MainTab.YOU -> "You"
                                }
                            }
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.headlineMedium,
                                fontSize = if (isGreeting) 22.sp else MaterialTheme.typography.headlineMedium.fontSize,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        GearSettingsButton(
                            onClick = {
                                if (activeSubScreen == ActiveSubScreen.NONE) {
                                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                                    viewModel.openSettings()
                                }
                            },
                            touchSize = 32.dp,
                            iconSize = 20.dp,
                            palette = MusicInteractionPalette(
                                active = colors.textPrimary,
                                inactive = colors.textTertiary.copy(alpha = 0.85f),
                                ripple = colors.accentGreenGlow
                            )
                        )
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (currentTab) {
                            MainTab.DISCOVER -> DiscoverDeckScreen(viewModel = viewModel)
                            MainTab.LIBRARY -> LibraryScreen(viewModel = viewModel)
                            MainTab.YOU -> YouScreen(viewModel = viewModel)
                        }
                    }
                }

                if (isImmersiveDockEnabled) {
                    ImmersiveDock(
                        currentTab = currentTab,
                        onTabSelected = { newTab ->
                            if (newTab != currentTab) {
                                viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                            }
                            if (newTab == MainTab.DISCOVER) {
                                if (discoverTrack != null && playingTrack?.id == discoverTrack.id) {
                                    if (!isPlaying) viewModel.audioEngine.resume()
                                } else {
                                    viewModel.audioEngine.stop()
                                    viewModel.currentTrack?.let { cardTrack ->
                                        viewModel.audioEngine.playTrack(cardTrack)
                                    }
                                }
                            }
                            currentTab = newTab
                        },
                        activeTrack = activeDockTrack,
                        isPlaying = isPlaying,
                        hasActiveAudioSession = playingTrack != null,
                        activeDragDirectionFlow = viewModel.deckDragDirection,
                        dragIntensityFlow = viewModel.deckDragIntensity,
                        canUndo = canUndoSwipe,
                        isHapticEnabled = isHapticEnabled,
                        hapticIntensity = hapticIntensity,
                        sharedTransitionScope = rootSharedScope,
                        isPopupOpen = showPlayingSongPopup,
                        isAutoScrollEnabled = isAutoScrollEnabled,
                        onToggleAutoScroll = { viewModel.setAutoAdvanceEnabled(!isAutoScrollEnabled) },
                        onActionUndo = { viewModel.undoLastSwipe() },
                        onActionDislike = { viewModel.requestProgrammaticSwipe(SwipeDirection.DISLIKE) },
                        onActionSkip = { viewModel.requestProgrammaticSwipe(SwipeDirection.SKIP_NEUTRAL) },
                        onActionBookmark = { viewModel.requestProgrammaticSwipe(SwipeDirection.BOOKMARK_INAPP) },
                        onActionLike = { viewModel.requestProgrammaticSwipe(SwipeDirection.LIKE) },
                        onMiniPlayerTogglePlayPause = {
                            if (isPlaying) viewModel.audioEngine.pause() else viewModel.audioEngine.resume()
                        },
                        onMiniPlayerMetaClick = {
                            if (activeDockTrack != null) {
                                viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                                showPlayingSongPopup = true
                            }
                        },
                        showLabels = isDockShowLabelsEnabled,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                    )
                } else {
                    val shouldShowBarNav = if (currentTab == MainTab.DISCOVER) {
                        discoverTrack != null
                    } else {
                        activeDockTrack != null
                    }
                    val barNavBottomPadding by animateDpAsState(
                        targetValue = if (shouldShowBarNav) 6.dp else 0.dp,
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow),
                        label = "barNavBottomPadding"
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        BarNavigationControl(
                            currentTab = currentTab,
                            activeTrack = if (currentTab == MainTab.DISCOVER) discoverTrack else activeDockTrack,
                            isPlaying = isPlaying,
                            canUndo = canUndoSwipe,
                            dragDirectionFlow = viewModel.deckDragDirection,
                            dragIntensityFlow = viewModel.deckDragIntensity,
                            isHapticEnabled = isHapticEnabled,
                            hapticIntensity = hapticIntensity,
                            sharedTransitionScope = rootSharedScope,
                            isPopupOpen = showPlayingSongPopup,
                            isAutoScrollEnabled = isAutoScrollEnabled,
                            onToggleAutoScroll = { viewModel.setAutoAdvanceEnabled(!isAutoScrollEnabled) },
                            onActionUndo = { viewModel.undoLastSwipe() },
                            onActionDislike = { viewModel.requestProgrammaticSwipe(SwipeDirection.DISLIKE) },
                            onActionSkip = { viewModel.requestProgrammaticSwipe(SwipeDirection.SKIP_NEUTRAL) },
                            onActionBookmark = { viewModel.requestProgrammaticSwipe(SwipeDirection.BOOKMARK_INAPP) },
                            onActionLike = { viewModel.requestProgrammaticSwipe(SwipeDirection.LIKE) },
                            onMiniPlayerTogglePlayPause = {
                                if (isPlaying) viewModel.audioEngine.pause() else viewModel.audioEngine.resume()
                            },
                            onMiniPlayerMetaClick = {
                                val barTrack = if (currentTab == MainTab.DISCOVER) discoverTrack else activeDockTrack
                                if (barTrack != null) {
                                    viewModel.performHaptic(view, TunelyxHapticStyle.CLICK)
                                    showPlayingSongPopup = true
                                }
                            },
                            modifier = Modifier.padding(bottom = barNavBottomPadding)
                        )
                        FloatingBottomNav(
                            currentTab = currentTab,
                            showLabels = isDockShowLabelsEnabled,
                            onTabSelected = { newTab ->
                                if (newTab != currentTab) {
                                    viewModel.performHaptic(view, TunelyxHapticStyle.TICK)
                                }
                                if (newTab == MainTab.DISCOVER) {
                                    if (discoverTrack != null && playingTrack?.id != discoverTrack.id) {
                                        viewModel.audioEngine.stop()
                                        viewModel.currentTrack?.let { cardTrack ->
                                            viewModel.audioEngine.playTrack(cardTrack)
                                        }
                                    } else if (discoverTrack != null && playingTrack?.id == discoverTrack.id && !isPlaying) {
                                        viewModel.audioEngine.resume()
                                    }
                                }
                                currentTab = newTab
                            },
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                }
            }
        }

        val categoryParallaxOffset = if (categoryLayerMounted) settingsParallaxFraction else 0f
        if (settingsLayerMounted) {
            val sProgress = settingsOffsetFraction.value.coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (1f - sProgress) * 0.42f))
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = (size.width * sProgress) - (size.width * 0.25f * categoryParallaxOffset)
                    }
                    .background(colors.bgBase)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                SettingsScreen(
                    onBack = { viewModel.closeSubScreen() },
                    onNavigateToSubScreen = { screen -> viewModel.navigateToSubScreen(screen) },
                    onOpenPreferences = { viewModel.openPreferencesFromSettings() },
                    audioCacheUsageBytes = audioCacheUsageBytes,
                    onClearCache = {
                        viewModel.clearCacheOnly()
                        viewModel.closeAllSubScreens()
                    },
                    onResetHistory = {
                        viewModel.resetHistoryOnly()
                        viewModel.closeAllSubScreens()
                    },
                    onResetLiked = {
                        viewModel.resetLikedOnly()
                        viewModel.closeAllSubScreens()
                    },
                    onResetBookmarks = {
                        viewModel.resetBookmarksOnly()
                        viewModel.closeAllSubScreens()
                    },
                    onResetSkipped = {
                        viewModel.resetSkippedOnly()
                        viewModel.closeAllSubScreens()
                    },
                    onResetDisliked = {
                        viewModel.resetDislikedOnly()
                        viewModel.closeAllSubScreens()
                    },
                    onResetAllData = {
                        viewModel.resetAllData()
                        viewModel.closeAllSubScreens()
                    },
                    onExportBackupToWriter = { writer ->
                        viewModel.exportBackupToWriter(writer)
                    },
                    onImportFromText = { text, mode ->
                        viewModel.importFromText(text, mode)
                    }
                )
            }
        }

        val visibleCategory = activeCategory ?: retainedCategory
        if (categoryLayerMounted && visibleCategory != null) {
            val cProgress = categoryOffsetFraction.value.coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (1f - cProgress) * 0.35f))
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = size.width * cProgress
                    }
                    .background(colors.bgBase)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                when (visibleCategory) {
                    ActiveSubScreen.APPEARANCE -> AppearanceScreen(
                        viewModel = viewModel,
                        onBack = { viewModel.closeSubScreen() }
                    )
                    ActiveSubScreen.PLAYBACK -> PlaybackScreen(
                        viewModel = viewModel,
                        onBack = { viewModel.closeSubScreen() }
                    )
                    ActiveSubScreen.FILTER_LIST -> FilterListScreen(
                        viewModel = viewModel,
                        onBack = { viewModel.closeSubScreen() }
                    )
                    ActiveSubScreen.ABOUT -> AboutScreen(
                        viewModel = viewModel,
                        onBack = { viewModel.closeSubScreen() }
                    )
                    ActiveSubScreen.DISCORD -> DiscordScreen(
                        viewModel = viewModel,
                        onBack = { viewModel.closeSubScreen() }
                    )
                    ActiveSubScreen.SETTINGS, ActiveSubScreen.NONE -> Unit
                }
            }
        }

        val popupTrack = playingTrack ?: activeDockTrack
        val histAction = popupTrack?.let { historyRecords[it.id]?.action }
        val canRemoveFromPopup = popupTrack != null && (
            inAppSaved.any { it.id == popupTrack.id } ||
                histAction == SwipeDirection.LIKE ||
                histAction == SwipeDirection.BOOKMARK_INAPP ||
                histAction == SwipeDirection.SKIP_NEUTRAL ||
                histAction == SwipeDirection.DISLIKE
            )
        PlayingSongPopupOverlay(
            visible = showPlayingSongPopup && popupTrack != null,
            track = popupTrack,
            viewModel = viewModel,
            canRemoveFromLibrary = canRemoveFromPopup,
            sharedTransitionScope = rootSharedScope,
            onSeedRadio = { seedTrack ->
                showPlayingSongPopup = false
                viewModel.seedDiscoverFromTrack(seedTrack)
                currentTab = MainTab.DISCOVER
            },
            onRemoveFromLibrary = { targetTrack ->
                when (historyRecords[targetTrack.id]?.action) {
                    SwipeDirection.SKIP_NEUTRAL -> viewModel.rediscoverTrack(targetTrack.id)
                    SwipeDirection.DISLIKE -> viewModel.unbanTrack(targetTrack.id)
                    else -> viewModel.removeTrackFromLibrary(targetTrack)
                }
                showPlayingSongPopup = false
            },
            onDismiss = { showPlayingSongPopup = false }
        )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun BarNavigationControl(
    currentTab: MainTab,
    activeTrack: Track?,
    isPlaying: Boolean,
    canUndo: Boolean,
    dragDirectionFlow: StateFlow<SwipeDirection?>,
    dragIntensityFlow: StateFlow<Float>,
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
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val density = LocalDensity.current

    val isDiscover = currentTab == MainTab.DISCOVER
    val shouldShowBar = activeTrack != null

    val morphProgress by animateFloatAsState(
        targetValue = if (isDiscover) 0f else 1f,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
        label = "barNavMorphProgress"
    )

    AnimatedVisibility(
        visible = shouldShowBar,
        enter = fadeIn(spring()) + expandVertically(spring()),
        exit = fadeOut(tween(140)) + shrinkVertically(spring()),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        val barShape = RoundedCornerShape(18.dp)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .shadow(
                    elevation = if (colors.isDark) 18.dp else 10.dp,
                    shape = barShape,
                    ambientColor = if (colors.isDark) Color(0xA0000000) else Color(0x22000000),
                    spotColor = if (colors.isDark) Color(0xFF000000) else Color(0x38000000)
                )
                .clip(barShape)
                .background(colors.cardBg)
                .border(1.dp, colors.borderSubtle, barShape)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val outerAlpha = (1f - morphProgress * 2.2f).coerceIn(0f, 1f)
                val outerScale = 1f - 0.25f * (1f - outerAlpha)
                if (outerAlpha > 0.01f) {
                    BarDiscoverActionOverlay(
                        activeTrack = activeTrack,
                        dragDirectionFlow = dragDirectionFlow,
                        dragIntensityFlow = dragIntensityFlow,
                        canUndo = canUndo,
                        isHapticEnabled = isHapticEnabled,
                        hapticIntensity = hapticIntensity,
                        isAutoScrollEnabled = isAutoScrollEnabled,
                        onToggleAutoScroll = onToggleAutoScroll,
                        outerAlpha = outerAlpha,
                        outerScale = outerScale,
                        onActionUndo = onActionUndo,
                        onActionDislike = onActionDislike,
                        onActionSkip = onActionSkip,
                        onActionBookmark = onActionBookmark,
                        onActionLike = onActionLike
                    )
                }

                val metaProgress = ((morphProgress - 0.15f) / 0.85f).coerceIn(0f, 1f)
                if (metaProgress > 0.01f && activeTrack != null) {
                    val slideOffsetPx = with(density) { (-32.dp).toPx() * (1f - metaProgress) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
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
                    ) {
                        Box(modifier = Modifier.size(38.dp)) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = !isPopupOpen,
                                enter = fadeIn(tween(150)),
                                exit = fadeOut(tween(120)),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                val artAnimScope = this
                                val artModifier = if (sharedTransitionScope != null) {
                                    with(sharedTransitionScope) {
                                        Modifier.sharedElement(
                                            sharedContentState = rememberSharedContentState(key = "mini_player_art_${activeTrack.id}"),
                                            animatedVisibilityScope = artAnimScope
                                        )
                                    }
                                } else Modifier

                                AsyncImage(
                                    model = activeTrack.artworkUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(artModifier)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(colors.bgSurfaceElevated)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(verticalArrangement = Arrangement.Center) {
                            Text(
                                text = activeTrack.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeTrack.artist,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                BarSharedPrimaryButton(
                    activeTrack = activeTrack,
                    morphProgress = morphProgress,
                    isPlaying = isPlaying,
                    isHapticEnabled = isHapticEnabled,
                    hapticIntensity = hapticIntensity,
                    dragDirectionFlow = dragDirectionFlow,
                    dragIntensityFlow = dragIntensityFlow,
                    onActionLike = onActionLike,
                    onMiniPlayerTogglePlayPause = onMiniPlayerTogglePlayPause,
                    modifier = Modifier.align(Alignment.CenterStart)
                )
            }
        }
    }
}

@Composable
private fun BarDiscoverActionOverlay(
    activeTrack: Track?,
    dragDirectionFlow: StateFlow<SwipeDirection?>,
    dragIntensityFlow: StateFlow<Float>,
    canUndo: Boolean,
    isHapticEnabled: Boolean,
    hapticIntensity: HapticIntensity = HapticIntensity.LITE,
    isAutoScrollEnabled: Boolean = false,
    onToggleAutoScroll: (() -> Unit)? = null,
    outerAlpha: Float,
    outerScale: Float,
    onActionUndo: () -> Unit,
    onActionDislike: () -> Unit,
    onActionSkip: () -> Unit,
    onActionBookmark: () -> Unit,
    onActionLike: () -> Unit
) {
    val activeDragDirection by dragDirectionFlow.collectAsState()
    val dragIntensity by dragIntensityFlow.collectAsState()

    DiscoveryActionButtonRow(
        currentTrack = activeTrack,
        activeDragDirection = activeDragDirection,
        dragIntensity = dragIntensity,
        canUndo = canUndo,
        isHapticEnabled = isHapticEnabled,
        hapticIntensity = hapticIntensity,
        showCenterButton = false,
        outerButtonsAlpha = outerAlpha,
        outerButtonsScale = outerScale,
        centerButtonSizeDp = 44,
        secondaryButtonSizeDp = 38,
        undoButtonSizeDp = 38,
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
private fun BarSharedPrimaryButton(
    activeTrack: Track?,
    morphProgress: Float,
    isPlaying: Boolean,
    isHapticEnabled: Boolean,
    hapticIntensity: HapticIntensity = HapticIntensity.LITE,
    dragDirectionFlow: StateFlow<SwipeDirection?>,
    dragIntensityFlow: StateFlow<Float>,
    onActionLike: () -> Unit,
    onMiniPlayerTogglePlayPause: () -> Unit,
    onMiniPlayerMetaClick: () -> Unit = onMiniPlayerTogglePlayPause,
    modifier: Modifier = Modifier
) {
    val colors = TunelyxTheme.colors
    val view = LocalView.current
    val activeDragDirection by dragDirectionFlow.collectAsState()
    val dragIntensity by dragIntensityFlow.collectAsState()

    val isPlayerMode = morphProgress >= 0.5f
    val buttonSize = lerp(44.dp, 36.dp, morphProgress)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val isLikeDragActive = !isPlayerMode && activeDragDirection == SwipeDirection.LIKE
    val dragScale by animateFloatAsState(
        targetValue = if (isLikeDragActive) 1f + 0.20f * dragIntensity else 1.0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
        label = "barSharedDragScale"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "barSharedPressScale"
    )

    Box(
        modifier = modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val containerWidth = constraints.maxWidth
                val centerLeftX = (containerWidth - placeable.width) / 2f
                val rightLeftX = (containerWidth - placeable.width).toFloat()
                val targetX = (centerLeftX * (1f - morphProgress) + rightLeftX * morphProgress).roundToInt()
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(targetX, 0)
                }
            }
            .scale(dragScale * pressScale)
            .size(buttonSize)
            .shadow(
                elevation = if (isLikeDragActive) 10.dp else 4.dp,
                shape = CircleShape,
                spotColor = colors.accentGreenGlow
            )
            .clip(CircleShape)
            .background(colors.accentGreen),
        contentAlignment = Alignment.Center
    ) {
        val currentMode = if (isPlayerMode) {
            if (isPlaying) LikePlayPauseMode.PAUSE else LikePlayPauseMode.PLAY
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
            iconSize = lerp(22.dp, 18.dp, morphProgress),
            palette = MusicInteractionPalette(
                active = colors.onAccent,
                inactive = colors.onAccent,
                ripple = colors.accentGreenGlow,
                cutoutContrast = colors.accentGreen
            )
        )
    }
}
