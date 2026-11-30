package com.chandyou.tunelyx.model

import androidx.compose.ui.graphics.Color

enum class Genre(val displayName: String, val baseColor: Color) {
    BOLLYWOOD("Bollywood", Color(0xFFEC4899)),
    HIPHOP("Hip Hop", Color(0xFFF97316)),
    INDIE("Indie Pop", Color(0xFFEAB308)),
    DANCE("Party & Dance", Color(0xFF06B6D4)),
    ACOUSTIC("Acoustic & Sufi", Color(0xFF8B5CF6)),
    RETRO("Retro 90s", Color(0xFF10B981)),
    PUNJABI("Punjabi Hits", Color(0xFF3B82F6)),
    ENGLISH_POP("Pop", Color(0xFFF43F5E)),
    ROCK("Rock", Color(0xFFEF4444)),
    RNB("R&B & Soul", Color(0xFFA855F7)),
    HARYANVI("Haryanvi", Color(0xFFF59E0B)),
    DESI_FOLK("Desi Folk", Color(0xFF14B8A6));

    companion object {
        fun supportedForLanguages(languages: Set<String>): List<Genre> {
            val normalized = languages.map { it.trim().lowercase() }.toSet()
            if (normalized.isEmpty()) return entries.toList()

            val result = LinkedHashSet<Genre>()
            if (normalized.contains("hindi")) {
                result.addAll(listOf(BOLLYWOOD, HIPHOP, DANCE, ACOUSTIC, INDIE, RETRO, PUNJABI))
            }
            if (normalized.contains("english")) {
                result.addAll(listOf(ENGLISH_POP, ROCK, RNB, HIPHOP, INDIE, DANCE))
            }
            if (normalized.contains("punjabi")) {
                result.addAll(listOf(PUNJABI, DESI_FOLK, HIPHOP, DANCE, ACOUSTIC))
            }
            if (normalized.contains("haryanvi")) {
                result.addAll(listOf(HARYANVI, DESI_FOLK, HIPHOP, DANCE))
            }
            return if (result.isNotEmpty()) result.toList() else entries.toList()
        }
    }
}

enum class SwipeDirection {
    LIKE,
    DISLIKE,
    BOOKMARK_INAPP,
    SKIP_NEUTRAL
}

enum class TrackStyle(val displayName: String) {
    ROMANTIC("Romantic"),
    ACOUSTIC_CHILL("Acoustic & Chill"),
    UPBEAT_DANCE("Upbeat & Dance"),
    HIPHOP_RAP("Hip Hop & Rap"),
    INDIE_ALT("Indie & Alt"),
    RETRO_CLASSIC("Retro Classic")
}

data class ListenContext(
    val listenedMs: Long = 0L,
    val didScrub: Boolean = false,
    val loopCount: Int = 0
)

enum class HapticIntensity(val displayName: String, val level: Int) {
    LITE("Lite", 1),
    NORMAL("Normal", 2);

    companion object {
        fun fromLevel(level: Int): HapticIntensity = when (level) {
            1 -> LITE
            else -> NORMAL
        }
    }
}

enum class PreloadMode(val displayName: String) {
    ALWAYS("Always"),
    WIFI_ONLY("Wi-Fi Only"),
    OFF("Off")
}

enum class StreamBufferPreset(
    val displayName: String,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val playbackStartMs: Int,
    val rebufferMs: Int
) {
    COMPACT("Compact", 1000, 6000, 200, 400),
    BALANCED("Normal", 1500, 12000, 250, 500),
    LARGE("Large", 2500, 22000, 350, 750)
}

enum class SleepTimerOption(val displayName: String, val durationMinutes: Int?) {
    OFF("Off", null),
    END_OF_PREVIEW("After Preview", 0),
    MIN_15("15m", 15),
    MIN_30("30m", 30),
    MIN_60("60m", 60)
}

enum class MusicProvider(val displayName: String) {
    AUTO("Auto"),
    JIOSAAVN("JioSaavn"),
    ITUNES("iTunes"),
    YOUTUBE_MUSIC("YT Music");

    /**
     * Returns only the discover filter genres reliably supported by this provider
     * for the active user language selection.
     */
    fun supportedGenres(languages: Set<String> = setOf("Hindi")): List<Genre> {
        val langSupported = Genre.supportedForLanguages(languages)
        val providerSupported = when (this) {
            AUTO, JIOSAAVN, YOUTUBE_MUSIC -> Genre.entries.toSet()
            ITUNES -> setOf(
                Genre.BOLLYWOOD, Genre.HIPHOP, Genre.DANCE, Genre.PUNJABI,
                Genre.ENGLISH_POP, Genre.ROCK, Genre.RNB, Genre.HARYANVI
            )
        }
        return langSupported.filter { providerSupported.contains(it) }
            .ifEmpty { langSupported.take(3) }
    }

    companion object {
        val selectableSources: List<MusicProvider> = listOf(JIOSAAVN, ITUNES, YOUTUBE_MUSIC)
    }
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val genre: Genre,
    val durationSeconds: Int = 0,
    val previewUrl: String? = null,
    val coverGradient: List<Color>,
    val glowColor: Color,
    val savedAtTimestamp: Long = 0L,
    val artworkUrl: String? = null,
    val provider: MusicProvider = MusicProvider.JIOSAAVN,
    val album: String? = null,
    val language: String? = null,
    val artists: List<String> = emptyList()
) {
    fun displayArtists(): List<String> = artists.ifEmpty { splitArtistNames(artist, title) }

    fun isSameSongAs(other: Track): Boolean {
        if (id == other.id) return true
        if (isSameTrack(title, artist, other.title, other.artist)) return true
        val normTitleA = normalizeTitle(title)
        val normTitleB = normalizeTitle(other.title)
        if (normTitleA.isNotEmpty() && normTitleA == normTitleB) {
            if (!album.isNullOrBlank() && !other.album.isNullOrBlank()) {
                val normAlbumA = normalizeTitle(album)
                val normAlbumB = normalizeTitle(other.album)
                if (normAlbumA.isNotEmpty() && normAlbumA == normAlbumB) return true
            }
        }
        return false
    }

    fun isSameSongAs(record: HistoryRecord): Boolean {
        if (id == record.trackId) return true
        if (isSameTrack(title, artist, record.title, record.artist)) return true
        val normTitleA = normalizeTitle(title)
        val normTitleB = normalizeTitle(record.title)
        if (normTitleA.isNotEmpty() && normTitleA == normTitleB) {
            if (!album.isNullOrBlank() && !record.album.isNullOrBlank()) {
                val normAlbumA = normalizeTitle(album)
                val normAlbumB = normalizeTitle(record.album)
                if (normAlbumA.isNotEmpty() && normAlbumA == normAlbumB) return true
            }
        }
        return false
    }

    /**
     * Resolves the direct external sharing URL on the respective streaming platform.
     */
    fun platformShareUrl(): String {
        return when (provider) {
            MusicProvider.YOUTUBE_MUSIC -> {
                val vid = id.removePrefix("ytm_").removePrefix("yt_")
                "https://music.youtube.com/watch?v=$vid"
            }
            MusicProvider.ITUNES -> {
                val encoded = java.net.URLEncoder.encode("$title $artist", "UTF-8")
                "https://music.apple.com/search?term=$encoded"
            }
            MusicProvider.JIOSAAVN -> {
                val cleanSlug = title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
                "https://www.jiosaavn.com/song/$cleanSlug/$id"
            }
            MusicProvider.AUTO -> {
                val encoded = java.net.URLEncoder.encode("$title $artist", "UTF-8")
                "https://music.youtube.com/search?q=$encoded"
            }
        }
    }
}

data class HistoryRecord(
    val trackId: String,
    val action: SwipeDirection,
    val timestamp: Long,
    val provider: MusicProvider = MusicProvider.JIOSAAVN,
    val title: String = "",
    val artist: String = "",
    val genre: Genre = Genre.BOLLYWOOD,
    val artworkUrl: String? = null,
    val previewUrl: String? = null,
    val album: String? = null,
    val language: String? = null
) {
    fun isSameSongAs(track: Track): Boolean = track.isSameSongAs(this)

    fun toTrack(): Track {
        return Track(
            id = trackId,
            title = title.ifEmpty { "Track #$trackId" },
            artist = artist.ifEmpty { "Unknown Artist" },
            genre = genre,
            durationSeconds = 0,
            previewUrl = previewUrl,
            coverGradient = listOf(genre.baseColor, genre.baseColor.copy(alpha = 0.7f)),
            glowColor = genre.baseColor,
            savedAtTimestamp = timestamp,
            artworkUrl = artworkUrl,
            provider = provider,
            album = album,
            language = language
        )
    }
}

fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return ""
    val mins = seconds / 60
    val secs = seconds % 60
    return "$mins:${secs.toString().padStart(2, '0')}"
}

private val FEAT_TITLE_REGEX = Regex("\\s*[\\(\\[]\\s*(?:feat\\.?|ft\\.?|with)\\s+([^\\)\\]]+)[\\)\\]]", RegexOption.IGNORE_CASE)
// Require following non-whitespace on `x` so artist names ending in "X" (e.g. "Lil Nas X") stay intact while "A x B" still splits
private val ARTIST_SPLIT_REGEX = Regex("\\s*(?:,|&|/|\\||;|\\bfeat\\.(?=\\s|$)|\\bfeat\\b|\\bft\\.(?=\\s|$)|\\bft\\b|\\bwith\\b|(?<=\\S)\\s+[xX\u00D7]\\s+(?=\\S))\\s*", RegexOption.IGNORE_CASE)
private val BRACKET_PAREN_REGEX = Regex("\\(.*?\\)")
private val BRACKET_SQUARE_REGEX = Regex("\\[.*?\\]")
private val BRACKET_BRACE_REGEX = Regex("\\{.*?\\}")
private val TITLE_SUFFIX_REGEX = Regex("\\s*[-|–—:]\\s*(lofi|remix|acoustic|slowed|reverb|version|film version|original motion picture|soundtrack|ost|audio|official video|lyric video|lyrics|feat\\b.*|ft\\b.*|from\\b.*).*")
private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
private val NON_TOKEN_CHAR_REGEX = Regex("[^\\p{L}\\p{N}]")
private val MULTI_SPACE_REGEX = Regex("\\s+")
private val ARTIST_TOKEN_SPLIT_REGEX = Regex("(?:,|/|&|\\||\\band\\b|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bwith\\b|\\s+)")

fun cleanTrackTitle(rawTitle: String): String {
    return rawTitle
        .replace(FEAT_TITLE_REGEX, "")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()
}

fun splitArtistNames(rawArtist: String, rawTitle: String = ""): List<String> {
    val result = mutableListOf<String>()
    val seenLower = mutableSetOf<String>()

    fun addParts(source: String) {
        source.split(ARTIST_SPLIT_REGEX)
            .map { it.trim().trimEnd(',', '&', '-', ':') }
            .filter { it.isNotEmpty() && !it.equals("various artists", ignoreCase = true) }
            .forEach { name ->
                val key = name.lowercase()
                if (seenLower.add(key)) {
                    result.add(name)
                }
            }
    }

    addParts(rawArtist)
    if (rawTitle.isNotBlank()) {
        FEAT_TITLE_REGEX.findAll(rawTitle).forEach { match ->
            match.groupValues.getOrNull(1)?.let { addParts(it) }
        }
    }
    return if (result.isNotEmpty()) result else listOf(rawArtist.ifBlank { "Unknown Artist" })
}

fun normalizeTitle(title: String): String {
    return title.lowercase()
        .replace(BRACKET_PAREN_REGEX, "")
        .replace(BRACKET_SQUARE_REGEX, "")
        .replace(BRACKET_BRACE_REGEX, "")
        .replace(TITLE_SUFFIX_REGEX, "")
        .replace(NON_ALNUM_REGEX, "")
        .trim()
        .replace(MULTI_SPACE_REGEX, " ")
}

fun extractPrimaryArtist(artist: String): String {
    return artist.lowercase()
        .split(",", "&", "/", "feat.", "feat", "ft.", "ft", "with", "and", "|")
        .firstOrNull()?.trim()
        ?.replace(NON_ALNUM_REGEX, "")
        ?.trim()
        ?.replace(MULTI_SPACE_REGEX, " ")
        .orEmpty()
}

fun extractArtistTokens(artist: String): Set<String> {
    val tokens = artist.lowercase()
        .split(ARTIST_TOKEN_SPLIT_REGEX)
        .map { it.replace(NON_TOKEN_CHAR_REGEX, "").trim() }
        .filter { it.length >= 2 }
        .toSet()
    if (tokens.isNotEmpty()) return tokens
    val fallback = artist.lowercase().replace(NON_TOKEN_CHAR_REGEX, "").trim()
    return if (fallback.isNotEmpty()) setOf(fallback) else emptySet()
}

private fun artistsCompatible(tokensA: Set<String>, tokensB: Set<String>): Boolean {
    if (tokensA.isEmpty() && tokensB.isEmpty()) return true
    if (tokensA.isEmpty() || tokensB.isEmpty()) return false
    return tokensA.any { it in tokensB }
}

/**
 * Pre-normalized song fingerprint for O(1) exact checks and zero-Regex-allocation fuzzy comparison.
 */
data class SongFingerprint(
    val id: String,
    val normTitle: String,
    val artistTokens: Set<String>,
    val normAlbum: String
) {
    fun matches(other: SongFingerprint): Boolean {
        if (id == other.id) return true
        if (normTitle.isEmpty() || other.normTitle.isEmpty()) return false
        val titleMatch = normTitle == other.normTitle ||
            (normTitle.length >= 4 && other.normTitle.length >= 4 &&
                (normTitle.contains(other.normTitle) || other.normTitle.contains(normTitle)))
        if (titleMatch && artistsCompatible(artistTokens, other.artistTokens)) {
            return true
        }
        if (normTitle == other.normTitle && normAlbum.isNotEmpty() && other.normAlbum.isNotEmpty() && normAlbum == other.normAlbum) {
            return true
        }
        return false
    }

    companion object {
        fun from(track: Track) = SongFingerprint(
            id = track.id,
            normTitle = normalizeTitle(track.title),
            artistTokens = extractArtistTokens(track.artist),
            normAlbum = track.album?.let { normalizeTitle(it) }.orEmpty()
        )

        fun from(record: HistoryRecord) = SongFingerprint(
            id = record.trackId,
            normTitle = normalizeTitle(record.title),
            artistTokens = extractArtistTokens(record.artist),
            normAlbum = record.album?.let { normalizeTitle(it) }.orEmpty()
        )
    }
}

fun normalizeTrackKey(title: String, artist: String, album: String? = null): String {
    val normTitle = normalizeTitle(title)
    val primArtist = extractPrimaryArtist(artist)
    val normAlbum = album?.let { normalizeTitle(it) }?.takeIf { it.isNotEmpty() }
    return if (normAlbum != null) {
        "$normTitle::$primArtist::$normAlbum"
    } else {
        "$normTitle::$primArtist"
    }
}

fun isSameTrack(titleA: String, artistA: String, titleB: String, artistB: String): Boolean {
    val normA = normalizeTitle(titleA)
    val normB = normalizeTitle(titleB)
    if (normA.isEmpty() || normB.isEmpty()) return false

    val titleMatch = normA == normB ||
        (normA.length >= 4 && normB.length >= 4 && (normA.contains(normB) || normB.contains(normA)))
    if (!titleMatch) return false

    val tokensA = extractArtistTokens(artistA)
    val tokensB = extractArtistTokens(artistB)
    return artistsCompatible(tokensA, tokensB)
}

data class GenreTrajectoryPoint(
    val dayLabel: String,
    val score: Int
)

data class GenreTrajectory(
    val genre: Genre,
    val points: List<GenreTrajectoryPoint>,
    val delta: Int
)

data class ArtistAffinity(
    val artistName: String,
    val score: Double = 0.0,
    val likeCount: Int = 0,
    val dislikeCount: Int = 0,
    val lastInteractionTime: Long = 0L,
    val isSuppressed: Boolean = false
)

data class GenreAffinityStat(
    val genre: Genre,
    val affirmativeCount: Int,
    val totalInteractions: Int,
    val percentage: Float,
    val affinityScore: Int
)

data class TopArtistStat(
    val artistName: String,
    val likesCount: Int,
    val totalInteractions: Int,
    val affirmativePercentage: Int
)

data class ActiveDayStat(
    val dateLabel: String,
    val timestamp: Long,
    val totalSwipes: Int,
    val savedCount: Int
)

data class ActivityDayPoint(
    val dayLabel: String,
    val likedCount: Int,
    val skippedCount: Int,
    val dislikedCount: Int,
    val savedCount: Int,
    val discoveredCount: Int
)

data class ActivityBreakdown(
    val exploredCount: Int = 0,
    val likedCount: Int = 0,
    val bookmarkedCount: Int = 0,
    val skippedCount: Int = 0,
    val dislikedCount: Int = 0,
    val dailyActivity7Days: List<ActivityDayPoint> = emptyList()
)

data class UserTasteProfile(
    val totalSongsExplored: Int,
    val totalSongsSaved: Int,
    val discoveryRatePercentage: Int,
    val topGenres: List<GenreAffinityStat>,
    val topArtists: List<TopArtistStat>,
    val activeDays: List<ActiveDayStat>,
    val trajectories: List<GenreTrajectory>,
    val activityBreakdown: ActivityBreakdown = ActivityBreakdown()
)
