extends Control
## A letter as a letter: a sheet of paper with its folds, stains and somebody's own handwriting (or a typewriter's).
## `hand`: "pen" (quick, blue-black), "old" (an older person's), "scrawl" (in a hurry), "type" (offices), "crayon" (a child's drawing)

const FONTS := {"pen": "caveat", "old": "homemade_apple", "scrawl": "reenie_beanie", "type": "special_elite", "crayon": "caveat"}
const SIZES := {"pen": 27, "old": 19, "scrawl": 32, "type": 18, "crayon": 25}
const INKS := {"pen": Color(0.10, 0.13, 0.30), "old": Color(0.13, 0.12, 0.16), "scrawl": Color(0.16, 0.10, 0.09), "type": Color(0.13, 0.12, 0.11), "crayon": Color(0.12, 0.14, 0.26)}
const SKY := 250.0        # room above the words on a drawing

var body := ""; var who := ""; var hand := "pen"; var seed_ := 1.0; var extra := ""
var _font: Font; var _fs := 22; var _paras: Array = []; var _h := 0.0; var _in := 0.0; var _tex: ImageTexture
var _red: Font = null         # somebody else's pen, across the typing

static func hand_for(w: String, b: String) -> String:
	var l := (w + " " + b.left(40)).to_lower()
	if l.contains("drawing"): return "crayon"
	for k in ["notice", "dept", "bank", "pay slip", "catalogue", "newsletter", "engineer", "watch"]:
		if l.contains(k): return "type"
	if l.contains("shaking") or l.contains("taped") or l.contains("wet"): return "scrawl"
	return "old" if l.contains("birthday") or l.contains("postcard") else "pen"

func setup(w: String, b: String, s: float, wide: float) -> void:
	who = w; body = b; seed_ = s; hand = hand_for(w, b)
	_font = load("res://assets/fonts/%s.woff2" % FONTS[hand]); _fs = SIZES[hand]
	custom_minimum_size.x = wide; mouse_filter = Control.MOUSE_FILTER_IGNORE
	_lay(wide)

func add_line(t: String) -> void: extra = t; _lay(custom_minimum_size.x)

func _lay(wide: float) -> void:
	_paras.clear(); var y := 58.0 + (SKY if hand == "crayon" else 0.0); var lh := _font.get_height(_fs) * (1.02 if hand != "type" else 1.25)
	var red := false; _red = load("res://assets/fonts/reenie_beanie.woff2")
	for p in body.split("\n"):
		if p == "": y += lh * 0.55; continue
		if p.contains("in red pen:"): red = true; continue        # shown, not told
		var tp := TextParagraph.new(); tp.width = wide - 108.0; tp.line_spacing = lh - _font.get_height(_fs); tp.add_string(p, _red if red else _font, 52 if red else _fs)
		_paras.append([tp, y, red]); y += tp.get_size().y + 2.0
	_h = maxf(y + 46.0, wide * 0.72); custom_minimum_size.y = _h + (48.0 if extra != "" else 0.0); _tex = null; queue_redraw()

func _process(dt: float) -> void:
	if _in < 1.0: _in = minf(1.0, _in + dt * 3.2); queue_redraw()

func _rnd(k: float) -> float: return absf(fposmod(sin(seed_ * 91.7 + k * 12.9898) * 43758.5453, 1.0))

## the sheet: fibres, a coffee ring or a thumb mark, the shadow along the folds
func _sheet(w: int, h: int) -> ImageTexture:
	var im := Image.create(w, h, false, Image.FORMAT_RGBA8); var n := FastNoiseLite.new(); n.seed = int(seed_ * 997.0); n.frequency = 0.012; var g := FastNoiseLite.new(); g.seed = int(seed_ * 313.0); g.frequency = 0.35
	var base := {"type": Color(0.90, 0.89, 0.84), "crayon": Color(0.93, 0.92, 0.88), "old": Color(0.91, 0.87, 0.77)}.get(hand, Color(0.89, 0.85, 0.74)) as Color
	var ring := Vector2(w * (0.62 + 0.3 * _rnd(3.0)), h * (0.15 + 0.7 * _rnd(4.0))); var rr := w * 0.075; var stained := _rnd(5.0) < 0.55 and hand != "crayon"
	var f1 := h / 3.0; var f2 := h * 2.0 / 3.0
	for y in h:
		var fold := 0.0
		for f in [f1, f2]:
			var d: float = float(y) - f
			if absf(d) < 26.0: fold += (-0.085 if d > 0.0 else 0.05) * exp(-absf(d) / 7.0)
		for x in w:
			var v := n.get_noise_2d(x, y) * 0.055 + g.get_noise_2d(x, y) * 0.022 + fold
			var e: float = minf(minf(x, w - x), minf(y, h - y)); v -= 0.16 * exp(-e / 16.0) * (0.6 + 0.8 * absf(n.get_noise_2d(x * 3.0, y * 3.0)))
			var c := Color(base.r + v, base.g + v * 1.05, base.b + v * 1.25)
			if stained:
				var q := absf(Vector2(x, y).distance_to(ring) - rr); var k := exp(-q * q / 6.0) * (0.35 + 0.65 * absf(n.get_noise_2d(x * 2.0 + 90.0, y * 2.0)) * 1.8) + (0.10 if Vector2(x, y).distance_to(ring) < rr else 0.0)
				c = c.lerp(Color(0.42, 0.27, 0.13), clampf(k * 0.55, 0.0, 0.5))
			# the edge is not quite straight
			c.a = clampf((e - 1.2 - 1.6 * absf(g.get_noise_2d(x * 0.4, y * 0.4))) * 0.9, 0.0, 1.0); im.set_pixel(x, y, c)
	return ImageTexture.create_from_image(im)

func _draw() -> void:
	var w := size.x; var u := 1.0 - pow(1.0 - _in, 3.0)
	if _tex == null: _tex = _sheet(int(w * 0.5), int(_h * 0.5))
	draw_set_transform(Vector2(0, 26.0 * (1.0 - u)), (0.5 - _rnd(1.0)) * 0.022 * u + 0.03 * (1.0 - u))
	for i in 5: draw_rect(Rect2(-2.0 - i * 2.0, 3.0 + i, w + 4.0 + i * 4.0, _h + i * 2.0), Color(0, 0, 0, 0.07), true)
	draw_texture_rect(_tex, Rect2(0, 0, w, _h), false)
	if hand == "crayon": _picture(Rect2(54, 30, w - 108.0, SKY - 14.0))
	for p in _paras:
		if p[2]: continue
		p[0].draw(get_canvas_item(), Vector2(54.0 + (_rnd(p[1]) - 0.5) * 4.0 * float(hand != "type"), p[1]), INKS[hand])
	draw_set_transform(Vector2(40.0, 60.0), -0.11)
	for p in _paras:
		if p[2]: p[0].draw(get_canvas_item(), Vector2(40.0, p[1] + 10.0), Color(0.74, 0.07, 0.06, 0.92))
	draw_set_transform(Vector2.ZERO)
	if extra != "": UiKit.text(self, "body", Vector2(4, _h + 34.0), extra, 15, UiTheme.ACCENT2)

## a wobbling wax line
func _wax(a: Vector2, b: Vector2, c: Color, th := 3.6) -> void:
	var n := maxi(2, int(a.distance_to(b) / 7.0)); var last := a; var d := (b - a).orthogonal().normalized()
	for i in range(1, n + 1):
		var q := a.lerp(b, float(i) / n) + d * (_rnd(a.x + a.y * 3.0 + i * 1.7) - 0.5) * 3.0
		draw_line(last, q, Color(c, 0.62 + 0.35 * _rnd(q.x + q.y)), th * (0.7 + 0.5 * _rnd(q.x * 1.3)), true); last = q

func _scrub(r: Rect2, c: Color, gap := 6.0) -> void:
	var y := r.position.y; var left := true
	while y < r.end.y:
		_wax(Vector2(r.position.x if left else r.end.x, y), Vector2(r.end.x if left else r.position.x, y + gap), Color(c, 0.8), 3.2); y += gap; left = not left

func _picture(r: Rect2) -> void:
	var gy := r.end.y - 14.0; _scrub(Rect2(r.position.x, gy, r.size.x, 14.0), Color(0.24, 0.52, 0.20), 5.0)
	# the very large sun
	var s := Vector2(r.end.x - 70.0, r.position.y + 58.0)
	for i in 34:
		var a := i * TAU / 34.0; _wax(s + Vector2.from_angle(a) * 4.0, s + Vector2.from_angle(a) * 42.0, Color(0.93, 0.72, 0.10), 4.5)
		if i % 3 == 0: _wax(s + Vector2.from_angle(a) * 50.0, s + Vector2.from_angle(a) * (68.0 + 10.0 * _rnd(i)), Color(0.95, 0.60, 0.08), 3.4)
	# the house
	var h := Rect2(r.position.x + 18.0, gy - 104.0, 120.0, 104.0); var red := Color(0.72, 0.18, 0.14); var top := Vector2(h.get_center().x, h.position.y - 52.0)
	for e in [[h.position, Vector2(h.end.x, h.position.y)], [h.position, Vector2(h.position.x, h.end.y)], [Vector2(h.end.x, h.position.y), h.end], [Vector2(h.position.x - 10, h.position.y), top], [top, Vector2(h.end.x + 10, h.position.y)]]: _wax(e[0], e[1], red, 4.2)
	_scrub(Rect2(h.position.x + 46, gy - 46, 24, 46), Color(0.42, 0.25, 0.12)); _scrub(Rect2(h.position.x + 14, h.position.y + 18, 24, 22), Color(0.25, 0.48, 0.78)); _scrub(Rect2(h.end.x - 38, h.position.y + 18, 24, 22), Color(0.25, 0.48, 0.78))
	# four people hand in hand; one of them coloured in grey
	var cols := [Color(0.20, 0.32, 0.70), Color(0.80, 0.30, 0.55), Color(0.46, 0.47, 0.47), Color(0.30, 0.60, 0.30)]; var tall := [104.0, 96.0, 62.0, 50.0]; var x := h.end.x + 44.0
	for i in 4:
		var t: float = tall[i]; var c: Color = cols[i]; var hd := t * 0.15; var ce := Vector2(x, gy - t + hd)
		for k in 14: _wax(ce + Vector2.from_angle(k * TAU / 14.0) * hd, ce + Vector2.from_angle((k + 1) * TAU / 14.0) * hd, c if i == 2 else Color(0.35, 0.22, 0.14), 2.8)
		if i == 2: _scrub(Rect2(ce - Vector2.ONE * hd * 0.7, Vector2.ONE * hd * 1.4), c, 4.0)
		_scrub(Rect2(x - t * 0.12, gy - t + hd * 2.1, t * 0.24, t * 0.38), c, 5.0)
		_wax(Vector2(x - t * 0.07, gy - t * 0.34), Vector2(x - t * 0.10, gy), c); _wax(Vector2(x + t * 0.07, gy - t * 0.34), Vector2(x + t * 0.10, gy), c)
		var hand_y := gy - 34.0
		if i < 3: _wax(Vector2(x + t * 0.12, gy - t + hd * 2.6), Vector2(x + 27.0, hand_y), c, 3.0)
		if i > 0: _wax(Vector2(x - t * 0.12, gy - t + hd * 2.6), Vector2(x - 27.0, hand_y), c, 3.0)
		for e in [-0.35, 0.35]: draw_circle(ce + Vector2(hd * e, -hd * 0.1), 1.8, Color(0.1, 0.1, 0.1))
		_wax(ce + Vector2(-hd * 0.4, hd * (0.40 if i != 2 else 0.55)), ce + Vector2(hd * 0.4, hd * (0.40 if i != 2 else 0.55)), Color(0.6, 0.15, 0.15) if i != 2 else Color(0.2, 0.2, 0.2), 2.0)
		x += 54.0
