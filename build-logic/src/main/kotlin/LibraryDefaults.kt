import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions

internal fun KotlinJvmCompilerOptions.applyLibraryJvmDefaults() {
    jvmTarget.convention(JvmTarget.JVM_17)
    jvmDefault.convention(JvmDefaultMode.ENABLE)
}

internal fun Project.requireLibraryTest(testTask: String) {
    val verification = tasks.register<VerifyTestResults>(
        "verify${testTask.replaceFirstChar(Char::uppercaseChar)}Results",
    ) {
        group = "verification"
        description = "Requires a JUnit XML report from $testTask."
        dependsOn(testTask)
        results.from(
            layout.buildDirectory.dir("test-results/$testTask").map { directory ->
                directory.asFileTree.matching { include("TEST-*.xml") }
            },
        )
    }
    tasks.named("check") {
        dependsOn(verification)
    }
}

internal abstract class VerifyTestResults : DefaultTask() {
    @get:InputFiles
    abstract val results: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        check(results.files.any { it.length() > 0 }) { "Missing required JUnit XML test results." }
    }
}
