plugins {
    application
}

val groupId = providers.gradleProperty("libraryGroup").get()
val artifactId = providers.gradleProperty("libraryArtifact").get()
val libraryVersion = providers.gradleProperty("libraryVersion").get()

dependencies {
    implementation("$groupId:$artifactId:$libraryVersion")
}

application {
    mainClass.set("com.example.consumer.SmokeTest")
}

val compileClasspath = configurations.compileClasspath
val runtimeClasspath = configurations.runtimeClasspath

tasks.register("verifyPublishedLibrary") {
    dependsOn(tasks.run)
    // Resolve each configuration here so an unexpected transitive dependency fails this check.
    notCompatibleWithConfigurationCache("Inspects external compile and runtime dependency graphs")
    doLast {
        val compileModules =
            compileClasspath
                .get()
                .incoming.resolutionResult.allComponents
                .mapNotNull { it.moduleVersion }
        val runtimeModules =
            runtimeClasspath
                .get()
                .incoming.resolutionResult.allComponents
                .mapNotNull { it.moduleVersion }
        for (modules in listOf(compileModules, runtimeModules)) {
            check(
                modules.any {
                    it.group == groupId && it.name == "$artifactId-jvm" &&
                        it.version == libraryVersion
                },
            ) { "Published metadata did not select the JVM variant: $modules" }
            check(modules.any { it.group == "org.jetbrains.kotlin" && it.name == "kotlin-stdlib" })
            check(
                modules.none { it.group in setOf("io.mockk", "io.kotest", "org.junit.jupiter") },
            ) {
                "A test dependency leaked into the consumer classpath: $modules"
            }
        }
        check(
            runtimeModules.any {
                it.group == "org.jetbrains.kotlinx" && it.name == "kotlinx-coroutines-core-jvm"
            },
        ) { "Published JVM runtime does not include coroutines: $runtimeModules" }
    }
}
