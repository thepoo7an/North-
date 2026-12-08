# North

A film-inspired camera and photo editor for Android. Kotlin, Jetpack Compose, CameraX and an OpenGL ES 3 shader pipeline.

## Status: phase 1 (photo MVP)
- [x] Live camera preview rendered through a GLSL film shader
- [x] Effects: exposure, contrast, saturation, warmth, tint, fade, halation, vignette, luminance-weighted grain
- [x] Effect layer stack (add, remove, reorder, strength) and built-in presets
- [x] Processed full-resolution capture (offscreen GL render of ImageCapture output, camera EXIF kept, saved to Pictures/North)
- [ ] Edit gallery photos with the same pipeline
- [ ] 3D LUT (.cube) color presets, custom user presets
- [ ] Multi-pass pipeline so layer order affects the result
- [ ] Phase 2: 4:3 video with Media3 Transformer
