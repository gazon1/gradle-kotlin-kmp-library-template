pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        if (providers.gradleProperty("verifyAndroid").isPresent) {
            google()
        }
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        if (providers.gradleProperty("verifyAndroid").isPresent) {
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
)

if (providers.gradleProperty("verifyAndroid").isPresent) {
    include(":android-library")
    project(":android-library").projectDir = file("verification/android-library")
}
