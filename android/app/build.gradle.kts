plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.moviedeck.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.xkingtv.ni"
        // API 21+ so 1st/2nd-gen Fire TV Stick (Android 5/6) can install
        minSdk = 21
        targetSdk = 35
        versionCode = 5
        versionName = "1.0.4"

        // Hidden Xtream Codes portal DNS — compiled into BuildConfig, never displayed in the UI.
        buildConfigField("String", "XTREAM_BASE_URL", "\"http://simplemedia.tech\"")

        // Remote updates via GitHub Releases — this repo hosts the .apk assets;
        // release tags must be versions like v1.1.0.
        buildConfigField("String", "GITHUB_RELEASES_URL", "\"https://api.github.com/repos/hshaw7753/xkingtv-releases/releases/latest\"")
    }

    signingConfigs {
        create("release") {
            storeFile = file("../../xkingtv-release.keystore")
            storePassword = "xking2026"
            keyAlias = "xkingtv"
            keyPassword = "xking2026"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.media3.common.util.UnstableApi"
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Bundled MovieDeck web app served over a clean https origin inside a WebView
    implementation("androidx.webkit:webkit:1.12.1")

    // Native hardware-accelerated Media3 ExoPlayer (HLS, MPEG-TS, DASH, MP4, MKV)
    val media3Version = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("androidx.media3:media3-exoplayer-dash:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-datasource-okhttp:$media3Version")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
}
