package com.chandyou.tunelyx.viewmodel

import android.app.Application
import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chandyou.tunelyx.BuildConfig
import com.chandyou.tunelyx.audio.AudioPreviewEngine
import com.chandyou.tunelyx.data.BackupManager
import com.chandyou.tunelyx.data.ConnectivityObserver
import com.chandyou.tunelyx.data.LyricsProvider
import com.chandyou.tunelyx.data.LyricsRepository
import com.chandyou.tunelyx.data.LyricsTranslateTarget
import com.chandyou.tunelyx.data.MusicApiService
import com.chandyou.tunelyx.data.RecommendationEngine
import com.chandyou.tunelyx.data.TasteProfileCalculator
import com.chandyou.tunelyx.data.TrackLyrics
import com.chandyou.tunelyx.data.TrackSearchGroup
import com.chandyou.tunelyx.data.TrackSearchService
import com.chandyou.tunelyx.data.UpdateCheckResult
import com.chandyou.tunelyx.data.UpdateChecker
import com.chandyou.tunelyx.data.UserPreferencesRepository
import com.chandyou.tunelyx.data.providers.YouTubeMusicProvider
import com.chandyou.tunelyx.discord.DiscordAuthResult
import com.chandyou.tunelyx.discord.DiscordConnectionState
import com.chandyou.tunelyx.discord.DiscordRpcConfig
import com.chandyou.tunelyx.discord.DiscordRpcManager
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.HapticIntensity
import com.chandyou.tunelyx.model.HistoryRecord
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.PreloadMode
import com.chandyou.tunelyx.model.SleepTimerOption
import com.chandyou.tunelyx.model.SongFingerprint
import com.chandyou.tunelyx.model.StreamBufferPreset
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.UserTasteProfile
import com.chandyou.tunelyx.model.normalizeTrackKey
import com.chandyou.tunelyx.ui.components.BlurStrength
import com.chandyou.tunelyx.ui.theme.AccentColorPreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Writer

enum class TunelyxHapticStyle {
    TICK,
    CLICK,
    CONFIRM,
    REJECT
}

class DiscoverViewModel(application: Application) : AndroidViewModel(application) {

    val prefs = UserPreferencesRepository(application.applicationContext)
    val audioEngine = AudioPreviewEngine(
        context = application.applicationContext,
        initialBufferPreset = prefs.streamBufferPreset,
        diskCacheLimitMb = prefs.diskCacheLimitMb
    )
    val recommendationEngine = RecommendationEngine(prefs)
    private val connectivityObserver = ConnectivityObserver(application.applicationContext)

    val isOnline: StateFlow<Boolean> = connectivityObserver.isOnline

    // First boot & Onboarding state (light SharedPreferences only on constructor)
    private val _isFirstBootCompleted = MutableStateFlow(prefs.isFirstBootCompleted)
    val isFirstBootCompleted: StateFlow<Boolean> = _isFirstBootCompleted.asStateFlow()

    private val _songLanguages = MutableStateFlow(prefs.songLanguages)
    val songLanguages: StateFlow<Set<String>> = _songLanguages.asStateFlow()

    private val _appLanguage = MutableStateFlow(prefs.appLanguage)
    val appLanguage: StateFlow<String> = _appLanguage.asStateFlow()

    private val _affinityMap = MutableStateFlow(defaultOrSavedAffinityMap())
    val affinityMap: StateFlow<Map<Genre, Int>> = _affinityMap.asStateFlow()

    private val _availableDiscoverGenres = MutableStateFlow(
        prefs.musicProvider.supportedGenres(prefs.songLanguages)
    )
    val availableDiscoverGenres: StateFlow<List<Genre>> = _availableDiscoverGenres.asStateFlow()

    private val _selectedDiscoverGenre = MutableStateFlow<Genre?>(null)
    val selectedDiscoverGenre: StateFlow<Genre?> = _selectedDiscoverGenre.asStateFlow()

    // Active radio seed artist when user chooses "Seed Radio" from a track or search result
    private val _activeArtistSeed = MutableStateFlow<String?>(null)
    val activeArtistSeed: StateFlow<String?> = _activeArtistSeed.asStateFlow()

    private val _deckGeneration = MutableStateFlow(0L)
    val deckGeneration: StateFlow<Long> = _deckGeneration.asStateFlow()

    private val _activeDeck = MutableStateFlow<List<Track>>(emptyList())
    val activeDeck: StateFlow<List<Track>> = _activeDeck.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _isLoadingDeck = MutableStateFlow(prefs.isFirstBootCompleted)
    val isLoadingDeck: StateFlow<Boolean> = _isLoadingDeck.asStateFlow()

    // Populated asynchronously in init on Dispatchers.IO
    private val _inAppSaved = MutableStateFlow<List<Track>>(emptyList())
    val inAppSaved: StateFlow<List<Track>> = _inAppSaved.asStateFlow()

    private val _history = MutableStateFlow<Map<String, HistoryRecord>>(emptyMap())
    val history: StateFlow<Map<String, HistoryRecord>> = _history.asStateFlow()

    private val _tasteProfile = MutableStateFlow(
        TasteProfileCalculator.computeTasteProfile(
            historyRecords = emptyList(),
            savedTracks = emptyList(),
            totalSwipesCount = 0,
            affinityMap = _affinityMap.value,
            selectedGenres = prefs.selectedGenres
        )
    )
    val tasteProfile: StateFlow<UserTasteProfile> = _tasteProfile.asStateFlow()

    // Settings States
    private val _musicProvider = MutableStateFlow(prefs.musicProvider)
    val musicProvider: StateFlow<MusicProvider> = _musicProvider.asStateFlow()

    private val _isDarkTheme = MutableStateFlow(prefs.isDarkTheme)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _accentPreset = MutableStateFlow(prefs.accentPreset)
    val accentPreset: StateFlow<AccentColorPreset> = _accentPreset.asStateFlow()

    private val _isImmersiveMode = MutableStateFlow(prefs.isImmersiveMode)
    val isImmersiveMode: StateFlow<Boolean> = _isImmersiveMode.asStateFlow()

    private val _isImmersiveDockEnabled = MutableStateFlow(prefs.isImmersiveDockEnabled)
    val isImmersiveDockEnabled: StateFlow<Boolean> = _isImmersiveDockEnabled.asStateFlow()

    private val _isDockShowLabelsEnabled = MutableStateFlow(prefs.isDockShowLabelsEnabled)
    val isDockShowLabelsEnabled: StateFlow<Boolean> = _isDockShowLabelsEnabled.asStateFlow()

    private val _isGenreTrendsExpanded = MutableStateFlow(prefs.isGenreTrendsExpanded)
    val isGenreTrendsExpanded: StateFlow<Boolean> = _isGenreTrendsExpanded.asStateFlow()

    private val _shouldAnimateDeckEntrance = MutableStateFlow(true)
    val shouldAnimateDeckEntrance: StateFlow<Boolean> = _shouldAnimateDeckEntrance.asStateFlow()

    // Drag feedback bridged between card gesture & ImmersiveDock
    private val _deckDragDirection = MutableStateFlow<SwipeDirection?>(null)
    val deckDragDirection: StateFlow<SwipeDirection?> = _deckDragDirection.asStateFlow()

    private val _deckDragIntensity = MutableStateFlow(0f)
    val deckDragIntensity: StateFlow<Float> = _deckDragIntensity.asStateFlow()

    private val _pendingProgrammaticSwipe = MutableStateFlow<SwipeDirection?>(null)
    val pendingProgrammaticSwipe: StateFlow<SwipeDirection?> = _pendingProgrammaticSwipe.asStateFlow()

    private val _apiErrorMessage = MutableStateFlow<String?>(null)
    val apiErrorMessage: StateFlow<String?> = _apiErrorMessage.asStateFlow()

    private val _networkWarning = MutableStateFlow<String?>(null)
    val networkWarning: StateFlow<String?> = _networkWarning.asStateFlow()

    private val _isHapticEnabled = MutableStateFlow(prefs.isHapticEnabled)
    val isHapticEnabled: StateFlow<Boolean> = _isHapticEnabled.asStateFlow()

    private val _hapticIntensity = MutableStateFlow(prefs.hapticIntensity)
    val hapticIntensity: StateFlow<HapticIntensity> = _hapticIntensity.asStateFlow()

    private val _preloadMode = MutableStateFlow(prefs.preloadMode)
    val preloadMode: StateFlow<PreloadMode> = _preloadMode.asStateFlow()

    private val _streamBufferPreset = MutableStateFlow(prefs.streamBufferPreset)
    val streamBufferPreset: StateFlow<StreamBufferPreset> = _streamBufferPreset.asStateFlow()

    private val _diskCacheLimitMb = MutableStateFlow(prefs.diskCacheLimitMb)
    val diskCacheLimitMb: StateFlow<Int> = _diskCacheLimitMb.asStateFlow()

    private val _isAutoAdvanceEnabled = MutableStateFlow(prefs.isAutoAdvanceEnabled)
    val isAutoAdvanceEnabled: StateFlow<Boolean> = _isAutoAdvanceEnabled.asStateFlow()

    private val _sleepTimerOption = MutableStateFlow(SleepTimerOption.OFF)
    val sleepTimerOption: StateFlow<SleepTimerOption> = _sleepTimerOption.asStateFlow()

    private val _sleepTimerRemainingSeconds = MutableStateFlow<Int?>(null)
    val sleepTimerRemainingSeconds: StateFlow<Int?> = _sleepTimerRemainingSeconds.asStateFlow()

    private val _audioCacheUsageBytes = MutableStateFlow(0L)
    val audioCacheUsageBytes: StateFlow<Long> = _audioCacheUsageBytes.asStateFlow()

    private val _isDiscoverTabActive = MutableStateFlow(true)
    private var sleepTimerJob: Job? = null

    private val _totalRuntimeSeconds = MutableStateFlow(prefs.totalRuntimeSeconds)
    val totalRuntimeSeconds: StateFlow<Long> = _totalRuntimeSeconds.asStateFlow()
    private var runtimeLastFlushedElapsedMs: Long? = null
    private var runtimeTickerJob: Job? = null

    private val _userName = MutableStateFlow(prefs.userName)
    val userName: StateFlow<String> = _userName.asStateFlow()

    private var hasConsumedBootGreeting = false
    private val _showBootGreeting = MutableStateFlow(false)
    val showBootGreeting: StateFlow<Boolean> = _showBootGreeting.asStateFlow()
    private val _bootGreetingText = MutableStateFlow("")
    val bootGreetingText: StateFlow<String> = _bootGreetingText.asStateFlow()

    val discordRpcManager = DiscordRpcManager(application.applicationContext)
    val discordConnectionState: StateFlow<DiscordConnectionState> = discordRpcManager.connectionState
    private val _discordConfig = MutableStateFlow(
        DiscordRpcConfig(
            enabled = prefs.discordRpcEnabled,
            showPlayingSong = prefs.discordShowPlayingSong,
            showScrollingStatus = prefs.discordShowScrollingStatus,
            scrollingText = prefs.discordScrollingText,
            presenceStatus = prefs.discordPresenceStatus,
            activityType = prefs.discordActivityType,
            showCover = prefs.discordShowCover,
            applicationId = prefs.discordApplicationId
        )
    )
    val discordConfig: StateFlow<DiscordRpcConfig> = _discordConfig.asStateFlow()

    private val _libraryRevision = MutableStateFlow(0L)
    val libraryRevision: StateFlow<Long> = _libraryRevision.asStateFlow()

    // Version & content filters
    private val _filterRemix = MutableStateFlow(prefs.filterRemix)
    val filterRemix: StateFlow<Boolean> = _filterRemix.asStateFlow()

    private val _filterAcoustic = MutableStateFlow(prefs.filterAcoustic)
    val filterAcoustic: StateFlow<Boolean> = _filterAcoustic.asStateFlow()

    private val _filterDiffVers = MutableStateFlow(prefs.filterDiffVers)
    val filterDiffVers: StateFlow<Boolean> = _filterDiffVers.asStateFlow()

    private val _filterTrending = MutableStateFlow(prefs.filterTrending)
    val filterTrending: StateFlow<Boolean> = _filterTrending.asStateFlow()

    private val _blockedKeywords = MutableStateFlow(prefs.blockedKeywords)
    val blockedKeywords: StateFlow<Set<String>> = _blockedKeywords.asStateFlow()

    private val _blockedArtists = MutableStateFlow(prefs.blockedArtists)
    val blockedArtists: StateFlow<Set<String>> = _blockedArtists.asStateFlow()

    // Multi-step swipe undo stack (last 5 swipes)
    private val swipeUndoStack = ArrayDeque<SwipeHistoryItem>(5)
    private val _canUndoSwipe = MutableStateFlow(false)
    val canUndoSwipe: StateFlow<Boolean> = _canUndoSwipe.asStateFlow()

    private var lastRemovedLibraryItem: RemovedLibraryTrack? = null
    private val _canUndoLibraryRemoval = MutableStateFlow(false)
    val canUndoLibraryRemoval: StateFlow<Boolean> = _canUndoLibraryRemoval.asStateFlow()

    // Preferences & Sub-Screen Navigation
    private val _isEditingPreferences = MutableStateFlow(false)
    val isEditingPreferences: StateFlow<Boolean> = _isEditingPreferences.asStateFlow()

    private val _activeSubScreen = MutableStateFlow(ActiveSubScreen.NONE)
    val activeSubScreen: StateFlow<ActiveSubScreen> = _activeSubScreen.asStateFlow()

    // Real App Updater State
    private val _updateCheckState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateCheckState: StateFlow<UpdateCheckState> = _updateCheckState.asStateFlow()

    private val _showUpdatePromptDialog = MutableStateFlow(false)
    val showUpdatePromptDialog: StateFlow<Boolean> = _showUpdatePromptDialog.asStateFlow()

    private val _isPowerSaveEnabled = MutableStateFlow(prefs.isPowerSaveEnabled)
    val isPowerSaveEnabled: StateFlow<Boolean> = _isPowerSaveEnabled.asStateFlow()

    private val _isAutoUpdateCheckEnabled = MutableStateFlow(prefs.isAutoUpdateCheckEnabled)
    val isAutoUpdateCheckEnabled: StateFlow<Boolean> = _isAutoUpdateCheckEnabled.asStateFlow()

    private val _preferredExternalPlayerPackage = MutableStateFlow(prefs.preferredExternalPlayerPackage)
    val preferredExternalPlayerPackage: StateFlow<String?> = _preferredExternalPlayerPackage.asStateFlow()

    private val _lyricsTranslateTarget = MutableStateFlow(prefs.lyricsTranslateTarget)
    val lyricsTranslateTarget: StateFlow<LyricsTranslateTarget> = _lyricsTranslateTarget.asStateFlow()

    private val _lyricsOffsetMs = MutableStateFlow(prefs.lyricsOffsetMs)
    val lyricsOffsetMs: StateFlow<Int> = _lyricsOffsetMs.asStateFlow()

    private val _lyricsProviderOrder = MutableStateFlow(prefs.lyricsProviderOrder)
    val lyricsProviderOrder: StateFlow<List<LyricsProvider>> = _lyricsProviderOrder.asStateFlow()

    private val _enabledLyricsProviders = MutableStateFlow(prefs.enabledLyricsProviders)
    val enabledLyricsProviders: StateFlow<Set<LyricsProvider>> = _enabledLyricsProviders.asStateFlow()

    private val _lyricsConfigRevision = MutableStateFlow(0)

    private val _isBlurEnabled = MutableStateFlow(prefs.isBlurEnabled)
    val isBlurEnabled: StateFlow<Boolean> = _isBlurEnabled.asStateFlow()

    private val _blurStrength = MutableStateFlow(prefs.blurStrength)
    val blurStrength: StateFlow<BlurStrength> = _blurStrength.asStateFlow()

    private val deckCacheLock = Any()
    private val safeBgExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable is CancellationException) return@CoroutineExceptionHandler
        android.util.Log.e("DiscoverViewModel", "Background coroutine error", throwable)
    }

    // Discover Track Search State
    private val _discoverSearch = MutableStateFlow(DiscoverSearchUiState())
    val discoverSearch: StateFlow<DiscoverSearchUiState> = _discoverSearch.asStateFlow()

    // Current Front Card Lyrics State
    private val _currentTrackLyrics = MutableStateFlow<TrackLyrics?>(null)
    val currentTrackLyrics: StateFlow<TrackLyrics?> = _currentTrackLyrics.asStateFlow()
    private val _isLoadingCurrentLyrics = MutableStateFlow(false)
    val isLoadingCurrentLyrics: StateFlow<Boolean> = _isLoadingCurrentLyrics.asStateFlow()

    private var rebuildDeckJob: Job? = null
    private var prefetchJob: Job? = null
    private var lyricsPrefetchJob: Job? = null
    private var ytmVerifyJob: Job? = null
    private var searchJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var updateCheckJob: Job? = null
    @Volatile
    private var isPrefetching = false
    @Volatile
    private var consecutiveEmptyPrefetches = 0
    private var consecutiveAutoSkips = 0
    private var autoSkippedTrackId: String? = null
    private val resolvedSquareArtTrackIds = java.util.Collections.synchronizedSet(HashSet<String>())
    private val prefetchedLyricsTrackIds = java.util.Collections.synchronizedSet(HashSet<String>())

    // Per-filter pagination, session dedup, exhausted queries, and RAM deck cache
    private val pageByDeckKey = mutableMapOf<String, Int>()
    private val sessionSeenTrackKeys = LinkedHashSet<String>()
    private val exhaustedQueryTerms = LinkedHashSet<String>()
    private val deckCache = LinkedHashMap<String, List<Track>>()

    val currentTrack: Track?
        get() = _activeDeck.value.getOrNull(_currentIndex.value)

    // Mutually-exclusive Library StateFlows computed on Dispatchers.Default
    val libraryLiked: StateFlow<List<Track>> = _history
        .combine(_inAppSaved) { hist, saved ->
            val savedById = saved.associateBy { it.id }
            hist.values
                .filter { it.action == SwipeDirection.LIKE }
                .sortedByDescending { it.timestamp }
                .map { rec -> savedById[rec.trackId] ?: rec.toTrack() }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val libraryBookmarks: StateFlow<List<Track>> = _inAppSaved
        .combine(_history) { saved, hist ->
            val savedIds = HashSet<String>(saved.size)
            val result = mutableListOf<Track>()
            for (track in saved) {
                val action = hist[track.id]?.action
                // Exclude liked/disliked/skipped tracks; keep bookmarks & text/backup imports
                if (action == null || action == SwipeDirection.BOOKMARK_INAPP) {
                    savedIds.add(track.id)
                    result.add(track)
                }
            }
            for (rec in hist.values) {
                if (rec.action == SwipeDirection.BOOKMARK_INAPP && !savedIds.contains(rec.trackId)) {
                    result.add(rec.toTrack())
                }
            }
            result.sortedByDescending { it.savedAtTimestamp }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val libraryCooldown: StateFlow<List<Track>> = _history
        .combine(_libraryRevision) { hist, _ ->
            val now = System.currentTimeMillis()
            val sevenDaysMs = 7L * 24 * 60 * 60 * 1000L
            hist.values
                .filter { it.action == SwipeDirection.SKIP_NEUTRAL && (now - it.timestamp) < sevenDaysMs }
                .sortedByDescending { it.timestamp }
                .map { it.toTrack() }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val libraryDisliked: StateFlow<List<Track>> = _history
        .combine(_libraryRevision) { hist, _ ->
            hist.values
                .filter { it.action == SwipeDirection.DISLIKE }
                .sortedByDescending { it.timestamp }
                .map { it.toTrack() }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        audioEngine.onTrackPreviewResolved = { trackId, resolvedUrl ->
            persistResolvedTrackPreview(trackId, resolvedUrl)
        }
        audioEngine.onPreviewLoopCompleted = {
            viewModelScope.launch(Dispatchers.Main + safeBgExceptionHandler) {
                if (_sleepTimerOption.value == SleepTimerOption.END_OF_PREVIEW) {
                    sleepTimerJob?.cancel()
                    _sleepTimerOption.value = SleepTimerOption.OFF
                    _sleepTimerRemainingSeconds.value = null
                    audioEngine.pause()
                } else if (_isAutoAdvanceEnabled.value &&
                    _isDiscoverTabActive.value &&
                    prefs.isFirstBootCompleted &&
                    !_isEditingPreferences.value &&
                    _activeSubScreen.value == ActiveSubScreen.NONE &&
                    !_discoverSearch.value.isOpen &&
                    currentTrack != null
                ) {
                    onSwipe(SwipeDirection.SKIP_NEUTRAL)
                }
            }
        }
        refreshAudioCacheUsage()
        discordRpcManager.initialize(prefs.discordAccountName, _discordConfig.value)

        viewModelScope.launch(safeBgExceptionHandler) {
            combine(audioEngine.currentTrack, audioEngine.isPlaying) { track, playing ->
                track to playing
            }
                .distinctUntilChanged { old, new -> old.first?.id == new.first?.id && old.second == new.second }
                .collectLatest { (track, playing) ->
                    try {
                        discordRpcManager.updatePlaybackState(track, playing)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }
        }

        // Hydrate SQLite state off Main thread at startup
        viewModelScope.launch(safeBgExceptionHandler) {
            try {
                val initialKey = deckCacheKey()
                val hydrated = withContext(Dispatchers.IO) {
                    val saved = prefs.inAppSavedTracks
                    val hist = prefs.savedHistory
                    if (prefs.totalSwipesCount != hist.size) {
                        prefs.totalSwipesCount = hist.size
                    }
                    val persistedRaw = if (prefs.isFirstBootCompleted) prefs.getCachedDeck(initialKey) else emptyList()
                    Triple(saved, hist, persistedRaw)
                }
                _inAppSaved.value = hydrated.first
                _history.value = hydrated.second

                val filteredDeck = filterEligibleCachedTracks(hydrated.third)
                if (filteredDeck.isNotEmpty()) {
                    _activeDeck.value = filteredDeck
                    _currentIndex.value = 0
                    _isLoadingDeck.value = false
                    _deckGeneration.value++
                    synchronized(deckCacheLock) { deckCache[initialKey] = filteredDeck }
                    filteredDeck.forEach {
                        recordSessionSeenKey(normalizeTrackKey(it.title, it.artist, it.album))
                    }
                    filteredDeck.firstOrNull()?.let { audioEngine.playTrack(it) }
                    ensurePrefetchIfNeeded()
                    prewarmSecondaryGenresInBackground()
                } else if (prefs.isFirstBootCompleted) {
                    rebuildDeck()
                } else {
                    _isLoadingDeck.value = false
                }

                if (_isAutoUpdateCheckEnabled.value) {
                    checkForUpdates(forceDialog = false)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _isLoadingDeck.value = false
            }
        }

        // Automatically skip unplayable Discover tracks when online so broken cards never linger on screen
        viewModelScope.launch(safeBgExceptionHandler) {
            audioEngine.streamingError.collect { err ->
                if (err.isNullOrBlank()) {
                    consecutiveAutoSkips = 0
                    return@collect
                }
                val failingTrack = audioEngine.currentTrack.value ?: return@collect
                if (!_isDiscoverTabActive.value ||
                    !prefs.isFirstBootCompleted ||
                    _isEditingPreferences.value ||
                    _activeSubScreen.value != ActiveSubScreen.NONE ||
                    _discoverSearch.value.isOpen ||
                    !connectivityObserver.checkCurrentlyOnline()
                ) {
                    return@collect
                }
                if (!isTrackSpecificUnplayableError(err)) return@collect
                if (autoSkippedTrackId == failingTrack.id) return@collect

                if (failingTrack.provider == MusicProvider.YOUTUBE_MUSIC) {
                    YouTubeMusicProvider.extractVideoId(failingTrack.previewUrl)?.let { vid ->
                        YouTubeMusicProvider.markVideoUnplayable(vid)
                    }
                }
                if (consecutiveAutoSkips < 4 && _activeDeck.value.getOrNull(_currentIndex.value)?.id == failingTrack.id) {
                    autoSkippedTrackId = failingTrack.id
                    consecutiveAutoSkips++
                    autoSkipBrokenCurrentTrack(failingTrack.id)
                }
            }
        }

        // Predictive multi-card prefetching once active card audio is ready
        viewModelScope.launch(safeBgExceptionHandler) {
            audioEngine.isAudioReady.collect { ready ->
                if (ready) {
                    prewarmUpcomingAudioIfReady()
                }
            }
        }

        // Automatically resolve 1:1 square artwork for YTM tracks on front & next 2 upcoming cards
        viewModelScope.launch(safeBgExceptionHandler) {
            combine(_activeDeck, _currentIndex, audioEngine.currentTrack) { deck, idx, playing ->
                val window = buildList {
                    playing?.let { add(it) }
                    for (offset in 0..2) {
                        deck.getOrNull(idx + offset)?.let { add(it) }
                    }
                }.distinctBy { it.id }
                window
            }.collectLatest { candidates ->
                for (cand in candidates) {
                    if (!YouTubeMusicProvider.needsSquareArtworkFallback(cand)) continue
                    if (!resolvedSquareArtTrackIds.add(cand.id)) continue
                    val squareUrl = runCatching {
                        withContext(Dispatchers.IO) { YouTubeMusicProvider.resolveSquareArtworkUrl(cand) }
                    }.getOrNull()
                    if (!squareUrl.isNullOrBlank()) {
                        applyResolvedSquareArtwork(cand.id, squareUrl)
                    }
                }
            }
        }

        // Fetch synced lyrics for the active playing track (Discover, Search, or Library)
        viewModelScope.launch(safeBgExceptionHandler) {
            combine(
                audioEngine.currentTrack,
                _activeDeck,
                _currentIndex,
                audioEngine.resolvedAudioDurationSec,
                _lyricsConfigRevision
            ) { playing, deck, idx, resolvedDur, revision ->
                val raw = playing ?: deck.getOrNull(idx)
                val effective = if (raw != null && resolvedDur > 0 && raw.durationSeconds <= 0) {
                    raw.copy(durationSeconds = resolvedDur)
                } else {
                    raw
                }
                effective to revision
            }
                .distinctUntilChanged { old, new ->
                    old.first?.id == new.first?.id &&
                        old.first?.durationSeconds == new.first?.durationSeconds &&
                        old.second == new.second
                }
                .collectLatest { (activeTrack, _) ->
                    if (activeTrack == null) {
                        _currentTrackLyrics.value = null
                        _isLoadingCurrentLyrics.value = false
                        return@collectLatest
                    }
                    val cached = LyricsRepository.getCachedLyrics(activeTrack.id)
                    val activeProviders = LyricsRepository.orderedActiveProviders(
                        _lyricsProviderOrder.value,
                        _enabledLyricsProviders.value
                    )
                    val cacheMismatchOnKnownDur = cached != null &&
                        cached.sourceDurationSeconds > 35 &&
                        activeTrack.durationSeconds > 35 &&
                        kotlin.math.abs(cached.sourceDurationSeconds - activeTrack.durationSeconds) > 12
                    val cacheAllowed = cached != null && cached.isSynced && activeProviders.any { it.displayName == cached.source }
                    if (cached != null && !cacheMismatchOnKnownDur && cacheAllowed) {
                        _currentTrackLyrics.value = cached
                        _isLoadingCurrentLyrics.value = false
                        return@collectLatest
                    }
                    _currentTrackLyrics.value = null
                    _isLoadingCurrentLyrics.value = true
                    try {
                        val fetched = LyricsRepository.getLyricsForTrack(
                            track = activeTrack,
                            providerOrder = _lyricsProviderOrder.value,
                            enabledProviders = _enabledLyricsProviders.value
                        )
                        val latestId = audioEngine.currentTrack.value?.id
                            ?: _activeDeck.value.getOrNull(_currentIndex.value)?.id
                        if (latestId == activeTrack.id) {
                            _currentTrackLyrics.value = fetched
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        val latestId = audioEngine.currentTrack.value?.id
                            ?: _activeDeck.value.getOrNull(_currentIndex.value)?.id
                        if (latestId == activeTrack.id) {
                            _currentTrackLyrics.value = null
                        }
                    } finally {
                        val latestId = audioEngine.currentTrack.value?.id
                            ?: _activeDeck.value.getOrNull(_currentIndex.value)?.id
                        if (latestId == activeTrack.id) {
                            _isLoadingCurrentLyrics.value = false
                        }
                    }
                }
        }

        // Connectivity-aware automatic recovery when network returns
        viewModelScope.launch {
            connectivityObserver.reconnectEvents.collect {
                YouTubeMusicProvider.clearStreamCache()
                audioEngine.retryOnNetworkRestored()
                if (prefs.isFirstBootCompleted &&
                    (_activeDeck.value.isEmpty() || _currentIndex.value >= _activeDeck.value.size || _apiErrorMessage.value != null)
                ) {
                    _apiErrorMessage.value = null
                    rebuildDeck()
                }
            }
        }

        // Off-thread Taste Profile computation
        viewModelScope.launch(Dispatchers.Default) {
            combine(_history, _inAppSaved, _affinityMap) { historyMap, savedList, affinity ->
                Triple(historyMap, savedList, affinity)
            }.distinctUntilChanged().collectLatest { (historyMap, savedList, affinity) ->
                _tasteProfile.value = TasteProfileCalculator.computeTasteProfile(
                    historyRecords = historyMap.values.toList(),
                    savedTracks = savedList,
                    totalSwipesCount = historyMap.size,
                    affinityMap = affinity,
                    selectedGenres = prefs.selectedGenres
                )
            }
        }
    }

    private fun prewarmSecondaryGenresInBackground() {
        // Hydrate up to 2 saved genre decks from SQLite cache only; avoid speculative API requests on boot
        viewModelScope.launch(Dispatchers.IO + safeBgExceptionHandler) {
            val provider = _musicProvider.value
            val topGenres = _availableDiscoverGenres.value.take(2)
            for (genre in topGenres) {
                val cacheKey = deckCacheKey(provider, genre)
                val alreadyCached = synchronized(deckCacheLock) { !deckCache[cacheKey].isNullOrEmpty() }
                if (alreadyCached) continue

                val persisted = filterEligibleCachedTracks(prefs.getCachedDeck(cacheKey))
                if (persisted.isNotEmpty()) {
                    synchronized(deckCacheLock) { deckCache[cacheKey] = persisted }
                    persisted.forEach {
                        recordSessionSeenKey(normalizeTrackKey(it.title, it.artist, it.album))
                    }
                }
            }
        }
    }

    private fun defaultOrSavedAffinityMap(): Map<Genre, Int> {
        return prefs.savedAffinityMap.ifEmpty {
            val selected = prefs.selectedGenres
            Genre.entries.associateWith { genre ->
                if (selected.contains(genre)) 65 else 35
            }
        }
    }

    @Synchronized
    private fun nextPageForKey(key: String): Int {
        val current = pageByDeckKey[key] ?: 1
        val next = if (current >= 12) 1 else current + 1
        pageByDeckKey[key] = next
        return current
    }

    @Synchronized
    private fun recordSessionSeenKey(key: String) {
        if (sessionSeenTrackKeys.contains(key)) return
        if (sessionSeenTrackKeys.size >= 250) {
            val iterator = sessionSeenTrackKeys.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
        sessionSeenTrackKeys.add(key)
    }

    @Synchronized
    private fun removeSessionSeenKey(key: String) {
        sessionSeenTrackKeys.remove(key)
    }

    @Synchronized
    private fun getSessionSeenKeysSnapshot(): Set<String> = sessionSeenTrackKeys.toSet()

    @Synchronized
    private fun recordExhaustedQueryTerm(term: String?) {
        val cleaned = term?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (exhaustedQueryTerms.size >= 80) {
            val it = exhaustedQueryTerms.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            }
        }
        exhaustedQueryTerms.add(cleaned)
    }

    @Synchronized
    private fun getExhaustedQueryTermsSnapshot(): Set<String> = exhaustedQueryTerms.toSet()

    @Synchronized
    private fun clearSessionSeenKeys() {
        sessionSeenTrackKeys.clear()
        exhaustedQueryTerms.clear()
        pageByDeckKey.clear()
    }

    @Synchronized
    private fun clearExhaustedQueryTerms() {
        exhaustedQueryTerms.clear()
    }

    @Synchronized
    private fun trimOldestSessionSeenKeys(keepFraction: Float = 0.5f) {
        if (sessionSeenTrackKeys.isEmpty()) return
        val keepCount = (sessionSeenTrackKeys.size * keepFraction).toInt().coerceAtLeast(10)
        val dropCount = (sessionSeenTrackKeys.size - keepCount).coerceAtLeast(0)
        val iterator = sessionSeenTrackKeys.iterator()
        repeat(dropCount) {
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
    }

    private fun prewarmUpcomingAudioIfReady() {
        val allowPrewarm = when (_preloadMode.value) {
            PreloadMode.ALWAYS -> true
            PreloadMode.WIFI_ONLY -> connectivityObserver.isUnmeteredWifi()
            PreloadMode.OFF -> false
        }
        val upcoming = _activeDeck.value.drop(_currentIndex.value + 1).take(3)
        if (upcoming.isNotEmpty()) {
            audioEngine.prewarmTracks(upcoming, allowPrewarm = allowPrewarm)
            prefetchUpcomingLyrics(upcoming, allowPrewarm)
        }
        verifyUpcomingYtmBuffer()
    }

    /**
     * Proactively validates upcoming YouTube Music cards (+1..+4 ahead) off-thread and removes
     * any non-playable or non-song YTM items from the upcoming queue before the user swipes to them.
     */
    private fun verifyUpcomingYtmBuffer() {
        val deck = _activeDeck.value
        val curIdx = _currentIndex.value
        val upcomingEnd = (curIdx + 5).coerceAtMost(deck.size)
        if (curIdx + 1 >= upcomingEnd) return
        val upcomingSlice = deck.subList(curIdx + 1, upcomingEnd)
        if (upcomingSlice.none { it.provider == MusicProvider.YOUTUBE_MUSIC }) return

        val expectedKey = deckCacheKey()
        ytmVerifyJob?.cancel()
        ytmVerifyJob = viewModelScope.launch(safeBgExceptionHandler) {
            val verifiedSlice = withContext(Dispatchers.IO) {
                YouTubeMusicProvider.filterPlayableTracksBeforeDisplay(upcomingSlice, maxVerifyCount = 4)
            }
            if (!isActive || deckCacheKey() != expectedKey) return@launch
            val currentDeck = _activeDeck.value
            val latestIdx = _currentIndex.value
            val verifiedMap = verifiedSlice.associateBy { it.id }
            val updatedDeck = currentDeck.mapIndexedNotNull { idx, item ->
                if (idx <= latestIdx || item.provider != MusicProvider.YOUTUBE_MUSIC) {
                    item
                } else if (YouTubeMusicProvider.isTrackKnownUnplayable(item)) {
                    null
                } else {
                    verifiedMap[item.id] ?: item
                }
            }
            if (updatedDeck != currentDeck) {
                _activeDeck.value = updatedDeck
                synchronized(deckCacheLock) { deckCache[expectedKey] = updatedDeck.drop(latestIdx) }
                persistRemainingDeck(expectedKey)
            }
        }
    }

    private fun prefetchUpcomingLyrics(upcoming: List<Track>, allowPrewarm: Boolean) {
        if (!allowPrewarm || upcoming.isEmpty() || !connectivityObserver.checkCurrentlyOnline()) return
        val targets = upcoming.filter { track ->
            LyricsRepository.getCachedLyrics(track.id) == null &&
                prefetchedLyricsTrackIds.add(track.id)
        }
        if (targets.isEmpty()) return
        val orderSnapshot = _lyricsProviderOrder.value
        val enabledSnapshot = _enabledLyricsProviders.value
        lyricsPrefetchJob?.cancel()
        lyricsPrefetchJob = viewModelScope.launch(Dispatchers.IO + safeBgExceptionHandler) {
            for (cand in targets) {
                if (!isActive) break
                runCatching { LyricsRepository.getLyricsForTrack(cand, orderSnapshot, enabledSnapshot) }
            }
        }
    }

    private fun applyResolvedSquareArtwork(trackId: String, squareUrl: String) {
        audioEngine.updateActiveTrackArtwork(trackId, squareUrl)
        val currentDeck = _activeDeck.value
        if (currentDeck.any { it.id == trackId && it.artworkUrl != squareUrl }) {
            _activeDeck.value = currentDeck.map { if (it.id == trackId) it.copy(artworkUrl = squareUrl) else it }
        }
        synchronized(deckCacheLock) {
            deckCache.keys.toList().forEach { k ->
                val list = deckCache[k] ?: return@forEach
                if (list.any { it.id == trackId && it.artworkUrl != squareUrl }) {
                    deckCache[k] = list.map { if (it.id == trackId) it.copy(artworkUrl = squareUrl) else it }
                }
            }
        }
        val currentSaved = _inAppSaved.value
        if (currentSaved.any { it.id == trackId && it.artworkUrl != squareUrl }) {
            val updatedList = currentSaved.map { if (it.id == trackId) it.copy(artworkUrl = squareUrl) else it }
            _inAppSaved.value = updatedList
            updatedList.firstOrNull { it.id == trackId }?.let { updatedTrack ->
                viewModelScope.launch(Dispatchers.IO + safeBgExceptionHandler) {
                    runCatching { prefs.addSavedTrack(updatedTrack) }
                }
            }
        }
    }

    private fun deckCacheKey(
        provider: MusicProvider = _musicProvider.value,
        genre: Genre? = _selectedDiscoverGenre.value,
        seedArtist: String? = _activeArtistSeed.value
    ): String {
        val base = "${provider.name}::${genre?.name ?: "ALL"}"
        return if (!seedArtist.isNullOrBlank()) "$base::seed=${seedArtist.lowercase()}" else base
    }

    private fun persistRemainingDeck(cacheKey: String) {
        val remaining = _activeDeck.value.drop(_currentIndex.value)
        viewModelScope.launch(Dispatchers.IO) {
            prefs.saveCachedDeck(cacheKey, remaining)
        }
    }

    private fun invalidateDeckCaches() {
        synchronized(deckCacheLock) { deckCache.clear() }
        swipeUndoStack.clear()
        _canUndoSwipe.value = false
        viewModelScope.launch(Dispatchers.IO + safeBgExceptionHandler) {
            prefs.clearCachedDeck()
        }
    }

    private fun trimConsumedMemoryAfterSwipe(activeKey: String) {
        val currentIdx = _currentIndex.value
        if (currentIdx >= 10) {
            val trimCount = currentIdx - 2
            _activeDeck.value = _activeDeck.value.drop(trimCount)
            _currentIndex.value = currentIdx - trimCount
            val updated = swipeUndoStack.mapNotNull { item ->
                val shifted = item.index - trimCount
                if (shifted >= 0) item.copy(index = shifted) else null
            }
            swipeUndoStack.clear()
            swipeUndoStack.addAll(updated)
            _canUndoSwipe.value = swipeUndoStack.isNotEmpty()
        }
        synchronized(deckCacheLock) {
            if (deckCache.size > 4) {
                val keysToEvict = deckCache.keys.filter { it != activeKey }.take(deckCache.size - 4)
                keysToEvict.forEach { deckCache.remove(it) }
            }
        }
    }

    private fun filterEligibleCachedTracks(tracks: List<Track>): List<Track> {
        val langs = _songLanguages.value
        val hist = _history.value
        val now = System.currentTimeMillis()
        val sevenDaysMs = 7L * 24 * 60 * 60 * 1000L
        return tracks.filter { track ->
            if (YouTubeMusicProvider.isTrackKnownUnplayable(track)) return@filter false
            if (!recommendationEngine.passesLanguageAndGenreFilter(track, langs)) return@filter false
            if (!recommendationEngine.passesContentAndKeywordFilters(track)) return@filter false

            val inHist = hist[track.id] ?: hist.values.firstOrNull { it.isSameSongAs(track) }
            if (inHist != null) {
                if (inHist.action != SwipeDirection.SKIP_NEUTRAL || (now - inHist.timestamp) < sevenDaysMs) {
                    return@filter false
                }
            }
            true
        }
    }

    // --- UI Feedback / Appearance Controls ---

    fun setDockShowLabelsEnabled(enabled: Boolean) {
        _isDockShowLabelsEnabled.value = enabled
        prefs.isDockShowLabelsEnabled = enabled
    }

    fun setGenreTrendsExpanded(expanded: Boolean) {
        _isGenreTrendsExpanded.value = expanded
        prefs.isGenreTrendsExpanded = expanded
    }

    fun consumeDeckEntranceAnimation() {
        _shouldAnimateDeckEntrance.value = false
    }

    fun updateDeckDragFeedback(direction: SwipeDirection?, intensity: Float) {
        _deckDragDirection.value = direction
        _deckDragIntensity.value = intensity.coerceIn(0f, 1f)
    }

    fun requestProgrammaticSwipe(direction: SwipeDirection) {
        if (currentTrack != null && _pendingProgrammaticSwipe.value == null) {
            _pendingProgrammaticSwipe.value = direction
        }
    }

    fun consumeProgrammaticSwipe() {
        _pendingProgrammaticSwipe.value = null
    }

    fun dismissApiError() {
        _apiErrorMessage.value = null
    }

    fun dismissNetworkWarning() {
        _networkWarning.value = null
    }

    fun setHapticEnabled(enabled: Boolean) {
        _isHapticEnabled.value = enabled
        prefs.isHapticEnabled = enabled
    }

    fun setHapticIntensity(intensity: HapticIntensity) {
        _hapticIntensity.value = intensity
        prefs.hapticIntensity = intensity
    }

    fun setPreloadMode(mode: PreloadMode) {
        _preloadMode.value = mode
        prefs.preloadMode = mode
    }

    fun setStreamBufferPreset(preset: StreamBufferPreset) {
        _streamBufferPreset.value = preset
        prefs.streamBufferPreset = preset
        audioEngine.updateBufferPreset(preset)
    }

    fun setDiskCacheLimitMb(limitMb: Int) {
        val clamped = limitMb.coerceIn(60, 250)
        _diskCacheLimitMb.value = clamped
        prefs.diskCacheLimitMb = clamped
    }

    fun setAutoAdvanceEnabled(enabled: Boolean) {
        _isAutoAdvanceEnabled.value = enabled
        prefs.isAutoAdvanceEnabled = enabled
    }

    fun setDiscoverTabActive(active: Boolean) {
        _isDiscoverTabActive.value = active
    }

    fun setSleepTimer(option: SleepTimerOption) {
        sleepTimerJob?.cancel()
        _sleepTimerOption.value = option
        val mins = option.durationMinutes
        if (option == SleepTimerOption.OFF || mins == null) {
            _sleepTimerRemainingSeconds.value = null
            return
        }
        if (option == SleepTimerOption.END_OF_PREVIEW) {
            _sleepTimerRemainingSeconds.value = null
            return
        }
        val totalSecs = mins * 60
        _sleepTimerRemainingSeconds.value = totalSecs
        sleepTimerJob = viewModelScope.launch {
            var remaining = totalSecs
            while (remaining > 0) {
                delay(1000L)
                remaining--
                _sleepTimerRemainingSeconds.value = remaining
            }
            _sleepTimerOption.value = SleepTimerOption.OFF
            _sleepTimerRemainingSeconds.value = null
            audioEngine.pause()
        }
    }

    fun setUserName(name: String) {
        val clean = name.trim().take(32)
        prefs.userName = clean
        _userName.value = clean
    }

    fun triggerBootGreetingIfNeeded() {
        if (hasConsumedBootGreeting) return
        hasConsumedBootGreeting = true
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        _bootGreetingText.value = TunelyxGreetingFormatter.formatBootGreeting(hour, _userName.value)
        _showBootGreeting.value = true
        viewModelScope.launch {
            delay(3_000L)
            _showBootGreeting.value = false
        }
    }

    private fun flushForegroundRuntimeDelta(nowElapsedMs: Long = android.os.SystemClock.elapsedRealtime()) {
        val last = runtimeLastFlushedElapsedMs ?: return
        val deltaSec = (nowElapsedMs - last) / 1000L
        if (deltaSec > 0L) {
            runtimeLastFlushedElapsedMs = last + (deltaSec * 1000L)
            val updated = _totalRuntimeSeconds.value + deltaSec
            _totalRuntimeSeconds.value = updated
            prefs.totalRuntimeSeconds = updated
        }
    }

    fun setDiscordForegroundActive(active: Boolean) {
        discordRpcManager.setForegroundActive(active)
        if (active) {
            if (runtimeLastFlushedElapsedMs == null) {
                runtimeLastFlushedElapsedMs = android.os.SystemClock.elapsedRealtime()
            }
            if (runtimeTickerJob?.isActive != true) {
                runtimeTickerJob = viewModelScope.launch {
                    while (isActive) {
                        delay(10_000L)
                        flushForegroundRuntimeDelta()
                    }
                }
            }
        } else {
            flushForegroundRuntimeDelta()
            runtimeTickerJob?.cancel()
            runtimeTickerJob = null
            runtimeLastFlushedElapsedMs = null
        }
    }

    fun setDiscordRpcEnabled(enabled: Boolean) {
        prefs.discordRpcEnabled = enabled
        val next = _discordConfig.value.copy(enabled = enabled)
        _discordConfig.value = next
        discordRpcManager.updateConfig(next)
    }

    fun setDiscordShowPlayingSong(enabled: Boolean) {
        prefs.discordShowPlayingSong = enabled
        val next = _discordConfig.value.copy(showPlayingSong = enabled)
        _discordConfig.value = next
        discordRpcManager.updateConfig(next)
    }

    fun setDiscordShowScrollingStatus(enabled: Boolean) {
        prefs.discordShowScrollingStatus = enabled
        val next = _discordConfig.value.copy(showScrollingStatus = enabled)
        _discordConfig.value = next
        discordRpcManager.updateConfig(next)
    }

    fun setDiscordScrollingText(text: String) {
        val clean = text.take(64)
        prefs.discordScrollingText = clean
        val next = _discordConfig.value.copy(scrollingText = prefs.discordScrollingText)
        _discordConfig.value = next
        discordRpcManager.updateConfig(next)
    }

    fun setDiscordPresenceStatus(status: String) {
        prefs.discordPresenceStatus = status
        val next = _discordConfig.value.copy(presenceStatus = prefs.discordPresenceStatus)
        _discordConfig.value = next
        discordRpcManager.updateConfig(next)
    }

    fun setDiscordActivityType(activityType: Int) {
        prefs.discordActivityType = activityType
        val next = _discordConfig.value.copy(activityType = prefs.discordActivityType)
        _discordConfig.value = next
        discordRpcManager.updateConfig(next)
    }

    fun setDiscordShowCover(enabled: Boolean) {
        prefs.discordShowCover = enabled
        val next = _discordConfig.value.copy(showCover = enabled)
        _discordConfig.value = next
        discordRpcManager.updateConfig(next)
    }

    fun setDiscordApplicationId(appId: String) {
        prefs.discordApplicationId = appId
        val next = _discordConfig.value.copy(applicationId = prefs.discordApplicationId)
        _discordConfig.value = next
        discordRpcManager.updateConfig(next)
    }

    suspend fun loginDiscordWithToken(token: String): DiscordAuthResult {
        val res = discordRpcManager.loginWithToken(token)
        if (res.success && !res.accountName.isNullOrBlank()) {
            prefs.discordAccountName = res.accountName
            if (!_discordConfig.value.enabled) {
                setDiscordRpcEnabled(true)
            }
        }
        return res
    }

    fun logoutDiscord() {
        prefs.discordAccountName = null
        prefs.discordRpcEnabled = false
        val next = _discordConfig.value.copy(enabled = false)
        _discordConfig.value = next
        discordRpcManager.logout()
    }

    fun refreshAudioCacheUsage() {
        viewModelScope.launch(Dispatchers.IO) {
            _audioCacheUsageBytes.value = audioEngine.measureCacheUsageBytes()
        }
    }

    fun performHaptic(view: View, isStrong: Boolean = false) {
        performHaptic(
            view = view,
            style = if (isStrong) TunelyxHapticStyle.CONFIRM else TunelyxHapticStyle.CLICK
        )
    }

    fun performHaptic(view: View, style: TunelyxHapticStyle) {
        if (!_isHapticEnabled.value) return
        val constant = when (_hapticIntensity.value) {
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

    fun setLyricsTranslateTarget(target: LyricsTranslateTarget) {
        prefs.lyricsTranslateTarget = target
        _lyricsTranslateTarget.value = target
    }

    fun setLyricsOffsetMs(offsetMs: Int) {
        val clamped = offsetMs.coerceIn(-2500, 2500)
        prefs.lyricsOffsetMs = clamped
        _lyricsOffsetMs.value = clamped
    }

    fun setLyricsProviderEnabled(provider: LyricsProvider, enabled: Boolean) {
        val updated = if (enabled) {
            _enabledLyricsProviders.value + provider
        } else {
            _enabledLyricsProviders.value - provider
        }
        prefs.enabledLyricsProviders = updated
        _enabledLyricsProviders.value = updated
        LyricsRepository.clearCache()
        prefetchedLyricsTrackIds.clear()
        _lyricsConfigRevision.value += 1
    }

    fun moveLyricsProviderUp(provider: LyricsProvider) {
        val current = _lyricsProviderOrder.value.toMutableList()
        val idx = current.indexOf(provider)
        if (idx <= 0) return
        current[idx] = current[idx - 1]
        current[idx - 1] = provider
        prefs.lyricsProviderOrder = current
        _lyricsProviderOrder.value = current
        LyricsRepository.clearCache()
        prefetchedLyricsTrackIds.clear()
        _lyricsConfigRevision.value += 1
    }

    fun moveLyricsProviderDown(provider: LyricsProvider) {
        val current = _lyricsProviderOrder.value.toMutableList()
        val idx = current.indexOf(provider)
        if (idx < 0 || idx >= current.lastIndex) return
        current[idx] = current[idx + 1]
        current[idx + 1] = provider
        prefs.lyricsProviderOrder = current
        _lyricsProviderOrder.value = current
        LyricsRepository.clearCache()
        prefetchedLyricsTrackIds.clear()
        _lyricsConfigRevision.value += 1
    }

    fun resetLyricsProvidersDefault() {
        val defaultOrder = LyricsProvider.entries
        val defaultEnabled = LyricsProvider.entries.toSet()
        prefs.lyricsProviderOrder = defaultOrder
        prefs.enabledLyricsProviders = defaultEnabled
        _lyricsProviderOrder.value = defaultOrder
        _enabledLyricsProviders.value = defaultEnabled
        LyricsRepository.clearCache()
        prefetchedLyricsTrackIds.clear()
        _lyricsConfigRevision.value += 1
    }

    fun setBlurEnabled(enabled: Boolean) {
        prefs.isBlurEnabled = enabled
        _isBlurEnabled.value = enabled
    }

    fun setBlurStrength(strength: BlurStrength) {
        prefs.blurStrength = strength
        _blurStrength.value = strength
    }

    fun setPowerSaveEnabled(enabled: Boolean) {
        if (enabled == _isPowerSaveEnabled.value) return
        if (enabled) {
            prefs.powerSavePrevBlur = _isBlurEnabled.value
            prefs.powerSavePrevHaptic = _isHapticEnabled.value
            _isPowerSaveEnabled.value = true
            prefs.isPowerSaveEnabled = true
            setBlurEnabled(false)
            setHapticEnabled(false)
        } else {
            _isPowerSaveEnabled.value = false
            prefs.isPowerSaveEnabled = false
            setBlurEnabled(prefs.powerSavePrevBlur)
            setHapticEnabled(prefs.powerSavePrevHaptic)
        }
    }

    fun setCardMode(isImmersive: Boolean) {
        _isImmersiveMode.value = isImmersive
        prefs.isImmersiveMode = isImmersive
    }

    fun setDarkTheme(isDark: Boolean) {
        _isDarkTheme.value = isDark
        prefs.isDarkTheme = isDark
    }

    fun setAccentPreset(preset: AccentColorPreset) {
        _accentPreset.value = preset
        prefs.accentPreset = preset
    }

    fun setImmersiveDockEnabled(enabled: Boolean) {
        _isImmersiveDockEnabled.value = enabled
        prefs.isImmersiveDockEnabled = enabled
    }

    // --- Navigation ---

    private var openedSubScreenFromSettings = false

    fun openSettings() {
        openedSubScreenFromSettings = false
        _activeSubScreen.value = ActiveSubScreen.SETTINGS
    }

    fun setPreferredExternalPlayerPackage(packageName: String?) {
        val clean = packageName?.takeIf { it.isNotBlank() }
        prefs.preferredExternalPlayerPackage = clean
        _preferredExternalPlayerPackage.value = clean
    }

    fun closePreferencesEditor() {
        _isEditingPreferences.value = false
        if (openedSubScreenFromSettings) {
            openedSubScreenFromSettings = false
            _activeSubScreen.value = ActiveSubScreen.SETTINGS
        }
    }

    fun navigateToSubScreen(screen: ActiveSubScreen) {
        if (screen != ActiveSubScreen.SETTINGS && _activeSubScreen.value == ActiveSubScreen.SETTINGS) {
            openedSubScreenFromSettings = true
        }
        _activeSubScreen.value = screen
    }

    fun closeSubScreen() {
        val current = _activeSubScreen.value
        if (current != ActiveSubScreen.SETTINGS && current != ActiveSubScreen.NONE && openedSubScreenFromSettings) {
            openedSubScreenFromSettings = false
            _activeSubScreen.value = ActiveSubScreen.SETTINGS
        } else {
            openedSubScreenFromSettings = false
            _activeSubScreen.value = ActiveSubScreen.NONE
        }
    }

    fun closeAllSubScreens() {
        openedSubScreenFromSettings = false
        _activeSubScreen.value = ActiveSubScreen.NONE
    }

    fun openPreferencesFromSettings() {
        navigateToSubScreen(ActiveSubScreen.PREFERENCES)
    }

    // --- Real GitHub Update Checker & In-App Installer ---

    fun setAutoUpdateCheckEnabled(enabled: Boolean) {
        prefs.isAutoUpdateCheckEnabled = enabled
        _isAutoUpdateCheckEnabled.value = enabled
    }

    fun checkForUpdates(forceDialog: Boolean = true) {
        if (forceDialog) {
            prefs.neverShowUpdateDialog = false
            prefs.ignoredUpdateVersion = null
        }
        if (updateCheckJob?.isActive == true) {
            if (forceDialog && _updateCheckState.value is UpdateCheckState.Available) {
                _showUpdatePromptDialog.value = true
            }
            return
        }
        updateCheckJob = viewModelScope.launch {
            _updateCheckState.value = UpdateCheckState.Checking
            val nextState = when (val res = UpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.UpToDate -> UpdateCheckState.UpToDate(res.currentVersion)
                is UpdateCheckResult.UpdateAvailable -> UpdateCheckState.Available(
                    currentVersion = res.currentVersion,
                    latestVersion = res.latestVersion,
                    releaseName = res.releaseName,
                    releaseUrl = res.releaseUrl,
                    releaseNotes = res.releaseNotes
                )
                is UpdateCheckResult.Error -> UpdateCheckState.Error(res.message)
            }
            _updateCheckState.value = nextState
            if (nextState is UpdateCheckState.Available) {
                val suppressed = !forceDialog &&
                    (prefs.neverShowUpdateDialog || prefs.ignoredUpdateVersion == nextState.latestVersion)
                if (!suppressed) {
                    _showUpdatePromptDialog.value = true
                }
            }
        }
    }

    fun openUpdatePromptDialog() {
        if (_updateCheckState.value is UpdateCheckState.Available) {
            _showUpdatePromptDialog.value = true
        }
    }

    fun remindMeLaterUpdate() {
        _showUpdatePromptDialog.value = false
    }

    fun neverShowUpdateAgain() {
        val available = _updateCheckState.value as? UpdateCheckState.Available
        prefs.neverShowUpdateDialog = true
        if (available != null) {
            prefs.ignoredUpdateVersion = available.latestVersion
        }
        _showUpdatePromptDialog.value = false
    }

    fun openReleaseInBrowser(context: Context) {
        val available = _updateCheckState.value as? UpdateCheckState.Available ?: return
        runCatching {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(available.releaseUrl)
            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
        _showUpdatePromptDialog.value = false
    }

    private fun isTrackSpecificUnplayableError(message: String): Boolean {
        if (message.contains("No internet", ignoreCase = true) ||
            message.contains("timed out", ignoreCase = true) ||
            message.contains("unreachable", ignoreCase = true) ||
            message.contains("rate limit", ignoreCase = true) ||
            message.contains("cooldown", ignoreCase = true)
        ) {
            return false
        }
        return message.contains("unavailable", ignoreCase = true) ||
            message.contains("Unable to stream", ignoreCase = true) ||
            message.contains("Invalid YouTube Music", ignoreCase = true) ||
            message.contains("Filtered", ignoreCase = true)
    }

    private fun autoSkipBrokenCurrentTrack(brokenTrackId: String) {
        val currentDeck = _activeDeck.value
        val curIdx = _currentIndex.value
        if (curIdx !in currentDeck.indices || currentDeck[curIdx].id != brokenTrackId) return

        val remainingAfterCur = currentDeck.drop(curIdx + 1)
        val trimmedDeck = currentDeck.toMutableList().apply { removeAt(curIdx) }
        _activeDeck.value = trimmedDeck
        val activeKey = deckCacheKey()
        synchronized(deckCacheLock) { deckCache[activeKey] = trimmedDeck.drop(curIdx) }
        persistRemainingDeck(activeKey)

        val nextPlayable = remainingAfterCur.firstOrNull()
        if (nextPlayable != null) {
            audioEngine.playTrack(nextPlayable)
            verifyUpcomingYtmBuffer()
            ensurePrefetchIfNeeded()
        } else if (!_isLoadingDeck.value) {
            rebuildDeck()
        }
    }

    // --- Onboarding & Provider Configuration ---

    fun completeOnboarding(
        languages: Set<String>,
        appLang: String,
        genres: Set<Genre>,
        provider: MusicProvider = _musicProvider.value,
        username: String = _userName.value
    ) {
        val wasOnboarded = prefs.isFirstBootCompleted
        val cleanName = username.trim().take(32)
        prefs.userName = cleanName
        _userName.value = cleanName
        prefs.isFirstBootCompleted = true
        prefs.songLanguages = languages
        prefs.appLanguage = appLang
        prefs.selectedGenres = genres
        prefs.musicProvider = provider
        invalidateDeckCaches()
        prefetchJob?.cancel()
        isPrefetching = false

        _isFirstBootCompleted.value = true
        _songLanguages.value = languages
        _appLanguage.value = appLang
        _musicProvider.value = provider
        _isEditingPreferences.value = false
        if (wasOnboarded && _activeSubScreen.value == ActiveSubScreen.PREFERENCES) {
            closeSubScreen()
        } else {
            openedSubScreenFromSettings = false
        }
        _activeArtistSeed.value = null

        val supported = provider.supportedGenres(languages)
        _availableDiscoverGenres.value = supported
        if (_selectedDiscoverGenre.value != null && !supported.contains(_selectedDiscoverGenre.value)) {
            _selectedDiscoverGenre.value = null
        }

        val currentAffinity = _affinityMap.value
        val newAffinity = if (!wasOnboarded || currentAffinity.isEmpty()) {
            Genre.entries.associateWith { g ->
                if (genres.contains(g)) 70 else 30
            }
        } else {
            Genre.entries.associateWith { g ->
                val existing = currentAffinity[g] ?: if (genres.contains(g)) 65 else 35
                if (genres.contains(g) && existing < 60) 65 else existing
            }
        }
        _affinityMap.value = newAffinity
        prefs.savedAffinityMap = newAffinity

        rebuildDeck()
    }

    fun setMusicProvider(provider: MusicProvider) {
        _musicProvider.value = provider
        prefs.musicProvider = provider
        val supported = provider.supportedGenres(_songLanguages.value)
        _availableDiscoverGenres.value = supported
        if (_selectedDiscoverGenre.value != null && !supported.contains(_selectedDiscoverGenre.value)) {
            _selectedDiscoverGenre.value = null
        }
        invalidateDeckCaches()
        prefetchJob?.cancel()
        isPrefetching = false
        rebuildDeck()
    }

    fun selectDiscoverGenre(genre: Genre?) {
        if (genre != null && !_availableDiscoverGenres.value.contains(genre)) return
        _selectedDiscoverGenre.value = genre
        _activeArtistSeed.value = null
        rebuildDeckJob?.cancel()
        prefetchJob?.cancel()
        isPrefetching = false
        consecutiveEmptyPrefetches = 0
        audioEngine.stop()

        val activeProvider = _musicProvider.value
        val cacheKey = deckCacheKey(activeProvider, genre, seedArtist = null)
        val memSnapshot = synchronized(deckCacheLock) { deckCache[cacheKey] }
        if (!memSnapshot.isNullOrEmpty()) {
            val fastFiltered = filterEligibleCachedTracks(memSnapshot)
            if (fastFiltered.isNotEmpty()) {
                _activeDeck.value = fastFiltered
                _currentIndex.value = 0
                _isLoadingDeck.value = false
                _apiErrorMessage.value = null
                _deckGeneration.value++
                fastFiltered.firstOrNull()?.let { audioEngine.playTrack(it) }
                verifyUpcomingYtmBuffer()
                ensurePrefetchIfNeeded()
                return
            }
        }

        rebuildDeckJob = viewModelScope.launch(safeBgExceptionHandler) {
            _isLoadingDeck.value = true
            try {
                val diskFiltered = withContext(Dispatchers.IO) {
                    val diskRaw = prefs.getCachedDeck(cacheKey)
                    val eligible = filterEligibleCachedTracks(diskRaw)
                    YouTubeMusicProvider.filterPlayableTracksBeforeDisplay(eligible, maxVerifyCount = 4)
                }
                if (!coroutineContext.isActive || deckCacheKey() != cacheKey) return@launch

                if (diskFiltered.isNotEmpty()) {
                    synchronized(deckCacheLock) { deckCache[cacheKey] = diskFiltered }
                    _activeDeck.value = diskFiltered
                    _currentIndex.value = 0
                    _isLoadingDeck.value = false
                    _apiErrorMessage.value = null
                    _deckGeneration.value++
                    diskFiltered.firstOrNull()?.let { audioEngine.playTrack(it) }
                    verifyUpcomingYtmBuffer()
                    ensurePrefetchIfNeeded()
                } else {
                    executeRebuildDeck()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _isLoadingDeck.value = false
            }
        }
    }

    // --- Track Search & Radio Seeding inside Discover ---

    fun openDiscoverSearch() {
        _discoverSearch.value = _discoverSearch.value.copy(isOpen = true, errorMessage = null)
    }

    fun closeDiscoverSearch() {
        searchDebounceJob?.cancel()
        searchJob?.cancel()
        _discoverSearch.value = _discoverSearch.value.copy(isOpen = false, isSearching = false)
    }

    fun updateDiscoverSearchQuery(query: String) {
        _discoverSearch.value = _discoverSearch.value.copy(query = query, errorMessage = null)
        searchDebounceJob?.cancel()
        if (query.isBlank()) {
            searchJob?.cancel()
            _discoverSearch.value = _discoverSearch.value.copy(isSearching = false, results = emptyList())
            return
        }
        val trimmed = query.trim()
        if (trimmed.length >= 2) {
            searchDebounceJob = viewModelScope.launch {
                delay(450L)
                executeDiscoverSearch(trimmed)
            }
        }
    }

    fun executeDiscoverSearch(queryOverride: String? = null) {
        val rawQuery = (queryOverride ?: _discoverSearch.value.query).trim()
        if (rawQuery.isEmpty()) return
        searchDebounceJob?.cancel()
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _discoverSearch.value = _discoverSearch.value.copy(
                query = rawQuery,
                isOpen = true,
                isSearching = true,
                errorMessage = null
            )
            val activeProv = _musicProvider.value
            val searchProviders = if (activeProv == MusicProvider.AUTO) {
                MusicProvider.selectableSources
            } else {
                listOf(activeProv)
            }
            val response = TrackSearchService.searchAllProviders(
                query = rawQuery,
                languages = _songLanguages.value,
                limitPerProvider = 10,
                providers = searchProviders
            )
            val filtered = response.results.filter { recommendationEngine.passesContentAndKeywordFilters(it.primaryTrack) }
            val errMsg = when {
                filtered.isNotEmpty() -> null
                !response.anyProviderResponded && !connectivityObserver.checkCurrentlyOnline() ->
                    "No internet connection. Reconnect to search across providers."
                !response.anyProviderResponded ->
                    response.providerErrors.values.firstOrNull() ?: "Search failed across providers."
                else -> "No matching tracks found for \"$rawQuery\"."
            }
            _discoverSearch.value = _discoverSearch.value.copy(
                isSearching = false,
                results = filtered,
                errorMessage = errMsg
            )
        }
    }

    fun previewSearchGroup(group: TrackSearchGroup) {
        val playable = group.bestPlayableTrack()
        val playing = audioEngine.currentTrack.value
        if (playing?.id == playable.id) {
            audioEngine.togglePlayPause()
        } else {
            audioEngine.playTrack(playable)
        }
    }

    fun playSearchTrackOnDeck(group: TrackSearchGroup) {
        val targetTrack = group.bestPlayableTrack()
        _discoverSearch.value = _discoverSearch.value.copy(isOpen = false, isSearching = false)
        _activeArtistSeed.value = null

        val updatedAff = _affinityMap.value.toMutableMap()
        recommendationEngine.recordExplicitSearchOrRadioIntent(targetTrack, updatedAff)
        _affinityMap.value = updatedAff
        viewModelScope.launch(Dispatchers.IO) {
            prefs.savedAffinityMap = updatedAff
        }

        val curList = _activeDeck.value.toMutableList()
        val curIdx = _currentIndex.value.coerceIn(0, curList.size)
        val existingIdx = curList.indexOfFirst { it.isSameSongAs(targetTrack) }
        if (existingIdx >= 0) {
            curList.removeAt(existingIdx)
        }
        val insertAt = curIdx.coerceAtMost(curList.size)
        curList.add(insertAt, targetTrack)
        _activeDeck.value = curList
        _currentIndex.value = insertAt
        _isLoadingDeck.value = false
        _apiErrorMessage.value = null
        _deckGeneration.value++
        audioEngine.playTrack(targetTrack)
    }

    fun seedDiscoverFromTrack(track: Track) {
        val seedArtist = track.displayArtists().firstOrNull()?.takeIf { it.isNotBlank() } ?: track.artist
        _discoverSearch.value = _discoverSearch.value.copy(isOpen = false, isSearching = false)
        _activeArtistSeed.value = seedArtist
        _selectedDiscoverGenre.value = null

        val updatedAff = _affinityMap.value.toMutableMap()
        recommendationEngine.recordExplicitSearchOrRadioIntent(track, updatedAff)
        _affinityMap.value = updatedAff
        viewModelScope.launch(Dispatchers.IO) {
            prefs.savedAffinityMap = updatedAff
        }

        rebuildDeck()
    }

    fun clearArtistRadioSeed() {
        if (_activeArtistSeed.value == null) return
        _activeArtistSeed.value = null
        rebuildDeck()
    }

    // --- Deck Building & Prefetch ---

    fun rebuildDeck() {
        rebuildDeckJob?.cancel()
        prefetchJob?.cancel()
        isPrefetching = false
        consecutiveEmptyPrefetches = 0
        _shouldAnimateDeckEntrance.value = true
        rebuildDeckJob = viewModelScope.launch(safeBgExceptionHandler) {
            executeRebuildDeck()
        }
    }

    private suspend fun executeRebuildDeck() {
        _isLoadingDeck.value = true
        _apiErrorMessage.value = null
        _networkWarning.value = null
        audioEngine.clearStreamingError()
        try {
            val currentAffinity = _affinityMap.value.toMutableMap()
            recommendationEngine.applyPassiveDecay(currentAffinity, _history.value)
            if (currentAffinity != _affinityMap.value) {
                _affinityMap.value = currentAffinity
                withContext(Dispatchers.IO) {
                    prefs.savedAffinityMap = currentAffinity
                }
            }

            val isColdStart = prefs.totalSwipesCount < 5
            val activeProvider = _musicProvider.value
            val queryGenre = _selectedDiscoverGenre.value
            val activeSeed = _activeArtistSeed.value
            val activeKey = deckCacheKey(activeProvider, queryGenre, activeSeed)
            val isItunes = activeProvider == MusicProvider.ITUNES

            val secondaryGenre = if (queryGenre == null && activeSeed == null) {
                val avail = _availableDiscoverGenres.value
                val ranked = _affinityMap.value.entries
                    .sortedByDescending { it.value }
                    .map { it.key }
                    .filter { avail.contains(it) }
                    .ifEmpty { avail }
                ranked.firstOrNull()
            } else null

            var rankedDeck = emptyList<Track>()
            var lastErrorMsg: String? = null
            val maxAttempts = 3

            for (attempt in 1..maxAttempts) {
                if (!currentCoroutineContext().isActive || deckCacheKey() != activeKey) return
                if (!connectivityObserver.checkCurrentlyOnline()) {
                    lastErrorMsg = "You're offline. Songs will load automatically once internet returns."
                    break
                }

                if (attempt == maxAttempts) {
                    clearExhaustedQueryTerms()
                }
                val currentPage = nextPageForKey(activeKey)
                val exclusionFilter = recommendationEngine.buildDiscoveryExclusionFilter(
                    history = _history.value,
                    exhaustedQueryTerms = getExhaustedQueryTermsSnapshot()
                )
                val preferredArtists = if (activeSeed == null) {
                    recommendationEngine.getTopLikedArtists(4)
                } else {
                    emptyList()
                }
                val languageAffinitySnapshot = recommendationEngine.getLanguageAffinitiesSnapshot()
                val styleAffinitySnapshot = recommendationEngine.getStyleAffinitiesSnapshot()

                // When "All" is selected, blend both general and category-specific queries so "All" stays populated
                val primaryResult = withContext(Dispatchers.IO) {
                    MusicApiService.fetchTracksWithStatus(
                        genre = queryGenre,
                        languages = _songLanguages.value,
                        provider = activeProvider,
                        limit = if (isItunes) 35 else 25,
                        isColdStart = isColdStart,
                        artistSeed = activeSeed,
                        page = currentPage,
                        exclusionFilter = exclusionFilter,
                        preferredArtists = preferredArtists,
                        languageAffinities = languageAffinitySnapshot,
                        styleAffinities = styleAffinitySnapshot
                    )
                }
                if (!currentCoroutineContext().isActive || deckCacheKey() != activeKey) return

                if (primaryResult.filteredRatio >= 0.75f && queryGenre != null) {
                    recordExhaustedQueryTerm(primaryResult.queryTermUsed)
                }

                val isRateLimitedPrimary = primaryResult.errorMessage?.contains("rate limit", ignoreCase = true) == true ||
                    primaryResult.errorMessage?.contains("cooldown", ignoreCase = true) == true

                val categoryGenreForAll = if (queryGenre == null && activeSeed == null) {
                    val avail = _availableDiscoverGenres.value
                    val ranked = _affinityMap.value.entries
                        .sortedByDescending { it.value }
                        .map { it.key }
                        .filter { avail.contains(it) }
                        .ifEmpty { avail }
                    ranked.getOrNull((currentPage - 1) % ranked.size.coerceAtLeast(1)) ?: secondaryGenre
                } else null

                val shouldFetchCategory = !isRateLimitedPrimary &&
                    connectivityObserver.checkCurrentlyOnline() &&
                    ((categoryGenreForAll != null && (!isItunes || primaryResult.tracks.size < 10)) ||
                        (!isItunes && secondaryGenre != null && attempt == 1 && primaryResult.tracks.size < 10))

                val supplementalGenre = categoryGenreForAll ?: secondaryGenre
                val secondaryResult = if (shouldFetchCategory && supplementalGenre != null) {
                    withContext(Dispatchers.IO) {
                        MusicApiService.fetchTracksWithStatus(
                            genre = supplementalGenre,
                            languages = _songLanguages.value,
                            provider = activeProvider,
                            limit = 18,
                            isColdStart = false,
                            artistSeed = null,
                            page = currentPage,
                            exclusionFilter = exclusionFilter,
                            preferredArtists = preferredArtists,
                            languageAffinities = languageAffinitySnapshot,
                            styleAffinities = styleAffinitySnapshot
                        )
                    }
                } else null

                if (!currentCoroutineContext().isActive || deckCacheKey() != activeKey) return

                val warning = primaryResult.warningMessage ?: secondaryResult?.warningMessage
                if (warning != null) _networkWarning.value = warning
                val primaryError = primaryResult.errorMessage ?: secondaryResult?.errorMessage
                if (primaryError != null) lastErrorMsg = primaryError

                val seenSnapshot = getSessionSeenKeysSnapshot()
                val totalSwipesSnapshot = prefs.totalSwipesCount
                val onboardingGenresSnapshot = prefs.selectedGenres
                val built = withContext(Dispatchers.Default) {
                    val rawCandidates = primaryResult.tracks + (secondaryResult?.tracks ?: emptyList())
                    val allCandidates = mutableListOf<Track>()
                    val seenFingerprints = mutableListOf<SongFingerprint>()
                    for (cand in rawCandidates) {
                        val key = normalizeTrackKey(cand.title, cand.artist, cand.album)
                        if (seenSnapshot.contains(key)) continue
                        val fp = SongFingerprint.from(cand)
                        if (seenFingerprints.none { it.matches(fp) }) {
                            allCandidates.add(cand)
                            seenFingerprints.add(fp)
                        }
                    }

                    val finalPool = if (allCandidates.isNotEmpty()) allCandidates else rawCandidates.distinctBy { it.id }
                    if (finalPool.isEmpty()) return@withContext emptyList<Track>()

                    recommendationEngine.buildDeck(
                        candidates = finalPool,
                        history = _history.value,
                        selectedLanguages = _songLanguages.value,
                        genreAffinityMap = _affinityMap.value,
                        targetSize = 25,
                        totalSwipes = totalSwipesSnapshot,
                        languageAffinityMap = languageAffinitySnapshot,
                        styleAffinityMap = styleAffinitySnapshot,
                        onboardingGenres = onboardingGenresSnapshot
                    )
                }

                if (built.isNotEmpty()) {
                    val verifiedBuilt = withContext(Dispatchers.IO) {
                        YouTubeMusicProvider.filterPlayableTracksBeforeDisplay(built, maxVerifyCount = 5)
                    }
                    if (!currentCoroutineContext().isActive || deckCacheKey() != activeKey) return
                    if (verifiedBuilt.isNotEmpty()) {
                        rankedDeck = verifiedBuilt
                        _networkWarning.value = warning
                        break
                    } else if (lastErrorMsg == null) {
                        lastErrorMsg = "Filtered unavailable YouTube Music items."
                    }
                }

                val isRateLimited = isRateLimitedPrimary ||
                    lastErrorMsg?.contains("rate limit", ignoreCase = true) == true ||
                    lastErrorMsg?.contains("cooldown", ignoreCase = true) == true
                if (isRateLimited) {
                    _networkWarning.value = lastErrorMsg
                    break
                }

                if (attempt < maxAttempts) {
                    _networkWarning.value = lastErrorMsg
                        ?: "Searching ${activeSeed ?: queryGenre?.displayName ?: activeProvider.displayName}..."
                    val retryDelayMs = if (attempt == 1) 1200L else 2200L
                    delay(retryDelayMs)
                }
            }

        if (!currentCoroutineContext().isActive || deckCacheKey() != activeKey) return

        if (rankedDeck.isEmpty()) {
            _activeDeck.value = emptyList()
            _currentIndex.value = 0
            _apiErrorMessage.value = lastErrorMsg
                ?: "No fresh ${activeSeed ?: queryGenre?.displayName ?: ""} songs matched right now. Switch chips or tap Retry."
            _isLoadingDeck.value = false
            audioEngine.stop()
            return
        }

            swipeUndoStack.clear()
            _canUndoSwipe.value = false
            for (track in rankedDeck) {
                recordSessionSeenKey(normalizeTrackKey(track.title, track.artist, track.album))
            }
            synchronized(deckCacheLock) { deckCache[activeKey] = rankedDeck }

            _activeDeck.value = rankedDeck
            _currentIndex.value = 0
            _isLoadingDeck.value = false
            _deckGeneration.value++
            persistRemainingDeck(activeKey)

            val firstTrack = rankedDeck.firstOrNull()
            if (firstTrack != null) {
                audioEngine.playTrack(firstTrack)
                prewarmUpcomingAudioIfReady()
            } else {
                audioEngine.stop()
            }

            ensurePrefetchIfNeeded()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            _apiErrorMessage.value = _apiErrorMessage.value ?: "Unable to load songs right now. Please tap Retry."
        } finally {
            _isLoadingDeck.value = false
        }
    }

    fun onSwipe(direction: SwipeDirection) {
        val currentTrack = currentTrack ?: return
        val prevSwipes = prefs.totalSwipesCount
        val prevGenreScore = _affinityMap.value[currentTrack.genre]
        val listenContext = audioEngine.captureListenContext(currentTrack.id)
        val prevArtistSnaps = recommendationEngine.snapshotArtistsForTrack(currentTrack)
        val prevLangSnap = recommendationEngine.snapshotLanguageForTrack(currentTrack)
        val prevStyleSnaps = recommendationEngine.snapshotStylesForTrack(currentTrack)
        val item = SwipeHistoryItem(
            track = currentTrack,
            direction = direction,
            index = _currentIndex.value,
            previousGenreScore = prevGenreScore,
            previousTotalSwipes = prevSwipes,
            previousArtistSnapshots = prevArtistSnaps,
            previousLanguageAffinity = prevLangSnap,
            previousStyleSnapshots = prevStyleSnaps
        )
        if (swipeUndoStack.size >= 5) {
            swipeUndoStack.removeFirst()
        }
        swipeUndoStack.addLast(item)
        _canUndoSwipe.value = swipeUndoStack.isNotEmpty()

        val newTotalSwipes = prevSwipes + 1
        recordSessionSeenKey(normalizeTrackKey(currentTrack.title, currentTrack.artist, currentTrack.album))

        val historyRecord = HistoryRecord(
            trackId = currentTrack.id,
            action = direction,
            timestamp = System.currentTimeMillis(),
            provider = currentTrack.provider,
            title = currentTrack.title,
            artist = currentTrack.artist,
            genre = currentTrack.genre,
            artworkUrl = currentTrack.artworkUrl,
            previewUrl = currentTrack.previewUrl,
            album = currentTrack.album,
            language = currentTrack.language
        )
        val newHistory = _history.value.toMutableMap()
        newHistory[currentTrack.id] = historyRecord
        _history.value = newHistory

        val currentAffinity = _affinityMap.value.toMutableMap()
        recommendationEngine.onTrackInteraction(currentTrack, direction, currentAffinity, listenContext)
        _affinityMap.value = currentAffinity

        var savedTrackToPersist: Track? = null
        if (direction == SwipeDirection.LIKE || direction == SwipeDirection.BOOKMARK_INAPP) {
            val savedTrack = currentTrack.copy(savedAtTimestamp = System.currentTimeMillis())
            _inAppSaved.value = listOf(savedTrack) + _inAppSaved.value.filter { it.id != currentTrack.id }
            savedTrackToPersist = savedTrack
        }

        viewModelScope.launch(Dispatchers.IO + safeBgExceptionHandler) {
            try {
                prefs.totalSwipesCount = newTotalSwipes
                prefs.recordHistory(historyRecord)
                prefs.savedAffinityMap = currentAffinity
                savedTrackToPersist?.let { prefs.addSavedTrack(it) }
            } catch (_: Throwable) {
            }
        }

        _currentIndex.value = _currentIndex.value + 1

        val activeKey = deckCacheKey()
        trimConsumedMemoryAfterSwipe(activeKey)
        val trimmedIndex = _currentIndex.value
        val remainingList = _activeDeck.value.drop(trimmedIndex)
        synchronized(deckCacheLock) { deckCache[activeKey] = remainingList }
        persistRemainingDeck(activeKey)

        val nextTrack = _activeDeck.value.getOrNull(trimmedIndex)
        if (nextTrack != null) {
            // Audio ready collector triggers prewarmTracks once current track buffers
            audioEngine.playTrack(nextTrack)
        } else {
            audioEngine.stop()
        }

        val remainingTracks = _activeDeck.value.size - trimmedIndex
        if (remainingTracks <= 0 && !_isLoadingDeck.value) {
            rebuildDeck()
        } else {
            verifyUpcomingYtmBuffer()
            ensurePrefetchIfNeeded()
        }
    }

    fun undoLastSwipe() {
        val last = swipeUndoStack.lastOrNull() ?: return
        if (_currentIndex.value <= 0 || last.index < 0 || last.index >= _activeDeck.value.size) return
        swipeUndoStack.removeLast()

        _currentIndex.value = last.index
        removeSessionSeenKey(normalizeTrackKey(last.track.title, last.track.artist, last.track.album))

        val newHist = _history.value.toMutableMap()
        newHist.remove(last.track.id)
        _history.value = newHist

        val revertedAffinity = _affinityMap.value.toMutableMap()
        recommendationEngine.revertTrackInteraction(
            track = last.track,
            direction = last.direction,
            currentAffinityMap = revertedAffinity,
            previousGenreScore = last.previousGenreScore,
            previousArtistSnapshots = last.previousArtistSnapshots,
            previousLanguageSnapshot = last.previousLanguageAffinity,
            previousStyleSnapshots = last.previousStyleSnapshots
        )
        _affinityMap.value = revertedAffinity

        val wasSaved = last.direction == SwipeDirection.LIKE || last.direction == SwipeDirection.BOOKMARK_INAPP
        if (wasSaved) {
            _inAppSaved.value = _inAppSaved.value.filter { it.id != last.track.id }
        }

        viewModelScope.launch(Dispatchers.IO + safeBgExceptionHandler) {
            try {
                prefs.totalSwipesCount = last.previousTotalSwipes
                prefs.savedAffinityMap = revertedAffinity
                prefs.deleteHistoryRecord(last.track.id)
                if (wasSaved) prefs.removeSavedTrack(last.track.id)
            } catch (_: Throwable) {
            }
        }

        val activeKey = deckCacheKey()
        synchronized(deckCacheLock) { deckCache[activeKey] = _activeDeck.value.drop(last.index) }
        persistRemainingDeck(activeKey)

        audioEngine.playTrack(last.track)
        _canUndoSwipe.value = swipeUndoStack.isNotEmpty()
        _libraryRevision.value++
    }

    private fun ensurePrefetchIfNeeded() {
        val remainingTracks = _activeDeck.value.size - _currentIndex.value
        if (remainingTracks in 1..12 && !_isLoadingDeck.value) {
            prefetchNextBatch()
        }
    }

    private fun prefetchNextBatch() {
        if (isPrefetching || !connectivityObserver.checkCurrentlyOnline()) return
        val expectedKey = deckCacheKey()
        val activeProvider = _musicProvider.value
        val activeGenre = _selectedDiscoverGenre.value
        val activeSeed = _activeArtistSeed.value
        val remainingBeforeFetch = _activeDeck.value.size - _currentIndex.value
        isPrefetching = true
        prefetchJob = viewModelScope.launch(safeBgExceptionHandler) {
            var addedTracksCount = 0
            try {
                val isColdStart = prefs.totalSwipesCount < 5
                val isItunes = activeProvider == MusicProvider.ITUNES
                val maxAttempts = when {
                    remainingBeforeFetch <= 5 -> 5
                    isItunes -> 3
                    else -> 4
                }
                if (remainingBeforeFetch <= 5) {
                    clearExhaustedQueryTerms()
                    if (consecutiveEmptyPrefetches >= 1) {
                        trimOldestSessionSeenKeys(keepFraction = 0.45f)
                    }
                }

                for (attempt in 1..maxAttempts) {
                    if (!coroutineContext.isActive || deckCacheKey() != expectedKey) break
                    val prefetchPage = nextPageForKey(expectedKey)
                    val exclusionFilter = recommendationEngine.buildDiscoveryExclusionFilter(
                        history = _history.value,
                        exhaustedQueryTerms = if (attempt >= maxAttempts - 1 || remainingBeforeFetch <= 5) {
                            emptySet()
                        } else {
                            getExhaustedQueryTermsSnapshot()
                        }
                    )
                    val preferredArtists = if (activeSeed == null) {
                        recommendationEngine.getTopLikedArtists(4)
                    } else {
                        emptyList()
                    }
                    val languageAffinitySnapshot = recommendationEngine.getLanguageAffinitiesSnapshot()
                    val styleAffinitySnapshot = recommendationEngine.getStyleAffinitiesSnapshot()

                    val queryGenreForAttempt = if (activeGenre == null && activeSeed == null && attempt >= 2) {
                        val avail = _availableDiscoverGenres.value
                        avail.getOrNull((prefetchPage - 1) % avail.size.coerceAtLeast(1))
                    } else {
                        activeGenre
                    }
                    val result = withContext(Dispatchers.IO) {
                        MusicApiService.fetchTracksWithStatus(
                            genre = queryGenreForAttempt,
                            languages = _songLanguages.value,
                            provider = activeProvider,
                            limit = if (isItunes) 30 else 25,
                            isColdStart = isColdStart,
                            artistSeed = activeSeed,
                            page = prefetchPage,
                            exclusionFilter = exclusionFilter,
                            preferredArtists = preferredArtists,
                            languageAffinities = languageAffinitySnapshot,
                            styleAffinities = styleAffinitySnapshot
                        )
                    }
                    if (result.filteredRatio >= 0.75f && queryGenreForAttempt != null) {
                        recordExhaustedQueryTerm(result.queryTermUsed)
                    }

                    if (!coroutineContext.isActive || deckCacheKey() != expectedKey) break
                    if (result.warningMessage != null) _networkWarning.value = result.warningMessage
                    if (result.errorMessage != null && result.tracks.isEmpty()) {
                        val isCooldown = result.errorMessage.contains("rate limit", ignoreCase = true) ||
                            result.errorMessage.contains("cooldown", ignoreCase = true)
                        if (isCooldown) break
                        if (attempt == maxAttempts && _activeDeck.value.size - _currentIndex.value <= 1) {
                            _apiErrorMessage.value = result.errorMessage
                        }
                        continue
                    }

                    val existingTracks = _activeDeck.value
                    val historySnapshot = _history.value.values
                    val seenSnapshot = getSessionSeenKeysSnapshot()
                    val totalSwipesSnapshot = prefs.totalSwipesCount
                    val onboardingGenresSnapshot = prefs.selectedGenres
                    val relaxSeenCheck = attempt >= 2 || remainingBeforeFetch <= 5
                    val newUnique = withContext(Dispatchers.Default) {
                        val ranked = recommendationEngine.buildDeck(
                            candidates = result.tracks,
                            history = _history.value,
                            selectedLanguages = _songLanguages.value,
                            genreAffinityMap = _affinityMap.value,
                            targetSize = 20,
                            totalSwipes = totalSwipesSnapshot,
                            languageAffinityMap = languageAffinitySnapshot,
                            styleAffinityMap = styleAffinitySnapshot,
                            onboardingGenres = onboardingGenresSnapshot
                        )
                        val existingFps = existingTracks.map { SongFingerprint.from(it) }
                        val historyFps = historySnapshot.map { SongFingerprint.from(it) }
                        val strict = ranked.filter { cand ->
                            val key = normalizeTrackKey(cand.title, cand.artist, cand.album)
                            if (!relaxSeenCheck && seenSnapshot.contains(key)) return@filter false
                            val candFp = SongFingerprint.from(cand)
                            existingFps.none { it.matches(candFp) } && historyFps.none { it.matches(candFp) }
                        }
                        if (strict.isNotEmpty() || !relaxSeenCheck) {
                            strict
                        } else {
                            ranked.filter { cand ->
                                val candFp = SongFingerprint.from(cand)
                                existingFps.none { it.matches(candFp) } && historyFps.none { it.matches(candFp) }
                            }
                        }
                    }

                    val verifiedUnique = if (newUnique.any { it.provider == MusicProvider.YOUTUBE_MUSIC }) {
                        withContext(Dispatchers.IO) {
                            YouTubeMusicProvider.filterPlayableTracksBeforeDisplay(newUnique, maxVerifyCount = 3)
                        }
                    } else {
                        newUnique
                    }
                    if (!coroutineContext.isActive || deckCacheKey() != expectedKey) break

                    if (verifiedUnique.isNotEmpty()) {
                        for (track in verifiedUnique) {
                            recordSessionSeenKey(normalizeTrackKey(track.title, track.artist, track.album))
                        }
                        val updatedDeck = _activeDeck.value + verifiedUnique
                        _activeDeck.value = updatedDeck
                        synchronized(deckCacheLock) { deckCache[expectedKey] = updatedDeck.drop(_currentIndex.value) }
                        persistRemainingDeck(expectedKey)
                        addedTracksCount += verifiedUnique.size
                        consecutiveEmptyPrefetches = 0
                        prewarmUpcomingAudioIfReady()
                        val currentRemaining = updatedDeck.size - _currentIndex.value
                        if (currentRemaining >= 8) break
                    }
                }
                if (addedTracksCount == 0) {
                    consecutiveEmptyPrefetches++
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                consecutiveEmptyPrefetches++
            } finally {
                isPrefetching = false
                val postRemaining = _activeDeck.value.size - _currentIndex.value
                if (postRemaining in 1..5 &&
                    !_isLoadingDeck.value &&
                    deckCacheKey() == expectedKey &&
                    connectivityObserver.checkCurrentlyOnline() &&
                    consecutiveEmptyPrefetches < 4
                ) {
                    viewModelScope.launch(safeBgExceptionHandler) {
                        delay(250L)
                        ensurePrefetchIfNeeded()
                    }
                }
            }
        }
    }

    // --- Library & Filter Actions ---

    fun blockArtist(artist: String) {
        val cleanArtist = artist.trim()
        if (cleanArtist.isBlank()) return
        prefs.blockArtist(cleanArtist)
        _blockedArtists.value = prefs.blockedArtists
        recordExhaustedQueryTerm(cleanArtist)
        MusicApiService.clearAllCaches()
        invalidateDeckCaches()

        if (_activeArtistSeed.value?.equals(cleanArtist, ignoreCase = true) == true) {
            _activeArtistSeed.value = null
            rebuildDeck()
            return
        }

        val idx = _currentIndex.value
        val previousCurrentId = _activeDeck.value.getOrNull(idx)?.id
        val prefix = _activeDeck.value.take(idx)
        val filteredSuffix = _activeDeck.value.drop(idx).filter { track ->
            val blockedMatch = track.artist.contains(cleanArtist, ignoreCase = true) ||
                track.displayArtists().any { it.equals(cleanArtist, ignoreCase = true) }
            !blockedMatch && recommendationEngine.passesContentAndKeywordFilters(track)
        }
        val updatedDeck = prefix + filteredSuffix
        _activeDeck.value = updatedDeck
        val activeKey = deckCacheKey()
        synchronized(deckCacheLock) { deckCache[activeKey] = filteredSuffix }
        persistRemainingDeck(activeKey)

        val newCurrent = updatedDeck.getOrNull(idx)
        if (newCurrent == null) {
            rebuildDeck()
        } else if (newCurrent.id != previousCurrentId) {
            audioEngine.playTrack(newCurrent)
            ensurePrefetchIfNeeded()
        }
    }

    fun unblockArtist(artist: String) {
        prefs.unblockArtist(artist.trim())
        _blockedArtists.value = prefs.blockedArtists
    }

    fun removeTrackFromLibrary(track: Track) {
        val wasInApp = _inAppSaved.value.any { it.id == track.id }
        val histRecord = _history.value[track.id]
        lastRemovedLibraryItem = RemovedLibraryTrack(track, wasInApp, histRecord)
        _canUndoLibraryRemoval.value = true

        _inAppSaved.value = _inAppSaved.value.filter { it.id != track.id }
        val newHist = _history.value.toMutableMap()
        newHist.remove(track.id)
        _history.value = newHist
        val remainingSwipes = newHist.size
        _libraryRevision.value++

        viewModelScope.launch(Dispatchers.IO) {
            prefs.removeSavedTrack(track.id)
            prefs.deleteHistoryRecord(track.id)
            prefs.totalSwipesCount = remainingSwipes
        }
    }

    fun undoRemoveFromLibrary() {
        val item = lastRemovedLibraryItem ?: return
        if (item.wasInApp) {
            _inAppSaved.value = listOf(item.track) + _inAppSaved.value.filter { it.id != item.track.id }
        }
        if (item.historyRecord != null) {
            val newHist = _history.value.toMutableMap()
            newHist[item.track.id] = item.historyRecord
            _history.value = newHist
        }
        val restoredSwipes = _history.value.size
        _libraryRevision.value++
        lastRemovedLibraryItem = null
        _canUndoLibraryRemoval.value = false

        viewModelScope.launch(Dispatchers.IO) {
            if (item.wasInApp) prefs.addSavedTrack(item.track)
            if (item.historyRecord != null) prefs.recordHistory(item.historyRecord)
            prefs.totalSwipesCount = restoredSwipes
        }
    }

    fun dismissLibraryUndo() {
        lastRemovedLibraryItem = null
        _canUndoLibraryRemoval.value = false
    }

    fun setFilterRemix(enabled: Boolean) {
        _filterRemix.value = enabled
        prefs.filterRemix = enabled
        invalidateDeckCaches()
        rebuildDeck()
    }

    fun setFilterAcoustic(enabled: Boolean) {
        _filterAcoustic.value = enabled
        prefs.filterAcoustic = enabled
        invalidateDeckCaches()
        rebuildDeck()
    }

    fun setFilterDiffVers(enabled: Boolean) {
        _filterDiffVers.value = enabled
        prefs.filterDiffVers = enabled
        invalidateDeckCaches()
        rebuildDeck()
    }

    fun setFilterTrending(enabled: Boolean) {
        _filterTrending.value = enabled
        prefs.filterTrending = enabled
        invalidateDeckCaches()
        rebuildDeck()
    }

    fun addBlockedKeyword(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        prefs.addBlockedKeyword(trimmed)
        _blockedKeywords.value = prefs.blockedKeywords
        invalidateDeckCaches()
        rebuildDeck()
    }

    fun removeBlockedKeyword(keyword: String) {
        prefs.removeBlockedKeyword(keyword)
        _blockedKeywords.value = prefs.blockedKeywords
        invalidateDeckCaches()
        rebuildDeck()
    }

    fun unbanTrack(trackId: String) {
        val newHist = _history.value.toMutableMap()
        newHist.remove(trackId)
        _history.value = newHist
        val remainingSwipes = newHist.size
        _libraryRevision.value++
        invalidateDeckCaches()
        viewModelScope.launch(Dispatchers.IO) {
            prefs.deleteHistoryRecord(trackId)
            prefs.totalSwipesCount = remainingSwipes
        }
        rebuildDeck()
    }

    fun rediscoverTrack(trackId: String) {
        val newHist = _history.value.toMutableMap()
        newHist.remove(trackId)
        _history.value = newHist
        _libraryRevision.value++
        invalidateDeckCaches()
        viewModelScope.launch(Dispatchers.IO) { prefs.deleteHistoryRecord(trackId) }
        rebuildDeck()
    }

    private fun persistResolvedTrackPreview(trackId: String, resolvedUrl: String) {
        val currentSaved = _inAppSaved.value
        val idx = currentSaved.indexOfFirst { it.id == trackId && it.previewUrl.isNullOrBlank() }
        if (idx >= 0) {
            val updatedTrack = currentSaved[idx].copy(previewUrl = resolvedUrl)
            _inAppSaved.value = currentSaved.toMutableList().apply { set(idx, updatedTrack) }
            viewModelScope.launch(Dispatchers.IO) {
                prefs.addSavedTrack(updatedTrack)
            }
        }
    }

    // --- Backup Export & Import ---

    fun exportBackupToWriter(writer: Writer) {
        BackupManager.exportBackupJson(
            writer = writer,
            savedTracks = _inAppSaved.value,
            history = _history.value,
            affinityMap = _affinityMap.value,
            artistAffinities = prefs.savedArtistAffinities,
            blockedArtists = _blockedArtists.value,
            blockedKeywords = _blockedKeywords.value,
            songLanguages = _songLanguages.value,
            selectedGenres = prefs.selectedGenres,
            totalSwipesCount = _history.value.size,
            filterRemix = _filterRemix.value,
            filterAcoustic = _filterAcoustic.value,
            filterDiffVers = _filterDiffVers.value,
            filterTrending = _filterTrending.value,
            languageAffinities = recommendationEngine.getLanguageAffinitiesSnapshot(),
            styleAffinities = recommendationEngine.getStyleAffinitiesSnapshot()
        )
    }

    suspend fun importBackupJson(jsonString: String, mode: ImportMode = ImportMode.MERGE): Result<String> {
        return try {
            val parsed = withContext(Dispatchers.Default) {
                BackupManager.parseBackupJson(jsonString)
            }

            withContext(Dispatchers.IO) {
                if (mode == ImportMode.REPLACE) {
                    prefs.savedHistory = parsed.history
                    prefs.inAppSavedTracks = parsed.savedTracks
                    parsed.affinityMap?.let { prefs.savedAffinityMap = it }
                    parsed.artistAffinities?.let { prefs.savedArtistAffinities = it }
                    parsed.languageAffinities?.let { prefs.savedLanguageAffinities = it }
                    parsed.styleAffinities?.let { prefs.savedStyleAffinities = it }
                    parsed.blockedArtists?.let { prefs.blockedArtists = it }
                    parsed.blockedKeywords?.let { prefs.blockedKeywords = it }
                    parsed.songLanguages?.let { prefs.songLanguages = it }
                    parsed.selectedGenres?.let { prefs.selectedGenres = it }
                    parsed.totalSwipesCount?.let { prefs.totalSwipesCount = it }
                } else {
                    if (parsed.savedTracks.isNotEmpty()) prefs.dbHelper.insertSavedTracks(parsed.savedTracks)
                    if (parsed.history.isNotEmpty()) prefs.dbHelper.insertHistoryMap(parsed.history)
                    parsed.affinityMap?.let { incoming ->
                        val merged = prefs.savedAffinityMap.toMutableMap().apply { putAll(incoming) }
                        prefs.savedAffinityMap = merged
                    }
                    parsed.artistAffinities?.let { incoming ->
                        val merged = prefs.savedArtistAffinities.toMutableMap().apply { putAll(incoming) }
                        prefs.savedArtistAffinities = merged
                    }
                    parsed.languageAffinities?.let { incoming ->
                        val merged = prefs.savedLanguageAffinities.toMutableMap()
                        for ((lang, score) in incoming) {
                            merged[lang] = ((merged[lang] ?: 50) + score) / 2
                        }
                        prefs.savedLanguageAffinities = merged
                    }
                    parsed.styleAffinities?.let { incoming ->
                        val merged = prefs.savedStyleAffinities.toMutableMap()
                        for ((style, score) in incoming) {
                            merged[style] = ((merged[style] ?: 50) + score) / 2
                        }
                        prefs.savedStyleAffinities = merged
                    }
                    parsed.blockedArtists?.let { prefs.blockedArtists = prefs.blockedArtists + it }
                    parsed.blockedKeywords?.let { prefs.blockedKeywords = prefs.blockedKeywords + it }
                    parsed.songLanguages?.let { prefs.songLanguages = prefs.songLanguages + it }
                    parsed.selectedGenres?.let { prefs.selectedGenres = prefs.selectedGenres + it }
                    parsed.totalSwipesCount?.let { prefs.totalSwipesCount = maxOf(prefs.totalSwipesCount, it) }
                }
                parsed.filterRemix?.let { prefs.filterRemix = it }
                parsed.filterAcoustic?.let { prefs.filterAcoustic = it }
                parsed.filterDiffVers?.let { prefs.filterDiffVers = it }
                parsed.filterTrending?.let { prefs.filterTrending = it }
                prefs.clearCachedDeck()
            }

            // Switch to Main to apply all StateFlow updates safely
            val updatedSaved = withContext(Dispatchers.IO) { prefs.inAppSavedTracks }
            val updatedHist = withContext(Dispatchers.IO) { prefs.savedHistory }

            _inAppSaved.value = updatedSaved
            _history.value = updatedHist
            _affinityMap.value = prefs.savedAffinityMap.ifEmpty { defaultOrSavedAffinityMap() }
            _blockedArtists.value = prefs.blockedArtists
            _blockedKeywords.value = prefs.blockedKeywords
            _songLanguages.value = prefs.songLanguages
            _availableDiscoverGenres.value = _musicProvider.value.supportedGenres(_songLanguages.value)
            _filterRemix.value = prefs.filterRemix
            _filterAcoustic.value = prefs.filterAcoustic
            _filterDiffVers.value = prefs.filterDiffVers
            _filterTrending.value = prefs.filterTrending
            recommendationEngine.reloadArtistAffinities()
            synchronized(deckCacheLock) { deckCache.clear() }
            clearSessionSeenKeys()
            _libraryRevision.value++
            rebuildDeck()

            val modeLabel = if (mode == ImportMode.MERGE) "Merged" else "Replaced"
            Result.success("$modeLabel ${parsed.savedTracks.size} tracks and ${parsed.history.size} history records.")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importFromText(text: String, mode: ImportMode = ImportMode.MERGE): Result<String> {
        val trimmed = text.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return importBackupJson(trimmed, mode)
        }
        return try {
            val parsedTracks = withContext(Dispatchers.Default) {
                BackupManager.parsePlainTextTrackList(trimmed)
            }
            if (parsedTracks.isEmpty()) {
                return Result.failure(IllegalArgumentException("No songs found in file."))
            }

            withContext(Dispatchers.IO) {
                if (mode == ImportMode.REPLACE) {
                    prefs.savedHistory = emptyMap()
                    prefs.inAppSavedTracks = parsedTracks
                } else {
                    prefs.dbHelper.insertSavedTracks(parsedTracks)
                }
            }

            val updatedSaved = withContext(Dispatchers.IO) { prefs.inAppSavedTracks }
            if (mode == ImportMode.REPLACE) {
                _history.value = emptyMap()
            }
            _inAppSaved.value = updatedSaved
            _libraryRevision.value++
            val modeLabel = if (mode == ImportMode.MERGE) "Added" else "Replaced with"
            Result.success("$modeLabel ${parsedTracks.size} songs in library.")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Storage / Reset Actions ---

    fun clearCacheOnly() {
        invalidateDeckCaches()
        clearSessionSeenKeys()
        prefetchJob?.cancel()
        isPrefetching = false
        MusicApiService.clearAllCaches()
        audioEngine.clearOfflineCache()
        _audioCacheUsageBytes.value = 0L
        _activeDeck.value = emptyList()
        _currentIndex.value = 0
        audioEngine.stop()
        rebuildDeck()
    }

    fun resetHistoryOnly() {
        val baselineAffinity = Genre.entries.associateWith { g ->
            if (prefs.selectedGenres.contains(g)) 65 else 35
        }
        _history.value = emptyMap()
        _affinityMap.value = baselineAffinity
        recommendationEngine.clearArtistAffinities()
        invalidateDeckCaches()
        clearSessionSeenKeys()
        _libraryRevision.value++

        viewModelScope.launch(Dispatchers.IO) {
            prefs.resetHistoryData()
            prefs.totalSwipesCount = 0
            prefs.savedAffinityMap = baselineAffinity
        }
        rebuildDeck()
    }

    fun resetLikedOnly() {
        val likedIds = _history.value.filterValues { it.action == SwipeDirection.LIKE }.keys.toSet()
        val updatedHist = _history.value.filterValues { it.action != SwipeDirection.LIKE }
        _history.value = updatedHist
        _inAppSaved.value = _inAppSaved.value.filterNot { it.id in likedIds }
        val remainingSwipes = updatedHist.size
        invalidateDeckCaches()
        _libraryRevision.value++

        viewModelScope.launch(Dispatchers.IO) {
            prefs.resetLikedData(likedIds)
            prefs.totalSwipesCount = remainingSwipes
        }
        rebuildDeck()
    }

    fun resetBookmarksOnly() {
        val bookmarkHistIds = _history.value.filterValues { it.action == SwipeDirection.BOOKMARK_INAPP }.keys
        val importedOrBookmarkSavedIds = _inAppSaved.value
            .filter { saved ->
                val action = _history.value[saved.id]?.action
                action == null || action == SwipeDirection.BOOKMARK_INAPP
            }
            .map { it.id }
        val allBookmarkIds = (bookmarkHistIds + importedOrBookmarkSavedIds).toSet()

        val updatedHist = _history.value.filterValues { it.action != SwipeDirection.BOOKMARK_INAPP }
        _history.value = updatedHist
        _inAppSaved.value = _inAppSaved.value.filterNot { it.id in allBookmarkIds }
        val remainingSwipes = updatedHist.size
        invalidateDeckCaches()
        _libraryRevision.value++

        viewModelScope.launch(Dispatchers.IO) {
            prefs.resetBookmarksData(allBookmarkIds)
            prefs.totalSwipesCount = remainingSwipes
        }
        rebuildDeck()
    }

    fun resetDislikedOnly() {
        val updatedHist = _history.value.filterValues { it.action != SwipeDirection.DISLIKE }
        _history.value = updatedHist
        val remainingSwipes = updatedHist.size
        invalidateDeckCaches()
        _libraryRevision.value++
        viewModelScope.launch(Dispatchers.IO) {
            prefs.resetDislikedData()
            prefs.totalSwipesCount = remainingSwipes
        }
        rebuildDeck()
    }

    fun resetSkippedOnly() {
        val updatedHist = _history.value.filterValues { it.action != SwipeDirection.SKIP_NEUTRAL }
        _history.value = updatedHist
        val remainingSwipes = updatedHist.size
        invalidateDeckCaches()
        _libraryRevision.value++
        viewModelScope.launch(Dispatchers.IO) {
            prefs.resetSkippedData()
            prefs.totalSwipesCount = remainingSwipes
        }
        rebuildDeck()
    }

    fun resetAllData() {
        synchronized(deckCacheLock) { deckCache.clear() }
        clearSessionSeenKeys()
        prefetchJob?.cancel()
        isPrefetching = false
        MusicApiService.clearAllCaches()
        audioEngine.clearOfflineCache()
        _history.value = emptyMap()
        _inAppSaved.value = emptyList()
        _blockedArtists.value = emptySet()
        _blockedKeywords.value = emptySet()
        _activeArtistSeed.value = null
        _preferredExternalPlayerPackage.value = null
        _lyricsTranslateTarget.value = LyricsTranslateTarget.HINGLISH
        _lyricsOffsetMs.value = 0
        _lyricsProviderOrder.value = LyricsProvider.entries
        _enabledLyricsProviders.value = LyricsProvider.entries.toSet()
        LyricsRepository.clearCache()
        _isBlurEnabled.value = true
        _blurStrength.value = BlurStrength.BALANCED
        _isPowerSaveEnabled.value = false
        _showUpdatePromptDialog.value = false
        val defaultAffinity = Genre.entries.associateWith { g ->
            if (prefs.selectedGenres.contains(g)) 65 else 35
        }
        _affinityMap.value = defaultAffinity
        recommendationEngine.clearArtistAffinities()
        prefs.clearAllData()
        prefs.savedAffinityMap = defaultAffinity
        _userName.value = ""
        _totalRuntimeSeconds.value = 0L
        runtimeLastFlushedElapsedMs = if (runtimeTickerJob?.isActive == true) {
            android.os.SystemClock.elapsedRealtime()
        } else {
            null
        }
        _isGenreTrendsExpanded.value = false
        _discordConfig.value = DiscordRpcConfig()
        discordRpcManager.logout()
        _libraryRevision.value++
        rebuildDeck()
    }

    override fun onCleared() {
        super.onCleared()
        flushForegroundRuntimeDelta()
        runtimeTickerJob?.cancel()
        connectivityObserver.unregister()
        discordRpcManager.setForegroundActive(false)
        audioEngine.release()
    }
}
