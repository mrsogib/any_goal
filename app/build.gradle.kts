plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mrsogib.focus"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mrsogib.focus"
        // CHANGED (what): minSdk 26 -> 23 (Android 6). targetSdk and compileSdk stay 34, which
        // also runs on Android 15 and 16.
        // (how) every API newer than 23 in the code is behind a Build.VERSION.SDK_INT check.
        // (why) owner wants Android 6 up to 16 and newer.
        minSdk = 23
        targetSdk = 34
        // Initial version. Only change when the owner says so.
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
// No dependencies on purpose: platform APIs + Kotlin only.
