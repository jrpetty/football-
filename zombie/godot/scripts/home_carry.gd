extends Node3D
## Furniture in both arms. Lifting it takes it out of the house; it hangs just above the floor in front of the player,
## turns with the wheel, and comes down with a thump where it fits. The right button puts it back where it was.

const U := preload("res://scripts/sys_util.gd")
const T := preload("res://scripts/home_text.gd")

var home
var game
var held = null                     # {kind, inv, st, label, kind_id, home (its old Transform3D), node, yaw, ok, at}
var _why := ""
var _red: StandardMaterial3D
var _bob := 0.0
var _shown_ok := true

func _ready() -> void:
	_red = StandardMaterial3D.new(); _red.albedo_color = Color(0.9, 0.16, 0.1, 0.34); _red.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; _red.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED

func busy() -> bool: return held != null

func model(kind: String) -> Node3D:
	var sc: PackedScene = load("res://assets/models/props/%s.glb" % kind)
	var n: Node3D = sc.instantiate() if sc != null else Node3D.new()
	Mats.apply(n)
	return n

func lift(f) -> void:
	var heavy := int(T.APART[f.kind].heavy)
	home._busy("Getting a grip on it…", 0.7 + heavy * 0.5, func() -> void:
		if f.gone: return
		var inv = null; var label := ""; var kid := ""
		if f.cont != null: inv = game.world.container_inv(f.cont); label = String(f.cont.label); kid = String(f.cont.get("kind_id", ""))
		var st: Dictionary = {}
		for k in f.st:
			if not String(k).begins_with("_"): st[k] = f.st[k]
		st.erase("water")
		held = {"kind": f.kind, "inv": inv, "st": st, "label": label, "kind_id": kid, "home": Transform3D(f.basis, f.pos), "node": model(f.kind), "yaw": f.basis.get_euler().y - game.player.yaw, "ok": false, "at": f.pos, "size": f.size, "heavy": heavy}
		held["gear"] = home.dress.rows(f); home.dress.ride(held.gear, held.node)
		home.remove_fix(f, false)
		add_child(held.node); held.node.transform = held.home; _shown_ok = true
		game.player.gain_xp("strength", 2.0 * heavy, game.game_min)
		Sfx.play("pickup"); game.make_noise(game.player.pos, 6.0))

func target() -> Dictionary:
	return {"t": 0.0, "key": "carry", "title": String(T.APART[held.kind].name), "note": _why if not held.ok else "Wheel turns it  ·  right button puts it back", "prompt": "[E]  Set it down" if held.ok else _why, "act": func() -> void: put_down()}

func input(ev: InputEvent) -> bool:
	if held == null: return false
	if ev is InputEventMouseButton and ev.pressed:
		match ev.button_index:
			MOUSE_BUTTON_WHEEL_UP: held.yaw = float(held.yaw) + PI / 12.0
			MOUSE_BUTTON_WHEEL_DOWN: held.yaw = float(held.yaw) - PI / 12.0
			MOUSE_BUTTON_LEFT: put_down()
			MOUSE_BUTTON_RIGHT: put_back()
			_: return false
		return true
	return false

func put_down() -> void:
	if held == null: return
	if not held.ok:
		game.hud.notify(_why, "bad"); Sfx.play("ui_error"); return
	var h = held; held = null; game.player.load_slow = 1.0
	var from: Vector3 = h.node.position
	h.node.queue_free()
	var f = settle(h.kind, Transform3D(Basis(Vector3.UP, float(h.turn)), h.at), h.inv, h.st, h.label, h.kind_id, h.gear)
	f.node.position = Vector3(h.at.x, from.y, h.at.z)
	var tw := create_tween(); tw.tween_property(f.node, "position:y", h.at.y, 0.13).set_trans(Tween.TRANS_QUAD).set_ease(Tween.EASE_IN)
	tw.tween_callback(func() -> void:
		Sfx.play("build_place", {"pos": f.pos}); home._dust(f); game.make_noise(f.pos, 5.0 + int(h.heavy) * 3.0); game.player.cam_shake = maxf(game.player.cam_shake, 0.1 * int(h.heavy)))

func put_back() -> void:
	if held == null: return
	var h = held; held = null; game.player.load_slow = 1.0; h.node.queue_free()
	settle(h.kind, h.home, h.inv, h.st, h.label, h.kind_id, h.gear); Sfx.play("build_place")

## a piece of furniture standing in the world for real: model, collision, container, bed
func settle(kind: String, t: Transform3D, inv, st: Dictionary, label := "", kind_id := "", gear := []):
	home._placed_n += 1
	var f = home._add(-home._placed_n, kind, t)
	f.st = st
	f.node = model(kind); add_child(f.node); f.node.transform = t
	f.box = _collide(f)
	home.dress.attach(f, gear)
	if inv != null:
		var c := {"id": 900000 + home._placed_n, "kind": "container", "kind_id": kind_id, "label": label, "pos_v": f.pos + Vector3(0, f.size.y * 0.5, 0), "half_v": Vector3((f.mx.x - f.mn.x) * 0.5, f.size.y * 0.5, (f.mx.z - f.mn.z) * 0.5), "pos": [f.pos.x, f.pos.y, f.pos.z], "building": f.b, "inv": inv, "searched": true, "aged": game.game_min}
		game.world.containers.append(c); f.cont = c; home.by_cont[int(c.id)] = f
	if kind in ["bed", "hospital_bed"]:
		var sl = U.mod(game, "sys_sleep")
		if sl != null:
			var k := Vector2i(int(floor(f.pos.x / sl.CELL)), int(floor(f.pos.z / sl.CELL)))
			if not sl.beds.has(k): sl.beds[k] = []
			sl.beds[k].append({"min": f.mn, "max": f.mx, "hospital": kind == "hospital_bed"})
	return f

func _collide(f) -> Array:
	var ux: Vector3 = f.basis.x.normalized(); var uz: Vector3 = f.basis.z.normalized()
	if absf(ux.x) > 0.985 or absf(ux.z) > 0.985:
		return [WorldData.add_box(f.mn, f.mx, "furniture")]
	var hx: float = f.size.x * 0.5; var hz: float = f.size.z * 0.5
	var long_x := hx >= hz; var r := minf(hx, hz); var half := maxf(hx, hz) - r; var axis := ux if long_x else uz
	var n := maxi(1, int(ceil(half / maxf(r, 0.05))) + 1); var out: Array = []
	for i in n:
		var k := 0.0 if n == 1 else lerpf(-half, half, i / float(n - 1))
		var c = WorldData.add_circle(f.pos.x + axis.x * k, f.pos.z + axis.z * k, r, f.size.y, null, r > 0.25)
		c.kind = "prop"; c.y0 = f.pos.y - 0.2; c.y1 = f.pos.y + f.size.y; out.append(c)
	return out

## "" when it can stand there
func _fits(at: Vector3, yaw: float, size: Vector3) -> String:
	var b := Basis(Vector3.UP, yaw)
	var hx := size.x * 0.5 - 0.03; var hz := size.z * 0.5 - 0.03
	var lo := INF; var hi := -INF
	for c in [Vector3(hx, 0, hz), Vector3(-hx, 0, hz), Vector3(hx, 0, -hz), Vector3(-hx, 0, -hz)]:
		var q: Vector3 = at + b * c; var y: float = WorldData.ground_y(q.x, q.z, at.y + 0.5)
		lo = minf(lo, y); hi = maxf(hi, y)
		if WorldData.water_depth(q.x, q.z) > 0.05: return "Not in the water"
	if hi - lo > 0.3: return "The ground is too uneven here"
	var ex := absf(b.x.x) * hx + absf(b.z.x) * hz; var ez := absf(b.x.z) * hx + absf(b.z.z) * hz
	for o in WorldData.query(at.x - ex, at.z - ez, at.x + ex, at.z + ez):
		if o is WorldData.Box:
			if (o.solid or String(o.tag) == "door") and o.max.y > at.y + 0.12 and o.min.y < at.y + size.y:
				# the footprint may be turned: test the corners of each against the other
				if _over(at, b, hx, hz, o): return "A doorway has to stay clear" if String(o.tag) == "door" else "Something is in the way"
		else:
			var d: Vector3 = b.inverse() * Vector3(o.x - at.x, 0, o.z - at.z)
			if Vector2(maxf(absf(d.x) - hx, 0.0), maxf(absf(d.z) - hz, 0.0)).length() < o.r: return "Something is in the way"
	var pl: Vector3 = b.inverse() * (game.player.pos - at)
	if absf(pl.x) < hx + 0.3 and absf(pl.z) < hz + 0.3: return "You are standing in the way"
	return ""

func _over(at: Vector3, b: Basis, hx: float, hz: float, o) -> bool:
	var oc := Vector2((o.min.x + o.max.x) * 0.5, (o.min.z + o.max.z) * 0.5); var oh := Vector2((o.max.x - o.min.x) * 0.5, (o.max.z - o.min.z) * 0.5)
	var d := oc - Vector2(at.x, at.z)
	var ax := Vector2(b.x.x, b.x.z); var az := Vector2(b.z.x, b.z.z)
	for n in [Vector2(1, 0), Vector2(0, 1), ax, az]:
		var ra: float = absf(ax.dot(n)) * hx + absf(az.dot(n)) * hz; var rb: float = absf(n.x) * oh.x + absf(n.y) * oh.y
		if absf(d.dot(n)) >= ra + rb: return false
	return true

func update(dt: float, _ui_open: bool) -> void:
	if held == null: return
	var p = game.player
	p.load_slow = [1.0, 0.9, 0.72, 0.52][int(held.heavy)] + p.level("strength") * 0.02
	var fwd := Vector3(-sin(p.yaw), 0, -cos(p.yaw))
	held["turn"] = p.yaw + float(held.yaw)
	var near_wall := absf(fposmod(float(held.turn) + PI / 4.0, PI / 2.0) - PI / 4.0)
	if near_wall < 0.09: held.turn = roundf(float(held.turn) / (PI / 2.0)) * PI / 2.0      # a nudge square to the walls
	var b := Basis(Vector3.UP, float(held.turn)); var l: Vector3 = b.inverse() * fwd
	var half: float = absf(l.x) * held.size.x * 0.5 + absf(l.z) * held.size.z * 0.5
	var best := Vector3.ZERO; _why = ""
	# as far out as the view points, coming closer until it fits
	var far := clampf(1.6 + p.pitch * 1.4, 0.5, 1.7) + half
	for k in 5:
		var at: Vector3 = p.pos + fwd * maxf(half + 0.42, far - k * 0.22); at.y = WorldData.ground_y(at.x, at.z, p.pos.y + 0.5)
		if k == 0: best = at
		var why := _fits(at, float(held.turn), held.size)
		if absf(at.y - p.pos.y) > 0.9: why = "Out of reach"
		if why == "": best = at; _why = ""; break
		if k == 0: _why = why
	held.at = best; held.ok = _why == ""
	_bob += p.speed * dt * 2.1
	var n: Node3D = held.node
	var want := best + Vector3(0, 0.16 + absf(sin(_bob)) * 0.045, 0)
	n.position = n.position.lerp(want, 1.0 - exp(-dt * 14.0))
	n.quaternion = n.quaternion.normalized().slerp(Quaternion(Vector3.UP, float(held.turn)), 1.0 - exp(-dt * 14.0))
	if held.ok != _shown_ok:
		_shown_ok = held.ok
		for m in n.find_children("*", "MeshInstance3D", true, false): m.material_overlay = null if held.ok else _red

func save() -> Array:
	var out: Array = []
	for f in home.fixtures:
		if f.i >= 0: continue
		out.append(_row(f.kind, Transform3D(f.basis, f.pos), f.cont.inv if f.cont != null else null, f.st, f.cont.label if f.cont != null else "", f.cont.kind_id if f.cont != null else "", home.dress.rows(f)))
	if held != null: out.append(_row(held.kind, held.home, held.inv, held.st, held.label, held.kind_id, held.gear))
	return out

func _row(kind: String, t: Transform3D, inv, st: Dictionary, label: String, kid: String, gear: Array) -> Dictionary:
	var s := {}
	for k in st:
		if not String(k).begins_with("_"): s[k] = st[k]
	return {"k": kind, "p": [t.origin.x, t.origin.y, t.origin.z], "r": t.basis.get_euler().y, "s": s, "l": label, "c": kid, "i": inv.to_rows() if inv != null else null, "g": gear}

func restore(rows: Array) -> void:
	held = null
	for r in rows:
		var inv = null
		if r.get("i") != null:
			var info = game.world.container_caps.get(String(r.c), {})
			inv = Inventory.new(float(info.get("cap", 30.0)) if info is Dictionary else 30.0); inv.load_rows(r.i)
		settle(String(r.k), Transform3D(Basis(Vector3.UP, float(r.r)), Vector3(r.p[0], r.p[1], r.p[2])), inv, r.s, String(r.l), String(r.c), r.get("g", []))
