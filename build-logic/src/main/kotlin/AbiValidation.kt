import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

/**
 * Configures the Kotlin Gradle Plugin's ABI validation.
 *
 * The API is experimental, so every direct reference to `ExperimentalAbiValidation` and
 * `abiValidation` is isolated in this file. Consumer build files apply the shared profile
 * convention and never opt in themselves.
 */
@OptIn(ExperimentalAbiValidation::class)
internal fun KotlinMultiplatformExtension.configureAbiValidation() {
    abiValidation {
        keepLocallyUnsupportedTargets.set(false)
    }
}
