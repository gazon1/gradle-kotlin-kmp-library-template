import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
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
    fun `ABI validation rejects a removed public function`() {
        val result = runner("abi", "checkKotlinAbi").buildAndFail()

        result.task(":compileKotlinJvm")?.outcome shouldBe TaskOutcome.SUCCESS
        result.task(":checkKotlinAbi")?.outcome shouldBe TaskOutcome.FAILED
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

    private fun runner(
        fixture: String,
        vararg arguments: String,
    ): GradleRunner {
        val fixtures = File(System.getProperty("verification.fixtures"))
        val project = workspace.toFile()
        fixtures.resolve(fixture).copyRecursively(project)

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
                "-Dorg.gradle.java.home=${System.getProperty("java.home")}",
            )
    }
}
