import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

val groupId = providers.gradleProperty("libraryGroup").get()
val artifactId = providers.gradleProperty("libraryArtifact").get()
val libraryVersion = providers.gradleProperty("libraryVersion").get()

kotlin {

    android {
        namespace = "com.example.consumer"
        compileSdk =
            libs.versions.android.compile.sdk
                .get()
                .toInt()
        minSdk = 23
        compilerOptions {
            jvmTarget = JvmTarget.JVM_17
        }
    }
    sourceSets.commonMain.dependencies {
        implementation("$groupId:$artifactId:$libraryVersion")
    }
}

val androidCompile = configurations.named("androidCompileClasspath")
val androidRuntime = configurations.named("androidRuntimeClasspath")

tasks.register("verifyPublishedLibrary") {
    dependsOn("assemble")
    notCompatibleWithConfigurationCache(
        "Inspects external Android compile and runtime dependencies",
    )
    doLast {
        for (classpath in listOf(androidCompile, androidRuntime)) {
            val resolved =
                classpath
                    .get()
                    .incoming.resolutionResult.allComponents
                    .mapNotNull { it.moduleVersion }
            check(
                resolved.any {
                    it.group == groupId && it.name == "$artifactId-android" &&
                        it.version == libraryVersion
                },
            ) { "Published metadata did not select the Android variant: $resolved" }
            check(resolved.any { it.group == "org.jetbrains.kotlin" && it.name == "kotlin-stdlib" })
            if (classpath == androidRuntime) {
                check(
                    resolved.any {
                        it.group == "org.jetbrains.kotlinx" &&
                            it.name == "kotlinx-coroutines-core-jvm"
                    },
                ) { "Published Android runtime does not include coroutines: $resolved" }
            }
            check(
                resolved.none { it.group in setOf("io.mockk", "io.kotest", "org.junit.jupiter") },
            ) {
                "A test dependency leaked into the Android classpath: $resolved"
            }
        }
    }
}
