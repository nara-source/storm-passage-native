class_name WheelControl
extends Control
## Kemudi roda bundar: diputar mengikuti sudut jari mengelilingi pusat.
## Batas ±2,5 putaran; tombol tengah mengembalikan ke nol.

signal wheel_changed(angle: float)

var angle := 0.0
var _dragging := false
var _prev := 0.0

func _ready() -> void:
	custom_minimum_size = Vector2(190, 190)
	mouse_filter = MOUSE_FILTER_STOP

func set_angle(a: float) -> void:
	angle = clampf(a, -ShipSim.WHEEL_MAX, ShipSim.WHEEL_MAX)
	queue_redraw()

func _gui_input(event: InputEvent) -> void:
	var center := size * 0.5
	if event is InputEventMouseButton:
		var e := event as InputEventMouseButton
		if e.button_index == MOUSE_BUTTON_LEFT:
			if e.pressed:
				if e.position.distance_to(center) < 26.0:
					set_angle(0.0); wheel_changed.emit(angle)
				else:
					_dragging = true
					_prev = atan2(e.position.y - center.y, e.position.x - center.x)
			else:
				_dragging = false
	elif event is InputEventMouseMotion and _dragging:
		var e := event as InputEventMouseMotion
		var a := atan2(e.position.y - center.y, e.position.x - center.x)
		set_angle(angle + ShipSim.wheel_drag_delta(_prev, a))
		_prev = a
		wheel_changed.emit(angle)
	elif event is InputEventScreenTouch:
		var e := event as InputEventScreenTouch
		if e.pressed:
			if e.position.distance_to(center) < 30.0:
				set_angle(0.0); wheel_changed.emit(angle)
			else:
				_dragging = true
				_prev = atan2(e.position.y - center.y, e.position.x - center.x)
		else:
			_dragging = false
	elif event is InputEventScreenDrag and _dragging:
		var e := event as InputEventScreenDrag
		var a := atan2(e.position.y - center.y, e.position.x - center.x)
		set_angle(angle + ShipSim.wheel_drag_delta(_prev, a))
		_prev = a
		wheel_changed.emit(angle)

func _draw() -> void:
	var c := size * 0.5
	var r := minf(size.x, size.y) * 0.46
	# Bayangan + rim roda kayu/metal
	draw_circle(c + Vector2(0, 3), r, Color(0, 0, 0, 0.35))
	draw_arc(c, r, 0, TAU, 64, Color(0.16, 0.12, 0.09, 0.95), 13.0, true)
	draw_arc(c, r - 7.0, 0, TAU, 64, Color(0.55, 0.38, 0.22, 0.95), 4.0, true)
	# Jari-jari + pegangan keliling, berputar mengikuti sudut roda
	for i in 8:
		var a := angle + float(i) * TAU / 8.0
		var dir := Vector2(cos(a), sin(a))
		draw_line(c + dir * 14.0, c + dir * (r + 9.0), Color(0.45, 0.30, 0.17, 0.95), 6.0, true)
		draw_circle(c + dir * (r + 11.0), 6.5, Color(0.62, 0.44, 0.26, 0.98))
	# Penanda atas (king spoke) agar putaran terbaca
	var top := Vector2(cos(angle - PI / 2.0), sin(angle - PI / 2.0))
	draw_circle(c + top * r, 8.0, Color(0.95, 0.75, 0.25))
	# Hub tengah = tombol luruskan
	draw_circle(c, 24.0, Color(0.10, 0.13, 0.17, 0.95))
	draw_arc(c, 24.0, 0, TAU, 40, Color(0.85, 0.7, 0.4), 2.5, true)
	draw_string(get_theme_default_font(), c + Vector2(-13, 5), "0°", HORIZONTAL_ALIGNMENT_LEFT, -1, 16, Color(0.95, 0.9, 0.8))
