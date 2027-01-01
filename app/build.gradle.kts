plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.withkolan.iqraa"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.withkolan.iqraa"
        minSdk = 26            // Android 8.0 und neuer
        targetSdk = 35
        versionCode = 11       // bei jeder veröffentlichten Version um 1 erhöhen
        versionName = "1.10"
    }

    // Signierschlüssel für den automatischen Bau auf GitHub (kommt aus den Repository-Secrets).
    // Ohne diese Angaben wird wie bisher nur unsigniert bzw. mit dem Debug-Schlüssel gebaut.
    val ksFile = System.getenv("IQRAA_KEYSTORE")
    signingConfigs {
        if (ksFile != null && file(ksFile).exists()) {
            create("ci") {
                storeFile = file(ksFile)
                storePassword = System.getenv("IQRAA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("IQRAA_KEY_ALIAS")
                keyPassword = System.getenv("IQRAA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Zum Signieren siehe ANLEITUNG.md (Abschnitt „Release-Build“)
            signingConfigs.findByName("ci")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

// Keine Bibliotheken nötig: die App nutzt nur die in Android eingebaute WebView.
