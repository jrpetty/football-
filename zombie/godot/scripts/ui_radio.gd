extends Control
## The face of the pocket radio: a lit scale, a needle, a wheel. Turn it with the mouse wheel, by dragging, or with A / D.

var sys
var game
var _drag := false
var _hold := 0.0
const LO := 87.0
const HI := 108.0
const AMBER := Color(1.0, 0.72, 0.34)

func _ready() -> void:
	mouse_filter = Control.MOUSE_FILTER_STOP; focus_mode = Control.FOCUS_ALL; custom_minimum_size = Vector2(580, 330); grab_focus.call_deferred()
	var row := HBoxContainer.new(); row.add_theme_constant_override("separation", 8); row.set_anchors_and_offsets_preset(Control.PRESET_BOTTOM_WIDE); row.offset_top = -40; add_child(row)
	var hud = game.hud
	row.add_child(hud.button("On / off", func() -> void: sys.toggle(), 110.0))
	row.add_child(hud.button("◀  Seek", func() -> void: seek(-1), 96.0)); row.add_child(hud.button("Seek  ▶", func() -> void: seek(1), 96.0))
	row.add_child(hud.button("Volume −", func() -> void: _vol(-0.15), 96.0)); row.add_child(hud.button("Volume +", func() -> void: _vol(0.15), 96.0))
	row.add_child(hud.button("Battery", func() -> void: sys.fresh_battery(), 90.0))

func _vol(d: float) -> void:
	var s = sys.radio()
	if s != null: s["vol"] = clampf(float(s.get("vol", 0.7)) + d, 0.05, 1.0); Sfx.play("ui_click")

## on to the next place on the dial where there is somebody
func seek(dir: int) -> void:
	var s = sys.radio()
	if s == null or not sys.playing(): return
	var f := float(s.get("freq", 89.4)); var best := -1.0
	for st in sys.T.STATIONS:
		var q := float(st.freq)
		if not sys.on_air(String(st.id)) or (q - f) * dir <= 0.15: continue
		if best < 0.0 or absf(q - f) < absf(best - f): best = q
	if best < 0.0: best = LO if dir > 0 else HI
	Sfx.play("radio_sweep", {"volume": 0.6}); var tw := create_tween(); tw.tween_method(func(v: float) -> void: sys.tune(v), f, best, clampf(absf(best - f) * 0.14, 0.3, 1.6)).set_trans(Tween.TRANS_SINE)

func _scale() -> Rect2: return Rect2(26, 74, size.x - 52, 92)
func _x(f: float) -> float: var r := _scale(); return r.position.x + 18.0 + (f - LO) / (HI - LO) * (r.size.x - 36.0)
func _f(x: float) -> float: var r := _scale(); return LO + (x - r.position.x - 18.0) / (r.size.x - 36.0) * (HI - LO)

func _gui_input(ev: InputEvent) -> void:
	var s = sys.radio()
	if s == null: return
	if ev is InputEventMouseButton:
		if ev.button_index == MOUSE_BUTTON_WHEEL_UP and ev.pressed: sys.tune(float(s.get("freq", 89.4)) + 0.1); accept_event()
		elif ev.button_index == MOUSE_BUTTON_WHEEL_DOWN and ev.pressed: sys.tune(float(s.get("freq", 89.4)) - 0.1); accept_event()
		elif ev.button_index == MOUSE_BUTTON_LEFT:
			_drag = ev.pressed and _scale().grow(12).has_point(ev.position)
			if _drag: sys.tune(_f(ev.position.x))
			accept_event()
	elif ev is InputEventMouseMotion and _drag: sys.tune(_f(ev.position.x)); accept_event()

func _process(dt: float) -> void:
	var s = sys.radio()
	if s == null: return
	var d := float(Input.is_physical_key_pressed(KEY_D) or Input.is_physical_key_pressed(KEY_RIGHT)) - float(Input.is_physical_key_pressed(KEY_A) or Input.is_physical_key_pressed(KEY_LEFT))
	if d != 0.0:
		_hold += dt; sys.tune(float(s.get("freq", 89.4)) + d * dt * (0.5 + minf(_hold, 1.5) * 2.4) + d * 0.026)
	else: _hold = 0.0
	queue_redraw()

func _draw() -> void:
	var s = sys.radio()
	if s == null: return
	var on: bool = sys.playing(); var f := float(s.get("freq", 89.4)); var r := _scale(); var q: float = sys.signal_at(f) if on else 0.0
	var lit := AMBER if on else Color(0.36, 0.33, 0.28); var body := UiTheme.font("body"); var head := UiTheme.font("head"); var cap := UiTheme.font("cap")
	# ---- the reading
	draw_string(head, Vector2(28, 52), "%.1f" % f, HORIZONTAL_ALIGNMENT_LEFT, -1, 40, lit)
	draw_string(cap, Vector2(28 + head.get_string_size("%.1f" % f, HORIZONTAL_ALIGNMENT_LEFT, -1, 40).x + 8, 52), "MHZ", HORIZONTAL_ALIGNMENT_LEFT, -1, 13, UiTheme.DIM)
	var st: Dictionary = sys.station_at(f); var nm := "Switched off" if not on else ("Static" if q < 0.15 else (String(st.name) if sys.known.has(st.id) else "Somebody"))
	draw_string(body, Vector2(size.x * 0.5 - 60, 50), nm, HORIZONTAL_ALIGNMENT_LEFT, -1, 20, UiTheme.INK if q > 0.15 else UiTheme.DIM)
	for i in 5:                                           # signal
		var h := 6.0 + i * 5.0; draw_rect(Rect2(size.x - 128 + i * 9, 50 - h, 6, h), lit if q * 5.0 > i + 0.35 else Color(1, 1, 1, 0.1))
	var b := clampf(float(s.get("dur", 0.0)) / 100.0, 0.0, 1.0)                              # battery
	draw_rect(Rect2(size.x - 70, 33, 36, 16), Color(1, 1, 1, 0.3), false, 1.0); draw_rect(Rect2(size.x - 34, 38, 3, 6), Color(1, 1, 1, 0.3)); draw_rect(Rect2(size.x - 68, 35, 32 * b, 12), UiTheme.condition(b * 100.0))
	# ---- the glass
	draw_rect(r, Color(0.055, 0.045, 0.032)); draw_rect(r, Color(lit, 0.10 if on else 0.03)); draw_rect(r, Color(1, 1, 1, 0.12), false, 1.0)
	if on:
		for i in 14: draw_rect(Rect2(r.position + Vector2(r.size.x * i / 14.0, 0), Vector2(r.size.x / 14.0, r.size.y)), Color(lit, 0.055 * (1.0 - absf(i - 6.5) / 7.5)))
	for k in range(0, 211, 5):
		var v := LO + k * 0.1; var x := _x(v); var big := k % 10 == 0
		draw_line(Vector2(x, r.position.y + 14), Vector2(x, r.position.y + (34 if big else 25)), Color(lit, 0.85 if big else 0.4), 1.0)
		if big and k % 20 == 10: draw_string(cap, Vector2(x - 12, r.position.y + 54), "%d" % int(round(v)), HORIZONTAL_ALIGNMENT_CENTER, 24, 14, Color(lit, 0.95))
	for t in sys.T.STATIONS:                              # pencil marks where somebody has been heard
		if sys.known.has(t.id):
			var x := _x(float(t.freq)); draw_line(Vector2(x - 5, r.end.y - 9), Vector2(x, r.end.y - 18), Color(0.86, 0.86, 0.8, 0.75), 1.5); draw_line(Vector2(x, r.end.y - 18), Vector2(x + 5, r.end.y - 9), Color(0.86, 0.86, 0.8, 0.75), 1.5)
	var nx := _x(f); draw_line(Vector2(nx + 1.5, r.position.y + 5), Vector2(nx + 1.5, r.end.y - 4), Color(0, 0, 0, 0.5), 3.0); draw_line(Vector2(nx, r.position.y + 4), Vector2(nx, r.end.y - 4), Color(0.95, 0.2, 0.12), 2.0)
	# ---- what is being said
	var words: String = sys.line if on and sys.line_t > 0.0 else ("" if on else "Wheel or drag to tune.")
	draw_multiline_string(body, Vector2(28, r.end.y + 34), ("“%s”" % words) if on and words != "" else words, HORIZONTAL_ALIGNMENT_LEFT, size.x - 56, 17, 4, UiTheme.INK if on else UiTheme.DIM)
	var c := Vector2(size.x - 60, size.y - 74); var a := (f - LO) * 1.7                       # the wheel
	draw_circle(c, 23, Color(0.13, 0.125, 0.115)); draw_arc(c, 23, 0, TAU, 40, Color(1, 1, 1, 0.16), 1.5, true)
	for i in 24: var d := Vector2.from_angle(a + i * TAU / 24.0); draw_line(c + d * 19, c + d * 22.5, Color(1, 1, 1, 0.13), 1.5)
	draw_circle(c + Vector2.from_angle(a) * 14, 2.6, lit)
	draw_string(cap, Vector2(28, size.y - 52), "VOLUME", HORIZONTAL_ALIGNMENT_LEFT, -1, 11, UiTheme.DIM)
	draw_rect(Rect2(88, size.y - 60, 120, 6), Color(1, 1, 1, 0.1)); draw_rect(Rect2(88, size.y - 60, 120 * float(s.get("vol", 0.7)), 6), lit)
