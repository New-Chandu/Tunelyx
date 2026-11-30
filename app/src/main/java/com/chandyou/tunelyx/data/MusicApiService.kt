package com.chandyou.tunelyx.data

import androidx.compose.ui.graphics.Color
import com.chandyou.tunelyx.data.providers.DiscoveryExclusionFilter
import com.chandyou.tunelyx.data.providers.ITunesProvider
import com.chandyou.tunelyx.data.providers.JioSaavnProvider
import com.chandyou.tunelyx.data.providers.MusicProviderClient
import com.chandyou.tunelyx.data.providers.ProviderNormalizer
import com.chandyou.tunelyx.data.providers.ProviderRateGuard
import com.chandyou.tunelyx.data.providers.YouTubeMusicProvider
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

typealias ItunesRateLimiter = ProviderRateGuard

data class FetchResult(
    val tracks: List<Track>,
    val errorMessage: String? = null,
    val warningMessage: String? = null,
    val queryTermUsed: String? = null,
    val filteredRatio: Float = 0f
)

object MusicApiService {

    internal val itunesRateLimiter: ProviderRateGuard
        get() = ITunesProvider.rateGuard

    suspend fun fetchTracksWithStatus(
        genre: Genre?,
        languages: Set<String> = setOf("Hindi"),
        provider: MusicProvider = MusicProvider.JIOSAAVN,
        limit: Int = 25,
        isColdStart: Boolean = false,
        artistSeed: String? = null,
        page: Int = 1,
        exclusionFilter: DiscoveryExclusionFilter = DiscoveryExclusionFilter.NONE,
        preferredArtists: List<String> = emptyList(),
        languageAffinities: Map<String, Int> = emptyMap(),
        styleAffinities: Map<TrackStyle, Int> = emptyMap()
    ): FetchResult = withContext(Dispatchers.IO) {
        if (provider == MusicProvider.AUTO) {
            return@withContext fetchAutoBlendedWithFallback(
                genre = genre,
                languages = languages,
                limit = limit,
                isColdStart = isColdStart,
                artistSeed = artistSeed,
                page = page,
                exclusionFilter = exclusionFilter,
                preferredArtists = preferredArtists,
                languageAffinities = languageAffinities,
                styleAffinities = styleAffinities
            )
        }

        val client = clientFor(provider)
        val result = client.fetchTracks(
            genre = genre,
            languages = languages,
            limit = limit,
            isColdStart = isColdStart,
            artistSeed = artistSeed,
            page = page,
            exclusionFilter = exclusionFilter,
            preferredArtists = preferredArtists,
            languageAffinities = languageAffinities,
            styleAffinities = styleAffinities
        )
        FetchResult(
            tracks = result.tracks,
            errorMessage = result.errorMessage,
            warningMessage = result.warningMessage,
            queryTermUsed = result.queryTermUsed,
            filteredRatio = result.filteredRatio
        )
    }

    internal fun orderedSourcesForAuto(page: Int, genre: Genre? = null, languages: Set<String> = setOf("Hindi")): List<MusicProvider> {
        val sources = MusicProvider.selectableSources.filter { src ->
            genre == null || src.supportedGenres(languages).contains(genre)
        }.ifEmpty { MusicProvider.selectableSources }
        val startIdx = (page.coerceAtLeast(1) - 1) % sources.size
        return (sources.indices).map { i -> sources[(startIdx + i) % sources.size] }
    }

    private fun remainingCooldownSeconds(source: MusicProvider): Long = when (source) {
        MusicProvider.JIOSAAVN -> JioSaavnProvider.rateGuard.remainingCooldownSeconds()
        MusicProvider.ITUNES -> ITunesProvider.rateGuard.remainingCooldownSeconds()
        MusicProvider.YOUTUBE_MUSIC -> YouTubeMusicProvider.remainingCooldownSeconds()
        MusicProvider.AUTO -> 0L
    }

    private suspend fun fetchAutoBlendedWithFallback(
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
    ): FetchResult {
        val ordered = orderedSourcesForAuto(page, genre, languages)
        val healthy = ordered.filter { remainingCooldownSeconds(it) == 0L }.ifEmpty { ordered }

        val primarySource = healthy.first()
        val perSourcePage = ((page.coerceAtLeast(1) - 1) / ordered.size) + 1
        val primaryResult = clientFor(primarySource).fetchTracks(
            genre = genre,
            languages = languages,
            limit = limit,
            isColdStart = isColdStart,
            artistSeed = artistSeed,
            page = perSourcePage,
            exclusionFilter = exclusionFilter,
            preferredArtists = preferredArtists,
            languageAffinities = languageAffinities,
            styleAffinities = styleAffinities
        )

        val secondaryTracks = mutableListOf<Track>()
        var lastError = primaryResult.errorMessage
        var warning = primaryResult.warningMessage

        // Automatically try the next healthy provider when primary yields few or zero tracks
        if (primaryResult.tracks.size < 8 && healthy.size > 1) {
            for (fallbackSource in healthy.drop(1)) {
                val fallbackRes = clientFor(fallbackSource).fetchTracks(
                    genre = genre,
                    languages = languages,
                    limit = limit,
                    isColdStart = isColdStart,
                    artistSeed = artistSeed,
                    page = perSourcePage,
                    exclusionFilter = exclusionFilter,
                    preferredArtists = preferredArtists,
                    languageAffinities = languageAffinities,
                    styleAffinities = styleAffinities
                )
                if (fallbackRes.tracks.isNotEmpty()) {
                    secondaryTracks.addAll(fallbackRes.tracks)
                    if (warning == null) warning = fallbackRes.warningMessage
                    if ((primaryResult.tracks.size + secondaryTracks.size) >= 12) break
                } else if (lastError == null) {
                    lastError = fallbackRes.errorMessage
                }
            }
        }

        val combined = primaryResult.tracks + secondaryTracks
        return FetchResult(
            tracks = combined,
            errorMessage = if (combined.isEmpty()) lastError else null,
            warningMessage = warning,
            queryTermUsed = primaryResult.queryTermUsed,
            filteredRatio = primaryResult.filteredRatio
        )
    }

    suspend fun searchTracks(
        query: String,
        languages: Set<String> = emptySet(),
        provider: MusicProvider = MusicProvider.JIOSAAVN,
        limit: Int = 15
    ): FetchResult = withContext(Dispatchers.IO) {
        val result = clientFor(provider).searchTracks(
            query = query,
            languages = languages,
            limit = limit
        )
        FetchResult(
            tracks = result.tracks,
            errorMessage = result.errorMessage,
            warningMessage = result.warningMessage
        )
    }

    fun clearAllCaches() {
        JioSaavnProvider.clearQueryCache()
        ITunesProvider.clearQueryCache()
        YouTubeMusicProvider.clearQueryCache()
    }

    fun generateGradientForTrack(genre: Genre, title: String, artist: String): List<Color> {
        return ProviderNormalizer.generateGradientForTrack(genre, title, artist)
    }

    internal fun clientFor(provider: MusicProvider): MusicProviderClient = when (provider) {
        MusicProvider.AUTO, MusicProvider.JIOSAAVN -> JioSaavnProvider
        MusicProvider.ITUNES -> ITunesProvider
        MusicProvider.YOUTUBE_MUSIC -> YouTubeMusicProvider
    }
}
