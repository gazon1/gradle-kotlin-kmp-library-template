plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.dokka.plugin)
    implementation(libs.spotless.plugin)
    implementation(libs.vanniktech.maven.publish)
    implementation(libs.knit.plugin)
    implementation(libs.detekt.plugin)

    testImplementation(gradleTestKit())
    testImplementation(kotlin("test-junit5"))
    testImplementation(libs.kotest.assertions.core)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.processTestResources {
    from(layout.projectDirectory.dir("../verification/fixtures")) {
        into("fixtures")
        exclude("**/.gradle/**", "**/.kotlin/**", "**/build/**")
    }
    from(layout.projectDirectory.file("../gradle/libs.versions.toml")) {
        into("fixtures/coverage/gradle")
    }
}

tasks.test {
    useJUnitPlatform()
    systemProperty("java.io.tmpdir", temporaryDir.absolutePath)
    val fixtures =
        tasks.processTestResources
            .get()
            .destinationDir
            .resolve("fixtures")
    systemProperty("verification.fixtures", fixtures.absolutePath)
    systemProperty("verification.gradleInstallation", gradle.gradleHomeDir!!.absolutePath)
    systemProperty("verification.gradleUserHome", gradle.gradleUserHomeDir.absolutePath)
}
