plugins {
    id("com.android.application")
    // Kotlin support is built into AGP 9; only the Compose compiler plugin is applied.
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "ir.thepoo7an.north"
    // Compiled and targeted at Android 17; still installable back to Android 10 (API 29).
    compileSdk = 37
    defaultConfig {
        applicationId = "ir.thepoo7an.north"
        minSdk = 29
        targetSdk = 37
        // Release builds pass these from the tag (see .github/workflows/release.yml).
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "0.1.0"
    }
    signingConfigs {
        // Shared debug key so test builds from CI install over each other (not for release).
        getByName("debug") {
            storeFile = file("debug.p12")
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "northdebug"
            keyPassword = "android"
        }
        create("release") {
            val ks = System.getenv("NORTH_KEYSTORE_PATH")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("NORTH_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("NORTH_KEY_ALIAS")
                // A PKCS12 key usually carries the store password rather than a separate one,
                // so fall back to it instead of failing with an empty key password.
                keyPassword = System.getenv("NORTH_KEY_PASSWORD")
                    ?: System.getenv("NORTH_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (System.getenv("NORTH_KEYSTORE_PATH") != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true }
}

dependencies {
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-transformer:$media3")
    implementation("androidx.media3:media3-effect:$media3")
    implementation("androidx.media3:media3-common:$media3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
}
