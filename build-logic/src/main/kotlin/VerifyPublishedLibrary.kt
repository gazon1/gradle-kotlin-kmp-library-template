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
import javax.inject.Inject

/**
 * Runs the standalone consumer against the Maven repository produced by the publication tasks.
 *
 * The published coordinates and the Gradle and Java runtime are declared inputs, so an up-to-date
 * result proves that the current runtime verified the published artifacts.
 */
internal abstract class VerifyPublishedLibrary : DefaultTask() {
    @get:Input
    abstract val android: Property<Boolean>

    @get:Input
    abstract val artifact: Property<String>

    @get:Input
    abstract val mavenGroup: Property<String>

    @get:Input
    abstract val version: Property<String>

    @get:Input
    abstract val gradleVersion: Property<String>

    @get:Input
    abstract val javaVersion: Property<String>

    @get:InputFile
    abstract val runtimeFingerprint: RegularFileProperty

    @get:InputFile
    abstract val publicationIdentity: RegularFileProperty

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

    @get:Internal
    abstract val javaHome: DirectoryProperty

    @get:OutputDirectory
    abstract val reports: DirectoryProperty

    @get:Inject
    protected abstract val files: FileSystemOperations

    init {
        notCompatibleWithConfigurationCache(
            "Runs a nested consumer build through the Gradle Tooling API.",
        )
    }

    @TaskAction
    fun verify() {
        val includesAndroid = android.get()
        val stagedRepository = repository.get().asFile
        val module = artifact.get()
        verifyPublicationIdentity(
            publicationIdentity.get().asFile,
            mavenGroup.get(),
            module,
            version.get(),
        )
        verifyPublishedArtifacts(
            stagedRepository,
            module,
            mavenGroup.get(),
            version.get(),
            includesAndroid,
        )

        val fixture = stagedRepository.parentFile.resolve("consumer")
        files.copy {
            from(consumerSources) {
                exclude("**/.gradle/**", "**/.kotlin/**", "**/build/**")
            }
            from(catalog) { into("gradle") }
            into(fixture)
        }

        val tasks = mutableListOf(":jvm:check")
        val arguments =
            mutableListOf(
                "--continue",
                "--no-configuration-cache",
                "-PverificationRepository=${stagedRepository.absolutePath}",
                "-PlibraryGroup=${mavenGroup.get()}",
                "-PlibraryVersion=${version.get()}",
                "-PlibraryArtifact=$module",
            )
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
                    .setJavaHome(javaHome.get().asFile)
                    .forTasks(*tasks.toTypedArray())
                    .withArguments(arguments)
                    .setStandardOutput(System.out)
                    .setStandardError(System.err)
                    .run()
            }
            build
                .resolve("test-results/test")
                .listFiles { report ->
                    report.name.startsWith("TEST-") &&
                        report.name.endsWith(".xml")
                }?.toList()
                .orEmpty()
                .verifyExecutedTests()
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
}
