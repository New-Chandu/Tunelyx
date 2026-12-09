package com.chandyou.tunelyx.audio

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import com.chandyou.tunelyx.data.providers.YouTubeMusicProvider
import com.chandyou.tunelyx.model.ListenContext
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.StreamBufferPreset
import com.chandyou.tunelyx.model.Track
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Collections
import kotlin.math.ceil

object AudioCacheManager {
    private const val DEFAULT_CACHE_MAX_BYTES = 120 * 1024 * 1024L
    @Volatile
    private var simpleCache: SimpleCache? = null

    @Synchronized
    fun getCache(context: Context, maxCacheMb: Int = 120): SimpleCache {
        return simpleCache ?: run {
            val cacheFolder = File(context.applicationContext.cacheDir, "tunelyx_audio_cache")
            if (!cacheFolder.exists()) {
                cacheFolder.mkdirs()
            }
            val limitBytes = (maxCacheMb.coerceIn(60, 250).toLong() * 1024L * 1024L)
                .coerceAtLeast(DEFAULT_CACHE_MAX_BYTES / 2)
            val evictor = LeastRecentlyUsedCacheEvictor(limitBytes)
            val databaseProvider = StandaloneDatabaseProvider(context.applicationContext)
            SimpleCache(cacheFolder, evictor, databaseProvider).also {
                simpleCache = it
            }
        }
    }

    fun getCacheUsageBytes(context: Context): Long {
        val cacheFolder = File(context.applicationContext.cacheDir, "tunelyx_audio_cache")
        if (!cacheFolder.exists() || !cacheFolder.isDirectory) return 0L
        var total = 0L
        cacheFolder.walkTopDown().forEach { file ->
            if (file.isFile) {
                total += file.length()
            }
        }
        return total
    }

    @Synchronized
    fun clearCache() {
        simpleCache?.let { cache ->
            try {
                val keys = cache.keys.toList()
                for (key in keys) {
                    try {
                        cache.removeResource(key)
                    } catch (_: Exception) {}
                }
            } catch (_: Exception) {}
        }
    }
}

/**
 * Explicit [LoadControl] forwarder around [DefaultLoadControl] that caps buffered media
 * around 31.5 seconds. Avoids Kotlin `by` delegation because Kotlin does not forward Java
 * `default` interface methods (such as `getBackBufferDurationUs(PlayerId)` in Media3).
 */
internal class PreviewCapLoadControl(
    private val delegate: LoadControl,
    private val maxBufferedPositionUs: Long = (AudioPreviewEngine.MAX_PREVIEW_MS + 1500L) * 1000L
) : LoadControl {

    override fun onPrepared(playerId: PlayerId) {
        delegate.onPrepared(playerId)
    }

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>
    ) {
        delegate.onTracksSelected(parameters, trackGroups, trackSelections)
    }

    override fun onStopped(playerId: PlayerId) {
        delegate.onStopped(playerId)
    }

    override fun onReleased(playerId: PlayerId) {
        delegate.onReleased(playerId)
    }

    override fun getAllocator(): Allocator = delegate.allocator

    override fun getBackBufferDurationUs(playerId: PlayerId): Long =
        delegate.getBackBufferDurationUs(playerId)

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean =
        delegate.retainBackBufferFromKeyframe(playerId)

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        val bufferedEndUs = parameters.playbackPositionUs + parameters.bufferedDurationUs
        if (bufferedEndUs >= maxBufferedPositionUs) {
            return false
        }
        return delegate.shouldContinueLoading(parameters)
    }

    override fun shouldContinuePreloading(
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long
    ): Boolean {
        if (bufferedDurationUs >= maxBufferedPositionUs) {
            return false
        }
        return delegate.shouldContinuePreloading(timeline, mediaPeriodId, bufferedDurationUs)
    }

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
        delegate.shouldStartPlayback(parameters)
}

class AudioPreviewEngine(
    private val context: Context,
    initialBufferPreset: StreamBufferPreset = StreamBufferPreset.BALANCED,
    private var diskCacheLimitMb: Int = 120
) {

    companion object {
        const val MAX_PREVIEW_MS = 30_000L
        private const val PREWARM_BYTES = 131_072L
    }

    private var currentBufferPreset: StreamBufferPreset = initialBufferPreset
    private var exoPlayer: ExoPlayer? = null
    private var progressTrackingJob: Job? = null
    private var slowBufferingJob: Job? = null
    private var prewarmJob: Job? = null
    private var streamLoadJob: Job? = null
    private var hasAttemptedFallback = false
    private val warmedUrls = Collections.synchronizedSet(LinkedHashSet<String>())

    // Listen-dwell telemetry for personalized affinity weighting
    private var telemetryTrackId: String? = null
    private var accumulatedListenMs: Long = 0L
    private var playSegmentStartedElapsedMs: Long = 0L
    private var telemetryDidScrub: Boolean = false
    private var telemetryLoopCount: Int = 0
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
        android.util.Log.e("AudioPreviewEngine", "Coroutine error in audio engine", throwable)
    })

    var onTrackPreviewResolved: ((trackId: String, resolvedUrl: String) -> Unit)? = null
    var onPreviewLoopCompleted: (() -> Unit)? = null

    private val ytmHttpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(YouTubeMusicProvider.YTM_STREAM_USER_AGENT)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8000)
        .setReadTimeoutMs(10000)

    private val defaultHttpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8000)
        .setReadTimeoutMs(10000)

    private val prewarmYtmFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(YouTubeMusicProvider.YTM_STREAM_USER_AGENT)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(4000)
        .setReadTimeoutMs(5000)

    private val prewarmDefaultFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(4000)
        .setReadTimeoutMs(5000)

    private val prewarmRoutingFactory = DataSource.Factory {
        createLazyRoutingDataSource(prewarmYtmFactory, prewarmDefaultFactory)
    }

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isAudioReady = MutableStateFlow(false)
    val isAudioReady: StateFlow<Boolean> = _isAudioReady.asStateFlow()

    private val _activeStreamIsHighlightClip = MutableStateFlow(false)
    val activeStreamIsHighlightClip: StateFlow<Boolean> = _activeStreamIsHighlightClip.asStateFlow()

    private val _resolvedAudioDurationSec = MutableStateFlow(0)
    val resolvedAudioDurationSec: StateFlow<Int> = _resolvedAudioDurationSec.asStateFlow()

    private val _playbackProgress = MutableStateFlow(0f)
    val playbackProgress: StateFlow<Float> = _playbackProgress.asStateFlow()

    private val _secondsRemaining = MutableStateFlow(0)
    val secondsRemaining: StateFlow<Int> = _secondsRemaining.asStateFlow()

    private val _previewDurationMs = MutableStateFlow(0L)
    val previewDurationMs: StateFlow<Long> = _previewDurationMs.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _streamingError = MutableStateFlow<String?>(null)
    val streamingError: StateFlow<String?> = _streamingError.asStateFlow()

    private val _networkWarning = MutableStateFlow<String?>(null)
    val networkWarning: StateFlow<String?> = _networkWarning.asStateFlow()

    fun clearStreamingError() {
        _streamingError.value = null
    }

    fun clearNetworkWarning() {
        _networkWarning.value = null
    }

    init {
        initExoPlayer()
    }

    private fun createLazyRoutingDataSource(
        ytmFactory: DataSource.Factory,
        defaultFactory: DataSource.Factory
    ): DataSource = object : DataSource {
        private var activeSource: DataSource? = null
        private val pendingListeners = mutableListOf<TransferListener>()

        override fun addTransferListener(transferListener: TransferListener) {
            pendingListeners.add(transferListener)
            activeSource?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val uriStr = dataSpec.uri.toString()
            val factory = if (uriStr.contains("googlevideo.com") || uriStr.contains("youtube.com")) {
                DefaultHttpDataSource.Factory()
                    .setUserAgent(YouTubeMusicProvider.userAgentForStreamUrl(uriStr))
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(8000)
                    .setReadTimeoutMs(10000)
            } else {
                defaultFactory
            }
            val created = factory.createDataSource()
            pendingListeners.forEach { created.addTransferListener(it) }
            activeSource = created
            return created.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            activeSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

        override fun getUri(): Uri? = activeSource?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            activeSource?.responseHeaders ?: emptyMap()

        override fun close() {
            activeSource?.close()
            activeSource = null
        }
    }

    fun updateBufferPreset(preset: StreamBufferPreset) {
        if (currentBufferPreset == preset) return
        currentBufferPreset = preset
        val activeTrack = _currentTrack.value
        val wasPlaying = _isPlaying.value
        progressTrackingJob?.cancel()
        slowBufferingJob?.cancel()
        exoPlayer?.release()
        exoPlayer = null
        initExoPlayer()
        if (activeTrack != null && wasPlaying) {
            playTrack(activeTrack)
        }
    }

    private fun initExoPlayer() {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Cap upstream network reads around ~31.5s of audio while applying the selected stream buffer preset
        val baseLoadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                currentBufferPreset.minBufferMs,
                currentBufferPreset.maxBufferMs,
                currentBufferPreset.playbackStartMs,
                currentBufferPreset.rebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .setBackBuffer(0, false)
            .build()

        val previewLoadControl = PreviewCapLoadControl(
            delegate = baseLoadControl,
            maxBufferedPositionUs = (MAX_PREVIEW_MS + 1500L) * 1000L
        )

        // Disable video track selection at the ExoPlayer layer so only audio tracks can ever be fetched
        val audioOnlyTrackSelector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .build()
        }

        val routingDataSourceFactory = DataSource.Factory {
            createLazyRoutingDataSource(ytmHttpDataSourceFactory, defaultHttpDataSourceFactory)
        }

        val audioCache = AudioCacheManager.getCache(context, diskCacheLimitMb)
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(audioCache)
            .setUpstreamDataSourceFactory(routingDataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val mediaSourceFactory = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(cacheDataSourceFactory)

        exoPlayer = ExoPlayer.Builder(context)
            .setTrackSelector(audioOnlyTrackSelector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setLoadControl(previewLoadControl)
            .build().apply {
                repeatMode = Player.REPEAT_MODE_ONE
                volume = 1.0f
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                        val nowElapsed = SystemClock.elapsedRealtime()
                        if (isPlayingNow) {
                            if (playSegmentStartedElapsedMs == 0L) {
                                playSegmentStartedElapsedMs = nowElapsed
                            }
                        } else if (playSegmentStartedElapsedMs > 0L) {
                            accumulatedListenMs += (nowElapsed - playSegmentStartedElapsedMs).coerceAtLeast(0L)
                            playSegmentStartedElapsedMs = 0L
                        }
                    }

                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int
                    ) {
                        if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                            telemetryLoopCount++
                            onPreviewLoopCompleted?.invoke()
                        }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_BUFFERING -> {
                                slowBufferingJob?.cancel()
                                slowBufferingJob = scope.launch {
                                    delay(4000L)
                                    if (_isPlaying.value && exoPlayer?.playbackState == Player.STATE_BUFFERING) {
                                        _networkWarning.value = "Slow internet detected — audio is taking longer to buffer."
                                    }
                                }
                            }
                            Player.STATE_READY -> {
                                slowBufferingJob?.cancel()
                                _networkWarning.value = null
                                _isAudioReady.value = true
                                exoPlayer?.repeatMode = Player.REPEAT_MODE_ONE
                                val rawDur = exoPlayer?.duration ?: C.TIME_UNSET
                                val cappedDur = if (rawDur > 0L && rawDur != C.TIME_UNSET) {
                                    rawDur.coerceIn(1000L, MAX_PREVIEW_MS)
                                } else {
                                    _previewDurationMs.value.coerceIn(1000L, MAX_PREVIEW_MS)
                                }
                                _previewDurationMs.value = cappedDur
                                val pos = exoPlayer?.currentPosition?.coerceIn(0L, cappedDur) ?: 0L
                                _currentPositionMs.value = pos
                                _playbackProgress.value = (pos.toFloat() / cappedDur).coerceIn(0f, 1f)
                                val remMs = (cappedDur - pos).coerceAtLeast(0L)
                                _secondsRemaining.value = ceil(remMs / 1000.0).toInt().coerceAtLeast(0)
                                if (_isPlaying.value) {
                                    startProgressTimer()
                                }
                            }
                            Player.STATE_ENDED -> {
                                slowBufferingJob?.cancel()
                                if (_isPlaying.value && _currentTrack.value != null) {
                                    exoPlayer?.seekTo(0L)
                                    exoPlayer?.play()
                                }
                            }
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        slowBufferingJob?.cancel()
                        progressTrackingJob?.cancel()
                        val track = _currentTrack.value
                        val playedPositionMs = exoPlayer?.currentPosition ?: 0L
                        // Only fall back to another preview source if initial load failed before playback began.
                        // Switching mid-song after 5-6s would restart playback from 0:00 of a different highlight clip.
                        if (track != null &&
                            track.provider == MusicProvider.YOUTUBE_MUSIC &&
                            !hasAttemptedFallback &&
                            !_isAudioReady.value &&
                            playedPositionMs < 1500L
                        ) {
                            hasAttemptedFallback = true
                            streamLoadJob?.cancel()
                            streamLoadJob = scope.launch {
                                try {
                                    val fallback = YouTubeMusicProvider.resolveCrossProviderPreview(
                                        track.title,
                                        track.artist,
                                        track.language
                                    )
                                    if (!fallback.isNullOrBlank() && _currentTrack.value?.id == track.id) {
                                        _streamingError.value = null
                                        startExoPlayerWithUri(track, fallback)
                                        return@launch
                                    }
                                    _streamingError.value = "Audio preview unavailable on YouTube Music."
                                    _isPlaying.value = false
                                } catch (_: Exception) {
                                    _streamingError.value = "Audio preview unavailable on YouTube Music."
                                    _isPlaying.value = false
                                }
                            }
                            return
                        }
                        val message = when (error.errorCode) {
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                                "No internet or audio server unreachable."
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                                "Audio server is not responding (streaming timed out)."
                            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                                "Audio preview unavailable on ${_currentTrack.value?.provider?.displayName ?: "music server"}."
                            PlaybackException.ERROR_CODE_DECODING_FAILED,
                            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ->
                                "Internal audio decoder error while playing track."
                            else -> "Playback error: ${error.localizedMessage ?: "streaming failed"}"
                        }
                        _streamingError.value = message
                        _isPlaying.value = false
                    }
                })
            }
    }

    fun playTrack(track: Track) {
        progressTrackingJob?.cancel()
        slowBufferingJob?.cancel()
        streamLoadJob?.cancel()
        hasAttemptedFallback = false
        telemetryTrackId = track.id
        accumulatedListenMs = 0L
        playSegmentStartedElapsedMs = 0L
        telemetryDidScrub = false
        telemetryLoopCount = 0
        _currentTrack.value = track
        _streamingError.value = null
        _networkWarning.value = null
        _isAudioReady.value = false
        _activeStreamIsHighlightClip.value = track.provider == MusicProvider.ITUNES
        _resolvedAudioDurationSec.value = track.durationSeconds
        _isPlaying.value = true

        val initialDurationMs = if (track.durationSeconds in 1..30) {
            track.durationSeconds * 1000L
        } else {
            MAX_PREVIEW_MS
        }
        _previewDurationMs.value = initialDurationMs
        _currentPositionMs.value = 0L
        _secondsRemaining.value = (initialDurationMs / 1000L).toInt()
        _playbackProgress.value = 0f

        val rawUrl = track.previewUrl
        if (rawUrl.isNullOrEmpty()) {
            // Lazy cross-provider preview resolution for imported tracks lacking a stream URL
            streamLoadJob = scope.launch {
                try {
                    val resolved = YouTubeMusicProvider.resolveCrossProviderPreview(
                        title = track.title,
                        artist = track.artist,
                        language = track.language
                    )
                    if (_currentTrack.value?.id != track.id) return@launch
                    if (!resolved.isNullOrBlank()) {
                        onTrackPreviewResolved?.invoke(track.id, resolved)
                        startExoPlayerWithUri(track.copy(previewUrl = resolved), resolved)
                    } else {
                        _streamingError.value = "No audio preview found for ${track.title}."
                        _isPlaying.value = false
                    }
                } catch (_: Exception) {
                    if (_currentTrack.value?.id == track.id) {
                        _streamingError.value = "Unable to resolve audio preview for ${track.title}."
                        _isPlaying.value = false
                    }
                }
            }
            return
        }

        if (YouTubeMusicProvider.isHighlightStreamUrl(rawUrl) || track.provider == MusicProvider.ITUNES) {
            streamLoadJob = scope.launch {
                val alignedStream = runCatching {
                    YouTubeMusicProvider.resolveCrossProviderPreview(
                        title = track.title,
                        artist = track.artist,
                        language = track.language,
                        preferFullStreamOnly = true
                    )
                }.getOrNull()
                if (_currentTrack.value?.id != track.id) return@launch
                if (!alignedStream.isNullOrBlank() && !YouTubeMusicProvider.isHighlightStreamUrl(alignedStream)) {
                    startExoPlayerWithUri(track, alignedStream)
                } else {
                    startExoPlayerWithUri(track, rawUrl)
                }
            }
            return
        }

        if (YouTubeMusicProvider.isYtmPreviewUri(rawUrl)) {
            val videoId = YouTubeMusicProvider.extractVideoId(rawUrl)
            if (videoId == null) {
                _streamingError.value = "Invalid YouTube Music track reference."
                _isPlaying.value = false
                return
            }
            streamLoadJob = scope.launch {
                try {
                    val res = YouTubeMusicProvider.resolveAudioStreamUrl(videoId, track)
                    if (_currentTrack.value?.id != track.id) return@launch
                    if (!res.streamUrl.isNullOrBlank()) {
                        if (res.videoDurationSeconds > 0) {
                            _resolvedAudioDurationSec.value = res.videoDurationSeconds
                        }
                        startExoPlayerWithUri(track, res.streamUrl)
                    } else {
                        val fallback = YouTubeMusicProvider.resolveCrossProviderPreview(
                            track.title,
                            track.artist,
                            track.language
                        )
                        if (!fallback.isNullOrBlank() && _currentTrack.value?.id == track.id) {
                            startExoPlayerWithUri(track, fallback)
                        } else {
                            _streamingError.value = res.errorMessage ?: "Unable to stream ${track.title} from YT Music."
                            _isPlaying.value = false
                        }
                    }
                } catch (_: Exception) {
                    if (_currentTrack.value?.id == track.id) {
                        _streamingError.value = "Unable to stream ${track.title}."
                        _isPlaying.value = false
                    }
                }
            }
        } else {
            startExoPlayerWithUri(track, rawUrl)
        }
    }

    /**
     * Automatically retries playback when OS connectivity returns after a streaming error.
     */
    fun retryOnNetworkRestored() {
        val active = _currentTrack.value ?: return
        if (_streamingError.value != null && !_isPlaying.value) {
            playTrack(active)
        }
    }

    fun updateActiveTrackArtwork(trackId: String, squareArtworkUrl: String) {
        val current = _currentTrack.value ?: return
        if (current.id == trackId && current.artworkUrl != squareArtworkUrl) {
            _currentTrack.value = current.copy(artworkUrl = squareArtworkUrl)
        }
    }

    private fun startExoPlayerWithUri(track: Track, streamUri: String) {
        try {
            val isClipHighlight = YouTubeMusicProvider.isHighlightStreamUrl(streamUri) ||
                (track.provider == MusicProvider.ITUNES && !streamUri.contains("saavncdn", ignoreCase = true) && !streamUri.contains("googlevideo", ignoreCase = true))
            _activeStreamIsHighlightClip.value = isClipHighlight
            val clipping = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(0L)
                .setEndPositionMs(MAX_PREVIEW_MS)
                .build()
            val mediaItem = MediaItem.Builder()
                .setUri(streamUri)
                .setClippingConfiguration(clipping)
                .build()
            exoPlayer?.volume = 1.0f
            exoPlayer?.repeatMode = Player.REPEAT_MODE_ONE
            exoPlayer?.setMediaItem(mediaItem)
            exoPlayer?.prepare()
            exoPlayer?.seekTo(0L)
            exoPlayer?.play()
        } catch (_: Exception) {
            _streamingError.value = "Internal player error while loading ${track.title}."
            _isPlaying.value = false
        }
    }

    fun seekToFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        val playerDur = exoPlayer?.duration?.takeIf { it > 0L && it != C.TIME_UNSET }?.coerceAtMost(MAX_PREVIEW_MS)
        val totalMs = playerDur ?: _previewDurationMs.value.coerceAtMost(MAX_PREVIEW_MS)
        if (totalMs <= 0L) return
        seekToPositionMs((clamped * totalMs).toLong(), totalMs)
    }

    fun seekToPositionMs(positionMs: Long, knownTotalMs: Long? = null) {
        val playerDur = exoPlayer?.duration?.takeIf { it > 0L && it != C.TIME_UNSET }?.coerceAtMost(MAX_PREVIEW_MS)
        val totalMs = knownTotalMs ?: playerDur ?: _previewDurationMs.value.coerceAtMost(MAX_PREVIEW_MS)
        if (totalMs <= 0L) return
        telemetryDidScrub = true
        val targetMs = positionMs.coerceIn(0L, totalMs)
        runCatching { exoPlayer?.seekTo(targetMs) }
        _currentPositionMs.value = targetMs
        _playbackProgress.value = (targetMs.toFloat() / totalMs).coerceIn(0f, 1f)
        val remMs = (totalMs - targetMs).coerceAtLeast(0L)
        _secondsRemaining.value = ceil(remMs / 1000.0).toInt().coerceAtLeast(0)
    }

    fun prewarmTracks(tracks: List<Track>, allowPrewarm: Boolean = true) {
        if (!allowPrewarm || tracks.isEmpty()) return
        prewarmJob?.cancel()
        prewarmJob = scope.launch(Dispatchers.IO) {
            try {
                val audioCache = AudioCacheManager.getCache(context, diskCacheLimitMb)
                val cacheFactory = CacheDataSource.Factory()
                    .setCache(audioCache)
                    .setUpstreamDataSourceFactory(prewarmRoutingFactory)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

                for (track in tracks.take(3)) {
                    if (!isActive) break
                    val rawUrl = track.previewUrl ?: continue
                    if (YouTubeMusicProvider.isHighlightStreamUrl(rawUrl) || track.provider == MusicProvider.ITUNES) {
                        runCatching {
                            YouTubeMusicProvider.resolveCrossProviderPreview(
                                title = track.title,
                                artist = track.artist,
                                language = track.language,
                                preferFullStreamOnly = true
                            )
                        }
                        continue
                    }

                    if (YouTubeMusicProvider.isYtmPreviewUri(rawUrl)) {
                        val vid = YouTubeMusicProvider.extractVideoId(rawUrl) ?: continue
                        if (YouTubeMusicProvider.getCachedStreamUrl(vid) == null &&
                            YouTubeMusicProvider.remainingCooldownSeconds() == 0L
                        ) {
                            // Pre-resolve the direct YTM audio URL without writing a partial byte range to
                            // SimpleCache, preventing googlevideo range-continuation errors after ~5-6 seconds.
                            YouTubeMusicProvider.resolveAudioStreamUrl(vid, track)
                        }
                        continue
                    }
                    val resolvedUrl = rawUrl
                    if (!resolvedUrl.startsWith("https://")) continue
                    if (warmedUrls.contains(resolvedUrl)) continue
                    if (audioCache.isCached(resolvedUrl, 0L, 65536L)) {
                        recordWarmedUrl(resolvedUrl)
                        continue
                    }

                    var cacheSource: DataSource? = null
                    try {
                        val dataSpec = DataSpec.Builder()
                            .setUri(Uri.parse(resolvedUrl))
                            .setLength(PREWARM_BYTES)
                            .build()

                        val source = cacheFactory.createDataSource()
                        cacheSource = source
                        source.open(dataSpec)
                        val buf = ByteArray(8192)
                        var bytesRead = 0
                        while (isActive && bytesRead < PREWARM_BYTES) {
                            val read = source.read(buf, 0, buf.size)
                            if (read == C.RESULT_END_OF_INPUT || read <= 0) break
                            bytesRead += read
                        }
                        if (bytesRead > 0) {
                            recordWarmedUrl(resolvedUrl)
                        }
                    } catch (_: Exception) {
                        // Best-effort predictive audio cache fill
                    } finally {
                        try { cacheSource?.close() } catch (_: Exception) {}
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun recordWarmedUrl(url: String) {
        synchronized(warmedUrls) {
            if (warmedUrls.size >= 50) {
                val it = warmedUrls.iterator()
                if (it.hasNext()) {
                    it.next()
                    it.remove()
                }
            }
            warmedUrls.add(url)
        }
    }

    fun clearOfflineCache() {
        AudioCacheManager.clearCache()
        warmedUrls.clear()
    }

    fun measureCacheUsageBytes(): Long = AudioCacheManager.getCacheUsageBytes(context)

    fun togglePlayPause() {
        if (_isPlaying.value) {
            pause()
        } else {
            resume()
        }
    }

    fun resume() {
        val active = _currentTrack.value ?: return
        if (_streamingError.value != null) {
            playTrack(active)
            return
        }
        _isPlaying.value = true
        if (exoPlayer?.playbackState == Player.STATE_ENDED) {
            exoPlayer?.seekTo(0L)
        }
        exoPlayer?.play()
        if (_isAudioReady.value) {
            startProgressTimer()
        }
    }

    fun pause() {
        flushActiveListenTime()
        _isPlaying.value = false
        slowBufferingJob?.cancel()
        exoPlayer?.pause()
        progressTrackingJob?.cancel()
    }

    fun stop() {
        flushActiveListenTime()
        _isPlaying.value = false
        _isAudioReady.value = false
        _currentTrack.value = null
        telemetryTrackId = null
        accumulatedListenMs = 0L
        telemetryDidScrub = false
        telemetryLoopCount = 0
        streamLoadJob?.cancel()
        slowBufferingJob?.cancel()
        prewarmJob?.cancel()
        exoPlayer?.stop()
        progressTrackingJob?.cancel()
        _playbackProgress.value = 0f
        _previewDurationMs.value = 0L
        _currentPositionMs.value = 0L
        _secondsRemaining.value = 0
        _networkWarning.value = null
        _streamingError.value = null
    }

    private fun flushActiveListenTime() {
        if (playSegmentStartedElapsedMs > 0L) {
            accumulatedListenMs += (SystemClock.elapsedRealtime() - playSegmentStartedElapsedMs).coerceAtLeast(0L)
            playSegmentStartedElapsedMs = 0L
        }
    }

    /**
     * Captures a snapshot of how long the user listened, scrubbed, or replayed the active track.
     */
    fun captureListenContext(trackId: String? = _currentTrack.value?.id): ListenContext {
        if (trackId == null || telemetryTrackId != trackId) return ListenContext()
        val liveExtra = if (playSegmentStartedElapsedMs > 0L) {
            (SystemClock.elapsedRealtime() - playSegmentStartedElapsedMs).coerceAtLeast(0L)
        } else 0L
        return ListenContext(
            listenedMs = (accumulatedListenMs + liveExtra).coerceAtLeast(0L),
            didScrub = telemetryDidScrub,
            loopCount = telemetryLoopCount
        )
    }

    private fun startProgressTimer() {
        progressTrackingJob?.cancel()
        progressTrackingJob = scope.launch {
            while (isActive && _isPlaying.value) {
                delay(20L)
                val playerDur = exoPlayer?.duration
                    ?.takeIf { it > 0L && it != C.TIME_UNSET }
                    ?.coerceIn(1000L, MAX_PREVIEW_MS)
                val totalMs = playerDur ?: _previewDurationMs.value.coerceAtMost(MAX_PREVIEW_MS)
                if (totalMs > 0L) {
                    if (playerDur != null && _previewDurationMs.value != playerDur) {
                        _previewDurationMs.value = playerDur
                    }
                    val currentPos = exoPlayer?.currentPosition?.coerceIn(0L, totalMs) ?: 0L
                    _currentPositionMs.value = currentPos
                    _playbackProgress.value = (currentPos.toFloat() / totalMs).coerceIn(0f, 1f)
                    val remMs = (totalMs - currentPos).coerceAtLeast(0L)
                    _secondsRemaining.value = ceil(remMs / 1000.0).toInt().coerceAtLeast(0)
                }
            }
        }
    }

    fun release() {
        stop()
        exoPlayer?.release()
        exoPlayer = null
    }
}
