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

        completions.completedSuccessfully(":lib:jvmTest") shouldBe true
    }

    @Test
    fun `a failed task completion is reported`() {
        val completions = TaskCompletions()

        completions.onFinish(taskFinished(":lib:jvmTest", FailedResult))

        completions.completedSuccessfully(":lib:jvmTest") shouldBe false
    }

    @Test
    fun `a missing completion event is reported as a failure`() {
        val completions = TaskCompletions()

        completions.completedSuccessfully(":lib:excluded", timeoutSeconds = 1) shouldBe false
    }

    @Test
    fun `the completion of one task does not decide the outcome of another task`() {
        val completions = TaskCompletions()

        completions.onFinish(taskFinished(":lib:jvmTest", SuccessfulResult))

        completions.completedSuccessfully(":lib:otherTest", timeoutSeconds = 1) shouldBe false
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
                    completions.completedSuccessfully(":lib:missing", timeoutSeconds = 60)
                } catch (e: Throwable) {
                    failure.set(e)
                } finally {
                    interrupted.set(Thread.currentThread().isInterrupted)
                }
            }

        worker.start()
        started.await()
        worker.interrupt()
        worker.join(30_000)

        worker.isAlive shouldBe false
        val thrown = failure.get().shouldNotBeNull()
        (thrown is IllegalStateException) shouldBe true
        (thrown.cause is InterruptedException) shouldBe true
        interrupted.get() shouldBe true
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
