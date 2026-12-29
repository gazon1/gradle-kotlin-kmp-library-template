import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.Test

class VerificationRegressionTest {
    @TempDir
    lateinit var workspace: Path

    @Test
    fun `check fails when JVM test execution is disabled`() {
        val result = runner("test-results", "check", "-PskipFixtureTests").buildAndFail()

        result.task(":jvmTest")?.outcome shouldBe TaskOutcome.SKIPPED
        result.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.FAILED
    }

    @Test
    fun `check rejects stale JVM reports when the test task is skipped`() {
        val build = runner("test-results", "check", "-PpassFixtureTests", "--configuration-cache")
        val arguments = build.arguments
        val initial = build.build()
        val report =
            workspace
                .resolve("build/test-results/jvmTest/TEST-fixture.FailingTest.xml")
                .toFile()

        initial.task(":jvmTest")?.outcome shouldBe TaskOutcome.SUCCESS
        initial.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.SUCCESS
        report.verifyExecutedTests()
        val previousReport = report.readText()

        val incremental = build.build()
        incremental.output shouldContain "Reusing configuration cache."
        incremental.task(":jvmTest")?.outcome shouldBe TaskOutcome.UP_TO_DATE
        incremental.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.SUCCESS

        val excluded = build.withArguments(arguments + listOf("-x", "jvmTest")).buildAndFail()
        excluded.task(":jvmTest") shouldBe null
        excluded.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.FAILED
        excluded.output shouldContain "Required test task :jvmTest did not complete successfully"
        report.readText() shouldBe previousReport

        val skipped =
            build
                .withArguments(
                    arguments + "-PskipFixtureTestsByPredicate",
                ).buildAndFail()
        skipped.task(":jvmTest")?.outcome shouldBe TaskOutcome.SKIPPED
        skipped.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.FAILED
        skipped.output shouldContain "Required test task :jvmTest did not complete successfully"
        report.readText() shouldBe previousReport
    }

    @Test
    fun `check requires nonempty XML even after successful tests`() {
        val build = runner("test-results", "check", "-PpassFixtureTests")
        val arguments = build.arguments
        val report =
            workspace
                .resolve("build/test-results/jvmTest/TEST-fixture.FailingTest.xml")
                .toFile()

        val missing = build.withArguments(arguments + "-PfixtureXml=missing").buildAndFail()
        missing.task(":jvmTest")?.outcome shouldBe TaskOutcome.SUCCESS
        missing.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.FAILED
        missing.output shouldContain "Missing required JUnit XML test results."
        report.exists() shouldBe false

        val empty = build.withArguments(arguments + "-PfixtureXml=empty").buildAndFail()
        empty.task(":jvmTest")?.outcome shouldBe TaskOutcome.SUCCESS
        empty.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.FAILED
        empty.output shouldContain "Missing required JUnit XML test results."
        report.exists() shouldBe true
        report.length() shouldBe 0L
    }

    @Test
    fun `test report verification rejects a suite with only skipped tests`() {
        val result =
            runner(
                "test-results",
                "verifyJvmTestResults",
                "-PonlySkippedFixtureTest",
            ).buildAndFail()

        result.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.FAILED
        result.output shouldContain "Expected executed, successful tests"
    }

    @Test
    fun `check rejects a report with zero tests after successful JVM execution`() {
        val report = checkRejectsReport("zeroTests", "TEST-fixture.FailingTest.xml")

        report.xmlRoot().getAttribute("tests") shouldBe "0"
    }

    @Test
    fun `check rejects a report when every test was skipped`() {
        val suite = checkRejectsReport("skippedTests", "TEST-fixture.FailingTest.xml").xmlRoot()

        suite.getAttribute("tests") shouldBe "1"
        suite.getAttribute("skipped") shouldBe "1"
    }

    @Test
    fun `check rejects an invalid report beside a successful report`() {
        val report = checkRejectsReport("mixedReports", "TEST-fixture.NoTests.xml")

        report.xmlRoot().getAttribute("tests") shouldBe "0"
        report.resolveSibling("TEST-fixture.FailingTest.xml").verifyExecutedTests()
    }

    @Test
    fun `check accepts a skipped suite beside a successful suite`() {
        val result =
            runner(
                "test-results",
                "check",
                "-PpassFixtureTests",
                "-PfixtureXml=mixedSkipped",
            ).build()

        result.task(":jvmTest")?.outcome shouldBe TaskOutcome.SUCCESS
        result.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.SUCCESS
        val reports = workspace.resolve("build/test-results/jvmTest")
        reports.resolve("TEST-fixture.FailingTest.xml").toFile().verifyExecutedTests()
        val skippedReport = reports.resolve("TEST-fixture.SkippedTest.xml").toFile()
        val skippedSuite = skippedReport.xmlRoot()
        skippedSuite.getAttribute("tests") shouldBe "1"
        skippedSuite.getAttribute("skipped") shouldBe "1"
        shouldThrow<IllegalStateException> { skippedReport.verifyExecutedTests() }
    }

    @Test
    fun `check rejects multiple reports when all tests were skipped`() {
        val result =
            runner("test-results", "check", "-PpassFixtureTests", "-PfixtureXml=allSkipped")
                .buildAndFail()

        result.task(":jvmTest")?.outcome shouldBe TaskOutcome.SUCCESS
        result.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.FAILED
        result.output shouldContain "Expected executed, successful tests"
        val reports = workspace.resolve("build/test-results/jvmTest")
        for (name in listOf("TEST-fixture.FailingTest.xml", "TEST-fixture.SkippedTest.xml")) {
            result.output shouldContain name
            val suite = reports.resolve(name).toFile().xmlRoot()
            suite.getAttribute("tests") shouldBe "1"
            suite.getAttribute("skipped") shouldBe "1"
        }
    }

    @Test
    fun `check rejects a failed suite beside a successful suite`() {
        val report = checkRejectsReport("mixedFailure", "TEST-fixture.FailingSuite.xml")

        report.xmlRoot().getAttribute("failures") shouldBe "1"
        report.resolveSibling("TEST-fixture.FailingTest.xml").verifyExecutedTests()
    }

    @Test
    fun `check rejects a suite with an error beside a successful suite`() {
        val report = checkRejectsReport("mixedError", "TEST-fixture.FailingSuite.xml")

        report.xmlRoot().getAttribute("errors") shouldBe "1"
        report.resolveSibling("TEST-fixture.FailingTest.xml").verifyExecutedTests()
    }

    @Test
    fun `check rejects failures hidden by ignoreFailures`() {
        // The producer hides the failure from its test task, so only the report verification
        // can reject the run.
        val result =
            runner("test-results", "check", "-PignoreFixtureFailures", "--continue").buildAndFail()

        result.task(":jvmTest")?.outcome shouldBe TaskOutcome.SUCCESS
        result.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.FAILED
        result.output shouldContain "Expected executed, successful tests in"
    }

    @Test
    fun `check rejects a malformed report`() {
        val result =
            runner("test-results", "check", "-PpassFixtureTests", "-PfixtureXml=malformed")
                .buildAndFail()

        result.task(":jvmTest")?.outcome shouldBe TaskOutcome.SUCCESS
        result.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.FAILED
        result.output shouldContain "Malformed JUnit XML report:"
    }

    @Test
    fun `check fails for a test that ran and wrote a failure report`() {
        val result = runner("test-results", "check").buildAndFail()

        // KGP can defer the failure of the platform Test task to allTests.
        val failedTasks = result.tasks(TaskOutcome.FAILED).map { it.path }
        failedTasks.any { it == ":jvmTest" || it == ":allTests" } shouldBe true
        workspace
            .resolve("build/test-results/jvmTest/TEST-fixture.FailingTest.xml")
            .toFile()
            .xmlRoot()
            .getElementsByTagName("failure")
            .item(0)
            .shouldNotBeNull()
            .textContent shouldContain "Deliberate fixture failure"
    }

    @Test
    fun `the configuration cache is stored and reused`() {
        val build = runner("compiler-arguments", "compileKotlinJvm", "--configuration-cache")

        val initial = build.build()
        initial.output shouldContain "Configuration cache entry stored."

        val repeated = build.build()
        repeated.output shouldContain "Reusing configuration cache."
    }

    @Test
    fun `a changed declared runtime invalidates the published consumer check`() {
        val jdk17 = System.getenv("JDK_17")
        assumeTrue(jdk17 != null && File(jdk17).isDirectory) { "JDK 17 is required." }
        val task = ":renamed-library:consumerRuntimeFingerprint"
        val fingerprint =
            workspace
                .resolve("renamed-library/build/verification/runtime-fingerprint.txt")
                .toFile()
        val build = runner("published-library", task)

        val initial = build.build()
        initial.task(task)?.outcome shouldBe TaskOutcome.SUCCESS
        val declared = fingerprint.readText()
        declared shouldContain "java=${System.getProperty("java.version")}"

        val repeated = build.build()
        repeated.task(task)?.outcome shouldBe TaskOutcome.UP_TO_DATE

        val changed =
            runner("published-library", task, "-P$CONSUMER_JAVA_VERSION_PROPERTY=17").build()
        changed.task(task)?.outcome shouldBe TaskOutcome.SUCCESS
        fingerprint.readText() shouldContain "java=17"
    }

    @Test
    fun `publication verification accepts renamed packages and custom coordinates`() {
        val result =
            runner(
                "published-library",
                "-PverifyPublication",
                "publishAllPublicationsToVerificationRepository",
            ).build()

        result
            .task(
                ":renamed-library:publishAllPublicationsToVerificationRepository",
            )?.outcome shouldBe
            TaskOutcome.SUCCESS
        verifyPublishedArtifacts(
            workspace.resolve("build/tmp/verifyPublishedLibrary/jvm/maven").toFile(),
            "renamed-library",
            "org.example.renamed",
            VERIFICATION_VERSION,
            false,
        )
    }

    @Test
    fun `ABI validation rejects a removed public function`() {
        val result = runner("abi", "checkKotlinAbi").buildAndFail()

        result.task(":compileKotlinJvm")?.outcome shouldBe TaskOutcome.SUCCESS
        result.task(":checkKotlinAbi")?.outcome shouldBe TaskOutcome.FAILED
    }

    @Test
    fun `ABI validation rejects a removed public function in the Android profile`() {
        val androidHome = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
        assumeTrue(
            androidHome != null && File(androidHome).isDirectory,
        ) { "The Android SDK is required." }
        val result = compositeRunner("abi-android", "checkKotlinAbi").buildAndFail()

        withClue({ result.output }) {
            result.task(":checkKotlinAbi")?.outcome shouldBe TaskOutcome.FAILED
        }
    }

    @Test
    fun `compiler accepts opt-ins added before and after the convention`() {
        val result = runner("compiler-arguments", "compileKotlinJvm").build()

        result.task(":compileKotlinJvm")?.outcome shouldBe TaskOutcome.SUCCESS
    }

    @Test
    fun `Kover refuses to aggregate examples with the production library`() {
        val result = runner("coverage", "koverVerify").buildAndFail()

        // The guard rejects the dependency graph before Gradle can execute koverVerify.
        result.output shouldContain
            "Production coverage must aggregate only :lib. Found [:lib, :examples]."
    }

    @Test
    fun `check accepts catalog aliases managed dependencies and toolchain configuration offline`() {
        val result = runner("dependency-version-policy", "check", "--offline").build()

        result.task(":verifyDependencyVersionPolicy")?.outcome shouldBe TaskOutcome.SUCCESS
    }

    @Test
    fun `version policy rejects inline library versions`() {
        val build = policyRunner()
        copyPolicySample("inline-library.fixture", "sample/build.gradle.kts")
        val result = build.buildAndFail()

        result.task(":verifyDependencyVersionPolicy")?.outcome shouldBe TaskOutcome.FAILED
        result.output shouldContain "sample/build.gradle.kts:2: inline dependency version"
        result.output shouldContain "implementation(\"org.example:library:1.2.3\")"
        result.output shouldContain "Declare the version in gradle/libs.versions.toml"
    }

    @Test
    fun `version policy rejects inline plugin versions`() {
        val build = policyRunner()
        copyPolicySample("inline-plugin.fixture", "sample/build.gradle.kts")
        val result = build.buildAndFail()

        result.task(":verifyDependencyVersionPolicy")?.outcome shouldBe TaskOutcome.FAILED
        result.output shouldContain "sample/build.gradle.kts:2: inline plugin version"
        result.output shouldContain "id(\"org.example.plugin\") version \"1.2.3\""
        result.output shouldContain "use the corresponding libs alias"
    }

    @Test
    fun `version policy rejects a second catalog`() {
        val build = policyRunner()
        val duplicate = workspace.resolve("build-logic/gradle/libs.versions.toml").toFile()
        duplicate.parentFile.mkdirs()
        workspace.resolve("gradle/libs.versions.toml").toFile().copyTo(duplicate)
        val result = build.buildAndFail()

        result.task(":verifyDependencyVersionPolicy")?.outcome shouldBe TaskOutcome.FAILED
        result.output shouldContain
            "build-logic/gradle/libs.versions.toml: additional Version Catalog"
    }

    @Test
    fun `version policy rejects an incorrect build logic catalog import`() {
        val build = policyRunner()
        copyPolicySample("wrong-import.fixture", "build-logic/settings.gradle.kts")
        val result = build.buildAndFail()

        result.task(":verifyDependencyVersionPolicy")?.outcome shouldBe TaskOutcome.FAILED
        result.output shouldContain
            "build-logic/settings.gradle.kts: import gradle/libs.versions.toml"
        result.output shouldContain "from(files(\"../gradle/libs.versions.toml\"))"
    }

    @Test
    fun `version policy rejects dependency versions in properties files`() {
        val build = policyRunner()
        copyPolicySample("alternate-properties.fixture", "sample/gradle.properties")
        val result = build.buildAndFail()

        result.task(":verifyDependencyVersionPolicy")?.outcome shouldBe TaskOutcome.FAILED
        result.output shouldContain
            "sample/gradle.properties: alternate version property `libraryVersion`"
    }

    private fun policyRunner() =
        runner("dependency-version-policy", "verifyDependencyVersionPolicy", "--offline")

    private fun checkRejectsReport(
        xmlMode: String,
        reportName: String,
    ): File {
        val report = workspace.resolve("build/test-results/jvmTest/$reportName").toFile()
        val result =
            runner("test-results", "check", "-PpassFixtureTests", "-PfixtureXml=$xmlMode")
                .buildAndFail()

        result.task(":jvmTest")?.outcome shouldBe TaskOutcome.SUCCESS
        result.task(":verifyJvmTestResults")?.outcome shouldBe TaskOutcome.FAILED
        result.output shouldContain "Expected executed, successful tests in $report"
        return report
    }

    private fun copyPolicySample(
        sample: String,
        target: String,
    ) {
        val destination = workspace.resolve(target).toFile()
        destination.parentFile.mkdirs()
        workspace.resolve("samples/$sample").toFile().copyTo(destination, overwrite = true)
    }

    private fun runner(
        fixture: String,
        vararg arguments: String,
    ): GradleRunner {
        val fixtures = File(System.getProperty("verification.fixtures"))
        val project = workspace.toFile()
        fixtures.resolve(fixture).copyRecursively(project, overwrite = true)

        return GradleRunner
            .create()
            .withProjectDir(project)
            .withGradleInstallation(File(System.getProperty("verification.gradleInstallation")))
            .withTestKitDir(File(System.getProperty("verification.gradleUserHome")))
            .withPluginClasspath()
            .withArguments(
                *arguments,
                "--no-build-cache",
                "--no-watch-fs",
                "--max-workers=2",
                "-Porg.gradle.java.installations.fromEnv=JDK_17",
                "-Dorg.gradle.java.home=${System.getProperty("java.home")}",
            )
    }

    /**
     * Runs a fixture that resolves its own plugins.
     *
     * The Android fixture applies the Android plugin, which brings its own Kotlin plugin. The
     * fixture therefore includes the build logic as a composite build instead of using the
     * injected plugin classpath, which would load the Kotlin plugin twice.
     */
    private fun compositeRunner(
        fixture: String,
        vararg arguments: String,
    ): GradleRunner {
        val fixtures = File(System.getProperty("verification.fixtures"))
        val project = workspace.toFile()
        fixtures.resolve(fixture).copyRecursively(project, overwrite = true)
        project
            .resolve("settings.gradle.kts")
            .appendText("\nincludeBuild(\"${System.getProperty("verification.buildLogic")}\")\n")

        return GradleRunner
            .create()
            .withProjectDir(project)
            .withGradleInstallation(File(System.getProperty("verification.gradleInstallation")))
            .withTestKitDir(File(System.getProperty("verification.gradleUserHome")))
            .withArguments(
                *arguments,
                "--no-build-cache",
                "--no-watch-fs",
                "--max-workers=2",
                "-Porg.gradle.java.installations.fromEnv=JDK_17",
                "-Dorg.gradle.java.home=${System.getProperty("java.home")}",
            )
    }
}
