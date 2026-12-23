pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "safe-road"
include(":core", ":server")
// The Android module needs an Android SDK; -PskipAndroid builds the rest without one.
if (!providers.gradleProperty("skipAndroid").isPresent) include(":android")
