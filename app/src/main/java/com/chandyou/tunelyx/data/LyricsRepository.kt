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
import kotlin.math.abs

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
    private const val LYRICS_OVH_ENDPOINT = "https://api.lyrics.ovh/v1"
    private const val YTM_NEXT_ENDPOINT = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false"
    private const val YTM_BROWSE_ENDPOINT = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val SAAVN_LYRICS_ENDPOINT =
        "https://www.jiosaavn.com/api.php?__call=lyrics.getLyrics&ctx=web6dot0&api_version=4&_format=json&lyrics_id="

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

    suspend fun getLyricsForTrack(track: Track): TrackLyrics? = withContext(Dispatchers.IO) {
        val cached = synchronized(memoryCache) { memoryCache[track.id] }
        if (cached != null) {
            val staleUnknownDuration = cached.sourceDurationSeconds > 35 &&
                track.durationSeconds > 35 &&
                abs(cached.sourceDurationSeconds - track.durationSeconds) > 12
            if (!staleUnknownDuration) {
                return@withContext cached
            }
        }

        val cleanTitle = cleanQueryField(track.title)
        if (cleanTitle.isBlank()) return@withContext null

        val artistCandidates = buildArtistCandidates(track, cleanTitle)
        var resolved: TrackLyrics? = null

        // 1. For YouTube Music tracks, query YT Music's own timed/plain lyrics first (matches exact audio timing)
        if (track.provider == MusicProvider.YOUTUBE_MUSIC) {
            val vid = track.id.removePrefix("ytm_").removePrefix("yt_").takeIf { it.isNotBlank() }
            if (vid != null) {
                val preferIndiaRegion = !track.language.equals("English", ignoreCase = true) ||
                    ProviderNormalizer.hasIndianScriptOrArtistHint(track.title, track.artist, track.album.orEmpty())
                resolved = fetchFromYouTubeMusic(track.id, vid, preferIndiaRegion)
            }
        }

        // 2. Strictly verified LRCLIB lookup (synced preferred)
        if (resolved == null || !resolved.isSynced) {
            val lrcCandidate = fetchBestFromLrcLib(track, cleanTitle, artistCandidates)
            if (lrcCandidate != null && (resolved == null || lrcCandidate.isSynced)) {
                resolved = lrcCandidate
            }
        }

        // 3. JioSaavn first-party lyrics fallback
        if (resolved == null && track.provider == MusicProvider.JIOSAAVN) {
            resolved = fetchFromJioSaavn(track.id)
        }

        // 4. Lyrics.ovh plain-lyrics fallback across all providers
        if (resolved == null) {
            resolved = fetchFromLyricsOvh(track.id, cleanTitle, artistCandidates)
        }

        if (resolved != null) {
            synchronized(memoryCache) {
                memoryCache[track.id] = resolved
            }
        }
        resolved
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
        val plainLines = mutableListOf<LyricLine>()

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

                    val shelf = node.optJSONObject("musicDescriptionShelfRenderer")
                    if (shelf != null && plainLines.isEmpty()) {
                        val runs = shelf.optJSONObject("description")?.optJSONArray("runs")
                        if (runs != null) {
                            val sb = StringBuilder()
                            for (i in 0 until runs.length()) {
                                sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
                            }
                            sb.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                                plainLines.add(LyricLine(timestampMs = null, text = it))
                            }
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
        return when {
            timedLines.size >= 3 -> TrackLyrics(
                trackId = trackId,
                lines = timedLines.sortedBy { it.timestampMs ?: 0L },
                isSynced = true,
                source = "YouTube Music"
            )
            plainLines.size >= 3 -> TrackLyrics(
                trackId = trackId,
                lines = plainLines,
                isSynced = false,
                source = "YouTube Music"
            )
            else -> null
        }
    }

    private fun fetchFromJioSaavn(trackId: String): TrackLyrics? {
        val cleanId = trackId.removePrefix("saavn_").trim()
        if (cleanId.isBlank()) return null
        val body = httpGet("$SAAVN_LYRICS_ENDPOINT${encode(cleanId)}") ?: return null
        val rawHtml = runCatching { JSONObject(body).optString("lyrics") }.getOrNull().orEmpty()
        if (rawHtml.isBlank()) return null
        val lines = rawHtml
            .replace(Regex("""(?i)<br\s*/?>"""), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .let { ProviderNormalizer.cleanHtmlEntities(it) }
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { LyricLine(timestampMs = null, text = it) }
        if (lines.size < 3) return null
        return TrackLyrics(
            trackId = trackId,
            lines = lines,
            isSynced = false,
            source = "JioSaavn"
        )
    }

    private fun fetchFromLyricsOvh(
        trackId: String,
        title: String,
        artists: List<String>
    ): TrackLyrics? {
        for (artist in artists) {
            if (artist.isBlank()) continue
            val artistPath = URLEncoder.encode(artist, "UTF-8").replace("+", "%20")
            val titlePath = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
            val body = httpGet("$LYRICS_OVH_ENDPOINT/$artistPath/$titlePath") ?: continue
            val rawLyrics = runCatching { JSONObject(body).optString("lyrics") }.getOrNull().orEmpty()
            if (rawLyrics.isBlank()) continue
            val lines = rawLyrics
                .replace("\r\n", "\n")
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                // Skip legacy lyrics.ovh boilerplate line when present
                .filterNot { it.startsWith("Paroles de la chanson", ignoreCase = true) }
                .map { LyricLine(timestampMs = null, text = it) }
            if (lines.size >= 3) {
                return TrackLyrics(
                    trackId = trackId,
                    lines = lines,
                    isSynced = false,
                    source = "Lyrics.ovh"
                )
            }
        }
        return null
    }

    internal fun parseLyricsJsonObject(trackId: String, json: JSONObject, source: String = "LRCLIB"): TrackLyrics? {
        if (json.optBoolean("instrumental", false)) return null
        val sourceDurationSec = json.optDouble("duration", 0.0).toInt().coerceAtLeast(0)
        val syncedRaw = json.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        if (syncedRaw != null) {
            val parsed = parseLrc(syncedRaw)
            if (parsed.isNotEmpty()) {
                return TrackLyrics(
                    trackId = trackId,
                    lines = parsed,
                    isSynced = true,
                    source = source,
                    sourceDurationSeconds = sourceDurationSec
                )
            }
        }
        val plainRaw = json.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" } ?: return null
        val plainLines = plainRaw.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { LyricLine(timestampMs = null, text = it) }
        if (plainLines.isEmpty()) return null
        return TrackLyrics(
            trackId = trackId,
            lines = plainLines,
            isSynced = false,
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
        if (METADATA_LINE_REGEX.matches(trimmed)) return true
        val lower = trimmed.lowercase()
        return lower.startsWith("作词:") || lower.startsWith("作曲:") || lower.startsWith("编曲:") ||
            lower.startsWith("作词：") || lower.startsWith("作曲：") || lower.startsWith("编曲：") ||
            lower.startsWith("lyricist:") || lower.startsWith("composer:") || lower.startsWith("produced by:")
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

    private fun httpGet(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "Tunelyx/1.0 (Android)")
                setRequestProperty("Accept", "application/json")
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
