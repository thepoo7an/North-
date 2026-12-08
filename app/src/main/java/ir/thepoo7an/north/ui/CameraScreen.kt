package ir.thepoo7an.north.ui

import android.opengl.GLSurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import android.widget.Toast
import ir.thepoo7an.north.camera.PhotoCapture
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.thepoo7an.north.camera.CameraController
import ir.thepoo7an.north.effects.EffectType
import ir.thepoo7an.north.effects.Presets
import ir.thepoo7an.north.effects.resolve
import ir.thepoo7an.north.gl.FilmRenderer

@Composable
fun CameraScreen(onOpenGallery: () -> Unit, vm: CameraViewModel = viewModel(key = "camera")) {
    val state by vm.state.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    var renderer by remember { mutableStateOf<FilmRenderer?>(null) }
    val context = LocalContext.current
    val camera = remember { CameraController(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(state.layers, renderer) { renderer?.values = state.layers.resolve() }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).padding(top = 48.dp)) {
            AndroidView(factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    val r = FilmRenderer(this) { tex -> post { camera.bind(owner, tex) } }
                    setRenderer(r)
                    renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    renderer = r
                }
            }, modifier = Modifier.fillMaxSize())
        }

        Spacer(Modifier.height(12.dp))
        PresetRow(state.preset) { vm.selectPreset(it) }

        if (state.editing) LayerEditor(vm, state) else Spacer(Modifier.weight(1f))

        Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm::toggleEditor) { Icon(Icons.Default.Tune, null, tint = Color.White) }
            Box(Modifier.size(72.dp).border(4.dp, Color.White, CircleShape).padding(6.dp)
                .clip(CircleShape).background(if (busy) Color.Gray else Color.White).clickable(enabled = !busy) {
                    busy = true
                    scope.launch {
                        val msg = runCatching { PhotoCapture.takeAndSave(context, camera.imageCapture, state.layers.resolve()) }
                            .fold({ "Saved to Pictures/North" }, { "Capture failed: ${it.message}" })
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        busy = false
                    }
                })
            IconButton(onClick = onOpenGallery) { Icon(Icons.Default.PhotoLibrary, null, tint = Color.White) }
        }
    }
}

@Composable
internal fun ColumnScope.LayerEditor(vm: CameraViewModel, state: CameraUiState) {
    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
        state.layers.forEachIndexed { i, l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(l.type.label, color = Color.White, modifier = Modifier.width(84.dp))
                Slider(value = l.amount, onValueChange = { vm.setAmount(i, it) },
                    valueRange = l.type.min..l.type.max, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.move(i, true) }) { Icon(Icons.Default.KeyboardArrowUp, null, tint = Color.White) }
                IconButton(onClick = { vm.removeLayer(i) }) { Icon(Icons.Default.Close, null, tint = Color.White) }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(EffectType.entries) { t ->
                AssistChip(onClick = { vm.addLayer(t) }, label = { Text("+ ${t.label}") })
            }
        }
    }
}

@Composable
internal fun PresetRow(selected: ir.thepoo7an.north.effects.Preset, onSelect: (ir.thepoo7an.north.effects.Preset) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(Presets.all) { p ->
            val sel = p == selected
            Text(p.name, color = if (sel) Color.Black else Color.White,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (sel) Color.White else Color(0x22FFFFFF))
                    .clickable { onSelect(p) }.padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
}
