plugins {
    id("kmp-library-convention")
}

check(!pluginManager.hasPlugin("kmp-android-jvm-library-convention")) {
    "Apply only one KMP library profile."
}
