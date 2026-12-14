#!/usr/bin/env bash
# Sourced by both build stages so the FFmpeg archives and JNI glue share an ABI.
abi="${HOTARU_ABI:-armeabi-v7a}"
flags=(-O2 -fPIC)
case "$abi" in
  armeabi-v7a)
    target=armv7a-linux-androideabi28
    arch=(--arch=arm --cpu=armv7-a)
    flags+=(-mfpu=neon -mfloat-abi=softfp)
    ;;
  arm64-v8a)
    target=aarch64-linux-android28
    arch=(--arch=aarch64)
    ;;
  x86_64)
    target=x86_64-linux-android28
    arch=(--arch=x86_64)
    ;;
  *) echo "Unsupported ABI $abi" >&2; exit 2 ;;
esac
