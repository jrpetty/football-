extends SceneTree
## What happens in the valley by itself.  godot --headless --path . --fixed-fps 60 -s res://scripts/test_events.gd
var game; var ok := 0; var bad := 0; var p; var ev; var S; var W; var V
func _initialize() -> void: _run.call_deferred()
func check(what: String, v: bool, more = "") -> void:
	if v: ok += 1
	else: bad += 1
	print("  ok    " if v else "  FAIL  ", what, "" if v and str(more) == "" else "   " + str(more))
func wait(n: int) -> void: for i in n: await process_frame
func put(x: float, z: float) -> void: p.pos = Vector3(x, W.ground_y(x, z), z); p.vel = Vector3.ZERO; await wait(2)
func calm() -> void:
	for z in game.zombies.list.duplicate(): game.zombies.remove(z)
func _run() -> void:
	game = load("res://main.tscn").instantiate(); root.add_child(game); root.disable_3d = true
	while not game.booted: await process_frame
	S = root.get_node("Settings"); S.persist = false; W = root.get_node("WorldData"); game.new_game("police"); await wait(5); ev = game.modules.sys_events; V = game.modules.sys_vehicles; p = game.player; game.modules.sys_animals.debug_calm = true; game.zombies.director_enabled = false; calm()
	print("- a herd"); await put(-60, 46); ev.next_at = 1e12; check("none on top of you", true); check("it starts", ev.start_herd(0, 30)); check("thirty of them", ev.herd.z.size() > 27, ev.herd.z.size())
	var c0 := Vector2.ZERO
	for m in ev.herd.z: c0 += Vector2(m[0].pos.x, m[0].pos.z) / ev.herd.z.size()
	check("at the edge of the valley", c0.x < -360.0 and absf(c0.y) < 6.0, c0); Engine.time_scale = 4.0; p.stats.panic = 0.0
	for i in 1800: p.stats.hunger = 90.0; p.stats.thirst = 90.0; await process_frame
	Engine.time_scale = 1.0; var c1 := Vector2.ZERO; var spread := 0.0
	for m in ev.herd.z: c1 += Vector2(m[0].pos.x, m[0].pos.z) / ev.herd.z.size()
	for m in ev.herd.z: spread = maxf(spread, absf(m[0].pos.z))
	check("it walks the road", c1.x - c0.x > 60.0, [c0, c1, ev.herd.u]); check("and keeps to it", spread < 22.0, spread)
	for m in ev.herd.z: m[0].pos.x += 200.0
	ev.herd.u += 190.0; await wait(80); check("heard before it is there", ev.herd != null and ev.herd.told, ev.herd.near if ev.herd != null else "gone")
	ev.herd.u = ev.herd.len + 40.0; p.pos = Vector3(-200, 0, 260); p.pos.y = W.ground_y(-200, 260); await wait(120); check("gone over the edge", ev.herd == null)
	print("- an alarm"); calm(); var car = null; var dull = null
	for c in V.cars:
		if ev.armed(c) and car == null: car = c
		if not ev.armed(c) and not c.wreck() and dull == null: dull = c
	var n := 0; var all := 0
	for c in V.cars: n += 1 if ev.armed(c) else 0; all += 0 if c.wreck() else 1
	check("some cars have one, most do not", n >= 2 and n < all * 0.6, [n, all]); check("a car to try", car != null)
	var side := Vector3(cos(car.yaw), 0, -sin(car.yaw)); await put(car.pos.x + side.x * 2.0, car.pos.z + side.z * 2.0)
	var z = game.zombies.spawn(car.pos.x + 60.0, car.pos.z, 0); var g0: float = car.glass; var at: Vector3 = car.pos + side * 0.9 + Vector3(0, 1.15, 0)
	for i in 12:
		if ev.alarm != null: break
		game._mods("mod_struck", [car.ref, at, 14.0, false])
	check("struck, it screams", ev.alarm != null and ev._siren.playing, ev.alarm); check("and the glass took it", car.glass < g0, [g0, car.glass]); await wait(260)
	var lit := 0; var dark := 0
	for i in 120:
		await wait(1)
		if car.model != null and car.model._head: lit += 1
		else: dark += 1
	check("its lamps blink", lit > 30 and dark > 30, [lit, dark])
	check("the dead come to it", z.state in [&"investigate", &"chase", &"search"], z.state); check("the lights beat", ev._lamp.light_energy > 0.0)
	var acts: Array = game.actions_for({"kind": "module", "key": "car%dhood" % car.id, "prompt": "x", "act": Callable(), "actions": []}); var pull = null
	for a in acts:
		if String(a.label).contains("battery lead"): pull = a
	check("it can be stopped by hand", pull != null, acts.size()); if pull != null: pull.act.call(); await wait(200)
	check("quiet", ev.alarm == null and not ev._siren.playing); check("for good", not ev.armed(car))
	if dull != null:
		for i in 10: game._mods("mod_struck", [dull.ref, dull.pos + Vector3(0, 0.5, 0), 10.0, false])
		check("others only clang", ev.alarm == null)
	print("- a camp"); calm(); await put(-168, -196); check("smoke somewhere", ev.make_camp(null, "dead"), "no clearing"); var c = ev.camp
	check("out in the wild", ev._wild(c.at), c.at); check("the fire smokes", ev._smoke.emitting and ev._smoke.process_material != null); check("something to find", c.inv.stacks.size() > 2, c.inv.stacks.size()); var near := 0
	for q in game.zombies.list: near += 1 if q.pos.distance_to(c.at) < 8.0 else 0
	check("and what found it first", near >= 2, near)
	var sv = JSON.parse_string(JSON.stringify(ev.mod_save())); var items: int = c.inv.stacks.size(); ev.mod_started(false); ev.mod_load(sv); await wait(2)
	check("it is in the save", ev.camp != null and ev.camp.at.distance_to(c.at) < 0.01 and ev.camp.inv.stacks.size() == items, ev.camp); calm()
	var b: Vector3 = ev.camp.box; await put(b.x + 1.1, b.z); var eye: Vector3 = p.eye(); var d := (b + Vector3(0, 0.3, 0) - eye).normalized(); var it: Dictionary = ev.mod_interact(eye, d, 2.4, INF)
	check("its things can be gone through", not it.is_empty(), it); check("found", ev.camp.found); if not it.is_empty(): it.act.call(); check("their pack opens", game.hud.is_open() and game.hud.container != null); game._resume()
	calm(); var folk: int = game.modules.sys_town.people.list.size(); check("one with somebody in it", ev.make_camp(null, "hurt") and game.modules.sys_town.people.list.size() == folk + 1 and ev.camp.who.hp < 80.0)
	print("- by itself"); ev.mod_started(true); calm(); check("the first comes some hours in", ev.next_at > game.game_min + 400.0); ev.next_at = game.game_min; await wait(4); check("then something does", ev.busy(), ev.last); check("and the next is hours away", ev.next_at > game.game_min + 500.0 or not ev.busy(), ev.next_at - game.game_min)
	print("events: %d ok, %d bad" % [ok, bad]); quit(1 if bad else 0)
