package com.chandyou.tunelyx.viewmodel

import com.chandyou.tunelyx.data.TrackSearchGroup
import com.chandyou.tunelyx.model.ArtistAffinity
import com.chandyou.tunelyx.model.HistoryRecord
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle

enum class ActiveSubScreen {
    NONE,
    SETTINGS,
    PREFERENCES,
    APPEARANCE,
    PLAYBACK,
    FILTER_LIST,
    DISCORD,
    ABOUT
}

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class Available(
        val currentVersion: String,
        val latestVersion: String,
        val releaseName: String,
        val releaseUrl: String,
        val releaseNotes: String = ""
    ) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

enum class ImportMode {
    MERGE,
    REPLACE
}

data class SwipeHistoryItem(
    val track: Track,
    val direction: SwipeDirection,
    val index: Int,
    val previousGenreScore: Int? = null,
    val previousTotalSwipes: Int = 0,
    val previousArtistSnapshots: Map<String, ArtistAffinity?> = emptyMap(),
    val previousLanguageAffinity: Pair<String, Int?>? = null,
    val previousStyleSnapshots: Map<TrackStyle, Int?> = emptyMap()
)

data class RemovedLibraryTrack(
    val track: Track,
    val wasInApp: Boolean,
    val historyRecord: HistoryRecord?
)

data class DiscoverSearchUiState(
    val isOpen: Boolean = false,
    val query: String = "",
    val isSearching: Boolean = false,
    val results: List<TrackSearchGroup> = emptyList(),
    val errorMessage: String? = null
)

object TunelyxGreetingFormatter {
    fun formatBootGreeting(hourOfDay: Int, userName: String): String {
        val h = hourOfDay.coerceIn(0, 23)
        val prefix = when (h) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..20 -> "Good evening"
            in 21..23 -> "Welcome back"
            else -> "Hey"
        }
        val cleanName = userName.trim()
        return if (cleanName.isNotEmpty()) "$prefix, $cleanName" else prefix
    }
}
