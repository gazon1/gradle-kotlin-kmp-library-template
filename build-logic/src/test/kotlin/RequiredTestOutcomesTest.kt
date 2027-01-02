import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.gradle.tooling.Failure
import org.gradle.tooling.events.OperationDescriptor
import org.gradle.tooling.events.PluginIdentifier
import org.gradle.tooling.events.task.TaskFailureResult
import org.gradle.tooling.events.task.TaskFinishEvent
import org.gradle.tooling.events.task.TaskOperationDescriptor
import org.gradle.tooling.events.task.TaskOperationResult
import org.gradle.tooling.events.task.TaskSuccessResult
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test

/** Checks how the required test contract reads the completion events of the current build. */
class RequiredTestOutcomesTest {
    @Test
    fun `a successful task completion is reported`() {
        val completions = TaskCompletions()

        completions.onFinish(taskFinished(":lib:jvmTest", SuccessfulResult))

        completions.completedSuccessfully(":lib:jvmTest", scheduled = true) shouldBe true
    }

    @Test
    fun `a failed task completion is reported`() {
        val completions = TaskCompletions()

        completions.onFinish(taskFinished(":lib:jvmTest", FailedResult))

        completions.completedSuccessfully(":lib:jvmTest", scheduled = true) shouldBe false
    }

    @Test
    fun `a task that is not part of the build is reported as a failure`() {
        val completions = TaskCompletions()
        val outcome = AtomicReference<Boolean?>()

        val worker =
            Thread {
                outcome.set(completions.completedSuccessfully(":lib:excluded", scheduled = false))
            }
        worker.start()
        worker.join(30_000)

        worker.isAlive shouldBe false
        outcome.get().shouldNotBeNull() shouldBe false
    }

    @Test
    fun `a delayed task completion is reported`() {
        val completions = TaskCompletions()
        val outcome = AtomicReference<Boolean?>()
        val waiter =
            Thread {
                outcome.set(completions.completedSuccessfully(":lib:jvmTest", scheduled = true))
            }
        waiter.start()
        // The event is delivered only after the lookup waits for it, so the lookup cannot report a
        // failure because of a deadline of its own.
        awaitBlocked(waiter)
        completions.onFinish(taskFinished(":lib:jvmTest", SuccessfulResult))
        waiter.join(30_000)

        waiter.isAlive shouldBe false
        outcome.get().shouldNotBeNull() shouldBe true
    }

    @Test
    fun `the completion of one task does not decide the outcome of another task`() {
        val completions = TaskCompletions()

        completions.onFinish(taskFinished(":lib:jvmTest", SuccessfulResult))
        completions.onFinish(taskFinished(":lib:otherTest", FailedResult))

        completions.completedSuccessfully(":lib:jvmTest", scheduled = true) shouldBe true
        completions.completedSuccessfully(":lib:otherTest", scheduled = true) shouldBe false
    }

    @Test
    fun `the outcomes of concurrent tasks do not mix`() {
        val completions = TaskCompletions()
        val outcomes = ConcurrentHashMap<String, Boolean>()
        val paths = listOf(":lib:jvmTest", ":lib:otherTest", ":lib:thirdTest")

        val workers =
            paths.map { path ->
                Thread {
                    outcomes[path] = completions.completedSuccessfully(path, scheduled = true)
                }
            }
        workers.forEach { it.start() }
        paths.forEachIndexed { index, path ->
            completions.onFinish(
                taskFinished(path, if (index == 1) FailedResult else SuccessfulResult),
            )
        }
        workers.forEach { it.join(30_000) }

        workers.all { !it.isAlive } shouldBe true
        outcomes shouldBe
            mapOf(
                ":lib:jvmTest" to true,
                ":lib:otherTest" to false,
                ":lib:thirdTest" to true,
            )
    }

    @Test
    fun `a completion of a previous build is not reused`() {
        val previousBuild = TaskCompletions()
        val currentBuild = TaskCompletions()

        previousBuild.onFinish(taskFinished(":lib:jvmTest", SuccessfulResult))

        val outcome = AtomicReference<Boolean?>()
        val worker =
            Thread {
                outcome.set(currentBuild.completedSuccessfully(":lib:jvmTest", scheduled = false))
            }
        worker.start()
        worker.join(30_000)

        worker.isAlive shouldBe false
        outcome.get().shouldNotBeNull() shouldBe false
    }

    @Test
    fun `an interrupted wait is not reported as a missing completion event`() {
        val completions = TaskCompletions()
        val started = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>()
        val interrupted = AtomicBoolean()
        val worker =
            Thread {
                started.countDown()
                try {
                    completions.completedSuccessfully(":lib:missing", scheduled = true)
                } catch (e: Throwable) {
                    failure.set(e)
                } finally {
                    interrupted.set(Thread.currentThread().isInterrupted)
                }
            }

        worker.start()
        started.await()
        awaitBlocked(worker)
        worker.interrupt()
        worker.join(30_000)

        worker.isAlive shouldBe false
        val thrown = failure.get().shouldNotBeNull()
        (thrown is IllegalStateException) shouldBe true
        (thrown.cause is InterruptedException) shouldBe true
        interrupted.get() shouldBe true
    }

    /** Waits until the given thread blocks in the lookup of the completion event. */
    private fun awaitBlocked(thread: Thread) {
        var spins = 0
        while (thread.state != Thread.State.WAITING &&
            thread.state != Thread.State.TIMED_WAITING &&
            spins < 100_000_000
        ) {
            Thread.onSpinWait()
            spins++
        }
    }

    private fun taskFinished(
        taskPath: String,
        result: TaskOperationResult,
    ): TaskFinishEvent =
        object : TaskFinishEvent {
            override fun getResult(): TaskOperationResult = result

            override fun getEventTime(): Long = 0L

            override fun getDisplayName(): String = taskPath

            override fun getDescriptor(): TaskOperationDescriptor =
                object : TaskOperationDescriptor {
                    override fun getTaskPath(): String = taskPath

                    override fun getDependencies(): Set<OperationDescriptor> = emptySet()

                    override fun getOriginPlugin(): PluginIdentifier? = null

                    override fun getName(): String = taskPath

                    override fun getDisplayName(): String = taskPath

                    override fun getParent(): OperationDescriptor? = null
                }
        }

    private object SuccessfulResult : TaskSuccessResult {
        override fun isUpToDate(): Boolean = false

        override fun isFromCache(): Boolean = false

        override fun isIncremental(): Boolean = false

        override fun getExecutionReasons(): List<String> = emptyList()

        override fun getStartTime(): Long = 0L

        override fun getEndTime(): Long = 0L
    }

    private object FailedResult : TaskFailureResult {
        override fun getFailures(): List<Failure> = emptyList()

        override fun isIncremental(): Boolean = false

        override fun getExecutionReasons(): List<String> = emptyList()

        override fun getStartTime(): Long = 0L

        override fun getEndTime(): Long = 0L
    }
}
