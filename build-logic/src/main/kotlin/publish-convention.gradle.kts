import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinMultiplatform
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import com.vanniktech.maven.publish.SourcesJar
import groovy.json.JsonOutput
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.jvm.tasks.Jar

plugins {
    `maven-publish`
    id("com.vanniktech.maven.publish")
}

tasks.register<Jar>(name = "dokkaJavadocJar") {
    group = "dokka"
    description = "Assembles a jar archive containing javadoc documentation."
    val javadocTask = tasks.named("dokkaGenerateModuleJavadoc")
    dependsOn(javadocTask)
    from("build/dokka-module/javadoc")
    archiveClassifier.set("javadoc")
}

// Strip source-set prefixes (commonMain/, jvmMain/, etc.) from KMP sources jars
tasks.withType<Jar>().matching { it.name.endsWith("SourcesJar") }.configureEach {
    eachFile {
        val prefixes =
            listOf("commonMain/", "jvmMain/", "jvmTest/", "commonTest/", "androidMain/")
        for (prefix in prefixes) {
            if (path.startsWith(prefix)) {
                path = path.removePrefix(prefix)
                break
            }
        }
    }
    includeEmptyDirs = false
}

val releaseCommit = providers.gradleProperty("releaseCommit")
val verificationRepository = providers.gradleProperty("verificationRepository")
val managedVerification = providers.gradleProperty("verifyPublication").isPresent
val verificationFixture =
    layout.projectDirectory.asFile == rootProject.file("verification/android-library")
if (managedVerification || verificationRepository.isPresent) {
    publishing.repositories.maven {
        name = "verification"
        url =
            if (managedVerification) {
                val includesAndroid =
                    providers.gradleProperty("verifyAndroid").isPresent ||
                        rootProject.file("gradle/library-profile.txt").readText().trim() ==
                        "android-jvm"
                val profile = verificationProfileName(includesAndroid)
                rootProject.layout.buildDirectory
                    .dir("$VERIFICATION_WORK_DIR/$profile/maven")
                    .get()
                    .asFile
                    .toURI()
            } else {
                uri(verificationRepository.get())
            }
    }
}
if (managedVerification) {
    tasks.withType<PublishToMavenRepository>().configureEach {
        dependsOn(":preparePublishedVerification")
    }
}

val groupId = project.group.toString()
val artifactId = project.name
val publicationVersion =
    if (managedVerification) {
        VERIFICATION_VERSION
    } else {
        project.version
            .toString()
    }

// The published coordinates are the single source of the Maven coordinates. A producer that
// publishes under a different artifact ID declares it before the convention is applied, because
// the Maven publication plugin accepts the coordinates only once.
val publishedCoordinates =
    extensions.findByType(PublishedCoordinates::class.java)
        ?: extensions.create("publishedCoordinates", PublishedCoordinates::class.java)
publishedCoordinates.group.convention(groupId)
publishedCoordinates.artifact.convention(artifactId)
publishedCoordinates.version.convention(publicationVersion)

tasks.register<ConsumerRuntimeFingerprint>("consumerRuntimeFingerprint") {
    group = "verification"
    description = "Declares the Gradle and Java runtime of the published artifacts."
    gradleVersion.set(project.gradle.gradleVersion)
    javaVersion.set(declaredConsumerJavaVersion())
    fingerprint.set(layout.buildDirectory.file("verification/runtime-fingerprint.txt"))
}

// The identity of the publication is read from the published coordinates, so it always describes
// the artifacts the publication carries.
val publicationIdentity =
    JsonOutput.toJson(
        mapOf(
            "group" to publishedCoordinates.group.get(),
            "artifact" to publishedCoordinates.artifact.get(),
            "version" to publishedCoordinates.version.get(),
        ),
    )
tasks.register("publicationIdentity") {
    val identity = publicationIdentity
    inputs.property("identity", identity)
    val identityFile = layout.buildDirectory.file("publication/identity.json")
    outputs.file(identityFile)
    doLast {
        identityFile.get().asFile.apply {
            parentFile.mkdirs()
            writeText(identity)
        }
    }
}

// https://vanniktech.github.io/gradle-maven-publish-plugin/
configure<MavenPublishBaseExtension> {
    if (releaseCommit.isPresent && !managedVerification && !verificationRepository.isPresent &&
        !verificationFixture
    ) {
        require(!publicationVersion.endsWith("-SNAPSHOT")) {
            "Central publication requires a release version"
        }
        signAllPublications()
        publishToMavenCentral(automaticRelease = false)
    }

    logger.debug(
        "{}:{}:{} - {}({})",
        project.group,
        project.name,
        version,
        project.name,
        project.description,
    )
    coordinates(
        publishedCoordinates.group.get(),
        publishedCoordinates.artifact.get(),
        publishedCoordinates.version.get(),
    )
    configure(
        KotlinMultiplatform(
            javadocJar = JavadocJar.Dokka("dokkaJavadocJar"),
            sourcesJar = SourcesJar.Sources(),
        ),
    )

    pom {
        name.set(project.name)
        description.set(project.description)
        url.set(providers.gradleProperty("pomUrl"))
        inceptionYear.set("2024")

        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/licenses/MIT")
            }
        }

        developers {
            developer {
                id = "yourusername"
                name.set("Your Name")
                url.set("https://github.com/yourusername")
            }
        }

        scm {
            connection.set(providers.gradleProperty("pomUrl").map { "scm:git:$it.git" })
            tag.set(releaseCommit)
            url.set(providers.gradleProperty("pomUrl"))
        }
    }
}
