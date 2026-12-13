class_name ShipSim
extends RefCounted
## Fisika kapal murni (tanpa node) agar bisa diuji headless.
## Inersia belok: rudder membangun rate-of-turn bertahap dengan jeda
## sesuai massa/panjang; heading tertinggal; berhenti belok perlu kemudi lawan.
## Kemudi roda putar: wheel_angle radian, batas ±2,5 putaran, rudder proporsional.

const WHEEL_MAX := TAU * 2.5
const RUDDER_MAX_DEG := 35.0

var spec: Dictionary
var heading_deg := 0.0        ## 0 = utara (-Z), searah jarum jam
var speed_kn := 0.0           ## kecepatan tampil (knot), negatif = mundur
var wheel_angle := 0.0        ## radian putaran roda kemudi
var rudder_deg := 0.0         ## -35..35, positif = belok kanan
var rot_deg_s := 0.0          ## rate of turn saat ini
var heel_deg := 0.0
var throttle := 0.0           ## telegraph -0.35..1 (mundur lemah)
var damage := 0.0             ## 0..100
var fuel := 100.0             ## persen
var moored := true
var anchored := false

func _init(ship_spec: Dictionary) -> void:
	spec = ship_spec

func length_m() -> float: return float(spec.length)
func max_kn() -> float: return float(spec.kn)

## Kelas respons: SAR/patroli lincah, kontainer/pesiar sangat lambat.
func turn_agility() -> float:
	var l := length_m()
	if l <= 22.0: return 1.0
	if l <= 45.0: return 0.62
	if l <= 90.0: return 0.38
	return 0.20

func set_wheel(angle: float) -> void:
	wheel_angle = clampf(angle, -WHEEL_MAX, WHEEL_MAX)
	rudder_deg = wheel_angle / WHEEL_MAX * RUDDER_MAX_DEG

func center_wheel(delta: float) -> void:
	# Roda kembali perlahan ke tengah bila dilepas (gaya hidrodinamik rudder).
	set_wheel(move_toward(wheel_angle, 0.0, delta * 1.4))

func step(delta: float, wind_kn := 0.0, wind_from_deg := 0.0, current_ms := Vector2.ZERO) -> Vector2:
	## Majukan simulasi; kembalikan perpindahan fisik (meter, x/z dunia).
	if moored or anchored:
		speed_kn = move_toward(speed_kn, 0.0, delta * 2.0)
		rot_deg_s = move_toward(rot_deg_s, 0.0, delta * 1.0)
		return Vector2.ZERO
	# --- Kecepatan: akselerasi lambat untuk kapal besar, mundur lemah ---
	var target_kn := throttle * max_kn() if throttle >= 0.0 else throttle * max_kn() * 0.55
	var accel := lerpf(2.6, 0.35, clampf(length_m() / 180.0, 0.0, 1.0)) ## kn/detik
	if damage > 60.0:
		target_kn *= 0.55
	# Angin sakal & belokan tajam mengurangi kecepatan.
	var rel_wind := cos(deg_to_rad(wind_from_deg - heading_deg))
	target_kn -= maxf(0.0, rel_wind) * wind_kn * 0.02 * (1.0 if target_kn > 0.0 else 0.0)
	speed_kn = move_toward(speed_kn, target_kn, accel * delta)
	# --- Inersia belok ---
	# Efektivitas rudder naik dengan aliran air (kecepatan), nol saat diam
	# (kecuali tunda azimuth / thruster ditangani terpisah).
	var flow := clampf(absf(speed_kn) / maxf(max_kn() * 0.55, 1.0), 0.0, 1.15)
	if spec["class"] == "Tunda":
		flow = maxf(flow, 0.45) ## azimuth: bisa berputar hampir di tempat
	var dir_sign := 1.0 if speed_kn >= -0.2 else -1.0
	var max_rot := lerpf(2.8, 0.32, clampf(length_m() / 190.0, 0.0, 1.0)) ## deg/detik
	var target_rot := rudder_deg / RUDDER_MAX_DEG * max_rot * flow * dir_sign
	# Jeda membangun ROT: konstanta waktu membesar dengan panjang kapal.
	var tau := lerpf(1.2, 14.0, clampf(length_m() / 190.0, 0.0, 1.0))
	rot_deg_s += (target_rot - rot_deg_s) * (1.0 - exp(-delta / tau))
	heading_deg = fmod(heading_deg + rot_deg_s * delta + 360.0, 360.0)
	# Heel saat belok + kecepatan turun di belokan tajam.
	var target_heel := clampf(rot_deg_s * speed_kn * 0.055 * turn_agility(), -9.0, 9.0)
	heel_deg = lerpf(heel_deg, target_heel, 1.0 - exp(-delta / 1.6))
	if absf(rot_deg_s) > max_rot * 0.6 and speed_kn > 0.0:
		speed_kn = move_toward(speed_kn, speed_kn * 0.985, delta * 0.6)
	# --- Perpindahan fisik ---
	var phys_ms := speed_kn * 0.5144 * SPData.PHYS_SPEED_FACTOR
	var fwd := Vector2(sin(deg_to_rad(heading_deg)), -cos(deg_to_rad(heading_deg)))
	# Leeway angin samping kecil.
	var side := Vector2(fwd.y, -fwd.x)
	var leeway := sin(deg_to_rad(wind_from_deg - heading_deg)) * wind_kn * 0.012
	return (fwd * phys_ms + side * leeway + current_ms) * delta

func stopping_distance_m() -> float:
	## Perkiraan jarak berhenti dari kecepatan dinas (meter fisik).
	var v := speed_kn * 0.5144 * SPData.PHYS_SPEED_FACTOR
	var decel := lerpf(1.1, 0.14, clampf(length_m() / 180.0, 0.0, 1.0))
	return v * v / (2.0 * decel)

func turn_radius_m() -> float:
	if absf(rot_deg_s) < 0.01: return INF
	var v := absf(speed_kn) * 0.5144 * SPData.PHYS_SPEED_FACTOR
	return v / deg_to_rad(absf(rot_deg_s))

## Sudut jari mengelilingi pusat roda -> perubahan putaran roda.
## Mengembalikan delta sudut terbungkus -PI..PI (kemudi roda melingkar).
static func wheel_drag_delta(prev_angle: float, new_angle: float) -> float:
	var d := new_angle - prev_angle
	while d > PI: d -= TAU
	while d < -PI: d += TAU
	return d
