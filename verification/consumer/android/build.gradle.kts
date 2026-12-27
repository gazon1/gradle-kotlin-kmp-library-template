plugins {
    alias(libs.plugins.android.library)
    // Align AGP's built-in Kotlin with the version used by the producer.
    alias(libs.plugins.kotlin.jvm) apply false
}

val groupId = providers.gradleProperty("libraryGroup").orElse("com.example.library").get()
val module = providers.gradleProperty("libraryArtifact").orElse("android-library").get()
val libraryVersion = providers.gradleProperty("libraryVersion").get()

android {
    namespace = "com.example.consumer"
    compileSdk =
        libs.versions.android.compile.sdk
            .get()
            .toInt()
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents {
    onVariants { variant ->
        val sourceSet = if (module == "android-library") "androidProfile" else "publishedLibrary"
        checkNotNull(variant.sources.java).addStaticSourceDirectory("src/$sourceSet/java")
    }
}

dependencies {
    implementation("$groupId:$module:$libraryVersion")
}
