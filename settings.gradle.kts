pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "poker-advisor"
include(":engine", ":vision", ":app")
