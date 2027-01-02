import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Element
import java.io.File
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

internal fun File.xmlRoot(): Element =
    DocumentBuilderFactory
        .newInstance()
        .apply {
            setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
            setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }.newDocumentBuilder()
        .parse(this)
        .documentElement

internal fun File.verifyExecutedTests() = listOf(this).verifyExecutedTests()

internal fun Collection<File>.verifyExecutedTests() {
    check(isNotEmpty()) { "Missing required JUnit XML test results." }
    check(sumOf { it.executedTestCount().toLong() } > 0) {
        "Expected executed, successful tests in ${joinToString()}"
    }
}

private fun File.executedTestCount(): Int {
    check(isFile) { "Missing required JUnit XML report: $this" }
    check(length() > 0) { "Missing required JUnit XML test results. Empty report: $this" }
    val suite = xmlRoot()
    val tests = suite.getAttribute("tests").toIntOrNull()
    val skipped = suite.getAttribute("skipped").toIntOrNull()
    check(
        suite.tagName == "testsuite" &&
            tests != null && tests > 0 &&
            skipped != null && skipped in 0..tests &&
            suite.getAttribute("failures").toIntOrNull() == 0 &&
            suite.getAttribute("errors").toIntOrNull() == 0,
    ) { "Expected executed, successful tests in $this" }
    return tests - skipped
}

/** The package of the shipped library. The coverage report must contain it and nothing else. */
private const val PRODUCTION_PACKAGE = "com/example/library/"

/** The package of the example project. It is never part of the production coverage. */
private const val EXAMPLES_PACKAGE = "com/example/library/examples/"

/** The package of the verification fixtures. It is never part of the production coverage. */
private const val VERIFICATION_PACKAGE = "com/example/verification/"

/** Checks that the production coverage report covers the library and nothing else. */
internal abstract class VerifyProductionCoverage : DefaultTask() {
    @get:InputFile
    abstract val coverageXml: RegularFileProperty

    @get:InputFile
    abstract val coverageHtml: RegularFileProperty

    @TaskAction
    fun verify() {
        val report = coverageXml.get().asFile
        val classes = report.xmlRoot().getElementsByTagName("class")
        val names =
            (0 until classes.length).map { index ->
                (classes.item(index) as Element).getAttribute("name")
            }
        verifyProductionCoverage(names)
        check(coverageHtml.get().asFile.length() > 0) { "The HTML coverage report is empty." }
    }
}

/** Checks that the coverage report covers the shipped library and nothing else. */
internal fun verifyProductionCoverage(classNames: List<String>) {
    check(classNames.any { it.startsWith(PRODUCTION_PACKAGE) }) {
        "The production coverage report does not cover the library package $PRODUCTION_PACKAGE."
    }
    check(classNames.none { it.startsWith(EXAMPLES_PACKAGE) }) {
        "The production coverage report contains example classes."
    }
    check(classNames.none { it.startsWith(VERIFICATION_PACKAGE) }) {
        "The production coverage report contains verification fixture classes."
    }
}
