package com.chandyou.tunelyx

import android.app.Application
import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chandyou.tunelyx.audio.AudioPreviewEngine
import com.chandyou.tunelyx.data.BackupManager
import com.chandyou.tunelyx.data.TunelyxDbHelper
import com.chandyou.tunelyx.data.UserPreferencesRepository
import com.chandyou.tunelyx.data.providers.YouTubeMusicProvider
import com.chandyou.tunelyx.model.ArtistAffinity
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.HistoryRecord
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.viewmodel.DiscoverViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TunelyxRepoAndAudioTest {

    private lateinit var context: Context
    private lateinit var dbHelper: TunelyxDbHelper
    private lateinit var repo: UserPreferencesRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbHelper = TunelyxDbHelper(context)
        repo = UserPreferencesRepository(context)
        repo.clearAllData()
    }

    @After
    fun tearDown() {
        repo.clearAllData()
        dbHelper.close()
    }

    private fun sampleTrack(id: String, title: String = "Track $id", artist: String = "Artist $id") = Track(
        id = id,
        title = title,
        artist = artist,
        genre = Genre.BOLLYWOOD,
        durationSeconds = 180,
        previewUrl = "https://cdn.example.com/$id.mp4",
        coverGradient = listOf(Color.Red, Color.Blue),
        glowColor = Color.Red,
        savedAtTimestamp = System.currentTimeMillis(),
        provider = MusicProvider.JIOSAAVN,
        language = "Hindi"
    )

    @Test
    fun repository_resetLikedAndBookmarks_stayMutuallyExclusive() {
        val liked = sampleTrack("liked_1")
        val bookmarked = sampleTrack("bm_1")
        val imported = sampleTrack("txt_1")

        repo.addSavedTrack(liked)
        repo.addSavedTrack(bookmarked)
        repo.addSavedTrack(imported)

        repo.recordHistory(HistoryRecord("liked_1", SwipeDirection.LIKE, 100L, title = liked.title, artist = liked.artist))
        repo.recordHistory(HistoryRecord("bm_1", SwipeDirection.BOOKMARK_INAPP, 200L, title = bookmarked.title, artist = bookmarked.artist))

        // Resetting liked tracks must preserve both bookmarks and imported tracks
        repo.resetLikedData(listOf("liked_1"))
        val afterLikedReset = repo.inAppSavedTracks.map { it.id }.toSet()
        assertFalse(afterLikedReset.contains("liked_1"))
        assertTrue(afterLikedReset.contains("bm_1"))
        assertTrue(afterLikedReset.contains("txt_1"))

        // Re-insert liked, then clear bookmarks & imports -> liked must stay intact
        repo.addSavedTrack(liked)
        repo.recordHistory(HistoryRecord("liked_1", SwipeDirection.LIKE, 100L, title = liked.title, artist = liked.artist))
        repo.resetBookmarksData(listOf("bm_1", "txt_1"))

        val afterBookmarkReset = repo.inAppSavedTracks.map { it.id }.toSet()
        assertTrue(afterBookmarkReset.contains("liked_1"))
        assertFalse(afterBookmarkReset.contains("bm_1"))
        assertFalse(afterBookmarkReset.contains("txt_1"))
    }

    @Test
    fun dbHelper_skipsCorruptHistoryRowsInsteadOfTurningIntoLike() {
        dbHelper.writableDatabase.execSQL(
            "INSERT INTO ${TunelyxDbHelper.TABLE_HISTORY} (${TunelyxDbHelper.COL_HIST_TRACK_ID}, ${TunelyxDbHelper.COL_HIST_ACTION}, ${TunelyxDbHelper.COL_HIST_TIMESTAMP}, ${TunelyxDbHelper.COL_HIST_PROVIDER}) VALUES ('bad_row', 'INVALID_ENUM', 1000, 'JIOSAAVN')"
        )
        val history = dbHelper.getAllHistory()
        assertFalse("Corrupt enum rows must be ignored cleanly", history.containsKey("bad_row"))
    }

    @Test
    fun repository_blockedKeywordsAndArtists_deduplicateAndRemoveCaseInsensitively() {
        repo.addBlockedKeyword("Lofi")
        repo.addBlockedKeyword("lofi")
        assertEquals(1, repo.blockedKeywords.size)

        repo.removeBlockedKeyword("LOFI")
        assertTrue(repo.blockedKeywords.isEmpty())

        repo.blockArtist("Badshah")
        repo.blockArtist("badshah")
        assertEquals(1, repo.blockedArtists.size)

        repo.unblockArtist("BADSHAH")
        assertTrue(repo.blockedArtists.isEmpty())
    }

    @Test
    fun backupManager_v2ExportAndAndroidJsonParseRoundtrip() {
        val saved = listOf(sampleTrack("b1", "Kesariya", "Arijit Singh"))
        val history = mapOf("b1" to HistoryRecord("b1", SwipeDirection.LIKE, 999L, MusicProvider.JIOSAAVN, "Kesariya", "Arijit Singh", Genre.BOLLYWOOD))
        val artistAffinities = mapOf("Arijit Singh" to ArtistAffinity("Arijit Singh", score = 0.4, likeCount = 5))

        val exported = BackupManager.exportBackupToString(
            savedTracks = saved,
            history = history,
            affinityMap = mapOf(Genre.BOLLYWOOD to 88),
            artistAffinities = artistAffinities,
            blockedArtists = setOf("Honey Singh"),
            blockedKeywords = setOf("slowed"),
            songLanguages = setOf("Hindi", "Punjabi"),
            selectedGenres = setOf(Genre.BOLLYWOOD),
            totalSwipesCount = 25,
            filterRemix = true,
            filterAcoustic = true,
            filterDiffVers = false,
            filterTrending = true
        )

        val parsed = BackupManager.parseBackupJson(exported)
        assertEquals(1, parsed.savedTracks.size)
        assertEquals("Kesariya", parsed.savedTracks.first().title)
        assertEquals(SwipeDirection.LIKE, parsed.history["b1"]?.action)
        assertEquals(88, parsed.affinityMap?.get(Genre.BOLLYWOOD))
        assertEquals(5, parsed.artistAffinities?.get("Arijit Singh")?.likeCount)
        assertEquals(setOf("Honey Singh"), parsed.blockedArtists)
        assertEquals(setOf("slowed"), parsed.blockedKeywords)
        assertEquals(25, parsed.totalSwipesCount)
        assertEquals(true, parsed.filterRemix)
        assertEquals(true, parsed.filterAcoustic)
        assertEquals(false, parsed.filterDiffVers)
        assertEquals(true, parsed.filterTrending)
    }

    @Test
    fun viewModel_togglesHapticUpdatesStateFlowCleanly() {
        val app = context.applicationContext as Application
        val vm = DiscoverViewModel(app)
        vm.setHapticEnabled(false)
        assertFalse(vm.isHapticEnabled.value)
        vm.setHapticEnabled(true)
        assertTrue(vm.isHapticEnabled.value)
        vm.clearCacheOnly()
    }

    @Test
    fun audioPreviewEngine_playPauseSeekAndStop_manageStateSafely() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var engine: AudioPreviewEngine
        instrumentation.runOnMainSync {
            engine = AudioPreviewEngine(context)
            val track = sampleTrack("aud_1")
            engine.playTrack(track)
            assertNotNull(engine.currentTrack.value)
            assertTrue(engine.isPlaying.value)

            engine.pause()
            assertFalse(engine.isPlaying.value)
            assertNotNull("Pausing must keep active track for mini-player recovery", engine.currentTrack.value)

            engine.seekToFraction(0.5f)
            assertEquals(0.5f, engine.playbackProgress.value, 0.01f)

            engine.stop()
            assertFalse(engine.isPlaying.value)
            assertNull(engine.currentTrack.value)
            engine.release()
        }
    }

    @Test
    fun ytmExtractBestAudioUrl_skipsProgressiveVideoFormatsJson() {
        val progressiveVideoOnlyJson = org.json.JSONObject(
            """
            {
              "streamingData": {
                "adaptiveFormats": [],
                "formats": [
                  { "mimeType": "video/mp4", "bitrate": 450000, "url": "https://cdn.example.com/muxed_video.mp4" }
                ]
              }
            }
            """.trimIndent()
        )
        assertNull(YouTubeMusicProvider.extractBestAudioUrl(progressiveVideoOnlyJson))
    }

    @Test
    fun dbHelper_downgradeFromV3WithoutBpmKeyPreservesRowsAndAllowsSave() {
        dbHelper.close()
        val dbFile = context.getDatabasePath(TunelyxDbHelper.DATABASE_NAME)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val rawV3 = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawV3.use { db ->
            db.execSQL(
                """
                CREATE TABLE ${TunelyxDbHelper.TABLE_SAVED_TRACKS} (
                    ${TunelyxDbHelper.COL_ID} TEXT PRIMARY KEY,
                    ${TunelyxDbHelper.COL_TITLE} TEXT NOT NULL,
                    ${TunelyxDbHelper.COL_ARTIST} TEXT NOT NULL,
                    ${TunelyxDbHelper.COL_GENRE} TEXT NOT NULL,
                    ${TunelyxDbHelper.COL_DURATION} INTEGER NOT NULL DEFAULT 30,
                    ${TunelyxDbHelper.COL_PREVIEW_URL} TEXT,
                    ${TunelyxDbHelper.COL_GLOW_COLOR} INTEGER NOT NULL,
                    ${TunelyxDbHelper.COL_SAVED_AT} INTEGER NOT NULL,
                    ${TunelyxDbHelper.COL_ARTWORK_URL} TEXT,
                    ${TunelyxDbHelper.COL_PROVIDER} TEXT NOT NULL,
                    ${TunelyxDbHelper.COL_ALBUM} TEXT,
                    ${TunelyxDbHelper.COL_LANGUAGE} TEXT
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE ${TunelyxDbHelper.TABLE_CACHED_DECK} (
                    ${TunelyxDbHelper.COL_ID} TEXT NOT NULL,
                    ${TunelyxDbHelper.COL_CACHE_MOOD} TEXT NOT NULL,
                    ${TunelyxDbHelper.COL_CACHE_POSITION} INTEGER NOT NULL,
                    ${TunelyxDbHelper.COL_TITLE} TEXT NOT NULL,
                    ${TunelyxDbHelper.COL_ARTIST} TEXT NOT NULL,
                    ${TunelyxDbHelper.COL_GENRE} TEXT NOT NULL,
                    ${TunelyxDbHelper.COL_DURATION} INTEGER NOT NULL DEFAULT 0,
                    ${TunelyxDbHelper.COL_PREVIEW_URL} TEXT,
                    ${TunelyxDbHelper.COL_GLOW_COLOR} INTEGER NOT NULL,
                    ${TunelyxDbHelper.COL_ARTWORK_URL} TEXT,
                    ${TunelyxDbHelper.COL_PROVIDER} TEXT NOT NULL,
                    ${TunelyxDbHelper.COL_ALBUM} TEXT,
                    ${TunelyxDbHelper.COL_LANGUAGE} TEXT,
                    PRIMARY KEY (${TunelyxDbHelper.COL_ID}, ${TunelyxDbHelper.COL_CACHE_MOOD})
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT INTO ${TunelyxDbHelper.TABLE_SAVED_TRACKS} (${TunelyxDbHelper.COL_ID}, ${TunelyxDbHelper.COL_TITLE}, ${TunelyxDbHelper.COL_ARTIST}, ${TunelyxDbHelper.COL_GENRE}, ${TunelyxDbHelper.COL_DURATION}, ${TunelyxDbHelper.COL_GLOW_COLOR}, ${TunelyxDbHelper.COL_SAVED_AT}, ${TunelyxDbHelper.COL_PROVIDER}) VALUES ('v3_keep', 'Saved Before Revert', 'Artist', 'BOLLYWOOD', 180, 0, 1000, 'JIOSAAVN')"
            )
            db.version = 3
        }

        val downgradedHelper = TunelyxDbHelper(context)
        try {
            val saved = downgradedHelper.getAllSavedTracks()
            assertTrue("Downgrade from v3 must preserve existing saved tracks", saved.any { it.id == "v3_keep" })
            downgradedHelper.saveCachedDeck("ALL", listOf(sampleTrack("deck_after_downgrade")))
            assertEquals(1, downgradedHelper.getCachedDeck("ALL").size)
        } finally {
            downgradedHelper.close()
        }
    }
}
