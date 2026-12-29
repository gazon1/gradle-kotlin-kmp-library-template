import org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

fun Project.profileModel(testTasks: List<String>): Map<String, String> {
    val kotlin = extensions.getByType<KotlinMultiplatformExtension>()
    val jvmTest = tasks.named<Test>("jvmTest").get()
    val androidPluginClass = "com/android/build/gradle/api/KotlinMultiplatformAndroidPlugin.class"
    return buildMap {
        put(
            "targets",
            kotlin.targets.names
                .sorted()
                .joinToString(),
        )
        put(
            "source sets",
            kotlin.sourceSets.names
                .sorted()
                .joinToString(),
        )
        put(
            "AGP plugin",
            pluginManager.hasPlugin("com.android.kotlin.multiplatform.library").toString(),
        )
        put(
            "AGP classpath",
            (buildscript.classLoader.getResource(androidPluginClass) != null).toString(),
        )
        put("Android host task", ("testAndroidHostTest" in tasks.names).toString())
        put("JUnit Platform", (jvmTest.options is JUnitPlatformOptions).toString())
        for (task in testTasks) {
            val test = tasks.named<Test>(task).get()
            put(
                "$task JDK",
                test.javaLauncher
                    .get()
                    .metadata.languageVersion
                    .toString(),
            )
            put(
                "$task XML",
                test.reports.junitXml.required
                    .get()
                    .toString(),
            )
        }
    }
}

val jvmModel =
    mapOf(
        "targets" to "jvm, metadata",
        "source sets" to "commonMain, commonTest, jvmMain, jvmTest",
        "AGP plugin" to "false",
        "AGP classpath" to "false",
        "Android host task" to "false",
        "JUnit Platform" to "true",
        "jvmTest JDK" to "17",
        "jvmTest XML" to "true",
    )

val androidModel =
    jvmModel +
        mapOf(
            "targets" to "android, jvm, metadata",
            "source sets" to
                "androidHostTest, androidMain, commonMain, commonTest, jvmMain, jvmTest",
            "AGP plugin" to "true",
            "AGP classpath" to "true",
            "Android host task" to "true",
            "testAndroidHostTest JDK" to "17",
            "testAndroidHostTest XML" to "true",
        )
val libraryProfile = file("gradle/library-profile.txt").readText().trim()
val androidLibrary = libraryProfile == "android-jvm"
val androidFixture = providers.gradleProperty("verifyAndroid").isPresent
val includesAndroid = androidLibrary || androidFixture
val libraryModel = if (androidLibrary) androidModel else jvmModel
val jvmLibraryModel = libraryModel.filterKeys { !it.startsWith("testAndroidHostTest ") }
val librarySuite = "TEST-com.example.library.CalculatorTest.xml"
val jvmFixtureSuite = "TEST-com.example.verification.JvmProfileProbeTest.xml"

private val verifyJvm =
    tasks.register<VerifyProfile>("verifyJvmProfile") {
        group = "verification"
        description = "Verifies JVM tests and production coverage for the library profile."
        dependsOn(
            ":lib:verifyJvmTestResults",
            ":examples:verifyTestResults",
            ":verifyDependencyVersionPolicy",
            ":koverVerify",
            ":koverXmlReport",
            ":koverHtmlReport",
        )
        if (!androidLibrary && !providers.gradleProperty("ciProfileLanes").isPresent) {
            dependsOn(":build", ":lib:build", ":examples:build", ":docs:build")
        }
        expectedModel.set(jvmLibraryModel)
        testResults.from(
            project(":lib").layout.buildDirectory.file("test-results/jvmTest/$librarySuite"),
        )
        coverageXml.set(layout.buildDirectory.file("reports/kover/report.xml"))
        coverageHtml.set(layout.buildDirectory.file("reports/kover/html/index.html"))
    }

private val verifyJvmFixture =
    tasks.register<VerifyProfile>("verifyJvmFixtureProfile") {
        group = "verification"
        description = "Verifies the JVM-only fixture library and its test reports."
        dependsOn(":jvm-library:build", ":jvm-library:verifyJvmTestResults")
        // The Android profile puts the Android plugin on the shared build classpath.
        expectedModel.set(
            if (includesAndroid) jvmModel.filterKeys { it != "AGP classpath" } else jvmModel,
        )
        testResults.from(
            project(
                ":jvm-library",
            ).layout.buildDirectory.file("test-results/jvmTest/$jvmFixtureSuite"),
        )
    }

verifyJvm.configure { dependsOn(verifyJvmFixture) }

if (includesAndroid) {
    tasks.register<VerifyProfile>("verifyAndroidProfile") {
        group = "verification"
        description =
            "Verifies the Android target and requires successful Android host test reports."
        if (androidFixture) {
            dependsOn(":android-library:build")
            expectedModel.set(jvmLibraryModel.mapKeys { ":lib ${it.key}" } + androidModel)
            val build = project(":android-library").layout.buildDirectory
            val commonSuite = "TEST-com.example.verification.ProfileProbeTest.xml"
            val androidSuite = "TEST-com.example.verification.AndroidProfileProbeTest.xml"
            testResults.from(
                build.file("test-results/jvmTest/$commonSuite"),
                build.file("test-results/testAndroidHostTest/$commonSuite"),
                build.file("test-results/testAndroidHostTest/$androidSuite"),
            )
        } else {
            dependsOn(":lib:assembleAndroidMain", ":lib:verifyTestAndroidHostTestResults")
            expectedModel.set(androidModel)
            testResults.from(
                project(
                    ":lib",
                ).layout.buildDirectory.file("test-results/testAndroidHostTest/$librarySuite"),
            )
        }
    }
}

gradle.projectsEvaluated {
    val lib = project(":lib")
    val jvm = lib.profileModel(listOf("jvmTest"))
    verifyJvm.configure {
        actualModel.set(jvm)
    }
    verifyJvmFixture.configure {
        actualModel.set(project(":jvm-library").profileModel(listOf("jvmTest")))
    }
    if (includesAndroid) {
        tasks.named<VerifyProfile>("verifyAndroidProfile") {
            val testTasks = listOf("jvmTest", "testAndroidHostTest")
            actualModel.set(
                if (androidFixture) {
                    jvm.mapKeys { ":lib ${it.key}" } +
                        project(":android-library").profileModel(testTasks)
                } else {
                    lib.profileModel(testTasks)
                },
            )
        }
    }
}

tasks.register("verifyRegressions") {
    group = "verification"
    description = "Runs the Gradle TestKit regression fixtures."
    dependsOn(gradle.includedBuild("build-logic").task(":test"))
}

if (providers.gradleProperty("verifyPublication").isPresent) {
    val artifactId = if (androidFixture) "android-library" else "lib"
    val producer = ":$artifactId"
    val publish = "$producer:publishAllPublicationsToVerificationRepository"
    val profile = verificationProfileName(includesAndroid)
    val work = layout.buildDirectory.dir("$VERIFICATION_WORK_DIR/$profile")
    val consumerReports = layout.buildDirectory.dir("consumer-reports/$profile")
    val fixtureReports = layout.buildDirectory.dir("consumer-reports/fixture-$profile")
    val verifyPublished =
        tasks.register<VerifyPublishedLibrary>("verifyPublishedLibrary") {
            group = "verification"
            description = "Verifies Maven artifacts and builds the standalone consumer fixture."
            dependsOn(publish)
            android.set(includesAndroid)
            artifact.set(artifactId)
            repository.set(work.map { it.dir("maven") })
            consumerSources.set(layout.projectDirectory.dir("verification/consumer"))
            catalog.set(layout.projectDirectory.file("gradle/libs.versions.toml"))
            installation.set(gradle.gradleHomeDir)
            userHome.set(gradle.gradleUserHomeDir)
            reports.set(consumerReports)
        }
    val fixturePublish = ":jvm-library:publishAllPublicationsToVerificationRepository"
    val verifyFixture =
        tasks.register<VerifyPublishedLibrary>("verifyPublishedJvmFixture") {
            group = "verification"
            description =
                "Verifies the staged JVM-only fixture and builds the standalone consumer."
            dependsOn(fixturePublish)
            android.set(false)
            artifact.set("jvm-library")
            repository.set(work.map { it.dir("maven") })
            consumerSources.set(layout.projectDirectory.dir("verification/consumer"))
            catalog.set(layout.projectDirectory.file("gradle/libs.versions.toml"))
            installation.set(gradle.gradleHomeDir)
            userHome.set(gradle.gradleUserHomeDir)
            reports.set(fixtureReports)
        }
    val cleanup =
        tasks.register<Delete>("cleanPublishedVerification") {
            mustRunAfter(publish, fixturePublish, verifyPublished, verifyFixture)
            delete(work)
        }
    tasks.register<Delete>("preparePublishedVerification") {
        delete(work, consumerReports, fixtureReports)
        finalizedBy(cleanup)
    }
}

tasks.register("verifyProfileMatrix") {
    group = "verification"
    description =
        "Verifies the selected library profile, the JVM-only fixture, and the published artifacts."
    dependsOn(verifyJvm, verifyJvmFixture)
    if (includesAndroid) {
        dependsOn(tasks.named("verifyAndroidProfile"))
    }
    listOf("verifyPublishedLibrary", "verifyPublishedJvmFixture").forEach { name ->
        tasks.findByName(name)?.let { dependsOn(it) }
    }
}
