package com.chandyou.tunelyx.data.providers

import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle
import com.chandyou.tunelyx.model.cleanTrackTitle
import com.chandyou.tunelyx.model.splitArtistNames
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class YtmStreamResolution(
    val streamUrl: String? = null,
    val userAgent: String? = null,
    val errorMessage: String? = null,
    val videoDurationSeconds: Int = 0
)

object YouTubeMusicProvider : MusicProviderClient {

    override val provider: MusicProvider = MusicProvider.YOUTUBE_MUSIC

    const val YTM_STREAM_USER_AGENT =
        "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"

    private const val YTM_SCHEME_PREFIX = "ytm://"
    private const val SEARCH_ENDPOINT = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val PLAYER_ENDPOINT = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
    private const val SONGS_FILTER_PARAMS = "EgWKAQIIAWo="
    private const val STREAM_TTL_MS = 3 * 60 * 60_000L
    private const val UNPLAYABLE_TTL_MS = 15 * 60_000L
    private const val MAX_STREAM_CACHE = 80
    private const val MAX_UNPLAYABLE_CACHE = 400
    private const val PREVIEW_IDEAL_BITRATE_BPS = 128_000
    private const val PREVIEW_MAX_PREFERRED_BITRATE_BPS = 160_000

    @Volatile
    private var preferredPlayerProfileIdx = 0

    private val mutex = Mutex()
    private val inFlightStreamResolutions = ConcurrentHashMap<String, CompletableDeferred<YtmStreamResolution>>()
    private val rateGuard = ProviderRateGuard(
        minIntervalMs = 200L,
        maxRequestsPerWindow = 40,
        windowMs = 60_000L,
        cacheTtlMs = 5 * 60_000L,
        defaultCooldownMs = 45_000L
    )

    internal fun remainingCooldownSeconds(): Long = rateGuard.remainingCooldownSeconds()

    private data class CachedStream(
        val url: String,
        val userAgent: String,
        val cachedAtMs: Long,
        val durationSeconds: Int = 0
    )

    // Access-ordered LRU cache so frequently revisited tracks aren't evicted prematurely
    private val streamCache = object : LinkedHashMap<String, CachedStream>(MAX_STREAM_CACHE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedStream>?): Boolean {
            return size > MAX_STREAM_CACHE
        }
    }
    private val squareArtworkCache = object : LinkedHashMap<String, String>(120, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > 120
        }
    }
    private val urlUserAgentMap = ConcurrentHashMap<String, String>()
    private val unplayableVideoCache = ConcurrentHashMap<String, Long>()

    fun userAgentForStreamUrl(url: String): String =
        urlUserAgentMap[url] ?: YTM_STREAM_USER_AGENT

    fun isYtmPreviewUri(previewUrl: String?): Boolean =
        !previewUrl.isNullOrBlank() && previewUrl.startsWith(YTM_SCHEME_PREFIX)

    fun extractVideoId(previewUrl: String?): String? {
        if (previewUrl.isNullOrBlank() || !previewUrl.startsWith(YTM_SCHEME_PREFIX)) return null
        return previewUrl.removePrefix(YTM_SCHEME_PREFIX).trim().takeIf { it.isNotEmpty() }
    }

    override suspend fun fetchTracks(
        genre: Genre?,
        languages: Set<String>,
        limit: Int,
        isColdStart: Boolean,
        artistSeed: String?,
        page: Int,
        exclusionFilter: DiscoveryExclusionFilter,
        preferredArtists: List<String>,
        languageAffinities: Map<String, Int>,
        styleAffinities: Map<TrackStyle, Int>
    ): ProviderFetchResult {
        val targetLanguages = if (languages.isNotEmpty()) languages else setOf("Hindi")
        val queryLangs = ProviderNormalizer.selectLanguageBatch(
            targetLanguages = targetLanguages,
            page = page,
            maxBatchSize = 2,
            languageAffinities = languageAffinities
        )
        val queryPairs = queryLangs.map { lang ->
            lang to ProviderNormalizer.getDiverseQueryTerm(
                genre = genre,
                lang = lang,
                artistSeed = artistSeed,
                page = page,
                exclusionFilter = exclusionFilter,
                isColdStart = isColdStart,
                preferredArtists = preferredArtists,
                styleAffinities = styleAffinities
            )
        }
        val querySig = queryPairs.joinToString("|") { "${it.first}:${it.second.lowercase()}" }
        val cacheKey = "ytm::g=${genre?.name}::q=$querySig::p=$page::n=$limit"

        val rawRes = rateGuard.coalesceFetch(cacheKey) {
            rateGuard.getCached(cacheKey)?.let { cached ->
                return@coalesceFetch ProviderFetchResult(
                    tracks = cached,
                    queryTermUsed = queryPairs.firstOrNull()?.second
                )
            }

            val cooldownSec = rateGuard.remainingCooldownSeconds()
            if (cooldownSec > 0L) {
                return@coalesceFetch ProviderFetchResult(
                    tracks = emptyList(),
                    errorMessage = "YT Music rate limit reached (${cooldownSec}s)."
                )
            }

            val results = mutableListOf<Track>()
            var lastError: String? = null
            var lastWarning: String? = null

            try {
                val responses = coroutineScope {
                    queryPairs.map { (lang, queryTerm) ->
                        async(Dispatchers.IO) {
                            val gl = if (lang.equals("English", ignoreCase = true)) "US" else "IN"
                            lang to executeSearch(queryTerm, gl)
                        }
                    }.awaitAll()
                }

                for ((lang, httpRes) in responses) {
                    if (httpRes.warningMessage != null) lastWarning = httpRes.warningMessage
                    if (httpRes.errorMessage != null) lastError = httpRes.errorMessage
                    val json = httpRes.json ?: continue

                    results.addAll(
                        parseSearchResponse(
                            root = json,
                            requestedGenre = genre,
                            targetLanguages = targetLanguages,
                            fallbackCountry = if (lang.equals("English", ignoreCase = true)) "US" else "IN",
                            applyLanguageFilter = true
                        )
                    )
                }
            } catch (e: Exception) {
                lastError = "Internal catalog error (YT Music): ${e.localizedMessage ?: "unknown failure"}"
            }

            val uniqueTracks = results.distinctBy { it.id }
            if (uniqueTracks.isNotEmpty()) {
                rateGuard.putCached(cacheKey, uniqueTracks)
            }
            ProviderFetchResult(
                tracks = uniqueTracks,
                errorMessage = if (uniqueTracks.isEmpty()) lastError else null,
                warningMessage = lastWarning,
                queryTermUsed = queryPairs.firstOrNull()?.second
            )
        }

        val allFiltered = ProviderNormalizer.filterTracksByExclusion(rawRes.tracks, exclusionFilter)
            .filter(::isTrackEligibleForYtmPlayback)
        val finalTracks = allFiltered.take(limit)
        val filteredRatio = if (rawRes.tracks.isNotEmpty()) {
            (rawRes.tracks.size - allFiltered.size).toFloat() / rawRes.tracks.size.toFloat()
        } else 0f
        return rawRes.copy(
            tracks = finalTracks,
            errorMessage = if (finalTracks.isEmpty()) rawRes.errorMessage else null,
            filteredRatio = filteredRatio
        )
    }

    override suspend fun searchTracks(
        query: String,
        languages: Set<String>,
        limit: Int
    ): ProviderFetchResult {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return ProviderFetchResult(emptyList())
        val effectiveLimit = limit.coerceIn(5, 25)
        val cacheKey = "ytm_search::${trimmed.lowercase()}::n=$effectiveLimit"

        return rateGuard.coalesceFetch(cacheKey) {
            rateGuard.getCached(cacheKey)?.let { cached ->
                return@coalesceFetch ProviderFetchResult(tracks = cached)
            }

            val cooldownSec = rateGuard.remainingCooldownSeconds()
            if (cooldownSec > 0L) {
                return@coalesceFetch ProviderFetchResult(
                    tracks = emptyList(),
                    errorMessage = "YT Music cooldown (${cooldownSec}s)."
                )
            }

            try {
                val gl = if (languages.size == 1 && languages.any { it.equals("English", ignoreCase = true) }) "US" else "IN"
                val httpRes = executeSearch(trimmed, gl)
                val parsed = httpRes.json?.let { json ->
                    parseSearchResponse(
                        root = json,
                        requestedGenre = null,
                        targetLanguages = emptySet(),
                        fallbackCountry = gl,
                        applyLanguageFilter = false
                    ).distinctBy { it.id }.take(effectiveLimit)
                } ?: emptyList()

                if (parsed.isNotEmpty()) {
                    rateGuard.putCached(cacheKey, parsed)
                }
                ProviderFetchResult(
                    tracks = parsed,
                    errorMessage = if (parsed.isEmpty()) httpRes.errorMessage else null,
                    warningMessage = httpRes.warningMessage
                )
            } catch (e: Exception) {
                ProviderFetchResult(
                    tracks = emptyList(),
                    errorMessage = "Internal catalog error (YT Music): ${e.localizedMessage ?: "unknown failure"}"
                )
            }
        }
    }

    private suspend fun executeSearch(queryTerm: String, gl: String): HttpJsonResult {
        val body = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20260201.01.00")
                    put("hl", "en")
                    put("gl", gl)
                })
            })
            put("query", queryTerm)
            put("params", SONGS_FILTER_PARAMS)
        }.toString()

        val headers = mapOf(
            "Origin" to "https://music.youtube.com",
            "Referer" to "https://music.youtube.com/",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to "1.20260201.01.00"
        )

        val slotError = rateGuard.acquireSlotOrError(mutex, "YT Music")
        return if (slotError != null) {
            HttpJsonResult(errorMessage = slotError)
        } else {
            ProviderHttpClient.postJson(
                urlString = SEARCH_ENDPOINT,
                jsonBody = body,
                rateGuard = rateGuard,
                providerName = "YT Music",
                headers = headers
            )
        }
    }

    suspend fun resolveAudioStreamUrl(videoId: String, track: Track? = null): YtmStreamResolution {
        getCachedStreamEntry(videoId)?.let { cached ->
            return YtmStreamResolution(
                streamUrl = cached.url,
                userAgent = cached.userAgent,
                videoDurationSeconds = cached.durationSeconds
            )
        }
        val newDeferred = CompletableDeferred<YtmStreamResolution>()
        val existing = inFlightStreamResolutions.putIfAbsent(videoId, newDeferred)
        if (existing != null) {
            return existing.await()
        }
        return try {
            val resolved = resolveAudioStreamUrlInternal(videoId, track)
            newDeferred.complete(resolved)
            resolved
        } catch (t: Throwable) {
            newDeferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightStreamResolutions.remove(videoId, newDeferred)
        }
    }

    private suspend fun resolveAudioStreamUrlInternal(videoId: String, track: Track? = null): YtmStreamResolution = withContext(Dispatchers.IO) {
        getCachedStreamEntry(videoId)?.let { cached ->
            return@withContext YtmStreamResolution(
                streamUrl = cached.url,
                userAgent = cached.userAgent,
                videoDurationSeconds = cached.durationSeconds
            )
        }

        val clientProfiles = listOf(
            PlayerClientProfile(
                name = "ANDROID_VR",
                version = "1.65.10",
                clientIdHeader = "28",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                extraFields = mapOf("androidSdkVersion" to 32, "deviceModel" to "Quest 3", "osName" to "Android", "osVersion" to "12L")
            ),
            PlayerClientProfile(
                name = "IOS",
                version = "20.10.4",
                clientIdHeader = "5",
                userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)",
                extraFields = mapOf("deviceMake" to "Apple", "deviceModel" to "iPhone16,2", "osName" to "iPhone", "osVersion" to "18.3.2.22D82")
            )
        )

        val orderedProfiles = if (preferredPlayerProfileIdx in clientProfiles.indices) {
            listOf(clientProfiles[preferredPlayerProfileIdx]) +
                clientProfiles.filterIndexed { idx, _ -> idx != preferredPlayerProfileIdx }
        } else {
            clientProfiles
        }

        var lastErr: String? = null
        for (profile in orderedProfiles) {
            if (rateGuard.remainingCooldownSeconds() > 0L) {
                lastErr = "YT Music rate limit reached (${rateGuard.remainingCooldownSeconds()}s)."
                break
            }
            val slotError = rateGuard.acquireSlotOrError(mutex, "YT Music")
            if (slotError != null) {
                lastErr = slotError
                break
            }

            val payload = JSONObject().apply {
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", profile.name)
                        put("clientVersion", profile.version)
                        put("hl", "en")
                        put("gl", "US")
                        profile.extraFields.forEach { (k, v) -> put(k, v) }
                    })
                })
            }.toString()

            val headers = mapOf(
                "User-Agent" to profile.userAgent,
                "X-Youtube-Client-Name" to profile.clientIdHeader,
                "X-Youtube-Client-Version" to profile.version
            )

            val res = ProviderHttpClient.postJson(
                urlString = PLAYER_ENDPOINT,
                jsonBody = payload,
                rateGuard = rateGuard,
                providerName = "YT Music",
                headers = headers
            )
            if (res.errorMessage != null) {
                lastErr = res.errorMessage
                if (rateGuard.remainingCooldownSeconds() > 0L ||
                    lastErr.contains("No internet", ignoreCase = true) ||
                    lastErr.contains("timed out", ignoreCase = true)
                ) {
                    break
                }
                continue
            }
            val json = res.json ?: continue
            val videoDetails = json.optJSONObject("videoDetails")
            val resolvedLengthSec = videoDetails?.optString("lengthSeconds")?.toIntOrNull() ?: 0
            val resolvedTitle = videoDetails?.optString("title").orEmpty()
            val resolvedAuthor = videoDetails?.optString("author").orEmpty()
            if (resolvedTitle.isNotBlank() && isCompilationOrMixTrack(resolvedTitle, resolvedAuthor, "", resolvedLengthSec)) {
                lastErr = "Filtered non-song YT Music item."
                break
            }
            if (resolvedLengthSec > 450 || (resolvedLengthSec in 1..44)) {
                lastErr = "Filtered invalid YT Music track duration."
                break
            }
            if (track != null &&
                track.durationSeconds > 45 &&
                resolvedLengthSec > 45 &&
                kotlin.math.abs(resolvedLengthSec - track.durationSeconds) > 55
            ) {
                lastErr = "YT Music stream duration mismatch."
                break
            }
            val directUrl = extractBestAudioUrl(json)
            if (!directUrl.isNullOrBlank()) {
                val probeResult = probeStreamUrlReachable(directUrl, profile.userAgent)
                if (probeResult == false) {
                    lastErr = "YT Music stream unavailable (HTTP blocked)."
                    continue
                }
                val originalIdx = clientProfiles.indexOf(profile)
                if (originalIdx >= 0) preferredPlayerProfileIdx = originalIdx
                putCachedStreamUrl(videoId, directUrl, profile.userAgent, resolvedLengthSec)
                return@withContext YtmStreamResolution(
                    streamUrl = directUrl,
                    userAgent = profile.userAgent,
                    videoDurationSeconds = resolvedLengthSec
                )
            }
            val reason = json.optJSONObject("playabilityStatus")?.optString("reason").orEmpty()
            if (reason.isNotBlank()) {
                lastErr = "YT Music stream unavailable: $reason"
            }
        }

        if (track != null) {
            val fallbackUrl = resolveCrossProviderPreview(track.title, track.artist, track.language)
            if (!fallbackUrl.isNullOrBlank()) {
                putCachedStreamUrl(videoId, fallbackUrl, durationSeconds = track.durationSeconds)
                return@withContext YtmStreamResolution(
                    streamUrl = fallbackUrl,
                    videoDurationSeconds = track.durationSeconds
                )
            }
        }

        val errMsg = lastErr ?: "YT Music audio stream unavailable for this track right now."
        if (isPermanentYtmUnplayableError(errMsg)) {
            markVideoUnplayable(videoId)
        }
        YtmStreamResolution(errorMessage = errMsg)
    }

    /**
     * Fast structural & local-cache check for YouTube Music tracks (valid `ytm://` video ID,
     * song duration bounds, non-mix title/metadata, and not recently marked unplayable).
     */
    /**
     * Probes the resolved stream URL with a tiny byte-range request (`bytes=0-1`).
     * Returns `true` when HTTP 2xx confirms the stream is actually readable, `false` when HTTP 4xx/5xx
     * rejects playback (e.g. 403 Forbidden), and `null` on transient network/timeout errors.
     */
    internal fun probeStreamUrlReachable(streamUrl: String, userAgent: String): Boolean? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(streamUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 1500
                readTimeout = 2000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Range", "bytes=0-1")
            }
            val code = conn.responseCode
            when {
                code in 200..299 -> true
                code in 400..499 || code in 500..599 -> false
                else -> null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    internal fun isTrackEligibleForYtmPlayback(track: Track): Boolean {
        if (track.provider != MusicProvider.YOUTUBE_MUSIC) return true
        val vid = extractVideoId(track.previewUrl) ?: return false
        if (!track.id.startsWith("ytm_") || vid.length !in 8..16) return false
        if (isVideoMarkedUnplayable(vid)) return false
        if (track.durationSeconds in 1..44 || track.durationSeconds > 450) return false
        if (isCompilationOrMixTrack(track.title, track.artist, track.album.orEmpty(), track.durationSeconds)) return false
        return true
    }

    fun isTrackKnownUnplayable(track: Track): Boolean {
        if (track.provider != MusicProvider.YOUTUBE_MUSIC) return false
        val vid = extractVideoId(track.previewUrl) ?: return true
        return isVideoMarkedUnplayable(vid) || !isTrackEligibleForYtmPlayback(track)
    }

    /**
     * Filters unavailable, non-song, or non-playable YouTube Music tracks BEFORE displaying cards
     * to the user. Validates structural eligibility across the entire list and concurrently checks
     * `/player` + fallback playability for up to [maxVerifyCount] unverified YTM front tracks,
     * warming `streamCache` so surviving cards begin playback immediately.
     */
    suspend fun filterPlayableTracksBeforeDisplay(
        tracks: List<Track>,
        maxVerifyCount: Int = 5
    ): List<Track> = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext emptyList()
        val structurallyValid = tracks.filter(::isTrackEligibleForYtmPlayback)
        if (maxVerifyCount <= 0 || remainingCooldownSeconds() > 0L) {
            return@withContext structurallyValid
        }

        val toVerify = mutableListOf<Pair<Track, String>>()
        for (track in structurallyValid) {
            if (track.provider != MusicProvider.YOUTUBE_MUSIC) continue
            val vid = extractVideoId(track.previewUrl) ?: continue
            if (getCachedStreamEntry(vid) == null) {
                toVerify.add(track to vid)
                if (toVerify.size >= maxVerifyCount) break
            }
        }

        if (toVerify.isEmpty()) return@withContext structurallyValid

        val resolutions = coroutineScope {
            toVerify.map { (track, vid) ->
                async {
                    val res = runCatching { resolveAudioStreamUrl(vid, track) }.getOrNull()
                    vid to res
                }
            }.awaitAll().toMap()
        }

        val output = ArrayList<Track>(structurallyValid.size)
        for (track in structurallyValid) {
            if (track.provider != MusicProvider.YOUTUBE_MUSIC) {
                output.add(track)
                continue
            }
            val vid = extractVideoId(track.previewUrl) ?: continue
            val cached = getCachedStreamEntry(vid)
            if (cached != null) {
                val enriched = if (track.durationSeconds <= 0 && cached.durationSeconds > 0) {
                    track.copy(durationSeconds = cached.durationSeconds)
                } else {
                    track
                }
                output.add(enriched)
                continue
            }
            val res = resolutions[vid]
            when {
                res != null && !res.streamUrl.isNullOrBlank() -> {
                    val enriched = if (track.durationSeconds <= 0 && res.videoDurationSeconds > 0) {
                        track.copy(durationSeconds = res.videoDurationSeconds)
                    } else {
                        track
                    }
                    output.add(enriched)
                }
                res != null && isPermanentYtmUnplayableError(res.errorMessage) -> {
                    markVideoUnplayable(vid)
                }
                else -> {
                    if (!isVideoMarkedUnplayable(vid)) {
                        output.add(track)
                    }
                }
            }
        }
        output
    }

    internal fun isPermanentYtmUnplayableError(errorMessage: String?): Boolean {
        if (errorMessage.isNullOrBlank()) return false
        if (errorMessage.contains("rate limit", ignoreCase = true) ||
            errorMessage.contains("cooldown", ignoreCase = true) ||
            errorMessage.contains("No internet", ignoreCase = true) ||
            errorMessage.contains("timed out", ignoreCase = true) ||
            errorMessage.contains("unreachable", ignoreCase = true)
        ) {
            return false
        }
        return errorMessage.contains("Filtered non-song", ignoreCase = true) ||
            errorMessage.contains("Filtered invalid YT Music", ignoreCase = true) ||
            errorMessage.contains("duration mismatch", ignoreCase = true) ||
            errorMessage.contains("stream unavailable", ignoreCase = true) ||
            errorMessage.contains("audio stream unavailable", ignoreCase = true)
    }

    internal fun isVideoMarkedUnplayable(videoId: String): Boolean {
        val ts = unplayableVideoCache[videoId] ?: return false
        if (System.currentTimeMillis() - ts > UNPLAYABLE_TTL_MS) {
            unplayableVideoCache.remove(videoId, ts)
            return false
        }
        return true
    }

    internal fun markVideoUnplayable(videoId: String) {
        if (videoId.isBlank()) return
        val now = System.currentTimeMillis()
        if (unplayableVideoCache.size >= MAX_UNPLAYABLE_CACHE) {
            val cutoff = now - UNPLAYABLE_TTL_MS
            unplayableVideoCache.entries.removeIf { it.value < cutoff }
            if (unplayableVideoCache.size >= MAX_UNPLAYABLE_CACHE) {
                unplayableVideoCache.clear()
            }
        }
        unplayableVideoCache[videoId] = now
    }

    fun isHighlightStreamUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.contains("itunes.apple.com", ignoreCase = true) ||
            url.contains("mzstatic.com", ignoreCase = true) ||
            url.contains("_96_p", ignoreCase = true)
    }

    suspend fun resolveCrossProviderPreview(
        title: String,
        artist: String,
        language: String? = null,
        preferFullStreamOnly: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        if (isCompilationOrMixTrack(title, artist)) return@withContext null
        val cleanTitle = cleanTrackTitle(title)
        val cleanArtist = artist.split(",").firstOrNull()?.trim() ?: artist
        val cachePrefix = if (preferFullStreamOnly) "preview_full" else "preview_cross"
        val cacheKey = "$cachePrefix::${cleanTitle.lowercase()}::${cleanArtist.lowercase()}"
        getCachedStreamUrl(cacheKey)?.let { return@withContext it }

        val query = "$cleanTitle $cleanArtist".trim()
        if (query.isEmpty()) return@withContext null
        val langHint = if (!language.isNullOrBlank()) setOf(language) else emptySet()

        // Prefer JioSaavn full 0:00 streams first, then YTM full stream; fall back to iTunes only when full isn't required.
        val resolved = coroutineScope {
            val saavnDeferred = if (JioSaavnProvider.rateGuard.remainingCooldownSeconds() == 0L) {
                async {
                    JioSaavnProvider.searchTracks(query = query, languages = langHint, limit = 6)
                        .tracks.firstOrNull { cand ->
                            val url = cand.previewUrl
                            !url.isNullOrBlank() &&
                                (!preferFullStreamOnly || !isHighlightStreamUrl(url)) &&
                                ProviderNormalizer.isMatchingTrackCandidate(cleanTitle, artist, cand)
                        }?.previewUrl
                }
            } else null

            val saavnUrl = saavnDeferred?.await()
            if (!saavnUrl.isNullOrBlank()) {
                return@coroutineScope saavnUrl
            }

            if (preferFullStreamOnly) {
                val ytmTrack = searchTracks(query = query, languages = langHint, limit = 5)
                    .tracks.firstOrNull { cand ->
                        ProviderNormalizer.isMatchingTrackCandidate(cleanTitle, artist, cand)
                    }
                val ytmVid = extractVideoId(ytmTrack?.previewUrl)
                if (!ytmVid.isNullOrBlank()) {
                    val ytmStream = resolveAudioStreamUrl(ytmVid, ytmTrack).streamUrl
                    if (!ytmStream.isNullOrBlank()) {
                        return@coroutineScope ytmStream
                    }
                }
                return@coroutineScope null
            }

            val itunesDeferred = if (ITunesProvider.rateGuard.remainingCooldownSeconds() == 0L) {
                async {
                    ITunesProvider.searchTracks(query = query, languages = langHint, limit = 6)
                        .tracks.firstOrNull { cand ->
                            !cand.previewUrl.isNullOrBlank() &&
                                ProviderNormalizer.isMatchingTrackCandidate(cleanTitle, artist, cand)
                        }?.previewUrl
                }
            } else null

            itunesDeferred?.await()
        }

        if (!resolved.isNullOrBlank()) {
            putCachedStreamUrl(cacheKey, resolved)
            return@withContext resolved
        }

        null
    }

    fun needsSquareArtworkFallback(track: Track): Boolean {
        if (track.provider != MusicProvider.YOUTUBE_MUSIC) return false
        val art = track.artworkUrl
        if (art.isNullOrBlank()) return true
        return art.contains("ytimg.com", ignoreCase = true) || art.contains("img.youtube.com", ignoreCase = true)
    }

    suspend fun resolveSquareArtworkUrl(track: Track): String? = withContext(Dispatchers.IO) {
        if (!needsSquareArtworkFallback(track)) return@withContext track.artworkUrl
        val cleanTitle = cleanTrackTitle(track.title)
        val primaryArtist = track.displayArtists().firstOrNull().orEmpty()
        val cacheKey = "art_sq::${cleanTitle.lowercase()}::${primaryArtist.lowercase()}"
        synchronized(squareArtworkCache) {
            squareArtworkCache[cacheKey]?.let { return@withContext it }
        }

        val query = "$cleanTitle $primaryArtist".trim()
        if (query.isEmpty()) return@withContext null
        val langHint = track.language?.takeIf { it.isNotBlank() }?.let { setOf(it) } ?: emptySet()

        val resolved = coroutineScope {
            val itunesDeferred = if (ITunesProvider.rateGuard.remainingCooldownSeconds() == 0L) {
                async {
                    ITunesProvider.searchTracks(query = query, languages = langHint, limit = 6)
                        .tracks.firstOrNull { cand ->
                            !cand.artworkUrl.isNullOrBlank() &&
                                ProviderNormalizer.isMatchingTrackCandidate(cleanTitle, track.artist, cand)
                        }?.artworkUrl
                }
            } else null

            val saavnDeferred = if (JioSaavnProvider.rateGuard.remainingCooldownSeconds() == 0L) {
                async {
                    JioSaavnProvider.searchTracks(query = query, languages = langHint, limit = 6)
                        .tracks.firstOrNull { cand ->
                            !cand.artworkUrl.isNullOrBlank() &&
                                ProviderNormalizer.isMatchingTrackCandidate(cleanTitle, track.artist, cand)
                        }?.artworkUrl
                }
            } else null

            itunesDeferred?.await() ?: saavnDeferred?.await()
        }

        if (!resolved.isNullOrBlank()) {
            synchronized(squareArtworkCache) {
                squareArtworkCache[cacheKey] = resolved
            }
            return@withContext resolved
        }
        null
    }

    internal fun parseSearchResponse(
        root: JSONObject,
        requestedGenre: Genre?,
        targetLanguages: Set<String>,
        fallbackCountry: String,
        applyLanguageFilter: Boolean = true
    ): List<Track> {
        val renderers = mutableListOf<JSONObject>()
        collectFastShelfRenderers(root, renderers)
        if (renderers.isEmpty()) {
            collectResponsiveRenderers(root, renderers)
        }

        val tracks = mutableListOf<Track>()
        for (renderer in renderers) {
            val videoId = extractVideoIdFromRenderer(renderer) ?: continue
            if (isVideoMarkedUnplayable(videoId)) continue
            if (isGreyedOutOrDisabledRenderer(renderer)) continue
            if (isUnsupportedMusicVideoType(renderer)) continue
            val flexCols = renderer.optJSONArray("flexColumns") ?: continue
            val title = extractColumnText(flexCols.optJSONObject(0))?.let { cleanTrackTitle(ProviderNormalizer.cleanHtmlEntities(it)) }
                ?: continue
            if (title.isBlank()) continue

            val secondColRuns = extractColumnRuns(flexCols.optJSONObject(1))
            val secondColText = extractColumnText(flexCols.optJSONObject(1)).orEmpty()
            if (isExplicitVideoRenderer(secondColRuns, secondColText)) {
                continue
            }
            val (rawArtists, albumName, durationSec) = parseSubtitleSegments(
                runs = secondColRuns,
                fallbackLine = secondColText
            )

            if (durationSec in 1..44 || durationSec > 450) {
                continue
            }
            if (isCompilationOrMixTrack(title, rawArtists, albumName, durationSec)) {
                continue
            }

            val separatedArtists = splitArtistNames(rawArtists, title)
            val displayArtist = separatedArtists.joinToString(", ")

            val detectedLanguage = ProviderNormalizer.detectTrackLanguage(
                explicitLanguage = null,
                title = title,
                artist = displayArtist,
                album = albumName,
                extraMeta = requestedGenre?.displayName.orEmpty(),
                fallbackCountry = fallbackCountry
            )

            if (applyLanguageFilter && !ProviderNormalizer.matchesLanguageSelection(
                    targetLanguages = targetLanguages,
                    explicitLanguage = detectedLanguage,
                    title = title,
                    artist = displayArtist,
                    album = albumName,
                    requestedGenre = requestedGenre,
                    fallbackCountry = fallbackCountry
                )
            ) {
                continue
            }

            val rawThumb = extractBestThumbnail(renderer)
            val artworkUrl = upgradeYtmArtworkUrl(rawThumb, videoId)
            val resolvedGenre = ProviderNormalizer.resolveTrackGenre(requestedGenre, title, displayArtist, albumName)
            val coverColors = ProviderNormalizer.generateGradientForTrack(resolvedGenre, title, displayArtist)

            tracks.add(
                Track(
                    id = "ytm_$videoId",
                    title = title,
                    artist = displayArtist,
                    genre = resolvedGenre,
                    durationSeconds = durationSec,
                    previewUrl = "$YTM_SCHEME_PREFIX$videoId",
                    coverGradient = coverColors,
                    glowColor = coverColors.first(),
                    artworkUrl = artworkUrl,
                    provider = MusicProvider.YOUTUBE_MUSIC,
                    album = albumName,
                    language = detectedLanguage,
                    artists = separatedArtists
                )
            )
        }
        return tracks
    }

    internal data class AudioFormatCandidate(
        val mimeType: String,
        val bitrate: Int,
        val url: String
    )

    internal fun extractBestAudioUrl(playerJson: JSONObject): String? {
        val streamingData = playerJson.optJSONObject("streamingData") ?: return null
        val adaptive = streamingData.optJSONArray("adaptiveFormats") ?: return null
        // Never inspect or fall back to progressive streamingData.formats (muxed video+audio)
        val candidates = ArrayList<AudioFormatCandidate>(adaptive.length())
        for (i in 0 until adaptive.length()) {
            val fmt = adaptive.optJSONObject(i) ?: continue
            val url = fmt.optString("url").takeIf { it.startsWith("http") } ?: continue
            val mime = fmt.optString("mimeType")
            val bitrate = fmt.optInt("bitrate", 0)
            candidates.add(AudioFormatCandidate(mimeType = mime, bitrate = bitrate, url = url))
        }
        return selectBestPreviewAudioUrl(candidates)
    }

    internal fun selectBestPreviewAudioUrl(candidates: List<AudioFormatCandidate>): String? {
        // Audio-only selection strictly from adaptiveFormats; prefer <= 160kbps close to 128kbps for 30s previews
        var preferredMp4Url: String? = null
        var preferredMp4Bitrate = -1
        var fallbackMp4Url: String? = null
        var fallbackMp4LowestBitrate = Int.MAX_VALUE

        var preferredWebmUrl: String? = null
        var preferredWebmBitrate = -1
        var fallbackWebmUrl: String? = null
        var fallbackWebmLowestBitrate = Int.MAX_VALUE

        for (fmt in candidates) {
            val mime = fmt.mimeType.lowercase()
            if (mime.contains("video")) continue
            val url = fmt.url.takeIf { it.startsWith("http") } ?: continue
            val bitrate = fmt.bitrate
            if (mime.startsWith("audio/mp4")) {
                if (bitrate in 1..PREVIEW_MAX_PREFERRED_BITRATE_BPS) {
                    if (bitrate >= preferredMp4Bitrate ||
                        kotlin.math.abs(bitrate - PREVIEW_IDEAL_BITRATE_BPS) < kotlin.math.abs(preferredMp4Bitrate - PREVIEW_IDEAL_BITRATE_BPS)
                    ) {
                        preferredMp4Bitrate = bitrate
                        preferredMp4Url = url
                    }
                } else if (bitrate < fallbackMp4LowestBitrate) {
                    fallbackMp4LowestBitrate = bitrate
                    fallbackMp4Url = url
                }
            } else if (mime.startsWith("audio/webm")) {
                if (bitrate in 1..PREVIEW_MAX_PREFERRED_BITRATE_BPS) {
                    if (bitrate >= preferredWebmBitrate ||
                        kotlin.math.abs(bitrate - PREVIEW_IDEAL_BITRATE_BPS) < kotlin.math.abs(preferredWebmBitrate - PREVIEW_IDEAL_BITRATE_BPS)
                    ) {
                        preferredWebmBitrate = bitrate
                        preferredWebmUrl = url
                    }
                } else if (bitrate < fallbackWebmLowestBitrate) {
                    fallbackWebmLowestBitrate = bitrate
                    fallbackWebmUrl = url
                }
            }
        }

        val chosen = preferredMp4Url ?: preferredWebmUrl ?: fallbackMp4Url ?: fallbackWebmUrl
        return chosen?.let { ProviderNormalizer.normalizeHttpsUrl(it) }
    }

    internal fun upgradeYtmArtworkUrl(rawUrl: String?, videoId: String): String {
        if (!rawUrl.isNullOrBlank()) {
            val clean = rawUrl.replace(Regex("=w\\d+-h\\d+[^\"&\\s]*"), "=w544-h544-l90-rj")
            ProviderNormalizer.normalizeHttpsUrl(clean)?.let { return it }
        }
        return "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    }

    internal fun parseDurationSeconds(text: String): Int {
        val parts = text.trim().split(":")
        return when (parts.size) {
            2 -> {
                val m = parts[0].toIntOrNull() ?: return 0
                val s = parts[1].toIntOrNull() ?: return 0
                m * 60 + s
            }
            3 -> {
                val h = parts[0].toIntOrNull() ?: return 0
                val m = parts[1].toIntOrNull() ?: return 0
                val s = parts[2].toIntOrNull() ?: return 0
                h * 3600 + m * 60 + s
            }
            else -> 0
        }
    }

    internal fun isGreyedOutDisplayPolicy(policy: String?): Boolean =
        policy.equals("MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT", ignoreCase = true)

    internal fun isBlockedMusicVideoType(videoType: String?): Boolean =
        !videoType.isNullOrBlank() && (
            videoType == "MUSIC_VIDEO_TYPE_PODCAST_EPISODE" ||
                videoType == "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"
            )

    internal fun isExplicitVideoSubtitleText(subtitleText: String): Boolean {
        val blockedTypes = setOf("video", "podcast", "episode", "interview", "audiobook", "live")
        return subtitleText.split("•").any { it.trim().lowercase() in blockedTypes }
    }

    private fun isGreyedOutOrDisabledRenderer(renderer: JSONObject): Boolean {
        if (isGreyedOutDisplayPolicy(renderer.optString("musicItemRendererDisplayPolicy"))) {
            return true
        }
        val playRenderer = renderer.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
        if (playRenderer?.optBoolean("disabled", false) == true) {
            return true
        }
        return false
    }

    private fun isUnsupportedMusicVideoType(renderer: JSONObject): Boolean {
        val overlayType = renderer.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optJSONObject("watchEndpointMusicSupportedConfigs")
            ?.optJSONObject("watchEndpointMusicConfig")
            ?.optString("musicVideoType")
        if (isBlockedMusicVideoType(overlayType)) {
            return true
        }
        val firstColRuns = extractColumnRuns(renderer.optJSONArray("flexColumns")?.optJSONObject(0))
        if (firstColRuns != null) {
            for (i in 0 until firstColRuns.length()) {
                val navType = firstColRuns.optJSONObject(i)
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("watchEndpoint")
                    ?.optJSONObject("watchEndpointMusicSupportedConfigs")
                    ?.optJSONObject("watchEndpointMusicConfig")
                    ?.optString("musicVideoType")
                if (isBlockedMusicVideoType(navType)) {
                    return true
                }
            }
        }
        return false
    }

    private fun isExplicitVideoRenderer(runs: JSONArray?, fallbackLine: String): Boolean {
        val blockedTypes = setOf("video", "podcast", "episode", "interview", "audiobook", "live")
        if (runs != null) {
            for (i in 0 until runs.length()) {
                val txt = runs.optJSONObject(i)?.optString("text")?.trim().orEmpty().lowercase()
                if (txt in blockedTypes) return true
            }
        }
        return isExplicitVideoSubtitleText(fallbackLine)
    }

    fun isCompilationOrMixTrack(
        title: String,
        artist: String = "",
        album: String = "",
        durationSec: Int = 0
    ): Boolean = ProviderNormalizer.isLowQualityOrMixTrack(
        title = title,
        artist = artist,
        album = album,
        durationSec = durationSec
    ) || durationSec > 390

    private fun collectFastShelfRenderers(root: JSONObject, out: MutableList<JSONObject>) {
        val tabs = root.optJSONObject("contents")
            ?.optJSONObject("tabbedSearchResultsRenderer")
            ?.optJSONArray("tabs") ?: return
        for (t in 0 until tabs.length()) {
            val sections = tabs.optJSONObject(t)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents") ?: continue
            for (s in 0 until sections.length()) {
                val shelfItems = sections.optJSONObject(s)
                    ?.optJSONObject("musicShelfRenderer")
                    ?.optJSONArray("contents") ?: continue
                for (i in 0 until shelfItems.length()) {
                    val renderer = shelfItems.optJSONObject(i)
                        ?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                    out.add(renderer)
                }
            }
        }
    }

    private fun collectResponsiveRenderers(node: Any?, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("musicResponsiveListItemRenderer")
                if (renderer != null) {
                    out.add(renderer)
                } else {
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        collectResponsiveRenderers(node.opt(key), out)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectResponsiveRenderers(node.opt(i), out)
                }
            }
        }
    }

    private fun extractVideoIdFromRenderer(renderer: JSONObject): String? {
        val playlistItemId = renderer.optJSONObject("playlistItemData")?.optString("videoId")
        if (!playlistItemId.isNullOrBlank()) return playlistItemId

        val overlayPlay = renderer.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId")
        if (!overlayPlay.isNullOrBlank()) return overlayPlay

        val firstColRuns = extractColumnRuns(renderer.optJSONArray("flexColumns")?.optJSONObject(0))
        if (firstColRuns != null) {
            for (i in 0 until firstColRuns.length()) {
                val navVid = firstColRuns.optJSONObject(i)
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("watchEndpoint")
                    ?.optString("videoId")
                if (!navVid.isNullOrBlank()) return navVid
            }
        }
        return null
    }

    private fun extractColumnRuns(columnObj: JSONObject?): JSONArray? =
        columnObj?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")

    private fun extractColumnText(columnObj: JSONObject?): String? {
        val runs = extractColumnRuns(columnObj) ?: return null
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            val t = runs.optJSONObject(i)?.optString("text").orEmpty()
            sb.append(t)
        }
        return sb.toString().trim().takeIf { it.isNotEmpty() }
    }

    private fun parseSubtitleSegments(runs: JSONArray?, fallbackLine: String): Triple<String, String, Int> {
        val artistParts = mutableListOf<String>()
        var album = "Single"
        var durationSec = 0

        if (runs != null && runs.length() > 0) {
            val currentGroup = mutableListOf<JSONObject>()
            val groups = mutableListOf<List<JSONObject>>()
            for (i in 0 until runs.length()) {
                val run = runs.optJSONObject(i) ?: continue
                val txt = run.optString("text")
                if (txt.contains("•")) {
                    if (currentGroup.isNotEmpty()) {
                        groups.add(currentGroup.toList())
                        currentGroup.clear()
                    }
                } else if (txt.isNotBlank()) {
                    currentGroup.add(run)
                }
            }
            if (currentGroup.isNotEmpty()) groups.add(currentGroup)

            for (group in groups) {
                val groupText = group.joinToString("") { it.optString("text") }.trim()
                if (groupText.equals("Song", ignoreCase = true) || groupText.equals("Video", ignoreCase = true)) {
                    continue
                }
                val parsedDur = parseDurationSeconds(groupText)
                if (parsedDur > 0) {
                    durationSec = parsedDur
                    continue
                }
                val isAlbumRun = group.any {
                    it.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId")
                        ?.startsWith("MPREb") == true
                }
                if (isAlbumRun) {
                    album = ProviderNormalizer.cleanHtmlEntities(groupText)
                } else if (artistParts.isEmpty()) {
                    artistParts.add(ProviderNormalizer.cleanHtmlEntities(groupText))
                } else if (album == "Single") {
                    album = ProviderNormalizer.cleanHtmlEntities(groupText)
                }
            }
        }

        if (artistParts.isEmpty() && fallbackLine.isNotBlank()) {
            val parts = fallbackLine.split("•").map { it.trim() }.filter {
                it.isNotEmpty() && !it.equals("Song", ignoreCase = true) && parseDurationSeconds(it) == 0
            }
            if (parts.isNotEmpty()) {
                artistParts.add(ProviderNormalizer.cleanHtmlEntities(parts.first()))
                if (parts.size >= 2) album = ProviderNormalizer.cleanHtmlEntities(parts[1])
            }
        }

        return Triple(artistParts.joinToString(", ").ifBlank { "Various Artists" }, album, durationSec)
    }

    private fun extractBestThumbnail(renderer: JSONObject): String? {
        val thumbs = renderer.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: return null
        var bestSquareUrl: String? = null
        var bestSquareWidth = -1
        var bestAnyUrl: String? = null
        var bestAnyWidth = -1
        for (i in 0 until thumbs.length()) {
            val item = thumbs.optJSONObject(i) ?: continue
            val w = item.optInt("width", 0)
            val h = item.optInt("height", 0)
            val u = item.optString("url").takeIf { it.startsWith("http") } ?: continue
            if (w > 0 && w == h && w >= bestSquareWidth) {
                bestSquareWidth = w
                bestSquareUrl = u
            }
            if (w >= bestAnyWidth) {
                bestAnyWidth = w
                bestAnyUrl = u
            }
        }
        return bestSquareUrl ?: bestAnyUrl
    }

    @Synchronized
    private fun getCachedStreamEntry(videoId: String): CachedStream? {
        val entry = streamCache[videoId] ?: return null
        if (System.currentTimeMillis() - entry.cachedAtMs > STREAM_TTL_MS) {
            streamCache.remove(videoId)
            return null
        }
        return entry
    }

    @Synchronized
    fun getCachedStreamUrl(videoId: String): String? = getCachedStreamEntry(videoId)?.url

    @Synchronized
    private fun putCachedStreamUrl(
        videoId: String,
        url: String,
        userAgent: String = YTM_STREAM_USER_AGENT,
        durationSeconds: Int = 0
    ) {
        if (urlUserAgentMap.size >= MAX_STREAM_CACHE * 2) {
            urlUserAgentMap.clear()
        }
        urlUserAgentMap[url] = userAgent
        streamCache[videoId] = CachedStream(url, userAgent, System.currentTimeMillis(), durationSeconds)
    }

    @Synchronized
    fun clearStreamCache() {
        streamCache.clear()
        urlUserAgentMap.clear()
        unplayableVideoCache.clear()
        synchronized(squareArtworkCache) {
            squareArtworkCache.clear()
        }
    }

    private data class PlayerClientProfile(
        val name: String,
        val version: String,
        val clientIdHeader: String,
        val userAgent: String,
        val extraFields: Map<String, Any>
    )

    override fun clearQueryCache() {
        rateGuard.clearQueryCache()
        clearStreamCache()
    }
}
