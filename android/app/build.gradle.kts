import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/*
 * MusicD Material: Material for Lyrion in the app's own window, with native Settings in the skin's look, and Mallard's
 * away-from-home playback — the phone as one of Lyrion's players, reached over the owner's tailnet. The phone's
 * Tailscale engine (libmusicdnet.so, 64-bit ARM only) is Mallard's musicdnet built by CI at the commit
 * android/musicdnet.txt names (.github/workflows/ci.yml); a build without it runs everything but Away from home.
 * The native code (src/main/cpp, the NDK and CMake): Mallard's USB audio driver, for a DAC on the phone's port, and
 * Media3's Opus decoder over libopus, for Opus in float.
 */
android {
    namespace = "com.musicd.material"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.musicd.material"
        minSdk = 26
        targetSdk = 36
        // The skin's own version (MaterialSkin/install.xml without its "100."): code = major·10000 + minor·100 + patch.
        versionCode = 10111
        versionName = "1.1.11"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_static") } }
    }

    ndkVersion = "27.2.12479018"
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }

    // THE RELEASE KEY: the owner's, never in the repository. Given by the environment (CI's secrets; docs/DETAILS.md,
    // Releasing): MUSICD_KEYSTORE (the .jks file's path), MUSICD_KEYSTORE_PASSWORD, MUSICD_KEY_ALIAS, MUSICD_KEY_PASSWORD.
    // Without it a release build is left unsigned (app-release-unsigned.apk), never signed with the debug key.
    val releaseKey = System.getenv("MUSICD_KEYSTORE")?.takeIf { it.isNotBlank() && file(it).isFile }
    signingConfigs {
        if (releaseKey != null) create("release") {
            storeFile = file(releaseKey)
            storePassword = System.getenv("MUSICD_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("MUSICD_KEY_ALIAS")
            keyPassword = System.getenv("MUSICD_KEY_PASSWORD")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseKey != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    lint { checkReleaseBuilds = false }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        // The Tailscale engine is RUN, not loaded: Android runs files only from the extracted native-library folder.
        jniLibs.useLegacyPackaging = true
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    // Everything that is not Android lives in :core, unit-tested on a plain JVM.
    implementation(project(":core"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    // The phone's own player (PhoneService): each track as the plugin sends it, the file or its Ogg Opus.
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    // Media3's Opus decoder module, carried in src/main/java/androidx/media3/decoder/opus over the app's own libopus.
    implementation("androidx.media3:media3-decoder:1.8.0")
    implementation("androidx.media3:media3-extractor:1.8.0")
}
