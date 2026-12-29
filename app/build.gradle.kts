plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.sonytv.ime"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sonytv.ime"
        minSdk = 21
        targetSdk = 34
        versionCode = 12
        versionName = "1.0"

    }

    val releaseKeystore = System.getenv("TVIME_RELEASE_STORE_FILE")
    val releasePassword = System.getenv("TVIME_RELEASE_PASSWORD")
    signingConfigs {
        if (!releaseKeystore.isNullOrBlank() && !releasePassword.isNullOrBlank()) {
            create("official") {
                storeFile = file(releaseKeystore)
                storeType = "PKCS12"
                storePassword = releasePassword
                keyAlias = "tvime"
                keyPassword = releasePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("official") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    androidResources {
        noCompress += listOf("txt")
    }
}

dependencies {
    implementation("com.google.zxing:core:3.5.3")
}
