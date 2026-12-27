plugins {
    alias(libs.plugins.kotlin.jvm)
}

val verifyAndroid = providers.gradleProperty("verifyAndroid").isPresent
val module = if (verifyAndroid) "android-library" else "lib"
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
    implementation("com.example.library:$module:$libraryVersion")
    testImplementation(libs.kotest.assertions.core)
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
