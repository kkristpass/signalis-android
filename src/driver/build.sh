#!/bin/bash
# Builds the three small libraries for the custom driver into <out>. Source of libadrenotools and liblinkernsbypass: see README line below.
# github.com/bylaws/libadrenotools 8fae8ce254dfc1344527e05301e43f37dea2df80, github.com/bylaws/liblinkernsbypass aa3975893d83ef1bc84c321ec60c65fbf1287887
set -e
H="$(cd "$(dirname "$0")" && pwd)"; A="$H/../../../_downloads/adrenotools/libadrenotools"; N="$H/../../../_downloads/adrenotools/liblinkernsbypass"; O="$1"; mkdir -p "$O"
B="/c/Program Files/Unity/Hub/Editor/2020.3.36f1/Editor/Data/PlaybackEngines/AndroidPlayer/NDK/toolchains/llvm/prebuilt/windows-x86_64/bin"
w(){ cygpath -m "$1"; }
C=("$B/clang++.exe" --target=aarch64-linux-android28 -std=c++17 -O2 -fPIC -fvisibility=hidden -include "$(w "$H/compat.h")" -stdlib=libc++ --sysroot="$(w "$B/../sysroot")" -isystem "$(w "$B/../sysroot/usr/include/c++/v1")" -I"$(w "$N")" -I"$(w "$A/include")" -I"$(w "$A/src")" -I"$(w "$A")")
L=(-shared -static-libstdc++ -Wl,--exclude-libs,ALL -Wl,--no-undefined -Wl,-z,max-page-size=16384 -Wl,--build-id=none -s)
LN=("$(w "$N/android_linker_ns.cpp")" "$(w "$N/elf_soname_patcher.cpp")")
"${C[@]}" "${L[@]}" -Wl,-soname,libhook_impl.so "$(w "$A/src/hook/hook_impl.cpp")" "${LN[@]}" -o "$(w "$O")/libhook_impl.so" -landroid -llog -ldl
"$B/clang.exe" --target=aarch64-linux-android28 -O2 -fPIC -fvisibility=hidden "${L[@]/-static-libstdc++/}" -Wl,-z,global -Wl,-soname,libmain_hook.so "$(w "$A/src/hook/main_hook.c")" "$(w "$O")/libhook_impl.so" -o "$(w "$O")/libmain_hook.so"
"${C[@]}" "${L[@]}" -Wl,-soname,libportdriver.so "$(w "$H/portdriver.cpp")" "$(w "$A/src/driver.cpp")" "${LN[@]}" -o "$(w "$O")/libportdriver.so" -landroid -llog -ldl
if [ "$2" = test ]; then "${C[@]}" -DPORTDRIVER_TEST -static-libstdc++ -pie -fPIE "$(w "$H/portdriver.cpp")" "$(w "$A/src/driver.cpp")" "${LN[@]}" -o "$(w "$O")/portdriver-test" -landroid -llog -ldl; fi
ls -l "$O"
