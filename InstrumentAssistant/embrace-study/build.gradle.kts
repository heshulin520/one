plugins {
    id("com.android.application")
}

val workspace = rootDir.parentFile
val analysis = workspace.resolve("apk-analysis/xiaoba-v3-0-10-25")
val recovered = analysis.resolve("theme-recovery/isolated-embrace")
val prepareCenter by tasks.registering(Exec::class) {
    val script = workspace.resolve("scripts/prepare-embrace-center.py")
    inputs.file(script)
    inputs.file(analysis.resolve("theme-recovery/theme-evidence.json"))
    inputs.file(analysis.resolve("business-jadx/sources/com/xiaoba/launcher/screencast/ccx1va8aki6zfepw.java"))
    inputs.file(recovered.resolve("templates/EmbraceCenter.java.in"))
    outputs.file(recovered.resolve("build/generated/dev/instrument/recovered/EmbraceCenter.java"))
    outputs.file(recovered.resolve("build/center-evidence.json"))
    val python = providers.gradleProperty("studyPython").orElse(
        System.getProperty("user.home") + "/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe"
    )
    commandLine(python.get(), script.absolutePath, analysis.absolutePath)
}

android {
    namespace = "dev.instrument.embracestudy"
    compileSdk = 34
    buildToolsVersion = "34.0.0"
    defaultConfig {
        applicationId = "dev.instrument.embracestudy"
        minSdk = 28
        targetSdk = 34
        versionCode = 205
        versionName = "0.6.195-translucent-traffic-pill"
        testInstrumentationRunner = "dev.instrument.embracestudy.StudySmokeRunner"
    }
    sourceSets {
        getByName("main") {
            java.srcDir(recovered.resolve("src"))
            java.srcDir(recovered.resolve("build/generated"))
            assets.srcDir(rootDir.resolve("app/src/main/assets"))
            java.srcDir(rootDir.resolve("scene-assistant/src/main/java"))
            res.srcDir(rootDir.resolve("scene-assistant/src/main/res"))
        }
        getByName("test").java.srcDir(rootDir.resolve("scene-assistant/src/test/java"))
        getByName("androidTest").java.srcDir(rootDir.resolve("scene-assistant/src/androidTest/java"))
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { aidl = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "1536m"
            it.systemProperty("study.screenshots", layout.buildDirectory.dir("study-screenshots").get().asFile.absolutePath)
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        }
    }
}

tasks.named("preBuild").configure { dependsOn(prepareCenter) }

dependencies {
    implementation(project(":diagnostic-support"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
