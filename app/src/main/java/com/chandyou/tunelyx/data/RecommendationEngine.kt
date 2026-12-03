package com.chandyou.tunelyx.data

import com.chandyou.tunelyx.data.providers.DiscoveryExclusionFilter
import com.chandyou.tunelyx.data.providers.ProviderNormalizer
import com.chandyou.tunelyx.model.ArtistAffinity
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.HistoryRecord
import com.chandyou.tunelyx.model.ListenContext
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.SongFingerprint
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle
import com.chandyou.tunelyx.model.extractPrimaryArtist
import com.chandyou.tunelyx.model.normalizeTrackKey
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

class RecommendationEngine(
    private val prefs: UserPreferencesProvider
) {
    private val affinityLock = Any()

    // Thread-safe active affinity maps so Main-thread swipe updates never race background scoring
    private val artistAffinities = ConcurrentHashMap<String, ArtistAffinity>(prefs.savedArtistAffinities)

    companion object {
        private val REMIX_VERSION_REGEX = Regex(
            "\\b(remix|re-mix|mashup|club\\s+mix|dj\\s+mix|mix)\\b",
            RegexOption.IGNORE_CASE
        )
        private val ACOUSTIC_VERSION_REGEX = Regex(
            "\\b(acoustic|unplugged|stripped|piano\\s+version)\\b",
            RegexOption.IGNORE_CASE
        )
        private val DIFF_VERSION_REGEX = Regex(
            "\\b(live|cover|slowed|reverb|tribute|instrumental|karaoke)\\b",
            RegexOption.IGNORE_CASE
        )
        private val TRENDING_VERSION_REGEX = Regex(
            "\\b(sped\\s*up|speed\\s*up|slowed|reverb|nightcore|tiktok|trending|bass\\s*boosted|slowed\\s*[+&]\\s*reverb)\\b",
            RegexOption.IGNORE_CASE
        )
        private const val DAY_MS = 24L * 60 * 60 * 1000L
        private const val SEVEN_DAYS_MS = 7L * DAY_MS
        private const val FOURTEEN_DAYS_MS = 14L * DAY_MS
    }

    private val languageAffinities = ConcurrentHashMap<String, Int>(prefs.savedLanguageAffinities)
    private val styleAffinities = ConcurrentHashMap<TrackStyle, Int>(prefs.savedStyleAffinities)

    fun getLanguageAffinitiesSnapshot(): Map<String, Int> = synchronized(affinityLock) {
        HashMap(languageAffinities)
    }

    fun getStyleAffinitiesSnapshot(): Map<TrackStyle, Int> = synchronized(affinityLock) {
        HashMap(styleAffinities)
    }

    fun snapshotArtistsForTrack(track: Track): Map<String, ArtistAffinity?> = synchronized(affinityLock) {
        track.displayArtists().associate { artistName ->
            val key = findArtistKey(artistName)
            key to artistAffinities[key]
        }
    }

    fun snapshotStylesForTrack(track: Track): Map<TrackStyle, Int?> = synchronized(affinityLock) {
        ProviderNormalizer.inferTrackStyles(track).associateWith { style -> styleAffinities[style] }
    }

    fun snapshotLanguageForTrack(track: Track): Pair<String, Int?>? = synchronized(affinityLock) {
        val lang = resolveTrackLanguage(track) ?: return@synchronized null
        val key = findLanguageKey(lang)
        key to languageAffinities[key]
    }

    fun reloadArtistAffinities() {
        synchronized(affinityLock) {
            artistAffinities.clear()
            artistAffinities.putAll(prefs.savedArtistAffinities)
            languageAffinities.clear()
            languageAffinities.putAll(prefs.savedLanguageAffinities)
            styleAffinities.clear()
            styleAffinities.putAll(prefs.savedStyleAffinities)
        }
    }

    fun clearArtistAffinities() {
        synchronized(affinityLock) {
            artistAffinities.clear()
            languageAffinities.clear()
            styleAffinities.clear()
            prefs.savedArtistAffinities = emptyMap()
            prefs.savedLanguageAffinities = emptyMap()
            prefs.savedStyleAffinities = emptyMap()
        }
    }

    private fun findArtistKey(rawArtist: String): String {
        val trimmed = rawArtist.trim()
        if (artistAffinities.containsKey(trimmed)) return trimmed
        return artistAffinities.keys.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: trimmed
    }

    private fun findLanguageKey(rawLanguage: String): String {
        val trimmed = rawLanguage.trim()
        if (languageAffinities.containsKey(trimmed)) return trimmed
        return languageAffinities.keys.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: trimmed
    }

    private fun resolveTrackLanguage(track: Track): String? {
        return track.language?.takeIf { it.isNotBlank() }
            ?: ProviderNormalizer.detectTrackLanguage(null, track.title, track.artist, track.album.orEmpty())
    }

    fun buildDiscoveryExclusionFilter(
        history: Map<String, HistoryRecord>,
        exhaustedQueryTerms: Set<String> = emptySet()
    ): DiscoveryExclusionFilter {
        val now = System.currentTimeMillis()
        val blockedIds = HashSet<String>()
        val blockedKeys = HashSet<String>()
        for (rec in history.values) {
            if (rec.action != SwipeDirection.SKIP_NEUTRAL || (now - rec.timestamp) < SEVEN_DAYS_MS) {
                blockedIds.add(rec.trackId)
                val key = normalizeTrackKey(rec.title, rec.artist, rec.album)
                if (key.isNotBlank()) blockedKeys.add(key)
            }
        }
        return DiscoveryExclusionFilter(
            blockedArtists = prefs.blockedArtists,
            blockedKeywords = prefs.blockedKeywords,
            blockedSongIds = blockedIds,
            blockedSongKeys = blockedKeys,
            suppressedArtists = emptySet(),
            exhaustedQueryTerms = exhaustedQueryTerms
        )
    }

    /**
     * Checks blocked artists (across all credited artists), content version toggles, and blocked keywords
     * consistently across scoring, deck assembly, and cached deck pruning.
     */
    fun passesContentAndKeywordFilters(track: Track): Boolean {
        val primaryArtist = extractPrimaryArtist(track.artist)
        val trimmedArtist = track.artist.trim()
        val displayArtists = track.displayArtists()
        if (prefs.blockedArtists.any { blocked ->
                blocked.equals(trimmedArtist, ignoreCase = true) ||
                    (primaryArtist.isNotEmpty() && blocked.equals(primaryArtist, ignoreCase = true)) ||
                    displayArtists.any { it.equals(blocked, ignoreCase = true) }
            }
        ) {
            return false
        }

        val versionText = "${track.title} ${track.album.orEmpty()}"
        if (prefs.filterRemix && REMIX_VERSION_REGEX.containsMatchIn(versionText)) return false
        if (prefs.filterAcoustic && ACOUSTIC_VERSION_REGEX.containsMatchIn(versionText)) return false
        if (prefs.filterDiffVers && DIFF_VERSION_REGEX.containsMatchIn(versionText)) return false
        if (prefs.filterTrending && TRENDING_VERSION_REGEX.containsMatchIn(versionText)) return false

        if (prefs.blockedKeywords.isNotEmpty()) {
            val fullSearchableText = "${track.title} ${track.artist} ${track.album.orEmpty()}".lowercase()
            if (prefs.blockedKeywords.any { kw ->
                    val cleaned = kw.trim().lowercase()
                    cleaned.isNotEmpty() && fullSearchableText.contains(cleaned)
                }
            ) {
                return false
            }
        }
        return true
    }

    /**
     * Checks language eligibility and genre integrity consistently across scoring, deck assembly, and cache validation.
     */
    fun passesLanguageAndGenreFilter(track: Track, selectedLanguages: Set<String>): Boolean {
        if (track.provider == MusicProvider.JIOSAAVN && track.language.isNullOrBlank()) {
            return false
        }
        val userWantsEnglish = selectedLanguages.any { it.equals("English", ignoreCase = true) }
        val resolvedLang = track.language?.takeIf { it.isNotBlank() }
            ?: ProviderNormalizer.detectTrackLanguage(null, track.title, track.artist, track.album.orEmpty())

        if (selectedLanguages.isNotEmpty()) {
            if (!userWantsEnglish &&
                ProviderNormalizer.looksLikeEnglishTrack(track.title, track.artist, track.album.orEmpty(), track.genre.displayName)
            ) {
                return false
            }
            if (resolvedLang != null) {
                if (selectedLanguages.none { it.equals(resolvedLang, ignoreCase = true) }) {
                    return false
                }
                if (!userWantsEnglish && resolvedLang.equals("English", ignoreCase = true)) {
                    return false
                }
            } else if (track.provider == MusicProvider.JIOSAAVN) {
                return false
            }
        }

        if (track.genre == Genre.BOLLYWOOD && resolvedLang.equals("English", ignoreCase = true)) {
            return false
        }
        if (track.genre == Genre.DANCE) {
            val textToCheck = "${track.title} ${track.artist} ${track.album.orEmpty()}".lowercase()
            if (ProviderNormalizer.SAD_OR_SLOW_KEYWORDS.any { textToCheck.contains(it) }) {
                return false
            }
        }
        return true
    }

    // 1. Learning Updates on User Feedback (Multi-artist credit, dwell-scaled deltas, language & sub-style tracking)
    fun onTrackInteraction(
        track: Track,
        direction: SwipeDirection,
        currentAffinityMap: MutableMap<Genre, Int>,
        listenContext: ListenContext = ListenContext()
    ) {
        val now = System.currentTimeMillis()
        val genreScore = currentAffinityMap[track.genre] ?: 40
        val artists = track.displayArtists()
        val hasListenTelemetry = listenContext.listenedMs > 0L || listenContext.didScrub || listenContext.loopCount > 0
        val isDeepEngage = listenContext.listenedMs >= 15_000L || listenContext.didScrub || listenContext.loopCount >= 1
        val isQuickSwipe = hasListenTelemetry && listenContext.listenedMs in 1L..2499L && !listenContext.didScrub && listenContext.loopCount == 0

        val positiveMultiplier = when {
            isDeepEngage -> 1.4
            isQuickSwipe -> 0.85
            else -> 1.0
        }
        val dislikeMultiplier = when {
            isQuickSwipe -> 1.35
            hasListenTelemetry && listenContext.listenedMs >= 12_000L -> 0.75
            else -> 1.0
        }

        val trackStyles = ProviderNormalizer.inferTrackStyles(track)
        val langKey = resolveTrackLanguage(track)?.let { findLanguageKey(it) }

        synchronized(affinityLock) {
            when (direction) {
            SwipeDirection.LIKE -> {
                artists.forEachIndexed { idx, artistName ->
                    val creditWeight = if (idx == 0) 1.0 else 0.55
                    val artistKey = findArtistKey(artistName)
                    val currentArtist = artistAffinities[artistKey] ?: ArtistAffinity(artistName = artistKey)
                    val newScore = (currentArtist.score + 0.08 * positiveMultiplier * creditWeight).coerceAtMost(1.0)
                    artistAffinities[artistKey] = currentArtist.copy(
                        score = newScore,
                        likeCount = currentArtist.likeCount + 1,
                        lastInteractionTime = now,
                        isSuppressed = false
                    )
                }
                val baseDelta = when {
                    genreScore >= 80 -> 1
                    genreScore >= 60 -> 3
                    else -> 5
                }
                val scaledDelta = (baseDelta * positiveMultiplier).roundToInt().coerceAtLeast(1)
                currentAffinityMap[track.genre] = (genreScore + scaledDelta).coerceAtMost(95)

                val subBoost = if (isDeepEngage) 4 else 3
                if (langKey != null) {
                    languageAffinities[langKey] = ((languageAffinities[langKey] ?: 50) + subBoost).coerceIn(10, 95)
                }
                trackStyles.forEach { style ->
                    styleAffinities[style] = ((styleAffinities[style] ?: 50) + subBoost).coerceIn(10, 95)
                }
            }
            SwipeDirection.BOOKMARK_INAPP -> {
                artists.forEachIndexed { idx, artistName ->
                    val creditWeight = if (idx == 0) 1.0 else 0.55
                    val artistKey = findArtistKey(artistName)
                    val currentArtist = artistAffinities[artistKey] ?: ArtistAffinity(artistName = artistKey)
                    val newScore = (currentArtist.score + 0.05 * positiveMultiplier * creditWeight).coerceAtMost(1.0)
                    artistAffinities[artistKey] = currentArtist.copy(
                        score = newScore,
                        likeCount = currentArtist.likeCount + 1,
                        lastInteractionTime = now,
                        isSuppressed = false
                    )
                }
                val baseDelta = when {
                    genreScore >= 80 -> 1
                    genreScore >= 60 -> 2
                    else -> 3
                }
                val scaledDelta = (baseDelta * positiveMultiplier).roundToInt().coerceAtLeast(1)
                currentAffinityMap[track.genre] = (genreScore + scaledDelta).coerceAtMost(95)

                val subBoost = if (isDeepEngage) 3 else 2
                if (langKey != null) {
                    languageAffinities[langKey] = ((languageAffinities[langKey] ?: 50) + subBoost).coerceIn(10, 95)
                }
                trackStyles.forEach { style ->
                    styleAffinities[style] = ((styleAffinities[style] ?: 50) + subBoost).coerceIn(10, 95)
                }
            }
            SwipeDirection.DISLIKE -> {
                artists.forEachIndexed { idx, artistName ->
                    val creditWeight = if (idx == 0) 1.0 else 0.55
                    val artistKey = findArtistKey(artistName)
                    val currentArtist = artistAffinities[artistKey] ?: ArtistAffinity(artistName = artistKey)
                    val newDislikeCount = currentArtist.dislikeCount + 1
                    val newScore = (currentArtist.score - 0.12 * dislikeMultiplier * creditWeight).coerceAtLeast(-1.0)
                    artistAffinities[artistKey] = currentArtist.copy(
                        score = newScore,
                        dislikeCount = newDislikeCount,
                        lastInteractionTime = now,
                        isSuppressed = false
                    )
                }
                val genreDrop = (3 * dislikeMultiplier).roundToInt().coerceAtLeast(2)
                currentAffinityMap[track.genre] = (genreScore - genreDrop).coerceAtLeast(10)

                val subDrop = if (isQuickSwipe) 4 else 2
                if (langKey != null) {
                    languageAffinities[langKey] = ((languageAffinities[langKey] ?: 50) - subDrop).coerceIn(10, 95)
                }
                trackStyles.forEach { style ->
                    styleAffinities[style] = ((styleAffinities[style] ?: 50) - subDrop).coerceIn(10, 95)
                }
            }
            SwipeDirection.SKIP_NEUTRAL -> {
                if (isDeepEngage) {
                    // Listening >=15s or replaying before skipping signals mild interest rather than disinterest
                    artists.forEachIndexed { idx, artistName ->
                        val creditWeight = if (idx == 0) 1.0 else 0.55
                        val artistKey = findArtistKey(artistName)
                        val base = artistAffinities[artistKey] ?: ArtistAffinity(artistName = artistKey)
                        artistAffinities[artistKey] = base.copy(
                            score = (base.score + 0.02 * creditWeight).coerceAtMost(1.0),
                            lastInteractionTime = now,
                            isSuppressed = false
                        )
                    }
                    if (langKey != null) {
                        languageAffinities[langKey] = ((languageAffinities[langKey] ?: 50) + 1).coerceIn(10, 95)
                    }
                    trackStyles.forEach { style ->
                        styleAffinities[style] = ((styleAffinities[style] ?: 50) + 1).coerceIn(10, 95)
                    }
                }
            }
            }

            prefs.savedArtistAffinities = HashMap(artistAffinities)
            prefs.savedLanguageAffinities = HashMap(languageAffinities)
            prefs.savedStyleAffinities = HashMap(styleAffinities)
        }
    }

    /**
     * Explicit positive boost when the user searches a track to play on deck or seeds artist radio.
     */
    fun recordExplicitSearchOrRadioIntent(
        track: Track,
        currentAffinityMap: MutableMap<Genre, Int>
    ) {
        val now = System.currentTimeMillis()
        synchronized(affinityLock) {
            track.displayArtists().forEachIndexed { idx, artistName ->
                val weight = if (idx == 0) 1.0 else 0.55
                val artistKey = findArtistKey(artistName)
                val currentArtist = artistAffinities[artistKey] ?: ArtistAffinity(artistName = artistKey)
                artistAffinities[artistKey] = currentArtist.copy(
                    score = (currentArtist.score + 0.04 * weight).coerceAtMost(1.0),
                    lastInteractionTime = now,
                    isSuppressed = false
                )
            }
            val curGenre = currentAffinityMap[track.genre] ?: 40
            currentAffinityMap[track.genre] = (curGenre + 2).coerceAtMost(95)
            ProviderNormalizer.inferTrackStyles(track).forEach { style ->
                styleAffinities[style] = ((styleAffinities[style] ?: 50) + 2).coerceIn(10, 95)
            }
            resolveTrackLanguage(track)?.let { lang ->
                val key = findLanguageKey(lang)
                languageAffinities[key] = ((languageAffinities[key] ?: 50) + 2).coerceIn(10, 95)
            }
            prefs.savedArtistAffinities = HashMap(artistAffinities)
            prefs.savedLanguageAffinities = HashMap(languageAffinities)
            prefs.savedStyleAffinities = HashMap(styleAffinities)
        }
    }

    /**
     * Reverts the learning delta applied by [onTrackInteraction] when a user undoes their last swipe,
     * restoring exact snapshots if provided.
     */
    fun revertTrackInteraction(
        track: Track,
        direction: SwipeDirection,
        currentAffinityMap: MutableMap<Genre, Int>,
        previousGenreScore: Int? = null,
        previousArtistSnapshots: Map<String, ArtistAffinity?> = emptyMap(),
        previousLanguageSnapshot: Pair<String, Int?>? = null,
        previousStyleSnapshots: Map<TrackStyle, Int?> = emptyMap()
    ) {
        if (previousGenreScore != null) {
            currentAffinityMap[track.genre] = previousGenreScore.coerceIn(10, 95)
        }
        synchronized(affinityLock) {
            if (previousLanguageSnapshot != null) {
                val (langKey, prevLangScore) = previousLanguageSnapshot
                if (prevLangScore == null) languageAffinities.remove(langKey)
                else languageAffinities[langKey] = prevLangScore
            }
            if (previousStyleSnapshots.isNotEmpty()) {
                previousStyleSnapshots.forEach { (style, prevScore) ->
                    if (prevScore == null) styleAffinities.remove(style)
                    else styleAffinities[style] = prevScore
                }
            }
            if (previousArtistSnapshots.isNotEmpty()) {
                previousArtistSnapshots.forEach { (artistKey, prevAff) ->
                    if (prevAff == null) artistAffinities.remove(artistKey)
                    else artistAffinities[artistKey] = prevAff
                }
                prefs.savedArtistAffinities = HashMap(artistAffinities)
                prefs.savedLanguageAffinities = HashMap(languageAffinities)
                prefs.savedStyleAffinities = HashMap(styleAffinities)
                return@synchronized
            }

            val artists = track.displayArtists()
            artists.forEachIndexed { idx, artistName ->
                val creditWeight = if (idx == 0) 1.0 else 0.55
                val artistKey = findArtistKey(artistName)
                val currentArtist = artistAffinities[artistKey] ?: return@forEachIndexed

                when (direction) {
                    SwipeDirection.LIKE -> {
                        val newLikes = (currentArtist.likeCount - 1).coerceAtLeast(0)
                        val newScore = (currentArtist.score - 0.08 * creditWeight).coerceAtLeast(-1.0)
                        if (newLikes == 0 && currentArtist.dislikeCount == 0) {
                            artistAffinities.remove(artistKey)
                        } else {
                            artistAffinities[artistKey] = currentArtist.copy(
                                score = newScore,
                                likeCount = newLikes
                            )
                        }
                    }
                    SwipeDirection.BOOKMARK_INAPP -> {
                        val newLikes = (currentArtist.likeCount - 1).coerceAtLeast(0)
                        val newScore = (currentArtist.score - 0.05 * creditWeight).coerceAtLeast(-1.0)
                        if (newLikes == 0 && currentArtist.dislikeCount == 0) {
                            artistAffinities.remove(artistKey)
                        } else {
                            artistAffinities[artistKey] = currentArtist.copy(
                                score = newScore,
                                likeCount = newLikes
                            )
                        }
                    }
                    SwipeDirection.DISLIKE -> {
                        val newDislikes = (currentArtist.dislikeCount - 1).coerceAtLeast(0)
                        val newScore = (currentArtist.score + 0.12 * creditWeight).coerceAtMost(1.0)
                        if (currentArtist.likeCount == 0 && newDislikes == 0) {
                            artistAffinities.remove(artistKey)
                        } else {
                            artistAffinities[artistKey] = currentArtist.copy(
                                score = newScore,
                                dislikeCount = newDislikes,
                                isSuppressed = false
                            )
                        }
                    }
                    SwipeDirection.SKIP_NEUTRAL -> Unit
                }
            }

            prefs.savedArtistAffinities = HashMap(artistAffinities)
            prefs.savedLanguageAffinities = HashMap(languageAffinities)
            prefs.savedStyleAffinities = HashMap(styleAffinities)
        }
    }

    // 2. Passive Genre Decay: nudges inactive genres (>3 days) 1 point toward neutral (40)
    fun applyPassiveDecay(affinityMap: MutableMap<Genre, Int>, history: Map<String, HistoryRecord>) {
        val now = System.currentTimeMillis()
        val threeDaysMs = 3L * 24 * 60 * 60 * 1000L
        val latestPerGenre = HashMap<Genre, Long>(Genre.entries.size)
        for (rec in history.values) {
            val prev = latestPerGenre[rec.genre] ?: 0L
            if (rec.timestamp > prev) latestPerGenre[rec.genre] = rec.timestamp
        }
        for (genre in Genre.entries) {
            val lastInteraction = latestPerGenre[genre] ?: 0L
            if (now - lastInteraction > threeDaysMs) {
                val current = affinityMap[genre] ?: 40
                val neutral = 40
                if (current > neutral) {
                    affinityMap[genre] = current - 1
                } else if (current < neutral) {
                    affinityMap[genre] = current + 1
                }
            }
        }
    }

    // 3. Stage-Aware Multi-Criteria Scoring with Multi-Artist, Sub-Style & Language Signals
    fun scoreCandidate(
        track: Track,
        history: Map<String, HistoryRecord>,
        selectedLanguages: Set<String>,
        genreAffinityMap: Map<Genre, Int>,
        alreadySelectedArtists: List<String>,
        preFilteredHistory: Boolean = false,
        totalSwipes: Int = 20,
        languageAffinityMap: Map<String, Int> = languageAffinities,
        styleAffinityMap: Map<TrackStyle, Int> = styleAffinities,
        onboardingGenres: Set<Genre> = emptySet(),
        includeJitter: Boolean = false
    ): Double {
        val now = System.currentTimeMillis()

        if (!passesLanguageAndGenreFilter(track, selectedLanguages)) {
            return -9999.0
        }
        if (!passesContentAndKeywordFilters(track)) {
            return -9999.0
        }

        if (!preFilteredHistory && history.isNotEmpty()) {
            val matchingHistoryRecord = history[track.id] ?: history.values.firstOrNull { record ->
                track.isSameSongAs(record)
            }
            if (matchingHistoryRecord != null) {
                if (matchingHistoryRecord.action == SwipeDirection.DISLIKE) return -9999.0
                if (matchingHistoryRecord.action == SwipeDirection.LIKE || matchingHistoryRecord.action == SwipeDirection.BOOKMARK_INAPP) return -9999.0
                if (matchingHistoryRecord.action == SwipeDirection.SKIP_NEUTRAL && (now - matchingHistoryRecord.timestamp) < SEVEN_DAYS_MS) return -9999.0
            }
        }

        val trackArtists = track.displayArtists()
        val artistProfiles = trackArtists.map { name -> artistAffinities[findArtistKey(name)] }

        // Feature 1: Genre Affinity + cold-start onboarding boost
        val baseGenreScore = (genreAffinityMap[track.genre] ?: 40).toDouble()
        val onboardingPrior = if (totalSwipes < 15 && onboardingGenres.contains(track.genre)) 8.0 else 0.0
        val genreNormalized = ((baseGenreScore + onboardingPrior) / 100.0).coerceIn(0.10, 1.0)

        // Feature 2: Multi-artist time-decayed affinity (liked artists score clearly above unknown 0.50 prior)
        fun decayedArtistNorm(profile: ArtistAffinity?): Double {
            if (profile == null) return 0.50
            val ageDays = if (profile.lastInteractionTime > 0L) {
                ((now - profile.lastInteractionTime).coerceAtLeast(0L) / DAY_MS.toDouble())
            } else 0.0
            val decayedScore = profile.score * exp(-ageDays / 30.0)
            // Keep zero-score neutral artists equal to unseen prior (0.50), while positively liked artists rise above it
            val stretched = when {
                decayedScore > 0.0 -> 0.50 + (0.50 * sqrt(decayedScore))
                decayedScore < 0.0 -> 0.50 + (decayedScore * 0.50)
                else -> 0.50
            }
            return stretched.coerceIn(0.0, 1.0)
        }

        val primaryArtistNorm = decayedArtistNorm(artistProfiles.firstOrNull())
        val artistNormalized = if (artistProfiles.size > 1) {
            val featuredAvg = artistProfiles.drop(1).map { decayedArtistNorm(it) }.average()
            (0.70 * primaryArtistNorm) + (0.30 * featuredAvg)
        } else {
            primaryArtistNorm
        }

        // Feature 3: Bounded Novelty Tie-Breaker (fades monotonically across interaction tiers)
        val primaryProfile = artistProfiles.firstOrNull()
        val totalInteractions = (primaryProfile?.likeCount ?: 0) + (primaryProfile?.dislikeCount ?: 0)
        val noveltyGradient = when {
            primaryProfile == null -> 0.72
            totalInteractions <= 1 -> 0.54
            totalInteractions <= 3 -> 0.36
            totalInteractions <= 6 -> 0.18
            else -> 0.04
        }

        // Feature 4: Sub-Style Micro-Affinity (differentiates within a single filtered genre tab)
        val styles = ProviderNormalizer.inferTrackStyles(track)
        val styleNormalized = if (styles.isEmpty()) {
            0.50
        } else {
            styles.map { s -> (styleAffinityMap[s] ?: 50) / 100.0 }.average().coerceIn(0.10, 1.0)
        }

        // Feature 5: Per-Language Affinity
        val resolvedLang = resolveTrackLanguage(track)
        val langScore = if (resolvedLang != null) {
            languageAffinityMap.entries.firstOrNull { it.key.equals(resolvedLang, ignoreCase = true) }?.value ?: 50
        } else 50
        val languageNormalized = (langScore / 100.0).coerceIn(0.10, 1.0)

        // Feature 6: Metadata Quality & Provider Diversity
        val qualitySignal = when {
            track.durationSeconds > 0 && !track.artworkUrl.isNullOrBlank() -> 1.0
            track.durationSeconds > 0 || !track.artworkUrl.isNullOrBlank() -> 0.6
            else -> 0.2
        }
        val sameProviderCount = alreadySelectedArtists.count {
            it.startsWith("${track.provider.name}:", ignoreCase = true)
        }
        val providerDiversityAdj = when {
            alreadySelectedArtists.size >= 3 && sameProviderCount == 0 -> 0.04
            sameProviderCount >= 4 -> -0.025
            else -> 0.0
        }

        // Stage-aware weight blend based on user maturity
        val (wGenre, wArtist, wStyle, wLang, wNovelty, wQuality) = when {
            totalSwipes < 10 -> WeightTuple(0.38, 0.18, 0.17, 0.10, 0.11, 0.06)
            totalSwipes < 50 -> WeightTuple(0.28, 0.30, 0.16, 0.14, 0.09, 0.03)
            else -> WeightTuple(0.23, 0.36, 0.17, 0.14, 0.07, 0.03)
        }

        val jitter = if (includeJitter) (Random.nextDouble() - 0.5) * 0.06 else 0.0
        return (wGenre * genreNormalized) +
            (wArtist * artistNormalized) +
            (wStyle * styleNormalized) +
            (wLang * languageNormalized) +
            (wNovelty * noveltyGradient) +
            (wQuality * qualitySignal) +
            providerDiversityAdj +
            jitter
    }

    private data class WeightTuple(
        val genre: Double,
        val artist: Double,
        val style: Double,
        val lang: Double,
        val novelty: Double,
        val quality: Double
    )

    // 4. Softmax / Epsilon-Greedy Bandit Deck Synthesis with Stage-Scaled Temperature
    fun buildDeck(
        candidates: List<Track>,
        history: Map<String, HistoryRecord>,
        selectedLanguages: Set<String>,
        genreAffinityMap: Map<Genre, Int>,
        targetSize: Int = 20,
        totalSwipes: Int = 20,
        languageAffinityMap: Map<String, Int> = languageAffinities,
        styleAffinityMap: Map<TrackStyle, Int> = styleAffinities,
        onboardingGenres: Set<Genre> = emptySet()
    ): List<Track> {
        val preFiltered = candidates.filter { track ->
            passesLanguageAndGenreFilter(track, selectedLanguages) && passesContentAndKeywordFilters(track)
        }

        val blockedHistoryIds = HashSet<String>(history.size)
        val blockedHistoryTitleIndex = HashMap<String, MutableList<SongFingerprint>>()
        val now = System.currentTimeMillis()
        for (rec in history.values) {
            if (rec.action != SwipeDirection.SKIP_NEUTRAL || (now - rec.timestamp) < SEVEN_DAYS_MS) {
                blockedHistoryIds.add(rec.trackId)
                val fp = SongFingerprint.from(rec)
                if (fp.normTitle.isNotEmpty()) {
                    blockedHistoryTitleIndex.getOrPut(fp.normTitle) { mutableListOf() }.add(fp)
                }
            }
        }
        val allBlockedFingerprints = blockedHistoryTitleIndex.values.flatten()

        val eligibleCandidates = mutableListOf<Track>()
        val eligibleFingerprints = mutableListOf<SongFingerprint>()
        val eligibleExactTitles = HashSet<String>()
        for (cand in preFiltered) {
            if (blockedHistoryIds.contains(cand.id)) continue
            val candFp = SongFingerprint.from(cand)
            val exactBucket = blockedHistoryTitleIndex[candFp.normTitle]
            val blockedByExact = exactBucket != null && exactBucket.any { it.matches(candFp) }
            val blockedBySub = !blockedByExact && candFp.normTitle.length >= 4 &&
                allBlockedFingerprints.any {
                    it.normTitle.length >= 4 &&
                        (it.normTitle.contains(candFp.normTitle) || candFp.normTitle.contains(it.normTitle)) &&
                        it.matches(candFp)
                }
            if (blockedByExact || blockedBySub) continue

            val dupInEligible = if (eligibleExactTitles.contains(candFp.normTitle)) {
                eligibleFingerprints.any { it.matches(candFp) }
            } else {
                candFp.normTitle.length >= 4 && eligibleFingerprints.any { it.matches(candFp) }
            }
            if (!dupInEligible) {
                eligibleCandidates.add(cand)
                eligibleFingerprints.add(candFp)
                if (candFp.normTitle.isNotEmpty()) eligibleExactTitles.add(candFp.normTitle)
            }
        }

        val selectedArtists = mutableListOf<String>()
        val scoredPairs = mutableListOf<Pair<Track, Double>>()

        for (candidate in eligibleCandidates) {
            val score = scoreCandidate(
                track = candidate,
                history = history,
                selectedLanguages = selectedLanguages,
                genreAffinityMap = genreAffinityMap,
                alreadySelectedArtists = selectedArtists,
                preFilteredHistory = true,
                totalSwipes = totalSwipes,
                languageAffinityMap = languageAffinityMap,
                styleAffinityMap = styleAffinityMap,
                onboardingGenres = onboardingGenres,
                includeJitter = true
            )
            if (score > -100.0) {
                scoredPairs.add(candidate to score)
                selectedArtists.add("${candidate.provider.name}:${candidate.artist}")
            }
        }

        if (scoredPairs.isEmpty()) return emptyList()

        val sortedScored = scoredPairs.sortedByDescending { it.second }
        val poolTotal = sortedScored.size
        val exploitationPoolSize = ((poolTotal * 0.55).toInt()).coerceAtLeast(1)
        val explorationPoolSize = if (poolTotal >= 3) ((poolTotal * 0.30).toInt()).coerceAtLeast(1) else 0

        val exploitationPool = sortedScored.take(exploitationPoolSize).toMutableList()
        val remainingAfterExploit = sortedScored.drop(exploitationPoolSize)
        val explorationPool = remainingAfterExploit.take(explorationPoolSize).toMutableList()
        val wildcardPool = remainingAfterExploit.drop(explorationPoolSize).toMutableList()

        // Temperature decays as user taste deepens: broad discovery early, focused accuracy once established
        val explorationTemp = when {
            totalSwipes < 10 -> 0.16
            totalSwipes < 50 -> 0.10
            else -> 0.06
        }

        val finalDeck = mutableListOf<Track>()
        val chosenArtists = mutableListOf<String>()

        fun pickCandidateIndex(pool: List<Pair<Track, Double>>, probabilistic: Boolean): Int? {
            val eligibleIndices = pool.indices.filter { idx ->
                val cand = pool[idx].first
                val primaryArtist = extractPrimaryArtist(cand.artist)
                val artistCount = chosenArtists.count { it.equals(primaryArtist, ignoreCase = true) }
                val isDuplicateSong = finalDeck.any { it.isSameSongAs(cand) }
                !isDuplicateSong && artistCount == 0
            }
            if (eligibleIndices.isEmpty()) return null
            if (!probabilistic || eligibleIndices.size == 1) return eligibleIndices.first()

            val maxScore = eligibleIndices.maxOf { pool[it].second }
            val weights = eligibleIndices.map { idx ->
                exp(((pool[idx].second - maxScore) / explorationTemp).coerceIn(-12.0, 0.0))
            }
            val totalW = weights.sum()
            if (totalW <= 0.0) return eligibleIndices.first()
            var pick = Random.nextDouble() * totalW
            for (i in eligibleIndices.indices) {
                pick -= weights[i]
                if (pick <= 0.0) return eligibleIndices[i]
            }
            return eligibleIndices.last()
        }

        fun tryAddTrack(pool: MutableList<Pair<Track, Double>>, probabilistic: Boolean): Boolean {
            val chosenIdx = pickCandidateIndex(pool, probabilistic) ?: return false
            val candidate = pool.removeAt(chosenIdx).first
            finalDeck.add(candidate)
            chosenArtists.add(extractPrimaryArtist(candidate.artist))
            return true
        }

        var progressMade = true
        while (finalDeck.size < targetSize && progressMade) {
            progressMade = false

            if (tryAddTrack(exploitationPool, probabilistic = false)) progressMade = true
            if (finalDeck.size >= targetSize) break

            if (tryAddTrack(exploitationPool, probabilistic = false)) progressMade = true
            if (finalDeck.size >= targetSize) break

            if (tryAddTrack(explorationPool, probabilistic = true)) progressMade = true
            if (finalDeck.size >= targetSize) break

            if (tryAddTrack(exploitationPool, probabilistic = false)) progressMade = true
            if (finalDeck.size >= targetSize) break

            if (tryAddTrack(wildcardPool, probabilistic = true)) progressMade = true
        }

        // Secondary Pass: Allow up to 2 tracks per artist with case-insensitive minimum distance separation (>= 6)
        val sortedCandidates = sortedScored.map { it.first }
        if (finalDeck.size < targetSize) {
            val allRemaining = (exploitationPool + explorationPool + wildcardPool).map { it.first }
            for (track in allRemaining) {
                val primaryArtist = extractPrimaryArtist(track.artist)
                val artistCount = chosenArtists.count { it.equals(primaryArtist, ignoreCase = true) }
                val isDuplicateSong = finalDeck.any { it.isSameSongAs(track) }
                val lastIndexOfArtist = chosenArtists.indexOfLast { it.equals(primaryArtist, ignoreCase = true) }
                val distance = if (lastIndexOfArtist >= 0) chosenArtists.size - lastIndexOfArtist else 99

                if (!isDuplicateSong && artistCount < 2 && distance >= 6) {
                    finalDeck.add(track)
                    chosenArtists.add(primaryArtist)
                    if (finalDeck.size >= targetSize) break
                }
            }
        }

        // Fallback: Iterate scored/sorted candidates respecting max cap of 2 per artist
        if (finalDeck.size < targetSize) {
            for (cand in sortedCandidates) {
                val primaryArtist = extractPrimaryArtist(cand.artist)
                val artistCount = chosenArtists.count { it.equals(primaryArtist, ignoreCase = true) }
                if (!finalDeck.any { it.isSameSongAs(cand) } && artistCount < 2) {
                    finalDeck.add(cand)
                    chosenArtists.add(primaryArtist)
                    if (finalDeck.size >= targetSize) break
                }
            }
        }

        return finalDeck
    }

    // Top liked artists for query seeding (requires at least 3 likes)
    fun getTopLikedArtists(limit: Int = 3): List<String> {
        return artistAffinities.values
            .filter { it.likeCount >= 3 && it.score > 0.15 && !it.isSuppressed }
            .sortedByDescending { it.score }
            .take(limit)
            .map { it.artistName }
    }
}
