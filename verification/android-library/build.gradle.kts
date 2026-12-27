import com.android.ddmlib.testrunner.InstrumentationResultParser
import com.android.ddmlib.testrunner.TestResult.TestStatus
import com.android.ddmlib.testrunner.XmlTestRunListener
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.time.Duration
import javax.inject.Inject

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    id("kmp-android-jvm-library-convention")
    id("dokka-convention")
    id("publish-convention")
}

description = "Minimal Android + JVM library for profile verification"

val verifyRuntime = providers.gradleProperty("verifyAndroidRuntime").isPresent
val runtimeRunner = "androidx.test.runner.AndroidJUnitRunner"

kotlin {
    sourceSets.commonTest.dependencies {
        implementation(libs.kotest.assertions.core)
    }

    if (verifyRuntime) {
        android {
            withDeviceTest {
                instrumentationRunner = runtimeRunner
            }
        }
        sourceSets.named("androidDeviceTest") {
            dependencies {
                implementation(libs.androidx.test.runner)
            }
        }
    }
}

if (verifyRuntime) {
    val reports = rootProject.layout.buildDirectory.dir("reports/android-apksim/instrumentation")
    // AGP 9.4.1 throws in connectedAndroidDeviceTest when filtering by serial.
    tasks.register<ApkSimInstrumentation>("testOnApkSim") {
        group = "verification"
        description = "Executes the Android fixture's instrumentation APK on Google ApkSim."
        dependsOn("assembleAndroidDeviceTest")
        apk.set(
            layout.buildDirectory.file("outputs/apk/androidTest/android-library-androidTest.apk"),
        )
        adb.fileProvider(providers.environmentVariable("APKSIM_ADB").map(::File))
        serial.set(providers.environmentVariable("APKSIM_SERIAL"))
        runner.set("${project.group}.test/$runtimeRunner")
        reportDirectory.set(reports)
        timeout.set(Duration.ofMinutes(2))
        outputs.upToDateWhen { false }
    }
}

tasks.withType<PublishToMavenLocal>().configureEach {
    enabled = false
}

@DisableCachingByDefault(because = "Instrumentation executes on a running instance of ApkSim")
abstract class ApkSimInstrumentation : DefaultTask() {
    @get:InputFile
    abstract val apk: RegularFileProperty

    @get:InputFile
    abstract val adb: RegularFileProperty

    @get:Input
    abstract val serial: Property<String>

    @get:Input
    abstract val runner: Property<String>

    @get:OutputDirectory
    abstract val reportDirectory: DirectoryProperty

    @get:Inject
    abstract val execOperations: ExecOperations

    @TaskAction
    fun instrument() {
        val reports = reportDirectory.get().asFile
        reports.deleteRecursively()
        reports.mkdirs()
        val target = listOf(adb.get().asFile.absolutePath, "-s", serial.get())
        val install = listOf("install", "-r", "-t", "--no-streaming", apk.get().asFile.absolutePath)
        execOperations.exec { commandLine(target + install) }

        val log = reports.resolve("runner.log")
        val instrument = listOf("shell", "am", "instrument", "-w", "-r", runner.get())
        val exit =
            log.outputStream().use { output ->
                execOperations.exec {
                    commandLine(target + instrument)
                    standardOutput = output
                    errorOutput = output
                    isIgnoreExitValue = true
                }
            }
        val lines = log.readLines()
        logger.lifecycle(lines.joinToString("\n"))
        val listener =
            XmlTestRunListener().apply {
                setReportDir(reports)
                setHostName(serial.get())
            }
        InstrumentationResultParser("Android runtime smoke test", listener).apply {
            processNewLines(lines.toTypedArray())
            done()
        }
        exit.assertNormalExitValue()
        val result = listener.runResult
        val passed = result.getNumTestsInState(TestStatus.PASSED)
        logger.lifecycle("Android runtime smoke test: ${result.numTests} tests, $passed passed")
        check(
            result.isRunComplete && !result.isRunFailure &&
                passed > 0 && passed == result.numTests &&
                lines.any { it == "INSTRUMENTATION_CODE: -1" },
        ) {
            "Expected executed, successful Android instrumentation tests. ${result.textSummary}. See $log."
        }
        check(reports.listFiles().orEmpty().any { it.extension == "xml" && it.length() > 0 }) {
            "Missing Android instrumentation JUnit XML in $reports."
        }
    }
}
