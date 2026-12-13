extends Node
## Audio asli: ambience laut/pelabuhan, mesin per kelas/RPM, klakson, camar,
## hujan/guntur, jingle menu. Volume terpisah musik/efek/radio.
## Mesin & sirene: Work With Sounds/Torsten Nilsson, CC BY 4.0 (lihat Kredit).

var settings := {}
var players := {}
var menu_player: AudioStreamPlayer
var sea_player: AudioStreamPlayer
var engine_player: AudioStreamPlayer
var weather_player: AudioStreamPlayer
var gull_timer := 0.0

func setup(parent: Node, p_settings: Dictionary) -> void:
	settings = p_settings
	if get_parent() == null:
		parent.add_child(self)
	menu_player = _player("jingles_STEEL00.ogg", "music", true)
	sea_player = _player("sea_loop.ogg", "sfx", true)
	engine_player = _player("engine_small.ogg", "sfx", true)
	weather_player = _player("rain_loop.ogg", "sfx", true)
	sea_player.volume_db = -16.0
	sea_player.play()
	_apply_volumes()

func _player(file: String, bus: String, loop: bool) -> AudioStreamPlayer:
	var p := AudioStreamPlayer.new()
	var path := "res://assets/audio/" + file
	if ResourceLoader.exists(path):
		var stream: AudioStream = load(path)
		if stream is AudioStreamOggVorbis:
			(stream as AudioStreamOggVorbis).loop = loop
		p.stream = stream
	p.set_meta("bus_kind", bus)
	add_child(p)
	players[file] = p
	return p

func _apply_volumes() -> void:
	for p in players.values():
		var kind: String = p.get_meta("bus_kind")
		var v := float(settings.get(kind, 0.8))
		p.volume_db = linear_to_db(maxf(v, 0.001)) - 6.0

func menu_music(on: bool) -> void:
	if on and not menu_player.playing:
		menu_player.volume_db = linear_to_db(maxf(float(settings.get("music", 0.7)), 0.001)) - 10.0
		menu_player.play()
	elif not on:
		menu_player.stop()

func _oneshot(file: String, kind := "sfx", vol_db := -6.0, pitch := 1.0) -> void:
	var p := AudioStreamPlayer.new()
	var path := "res://assets/audio/" + file
	if not ResourceLoader.exists(path):
		return
	p.stream = load(path)
	p.volume_db = linear_to_db(maxf(float(settings.get(kind, 0.8)), 0.001)) + vol_db
	p.pitch_scale = pitch
	add_child(p)
	p.play()
	p.finished.connect(p.queue_free)

func click() -> void: _oneshot("click_001.ogg", "sfx", -14.0)
func confirm() -> void: _oneshot("confirmation_001.ogg", "sfx", -10.0)
func back() -> void: _oneshot("back_001.ogg", "sfx", -12.0)
func radio_blip() -> void: _oneshot("bong_001.ogg", "radio", -16.0, 1.4)
func impact(wood: bool) -> void:
	_oneshot("impactWood_medium_000.ogg" if wood else "impactMetal_medium_000.ogg", "sfx", -4.0)

func horn(ship_class: String) -> void:
	if ship_class in ["Pesiar", "Feri", "Kontainer"]:
		_oneshot("horn_cruise.ogg", "sfx", -3.0)
	elif ship_class in ["SAR", "Patroli"]:
		_oneshot("siren.ogg", "sfx", -8.0)
	else:
		_oneshot("horn_ship.ogg", "sfx", -4.0)

func update_ship(sim: ShipSim, weather: String, helm: bool) -> void:
	# Mesin: pitch & volume mengikuti RPM/telegraph dan kelas kapal
	var big: bool = sim.spec["class"] in ["Kontainer", "Pesiar", "Feri", "Riset"]
	var want_file := "engine_big.ogg" if big else "engine_small.ogg"
	if engine_player.stream == null or not engine_player.stream.resource_path.ends_with(want_file):
		var path := "res://assets/audio/" + want_file
		if ResourceLoader.exists(path):
			var stream: AudioStream = load(path)
			if stream is AudioStreamOggVorbis:
				(stream as AudioStreamOggVorbis).loop = true
			engine_player.stream = stream
	var rpm := absf(sim.throttle)
	if rpm > 0.02 and not engine_player.playing:
		engine_player.play()
	elif rpm <= 0.02 and engine_player.playing:
		engine_player.stop()
	engine_player.pitch_scale = lerpf(0.72, 1.45, rpm)
	engine_player.volume_db = linear_to_db(maxf(float(settings.get("sfx", 0.9)), 0.001)) \
		+ lerpf(-20.0, -7.0, rpm)
	# Cuaca: hujan/badai; laut mengeras saat badai
	if weather in ["hujan", "badai"]:
		if not weather_player.playing:
			weather_player.play()
		weather_player.volume_db = linear_to_db(maxf(float(settings.get("sfx", 0.9)), 0.001)) \
			+ (-9.0 if weather == "badai" else -14.0)
	elif weather_player.playing:
		weather_player.stop()
	sea_player.volume_db = linear_to_db(maxf(float(settings.get("sfx", 0.9)), 0.001)) \
		+ (-8.0 if weather == "badai" else -16.0)
	# Camar sesekali di pelabuhan/siang
	gull_timer -= get_process_delta_time()
	if gull_timer <= 0.0:
		gull_timer = randf_range(18.0, 45.0)
		_oneshot("gull_single.ogg", "sfx", -18.0, randf_range(0.9, 1.1))
