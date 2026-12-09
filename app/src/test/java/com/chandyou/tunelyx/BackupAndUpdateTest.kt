package com.chandyou.tunelyx

import androidx.compose.ui.graphics.Color
import com.chandyou.tunelyx.data.BackupManager
import com.chandyou.tunelyx.data.UpdateCheckResult
import com.chandyou.tunelyx.data.UpdateChecker
import com.chandyou.tunelyx.model.ArtistAffinity
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.HistoryRecord
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringWriter

class BackupAndUpdateTest {

    @Test
    fun updateChecker_isNewerVersion_comparesNumericAndPreReleaseCorrectly() {
        assertTrue(UpdateChecker.isNewerVersion("1.0", "1.0.1"))
        assertTrue(UpdateChecker.isNewerVersion("1.2.0", "1.10.0"))
        assertTrue(UpdateChecker.isNewerVersion("v1.0.0", "v2.0.0"))
        assertTrue(UpdateChecker.isNewerVersion("1.0.0-beta", "1.0.0"))

        assertFalse(UpdateChecker.isNewerVersion("1.0", "1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("2.1.0", "2.0.9"))
        assertFalse(UpdateChecker.isNewerVersion("1.0.0", "1.0.0-rc1"))
    }

    @Test
    fun updateChecker_parseGitHubReleaseResponse_handlesAvailableUpToDateAndErrors() {
        val newerPayload = """
            {
              "tag_name": "v1.2.0",
              "name": "Tunelyx 1.2.0",
              "html_url": "https://github.com/new-chandu/tunelyx/releases/tag/v1.2.0",
              "body": "Added search and recovery"
            }
        """.trimIndent()
        val available = UpdateChecker.parseGitHubReleaseResponse(newerPayload, "1.0")
        assertTrue(available is UpdateCheckResult.UpdateAvailable)
        val avail = available as UpdateCheckResult.UpdateAvailable
        assertEquals("1.2.0", avail.latestVersion)
        assertEquals("Tunelyx 1.2.0", avail.releaseName)
        assertEquals("https://github.com/new-chandu/tunelyx/releases/tag/v1.2.0", avail.releaseUrl)

        val samePayload = """{"tag_name": "v1.0", "name": "Initial", "html_url": "https://github.com/new-chandu/tunelyx/releases/tag/v1.0"}"""
        val upToDate = UpdateChecker.parseGitHubReleaseResponse(samePayload, "1.0")
        assertTrue(upToDate is UpdateCheckResult.UpToDate)

        val emptyPayload = """{"message": "Not Found"}"""
        val err = UpdateChecker.parseGitHubReleaseResponse(emptyPayload, "1.0")
        assertTrue(err is UpdateCheckResult.Error)
    }

    @Test
    fun updateChecker_parsesReleasePatchNotesAndUrl() {
        val releaseJson = """
            {
              "tag_name": "v1.1.1",
              "name": "Tunelyx v1.1.1",
              "html_url": "https://github.com/new-chandu/tunelyx/releases/tag/v1.1.1",
              "body": "## What's New\r\n- **Blur:** Lower GPU cost\r\n- **Updater:** Show patch notes & open Releases"
            }
        """.trimIndent()

        val result = UpdateChecker.parseGitHubReleaseResponse(releaseJson, "1.1.0") as UpdateCheckResult.UpdateAvailable
        assertEquals("1.1.1", result.latestVersion)
        assertEquals("Tunelyx v1.1.1", result.releaseName)
        assertEquals("https://github.com/new-chandu/tunelyx/releases/tag/v1.1.1", result.releaseUrl)
        assertEquals(
            "What's New\n- Blur: Lower GPU cost\n- Updater: Show patch notes & open Releases",
            result.releaseNotes
        )
    }

    @Test
    fun backupManager_exportBackupJson_streamsCompleteV2SchemaAndEscapesStrings() {
        val track = Track(
            id = "jio_1",
            title = "Line \"1\"\nLine 2",
            artist = "Arijit Singh",
            genre = Genre.BOLLYWOOD,
            durationSeconds = 210,
            previewUrl = "https://example.com/p.mp4",
            coverGradient = listOf(Color.Red, Color.Blue),
            glowColor = Color.Red,
            savedAtTimestamp = 123456L,
            artworkUrl = "https://example.com/art.jpg",
            provider = MusicProvider.JIOSAAVN,
            album = "Test Album",
            language = "Hindi"
        )
        val history = mapOf(
            "jio_1" to HistoryRecord("jio_1", SwipeDirection.LIKE, 123456L, MusicProvider.JIOSAAVN, "Line \"1\"\nLine 2", "Arijit Singh", Genre.BOLLYWOOD)
        )
        val artistAffinities = mapOf(
            "Arijit Singh" to ArtistAffinity("Arijit Singh", score = 0.24, likeCount = 3, dislikeCount = 0, lastInteractionTime = 999L, isSuppressed = false)
        )

        val writer = StringWriter()
        BackupManager.exportBackupJson(
            writer = writer,
            savedTracks = listOf(track),
            history = history,
            affinityMap = mapOf(Genre.BOLLYWOOD to 78),
            artistAffinities = artistAffinities,
            blockedArtists = setOf("Badshah"),
            blockedKeywords = setOf("lofi"),
            songLanguages = setOf("Hindi", "Punjabi"),
            selectedGenres = setOf(Genre.BOLLYWOOD, Genre.PUNJABI),
            totalSwipesCount = 42,
            filterRemix = true,
            filterAcoustic = false,
            filterDiffVers = true,
            filterTrending = true,
            exportedAtMillis = 5555L,
            languageAffinities = mapOf("Hindi" to 85, "Punjabi" to 62),
            styleAffinities = mapOf(TrackStyle.UPBEAT_DANCE to 74)
        )
        val json = writer.toString()

        assertTrue(json.contains("\"version\": 2"))
        assertTrue(json.contains("\"totalSwipesCount\": 42"))
        assertTrue(json.contains("\"filterRemix\": true"))
        assertTrue(json.contains("\"filterTrending\": true"))
        assertTrue(json.contains("\"artistAffinities\":"))
        assertTrue(json.contains("\"languageAffinities\":"))
        assertTrue(json.contains("\"styleAffinities\":"))
        assertTrue(json.contains("\"UPBEAT_DANCE\": 74"))
        assertTrue(json.contains("Line \\\"1\\\"\\nLine 2"))
        assertTrue(json.contains("\"blockedKeywords\": [\"lofi\"]"))
        assertTrue(json.contains("\"selectedGenres\": [\"BOLLYWOOD\", \"PUNJABI\"]"))
    }

    @Test
    fun backupManager_parsePlainTextTrackList_parsesFormatsAndSkipsCsvHeader() {
        val raw = """
            Title,Artist
            Kesariya - Arijit Singh
            Softly — Karan Aujla
            Channa Mereya,Arijit Singh
            Solo Song Title
        """.trimIndent()

        val parsed = BackupManager.parsePlainTextTrackList(raw, baseTimestamp = 1000L)
        assertEquals(4, parsed.size)
        assertEquals("Kesariya", parsed[0].title)
        assertEquals("Arijit Singh", parsed[0].artist)
        assertEquals("Softly", parsed[1].title)
        assertEquals("Karan Aujla", parsed[1].artist)
        assertEquals("Channa Mereya", parsed[2].title)
        assertEquals("Solo Song Title", parsed[3].title)
        assertEquals("Unknown Artist", parsed[3].artist)
        assertEquals(null, parsed[0].previewUrl)
    }
}
