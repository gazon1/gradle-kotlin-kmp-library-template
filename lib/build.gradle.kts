plugins {
    id("kmp-jvm-library-convention")
    id("detekt-convention")
    id("dokka-convention")
    id("publish-convention")
    alias(libs.plugins.kover)
}

kotlin {
    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotest.assertions.core)
        }
        jvmTest.dependencies {
            implementation(libs.mockk)
            implementation(libs.kotest.runner.junit5)
        }
    }
}
