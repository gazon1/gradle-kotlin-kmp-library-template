import org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** Reads the profile that a library project exposes. */
private fun Project.libraryProfile(): LibraryProfile {
    val kotlin = extensions.getByType<KotlinMultiplatformExtension>()
    val testTasks = listOfNotNull(JVM_TEST_TASK, HOST_TEST_TASK.takeIf { it in tasks.names })
    return LibraryProfile(
        // The name collections are live views over the build model. Copy them so that the
        // verification task keeps a serializable snapshot of the profile.
        targets = kotlin.targets.names.toSet(),
        sourceSets = kotlin.sourceSets.names.toSet(),
        androidPluginApplied = pluginManager.hasPlugin(ANDROID_PLUGIN),
        androidHostTestTask = HOST_TEST_TASK in tasks.names,
        tests = testTasks.associateWith { task -> testProfile(task) },
    )
}

private fun Project.testProfile(name: String): TestProfile {
    val test = tasks.named<Test>(name).get()
    return TestProfile(
        jdk =
            test.javaLauncher
                .get()
                .metadata.languageVersion
                .toString(),
        junitPlatform = test.options is JUnitPlatformOptions,
        junitXml =
            test.reports.junitXml.required
                .get(),
    )
}

private val jvmProfile =
    ProfileExpectation(
        targets = setOf("jvm", "metadata"),
        sourceSets = setOf("commonMain", "commonTest", "jvmMain", "jvmTest"),
        android = false,
    )

private val androidProfile =
    ProfileExpectation(
        targets = setOf("android", "jvm", "metadata"),
        sourceSets =
            setOf(
                "androidHostTest",
                "androidMain",
                "commonMain",
                "commonTest",
                "jvmMain",
                "jvmTest",
            ),
        android = true,
    )

val libraryProfile = file("gradle/library-profile.txt").readText().trim()
val androidLibrary = libraryProfile == "android-jvm"
val androidFixture = providers.gradleProperty("verifyAndroid").isPresent
val includesAndroid = androidLibrary || androidFixture

private val verifyLibrary =
    tasks.register<VerifyProfile>("verifyJvmProfile") {
        group = "verification"
        description = "Verifies that the library project exposes the selected profile."
        dependsOn(":lib:verifyJvmTestResults")
        expected.set(if (androidLibrary) androidProfile else jvmProfile)
    }

private val verifyJvmFixture =
    tasks.register<VerifyProfile>("verifyJvmFixtureProfile") {
        group = "verification"
        description = "Verifies that the JVM-only fixture library exposes the JVM profile."
        dependsOn(":jvm-library:build", ":jvm-library:verifyJvmTestResults")
        expected.set(jvmProfile)
    }

private val verifyCoverage =
    tasks.register<VerifyProductionCoverage>("verifyProductionCoverage") {
        group = "verification"
        description = "Verifies that the production coverage report covers the library only."
        dependsOn(":koverVerify", ":koverXmlReport", ":koverHtmlReport")
        coverageXml.set(layout.buildDirectory.file("reports/kover/report.xml"))
        coverageHtml.set(layout.buildDirectory.file("reports/kover/html/index.html"))
    }

private val verifyAndroid =
    if (includesAndroid) {
        tasks.register<VerifyProfile>("verifyAndroidProfile") {
            group = "verification"
            description = "Verifies the Android profile and its host tests."
            expected.set(androidProfile)
            if (androidFixture) {
                dependsOn(
                    ":android-library:build",
                    ":android-library:verifyJvmTestResults",
                    ":android-library:verifyTestAndroidHostTestResults",
                )
            } else {
                dependsOn(":lib:assembleAndroidMain", ":lib:verifyTestAndroidHostTestResults")
            }
        }
    } else {
        null
    }

verifyLibrary.configure {
    dependsOn(
        verifyJvmFixture,
        verifyCoverage,
        ":examples:verifyTestResults",
        ":verifyDependencyVersionPolicy",
    )
    if (!androidLibrary && !providers.gradleProperty("ciProfileLanes").isPresent) {
        dependsOn(":build", ":lib:build", ":examples:build", ":docs:build")
    }
}

tasks.register("verifyRegressions") {
    group = "verification"
    description = "Runs the Gradle TestKit regression fixtures."
    dependsOn(gradle.includedBuild("build-logic").task(":test"))
}

private fun Project.registerConsumerVerification(
    name: String,
    artifact: String,
    android: Boolean,
    publish: String,
    repository: Provider<Directory>,
    reports: Provider<Directory>,
): TaskProvider<VerifyPublishedLibrary> =
    tasks.register<VerifyPublishedLibrary>(name) {
        group = "verification"
        description = "Verifies the staged $artifact artifacts and builds the standalone consumer."
        dependsOn(publish)
        this.artifact.set(artifact)
        this.android.set(android)
        this.repository.set(repository)
        consumerSources.set(layout.projectDirectory.dir("verification/consumer"))
        catalog.set(layout.projectDirectory.file("gradle/libs.versions.toml"))
        installation.set(gradle.gradleHomeDir)
        userHome.set(gradle.gradleUserHomeDir)
        this.reports.set(reports)
    }

private val verifyPublished =
    if (providers.gradleProperty("verifyPublication").isPresent) {
        val artifactId = if (androidFixture) "android-library" else "lib"
        val publish = ":$artifactId:publishAllPublicationsToVerificationRepository"
        val fixturePublish = ":jvm-library:publishAllPublicationsToVerificationRepository"
        val profile = verificationProfileName(includesAndroid)
        val work = layout.buildDirectory.dir("$VERIFICATION_WORK_DIR/$profile")
        val repository = work.map { it.dir("maven") }
        val consumerReports = layout.buildDirectory.dir("consumer-reports/$profile")
        val fixtureReports = layout.buildDirectory.dir("consumer-reports/fixture-$profile")
        val published =
            registerConsumerVerification(
                name = "verifyPublishedLibrary",
                artifact = artifactId,
                android = includesAndroid,
                publish = publish,
                repository = repository,
                reports = consumerReports,
            )
        val publishedFixture =
            registerConsumerVerification(
                name = "verifyPublishedJvmFixture",
                artifact = "jvm-library",
                android = false,
                publish = fixturePublish,
                repository = repository,
                reports = fixtureReports,
            )
        val cleanup =
            tasks.register<Delete>("cleanPublishedVerification") {
                mustRunAfter(published, publishedFixture)
                delete(work)
            }
        tasks.register<Delete>("preparePublishedVerification") {
            delete(work, consumerReports, fixtureReports)
        }
        // The staging repository and the consumer workspaces are removed once every verification
        // finished. The consumer reports stay for diagnostics.
        published.configure { finalizedBy(cleanup) }
        publishedFixture.configure { finalizedBy(cleanup) }
        listOf(published, publishedFixture)
    } else {
        emptyList()
    }

tasks.register("verifyProfileMatrix") {
    group = "verification"
    description =
        "Verifies the selected library profile, the JVM-only fixture, and the published artifacts."
    dependsOn(verifyLibrary)
    verifyAndroid?.let { dependsOn(it) }
    verifyPublished.forEach { dependsOn(it) }
}

// The KMP model of a library project is final only after every project is configured. The
// snapshot is taken here, at configuration time, and stored as an immutable value, so the
// verification tasks never read another project while they run.
gradle.projectsEvaluated {
    verifyLibrary.configure { actual.set(project(":lib").libraryProfile()) }
    verifyJvmFixture.configure { actual.set(project(":jvm-library").libraryProfile()) }
    verifyAndroid?.configure {
        val androidProject = if (androidFixture) ":android-library" else ":lib"
        actual.set(project(androidProject).libraryProfile())
    }
}
