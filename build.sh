#!/usr/bin/env bash
# Build Horizon Server locally.
#
# The Horizon engine, server and port tool are pinned prebuilts in
# `app/src/main/jniLibs/arm64-v8a`; this script only rebuilds the GPUI library
# from source and then the APK. It never builds a Sunrise/Starling engine.
#
#   ./build.sh              # rebuild the UI if its sources changed, then assembleDebug
#   ./build.sh --gpui-check # cargo ndk check the UI only, no binaries, no Gradle
#   ./build.sh --gpui-only  # rebuild libhorizon_ui.so, then assembleDebug
#   ./build.sh --ui         # Java/resources only; never touch Rust
#   ./build.sh --clean      # gradle clean assembleDebug
#   ./build.sh --fast       # cargo's `fast` profile instead of release
#   ./build.sh --online     # no cargo/gradle --offline
#   ./build.sh --force      # force the UI rebuild
#
# Requirements: JDK 21, Android SDK 34, NDK 27.2.12479018, Rust nightly,
# cargo-ndk 4.1.2. Set ANDROID_NDK_HOME (and JAVA_HOME) if they are not already
# on this machine.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP="$ROOT"
UI="$APP/ui"
JNI="$APP/app/src/main/jniLibs/arm64-v8a"

# The workspace that contains this checkout keeps its toolchains in hidden
# folders; use them when present so the documented build works without setup.
WORKSPACE="$(dirname "$ROOT")"
for dir in .rustup-home .cargo-home .android-sdk .jdk21/jdk-21.0.5+11 .gradle-home; do
    if [ -d "$WORKSPACE/$dir" ]; then
        case "$dir" in
            .rustup-home) export RUSTUP_HOME="$WORKSPACE/$dir" ;;
            .cargo-home) export CARGO_HOME="$WORKSPACE/$dir" ;;
            .android-sdk) export ANDROID_HOME="$WORKSPACE/$dir" ;;
            .gradle-home) export GRADLE_USER_HOME="$WORKSPACE/$dir" ;;
            .jdk21/*) export JAVA_HOME="$WORKSPACE/$dir" ;;
        esac
        PATH="$WORKSPACE/$dir/bin:$PATH"
    fi
done
if [ -z "${ANDROID_NDK_HOME:-}" ] && [ -d "${ANDROID_HOME:-}/ndk/27.2.12479018" ]; then
    export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018"
fi
export PATH

PROFILE="release"
DO_GPUI="auto"
DO_GPUI_CHECK=0
DO_GRADLE=1
DO_CLEAN=0
OFFLINE=1
FORCE=0

for arg in "$@"; do
    case "$arg" in
        --ui) DO_GPUI=0 ;;
        --gpui-only) DO_GPUI=1 ;;
        --gpui-check) DO_GPUI=0; DO_GRADLE=0; DO_GPUI_CHECK=1 ;;
        --fast) PROFILE="fast" ;;
        --release) PROFILE="release" ;;
        --clean) DO_CLEAN=1 ;;
        --no-gradle) DO_GRADLE=0 ;;
        --online) OFFLINE=0 ;;
        --offline) OFFLINE=1 ;;
        --force) FORCE=1 ;;
        -h | --help)
            sed -n '2,25p' "$0" | sed 's/^# \{0,1\}//'
            exit 0
            ;;
        *)
            echo "build.sh: unknown option $arg (try --help)" >&2
            exit 2
            ;;
    esac
done

say() { printf '==> %s\n' "$*"; }

if [ "$DO_GPUI" = "auto" ]; then
    binary="$JNI/libhorizon_ui.so"
    if [ "$FORCE" = 1 ] || [ ! -f "$binary" ]; then
        DO_GPUI=1
    elif [ -n "$(find "$UI/src" "$UI/core/src" "$UI/vendor/gpui-mobile/src" \
        "$UI/Cargo.toml" "$UI/core/Cargo.toml" "$UI/Cargo.lock" \
        -type f -newer "$binary" 2>/dev/null | head -1)" ]; then
        DO_GPUI=1
    else
        DO_GPUI=0
    fi
fi

cargo_offline=()
[ "$OFFLINE" = 1 ] && cargo_offline=(--offline)

if [ "$DO_GPUI_CHECK" = 1 ]; then
    say "cargo ndk check horizon-ui"
    (cd "$UI" && cargo ndk -t arm64-v8a --platform 26 check -p horizon-ui "${cargo_offline[@]}")
    say "UI check passed"
    exit 0
fi

if [ "$DO_GPUI" = 1 ]; then
    say "horizon-ui ($PROFILE, aarch64-linux-android)"
    started=$(date +%s)
    if ! command -v cargo-ndk >/dev/null 2>&1; then
        echo "build.sh: cargo-ndk is missing; run: cargo install cargo-ndk --locked --version 4.1.2" >&2
        exit 1
    fi
    (cd "$UI" && cargo ndk -t arm64-v8a --platform 26 -o "$APP/app/src/main/jniLibs" \
        build "${cargo_offline[@]}" --profile "$PROFILE" -p horizon-ui)
    say "horizon-ui done in $(( $(date +%s) - started ))s"
else
    say "UI library is up to date (or --ui); skipping cargo"
fi

# cargo-ndk copies every cdylib it built; only horizon_ui belongs in the APK.
rm -f "$JNI/libgpui_mobile.so"

if [ "$DO_GRADLE" = 1 ]; then
    gradle_args=(-p "$APP" --console=plain --no-daemon)
    [ "$OFFLINE" = 1 ] && gradle_args+=(--offline)
    [ "$DO_CLEAN" = 1 ] && gradle_args+=(clean)
    gradle_args+=(assembleDebug)
    say "gradle assembleDebug"
    "$APP/gradlew" "${gradle_args[@]}"
    apk="$APP/app/build/outputs/apk/debug/app-debug.apk"
    [ -f "$apk" ] && say "APK $apk ($(du -h "$apk" | cut -f1))" &&
        say "sha256 $(sha256sum "$apk" | cut -d' ' -f1)"
fi
