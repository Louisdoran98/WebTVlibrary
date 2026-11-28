plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.example.webtvlibrary"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.webtvlibrary"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlinOptions {
        jvmTarget = "21"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    // Jetpack Compose & Compose for TV
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.tv:tv-material:1.1.0") //

    // Media3 ExoPlayer (HLS/DASH/MP4 playback)
    implementation("androidx.media3:media3-exoplayer:1.11.1") //
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1") //
    implementation("androidx.media3:media3-ui:1.11.1") //

    // HTML Scraper & Image Loading
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("io.coil-kt:coil-compose:2.7.0")
}
