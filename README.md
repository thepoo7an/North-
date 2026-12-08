# North

A film-inspired camera and photo editor for Android. Kotlin, Jetpack Compose, CameraX and an OpenGL ES 3 shader pipeline.

## Status: phase 1 (photo MVP)
- [x] Live camera preview rendered through a GLSL film shader
- [x] Effects: exposure, contrast, saturation, warmth, tint, fade, halation, vignette, luminance-weighted grain
- [x] Effect layer stack (add, remove, reorder, strength) and built-in presets
- [x] Processed full-resolution capture (offscreen GL render of ImageCapture output, camera EXIF kept, saved to Pictures/North)
- [x] Edit gallery photos with the same pipeline (photo picker, live preview, full-res export)
- [x] 3D LUT film looks (Amber, Dusk, Print 98, Slide, Silver; .cube parser ready for imports) and saved custom presets
- [x] Multi-pass pipeline so layer order affects the result (one pass per layer, ping-pong FBOs)
- [x] Feature parity with West (photo): Color / Texture / Light layers + 21 effects, 7 presets, 12/24/48 MP, Natural capture, grid, tap-to-focus, front/back. Min Android 10 (API 29)
- [x] Video: 4:3, 24 fps recording (CameraX), film layers applied on export via Media3 Transformer (same GL pipeline), saved to Movies/North
- [ ] Phase 2: 4:3 video with Media3 Transformer
