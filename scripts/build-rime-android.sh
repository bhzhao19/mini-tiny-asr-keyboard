#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}
ndk="$sdk/ndk/28.2.13676358"
cmake="$sdk/cmake/3.22.1/bin/cmake"
ninja="$sdk/cmake/3.22.1/bin/ninja"
work="$root/build/rime-android"
archives=${RIME_ARCHIVES:-"$work/archives"}
output=${1:-"$root/build/rime-sdk"}
jobs=${BUILD_JOBS:-6}

test -x "$cmake" && test -x "$ninja" && test -f "$ndk/build/cmake/android.toolchain.cmake" || {
    echo "Install Android NDK 28.2.13676358 and SDK CMake 3.22.1, then set ANDROID_HOME." >&2
    exit 1
}
mkdir -p "$archives" "$work/sources" "$work/deps/lib" "$work/deps/include/opencc"

source_archive() {
    local name=$1 archive=$2 url=$3 digest=$4
    local target="$archives/$archive" source="$work/sources/$name"
    if [[ ! -f "$target" ]]; then
        curl --fail --location --retry 2 --output "$target.part" "$url"
        mv "$target.part" "$target"
    fi
    printf '%s  %s\n' "$digest" "$target" | sha256sum --check --status || {
        echo "Source archive checksum mismatch: $target" >&2
        return 1
    }
    if [[ ! -f "$source/.extracted-$digest" ]]; then
        mkdir -p "$source"
        tar xf "$target" -C "$source" --strip-components=1
        touch "$source/.extracted-$digest"
    fi
}

source_archive librime librime.tar.gz \
    https://codeload.github.com/rime/librime/tar.gz/refs/tags/1.10.0 \
    e8aaabe5cad775c2d0ff4c981522581ffbeb7c5086fbdee5ae456a2837be53f7
source_archive yaml-cpp yaml-cpp.tar.gz \
    https://codeload.github.com/jbeder/yaml-cpp/tar.gz/refs/tags/0.8.0 \
    fbe74bbdcee21d656715688706da3c8becfd946d92cd44705cc6098bb23b3a16
source_archive leveldb leveldb.tar.gz \
    https://codeload.github.com/google/leveldb/tar.gz/refs/tags/1.23 \
    9a37f8a6174f09bd622bc723b55881dc541cd50747cbd08831c2a82d620f6d76
source_archive opencc opencc.tar.gz \
    https://codeload.github.com/BYVoid/OpenCC/tar.gz/refs/tags/ver.1.1.7 \
    80a12675094a0cac90e70ee530e936dc76ca0953cb0443f7283c2b558635e4fe
source_archive boost boost.tar.bz2 \
    https://archives.boost.io/release/1.84.0/source/boost_1_84_0.tar.bz2 \
    cc4b893acf645c9d4b698e9a0f08ca8846aa5d6c68275c14c3e7949c24109454

configure() {
    local project=$1
    shift
    "$cmake" -S "$work/sources/$project" -B "$work/$project" -G Ninja \
        -DCMAKE_MAKE_PROGRAM="$ninja" -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DCMAKE_INSTALL_PREFIX="$work/deps" -DCMAKE_INSTALL_LIBDIR=lib "$@"
}

configure yaml-cpp -DYAML_BUILD_SHARED_LIBS=OFF -DYAML_CPP_BUILD_TESTS=OFF -DYAML_CPP_BUILD_TOOLS=OFF
"$cmake" --build "$work/yaml-cpp" --parallel "$jobs"
"$cmake" --install "$work/yaml-cpp"

configure leveldb -DBUILD_SHARED_LIBS=OFF -DLEVELDB_BUILD_TESTS=OFF -DLEVELDB_BUILD_BENCHMARKS=OFF \
    -DHAVE_SNAPPY=OFF -DHAVE_CRC32C=OFF -DHAVE_TCMALLOC=OFF
"$cmake" --build "$work/leveldb" --parallel "$jobs" --target leveldb
"$cmake" --install "$work/leveldb"

configure opencc -DBUILD_SHARED_LIBS=OFF -DENABLE_DARTS=OFF -DBUILD_TESTING=OFF \
    -DPYTHON_EXECUTABLE="$(command -v python3)"
# Only build target libraries. The APK already includes the converted .ocd2 dictionaries.
"$cmake" --build "$work/opencc" --parallel "$jobs" --target libopencc
cp "$work/opencc/src/libopencc.a" "$work/opencc/deps/marisa-0.2.6/libmarisa.a" "$work/deps/lib/"
cp "$work/sources/opencc/src/"*.hpp "$work/sources/opencc/src/opencc.h" \
    "$work/opencc/src/Opencc_Export.h" "$work/opencc/src/opencc_config.h" "$work/deps/include/opencc/"
cp -R "$work/sources/opencc/deps/marisa-0.2.6/include/." "$work/deps/include/"

configure librime -DBUILD_SHARED_LIBS=ON -DBUILD_STATIC=ON -DBUILD_TEST=OFF \
    -DBUILD_DATA=OFF -DENABLE_LOGGING=OFF -DENABLE_EXTERNAL_PLUGINS=OFF \
    -DBoost_INCLUDE_DIR="$work/sources/boost" -DBoost_NO_BOOST_CMAKE=ON \
    -DLevelDb_INCLUDE_PATH="$work/deps/include" -DLevelDb_LIBRARY="$work/deps/lib/libleveldb.a" \
    -DMarisa_INCLUDE_PATH="$work/deps/include" -DMarisa_LIBRARY="$work/deps/lib/libmarisa.a" \
    -DOpencc_INCLUDE_PATH="$work/deps/include" -DOpencc_LIBRARY="$work/deps/lib/libopencc.a" \
    -DYamlCpp_INCLUDE_PATH="$work/deps/include" -DYamlCpp_NEW_API="$work/deps/include" \
    -DYamlCpp_LIBRARY="$work/deps/lib/libyaml-cpp.a"
"$cmake" --build "$work/librime" --parallel "$jobs" --target rime

mkdir -p "$output/include" "$output/lib/arm64-v8a" "$output/licenses"
cp "$work/sources/librime/src/rime_api.h" "$output/include/"
cp -L "$work/librime/lib/librime.so" "$output/lib/arm64-v8a/"
cp "$work/sources/librime/LICENSE" "$output/licenses/librime-BSD-3-Clause.txt"
cp "$work/sources/librime/include/COPYING.darts-clone" "$output/licenses/Darts-clone.txt"
cp "$work/sources/librime/include/X11/keysym.h" "$output/licenses/X11-keysym.txt"
cp "$work/sources/librime/include/X11/keysymdef.h" "$output/licenses/X11-keysymdef.txt"
cp "$work/sources/librime/include/utf8.h" "$output/licenses/utf8cpp.txt"
cp "$work/sources/boost/LICENSE_1_0.txt" "$output/licenses/Boost-1.0.txt"
cp "$work/sources/yaml-cpp/LICENSE" "$output/licenses/yaml-cpp-MIT.txt"
cp "$work/sources/leveldb/LICENSE" "$output/licenses/LevelDB-BSD-3-Clause.txt"
cp "$work/sources/opencc/LICENSE" "$output/licenses/OpenCC-Apache-2.0.txt"
cp "$work/sources/opencc/deps/marisa-0.2.6/COPYING.md" "$output/licenses/Marisa.txt"
cp "$root/scripts/licenses/RapidJSON-1.1.0.txt" "$output/licenses/RapidJSON.txt"
cp "$ndk/NOTICE" "$output/licenses/Android-NDK-NOTICE.txt"
printf 'Android librime SDK: %s\n' "$output"
