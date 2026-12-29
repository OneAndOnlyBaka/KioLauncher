// SPDX-License-Identifier: GPL-3.0-or-later
plugins {
    alias(libs.plugins.android.application)
}

// The telephone of KioLauncher as an app of its own: it holds the SIP library, which is several
// times the size of the launcher, so that only those who telephone have to install it.
android {
    namespace = "io.github.oneandonlybaka.kiolauncher.phone"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.oneandonlybaka.kiolauncher.phone"
        minSdk = 30
        targetSdk = 37
        versionCode = rootProject.extra["kioVersionCode"] as Int
        versionName = rootProject.extra["kioVersionName"] as String
        // The SIP library brings native code for four kinds of processor; tablets are ARM.
        ndk { abiFilters += setOf("arm64-v8a", "armeabi-v7a") }
    }

    // The same key as the launcher: the two recognise each other by it.
    val keystore = System.getenv("KIO_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("KIO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KIO_KEY_ALIAS")
                keyPassword = System.getenv("KIO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // What launcher and telephone app say to each other, compiled into both.
    sourceSets.getByName("main").kotlin.srcDir(rootProject.file("phone-api/src"))
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.linphone.sdk)
    testImplementation(libs.junit)
}
