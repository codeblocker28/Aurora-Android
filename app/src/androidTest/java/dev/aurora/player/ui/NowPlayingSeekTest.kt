package dev.aurora.player.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.domain.audio.SignalPath
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NowPlayingSeekTest {
    @get:Rule val compose = createComposeRule()
    @Test fun accessibleSeekDispatchesRequestedPosition() {
        var seek = -1L
        val track = TrackEntity(1, "content://test/1", "Song", "Artist", "Album", durationMs = 1000, mimeType = "audio/flac", modifiedSeconds = 0)
        compose.setContent { NowPlayingScreen(SignalPath(), track, 0, 1000, false, null, false, false, false, false, false, 0,
            { seek = it }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
        compose.onNodeWithContentDescription("Seek playback position").performSemanticsAction(SemanticsActions.SetProgress) { it(500f) }
        compose.runOnIdle { assertEquals(500L, seek) }
    }
    @Test fun longPlaybackErrorOffersDiagnosticsAndLeavesControlsAccessible() {
        var opened = false
        val track = TrackEntity(1, "content://test/1", "Song", "Artist", "Album", durationMs = 1000, mimeType = "audio/flac", modifiedSeconds = 0)
        val error = "Technical failure: " + "details ".repeat(100)
        compose.setContent { NowPlayingScreen(SignalPath(), track, 0, 1000, false, error, false, false, false, false, false, 0,
            {}, {}, {}, {}, {}, {}, {}, {}, {}, { opened = true }, {}) }
        compose.onNodeWithText("Playback unavailable").assertExists()
        compose.onNodeWithText(error).assertDoesNotExist()
        compose.onNodeWithText("View diagnostics").performClick()
        compose.runOnIdle { assertEquals(true, opened) }
        compose.onNodeWithContentDescription("Play").assertExists()
    }

}
