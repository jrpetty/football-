extends Control
## The dashboard: speed, gear, fuel and the state of the car, in the corner where a weapon would be.

var speed := 0
var gear := "N"
var fuel := 0.0
var cond := 0.0
var title := ""
var note := ""
var lights := false
var keys_line: Array = []             # [[key, what it does], ...]
var _sig := ""
var _age := 0.0

func _init() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	custom_minimum_size = Vector2(300, 128)

func open(name_: String, keys: Array) -> void:
	title = name_.to_upper(); keys_line = keys; _age = 0.0; _sig = ""; visible = true
	modulate.a = 0.0

func frame(dt: float, car, note_: String, lit: bool) -> void:
	_age += dt
	modulate.a = move_toward(modulate.a, 1.0, dt * 5.0)
	speed = int(round(absf(car.speed) * 3.6)); gear = "R" if car.gear == 0 else ("N" if absf(car.speed) < 0.3 else str(car.gear))
	fuel = car.fuel; cond = car.condition; note = note_; lights = lit
	var s := "%d|%s|%d|%d|%s|%s|%d" % [speed, gear, int(fuel * 200.0), int(cond), note, lit, int(clampf(_age - 9.0, 0.0, 1.0) * 10.0)]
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
	_row(78.0, "FUEL", fuel, UiTheme.bad() if fuel < 0.1 else (UiTheme.warn() if fuel < 0.25 else UiTheme.ACCENT))
	_row(94.0, "CONDITION", cond / 100.0, UiTheme.condition(cond))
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

func _row(y: float, what: String, v: float, col: Color) -> void:
	var w := size.x; var bw := 120.0
	UiKit.text(self, "cap", Vector2(0, y - 6.0), what, 12, UiTheme.INK, HORIZONTAL_ALIGNMENT_RIGHT, w - bw - 12.0)
	draw_rect(Rect2(w - bw - 1.0, y - 1.0, bw + 2.0, 6.0), Color(0, 0, 0, 0.55))
	UiKit.bar(self, Rect2(w - bw, y, bw, 4.0), clampf(v, 0.0, 1.0), col, Color(1, 1, 1, 0.08))
