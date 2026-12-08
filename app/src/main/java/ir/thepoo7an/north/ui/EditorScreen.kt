package ir.thepoo7an.north.ui

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.thepoo7an.north.camera.PhotoCapture
import ir.thepoo7an.north.gl.PhotoProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREVIEW_MAX = 1600

/** Edit a photo from the gallery with the same presets + layer stack, then export at full resolution. */
@Composable
fun EditorScreen(uri: Uri, onClose: () -> Unit, vm: CameraViewModel = viewModel(key = "editor")) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var source by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    var exporting by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    LaunchedEffect(uri) {
        source = runCatching { withContext(Dispatchers.IO) { PhotoCapture.loadUpright(context, uri, PREVIEW_MAX) } }
            .getOrElse { e ->
                Toast.makeText(context, "Can't open photo: ${e.message}", Toast.LENGTH_SHORT).show()
                onClose()
                null
            }
    }
    // Render on the shared GL thread (the same one the camera uses) whenever the stack
    // changes; two renders in flight used to race each other's EGL context.
    LaunchedEffect(source, state.layers) {
        val src = source ?: return@LaunchedEffect
        delay(40)
        shown = runCatching {
            withContext(PhotoProcessor.dispatcher) { PhotoProcessor.process(src, state.layers).bitmap }
        }.getOrElse { e ->
            Toast.makeText(context, "Preview failed: ${e.message}", Toast.LENGTH_SHORT).show()
            null
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().padding(top = 32.dp, start = 8.dp, end = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
            IconButton(enabled = !exporting && source != null, onClick = {
                exporting = true
                scope.launch {
                    val msg = runCatching { PhotoCapture.exportEdited(context, uri, state.layers) }
                        .fold({ photo ->
                            if (photo.downscaled) "Saved ${photo.width}\u00d7${photo.height} to Pictures/North"
                            else "Saved to Pictures/North"
                        }, { "Export failed: ${it.message}" })
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    exporting = false
                }
            }) {
                if (exporting) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                else Icon(Icons.Default.Check, null, tint = Color.White)
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            shown?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                ?: CircularProgressIndicator(color = Color.White)
        }
        Spacer(Modifier.height(8.dp))
        PresetRow(vm, state)
        if (state.editing) Column(Modifier.heightIn(max = 280.dp)) { LayerEditor(vm, state) }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) {
            IconButton(onClick = vm::toggleEditor) { Icon(Icons.Default.Tune, null, tint = Color.White) }
        }
    }
}
