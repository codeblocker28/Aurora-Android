package dev.aurora.player.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.player.BuildConfig
import dev.aurora.player.R
import dev.aurora.player.nativeaudio.UsbMixerPreference
import dev.aurora.player.playback.ExperimentalPlaybackPreference
import dev.aurora.player.playback.PlaybackEngineStatus
import dev.aurora.player.ui.AuroraViewModel
import dev.aurora.player.ui.components.AuroraButton
import dev.aurora.player.ui.components.AuroraButtonStyle
import dev.aurora.player.ui.components.AuroraSectionCard
import dev.aurora.player.ui.navigation.AuroraRoutes
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraShapes
import dev.aurora.player.ui.theme.AuroraType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    back: () -> Unit,
    navigate: (String) -> Unit,
    error: String? = null,
    openAudio: (Uri) -> Unit = {}
) {
    val context = LocalContext.current
    val preference = remember { ExperimentalPlaybackPreference(context) }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching {
                context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            openAudio(it)
        }
    }
    val nativeEnabled by rememberExperimentalPreferenceState(preference)
    remember { UsbMixerPreference(context) }
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = { DetailHeader("Settings", back) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            error?.let { message ->
                item { Text(message, style = AuroraType.Body, color = AuroraColors.Error) }
            }
            item {
                AuroraSectionCard("MUSIC LIBRARY") {
                    SettingNavRow(
                        icon = Icons.Rounded.Folder,
                        title = "Music folders",
                        subtitle = "Manage selected folders and rescan"
                    ) { navigate(AuroraRoutes.MUSIC_FOLDERS) }
                    SettingNavRow(
                        icon = Icons.Rounded.FolderOpen,
                        title = "Open audio file",
                        subtitle = "Play a local audio file"
                    ) { openDocument.launch(arrayOf("audio/*", "application/ogg", "application/x-flac")) }
                }
            }
            item {
                AuroraSectionCard("AUDIO") {
                    SettingNavRow(
                        icon = Icons.Rounded.Tune,
                        title = "Audio profiles",
                        subtitle = "View available profiles"
                    ) { navigate(AuroraRoutes.PROFILES) }
                    SettingNavRow(
                        icon = Icons.Rounded.SpeakerGroup,
                        title = "Audio output",
                        subtitle = "Inspect connected Android audio endpoints"
                    ) { navigate(AuroraRoutes.AUDIO_OUTPUT) }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Memory, null, Modifier.size(20.dp), tint = AuroraColors.SecondaryText)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Native FLAC Playback", style = AuroraType.Track, color = AuroraColors.Text)
                            Text(
                                text = "libFLAC + AudioTrack for supported FLAC; turn off to route all playback via Media3 ExoPlayer",
                                style = AuroraType.Body,
                                color = AuroraColors.SecondaryText
                            )
                            Text("Active: ${engine.actual}", style = AuroraType.Technical, color = AuroraColors.Accent)
                            engine.error?.let { Text(it, color = AuroraColors.Error, style = AuroraType.Body) }
                        }
                        Switch(checked = nativeEnabled, onCheckedChange = { preference.enabled = it })
                    }
                    HorizontalDivider(color = AuroraColors.Divider)
                    if (BuildConfig.DEBUG) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Experimental USB preferred mixer", style = AuroraType.Track, color = AuroraColors.Text)
                                Text(
                                    text = "Temporarily unavailable due to device compatibility. Native AudioTrack playback remains available.",
                                    style = AuroraType.Body,
                                    color = AuroraColors.SecondaryText
                                )
                            }
                            Switch(checked = false, onCheckedChange = null, enabled = false)
                        }
                        HorizontalDivider(color = AuroraColors.Divider)
                    }
                    SettingNavRow(
                        icon = Icons.Rounded.AccountTree,
                        title = "Audio Signal Path",
                        subtitle = "Requested: ${engine.requested} · Active: ${engine.actual}"
                    ) { navigate(AuroraRoutes.SIGNAL_PATH) }
                }
            }
            if (BuildConfig.DEBUG) {
                item {
                    AuroraSectionCard("DIAGNOSTICS") {
                        SettingNavRow(Icons.Rounded.BugReport, "Diagnostics", "Playback and audio diagnostics") {
                            navigate(AuroraRoutes.DIAGNOSTICS)
                        }
                        SettingNavRow(Icons.Rounded.Science, "Native FLAC Validation", "Validate decoder PCM") {
                            navigate(AuroraRoutes.NATIVE_DECODER)
                        }
                        SettingNavRow(Icons.Rounded.PlayArrow, "Native AudioTrack Playback Test", "Experimental test playback") {
                            navigate(AuroraRoutes.NATIVE_PLAYBACK_TEST)
                        }
                        SettingNavRow(Icons.Rounded.History, "Playback Lifecycle Diagnostics", "Controller and service events") {
                            navigate(AuroraRoutes.LIFECYCLE_DIAGNOSTICS)
                        }
                    }
                }
            }
            item {
                AuroraSectionCard("ABOUT") {
                    SettingNavRow(Icons.Rounded.Info, "About Aurora", "Version and build information") {
                        navigate(AuroraRoutes.ABOUT)
                    }
                }
            }
        }
    }
}

@Composable
fun MusicFoldersScreen(viewModel: AuroraViewModel, back: () -> Unit) {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val status by viewModel.folderScanStatus.collectAsStateWithLifecycle()
    val error by viewModel.libraryIssue.collectAsStateWithLifecycle()
    val settings by viewModel.folderSettings.collectAsStateWithLifecycle()
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel::addFolder)
    }

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = { DetailHeader("Music folders", back) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                AuroraSectionCard("SELECTED FOLDERS") {
                    if (folders.isEmpty()) {
                        Text(
                            text = "No folders selected",
                            modifier = Modifier.padding(16.dp),
                            style = AuroraType.Body,
                            color = AuroraColors.SecondaryText
                        )
                    }
                    folders.forEach { folder ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = Uri.decode(Uri.parse(folder).lastPathSegment ?: folder),
                                modifier = Modifier.weight(1f),
                                style = AuroraType.Body,
                                color = AuroraColors.Text
                            )
                            TextButton(onClick = { viewModel.removeFolder(folder) }) { Text("Remove") }
                        }
                    }
                    SettingNavRow(Icons.Rounded.CreateNewFolder, "Add folder", "Choose internal storage or SD card") {
                        choose.launch(null)
                    }
                    SettingNavRow(Icons.Rounded.Refresh, "Rescan library", "Scan device audio and selected folders") {
                        viewModel.refreshLibrary()
                    }
                }
            }
            item {
                AuroraSectionCard("SCANNING") {
                    FolderOptionSwitch("Scan subfolders", settings.recursive) {
                        viewModel.updateFolderSettings(settings.copy(recursive = it))
                    }
                    FolderOptionSwitch("Automatic library refresh", settings.autoRefresh) {
                        viewModel.updateFolderSettings(settings.copy(autoRefresh = it))
                    }
                    FolderOptionSwitch("Scan entire device", settings.scanDevice) {
                        viewModel.updateFolderSettings(settings.copy(scanDevice = it))
                    }
                    var expanded by remember { mutableStateOf(false) }
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        TextButton(onClick = { expanded = true }) {
                            Text(
                                "Minimum track duration: " +
                                    if (settings.minimumSeconds == 0) "Off" else "${settings.minimumSeconds} seconds"
                            )
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            listOf(0, 30, 60).forEach { seconds ->
                                DropdownMenuItem(
                                    text = { Text(if (seconds == 0) "Off" else "$seconds seconds") },
                                    onClick = {
                                        viewModel.updateFolderSettings(settings.copy(minimumSeconds = seconds))
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
            if (status.isNotBlank()) item { Text(status, style = AuroraType.Body, color = AuroraColors.SecondaryText) }
            error?.let { item { Text(it, style = AuroraType.Body, color = AuroraColors.Error) } }
            item {
                Text(
                    text = "Removing a folder keeps files and saved library records. Rescan after changing folder options.",
                    style = AuroraType.Body,
                    color = AuroraColors.SecondaryText
                )
            }
        }
    }
}

@Composable
fun AboutAuroraScreen(back: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var showLicense by remember { mutableStateOf(false) }
    var licenseText by remember { mutableStateOf("Loading license…") }

    LaunchedEffect(showLicense) {
        if (showLicense) {
            licenseText = withContext(Dispatchers.IO) {
                runCatching { context.assets.open("licenses/libflac.txt").bufferedReader().use { it.readText() } }
                    .getOrElse { "Unable to load the bundled libFLAC license." }
            }
        }
    }

    if (showLicense) {
        AlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text("libFLAC license") },
            text = {
                Text(
                    text = licenseText,
                    modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())
                )
            },
            confirmButton = { TextButton(onClick = { showLicense = false }) { Text("Close") } }
        )
    }

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = { DetailHeader("About Aurora", back) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(R.drawable.aurora_waveform),
                        contentDescription = "Aurora waveform logo",
                        modifier = Modifier
                            .size(112.dp)
                            .background(AuroraColors.Surface, AuroraShapes.medium)
                            .padding(12.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("aurora", style = AuroraType.Heading, color = AuroraColors.Text)
                    Text("Music. Uncompromised.", style = AuroraType.Body, color = AuroraColors.Accent)
                }
            }
            item {
                AuroraSectionCard("ABOUT") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("A personal project by codeblocker28.", style = AuroraType.Track, color = AuroraColors.Text)
                        Text(
                            "Aurora is an offline-first Android music player crafted for listeners who value their music, their privacy, and a thoughtfully designed listening experience.",
                            style = AuroraType.Body,
                            color = AuroraColors.SecondaryText
                        )
                        Text(
                            "Version ${BuildConfig.VERSION_NAME} · build ${BuildConfig.BUILD_COMMIT}",
                            style = AuroraType.Technical,
                            color = AuroraColors.SecondaryText
                        )
                    }
                }
            }
            item {
                AuroraSectionCard("PRIVACY & OPEN SOURCE") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Aurora reads local music and stores library information on this device. Android backup settings may apply. Diagnostic copying is user initiated.",
                            style = AuroraType.Body,
                            color = AuroraColors.SecondaryText
                        )
                        TextButton(onClick = { uriHandler.openUri("https://github.com/codeblocker28/Aurora-Android") }) {
                            Text("GitHub repository")
                        }
                        TextButton(onClick = { showLicense = true }) { Text("libFLAC license") }
                        TextButton(onClick = {
                            uriHandler.openUri("https://github.com/codeblocker28/Aurora-Android/blob/main/THIRD_PARTY_NOTICES.md")
                        }) {
                            Text("Other notices & limitations")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OnboardingScreen(
    onRequestPermission: () -> Unit,
    onContinueToLibrary: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AuroraColors.Background)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(R.drawable.aurora_waveform),
            contentDescription = "Aurora logo",
            modifier = Modifier
                .size(96.dp)
                .background(AuroraColors.Surface, AuroraShapes.large)
                .padding(16.dp)
        )
        Spacer(Modifier.height(20.dp))
        Text("Welcome to Aurora", style = AuroraType.Display, color = AuroraColors.Text)
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Offline-first music playback with transparent audio pipeline telemetry.",
            style = AuroraType.Body,
            color = AuroraColors.SecondaryText,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))
        AuroraButton(
            label = "Grant audio access",
            onClick = onRequestPermission,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        AuroraButton(
            label = "Open library",
            style = AuroraButtonStyle.Secondary,
            onClick = onContinueToLibrary,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SettingNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = AuroraColors.SecondaryText)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = AuroraType.Track, color = AuroraColors.Text)
            Text(subtitle, style = AuroraType.Body, color = AuroraColors.SecondaryText)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = AuroraColors.SecondaryText)
    }
    HorizontalDivider(color = AuroraColors.Divider.copy(alpha = 0.6f))
}

@Composable
private fun FolderOptionSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = AuroraType.Body, color = AuroraColors.Text)
        Switch(checked = checked, onCheckedChange = change)
    }
}

@Composable
private fun rememberExperimentalPreferenceState(preference: ExperimentalPlaybackPreference): State<Boolean> {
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
