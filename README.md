# Storm Passage — Aplikasi Android Native

Game kapal badai **native Android**: Java + OpenGL ES 3.0 (`GLSurfaceView`),
dashboard Android Views asli. **Bukan WebView** — tidak ada
`android.webkit`, Capacitor, Cordova, atau React Native di source maupun APK.

Geometri 6 kapal + interior ruang nakhoda + properti, laut FFT
(swell/chop/ripple) + gelombang raksasa, fisika kapal, aturan 6 misi,
**tekstur asli web** (`foam/metal/sky/spray.jpg` + cover + storm-horizon),
**thumbnail render asli** 6 kapal + 6 misi, dan **shader `.glsl`** memakai
ulang karya asli **Storm Passage oleh Heldeneye** (lisensi MIT, lihat
[LICENSE](LICENSE)) yang sama dengan versi web-nya. Semua aset itu
dibundel **sebagai file apa adanya di APK** (`assets/thumbs/`,
`assets/textures/`, `assets/images/`, `assets/shaders/`, `assets/geo/`)
dan dipakai sungguhan saat runtime — shader dimuat dari file `.glsl`,
tekstur di-decode dari file JPEG lalu disampling di shader (busa laut,
langit, finish baja kapal, mask spray), bukan diganti warna polos/kode
reka ulang.

## Unduh & install

1. Buka halaman **Releases** repo ini, unduh `storm-passage.apk`
   (release terbaru `v1.1.0`; `v1.0.0` tetap tersedia).
2. Buka berkas APK di HP Android. Bila diminta, izinkan
   "install dari sumber tidak dikenal" untuk aplikasi Files/browser kamu.
3. Install, lalu buka **Storm Passage**. Putar HP ke landscape.

Syarat: Android 8.0+ (API 26+), GPU OpenGL ES 3.0.
APK ditandatangani debug keystore khusus aplikasi ini (`debug.keystore`,
kata sandi standar `android`) agar update berikutnya bisa dipasang menimpa
versi lama tanpa uninstall.

## Fitur

- **Dashboard lobi game bergambar** landscape: hero gambar kapal terpilih
  **besar** (thumbnail render asli), carousel/strip 6 kapal bergambar
  (nama + harga/status + statistik ringkas; ketuk kapal mengganti hero,
  detail, dan tombol Beli/Pakai besar), kartu misi bergambar thumbnail
  misi (kesulitan/hadiah/syarat kapal bergambar thumbnail kapal + tombol
  Main besar), koin + pengaturan ringkas di tepi, rekor, kualitas grafis,
  kamera awal, suara, petir, kesulitan. Profil persisten
  (SharedPreferences), ekonomi tidak berubah.
- **6 kapal** dengan harga & statistik sama seperti web: Kapal Patroli (0),
  Trawler Nelayan (450), Speedboat SAR (950), Kapal Tunda (1700),
  Kapal Kontainer (3200), Kapal Riset Pemecah Es (5200). Koin awal 200.
- **6 misi playable**: Operasi Mercusuar Mati (selamatkan 3 sekoci,
  celah karang), Peta Reruntuhan (sonar 5 anomali), Muatan Samudra
  (wajib kapal kontainer), Tarik Pulang (wajib kapal tunda),
  Serum Terakhir (slalom 8 gerbang), Berlayar Bebas (salvage).
  Hadiah, skor, dan peringkat sama seperti web.
- **POV ruang nakhoda kembali semula**: FOV vertikal ±52° seperti rasa
  awal (pinch zoom 30–64°, reset saat masuk POV), titik mata/konsol
  asli, interior hidup — roda kemudi, tuas telegraph, jarum
  kecepatan/RPM, wiper — plus kamera luar (chase).
- **HUD minimal**: satu tuas gas kapal asli di rel ramping kanan
  (handle+stem digeser naik-turun, snap detent, STOP terasa di tengah,
  tanpa daftar label tingkat — label aktif pill kecil memudar), ikon
  bulat kecil jeda/POV/sonar di tepi atas (keluar lewat menu jeda),
  gauge bar tipis tanpa blok latar, objektif satu baris memudar,
  timer/progres/kompas/kecepatan satu baris kecil, joystick kecil hanya
  belok, peringatan gelombang pill kecil.
- **Laut badai**: spektrum FFT tiga pita + gelombang raksasa yang sama
  dengan web, langit dari tekstur `sky.jpg` asli, busa dari `foam.jpg`,
  finish kapal dari `metal.jpg`, spray dari `spray.jpg`, petir, hujan
  partikel.
- **Audio prosedural** (AudioTrack): angin, hujan, dengung mesin, guntur.
- Fullscreen immersive, layar tetap menyala saat main, aman notch/safe-area,
  tombol Back: misi → jeda, dashboard → keluar, jeda otomatis saat
  aplikasi ke background.

Keterbatasan jujur dibanding web: belum ada shadow map dek, refraksi
paus/ubur-ubur/reruntuhan, dan post-processing film web (shader depth/
film itu tidak dibundel karena pass-nya belum ada di native). Tekstur,
shader utama, aturan, angka, dan geometri kapal sama dengan web.

## Kontrol

- **Joystick kiri**: hanya berbelok (kemudi). Lepas = kembali tengah.
- **Satu tuas gas kanan**: geser handle naik-turun di rel ramping; tuas
  menetap (snap) di detent 8 tingkat (Mundur Penuh … Maju Penuh, STOP
  di tengah), kapal jalan terus tanpa ditahan. Berangkat di Maju Pelan.
  Label tingkat hanya muncul sebagai pill kecil saat digeser.
- **Seret layar**: menoleh (POV kabin) / mengorbit (kamera luar).
- **Pinch**: zoom kamera luar / teropong POV kabin.
- **Ikon bulat kecil tepi atas**: jeda (keluar lewat menu jeda), POV
  kabin/luar (ikon mata), sonar (misi menjelajah) / keluar (berlayar
  bebas).
- Keyboard (bila ada): W/S telegraph, X Stop, A/D kemudi, C POV, Q sonar,
  Space jeda.

## Build

Tanpa Gradle — `aapt2 + javac + d8 + zipalign + apksigner`:

```bash
bash test.sh    # unit test logika murni di JVM
bash build.sh   # hasil: build/storm-passage.apk
```

`build.sh` mencari toolchain dari `JAVA_HOME` + `ANDROID_HOME`
(CI) atau `~/workspace/tools/jdk` + `~/workspace/tools/android-sdk`
(lokal), butuh JDK 17, platform android-34, build-tools 34.0.0.

GitHub Actions (`.github/workflows/build-apk.yml`) menjalankan test +
build yang sama pada tiap push ke `main`, mengunggah artifact, dan
menerbitkan Release `v1.1.0` berisi `storm-passage.apk` (v1.0.0 tetap ada).

### Ekspor ulang geometri dari repo web

Aset `assets/geo/*.spg` diekspor dari kode web Storm Passage
(Three.js/Yard) dengan:

```bash
node tools/export-geometry.mjs [path-repo-web] [folder-output]
# default: ../storm-passage -> assets/geo
```

Format biner ringkas `SPG1`: posisi/normal/albedo/surface
(roughness, metalness, lit) + indeks, sama seperti atribut Yard web.

## Atribusi

Storm Passage asli © 2026 Heldeneye, lisensi MIT (lihat LICENSE).
Versi native Android ini adalah port dari karya tersebut.
