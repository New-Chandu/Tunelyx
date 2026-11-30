package com.chandyou.tunelyx

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.ui.components.ImmersiveDock
import com.chandyou.tunelyx.ui.components.MainTab
import com.chandyou.tunelyx.ui.screens.AboutScreenContent
import com.chandyou.tunelyx.ui.screens.PreferencesScreen
import com.chandyou.tunelyx.ui.screens.SettingsScreen
import com.chandyou.tunelyx.ui.screens.discover.DiscoverGenreSelectorRow
import com.chandyou.tunelyx.ui.theme.AccentColorPreset
import com.chandyou.tunelyx.ui.theme.TunelyxTheme
import com.chandyou.tunelyx.viewmodel.UpdateCheckState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TunelyxUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun aboutScreen_rendersUpdateAvailableAndErrorStatesCorrectly() {
        var openedUrl = ""
        composeTestRule.setContent {
            TunelyxTheme(darkTheme = true, accentPreset = AccentColorPreset.GREEN) {
                AboutScreenContent(
                    currentVersion = "1.0",
                    updateState = UpdateCheckState.Available(
                        currentVersion = "1.0",
                        latestVersion = "1.2.0",
                        releaseName = "Release 1.2.0",
                        releaseUrl = "https://github.com/new-chandu/tunelyx/releases/tag/v1.2.0"
                    ),
                    isAutoUpdateEnabled = true,
                    onToggleAutoUpdate = {},
                    onCheckForUpdates = {},
                    onOpenUrl = { openedUrl = it },
                    onBack = {}
                )
            }
        }

        composeTestRule.onNodeWithText("v1.0").assertIsDisplayed()
        composeTestRule.onNodeWithText("Update available: v1.2.0").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open Release").performClick()
        assertEquals("https://github.com/new-chandu/tunelyx/releases/tag/v1.2.0", openedUrl)
    }

    @Test
    fun preferencesScreen_displaysAllThreeProvidersAndCloseAction() {
        var backClicked = false
        composeTestRule.setContent {
            TunelyxTheme(darkTheme = false, accentPreset = AccentColorPreset.WHITE) {
                PreferencesScreen(
                    initialSongLanguages = setOf("Hindi"),
                    initialAppLanguage = "English",
                    initialGenres = setOf(Genre.BOLLYWOOD),
                    initialMusicProvider = MusicProvider.JIOSAAVN,
                    onComplete = { _, _, _, _ -> },
                    onBack = { backClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithText("Auto").assertIsDisplayed()
        composeTestRule.onNodeWithText("JioSaavn").assertIsDisplayed()
        composeTestRule.onNodeWithText("iTunes").assertIsDisplayed()
        composeTestRule.onNodeWithText("YT Music").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Close").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun settingsScreen_opensDiscoveryPreferencesAndClearsSkippedTracks() {
        var prefsOpened = false
        var skippedCleared = false
        var backClicked = false
        composeTestRule.setContent {
            TunelyxTheme(darkTheme = true, accentPreset = AccentColorPreset.GREEN) {
                SettingsScreen(
                    onBack = { backClicked = true },
                    onNavigateToSubScreen = {},
                    onOpenPreferences = { prefsOpened = true },
                    audioCacheUsageBytes = 5L * 1024L * 1024L,
                    onResetSkipped = { skippedCleared = true }
                )
            }
        }

        composeTestRule.onNodeWithText("Discovery Preferences").performClick()
        assertTrue(prefsOpened)

        composeTestRule.onNodeWithText("Manage Storage & Cache").performClick()
        composeTestRule.onNodeWithText("Clear Cached Songs · 5.0 MB").assertIsDisplayed()
        composeTestRule.onNodeWithText("Clear Skipped Tracks").performClick()
        composeTestRule.onNodeWithText("Clear Skipped").performClick()
        assertTrue(skippedCleared)

        composeTestRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun discoverGenreSelectorRow_handlesGenreSelectWithoutInlineSearchButton() {
        var selectedGenre: Genre? = null
        composeTestRule.setContent {
            TunelyxTheme(darkTheme = false, accentPreset = AccentColorPreset.WHITE) {
                DiscoverGenreSelectorRow(
                    genres = listOf(Genre.BOLLYWOOD, Genre.HIPHOP),
                    selectedGenre = null,
                    isSearchOpen = false,
                    onGenreSelected = { selectedGenre = it },
                    onOpenSearch = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Bollywood").performClick()
        assertEquals(Genre.BOLLYWOOD, selectedGenre)
        composeTestRule.onNodeWithContentDescription("Search Tracks").assertDoesNotExist()
    }

    @Test
    fun immersiveDock_keepsPausedMiniPlayerOnLibrary() {
        val sampleTrack = Track(
            id = "k1",
            title = "Kesariya",
            artist = "Arijit Singh",
            genre = Genre.BOLLYWOOD,
            durationSeconds = 220,
            previewUrl = "https://cdn.example.com/k1.mp4",
            coverGradient = listOf(Color.Red, Color.Yellow),
            glowColor = Color.Red
        )

        composeTestRule.setContent {
            TunelyxTheme(darkTheme = true, accentPreset = AccentColorPreset.GREEN) {
                ImmersiveDock(
                    currentTab = MainTab.LIBRARY,
                    onTabSelected = {},
                    activeTrack = sampleTrack,
                    isPlaying = false,
                    hasActiveAudioSession = true,
                    canUndo = false,
                    isHapticEnabled = false,
                    onActionUndo = {},
                    onActionDislike = {},
                    onActionSkip = {},
                    onActionBookmark = {},
                    onActionLike = {},
                    onMiniPlayerTogglePlayPause = {}
                )
            }
        }

        // Mini-player remains mounted on Library even while paused
        composeTestRule.onNodeWithText("Kesariya").assertIsDisplayed()
        composeTestRule.onNodeWithText("Arijit Singh").assertIsDisplayed()
    }

    @Test
    fun immersiveDock_likesWhenHeartTappedWhilePausedOnDiscover() {
        val sampleTrack = Track(
            id = "k1",
            title = "Kesariya",
            artist = "Arijit Singh",
            genre = Genre.BOLLYWOOD,
            durationSeconds = 220,
            previewUrl = "https://cdn.example.com/k1.mp4",
            coverGradient = listOf(Color.Red, Color.Yellow),
            glowColor = Color.Red
        )

        var likedCount = 0
        composeTestRule.setContent {
            TunelyxTheme(darkTheme = true, accentPreset = AccentColorPreset.GREEN) {
                ImmersiveDock(
                    currentTab = MainTab.DISCOVER,
                    onTabSelected = {},
                    activeTrack = sampleTrack,
                    isPlaying = false,
                    hasActiveAudioSession = true,
                    canUndo = false,
                    isHapticEnabled = false,
                    onActionUndo = {},
                    onActionDislike = {},
                    onActionSkip = {},
                    onActionBookmark = {},
                    onActionLike = { likedCount++ },
                    onMiniPlayerTogglePlayPause = {}
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Like").performClick()
        assertEquals(1, likedCount)
    }
}
