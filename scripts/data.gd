class_name SPData
extends RefCounted
## Data statis Storm Passage v2: armada, kepulauan, misi.
## Skala visual 1 unit = 1 meter. Kecepatan tampil knot nyata;
## kecepatan fisik dipercepat (PHYS_SPEED_FACTOR) agar rute antar pulau
## selesai dalam menit, bukan jam — pola kompresi simulator mobile.

const PHYS_SPEED_FACTOR := 2.6 ## m/s fisik per knot tampil / 0.5144 kira-kira
const START_COINS := 90000

# model: GLB Kenney Watercraft Kit (CC0). model_len: panjang model asli (unit).
# length/beam/draft meter nyata; kn: kecepatan maks tampil; price koin.
const FLEET := [
	{"id":"elang","name":"Elang Laut","class":"Patroli","model":"boat-speed-d","model_len":3.87,"length":16.0,"beam":4.6,"draft":0.9,"kn":38.0,"cruise":28.0,"capacity":"6 awak","price":0,"tint":Color(0.75,0.8,0.85),"job":"Kejar & periksa kapal, antar dokumen/obat cepat"},
	{"id":"rajawali","name":"Rajawali","class":"Patroli","model":"boat-speed-f","model_len":2.87,"length":20.0,"beam":5.4,"draft":1.1,"kn":34.0,"cruise":25.0,"capacity":"8 awak","price":18000,"tint":Color(0.25,0.45,0.85),"job":"Patroli perairan kepulauan, pengawalan"},
	{"id":"camar","name":"Camar Cepat","class":"Patroli","model":"boat-speed-j","model_len":4.27,"length":14.0,"beam":4.0,"draft":0.7,"kn":42.0,"cruise":32.0,"capacity":"4 awak","price":12000,"tint":Color(0.9,0.9,0.92),"job":"Intersepsi cepat, kurir antar pulau"},
	{"id":"penolong","name":"Penolong","class":"SAR","model":"boat-speed-a","model_len":3.37,"length":12.0,"beam":4.2,"draft":0.7,"kn":44.0,"cruise":32.0,"capacity":"12 penyintas","price":15000,"tint":Color(1.0,0.45,0.1),"job":"Rescue cepat, evakuasi medis"},
	{"id":"penyelamat","name":"Penyelamat","class":"SAR","model":"boat-speed-i","model_len":3.87,"length":21.0,"beam":5.8,"draft":1.2,"kn":36.0,"cruise":27.0,"capacity":"30 penyintas","price":26000,"tint":Color(1.0,0.55,0.15),"job":"SAR jarak jauh, semprot api, tarik perahu"},
	{"id":"rezeki","name":"Rezeki","class":"Trawler","model":"boat-fishing-small","model_len":3.87,"length":24.0,"beam":6.5,"draft":2.2,"kn":11.0,"cruise":9.5,"capacity":"18 ton ikan","price":22000,"tint":Color(0.35,0.6,0.45),"job":"Trawl & jaring, jual ikan di pasar"},
	{"id":"nelayan","name":"Nelayan Raya","class":"Trawler","model":"boat-tow-a","model_len":6.12,"length":38.0,"beam":8.5,"draft":3.4,"kn":10.0,"cruise":8.5,"capacity":"60 ton ikan","price":38000,"tint":Color(0.55,0.35,0.25),"job":"Trawler baja, longline & kepiting"},
	{"id":"badak","name":"Badak","class":"Tunda","model":"boat-tug-a","model_len":3.47,"length":28.0,"beam":9.5,"draft":4.2,"kn":13.0,"cruise":10.0,"capacity":"Bollard pull 60 t","price":30000,"tint":Color(0.85,0.25,0.2),"job":"Tunda & sandarkan kapal besar, salvage"},
	{"id":"banteng","name":"Banteng","class":"Tunda","model":"boat-tug-b","model_len":2.87,"length":24.0,"beam":8.8,"draft":3.8,"kn":12.0,"cruise":9.5,"capacity":"Bollard pull 45 t","price":26000,"tint":Color(0.2,0.3,0.55),"job":"Tunda pelabuhan, bantu sandar feri"},
	{"id":"arusraya","name":"Arus Raya","class":"Feri","model":"ship-ocean-liner-small","model_len":15.2,"length":85.0,"beam":16.0,"draft":4.5,"kn":19.0,"cruise":16.0,"capacity":"450 penumpang + 60 mobil","price":55000,"tint":Color(1.45,1.48,1.52),"job":"Feri RoPax terjadwal antar pulau"},
	{"id":"sembilan","name":"Sembilan Express","class":"Feri","model":"boat-house-d","model_len":4.64,"length":65.0,"beam":14.0,"draft":3.6,"kn":24.0,"cruise":20.0,"capacity":"320 penumpang","price":48000,"tint":Color(0.3,0.7,0.8),"job":"Feri cepat penumpang & wisata"},
	{"id":"nusantara","name":"Nusantara","class":"Kontainer","model":"ship-cargo-a","model_len":10.55,"length":170.0,"beam":25.0,"draft":9.5,"kn":19.0,"cruise":16.0,"capacity":"1.800 TEU","price":85000,"tint":Color(0.3,0.35,0.45),"job":"Kontainer feeder antar pelabuhan besar"},
	{"id":"feeder","name":"Feeder Arus","class":"Kontainer","model":"ship-cargo-b","model_len":10.55,"length":120.0,"beam":20.0,"draft":7.5,"kn":17.0,"cruise":14.5,"capacity":"900 TEU","price":62000,"tint":Color(0.45,0.3,0.3),"job":"Kontainer antar pulau menengah"},
	{"id":"samudra","name":"Samudra","class":"Riset","model":"ship-cargo-c","model_len":10.55,"length":65.0,"beam":14.5,"draft":5.0,"kn":14.0,"cruise":10.5,"capacity":"40 peneliti + ROV","price":52000,"tint":Color(0.85,0.3,0.25),"job":"Survei sonar, ROV, rawat rambu"},
	{"id":"penjelajah","name":"Penjelajah","class":"Riset","model":"boat-house-c","model_len":5.15,"length":40.0,"beam":9.0,"draft":3.0,"kn":13.0,"cruise":10.0,"capacity":"18 peneliti","price":34000,"tint":Color(0.9,0.85,0.7),"job":"Riset pesisir, suplai stasiun pulau"},
	{"id":"layar","name":"Layar Senja","class":"Yacht","model":"boat-sail-a","model_len":3.77,"length":18.0,"beam":5.0,"draft":2.4,"kn":11.0,"cruise":8.0,"capacity":"10 tamu","price":20000,"tint":Color(0.95,0.9,0.8),"job":"Wisata layar & foto sunset"},
	{"id":"angin","name":"Pesiar Angin","class":"Yacht","model":"boat-sail-b","model_len":4.07,"length":24.0,"beam":6.2,"draft":2.8,"kn":12.0,"cruise":9.0,"capacity":"16 tamu","price":32000,"tint":Color(0.7,0.8,0.9),"job":"Charter wisata premium"},
	{"id":"samudraraya","name":"Samudra Raya","class":"Pesiar","model":"ship-ocean-liner","model_len":21.28,"length":195.0,"beam":29.0,"draft":8.5,"kn":21.0,"cruise":18.0,"capacity":"2.400 penumpang","price":125000,"tint":Color(1.55,1.55,1.6),"job":"Kapal pesiar besar keliling kepulauan"},
]

# pos: meter dunia (x,z). port: titik sandar; port_heading derajat (arah haluan saat sandar).
const ISLANDS := [
	{"id":"tanjung","name":"Tanjung Arus","desc":"Hub utama: galangan, pasar ikan, depot BBM, kantor misi","pos":Vector2(0,0),"radius":620.0,"height":150.0,"port":Vector2(0,760),"port_heading":180.0,"max_len":220.0,"seed":11},
	{"id":"karang","name":"Pulau Karang","desc":"Desa nelayan: pasar ikan, jaring & umpan","pos":Vector2(-2600,-1900),"radius":430.0,"height":115.0,"port":Vector2(-2600,-1330),"port_heading":180.0,"max_len":60.0,"seed":23},
	{"id":"sembilan","name":"Pulau Sembilan","desc":"Terminal feri & wisata paus","pos":Vector2(2700,-1500),"radius":500.0,"height":205.0,"port":Vector2(2700,-880),"port_heading":180.0,"max_len":120.0,"seed":37},
	{"id":"besi","name":"Pulau Besi","desc":"Industri & tambang: terminal kontainer, crane","pos":Vector2(3100,2100),"radius":560.0,"height":175.0,"port":Vector2(3100,1420),"port_heading":180.0,"max_len":220.0,"seed":41},
	{"id":"suar","name":"Pulau Suar","desc":"Mercusuar & stasiun SAR","pos":Vector2(-3000,1700),"radius":380.0,"height":205.0,"port":Vector2(-3000,2250),"port_heading":0.0,"max_len":70.0,"seed":53},
	{"id":"rimba","name":"Pulau Rimba","desc":"Hutan & dermaga kayu desa","pos":Vector2(-700,3300),"radius":460.0,"height":140.0,"port":Vector2(-700,2720),"port_heading":0.0,"max_len":45.0,"seed":67},
	{"id":"vulkan","name":"Pulau Vulkan","desc":"Gunung api, stasiun riset & rig lepas pantai","pos":Vector2(1500,3600),"radius":520.0,"height":430.0,"port":Vector2(1500,2980),"port_heading":0.0,"max_len":90.0,"seed":71},
]

# type menentukan alur kerja; from/to id pulau; kelas kapal yang cocok.
const MISSIONS := [
	{"id":"obat","name":"Antar Obat ke Pulau Rimba","type":"cargo","from":"tanjung","to":"rimba","classes":["Patroli","SAR"],"brief":"Ambil peti obat di dermaga Tanjung Arus, antar ke dermaga kayu Pulau Rimba. Alur karang dangkal — jaga draft.","risk":1.0},
	{"id":"periksa","name":"Periksa Kapal Mencurigakan","type":"inspect","from":"tanjung","to":"sembilan","classes":["Patroli"],"brief":"Kejar kapal tak dikenal di alur Sembilan, rapatkan lambung dan periksa dokumennya.","risk":1.3},
	{"id":"mayday","name":"Mayday di Selat Karang","type":"rescue","from":"suar","to":"suar","classes":["SAR","Patroli"],"brief":"Sinyal mayday dari sekoci di selat Karang. Temukan, angkat penyintas, antar ke Pulau Suar.","risk":1.5},
	{"id":"trawl","name":"Trawl di Zona Ikan","type":"fish","from":"karang","to":"karang","classes":["Trawler"],"brief":"Baca zona ikan, turunkan jaring, tarik perlahan, lalu jual hasil di pasar Pulau Karang.","risk":1.0},
	{"id":"tunda","name":"Sandarkan Kapal Kargo","type":"tow","from":"besi","to":"besi","classes":["Tunda"],"brief":"Kapal kargo mogok di alur Pulau Besi. Pasang tali tunda dan sandarkan perlahan ke dermaga.","risk":1.4},
	{"id":"feri","name":"Feri Jadwal Pagi","type":"ferry","from":"tanjung","to":"sembilan","classes":["Feri"],"brief":"Naikkan penumpang & kendaraan, berangkat tepat waktu ke Pulau Sembilan, sandar rapi.","risk":1.0},
	{"id":"kontainer","name":"Kontainer Tanjung Arus → Pulau Besi","type":"container","from":"tanjung","to":"besi","classes":["Kontainer"],"brief":"Crane memuat kontainer di Tanjung Arus. Berlayar ke Pulau Besi dan sandar dengan thruster.","risk":1.2},
	{"id":"survei","name":"Survei Dasar Laut Vulkan","type":"survey","from":"vulkan","to":"vulkan","classes":["Riset"],"brief":"Jalankan pola sonar di perairan Vulkan, berhenti di titik anomali untuk sampel ROV.","risk":1.1},
	{"id":"logistik","name":"Logistik Desa Rimba","type":"cargo","from":"karang","to":"rimba","classes":["Patroli","Trawler","Riset"],"brief":"Antar bahan pokok dari Pulau Karang ke desa Pulau Rimba sebelum malam.","risk":1.0},
	{"id":"wisata","name":"Wisata Paus & Sunset","type":"photo","from":"sembilan","to":"sembilan","classes":["Yacht","Feri","Patroli"],"brief":"Dekati kawanan paus perlahan — kecepatan rendah, jaga jarak — lalu pulang sebelum gelap.","risk":1.0},
	{"id":"salvage","name":"Salvage Bangkai di Karang","type":"tow","from":"suar","to":"karang","classes":["Tunda","SAR"],"brief":"Tarik bangkai perahu dari karang ke Pulau Karang. Tali putus bila terlalu cepat.","risk":1.6},
	{"id":"suplai","name":"Suplai Rig Vulkan","type":"cargo","from":"besi","to":"vulkan","classes":["Riset","Tunda","Kontainer"],"brief":"Antar suku cadang ke stasiun Vulkan. Prakiraan cuaca memburuk — putuskan berangkat sekarang.","risk":1.5},
	{"id":"bebas","name":"Berlayar Bebas","type":"free","from":"tanjung","to":"tanjung","classes":[],"brief":"Koin tak terbatas, bahan bakar & perbaikan gratis. Jelajahi Kepulauan Arus sesukamu.","risk":0.0},
]

static func island(id: String) -> Dictionary:
	for i in ISLANDS:
		if i.id == id: return i
	return ISLANDS[0]

static func ship(id: String) -> Dictionary:
	for s in FLEET:
		if s.id == id: return s
	return FLEET[0]

static func route_distance_m(a: String, b: String) -> float:
	return island(a).port.distance_to(island(b).port)

## Waktu misi masuk akal: jarak / kecepatan jelajah fisik + margin manuver.
## Tidak ada misi mustahil: batas = 2,2x waktu jelajah + 240 detik manuver.
static func mission_time_limit_s(m: Dictionary, ship_kn: float) -> float:
	var dist := route_distance_m(m.from, m.to)
	if m.type in ["rescue", "fish", "tow", "survey", "photo", "inspect"]:
		dist = maxf(dist, 2600.0)
	var phys_ms := maxf(ship_kn, 4.0) * 0.5144 * PHYS_SPEED_FACTOR
	var cruise_s := dist / phys_ms
	return cruise_s * 2.2 + 300.0

static func mission_pay(m: Dictionary) -> int:
	if m.type == "free": return 0
	var dist_nm := route_distance_m(m.from, m.to) / 280.0 ## 1 nm tampil ≈ 280 m fisik
	return int(round((900.0 + dist_nm * 260.0) * float(m.risk) / 10.0) * 10.0)

static func fuel_cost(ship_d: Dictionary, dist_m: float) -> int:
	# Konsumsi sebanding ukuran kapal; mode bebas gratis (ditangani pemanggil).
	return int(round(dist_m / 1000.0 * (2.0 + float(ship_d.length) * 0.09)))
