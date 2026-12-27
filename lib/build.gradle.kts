plugins {
    id("kmp-jvm-library-convention")
    id("detekt-convention")
    id("dokka-convention")
    id("spotless-convention")
    id("publish-convention")
    alias(libs.plugins.kover)
}

kotlin {
    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotest.assertions.core)
            implementation(libs.mockk)
        }

        jvmTest.dependencies {
            implementation(libs.kotest.runner.junit5)
        }
    }
}
