plugins {
    // AGP 9 requires SDK 37 support for targeting Android 17 and has Kotlin built in,
    // so the standalone org.jetbrains.kotlin.android plugin must not be applied any more.
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
