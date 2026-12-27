plugins {
    kotlin("jvm")
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}
requireLibraryTest("test")
