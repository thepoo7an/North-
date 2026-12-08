package ir.thepoo7an.north.ui

import android.opengl.GLSurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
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
    var texture by remember { mutableStateOf<android.graphics.SurfaceTexture?>(null) }
    var back by remember { mutableStateOf(true) }
    var caps by remember { mutableStateOf(ir.thepoo7an.north.camera.CameraCaps()) }
    var sizeIndex by remember { mutableStateOf(0) }
    var pro by remember { mutableStateOf(ProSettings()) }
    var showPro by remember { mutableStateOf(false) }
    val photoSize = caps.sizes.getOrNull(sizeIndex)?.size

    // (Re)bind whenever the GL surface, lens or photo size changes.
    LaunchedEffect(texture, back, photoSize) {
        val tex = texture ?: return@LaunchedEffect
        camera.bind(owner, tex, back, photoSize) { c ->
            if (c.sizes != caps.sizes) sizeIndex = 0
            caps = c
            camera.setExposureIndex(pro.ev); camera.setManual(pro.iso, pro.shutterNs)
        }
    }
    LaunchedEffect(pro) { camera.setExposureIndex(pro.ev); camera.setManual(pro.iso, pro.shutterNs) }

    LaunchedEffect(state.layers, renderer) { renderer?.layers = state.layers }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).padding(top = 48.dp)) {
            AndroidView(factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    val r = FilmRenderer(this) { tex -> post { texture = tex } }
                    setRenderer(r)
                    renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    renderer = r
                }
            }, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().pointerInput(caps) {
                detectTapGestures { o -> camera.focus(o.x / size.width, o.y / size.height, caps.sensorRotation) }
            })
            Row(Modifier.align(Alignment.TopCenter).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                caps.sizes.getOrNull(sizeIndex)?.let { ps ->
                    Pill(ps.label) { sizeIndex = (sizeIndex + 1) % caps.sizes.size }
                }
                Pill(if (showPro) "PRO \u2713" else "PRO") { showPro = !showPro }
                Pill(if (back) "Back" else "Front") { back = !back; pro = ProSettings() }
            }
        }
        if (showPro) ProControls(caps, pro) { pro = it }

        Spacer(Modifier.height(12.dp))
        PresetRow(vm, state)

        if (state.editing) LayerEditor(vm, state) else Spacer(Modifier.weight(1f))

        Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm::toggleEditor) { Icon(Icons.Default.Tune, null, tint = Color.White) }
            Box(Modifier.size(72.dp).border(4.dp, Color.White, CircleShape).padding(6.dp)
                .clip(CircleShape).background(if (busy) Color.Gray else Color.White).clickable(enabled = !busy) {
                    busy = true
                    scope.launch {
                        val msg = runCatching { PhotoCapture.takeAndSave(context, camera.imageCapture, state.layers) }
                            .fold({ "Saved to Pictures/North" }, { "Capture failed: ${it.message}" })
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        busy = false
                    }
                })
            IconButton(onClick = onOpenGallery) { Icon(Icons.Default.PhotoLibrary, null, tint = Color.White) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.LayerEditor(vm: CameraViewModel, state: CameraUiState) {
    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
        state.layers.forEachIndexed { i, l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val label = if (l.type == EffectType.Lut) ir.thepoo7an.north.effects.Luts.get(l.lut)?.name ?: "Film" else l.type.label
                Text(label, color = if (l.enabled) Color.White else Color.Gray,
                    modifier = Modifier.width(84.dp).combinedClickable(
                        onClick = { if (l.type == EffectType.Lut) vm.nextLut(i) },
                        onLongClick = { vm.toggleLayer(i) }))
                Slider(value = l.amount, onValueChange = { vm.setAmount(i, it) },
                    valueRange = l.type.min..l.type.max, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.move(i, true) }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, null, tint = Color.White) }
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun PresetRow(vm: CameraViewModel, state: CameraUiState) {
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<ir.thepoo7an.north.effects.Preset?>(null) }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(state.presets) { p ->
            val sel = p == state.preset
            Text(p.name, color = if (sel) Color.Black else Color.White,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (sel) Color.White else Color(0x22FFFFFF))
                    .combinedClickable(onClick = { vm.selectPreset(p) },
                        onLongClick = { if (p.custom) confirmDelete = p })
                    .padding(horizontal = 14.dp, vertical = 8.dp))
        }
        item {
            Text("+ Save", color = Color.White, modifier = Modifier.clip(RoundedCornerShape(50))
                .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(50))
                .clickable { name = ""; naming = true }.padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
    if (naming) AlertDialog(onDismissRequest = { naming = false },
        title = { Text("Save preset") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton(onClick = { vm.savePreset(name); naming = false }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } })
    confirmDelete?.let { p ->
        AlertDialog(onDismissRequest = { confirmDelete = null },
            title = { Text("Delete \"${p.name}\"?") },
            confirmButton = { TextButton(onClick = { vm.deletePreset(p); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } })
    }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Text(text, color = Color.White, modifier = Modifier.clip(RoundedCornerShape(50))
        .background(Color(0x66000000)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp))
}
