package dev.aurora.player.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import android.util.Log
import dev.aurora.player.AppContainer
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.playback.PlaybackSnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AuroraUiState(val tracks: List<TrackEntity> = emptyList(), val path: SignalPath = SignalPath(), val query: String = "", val nowPlaying: TrackEntity? = null, val playback: PlaybackSnapshot = PlaybackSnapshot(), val libraryError: String? = null) {
    val filteredTracks get() = tracks.filter { it.title.contains(query, true) || it.artist.contains(query, true) }
}
private data class PlaybackSelection(val tracks: List<TrackEntity>, val activeTrack: TrackEntity?, val playback: PlaybackSnapshot)
class AuroraViewModel(private val container: AppContainer) : ViewModel() {
    private companion object { const val TAG = "AURORA_AUDIO" }
    private val query = MutableStateFlow("")
    private val path = MutableStateFlow(SignalPath())
    private val libraryError = MutableStateFlow<String?>(null)
    private val selectedTrack = MutableStateFlow<TrackEntity?>(null)
    private val selectionError = MutableStateFlow<String?>(null)
    private val playbackSelection = combine(container.library.tracks(), container.playback.snapshot, selectedTrack) { tracks, playback, selected ->
        PlaybackSelection(tracks, tracks.firstOrNull { it.mediaStoreId == playback.mediaStoreId } ?: selected, playback)
    }
    val state: StateFlow<AuroraUiState> = combine(playbackSelection, path, query, libraryError, selectionError) { selected, route, search, error, selectionFailure ->
        AuroraUiState(selected.tracks, route, search, selected.activeTrack, selected.playback.copy(error = selected.playback.error ?: selectionFailure), error)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AuroraUiState())
    private var monitorJob: Job? = null
    private var sourceTrackId: Long? = null
    init {
        viewModelScope.launch {
            combine(container.library.tracks(), container.playback.snapshot, selectedTrack) { tracks, playback, selected ->
                tracks.firstOrNull { it.mediaStoreId == playback.mediaStoreId } ?: selected
            }.collect { track ->
                if (track != null && track.mediaStoreId != sourceTrackId) {
                    sourceTrackId = track.mediaStoreId
                    kotlinx.coroutines.withContext(Dispatchers.IO) {
                        container.signalPath.setSource(container.sourceFormatReader.read(track))
                    }
                }
            }
        }
    }
    fun startMonitoring() { if (monitorJob == null) monitorJob = viewModelScope.launch { container.signalPath.observe().collect { path.value = it } } }
    fun stopMonitoring() { monitorJob?.cancel(); monitorJob = null }
    fun refreshLibrary() { viewModelScope.launch { runCatching { container.library.scan() }.onSuccess { libraryError.value = null }.onFailure { libraryError.value = "Unable to scan device audio. Check Music & audio permission." } } }
    fun search(value: String) { query.value = value }
    fun play(track: TrackEntity) {
        Log.d(TAG, "Track selection received id=${track.mediaStoreId}")
        selectedTrack.value = track
        selectionError.value = null
        runCatching { container.playback.play(track, state.value.tracks) }
            .onFailure { error ->
                Log.e(TAG, "Unable to dispatch playback command", error)
                selectionError.value = "Unable to start playback. Please try again."
            }
    }
    fun togglePlayPause() = container.playback.togglePlayPause()
    fun seekTo(positionMs: Long) = container.playback.seekTo(positionMs)
    fun skipNext() = container.playback.skipNext()
    fun skipPrevious() = container.playback.skipPrevious()
    fun toggleShuffle() = container.playback.toggleShuffle()
    fun cycleRepeatMode() = container.playback.cycleRepeatMode()
    override fun onCleared() { container.playback.release(); super.onCleared() }
}
class AuroraViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T = AuroraViewModel(container) as T
}
