package dev.aurora.player.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.aurora.player.BuildConfig
import dev.aurora.player.nativeaudio.NativeAudioTrackEngine
import dev.aurora.player.nativeaudio.NativePlaybackState
import dev.aurora.player.playback.AuroraPlaybackService
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NativePlaybackTestScreen(back: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val engine = remember { NativeAudioTrackEngine.create(context) }
    val manager = remember { context.getSystemService(AudioManager::class.java) }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var filename by remember { mutableStateOf("None selected") }
    var duration by remember { mutableLongStateOf(0L) }
    var snapshot by remember { mutableStateOf(engine.snapshot) }
    var focus by remember { mutableStateOf("Not acquired") }
    var error by remember { mutableStateOf<String?>(null) }
    var ownsGate by remember { mutableStateOf(false) }
    val focusRequest = remember {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener { change -> if (change <= 0) { engine.stop(); focus = "Lost" } }.build()
    }
    fun stop() { engine.stop(); manager.abandonAudioFocusRequest(focusRequest); focus = "Released" }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { selected ->
        if (selected != null) {
            if (ownsGate) stop()
            uri = selected
            filename = runCatching { context.contentResolver.query(selected, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: "Selected FLAC"
            duration = runCatching { MediaMetadataRetriever().use { it.setDataSource(context, selected); it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } }.getOrDefault(0L)
        }
    }
    LaunchedEffect(engine) { while (true) { snapshot = engine.snapshot; delay(200) } }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP && ownsGate) stop() }
        owner.lifecycle.addObserver(observer)
        val receiver = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { if (ownsGate) stop() } }
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply { addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY); addAction(UsbManager.ACTION_USB_DEVICE_DETACHED) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            owner.lifecycle.removeObserver(observer); context.unregisterReceiver(receiver)
            manager.abandonAudioFocusRequest(focusRequest); engine.close()
            if (ownsGate) {
                val handler = Handler(Looper.getMainLooper())
                val wait = object : Runnable { override fun run() { if (engine.snapshot.state == NativePlaybackState.RELEASED) AuroraPlaybackService.release() else handler.postDelayed(this, 50) } }
                handler.post(wait)
            }
        }
    }
    val format = snapshot.format
    val position = if (format != null) snapshot.presentedFrames * 1000 / format.rate else 0L
    val report = """Aurora ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_COMMIT})
Device: ${Build.MODEL}; Android ${Build.VERSION.RELEASE}
File: $filename
Decoder: libFLAC 1.4.3
Source: ${format?.rate ?: "Unknown"} Hz / ${format?.bits ?: "Unknown"}-bit / ${format?.channels ?: "Unknown"} channels
Requested AudioTrack PCM: ${format ?: "Unknown"}
Engine: ${snapshot.state}; focus: $focus
Position: $position ms; written frames: ${snapshot.writtenFrames}; presented frames: ${snapshot.presentedFrames}
AudioTrack buffer / underruns / active route: Unknown
Error: ${error ?: snapshot.error ?: "None"}
AudioTrack configuration does not establish hardware format or bit-perfect playback."""
    Scaffold(topBar = { TopAppBar(title = { Text("Native Playback Test") }, navigationIcon = { TextButton(onClick = back) { Text("Back") } }) }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Experimental Native Playback — libFLAC + AudioTrack")
            Button(onClick = { picker.launch(arrayOf("audio/flac", "audio/x-flac", "application/octet-stream")) }) { Text("Select FLAC file") }
            Text("File: $filename")
            Text("Source: ${format?.let { "${it.rate} Hz / ${it.bits}-bit / ${it.channels} channels" } ?: "Unknown until playback"}")
            Text("Duration: ${duration / 1000}s · Position: ${position / 1000}s · ${snapshot.state}")
            if (duration > 0 && format != null) Slider(value = position.coerceIn(0, duration).toFloat(), onValueChange = { engine.seekToFrame((it.toLong() * format.rate) / 1000) }, valueRange = 0f..duration.toFloat())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = uri != null, onClick = {
                    error = null
                    if (!ownsGate) ownsGate = AuroraPlaybackService.acquire()
                    if (!ownsGate) error = "Playback service unavailable or still playing"
                    else if (manager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { focus = "Denied"; error = "Audio focus denied" }
                    else { focus = "Granted"; engine.open(uri.toString()) }
                }) { Text("Play") }
                Button(onClick = { if (snapshot.state == NativePlaybackState.PAUSED) { if (manager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { focus = "Granted"; engine.play() } else error = "Audio focus denied" } else engine.pause() }) { Text(if (snapshot.state == NativePlaybackState.PAUSED) "Resume" else "Pause") }
                Button(onClick = { stop() }) { Text("Stop") }
            }
            (error ?: snapshot.error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { clipboard.setText(AnnotatedString(report)) }) { Text("Copy Diagnostic Report") }
            Text("AudioTrack configuration does not confirm hardware format or bit-perfect playback.")
        }
    }
}
