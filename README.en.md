<div align="center">

<img src="assets/Melox-icon.png" alt="Melox app icon" width="96"><br>

# [Melox](https://github.com/Inefy-03/Melox)

#### An Android local music player based on <a href="https://github.com/compose-miuix-ui/miuix">Miuix</a>

![Android](https://img.shields.io/badge/Android-9%2B-3DDC84?style=flat&logo=android&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-1.13.0-blue?style=flat)
![Miuix](https://img.shields.io/badge/Miuix-0.9.5--rc06-4F6BED?style=flat)
![Media3](https://img.shields.io/badge/Media3-1.12.0--rc01-4F6BED?style=flat)
![FFmpeg](https://img.shields.io/badge/FFmpeg-9.1-4F6BED?style=flat)

Language: [中文](./README.md) | **English** | [日本語](./README.ja.md)

</div>

---

## Overview

Melox is an Android local music player built with Jetpack Compose, Miuix, and AndroidX Media3. Parts of its interface closely follow the design of HyperOS system apps.

## Screenshots

### Main screens
<table>
  <tr>
    <td><img src="./screenshot/1.png" width="200" alt="01"></td>
    <td><img src="./screenshot/2.png" width="200" alt="02"></td>
    <td><img src="./screenshot/3.png" width="200" alt="03"></td>
    <td><img src="./screenshot/4.png" width="200" alt="04"></td>
  </tr>
  <tr>
    <td><img src="./screenshot/5.png" width="200" alt="05"></td>
    <td><img src="./screenshot/6.png" width="200" alt="06"></td>
    <td><img src="./screenshot/7.png" width="200" alt="07"></td>
    <td><img src="./screenshot/8.png" width="200" alt="08"></td>
  </tr>
  <tr>
    <td><img src="./screenshot/9.png" width="200" alt="09"></td>
    <td><img src="./screenshot/10.png" width="200" alt="10"></td>
    <td><img src="./screenshot/11.png" width="200" alt="11"></td>
    <td><img src="./screenshot/12.png" width="200" alt="12"></td>
  </tr>
</table>

### Player and lyrics

<table>
  <tr>
    <td><img src="./screenshot/13.png" width="200" alt="01"></td>
    <td><img src="./screenshot/14.png" width="200" alt="02"></td>
    <td><img src="./screenshot/15.png" width="200" alt="03"></td>
  </tr>
  <tr>
    <td><img src="./screenshot/16.png" width="200" alt="05"></td>
    <td><img src="./screenshot/17.png" width="200" alt="04"></td>
    <td><img src="./screenshot/18.png" width="200" alt="06"></td>
  </tr>
</table>

<table>
  <tr>
    <td><img src="./screenshot/19.jpg" width="400" alt="01"></td>
    <td><img src="./screenshot/20.jpg" width="400" alt="02"></td>
    <td><img src="./screenshot/21.jpg" width="400" alt="03"></td>
  </tr>
  <tr>
    <td><img src="./screenshot/22.jpg" width="400" alt="04"></td>
    <td><img src="./screenshot/23.jpg" width="400" alt="05"></td>
    <td><img src="./screenshot/24.jpg" width="400" alt="06"></td>
  </tr>
</table>



## Requirements

- Android 9 (API 28) or later
- Liquid glass and other runtime visual effects require Android 13 or later

## Supported formats and permissions

- Supports common local audio formats such as AAC, ALAC, FLAC, M4A, MP3, MP4, and WAV
- The first scan requires music access: “Music and audio” on Android 13 or later, or storage read access on Android 12 and earlier
- When a custom folder is selected, grant access to that folder and its subdirectories through the system folder picker
- Current APKs are provided for `arm64-v8a` only

## Download and install

- Download: [Releases](https://github.com/Inefy-03/Melox/releases) | [Telegram](https://t.me/MeloxPlayer)
- In Settings → About app, tap the logo, name, version, or Update available. Melox connects directly to GitHub for updates. If a request fails, it retries release checks through gh-proxy.com and APK downloads through ghproxy.net. Daily checks are enabled by default and can be disabled in the update menu. Android may ask you to allow Melox to install apps.

## Credits

- [Miuix](https://github.com/compose-miuix-ui/miuix) - UI components and design system
- [AndroidX Media3](https://developer.android.com/media/media3) - local playback and system media sessions

Melox's interface, interaction logic, and features draw on the following projects. Thank you to all contributors:

- [Salt Player](https://github.com/Moriafly/SaltPlayerSource) - player interface and interaction reference
- [Halcyon](https://github.com/Kifranei/Halcyon) - flowing player background and progress bar glow reference
- [MeiloX](https://github.com/MeiloX/MeiloX) / [Bell](https://github.com/6xingyv/bell) - smart transition mixing reference
- [accompanist-lyrics-ui](https://github.com/6xingyv/accompanist-lyrics-ui) - lyrics interface and rendering reference

Melox is under active development. Report issues through [Issues](https://github.com/Inefy-03/Melox/issues) or submit a [Pull Request](https://github.com/Inefy-03/Melox/pulls)
