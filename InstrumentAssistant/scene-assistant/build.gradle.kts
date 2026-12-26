plugins { id("com.android.application") }

val study = rootDir.resolve("embrace-study/src/main")
val recovered = rootDir.parentFile.resolve("apk-analysis/xiaoba-v3-0-10-25/theme-recovery/isolated-embrace")
android {
    // Share the recovered renderer and read-only adapters without changing the instrument APK.
    namespace = "dev.instrument.embracestudy"
    compileSdk = 34
    buildToolsVersion = "34.0.0"
    defaultConfig {
        applicationId = "dev.instrument.sceneassistant"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0-scene-study"
        testInstrumentationRunner = "dev.instrument.embracestudy.SceneSmokeRunner"
    }
    sourceSets.getByName("main") {
        java.srcDir(study.resolve("java"))
        java.srcDir(recovered.resolve("src"))
        java.srcDir(recovered.resolve("build/generated"))
        res.srcDir(study.resolve("res"))
        aidl.srcDir(study.resolve("aidl"))
        assets.srcDir(rootDir.resolve("app/src/main/assets"))
    }
    buildFeatures { aidl = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "1536m"
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        }
    }
}
tasks.named("preBuild").configure { dependsOn(":embrace-study:prepareCenter") }
dependencies {
    implementation(project(":diagnostic-support"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
