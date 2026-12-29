plugins {
    alias(libs.plugins.kotlin.jvm)
}

val verifyAndroid = providers.gradleProperty("verifyAndroid").isPresent
val groupId = providers.gradleProperty("libraryGroup").orElse("com.example.library").get()
val module =
    providers
        .gradleProperty("libraryArtifact")
        .orElse(if (verifyAndroid) "android-library" else "lib")
        .get()
val libraryVersion = providers.gradleProperty("libraryVersion").get()

kotlin {
    jvmToolchain(17)
    if (module == "android-library") {
        sourceSets.test {
            kotlin.setSrcDirs(listOf("src/androidProfileTest/kotlin"))
        }
    }
    if (module == "jvm-library") {
        sourceSets.test {
            kotlin.setSrcDirs(listOf("src/jvmLibraryTest/kotlin"))
        }
    }
}

dependencies {
    implementation("$groupId:$module:$libraryVersion")
    testImplementation(libs.kotest.assertions.core)
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
