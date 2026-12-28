extends SceneTree
## Cars: colliders and nav as the town left them, getting in and out, driving a long way without passing through
## anything, fuel, knocks, the dead, saving.
##   -- --part=stand | drive | dead      one part only (default: all)

var W: Node
var game
var V
var p
var passed := 0
var failed := 0
const ROAD := Vector3(-158, 0, 0.5)     # the main street, just inside the roadblock: a clear run east
var nav0 := PackedByteArray()          # the exporter's grid, straight from the file

func _initialize() -> void: _run()

func check(name: String, ok: bool, extra := "") -> void:
	print(("PASS  " if ok else "FAIL  ") + name + ("   [" + extra + "]" if extra != "" else ""))
	if ok: passed += 1
	else: failed += 1

func frames(n: int) -> void:
	for i in n: await process_frame

func _run() -> void:
	await process_frame
	W = root.get_node("WorldData")
	nav0 = W.nav.duplicate()
	game = load("res://main.tscn").instantiate(); root.add_child(game)
	while not game.booted: await process_frame
	var part := "all"
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--part="): part = a.substr(7)
	V = game.modules.sys_vehicles
	if part in ["all", "stand"]: _takeover()
	game.new_game("police"); p = game.player
	game.zombies.director_enabled = false
	await frames(3)
	if part in ["all", "stand"]: await _stand()
	if part in ["all", "drive"]: await _drive()
	if part in ["all", "dead"]: await _dead()
	print("==== %d passed, %d failed ====" % [passed, failed])
	quit(1 if failed > 0 else 0)

func clear_dead() -> void:
	game.zombies.clear()

## the first car that is not a wreck, of a kind if given
func car(kind := "", skip := []):
	for c in V.cars:
		if not c.wreck() and (kind == "" or c.variant == kind) and not skip.has(c.id): return c
	return null

# ------------------------------------------------------------------
func _takeover() -> void:
	check("all the town's cars are taken over", V.ready_ok and V.cars.size() == 46)
	# the rule this module fills cells by agrees with the exporter's grid around every car
	var bad := 0; var n := 0
	for c in V.cars:
		var b = V._export[c.id]
		for idx in V._cells(b.min.x - 4.0, b.min.z - 4.0, b.max.x + 4.0, b.max.z + 4.0):
			if V._orig.has(idx) or V._claims.has(idx): continue
			n += 1
			if nav0[idx] == 255 and not V.blocked_by_others(idx): bad += 1
	check("every closed cell near a car is closed by something", bad == 0, "%d of %d cells differ" % [bad, n])
	var solid := 0
	for c in V.cars:
		if c.boxes.size() >= 3 and not c.cells.is_empty(): solid += 1
	check("every car stands on its own boxes and nav cells", solid == 46)

func _stand() -> void:
	clear_dead()
	# the outline: solid inside, clear a hand's breadth outside, at every angle
	var c = car("sedan"); var worst_in := 0; var far := 0.0
	var home: Vector3 = c.home.pos; var hy: float = c.home.yaw
	V._lift(c)
	var flat := Vector3(24, 0, 30)
	for k in 24:
		c.put(Vector3(c.home.pos), k * TAU / 24.0)
		var bs: Array = c.bands()
		for i in 60:
			for j in 24:
				var q: Vector3 = c.pos + c.f() * lerpf(c.hull.z0, c.hull.z1, i / 59.0) * 0.998 + c.l() * lerpf(-c.hull.hw, c.hull.hw, j / 23.0) * 0.998
				var inside := false
				for b in bs:
					if q.x >= b[0].x and q.x <= b[1].x and q.z >= b[0].z and q.z <= b[1].z: inside = true
				if not inside: worst_in += 1
		for b in bs:
			for q in [Vector2(b[0].x, b[0].z), Vector2(b[1].x, b[0].z), Vector2(b[0].x, b[1].z), Vector2(b[1].x, b[1].z)]:
				far = maxf(far, c.gap(q.x, q.y))
	check("the boxes hold the whole outline at every angle", worst_in == 0, "%d gaps" % worst_in)
	check("and stick out no more than a hand", far < 0.25, "%.2f m" % far)
	c.put(home, hy); V._stand(c)
	# a round trip changes nothing: nav, colliders, floors
	var before: PackedByteArray = W.nav.duplicate(); var refs: int = W.nav_ref.size(); var nb: int = W._boxes.size()
	p.pos = home + Vector3(3, 0, 0)
	c.keys = true
	V.enter(c)
	check("in the driver's seat", V.driving == c and game._mod_any("mod_blocks_control"))
	var open := true
	for idx in V._cells(home.x - 1.0, home.z - 1.0, home.x + 1.0, home.z + 1.0):
		if W.nav[idx] != 0 and not V.blocked_by_others(idx): open = false
	check("the nav is open where it stood", open)
	await frames(4)
	check("got out", V.leave())
	check("nothing changed by getting in and out", W.nav == before and W.nav_ref.size() == refs and W._boxes.size() == nb and not c.moved)
	check("the street's own picture is back", V.statics.is_shown(c.entry) and c.model == null)
	# getting out: always outside, always with a way to go, even hard against walls
	var tries := 0; var bad := 0; var refused := 0; var rng := RandomNumberGenerator.new(); rng.seed = 4
	c = car("van")
	var bl: Array = game.world.buildings.values()
	for i in 400:
		var b: Dictionary = bl[rng.randi() % bl.size()].data
		var side := rng.randi() % 4
		var u := rng.randf_range(-0.5, 0.5)
		var x: float = float(b.x) + (u * float(b.w) if side < 2 else (float(b.w) * 0.5 + rng.randf_range(1.2, 3.4)) * (1.0 if side == 2 else -1.0))
		var z: float = float(b.z) + (u * float(b.d) if side >= 2 else (float(b.d) * 0.5 + rng.randf_range(1.2, 3.4)) * (1.0 if side == 0 else -1.0))
		V._lift(c)
		c.put(Vector3(x, 0, z), rng.randf() * TAU)
		c.refresh(true)
		if c.depth() > 0.001: continue
		tries += 1
		V.enter(c)
		if not V.leave():
			refused += 1; V._get_out(); V._stand(c); continue
		var q: Vector3 = p.pos
		var r: Dictionary = W.resolve(q, 0.32, 1.8)
		if r.hit or c.gap(q.x, q.z) < 0.3 or absf(q.y - W.ground_y(q.x, q.z, q.y)) > 0.05 or p.inside: bad += 1
	check("getting out beside walls: %d places" % tries, tries > 100 and bad == 0, "%d bad, %d refused" % [bad, refused])
	game.new_game("police"); p = game.player; clear_dead()
	var same := 0
	for i in before.size():
		if W.nav[i] != before[i]: same += 1
	check("a new game puts every car back", same == 0 and V.driving == null and W._boxes.size() == nb, "%d cells differ" % same)
	# keys, hotwiring, fuel, repair
	c = null
	for q in V.cars:
		if not q.wreck() and not q.keys and q.condition > 20.0: c = q; break
	V.enter(c)
	check("no keys: it does not start", not c.can_start())
	V.drive_override = {"thr": 1.0}
	await frames(60)
	check("and does not drive", c.vel.length() < 0.1 or absf(c.pitch) > 0.05)
	V.drive_override = {}
	c.speed = 0.0; c.vel = Vector2.ZERO
	V.hotwire(c)
	check("hotwiring needs the tool and the skill", game.action == null)
	p.inv.add("screwdriver", 1); p.bonus["engineering"] = 3
	var n := 0
	while not c.hotwired and n < 12:
		n += 1
		c.vel = Vector2.ZERO
		V.hotwire(c)
		while game.action != null: await process_frame
	check("hotwired in the end", c.hotwired and c.can_start(), "%d tries" % n)
	V.drive_override = null
	c.put(c.pos, c.yaw)
	check("out again", V.leave())
	c.fuel = 0.2; p.inv.add("gas_can", 1)
	p.pos = c.pos + c.l() * 2.0
	var can = p.inv.find("gas_can")
	game.use_item(int(can.uid))
	while game.action != null: await process_frame
	check("a gas can fills half the tank", absf(c.fuel - 0.7) < 0.01 and p.inv.count("gas_can") == 0 and p.inv.count("gas_can_empty") == 1, "%.2f" % c.fuel)
	V._siphon(c)
	while game.action != null: await process_frame
	check("and can be siphoned back", absf(c.fuel - 0.2) < 0.01 and p.inv.count("gas_can") == 1)
	c.condition = 30.0; p.inv.add("repair_kit", 1)
	game.use_item(int(p.inv.find("repair_kit").uid))
	while game.action != null: await process_frame
	check("a repair kit mends it", absf(c.condition - 80.0) < 0.1 and p.inv.count("repair_kit") == 0)
	# through the game's own crosshair
	p.pos = c.pos + c.l() * 2.2; p.pos.y = W.ground_y(p.pos.x, p.pos.z, p.pos.y)
	p.yaw = atan2(c.l().x, c.l().z); p.pitch = -0.35
	game.target = game._find_interact()
	check("the prompt offers the door", game._prompt(game.target) == "[E]  Get in", str(game._prompt(game.target)))
	game._interact()
	check("E gets in", V.driving == c)
	game.target = game._find_interact(); game._interact()
	check("E gets out", V.driving == null)
	# the trunk, from behind
	var tr = c.container
	if tr != null:
		p.pos = c.pos - c.f() * 3.9; p.pos.y = W.ground_y(p.pos.x, p.pos.z, p.pos.y)
		p.yaw = c.yaw + PI; p.pitch = -0.35
		var t = game._find_interact()
		check("the trunk opens from behind", t != null and is_same(t, tr), str(t.get("prompt", t.get("label", ""))) if t != null else "nothing")

# ------------------------------------------------------------------
## is any part of the car inside something? checked here from scratch, not with the car's own sweep
func pen(c) -> float:
	var worst := 0.0
	var hw: float = c.hull.hw - 0.02
	var up := tan(c.pitch)
	for o in W.query(c.pos.x - 3.4, c.pos.z - 3.4, c.pos.x + 3.4, c.pos.z + 3.4):
		if c.boxes.has(o): continue
		for i in 17:
			var a := lerpf(c.hull.z0 + 0.02, c.hull.z1 - 0.02, i / 16.0)
			var base: float = c.pos.y + a * up
			for j in 7:
				if i > 0 and i < 16 and j > 0 and j < 6: continue
				var q: Vector3 = c.pos + c.f() * a + c.l() * lerpf(-hw, hw, j / 6.0)
				var d := 0.0
				if o.get("tag") != null:
					var stands: bool = o.tag != "foundation" and o.max.y > W.height_at((o.min.x + o.max.x) * 0.5, (o.min.z + o.max.z) * 0.5) + 0.42
					if (o.max.y <= base + 0.32 and (c.airborne or not stands)) or o.min.y >= base + c.hull.h: continue
					d = minf(minf(q.x - o.min.x, o.max.x - q.x), minf(q.z - o.min.z, o.max.z - q.z))
				else:
					if (o.y1 <= base + 0.32 and (c.airborne or o.y1 < W.height_at(o.x, o.z) + 0.42)) or o.y0 >= base + c.hull.h: continue
					d = o.r - Vector2(q.x - o.x, q.z - o.z).length()
				worst = maxf(worst, d)
			# thin things between the sample points: their centre inside the car
			if o.get("tag") == null and c.gap(o.x, o.z) < 0.0 and o.y1 > c.pos.y + 0.7 and o.y0 < c.pos.y + 0.5: worst = maxf(worst, -c.gap(o.x, o.z))
	return worst

func _drive() -> void:
	clear_dead()
	var c = car("police")
	c.keys = true; c.fuel = 1.0; c.condition = 100.0
	V.enter(c)
	# flat out along the road
	V._lift(c); c.put(ROAD, PI / 2.0)
	V.drive_override = {"thr": 1.0, "steer": 0.0}
	var t := 0; var top := 0.0; var t100 := 0
	while t < 60 * 12 and c.pos.x < 20.0:
		await process_frame; t += 1
		top = maxf(top, c.speed)
		if c.speed > 20.0 and t100 == 0: t100 = t
	print("      top %.1f m/s, 72 km/h after %.1f s, at %s" % [top, t100 / 60.0, c.pos])
	check("it gets up to speed on the road", top > 18.0)
	# braking distance from 20 m/s
	c.put(ROAD, PI / 2.0); c.vel = Vector2(20, 0)
	V.drive_override = {"thr": -1.0}
	var x0: float = c.pos.x
	await process_frame
	while c.speed > 0.1: await process_frame
	check("it stops from 72 km/h in a car's distance", c.pos.x - x0 > 12.0 and c.pos.x - x0 < 40.0, "%.1f m" % (c.pos.x - x0))
	# (the measure itself notices a car standing in a wall)
	var wall = null
	for b in W._boxes.values():
		if b.tag == "wall" and b.max.y - b.min.y > 2.5 and W.height_at(b.min.x, b.min.z) > b.min.y - 0.6: wall = b; break
	c.put((wall.min + wall.max) * 0.5, 0.3); c.refresh(true)
	check("the test can tell when a car is in a wall", pen(c) > 0.05 and c.depth() > 0.05, "%.2f, the car itself says %.2f" % [pen(c), c.depth()])
	c.put(ROAD, PI / 2.0)
	# every gait and place: straight at things, at speed, at many angles, in the town and the forest
	var rng := RandomNumberGenerator.new(); rng.seed = 99
	var worst := 0.0; var wp := Vector3.ZERO; var under := 0.0; var jump := 0.0; var n := 0; var hits := 0; var crossed := 0; var cam_in := 0; var cam_under := 0
	var town: Dictionary = W.info.town
	var kinds := [car("sedan"), car("pickup"), car("van"), car("hatchback"), c]
	V.leave()
	for run in 120:
		var q = kinds[run % kinds.size()]
		if V.driving != q:
			if V.driving != null:
				V.driving.vel = Vector2.ZERO; V.driving.speed = 0.0; V.driving.slide = 0.0
				if not V.leave(): V._get_out()
			q.keys = true
			V.enter(q)
		q.fuel = 1.0
		q.condition = 100.0
		# a clear place to start from
		for k in 400:
			var forest := run % 3 == 2
			var x := rng.randf_range(-300, 300) if forest else rng.randf_range(float(town.x0) + 5.0, float(town.x1) - 5.0)
			var z := rng.randf_range(-300, 300) if forest else rng.randf_range(float(town.z0) + 5.0, float(town.z1) - 5.0)
			if W.water_depth(x, z) > 0.0 or not W.floor_at(x, z).is_empty(): continue
			q.put(Vector3(x, 0, z), rng.randf() * TAU); q.refresh(true)
			if q.depth() < 0.0005: break
		# at something: the nearest wall, trunk, fence or car
		var near: Array = W.query(q.pos.x - 22.0, q.pos.z - 22.0, q.pos.x + 22.0, q.pos.z + 22.0)
		if not near.is_empty() and run % 4 != 3:
			var o = near[rng.randi() % near.size()]
			var ox: float = (o.min.x + o.max.x) * 0.5 if o.get("tag") != null else o.x
			var oz: float = (o.min.z + o.max.z) * 0.5 if o.get("tag") != null else o.z
			var y1 := atan2(ox - q.pos.x, oz - q.pos.z)
			var y0: float = q.yaw
			q.put(q.pos, y1); q.refresh(true)
			if q.depth() > 0.0005: q.put(q.pos, y0)
		var v0 := rng.randf_range(6.0, 30.0)
		q.vel = Vector2(q.f().x, q.f().z) * v0
		var st := rng.randf_range(-0.4, 0.4)
		for i in 150:
			if i % 25 == 24: st = rng.randf_range(-1.0, 1.0)
			V.drive_override = {"thr": 1.0 if i % 60 < 45 else -1.0, "steer": st, "hand": i % 50 > 42}
			var a: Vector3 = q.pos
			await process_frame
			_heal()
			n += 1
			if q.impact > 1.0: hits += 1
			var d := pen(q)
			if d > worst: worst = d; wp = q.pos
			under = maxf(under, W.height_at(q.pos.x, q.pos.z) - 0.13 - q.pos.y)
			jump = maxf(jump, Vector2(q.pos.x - a.x, q.pos.z - a.z).length() - 0.62)
			# the middle never passes through a wall
			var from := a + Vector3(0, 0.9, 0); var to: Vector3 = q.pos + Vector3(0, 0.9, 0)
			if from.distance_to(to) > 0.01:
				var h: Dictionary = W.raycast(from, (to - from).normalized(), from.distance_to(to), false)
				if h.t < from.distance_to(to) and not q.boxes.has(h.obj): crossed += 1
			var cp: Vector3 = game.cam.global_position
			if cp.y < W.height_at(cp.x, cp.z) + 0.2: cam_under += 1
			for o in W.query(cp.x - 0.05, cp.z - 0.05, cp.x + 0.05, cp.z + 0.05):
				if o.get("tag") != null and not q.boxes.has(o) and cp.y > o.min.y and cp.y < o.max.y and cp.x > o.min.x and cp.x < o.max.x and cp.z > o.min.z and cp.z < o.max.z: cam_in += 1
	check("%d frames at speed in town and forest (%d knocks): never inside anything" % [n, hits], worst < 0.05 and hits > 60, "worst %.3f m at %s" % [worst, wp])
	check("never through a wall", crossed == 0, "%d" % crossed)
	check("never under the ground, never a leap", under <= 0.001 and jump <= 0.0, "%.3f %.3f" % [under, jump])
	check("the camera is never in a wall or the ground", cam_in == 0 and cam_under == 0, "%d %d" % [cam_in, cam_under])
	# leave the last one where it stopped: exact again
	var q = V.driving
	q.vel = Vector2.ZERO; q.put(q.pos, q.yaw)
	V.drive_override = {}
	var ok: bool = V.leave()
	if not ok: V._get_out(); V._stand(q)
	var nb: int = W._boxes.size()
	var snap: PackedByteArray = W.nav.duplicate()
	var data = JSON.parse_string(JSON.stringify(V.mod_save()))
	V.mod_load(data); V.mod_started(false)
	var diff := 0
	for i in snap.size():
		if W.nav[i] != snap[i]: diff += 1
	check("saved and loaded: the same grid and colliders", diff == 0 and W._boxes.size() == nb, "%d cells, %d boxes against %d" % [diff, W._boxes.size(), nb])
	# saved at the wheel
	q = car("pickup"); V.enter(q)
	var fuel: float = q.fuel; var at: Vector3 = q.pos
	data = JSON.parse_string(JSON.stringify(V.mod_save()))
	V.mod_load(data); V.mod_started(false)
	check("saved at the wheel: back at the wheel", V.driving != null and V.driving.id == q.id and V.driving.pos.distance_to(at) < 0.05 and absf(V.driving.fuel - fuel) < 0.001)
	await frames(3)
	# fuel
	q = V.driving; q.fuel = 0.004; q.condition = 100.0
	V._lift(q); q.put(ROAD, PI / 2.0)
	V.drive_override = {"thr": 1.0}
	var i := 0
	while q.fuel > 0.0 and i < 900: await process_frame; i += 1
	check("fuel is used up by driving", q.fuel == 0.0 and i > 60, "%.1f s for 0.4%%" % (i / 60.0))
	i = 0
	while absf(q.speed) > 0.3 and i < 1500: await process_frame; i += 1
	check("and then it rolls to a stop", absf(q.speed) <= 0.31 or absf(q.pitch) > 0.03)
	V.drive_override = {}
	# everything back
	game.new_game("police"); p = game.player
	var d2 := 0
	for idx in nav0.size():
		if W.nav[idx] == nav0[idx] or V._orig.has(idx) or V._claims.has(idx): continue
		if W.nav[idx] in [30, 45] or W.nav_ref.has(idx): continue        # doors and windows are marked when the town is built
		d2 += 1
	check("after all that a new game has the town's own grid", d2 == 0, "%d cells differ" % d2)
	V.drive_override = null

func _heal() -> void:
	for k in p.stats.parts:
		p.stats.parts[k].wounds.clear(); p.stats.parts[k].hp = 100.0

# ------------------------------------------------------------------
func _dead() -> void:
	clear_dead()
	var c = car("sedan"); c.keys = true; c.fuel = 1.0; c.condition = 100.0
	V.enter(c)
	V._lift(c); c.put(ROAD, PI / 2.0); c.vel = Vector2(16, 0)
	V.drive_override = {"thr": 1.0}
	for i in 14: game.zombies.spawn(-142.0 + i * 5.0, 0.5 + (i % 3 - 1) * 0.6, 2 if i == 9 else 0)
	await frames(2)
	var inside := 0; var v1: float = c.speed
	for i in 300:
		await process_frame
		for z in game.zombies.list:
			if String(z.state) in ["dead", "down", "rise"] or z.crawler: continue
			if c.gap(z.pos.x, z.pos.z) < 0.02 and absf(z.pos.y - c.pos.y) < 1.5: inside += 1
	var dead := 0
	for z in game.zombies.list:
		if String(z.state) == "dead": dead += 1
	check("it runs them down", dead >= 5 and p.kills >= 5 and V._zhit.size() >= 11, "struck %d of 14, %d dead" % [V._zhit.size(), dead])
	check("nobody stands inside the car", inside == 0, "%d body-frames" % inside)
	check("it costs the car", c.condition < 95.0, "condition %.0f, %.1f to %.1f m/s" % [c.condition, v1, c.speed])
	# a crowd round a standing car
	clear_dead(); _heal()
	V.drive_override = {}
	c.put(ROAD, PI / 2.0); c.condition = 100.0; c.glass = 100.0
	for i in 16:
		var a := TAU * i / 16.0
		var z = game.zombies.spawn(c.pos.x + cos(a) * 7.0, c.pos.z + sin(a) * 7.0, 0)
		z.alerted = 8.0; z.last_seen = p.pos; game.zombies._set_state(z, &"chase")
	inside = 0
	var near := 0; var wounds0 := _wounds(); var hurt_at := -1; var broke_at := -1; var hp := false
	for i in 60 * 14:
		await process_frame
		for z in game.zombies.list:
			if String(z.state) in ["dead", "down", "rise"] or z.crawler: continue
			if c.gap(z.pos.x, z.pos.z) < 0.02: inside += 1
		if broke_at < 0 and c.glass <= 0.0: broke_at = i
		if hurt_at < 0 and _wounds() > wounds0: hurt_at = i
		if game.state != "play": break
	for z in game.zombies.list:
		if c.gap(z.pos.x, z.pos.z) < 1.2: near += 1
	check("they crowd round and beat on it", near >= 8 and c.condition < 95.0, "%d at the car, condition %.0f" % [near, c.condition])
	check("they stay outside it", inside == 0, "%d body-frames" % inside)
	check("the glass holds them off for a while", broke_at < 0 or broke_at > 60, "broke after %.1f s" % (broke_at / 60.0))
	check("and nobody is hurt behind it", hurt_at < 0 or (broke_at >= 0 and hurt_at >= broke_at), "hurt after %.1f s" % (hurt_at / 60.0))
	# getting away through them
	_heal(); c.condition = 100.0
	V.drive_override = {"thr": 1.0}
	inside = 0
	var x0: float = c.pos.x
	for i in 240:
		await process_frame
		for z in game.zombies.list:
			if String(z.state) in ["dead", "down", "rise"] or z.crawler: continue
			if c.gap(z.pos.x, z.pos.z) < 0.02 and absf(z.pos.y - c.pos.y) < 1.5: inside += 1
	check("it can pull away through the crowd", c.pos.x - x0 > 15.0 and inside == 0, "%.0f m, %d" % [c.pos.x - x0, inside])
	clear_dead(); _heal(); c.condition = 100.0
	await _living(c)
	V.drive_override = null
	V.driving.vel = Vector2.ZERO; V.driving.speed = 0.0; V.driving.slide = 0.0
	clear_dead()
	V.leave()
	check("blows reach the player on foot again", game.zombies.player_attacked.is_connected(game._player_attacked) and not game.zombies.player_attacked.is_connected(V._struck))

## animals and townspeople, where those modules are there
func _living(c) -> void:
	var wild = game.modules.get("sys_animals"); var town = game.modules.get("sys_town")
	if wild != null:
		wild.debug_calm = true
		c.put(ROAD, PI / 2.0); c.vel = Vector2(15, 0); V.drive_override = {"thr": 1.0}
		var herd: Array = []
		for i in 4:
			var a = wild.spawn("deer", -140.0 + i * 0.1, 0.5 + (i - 1.5) * 0.2)
			if a != null: herd.append(a)
		var hurt := 0; var under := 0
		for i in 150:
			await process_frame
			for a in herd:
				if not a.dead and c.gap(a.pos.x, a.pos.z) < 0.02: under += 1
		for a in herd: hurt += 1 if a.dead or a.hp < a.max_hp else 0
		check("deer do not run through it", under <= 3 and (hurt > 0 or herd.is_empty()), "%d of %d struck, %d body-frames" % [hurt, herd.size(), under])
	if town != null and town.get("people") != null:
		c.put(ROAD, PI / 2.0); c.vel = Vector2(12, 0); V.drive_override = {"thr": 1.0}
		var r = town.people.spawn(Vector3(-140, W.height_at(-140, 0.5), 0.5))
		var under := 0; var hp: float = r.hp
		for i in 150:
			await process_frame
			if town.people.present(r) and c.gap(r.pos.x, r.pos.z) < 0.1: under += 1
		check("nor do people, and nobody dies of it", under == 0 and not r.dead and r.hp < hp, "hp %.0f to %.0f, %d body-frames" % [hp, r.hp, under])
		r.pos = Vector3(-130, W.height_at(-130, 0.5), 0.5); r.fixed = true; town.people._place(r)
		c.put(ROAD, PI / 2.0); c.vel = Vector2(12, 0); under = 0
		for i in 200:
			r.pos = Vector3(-130, W.height_at(-130, 0.5), 0.5); r.fixed = true
			await process_frame
			if c.gap(r.pos.x, r.pos.z) < 0.1: under += 1
		check("it stops short of one who cannot move", under == 0 and c.pos.x < -130.0, "x %.1f, %d" % [c.pos.x, under])
		town.people.forget(r)

func _wounds() -> int:
	var n := 0
	for k in p.stats.parts: n += p.stats.parts[k].wounds.size()
	return n
