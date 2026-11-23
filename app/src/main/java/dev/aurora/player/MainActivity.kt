package dev.aurora.player

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import dev.aurora.player.ui.AuroraRoot
import dev.aurora.player.ui.AuroraViewModel
import dev.aurora.player.ui.AuroraViewModelFactory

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
        setContent { AuroraRoot(viewModel) }
        val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        val requested = buildList {
            add(audioPermission)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissions.launch(requested.toTypedArray())
    }
    override fun onStart() { super.onStart(); viewModel.startMonitoring() }
    override fun onStop() { viewModel.stopMonitoring(); super.onStop() }
}
