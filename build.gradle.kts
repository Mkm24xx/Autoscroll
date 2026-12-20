plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.reelautoscroll"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.reelautoscroll"
        minSdk = 30          // takeScreenshot() Android 11+ pe hi milta hai
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
