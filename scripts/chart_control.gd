class_name ChartControl
extends Control
## Chart nautika Kepulauan Arus: pulau, alur, pelabuhan, posisi kapal & tujuan.
## Bukan minimap lingkaran arcade.

var ship_pos := Vector2.ZERO
var ship_heading := 0.0
var target_pos := Vector2.INF
var show_labels := true

const WORLD_MIN := Vector2(-4200, -3400)
const WORLD_MAX := Vector2(4200, 4600)

func _ready() -> void:
	mouse_filter = MOUSE_FILTER_IGNORE

func _map(p: Vector2) -> Vector2:
	var world := WORLD_MAX - WORLD_MIN
	var sc := minf(size.x / world.x, size.y / world.y)
	var origin := (size - world * sc) * 0.5
	return origin + (p - WORLD_MIN) * sc

func refresh() -> void:
	queue_redraw()

func _draw() -> void:
	draw_rect(Rect2(Vector2.ZERO, size), Color(0.07, 0.16, 0.24, 0.92))
	# Garis lat/long chart
	var grid := Color(1, 1, 1, 0.07)
	for i in range(1, 8):
		draw_line(Vector2(size.x * i / 8.0, 0), Vector2(size.x * i / 8.0, size.y), grid, 1.0)
		draw_line(Vector2(0, size.y * i / 8.0), Vector2(size.x, size.y * i / 8.0), grid, 1.0)
	var scale_px := minf(size.x / (WORLD_MAX.x - WORLD_MIN.x), size.y / (WORLD_MAX.y - WORLD_MIN.y))
	# Alur antar pelabuhan
	var routes := [["tanjung","karang"],["tanjung","sembilan"],["tanjung","besi"],
		["tanjung","suar"],["tanjung","rimba"],["besi","vulkan"],["suar","karang"],["karang","rimba"]]
	for r in routes:
		draw_line(_map(SPData.island(r[0]).port), _map(SPData.island(r[1]).port),
			Color(0.5, 0.75, 0.9, 0.35), 1.5, true)
	for isl in SPData.ISLANDS:
		var c := _map(isl.pos)
		var r := float(isl.radius) * scale_px
		# Zona dangkal + daratan
		draw_circle(c, r * 1.35, Color(0.35, 0.65, 0.75, 0.30))
		draw_circle(c, r, Color(0.76, 0.70, 0.48))
		draw_circle(c, r * 0.72, Color(0.35, 0.52, 0.32))
		draw_circle(c, r * 0.4, Color(0.28, 0.44, 0.28))
		# Pelabuhan
		var p := _map(isl.port)
		draw_circle(p, 4.0, Color(0.98, 0.8, 0.3))
		draw_arc(p, 7.0, 0, TAU, 24, Color(0.98, 0.8, 0.3, 0.7), 1.5, true)
		if show_labels:
			draw_string(get_theme_default_font(), c + Vector2(-r * 0.7, -r - 4),
				isl.name, HORIZONTAL_ALIGNMENT_LEFT, -1, 13, Color(0.92, 0.95, 0.97))
	# Tujuan misi
	if target_pos.is_finite():
		var t := _map(target_pos)
		draw_arc(t, 10.0, 0, TAU, 32, Color(1.0, 0.45, 0.3), 2.5, true)
		draw_circle(t, 3.5, Color(1.0, 0.45, 0.3))
		draw_line(_map(ship_pos), t, Color(1.0, 0.6, 0.4, 0.55), 1.5, true)
	# Kapal pemain: segitiga arah haluan
	var s := _map(ship_pos)
	var a := deg_to_rad(ship_heading - 90.0)
	var fwd := Vector2(cos(a), sin(a))
	var side := Vector2(-fwd.y, fwd.x)
	draw_colored_polygon(PackedVector2Array([s + fwd * 11.0, s - fwd * 7.0 + side * 5.0,
		s - fwd * 7.0 - side * 5.0]), Color(1, 1, 1))
	draw_arc(s, 13.0, 0, TAU, 32, Color(1, 1, 1, 0.5), 1.5, true)
