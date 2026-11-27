package dev.aurora.player.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.playback.PlaybackSnapshot
import dev.aurora.player.ui.design.AuroraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryHighlightTest {
    @get:Rule val compose = createComposeRule()
    @Test fun highlightFollowsControllerItemAndPlayingState() {
        val a = TrackEntity(1, "content://test/1", "Song", "Artist", "Album", durationMs = 1000, mimeType = "audio/flac", modifiedSeconds = 0)
        var playback by mutableStateOf(PlaybackSnapshot(mediaStoreId = 1, hasCurrentItem = true, isPlaying = true))
        compose.setContent { AuroraTheme { LibraryScreen(AuroraUiState(tracks = listOf(a), playback = playback), {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}) } }
        compose.onNodeWithContentDescription("Playing").assertExists()
        compose.runOnIdle { playback = playback.copy(isPlaying = false) }
        compose.onNodeWithContentDescription("Paused").assertExists()
        compose.runOnIdle { playback = playback.copy(hasCurrentItem = false) }
        compose.onNodeWithContentDescription("Paused").assertDoesNotExist()
    }
}
