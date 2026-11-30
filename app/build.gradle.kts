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
        versionCode = 8
        versionName = "0.4.0"
    }

    buildTypes {
        debug {
            // Aplikasi debuggable berjalan jauh lebih lambat di ART, terasa pada Live Photo.
            // APK tetap ditandatangani kunci debug sehingga bisa langsung dipasang.
            isDebuggable = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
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
