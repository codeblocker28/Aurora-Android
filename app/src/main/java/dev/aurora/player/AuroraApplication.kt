package dev.aurora.player

import android.app.Application
import dev.aurora.player.data.library.AuroraDatabase
import dev.aurora.player.data.library.MediaStoreLibraryRepository
import dev.aurora.player.playback.OutputMonitor
import dev.aurora.player.playback.PlaybackClient
import dev.aurora.player.playback.PlaybackController
import dev.aurora.player.playback.SourceFormatReader
import dev.aurora.player.playback.SignalPathRepository
import dev.aurora.player.playback.LifecycleDiagnostics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.distinctUntilChanged
import android.util.Log

/** Explicit application container keeps audio dependencies lifecycle-safe and testable. */
class AuroraApplication : Application() {
    lateinit var container: AppContainer
        private set
    override fun onCreate() {
        super.onCreate()
        LifecycleDiagnostics.initialize(this)
        LifecycleDiagnostics.record("Application created identity=${System.identityHashCode(this)}")
        val database = AuroraDatabase.create(this)
        container = AppContainer(
            library = MediaStoreLibraryRepository(this, database.trackDao()),
            playlists = database.playlistDao(),
            signalPath = SignalPathRepository(OutputMonitor(this)),
            playback = PlaybackClient(this),
            sourceFormatReader = SourceFormatReader(this)
        )
        // Process-owned controller keeps observing while the activity is absent.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            container.playback.snapshot.map { if (it.isPlaying) it.mediaStoreId else null }.filterNotNull().distinctUntilChanged().collect { id ->
                runCatching { container.library.markPlayed(id, System.currentTimeMillis()) }
                    .onFailure { Log.e("AURORA_AUDIO", "Unable to record playback history", it) }
            }
        }
    }
}

data class AppContainer(
    val library: MediaStoreLibraryRepository,
    val playlists: dev.aurora.player.data.library.PlaylistDao,
    val signalPath: SignalPathRepository,
    val playback: PlaybackController,
    val sourceFormatReader: SourceFormatReader
)
