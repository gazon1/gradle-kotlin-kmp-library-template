import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.result.ResolvedDependencyResult

plugins {
    alias(libs.plugins.kotlin.jvm)
}

// The consumer resolves the coordinates the producer published. The verification of the resolved
// graph proves that the consumer and the producer agree on the Maven coordinates.
val groupId = providers.gradleProperty("libraryGroup").get()
val module = providers.gradleProperty("libraryArtifact").get()
val libraryVersion = providers.gradleProperty("libraryVersion").get()

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation("$groupId:$module:$libraryVersion")
    testImplementation(libs.kotest.assertions.core)
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.register("verifyPublishedDependencies") {
    group = "verification"
    description = "Verifies that the consumer resolved the published artifact of the producer."
    doLast {
        val graph = configurations.getByName("runtimeClasspath").incoming.resolutionResult
        val selected =
            graph.root.dependencies.filterIsInstance<ResolvedDependencyResult>().single {
                val requested = it.requested as ModuleComponentSelector
                requested.group == groupId &&
                    requested.module == module &&
                    requested.version == libraryVersion
            }
        val variant =
            selected.resolvedVariant.externalVariant.orElseThrow {
                IllegalStateException("The consumer did not select an external KMP variant.")
            }
        val component = variant.owner as ModuleComponentIdentifier
        check(
            component.group == groupId &&
                component.module == "$module-jvm" &&
                component.version == libraryVersion,
        ) {
            "The consumer selected ${component.displayName}, " +
                "expected $groupId:$module-jvm:$libraryVersion."
        }
    }
}

tasks.named("check") {
    dependsOn("verifyPublishedDependencies")
}

tasks.test {
    useJUnitPlatform()
}
