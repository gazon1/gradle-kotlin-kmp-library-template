pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        val groupId = providers.gradleProperty("libraryGroup").get()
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
                includeGroup(groupId)
            }
        }
        mavenCentral()
        if (providers.gradleProperty("libraryProfile").get() == "android-jvm") {
            google()
        }
    }

    versionCatalogs {
        create("libs") {
            from(files("libs.versions.toml"))
        }
    }
}

rootProject.name = "published-library-consumer"
if (providers.gradleProperty("libraryProfile").get() == "android-jvm") {
    include(":android")
}
