import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test

class PublishedArtifactsTest {
    @TempDir
    lateinit var repository: Path

    @Test
    fun `a complete staged repository passes the verification`() {
        verifyPublishedArtifacts(stagedRepository(android = false), "lib", android = false)
    }

    @Test
    fun `a complete Android staged repository passes the verification`() {
        verifyPublishedArtifacts(stagedRepository(android = true), "lib", android = true)
    }

    @Test
    fun `a missing platform artifact fails the verification`() {
        val root = stagedRepository(android = false)
        root.resolve("com/example/library/lib-jvm/$VERSION").deleteRecursively()

        val failure =
            shouldThrow<IllegalStateException> {
                verifyPublishedArtifacts(root, "lib", android = false)
            }

        failure.message.orEmpty() shouldContain "lib-jvm"
    }

    @Test
    fun `a missing archive fails the verification`() {
        val root = stagedRepository(android = false)
        root.resolve("com/example/library/lib-jvm/$VERSION/lib-jvm-$VERSION.jar").delete()

        val failure =
            shouldThrow<IllegalStateException> {
                verifyPublishedArtifacts(root, "lib", android = false)
            }

        failure.message.orEmpty() shouldContain "Missing the archive of lib-jvm"
    }

    @Test
    fun `a missing Gradle Module Metadata fails the verification`() {
        val root = stagedRepository(android = false)
        root.resolve("com/example/library/lib-jvm/$VERSION/lib-jvm-$VERSION.module").delete()

        val failure =
            shouldThrow<IllegalStateException> {
                verifyPublishedArtifacts(root, "lib", android = false)
            }

        failure.message.orEmpty() shouldContain "Missing the Gradle Module Metadata of lib-jvm"
    }

    @Test
    fun `a missing POM fails the verification`() {
        val root = stagedRepository(android = false)
        root.resolve("com/example/library/lib/$VERSION/lib-$VERSION.pom").delete()

        val failure =
            shouldThrow<IllegalStateException> {
                verifyPublishedArtifacts(root, "lib", android = false)
            }

        failure.message.orEmpty() shouldContain "Missing the POM of lib"
    }

    @Test
    fun `unexpected Maven coordinates fail the verification`() {
        val root = stagedRepository(android = false)
        root.resolve("com/example/library/lib/$VERSION/lib-$VERSION.pom").writeText(
            "<project><groupId>com.example.other</groupId><artifactId>lib</artifactId><version>$VERSION</version></project>",
        )

        val failure =
            shouldThrow<IllegalStateException> {
                verifyPublishedArtifacts(root, "lib", android = false)
            }

        failure.message.orEmpty() shouldContain "Unexpected Maven coordinates"
    }

    @Test
    fun `a Kotlin metadata archive without the project structure fails the verification`() {
        val root = stagedRepository(android = false)
        writeArchive(
            root.resolve("com/example/library/lib/$VERSION"),
            "lib-$VERSION.jar",
            structure = false,
        )

        val failure =
            shouldThrow<IllegalStateException> {
                verifyPublishedArtifacts(root, "lib", android = false)
            }

        failure.message.orEmpty() shouldContain "project structure metadata"
    }

    private fun stagedRepository(android: Boolean): File {
        val root = repository.toFile()
        publish(root, "lib", "jar", structure = true)
        publish(root, "lib-jvm", "jar")
        if (android) {
            publish(root, "lib-android", "aar")
        }
        return root
    }

    private fun publish(
        root: File,
        module: String,
        extension: String,
        structure: Boolean = false,
    ) {
        val directory = root.resolve("com/example/library/$module/$VERSION")
        directory.mkdirs()
        directory.resolve("$module-$VERSION.pom").writeText(
            """
            <project>
              <groupId>$GROUP</groupId>
              <artifactId>$module</artifactId>
              <version>$VERSION</version>
            </project>
            """.trimIndent(),
        )
        directory.resolve("$module-$VERSION.module").writeText("{}")
        writeArchive(directory, "$module-$VERSION.$extension", structure)
    }

    private fun writeArchive(
        directory: File,
        name: String,
        structure: Boolean,
    ) {
        ZipOutputStream(directory.resolve(name).outputStream()).use { zip ->
            if (structure) {
                zip.putNextEntry(ZipEntry("META-INF/kotlin-project-structure-metadata.json"))
                zip.write("{}".toByteArray())
                zip.closeEntry()
            }
        }
    }

    private companion object {
        const val GROUP = "com.example.library"
        const val VERSION = "0.0.0-verification"
    }
}
