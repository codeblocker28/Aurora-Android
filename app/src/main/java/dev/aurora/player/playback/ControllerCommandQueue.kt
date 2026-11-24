package dev.aurora.player.playback

/**
 * Holds media commands until a [MediaController][androidx.media3.session.MediaController]
 * connection is available. Keeping this independent of Android makes the connection contract
 * straightforward to unit test.
 */
internal class ControllerCommandQueue<C> {
    private var controller: C? = null
    private val pending = mutableListOf<(C) -> Unit>()

    fun dispatch(command: (C) -> Unit) {
        controller?.let(command) ?: pending.add(command)
    }

    fun attach(connectedController: C) {
        controller = connectedController
        val commands = pending.toList()
        pending.clear()
        commands.forEach { it(connectedController) }
    }

    fun detach() {
        controller = null
    }

    fun clear() {
        pending.clear()
        controller = null
    }

    val hasPendingCommands: Boolean get() = pending.isNotEmpty()
}
