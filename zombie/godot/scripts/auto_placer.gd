extends Node3D
## Setting machines down and laying lines: the ghost on the 2 m grid, whether it may stand there and why not, a preview
## of the wire it will hang on, and for conveyors the drag from one end to the other with the heights worked out so that
## it follows the ground. sys_placer.gd's aiming is used; the bar at the bottom says the rest.

const U := preload("res://scripts/sys_util.gd")
const D := preload("res://scripts/auto_defs.gd")
const REACH := 15.0
const MAX_RUN := 24
const CLIMB := 0.95                    # how much a stretch may rise

var auto                               # sys_auto.gd
var game: get = _game
var active := false
var strip := false                     # taking down instead of putting up
var selected := ""
var rot := 0
var valid := false
var reason := ""
var target := {}                       # {type, c, rot} or {type, run: [...]}
var from = null                        # where a line starts, once clicked: {t, din or null, h or null}
var turn_first := false

var _ghost: Node3D
var _ok: StandardMaterial3D
var _bad: StandardMaterial3D
var _was_ok := true
var _pending := {}
var _tick := 0.0
var _check_t := 0.0
var _sig := ""
var _bar: PanelContainer
var _box: VBoxContainer
var _bar_sig := ""
var _lines: MeshInstance3D
var _pieces: Array = []
var _hover = null
var _lit: StandardMaterial3D
var _marks: Array = []

func _game(): return auto.game

func _ready() -> void:
	_ok = _mat(Color(0.32, 0.8, 0.95, 0.42)); _bad = _mat(Color(1.0, 0.24, 0.2, 0.42)); _lit = _mat(Color(1.0, 0.45, 0.2, 0.35))
	_lines = MeshInstance3D.new(); _lines.mesh = ImmediateMesh.new(); _lines.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	var lm := _mat(Color.WHITE); lm.vertex_color_use_as_albedo = true; lm.no_depth_test = true; _lines.material_override = lm; add_child(_lines)
	var layer := CanvasLayer.new(); layer.layer = 4; add_child(layer)
	_bar = PanelContainer.new()
	_bar.anchor_left = 0.5; _bar.anchor_right = 0.5; _bar.anchor_top = 1.0; _bar.anchor_bottom = 1.0
	_bar.offset_top = -88; _bar.offset_bottom = -88; _bar.offset_left = 0; _bar.offset_right = 0
	_bar.grow_horizontal = Control.GROW_DIRECTION_BOTH; _bar.grow_vertical = Control.GROW_DIRECTION_BEGIN
	_bar.mouse_filter = Control.MOUSE_FILTER_IGNORE; _bar.visible = false
	_box = VBoxContainer.new(); _box.add_theme_constant_override("separation", 4); _box.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_bar.add_child(_box); layer.add_child(_bar)

static func _mat(c: Color) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.albedo_color = c; m.cull_mode = BaseMaterial3D.CULL_DISABLED
	return m

func _process(_dt: float) -> void:
	if auto == null or game == null: return
	var show_: bool = active and game.state == "play" and not game.hud.is_open()
	if _bar.visible != show_: _bar.visible = show_
	if not show_ and _lines.visible: _hide_all()

func _hide_all() -> void:
	_lines.visible = false
	if _ghost != null: _ghost.visible = false
	for p in _pieces: p.visible = false

# ------------------------------------------------------------------ in and out of it
func select(type: String) -> void:
	_leave_others(); _clear()
	selected = type; active = true; strip = false; _bar_sig = ""; from = null
	if not is_line():
		_ghost = auto.models.dummy(type); _paint(_ghost, _ok); _was_ok = true; _ghost.visible = false; add_child(_ghost)

func start_strip() -> void:
	_leave_others(); _clear()
	selected = ""; active = true; strip = true; _bar_sig = ""

func _leave_others() -> void:
	var sb = U.mod(game, "sys_build")
	if sb != null: sb.placer.set_active(false)
	var town = U.mod(game, "sys_town")
	if town != null and town.get("placer") != null: town.placer.stop()

func stop() -> void:
	if not active: return
	active = false; strip = false
	_clear()
	if not _pending.is_empty() and game.action != null: game.cancel_action()
	_pending = {}

func is_line() -> bool: return auto.defs.has(selected) and auto.defs[selected].has("speed")

func _clear() -> void:
	if _ghost != null: _ghost.queue_free()
	_ghost = null; target = {}; valid = false; reason = ""; from = null; _sig = ""; _check_t = 0.0
	for p in _pieces: p.queue_free()
	_pieces.clear(); _light(null)
	(_lines.mesh as ImmediateMesh).clear_surfaces()

func _paint(n: Node, mat: Material) -> void:
	if n is MeshInstance3D:
		n.material_override = mat; n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	for c in n.get_children(): _paint(c, mat)

func _overlay(n: Node, mat: Material) -> void:
	if n is MeshInstance3D: n.material_overlay = mat
	for c in n.get_children(): _overlay(c, mat)

func _light(m) -> void:
	if _hover == m: return
	if _hover != null and _hover.vis != null: _overlay(_hover.vis, null)
	_hover = m
	if m != null and m.vis != null: _overlay(m.vis, _lit)
	_bar_sig = ""

func input(ev: InputEvent) -> bool:
	if not active or game.state != "play" or game.hud.is_open(): return false
	if not ((ev is InputEventKey or ev is InputEventMouseButton) and ev.pressed and not ev.is_echo()): return false
	if Settings.is_action(ev, "rotate"):
		if is_line() and from != null: turn_first = not turn_first
		else: rot = (rot + 1) % 4
		_check_t = 0.0; _sig = ""; Sfx.play("ui_click"); return true
	if Settings.is_action(ev, "dismantle"):
		if strip: stop()
		else: start_strip()
		Sfx.play("ui_click"); return true
	if (ev is InputEventKey and ev.physical_keycode == KEY_ESCAPE) or Settings.is_action(ev, "pause"):
		_back(); return true
	if Input.mouse_mode == Input.MOUSE_MODE_CAPTURED:
		if Settings.is_action(ev, "attack"):
			click(); return true
		if Settings.is_action(ev, "aim"):
			_back(); return true
	return false

func _back() -> void:
	Sfx.play("ui_close")
	if from != null:
		from = null; _sig = ""; _check_t = 0.0
	else: stop()

func frame(dt: float, ui_open: bool) -> void:
	if not active: return
	var sb = U.mod(game, "sys_build")
	if sb != null and sb.placer.active:
		stop(); return
	if not _pending.is_empty():
		if game.action == null: _pending = {}
		else:
			_tick -= dt
			if _tick <= 0.0:
				_tick = 0.42; Sfx.play("build_hammer", {"pos": _pending.at, "volume": 0.8})
	if ui_open or game.player.sleeping: return
	if _pending.is_empty():
		if strip: _aim_strip()
		else: _aim(dt)
	_update_bar()

# ------------------------------------------------------------------ aiming
func aimed():
	var sb = U.mod(game, "sys_build")
	return sb.placer.aim_point(game.player.eye(), game.player.forward(), REACH) if sb != null else null

func _aim_strip() -> void:
	var hit: Dictionary = WorldData.raycast(game.player.eye(), game.player.forward(), 5.0)
	var m = null
	if hit.obj is WorldData.Box and hit.obj.ref is Dictionary and String(hit.obj.ref.get("kind", "")) == "auto": m = auto.by_id(int(hit.obj.ref.id))
	_light(m); valid = m != null

func _aim(dt: float) -> void:
	_check_t -= dt
	var p = aimed()
	var looked = null
	if is_line():
		var hit: Dictionary = WorldData.raycast(game.player.eye(), game.player.forward(), REACH)
		if hit.obj is WorldData.Box and hit.obj.ref is Dictionary and String(hit.obj.ref.get("kind", "")) == "auto": looked = auto.by_id(int(hit.obj.ref.id))
		if looked != null: p = game.player.eye() + game.player.forward() * float(hit.t)
	if p == null:
		_hide_all(); valid = false; target = {}; _sig = ""; return
	if not is_line():
		var h := D.half(selected, rot)
		var flat := Vector3(p.x - game.player.pos.x, 0, p.z - game.player.pos.z)
		if flat.length() > 0.1 and h.x > 1.5: p += flat.normalized() * (minf(h.x, h.y) - 1.0)
	var sig := "%d %d %d %s %s" % [int(floor(p.x)), int(floor(p.z)), rot, turn_first, looked]
	if sig == _sig and _check_t > 0.0: return
	_sig = sig; _check_t = 0.2
	if is_line(): _aim_line(p, looked)
	else:
		target = target_for(selected, p, rot)
		reason = check(selected, target.c, target.rot, game.player.inv); valid = reason == ""
		var g: Vector2 = auto.ground(selected, target.c, target.rot)
		_ghost.position = Vector3(target.c.x, g.y, target.c.y); _ghost.rotation.y = target.rot * PI / 2.0; _ghost.visible = true
		if valid != _was_ok: _was_ok = valid; _paint(_ghost, _ok if valid else _bad)
		_guides(selected, target.c, target.rot, g.y)

func target_for(type: String, p: Vector3, r: int) -> Dictionary:
	if type in ["rig", "beam_rig"]:
		var o = auto.prospect.near(p.x, p.z, 5.5)
		if o != null: return {"type": type, "c": Vector2(o.x, o.z), "rot": r}
	return {"type": type, "c": D.centre_for(type, p, r), "rot": r}

## the wire it would hang on, and arrows where goods go in and come out
func _guides(type: String, c: Vector2, r: int, y: float) -> void:
	var im: ImmediateMesh = _lines.mesh
	im.clear_surfaces(); _lines.visible = true; _marks.clear()
	var def: Dictionary = auto.defs[type]
	for pair in [["in", Color(0.4, 0.75, 1.0, 0.85), false], ["out", Color(1.0, 0.72, 0.25, 0.9), true]]:
		for col in def[pair[0]]:
			var t := D.port_tile(type, c, r, int(col), pair[2]); var q := D.mid(t); var d := D.dir_of(r)
			var base := Vector3(q.x, y + D.PORT_H + 0.06, q.y) + Vector3(d.x, 0, d.y) * (1.25 if pair[2] else -2.05)
			_arrow(im, base, Vector3(d.x, 0, d.y), pair[1])
	if not def.has("wire"): return
	var w: Array = def.wire; var h := D.turn(float(w[0]), float(w[2]), r); var at := Vector3(c.x + h.x, y + float(w[1]), c.y + h.y)
	if type == "pole":
		for m in auto.works:
			if auto.power.wants_wire(m) and m.net < 0 and auto.power.pole_for(m.cx, m.cz, m.type, m.rot, [{"cx": c.x, "cz": c.y}] ) != null: _strand(im, at, auto.power.hook(m))
			elif m.type == "pole" and at.distance_to(auto.power.hook(m)) <= auto.power.POLE_POLE: _strand(im, at, auto.power.hook(m))
	elif float(def.draw) > 0.0 or float(def.supply) > 0.0 or def.has("cap"):
		var p = auto.power.pole_for(c.x, c.y, type, r)
		if p != null: _strand(im, at, auto.power.hook(p))

func _strand(im: ImmediateMesh, a: Vector3, b: Vector3) -> void:
	im.surface_begin(Mesh.PRIMITIVE_LINE_STRIP)
	for i in 13:
		var t := i / 12.0
		im.surface_set_color(Color(0.45, 0.85, 1.0, 0.9)); im.surface_add_vertex(a.lerp(b, t) - Vector3(0, a.distance_to(b) * 0.05 * 4.0 * t * (1.0 - t), 0))
	im.surface_end()

func _arrow(im: ImmediateMesh, p: Vector3, d: Vector3, c: Color) -> void:
	var s := Vector3(-d.z, 0, d.x)
	im.surface_begin(Mesh.PRIMITIVE_TRIANGLES)
	for k in 2:
		var q := p + d * k * 0.34
		for v in [q - s * 0.3, q + d * 0.3, q - d * 0.02 - s * 0.0 + d * 0.14, q + s * 0.3, q + d * 0.14, q + d * 0.3]:
			im.surface_set_color(c); im.surface_add_vertex(v)
	im.surface_end()

# ------------------------------------------------------------------ lines
## where a line would begin or end for something looked at: a machine's free mouth, the end of another line
func _port_near(m, p: Vector3, out: bool):
	if m == null or m.belt: return null
	var best = null; var bd := INF
	var c := Vector2(m.cx, m.cz)
	var list: Array = []
	if m.type == "splitter" and out: list = [m.dir, Vector2i(-m.dir.y, m.dir.x), Vector2i(m.dir.y, -m.dir.x)]
	elif m.type == "merger" and not out: list = [m.dir, Vector2i(-m.dir.y, m.dir.x), Vector2i(m.dir.y, -m.dir.x)]
	elif m.type in ["splitter", "merger"]: list = [m.dir]
	for d in list:
		var t: Vector2i = m.tiles[0] + (d if out else -d)
		if auto.tiles.has(t): continue
		var q := D.mid(t).distance_squared_to(Vector2(p.x, p.z))
		if q < bd: bd = q; best = {"t": t, "d": d, "h": m.y + D.PORT_H}
	if not list.is_empty(): return best
	for col in m.def["out" if out else "in"]:
		var t: Vector2i = D.port_tile(m.type, c, m.rot, int(col), out) + (m.dir if out else -m.dir)
		if auto.tiles.has(t): continue
		var q := D.mid(t).distance_squared_to(Vector2(p.x, p.z))
		if q < bd: bd = q; best = {"t": t, "d": m.dir, "h": m.y + D.PORT_H}
	return best

func start_at(p: Vector3, looked = null) -> Dictionary:
	var port = _port_near(looked, p, true)
	if port != null: return port
	var t := D.tile(p.x, p.z)
	if looked != null and looked.belt:
		t = looked.tiles[0] + looked.dir
		if not auto.tiles.has(t): return {"t": t, "d": looked.dir, "h": looked.h1}
	# next to a mouth, or carrying on from a line that ends here
	for d in [Vector2i(0, 1), Vector2i(1, 0), Vector2i(0, -1), Vector2i(-1, 0)]:
		var m = auto.tiles.get(t - d)
		if m == null: continue
		if m.belt:
			if m.dir == d: return {"t": t, "d": d, "h": m.h1}
		else:
			var q = _mouth(m, t, d, true)
			if q != null: return q
	return {"t": t, "d": null, "h": null}

func end_at(p: Vector3, looked = null) -> Dictionary:
	var port = _port_near(looked, p, false)
	if port != null: return port
	var t := D.tile(p.x, p.z)
	if looked != null and looked.belt and from != null:
		# joining another line from the side we come from
		var b := D.mid(from.t) - D.mid(looked.tiles[0])
		var d := Vector2i(-int(signf(b.x)), 0) if absf(b.x) > absf(b.y) else Vector2i(0, -int(signf(b.y)))
		if d == -looked.dir: d = Vector2i(looked.dir.y, looked.dir.x) if (Vector2(b).dot(Vector2(looked.dir.y, looked.dir.x)) < 0.0) else Vector2i(-looked.dir.y, -looked.dir.x)
		return {"t": looked.tiles[0] - d, "d": d, "h": looked.h0 if d == looked.dir else (looked.h0 + looked.h1) * 0.5}
	for d in [Vector2i(0, 1), Vector2i(1, 0), Vector2i(0, -1), Vector2i(-1, 0)]:
		var m = auto.tiles.get(t + d)
		if m == null: continue
		if m.belt:
			if m.dir == d and m.din == d: return {"t": t, "d": d, "h": m.h0}
		else:
			var q = _mouth(m, t, d, false)
			if q != null: return q
	return {"t": t, "d": null, "h": null}

func _mouth(m, t: Vector2i, d: Vector2i, out: bool):
	if m.type in ["splitter", "merger"]:
		var ok: bool = (d != -m.dir if m.type == "splitter" else d == m.dir) if out else (d == m.dir if m.type == "splitter" else d != -m.dir)
		return {"t": t, "d": d, "h": m.y + D.PORT_H} if ok else null
	if d != m.dir: return null
	for col in m.def["out" if out else "in"]:
		if D.port_tile(m.type, Vector2(m.cx, m.cz), m.rot, int(col), out) == (t - d if out else t + d): return {"t": t, "d": d, "h": m.y + D.PORT_H}
	return null

## the stretches from a to b: along one axis, then the other. {run: [{t, dir, din, h0, h1}], why}
func run_for(a: Dictionary, b: Dictionary, other := false) -> Dictionary:
	var ts: Array = [a.t]
	var dx: int = b.t.x - a.t.x; var dz: int = b.t.y - a.t.y
	var x_first := absi(dx) >= absi(dz)
	if b.d != null and dx != 0 and dz != 0: x_first = b.d.x == 0
	if a.d != null and dx != 0 and dz != 0: x_first = a.d.x != 0
	if other: x_first = not x_first
	var cur: Vector2i = a.t
	for leg in 2:
		var along_x := x_first == (leg == 0)
		for i in absi(dx if along_x else dz):
			cur += Vector2i(signi(dx), 0) if along_x else Vector2i(0, signi(dz))
			ts.append(cur)
	var n := ts.size()
	if n > MAX_RUN: return {"run": [], "why": "Too long to lay in one go (%d stretches at most)" % MAX_RUN}
	var dirs: Array = []
	for i in n: dirs.append(ts[i + 1] - ts[i] if i < n - 1 else (b.d if b.d != null else (ts[i] - ts[i - 1] if n > 1 else (a.d if a.d != null else D.dir_of(rot)))))
	var why := ""
	var dins: Array = []
	for i in n: dins.append(dirs[i - 1] if i > 0 else (a.d if a.d != null else dirs[0]))
	for i in n:
		if dins[i] == -dirs[i]: why = "It would have to double back on itself"
	# heights of the n + 1 edges between stretches
	var need: Array = []; var h: Array = []
	for i in n + 1:
		var q := D.mid(ts[mini(i, n - 1)]) + (Vector2(dirs[n - 1]) if i == n else -Vector2(dins[i]))
		need.append(WorldData.ground_y(q.x, q.y)); h.append(need[i] + D.PORT_H)
	for i in n:                                # nor may the ground come through the middle
		var c := D.mid(ts[i]); var g := WorldData.ground_y(c.x, c.y) + 0.52
		need[i] = maxf(need[i] + 0.5, g if i < n else 0.0); need[i + 1] = maxf(need[i + 1] + (0.5 if i == n - 1 else 0.0), g)
	var bends := func() -> void:
		if a.h != null and dins[0] != dirs[0]: h[1] = a.h
		if b.h != null and dins[n - 1] != dirs[n - 1]: h[n - 1] = b.h
		for i in n:
			if dins[i] != dirs[i]:
				var top: float = maxf(h[i], h[i + 1]); h[i] = top; h[i + 1] = top
	# ease the small bumps out, then hold every rule at once
	for k in 3:
		var c := h.duplicate()
		for i in range(1, n): h[i] = maxf(need[i], c[i - 1] * 0.25 + c[i] * 0.5 + c[i + 1] * 0.25)
	for k in 40:
		if a.h != null: h[0] = a.h
		if b.h != null: h[n] = b.h
		bends.call()
		for i in range(1, n + 1): h[i] = maxf(h[i], h[i - 1] - CLIMB)
		for i in range(n - 1, -1, -1): h[i] = maxf(h[i], h[i + 1] - CLIMB)
	if why == "" and ((a.h != null and absf(h[0] - a.h) > 0.02) or (b.h != null and absf(h[n] - b.h) > 0.02)): why = "Too steep: it needs a longer run"
	if why == "":
		for i in n + 1:
			if h[i] < need[i] - 0.3: why = "The ground is in the way"
	var run: Array = []
	for i in n: run.append({"t": ts[i], "dir": dirs[i], "din": dins[i], "h0": h[i], "h1": h[i + 1]})
	return {"run": run, "why": why}

func _aim_line(p: Vector3, looked) -> void:
	var a: Dictionary
	var b: Dictionary
	if from == null:
		a = start_at(p, looked); b = {"t": a.t, "d": null, "h": null}
	else:
		a = from; b = end_at(p, looked)
	var r := run_for(a, b, turn_first and from != null)
	target = {"type": selected, "run": r.run, "from": a}
	reason = String(r.why)
	if reason == "": reason = check_run(selected, r.run, game.player.inv if from != null else null)
	valid = reason == ""
	_show_run(r.run)

func _show_run(run: Array) -> void:
	while _pieces.size() < run.size() * 2:
		var n := MeshInstance3D.new(); n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; add_child(n); _pieces.append(n)
	for i in _pieces.size(): _pieces[i].visible = i < run.size() * 2
	var fast := "2" if selected == "belt2" else ""
	for i in run.size():
		var s: Dictionary = run[i]
		var c := D.mid(s.t); var ax := D.turn(1.0, 0.0, D.rot_of(s.dir))
		var n: MeshInstance3D = _pieces[i * 2]
		n.mesh = auto.models.goods(("line" if s.din == s.dir else ("bend_l" if Vector2(s.din) == ax else "bend_r")) + fast); n.material_override = _ok if valid else _bad
		n.transform = Transform3D(Basis(Vector3(ax.x, 0, ax.y), Vector3.UP, Vector3(s.dir.x, (s.h1 - s.h0) * 0.5, s.dir.y)), Vector3(c.x, (s.h0 + s.h1) * 0.5, c.y))
		var g := WorldData.ground_y(c.x, c.y)
		n = _pieces[i * 2 + 1]; n.mesh = auto.models.goods("trestle"); n.material_override = _ok if valid else _bad
		n.transform = Transform3D(Basis(Vector3(ax.x, 0, ax.y), Vector3(0, maxf(0.2, (s.h0 + s.h1) * 0.5 - 0.13 - g), 0), Vector3(s.dir.x, 0, s.dir.y)), Vector3(c.x, g, c.y))
	var im: ImmediateMesh = _lines.mesh
	im.clear_surfaces(); _lines.visible = true
	for i in range(0, run.size(), 2):
		var s: Dictionary = run[i]; var c := D.mid(s.t)
		_arrow(im, Vector3(c.x, (s.h0 + s.h1) * 0.5 + 0.12, c.y) - Vector3(s.dir.x, 0, s.dir.y) * 0.3, Vector3(s.dir.x, 0, s.dir.y), Color(1.0, 0.75, 0.3, 0.95))

func check_run(type: String, run: Array, inv = null) -> String:
	if run.is_empty(): return "Nowhere to lay it"
	if not auto.unlocked(type): return locked_text(type)
	for s in run:
		var c := D.mid(s.t)
		if not WorldData.in_bounds(c.x, c.y): return "Too close to the edge of the valley"
		if WorldData.water_depth(c.x, c.y) > 0.25: return "Too deep in the water"
		if auto.tiles.has(s.t): return "The %s is in the way" % auto.tiles[s.t].name.to_lower()
		var g := WorldData.ground_y(c.x, c.y)
		if minf(s.h0, s.h1) - g > 4.5: return "Too high above the ground here"
		var w := Vector2(0.98, 0.98) if s.din != s.dir else (Vector2(0.97, 0.45) if s.dir.x != 0 else Vector2(0.45, 0.97))
		var mn := Vector3(c.x - w.x, g + 0.06, c.y - w.y); var mx := Vector3(c.x + w.x, maxf(s.h0, s.h1) + 0.5, c.y + w.y)
		var why := obstruction(mn, mx, null)
		if why != "": return why
		why = someone_in(mn, mx)
		if why != "": return why
	if inv != null and not auto.free_build:
		if not U.has_all(inv, run_cost(type, run.size())): return "Missing materials"
	return ""

func run_cost(type: String, n: int) -> Dictionary:
	var out := {}
	for k in auto.defs[type].cost: out[k] = int(auto.defs[type].cost[k]) * n
	return out

# ------------------------------------------------------------------ may it stand there
func locked_text(type: String) -> String:
	return "First: %s" % String(D.STEPS[int(auto.defs[type].step) - 1][1])

func check(type: String, c: Vector2, r: int, inv = null) -> String:
	var def: Dictionary = auto.defs[type]
	if not auto.unlocked(type): return locked_text(type)
	if not WorldData.in_bounds(c.x, c.y): return "Too close to the edge of the valley"
	var h := D.half(type, r)
	if type == "fence": h = Vector2(0.14, 0.96) if r & 1 else Vector2(0.96, 0.14)
	var big: bool = h.x > 1.5
	var o = null
	if type in ["rig", "beam_rig"]:
		o = auto.prospect.at(c.x, c.y)
		if o == null: return "It has to stand over a deposit"
		if not auto.prospect.workable(o): return "Nothing here for a hammer: only tar"
		if o.has("rig"): return "This deposit is being worked already"
	for t in D.tiles_of(type, c, r):
		if auto.tiles.has(t): return "The %s is in the way" % auto.tiles[t].name.to_lower()
	if type == "fence" and auto.edges.has(Vector2i(roundi(c.x), roundi(c.y))): return "There is a fence here already"
	var g: Vector2 = auto.ground(type, c, r)
	var most: float = 3.3 if o != null else (1.15 if big else (0.9 if type == "fence" else 0.75))
	if g.y - g.x > most: return "The ground is too uneven here"
	for i in 3:
		for j in 3:
			if WorldData.water_depth(c.x + (i - 1) * h.x, c.y + (j - 1) * h.y) > 0.08: return "Too close to the water"
	if big:
		for rd in WorldData.info.get("roads", []):
			var a := Vector2(float(rd.ax), float(rd.az)); var b := Vector2(float(rd.bx), float(rd.bz))
			for i in 5:
				for j in 5:
					var q := Vector2(c.x + (i * 0.5 - 1.0) * h.x, c.y + (j * 0.5 - 1.0) * h.y)
					if q.distance_to(Geometry2D.get_closest_point_to_segment(q, a, b)) < float(rd.w) * 0.5 + 0.1: return "Keep the road clear"
		var d := D.dir_of(r)
		for col in def.out:
			var q := D.mid(D.port_tile(type, c, r, int(col), true) + d)
			if WorldData.ground_y(q.x, q.y) > g.y + 0.62: return "The ground rises in front of its mouth — turn it round"
		for col in def["in"]:
			var q := D.mid(D.port_tile(type, c, r, int(col), false) - d)
			if WorldData.ground_y(q.x, q.y) > g.y + 0.62: return "The ground rises behind it — turn it round"
	var top := 1.0
	for s in def.solid: top = maxf(top, float(s[4]))
	var mn := Vector3(c.x - h.x + 0.1, g.x - 0.2, c.y - h.y + 0.1); var mx := Vector3(c.x + h.x - 0.1, g.y + top, c.y + h.y - 0.1)
	if type in ["pole", "floodlight"]: mn.x = c.x - 0.3; mx.x = c.x + 0.3; mn.z = c.y - 0.3; mx.z = c.y + 0.3
	if type == "fence": mn = Vector3(c.x - h.x, g.x, c.y - h.y); mx = Vector3(c.x + h.x, g.y + 1.9, c.y + h.y)
	var why := obstruction(mn, mx, o, g.y)
	if why != "": return why
	var town = U.mod(game, "sys_town")
	if town != null:
		for b in town.build.list:
			for s in b.slots:
				var p: Vector3 = s.pts[0]
				if p.x > mn.x - 0.45 and p.x < mx.x + 0.45 and p.z > mn.z - 0.45 and p.z < mx.z + 0.45: return "It would block the way into the %s" % String(b.name)
	why = someone_in(mn, mx)
	if why != "": return why
	if inv != null and not auto.free_build and not U.has_all(inv, def.cost): return "Missing materials"
	return ""

func obstruction(mn: Vector3, mx: Vector3, ore, floor_y := -INF) -> String:
	for o in WorldData.query(mn.x, mn.z, mx.x, mx.z):
		if o is WorldData.Box:
			var built: bool = o.ref is Dictionary and o.ref.get("built", false)
			if o.max.y <= (maxf(mn.y, floor_y) + 0.06 if built else mn.y) or o.min.y >= mx.y: continue
			if o.max.x <= mn.x or o.min.x >= mx.x or o.max.z <= mn.z or o.min.z >= mx.z: continue
			if o.ref is Dictionary and String(o.ref.get("kind", "")) in ["town", "auto"]: return "The %s is in the way" % String(o.ref.name).to_lower()
			return "Something is in the way"
		if o.y1 <= mn.y or o.y0 >= mx.y: continue
		var qx := clampf(o.x, mn.x, mx.x); var qz := clampf(o.z, mn.z, mx.z)
		if (o.x - qx) * (o.x - qx) + (o.z - qz) * (o.z - qz) >= o.r * o.r: continue
		match String(o.kind):
			"bush": continue
			"ore":
				if ore != null and int(o.ref) == ore.id: continue
				return "The outcrop is in the way"
			"tree": return "A tree is in the way — fell it first"
			"rock": return "A boulder is in the way"
			"log": return "A fallen log is in the way"
			"stump": return "A stump is in the way — chop it out"
		return "Something is in the way"
	return ""

func someone_in(mn: Vector3, mx: Vector3) -> String:
	if _in_rect(game.player.pos, mn, mx, 0.34): return "You are standing in the way"
	var town = U.mod(game, "sys_town")
	if town != null and town.people != null and town.people.anyone_in(mn, mx): return "Somebody is standing in the way"
	if game.zombies != null:
		for z in game.zombies._active:
			if String(z.state) != "dead" and _in_rect(z.pos, mn, mx, 0.36): return "One of the dead is in the way"
	return ""

static func _in_rect(p: Vector3, mn: Vector3, mx: Vector3, r: float) -> bool:
	var qx := clampf(p.x, mn.x, mx.x); var qz := clampf(p.z, mn.z, mx.z)
	return (p.x - qx) * (p.x - qx) + (p.z - qz) * (p.z - qz) < r * r and p.y < mx.y and p.y + 1.8 > mn.y

func clear_bushes(mn: Vector3, mx: Vector3) -> void:
	for o in WorldData.query(mn.x, mn.z, mx.x, mx.z):
		if o is WorldData.Circle and String(o.kind) == "bush": game.world.kill_veg(int(o.ref))

# ------------------------------------------------------------------ doing it
func click() -> void:
	if game.action != null: return
	if strip:
		if _hover == null: return
		var m = _hover
		_pending = {"at": m.centre() + Vector3(0, 1, 0)}
		game.start_action("Taking down the %s…" % m.name.to_lower(), 0.4 if m.belt else 0.8 + m.max_hp / 700.0, func() -> void:
			_pending = {}; _light(null); auto.dismantle(m), true)
		return
	if target.is_empty(): return
	if is_line():
		if from == null:
			if not valid: _refuse(); return
			from = target.from; turn_first = false; _sig = ""; Sfx.play("build_place", {"volume": 0.5}); return
		if not valid: _refuse(); return
		var run: Array = target.run; var type := selected
		var c := D.mid(run[0].t)
		_pending = {"at": Vector3(c.x, run[0].h0, c.y)}; _tick = 0.0
		game.start_action("Laying %d stretches of conveyor…" % run.size() if run.size() > 1 else "Laying a stretch of conveyor…", 0.5 + 0.1 * run.size(), func() -> void: finish_run(type, run), true)
		return
	reason = check(selected, target.c, target.rot, game.player.inv); valid = reason == ""
	if not valid: _refuse(); return
	var t := target.duplicate()
	_pending = {"at": Vector3(t.c.x, _ghost.position.y + 1.0, t.c.y)}; _tick = 0.0
	game.start_action("Putting up the %s…" % String(auto.defs[selected].name).to_lower(), (0.8 + float(auto.defs[selected].hp) / 700.0) * (1.0 - game.player.level("engineering") * 0.05), func() -> void: finish(t), true)

func _refuse() -> void:
	Sfx.play("ui_error"); game.hud.notify(reason + ".", "bad")

func finish(t: Dictionary):
	_pending = {}
	reason = check(t.type, t.c, t.rot, game.player.inv)
	if reason != "":
		_refuse(); return null
	var def: Dictionary = auto.defs[t.type]
	if not auto.free_build and not U.take_all(game.player.inv, def.cost): return null
	var h := D.half(t.type, t.rot)
	clear_bushes(Vector3(t.c.x - h.x, 0, t.c.y - h.y), Vector3(t.c.x + h.x, 0, t.c.y + h.y))
	var m = auto.put(t.type, t.c, t.rot)
	Sfx.play("machine_place", {"pos": m.centre() + Vector3(0, 1, 0)})
	if not auto.quiet: game.make_noise(game.player.pos, 16.0)
	game.player.gain_xp("engineering", 10.0 if h.x > 1.5 else 4.0, game.game_min)
	if h.x > 1.5 and game.get("fx") != null:
		for i in 6: game.fx.dust(Vector3(t.c.x + cos(i * 1.05) * h.x, m.y + 0.2, t.c.y + sin(i * 1.05) * h.y))
	_bar_sig = ""; _check_t = 0.0; _sig = ""
	if active and (not auto.free_build and not U.has_all(game.player.inv, def.cost)): stop()
	return m

func finish_run(type: String, run: Array) -> Array:
	_pending = {}
	reason = check_run(type, run, game.player.inv)
	if reason != "":
		_refuse(); return []
	if not auto.free_build and not U.take_all(game.player.inv, run_cost(type, run.size())): return []
	var out: Array = []
	for s in run:
		var c := D.mid(s.t)
		clear_bushes(Vector3(c.x - 1, 0, c.y - 1), Vector3(c.x + 1, 0, c.y + 1))
		out.append(auto.put(type, c, D.rot_of(s.dir), {"h0": s.h0, "h1": s.h1, "din": s.din}))
	auto.lines.cascade(out)
	if not auto.quiet: game.make_noise(game.player.pos, 12.0)
	game.player.gain_xp("engineering", minf(8.0, run.size()), game.game_min)
	from = null; _bar_sig = ""; _sig = ""
	return out

# ------------------------------------------------------------------ the bar
func _update_bar() -> void:
	var inv: Inventory = game.player.inv
	var n: int = target.run.size() if target.has("run") else 1
	var sig := "%s|%s|%s|%s|%s|%d|%s" % [selected, valid, reason, target.is_empty(), strip, n, _hover]
	if selected != "":
		for k in auto.defs[selected].cost: sig += "|%d" % inv.count(String(k))
	if sig == _bar_sig: return
	_bar_sig = sig
	for c in _box.get_children(): c.queue_free()
	var hud = game.hud
	if strip:
		_box.add_child(_mid(hud.label("Take down", 17)))
		_box.add_child(_mid(hud.label("Aim at a machine or a stretch of conveyor" if _hover == null else "%s  ·  back: %s" % [_hover.name, U.cost_text(auto.refund_of(_hover))], 14, Hud.DIM if _hover == null else Hud.INK)))
		_box.add_child(_mid(hud.label("%s take down   ·   %s / Esc leave" % [Settings.key_name("attack"), Settings.key_name("aim")], 12, Hud.DIM)))
		return
	var def: Dictionary = auto.defs[selected]
	_box.add_child(_mid(hud.label(String(def.name) + ("  ×%d" % n if n > 1 else ""), 17)))
	if not auto.free_build:
		var cc := CenterContainer.new(); cc.mouse_filter = Control.MOUSE_FILTER_IGNORE
		cc.add_child(U.cost_row(hud, inv, run_cost(selected, n) if is_line() else def.cost, 14, true)); _box.add_child(cc)
	var state := ""
	if target.is_empty(): state = "Aim at the ground within reach"
	elif not valid: state = reason
	elif is_line(): state = Settings.key_name("attack") + (" start the line here" if from == null else " lay it to here")
	else:
		state = Settings.key_name("attack") + " build"
		if selected in ["rig", "beam_rig"]:
			var o = auto.prospect.at(target.c.x, target.c.y)
			state += "   ·   %s: %d a minute" % [auto.prospect.title(o), int(60.0 * float(def.rate) * o.purity)]
		elif selected != "pole" and (float(def.draw) > 0.0 or float(def.supply) > 0.0) and auto.power.pole_for(target.c.x, target.c.y, selected, target.rot) == null: state += "   ·   no power pole within 10 m yet"
	_box.add_child(_mid(hud.label(state, 14, Hud.DIM if target.is_empty() else (Hud.GOOD if valid else Hud.BAD))))
	_box.add_child(_mid(hud.label("%s %s   ·   %s take down   ·   %s / Esc %s" % [Settings.key_name("rotate"), "other way round" if from != null else "rotate", Settings.key_name("dismantle"), Settings.key_name("aim"), "start again" if from != null else "leave"], 12, Hud.DIM)))

static func _mid(l: Label) -> Label:
	l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	return l
