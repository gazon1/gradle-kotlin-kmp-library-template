plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.dokka.plugin)
    implementation(libs.vanniktech.maven.publish)
    implementation(libs.knit.plugin)
    implementation(libs.detekt.plugin)

    testImplementation(gradleTestKit())
    testImplementation(kotlin("test-junit5"))
    testImplementation(libs.kotest.assertions.core)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.processTestResources {
    from(layout.projectDirectory.dir("../verification/fixtures")) {
        into("fixtures")
        exclude("**/.gradle/**", "**/.kotlin/**", "**/build/**")
    }
    from(layout.projectDirectory.file("../gradle/libs.versions.toml")) {
        into("fixtures/coverage/gradle")
    }
    from(layout.projectDirectory.file("../gradle/libs.versions.toml")) {
        into("fixtures/test-results/gradle")
    }
    from(layout.projectDirectory.file("../gradle/libs.versions.toml")) {
        into("fixtures/dependency-version-policy/gradle")
    }
    from(layout.projectDirectory.file("../gradle/libs.versions.toml")) {
        into("fixtures/abi-android/gradle")
    }
    from(layout.projectDirectory.file("../gradle/libs.versions.toml")) {
        into("fixtures/published-library/gradle")
    }
    from(layout.projectDirectory.file("../gradle/libs.versions.toml")) {
        into("fixtures/profile/gradle")
    }
    from(layout.projectDirectory.file("settings.gradle.kts")) {
        into("fixtures/dependency-version-policy/build-logic")
    }
    from(layout.projectDirectory.file("settings.gradle.kts")) {
        into("fixtures/profile/build-logic")
    }
    from(layout.projectDirectory.file("../gradle/wrapper/gradle-wrapper.properties")) {
        into("fixtures/dependency-version-policy/gradle/wrapper")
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
    systemProperty("verification.buildLogic", projectDir.absolutePath)
}
