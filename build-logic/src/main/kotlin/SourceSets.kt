import org.gradle.api.Project
import java.io.File

/**
 * Collects the production sources of a project.
 *
 * The identity of the production code is derived from the sources themselves, so the verification
 * does not depend on the package or class names of the template's sample library.
 */
internal fun Project.productionSources(): List<File> =
    fileTree("src") {
        include("**/main/kotlin/**/*.kt")
        include("**/*Main/kotlin/**/*.kt")
        include("**/main/java/**/*.java")
        include("**/*Main/java/**/*.java")
    }.files.toList()
