plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.pocketminer.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.pocketminer.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key so the APK installs directly. Replace with a
            // private keystore before publishing builds.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        // The XMRig executable is shipped as libxmrig.so and must be extracted
        // to the native library directory so Android lets us execute it.
        jniLibs {
            useLegacyPackaging = true
        }
    }
}
