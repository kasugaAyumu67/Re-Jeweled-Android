plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Re-Jeweled ships no game data: the player imports their own copy (see docs in ../README.md).
// The game code is already translated and committed (generated/default), so this build needs no default.xex.

// SDL3's Java side (org.libsdl.app.SDLActivity) comes from the ReXGlue SDK build: the folder
// that contains org/libsdl/app. The workflow passes it with -Psdl.java.dir=...
val sdlJavaDir: String = providers.gradleProperty("sdl.java.dir").orNull
    ?: throw GradleException("Falta -Psdl.java.dir=<carpeta que contiene org/libsdl/app>")

// Signing is optional: without these variables the release APK is signed with a temporary key from the workflow.
val keystorePath: String? = System.getenv("RJ_KEYSTORE")

android {
    namespace = "com.rejeweled.hd"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rejeweled.hd"
        minSdk = 29
        targetSdk = 35
        versionCode = (System.getenv("RJ_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("RJ_VERSION_NAME") ?: "0.1.0"
        // Mali Valhall (G52 and newer) and Immortalis use Vulkan on arm64. Mali Midgard (T-series) has no Vulkan.
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("RJ_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RJ_KEY_ALIAS")
                keyPassword = System.getenv("RJ_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    sourceSets["main"].jniLibs.srcDirs("src/main/jniLibs")
    // Native libraries are extracted as real files: the runtime loads its GPU plugin by path (see the EWJ port's notes).
    packaging { jniLibs { useLegacyPackaging = true } }
    sourceSets["main"].java.srcDir(sdlJavaDir)

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}
