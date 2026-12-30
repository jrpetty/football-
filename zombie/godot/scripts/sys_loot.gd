extends Node
## What the dead still carry, and what falls from the sky.
##
## The bodies stay where they fell and can be searched for as long as they lie there. What is on them depends on
## who they were: what they wore, how long they have been dead, what kind they turned into. A neighbour who turned
## is called by name.
##
## Every other day about noon a transport plane crosses the valley and lets a crate go under a parachute. Red smoke
## marks it, everything dead within earshot goes to look, and it is as solid as anything else once it is down.
##   call_drop(at)            a plane now (at: Vector3, or null to let it choose a clearing)

const Bodies := preload("res://characters/bodies.gd")
const Drop := preload("res://scripts/loot_drop.gd")
const HEIGHT := 78.0
const SPEED := 46.0
const FALL := 4.6
const SMOKE_MIN := 300.0            # game minutes the marker burns

const CORPSE := [["rag", 5, 1, 1], ["chips", 1, 1, 1], ["lighter", 1, 1, 1], ["battery", 1, 1, 1], ["painkillers", 1, 1, 1], ["ammo_9mm", 0.5, 2, 8], ["zombie_tissue", 2.5, 1, 1], ["water_bottle", 1, 1, 1], ["knife", 0.4, 1, 1]]
const GUNS := [["pistol", 3, 1, 1], ["shotgun", 2, 1, 1], ["rifle", 1, 1, 1], ["ammo_9mm", 5, 8, 30], ["ammo_shells", 4, 4, 12], ["ammo_rifle", 2, 3, 10], ["book_firearms", 1, 1, 1]]
const MEDICINE := [["bandage", 6, 1, 4], ["disinfectant", 5, 1, 1], ["painkillers", 5, 1, 2], ["antibiotics", 3, 1, 1], ["suture_kit", 3, 1, 1], ["splint", 3, 1, 1], ["book_firstaid", 1, 1, 1], ["rag", 3, 1, 1]]
const FOOD := [["canned_beans", 6, 1, 3], ["canned_soup", 6, 1, 3], ["chips", 6, 1, 3], ["chocolate", 4, 1, 3], ["soda", 5, 1, 3], ["water_bottle", 6, 1, 3], ["battery", 3, 1, 4], ["bread", 3, 1, 1], ["seeds_corn", 1, 2, 6], ["seeds_carrot", 1, 2, 6], ["seeds_tomato", 1, 2, 6], ["seeds_cabbage", 1, 2, 6], ["jar", 1, 1, 3], ["flour", 1, 1, 1]]
const TYPE_NAMES := ["Body", "Runner's body", "Brute's body", "Howler's body", "Bloated body", "Breaker's body"]

var game
var bodies: Array = []               # the dead that lie about
var art
## the drop: {phase: "in" | "fall" | "down", at, pos, dir, t, until, yaw, inv, seen, boxes, cells, emptied}
var drop = null
var next_drop := 0.0                 # game minute
var _aim = null
var _t := 0.0

func _ready() -> void:
	art = Drop.new(); add_child(art)
	if game.zombies != null: _wire()

func _wire() -> void:
	if game.zombies != null and not game.zombies.killed.is_connected(_on_killed): game.zombies.killed.connect(_on_killed)

func _exit_tree() -> void:
	_lift_crate()
	if game != null and game.zombies != null and is_instance_valid(game.zombies) and game.zombies.killed.is_connected(_on_killed): game.zombies.killed.disconnect(_on_killed)

var _loaded := false
func mod_started(new_game: bool) -> void:
	bodies.clear(); _wire()
	if new_game or not _loaded:
		_end_drop(); _first()
	_loaded = false

func _first() -> void:
	next_drop = 1440.0 + game.rng.randf_range(680.0, 760.0)          # noon or so of the second day
	while next_drop < game.game_min: next_drop += 2880.0

func mod_save() -> Variant:
	var o := {"next": next_drop}
	if drop != null:
		o["drop"] = {"x": drop.at.x, "z": drop.at.z, "yaw": drop.yaw, "until": drop.until, "seen": drop.seen, "stacks": drop.inv.stacks.duplicate(true), "down": drop.phase == "down"}
	return o

func mod_load(d) -> void:
	_loaded = true
	_end_drop(); _first()
	if not (d is Dictionary): return
	next_drop = float(d.get("next", next_drop))
	var q = d.get("drop")
	if q is Dictionary:
		# one that was still in the air has come down
		var inv := Inventory.new(200.0)
		for s in q.get("stacks", []):
			if s is Dictionary and Items.def(String(s.get("id", ""))).has("id"):
				s = s.duplicate(); s.uid = int(s.get("uid", 0)); s.n = int(s.n); inv.stacks.append(s); Inventory.bump_uid(s.uid)
		var at := Vector3(float(q.x), 0, float(q.z)); at.y = WorldData.height_at(at.x, at.z)
		drop = {"phase": "fall", "at": at, "pos": at, "dir": Vector3.FORWARD, "t": 0.0, "until": float(q.get("until", 0.0)), "yaw": float(q.get("yaw", 0.0)), "inv": inv, "seen": bool(q.get("seen", false)), "box": null, "sway": 0.0}
		_touch_down(true)

# ------------------------------------------------------------------ rolling
func _luck() -> float:
	return clampf(game.player.level("scavenging") * 0.06, 0.0, 0.6)

func roll(inv: Inventory, table: Array, lo: int, hi: int, luck: float) -> void:
	var rng: RandomNumberGenerator = game.rng
	var n := rng.randi_range(lo, hi) + (1 if rng.randf() < luck * 0.35 else 0)
	var sum := 0.0
	for e in table: sum += float(e[1])
	for i in n:
		var r := rng.randf() * sum
		for e in table:
			r -= float(e[1])
			if r <= 0.0:
				give(inv, String(e[0]), rng.randi_range(int(e[2]), int(e[3]))); break

func give(inv: Inventory, id: String, n := 1) -> void:
	var d := Items.def(id)
	if not d.has("id"): return
	var rng: RandomNumberGenerator = game.rng
	var proto := {}
	if d.has("weapon"):
		proto["dur"] = float(d.weapon.durability) * rng.randf_range(0.35, 1.0)
		if d.weapon.has("ammo"): proto["ammo"] = int(rng.randf() * 0.6 * float(d.weapon.get("mag", 0)))
	if d.has("spoilDays"): proto["age"] = rng.randf() * 0.8 * float(d.spoilDays)
	if d.get("light", false): proto["dur"] = rng.randf_range(20.0, 90.0)
	if d.get("car", false): proto["dur"] = rng.randf_range(25.0, 100.0)
	inv.add(id, n, proto)

## what is on a body: decided when somebody first looks
func fill(z) -> Inventory:
	if z.loot is Inventory: return z.loot
	var rng: RandomNumberGenerator = game.rng
	var inv := Inventory.new(20.0)
	var luck := _luck()
	if rng.randf() > 0.18 - luck * 0.08: roll(inv, CORPSE, 0, 2, luck)
	match int(z.type):
		2, 5:                          # the big ones wore work clothes and carried tools
			if rng.randf() < 0.45: roll(inv, [["leather", 3, 1, 2], ["scrap_metal", 3, 1, 3], ["nails", 3, 4, 12], ["rope", 1, 1, 1], ["zombie_tissue", 3, 1, 2]], 1, 2, 0.0)
		3:
			give(inv, "zombie_tissue", 1)
		4:
			give(inv, "zombie_tissue", rng.randi_range(1, 3))
	if z.turned:                       # not long gone: what they had with them is still good
		roll(inv, [["canned_beans", 3, 1, 1], ["water_bottle", 3, 1, 1], ["bandage", 3, 1, 1], ["chocolate", 2, 1, 1], ["lighter", 1, 1, 1]], 1, 2, luck)
	z.loot = inv
	return inv

func label(z) -> String:
	if String(z.name) != "": return "Body of %s" % z.name
	return TYPE_NAMES[clampi(int(z.type), 0, 5)]

# ------------------------------------------------------------------ bodies
func _on_killed(z, _headshot) -> void:
	if not bodies.has(z): bodies.append(z)

func _sweep() -> void:
	bodies.clear()
	if game.zombies == null: return
	for z in game.zombies.list:
		if z.state == &"dead": bodies.append(z)

func _ray_box(o: Vector3, d: Vector3, mn: Vector3, mx: Vector3) -> float:
	var t0 := 0.0; var t1 := INF
	for i in 3:
		if absf(d[i]) < 1e-6:
			if o[i] < mn[i] or o[i] > mx[i]: return INF
		else:
			var a := (mn[i] - o[i]) / d[i]; var b := (mx[i] - o[i]) / d[i]
			t0 = maxf(t0, minf(a, b)); t1 = minf(t1, maxf(a, b))
	return t0 if t0 <= t1 else INF

## the middle of a body on the ground, and how it lies
func lie(z) -> Array:
	var l: Dictionary = game.zombies.lie_of(z)
	return [l.mid, l.dir]

func body_at(eye: Vector3, fwd: Vector3, reach: float, wall_t: float):
	var best = null; var bt := minf(reach + 0.35, wall_t + 0.15)
	for z in bodies:
		if absf(z.pos.x - eye.x) > 4.0 or absf(z.pos.z - eye.z) > 4.0 or absf(z.pos.y - eye.y) > 3.0 or z.state != &"dead" or z.state_t < 0.0: continue
		var l := lie(z)
		# in the body's own frame: a box as long as it lies
		var yaw := atan2(l[1].x, l[1].z); var b := Basis(Vector3.UP, -yaw)
		var o: Vector3 = b * (eye - l[0]); var d: Vector3 = b * fwd
		var s: float = z.scale * (1.25 if int(z.type) == 2 or int(z.type) == 4 else 1.0)
		var t := _ray_box(o, d, Vector3(-0.42 * s, -0.25, -0.95 * s), Vector3(0.42 * s, 0.48, 0.95 * s))
		if t < bt and not WorldData.blocked(eye, l[0] + Vector3(0, 0.35, 0)): bt = t; best = z
	return [best, bt]

func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	_aim = null
	if game.action != null: return {}
	var hit: Array = body_at(eye, fwd, reach, wall_t)
	var out := {}
	if hit[0] != null:
		_aim = hit[0]
		var z = _aim
		var sub := ""
		if z.loot is Inventory and z.get_meta("searched", false): sub = "  ·  nothing left" if z.loot.stacks.is_empty() else "  ·  searched"
		var what := "Search the body" if String(z.name) == "" else "Search %s" % z.name
		var acts: Array = [{"label": what, "sub": sub.trim_prefix("  ·  "), "act": search.bind(z)}] if z.charred < 0.6 else []
		out = {"t": hit[1], "key": "corpse%d" % z.id, "corpse": z, "title": label(z), "note": sub.trim_prefix("  ·  ") if z.charred < 0.6 else "Burnt", "actions": acts, "prompt": "[%s]  %s%s" % [Settings.key_name("interact"), what, sub], "act": search.bind(z) if z.charred < 0.6 else func() -> void: pass}
	if drop != null and drop.phase == "down":
		var b := Basis(Vector3.UP, -drop.yaw)
		var h := Vector3(Drop.CRATE.x * 0.5, 0, Drop.CRATE.z * 0.5)
		var t := _ray_box(b * (eye - drop.pos), b * fwd, Vector3(-h.x, 0, -h.z), Vector3(h.x, Drop.CRATE.y, h.z))
		if t < reach + 0.2 and t < wall_t + 0.35 and t < float(out.get("t", INF)):
			var sub := "  ·  empty" if drop.inv.stacks.is_empty() else ""
			out = {"t": t, "prompt": "[%s]  Open the supply crate%s" % [Settings.key_name("interact"), sub], "act": open_crate}
	return out

func search(z) -> void:
	var show := func() -> void:
		if z.gone or z.state != &"dead": return
		z.set_meta("searched", true)
		game._open_inventory({"label": label(z), "inv": fill(z), "ref": {"kind": "corpse", "z": z}})
	Sfx.play("search", {"pos": z.pos})
	if z.get_meta("searched", false):
		show.call(); return
	game.start_action("Searching the body…", 1.2 * (1.0 - game.player.level("scavenging") * 0.06), func() -> void:
		game.player.gain_xp("scavenging", 1.5, game.game_min)
		show.call(), true)

# ------------------------------------------------------------------ the drop
## Level, open, dry, clear of everything for `r` metres and nothing overhead.
func clearing(x: float, z: float, r := 2.4) -> bool:
	if absf(x) > 345.0 or absf(z) > 345.0: return false
	var y := WorldData.height_at(x, z)
	if WorldData.water_depth(x, z) > 0.0 or WorldData.near_water(x, z): return false
	if WorldData.ground_y(x, z, y + 30.0) > y + 0.05 or WorldData.normal_at(x, z).y < 0.955: return false
	for o in WorldData.query(x - 5.6, z - 5.6, x + 5.6, z + 5.6):
		if o is WorldData.Box:
			if o.max.x > x - r and o.min.x < x + r and o.max.z > z - r and o.min.z < z + r: return false
		elif Vector2(o.x - x, o.z - z).length() < (maxf(r, 5.0) if o.y1 - o.y0 > 3.0 else r) + o.r: return false       # (the canopy is four metres wide)
	for k in 9:
		var gx := x + (k % 3 - 1) * 1.0; var gz := z + (int(k / 3.0) - 1) * 1.0
		if WorldData.nav_at(gx, gz) == WorldData.NAV_SOLID: return false
	return true

func _find_clearing(about: Vector3, r0: float, r1: float) -> Vector3:
	var rng: RandomNumberGenerator = game.rng
	for i in 160:
		var a := rng.randf() * TAU; var r := rng.randf_range(r0, r1 + i * 0.5)
		var x := about.x + cos(a) * r; var z := about.z + sin(a) * r
		if clearing(x, z): return Vector3(x, WorldData.height_at(x, z), z)
	return Vector3.INF

func call_drop(at = null) -> bool:
	_end_drop()
	var to: Vector3 = at if at is Vector3 else _find_clearing(game.player.pos, 55.0, 130.0)
	if to == Vector3.INF or not clearing(to.x, to.z): return false
	var a: float = game.rng.randf() * TAU
	var inv := Inventory.new(200.0)
	roll(inv, GUNS, 1, 3, 0.5); roll(inv, MEDICINE, 2, 5, 0.5); roll(inv, FOOD, 2, 5, 0.5)
	inv.add("mre", 2); inv.add("water_bottle", 2)
	var dir := Vector3(cos(a), 0, sin(a))
	drop = {"phase": "in", "at": to, "pos": to, "dir": dir, "t": -620.0 / SPEED, "until": 0.0, "yaw": game.rng.randf() * TAU, "inv": inv, "seen": false, "box": null, "sway": 0.0, "told": false}
	art.fly(true); _plane_at()
	return true

func _plane_at() -> void:
	var d: Vector3 = drop.dir
	var p: Vector3 = drop.at + d * SPEED * drop.t
	p.y = maxf(drop.at.y, game.player.pos.y) + HEIGHT + absf(drop.t) * 1.2
	art.plane.global_position = p; art.plane.rotation = Vector3(0, atan2(d.x, d.z), sin(drop.t * 0.4) * 0.03)

func _where(p: Vector3) -> String:
	var d: Vector3 = p - game.player.pos
	var names := ["north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"]
	return names[int(round(fposmod(atan2(d.x, -d.z), TAU) / (TAU / 8.0))) % 8]

func _run_drop(dt: float) -> void:
	art.spin(dt)
	if art.plane.visible:
		drop.t += dt; _plane_at()
		if not drop.told and drop.t > -7.0:
			drop.told = true; game.hud.notify("Engines overhead. Something is coming in from the sky.", "")
		if drop.t * SPEED > 700.0: art.fly(false)
	match drop.phase:
		"in":
			if drop.t >= 0.0:
				drop.phase = "fall"
				drop.pos = Vector3(drop.at.x, art.plane.global_position.y - 6.0, drop.at.z)
				art.crate.visible = true; art.chute.visible = true; art.chute.scale = Vector3(0.12, 0.7, 0.12); art.smoke.emitting = true
				drop["fell"] = 0.0
				game.hud.notify("A supply drop! It is coming down to the %s. Follow the red smoke, and hurry: the dead heard it too." % _where(drop.at), "good")
				Sfx.play("objective")
				if game.zombies != null: game.zombies.noise(drop.at, 90.0)
		"fall":
			drop.fell += dt
			var open: float = clampf((drop.fell - 0.7) / 0.9, 0.0, 1.0)
			art.chute.scale = Vector3(0.12, 0.7, 0.12).lerp(Vector3.ONE, 1.0 - pow(1.0 - open, 3.0))
			# somebody built, parked or stands on the spot: it drifts to the next clear one
			drop["look"] = float(drop.get("look", 0.0)) - dt
			if drop.look <= 0.0:
				drop.look = 0.5
				if not clearing(drop.at.x, drop.at.z):
					var q := _find_clearing(drop.at, 3.0, 14.0)
					if q != Vector3.INF: drop.at = q
			var off := Vector2(drop.at.x - drop.pos.x, drop.at.z - drop.pos.z)
			if off.length() > 0.01:
				var m := minf(off.length(), 2.6 * dt); off = off.normalized() * m; drop.pos.x += off.x; drop.pos.z += off.y
			var gy := WorldData.height_at(drop.pos.x, drop.pos.z)
			var v := lerpf(16.0, FALL, open)
			var near: bool = drop.pos.y - gy < 4.5 and (Vector2(drop.at.x - drop.pos.x, drop.at.z - drop.pos.z).length() > 0.05 or not clearing(drop.at.x, drop.at.z) or _car_near())
			if not near: drop.pos.y -= v * dt
			drop.sway = sin(_t * 0.9) * 0.07 * clampf((drop.pos.y - gy) / 12.0, 0.0, 1.0)
			if drop.pos.y <= gy: _touch_down(false)
			else: _pose_crate()
		"down":
			if art.chute.visible:                    # the canopy sinks and is gone
				drop["sink"] = float(drop.get("sink", 0.0)) + dt
				var k: float = clampf(drop.sink / 2.6, 0.0, 1.0)
				art.chute.scale = Vector3(1.0 + k * 0.25, maxf(0.02, 1.0 - k), 1.0 + k * 0.25); art.chute.rotation.z = k * 0.9
				if k >= 1.0: art.chute.visible = false
			var burn: float = clampf((drop.until - game.game_min) / 20.0, 0.0, 1.0)
			art.smoke.emitting = burn > 0.0
			art.glow.light_energy = burn * (1.6 + sin(_t * 9.0) * 0.3)
			if burn <= 0.0 and drop.inv.stacks.is_empty() and Vector2(drop.pos.x - game.player.pos.x, drop.pos.z - game.player.pos.z).length() > 60.0:
				_end_drop()

func _car_near() -> bool:
	var v = game.modules.get("sys_vehicles")
	return v != null and v.driving != null and Vector2(v.driving.pos.x - drop.pos.x, v.driving.pos.z - drop.pos.z).length() < 5.0

func _pose_crate() -> void:
	art.crate.global_transform = Transform3D(Basis.from_euler(Vector3(drop.sway, drop.yaw, drop.sway * 0.6)), drop.pos)

func _touch_down(quiet: bool) -> void:
	drop.pos.y = WorldData.height_at(drop.pos.x, drop.pos.z); drop.sway = 0.0
	drop.phase = "down"
	# it lands square to the world so its collider is exactly its shape
	drop.yaw = round(drop.yaw / (PI * 0.5)) * PI * 0.5
	_pose_crate()
	art.crate.visible = true; art.chute.visible = not quiet
	var turned: bool = int(round(drop.yaw / (PI * 0.5))) % 2 != 0
	var h := Vector3((Drop.CRATE.z if turned else Drop.CRATE.x) * 0.5, 0, (Drop.CRATE.x if turned else Drop.CRATE.z) * 0.5)
	var ref := {"kind": "supply"}
	var a: Vector3 = drop.pos - h - Vector3(0, 0.15, 0); var b: Vector3 = drop.pos + h + Vector3(0, Drop.CRATE.y, 0)
	# (cells it does not take over keep what they had: remember them all)
	drop["cells"] = []
	for x in range(int(floor(a.x)) - 1, int(floor(b.x)) + 2):
		for z in range(int(floor(a.z)) - 1, int(floor(b.z)) + 2):
			var i := WorldData.nav_index(x + 0.5, z + 0.5)
			if i >= 0: drop.cells.append([i, WorldData.nav[i]])
	drop.box = WorldData.add_box(a, b, "supply", ref)
	if quiet:
		return
	drop.until = game.game_min + SMOKE_MIN
	Sfx.play("wood_break", {"pos": drop.pos, "volume": 1.1, "pitch": 0.6}); Sfx.play("machine_place", {"pos": drop.pos, "volume": 1.3, "pitch": 0.7})
	game.fx.dust(drop.pos + Vector3(0, 0.1, 0))
	var pd: float = game.player.pos.distance_to(drop.pos)
	if pd < 25.0: game.player.cam_shake = maxf(game.player.cam_shake, 0.5 * (1.0 - pd / 25.0))
	if game.zombies != null:
		game.zombies.noise(drop.pos, 70.0)
		for z in game.zombies._active.duplicate():
			if z.state != &"dead" and Vector2(z.pos.x - drop.pos.x, z.pos.z - drop.pos.z).length() < 1.1: game.zombies.damage(z, 500.0, Vector3.DOWN, {"by_player": false, "part": 1})
	if Vector2(game.player.pos.x - drop.pos.x, game.player.pos.z - drop.pos.z).length() < 1.2 and absf(game.player.pos.y - drop.pos.y) < 2.0:
		var res := WorldData.resolve(game.player.pos, 0.34, 1.75); game.player.pos = res.pos
		game.hurt_player("torso", "scratch", 12.0, drop.pos, "The crate catches you as it lands!")

func open_crate() -> void:
	if drop == null or drop.phase != "down": return
	var show := func() -> void:
		if drop == null: return
		drop.seen = true
		game._open_inventory({"label": "Supply crate", "inv": drop.inv, "ref": {"kind": "supply"}})
	if drop.seen:
		show.call(); return
	Sfx.play("wood_break", {"pos": drop.pos, "volume": 0.5, "pitch": 1.2})
	game.start_action("Prying the lid off…", 2.2, func() -> void:
		game.player.gain_xp("scavenging", 12.0, game.game_min)
		show.call(), true)

func _lift_crate() -> void:
	if drop != null and drop.box != null:
		var now: Array = []
		for c in drop.cells: now.append([WorldData.nav[c[0]], WorldData.nav_ref.get(c[0])])
		WorldData.remove_box(drop.box); drop.box = null
		for k in drop.cells.size():          # exactly as the ground was, and as others have made it since
			var i: int = drop.cells[k][0]
			if WorldData.nav[i] != WorldData.NAV_FREE: continue
			var x := i % WorldData.NAV_N - WorldData.HALF; var z := floorf(float(i) / WorldData.NAV_N) - WorldData.HALF
			if int(now[k][0]) != WorldData.NAV_SOLID and int(now[k][0]) != WorldData.NAV_FREE and int(now[k][0]) != 61:
				WorldData.nav[i] = now[k][0]
				if now[k][1] != null: WorldData.nav_ref[i] = now[k][1]
				continue
			for o in WorldData.query(x + 0.01, z + 0.01, x + 0.99, z + 0.99):
				if o is WorldData.Box and o.solid and o.max.y > drop.pos.y + 0.6 and o.min.y < drop.pos.y + 1.6 and o.max.x > x + 0.01 and o.min.x < x + 0.99 and o.max.z > z + 0.01 and o.min.z < z + 0.99:
					WorldData.nav[i] = WorldData.NAV_SOLID
		drop.cells = []

func _end_drop() -> void:
	_lift_crate(); drop = null
	if art != null:
		art.fly(false); art.crate.visible = false; art.smoke.emitting = false; art.glow.light_energy = 0.0
		art.chute.rotation = Vector3.ZERO; art.chute.scale = Vector3.ONE

func mod_process(dt: float, _dt_min: float, _ui: bool) -> void:
	_t += dt
	if Engine.get_process_frames() % 30 == 0: _sweep()
	if drop != null: _run_drop(dt)
	if game.game_min >= next_drop:
		if drop != null and (drop.phase != "down" or Vector2(drop.pos.x - game.player.pos.x, drop.pos.z - game.player.pos.z).length() < 40.0):
			next_drop = game.game_min + 60.0
		elif game.hours() < 7.0 or game.hours() > 18.0:
			next_drop = game.game_min + 60.0                 # slept past it: by daylight, then
		else:
			next_drop = game.game_min + (game.rng.randf_range(2600.0, 3100.0) if call_drop() else 90.0)
