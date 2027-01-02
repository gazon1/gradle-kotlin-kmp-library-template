pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    val groupId = providers.gradleProperty("libraryGroup").get()
    repositories {
        exclusiveContent {
            forRepository {
                maven {
                    url = uri(providers.gradleProperty("verificationRepository").get())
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
    }
}

rootProject.name = "published-library-consumer"
include(":jvm")
