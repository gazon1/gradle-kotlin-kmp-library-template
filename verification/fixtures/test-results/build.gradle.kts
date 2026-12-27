plugins {
    id("kmp-jvm-library-convention")
}

kotlin {
    sourceSets.jvmTest.dependencies {
        implementation(kotlin("test-junit5"))
        runtimeOnly(libs.junit.platform.launcher)
    }
}

tasks.named<Test>("jvmTest") {
    enabled = !providers.gradleProperty("skipFixtureTests").isPresent
    val onlySkipped = providers.gradleProperty("onlySkippedFixtureTest").isPresent
    filter {
        if (onlySkipped) {
            includeTestsMatching("fixture.SkippedTest")
        } else {
            excludeTestsMatching("fixture.SkippedTest")
        }
    }
    val skipByPredicate = providers.gradleProperty("skipFixtureTestsByPredicate").isPresent
    onlyIf { !skipByPredicate }
    systemProperty("failFixtureTest", !providers.gradleProperty("passFixtureTests").isPresent)
    val xmlMode = providers.gradleProperty("fixtureXml").orNull
    reports.junitXml.required.set(xmlMode != "missing")
    val replacement =
        when (xmlMode) {
            "empty" -> {
                ""
            }

            "zeroTests", "mixedReports" -> {
                """
                <testsuite name="fixture.FailingTest" tests="0" skipped="0" failures="0" errors="0"/>
                """.trimIndent()
            }

            "skippedTests" -> {
                """
                <testsuite name="fixture.FailingTest" tests="1" skipped="1" failures="0" errors="0">
                    <testcase name="skipped" classname="fixture.FailingTest"><skipped/></testcase>
                </testsuite>
                """.trimIndent()
            }

            else -> {
                null
            }
        }
    if (replacement != null) {
        val name =
            if (xmlMode == "mixedReports") {
                "TEST-fixture.NoTests.xml"
            } else {
                "TEST-fixture.FailingTest.xml"
            }
        val report = reports.junitXml.outputLocation.file(name)
        doLast { report.get().asFile.writeText(replacement) }
    }
}
