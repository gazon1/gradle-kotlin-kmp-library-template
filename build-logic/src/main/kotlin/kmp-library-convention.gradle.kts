import org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_3
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    kotlin("multiplatform")
}

kotlin {
    jvmToolchain(17)
    explicitApi()

    compilerOptions {
        languageVersion.convention(KOTLIN_2_3)
        apiVersion.convention(KOTLIN_2_3)
        extraWarnings.convention(true)
        allWarningsAsErrors.convention(false)
    }

    @OptIn(ExperimentalAbiValidation::class)
    abiValidation {
        keepLocallyUnsupportedTargets.set(false)
    }

    jvm {
        compilerOptions {
            applyLibraryJvmDefaults()
        }
        testRuns["test"].executionTask.configure {
            useJUnitPlatform()
        }
    }

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

val testLauncher =
    javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(17))
    }

tasks.withType<Test>().configureEach {
    javaLauncher.convention(testLauncher)
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
    forkEvery = 100
    testLogging {
        events("skipped", "failed")
    }
    @Suppress("UnstableApiUsage")
    reports {
        junitXml.required.set(true)
        junitXml.outputLocation.set(layout.buildDirectory.dir("test-results/$name"))
        junitXml.includeSystemOutLog.set(true)
        junitXml.includeSystemErrLog.set(true)
    }
}

tasks.named("check") {
    dependsOn("checkKotlinAbi")
}

requireLibraryTest("jvmTest")
