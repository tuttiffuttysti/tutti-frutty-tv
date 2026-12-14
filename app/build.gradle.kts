plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val run = System.getenv("GITHUB_RUN_NUMBER") ?: "1"

android {
    namespace = "com.tuttifrutty.tv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.tuttifrutty.tv"
        minSdk = 23
        targetSdk = 34
        versionCode = run.toInt()
        versionName = "1.0.$run"
        buildConfigField("String", "SUPABASE_URL", "\"${System.getenv("SUPABASE_URL") ?: ""}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${System.getenv("SUPABASE_ANON_KEY") ?: ""}\"")
    }

    buildFeatures { buildConfig = true }

    // Llave fija para que las actualizaciones se instalen encima sin desinstalar
    signingConfigs {
        create("fixed") {
            storeFile = file("tutti.keystore")
            storePassword = "android"
            keyAlias = "tutti"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
}
