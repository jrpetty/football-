extends SceneTree
## Development pictures of driving, throwing and searching: run with a renderer; writes user://<name>.png
var game
var W
var V
func _initialize() -> void: _run()
func frames(n: int) -> void:
	# undrawn while it plays, drawn for the last frames before the picture. Needs --fixed-fps 60 (undrawn frames
	# are very short); remove if what is being pictured uses GPU particles.
	RenderingServer.render_loop_enabled = false
	for i in n:
		if i >= n - 3: RenderingServer.render_loop_enabled = true
		await process_frame
	RenderingServer.render_loop_enabled = true
func shot(n: String) -> void:
	await RenderingServer.frame_post_draw
	root.get_texture().get_image().save_png("user://%s.png" % n)
	print("shot ", n)
func put(c, x: float, z: float, yaw: float, v: float) -> void:
	V._lift(c)
	if V._solid: V._drop_boxes(c); V._solid = false
	c.put(Vector3(x, 0, z), yaw); c.vel = Vector2(sin(yaw), cos(yaw)) * v
	V._yaw_was = yaw; game.player.yaw = yaw + PI; game.player.pitch = -0.17; V._look_idle = 10.0; V._view_was = false
func hour(h: float, kind := "clear") -> void:
	game.game_min = h * 60.0
	if game.modules.has("weather"): game.modules.weather.set_kind(kind, true)
func car(kind: String):
	for c in V.cars:
		if c.variant == kind: return c
	return null
func swap(kind: String):
	if V.driving != null:
		V.driving.vel = Vector2.ZERO; V.driving.speed = 0.0; V._get_out()
	V.mod_started(true)                # every car back at its own kerb
	var c = car(kind); c.keys = true; c.fuel = 0.8; c.condition = 82.0
	V.enter(c)
	game.hud.notes.modulate.a = 0.0
	return c
func _run() -> void:
	await process_frame
	W = root.get_node("WorldData")
	game = load("res://main.tscn").instantiate(); root.add_child(game)
	while not game.booted: await process_frame
	var only := []
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--only="): only = Array(a.substr(7).split(","))
	V = game.modules.sys_vehicles
	game.new_game("police")
	Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	game.zombies.director_enabled = false
	await frames(200)                  # (the loading picture fades)
	var want := func(n: String) -> bool: return only.is_empty() or only.has(n)
	if want.call("chase"):
		var c = swap("sedan"); hour(16.5)
		put(c, -100, 0.5, PI / 2, 14); V.drive_override = {"thr": 0.6}
		await frames(14); await shot("veh_chase")
	if want.call("turn"):
		var c = swap("police"); hour(10.5)
		put(c, -60, 0.5, PI / 2, 17); V.drive_override = {"thr": 1.0, "steer": 0.8, "hand": true}
		await frames(12); await shot("veh_drift")
	if want.call("night"):
		var c = swap("sedan"); hour(23.0)
		put(c, -100, 0.5, PI / 2, 12); V.drive_override = {"thr": 0.5}
		for i in 5: game.zombies.spawn(-72.0 + i * 3.0, 0.5 + (i % 3 - 1) * 2.0, 0)
		await frames(12); await shot("veh_night")
	if want.call("seat"):
		var c = swap("sedan"); hour(16.0)
		put(c, -100, 0.5, PI / 2, 10); V.drive_override = {"thr": 0.5, "steer": 0.15}; V.view = "seat"
		await frames(10); await shot("veh_seat")
	if want.call("hatch"):
		var c = swap("hatchback"); hour(16.0)
		put(c, -100, 0.5, PI / 2, 10); V.drive_override = {"thr": 0.5, "steer": 0.15}; V.view = "seat"
		await frames(10); await shot("veh_hatch_seat")
	if want.call("seatn"):
		var c = swap("pickup"); hour(22.5)
		put(c, -100, 0.5, PI / 2, 10); V.drive_override = {"thr": 0.5}; V.view = "seat"
		await frames(10); await shot("veh_seat_night"); V.view = "chase"
	if want.call("van"):
		var c = swap("van"); hour(12.0)
		put(c, -100, 0.5, PI / 2, 10); V.drive_override = {"thr": 0.5}; V.view = "seat"
		await frames(10); await shot("veh_van_seat"); V.view = "chase"
	if want.call("forest"):
		var c = swap("pickup"); hour(9.0, "cloudy")
		put(c, -150, -110, 0.6, 11); V.drive_override = {"thr": 1.0, "steer": 0.3}
		await frames(16); await shot("veh_forest")
	if want.call("crowd"):
		var c = swap("sedan"); hour(17.5)
		put(c, -100, 0.5, PI / 2, 0); V.drive_override = {}
		for i in 14:
			var a := TAU * i / 14.0
			var z = game.zombies.spawn(c.pos.x + cos(a) * 3.6, c.pos.z + sin(a) * 3.2, 0)
			z.alerted = 8.0; z.last_seen = game.player.pos; game.zombies._set_state(z, &"chase")
		game.player.yaw = c.yaw + PI + 0.7; V._look_idle = 0.0
		await frames(70); game.player.yaw = c.yaw + PI + 0.7; await frames(1); await shot("veh_crowd")
	if want.call("prompt"):
		if V.driving != null: V.driving.vel = Vector2.ZERO; V._get_out()
		hour(15.0)
		var c = V.cars[2]
		for q in V.cars:
			if q.variant == "hatchback" and absf(q.pos.x) < 150: c = q; break
		var p = game.player
		p.pos = c.pos + c.l() * 2.6 + c.f() * 0.9; p.pos.y = W.ground_y(p.pos.x, p.pos.z, c.pos.y)
		p.yaw = atan2(c.l().x, c.l().z) - 0.25; p.pitch = -0.28
		await frames(8); await shot("veh_prompt")
	if V.driving != null: V.driving.vel = Vector2.ZERO; V._get_out()
	V.mod_started(true)
	var T = game.modules.sys_throw; var L = game.modules.sys_loot; var p = game.player
	var look := func(from: Vector3, to: Vector3) -> void:
		p.pos = from; p.pos.y = W.ground_y(from.x, from.z, from.y + 0.5)
		var d: Vector3 = (to - p.eye()).normalized(); p.yaw = atan2(-d.x, -d.z); p.pitch = asin(d.y)
	var ground := func(x: float, z: float) -> Vector3: return Vector3(x, W.height_at(x, z), z)
	if want.call("aim"):
		T.hold_override = true
		game.zombies.clear(); hour(16.0); look.call(ground.call(-100, 0.5), ground.call(-86, 1) + Vector3(0, 2, 0))
		p.inv.add("molotov", 3); p.equipped = p.inv.find("molotov").uid; T.mod_fire(p.inv.find("molotov"), null)
		await frames(20); await shot("throw_aim")
		T.hold_override = null; T._stop_aim(); await frames(3)
	if want.call("bombhand"):
		game.zombies.clear(); hour(15.0); look.call(ground.call(-100, 0.5), ground.call(-86, 1) + Vector3(0, 1, 0))
		p.inv.add("pipe_bomb", 3); p.equipped = p.inv.find("pipe_bomb").uid
		await frames(30); await shot("throw_bomb_hand")
	if want.call("fire"):
		game.zombies.clear(); hour(20.5); look.call(ground.call(-100, 0.5), ground.call(-91, 1.5) + Vector3(0, 0.8, 0)); p.equipped = null
		for i in 4: var z = game.zombies.spawn(-90.5 + (i % 2) * 1.6, 1.0 + i * 0.6, 0); game.zombies._set_state(z, &"chase")
		T.ignite(ground.call(-91, 1.5)); await frames(75); await shot("throw_fire")
	if want.call("fireday"):
		game.zombies.clear(); T.clear(); hour(13.0); look.call(ground.call(-100, 0.5), ground.call(-91, 1.5) + Vector3(0, 0.8, 0)); p.equipped = null
		T.ignite(ground.call(-91, 1.5)); await frames(120); await shot("throw_fire_day")
	for at in [[0.05, "a"], [0.22, "b"], [0.9, "c"]]:
		if want.call("blast" + at[1]):
			game.zombies.clear(); T.clear(); hour(17.0); look.call(ground.call(-100, 0.5), ground.call(-87, 1.5) + Vector3(0, 1.0, 0)); p.equipped = null
			for i in 5: game.zombies.spawn(-88.0 + i, -0.5 + i * 0.9, 0)
			await frames(2); T.blast(ground.call(-87, 1.5)); await frames(maxi(1, int(at[0] * 60.0))); await shot("throw_blast_" + at[1])
	if want.call("body"):
		hour(14.0); game.zombies.clear(); p.equipped = null
		var z = game.zombies.spawn(-98.0, 0.5, 0); game.zombies.damage(z, 1e5, Vector3.RIGHT, {}); await frames(100)
		var mid: Vector3 = L.lie(z)[0]; look.call(mid + Vector3(-1.3, 0, 0.5), mid + Vector3(0, 0.2, 0))
		L._sweep(); await frames(12); await shot("loot_prompt")
		L.fill(z); z.loot.add("rag", 2); z.loot.add("ammo_9mm", 6); z.set_meta("searched", true); L.search(z); await frames(20); await shot("loot_window")
		game.hud.close_window(); Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	if want.call("drop"):
		hour(12.2); game.zombies.clear()
		var at: Vector3 = L._find_clearing(ground.call(-120, -100), 0.0, 60.0)
		L.call_drop(at); L.drop.t = -0.9; look.call(at + Vector3(-34, 0, 12), at + Vector3(0, 60, 0)); await frames(8); await shot("drop_plane")
		while L.drop.phase != "fall" or L.drop.pos.y - at.y > 17.0: L.mod_process(1.0 / 60.0, 0.0, true)
		look.call(at + Vector3(-22, 0, 8), at + Vector3(0, 12, 0)); await frames(3); await shot("drop_chute")
		while L.drop.phase != "down": L.mod_process(1.0 / 60.0, 0.0, true)
		look.call(at + Vector3(-3.4, 0, 1.6), at + Vector3(0, 0.9, 0)); await frames(240); await shot("drop_crate")
	quit(0)
