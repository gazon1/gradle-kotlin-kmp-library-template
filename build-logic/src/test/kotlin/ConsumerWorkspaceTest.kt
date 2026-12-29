import io.kotest.matchers.shouldBe
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.Test

class ConsumerWorkspaceTest {
    @TempDir
    lateinit var workspace: Path

    @Test
    fun `a repeated preparation drops a source file that no longer exists`() {
        val sources = consumerSources()
        val task = task("lib", sources)

        val fixture = task.prepareConsumerWorkspace(stagedRepository())
        fixture.resolve("jvm/src/test/kotlin/Consumer.kt").exists() shouldBe true

        sources.resolve("jvm/src/test/kotlin/Consumer.kt").delete()

        task.prepareConsumerWorkspace(stagedRepository())
        fixture.resolve("jvm/src/test/kotlin/Consumer.kt").exists() shouldBe false
    }

    @Test
    fun `the workspaces of two artifacts stay independent`() {
        val sources = consumerSources()
        val lib = task("lib", sources)
        val fixtureLibrary = task("jvm-library", sources)

        val libFixture = lib.prepareConsumerWorkspace(stagedRepository())
        libFixture.resolve("lib-only.txt").writeText("lib")

        val fixtureFixture = fixtureLibrary.prepareConsumerWorkspace(stagedRepository())

        libFixture.resolve("lib-only.txt").exists() shouldBe true
        fixtureFixture.resolve("lib-only.txt").exists() shouldBe false
        fixtureFixture.resolve("jvm/src/test/kotlin/Consumer.kt").exists() shouldBe true
    }

    @Test
    fun `preparing a workspace keeps the staged Maven repository`() {
        val sources = consumerSources()
        val staged = stagedRepository()
        val publication = staged.resolve("com/example/library/lib/lib.pom")
        publication.parentFile.mkdirs()
        publication.writeText("<project/>")

        task("lib", sources).prepareConsumerWorkspace(staged)

        publication.exists() shouldBe true
    }

    private fun task(
        artifact: String,
        sources: File,
    ): VerifyPublishedLibrary {
        val project = ProjectBuilder.builder().withProjectDir(workspace.toFile()).build()
        val task =
            project.tasks
                .register("verifyPublishedLibrary", VerifyPublishedLibrary::class.java)
                .get()
        task.artifact.set(artifact)
        task.consumerSources.set(sources)
        task.catalog.set(workspace.resolve("gradle/libs.versions.toml").toFile())
        return task
    }

    private fun consumerSources(): File {
        val sources = workspace.resolve("consumer").toFile()
        val consumer = sources.resolve("jvm/src/test/kotlin/Consumer.kt")
        consumer.parentFile.mkdirs()
        consumer.writeText("class Consumer")
        val catalog = workspace.resolve("gradle/libs.versions.toml").toFile()
        catalog.parentFile.mkdirs()
        catalog.writeText("")
        return sources
    }

    private fun stagedRepository(): File {
        val work = workspace.resolve("tmp/verification").toFile()
        work.mkdirs()
        return work.resolve("maven")
    }
}
