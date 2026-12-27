plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    id("kmp-android-jvm-library-convention")
    id("dokka-convention")
    id("publish-convention")
}

description = "Minimal Android + JVM library for profile verification"

kotlin {
    sourceSets.commonTest.dependencies {
        implementation(libs.kotest.assertions.core)
    }
}

tasks.withType<PublishToMavenLocal>().configureEach {
    enabled = false
}
