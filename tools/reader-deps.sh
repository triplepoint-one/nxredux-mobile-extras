#!/bin/bash
# Fetches and builds what Reader stands on, into third_party/reader-deps. Run it once before the first build of
# the app. It needs Android's NDK 29.0.14206865 and CMake 3.31.6, git, make and curl, about 650 MB of disk, and a
# few minutes.
#
#   ANDROID_HOME=/path/to/android-sdk tools/reader-deps.sh
#
# Reader is SDLReader for the TrimUI Brick, built for Android. The versions and switches below are the ones its
# ports/tg5040/makefile uses: libarchive 3.7.2 (small, with RAR, RAR5 and ZIP), libwebp 1.3.2 (decoder and demux)
# and MuPDF 1.26.7 with KOReader's WebP patch. SDL2, SDL2_ttf and Nuklear are only fetched here.
# app/src/main/cpp/CMakeLists.txt builds them.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
D="${READER_DEPS:-$ROOT/third_party/reader-deps}"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[ -n "$SDK" ] || { echo "Set ANDROID_HOME to the folder of your Android SDK" >&2; exit 1; }
NDK="$SDK/ndk/29.0.14206865"
CMAKE="$SDK/cmake/3.31.6/bin/cmake"
NINJA="$SDK/cmake/3.31.6/bin/ninja"
[ -d "$NDK" ] && [ -x "$CMAKE" ] || {
  echo "NDK 29.0.14206865 and CMake 3.31.6 are missing. Get them with:" >&2
  echo "  sdkmanager 'ndk;29.0.14206865' 'cmake;3.31.6'" >&2; exit 1; }
case "$(uname -s)" in
  Darwin) HOST=darwin-x86_64; JOBS="$(sysctl -n hw.ncpu)";;
  Linux)  HOST=linux-x86_64;  JOBS="$(nproc)";;
  *) echo "This script knows macOS and Linux" >&2; exit 1;;
esac
API=30
TC="$NDK/toolchains/llvm/prebuilt/$HOST/bin"
PREFIX="$D/prefix"
mkdir -p "$D" "$PREFIX"
cd "$D"

sum() { if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1"; else shasum -a 256 "$1"; fi | cut -d' ' -f1; }

fetch() {   # fetch SHA256 FILE URL
  if [ ! -f "$2" ]; then curl -fL --retry 3 -o "$2.part" "$3"; mv "$2.part" "$2"; fi
  [ "$(sum "$2")" = "$1" ] || { echo "$2 isn't the file we know. Delete it and try again." >&2; exit 1; }
}

clone() {   # clone FOLDER URL TAG-OR-COMMIT
  [ -d "$1" ] && return 0
  git init -q "$1.part"
  git -C "$1.part" fetch -q --depth 1 "$2" "$3"
  git -C "$1.part" checkout -q FETCH_HEAD
  mv "$1.part" "$1"
}

# --- sources ---
fetch 5f5993c530f084535c65a6879e9b26ad441169b3e25d789d83287040a9ca5165 SDL2-2.32.10.tar.gz \
  https://github.com/libsdl-org/SDL/releases/download/release-2.32.10/SDL2-2.32.10.tar.gz
fetch 0b2bf1e7b6568adbdbc9bb924643f79d9dedafe061fa1ed687d1d9ac4e453bfd SDL2_ttf-2.24.0.tar.gz \
  https://github.com/libsdl-org/SDL_ttf/releases/download/release-2.24.0/SDL2_ttf-2.24.0.tar.gz
fetch df404eb7222cf30b4f8f93828677890a2986b66ff8bf39dac32a804e96ddf104 libarchive-3.7.2.tar.gz \
  https://github.com/libarchive/libarchive/releases/download/v3.7.2/libarchive-3.7.2.tar.gz
fetch 2a499607df669e40258e53d0ade8035ba4ec0175244869d1025d460562aa09b4 libwebp-1.3.2.tar.gz \
  https://storage.googleapis.com/downloads.webmproject.org/releases/webp/libwebp-1.3.2.tar.gz
fetch 52014fcecac48ae3ead947eb90572ff7da9acf9550711675872944e8ef8c4966 mupdf-1.26.7-source.tar.gz \
  https://mupdf.com/downloads/archive/mupdf-1.26.7-source.tar.gz
fetch 467ab40cf07efd5bbd0d43529c4fb40466ae2cae9dcb9dba7020489fb946d5e8 webp-upstream-697749.patch \
  https://raw.githubusercontent.com/koreader/koreader-base/30ddfa05d67a8db1118326141b02bb002e2e11c4/thirdparty/mupdf/webp-upstream-697749.patch
clone Nuklear-4.12.8 https://github.com/Immediate-Mode-UI/Nuklear.git 4.12.8
clone SDLReader-brick https://github.com/Helaas/SDLReader-brick.git bf4f0f7756693ea40d0a7ac85d6e6ceca66951d3

for t in SDL2-2.32.10 SDL2_ttf-2.24.0 libarchive-3.7.2 libwebp-1.3.2; do
  [ -d "$t" ] || tar -xzf "$t.tar.gz"
done
if [ ! -d mupdf-1.26.7-source ]; then
  tar -xzf mupdf-1.26.7-source.tar.gz
  (cd mupdf-1.26.7-source && patch -p1 < ../webp-upstream-697749.patch &&
   sed 's/-std=c++20/-std=c++17/g' Makelists > Makelists.new && mv Makelists.new Makelists)
fi
# FreeType and HarfBuzz for SDL2_ttf. Its release leaves external/ empty.
[ -f SDL2_ttf-2.24.0/external/freetype/CMakeLists.txt ] || rm -rf SDL2_ttf-2.24.0/external/freetype SDL2_ttf-2.24.0/external/harfbuzz
clone SDL2_ttf-2.24.0/external/freetype https://github.com/libsdl-org/freetype.git VER-2-13-3
clone SDL2_ttf-2.24.0/external/harfbuzz https://github.com/libsdl-org/harfbuzz.git 10.1.0

cm() {   # cm SOURCE BUILD [cmake arguments...]: configures, builds and installs one CMake project for arm64-v8a
  local src="$1" bld="$2"; shift 2
  "$CMAKE" -S "$src" -B "$bld" -G Ninja -DCMAKE_MAKE_PROGRAM="$NINJA" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a \
    -DANDROID_PLATFORM=android-$API -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
    -DCMAKE_INSTALL_PREFIX="$PREFIX" -DCMAKE_POLICY_VERSION_MINIMUM=3.5 "$@" > "$bld.log" 2>&1 || { tail -30 "$bld.log"; exit 1; }
  "$CMAKE" --build "$bld" -j "$JOBS" >> "$bld.log" 2>&1 || { tail -40 "$bld.log"; exit 1; }
  "$CMAKE" --install "$bld" >> "$bld.log" 2>&1
}

# --- libarchive, as small as on the Brick: no ICU, XML or cryptography. RAR and RAR5 are in ---
[ -f "$PREFIX/lib/libarchive.a" ] || cm libarchive-3.7.2 build-libarchive \
  -DENABLE_TEST=OFF -DENABLE_TAR=OFF -DENABLE_CPIO=OFF -DENABLE_CAT=OFF -DENABLE_UNZIP=OFF \
  -DENABLE_XATTR=OFF -DENABLE_ACL=OFF -DENABLE_ICONV=OFF -DENABLE_LIBXML2=OFF -DENABLE_EXPAT=OFF \
  -DENABLE_OPENSSL=OFF -DENABLE_MBEDTLS=OFF -DENABLE_NETTLE=OFF -DENABLE_CNG=OFF -DENABLE_LIBB2=OFF \
  -DENABLE_LZ4=OFF -DENABLE_ZSTD=OFF -DENABLE_LZMA=OFF -DENABLE_BZip2=OFF -DENABLE_LZO=OFF -DENABLE_ZLIB=ON

# --- libwebp: decoder and demux ---
[ -f "$PREFIX/lib/libwebp.a" ] || cm libwebp-1.3.2 build-webp \
  -DWEBP_BUILD_ANIM_UTILS=OFF -DWEBP_BUILD_CWEBP=OFF -DWEBP_BUILD_DWEBP=OFF -DWEBP_BUILD_GIF2WEBP=OFF \
  -DWEBP_BUILD_IMG2WEBP=OFF -DWEBP_BUILD_VWEBP=OFF -DWEBP_BUILD_WEBPINFO=OFF -DWEBP_BUILD_WEBPMUX=OFF \
  -DWEBP_BUILD_EXTRAS=OFF -DWEBP_BUILD_LIBWEBPMUX=OFF

# --- MuPDF 1.26.7 with the switches of the Brick build ---
if [ ! -f mupdf-1.26.7-source/build/android-release/libmupdf.a ]; then
  F="-D_GNU_SOURCE -DFZ_ENABLE_BARCODE=0 -DFZ_ENABLE_BROTLI=0 -DFZ_ENABLE_SVG=0 -DFZ_ENABLE_EXTRACT=0 -DFZ_ENABLE_DOCX_OUTPUT=0 -DFZ_ENABLE_JS=0 -DFZ_ENABLE_XPS=0 -DHAVE_LIBARCHIVE -DHAVE_WEBP -I$PREFIX/include -I$D/mupdf-1.26.7-source/thirdparty/gumbo-parser/src -DTOFU_CJK_EXT -fPIC"
  (cd mupdf-1.26.7-source && PKG_CONFIG_LIBDIR=/nonexistent make -j "$JOBS" libs OS=android build=release \
    OUT=build/android-release \
    CC="$TC/aarch64-linux-android$API-clang" CXX="$TC/aarch64-linux-android$API-clang++" \
    AR="$TC/llvm-ar" RANLIB="$TC/llvm-ranlib" LD="$TC/ld.lld" \
    XCFLAGS="$F" XCXXFLAGS="$F" \
    HAVE_X11=no HAVE_GLUT=no HAVE_CURL=no HAVE_PTHREAD=yes HAVE_OBJCOPY=no \
    USE_LIBARCHIVE=yes HAVE_LIBARCHIVE=yes HAVE_SYS_LIBARCHIVE=yes \
    SYS_LIBARCHIVE_CFLAGS="-I$PREFIX/include" SYS_LIBARCHIVE_LIBS="-L$PREFIX/lib -larchive" \
    HAVE_WEBP=yes SYS_WEBP_CFLAGS="-I$PREFIX/include" SYS_WEBP_LIBS="-L$PREFIX/lib -lwebp -lwebpdemux" \
    mujs=no tesseract=no barcode=no extract=no svg=no brotli=no xps=no \
    USE_SYSTEM_LIBS=no USE_ZXINGCPP=no > ../build-mupdf.log 2>&1) || { tail -40 build-mupdf.log; exit 1; }
fi
echo "Reader's libraries are ready in $D"
