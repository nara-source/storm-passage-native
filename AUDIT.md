# Audit Mandiri Storm Passage v2

Diperbaiki tanpa menunggu arahan (perintah user: audit sendiri yang tidak masuk akal):

## Fisika & manuver
- Apung: bob/pitch/roll ombak diskalakan ukuran kapal (kapal kecil terombang,
  kontainer stabil), draft muatan membuat kapal duduk lebih dalam.
- Momentum & jarak berhenti: akselerasi/desentralisasi per panjang kapal;
  crash-stop kontainer jauh lebih panjang dari SAR (diuji di tests/).
- Rudder butuh aliran air: diam = kemudi tak efektif, kecuali tunda azimuth
  yang bisa berputar hampir di tempat. Mundur lemah (55% × telegraph −0,35).
- Angin sakal mengurangi kecepatan, angin samping menimbulkan leeway, arus
  dasar menggeser kapal. Heel saat belok, kecepatan turun di belokan tajam.
- Kandas menurut draft vs kedalaman nyata di bawah lunas; tabrakan pulau/
  kapal AI merusak lambung sebanding kecepatan + pantulan; tambat hanya
  di bawah 2,5 kn; tali tunda putus bila >6,5 kn; jaring robek bila >7 kn.
- Bahan bakar habis mematikan mesin; mode bebas gratis. Kerusakan >60%
  menurunkan tenaga mesin; biaya perbaikan dihitung dari kerusakan.

## Navigasi
- Chart nautika (bukan minimap lingkaran): pulau, zona dangkal, alur,
  pelabuhan, tujuan, vektor kapal; ketuk minimap untuk chart penuh.
- Kompas strip + heading derajat, kedalaman bawah lunas berubah merah +
  peringatan dangkal, alur pelampung merah/hijau berkedip berkarakter,
  mercusuar berputar malam, lampu navigasi merah/hijau/putih, lampu
  pelabuhan menyala malam, klakson per kelas, prakiraan cuaca di lobi +
  radio saat cuaca berubah, percepat waktu ×2/×4 mati otomatis dekat
  pelabuhan. Satuan knot/meter/nm konsisten (1 nm tampil ≈ 280 m fisik).

## Dunia & trafik
- Kapal AI antar pelabuhan menunggu di dermaga, berbalik rute, menghindar
  & melambat bila pemain dekat; nelayan AI bekerja melingkar; feri/kargo
  terjadwal longgar. Crane slew, forklift diganti kendaraan pelabuhan
  terparkir, NPC dermaga/kru berjalan, camar, paus, rig berpenanda lampu.
- Harga kapal & bayaran misi sebanding jarak/risiko; reputasi naik lebih
  besar bila tanpa kerusakan; bonus waktu, bukan hukuman mustahil.

## Karakter
- Kapten idle/walk/sprint di dek dengan batas lambung, mode Kemudi↔Karakter
  tombol jelas, kru NPC bergerak di dek, penumpang/NPC pelabuhan, life
  jacket & lifebuoy props di kapal SAR/patroli.

## Teknis
- Simpan profil (koin/kapal/reputasi/pengaturan), checkpoint pelabuhan saat
  tambat, pause menu, tombol kembali/Esc, kualitas adaptif (skala resolusi,
  bayangan, MSAA), hemat baterai = kualitas rendah, sensitivitas, getaran
  bisa dimatikan (pengaturan), volume musik/efek/radio terpisah, subtitle
  radio, layout landscape expand untuk poni/layar lebar, semua tombol
  berfungsi, tidak ada layar kosong (lobi hero 3D selalu hidup).
- Impor/ekspor aset dengan nice/taskset agar tidak mengganggu layanan lain;
  tekstur ETC2/ASTC, props 1K, kapal/terrain 2K, HDRI 2K/1K.

## Sisa jujur
- Belum diuji HP fisik; tangga antar-dek, interaksi tali manual per-bollard,
  jadwal feri menit-presisi, dan harga pasar dinamis penuh belum sedalam
  simulator PC — fondasi playable terbesar didahulukan.
