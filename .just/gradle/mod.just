set working-directory := '../..'

[doc('Build the JVM library JAR and example distribution')]
build:
    ./gradlew :lib:jvmJar :examples:assemble

[doc('Build the Android AAR and run host tests')]
android:
    ./gradlew --continue verifyAndroidProfile

[doc('Install the pinned Android CLI and required Android SDK packages')]
android-sdk $purpose="build":
    #!/usr/bin/env bash
    set -euo pipefail
    sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Set ANDROID_HOME to the Android SDK directory}}
    catalog=gradle/libs.versions.toml
    platform=$(mise config get --file "$catalog" versions.android-compile-sdk)
    build_tools=$(mise config get --file "$catalog" versions.android-build-tools)
    packages=("platforms/android-$platform" "build-tools/$build_tools")
    if [[ "$purpose" == runtime ]]; then
        platform_tools=$(mise config get --file "$catalog" versions.android-platform-tools)
        packages+=("platform-tools@$platform_tools")
    fi

    mise install --locked android-cli
    cli_version=$(mise exec -- android --no-metrics --version)
    expected=$(mise config get --file mise.toml tools.android-cli.version)
    if [[ "$cli_version" != "$expected" ]]; then
        echo "Expected Android CLI $expected, got $cli_version. Check the existing Android CLI installation." >&2
        exit 1
    fi
    echo "Android CLI $cli_version uses SDK $sdk"
    mkdir -p "$sdk"
    for package in "${packages[@]}"; do
        mise exec -- android --no-metrics --sdk="$sdk" sdk install "$package"
    done
    echo "SDK packages available: ${packages[*]}"

[doc('Check the Android + JVM fixture and its published artifacts')]
android-fixture:
    ./gradlew --continue -PverifyAndroid verifyAndroidProfile
    ./gradlew --no-configuration-cache -PverifyAndroid -PverifyPublication verifyPublishedLibrary

[doc('Run the Android runtime smoke test on Google ApkSim')]
android-apksim:
    mise exec -- bash verification/run-apksim.sh

[doc('Check the public ABI against the profile baseline')]
api:
    ./gradlew :lib:checkKotlinAbi

[doc('Verify the staged publication in a separate Gradle build')]
consumer:
    ./gradlew --no-configuration-cache -PverifyPublication verifyPublishedLibrary

[doc('Generate Dokka HTML documentation')]
docs:
    ./gradlew :docs:dokkaGeneratePublicationHtml

[doc('Publish the development version to Maven Local')]
publish:
    ./gradlew :lib:publishToMavenLocal

[doc('Remove Gradle build outputs')]
clean:
    ./gradlew clean
