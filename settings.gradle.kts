pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        if (providers.gradleProperty("verifyAndroid").isPresent ||
            file("gradle/library-profile.txt").readText().trim() == "android-jvm"
        ) {
            google()
        }
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        if (providers.gradleProperty("verifyAndroid").isPresent ||
            file("gradle/library-profile.txt").readText().trim() == "android-jvm"
        ) {
            google()
        }
    }
}

rootProject.name = "kotlin-kmp-library"

includeBuild("build-logic")

include(
    ":docs",
    ":lib",
    ":examples",
    ":jvm-library",
)

project(":jvm-library").projectDir = file("verification/jvm-library")

if (providers.gradleProperty("verifyAndroid").isPresent) {
    include(":android-library")
    project(":android-library").projectDir = file("verification/android-library")
}
