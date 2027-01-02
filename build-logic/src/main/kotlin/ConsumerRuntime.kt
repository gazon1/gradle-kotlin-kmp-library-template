import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.jvm.toolchain.JavaToolchainService
import java.io.File

/** The property that declares the Java runtime of the published consumer check. */
internal const val CONSUMER_JAVA_VERSION_PROPERTY: String = "consumerJavaVersion"

/**
 * The Java launcher of the declared consumer runtime.
 *
 * The declared runtime is the runtime of the producer build, unless a consumer Java version is
 * declared explicitly. The declaration always resolves to an installation, so the fingerprint of
 * the published artifacts describes the runtime the consumer build really runs on.
 */
internal fun Project.declaredConsumerJavaLauncher(): Provider<JavaLauncher> =
    providers
        .gradleProperty(CONSUMER_JAVA_VERSION_PROPERTY)
        .flatMap { version ->
            val toolchains =
                extensions.findByType(JavaToolchainService::class.java)
                    ?: error(
                        "Declaring -P$CONSUMER_JAVA_VERSION_PROPERTY requires a Java toolchain.",
                    )
            toolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(version)) }
        }

/** The Java version of the declared consumer runtime. */
internal fun Project.declaredConsumerJavaVersion(): Provider<String> =
    declaredConsumerJavaLauncher()
        .map {
            it.metadata.languageVersion
                .asInt()
                .toString()
        }.orElse(providers.provider { System.getProperty("java.version") })

/** The Java installation of the declared consumer runtime. */
internal fun Project.declaredConsumerJavaHome(): Provider<File> =
    declaredConsumerJavaLauncher()
        .map { it.metadata.installationPath.asFile }
        .orElse(providers.provider { File(System.getProperty("java.home")) })
