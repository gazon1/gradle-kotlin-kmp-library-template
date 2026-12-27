plugins {
    alias(libs.plugins.kover)
    id("production-coverage-convention")
}

subprojects {
    apply(plugin = "org.jetbrains.kotlinx.kover")
}

dependencies {
    kover(project(":lib"))
    kover(project(":examples"))
}
