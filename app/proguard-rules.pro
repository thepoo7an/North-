# Keep annotations used by CameraX/Media3/Compose at runtime.
-keepattributes *Annotation*, InnerClasses, Signature, RuntimeVisibleAnnotations

# Java 17 record/reflection support used by some AndroidX libraries.
-dontwarn kotlinx.serialization.**

# OpenGL entry points are called from native code and must keep their names.
-keep class android.opengl.** { *; }
-keep class javax.microedition.khronos.** { *; }

# Preset/layer data is serialised to and read back from JSON by hand in PresetStore and
# LutStore. R8 is free to rename fields the JSON keys are written as literals for, but the
# enum names are used as stable ids, so keep them.
-keepclassmembers enum ir.thepoo7an.north.effects.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Compose runtime looks up composable classes reflectively for tooling; harmless but noisy.
-dontwarn androidx.compose.**
