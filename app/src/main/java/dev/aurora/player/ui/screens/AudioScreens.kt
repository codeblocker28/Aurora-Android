package dev.aurora.player.ui.screens

import android.content.Context
import android.content.Intent
import android.media.MediaRoute2Info
import android.media.MediaRouter2
import android.media.RouteDiscoveryPreference
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.player.BuildConfig
import dev.aurora.player.domain.audio.ConnectionType
import dev.aurora.player.domain.audio.FidelityStatus
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.nativeaudio.UsbMixerPhase
import dev.aurora.player.nativeaudio.formatSampleRate
import dev.aurora.player.nativeaudio.label
import dev.aurora.player.playback.EngineStatus
import dev.aurora.player.playback.ExperimentalPlaybackPreference
import dev.aurora.player.playback.PlaybackEngineStatus
import dev.aurora.player.ui.components.AuroraBadgeTone
import dev.aurora.player.ui.components.AuroraButton
import dev.aurora.player.ui.components.AuroraButtonStyle
import dev.aurora.player.ui.components.AuroraQualityBadge
import dev.aurora.player.ui.components.AuroraSectionCard
import dev.aurora.player.ui.components.AuroraStateKind
import dev.aurora.player.ui.components.AuroraStateView
import dev.aurora.player.ui.groupMixerConfigurations
import dev.aurora.player.ui.observedNativeRoute
import dev.aurora.player.ui.signalDecoderLabel
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraShapes
import dev.aurora.player.ui.theme.AuroraType

@Composable
fun AudioSignalPathScreen(
    path: SignalPath,
    onOpenProfiles: () -> Unit = {},
    onOpenOutput: () -> Unit = {},
    engineOverride: EngineStatus? = null,
    back: () -> Unit
) {
    val collectedEngine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    val engine = engineOverride ?: collectedEngine
    val native = engine.actual == "Native libFLAC + AudioTrack"
    val observed = observedNativeRoute(
        native = native,
        transition = engine.transition,
        routeId = engine.nativeOutput?.routedDeviceId,
        devices = path.availableOutputs
    )
    val badgeTone = when (path.fidelity) {
        FidelityStatus.BIT_PERFECT_VERIFIED -> AuroraBadgeTone.Accent
        FidelityStatus.UNSUPPORTED -> AuroraBadgeTone.Error
        else -> AuroraBadgeTone.Warning
    }

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = { DetailHeader("Audio Signal Path", back) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                Surface(
                    color = AuroraColors.Surface,
                    shape = AuroraShapes.medium,
                    border = BorderStroke(1.dp, AuroraColors.Divider)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = AuroraColors.Warning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("Hardware Bit-Perfect Status", style = AuroraType.Track, color = AuroraColors.Text)
                            }
                            AuroraQualityBadge(path.fidelity.label.uppercase(), tone = badgeTone)
                        }
                        Text(
                            text = path.limitation ?: "Hardware bit-perfect playback has not been verified.",
                            style = AuroraType.Body,
                            color = AuroraColors.SecondaryText
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AuroraButton(
                                label = "Audio profiles",
                                onClick = onOpenProfiles,
                                style = AuroraButtonStyle.Secondary,
                                modifier = Modifier.weight(1f)
                            )
                            AuroraButton(
                                label = "Output routes",
                                onClick = onOpenOutput,
                                style = AuroraButtonStyle.Secondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            item {
                AuroraSectionCard("PLAYBACK ENGINE") {
                    SignalTelemetryRows(
                        listOf(
                            "Requested" to engine.requested,
                            "Active" to engine.actual,
                            "Status" to engine.transition,
                            "Fallback / error" to (engine.error ?: "None reported")
                        )
                    )
                }
            }

            item {
                AuroraSectionCard("SOURCE") {
                    SignalTelemetryRows(
                        listOf(
                            "Container" to path.source.container,
                            "MIME / codec" to path.source.codec,
                            "Sample rate" to (path.source.sampleRateHz?.let(::formatSampleRate) ?: "Unknown"),
                            "Bit depth" to (path.source.bitDepth?.let { "$it-bit" } ?: "Unknown"),
                            "Channels" to (path.source.channels?.toString() ?: "Unknown"),
                            "Reported bitrate" to (path.source.bitrate?.let { "$it bps" } ?: "Unknown"),
                            "Average file bitrate" to (path.source.averageFileBitrate?.let { "${it / 1000} kbps" } ?: "Unknown"),
                            "Duration" to (path.source.durationMs?.let { "${it / 1000} s" } ?: "Unknown")
                        )
                    )
                }
            }

            item {
                AuroraSectionCard("DECODER & OUTPUT") {
                    SignalTelemetryRows(
                        listOf(
                            "Decoder" to signalDecoderLabel(engine.actual),
                            "libFLAC version" to if (native) "1.4.3" else "Not active",
                            "Decoded PCM" to (engine.nativeFormat?.let { "${it.bits}-bit · ${formatSampleRate(it.rate)} · ${it.channels} ch" } ?: "Unknown"),
                            "Source precision" to (engine.nativeFormat?.bits?.let { "$it-bit" } ?: "Unknown"),
                            "Output container" to (engine.nativeOutput?.encoding ?: "Unknown"),
                            "Output implementation" to if (native) "Android AudioTrack" else if (engine.actual == "Media3 ExoPlayer") "Media3 / Android audio" else "Unknown",
                            "Requested output" to (engine.nativeFormat?.let { "${it.bits}-bit · ${formatSampleRate(it.rate)} · ${it.channels} ch" } ?: "Unknown"),
                            "Initialized output" to (engine.nativeOutput?.let { "${it.encoding} · ${formatSampleRate(it.sampleRateHz)} · ${it.channelCount} ch" } ?: "Unknown"),
                            "Buffer" to (engine.nativeOutput?.bufferFrames?.let { "$it frames" } ?: "Unknown"),
                            "Underruns" to (engine.nativeOutput?.underrunCount?.toString() ?: "Unknown"),
                            "Observed active route" to (observed?.let { "${it.type}: ${it.name} (endpoint ${it.id})" } ?: "Unverified"),
                            "USB mixer status" to (engine.nativeOutput?.mixerReport?.phase?.label ?: "Not observed"),
                            "Hardware output" to "Unverified",
                            "Application DSP" to "None implemented",
                            "Application resampling" to if (native) "None in native engine" else "Unknown",
                            "Application gain" to if (native) "None in native engine" else "Unknown",
                            "Android system processing" to "Unknown"
                        )
                    )
                }
            }

            engine.nativeOutput?.mixerReport?.let { mixer ->
                item {
                    var expanded by remember { mutableStateOf(false) }
                    AuroraSectionCard("USB MIXER ATTRIBUTES") {
                        SignalTelemetryRows(
                            listOf(
                                "Status" to mixer.phase.label,
                                "Selected" to (mixer.selected?.describe() ?: "None"),
                                "Requested behavior" to if (mixer.requestAttempted) {
                                    mixer.selected?.let { if (it.bitPerfect) "Bit-perfect" else "Default" } ?: "Unknown"
                                } else "Not requested",
                                "Android accepted" to if (mixer.requestAccepted) "Yes" else if (mixer.requestAttempted && mixer.phase == UsbMixerPhase.REQUEST_REJECTED) "No" else "Not confirmed",
                                "Android preference" to if (mixer.phase == UsbMixerPhase.PREFERENCE_CONFIRMED) "Confirmed" else "Not confirmed",
                                "Unresolved cleanup" to (mixer.unresolvedCleanupError ?: "None reported"),
                                "Details" to (mixer.detail ?: "None")
                            )
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expanded = !expanded }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Supported mixer configurations (${mixer.configurations.size})",
                                modifier = Modifier.weight(1f),
                                style = AuroraType.Body,
                                color = AuroraColors.Text
                            )
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (expanded) "Collapse" else "Expand",
                                tint = AuroraColors.SecondaryText
                            )
                        }
                        if (expanded) {
                            if (mixer.configurations.isEmpty()) {
                                SignalTelemetryRows(listOf("Advertised configurations" to "None reported"))
                            } else {
                                groupMixerConfigurations(mixer.configurations).forEach { (key, configs) ->
                                    Text(
                                        text = "${configs.first().encodingLabel()} · ${formatSampleRate(key.second)}",
                                        modifier = Modifier.padding(start = 16.dp, top = 10.dp, end = 16.dp),
                                        style = AuroraType.Track,
                                        color = AuroraColors.Accent
                                    )
                                    SignalTelemetryRows(configs.mapIndexed { index, config -> "Configuration ${index + 1}" to config.describe() })
                                }
                            }
                        }
                    }
                }
            }

            item {
                AuroraSectionCard("DEVICE CAPABILITIES") {
                    if (path.availableOutputs.isEmpty()) {
                        SignalTelemetryRows(listOf("Available devices" to "None reported"))
                    }
                    path.availableOutputs.forEachIndexed { index, device ->
                        if (index > 0) HorizontalDivider(color = AuroraColors.Divider)
                        SignalTelemetryRows(
                            listOf(
                                "Available endpoint ${device.id}" to "${device.name} (${device.type})" + if (device.id == observed?.id) " · observed active route" else "",
                                "Advertised rates" to device.sampleRates.joinToString { formatSampleRate(it) }.ifBlank { "Unavailable" },
                                "Advertised encodings" to device.encodings.joinToString().ifBlank { "Unavailable" }
                            )
                        )
                    }
                    SignalTelemetryRows(listOf("Bluetooth codec" to "Unavailable through this path"))
                }
            }
        }
    }
}

@Composable
private fun SignalTelemetryRows(rows: List<Pair<String, String>>) {
    rows.forEach { (label, value) ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = AuroraType.Body, color = AuroraColors.SecondaryText, modifier = Modifier.weight(1f))
            Text(value, style = AuroraType.Technical, color = AuroraColors.Text, modifier = Modifier.weight(1.2f))
        }
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
fun AudioProfilesScreen(back: () -> Unit) {
    val context = LocalContext.current
    val preference = remember { ExperimentalPlaybackPreference(context) }
    val native by rememberExperimentalAudioPreference(preference)
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = { DetailHeader("Audio Profiles", back) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                AuroraSectionCard("PLAYBACK PROFILE") {
                    ProfileChoiceRow(
                        title = "Standard",
                        description = "Media3 ExoPlayer with Android-managed output",
                        selected = !native,
                        enabled = true
                    ) { preference.enabled = false }
                    ProfileChoiceRow(
                        title = "Pure",
                        description = "Unavailable: no distinct verified processing path",
                        selected = false,
                        enabled = false
                    ) {}
                    if (BuildConfig.DEBUG) {
                        ProfileChoiceRow(
                            title = "Experimental Native Hi-Res",
                            description = "libFLAC + AudioTrack for supported 16/24-bit FLAC; safe fallback to Media3",
                            selected = native,
                            enabled = true
                        ) { preference.enabled = true }
                    }
                }
            }
            item {
                Surface(
                    color = AuroraColors.Surface,
                    shape = AuroraShapes.medium,
                    border = BorderStroke(1.dp, AuroraColors.Divider)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Requested: ${engine.requested}", style = AuroraType.Technical, color = AuroraColors.SecondaryText)
                        Text("Active: ${engine.actual}", style = AuroraType.Technical, color = AuroraColors.Accent)
                        Text(engine.transition, style = AuroraType.Body, color = AuroraColors.SecondaryText)
                        engine.error?.let { Text(it, color = AuroraColors.Error, style = AuroraType.Body) }
                    }
                }
            }
            item {
                Text(
                    text = "Android system processing and hardware output are not verified. Native playback is experimental.",
                    style = AuroraType.Body,
                    color = AuroraColors.SecondaryText
                )
            }
        }
    }
}

@Composable
fun AudioOutputScreen(path: SignalPath, back: () -> Unit) {
    val context = LocalContext.current
    val mediaRoutesState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        rememberMediaRouter2State(context)
    } else {
        null
    }

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = { DetailHeader("Audio Output", back) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                AuroraButton(
                    label = "Open System Output Switcher",
                    leadingIcon = Icons.Rounded.SpeakerGroup,
                    onClick = { launchSystemOutputSwitcher(context) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (mediaRoutesState != null && mediaRoutesState.routes.isNotEmpty()) {
                item {
                    Text(
                        text = "MEDIA OUTPUT ROUTES (MEDIAROUTER2)",
                        style = AuroraType.Caption,
                        color = AuroraColors.SecondaryText,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(mediaRoutesState.routes, key = { "mr2:${it.id}" }) { route ->
                    val isSelected = route.id == mediaRoutesState.selectedRouteId
                    val icon = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        mediaRouteIcon(route.type)
                    } else {
                        Icons.Rounded.Speaker
                    }
                    Surface(
                        onClick = route.onSelect,
                        color = AuroraColors.Surface,
                        shape = AuroraShapes.medium,
                        border = BorderStroke(1.dp, if (isSelected) AuroraColors.AccentBorder else AuroraColors.Divider)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isSelected) AuroraColors.Accent else AuroraColors.SecondaryText
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = route.name,
                                        style = AuroraType.Track,
                                        color = AuroraColors.Text
                                    )
                                    if (isSelected) {
                                        AuroraQualityBadge("ACTIVE", tone = AuroraBadgeTone.Accent)
                                    }
                                }
                                Text(
                                    text = if (isSelected) "Currently selected media route" else "Tap to switch media output",
                                    style = AuroraType.Technical,
                                    color = AuroraColors.SecondaryText
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "MEDIA-CAPABLE HARDWARE ENDPOINTS",
                    style = AuroraType.Caption,
                    color = AuroraColors.SecondaryText,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Connected media playback endpoints reported by Android AudioManager. Endpoint presence does not verify bit-perfect output or negotiated Bluetooth codec.",
                    style = AuroraType.Body,
                    color = AuroraColors.SecondaryText
                )
            }

            if (path.availableOutputs.isEmpty()) {
                item {
                    AuroraStateView(
                        state = AuroraStateKind.Empty,
                        title = "No output devices reported",
                        description = "Android AudioManager did not report any connected media output endpoints."
                    )
                }
            } else {
                items(path.availableOutputs, key = { it.id }) { device ->
                    val isPreferred = path.output?.id == device.id
                    val icon = when (device.type) {
                        ConnectionType.USB -> Icons.Rounded.Usb
                        ConnectionType.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                        ConnectionType.WIRED -> Icons.Rounded.Headphones
                        else -> Icons.Rounded.Speaker
                    }
                    Surface(
                        color = AuroraColors.Surface,
                        shape = AuroraShapes.medium,
                        border = BorderStroke(1.dp, if (isPreferred) AuroraColors.AccentBorder else AuroraColors.Divider)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isPreferred) AuroraColors.Accent else AuroraColors.SecondaryText
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(device.name, style = AuroraType.Track, color = AuroraColors.Text)
                                    if (isPreferred) AuroraQualityBadge("PREFERRED", tone = AuroraBadgeTone.Accent)
                                }
                                Text(
                                    text = "Type: ${device.type} · Endpoint ${device.id}",
                                    style = AuroraType.Technical,
                                    color = AuroraColors.SecondaryText
                                )
                                Text(
                                    text = "Rates: " + device.sampleRates.joinToString { formatSampleRate(it) }.ifBlank { "Unavailable" },
                                    style = AuroraType.Technical,
                                    color = AuroraColors.SecondaryText
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class MediaRouteOption(
    val id: String,
    val name: String,
    val type: Int,
    val onSelect: () -> Unit
)

private class MediaRouter2UiState(
    val routes: List<MediaRouteOption>,
    val selectedRouteId: String?
)

@RequiresApi(Build.VERSION_CODES.R)
@Composable
private fun rememberMediaRouter2State(context: Context): MediaRouter2UiState {
    val router = remember(context) { MediaRouter2.getInstance(context.applicationContext) }
    var routes by remember { mutableStateOf(emptyList<MediaRouteOption>()) }
    var selectedId by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        routes = router.routes
            .filter { MediaRoute2Info.FEATURE_LIVE_AUDIO in it.features }
            .map { info ->
                MediaRouteOption(
                    id = info.id,
                    name = info.name.toString(),
                    type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) info.type else 0,
                    onSelect = { router.transferTo(info) }
                )
            }
        selectedId = router.systemController.selectedRoutes.firstOrNull()?.id
    }

    DisposableEffect(router) {
        val executor = androidx.core.content.ContextCompat.getMainExecutor(context)
        val routeCallback = object : MediaRouter2.RouteCallback() {
            override fun onRoutesUpdated(updatedRoutes: MutableList<MediaRoute2Info>) {
                refresh()
            }
        }
        val transferCallback = object : MediaRouter2.TransferCallback() {
            override fun onTransfer(oldController: MediaRouter2.RoutingController, newController: MediaRouter2.RoutingController) {
                refresh()
            }
            override fun onStop(controller: MediaRouter2.RoutingController) {
                refresh()
            }
        }
        val preference = RouteDiscoveryPreference.Builder(
            listOf(MediaRoute2Info.FEATURE_LIVE_AUDIO),
            true
        ).build()
        router.registerRouteCallback(executor, routeCallback, preference)
        router.registerTransferCallback(executor, transferCallback)
        refresh()
        onDispose {
            router.unregisterRouteCallback(routeCallback)
            router.unregisterTransferCallback(transferCallback)
        }
    }

    return MediaRouter2UiState(
        routes = routes,
        selectedRouteId = selectedId
    )
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun mediaRouteIcon(type: Int) = when (type) {
    MediaRoute2Info.TYPE_BLUETOOTH_A2DP,
    MediaRoute2Info.TYPE_BLE_HEADSET -> Icons.Rounded.BluetoothAudio
    MediaRoute2Info.TYPE_USB_DEVICE,
    MediaRoute2Info.TYPE_USB_HEADSET,
    MediaRoute2Info.TYPE_USB_ACCESSORY -> Icons.Rounded.Usb
    MediaRoute2Info.TYPE_WIRED_HEADSET,
    MediaRoute2Info.TYPE_WIRED_HEADPHONES -> Icons.Rounded.Headphones
    else -> Icons.Rounded.Speaker
}

private fun launchSystemOutputSwitcher(context: Context) {
    val switcherIntent = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
        .putExtra("package_name", context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val fallbackIntent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching {
        if (switcherIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(switcherIntent)
        } else {
            context.startActivity(fallbackIntent)
        }
    }.onFailure {
        runCatching { context.startActivity(fallbackIntent) }
    }
}

@Composable
private fun ProfileChoiceRow(
    title: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = AuroraType.Track, color = if (enabled) AuroraColors.Text else AuroraColors.Disabled)
            Text(description, style = AuroraType.Body, color = AuroraColors.SecondaryText)
        }
    }
    HorizontalDivider(color = AuroraColors.Divider)
}

@Composable
private fun rememberExperimentalAudioPreference(preference: ExperimentalPlaybackPreference): State<Boolean> {
    val value = remember(preference) { mutableStateOf(preference.enabled) }
    DisposableEffect(preference) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == ExperimentalPlaybackPreference.KEY) value.value = preference.enabled
        }
        preference.listen(listener)
        value.value = preference.enabled
        onDispose { preference.unlisten(listener) }
    }
    return value
}
