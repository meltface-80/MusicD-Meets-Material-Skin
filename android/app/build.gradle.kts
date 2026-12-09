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
 */
android {
    namespace = "com.musicd.material"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.musicd.material"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the debug key until the owner names a release key: a build for testing, never published.
            signingConfig = signingConfigs.getByName("debug")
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
    implementation("androidx.media3:media3-session:1.8.0")
}
