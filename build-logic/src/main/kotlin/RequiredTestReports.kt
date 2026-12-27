import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import javax.xml.parsers.DocumentBuilderFactory

internal fun Project.requireTestReports(testTask: String) {
    val reports =
        tasks.register<RequiredTestReports>(
            "verify${testTask.replaceFirstChar(Char::uppercaseChar)}Results",
        ) {
            group = "verification"
            description = "Requires executed test cases in the $testTask JUnit XML reports."
            dependsOn(testTask)
            results.from(
                layout.buildDirectory.dir("test-results/$testTask").map { directory ->
                    directory.asFileTree.matching { include("TEST-*.xml") }
                },
            )
        }
    tasks.named("check") {
        dependsOn(reports)
    }
}

internal abstract class RequiredTestReports : DefaultTask() {
    @get:InputFiles
    abstract val results: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val parser =
            DocumentBuilderFactory
                .newInstance()
                .apply {
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                }.newDocumentBuilder()
        check(
            results.files.any { report ->
                val suite = parser.parse(report).documentElement
                suite.getAttribute("tests").toInt() > suite.getAttribute("skipped").toInt()
            },
        ) {
            "No executed test cases found for $path. Check the required JUnit XML reports."
        }
    }
}
