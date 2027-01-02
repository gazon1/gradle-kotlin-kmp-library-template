plugins {
    id("kmp-jvm-library-convention")
    id("dokka-convention")
}

// The Maven artifact ID of this producer differs from its Gradle project name. The publication
// plugin accepts the coordinates only once, so the published coordinates model is declared
// before the publication convention is applied.
extensions.create<PublishedCoordinates>("publishedCoordinates").artifact.set("renamed-library")

apply(plugin = "publish-convention")

// A test-only switch that lets the regression prove that the verification fails when the model
// of the producer disagrees with the artifacts the producer published.
if (providers.gradleProperty("stalePublishedArtifact").isPresent) {
    extensions.getByType<PublishedCoordinates>().artifact.set("lib")
}
