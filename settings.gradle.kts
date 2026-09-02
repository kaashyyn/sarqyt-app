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

rootProject.name = "Sarqyt"
include(":core")
include(":shared")
include(":androidApp")
include(":partnerAndroidApp")
include(":baselineprofile")
include(":webApp")
include(":server")
