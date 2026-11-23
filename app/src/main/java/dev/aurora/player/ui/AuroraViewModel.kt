package dev.aurora.player.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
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
class AuroraViewModel(private val container: AppContainer) : ViewModel() {
    private val query = MutableStateFlow("")
    private val path = MutableStateFlow(SignalPath())
    private val libraryError = MutableStateFlow<String?>(null)
    val state: StateFlow<AuroraUiState> = combine(container.library.tracks(), path, query, container.playback.snapshot, libraryError) { tracks, route, search, playback, error ->
        AuroraUiState(tracks, route, search, tracks.firstOrNull { it.mediaStoreId == playback.mediaStoreId }, playback, error)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AuroraUiState())
    private var monitorJob: Job? = null
    private var sourceTrackId: Long? = null
    init {
        viewModelScope.launch {
            combine(container.library.tracks(), container.playback.snapshot) { tracks, playback ->
                tracks.firstOrNull { it.mediaStoreId == playback.mediaStoreId }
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
        container.playback.play(track, state.value.tracks)
    }
    fun togglePlayPause() = container.playback.togglePlayPause()
    fun seekTo(positionMs: Long) = container.playback.seekTo(positionMs)
    fun skipNext() = container.playback.skipNext()
    fun skipPrevious() = container.playback.skipPrevious()
    override fun onCleared() { container.playback.release(); super.onCleared() }
}
class AuroraViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T = AuroraViewModel(container) as T
}
