package dev.aurora.player.playback

import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.media.AudioManager
import android.media.AudioFocusRequest
import android.util.Log
import android.os.Handler
import android.os.Looper
import android.content.SharedPreferences
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.aurora.player.nativeaudio.NativeFlacPlayer
import dev.aurora.player.BuildConfig
import java.util.concurrent.Executors

/** Stable, system-supported audio path. Media3 delegates codec support to Android. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AuroraPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var coordinator: PlaybackCoordinator
    private lateinit var preference: ExperimentalPlaybackPreference
    private val mainHandler = Handler(Looper.getMainLooper())
    private val eligibilityExecutor = Executors.newSingleThreadExecutor()
    private var requestId = 0L
    private var selectionPending = false
    private var pendingPlay = false
    private var pendingPrepare = false
    private var nativeEligible: Boolean? = null
    private var eligibilityUri: android.net.Uri? = null
    private var nativeFailure: String? = null
    private var destroyed = false
    private var queuePlayer: QueuePlayer? = null
    private var standardShuffle = false
    private var standardRepeat = Player.REPEAT_MODE_OFF
    private val eligibility by lazy { NativeSourceEligibility(this, eligibilityOutputForTesting ?: { rate, bits, channels ->
        val encoding = if (bits == 16) android.media.AudioFormat.ENCODING_PCM_16BIT else android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED
        android.media.AudioTrack.getMinBufferSize(rate, if (channels == 1) android.media.AudioFormat.CHANNEL_OUT_MONO else android.media.AudioFormat.CHANNEL_OUT_STEREO, encoding) > 0
    }) }
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == ExperimentalPlaybackPreference.KEY) {
            if (preference.enabled) { ensureQueuePlayer(); updateEngineStatus(); if (!selectionPending) applyPreferenceToCurrentItem() }
            else if (queuePlayer != null) restoreStandardQueue() else { updateEngineStatus(); if (!selectionPending) applyPreferenceToCurrentItem() }
        }
    }
    internal val sessionForTesting get() = session
    internal fun connectForTesting(controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult = sessionCallback.onConnect(requireNotNull(session), controller)
    internal val engineForTesting get() = coordinator.activeEngine
    internal val pendingPlayForTesting get() = queuePlayer?.wantsPlay ?: pendingPlay
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val focusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener { change -> if (change <= 0 && ::coordinator.isInitialized && coordinator.activeEngine == PlaybackCoordinator.Engine.NATIVE) session?.player?.pause() }
            .build()
    }
    companion object NativeTestGate {
        private const val TAG = "AURORA_AUDIO"
        private var instance: AuroraPlaybackService? = null
        private var locked = false
        @Volatile private var audioReleaseBarrier: ListenableFuture<*>? = null
        private fun ownershipAvailable(): Boolean = audioReleaseBarrier?.let { it.isDone && runCatching { it.get(); true }.getOrDefault(false) } ?: true
        @Synchronized private fun recordRelease(completion: ListenableFuture<*>) {
            // Never replace an unresolved or failed barrier from an earlier service instance.
            if (ownershipAvailable()) audioReleaseBarrier = completion
        }
        @Synchronized private fun recordRecovery(original: ListenableFuture<*>, recovery: ListenableFuture<*>): Boolean {
            if (!recovery.isDone || runCatching { recovery.get(); false }.getOrDefault(true)) return false
            if (audioReleaseBarrier === recovery) return true
            if (audioReleaseBarrier !== original) return false
            audioReleaseBarrier = recovery
            return true
        }
        private fun watchRecovery(original: ListenableFuture<*>, recovery: ListenableFuture<*>) {
            Futures.whenAllComplete(original, recovery).run({
                if (runCatching { original.get(); false }.getOrDefault(true)) recordRecovery(original, recovery)
            }, com.google.common.util.concurrent.MoreExecutors.directExecutor())
        }
        internal var engineFactoryForTesting: ((PlaybackCoordinator.Engine) -> PlaybackCoordinator.OwnedPlayer)? = null
        internal var eligibilityOutputForTesting: ((Int, Int, Int) -> Boolean)? = null
        internal var shuffleRandomForTesting: (() -> kotlin.random.Random)? = null
        internal fun clearOwnershipForTesting() { audioReleaseBarrier = null }
        /** Called on the main thread; fail closed if the session is not connected. */
        fun acquire(): Boolean {
            LifecycleDiagnostics.record("Native gate acquire locked=$locked service=${instance?.let { System.identityHashCode(it) }}")
            if (locked || !ownershipAvailable()) return false
            if (instance?.coordinator?.let { it.transitioning || it.activeEngine == PlaybackCoordinator.Engine.NATIVE || it.transitionError != null } != false) return false
            val player = instance?.session?.player ?: return false
            locked = true
            player.pause()
            if (player.isPlaying || player.playWhenReady) { locked = false; return false }
            return true
        }
        fun release() { if (!locked) return; locked = false; LifecycleDiagnostics.record("Native gate released"); instance?.resumeAfterDiagnostic() }
    }
    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            Log.d(TAG, "Playback service command received id=${mediaItem?.mediaId ?: "none"}")
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            Log.d(TAG, "ExoPlayer state=${stateName(playbackState)}")
            if (playbackState == Player.STATE_BUFFERING) Log.d(TAG, "ExoPlayer preparation started")
        }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            Log.e(TAG, "ExoPlayer playback exception: ${error.errorCodeName}", error)
        }
    }
    private val diagnosticsTick = object : Runnable {
        override fun run() {
            if (destroyed) return
            var player: Player? = if (::coordinator.isInitialized && !coordinator.transitioning && !selectionPending && coordinator.activeEngine == PlaybackCoordinator.Engine.NATIVE) coordinator.active.player else null
            while (player is ForwardingPlayer) player = player.wrappedPlayer
            val native = (player as? NativeFlacPlayer)?.diagnosticsSnapshot
            val old = PlaybackEngineStatus.mutable.value
            val format = native?.format
            val output = native?.output
            if (old.nativeFormat != format || old.nativeOutput != output) PlaybackEngineStatus.mutable.value = old.copy(nativeFormat = format, nativeOutput = output)
            mainHandler.postDelayed(this, 500)
        }
    }
    private val routeLossReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY || intent.action == UsbManager.ACTION_USB_DEVICE_DETACHED) {
                // Do not unexpectedly continue on the phone speaker after a private route disappears.
                session?.player?.pause()
            }
        }
    }
    override fun onCreate() {
        super.onCreate()
        LifecycleDiagnostics.record("MediaSessionService created identity=${System.identityHashCode(this)}")
        preference = ExperimentalPlaybackPreference(this)
        coordinator = PlaybackCoordinator({ engine ->
            val injected = engineFactoryForTesting?.invoke(engine)?.also { it.player.addListener(playerListener) }
            val owned = injected ?: createPlayer(engine)
            val exposed = if (injected == null || preference.enabled) gateSelection(owned) else owned
            if (engine == PlaybackCoordinator.Engine.NATIVE) {
                exposed.player.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        if (!events.contains(Player.EVENT_PLAYER_ERROR)) return
                        val error = player.playerError ?: return
                        if (destroyed || !::coordinator.isInitialized || coordinator.active !== exposed || coordinator.transitioning || selectionPending) return
                        nativeFailure = error.message ?: error.errorCodeName
                        Log.e(TAG, "Native playback failed; releasing before standard fallback", error)
                        requestId++
                        coordinator.select(PlaybackCoordinator.Engine.STANDARD, forcePrepare = true)
                        updateEngineStatus()
                    }
                })
            }
            exposed
        }, { player -> queuePlayer?.attach(player) ?: session?.setPlayer(if (selectionPending) gatePlayer(player) else player) }, ::recordRelease, { updateEngineStatus() }, { queuePlayer != null }, recovered = ::recordRecovery, watchRecovery = ::watchRecovery)
        val initial = if (preference.enabled) makeQueuePlayer(coordinator.active.player) else coordinator.active.player
        session = MediaSession.Builder(this, initial).setCallback(sessionCallback).build()
        instance = this
        preference.listen(preferenceListener)
        updateEngineStatus()
        mainHandler.post(diagnosticsTick)
        Log.d(TAG, "MediaSessionService initialized")
        ContextCompat.registerReceiver(this, routeLossReceiver, IntentFilter().apply {
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun makeQueuePlayer(player: Player): QueuePlayer {
        coordinator.forgetStandardQueue()
        val q = QueuePlayer(Looper.getMainLooper(), ::selectQueueItem, {
            requestId++; selectionPending = false; coordinator.cancelPendingPlayback()
        }, shuffleRandomForTesting?.invoke() ?: kotlin.random.Random.Default)
        q.attach(player); queuePlayer = q
        return q
    }

    private fun ensureQueuePlayer() {
        if (queuePlayer != null || !::coordinator.isInitialized) return
        val current = session?.player ?: return
        standardShuffle = current.shuffleModeEnabled; standardRepeat = current.repeatMode
        val items = (0 until current.mediaItemCount).map { current.getMediaItemAt(it) }
        val oldOrder = mutableListOf<Int>()
        val timeline = current.currentTimeline
        if (standardShuffle && timeline.windowCount == items.size) {
            var at = timeline.getFirstWindowIndex(true)
            while (at != C.INDEX_UNSET && at !in oldOrder && oldOrder.size < items.size) {
                oldOrder.add(at); at = timeline.getNextWindowIndex(at, Player.REPEAT_MODE_OFF, true)
            }
        }
        val q = makeQueuePlayer(current)
        q.seed(items, current.currentMediaItemIndex, current.currentPosition, current.playWhenReady, current.playbackState != Player.STATE_IDLE, standardShuffle, standardRepeat, oldOrder.takeIf { it.size == items.size && it.isNotEmpty() })
        session?.setPlayer(q)
        q.reselect()
    }

    private fun selectQueueItem(generation: Long, item: MediaItem, positionMs: Long) {
        val request = ++requestId
        selectionPending = true; nativeFailure = null; updateEngineStatus()
        eligibilityExecutor.execute {
            val eligible = eligibility.eligible(item.localConfiguration?.uri)
            mainHandler.post {
                val q = queuePlayer
                if (destroyed || request != requestId || q == null || generation != q.currentGeneration) return@post
                nativeEligible = eligible; eligibilityUri = item.localConfiguration?.uri
                val target = if (preference.enabled && eligible) PlaybackCoordinator.Engine.NATIVE else PlaybackCoordinator.Engine.STANDARD
                selectEngine(target, item, positionMs)
                coordinator.whenSettled {
                    if (destroyed || request != requestId || generation != q.currentGeneration) return@whenSettled
                    if (coordinator.transitionError != null || coordinator.activeEngine != target) {
                        selectionPending = false; q.failed(generation); updateEngineStatus(); return@whenSettled
                    }
                    if (target != if (preference.enabled && eligible) PlaybackCoordinator.Engine.NATIVE else PlaybackCoordinator.Engine.STANDARD) { selectQueueItem(generation, item, q.pendingPosition); return@whenSettled }
                    val engine = coordinator.active.player
                    selectionPending = false
                    engine.setMediaItem(item, q.pendingPosition)
                    if (q.wantsPrepare) engine.prepare()
                    engine.playWhenReady = q.wantsPlay
                    q.selected(generation); updateEngineStatus()
                }
            }
        }
    }

    private fun restoreStandardQueue() {
        val q = queuePlayer ?: return
        requestId++; selectionPending = false
        val item = q.currentItems.getOrNull(q.currentIndex)
        selectEngine(PlaybackCoordinator.Engine.STANDARD, item, q.currentPosition)
        coordinator.whenSettled {
            if (destroyed || preference.enabled || queuePlayer !== q) return@whenSettled
            if (coordinator.transitionError != null || coordinator.activeEngine != PlaybackCoordinator.Engine.STANDARD) {
                q.failed(q.currentGeneration); updateEngineStatus(); return@whenSettled
            }
            val items = q.currentItems; val index = q.currentIndex; val position = q.currentPosition
            val play = q.wantsPlay; val prepared = q.wantsPrepare
            val shuffleOrder = q.currentShuffleOrder
            val player = coordinator.active.player
            q.close(); queuePlayer = null
            if (items.isNotEmpty() && index in items.indices) player.setMediaItems(items, index, position)
            var unwrapped: Player = player
            while (unwrapped is ForwardingPlayer) unwrapped = unwrapped.wrappedPlayer
            if (unwrapped is ExoPlayer && shuffleOrder.size == items.size) unwrapped.setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(shuffleOrder.toIntArray(), 0L))
            player.shuffleModeEnabled = q.shuffleModeEnabled; player.repeatMode = q.repeatMode
            if (prepared && items.isNotEmpty()) player.prepare()
            player.playWhenReady = play && items.isNotEmpty()
            session?.setPlayer(player); updateEngineStatus()
        }
    }

    private fun updateEngineStatus(error: String? = null) {
        if (!::coordinator.isInitialized || !::preference.isInitialized) return
        if (error != null) nativeFailure = error
        val blocked = !ownershipAvailable() && !coordinator.transitioning
        PlaybackEngineStatus.mutable.value = EngineStatus(
            requested = if (preference.enabled) "Native libFLAC + AudioTrack" else "Media3 ExoPlayer",
            actual = if (coordinator.transitioning) "Switching engine" else if (blocked || coordinator.transitionError != null) "Native playback unavailable" else if (coordinator.activeEngine == PlaybackCoordinator.Engine.NATIVE) "Native libFLAC + AudioTrack" else "Media3 ExoPlayer",
            transition = if (coordinator.transitioning || selectionPending) "Switching engine" else if (blocked || coordinator.transitionError != null || (preference.enabled && (nativeEligible == false || nativeFailure != null))) "Native playback unavailable" else "Ready",
            error = if (blocked || coordinator.transitionError != null) "Playback cleanup was not confirmed${coordinator.transitionError?.message?.let { ": $it" } ?: ""}. Restart Aurora before retrying." else if (preference.enabled) nativeFailure ?: if (nativeEligible == false) "Native playback is unavailable for this source or output configuration." else null else null
        )
    }

    private fun gateSelection(owned: PlaybackCoordinator.OwnedPlayer): PlaybackCoordinator.OwnedPlayer {
        return PlaybackCoordinator.OwnedPlayer(gatePlayer(owned.player), owned.release, owned.recovery)
    }
    private fun gatePlayer(player: Player): Player {
        return object : ForwardingPlayer(player) {
            override fun prepare() { if (selectionPending) pendingPrepare = true else super.prepare() }
            override fun play() { if (selectionPending) pendingPlay = true else super.play() }
            override fun pause() { if (selectionPending) pendingPlay = false; super.pause() }
            override fun setPlayWhenReady(playWhenReady: Boolean) {
                if (selectionPending) { pendingPlay = playWhenReady; if (!playWhenReady) super.setPlayWhenReady(false) }
                else super.setPlayWhenReady(playWhenReady)
            }
            override fun stop() {
                if (selectionPending) { requestId++; selectionPending = false; pendingPlay = false; pendingPrepare = false }
                super.stop()
            }
        }
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            // Keep the app, Android-trusted media controllers and the media notification working;
            // unrelated applications must not inherit the player's library permissions.
            if (controller.uid != android.os.Process.myUid() && !controller.isTrusted && !session.isMediaNotificationController(controller)) {
                Log.w(TAG, "Rejected untrusted media controller")
                return MediaSession.ConnectionResult.reject()
            }
            return super.onConnect(session, controller)
        }
        override fun onSetMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            if (queuePlayer != null) return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
            val index = startIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
            val selected = mediaItems.getOrNull(index)
            val request = ++requestId
            nativeFailure = null; nativeEligible = null; eligibilityUri = null
            coordinator.rememberStandardQueue(mediaItems)
            if (!preference.enabled) {
                selectionPending = false
                return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
            }
            selectionPending = true; pendingPrepare = false; pendingPlay = false
            session.player.pause()
            updateEngineStatus()
            eligibilityExecutor.execute {
                val eligible = eligibility.eligible(selected?.localConfiguration?.uri)
                mainHandler.post {
                    if (destroyed || request != requestId) return@post
                    nativeEligible = eligible; eligibilityUri = selected?.localConfiguration?.uri
                    fun selectTarget() {
                        val target = if (preference.enabled && eligible) PlaybackCoordinator.Engine.NATIVE else PlaybackCoordinator.Engine.STANDARD
                        selectEngine(target, selected, startPositionMs)
                        coordinator.whenSettled {
                            if (destroyed || request != requestId) return@whenSettled
                            if (coordinator.transitionError != null) { selectionPending = false; updateEngineStatus(); return@whenSettled }
                            if (coordinator.activeEngine != target) { selectionPending = false; nativeFailure = "Close the native playback test before switching engines."; updateEngineStatus(); return@whenSettled }
                            if (target != if (preference.enabled && eligible) PlaybackCoordinator.Engine.NATIVE else PlaybackCoordinator.Engine.STANDARD) { selectTarget(); return@whenSettled }
                            selectionPending = false
                            val current = session.player
                            if (pendingPrepare && current.playbackState == Player.STATE_IDLE) current.prepare()
                            if (pendingPlay) current.play() else current.pause()
                            updateEngineStatus()
                        }
                    }
                    selectTarget()
                }
            }
            val items = if (coordinator.activeEngine == PlaybackCoordinator.Engine.NATIVE && selected != null) listOf(selected) else mediaItems
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(items, if (items.size == mediaItems.size) startIndex else 0, startPositionMs))
        }
    }

    private fun applyPreferenceToCurrentItem() {
        val request = ++requestId
        val item = session?.player?.currentMediaItem
        if (!preference.enabled || item == null) { selectEngine(PlaybackCoordinator.Engine.STANDARD); updateEngineStatus(); return }
        if (eligibilityUri == item.localConfiguration?.uri && nativeEligible != null) {
            selectEngine(if (nativeEligible == true) PlaybackCoordinator.Engine.NATIVE else PlaybackCoordinator.Engine.STANDARD)
            updateEngineStatus(); return
        }
        eligibilityExecutor.execute {
            val eligible = eligibility.eligible(item.localConfiguration?.uri)
            mainHandler.post {
                if (!destroyed && request == requestId && !selectionPending) {
                    nativeEligible = eligible; eligibilityUri = item.localConfiguration?.uri; nativeFailure = null
                    selectEngine(if (preference.enabled && eligible) PlaybackCoordinator.Engine.NATIVE else PlaybackCoordinator.Engine.STANDARD)
                    updateEngineStatus()
                }
            }
        }
    }

    private fun resumeAfterDiagnostic() {
        val q = queuePlayer
        if (q != null && q.currentItems.isNotEmpty()) q.reselect() else applyPreferenceToCurrentItem()
    }

    /** Internal selection point for integration tests and a future settings policy. */
    internal fun selectEngine(engine: PlaybackCoordinator.Engine, selection: MediaItem? = null, positionMs: Long = C.TIME_UNSET) {
        if (!locked && (coordinator.transitioning || ownershipAvailable())) coordinator.select(engine, selection, positionMs)
        else if (locked) { nativeFailure = "Close the native playback test before switching engines."; updateEngineStatus() }
    }

    private fun createPlayer(engine: PlaybackCoordinator.Engine): PlaybackCoordinator.OwnedPlayer {
        val player: Player = if (engine == PlaybackCoordinator.Engine.NATIVE) NativeFlacPlayer(this) else ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            repeatMode = Player.REPEAT_MODE_OFF
        }
        player.addListener(playerListener)
        val gatedPlayer = object : ForwardingPlayer(player) {
            private fun canPlay(): Boolean = !locked && ownershipAvailable() && (engine != PlaybackCoordinator.Engine.NATIVE || audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            override fun play() { if (canPlay()) super.play() else Log.w(TAG, "Playback blocked: audio focus or diagnostic ownership") }
            override fun pause() { if (::coordinator.isInitialized) coordinator.cancelPendingPlayback(); super.pause() }
            override fun setPlayWhenReady(playWhenReady: Boolean) { if (!playWhenReady && ::coordinator.isInitialized) coordinator.cancelPendingPlayback(); if (!playWhenReady || canPlay()) super.setPlayWhenReady(playWhenReady) }
            override fun stop() { if (::coordinator.isInitialized) coordinator.cancelPendingPlayback(); super.stop() }
            override fun setMediaItems(mediaItems: List<androidx.media3.common.MediaItem>, startIndex: Int, startPositionMs: Long) {
                if (engine == PlaybackCoordinator.Engine.NATIVE && mediaItems.isNotEmpty()) super.setMediaItems(listOf(mediaItems[startIndex.coerceIn(0, mediaItems.lastIndex)]), 0, startPositionMs)
                else super.setMediaItems(mediaItems, startIndex, startPositionMs)
            }
            override fun setMediaItems(mediaItems: List<androidx.media3.common.MediaItem>) {
                super.setMediaItems(if (engine == PlaybackCoordinator.Engine.NATIVE) mediaItems.take(1) else mediaItems)
            }
            override fun setMediaItems(mediaItems: List<androidx.media3.common.MediaItem>, resetPosition: Boolean) {
                super.setMediaItems(if (engine == PlaybackCoordinator.Engine.NATIVE) mediaItems.take(1) else mediaItems, resetPosition)
            }
        }
        return PlaybackCoordinator.OwnedPlayer(gatedPlayer, {
            player.removeListener(playerListener)
            player.release()
            if (player is NativeFlacPlayer) { audioManager.abandonAudioFocusRequest(focusRequest); player.releaseCompletion }
            else Futures.immediateVoidFuture()
        }, if (player is NativeFlacPlayer) { { player.ownershipRecovery } } else null)
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        Log.d(TAG, "MediaSessionService received controller connection")
        return session
    }
    override fun onTaskRemoved(rootIntent: Intent?) { LifecycleDiagnostics.record("MediaSessionService task removed identity=${System.identityHashCode(this)} playWhenReady=${session?.player?.playWhenReady}"); if (session?.player?.playWhenReady != true) stopSelf() }
    override fun onDestroy() {
        LifecycleDiagnostics.record("MediaSessionService destroyed identity=${System.identityHashCode(this)}")
        Log.d(TAG, "MediaSessionService destroyed")
        unregisterReceiver(routeLossReceiver)
        destroyed = true; mainHandler.removeCallbacks(diagnosticsTick); requestId++; preference.unlisten(preferenceListener); eligibilityExecutor.shutdownNow()
        coordinator.close()
        queuePlayer?.close(); queuePlayer = null
        session?.release()
        session = null
        instance = null
        PlaybackEngineStatus.mutable.value = EngineStatus(requested = if (preference.enabled) "Native libFLAC + AudioTrack" else "Media3 ExoPlayer")
        super.onDestroy()
    }

    private fun stateName(state: Int) = when (state) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> "UNKNOWN($state)"
    }
}
