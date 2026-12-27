import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    id("kmp-jvm-library-convention") apply false
}

apply(plugin = "org.jetbrains.kotlin.multiplatform")
val kotlin = extensions.getByType<KotlinMultiplatformExtension>()
kotlin.compilerOptions.freeCompilerArgs.add("-opt-in=fixture.BeforeProfile")
apply(plugin = "kmp-jvm-library-convention")
kotlin.compilerOptions.freeCompilerArgs.add("-opt-in=fixture.AfterProfile")
