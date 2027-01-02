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
    // A producer that hides failures must still fail the required report verification.
    ignoreFailures = providers.gradleProperty("ignoreFixtureFailures").isPresent
    val onlySkipped = providers.gradleProperty("onlySkippedFixtureTest").isPresent
    val xmlMode = providers.gradleProperty("fixtureXml").orNull
    filter {
        if (onlySkipped) {
            includeTestsMatching("fixture.SkippedTest")
        } else if (xmlMode != "mixedSkipped") {
            excludeTestsMatching("fixture.SkippedTest")
        }
    }
    val skipByPredicate = providers.gradleProperty("skipFixtureTestsByPredicate").isPresent
    onlyIf { !skipByPredicate }
    systemProperty("failFixtureTest", !providers.gradleProperty("passFixtureTests").isPresent)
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

            "skippedTests", "allSkipped" -> {
                """
                <testsuite name="fixture.FailingTest" tests="1" skipped="1" failures="0" errors="0">
                    <testcase name="skipped" classname="fixture.FailingTest"><skipped/></testcase>
                </testsuite>
                """.trimIndent()
            }

            "aggregate" -> {
                """
                <testsuites name="fixture" tests="1" skipped="0" failures="0" errors="0">
                    <testsuite name="fixture.FailingTest" tests="1" skipped="0" failures="0" errors="0">
                        <testcase name="passing" classname="fixture.FailingTest"/>
                    </testsuite>
                </testsuites>
                """.trimIndent()
            }

            "malformed" -> {
                """<testsuite name="fixture.FailingTest" tests="1" skipped="0"""
            }

            "mixedFailure", "mixedError" -> {
                val failure = xmlMode == "mixedFailure"
                val failures = if (failure) 1 else 0
                val errors = if (failure) 0 else 1
                val element = if (failure) "failure" else "error"
                """
                <testsuite name="fixture.FailingSuite" tests="1" skipped="0"
                           failures="$failures" errors="$errors">
                    <testcase name="broken" classname="fixture.FailingSuite"><$element/></testcase>
                </testsuite>
                """.trimIndent()
            }

            else -> {
                null
            }
        }
    if (replacement != null) {
        val suites =
            when (xmlMode) {
                "mixedReports" -> listOf("NoTests")
                "allSkipped" -> listOf("FailingTest", "SkippedTest")
                "mixedFailure", "mixedError" -> listOf("FailingSuite")
                else -> listOf("FailingTest")
            }
        val output = reports.junitXml.outputLocation
        doLast {
            val directory = output.get().asFile
            suites.forEach { suite ->
                directory.resolve("TEST-fixture.$suite.xml").writeText(replacement)
            }
        }
    }
}
