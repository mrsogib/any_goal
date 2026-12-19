plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mrsogib.focus"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mrsogib.focus"
        minSdk = 26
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
