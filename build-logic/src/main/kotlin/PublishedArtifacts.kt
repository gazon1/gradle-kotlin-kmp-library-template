import java.io.File
import java.util.zip.ZipFile

internal const val VERIFICATION_GROUP = "com.example.library"
internal const val VERIFICATION_VERSION = "0.0.0-verification"
internal const val VERIFICATION_WORK_DIR = "tmp/verifyPublishedLibrary"

internal fun verificationProfileName(android: Boolean): String =
    if (android) "android-jvm" else "jvm"

/**
 * Checks that the staged publication contains every artifact a consumer needs.
 *
 * The independent consumer proves that the publication resolves, selects the expected variant,
 * and compiles against it. This check only confirms that every published module is complete,
 * including the Kotlin metadata of the root module and the archive of every published platform.
 */
internal fun verifyPublishedArtifacts(
    repository: File,
    module: String,
    android: Boolean,
) {
    val groupPath = VERIFICATION_GROUP.replace('.', '/')
    verifyPublishedModule(repository, groupPath, module, "jar", kotlinMetadata = true)
    verifyPublishedModule(repository, groupPath, "$module-jvm", "jar")
    if (android) {
        verifyPublishedModule(repository, groupPath, "$module-android", "aar")
    }
}

private fun verifyPublishedModule(
    repository: File,
    groupPath: String,
    module: String,
    extension: String,
    kotlinMetadata: Boolean = false,
) {
    val directory = repository.resolve("$groupPath/$module/$VERIFICATION_VERSION")
    val pom = directory.resolve("$module-$VERIFICATION_VERSION.pom")
    check(pom.isFile) { "Missing the POM of $module: $pom" }
    verifyCoordinates(pom, module)
    val metadata = directory.resolve("$module-$VERIFICATION_VERSION.module")
    check(metadata.isFile) { "Missing the Gradle Module Metadata of $module: $metadata" }
    val archive = directory.resolve("$module-$VERIFICATION_VERSION.$extension")
    check(archive.isFile) { "Missing the archive of $module: $archive" }
    if (kotlinMetadata) {
        ZipFile(archive).use { zip ->
            check(zip.getEntry("META-INF/kotlin-project-structure-metadata.json") != null) {
                "The Kotlin metadata archive of $module has no project structure metadata."
            }
        }
    }
}

private fun verifyCoordinates(
    pom: File,
    module: String,
) {
    val root = pom.xmlRoot()
    val coordinates =
        listOf("groupId", "artifactId", "version")
            .map { root.getElementsByTagName(it).item(0)?.textContent }
    check(coordinates == listOf(VERIFICATION_GROUP, module, VERIFICATION_VERSION)) {
        "Unexpected Maven coordinates in $pom: $coordinates"
    }
}
