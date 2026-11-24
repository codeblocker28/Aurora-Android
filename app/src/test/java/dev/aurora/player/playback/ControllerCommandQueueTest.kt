package dev.aurora.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerCommandQueueTest {
    @Test
    fun `selected song command is retained until controller connects`() {
        val queue = ControllerCommandQueue<String>()
        val dispatched = mutableListOf<String>()

        queue.dispatch { controller -> dispatched += "$controller:track-42" }

        assertTrue(queue.hasPendingCommands)
        assertTrue(dispatched.isEmpty())

        queue.attach("connected")

        assertEquals(listOf("connected:track-42"), dispatched)
        assertTrue(!queue.hasPendingCommands)
    }

    @Test
    fun `commands dispatch immediately after controller connection`() {
        val queue = ControllerCommandQueue<String>()
        val dispatched = mutableListOf<String>()
        queue.attach("connected")

        queue.dispatch { controller -> dispatched += "$controller:play" }

        assertEquals(listOf("connected:play"), dispatched)
    }

    @Test
    fun `latest selection replaces earlier selection while connecting`() {
        val queue = ControllerCommandQueue<String>()
        val dispatched = mutableListOf<String>()

        queue.dispatch({ controller -> dispatched += "$controller:track-a" }, replacesSelection = true)
        queue.dispatch({ controller -> dispatched += "$controller:track-b" }, replacesSelection = true)
        queue.attach("connected")

        assertEquals(listOf("connected:track-b"), dispatched)
    }
}
