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

    @Test fun `reconnection dispatches latest selection to new controller only`() {
        val queue = ControllerCommandQueue<String>()
        val dispatched = mutableListOf<String>()
        queue.attach("old")
        queue.detach()
        queue.dispatch({ dispatched += "$it:stale-control" }, false)
        queue.dispatch({ dispatched += "$it:selection-a" }, true)
        queue.dispatch({ dispatched += "$it:selection-b" }, true)
        queue.attach("new")
        assertEquals(listOf("new:selection-b"), dispatched)
    }

    @Test fun `detach drops outdated pending controls`() {
        val queue = ControllerCommandQueue<String>()
        val dispatched = mutableListOf<String>()
        queue.dispatch { dispatched += it }
        queue.detach()
        queue.attach("replacement")
        assertTrue(dispatched.isEmpty())
    }
}
