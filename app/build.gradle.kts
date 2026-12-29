plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.tv.ime"
    compileSdk = 34
    ndkVersion = "26.3.11579264"
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }

    defaultConfig {
        applicationId = "com.tv.ime"
        minSdk = 21
        targetSdk = 34
        versionCode = 15
        versionName = "1.0.3"
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64") }
        externalNativeBuild { cmake { arguments += "-DANDROID_STL=c++_static" } }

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
