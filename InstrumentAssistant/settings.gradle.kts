pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "InstrumentAssistant"
include(":app", ":core")
include(":embrace-study")
include(":test-player")
include(":vehicle-diagnostics")
include(":diagnostic-support")
include(":car-launcher")
include(":scene-assistant")
include(":osn-collector")
