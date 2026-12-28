extends SceneTree
## Thrown weapons, fire, searching the dead and the supply drop. Run headless.
var game
var W
var T
var L
var ok := 0
var bad := 0
func _initialize() -> void: _run()
func check(n: String, c: bool, note := "") -> void:
	if c: ok += 1
	else: bad += 1
	print(("PASS  " if c else "FAIL  ") + n + ("   [" + note + "]" if note != "" else ""))
func grid() -> Array: return [W.nav.duplicate(), W._boxes.size(), W._circles.size(), W.nav_ref.size()]
func same(a: Array, b: Array) -> int:
	var n := 0
	if a[0] != b[0]:
		for i in a[0].size(): n += 1 if a[0][i] != b[0][i] else 0
	if OS.get_cmdline_user_args().has("--trace"):
		var kinds := {}
		for i in a[0].size():
			if a[0][i] != b[0][i]: kinds["%d>%d" % [a[0][i], b[0][i]]] = int(kinds.get("%d>%d" % [a[0][i], b[0][i]], 0)) + 1
		print("   grid ", kinds, " boxes ", a[1], ">", b[1], " circles ", a[2], ">", b[2], " refs ", a[3], ">", b[3])
	return n + absi(a[1] - b[1]) + absi(a[2] - b[2]) + absi(a[3] - b[3])
func at(x: float, z: float) -> Vector3: return Vector3(x, W.height_at(x, z), z)
func heal() -> void:
	for k in game.player.stats.parts: game.player.stats.parts[k].wounds.clear()
func hurts() -> int:
	var n := 0
	for k in game.player.stats.parts: n += game.player.stats.parts[k].wounds.size()
	return n
func calm() -> void:
	game.zombies.clear(); game.zombies.director_enabled = false
	heal()
func run(secs: float) -> void:
	for i in int(secs * 60.0): T.mod_process(1.0 / 60.0, 0.0, true)
func open_spot(near: Vector3, r := 9.0) -> Vector3:
	for i in 4000:
		var a := i * 2.39996; var d := sqrt(float(i)) * 2.0
		var p := at(near.x + cos(a) * d, near.z + sin(a) * d)
		if L.clearing(p.x, p.z, r): return p
	return Vector3.INF
func in_wall(p: Vector3) -> bool:
	for o in W.query(p.x - 0.1, p.z - 0.1, p.x + 0.1, p.z + 0.1):
		if "min" in o:
			if o.solid and p.x > o.min.x + 0.005 and p.x < o.max.x - 0.005 and p.y > o.min.y + 0.005 and p.y < o.max.y - 0.005 and p.z > o.min.z + 0.005 and p.z < o.max.z - 0.005: return true
		elif p.y < o.y1 - 0.01 and p.y > o.y0 and Vector2(o.x - p.x, o.z - p.z).length() < o.r - 0.01: return true
	return false

func _run() -> void:
	await process_frame
	W = root.get_node("WorldData")
	game = load("res://main.tscn").instantiate(); root.add_child(game)
	while not game.booted: await process_frame
	game.set_process(false)
	game.new_game("police")
	T = game.modules.get("sys_throw"); L = game.modules.get("sys_loot")
	if T == null or L == null: print("FAIL  modules"); print("==== 0 passed, 1 failed ===="); quit(1); return
	calm()
	_throws(); _hand(); _bang(); _fire(); _bodies(); _supply()
	print("==== %d passed, %d failed ====" % [ok, bad])
	quit(0 if bad == 0 else 1)

func _throws() -> void:
	var rng := RandomNumberGenerator.new(); rng.seed = 7
	var walls := 0; var under := 0; var cross := 0; var steps := 0; var roofs := 0; var broke := 0
	var g0 := grid()
	var homes: Array = game.world.buildings.values()
	for k in 420:
		var b: Dictionary = homes[k % homes.size()].data
		var from := Vector3(float(b.x) + rng.randf_range(-0.5, 0.5) * (float(b.w) + 10.0), 0, float(b.z) + rng.randf_range(-0.5, 0.5) * (float(b.d) + 10.0))
		from.y = W.ground_y(from.x, from.z, float(b.floorY) + 0.4) + 1.5
		if W.resolve(from - Vector3(0, 1.5, 0), 0.3, 1.7).hit: continue
		var a := rng.randf() * TAU; var up := rng.randf_range(-0.5, 1.1)
		var v := Vector3(cos(a) * cos(up), sin(up), sin(a) * cos(up)) * rng.randf_range(8.0, 18.0) + Vector3(0, 3.5, 0)
		T.toss("pipe_bomb" if k % 3 != 0 else "molotov", from, v)
		var f: Dictionary = T.flying[-1]
		var last: Vector3 = f.pos
		for i in 130:
			var alive: bool = T._fly(f, 1.0 / 60.0) if f.t < 2.25 or f.id == "molotov" else false
			steps += 1
			var p: Vector3 = f.pos
			if in_wall(p): walls += 1
			if p.y < W.height_at(p.x, p.z) - 0.02:
				under += 1
				if OS.get_cmdline_user_args().has("--trace"): print("   under ", p, " by ", W.height_at(p.x, p.z) - p.y, " from ", last, " v ", f.vel, " rest ", f.rest)
			var d := p - last
			if d.length() > 1e-4 and W.raycast(last, d.normalized(), d.length(), false).t < d.length() - 0.01: cross += 1
			for r in T._roofs:
				if p.x > r[0] and p.x < r[2] and p.z > r[1] and p.z < r[3] and ((last.y < r[4] and p.y > r[4] + 0.02) or (last.y > r[5] and p.y < r[5] - 0.02)) and last.x > r[0] and last.x < r[2] and last.z > r[1] and last.z < r[3]: roofs += 1
			last = p
			if not alive: break
		f.node.queue_free(); T.flying.clear()
		for q in T.fires: T._quench(q)
		T.fires.clear()
	var panes := 0
	for id in game.world.windows:
		if game.world.windows[id].broken: broke += 1
	for i in W.nav.size():
		if g0[0][i] != W.nav[i]:
			if g0[0][i] == 45 and W.nav[i] == 0: panes += 1        # a pane that broke is a way through
			else: panes += 100000
	check("420 throws in and round every building: never in a wall", walls == 0, "%d of %d steps, %d windows broken on the way" % [walls, steps, broke])
	check("never through one", cross == 0, str(cross))
	check("never under the ground", under == 0, str(under))
	check("never through a ceiling or a roof", roofs == 0, str(roofs))
	check("nothing of the grid changed but the windows that broke", panes < 100000 and (panes > 0) == (broke > 0) and W._boxes.size() == g0[1], "%d cells" % panes)

func _hand() -> void:
	var p = game.player
	var spot := open_spot(Vector3(-60, 0, -100)); p.pos = spot; p.yaw = 0.6; p.pitch = 0.1
	p.inv.add("molotov", 2); var st = p.inv.find("molotov"); p.equipped = st.uid
	game.fire_cooldown = 0.0
	check("a hand on the trigger only takes aim", T.mod_fire(st, null) and T._aim_stack != null and T.mod_blocks_attack() and p.inv.count("molotov") == 2)
	T._draw_hint()
	check("the arc is shown, and where it comes down", T._hint.visible and T._ring.visible)
	var land: Vector3 = T._ring.global_position
	T._aiming(true)
	check("a window opening puts it away again", T._aim_stack == null and p.inv.count("molotov") == 2 and T.flying.is_empty())
	T.mod_fire(st, null)
	check("and it stays away until the button is let go", T._aim_stack == null)
	T.mod_process(0.016, 0.0, false)
	game.fire_cooldown = 0.0; T.mod_fire(st, null); T._aiming(false)
	check("letting go throws one", p.inv.count("molotov") == 1 and T.flying.size() == 1 and game.fire_cooldown > 0.7)
	for i in 400:
		T.mod_process(1.0 / 60.0, 0.0, false)
		if T.flying.is_empty(): break
	check("it bursts where the arc said", T.fires.size() == 1 and T.fires[0].pos.distance_to(land) < 1.0, "%.2f m off" % (T.fires[0].pos.distance_to(land) if T.fires.size() else -1.0))
	T.clear()

func _bang() -> void:
	var p = game.player
	var spot := open_spot(Vector3(-60, 0, -100)); calm()
	p.pos = spot + Vector3(60, 0, 0); p.pos.y = W.height_at(p.pos.x, p.pos.z)
	var zs: Array = []
	for d in [1.0, 3.5, 6.0, 8.5]:
		var q := at(spot.x + d, spot.z); var z = game.zombies.spawn(q.x, q.z, 2); z.pos = q; z.hp = 1000.0; z.max_hp = 1000.0; zs.append(z)
	T.blast(spot)
	var lost: Array = []
	for z in zs: lost.append(1000.0 - z.hp)
	check("the blast falls off with distance", absf(lost[0] - 260.0 * (1.0 - 1.0 / 7.5)) < 6.0 and lost[1] < lost[0] and lost[2] < lost[1] and lost[3] == 0.0, str(lost))
	heal(); p.pos = at(spot.x, spot.z + 2.0); T.blast(spot)
	check("it does not spare the thrower", hurts() >= 1, "%d wounds" % hurts())
	heal(); p.pos = at(spot.x, spot.z + 9.0); T.blast(spot)
	check("out of its reach is out of its reach", hurts() == 0)
	T.toss("pipe_bomb", spot + Vector3(0, 1.5, 0), Vector3(3, 2, 0)); run(2.2)
	var still: bool = T.flying.size() == 1; run(0.3)
	check("the fuse runs out after %.1f s" % T.FUSE, still and T.flying.is_empty())
	# behind a wall
	var w = W.add_box(at(spot.x + 1.5, spot.z - 3.0), at(spot.x + 1.7, spot.z + 3.0) + Vector3(0, 3, 0), "test", null, false)
	calm(); var q2 := at(spot.x + 3.0, spot.z); var z2 = game.zombies.spawn(q2.x, q2.z, 2); z2.pos = q2; z2.hp = 1000.0
	T.blast(spot)
	check("a wall takes most of it", absf((1000.0 - z2.hp) - 260.0 * (1.0 - 3.0 / 7.5) * 0.25) < 6.0, "%.0f" % (1000.0 - z2.hp))
	W.remove_box(w)
	var V = game.modules.get("sys_vehicles")
	if V != null:
		var c = V.cars[0]
		for k in V.cars: if not k.wreck(): c = k; break
		var h: float = c.condition; p.pos = at(spot.x + 60.0, spot.z)
		T.blast(c.pos + c.l() * 2.0 + Vector3(0, 0.2, 0))
		check("a car beside it is the worse for it", c.condition < h - 15.0, "%.0f to %.0f" % [h, c.condition])
	game.new_game("police"); calm()

func _fire() -> void:
	var p = game.player
	var spot := open_spot(Vector3(-60, 0, -100)); calm()
	var g0 := grid()
	p.pos = at(spot.x + 40.0, spot.z)
	var z = game.zombies.spawn(spot.x + 1.0, spot.z, 2); z.pos = at(spot.x + 1.0, spot.z); z.hp = 1000.0
	var o = game.zombies.spawn(spot.x + 5.0, spot.z, 2); o.pos = at(spot.x + 5.0, spot.z); o.hp = 1000.0
	T.ignite(spot)
	check("the dead find burning ground hard going", W.nav_at(spot.x + 0.5, spot.z + 0.5) == T.FIRE_COST)
	run(2.0)
	check("fire takes 28 a second or so", 1000.0 - z.hp > 50.0 and 1000.0 - z.hp < 75.0, "%.0f in 2 s" % (1000.0 - z.hp))
	check("and nothing from one outside it", o.hp >= 999.0)
	heal(); p.pos = spot; run(1.2)
	check("it burns the player too", hurts() >= 1)
	p.pos = at(spot.x + 40.0, spot.z); run(5.0)
	var burning: bool = T.fires.size() == 1; run(2.2)
	check("ten seconds, then it is out", burning and T.fires.is_empty())
	check("and the grid is as it was", same(g0, grid()) == 0, str(same(g0, grid())))
	T.ignite(spot); T.ignite(spot + Vector3(2, 0, 0)); run(4.0); T._quench(T.fires[0]); T.fires.remove_at(0)
	check("one of two fires going out leaves the other's ground burning", W.nav_at(spot.x + 2.5, spot.z + 0.5) == T.FIRE_COST)
	T.mod_started(true)
	check("a new game puts everything out", T.fires.is_empty() and same(g0, grid()) == 0)
	calm()

func _bodies() -> void:
	var p = game.player
	var spot := open_spot(Vector3(-60, 0, -100)); calm()
	var n := 0; var bare := 0; var kinds := {}
	for i in 60:
		var z = game.zombies.spawn(spot.x + (i % 6) - 2.5, spot.z + int(i / 6.0) - 4.5, i % 6)
		game.zombies.damage(z, 1e5, Vector3.FORWARD, {})
	L._sweep()
	for z in L.bodies:
		var inv = L.fill(z); n += 1
		if inv.stacks.is_empty(): bare += 1
		for s in inv.stacks: kinds[s.id] = int(kinds.get(s.id, 0)) + 1
	check("sixty dead can be searched, some have nothing", n == 60 and bare > 3 and bare < 40 and kinds.size() >= 6, "%d bodies, %d bare, %s" % [n, bare, str(kinds)])
	var again = L.fill(L.bodies[0]); check("looking twice finds the same", is_same(again, L.fill(L.bodies[0])))
	calm(); L._sweep()
	var z = game.zombies.spawn(spot.x, spot.z, 0, 0, {"name": "Ada Reed"}); z.turned = true
	z.pos = spot; game.zombies.damage(z, 1e5, Vector3.FORWARD, {})
	L._sweep()
	var mid: Vector3 = L.lie(z)[0]
	p.pos = mid + Vector3(1.3, 0, 0); p.pos.y = W.height_at(p.pos.x, p.pos.z)
	var eye: Vector3 = p.eye(); var to := (mid + Vector3(0, 0.15, 0) - eye).normalized()
	var hit: Dictionary = L.mod_interact(eye, to, 2.6, INF)
	check("looking at a body offers a search", String(hit.get("prompt", "")).contains("Ada Reed"), String(hit.get("prompt", "")))
	check("looking away does not", L.mod_interact(eye, -to, 2.6, INF).is_empty())
	check("nor through a wall", L.mod_interact(eye, to, 2.6, 0.5).is_empty())
	hit.act.call()
	check("it takes a moment", game.action != null)
	if game.action != null:
		var act = game.action; game.action = null; act.done.call()
	check("and opens like any container", game.hud.container != null and String(game.hud.container.label) == "Body of Ada Reed" and game.hud.container.inv is Inventory)
	var inv = game.hud.container.inv; inv.add("rag", 1); var had: int = p.inv.count("rag"); var st = inv.find("rag")
	game.transfer(inv, p.inv, int(st.uid), 1)
	check("what is taken is in the bag", p.inv.count("rag") == had + 1)
	game.hud.close_window()
	calm()

func _supply() -> void:
	var p = game.player
	var g0 := grid(); var spot := open_spot(Vector3(-60, 0, -100))
	p.pos = at(spot.x + 25.0, spot.z)
	check("no drop on ground that is taken", not L.call_drop(at(game.world.buildings.values()[0].data.x, game.world.buildings.values()[0].data.z)))
	check("a plane comes", L.call_drop(spot) and L.art.plane.visible)
	var low := INF; var t := 0.0
	while L.drop.phase != "down" and t < 80.0:
		L.mod_process(1.0 / 60.0, 0.0, true); t += 1.0 / 60.0
		if L.drop.phase == "fall": low = minf(low, L.drop.pos.y - W.height_at(L.drop.pos.x, L.drop.pos.z))
	check("the crate comes down", L.drop.phase == "down" and L.drop.pos.distance_to(spot) < 0.3 and low > -0.3, "after %.0f s" % t)
	check("it is solid", W.blocked(spot + Vector3(-3, 0.5, 0), spot + Vector3(3, 0.5, 0)) and W.nav_at(spot.x, spot.z) == W.NAV_SOLID)
	check("there is something in it", L.drop.inv.count("mre") == 2 and L.drop.inv.stacks.size() >= 5, "%d stacks" % L.drop.inv.stacks.size())
	p.pos = spot + Vector3(1.9, 0, 0); p.pos.y = W.height_at(p.pos.x, p.pos.z)
	var eye: Vector3 = p.eye(); var to := (spot + Vector3(0, 0.6, 0) - eye).normalized()
	var wall: float = W.raycast(eye, to, 5.0).t
	check("and it can be opened", String(L.mod_interact(eye, to, 2.6, wall).get("prompt", "")).contains("supply crate"))
	L.drop.inv.remove("mre", 1)
	var saved = JSON.parse_string(JSON.stringify(L.mod_save())); var g1 := grid()
	L.mod_started(true)
	check("a new game clears it away", L.drop == null and same(g0, grid()) == 0, str(same(g0, grid())))
	L.mod_load(saved); L.mod_started(false)
	check("a saved one is where it was", L.drop != null and L.drop.phase == "down" and L.drop.inv.count("mre") == 1 and same(g1, grid()) == 0)
	# something is built on the spot while it is in the air
	L.mod_started(true); L.call_drop(spot)
	while L.drop.phase == "in": L.mod_process(1.0 / 30.0, 0.0, true)
	var w = W.add_box(spot + Vector3(-1, 0, -1), spot + Vector3(1, 2.5, 1), "test", null, true)
	for i in 3000:
		if L.drop.phase == "down": break
		L.mod_process(1.0 / 30.0, 0.0, true)
	check("it drifts clear of what was put there meanwhile", L.drop.phase == "down" and L.drop.pos.distance_to(spot) > 2.0, "%.1f m" % L.drop.pos.distance_to(spot))
	W.remove_box(w); L.mod_started(true)
	check("and the grid is whole again", same(g0, grid()) == 0, str(same(g0, grid())))
	var night := 0; var days := 0; L.next_drop = 1440.0 + 720.0; game.game_min = 1440.0 + 721.0
	L.mod_process(0.016, 0.0, true); days = 1 if L.drop != null else 0
	L.mod_started(true); L.next_drop = 1440.0 * 2 + 60.0; game.game_min = 1440.0 * 2 + 61.0; L.mod_process(0.016, 0.0, true); night = 1 if L.drop != null else 0
	check("by day, never by night", days == 1 and night == 0)
	L.mod_started(true)
