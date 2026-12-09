package com.chandyou.tunelyx.data

import com.chandyou.tunelyx.data.providers.YouTubeMusicProvider
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.SongFingerprint
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.normalizeTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class TrackSearchGroup(
    val primaryTrack: Track,
    val matchedProviders: Set<MusicProvider>,
    val tracksByProvider: Map<MusicProvider, Track>
) {
    /**
     * Returns the best playable representation for this song: prefers 0:00-aligned full streams
     * (JioSaavn non-highlight or YT Music) over 30s highlight snippets so synced lyrics align across all platforms.
     */
    fun bestPlayableTrack(): Track {
        fun isHighlightUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            return url.contains("itunes.apple.com", ignoreCase = true) ||
                url.contains("mzstatic.com", ignoreCase = true) ||
                url.contains("_96_p", ignoreCase = true)
        }
        val fullDirect = tracksByProvider.values.firstOrNull { track ->
            val url = track.previewUrl
            !url.isNullOrBlank() && !YouTubeMusicProvider.isYtmPreviewUri(url) && !isHighlightUrl(url)
        }
        if (fullDirect != null) return fullDirect
        val directTrack = tracksByProvider.values.firstOrNull { track ->
            val url = track.previewUrl
            !url.isNullOrBlank() && !YouTubeMusicProvider.isYtmPreviewUri(url)
        }
        return directTrack ?: primaryTrack
    }
}

data class TrackSearchResponse(
    val results: List<TrackSearchGroup>,
    val providerErrors: Map<MusicProvider, String>,
    val anyProviderResponded: Boolean
)

object TrackSearchService {

    suspend fun searchAllProviders(
        query: String,
        languages: Set<String> = emptySet(),
        limitPerProvider: Int = 10,
        providers: List<MusicProvider> = MusicProvider.selectableSources
    ): TrackSearchResponse = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return@withContext TrackSearchResponse(emptyList(), emptyMap(), anyProviderResponded = false)
        }

        val activeProviders = providers.filter { it != MusicProvider.AUTO }.ifEmpty { MusicProvider.selectableSources }
        val perProviderResults = coroutineScope {
            activeProviders.associateWith { provider ->
                async(Dispatchers.IO) {
                    MusicApiService.searchTracks(
                        query = trimmed,
                        languages = languages,
                        provider = provider,
                        limit = limitPerProvider
                    )
                }
            }.mapValues { it.value.await() }
        }

        val providerErrors = mutableMapOf<MusicProvider, String>()
        val tracksByProvider = mutableMapOf<MusicProvider, List<Track>>()
        var anySuccess = false

        perProviderResults.forEach { (provider, res) ->
            if (res.tracks.isNotEmpty()) {
                anySuccess = true
                tracksByProvider[provider] = res.tracks
            } else if (res.errorMessage != null) {
                providerErrors[provider] = res.errorMessage
            } else {
                // Provider returned 0 matches without error
                anySuccess = true
                tracksByProvider[provider] = emptyList()
            }
        }

        val merged = mergeCrossProviderResults(trimmed, tracksByProvider)
        TrackSearchResponse(
            results = merged,
            providerErrors = providerErrors,
            anyProviderResponded = anySuccess
        )
    }

    /**
     * Merges search results across JioSaavn, iTunes, and YT Music using [SongFingerprint],
     * ranking exact title matches and multi-provider consensus highest.
     */
    fun mergeCrossProviderResults(
        query: String,
        perProviderTracks: Map<MusicProvider, List<Track>>
    ): List<TrackSearchGroup> {
        data class MutableGroup(
            var primaryTrack: Track,
            val fingerprint: SongFingerprint,
            val providers: LinkedHashSet<MusicProvider>,
            val byProvider: LinkedHashMap<MusicProvider, Track>
        )

        val groups = mutableListOf<MutableGroup>()
        val normQuery = normalizeTitle(query)

        // Process in deterministic order preferring direct high-quality providers first
        val providerOrder = listOf(
            MusicProvider.JIOSAAVN,
            MusicProvider.ITUNES,
            MusicProvider.YOUTUBE_MUSIC
        )

        for (provider in providerOrder) {
            val tracks = perProviderTracks[provider].orEmpty()
            for (track in tracks) {
                val fp = SongFingerprint.from(track)
                val existing = groups.firstOrNull { it.fingerprint.matches(fp) }
                if (existing != null) {
                    existing.providers.add(provider)
                    existing.byProvider.putIfAbsent(provider, track)
                    // Upgrade primary if current lacked direct preview or artwork/duration
                    val existingDirect = !existing.primaryTrack.previewUrl.isNullOrBlank() &&
                        !YouTubeMusicProvider.isYtmPreviewUri(existing.primaryTrack.previewUrl)
                    val newDirect = !track.previewUrl.isNullOrBlank() &&
                        !YouTubeMusicProvider.isYtmPreviewUri(track.previewUrl)
                    if (!existingDirect && newDirect) {
                        existing.primaryTrack = track
                    } else if (existing.primaryTrack.durationSeconds <= 0 && track.durationSeconds > 0) {
                        existing.primaryTrack = track
                    }
                } else {
                    groups.add(
                        MutableGroup(
                            primaryTrack = track,
                            fingerprint = fp,
                            providers = linkedSetOf(provider),
                            byProvider = linkedMapOf(provider to track)
                        )
                    )
                }
            }
        }

        return groups.map { grp ->
            TrackSearchGroup(
                primaryTrack = grp.primaryTrack,
                matchedProviders = grp.providers.toSet(),
                tracksByProvider = grp.byProvider.toMap()
            )
        }.sortedWith(
            compareByDescending<TrackSearchGroup> { grp ->
                val titleNorm = normalizeTitle(grp.primaryTrack.title)
                when {
                    normQuery.isNotEmpty() && titleNorm == normQuery -> 3
                    normQuery.isNotEmpty() && titleNorm.contains(normQuery) -> 2
                    query.trim().length >= 3 && grp.primaryTrack.artist.contains(query.trim(), ignoreCase = true) -> 1
                    else -> 0
                }
            }.thenByDescending { it.matchedProviders.size }
                .thenByDescending { it.primaryTrack.durationSeconds > 0 }
        )
    }
}
