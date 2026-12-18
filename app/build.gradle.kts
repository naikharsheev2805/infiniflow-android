plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// One fixed signing key, so every APK has the same signature and updates install over the old one.
// The GitHub workflow provides the key. Without it, the build still works, using the default debug key.
val keystoreFile = System.getenv("KEYSTORE_PATH")
    ?.let { file(it) }
    ?.takeIf { it.exists() && it.length() > 0 }

android {
    namespace = "app.infiniflow.dictation"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.infiniflow.dictation"
        minSdk = 28
        targetSdk = 34
        versionCode = 2
        versionName = "1.1.1"
    }

    signingConfigs {
        create("infiniflow") {
            if (keystoreFile != null) {
                storeFile = keystoreFile
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (keystoreFile != null) {
                signingConfig = signingConfigs.getByName("infiniflow")
            }
        }
        release {
            isMinifyEnabled = false
            if (keystoreFile != null) {
                signingConfig = signingConfigs.getByName("infiniflow")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
