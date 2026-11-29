plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.quantstrato.quantmusic"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.quantstrato.quantmusic"
        minSdk = 24
        targetSdk = 35
        // 版本策略：从 0.1beta 起每版 +0.05，versionCode = 版本号 × 100
        versionCode = 15
        versionName = "0.15beta"
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        // 固定密钥：debug / release 与后续版本共用，保证可直接覆盖升级
        create("quantmusic") {
            storeFile = rootProject.file("keystore/quantmusic.jks")
            storePassword = "quantmusic"
            keyAlias = "quantmusic"
            keyPassword = "quantmusic"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("quantmusic")
        }
        release {
            signingConfig = signingConfigs.getByName("quantmusic")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // 播放内核：Media3 / ExoPlayer（MP3 / AAC / FLAC / WAV / OGG / Opus / ALAC / AC-3 / E-AC-3 等）
    implementation("androidx.media3:media3-exoplayer:1.5.0")
    implementation("androidx.media3:media3-session:1.5.0")
    implementation("androidx.media3:media3-common:1.5.0")
    implementation("androidx.media3:media3-extractor:1.5.0")
    implementation("androidx.media3:media3-datasource:1.5.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
