package com.chandyou.tunelyx.data

import android.content.Context
import android.content.SharedPreferences
import com.chandyou.tunelyx.model.ArtistAffinity
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.HapticIntensity
import com.chandyou.tunelyx.model.HistoryRecord
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.PreloadMode
import com.chandyou.tunelyx.model.StreamBufferPreset
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle
import com.chandyou.tunelyx.ui.components.BlurStrength
import com.chandyou.tunelyx.ui.theme.AccentColorPreset
import org.json.JSONArray
import org.json.JSONObject

enum class LyricsTranslateTarget(val displayName: String, val languageCode: String) {
    HINGLISH("Hinglish", "hinglish"),
    HINDI("Hindi", "hi"),
    ENGLISH("English", "en")
}

interface UserPreferencesProvider {
    val filterRemix: Boolean
    val filterAcoustic: Boolean
    val filterDiffVers: Boolean
    val filterTrending: Boolean
    val blockedArtists: Set<String>
    val blockedKeywords: Set<String>
    var savedArtistAffinities: Map<String, ArtistAffinity>
    var savedLanguageAffinities: Map<String, Int>
        get() = emptyMap()
        set(_) {}
    var savedStyleAffinities: Map<TrackStyle, Int>
        get() = emptyMap()
        set(_) {}
}

class UserPreferencesRepository(context: Context) : UserPreferencesProvider {
    private val prefs: SharedPreferences = context.getSharedPreferences("tunelyx_prefs", Context.MODE_PRIVATE)
    internal val dbHelper = TunelyxDbHelper(context)

    companion object {
        private const val KEY_FIRST_BOOT = "key_first_boot_completed"
        private const val KEY_SONG_LANGUAGES = "key_song_languages"
        private const val KEY_APP_LANGUAGE = "key_app_language"
        private const val KEY_SELECTED_GENRES = "key_selected_genres"
        private const val KEY_DARK_THEME = "key_dark_theme"
        private const val KEY_ACCENT_PRESET = "key_accent_preset"
        private const val KEY_MUSIC_PROVIDER = "key_music_provider"
        private const val KEY_IMMERSIVE_MODE = "key_immersive_mode"
        private const val KEY_IMMERSIVE_DOCK = "key_immersive_dock"
        private const val KEY_DOCK_SHOW_LABELS = "key_dock_show_labels"
        private const val KEY_TOTAL_SWIPES = "key_total_swipes"
        private const val KEY_AFFINITY_MAP = "key_affinity_map"
        private const val KEY_ARTIST_AFFINITIES = "key_artist_affinities"
        private const val KEY_LANGUAGE_AFFINITIES = "key_language_affinities"
        private const val KEY_STYLE_AFFINITIES = "key_style_affinities"
        private const val KEY_AUTO_UPDATE_CHECK = "key_auto_update_check"
        private const val KEY_PREFERRED_EXTERNAL_PLAYER = "key_preferred_external_player"
        private const val KEY_LYRICS_TRANSLATE_TARGET = "key_lyrics_translate_target"
        private const val KEY_LYRICS_OFFSET_MS = "key_lyrics_offset_ms"
        private const val KEY_LYRICS_PROVIDER_ORDER = "key_lyrics_provider_order"
        private const val KEY_ENABLED_LYRICS_PROVIDERS = "key_enabled_lyrics_providers"
        private const val KEY_BLUR_ENABLED = "key_blur_enabled"
        private const val KEY_BLUR_STRENGTH = "key_blur_strength"
        private const val KEY_POWER_SAVE_ENABLED = "key_power_save_enabled"
        private const val KEY_POWER_SAVE_PREV_BLUR = "key_power_save_prev_blur"
        private const val KEY_POWER_SAVE_PREV_HAPTIC = "key_power_save_prev_haptic"
        private const val KEY_NEVER_SHOW_UPDATE_DIALOG = "key_never_show_update_dialog"
        private const val KEY_IGNORED_UPDATE_VERSION = "key_ignored_update_version"
        private const val KEY_USER_NAME = "key_user_name"
        private const val KEY_DISCORD_RPC_ENABLED = "key_discord_rpc_enabled"
        private const val KEY_DISCORD_SHOW_SONG = "key_discord_show_song"
        private const val KEY_DISCORD_SHOW_SCROLLING = "key_discord_show_scrolling"
        private const val KEY_DISCORD_SCROLLING_TEXT = "key_discord_scrolling_text"
        private const val KEY_DISCORD_STATUS = "key_discord_status"
        private const val KEY_DISCORD_ACCOUNT_NAME = "key_discord_account_name"
        private const val KEY_DISCORD_ACTIVITY_TYPE = "key_discord_activity_type"
        private const val KEY_DISCORD_SHOW_COVER = "key_discord_show_cover"
        private const val KEY_DISCORD_APP_ID = "key_discord_app_id"
        private const val KEY_GENRE_TRENDS_EXPANDED = "key_genre_trends_expanded"
        private const val KEY_TOTAL_RUNTIME_SECONDS = "key_total_runtime_seconds"

        // Legacy SharedPreferences keys for one-time SQLite migration
        private const val LEGACY_KEY_HISTORY = "key_swipe_history"
        private const val LEGACY_KEY_INAPP_SAVED = "key_inapp_saved"

        val AVAILABLE_SONG_LANGUAGES = listOf(
            "Hindi", "English", "Punjabi", "Haryanvi"
        )

        val AVAILABLE_APP_LANGUAGES = listOf("English", "Hindi")
    }

    init {
        migrateLegacyJsonToSqlite()
    }

    private fun migrateLegacyJsonToSqlite() {
        try {
            val legacyHist = prefs.getString(LEGACY_KEY_HISTORY, null)
            if (!legacyHist.isNullOrEmpty()) {
                val array = JSONArray(legacyHist)
                val histList = mutableMapOf<String, HistoryRecord>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val trackId = obj.getString("trackId")
                    val actionName = obj.getString("action")
                    val timestamp = obj.getLong("timestamp")
                    val action = when (actionName) {
                        "LIKE_SPOTIFY" -> SwipeDirection.LIKE
                        else -> runCatching { SwipeDirection.valueOf(actionName) }.getOrNull()
                    } ?: continue
                    val providerName = obj.optString("provider", MusicProvider.JIOSAAVN.name)
                    val provider = runCatching { MusicProvider.valueOf(providerName) }.getOrDefault(MusicProvider.JIOSAAVN)
                    val title = obj.optString("title", "")
                    val artist = obj.optString("artist", "")
                    val genreName = obj.optString("genre", Genre.BOLLYWOOD.name)
                    val genre = runCatching { Genre.valueOf(genreName) }.getOrDefault(Genre.BOLLYWOOD)
                    val artworkUrl = obj.optString("artworkUrl").takeIf { it.isNotEmpty() }
                    val previewUrl = obj.optString("previewUrl").takeIf { it.isNotEmpty() }
                    val album = obj.optString("album").takeIf { it.isNotEmpty() }
                    val language = obj.optString("language").takeIf { it.isNotEmpty() }

                    histList[trackId] = HistoryRecord(
                        trackId = trackId,
                        action = action,
                        timestamp = timestamp,
                        provider = provider,
                        title = title,
                        artist = artist,
                        genre = genre,
                        artworkUrl = artworkUrl,
                        previewUrl = previewUrl,
                        album = album,
                        language = language
                    )
                }
                dbHelper.insertHistoryMap(histList)
                prefs.edit().remove(LEGACY_KEY_HISTORY).apply()
            }

            val legacySaved = prefs.getString(LEGACY_KEY_INAPP_SAVED, null)
            if (!legacySaved.isNullOrEmpty()) {
                val array = JSONArray(legacySaved)
                val trackList = mutableListOf<Track>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val id = obj.getString("id")
                    val title = obj.getString("title")
                    val artist = obj.getString("artist")
                    val genreName = obj.optString("genre", Genre.BOLLYWOOD.name)
                    val genre = runCatching { Genre.valueOf(genreName) }.getOrDefault(Genre.BOLLYWOOD)
                    val duration = obj.optInt("durationSeconds", 30)
                    val preview = obj.optString("previewUrl").takeIf { it.isNotEmpty() }
                    val glowVal = obj.optLong("glowColor", genre.baseColor.value.toLong())
                    val glowColor = androidx.compose.ui.graphics.Color(glowVal.toULong())
                    val savedAt = obj.optLong("savedAtTimestamp", 0L)
                    val artwork = obj.optString("artworkUrl").takeIf { it.isNotEmpty() }
                    val album = obj.optString("album").takeIf { it.isNotEmpty() }
                    val language = obj.optString("language").takeIf { it.isNotEmpty() }
                    val providerName = obj.optString("provider", MusicProvider.JIOSAAVN.name)
                    val provider = runCatching { MusicProvider.valueOf(providerName) }.getOrDefault(MusicProvider.JIOSAAVN)
                    val coverGradient = listOf(genre.baseColor, glowColor)
                    trackList.add(
                        Track(
                            id = id,
                            title = title,
                            artist = artist,
                            genre = genre,
                            durationSeconds = duration,
                            previewUrl = preview,
                            coverGradient = coverGradient,
                            glowColor = glowColor,
                            savedAtTimestamp = savedAt,
                            artworkUrl = artwork,
                            provider = provider,
                            album = album,
                            language = language
                        )
                    )
                }
                dbHelper.insertSavedTracks(trackList)
                prefs.edit().remove(LEGACY_KEY_INAPP_SAVED).apply()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    var isFirstBootCompleted: Boolean
        get() = prefs.getBoolean(KEY_FIRST_BOOT, false)
        set(value) = prefs.edit().putBoolean(KEY_FIRST_BOOT, value).apply()

    var songLanguages: Set<String>
        get() {
            val saved = prefs.getStringSet(KEY_SONG_LANGUAGES, setOf("Hindi")) ?: setOf("Hindi")
            return saved.mapNotNull { item ->
                AVAILABLE_SONG_LANGUAGES.firstOrNull { it.equals(item, ignoreCase = true) }
            }.toSet().ifEmpty { setOf("Hindi") }
        }
        set(value) {
            val sanitized = value.mapNotNull { item ->
                AVAILABLE_SONG_LANGUAGES.firstOrNull { it.equals(item, ignoreCase = true) }
            }.toSet().ifEmpty { setOf("Hindi") }
            prefs.edit().putStringSet(KEY_SONG_LANGUAGES, sanitized).apply()
        }

    var appLanguage: String
        get() = prefs.getString(KEY_APP_LANGUAGE, "English") ?: "English"
        set(value) = prefs.edit().putString(KEY_APP_LANGUAGE, value).apply()

    var selectedGenres: Set<Genre>
        get() {
            val savedNames = prefs.getStringSet(KEY_SELECTED_GENRES, null)
            return if (savedNames != null) {
                savedNames.mapNotNull { name ->
                    runCatching { Genre.valueOf(name) }.getOrNull()
                }.toSet().ifEmpty { Genre.entries.toSet() }
            } else {
                Genre.entries.toSet()
            }
        }
        set(value) {
            val names = value.map { it.name }.toSet()
            prefs.edit().putStringSet(KEY_SELECTED_GENRES, names).apply()
        }

    var isDarkTheme: Boolean
        get() = prefs.getBoolean(KEY_DARK_THEME, true)
        set(value) = prefs.edit().putBoolean(KEY_DARK_THEME, value).apply()

    var accentPreset: AccentColorPreset
        get() {
            val name = prefs.getString(KEY_ACCENT_PRESET, AccentColorPreset.WHITE.name)
            return runCatching { AccentColorPreset.valueOf(name ?: AccentColorPreset.WHITE.name) }
                .getOrDefault(AccentColorPreset.WHITE)
        }
        set(value) = prefs.edit().putString(KEY_ACCENT_PRESET, value.name).apply()

    var musicProvider: MusicProvider
        get() {
            val name = prefs.getString(KEY_MUSIC_PROVIDER, MusicProvider.JIOSAAVN.name)
            return runCatching { MusicProvider.valueOf(name ?: MusicProvider.JIOSAAVN.name) }
                .getOrDefault(MusicProvider.JIOSAAVN)
        }
        set(value) = prefs.edit().putString(KEY_MUSIC_PROVIDER, value.name).apply()

    var isImmersiveMode: Boolean
        get() = prefs.getBoolean(KEY_IMMERSIVE_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_IMMERSIVE_MODE, value).apply()

    var isImmersiveDockEnabled: Boolean
        get() = prefs.getBoolean(KEY_IMMERSIVE_DOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_IMMERSIVE_DOCK, value).apply()

    var isDockShowLabelsEnabled: Boolean
        get() = prefs.getBoolean(KEY_DOCK_SHOW_LABELS, true)
        set(value) = prefs.edit().putBoolean(KEY_DOCK_SHOW_LABELS, value).apply()

    var isAutoUpdateCheckEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_UPDATE_CHECK, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_UPDATE_CHECK, value).apply()

    var preferredExternalPlayerPackage: String?
        get() = prefs.getString(KEY_PREFERRED_EXTERNAL_PLAYER, null)?.takeIf { it.isNotBlank() }
        set(value) {
            if (value.isNullOrBlank()) {
                prefs.edit().remove(KEY_PREFERRED_EXTERNAL_PLAYER).apply()
            } else {
                prefs.edit().putString(KEY_PREFERRED_EXTERNAL_PLAYER, value).apply()
            }
        }

    var lyricsTranslateTarget: LyricsTranslateTarget
        get() {
            val saved = prefs.getString(KEY_LYRICS_TRANSLATE_TARGET, LyricsTranslateTarget.HINGLISH.name)
            return runCatching { LyricsTranslateTarget.valueOf(saved ?: LyricsTranslateTarget.HINGLISH.name) }
                .getOrDefault(LyricsTranslateTarget.HINGLISH)
        }
        set(value) = prefs.edit().putString(KEY_LYRICS_TRANSLATE_TARGET, value.name).apply()

    var lyricsOffsetMs: Int
        get() = prefs.getInt(KEY_LYRICS_OFFSET_MS, 0).coerceIn(-2500, 2500)
        set(value) = prefs.edit().putInt(KEY_LYRICS_OFFSET_MS, value.coerceIn(-2500, 2500)).apply()

    var lyricsProviderOrder: List<LyricsProvider>
        get() {
            val raw = prefs.getString(KEY_LYRICS_PROVIDER_ORDER, null).orEmpty()
            val parsed = raw.split(",")
                .mapNotNull { token -> runCatching { LyricsProvider.valueOf(token.trim()) }.getOrNull() }
                .distinct()
            return (parsed + LyricsProvider.entries).distinct()
        }
        set(value) {
            val normalized = (value + LyricsProvider.entries).distinct()
            prefs.edit().putString(KEY_LYRICS_PROVIDER_ORDER, normalized.joinToString(",") { it.name }).apply()
        }

    var enabledLyricsProviders: Set<LyricsProvider>
        get() {
            if (!prefs.contains(KEY_ENABLED_LYRICS_PROVIDERS)) {
                return LyricsProvider.entries.toSet()
            }
            val raw = prefs.getString(KEY_ENABLED_LYRICS_PROVIDERS, "").orEmpty()
            if (raw.isBlank()) return emptySet()
            val parsed = raw.split(",")
                .mapNotNull { token -> runCatching { LyricsProvider.valueOf(token.trim()) }.getOrNull() }
                .toSet()
            return if (parsed.isEmpty()) LyricsProvider.entries.toSet() else parsed
        }
        set(value) {
            prefs.edit()
                .putString(KEY_ENABLED_LYRICS_PROVIDERS, value.joinToString(",") { it.name })
                .apply()
        }

    var isBlurEnabled: Boolean
        get() = prefs.getBoolean(KEY_BLUR_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_BLUR_ENABLED, value).apply()

    var blurStrength: BlurStrength
        get() {
            val saved = prefs.getString(KEY_BLUR_STRENGTH, BlurStrength.BALANCED.name)
            return runCatching { BlurStrength.valueOf(saved ?: BlurStrength.BALANCED.name) }
                .getOrDefault(BlurStrength.BALANCED)
        }
        set(value) = prefs.edit().putString(KEY_BLUR_STRENGTH, value.name).apply()

    var isPowerSaveEnabled: Boolean
        get() = prefs.getBoolean(KEY_POWER_SAVE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_POWER_SAVE_ENABLED, value).apply()

    var powerSavePrevBlur: Boolean
        get() = prefs.getBoolean(KEY_POWER_SAVE_PREV_BLUR, true)
        set(value) = prefs.edit().putBoolean(KEY_POWER_SAVE_PREV_BLUR, value).apply()

    var powerSavePrevHaptic: Boolean
        get() = prefs.getBoolean(KEY_POWER_SAVE_PREV_HAPTIC, true)
        set(value) = prefs.edit().putBoolean(KEY_POWER_SAVE_PREV_HAPTIC, value).apply()

    var neverShowUpdateDialog: Boolean
        get() = prefs.getBoolean(KEY_NEVER_SHOW_UPDATE_DIALOG, false)
        set(value) = prefs.edit().putBoolean(KEY_NEVER_SHOW_UPDATE_DIALOG, value).apply()

    var ignoredUpdateVersion: String?
        get() = prefs.getString(KEY_IGNORED_UPDATE_VERSION, null)?.takeIf { it.isNotBlank() }
        set(value) {
            if (value.isNullOrBlank()) {
                prefs.edit().remove(KEY_IGNORED_UPDATE_VERSION).apply()
            } else {
                prefs.edit().putString(KEY_IGNORED_UPDATE_VERSION, value).apply()
            }
        }

    var preloadMode: PreloadMode
        get() {
            val name = prefs.getString("key_preload_mode", PreloadMode.ALWAYS.name)
            return runCatching { PreloadMode.valueOf(name ?: PreloadMode.ALWAYS.name) }
                .getOrDefault(PreloadMode.ALWAYS)
        }
        set(value) = prefs.edit().putString("key_preload_mode", value.name).apply()

    var streamBufferPreset: StreamBufferPreset
        get() {
            val name = prefs.getString("key_stream_buffer_preset", StreamBufferPreset.BALANCED.name)
            return runCatching { StreamBufferPreset.valueOf(name ?: StreamBufferPreset.BALANCED.name) }
                .getOrDefault(StreamBufferPreset.BALANCED)
        }
        set(value) = prefs.edit().putString("key_stream_buffer_preset", value.name).apply()

    var diskCacheLimitMb: Int
        get() = prefs.getInt("key_disk_cache_limit_mb", 120).coerceIn(60, 250)
        set(value) = prefs.edit().putInt("key_disk_cache_limit_mb", value.coerceIn(60, 250)).apply()

    var isAutoAdvanceEnabled: Boolean
        get() = prefs.getBoolean("key_auto_advance_enabled", false)
        set(value) = prefs.edit().putBoolean("key_auto_advance_enabled", value).apply()

    var userName: String
        get() = prefs.getString(KEY_USER_NAME, "")?.trim().orEmpty()
        set(value) = prefs.edit().putString(KEY_USER_NAME, value.trim().take(32)).apply()

    var discordRpcEnabled: Boolean
        get() = prefs.getBoolean(KEY_DISCORD_RPC_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_DISCORD_RPC_ENABLED, value).apply()

    var discordShowPlayingSong: Boolean
        get() = prefs.getBoolean(KEY_DISCORD_SHOW_SONG, true)
        set(value) = prefs.edit().putBoolean(KEY_DISCORD_SHOW_SONG, value).apply()

    var discordShowScrollingStatus: Boolean
        get() = prefs.getBoolean(KEY_DISCORD_SHOW_SCROLLING, true)
        set(value) = prefs.edit().putBoolean(KEY_DISCORD_SHOW_SCROLLING, value).apply()

    var discordScrollingText: String
        get() = prefs.getString(KEY_DISCORD_SCROLLING_TEXT, "Scrolling through tracks")?.takeIf { it.isNotBlank() } ?: "Scrolling through tracks"
        set(value) = prefs.edit().putString(KEY_DISCORD_SCROLLING_TEXT, value.trim().take(64).ifBlank { "Scrolling through tracks" }).apply()

    var discordPresenceStatus: String
        get() = prefs.getString(KEY_DISCORD_STATUS, "online")?.takeIf { it in setOf("online", "idle", "dnd") } ?: "online"
        set(value) {
            val clean = if (value in setOf("online", "idle", "dnd")) value else "online"
            prefs.edit().putString(KEY_DISCORD_STATUS, clean).apply()
        }

    var discordAccountName: String?
        get() = prefs.getString(KEY_DISCORD_ACCOUNT_NAME, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_DISCORD_ACCOUNT_NAME, value?.trim()).apply()

    var discordActivityType: Int
        get() {
            val v = prefs.getInt(KEY_DISCORD_ACTIVITY_TYPE, 2)
            return if (v in setOf(0, 2, 3, 5)) v else 2
        }
        set(value) {
            val clean = if (value in setOf(0, 2, 3, 5)) value else 2
            prefs.edit().putInt(KEY_DISCORD_ACTIVITY_TYPE, clean).apply()
        }

    var discordShowCover: Boolean
        get() = prefs.getBoolean(KEY_DISCORD_SHOW_COVER, true)
        set(value) = prefs.edit().putBoolean(KEY_DISCORD_SHOW_COVER, value).apply()

    var discordApplicationId: String
        get() = prefs.getString(KEY_DISCORD_APP_ID, "")?.filter(Char::isDigit)?.take(32).orEmpty()
        set(value) = prefs.edit().putString(KEY_DISCORD_APP_ID, value.filter(Char::isDigit).take(32)).apply()

    var isGenreTrendsExpanded: Boolean
        get() = prefs.getBoolean(KEY_GENRE_TRENDS_EXPANDED, false)
        set(value) = prefs.edit().putBoolean(KEY_GENRE_TRENDS_EXPANDED, value).apply()

    var totalSwipesCount: Int
        get() = prefs.getInt(KEY_TOTAL_SWIPES, 0)
        set(value) = prefs.edit().putInt(KEY_TOTAL_SWIPES, value).apply()

    var totalRuntimeSeconds: Long
        get() = prefs.getLong(KEY_TOTAL_RUNTIME_SECONDS, 0L).coerceAtLeast(0L)
        set(value) = prefs.edit().putLong(KEY_TOTAL_RUNTIME_SECONDS, value.coerceAtLeast(0L)).apply()

    override var filterRemix: Boolean
        get() = prefs.getBoolean("key_filter_remix", false)
        set(value) = prefs.edit().putBoolean("key_filter_remix", value).apply()

    override var filterAcoustic: Boolean
        get() = prefs.getBoolean("key_filter_acoustic", false)
        set(value) = prefs.edit().putBoolean("key_filter_acoustic", value).apply()

    override var filterDiffVers: Boolean
        get() = prefs.getBoolean("key_filter_diff_vers", false)
        set(value) = prefs.edit().putBoolean("key_filter_diff_vers", value).apply()

    override var filterTrending: Boolean
        get() = prefs.getBoolean("key_filter_trending", false)
        set(value) = prefs.edit().putBoolean("key_filter_trending", value).apply()

    override var blockedKeywords: Set<String>
        get() = prefs.getStringSet("key_blocked_keywords", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("key_blocked_keywords", value).apply()

    fun addBlockedKeyword(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        val current = blockedKeywords
        if (current.any { it.equals(trimmed, ignoreCase = true) }) return
        blockedKeywords = current + trimmed
    }

    fun removeBlockedKeyword(keyword: String) {
        val trimmed = keyword.trim()
        blockedKeywords = blockedKeywords.filterNot { it.equals(trimmed, ignoreCase = true) }.toSet()
    }

    override var blockedArtists: Set<String>
        get() = prefs.getStringSet("key_blocked_artists", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("key_blocked_artists", value).apply()

    fun blockArtist(artist: String) {
        val trimmed = artist.trim()
        if (trimmed.isEmpty()) return
        val current = blockedArtists
        if (current.any { it.equals(trimmed, ignoreCase = true) }) return
        blockedArtists = current + trimmed
    }

    fun unblockArtist(artist: String) {
        val trimmed = artist.trim()
        blockedArtists = blockedArtists.filterNot { it.equals(trimmed, ignoreCase = true) }.toSet()
    }

    // Structured SQLite Storage for Swipe History
    var savedHistory: Map<String, HistoryRecord>
        get() = dbHelper.getAllHistory()
        set(value) {
            dbHelper.replaceAllHistory(value)
        }

    // Structured SQLite Storage for Saved Tracks
    var inAppSavedTracks: List<Track>
        get() = dbHelper.getAllSavedTracks()
        set(value) {
            dbHelper.replaceAllSavedTracks(value)
        }

    fun addSavedTrack(track: Track) {
        dbHelper.insertOrUpdateSavedTrack(track)
    }

    fun removeSavedTrack(trackId: String) {
        dbHelper.deleteSavedTrack(trackId)
    }

    fun recordHistory(record: HistoryRecord) {
        dbHelper.insertOrUpdateHistory(record)
    }

    fun deleteHistoryRecord(trackId: String) {
        dbHelper.deleteHistoryRecord(trackId)
    }

    fun saveCachedDeck(cacheKey: String, tracks: List<Track>) {
        dbHelper.saveCachedDeck(cacheKey, tracks)
    }

    fun getCachedDeck(cacheKey: String): List<Track> {
        return dbHelper.getCachedDeck(cacheKey)
    }

    fun clearCachedDeck() {
        dbHelper.clearCachedDeck()
    }

    var isHapticEnabled: Boolean
        get() = prefs.getBoolean("key_haptic_enabled", true)
        set(value) = prefs.edit().putBoolean("key_haptic_enabled", value).apply()

    var hapticIntensity: HapticIntensity
        get() {
            val name = prefs.getString("key_haptic_intensity", HapticIntensity.LITE.name)
            return runCatching { HapticIntensity.valueOf(name ?: HapticIntensity.LITE.name) }
                .getOrDefault(HapticIntensity.LITE)
        }
        set(value) = prefs.edit().putString("key_haptic_intensity", value.name).apply()

    fun clearAllData() {
        dbHelper.clearAllUserTables()
        prefs.edit().clear().apply()
    }

    fun resetHistoryData() {
        dbHelper.clearHistory()
        prefs.edit()
            .remove(KEY_LANGUAGE_AFFINITIES)
            .remove(KEY_STYLE_AFFINITIES)
            .apply()
    }

    /**
     * Clears LIKE history and saved tracks linked to LIKE actions, leaving bookmarks and imports intact.
     */
    fun resetLikedData(likedTrackIds: Collection<String> = emptyList()) {
        dbHelper.clearSavedTracksAndHistoryForAction(SwipeDirection.LIKE, likedTrackIds)
    }

    /**
     * Clears BOOKMARK_INAPP history and saved tracks linked to bookmarks or imports, leaving LIKE tracks intact.
     */
    fun resetBookmarksData(bookmarkOrImportedIds: Collection<String> = emptyList()) {
        dbHelper.clearSavedTracksAndHistoryForAction(SwipeDirection.BOOKMARK_INAPP, bookmarkOrImportedIds)
    }

    fun resetDislikedData() {
        dbHelper.clearHistoryByAction(SwipeDirection.DISLIKE)
    }

    fun resetSkippedData() {
        dbHelper.clearHistoryByAction(SwipeDirection.SKIP_NEUTRAL)
    }

    var savedAffinityMap: Map<Genre, Int>
        get() {
            val jsonString = prefs.getString(KEY_AFFINITY_MAP, null) ?: return emptyMap()
            val result = mutableMapOf<Genre, Int>()
            try {
                val obj = JSONObject(jsonString)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val genreName = keys.next()
                    val genre = runCatching { Genre.valueOf(genreName) }.getOrNull()
                    if (genre != null) {
                        result[genre] = obj.getInt(genreName)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return result
        }
        set(value) {
            try {
                val obj = JSONObject()
                value.forEach { (genre, score) ->
                    obj.put(genre.name, score)
                }
                prefs.edit().putString(KEY_AFFINITY_MAP, obj.toString()).apply()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

    override var savedArtistAffinities: Map<String, ArtistAffinity>
        get() {
            val jsonString = prefs.getString(KEY_ARTIST_AFFINITIES, null) ?: return emptyMap()
            val result = mutableMapOf<String, ArtistAffinity>()
            try {
                val obj = JSONObject(jsonString)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val name = keys.next()
                    val item = obj.getJSONObject(name)
                    result[name] = ArtistAffinity(
                        artistName = name,
                        score = item.optDouble("score", 0.0),
                        likeCount = item.optInt("likeCount", 0),
                        dislikeCount = item.optInt("dislikeCount", 0),
                        lastInteractionTime = item.optLong("lastInteractionTime", 0L),
                        isSuppressed = item.optBoolean("isSuppressed", false)
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return result
        }
        set(value) {
            try {
                val obj = JSONObject()
                value.forEach { (name, aff) ->
                    val item = JSONObject().apply {
                        put("score", aff.score)
                        put("likeCount", aff.likeCount)
                        put("dislikeCount", aff.dislikeCount)
                        put("lastInteractionTime", aff.lastInteractionTime)
                        put("isSuppressed", aff.isSuppressed)
                    }
                    obj.put(name, item)
                }
                prefs.edit().putString(KEY_ARTIST_AFFINITIES, obj.toString()).apply()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

    override var savedLanguageAffinities: Map<String, Int>
        get() {
            val jsonString = prefs.getString(KEY_LANGUAGE_AFFINITIES, null) ?: return emptyMap()
            val result = mutableMapOf<String, Int>()
            try {
                val obj = JSONObject(jsonString)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val lang = keys.next()
                    result[lang] = obj.optInt(lang, 50).coerceIn(10, 95)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return result
        }
        set(value) {
            try {
                val obj = JSONObject()
                value.forEach { (lang, score) ->
                    obj.put(lang, score.coerceIn(10, 95))
                }
                prefs.edit().putString(KEY_LANGUAGE_AFFINITIES, obj.toString()).apply()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

    override var savedStyleAffinities: Map<TrackStyle, Int>
        get() {
            val jsonString = prefs.getString(KEY_STYLE_AFFINITIES, null) ?: return emptyMap()
            val result = mutableMapOf<TrackStyle, Int>()
            try {
                val obj = JSONObject(jsonString)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val styleName = keys.next()
                    val style = runCatching { TrackStyle.valueOf(styleName) }.getOrNull()
                    if (style != null) {
                        result[style] = obj.optInt(styleName, 50).coerceIn(10, 95)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return result
        }
        set(value) {
            try {
                val obj = JSONObject()
                value.forEach { (style, score) ->
                    obj.put(style.name, score.coerceIn(10, 95))
                }
                prefs.edit().putString(KEY_STYLE_AFFINITIES, obj.toString()).apply()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
}
