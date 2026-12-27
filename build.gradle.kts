plugins {
    base
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.spotless) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.kover)
    id("dependency-version-policy")
    id("production-coverage-convention")
    id("verification-convention")
}

dependencies {
    kover(project(":lib"))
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
