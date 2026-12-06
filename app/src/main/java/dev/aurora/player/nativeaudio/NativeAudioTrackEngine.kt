package dev.aurora.player.nativeaudio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.util.Log
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

data class PcmFormat(val rate: Int, val bits: Int, val channels: Int) {
    val frameBytes get() = channels * (bits / 8)
    init { require(rate > 0 && bits in listOf(16, 24) && channels in 1..2) { "Unsupported PCM format: $this" } }
}

interface StreamingDecoder : Closeable {
    val format: PcmFormat
    fun read(bytes: Int): ByteArray
    fun seek(frame: Long)
}

interface StreamingOutput : Closeable {
    fun play()
    fun pause()
    fun flush()
    fun write(data: ByteArray, offset: Int, size: Int): Int
    fun presentedFrames(): Long
    /** Runtime observations only; absent for outputs that cannot expose them. */
    fun diagnostics(): NativeOutputDiagnostics? = null
    /** Completes only after a previously failed mixer-only cleanup is confirmed. */
    fun cleanupRecovery(): ListenableFuture<Void>? = null
}

data class NativeOutputDiagnostics(val sampleRateHz: Int, val encoding: String, val channelCount: Int,
    val bufferFrames: Int, val underrunCount: Int?, val routedDeviceName: String?, val routedDeviceType: String?, val routedDeviceId: Int? = null, val mixerReport: UsbMixerReport = UsbMixerReport(UsbMixerPhase.DISABLED))

enum class NativePlaybackState { IDLE, INITIALIZING, PLAYING, PAUSED, SEEKING, COMPLETED, STOPPED, ERROR, RELEASED }
data class NativePlaybackSnapshot(val state: NativePlaybackState = NativePlaybackState.IDLE, val format: PcmFormat? = null,
    val writtenFrames: Long = 0, val presentedFrames: Long = 0, val error: String? = null, val operationId: Long = 0, val completedSeekId: Long = 0, val output: NativeOutputDiagnostics? = null)

/** Isolated experimental engine. The caller must stop Media3 before starting it. */
class NativeAudioTrackEngine(
    private val decoderFactory: (String) -> StreamingDecoder,
    private val outputFactory: (PcmFormat) -> StreamingOutput
) : Closeable {
    private sealed interface Command {
        data class Open(val uri: String, val play: Boolean, val id: Long) : Command
        data object Pause : Command
        data object Play : Command
        data class Seek(val frame: Long, val id: Long) : Command
        data object Stop : Command
        data object Release : Command
    }
    private val commands = LinkedBlockingQueue<Command>()
    @Volatile var snapshot = NativePlaybackSnapshot(); private set
    @Volatile private var closed = false
    @Volatile private var cleanupFailure: Exception? = null
    val ownershipRecovery = SettableFuture.create<Void>()
    private var nextOperationId = 0L
    private var nextSeekId = 0L
    @Volatile private var activeOperationId = 0L
    private val worker = Thread(::run, "AuroraNativeAudio").apply { start() }
    @Synchronized private fun submit(command: Command) {
        check(!closed) { "Engine released" }
        when (command) {
            is Command.Seek -> commands.removeAll { it is Command.Seek }
            is Command.Open -> { activeOperationId = command.id; commands.clear() }
            Command.Stop -> { activeOperationId = 0; commands.clear() }
            Command.Pause, Command.Play -> commands.removeAll { it == Command.Pause || it == Command.Play }
            else -> Unit
        }
        commands.offer(command)
    }
    @Synchronized fun open(uri: String, play: Boolean = true): Long { val id = ++nextOperationId; submit(Command.Open(uri, play, id)); return id }
    fun pause() = submit(Command.Pause)
    fun play() = submit(Command.Play)
    @Synchronized fun seekToFrame(frame: Long): Long { require(frame >= 0); val id = ++nextSeekId; submit(Command.Seek(frame, id)); return id }
    fun stop() = submit(Command.Stop)
    @Synchronized override fun close() { if (!closed) { closed = true; activeOperationId = 0; commands.clear(); commands.offer(Command.Release) } }

    /** Wait for decoder and AudioTrack cleanup before handing audio ownership to another engine.
     * Call from a background thread, never the main thread. False means ownership is not safe to transfer.
     */
    fun releaseFailure(): String? = cleanupFailure?.message ?: snapshot.error

    fun awaitRelease(timeoutMs: Long): Boolean {
        require(timeoutMs > 0)
        worker.join(timeoutMs)
        return !worker.isAlive && snapshot.state == NativePlaybackState.RELEASED && snapshot.error == null && cleanupFailure == null
    }

    private fun run() {
        var decoder: StreamingDecoder? = null
        var output: StreamingOutput? = null
        var retryMixerOutput: StreamingOutput? = null
        var resourceOperationId = 0L
        var lastOpenedUri: String? = null
        var pending = ByteArray(0)
        var offset = 0
        var written = 0L
        var base = 0L
        var draining = false
        var zeroWrites = 0
        var drainProgressNs = 0L
        var lastDrainedFrames = -1L
        var lastDiagnosticsNs = 0L
        fun diagnostics(sink: StreamingOutput): NativeOutputDiagnostics? {
            val now = System.nanoTime()
            if (now - lastDiagnosticsNs >= TimeUnit.MILLISECONDS.toNanos(500)) {
                lastDiagnosticsNs = now
                return runCatching { sink.diagnostics() }.getOrNull()
            }
            return snapshot.output
        }
        fun release() {
            val oldOutput = output; val oldDecoder = decoder
            output = null; decoder = null; pending = ByteArray(0); offset = 0
            var failure: Exception? = null
            fun failed(stage: String, e: Exception) {
                val wrapped = IOException("$stage cleanup failed (operation $resourceOperationId): ${e.message}", e)
                if (failure == null) failure = wrapped else failure!!.addSuppressed(wrapped)
            }
            // Only a mixer-only failure is retryable: the AudioTrack has already been
            // released. Never retry or erase a failure in another cleanup stage.
            retryMixerOutput?.let { pendingOutput ->
                try { pendingOutput.close(); retryMixerOutput = null; cleanupFailure = null }
                catch (e: Exception) { if (e !is UnsafeMixerCleanupException) retryMixerOutput = null; failed(if (e is UnsafeMixerCleanupException) "USB mixer preference" else "AudioTrack release", e) }
            }
            try { oldOutput?.pause(); oldOutput?.flush() } catch (e: Exception) { failed("AudioTrack pause/flush", e) }
            try { oldOutput?.close() } catch (e: Exception) {
                if (e is UnsafeMixerCleanupException && failure == null) retryMixerOutput = oldOutput
                failed(if (e is UnsafeMixerCleanupException) "USB mixer preference" else "AudioTrack release", e)
            }
            try { oldDecoder?.close() } catch (e: Exception) { failed("Decoder release", e); retryMixerOutput = null }
            if (failure != null) { cleanupFailure = failure; throw failure!! }
        }
        try {
            while (true) {
                try {
                    val active = snapshot.state == NativePlaybackState.PLAYING
                    val command = if (active) commands.poll() else commands.poll(100, TimeUnit.MILLISECONDS)
                    when (command) {
                        is Command.Open -> {
                            snapshot = NativePlaybackSnapshot(NativePlaybackState.INITIALIZING, operationId = command.id)
                            if (cleanupFailure != null && retryMixerOutput == null) throw IOException("Cannot open: previous native cleanup failed", cleanupFailure)
                            try { release() } catch (first: Exception) {
                                // A mixer-only failure can be retried without reviving output.
                                // Do not open a decoder or track until the retry confirms cleanup.
                                if (retryMixerOutput == null) throw first
                                runCatching { Log.w("AURORA_AUDIO", "Retrying USB mixer cleanup before native format transition", first) }
                                try { release() } catch (second: Exception) { second.addSuppressed(first); throw second }
                            }
                            resourceOperationId = command.id
                            decoder = decoderFactory(command.uri)
                            val format = decoder!!.format
                            output = outputFactory(format)
                            written = 0; base = 0; draining = false; zeroWrites = 0; lastDiagnosticsNs = 0
                            val accepted = synchronized(this) {
                                if (activeOperationId != command.id || closed) false else {
                                    lastOpenedUri = command.uri
                                    if (command.play) output!!.play()
                                    snapshot = NativePlaybackSnapshot(if (command.play) NativePlaybackState.PLAYING else NativePlaybackState.PAUSED, format, operationId = command.id)
                                    true
                                }
                            }
                            if (!accepted) { release(); continue }
                            runCatching { Log.i("AURORA_AUDIO", "Native AudioTrack started: $format") }
                        }
                        Command.Pause -> if (active) { output?.pause(); snapshot = snapshot.copy(state = NativePlaybackState.PAUSED, output = runCatching { output?.diagnostics() }.getOrNull()) }
                        Command.Play -> if (snapshot.state == NativePlaybackState.PAUSED) { output?.play(); snapshot = snapshot.copy(state = NativePlaybackState.PLAYING) }
                        is Command.Seek -> if (decoder != null && output != null) {
                            val resume = snapshot.state == NativePlaybackState.PLAYING
                            val seekOperation = snapshot.operationId
                            snapshot = snapshot.copy(state = NativePlaybackState.SEEKING)
                            output!!.pause(); output!!.flush(); pending = ByteArray(0); offset = 0
                            decoder!!.seek(command.frame); base = command.frame; written = 0; draining = false; zeroWrites = 0
                            synchronized(this) {
                                if (!closed && activeOperationId == seekOperation) {
                                    val shouldResume = resume && !commands.contains(Command.Pause)
                                    if (shouldResume) output!!.play()
                                    snapshot = snapshot.copy(state = if (shouldResume) NativePlaybackState.PLAYING else NativePlaybackState.PAUSED, writtenFrames = 0, presentedFrames = base, completedSeekId = command.id)
                                }
                            }
                        } else if (snapshot.state == NativePlaybackState.COMPLETED && lastOpenedUri != null) {
                            val seekOperation = snapshot.operationId
                            snapshot = snapshot.copy(state = NativePlaybackState.SEEKING)
                            decoder = decoderFactory(lastOpenedUri!!)
                            val format = decoder!!.format
                            output = outputFactory(format)
                            pending = ByteArray(0); offset = 0
                            decoder!!.seek(command.frame); base = command.frame; written = 0; draining = false; zeroWrites = 0; lastDiagnosticsNs = 0
                            synchronized(this) {
                                if (!closed && activeOperationId == seekOperation) {
                                    val shouldResume = commands.contains(Command.Play) && !commands.contains(Command.Pause)
                                    if (shouldResume) output!!.play()
                                    snapshot = snapshot.copy(state = if (shouldResume) NativePlaybackState.PLAYING else NativePlaybackState.PAUSED, format = format, writtenFrames = 0, presentedFrames = base, completedSeekId = command.id)
                                }
                            }
                        }
                        Command.Stop -> { lastOpenedUri = null; release(); draining = false; snapshot = NativePlaybackSnapshot(NativePlaybackState.STOPPED) }
                        Command.Release -> {
                            lastOpenedUri = null
                            try {
                                try { release() } catch (first: Exception) {
                                    // A released AudioTrack with an unresolved mixer lease may
                                    // be reconciled once more before deciding the barrier result.
                                    if (retryMixerOutput == null) throw first
                                    try { release() } catch (second: Exception) { second.addSuppressed(first); throw second }
                                }
                                snapshot = NativePlaybackSnapshot(NativePlaybackState.RELEASED)
                            } catch (e: Exception) {
                                snapshot = NativePlaybackSnapshot(NativePlaybackState.RELEASED, error = "Cleanup failed: ${e.message}")
                            }
                            return
                        }
                        null -> if (active) {
                            val format = snapshot.format!!
                            val sink = output!!
                            if (draining) {
                                val played = sink.presentedFrames().coerceAtMost(written)
                                snapshot = snapshot.copy(presentedFrames = base + played, output = diagnostics(sink))
                                if (played >= written) { release(); snapshot = snapshot.copy(state = NativePlaybackState.COMPLETED, output = null) }
                                else {
                                    if (played != lastDrainedFrames) { lastDrainedFrames = played; drainProgressNs = System.nanoTime() }
                                    else if (System.nanoTime() - drainProgressNs > TimeUnit.SECONDS.toNanos(10)) throw IOException("AudioTrack drain stalled")
                                    Thread.sleep(10)
                                }
                            } else {
                                if (offset == pending.size) {
                                    val readSize = (32768 / format.frameBytes) * format.frameBytes
                                    pending = decoder!!.read(readSize); offset = 0
                                    if (pending.isEmpty()) { draining = true; lastDrainedFrames = -1; drainProgressNs = System.nanoTime(); continue }
                                    if (pending.size % format.frameBytes != 0) throw IOException("Decoder returned a partial PCM frame")
                                }
                                val count = sink.write(pending, offset, pending.size - offset)
                                if (count < 0) throw IOException("AudioTrack write failed: $count")
                                if (count == 0) { snapshot = snapshot.copy(output = diagnostics(sink)); if (++zeroWrites > 500) throw IOException("AudioTrack made no progress"); Thread.sleep(10) }
                                else {
                                    if (count > pending.size - offset || count % format.frameBytes != 0) throw IOException("Unaligned AudioTrack write: $count")
                                    zeroWrites = 0; offset += count; written += count / format.frameBytes
                                    snapshot = snapshot.copy(writtenFrames = written, presentedFrames = base + sink.presentedFrames().coerceAtMost(written), output = diagnostics(sink))
                                }
                            }
                        }
                    }
                } catch (error: Exception) {
                    runCatching { Log.e("AURORA_AUDIO", "Native playback failure", error) }
                    if (error is UnsafeMixerCleanupException) cleanupFailure = error
                    // Publish failure before cleanup: cleanup may block, and the owner must be
                    // able to start its asynchronous release timeout without transferring audio.
                    snapshot = snapshot.copy(state = NativePlaybackState.ERROR, error = error.message ?: error.javaClass.simpleName, output = null)
                    try { release() } catch (cleanup: Exception) { error.addSuppressed(cleanup) }
                }
            }
        } finally {
            try { release() } catch (error: Exception) { runCatching { Log.e("AURORA_AUDIO", "Final native cleanup failed", error) } }
            val failure = cleanupFailure
            val pendingRecovery = retryMixerOutput?.cleanupRecovery()
            when {
                failure == null -> ownershipRecovery.set(null)
                pendingRecovery != null -> pendingRecovery.addListener({
                    try { pendingRecovery.get(); ownershipRecovery.set(null) }
                    catch (error: Exception) { ownershipRecovery.setException(error.cause ?: error) }
                }, MoreExecutors.directExecutor())
                else -> ownershipRecovery.setException(failure)
            }
        }
    }

    companion object {
        fun create(context: Context): NativeAudioTrackEngine {
            val app = context.applicationContext
            return NativeAudioTrackEngine({ value ->
                val uri = Uri.parse(value)
                require(uri.scheme == "content" || uri.scheme == "file") { "Unsupported URI" }
                val descriptor = app.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("Cannot open FLAC")
                val native = descriptor.use(NativeFlacDecoder::open)
                try {
                    val f = native.format
                    val pcm = PcmFormat(f.sampleRateHz ?: 0, f.bitDepth ?: 0, f.channels ?: 0)
                    object : StreamingDecoder {
                        override val format = pcm
                        override fun read(bytes: Int) = native.read(bytes)
                        override fun seek(frame: Long) { native.seekToSample(frame) }
                        override fun close() = native.close()
                    }
                } catch (e: Exception) { native.close(); throw e }
            }, { format -> AndroidTrackOutput(app, format) })
        }
    }
}

private class AndroidTrackOutput(context: Context, private val format: PcmFormat) : StreamingOutput {
    private val track: AudioTrack
    private var lastHead = 0L
    private var wraps = 0L
    private val manager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val requested = UsbMixerPreference(context).enabled
    private val mixer = if (USB_MIXER_PLAYBACK_AVAILABLE && requested && Build.VERSION.SDK_INT >= 34) AndroidUsbMixer(context, attributes) else null
    private val mixerReport = java.util.concurrent.atomic.AtomicReference(UsbMixerReport(if (!USB_MIXER_PLAYBACK_AVAILABLE) UsbMixerPhase.TEMPORARILY_UNAVAILABLE else if (!requested) UsbMixerPhase.DISABLED else if (Build.VERSION.SDK_INT < 34) UsbMixerPhase.ANDROID_UNSUPPORTED else UsbMixerPhase.NO_USB_ROUTE))
    @Volatile private var mixerLease: MixerLease<android.media.AudioDeviceInfo>? = null
    @Volatile private var mixerDeviceId: Int? = null
    private var callback: android.media.AudioDeviceCallback? = null
    private val callbackLock = Any()
    private val outputClosed = java.util.concurrent.atomic.AtomicBoolean(false)
    private var trackReleaseFailure: Exception? = null
    private val closeCleanupFinished = java.util.concurrent.atomic.AtomicBoolean(false)
    private val cleanupRecovered = SettableFuture.create<Void>()
    init {
        val mask = if (format.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val encoding = when (format.bits) {
            16 -> AudioFormat.ENCODING_PCM_16BIT
            24 -> if (Build.VERSION.SDK_INT >= 31) AudioFormat.ENCODING_PCM_24BIT_PACKED else throw IOException("Packed 24-bit PCM requires Android 12 or later")
            else -> throw IOException("Unsupported PCM depth")
        }
        val minimum = AudioTrack.getMinBufferSize(format.rate, mask, encoding)
        if (minimum <= 0) throw IOException("Unsupported AudioTrack configuration ($minimum)")
        val size = ((maxOf(minimum * 2, 32768) + format.frameBytes - 1) / format.frameBytes) * format.frameBytes
        if (Build.VERSION.SDK_INT >= 34 && mixer != null && requested) {
            mixerLease = acquirePlaybackUsbMixer(true, format, mixer) { mixerReport.set(it) }
            mixerDeviceId = mixerLease?.device?.id ?: runCatching { mixer?.selectedUsb()?.id }.getOrNull()
        }
        val created = try {
            AudioTrack.Builder().setAudioAttributes(attributes)
                .setAudioFormat(AudioFormat.Builder().setEncoding(encoding).setSampleRate(format.rate).setChannelMask(mask).build())
                .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(size).build()
        } catch (e: Exception) { cleanupMixerOrThrow(e); throw e }
        if (created.state != AudioTrack.STATE_INITIALIZED) {
            created.release(); val failure = IOException("AudioTrack initialization failed")
            cleanupMixerOrThrow(failure); throw failure
        }
        track = created
        if (Build.VERSION.SDK_INT >= 34 && mixer != null && requested) {
            val deviceCallback = object : android.media.AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<android.media.AudioDeviceInfo>) = deviceChanged()
                override fun onAudioDevicesRemoved(removedDevices: Array<android.media.AudioDeviceInfo>) = deviceChanged()
            }
            callback = deviceCallback
            try {
                manager.registerAudioDeviceCallback(deviceCallback, null)
                track.addOnRoutingChangedListener({ verifyMixerRoute(deviceEvent = false) }, null)
            } catch (e: Exception) {
                runCatching { manager.unregisterAudioDeviceCallback(deviceCallback) }
                callback = null
                try { cleanupMixerOrThrow(e) } catch (unsafe: UnsafeMixerCleanupException) {
                    track.release()
                    throw unsafe
                }
                mixerReport.updateAndGet { it.copy(phase = UsbMixerPhase.API_ERROR, detail = "Could not monitor route changes") }
            }
        }
        Log.i("AURORA_AUDIO", "AudioTrack requested $format, buffer=$size")
    }
    private fun cleanupMixerOrThrow(cause: Exception? = null) {
        mixerLease?.close()
        if (mixerLease?.isActive() == true) throw UnsafeMixerCleanupException(cause, mixerLease?.device?.id, mixerReport.get().unresolvedCleanupError)
    }
    private fun unregisterDeviceCallback() {
        synchronized(callbackLock) {
            callback?.let { manager.unregisterAudioDeviceCallback(it); callback = null }
        }
    }
    private fun deviceChanged() {
        if (!outputClosed.get()) { verifyMixerRoute(deviceEvent = true); return }
        if (!closeCleanupFinished.get()) return
        val lease = mixerLease ?: return
        if (!lease.needsReconciliation()) return
        // Retry only the original owned endpoint. A new endpoint's preference is never cleared.
        lease.clearForRouteChange()
        if (!lease.isActive()) {
            runCatching { unregisterDeviceCallback() }
                .onFailure { Log.w("AURORA_AUDIO", "Unable to unregister mixer reconciliation callback", it) }
            if (trackReleaseFailure == null) cleanupRecovered.set(null)
        }
    }
    private fun verifyMixerRoute(deviceEvent: Boolean) {
        if (Build.VERSION.SDK_INT < 34 || outputClosed.get()) return
        val route = runCatching { mixer?.route() }.getOrNull()
        val selectedId = route?.device?.id
        val routed = runCatching { if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.routedDevice?.id else null }.getOrNull()
        if (outputClosed.get()) return
        val lease = mixerLease
        if (shouldReconcileMixer(mixerDeviceId, selectedId, routed, lease?.needsReconciliation() == true, deviceEvent)) {
            if (outputClosed.get()) return
            if (lease?.isActive() == true) lease.clearForRouteChange()
            else mixerReport.set(UsbMixerReport(route?.unavailable?.takeIf { selectedId == null } ?: UsbMixerPhase.ROUTE_CHANGED_REOPEN_REQUIRED,
                detail = "Route changed; mixer negotiation resumes when native output is reopened"))
            mixerDeviceId = selectedId
        }
    }
    override fun play() = track.play()
    override fun pause() = track.pause()
    override fun flush() { track.flush(); lastHead = 0; wraps = 0 }
    override fun write(data: ByteArray, offset: Int, size: Int) = track.write(data, offset, size, AudioTrack.WRITE_NON_BLOCKING)
    override fun presentedFrames(): Long { val head = track.playbackHeadPosition.toLong() and 0xffffffffL; if (head < lastHead) wraps += 1L shl 32; lastHead = head; return wraps + head }
    override fun diagnostics(): NativeOutputDiagnostics? = runCatching {
        val routed = if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.routedDevice else null
        val type = when (routed?.type) {
            android.media.AudioDeviceInfo.TYPE_USB_DEVICE, android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "USB audio"
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLE_HEADSET, android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth"
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_LINE_ANALOG -> "Wired audio"
            android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
            null -> null
            else -> "Audio output"
        }
        val encoding = when (track.format.encoding) { AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"; AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit packed"; else -> "Unknown" }
        NativeOutputDiagnostics(track.sampleRate, encoding, track.channelCount, track.bufferSizeInFrames, track.underrunCount,
            routed?.productName?.toString()?.takeIf { it.isNotBlank() }, type, routed?.id,
            currentMixerReport())
    }.getOrNull()
    private fun currentMixerReport(): UsbMixerReport {
        val lease = mixerLease
        val current = mixerReport.get()
        if (Build.VERSION.SDK_INT >= 34 && lease?.isActive() == true && current.phase in setOf(UsbMixerPhase.REQUEST_ACCEPTED, UsbMixerPhase.PREFERENCE_CONFIRMED)) {
            val observed = runCatching { mixer?.preferenceObserved(lease.device, format) == true }
            val updated = if (observed.isSuccess) current.copy(phase = if (observed.getOrDefault(false)) UsbMixerPhase.PREFERENCE_CONFIRMED else UsbMixerPhase.REQUEST_ACCEPTED)
                else current.copy(phase = UsbMixerPhase.API_ERROR, detail = "Could not confirm Android preference")
            mixerReport.compareAndSet(current, updated)
        }
        return mixerReport.get()
    }
    override fun cleanupRecovery(): ListenableFuture<Void> = cleanupRecovered
    @Synchronized override fun close() {
        val firstClose = outputClosed.compareAndSet(false, true)
        if (firstClose) {
            try { track.release() } catch (error: Exception) { trackReleaseFailure = error }
        }
        var failure: Exception? = trackReleaseFailure
        try { cleanupMixerOrThrow() } catch (error: Exception) {
            if (failure == null) failure = error else failure.addSuppressed(error)
        } finally { closeCleanupFinished.set(true) }
        // Retain only the device callback while a preference is unresolved; it retries the
        // original endpoint on reconnection. The already-failed ownership barrier stays closed.
        if (mixerLease?.needsReconciliation() != true) {
            try { unregisterDeviceCallback() } catch (error: Exception) {
                if (failure == null) failure = error else failure.addSuppressed(error)
            }
        }
        if (failure == null) cleanupRecovered.set(null)
        failure?.let { throw it }
    }
}
