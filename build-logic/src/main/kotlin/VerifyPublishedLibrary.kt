import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.tooling.GradleConnector
import java.io.File
import javax.inject.Inject

/** Runs the standalone consumer against the Maven repository produced by the publication tasks. */
internal abstract class VerifyPublishedLibrary : DefaultTask() {
    @get:Input
    abstract val android: Property<Boolean>

    @get:Input
    abstract val artifact: Property<String>

    @get:InputDirectory
    abstract val repository: DirectoryProperty

    @get:InputDirectory
    abstract val consumerSources: DirectoryProperty

    @get:InputFile
    abstract val catalog: RegularFileProperty

    @get:Internal
    abstract val installation: DirectoryProperty

    @get:Internal
    abstract val userHome: DirectoryProperty

    @get:OutputDirectory
    abstract val reports: DirectoryProperty

    @get:Inject
    protected abstract val files: FileSystemOperations

    @TaskAction
    fun verify() {
        val includesAndroid = android.get()
        val stagedRepository = repository.get().asFile
        val module = artifact.get()
        verifyPublishedArtifacts(stagedRepository, module, includesAndroid)

        val fixture = prepareConsumerWorkspace(stagedRepository)

        val tasks = mutableListOf(":jvm:check")
        val arguments =
            mutableListOf(
                "--continue",
                "--no-configuration-cache",
                "-PverificationRepository=${stagedRepository.absolutePath}",
                "-PlibraryVersion=$VERIFICATION_VERSION",
                "-PlibraryArtifact=$module",
            )
        val suite =
            when (module) {
                "android-library" -> "PublishedAndroidProfileJvmTest"
                "jvm-library" -> "PublishedJvmLibraryTest"
                else -> "PublishedLibraryTest"
            }
        if (includesAndroid) {
            arguments.add("-PverifyAndroid")
            tasks.addAll(
                listOf(
                    ":android:compileDebugJavaWithJavac",
                    ":android:verifyPublishedDependencies",
                ),
            )
        }

        val connector =
            GradleConnector
                .newConnector()
                .useInstallation(installation.get().asFile)
                .useGradleUserHomeDir(userHome.get().asFile)
                .forProjectDirectory(fixture)
        val build = fixture.resolve("jvm/build")
        try {
            connector.connect().use { connection ->
                connection
                    .newBuild()
                    .setJavaHome(File(System.getProperty("java.home")))
                    .forTasks(*tasks.toTypedArray())
                    .withArguments(arguments)
                    .setStandardOutput(System.out)
                    .setStandardError(System.err)
                    .run()
            }
            build
                .resolve(
                    "test-results/test/TEST-com.example.consumer.$suite.xml",
                ).verifyExecutedTests()
        } finally {
            connector.disconnect()
            files.sync {
                from(build) {
                    include("test-results/**", "reports/tests/**")
                }
                into(reports)
            }
        }
    }

    /**
     * Copies the consumer sources and the version catalog into the workspace of the artifact.
     *
     * The workspace belongs to a single artifact and is cleared first, so a repeated run never
     * reuses a source file that was removed or renamed since the previous run.
     */
    internal fun prepareConsumerWorkspace(stagedRepository: File): File {
        val fixture = stagedRepository.parentFile.resolve("consumer-${artifact.get()}")
        files.delete { delete(fixture) }
        files.copy {
            from(consumerSources) {
                exclude("**/.gradle/**", "**/.kotlin/**", "**/build/**")
            }
            from(catalog) { into("gradle") }
            into(fixture)
        }
        return fixture
    }
}
