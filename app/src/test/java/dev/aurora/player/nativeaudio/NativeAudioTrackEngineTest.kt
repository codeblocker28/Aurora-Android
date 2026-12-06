package dev.aurora.player.nativeaudio

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class NativeAudioTrackEngineTest {
    private class Decoder(override val format: PcmFormat = PcmFormat(48000, 24, 2)) : StreamingDecoder {
        var reads = 0
        var closed = false
        var seek = -1L
        override fun read(bytes: Int): ByteArray = if (reads++ == 0) ByteArray(format.frameBytes * 4) { it.toByte() } else byteArrayOf()
        override fun seek(frame: Long) { seek = frame; reads = 0 }
        override fun close() { closed = true }
    }
    private class Output : StreamingOutput {
        val writes = CopyOnWriteArrayList<Byte>()
        var closed = false
        var zero = true
        var fail = false
        var frames = 0L
        override fun play() {}
        override fun pause() {}
        override fun flush() { frames = 0 }
        override fun write(data: ByteArray, offset: Int, size: Int): Int {
            if (fail) return -6
            if (zero) { zero = false; return 0 }
            val n = minOf(6, size); writes.addAll(data.slice(offset until offset + n)); frames += n / 6; return n
        }
        override fun presentedFrames() = frames
        override fun close() { closed = true }
    }
    private fun await(predicate: () -> Boolean) { val end = System.nanoTime() + 3_000_000_000L; while (!predicate()) { if (System.nanoTime() > end) fail("Timed out"); Thread.sleep(5) } }
    @Test fun failedCleanupBlocksSubsequentOpen() {
        val opens = java.util.concurrent.atomic.AtomicInteger()
        val output = object : StreamingOutput {
            override fun play() {}; override fun pause() {}; override fun flush() {}
            override fun write(data: ByteArray, offset: Int, size: Int) = -1
            override fun presentedFrames() = 0L
            override fun close() { throw IOException("release failed") }
        }
        val engine = NativeAudioTrackEngine({ opens.incrementAndGet(); Decoder() }, { output })
        try {
            engine.open("first"); await { engine.snapshot.state == NativePlaybackState.ERROR }
            val next = engine.open("second")
            await { engine.snapshot.state == NativePlaybackState.ERROR && engine.snapshot.operationId == next }
            assertEquals(1, opens.get())
            assertTrue(engine.snapshot.error!!.contains("cleanup failed"))
        } finally { engine.close(); assertFalse(engine.awaitRelease(1000)) }
    }
    @Test fun repeatedSameAndMixedFormatTracksReplaceTheOwnedMixerInOrder() {
        val current = java.util.concurrent.atomic.AtomicReference<PcmFormat?>(null)
        val events = CopyOnWriteArrayList<String>()
        val leases = CopyOnWriteArrayList<MixerLease<Int>>()
        val seeks = CopyOnWriteArrayList<String>()
        val backend = object : MixerBackend<Int> {
            override fun selectedUsb() = 31822
            override fun supports(device: Int, format: PcmFormat) = true
            override fun hasExistingPreference(device: Int) = current.get() != null
            override fun apply(device: Int, format: PcmFormat): Boolean {
                assertTrue("a previous mixer preference must be cleared", current.compareAndSet(null, format))
                events.add("set:${format.bits}/${format.rate}"); return true
            }
            override fun clear(device: Int): Boolean {
                val prior = current.getAndSet(null) ?: return false
                events.add("clear:${prior.bits}/${prior.rate}"); return true
            }
        }
        val engine = NativeAudioTrackEngine({ uri -> object : StreamingDecoder {
            override val format = if (uri.startsWith("hi")) PcmFormat(96000, 24, 2) else PcmFormat(44100, 16, 2)
            override fun read(bytes: Int) = ByteArray(format.frameBytes)
            override fun seek(frame: Long) { seeks.add(uri) }
            override fun close() {}
        } }, { format ->
            val lease = acquireUsbMixer(true, format, backend)!!
            leases.add(lease)
            object : StreamingOutput {
                override fun play() {}
                override fun pause() {}
                override fun flush() {}
                override fun write(data: ByteArray, offset: Int, size: Int) = 0
                override fun presentedFrames() = 0L
                override fun close() { lease.close(); if (lease.isActive()) throw UnsafeMixerCleanupException() }
            }
        })
        try {
            for (uri in listOf("hi-a", "hi-b", "lo-a", "lo-b", "hi-c")) {
                if (uri == "hi-b") engine.seekToFrame(42)
                val id = engine.open(uri)
                await { engine.snapshot.operationId == id && engine.snapshot.state == NativePlaybackState.PLAYING }
            }
            assertFalse("a queued seek must not affect the replacement", seeks.contains("hi-b"))
            // A delayed callback from the first generation must not clear the last lease.
            val eventCount = events.size
            leases.first().clearForRouteChange()
            assertEquals(eventCount, events.size)
            assertEquals(PcmFormat(96000, 24, 2), current.get())
        } finally { engine.close(); assertTrue(engine.awaitRelease(3000)) }
        assertNull(current.get())
        assertEquals(listOf("set:24/96000", "clear:24/96000", "set:24/96000", "clear:24/96000", "set:16/44100", "clear:16/44100", "set:16/44100", "clear:16/44100", "set:24/96000", "clear:24/96000"), events.toList())
    }
    @Test fun transientMixerCleanupFailureIsRetriedBeforeFormatTransition() {
        val attempts = java.util.concurrent.atomic.AtomicInteger()
        val events = CopyOnWriteArrayList<String>()
        val engine = NativeAudioTrackEngine({ uri -> object : StreamingDecoder {
            override val format = if (uri == "first") PcmFormat(96000, 24, 2) else PcmFormat(44100, 16, 2)
            override fun read(bytes: Int) = ByteArray(format.frameBytes)
            override fun seek(frame: Long) {}
            override fun close() {}
        } }, { format ->
            val first = format.bits == 24
            events.add("open:${format.bits}")
            object : StreamingOutput {
                override fun play() {}
                override fun pause() {}
                override fun flush() {}
                override fun write(data: ByteArray, offset: Int, size: Int) = 0
                override fun presentedFrames() = 0L
                override fun close() {
                    if (first && attempts.incrementAndGet() == 1) throw UnsafeMixerCleanupException()
                    events.add("closed:${format.bits}")
                }
            }
        })
        try {
            val first = engine.open("first")
            await { engine.snapshot.operationId == first && engine.snapshot.state == NativePlaybackState.PLAYING }
            val second = engine.open("second")
            await { engine.snapshot.operationId == second && engine.snapshot.state == NativePlaybackState.PLAYING }
            assertEquals(listOf("open:24", "closed:24", "open:16"), events.toList())
            assertEquals(2, attempts.get())
        } finally { engine.close(); assertTrue(engine.awaitRelease(3000)) }
    }
    @Test fun mixerCleanupCanRecoverBeforeAFormatTransitionWithoutOverlappingOutputs() {
        val allowCleanup = java.util.concurrent.atomic.AtomicBoolean(false)
        val opened = java.util.concurrent.atomic.AtomicInteger()
        val closed = java.util.concurrent.atomic.AtomicBoolean(false)
        val engine = NativeAudioTrackEngine({ uri -> object : StreamingDecoder {
            override val format = if (uri == "first") PcmFormat(96000, 24, 2) else PcmFormat(44100, 16, 2)
            override fun read(bytes: Int) = ByteArray(format.frameBytes)
            override fun seek(frame: Long) {}
            override fun close() {}
        } }, { format ->
            val n = opened.incrementAndGet()
            if (n > 1) assertTrue("old mixer must be cleared before replacement", closed.get())
            object : StreamingOutput {
                override fun play() {}
                override fun pause() {}
                override fun flush() {}
                override fun write(data: ByteArray, offset: Int, size: Int) = 0
                override fun presentedFrames() = 0L
                override fun close() {
                    if (n == 1 && !allowCleanup.get()) throw UnsafeMixerCleanupException()
                    if (n == 1) closed.set(true)
                }
            }
        })
        try {
            val first = engine.open("first")
            await { engine.snapshot.operationId == first && engine.snapshot.state == NativePlaybackState.PLAYING }
            val second = engine.open("second")
            await { engine.snapshot.operationId == second && engine.snapshot.state == NativePlaybackState.ERROR }
            assertTrue(engine.snapshot.error!!.contains("USB mixer preference"))
            assertEquals(1, opened.get())
            allowCleanup.set(true)
            val retry = engine.open("second")
            await { engine.snapshot.operationId == retry && engine.snapshot.state == NativePlaybackState.PLAYING }
            assertEquals(2, opened.get())
            assertEquals(PcmFormat(44100, 16, 2), engine.snapshot.format)
        } finally { allowCleanup.set(true); engine.close(); assertTrue(engine.awaitRelease(3000)) }
    }
    @Test fun outputInitializationFailureReportsErrorAndClosesDecoder() {
        val decoder = Decoder()
        val engine = NativeAudioTrackEngine({ decoder }, { throw IOException("AudioTrack initialization failed") })
        try {
            engine.open("test")
            await { engine.snapshot.state == NativePlaybackState.ERROR }
            assertTrue(engine.snapshot.error!!.contains("AudioTrack initialization failed"))
            assertTrue(decoder.closed)
            assertNull(engine.snapshot.output)
        } finally { engine.close(); assertTrue(engine.awaitRelease(1000)) }
    }
    @Test fun formatChangesClosePreviousOutputBeforeOpeningNext() {
        val events = CopyOnWriteArrayList<String>()
        val engine = NativeAudioTrackEngine({ value ->
            val format = if (value == "hires") PcmFormat(96000, 24, 2) else PcmFormat(44100, 16, 2)
            object : StreamingDecoder {
                override val format = format
                override fun read(bytes: Int) = ByteArray(format.frameBytes * 2)
                override fun seek(frame: Long) {}
                override fun close() {}
            }
        }, { format ->
            val label = "${format.bits}/${format.rate}"
            events.add("open:$label")
            object : StreamingOutput {
                override fun play() {}
                override fun pause() {}
                override fun flush() {}
                override fun write(data: ByteArray, offset: Int, size: Int) = 0
                override fun presentedFrames() = 0L
                override fun close() { events.add("close:$label") }
            }
        })
        try {
            val first = engine.open("standard")
            await { engine.snapshot.operationId == first && engine.snapshot.state == NativePlaybackState.PLAYING }
            val second = engine.open("hires")
            await { engine.snapshot.operationId == second && engine.snapshot.state == NativePlaybackState.PLAYING }
            val third = engine.open("standard")
            await { engine.snapshot.operationId == third && engine.snapshot.state == NativePlaybackState.PLAYING }
            assertEquals(listOf("open:16/44100", "close:16/44100", "open:24/96000", "close:24/96000", "open:16/44100"), events.toList())
        } finally { engine.close(); assertTrue(engine.awaitRelease(3000)) }
        assertEquals("close:16/44100", events.last())
    }
    @Test fun outputDiagnosticsFollowRouteAndClearOnStop() {
        val route = java.util.concurrent.atomic.AtomicReference("DAC")
        val output = object : StreamingOutput {
            @Volatile var playing = false
            override fun play() { playing = true }; override fun pause() { playing = false }; override fun flush() {}
            override fun write(data: ByteArray, offset: Int, size: Int): Int = size
            override fun presentedFrames() = 0L
            override fun close() {}
            override fun diagnostics() = NativeOutputDiagnostics(48000, "PCM 16-bit", 2, 2048, 0, if (playing) route.get() else null, if (playing) "USB audio" else null)
        }
        val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
            override val format = PcmFormat(48000, 16, 2)
            override fun read(bytes: Int) = ByteArray(4)
            override fun seek(frame: Long) {}; override fun close() {}
        } }, { output })
        try {
            engine.open("test"); await { engine.snapshot.output?.routedDeviceName == "DAC" }
            route.set("Other"); await { engine.snapshot.output?.routedDeviceName == "Other" }
            engine.pause(); await { engine.snapshot.state == NativePlaybackState.PAUSED }
            assertNull(engine.snapshot.output?.routedDeviceName)
            route.set("Speaker")
            engine.play(); await { engine.snapshot.output?.routedDeviceName == "Speaker" }
            route.set("DAC reconnected"); await { engine.snapshot.output?.routedDeviceName == "DAC reconnected" }
            engine.stop(); await { engine.snapshot.state == NativePlaybackState.STOPPED }
            assertNull(engine.snapshot.output)
        } finally { engine.close(); assertTrue(engine.awaitRelease(1000)) }
    }
    @Test fun oldOutputDiagnosticsCannotOverwriteReplacementGeneration() {
        val oldPhase = java.util.concurrent.atomic.AtomicReference(UsbMixerPhase.PREFERENCE_CONFIRMED)
        val oldChanged = java.util.concurrent.atomic.AtomicBoolean(false)
        val replacementObserved = java.util.concurrent.CountDownLatch(1)
        val opened = java.util.concurrent.atomic.AtomicInteger()
        val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
            override val format = PcmFormat(48000, 16, 2)
            override fun read(bytes: Int) = ByteArray(4)
            override fun seek(frame: Long) {}
            override fun close() {}
        } }, { _ ->
            val generation = opened.incrementAndGet()
            object : StreamingOutput {
                override fun play() {}
                override fun pause() {}
                override fun flush() {}
                override fun write(data: ByteArray, offset: Int, size: Int) = 0
                override fun presentedFrames() = 0L
                override fun close() {}
                override fun diagnostics(): NativeOutputDiagnostics {
                    if (generation == 2 && oldChanged.get()) replacementObserved.countDown()
                    val phase = if (generation == 1) oldPhase.get() else UsbMixerPhase.NO_USB_ROUTE
                    return NativeOutputDiagnostics(48000, "PCM 16-bit", 2, 1024, 0,
                        if (generation == 1) "USB" else "Bluetooth", if (generation == 1) "USB" else "Bluetooth",
                        mixerReport = UsbMixerReport(phase))
                }
            }
        })
        try {
            val old = engine.open("old")
            await { engine.snapshot.operationId == old && engine.snapshot.output?.routedDeviceName == "USB" }
            val current = engine.open("new")
            await { engine.snapshot.operationId == current && engine.snapshot.output?.routedDeviceName == "Bluetooth" }
            oldPhase.set(UsbMixerPhase.CLEANUP_FAILED); oldChanged.set(true)
            assertTrue(replacementObserved.await(3, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(current, engine.snapshot.operationId)
            assertEquals("Bluetooth", engine.snapshot.output?.routedDeviceName)
            assertEquals(UsbMixerPhase.NO_USB_ROUTE, engine.snapshot.output?.mixerReport?.phase)
        } finally { engine.close(); assertTrue(engine.awaitRelease(3000)) }
    }
    @Test fun partialAndZeroWritesPreserve24BitPcmAndDrain() {
        val decoder = Decoder(); val output = Output(); val engine = NativeAudioTrackEngine({ decoder }, { output })
        try {
            engine.open("test"); await { engine.snapshot.state == NativePlaybackState.COMPLETED }
            assertArrayEquals(ByteArray(24) { it.toByte() }, output.writes.toByteArray())
            assertEquals(4L, engine.snapshot.presentedFrames); assertTrue(decoder.closed); assertTrue(output.closed)
        } finally { engine.close() }
    }
    @Test fun outputFailureIsReportedAndResourcesClosed() {
        val decoder = Decoder(); val output = Output().apply { fail = true }; val engine = NativeAudioTrackEngine({ decoder }, { output })
        try { engine.open("test"); await { engine.snapshot.state == NativePlaybackState.ERROR }; assertTrue(engine.snapshot.error!!.contains("-6")); assertTrue(decoder.closed); assertTrue(output.closed) } finally { engine.close() }
    }
    @Test fun unsupportedPcmRejected() {
        assertEquals(4, PcmFormat(44100, 16, 2).frameBytes)
        assertEquals(6, PcmFormat(96000, 24, 2).frameBytes)
        try { PcmFormat(48000, 32, 2); fail("Expected unsupported PCM") } catch (_: IllegalArgumentException) {}
    }
    @Test fun pauseSeekResumeAndStopReleaseResources() {
        val decoder = Decoder()
        val output = object : StreamingOutput {
            @Volatile var closed = false
            @Volatile var flushes = 0
            override fun play() {}
            override fun pause() {}
            override fun flush() { flushes++ }
            override fun write(data: ByteArray, offset: Int, size: Int) = 0
            override fun presentedFrames() = 0L
            override fun close() { closed = true }
        }
        val engine = NativeAudioTrackEngine({ decoder }, { output })
        try {
            engine.open("test"); await { engine.snapshot.state == NativePlaybackState.PLAYING }
            engine.pause(); await { engine.snapshot.state == NativePlaybackState.PAUSED }
            engine.seekToFrame(7); await { decoder.seek == 7L && engine.snapshot.state == NativePlaybackState.PAUSED }
            assertTrue(output.flushes > 0)
            engine.play(); await { engine.snapshot.state == NativePlaybackState.PLAYING }
            engine.stop(); await { engine.snapshot.state == NativePlaybackState.STOPPED }
            assertTrue(decoder.closed); assertTrue(output.closed)
        } finally { engine.close() }
        await { engine.snapshot.state == NativePlaybackState.RELEASED }
    }
    @Test fun closeTerminatesWorkerEvenWhenOutputCleanupFails() {
        val decoder = Decoder()
        val output = object : StreamingOutput {
            override fun play() {}
            override fun pause() {}
            override fun flush() {}
            override fun write(data: ByteArray, offset: Int, size: Int) = 0
            override fun presentedFrames() = 0L
            override fun close() { throw IOException("close failed") }
        }
        val engine = NativeAudioTrackEngine({ decoder }, { output })
        engine.open("test")
        await { engine.snapshot.state == NativePlaybackState.PLAYING }
        engine.close()
        await { engine.snapshot.state == NativePlaybackState.RELEASED }
        assertTrue(decoder.closed)
        assertTrue(engine.snapshot.error!!.contains("close failed"))
        assertFalse(engine.awaitRelease(1000))
    }

    @Test fun ownershipCanTransferOnlyAfterCleanRelease() {
        val decoder = Decoder(); val output = Output()
        val engine = NativeAudioTrackEngine({ decoder }, { output })
        engine.open("test")
        await { engine.snapshot.state == NativePlaybackState.COMPLETED }
        engine.close()
        assertTrue(engine.awaitRelease(1000))
        assertTrue(decoder.closed)
        assertTrue(output.closed)
    }

    @Test fun seekAfterCompletedReopensAndSeeksSafely() {
        val decoders = CopyOnWriteArrayList<Decoder>()
        val outputs = CopyOnWriteArrayList<Output>()
        val engine = NativeAudioTrackEngine(
            { Decoder().also(decoders::add) },
            { Output().also(outputs::add) }
        )
        try {
            engine.open("test")
            await { engine.snapshot.state == NativePlaybackState.COMPLETED }
            assertEquals(1, decoders.size)
            assertTrue(decoders.first().closed)
            assertTrue(outputs.first().closed)

            val seekId = engine.seekToFrame(2)
            await { engine.snapshot.state == NativePlaybackState.PAUSED && engine.snapshot.completedSeekId == seekId }
            assertEquals(2, decoders.size)
            assertEquals(2L, decoders.last().seek)
            assertEquals(2L, engine.snapshot.presentedFrames)

            engine.play()
            await { engine.snapshot.state == NativePlaybackState.COMPLETED }
        } finally {
            engine.close()
            assertTrue(engine.awaitRelease(1000))
        }
    }
}
