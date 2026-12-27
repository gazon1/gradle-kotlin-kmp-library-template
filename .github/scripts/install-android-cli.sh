set -euo pipefail

install_dir="$RUNNER_TEMP/android-cli"
mkdir -p "$install_dir"
curl --fail --silent --show-error --location --retry 3 \
    "https://dl.google.com/android/cli/$ANDROID_CLI_VERSION/linux_x86_64/android" \
    --output "$install_dir/android"
printf '%s  %s\n' "$ANDROID_CLI_SHA256" "$install_dir/android" | sha256sum --check
chmod +x "$install_dir/android"
version=$("$install_dir/android" --no-metrics --version)
echo "Android CLI: $version"
if [ "$version" != "$ANDROID_CLI_VERSION" ]; then
    echo "Expected Android CLI $ANDROID_CLI_VERSION, got $version." >&2
    exit 1
fi
echo "$install_dir" >> "$GITHUB_PATH"
