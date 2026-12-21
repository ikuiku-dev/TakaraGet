<h1 align="center">TakaraGet <sub>宝</sub></h1>

<p align="center"><i>Takara (宝) dalam bahasa Jepang berarti "harta".</i></p>

<p align="center">
  Aplikasi pengunduh dan kotak 42 alat untuk Android, bagi mahasiswa, kreator konten dan analis.<br/>
  Fork tidak resmi dari modul Android <a href="https://github.com/tonhowtf/omniget">OmniGet</a> karya Antonio Leandro.
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-2AA845?style=flat-square" alt="Lisensi GPL-3.0" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square" alt="Android 8.0 atau lebih baru" />
  <img src="https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64-555?style=flat-square" alt="ABI" />
</p>

<p align="center">
  <a href="README.md">English</a> · <b>Bahasa Indonesia</b>
</p>

> [!IMPORTANT]
> **Tidak berafiliasi dengan OmniGet.** TakaraGet adalah proyek terpisah yang dibangun dari kode sumber OmniGet berlisensi GPL-3.0. OmniGet asli adalah aplikasi desktop untuk Windows, macOS dan Linux, yang hanya diterbitkan di [github.com/tonhowtf/omniget](https://github.com/tonhowtf/omniget) dan [getomniget.com](https://getomniget.com). Mohon jangan kirim pertanyaan tentang TakaraGet ke proyek OmniGet.

> [!WARNING]
> **Status: tahap awal, belum dicoba di ponsel.** Semua pemeriksaan di bagian [Pengujian](#pengujian) dijalankan di server build Linux, termasuk setiap aksi alat lewat inti Rust yang asli (aksi jaringan ke layanan aslinya) dan semua 42 layar alat di Robolectric. Build ini belum pernah dipasang di perangkat asli maupun emulator; paket uji untuk ponsel sudah ada (lihat [Uji di ponsel](#uji-di-ponsel)) tetapi belum dijalankan. APK di Releases, jika ada, ditandatangani dengan kunci debug kecuali disebutkan lain. Kemungkinan masih ada bug.

## Isi

- [Apa ini](#apa-ini)
- [42 alat](#42-alat)
- [Pemasangan](#pemasangan)
- [Build dari kode sumber](#build-dari-kode-sumber)
- [Kunci tanda tangan rilis](#kunci-tanda-tangan-rilis)
- [Pengujian](#pengujian)
- [Uji di ponsel](#uji-di-ponsel)
- [Batasan yang diketahui](#batasan-yang-diketahui)
- [Izin aplikasi](#izin-aplikasi)
- [Perubahan dari OmniGet](#perubahan-dari-omniget)
- [Lisensi dan kredit](#lisensi-dan-kredit)

## Apa ini

Kode sumber OmniGet berisi aplikasi Android (`mobile/`) yang belum dirilis oleh OmniGet; README OmniGet sendiri menyebut belum ada versi Android. TakaraGet mengambil modul Android itu, mem-build-nya, dan menambahkan halaman Tools.

Isi kodenya:

- **Unduhan di ponsel.** Tempel atau bagikan tautan, lalu aplikasi mengunduhnya dengan mesin yang berjalan di ponsel: Python 3.14.10 dengan yt-dlp 2026.11.23, QuickJS 2026-06-04 dan FFmpeg 9.1 (dengan LAME 3.100 dan dav1d 1.5.5). File disimpan ke Movies, Pictures dan Music di folder `TakaraGet`.
- **Pasangkan dengan OmniGet di komputer.** Kode pemasangan asli dipertahankan: pindai kode QR dari aplikasi desktop OmniGet (Settings › Phones) untuk melihat dan memulai unduhan di komputer itu, lalu menyimpan filenya ke ponsel. Fitur ini butuh aplikasi desktop OmniGet resmi, yang tidak termasuk dalam repositori ini.
- **Tab Pustaka dan Cari**, serta menu bagikan ("Unduh dengan TakaraGet").
- **Halaman Tools** dengan 42 alat (menu ⋯ › Tools), daftarnya di bawah.
- **Tampilan bahasa Inggris dan Indonesia.** Bahasa Indonesia dipakai jika bahasa ponsel diatur ke Indonesia.

## 42 alat

36 alat mengikuti alat di aplikasi desktop OmniGet. Alat "Repo to Prompt" dari OmniGet sengaja tidak dimasukkan. 6 alat baru di TakaraGet (ditandai **baru**).

Sebagian besar alat menjalankan logikanya dengan Rust di ponsel (`crates/omniget-mobile-tools`). Beberapa berupa layar Android (pemutar, perekam, studio, papan tulis, flashcard, timer). Alat sosial membuka situs web aslinya di dalam aplikasi; itu bukan klien terpisah.

### Belajar
| Alat | Fungsinya |
|---|---|
| Flashcard **baru** | Kartu dengan pengulangan berjarak (gaya SM-2): impor dari catatan, pelajari yang jatuh tempo, kuis diri sendiri |
| Sitasi **baru** | APA, MLA, IEEE, Chicago dan BibTeX dari DOI atau ketik manual |
| Analis tabel **baru** | Statistik, filter, urutkan, kelompokkan dengan jumlah dan histogram untuk data CSV |
| Statistik teks **baru** | Jumlah kata, waktu baca, keterbacaan, kata kunci, ubah huruf besar/kecil |
| Timer fokus **baru** | Putaran kerja dan istirahat Pomodoro; layar tetap menyala, berbunyi di akhir |
| Riset | Cari di beberapa platform dengan kunci API riset milik sendiri |

### Kreasi
| Alat | Fungsinya |
|---|---|
| Konverter | JSON, YAML, TOML, CSV dan XML satu sama lain |
| Alat PDF | Periksa, kompres, ambil gambar, gabungkan, pilih dan putar halaman |
| Hapus latar | Hapus latar polos dan dapatkan PNG transparan |
| Rekam layar | Rekam layar ke MP4, bisa dengan mikrofon |
| Studio video | Potong, ubah rasio ke 9:16, 1:1 atau 4:5, tambah judul, bisukan (Media3 Transformer) |
| Dikte | Bicara lalu jadi teks, memakai pengenal suara ponsel |
| Pembuat QR **baru** | Kode QR untuk teks, tautan, Wi-Fi dan kontak |

### Media
| Alat | Fungsinya |
|---|---|
| Pemutar musik | Atur kecepatan dan lirik LRC yang tersinkron |
| Pemutar video | Memutar video; membaca daftar putar M3U dan menggeser waktu subtitle |
| Situs video | Situs video versi seluler, dengan "Unduh halaman ini" |
| Buku gratis | Buku domain publik dan katalog OPDS |
| Galeri | Membuka Pustaka |
| Foto kembar | Gambar yang sama persis dan yang mirip |

### Desain
| Alat | Fungsinya |
|---|---|
| Brand kit | Skala warna, font, gaya bahasa, CSS dan design token dari satu warna |
| Palet warna | Cek kontras, skala, gradien, warna dari gambar |
| Font | Jelajahi font terbuka dan CSS-nya |
| Ikon | Cari set ikon terbuka dan dapatkan SVG |
| Animasi | Baca file Lottie dan periksa timeline |
| Papan tulis | Sketsa dan simpan papan dalam format yang kompatibel dengan Excalidraw |
| Komponen UI | Jelajahi registri komponen UI dan kodenya |

### Sosial (situs web di browser dalam aplikasi)
Chat web, Chat komunitas, Postingan singkat, Feed foto, Video pendek, Forum, Papan ide, Hosting kode, Messenger web, dan Browser bebas. Masing-masing punya tombol "Unduh halaman ini" yang meneruskan halaman ke pengunduh.

### Pengembang
| Alat | Fungsinya |
|---|---|
| Utilitas developer | JSON, JWT, Base64, URL, hash, UUID, waktu, regex, diff |
| Klien API | Kirim permintaan HTTP dan baca balasannya |
| Pembaca web | Halaman jadi teks bersih atau Markdown; pilih bagian dengan selektor CSS |
| Transfer file | FTP, FTPS dan SFTP: daftar, unggah, unduh, ganti nama, hapus |

### Sistem dan game
| Alat | Fungsinya |
|---|---|
| Pembersih penyimpanan | Menunjukkan apa yang memakan ruang; hanya menghapus file sementara milik alat |
| Statistik champion | Daftar champion dan cooldown skill untuk sebuah game MOBA populer |

## Pemasangan

File APK, jika pengelola sudah menerbitkannya, ada di halaman Releases repositori ini.

- `arm64-v8a` untuk hampir semua ponsel buatan sejak 2017.
- `x86_64` untuk emulator dan beberapa tablet.

APK yang di-build tanpa kunci rilis ditandatangani dengan kunci debug (lihat [Kunci tanda tangan rilis](#kunci-tanda-tangan-rilis)). Android tetap memperingatkan bahwa aplikasi berasal dari sumber tak dikenal, karena dipasang di luar Play Store. App ID-nya sendiri (`io.github.ikuiku_dev.takaraget`), jadi terpasang berdampingan dengan aplikasi lain dan tidak menimpanya.

## Build dari kode sumber

Di-build dan diuji di Linux (x86_64). Ini versi persis yang dipakai untuk build di repositori ini:

| Alat | Versi |
|---|---|
| Rust | 1.97.0 (dikunci di `rust-toolchain.toml`), target `aarch64-linux-android`, `x86_64-linux-android` |
| cargo-ndk | 4.1.2 |
| Android SDK | platform `android-37.0`, build-tools 37.0.0 |
| Android NDK | 28.2.13676358 |
| Gradle | 9.7.1 (wrapper di `android/` mengunduhnya) |
| JDK | 21 (yang dipakai OpenJDK 21) |
| Android Gradle Plugin / Kotlin | 9.3.3 / 2.4.21 |
| Juga dibutuhkan untuk mesin unduhan | `curl`, `gpg`, `make`, `pkg-config`, `zip`, `rsync`, compiler C untuk host, `python3` |

```sh
# 1. Toolchain Rust
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk --locked

# 2. Android SDK dan NDK (dengan sdkmanager dari Android command-line tools)
sdkmanager "platforms;android-37.0" "build-tools;37.0.0" "ndk;28.2.13676358"
export ANDROID_HOME=/path/ke/android-sdk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/28.2.13676358

# 3. Inti Rust untuk Android (menulis ke target/mobile/)
scripts/build-rust-android.sh

# 4. Mesin unduhan: mengunduh Python, yt-dlp, QuickJS, LAME, dav1d dan FFmpeg,
#    mengecek SHA-256 (dan tanda tangan GPG untuk yt-dlp, FFmpeg dan dav1d), lalu mem-build-nya
#    (menulis ke target/android-engine/stage/)
scripts/android-engine/build.sh

# 5. APK (menulis ke android/app/build/outputs/apk/release/)
cd android
./gradlew :app:assembleRelease
```

Langkah 4 paling lama dan butuh akses internet ke python.org, github.com (yt-dlp), bellard.org, ffmpeg.org, downloads.sourceforge.net dan download.videolan.org. Langkah yang masukannya tidak berubah akan dilewati, jadi aman dijalankan ulang.

Build rilis memakai R8 (minify dan shrink resources). Tanpa kunci rilis, APK ditandatangani dengan kunci debug dan Gradle mencetak peringatan `TakaraGet: no release keystore configured`.

## Kunci tanda tangan rilis

`android/app/build.gradle.kts` membaca kunci rilis dari luar repositori: dari file `android/keystore.properties` atau dari variabel lingkungan. File itu dan semua file `*.jks` / `*.keystore` ada di `.gitignore`, jadi tidak ikut ter-commit. Jangan pernah meng-commit kunci atau kata sandinya.

```sh
# 1. Buat kunci sekali saja, simpan di luar repositori (keytool ikut terpasang bersama JDK)
keytool -genkeypair -v -keystore ~/takaraget-release.jks -storetype PKCS12 \
  -alias takaraget -keyalg RSA -keysize 4096 -validity 10000

# 2. Tulis android/keystore.properties (tidak di-commit)
storeFile=/home/kamu/takaraget-release.jks
storePassword=kata-sandi-kunci
keyAlias=takaraget
keyPassword=kata-sandi-kunci

# 3. Build
cd android && ./gradlew :app:assembleRelease
```

Sebagai ganti file, bisa juga memakai variabel `TAKARAGET_KEYSTORE`, `TAKARAGET_KEYSTORE_PASSWORD`, `TAKARAGET_KEY_ALIAS` dan `TAKARAGET_KEY_PASSWORD` (misalnya di GitHub Actions dengan Secrets). Cek hasilnya dengan `apksigner verify --print-certs`. Simpan cadangan kunci dan kata sandinya: pembaruan aplikasi hanya bisa dipasang di atas versi lama kalau ditandatangani dengan kunci yang sama. Untuk kunci PKCS12, `storePassword` dan `keyPassword` sama.

## Pengujian

Dijalankan pada 2026-12-18 terhadap kode di repositori ini, di server Linux x86_64:

| Pemeriksaan | Perintah | Hasil |
|---|---|---|
| Lint Rust | `cargo clippy --workspace --all-targets -- -D warnings` | Lulus, 0 peringatan |
| Uji Rust | `cargo test --workspace --no-fail-fast` | 569 lulus, 0 gagal, 5 dilewati |
| Data race | Uji yang sama dengan ThreadSanitizer (nightly, `-Zsanitizer=thread -Zbuild-std`) | 0 race dilaporkan, 569 lulus, 0 gagal |
| Uji unit Android | `./gradlew test` | 28 uji: 27 lulus, 0 gagal, 1 dilewati (uji jaringan, mati secara bawaan). Rinciannya di bawah |
| Aksi jaringan | `./gradlew :app:testDebugUnitTest -Ptakaraget.network=true` | 15 dari 15 aksi lulus ke layanan aslinya (17 percobaan); 3 aksi Riset dilewati (butuh kunci sendiri) |
| Setiap aksi alat | `ToolActionsTest` (bagian dari `./gradlew test`) | 49 aksi offline lulus lewat inti Rust asli; transfer file 6 aksi lulus lewat SFTP dan FTP |
| Setiap layar alat | `ToolScreensTest` (Robolectric, bagian dari `./gradlew test`) | 42 dari 42 layar terbuka dan menampilkan isinya |
| Lint Android | `./gradlew lint` (app, glass, engine) | 0 error (peringatan: app 74, glass 7, engine 6) |
| Paket uji ponsel | `./gradlew :app:assembleDebugAndroidTest` | Berhasil dikompilasi; belum dijalankan di ponsel |
| APK rilis | `./gradlew :app:assembleRelease` | Berhasil: arm64-v8a 29,7 MB, x86_64 30,9 MB (di sini masih bertanda tangan debug, lihat [Kunci tanda tangan rilis](#kunci-tanda-tangan-rilis)) |

Uji di `android/app/src/test/`:

- **`ToolActionsTest`** menjalankan setiap aksi di halaman Tools seperti yang dilakukan aplikasi: contoh isian formulir (`src/sharedTest/.../ToolSamples.kt`) melewati `buildArgs` dan `resolvePlaces`, lalu masuk ke inti Rust yang asli (`libomniget_mobile` yang di-build untuk komputer, dimuat lewat JNA seperti di ponsel). Hasilnya harus `ok` dan berisi data yang masuk akal (misalnya Title Case benar-benar jadi "Halo Dunia Kampus"). Juga mencakup panggilan layar Papan dan Kartu belajar. Alat Transfer diuji ke server SFTP (Apache MINA SSHD) dan FTP (Apache FtpServer) yang dijalankan uji itu sendiri di 127.0.0.1: buat folder, unggah, lihat isi, unduh, ganti nama, hapus file, hapus folder. Butuh `cargo build -p omniget-mobile --lib` lebih dulu; tanpa itu uji ini dilewati dengan pesan.
- **`ToolScreensTest`** membuka 42 alat lewat `ToolRoute` di Robolectric dan mengecek judul, tombol Jalankan, tombol pertama setiap layar native, browser dalam aplikasi untuk situs yang benar, dan lompatan ke tab Pustaka untuk Galeri.
- **Aksi jaringan** (18 aksi: Sitasi DOI, Buku, OPDS, Font, Ikon, Komponen UI, Klien API, Pembaca web, League, Riset) memanggil layanan aslinya dengan `./gradlew :app:testDebugUnitTest -Ptakaraget.network=true`. Lihat catatan di bawah untuk hasilnya.

Cara menjalankan cek race:

```sh
rustup toolchain install nightly --component rust-src
RUSTUP_TOOLCHAIN=nightly CARGO_TARGET_DIR=target/tsan \
RUSTFLAGS="-Zsanitizer=thread" RUSTDOCFLAGS="-Zsanitizer=thread" \
TSAN_OPTIONS="suppressions=$PWD/tsan-suppressions.txt" \
cargo test -Zbuild-std --target x86_64-unknown-linux-gnu --workspace --no-fail-fast
```

Catatan atas hasil ini, supaya tidak ada yang dilebih-lebihkan:

- Salinan baru repositori ini juga di-build dari awal untuk langkah 3 dan langkah 5 dengan `./gradlew` (wrapper mengunduh Gradle 9.7.1). Mesin unduhan dari langkah 4 dipakai ulang dari build sebelumnya, tidak di-build ulang di salinan itu.
- Uji di komputer **tidak** menggantikan ponsel: perekam layar, studio video, dikte, pemutar, kamera dan halaman web sungguhan hanya bisa dicek di perangkat (lihat [Uji di ponsel](#uji-di-ponsel)). Robolectric hanya memastikan layarnya terbuka.
- **Aksi jaringan ke layanan aslinya (18 Des 2026, server build):** ke-15 aksi yang bisa jalan tanpa kunci lulus, 17 percobaan semuanya: sitasi DOI, klien API, cari buku (Gutendex, Open Library dan Standard Ebooks), katalog OPDS (Project Gutenberg), ambil dan pilih di Pembaca web, font (daftar, detail), ikon (cari, set, koleksi), komponen UI (daftar, item), League (champion, daftar champion). 3 aksi Riset butuh kunci Scrape Creators milik pengguna dan dilewati. **Standard Ebooks:** hanya feed Rilis Baru yang terbuka untuk semua orang. Mencari di katalognya butuh keanggotaan Patrons Circle (situsnya menjawab 401), jadi kalau ada kata pencarian, alat ini sekarang mengatakannya dengan jelas dan menyarankan mengosongkan pencarian untuk melihat buku terbaru; uji memeriksa pesan itu. Di ponsel, `ToolsOnDeviceTest` menjalankan aksi yang sama lewat internet ponsel.
- Uji itu menemukan satu bug yang sudah diperbaiki: **Transfer › Unggah** menganggap "Folder di server" sebagai nama file, jadi file terunggah dengan nama folder itu. Sekarang file masuk ke dalam folder dengan namanya sendiri.
- 5 uji Rust ditandai `#[ignore]` karena butuh internet atau berupa contoh dokumentasi; uji itu tidak dijalankan.
- `tsan-suppressions.txt` menyembunyikan satu laporan palsu yang sudah dikenal di dalam IO driver tokio (kesiapan epoll). Tidak ada kode proyek ini yang disembunyikan.
- `android/app/lint.xml` mematikan cek `NewApi` hanya untuk kode Kotlin yang dibuat UniFFI (kode itu sudah mengecek level API saat berjalan). Tidak ada error lint. Masih ada peringatan; yang paling sering berupa saran string jamak, dependensi yang tidak dideklarasikan di version catalog, kemungkinan kebocoran Context lewat field statis, dan resource yang tidak terpakai.

## Uji di ponsel

Paket uji `android/app/src/androidTest/.../ToolsOnDeviceTest.kt` menjalankan pemeriksaan yang sama di ponsel sungguhan, dengan inti Rust di dalam aplikasi:

- setiap aksi offline lewat `ToolRunner` (yang dipanggil tombol Jalankan),
- setiap aksi jaringan ke layanan aslinya lewat internet ponsel,
- panggilan layar Papan dan Kartu belajar,
- 42 layar alat terbuka, dan setiap alat web benar-benar memuat situsnya,
- Alat pengembang diisi dengan mengetik lalu menekan Jalankan, dan hasilnya muncul di layar.

Langkahnya:

1. Di ponsel: **Setelan › Tentang ponsel**, ketuk **Nomor build** 7 kali, lalu buka **Setelan › Sistem › Opsi pengembang** dan nyalakan **Debugging USB**.
2. Sambungkan ponsel ke komputer dengan kabel USB, lalu izinkan komputer itu di ponsel. `adb devices` harus menampilkan ponselnya.
3. Dari folder `android/`:

```sh
./gradlew :app:connectedDebugAndroidTest
# tanpa aksi jaringan:
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.network=false
# dengan kunci Riset milikmu (dihapus lagi setelah uji):
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.researchKey=KUNCI_KAMU
```

Gradle memasang versi debug TakaraGet dan aplikasi ujinya, menjalankan uji, lalu menulis laporan di `android/app/build/reports/androidTests/connected/`. Transfer file tidak diuji di ponsel karena butuh server sendiri.

## Batasan yang diketahui

- **Belum dicoba di ponsel atau emulator.** Server build tidak punya akselerasi virtualisasi (KVM), jadi emulator Android tidak bisa berjalan di sana. Perekam layar, studio video, dikte, pemutar dan pemindai QR kamera baru diuji sampai layarnya terbuka di Robolectric. Paket uji ponsel ada di [Uji di ponsel](#uji-di-ponsel).
- **Kunci rilis disiapkan, tetapi APK di sini masih bertanda tangan debug.** Konfigurasi tanda tangan rilis sudah ada; kuncinya harus dibuat dan disimpan oleh pengelola (lihat [Kunci tanda tangan rilis](#kunci-tanda-tangan-rilis)).
- **Alat jaringan bergantung pada layanan luar.** Semuanya lulus pada 18 Des 2026, tapi layanan bisa berubah atau mati. Pencarian Standard Ebooks butuh keanggotaan Patrons Circle; tanpa itu hanya buku terbarunya yang tampil. 3 aksi Riset tidak dicoba karena butuh kunci Scrape Creators milik Anda sendiri.
- **Pemasangan butuh aplikasi desktop OmniGet resmi.** Aplikasi itu tidak ada di repositori ini, dan pemasangan antara fork ini dengan OmniGet belum diuji.
- **Alat sosial berupa situs web.** Yang tampil adalah versi web masing-masing situs; apa yang berfungsi bergantung pada situsnya.
- **OmniGet masih disebut di tempat yang disengaja.** Pesan yang tampil di aplikasi sekarang menyebut TakaraGet. OmniGet tetap disebut di kredit, di teks tentang pemasangan dengan aplikasi desktop OmniGet, dan di bagian inti Rust yang hanya dipakai versi desktop (alat AI/MCP, bantuan baris perintah, pembaru desktop). Nama internal (paket Kotlin `wtf.tonho.omniget`, nama crate) dipertahankan.
- **Gambar pengganti.** Beberapa gambar demo dan satu ilustrasi di kode sumber asli hilang, dan diganti dengan gambar pengganti buatan.
- **iOS tidak disertakan.** Proyek iOS asli tidak dimasukkan ke repositori ini.

## Izin aplikasi

| Izin | Untuk apa |
|---|---|
| Internet, status jaringan | Unduhan dan alat online |
| Layanan latar depan (sinkron data), notifikasi | Unduhan tetap berjalan dengan notifikasi progres |
| Layanan latar depan (media projection) | Perekam layar, hanya setelah kamu izinkan |
| Mikrofon (opsional) | Audio perekam layar, hanya saat kamu nyalakan |
| Kamera (opsional) | Memindai kode QR pemasangan |
| Multicast Wi-Fi | Menemukan komputer yang dipasangkan di jaringan lokal |

## Perubahan dari OmniGet

Daftar lengkap dengan tanggal ada di [MODIFICATIONS.md](MODIFICATIONS.md) (bahasa Inggris). Ringkasnya:

- Nama, app ID dan ikon peluncur baru, supaya tidak tertukar dengan OmniGet.
- Halaman Tools dengan 42 alat (36 mengikuti alat desktop OmniGet tanpa Repo to Prompt, dan 6 alat baru).
- Terjemahan bahasa Indonesia untuk seluruh tampilan.
- Build rilis dengan R8, dan yt-dlp yang lebih cepat mulai (paket yt-dlp dibongkar sekali supaya Python bisa menyimpan file hasil kompilasi).
- Perbaikan build untuk Linux (`stat` dan `tar` GNU, nama file `.so`).
- Satu uji yang sensitif terhadap waktu dibuat stabil di bawah ThreadSanitizer.

## Lisensi dan kredit

TakaraGet adalah perangkat lunak bebas di bawah **GNU General Public License v3.0**, lisensi yang sama dengan OmniGet. Lihat [LICENSE](LICENSE). Kamu boleh memakai, mempelajari, mengubah dan membagikannya; jika membagikan versi yang diubah, kode sumbernya wajib dibagikan dengan lisensi yang sama.

- **OmniGet** karya Antonio Leandro ([tonhowtf](https://github.com/tonhowtf)), GPL-3.0: dasar dari seluruh proyek ini. "OmniGet" adalah nama proyek tersebut; TakaraGet memakainya hanya untuk memberi kredit.
- Disertakan atau di-build dari kode sumber: yt-dlp (Unlicense), FFmpeg (di-build sebagai LGPL 3.0 atau lebih baru, tanpa bagian GPL atau non-free), LAME (LGPL), dav1d (BSD-2-Clause), Python (PSF License), QuickJS (MIT), OpenSSL 3 (Apache-2.0).
- Pustaka Android: Jetpack Compose, AndroidX Media3, CameraX (Apache-2.0), ZXing (Apache-2.0), Kyant0 backdrop dan shapes (Apache-2.0), AndroidLiquidGlass (Apache-2.0), JNA (Apache-2.0 / LGPL-2.1), UniFFI (MPL-2.0).
- Rust: pdfcraft, termasuk bagian dari hayro (MIT / Apache-2.0, di `vendor/pdfcraft`), ditambah crate yang tercantum di `Cargo.lock`, masing-masing dengan lisensinya sendiri.
- Font: Geist dan Geist Mono karya Vercel, SIL Open Font License 1.1 ([licenses/Geist-OFL.txt](licenses/Geist-OFL.txt)).
- Ikon: Hugeicons Free (MIT), Simple Icons (CC0).
