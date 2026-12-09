package ir.thepoo7an.north

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import ir.thepoo7an.north.ui.CameraScreen
import ir.thepoo7an.north.ui.EditorScreen
import ir.thepoo7an.north.ui.PermissionScreen
import ir.thepoo7an.north.ui.theme.NorthColors
import ir.thepoo7an.north.ui.theme.NorthTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge to edge on every supported version instead of relying on the targetSdk
        // enforcement, so API 29..37 all get the same layout and insets behave the same.
        enableEdgeToEdge()
        setContent {
            NorthTheme {
                // A rejected camera permission used to leave a black screen: there was no
                // branch for it and the system dialog only shows twice before going silent,
                // so the app became a dead end. Now it shows a retry + Settings screen.
                var granted by remember {
                    mutableStateOf(ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                }
                var asked by remember { mutableStateOf(false) }
                // Only the camera at launch. Storage needs no runtime grant on minSdk 29+
                // (scoped storage via MediaStore) and the microphone is requested the first
                // time the user switches to video, so a photo-only user never sees that dialog.
                val perms = arrayOf(Manifest.permission.CAMERA)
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
                // A single inset-aware shell: screens draw edge to edge, the shell keeps their
                // chrome out from under the status bar / gesture bar / cutout.
                Box(
                    Modifier
                        .background(NorthColors.Black)
                        .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars))
                        .consumeWindowInsets(WindowInsets.statusBars.union(WindowInsets.navigationBars)),
                ) {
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
}
