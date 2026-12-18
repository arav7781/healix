// Android Studio project for Sahayak, phase 1.
// The ready-made APK is built with build_apk.sh; this project is for working on
// the app in Android Studio (it needs Google's Maven repository, which Android
// Studio reaches on a normal computer).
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
rootProject.name = "Sahayak"
include(":app")
