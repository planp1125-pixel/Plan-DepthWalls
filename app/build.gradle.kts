plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mydepth.clock"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mydepth.clock"
        minSdk = 24
        targetSdk = 34
        versionCode = 3
        versionName = "1.2"
    }

    // Fixed key so every new build installs as an update over the old one.
    signingConfigs {
        create("fixed") {
            storeFile = file("depthclock.keystore")
            storePassword = "depthclock"
            keyAlias = "depthclock"
            keyPassword = "depthclock"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixed")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    // On-device AI that cuts the main subject (person, pet, object) out of any photo. Free, offline after first download.
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    // Backup cutter for people (bundled inside the app, works with no download).
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")
}
