import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Element
import java.io.File

/** Checks the configured library profile and the reports produced by its build. */
internal abstract class VerifyProfile : DefaultTask() {
    @get:Input
    abstract val expectedModel: MapProperty<String, String>

    @get:Input
    abstract val actualModel: MapProperty<String, String>

    @get:InputFiles
    abstract val productionSources: ConfigurableFileCollection

    @get:InputFiles
    abstract val nonProductionSources: ConfigurableFileCollection

    @get:InputFile
    @get:Optional
    abstract val coverageXml: RegularFileProperty

    @get:InputFile
    @get:Optional
    abstract val coverageHtml: RegularFileProperty

    @TaskAction
    fun verify() {
        val actual = actualModel.get()
        expectedModel.get().forEach { (key, expected) ->
            check(actual[key] == expected) { "$key: expected $expected, got ${actual[key]}" }
        }
        val report = coverageXml.orNull?.asFile
        if (report != null) {
            verifyProductionCoverage(
                report,
                productionSources.files.toList(),
                nonProductionSources.files.toList(),
            )
            val html = coverageHtml.orNull?.asFile
            check(html != null && html.length() > 0) { "The HTML coverage report is empty." }
        }
    }
}

/**
 * Requires the production coverage report to cover the production sources and to exclude the
 * sources of every other module.
 *
 * The production identity is derived from the sources of the modules, so renaming the sample
 * package or classes does not change the contract.
 */
internal fun verifyProductionCoverage(
    report: File,
    productionSources: List<File>,
    nonProductionSources: List<File>,
) {
    val classes = report.xmlRoot().getElementsByTagName("class")
    val names =
        (0 until classes.length).map { index ->
            (classes.item(index) as Element).getAttribute("name")
        }
    val productionPackages = productionSources.packages()
    val nonProductionPackages = nonProductionSources.packages()
    check(productionPackages.isNotEmpty()) {
        "The production sources declare no packages."
    }
    val nonProductionClasses =
        names.filter { name -> nonProductionPackages.any { name.startsWith("$it/") } }
    check(nonProductionClasses.isEmpty()) {
        "The production coverage report contains classes of a non-production module: " +
            nonProductionClasses.joinToString()
    }
    val productionClasses =
        names.filter { name ->
            productionPackages.any { name.startsWith("$it/") } &&
                nonProductionPackages.none { name.startsWith("$it/") }
        }
    check(productionClasses.isNotEmpty()) {
        "The production coverage report contains no production classes."
    }
}

private fun List<File>.packages(): Set<String> =
    flatMap { it.declaredPackages() }
        .map { it.replace('.', '/') }
        .toSet()
