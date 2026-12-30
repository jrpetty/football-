extends SceneTree
## Pictures of the houses in use:  -s res://scripts/test_home_shots.gd -- --out=DIR --views=list,tap,tv,...
var W; var game; var home; var p
var out := ""; var views: Array = []

func _initialize() -> void:
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--out="): out = a.substr(6)
		if a.begins_with("--views="): views = a.substr(8).split(",")
	_run()

## time passes without drawing the world: only the last frames of a picture are worth the wait
func frames(n: int) -> void:
	# nothing is drawn while time passes (run with --fixed-fps 60)
	root.disable_3d = true; RenderingServer.render_loop_enabled = false
	for i in n: await process_frame

func snap(name: String, n := 14) -> void:
	await frames(n); root.disable_3d = false; RenderingServer.render_loop_enabled = true
	for i in 3:
		await process_frame
	await RenderingServer.frame_post_draw
	root.get_texture().get_image().save_png("%s/%s.png" % [out, name]); print("shot ", name)

func aim(at: Vector3) -> void:
	var d: Vector3 = at - p.eye(); p.yaw = atan2(-d.x, -d.z); p.pitch = clampf(atan2(d.y, Vector2(d.x, d.z).length()), -1.45, 1.45)

func stand(at: Vector3, y: float) -> void:
	p.pos = Vector3(at.x, W.ground_y(at.x, at.z, y + 0.4), at.z); p.vel = Vector3.ZERO; p.fall_vel = 0.0

func front(f, dist: float) -> void: stand(f.pos + f.basis.z.normalized() * (f.size.z * 0.5 + dist), f.pos.y)

func hour(h: float, d := 0) -> void: game.game_min = (d * 24.0 + h) * 60.0

func _run() -> void:
	W = root.get_node("WorldData")
	game = load("res://main.tscn").instantiate(); root.add_child(game)
	for i in 4000:
		root.disable_3d = true
		await process_frame
		if game.state == "menu": break
	print("loaded ", Time.get_ticks_msec() / 1000.0)
	game.new_game("unemployed", {}); await frames(3)
	Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	p = game.player; home = game.modules.sys_home; game.zombies.clear(); p.inv.capacity = INF
	print("started ", Time.get_ticks_msec() / 1000.0)
	DirAccess.make_dir_recursive_absolute(out)
	for v in views: await call("_" + v)
	quit()

func _with(kind: String, need: Array = []):
	for f in home.fixtures:
		if f.kind != kind or f.b == 0: continue
		var all := true
		for k in need: all = all and home.fix_named(k, f.b) != null
		var at: Vector3 = f.pos + f.basis.z.normalized() * (f.size.z * 0.5 + 0.9)
		var q: Vector3 = W.resolve_cylinder(at + Vector3(0, 0.1, 0), 0.32, 1.6)
		if all and Vector2(q.x - at.x, q.z - at.z).length() < 0.05: return f
	return home.fix_named(kind)

func _dress() -> void:
	hour(15); var n := 0
	for g in [["sofa", 2.6], ["stove", 1.0], ["counter", 1.0], ["dresser", 1.5], ["bed", 1.6], ["desk", 1.3]]:
		var best = null
		for f in home.fixtures:
			if f.kind != g[0] or f.b == 0: continue
			var score: int = home.dress.by_fix.get(f, []).size(); for w in home.dress.walls: score += 1 if Vector2(w[0].x - f.pos.x, w[0].z - f.pos.z).length() < 1.2 else 0
			var at: Vector3 = f.pos + f.basis.z.normalized() * (f.size.z * 0.5 + float(g[1])); var q: Vector3 = W.resolve_cylinder(at + Vector3(0, 0.1, 0), 0.32, 1.6)
			if Vector2(q.x - at.x, q.z - at.z).length() > 0.05 or W.blocked(at + Vector3(0, 1.4, 0), f.pos + Vector3(0, 1.4, 0) + f.basis.z.normalized() * 0.4): continue
			if best == null or score > best[0]: best = [score, f]
		var b = best[1]; front(b, g[1]); aim(b.at(Vector3(0, 1.15, 0))); game.hud.visible = false; game.modules.sys_story._card.t = 0.0
		for l in home.lights.lamps: if l.b == b.b and l.has("table"): l.on = true
		home.lights.changed(); await snap("d_%s" % g[0], 40); n += 1
		if g[0] in ["dresser", "sofa"]: hour(22); await snap("d_%s_night" % g[0], 40); hour(15)
	game.hud.visible = true

func _tap() -> void:
	hour(13); var f = _with("sink_counter"); front(f, 0.55); aim(f.at(Vector3(0, 0.98, -0.05)))
	for l in home.lights.lamps: if l.b == f.b: l.on = true
	home.lights.changed(); await frames(4); home.run_tap(f, 60.0); game.start_action("Washing…", 60.0, func() -> void: pass); await snap("tap", 20); game.cancel_action()
	await snap("kitchen", 4)

func _list() -> void:
	hour(13); var f = _with("sink_counter"); front(f, 0.55); aim(f.at(Vector3(0, 0.98, -0.05))); p.inv.add("empty_bottle", 3); await frames(4)
	game.hud.actions.open("Tap", home._water_note(f.b), game.actions_for(game._find_interact())); game.hud.actions.move(1); await snap("list", 16); game.hud.actions.close()

func _tv() -> void:
	hour(21.5); var f = _with("tv_stand"); front(f, 1.5); aim(f.at(Vector3(0, 0.7, 0)))
	for l in home.lights.lamps: if l.b == f.b: l.on = false
	home.lights.changed(); home.tv.turn_on(f); await snap("tv", 40); home.tv.sets[f].ch = 1; home.tv._picture(f); await snap("tv2", 20); home.tv.sets[f].ch = 2; home.tv._picture(f); await snap("tv3", 8)

func _street() -> void:
	hour(21.0); stand(Vector3(-90, 0, -60), 3.5); aim(Vector3(-112, 5.2, -70)); await snap("street", 40)
	aim(Vector3(-60, 5.0, -62)); await snap("street2", 30)
	home.grid_on = false; home.lights.changed(); await snap("blackout", 40); home.grid_on = true; home.lights.changed()

func _room() -> void:
	hour(21.5); var l: Dictionary = home.lights.lamps[0]
	for q in home.lights.lamps:
		if q.sw != Vector3.ZERO and q.b == l.b: l = q; break
	l.on = true; home.lights.changed(); stand(l.sw + l.n * 1.5 + Vector3(0.5, 0, 0.4), l.sw.y - 1.1); aim(l.sw); await snap("switch", 40)
	stand(Vector3(l.pos.x + 1.0, 0, l.pos.z + 1.0), l.pos.y - 2.8); aim(Vector3(l.pos.x - 2.0, l.pos.y - 0.9, l.pos.z - 2.0)); await snap("room", 30)

func _curtain() -> void:
	hour(12); var n := 0
	for c in home.lights.curtains:
		var at: Vector3 = c.at + c.n * 1.7; var q: Vector3 = W.resolve_cylinder(Vector3(at.x, float(c.w.data.y) - 0.9, at.z), 0.32, 1.6)
		if Vector2(q.x - at.x, q.z - at.z).length() > 0.05: continue
		c.shut = float(n % 2); c.want = c.shut; stand(at, float(c.w.data.y) - 0.95); aim(c.at - Vector3(0, 0.75, 0)); home.lights.changed(); await snap("curtain%d" % n, 24); n += 1
		if n > 1: break

func _breaker() -> void:
	hour(12); var b: int = home.lights.breakers.keys()[1]; var q: Dictionary = home.lights.breakers[b]; stand(q.pos + q.n * 1.5 + q.n.cross(Vector3.UP) * 0.5, q.pos.y - 1.3); aim(q.pos); await snap("breaker", 20)

func _carry() -> void:
	hour(15); var f = _with("sofa"); front(f, 0.8); aim(f.at(Vector3(0, 0.5, 0))); await frames(3); home.carry.lift(f)
	for i in 400:
		await process_frame
		if home.carry.busy(): break
	stand(Vector3(-168, 0, -186), W.height_at(-168, -186)); p.pitch = -0.35; await snap("carry", 60)
	p.pos.x += 0.0; home.carry.put_down(); await snap("placed", 40)

func _letter() -> void:
	hour(12); var f = home.fix_named("mailbox"); front(f, 0.7); aim(f.at(Vector3(0, 1.1, 0))); await snap("mailbox", 10); home._read_post(f); await snap("letter", 40)
	var T = load("res://scripts/home_text.gd"); var P = load("res://scripts/home_paper.gd"); var U = load("res://scripts/sys_util.gd")
	for k in [0, 1, 2, 11]:
		var l: Dictionary = T.LETTERS[k]; var v: VBoxContainer = U.open(game, "letter", 600.0, 0.0, String(l.who), false); var b = P.new(); b.setup(String(l.who), String(l.body), k * 0.31 + 0.2, 560.0); v.add_child(b)
		if k == 1: b.add_line("You find the key where they said it would be. The house is open to you.")
		await snap("letter_%d" % k, 40)
