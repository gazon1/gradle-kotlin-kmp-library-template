plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.dokka.plugin)
    implementation(libs.vanniktech.maven.publish)
    implementation(libs.knit.plugin)
    implementation(libs.detekt.plugin)
    implementation(libs.kover.plugin)
}

if (file("../gradle/library-profile.txt").readText().trim() == "android-jvm") {
    kotlin.sourceSets.named("main") {
        kotlin.srcDir("src/android/kotlin")
    }
    dependencies {
        implementation(libs.android.gradle.plugin)
    }
    gradlePlugin.plugins.register("androidLibrary") {
        id = "kotlin-android-convention"
        implementationClass = "KotlinAndroidConvention"
    }
}
