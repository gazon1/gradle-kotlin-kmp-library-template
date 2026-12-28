plugins {
    alias(libs.plugins.android.library)
    // Align AGP's built-in Kotlin with the version used by the producer.
    alias(libs.plugins.kotlin.jvm) apply false
}

val verifyAndroid = providers.gradleProperty("verifyAndroid").isPresent
val groupId = providers.gradleProperty("libraryGroup").get()
val module = providers.gradleProperty("libraryArtifact").get()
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
        val sourceSet = if (verifyAndroid) "androidProfile" else "publishedLibrary"
        checkNotNull(variant.sources.java).addStaticSourceDirectory("src/$sourceSet/java")
    }
}

dependencies {
    implementation("$groupId:$module:$libraryVersion")
}
