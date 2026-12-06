package dev.aurora.player.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.aurora.player.playback.ControllerConnection
import dev.aurora.player.playback.PlaybackSnapshot
import dev.aurora.player.playback.QueueEntry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QueueScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emptyQueueShowsMessageAndNavigationCallbacks() {
        val routes = mutableListOf<String>()
        compose.setContent { QueueScreen(AuroraUiState(playback = PlaybackSnapshot(connection = ControllerConnection.CONNECTED)), {}, {}, { routes.add(it) }) }
        compose.onNodeWithText("Your playback queue is empty. Select a song from your library.").assertIsDisplayed()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Now Playing").performClick()
        compose.runOnIdle { assertEquals(listOf("library", "nowPlaying"), routes) }
    }

    @Test fun duplicatesRemainSelectableAndCurrentEntryIsMarked() {
        val selected = mutableListOf<Int>()
        val entries = listOf(
            QueueEntry(2, "same", "Same song", "Artist", null, 1000, false),
            QueueEntry(5, "same", "Same song", "Artist", null, 2000, true)
        )
        compose.setContent { QueueScreen(AuroraUiState(playback = PlaybackSnapshot(queueEntries = entries, connection = ControllerConnection.CONNECTED)), { selected.add(it) }, {}, {}) }
        compose.onNodeWithTag("queue-entry-5").assertIsSelected().performClick()
        compose.onNodeWithTag("queue-entry-2").performClick()
        compose.onNodeWithText("Current").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(5, 2), selected) }
    }
}
