
<div align="center">

<img src="assets/Melox-icon.png" alt="Melox 应用图标" width="96"><br>

# [Melox](https://github.com/Inefy-03/Melox)

#### 一个基于  <a href="https://github.com/compose-miuix-ui/miuix">Miuix</a> 的 Android 本地音乐播放器</strong>

![Android](https://img.shields.io/badge/Android-9%2B-3DDC84?style=flat&logo=android&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-1.13.0-blue?style=flat)
![Miuix](https://img.shields.io/badge/Miuix-0.9.5--rc06-4F6BED?style=flat)
![Media3](https://img.shields.io/badge/Media3-1.12.0--rc01-4F6BED?style=flat)
![FFmpeg](https://img.shields.io/badge/FFmpeg-9.1-4F6BED?style=flat)

Language: **中文** | [English](./README.en.md) | [日本語](./README.ja.md)

</div>

---

## 项目简介

Melox 是一款基于 Jetpack Compose、Miuix 和 AndroidX Media3 构建的 Android 本地音乐播放器，部分界面精仿HyperOS系统应用。

## 软件界面预览

### 主要页面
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

### 播放页与歌词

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



## 运行要求

- Android 9（API 28）或更高版本
- 液态玻璃等运行时视觉效果需要 Android 13+

## 支持格式与权限

- 支持 AAC、ALAC、FLAC、M4A、MP3、MP4、WAV等常见本地音频格式
- 首次扫描需授予音乐读取权限：Android 13 及以上为“音乐和音频”，Android 12 及以下为存储读取权限
- 使用自定义文件夹时，需通过系统文件夹选择器授予目标文件夹及其子目录的访问权限
- 当前 APK 仅提供 `arm64-v8a`

## 下载与安装

- 下载地址：[Releases](https://github.com/Inefy-03/Melox/releases) ｜ [Telegram](https://t.me/MeloxPlayer)
- 在「设置 → 关于应用」点击图标、应用名、版本号或「有新版本」查看更新。每天首次打开应用时自动检查，可在更新页右上角关闭。检查和下载更新优先直连 GitHub，失败时分别尝试 gh-proxy.com 和 ghproxy.net。首次安装更新时，系统可能提示允许 Melox 安装应用。

## 致谢

- [Miuix](https://github.com/compose-miuix-ui/miuix) - UI 组件与设计体系
- [AndroidX Media3](https://developer.android.com/media/media3) - 本地媒体播放与系统媒体会话

Melox 的界面、逻辑与功能实现参考了以下项目，感谢所有贡献者：

- [Salt Player](https://github.com/Moriafly/SaltPlayerSource) - 播放器界面与交互参考
- [Halcyon](https://github.com/Kifranei/Halcyon) - 播放页背景流光与进度条辉光参考
- [MeiloX](https://github.com/MeiloX/MeiloX) / [Bell](https://github.com/6xingyv/bell) - 智能过渡混音功能参考
- [accompanist-lyrics-ui](https://github.com/6xingyv/accompanist-lyrics-ui) - 歌词界面与渲染参考


Melox 仍在持续开发中，欢迎通过 [Issues](https://github.com/Inefy-03/Melox/issues) 反馈问题或提交 [Pull Request](https://github.com/Inefy-03/Melox/pulls)
