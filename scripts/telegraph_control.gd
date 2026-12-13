class_name TelegraphControl
extends Control
## Tuas gas telegraph kapal asli: satu tuas vertikal menetap di kanan,
## detent (klik berhenti), label aktif kecil saja — tidak menyemaki layar.

signal throttle_changed(value: float)

const DETENTS := [1.0, 0.75, 0.5, 0.25, 0.0, -0.18, -0.35]
const LABELS := ["PENUH", "¾", "½", "¼", "STOP", "MUNDUR ½", "MUNDUR"]
var value := 0.0
var _dragging := false

func _ready() -> void:
	custom_minimum_size = Vector2(86, 300)
	mouse_filter = MOUSE_FILTER_STOP

func set_value(v: float) -> void:
	value = clampf(v, -0.35, 1.0)
	queue_redraw()

func _y_for(v: float) -> float:
	# v=1 di atas, v=-0.35 di bawah
	return lerpf(size.y - 34.0, 34.0, (v + 0.35) / 1.35)

func _value_for_y(y: float) -> float:
	var t := clampf((size.y - 34.0 - y) / maxf(size.y - 68.0, 1.0), 0.0, 1.0)
	var v := t * 1.35 - 0.35
	# Detent: menempel ke tingkat terdekat bila dekat
	for d in DETENTS:
		if absf(v - d) < 0.055:
			return d
	return v

func _gui_input(event: InputEvent) -> void:
	if event is InputEventMouseButton:
		var e := event as InputEventMouseButton
		if e.button_index == MOUSE_BUTTON_LEFT:
			_dragging = e.pressed
			if e.pressed:
				set_value(_value_for_y(e.position.y)); throttle_changed.emit(value)
	elif event is InputEventMouseMotion and _dragging:
		set_value(_value_for_y((event as InputEventMouseMotion).position.y))
		throttle_changed.emit(value)
	elif event is InputEventScreenTouch:
		var e := event as InputEventScreenTouch
		_dragging = e.pressed
		if e.pressed:
			set_value(_value_for_y(e.position.y)); throttle_changed.emit(value)
	elif event is InputEventScreenDrag and _dragging:
		set_value(_value_for_y((event as InputEventScreenDrag).position.y))
		throttle_changed.emit(value)

func _draw() -> void:
	var cx := size.x * 0.58
	var top := 34.0
	var bot := size.y - 34.0
	# Plat telegraph kuningan gelap
	var plate := Rect2(cx - 17, top - 22, 34, bot - top + 44)
	draw_rect(plate.grow(2), Color(0, 0, 0, 0.35))
	draw_rect(plate, Color(0.13, 0.14, 0.16, 0.92))
	draw_rect(plate, Color(0.8, 0.65, 0.35, 0.9), false, 2.0)
	# Alur tuas + detent
	draw_line(Vector2(cx, top), Vector2(cx, bot), Color(0.02, 0.02, 0.03), 7.0, true)
	for i in DETENTS.size():
		var y := _y_for(DETENTS[i])
		var active := absf(value - DETENTS[i]) < 0.01
		draw_line(Vector2(cx - 13, y), Vector2(cx + 13, y),
			Color(0.95, 0.75, 0.3) if active else Color(0.55, 0.55, 0.58), 2.5, true)
		if active:
			# Label aktif pill kecil di kiri tuas
			var txt: String = LABELS[i]
			var w := 74.0
			var r := Rect2(cx - 20 - w, y - 13, w, 26)
			draw_rect(r, Color(0.05, 0.09, 0.13, 0.88))
			draw_rect(r, Color(0.95, 0.75, 0.3, 0.9), false, 1.5)
			draw_string(get_theme_default_font(), r.position + Vector2(7, 18), txt,
				HORIZONTAL_ALIGNMENT_LEFT, -1, 15, Color(0.98, 0.92, 0.8))
	# Tuas + knob
	var ky := _y_for(value)
	draw_line(Vector2(cx, ky), Vector2(cx + 24, ky - 16), Color(0.75, 0.6, 0.32), 6.0, true)
	draw_circle(Vector2(cx + 27, ky - 18), 13.0, Color(0.55, 0.16, 0.12))
	draw_circle(Vector2(cx + 23, ky - 22), 4.5, Color(0.95, 0.55, 0.45))
	draw_circle(Vector2(cx, ky), 8.0, Color(0.85, 0.7, 0.4))
