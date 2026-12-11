package ir.thepoo7an.north.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.opengl.GLSurfaceView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.res.stringResource
import ir.thepoo7an.north.R
import ir.thepoo7an.north.camera.FlashMode
import ir.thepoo7an.north.effects.LutStore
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
    // Flash has a mode (auto/on/off); the torch is an independent steady light.
    var flashMode by remember { mutableStateOf(FlashMode.Auto) }
    var torch by remember { mutableStateOf(false) }
    var evIndex by remember { mutableStateOf(0) }
    var zoom by remember { mutableStateOf(1f) }
    var timer by remember { mutableStateOf(0) }            // seconds; 0 = off
    var countdown by remember { mutableStateOf(0) }         // seconds left, while counting
    var shutterFlash by remember { mutableStateOf(false) }  // white flash after a shot
    var thumbsKey by remember { mutableStateOf(0) }         // bumped so the gallery thumb reloads
    // Reported by CameraX per bind: a clockwise turn from the sensor buffer to the screen.
    var sensorDegrees by remember { mutableStateOf(0) }
    var bufferAspect by remember { mutableStateOf(4f / 3f) }
    // Shown by "Diagnose camera" so a bad preview can be reported with real numbers instead
    // of a guess: the reported turn, mirror flag, buffer aspect and the exact frame size.
    var diag by remember { mutableStateOf("") }
    var showDiag by remember { mutableStateOf(false) }

    // Requested the first time the user switches to video, not at app launch.
    LaunchedEffect(Unit) { LutStore.refresh(context) }
    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // Imported .cube looks are loaded once at startup and prepended to the preset strip.
    val importLut = rememberLutImporter { lut ->
        vm.addImportedLook(lut)
    }

    val photoSize = caps.sizes.getOrNull(sizeIndex)?.size

    LaunchedEffect(texture, back, photoSize, natural, video) {
        val tex = texture ?: return@LaunchedEffect
        camera.bind(owner, tex, back, photoSize, natural, video,
            onCaps = { c ->
                if (c.sizes != caps.sizes) sizeIndex = 0
                caps = c
            },
            onTransform = { degrees, mirrored, aspect ->
                sensorDegrees = degrees
                // Mirroring is still *our* decision (a selfie preview is always mirrored like
                // a mirror), so CameraX's flag is deliberately not forwarded: honouring both
                // would flip twice and hand the user an un-mirrored selfie.
                bufferAspect = aspect
                diag = "rotation=$degrees  mirror=$mirrored  buffer=${"%.2f".format(aspect)}  " +
                       "sensor=${caps.sensorRotation}  size=${caps.sizes.firstOrNull()?.label ?: "?"}"
            },
        )
    }
    LaunchedEffect(state.layers, renderer) { renderer?.layers = state.layers }
    val thumbs = remember { androidx.compose.runtime.mutableStateMapOf<String, androidx.compose.ui.graphics.ImageBitmap>() }
    LaunchedEffect(state.presets, renderer) {
        renderer?.thumbPresets = state.presets
        renderer?.onThumb = { name, bmp -> thumbs[name] = bmp.asImageBitmap() }
    }
    LaunchedEffect(back, renderer) { renderer?.setMirror(!back) }
    // The view is locked to portrait, so the frame is 3:4; the turn itself comes from CameraX.
    LaunchedEffect(renderer, sensorDegrees, bufferAspect) {
        renderer?.setOrientation(sensorDegrees, bufferAspect, 3f / 4f)
    }
    // CameraX keeps these on the camera object, so they are re-applied after each rebind.
    LaunchedEffect(caps, flashMode) { camera.setFlash(flashMode) }
    LaunchedEffect(caps, torch) { camera.setTorch(torch) }
    LaunchedEffect(caps, evIndex) { camera.setExposure(evIndex) }
    LaunchedEffect(caps, zoom) { camera.setZoom(zoom) }
    // A white overlay is the only "the shutter fired" feedback a silent capture gives.
    LaunchedEffect(shutterFlash) { if (shutterFlash) { delay(90); shutterFlash = false } }

    LaunchedEffect(focusAt) { if (focusAt != null) { delay(900); focusAt = null } }
    LaunchedEffect(recording) {
        elapsed = 0L
        while (recording) { delay(200); elapsed += 200 }
    }

    Column(Modifier.fillMaxSize().background(NorthColors.Black)) {
        // ── viewfinder ──────────────────────────────────────────────────────────────
        Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                // The 4:3 sensor is *portrait* once turned upright for a phone held the normal
                // way, so the frame is 3:4, not 4:3 — a landscape box was why it looked tiny and
                // wide. It now takes the full available height, matching West's full-bleed print.
                val aspect = 3f / 4f
                val w = minOf(maxWidth, maxHeight * aspect, 900.dp)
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
                    if (showDiag) {
                        Text(
                            diag,
                            color = Color.White,
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(6.dp),
                        )
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassPill(
                            if (back) stringResource(R.string.back_camera) else stringResource(R.string.front_camera),
                            onClick = { if (!recording) back = !back },
                            // Long-press shows the transform numbers; a tap still flips the lens.
                            onLongClick = { showDiag = !showDiag },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Flash cycles Auto → On → Off; long-press makes it the torch.
                            GlassIcon(
                                NorthIcons.Flash,
                                stringResource(R.string.flash),
                                onClick = {
                                    flashMode = when (flashMode) {
                                        FlashMode.Auto -> FlashMode.On
                                        FlashMode.On -> FlashMode.Off
                                        FlashMode.Off -> FlashMode.Auto
                                    }
                                },
                                selected = flashMode != FlashMode.Off,
                                badge = flashMode.name.first().toString(),
                            )
                            if (caps.hasFlash) {
                                GlassIcon(NorthIcons.Torch, stringResource(R.string.torch),
                                    onClick = { torch = !torch }, selected = torch)
                            }
                            GlassIcon(NorthIcons.Exposure, stringResource(R.string.exposure),
                                onClick = {
                                    // Step through the device's EV range, then wrap.
                                    val steps = listOf(-2, -1, 0, 1, 2).filter {
                                        it >= caps.evRange.start && it <= caps.evRange.endInclusive
                                    }.ifEmpty { listOf(0) }
                                    val i = steps.indexOf(evIndex).let { if (it < 0) 0 else it }
                                    evIndex = steps[(i + 1) % steps.size]
                                },
                                selected = evIndex != 0,
                                badge = if (evIndex == 0) null else "%+d".format(evIndex),
                            )
                            GlassIcon(NorthIcons.Grid, stringResource(R.string.grid),
                                onClick = { grid = !grid }, selected = grid)
                            GlassIcon(
                                if (video) NorthIcons.Video else NorthIcons.Camera,
                                stringResource(if (video) R.string.switch_to_photo else R.string.switch_to_video),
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
                                GlassPill(stringResource(R.string.ratio_4_3), selected = true, onClick = { })
                                GlassPill(stringResource(R.string.natural), selected = natural,
                                    onClick = { if (!recording) natural = !natural })
                                GlassPill(
                                    when (timer) {
                                        3 -> stringResource(R.string.timer_3s)
                                        10 -> stringResource(R.string.timer_10s)
                                        else -> stringResource(R.string.timer_off)
                                    },
                                    selected = timer != 0,
                                    onClick = { timer = when (timer) { 0 -> 3; 3 -> 10; else -> 0 } },
                                )
                            } else {
                                GlassPill(stringResource(R.string.fps_24), selected = true, onClick = { })
                            }
                        }
                        GlassIcon(NorthIcons.Tune, stringResource(R.string.adjust), onClick = { sheetOpen = !sheetOpen },
                            selected = sheetOpen)
                    }
                }
            }
        }

        PresetStrip(state = state, thumbs = thumbs, onSelect = { vm.selectPreset(it) })

        if (sheetOpen) LayerSheet(vm = vm, state = state, onImportLut = importLut, onClose = { sheetOpen = false })

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The gallery button shows the last shot North saved, refreshed after each capture.
            LastPhotoThumbnail(refreshKey = thumbsKey, onClick = onOpenGallery, size = 50.dp)
            ShutterButton(
                video = video, recording = recording, busy = busy || countdown > 0,
                countdown = countdown,
                onClick = {
                    if (video) {
                        if (recording) { camera.stopRecording(); recording = false; return@ShutterButton }
                        // Asking for the mic the first time you switch to video beats asking
                        // for it at launch: a photo-only user never sees the dialog.
                        val audio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                PackageManager.PERMISSION_GRANTED || run {
                            audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            false
                        }
                        val layers = state.layers
                        recording = true
                        haptic(context)
                        camera.startRecording(audio) { file ->
                            recording = false
                            if (file == null) {
                                Toast.makeText(context, R.string.recording_failed, Toast.LENGTH_SHORT).show()
                                return@startRecording
                            }
                            busy = true
                            scope.launch {
                                // The raw recording is a cache file: drop it whether the export
                                // worked, failed or was cancelled.
                                val msg = try {
                                    runCatching { VideoFilm.exportToGallery(context, Uri.fromFile(file), layers) }
                                        .fold({ context.getString(R.string.saved_to_movies) },
                                            { context.getString(R.string.export_failed, it.message ?: "") })
                                } finally {
                                    file.delete()
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                busy = false
                            }
                        }
                        return@ShutterButton
                    }
                    scope.launch {
                        // Self timer: count down on the button, then fire.
                        if (timer > 0) {
                            for (s in timer downTo 1) { countdown = s; haptic(context); delay(1000) }
                            countdown = 0
                        }
                        busy = true
                        shutterFlash = true
                        haptic(context)
                        val msg = runCatching {
                            PhotoCapture.takeAndSave(context, camera.imageCapture, state.layers, front = !back)
                        }.fold(
                            { photo ->
                                thumbsKey++
                                if (photo.downscaled)
                                    context.getString(R.string.saved_size, photo.width, photo.height)
                                else context.getString(R.string.saved_to)
                            },
                            { context.getString(R.string.capture_failed, it.message ?: "") },
                        )
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        busy = false
                    }
                },
            )
            RoundAction(NorthIcons.Tune, stringResource(R.string.adjust),
                onClick = { sheetOpen = !sheetOpen }, selected = sheetOpen, size = 50.dp)
        }
    }

    // White overlay for the shutter "blink"; clipped to the viewfinder area.
    if (shutterFlash) {
        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
    }
}

/** Short, sharp tap — the physical feedback a silent capture otherwise lacks. */
private fun haptic(context: android.content.Context) {
    val vibrator = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE)
            as? android.os.VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator
    }
    runCatching { vibrator?.vibrate(android.os.VibrationEffect.createOneShot(18, 120)) }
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
internal fun PresetStrip(
    state: CameraUiState,
    thumbs: Map<String, androidx.compose.ui.graphics.ImageBitmap> = emptyMap(),
    onSelect: (Preset) -> Unit,
) {
    val withImported = remember(state.presets, state.userPresets) {
        // Imported LUTs become single-layer "looks" at the end of the strip.
        state.presets
    }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(withImported) { p ->
            PresetTile(preset = p, thumb = thumbs[p.name], selected = p.name == state.preset.name, onClick = { onSelect(p) })
        }
    }
}

/**
 * One preset tile: the live scene through that preset when the camera renderer has drawn
 * one ([thumb]), otherwise a colour swatch of the look (editor, first frames).
 */
@Composable
internal fun PresetTile(preset: Preset, thumb: androidx.compose.ui.graphics.ImageBitmap? = null,
                        selected: Boolean, onClick: () -> Unit) {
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
            if (thumb != null) {
                androidx.compose.foundation.Image(thumb, null, Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            } else if (preset.layers.isEmpty()) {
                Text("—", color = NorthColors.TextDim, fontSize = 16.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            presetName(preset.name),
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
private fun LayerSheet(vm: CameraViewModel, state: CameraUiState, onImportLut: () -> Unit, onClose: () -> Unit) {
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
            SegmentedTabs(listOf(stringResource(R.string.layers), stringResource(R.string.presets)), tab, onSelect = { tab = it })
            Spacer(Modifier.weight(1f))
            GlassIcon(NorthIcons.X, stringResource(R.string.close), onClick = onClose, size = 30.dp)
        }
        if (tab == 0) LayerEditor(vm, state) else PresetLibrary(vm, state, onImportLut)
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
            Text(stringResource(R.string.no_layers),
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
                Text("+ " + stringResource(R.string.add_layer), color = NorthColors.Cream, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(NorthColors.SurfaceHigh)
                        .clickable { adding = true }.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        val layer = state.layers.getOrNull(open)
        if (layer != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(layerLabel(layer), color = NorthColors.Cream, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                if (layer.lut != null) SmallAction(stringResource(R.string.next_look)) { vm.nextLut(open) }
                SmallAction(stringResource(if (layer.enabled) R.string.hide else R.string.show)) { vm.toggleLayer(open) }
                SmallAction(stringResource(R.string.move_up)) { vm.move(open, true); open = (open - 1).coerceAtLeast(0) }
                SmallAction(stringResource(R.string.remove)) { vm.removeLayer(open); open = 0 }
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
internal fun PresetLibrary(vm: CameraViewModel, state: CameraUiState, onImportLut: () -> Unit) {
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
            SmallAction(stringResource(R.string.save_current_look)) { name = ""; naming = true }
            SmallAction(stringResource(R.string.import_lut)) { onImportLut() }
            if (state.layers.isNotEmpty()) SmallAction(stringResource(R.string.clear_layers)) { vm.clearLayers() }
        }
    }
    if (naming) {
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(stringResource(R.string.save_preset)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.preset_name)) }) },
            confirmButton = { TextButton(onClick = { vm.savePreset(name); naming = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    confirmDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_preset, presetName(p.name))) },
            confirmButton = { TextButton(onClick = { vm.deletePreset(p); confirmDelete = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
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

@Composable
private fun layerLabel(l: EffectLayer): String =
    if (l.type == EffectType.Color) lutName(Luts.get(l.lut)?.name ?: "Color") else effectName(l.type)

/** Every effect you can stack, one tap away. */
@Composable
internal fun AddEffectDialog(onDismiss: () -> Unit, onPick: (EffectType) -> Unit) {
    val all = EffectType.entries.drop(1)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_layer)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(all) { t ->
                    Text(
                        effectName(t), color = NorthColors.Cream, fontSize = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onPick(t) }
                            .padding(vertical = 9.dp, horizontal = 4.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
