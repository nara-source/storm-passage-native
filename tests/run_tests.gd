extends SceneTree
## Tes logika headless: ekonomi/modal, waktu misi, inersia belok per kelas,
## kemudi roda putar. Jalankan: godot --headless --script tests/run_tests.gd

var failures := 0

func check(cond: bool, name: String) -> void:
	if cond:
		print("PASS ", name)
	else:
		failures += 1
		printerr("FAIL ", name)

func _init() -> void:
	# Modal awal 90.000 cukup membeli hampir semua kapal satu per satu
	check(SPData.START_COINS == 90000, "modal awal 90.000")
	var affordable := 0
	for s in SPData.FLEET:
		if int(s.price) <= SPData.START_COINS:
			affordable += 1
	check(affordable >= SPData.FLEET.size() - 1, "modal cukup hampir semua kapal (%d/%d)" % [affordable, SPData.FLEET.size()])
	check(SPData.FLEET.size() >= 14 and SPData.FLEET.size() <= 18, "armada 14-18 varian")
	var classes := {}
	for s in SPData.FLEET:
		classes[s.class] = true
	for c in ["Patroli", "SAR", "Trawler", "Tunda", "Feri", "Kontainer", "Riset", "Yacht", "Pesiar"]:
		check(classes.has(c), "kelas ada: " + c)
	check(SPData.ISLANDS.size() == 7, "7 pulau")
	# Pesiar terbesar termahal & terpanjang
	var cruise := SPData.ship("samudraraya")
	var max_price := 0
	for s in SPData.FLEET:
		max_price = maxi(max_price, int(s.price))
	check(int(cruise.price) == max_price and float(cruise.length) >= 190.0, "pesiar terbesar termahal")
	# Waktu misi masuk akal, tidak mustahil, untuk kapal terlambat yang cocok
	for m in SPData.MISSIONS:
		if m.type == "free":
			continue
		var slowest := 99.0
		for s in SPData.FLEET:
			if s.class in m.classes:
				slowest = minf(slowest, float(s.cruise))
		var limit := SPData.mission_time_limit_s(m, slowest)
		var dist := SPData.route_distance_m(m.from, m.to)
		var phys := slowest * 0.5144 * SPData.PHYS_SPEED_FACTOR
		check(limit > dist / phys * 1.8, "waktu misi longgar: " + m.id)
		check(SPData.mission_pay(m) > 300, "bayaran misi wajar: " + m.id)
	# Kemudi roda putar: batas ±2,5 putaran, rudder proporsional
	var sar := ShipSim.new(SPData.ship("penolong"))
	sar.set_wheel(TAU * 10.0)
	check(absf(sar.wheel_angle - TAU * 2.5) < 0.001, "roda berhenti di 2,5 putaran")
	check(absf(sar.rudder_deg - 35.0) < 0.01, "rudder penuh 35 derajat")
	sar.set_wheel(TAU * 1.25)
	check(absf(sar.rudder_deg - 17.5) < 0.01, "rudder proporsional setengah")
	# Drag melingkar melewati batas -PI/PI tidak melompat
	check(absf(ShipSim.wheel_drag_delta(3.0, -3.0) - (TAU - 6.0)) < 0.001, "drag roda melingkar wrap")
	# Inersia belok: SAR membangun ROT jauh lebih cepat dari kontainer
	var cont := ShipSim.new(SPData.ship("nusantara"))
	for sim in [sar, cont]:
		sim.moored = false
		sim.speed_kn = float(sim.spec.cruise)
		sim.throttle = float(sim.spec.cruise) / float(sim.spec.kn)
		sim.set_wheel(ShipSim.WHEEL_MAX)
	for i in 120: # 2 detik
		sar.step(1.0 / 60.0)
		cont.step(1.0 / 60.0)
	check(sar.rot_deg_s > cont.rot_deg_s * 4.0,
		"SAR responsif vs kontainer lambat (%.2f vs %.2f deg/dtk)" % [sar.rot_deg_s, cont.rot_deg_s])
	check(cont.heading_deg < 2.0, "heading kontainer tertinggal (inersia)")
	# Berhenti belok bertahap: rudder nol, ROT meluruh, tidak berhenti seketika
	var rot_before := sar.rot_deg_s
	sar.set_wheel(0.0)
	for i in 30:
		sar.step(1.0 / 60.0)
	check(sar.rot_deg_s > 0.05 and sar.rot_deg_s < rot_before, "ROT meluruh bertahap")
	# Mundur lemah
	var tug := ShipSim.new(SPData.ship("badak"))
	tug.moored = false
	tug.throttle = -0.35
	for i in 600:
		tug.step(1.0 / 60.0)
	check(tug.speed_kn < 0.0 and absf(tug.speed_kn) < float(tug.spec.kn) * 0.3, "mundur lemah")
	# Jarak berhenti kontainer >> SAR
	sar.speed_kn = 30.0
	cont.speed_kn = 16.0
	check(cont.stopping_distance_m() > sar.stopping_distance_m(),
		"jarak berhenti kontainer lebih jauh")
	# Tertambat tidak bergerak walau gas penuh
	var moored := ShipSim.new(SPData.ship("elang"))
	moored.throttle = 1.0
	check(moored.step(1.0) == Vector2.ZERO, "tertambat diam")
	print("TESTS_DONE failures=", failures)
	quit(1 if failures > 0 else 0)
