plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.pha123661.washi"
    compileSdk = 30

    defaultConfig {
        applicationId = "io.github.pha123661.washi"
        minSdk = 26
        targetSdk = 30
        versionCode = (findProperty("versionCode") as String?)?.toIntOrNull() ?: 10000
        versionName = (findProperty("versionName") as String?) ?: "1.0.0"
    }

    val releaseKeystorePath = System.getenv("WASHI_KEYSTORE_PATH")
    val hasReleaseSigning = !releaseKeystorePath.isNullOrBlank() && file(releaseKeystorePath).exists()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = System.getenv("WASHI_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("WASHI_KEY_ALIAS")
                keyPassword = System.getenv("WASHI_KEY_PASSWORD")
            }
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
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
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
        resources {
            excludes += setOf(
                "META-INF/*.kotlin_module",
                "META-INF/*.version",
                "kotlin/**",
                "DebugProbesKt.bin"
            )
        }
    }

    lint {
        disable += "ExpiredTargetSdkVersion"
    }
}

dependencies {
    // Zero androidx, zero Compose, zero coroutines. Only Android SDK + shrunk kotlin-stdlib.
}
