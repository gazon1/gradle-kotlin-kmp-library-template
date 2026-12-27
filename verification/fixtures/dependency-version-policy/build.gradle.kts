plugins {
    `java-library`
    id("dependency-version-policy")
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(libs.kotest.assertions.core)
    implementation(platform(libs.netty.bom))
    runtimeOnly("io.netty:netty-handler")
    testImplementation(gradleTestKit())
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(17))
}
