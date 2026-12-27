pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        val groupId = providers.gradleProperty("libraryGroup").get()
        val artifactId = providers.gradleProperty("libraryArtifact").get()
        exclusiveContent {
            forRepository {
                maven {
                    url = uri(providers.gradleProperty("libraryRepository").get())
                    metadataSources {
                        gradleMetadata()
                    }
                }
            }
            filter {
                includeModule(groupId, artifactId)
                includeModule(groupId, "$artifactId-jvm")
                includeModule(groupId, "$artifactId-android")
            }
        }
        mavenCentral()
        if (providers.gradleProperty("libraryProfile").get() == "android-jvm") {
            google()
        }
    }

    versionCatalogs {
        create("libs") {
            from(files(providers.gradleProperty("libraryCatalog").get()))
        }
    }
}

rootProject.name = "published-library-consumer"
if (providers.gradleProperty("libraryProfile").get() == "android-jvm") {
    include(":android")
}
