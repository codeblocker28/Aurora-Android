package dev.aurora.player.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.player.BuildConfig
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.playback.ExperimentalPlaybackPreference
import dev.aurora.player.playback.PlaybackEngineStatus
import dev.aurora.player.nativeaudio.UsbMixerPreference
import dev.aurora.player.nativeaudio.label
import dev.aurora.player.nativeaudio.UsbMixerPhase
import dev.aurora.player.nativeaudio.UsbMixerConfiguration
import dev.aurora.player.nativeaudio.formatSampleRate
import dev.aurora.player.ui.design.*

@Composable private fun Header(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = AuroraColors.SecondaryText) }
        Text(title, style = AuroraType.Heading, color = AuroraColors.Text)
    }
}
@Composable private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(AuroraColors.Surface, AuroraShapes.medium).border(1.dp, AuroraColors.Divider, AuroraShapes.medium)) {
        Text(title, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = AuroraType.Caption, color = AuroraColors.SecondaryText)
        HorizontalDivider(color = AuroraColors.Divider)
        content()
    }
}
@Composable private fun SettingRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = AuroraColors.SecondaryText); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { Text(title, style = AuroraType.Track, color = AuroraColors.Text); Text(subtitle, style = AuroraType.Body, color = AuroraColors.SecondaryText) }
        Icon(Icons.Default.ChevronRight, null, tint = AuroraColors.SecondaryText)
    }
    HorizontalDivider(color = AuroraColors.Divider.copy(alpha = .6f))
}
@Composable internal fun SettingsScreen(back: () -> Unit, navigate: (String) -> Unit, error: String? = null, openAudio: (android.net.Uri) -> Unit = {}) {
    val context = LocalContext.current; val preference = remember { ExperimentalPlaybackPreference(context) }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { context.contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            openAudio(it)
        }
    }
    val nativeEnabled by rememberExperimentalPreference(preference)
    remember { UsbMixerPreference(context) }
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    Scaffold(containerColor = AuroraColors.Background, topBar = { Header("Settings", back) }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            error?.let { message -> item { Text(message, style = AuroraType.Body, color = AuroraColors.Error) } }
            item { Group("MUSIC LIBRARY") {
                SettingRow(Icons.Default.Folder, "Music folders", "Manage selected folders and rescan") { navigate("musicFolders") }
                SettingRow(Icons.Default.FolderOpen, "Open audio file", "Play a local audio file") { openDocument.launch(arrayOf("audio/*", "application/ogg", "application/x-flac")) }
            } }
            item { Group("AUDIO") {
                SettingRow(Icons.Default.Tune, "Audio profiles", "View available profiles") { navigate("profiles") }
                if (BuildConfig.DEBUG) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Memory, null, Modifier.size(20.dp), tint = AuroraColors.SecondaryText); Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) { Text("Experimental Native Playback", style = AuroraType.Track); Text("libFLAC and AudioTrack for supported FLAC files", style = AuroraType.Body, color = AuroraColors.SecondaryText); Text("Active: ${engine.actual}", style = AuroraType.Technical, color = AuroraColors.Accent); engine.error?.let { Text(it, color = AuroraColors.Error, style = AuroraType.Body) } }
                        Switch(checked = nativeEnabled, onCheckedChange = { preference.enabled = it })
                    }; HorizontalDivider(color = AuroraColors.Divider)
                }
                if (BuildConfig.DEBUG) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Experimental USB preferred mixer", style = AuroraType.Track)
                            Text("Temporarily unavailable due to device compatibility. Native AudioTrack playback remains available.", style = AuroraType.Body, color = AuroraColors.SecondaryText)
                        }
                        Switch(checked = false, onCheckedChange = null, enabled = false)
                    }
                    HorizontalDivider(color = AuroraColors.Divider)
                }
                SettingRow(Icons.Default.AccountTree, "Audio Signal Path", "Requested: ${engine.requested} · Active: ${engine.actual}") { navigate("signalPath") }
            } }
            if (BuildConfig.DEBUG) item { Group("DIAGNOSTICS") {
                SettingRow(Icons.Default.BugReport, "Diagnostics", "Playback and audio diagnostics") { navigate("diagnostics") }
                SettingRow(Icons.Default.Science, "Native FLAC Validation", "Validate decoder PCM") { navigate("nativeDecoder") }
                SettingRow(Icons.Default.PlayArrow, "Native AudioTrack Playback Test", "Experimental test playback") { navigate("nativePlaybackTest") }
                SettingRow(Icons.Default.History, "Playback Lifecycle Diagnostics", "Controller and service events") { navigate("lifecycleDiagnostics") }
            } }
            item { Group("ABOUT") { SettingRow(Icons.Default.Info, "About Aurora", "Version and build information") { navigate("about") } } }
        }
    }
}

@Composable internal fun SignalPathScreen(path: SignalPath, back: () -> Unit) {
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    val native = engine.actual == "Native libFLAC + AudioTrack"
    val observed = observedNativeRoute(native, engine.transition, engine.nativeOutput?.routedDeviceId, path.availableOutputs)
    Scaffold(containerColor = AuroraColors.Background, topBar = { Header("Audio Signal Path", back) }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            item { Group("PLAYBACK ENGINE") { SignalRows(listOf("Requested" to engine.requested, "Active" to engine.actual, "Status" to engine.transition, "Fallback / error" to (engine.error ?: "None reported"))) } }
            item { Group("SOURCE") { SignalRows(listOf("Container" to path.source.container, "MIME / codec" to path.source.codec, "Sample rate" to (path.source.sampleRateHz?.let { formatSampleRate(it) } ?: "Unknown"), "Bit depth" to (path.source.bitDepth?.let { "$it-bit" } ?: "Unknown"), "Channels" to (path.source.channels?.toString() ?: "Unknown"), "Reported bitrate" to (path.source.bitrate?.let { "$it bps" } ?: "Unknown"), "Average file bitrate" to (path.source.averageFileBitrate?.let { "${it / 1000} kbps" } ?: "Unknown"), "Duration" to (path.source.durationMs?.let { "${it / 1000} s" } ?: "Unknown"))) } }
            item { Group("DECODER & OUTPUT") { SignalRows(listOf("Decoder" to signalDecoderLabel(engine.actual), "libFLAC version" to if (native) "1.4.3" else "Not active", "Decoded PCM" to (engine.nativeFormat?.let { "${it.bits}-bit · ${formatSampleRate(it.rate)} · ${it.channels} ch" } ?: "Unknown"), "Source precision" to (engine.nativeFormat?.bits?.let { "$it-bit" } ?: "Unknown"), "Output container" to (engine.nativeOutput?.encoding ?: "Unknown"), "Output implementation" to if (native) "Android AudioTrack" else if (engine.actual == "Media3 ExoPlayer") "Media3 / Android audio" else "Unknown", "Requested output" to (engine.nativeFormat?.let { "${it.bits}-bit · ${formatSampleRate(it.rate)} · ${it.channels} ch" } ?: "Unknown"), "Initialized output" to (engine.nativeOutput?.let { "${it.encoding} · ${formatSampleRate(it.sampleRateHz)} · ${it.channelCount} ch" } ?: "Unknown"), "Buffer" to (engine.nativeOutput?.bufferFrames?.let { "$it frames" } ?: "Unknown"), "Underruns" to (engine.nativeOutput?.underrunCount?.toString() ?: "Unknown"), "Observed active route" to (observed?.let { "${it.type}: ${it.name} (endpoint ${it.id})" } ?: "Unverified"), "USB mixer status" to (engine.nativeOutput?.mixerReport?.phase?.label ?: "Not observed"), "Hardware output" to "Unverified", "Application DSP" to "None implemented", "Application resampling" to if (native) "None in native engine" else "Unknown", "Application gain" to if (native) "None in native engine" else "Unknown", "Android system processing" to "Unknown")) } }
            engine.nativeOutput?.mixerReport?.let { mixer ->
                item { var expanded by remember { mutableStateOf(false) }
                    Group("USB MIXER ATTRIBUTES") {
                    SignalRows(listOf("Status" to mixer.phase.label, "Selected" to (mixer.selected?.describe() ?: "None"), "Requested behavior" to (if (mixer.requestAttempted) mixer.selected?.let { if (it.bitPerfect) "Bit-perfect" else "Default" } ?: "Unknown" else "Not requested"), "Android accepted" to (if (mixer.requestAccepted) "Yes" else if (mixer.requestAttempted && mixer.phase == UsbMixerPhase.REQUEST_REJECTED) "No" else "Not confirmed"), "Android preference" to (if (mixer.phase == UsbMixerPhase.PREFERENCE_CONFIRMED) "Confirmed" else "Not confirmed"), "Unresolved cleanup" to (mixer.unresolvedCleanupError ?: "None reported"), "Details" to (mixer.detail ?: "None")))
                    Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Supported mixer configurations (${mixer.configurations.size})", modifier = Modifier.weight(1f), style = AuroraType.Body, color = AuroraColors.Text)
                        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) "Collapse mixer configurations" else "Expand mixer configurations", tint = AuroraColors.SecondaryText)
                    }
                    if (expanded) {
                        if (mixer.configurations.isEmpty()) SignalRows(listOf("Advertised configurations" to "None reported"))
                        else groupMixerConfigurations(mixer.configurations).forEach { (key, configurations) ->
                            Text("${configurations.first().encodingLabel()} · ${formatSampleRate(key.second)}", modifier = Modifier.padding(start = 16.dp, top = 10.dp, end = 16.dp), style = AuroraType.Track, color = AuroraColors.Accent)
                            SignalRows(configurations.mapIndexed { index, config -> "Configuration ${index + 1}" to config.describe() })
                        }
                    }
                } }
            }
            item { Group("DEVICE CAPABILITIES") {
                if (path.availableOutputs.isEmpty()) SignalRows(listOf("Available devices" to "None reported"))
                path.availableOutputs.forEachIndexed { index, device ->
                    if (index > 0) HorizontalDivider(color = AuroraColors.Divider)
                    SignalRows(listOf(
                        "Available endpoint ${device.id}" to "${device.name} (${device.type})" + if (device.id == observed?.id) " · observed active route" else "",
                        "Advertised rates" to (device.sampleRates.joinToString { formatSampleRate(it) }.ifBlank { "Unavailable" }),
                        "Advertised encodings" to (device.encodings.joinToString().ifBlank { "Unavailable" })
                    ))
                }
                SignalRows(listOf("Bluetooth codec" to "Unavailable through this path"))
            } }
            item { Text("Hardware bit-perfect playback has not been verified.", style = AuroraType.Body, color = AuroraColors.SecondaryText) }
        }
    }
}
@Composable private fun SignalRows(rows: List<Pair<String, String>>) {
    rows.forEach { (label, value) -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = AuroraType.Body, color = AuroraColors.SecondaryText, modifier = Modifier.weight(1f)); Text(value, style = AuroraType.Technical, color = AuroraColors.Text, modifier = Modifier.weight(1.2f))
    } }
    Spacer(Modifier.height(8.dp))
}

internal fun signalDecoderLabel(actual: String): String = when (actual) { "Native libFLAC + AudioTrack" -> "Native libFLAC"; "Media3 ExoPlayer" -> "Android decoder (implementation unverified)"; else -> "Unknown" }


@Composable private fun rememberExperimentalPreference(preference: ExperimentalPlaybackPreference): State<Boolean> {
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

@Composable internal fun AudioProfilesScreen(back: () -> Unit) {
    val context = LocalContext.current
    val preference = remember { ExperimentalPlaybackPreference(context) }
    val native by rememberExperimentalPreference(preference)
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    Scaffold(containerColor = AuroraColors.Background, topBar = { Header("Audio Profiles", back) }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            item { Group("PLAYBACK PROFILE") {
                ProfileChoice("Standard", "Media3 ExoPlayer with Android-managed output", !native, true) { preference.enabled = false }
                ProfileChoice("Pure", "Unavailable: no distinct verified processing path", false, false) { }
                if (BuildConfig.DEBUG) ProfileChoice("Experimental Native Hi-Res", "libFLAC + AudioTrack for supported 16/24-bit FLAC; safe fallback to Media3", native, true) { preference.enabled = true }
            } }
            item { Text("Requested: ${engine.requested}\nActive: ${engine.actual}\n${engine.transition}", style = AuroraType.Body, color = AuroraColors.SecondaryText); engine.error?.let { Text(it, color = AuroraColors.Error, style = AuroraType.Body) } }
            item { Text("Android system processing and hardware output are not verified. Native playback is experimental.", style = AuroraType.Body, color = AuroraColors.SecondaryText) }
        }
    }
}

@Composable private fun ProfileChoice(title: String, description: String, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected = selected, enabled = enabled, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onSelect).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Column { Text(title, style = AuroraType.Track, color = if (enabled) AuroraColors.Text else AuroraColors.Disabled); Text(description, style = AuroraType.Body, color = AuroraColors.SecondaryText) }
    }
    HorizontalDivider(color = AuroraColors.Divider)
}

internal fun observedNativeRoute(native: Boolean, transition: String, routeId: Int?, devices: List<dev.aurora.player.domain.audio.OutputDevice>): dev.aurora.player.domain.audio.OutputDevice? =
    if (native && transition != "Switching engine" && routeId != null) devices.firstOrNull { it.id == routeId } else null

@Composable internal fun MusicFoldersScreen(viewModel: AuroraViewModel, back: () -> Unit) {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val status by viewModel.folderScanStatus.collectAsStateWithLifecycle()
    val error by viewModel.libraryIssue.collectAsStateWithLifecycle()
    val settings by viewModel.folderSettings.collectAsStateWithLifecycle()
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(viewModel::addFolder) }
    Scaffold(containerColor = AuroraColors.Background, topBar = { Header("Music folders", back) }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            item { Group("SELECTED FOLDERS") {
                if (folders.isEmpty()) Text("No folders selected", modifier = Modifier.padding(16.dp), style = AuroraType.Body, color = AuroraColors.SecondaryText)
                folders.forEach { folder ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(android.net.Uri.decode(android.net.Uri.parse(folder).lastPathSegment ?: folder), Modifier.weight(1f), style = AuroraType.Body, color = AuroraColors.Text)
                        TextButton(onClick = { viewModel.removeFolder(folder) }) { Text("Remove") }
                    }
                }
                SettingRow(Icons.Default.CreateNewFolder, "Add folder", "Choose internal storage or SD card") { choose.launch(null) }
                SettingRow(Icons.Default.Refresh, "Rescan library", "Scan device audio and selected folders") { viewModel.refreshLibrary() }
            } }
            item { Group("SCANNING") {
                FolderSwitch("Scan subfolders", settings.recursive) { viewModel.updateFolderSettings(settings.copy(recursive = it)) }
                FolderSwitch("Automatic library refresh", settings.autoRefresh) { viewModel.updateFolderSettings(settings.copy(autoRefresh = it)) }
                FolderSwitch("Scan entire device", settings.scanDevice) { viewModel.updateFolderSettings(settings.copy(scanDevice = it)) }
                var expanded by remember { mutableStateOf(false) }
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    TextButton(onClick = { expanded = true }) { Text("Minimum track duration: " + if (settings.minimumSeconds == 0) "Off" else "${settings.minimumSeconds} seconds") }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        listOf(0, 30, 60).forEach { seconds -> DropdownMenuItem(text = { Text(if (seconds == 0) "Off" else "$seconds seconds") }, onClick = { viewModel.updateFolderSettings(settings.copy(minimumSeconds = seconds)); expanded = false }) }
                    }
                }
            } }
            if (status.isNotBlank()) item { Text(status, style = AuroraType.Body, color = AuroraColors.SecondaryText) }
            error?.let { item { Text(it, style = AuroraType.Body, color = AuroraColors.Error) } }
            item { Text("Removing a folder keeps files and saved library records. Rescan after changing folder options.", style = AuroraType.Body, color = AuroraColors.SecondaryText) }
        }
    }
}

@Composable private fun FolderSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = AuroraType.Body, color = AuroraColors.Text)
        Switch(checked = checked, onCheckedChange = change)
    }
}

internal fun groupMixerConfigurations(configurations: List<UsbMixerConfiguration>): List<Pair<Pair<Int, Int>, List<UsbMixerConfiguration>>> =
    configurations.groupBy { it.encoding to it.sampleRate }.toList().sortedWith(compareBy({ it.first.first }, { it.first.second }))


@Composable internal fun AboutAuroraScreen(back: () -> Unit) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    val context = LocalContext.current
    var showLicense by remember { mutableStateOf(false) }
    var licenseText by remember { mutableStateOf("Loading license…") }
    LaunchedEffect(showLicense) {
        if (showLicense) licenseText = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { context.assets.open("licenses/libflac.txt").bufferedReader().use { it.readText() } }
                .getOrElse { "Unable to load the bundled libFLAC license." }
        }
    }
    if (showLicense) AlertDialog(onDismissRequest = { showLicense = false }, title = { Text("libFLAC license") },
        text = { Text(licenseText, modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { showLicense = false }) { Text("Close") } })
    Scaffold(containerColor = AuroraColors.Background, topBar = { Header("About Aurora", back) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.foundation.Image(painter = androidx.compose.ui.res.painterResource(dev.aurora.player.R.drawable.aurora_waveform), contentDescription = "Aurora waveform logo", modifier = Modifier.size(128.dp).background(AuroraColors.Surface, AuroraShapes.medium).padding(12.dp))
                    Text("aurora", style = AuroraType.Heading, color = AuroraColors.Text)
                    Text("Music. Uncompromised.", style = AuroraType.Body, color = AuroraColors.Accent)
                }
            }
            item { Group("ABOUT") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("A personal project by codeblocker28.", style = AuroraType.Track, color = AuroraColors.Text)
                    Text("Built for the love of music, the pursuit of fidelity, and the freedom to listen without distractions.", style = AuroraType.Body, color = AuroraColors.SecondaryText)
                    Text("Aurora is an offline-first Android music player crafted for listeners who value their music, their privacy, and a thoughtfully designed listening experience.", style = AuroraType.Body, color = AuroraColors.SecondaryText)
                    Text("Designed with intention. Engineered for fidelity.", style = AuroraType.Body, color = AuroraColors.Text)
                    Text("Version ${BuildConfig.VERSION_NAME} · build ${BuildConfig.BUILD_COMMIT}", style = AuroraType.Technical, color = AuroraColors.SecondaryText)
                }
            } }
            item { Group("PRIVACY & OPEN SOURCE") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Aurora reads local music and stores library information on this device. Android backup settings may apply. Diagnostic copying is user initiated.", style = AuroraType.Body, color = AuroraColors.SecondaryText)
                    Text("Includes libFLAC and other open-source libraries. See notices for licenses and limitations.", style = AuroraType.Body, color = AuroraColors.SecondaryText)
                    TextButton(onClick = { uri.openUri("https://github.com/codeblocker28/Aurora-Android") }) { Text("GitHub repository") }
                    TextButton(onClick = { showLicense = true }) { Text("libFLAC license") }
                    TextButton(onClick = { uri.openUri("https://github.com/codeblocker28/Aurora-Android/blob/main/THIRD_PARTY_NOTICES.md") }) { Text("Other notices & limitations") }
                }
            } }
        }
    }
}
