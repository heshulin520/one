plugins { id("com.android.application") }

android {
    namespace = "dev.instrument.testplayer"
    compileSdk = 34
    buildToolsVersion = "34.0.0"
    defaultConfig {
        applicationId = "dev.instrument.testplayer"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0-local-fixtures"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies { testImplementation("junit:junit:4.13.2") }
