plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.sahayak.health"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sahayak.health"
        minSdk = 28
        targetSdk = 34
        versionCode = 2
        versionName = "0.2.0"
        // Only 64-bit ARM phones. The engine programs in src/main/jniLibs are prebuilt
        // (engine/build_engine.sh), so no Android NDK is needed.
        ndk { abiFilters += "arm64-v8a" }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The engine programs must be unpacked on the phone so the app can start them.
    packaging {
        jniLibs.useLegacyPackaging = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // No libraries: the app uses plain Android views.
    testImplementation("junit:junit:4.13.2")
}
