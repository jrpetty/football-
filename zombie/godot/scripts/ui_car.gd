extends Control
## The whole car on one sheet: a plan of it from above with every part in the colour of its state, and the list beside
## it. Pointing at a line lights up the part, and the other way round. Opened by "Look the car over" (veh_work.gd).

const Parts := preload("res://scripts/veh_parts.gd")
const Model := preload("res://scripts/veh_model.gd")
const U := preload("res://scripts/sys_util.gd")
const PLAN := Rect2(18, 6, 300, 500)
const LIST_X := 350.0
const ROW := 25.0
const HOW := {
	"engine": "Under the hood. A repair kit puts half of it right; scrap and tape do a little.", "oil": "Under the hood. A dry engine eats itself.", "coolant": "Under the hood, once the engine has cooled. Water will do.",
	"battery": "Under the hood, one wrench. Driving charges it; another car can jump it.", "plugs": "Under the hood. Bad ones cost power and may not catch in the cold.", "belt": "Under the hood. Drives the water pump and charges the battery.",
	"radiator": "Under the hood. Below half it leaks, without it the engine boils in a minute.", "brakes": "Behind the wheels: one has to come off.", "muffler": "Low down at the back. A bad one calls every dead thing on the street.",
	"lamp": "Undone from the front with a screwdriver.", "tire": "A jack and a wrench. Air from a hand pump; holes take a patch.", "pane": "The only thing between their hands and you."}

var car
var rows: Array = []              # [part, name, state words, 0..100]
var hot := ""
var _shapes: Dictionary = {}      # part -> Rect2 on the plan
var _k := 1.0
var _o := Vector2.ZERO

static func open(game, c) -> void:
	var v: VBoxContainer = U.open(game, "car", 900.0, 640.0, game.modules.sys_vehicles.NAMES[c.variant])
	var me: Control = load("res://scripts/ui_car.gd").new(); me.car = c
	me.size_flags_vertical = Control.SIZE_EXPAND_FILL; me.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	v.add_child(me)

func _ready() -> void:
	mouse_filter = Control.MOUSE_FILTER_STOP
	var pt = car.parts
	rows = [["engine", "Engine"], ["oil", "Oil"], ["coolant", "Water"]]
	for p in Parts.INFO:
		if pt.q.has(p): rows.append([p, Parts.INFO[p][0]])
	for r in rows: r.append_array(pt.state(r[0], car.condition))
	_layout()

func _layout() -> void:
	var h: Dictionary = car.hull; var w: Dictionary = Model.WHEELS[Model.base_of(car.variant)]; var pt = car.parts
	_k = minf(PLAN.size.y / (float(h.z1) - float(h.z0)), PLAN.size.x / (float(h.hw) * 2.0 + 0.5))
	_o = PLAN.position + Vector2(PLAN.size.x * 0.5, 0.0)
	var z1 := float(h.z1); var hw := float(h.hw); var c0 := float(h.c0); var c1 := float(h.c1); var mid := lerpf(c0, c1, 0.42) if pt.panes.has("rl") else c0
	var box := func(x: float, z: float, sx: float, sz: float) -> Rect2: return Rect2(_o + Vector2(-x - sx * 0.5, z1 - z - sz * 0.5) * _k, Vector2(sx, sz) * _k)
	for i in 4: _shapes["tire%d" % i] = box.call((float(w.track) * 0.5 + 0.03) * (1.0 if i % 2 == 0 else -1.0), float(w.z[i / 2]), 0.23, float(w.r) * 2.0)
	_shapes["lamp_l"] = box.call(hw - 0.24, z1 - 0.07, 0.34, 0.12); _shapes["lamp_r"] = box.call(-hw + 0.24, z1 - 0.07, 0.34, 0.12)
	_shapes["radiator"] = box.call(0.0, z1 - 0.3, 0.72, 0.08); _shapes["coolant"] = _shapes.radiator
	_shapes["belt"] = box.call(0.0, z1 - 0.43, 0.36, 0.07); _shapes["engine"] = box.call(0.0, z1 - 0.78, 0.5, 0.52); _shapes["plugs"] = box.call(0.0, z1 - 0.78, 0.09, 0.42); _shapes["oil"] = box.call(-0.16, z1 - 0.66, 0.1, 0.1)
	_shapes["battery"] = box.call(0.5, z1 - 0.72, 0.2, 0.28)
	_shapes["pane_front"] = box.call(0.0, c1 - 0.3, hw * 1.45, 0.42)
	if pt.panes.has("rear"): _shapes["pane_rear"] = box.call(0.0, c0 + 0.22, hw * 1.35, 0.3)
	_shapes["pane_fl"] = box.call(hw - 0.13, (mid + c1 - 0.35) * 0.5, 0.09, (c1 - 0.35 - mid) * 0.8); _shapes["pane_fr"] = box.call(-hw + 0.13, (mid + c1 - 0.35) * 0.5, 0.09, (c1 - 0.35 - mid) * 0.8)
	if pt.panes.has("rl"): _shapes["pane_rl"] = box.call(hw - 0.13, (c0 + 0.3 + mid) * 0.5, 0.09, (mid - c0 - 0.3) * 0.8); _shapes["pane_rr"] = box.call(-hw + 0.13, (c0 + 0.3 + mid) * 0.5, 0.09, (mid - c0 - 0.3) * 0.8)
	_shapes["muffler"] = box.call(-0.4, float(h.z0) + 0.42, 0.24, 0.5)
	_shapes["brakes"] = Rect2()

func _gui_input(ev: InputEvent) -> void:
	if not (ev is InputEventMouseMotion): return
	var was := hot; hot = ""
	if ev.position.x > LIST_X - 10.0:
		var i := int(floor(ev.position.y / ROW))
		if i >= 0 and i < rows.size(): hot = rows[i][0]
	else:
		var best := INF
		for k in _shapes:
			var r: Rect2 = _shapes[k].grow(3.0)
			if r.has_point(ev.position) and r.get_area() < best: best = r.get_area(); hot = k
	if hot != was: queue_redraw()

func _col(r: Array) -> Color:
	return UiTheme.bad() if String(r[2]) == "missing" else UiTheme.condition(float(r[3]))

func _round(r: Rect2, rad: float) -> PackedVector2Array:
	var out := PackedVector2Array()
	for q in [[r.position + Vector2(rad, rad), PI], [Vector2(r.end.x - rad, r.position.y + rad), PI * 1.5], [r.end - Vector2(rad, rad), 0.0], [Vector2(r.position.x + rad, r.end.y - rad), PI * 0.5]]:
		for i in 7: out.append(q[0] + Vector2.from_angle(float(q[1]) + PI * 0.5 * i / 6.0) * rad)
	return out

func _draw() -> void:
	var h: Dictionary = car.hull; var len_ := (float(h.z1) - float(h.z0)) * _k; var wd := float(h.hw) * 2.0 * _k; var pt = car.parts
	var state := {}
	for r in rows: state[r[0]] = r
	# ---- the plan
	for i in 4: _part("tire%d" % i, state)
	var body := _round(Rect2(_o + Vector2(-wd * 0.5, 0), Vector2(wd, len_)), 0.34 * _k)
	draw_colored_polygon(body, Color(0.105, 0.11, 0.105)); body.append(body[0]); draw_polyline(body, Color(UiTheme.INK, 0.55), 1.5, true)
	var line := Color(UiTheme.INK, 0.22); var y1 := (float(h.z1) - float(h.c1)) * _k; var y0 := (float(h.z1) - float(h.c0)) * _k
	draw_polyline(PackedVector2Array([_o + Vector2(-wd * 0.42, y1), _o + Vector2(-wd * 0.36, y1 * 0.12), _o + Vector2(wd * 0.36, y1 * 0.12), _o + Vector2(wd * 0.42, y1)]), line, 1.2, true)
	var roof := _round(Rect2(_o + Vector2(-wd * 0.37, y1 + 0.5 * _k), Vector2(wd * 0.74, maxf(8.0, minf(y0, len_ - 4.0) - y1 - 0.5 * _k - (0.4 * _k if pt.panes.has("rear") else 0.0)))), 0.1 * _k)
	roof.append(roof[0]); draw_polyline(roof, line, 1.2, true)
	if y0 < len_ - 0.4 * _k: draw_polyline(PackedVector2Array([_o + Vector2(-wd * 0.4, y0 + 6.0), _o + Vector2(-wd * 0.38, len_ - 0.12 * _k), _o + Vector2(wd * 0.38, len_ - 0.12 * _k), _o + Vector2(wd * 0.4, y0 + 6.0)]), line, 1.2, true)
	for k in ["muffler", "engine", "radiator", "belt", "battery", "plugs", "oil", "pane_front", "pane_rear", "pane_fl", "pane_fr", "pane_rl", "pane_rr", "lamp_l", "lamp_r"]: _part(k, state)
	# ---- the list
	var w := size.x - LIST_X; var y := 0.0
	for r in rows:
		if r[0] == hot: draw_rect(Rect2(LIST_X - 10.0, y, w + 10.0, ROW), Color(1, 1, 1, 0.055))
		var c := _col(r)
		draw_rect(Rect2(LIST_X - 10.0, y + 4.0, 2.0, ROW - 8.0), c)
		UiKit.text(self, "body", Vector2(LIST_X, y + 3.0), r[1], 15, UiTheme.INK if r[0] != hot else UiTheme.ACCENT2)
		UiKit.text(self, "body", Vector2(LIST_X + 190.0, y + 3.0), String(r[2]), 15, c)
		UiKit.bar(self, Rect2(size.x - 96.0, y + ROW * 0.5 - 2.0, 90.0, 4.0), clampf(float(r[3]) / 100.0, 0.0, 1.0), c, Color(1, 1, 1, 0.07))
		y += ROW
	# ---- what it comes to
	draw_line(Vector2(0, size.y - 44.0), Vector2(size.x, size.y - 44.0), UiTheme.LINE, 1.0)
	var say := ""
	if hot != "": say = String(HOW.get(Parts.kind(hot), ""))
	else:
		var no: Array = []
		if car.condition <= 0.0: no.append("The engine is done for.")
		if not (car.keys or car.hotwired): no.append("There are no keys in it.")
		if pt.why() != "": no.append(pt.why())
		if not pt.on_wheels(): no.append("It wants all four wheels.")
		if car.fuel <= 0.01: no.append("The tank is empty.")
		say = "It should start and drive." if no.is_empty() else " ".join(no)
	UiKit.text(self, "body", Vector2(0, size.y - 32.0), say, 16, UiTheme.INK if hot != "" else (UiTheme.good() if say.begins_with("It should") else UiTheme.warn()))
	UiKit.text(self, "body", Vector2(0, size.y - 32.0), "Fuel %d%%" % int(round(car.fuel * 100.0)), 16, UiTheme.condition(car.fuel * 160.0), HORIZONTAL_ALIGNMENT_RIGHT, size.x)

func _part(k: String, state: Dictionary) -> void:
	if not _shapes.has(k) or not state.has(k): return
	var r: Rect2 = _shapes[k]; var c := _col(state[k]); var gone := String(state[k][2]) in ["missing", "broken"]; var lit := hot == k or (hot == "brakes" and k.begins_with("tire"))
	if k == "coolant": return
	var shape := _round(r, minf(4.0, minf(r.size.x, r.size.y) * 0.4))
	if gone:
		draw_colored_polygon(shape, Color(c, 0.1))
	else: draw_colored_polygon(shape, Color(c.darkened(0.25), 0.9 if lit else (0.35 if k == "engine" else 0.62)))
	shape.append(shape[0]); draw_polyline(shape, Color(c.lightened(0.25) if lit else c, 1.0), 2.0 if lit else 1.2, true)
	if gone:
		draw_line(r.position, r.end, Color(c, 0.8), 1.2, true); draw_line(Vector2(r.end.x, r.position.y), Vector2(r.position.x, r.end.y), Color(c, 0.8), 1.2, true)
