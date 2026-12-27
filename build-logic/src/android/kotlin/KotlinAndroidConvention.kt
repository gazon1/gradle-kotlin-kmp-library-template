import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.plugins.ExtensionAware
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

public class KotlinAndroidConvention : Plugin<Project> {
    override fun apply(project: Project) {
        with(project) {
            pluginManager.apply("kotlin-convention")
            pluginManager.apply("com.android.kotlin.multiplatform.library")
            val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
            extensions.configure<KotlinMultiplatformExtension> {
                (this as ExtensionAware)
                    .extensions
                    .configure<KotlinMultiplatformAndroidLibraryTarget> {
                        namespace = project.group.toString()
                        compileSdk =
                            catalog
                                .findVersion("android-compile-sdk")
                                .get()
                                .requiredVersion
                                .toInt()
                        minSdk = 23
                        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
                        withHostTest {}
                    }
                sourceSets.named("androidHostTest") {
                    dependencies {
                        implementation(kotlin("test-junit"))
                    }
                }
            }
            requireTestReports("testAndroidHostTest")
        }
    }
}
