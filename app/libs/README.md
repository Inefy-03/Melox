# Bundled Android Libraries

## Media3 FFmpeg audio decoder

- File: `media3-decoder-ffmpeg-1.11.0-ffmpeg9.0-arm64-v8a.aar`
- AndroidX Media3 source module: `1.11.0`, `lib-decoder-ffmpeg`
- FFmpeg source: `9.0`, supplied locally at build time
- License: AndroidX module under Apache License 2.0; FFmpeg libraries under
  LGPL 2.1 or later
- Build: NDK `29.0.14206865`, CMake `3.22.1`, `arm64-v8a` only, API 28
  toolchain
- FFmpeg configuration: static `avcodec`, `avutil`, and `swresample`; no
  programs, demuxers, network, video, `iconv`, or GPL components
- Enabled audio decoders: AAC, MP3, AC-3, E-AC-3, TrueHD, DTS, Vorbis, Opus,
  AMR-NB, AMR-WB, FLAC, ALAC, μ-law, and A-law
- SHA-256:
  `c03dacbed68c55782100f8bb715e85483fc6c95cea18c97591dd8c8e311ad4fa`

The app places this extension before the system Media3 renderer for supported
formats, while retaining the system renderer as fallback. The AAR contains only
`jni/arm64-v8a/libffmpegJNI.so`.
