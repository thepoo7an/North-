# North

A film-inspired camera and photo editor for Android. Kotlin, Jetpack Compose, CameraX and an
OpenGL ES 3 shader pipeline. It is an independent Android take on the layer-based photo app
on iOS — same idea, own colour science, own looks.

## Status: phase 1 (photo + video MVP)

**Capture**
- [x] Live camera preview rendered through a GLSL film shader
- [x] 12 / 24 / 48 MP capture at 4:3, front and back
- [x] Natural capture (noise reduction and sharpening off, keeps sensor grain)
- [x] Grid, tap-to-focus with an on-screen focus ring, selfie mirroring
- [x] Video: 4:3, 24 fps recording, film layers baked on export via Media3 Transformer

**Look engine**
- [x] Color / Texture / Light layers plus 24 effects (halation, bloom, light leak, blur,
      fisheye, threshold, neon, pixel, scan line, distortion blur, solarize, unsharp mask,
      stretch, posterize, chromatic aberration, colour shift, mirror, invert, channel mixer,
      glitch, vignette)
- [x] 3D LUT film looks generated from colour maths (Amber, Ember, Print 98, Slide, Silver)
      and a `.cube` parser for imports
- [x] Multi-pass pipeline: one pass per layer, ping-pong FBOs, so layer order changes the
      result. The same pipeline drives preview, photo export and video export.
- [x] Presets (22 built in) and saved custom presets
- [x] Live preset strip: every tile shows the real scene through that preset, refreshed round-robin from the camera frame

**App**
- [x] Full-bleed viewfinder with glass controls over the image, live-feeling preset strip,
      and a layer editor sheet with numbered chips and per-layer sliders
- [x] Editor for gallery photos, same presets and layers, exported to Pictures/North
- [x] Memory-aware export: the GPU pipeline is capped by heap and `GL_MAX_TEXTURE_SIZE`, and
      the app reports the resolution it actually saved instead of pretending 48 MP worked
- [x] Permission flow that explains itself and links to system settings
- [x] Android 10 through Android 17: minSdk 29, compiled and targeted at SDK 37

## Toolchain
AGP 9.5.3 (Kotlin built in) with the Compose compiler plugin 2.4.21, Gradle 9.2, JDK 17.
CI installs the SDK and Gradle; a local build needs SDK 37 and takes no extra setup.

## Known gaps
- Video export runs in the app process; a foreground service is still needed for long clips
- No tests yet, and no `lint` step in CI

## Project layout
```
app/src/main/java/ir/thepoo7an/north/
  camera/    CameraX binding, capture and gallery import
  effects/   Effect types, LUT generation/parsing, preset storage
  gl/        Shader, multi-pass pipeline, preview renderer, offscreen photo processor
  ui/        Compose screens, shared components, theme
  video/     Media3 export of recorded video through the same pipeline
art/north/   Source artwork for the launcher icon and store assets
```

Releases are built and signed by GitHub Actions; see [docs/RELEASING.md](docs/RELEASING.md).
