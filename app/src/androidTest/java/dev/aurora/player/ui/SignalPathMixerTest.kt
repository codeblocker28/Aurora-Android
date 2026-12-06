package dev.aurora.player.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.nativeaudio.NativeOutputDiagnostics
import dev.aurora.player.nativeaudio.UsbMixerConfiguration
import dev.aurora.player.nativeaudio.UsbMixerPhase
import dev.aurora.player.nativeaudio.UsbMixerReport
import dev.aurora.player.playback.EngineStatus
import dev.aurora.player.ui.screens.AudioSignalPathScreen
import dev.aurora.player.ui.theme.AuroraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SignalPathMixerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun advertisedMixerDetailsStartCollapsedAndExpand() {
        val selected = UsbMixerConfiguration(44100, 2, 12, 2, 0)
        val other = UsbMixerConfiguration(96000, 21, 0, 2, 0, channelIndexMask = 3)
        val testEngine = EngineStatus(
            actual = "Native libFLAC + AudioTrack",
            transition = "Ready",
            nativeOutput = NativeOutputDiagnostics(
                sampleRateHz = 44100,
                encoding = "PCM 16-bit",
                channelCount = 2,
                bufferFrames = 4096,
                underrunCount = 0,
                routedDeviceName = null,
                routedDeviceType = null,
                mixerReport = UsbMixerReport(
                    phase = UsbMixerPhase.PREFERENCE_CONFIRMED,
                    configurations = listOf(selected, other),
                    selected = selected,
                    requestAttempted = true,
                    requestAccepted = true
                )
            )
        )
        compose.setContent { AuroraTheme { AudioSignalPathScreen(SignalPath(), engineOverride = testEngine) {} } }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Supported mixer configurations (2)"))
        compose.onNodeWithText(selected.describe()).assertExists()
        compose.onNodeWithText(other.describe()).assertDoesNotExist()
        compose.onNodeWithText("Supported mixer configurations (2)").performClick()
        compose.onNodeWithText(other.describe()).assertExists()
    }
}
