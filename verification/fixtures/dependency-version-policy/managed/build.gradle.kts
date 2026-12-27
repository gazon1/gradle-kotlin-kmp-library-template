plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly(libs.junit.platform.launcher)
    runtimeOnly("org.slf4j:slf4j-simple")
    constraints {
        runtimeOnly(libs.slf4j.simple)
    }
}

// This declaration is an example for readers: implementation("org.example:ignored:1.2.3").
val documentation =
    """
    plugins { id("org.example.ignored") version "1.2.3" }
    implementation("org.example:ignored:1.2.3")
    """.trimIndent()
