package ir.thepoo7an.north

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import ir.thepoo7an.north.ui.CameraScreen
import ir.thepoo7an.north.ui.EditorScreen
import ir.thepoo7an.north.ui.PermissionScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                // A rejected camera permission used to leave a black screen: there was no
                // branch for it and the system dialog only shows twice before going silent,
                // so the app became a dead end. Now it shows a retry + Settings screen.
                var granted by remember {
                    mutableStateOf(ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                }
                var asked by remember { mutableStateOf(false) }
                // Storage needs no runtime grant on minSdk 29+ (scoped storage via MediaStore).
                val perms = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    asked = true
                    granted = it[Manifest.permission.CAMERA] == true
                }
                LaunchedEffect(Unit) { launcher.launch(perms) }

                var editing by remember { mutableStateOf<Uri?>(null) }
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { editing = it }
                val openGallery = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    Unit
                }
                val open = editing
                when {
                    open != null -> EditorScreen(open, onClose = { editing = null })
                    granted -> CameraScreen(onOpenGallery = openGallery)
                    else -> PermissionScreen(
                        permanentlyDenied = asked,
                        onRetry = { launcher.launch(perms) },
                        onOpenGallery = openGallery,
                    )
                }
            }
        }
    }
}
