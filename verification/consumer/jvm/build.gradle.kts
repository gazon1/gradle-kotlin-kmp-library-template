plugins {
    alias(libs.plugins.kotlin.jvm)
}

val verifyAndroid = providers.gradleProperty("verifyAndroid").isPresent
val groupId = providers.gradleProperty("libraryGroup").get()
val module = providers.gradleProperty("libraryArtifact").get()
val libraryVersion = providers.gradleProperty("libraryVersion").get()

kotlin {
    jvmToolchain(17)
    if (verifyAndroid) {
        sourceSets.test {
            kotlin.setSrcDirs(listOf("src/androidProfileTest/kotlin"))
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
