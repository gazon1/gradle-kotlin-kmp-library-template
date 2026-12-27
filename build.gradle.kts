plugins {
    base
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.spotless) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.kover)
}

dependencies {
    kover(project(":lib"))
}

configurations.named("kover") {
    withDependencies {
        // Kover adds the root project's own empty artifact.
        val projects = map { (it as? ProjectDependency)?.path }.filterNot { it == ":" }
        check(projects == listOf(":lib")) {
            "Production coverage must aggregate only :lib. Found $projects."
        }
    }
}

tasks.named("check") {
    dependsOn("koverVerify")
}

kover {
    reports {
        total {
            xml
            html
        }
        verify {
            rule {
                bound {
                    minValue = 30
                }
            }
        }
    }
}

