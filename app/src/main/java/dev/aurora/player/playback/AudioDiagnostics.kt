package dev.aurora.player.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Bounded, non-sensitive events for the debug diagnostics screen. */
object AudioDiagnostics {
    private val _events = MutableStateFlow<List<String>>(emptyList())
    val events: StateFlow<List<String>> = _events.asStateFlow()

    fun record(event: String) {
        _events.value = (listOf(event) + _events.value).take(20)
    }
}
