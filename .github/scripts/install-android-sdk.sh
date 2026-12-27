if [ "$(cat gradle/library-profile.txt)" = android-jvm ]; then
    sdk=$(sed -n 's/^android-compile-sdk = "\([^"]*\)"$/\1/p' gradle/libs.versions.toml)
    tools=$(sed -n 's/^android-build-tools = "\([^"]*\)"$/\1/p' gradle/libs.versions.toml)
    test -n "$sdk"
    test -n "$tools"
    (set +o pipefail; yes | sdkmanager --licenses >/dev/null)
    sdkmanager --install "platforms;android-$sdk" "build-tools;$tools"
fi
