import dev.detekt.gradle.extensions.FailOnSeverity

plugins {
    id("dev.detekt")
}

detekt {
    config.from(rootProject.projectDir.resolve("detekt.yml"))
    source.setFrom(fileTree("src") { include("**/*.kt") })
    buildUponDefaultConfig = true
    parallel = true
    failOnSeverity = FailOnSeverity.Warning
}
