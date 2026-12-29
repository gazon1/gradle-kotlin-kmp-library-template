plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    id("kmp-android-jvm-library-convention")
}

group = "fixture"
