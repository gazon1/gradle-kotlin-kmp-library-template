import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.build.event.BuildEventsListenerRegistry
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.gradle.tooling.events.FinishEvent
import org.gradle.tooling.events.OperationCompletionListener
import org.gradle.tooling.events.task.TaskFinishEvent
import org.gradle.tooling.events.task.TaskSuccessResult
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

internal fun KotlinJvmCompilerOptions.applyLibraryJvmDefaults() {
    jvmTarget.convention(JvmTarget.JVM_17)
    jvmDefault.convention(JvmDefaultMode.ENABLE)
}

internal fun Project.requireLibraryTest(testTask: String) {
    val verificationName = "verify${testTask.replaceFirstChar(Char::uppercaseChar)}Results"
    val projectPrefix = path.removeSuffix(":")
    val testTaskPath = "$projectPrefix:$testTask"
    val verificationPath = "$projectPrefix:$verificationName"
    val testEventPath = "${buildTreePath.removeSuffix(":")}:$testTask"
    val verification =
        tasks.register<VerifyTestResults>(verificationName) {
            group = "verification"
            description = "Requires successful execution and JUnit XML results from $testTask."
            dependsOn(testTask)
            requiredTaskPath.set(testEventPath)
            results.from(
                layout.buildDirectory.dir("test-results/$testTask").map { directory ->
                    directory.asFileTree.matching { include("TEST-*.xml") }
                },
            )
        }
    gradle.taskGraph.whenReady {
        if (hasTask(verificationPath)) {
            val scheduled = hasTask(testTaskPath)
            verification.configure { testScheduled.set(scheduled) }
        }
    }
    tasks.named("check") {
        dependsOn(verification)
    }
}

/** Verifies a required test task's outcome and XML reports. */
internal abstract class VerifyTestResults
    @Inject
    constructor(
        events: BuildEventsListenerRegistry,
    ) : DefaultTask() {
        @get:Input
        abstract val requiredTaskPath: Property<String>

        @get:Input
        abstract val testScheduled: Property<Boolean>

        @get:InputFiles
        abstract val results: ConfigurableFileCollection

        @get:Internal
        protected abstract val outcomes: Property<RequiredTestOutcomes>

        init {
            val service =
                project.gradle.sharedServices.registerIfAbsent(
                    "requiredTestOutcomes",
                    RequiredTestOutcomes::class.java,
                ) {}
            events.onTaskCompletion(service)
            outcomes.set(service)
            usesService(service)
        }

        @TaskAction
        fun verify() {
            val testPath = requiredTaskPath.get()
            val successful = testScheduled.get() && outcomes.get().completedSuccessfully(testPath)
            check(successful) {
                "Required test task $testPath did not complete successfully."
            }
            val reports = results.files.filter { it.isFile && it.length() > 0 }
            check(reports.isNotEmpty()) { "Missing required JUnit XML test results." }
            check(reports.any { it.xmlRoot().hasExecutedTests() }) {
                "No executed test cases for $testPath."
            }
        }
    }

/** Receives Gradle completion events for the current build. */
internal abstract class RequiredTestOutcomes :
    BuildService<BuildServiceParameters.None>,
    OperationCompletionListener {
    private val outcomes = ConcurrentHashMap<String, CompletableFuture<Boolean>>()

    override fun onFinish(event: FinishEvent) {
        if (event is TaskFinishEvent) {
            outcome(event.descriptor.taskPath).complete(event.result is TaskSuccessResult)
        }
    }

    // The gate depends on this task. The event can arrive after the gate starts.
    fun completedSuccessfully(taskPath: String): Boolean = outcome(taskPath).join()

    private fun outcome(taskPath: String): CompletableFuture<Boolean> =
        outcomes.computeIfAbsent(taskPath) { CompletableFuture() }
}
