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
import kotlin.math.ceil

data class LyricLine(
    val timestampMs: Long?,
    val text: String
)

data class TrackLyrics(
    val trackId: String,
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val source: String
) {
    val isAvailable: Boolean
        get() = lines.isNotEmpty()

    /**
     * Returns only the lines falling inside the playable preview window when synced,
     * or all lines for highlight/plain previews.
     */
    fun playableWindowLines(
        trackDurationSeconds: Int,
        windowEndMs: Long = 30_000L,
        provider: MusicProvider = MusicProvider.JIOSAAVN
    ): List<LyricLine> {
        if (lines.isEmpty()) return emptyList()
        if (isSynced) {
            if (provider == MusicProvider.ITUNES) {
                // iTunes serves pre-cut chorus/highlight snippets rather than 0:00..0:30 studio timestamps
                return lines
            }
            val inWindow = lines.filter { line ->
                val ts = line.timestampMs ?: return@filter false
                ts in 0L..windowEndMs
            }
            if (inWindow.isNotEmpty()) return inWindow
            // If vocals begin slightly after 30s, return opening vocal lines
            return lines.take(10)
        }
        if (trackDurationSeconds <= 35 || provider == MusicProvider.ITUNES) return lines
        val ratio = (windowEndMs / 1000.0 / trackDurationSeconds.toDouble()).coerceIn(0.22, 1.0)
        val takeCount = ceil(lines.size * ratio).toInt().coerceIn(8, lines.size)
        return lines.take(takeCount)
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
    private const val MAX_CACHE_ENTRIES = 80
    private val LRC_TAG_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val VERSION_MODIFIERS = setOf(
        "remix", "live", "slowed", "reverb", "acoustic", "unplugged", "karaoke",
        "instrumental", "cover", "lofi", "nightcore", "sped", "mashup"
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
        synchronized(memoryCache) {
            if (memoryCache.containsKey(track.id)) {
                return@withContext memoryCache[track.id]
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
                resolved = fetchFromYouTubeMusic(track.id, vid)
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

        synchronized(memoryCache) {
            memoryCache[track.id] = resolved
        }
        resolved
    }

    private fun buildArtistCandidates(track: Track, cleanTitle: String): List<String> {
        val raw = (track.displayArtists() + listOf(cleanQueryField(track.artist)))
            .map { cleanQueryField(it) }
            .filter { it.isNotBlank() && !it.equals("Various Artists", ignoreCase = true) }
            .distinctBy { it.lowercase() }
        // Prioritize vocalists/performers when multiple artists appear (e.g. composer + singer)
        val filtered = raw.filterNot { it.equals(cleanTitle, ignoreCase = true) }
        return if (filtered.isNotEmpty()) filtered.take(3) else listOf("")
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
                for (i in 0 until arr.length().coerceAtMost(12)) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("instrumental", false)) continue
                    val score = scoreCandidateMatch(
                        track = track,
                        cleanTitle = cleanTitle,
                        targetArtists = artistCandidates,
                        candTrackRaw = obj.optString("trackName").ifBlank { obj.optString("name") },
                        candArtistRaw = obj.optString("artistName"),
                        candDuration = obj.optDouble("duration", 0.0).toInt()
                    )
                    if (score < 45) continue
                    val parsed = parseLyricsJsonObject(track.id, obj, "LRCLIB") ?: continue
                    val effectiveScore = score + if (parsed.isSynced) 25 else 0
                    if (effectiveScore > bestScore) {
                        bestScore = effectiveScore
                        bestCandidate = parsed
                    }
                }
                if (bestCandidate?.isSynced == true && bestScore >= 110) {
                    return bestCandidate
                }
            }
        }
        return bestCandidate
    }

    private fun fetchFromLrcLibGet(track: Track, title: String, artist: String): TrackLyrics? {
        val params = buildList {
            add("track_name=${encode(title)}")
            if (artist.isNotBlank()) add("artist_name=${encode(artist)}")
            track.album?.trim()?.takeIf { it.isNotEmpty() && !it.equals("Single", ignoreCase = true) }?.let {
                add("album_name=${encode(cleanQueryField(it))}")
            }
            if (track.durationSeconds > 35) add("duration=${track.durationSeconds}")
        }.joinToString("&")

        val body = httpGet("$LRCLIB_GET_ENDPOINT?$params") ?: return null
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val matchScore = scoreCandidateMatch(
            track = track,
            cleanTitle = title,
            targetArtists = listOf(artist),
            candTrackRaw = obj.optString("trackName").ifBlank { obj.optString("name") },
            candArtistRaw = obj.optString("artistName"),
            candDuration = obj.optDouble("duration", 0.0).toInt()
        )
        if (matchScore < 40) return null
        return parseLyricsJsonObject(track.id, obj, "LRCLIB")
    }

    internal fun scoreCandidateMatch(
        track: Track,
        cleanTitle: String,
        targetArtists: List<String>,
        candTrackRaw: String,
        candArtistRaw: String,
        candDuration: Int
    ): Int {

        val normTarget = tokenizeNormalized(cleanTitle)
        val normCand = tokenizeNormalized(cleanQueryField(candTrackRaw))
        if (normTarget.isEmpty() || normCand.isEmpty()) return -1000

        // Reject version mismatches (e.g. target is original song, candidate is slowed/remix/cover)
        val rawLowerTrack = track.title.lowercase()
        val rawLowerCand = candTrackRaw.lowercase()
        for (mod in VERSION_MODIFIERS) {
            if (rawLowerCand.contains(mod) && !rawLowerTrack.contains(mod)) {
                return -1000
            }
        }

        val overlap = normTarget.intersect(normCand).size
        val union = normTarget.union(normCand).size
        val jaccard = overlap.toFloat() / union.coerceAtLeast(1).toFloat()
        val containment = overlap.toFloat() / normTarget.size.coerceAtLeast(1).toFloat()
        if (containment < 0.75f && jaccard < 0.60f) return -1000

        var score = (jaccard * 60).toInt() + if (containment >= 1.0f) 20 else 0

        // Verify artist token overlap unless title matches identically + duration is exact
        val candArtistTokens = tokenizeNormalized(candArtistRaw)
        val targetArtistTokens = targetArtists.flatMap { tokenizeNormalized(it) }.toSet()
        val artistMatched = targetArtistTokens.isNotEmpty() &&
            candArtistTokens.any { candTok -> targetArtistTokens.contains(candTok) }
        if (artistMatched) {
            score += 40
        } else if (jaccard < 0.95f) {
            return -500
        }

        // Strict duration alignment prevents picking wrong edits or shifted audio versions
        if (track.durationSeconds > 35 && candDuration > 35) {
            val diff = abs(track.durationSeconds - candDuration)
            when {
                diff <= 5 -> score += 35
                diff <= 12 -> score += 15
                diff <= 25 -> score -= 25
                else -> return -800
            }
        }
        return score
    }

    private fun fetchFromYouTubeMusic(trackId: String, videoId: String): TrackLyrics? {
        val nextBody = JSONObject().apply {
            put("videoId", videoId)
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20260201.01.00")
                    put("hl", "en")
                    put("gl", "US")
                })
            })
        }.toString()

        val headers = mapOf(
            "Origin" to "https://music.youtube.com",
            "Referer" to "https://music.youtube.com/",
            "X-Youtube-Client-Name" to "67",
            "X-Youtube-Client-Version" to "1.20260201.01.00"
        )
        val nextResp = httpPost(YTM_NEXT_ENDPOINT, nextBody, headers) ?: return null
        val browseId = extractYtmLyricsBrowseId(runCatching { JSONObject(nextResp) }.getOrNull()) ?: return null

        val browseBody = JSONObject().apply {
            put("browseId", browseId)
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20260201.01.00")
                    put("hl", "en")
                    put("gl", "US")
                })
            })
        }.toString()
        val browseResp = httpPost(YTM_BROWSE_ENDPOINT, browseBody, headers) ?: return null
        val browseJson = runCatching { JSONObject(browseResp) }.getOrNull() ?: return null
        return parseYtmBrowseLyrics(trackId, browseJson)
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

        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val timedRenderer = node.optJSONObject("timedLyricsData") ?: node.optJSONObject("lyricsTimedListRenderer")
                    if (timedRenderer != null) {
                        val arr = timedRenderer.optJSONArray("timedLyricsData") ?: timedRenderer.optJSONArray("lines")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val lineObj = arr.optJSONObject(i) ?: continue
                                val lyricText = lineObj.optString("lyricLine").trim()
                                val startMs = lineObj.optJSONObject("cueRange")
                                    ?.optString("startTimeMilliseconds")
                                    ?.toLongOrNull()
                                if (lyricText.isNotEmpty() && startMs != null) {
                                    timedLines.add(LyricLine(timestampMs = startMs, text = lyricText))
                                }
                            }
                        }
                    }

                    val timedModel = node.optJSONArray("timedLyricsData")
                    if (timedModel != null && timedLines.isEmpty()) {
                        for (i in 0 until timedModel.length()) {
                            val lineObj = timedModel.optJSONObject(i) ?: continue
                            val lyricText = lineObj.optString("lyricLine").trim()
                            val startMs = lineObj.optJSONObject("cueRange")
                                ?.optString("startTimeMilliseconds")
                                ?.toLongOrNull()
                            if (lyricText.isNotEmpty() && startMs != null) {
                                timedLines.add(LyricLine(timestampMs = startMs, text = lyricText))
                            }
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
                        walk(node.opt(keys.next()))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walk(node.opt(i))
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
        val syncedRaw = json.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        if (syncedRaw != null) {
            val parsed = parseLrc(syncedRaw)
            if (parsed.isNotEmpty()) {
                return TrackLyrics(
                    trackId = trackId,
                    lines = parsed,
                    isSynced = true,
                    source = source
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
            source = source
        )
    }

    internal fun parseLrc(lrcContent: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        for (rawLine in lrcContent.lines()) {
            val matches = LRC_TAG_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = rawLine.replace(LRC_TAG_REGEX, "").trim()
            if (text.isEmpty()) continue
            for (match in matches) {
                val mins = match.groupValues[1].toLongOrNull() ?: continue
                val secs = match.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val ts = (mins * 60_000L) + (secs * 1_000L) + millis
                result.add(LyricLine(timestampMs = ts, text = text))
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
            .replace(Regex("""\s*\([^)]*\)"""), "")
            .replace(Regex("""\s*\[[^]]*]"""), "")
            .replace(Regex("""\s*-\s*From\s+.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), "")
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
