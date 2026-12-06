#!/usr/bin/env bash
# Builds XMRig for Android/arm64 and installs it as app/src/main/jniLibs/arm64-v8a/libxmrig.so
# The executable is shipped as a .so so Android extracts it to the native library
# directory, which is one of the few places an app is allowed to execute from.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
XMRIG_VERSION="${XMRIG_VERSION:-v6.26.0}"
LIBUV_VERSION="${LIBUV_VERSION:-v1.53.0}"
ANDROID_API="${ANDROID_API:-26}"
ABI="${ABI:-arm64-v8a}"
BUILD_DIR="${BUILD_DIR:-$ROOT/.xmrig-build}"
JOBS="${JOBS:-$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 4)}"

: "${ANDROID_NDK_ROOT:?Set ANDROID_NDK_ROOT to an installed Android NDK}"
CMAKE="${ANDROID_CMAKE:-cmake}"

TOOLCHAIN_FILE="$ANDROID_NDK_ROOT/build/cmake/android.toolchain.cmake"
SRC_DIR="$BUILD_DIR/src"
PREFIX_DIR="$BUILD_DIR/prefix"
JNI_LIBS_DIR="$ROOT/app/src/main/jniLibs/$ABI"

mkdir -p "$SRC_DIR" "$PREFIX_DIR" "$JNI_LIBS_DIR"

fetch() {
  local name="$1" url="$2" ref="$3"
  if [ ! -d "$SRC_DIR/$name/.git" ]; then
    echo "==> Cloning $name ($ref)"
    git clone --depth 1 --branch "$ref" "$url" "$SRC_DIR/$name"
  fi
}

fetch libuv "https://github.com/libuv/libuv.git" "$LIBUV_VERSION"
fetch xmrig "https://github.com/xmrig/xmrig.git" "$XMRIG_VERSION"

echo "==> Building libuv for $ABI"
"$CMAKE" -S "$SRC_DIR/libuv" -B "$BUILD_DIR/libuv" \
  -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN_FILE" \
  -DANDROID_ABI="$ABI" \
  -DANDROID_PLATFORM="android-$ANDROID_API" \
  -DCMAKE_INSTALL_PREFIX="$PREFIX_DIR/libuv" \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
  -DBUILD_SHARED_LIBS=OFF \
  -DLIBUV_BUILD_TESTS=OFF \
  -DBUILD_TESTING=OFF
"$CMAKE" --build "$BUILD_DIR/libuv" -j "$JOBS"
"$CMAKE" --install "$BUILD_DIR/libuv"

echo "==> Building XMRig $XMRIG_VERSION for $ABI"
"$CMAKE" -S "$SRC_DIR/xmrig" -B "$BUILD_DIR/xmrig" \
  -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN_FILE" \
  -DANDROID_ABI="$ABI" \
  -DANDROID_PLATFORM="android-$ANDROID_API" \
  -DCMAKE_BUILD_TYPE=Release \
  -DWITH_TLS=OFF \
  -DWITH_HWLOC=OFF \
  -DWITH_OPENCL=OFF \
  -DWITH_CUDA=OFF \
  -DARM_TARGET=8 \
  -DUV_LIBRARY="$PREFIX_DIR/libuv/lib/libuv_a.a" \
  -DUV_INCLUDE_DIR="$PREFIX_DIR/libuv/include"
"$CMAKE" --build "$BUILD_DIR/xmrig" -j "$JOBS"

install -m 755 "$BUILD_DIR/xmrig/xmrig" "$JNI_LIBS_DIR/libxmrig.so"
echo "==> Installed $JNI_LIBS_DIR/libxmrig.so"
file "$JNI_LIBS_DIR/libxmrig.so" || true
