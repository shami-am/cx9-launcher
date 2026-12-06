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
        // usb-serial-for-android (talks to the OBD adapter's USB chip)
        maven("https://jitpack.io")
    }
}

rootProject.name = "cx9-launcher"
include(":app")
