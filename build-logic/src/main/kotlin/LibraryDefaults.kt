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
import org.gradle.api.tasks.testing.Test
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
import java.util.concurrent.ExecutionException
import javax.inject.Inject

internal fun KotlinJvmCompilerOptions.applyLibraryJvmDefaults() {
    jvmTarget.convention(JvmTarget.JVM_17)
    jvmDefault.convention(JvmDefaultMode.ENABLE)
}

/**
 * Registers the fail-closed report contract of a required test task.
 *
 * The contract is verified by a dedicated task that depends on the test task. The completion of
 * the test task is observed through build events instead of a task graph callback, so the
 * verification stays compatible with the Gradle configuration cache.
 */
internal fun Project.requireLibraryTest(testTask: String) {
    val verificationName = "verify${testTask.replaceFirstChar(Char::uppercaseChar)}Results"
    val projectPrefix = path.removeSuffix(":")
    val testTaskPath = "$projectPrefix:$testTask"
    // A task is part of the build unless the command line excludes it, and an excluded task never
    // reports a completion event. The start parameter therefore decides whether the completion of
    // the required task can be observed at all.
    val scheduled = !gradle.startParameter.excludedTaskNames.excludes(testTaskPath)
    // The host test task of the Android profile is created after the convention is applied, so the
    // contract is configured lazily instead of by an eager task lookup.
    tasks.withType(Test::class.java).configureEach {
        if (name == testTask) {
            failOnNoDiscoveredTests.convention(true)
        }
    }
    val verification =
        tasks.register<VerifyTestResults>(verificationName) {
            group = "verification"
            description = "Requires successful execution and JUnit XML results from $testTask."
            dependsOn(testTask)
            requiredTaskPath.set(testTaskPath)
            requiredTaskScheduled.set(scheduled)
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

/** Requires a required test task to have run successfully and produced executed tests. */
internal abstract class VerifyTestResults
    @Inject
    constructor(
        events: BuildEventsListenerRegistry,
    ) : DefaultTask() {
        @get:Input
        abstract val requiredTaskPath: Property<String>

        @get:Input
        abstract val requiredTaskScheduled: Property<Boolean>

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
            val scheduled = requiredTaskScheduled.get()
            check(outcomes.get().completedSuccessfully(testPath, scheduled)) {
                "Required test task $testPath did not complete successfully."
            }
            results.files.filter { it.isFile }.verifyExecutedTests()
        }
    }

/** Records the completion of the tasks of the current build. */
internal class TaskCompletions : OperationCompletionListener {
    private val outcomes = ConcurrentHashMap<String, CompletableFuture<Boolean>>()

    override fun onFinish(event: FinishEvent) {
        if (event is TaskFinishEvent) {
            outcomes
                .computeIfAbsent(event.descriptor.taskPath) { CompletableFuture() }
                .complete(event.result is TaskSuccessResult)
        }
    }

    /**
     * Reports whether the task completed successfully in the current build.
     *
     * The completion events are delivered asynchronously, so the lookup waits for the event of the
     * required task. The wait ends as soon as the event arrives, no matter how late the event is
     * delivered. A task that is not part of the build never completes and never reports an
     * event, so the lookup reports a failure for such a task instead of waiting for an event that
     * cannot arrive.
     *
     * An interrupted wait is not a missing completion event: the interrupt status is restored and
     * the interruption is propagated, so a cancelled verification never continues as an ordinary
     * failed verification.
     *
     * @param scheduled whether the task is part of the current build.
     */
    fun completedSuccessfully(
        taskPath: String,
        scheduled: Boolean,
    ): Boolean {
        if (!scheduled) return false
        val outcome = outcomes.computeIfAbsent(taskPath) { CompletableFuture() }
        return try {
            outcome.get()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IllegalStateException(
                "Interrupted while waiting for the completion of $taskPath.",
                e,
            )
        } catch (e: ExecutionException) {
            throw IllegalStateException("Could not read the completion of $taskPath.", e.cause ?: e)
        }
    }
}

/** Receives Gradle completion events for the current build. */
internal abstract class RequiredTestOutcomes :
    BuildService<BuildServiceParameters.None>,
    OperationCompletionListener {
    private val completions = TaskCompletions()

    override fun onFinish(event: FinishEvent) {
        completions.onFinish(event)
    }

    /**
     * Reports whether the task completed successfully in the current build.
     *
     * @see TaskCompletions.completedSuccessfully
     */
    fun completedSuccessfully(
        taskPath: String,
        scheduled: Boolean,
    ): Boolean = completions.completedSuccessfully(taskPath, scheduled)
}

/**
 * Reports whether the excluded task names exclude the given task path.
 *
 * Gradle excludes tasks only on request of the command line, so the excluded names of the start
 * parameter decide whether a task is part of the build. An unqualified name matches the tasks
 * with that name in the project and its subprojects, and a qualified name matches the task of that
 * path.
 */
private fun Collection<String>.excludes(taskPath: String): Boolean {
    val path = taskPath.removePrefix(":")
    return any { excluded ->
        excluded == taskPath ||
            excluded == path ||
            (!excluded.contains(':') && excluded == path.substringAfterLast(':'))
    }
}
