# TagLib scan reader

Melox ships one arm64 library. The [Android wrapper](https://github.com/Kyant0/taglib/tree/957fd7c2794457a14c1484fa3e3b58382aca4202)
provides the original 1.0.6 Java classes and JNI methods. Its native submodule
revision was unavailable upstream, so this build pins [TagLib 2.3.2](https://github.com/taglib/taglib/tree/v2.3.2)
and its [utfcpp revision](https://github.com/nemtrif/utfcpp/tree/2d8e20b22dcb3e9b3c4f52103182ebda949c6089).

[scan.inc](scan.inc) reads the property map and stream properties from the
same FileRef. The native reader owns one duplicate of the caller's descriptor.
The build also checks for failed readlink calls before terminating the path.

Run `bash third_party/taglib/rebuild.sh` with `ANDROID_HOME` pointing to an
SDK with NDK 30.0.16248370 and CMake 4.1.2. The script verifies the downloaded
inputs against [sources.sha256](sources.sha256) and replaces taglib-scan.aar.
Normal app builds use the local AAR offline.

Licenses: [Android wrapper](LICENSE-Android), [TagLib MPL](COPYING.MPL),
[TagLib LGPL](COPYING.LGPL), [utfcpp](LICENSE-utfcpp).
