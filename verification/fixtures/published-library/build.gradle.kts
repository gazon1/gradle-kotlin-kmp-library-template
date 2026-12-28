plugins {
    base
}

// The publication convention stages the artifacts in this directory.
tasks.register("preparePublishedVerification") {
    delete(layout.buildDirectory.dir("tmp/verifyPublishedLibrary"))
}
