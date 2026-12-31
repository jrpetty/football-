extends Node3D
## The town buildings themselves: putting them up, their collision and place in the nav grid, the spots people use in
## and around them, their lights, damage, repair and taking them down. sys_town.gd owns one of these.
## A building is a Dictionary {id, type, name, def, kind: "town", cx, cz, y, rot, hp, max_hp, destroyed, node, boxes,
## slots, inv?, water?, staffed, entry}. It carries `def` but not `built`: the dead take it for something to break, while
## sys_build.gd (which owns everything marked `built`) leaves it alone. The nav grid is shared with the wall pieces
## through sys_build's own bookkeeping, so either can go first and the grid comes back exactly.

const U := preload("res://scripts/sys_util.gd")
const Defs := preload("res://scripts/town_defs.gd")
const NAV_COST := 40
const RISER := 0.3
const LIGHTS := {"hub": [0.0, 2.35, 1.3], "shelter_house": [-0.55, 2.1, 1.75], "bunkhouse": [-0.22, 2.3, 2.3], "mess_hall": [0.1, 2.35, 0.2], "guard_post": [0.45, 3.1, 0.75],
	"lumber_yard": [-0.3, 2.5, -0.9], "workshop": [0.0, 2.6, -0.6], "lab": [0.0, 2.5, 3.3]}
## the lowest tread at the way in: [x, z of its front edge, top, width]
const STEPS := {"hub": [0.0, 2.38, 0.17, 1.4], "shelter_house": [-0.55, 1.95, 0.24, 1.0], "mess_hall": [0.0, 1.93, 0.3, 5.6], "workshop": [-0.15, 2.93, 0.12, 2.1]}

signal placed(b: Dictionary)
signal removed(b: Dictionary)

var game
var town
var list: Array = []
var _next := 1
var _by_id: Dictionary = {}
var _scenes: Dictionary = {}
var _slow := 0.0

func _exit_tree() -> void:
	clear()

func clear() -> void:
	for b in list.duplicate():
		remove(b)
	list.clear(); _by_id.clear(); _next = 1

func by_id(id: int):
	return _by_id.get(id)

func of(type: String) -> Array:
	var out: Array = []
	for b in list:
		if b.type == type: out.append(b)
	return out

func hub():
	for b in list:
		if b.type == "hub": return b
	return null

# ------------------------------------------------------------------ models
func make_model(type: String) -> Node3D:
	var path := "res://assets/models/%s.glb" % Defs.TYPES[type].model
	if not _scenes.has(path):
		_scenes[path] = load(path)
	var sc: PackedScene = _scenes[path]
	if sc == null:
		return Node3D.new()
	var n: Node3D = sc.instantiate()
	if type == "guard_post": _raise(n)
	Mats.apply(n)
	return n

## The lookout's roof was modelled 1.2 m above its floor: whoever stood watch had their head through the tin. Its posts
## are drawn out so that a tall person stands upright under it.
const ROOM := 0.9
const CUT := 2.95
var _raised: Dictionary = {}

func _raise(n: Node) -> void:
	if String(n.name).begins_with("spot"): return           # the lamp stays at the rail
	if n is MeshInstance3D and n.mesh is ArrayMesh:
		var src: ArrayMesh = n.mesh
		if not _raised.has(src):
			var out := ArrayMesh.new()
			for i in src.get_surface_count():
				var a := src.surface_get_arrays(i); var v: PackedVector3Array = a[Mesh.ARRAY_VERTEX]
				for k in v.size():
					if v[k].y > CUT: v[k].y += ROOM
				a[Mesh.ARRAY_VERTEX] = v
				out.add_surface_from_arrays(src.surface_get_primitive_type(i), a)
				out.surface_set_material(i, src.surface_get_material(i)); out.surface_set_name(i, src.surface_get_name(i))
			out.resource_name = src.resource_name
			_raised[src] = out
		n.mesh = _raised[src]
	for c in n.get_children(): _raise(c)

# ------------------------------------------------------------------ where one may stand
## the slot a building takes when aiming at `p`: snapped to the same 2 m tiles as the walls
func target_for(type: String, p: Vector3, rot: int) -> Dictionary:
	var h := Defs.half(type, rot)
	var cx = (floor(p.x / 2.0) + 0.5) * 2.0 if int(h.x) % 2 == 1 else round(p.x / 2.0) * 2.0
	var cz = (floor(p.z / 2.0) + 0.5) * 2.0 if int(h.y) % 2 == 1 else round(p.z / 2.0) * 2.0
	var lo := INF; var hi := -INF
	for i in 7:
		for j in 7:
			var g := WorldData.height_at(cx + (i / 3.0 - 1.0) * h.x * 0.97, cz + (j / 3.0 - 1.0) * h.y * 0.97)
			lo = minf(lo, g); hi = maxf(hi, g)
	var sink: float = float(Defs.TYPES[type].deck)
	var y := hi - (sink if sink > 0.0 else minf(0.2, (hi - lo) * 0.5))
	return {"type": type, "cx": cx, "cz": cz, "rot": rot & 3, "y": y, "lo": lo, "spread": hi - lo}

func local(t: Dictionary, x: float, z: float) -> Vector2:
	var p := Defs.turn(x, z, int(t.rot))
	return Vector2(float(t.cx) + p.x, float(t.cz) + p.y)

## how many extra treads the way in needs so that nobody has to climb more than a step
func _extra_steps(t: Dictionary) -> int:
	if not STEPS.has(t.type): return 0
	var s: Array = STEPS[t.type]
	var top: float = float(t.y) + float(s[2])
	for n in 5:
		var worst := 0.0
		for sx in [-0.45, 0.0, 0.45]:
			var q := local(t, float(s[0]) + sx * float(s[3]), float(s[1]) + n * RISER + 0.3)
			worst = maxf(worst, top - n * 0.25 - WorldData.height_at(q.x, q.y))
		if worst <= 0.36: return n
	return 9

## why it may not stand there ("" when it may)
func check(t: Dictionary, who = null) -> String:
	var type := String(t.type)
	var h := Defs.half(type, int(t.rot))
	var cx := float(t.cx); var cz := float(t.cz); var y := float(t.y)
	if not WorldData.in_bounds(cx, cz): return "Too close to the edge of the valley"
	var hb = hub()
	if type == "hub":
		if hb != null: return "You already have a Settlement Hall"
	elif hb == null: return "Place your Settlement Hall first"
	elif Vector2(cx - float(hb.cx), cz - float(hb.cz)).length() > 62.0: return "Too far from the Settlement Hall"
	if town != null and town.level < int(Defs.TYPES[type].level):
		return "Unlocks when your town is a%s %s" % ["n" if Defs.LEVEL_NAMES[int(Defs.TYPES[type].level)][0] in "AEIOU" else "", Defs.LEVEL_NAMES[int(Defs.TYPES[type].level)]]
	if float(t.spread) > 1.05: return "The ground is too uneven here"
	if _extra_steps(t) > 3: return "The ground falls away at the door — turn it round"
	for i in 3:
		for j in 3:
			if WorldData.water_depth(cx + (i - 1) * h.x, cz + (j - 1) * h.y) > 0.05: return "Too close to the water"
	for pl in WorldData.info.get("plots", []):
		if absf(cx - float(pl.x)) < float(pl.w) / 2.0 + 1.4 + h.x and absf(cz - float(pl.z)) < float(pl.d) / 2.0 + 1.4 + h.y:
			return "Too close to a building"
	for r in WorldData.info.get("roads", []):
		var a := Vector2(float(r.ax), float(r.az)); var b := Vector2(float(r.bx), float(r.bz))
		for i in 5:
			for j in 5:
				var q := Vector2(cx + (i * 0.5 - 1.0) * h.x, cz + (j * 0.5 - 1.0) * h.y)
				if q.distance_to(Geometry2D.get_closest_point_to_segment(q, a, b)) < float(r.w) * 0.5 + 0.2: return "Keep the road clear"
	var mn := Vector3(cx - h.x + 0.02, float(t.lo) - 0.3, cz - h.y + 0.02); var mx := Vector3(cx + h.x - 0.02, y + float(Defs.TYPES[type].height), cz + h.y - 0.02)
	var why := _obstruction(mn, mx)
	if why != "": return why
	var build = U.mod(game, "sys_build")
	if build != null:
		for tx in range(build.tile_of(mn.x), build.tile_of(mx.x) + 1):
			for tz in range(build.tile_of(mn.z), build.tile_of(mx.z) + 1):
				if not build.tile_pieces(tx, tz).is_empty(): return "Something you built is in the way"
	# every way in must stay open, and this must not stand across a neighbour's
	for s in _slots_for(t):
		var p: Vector3 = s.pts[0]
		if _obstruction(Vector3(p.x - 0.38, p.y + 0.5, p.z - 0.38), Vector3(p.x + 0.38, p.y + 1.7, p.z + 0.38)) != "":
			return "The way in would be blocked"
	for b in list:
		for s in b.slots:
			var p: Vector3 = s.pts[0]
			if p.x > mn.x - 0.45 and p.x < mx.x + 0.45 and p.z > mn.z - 0.45 and p.z < mx.z + 0.45:
				return "It would block the way into the %s" % String(b.name)
	var pp: Vector3 = game.player.pos
	if _in_rect(pp, mn, mx, 0.36): return "You are standing in the way"
	if town != null and town.people != null and town.people.anyone_in(mn, mx): return "Somebody is standing in the way"
	if game.zombies != null:
		for z in game.zombies._active:
			if String(z.state) != "dead" and _in_rect(z.pos, mn, mx, 0.36): return "One of the dead is in the way"
	if who != null and not U.has_all(who, U.cost_of(Defs.TYPES[type].cost)): return "Missing materials"
	return ""

static func _in_rect(p: Vector3, mn: Vector3, mx: Vector3, r: float) -> bool:
	var qx := clampf(p.x, mn.x, mx.x); var qz := clampf(p.z, mn.z, mx.z)
	return (p.x - qx) * (p.x - qx) + (p.z - qz) * (p.z - qz) < r * r and p.y < mx.y and p.y + 1.8 > mn.y

func _obstruction(mn: Vector3, mx: Vector3) -> String:
	for o in WorldData.query(mn.x, mn.z, mx.x, mx.z):
		if o is WorldData.Box:
			if o.max.y <= mn.y or o.min.y >= mx.y: continue
			if o.ref is Dictionary and String(o.ref.get("kind", "")) == "town": return "The %s is in the way" % String(o.ref.name)
			return "Something is in the way"
		if o.y1 <= mn.y or o.y0 >= mx.y: continue
		var qx := clampf(o.x, mn.x, mx.x); var qz := clampf(o.z, mn.z, mx.z)
		if (o.x - qx) * (o.x - qx) + (o.z - qz) * (o.z - qz) >= o.r * o.r: continue
		match String(o.kind):
			"bush": continue
			"tree": return "A tree is in the way — fell it first"
			"rock": return "A boulder is in the way"
			"log": return "A fallen log is in the way"
			"stump": return "A stump is in the way — chop it out"
			"ore": return "An ore seam is in the way"
		return "Something is in the way"
	return ""

func _slots_for(t: Dictionary) -> Array:
	var out: Array = []
	var y := float(t.y)
	for s in Defs.TYPES[t.type].slots:
		var pts: Array = []
		for w in s.way:
			var q := local(t, float(w[0]), float(w[1]))
			pts.append(Vector3(q.x, WorldData.height_at(q.x, q.y), q.y))
		var yaw: float = float(s.yaw) + int(t.rot) * PI / 2.0
		out.append({"kind": String(s.kind), "pts": pts, "yaw": wrapf(yaw, -PI, PI), "top": y + float(s.get("top", 0.0)), "by": 0})
	return out

# ------------------------------------------------------------------ up and down
func place(t: Dictionary, opts: Dictionary = {}) -> Dictionary:
	var type := String(t.type)
	var def: Dictionary = Defs.TYPES[type]
	var cx := float(t.cx); var cz := float(t.cz); var y := float(t.y); var rot := int(t.rot)
	var b := {"id": int(opts.get("id", _next)), "kind": "town", "type": type, "name": String(def.name), "def": def, "cx": cx, "cz": cz, "y": y, "rot": rot,
		"max_hp": float(def.hp), "hp": float(opts.get("hp", def.hp)), "destroyed": false, "boxes": [], "staffed": false, "inside": 0}
	_next = maxi(_next, int(b.id) + 1)
	if def.has("store"):
		b["inv"] = Inventory.new(float(def.store))
	if type == "water_tower": b["water"] = float(opts.get("water", 0.0))
	var h := Defs.half(type, rot)
	var lo := float(t.get("lo", y - 0.5))
	_clear_plants(Vector3(cx - h.x, lo - 0.5, cz - h.y), Vector3(cx + h.x, y + 4.0, cz + h.y))
	# ---- the picture
	var node := Node3D.new()
	node.position = Vector3(cx, y, cz); node.rotation.y = rot * PI / 2.0
	add_child(node); b["node"] = node
	node.add_child(make_model(type))
	var build = U.mod(game, "sys_build")
	var low := lo - 0.25 - y
	if low < -0.3:
		_footing(node, type, low)
	# ---- what is solid
	for p in def.parts:
		var bottom := float(p[1])
		_solid(build, b, Vector3(p[0], minf(low, bottom) if bottom < 0.05 else bottom, p[2]), Vector3(p[3], p[4], p[5]))
	var extra := _extra_steps(t)
	if STEPS.has(type) and extra > 0 and extra < 9:
		var s: Array = STEPS[type]
		for i in range(1, extra + 1):
			var top := float(s[2]) - i * 0.25
			var z0 := float(s[1]) + (i - 1) * RISER
			var a := Vector3(float(s[0]) - float(s[3]) * 0.5, low, z0); var c := Vector3(float(s[0]) + float(s[3]) * 0.5, top, z0 + RISER)
			_solid(build, b, a, c)
			_slab(node, a, c)
	b["slots"] = _slots_for(t)
	for s in b.slots: s["b"] = b
	if LIGHTS.has(type):
		var l := OmniLight3D.new()
		l.light_color = Color(1.0, 0.76, 0.46); l.omni_range = 9.0; l.omni_attenuation = 1.2; l.light_energy = 0.0; l.visible = false
		l.position = Vector3(LIGHTS[type][0], LIGHTS[type][1], LIGHTS[type][2])
		node.add_child(l); b["light"] = l
	if def.has("fire"):
		var q := local(t, float(def.fire[0]), float(def.fire[2]))
		b["pit"] = {"station": "campfire", "rot": 0, "cx": q.x, "cz": q.y, "y": y, "fire": {"fuel": 0.0, "lit": false, "pos": Vector3(q.x, y + float(def.fire[1]), q.y)}}
		var cook = U.mod(game, "sys_cook")
		if cook != null: cook._on_placed(b.pit)
	if build != null and build.has_method("_paint_dirt") and opts.get("dirt", true):
		_wear(build, b, maxf(h.x, h.y))
	list.append(b); _by_id[int(b.id)] = b
	placed.emit(b)
	return b

## grass worn away round a building, in the square before the hall, and along the way people walk between the two
func _wear(build, b: Dictionary, m: float) -> void:
	build._paint_dirt(float(b.cx), float(b.cz), m * 1.7 + 1.2)
	var hb = b if b.type == "hub" else hub()
	if hb == null: return
	var sq := local(hb, 0.0, 6.2)
	if b.type == "hub":
		build._paint_dirt(sq.x, sq.y, 8.5)
		return
	var p: Vector2 = local(b, 0.0, float(b.def.foot[1]) + 0.8)
	for s in b.slots:
		p = Vector2(s.pts[0].x, s.pts[0].z); break
	var n := int(p.distance_to(sq) / 1.3)
	var side := Vector2(sq.y - p.y, p.x - sq.x).normalized() * (1.0 if int(b.id) % 2 == 0 else -1.0)
	for i in n:
		var t := float(i) / n
		var q := p.lerp(sq, t) + side * sin(t * PI) * minf(2.0, n * 0.15)
		build._paint_dirt(q.x, q.y, 2.5)

func _solid(build, b: Dictionary, mn: Vector3, mx: Vector3) -> void:
	var a := Defs.turn(mn.x, mn.z, int(b.rot)); var c := Defs.turn(mx.x, mx.z, int(b.rot))
	var wmn := Vector3(float(b.cx) + minf(a.x, c.x), float(b.y) + mn.y, float(b.cz) + minf(a.y, c.y))
	var wmx := Vector3(float(b.cx) + maxf(a.x, c.x), float(b.y) + mx.y, float(b.cz) + maxf(a.y, c.y))
	var box: WorldData.Box = WorldData.add_box(wmn, wmx, "town", b, false)
	b.boxes.append(box)
	var gy := WorldData.height_at((wmn.x + wmx.x) * 0.5, (wmn.z + wmx.z) * 0.5)
	if build != null and wmx.y > gy + 0.2 and wmn.y < gy + 2.2:
		build._raster(box, NAV_COST, b)

func _clear_plants(mn: Vector3, mx: Vector3) -> void:
	for o in WorldData.query(mn.x - 0.2, mn.z - 0.2, mx.x + 0.2, mx.z + 0.2):
		if o is WorldData.Circle and String(o.kind) == "bush":
			game.world.kill_veg(int(o.ref))

## stone and earth under a building wherever the ground drops away from it
func _footing(node: Node3D, type: String, low: float) -> void:
	for r in _footprints(type):
		_slab(node, Vector3(r[0], low, r[1]), Vector3(r[2], -0.02, r[3]), true)

static func _footprints(type: String) -> Array:
	match type:
		"hub": return [[-2.36, -2.86, 2.36, 0.46], [-2.28, 0.46, 2.28, 1.58], [-0.7, 1.58, 0.7, 2.36]]
		"shelter_house": return [[-1.55, -1.78, 1.55, 1.74], [-1.02, 1.7, -0.08, 1.93]]
		"bunkhouse": return [[-2.86, -2.9, 1.82, 1.96], [1.82, -2.56, 2.88, 2.84]]
		"mess_hall": return [[-2.76, -2.74, 2.76, 1.9]]
		"lumber_yard": return [[-2.9, -2.9, 2.9, -0.1], [-2.9, 0.85, -0.45, 2.45], [0.65, 1.47, 2.88, 2.45]]
		"workshop": return [[-2.9, -2.9, 2.9, 2.9]]
		"lab": return [[-2.94, -2.94, 2.94, 2.94]]
		"guard_post", "storage": return [[-0.92, -0.92, 0.92, 0.92]]
	return [[-1.75, -1.75, 1.75, 1.85]]

func _slab(node: Node3D, mn: Vector3, mx: Vector3, stone := false) -> void:
	var mi := MeshInstance3D.new()
	var bm := BoxMesh.new(); bm.size = mx - mn
	var m: Material = Mats.get_mat("concrete" if stone else "woodDark")
	if m == null:
		var sm := StandardMaterial3D.new(); sm.albedo_color = Color(0.3, 0.28, 0.25); sm.roughness = 0.95
		m = sm
	mi.mesh = bm; mi.material_override = m; mi.position = (mn + mx) * 0.5
	node.add_child(mi)

func remove(b: Dictionary) -> void:
	if b.destroyed:
		return
	b.destroyed = true
	var build = U.mod(game, "sys_build")
	for box in b.boxes:
		if build != null and is_instance_valid(build): build._remove_box(box)
		else: WorldData.remove_box(box)
	b.boxes.clear()
	if b.has("pit"):
		var cook = U.mod(game, "sys_cook")
		if cook != null and is_instance_valid(cook): cook._on_removed(b.pit)
	if is_instance_valid(b.node): b.node.queue_free()
	for i in list.size():
		if is_same(list[i], b):
			list.remove_at(i); break
	_by_id.erase(int(b.id))
	removed.emit(b)

# ------------------------------------------------------------------ harm, mending, dismantling
func damage(b: Dictionary, dmg: float) -> void:
	if b.destroyed: return
	var before := float(b.hp)
	b.hp = before - dmg
	var pos := Vector3(float(b.cx), float(b.y) + 1.0, float(b.cz))
	if town != null: town.building_hit(b)
	if before > b.max_hp * 0.5 and b.hp <= b.max_hp * 0.5 and b.hp > 0.0:
		game.hud.notify("The %s is taking a beating." % b.name, "bad")
	if b.hp <= 0.0:
		if b.has("inv") and not b.inv.stacks.is_empty():
			game.world.drop_items(pos, _emptied(b.inv), String(b.name))
		if game.get("fx") != null:
			for i in 5: game.fx.dust(pos + Vector3(randf_range(-1.5, 1.5), randf_range(-0.4, 1.0), randf_range(-1.5, 1.5)))
		Sfx.play("wood_break", {"pos": pos})
		remove(b)
		game.hud.notify("The dead have torn down the %s." % b.name, "bad")

static func _emptied(inv: Inventory) -> Inventory:
	var out := Inventory.new()
	for s in inv.stacks: out.stacks.append(s)
	inv.stacks = []
	return out

func refund_of(b: Dictionary) -> Dictionary:
	var out := {}
	var cost := U.cost_of(b.def.cost)
	for k in cost:
		var n := int(floor(int(cost[k]) * 0.75 * clampf(float(b.hp) / float(b.max_hp), 0.2, 1.0)))
		if n > 0: out[k] = n
	return out

func dismantle(b: Dictionary) -> bool:
	if b.destroyed: return false
	if b.type == "hub" and list.size() > 1:
		game.hud.notify("Take down the rest of the town before its hall.", "bad"); Sfx.play("ui_error")
		return false
	var spill := Inventory.new()
	var pl = game.player
	var got := refund_of(b)
	for k in got:
		var n := int(got[k])
		var take := clampi(int(floor((pl.capacity() * 1.8 - pl.weight()) / maxf(0.001, float(Items.def(k).weight)))), 0, n)
		if take > 0: pl.inv.add(k, take)
		if take < n: spill.add(k, n - take)
	if b.has("inv"):
		for s in _emptied(b.inv).stacks: spill.add_stack(s)
	var pos := Vector3(float(b.cx), float(b.y), float(b.cz))
	remove(b)
	if not spill.stacks.is_empty(): game.world.drop_items(pos, spill, String(b.name))
	Sfx.play("deconstruct", {"pos": pos + Vector3(0, 1, 0)})
	if game.get("fx") != null: game.fx.dust(pos + Vector3(0, 0.5, 0))
	game.hud.notify("Took down the %s. Recovered %s.%s" % [b.name, U.cost_text(got), "" if spill.stacks.is_empty() else " What you could not carry is on the ground."], "")
	return true

func repair_cost(b: Dictionary) -> Dictionary:
	var out := {}
	var cost := U.cost_of(b.def.cost)
	for k in cost: out[k] = int(ceil(int(cost[k]) * 0.2))
	return out

func repair(b: Dictionary) -> void:
	var cost := repair_cost(b)
	if not U.has_all(game.player.inv, cost):
		game.hud.notify("Mending it needs %s." % U.cost_text(cost), "bad"); Sfx.play("ui_error")
		return
	var pos: Vector3 = game.player.pos + game.player.forward() * 1.2 + Vector3(0, 1, 0)
	Sfx.play("build_hammer", {"pos": pos})
	game.start_action("Mending the %s…" % b.name, 3.0, func() -> void:
		if b.destroyed or not U.take_all(game.player.inv, cost): return
		b.hp = minf(float(b.max_hp), float(b.hp) + float(b.max_hp) * 0.35)
		Sfx.play("build_hammer", {"pos": pos})
		game.make_noise(game.player.pos, 10.0)
		game.player.gain_xp("carpentry", 3.0, game.game_min), true)

# ------------------------------------------------------------------ lamps
func process(dt: float) -> void:
	_slow -= dt
	if _slow > 0.0: return
	_slow = 0.4
	var dark: float = clampf(1.3 - float(game.sky.daylight) * 2.6, 0.0, 1.0)
	var pp: Vector3 = game.player.pos
	for b in list:
		if not b.has("light"): continue
		var want := dark * 1.5 if (b.staffed or b.type == "hub") and Vector2(pp.x - float(b.cx), pp.z - float(b.cz)).length_squared() < 8100.0 else 0.0
		b.light.light_energy = want
		b.light.visible = want > 0.02

# ------------------------------------------------------------------ save
func to_rows() -> Array:
	var rows: Array = []
	for b in list:
		var r := {"id": b.id, "type": b.type, "cx": b.cx, "cz": b.cz, "y": b.y, "rot": b.rot, "hp": b.hp}
		if b.has("inv"): r["inv"] = b.inv.to_rows()
		if b.has("water"): r["water"] = b.water
		if b.has("pit"): r["fire"] = [b.pit.fire.fuel, b.pit.fire.lit]
		rows.append(r)
	return rows

func load_rows(rows: Array) -> void:
	for r in rows:
		if not Defs.TYPES.has(String(r.type)): continue
		var t := target_for(String(r.type), Vector3(float(r.cx), 0, float(r.cz)), int(r.rot))
		t.cx = float(r.cx); t.cz = float(r.cz); t.y = float(r.y)
		var b := place(t, {"id": int(r.id), "hp": float(r.hp), "water": float(r.get("water", 0.0))})
		if r.has("inv") and b.has("inv"):
			b.inv.load_rows(r.inv)
		if r.has("fire") and b.has("pit"):
			b.pit.fire.fuel = float(r.fire[0]); b.pit.fire.lit = bool(r.fire[1])
