plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.example.consumer"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val libraryVersion = providers.gradleProperty("libraryVersion").get()
    implementation("com.example.library:android-library:$libraryVersion")
}
