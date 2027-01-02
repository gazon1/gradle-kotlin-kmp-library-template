import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.util.Properties

private const val CATALOG_PATH = "gradle/libs.versions.toml"
private const val BUILD_LOGIC_SETTINGS = "build-logic/settings.gradle.kts"
private const val USE_CATALOG =
    "Declare the version in $CATALOG_PATH and use the corresponding libs alias."

/** Checks the repository's version ownership rules without resolving dependencies. */
internal abstract class VerifyDependencyVersionPolicy : DefaultTask() {
    @get:Internal
    abstract val repository: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val buildFiles: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val root = repository.get().asFile
        val files = buildFiles.files.associateBy { it.relativeTo(root).invariantSeparatorsPath }
        val problems = mutableListOf<String>()

        if (CATALOG_PATH !in files) {
            problems.add("$CATALOG_PATH: the root Version Catalog is required.")
        }
        files.keys
            .filter { it.endsWith(".versions.toml") && it != CATALOG_PATH }
            .sorted()
            .forEach {
                problems.add(
                    "$it: additional Version Catalog. Keep versions in $CATALOG_PATH.",
                )
            }
        if (BUILD_LOGIC_SETTINGS !in files) {
            problems.add(
                "$BUILD_LOGIC_SETTINGS: import $CATALOG_PATH using from(files(\"../$CATALOG_PATH\")).",
            )
        }

        for ((fileName, file) in files.toSortedMap()) {
            when {
                fileName.endsWith(".gradle.kts") || fileName.endsWith(".gradle") -> {
                    problems += checkScript(fileName, file.readText())
                }

                fileName.endsWith("gradle.properties") -> {
                    val properties = Properties()
                    file.reader().use { properties.load(it) }
                    val versionKeys =
                        properties.stringPropertyNames().filter {
                            it != "version" && versionProperty.containsMatchIn(it)
                        }
                    for (key in versionKeys.sorted()) {
                        problems.add("$fileName: alternate version property `$key`. $USE_CATALOG")
                    }
                }
            }
        }
        check(
            problems.isEmpty(),
        ) { problems.joinToString("\n", "Dependency version policy violations:\n") }
    }
}

private val versionProperty = Regex("""(?i)(?:^version[._-]|[._-]version[._-]|version$)""")
private val buildLogicImport by lazy {
    scriptTokens("""versionCatalogs { create("libs") { from(files("../$CATALOG_PATH")) } }""")
        .map { it.text }
}
private val dependencyCalls =
    setOf(
        "implementation",
        "api",
        "compileOnly",
        "compileOnlyApi",
        "runtimeOnly",
        "classpath",
        "platform",
        "enforcedPlatform",
        "annotationProcessor",
        "kapt",
        "ksp",
        "kover",
    )
private val scopedDependencies = listOf("Implementation", "Api", "CompileOnly", "RuntimeOnly")
private val pluginCalls = setOf("id", "kotlin")
private val namedArguments = setOf("group", "name")
private val argumentBoundaries = setOf(")", "(", "{", "}", ";")
private val modulePart = Regex("""[\w.\-${'$'}{}]+""")

private fun checkScript(
    fileName: String,
    source: String,
): List<String> {
    val tokens = scriptTokens(source)
    val problems = mutableListOf<String>()

    fun problem(
        index: Int,
        description: String,
        advice: String = USE_CATALOG,
    ) {
        val offset = tokens[index].offset
        val line = source.take(offset).count { it == '\n' } + 1
        val declaration =
            source
                .lineSequence()
                .drop(line - 1)
                .first()
                .trim()
        problems.add("$fileName:$line: $description: `$declaration`. $advice")
    }

    val catalogs = tokens.indices.filter { tokens[it].text == "versionCatalogs" }
    if (fileName == BUILD_LOGIC_SETTINGS) {
        val start = catalogs.singleOrNull()
        if (start == null ||
            tokens.drop(start).take(buildLogicImport.size).map { it.text } != buildLogicImport
        ) {
            problems.add("$fileName: import $CATALOG_PATH using from(files(\"../$CATALOG_PATH\")).")
        }
    } else {
        catalogs.forEach {
            problem(
                it,
                "manual Version Catalog declaration",
                "Use the root catalog at $CATALOG_PATH.",
            )
        }
    }

    fun token(index: Int) = tokens.getOrNull(index)?.text
    for ((index, part) in tokens.withIndex()) {
        val name = part.text
        if (name == "version") {
            val previous = tokens.getOrNull(index - 1)
            val afterPluginCall = previous?.text == ")" && token(index - 4) in pluginCalls
            val afterPluginString = previous?.stringValue != null && token(index - 2) == "id"
            val afterDottedPluginCall =
                previous?.text == "." && token(index - 2) == ")" && token(index - 5) in pluginCalls
            if (afterPluginCall || afterPluginString || afterDottedPluginCall) {
                problem(index, "inline plugin version")
            }
        }

        val isDependencyCall = name in dependencyCalls || scopedDependencies.any(name::endsWith)
        val argument = if (token(index + 1) == "(") index + 2 else index + 1
        val coordinate =
            when {
                isDependencyCall || name == "useModule" -> {
                    tokens.getOrNull(argument)?.stringValue
                }

                name == "add" && token(index + 1) == "(" && token(index + 3) == "," -> {
                    tokens.getOrNull(index + 4)?.stringValue
                }

                else -> {
                    null
                }
            }
        if (coordinate != null && hasVersion(fileName, name, coordinate)) {
            problem(index, "inline dependency version")
        }
        if (name == "useVersion" && tokens.getOrNull(argument)?.stringValue != null) {
            problem(index, "inline plugin version")
        }
        if (name == "kotlin" && token(index + 1) == "(" &&
            token(index + 3) == "," && token(index + 4) != ")"
        ) {
            problem(index, "explicit Kotlin helper dependency version")
        }
        if (isDependencyCall && token(argument) in namedArguments) {
            val overridesVersion =
                tokens
                    .subList(argument, tokens.size)
                    .asSequence()
                    .takeWhile { it.text !in argumentBoundaries }
                    .zipWithNext()
                    .any { (key, separator) ->
                        (key.text == "version" || key.stringValue == "version") &&
                            separator.text in setOf("=", ":")
                    }
            if (overridesVersion) {
                problem(index, "inline dependency version")
            }
        }
    }
    return problems
}

private fun hasVersion(
    fileName: String,
    call: String,
    coordinate: String,
): Boolean {
    val parts = coordinate.split(':', limit = 4)
    if (parts.size < 3 || parts[2].isEmpty() ||
        !parts.take(2).all(modulePart::matches)
    ) {
        return false
    }
    val ownPublication =
        fileName in
            setOf(
                "verification/consumer/jvm/build.gradle.kts",
                "verification/consumer/android/build.gradle.kts",
                "verification/fixtures/published-library/verification/consumer/jvm/build.gradle.kts",
            ) && parts == listOf("\$groupId", "\$module", "\$libraryVersion")
    val forwardedPluginVersion = call == "useModule" && parts[2] == "\${requested.version}"
    return !ownPublication && !forwardedPluginVersion
}

private data class ScriptToken(
    val text: String,
    val offset: Int,
) {
    val stringValue: String?
        get() =
            if (text.startsWith("\"") || text.startsWith("'")) {
                text.removeSurrounding("\"\"\"").let {
                    if (it == text) text.substring(1, text.length - 1) else it
                }
            } else {
                null
            }
}

// Tokenize the declaration forms above. Quoted examples are single tokens, not executable DSL.
private val scriptToken =
    Regex(
        "(?s)//[^\\r\\n]*|/\\*|\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|[\\w]+|[^\\s]",
    )
private val commentBoundary = Regex("""/\*|\*/""")

private fun scriptTokens(source: String): List<ScriptToken> =
    buildList {
        var cursor = 0
        while (cursor < source.length) {
            val match = scriptToken.find(source, cursor) ?: break
            cursor = match.range.last + 1
            when {
                match.value == "/*" -> {
                    var depth = 1
                    while (depth > 0) {
                        val boundary = commentBoundary.find(source, cursor)
                        if (boundary == null) {
                            cursor = source.length
                            break
                        }
                        cursor = boundary.range.last + 1
                        depth += if (boundary.value == "/*") 1 else -1
                    }
                }

                !match.value.startsWith("//") -> {
                    add(ScriptToken(match.value, match.range.first))
                }
            }
        }
    }
