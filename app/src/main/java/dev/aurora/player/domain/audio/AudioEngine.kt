package dev.aurora.player.domain.audio

/** Immutable source/PCM facts. Unknown is explicit rather than inferred from a request. */
data class AudioFormat(
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
    val encoding: String = "Unknown"
)

enum class PlaybackProfile(val label: String) {
    STANDARD("Standard"),
    PURE_AUDIO("Pure Audio"),
    EXPERIMENTAL_HI_RES("Experimental Hi-Res")
}

data class AudioCapabilities(
    val supportedSampleRates: List<Int> = emptyList(),
    val supportedEncodings: List<String> = emptyList(),
    val canRequestSourceRate: Boolean = false,
    val limitations: List<String> = emptyList()
)

/** Future decoder boundary. No native decoder is selected by the released app yet. */
interface AudioDecoder {
    val name: String
    val supportsStreaming: Boolean
    val supportsSeeking: Boolean
}

/** Future output boundary. The stable implementation remains Media3/Android routing. */
interface AudioOutput {
    val name: String
    fun capabilities(): AudioCapabilities
}

interface AudioEngine {
    val profile: PlaybackProfile
    val decoder: AudioDecoder
    val output: AudioOutput
}

object AudioProfilePolicy {
    fun requestedFormat(profile: PlaybackProfile, source: SourceFormat, output: OutputDevice?): AudioFormat = when (profile) {
        PlaybackProfile.EXPERIMENTAL_HI_RES -> AudioFormat(
            sampleRateHz = source.sampleRateHz?.takeIf { output?.sampleRates?.contains(it) == true },
            bitDepth = source.bitDepth?.takeIf { output?.encodings?.any { encoding -> encoding.contains("${it}-bit") } == true },
            channels = source.channels,
            encoding = "Requested only; final hardware format unverified"
        )
        else -> AudioFormat(channels = source.channels, encoding = "Android-routed; final PCM format unverified")
    }
}
