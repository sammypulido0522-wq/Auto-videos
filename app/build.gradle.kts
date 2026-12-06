plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.samuel.autovideo"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.samuel.autovideo"
        minSdk = 26          // Android 8.0 o más nuevo
        targetSdk = 35
        versionCode = 2
        versionName = "2.0"
    }

    // Llave de firma fija: cada versión nueva se instala encima de la anterior.
    // Su huella SHA-1 es la que se registra en Google Cloud para conectar YouTube.
    signingConfigs {
        create("compartida") {
            storeFile = file("autovideo.keystore")
            storePassword = "autovideo"
            keyAlias = "autovideo"
            keyPassword = "autovideo"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("compartida")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("compartida")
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

dependencies {
    // Solo para iniciar sesión con Google y pedir permiso de subir videos a YouTube.
    implementation("com.google.android.gms:play-services-auth:21.2.0")
}
