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
        val root = stagedRepository(android = false)

        verifyPublishedArtifacts(root, "lib", android = false)
    }

    @Test
    fun `a complete Android staged repository passes the verification`() {
        val root = stagedRepository(android = true)

        verifyPublishedArtifacts(root, "lib", android = true)
    }

    @Test
    fun `a missing published artifact fails the verification`() {
        val root = stagedRepository(android = false)
        root.resolve("com/example/library/lib-jvm/$VERSION").deleteRecursively()

        val failure =
            shouldThrow<Exception> {
                verifyPublishedArtifacts(root, "lib", android = false)
            }

        failure.message.orEmpty() shouldContain "lib-jvm"
    }

    @Test
    fun `a missing platform variant fails the verification`() {
        val root = stagedRepository(android = false)
        writeModuleMetadata(
            root.resolve("com/example/library/lib/$VERSION"),
            "lib",
            runtime = false,
        )

        val failure =
            shouldThrow<IllegalStateException> {
                verifyPublishedArtifacts(root, "lib", android = false)
            }

        failure.message.orEmpty() shouldContain "Missing KMP metadata for lib-jvm (java-runtime)."
    }

    @Test
    fun `a missing published archive fails the verification`() {
        val root = stagedRepository(android = false)
        writePlatformMetadata(
            root.resolve("com/example/library/lib-jvm/$VERSION"),
            "lib-jvm",
            "jar",
            published = false,
        )

        val failure =
            shouldThrow<IllegalStateException> {
                verifyPublishedArtifacts(root, "lib", android = false)
            }

        failure.message.orEmpty() shouldContain "Missing java-api publication for lib-jvm."
    }

    @Test
    fun `a missing project structure metadata fails the verification`() {
        val root = stagedRepository(android = false)
        writeArchive(
            root.resolve("com/example/library/lib/$VERSION"),
            "lib-$VERSION.jar",
            structure = null,
        )

        shouldThrow<Exception> {
            verifyPublishedArtifacts(root, "lib", android = false)
        }
    }

    private fun stagedRepository(android: Boolean): File {
        val root = repository.toFile()
        val module = root.resolve("com/example/library/lib/$VERSION")
        module.mkdirs()
        writePom(module, "lib")
        writeModuleMetadata(module, "lib", android = android)
        writeArchive(module, "lib-$VERSION.jar", structure = structureMetadata(android))
        val platform = root.resolve("com/example/library/lib-jvm/$VERSION")
        platform.mkdirs()
        writePom(platform, "lib-jvm")
        writePlatformMetadata(platform, "lib-jvm", "jar")
        writeArchive(platform, "lib-jvm-$VERSION.jar", "fixture/ProbeKt.class")
        if (android) {
            val aar = root.resolve("com/example/library/lib-android/$VERSION")
            aar.mkdirs()
            writePom(aar, "lib-android")
            writePlatformMetadata(aar, "lib-android", "aar")
            writeArchive(aar, "lib-android-$VERSION.aar", "classes.jar")
        }
        return root
    }

    private fun writePom(
        directory: File,
        artifact: String,
    ) {
        directory.resolve("$artifact-$VERSION.pom").writeText(
            """
            <project>
              <groupId>$GROUP</groupId>
              <artifactId>$artifact</artifactId>
              <version>$VERSION</version>
            </project>
            """.trimIndent(),
        )
    }

    private fun writeModuleMetadata(
        directory: File,
        artifact: String,
        runtime: Boolean = true,
        android: Boolean = false,
    ) {
        val runtimeVariant =
            if (runtime) {
                """
                {
                  "name": "jvmRuntimeElements-published",
                  "attributes": { "org.gradle.usage": "java-runtime" },
                  "available-at": { "module": "$artifact-jvm" }
                }
                """.trimIndent()
            } else {
                """
                {
                  "name": "jvmRuntimeElements-published",
                  "attributes": { "org.gradle.usage": "java-runtime" },
                  "available-at": { "module": "$artifact-missing" }
                }
                """.trimIndent()
            }
        directory.resolve("$artifact-$VERSION.module").writeText(
            """
            {
              "formatVersion": "1.1",
              "variants": [
                {
                  "name": "jvmApiElements-published",
                  "attributes": { "org.gradle.usage": "java-api" },
                  "available-at": { "module": "$artifact-jvm" }
                },
            $runtimeVariant,
                {
                  "name": "metadataApiElements",
                  "attributes": { "org.gradle.usage": "kotlin-metadata" },
                  "files": [ { "name": "$artifact-$VERSION.jar", "url": "$artifact-$VERSION.jar" } ]
                }
              ]
            }
            """.trimIndent(),
        )
        if (android) {
            val module = directory.resolve("$artifact-$VERSION.module")
            val androidVariants =
                """
                {
                  "name": "androidApiElements-published",
                  "attributes": { "org.gradle.usage": "java-api" },
                  "available-at": { "module": "$artifact-android" }
                },
                {
                  "name": "androidRuntimeElements-published",
                  "attributes": { "org.gradle.usage": "java-runtime" },
                  "available-at": { "module": "$artifact-android" }
                }
                """.trimIndent()
            module.writeText(
                module
                    .readText()
                    .replace(
                        """  "variants": [""",
                        """  "variants": [
                $androidVariants,""",
                    ),
            )
        }
    }

    private fun writePlatformMetadata(
        directory: File,
        artifact: String,
        extension: String,
        published: Boolean = true,
    ) {
        val archive = "$artifact-$VERSION.$extension"
        val files =
            if (published) {
                """[ { "name": "$archive", "url": "$archive" } ]"""
            } else {
                "[]"
            }
        directory.resolve("$artifact-$VERSION.module").writeText(
            """
            {
              "formatVersion": "1.1",
              "variants": [
                {
                  "name": "apiElements",
                  "attributes": { "org.gradle.usage": "java-api" },
                  "files": $files
                },
                {
                  "name": "runtimeElements",
                  "attributes": { "org.gradle.usage": "java-runtime" },
                  "files": $files
                }
              ]
            }
            """.trimIndent(),
        )
    }

    private fun writeArchive(
        directory: File,
        name: String,
        entry: String? = null,
        structure: String? = null,
    ) {
        ZipOutputStream(directory.resolve(name).outputStream()).use { zip ->
            entry?.let {
                zip.putNextEntry(ZipEntry(it))
                zip.write(ByteArray(0))
                zip.closeEntry()
            }
            if (structure != null) {
                zip.putNextEntry(ZipEntry("META-INF/kotlin-project-structure-metadata.json"))
                zip.write(structure.toByteArray())
                zip.closeEntry()
            }
        }
    }

    private fun structureMetadata(android: Boolean): String {
        val androidVariant =
            if (android) {
                """
                , { "name": "androidApiElements", "sourceSet": ["commonMain", "androidMain"] }
                , { "name": "androidRuntimeElements", "sourceSet": ["commonMain", "androidMain"] }
                """.trimIndent()
            } else {
                ""
            }
        return """
            {
              "projectStructure": {
                "variants": [
                  { "name": "jvmApiElements", "sourceSet": ["commonMain", "jvmMain"] },
                  { "name": "jvmRuntimeElements", "sourceSet": ["commonMain", "jvmMain"] },
                  { "name": "metadataApiElements", "sourceSet": ["commonMain"] }
                  $androidVariant
                ]
              }
            }
            """.trimIndent()
    }

    private companion object {
        const val GROUP = "com.example.library"
        const val VERSION = "0.0.0-verification"
    }
}
