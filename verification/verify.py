"""Run the template's build and published-artifact regression checks."""

import argparse
import json
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VERSION = "0.0.0-verification"


def gradle(*args, project=ROOT, wrapper=None, failure=None):
    wrapper = wrapper or project / "gradlew"
    print("Gradle", *args, flush=True)
    process = subprocess.run(
        [str(wrapper), "--console=plain", *args],
        check=False,
        cwd=project,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
    )
    print(process.stdout, flush=True)
    if failure:
        if process.returncode == 0 or any(message not in process.stdout for message in failure):
            raise AssertionError(f"Expected Gradle to fail with {failure}")
    else:
        process.check_returncode()


def check_test_suite(module, task, name):
    path = ROOT / module / "build" / "test-results" / task / f"TEST-{name}.xml"
    suite = ET.parse(path).getroot()
    assert int(suite.attrib["tests"]) > 0, path


def profiles(android):
    init = ("-I", str(ROOT / "verification" / "profiles.init.gradle"))
    if android:
        gradle(*init, "--continue", "-PverifyAndroid", ":android-library:build")
        for task in ("jvmTest", "testAndroidHostTest"):
            check_test_suite(
                "verification/android-library", task, "com.example.verification.ProfileProbeTest"
            )
        check_test_suite(
            "verification/android-library",
            "testAndroidHostTest",
            "com.example.verification.AndroidProfileProbeTest",
        )
    else:
        gradle(*init, "--continue", "build", ":koverXmlReport", ":koverHtmlReport")
        check_test_suite("lib", "jvmTest", "com.example.library.CalculatorTest")
        report = ET.parse(ROOT / "build/reports/kover/report.xml").getroot()
        covered_classes = {node.attrib["name"] for node in report.findall(".//class")}
        assert "com/example/library/Calculator" in covered_classes
        assert all(not name.startswith("com/example/library/examples/") for name in covered_classes)
        assert (ROOT / "build/reports/kover/html/index.html").is_file()


def check_metadata(repository, module, platforms):
    published = repository / "com/example/library" / module / VERSION
    assert (published / f"{module}-{VERSION}.pom").is_file()
    metadata = json.loads((published / f"{module}-{VERSION}.module").read_text())
    variants = metadata["variants"]
    metadata_jars = [
        published / file["url"]
        for variant in variants
        if variant["attributes"].get("org.gradle.usage") == "kotlin-metadata"
        for file in variant["files"]
    ]
    assert len(metadata_jars) == 1, f"Expected one KMP metadata JAR for {module}"
    with zipfile.ZipFile(metadata_jars[0]) as jar:
        structure = json.loads(jar.read("META-INF/kotlin-project-structure-metadata.json"))
    common_variants = {
        variant["name"]
        for variant in structure["projectStructure"]["variants"]
        if "commonMain" in variant["sourceSet"]
    }
    for platform, extension in platforms.items():
        component = f"{module}-{platform}"
        for usage in ("java-api", "java-runtime"):
            assert any(
                variant.get("available-at", {}).get("module") == component
                and variant["attributes"].get("org.gradle.usage") == usage
                and variant["name"].removesuffix("-published") in common_variants
                for variant in variants
            ), f"Missing {usage} variant for {component}"
        artifacts = published.parent.parent / component / VERSION
        for suffix in ("module", "pom", extension):
            artifact = artifacts / f"{component}-{VERSION}.{suffix}"
            assert artifact.is_file(), f"Missing {artifact}"


def consumer(android):
    with tempfile.TemporaryDirectory(prefix="kmp-published-") as directory:
        working = Path(directory)
        repository = working / "maven"
        fixture = working / "consumer"
        shutil.copytree(ROOT / "verification" / "consumer", fixture)
        (fixture / "gradle").mkdir()
        shutil.copy(ROOT / "gradle/libs.versions.toml", fixture / "gradle")
        coordinates = (
            f"-PverificationRepository={repository}",
            "-Pgroup=com.example.library",
            f"-Pversion={VERSION}",
        )
        publish = [":lib:publishAllPublicationsToVerificationRepository"]
        if android:
            publish = ["-PverifyAndroid", ":android-library:publishAllPublicationsToVerificationRepository"]
        gradle(*coordinates, *publish)
        if android:
            check_metadata(repository, "android-library", {"jvm": "jar", "android": "aar"})
        else:
            check_metadata(repository, "lib", {"jvm": "jar"})
        verify = ["--continue", "--no-configuration-cache", ":jvm:check"]
        if android:
            verify.extend(("-PverifyAndroid", ":android:compileDebugJavaWithJavac", ":android:verifyPublishedDependencies"))
        try:
            gradle(
                f"-PverificationRepository={repository}",
                f"-PlibraryVersion={VERSION}",
                *verify,
                project=fixture,
                wrapper=ROOT / "gradlew",
            )
            results = list((fixture / "jvm/build/test-results/test").glob("TEST-*.xml"))
            assert results and int(ET.parse(results[0]).getroot().attrib["tests"]) > 0
        finally:
            profile = "android-jvm" if android else "jvm"
            for location in ("test-results", "reports/tests"):
                reports = fixture / "jvm/build" / location
                if reports.is_dir():
                    destination = ROOT / "build/consumer-reports" / profile / location
                    shutil.copytree(reports, destination, dirs_exist_ok=True)


def replace_once(path, contents, expected, replacement):
    matches = contents.count(expected)
    if matches != 1:
        raise ValueError(f"{path}: expected exactly one match for {expected!r}, found {matches}")
    return contents.replace(expected, replacement, 1)


def negative():
    with tempfile.TemporaryDirectory(prefix="kmp-gradle-regressions-") as directory:
        project = Path(directory)
        for name in {
            item for item in subprocess.check_output(
                ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"],
                cwd=ROOT,
                text=True,
            ).split("\0") if item and (ROOT / item).is_file()
        }:
            destination = project / name
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(ROOT / name, destination)

        check = (":lib:check", "-x", ":lib:spotlessCheck")
        gradle(*check, "-x", ":lib:jvmTest", project=project, failure=(
            ":lib:verifyJvmTestResults FAILED", "Missing required JUnit XML test results",
        ))

        # Read each deliberate edit and compile the fixture in this build.
        uncached = ("--no-build-cache", "--no-watch-fs")
        source = project / "lib/src/commonMain/kotlin/com/example/library/Calculator.kt"
        original = source.read_text()
        source.write_text(replace_once(source, original, "public fun add(", "public fun sum("))
        gradle(*uncached, ":lib:checkKotlinAbi", project=project, failure=(
            ":lib:checkKotlinAbi FAILED", "Calculator", "add",
        ))
        source.write_text(original)

        test = project / "lib/src/jvmTest/kotlin/com/example/library/CalculatorJvmTest.kt"
        original_test = test.read_text()
        test.write_text(replace_once(
            test,
            original_test,
            'calculator.formatResult(0.0, 2) shouldBe "0.00"',
            'calculator.formatResult(0.0, 2) shouldBe "deliberate failure"',
        ))
        gradle(*uncached, *check, project=project, failure=(
            "There were failing tests", "CalculatorJvmTest",
        ))
        failure_report = (
            project / "lib/build/test-results/jvmTest/TEST-com.example.library.CalculatorJvmTest.xml"
        )
        assert ET.parse(failure_report).find(".//failure") is not None
        test.write_text(original_test)

        build = project / "lib/build.gradle.kts"
        script = replace_once(
            build,
            build.read_text(),
            '    id("kmp-jvm-library-convention")',
            '    id("org.jetbrains.kotlin.multiplatform")\n'
            '    id("kmp-jvm-library-convention") apply false',
        )
        marker = "kotlin {\n    sourceSets {"
        script = replace_once(
            build,
            script,
            marker,
            'kotlin.compilerOptions.freeCompilerArgs.add("-opt-in=com.example.library.BeforeProfile")\n'
            'apply(plugin = "kmp-jvm-library-convention")\n'
            'kotlin.compilerOptions.freeCompilerArgs.add("-opt-in=com.example.library.AfterProfile")\n\n'
            + marker,
        )
        build.write_text(script)
        source.write_text(original + """
@RequiresOptIn
internal annotation class BeforeProfile

@RequiresOptIn
internal annotation class AfterProfile

@BeforeProfile
@AfterProfile
internal fun requiresBothCompilerArguments() = Unit

internal fun useCompilerArguments() = requiresBothCompilerArguments()
""")
        gradle(*uncached, ":lib:compileKotlinJvm", project=project)

        root_build = project / "build.gradle.kts"
        script = replace_once(
            root_build,
            root_build.read_text(),
            '    kover(project(":lib"))',
            '    kover(project(":lib"))\n    kover(project(":examples"))',
        )
        root_build.write_text(script)
        gradle(*uncached, ":koverVerify", project=project, failure=(
            "Production coverage must aggregate only :lib.",
        ))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("profiles", "consumer", "negative"))
    parser.add_argument("--android", action="store_true")
    args = parser.parse_args()
    if args.action == "negative":
        negative()
    elif args.action == "profiles":
        profiles(args.android)
    else:
        consumer(args.android)
