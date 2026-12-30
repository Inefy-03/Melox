<div align="center">

<img src="assets/Melox-icon.png" alt="Melox アプリアイコン" width="96"><br>

# [Melox](https://github.com/Inefy-03/Melox)

#### <a href="https://github.com/compose-miuix-ui/miuix">Miuix</a> をベースにした Android 向けローカル音楽プレーヤー

![Android](https://img.shields.io/badge/Android-9%2B-3DDC84?style=flat&logo=android&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-1.13.0-blue?style=flat)
![Miuix](https://img.shields.io/badge/Miuix-0.9.5--rc06-4F6BED?style=flat)
![Media3](https://img.shields.io/badge/Media3-1.12.0--rc01-4F6BED?style=flat)
![FFmpeg](https://img.shields.io/badge/FFmpeg-9.1-4F6BED?style=flat)

Language: [中文](./README.md) | [English](./README.en.md) | **日本語**

</div>

---

## 概要

Melox は、Jetpack Compose、Miuix、AndroidX Media3 を使用した Android 向けローカル音楽プレーヤーです。一部の画面は HyperOS のシステムアプリのデザインを忠実に再現しています。

## 画面プレビュー

### メイン画面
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

### プレーヤーと歌詞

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



## 動作要件

- Android 9（API 28）以降
- リキッドガラスなどのリアルタイム視覚効果には Android 13 以降が必要です

## 対応形式と権限

- AAC、ALAC、FLAC、M4A、MP3、MP4、WAV などの一般的なローカル音声形式に対応
- 初回スキャンには音楽へのアクセス権限が必要です。Android 13 以降では「音楽と音声」、Android 12 以前ではストレージの読み取り権限を許可してください
- カスタムフォルダーを使用する場合は、システムのフォルダー選択画面で対象フォルダーとそのサブフォルダーへのアクセスを許可してください
- 現在、APK は `arm64-v8a` 向けのみ提供しています

## ダウンロードとインストール

- ダウンロード：[Releases](https://github.com/Inefy-03/Melox/releases) ｜ [Telegram](https://t.me/MeloxPlayer)
- 「設定 → アプリについて」でアイコン、アプリ名、バージョン、または「新しいバージョンがあります」をタップして更新できます。毎日の自動確認は初期設定でオンです。GitHub への直接接続に失敗した場合、更新確認は gh-proxy.com、ダウンロードは ghproxy.net 経由で再試行します。初回の更新時に、Android から Melox によるアプリのインストール許可を求められる場合があります。

## 謝辞

- [Miuix](https://github.com/compose-miuix-ui/miuix) - UI コンポーネントとデザインシステム
- [AndroidX Media3](https://developer.android.com/media/media3) - ローカル再生とシステムメディアセッション

Melox の画面、操作、機能の実装では、以下のプロジェクトを参考にしています。すべての貢献者の皆様に感謝します。

- [Salt Player](https://github.com/Moriafly/SaltPlayerSource) - プレーヤー画面と操作の参考
- [Halcyon](https://github.com/Kifranei/Halcyon) - プレーヤーの流れる背景とプログレスバーの光彩の参考
- [MeiloX](https://github.com/MeiloX/MeiloX) / [Bell](https://github.com/6xingyv/bell) - スマートトランジションのミックス機能の参考
- [accompanist-lyrics-ui](https://github.com/6xingyv/accompanist-lyrics-ui) - 歌詞画面と描画の参考

Melox は現在も開発中です。不具合は [Issues](https://github.com/Inefy-03/Melox/issues) に報告するか、[Pull Request](https://github.com/Inefy-03/Melox/pulls) を送ってください。
