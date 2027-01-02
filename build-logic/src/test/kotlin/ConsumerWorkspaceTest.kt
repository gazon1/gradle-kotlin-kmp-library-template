import io.kotest.matchers.shouldBe
import org.gradle.api.DefaultTask
import org.gradle.api.file.FileSystemOperations
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import javax.inject.Inject
import kotlin.test.Test

/** Gradle exposes the file system operations only through task injection. */
internal abstract class FileSystemTask : DefaultTask() {
    @get:Inject
    abstract val files: FileSystemOperations
}

class ConsumerWorkspaceTest {
    @TempDir
    lateinit var workspace: Path

    @Test
    fun `a repeated preparation drops a source file that no longer exists`() {
        val sources = consumerSources()

        val fixture = prepare(files(), consumerWorkspace("lib"), sources)
        fixture.resolve("jvm/src/test/kotlin/Consumer.kt").exists() shouldBe true

        sources.resolve("jvm/src/test/kotlin/Consumer.kt").delete()

        prepare(files(), consumerWorkspace("lib"), sources)
        fixture.resolve("jvm/src/test/kotlin/Consumer.kt").exists() shouldBe false
    }

    @Test
    fun `the workspaces of two artifacts stay independent`() {
        val sources = consumerSources()

        val libFixture = prepare(files(), consumerWorkspace("lib"), sources)
        libFixture.resolve("lib-only.txt").writeText("lib")

        val fixtureFixture = prepare(files(), consumerWorkspace("jvm-library"), sources)

        libFixture.resolve("lib-only.txt").exists() shouldBe true
        fixtureFixture.resolve("lib-only.txt").exists() shouldBe false
        fixtureFixture.resolve("jvm/src/test/kotlin/Consumer.kt").exists() shouldBe true
    }

    @Test
    fun `preparing a workspace keeps the staged Maven repository`() {
        val staged = workspace.resolve("tmp/verification/maven").toFile()
        val publication = staged.resolve("com/example/library/lib/lib.pom")
        publication.parentFile.mkdirs()
        publication.writeText("<project/>")

        prepare(files(), consumerWorkspace("lib"), consumerSources())

        publication.exists() shouldBe true
    }

    private fun prepare(
        files: FileSystemOperations,
        target: File,
        sources: File,
    ): File = prepareConsumerWorkspace(files, target, sources, catalog())

    private fun consumerWorkspace(artifact: String): File =
        workspace.resolve("tmp/verification/consumer-$artifact").toFile()

    private fun consumerSources(): File {
        val sources = workspace.resolve("consumer").toFile()
        val consumer = sources.resolve("jvm/src/test/kotlin/Consumer.kt")
        consumer.parentFile.mkdirs()
        consumer.writeText("class Consumer")
        return sources
    }

    private fun catalog(): File {
        val catalog = workspace.resolve("gradle/libs.versions.toml").toFile()
        catalog.parentFile.mkdirs()
        catalog.writeText("")
        return catalog
    }

    private fun files(): FileSystemOperations {
        val project = ProjectBuilder.builder().withProjectDir(workspace.toFile()).build()
        return project.tasks
            .register("files", FileSystemTask::class.java)
            .get()
            .files
    }
}
