plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ru.jarvis.assistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.jarvis.assistant"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0-hybrid"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
}
