plugins {
    id("com.android.application")
}

android {
    namespace = "com.isscdev.aerocam"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.isscdev.aerocam"
        minSdk = 26
        targetSdk = 37
        versionCode = 13
        versionName = "0.6.2"
    }

    // Kunci rilis hanya dibaca dari environment, tidak pernah disimpan di repository.
    val keystorePath = System.getenv("AEROCAM_KEYSTORE_FILE")
    val keystorePassword = System.getenv("AEROCAM_KEYSTORE_PASSWORD")
    signingConfigs {
        if (!keystorePath.isNullOrEmpty()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = "aerocam"
                // Keystore PKCS12 memakai satu password untuk file dan kuncinya.
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        debug {
            // Aplikasi debuggable berjalan jauh lebih lambat di ART, terasa pada Live Photo.
            // APK tetap ditandatangani kunci debug sehingga bisa langsung dipasang.
            isDebuggable = false
        }
        release {
            // R8 membuang kode dan resource yang tidak terpakai. Jika APK rilis bermasalah,
            // set aerocam.r8=false di gradle.properties untuk mematikannya.
            val useR8 = providers.gradleProperty("aerocam.r8").orNull != "false"
            isMinifyEnabled = useR8
            isShrinkResources = useR8
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    lint {
        // Build yang tidak debuggable akan memicu lint ala rilis; APK uji tidak memerlukannya.
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val cameraX = "1.6.2"
    implementation("androidx.camera:camera-core:$cameraX")
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-video:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
}
