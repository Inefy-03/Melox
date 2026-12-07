# Bundled Android Libraries

## Media3 FFmpeg audio decoder

- File: `media3-decoder-ffmpeg-1.12.0-rc01-ffmpeg9.1-arm64-v8a.aar`
- AndroidX Media3 source module: `1.12.0-rc01`, `lib-decoder-ffmpeg`
- FFmpeg source: [`9.1`](https://ffmpeg.org/releases/ffmpeg-9.1.tar.xz)
  (signed upstream release)
- License: AndroidX module under Apache License 2.0; FFmpeg libraries under
  LGPL 2.1 or later
- Build: NDK `29.0.14206865`, CMake `3.22.1`, `arm64-v8a` only, API 28
  toolchain
- FFmpeg configuration: static `avcodec`, `avutil`, and `swresample`; no
  programs, demuxers, network, video, `iconv`, or GPL components
- Enabled audio decoders: AAC, MP3, AC-3, E-AC-3, TrueHD, DTS, Vorbis, Opus,
  AMR-NB, AMR-WB, FLAC, ALAC, μ-law, and A-law
- SHA-256:
  `60093728773ad0a7b2c6fa53b41f87653182c4392f52d01bed97a7412d5de1f9`

The app places this extension before the system Media3 renderer for supported
formats, while retaining the system renderer as fallback. The only native
library in this AAR is `jni/arm64-v8a/libffmpegJNI.so`, built with 16 KiB segment
alignment. The Java classes, JNI wrapper, and consumer ProGuard rules come
from the same Media3 tag.
