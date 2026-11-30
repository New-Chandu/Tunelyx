package com.chandyou.tunelyx.data.providers

import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle
import com.chandyou.tunelyx.model.cleanTrackTitle
import com.chandyou.tunelyx.model.splitArtistNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

object JioSaavnProvider : MusicProviderClient {

    override val provider: MusicProvider = MusicProvider.JIOSAAVN

    private val mutex = Mutex()
    internal val rateGuard = ProviderRateGuard(
        minIntervalMs = 200L,
        maxRequestsPerWindow = 45,
        windowMs = 60_000L,
        cacheTtlMs = 5 * 60_000L,
        defaultCooldownMs = 30_000L
    )

    private const val SAAVN_MEDIA_DES_KEY = "38346591"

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
        val queryLangs = ProviderNormalizer.selectLanguageBatch(
            targetLanguages = targetLanguages,
            page = page,
            maxBatchSize = 3,
            languageAffinities = languageAffinities
        )
        val queryPairs = queryLangs.map { lang ->
            lang to ProviderNormalizer.getDiverseQueryTerm(
                genre = genre,
                lang = lang,
                artistSeed = artistSeed,
                page = page,
                exclusionFilter = exclusionFilter,
                isColdStart = isColdStart,
                preferredArtists = preferredArtists,
                styleAffinities = styleAffinities
            )
        }
        val querySig = queryPairs.joinToString("|") { "${it.first}:${it.second.lowercase()}" }
        val cacheKey = "saavn::g=${genre?.name}::q=$querySig::p=$page::n=$limit"

        val rawRes = rateGuard.coalesceFetch(cacheKey) {
            rateGuard.getCached(cacheKey)?.let { cached ->
                return@coalesceFetch ProviderFetchResult(
                    tracks = cached,
                    queryTermUsed = queryPairs.firstOrNull()?.second
                )
            }

            val cooldownSec = rateGuard.remainingCooldownSeconds()
            if (cooldownSec > 0L) {
                return@coalesceFetch ProviderFetchResult(
                    tracks = emptyList(),
                    errorMessage = "JioSaavn server cooldown (${cooldownSec}s). Try again shortly or switch service."
                )
            }

            val results = mutableListOf<Track>()
            var lastError: String? = null
            var lastWarning: String? = null

            try {
                val perLangLimit = ((limit * 2) / queryLangs.size).coerceIn(15, 35)

                val responses = coroutineScope {
                    queryPairs.map { (_, queryTerm) ->
                        async(Dispatchers.IO) {
                            queryTerm to executeSaavnSearch(queryTerm, perLangLimit, page)
                        }
                    }.awaitAll()
                }

                for ((_, httpRes) in responses) {
                    if (httpRes.warningMessage != null) lastWarning = httpRes.warningMessage
                    if (httpRes.errorMessage != null) lastError = httpRes.errorMessage

                    val songArray = httpRes.json?.optJSONArray("results") ?: continue
                    results.addAll(
                        parseSongArray(
                            songArray = songArray,
                            requestedGenre = genre,
                            targetLanguages = targetLanguages,
                            applyLanguageFilter = true
                        )
                    )
                }
            } catch (e: Exception) {
                lastError = "Internal catalog error (JioSaavn): ${e.localizedMessage ?: "unknown failure"}"
            }

            val uniqueTracks = results.distinctBy { it.id }
            if (uniqueTracks.isNotEmpty()) {
                rateGuard.putCached(cacheKey, uniqueTracks)
            }
            ProviderFetchResult(
                tracks = uniqueTracks,
                errorMessage = if (uniqueTracks.isEmpty()) lastError else null,
                warningMessage = lastWarning,
                queryTermUsed = queryPairs.firstOrNull()?.second
            )
        }

        val filtered = ProviderNormalizer.filterTracksByExclusion(rawRes.tracks, exclusionFilter).take(limit)
        val filteredRatio = if (rawRes.tracks.isNotEmpty()) {
            val excludedCount = rawRes.tracks.size - ProviderNormalizer.filterTracksByExclusion(rawRes.tracks, exclusionFilter).size
            excludedCount.toFloat() / rawRes.tracks.size.toFloat()
        } else 0f
        return rawRes.copy(
            tracks = filtered,
            errorMessage = if (filtered.isEmpty()) rawRes.errorMessage else null,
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
        val effectiveLimit = limit.coerceIn(5, 25)
        val cacheKey = "saavn_search::${trimmed.lowercase()}::n=$effectiveLimit"

        return rateGuard.coalesceFetch(cacheKey) {
            rateGuard.getCached(cacheKey)?.let { cached ->
                return@coalesceFetch ProviderFetchResult(tracks = cached)
            }

            val cooldownSec = rateGuard.remainingCooldownSeconds()
            if (cooldownSec > 0L) {
                return@coalesceFetch ProviderFetchResult(
                    tracks = emptyList(),
                    errorMessage = "JioSaavn server cooldown (${cooldownSec}s)."
                )
            }

            try {
                val httpRes = executeSaavnSearch(trimmed, effectiveLimit, page = 1)
                val songArray = httpRes.json?.optJSONArray("results")
                val parsed = if (songArray != null) {
                    parseSongArray(
                        songArray = songArray,
                        requestedGenre = null,
                        targetLanguages = emptySet(),
                        applyLanguageFilter = false
                    ).distinctBy { it.id }.take(effectiveLimit)
                } else {
                    emptyList()
                }
                if (parsed.isNotEmpty()) {
                    rateGuard.putCached(cacheKey, parsed)
                }
                ProviderFetchResult(
                    tracks = parsed,
                    errorMessage = if (parsed.isEmpty()) httpRes.errorMessage else null,
                    warningMessage = httpRes.warningMessage
                )
            } catch (e: Exception) {
                ProviderFetchResult(
                    tracks = emptyList(),
                    errorMessage = "Internal catalog error (JioSaavn): ${e.localizedMessage ?: "unknown failure"}"
                )
            }
        }
    }

    private suspend fun executeSaavnSearch(queryTerm: String, count: Int, page: Int): HttpJsonResult {
        val encoded = URLEncoder.encode(queryTerm, "UTF-8")
        val endpoint = "https://www.jiosaavn.com/api.php?__call=search.getResults&q=$encoded&_format=json&_marker=0&api_version=4&ctx=web6dot0&n=$count&p=$page"
        val slotError = rateGuard.acquireSlotOrError(mutex, "JioSaavn")
        return if (slotError != null) {
            HttpJsonResult(errorMessage = slotError)
        } else {
            ProviderHttpClient.getJson(endpoint, rateGuard = rateGuard, providerName = "JioSaavn")
        }
    }

    private fun parseSongArray(
        songArray: JSONArray,
        requestedGenre: Genre?,
        targetLanguages: Set<String>,
        applyLanguageFilter: Boolean
    ): List<Track> {
        val results = mutableListOf<Track>()
        for (i in 0 until songArray.length()) {
            val item = songArray.optJSONObject(i) ?: continue
            val id = item.optString("id", "saavn_${System.currentTimeMillis()}_${results.size}")
            val title = cleanTrackTitle(ProviderNormalizer.cleanHtmlEntities(item.optString("title", "Unknown Track")))
            val moreInfo = item.optJSONObject("more_info")

            val rawSongLang = item.optString("language", "").trim().ifEmpty {
                moreInfo?.optString("language", "")?.trim().orEmpty()
            }
            if (applyLanguageFilter && rawSongLang.isEmpty()) continue

            val albumName = ProviderNormalizer.cleanHtmlEntities(moreInfo?.optString("album", "Single") ?: "Single")
            val subtitleMeta = ProviderNormalizer.cleanHtmlEntities(item.optString("subtitle", ""))

            val rawArtists = extractJioSaavnArtists(moreInfo, subtitleMeta)
            val separatedArtists = splitArtistNames(rawArtists, title)
            val displayArtist = separatedArtists.joinToString(", ")

            if (applyLanguageFilter && !ProviderNormalizer.matchesLanguageSelection(
                    targetLanguages = targetLanguages,
                    explicitLanguage = rawSongLang,
                    title = title,
                    artist = displayArtist,
                    album = albumName,
                    genreMeta = subtitleMeta,
                    requestedGenre = requestedGenre
                )
            ) {
                continue
            }

            val artworkUrl = upgradeSaavnArtworkUrl(item.optString("image", ""))
            val highQualityStream = decryptMediaUrl(
                encryptedBase64 = moreInfo?.optString("encrypted_media_url").orEmpty(),
                has320Kbps = moreInfo?.optString("320kbps").equals("true", ignoreCase = true)
            )
            val fallbackVlink = ProviderNormalizer.normalizeHttpsUrl(
                moreInfo?.optString("vlink")?.takeIf { it.startsWith("http") }
            )
            val streamUrl = highQualityStream ?: fallbackVlink
            val realDurationSec = moreInfo?.optString("duration")?.toIntOrNull()
                ?: item.optString("duration")?.toIntOrNull()
                ?: 0
            val playCount = item.optString("play_count").toLongOrNull()
                ?: moreInfo?.optString("play_count")?.toLongOrNull()
            val releaseDateStr = moreInfo?.optString("release_date")?.trim().orEmpty()

            if (applyLanguageFilter && !isEligibleDiscoveryTrack(
                    title = title,
                    artist = displayArtist,
                    album = albumName,
                    durationSec = realDurationSec,
                    playCount = playCount,
                    releaseDateStr = releaseDateStr
                )
            ) {
                continue
            }

            if (!streamUrl.isNullOrEmpty()) {
                val actualGenre = ProviderNormalizer.resolveTrackGenre(requestedGenre, title, displayArtist, albumName, subtitleMeta)
                val detectedLanguage = ProviderNormalizer.detectTrackLanguage(
                    explicitLanguage = rawSongLang.ifEmpty { null },
                    title = title,
                    artist = displayArtist,
                    album = albumName
                )
                val coverColors = ProviderNormalizer.generateGradientForTrack(actualGenre, title, displayArtist)
                results.add(
                    Track(
                        id = id,
                        title = title,
                        artist = displayArtist,
                        genre = actualGenre,
                        durationSeconds = realDurationSec,
                        previewUrl = streamUrl,
                        coverGradient = coverColors,
                        glowColor = coverColors.first(),
                        artworkUrl = artworkUrl,
                        provider = MusicProvider.JIOSAAVN,
                        album = albumName,
                        language = detectedLanguage,
                        artists = separatedArtists
                    )
                )
            }
        }
        return results
    }

    internal fun isEligibleDiscoveryTrack(
        title: String,
        artist: String,
        album: String,
        durationSec: Int,
        playCount: Long?,
        releaseDateStr: String,
        today: LocalDate = LocalDate.now()
    ): Boolean {
        if (ProviderNormalizer.isLowQualityOrMixTrack(title, artist, album, durationSec)) {
            return false
        }
        // Reject ultra-low-play obscure/AI uploads when play count is provided
        if (playCount != null && playCount < 25_000L) {
            return false
        }
        // Reject brand-new uploads (< 5 days old) unless they already broke out to 250k+ plays
        if (releaseDateStr.length >= 10) {
            val parsedDate = runCatching { LocalDate.parse(releaseDateStr.take(10)) }.getOrNull()
            if (parsedDate != null) {
                val ageDays = ChronoUnit.DAYS.between(parsedDate, today)
                if (ageDays in 0L..4L && (playCount == null || playCount < 250_000L)) {
                    return false
                }
            }
        }
        return true
    }

    internal fun upgradeSaavnArtworkUrl(rawUrl: String): String? {
        if (rawUrl.isBlank()) return null
        val upgraded = rawUrl.replace(Regex("(?<=[_-])\\d{2,3}x\\d{2,3}(?=\\.)"), "500x500")
        return ProviderNormalizer.normalizeHttpsUrl(upgraded)
    }

    internal fun decryptMediaUrl(encryptedBase64: String, has320Kbps: Boolean): String? {
        if (encryptedBase64.isBlank()) return null
        return try {
            val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
            val keySpec = SecretKeySpec(SAAVN_MEDIA_DES_KEY.toByteArray(StandardCharsets.UTF_8), "DES")
            cipher.init(Cipher.DECRYPT_MODE, keySpec)
            val decodedBytes = Base64.getDecoder().decode(encryptedBase64.trim())
            val decrypted = String(cipher.doFinal(decodedBytes), StandardCharsets.UTF_8).trim()
            if (!decrypted.startsWith("http")) return null
            // Cap JioSaavn preview stream bitrate at 160kbps so 30s previews never fetch 320kbps full files
            val highQuality = decrypted.replace(Regex("_\\d+\\.mp4$"), "_160.mp4")
            ProviderNormalizer.normalizeHttpsUrl(highQuality)
        } catch (_: Exception) {
            null
        }
    }

    private fun extractJioSaavnArtists(moreInfo: JSONObject?, subtitleFallback: String): String {
        val artistMap = moreInfo?.optJSONObject("artistMap")
        val primaryArray = artistMap?.optJSONArray("primary_artists")
        if (primaryArray != null && primaryArray.length() > 0) {
            val names = (0 until primaryArray.length()).mapNotNull { idx ->
                primaryArray.optJSONObject(idx)?.optString("name")?.takeIf { it.isNotBlank() }
            }
            if (names.isNotEmpty()) return ProviderNormalizer.cleanHtmlEntities(names.joinToString(", "))
        }
        val singers = moreInfo?.optString("singers")?.takeIf { it.isNotBlank() }
        if (singers != null) return ProviderNormalizer.cleanHtmlEntities(singers)

        val music = moreInfo?.optString("music")?.takeIf { it.isNotBlank() }
        if (music != null) return ProviderNormalizer.cleanHtmlEntities(music)

        return subtitleFallback.ifBlank { "Various Artists" }
    }

    override fun clearQueryCache() {
        rateGuard.clearQueryCache()
    }
}
