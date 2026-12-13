# Storm Passage — Aplikasi Android Native

Game kapal badai **native Android**: Java + OpenGL ES 3.0 (`GLSurfaceView`),
dashboard Android Views asli. **Bukan WebView** — tidak ada
`android.webkit`, Capacitor, Cordova, atau React Native di source maupun APK.

Geometri 6 kapal + interior ruang nakhoda + properti, laut FFT
(swell/chop/ripple) + gelombang raksasa, fisika kapal, dan aturan 6 misi
memakai ulang karya asli **Storm Passage oleh Heldeneye** (lisensi MIT,
lihat [LICENSE](LICENSE)) yang sama dengan versi web-nya.

## Unduh & install

1. Buka halaman **Releases** repo ini, unduh `storm-passage.apk`
   (release `v1.0.0`).
2. Buka berkas APK di HP Android. Bila diminta, izinkan
   "install dari sumber tidak dikenal" untuk aplikasi Files/browser kamu.
3. Install, lalu buka **Storm Passage**. Putar HP ke landscape.

Syarat: Android 8.0+ (API 26+), GPU OpenGL ES 3.0. Ukuran APK ±3 MB.
APK ditandatangani debug keystore khusus aplikasi ini (`debug.keystore`,
kata sandi standar `android`) agar update berikutnya bisa dipasang menimpa
versi lama tanpa uninstall.

## Fitur

- **Dashboard Kapten native** layar penuh landscape: navigasi
  Misi / Galangan Kapal / Profil & Pengaturan, kartu sentuh besar,
  saldo koin, kapal terpilih, beli/pakai kapal, syarat misi terkunci,
  rekor, kualitas grafis (Otomatis/Tinggi/Sedang/Rendah), kamera awal,
  suara, petir, kesulitan. Profil persisten (SharedPreferences).
- **6 kapal** dengan harga & statistik sama seperti web: Kapal Patroli (0),
  Trawler Nelayan (450), Speedboat SAR (950), Kapal Tunda (1700),
  Kapal Kontainer (3200), Kapal Riset Pemecah Es (5200). Koin awal 200.
- **6 misi playable**: Operasi Mercusuar Mati (selamatkan 3 sekoci,
  celah karang), Peta Reruntuhan (sonar 5 anomali), Muatan Samudra
  (wajib kapal kontainer), Tarik Pulang (wajib kapal tunda),
  Serum Terakhir (slalom 8 gerbang), Berlayar Bebas (salvage).
  Hadiah, skor, dan peringkat sama seperti web.
- **POV ruang nakhoda lebar**: FOV vertikal 78° (pinch untuk teropong
  40–82°), konsol rendah, interior hidup — roda kemudi, tuas telegraph,
  jarum kecepatan/RPM, wiper — plus kamera luar (chase).
- **Laut badai**: spektrum FFT tiga pita + gelombang raksasa yang sama
  dengan web, langit badai prosedural + petir, hujan partikel, spray haluan.
- **Audio prosedural** (AudioTrack): angin, hujan, dengung mesin, guntur.
- Fullscreen immersive, layar tetap menyala saat main, aman notch/safe-area,
  tombol Back: misi → jeda, dashboard → keluar, jeda otomatis saat
  aplikasi ke background.

Keterbatasan jujur v1 dibanding web: shader finish disederhanakan (tanpa
tekstur baja, shadow map dek, refraksi paus/ubur-ubur/reruntuhan, dan
post-processing film web); busa laut prosedural menggantikan tekstur foam.
Aturan, angka, dan geometri kapal sama.

## Kontrol

- **Joystick kiri**: hanya berbelok (kemudi). Lepas = kembali tengah.
- **Telegraph kanan**: gas menetap 8 tingkat (Mundur Penuh … Maju Penuh),
  geser tuas ke tingkat yang diinginkan; kapal jalan terus tanpa ditahan.
  Berangkat di Maju Pelan.
- **Seret layar**: menoleh (POV kabin) / mengorbit (kamera luar).
- **Pinch**: zoom kamera luar / teropong POV kabin.
- **Tombol POV Kabin/Luar**, **Sonar** (misi menjelajah), **Keluar**
  (berlayar bebas), **Jeda**.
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
menerbitkan Release `v1.0.0` berisi `storm-passage.apk`.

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
