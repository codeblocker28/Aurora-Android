package dev.aurora.player.nativeaudio

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UsbPreferredMixerTest {
    private val pcm = PcmFormat(44100, 16, 2)
    private class Fake : MixerBackend<Int> {
        var device: Int? = 7
        var ambiguous = false
        var advertised: List<UsbMixerConfiguration>? = null
        var supported = true
        var existing = false
        var accepted = true
        var throwOnApply = false
        var clearSucceeds = true
        var clearThrows = false
        var readback = MixerReadback.UNAVAILABLE
        var connectedIds = mutableSetOf(7)
        var connectionUnknown = false
        val clearedIds = mutableListOf<Int>()
        var applied = 0
        var cleared = 0
        override fun selectedUsb() = device
        override fun route() = if (ambiguous) MixerRoute<Int>(null, UsbMixerPhase.AMBIGUOUS_ROUTE) else MixerRoute(device)
        override fun configurations(device: Int) = advertised
        override fun supports(device: Int, format: PcmFormat) = supported
        override fun hasExistingPreference(device: Int) = existing
        override fun apply(device: Int, format: PcmFormat): Boolean { applied++; if (throwOnApply) throw IllegalStateException("unknown outcome"); return accepted }
        override fun readback(device: Int, owned: UsbMixerConfiguration?) = readback
        override fun clear(device: Int): Boolean { cleared++; clearedIds.add(device); if (clearThrows) throw SecurityException("denied"); return clearSucceeds }
        override fun isConnected(device: Int): Boolean? = if (connectionUnknown) null else device in connectedIds
    }
    @Test fun previouslyEnabledPreferenceIsClearedAndCannotBeReenabled() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = context.getSharedPreferences("playback_settings", android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean(UsbMixerPreference.KEY, true).commit()
        val preference = UsbMixerPreference(context)
        assertFalse(preference.enabled)
        assertFalse(prefs.contains(UsbMixerPreference.KEY))
        preference.enabled = true
        assertFalse(UsbMixerPreference(context).enabled)
    }
    @Test fun productionPlaybackNeverCallsMixerApiEvenWithEnabledRequest() {
        val backend = object : MixerBackend<Int> {
            override fun selectedUsb(): Int? = error("Unexpected mixer route query")
            override fun supports(device: Int, format: PcmFormat): Boolean = error("Unexpected mixer capability query")
            override fun hasExistingPreference(device: Int): Boolean = error("Unexpected mixer preference query")
            override fun apply(device: Int, format: PcmFormat): Boolean = error("Unexpected mixer request")
            override fun clear(device: Int): Boolean = error("Unexpected mixer cleanup")
        }
        val reports = mutableListOf<UsbMixerReport>()
        for (format in listOf(PcmFormat(44100, 16, 2), PcmFormat(96000, 24, 2))) {
            assertNull(acquirePlaybackUsbMixer(true, format, backend, reports::add))
            assertEquals(UsbMixerPhase.TEMPORARILY_UNAVAILABLE, reports.last().phase)
        }
    }
    @Test fun supportedRequestIsClearedExactlyOnce() {
        val fake = Fake(); val lease = acquireUsbMixer(true, pcm, fake)!!
        assertEquals(1, fake.applied); assertTrue(lease.isActive())
        lease.close(); lease.close(); assertEquals(1, fake.cleared); assertFalse(lease.isActive())
    }
    @Test fun disabledAndUnsupportedDoNotChangeMixer() {
        val fake = Fake()
        assertNull(acquireUsbMixer(false, pcm, fake))
        fake.device = null; assertNull(acquireUsbMixer(true, pcm, fake))
        fake.device = 7; fake.supported = false; assertNull(acquireUsbMixer(true, pcm, fake))
        fake.supported = true; fake.existing = true; assertNull(acquireUsbMixer(true, pcm, fake))
        assertEquals(0, fake.applied); assertEquals(0, fake.cleared)
    }
    @Test fun rejectedRequestDoesNotCreateLease() {
        val fake = Fake(); fake.accepted = false
        assertNull(acquireUsbMixer(true, pcm, fake)); assertEquals(1, fake.applied); assertEquals(0, fake.cleared)
    }
    @Test fun unknownApplyOutcomeFailsClosed() {
        val fake = Fake(); fake.throwOnApply = true
        assertThrows(UnsafeMixerCleanupException::class.java) { acquireUsbMixer(true, pcm, fake) }
    }
    @Test fun cleanupFailureCanBeRetried() {
        val fake = Fake(); val reports = mutableListOf<UsbMixerReport>(); val lease = acquireUsbMixer(true, pcm, fake, reports::add)!!
        fake.clearSucceeds = false; lease.close(); assertTrue(lease.isActive()); assertEquals(UsbMixerPhase.CLEANUP_FAILED, reports.last().phase)
        fake.clearSucceeds = true; lease.close(); assertFalse(lease.isActive()); assertEquals(2, fake.cleared); assertEquals(UsbMixerPhase.CLEARED_OUTPUT_RELEASE, reports.last().phase)
    }
    @Test fun exactConfigurationsDoNotCombineIndependentRatesAndEncodings() {
        val mono = android.media.AudioFormat.CHANNEL_OUT_MONO
        val stereo = android.media.AudioFormat.CHANNEL_OUT_STEREO
        val pcm24 = PcmFormat(96000, 24, 2)
        val mismatch = listOf(
            UsbMixerConfiguration(96000, android.media.AudioFormat.ENCODING_PCM_16BIT, stereo, 2, 1),
            UsbMixerConfiguration(48000, android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED, stereo, 2, 1),
            UsbMixerConfiguration(96000, android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED, mono, 1, 1)
        )
        assertNull(chooseExactMixer(mismatch, pcm24))
        val fallback = UsbMixerConfiguration(96000, android.media.AudioFormat.ENCODING_PCM_32BIT, stereo, 2, 1)
        assertTrue(has32BitAlternative(mismatch + fallback, pcm24))
        val indexed = UsbMixerConfiguration(96000, android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED, 0, 2, 1, channelIndexMask = 3)
        assertNull(chooseExactMixer(mismatch + indexed, pcm24))
        val exact = UsbMixerConfiguration(96000, android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED, stereo, 2, 0)
        val exactBitPerfect = exact.copy(behavior = 1)
        assertEquals(exactBitPerfect, chooseExactMixer(mismatch + exact + exactBitPerfect, pcm24))
        val states = mutableListOf<UsbMixerReport>()
        val fake = Fake().apply { advertised = mismatch + fallback }
        assertNull(acquireUsbMixer(true, pcm24, fake, states::add))
        assertEquals(UsbMixerPhase.ALTERNATE_CONTAINER_AVAILABLE, states.last().phase)
        assertEquals(0, fake.applied)
    }
    @Test fun reportsEmptyRejectedAcceptedAndCleanupSeparately() {
        val stereo = android.media.AudioFormat.CHANNEL_OUT_STEREO
        val exact = UsbMixerConfiguration(44100, android.media.AudioFormat.ENCODING_PCM_16BIT, stereo, 2, 1)
        val fake = Fake(); val reports = mutableListOf<UsbMixerReport>()
        fake.advertised = emptyList()
        assertNull(acquireUsbMixer(true, pcm, fake, reports::add))
        assertEquals(UsbMixerPhase.NO_SUPPORTED_ATTRIBUTES, reports.last().phase)
        fake.advertised = listOf(exact); fake.accepted = false
        assertNull(acquireUsbMixer(true, pcm, fake, reports::add))
        assertEquals(UsbMixerPhase.REQUEST_REJECTED, reports.last().phase)
        assertTrue(reports.last().requestAttempted); assertFalse(reports.last().requestAccepted)
        fake.accepted = true
        val lease = acquireUsbMixer(true, pcm, fake, reports::add)!!
        assertEquals(exact, reports.last().selected)
        assertEquals(UsbMixerPhase.REQUEST_ACCEPTED, reports.last().phase)
        assertTrue(reports.last().requestAttempted); assertTrue(reports.last().requestAccepted)
        lease.clearForRouteChange()
        assertEquals(UsbMixerPhase.CLEARED_ROUTE_CHANGE, reports.last().phase)
        assertEquals(1, fake.cleared)
    }
    @Test fun preferenceIsClearedBeforeDifferentSampleRateRequest() {
        val fake = Fake(); val states = mutableListOf<UsbMixerReport>()
        val first = acquireUsbMixer(true, pcm, fake, states::add)!!
        first.close()
        assertEquals(UsbMixerPhase.CLEARED_OUTPUT_RELEASE, states.last().phase)
        val second = acquireUsbMixer(true, PcmFormat(96000, 24, 2), fake, states::add)!!
        assertEquals(2, fake.applied); assertEquals(1, fake.cleared)
        second.close(); assertEquals(2, fake.cleared)
    }

    @Test fun existingPreferenceAndMissingRouteNeverAttemptMutation() {
        val fake = Fake(); val reports = mutableListOf<UsbMixerReport>()
        fake.device = null
        assertNull(acquireUsbMixer(true, pcm, fake, reports::add))
        assertEquals(UsbMixerPhase.NO_USB_ROUTE, reports.last().phase)
        fake.ambiguous = true
        assertNull(acquireUsbMixer(true, pcm, fake, reports::add))
        assertEquals(UsbMixerPhase.AMBIGUOUS_ROUTE, reports.last().phase)
        fake.ambiguous = false; fake.device = 7; fake.existing = true
        assertNull(acquireUsbMixer(true, pcm, fake, reports::add))
        assertEquals(UsbMixerPhase.EXISTING_PREFERENCE, reports.last().phase)
        assertFalse(reports.last().requestAttempted)
        assertEquals(0, fake.applied); assertEquals(0, fake.cleared)
    }

    @Test fun disconnectedUsbKeepsUnconfirmedLeaseAndClearsOldDiagnostics() {
        val fake = Fake(); val reports = mutableListOf<UsbMixerReport>()
        val selected = UsbMixerConfiguration(44100, android.media.AudioFormat.ENCODING_PCM_16BIT, android.media.AudioFormat.CHANNEL_OUT_STEREO, 2, 0)
        fake.advertised = listOf(selected)
        val lease = acquireUsbMixer(true, pcm, fake, reports::add)!!
        assertTrue(reports.last().requestAccepted)
        fake.connectedIds.clear(); fake.clearSucceeds = false
        lease.clearForRouteChange()
        assertTrue(lease.isActive()); assertTrue(lease.needsReconciliation())
        assertEquals(UsbMixerPhase.DISCONNECTED_CLEANUP_UNCONFIRMED, reports.last().phase)
        assertTrue(reports.last().unresolvedCleanupError!!.contains("not confirmed"))
        assertNull(reports.last().selected); assertTrue(reports.last().configurations.isEmpty())
        assertFalse(reports.last().requestAttempted); assertFalse(reports.last().requestAccepted)
        lease.close()
        assertTrue(lease.isActive()); assertEquals(listOf(7, 7), fake.clearedIds)
    }
    @Test fun connectedCleanupFailureRemainsVisibleAfterDisconnection() {
        val fake = Fake(); val reports = mutableListOf<UsbMixerReport>()
        val lease = acquireUsbMixer(true, pcm, fake, reports::add)!!
        fake.clearSucceeds = false; lease.clearForRouteChange()
        assertEquals(UsbMixerPhase.CLEANUP_FAILED, reports.last().phase)
        fake.connectedIds.clear(); lease.clearForRouteChange()
        assertEquals(UsbMixerPhase.DISCONNECTED_CLEANUP_UNCONFIRMED, reports.last().phase)
        assertTrue(reports.last().unresolvedCleanupError!!.contains("failed while the endpoint appeared connected"))
        assertTrue(lease.isActive())
    }
    @Test fun reconnectionWithDifferentEndpointNeverClearsNewDevicesPreference() {
        val fake = Fake(); val reports = mutableListOf<UsbMixerReport>()
        val lease = acquireUsbMixer(true, pcm, fake, reports::add)!!
        fake.connectedIds.clear(); fake.clearSucceeds = false; lease.clearForRouteChange()
        // Output release retries and still cannot establish ownership transfer.
        lease.close(); assertTrue(lease.needsReconciliation())
        fake.connectedIds.add(8); fake.device = 8
        assertTrue(shouldReconcileMixer(null, 8, 8, lease.needsReconciliation(), true))
        lease.clearForRouteChange()
        assertEquals(listOf(7, 7, 7), fake.clearedIds)
        assertEquals(UsbMixerPhase.DISCONNECTED_CLEANUP_UNCONFIRMED, reports.last().phase)
        assertTrue(lease.isActive())
        fake.connectedIds.add(7); fake.clearSucceeds = true; lease.clearForRouteChange()
        assertEquals(listOf(7, 7, 7, 7), fake.clearedIds)
        assertFalse(lease.isActive()); assertEquals(UsbMixerPhase.CLEARED_ROUTE_CHANGE, reports.last().phase)
    }
    @Test fun routeChangeChecksBluetoothSpeakerAndPendingRetry() {
        assertTrue(shouldReconcileMixer(7, null, 31630, false, true))
        assertTrue(shouldReconcileMixer(7, null, 1, false, true))
        assertTrue(shouldReconcileMixer(null, null, null, true, true))
        assertFalse(shouldReconcileMixer(null, null, null, true, false))
        assertFalse(shouldReconcileMixer(7, 7, 7, false, true))
    }
    @Test fun unavailableDeviceCheckFailsClosedRatherThanInferringDisconnect() {
        val fake = Fake(); val reports = mutableListOf<UsbMixerReport>()
        val lease = acquireUsbMixer(true, pcm, fake, reports::add)!!
        fake.clearSucceeds = false; fake.connectionUnknown = true
        lease.clearForRouteChange()
        assertTrue(lease.isActive()); assertEquals(UsbMixerPhase.CLEANUP_FAILED, reports.last().phase)
    }

    @Test fun falseClearAndNullReadbackRemainUnconfirmedAndDiagnosable() {
        val fake = Fake().apply { clearSucceeds = false; readback = MixerReadback.NULL_OR_ERROR }
        val reports = mutableListOf<UsbMixerReport>()
        val lease = acquireUsbMixer(true, pcm, fake, reports::add)!!
        lease.close()
        assertTrue(lease.isActive())
        assertTrue(reports.last().detail!!.contains("clear=false"))
        assertTrue(reports.last().detail!!.contains("readbackAfter=NULL_OR_ERROR"))
        assertTrue(reports.last().detail!!.contains("lease="))
    }
    @Test fun successfulClearWithOwnedPreferenceStillVisibleRemainsBlocked() {
        val fake = Fake(); val lease = acquireUsbMixer(true, pcm, fake)!!
        fake.readback = MixerReadback.MATCH
        lease.close()
        assertTrue(lease.isActive())
        fake.readback = MixerReadback.NULL_OR_ERROR
        lease.close()
        assertFalse(lease.isActive())
    }
    @Test fun aDifferentVisiblePreferenceIsNeverCleared() {
        val fake = Fake(); val reports = mutableListOf<UsbMixerReport>()
        val lease = acquireUsbMixer(true, pcm, fake, reports::add)!!
        fake.readback = MixerReadback.DIFFERENT
        lease.close()
        assertTrue(lease.isActive()); assertEquals(0, fake.cleared)
        assertTrue(reports.last().detail!!.contains("readbackBefore=DIFFERENT"))
        fake.readback = MixerReadback.NULL_OR_ERROR
        lease.close(); assertFalse(lease.isActive()); assertEquals(1, fake.cleared)
    }

    @Test fun exceptionDuringDisconnectedCleanupRemainsGenuineFailure() {
        val fake = Fake(); val reports = mutableListOf<UsbMixerReport>()
        val lease = acquireUsbMixer(true, pcm, fake, reports::add)!!
        fake.connectedIds.clear(); fake.clearThrows = true
        lease.clearForRouteChange()
        assertEquals(UsbMixerPhase.CLEANUP_FAILED, reports.last().phase)
        assertTrue(reports.last().detail!!.contains("SecurityException"))
        assertTrue(lease.isActive())
    }

}
