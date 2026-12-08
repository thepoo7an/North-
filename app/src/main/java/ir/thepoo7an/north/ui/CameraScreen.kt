package ir.thepoo7an.north.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.opengl.GLSurfaceView
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Grid3x3
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.thepoo7an.north.camera.CameraCaps
import ir.thepoo7an.north.camera.CameraController
import ir.thepoo7an.north.camera.PhotoCapture
import ir.thepoo7an.north.effects.EffectLayer
import ir.thepoo7an.north.effects.EffectType
import ir.thepoo7an.north.effects.Luts
import ir.thepoo7an.north.effects.Preset
import ir.thepoo7an.north.gl.FilmRenderer
import ir.thepoo7an.north.gl.PhotoProcessor
import ir.thepoo7an.north.ui.theme.NorthColors
import ir.thepoo7an.north.video.VideoFilm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val THUMB_MAX = 240

/**
 * Full-bleed 4:3 viewfinder with rounded corners, glass controls floating over the image, a
 * live preset strip and a bottom sheet that doubles as the layer editor. This follows the
 * visual language of the iOS app it is modelled on: the photo is the interface and
 * everything else is translucent chrome.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CameraScreen(onOpenGallery: () -> Unit, vm: CameraViewModel = viewModel(key = "camera")) {
    val state by vm.state.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val camera = remember { CameraController(context) }

    var renderer by remember { mutableStateOf<FilmRenderer?>(null) }
    var busy by remember { mutableStateOf(false) }
    var texture by remember { mutableStateOf<android.graphics.SurfaceTexture?>(null) }
    var back by remember { mutableStateOf(true) }
    var caps by remember { mutableStateOf(CameraCaps()) }
    var sizeIndex by remember { mutableStateOf(0) }
    var natural by remember { mutableStateOf(false) }
    var grid by remember { mutableStateOf(true) }
    var video by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var elapsed by remember { mutableStateOf(0L) }
    var focusAt by remember { mutableStateOf<Offset?>(null) }
    var sheetOpen by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }

    val photoSize = caps.sizes.getOrNull(sizeIndex)?.size

    LaunchedEffect(texture, back, photoSize, natural, video) {
        val tex = texture ?: return@LaunchedEffect
        camera.bind(owner, tex, back, photoSize, natural, video) { c ->
            if (c.sizes != caps.sizes) sizeIndex = 0
            caps = c
        }
    }
    LaunchedEffect(state.layers, renderer) { renderer?.layers = state.layers }
    LaunchedEffect(back, renderer) { renderer?.setMirror(!back) }

    LaunchedEffect(focusAt) { if (focusAt != null) { delay(900); focusAt = null } }
    LaunchedEffect(recording) {
        elapsed = 0L
        while (recording) { delay(200); elapsed += 200 }
    }

    Column(Modifier.fillMaxSize().background(NorthColors.Black)) {
        // ── viewfinder ──────────────────────────────────────────────────────────────
        Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                // Largest 4:3 "print" that fits the space the chrome leaves. On tablets the
                // height would otherwise make it enormous, so it is capped and centred.
                val aspect = 4f / 3f
                val byHeight = if (maxWidth / maxHeight > aspect) maxHeight * aspect else maxWidth
                val w = minOf(byHeight, maxWidth, 560.dp)
                Box(
                    Modifier
                        .size(width = w, height = w / aspect)
                        .clip(RoundedCornerShape(18.dp))
                        .background(NorthColors.Chrome),
                ) {
                    AndroidView(factory = { ctx ->
                        GLSurfaceView(ctx).apply {
                            setEGLContextClientVersion(3)
                            val r = FilmRenderer(this) { tex -> post { texture = tex } }
                            setRenderer(r)
                            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                            renderer = r
                        }
                    }, modifier = Modifier.fillMaxSize())

                    if (grid) GridOverlay()

                    Box(Modifier.fillMaxSize().pointerInput(caps) {
                        detectTapGestures { o ->
                            focusAt = o
                            camera.focus(o.x / size.width, o.y / size.height, caps.sensorRotation)
                        }
                    })
                    FocusRing(focusAt)

                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassPill(if (back) "Back" else "Selfie", onClick = { if (!recording) back = !back })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassIcon(
                                if (flash) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                if (flash) "Flash on" else "Flash off",
                                onClick = { flash = !flash }, selected = flash,
                            )
                            GlassIcon(Icons.Default.Grid3x3, "Grid", onClick = { grid = !grid }, selected = grid)
                            GlassIcon(
                                if (video) Icons.Default.Videocam else Icons.Default.PhotoCamera,
                                "Photo or video",
                                onClick = { if (!recording) video = !video }, selected = video,
                            )
                        }
                    }

                    if (recording) {
                        Text(
                            "%d:%02d".format(elapsed / 60000, elapsed / 1000 % 60),
                            color = NorthColors.Record,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 56.dp)
                                .clip(RoundedCornerShape(50))
                                .background(NorthColors.GlassHigh)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }

                    Row(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!video) {
                                GlassPill(
                                    caps.sizes.getOrNull(sizeIndex)?.label ?: "12MP",
                                    onClick = {
                                        if (caps.sizes.isNotEmpty()) sizeIndex = (sizeIndex + 1) % caps.sizes.size
                                    },
                                )
                                GlassPill("4:3", selected = true, onClick = { })
                                GlassPill("Natural", selected = natural,
                                    onClick = { if (!recording) natural = !natural })
                            } else {
                                GlassPill("24 fps", selected = true, onClick = { })
                            }
                        }
                        GlassIcon(Icons.Default.Adjust, "Adjust effects", onClick = { sheetOpen = !sheetOpen },
                            selected = sheetOpen)
                    }
                }
            }
        }

        PresetStrip(state = state, onSelect = { vm.selectPreset(it) })

        if (sheetOpen) LayerSheet(vm = vm, state = state, onClose = { sheetOpen = false })

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundAction(Icons.Default.PhotoLibrary, "Open a photo", onClick = onOpenGallery, size = 50.dp)
            ShutterButton(video = video, recording = recording, busy = busy, onClick = {
                if (video) {
                    if (recording) { camera.stopRecording(); recording = false; return@ShutterButton }
                    val audio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                    val layers = state.layers
                    recording = true
                    camera.startRecording(audio) { file ->
                        recording = false
                        if (file == null) {
                            Toast.makeText(context, "Recording failed", Toast.LENGTH_SHORT).show()
                            return@startRecording
                        }
                        busy = true
                        scope.launch {
                            // The raw recording is a cache file: drop it whether the export
                            // worked, failed or was cancelled.
                            val msg = try {
                                runCatching { VideoFilm.exportToGallery(context, Uri.fromFile(file), layers) }
                                    .fold({ "Saved to Movies/North" }, { "Export failed: ${it.message}" })
                            } finally {
                                file.delete()
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            busy = false
                        }
                    }
                    return@ShutterButton
                }
                busy = true
                scope.launch {
                    val msg = runCatching {
                        PhotoCapture.takeAndSave(context, camera.imageCapture, state.layers, front = !back)
                    }.fold({ photo ->
                        if (photo.downscaled) "Saved ${photo.width}\u00d7${photo.height} to Pictures/North"
                        else "Saved to Pictures/North"
                    }, { "Capture failed: ${it.message}" })
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    busy = false
                }
            })
            RoundAction(Icons.Default.Adjust, "Adjust effects", onClick = { sheetOpen = !sheetOpen },
                selected = sheetOpen, size = 50.dp)
        }
    }
}

/**
 * Tap-to-focus target: an amber ring that eases out. Drawn over the preview and ignores
 * touches, so it never steals the tap that created it.
 */
@Composable
private fun FocusRing(at: Offset?) {
    val shown = at != null
    val progress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(300),
        label = "focus",
    )
    if (at == null && progress == 0f) return
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val o = at ?: return@Canvas
        val radius = 20.dp.toPx() + (1f - progress) * 14.dp.toPx()
        drawCircle(NorthColors.Amber.copy(alpha = 0.9f * progress), radius,
            o, style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()))
    }
}

/**
 * Horizontal preset previews — the tap target that makes the app feel immediate.
 * Shared with the editor, so both screens show the same strip.
 */
@Composable
internal fun PresetStrip(state: CameraUiState, onSelect: (Preset) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(state.presets) { p ->
            PresetTile(preset = p, selected = p.name == state.preset.name, onClick = { onSelect(p) })
        }
    }
}

/**
 * One preset tile. Until live thumbnails can be produced from the camera's SurfaceTexture
 * (that needs a second shared EGL context), the tile is a styled swatch rather than a
 * pretend preview: no misleading grey rectangles.
 */
@Composable
internal fun PresetTile(preset: Preset, selected: Boolean, onClick: () -> Unit) {
    val swatch = remember(preset.name) { swatchFor(preset) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(width = 56.dp, height = 70.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(swatch)
                .then(if (selected) Modifier.border(2.dp, NorthColors.Cream, RoundedCornerShape(12.dp)) else Modifier)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (preset.layers.isEmpty()) {
                Text("—", color = NorthColors.TextDim, fontSize = 16.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            preset.name,
            color = if (selected) NorthColors.Cream else NorthColors.TextFaint,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

/** A rough, honest colour preview of a preset: its LUT applied to a neutral mid grey. */
private fun swatchFor(preset: Preset): Color {
    val lut = preset.layers.firstOrNull { it.type == EffectType.Color }?.lut?.let { Luts.get(it) }
    if (lut == null) return NorthColors.SurfaceHigh
    // Sample the middle of the LUT cube at a few greys and average them.
    val n = lut.size
    var r = 0f; var g = 0f; var b = 0f
    val samples = listOf(0.25f, 0.5f, 0.75f)
    for (v in samples) {
        val i = ((v * (n - 1)).toInt() * n * n + (v * (n - 1)).toInt() * n + (v * (n - 1)).toInt()) * 3
        if (i + 2 < lut.data.size) { r += lut.data[i]; g += lut.data[i + 1]; b += lut.data[i + 2] }
    }
    return Color(r / samples.size, g / samples.size, b / samples.size)
}

/** Bottom sheet with the two things you can edit: the layer stack and the preset library. */
@Composable
private fun LayerSheet(vm: CameraViewModel, state: CameraUiState, onClose: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    Column(
        Modifier
            .fillMaxWidth()
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(NorthColors.Surface)
            .padding(horizontal = 14.dp),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Grabber() }
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SegmentedTabs(listOf("Layers", "Presets"), tab, onSelect = { tab = it })
            Spacer(Modifier.weight(1f))
            GlassIcon(Icons.Default.Close, "Close", onClick = onClose, size = 30.dp)
        }
        if (tab == 0) LayerEditor(vm, state) else PresetLibrary(vm, state)
    }
}

/** Numbered chips select a layer; only that layer's controls are shown, like the reference. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun LayerEditor(vm: CameraViewModel, state: CameraUiState) {
    var open by remember { mutableStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    Column {
        if (state.layers.isEmpty()) {
            Text("No layers. Pick a preset, or add an effect.",
                color = NorthColors.TextDim, fontSize = 12.sp,
                modifier = Modifier.padding(vertical = 10.dp))
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(state.layers) { i, l ->
                val active = i == open
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) NorthColors.Cream else NorthColors.SurfaceHigh)
                        .combinedClickable(onClick = { open = i }, onLongClick = { vm.toggleLayer(i) })
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NumberBadge(i + 1, active)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        layerLabel(l), fontSize = 12.sp, maxLines = 1,
                        color = when {
                            active -> NorthColors.Black
                            l.enabled -> NorthColors.Cream
                            else -> NorthColors.TextFaint
                        },
                    )
                }
            }
            item {
                Text("+ Add", color = NorthColors.Cream, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(NorthColors.SurfaceHigh)
                        .clickable { adding = true }.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        val layer = state.layers.getOrNull(open)
        if (layer != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(layerLabel(layer), color = NorthColors.Cream, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                if (layer.lut != null) SmallAction("Next look") { vm.nextLut(open) }
                SmallAction(if (layer.enabled) "Hide" else "Show") { vm.toggleLayer(open) }
                SmallAction("Up") { vm.move(open, true); open = (open - 1).coerceAtLeast(0) }
                SmallAction("Remove") { vm.removeLayer(open); open = 0 }
            }
            Spacer(Modifier.height(6.dp))
            val params = layer.type.params
            LazyColumn(Modifier.heightIn(max = 150.dp)) {
                itemsIndexed(params) { k, prm ->
                    NorthSlider(
                        label = prm.label,
                        value = layer.value(k),
                        range = prm.min..prm.max,
                        onChange = { vm.setValue(open, k, it) },
                        onReset = { vm.setValue(open, k, prm.default) },
                    )
                }
            }
        }
    }
    if (adding) AddEffectDialog(onDismiss = { adding = false }, onPick = { vm.addLayer(it); adding = false })
}

/** Saved + built-in presets, with save and delete. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun PresetLibrary(vm: CameraViewModel, state: CameraUiState) {
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<Preset?>(null) }
    Column {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.presets) { p ->
                val sel = p.name == state.preset.name
                Text(
                    p.name, fontSize = 12.sp,
                    color = if (sel) NorthColors.Black else NorthColors.Cream,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (sel) NorthColors.Cream else NorthColors.SurfaceHigh)
                        .combinedClickable(
                            onClick = { vm.selectPreset(p) },
                            onLongClick = { if (p.custom) confirmDelete = p },
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("Save current look") { name = ""; naming = true }
            if (state.layers.isNotEmpty()) SmallAction("Clear layers") { vm.clearLayers() }
        }
    }
    if (naming) {
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Save preset") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton(onClick = { vm.savePreset(name); naming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
        )
    }
    confirmDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete \"${p.name}\"?") },
            confirmButton = { TextButton(onClick = { vm.deletePreset(p); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    Text(
        label, color = NorthColors.TextDim, fontSize = 11.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(NorthColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

private fun layerLabel(l: EffectLayer): String =
    if (l.type == EffectType.Color) Luts.get(l.lut)?.name ?: "Color" else l.type.label

/** Every effect you can stack, one tap away. */
@Composable
internal fun AddEffectDialog(onDismiss: () -> Unit, onPick: (EffectType) -> Unit) {
    val all = EffectType.entries.drop(1)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add effect") },
        text = {
            LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(all) { t ->
                    Text(
                        t.label, color = NorthColors.Cream, fontSize = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onPick(t) }
                            .padding(vertical = 9.dp, horizontal = 4.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
