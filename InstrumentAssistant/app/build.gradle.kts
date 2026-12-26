plugins {
    id("com.android.application")
    kotlin("android")
}
android {
    namespace = "dev.instrument.assistant"
    compileSdk = 34
    buildToolsVersion = "34.0.0"
    defaultConfig {
        applicationId = "dev.instrument.assistant"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0-preview"
        testInstrumentationRunner = "dev.instrument.assistant.PreviewSmokeRunner"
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
    implementation(project(":core"))
}
