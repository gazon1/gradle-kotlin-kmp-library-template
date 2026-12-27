pluginManagement {
    repositories {
        if (file("gradle/library-profile.txt").readText().trim() == "android-jvm") {
            google()
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        if (file("gradle/library-profile.txt").readText().trim() == "android-jvm") {
            google()
        }
        mavenCentral()
    }
}

rootProject.name = "kotlin-kmp-library"

includeBuild("build-logic")

include(
    ":docs",
    ":lib",
    ":examples",
)
