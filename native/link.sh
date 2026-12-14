#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/target.sh"
src="$(cd "$1" && pwd)"
bld="$(cd "$2" && pwd)"
ndk="$(cd "$3" && pwd)"
root="$(cd "$(dirname "$0")/.." && pwd)"
dist="$root/app/src/main/jniLibs/$abi"
mkdir -p "$dist"
cc="$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe"
options=("--target=$target" "${flags[@]}" -I"$src" -I"$bld" -I"$root/native"
    "-ffile-prefix-map=$(cygpath -m "$root")=hotaru" "-ffile-prefix-map=$(cygpath -m "$src")=ffmpeg")
libs=("$bld/libavcodec/libavcodec.a" "$bld/libswresample/libswresample.a" "$bld/libavutil/libavutil.a" -lm -ldl -latomic)
"$cc" "${options[@]}" -shared -Wl,-z,max-page-size=16384 -Wl,--exclude-libs,ALL -Wl,--no-undefined \
    "$root/native/surround.c" "$root/native/decode.c" "$root/native/bridge.c" "${libs[@]}" -o "$dist/libvalerionsurround.so"
"$(dirname "$cc")/llvm-strip.exe" --strip-unneeded "$dist/libvalerionsurround.so"
"$cc" "${options[@]}" -fPIE -pie "$root/native/surround.c" "$root/qa/encode_pcm.c" \
    "${libs[@]}" -o "$bld/check-surround"
"$cc" "${options[@]}" -fPIE -pie "$root/native/decode.c" "$root/native/surround.c" "$root/qa/decode_truehd.c" \
    "${libs[@]}" -o "$bld/check-truehd"
"$cc" "${options[@]}" -fPIE -pie "$root/native/decode.c" "$root/qa/decode_ac4.c" \
    "${libs[@]}" -o "$bld/check-ac4"
