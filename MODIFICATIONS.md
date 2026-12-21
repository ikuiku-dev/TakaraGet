# Modifications

TakaraGet is a modified version of the Android module (`mobile/`) of **OmniGet** 1.0.4 (changelog date 2026-12-13) by Antonio Leandro, https://github.com/tonhowtf/omniget, licensed under GPL-3.0.

This file is the notice that section 5(a) of the GPL-3.0 asks for: it says that the work was modified and when. All changes below were made between 2026-12-17 and 2026-12-18.

## Repository layout

- This repository is the content of OmniGet's `mobile/` folder, moved to the root. OmniGet's desktop app (`src/`, `src-tauri/` and the rest) is not included.
- The iOS project (`mobile/ios/`) and `scripts/build-rust-ios.sh` were removed; only Android is built and tested here.
- Added: `README.md`, `README.id.md`, this file, `LICENSE` (the GPL-3.0 text from OmniGet, unchanged), `licenses/Geist-OFL.txt`, `rust-toolchain.toml` (copied from OmniGet's root), `.gitignore`, `tsan-suppressions.txt`, `android/gradle/wrapper/gradle-wrapper.jar` (generated with Gradle 9.7.1; it was missing from the source).

## Files that were missing from the source and were recreated

- `Cargo.lock`: regenerated with `cargo generate-lockfile`.
- Geist and Geist Mono fonts (`android/glass/src/main/res/font/`): from the npm package `geist` 1.10.0 (SIL OFL 1.1).
- Demo stills (`android/app/src/main/res/drawable-nodpi/still_*.png`), the computer-settings illustration and `assets/llm-test-red.png`: generated placeholders, not the original pictures.

## Name and identity

- App name OmniGet → TakaraGet in every language; app ID `wtf.tonho.omniget` → `io.github.ikuiku_dev.takaraget`; version 1.0.4 (code 2) → 0.1.0 (code 1).
- New launcher icon and in-app logo (white gem on vermilion); OmniGet's logo is no longer used. `OmniGetLogo` → `AppLogo`.
- Saved files go to `TakaraGet` folders (Movies, Pictures, Music, Downloads), not `OmniGet`.
- User-Agent strings of the tools say `TakaraGet` instead of `OmniGet`.
- About screen: name from `app_name`, a line saying it is a fork of OmniGet and not affiliated, licence list corrected (the app said AGPL-3.0, the source is GPL-3.0; FFmpeg is built as LGPL 3.0 or later, not 2.1), OmniGet and AndroidX Media3 added. The demo stills footer now says the pictures are placeholders.
- Messages shown in the app: 81 Rust error and status messages that named OmniGet now say TakaraGet (the `tr!` keys and their translations in every locale file, and the Motion timeline message in `crates/omniget-mobile-tools/src/motion/mod.rs`). Tests that check those texts were updated (`config.rs` `human_dir_follows_language`, `ytdlp.rs`, `DemoData.kt`).
- Kept on purpose: the Kotlin package `wtf.tonho.omniget.*` and crate names (internal names, renaming them would touch every file); the credit to OmniGet; texts that refer to the OmniGet desktop app used for pairing; code of the shared Rust core that only the desktop version runs (AI agent and MCP tools, native messaging host, command-line help, desktop folders, desktop updater hints); test fixtures in `opds.rs`.

## Features

- Tools page (menu ⋯ › Tools): 42 tools. New Kotlin package `wtf.tonho.omniget.app.tools` (`Catalog.kt`, `ToolRunner.kt`, `ToolScreens.kt`, `NativeScreens.kt`, `CaptureService.kt`, `WebTool.kt`, `Json.kt`).
- Rust crate `omniget-mobile-tools`: new `cutout` (background remover) and `branding` (brand kit) modules; `similar` gained `describe` and `dhash`; the tool table in `run.rs` gained PDF merge and page ranges, cutout, branding and duplicate photos by path.
- Indonesian translation: `values-in/` for the app and the `glass` library.
- Manifest: screen-recorder foreground service (`mediaProjection`), `RECORD_AUDIO` (optional microphone), file-provider paths for the tools.
- Dependencies: AndroidX Media3 1.11.1 (ExoPlayer, UI, Transformer, Effect); JUnit 4.13.2 for unit tests.

## Build and performance

- Release build type with R8 minify and resource shrinking. Release signing reads the key from `android/keystore.properties` or from `TAKARAGET_KEYSTORE`, `TAKARAGET_KEYSTORE_PASSWORD`, `TAKARAGET_KEY_ALIAS`, `TAKARAGET_KEY_PASSWORD`; without them it falls back to the debug key and prints a warning. `.gitignore` excludes `android/keystore.properties`, `*.jks` and `*.keystore`; `proguard-rules.pro` keeps JNA, UniFFI and the core bindings.
- `omniget_boot.py`: the yt-dlp zip app is unpacked once per version so Python can cache compiled files (measured on the build host: `--version` 0.52–0.63 s → 0.20 s).
- Linux build fixes: `scripts/common.sh` uses GNU `stat -c %s` on Linux; `build-rust-android.sh` uses `.so` file names; `build-python.sh` uses GNU `tar` syntax; scripts made executable.

## Fixes

- `crates/omniget-mobile-tools/src/run.rs`, Transfer › Upload: the "Folder on server" field was used as the remote file name, so the file was uploaded under the folder's name. The file now goes inside that folder under its own name (`paths::upload_target`). Found by the new SFTP/FTP tests.
- `crates/omniget-mobile-tools/src/books/standardebooks.rs`: Standard Ebooks now answers a search with 401 unless the user is in its Patrons Circle (only the New Releases feed is open). The tool used to show `401 Unauthorized from Standard Ebooks`; it now says that search needs Patrons Circle membership and that an empty search lists the newest books.

## Tests and checks

- New unit tests: `android/app/src/test/.../tools/CatalogTest.kt` and `HelpersTest.kt`.
- `android/app/lint.xml`: `NewApi` ignored only for UniFFI-generated code under `target/mobile/kotlin/`.
- Lint fixes in existing code: `LocalResources` instead of `getString` in composables, `remember` for a `StateFlow` read in `SettingsScreens.kt`.
- `crates/omniget-mobile/src/remote/tests.rs`, test `save_resumes_after_reopen`: waits until the file stops growing before checking (it failed once under ThreadSanitizer because of timing). Test only; app code unchanged.
- New test feature `host-native-roots` in `omniget-mobile-tools` and `omniget-mobile` (off by default, never used for the app): lets a build for the computer also trust the computer's own certificates, for running the network test behind a proxy.
- New shared test code in `android/app/src/sharedTest/kotlin/` (used by both unit and phone tests): `ToolSamples.kt` (sample values and checks for every tool action, sample files, the hosts each network action calls) and `ToolScreenChecks.kt` (opens all 42 tool screens and checks them).
- New unit tests: `ToolActionsTest.kt` (every action through the real Rust core loaded with JNA; Board and Flashcards calls; Transfer against embedded SFTP and FTP servers; network actions against the real services with `-Ptakaraget.network=true`) and `ToolScreensTest.kt` (Robolectric, all 42 screens).
- New phone test: `android/app/src/androidTest/.../ToolsOnDeviceTest.kt`, run with `./gradlew :app:connectedDebugAndroidTest`.
- Test dependencies: JNA 5.17.0 (jar), Apache MINA SSHD 2.21.0 (SFTP), Apache FtpServer 1.2.1, slf4j-nop 2.0.17, Robolectric 4.18.1, Compose UI test (via the Compose BOM), AndroidX Test core/runner 1.7.0 and ext-junit 1.3.0. `testInstrumentationRunner` set to `AndroidJUnitRunner`.
