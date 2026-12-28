import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * The expected contract of the JVM-only library profile.
 *
 * The model is captured during configuration so that the verification tasks keep plain,
 * relocatable inputs and stay compatible with the Gradle configuration cache.
 */
internal fun jvmProfileModel(): Map<String, String> =
    mapOf(
        "targets" to "jvm, metadata",
        "source sets" to "commonMain, commonTest, jvmMain, jvmTest",
        "AGP plugin" to "false",
        "AGP classpath" to "false",
        "Android host task" to "false",
        "JUnit Platform" to "true",
        "jvmTest JDK" to "17",
        "jvmTest XML" to "true",
    )

/** The expected contract of the Android + JVM library profile. */
internal fun androidProfileModel(): Map<String, String> =
    jvmProfileModel() +
        mapOf(
            "targets" to "android, jvm, metadata",
            "source sets" to
                "androidHostTest, androidMain, commonMain, commonTest, jvmMain, jvmTest",
            "AGP plugin" to "true",
            "AGP classpath" to "true",
            "Android host task" to "true",
            "testAndroidHostTest JDK" to "17",
            "testAndroidHostTest XML" to "true",
        )

/** Reads the actual profile contract of the project the convention is applied to. */
internal fun Project.profileModel(testTasks: List<String>): Map<String, String> {
    val kotlin = extensions.getByType<KotlinMultiplatformExtension>()
    val jvmTest = tasks.named<Test>("jvmTest").get()
    val androidPluginClass = "com/android/build/gradle/api/KotlinMultiplatformAndroidPlugin.class"
    return buildMap {
        put(
            "targets",
            kotlin.targets.names
                .sorted()
                .joinToString(),
        )
        put(
            "source sets",
            kotlin.sourceSets.names
                .sorted()
                .joinToString(),
        )
        put(
            "AGP plugin",
            pluginManager.hasPlugin("com.android.kotlin.multiplatform.library").toString(),
        )
        put(
            "AGP classpath",
            (buildscript.classLoader.getResource(androidPluginClass) != null).toString(),
        )
        put("Android host task", ("testAndroidHostTest" in tasks.names).toString())
        put("JUnit Platform", (jvmTest.options is JUnitPlatformOptions).toString())
        for (task in testTasks) {
            val test = tasks.named<Test>(task).get()
            put(
                "$task JDK",
                test.javaLauncher
                    .get()
                    .metadata.languageVersion
                    .toString(),
            )
            put(
                "$task XML",
                test.reports.junitXml.required
                    .get()
                    .toString(),
            )
        }
    }
}
