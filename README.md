<h1 align="center">TakaraGet <sub>宝</sub></h1>

<p align="center"><i>Takara (宝) is Japanese for "treasure".</i></p>

<p align="center">
  A download app and a toolbox of 42 tools for Android, for students, content creators and analysts.<br/>
  An unofficial fork of the Android module of <a href="https://github.com/tonhowtf/omniget">OmniGet</a> by Antonio Leandro.
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-2AA845?style=flat-square" alt="License GPL-3.0" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square" alt="Android 8.0 or newer" />
  <img src="https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64-555?style=flat-square" alt="ABIs" />
</p>

<p align="center">
  <b>English</b> · <a href="README.id.md">Bahasa Indonesia</a>
</p>

> [!IMPORTANT]
> **Not affiliated with OmniGet.** TakaraGet is a separate project built on OmniGet's GPL-3.0 source. The original OmniGet is a desktop app for Windows, macOS and Linux, published only at [github.com/tonhowtf/omniget](https://github.com/tonhowtf/omniget) and [getomniget.com](https://getomniget.com). Please don't send TakaraGet questions to the OmniGet project.

> [!WARNING]
> **Status: early, not yet tested on a phone.** Every check listed under [Tests](#tests) ran on a Linux build server, including every tool action through the real Rust core (network actions against the real services) and all 42 tool screens in Robolectric. Nobody has installed this build on a real device or an emulator yet; a phone test suite is included (see [Testing on a phone](#testing-on-a-phone)) but has not been run. APKs under Releases, if any, are signed with a debug key unless stated otherwise. Expect bugs.

## Contents

- [What it is](#what-it-is)
- [The 42 tools](#the-42-tools)
- [Install](#install)
- [Build from source](#build-from-source)
- [Release signing key](#release-signing-key)
- [Tests](#tests)
- [Testing on a phone](#testing-on-a-phone)
- [Known limits](#known-limits)
- [Permissions](#permissions)
- [What changed from OmniGet](#what-changed-from-omniget)
- [License and credits](#license-and-credits)

## What it is

The OmniGet source tree contains an Android app (`mobile/`) that OmniGet has not released; OmniGet's own README says there is no Android version. TakaraGet takes that Android module, builds it, and adds a Tools page.

What the code contains:

- **Downloads on the phone.** Paste or share a link and the app downloads it with an engine that runs on the phone: Python 3.14.10 with yt-dlp 2026.11.23, QuickJS 2026-06-04 and FFmpeg 9.1 (with LAME 3.100 and dav1d 1.5.5). Files go to Movies, Pictures and Music in a `TakaraGet` folder.
- **Pair with OmniGet on a computer.** The original pairing code is kept: scan the QR code from OmniGet's desktop app (Settings › Phones) to see and start downloads on that computer and save its files to the phone. This needs the official OmniGet desktop app, which is not part of this repository.
- **Library and search** tabs, and a share target ("Download with TakaraGet").
- **Tools page** with 42 tools (menu ⋯ › Tools), listed below.
- **English and Indonesian** interface. Indonesian is used when the phone's language is Indonesian.

## The 42 tools

36 tools follow the tools of OmniGet's desktop app. OmniGet's "Repo to Prompt" tool was left out on purpose. 6 tools are new in TakaraGet (marked **new**).

Most tools run their logic in Rust on the phone (`crates/omniget-mobile-tools`). Some are Android screens (players, recorder, studio, whiteboard, flashcards, timer). The social tools open the real website inside the app; they are not separate clients.

### Study
| Tool | What it does |
|---|---|
| Flashcards **new** | Spaced-repetition cards (SM-2 style): import from notes, study what is due, quiz yourself |
| Citations **new** | APA, MLA, IEEE, Chicago and BibTeX from a DOI or typed in |
| Table analyst **new** | Stats, filter, sort, group with sums and histograms for CSV data |
| Text stats **new** | Word count, reading time, readability, keywords, change case |
| Focus timer **new** | Pomodoro work and break rounds; keeps the screen on, beeps at the end |
| Research | Search several platforms with your own research API key |

### Create
| Tool | What it does |
|---|---|
| Converter | JSON, YAML, TOML, CSV and XML to each other |
| PDF tools | Inspect, compress, pull images, merge, pick and rotate pages |
| Background remover | Remove a plain background and get a transparent PNG |
| Screen recorder | Record the screen to MP4, with the microphone if you want |
| Video studio | Trim, reframe to 9:16, 1:1 or 4:5, add a title, mute (Media3 Transformer) |
| Dictation | Speak and get text, using the phone's speech recognizer |
| QR maker **new** | QR codes for text, links, Wi-Fi and contacts |

### Media
| Tool | What it does |
|---|---|
| Music player | Speed control and synced LRC lyrics |
| Video player | Plays video; reads M3U playlists and shifts subtitle timing |
| Video site | The mobile video website, with "Download this page" |
| Free books | Public-domain books and OPDS catalogs |
| Gallery | Opens the Library |
| Duplicate photos | Exact and look-alike pictures |

### Design
| Tool | What it does |
|---|---|
| Brand kit | Colour scales, fonts, voice, CSS and design tokens from one colour |
| Colour palette | Contrast check, scales, gradients, colours from a picture |
| Fonts | Browse open fonts and their CSS |
| Icons | Search open icon sets and get SVG |
| Motion | Read Lottie files and check timelines |
| Whiteboard | Sketch and save boards in an Excalidraw-compatible format |
| UI components | Browse a UI component registry and its code |

### Social (websites in the in-app browser)
Chat web, Community chat, Short posts, Photo feed, Short videos, Forums, Idea boards, Code hosting, Messenger web, and a free Browser. Each has a "Download this page" button that hands the page to the downloader.

### Developer
| Tool | What it does |
|---|---|
| Developer utilities | JSON, JWT, Base64, URL, hash, UUID, time, regex, diff |
| API client | Send HTTP requests and read the reply |
| Web reader | Page to clean text or Markdown; pick parts with CSS selectors |
| File transfer | FTP, FTPS and SFTP: list, upload, download, rename, delete |

### System and games
| Tool | What it does |
|---|---|
| Storage cleaner | Shows what takes space; clears only the tools' scratch files |
| Champion stats | Champion list and ability cooldowns for a popular MOBA |

## Install

APK files, if the maintainer has published them, are on this repository's Releases page.

- `arm64-v8a` is for almost every phone made since 2017.
- `x86_64` is for emulators and a few tablets.

An APK built without a release key is signed with the debug key (see [Release signing key](#release-signing-key)). Android still warns that it comes from an unknown source, because it is installed outside the Play Store. It has its own app ID (`io.github.ikuiku_dev.takaraget`), so it installs next to any other app and does not replace it.

## Build from source

Built and tested on Linux (x86_64). These are the exact versions used for the build in this repository:

| Tool | Version |
|---|---|
| Rust | 1.97.0 (pinned in `rust-toolchain.toml`), targets `aarch64-linux-android`, `x86_64-linux-android` |
| cargo-ndk | 4.1.2 |
| Android SDK | platform `android-37.0`, build-tools 37.0.0 |
| Android NDK | 28.2.13676358 |
| Gradle | 9.7.1 (the wrapper in `android/` downloads it) |
| JDK | 21 (OpenJDK 21 was used) |
| Android Gradle Plugin / Kotlin | 9.3.3 / 2.4.21 |
| Also needed for the engine | `curl`, `gpg`, `make`, `pkg-config`, `zip`, `rsync`, a host C compiler, `python3` |

```sh
# 1. Rust toolchain
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk --locked

# 2. Android SDK and NDK (with sdkmanager from the Android command-line tools)
sdkmanager "platforms;android-37.0" "build-tools;37.0.0" "ndk;28.2.13676358"
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/28.2.13676358

# 3. Rust core for Android (writes target/mobile/)
scripts/build-rust-android.sh

# 4. Download engine: downloads Python, yt-dlp, QuickJS, LAME, dav1d and FFmpeg,
#    checks their SHA-256 (and GPG signatures for yt-dlp, FFmpeg and dav1d), builds them
#    (writes target/android-engine/stage/)
scripts/android-engine/build.sh

# 5. APK (writes android/app/build/outputs/apk/release/)
cd android
./gradlew :app:assembleRelease
```

Step 4 is the slow one and needs network access to python.org, github.com (yt-dlp), bellard.org, ffmpeg.org, downloads.sourceforge.net and download.videolan.org. It skips steps whose inputs have not changed, so it is safe to run again.

The release build uses R8 (minify and shrink resources). Without a release key the APK is signed with the debug key and Gradle prints the warning `TakaraGet: no release keystore configured`.

## Release signing key

`android/app/build.gradle.kts` reads the release key from outside the repository: from `android/keystore.properties` or from environment variables. That file and every `*.jks` / `*.keystore` file are in `.gitignore`, so they are not committed. Never commit the key or its passwords.

```sh
# 1. Make the key once and keep it outside the repository (keytool comes with the JDK)
keytool -genkeypair -v -keystore ~/takaraget-release.jks -storetype PKCS12 \
  -alias takaraget -keyalg RSA -keysize 4096 -validity 10000

# 2. Write android/keystore.properties (not committed)
storeFile=/home/you/takaraget-release.jks
storePassword=your-key-password
keyAlias=takaraget
keyPassword=your-key-password

# 3. Build
cd android && ./gradlew :app:assembleRelease
```

Instead of the file you can set `TAKARAGET_KEYSTORE`, `TAKARAGET_KEYSTORE_PASSWORD`, `TAKARAGET_KEY_ALIAS` and `TAKARAGET_KEY_PASSWORD` (for example from GitHub Actions secrets). Check the result with `apksigner verify --print-certs`. Keep a backup of the key and its password: an update only installs over the old version when it is signed with the same key. With a PKCS12 key, `storePassword` and `keyPassword` are the same.

## Tests

Run on 2026-12-18 on the code in this repository, on a Linux x86_64 server:

| Check | Command | Result |
|---|---|---|
| Rust lint | `cargo clippy --workspace --all-targets -- -D warnings` | Pass, 0 warnings |
| Rust tests | `cargo test --workspace --no-fail-fast` | 569 passed, 0 failed, 5 ignored |
| Data races | Same tests under ThreadSanitizer (nightly, `-Zsanitizer=thread -Zbuild-std`) | 0 races reported, 569 passed, 0 failed |
| Android unit tests | `./gradlew test` | 28 tests: 27 passed, 0 failed, 1 skipped (the network test, off by default). Details below |
| Network actions | `./gradlew :app:testDebugUnitTest -Ptakaraget.network=true` | 15 of 15 actions passed against the real services (17 runs); 3 Research actions skipped (need your own key) |
| Every tool action | `ToolActionsTest` (part of `./gradlew test`) | 49 offline actions passed through the real Rust core; the 6 file-transfer actions passed over SFTP and FTP |
| Every tool screen | `ToolScreensTest` (Robolectric, part of `./gradlew test`) | 42 of 42 screens open and show their content |
| Android lint | `./gradlew lint` (app, glass, engine) | 0 errors (warnings: app 74, glass 7, engine 6) |
| Phone test suite | `./gradlew :app:assembleDebugAndroidTest` | Compiles; not yet run on a phone |
| Release APK | `./gradlew :app:assembleRelease` | Built: arm64-v8a 29.7 MB, x86_64 30.9 MB (debug-signed here, see [Release signing key](#release-signing-key)) |

Tests in `android/app/src/test/`:

- **`ToolActionsTest`** runs every action on the Tools page the way the app does: sample form values (`src/sharedTest/.../ToolSamples.kt`) go through `buildArgs` and `resolvePlaces` into the real Rust core (`libomniget_mobile` built for the computer, loaded through JNA as on the phone). Each answer must be `ok` with sensible data (for example Title Case really gives "Halo Dunia Kampus"). It also covers the calls of the Board and Flashcards screens. The Transfer tool is tested against SFTP (Apache MINA SSHD) and FTP (Apache FtpServer) servers that the test starts on 127.0.0.1: make a folder, upload, list, download, rename, delete the file, delete the folder. It needs `cargo build -p omniget-mobile --lib` first; without it the test is skipped with a message.
- **`ToolScreensTest`** opens the 42 tools through `ToolRoute` in Robolectric and checks the title, the Run button, the first button of each native screen, the in-app browser on the right site, and the jump to the Library tab for the gallery.
- **Network actions** (18 actions: DOI citations, books, OPDS, fonts, icons, UI components, API client, web reader, League, Research) call the real services with `./gradlew :app:testDebugUnitTest -Ptakaraget.network=true`. See the notes below for the result.

How to run the race check:

```sh
rustup toolchain install nightly --component rust-src
RUSTUP_TOOLCHAIN=nightly CARGO_TARGET_DIR=target/tsan \
RUSTFLAGS="-Zsanitizer=thread" RUSTDOCFLAGS="-Zsanitizer=thread" \
TSAN_OPTIONS="suppressions=$PWD/tsan-suppressions.txt" \
cargo test -Zbuild-std --target x86_64-unknown-linux-gnu --workspace --no-fail-fast
```

Notes on these results, so nothing is overstated:

- A fresh copy of this repository was also built from scratch through step 3 and step 5 with `./gradlew` (the wrapper downloaded Gradle 9.7.1). The download engine from step 4 was reused from the earlier build, not rebuilt in that copy.
- The computer tests do **not** replace a phone: screen recording, the video studio, dictation, the players, the camera and real web pages can only be checked on a device (see [Testing on a phone](#testing-on-a-phone)). Robolectric only makes sure the screens open.
- **Network actions against the real services (Dec 18, 2026, build server):** all 15 that can run without a key passed, 17 runs in all: DOI citation, API client, book search (Gutendex, Open Library and Standard Ebooks), OPDS catalog (Project Gutenberg), web reader fetch and select, fonts (list, details), icons (search, set, collections), UI components (list, item), League (champion, champions). The 3 Research actions need the user's own Scrape Creators key and were skipped. **Standard Ebooks:** only its New Releases feed is open to everyone. Searching its catalog needs a Patrons Circle membership (the site answers 401), so with a search word the tool now says that plainly and suggests leaving the search empty to see the newest books; the test checks that message. On a phone, `ToolsOnDeviceTest` runs the same actions over the phone's internet.
- These tests found one bug, now fixed: **Transfer › Upload** treated "Folder on server" as a file name, so the file was uploaded under the folder's name. Now the file goes inside the folder with its own name.
- 5 Rust tests are marked `#[ignore]` because they need the internet or are doc examples; they did not run.
- `tsan-suppressions.txt` hides one known false report inside tokio's IO driver (epoll readiness). It suppresses nothing in this project's code.
- `android/app/lint.xml` turns off the `NewApi` check only for the Kotlin code that UniFFI generates (it already checks the API level at run time). There are no lint errors. Warnings remain; the most common kinds are plural-string hints, dependencies not declared in the version catalog, possible static-field leaks of a Context, and unused resources.

## Testing on a phone

The suite `android/app/src/androidTest/.../ToolsOnDeviceTest.kt` runs the same checks on a real phone, with the Rust core inside the app:

- every offline action through `ToolRunner` (what the Run button calls),
- every network action against the real service over the phone's internet,
- the Board and Flashcards screen calls,
- all 42 tool screens open, and every web tool really loads its site,
- Developer tools filled in by typing, Run pressed, and the result shown on screen.

Steps:

1. On the phone: **Settings › About phone**, tap **Build number** 7 times, then open **Settings › System › Developer options** and turn on **USB debugging**.
2. Connect the phone to the computer with a USB cable and allow that computer on the phone. `adb devices` must list the phone.
3. From the `android/` folder:

```sh
./gradlew :app:connectedDebugAndroidTest
# without network actions:
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.network=false
# with your own Research key (cleared again after the test):
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.researchKey=YOUR_KEY
```

Gradle installs the debug build of TakaraGet and its test app, runs the tests and writes a report to `android/app/build/reports/androidTests/connected/`. File transfer is not tested on the phone because it needs a server of your own.

## Known limits

- **Not tested on a phone or emulator.** The build server has no virtualization acceleration (KVM), so the Android emulator cannot run there. Screen recording, the video studio, dictation, the players and the camera QR scanner are only tested as far as their screen opening in Robolectric. The phone suite is under [Testing on a phone](#testing-on-a-phone).
- **Release signing is set up, but the APK here is still debug-signed.** The release signing config is in place; the maintainer has to make and keep the key (see [Release signing key](#release-signing-key)).
- **Network tools depend on outside services.** They passed on Dec 18, 2026, but a service can change or go down. Standard Ebooks search needs a Patrons Circle membership; without one, only its newest books are listed. The 3 Research actions were not tried, because they need your own Scrape Creators key.
- **Pairing needs the official OmniGet desktop app.** That app is not in this repository, and pairing between this fork and OmniGet has not been tested.
- **Social tools are websites.** They show each site's own web version; what works depends on the site.
- **OmniGet is still named where intended.** Messages shown in the app now say TakaraGet. OmniGet is still named in the credits, in texts about pairing with the OmniGet desktop app, and in parts of the Rust core that only the desktop version uses (AI/MCP tools, command-line help, the desktop updater). Internal names (the Kotlin package `wtf.tonho.omniget`, crate names) were kept.
- **Placeholder images.** A few demo pictures and one illustration in the original source were missing and were replaced with generated placeholders.
- **iOS is not included.** The original iOS project was left out of this repository.

## Permissions

| Permission | Why |
|---|---|
| Internet, network state | Downloads and online tools |
| Foreground service (data sync), notifications | Downloads keep running with a progress notification |
| Foreground service (media projection) | Screen recorder, only after you allow it |
| Microphone (optional) | Screen recorder audio, only when you turn it on |
| Camera (optional) | Scanning the pairing QR code |
| Wi-Fi multicast | Finding the paired computer on the local network |

## What changed from OmniGet

The full list, with dates, is in [MODIFICATIONS.md](MODIFICATIONS.md). In short:

- New name, app ID and launcher icon, so it is never mistaken for OmniGet.
- Tools page with 42 tools (36 following OmniGet's desktop tools, without Repo to Prompt, and 6 new ones).
- Indonesian translation of the whole interface.
- Release build with R8, and a faster yt-dlp start (the yt-dlp package is unpacked once so Python can cache compiled files).
- Build fixes for Linux (GNU `stat` and `tar`, `.so` file names).
- One timing-sensitive test made robust under ThreadSanitizer.

## License and credits

TakaraGet is free software under the **GNU General Public License v3.0**, the same license as OmniGet. See [LICENSE](LICENSE). You may use, study, change and share it; if you share a changed version, you must share its source under the same license.

- **OmniGet** by Antonio Leandro ([tonhowtf](https://github.com/tonhowtf)), GPL-3.0: the base of this whole project. "OmniGet" is the name of that project; TakaraGet uses it only to credit it.
- Bundled or built from source: yt-dlp (Unlicense), FFmpeg (built as LGPL 3.0 or later, without GPL or non-free parts), LAME (LGPL), dav1d (BSD-2-Clause), Python (PSF License), QuickJS (MIT), OpenSSL 3 (Apache-2.0).
- Android libraries: Jetpack Compose, AndroidX Media3, CameraX (Apache-2.0), ZXing (Apache-2.0), Kyant0 backdrop and shapes (Apache-2.0), AndroidLiquidGlass (Apache-2.0), JNA (Apache-2.0 / LGPL-2.1), UniFFI (MPL-2.0).
- Rust: pdfcraft, including parts of hayro (MIT / Apache-2.0, in `vendor/pdfcraft`), plus the crates listed in `Cargo.lock`, each under its own license.
- Fonts: Geist and Geist Mono by Vercel, SIL Open Font License 1.1 ([licenses/Geist-OFL.txt](licenses/Geist-OFL.txt)).
- Icons: Hugeicons Free (MIT), Simple Icons (CC0).
