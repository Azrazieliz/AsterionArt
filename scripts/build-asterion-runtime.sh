#!/usr/bin/env bash
set -euo pipefail
out=${1:?output directory}
abi=${2:?ABI}
repo=$(cd "$(dirname "$0")/.." && pwd)
source_dir="$repo/vendor/asterion-format/native/android"
if [[ ! -f "$source_dir/build.sh" ]]; then
    git -C "$repo" submodule update --init --depth 1 vendor/asterion-format
fi
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
export ANDROID_NDK_HOME=${ANDROID_NDK_HOME:-"$sdk/ndk/27.3.13750724"}
export ANDROID_JAR=${ANDROID_JAR:-"$sdk/platforms/android-35/android.jar"}
case "$(uname -s)" in Darwin*) export ANDROID_NDK_HOST=darwin-x86_64;; MINGW*|MSYS*) export ANDROID_NDK_HOST=windows-x86_64;; esac
bash "$source_dir/build.sh" "$out" "$abi"
