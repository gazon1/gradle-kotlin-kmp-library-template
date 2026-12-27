if [ "${ANDROID_SDK_REQUIRED:-}" = true ] || [ "$(cat gradle/library-profile.txt)" = android-jvm ]; then
    sdk=$(sed -n 's/^android-compile-sdk = "\([^"]*\)"$/\1/p' gradle/libs.versions.toml)
    tools=$(sed -n 's/^android-build-tools = "\([^"]*\)"$/\1/p' gradle/libs.versions.toml)
    test -n "$sdk"
    test -n "$tools"
    sdkmanager_path=$(command -v sdkmanager || true)
    if [ -z "$sdkmanager_path" ]; then
        sdkmanager_path="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}/cmdline-tools/latest/bin/sdkmanager"
        if [ ! -x "$sdkmanager_path" ]; then
            echo "Android SDK command-line tools are missing. Install sdkmanager or set ANDROID_HOME." >&2
            exit 1
        fi
    fi
    (set +o pipefail; yes | "$sdkmanager_path" --licenses >/dev/null)
    "$sdkmanager_path" --install "platforms;android-$sdk" "build-tools;$tools" platform-tools
fi
