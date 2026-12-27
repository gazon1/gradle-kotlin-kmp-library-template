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
    if (xmlMode == "empty") {
        val report = reports.junitXml.outputLocation.file("TEST-fixture.FailingTest.xml")
        doLast { report.get().asFile.writeText("") }
    }
}
