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
afterEvaluate {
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
}

val releaseCommit = providers.gradleProperty("releaseCommit")
val verificationRepository = providers.gradleProperty("verificationRepository")
val managedVerification = providers.gradleProperty("verifyPublication").isPresent
val verificationFixture =
    layout.projectDirectory.asFile
        .toPath()
        .startsWith(rootProject.file("verification").toPath())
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

val groupId = if (managedVerification) VERIFICATION_GROUP else project.group.toString()
val artifactId = project.name
val publicationVersion =
    if (managedVerification) {
        VERIFICATION_VERSION
    } else {
        project.version
            .toString()
    }
val publicationIdentity =
    JsonOutput.toJson(
        mapOf("group" to groupId, "artifact" to artifactId, "version" to publicationVersion),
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
    coordinates(groupId, artifactId, publicationVersion)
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
                id.set(providers.gradleProperty("pomDeveloperId"))
                name.set(providers.gradleProperty("pomDeveloperName"))
                url.set(providers.gradleProperty("pomUrl"))
            }
        }

        scm {
            connection.set(providers.gradleProperty("pomUrl").map { "scm:git:$it.git" })
            tag.set(releaseCommit)
            url.set(providers.gradleProperty("pomUrl"))
        }
    }
}
