<div align="center">

# Powerfin

**Stream and cache your Jellyfin music library natively inside Poweramp on Android 12+.**

[![Latest Android Release](https://img.shields.io/github/v/release/Whatevser/powerfin?filter=app-v*&label=Android%20APK&color=2ea44f)](https://github.com/Whatevser/powerfin/releases/latest)
[![Android CI](https://github.com/Whatevser/powerfin/actions/workflows/build-android.yml/badge.svg)](https://github.com/Whatevser/powerfin/actions/workflows/build-android.yml)
[![Jellyfin Plugin CI](https://github.com/Whatevser/powerfin/actions/workflows/build-jellyfin-plugin.yml/badge.svg)](https://github.com/Whatevser/powerfin/actions/workflows/build-jellyfin-plugin.yml)
[![Android 12+](https://img.shields.io/badge/Android-12%2B%20(API%2031)-3DDC84?logo=android&logoColor=white)](https://github.com/Whatevser/powerfin/releases/latest)
[![Jellyfin 12.x](https://img.shields.io/badge/Jellyfin-10.11%20%2F%2012.x-00A4DC?logo=jellyfin&logoColor=white)](#optional-install-the-jellyfin-12x-plugin)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

</div>

---

**Powerfin** bridges your self-hosted **Jellyfin** music server directly into **Poweramp** using Android's Storage Access Framework (`DocumentsProvider`) and the official **Poweramp Track Provider API**. Your Jellyfin albums, tracks, cover art, lyrics, and playlists appear natively inside Poweramp's library — with Poweramp's full DSP/EQ engine, gapless playback, ratings, play counts, and 100% offline cached listening.

No separate music player UI to live in, no duplicate tracks from multi-artist albums, and no broken Recently Played history when songs get cached or evicted.

> [!NOTE]
> **AI-Generated Project:** Powerfin is primarily written by AI — specifically **Google Antigravity** (mostly powered by **Neon 4**) — under human direction, testing, and iteration. Please review the code and use at your own discretion; bug reports and pull requests are welcome.

---

## Standalone vs. Enhanced Plugin Mode

Powerfin works **out of the box** against any standard Jellyfin server — and automatically unlocks faster sync & deterministic transcoding when the optional **Powerfin Bridge** Jellyfin 12.x plugin is installed.

| Capability | Standard Jellyfin API *(No Plugin)* | Enhanced Mode *(Powerfin Bridge Plugin)* |
| :--- | :---: | :---: |
| Full Jellyfin music library in Poweramp | ✅ | ✅ |
| 100% offline audio & album art caching | ✅ | ✅ |
| Single-pass proxy-safe HTTP `206` streaming & seeking | ✅ | ✅ |
| Embedded & synced `.lrc` lyrics + scrobbling | ✅ | ✅ |
| Forward Proxy (HTTP/HTTPS + Auth) & Reverse Proxy | ✅ | ✅ |
| One-tap **Rescan Jellyfin** with live scan progress | ✅ | ✅ |
| **Sub-second incremental delta sync** (`/Powerfin/sync`) | — | ✅ |
| **Cached Opus / AAC (`+faststart` MP4) / MP3 transcoding** (`64k–320k`) | — | ✅ |
| **Auto-cleanup of server transcodes** when tracks are deleted | — | ✅ |

> Plugin-only options (such as transcode codec & bitrate) are automatically gated in the app when the plugin isn't installed, with live diagnostics and debug details if anything is misconfigured.

---

## Key Features

### Native Poweramp Integration
- **Canonical Zero-Duplicate Library Tree:** Exposes `Library/<Album — Artist>/<Track>` strictly 1:1 by `album_id`, eliminating multi-artist/featured-track duplicates.
- **Intact Poweramp History & Playlists:** Track identity (`documentId`, `title`, `lastModified`, `size`, `url`) never mutates when a song transitions between uncached, cached, and evicted — preserving **Recently Played**, **Recently Added**, play counts, ratings, and user playlists.
- **Dynamic Playlists:** Automatically maintains `Cached Offline.m3u8` (most recently cached/played) and `Favorites.m3u8` using encoded document IDs (`track%3A<id>`) so entries resolve with full metadata, artwork, and offline playback.
- **Lyrics & Scrobbling:** Serves embedded and synced `.lrc` lyrics on demand and scrobbles completed plays back to Jellyfin.
- **Clean Display Names & On-Demand Tag Repair:** Optional clean display names (strips leading track numbers and file extensions) plus one-tap **Repair Tags** (`ACTION_SCAN_TAGS` / non-destructive tag re-read) to work around Poweramp's occasional filename-fallback glitch.

### Offline Cache Manager & Streaming Bridge
- **Persistent Offline Storage:** Stores cached audio and deduplicated album cover JPEGs in persistent app storage (`getExternalFilesDir`) so Android's cache cleaner never wipes them.
- **Flexible Retention Policies:** Choose **Forever**, **Size Cap** (`1–32,000 MB`), or **Last Played** (`N` tracks) with an eviction preview before any change removes cached tracks.
- **Lookahead Pre-Caching & Codec Control:** Pre-cache `Off` / `1` / `2` / `3` / `5` upcoming album tracks automatically, pick `Original` / `Opus` / `AAC` / `MP3` at `64k–320k`, and inspect exact cached formats (`OPUS 128k (from FLAC)`, `MP3 (Original)`, etc.) in the **Cached Tracks** browser.
- **Smart Redundant Cleanup:** Scans and removes orphaned cached audio, orphaned/duplicate/corrupt album art, superseded codec duplicates, and abandoned temp files after tracks are removed from Jellyfin.
- **Anti-Freeze Loopback Bridge (`127.0.0.1`):**
  - Streams uncached tracks through a single shared `1×` background download (with up to 3× automatic upstream `Range` resume retries on proxy hiccups) so seeks never waste bandwidth or skip tracks.
  - Uses a lightweight, strictly on-demand silent `mediaPlayback` foreground service inside `:provider` only during active playback — protecting local loopback TCP sockets from Android 14+ Cached Apps Freezer (`SOCK_DESTROY`) while shutting down automatically when paused/idle.
  - Built-in **Playback Trace** viewer (newest first, one-tap copy) for instant diagnosis of HTTP transfers, retries, and lifecycle events.

### Networking, Security & App Management
- **Forward & Reverse Proxy Ready:** Structured URL form (`https://` / `http://`, default port `8096`), optional HTTP/HTTPS **Forward Proxy** with Basic Auth, and optional **Reverse Proxy** with subpath, Basic Auth (`X-Emby-Authorization`), and custom headers.
- **Encrypted Credentials & Portable Backups:** Passwords, tokens, and proxy secrets are stored encrypted with Android Keystore (`AES-256-GCM`). Schema-enforced **JSON Settings Export & Import** lets you back up or migrate configs with optional credential exclusion.
- **Compact Split ARM APKs & Obtainium Support:** R8-minified ~2.4 MB split APKs (`arm64-v8a` & `armeabi-v7a`) with built-in GitHub update checking (optionally routed through Forward Proxy) and one-tap **Add to Obtainium**.

---

## Architecture

```mermaid
flowchart LR
    PA["Poweramp (Android 12+)"]
    PR["Powerfin :provider\n(DocumentsProvider + 127.0.0.1 Bridge\n+ On-Demand Anti-Freeze Service)"]
    FS[("Persistent Offline Cache\n(Audio + Album Art + SQLite)")]
    PX["Optional Forward /\nReverse Proxy"]
    JF["Jellyfin Server\n(Standard API or Powerfin Bridge Plugin)"]

    PA -- "SAF / Track Provider IPC\n(CALL_GET_URL, Metadata, Art, Lyrics)" --> PR
    PA -- "HTTP/1.1 206 Byte-Range\n(127.0.0.1 + Device Token)" --> PR
    PR <--> FS
    PR -- "HTTPS / HTTP + Auth\n(1x Single-Pass + Range Resume)" --> PX
    PX <--> JF
```

---

## Quick Start

### 1. Install the Android App (Android 12+)
Download the APK matching your device from [**GitHub Releases**](https://github.com/Whatevser/powerfin/releases/latest):
- **`powerfin-android-arm64-v8a.apk`** — modern 64-bit ARM phones (most Android 12+ devices)
- **`powerfin-android-armeabi-v7a.apk`** — legacy 32-bit ARM devices

> **Auto-Updates with [Obtainium](https://github.com/ImranR98/Obtainium):** After installing Powerfin, scroll to **App Management** at the bottom of the app and tap **Add to Obtainium**. It imports a pre-filtered GitHub config that tracks only `Powerfin Android` releases and selects your CPU architecture automatically.

### 2. Optional: Install the Jellyfin 12.x Plugin
1. In Jellyfin, go to **Dashboard → Plugins → Repositories → Add** and enter:
   ```text
   https://raw.githubusercontent.com/Whatevser/powerfin/main/manifest.json
   ```
2. Open the **Catalog**, install **Powerfin Bridge**, and restart Jellyfin.
3. *(Optional)* Customize default transcode codec, bitrate, FFmpeg concurrency, and server cache cap under **Dashboard → Plugins → Powerfin Bridge**.

### 3. Connect Powerfin to Poweramp
1. Open **Powerfin**, enter your Jellyfin server details, and sign in (Enhanced Plugin vs. Standard API mode is detected automatically).
2. Tap **System App Settings** (or **Battery Unrestricted**) and set Powerfin's battery usage to **Unrestricted** so Android permits background audio-bridge protection and lookahead caching.
3. Open **Poweramp → Settings → Library → Music Folders → Add folder or storage → Powerfin** and select the **Powerfin** root so `Library/`, `Cached Offline.m3u8`, and `Favorites.m3u8` are indexed together.

---

## Troubleshooting

- **Tracks skip a few seconds before ending (especially with screen off):**
  1. Confirm Powerfin is set to **Unrestricted** under Android App Info → Battery (and on OEM ROMs like Nubia/Redmagic/MIUI/ColorOS, allow background activity / autostart).
  2. Open **Powerfin → Playback Trace** right after a skip and check for `FGS_BLOCKED`, `TRUNCATED`, or `UPSTREAM_INCOMPLETE`. You can tap **Copy** and include it in a [Bug Report](https://github.com/Whatevser/powerfin/issues/new?template=bug_report.yml).
- **Poweramp displays raw filenames like `01. Song.mp3` instead of track titles:**
  - Enable **Clean Track Display Names** in Powerfin and/or tap **Repair Tags** (`Scan Missing Tags` or `Re-read All Tags`).
- **Migrating from the old `poweramp-jellyfin-plugin` repo URL:**
  - **Jellyfin:** Update the plugin repository URL in Jellyfin Dashboard to `https://raw.githubusercontent.com/Whatevser/powerfin/main/manifest.json`.
  - **Obtainium:** Update the app URL in Obtainium to `https://github.com/Whatevser/powerfin` (or tap **Add to Obtainium** in `v1.2.6+`).

---

## Releases & CI

Android APKs and the Jellyfin plugin are built and released **independently**:

- **Android (`build-android.yml`):** Runs on `android-app/**` changes and `app-v*` tags; executes JVM unit tests (`SettingsSchemaTest`, `LocalCachedAudioServerTest`, `CacheAndDisplayNameTest`, `AppUpdateAndObtainiumTest`, `PowerampTrackProviderConstsTest`, `JellyfinPluginJsonParsingTest`), builds & verifies signed split APKs, and publishes `Powerfin Android v<version>` (`make_latest: true`, APKs only).
- **Jellyfin Plugin (`build-jellyfin-plugin.yml`):** Runs on `jellyfin-plugin/**` changes and `plugin-v*` tags; builds `.NET 10` `Jellyfin.Plugin.Powerfin_<version>.zip`, publishes `Powerfin Jellyfin Plugin v<version>` (`make_latest: false`, plugin ZIP only), and updates `manifest.json`.

See [CONTRIBUTING.md](CONTRIBUTING.md) for local build instructions and project invariants.

---

## Disclaimer & License

- **AI Authorship:** This codebase (both the Android app and Jellyfin plugin) is predominantly AI-authored using **Google Antigravity** (mostly with **Neon 4**), guided and tested by the repository maintainer.
- **Independent Community Project:** Powerfin is an independent open-source project and is not affiliated with, endorsed by, or officially connected to **Poweramp / Max MP** or the **Jellyfin Project**. All product names and trademarks belong to their respective owners.
- **License:** Licensed under the [GNU General Public License v3.0](LICENSE).
