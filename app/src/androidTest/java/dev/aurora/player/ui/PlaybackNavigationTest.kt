package dev.aurora.player.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.aurora.player.playback.ControllerConnection
import dev.aurora.player.playback.PlaybackSnapshot
import dev.aurora.player.ui.design.AuroraTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun miniPlayerUsesStateAndRoutesControls() {
        var toggles = 0; var nexts = 0; val routes = mutableListOf<String>()
        var snapshot by mutableStateOf(PlaybackSnapshot(connection = ControllerConnection.CONNECTED, hasCurrentItem = true,
            currentTitle = "Song", currentArtist = "Artist", isPlaying = true, positionMs = 1500, durationMs = 3000, canPlayPause = true, canSkipNext = true))
        compose.setContent { AuroraTheme { PlaybackNavigation(AuroraUiState(playback = snapshot), "queue", { toggles++ }, { nexts++ }, { routes.add(it) }, true) } }
        compose.onNodeWithTag("mini-player").assertExists()
        compose.onNodeWithText("Song").assertExists()
        compose.onNodeWithContentDescription("Album artwork").assertExists()
        compose.onNodeWithTag("mini-progress").assertExists()
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithContentDescription("Next track").performClick()
        compose.onNodeWithText("Song").performClick()
        compose.runOnIdle { assertEquals(1, toggles); assertEquals(1, nexts); assertEquals(listOf("nowPlaying"), routes); snapshot = snapshot.copy(durationMs = 0, canSkipNext = false, isPlaying = false, currentTitle = null, currentArtist = null) }
        compose.onNodeWithTag("mini-progress").assertDoesNotExist()
        compose.onNodeWithContentDescription("Next track").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Play").assertIsEnabled()
        compose.onNodeWithText("Unknown title").assertExists()
        compose.runOnIdle { snapshot = snapshot.copy(hasCurrentItem = false) }
        compose.onNodeWithTag("mini-player").assertDoesNotExist()
    }

    @Test fun fullNowPlayingHidesMiniAndTabsExposeSelection() {
        val snapshot = PlaybackSnapshot(hasCurrentItem = true, currentTitle = "Song")
        compose.setContent { AuroraTheme { Column { PlaybackNavigation(AuroraUiState(playback = snapshot), "nowPlaying", {}, {}, {}, false) } } }
        compose.onNodeWithTag("mini-player").assertDoesNotExist()
        compose.onNode(hasText("Now Playing") and isSelected()).assertIsSelected()
        compose.onNodeWithText("Playlists").assertExists()
    }
}
