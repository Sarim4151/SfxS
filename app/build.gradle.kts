plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.sarim.sfxvault"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sarim.sfxvault"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.2.1"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("updatable") {
            storeFile = file("sfxvault-updatable.jks")
            storePassword = System.getenv("SFXV_STORE_PASS") ?: "sfxvault_sarim_2026"
            keyAlias = System.getenv("SFXV_KEY_ALIAS") ?: "sfxvault"
            keyPassword = System.getenv("SFXV_KEY_PASS") ?: "sfxvault_sarim_2026"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("updatable")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("updatable")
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
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Media3 ExoPlayer + OkHttp DataSource for fast, redirect-safe audio previews
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
}
