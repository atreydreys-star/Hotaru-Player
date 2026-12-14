#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/target.sh"
src="$(cd "$1" && pwd)"
ndk="$(cd "$2" && pwd)"
out="$3"
mkdir -p "$out"
cd "$out"
tc="$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin"
mk="${MAKE_TOOL:-make}"
export PATH="$tc:$PATH"
"$src/configure" --target-os=android "${arch[@]}" --enable-cross-compile \
    --cc="clang.exe --target=$target" \
    --cxx="clang++.exe --target=$target" \
    --host-cc="${HOST_CC:-cc}" \
    --nm=llvm-nm.exe --ar=llvm-ar.exe --ranlib=llvm-ranlib.exe --strip=llvm-strip.exe \
    --disable-everything --disable-autodetect --disable-doc --disable-programs \
    --disable-network --disable-avformat --disable-avdevice --disable-avfilter \
    --enable-swresample --disable-swscale --disable-postproc --enable-pthreads \
    --disable-debug --disable-asm --disable-runtime-cpudetect --enable-pic \
    --enable-small --enable-static --disable-shared --enable-encoder=eac3 \
    --enable-decoder=truehd,dca,flac,ac4 \
    --extra-cflags="${flags[*]}"
# Remove absolute host paths from FFmpeg's diagnostic strings without storing the path in its configuration.
printf '\nCFLAGS += -ffile-prefix-map="%s"=ffmpeg -ffile-prefix-map="%s"=build\n' \
    "$(cygpath -m "$src")" "$(cygpath -m "$PWD")" >> ffbuild/config.mak
"$mk" -j8 libavcodec/libavcodec.a libswresample/libswresample.a libavutil/libavutil.a
