import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    id("kmp-jvm-library-convention")
}

tasks.register("verifyNoOptionalConventions") {
    group = "verification"
    description = "Verifies that the opt-in conventions stay out of a plain consumer."
    val runtimeClasspath = configurations.named("jvmRuntimeClasspath")
    doLast {
        val modules =
            runtimeClasspath
                .get()
                .incoming.resolutionResult.allComponents
                .mapNotNull { it.id as? ModuleComponentIdentifier }
                .map { "${it.group}:${it.module}" }
                .toSet()
        val optional =
            modules.filter { module ->
                module.startsWith("io.netty:") ||
                    module.substringAfter(':').startsWith("kotlinx-serialization")
            }
        check(optional.isEmpty()) {
            "A consumer without the opt-in conventions acquired $optional."
        }
        check(!pluginManager.hasPlugin("netty-convention")) {
            "A consumer without the opt-in conventions applied netty-convention."
        }
    }
}
