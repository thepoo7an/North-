package ir.thepoo7an.north.ui

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.thepoo7an.north.R
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.thepoo7an.north.camera.PhotoCapture
import ir.thepoo7an.north.gl.PhotoProcessor
import ir.thepoo7an.north.ui.theme.NorthColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREVIEW_MAX = 1600

/**
 * Edit a gallery photo with the same presets and layer stack as the camera, then export at
 * the best resolution this device's GPU pipeline can handle. Chrome matches the camera so
 * moving between the two screens feels like one app.
 */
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
                Toast.makeText(context, context.getString(R.string.cant_open_photo, e.message ?: ""), Toast.LENGTH_SHORT).show()
                onClose()
                null
            }
    }
    // Render on the shared GL thread; two renders in flight used to race the EGL context.
    LaunchedEffect(source, state.layers) {
        val src = source ?: return@LaunchedEffect
        delay(40)
        shown = runCatching {
            withContext(PhotoProcessor.dispatcher) { PhotoProcessor.process(src, state.layers).bitmap }
        }.getOrElse { e ->
            Toast.makeText(context, context.getString(R.string.preview_failed, e.message ?: ""), Toast.LENGTH_SHORT).show()
            null
        }
    }

    Column(Modifier.fillMaxSize().background(NorthColors.Black)) {
        // ── top bar ─────────────────────────────────────────────────────────────────
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIcon(NorthIcons.Back, "Back", onClick = onClose, size = 38.dp)
            Text(stringResource(R.string.edit), color = NorthColors.Cream, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            ExportButton(exporting = exporting, enabled = source != null) {
                exporting = true
                scope.launch {
                    val msg = runCatching { PhotoCapture.exportEdited(context, uri, state.layers) }
                        .fold({ photo ->
                            if (photo.downscaled) context.getString(R.string.saved_size, photo.width, photo.height)
                            else context.getString(R.string.saved_to)
                        }, { context.getString(R.string.export_failed, it.message ?: "") })
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    exporting = false
                }
            }
        }

        // ── photo on a "print" ──────────────────────────────────────────────────────
        Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 10.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val bmp = shown
                val ratio = if (bmp != null && bmp.height > 0) bmp.width.toFloat() / bmp.height else 4f / 3f
                val w = minOf(maxWidth, maxHeight * ratio)
                Box(
                    Modifier.size(width = w, height = w / ratio)
                        .clip(RoundedCornerShape(14.dp))
                        .background(NorthColors.Chrome),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bmp != null) {
                        Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        CircularProgressIndicator(color = NorthColors.Cream, strokeWidth = 2.dp)
                    }
                }
            }
        }

        PresetStrip(state = state, onSelect = { vm.selectPreset(it) })

        run {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(NorthColors.Surface)
                    .padding(horizontal = 14.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.layers), color = NorthColors.Cream, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                LayerEditor(vm, state)
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/** Cream pill for the one committing action on the screen. */
@Composable
private fun ExportButton(exporting: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) NorthColors.Cream else NorthColors.SurfaceHigh)
            .clickable(enabled = enabled && !exporting, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (exporting) {
            CircularProgressIndicator(Modifier.size(14.dp), color = NorthColors.Black, strokeWidth = 2.dp)
        } else {
            Icon(NorthIcons.Check, null, tint = NorthColors.Black, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.save), color = NorthColors.Black, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
