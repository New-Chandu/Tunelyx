package com.chandyou.tunelyx.data.providers

import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle
import com.chandyou.tunelyx.model.cleanTrackTitle
import com.chandyou.tunelyx.model.splitArtistNames
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import java.net.URLEncoder

object ITunesProvider : MusicProviderClient {

    override val provider: MusicProvider = MusicProvider.ITUNES

    private val mutex = Mutex()
    internal val rateGuard = ProviderRateGuard(
        minIntervalMs = 1600L,
        maxRequestsPerWindow = 12,
        windowMs = 60_000L,
        cacheTtlMs = 10 * 60_000L,
        defaultCooldownMs = 60_000L
    )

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
        val normalizedPage = page.coerceAtLeast(1)
        val langBatch = ProviderNormalizer.selectLanguageBatch(
            targetLanguages = targetLanguages,
            page = normalizedPage,
            maxBatchSize = 2,
            languageAffinities = languageAffinities
        ).ifEmpty { listOf("Hindi") }
        val langIndex = (normalizedPage - 1) % langBatch.size
        val lang = langBatch[langIndex]
        // Compute independent pagination per language slot so rotating languages starts at offset 0 for each
        val langPage = ((normalizedPage - 1) / langBatch.size) + 1
        val country = if (lang.equals("English", ignoreCase = true)) "US" else "IN"
        val effectiveLimit = limit.coerceIn(25, 50)

        // Use concise 1-2 word search terms for iTunes strict AND matching
        val queryTerm = ProviderNormalizer.getDiverseQueryTerm(
            genre = genre,
            lang = lang,
            artistSeed = artistSeed,
            page = langPage,
            concise = true,
            exclusionFilter = exclusionFilter,
            isColdStart = isColdStart,
            preferredArtists = preferredArtists,
            styleAffinities = styleAffinities
        )
        // Only increment iTunes offset after cycling through multiple concise terms so fresh queries start at offset 0
        val termCycle = if (artistSeed != null) (langPage - 1) else ((langPage - 1) / 4)
        val offset = termCycle * 25
        val cacheKey = "itunes::${queryTerm.lowercase()}::country=$country::offset=$offset::limit=$effectiveLimit"

        val rawRes = rateGuard.coalesceFetch(cacheKey) {
            queryITunes(
                cacheKey = cacheKey,
                queryTerm = queryTerm,
                country = country,
                limit = effectiveLimit,
                offset = offset,
                requestedGenre = genre,
                targetLanguages = targetLanguages,
                applyLanguageFilter = true
            )
        }
        val filtered = ProviderNormalizer.filterTracksByExclusion(rawRes.tracks, exclusionFilter)
        val filteredRatio = if (rawRes.tracks.isNotEmpty()) {
            (rawRes.tracks.size - filtered.size).toFloat() / rawRes.tracks.size.toFloat()
        } else 0f
        return rawRes.copy(
            tracks = filtered,
            queryTermUsed = queryTerm,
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
        val country = if (languages.size == 1 && languages.any { it.equals("English", ignoreCase = true) }) "US" else "IN"
        val effectiveLimit = limit.coerceIn(5, 25)
        val fetchLimit = (effectiveLimit * 2).coerceIn(15, 45)
        val cacheKey = "itunes_search::${trimmed.lowercase()}::country=$country::limit=$effectiveLimit"

        val res = rateGuard.coalesceFetch(cacheKey) {
            queryITunes(
                cacheKey = cacheKey,
                queryTerm = trimmed,
                country = country,
                limit = fetchLimit,
                offset = 0,
                requestedGenre = null,
                targetLanguages = emptySet(),
                applyLanguageFilter = false
            )
        }
        return res.copy(tracks = res.tracks.take(effectiveLimit))
    }

    private suspend fun queryITunes(
        cacheKey: String,
        queryTerm: String,
        country: String,
        limit: Int,
        offset: Int,
        requestedGenre: Genre?,
        targetLanguages: Set<String>,
        applyLanguageFilter: Boolean
    ): ProviderFetchResult {
        rateGuard.getCached(cacheKey)?.let { cached ->
            return ProviderFetchResult(tracks = cached)
        }

        val cooldownSec = rateGuard.remainingCooldownSeconds()
        if (cooldownSec > 0L) {
            return ProviderFetchResult(
                tracks = emptyList(),
                errorMessage = "Apple iTunes API rate limit active. Waiting ${cooldownSec}s before retrying."
            )
        }

        val results = mutableListOf<Track>()
        var lastError: String? = null
        var lastWarning: String? = null

        try {
            val slotError = rateGuard.acquireSlotOrError(mutex, "Apple iTunes")
            val httpRes = if (slotError != null) {
                HttpJsonResult(errorMessage = slotError)
            } else {
                val encodedQuery = URLEncoder.encode(queryTerm, "UTF-8")
                val endpoint = "https://itunes.apple.com/search?term=$encodedQuery&country=$country&media=music&entity=song&limit=$limit&offset=$offset"
                ProviderHttpClient.getJson(endpoint, rateGuard = rateGuard, providerName = "Apple iTunes")
            }

            if (httpRes.warningMessage != null) lastWarning = httpRes.warningMessage
            if (httpRes.errorMessage != null) lastError = httpRes.errorMessage

            val dataArray = httpRes.json?.optJSONArray("results")
            if (dataArray != null) {
                results.addAll(
                    parseResultsArray(
                        dataArray = dataArray,
                        requestedGenre = requestedGenre,
                        targetLanguages = targetLanguages,
                        applyLanguageFilter = applyLanguageFilter,
                        fallbackCountry = country
                    )
                )
            }

            if (results.isNotEmpty()) {
                rateGuard.putCached(cacheKey, results)
            }
        } catch (e: Exception) {
            lastError = "Internal catalog error (Apple iTunes): ${e.localizedMessage ?: "unknown failure"}"
        }

        return ProviderFetchResult(
            tracks = results,
            errorMessage = if (results.isEmpty()) lastError else null,
            warningMessage = lastWarning
        )
    }

    private fun parseResultsArray(
        dataArray: JSONArray,
        requestedGenre: Genre?,
        targetLanguages: Set<String>,
        applyLanguageFilter: Boolean,
        fallbackCountry: String
    ): List<Track> {
        val results = mutableListOf<Track>()
        for (i in 0 until dataArray.length()) {
            val item = dataArray.optJSONObject(i) ?: continue
            val trackId = "itunes_" + item.optLong("trackId", System.currentTimeMillis() + i).toString()
            val title = cleanTrackTitle(ProviderNormalizer.cleanHtmlEntities(item.optString("trackName", "Unknown Track")))
            val rawArtist = ProviderNormalizer.cleanHtmlEntities(item.optString("artistName", "Unknown Artist"))
            val separatedArtists = splitArtistNames(rawArtist, title)
            val displayArtist = separatedArtists.joinToString(", ")

            val album = ProviderNormalizer.cleanHtmlEntities(item.optString("collectionName", "Single"))
            val previewUrl = ProviderNormalizer.normalizeHttpsUrl(
                if (item.has("previewUrl")) item.optString("previewUrl") else null
            )
            val realDurationSec = (item.optLong("trackTimeMillis", 0L) / 1000L).toInt()

            val rawArtwork = item.optString("artworkUrl100", "")
            val artworkUrl = if (rawArtwork.isNotEmpty()) {
                ProviderNormalizer.normalizeHttpsUrl(
                    rawArtwork.replace(Regex("\\d+x\\d+bb\\.jpg"), "600x600bb.jpg")
                )
            } else null

            val itunesGenreName = item.optString("primaryGenreName", "")
            val detectedLanguage = ProviderNormalizer.detectTrackLanguage(
                explicitLanguage = null,
                title = title,
                artist = displayArtist,
                album = album,
                extraMeta = itunesGenreName,
                fallbackCountry = fallbackCountry
            )

            if (applyLanguageFilter && !ProviderNormalizer.matchesLanguageSelection(
                    targetLanguages = targetLanguages,
                    explicitLanguage = detectedLanguage,
                    title = title,
                    artist = displayArtist,
                    album = album,
                    genreMeta = itunesGenreName,
                    requestedGenre = requestedGenre,
                    fallbackCountry = fallbackCountry
                )
            ) {
                continue
            }

            if (!previewUrl.isNullOrEmpty()) {
                val resolvedGenre = ProviderNormalizer.resolveTrackGenre(requestedGenre, title, displayArtist, album, itunesGenreName)
                val coverColors = ProviderNormalizer.generateGradientForTrack(resolvedGenre, title, displayArtist)
                results.add(
                    Track(
                        id = trackId,
                        title = title,
                        artist = displayArtist,
                        genre = resolvedGenre,
                        durationSeconds = realDurationSec,
                        previewUrl = previewUrl,
                        coverGradient = coverColors,
                        glowColor = coverColors.first(),
                        artworkUrl = artworkUrl,
                        provider = MusicProvider.ITUNES,
                        album = album,
                        language = detectedLanguage,
                        artists = separatedArtists
                    )
                )
            }
        }
        return results
    }

    override fun clearQueryCache() {
        rateGuard.clearQueryCache()
    }
}
