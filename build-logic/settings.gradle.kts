dependencyResolutionManagement {
    repositories {
        if (file("../gradle/library-profile.txt").readText().trim() == "android-jvm") {
            google()
        }
        gradlePluginPortal()
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}
rootProject.name = "build-logic"
