package com.chandyou.tunelyx.data

import androidx.compose.ui.graphics.Color
import com.chandyou.tunelyx.data.providers.ProviderNormalizer
import com.chandyou.tunelyx.model.ArtistAffinity
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.HistoryRecord
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle
import org.json.JSONArray
import org.json.JSONObject
import java.io.StringWriter
import java.io.Writer
import java.util.Locale

data class ParsedBackup(
    val savedTracks: List<Track>,
    val history: Map<String, HistoryRecord>,
    val affinityMap: Map<Genre, Int>?,
    val artistAffinities: Map<String, ArtistAffinity>?,
    val blockedArtists: Set<String>?,
    val blockedKeywords: Set<String>?,
    val songLanguages: Set<String>?,
    val selectedGenres: Set<Genre>?,
    val totalSwipesCount: Int?,
    val filterRemix: Boolean?,
    val filterAcoustic: Boolean?,
    val filterDiffVers: Boolean?,
    val filterTrending: Boolean?,
    val languageAffinities: Map<String, Int>? = null,
    val styleAffinities: Map<TrackStyle, Int>? = null
)

object BackupManager {

    const val CURRENT_BACKUP_VERSION = 2

    fun exportBackupToString(
        savedTracks: List<Track>,
        history: Map<String, HistoryRecord>,
        affinityMap: Map<Genre, Int>,
        artistAffinities: Map<String, ArtistAffinity>,
        blockedArtists: Set<String>,
        blockedKeywords: Set<String>,
        songLanguages: Set<String>,
        selectedGenres: Set<Genre>,
        totalSwipesCount: Int,
        filterRemix: Boolean,
        filterAcoustic: Boolean,
        filterDiffVers: Boolean,
        filterTrending: Boolean,
        exportedAtMillis: Long = System.currentTimeMillis(),
        languageAffinities: Map<String, Int> = emptyMap(),
        styleAffinities: Map<TrackStyle, Int> = emptyMap()
    ): String {
        val sw = StringWriter(16 * 1024)
        exportBackupJson(
            writer = sw,
            savedTracks = savedTracks,
            history = history,
            affinityMap = affinityMap,
            artistAffinities = artistAffinities,
            blockedArtists = blockedArtists,
            blockedKeywords = blockedKeywords,
            songLanguages = songLanguages,
            selectedGenres = selectedGenres,
            totalSwipesCount = totalSwipesCount,
            filterRemix = filterRemix,
            filterAcoustic = filterAcoustic,
            filterDiffVers = filterDiffVers,
            filterTrending = filterTrending,
            exportedAtMillis = exportedAtMillis,
            languageAffinities = languageAffinities,
            styleAffinities = styleAffinities
        )
        return sw.toString()
    }

    /**
     * Streams a v2 JSON backup directly into [writer] without building huge intermediate DOM trees.
     */
    fun exportBackupJson(
        writer: Writer,
        savedTracks: List<Track>,
        history: Map<String, HistoryRecord>,
        affinityMap: Map<Genre, Int>,
        artistAffinities: Map<String, ArtistAffinity>,
        blockedArtists: Set<String>,
        blockedKeywords: Set<String>,
        songLanguages: Set<String>,
        selectedGenres: Set<Genre>,
        totalSwipesCount: Int,
        filterRemix: Boolean,
        filterAcoustic: Boolean,
        filterDiffVers: Boolean,
        filterTrending: Boolean,
        exportedAtMillis: Long = System.currentTimeMillis(),
        languageAffinities: Map<String, Int> = emptyMap(),
        styleAffinities: Map<TrackStyle, Int> = emptyMap()
    ) {
        writer.append("{\n")
        writeKeyVal(writer, "version", CURRENT_BACKUP_VERSION, comma = true, indent = 2)
        writeKeyVal(writer, "exportedAt", exportedAtMillis, comma = true, indent = 2)
        writeKeyVal(writer, "totalSwipesCount", totalSwipesCount, comma = true, indent = 2)
        writeKeyVal(writer, "filterRemix", filterRemix, comma = true, indent = 2)
        writeKeyVal(writer, "filterAcoustic", filterAcoustic, comma = true, indent = 2)
        writeKeyVal(writer, "filterDiffVers", filterDiffVers, comma = true, indent = 2)
        writeKeyVal(writer, "filterTrending", filterTrending, comma = true, indent = 2)

        writeStringArrayField(writer, "blockedArtists", blockedArtists, comma = true)
        writeStringArrayField(writer, "blockedKeywords", blockedKeywords, comma = true)
        writeStringArrayField(writer, "songLanguages", songLanguages, comma = true)
        writeStringArrayField(writer, "selectedGenres", selectedGenres.map { it.name }, comma = true)

        // affinityMap
        writer.append("  \"affinityMap\": {")
        val affEntries = affinityMap.entries.toList()
        affEntries.forEachIndexed { idx, (genre, score) ->
            if (idx > 0) writer.append(", ")
            writeJsonString(writer, genre.name)
            writer.append(": ").append(score.toString())
        }
        writer.append("},\n")

        // languageAffinities
        writer.append("  \"languageAffinities\": {")
        val langEntries = languageAffinities.entries.toList()
        langEntries.forEachIndexed { idx, (lang, score) ->
            if (idx > 0) writer.append(", ")
            writeJsonString(writer, lang)
            writer.append(": ").append(score.toString())
        }
        writer.append("},\n")

        // styleAffinities
        writer.append("  \"styleAffinities\": {")
        val styleEntries = styleAffinities.entries.toList()
        styleEntries.forEachIndexed { idx, (style, score) ->
            if (idx > 0) writer.append(", ")
            writeJsonString(writer, style.name)
            writer.append(": ").append(score.toString())
        }
        writer.append("},\n")

        // artistAffinities
        writer.append("  \"artistAffinities\": {\n")
        val artEntries = artistAffinities.entries.toList()
        artEntries.forEachIndexed { idx, (name, aff) ->
            writer.append("    ")
            writeJsonString(writer, name)
            writer.append(": {")
            writer.append("\"score\": ").append(aff.score.toString()).append(", ")
            writer.append("\"likeCount\": ").append(aff.likeCount.toString()).append(", ")
            writer.append("\"dislikeCount\": ").append(aff.dislikeCount.toString()).append(", ")
            writer.append("\"lastInteractionTime\": ").append(aff.lastInteractionTime.toString()).append(", ")
            writer.append("\"isSuppressed\": ").append(aff.isSuppressed.toString())
            writer.append("}")
            if (idx < artEntries.lastIndex) writer.append(",")
            writer.append("\n")
        }
        writer.append("  },\n")

        // savedTracks
        writer.append("  \"savedTracks\": [\n")
        savedTracks.forEachIndexed { idx, track ->
            writer.append("    {")
            writeInlineField(writer, "id", track.id, true)
            writeInlineField(writer, "title", track.title, true)
            writeInlineField(writer, "artist", track.artist, true)
            writeInlineField(writer, "genre", track.genre.name, true)
            writeInlineNumber(writer, "durationSeconds", track.durationSeconds, true)
            writeInlineNullableString(writer, "previewUrl", track.previewUrl, true)
            writeInlineNumber(writer, "glowColor", track.glowColor.value.toLong(), true)
            writeInlineNumber(writer, "savedAtTimestamp", track.savedAtTimestamp, true)
            writeInlineNullableString(writer, "artworkUrl", track.artworkUrl, true)
            writeInlineField(writer, "provider", track.provider.name, true)
            writeInlineNullableString(writer, "album", track.album, true)
            writeInlineNullableString(writer, "language", track.language, false)
            writer.append("}")
            if (idx < savedTracks.lastIndex) writer.append(",")
            writer.append("\n")
        }
        writer.append("  ],\n")

        // history
        writer.append("  \"history\": [\n")
        val histList = history.values.toList()
        histList.forEachIndexed { idx, rec ->
            writer.append("    {")
            writeInlineField(writer, "trackId", rec.trackId, true)
            writeInlineField(writer, "action", rec.action.name, true)
            writeInlineNumber(writer, "timestamp", rec.timestamp, true)
            writeInlineField(writer, "provider", rec.provider.name, true)
            writeInlineField(writer, "title", rec.title, true)
            writeInlineField(writer, "artist", rec.artist, true)
            writeInlineField(writer, "genre", rec.genre.name, true)
            writeInlineNullableString(writer, "artworkUrl", rec.artworkUrl, true)
            writeInlineNullableString(writer, "previewUrl", rec.previewUrl, true)
            writeInlineNullableString(writer, "album", rec.album, true)
            writeInlineNullableString(writer, "language", rec.language, false)
            writer.append("}")
            if (idx < histList.lastIndex) writer.append(",")
            writer.append("\n")
        }
        writer.append("  ]\n")
        writer.append("}\n")
        writer.flush()
    }

    /**
     * Parses v1 or v2 JSON backup on Android runtime using org.json.
     */
    fun parseBackupJson(jsonString: String): ParsedBackup {
        val root = JSONObject(jsonString)

        val tracksArr = root.optJSONArray("savedTracks") ?: root.optJSONArray("tracks") ?: JSONArray()
        val parsedTracks = mutableListOf<Track>()
        for (i in 0 until tracksArr.length()) {
            val obj = tracksArr.optJSONObject(i) ?: continue
            val genre = runCatching { Genre.valueOf(obj.optString("genre", "BOLLYWOOD")) }
                .getOrDefault(Genre.BOLLYWOOD)
            val glowColor = if (obj.has("glowColor") && !obj.isNull("glowColor")) {
                Color(obj.getLong("glowColor").toULong())
            } else {
                genre.baseColor
            }
            val provider = runCatching { MusicProvider.valueOf(obj.optString("provider", "JIOSAAVN")) }
                .getOrDefault(MusicProvider.JIOSAAVN)
            val id = obj.optString("id", "imp_${System.currentTimeMillis()}_$i").ifBlank { "imp_${System.currentTimeMillis()}_$i" }
            val title = obj.optString("title", "").ifBlank { "Unknown Track" }
            val artist = obj.optString("artist", "").ifBlank { "Unknown Artist" }

            parsedTracks.add(
                Track(
                    id = id,
                    title = title,
                    artist = artist,
                    genre = genre,
                    durationSeconds = obj.optInt("durationSeconds", 30),
                    previewUrl = obj.optString("previewUrl").takeIf { it.isNotBlank() && it != "null" },
                    coverGradient = listOf(genre.baseColor, glowColor),
                    glowColor = glowColor,
                    savedAtTimestamp = obj.optLong("savedAtTimestamp", System.currentTimeMillis()),
                    artworkUrl = obj.optString("artworkUrl").takeIf { it.isNotBlank() && it != "null" },
                    provider = provider,
                    album = obj.optString("album").takeIf { it.isNotBlank() && it != "null" },
                    language = obj.optString("language").takeIf { it.isNotBlank() && it != "null" }
                )
            )
        }

        val histArr = root.optJSONArray("history") ?: JSONArray()
        val parsedHist = mutableMapOf<String, HistoryRecord>()
        for (i in 0 until histArr.length()) {
            val obj = histArr.optJSONObject(i) ?: continue
            val trackId = obj.optString("trackId", "").takeIf { it.isNotBlank() } ?: continue
            val actionName = obj.optString("action", "")
            val action = when (actionName) {
                "LIKE_SPOTIFY" -> SwipeDirection.LIKE
                else -> runCatching { SwipeDirection.valueOf(actionName) }.getOrNull()
            } ?: continue
            val provider = runCatching { MusicProvider.valueOf(obj.optString("provider", "JIOSAAVN")) }
                .getOrDefault(MusicProvider.JIOSAAVN)
            val genre = runCatching { Genre.valueOf(obj.optString("genre", "BOLLYWOOD")) }
                .getOrDefault(Genre.BOLLYWOOD)

            parsedHist[trackId] = HistoryRecord(
                trackId = trackId,
                action = action,
                timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                provider = provider,
                title = obj.optString("title", ""),
                artist = obj.optString("artist", ""),
                genre = genre,
                artworkUrl = obj.optString("artworkUrl").takeIf { it.isNotBlank() && it != "null" },
                previewUrl = obj.optString("previewUrl").takeIf { it.isNotBlank() && it != "null" },
                album = obj.optString("album").takeIf { it.isNotBlank() && it != "null" },
                language = obj.optString("language").takeIf { it.isNotBlank() && it != "null" }
            )
        }

        val affObj = root.optJSONObject("affinityMap")
        val parsedAffinityMap = affObj?.let { obj ->
            val map = mutableMapOf<Genre, Int>()
            obj.keys().forEach { key ->
                runCatching { Genre.valueOf(key) }.getOrNull()?.let { genre ->
                    map[genre] = obj.optInt(key, 40)
                }
            }
            map
        }

        val artAffObj = root.optJSONObject("artistAffinities")
        val parsedArtistAffinities = artAffObj?.let { obj ->
            val map = mutableMapOf<String, ArtistAffinity>()
            obj.keys().forEach { name ->
                val item = obj.optJSONObject(name) ?: return@forEach
                map[name] = ArtistAffinity(
                    artistName = name,
                    score = item.optDouble("score", 0.0),
                    likeCount = item.optInt("likeCount", 0),
                    dislikeCount = item.optInt("dislikeCount", 0),
                    lastInteractionTime = item.optLong("lastInteractionTime", 0L),
                    isSuppressed = item.optBoolean("isSuppressed", false)
                )
            }
            map
        }

        val parsedLanguageAffinities = root.optJSONObject("languageAffinities")?.let { obj ->
            val map = mutableMapOf<String, Int>()
            obj.keys().forEach { lang ->
                map[lang] = obj.optInt(lang, 50).coerceIn(10, 95)
            }
            map
        }

        val parsedStyleAffinities = root.optJSONObject("styleAffinities")?.let { obj ->
            val map = mutableMapOf<TrackStyle, Int>()
            obj.keys().forEach { name ->
                runCatching { TrackStyle.valueOf(name) }.getOrNull()?.let { style ->
                    map[style] = obj.optInt(name, 50).coerceIn(10, 95)
                }
            }
            map
        }

        return ParsedBackup(
            savedTracks = parsedTracks,
            history = parsedHist,
            affinityMap = parsedAffinityMap,
            artistAffinities = parsedArtistAffinities,
            blockedArtists = root.optJSONArray("blockedArtists")?.let { jsonArrayToStringSet(it) },
            blockedKeywords = root.optJSONArray("blockedKeywords")?.let { jsonArrayToStringSet(it) },
            songLanguages = root.optJSONArray("songLanguages")?.let { jsonArrayToStringSet(it) }?.takeIf { it.isNotEmpty() },
            selectedGenres = root.optJSONArray("selectedGenres")?.let { arr ->
                jsonArrayToStringSet(arr).mapNotNull { name -> runCatching { Genre.valueOf(name) }.getOrNull() }.toSet().takeIf { it.isNotEmpty() }
            },
            totalSwipesCount = if (root.has("totalSwipesCount")) root.optInt("totalSwipesCount", 0) else null,
            filterRemix = if (root.has("filterRemix")) root.optBoolean("filterRemix") else null,
            filterAcoustic = if (root.has("filterAcoustic")) root.optBoolean("filterAcoustic") else null,
            filterDiffVers = if (root.has("filterDiffVers")) root.optBoolean("filterDiffVers") else null,
            filterTrending = if (root.has("filterTrending")) root.optBoolean("filterTrending") else null,
            languageAffinities = parsedLanguageAffinities,
            styleAffinities = parsedStyleAffinities
        )
    }

    /**
     * Parses free-form pasted track lines (CSV or "Title - Artist") into [Track] entries with previewUrl = null
     * so AudioPreviewEngine resolves previews lazily via cross-provider lookup on play.
     */
    fun parsePlainTextTrackList(rawText: String, baseTimestamp: Long = System.currentTimeMillis()): List<Track> {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val imported = mutableListOf<Track>()

        lines.forEachIndexed { idx, line ->
            // Skip CSV header rows
            if (idx == 0 && (line.lowercase().startsWith("title,") || line.lowercase().contains("track name,"))) {
                return@forEachIndexed
            }

            var title: String
            var artist = "Unknown Artist"

            when {
                line.contains(" - ") -> {
                    val parts = line.split(" - ", limit = 2)
                    title = parts[0].trim()
                    artist = parts[1].trim()
                }
                line.contains(" — ") -> {
                    val parts = line.split(" — ", limit = 2)
                    title = parts[0].trim()
                    artist = parts[1].trim()
                }
                line.contains(",") -> {
                    val parts = line.split(",", limit = 2)
                    title = parts[0].trim().trim('"')
                    artist = parts[1].trim().trim('"')
                }
                else -> {
                    title = line
                }
            }

            if (title.isBlank()) return@forEachIndexed
            val safeKey = "${title.lowercase(Locale.ROOT)}_${artist.lowercase(Locale.ROOT)}".hashCode()
            val gradient = ProviderNormalizer.generateGradientForTrack(Genre.BOLLYWOOD, title, artist)

            imported.add(
                Track(
                    id = "txt_${baseTimestamp}_${idx}_$safeKey",
                    title = title,
                    artist = artist.ifEmpty { "Unknown Artist" },
                    genre = Genre.BOLLYWOOD,
                    durationSeconds = 0,
                    previewUrl = null,
                    coverGradient = gradient,
                    glowColor = gradient.first(),
                    savedAtTimestamp = baseTimestamp + idx,
                    provider = MusicProvider.JIOSAAVN
                )
            )
        }
        return imported
    }

    private fun jsonArrayToStringSet(arr: JSONArray): Set<String> {
        val set = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty()) set.add(s)
        }
        return set
    }

    private fun writeKeyVal(writer: Writer, key: String, value: Any, comma: Boolean, indent: Int) {
        writer.append(" ".repeat(indent))
        writeJsonString(writer, key)
        writer.append(": ").append(value.toString())
        if (comma) writer.append(",")
        writer.append("\n")
    }

    private fun writeStringArrayField(writer: Writer, key: String, values: Collection<String>, comma: Boolean) {
        writer.append("  ")
        writeJsonString(writer, key)
        writer.append(": [")
        values.forEachIndexed { idx, value ->
            if (idx > 0) writer.append(", ")
            writeJsonString(writer, value)
        }
        writer.append("]")
        if (comma) writer.append(",")
        writer.append("\n")
    }

    private fun writeInlineField(writer: Writer, key: String, value: String, comma: Boolean) {
        writeJsonString(writer, key)
        writer.append(": ")
        writeJsonString(writer, value)
        if (comma) writer.append(", ")
    }

    private fun writeInlineNullableString(writer: Writer, key: String, value: String?, comma: Boolean) {
        writeJsonString(writer, key)
        writer.append(": ")
        if (value == null) {
            writer.append("null")
        } else {
            writeJsonString(writer, value)
        }
        if (comma) writer.append(", ")
    }

    private fun writeInlineNumber(writer: Writer, key: String, value: Number, comma: Boolean) {
        writeJsonString(writer, key)
        writer.append(": ").append(value.toString())
        if (comma) writer.append(", ")
    }

    private fun writeJsonString(writer: Writer, text: String) {
        writer.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> writer.append("\\\"")
                '\\' -> writer.append("\\\\")
                '\b' -> writer.append("\\b")
                '\u000C' -> writer.append("\\f")
                '\n' -> writer.append("\\n")
                '\r' -> writer.append("\\r")
                '\t' -> writer.append("\\t")
                else -> {
                    if (ch < ' ') {
                        writer.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                    } else {
                        writer.append(ch)
                    }
                }
            }
        }
        writer.append('"')
    }
}
