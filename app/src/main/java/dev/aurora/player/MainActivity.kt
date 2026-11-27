package dev.aurora.player

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import dev.aurora.player.ui.AuroraRoot
import dev.aurora.player.ui.AuroraViewModel
import dev.aurora.player.ui.AuroraViewModelFactory
import dev.aurora.player.playback.LifecycleDiagnostics

class MainActivity : ComponentActivity() {
    private val viewModel: AuroraViewModel by viewModels {
        AuroraViewModelFactory((application as AuroraApplication).container)
    }
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        if (grants[audioPermission] == true) viewModel.refreshLibrary()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LifecycleDiagnostics.record("Activity created identity=${System.identityHashCode(this)} restored=${savedInstanceState != null}")
        setContent { AuroraRoot(viewModel) }
        if (savedInstanceState == null) openIntent(intent)
        val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        val requested = buildList {
            add(audioPermission)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissions.launch(requested.toTypedArray())
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openIntent(intent)
    }
    private fun openIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        if (uri.scheme != "content") return
        if (intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        viewModel.openAudio(this, uri)
    }
    override fun onStart() { super.onStart(); viewModel.startMonitoring() }
    override fun onStop() { viewModel.stopMonitoring(); super.onStop() }
    override fun onDestroy() { LifecycleDiagnostics.record("Activity destroyed identity=${System.identityHashCode(this)} changingConfigurations=$isChangingConfigurations"); super.onDestroy() }
}
