extends Control
## The dashboard: speed, gear, fuel and the state of the car, in the corner where a weapon would be.

var speed := 0
var gear := "N"
var fuel := 0.0
var cond := 0.0
var title := ""
var note := ""
var lights := false
var warn: Array = []                  # lamps on the dash: [name, red?]
var keys_line: Array = []             # [[key, what it does], ...]
var _sig := ""
var _age := 0.0

func _init() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	custom_minimum_size = Vector2(300, 128)

func open(name_: String, keys: Array) -> void:
	title = name_.to_upper(); keys_line = keys; _age = 0.0; _sig = ""; visible = true
	modulate.a = 0.0

func frame(dt: float, car, note_: String, lit: bool, t := 0.0) -> void:
	_age += dt
	modulate.a = move_toward(modulate.a, 1.0, dt * 5.0)
	speed = int(round(absf(car.speed) * 3.6)); gear = "R" if car.gear == 0 else ("N" if absf(car.speed) < 0.3 else str(car.gear))
	var pt = car.parts; warn = []
	if car.keys or car.hotwired:
		if not pt.has("battery") or pt.charge < 0.2 or (car.running() and not pt.good("belt")): warn.append(["battery", pt.charge < 0.1])
		if pt.oil < 0.25: warn.append(["oil", pt.oil < 0.12])
		if pt.temp > 1.08: warn.append(["heat", pt.temp > 1.15])
		for i in 4:
			if not pt.has("tire%d" % i) or float(pt.air[i]) < 0.45: warn.append(["tire", float(pt.air[i]) < 0.25]); break
		if float(pt.q.brakes) < 20.0: warn.append(["brake", float(pt.q.brakes) < 8.0])
	var blink := fmod(t, 0.8) < 0.5
	for i in warn.size(): warn[i].append(blink or not warn[i][1])
	fuel = car.fuel; cond = car.condition; note = note_; lights = lit
	var s := "%d|%s|%d|%d|%s|%s|%d|%s" % [speed, gear, int(fuel * 200.0), int(cond), note, lit, int(clampf(_age - 9.0, 0.0, 1.0) * 10.0), warn]
	if s != _sig:
		_sig = s; queue_redraw()

func _draw() -> void:
	var w := size.x
	UiKit.text(self, "head", Vector2(0, 0), title, 14, Color(0.8, 0.78, 0.72), HORIZONTAL_ALIGNMENT_RIGHT, w)
	var unit := "KM/H"
	var uw := UiKit.text_w("cap", unit, 12) + 8.0
	UiKit.text(self, "num", Vector2(0, 14), str(speed), 50, UiTheme.INK, HORIZONTAL_ALIGNMENT_RIGHT, w - uw)
	UiKit.text(self, "cap", Vector2(0, 50), unit, 12, UiTheme.DIM, HORIZONTAL_ALIGNMENT_RIGHT, w)
	UiKit.text(self, "num", Vector2(0, 26), gear, 20, UiTheme.ACCENT2 if gear != "N" else UiTheme.DIM, HORIZONTAL_ALIGNMENT_RIGHT, w - 1.0)
	if lights:
		UiKit.glyph(self, "sun", Rect2(w - 150.0, 38.0, 15.0, 15.0), UiTheme.ACCENT2)
	var x := w - 150.0 - (26.0 if lights else 0.0)
	for q in warn:
		if q[2]: _lamp(q[0], Vector2(x, 45.0), UiTheme.bad() if q[1] else UiTheme.warn())
		x -= 25.0
	_row(78.0, "FUEL", fuel, UiTheme.bad() if fuel < 0.1 else (UiTheme.warn() if fuel < 0.25 else UiTheme.ACCENT))
	_row(94.0, "ENGINE", cond / 100.0, UiTheme.condition(cond))
	if note != "":
		UiKit.text(self, "cap", Vector2(0, 108), note.to_upper(), 12, UiTheme.warn(), HORIZONTAL_ALIGNMENT_RIGHT, w)
	# what the keys do, for the first moments of a ride
	var a := 1.0 - clampf(_age - 9.0, 0.0, 1.0)
	if a > 0.0 and bool(Settings.v("tips")):
		var y := -12.0 - keys_line.size() * 25.0
		for k in keys_line:
			var kw := UiKit.keycap_size(String(k[0]), 12).x
			var tw := UiKit.text_w("body", String(k[1]), 14)
			draw_set_transform(Vector2.ZERO)
			UiKit.text(self, "body", Vector2(w - kw - tw - 10.0, y + 1.0), String(k[1]), 14, Color(UiTheme.INK, a))
			if a > 0.5: UiKit.keycap(self, Vector2(w - kw, y), String(k[0]), 12, true)
			y += 25.0

## the little lamps of a real dashboard, drawn with a few lines each about their middle
func _lamp(what: String, c: Vector2, col: Color) -> void:
	var L := func(pts: Array, closed := false) -> void:
		var p := PackedVector2Array()
		for q in pts: p.append(c + Vector2(q[0], q[1]))
		if closed: p.append(p[0])
		draw_polyline(p, col, 1.6, true)
	match what:
		"battery":
			L.call([[-8, -4], [8, -4], [8, 6], [-8, 6]], true); L.call([[-5, -4], [-5, -7]]); L.call([[5, -4], [5, -7]]); L.call([[-6, 1], [-2, 1]]); L.call([[2, 1], [6, 1]]); L.call([[4, -1], [4, 3]])
		"oil":
			L.call([[-7, -1], [1, -1], [8, -5], [9, -4], [3, 5], [-5, 5], [-7, -1]]); L.call([[-7, 0], [-10, -3]]); L.call([[-3, -1], [-3, -4], [-5, -4], [-1, -4]]); draw_circle(c + Vector2(10, 1), 1.4, col)
		"heat":
			L.call([[0, 2], [0, -8]]); L.call([[0, -7], [4, -7]]); L.call([[0, -3], [4, -3]]); draw_circle(c + Vector2(0, 3), 2.8, col); L.call([[-9, 7], [-6, 5], [-3, 7], [0, 5.5], [3, 7], [6, 5], [9, 7]])
		"tire":
			draw_arc(c, 8.0, PI * 0.72, PI * 2.28, 20, col, 1.7, true); L.call([[-6, 6], [6, 6]]); L.call([[0, -4], [0, 1]]); draw_circle(c + Vector2(0, 3.4), 1.0, col)
		"brake":
			draw_arc(c, 6.0, 0.0, TAU, 22, col, 1.6, true); draw_arc(c, 9.5, -0.8, 0.8, 10, col, 1.6, true); draw_arc(c, 9.5, PI - 0.8, PI + 0.8, 10, col, 1.6, true); L.call([[0, -3], [0, 1]]); draw_circle(c + Vector2(0, 3), 1.0, col)

func _row(y: float, what: String, v: float, col: Color) -> void:
	var w := size.x; var bw := 120.0
	UiKit.text(self, "cap", Vector2(0, y - 6.0), what, 12, UiTheme.INK, HORIZONTAL_ALIGNMENT_RIGHT, w - bw - 12.0)
	draw_rect(Rect2(w - bw - 1.0, y - 1.0, bw + 2.0, 6.0), Color(0, 0, 0, 0.55))
	UiKit.bar(self, Rect2(w - bw, y, bw, 4.0), clampf(v, 0.0, 1.0), col, Color(1, 1, 1, 0.08))
