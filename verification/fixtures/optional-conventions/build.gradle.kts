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
                .resolvedConfiguration
                .resolvedArtifacts
                .map { it.moduleVersion.id.toString() }
        val optional =
            modules.filter {
                it.contains("netty") || it.contains("serialization")
            }
        check(optional.isEmpty()) {
            "A consumer without the opt-in conventions acquired $optional."
        }
        check(!pluginManager.hasPlugin("netty-convention")) {
            "A consumer without the opt-in conventions applied netty-convention."
        }
    }
}
