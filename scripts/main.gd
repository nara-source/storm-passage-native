extends Node3D
## Storm Passage v2.0.0 — game kapal 3D Kepulauan Arus (Godot 4.5, Compatibility).
## Dunia dibangun dari aset asli CC0/CC-BY (lihat ATTRIBUTION.md): model Kenney,
## props & tekstur PBR & HDRI Poly Haven/ambientCG, audio Wikimedia/OGA.
## Bahasa Indonesia. Native Android, bukan WebView.

const VERSION := "2.0.0"
const SAVE_PATH := "user://storm_passage_save.json"

# ---------- keadaan permainan ----------
var coins := SPData.START_COINS
var owned := {"elang": true}
var reputation := 0
var selected_ship := "elang"
var selected_mission := "obat"
var free_roam := false
var settings := {"music": 0.7, "sfx": 0.9, "radio": 0.9, "quality": 1,
	"sensitivity": 1.0, "vibration": true, "subtitles": true}
var state := "lobby" ## lobby | sailing | paused
var cam_mode := "orbit" ## orbit | stern | cabin | deck | chart
var control_mode := "helm" ## helm | character
var hour := 9.5
var weather := "cerah" ## cerah|berawan|hujan|kabut|angin|badai
var wind_kn := 8.0
var wind_from := 315.0
var forecast: Array = []
var time_scale := 1.0

var sim: ShipSim
var ship_root: Node3D
var ship_model: Node3D
var bridge_root: Node3D
var helm_wheel_3d: Node3D
var radar_bar: Node3D
var propeller: Node3D
var flag_mesh: MeshInstance3D
var wake_particles: GPUParticles3D
var spray_particles: GPUParticles3D
var smoke_particles: GPUParticles3D
var nav_lights: Array = []
var crew_npcs: Array = []
var captain: Node3D
var captain_anim: AnimationPlayer
var captain_local := Vector3.ZERO ## posisi kapten relatif kapal / dunia saat di dermaga
var captain_on_ship := true
var captain_yaw := 0.0
var captain_speed := 0.0
var deck_height := 3.0
var bridge_pos := Vector3.ZERO
var bridge_depth := 6.0

var camera: Camera3D
var sun: DirectionalLight3D
var world_env: WorldEnvironment
var sea: MeshInstance3D
var sea_mat: ShaderMaterial
var rain_particles: GPUParticles3D
var ai_ships: Array = []
var buoys: Array = []
var cranes: Array = []
var gulls: Array = []
var whale: Node3D
var whale_t := 0.0
var lighthouse_beam: SpotLight3D
var port_npcs: Array = []
var tow_target: Node3D
var tow_attached := false

# misi aktif
var mission: Dictionary = {}
var mission_stage := 0
var mission_time := 0.0
var mission_limit := 0.0
var mission_target := Vector2.INF
var mission_action := ""
var fish_timer := 0.0
var cargo_loaded := false

# UI
var ui: CanvasLayer
var lobby_ui: Control
var hud_ui: Control
var wheel: WheelControl
var telegraph: TelegraphControl
var chart_big: ChartControl
var chart_mini: ChartControl
var lbl_objective: Label
var lbl_speed: Label
var lbl_compass: Label
var lbl_notify: Label
var lbl_radio: Label
var lbl_rudder: Label
var btn_action: Button
var btn_mode: Button
var btn_mooring: Button
var lobby_ship_label: Label
var lobby_info: Label
var carousel_box: HBoxContainer
var mission_box: VBoxContainer
var panel_box: PanelContainer
var panel_text: RichTextLabel
var joy_base: Control
var joy_knob: Control
var joy_vector := Vector2.ZERO
var _joy_touch := -1
var notify_until := 0.0
var radio_until := 0.0
var shot_mode := ""
var elapsed := 0.0
var rng := RandomNumberGenerator.new()

var _tex_cache := {}
var _scene_cache := {}
var _mat_cache := {}

const COL_BG := Color(0.04, 0.09, 0.14, 0.88)
const COL_PANEL := Color(0.06, 0.12, 0.18, 0.92)
const COL_ACCENT := Color(0.98, 0.76, 0.32)
const COL_TEXT := Color(0.94, 0.96, 0.98)
const COL_MUTED := Color(0.68, 0.76, 0.84)

func _ready() -> void:
	rng.seed = 20261214
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--shot="):
			shot_mode = a.trim_prefix("--shot=")
	_load_save()
	_build_environment()
	if shot_mode != "" and SPData.ship(shot_mode).id == shot_mode:
		pass # render kapal tunggal: tanpa dunia, jauh lebih cepat
	elif shot_mode.begins_with("island_"):
		_build_island(SPData.island(shot_mode.trim_prefix("island_")))
	else:
		_build_world()
	_build_player_ship(selected_ship)
	_build_ui()
	_apply_quality()
	_make_forecast()
	_enter_lobby()
	if shot_mode != "":
		_run_shot(shot_mode)

# ================= penyimpanan =================
func _load_save() -> void:
	if FileAccess.file_exists(SAVE_PATH):
		var f := FileAccess.open(SAVE_PATH, FileAccess.READ)
		var d = JSON.parse_string(f.get_as_text())
		if d is Dictionary:
			coins = int(d.get("coins", coins))
			owned = d.get("owned", owned)
			reputation = int(d.get("reputation", 0))
			selected_ship = str(d.get("selected_ship", "elang"))
			for k in settings:
				if d.get("settings", {}).has(k):
					settings[k] = d.settings[k]
	if not owned.has("elang"):
		owned["elang"] = true

func _save() -> void:
	var f := FileAccess.open(SAVE_PATH, FileAccess.WRITE)
	f.store_string(JSON.stringify({"coins": coins, "owned": owned,
		"reputation": reputation, "selected_ship": selected_ship, "settings": settings}))

# ================= aset & material =================
func tex(path: String) -> Texture2D:
	if not _tex_cache.has(path):
		_tex_cache[path] = load(path) if ResourceLoader.exists(path) else null
	return _tex_cache[path]

func pbr_material(name: String, tint := Color.WHITE, uv_scale := 1.0, rough := 0.85) -> StandardMaterial3D:
	var key := name + str(tint) + str(uv_scale)
	if _mat_cache.has(key):
		return _mat_cache[key]
	var m := StandardMaterial3D.new()
	var diff := tex("res://assets/textures/%s_diff.jpg" % name)
	if diff:
		m.albedo_texture = diff
		m.uv1_scale = Vector3(uv_scale, uv_scale, uv_scale)
	m.albedo_color = tint
	var nor := tex("res://assets/textures/%s_nor.jpg" % name)
	if nor:
		m.normal_enabled = true
		m.normal_texture = nor
	var arm := tex("res://assets/textures/%s_arm.jpg" % name)
	if arm:
		m.ao_enabled = true
		m.ao_texture = arm
		m.roughness_texture = arm
		m.roughness_texture_channel = BaseMaterial3D.TEXTURE_CHANNEL_GREEN
		m.metallic_texture = arm
		m.metallic_texture_channel = BaseMaterial3D.TEXTURE_CHANNEL_BLUE
		m.metallic = 0.85
	m.roughness = rough
	_mat_cache[key] = m
	return m

func flat_material(color: Color, rough := 0.8, metallic := 0.0, emission := 0.0) -> StandardMaterial3D:
	var key := "flat" + str(color) + str(rough) + str(metallic) + str(emission)
	if _mat_cache.has(key):
		return _mat_cache[key]
	var m := StandardMaterial3D.new()
	m.albedo_color = color
	m.roughness = rough
	m.metallic = metallic
	if emission > 0.0:
		m.emission_enabled = true
		m.emission = color
		m.emission_energy_multiplier = emission
	_mat_cache[key] = m
	return m

func model_scene(path: String) -> PackedScene:
	if not _scene_cache.has(path):
		_scene_cache[path] = load(path) if ResourceLoader.exists(path) else null
	return _scene_cache[path]

func spawn_model(path: String, parent: Node, pos := Vector3.ZERO,
		yaw_deg := 0.0, scale_v := Vector3.ONE, tint := Color.WHITE) -> Node3D:
	var ps := model_scene(path)
	if ps == null:
		push_warning("Model tidak ada: " + path)
		return Node3D.new()
	var inst: Node3D = ps.instantiate()
	inst.position = pos
	inst.rotation_degrees.y = yaw_deg
	inst.scale = scale_v
	parent.add_child(inst)
	if tint != Color.WHITE:
		_tint_recursive(inst, tint)
	return inst

func _tint_recursive(n: Node, tint: Color) -> void:
	if n is MeshInstance3D:
		var mi := n as MeshInstance3D
		for i in mi.mesh.get_surface_count():
			var base := mi.get_surface_override_material(i)
			if base == null:
				base = mi.mesh.surface_get_material(i)
			if base is StandardMaterial3D:
				var dup: StandardMaterial3D = base.duplicate()
				dup.albedo_color = dup.albedo_color * tint
				mi.set_surface_override_material(i, dup)
	for c in n.get_children():
		_tint_recursive(c, tint)

func node_aabb(n: Node) -> AABB:
	var result := AABB()
	var first := true
	var stack: Array = [[n, Transform3D.IDENTITY]]
	while not stack.is_empty():
		var item: Array = stack.pop_back()
		var cur: Node = item[0]
		var xf: Transform3D = item[1]
		if cur is Node3D and cur != n:
			xf = xf * (cur as Node3D).transform
		if cur is MeshInstance3D:
			var world: AABB = xf * (cur as MeshInstance3D).get_aabb()
			if first:
				result = world; first = false
			else:
				result = result.merge(world)
		for c in cur.get_children():
			stack.append([c, xf])
	return result

func box(parent: Node, size: Vector3, pos: Vector3, mat: Material, yaw_deg := 0.0) -> MeshInstance3D:
	var mi := MeshInstance3D.new()
	var bm := BoxMesh.new()
	bm.size = size
	bm.material = mat
	mi.mesh = bm
	mi.position = pos
	mi.rotation_degrees.y = yaw_deg
	parent.add_child(mi)
	return mi

func cylinder(parent: Node, radius: float, height: float, pos: Vector3, mat: Material) -> MeshInstance3D:
	var mi := MeshInstance3D.new()
	var cm := CylinderMesh.new()
	cm.top_radius = radius; cm.bottom_radius = radius; cm.height = height
	cm.radial_segments = 14
	cm.material = mat
	mi.mesh = cm
	mi.position = pos
	parent.add_child(mi)
	return mi

# ================= lingkungan, langit, cuaca =================
func _build_environment() -> void:
	camera = Camera3D.new()
	camera.far = 14000.0
	camera.fov = 58.0
	add_child(camera)
	sun = DirectionalLight3D.new()
	sun.shadow_enabled = true
	sun.directional_shadow_max_distance = 900.0
	add_child(sun)
	world_env = WorldEnvironment.new()
	var env := Environment.new()
	env.background_mode = Environment.BG_SKY
	env.sky = Sky.new()
	env.ambient_light_source = Environment.AMBIENT_SOURCE_SKY
	env.ambient_light_energy = 0.85
	env.reflected_light_source = Environment.REFLECTION_SOURCE_SKY
	env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
	env.fog_enabled = true
	env.fog_light_color = Color(0.72, 0.82, 0.9)
	env.fog_density = 0.00012
	env.glow_enabled = true
	world_env.environment = env
	add_child(world_env)
	# Laut: bidang besar mengikuti pemain (shader ombak dunia)
	sea = MeshInstance3D.new()
	var plane := PlaneMesh.new()
	plane.size = Vector2(16000, 16000)
	plane.subdivide_width = 160
	plane.subdivide_depth = 160
	sea.mesh = plane
	sea_mat = ShaderMaterial.new()
	sea_mat.shader = load("res://shaders/sea.gdshader")
	sea.material_override = sea_mat
	add_child(sea)
	# Hujan (partikel mengikuti kamera)
	rain_particles = _make_particles(2600, Color(0.75, 0.85, 0.95, 0.55), 0.06, Vector3(0, -26, 0), 1.1)
	rain_particles.emitting = false
	add_child(rain_particles)
	_update_sky(true)

func _make_particles(amount: int, color: Color, size: float, vel: Vector3, lifetime: float) -> GPUParticles3D:
	var p := GPUParticles3D.new()
	p.amount = amount
	p.lifetime = lifetime
	p.visibility_aabb = AABB(Vector3(-160, -60, -160), Vector3(320, 140, 320))
	var pm := ParticleProcessMaterial.new()
	pm.direction = vel.normalized()
	pm.initial_velocity_min = vel.length() * 0.75
	pm.initial_velocity_max = vel.length() * 1.25
	pm.spread = 14.0
	pm.gravity = Vector3(0, -3.5, 0) if vel.y > -5.0 else Vector3.ZERO
	pm.emission_shape = ParticleProcessMaterial.EMISSION_SHAPE_BOX
	pm.emission_box_extents = Vector3(55, 4, 55) if vel.y < -5.0 else Vector3(1, 1, 1)
	pm.scale_min = size * 0.7
	pm.scale_max = size * 1.5
	pm.color = color
	p.process_material = pm
	var quad := QuadMesh.new()
	quad.size = Vector2(1, 1)
	var m := StandardMaterial3D.new()
	m.albedo_color = color
	m.albedo_texture = tex("res://particle.png")
	m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	m.billboard_mode = BaseMaterial3D.BILLBOARD_ENABLED
	quad.material = m
	p.draw_pass_1 = quad
	return p

var _sky_key := ""
func _update_sky(force := false) -> void:
	var period := "day"
	if hour < 5.5 or hour > 19.5: period = "night"
	elif hour < 7.5 or hour > 17.0: period = "sunset"
	if weather in ["berawan", "hujan", "kabut", "badai"] and period == "day":
		period = "overcast"
	var key := period + weather
	if key == _sky_key and not force:
		pass
	else:
		_sky_key = key
		var files := {"day": "simons_town_harbour_2k.hdr",
			"sunset": "small_harbour_sunset_2k.hdr",
			"night": "qwantani_night_puresky_2k.hdr",
			"overcast": "kloofendal_overcast_puresky_2k.hdr"}
		var t := tex("res://assets/hdri/" + files[period])
		if t:
			var pano := PanoramaSkyMaterial.new()
			pano.panorama = t
			pano.energy_multiplier = 0.55 if period == "night" else 1.0
			world_env.environment.sky.sky_material = pano
	# Matahari mengikuti jam
	var sun_t := clampf((hour - 6.0) / 12.0, 0.0, 1.0)
	var elev := sin(sun_t * PI) * 62.0
	sun.rotation_degrees = Vector3(-maxf(elev, 2.0), lerpf(-115.0, 115.0, sun_t), 0)
	var day_factor := clampf(sin(sun_t * PI) * 1.6, 0.0, 1.0)
	if hour < 5.5 or hour > 19.5:
		day_factor = 0.0
	sun.light_energy = lerpf(0.06, 1.25, day_factor)
	if weather in ["berawan", "hujan", "kabut", "badai"]:
		sun.light_energy *= 0.45
	sun.light_color = Color(1.0, lerpf(0.55, 0.95, day_factor), lerpf(0.38, 0.9, day_factor))
	var env := world_env.environment
	env.ambient_light_energy = lerpf(0.28, 0.9, day_factor)
	env.fog_density = {"cerah": 0.000055, "berawan": 0.00022, "angin": 0.00016,
		"hujan": 0.00045, "kabut": 0.0016, "badai": 0.0007}[weather]
	env.fog_light_color = Color(0.72, 0.82, 0.9).lerp(Color(0.05, 0.08, 0.14), 1.0 - day_factor)
	sea_mat.set_shader_parameter("wave_amp",
		{"cerah": 0.45, "berawan": 0.6, "angin": 1.0, "hujan": 0.85, "kabut": 0.4, "badai": 1.9}[weather])
	sea_mat.set_shader_parameter("deep_color",
		Color(0.015, 0.16, 0.30).lerp(Color(0.004, 0.03, 0.07), 1.0 - day_factor))
	rain_particles.emitting = weather in ["hujan", "badai"]

func _make_forecast() -> void:
	forecast.clear()
	var kinds := ["cerah", "cerah", "berawan", "angin", "hujan", "cerah", "kabut", "berawan"]
	for i in 6:
		var w: String = kinds[rng.randi() % kinds.size()]
		if i == 4 and rng.randf() < 0.35:
			w = "badai"
		forecast.append({"hour": int(hour) + i * 2, "weather": w,
			"wind": int(rng.randf_range(5, 30))})

func forecast_text() -> String:
	var names := {"cerah": "Cerah", "berawan": "Berawan", "angin": "Angin kencang",
		"hujan": "Hujan", "kabut": "Kabut", "badai": "BADAI"}
	var parts: Array = []
	for f in forecast.slice(0, 4):
		parts.append("%02d.00 %s %d kn" % [int(f.hour) % 24, names[f.weather], int(f.wind)])
	return "Prakiraan: " + "  ·  ".join(parts)

# ================= dunia: pulau & pelabuhan =================
func island_height(isl: Dictionary, p: Vector2) -> float:
	var d := p.distance_to(isl.pos) / float(isl.radius)
	if d >= 1.25:
		return -14.0
	var base := pow(maxf(0.0, 1.0 - d * d), 1.35) * float(isl.height)
	var n := sin(p.x * 0.011 + float(isl.seed)) * cos(p.y * 0.013 - float(isl.seed) * 0.7)
	base += n * float(isl.height) * 0.16 * maxf(0.0, 1.0 - d)
	if isl.id == "vulkan":
		base += pow(maxf(0.0, 1.0 - d * 1.6), 2.0) * 190.0
	return base - 6.0

func water_depth(p: Vector2) -> float:
	var depth := 42.0
	for isl in SPData.ISLANDS:
		depth = minf(depth, -island_height(isl, p))
	return depth

func _build_world() -> void:
	for isl in SPData.ISLANDS:
		_build_island(isl)
	_build_buoys()
	_build_ai_traffic()
	_build_wildlife()
	# Kapal museum fotorealistik Poly Haven di hub
	spawn_model("res://assets/props/ship_pinnace/ship_pinnace_2k.gltf", self,
		Vector3(-190, 0.4, 700), 90.0, Vector3.ONE * 2.2)
	spawn_model("res://assets/props/dutch_ship_medium/dutch_ship_medium_2k.gltf", self,
		Vector3(230, 0.2, 730), -90.0, Vector3.ONE * 1.6)

func _build_island(isl: Dictionary) -> void:
	var root := Node3D.new()
	root.position = Vector3(isl.pos.x, 0, isl.pos.y)
	add_child(root)
	# Terrain radial dengan vertex color (pasir/rumput/batu)
	var rings := 26
	var segs := 56
	var verts := PackedVector3Array()
	var colors := PackedColorArray()
	var normals := PackedVector3Array()
	var idx := PackedInt32Array()
	var r_max := float(isl.radius) * 1.28
	for ri in rings + 1:
		for si in segs + 1:
			var a := float(si) / segs * TAU
			var rr := pow(float(ri) / rings, 1.25) * r_max
			var local := Vector2(cos(a) * rr, sin(a) * rr)
			var h := island_height(isl, isl.pos + local)
			verts.append(Vector3(local.x, h, local.y))
			var sand := clampf(1.6 - absf(h - 1.0) / 5.0, 0.0, 1.0)
			var rock := clampf((h - float(isl.height) * 0.45) / 40.0, 0.0, 1.0)
			if isl.id == "vulkan":
				rock = clampf(rock + clampf((h - 90.0) / 120.0, 0.0, 1.0), 0.0, 1.0)
			colors.append(Color(sand, maxf(0.0, 1.0 - sand - rock), rock))
			var e := 14.0
			var hx := island_height(isl, isl.pos + local + Vector2(e, 0)) - island_height(isl, isl.pos + local - Vector2(e, 0))
			var hz := island_height(isl, isl.pos + local + Vector2(0, e)) - island_height(isl, isl.pos + local - Vector2(0, e))
			normals.append(Vector3(-hx / (2.0 * e), 1.0, -hz / (2.0 * e)).normalized())
	for ri in rings:
		for si in segs:
			var a := ri * (segs + 1) + si
			var b := a + segs + 1
			idx.append_array([a, b, a + 1, a + 1, b, b + 1])
	var arrays := []
	arrays.resize(Mesh.ARRAY_MAX)
	arrays[Mesh.ARRAY_VERTEX] = verts
	arrays[Mesh.ARRAY_COLOR] = colors
	arrays[Mesh.ARRAY_NORMAL] = normals
	arrays[Mesh.ARRAY_INDEX] = idx
	var mesh := ArrayMesh.new()
	mesh.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arrays)
	var mi := MeshInstance3D.new()
	mi.mesh = mesh
	var tm := ShaderMaterial.new()
	tm.shader = load("res://shaders/terrain.gdshader")
	tm.set_shader_parameter("sand_tex", tex("res://assets/textures/coast_sand_01_diff.jpg"))
	tm.set_shader_parameter("grass_tex", tex("res://assets/textures/grass_ground_diff.jpg"))
	tm.set_shader_parameter("rock_tex", tex("res://assets/textures/dark_rock_diff.jpg"))
	tm.set_shader_parameter("sand_nor", tex("res://assets/textures/coast_sand_01_nor.jpg"))
	tm.set_shader_parameter("grass_nor", tex("res://assets/textures/grass_ground_nor.jpg"))
	tm.set_shader_parameter("rock_nor", tex("res://assets/textures/dark_rock_nor.jpg"))
	mi.material_override = tm
	root.add_child(mi)
	_build_port(isl, root)
	_scatter_nature(isl, root)
	if isl.id == "suar":
		_build_lighthouse(isl, root)
	if isl.id == "vulkan":
		# Asap gunung + rig lepas pantai
		var smoke := _make_particles(120, Color(0.55, 0.55, 0.58, 0.4), 14.0, Vector3(2, 9, 0), 7.0)
		smoke.position = Vector3(0, float(isl.height) + 205.0, 0)
		root.add_child(smoke)
		var rig := Node3D.new()
		rig.position = Vector3(isl.port.x + 700, 0, isl.port.y - 350)
		add_child(rig)
		for lx in [-26, 26]:
			for lz in [-26, 26]:
				cylinder(rig, 2.2, 46, Vector3(lx, 12, lz), pbr_material("rusty_metal_04", Color.WHITE, 3.0))
		box(rig, Vector3(84, 5, 84), Vector3(0, 38, 0), pbr_material("metal_plate", Color.WHITE, 4.0))
		spawn_model("res://assets/city/building-a.glb", rig, Vector3(-14, 40, 0), 0, Vector3.ONE * 7.0)
		cylinder(rig, 1.4, 52, Vector3(24, 64, 18), flat_material(Color(0.8, 0.3, 0.2), 0.6, 0.4))
		var rig_light := OmniLight3D.new()
		rig_light.light_color = Color(1, 0.35, 0.2)
		rig_light.position = Vector3(24, 92, 18)
		rig.add_child(rig_light)
		nav_lights.append({"light": rig_light, "phase": 0.0, "speed": 1.4})

func _build_port(isl: Dictionary, root: Node3D) -> void:
	var port_local := Vector3(isl.port.x - isl.pos.x, 0, isl.port.y - isl.pos.y)
	var to_port := Vector2(port_local.x, port_local.z).normalized()
	var quay_len := clampf(float(isl.max_len) * 1.5, 150.0, 340.0)
	var quay := Node3D.new()
	quay.position = port_local - Vector3(to_port.x, 0, to_port.y) * 26.0
	quay.rotation.y = atan2(to_port.x, to_port.y)
	root.add_child(quay)
	# Dermaga beton PBR + aspal + bollard + ban fender + lampu
	box(quay, Vector3(quay_len, 5, 58), Vector3(0, 0.5, 0),
		pbr_material("concrete_floor_worn_001", Color.WHITE, 14.0))
	box(quay, Vector3(quay_len, 0.35, 50), Vector3(0, 3.15, -2),
		pbr_material("asphalt_02", Color.WHITE, 16.0))
	for i in int(quay_len / 34.0):
		var x := -quay_len / 2 + 18 + i * 34.0
		cylinder(quay, 0.55, 1.5, Vector3(x, 3.9, 26.5), flat_material(Color(0.15, 0.15, 0.17), 0.5, 0.7))
		spawn_model("res://assets/props/old_tyre/old_tyre_2k.gltf", quay,
			Vector3(x + 8, 1.6, 29.6), 0, Vector3.ONE * 1.5)
		if i % 2 == 0:
			spawn_model("res://assets/props/street_lamp_01/street_lamp_01_2k.gltf", quay,
				Vector3(x, 3.3, 18), 180, Vector3.ONE * 1.15)
			var lamp := OmniLight3D.new()
			lamp.light_color = Color(1.0, 0.82, 0.55)
			lamp.light_energy = 0.0
			lamp.omni_range = 46.0
			lamp.position = Vector3(x, 11.5, 18)
			quay.add_child(lamp)
			nav_lights.append({"light": lamp, "phase": -1.0, "speed": 0.0, "port_lamp": true})
	# Bangunan pelabuhan dari city kit + fasad gudang fotorealistik
	var building_count := 7 if isl.id in ["tanjung", "besi"] else 4
	for i in building_count:
		var bx := -quay_len / 2 + 30 + i * (quay_len - 60) / maxf(building_count - 1, 1)
		var bname := "building-%s.glb" % "abcdefghijklmnopqrt"[rng.randi() % 18]
		var sc := rng.randf_range(13.0, 20.0)
		spawn_model("res://assets/city/" + bname, quay, Vector3(bx, 3.3, -38), 0,
			Vector3(sc, sc * rng.randf_range(0.8, 1.5), sc))
	if isl.id in ["tanjung", "besi", "sembilan"]:
		spawn_model("res://assets/props/modular_factory_facade/modular_factory_facade_2k.gltf",
			quay, Vector3(quay_len * 0.32, 3.3, -30), 0, Vector3.ONE * 0.85)
	# Tumpukan kontainer warna-warni + peti + tong
	var cont_tints := [Color(0.85, 0.3, 0.22), Color(0.2, 0.45, 0.8), Color(0.25, 0.65, 0.4),
		Color(0.9, 0.6, 0.2), Color(0.55, 0.55, 0.6)]
	for i in (16 if isl.id in ["tanjung", "besi"] else 6):
		var cx := rng.randf_range(-quay_len / 2 + 16, quay_len / 2 - 16)
		var cz := rng.randf_range(-22, 6)
		var level := rng.randi() % 3
		var c := spawn_model("res://assets/ships/cargo-container-%s.glb" % "abc"[rng.randi() % 3],
			quay, Vector3(cx, 3.3 + level * 2.62, cz), [0, 90][rng.randi() % 2],
			Vector3(1.77, 2.38, 2.21), cont_tints[rng.randi() % cont_tints.size()])
		c.rotation.y += rng.randf_range(-0.02, 0.02)
	for i in 8:
		spawn_model("res://assets/props/wooden_crate_01/wooden_crate_01_2k.gltf", quay,
			Vector3(rng.randf_range(-quay_len / 2 + 10, quay_len / 2 - 10), 3.3, rng.randf_range(8, 20)),
			rng.randf() * 360, Vector3.ONE * rng.randf_range(0.9, 1.5))
		spawn_model("res://assets/props/Barrel_01/Barrel_01_2k.gltf", quay,
			Vector3(rng.randf_range(-quay_len / 2 + 10, quay_len / 2 - 10), 3.3, rng.randf_range(8, 20)),
			0, Vector3.ONE)
	# Kendaraan pelabuhan
	for i in (6 if isl.id in ["tanjung", "sembilan"] else 3):
		var car: String = ["sedan", "taxi", "van", "truck", "delivery", "suv-luxury"][rng.randi() % 6]
		spawn_model("res://assets/cars/%s.glb" % car, quay,
			Vector3(rng.randf_range(-quay_len / 2 + 14, quay_len / 2 - 14), 3.3, rng.randf_range(-8, 12)),
			[0, 90, 180, 270][rng.randi() % 4], Vector3.ONE * 2.1)
	# Crane pelabuhan beranimasi (slew pelan) di pelabuhan besar
	if isl.id in ["tanjung", "besi"]:
		var crane := spawn_model("res://assets/props/overhead_crane/overhead_crane_2k.gltf",
			quay, Vector3(-quay_len * 0.22, 3.3, 8), 90, Vector3.ONE * 2.6)
		cranes.append({"node": crane, "base_yaw": crane.rotation.y, "phase": rng.randf() * TAU})
	# Dermaga kayu kecil untuk pulau desa
	if isl.id in ["rimba", "karang", "suar"]:
		for i in 5:
			spawn_model("res://assets/props/modular_wooden_pier/modular_wooden_pier_2k.gltf",
				quay, Vector3(-30 + i * 15, 1.2, 34), 0, Vector3.ONE * 1.4)
	# Nama pelabuhan melayang kecil
	var label := Label3D.new()
	label.text = isl.name
	label.font_size = 96
	label.pixel_size = 0.105
	label.modulate = Color(1, 1, 1, 0.92)
	label.outline_size = 14
	label.billboard = BaseMaterial3D.BILLBOARD_ENABLED
	label.position = quay.position + Vector3(0, 34, 0)
	root.add_child(label)
	# NPC pelabuhan berjalan di dermaga
	for i in 5:
		var npc := _spawn_character(root, quay.position + Vector3(
			rng.randf_range(-quay_len / 3, quay_len / 3), 3.3, rng.randf_range(-6, 20)),
			rng.randf() * 360.0)
		port_npcs.append({"node": npc.node, "anim": npc.anim, "center": quay.position,
			"range": quay_len * 0.38, "phase": rng.randf() * TAU, "speed": rng.randf_range(0.7, 1.3),
			"yaw_base": quay.rotation.y})

func _scatter_nature(isl: Dictionary, root: Node3D) -> void:
	var palms := ["palm-straight", "palm-bend", "palm-detailed-straight", "palm-detailed-bend"]
	var trees := ["tree_palmTall", "tree_palmDetailedTall", "tree_oak", "tree_default", "tree_pineTallA"]
	var placed := 0
	var tries := 0
	while placed < 78 and tries < 700:
		tries += 1
		var a := rng.randf() * TAU
		var rr := sqrt(rng.randf()) * float(isl.radius) * 0.96
		var p := Vector2(cos(a) * rr, sin(a) * rr)
		var h := island_height(isl, isl.pos + p)
		if h < 2.0 or h > float(isl.height) * 0.75:
			continue
		if p.distance_to(Vector2(isl.port.x - isl.pos.x, isl.port.y - isl.pos.y)) < 130.0:
			continue
		var use_palm := h < 26.0
		if use_palm and rng.randf() < 0.6:
			spawn_model("res://assets/pirate/%s.glb" % palms[rng.randi() % palms.size()],
				root, Vector3(p.x, h - 0.3, p.y), rng.randf() * 360,
				Vector3.ONE * rng.randf_range(2.6, 4.2))
		else:
			spawn_model("res://assets/nature/%s.glb" % trees[rng.randi() % trees.size()],
				root, Vector3(p.x, h - 0.3, p.y), rng.randf() * 360,
				Vector3.ONE * rng.randf_range(3.2, 5.6))
		placed += 1
	for i in 26:
		var a := rng.randf() * TAU
		var rr := float(isl.radius) * rng.randf_range(0.92, 1.12)
		var p := Vector2(cos(a) * rr, sin(a) * rr)
		var h := island_height(isl, isl.pos + p)
		spawn_model("res://assets/nature/rock_large%s.glb" % "ABCDEF"[rng.randi() % 6],
			root, Vector3(p.x, maxf(h, -2.0), p.y), rng.randf() * 360,
			Vector3.ONE * rng.randf_range(2.5, 6.0))

func _build_lighthouse(isl: Dictionary, root: Node3D) -> void:
	var pos := Vector2(120, -160)
	var h := island_height(isl, isl.pos + pos)
	var tower := Node3D.new()
	tower.position = Vector3(pos.x, h, pos.y)
	root.add_child(tower)
	# Menara mercusuar: silinder PBR beton + pita merah + galeri + lampu
	cylinder(tower, 7.5, 46, Vector3(0, 23, 0), pbr_material("concrete034", Color(0.95, 0.94, 0.9), 2.0))
	cylinder(tower, 7.7, 9, Vector3(0, 14, 0), flat_material(Color(0.8, 0.2, 0.16), 0.7))
	cylinder(tower, 7.7, 9, Vector3(0, 32, 0), flat_material(Color(0.8, 0.2, 0.16), 0.7))
	cylinder(tower, 9.5, 2.2, Vector3(0, 47, 0), flat_material(Color(0.16, 0.17, 0.2), 0.5, 0.6))
	cylinder(tower, 4.6, 7, Vector3(0, 51.5, 0),
		flat_material(Color(1.0, 0.9, 0.6), 0.25, 0.0, 2.2))
	cylinder(tower, 5.4, 3.4, Vector3(0, 56.5, 0), flat_material(Color(0.16, 0.17, 0.2), 0.5, 0.6))
	spawn_model("res://assets/props/bridge_portable_searchlight/portable_searchlight_2k.gltf",
		tower, Vector3(0, 49.5, 0), 0, Vector3.ONE * 2.4)
	lighthouse_beam = SpotLight3D.new()
	lighthouse_beam.light_color = Color(1.0, 0.92, 0.7)
	lighthouse_beam.light_energy = 0.0
	lighthouse_beam.spot_range = 1500.0
	lighthouse_beam.spot_angle = 7.0
	lighthouse_beam.position = Vector3(0, 52, 0)
	lighthouse_beam.rotation_degrees = Vector3(-4, 0, 0)
	tower.add_child(lighthouse_beam)

func _build_buoys() -> void:
	# Alur berpelampung merah (kiri masuk) & hijau (kanan masuk) tiap pelabuhan
	for isl in SPData.ISLANDS:
		var dir: Vector2 = (isl.port - isl.pos).normalized()
		var side := Vector2(-dir.y, dir.x)
		for i in 3:
			var center: Vector2 = isl.port + dir * (170.0 + i * 210.0)
			for s in [-1.0, 1.0]:
				var p: Vector2 = center + side * s * (85.0 + i * 22.0)
				var buoy := Node3D.new()
				buoy.position = Vector3(p.x, 0, p.y)
				add_child(buoy)
				var tint := Color(0.9, 0.18, 0.14) if s < 0 else Color(0.12, 0.75, 0.3)
				spawn_model("res://assets/props/ocean_buoy/ocean_buoy_2k.gltf", buoy,
					Vector3.ZERO, rng.randf() * 360, Vector3.ONE * 2.6, tint)
				var lamp := OmniLight3D.new()
				lamp.light_color = tint
				lamp.light_energy = 0.0
				lamp.omni_range = 60.0
				lamp.position = Vector3(0, 7.5, 0)
				buoy.add_child(lamp)
				buoys.append({"node": buoy, "lamp": lamp, "phase": rng.randf() * TAU,
					"base_y": 0.0})
				nav_lights.append({"light": lamp, "phase": rng.randf() * TAU, "speed": 1.1})

func _spawn_character(parent: Node, pos: Vector3, yaw_deg: float, model := "") -> Dictionary:
	var models := ["character-male-a", "character-male-c", "character-female-a",
		"character-female-c", "character-worker", "character-male-e"]
	var m: String = model if model != "" else models[rng.randi() % models.size()]
	var node := spawn_model("res://assets/characters/%s.glb" % m, parent, pos, yaw_deg,
		Vector3.ONE * 2.45)
	var anim := _find_anim(node)
	if anim and anim.has_animation("idle"):
		anim.play("idle")
	return {"node": node, "anim": anim}

func _find_anim(n: Node) -> AnimationPlayer:
	if n is AnimationPlayer:
		return n
	for c in n.get_children():
		var r := _find_anim(c)
		if r:
			return r
	return null

func _play_anim(anim: AnimationPlayer, name: String) -> void:
	if anim and anim.has_animation(name) and anim.current_animation != name:
		anim.play(name, 0.25)

# ================= trafik AI & satwa =================
func _build_ai_traffic() -> void:
	var routes := [
		{"ship": "sembilan", "from": "sembilan", "to": "tanjung"},
		{"ship": "feeder", "from": "besi", "to": "tanjung"},
		{"ship": "rezeki", "from": "karang", "to": "rimba"},
		{"ship": "rajawali", "from": "suar", "to": "karang"},
		{"ship": "angin", "from": "sembilan", "to": "vulkan"},
	]
	for r in routes:
		var spec := SPData.ship(r.ship)
		var node := _make_ship_visual(spec, false)
		add_child(node)
		var start: Vector2 = SPData.island(r.from).port + Vector2(160, 220)
		node.position = Vector3(start.x, 0, start.y)
		ai_ships.append({"node": node, "spec": spec, "from": r.from, "to": r.to,
			"heading": 0.0, "speed_kn": float(spec.cruise) * 0.8, "wait": rng.randf() * 20.0})
	# Perahu nelayan bekerja melingkar dekat Karang
	for i in 3:
		var spec := SPData.ship("rezeki")
		var node := _make_ship_visual(spec, false)
		add_child(node)
		ai_ships.append({"node": node, "spec": spec, "fishing": true,
			"center": SPData.island("karang").pos + Vector2(-900 + i * 260, -700),
			"radius": 320.0 + i * 90.0, "angle": rng.randf() * TAU,
			"heading": 0.0, "speed_kn": 4.0, "wait": 0.0})

func _build_wildlife() -> void:
	# Camar mengitari pelabuhan (kerucut putih kecil + sayap; gerak melingkar)
	for i in 14:
		var g := Node3D.new()
		var body := MeshInstance3D.new()
		var sm := SphereMesh.new()
		sm.radius = 0.55; sm.height = 0.8
		sm.material = flat_material(Color(0.96, 0.97, 0.98), 0.9)
		body.mesh = sm
		body.scale = Vector3(1, 0.75, 2.1)
		g.add_child(body)
		for s in [-1.0, 1.0]:
			var wing := box(g, Vector3(2.6, 0.08, 0.85), Vector3(s * 1.55, 0.18, 0),
				flat_material(Color(0.88, 0.9, 0.93), 0.9))
			wing.rotation_degrees.z = s * 12.0
			wing.name = "wing"
		add_child(g)
		var center = SPData.island(["tanjung", "karang", "sembilan"][i % 3]).port
		gulls.append({"node": g, "center": center, "radius": rng.randf_range(90, 260),
			"height": rng.randf_range(26, 60), "phase": rng.randf() * TAU,
			"speed": rng.randf_range(0.08, 0.16)})
	# Paus: badan besar muncul-tenggelam sesekali dekat Sembilan
	whale = Node3D.new()
	var wb := MeshInstance3D.new()
	var wsm := SphereMesh.new()
	wsm.radius = 3.2; wsm.height = 6.4
	wsm.material = flat_material(Color(0.16, 0.22, 0.3), 0.45)
	wb.mesh = wsm
	wb.scale = Vector3(1, 0.85, 3.4)
	whale.add_child(wb)
	var tail := box(whale, Vector3(5.5, 0.5, 2.6), Vector3(0, 0.8, 11.5),
		flat_material(Color(0.16, 0.22, 0.3), 0.45))
	tail.rotation_degrees.x = -18.0
	var spout := _make_particles(90, Color(0.92, 0.97, 1.0, 0.7), 0.5, Vector3(0, 9, 0), 1.3)
	spout.position = Vector3(0, 2.6, -6)
	whale.add_child(spout)
	whale.position = Vector3(2050, -4, -2350)
	add_child(whale)

# ================= kapal pemain =================
func _make_ship_visual(spec: Dictionary, is_player: bool) -> Node3D:
	var root := Node3D.new()
	var length := float(spec.length)
	var beam := float(spec.beam)
	var model := spawn_model("res://assets/ships/%s.glb" % spec.model, root)
	# Skala non-seragam ke panjang/lebar meter nyata; tinggi moderat.
	var sx := beam / 2.4
	var sz := length / float(spec.model_len)
	var sy := clampf(sz * 0.8, 1.4, 6.0)
	if spec["class"] in ["Kontainer", "Feri", "Pesiar", "Riset"]:
		sy = clampf(sz * 0.42, 1.8, 6.2)
	model.scale = Vector3(sx, sy, sz)
	model.position.y = -float(spec.draft) * 0.55
	_tint_recursive(model, Color(minf(spec.tint.r * 1.38, 1.5), minf(spec.tint.g * 1.38, 1.5), minf(spec.tint.b * 1.38, 1.5)))
	# Dek dari AABB model nyata agar perlengkapan duduk di dek, bukan melayang/terbenam
	var bb := node_aabb(model)
	var deck_frac = {"Kontainer": 0.36, "Feri": 0.40, "Pesiar": 0.42, "Yacht": 0.30,
		"Trawler": 0.45, "Riset": 0.42}.get(spec["class"], 0.58)
	var deck_y := clampf(bb.position.y + bb.size.y * deck_frac, 1.4, 16.0)
	root.set_meta("deck_y", deck_y)
	# Plat dek PBR asli tipis hanya untuk kapal kecil/menengah
	if length < 70.0:
		var deck_mat := pbr_material("wood_floor_deck" if spec["class"] in ["Yacht", "Trawler"] else "metal_plate",
			Color(0.9, 0.9, 0.9), length * 0.22)
		box(root, Vector3(beam * 0.8, 0.22, length * 0.86),
			Vector3(0, deck_y - 0.1, 0), deck_mat)
	_add_ship_equipment(root, spec, is_player, deck_y)
	return root

func _deck_y(spec: Dictionary) -> float:
	match spec["class"]:
		"Patroli", "SAR", "Yacht": return 2.1
		"Trawler", "Tunda": return 3.4
		"Riset": return 6.5
		"Feri": return 9.0
		"Kontainer": return 11.0
		"Pesiar": return 13.0
	return 3.0

func _add_ship_equipment(root: Node3D, spec: Dictionary, is_player: bool, dy: float) -> void:
	var length := float(spec.length)
	var beam := float(spec.beam)
	# Tiang radar + bar berputar (pemain) / statis (AI)
	var mast_z := length * 0.16
	cylinder(root, 0.22, clampf(length * 0.16, 2.4, 16.0),
		Vector3(0, dy + clampf(length * 0.08, 1.2, 8.0), mast_z),
		flat_material(Color(0.75, 0.78, 0.82), 0.45, 0.6))
	var radar := Node3D.new()
	radar.position = Vector3(0, dy + clampf(length * 0.16, 2.4, 16.0), mast_z)
	root.add_child(radar)
	box(radar, Vector3(clampf(beam * 0.42, 1.3, 7.0), 0.24, 0.6), Vector3.ZERO,
		flat_material(Color(0.92, 0.94, 0.96), 0.5))
	if is_player:
		radar_bar = radar
	# Lampu navigasi: merah kiri, hijau kanan, putih tiang
	var light_defs := [[Vector3(-beam * 0.48, dy + 2.2, -length * 0.18), Color(1, 0.15, 0.1)],
		[Vector3(beam * 0.48, dy + 2.2, -length * 0.18), Color(0.15, 1, 0.35)],
		[Vector3(0, dy + clampf(length * 0.17, 4.5, 17.0), mast_z), Color(1, 0.97, 0.9)]]
	for ld in light_defs:
		var s := MeshInstance3D.new()
		var sm := SphereMesh.new()
		sm.radius = clampf(length * 0.007, 0.14, 0.5); sm.height = sm.radius * 2.0
		sm.material = flat_material(ld[1], 0.3, 0.0, 2.4)
		s.mesh = sm
		s.position = ld[0]
		root.add_child(s)
		if is_player:
			var omni := OmniLight3D.new()
			omni.light_color = ld[1]
			omni.light_energy = 0.0
			omni.omni_range = 26.0
			omni.position = ld[0]
			root.add_child(omni)
			nav_lights.append({"light": omni, "phase": -2.0, "speed": 0.0, "player": true})
	# Bendera buritan berkibar (shader sederhana via rotasi di _process untuk pemain)
	var flag_h := clampf(length * 0.16, 2.2, 9.0)
	var flag_pole := cylinder(root, 0.09, flag_h, Vector3(0, dy + flag_h / 2.0, length * 0.47),
		flat_material(Color(0.8, 0.8, 0.82), 0.5, 0.5))
	var flag := MeshInstance3D.new()
	var fm := PlaneMesh.new()
	fm.size = Vector2(clampf(length * 0.15, 1.7, 8.0), clampf(length * 0.09, 1.0, 4.8))
	fm.orientation = PlaneMesh.FACE_Z
	var flag_mat := StandardMaterial3D.new()
	flag_mat.albedo_color = Color(0.85, 0.16, 0.14)
	flag_mat.emission_enabled = true
	flag_mat.emission = Color(0.85, 0.16, 0.14)
	flag_mat.emission_energy_multiplier = 0.45
	flag_mat.cull_mode = BaseMaterial3D.CULL_DISABLED
	fm.material = flag_mat
	flag.mesh = fm
	flag.position = Vector3(clampf(length * 0.075, 0.85, 4.0), dy + flag_h * 0.82, length * 0.47)
	root.add_child(flag)
	if is_player:
		flag_mesh = flag
	# Perlengkapan per kelas dari props asli
	match spec["class"]:
		"Kontainer":
			var tints := [Color(0.85, 0.3, 0.22), Color(0.2, 0.45, 0.8), Color(0.25, 0.65, 0.4),
				Color(0.9, 0.6, 0.2), Color(0.6, 0.35, 0.65)]
			var rows := int(length * 0.62 / 6.6)
			var cols := clampi(int(beam / 3.1), 3, 8)
			for r in rows:
				for c in cols:
					for lvl in 3:
						if rng.randf() < 0.14: continue
						spawn_model("res://assets/ships/cargo-container-%s.glb" % "abc"[rng.randi() % 3],
							root, Vector3((float(c) - float(cols - 1) / 2.0) * 2.72,
								dy + 1.32 + lvl * 2.62, -length * 0.36 + r * 6.6), 0,
							Vector3(1.77, 2.38, 2.21), tints[rng.randi() % tints.size()])
		"Trawler":
			for i in 7:
				spawn_model("res://assets/props/wooden_crate_01/wooden_crate_01_2k.gltf", root,
					Vector3(rng.randf_range(-beam * 0.3, beam * 0.3), dy, rng.randf_range(0, length * 0.34)),
					rng.randf() * 360, Vector3.ONE * 1.3)
				spawn_model("res://assets/props/Barrel_01/Barrel_01_2k.gltf", root,
					Vector3(rng.randf_range(-beam * 0.35, beam * 0.35), dy, rng.randf_range(-length * 0.1, length * 0.38)),
					0, Vector3.ONE)
			cylinder(root, 0.3, 9, Vector3(0, dy + 4.5, length * 0.3),
				flat_material(Color(0.4, 0.42, 0.45), 0.5, 0.6))
		"Tunda":
			for i in 8:
				var side := -1.0 if i % 2 == 0 else 1.0
				spawn_model("res://assets/props/old_tyre/old_tyre_2k.gltf", root,
					Vector3(side * beam * 0.52, dy - 1.4, -length * 0.36 + (i / 2) * length * 0.24),
					90, Vector3.ONE * 1.7)
			cylinder(root, 0.7, 2.4, Vector3(0, dy + 1.2, length * 0.28),
				flat_material(Color(0.16, 0.16, 0.18), 0.45, 0.7))
		"SAR", "Patroli":
			spawn_model("res://assets/props/lifebuoy/lifebuoy_2k.gltf", root,
				Vector3(beam * 0.34, dy + 1.6, length * 0.08), 90, Vector3.ONE * 1.6)
			spawn_model("res://assets/props/life_jacket/life_jacket_2k.gltf", root,
				Vector3(-beam * 0.3, dy + 0.4, length * 0.2), 20, Vector3.ONE * 1.4)
			spawn_model("res://assets/props/bridge_portable_searchlight/portable_searchlight_2k.gltf",
				root, Vector3(0, dy + 2.6, -length * 0.22), 180, Vector3.ONE * 1.8)
			spawn_model("res://assets/props/bridge_Megaphone_01/Megaphone_01_2k.gltf", root,
				Vector3(beam * 0.28, dy + 1.1, -length * 0.05), 0, Vector3.ONE * 1.2)
		"Feri", "Pesiar":
			for s in [-1.0, 1.0]:
				for i in 4:
					spawn_model("res://assets/ships/boat-row-large.glb", root,
						Vector3(s * beam * 0.43, dy + 2.1, -length * 0.28 + i * length * 0.17),
						0, Vector3(1.25, 1.25, 2.5), Color(1.35, 0.68, 0.2))
			spawn_model("res://assets/props/bridge_outdoor_table_chair_set_01/outdoor_table_chair_set_01_2k.gltf",
				root, Vector3(0, dy, length * 0.36), 0, Vector3.ONE * 1.6)
		"Riset":
			spawn_model("res://assets/props/overhead_crane/overhead_crane_2k.gltf", root,
				Vector3(0, dy, length * 0.3), 0, Vector3.ONE * 1.5)
			spawn_model("res://assets/ships/cargo-container-b.glb", root,
				Vector3(0, dy + 1.32, length * 0.08), 0, Vector3(1.77, 2.38, 2.21),
				Color(0.92, 0.92, 0.94))
			spawn_model("res://assets/props/ocean_buoy/ocean_buoy_2k.gltf", root,
				Vector3(beam * 0.3, dy, length * 0.4), 0, Vector3.ONE * 1.8)
		"Yacht":
			spawn_model("res://assets/props/bridge_outdoor_table_chair_set_01/outdoor_table_chair_set_01_2k.gltf",
				root, Vector3(0, dy, length * 0.3), 0, Vector3.ONE * 1.3)
			spawn_model("res://assets/props/lifebuoy/lifebuoy_2k.gltf", root,
				Vector3(beam * 0.36, dy + 1.4, length * 0.05), 90, Vector3.ONE * 1.4)

func _build_player_ship(ship_id: String) -> void:
	if ship_root:
		ship_root.queue_free()
		crew_npcs.clear()
		nav_lights = nav_lights.filter(func(e): return not e.get("player", false))
	var spec := SPData.ship(ship_id)
	selected_ship = ship_id
	sim = ShipSim.new(spec)
	ship_root = _make_ship_visual(spec, true)
	ship_model = ship_root.get_child(0)
	add_child(ship_root)
	deck_height = float(ship_root.get_meta("deck_y", _deck_y(spec)))
	_build_bridge(spec)
	# Baling-baling buritan berputar + wake + spray + asap
	propeller = Node3D.new()
	propeller.position = Vector3(0, -float(spec.draft) * 0.45, float(spec.length) * 0.5)
	ship_root.add_child(propeller)
	for i in 4:
		var blade := box(propeller, Vector3(0.28, clampf(float(spec.beam) * 0.22, 1.2, 4.6), 0.14),
			Vector3.ZERO, flat_material(Color(0.72, 0.58, 0.3), 0.35, 0.85))
		blade.rotation_degrees.z = i * 90.0 + 24.0
		blade.position = Vector3(sin(deg_to_rad(i * 90.0)) * 0.8, cos(deg_to_rad(i * 90.0)) * 0.8, 0)
	wake_particles = _make_particles(420, Color(0.93, 0.97, 0.98, 0.42), clampf(float(spec.length) * 0.022, 0.55, 2.4),
		Vector3(0, 0.6, 9), 2.6)
	wake_particles.position = Vector3(0, 0.25, float(spec.length) * 0.5)
	wake_particles.emitting = false
	ship_root.add_child(wake_particles)
	spray_particles = _make_particles(260, Color(0.95, 0.98, 1.0, 0.55), clampf(float(spec.length) * 0.012, 0.3, 1.1),
		Vector3(0, 4.5, -3), 0.9)
	spray_particles.position = Vector3(0, 0.6, -float(spec.length) * 0.48)
	spray_particles.emitting = false
	ship_root.add_child(spray_particles)
	smoke_particles = _make_particles(90, Color(0.32, 0.33, 0.36, 0.34), clampf(float(spec.length) * 0.02, 0.5, 2.2),
		Vector3(0, 6.5, 1.5), 3.4)
	smoke_particles.position = Vector3(0, deck_height + clampf(float(spec.length) * 0.12, 3.5, 13.0),
		float(spec.length) * 0.18)
	smoke_particles.emitting = false
	ship_root.add_child(smoke_particles)
	# Kapten + kru NPC di dek
	var walk_y := deck_height
	if spec["class"] in ["Kontainer", "Pesiar", "Feri"]:
		walk_y += clampf(float(spec.length) * 0.085, 6.0, 16.0)
	var cap := _spawn_character(ship_root, Vector3(0, walk_y, float(spec.length) * 0.34),
		180.0, "character-male-a")
	captain = cap.node
	captain_anim = cap.anim
	captain_local = Vector3(0, walk_y, float(spec.length) * 0.34)
	captain.set_meta("walk_y", walk_y)
	captain_on_ship = true
	var crew_models := ["character-female-a", "character-worker", "character-male-c"]
	for i in 3:
		var c := _spawn_character(ship_root, Vector3(
			[-1.6, 1.8, 0.6][i] * clampf(float(spec.beam) * 0.14, 0.7, 2.2), deck_height,
			float(spec.length) * [0.05, 0.32, -0.22][i]), rng.randf() * 360.0, crew_models[i])
		crew_npcs.append({"node": c.node, "anim": c.anim, "phase": rng.randf() * TAU,
			"base": c.node.position})
	_spawn_at_port("tanjung")

func _spawn_at_port(island_id: String) -> void:
	var isl := SPData.island(island_id)
	var dir: Vector2 = (isl.port - isl.pos).normalized()
	var start: Vector2 = isl.port + dir * (float(sim.spec.length) * 0.62 + 26.0)
	ship_root.position = Vector3(start.x, 0, start.y)
	sim.heading_deg = float(isl.port_heading)
	sim.speed_kn = 0.0
	sim.throttle = 0.0
	sim.set_wheel(0.0)
	sim.moored = true
	sim.anchored = false
	ship_root.rotation = Vector3.ZERO
	ship_root.rotation.y = deg_to_rad(-sim.heading_deg)
	if telegraph:
		telegraph.set_value(0.0)
	if wheel:
		wheel.set_angle(0.0)

func _build_bridge(spec: Dictionary) -> void:
	## Kabin/bridge unik per kelas: ukuran, warna, dan perlengkapan beda.
	## Props asli Poly Haven: konsol, layar, kompas, radio, kursi, roda kemudi.
	var length := float(spec.length)
	var beam := float(spec.beam)
	var dy := float(ship_root.get_meta("deck_y", _deck_y(spec)))
	if spec["class"] in ["Kontainer", "Pesiar", "Feri"]:
		dy += clampf(float(spec.length) * 0.085, 6.0, 16.0)
	var big = spec["class"] in ["Kontainer", "Pesiar", "Feri"]
	var w := clampf(beam * 0.82, 3.4, 21.0)
	var h := 3.1 if not big else 3.9
	var depth := clampf(length * 0.13, 3.6, 11.0)
	bridge_depth = depth
	var bz := -length * 0.20 if spec["class"] != "Kontainer" else length * 0.30
	bridge_pos = Vector3(0, dy + h * 0.52, bz)
	bridge_root = Node3D.new()
	bridge_root.position = Vector3(0, dy, bz)
	ship_root.add_child(bridge_root)
	var wall_tint = {"Patroli": Color(0.82, 0.86, 0.9), "SAR": Color(0.95, 0.6, 0.35),
		"Trawler": Color(0.75, 0.68, 0.55), "Tunda": Color(0.7, 0.35, 0.3),
		"Feri": Color(0.92, 0.94, 0.96), "Kontainer": Color(0.65, 0.72, 0.8),
		"Riset": Color(0.88, 0.8, 0.72), "Yacht": Color(0.85, 0.76, 0.62),
		"Pesiar": Color(0.94, 0.92, 0.88)}.get(spec["class"], Color.WHITE)
	var wall := pbr_material("metal_plate", wall_tint, 2.2, 0.6)
	var floor_mat := pbr_material("wood_floor_deck" if spec["class"] in ["Yacht", "Pesiar", "Feri"] else "metalwalkway014",
		Color.WHITE, 2.4, 0.7)
	box(bridge_root, Vector3(w, 0.3, depth), Vector3(0, 0.15, 0), floor_mat)
	box(bridge_root, Vector3(w, 0.3, depth), Vector3(0, h, 0), wall)
	box(bridge_root, Vector3(0.3, h, depth), Vector3(-w / 2, h / 2, 0), wall)
	box(bridge_root, Vector3(0.3, h, depth), Vector3(w / 2, h / 2, 0), wall)
	box(bridge_root, Vector3(w, h, 0.3), Vector3(0, h / 2, depth / 2), wall)
	# Dinding depan: pilar + kaca miring, pandangan bebas ke haluan
	var glass := StandardMaterial3D.new()
	glass.albedo_color = Color(0.55, 0.78, 0.9, 0.20)
	glass.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	glass.roughness = 0.08
	glass.metallic = 0.4
	var pillars := 5 if big else 3
	for i in pillars:
		var x := -w / 2 + i * w / float(pillars - 1)
		box(bridge_root, Vector3(0.34, h, 0.34), Vector3(x, h / 2, -depth / 2), wall)
	box(bridge_root, Vector3(w, h * 0.34, 0.24), Vector3(0, h * 0.17, -depth / 2), wall)
	var glass_mesh := box(bridge_root, Vector3(w, h * 0.62, 0.06),
		Vector3(0, h * 0.66, -depth / 2), glass)
	glass_mesh.rotation_degrees.x = -7.0
	# Konsol depan + layar radar/ECDIS + laptop + kompas + radio
	spawn_model("res://assets/props/bridge_metal_office_desk/metal_office_desk_2k.gltf",
		bridge_root, Vector3(-w * 0.24, 0.3, -depth / 2 + 1.15), 180,
		Vector3(clampf(w * 0.16, 1.0, 3.2), 1.15, 1.15))
	spawn_model("res://assets/props/bridge_metal_office_desk/metal_office_desk_2k.gltf",
		bridge_root, Vector3(w * 0.24, 0.3, -depth / 2 + 1.15), 180,
		Vector3(clampf(w * 0.16, 1.0, 3.2), 1.15, 1.15))
	var screens := 3 if big else 2
	for i in screens:
		var sx := (float(i) - float(screens - 1) / 2.0) * clampf(w * 0.3, 1.7, 4.6)
		spawn_model("res://assets/props/bridge_Television_01/Television_01_2k.gltf",
			bridge_root, Vector3(sx, 1.05, -depth / 2 + 0.95), 180, Vector3.ONE * 1.25)
	spawn_model("res://assets/props/bridge_classic_laptop/classic_laptop_2k.gltf",
		bridge_root, Vector3(w * 0.3, 1.12, -depth / 2 + 1.5), 195, Vector3.ONE * 1.3)
	spawn_model("res://assets/props/bridge_seadogs_compass/seadogs_compass_2k.gltf",
		bridge_root, Vector3(0, 0.3, -depth / 2 + 2.15), 0, Vector3.ONE * 1.5)
	spawn_model("res://assets/props/bridge_vintage_radio_transceiver/vintage_radio_transceiver_2k.gltf",
		bridge_root, Vector3(-w * 0.38, 1.12, -depth / 2 + 1.45), 170, Vector3.ONE * 1.25)
	spawn_model("res://assets/props/bridge_binoculars/binoculars_2k.gltf",
		bridge_root, Vector3(w * 0.14, 1.2, -depth / 2 + 1.3), 0, Vector3.ONE * 1.4)
	spawn_model("res://assets/props/bridge_binder_notebook/binder_notebook_2k.gltf",
		bridge_root, Vector3(-w * 0.16, 1.16, -depth / 2 + 1.55), 24, Vector3.ONE * 1.3)
	spawn_model("res://assets/props/bridge_wall_clock/wall_clock_2k.gltf",
		bridge_root, Vector3(w * 0.3, h - 0.85, depth / 2 - 0.35), 180, Vector3.ONE * 1.5)
	spawn_model("res://assets/props/bridge_desk_lamp_arm_01/desk_lamp_arm_01_2k.gltf",
		bridge_root, Vector3(-w * 0.42, 1.1, -depth / 2 + 1.2), 140, Vector3.ONE * 1.2)
	# Roda kemudi kayu asli berputar mengikuti kemudi HUD
	helm_wheel_3d = Node3D.new()
	helm_wheel_3d.position = Vector3(0, 1.45, -depth / 2 + 2.75)
	bridge_root.add_child(helm_wheel_3d)
	var wheel_model := spawn_model("res://assets/props/bridge_spinning_wheel_01/spinning_wheel_01_2k.gltf",
		helm_wheel_3d, Vector3.ZERO, 0, Vector3.ONE * clampf(w * 0.16, 0.85, 1.9))
	wheel_model.rotation_degrees.x = 78.0
	cylinder(bridge_root, 0.16, 1.45, Vector3(0, 0.72, -depth / 2 + 2.75),
		flat_material(Color(0.35, 0.25, 0.16), 0.6))
	# Kursi nakhoda + sofa/meja untuk feri/pesiar
	if big:
		spawn_model("res://assets/props/bridge_ArmChair_01/ArmChair_01_2k.gltf",
			bridge_root, Vector3(0, 0.3, -depth / 2 + 3.9), 180, Vector3.ONE * 1.35)
		spawn_model("res://assets/props/bridge_Sofa_01/Sofa_01_2k.gltf",
			bridge_root, Vector3(-w * 0.3, 0.3, depth / 2 - 1.7), 0, Vector3.ONE * 1.3)
		spawn_model("res://assets/props/bridge_dining_table/dining_table_2k.gltf",
			bridge_root, Vector3(w * 0.3, 0.3, depth / 2 - 1.8), 0, Vector3.ONE * 1.25)
	else:
		spawn_model("res://assets/props/bridge_bar_chair_round_01/bar_chair_round_01_2k.gltf",
			bridge_root, Vector3(0, 0.3, -depth / 2 + 3.8), 180, Vector3.ONE * 1.3)
	var bridge_light := OmniLight3D.new()
	bridge_light.light_color = Color(1.0, 0.88, 0.7)
	bridge_light.light_energy = 1.1
	bridge_light.omni_range = clampf(w * 1.1, 6.0, 22.0)
	bridge_light.position = Vector3(0, h - 0.5, 0)
	bridge_root.add_child(bridge_light)
	bridge_root.visible = false

# ================= UI =================
func _style(bg: Color, border := Color.TRANSPARENT, radius := 12) -> StyleBoxFlat:
	var s := StyleBoxFlat.new()
	s.bg_color = bg
	s.corner_radius_top_left = radius
	s.corner_radius_top_right = radius
	s.corner_radius_bottom_left = radius
	s.corner_radius_bottom_right = radius
	if border.a > 0.0:
		s.border_color = border
		s.set_border_width_all(1)
	s.content_margin_left = 14; s.content_margin_right = 14
	s.content_margin_top = 10; s.content_margin_bottom = 10
	return s

func _button(text: String, parent: Node, min_size := Vector2.ZERO, accent := false) -> Button:
	var b := Button.new()
	b.text = text
	b.custom_minimum_size = min_size
	b.add_theme_font_size_override("font_size", 17)
	b.add_theme_color_override("font_color", Color(0.08, 0.1, 0.12) if accent else COL_TEXT)
	b.add_theme_stylebox_override("normal",
		_style(COL_ACCENT if accent else Color(0.10, 0.18, 0.26, 0.94),
			Color(1, 1, 1, 0.14) if not accent else Color.TRANSPARENT, 12))
	b.add_theme_stylebox_override("hover",
		_style(Color(1.0, 0.83, 0.42) if accent else Color(0.16, 0.27, 0.38, 0.97),
			Color(1, 1, 1, 0.22), 12))
	b.add_theme_stylebox_override("pressed", _style(Color(0.9, 0.66, 0.24) if accent else Color(0.07, 0.13, 0.2, 0.97)))
	parent.add_child(b)
	return b

func _label(text: String, parent: Node, size := 16, color := COL_TEXT) -> Label:
	var l := Label.new()
	l.text = text
	l.add_theme_font_size_override("font_size", size)
	l.add_theme_color_override("font_color", color)
	l.add_theme_color_override("font_shadow_color", Color(0, 0, 0, 0.65))
	l.add_theme_constant_override("shadow_offset_x", 1)
	l.add_theme_constant_override("shadow_offset_y", 1)
	parent.add_child(l)
	return l

func _build_ui() -> void:
	ui = CanvasLayer.new()
	add_child(ui)
	_build_lobby_ui()
	_build_hud_ui()
	_build_panel()
	AudioMan.setup(self, settings)

func _build_lobby_ui() -> void:
	lobby_ui = Control.new()
	lobby_ui.set_anchors_preset(Control.PRESET_FULL_RECT)
	lobby_ui.mouse_filter = Control.MOUSE_FILTER_IGNORE
	ui.add_child(lobby_ui)
	# Judul kiri atas
	var title_box := VBoxContainer.new()
	title_box.position = Vector2(26, 20)
	title_box.mouse_filter = Control.MOUSE_FILTER_IGNORE
	lobby_ui.add_child(title_box)
	_label("STORM PASSAGE", title_box, 40, COL_TEXT)
	_label("Kepulauan Arus · v" + VERSION, title_box, 16, COL_ACCENT)
	lobby_info = _label("", title_box, 16, COL_MUTED)
	# Panel kanan: chart + prakiraan + misi
	var right := PanelContainer.new()
	right.set_anchors_preset(Control.PRESET_CENTER_RIGHT)
	right.position = Vector2(-452, -318)
	right.size = Vector2(428, 636)
	right.add_theme_stylebox_override("panel", _style(COL_PANEL, Color(1, 1, 1, 0.12), 18))
	lobby_ui.add_child(right)
	var rv := VBoxContainer.new()
	rv.add_theme_constant_override("separation", 8)
	right.add_child(rv)
	_label("CHART KEPULAUAN ARUS", rv, 15, COL_ACCENT)
	chart_big = ChartControl.new()
	chart_big.custom_minimum_size = Vector2(396, 218)
	rv.add_child(chart_big)
	_label("", rv, 13, COL_MUTED).name = "forecast"
	_label("PILIH MISI", rv, 15, COL_ACCENT)
	var scroll := ScrollContainer.new()
	scroll.custom_minimum_size = Vector2(396, 218)
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	rv.add_child(scroll)
	mission_box = VBoxContainer.new()
	mission_box.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	mission_box.add_theme_constant_override("separation", 6)
	scroll.add_child(mission_box)
	# Bawah: info kapal + carousel galangan bergambar
	var bottom := PanelContainer.new()
	bottom.set_anchors_preset(Control.PRESET_BOTTOM_WIDE)
	bottom.offset_left = 22; bottom.offset_right = -478
	bottom.offset_top = -252; bottom.offset_bottom = -20
	bottom.add_theme_stylebox_override("panel", _style(COL_PANEL, Color(1, 1, 1, 0.12), 18))
	lobby_ui.add_child(bottom)
	var bv := VBoxContainer.new()
	bv.add_theme_constant_override("separation", 6)
	bottom.add_child(bv)
	lobby_ship_label = _label("", bv, 19, COL_TEXT)
	var car_scroll := ScrollContainer.new()
	car_scroll.custom_minimum_size = Vector2(0, 128)
	car_scroll.vertical_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	bv.add_child(car_scroll)
	carousel_box = HBoxContainer.new()
	carousel_box.add_theme_constant_override("separation", 10)
	car_scroll.add_child(carousel_box)
	var actions := HBoxContainer.new()
	actions.add_theme_constant_override("separation", 10)
	bv.add_child(actions)
	var sail := _button("BERLAYAR", actions, Vector2(220, 54), true)
	sail.add_theme_font_size_override("font_size", 22)
	sail.pressed.connect(_on_sail_pressed)
	var buy := _button("Beli Kapal", actions, Vector2(150, 54))
	buy.name = "buy_btn"
	buy.pressed.connect(_on_buy_pressed)
	var free_btn := _button("Berlayar Bebas: Mati", actions, Vector2(210, 54))
	free_btn.name = "free_btn"
	free_btn.pressed.connect(func():
		free_roam = not free_roam
		if free_roam:
			selected_mission = "bebas"
		_refresh_lobby())
	# Tombol kecil kiri tengah: pengaturan, kredit, tutorial
	var side := VBoxContainer.new()
	side.position = Vector2(26, 150)
	side.add_theme_constant_override("separation", 8)
	lobby_ui.add_child(side)
	_button("Pengaturan", side, Vector2(168, 42)).pressed.connect(_show_settings)
	_button("Tutorial Kemudi", side, Vector2(168, 42)).pressed.connect(_show_tutorial)
	_button("Kredit Aset", side, Vector2(168, 42)).pressed.connect(_show_credits)
	_refresh_lobby()

func _refresh_lobby() -> void:
	if not lobby_ui:
		return
	var spec := SPData.ship(selected_ship)
	lobby_info.text = "Koin %s   ·   Reputasi %d   ·   %s" % [
		_format_coins(coins if not free_roam else 999999), reputation, forecast_text()]
	lobby_ship_label.text = "%s — %s · %d m · %d kn (jelajah %d) · %s · %s" % [
		spec.name, spec["class"], int(spec.length), int(spec.kn), int(spec.cruise),
		spec.capacity, spec.job]
	# Carousel bergambar render asli tiap kapal
	for c in carousel_box.get_children():
		c.queue_free()
	for s in SPData.FLEET:
		var card := Button.new()
		card.custom_minimum_size = Vector2(168, 124)
		card.clip_contents = true
		var is_owned: bool = owned.has(s.id)
		var selected: bool = s.id == selected_ship
		card.add_theme_stylebox_override("normal", _style(
			Color(0.14, 0.24, 0.34, 0.97) if selected else Color(0.08, 0.14, 0.21, 0.94),
			COL_ACCENT if selected else Color(1, 1, 1, 0.12), 14))
		card.add_theme_stylebox_override("hover", _style(Color(0.18, 0.3, 0.42, 0.97),
			COL_ACCENT, 14))
		var img := TextureRect.new()
		var render_path := "res://assets/renders/%s.png" % s.id
		if ResourceLoader.exists(render_path):
			img.texture = load(render_path)
		img.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
		img.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_COVERED
		img.set_anchors_preset(Control.PRESET_FULL_RECT)
		img.offset_bottom = -38
		img.mouse_filter = Control.MOUSE_FILTER_IGNORE
		if not is_owned:
			img.modulate = Color(0.45, 0.5, 0.58)
		card.add_child(img)
		var cap := Label.new()
		cap.text = "%s\n%d m · %d kn%s" % [s.name, int(s.length), int(s.kn),
			"" if is_owned else " · %s koin" % _format_coins(int(s.price))]
		cap.add_theme_font_size_override("font_size", 13)
		cap.add_theme_color_override("font_color", COL_TEXT)
		cap.position = Vector2(8, 84)
		cap.mouse_filter = Control.MOUSE_FILTER_IGNORE
		card.add_child(cap)
		var sid: String = s.id
		card.pressed.connect(func():
			selected_ship = sid
			_build_player_ship(sid)
			_refresh_lobby()
			AudioMan.click())
		carousel_box.add_child(card)
	# Kartu misi bergambar (render pulau tujuan)
	for c in mission_box.get_children():
		c.queue_free()
	for m in SPData.MISSIONS:
		var fits: bool = m.classes.is_empty() or spec["class"] in m.classes
		var card := Button.new()
		card.custom_minimum_size = Vector2(392, 78)
		card.clip_contents = true
		var selected: bool = m.id == selected_mission
		card.add_theme_stylebox_override("normal", _style(
			Color(0.15, 0.26, 0.36, 0.97) if selected else Color(0.08, 0.14, 0.21, 0.94),
			COL_ACCENT if selected else Color(1, 1, 1, 0.10), 12))
		card.add_theme_stylebox_override("hover", _style(Color(0.19, 0.32, 0.44, 0.97), COL_ACCENT, 12))
		var img := TextureRect.new()
		var rp := "res://assets/renders/island_%s.png" % m.to
		if ResourceLoader.exists(rp):
			img.texture = load(rp)
		img.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
		img.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_COVERED
		img.position = Vector2(0, 0)
		img.size = Vector2(104, 78)
		img.mouse_filter = Control.MOUSE_FILTER_IGNORE
		if not fits:
			img.modulate = Color(0.4, 0.45, 0.52)
		card.add_child(img)
		var txt := Label.new()
		var pay := SPData.mission_pay(m)
		txt.text = "%s\n%s → %s%s" % [m.name, SPData.island(m.from).name, SPData.island(m.to).name,
			" · bayaran %s" % _format_coins(pay) if pay > 0 else " · gratis"]
		if not fits:
			txt.text += "\nPerlu kapal: " + ", ".join(m.classes)
		txt.add_theme_font_size_override("font_size", 13)
		txt.add_theme_color_override("font_color", COL_TEXT if fits else COL_MUTED)
		txt.position = Vector2(114, 7)
		txt.mouse_filter = Control.MOUSE_FILTER_IGNORE
		card.add_child(txt)
		var mid: String = m.id
		card.pressed.connect(func():
			selected_mission = mid
			free_roam = mid == "bebas"
			_refresh_lobby()
			AudioMan.click())
		mission_box.add_child(card)
	var buy_btn := lobby_ui.find_child("buy_btn", true, false) as Button
	if buy_btn:
		if owned.has(selected_ship):
			buy_btn.text = "Kapal Dimiliki"
			buy_btn.disabled = true
		else:
			buy_btn.text = "Beli %s koin" % _format_coins(int(spec.price))
			buy_btn.disabled = coins < int(spec.price) and not free_roam
	var free_btn := lobby_ui.find_child("free_btn", true, false) as Button
	if free_btn:
		free_btn.text = "Berlayar Bebas: " + ("Aktif" if free_roam else "Mati")
	var fc := lobby_ui.find_child("forecast", true, false) as Label
	if fc:
		fc.text = forecast_text()
	if chart_big and ship_root:
		chart_big.ship_pos = Vector2(ship_root.position.x, ship_root.position.z)
		chart_big.ship_heading = sim.heading_deg
		chart_big.refresh()

func _format_coins(v: int) -> String:
	var s := str(v)
	var out := ""
	while s.length() > 3:
		out = "." + s.right(3) + out
		s = s.left(s.length() - 3)
	return s + out

func _on_buy_pressed() -> void:
	var spec := SPData.ship(selected_ship)
	if owned.has(selected_ship):
		return
	if free_roam or coins >= int(spec.price):
		if not free_roam:
			coins -= int(spec.price)
		owned[selected_ship] = true
		_save()
		AudioMan.confirm()
	_refresh_lobby()

func _build_hud_ui() -> void:
	hud_ui = Control.new()
	hud_ui.set_anchors_preset(Control.PRESET_FULL_RECT)
	hud_ui.mouse_filter = Control.MOUSE_FILTER_IGNORE
	hud_ui.visible = false
	ui.add_child(hud_ui)
	# Kompas + jam + cuaca kiri atas (kecil)
	lbl_compass = _label("", hud_ui, 17, COL_TEXT)
	lbl_compass.position = Vector2(20, 14)
	# Objektif satu baris atas tengah
	lbl_objective = _label("", hud_ui, 17, COL_TEXT)
	lbl_objective.set_anchors_preset(Control.PRESET_CENTER_TOP)
	lbl_objective.offset_left = -320; lbl_objective.offset_right = 320; lbl_objective.offset_top = 14; lbl_objective.offset_bottom = 44
	lbl_objective.size = Vector2(640, 30)
	lbl_objective.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	# Notifikasi pill kecil + subtitle radio
	lbl_notify = _label("", hud_ui, 16, COL_ACCENT)
	lbl_notify.set_anchors_preset(Control.PRESET_CENTER_TOP)
	lbl_notify.offset_left = -320; lbl_notify.offset_right = 320; lbl_notify.offset_top = 48; lbl_notify.offset_bottom = 76
	lbl_notify.size = Vector2(640, 28)
	lbl_notify.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_radio = _label("", hud_ui, 15, Color(0.85, 0.95, 1.0))
	lbl_radio.set_anchors_preset(Control.PRESET_CENTER_BOTTOM)
	lbl_radio.offset_left = -340; lbl_radio.offset_right = 340; lbl_radio.offset_top = -128; lbl_radio.offset_bottom = -100
	lbl_radio.size = Vector2(680, 28)
	lbl_radio.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	# Minimap chart kecil kanan atas, ketuk = chart penuh
	chart_mini = ChartControl.new()
	chart_mini.set_anchors_preset(Control.PRESET_TOP_RIGHT)
	chart_mini.position = Vector2(-196, 14)
	chart_mini.size = Vector2(182, 150)
	chart_mini.show_labels = false
	hud_ui.add_child(chart_mini)
	var chart_btn := Button.new()
	chart_btn.set_anchors_preset(Control.PRESET_TOP_RIGHT)
	chart_btn.position = Vector2(-196, 14)
	chart_btn.size = Vector2(182, 150)
	chart_btn.modulate = Color(1, 1, 1, 0)
	chart_btn.pressed.connect(func(): _set_cam_mode("chart" if cam_mode != "chart" else "orbit"))
	hud_ui.add_child(chart_btn)
	# Kecepatan + kedalaman tengah bawah kecil
	lbl_speed = _label("", hud_ui, 19, COL_TEXT)
	lbl_speed.set_anchors_preset(Control.PRESET_CENTER_BOTTOM)
	lbl_speed.offset_left = -200; lbl_speed.offset_right = 200; lbl_speed.offset_top = -58; lbl_speed.offset_bottom = -26
	lbl_speed.size = Vector2(400, 32)
	lbl_speed.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_rudder = _label("", hud_ui, 14, COL_MUTED)
	lbl_rudder.set_anchors_preset(Control.PRESET_BOTTOM_LEFT)
	lbl_rudder.position = Vector2(24, -44)
	# Kemudi roda putar kiri bawah
	wheel = WheelControl.new()
	wheel.set_anchors_preset(Control.PRESET_BOTTOM_LEFT)
	wheel.position = Vector2(18, -228)
	wheel.size = Vector2(196, 196)
	wheel.wheel_changed.connect(func(a: float): sim.set_wheel(a))
	hud_ui.add_child(wheel)
	# Tuas telegraph kanan
	telegraph = TelegraphControl.new()
	telegraph.set_anchors_preset(Control.PRESET_BOTTOM_RIGHT)
	telegraph.position = Vector2(-118, -356)
	telegraph.size = Vector2(104, 330)
	telegraph.throttle_changed.connect(func(v: float):
		sim.throttle = v
		if sim.moored and absf(v) > 0.01:
			_notify("Kapal masih tertambat — lepas tambat dulu (tombol Tambat).")
			sim.throttle = 0.0
			telegraph.set_value(0.0))
	hud_ui.add_child(telegraph)
	# Tombol mode & aksi kanan tengah (kecil, tepi)
	var btns := VBoxContainer.new()
	btns.set_anchors_preset(Control.PRESET_CENTER_RIGHT)
	btns.position = Vector2(-196, -190)
	btns.add_theme_constant_override("separation", 7)
	hud_ui.add_child(btns)
	btn_action = _button("Aksi", btns, Vector2(178, 48), true)
	btn_action.visible = false
	btn_action.pressed.connect(_on_action_pressed)
	btn_mode = _button("Mode: Kemudi", btns, Vector2(178, 42))
	btn_mode.pressed.connect(_toggle_control_mode)
	btn_mooring = _button("Lepas Tambat", btns, Vector2(178, 42))
	btn_mooring.pressed.connect(_toggle_mooring)
	_button("Kamera", btns, Vector2(178, 42)).pressed.connect(_cycle_camera)
	_button("Klakson", btns, Vector2(178, 42)).pressed.connect(func(): AudioMan.horn(sim.spec["class"]))
	_button("Jeda / Menu", btns, Vector2(178, 42)).pressed.connect(_show_pause)
	# Joystick karakter kiri (hanya mode karakter)
	joy_base = Control.new()
	joy_base.set_anchors_preset(Control.PRESET_BOTTOM_LEFT)
	joy_base.position = Vector2(34, -212)
	joy_base.size = Vector2(164, 164)
	joy_base.visible = false
	joy_base.mouse_filter = Control.MOUSE_FILTER_STOP
	joy_base.gui_input.connect(_on_joy_input)
	hud_ui.add_child(joy_base)
	var joy_bg := Panel.new()
	joy_bg.set_anchors_preset(Control.PRESET_FULL_RECT)
	joy_bg.add_theme_stylebox_override("panel", _style(Color(0.05, 0.1, 0.15, 0.55),
		Color(1, 1, 1, 0.25), 82))
	joy_bg.mouse_filter = Control.MOUSE_FILTER_IGNORE
	joy_base.add_child(joy_bg)
	joy_knob = Panel.new()
	joy_knob.size = Vector2(58, 58)
	joy_knob.position = Vector2(53, 53)
	joy_knob.add_theme_stylebox_override("panel", _style(Color(0.9, 0.92, 0.95, 0.85),
		Color.TRANSPARENT, 29))
	joy_knob.mouse_filter = Control.MOUSE_FILTER_IGNORE
	joy_base.add_child(joy_knob)

func _on_joy_input(event: InputEvent) -> void:
	var center := joy_base.size * 0.5
	if event is InputEventScreenTouch or event is InputEventMouseButton:
		var pressed: bool = event.pressed
		if not pressed:
			joy_vector = Vector2.ZERO
			joy_knob.position = center - joy_knob.size * 0.5
		else:
			_joy_update(event.position, center)
	elif event is InputEventScreenDrag or event is InputEventMouseMotion:
		if joy_vector != Vector2.ZERO or event is InputEventScreenDrag:
			_joy_update(event.position, center)

func _joy_update(pos: Vector2, center: Vector2) -> void:
	var d := pos - center
	var max_r := 58.0
	if d.length() > max_r:
		d = d.normalized() * max_r
	joy_vector = d / max_r
	joy_knob.position = center + d - joy_knob.size * 0.5

func _build_panel() -> void:
	panel_box = PanelContainer.new()
	panel_box.set_anchors_preset(Control.PRESET_CENTER)
	panel_box.position = Vector2(-330, -270)
	panel_box.size = Vector2(660, 540)
	panel_box.add_theme_stylebox_override("panel", _style(Color(0.05, 0.1, 0.16, 0.97),
		Color(1, 1, 1, 0.16), 18))
	panel_box.visible = false
	ui.add_child(panel_box)
	var v := VBoxContainer.new()
	v.add_theme_constant_override("separation", 10)
	panel_box.add_child(v)
	panel_text = RichTextLabel.new()
	panel_text.bbcode_enabled = true
	panel_text.fit_content = false
	panel_text.custom_minimum_size = Vector2(620, 440)
	panel_text.add_theme_font_size_override("normal_font_size", 16)
	panel_text.add_theme_color_override("default_color", COL_TEXT)
	v.add_child(panel_text)
	var srow := HBoxContainer.new()
	srow.add_theme_constant_override("separation", 8)
	v.add_child(srow)
	_button("Volume Musik", srow, Vector2(150, 42)).pressed.connect(func():
		settings.music = fmod(float(settings.music) + 0.25, 1.25)
		AudioMan._apply_volumes(); _save(); _show_settings())
	_button("Volume Efek", srow, Vector2(150, 42)).pressed.connect(func():
		settings.sfx = fmod(float(settings.sfx) + 0.25, 1.25)
		AudioMan._apply_volumes(); _save(); _show_settings())
	_button("Kualitas", srow, Vector2(130, 42)).pressed.connect(func():
		settings.quality = (int(settings.quality) + 1) % 3
		_apply_quality(); _save(); _show_settings())
	_button("Sensitivitas", srow, Vector2(150, 42)).pressed.connect(func():
		settings.sensitivity = 0.6 if float(settings.sensitivity) >= 1.4 else float(settings.sensitivity) + 0.4
		_save(); _show_settings())
	_button("Tutup", v, Vector2(160, 46), true).pressed.connect(func():
		panel_box.visible = false
		if state == "paused":
			state = "sailing")

func _show_panel(text: String) -> void:
	panel_text.text = text
	panel_box.visible = true

func _show_credits() -> void:
	_show_panel("[font_size=24][b]Kredit Aset[/b][/font_size]\n\n" +
		"Storm Passage v2 dibangun dari aset asli berlisensi bebas:\n\n" +
		"• [b]Kenney[/b] (kenney.nl) — Watercraft, Pirate, City, Car, Nature, Furniture, Mini Characters, audio UI — CC0 1.0\n" +
		"• [b]Poly Haven[/b] (polyhaven.com) — props fotorealistik, tekstur PBR, HDRI langit, kapal pinnace & Dutch ship — CC0 1.0\n" +
		"• [b]ambientCG[/b] (ambientcg.com) — tekstur PBR baja/beton/aspal — CC0 1.0\n" +
		"• [b]OpenGameArt[/b] — ombak pantai, hujan loopable, burung ambience — CC0\n" +
		"• [b]Wikimedia Commons[/b] — klakson kapal, foghorn, camar, hujan-guntur — CC0 / domain publik\n\n" +
		"[b]Wajib atribusi (CC BY 4.0):[/b] suara mesin kapal icebreaker, mesin diesel Andoria, dan sirene kapal oleh " +
		"[b]Work With Sounds / Torsten Nilsson[/b] via Wikimedia Commons, lisensi CC BY 4.0 " +
		"(creativecommons.org/licenses/by/4.0).\n\n" +
		"Mesin: Godot 4.5.2 (MIT). Tidak ada aset buatan AI/kode untuk kapal, karakter, dan props.")

func _show_tutorial() -> void:
	_show_panel("[font_size=24][b]Tutorial Kemudi[/b][/font_size]\n\n" +
		"[b]Kemudi roda putar[/b] (kiri bawah): seret jari mengelilingi pusat roda, seperti memutar kemudi kapal asli. " +
		"Batas ±2,5 putaran. Ketuk hub tengah (0°) untuk meluruskan. Kapal besar berbelok lambat — " +
		"putar kemudi lawan untuk menghentikan belokan, jangan menunggu heading pas.\n\n" +
		"[b]Tuas telegraph[/b] (kanan): seret tuas ke tingkat yang diinginkan, tuas menetap. " +
		"Mundur jauh lebih lemah daripada maju. Lepas tambat dulu sebelum memberi gas.\n\n" +
		"[b]Sandar:[/b] dekati dermaga di bawah 2 kn, sejajarkan lambung, lalu tombol Tambat. " +
		"Tabrakan keras merusak lambung. Air dangkal membuat kapal kandas — perhatikan kedalaman di bawah lunas.\n\n" +
		"[b]Mode Karakter:[/b] kapten berjalan di dek/dermaga dengan joystick kiri. " +
		"Mode Kemudi untuk mengemudikan kapal. Tombol Kamera: orbit → buritan → kabin (FOV 52°) → dek → chart.\n\n" +
		"[b]Navigasi:[/b] ikuti alur pelampung merah-hijau, chart kanan atas, kompas, dan radio. " +
		"Perhatikan prakiraan cuaca sebelum berangkat jauh.")

func _show_settings() -> void:
	_show_panel("[font_size=24][b]Pengaturan[/b][/font_size]\n\n" +
		"Volume musik: %d%%\nVolume efek: %d%%\nVolume radio: %d%%\n" % [
			int(settings.music * 100), int(settings.sfx * 100), int(settings.radio * 100)] +
		"Kualitas grafis: %s (adaptif)\nSensitivitas kemudi: %.1f\nGetaran: %s\nSubtitle radio: %s\n\n" % [
			["Hemat baterai", "Seimbang", "Tinggi"][int(settings.quality)],
			float(settings.sensitivity),
			"Aktif" if settings.vibration else "Mati",
			"Aktif" if settings.subtitles else "Mati"] +
		"Tombol di bawah panel mengubah pengaturan. Tersimpan otomatis.")

func _apply_quality() -> void:
	# Kualitas adaptif: skala resolusi + bayangan + MSAA
	var q := int(settings.quality)
	get_viewport().scaling_3d_scale = [0.65, 0.85, 1.0][q]
	sun.shadow_enabled = q > 0
	get_viewport().msaa_3d = [Viewport.MSAA_DISABLED, Viewport.MSAA_2X, Viewport.MSAA_4X][q]

func _show_pause() -> void:
	if state != "sailing":
		return
	state = "paused"
	_show_panel("[font_size=24][b]Jeda[/b][/font_size]\n\n" +
		"Kapal: %s · Koin: %s · Reputasi: %d\n" % [sim.spec.name, _format_coins(coins), reputation] +
		"Bahan bakar: %d%% · Kerusakan lambung: %d%%\n\n" % [int(sim.fuel), int(sim.damage)] +
		"Volume musik %d%% · efek %d%% · radio %d%%\n" % [
			int(settings.music * 100), int(settings.sfx * 100), int(settings.radio * 100)] +
		"Kualitas: %s · Sensitivitas: %.1f · Getaran: %s\n\n" % [
			["Hemat baterai", "Seimbang", "Tinggi"][int(settings.quality)],
			float(settings.sensitivity), "Aktif" if settings.vibration else "Mati"] +
		"Tutup panel untuk melanjutkan. Progres misi tersimpan di checkpoint pelabuhan.\n" +
		"[i]Tombol kembali Android / Esc membuka menu ini.[/i]")

# ================= alur permainan =================
func _enter_lobby() -> void:
	state = "lobby"
	lobby_ui.visible = true
	hud_ui.visible = false
	bridge_root.visible = false
	hour = 9.5
	weather = "cerah"
	wind_kn = 8.0
	_update_sky(true)
	AudioMan.menu_music(true)
	_refresh_lobby()

func _on_sail_pressed() -> void:
	if not owned.has(selected_ship) and not free_roam:
		_notify_lobby("Kapal belum dimiliki — beli dulu atau aktifkan Berlayar Bebas.")
		return
	mission = {}
	for m in SPData.MISSIONS:
		if m.id == selected_mission:
			mission = m
	if mission.is_empty():
		mission = SPData.MISSIONS[0]
	if not mission.classes.is_empty() and not (sim.spec["class"] in mission.classes):
		_notify_lobby("Misi ini perlu kapal: " + ", ".join(mission.classes))
		return
	state = "sailing"
	lobby_ui.visible = false
	hud_ui.visible = true
	AudioMan.menu_music(false)
	AudioMan.confirm()
	_spawn_at_port(mission.from)
	sim.fuel = 100.0
	sim.damage = 0.0
	mission_stage = 0
	mission_time = 0.0
	mission_limit = SPData.mission_time_limit_s(mission, float(sim.spec.cruise))
	cargo_loaded = false
	fish_timer = 0.0
	tow_attached = false
	control_mode = "helm"
	cam_mode = "orbit"
	_update_mode_ui()
	_radio("Syahbandar: %s, selamat berlayar. %s" % [sim.spec.name, mission.brief])
	_update_objective()
	_save()

func _notify_lobby(text: String) -> void:
	lobby_ship_label.text = text
	AudioMan.back()

func _radio(text: String) -> void:
	if settings.subtitles:
		lbl_radio.text = "📻 " + text
		radio_until = elapsed + 7.0
	AudioMan.radio_blip()

func _notify(text: String) -> void:
	lbl_notify.text = text
	notify_until = elapsed + 4.5

func _ship_pos2() -> Vector2:
	return Vector2(ship_root.position.x, ship_root.position.z)

func _dist_to(p: Vector2) -> float:
	return _ship_pos2().distance_to(p)

func _update_objective() -> void:
	mission_action = ""
	btn_action.visible = false
	if mission.is_empty() or mission.type == "free":
		lbl_objective.text = "Berlayar bebas — jelajahi Kepulauan Arus"
		mission_target = Vector2.INF
		return
	var from_port: Vector2 = SPData.island(mission.from).port
	var to_port: Vector2 = SPData.island(mission.to).port
	match mission.type:
		"cargo", "container", "ferry":
			if mission_stage == 0:
				mission_target = from_port
				lbl_objective.text = "Muat di %s — sandar lalu tekan %s" % [
					SPData.island(mission.from).name,
					{"cargo": "Muat Kargo", "container": "Muat Kontainer", "ferry": "Naikkan Penumpang"}[mission.type]]
				if sim.moored:
					mission_action = "load"
					btn_action.text = {"cargo": "Muat Kargo", "container": "Muat Kontainer",
						"ferry": "Naikkan Penumpang"}[mission.type]
					btn_action.visible = true
			elif mission_stage == 1:
				mission_target = to_port
				lbl_objective.text = "Berlayar ke %s" % SPData.island(mission.to).name
				if sim.moored and _dist_to(to_port) < 420.0:
					mission_action = "unload"
					btn_action.text = "Bongkar / Turunkan"
					btn_action.visible = true
		"rescue":
			if mission_stage == 0:
				mission_target = SPData.island("karang").pos + Vector2(950, 500)
				lbl_objective.text = "Cari sekoci mayday di Selat Karang"
				if _dist_to(mission_target) < 130.0 and absf(sim.speed_kn) < 3.0:
					mission_action = "rescue"
					btn_action.text = "Angkat Penyintas"
					btn_action.visible = true
			else:
				mission_target = to_port
				lbl_objective.text = "Antar penyintas ke %s" % SPData.island(mission.to).name
				if sim.moored and _dist_to(to_port) < 420.0:
					mission_action = "unload"
					btn_action.text = "Serahkan Penyintas"
					btn_action.visible = true
		"fish":
			if mission_stage == 0:
				mission_target = SPData.island("karang").pos + Vector2(-1150, -850)
				lbl_objective.text = "Menuju zona ikan (sonar) di barat Karang"
				if _dist_to(mission_target) < 320.0:
					mission_action = "net"
					btn_action.text = "Turunkan Jaring"
					btn_action.visible = true
			elif mission_stage == 1:
				mission_target = Vector2.INF
				lbl_objective.text = "Tarik jaring perlahan 3–5 kn (%d%%)" % int(fish_timer / 45.0 * 100.0)
			else:
				mission_target = to_port
				lbl_objective.text = "Jual ikan di pasar %s" % SPData.island(mission.to).name
				if sim.moored and _dist_to(to_port) < 420.0:
					mission_action = "unload"
					btn_action.text = "Jual Ikan"
					btn_action.visible = true
		"tow":
			if mission_stage == 0:
				mission_target = _tow_start_pos()
				lbl_objective.text = "Dekati kapal mogok, pasang tali tunda"
				if _dist_to(mission_target) < float(sim.spec.length) + 90.0 and absf(sim.speed_kn) < 3.5:
					mission_action = "attach"
					btn_action.text = "Pasang Tali Tunda"
					btn_action.visible = true
			else:
				mission_target = to_port
				lbl_objective.text = "Tunda perlahan ke %s (maks 5 kn)" % SPData.island(mission.to).name
				if _dist_to(to_port) < 300.0 and absf(sim.speed_kn) < 2.5:
					mission_action = "unload"
					btn_action.text = "Selesaikan Penundaan"
					btn_action.visible = true
		"inspect":
			if mission_stage == 0:
				mission_target = Vector2(1350, -1250)
				lbl_objective.text = "Kejar & rapatkan lambung ke kapal mencurigakan"
				if _dist_to(mission_target) < 150.0 and absf(sim.speed_kn) < 6.0:
					mission_action = "inspect"
					btn_action.text = "Periksa Dokumen"
					btn_action.visible = true
			else:
				mission_target = to_port
				lbl_objective.text = "Lapor ke %s" % SPData.island(mission.to).name
				if sim.moored and _dist_to(to_port) < 420.0:
					mission_action = "unload"
					btn_action.text = "Serahkan Laporan"
					btn_action.visible = true
		"survey":
			if mission_stage == 0:
				mission_target = SPData.island("vulkan").pos + Vector2(-1050, 250)
				lbl_objective.text = "Jalankan pola sonar — lewati titik survei"
				if _dist_to(mission_target) < 260.0 and absf(sim.speed_kn) < 5.0:
					mission_action = "survey"
					btn_action.text = "Turunkan ROV & Sampel"
					btn_action.visible = true
			else:
				mission_target = to_port
				lbl_objective.text = "Kembali ke %s" % SPData.island(mission.to).name
				if sim.moored and _dist_to(to_port) < 420.0:
					mission_action = "unload"
					btn_action.text = "Serahkan Data"
					btn_action.visible = true
		"photo":
			if mission_stage == 0:
				mission_target = Vector2(whale.position.x, whale.position.z)
				lbl_objective.text = "Dekati paus perlahan (<6 kn, jaga jarak)"
				var d := _dist_to(mission_target)
				if d > 90.0 and d < 320.0 and absf(sim.speed_kn) < 6.0:
					mission_action = "photo"
					btn_action.text = "Foto Paus"
					btn_action.visible = true
			else:
				mission_target = to_port
				lbl_objective.text = "Pulang ke %s sebelum gelap" % SPData.island(mission.to).name
				if sim.moored and _dist_to(to_port) < 420.0:
					mission_action = "unload"
					btn_action.text = "Turunkan Tamu"
					btn_action.visible = true

func _tow_start_pos() -> Vector2:
	if mission.id == "salvage":
		return SPData.island("suar").pos + Vector2(1050, 650)
	return SPData.island("besi").port + Vector2(-520, -620)

func _on_action_pressed() -> void:
	match mission_action:
		"load":
			cargo_loaded = true
			mission_stage = 1
			_radio("Dermaga: muatan terikat rapi. Lepas tambat bila siap, Kapten.")
			AudioMan.confirm()
		"rescue":
			mission_stage = 1
			_radio("Penyintas: terima kasih! Kami kedinginan tapi selamat.")
			AudioMan.confirm()
		"net":
			mission_stage = 1
			fish_timer = 0.0
			_notify("Jaring turun — jaga kecepatan 3–5 kn.")
		"attach":
			tow_attached = true
			mission_stage = 1
			_ensure_tow_target()
			_radio("Kapal mogok: tali terpasang. Tarik perlahan, jangan sentak.")
		"inspect":
			mission_stage = 1
			_radio("Patroli: dokumen tidak cocok, muatan disita. Antar laporan ke Sembilan.")
			AudioMan.confirm()
		"survey":
			mission_stage = 1
			_radio("Tim riset: sampel ROV terangkat. Data sonar lengkap.")
		"photo":
			mission_stage = 1
			_radio("Tamu: foto pausnya luar biasa, Kapten!")
			AudioMan.confirm()
		"unload":
			_complete_mission()
			return
	_update_objective()

func _ensure_tow_target() -> void:
	if tow_target:
		tow_target.queue_free()
	var spec := SPData.ship("feeder" if mission.id == "tunda" else "rezeki")
	tow_target = _make_ship_visual(spec, false)
	add_child(tow_target)
	var p := _tow_start_pos()
	tow_target.position = Vector3(p.x, 0, p.y)
	tow_target.rotation.y = deg_to_rad(35.0)

func _complete_mission() -> void:
	var pay := SPData.mission_pay(mission)
	var dist := SPData.route_distance_m(mission.from, mission.to)
	var fuel := 0 if free_roam else SPData.fuel_cost(sim.spec, dist)
	var repair := 0 if free_roam else int(sim.damage * 14.0)
	var time_bonus := 0
	if mission_time < mission_limit * 0.55:
		time_bonus = int(pay * 0.25)
	var net := pay + time_bonus - fuel - repair
	if not free_roam:
		coins = maxi(0, coins + net)
	reputation += 3 if sim.damage < 15.0 else 1
	_save()
	_show_panel("[font_size=24][b]Misi Selesai: %s[/b][/font_size]\n\n" % mission.name +
		"Bayaran: %s koin\nBonus waktu: %s\nBahan bakar: −%s\nPerbaikan: −%s\n" % [
			_format_coins(pay), _format_coins(time_bonus), _format_coins(fuel), _format_coins(repair)] +
		"[b]Bersih: %s koin[/b]\nSaldo: %s koin · Reputasi: %d\n\n" % [
			_format_coins(net), _format_coins(coins), reputation] +
		"Kerusakan lambung %d%% · Waktu %d menit (batas longgar %d menit).\n" % [
			int(sim.damage), int(mission_time / 60.0), int(mission_limit / 60.0)] +
		"Tutup panel untuk kembali ke lobi pelabuhan.")
	AudioMan.confirm()
	state = "lobby"
	hud_ui.visible = false
	lobby_ui.visible = true
	bridge_root.visible = false
	_spawn_at_port("tanjung")
	AudioMan.menu_music(true)
	_refresh_lobby()

func _toggle_mooring() -> void:
	if sim.moored:
		sim.moored = false
		btn_mooring.text = "Tambat / Jangkar"
		_notify("Tali tambat dilepas. Beri gas perlahan.")
		AudioMan.click()
	else:
		if absf(sim.speed_kn) > 2.5:
			_notify("Terlalu cepat untuk tambat — turunkan di bawah 2,5 kn.")
			return
		sim.moored = true
		sim.throttle = 0.0
		telegraph.set_value(0.0)
		btn_mooring.text = "Lepas Tambat"
		_notify("Kapal tertambat. Kru mengikat tali ke bollard.")
		AudioMan.confirm()
		_save() # checkpoint pelabuhan
	_update_objective()

func _toggle_control_mode() -> void:
	control_mode = "character" if control_mode == "helm" else "helm"
	if control_mode == "character":
		cam_mode = "deck"
	else:
		cam_mode = "orbit"
	_update_mode_ui()
	_notify("Mode Karakter — kapten berjalan di dek/dermaga." if control_mode == "character"
		else "Mode Kemudi — roda kemudi & telegraph aktif.")

func _update_mode_ui() -> void:
	var helm := control_mode == "helm"
	wheel.visible = helm
	telegraph.visible = helm
	joy_base.visible = not helm
	btn_mode.text = "Mode: Kemudi" if helm else "Mode: Karakter"

func _cycle_camera() -> void:
	var modes := ["orbit", "stern", "cabin", "deck", "chart"]
	var i := modes.find(cam_mode)
	_set_cam_mode(modes[(i + 1) % modes.size()])

func _set_cam_mode(m: String) -> void:
	cam_mode = m
	bridge_root.visible = m == "cabin"
	if ship_model:
		ship_model.visible = m != "cabin"
	camera.fov = 52.0 if m == "cabin" else 58.0
	_notify({"orbit": "Kamera orbit", "stern": "Kamera buritan",
		"cabin": "POV kabin — bridge %s" % sim.spec["class"],
		"deck": "Kamera dek / karakter", "chart": "Chart nautika penuh"}[m])

func _unhandled_input(event: InputEvent) -> void:
	if event.is_action_pressed("ui_cancel"):
		if state == "sailing":
			_show_pause()
		elif panel_box.visible:
			panel_box.visible = false
	if state != "sailing":
		return
	if event is InputEventKey and event.pressed:
		match event.keycode:
			KEY_C: _cycle_camera()
			KEY_TAB: _toggle_control_mode()
			KEY_H: AudioMan.horn(sim.spec["class"])
			KEY_SPACE: _toggle_mooring()
			KEY_1: time_scale = 1.0; _notify("Waktu ×1")
			KEY_2: time_scale = 2.0; _notify("Waktu ×2 (laut terbuka)")
			KEY_4: time_scale = 4.0; _notify("Waktu ×4 (laut terbuka)")

# ================= loop utama =================
func _process(delta: float) -> void:
	elapsed += delta
	var dt := delta * (time_scale if state == "sailing" else 1.0)
	# Waktu & cuaca berubah perlahan
	if state == "sailing":
		hour = fmod(hour + dt / 60.0, 24.0) # 1 jam game = 1 menit nyata
		_update_weather(dt)
	_update_sky()
	_update_ambient_animation(dt)
	if state == "lobby":
		_update_lobby_camera(delta)
		return
	if state != "sailing":
		return
	mission_time += dt
	_update_ship(dt)
	_update_character(dt)
	_update_camera(delta)
	_update_hud()
	AudioMan.update_ship(sim, weather, control_mode == "helm")
	if elapsed > notify_until:
		lbl_notify.text = ""
	if elapsed > radio_until:
		lbl_radio.text = ""

func _update_weather(dt: float) -> void:
	# Cuaca bergeser mengikuti prakiraan tiap ~2 menit game
	if rng.randf() < dt / 150.0:
		var next: String = forecast[1].weather if forecast.size() > 1 else "cerah"
		if next != weather:
			weather = next
			wind_kn = float(forecast[1].wind)
			_radio("BMKG maritim: cuaca berubah — %s, angin %d kn dari barat laut." % [weather, int(wind_kn)])
			_make_forecast()
	# Percepat waktu mati otomatis dekat pelabuhan/trafik
	if time_scale > 1.0:
		for isl in SPData.ISLANDS:
			if _dist_to(isl.port) < 700.0:
				time_scale = 1.0
				_notify("Percepatan waktu mati — mendekati pelabuhan.")

func _update_ship(dt: float) -> void:
	# Kemudi kembali perlahan bila tidak disentuh & kapal bergerak
	if control_mode == "helm" and not wheel._dragging and absf(sim.speed_kn) > 1.0:
		sim.center_wheel(dt * 0.35)
		wheel.set_angle(sim.wheel_angle)
	var before := _ship_pos2()
	var move := sim.step(dt, wind_kn, wind_from, Vector2(0.12, 0.05))
	var new_pos := before + move
	# Kandas & tabrakan pulau: draft vs kedalaman
	var depth := water_depth(new_pos)
	var draft := float(sim.spec.draft)
	if depth < draft and absf(sim.speed_kn) > 0.2:
		var impact := absf(sim.speed_kn)
		sim.speed_kn = 0.0
		sim.throttle = 0.0
		telegraph.set_value(0.0)
		if impact > 3.0:
			sim.damage = minf(100.0, sim.damage + impact * 2.2)
			_notify("KANDAS! Lambung rusak %d%%. Mundur perlahan untuk lepas." % int(sim.damage))
			AudioMan.impact(true)
			if settings.vibration:
				Input.vibrate_handheld(220)
		else:
			_notify("Air terlalu dangkal untuk draft %.1f m — kandas." % draft)
		new_pos = before
	# Tabrakan kapal AI (pantulan + kerusakan sebanding kecepatan)
	for ai in ai_ships:
		var ap := Vector2(ai.node.position.x, ai.node.position.z)
		var min_d := (float(sim.spec.length) + float(ai.spec.length)) * 0.34
		if new_pos.distance_to(ap) < min_d and absf(sim.speed_kn) > 1.0:
			sim.damage = minf(100.0, sim.damage + absf(sim.speed_kn) * 1.6)
			sim.speed_kn *= -0.18
			_notify("Tabrakan dengan %s! Kerusakan %d%%." % [ai.spec.name, int(sim.damage)])
			AudioMan.impact(false)
			if settings.vibration:
				Input.vibrate_handheld(180)
			new_pos = before
	ship_root.position.x = new_pos.x
	ship_root.position.z = new_pos.y
	# Apung: pitch/roll ombak beda per ukuran + heel belok + draft muatan
	var amp: float = {"cerah": 0.35, "berawan": 0.5, "angin": 0.9, "hujan": 0.7,
		"kabut": 0.3, "badai": 1.8}[weather]
	var size_factor := clampf(26.0 / float(sim.spec.length), 0.12, 1.0)
	var bob := sin(elapsed * 0.9 + new_pos.x * 0.02) * amp * size_factor
	var cargo_sink := 0.35 if cargo_loaded else 0.0
	ship_root.position.y = bob - cargo_sink
	ship_root.rotation.y = deg_to_rad(-sim.heading_deg)
	ship_root.rotation.z = deg_to_rad(sim.heel_deg +
		sin(elapsed * 0.7 + new_pos.y * 0.015) * amp * 2.4 * size_factor)
	ship_root.rotation.x = deg_to_rad(sin(elapsed * 0.55) * amp * 1.5 * size_factor)
	# Bahan bakar
	if not free_roam and not sim.moored:
		sim.fuel = maxf(0.0, sim.fuel - dt * absf(sim.throttle) *
			(0.004 + float(sim.spec.length) * 0.00006) * 10.0)
		if sim.fuel <= 0.0 and sim.throttle > 0.0:
			sim.throttle = 0.0
			telegraph.set_value(0.0)
			_notify("Bahan bakar habis! Tambat di pelabuhan terdekat / mode bebas gratis.")
	# Efek visual kapal
	if radar_bar:
		radar_bar.rotation.y += dt * 1.9
	if propeller:
		propeller.rotation.z += dt * sim.throttle * 14.0
	if helm_wheel_3d:
		helm_wheel_3d.rotation.z = -sim.wheel_angle
	if flag_mesh:
		flag_mesh.rotation.y = sin(elapsed * 2.6) * 0.32 + deg_to_rad(wind_from - sim.heading_deg) * 0.3
		flag_mesh.scale.x = 1.0 + sin(elapsed * 5.1) * 0.06
	var spd := absf(sim.speed_kn)
	wake_particles.emitting = spd > 1.2
	wake_particles.amount_ratio = clampf(spd / float(sim.spec.kn), 0.08, 1.0)
	spray_particles.emitting = spd > float(sim.spec.kn) * 0.45 or weather == "badai"
	smoke_particles.emitting = absf(sim.throttle) > 0.04
	smoke_particles.amount_ratio = clampf(absf(sim.throttle), 0.1, 1.0)
	# Tunda: target mengikuti di belakang, tali putus bila terlalu cepat
	if tow_attached and tow_target:
		if spd > 6.5:
			tow_attached = false
			mission_stage = 0
			_notify("Tali tunda PUTUS — terlalu cepat! Pasang lagi perlahan.")
			AudioMan.impact(true)
			_update_objective()
		else:
			var back := Vector2(sin(deg_to_rad(sim.heading_deg)), -cos(deg_to_rad(sim.heading_deg)))
			var want: Vector2 = new_pos - back * (float(sim.spec.length) * 0.62 + 46.0)
			var cur := Vector2(tow_target.position.x, tow_target.position.z)
			var np := cur.lerp(want, clampf(dt * 0.55, 0.0, 1.0))
			tow_target.position = Vector3(np.x, sin(elapsed * 0.8) * 0.3, np.y)
			tow_target.rotation.y = lerp_angle(tow_target.rotation.y,
				deg_to_rad(-sim.heading_deg), dt * 0.5)
	# Misi ikan: timer trawl
	if mission.type == "fish" and mission_stage == 1:
		if spd >= 2.5 and spd <= 6.0:
			fish_timer += dt
			if fish_timer >= 45.0:
				mission_stage = 2
				_radio("ABK: jaring penuh! Hasil bagus, Kapten. Jual sebelum basi.")
				AudioMan.confirm()
		elif spd > 7.0:
			_notify("Terlalu cepat — jaring robek. Jaga 3–5 kn.")
		_update_objective()
	# Peringatan dangkal
	if depth < draft + 2.5 and spd > 2.0 and int(elapsed * 2.0) % 6 == 0:
		_notify("Peringatan: air dangkal %.1f m di bawah lunas!" % maxf(depth - draft, 0.0))
	# Objektif diperbarui berkala (jarak berubah)
	if int(elapsed * 2.0) != int((elapsed - dt) * 2.0):
		_update_objective()

func _update_character(dt: float) -> void:
	if control_mode != "character":
		_play_anim(captain_anim, "idle")
		return
	var input := joy_vector
	if Input.is_key_pressed(KEY_W): input.y -= 1.0
	if Input.is_key_pressed(KEY_S): input.y += 1.0
	if Input.is_key_pressed(KEY_A): input.x -= 1.0
	if Input.is_key_pressed(KEY_D): input.x += 1.0
	var running := Input.is_key_pressed(KEY_SHIFT) or input.length() > 0.92
	var speed := 6.4 if running else 3.1
	captain_speed = input.length() * speed
	if input.length() > 0.12:
		# Gerak relatif kamera, di bidang dek kapal
		var cam_yaw := camera.rotation.y
		var move := Vector3(input.x, 0, input.y).rotated(Vector3.UP, cam_yaw)
		var local_move := move.rotated(Vector3.UP, -ship_root.rotation.y)
		captain_local += local_move * speed * dt
		var half_l := float(sim.spec.length) * 0.46
		var half_b := float(sim.spec.beam) * 0.44
		captain_local.x = clampf(captain_local.x, -half_b, half_b)
		captain_local.z = clampf(captain_local.z, -half_l, half_l)
		captain_local.y = float(captain.get_meta("walk_y", deck_height))
		captain_yaw = atan2(move.x, move.z)
		_play_anim(captain_anim, "sprint" if running else "walk")
	else:
		_play_anim(captain_anim, "idle")
	captain.position = captain_local
	captain.rotation.y = captain_yaw - ship_root.rotation.y + PI

func _update_camera(delta: float) -> void:
	var ship_pos := ship_root.position
	var length := float(sim.spec.length)
	match cam_mode:
		"orbit":
			var t := elapsed * 0.05
			var dist := clampf(length * 1.55, 42.0, 330.0)
			var want := ship_pos + Vector3(sin(t) * dist * 0.72,
				clampf(length * 0.42, 16.0, 78.0), cos(t) * dist * 0.72)
			camera.position = camera.position.lerp(want, clampf(delta * 2.2, 0, 1))
			camera.look_at(ship_pos + Vector3(0, deck_height + 2.0, 0), Vector3.UP)
		"stern":
			var back := Vector3(sin(deg_to_rad(sim.heading_deg)), 0,
				-cos(deg_to_rad(sim.heading_deg))) * -1.0
			var want := ship_pos + back * clampf(length * 1.25, 36.0, 260.0) + Vector3(0, clampf(length * 0.34, 13.0, 62.0), 0)
			camera.position = camera.position.lerp(want, clampf(delta * 3.0, 0, 1))
			camera.look_at(ship_pos + Vector3(0, deck_height + 2.0, 0), Vector3.UP)
		"cabin":
			# POV kabin pertama FOV 52°, di belakang roda kemudi
			var local := bridge_pos + Vector3(0, 0.55, bridge_depth * 0.30)
			camera.position = ship_root.to_global(local)
			var fwd := -ship_root.global_transform.basis.z
			camera.look_at(camera.position + fwd * 120.0 + Vector3(0, -2.5, 0), Vector3.UP)
		"deck":
			var cap_world := ship_root.to_global(captain_local + Vector3(0, 1.6, 0))
			var orbit_r := clampf(length * 0.24, 9.0, 22.0)
			var want := ship_root.to_global(captain_local +
				Vector3(orbit_r * 0.8, 7.0, orbit_r * 0.95))
			camera.position = camera.position.lerp(want, clampf(delta * 3.2, 0, 1))
			camera.look_at(cap_world, Vector3.UP)
		"chart":
			camera.position = ship_pos + Vector3(0, 2600.0, 900.0)
			camera.look_at(ship_pos, Vector3(0, 0, -1))
	sea.position = Vector3(snappedf(ship_pos.x, 100.0), 0, snappedf(ship_pos.z, 100.0))
	rain_particles.position = camera.position + Vector3(0, 26, 0)

func _update_lobby_camera(delta: float) -> void:
	# Hero kapal 3D di dermaga hidup: kamera orbit pelan rendah
	var length := float(sim.spec.length)
	var t := elapsed * 0.07
	var dist := clampf(length * 1.35, 40.0, 300.0)
	var center := ship_root.position + Vector3(0, deck_height + 3.0, 0)
	var want := center + Vector3(sin(t) * dist, clampf(length * 0.3, 12.0, 55.0), cos(t) * dist)
	camera.position = camera.position.lerp(want, clampf(delta * 1.6, 0, 1))
	camera.look_at(center, Vector3.UP)
	sea.position = Vector3(snappedf(ship_root.position.x, 100.0), 0,
		snappedf(ship_root.position.z, 100.0))
	ship_root.position.y = sin(elapsed * 0.8) * 0.22
	if radar_bar:
		radar_bar.rotation.y += delta * 1.9

func _update_hud() -> void:
	var depth := water_depth(_ship_pos2())
	var under := depth - float(sim.spec.draft)
	lbl_speed.text = "%.1f kn   ·   kedalaman %.1f m%s" % [sim.speed_kn, maxf(under, 0.0),
		"  ⚠ DANGKAL" if under < 2.5 else ""]
	lbl_speed.add_theme_color_override("font_color",
		Color(1.0, 0.45, 0.35) if under < 2.5 else COL_TEXT)
	var dirs := ["U", "TL", "T", "TG", "S", "BD", "B", "BL"]
	var dir_name: String = dirs[int(round(sim.heading_deg / 45.0)) % 8]
	lbl_compass.text = "%s %03d°  ·  %02d:%02d  ·  %s · angin %d kn" % [
		dir_name, int(sim.heading_deg), int(hour), int(fmod(hour, 1.0) * 60.0),
		weather.capitalize(), int(wind_kn)]
	lbl_rudder.text = "Rudder %+.0f° · ROT %+.2f°/dtk · BBM %d%% · Lambung %d%%" % [
		sim.rudder_deg, sim.rot_deg_s, int(sim.fuel), 100 - int(sim.damage)]
	if mission_target.is_finite():
		var d_nm := _dist_to(mission_target) / 280.0
		if not lbl_objective.text.contains("nm"):
			lbl_objective.text += "  ·  %.1f nm" % d_nm
	chart_mini.ship_pos = _ship_pos2()
	chart_mini.ship_heading = sim.heading_deg
	chart_mini.target_pos = mission_target
	chart_mini.refresh()
	btn_mooring.text = "Lepas Tambat" if sim.moored else "Tambat / Jangkar"

func _update_ambient_animation(dt: float) -> void:
	# Pelampung bergoyang + lampu berkedip berkarakter
	var night := hour < 6.0 or hour > 18.2
	for b in buoys:
		b.node.position.y = sin(elapsed * 1.1 + b.phase) * 0.35
		b.node.rotation.x = sin(elapsed * 0.9 + b.phase) * 0.09
		b.node.rotation.z = cos(elapsed * 0.8 + b.phase) * 0.09
	for e in nav_lights:
		var lamp: OmniLight3D = e.light
		if e.get("port_lamp", false):
			lamp.light_energy = 1.6 if night else 0.0
		elif e.phase == -2.0:
			lamp.light_energy = 0.9 if night else 0.0
		else:
			var blink := pow(maxf(sin(elapsed * e.speed * TAU * 0.5 + e.phase), 0.0), 6.0)
			lamp.light_energy = blink * (2.2 if night else 0.7)
	if lighthouse_beam:
		lighthouse_beam.light_energy = 3.2 if night else 0.0
		lighthouse_beam.get_parent().rotation.y += dt * 0.35
	for c in cranes:
		c.node.rotation.y = c.base_yaw + sin(elapsed * 0.11 + c.phase) * 0.55
	# NPC pelabuhan jalan bolak-balik dermaga
	for npc in port_npcs:
		var offset: float = sin(elapsed * 0.14 * npc.speed + npc.phase) * npc.range
		var dir := Vector3(cos(npc.yaw_base), 0, -sin(npc.yaw_base))
		npc.node.position = npc.center + dir * offset + Vector3(0, 3.3, 14)
		var facing: float = npc.yaw_base + (PI / 2.0 if cos(elapsed * 0.14 * npc.speed + npc.phase) > 0 else -PI / 2.0)
		npc.node.rotation.y = facing
		_play_anim(npc.anim, "walk")
	# Kru di dek bergeser kecil
	for crew in crew_npcs:
		crew.node.position = crew.base + Vector3(sin(elapsed * 0.23 + crew.phase) * 1.4, 0,
			cos(elapsed * 0.19 + crew.phase) * 1.8)
		_play_anim(crew.anim, "walk" if sin(elapsed * 0.23 + crew.phase) > 0.2 else "idle")
	# Camar melingkar + sayap mengepak
	for g in gulls:
		var a: float = elapsed * g.speed + g.phase
		g.node.position = Vector3(g.center.x + cos(a) * g.radius,
			g.height + sin(elapsed * 0.7 + g.phase) * 3.0,
			g.center.y + sin(a) * g.radius)
		g.node.rotation.y = -a
		for child in g.node.get_children():
			if child.name == "wing":
				child.rotation_degrees.z = signf(child.position.x) * (12.0 + sin(elapsed * 7.0 + g.phase) * 26.0)
	# Paus muncul-tenggelam + bergerak
	whale_t += dt
	var cycle := fmod(whale_t, 26.0)
	whale.position.y = -4.5 + sin(clampf(cycle / 26.0, 0.0, 1.0) * PI) * 5.2
	whale.position.x += dt * 2.2
	whale.rotation.x = sin(cycle * 0.5) * 0.08
	if whale.position.x > 2900.0:
		whale.position.x = 1500.0
	# Trafik AI antar pelabuhan + nelayan melingkar, menghindar pemain
	for ai in ai_ships:
		var node: Node3D = ai.node
		if ai.get("fishing", false):
			ai.angle += dt * 0.016
			var p: Vector2 = ai.center + Vector2(cos(ai.angle), sin(ai.angle)) * ai.radius
			node.position = Vector3(p.x, sin(elapsed * 0.9 + ai.angle) * 0.3, p.y)
			node.rotation.y = -ai.angle
			continue
		ai.wait -= dt
		if ai.wait > 0.0:
			continue
		var target: Vector2 = SPData.island(ai.to).port + Vector2(160, 220)
		var cur := Vector2(node.position.x, node.position.z)
		if cur.distance_to(target) < 260.0:
			var tmp: String = ai.from
			ai.from = ai.to
			ai.to = tmp
			ai.wait = rng.randf_range(14.0, 40.0)
			continue
		var desired := rad_to_deg(atan2(target.x - cur.x, -(target.y - cur.y)))
		if desired < 0: desired += 360.0
		# Menghindar: bila pemain dekat di depan, belok & perlambat
		var to_player := _ship_pos2() - cur if ship_root else Vector2(9999, 9999)
		var speed_factor := 1.0
		if to_player.length() < float(ai.spec.length) * 2.2 + 120.0:
			desired += 32.0
			speed_factor = 0.45
		var diff := wrapf(desired - ai.heading, -180.0, 180.0)
		ai.heading = fmod(ai.heading + clampf(diff, -dt * 2.2, dt * 2.2) + 360.0, 360.0)
		var phys := float(ai.speed_kn) * speed_factor * 0.5144 * SPData.PHYS_SPEED_FACTOR
		var fwd := Vector2(sin(deg_to_rad(ai.heading)), -cos(deg_to_rad(ai.heading)))
		cur += fwd * phys * dt
		node.position = Vector3(cur.x, sin(elapsed * 0.75 + cur.x * 0.01) * 0.3, cur.y)
		node.rotation.y = deg_to_rad(-ai.heading)
		node.rotation.z = deg_to_rad(sin(elapsed * 0.6 + cur.y * 0.01) * 1.4)

# ================= mode screenshot (verifikasi render) =================
func _run_shot(name: String) -> void:
	for s in SPData.FLEET:
		owned[s.id] = true
	# Dipakai tools/screenshot.sh: atur keadaan, render beberapa frame, simpan PNG.
	await get_tree().process_frame
	var out_dir := OS.get_environment("SP_SHOT_DIR")
	if out_dir == "":
		out_dir = "user://shots"
	DirAccess.make_dir_recursive_absolute(out_dir)
	match name:
		"lobby":
			_build_player_ship("nusantara")
			_enter_lobby()
		"fleet":
			# Semua kapal berdampingan di Tanjung Arus (kontras skala)
			state = "shot"
			lobby_ui.visible = false
			hud_ui.visible = false
			var x := -620.0
			for s in SPData.FLEET:
				var node := _make_ship_visual(s, false)
				add_child(node)
				node.position = Vector3(x, 0, 1250)
				node.rotation.y = deg_to_rad(-90)
				x += float(s.length) * 0.62 + 34.0
			ship_root.visible = false
			camera.position = Vector3(-260, 150, 1250 + 560)
			camera.look_at(Vector3(60, 6, 1250), Vector3.UP)
			hour = 10.0; weather = "cerah"; _update_sky(true)
		"storm":
			selected_mission = "mayday"
			_build_player_ship("penyelamat")
			_on_sail_pressed()
			sim.moored = false
			sim.throttle = 0.85
			sim.speed_kn = 30.0
			ship_root.position = Vector3(-1500, 0, -600)
			hour = 21.5; weather = "badai"; wind_kn = 38.0
			_update_sky(true)
			cam_mode = "stern"
		"cabin_big":
			selected_mission = "kontainer"
			_build_player_ship("nusantara")
			_on_sail_pressed()
			_set_cam_mode("cabin")
		"cabin_small":
			_build_player_ship("penolong")
			_on_sail_pressed()
			_set_cam_mode("cabin")
		"deck":
			selected_mission = "feri"
			_build_player_ship("arusraya")
			_on_sail_pressed()
			control_mode = "character"
			cam_mode = "deck"
			_update_mode_ui()
		"port":
			state = "shot"
			lobby_ui.visible = false
			camera.position = Vector3(-420, 190, 1560)
			camera.look_at(Vector3(0, 10, 620), Vector3.UP)
			hour = 16.8; weather = "cerah"; _update_sky(true)
		_:
			# shot=<ship_id> render kapal tunggal di air siang (carousel)
			if SPData.ship(name).id == name:
				state = "shot"
				lobby_ui.visible = false
				hud_ui.visible = false
				_build_player_ship(name)
				ship_root.position = Vector3(0, 0, 1250)
				ship_root.rotation.y = 0.0
				sim.heading_deg = 0
				var length := float(sim.spec.length)
				camera.position = Vector3(length * 0.94, clampf(length * 0.3, 7, 52),
					1250 - length * 0.52)
				camera.look_at(Vector3(0, deck_height + 1.5, 1250), Vector3.UP)
				hour = 10.5; weather = "cerah"; _update_sky(true)
			elif name.begins_with("island_"):
				state = "shot"
				lobby_ui.visible = false
				hud_ui.visible = false
				var isl := SPData.island(name.trim_prefix("island_"))
				camera.position = Vector3(isl.port.x - 330, 150, isl.port.y + 430)
				camera.look_at(Vector3(isl.port.x, 8, isl.port.y - 60), Vector3.UP)
				hour = 10.5; weather = "cerah"; _update_sky(true)
	for i in 12:
		await get_tree().process_frame
		if name in ["storm", "deck", "cabin_big", "cabin_small"]:
			_update_camera(0.016)
		if name == "lobby":
			_update_lobby_camera(0.016)
	await RenderingServer.frame_post_draw
	var img := get_viewport().get_texture().get_image()
	img.save_png(out_dir + "/" + name + ".png")
	print("SHOT_SAVED ", out_dir + "/" + name + ".png")
	get_tree().quit()
