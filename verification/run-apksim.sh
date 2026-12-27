#!/usr/bin/env bash
set -euo pipefail

fail() {
    echo "$*" >&2
    exit 1
}

reports=build/reports/android-apksim
rm -rf "$reports"
mkdir -p "$reports"
if [[ "$(uname -sm)" != "Linux x86_64" ]]; then
    fail "This ApkSim smoke command requires Linux x86_64."
fi
command -v android >/dev/null ||
    fail "Install Google Android CLI from https://developer.android.com/tools/agents/android-cli and add it to PATH."

sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
export APKSIM_ADB="$sdk/platform-tools/adb"
[[ -n "$sdk" && -x "$APKSIM_ADB" ]] ||
    fail "Set ANDROID_HOME to the Android SDK and install the platform-tools package (adb)."

export ANDROID_CLI_APKSIM=1
if ! {
    android --no-metrics --version &&
    timeout 5m android --no-metrics apksim -- version
} >"$reports/versions.log" 2>&1; then
    cat "$reports/versions.log" >&2
    fail "Google ApkSim is unavailable. Update Android CLI using https://developer.android.com/tools/agents/android-cli."
fi
cat "$reports/versions.log"
if [[ -n "${APKSIM_EXPECTED_VERSION:-}" ]] &&
    ! grep -Fq "droidsim $APKSIM_EXPECTED_VERSION (" "$reports/versions.log"; then
    fail "Expected Google ApkSim $APKSIM_EXPECTED_VERSION. See $reports/versions.log."
fi

echo "Building the Android instrumentation APK"
time ./gradlew -PverifyAndroid -PverifyAndroidRuntime :android-library:assembleAndroidDeviceTest

port=${APKSIM_PORT:-5587}
export APKSIM_SERIAL="127.0.0.1:$port"
instance="gradle-kmp-smoke-$$"
connected=false

cleanup() {
    local status=$?
    if [[ "$connected" == true ]]; then
        timeout 5 "$APKSIM_ADB" -s "$APKSIM_SERIAL" logcat -d >"$reports/logcat.log" 2>&1 || true
        timeout 5 "$APKSIM_ADB" disconnect "$APKSIM_SERIAL" >>"$reports/adb.log" 2>&1 || true
    fi
    kill -TERM -- "-$apksim_pid" 2>/dev/null || true
    wait "$apksim_pid" 2>/dev/null || true
    if ! timeout 15 android --no-metrics apksim -- reset "$instance" >"$reports/cleanup.log" 2>&1; then
        cat "$reports/cleanup.log" >&2
        exit 1
    fi
    exit "$status"
}

setsid android --no-metrics apksim -- adbd --headless --no-register --instance "$instance" --port "$port" \
    >"$reports/apksim.log" 2>&1 &
apksim_pid=$!
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

: > "$reports/adb.log"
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

{
    "$APKSIM_ADB" devices -l
    for property in ro.build.version.sdk ro.build.version.release ro.product.cpu.abi ro.product.device; do
        value=$(timeout 5 "$APKSIM_ADB" -s "$APKSIM_SERIAL" shell getprop "$property")
        echo "$property=$value"
        [[ -n "$value" ]]
    done
} | tee -a "$reports/adb.log"

echo "Executing Android instrumentation on $APKSIM_SERIAL"
time ./gradlew -PverifyAndroid -PverifyAndroidRuntime :android-library:testOnApkSim
