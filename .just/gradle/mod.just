set working-directory := '../..'

[doc('Build the JVM library JAR and example distribution')]
build:
    gradle :lib:jvmJar :examples:assemble

[doc('Build the Android AAR and run host tests')]
android:
    gradle --continue verifyAndroidProfile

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
    gradle --continue -PverifyAndroid verifyAndroidProfile
    gradle --no-configuration-cache -PverifyAndroid -PverifyPublication verifyPublishedLibrary

[doc('Run the Android runtime smoke test on Google ApkSim')]
android-apksim:
    mise exec -- "{{ just_executable() }}" gradle::_android-apksim-prepare
    mise exec -- "{{ just_executable() }}" gradle::_android-apksim-build
    mise exec -- "{{ just_executable() }}" gradle::_android-apksim-run

[private]
_android-apksim-prepare:
    #!/usr/bin/env bash
    set -euo pipefail

    reports=build/reports/android-apksim
    rm -rf "$reports"
    mkdir -p "$reports"
    if [[ "$(uname -sm)" != "Linux x86_64" ]]; then
        echo 'This ApkSim smoke command requires Linux x86_64.' >&2
        exit 1
    fi
    command -v android >/dev/null || {
        echo 'Run just android-sdk runtime to install Google Android CLI and the SDK packages.' >&2
        exit 1
    }

    sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
    adb="$sdk/platform-tools/adb"
    if [[ -z "$sdk" || ! -x "$adb" ]]; then
        echo 'Set ANDROID_HOME to the Android SDK and run just android-sdk runtime to install adb.' >&2
        exit 1
    fi

    if ! {
        ANDROID_CLI_APKSIM=1 android --no-metrics --version &&
        timeout 5m env ANDROID_CLI_APKSIM=1 android --no-metrics apksim -- version
    } >"$reports/versions.log" 2>&1; then
        cat "$reports/versions.log" >&2
        echo 'Google ApkSim is unavailable. Check the Android CLI version in mise.toml and run just android-sdk runtime.' >&2
        exit 1
    fi
    cat "$reports/versions.log"
    if [[ -n "${APKSIM_EXPECTED_VERSION:-}" ]] &&
        ! grep -Fq "droidsim $APKSIM_EXPECTED_VERSION (" "$reports/versions.log"; then
        echo "Expected Google ApkSim $APKSIM_EXPECTED_VERSION. See $reports/versions.log." >&2
        exit 1
    fi

[private]
_android-apksim-build:
    echo 'Building the Android instrumentation APK'
    gradle -PverifyAndroid -PverifyAndroidRuntime :android-library:assembleAndroidDeviceTest

[private]
_android-apksim-run:
    #!/usr/bin/env bash
    set -euo pipefail

    reports=build/reports/android-apksim
    sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
    export APKSIM_ADB="$sdk/platform-tools/adb"
    export ANDROID_CLI_APKSIM=1
    port=${APKSIM_PORT:-5587}
    export APKSIM_SERIAL="127.0.0.1:$port"
    instance="gradle-kmp-smoke-$$"
    apksim_pid=''
    connected=false

    fail() {
        echo "$*" >&2
        exit 1
    }

    cleanup() {
        local status=$?
        if [[ "$connected" == true ]]; then
            timeout 5 "$APKSIM_ADB" -s "$APKSIM_SERIAL" logcat -d >"$reports/logcat.log" 2>&1 || true
            timeout 5 "$APKSIM_ADB" disconnect "$APKSIM_SERIAL" >>"$reports/adb.log" 2>&1 || true
        fi
        if [[ -n "$apksim_pid" ]]; then
            kill -TERM -- "-$apksim_pid" 2>/dev/null || true
            wait "$apksim_pid" 2>/dev/null || true
        fi
        if ! timeout 15 android --no-metrics apksim -- reset "$instance" >"$reports/cleanup.log" 2>&1; then
            cat "$reports/cleanup.log" >&2
            exit 1
        fi
        exit "$status"
    }

    trap cleanup EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    : > "$reports/adb.log"
    setsid android --no-metrics apksim -- adbd --headless --no-register --instance "$instance" --port "$port" \
        >"$reports/apksim.log" 2>&1 &
    apksim_pid=$!

    for _ in {1..30}; do
        if ! kill -0 "$apksim_pid" 2>/dev/null; then
            cat "$reports/apksim.log" >&2
            fail "ApkSim stopped before opening $APKSIM_SERIAL."
        fi
        if grep -Fq "DROIDSIM-ADBD listening port=$port serial=$APKSIM_SERIAL" "$reports/apksim.log"; then
            timeout 3 "$APKSIM_ADB" connect "$APKSIM_SERIAL" >>"$reports/adb.log" 2>&1 || true
            if [[ "$(timeout 3 "$APKSIM_ADB" -s "$APKSIM_SERIAL" get-state 2>>"$reports/adb.log")" == device ]]; then
                connected=true
                break
            fi
        fi
        sleep 1
    done
    [[ "$connected" == true ]] || fail "ApkSim did not become available at $APKSIM_SERIAL. See $reports."

    "{{ just_executable() }}" gradle::_android-apksim-device-info "$APKSIM_ADB" "$APKSIM_SERIAL"
    "{{ just_executable() }}" gradle::_android-apksim-test "$APKSIM_SERIAL"

[private]
_android-apksim-device-info adb serial:
    #!/usr/bin/env bash
    set -euo pipefail
    {
        "{{adb}}" devices -l
        for property in ro.build.version.sdk ro.build.version.release ro.product.cpu.abi ro.product.device; do
            value=$(timeout 5 "{{adb}}" -s "{{serial}}" shell getprop "$property")
            echo "$property=$value"
            [[ -n "$value" ]]
        done
    } | tee -a build/reports/android-apksim/adb.log

[private]
_android-apksim-test serial:
    #!/usr/bin/env bash
    set -euo pipefail
    echo "Executing Android instrumentation on {{serial}}"
    time env APKSIM_SERIAL="{{serial}}" gradle -PverifyAndroid -PverifyAndroidRuntime :android-library:testOnApkSim

[doc('Check the public ABI against the profile baseline')]
api:
    gradle :lib:checkKotlinAbi

[doc('Verify the staged publication in a separate Gradle build')]
consumer:
    gradle --no-configuration-cache -PverifyPublication verifyPublishedLibrary verifyPublishedJvmFixture

[doc('Verify the selected profile, both profile fixtures, and the published artifacts')]
matrix $android="":
    gradle -PverifyPublication {{android}} verifyProfileMatrix

[doc('Generate Dokka HTML documentation')]
docs:
    gradle :docs:dokkaGeneratePublicationHtml

[doc('Publish the development version to Maven Local')]
publish:
    gradle :lib:publishToMavenLocal

[doc('Remove Gradle build outputs')]
clean:
    gradle clean
