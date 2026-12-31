#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}
tools="$sdk/build-tools/36.0.0"
ndk="$sdk/ndk/28.2.13676358"
clang="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang"
android="$sdk/platforms/android-35/android.jar"
jdk=${JAVA_HOME:?Set JAVA_HOME to JDK 21}
export JAVA_HOME="$jdk"
export PATH="$jdk/bin:$PATH"
src="$root/app/src/main"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
output=${1:-"$root/app/build/outputs/apk/debug/mini-tiny-asr-keyboard-debug.apk"}

mkdir -p "$work/gen" "$work/classes" "$work/dex" "$work/apk/lib/arm64-v8a"
assets="$src/assets"
if [[ -n ${RIME_SDK:-} ]]; then
    test -f "$RIME_SDK/include/rime_api.h"
    test -f "$RIME_SDK/lib/arm64-v8a/librime.so"
    test -n "$(find "$RIME_SDK/licenses" -type f -print -quit)"
    cp "$RIME_SDK"/lib/arm64-v8a/*.so "$work/apk/lib/arm64-v8a/"
    "$clang" -shared -fPIC -O2 -Wl,-z,max-page-size=16384 -Wl,--no-undefined \
        -I"$RIME_SDK/include" "$src/cpp/rime_jni.c" -ldl -o "$work/apk/lib/arm64-v8a/libminirime.so"
    cp -a "$assets" "$work/assets"
    cp -a "$RIME_SDK/licenses" "$work/assets/licenses/rime"
    assets="$work/assets"
fi
"$clang" -shared -fPIC -O2 -Wl,-z,max-page-size=16384 -Wl,--no-undefined \
    "$src/cpp/tinyasr_jni.c" "$src/cpp/prebuilt/libtinyasr.a" -llog -lm -ldl \
    -o "$work/apk/lib/arm64-v8a/libminitinyasr.so"
"${clang%/*}/llvm-strip" --strip-unneeded "$work"/apk/lib/arm64-v8a/*.so

sed 's/<manifest /<manifest package="io.github.bhzhao19.minitinyasr" /' \
    "$src/AndroidManifest.xml" >"$work/AndroidManifest.xml"
"$tools/aapt2" compile --dir "$src/res" -o "$work/res.zip"
"$tools/aapt2" link -I "$android" --manifest "$work/AndroidManifest.xml" \
    --min-sdk-version 26 --target-sdk-version 35 --version-code 5 --version-name 0.1.4 \
    --debug-mode --java "$work/gen" -A "$assets" -o "$work/unsigned.apk" "$work/res.zip"
mapfile -d '' -t java_sources < <(find "$src/java" "$work/gen" -name '*.java' -print0)
"$jdk/bin/javac" --release 17 -classpath "$android" -d "$work/classes" "${java_sources[@]}"
mapfile -d '' -t class_files < <(find "$work/classes" -name '*.class' -print0)
"$tools/d8" --lib "$android" --min-api 26 --output "$work/dex" "${class_files[@]}"
cp "$work/dex/classes.dex" "$work/apk/"
(cd "$work/apk" && zip -q -0 -r "$work/unsigned.apk" classes.dex lib)
"$tools/zipalign" -P 16 4 "$work/unsigned.apk" "$work/aligned.apk"

key=${APK_DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}
if [[ ! -f "$key" ]]; then
    mkdir -p "$(dirname "$key")"
    "$jdk/bin/keytool" -genkeypair -keystore "$key" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Android Debug,O=Android,C=US'
fi
mkdir -p "$(dirname "$output")"
"$tools/apksigner" sign --v4-signing-enabled false --ks "$key" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --out "$output" "$work/aligned.apk"
"$tools/apksigner" verify "$output"
"$tools/zipalign" -c -P 16 4 "$output"
permissions=$("$tools/aapt" dump permissions "$output")
printf '%s\n' "$permissions"
if [[ "$permissions" == *android.permission.INTERNET* ]]; then
    echo "Unexpected INTERNET permission" >&2
    exit 1
fi
(cd "$(dirname "$output")" && sha256sum "$(basename "$output")" >"$(basename "$output").sha256")
