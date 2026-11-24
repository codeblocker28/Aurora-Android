package dev.aurora.player

import android.app.Application
import dev.aurora.player.data.library.AuroraDatabase
import dev.aurora.player.data.library.MediaStoreLibraryRepository
import dev.aurora.player.playback.OutputMonitor
import dev.aurora.player.playback.PlaybackClient
import dev.aurora.player.playback.PlaybackController
import dev.aurora.player.playback.SourceFormatReader
import dev.aurora.player.playback.SignalPathRepository

/** Explicit application container keeps audio dependencies lifecycle-safe and testable. */
class AuroraApplication : Application() {
    lateinit var container: AppContainer
        private set
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(
            library = MediaStoreLibraryRepository(this, AuroraDatabase.create(this).trackDao()),
            signalPath = SignalPathRepository(OutputMonitor(this)),
            playback = PlaybackClient(this),
            sourceFormatReader = SourceFormatReader(this)
        )
    }
}

data class AppContainer(
    val library: MediaStoreLibraryRepository,
    val signalPath: SignalPathRepository,
    val playback: PlaybackController,
    val sourceFormatReader: SourceFormatReader
)
