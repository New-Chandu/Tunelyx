package com.chandyou.tunelyx.data

import android.util.Log
import com.chandyou.tunelyx.data.providers.ProviderNormalizer
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64
import kotlin.math.abs

enum class LyricsProvider(
    val id: String,
    val displayName: String,
    val supportsSynced: Boolean
) {
    YOUTUBE_MUSIC("YOUTUBE_MUSIC", "YouTube Music", true),
    LRCLIB("LRCLIB", "LRCLIB", true),
    NETEASE("NETEASE", "NetEase", true),
    KUGOU("KUGOU", "KuGou", true),
    QQ_MUSIC("QQ_MUSIC", "QQ Music", true),
    YT_CAPTIONS("YT_CAPTIONS", "YT Captions", true)
}

data class LyricWord(
    val timestampMs: Long,
    val text: String
)

data class TimedLyricWord(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class LyricLine(
    val timestampMs: Long?,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val endTimestampMs: Long? = null
)

data class TrackLyrics(
    val trackId: String,
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val source: String,
    val sourceDurationSeconds: Int = 0
) {
    val isAvailable: Boolean
        get() = lines.isNotEmpty()

    /**
     * Returns only the lines falling inside the playable preview window when synced,
     * or empty when synced timestamps are unavailable.
     */
    fun playableWindowLines(
        trackDurationSeconds: Int,
        windowEndMs: Long = 30_000L,
        provider: MusicProvider = MusicProvider.JIOSAAVN
    ): List<LyricLine> {
        if (lines.isEmpty() || !isSynced) return emptyList()
        if (provider == MusicProvider.ITUNES) {
            return lines
        }
        val inWindow = lines.filter { line ->
            val ts = line.timestampMs ?: return@filter false
            ts in 0L..windowEndMs
        }
        if (inWindow.isNotEmpty()) return inWindow
        return lines.take(10)
    }

    /**
     * Aligns synced lyrics cleanly to what is actually playing in the 30s preview window:
     * - Full tracks starting from 0:00 keep [0 .. windowEndMs + lookahead], cleaning boilerplate metadata lines.
     * - Highlight clips (e.g., iTunes 30s chorus snippets or fallback clips) detect the repeated chorus anchor
     *   in the song and shift timestamps onto [0 .. windowEndMs] so lyrics match the played section.
     */
    fun alignedPreviewLines(
        trackDurationSeconds: Int,
        windowEndMs: Long = 30_000L,
        provider: MusicProvider = MusicProvider.JIOSAAVN,
        isHighlightClip: Boolean = (provider == MusicProvider.ITUNES)
    ): List<LyricLine> {
        if (lines.isEmpty() || !isSynced) return emptyList()
        val vocalLines = lines.filter { line ->
            line.timestampMs != null && !LyricsRepository.isMetadataOrCreditLine(line.text)
        }.ifEmpty { lines.filter { it.timestampMs != null } }
        if (vocalLines.isEmpty()) return emptyList()

        // Arbitrary 30s highlight snippets (e.g. iTunes or JioSaavn _96_p clips) start at an
        // undocumented cut point inside the track; never fabricate guessed chorus timestamps.
        if (isHighlightClip) {
            return emptyList()
        }

        val lookaheadEndMs = windowEndMs + 4_500L
        val inWindow = vocalLines.filter { line ->
            val ts = line.timestampMs ?: return@filter false
            ts in 0L..lookaheadEndMs
        }
        return if (inWindow.any { (it.timestampMs ?: Long.MAX_VALUE) <= windowEndMs }) {
            inWindow
        } else {
            emptyList()
        }
    }

    internal fun detectHighlightAnchorMs(vocalLines: List<LyricLine>, totalDurationSec: Int): Long {
        if (vocalLines.size <= 3) return vocalLines.firstOrNull()?.timestampMs ?: 0L
        val totalMs = (totalDurationSec.coerceAtLeast(60) * 1000L)
        val bandStartMs = (totalMs * 0.20).toLong().coerceAtLeast(20_000L)
        val bandEndMs = (totalMs * 0.68).toLong().coerceAtLeast(bandStartMs + 25_000L)

        fun normLine(s: String): String = s.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val counts = HashMap<String, Int>()
        for (line in vocalLines) {
            val n = normLine(line.text)
            if (n.split(" ").size >= 3 || n.length >= 12) {
                counts[n] = (counts[n] ?: 0) + 1
            }
        }

        // Prefer first occurrence inside [20%..68%] of a line that repeats elsewhere (chorus/hook)
        val chorusStart = vocalLines.firstOrNull { line ->
            val ts = line.timestampMs ?: return@firstOrNull false
            val n = normLine(line.text)
            ts in bandStartMs..bandEndMs && (counts[n] ?: 0) >= 2
        }?.timestampMs
        if (chorusStart != null) return chorusStart

        val fallbackTargetMs = (totalMs * 0.34).toLong()
        return vocalLines.firstOrNull { (it.timestampMs ?: 0L) >= fallbackTargetMs }?.timestampMs
            ?: vocalLines[vocalLines.size / 3].timestampMs
            ?: 0L
    }

    /**
     * Finds the active synced line for [positionMs].
     */
    fun activeLineIndex(positionMs: Long, candidateLines: List<LyricLine> = lines): Int {
        if (!isSynced || candidateLines.isEmpty()) return -1
        var active = -1
        for (i in candidateLines.indices) {
            val ts = candidateLines[i].timestampMs ?: continue
            if (ts <= positionMs) {
                active = i
            } else {
                break
            }
        }
        return active
    }

    /**
     * Returns the 0-based index of the active word inside [candidateLines] at [lineIndex]
     * for [positionMs]. Uses enhanced word timestamps when present, and falls back to
     * proportional timing across the line window for line-synced sources.
     */
    fun activeWordIndex(lineIndex: Int, positionMs: Long, candidateLines: List<LyricLine> = lines): Int {
        if (!isSynced || lineIndex !in candidateLines.indices) return -1
        val line = candidateLines[lineIndex]
        if (line.words.isNotEmpty()) {
            var active = 0
            for (i in line.words.indices) {
                if (line.words[i].timestampMs <= positionMs) {
                    active = i
                } else {
                    break
                }
            }
            return active
        }
        val startMs = line.timestampMs ?: return -1
        val words = line.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return -1
        val nextStart = candidateLines.getOrNull(lineIndex + 1)?.timestampMs
        val rawEnd = line.endTimestampMs ?: nextStart ?: (startMs + 3_200L)
        val rawGap = rawEnd - startMs
        val effectiveEnd = if (line.endTimestampMs != null || rawGap <= 4_500L) {
            rawEnd.coerceIn(startMs + 450L, startMs + 5_500L)
        } else {
            val estimatedVocalSpanMs = (words.size * 520L + 600L).coerceIn(1_800L, 4_200L)
            (startMs + estimatedVocalSpanMs).coerceAtLeast(startMs + 450L)
        }
        val spanMs = (effectiveEnd - startMs).coerceAtLeast(1L)
        val elapsedMs = (positionMs - startMs).coerceAtLeast(0L)
        val fraction = (elapsedMs.toFloat() / spanMs.toFloat()).coerceIn(0f, 0.9999f)

        val totalWeight = words.sumOf { it.length + 1 }.coerceAtLeast(1)
        var cumulative = 0
        for (i in words.indices) {
            cumulative += words[i].length + 1
            if (fraction < cumulative.toFloat() / totalWeight.toFloat()) {
                return i
            }
        }
        return words.lastIndex
    }

    /**
     * Resolves per-word start/end timestamps for word-by-word animation (`FlowyLyricsView`).
     * Uses exact enhanced LRC `<mm:ss.xx>` timestamps when available, and distributes time across
     * words by character length within a natural vocal span so words don't stall across instrumental pauses.
     */
    fun resolvedWordsForLine(lineIndex: Int, candidateLines: List<LyricLine> = lines): List<TimedLyricWord> {
        if (!isSynced || lineIndex !in candidateLines.indices) return emptyList()
        val line = candidateLines[lineIndex]
        val lineStart = line.timestampMs ?: return emptyList()
        val nextStart = candidateLines.getOrNull(lineIndex + 1)?.timestampMs
        val gapEnd = (line.endTimestampMs ?: nextStart ?: (lineStart + 3_200L))
            .coerceIn(lineStart + 450L, lineStart + 5_500L)

        if (line.words.isNotEmpty()) {
            return line.words.mapIndexed { idx, w ->
                val start = w.timestampMs
                val end = line.words.getOrNull(idx + 1)?.timestampMs?.coerceAtLeast(start + 120L)
                    ?: gapEnd.coerceAtLeast(start + 180L)
                TimedLyricWord(startMs = start, endMs = end, text = w.text)
            }
        }

        val tokens = line.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        val rawEnd = line.endTimestampMs ?: nextStart ?: (lineStart + 3_200L)
        val rawGap = rawEnd - lineStart
        val lineEnd = if (line.endTimestampMs != null || rawGap <= 4_500L) {
            gapEnd
        } else {
            val estimatedVocalSpanMs = (tokens.size * 520L + 600L).coerceIn(1_800L, 4_200L)
            minOf(gapEnd, lineStart + estimatedVocalSpanMs).coerceAtLeast(lineStart + 450L)
        }
        val span = (lineEnd - lineStart).coerceAtLeast(1L)
        val totalWeight = tokens.sumOf { it.length + 1 }.coerceAtLeast(1)
        var accWeight = 0
        return tokens.map { token ->
            val wordStart = lineStart + (span * accWeight / totalWeight)
            accWeight += token.length + 1
            val wordEnd = (lineStart + (span * accWeight / totalWeight)).coerceAtLeast(wordStart + 90L)
            TimedLyricWord(startMs = wordStart, endMs = wordEnd, text = token)
        }
    }
}

object LyricsRepository {

    private const val LRCLIB_GET_ENDPOINT = "https://lrclib.net/api/get"
    private const val LRCLIB_SEARCH_ENDPOINT = "https://lrclib.net/api/search"
    private const val YTM_NEXT_ENDPOINT = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false"
    private const val YTM_BROWSE_ENDPOINT = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val YTM_SEARCH_ENDPOINT = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val YT_PLAYER_ENDPOINT = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
    private const val NETEASE_SEARCH_ENDPOINT = "https://music.163.com/api/search/get/web"
    private const val NETEASE_LYRIC_ENDPOINT = "https://music.163.com/api/song/lyric"
    private const val KUGOU_SEARCH_ENDPOINT = "https://lyrics.kugou.com/search"
    private const val KUGOU_DOWNLOAD_ENDPOINT = "https://lyrics.kugou.com/download"
    private const val QQ_SEARCH_ENDPOINT = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp"
    private const val QQ_LYRIC_ENDPOINT = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg"

    private const val CONNECT_TIMEOUT_MS = 4500
    private const val READ_TIMEOUT_MS = 5500
    private const val MAX_CACHE_ENTRIES = 120
    private val LRC_TAG_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val LRC_WORD_TAG_REGEX = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val LRC_OFFSET_REGEX = Regex("""(?i)\[\s*offset\s*:\s*([+-]?\d+)\s*]""")
    private val METADATA_LINE_REGEX = Regex(
        """^(?:작사|작곡|편곡|作词|作曲|编曲|制作人|演唱|lyricist\s*:|lyrics\s*by|composer\s*:|music\s*by|produced\s*by|mixed\s*by|arranged\s*by|♪+|\*+|instrumental)$""",
        RegexOption.IGNORE_CASE
    )
    private val METADATA_CREDIT_PREFIX_REGEX = Regex(
        """^(?:작사|작곡|편곡|作词|作曲|编曲|制作人|演唱|lyricist|lyrics\s*by|composer|music\s*by|produced\s*by|mixed\s*by|arranged\s*by)\s*[:：]""",
        RegexOption.IGNORE_CASE
    )
    private val VERSION_MODIFIERS = setOf(
        "remix", "live", "slowed", "reverb", "acoustic", "unplugged", "karaoke",
        "instrumental", "cover", "lofi", "lo-fi", "nightcore", "sped", "mashup",
        "reprise", "female", "male", "sad", "film", "8d", "mix", "dj", "tribute",
        "parody", "ringtone"
    )
    private val GENERIC_ARTIST_TOKENS = setOf(
        "singh", "kumar", "khan", "ali", "sharma", "verma", "kapoor", "patel", "rao",
        "reddy", "dj", "mc", "the", "and", "official", "music", "records", "feat",
        "with", "series", "zee", "sony", "tips", "speed", "saregama", "yrf"
    )
    private val LABEL_ARTIST_NAMES = setOf(
        "t-series", "zee music company", "zee music", "sony music india", "sony music",
        "tips official", "speed records", "saregama music", "saregama", "yrf", "times music",
        "eros now", "desi music factory"
    )

    private val memoryCache = object : LinkedHashMap<String, TrackLyrics?>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TrackLyrics?>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    fun getCachedLyrics(trackId: String): TrackLyrics? = synchronized(memoryCache) {
        memoryCache[trackId]
    }

    fun clearCache() {
        synchronized(memoryCache) {
            memoryCache.clear()
        }
    }

    fun orderedActiveProviders(
        providerOrder: List<LyricsProvider> = LyricsProvider.entries,
        enabledProviders: Set<LyricsProvider> = LyricsProvider.entries.toSet()
    ): List<LyricsProvider> {
        val normalizedOrder = (providerOrder + LyricsProvider.entries).distinct()
        return normalizedOrder.filter { it in enabledProviders }
    }

    suspend fun getLyricsForTrack(
        track: Track,
        providerOrder: List<LyricsProvider> = LyricsProvider.entries,
        enabledProviders: Set<LyricsProvider> = LyricsProvider.entries.toSet()
    ): TrackLyrics? = withContext(Dispatchers.IO) {
        val activeProviders = orderedActiveProviders(providerOrder, enabledProviders)
        if (activeProviders.isEmpty()) return@withContext null

        val cached = synchronized(memoryCache) { memoryCache[track.id] }
        if (cached != null) {
            val staleUnknownDuration = cached.sourceDurationSeconds > 35 &&
                track.durationSeconds > 35 &&
                abs(cached.sourceDurationSeconds - track.durationSeconds) > 12
            val cacheAllowedByProvider = activeProviders.any { it.displayName == cached.source }
            if (cached.isSynced && !staleUnknownDuration && cacheAllowedByProvider) {
                return@withContext cached
            }
        }

        val cleanTitle = cleanQueryField(track.title)
        if (cleanTitle.isBlank()) return@withContext null

        val artistCandidates = buildArtistCandidates(track, cleanTitle)
        val preferIndiaRegion = !track.language.equals("English", ignoreCase = true) ||
            ProviderNormalizer.hasIndianScriptOrArtistHint(track.title, track.artist, track.album.orEmpty())

        var cachedYtmVid: String? = if (track.provider == MusicProvider.YOUTUBE_MUSIC) {
            track.id.removePrefix("ytm_").removePrefix("yt_").takeIf { it.isNotBlank() }
        } else {
            null
        }
        var searchedYtmVid = cachedYtmVid != null

        fun resolveYtmVideoId(): String? {
            if (!searchedYtmVid) {
                searchedYtmVid = true
                cachedYtmVid = searchYtmVideoIdForTrack(track, cleanTitle, artistCandidates, preferIndiaRegion)
            }
            return cachedYtmVid
        }

        var resolvedSynced: TrackLyrics? = null

        for (provider in activeProviders) {
            val candidate: TrackLyrics? = when (provider) {
                LyricsProvider.YOUTUBE_MUSIC -> {
                    resolveYtmVideoId()?.let { vid ->
                        fetchFromYouTubeMusic(track.id, vid, preferIndiaRegion)
                    }
                }
                LyricsProvider.LRCLIB -> fetchBestFromLrcLib(track, cleanTitle, artistCandidates)
                LyricsProvider.NETEASE -> fetchFromNetEase(track, cleanTitle, artistCandidates)
                LyricsProvider.KUGOU -> fetchFromKugou(track, cleanTitle, artistCandidates)
                LyricsProvider.QQ_MUSIC -> fetchFromQqMusic(track, cleanTitle, artistCandidates)
                LyricsProvider.YT_CAPTIONS -> {
                    resolveYtmVideoId()?.let { vid ->
                        fetchFromYtCaptions(track, vid)
                    }
                }
            }

            if (candidate != null && candidate.isSynced && candidate.lines.count { it.timestampMs != null } >= 3) {
                resolvedSynced = candidate
                break
            }
        }

        if (resolvedSynced != null) {
            synchronized(memoryCache) {
                memoryCache[track.id] = resolvedSynced
            }
        }
        resolvedSynced
    }

    private fun buildArtistCandidates(track: Track, cleanTitle: String): List<String> {
        val raw = (track.displayArtists() + listOf(cleanQueryField(track.artist)))
            .map { cleanQueryField(it) }
            .filter {
                it.isNotBlank() &&
                    !it.equals("Various Artists", ignoreCase = true) &&
                    !LABEL_ARTIST_NAMES.contains(it.lowercase())
            }
            .distinctBy { it.lowercase() }
        val filtered = raw.filterNot { it.equals(cleanTitle, ignoreCase = true) }
        return if (filtered.isNotEmpty()) filtered.take(4) else listOf("")
    }

    private fun fetchBestFromLrcLib(
        track: Track,
        cleanTitle: String,
        artistCandidates: List<String>
    ): TrackLyrics? {
        for (artist in artistCandidates) {
            val exact = fetchFromLrcLibGet(track, cleanTitle, artist)
            if (exact != null && exact.isSynced) return exact
        }

        var bestCandidate: TrackLyrics? = null
        var bestScore = Int.MIN_VALUE

        for (artist in artistCandidates) {
            val queries = buildList {
                if (artist.isNotBlank()) {
                    add("$LRCLIB_SEARCH_ENDPOINT?track_name=${encode(cleanTitle)}&artist_name=${encode(artist)}")
                }
                val q = if (artist.isNotBlank()) "$cleanTitle $artist" else cleanTitle
                add("$LRCLIB_SEARCH_ENDPOINT?q=${encode(q)}")
            }

            for (url in queries) {
                val body = httpGet(url) ?: continue
                val arr = runCatching { JSONArray(body) }.getOrNull() ?: continue
                for (i in 0 until arr.length().coerceAtMost(14)) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("instrumental", false)) continue
                    val candTrack = obj.optString("trackName").ifBlank { obj.optString("name") }
                    val candAlbum = obj.optString("albumName")
                    val candArtist = obj.optString("artistName")
                    val candDur = obj.optDouble("duration", 0.0).toInt()
                    val score = scoreCandidateMatch(
                        track = track,
                        cleanTitle = cleanTitle,
                        targetArtists = artistCandidates,
                        candTrackRaw = candTrack,
                        candArtistRaw = candArtist,
                        candDuration = candDur,
                        candAlbumRaw = candAlbum
                    )
                    if (score < 55) continue
                    val parsed = parseLyricsJsonObject(track.id, obj, "LRCLIB") ?: continue
                    val effectiveScore = score + if (parsed.isSynced) 25 else 0
                    if (effectiveScore > bestScore) {
                        bestScore = effectiveScore
                        bestCandidate = parsed
                    }
                }
                val hasCloseDuration = track.durationSeconds <= 35 ||
                    (bestCandidate != null && abs(bestCandidate.sourceDurationSeconds - track.durationSeconds) <= 4)
                if (bestCandidate?.isSynced == true && hasCloseDuration && bestScore >= 135) {
                    return bestCandidate
                }
            }
        }
        return bestCandidate
    }

    private fun fetchFromLrcLibGet(track: Track, title: String, artist: String): TrackLyrics? {
        val cleanAlbum = track.album?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("Single", ignoreCase = true) }
            ?.let { cleanQueryField(it) }
            ?.takeIf { it.isNotBlank() }

        val paramVariants = buildList {
            if (cleanAlbum != null) {
                add(buildList {
                    add("track_name=${encode(title)}")
                    if (artist.isNotBlank()) add("artist_name=${encode(artist)}")
                    add("album_name=${encode(cleanAlbum)}")
                    if (track.durationSeconds > 35) add("duration=${track.durationSeconds}")
                }.joinToString("&"))
            }
            add(buildList {
                add("track_name=${encode(title)}")
                if (artist.isNotBlank()) add("artist_name=${encode(artist)}")
                if (track.durationSeconds > 35) add("duration=${track.durationSeconds}")
            }.joinToString("&"))
        }

        for (params in paramVariants) {
            val body = httpGet("$LRCLIB_GET_ENDPOINT?$params") ?: continue
            val obj = runCatching { JSONObject(body) }.getOrNull() ?: continue
            val matchScore = scoreCandidateMatch(
                track = track,
                cleanTitle = title,
                targetArtists = listOf(artist),
                candTrackRaw = obj.optString("trackName").ifBlank { obj.optString("name") },
                candArtistRaw = obj.optString("artistName"),
                candDuration = obj.optDouble("duration", 0.0).toInt(),
                candAlbumRaw = obj.optString("albumName")
            )
            if (matchScore >= 50) {
                return parseLyricsJsonObject(track.id, obj, "LRCLIB")
            }
        }
        return null
    }

    internal fun scoreCandidateMatch(
        track: Track,
        cleanTitle: String,
        targetArtists: List<String>,
        candTrackRaw: String,
        candArtistRaw: String,
        candDuration: Int,
        candAlbumRaw: String = ""
    ): Int {
        val normTarget = tokenizeNormalized(cleanTitle)
        val normCand = tokenizeNormalized(cleanQueryField(candTrackRaw))
        if (normTarget.isEmpty() || normCand.isEmpty()) return -1000

        // Reject version mismatches (e.g. target is original song, candidate is slowed/remix/reprise/cover)
        val rawLowerTrack = "${track.title} ${track.album.orEmpty()}".lowercase()
        val rawLowerCand = "$candTrackRaw $candAlbumRaw".lowercase()
        for (mod in VERSION_MODIFIERS) {
            val candHas = Regex("""\b${Regex.escape(mod)}\b""").containsMatchIn(rawLowerCand)
            val trackHas = Regex("""\b${Regex.escape(mod)}\b""").containsMatchIn(rawLowerTrack)
            if (candHas && !trackHas) {
                return -1000
            }
        }

        val overlap = normTarget.intersect(normCand).size
        val union = normTarget.union(normCand).size
        val jaccard = overlap.toFloat() / union.coerceAtLeast(1).toFloat()
        val containment = overlap.toFloat() / normTarget.size.coerceAtLeast(1).toFloat()
        if (containment < 0.80f && jaccard < 0.65f) return -1000

        var score = (jaccard * 60).toInt() + if (containment >= 1.0f) 20 else 0

        // Avoid generic surname collisions like "Singh" or "Kumar" matching completely different artists
        val candArtistTokens = tokenizeNormalized(candArtistRaw)
        val targetArtistTokens = targetArtists.flatMap { tokenizeNormalized(it) }.toSet()
        val sharedArtistTokens = candArtistTokens.intersect(targetArtistTokens)
        val hasDistinctiveArtistMatch = sharedArtistTokens.any { !GENERIC_ARTIST_TOKENS.contains(it) }
        val artistMatched = hasDistinctiveArtistMatch || sharedArtistTokens.size >= 2
        if (artistMatched) {
            score += 45
        } else if (jaccard < 0.98f || sharedArtistTokens.isEmpty()) {
            return -500
        }

        // Strict duration alignment prevents picking wrong edits or MV versions shifted by intros
        if (track.durationSeconds > 35 && candDuration > 35) {
            val diff = abs(track.durationSeconds - candDuration)
            when {
                diff <= 4 -> score += 50
                diff <= 8 -> score += 20
                diff <= 12 -> score -= 15
                else -> return -800
            }
        }
        return score
    }

    private fun fetchFromYouTubeMusic(
        trackId: String,
        videoId: String,
        preferIndiaRegion: Boolean = true
    ): TrackLyrics? {
        val headers = mapOf(
            "Origin" to "https://music.youtube.com",
            "Referer" to "https://music.youtube.com/",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to "1.20260201.01.00"
        )
        val regions = if (preferIndiaRegion) listOf("IN", "US") else listOf("US", "IN")
        for (gl in regions) {
            val nextBody = JSONObject().apply {
                put("videoId", videoId)
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", "1.20260201.01.00")
                        put("hl", "en")
                        put("gl", gl)
                    })
                })
            }.toString()
            val nextResp = httpPost(YTM_NEXT_ENDPOINT, nextBody, headers) ?: continue
            val browseId = extractYtmLyricsBrowseId(runCatching { JSONObject(nextResp) }.getOrNull()) ?: continue

            val browseBody = JSONObject().apply {
                put("browseId", browseId)
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", "1.20260201.01.00")
                        put("hl", "en")
                        put("gl", gl)
                    })
                })
            }.toString()
            val browseResp = httpPost(YTM_BROWSE_ENDPOINT, browseBody, headers) ?: continue
            val browseJson = runCatching { JSONObject(browseResp) }.getOrNull() ?: continue
            val parsed = parseYtmBrowseLyrics(trackId, browseJson)
            if (parsed != null) return parsed
        }
        return null
    }

    internal fun extractYtmLyricsBrowseId(nextJson: JSONObject?): String? {
        if (nextJson == null) return null
        val tabs = nextJson.optJSONObject("contents")
            ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
            ?.optJSONObject("tabbedRenderer")
            ?.optJSONObject("watchNextTabbedResultsRenderer")
            ?.optJSONArray("tabs") ?: return null
        for (i in 0 until tabs.length()) {
            val tabRenderer = tabs.optJSONObject(i)?.optJSONObject("tabRenderer") ?: continue
            val browseId = tabRenderer.optJSONObject("endpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
                .orEmpty()
            if (browseId.startsWith("MPLYt")) return browseId
            val title = tabRenderer.optString("title")
            if (title.equals("Lyrics", ignoreCase = true) && browseId.isNotBlank()) return browseId
        }
        return null
    }

    internal fun parseYtmBrowseLyrics(trackId: String, browseJson: JSONObject): TrackLyrics? {
        val timedLines = mutableListOf<LyricLine>()

        fun parseYtmCueLine(lineObj: JSONObject): LyricLine? {
            val lyricText = lineObj.optString("lyricLine").trim()
            val cueRange = lineObj.optJSONObject("cueRange")
            val startMs = cueRange?.optString("startTimeMilliseconds")?.toLongOrNull() ?: return null
            val endMs = cueRange.optString("endTimeMilliseconds")?.toLongOrNull()
                ?.takeIf { it > startMs }
            if (lyricText.isEmpty()) return null
            return LyricLine(timestampMs = startMs, text = lyricText, endTimestampMs = endMs)
        }

        fun walk(node: Any?, depth: Int = 0) {
            if (depth > 28) return
            when (node) {
                is JSONObject -> {
                    val timedRenderer = node.optJSONObject("timedLyricsData") ?: node.optJSONObject("lyricsTimedListRenderer")
                    if (timedRenderer != null) {
                        val arr = timedRenderer.optJSONArray("timedLyricsData") ?: timedRenderer.optJSONArray("lines")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val parsed = arr.optJSONObject(i)?.let(::parseYtmCueLine) ?: continue
                                timedLines.add(parsed)
                            }
                        }
                    }

                    val timedModel = node.optJSONArray("timedLyricsData")
                    if (timedModel != null && timedLines.isEmpty()) {
                        for (i in 0 until timedModel.length()) {
                            val parsed = timedModel.optJSONObject(i)?.let(::parseYtmCueLine) ?: continue
                            timedLines.add(parsed)
                        }
                    }

                    val keys = node.keys()
                    while (keys.hasNext()) {
                        walk(node.opt(keys.next()), depth + 1)
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walk(node.opt(i), depth + 1)
                    }
                }
            }
        }

        walk(browseJson)
        return if (timedLines.size >= 3) {
            TrackLyrics(
                trackId = trackId,
                lines = timedLines.sortedBy { it.timestampMs ?: 0L },
                isSynced = true,
                source = "YouTube Music"
            )
        } else {
            null
        }
    }

    private fun searchYtmVideoIdForTrack(
        track: Track,
        cleanTitle: String,
        artistCandidates: List<String>,
        preferIndiaRegion: Boolean
    ): String? {
        val artistHint = artistCandidates.firstOrNull { it.isNotBlank() }.orEmpty()
        val query = if (artistHint.isNotBlank()) "$cleanTitle $artistHint" else cleanTitle
        val headers = mapOf(
            "Origin" to "https://music.youtube.com",
            "Referer" to "https://music.youtube.com/",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to "1.20260201.01.00"
        )
        val gl = if (preferIndiaRegion) "IN" else "US"
        val body = JSONObject().apply {
            put("query", query)
            put("params", "EgWKAQIIAWoKEAoQAxAEEAkQBQ==")
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20260201.01.00")
                    put("hl", "en")
                    put("gl", gl)
                })
            })
        }.toString()
        val resp = httpPost(YTM_SEARCH_ENDPOINT, body, headers) ?: return null
        val root = runCatching { JSONObject(resp) }.getOrNull() ?: return null
        var bestVid: String? = null
        var bestScore = Int.MIN_VALUE

        fun walkSearch(node: Any?, depth: Int = 0) {
            if (depth > 22) return
            when (node) {
                is JSONObject -> {
                    val renderer = node.optJSONObject("musicResponsiveListItemRenderer")
                    if (renderer != null) {
                        val videoId = renderer.optJSONObject("playlistItemData")?.optString("videoId").orEmpty()
                        if (videoId.isNotBlank()) {
                            val flexCols = renderer.optJSONArray("flexColumns")
                            val col0Runs = flexCols?.optJSONObject(0)
                                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                ?.optJSONObject("text")?.optJSONArray("runs")
                            val candTitle = col0Runs?.optJSONObject(0)?.optString("text").orEmpty()
                            val col1Runs = flexCols?.optJSONObject(1)
                                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                ?.optJSONObject("text")?.optJSONArray("runs")
                            val col1Text = buildString {
                                if (col1Runs != null) {
                                    for (i in 0 until col1Runs.length()) {
                                        append(col1Runs.optJSONObject(i)?.optString("text").orEmpty())
                                    }
                                }
                            }
                            if (candTitle.isNotBlank()) {
                                val score = scoreCandidateMatch(
                                    track = track,
                                    cleanTitle = cleanTitle,
                                    targetArtists = artistCandidates,
                                    candTrackRaw = candTitle,
                                    candArtistRaw = col1Text,
                                    candDuration = 0
                                )
                                if (score >= 70 && score > bestScore) {
                                    bestScore = score
                                    bestVid = videoId
                                }
                            }
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        walkSearch(node.opt(keys.next()), depth + 1)
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walkSearch(node.opt(i), depth + 1)
                    }
                }
            }
        }
        walkSearch(root)
        return bestVid
    }

    private fun fetchFromQqMusic(
        track: Track,
        cleanTitle: String,
        artistCandidates: List<String>
    ): TrackLyrics? {
        val artistHint = artistCandidates.firstOrNull { it.isNotBlank() }.orEmpty()
        val query = if (artistHint.isNotBlank()) "$cleanTitle $artistHint" else cleanTitle
        val headers = mapOf(
            "Referer" to "https://y.qq.com/",
            "Origin" to "https://y.qq.com"
        )
        val searchUrl = "$QQ_SEARCH_ENDPOINT?format=json&inCharset=utf-8&outCharset=utf-8&n=8&p=1&cr=1&t=0&w=${encode(query)}"
        val searchBody = httpGet(searchUrl, headers) ?: return null
        val bestSong = selectBestQqSongMid(
            track = track,
            cleanTitle = cleanTitle,
            targetArtists = artistCandidates,
            searchJsonText = searchBody
        ) ?: return null

        val lyricUrl = "$QQ_LYRIC_ENDPOINT?songmid=${encode(bestSong.first)}&format=json&nobase64=0"
        val lyricBody = httpGet(lyricUrl, headers) ?: return null
        return parseQqLyricResponse(track.id, lyricBody, bestSong.second)
    }

    internal fun selectBestQqSongMid(
        track: Track,
        cleanTitle: String,
        targetArtists: List<String>,
        searchJsonText: String
    ): Pair<String, Int>? {
        val root = runCatching { JSONObject(searchJsonText) }.getOrNull() ?: return null
        val list = root.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list") ?: return null
        var best: Pair<String, Int>? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until list.length()) {
            val obj = list.optJSONObject(i) ?: continue
            val songMid = obj.optString("songmid").trim()
            if (songMid.isEmpty()) continue
            val candTitle = obj.optString("songname")
            val singers = obj.optJSONArray("singer")
            val candArtist = if (singers != null) {
                (0 until singers.length()).mapNotNull { idx ->
                    singers.optJSONObject(idx)?.optString("name")?.takeIf { it.isNotBlank() }
                }.joinToString(", ")
            } else ""
            val candDur = obj.optInt("interval", 0)
            val candAlbum = obj.optString("albumname")
            val score = scoreCandidateMatch(
                track = track,
                cleanTitle = cleanTitle,
                targetArtists = targetArtists,
                candTrackRaw = candTitle,
                candArtistRaw = candArtist,
                candDuration = candDur,
                candAlbumRaw = candAlbum
            )
            if (score >= 60 && score > bestScore) {
                bestScore = score
                best = songMid to candDur
            }
        }
        return best
    }

    internal fun parseQqLyricResponse(
        trackId: String,
        lyricJsonText: String,
        sourceDurationSeconds: Int = 0
    ): TrackLyrics? {
        val cleanJson = lyricJsonText.trim()
            .removePrefix("callback(")
            .removeSuffix(")")
            .trim()
        val root = runCatching { JSONObject(cleanJson) }.getOrNull() ?: return null
        val b64 = root.optString("lyric").trim()
        return decodeQqBase64LrcContent(trackId, b64, sourceDurationSeconds)
    }

    internal fun decodeQqBase64LrcContent(
        trackId: String,
        base64Content: String,
        sourceDurationSeconds: Int = 0
    ): TrackLyrics? {
        val b64 = base64Content.trim()
        if (b64.isEmpty()) return null
        val decodedRaw = runCatching {
            String(Base64.getDecoder().decode(b64), Charsets.UTF_8)
        }.getOrNull().orEmpty()
        if (decodedRaw.isBlank()) return null
        val decoded = decodedRaw
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
        return parseSyncedOrPlainText(trackId, decoded, "QQ Music", sourceDurationSeconds)
    }

    private fun fetchFromYtCaptions(track: Track, videoId: String): TrackLyrics? {
        val playerBody = JSONObject().apply {
            put("videoId", videoId)
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20260201.01.00")
                    put("hl", "en")
                    put("gl", "US")
                })
            })
        }.toString()
        val headers = mapOf(
            "Origin" to "https://www.youtube.com",
            "Referer" to "https://www.youtube.com/watch?v=$videoId"
        )
        val resp = httpPost(YT_PLAYER_ENDPOINT, playerBody, headers) ?: return null
        val root = runCatching { JSONObject(resp) }.getOrNull() ?: return null
        val captionTracks = root.optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?.optJSONArray("captionTracks") ?: return null
        if (captionTracks.length() == 0) return null

        val preferredLangCode = if (track.language.equals("Hindi", ignoreCase = true)) "hi" else "en"
        var chosenBaseUrl: String? = null
        var chosenScore = Int.MIN_VALUE
        for (i in 0 until captionTracks.length()) {
            val ct = captionTracks.optJSONObject(i) ?: continue
            val baseUrl = ct.optString("baseUrl").trim()
            if (baseUrl.isEmpty()) continue
            val vssId = ct.optString("vssId").lowercase()
            val lang = ct.optString("languageCode").lowercase()
            val kind = ct.optString("kind").lowercase()
            val isAuto = kind == "asr" || vssId.startsWith("a.")
            var score = if (!isAuto) 60 else 10
            if (lang.startsWith(preferredLangCode)) score += 30
            if (lang.startsWith("en") || lang.startsWith("hi")) score += 15
            if (score > chosenScore) {
                chosenScore = score
                chosenBaseUrl = baseUrl
            }
        }
        val targetUrl = chosenBaseUrl ?: return null
        val json3Url = if (targetUrl.contains("fmt=")) {
            targetUrl.replace(Regex("""fmt=[^&]+"""), "fmt=json3")
        } else {
            "$targetUrl&fmt=json3"
        }
        val json3Body = httpGet(json3Url, headers) ?: return null
        return parseYoutubeTimedTextJson3(track.id, json3Body, track.durationSeconds)
    }

    internal fun parseYoutubeTimedTextJson3(
        trackId: String,
        json3Text: String,
        sourceDurationSeconds: Int = 0
    ): TrackLyrics? {
        val root = runCatching { JSONObject(json3Text) }.getOrNull() ?: return null
        val events = root.optJSONArray("events") ?: return null
        val cues = mutableListOf<Triple<Long, Long?, List<Pair<Long, String>>>>()
        for (i in 0 until events.length()) {
            val ev = events.optJSONObject(i) ?: continue
            val startMs = ev.optLong("tStartMs", -1L)
            if (startMs < 0L) continue
            val durMs = ev.optLong("dDurationMs", 0L)
            val endMs = if (durMs > 0L) startMs + durMs else null
            val segs = ev.optJSONArray("segs") ?: continue
            val segPairs = mutableListOf<Pair<Long, String>>()
            for (j in 0 until segs.length()) {
                val seg = segs.optJSONObject(j) ?: continue
                val utf8 = seg.optString("utf8").replace("\n", " ").trim()
                if (utf8.isEmpty()) continue
                val segOffsetMs = seg.optLong("tOffsetMs", 0L).coerceAtLeast(0L)
                segPairs.add(segOffsetMs to utf8)
            }
            if (segPairs.isNotEmpty()) {
                cues.add(Triple(startMs, endMs, segPairs))
            }
        }
        return buildYoutubeCaptionTrackLines(trackId, cues, sourceDurationSeconds)
    }

    internal fun buildYoutubeCaptionTrackLines(
        trackId: String,
        rawCues: List<Triple<Long, Long?, List<Pair<Long, String>>>>,
        sourceDurationSeconds: Int = 0
    ): TrackLyrics? {
        val parsed = mutableListOf<LyricLine>()
        for ((startMs, endMs, segs) in rawCues) {
            if (startMs < 0L || segs.isEmpty()) continue
            val sb = StringBuilder()
            val words = mutableListOf<LyricWord>()
            for ((segOffsetMs, utf8) in segs) {
                val cleanSeg = utf8.replace("\n", " ").trim()
                if (cleanSeg.isEmpty()) continue
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(cleanSeg)
                val segTokens = cleanSeg.replace(Regex("""\[(?:music|applause|laughter|cheering|singing)]""", RegexOption.IGNORE_CASE), "")
                    .replace("♪", "")
                    .trim()
                if (segTokens.isNotEmpty()) {
                    segTokens.split(Regex("""\s+""")).filter { it.isNotEmpty() }.forEachIndexed { tokenIdx, token ->
                        words.add(LyricWord(timestampMs = startMs + segOffsetMs + (tokenIdx * 90L), text = token))
                    }
                }
            }
            val cleaned = sb.toString()
                .replace(Regex("""\[(?:music|applause|laughter|cheering|singing)]""", RegexOption.IGNORE_CASE), "")
                .replace("♪", "")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (cleaned.length < 2 || isMetadataOrCreditLine(cleaned)) continue
            parsed.add(
                LyricLine(
                    timestampMs = startMs,
                    text = cleaned,
                    words = if (words.size >= 2) words else emptyList(),
                    endTimestampMs = endMs
                )
            )
        }
        val distinct = parsed.sortedBy { it.timestampMs ?: 0L }
        return if (distinct.size >= 3) {
            TrackLyrics(
                trackId = trackId,
                lines = distinct,
                isSynced = true,
                source = "YT Captions",
                sourceDurationSeconds = sourceDurationSeconds
            )
        } else {
            null
        }
    }

    private fun fetchFromNetEase(
        track: Track,
        cleanTitle: String,
        artistCandidates: List<String>
    ): TrackLyrics? {
        val artistHint = artistCandidates.firstOrNull { it.isNotBlank() }.orEmpty()
        val query = if (artistHint.isNotBlank()) "$cleanTitle $artistHint" else cleanTitle
        val headers = mapOf(
            "Referer" to "https://music.163.com/",
            "Origin" to "https://music.163.com"
        )
        val searchUrl = "$NETEASE_SEARCH_ENDPOINT?csrf_token=&type=1&s=${encode(query)}&limit=8"
        val searchBody = httpGet(searchUrl, headers) ?: return null
        val bestSong = selectBestNetEaseSongId(
            track = track,
            cleanTitle = cleanTitle,
            targetArtists = artistCandidates,
            searchJsonText = searchBody
        ) ?: return null

        val lyricUrl = "$NETEASE_LYRIC_ENDPOINT?id=${bestSong.first}&lv=1&kv=1&tv=-1"
        val lyricBody = httpGet(lyricUrl, headers) ?: return null
        return parseNetEaseLyricResponse(track.id, lyricBody, bestSong.second)
    }

    internal fun selectBestNetEaseSongId(
        track: Track,
        cleanTitle: String,
        targetArtists: List<String>,
        searchJsonText: String
    ): Pair<Long, Int>? {
        val root = runCatching { JSONObject(searchJsonText) }.getOrNull() ?: return null
        val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: return null
        var best: Pair<Long, Int>? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until songs.length()) {
            val obj = songs.optJSONObject(i) ?: continue
            val songId = obj.optLong("id", 0L)
            if (songId <= 0L) continue
            val candTitle = obj.optString("name")
            val artistsArr = obj.optJSONArray("artists")
            val candArtist = if (artistsArr != null) {
                (0 until artistsArr.length()).mapNotNull { idx ->
                    artistsArr.optJSONObject(idx)?.optString("name")?.takeIf { it.isNotBlank() }
                }.joinToString(", ")
            } else ""
            val candDur = (obj.optLong("duration", 0L) / 1000L).toInt()
            val candAlbum = obj.optJSONObject("album")?.optString("name").orEmpty()
            val score = scoreCandidateMatch(
                track = track,
                cleanTitle = cleanTitle,
                targetArtists = targetArtists,
                candTrackRaw = candTitle,
                candArtistRaw = candArtist,
                candDuration = candDur,
                candAlbumRaw = candAlbum
            )
            if (score >= 60 && score > bestScore) {
                bestScore = score
                best = songId to candDur
            }
        }
        return best
    }

    internal fun parseNetEaseLyricResponse(
        trackId: String,
        lyricJsonText: String,
        sourceDurationSeconds: Int = 0
    ): TrackLyrics? {
        val root = runCatching { JSONObject(lyricJsonText) }.getOrNull() ?: return null
        if (root.optBoolean("nolyric", false) || root.optBoolean("uncollected", false)) return null
        val rawLrc = root.optJSONObject("lrc")?.optString("lyric")?.trim().orEmpty()
        return parseSyncedOrPlainText(trackId, rawLrc, "NetEase", sourceDurationSeconds)
    }

    internal fun parseSyncedOrPlainText(
        trackId: String,
        rawText: String,
        source: String,
        sourceDurationSeconds: Int = 0
    ): TrackLyrics? {
        if (rawText.isBlank()) return null
        val synced = parseLrc(rawText)
        if (synced.size >= 3) {
            return TrackLyrics(
                trackId = trackId,
                lines = synced,
                isSynced = true,
                source = source,
                sourceDurationSeconds = sourceDurationSeconds
            )
        }
        return null
    }

    private fun fetchFromKugou(
        track: Track,
        cleanTitle: String,
        artistCandidates: List<String>
    ): TrackLyrics? {
        val artistHint = artistCandidates.firstOrNull { it.isNotBlank() }.orEmpty()
        val keyword = if (artistHint.isNotBlank()) "$artistHint - $cleanTitle" else cleanTitle
        val durMs = (track.durationSeconds.coerceAtLeast(0)) * 1000L
        val searchUrl = buildString {
            append("$KUGOU_SEARCH_ENDPOINT?ver=1&man=yes&client=pc&keyword=${encode(keyword)}")
            if (durMs > 0L) append("&duration=$durMs")
        }
        val searchBody = httpGet(searchUrl) ?: return null
        val cand = selectBestKugouCandidate(track, cleanTitle, artistCandidates, searchBody) ?: return null
        val dlUrl = "$KUGOU_DOWNLOAD_ENDPOINT?ver=1&client=pc&id=${encode(cand.first)}&accesskey=${encode(cand.second)}&fmt=lrc"
        val dlBody = httpGet(dlUrl) ?: return null
        return parseKugouDownloadJson(track.id, dlBody, cand.third)
    }

    internal fun selectBestKugouCandidate(
        track: Track,
        cleanTitle: String,
        targetArtists: List<String>,
        searchJsonText: String
    ): Triple<String, String, Int>? {
        val root = runCatching { JSONObject(searchJsonText) }.getOrNull() ?: return null
        val candidates = root.optJSONArray("candidates") ?: return null
        var best: Triple<String, String, Int>? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until candidates.length().coerceAtMost(10)) {
            val obj = candidates.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val accesskey = obj.optString("accesskey").trim()
            if (id.isEmpty() || accesskey.isEmpty()) continue
            val candTitle = obj.optString("song")
            val candArtist = obj.optString("singer")
            val candDur = (obj.optLong("duration", 0L) / 1000L).toInt()
            val score = scoreCandidateMatch(
                track = track,
                cleanTitle = cleanTitle,
                targetArtists = targetArtists,
                candTrackRaw = candTitle,
                candArtistRaw = candArtist,
                candDuration = candDur
            )
            if (score >= 60 && score > bestScore) {
                bestScore = score
                best = Triple(id, accesskey, candDur)
            }
        }
        return best
    }

    internal fun parseKugouDownloadJson(
        trackId: String,
        downloadJsonText: String,
        sourceDurationSeconds: Int = 0
    ): TrackLyrics? {
        val root = runCatching { JSONObject(downloadJsonText) }.getOrNull() ?: return null
        val b64 = root.optString("content").trim()
        return decodeBase64Lrc(trackId, b64, sourceDurationSeconds)
    }

    internal fun decodeBase64Lrc(
        trackId: String,
        base64Content: String,
        sourceDurationSeconds: Int = 0
    ): TrackLyrics? {
        if (base64Content.isBlank()) return null
        val decoded = runCatching {
            String(Base64.getDecoder().decode(base64Content.trim()), Charsets.UTF_8)
        }.getOrNull().orEmpty()
        return parseSyncedOrPlainText(trackId, decoded, "KuGou", sourceDurationSeconds)
    }

    internal fun parseLyricsJsonObject(trackId: String, json: JSONObject, source: String = "LRCLIB"): TrackLyrics? {
        if (json.optBoolean("instrumental", false)) return null
        val sourceDurationSec = json.optDouble("duration", 0.0).toInt().coerceAtLeast(0)
        val syncedRaw = json.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" } ?: return null
        val parsed = parseLrc(syncedRaw)
        if (parsed.size < 3) return null
        return TrackLyrics(
            trackId = trackId,
            lines = parsed,
            isSynced = true,
            source = source,
            sourceDurationSeconds = sourceDurationSec
        )
    }

    private fun matchToMillis(match: MatchResult): Long? {
        val mins = match.groupValues[1].toLongOrNull() ?: return null
        val secs = match.groupValues[2].toLongOrNull() ?: return null
        val fracRaw = match.groupValues[3]
        val millis = when (fracRaw.length) {
            0 -> 0L
            1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
            2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
            else -> fracRaw.take(3).toLongOrNull() ?: 0L
        }
        return (mins * 60_000L) + (secs * 1_000L) + millis
    }

    private fun parseEnhancedWordSegments(rawBody: String): Pair<String, List<LyricWord>> {
        val wordMatches = LRC_WORD_TAG_REGEX.findAll(rawBody).toList()
        if (wordMatches.isEmpty()) {
            return rawBody.trim() to emptyList()
        }
        val words = mutableListOf<LyricWord>()
        val plainParts = mutableListOf<String>()
        for (idx in wordMatches.indices) {
            val match = wordMatches[idx]
            val ts = matchToMillis(match) ?: continue
            val segStart = match.range.last + 1
            val segEnd = if (idx + 1 < wordMatches.size) wordMatches[idx + 1].range.first else rawBody.length
            if (segStart >= segEnd) continue
            val segmentText = rawBody.substring(segStart, segEnd).trim()
            if (segmentText.isNotEmpty()) {
                segmentText.split(Regex("""\s+""")).filter { it.isNotEmpty() }.forEachIndexed { tokenIdx, token ->
                    // Sub-split multi-word segments under a single tag slightly offset by token index
                    words.add(LyricWord(timestampMs = ts + (tokenIdx * 120L), text = token))
                    plainParts.add(token)
                }
            }
        }
        val cleanText = if (plainParts.isNotEmpty()) {
            plainParts.joinToString(" ")
        } else {
            rawBody.replace(LRC_WORD_TAG_REGEX, "").trim()
        }
        return cleanText to words
    }

    internal fun isMetadataOrCreditLine(rawText: String): Boolean {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return true
        return METADATA_LINE_REGEX.matches(trimmed) || METADATA_CREDIT_PREFIX_REGEX.containsMatchIn(trimmed)
    }

    internal fun parseLrc(lrcContent: String): List<LyricLine> {
        val offsetMatch = LRC_OFFSET_REGEX.find(lrcContent)
        val offsetMs = offsetMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val result = mutableListOf<LyricLine>()
        for (rawLine in lrcContent.lines()) {
            val matches = LRC_TAG_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val body = rawLine.replace(LRC_TAG_REGEX, "").trim()
            if (body.isEmpty() || isMetadataOrCreditLine(body)) continue
            val (text, parsedWords) = parseEnhancedWordSegments(body)
            if (text.isEmpty() || isMetadataOrCreditLine(text)) continue
            for (match in matches) {
                val rawTs = matchToMillis(match) ?: continue
                val adjustedTs = (rawTs - offsetMs).coerceAtLeast(0L)
                val adjustedWords = if (matches.size == 1 && parsedWords.isNotEmpty()) {
                    parsedWords.map { w -> w.copy(timestampMs = (w.timestampMs - offsetMs).coerceAtLeast(0L)) }
                } else {
                    emptyList()
                }
                result.add(
                    LyricLine(
                        timestampMs = adjustedTs,
                        text = text,
                        words = adjustedWords
                    )
                )
            }
        }
        return result.sortedBy { it.timestampMs ?: Long.MAX_VALUE }
    }

    private fun tokenizeNormalized(input: String): Set<String> =
        input.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .split(Regex("""\s+"""))
            .map { it.trim() }
            .filter { it.length >= 2 }
            .toSet()

    private fun cleanQueryField(raw: String): String {
        return raw
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('“', '"')
            .replace('”', '"')
            .replace('–', '-')
            .replace('—', '-')
            .replace(Regex("""\s*\([^)]*\)"""), "")
            .replace(Regex("""\s*\[[^]]*]"""), "")
            .replace(Regex("""\s*\|.*$"""), "")
            .replace(Regex("""\s*-\s*(?:From|Official\s*(?:Music\s*)?(?:Video|Audio)|Lyrical(?:\s*Video)?|Full\s*(?:Song|Video)|Audio).*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun httpGet(urlString: String, headers: Map<String, String> = emptyMap()): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "Tunelyx/1.0 (Android)")
                setRequestProperty("Accept", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            if (conn.responseCode !in 200..299) {
                return null
            }
            BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
                reader.readText()
            }
        } catch (e: Exception) {
            Log.d("LyricsRepository", "Lyrics GET skipped: ${e.message}")
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun httpPost(urlString: String, jsonBody: String, headers: Map<String, String>): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", "Tunelyx/1.0 (Android)")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
            }
            if (conn.responseCode !in 200..299) {
                return null
            }
            BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
                reader.readText()
            }
        } catch (e: Exception) {
            Log.d("LyricsRepository", "Lyrics POST skipped: ${e.message}")
            null
        } finally {
            conn?.disconnect()
        }
    }
}
