import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldNotBeNull
import org.gradle.api.tasks.Input
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.Test

/** Checks the contracts that the verification code derives from project metadata. */
class VerificationContractTest {
    @TempDir
    lateinit var workspace: Path

    @Test
    fun `production coverage accepts renamed packages and rejects other modules`() {
        val production =
            source("lib/src/main/kotlin/org/example/renamed/Tool.kt", "org.example.renamed")
        val examples =
            source(
                "examples/src/main/kotlin/org/example/renamed/examples/Example.kt",
                "org.example.renamed.examples",
            )
        val report = workspace.resolve("report.xml").toFile()

        report.writeText(coverageReport("org/example/renamed/Tool"))
        verifyProductionCoverage(report, listOf(production), listOf(examples))

        report.writeText(coverageReport("org/example/renamed/examples/Example"))
        shouldThrow<IllegalStateException> {
            verifyProductionCoverage(report, listOf(production), listOf(examples))
        }
    }

    @Test
    fun `the consumer verification declares the runtime versions as inputs`() {
        VerifyPublishedLibrary::class
            .java
            .getDeclaredMethod("getGradleVersion")
            .getAnnotation(Input::class.java)
            .shouldNotBeNull()
        VerifyPublishedLibrary::class
            .java
            .getDeclaredMethod("getJavaVersion")
            .getAnnotation(Input::class.java)
            .shouldNotBeNull()
    }

    private fun source(
        path: String,
        packageName: String,
    ): File =
        workspace
            .resolve(path)
            .toFile()
            .apply {
                parentFile.mkdirs()
                writeText("package $packageName\n\npublic class Sample\n")
            }

    private fun coverageReport(vararg classes: String): String =
        classes.joinToString(
            prefix = "<report><package name=\"sample\">",
            postfix = "</package></report>",
        ) { className -> "<class name=\"$className\" sourcefilename=\"Sample.kt\"/>" }
}
