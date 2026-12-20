#!/bin/bash
# Rebuild the arm64 scan extension from pinned sources and the original Maven AAR.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
sdk=${ANDROID_HOME:?Set ANDROID_HOME}
export PATH="$sdk/cmake/4.1.2/bin:$PATH"
work=$(mktemp -d)
cd "$work"
mkdir native
for f in CMakeLists.txt fileref_ext.cpp fileref_ext.h taglib.cpp utils.h; do
    curl -fsSL "https://raw.githubusercontent.com/Kyant0/taglib/957fd7c2794457a14c1484fa3e3b58382aca4202/src/main/cpp/$f" -o "native/$f"
done
curl -fsSL https://codeload.github.com/taglib/taglib/tar.gz/refs/tags/v2.3.2 -o core.tar.gz
curl -fsSL https://codeload.github.com/nemtrif/utfcpp/tar.gz/2d8e20b22dcb3e9b3c4f52103182ebda949c6089 -o utf.tar.gz
curl -fsSL https://repo.maven.apache.org/maven2/io/github/kyant0/taglib/1.0.6/taglib-1.0.6.aar -o base.aar
shasum -a 256 -c "$here/sources.sha256"
tar -xzf core.tar.gz
tar -xzf utf.tar.gz --strip-components=1 -C taglib-2.3.2/3rdparty/utfcpp
ln -s ../taglib-2.3.2 native/taglib
cat "$here/scan.inc" >>native/taglib.cpp
sed -i.bak '/link\[bytesRead\]/i\
    if (bytesRead < 0) { free(link); return nullptr; }
' native/utils.h
cmake -S native -B out -G Ninja -DCMAKE_TOOLCHAIN_FILE="$sdk/ndk/30.0.16248370/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DCMAKE_BUILD_TYPE=Release -DBUILD_TESTING=OFF -DBUILD_BINDINGS=OFF
cmake --build out --target taglib -j4
unzip -q base.aar -x 'jni/*' -d aar
mkdir -p aar/jni/arm64-v8a
cp out/libtaglib.so aar/jni/arm64-v8a/
echo '-keep class com.melox.player.data.library.ScanMetadata { *; }' >>aar/proguard.txt
(cd aar && zip -q -r ../scan.aar .)
cp scan.aar "$here/taglib-scan.aar"
