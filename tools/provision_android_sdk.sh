#!/usr/bin/env bash
# Provision only the pinned Android SDK/NDK; fail closed if unavailable.
set -euo pipefail
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
export ANDROID_HOME="$SDK_ROOT"
if [[ -n "${GITHUB_ENV:-}" ]]; then
    printf 'ANDROID_HOME=%s\n' "$SDK_ROOT" >> "$GITHUB_ENV"
fi
SDKM="$(find "$SDK_ROOT/cmdline-tools" -type f -name sdkmanager -print -quit)"
test -n "$SDKM" && test -x "$SDKM"
ndk="$SDK_ROOT/ndk/28.2.13676358"
platform="$SDK_ROOT/platforms/android-36"

sdk_ready() {
    test -s "$platform/android.jar" &&
        test -s "$platform/source.properties" &&
        grep -Eq '^AndroidVersion.ApiLevel[[:space:]]*=[[:space:]]*36[[:space:]]*$' "$platform/source.properties" &&
        test -s "$ndk/source.properties" &&
        grep -Eq '^Pkg.Revision[[:space:]]*=[[:space:]]*28\.2\.13676358[[:space:]]*$' "$ndk/source.properties" &&
        test -x "$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"
}

if sdk_ready; then
    echo "Pinned Android SDK and NDK already available."
    exit 0
fi

# SDK manager may close the license pipe early; the installation itself
# must still return successfully and pass independent file checks.
yes | "$SDKM" --sdk_root="$SDK_ROOT" --licenses > /dev/null || true
for attempt in 1 2 3; do
    echo "Provision pinned Android SDK / NDK (attempt $attempt/3)"
    if "$SDKM" --sdk_root="$SDK_ROOT" 'platforms;android-36' 'ndk;28.2.13676358' && sdk_ready; then
        echo "Pinned Android SDK / NDK verified."
        exit 0
    fi
    if (( attempt < 3 )); then
        echo "::warning::SDK download or validation failed; retrying."
        sleep "$(( attempt * 10 ))"
    fi
done
echo "::error::Pinned Android SDK / NDK unavailable after three attempts."
exit 1
