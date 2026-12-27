import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    kotlin("multiplatform")
    id("detekt-convention")
    id("dokka-convention")
    id("knit-convention")
    alias(libs.plugins.kover)
    alias(libs.plugins.kotlin.serialization)
}

val libraryProfile = rootProject.file("gradle/library-profile.txt").readText().trim()
when (libraryProfile) {
    "jvm" -> apply(plugin = "kotlin-convention")
    "android-jvm" -> apply(plugin = "kotlin-android-convention")
    else -> error("Unknown library profile: $libraryProfile")
}
apply(plugin = "publish-convention")
apply(plugin = "netty-convention") // optional, if Netty is used

@OptIn(ExperimentalAbiValidation::class)
kotlin {
    abiValidation {
        referenceDumpDir.set(layout.projectDirectory.dir("api/$libraryProfile"))
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.coroutines.core)
            }
        }

        commonTest {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotest.assertions.core)
                implementation(libs.kotlinx.coroutines.test)
            }
        }

        named("jvmMain") {
            dependencies {
                runtimeOnly(libs.slf4j.simple)
                runtimeOnly(libs.bytebuddy)
            }
        }

        named("jvmTest") {
            dependencies {
                implementation(libs.kotest.runner.junit5)
                implementation(libs.mockk)
            }
        }
    }
}
