package dev.aurora.player.playback

/**
 * Holds media commands until a [MediaController][androidx.media3.session.MediaController]
 * connection is available. Keeping this independent of Android makes the connection contract
 * straightforward to unit test.
 */
internal class ControllerCommandQueue<C> {
    private var controller: C? = null
    private var pendingSelection: ((C) -> Unit)? = null
    private val pendingControls = mutableListOf<(C) -> Unit>()

    fun dispatch(command: (C) -> Unit) = dispatch(command, replacesSelection = false)

    fun dispatch(command: (C) -> Unit, replacesSelection: Boolean) {
        controller?.let(command) ?: if (replacesSelection) {
            pendingControls.clear()
            pendingSelection = command
        } else pendingControls.add(command)
    }

    fun attach(connectedController: C) {
        controller = connectedController
        pendingSelection?.invoke(connectedController)
        pendingSelection = null
        val controls = pendingControls.toList()
        pendingControls.clear()
        controls.forEach { it(connectedController) }
    }

    fun detach() {
        controller = null
        pendingControls.clear()
    }

    fun clear() {
        pendingSelection = null
        pendingControls.clear()
        controller = null
    }

    val hasPendingCommands: Boolean get() = pendingSelection != null || pendingControls.isNotEmpty()
}
