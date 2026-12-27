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

private val verifyJvm =
    tasks.register<VerifyProfile>("verifyJvmProfile") {
        group = "verification"
        description =
            "Builds and verifies the JVM-only profile and its production coverage reports."
        dependsOn(":build", ":lib:build", ":examples:build", ":docs:build")
        dependsOn(":koverXmlReport", ":koverHtmlReport")
        expectedModel.set(jvmModel)
        testResults.from(
            project(":lib").layout.buildDirectory.file(
                "test-results/jvmTest/TEST-com.example.library.CalculatorTest.xml",
            ),
        )
        coverageXml.set(layout.buildDirectory.file("reports/kover/report.xml"))
        coverageHtml.set(layout.buildDirectory.file("reports/kover/html/index.html"))
    }

val includesAndroid = providers.gradleProperty("verifyAndroid").isPresent
gradle.projectsEvaluated {
    verifyJvm.configure {
        actualModel.set(project(":lib").profileModel(listOf("jvmTest")))
    }
    if (includesAndroid) {
        tasks.named<VerifyProfile>("verifyAndroidProfile") {
            val jvm = project(":lib").profileModel(listOf("jvmTest")).mapKeys { ":lib ${it.key}" }
            val android =
                project(
                    ":android-library",
                ).profileModel(listOf("jvmTest", "testAndroidHostTest"))
            actualModel.set(jvm + android)
        }
    }
}
if (includesAndroid) {
    tasks.register<VerifyProfile>("verifyAndroidProfile") {
        group = "verification"
        description = "Builds and verifies the Android + JVM profile, ABI, and host test reports."
        dependsOn(":android-library:build")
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
        expectedModel.set(jvmModel.mapKeys { ":lib ${it.key}" } + androidModel)
        val build = project(":android-library").layout.buildDirectory
        val commonSuite = "TEST-com.example.verification.ProfileProbeTest.xml"
        val androidSuite = "TEST-com.example.verification.AndroidProfileProbeTest.xml"
        testResults.from(
            build.file("test-results/jvmTest/$commonSuite"),
            build.file("test-results/testAndroidHostTest/$commonSuite"),
            build.file("test-results/testAndroidHostTest/$androidSuite"),
        )
    }
}

tasks.register("verifyRegressions") {
    group = "verification"
    description = "Runs the Gradle TestKit regression fixtures."
    dependsOn(gradle.includedBuild("build-logic").task(":test"))
}

if (providers.gradleProperty("verifyPublication").isPresent) {
    val producer = if (includesAndroid) ":android-library" else ":lib"
    val publish = "$producer:publishAllPublicationsToVerificationRepository"
    val profile = verificationProfileName(includesAndroid)
    val work = layout.buildDirectory.dir("$VERIFICATION_WORK_DIR/$profile")
    val consumerReports = layout.buildDirectory.dir("consumer-reports/$profile")
    val verifyPublished =
        tasks.register<VerifyPublishedLibrary>("verifyPublishedLibrary") {
            group = "verification"
            description = "Verifies Maven artifacts and builds the standalone consumer fixture."
            dependsOn(publish)
            android.set(includesAndroid)
            repository.set(work.map { it.dir("maven") })
            consumerSources.set(layout.projectDirectory.dir("verification/consumer"))
            catalog.set(layout.projectDirectory.file("gradle/libs.versions.toml"))
            installation.set(gradle.gradleHomeDir)
            userHome.set(gradle.gradleUserHomeDir)
            reports.set(consumerReports)
        }
    val cleanup =
        tasks.register<Delete>("cleanPublishedVerification") {
            mustRunAfter(publish, verifyPublished)
            delete(work)
        }
    tasks.register<Delete>("preparePublishedVerification") {
        delete(work, consumerReports)
        finalizedBy(cleanup)
    }
}
