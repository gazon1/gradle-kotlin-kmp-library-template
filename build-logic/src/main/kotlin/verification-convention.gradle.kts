// The profile model is captured during configuration. The library projects are evaluated first so
// that the verification tasks keep plain, relocatable inputs and stay compatible with the
// Gradle configuration cache.
evaluationDependsOn(":lib")

val libraryProfile = file("gradle/library-profile.txt").readText().trim()
val androidLibrary = libraryProfile == "android-jvm"
val androidFixture = providers.gradleProperty("verifyAndroid").isPresent
val includesAndroid = androidLibrary || androidFixture
val libraryModel = if (androidLibrary) androidProfileModel() else jvmProfileModel()
val jvmLibraryModel = libraryModel.filterKeys { !it.startsWith("testAndroidHostTest ") }

val lib = project(":lib")
// The production identity of the coverage boundary is derived from the modules themselves, so
// renaming the sample package or classes does not weaken the check.
val productionSourceFiles = lib.productionSources()
val nonProductionSourceFiles =
    rootProject.subprojects
        .filter { it.path != lib.path }
        .flatMap { it.productionSources() }
val libJvmModel = lib.profileModel(listOf("jvmTest"))
val libAndroidModel =
    if (androidLibrary) {
        lib.profileModel(listOf("jvmTest", "testAndroidHostTest"))
    } else {
        null
    }
val fixtureModel =
    if (androidFixture) {
        evaluationDependsOn(":android-library")
        project(":android-library").profileModel(listOf("jvmTest", "testAndroidHostTest"))
    } else {
        null
    }

tasks.register<VerifyProfile>("verifyJvmProfile") {
    group = "verification"
    description = "Verifies JVM tests and production coverage for the library profile."
    dependsOn(
        ":lib:verifyJvmTestResults",
        ":examples:verifyTestResults",
        ":verifyDependencyVersionPolicy",
        ":koverVerify",
        ":koverXmlReport",
        ":koverHtmlReport",
    )
    if (!androidLibrary && !providers.gradleProperty("ciProfileLanes").isPresent) {
        dependsOn(":build", ":lib:build", ":examples:build", ":docs:build")
    }
    expectedModel.set(jvmLibraryModel)
    actualModel.set(libJvmModel)
    productionSources.from(productionSourceFiles)
    nonProductionSources.from(nonProductionSourceFiles)
    coverageXml.set(layout.buildDirectory.file("reports/kover/report.xml"))
    coverageHtml.set(layout.buildDirectory.file("reports/kover/html/index.html"))
}

if (includesAndroid) {
    tasks.register<VerifyProfile>("verifyAndroidProfile") {
        group = "verification"
        description =
            "Verifies the Android target and requires successful Android host test reports."
        if (androidFixture) {
            dependsOn(
                ":android-library:build",
                ":android-library:verifyJvmTestResults",
                ":android-library:verifyTestAndroidHostTestResults",
            )
            expectedModel.set(jvmLibraryModel.mapKeys { ":lib ${it.key}" } + androidProfileModel())
            actualModel.set(libJvmModel.mapKeys { ":lib ${it.key}" } + fixtureModel!!)
        } else {
            dependsOn(
                ":lib:assembleAndroidMain",
                ":lib:verifyJvmTestResults",
                ":lib:verifyTestAndroidHostTestResults",
            )
            expectedModel.set(androidProfileModel())
            actualModel.set(libAndroidModel!!)
        }
    }
}

// The build logic is an included build of the template. A project that applies the convention
// without that included build has no regression task to depend on.
val regressionBuild = gradle.includedBuilds.find { it.name == "build-logic" }
tasks.register("verifyRegressions") {
    group = "verification"
    description = "Runs the Gradle TestKit regression fixtures."
    if (regressionBuild != null) {
        dependsOn(regressionBuild.task(":test"))
    }
}

if (providers.gradleProperty("verifyPublication").isPresent) {
    // The producer is the module of the verified profile. The Maven artifact ID is the one the
    // producer publishes, which the published coordinates model reports.
    val producer = project(if (androidFixture) ":android-library" else ":lib")
    evaluationDependsOn(producer.path)
    val coordinates =
        producer.extensions.findByType(PublishedCoordinates::class.java)
            ?: error("${producer.path} does not apply publish-convention.")
    val publish = "${producer.path}:publishAllPublicationsToVerificationRepository"
    val profile = verificationProfileName(includesAndroid)
    val work = layout.buildDirectory.dir("$VERIFICATION_WORK_DIR/$profile")
    val consumerReports = layout.buildDirectory.dir("consumer-reports/$profile")
    val verifyPublished =
        tasks.register<VerifyPublishedLibrary>("verifyPublishedLibrary") {
            group = "verification"
            description = "Verifies Maven artifacts and builds the standalone consumer fixture."
            dependsOn(
                publish,
                "${producer.path}:consumerRuntimeFingerprint",
                "${producer.path}:publicationIdentity",
            )
            android.set(includesAndroid)
            artifact.set(coordinates.artifact)
            mavenGroup.set(coordinates.group)
            version.set(coordinates.version)
            repository.set(work.map { it.dir("maven") })
            runtimeFingerprint.set(
                producer.layout.buildDirectory.file("verification/runtime-fingerprint.txt"),
            )
            publicationIdentity.set(
                producer.layout.buildDirectory.file("publication/identity.json"),
            )
            consumerSources.set(layout.projectDirectory.dir("verification/consumer"))
            catalog.set(layout.projectDirectory.file("gradle/libs.versions.toml"))
            installation.set(gradle.gradleHomeDir)
            userHome.set(gradle.gradleUserHomeDir)
            reports.set(consumerReports)
            gradleVersion.set(gradle.gradleVersion)
            javaVersion.set(producer.declaredConsumerJavaVersion())
            javaHome.fileProvider(producer.declaredConsumerJavaHome())
        }
    val cleanup =
        tasks.register<Delete>("cleanPublishedVerification") {
            mustRunAfter(publish, verifyPublished)
            delete(work)
        }
    tasks.register<Delete>("preparePublishedVerification") {
        delete(work, consumerReports)
        finalizedBy(cleanup)
    }
}
