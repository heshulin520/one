plugins {
    id("com.android.application")
}

android {
    namespace = "dev.instrument.diagnostics"
    compileSdk = 34
    buildToolsVersion = "34.0.0"
    defaultConfig {
        applicationId = "dev.instrument.diagnostics"
        minSdk = 28
        targetSdk = 28
        versionCode = 7
        versionName = "0.2.4-evidence"
        testInstrumentationRunner = "dev.instrument.diagnostics.DiagnosticSmokeRunner"
    }
    signingConfigs {
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
        }
    }
    lint {
        // This offline APK is sideloaded on Android 9 head units, not submitted to Play.
        disable += "ExpiredTargetSdkVersion"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        }
    }
}

dependencies {
    implementation(project(":diagnostic-support"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
