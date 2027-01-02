import groovy.json.JsonSlurper
import java.io.File
import java.util.zip.ZipFile

internal const val VERIFICATION_WORK_DIR = "tmp/verifyPublishedLibrary"

/** The version of the staged verification publication. */
internal const val VERIFICATION_VERSION = "0.0.0-verification"

internal fun verificationProfileName(android: Boolean): String =
    if (android) "android-jvm" else "jvm"

/**
 * Verifies that the identity of the publication describes the verified coordinates.
 *
 * The identity is written by the publication convention from the published coordinates, so a
 * mismatch reports that the producer published artifacts of different coordinates.
 */
internal fun verifyPublicationIdentity(
    identity: File,
    group: String,
    module: String,
    version: String,
) {
    val published = JsonSlurper().parse(identity).jsonObject()
    val coordinates = mapOf("group" to group, "artifact" to module, "version" to version)
    coordinates.forEach { (key, expected) ->
        check(published[key] == expected) {
            "The published identity $identity declares $key=${published[key]}, expected $expected."
        }
    }
}

/**
 * Verifies the published Maven artifacts of a producer module.
 *
 * The coordinates are the ones the producer publishes, so the verification does not depend on the
 * coordinates of the template's sample library.
 */
internal fun verifyPublishedArtifacts(
    repository: File,
    module: String,
    group: String,
    version: String,
    android: Boolean,
) {
    val groupPath = group.replace('.', '/')
    val moduleDirectory = repository.resolve("$groupPath/$module/$version")
    verifyPom(moduleDirectory, module, group, version)
    val variants =
        moduleDirectory
            .resolve("$module-$version.module")
            .readJson()
            .objects("variants")
    val metadataVariant = variants.single { it.usage() == "kotlin-metadata" }
    val metadataFile = metadataVariant.objects("files").single()["url"] as String
    val structure =
        ZipFile(moduleDirectory.resolve(metadataFile)).use { jar ->
            val entry =
                checkNotNull(jar.getEntry("META-INF/kotlin-project-structure-metadata.json"))
            jar.getInputStream(entry).reader().use { JsonSlurper().parse(it).jsonObject() }
        }
    val commonVariants =
        structure["projectStructure"]
            .jsonObject()
            .objects("variants")
            .filter { "commonMain" in (it["sourceSet"] as List<*>) }
            .map { it["name"] as String }
    val platforms =
        if (android) {
            mapOf(
                "jvm" to "jar",
                "android" to "aar",
            )
        } else {
            mapOf("jvm" to "jar")
        }
    for ((platform, extension) in platforms) {
        val target = "$module-$platform"
        val directory = repository.resolve("$groupPath/$target/$version")
        verifyPom(directory, target, group, version)
        val publishedVariants =
            directory
                .resolve("$target-$version.module")
                .readJson()
                .objects("variants")
        val archive = "$target-$version.$extension"
        for (usage in listOf("java-api", "java-runtime")) {
            check(
                variants.any { variant ->
                    variant.usage() == usage &&
                        (variant["available-at"] as? Map<*, *>)?.get("module") == target &&
                        (variant["name"] as? String)?.removeSuffix("-published") in commonVariants
                },
            ) { "Missing KMP metadata for $target ($usage)." }
            check(
                publishedVariants.any { variant ->
                    variant.usage() == usage &&
                        variant.objects("files").any { it["url"] == archive }
                },
            ) { "Missing $usage publication for $target." }
        }
        ZipFile(directory.resolve(archive)).use { zip ->
            val hasClasses =
                if (extension == "aar") {
                    zip.getEntry("classes.jar") != null
                } else {
                    zip.entries().asSequence().any { it.name.endsWith(".class") }
                }
            check(hasClasses) { "Missing compiled classes in $archive." }
        }
    }
}

private fun verifyPom(
    directory: File,
    module: String,
    group: String,
    version: String,
) {
    val file = directory.resolve("$module-$version.pom")
    val pom = file.xmlRoot()
    val coordinates =
        listOf("groupId", "artifactId", "version")
            .map { pom.getElementsByTagName(it).item(0)?.textContent }
    check(coordinates == listOf(group, module, version)) {
        "Unexpected Maven coordinates in $file: $coordinates"
    }
}

private fun File.readJson() = JsonSlurper().parse(this).jsonObject()

private fun Any?.jsonObject() = this as? Map<*, *> ?: error("Expected a JSON object.")

private fun Map<*, *>.objects(key: String) =
    (this[key] as? List<*>).orEmpty().map {
        it.jsonObject()
    }

private fun Map<*, *>.usage() = this["attributes"].jsonObject()["org.gradle.usage"]
