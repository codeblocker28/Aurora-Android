package dev.aurora.player.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import android.util.Log
import dev.aurora.player.AppContainer
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.playback.PlaybackSnapshot
import dev.aurora.player.playback.LifecycleDiagnostics
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import dev.aurora.player.domain.audio.SourceFormat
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
    val libraryIssue: StateFlow<String?> = libraryError
    private val selectedTrack = MutableStateFlow<TrackEntity?>(null)
    private val selectionError = MutableStateFlow<String?>(null)
    val externalNavigation = MutableStateFlow(0)
    fun consumeExternalNavigation() { externalNavigation.value = 0 }
    private val playbackSelection = combine(container.library.tracks(), container.playback.snapshot, selectedTrack) { tracks, playback, selected ->
        PlaybackSelection(tracks, tracks.firstOrNull { it.mediaStoreId == playback.mediaStoreId } ?: selected, playback)
    }
    val state: StateFlow<AuroraUiState> = combine(playbackSelection, path, query, libraryError, selectionError) { selected, route, search, error, selectionFailure ->
        AuroraUiState(selected.tracks, route, search, selected.activeTrack, selected.playback.copy(error = selected.playback.error ?: selectionFailure), error)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AuroraUiState())
    private var monitorJob: Job? = null
    private var refreshMonitorJob: Job? = null
    private var libraryScanJob: Job? = null
    private var externalOpenJob: Job? = null
    private var rescanPending = false
    private var sourceTrackId: Long? = null
    init {
        LifecycleDiagnostics.record("ViewModel created identity=${System.identityHashCode(this)} playback=${System.identityHashCode(container.playback)}")
        viewModelScope.launch {
            combine(container.library.tracks(), container.playback.snapshot, selectedTrack) { tracks, playback, selected ->
                if (!playback.hasCurrentItem) null else tracks.firstOrNull { it.mediaStoreId == playback.mediaStoreId }
                    ?: selected?.takeIf { it.mediaStoreId == playback.mediaStoreId }
            }.distinctUntilChangedBy { it?.mediaStoreId }.collectLatest { track ->
                if (track?.mediaStoreId != sourceTrackId || track == null) {
                    sourceTrackId = track?.mediaStoreId
                    // Never display the previous track's format while a new item loads.
                    container.signalPath.setSource(SourceFormat())
                    if (track != null) {
                        val source = kotlinx.coroutines.withContext(Dispatchers.IO) { container.sourceFormatReader.read(track) }
                        container.signalPath.setSource(source)
                    }
                }
            }
        }
    }
    fun startMonitoring() {
        if (monitorJob == null) monitorJob = viewModelScope.launch { container.signalPath.observe().collect { path.value = it } }
        if (refreshMonitorJob == null) refreshMonitorJob = viewModelScope.launch {
            if (container.library.folders.settings.value.autoRefresh) refreshLibrary()
            container.library.changes().collect { if (container.library.folders.settings.value.autoRefresh) refreshLibrary() }
        }
    }
    fun stopMonitoring() { monitorJob?.cancel(); monitorJob = null; refreshMonitorJob?.cancel(); refreshMonitorJob = null }
    fun refreshLibrary() {
        if (libraryScanJob?.isActive == true) { rescanPending = true; return }
        libraryScanJob = viewModelScope.launch {
            do {
                rescanPending = false
                try { container.library.scan(); libraryError.value = null }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (error: Exception) { Log.e(TAG, "Library scan failed", error); libraryError.value = "Unable to scan device audio. Check Music & audio permission." }
            } while (rescanPending)
        }
    }
    val folders = container.library.folders.folders
    val folderScanStatus = container.library.folders.status
    val folderMembers = container.library.folders.memberFolders
    val folderNodes = container.library.folders.nodes
    val folderSettings = container.library.folders.settings
    fun updateFolderSettings(value: dev.aurora.player.data.library.FolderSettings) {
        val old = container.library.folders.settings.value
        container.library.folders.configure(value)
        if (old.scanDevice != value.scanDevice || old.recursive != value.recursive) refreshLibrary()
    }
    fun addFolder(uri: android.net.Uri) {
        try { container.library.folders.add(uri); refreshLibrary() }
        catch (error: Exception) { libraryError.value = "Unable to retain access to the selected folder." }
    }
    fun removeFolder(uri: String) { container.library.folders.remove(uri) }
    fun search(value: String) { query.value = value }
    fun openAudio(context: android.content.Context, uri: android.net.Uri) {
        externalOpenJob?.cancel()
        externalOpenJob = viewModelScope.launch {
            try {
                val track = kotlinx.coroutines.withContext(Dispatchers.IO) { dev.aurora.player.data.library.ExternalAudioReader(context.applicationContext).read(uri) }
                selectedTrack.value = track
                selectionError.value = null
                libraryError.value = null
                container.playback.playAt(listOf(track), 0)
                externalNavigation.value++
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) {
                Log.e(TAG, "Unable to open external audio", error)
                selectionError.value = "Unable to open audio. Check that the file is accessible and contains supported audio."
                libraryError.value = selectionError.value
            }
        }
    }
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
    val playlists = container.playlists.observePlaylists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val playlistEntries = container.playlists.observeEntries().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private fun mutateLibrary(action: suspend () -> Unit) { viewModelScope.launch { runCatching { action() }.onFailure { libraryError.value = "Unable to save library changes. Please try again." } } }
    fun createPlaylist(name: String) { val trimmed = name.trim(); if (trimmed.isNotEmpty()) mutateLibrary { container.playlists.insertPlaylist(dev.aurora.player.data.library.PlaylistEntity(name = trimmed)) } }
    fun renamePlaylist(id: Long, name: String) { val trimmed = name.trim(); if (trimmed.isNotEmpty()) mutateLibrary { container.playlists.rename(id, trimmed) } }
    fun deletePlaylist(id: Long) = mutateLibrary { container.playlists.delete(id) }
    fun addPlaylistTracks(id: Long, tracks: List<TrackEntity>) = mutateLibrary { container.playlists.append(id, tracks.map { it.mediaStoreId }) }
    fun removePlaylistTrack(id: Long, entry: Long) = mutateLibrary { container.playlists.remove(id, entry) }
    fun movePlaylistTrack(id: Long, entry: Long, delta: Int) = mutateLibrary { container.playlists.move(id, entry, delta) }
    fun toggleFavorite(track: TrackEntity) = mutateLibrary { container.library.toggleFavorite(track.mediaStoreId) }
    fun playPlaylist(tracks: List<TrackEntity>, index: Int) { if (index !in tracks.indices) return; selectedTrack.value = tracks[index]; selectionError.value = null; container.playback.playAt(tracks, index) }
    fun togglePlayPause() = container.playback.togglePlayPause()
    fun seekTo(positionMs: Long) = container.playback.seekTo(positionMs)
    fun playQueueEntry(index: Int, revision: Long) = container.playback.playQueueEntry(index, revision)
    fun queueTracks(tracks: List<TrackEntity>, next: Boolean) = container.playback.queueTracks(tracks, next, state.value.playback.queueRevision)
    fun removeQueueEntry(index: Int, revision: Long) = container.playback.removeQueueEntry(index, revision)
    fun moveQueueEntry(index: Int, to: Int, revision: Long) = container.playback.moveQueueEntry(index, to, revision)
    fun clearUpcoming(revision: Long) = container.playback.clearUpcoming(revision)
    fun skipNext() = container.playback.skipNext()
    fun skipPrevious() = container.playback.skipPrevious()
    fun toggleShuffle() = container.playback.toggleShuffle()
    fun cycleRepeatMode() = container.playback.cycleRepeatMode()
    override fun onCleared() { LifecycleDiagnostics.record("ViewModel cleared identity=${System.identityHashCode(this)}"); super.onCleared() }
}
class AuroraViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T = AuroraViewModel(container) as T
}
