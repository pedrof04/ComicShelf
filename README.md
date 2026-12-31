<p align="center">
  <img src="docs/icon.png" alt="ComicShelf icon" width="128" height="128">
</p>

<h1 align="center">ComicShelf</h1>

<p align="center">
  Comic reader for Android tablets: local folder or NAS, tidy collections and pages that turn like paper.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/Android%2013+-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 13+">
  <img src="https://img.shields.io/badge/Room-003B57?style=for-the-badge&logo=sqlite&logoColor=white" alt="Room (SQLite)">
  <img src="https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white" alt="Gradle">
  <img src="https://img.shields.io/badge/GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white" alt="GitHub Actions">
  <img src="https://img.shields.io/badge/SMB-NAS-555555?style=for-the-badge&logo=files&logoColor=white" alt="SMB / NAS">
  <img src="https://img.shields.io/badge/License-MIT-D9452B?style=for-the-badge" alt="MIT License">
</p>

A comic reader for Android tablets. It reads your collection from a folder on the tablet or from a NAS (SMB), organises it into collections and turns pages with a paper animation built from scratch.

No accounts, no ads, no telemetry: the app only talks to your local network (or to your NAS over a VPN) and **never changes, moves or deletes your comics**.

> The app's interface is currently in European Portuguese only. This README gives the on-screen labels in Portuguese, with a translation.

## Screenshots

<p align="center">
  <img src="docs/screenshots/library-portrait.jpg" alt="Library in portrait: Continue reading at the top, followed by a pinned collection and the other collections" width="44%">
  <img src="docs/screenshots/page-turn-portrait.jpg" alt="Reader in portrait: a single page curling like paper" width="44%">
</p>
<p align="center">
  <img src="docs/screenshots/library-landscape.jpg" alt="Library in landscape: a pinned collection at the top, with one row of covers per collection" width="90%">
</p>
<p align="center">
  <img src="docs/screenshots/page-turn-landscape.jpg" alt="Reader in landscape: two pages side by side, with the right-hand page being turned" width="90%">
</p>

<p align="center"><sub>Covers and pages are blurred here on purpose, for copyright reasons. In the app they are sharp.</sub></p>

## Features

**Reader**
- CBZ, CBR (including RAR5), CB7, CBT and PDF. The format is detected from the file's contents, not its extension.
- One page in portrait; two in landscape, with the cover on its own and scanned double-page spreads filling the whole screen.
- Paper page turning: the sheet bends under your finger and, in two-page view, rotates around the spine showing the real reverse side. There are also slide and no-animation modes, and the system's "reduce animations" setting is respected.
- Zoom up to 5× by pinching or double-tapping. When zoomed in, only the visible area is decoded, in high resolution.
- Automatic contrast for faded scans.
- Progress is saved on every page. The screen stays on while you read, and at the end of a comic the next issue in the collection is suggested.

**Library**
- Each subfolder is a collection, shown as a row with its own horizontal scroll. Loose files are grouped by name (ComicRack/Mylar conventions) and by `ComicInfo.xml`.
- Pin collections to the top, just below "Continuar a ler" (Continue reading).
- Continue reading, A-Z view, search and full collection grid.
- Cover markers: unread, in progress (thin bar), read or only on the NAS.
- Long-press to mark as read or unread, download, remove the copy, or correct the series and issue number by hand.
- Incremental indexing in the background: only new or changed files are read.
- Light, dark or system theme.

**NAS (SMB2/SMB3)**
- Read-only. Supports SMB3 encryption and works over Tailscale or another VPN.
- The password is encrypted with the Android Keystore.
- The NAS is indexed without downloading whole files: only what is needed for the cover and metadata is read. PDFs are the exception, as they are downloaded to a temporary file.
- Tapping a comic on the NAS downloads and opens it. "Transferir coleção" (Download collection) lets you take a series with you when travelling.
- Copies are kept in a cache with a configurable limit. Those you download explicitly are pinned and never deleted automatically.
- Works offline: the index and covers stay on the tablet.

**Your data**
- Each comic is identified by its contents (fingerprint), not its path. Progress is therefore kept when a file moves from the tablet to the NAS, and the same comic in two places shows up only once.
- Export and import your progress and corrections as versioned JSON. When importing, the most recent record for each comic always wins.

## Install

Signed APKs are built by GitHub Actions and published under [Releases](../../releases). Download the latest `ComicShelf-<version>.apk` on your tablet and install it over the previous version. Your progress is kept.

Requirements: Android 13 (API 33) or later, 64-bit ARM processor.

> **Why do versions start at 0.0.13?** ComicShelf began in a private repository, where versions 0.0.1 to 0.0.12 were released. That is why the earlier commit history and APKs are not here. The numbering and the signing key are the same.

## Getting started

1. When you open the app, choose the folder on the tablet that holds your comics. The app only asks for read permission.
2. To add a NAS, open the ☁ menu → **NAS / pasta partilhada (SMB)** (NAS / shared folder):
   - the address can be `192.168.1.20`, `smb://server/share/folder` or `\\server\share`;
   - tap **Testar ligação** (Test connection);
   - once the test passes, tap **Adicionar** (Add).
3. Under 🔧 **Definições** (Settings) you will find the theme, backup, cache limits, reindexing and the error log.

If something goes wrong, use 🔧 → **Partilhar registo de erros** (Share error log). The file includes the device, the version and the failures, never passwords. Nothing is sent unless you tap that button.

## Building

The official build runs on GitHub Actions (`.github/workflows/android.yml`):

- A push to `main` (except changes only to `.md` files, `docs/` or `LICENSE`) or a `workflow_dispatch` runs the tests and lint, builds the signed release APK and publishes the `v0.0.<versionCode>` Release.
- `versionCode` = run number + 12 (the first 12 versions came from another repository); `versionName` = `comicshelf.versionBase` (in `gradle.properties`) + `.` + `versionCode`.
- Signing uses the `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` secrets. Without them the build fails with a clear message: it never signs with another key.

To build locally you need JDK 17+ and the Android SDK (`ANDROID_HOME`):

```sh
./gradlew test lint        # unit tests and lint
./gradlew assembleDebug    # debug APK
# release: SIGNING_STORE_FILE, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS and SIGNING_KEY_PASSWORD in the environment
./gradlew assembleRelease
```

## Structure

| Module | Contents |
|---|---|
| `app` | Activity, navigation, theme and settings |
| `core/model` | Pure Kotlin model: formats, fingerprint, natural sorting, SMB addresses |
| `core/library` | Pure Kotlin: name parser, issue numbers and grouping into collections |
| `core/archive` | Opening comics: CBZ, CBR/CB7/CBT, PDF, covers and page cache |
| `core/source` | Sources: tablet folder (SAF) and SMB, read-only |
| `core/data` | Room, indexing (WorkManager), progress, downloads and backup |
| `feature/library` | Library, connections menu and NAS form |
| `feature/reader` | Reader, page animation, zoom and automatic contrast |

`core/model` and `core/library` do not depend on Android, so they can be reused in a future Linux app.

Technologies: Kotlin, Jetpack Compose, Room, WorkManager, [Apache Commons Compress](https://commons.apache.org/proper/commons-compress/) (CBZ), [libarchive-android](https://github.com/zhanghai/libarchive-android) (CBR/CB7/CBT), [smbj](https://github.com/hierynomus/smbj) (SMB) and `PdfRenderer` (PDF).

The technical decisions are summarised in [`CLAUDE.md`](CLAUDE.md) (in Portuguese).

## License

[MIT](LICENSE). The libraries used keep their own licenses (Apache 2.0, BSD and MIT), and the font uses the SIL Open Font License.

## Credits

- Title font: [Barlow Condensed](https://github.com/jpt/barlow), SIL Open Font License 1.1. The license is in `app/src/main/assets/licencas`.
- App icons designed for this project.
