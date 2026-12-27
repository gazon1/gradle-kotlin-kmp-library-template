plugins {
    kotlin("jvm")
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}
requireTestReports("test")
