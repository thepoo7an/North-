package ir.thepoo7an.north.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.thepoo7an.north.camera.PhotoCapture
import ir.thepoo7an.north.effects.resolve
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

    LaunchedEffect(uri) { source = withContext(Dispatchers.IO) { load(context, uri, PREVIEW_MAX) } }
    // Re-render the preview when the stack changes; short debounce keeps slider drags smooth.
    LaunchedEffect(source, state.layers) {
        val src = source ?: return@LaunchedEffect
        delay(40)
        shown = withContext(Dispatchers.Default) { PhotoProcessor.process(src, state.layers.resolve()) }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().padding(top = 32.dp, start = 8.dp, end = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
            IconButton(enabled = !exporting && source != null, onClick = {
                exporting = true
                scope.launch {
                    val msg = runCatching {
                        withContext(Dispatchers.Default) {
                            val full = load(context, uri, Int.MAX_VALUE)
                            val exif = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
                            val out = PhotoProcessor.process(full, state.layers.resolve())
                            full.recycle()
                            withContext(Dispatchers.IO) { PhotoCapture.save(context, out, exif) }.also { out.recycle() }
                        }
                    }.fold({ "Saved to Pictures/North" }, { "Export failed: ${it.message}" })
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
        PresetRow(state.preset) { vm.selectPreset(it) }
        if (state.editing) Column(Modifier.heightIn(max = 280.dp)) { LayerEditor(vm, state) }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) {
            IconButton(onClick = vm::toggleEditor) { Icon(Icons.Default.Tune, null, tint = Color.White) }
        }
    }
}

/** Decodes [uri] upright, downsampled so the long edge is at most [maxSize] (powers of two). */
private fun load(context: android.content.Context, uri: Uri, maxSize: Int): Bitmap {
    val cr = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2
    val bmp = cr.openInputStream(uri)!!.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: error("Can't decode image")
    val rotation = cr.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
    return PhotoCapture.rotate(bmp, rotation)
}
