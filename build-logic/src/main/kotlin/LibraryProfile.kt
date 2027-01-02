import org.gradle.api.DefaultTask
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import java.io.Serializable

internal const val ANDROID_PLUGIN = "com.android.kotlin.multiplatform.library"
internal const val JVM_TEST_TASK = "jvmTest"
internal const val HOST_TEST_TASK = "testAndroidHostTest"

private const val TEST_JDK = "17"

/** The profile a library project exposes to its consumers and to its verification tasks. */
internal data class LibraryProfile(
    val targets: Set<String>,
    val sourceSets: Set<String>,
    val androidPluginApplied: Boolean,
    val androidHostTestTask: Boolean,
    val tests: Map<String, TestProfile>,
) : Serializable {
    companion object {
        private const val serialVersionUID: Long = 1L
    }
}

/** The settings of a single test task of a library project. */
internal data class TestProfile(
    val jdk: String,
    val junitPlatform: Boolean,
    val junitXml: Boolean,
) : Serializable {
    companion object {
        private const val serialVersionUID: Long = 1L
    }
}

/** The profile a library project has to expose. */
internal data class ProfileExpectation(
    val targets: Set<String>,
    val sourceSets: Set<String>,
    val android: Boolean,
) : Serializable {
    companion object {
        private const val serialVersionUID: Long = 1L
    }
}

/** Checks that the observed profile of a library project matches the expected one. */
internal fun LibraryProfile.verify(expectation: ProfileExpectation) {
    check(targets == expectation.targets) {
        "targets: expected ${expectation.targets.sorted()}, got ${targets.sorted()}"
    }
    check(sourceSets == expectation.sourceSets) {
        "source sets: expected ${expectation.sourceSets.sorted()}, got ${sourceSets.sorted()}"
    }
    check(androidPluginApplied == expectation.android) {
        "the $ANDROID_PLUGIN plugin: expected ${expectation.android}, got $androidPluginApplied"
    }
    check(androidHostTestTask == expectation.android) {
        "the $HOST_TEST_TASK task: expected ${expectation.android}, got $androidHostTestTask"
    }
    val jvmTest = tests[JVM_TEST_TASK] ?: error("Missing the $JVM_TEST_TASK task.")
    check(jvmTest.jdk == TEST_JDK) {
        "$JVM_TEST_TASK JDK: expected $TEST_JDK, got ${jvmTest.jdk}"
    }
    check(jvmTest.junitPlatform) { "$JVM_TEST_TASK does not use the JUnit Platform." }
    check(jvmTest.junitXml) { "$JVM_TEST_TASK does not write JUnit XML reports." }
    if (expectation.android) {
        val hostTest = tests[HOST_TEST_TASK] ?: error("Missing the $HOST_TEST_TASK task.")
        check(hostTest.jdk == TEST_JDK) {
            "$HOST_TEST_TASK JDK: expected $TEST_JDK, got ${hostTest.jdk}"
        }
        check(hostTest.junitXml) { "$HOST_TEST_TASK does not write JUnit XML reports." }
    }
}

/** Verifies that a library project exposes the expected profile. */
internal abstract class VerifyProfile : DefaultTask() {
    @get:Input
    abstract val expected: Property<ProfileExpectation>

    @get:Input
    abstract val actual: Property<LibraryProfile>

    @TaskAction
    fun verify() {
        actual.get().verify(expected.get())
    }
}
