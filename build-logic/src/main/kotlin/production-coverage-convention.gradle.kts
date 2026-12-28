pluginManager.withPlugin("org.jetbrains.kotlinx.kover") {
    configurations.named("kover") {
        withDependencies {
            // Kover adds the root project's own empty artifact.
            val projects = map { (it as? ProjectDependency)?.path }.filterNot { it == ":" }
            check(projects == listOf(":lib")) {
                "Production coverage must aggregate only :lib. Found $projects."
            }
        }
    }
}
