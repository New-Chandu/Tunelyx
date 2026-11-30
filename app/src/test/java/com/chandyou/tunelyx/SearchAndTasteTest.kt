package com.chandyou.tunelyx

import androidx.compose.ui.graphics.Color
import com.chandyou.tunelyx.data.LyricsRepository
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
import com.chandyou.tunelyx.viewmodel.TunelyxGreetingFormatter
import java.time.LocalDate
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
}
