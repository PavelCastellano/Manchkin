plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

import java.io.File

android {
    namespace = "ru.munchkin.mobile"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.munchkin.mobile"
        minSdk = 24
        targetSdk = 35
        versionCode = (System.getenv("APK_VERSION_CODE")?.toIntOrNull()) ?: 1
        versionName = System.getenv("APK_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.0.0"
    }

    val releaseKeystorePath = System.getenv("RELEASE_KEYSTORE_PATH")
    signingConfigs {
        if (!releaseKeystorePath.isNullOrBlank() && File(releaseKeystorePath).exists()) {
            create("release") {
                storeFile = File(releaseKeystorePath)
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: "munchkin"
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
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
            excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.1")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    testImplementation("junit:junit:4.13.2")
}
