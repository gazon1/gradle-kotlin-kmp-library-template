import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.artifacts.result.UnresolvedDependencyResult

val publishedModule = if (providers.gradleProperty("verifyAndroid").isPresent) {
    "android-library"
} else {
    "lib"
}

fun Project.verifyGraph(
    rootModule: String,
    module: String,
    platform: String,
    classpaths: List<String>,
) {
    tasks.register("verifyPublishedDependencies") {
        group = "verification"
        description = "Verifies the published library variant and its transitive dependencies."
        doLast {
            val allowed = setOf(
                "com.example.library:$rootModule",
                "com.example.library:$module",
                "org.jetbrains.kotlin:kotlin-stdlib",
                "org.jetbrains:annotations",
            )
            classpaths.forEach { classpath ->
                val graph = configurations.getByName(classpath).incoming.resolutionResult
                val unresolved = graph.allDependencies
                    .filterIsInstance<UnresolvedDependencyResult>()
                check(unresolved.isEmpty()) {
                    "$classpath has unresolved dependencies: $unresolved"
                }
                val selected = graph.root.dependencies.filterIsInstance<ResolvedDependencyResult>()
                    .single {
                        val requested = it.requested as? ModuleComponentSelector
                        requested?.group == "com.example.library" && requested.module == rootModule
                    }
                val variant = selected.resolvedVariant.externalVariant.orElseThrow {
                    IllegalStateException("$classpath did not select an external KMP variant.")
                }
                val component = variant.owner as ModuleComponentIdentifier
                check(component.module == module) {
                    "$classpath selected ${component.displayName}, expected $module."
                }
                val attributes = variant.attributes
                val platformAttribute = attributes.keySet()
                    .single { it.name == "org.jetbrains.kotlin.platform.type" }
                check(attributes.getAttribute(platformAttribute).toString() == platform) {
                    "$classpath selected ${variant.displayName}, expected $platform."
                }
                val modules = graph.allComponents.mapNotNull { it.id as? ModuleComponentIdentifier }
                    .map { "${it.group}:${it.module}" }.toSet()
                check("org.jetbrains.kotlin:kotlin-stdlib" in modules) {
                    "$classpath is missing the library's transitive Kotlin standard library."
                }
                check(graph.root.dependencies.none {
                    val requested = it.requested as? ModuleComponentSelector
                    requested?.module == "kotlin-stdlib" && requested.group == "org.jetbrains.kotlin"
                }) {
                    "$classpath declares the Kotlin standard library directly."
                }
                check((modules - allowed).isEmpty()) {
                    "$classpath contains unexpected dependencies ${modules - allowed}."
                }
            }
        }
    }
    tasks.named("check") {
        dependsOn("verifyPublishedDependencies")
    }
}

subprojects {
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        verifyGraph(
            publishedModule,
            "$publishedModule-jvm",
            "jvm",
            listOf("compileClasspath", "runtimeClasspath"),
        )
    }

    pluginManager.withPlugin("com.android.library") {
        verifyGraph(
            "android-library",
            "android-library-android",
            "androidJvm",
            listOf("debugCompileClasspath", "debugRuntimeClasspath"),
        )
    }
}
