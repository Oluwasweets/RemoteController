plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The Remote Play engine (chiaki-ng, C) needs nanopb code generated from takion.proto.
// Until app/src/main/cpp/generated/takion.pb.{c,h} exist, the app builds without it and
// only the Bluetooth keyboard connection is available. See README.md.
val remotePlayNativeAvailable = file("src/main/cpp/generated/takion.pb.c").exists()

android {
    namespace = "com.psremote"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.psremote"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("boolean", "REMOTE_PLAY_NATIVE", remotePlayNativeAvailable.toString())

        if (remotePlayNativeAvailable) {
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
            externalNativeBuild {
                cmake { arguments += listOf("-DANDROID_STL=c++_shared") }
            }
        }
    }

    if (remotePlayNativeAvailable) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Personal sideloaded build: sign with the debug key so friends can install it directly.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        prefab = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.09.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // OpenSSL (libcrypto) for the Remote Play engine, as an NDK prefab package.
    implementation("com.android.ndk.thirdparty:openssl:1.1.1q-beta-1")
}
