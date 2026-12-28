import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.withGroovyBuilder
import org.jetbrains.kotlin.gradle.dsl.HasConfigurableKotlinCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions

plugins {
    id("kmp-library-convention")
}

check(!pluginManager.hasPlugin("kmp-jvm-library-convention")) {
    "Apply only one KMP library profile."
}
val androidPlugin = "com.android.kotlin.multiplatform.library"
check(pluginManager.hasPlugin(androidPlugin)) {
    "Apply $androidPlugin before kmp-android-jvm-library-convention."
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
val compileSdk =
    catalog
        .findVersion("android-compile-sdk")
        .get()
        .requiredVersion
        .toInt()

kotlin {
    // Access the Android DSL only in this profile so build-logic needs no AGP dependency.
    val android = (this as ExtensionAware).extensions.getByName("android")
    android.withGroovyBuilder {
        setProperty("namespace", project.group.toString())
        setProperty("compileSdk", compileSdk)
        setProperty("minSdk", 26)
        "withHostTest"({ _: Any -> })
    }
    val compilerOptions = (android as HasConfigurableKotlinCompilerOptions<*>).compilerOptions
    (compilerOptions as KotlinJvmCompilerOptions).applyLibraryJvmDefaults()

    sourceSets.named("androidHostTest") {
        dependencies {
            implementation(kotlin("test-junit"))
        }
    }
}

requireLibraryTest("testAndroidHostTest")
