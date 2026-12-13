# Storm Passage v2.0.0

Game kapal 3D realistis Android native (Godot 4.5.2, Compatibility renderer),
Bahasa Indonesia. Bukan WebView. Pembangunan ulang total dari v1: kapal
berskala nyata dan berbeda pekerjaan, dunia kepulauan bernama yang berfungsi,
misi beralur kerja, kemudi roda putar melingkar dengan inersia belok.

## Isi game

- **Armada 18 kapal / 9 kelas**: patroli ×3, SAR ×2, trawler ×2, tunda ×2,
  feri ×2, kontainer ×2 (120 m & 170 m), riset ×2, yacht ×2, pesiar besar
  195 m. Panjang/lebar/draft/kecepatan knot/kapasitas/harga berbeda nyata.
  Modal awal profil baru **90.000 koin** (cukup mencoba hampir semua kapal;
  pesiar terbesar termahal). Mode **Berlayar Bebas**: koin tak terbatas,
  bahan bakar & perbaikan gratis.
- **Kemudi roda bundar berputar melingkar** mengikuti sudut jari mengelilingi
  pusat, batas ±2,5 putaran, rudder proporsional ±35°, tombol tengah 0°,
  roda HUD dan roda kayu kabin berputar visual. **Inersia belok**: rate of
  turn dibangun bertahap dengan jeda sesuai panjang kapal, heading tertinggal,
  berhenti belok perlu kemudi lawan, heel di belokan, kecepatan turun di
  belokan tajam. SAR responsif; kontainer/pesiar sangat lambat radius besar.
  Indikator rudder angle + rate of turn.
- **Tuas telegraph kapal asli** satu tuas di kanan, menetap, detent,
  label aktif pill kecil. HUD kecil di tepi, notifikasi pill, lobi pelabuhan
  hidup dengan hero kapal 3D + carousel bergambar render asli + kartu misi
  bergambar + chart nautika + prakiraan cuaca.
- **POV kabin FOV 52°** dan **bridge berbeda per kelas** (ukuran, warna,
  konsol/layar radar/kompas/radio/kursi/sofa dari props asli Poly Haven).
- **Kepulauan Arus 7 pulau**: Tanjung Arus (hub/galangan/pasar/BBM),
  Pulau Karang (nelayan), Pulau Sembilan (feri/wisata), Pulau Besi
  (industri/kontainer), Pulau Suar (mercusuar/SAR), Pulau Rimba (desa hutan),
  Pulau Vulkan (gunung api/riset/rig). Pelabuhan, dermaga, crane berputar,
  kontainer, mercusuar berputar, vegetasi, pantai, karang, alur pelampung
  merah-hijau berkedip, air dangkal/kandas menurut draft.
- **Siklus hari-malam + cuaca berubah** (cerah/berawan/angin/hujan/kabut/
  badai) dengan prakiraan, HDRI langit Poly Haven, lampu navigasi/pelabuhan.
- **Animasi**: ombak shader, wake, prop wash + baling-baling berputar,
  spray haluan, asap cerobong, hujan, radar berputar, crane slew,
  bendera berkibar, camar mengepak, paus muncul-tenggelam, lampu berkedip.
- **Audio asli**: ambience laut/pelabuhan, mesin diesel per kelas/RPM,
  klakson/sirene, camar, hujan/guntur, jingle menu; volume musik/efek/radio
  terpisah + subtitle radio.
- **Karakter kapten** berjalan (idle/walk/sprint) di dek, mode
  Kemudi ↔ Karakter, kru NPC bekerja di dek, NPC pelabuhan berjalan.
- **13 misi beralur kerja**: antar obat/logistik, periksa kapal, mayday
  rescue, trawl jaring, tunda & salvage, feri terjadwal, kontainer antar
  pelabuhan, survei sonar/ROV, wisata paus foto, suplai rig, berlayar bebas.
  Waktu misi dihitung dari jarak/kecepatan + margin longgar (tidak ada misi
  mustahil). Ekonomi bayaran−BBM−perbaikan+bonus waktu, reputasi, simpan
  progres & checkpoint pelabuhan, tutorial kemudi putar/tuas/sandar/karakter.

## Aset asli & lisensi

Semua model/tekstur/audio adalah aset asli berlisensi bebas — **bukan aset
buatan kode/AI/game orang**: Kenney (CC0), Poly Haven (CC0), ambientCG (CC0),
OpenGameArt (CC0), Wikimedia Commons (CC0/domain publik), dan suara mesin
**Work With Sounds / Torsten Nilsson (CC BY 4.0, wajib atribusi)**.
Lihat [ATTRIBUTION.md](ATTRIBUTION.md) dan layar Kredit Aset di game.
Basis kapal stylized di-reskin tekstur PBR asli + props fotorealistik dan
diskalakan ke meter nyata agar kontras ukuran terasa.

## Strategi repo & build

Aset hasil olahan ratusan MB **tidak di-commit** (`.gitignore: assets/`).
Workflow GitHub Actions mengunduh aset dari sumber resmi
(`tools/download_assets.py`), memilih/menurunkan resolusi subset yang dipakai
(`tools/prepare_assets.py`: tekstur kapal/terrain 2K, props 1K, HDRI 2K/1K,
kompresi lossy + mipmaps; encoder ETC2 terlalu berat untuk RAM VM/CI), menjalankan tes logika, lalu mengekspor APK arm64 dengan
Godot 4.5.2. Tag `v*` menerbitkan GitHub Release berisi APK.

Build lokal:

```bash
python3 tools/download_assets.py   # unduh sumber resmi ke ~/workspace/storm-passage-v2-assets
python3 tools/prepare_assets.py    # pilih + downscale ke assets/
godot --headless --import --path .
godot --headless --path . --script tests/run_tests.gd
godot --headless --path . --export-release Android build/StormPassage-v2.0.0.apk
tools/screenshot.sh lobby fleet storm cabin_big cabin_small deck port
```

## Skill yang dipakai

reference-first-product-rebuild (audit v1 vs referensi sebelum edit),
interactive-3d-web & shader-glsl (laut/terrain shader, instancing hemat),
threejs-animation/improve-animations/review-animations/animation-vocabulary
(easing kamera, ROT meluruh, animasi karakter), redesign-existing-projects/
frontend-design/high-end-visual-design/design-review (lobi hero, HUD kecil,
tipografi & hierarki), character-design-continuity (kapten/kru konsisten),
performance-optimization (LOD kualitas adaptif, skala resolusi 0.85, partikel
terbatas), sound-design-foley/mc-sound-design/audio-mixing-mastering
(layer ambience/mesin/radio, volume terpisah), thumbnail-design
(kartu carousel satu fokus kapal terbaca di mobile).

## Batas jujur

Belum diuji di HP fisik pengguna; performa bergantung perangkat (kualitas
adaptif + skala resolusi membantu). Model kapal modern fotorealistik CC0
memang langka — basis stylized + reskin PBR adalah jalan sah terbaik yang
tersedia; sebagian interior/eksterior disederhanakan demi performa mobile.
