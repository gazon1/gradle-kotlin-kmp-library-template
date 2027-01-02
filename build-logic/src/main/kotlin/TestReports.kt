import org.w3c.dom.Element
import java.io.File
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

private val PACKAGE_DECLARATION = Regex("""^\s*package\s+([A-Za-z0-9_.]+)""")

/**
 * Parses an XML document with a hardened parser that rejects DOCTYPE declarations and
 * disables external DTD and schema access.
 */
internal fun File.xmlRoot(): Element =
    DocumentBuilderFactory
        .newInstance()
        .apply {
            setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
            setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            isExpandEntityReferences = false
        }.newDocumentBuilder()
        .parse(this)
        .documentElement

/**
 * Requires the JUnit XML reports of a required test task to contain executed, successful tests.
 *
 * The reports of a task are aggregated: every report must be a valid suite without failures or
 * errors, and the task must have executed at least one test.
 */
internal fun Collection<File>.verifyExecutedTests() {
    check(isNotEmpty()) { "Missing required JUnit XML test results." }
    var tests = 0
    var skipped = 0
    forEach { report ->
        val suite = report.testSuite()
        val suiteTests = suite.intAttribute("tests")
        val suiteSkipped = suite.intAttribute("skipped")
        val suiteFailures = suite.intAttribute("failures")
        val suiteErrors = suite.intAttribute("errors")
        check(suiteTests != null && suiteTests > 0) {
            "Expected executed, successful tests in $report"
        }
        check(suiteSkipped != null && suiteSkipped in 0..suiteTests) {
            "Malformed JUnit XML report: $report"
        }
        check(suiteFailures == 0 && suiteErrors == 0) {
            "Expected executed, successful tests in $report"
        }
        tests += suiteTests
        skipped += suiteSkipped
    }
    check(tests - skipped > 0) {
        "Expected executed, successful tests in ${joinToString()}"
    }
}

/** Requires a single JUnit XML report to contain executed, successful tests. */
internal fun File.verifyExecutedTests() = listOf(this).verifyExecutedTests()

/** Returns the packages a Kotlin source file declares. */
internal fun File.declaredPackages(): Set<String> =
    useLines { lines ->
        lines.mapNotNull { line -> PACKAGE_DECLARATION.find(line)?.groupValues?.get(1) }.toSet()
    }

private fun File.testSuite(): Element {
    check(isFile && length() > 0) {
        "Missing required JUnit XML test results. Empty report: $this"
    }
    val root =
        try {
            xmlRoot()
        } catch (e: Exception) {
            throw IllegalStateException("Malformed JUnit XML report: $this", e)
        }
    check(root.tagName == "testsuite") { "Malformed JUnit XML report: $this" }
    return root
}

private fun Element.intAttribute(name: String): Int? = getAttribute(name).toIntOrNull()
