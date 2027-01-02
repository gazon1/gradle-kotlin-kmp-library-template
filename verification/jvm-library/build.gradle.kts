plugins {
    id("kmp-jvm-library-convention")
    id("dokka-convention")
    id("publish-convention")
}

description = "Minimal JVM-only library for profile verification"

kotlin {
    sourceSets.commonTest.dependencies {
        implementation(libs.kotest.assertions.core)
    }
}

tasks.withType<PublishToMavenLocal>().configureEach {
    enabled = false
}
