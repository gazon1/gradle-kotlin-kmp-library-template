plugins {
    id("jvm-example-tests")
}

dependencies {
    implementation(project(":lib"))
    testImplementation(kotlin("test"))
}
