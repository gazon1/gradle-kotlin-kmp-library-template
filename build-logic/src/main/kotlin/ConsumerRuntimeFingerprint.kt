import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

/**
 * Declares the Gradle and Java runtime that produced the published artifacts.
 *
 * The fingerprint is an input of the published-artifact consumer check, so a runtime change
 * invalidates an up-to-date result instead of reusing a check of an older runtime.
 */
public abstract class ConsumerRuntimeFingerprint : DefaultTask() {
    /** The Gradle version of the runtime that produced the artifacts. */
    @get:Input
    public abstract val gradleVersion: Property<String>

    /** The Java version of the runtime that produced the artifacts. */
    @get:Input
    public abstract val javaVersion: Property<String>

    /** The file that records the runtime. */
    @get:OutputFile
    public abstract val fingerprint: RegularFileProperty

    @TaskAction
    public fun write() {
        fingerprint.get().asFile.apply {
            parentFile.mkdirs()
            writeText("gradle=${gradleVersion.get()}\njava=${javaVersion.get()}\n")
        }
    }
}
