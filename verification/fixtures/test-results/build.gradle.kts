plugins {
    id("kmp-jvm-library-convention")
}

kotlin {
    sourceSets.jvmTest.dependencies {
        implementation(kotlin("test-junit5"))
        runtimeOnly("org.junit.platform:junit-platform-launcher")
    }
}

tasks.named<Test>("jvmTest") {
    enabled = !providers.gradleProperty("skipFixtureTests").isPresent
}
