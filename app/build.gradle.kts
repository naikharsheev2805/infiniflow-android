plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// One fixed signing key from GitHub secrets, so every build installs over the last one.
val keystoreFile = System.getenv("KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() && it.length() > 0 }

android {
    namespace = "app.infiniflow.dictation"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.infiniflow.dictation"
        minSdk = 28
        targetSdk = 34
        versionCode = 13
        versionName = "2.1.8"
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
            if (keystoreFile != null) signingConfig = signingConfigs.getByName("infiniflow")
        }
        release {
            isMinifyEnabled = false
            if (keystoreFile != null) signingConfig = signingConfigs.getByName("infiniflow")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Fetched by the workflow with a SHA-256 check (see .github/workflows/build-apk.yml).
    implementation(files("libs/sherpa-onnx-2.0.1.aar"))
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.core:core:1.13.1")
}
