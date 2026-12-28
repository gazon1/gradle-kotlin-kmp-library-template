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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    val groupId = providers.gradleProperty("libraryGroup").orElse("com.example.library").get()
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
        if (providers.gradleProperty("verifyAndroid").isPresent) {
            google()
        }
    }
}

rootProject.name = "published-library-consumer"
include(":jvm")
if (providers.gradleProperty("verifyAndroid").isPresent) {
    include(":android")
}
