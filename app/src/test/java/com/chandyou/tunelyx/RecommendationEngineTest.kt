package com.chandyou.tunelyx

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import com.chandyou.tunelyx.data.ItunesRateLimiter
import com.chandyou.tunelyx.data.RecommendationEngine
import com.chandyou.tunelyx.data.TasteProfileCalculator
import com.chandyou.tunelyx.data.UserPreferencesProvider
import com.chandyou.tunelyx.data.providers.JioSaavnProvider
import com.chandyou.tunelyx.data.providers.ProviderNormalizer
import com.chandyou.tunelyx.data.providers.YouTubeMusicProvider
import com.chandyou.tunelyx.ui.theme.AccentColorPreset
import com.chandyou.tunelyx.ui.theme.ArtworkAmbientHelper
import com.chandyou.tunelyx.model.ArtistAffinity
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.HistoryRecord
import com.chandyou.tunelyx.model.ListenContext
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.SongFingerprint
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle
import com.chandyou.tunelyx.model.cleanTrackTitle
import com.chandyou.tunelyx.model.formatDuration
import com.chandyou.tunelyx.model.isSameTrack
import com.chandyou.tunelyx.model.normalizeTitle
import com.chandyou.tunelyx.model.splitArtistNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeUserPreferencesProvider(
    override val filterRemix: Boolean = false,
    override val filterAcoustic: Boolean = false,
    override val filterDiffVers: Boolean = false,
    override val filterTrending: Boolean = false,
    override val blockedArtists: Set<String> = emptySet(),
    override val blockedKeywords: Set<String> = emptySet(),
    override var savedArtistAffinities: Map<String, ArtistAffinity> = emptyMap()
) : UserPreferencesProvider

class RecommendationEngineTest {

    private lateinit var fakePrefs: FakeUserPreferencesProvider
    private lateinit var engine: RecommendationEngine

    private val defaultGenreMap = mapOf(
        Genre.BOLLYWOOD to 70,
        Genre.HIPHOP to 50,
        Genre.INDIE to 40,
        Genre.DANCE to 40,
        Genre.ACOUSTIC to 30,
        Genre.RETRO to 20,
        Genre.PUNJABI to 60
    )

    @Before
    fun setUp() {
        fakePrefs = FakeUserPreferencesProvider()
        engine = RecommendationEngine(fakePrefs)
    }

    private fun createSampleTrack(
        id: String = "t1",
        title: String = "Test Song",
        artist: String = "Arijit Singh",
        genre: Genre = Genre.BOLLYWOOD,
        language: String? = "Hindi",
        provider: MusicProvider = MusicProvider.JIOSAAVN
    ): Track {
        return Track(
            id = id,
            title = title,
            artist = artist,
            genre = genre,
            coverGradient = listOf(Color.Red, Color.Blue),
            glowColor = Color.Red,
            language = language,
            provider = provider
        )
    }

    @Test
    fun strictLanguageFilter_rejectsUnselectedAndBlankLanguage() {
        val selectedLanguages = setOf("Hindi")
        val hindiTrack = createSampleTrack(id = "1", language = "Hindi")
        val englishTrack = createSampleTrack(id = "2", language = "English")
        val blankLangTrack = createSampleTrack(id = "3", language = "")
        val nullLangTrack = createSampleTrack(id = "4", language = null)

        val hindiScore = engine.scoreCandidate(hindiTrack, emptyMap(), selectedLanguages, defaultGenreMap, emptyList())
        val englishScore = engine.scoreCandidate(englishTrack, emptyMap(), selectedLanguages, defaultGenreMap, emptyList())
        val blankScore = engine.scoreCandidate(blankLangTrack, emptyMap(), selectedLanguages, defaultGenreMap, emptyList())
        val nullScore = engine.scoreCandidate(nullLangTrack, emptyMap(), selectedLanguages, defaultGenreMap, emptyList())

        assertTrue("Hindi song should have positive score", hindiScore > 0.0)
        assertEquals("English song must be strictly rejected (-9999.0)", -9999.0, englishScore, 0.001)
        assertEquals("Blank language song must be rejected", -9999.0, blankScore, 0.001)
        assertEquals("Null language song must be rejected", -9999.0, nullScore, 0.001)
    }

    @Test
    fun dislikedTrack_permanentlyBanned() {
        val track = createSampleTrack(id = "disliked_1")
        val history = mapOf(
            track.id to HistoryRecord(
                trackId = track.id,
                action = SwipeDirection.DISLIKE,
                timestamp = System.currentTimeMillis() - 100_000_000L // Long ago
            )
        )

        val score = engine.scoreCandidate(track, history, setOf("Hindi"), defaultGenreMap, emptyList())
        assertEquals("Disliked songs must be permanently banned", -9999.0, score, 0.001)
    }

    @Test
    fun skipCooldown_blocksWithinSevenDays_allowsAfterSevenDays() {
        val trackRecentSkip = createSampleTrack(id = "skip_recent")
        val trackOldSkip = createSampleTrack(id = "skip_old")
        val now = System.currentTimeMillis()
        val twoDaysAgo = now - (2 * 24 * 60 * 60 * 1000L)
        val eightDaysAgo = now - (8 * 24 * 60 * 60 * 1000L)

        val history = mapOf(
            trackRecentSkip.id to HistoryRecord(trackRecentSkip.id, SwipeDirection.SKIP_NEUTRAL, twoDaysAgo),
            trackOldSkip.id to HistoryRecord(trackOldSkip.id, SwipeDirection.SKIP_NEUTRAL, eightDaysAgo)
        )

        val recentScore = engine.scoreCandidate(trackRecentSkip, history, setOf("Hindi"), defaultGenreMap, emptyList())
        val oldScore = engine.scoreCandidate(trackOldSkip, history, setOf("Hindi"), defaultGenreMap, emptyList())

        assertEquals("Recent skip (2d) must be in cooldown", -9999.0, recentScore, 0.001)
        assertTrue("Old skip (8d) cooldown should be expired", oldScore > 0.0)
    }

    @Test
    fun saturationPenaltyRemovedFromScoring_retainsOrganicScoresWithoutArtificialDrop() {
        val track1 = createSampleTrack(id = "1", artist = "Arijit Singh")
        val track2 = createSampleTrack(id = "2", artist = "Arijit Singh")

        val scoreFreshArtist = engine.scoreCandidate(track1, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        val scoreRepeatedArtist = engine.scoreCandidate(track2, emptyMap(), setOf("Hindi"), defaultGenreMap, listOf("Arijit Singh"))

        assertTrue(
            "Repeated artist candidate should not suffer huge 0.70 saturation penalty",
            kotlin.math.abs(scoreFreshArtist - scoreRepeatedArtist) < 0.08
        )
    }

    @Test
    fun banditDeckSynthesis_terminatesGuaranteedWhenArtistsClustered() {
        // Create 20 candidates all by the exact same artist
        val singleArtistCandidates = (1..20).map { i ->
            createSampleTrack(id = "sa_$i", title = "Track $i", artist = "Arijit Singh")
        }

        // Must terminate safely and not loop indefinitely
        val deck = engine.buildDeck(
            candidates = singleArtistCandidates,
            history = emptyMap(),
            selectedLanguages = setOf("Hindi"),
            genreAffinityMap = defaultGenreMap,
            targetSize = 10
        )

        assertTrue("Deck should not be empty", deck.isNotEmpty())
        assertTrue("Deck should cap single artist representation", deck.size <= 2)
    }

    @Test
    fun crossProviderTrackDeduplication_detectsIdenticalSongs() {
        val titleA = "Kesariya (From Brahmastra)"
        val titleB = "Kesariya - Film Version"
        val artistA = "Arijit Singh, Pritam"
        val artistB = "Pritam feat. Arijit Singh"

        assertTrue("Should detect identical songs across providers", isSameTrack(titleA, artistA, titleB, artistB))

        val diffTitle = "Apna Bana Le"
        assertFalse("Should distinguish different songs by same artist", isSameTrack(titleA, artistA, diffTitle, artistA))
    }

    @Test
    fun onTrackInteraction_updatesGenreAndArtistAffinitiesCorrectly() {
        val track = createSampleTrack(artist = "Diljit Dosanjh", genre = Genre.PUNJABI)
        val affinityMap = mutableMapOf(Genre.PUNJABI to 50)

        // Like interaction increases genre and artist score (+5 at 50, +0.08 artist)
        engine.onTrackInteraction(track, SwipeDirection.LIKE, affinityMap)
        assertEquals(55, affinityMap[Genre.PUNJABI])

        // Dislike interaction decreases genre (-3) and artist affinity score without hard-hiding the artist
        val badTrack = createSampleTrack(artist = "Random Artist", genre = Genre.PUNJABI)
        engine.onTrackInteraction(badTrack, SwipeDirection.DISLIKE, affinityMap)
        engine.onTrackInteraction(badTrack, SwipeDirection.DISLIKE, affinityMap)
        engine.onTrackInteraction(badTrack, SwipeDirection.DISLIKE, affinityMap)
        val scoreAfterThree = engine.scoreCandidate(badTrack, emptyMap(), setOf("Hindi"), affinityMap, emptyList())
        assertTrue(
            "3 dislikes lowers score rather than auto-hiding; manual Block Artist controls hard hides",
            scoreAfterThree > 0.0
        )
        assertTrue(
            "3 dislikes should lower artist score below neutral unseen baseline",
            (engine.snapshotArtistsForTrack(badTrack).values.firstOrNull()?.score ?: 0.0) < -0.2
        )
    }

    @Test
    fun unicodeTitleDeduplication_preservesNonAsciiCharacters() {
        val hindiTitleA = "तुम ही हो (From Aashiqui 2)"
        val hindiTitleB = "तुम ही हो - Lofi"
        val hindiArtistA = "अरिजीत सिंह"
        val hindiArtistB = "अरिजीत सिंह feat. मिथुन"

        assertTrue("Should detect identical Hindi Unicode songs", isSameTrack(hindiTitleA, hindiArtistA, hindiTitleB, hindiArtistB))

        val punjabiTitleA = "ਕੀ ਹਾਲ (Official Video)"
        val punjabiTitleB = "ਕੀ ਹਾਲ"
        val punjabiArtist = "ਦਿਲਜੀਤ ਦੋਸਾਂਝ"
        assertTrue("Should detect identical Punjabi Unicode songs", isSameTrack(punjabiTitleA, punjabiArtist, punjabiTitleB, punjabiArtist))
    }

    @Test
    fun hardRepeatFilter_rejectsLikedAndBookmarkedSongsFromDiscovery() {
        val candidate = createSampleTrack(id = "cand_1", title = "Pehla Nasha", artist = "Udit Narayan")
        val history = mapOf(
            "liked_1" to HistoryRecord(
                trackId = "liked_1",
                action = SwipeDirection.LIKE,
                timestamp = System.currentTimeMillis() - 1000L,
                title = "Pehla Nasha (From Jo Jeeta Wohi Sikandar)",
                artist = "Udit Narayan & Sadhana Sargam"
            )
        )

        val score = engine.scoreCandidate(candidate, history, setOf("Hindi"), defaultGenreMap, emptyList())
        assertEquals("Liked songs must be hard filtered (-9999.0) so they never repeat in Discover deck", -9999.0, score, 0.001)
    }

    @Test
    fun blockedArtists_hardFiltersFromDiscoveryDeck() {
        val blockedPrefs = FakeUserPreferencesProvider(blockedArtists = setOf("Badshah"))
        val blockedEngine = RecommendationEngine(blockedPrefs)

        val badshahTrack = createSampleTrack(id = "b1", title = "Jugnu", artist = "Badshah")
        val score = blockedEngine.scoreCandidate(badshahTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        assertEquals("Blocked artist song must be strictly rejected (-9999.0)", -9999.0, score, 0.001)

        val deck = blockedEngine.buildDeck(
            candidates = listOf(badshahTrack, createSampleTrack(id = "ok1", title = "Tum Hi Ho", artist = "Arijit Singh")),
            history = emptyMap(),
            selectedLanguages = setOf("Hindi"),
            genreAffinityMap = defaultGenreMap,
            targetSize = 5
        )
        assertFalse("Deck should never contain songs by blocked artist", deck.any { it.artist == "Badshah" })
    }

    @Test
    fun formatDuration_formatsSecondsAccurately() {
        assertEquals("", formatDuration(0))
        assertEquals("0:18", formatDuration(18))
        assertEquals("4:05", formatDuration(245))
        assertEquals(Genre.BOLLYWOOD, HistoryRecord(trackId = "x", action = SwipeDirection.LIKE, timestamp = 1L).genre)
    }

    @Test
    fun itunesRateLimiter_enforcesSpacingWindowCapCooldownAndCache() {
        val limiter = ItunesRateLimiter(
            minIntervalMs = 1500L,
            maxRequestsPerWindow = 3,
            windowMs = 60_000L,
            cacheTtlMs = 10_000L,
            defaultCooldownMs = 30_000L
        )
        val t0 = 1_000_000L
        assertEquals(0L, limiter.acquireSlotDelayMs(t0))
        limiter.recordRequest(t0)

        // Immediate second request within minIntervalMs must wait remaining spacing time
        assertEquals(1000L, limiter.acquireSlotDelayMs(t0 + 500L))
        limiter.recordRequest(t0 + 1500L)
        limiter.recordRequest(t0 + 3000L)

        // 4th request inside same 60s window exceeds maxRequestsPerWindow (3) -> blocked (-1L)
        assertEquals(-1L, limiter.acquireSlotDelayMs(t0 + 5000L))

        // After 60s window expires, slots open again
        assertEquals(0L, limiter.acquireSlotDelayMs(t0 + 61_000L))

        // Trigger HTTP 429 cooldown -> blocks until cooldown elapses
        limiter.triggerCooldown(retryAfterSeconds = 20L, nowMs = t0 + 61_000L)
        assertTrue(limiter.remainingCooldownSeconds(t0 + 61_000L) >= 19L)
        assertEquals(-1L, limiter.acquireSlotDelayMs(t0 + 65_000L))

        // Query cache hit within TTL and expiry after TTL
        val sample = listOf(createSampleTrack(id = "it_1", provider = MusicProvider.ITUNES))
        limiter.putCached("test::key", sample, nowMs = t0)
        assertEquals(1, limiter.getCached("test::key", nowMs = t0 + 5_000L)?.size)
        assertEquals(null, limiter.getCached("test::key", nowMs = t0 + 15_000L))
    }

    @Test
    fun accentColorPreset_includesPureWhite() {
        assertEquals(Color(0xFFFFFFFF), AccentColorPreset.WHITE.color)
    }

    @Test
    fun splitArtistNames_separatesCombinedAndFeaturedArtists() {
        val itunesArtists = splitArtistNames(
            rawArtist = "Anirudh Ravichander & Jonita Gandhi",
            rawTitle = "Arabic Kuthu (feat. Vijay)"
        )
        assertEquals(listOf("Anirudh Ravichander", "Jonita Gandhi", "Vijay"), itunesArtists)

        val multiDelimArtists = splitArtistNames(
            rawArtist = "Arijit Singh, Pritam feat. Shilpa Rao x Badshah",
            rawTitle = "Chaleya"
        )
        assertEquals(listOf("Arijit Singh", "Pritam", "Shilpa Rao", "Badshah"), multiDelimArtists)
        assertEquals("Arabic Kuthu", cleanTrackTitle("Arabic Kuthu (feat. Vijay)"))
    }

    @Test
    fun providerNormalizer_matchesLanguageAndResolvesGenreConsistently() {
        assertTrue(
            ProviderNormalizer.matchesLanguageSelection(
                targetLanguages = setOf("Tamil"),
                explicitLanguage = null,
                title = "Arabic Kuthu",
                artist = "Anirudh Ravichander",
                album = "Beast (Tamil)"
            )
        )
        assertFalse(
            ProviderNormalizer.matchesLanguageSelection(
                targetLanguages = setOf("English"),
                explicitLanguage = "Hindi",
                title = "Kesariya",
                artist = "Arijit Singh",
                album = "Brahmastra (Hindi)"
            )
        )
        assertEquals(
            Genre.PUNJABI,
            ProviderNormalizer.resolveTrackGenre(
                requestedGenre = null,
                title = "Softly",
                artist = "Karan Aujla",
                album = "Making Memories"
            )
        )
        assertEquals(
            Genre.ACOUSTIC,
            ProviderNormalizer.resolveTrackGenre(
                requestedGenre = Genre.ACOUSTIC,
                title = "Softly",
                artist = "Karan Aujla",
                album = "Making Memories"
            )
        )
    }

    @Test
    fun musicProvider_supportedGenres_tiesChipsToPlatformCapabilities() {
        val hindiSet = setOf("Hindi")
        val englishOnly = setOf("English")

        val saavnHindi = MusicProvider.JIOSAAVN.supportedGenres(hindiSet)
        assertTrue(saavnHindi.contains(Genre.DANCE))
        assertTrue(saavnHindi.contains(Genre.HIPHOP))
        assertTrue(saavnHindi.contains(Genre.RETRO))

        val itunesHindi = MusicProvider.ITUNES.supportedGenres(hindiSet)
        assertTrue(itunesHindi.contains(Genre.DANCE))
        assertTrue(itunesHindi.contains(Genre.HIPHOP))
        assertTrue(itunesHindi.contains(Genre.BOLLYWOOD))
        assertTrue(itunesHindi.contains(Genre.PUNJABI))
        assertFalse("Apple iTunes does not support Acoustic & Sufi / sad songs specifically", itunesHindi.contains(Genre.ACOUSTIC))
        assertFalse("Apple iTunes does not support Indie Pop specifically", itunesHindi.contains(Genre.INDIE))
        assertFalse("Apple iTunes does not support Retro 90s specifically", itunesHindi.contains(Genre.RETRO))

        val itunesEnglish = MusicProvider.ITUNES.supportedGenres(englishOnly)
        assertFalse(itunesEnglish.contains(Genre.BOLLYWOOD))
        assertFalse(itunesEnglish.contains(Genre.PUNJABI))
        assertTrue(itunesEnglish.contains(Genre.DANCE))
        assertTrue(itunesEnglish.contains(Genre.HIPHOP))
    }

    @Test
    fun detectTrackLanguage_classifiesActualLanguageWithoutHardcodingHindi() {
        assertEquals(
            "Punjabi",
            ProviderNormalizer.detectTrackLanguage(
                explicitLanguage = null,
                title = "Softly",
                artist = "Karan Aujla",
                album = "Making Memories"
            )
        )
        assertEquals(
            "English",
            ProviderNormalizer.detectTrackLanguage(
                explicitLanguage = null,
                title = "Titanium",
                artist = "David Guetta, Sia",
                album = "Nothing but the Beat",
                extraMeta = "Electronic",
                fallbackCountry = "US"
            )
        )
        assertEquals(
            "Hindi",
            ProviderNormalizer.detectTrackLanguage(
                explicitLanguage = null,
                title = "Tum Hi Ho",
                artist = "Arijit Singh",
                album = "Aashiqui 2"
            )
        )
    }

    @Test
    fun itunesIndiaPopAndConciseQueries_preventSingleTrackDropoff() {
        val detectedForIndiaPop = ProviderNormalizer.detectTrackLanguage(
            explicitLanguage = null,
            title = "O Bedardeya",
            artist = "Unknown Singer",
            album = "Some Album",
            extraMeta = "Pop",
            fallbackCountry = "IN"
        )
        assertEquals(null, detectedForIndiaPop)
        assertTrue(
            "iTunes India 'Pop' tracks must stay eligible for Hindi users",
            ProviderNormalizer.matchesLanguageSelection(
                targetLanguages = setOf("Hindi"),
                explicitLanguage = detectedForIndiaPop,
                title = "O Bedardeya",
                artist = "Unknown Singer",
                album = "Some Album",
                genreMeta = "Pop",
                requestedGenre = Genre.BOLLYWOOD,
                fallbackCountry = "IN"
            )
        )

        val conciseArtistTerm = ProviderNormalizer.getDiverseQueryTerm(
            genre = Genre.BOLLYWOOD,
            lang = "Hindi",
            artistSeed = null,
            page = 2,
            concise = true,
            isColdStart = false,
            preferredArtists = listOf("Shreya Ghoshal")
        )
        assertEquals("Shreya Ghoshal", conciseArtistTerm)

        val conciseGenreTerm = ProviderNormalizer.getDiverseQueryTerm(
            genre = Genre.DANCE,
            lang = "Hindi",
            artistSeed = null,
            page = 1,
            concise = true
        )
        assertTrue("Concise iTunes term must stay short (got: $conciseGenreTerm)", conciseGenreTerm.split(" ").size <= 3)
    }

    @Test
    fun jioSaavn_upgradesArtworkResolutionAndAudioBitrate() {
        assertEquals(
            "https://c.saavncdn.com/123/Cover-2024-500x500.jpg",
            JioSaavnProvider.upgradeSaavnArtworkUrl("http://c.saavncdn.com/123/Cover-2024-150x150.jpg")
        )
        assertEquals(
            "https://c.saavncdn.com/123/Thumb_500x500.webp",
            JioSaavnProvider.upgradeSaavnArtworkUrl("https://c.saavncdn.com/123/Thumb_50x50.webp")
        )

        // Encrypt a known JioSaavn sample URL with DES-ECB key "38346591" and verify 160kbps preview bitrate cap
        val samplePlain = "http://aac.saavncdn.com/123/abc_96.mp4"
        val cipher = javax.crypto.Cipher.getInstance("DES/ECB/PKCS5Padding")
        val keySpec = javax.crypto.spec.SecretKeySpec("38346591".toByteArray(), "DES")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, keySpec)
        val encrypted = java.util.Base64.getEncoder().encodeToString(cipher.doFinal(samplePlain.toByteArray()))

        assertEquals(
            "https://aac.saavncdn.com/123/abc_160.mp4",
            JioSaavnProvider.decryptMediaUrl(encrypted, has320Kbps = true)
        )
        assertEquals(
            "https://aac.saavncdn.com/123/abc_160.mp4",
            JioSaavnProvider.decryptMediaUrl(encrypted, has320Kbps = false)
        )
    }

    @Test
    fun recommendationEngine_smoothsTasteUpdatesAndAcceptsUnlabeledITunesTracks() {
        val affinity = mutableMapOf(Genre.HIPHOP to 50)
        val track = createSampleTrack(id = "it_1", genre = Genre.HIPHOP, provider = MusicProvider.ITUNES, language = null)

        // Single like should nudge gently (+5 at <60) instead of jumping dramatically
        engine.onTrackInteraction(track, SwipeDirection.LIKE, affinity)
        assertEquals(55, affinity[Genre.HIPHOP])

        // Neutral/unlabeled tracks from iTunes pass discovery scoring rather than causing empty deck errors
        val score = engine.scoreCandidate(track, emptyMap(), setOf("Hindi"), affinity, emptyList())
        assertTrue("iTunes track without explicit language tag should remain eligible", score > 0.0)
    }

    @Test
    fun artworkAmbientHelper_cachesAndComputesRestrainedDockSurface() {
        ArtworkAmbientHelper.clearCache()
        val key = "https://example.com/art/cover_500.jpg"
        val crimson = Color(0.85f, 0.12f, 0.18f, 1f)

        assertEquals(null, ArtworkAmbientHelper.getCachedColor(key))
        ArtworkAmbientHelper.putCachedColor(key, crimson)
        assertEquals(crimson, ArtworkAmbientHelper.getCachedColor(key))

        val lightSurface = ArtworkAmbientHelper.computeDockUpperSurfaceColor(crimson, isDark = false)
        assertTrue("Light upper dock surface must remain light and translucent", lightSurface.green > 0.65f && lightSurface.alpha > 0.85f)

        val darkSurface = ArtworkAmbientHelper.computeDockUpperSurfaceColor(crimson, isDark = true)
        assertTrue("Dark upper dock surface must stay restrained/dark", darkSurface.green < 0.35f && darkSurface.alpha > 0.85f)

        ArtworkAmbientHelper.clearCache()
        assertEquals(null, ArtworkAmbientHelper.getCachedColor(key))
    }

    @Test
    fun songFingerprint_matchesDuplicatesCleanly() {
        val a = createSampleTrack(id = "a1", title = "Kesariya (From Brahmastra)", artist = "Arijit Singh, Pritam")
        val b = createSampleTrack(id = "b2", title = "Kesariya - Audio", artist = "Arijit Singh")
        val c = createSampleTrack(id = "c3", title = "Blinding Lights", artist = "The Weeknd")

        val fpA = SongFingerprint.from(a)
        val fpB = SongFingerprint.from(b)
        val fpC = SongFingerprint.from(c)

        assertTrue("Precomputed fingerprint should match normalized variants", fpA.matches(fpB))
        assertFalse("Unrelated songs must not collide", fpA.matches(fpC))
    }

    @Test
    fun youTubeMusicProvider_andDockPaletteFallback_workConsistently() {
        assertTrue(YouTubeMusicProvider.isYtmPreviewUri("ytm://dQw4w9WgXcQ"))
        assertFalse(YouTubeMusicProvider.isYtmPreviewUri("https://cdn.example.com/audio.mp3"))
        assertEquals("dQw4w9WgXcQ", YouTubeMusicProvider.extractVideoId("ytm://dQw4w9WgXcQ"))
        assertEquals(213, YouTubeMusicProvider.parseDurationSeconds("3:33"))
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj",
            YouTubeMusicProvider.upgradeYtmArtworkUrl("http://lh3.googleusercontent.com/abc=w120-h120-l90-rj", "abc")
        )
        assertEquals(
            "https://i.ytimg.com/vi/xyz123/hqdefault.jpg",
            YouTubeMusicProvider.upgradeYtmArtworkUrl(null, "xyz123")
        )

        val hindiGenres = MusicProvider.YOUTUBE_MUSIC.supportedGenres(setOf("Hindi"))
        assertTrue(hindiGenres.contains(Genre.BOLLYWOOD) && hindiGenres.contains(Genre.INDIE))

        // When no song is loaded (loading/error), dock upper surface tint follows user's Settings accent palette
        val purpleSurface = ArtworkAmbientHelper.computeDockUpperSurfaceColor(
            ambientColor = Color.Green,
            isDark = false,
            paletteAccent = AccentColorPreset.PURPLE.color,
            hasLoadedTrack = false
        )
        assertTrue("Purple palette loading/error tint should shift blue/red above neutral green", purpleSurface.blue > purpleSurface.green)
    }

    @Test
    fun fix1_buildDeck_passesRealHistoryToScoreCandidate() {
        val cand1 = createSampleTrack(id = "c1", title = "Chaleya", artist = "Arijit Singh")
        val cand2 = createSampleTrack(id = "c2", title = "Tum Hi Ho", artist = "Arijit Singh")
        val history = mapOf(
            "c1" to HistoryRecord(trackId = "c1", action = SwipeDirection.DISLIKE, timestamp = System.currentTimeMillis())
        )
        val deck = engine.buildDeck(
            candidates = listOf(cand1, cand2),
            history = history,
            selectedLanguages = setOf("Hindi"),
            genreAffinityMap = defaultGenreMap,
            targetSize = 5
        )
        assertFalse("Deck should never contain disliked songs passed via history", deck.any { it.id == "c1" })
        assertTrue("Deck should contain eligible song", deck.any { it.id == "c2" })
    }

    @Test
    fun fix2_providerDiversityBonus_rewardsUnderrepresentedProviders() {
        val saavnTrack = createSampleTrack(id = "s1", provider = MusicProvider.JIOSAAVN)
        val itunesTrack = createSampleTrack(id = "it1", provider = MusicProvider.ITUNES)
        val ytmTrack = createSampleTrack(id = "y1", provider = MusicProvider.YOUTUBE_MUSIC)

        val selectedWithSaavnDominant = listOf(
            "JIOSAAVN:Artist A",
            "JIOSAAVN:Artist B",
            "JIOSAAVN:Artist C",
            "JIOSAAVN:Artist D"
        )

        // Run multiple trials to ensure difference holds over jitter (+/- 0.03)
        val saavnScores = (1..20).map { engine.scoreCandidate(saavnTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, selectedWithSaavnDominant) }
        val itunesScores = (1..20).map { engine.scoreCandidate(itunesTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, selectedWithSaavnDominant) }
        val ytmScores = (1..20).map { engine.scoreCandidate(ytmTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, selectedWithSaavnDominant) }

        assertTrue("iTunes underrepresented provider should score higher on average than dominant JioSaavn", itunesScores.average() > saavnScores.average())
        assertTrue("YouTube Music underrepresented provider should score higher on average than dominant JioSaavn", ytmScores.average() > saavnScores.average())
    }

    @Test
    fun fix3_qualitySignal_boostsSongsWithKnownDuration() {
        val withDuration = createSampleTrack(id = "q1").copy(durationSeconds = 215)
        val zeroDuration = createSampleTrack(id = "q2").copy(durationSeconds = 0)

        val scoresWithDuration = (1..20).map { engine.scoreCandidate(withDuration, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList()) }
        val scoresZeroDuration = (1..20).map { engine.scoreCandidate(zeroDuration, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList()) }

        assertTrue("Tracks with known duration should score higher on average than zero-duration tracks", scoresWithDuration.average() > scoresZeroDuration.average())
    }

    @Test
    fun fix4_gradientNovelty_fadesGraduallyAcrossInteractionTiers() {
        val unseen = createSampleTrack(id = "n0", artist = "Unseen Artist")

        val prefsWithProfiles = FakeUserPreferencesProvider(
            savedArtistAffinities = mapOf(
                "Artist 1" to ArtistAffinity(artistName = "Artist 1", likeCount = 1, dislikeCount = 0),
                "Artist 3" to ArtistAffinity(artistName = "Artist 3", likeCount = 2, dislikeCount = 1),
                "Artist 6" to ArtistAffinity(artistName = "Artist 6", likeCount = 4, dislikeCount = 2),
                "Artist 10" to ArtistAffinity(artistName = "Artist 10", likeCount = 7, dislikeCount = 3)
            )
        )
        val customEngine = RecommendationEngine(prefsWithProfiles)

        val t0 = unseen
        val t1 = createSampleTrack(id = "n1", artist = "Artist 1")
        val t3 = createSampleTrack(id = "n3", artist = "Artist 3")
        val t6 = createSampleTrack(id = "n6", artist = "Artist 6")
        val t10 = createSampleTrack(id = "n10", artist = "Artist 10")

        fun avgScore(track: Track): Double = (1..50).map {
            customEngine.scoreCandidate(track, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        }.average()

        val s0 = avgScore(t0)
        val s1 = avgScore(t1)
        val s3 = avgScore(t3)
        val s6 = avgScore(t6)
        val s10 = avgScore(t10)

        assertTrue("Novelty should fade strictly monotonically: s0 > s1", s0 > s1)
        assertTrue("Novelty should fade strictly monotonically: s1 > s3", s1 > s3)
        assertTrue("Novelty should fade strictly monotonically: s3 > s6", s3 > s6)
        assertTrue("Novelty should fade strictly monotonically: s6 > s10", s6 > s10)
    }

    @Test
    fun fix5_rebalancedLearningDeltas_progressesAcrossGenreTiers() {
        val lowAffinity = mutableMapOf(Genre.INDIE to 40)
        val midAffinity = mutableMapOf(Genre.INDIE to 65)
        val highAffinity = mutableMapOf(Genre.INDIE to 85)

        val track = createSampleTrack(genre = Genre.INDIE)

        // Like: <60 -> +5, >=60 -> +3, >=80 -> +1
        engine.onTrackInteraction(track, SwipeDirection.LIKE, lowAffinity)
        assertEquals(45, lowAffinity[Genre.INDIE])

        engine.onTrackInteraction(track, SwipeDirection.LIKE, midAffinity)
        assertEquals(68, midAffinity[Genre.INDIE])

        engine.onTrackInteraction(track, SwipeDirection.LIKE, highAffinity)
        assertEquals(86, highAffinity[Genre.INDIE])

        // Bookmark: <60 -> +3, >=60 -> +2, >=80 -> +1
        val lowB = mutableMapOf(Genre.INDIE to 40)
        val midB = mutableMapOf(Genre.INDIE to 65)
        val highB = mutableMapOf(Genre.INDIE to 85)

        engine.onTrackInteraction(track, SwipeDirection.BOOKMARK_INAPP, lowB)
        assertEquals(43, lowB[Genre.INDIE])

        engine.onTrackInteraction(track, SwipeDirection.BOOKMARK_INAPP, midB)
        assertEquals(67, midB[Genre.INDIE])

        engine.onTrackInteraction(track, SwipeDirection.BOOKMARK_INAPP, highB)
        assertEquals(86, highB[Genre.INDIE])

        // Dislike: -3
        val dislikeMap = mutableMapOf(Genre.INDIE to 50)
        engine.onTrackInteraction(track, SwipeDirection.DISLIKE, dislikeMap)
        assertEquals(47, dislikeMap[Genre.INDIE])
    }

    @Test
    fun fix6_passiveGenreDecay_nudgesInactiveGenresTowardNeutral() {
        val now = System.currentTimeMillis()
        val fourDaysAgo = now - (4 * 24 * 60 * 60 * 1000L)
        val oneDayAgo = now - (1 * 24 * 60 * 60 * 1000L)

        val affinityMap = mutableMapOf(
            Genre.BOLLYWOOD to 75,
            Genre.HIPHOP to 25,
            Genre.DANCE to 40,
            Genre.INDIE to 80
        )
        val history = mapOf(
            "b1" to HistoryRecord(trackId = "b1", action = SwipeDirection.LIKE, timestamp = fourDaysAgo, genre = Genre.BOLLYWOOD),
            "h1" to HistoryRecord(trackId = "h1", action = SwipeDirection.DISLIKE, timestamp = fourDaysAgo, genre = Genre.HIPHOP),
            "d1" to HistoryRecord(trackId = "d1", action = SwipeDirection.SKIP_NEUTRAL, timestamp = fourDaysAgo, genre = Genre.DANCE),
            "i1" to HistoryRecord(trackId = "i1", action = SwipeDirection.LIKE, timestamp = oneDayAgo, genre = Genre.INDIE)
        )

        engine.applyPassiveDecay(affinityMap, history)

        assertEquals("Inactive high genre (75) nudges down to 74", 74, affinityMap[Genre.BOLLYWOOD])
        assertEquals("Inactive low genre (25) nudges up to 26", 26, affinityMap[Genre.HIPHOP])
        assertEquals("Neutral genre (40) remains unchanged at 40", 40, affinityMap[Genre.DANCE])
        assertEquals("Recent active genre (1d old) does not decay", 80, affinityMap[Genre.INDIE])
    }

    @Test
    fun fix7_scoreJitter_boundedWithinThreePercent() {
        val track = createSampleTrack(id = "jitter_test")
        val scores = (1..100).map {
            engine.scoreCandidate(track, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        }
        val minScore = scores.minOrNull() ?: 0.0
        val maxScore = scores.maxOrNull() ?: 0.0
        val delta = maxScore - minScore

        assertTrue("Score jitter must be bounded within +/-0.03 (max spread <= 0.065), actual delta: $delta", delta <= 0.065)
    }

    @Test
    fun fix8_saturationPenaltyRemovedFromScoring_buildDeckEnforcesArtistCap() {
        val track1 = createSampleTrack(id = "sp1", artist = "Arijit Singh")
        val track2 = createSampleTrack(id = "sp2", artist = "Arijit Singh")

        val score1 = engine.scoreCandidate(track1, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        val score2 = engine.scoreCandidate(track2, emptyMap(), setOf("Hindi"), defaultGenreMap, listOf("Arijit Singh"))

        assertTrue("Scores must not drop by 0.70/2.50 due to saturation penalty", kotlin.math.abs(score1 - score2) < 0.08)

        val candidates = (1..10).map { i ->
            createSampleTrack(id = "rep_$i", title = "Song $i", artist = "Arijit Singh")
        }
        val deck = engine.buildDeck(
            candidates = candidates,
            history = emptyMap(),
            selectedLanguages = setOf("Hindi"),
            genreAffinityMap = defaultGenreMap,
            targetSize = 10
        )
        val arijitCount = deck.count { it.artist == "Arijit Singh" }
        assertTrue("buildDeck must cap artist representation to at most 2", arijitCount <= 2)
    }

    @Test
    fun ytmStreamUserAgent_isOculusVrUserAgent() {
        val ua = YouTubeMusicProvider.YTM_STREAM_USER_AGENT
        assertTrue("YTM stream User-Agent must be non-blank", ua.isNotBlank())
        assertTrue("YTM stream User-Agent must specify Android VR client", ua.contains("com.google.android.apps.youtube.vr.oculus"))
    }

    @Test
    fun filterTrending_blocksSpedUpAndSlowedReverb() {
        val trendingPrefs = FakeUserPreferencesProvider(filterTrending = true)
        val trendingEngine = RecommendationEngine(trendingPrefs)

        val regularTrack = createSampleTrack(id = "reg_1", title = "Tum Hi Ho", artist = "Arijit Singh")
        val spedUpTrack = createSampleTrack(id = "trend_1", title = "Tum Hi Ho (Sped Up)", artist = "Arijit Singh")
        val slowedReverbTrack = createSampleTrack(id = "trend_2", title = "Tum Hi Ho - Slowed & Reverb", artist = "Arijit Singh")
        val nightcoreTrack = createSampleTrack(id = "trend_3", title = "Tum Hi Ho (Nightcore Mix)", artist = "Arijit Singh")
        val bassBoostedTrack = createSampleTrack(id = "trend_4", title = "Tum Hi Ho [Bass Boosted]", artist = "Arijit Singh")

        val regScore = trendingEngine.scoreCandidate(regularTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        val spedUpScore = trendingEngine.scoreCandidate(spedUpTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        val slowedScore = trendingEngine.scoreCandidate(slowedReverbTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        val nightcoreScore = trendingEngine.scoreCandidate(nightcoreTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        val bassScore = trendingEngine.scoreCandidate(bassBoostedTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())

        assertTrue("Regular song should be accepted", regScore > 0.0)
        assertEquals("Sped up version must be blocked (-9999.0)", -9999.0, spedUpScore, 0.001)
        assertEquals("Slowed & reverb must be blocked (-9999.0)", -9999.0, slowedScore, 0.001)
        assertEquals("Nightcore must be blocked (-9999.0)", -9999.0, nightcoreScore, 0.001)
        assertEquals("Bass boosted must be blocked (-9999.0)", -9999.0, bassScore, 0.001)

        // When trending filter is disabled, they should be accepted
        val normalEngine = RecommendationEngine(FakeUserPreferencesProvider(filterTrending = false))
        val unblockedScore = normalEngine.scoreCandidate(spedUpTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        assertTrue("When trending filter is false, track is scored normally", unblockedScore > 0.0)
    }

    @Test
    fun blockedKeywords_blocksMatchingSongs() {
        val keywordPrefs = FakeUserPreferencesProvider(blockedKeywords = setOf("lofi", "remake"))
        val keywordEngine = RecommendationEngine(keywordPrefs)

        val cleanTrack = createSampleTrack(id = "k_1", title = "Kesariya", artist = "Pritam")
        val lofiTrack = createSampleTrack(id = "k_2", title = "Kesariya (Lofi Flip)", artist = "Pritam")
        val remakeTrack = createSampleTrack(id = "k_3", title = "Tip Tip Barsa Paani", artist = "Remake Queen")

        val cleanScore = keywordEngine.scoreCandidate(cleanTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        val lofiScore = keywordEngine.scoreCandidate(lofiTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())
        val remakeScore = keywordEngine.scoreCandidate(remakeTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList())

        assertTrue("Clean track without blacklisted keywords should be scored", cleanScore > 0.0)
        assertEquals("Track with blacklisted keyword 'lofi' must be rejected (-9999.0)", -9999.0, lofiScore, 0.001)
        assertEquals("Track with blacklisted keyword 'remake' in artist must be rejected (-9999.0)", -9999.0, remakeScore, 0.001)
    }

    @Test
    fun platformShareUrl_resolvesCorrectPlatformUrls() {
        val ytmTrack = createSampleTrack(id = "yt_abc123", provider = MusicProvider.YOUTUBE_MUSIC)
        val itunesTrack = createSampleTrack(id = "it_555", title = "Shape of You", artist = "Ed Sheeran", provider = MusicProvider.ITUNES)
        val jioTrack = createSampleTrack(id = "jio_999", title = "Chaleya", artist = "Arijit Singh", provider = MusicProvider.JIOSAAVN)

        assertEquals("https://music.youtube.com/watch?v=abc123", ytmTrack.platformShareUrl())
        assertTrue(itunesTrack.platformShareUrl().startsWith("https://music.apple.com/search?term="))
        assertTrue(jioTrack.platformShareUrl().startsWith("https://www.jiosaavn.com/song/"))
    }

    @Test
    fun tasteProfile_computeGenreStats_accuratelyComputesMultiGenrePercentagesAndOrder() {
        val now = System.currentTimeMillis()
        val history = listOf(
            HistoryRecord("p1", SwipeDirection.LIKE, now, MusicProvider.JIOSAAVN, "Lover", "Diljit Dosanjh", Genre.PUNJABI),
            HistoryRecord("p2", SwipeDirection.LIKE, now, MusicProvider.JIOSAAVN, "Kinni Kinni", "Diljit Dosanjh", Genre.PUNJABI),
            HistoryRecord("p3", SwipeDirection.BOOKMARK_INAPP, now, MusicProvider.JIOSAAVN, "Softly", "Karan Aujla", Genre.PUNJABI),
            HistoryRecord("b1", SwipeDirection.LIKE, now, MusicProvider.JIOSAAVN, "Kesariya", "Arijit Singh", Genre.BOLLYWOOD),
            HistoryRecord("a1", SwipeDirection.BOOKMARK_INAPP, now, MusicProvider.JIOSAAVN, "Kun Faya Kun", "A.R. Rahman", Genre.ACOUSTIC),
            HistoryRecord("d1", SwipeDirection.DISLIKE, now, MusicProvider.JIOSAAVN, "Random Track", "Artist X", Genre.DANCE)
        )
        val affinityMap = mapOf(
            Genre.PUNJABI to 80,
            Genre.BOLLYWOOD to 65,
            Genre.ACOUSTIC to 60,
            Genre.DANCE to 30
        )

        val stats = TasteProfileCalculator.computeGenreStats(history, affinityMap)

        // 3 Punjabi affirmative, 1 Bollywood, 1 Acoustic = 5 total affirmative
        assertEquals(4, stats.size)
        assertEquals(Genre.PUNJABI, stats[0].genre)
        assertEquals(3, stats[0].affirmativeCount)
        assertEquals(60.0f, stats[0].percentage, 0.1f) // 3 / 5 = 60%
        assertEquals(80, stats[0].affinityScore)

        // Bollywood: 1 / 5 = 20%
        val bollyStat = stats.first { it.genre == Genre.BOLLYWOOD }
        assertEquals(1, bollyStat.affirmativeCount)
        assertEquals(20.0f, bollyStat.percentage, 0.1f)

        // Acoustic: 1 / 5 = 20%
        val acousticStat = stats.first { it.genre == Genre.ACOUSTIC }
        assertEquals(1, acousticStat.affirmativeCount)
        assertEquals(20.0f, acousticStat.percentage, 0.1f)

        // Dance has 0 affirmative, but 1 interaction
        val danceStat = stats.first { it.genre == Genre.DANCE }
        assertEquals(0, danceStat.affirmativeCount)
        assertEquals(1, danceStat.totalInteractions)
    }

    @Test
    fun tasteProfile_computeTopArtists_ranksByAffirmations() {
        val now = System.currentTimeMillis()
        val history = listOf(
            HistoryRecord("h1", SwipeDirection.LIKE, now, MusicProvider.JIOSAAVN, "Song 1", "Diljit Dosanjh", Genre.PUNJABI),
            HistoryRecord("h2", SwipeDirection.LIKE, now, MusicProvider.JIOSAAVN, "Song 2", "Diljit Dosanjh", Genre.PUNJABI),
            HistoryRecord("h3", SwipeDirection.BOOKMARK_INAPP, now, MusicProvider.JIOSAAVN, "Song 3", "Diljit Dosanjh", Genre.PUNJABI),
            HistoryRecord("h4", SwipeDirection.LIKE, now, MusicProvider.JIOSAAVN, "Song 4", "Arijit Singh", Genre.BOLLYWOOD),
            HistoryRecord("h5", SwipeDirection.LIKE, now, MusicProvider.JIOSAAVN, "Song 5", "Arijit Singh", Genre.BOLLYWOOD),
            HistoryRecord("h6", SwipeDirection.LIKE, now, MusicProvider.JIOSAAVN, "Song 6", "Karan Aujla", Genre.PUNJABI)
        )
        val saved = listOf(
            createSampleTrack(id = "s1", artist = "Diljit Dosanjh"),
            createSampleTrack(id = "s2", artist = "Arijit Singh")
        )

        val topArtists = TasteProfileCalculator.computeTopArtists(history, saved, limit = 5)

        assertEquals(3, topArtists.size)
        assertEquals("Diljit Dosanjh", topArtists[0].artistName)
        assertEquals(3, topArtists[0].likesCount)
        assertEquals("Arijit Singh", topArtists[1].artistName)
        assertEquals(2, topArtists[1].likesCount)
        assertEquals("Karan Aujla", topArtists[2].artistName)
        assertEquals(1, topArtists[2].likesCount)
    }

    @Test
    fun tasteProfile_computeActiveDays_strictlyOmitsGhostDays() {
        val now = 1731758400000L // Simulated base epoch time
        val twoDaysAgo = now - (2 * 24 * 60 * 60 * 1000L)

        val history = listOf(
            HistoryRecord("h1", SwipeDirection.LIKE, now, MusicProvider.JIOSAAVN, "Song A", "Artist A", Genre.BOLLYWOOD),
            HistoryRecord("h2", SwipeDirection.DISLIKE, now, MusicProvider.JIOSAAVN, "Song B", "Artist B", Genre.HIPHOP),
            HistoryRecord("h3", SwipeDirection.LIKE, twoDaysAgo, MusicProvider.JIOSAAVN, "Song C", "Artist C", Genre.PUNJABI)
        )

        val activeDays = TasteProfileCalculator.computeActiveDays(history, nowMillis = now)

        // Exactly 2 active days, NO ghost days for yesterday or 4 days ago
        assertEquals(2, activeDays.size)
        assertEquals("Today", activeDays[0].dateLabel)
        assertEquals(2, activeDays[0].totalSwipes)
        assertEquals(1, activeDays[0].savedCount)

        assertFalse("Ghost day for yesterday must not exist", activeDays.any { it.dateLabel == "Yesterday" })
        assertEquals(1, activeDays[1].totalSwipes)
        assertEquals(1, activeDays[1].savedCount)
    }

    @Test
    fun tasteProfile_computeTasteProfile_integratesAllMetricsAndDampensProgression() {
        val now = System.currentTimeMillis()
        val emptyProfile = TasteProfileCalculator.computeTasteProfile(
            historyRecords = emptyList(),
            savedTracks = emptyList(),
            totalSwipesCount = 0,
            affinityMap = emptyMap()
        )
        assertEquals(0, emptyProfile.totalSongsExplored)
        assertEquals(0, emptyProfile.totalSongsSaved)
        assertEquals(0, emptyProfile.discoveryRatePercentage)
        assertTrue(emptyProfile.topGenres.isEmpty())
        assertTrue(emptyProfile.topArtists.isEmpty())
        assertTrue(emptyProfile.activeDays.isEmpty())

        val history = listOf(
            HistoryRecord("h1", SwipeDirection.LIKE, now, MusicProvider.JIOSAAVN, "Song 1", "Artist 1", Genre.PUNJABI),
            HistoryRecord("h2", SwipeDirection.BOOKMARK_INAPP, now, MusicProvider.JIOSAAVN, "Song 2", "Artist 1", Genre.PUNJABI),
            HistoryRecord("h3", SwipeDirection.DISLIKE, now, MusicProvider.JIOSAAVN, "Song 3", "Artist 2", Genre.BOLLYWOOD)
        )
        val saved = listOf(
            createSampleTrack(id = "s1", artist = "Artist 1", genre = Genre.PUNJABI),
            createSampleTrack(id = "s2", artist = "Artist 1", genre = Genre.PUNJABI)
        )

        val profile = TasteProfileCalculator.computeTasteProfile(
            historyRecords = history,
            savedTracks = saved,
            totalSwipesCount = 3,
            affinityMap = mapOf(Genre.PUNJABI to 80, Genre.BOLLYWOOD to 45),
            selectedGenres = setOf(Genre.PUNJABI, Genre.BOLLYWOOD)
        )

        assertEquals(3, profile.totalSongsExplored)
        assertEquals(2, profile.totalSongsSaved)
        assertEquals(66, profile.discoveryRatePercentage) // 2 / 3 = 66%
        assertTrue(profile.topGenres.isNotEmpty())
        assertEquals(Genre.PUNJABI, profile.topGenres[0].genre)
        assertTrue(profile.topArtists.isNotEmpty())
        assertEquals("Artist 1", profile.topArtists[0].artistName)

        // Trajectories should contain valid bounded scores (10 to 95)
        assertTrue(profile.trajectories.isNotEmpty())
        for (traj in profile.trajectories) {
            for (pt in traj.points) {
                assertTrue(pt.score in 10..95)
            }
        }
    }

    @Test
    fun wordBoundaryVersionFilters_preserveNormalWordsLikeAliveDiscoverMixtape() {
        val strictPrefs = FakeUserPreferencesProvider(
            filterRemix = true,
            filterAcoustic = true,
            filterDiffVers = true,
            filterTrending = true
        )
        val strictEngine = RecommendationEngine(strictPrefs)

        val safeAlive = createSampleTrack(id = "s_alive", title = "Alive", artist = "Krewella")
        val safeDiscover = createSampleTrack(id = "s_disc", title = "Discover Me", artist = "Arijit Singh")
        val safeMixtape = createSampleTrack(id = "s_mixtape", title = "Sunset Mixtape", artist = "Prateek Kuhad")
        val remixTrack = createSampleTrack(id = "b_remix", title = "Kesariya (Club Mix)", artist = "Arijit Singh")
        val acousticTrack = createSampleTrack(id = "b_ac", title = "Tum Hi Ho - Acoustic", artist = "Arijit Singh")
        val liveTrack = createSampleTrack(id = "b_live", title = "Channa Mereya (Live)", artist = "Arijit Singh")

        assertTrue(strictEngine.scoreCandidate(safeAlive, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList()) > 0.0)
        assertTrue(strictEngine.scoreCandidate(safeDiscover, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList()) > 0.0)
        assertTrue(strictEngine.scoreCandidate(safeMixtape, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList()) > 0.0)

        assertEquals(-9999.0, strictEngine.scoreCandidate(remixTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList()), 0.001)
        assertEquals(-9999.0, strictEngine.scoreCandidate(acousticTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList()), 0.001)
        assertEquals(-9999.0, strictEngine.scoreCandidate(liveTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList()), 0.001)
    }

    @Test
    fun buildDeckFallback_respectsFiltersAndBlockedArtists() {
        val prefs = FakeUserPreferencesProvider(
            blockedArtists = setOf("Blocked Artist"),
            filterRemix = true
        )
        val filteredEngine = RecommendationEngine(prefs)

        val candidates = listOf(
            createSampleTrack(id = "b1", title = "Blocked Song", artist = "Blocked Artist"),
            createSampleTrack(id = "b2", title = "Track Remix", artist = "Good Artist"),
            createSampleTrack(id = "ok1", title = "Clean Song", artist = "Arijit Singh")
        )

        val deck = filteredEngine.buildDeck(
            candidates = candidates,
            history = emptyMap(),
            selectedLanguages = setOf("Hindi"),
            genreAffinityMap = defaultGenreMap,
            targetSize = 10
        )

        assertEquals(1, deck.size)
        assertEquals("ok1", deck.first().id)
    }

    @Test
    fun buildDeck_caseInsensitiveArtistCap_andShortArtistNonCollision() {
        val lilNasTrack = splitArtistNames("Lil Nas X", "Old Town Road")
        assertEquals(listOf("Lil Nas X"), lilNasTrack)

        val collabTrack = splitArtistNames("Alan Walker x Ava Max", "Alone, Pt. II")
        assertEquals(listOf("Alan Walker", "Ava Max"), collabTrack)

        assertFalse(
            "Short distinct artists like IU and RM must never collapse to wildcard match",
            isSameTrack("Love", "IU", "Love", "RM")
        )
        assertTrue(
            "Same short 2-char artist must match identically",
            isSameTrack("Palette", "IU", "Palette (Acoustic)", "IU")
        )

        val mixedCaseArtists = (1..6).map { idx ->
            createSampleTrack(
                id = "mc_$idx",
                title = "Track $idx",
                artist = if (idx % 2 == 0) "arijit singh" else "Arijit Singh"
            )
        }
        val deck = engine.buildDeck(
            candidates = mixedCaseArtists,
            history = emptyMap(),
            selectedLanguages = setOf("Hindi"),
            genreAffinityMap = defaultGenreMap,
            targetSize = 6
        )
        assertTrue("Case variants of same artist must obey max cap of 2", deck.size <= 2)
    }

    @Test
    fun revertTrackInteraction_rollsBackGenreAndArtistScores() {
        val track = createSampleTrack(id = "rev1", artist = "Shreya Ghoshal", genre = Genre.BOLLYWOOD)
        val aff = mutableMapOf(Genre.BOLLYWOOD to 70)

        engine.onTrackInteraction(track, SwipeDirection.LIKE, aff)
        assertEquals(73, aff[Genre.BOLLYWOOD])
        assertTrue(fakePrefs.savedArtistAffinities.containsKey("Shreya Ghoshal"))

        engine.revertTrackInteraction(track, SwipeDirection.LIKE, aff, previousGenreScore = 70)
        assertEquals(70, aff[Genre.BOLLYWOOD])
        assertFalse(fakePrefs.savedArtistAffinities.containsKey("Shreya Ghoshal"))
    }

    @Test(expected = java.io.IOException::class)
    fun providerHttpClient_readBoundedUtf8_throwsWhenExceedingLimit() {
        val oversized = ByteArray(128) { 'a'.code.toByte() }
        com.chandyou.tunelyx.data.providers.ProviderHttpClient.readBoundedUtf8(
            stream = java.io.ByteArrayInputStream(oversized),
            maxBytes = 64
        )
    }

    @Test
    fun blockedCollabArtist_isFilteredAcrossAllCreditedArtistsAndQueryPlanner() {
        val blockedPrefs = FakeUserPreferencesProvider(blockedArtists = setOf("Arijit Singh"))
        val blockedEngine = RecommendationEngine(blockedPrefs)

        val duetTrack = createSampleTrack(
            id = "duet_1",
            title = "Subhanallah",
            artist = "Pritam, Sreerama Chandra, Arijit Singh"
        )
        val cleanTrack = createSampleTrack(
            id = "clean_1",
            title = "Ilahi",
            artist = "Pritam, Mohit Chauhan"
        )

        assertEquals(
            "Featured/collaborating blocked artist must be rejected",
            -9999.0,
            blockedEngine.scoreCandidate(duetTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList()),
            0.001
        )
        assertTrue(
            blockedEngine.scoreCandidate(cleanTrack, emptyMap(), setOf("Hindi"), defaultGenreMap, emptyList()) > 0.0
        )

        val exclusion = blockedEngine.buildDiscoveryExclusionFilter(emptyMap())
        for (page in 1..10) {
            val term = ProviderNormalizer.getDiverseQueryTerm(
                genre = Genre.BOLLYWOOD,
                lang = "Hindi",
                artistSeed = null,
                page = page,
                exclusionFilter = exclusion
            )
            assertFalse(
                "Query planner must skip blocked artist terms (got: $term)",
                term.contains("arijit singh", ignoreCase = true)
            )
        }

        val providerFiltered = ProviderNormalizer.filterTracksByExclusion(
            listOf(duetTrack, cleanTrack),
            exclusion
        )
        assertEquals(listOf("clean_1"), providerFiltered.map { it.id })
    }

    @Test
    fun ytmSelectBestPreviewAudioUrl_neverSelectsVideo_andPrefersModerateAudioBitrate() {
        val videoOnlyCandidates = listOf(
            YouTubeMusicProvider.AudioFormatCandidate(
                mimeType = "video/mp4; codecs=\"avc1.64001F\"",
                bitrate = 1_500_000,
                url = "https://cdn.example.com/video.mp4"
            )
        )
        assertEquals(
            "Must never download video formats as audio",
            null,
            YouTubeMusicProvider.selectBestPreviewAudioUrl(videoOnlyCandidates)
        )

        val multiBitrateAudio = listOf(
            YouTubeMusicProvider.AudioFormatCandidate(
                mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
                bitrate = 320_000,
                url = "http://cdn.example.com/heavy_320.m4a"
            ),
            YouTubeMusicProvider.AudioFormatCandidate(
                mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
                bitrate = 128_000,
                url = "http://cdn.example.com/preview_128.m4a"
            )
        )
        assertEquals(
            "Preview audio selection must prefer <= 160kbps HTTPS stream over heavy 320kbps",
            "https://cdn.example.com/preview_128.m4a",
            YouTubeMusicProvider.selectBestPreviewAudioUrl(multiBitrateAudio)
        )
    }

    @Test
    fun providerRateGuard_coalesceFetch_deduplicatesConcurrentIdenticalKeys() {
        runBlocking {
            val guard = com.chandyou.tunelyx.data.providers.ProviderRateGuard()
            var invocations = 0
            val gate = CompletableDeferred<Unit>()
            val results = coroutineScope {
                val d1 = async {
                    guard.coalesceFetch("shared_key") {
                        invocations++
                        gate.await()
                        com.chandyou.tunelyx.data.providers.ProviderFetchResult(
                            tracks = listOf(createSampleTrack(id = "co_1"))
                        )
                    }
                }
                val d2 = async {
                    delay(25)
                    guard.coalesceFetch("shared_key") {
                        invocations++
                        com.chandyou.tunelyx.data.providers.ProviderFetchResult(emptyList())
                    }
                }
                delay(50)
                gate.complete(Unit)
                listOf(d1.await(), d2.await())
            }
            assertEquals(1, invocations)
            assertEquals(1, results[0].tracks.size)
            assertEquals(1, results[1].tracks.size)
        }
    }

    @Test
    fun multiArtistAttribution_boostsCoArtists_andSnapshotUndoRestoresExactly() {
        val aff = defaultGenreMap.toMutableMap()
        val collabTrack = createSampleTrack(
            id = "collab_1",
            title = "Kesariya",
            artist = "Pritam, Arijit Singh",
            genre = Genre.BOLLYWOOD,
            language = "Hindi"
        )
        val snapArtists = engine.snapshotArtistsForTrack(collabTrack)
        val snapLang = engine.snapshotLanguageForTrack(collabTrack)
        val snapStyles = engine.snapshotStylesForTrack(collabTrack)

        engine.onTrackInteraction(
            collabTrack,
            SwipeDirection.LIKE,
            aff,
            ListenContext(listenedMs = 18_000L, loopCount = 1)
        )

        val pritamScore = fakePrefs.savedArtistAffinities.entries.firstOrNull { it.key.equals("pritam", ignoreCase = true) }?.value?.score ?: 0.0
        val arijitScore = fakePrefs.savedArtistAffinities.entries.firstOrNull { it.key.equals("arijit singh", ignoreCase = true) }?.value?.score ?: 0.0
        assertTrue("Primary artist should gain positive affinity", pritamScore > 0.0)
        assertTrue("Co-artist should gain positive affinity too", arijitScore > 0.0)
        assertTrue("Primary attribution (1.0x) should exceed co-artist (0.55x)", pritamScore > arijitScore)

        engine.revertTrackInteraction(
            track = collabTrack,
            direction = SwipeDirection.LIKE,
            currentAffinityMap = aff,
            previousGenreScore = defaultGenreMap[Genre.BOLLYWOOD],
            previousArtistSnapshots = snapArtists,
            previousLanguageSnapshot = snapLang,
            previousStyleSnapshots = snapStyles
        )

        assertFalse(
            "Snapshot undo must remove newly created artist affinity",
            fakePrefs.savedArtistAffinities.keys.any { it.equals("arijit singh", ignoreCase = true) }
        )
        assertEquals(defaultGenreMap[Genre.BOLLYWOOD], aff[Genre.BOLLYWOOD])
    }

    @Test
    fun likedArtistScoresClearlyAboveUnknownArtist_withoutNoveltyInversion() {
        val aff = defaultGenreMap.toMutableMap()
        val likedTrack = createSampleTrack(
            id = "liked_1",
            title = "Softly",
            artist = "Karan Aujla",
            genre = Genre.PUNJABI,
            language = "Punjabi"
        )
        repeat(3) {
            engine.onTrackInteraction(
                likedTrack.copy(id = "liked_$it"),
                SwipeDirection.LIKE,
                aff,
                ListenContext(listenedMs = 20_000L)
            )
        }

        val likedCandidate = createSampleTrack(
            id = "cand_liked",
            title = "Winning Speech",
            artist = "Karan Aujla",
            genre = Genre.PUNJABI,
            language = "Punjabi"
        )
        val unknownCandidate = createSampleTrack(
            id = "cand_unknown",
            title = "Random Debut",
            artist = "Unknown Newcomer XYZ",
            genre = Genre.PUNJABI,
            language = "Punjabi"
        )

        val likedScore = engine.scoreCandidate(
            track = likedCandidate,
            history = emptyMap(),
            selectedLanguages = setOf("Punjabi"),
            genreAffinityMap = aff,
            alreadySelectedArtists = emptyList(),
            totalSwipes = 25
        )
        val unknownScore = engine.scoreCandidate(
            track = unknownCandidate,
            history = emptyMap(),
            selectedLanguages = setOf("Punjabi"),
            genreAffinityMap = aff,
            alreadySelectedArtists = emptyList(),
            totalSwipes = 25
        )

        assertTrue(
            "Liked artist ($likedScore) must outrank unknown newcomer ($unknownScore) with same genre/language",
            likedScore > unknownScore + 0.03
        )
    }

    @Test
    fun listenContextDwell_scalesLikeGain_andLongSkipNudgesArtistFamiliarity() {
        val quickEngine = RecommendationEngine(FakeUserPreferencesProvider())
        val deepEngine = RecommendationEngine(FakeUserPreferencesProvider())
        val skipEngine = RecommendationEngine(FakeUserPreferencesProvider())
        val t = createSampleTrack(id = "dwell_1", artist = "Diljit Dosanjh", language = "Punjabi")

        quickEngine.onTrackInteraction(
            t,
            SwipeDirection.LIKE,
            defaultGenreMap.toMutableMap(),
            ListenContext(listenedMs = 1_200L)
        )
        deepEngine.onTrackInteraction(
            t,
            SwipeDirection.LIKE,
            defaultGenreMap.toMutableMap(),
            ListenContext(listenedMs = 22_000L, loopCount = 1)
        )
        val quickGain = quickEngine.getLanguageAffinitiesSnapshot()["Punjabi"] ?: 50
        val deepGain = deepEngine.getLanguageAffinitiesSnapshot()["Punjabi"] ?: 50
        assertTrue("Long deep-engaged like ($deepGain) must exceed quick swipe ($quickGain)", deepGain > quickGain)

        skipEngine.onTrackInteraction(
            t,
            SwipeDirection.SKIP_NEUTRAL,
            defaultGenreMap.toMutableMap(),
            ListenContext(listenedMs = 18_000L)
        )
        val longSkipArtist = skipEngine.snapshotArtistsForTrack(t).entries
            .firstOrNull { it.key.equals("diljit dosanjh", ignoreCase = true) }?.value?.score ?: 0.0
        assertTrue("Long >=15s skip should leave positive familiarity nudge ($longSkipArtist)", longSkipArtist > 0.0)
    }

    @Test
    fun styleAndLanguageAffinity_differentiateTracksInsideSameGenre() {
        val aff = defaultGenreMap.toMutableMap()
        repeat(3) {
            engine.onTrackInteraction(
                createSampleTrack(
                    id = "party_$it",
                    title = "Club Dance Party Beats $it",
                    artist = "DJ Artist $it",
                    genre = Genre.BOLLYWOOD,
                    language = "Hindi"
                ),
                SwipeDirection.LIKE,
                aff,
                ListenContext(listenedMs = 18_000L)
            )
        }

        val danceCandidate = createSampleTrack(
            id = "cand_dance",
            title = "Midnight Club Dance Mix",
            artist = "Fresh DJ",
            genre = Genre.BOLLYWOOD,
            language = "Hindi"
        )
        val chillCandidate = createSampleTrack(
            id = "cand_chill",
            title = "Quiet Unplugged Acoustic Guitar",
            artist = "Fresh Guitarist",
            genre = Genre.BOLLYWOOD,
            language = "Hindi"
        )

        val danceScore = engine.scoreCandidate(
            track = danceCandidate,
            history = emptyMap(),
            selectedLanguages = setOf("Hindi", "Punjabi"),
            genreAffinityMap = aff,
            alreadySelectedArtists = emptyList(),
            totalSwipes = 60,
            styleAffinityMap = engine.getStyleAffinitiesSnapshot()
        )
        val chillScore = engine.scoreCandidate(
            track = chillCandidate,
            history = emptyMap(),
            selectedLanguages = setOf("Hindi", "Punjabi"),
            genreAffinityMap = aff,
            alreadySelectedArtists = emptyList(),
            totalSwipes = 60,
            styleAffinityMap = engine.getStyleAffinitiesSnapshot()
        )
        assertTrue(
            "Inferred dance style ($danceScore) should outrank acoustic chill ($chillScore) inside same genre",
            danceScore > chillScore
        )

        val neutralTrackHindi = createSampleTrack(
            id = "lang_hi",
            title = "Morning Horizon",
            artist = "Singer A",
            genre = Genre.INDIE,
            language = "Hindi"
        )
        val neutralTrackPunjabi = neutralTrackHindi.copy(id = "lang_pa", language = "Punjabi")
        val hiScore = engine.scoreCandidate(
            neutralTrackHindi,
            emptyMap(),
            setOf("Hindi", "Punjabi"),
            aff,
            emptyList(),
            totalSwipes = 40,
            languageAffinityMap = mapOf("Hindi" to 92, "Punjabi" to 35)
        )
        val paScore = engine.scoreCandidate(
            neutralTrackPunjabi,
            emptyMap(),
            setOf("Hindi", "Punjabi"),
            aff,
            emptyList(),
            totalSwipes = 40,
            languageAffinityMap = mapOf("Hindi" to 92, "Punjabi" to 35)
        )
        assertTrue("Preferred language Hindi ($hiScore) must outrank Punjabi ($paScore)", hiScore > paScore)
    }

    @Test
    fun providerQueryPersonalization_selectsAffinityLanguages_andPreferredArtistOnSeedPage() {
        val batch = ProviderNormalizer.selectLanguageBatch(
            targetLanguages = setOf("Hindi", "Punjabi", "Tamil", "Telugu"),
            page = 1,
            maxBatchSize = 2,
            languageAffinities = mapOf("Telugu" to 95, "Tamil" to 82, "Hindi" to 40, "Punjabi" to 30)
        )
        assertEquals(2, batch.size)
        assertEquals("Top-affinity language should anchor primary slot", "Telugu", batch.first())

        val artistQuery = ProviderNormalizer.getDiverseQueryTerm(
            genre = Genre.BOLLYWOOD,
            lang = "Hindi",
            artistSeed = null,
            page = 2,
            isColdStart = false,
            preferredArtists = listOf("Shreya Ghoshal")
        )
        assertTrue("Established user page % 3 == 2 (e.g. page 2) should inject liked artist seed (got: $artistQuery)", artistQuery.contains("Shreya Ghoshal"))

        val coldStartQuery = ProviderNormalizer.getDiverseQueryTerm(
            genre = Genre.BOLLYWOOD,
            lang = "Hindi",
            artistSeed = null,
            page = 2,
            isColdStart = true,
            preferredArtists = listOf("Shreya Ghoshal")
        )
        assertFalse("Cold-start discovery must not narrow to preferred artist seed on page 2", coldStartQuery.contains("Shreya Ghoshal"))
    }
}
