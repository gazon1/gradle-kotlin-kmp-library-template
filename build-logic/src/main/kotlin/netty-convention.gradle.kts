import org.gradle.api.artifacts.VersionCatalogsExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    id("org.gradle.base")
}

pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
    val kmp = extensions.getByType<KotlinMultiplatformExtension>()
    val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

    val osName = providers.systemProperty("os.name").get().lowercase()
    val osArch = providers.systemProperty("os.arch").get().lowercase()

    kmp.sourceSets.getByName("jvmTest").dependencies {
        implementation(project.dependencies.platform(catalog.findLibrary("netty-bom").get()))

        when {
            osName.contains("linux") -> {
                val archClassifier =
                    if (osArch.contains("aarch64")) "linux-aarch_64" else "linux-x86_64"
                val epoll = catalog.findLibrary("netty-transport-native-epoll").get()
                runtimeOnly(project.dependencies.variantOf(epoll) { classifier(archClassifier) })
            }

            osName.contains("mac") -> {
                val archClassifier =
                    if (osArch.contains("aarch64")) "osx-aarch_64" else "osx-x86_64"
                val kqueue = catalog.findLibrary("netty-transport-native-kqueue").get()
                val dns = catalog.findLibrary("netty-resolver-dns-native-macos").get()
                runtimeOnly(project.dependencies.variantOf(kqueue) { classifier(archClassifier) })
                runtimeOnly(project.dependencies.variantOf(dns) { classifier(archClassifier) })
            }
        }
    }
}
