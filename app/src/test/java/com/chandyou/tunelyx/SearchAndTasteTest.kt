package com.chandyou.tunelyx

import androidx.compose.ui.graphics.Color
import com.chandyou.tunelyx.data.ExternalPlayerHelper
import com.chandyou.tunelyx.data.LyricLine
import com.chandyou.tunelyx.data.LyricWord
import com.chandyou.tunelyx.data.LyricsProvider
import com.chandyou.tunelyx.data.LyricsRepository
import com.chandyou.tunelyx.data.LyricsTranslateTarget
import com.chandyou.tunelyx.data.LyricsTransliterator
import com.chandyou.tunelyx.data.MusicApiService
import com.chandyou.tunelyx.data.TasteProfileCalculator
import com.chandyou.tunelyx.data.TrackLyrics
import com.chandyou.tunelyx.data.TrackSearchService
import com.chandyou.tunelyx.data.providers.JioSaavnProvider
import com.chandyou.tunelyx.data.providers.ProviderNormalizer
import com.chandyou.tunelyx.data.providers.YouTubeMusicProvider
import com.chandyou.tunelyx.discord.DiscordPresenceCoordinator
import com.chandyou.tunelyx.discord.DiscordRpcConfig
import com.chandyou.tunelyx.discord.DiscordSecureStore
import com.chandyou.tunelyx.ui.components.BlurStrength
import com.chandyou.tunelyx.ui.components.TunelyxWindowClass
import com.chandyou.tunelyx.ui.components.computeWindowSpec
import com.chandyou.tunelyx.ui.screens.discover.isMusicOnlyLyricText
import com.chandyou.tunelyx.viewmodel.TunelyxGreetingFormatter
import java.time.LocalDate
import java.util.Base64
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.HistoryRecord
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAndTasteTest {

    private fun track(
        id: String,
        title: String,
        artist: String,
        provider: MusicProvider,
        previewUrl: String? = "https://cdn.example.com/$id.mp4",
        durationSec: Int = 200
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        genre = Genre.BOLLYWOOD,
        durationSeconds = durationSec,
        previewUrl = previewUrl,
        coverGradient = listOf(Color.Magenta, Color.Cyan),
        glowColor = Color.Magenta,
        provider = provider,
        language = "Hindi"
    )

    @Test
    fun trackSearchService_mergeCrossProviderResults_dedupsMatchesAndPrefersDirectStreams() {
        val ytmMatch = track(
            id = "ytm_k1",
            title = "Kesariya (From \"Brahmastra\")",
            artist = "Arijit Singh",
            provider = MusicProvider.YOUTUBE_MUSIC,
            previewUrl = "ytm://k1"
        )
        val itunesMatch = track(
            id = "it_k1",
            title = "Kesariya",
            artist = "Pritam & Arijit Singh",
            provider = MusicProvider.ITUNES,
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
        )
        val saavnOther = track(
            id = "jio_other",
            title = "Apna Bana Le",
            artist = "Arijit Singh",
            provider = MusicProvider.JIOSAAVN
        )

        val merged = TrackSearchService.mergeCrossProviderResults(
            query = "Kesariya",
            perProviderTracks = mapOf(
                MusicProvider.YOUTUBE_MUSIC to listOf(ytmMatch),
                MusicProvider.ITUNES to listOf(itunesMatch),
                MusicProvider.JIOSAAVN to listOf(saavnOther)
            )
        )

        assertEquals(2, merged.size)
        // Exact title match "Kesariya" ranks above secondary track "Apna Bana Le"
        val topGroup = merged.first()
        assertEquals(setOf(MusicProvider.ITUNES, MusicProvider.YOUTUBE_MUSIC), topGroup.matchedProviders)
        assertEquals(MusicProvider.ITUNES, topGroup.bestPlayableTrack().provider)
    }

    @Test
    fun tasteProfileCalculator_singleDaySessionWith10PlusSwipes_splitsProgressionCleanly() {
        val now = 1_760_000_000_000L
        val records = (0 until 12).map { idx ->
            HistoryRecord(
                trackId = "t_$idx",
                action = if (idx < 9) SwipeDirection.LIKE else SwipeDirection.DISLIKE,
                timestamp = now - (12 - idx) * 60_000L,
                genre = Genre.PUNJABI
            )
        }

        val trajectories = TasteProfileCalculator.computeTrajectories(
            historyRecords = records,
            affinityMap = mapOf(Genre.PUNJABI to 82),
            selectedGenres = setOf(Genre.PUNJABI),
            nowMillis = now
        )

        val punjabiTraj = trajectories.first { it.genre == Genre.PUNJABI }
        assertEquals(3, punjabiTraj.points.size)
        assertEquals(listOf("Start", "Mid", "Now"), punjabiTraj.points.map { it.dayLabel })
        assertTrue("Trajectory delta must reflect cumulative progression", punjabiTraj.delta > 0)
    }

    @Test
    fun musicProvider_selectableSourcesExcludesAutoAndRotatesPerPage() {
        assertFalse(MusicProvider.selectableSources.contains(MusicProvider.AUTO))
        assertEquals(
            listOf(MusicProvider.JIOSAAVN, MusicProvider.ITUNES, MusicProvider.YOUTUBE_MUSIC),
            MusicProvider.selectableSources
        )

        assertEquals(
            listOf(MusicProvider.JIOSAAVN, MusicProvider.ITUNES, MusicProvider.YOUTUBE_MUSIC),
            MusicApiService.orderedSourcesForAuto(page = 1, genre = Genre.HIPHOP, languages = setOf("English"))
        )
        assertEquals(
            listOf(MusicProvider.ITUNES, MusicProvider.YOUTUBE_MUSIC, MusicProvider.JIOSAAVN),
            MusicApiService.orderedSourcesForAuto(page = 2, genre = Genre.HIPHOP, languages = setOf("English"))
        )
        assertEquals(
            listOf(MusicProvider.YOUTUBE_MUSIC, MusicProvider.JIOSAAVN, MusicProvider.ITUNES),
            MusicApiService.orderedSourcesForAuto(page = 3, genre = Genre.HIPHOP, languages = setOf("English"))
        )
    }

    @Test
    fun lyricsRepository_parseLrcAndPlayableWindow_filtersTo30SecondPreview() {
        val sampleLrc = """
            [00:04.20] First opening line
            [00:18.500] Chorus hook in preview
            [00:31.20] Post-preview verse line
            [01:05.00] Later bridge line
        """.trimIndent()

        val parsed = LyricsRepository.parseLrc(sampleLrc)
        assertEquals(4, parsed.size)
        assertEquals(4_200L, parsed[0].timestampMs)
        assertEquals(18_500L, parsed[1].timestampMs)

        val lyrics = TrackLyrics(
            trackId = "t1",
            lines = parsed,
            isSynced = true,
            source = "LRCLIB"
        )
        val playable = lyrics.playableWindowLines(trackDurationSeconds = 210, windowEndMs = 30_000L)
        assertEquals(2, playable.size)
        assertEquals("First opening line", playable[0].text)
        assertEquals("Chorus hook in preview", playable[1].text)

        assertEquals(-1, lyrics.activeLineIndex(2_000L, playable))
        assertEquals(0, lyrics.activeLineIndex(5_000L, playable))
        assertEquals(1, lyrics.activeLineIndex(22_000L, playable))
    }

    @Test
    fun youTubeMusicProvider_streamUserAgent_isFullClientAgent() {
        assertTrue(YouTubeMusicProvider.YTM_STREAM_USER_AGENT.contains("(Linux; U; Android"))
        assertEquals(
            YouTubeMusicProvider.YTM_STREAM_USER_AGENT,
            YouTubeMusicProvider.userAgentForStreamUrl("https://unknown.googlevideo.com/videoplayback")
        )
    }

    @Test
    fun lyricsRepository_scoreCandidateAndPlayableWindow_matchStrictlyAndHandleItunesOffsets() {
        val target = track(
            id = "jio_1",
            title = "Kesariya",
            artist = "Arijit Singh",
            provider = MusicProvider.JIOSAAVN,
            durationSec = 268
        )
        assertTrue(
            LyricsRepository.scoreCandidateMatch(
                track = target,
                cleanTitle = "Kesariya",
                targetArtists = listOf("Arijit Singh"),
                candTrackRaw = "Kesariya",
                candArtistRaw = "Pritam, Arijit Singh",
                candDuration = 268
            ) >= 80
        )
        assertTrue(
            LyricsRepository.scoreCandidateMatch(
                track = target,
                cleanTitle = "Kesariya",
                targetArtists = listOf("Arijit Singh"),
                candTrackRaw = "Kesariya (Slowed + Reverb)",
                candArtistRaw = "Arijit Singh",
                candDuration = 300
            ) < 0
        )
        assertTrue(
            LyricsRepository.scoreCandidateMatch(
                track = target,
                cleanTitle = "Kesariya",
                targetArtists = listOf("Arijit Singh"),
                candTrackRaw = "Kesariya",
                candArtistRaw = "Arijit Singh",
                candDuration = 420
            ) < 0
        )

        val lrcLines = LyricsRepository.parseLrc(
            """
            [00:05.00] Intro line
            [00:45.00] Chorus hook line
            """.trimIndent()
        )
        val itunesLyrics = TrackLyrics("it_1", lrcLines, isSynced = true, source = "LRCLIB")
        val itunesPlayable = itunesLyrics.playableWindowLines(220, 30_000L, MusicProvider.ITUNES)
        assertEquals(2, itunesPlayable.size)

        val saavnPlayable = itunesLyrics.playableWindowLines(220, 30_000L, MusicProvider.JIOSAAVN)
        assertEquals(1, saavnPlayable.size)
        assertEquals("Intro line", saavnPlayable.first().text)
    }

    @Test
    fun providerFiltering_rejectsMashupsAiSpamLowPlayCountAndRecentSaavnUploads() {
        assertTrue(ProviderNormalizer.isLowQualityOrMixTrack("Kesariya x Shayad", "Arijit Singh", durationSec = 210))
        assertTrue(ProviderNormalizer.isLowQualityOrMixTrack("Midnight Drive (Slowed + Reverb)", "Unknown", durationSec = 190))
        assertTrue(ProviderNormalizer.isLowQualityOrMixTrack("Party AI Cover (Suno)", "Bot", durationSec = 180))
        assertTrue(YouTubeMusicProvider.isCompilationOrMixTrack("Song A x Song B Mashup", "DJ", durationSec = 210))
        assertFalse(YouTubeMusicProvider.isCompilationOrMixTrack("Kesariya", "Arijit Singh", durationSec = 268))

        val today = LocalDate.of(2026, 11, 29)
        assertFalse(
            JioSaavnProvider.isEligibleDiscoveryTrack(
                title = "Random Track",
                artist = "Unknown",
                album = "Single",
                durationSec = 180,
                playCount = 1200L,
                releaseDateStr = "2024-06-01",
                today = today
            )
        )
        assertFalse(
            JioSaavnProvider.isEligibleDiscoveryTrack(
                title = "Fresh AI Single",
                artist = "New Bot",
                album = "Single",
                durationSec = 180,
                playCount = 40_000L,
                releaseDateStr = "2026-11-27",
                today = today
            )
        )
        assertTrue(
            JioSaavnProvider.isEligibleDiscoveryTrack(
                title = "Apna Bana Le",
                artist = "Arijit Singh",
                album = "Bhediya",
                durationSec = 260,
                playCount = 1_500_000L,
                releaseDateStr = "2022-11-05",
                today = today
            )
        )
    }

    @Test
    fun genreSupportedForLanguages_filtersRegionalAndEnglishGenresAccurately() {
        val englishOnly = Genre.supportedForLanguages(setOf("English"))
        assertFalse(englishOnly.contains(Genre.BOLLYWOOD))
        assertFalse(englishOnly.contains(Genre.PUNJABI))
        assertFalse(englishOnly.contains(Genre.HARYANVI))
        assertFalse(englishOnly.contains(Genre.RETRO))
        assertTrue(englishOnly.contains(Genre.ENGLISH_POP))
        assertTrue(englishOnly.contains(Genre.ROCK))
        assertTrue(englishOnly.contains(Genre.RNB))
        assertTrue(englishOnly.contains(Genre.HIPHOP))
        assertTrue(englishOnly.contains(Genre.INDIE))

        val punjabiHaryanvi = Genre.supportedForLanguages(setOf("Punjabi", "Haryanvi"))
        assertTrue(punjabiHaryanvi.contains(Genre.PUNJABI))
        assertTrue(punjabiHaryanvi.contains(Genre.HARYANVI))
        assertTrue(punjabiHaryanvi.contains(Genre.DESI_FOLK))
        assertFalse(punjabiHaryanvi.contains(Genre.BOLLYWOOD))
        assertFalse(punjabiHaryanvi.contains(Genre.RETRO))

        val hindiAndEnglish = Genre.supportedForLanguages(setOf("Hindi", "English"))
        assertTrue(hindiAndEnglish.contains(Genre.BOLLYWOOD))
        assertTrue(hindiAndEnglish.contains(Genre.PUNJABI))
        assertTrue(hindiAndEnglish.contains(Genre.RETRO))
        assertTrue(hindiAndEnglish.contains(Genre.ENGLISH_POP))
        assertTrue(hindiAndEnglish.contains(Genre.ROCK))
        assertTrue(hindiAndEnglish.contains(Genre.RNB))
    }

    @Test
    fun tasteProfileCalculator_computeTasteProfile_populatesActivityBreakdownCounts() {
        val now = 1_760_000_000_000L
        val records = listOf(
            HistoryRecord("t1", SwipeDirection.LIKE, now - 5_000L, genre = Genre.HIPHOP),
            HistoryRecord("t2", SwipeDirection.LIKE, now - 4_000L, genre = Genre.HIPHOP),
            HistoryRecord("t3", SwipeDirection.BOOKMARK_INAPP, now - 3_000L, genre = Genre.INDIE),
            HistoryRecord("t4", SwipeDirection.SKIP_NEUTRAL, now - 2_000L, genre = Genre.DANCE),
            HistoryRecord("t5", SwipeDirection.DISLIKE, now - 1_000L, genre = Genre.RETRO)
        )
        val profile = TasteProfileCalculator.computeTasteProfile(
            historyRecords = records,
            savedTracks = listOf(track("t1", "Song 1", "Artist 1", MusicProvider.ITUNES)),
            totalSwipesCount = 5,
            affinityMap = Genre.entries.associateWith { 50 },
            nowMillis = now
        )
        assertEquals(5, profile.activityBreakdown.exploredCount)
        assertEquals(2, profile.activityBreakdown.likedCount)
        assertEquals(1, profile.activityBreakdown.bookmarkedCount)
        assertEquals(1, profile.activityBreakdown.skippedCount)
        assertEquals(1, profile.activityBreakdown.dislikedCount)
    }

    @Test
    fun discordPresenceCoordinatorAndSecureStore_enforceValidationAndRateLimits() {
        assertFalse(DiscordSecureStore.isValidTokenFormat("short"))
        assertFalse(DiscordSecureStore.isValidTokenFormat("has spaces in it.token.value"))
        assertTrue(DiscordSecureStore.isValidTokenFormat("MTIzNDU2Nzg5MDEyMzQ1Njc4.GhIjKl.AbCdEfGhIjKlMnOpQrStUvWxYz"))

        val playingTrack = track("tr1", "Kesariya", "Arijit Singh", MusicProvider.JIOSAAVN)
        val enabledCfg = DiscordRpcConfig(
            enabled = true,
            showPlayingSong = true,
            showScrollingStatus = true,
            scrollingText = "Browsing Discover",
            presenceStatus = "dnd"
        )
        val sessionStart = 1_700_000_000_000L
        val songPayload = DiscordPresenceCoordinator.buildPayload(
            track = playingTrack,
            isPlaying = true,
            config = enabledCfg,
            sessionStartEpochMs = sessionStart
        )
        assertEquals("dnd", songPayload.status)
        assertEquals(2, songPayload.activityType)
        assertEquals("Kesariya", songPayload.details)
        assertEquals("by Arijit Singh", songPayload.state)
        assertEquals(sessionStart, songPayload.timestampStartEpochMs)

        val nextTrack = track("tr2", "Tum Hi Ho", "Arijit Singh", MusicProvider.JIOSAAVN)
        val nextSongPayload = DiscordPresenceCoordinator.buildPayload(
            track = nextTrack,
            isPlaying = true,
            config = enabledCfg,
            sessionStartEpochMs = sessionStart
        )
        assertEquals(sessionStart, nextSongPayload.timestampStartEpochMs)

        val scrollingPayload = DiscordPresenceCoordinator.buildPayload(
            track = playingTrack,
            isPlaying = false,
            config = enabledCfg,
            sessionStartEpochMs = sessionStart
        )
        assertEquals(2, scrollingPayload.activityType)
        assertEquals("Browsing Discover", scrollingPayload.details)
        assertEquals(sessionStart, scrollingPayload.timestampStartEpochMs)

        val fallbackPayload = DiscordPresenceCoordinator.buildPayload(
            track = playingTrack,
            isPlaying = false,
            config = enabledCfg.copy(showScrollingStatus = false),
            sessionStartEpochMs = sessionStart
        )
        assertEquals("Discovering tracks", fallbackPayload.details)
        assertEquals(null, fallbackPayload.state)
        assertEquals(sessionStart, fallbackPayload.timestampStartEpochMs)

        val watchingCoverCfg = enabledCfg.copy(
            activityType = 3,
            showCover = true,
            applicationId = "123456789012345678"
        )
        val watchingWithCover = DiscordPresenceCoordinator.buildPayload(
            track = playingTrack,
            isPlaying = true,
            config = watchingCoverCfg,
            resolvedCoverAsset = "mp:external/hash/https/cdn.example.com/art.jpg"
        )
        assertEquals(3, watchingWithCover.activityType)
        assertEquals("Watching", DiscordPresenceCoordinator.activityVerbLabel(3))
        assertEquals("mp:external/hash/https/cdn.example.com/art.jpg", watchingWithCover.largeImage)
        assertEquals("123456789012345678", watchingWithCover.applicationId)

        val hiddenCover = DiscordPresenceCoordinator.buildPayload(
            track = playingTrack,
            isPlaying = true,
            config = watchingCoverCfg.copy(showCover = false),
            resolvedCoverAsset = "mp:external/hash/https/cdn.example.com/art.jpg"
        )
        assertEquals(null, hiddenCover.largeImage)

        // Duplicate suppressed
        assertFalse(
            DiscordPresenceCoordinator.shouldSendPresenceUpdate(
                lastSent = songPayload,
                next = songPayload,
                lastSentElapsedMs = 10_000L,
                nowElapsedMs = 20_000L
            )
        )
        // Too-frequent update throttled inside 4000ms window
        assertFalse(
            DiscordPresenceCoordinator.shouldSendPresenceUpdate(
                lastSent = songPayload,
                next = scrollingPayload,
                lastSentElapsedMs = 10_000L,
                nowElapsedMs = 12_500L
            )
        )
        // Update allowed after interval
        assertTrue(
            DiscordPresenceCoordinator.shouldSendPresenceUpdate(
                lastSent = songPayload,
                next = scrollingPayload,
                lastSentElapsedMs = 10_000L,
                nowElapsedMs = 15_000L
            )
        )
    }

    @Test
    fun tasteProfileCalculator_computeDailyActivityLast7Days_returnsSevenChronologicalDays() {
        val now = 1_760_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L
        val records = listOf(
            HistoryRecord("a", SwipeDirection.LIKE, now - 2 * dayMs, genre = Genre.BOLLYWOOD),
            HistoryRecord("b", SwipeDirection.DISLIKE, now - 2 * dayMs, genre = Genre.BOLLYWOOD),
            HistoryRecord("c", SwipeDirection.SKIP_NEUTRAL, now - 1 * dayMs, genre = Genre.HIPHOP),
            HistoryRecord("d", SwipeDirection.BOOKMARK_INAPP, now, genre = Genre.INDIE),
            HistoryRecord("e", SwipeDirection.LIKE, now, genre = Genre.INDIE)
        )

        val sevenDays = TasteProfileCalculator.computeDailyActivityLast7Days(records, nowMillis = now)
        assertEquals(7, sevenDays.size)
        assertEquals("Today", sevenDays.last().dayLabel)
        assertEquals(1, sevenDays.last().likedCount)
        assertEquals(1, sevenDays.last().savedCount)
        assertEquals(1, sevenDays[5].skippedCount)
        assertEquals(1, sevenDays[4].likedCount)
        assertEquals(1, sevenDays[4].dislikedCount)
    }

    @Test
    fun tunelyxGreetingFormatter_avoidsGoodNightAndIncludesUserName() {
        assertEquals("Good morning, Chand", TunelyxGreetingFormatter.formatBootGreeting(9, "Chand"))
        assertEquals("Good afternoon, Chand", TunelyxGreetingFormatter.formatBootGreeting(14, "Chand"))
        assertEquals("Good evening, Chand", TunelyxGreetingFormatter.formatBootGreeting(19, "Chand"))
        assertEquals("Welcome back, Chand", TunelyxGreetingFormatter.formatBootGreeting(22, "Chand"))
        assertEquals("Hey, Chand", TunelyxGreetingFormatter.formatBootGreeting(1, "Chand"))
        assertEquals("Welcome back", TunelyxGreetingFormatter.formatBootGreeting(23, ""))
    }

    @Test
    fun tasteProfileCalculator_formatCompactRuntime_formatsMinutesBelowHourAndWholeHoursAbove() {
        assertEquals("0m", TasteProfileCalculator.formatCompactRuntime(0L))
        assertEquals("42m", TasteProfileCalculator.formatCompactRuntime(42L * 60L + 45L))
        assertEquals("59m", TasteProfileCalculator.formatCompactRuntime(59L * 60L))
        assertEquals("1h", TasteProfileCalculator.formatCompactRuntime(60L * 60L))
        assertEquals("445h", TasteProfileCalculator.formatCompactRuntime(445L * 3600L + 1800L))
        assertEquals("545h", TasteProfileCalculator.formatCompactRuntime(545L * 3600L))
    }

    @Test
    fun lyricsRepository_wordByWordTimingAndUnsyncedHiding_workCorrectly() {
        val enhancedLrc = """
            [00:05.00] <00:05.00>Hello <00:05.60>world <00:06.40>today
            [00:09.00] <00:09.00>Next <00:09.80>line
        """.trimIndent()
        val enhancedLines = LyricsRepository.parseLrc(enhancedLrc)
        assertEquals(2, enhancedLines.size)
        assertEquals("Hello world today", enhancedLines[0].text)
        assertEquals(3, enhancedLines[0].words.size)

        val syncedLyrics = TrackLyrics("t_word", enhancedLines, isSynced = true, source = "LRCLIB")
        assertEquals(0, syncedLyrics.activeWordIndex(0, 5_100L))
        assertEquals(1, syncedLyrics.activeWordIndex(0, 5_750L))
        assertEquals(2, syncedLyrics.activeWordIndex(0, 6_500L))

        val plainLyrics = TrackLyrics(
            trackId = "t_plain",
            lines = listOf(com.chandyou.tunelyx.data.LyricLine(null, "Unsynced line")),
            isSynced = false,
            source = "Lyrics.ovh"
        )
        assertTrue(plainLyrics.playableWindowLines(180, 30_000L, MusicProvider.JIOSAAVN).isEmpty())
    }

    @Test
    fun lyricsTransliterator_hindiAndPunjabiToHinglish_preservesWordTimestamps() {
        val hindiLine = LyricLine(
            timestampMs = 1000L,
            text = "तुम ही हो",
            words = listOf(
                LyricWord(1000L, "तुम"),
                LyricWord(1400L, "ही"),
                LyricWord(1800L, "हो")
            )
        )
        assertTrue(LyricsTransliterator.hasTransliterableScript(hindiLine.text))
        assertFalse(LyricsTransliterator.hasTransliterableScript("Hello world"))

        val transliteratedHindi = LyricsTransliterator.transliterateLine(hindiLine)
        assertEquals(3, transliteratedHindi.words.size)
        assertEquals(1400L, transliteratedHindi.words[1].timestampMs)
        assertFalse(LyricsTransliterator.hasTransliterableScript(transliteratedHindi.text))
        assertTrue(transliteratedHindi.text.contains("tum", ignoreCase = true))

        val punjabi = LyricsTransliterator.transliterateLine(
            LyricLine(timestampMs = 2000L, text = "ਸਤ ਸ੍ਰੀ ਅਕਾਲ")
        )
        assertFalse(LyricsTransliterator.hasTransliterableScript(punjabi.text))
        assertTrue(punjabi.text.isNotBlank())
    }

    @Test
    fun lyricsRepository_resolvedWordsForLine_calculatesEndTimesAndInterpolatedWords() {
        val lines = listOf(
            LyricLine(timestampMs = 1000L, text = "Dil sambhal ja", words = emptyList()),
            LyricLine(timestampMs = 4000L, text = "Zara phir mohabbat", words = emptyList())
        )
        val lyrics = TrackLyrics("t_interp", lines, isSynced = true, source = "LRCLIB")
        val resolved = lyrics.resolvedWordsForLine(0, lines)
        assertEquals(3, resolved.size)
        assertEquals(1000L, resolved[0].startMs)
        assertEquals(4000L, resolved[2].endMs)
        assertTrue(resolved.all { it.endMs > it.startMs })
    }

    @Test
    fun externalPlayerHelper_buildsDirectAndSearchUrisAndGoogleFallback() {
        val ytmTrack = track(
            id = "ytm_abc123",
            title = "Tum Hi Ho",
            artist = "Arijit Singh",
            provider = MusicProvider.YOUTUBE_MUSIC
        )
        val spotifyUris = ExternalPlayerHelper.buildTargetUrisForApp(ytmTrack, "com.spotify.music")
        assertTrue(spotifyUris.first().startsWith("spotify:search:"))
        assertTrue(spotifyUris.any { it.contains("open.spotify.com/search/") })

        val ytmUris = ExternalPlayerHelper.buildTargetUrisForApp(ytmTrack, "com.google.android.apps.youtube.music")
        assertEquals("https://music.youtube.com/watch?v=abc123", ytmUris.first())

        val googleUrl = ExternalPlayerHelper.buildGoogleSearchUrl(ytmTrack)
        assertTrue(googleUrl.startsWith("https://www.google.com/search?q="))
        assertTrue(googleUrl.contains("Tum"))
    }

    @Test
    fun recommendationEngine_concurrentSwipesAndDeckScoring_doNotThrow() {
        val prefs = FakeUserPreferencesProvider()
        val recEngine = com.chandyou.tunelyx.data.RecommendationEngine(prefs)
        val pool = (1..25).map { idx ->
            track(
                id = "c_$idx",
                title = "Track $idx",
                artist = "Artist ${idx % 7}",
                provider = MusicProvider.JIOSAAVN
            )
        }
        val genreMap = Genre.entries.associateWith { 55 }.toMutableMap()
        val errors = java.util.concurrent.CopyOnWriteArrayList<Throwable>()

        val writer = Thread {
            try {
                repeat(120) { i ->
                    recEngine.onTrackInteraction(
                        track = pool[i % pool.size],
                        direction = if (i % 3 == 0) SwipeDirection.DISLIKE else SwipeDirection.LIKE,
                        currentAffinityMap = genreMap
                    )
                }
            } catch (t: Throwable) {
                errors.add(t)
            }
        }
        val reader = Thread {
            try {
                repeat(120) {
                    recEngine.buildDeck(
                        candidates = pool,
                        history = emptyMap(),
                        selectedLanguages = setOf("Hindi"),
                        genreAffinityMap = genreMap,
                        targetSize = 10
                    )
                }
            } catch (t: Throwable) {
                errors.add(t)
            }
        }

        writer.start()
        reader.start()
        writer.join()
        reader.join()
        assertTrue("Unexpected concurrency errors: $errors", errors.isEmpty())
    }

    @Test
    fun ytmFiltering_rejectsInterviewsPodcastsAndMismatchedCandidatesAndDetectsNonSquareArt() {
        assertTrue(ProviderNormalizer.isLowQualityOrMixTrack("Arijit Singh Interview", "Channel", durationSec = 200))
        assertTrue(ProviderNormalizer.isLowQualityOrMixTrack("Music Podcast Episode 12", "Host", durationSec = 240))
        assertTrue(ProviderNormalizer.isLowQualityOrMixTrack("Behind The Scenes Trailer", "Studio", durationSec = 120))
        assertFalse(ProviderNormalizer.isLowQualityOrMixTrack("Tum Hi Ho", "Arijit Singh", durationSec = 262))

        val matchingCand = track("s1", "Tum Hi Ho", "Arijit Singh, Mithoon", MusicProvider.JIOSAAVN, durationSec = 262)
        val wrongSongSameArtist = track("s2", "Channa Mereya", "Arijit Singh", MusicProvider.JIOSAAVN, durationSec = 289)
        assertTrue(ProviderNormalizer.isMatchingTrackCandidate("Tum Hi Ho", "Arijit Singh", matchingCand))
        assertFalse(ProviderNormalizer.isMatchingTrackCandidate("Tum Hi Ho", "Arijit Singh", wrongSongSameArtist))

        val ytRectTrack = track("ytm_1", "Tum Hi Ho", "Arijit Singh", MusicProvider.YOUTUBE_MUSIC).copy(
            artworkUrl = "https://i.ytimg.com/vi/abc/hqdefault.jpg"
        )
        val ytSquareTrack = track("ytm_2", "Tum Hi Ho", "Arijit Singh", MusicProvider.YOUTUBE_MUSIC).copy(
            artworkUrl = "https://lh3.googleusercontent.com/xyz=w544-h544-l90-rj"
        )
        assertTrue(YouTubeMusicProvider.needsSquareArtworkFallback(ytRectTrack))
        assertFalse(YouTubeMusicProvider.needsSquareArtworkFallback(ytSquareTrack))
    }

    @Test
    fun allGenreQueries_forHindiDoNotLeakConflictLanguages() {
        for (page in 1..8) {
            val term = ProviderNormalizer.getDiverseQueryTerm(
                genre = null,
                lang = "Hindi",
                artistSeed = null,
                page = page,
                isColdStart = false
            )
            assertFalse("All Hindi query term should not mix conflicting Punjabi token: $term", term.contains("punjabi", ignoreCase = true))
        }
    }

    @Test
    fun lyricsRepository_offsetCreditsAndHighlightPlacementWorkAccurately() {
        val lrcWithOffsetAndCredits = """
            [offset:-500]
            [00:00.00] Lyricist: Test Writer
            [00:08.00] Verse one line
            [00:16.00] Pre chorus line
            [01:05.00] Dil ko karaar aaya
            [01:10.00] Tujhpe hi pyaar aaya
            [01:55.00] Dil ko karaar aaya
        """.trimIndent()
        val parsed = LyricsRepository.parseLrc(lrcWithOffsetAndCredits)
        // Credit line stripped; offset -500 adds +500ms
        assertEquals(5, parsed.size)
        assertEquals(8500L, parsed[0].timestampMs)

        val lyrics = TrackLyrics("hl_1", parsed, isSynced = true, source = "LRCLIB", sourceDurationSeconds = 200)
        // Unaligned 30s highlight snippets (iTunes) must not fabricate guessed chorus timestamps
        val clipAligned = lyrics.alignedPreviewLines(
            trackDurationSeconds = 200,
            windowEndMs = 30_000L,
            provider = MusicProvider.ITUNES,
            isHighlightClip = true
        )
        assertTrue(clipAligned.isEmpty())

        // Full 0:00 streams keep accurate opening preview lines aligned to 0..30s
        val fullStreamAligned = lyrics.alignedPreviewLines(
            trackDurationSeconds = 200,
            windowEndMs = 30_000L,
            provider = MusicProvider.JIOSAAVN,
            isHighlightClip = false
        )
        assertEquals(2, fullStreamAligned.size)
        assertEquals("Verse one line", fullStreamAligned.first().text)

        // Generic surname collisions and alternate Reprise editions must be rejected
        val targetTrack = track("s_orig", "Tum Hi Ho", "Arijit Singh", MusicProvider.JIOSAAVN, durationSec = 262)
        assertTrue(
            LyricsRepository.scoreCandidateMatch(
                track = targetTrack,
                cleanTitle = "Tum Hi Ho",
                targetArtists = listOf("Arijit Singh"),
                candTrackRaw = "Tum Hi Ho (Reprise)",
                candArtistRaw = "Arijit Singh",
                candDuration = 262
            ) < 0
        )
        assertTrue(
            LyricsRepository.scoreCandidateMatch(
                track = targetTrack,
                cleanTitle = "Dil",
                targetArtists = listOf("Arijit Singh"),
                candTrackRaw = "Dil Da Mamla",
                candArtistRaw = "Mika Singh",
                candDuration = 262
            ) < 0
        )

        // Long instrumental gap after short line shouldn't stretch word wipe past natural singing cadence
        val gappedLines = listOf(
            LyricLine(timestampMs = 1_000L, text = "Hello world"),
            LyricLine(timestampMs = 9_000L, text = "Next line")
        )
        val gappedLyrics = TrackLyrics("gap_1", gappedLines, isSynced = true, source = "LRCLIB")
        val resolvedWords = gappedLyrics.resolvedWordsForLine(0, gappedLines)
        assertEquals(2, resolvedWords.size)
        assertTrue("Words must finish before 3.5s instead of dragging across 8s gap", resolvedWords.last().endMs <= 3_500L)
    }

    @Test
    fun hindiLanguageFilter_rejectsEnglishTracksAndPreservesHinglishIndianHits() {
        val hindiOnly = setOf("Hindi")
        assertFalse(
            ProviderNormalizer.matchesLanguageSelection(
                targetLanguages = hindiOnly,
                explicitLanguage = null,
                title = "Die With A Smile",
                artist = "Lady Gaga, Bruno Mars",
                album = "Single",
                fallbackCountry = "IN"
            )
        )
        assertFalse(
            ProviderNormalizer.matchesLanguageSelection(
                targetLanguages = hindiOnly,
                explicitLanguage = null,
                title = "See You Again",
                artist = "Unknown Artist",
                album = "Furious 7",
                fallbackCountry = "IN"
            )
        )
        assertTrue(
            ProviderNormalizer.matchesLanguageSelection(
                targetLanguages = hindiOnly,
                explicitLanguage = null,
                title = "Love You Zindagi",
                artist = "Amit Trivedi, Jasleen Royal",
                album = "Dear Zindagi",
                fallbackCountry = "IN"
            )
        )
        assertTrue(
            ProviderNormalizer.matchesLanguageSelection(
                targetLanguages = hindiOnly,
                explicitLanguage = null,
                title = "Blue Eyes",
                artist = "Yo Yo Honey Singh",
                album = "Single",
                fallbackCountry = "IN"
            )
        )
    }

    @Test
    fun lyricsTransliterator_handlesUrduAndDravidianScriptsAndGoogleResponse() {
        assertTrue(LyricsTransliterator.hasTransliterableScript("دل سمبھل جا"))
        val urduHinglish = LyricsTransliterator.toHinglish("دل سمبھل جا")
        assertFalse(LyricsTransliterator.hasTransliterableScript(urduHinglish))
        assertTrue(urduHinglish.isNotBlank())

        assertTrue(LyricsTransliterator.hasTransliterableScript("காதல்"))
        assertTrue(
            LyricsTransliterator.supportsTranslationForTarget(
                listOf(LyricLine(1000L, "Hello world")),
                LyricsTranslateTarget.ENGLISH
            )
        )
        val parsed = LyricsTransliterator.parseGoogleTranslateResponse(
            """[[["Dil sambhal ja\n","دل سنبھل جا\n",null,null,1],["Zara phir\n","ذرا پھر\n",null,null,1]],null,"ur"]""",
            expectedLineCount = 2
        )
        assertEquals(listOf("Dil sambhal ja", "Zara phir"), parsed)
    }

    @Test
    fun externalPlayerHelper_preferredPlayerWebUrlWorksWhenUninstalled() {
        val track = track("ytm_xyz", "Kesariya", "Arijit Singh", MusicProvider.YOUTUBE_MUSIC)
        val spotifyWeb = ExternalPlayerHelper.preferredPlayerWebUrl(track, "com.spotify.music")
        assertTrue(spotifyWeb.startsWith("https://open.spotify.com/search/"))
        val ytmWeb = ExternalPlayerHelper.preferredPlayerWebUrl(track, "com.google.android.apps.youtube.music")
        assertEquals("https://music.youtube.com/watch?v=xyz", ytmWeb)

        val optionPackages = ExternalPlayerHelper.ALL_PLAYER_OPTIONS.map { it.packageName }.toSet()
        assertFalse(optionPackages.contains("com.bsbportal.music"))
        assertFalse(optionPackages.contains("com.gaana"))
        assertFalse(optionPackages.contains("com.soundcloud.android"))
        assertTrue(optionPackages.contains("com.spotify.music"))
    }

    @Test
    fun musicNoteDetectorAndLyricsLatencyOffset_workAccurately() {
        assertTrue(isMusicOnlyLyricText("♪"))
        assertTrue(isMusicOnlyLyricText("[Instrumental]"))
        assertTrue(isMusicOnlyLyricText("..."))
        assertFalse(isMusicOnlyLyricText("Kesariya tera"))

        val lyrics = TrackLyrics(
            trackId = "sync_test",
            lines = listOf(
                LyricLine(5_000L, "Line one"),
                LyricLine(9_000L, "Line two")
            ),
            isSynced = true,
            source = "LRCLIB"
        )
        // At 4600ms with 0ms offset -> still intro (-1); with +500ms offset -> Line one (0)
        assertEquals(-1, lyrics.activeLineIndex((4_600L + 0).coerceAtLeast(0L)))
        assertEquals(0, lyrics.activeLineIndex((4_600L + 500).coerceAtLeast(0L)))
        // At 9200ms with -500ms offset -> holds Line one (0) instead of jumping early
        assertEquals(0, lyrics.activeLineIndex((9_200L - 500).coerceAtLeast(0L)))

        assertEquals(listOf("Subtle", "Balanced", "Deep"), BlurStrength.entries.map { it.displayName })
        assertTrue(BlurStrength.SUBTLE.radiusDp < BlurStrength.BALANCED.radiusDp)
        assertTrue(BlurStrength.BALANCED.radiusDp < BlurStrength.DEEP.radiusDp)
    }

    @Test
    fun youtubeMusicProvider_searchAndPreDisplayFilters_excludeUnavailableAndNonSongTracks() {
        YouTubeMusicProvider.clearStreamCache()

        // Search-level structural predicates reject unavailable/greyed-out & non-song YTM entries
        assertTrue(YouTubeMusicProvider.isGreyedOutDisplayPolicy("MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT"))
        assertFalse(YouTubeMusicProvider.isGreyedOutDisplayPolicy("MUSIC_ITEM_RENDERER_DISPLAY_POLICY_DEFAULT"))
        assertTrue(YouTubeMusicProvider.isBlockedMusicVideoType("MUSIC_VIDEO_TYPE_PODCAST_EPISODE"))
        assertTrue(YouTubeMusicProvider.isBlockedMusicVideoType("MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"))
        assertFalse(YouTubeMusicProvider.isBlockedMusicVideoType("MUSIC_VIDEO_TYPE_ATV"))
        assertTrue(YouTubeMusicProvider.isExplicitVideoSubtitleText("Podcast • Host • 4:00"))
        assertTrue(YouTubeMusicProvider.isExplicitVideoSubtitleText("Live • Artist • 3:40"))
        assertFalse(YouTubeMusicProvider.isExplicitVideoSubtitleText("Song • Arijit Singh • 3:45"))

        YouTubeMusicProvider.markVideoUnplayable("deadTrack11")
        val validYtm = Track(
            id = "ytm_validSong11",
            title = "Apna Bana Le",
            artist = "Arijit Singh",
            genre = Genre.BOLLYWOOD,
            durationSeconds = 225,
            previewUrl = "ytm://validSong11",
            coverGradient = listOf(Color.Black, Color.DarkGray),
            glowColor = Color.Green,
            provider = MusicProvider.YOUTUBE_MUSIC
        )
        val deadYtm = validYtm.copy(id = "ytm_deadTrack11", title = "Unavailable Song", previewUrl = "ytm://deadTrack11")
        val shortYtm = validYtm.copy(id = "ytm_short111111", title = "Intro Clip", previewUrl = "ytm://short111111", durationSeconds = 25)
        val nonYtmUri = validYtm.copy(id = "ytm_badUri11111", title = "Non YTM Preview", previewUrl = "")
        val saavnTrack = track("saavn_1", "Kesariya", "Arijit Singh", MusicProvider.JIOSAAVN)

        assertTrue(YouTubeMusicProvider.isTrackEligibleForYtmPlayback(validYtm))
        assertTrue(YouTubeMusicProvider.isTrackKnownUnplayable(deadYtm))
        assertFalse(YouTubeMusicProvider.isTrackEligibleForYtmPlayback(shortYtm))
        assertFalse(YouTubeMusicProvider.isTrackEligibleForYtmPlayback(nonYtmUri))

        val filtered = kotlinx.coroutines.runBlocking {
            YouTubeMusicProvider.filterPlayableTracksBeforeDisplay(
                listOf(validYtm, deadYtm, shortYtm, nonYtmUri, saavnTrack),
                maxVerifyCount = 0
            )
        }
        assertEquals(listOf("ytm_validSong11", "saavn_1"), filtered.map { it.id })

        assertTrue(YouTubeMusicProvider.isPermanentYtmUnplayableError("Filtered non-song YT Music item."))
        assertTrue(YouTubeMusicProvider.isPermanentYtmUnplayableError("YT Music stream unavailable: This video is unavailable"))
        assertFalse(YouTubeMusicProvider.isPermanentYtmUnplayableError("No internet or audio server unreachable."))
        assertFalse(YouTubeMusicProvider.isPermanentYtmUnplayableError("YT Music rate limit reached (30s)."))

        YouTubeMusicProvider.clearStreamCache()
    }

    @Test
    fun adaptiveWindowSpec_computesExpectedLayoutAcrossFormFactors() {
        val portraitPhone = computeWindowSpec(widthDp = 412, heightDp = 915)
        assertEquals(TunelyxWindowClass.COMPACT, portraitPhone.widthClass)
        assertFalse(portraitPhone.isLandscape)
        assertFalse(portraitPhone.isCompactHeight)
        assertFalse(portraitPhone.useSideChrome)
        assertFalse(portraitPhone.useTwoPanePopup)
        assertEquals(1, portraitPhone.libraryGridColumns)
        assertEquals(1, portraitPhone.searchGridColumns)

        val landscapePhone = computeWindowSpec(widthDp = 844, heightDp = 390)
        assertEquals(TunelyxWindowClass.EXPANDED, landscapePhone.widthClass)
        assertTrue(landscapePhone.isLandscape)
        assertTrue(landscapePhone.isCompactHeight)
        assertTrue(landscapePhone.useSideChrome)
        assertTrue(landscapePhone.useTwoPanePopup)
        assertEquals(2, landscapePhone.libraryGridColumns)
        assertEquals(2, landscapePhone.searchGridColumns)
        assertTrue(landscapePhone.leftRailWidthDp > 0)
        assertTrue(landscapePhone.rightRailWidthDp > 0)

        val unfoldedOrWindow = computeWindowSpec(widthDp = 660, heightDp = 700)
        assertEquals(TunelyxWindowClass.MEDIUM, unfoldedOrWindow.widthClass)
        assertFalse(unfoldedOrWindow.isCompactHeight)
        assertTrue(unfoldedOrWindow.useSideChrome)
        assertTrue(unfoldedOrWindow.useTwoPanePopup)

        val tabletExpanded = computeWindowSpec(widthDp = 1280, heightDp = 800)
        assertEquals(TunelyxWindowClass.EXPANDED, tabletExpanded.widthClass)
        assertTrue(tabletExpanded.isLandscape)
        assertFalse(tabletExpanded.isCompactHeight)
        assertTrue(tabletExpanded.useSideChrome)
        assertEquals(3, tabletExpanded.libraryGridColumns)
        assertEquals(2, tabletExpanded.searchGridColumns)
    }

    @Test
    fun lyricsProviders_strictSyncedEnforcementAndNewProvidersWorkForHindiAndInternationalSources() {
        assertTrue(LyricsProvider.entries.all { it.supportsSynced })

        val customOrder = listOf(LyricsProvider.QQ_MUSIC, LyricsProvider.YT_CAPTIONS, LyricsProvider.NETEASE, LyricsProvider.LRCLIB)
        val customEnabled = setOf(LyricsProvider.QQ_MUSIC, LyricsProvider.NETEASE)
        val active = LyricsRepository.orderedActiveProviders(customOrder, customEnabled)
        assertEquals(listOf(LyricsProvider.QQ_MUSIC, LyricsProvider.NETEASE), active)

        val hindiTrack = Track(
            id = "saavn_hindi_1",
            title = "Apna Bana Le (From \"Bhediya\")",
            artist = "Arijit Singh, Sachin-Jigar",
            genre = Genre.BOLLYWOOD,
            durationSeconds = 261,
            previewUrl = "https://example.com/p.mp3",
            coverGradient = listOf(Color.Black, Color.DarkGray),
            glowColor = Color.Green,
            provider = MusicProvider.JIOSAAVN,
            album = "Bhediya"
        )

        // Strict synced check: unsynced plain lyrics must NEVER be returned
        val unsyncedPlainOnly = "Tu mera koi na hoke bhi kuch laage\nKiya re jo bhi toone kaise kiya re\nApna bana le piya"
        assertEquals(null, LyricsRepository.parseSyncedOrPlainText(hindiTrack.id, unsyncedPlainOnly, "NetEase", 261))
        assertEquals(null, LyricsRepository.parseSyncedOrPlainText(hindiTrack.id, "[00:12.00] Single synced line", "LRCLIB", 261))

        val netEaseRawLrc = "[00:00.00] 作词 : Amitabh Bhattacharya\n" +
            "[00:12.50] Tu mera koi na hoke bhi kuch laage\n" +
            "[00:18.20] Kiya re jo bhi toone kaise kiya re\n" +
            "[00:24.00] Jiya ko mere baandh aise liya re"
        val parsedNetEase = LyricsRepository.parseSyncedOrPlainText(hindiTrack.id, netEaseRawLrc, "NetEase", 261)
        assertEquals("NetEase", parsedNetEase?.source)
        assertTrue(parsedNetEase?.isSynced == true)
        assertEquals(3, parsedNetEase?.lines?.size)
        assertEquals("Tu mera koi na hoke bhi kuch laage", parsedNetEase?.lines?.first()?.text)

        // QQ Music Base64 synced LRC parsing with entity unescaping
        val qqLrc = "[00:05.00] Tu mera &apos;apna&apos; saathi\n[00:11.00] Dil ki ye baat hai\n[00:17.50] Saath mere chalna"
        val qqB64 = Base64.getEncoder().encodeToString(qqLrc.toByteArray(Charsets.UTF_8))
        val parsedQq = LyricsRepository.decodeQqBase64LrcContent(hindiTrack.id, qqB64, 261)
        assertEquals("QQ Music", parsedQq?.source)
        assertTrue(parsedQq?.isSynced == true)
        assertEquals(3, parsedQq?.lines?.size)
        assertEquals("Tu mera 'apna' saathi", parsedQq?.lines?.first()?.text)

        // YT Captions cue builder filters non-lyric markers and preserves synced word timings
        val captionCues = listOf(
            Triple(1200L, 3200L, listOf(0L to "[Music]")),
            Triple(4000L, 7200L, listOf(0L to "Tu", 350L to "mera")),
            Triple(8200L, 11300L, listOf(0L to "Kiya re kaise")),
            Triple(12500L, 15500L, listOf(0L to "Apna bana le"))
        )
        val parsedCaptions = LyricsRepository.buildYoutubeCaptionTrackLines(hindiTrack.id, captionCues, 261)
        assertEquals("YT Captions", parsedCaptions?.source)
        assertTrue(parsedCaptions?.isSynced == true)
        assertEquals(3, parsedCaptions?.lines?.size)
        assertEquals(4000L, parsedCaptions?.lines?.first()?.timestampMs)
        assertEquals(2, parsedCaptions?.lines?.first()?.words?.size)

        // KuGou Base64 LRC still works cleanly
        val lrcRaw = "[00:08.00] Line one\n[00:14.00] Line two\n[00:20.00] Line three"
        val encoded = Base64.getEncoder().encodeToString(lrcRaw.toByteArray(Charsets.UTF_8))
        val parsedKugou = LyricsRepository.decodeBase64Lrc(hindiTrack.id, encoded, 261)
        assertEquals("KuGou", parsedKugou?.source)
        assertTrue(parsedKugou?.isSynced == true)
        assertEquals(3, parsedKugou?.lines?.size)

        // Verify Search group prefers 0:00 full JioSaavn stream over iTunes highlight snippet for synced lyrics alignment
        val itunesHighlight = hindiTrack.copy(
            id = "itunes_1",
            provider = MusicProvider.ITUNES,
            previewUrl = "https://audio-ssl.itunes.apple.com/itunes-assets/sample.m4a"
        )
        val saavnFull = hindiTrack.copy(
            id = "saavn_1",
            provider = MusicProvider.JIOSAAVN,
            previewUrl = "https://aac.saavncdn.com/123/song_320.mp4"
        )
        val group = com.chandyou.tunelyx.data.TrackSearchGroup(
            primaryTrack = itunesHighlight,
            matchedProviders = setOf(MusicProvider.ITUNES, MusicProvider.JIOSAAVN),
            tracksByProvider = mapOf(
                MusicProvider.ITUNES to itunesHighlight,
                MusicProvider.JIOSAAVN to saavnFull
            )
        )
        assertEquals(MusicProvider.JIOSAAVN, group.bestPlayableTrack().provider)
    }
}
