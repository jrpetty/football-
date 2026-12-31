extends SceneTree
## Headless test of the houses: every kind of object, the lists, water, power, doors, windows, moving and breaking
## furniture, and what a save keeps.  -- --only=things|power|move|save  runs one part.
##   godot --headless --fixed-fps 60 --path zombie/godot -s res://scripts/test_home.gd

const T := preload("res://scripts/home_text.gd")
var W: Node
var game
var home
var p
var passes := 0
var fails := 0
var only := ""

func _initialize() -> void:
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--only="): only = a.substr(7)
	_run()

func ok(name: String, cond: bool, extra := "") -> void:
	if cond: passes += 1
	else: fails += 1
	print(("PASS  " if cond else "FAIL  ") + name + ("   [" + extra + "]" if extra != "" else ""))

func frames(n: int) -> void:
	for i in n: await process_frame

func wait(seconds: float, until := Callable()) -> void:
	var t0: float = game.time; var guard := 0
	while game.time - t0 < seconds and guard < 100000:
		guard += 1
		if until.is_valid() and until.call(): return
		await process_frame

func done(limit := 30.0) -> void:
	await wait(limit, func() -> bool: return game.action == null)
	await frames(2)

func calm() -> void:
	game.zombies.clear()
	p.stats.thirst = 50.0; p.stats.hunger = 90.0; p.stats.fatigue = 10.0

## stand in front of a thing and look at a point of it
func face(f, local := Vector3(0, 0.6, 0), dist := 0.75) -> bool:
	for dir in [f.basis.z, -f.basis.z, f.basis.x, -f.basis.x]:
		var half: float = f.size.z * 0.5 if absf(dir.dot(f.basis.z)) > 0.5 else f.size.x * 0.5
		var at: Vector3 = f.pos + dir.normalized() * (half + dist)
		var free: Vector3 = W.resolve_cylinder(at + Vector3(0, 0.05, 0), 0.32, 1.6)
		if Vector2(free.x - at.x, free.z - at.z).length() > 0.15: continue
		p.pos = Vector3(free.x, W.ground_y(free.x, free.z, f.pos.y + 0.3), free.z); p.vel = Vector3.ZERO; p.fall_vel = 0.0; p.crouch = false; p.crouch_t = 0.0
		aim(f.at(local))
		await frames(3)
		aim(f.at(local))
		await look()
		if game.target != null: return true
	return false

## what the crosshair is on. Without a real mouse the game takes a window to be open and does not look for itself
func look() -> void:
	await frames(1)
	game.target = game._find_interact()

func aim(at: Vector3) -> void:
	var d: Vector3 = at - p.eye(); p.yaw = atan2(-d.x, -d.z); p.pitch = clampf(atan2(d.y, Vector2(d.x, d.z).length()), -1.45, 1.45)

func act(label: String):
	game.target = game._find_interact()
	for a in game.actions_for(game.target):
		if String(a.label).begins_with(label): return a
	return null

func act_off(label: String) -> String:
	var a = act(label)
	return "missing" if a == null else String(a.get("off", ""))

func need(tools: Array) -> void:
	for t in tools:
		if p.inv.count(t) == 0: p.inv.add(t, 1)

func _run() -> void:
	W = root.get_node("WorldData")
	var S = root.get_node("Settings")
	game = load("res://main.tscn").instantiate(); root.add_child(game)
	for i in 4000:
		await process_frame
		if game.state == "menu": break
	game.new_game("unemployed", {})
	await frames(5)
	Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	p = game.player; home = game.modules.get("sys_home")
	p.inv.capacity = INF
	ok("the module is there", home != null)
	if home == null: _end(); return
	calm()
	for part in ["things", "power", "move", "save"]:
		if only == "" or only == part: await call("_" + part)
	_end()

func _end() -> void:
	print("==== %d passed, %d failed ====" % [passes, fails])
	quit(1 if fails > 0 else 0)

# ------------------------------------------------------------------ every kind of thing
func _things() -> void:
	ok("props are known", home.fixtures.size() > 1000, str(home.fixtures.size()))
	var orphans := 0
	for c in game.world.containers:
		if not home.by_cont.has(int(c.id)) and not String(c.kind_id) in ["car_trunk", "crate", "garage", "toolbox", "hospital", "medicine"]: orphans += 1
	ok("containers belong to furniture", orphans < 25, "%d without" % orphans)
	var kinds := {}
	for f in home.fixtures:
		if f.b > 0: kinds[f.kind] = kinds.get(f.kind, []) + [f]
	for k in kinds:
		if k == "sandbags": continue
		var seen := false; var names: Array = []
		for f in kinds[k].slice(0, 12):
			if await face(f, Vector3(0, minf(0.6, f.size.y * 0.7), 0)):
				var acts: Array = game.actions_for(game.target)
				if T.APART.has(k) and act("Take the") == null: continue
				seen = not acts.is_empty()
				for a in acts: names.append(a.label)
				break
		ok("can use a %s" % k, seen, ", ".join(names).left(150))
	# the sink
	calm()
	var f = home.fix_named("sink_counter"); var found: bool = await face(f, Vector3(0, 1.0, -0.04), 0.5)
	for s in kinds.sink_counter:
		if found and game.target.get("title", "") == "Tap": break
		f = s; found = await face(s, Vector3(0, 1.0, -0.04), 0.5)
	ok("aiming at the tap finds the tap", found and game.target.get("title", "") == "Tap", str(game.target.get("title", game.target.get("label", ""))) if game.target != null else "nothing")
	var th: float = p.stats.thirst
	act("Drink").act.call(); await done(); ok("drinking from the tap", p.stats.thirst > th + 25.0)
	p.inv.add("empty_bottle", 3); var wb: int = p.inv.count("water_bottle")
	act("Fill 3").act.call(); await done(); ok("filling three bottles", p.inv.count("water_bottle") == wb + 3 and p.inv.count("empty_bottle") == 0)
	p.bloody = 0.9; act("Wash").act.call(); await done(); ok("washing takes the blood off", p.bloody < 0.1, str(p.bloody))
	ok("running water is cleaned away", home._taps.is_empty() and not home._loops.has("tap%d" % f.i))
	# the list itself: hold, move, let go
	await face(f, Vector3(0, 1.0, -0.04), 0.5)
	game.hud.actions.open("Tap", "", game.actions_for(game.target)); game.hud.actions.move(1)
	ok("the list opens and moves", game.hud.actions.is_open() and game.hud.actions.sel == 1)
	var ev := InputEventMouseMotion.new(); ev.relative = Vector2(0, -40); var yaw: float = p.yaw
	game._unhandled_input(ev)
	ok("the mouse moves the list, not the head", game.hud.actions.sel == 0 and p.yaw == yaw)
	ok("letting go hands back the line", game.hud.actions.close() != null and not game.hud.actions.is_open())
	# set down inside a raised house, one stays inside it
	var out := 0; var tried := 0
	for q in kinds.sink_counter + kinds.fridge:
		var spot: Vector3 = q.pos + q.basis.z.normalized() * (q.size.z * 0.5 + 0.55); var free3: Vector3 = W.resolve_cylinder(spot + Vector3(0, 0.05, 0), 0.32, 1.6)
		if Vector2(free3.x - spot.x, free3.z - spot.z).length() > 0.05: continue
		p.pos = Vector3(-168, W.ground_y(-168, -196), -196); await frames(3)
		p.pos = Vector3(spot.x, q.pos.y, spot.z); p.vel = Vector3.ZERO; await frames(4); tried += 1
		if Vector2(p.pos.x - spot.x, p.pos.z - spot.z).length() > 0.3: out += 1
		if tried >= 30: break
	ok("nobody is thrown through a wall", tried > 10 and out == 0, "%d of %d" % [out, tried])
	# toilet, sofa, bed, post
	for q in kinds.toilet:
		if await face(q, Vector3(0, 0.6, 0)): break
	ok("a toilet flushes", act_off("Flush") == ""); act("Flush").act.call()
	for q in kinds.sofa:
		if await face(q, Vector3(0, 0.4, 0.1)) and act("Sit") != null: break
	act("Feel down").act.call(); await done(); ok("a sofa is searched once", act_off("Feel down") != "")
	p.stats.stamina = 20.0; act("Sit").act.call(); await wait(1.2)
	ok("sitting lowers the eye", game.cam.position.distance_to(home.sit.eye) < 0.1 and p.stats.stamina > 24.0, "%.2f" % game.cam.position.distance_to(home.sit.eye))
	home.stand_up(); await wait(0.6); ok("and one gets up again", home.sit.is_empty())
	var bed_ok := false
	for q in kinds.bed:
		if await face(q, Vector3(0, 0.5, 0)) and act("Strip") != null: bed_ok = true; break
	ok("a bed has its list", bed_ok)
	if bed_ok:
		var c0: int = p.inv.count("cloth"); act("Strip").act.call(); await done(); ok("sheets become cloth", p.inv.count("cloth") == c0 + 2 and act_off("Strip") != "")
	var box = home.fix_named("mailbox"); await face(box, Vector3(0, 1.1, 0))
	ok("a letterbox has post", act_off("Read the post") == "")
	act("Read the post").act.call(); await frames(2); ok("a letter opens", game.hud.is_open()); game._resume(); await frames(2)
	var bad := 0
	for l in T.LETTERS: bad += 0 if String(l.body).length() > 40 else 1
	ok("every letter says something", bad == 0)
	# doors
	var locked = null
	for id in game.world.doors:
		if game.world.doors[id].locked and int(game.world.doors[id].data.building) > 0: locked = game.world.doors[id]; break
	if locked != null:
		var n := Vector3(0, 0, 1) if String(locked.data.axis) == "x" else Vector3(1, 0, 0); var got := false
		for side in [1.0, -1.0]:
			var at: Vector3 = Vector3(float(locked.data.cx), float(locked.data.y), float(locked.data.cz)) + n * side * 1.1
			p.pos = Vector3(at.x, W.ground_y(at.x, at.z, float(locked.data.y) + 0.5), at.z); aim(Vector3(float(locked.data.cx), float(locked.data.y) + 1.1, float(locked.data.cz))); await look()
			if game.target != null and is_same(game.target, locked) and not p.inside: got = true; break
		ok("a locked door can be looked at", got)
		if got:
			ok("knock, listen, pick", act("Knock") != null and act("Listen") != null and act_off("Pick") != "missing", ", ".join(game.actions_for(game.target).map(func(a): return a.label)))
			need(["screwdriver"]); p.inv.add("wire", 30)
			act("Knock").act.call(); await wait(1.6); ok("somebody or nobody answers", home._cap.text != "")
			for i in 25:
				if not locked.locked: break
				var a = act("Pick")
				if a == null: break
				a.act.call(); await done()
			ok("a lock can be picked", not locked.locked)
	# windows
	var win = null; var inside := Vector3.ZERO
	for id in game.world.windows:
		var w: Dictionary = game.world.windows[id]
		if home.lights.by_window.has(int(id)):
			var c: Dictionary = home.lights.curtains[home.lights.by_window[int(id)]]
			var at2: Vector3 = Vector3(c.at.x, float(w.data.y) - 0.95, c.at.z) + c.n * 0.8
			var free: Vector3 = W.resolve_cylinder(at2 + Vector3(0, 0.05, 0), 0.32, 1.6)
			var out2: Vector3 = Vector3(c.at.x, float(w.data.y) - 0.95, c.at.z) - c.n * 1.2
			var free2: Vector3 = W.resolve_cylinder(out2 + Vector3(0, 0.05, 0), 0.35, 1.6)
			if Vector2(free.x - at2.x, free.z - at2.z).length() < 0.05 and Vector2(free2.x - out2.x, free2.z - out2.z).length() < 0.05: win = w; inside = at2; break
	p.pos = inside; aim(Vector3(float(win.data.cx), float(win.data.y) + 0.5, float(win.data.cz))); await look()
	ok("a window is a target", game.target != null and is_same(game.target, win))
	var ci: int = home.lights.by_window[int(win.id)]; var was: float = home.lights.curtains[ci].want
	act("Draw the" if was < 0.5 else "Open the").act.call(); await wait(1.0)
	ok("curtains slide", home.lights.curtains[ci].shut == 1.0 - was)
	act("Smash").act.call(); await frames(3); ok("glass breaks", win.broken); await wait(0.5)
	ok("a broken window can be climbed", act_off("Climb") == "")
	act("Climb").act.call(); await wait(1.6)
	ok("and lands on the other side", home.climb.is_empty() and not p.inside, "%s inside=%s" % [str(p.pos), str(p.inside)])
	aim(Vector3(float(win.data.cx), float(win.data.y) + 0.5, float(win.data.cz))); await look()
	if act("Climb") != null:
		act("Climb").act.call(); await wait(1.6); ok("and back in", p.inside)
	else: ok("and back in", false, str(game.target))

# ------------------------------------------------------------------ the grid and the mains
func _power() -> void:
	calm()
	ok("the grid will fail in the first week", home.grid_off_at > 1440.0 * 2.0 and home.grid_off_at < 1440.0 * 6.0, "day %.1f" % (home.grid_off_at / 1440.0 + 1.0))
	ok("the water follows", home.mains_off_at > home.grid_off_at)
	var with := 0; var lamps: int = home.lights.lamps.size()
	for l in home.lights.lamps: with += 1 if l.sw != Vector3.ZERO else 0
	ok("rooms have a switch by the door", with > lamps * 0.85, "%d of %d" % [with, lamps])
	ok("houses have a breaker box", home.lights.breakers.size() > game.world.buildings.size() * 0.85, "%d of %d" % [home.lights.breakers.size(), game.world.buildings.size()])
	var i := -1
	for k in lamps:
		var l: Dictionary = home.lights.lamps[k]
		if l.sw == Vector3.ZERO: continue
		var at: Vector3 = Vector3(l.sw.x, 0, l.sw.z) + l.n * 0.7; at.y = W.ground_y(at.x, at.z, l.sw.y)
		p.pos = at; aim(l.sw); await frames(3); aim(l.sw); await look()
		if game.target != null and game.target.get("title", "") == "Light switch": i = k; break
	ok("a switch can be reached", i >= 0)
	var on: bool = home.lights.lamps[i].on
	game._interact(); await frames(2); ok("it works the lamp", home.lights.lamps[i].on != on)
	if not home.lights.lamps[i].on: game._interact()
	await wait(1.0)
	var near := false
	for s in home.lights._pool: near = near or (s.src != null and is_same(s.src, home.lights.lamps[i]) and s.l.light_energy > 0.5)
	ok("and the room is really lit", near)
	var b: int = home.lights.lamps[i].b
	# what stands on the furniture
	var dr = home.dress; var lamp_g = null; var set_g = null
	ok("houses are lived in", dr.gear.size() > 60 and dr.walls.size() > 40 and dr.rugs.size() > 20, "%d things, %d pictures, %d rugs" % [dr.gear.size(), dr.walls.size(), dr.rugs.size()])
	for q in dr.gear:
		if q.k == "table_lamp" and lamp_g == null and await face(q.f, q.l.origin + Vector3(0, 0.25, 0)) and game.target.get("title", "") == "Lamp": lamp_g = q
	ok("a lamp on a dresser can be reached", lamp_g != null)
	if lamp_g != null:
		await face(lamp_g.f, lamp_g.l.origin + Vector3(0, 0.25, 0)); var was: bool = home.lights.lamps[lamp_g.lamp].on; game._interact(); await frames(2); ok("and switched", home.lights.lamps[lamp_g.lamp].on != was)
	for q in dr.gear:
		if q.k == "radio" and set_g == null and await face(q.f, q.l.origin + Vector3(0, 0.12, 0)) and game.target.get("title", "") == "Wireless": set_g = q
	ok("a wireless can be reached", set_g != null)
	if set_g != null:
		await face(set_g.f, set_g.l.origin + Vector3(0, 0.12, 0)); game._interact(); await wait(1.5); ok("and it speaks", set_g.on and home._cap_t > 0.0 and home._cap.text.length() > 10, home._cap.text.left(50))
		home.lights.breakers[set_g.f.b].off = true; await wait(0.3); ok("until the power is cut", not set_g.on); home.lights.breakers[set_g.f.b].off = false
	var bad_wall := 0
	for w in dr.walls:
		if W.blocked(w[0] + w[3] * 0.05, w[0] + w[3] * 0.3): bad_wall += 1
	ok("no picture hangs inside anything", bad_wall == 0, str(bad_wall))
	# television
	var tvs: Array = home.fixtures.filter(func(f) -> bool: return f.kind == "tv_stand"); var f = null
	for q in tvs:
		if await face(q, Vector3(0, 0.8, 0.2), 1.0) and act("Switch it on") != null: f = q; break
	ok("a television can be reached", f != null)
	act("Switch it on").act.call(); await wait(2.5); ok("it speaks", home.tv.on(f) and home._cap.text != "", home._cap.text.left(60))
	act("Change").act.call(); act("Change").act.call(); await frames(2); ok("channels change", int(home.tv.sets[f].ch) == 2)
	# cold food
	var fr = null
	for q in home.fixtures:
		if q.kind == "fridge" and q.cont != null and q.b > 0: fr = q; break
	var inv = game.world.container_inv(fr.cont); inv.capacity = INF; inv.add("raw_meat", 1, {"age": 0.0})
	fr.cont["aged"] = game.game_min; game.game_min += 1440.0; home.mod_opened(fr.cont)
	var a1 := 0.0
	for s in inv.stacks: if s.id == "raw_meat": a1 = float(s.age)
	ok("a running fridge keeps meat", a1 > 0.0 and a1 < 0.3, str(a1))
	# the blackout
	game.game_min = home.grid_off_at - 0.05; await wait(4.0)
	ok("the grid fails", not home.grid_on); ok("the television dies with it", not home.tv.on(f))
	ok("the lamps are out", not home.lights.lamp_lit(i))
	var lit := 0
	for s in home.lights.streets: lit += 1 if home.lights.street_lit(s) else 0
	ok("the streets are dark", lit == 0)
	game.game_min += 1440.0; home.mod_opened(fr.cont); var a2 := 0.0
	for s in inv.stacks: if s.id == "raw_meat": a2 = float(s.age)
	ok("then the fridge is only a cupboard", a2 - a1 > 0.9, "%.2f" % (a2 - a1))
	# water
	game.game_min = home.mains_off_at + 1.0; await frames(5); ok("the mains stop", not home.mains_on)
	var tank: float = home.water_in(b); ok("there is some left in the pipes", tank > 4.0 and tank < 60.0, str(tank))
	home.draw_water(b, 999.0); ok("and then there is none", home.water_in(b) < 0.1)
	# the house on its own power
	var auto = game.modules.get("sys_auto")
	if auto != null and auto.has_method("put"):
		var bp: Vector3 = home.lights.breakers[b].pos; var g = null
		for ang in 48:
			var at2 := Vector2(bp.x, bp.z) + Vector2.from_angle(ang * TAU / 24.0) * (4.0 + (ang / 24) * 3.0)
			var tile := Vector2(floor(at2.x / 2.0) * 2.0 + 1.0, floor(at2.y / 2.0) * 2.0 + 1.0)
			g = auto.put("generator", tile, 0, {"free": true})
			if g != null: break
		ok("a generator beside the house", g != null)
		if g != null:
			g.inv.add("gas_can", 1); g.on = true; await wait(3.0)
			home.wired.append(b); await wait(1.5)
			ok("wired in, the house has power again", home.powered(b), auto.status(g)[0])
	else: print("SKIP  own power (sys_auto is not ready)")

# ------------------------------------------------------------------ carrying and breaking
func _move() -> void:
	calm(); need(["hammer", "saw", "crowbar", "screwdriver", "wrench", "knife"])
	var f = null
	for q in home.fixtures:
		if q.kind == "dresser" and q.b > 0 and q.cont != null and home.dress.by_fix.has(q) and await face(q, Vector3(0, 0.5, 0)) and act("Pick it up") != null: f = q; break
	ok("a dresser", f != null)
	var inv = game.world.container_inv(f.cont); inv.stacks.clear(); inv.capacity = INF; inv.add("nails", 7)
	var n0: int = game.world.containers.size(); var at: Vector3 = f.pos
	var on_it: Array = home.dress.rows(f)
	act("Pick it up").act.call(); await done(); await frames(3)
	ok("is lifted", home.carry.busy() and f.gone and game.world.containers.size() == n0 - 1)
	ok("the floor under it is free", W.query(at.x - 0.1, at.z - 0.1, at.x + 0.1, at.z + 0.1).filter(func(b) -> bool: return "link" in b and b.solid and b.tag == "furniture").is_empty())
	ok("it slows the walk", p.load_slow < 0.8)
	# a clear stretch of grass
	var spot := Vector3(-168, 0, -190)
	for r in 40:
		var q := Vector3(-168 + (r % 8) * 4.0, 0, -196 + (r / 8) * 4.0)
		if W.query(q.x - 3, q.z - 3, q.x + 3, q.z + 3).is_empty() and W.slope_at(q.x, q.z) < 0.12: spot = q; break
	p.pos = Vector3(spot.x, W.ground_y(spot.x, spot.z), spot.z); p.pitch = -0.3; p.yaw = 0.0; await wait(0.6)
	ok("it fits on open ground", home.carry.held.ok, home.carry._why)
	var g = home.carry.held.at
	home.carry.put_down(); await wait(0.5)
	ok("is set down", not home.carry.busy() and p.load_slow == 1.0)
	var placed = null
	for q in home.fixtures: if q.i < 0: placed = q
	ok("stands where it was put", placed != null and placed.pos.distance_to(g) < 0.01 and placed.cont.inv.count("nails") == 7)
	ok("with what stood on it", placed != null and home.dress.rows(placed).size() == on_it.size() and on_it.size() > 0 and home.dress.by_fix[placed][0].node.global_position.distance_to(placed.pos) < 1.2, str(on_it))
	ok("and is solid", not W.query(g.x - 0.1, g.z - 0.1, g.x + 0.1, g.z + 0.1).is_empty())
	var ground: bool = await face(placed, Vector3(0, 0.5, 0)); ok("and can be opened again", ground and game.target.get("kind", "") == "container")
	# not into a wall, not onto the player
	act("Pick it up").act.call(); await done(); await frames(2)
	ok("not on top of oneself", home.carry._fits(p.pos, 0.0, Vector3(1, 1, 1)) != "")
	var wall = null
	for id in game.world.doors: wall = game.world.doors[id]; break
	ok("not in a doorway", home.carry._fits(Vector3(float(wall.data.cx), float(wall.data.y), float(wall.data.cz)), 0.3, Vector3(1.2, 0.9, 0.6)) != "")
	home.carry.put_back(); await frames(2); ok("the right button puts it back", not home.carry.busy())
	# to pieces
	var kinds := {}
	for q in home.fixtures.duplicate():
		if not T.APART.has(q.kind) or kinds.has(q.kind) or q.i < 0: continue
		if not await face(q, Vector3(0, minf(0.6, q.size.y * 0.6), 0)): continue
		var a = act("Take the %s apart" % String(T.APART[q.kind].name).to_lower())      # (not "Take the" what lies on it)
		if a == null or String(a.get("off", "")) != "": continue
		var before := {}
		for id in T.APART[q.kind].get: before[id] = p.inv.count(id)
		a.act.call(); await done(12.0); calm(); p.stats.stamina = 100.0
		var got := 0
		for id in before: got += p.inv.count(id) - int(before[id])
		kinds[q.kind] = true
		ok("a %s comes apart" % q.kind, q.gone and got > 0, "%d parts" % got)
		for w in W.query(q.pos.x - 0.05, q.pos.z - 0.05, q.pos.x + 0.05, q.pos.z + 0.05):
			if "link" in w and w.solid and w.tag == "furniture" and absf(w.min.y - q.pos.y) < 0.5 and w.min.x < q.pos.x and w.max.x > q.pos.x and w.min.z < q.pos.z and w.max.z > q.pos.z: ok("nothing solid is left of the %s" % q.kind, false, str(w.min))
	ok("most kinds were tried", kinds.size() >= 14, str(kinds.size()))

# ------------------------------------------------------------------ saving
func _save() -> void:
	calm()
	var f = home.fix_named("table"); home.remove_fix(f, false); var gi: int = f.i
	var chair = home.carry.settle("armchair", Transform3D(Basis(Vector3.UP, 0.4), Vector3(-160, W.ground_y(-160, -188), -188)), null, {"searched": true})
	home.dress.attach(chair, [["table_lamp", "t:0", 0.0, 0.6, 0.0, 0.0, home.dress.gear.filter(func(q) -> bool: return q.lamp >= 0)[0].lamp]]); var broken: String = home.dress.gear[5].id; home.dress.gone[broken] = true
	var tub = home.fix_named("bathtub")
	if tub != null: tub.st["water"] = 80.0
	home.lights.toggle(3); var lamp: bool = home.lights.lamps[3].on
	home.lights.curtains[5].want = 1.0; home.grid_on = false; home.cleared[77] = true; home.tanks[1] = 4.0
	game.world.containers[0]["aged"] = 777.0
	var o = JSON.parse_string(JSON.stringify(home.mod_save()))
	ok("a save is plain data", o is Dictionary and o.gone.size() == 1 and o.placed.size() == 1)
	game.save_game(true); await frames(2)
	game.continue_game(); await frames(5); p = game.player
	var n := 0; var have := false
	for q in home.fixtures:
		if q.i == gi: have = true
		if q.kind == "armchair" and q.i < 0: n += 1
	ok("what was broken stays broken", not have); ok("what was moved is there", n >= 1, str(n))
	ok("lamps, curtains and tanks", home.lights.lamps[3].on == lamp and home.lights.curtains[5].want == 1.0 and float(home.tanks[1]) == 4.0 and home.cleared.has(77))
	var held := 0; for q in home.dress.gear: held += 1 if q.f.i < 0 else 0
	ok("things on furniture are kept", held == n and home.dress.gear.all(func(q) -> bool: return q.id != broken), str(held))
	ok("the grid stays off", not home.grid_on)
	ok("containers remember their age", float(game.world.containers[0].get("aged", 0.0)) >= 777.0)
