extends "res://scripts/test_auto.gd"
## Development: pictures of the works in the game itself.
##   <godot> --path zombie/godot --fixed-fps 60 -s res://scripts/auto_shots.gd -- --out=/dir --views=rig,works,...

var out := "/tmp"
var hour := 10.0

func arg(k: String, d := "") -> String:
	for x in OS.get_cmdline_user_args(): if x.begins_with("--%s=" % k): return x.substr(k.length() + 3)
	return d

func _go() -> void:
	out = arg("out", "/tmp"); DirAccess.make_dir_recursive_absolute(out)
	D = load("res://scripts/auto_defs.gd"); RenderingServer.render_loop_enabled = false
	# a software renderer draws this: what costs it most and shows least goes
	var st = root.get_node("Settings").values
	for k in {"aa": "off", "volumetric_fog": false, "shadow_quality": 1.0, "bloom": true, "grass": 0.3, "veg_dist": 0.5, "view_dist": 0.5, "aniso": 2.0, "film_grain": false}: st[k] = {"aa": "off", "volumetric_fog": false, "shadow_quality": 1.0, "bloom": true, "grass": 0.3, "veg_dist": 0.5, "view_dist": 0.5, "aniso": 2.0, "film_grain": false}[k]
	g = load("res://main.tscn").instantiate(); root.add_child(g)
	while not g.booted: await process_frame
	g.new_game("police"); await process_frame
	W = root.get_node("WorldData"); I = load("res://scripts/items.gd").all(); a = g.modules.get("sys_auto"); b = g.modules.get("sys_build"); p = g.player
	seed(7); g.zombies.director_enabled = false; g.zombies.clear()
	find_home()
	if arg("bare") != "":                                       # no woods, plain ground: many times faster
		if arg("bare") == "1" and g.world.get("nature") != null: g.world.nature.visible = false
		var sh := Shader.new(); sh.code = "shader_type spatial; void fragment() { ALBEDO = vec3(0.115, 0.12, 0.055); ROUGHNESS = 0.95; }"; g.world.terrain_mat.shader = sh
	for v in arg("views", "rig").split(","): await call("v_" + v)
	quit()

# time passes without being drawn, which is much faster without a graphics card. Needs --fixed-fps 60; particles only move
# on drawn frames, so a picture that wants smoke draws some first (snap's n)
func live(secs: float, drawn := false) -> void:
	RenderingServer.render_loop_enabled = drawn
	for i in int(secs * 60.0): await process_frame

func eye(from: Vector3, to: Vector3) -> void:
	stand(from.x, from.z)
	var e := Vector3(from.x, W.ground_y(from.x, from.z) + 1.62, from.z)
	p.yaw = atan2(-(to.x - e.x), -(to.z - e.z)); p.pitch = atan2(to.y - e.y, Vector2(to.x - e.x, to.z - e.z).length())

func shot(name: String, n := 5, hud := false) -> void:
	g.hud.root.visible = hud; RenderingServer.render_loop_enabled = true
	for i in n: await process_frame
	await RenderingServer.frame_post_draw
	root.get_texture().get_image().save_png("%s/%s.png" % [out, name]); print("picture ", name, "  ", Time.get_ticks_msec() / 1000)

func above(name: String, from: Vector3, to: Vector3, n := 5) -> void:
	var c := Camera3D.new(); root.add_child(c); c.fov = 55.0; c.far = 2000.0; c.look_at_from_position(from, to); g.hud.root.visible = false; c.current = true; RenderingServer.render_loop_enabled = true
	for i in n: await process_frame
	c.current = true; await RenderingServer.frame_post_draw
	root.get_texture().get_image().save_png("%s/%s.png" % [out, name]); print("picture ", name, "  ", Time.get_ticks_msec() / 1000)
	c.queue_free(); g.cam.current = true

## smoke that has been rising for a while: nothing was drawn, so it has to be told
func smoke(k := 8.0) -> void:
	for v in a.models.all:
		if v._smoke != null and v._smoke.emitting: v._smoke.speed_scale = k; v._smoke.restart()

func time_of(h: float) -> void: g.game_min = h * 60.0

## a rig on a real deposit, its generator and a line to a bin
func site(type := "rig") -> Dictionary:
	reset(); time_of(10.0); a.quiet = false
	for o in a.prospect.ores:
		if String(o.type) != "iron_ore": continue
		for r in 4:
			give_cost(type)
			var c: Vector2 = D.centre_for(type, Vector3(o.x, 0, o.z), r)
			if a.placer.check(type, c, r) == "":
				return {"o": o, "c": c, "r": r}
	return {}

func w3(c: Vector2, r: int, x: float, z: float, y := 0.0) -> Vector3:
	var q := D.turn(x, z, r) as Vector2; return Vector3(c.x + q.x, W.height_at(c.x + q.x, c.y + q.y) + y, c.y + q.y)

func v_rig() -> void: await _rig("rig")
func v_beam() -> void: await _rig("beam_rig")
func _rig(type: String) -> void:
	var s := site(type)
	if s.is_empty(): print("no place for it"); return
	var c: Vector2 = s.c; var r: int = s.r
	stand(w3(c, r, 6, 9).x, w3(c, r, 6, 9).z)
	var m = a.put(type, c, r, {"free": true, "still": true}); print(type, " at ", c, " turned ", r)
	var pp := w3(c, r, -5, -3); a.put("pole", D.centre_for("pole", pp, 0), 0, {"free": true, "still": true})
	var gp := w3(c, r, -7, -1); var gen = a.put("generator", D.centre_for("generator", gp, 0), 0, {"free": true, "still": true}); gen.fuel = 1e8
	await live(14.0)
	eye(w3(c, r, 6.5, 8.0), w3(c, r, 0, 0, 2.4)); await live(0.4); smoke(); await shot(type + "_day", 4)
	eye(w3(c, r, 1.9, 5.2), w3(c, r, 0.0, 0.4, 1.6)); await live(1.1); await shot(type + "_near", 2)
	eye(w3(c, r, -7.5, -7.5), w3(c, r, 0.5, -1.0, 2.0)); await live(0.7); await shot(type + "_back", 2)

func factory(still := true) -> Dictionary:
	reset(); a.quiet = true
	var m := {}
	m.src = put("bin", -10, 0, 1); m.src.inv.add("iron_ore", 60)
	m.cup = put("cupola", -6, 0, 1); m.press = put("press", -1, 0, 1); a.set_recipe(m.press, "iron_plate")
	m.sp = put("splitter", 3, 0, 1); m.bench = put("bench", 7, 0, 1)
	put("pole", -8, 2); put("pole", -1, 2); put("pole", 5, 2)
	m.boiler = put("boiler", -4, 5, 0); m.boiler.inv.add("coal", 40); m.gen = put("generator", 1, 4); m.gen.fuel = 1e8
	m.mill = put("windmill", -10, -5); m.sun = put("solar", 9, 5); m.bat = put("battery", 5, 5)
	put("pole", -9, -3); put("pole", 8, -4); m.lamp = put("floodlight", -4, -3); m.lamp2 = put("floodlight", 3, -3)
	for l in [[-9, 0, -8, 0], [-4, 0, -3, 0], [1, 0, 2, 0], [3, 1, 5, 1], [3, -1, 5, -1], [9, 0, 11, 0]]: print("line ", l, " ", lay(l[0], l[1], l[2], l[3]).size())
	for k in m: if m[k] == null: print("not placed: ", k)
	give("iron_ore", 1)
	a.power.settle(); a.lines.settle()
	return m

func v_works() -> void:
	var m := factory(); time_of(10.5); await live(3.5)
	a.advance(60.0); await live(3.0); smoke()
	await above("works_above", at(6, 12) + Vector3(0, a.works[0].y + 13.0, 0), at(-1, 0) + Vector3(0, a.works[0].y + 0.5, 0), 2)
	eye(at(-7, 4), at(-5, 0) + Vector3(0, m.cup.y + 1.8, 0)); await live(0.5); await shot("works_cupola", 2)
	eye(at(2, -4), at(-1, 0) + Vector3(0, m.press.y + 1.4, 0)); await live(0.5); await shot("works_press", 2)
	eye(at(10, -3), at(7, 0) + Vector3(0, m.bench.y + 1.2, 0)); await live(0.5); await shot("works_bench", 2)
	eye(at(-3, -2), at(1, 0) + Vector3(0, m.press.y + 0.8, 0)); await live(0.5); await shot("works_line", 2, true)

func v_night() -> void:
	var m := factory(); time_of(22.5); await live(3.0); a.advance(60.0); await live(6.0); smoke()
	await above("night_above", at(6, 12) + Vector3(0, m.cup.y + 13.0, 0), at(-1, 0) + Vector3(0, m.cup.y + 0.5, 0), 2)
	eye(at(-7, 4), at(-5, 0) + Vector3(0, m.cup.y + 1.8, 0)); await live(0.5); await shot("night_cupola", 2)
	eye(at(-7, 8), at(-4, 4) + Vector3(0, m.boiler.y + 1.6, 0)); await live(0.5); await shot("night_boiler", 2)

## how it goes together
func v_build() -> void:
	reset(); time_of(11.0); a.quiet = false
	var c := at(0, 0)
	eye(at(4, 5), c + Vector3(0, W.height_at(c.x, c.z) + 1.8, 0)); await live(0.5)
	var m = put("press", 0, 0); var t := 0.0
	for q in [0.35, 0.8, 1.2, 1.6, 2.1, 3.0]:
		await live(q - t, true); t = q; await shot("build_%02d" % int(q * 10), 1)
	a.damage(m, 1e6); await live(0.25, true); await shot("wreck_a", 1); await live(0.8, true); await shot("wreck_b", 1)

func v_defend() -> void:
	reset(); time_of(20.6); stand(at(0, 3).x, at(0, 3).z)
	juice(-3, 4, 40.0)
	for i in range(-5, 6): put("fence", i, -4)
	var t = put("turret", 1, -1, 2); t.inv.add("ammo_rifle", 60); put("floodlight", -2, -1, 2); put("floodlight", 4, -1, 2); a.power.settle()
	await live(4.0)
	for i in 5: g.zombies.spawn(at(-3 + i * 2, -7).x, at(0, -7 - (i % 2)).z, 0)
	await live(1.6)
	await above("defend_a", at(3, 1) + Vector3(0, t.y + 2.2, 0), at(0, -4) + Vector3(0, t.y + 0.9, 0), 2)
	await above("defend_b", at(1, 0) + Vector3(1.9, t.y + 1.7, 1.2), at(1, -1) + Vector3(0, t.y + 1.0, -0.5), 2)

func v_ui() -> void:
	var m := factory(); time_of(10.5); await live(2.0); a.advance(40.0); a.step = 2; a.counts = {"ore": 20, "metal": 25, "parts": 23}
	a.ui.open_menu(); await live(0.4); await shot("ui_menu", 2, true); a.ui.open_menu("power"); await live(0.4); await shot("ui_power", 2, true)
	g.hud.close_window(); await live(0.2)
	eye(at(-1, -3), at(-1, 0) + Vector3(0, m.press.y + 1.2, 0)); await live(0.3); a.ui.open_machine(m.press); await live(0.4); await shot("ui_machine", 2, true)
	g.hud.close_window(); eye(at(-4, 7), at(-4, 5) + Vector3(0, m.boiler.y + 1.2, 0)); await live(0.6); await shot("ui_prompt", 2, true); g.hud.actions.open(m.boiler.name, "Giving 12 of 30 kW", a._acts(m.boiler)); await live(0.1); await shot("ui_actions", 2, true); g.hud.actions.close()
	a.ui.open_machine(m.boiler); await live(0.4); await shot("ui_boiler", 2, true)

func v_place() -> void:
	reset(); time_of(10.5); put("generator", -3, 1); put("pole", -2, 0); give_cost("press"); give("scrap_metal", 60); give("iron_plate", 60); await live(3.0)
	eye(at(3, 5), at(1, 0) + Vector3(0, W.height_at(at(1, 0).x, at(1, 0).z), 0)); a.placer.select("press"); await live(0.4); await shot("place_press", 2, true)
	a.placer.select("belt"); a.placer.from = a.placer.start_at(at(-2, 2)); await live(0.3); await shot("place_belt", 2, true); a.placer.stop()

## every sort of thing that rides the lines, near; and the stakes that mark a deposit
func v_goods() -> void:
	reset(); time_of(12.0); a.quiet = true; stand(at(0, -4).x, at(0, -4).z)
	var kinds := ["iron_ore", "copper_ore", "coal", "stone", "sulfur", "quartz", "gold_ore", "bauxite", "iron_ingot", "copper_ingot", "steel_ingot", "gold_ingot", "iron_plate", "sheet_metal", "reinforced_plate", "circuit", "iron_rod", "steel_beam", "steel_pipe", "wire", "cable", "rotor", "motor", "concrete", "nails", "screws", "ammo_rifle", "antibiotics"]
	var l1 := lay(-4, 0, 3, 0); var l2 := lay(-4, 2, 3, 2, "belt2"); await live(1.0)
	for row in [l1, l2]:
		for m in row:
			m.def = m.def.duplicate(); m.def.speed = 0.0; m.ids = []; m.ps = []; m.at = []
	var i := 0
	for id in kinds:
		var m = (l1 if i < 14 else l2)[1 + int((i % 14) / 3.0)]; var ps := 0.85 - (i % 14 % 3) * 0.33
		m.ids.append(id); m.ps.append(ps); m.at.append(a.lines.spot(m, ps)); i += 1
	await live(0.3)
	var c := at(-3, 2); var y: float = l2[2].h0
	await above("goods_a", Vector3(c.x + 1.0, y + 0.95, c.z + 1.5), Vector3(c.x + 1.0, y, c.z), 2); await above("goods_b", Vector3(c.x + 5.0, y + 0.95, c.z + 1.5), Vector3(c.x + 5.0, y, c.z), 2)
	c = at(-3, 0); y = l1[2].h0
	await above("goods_c", Vector3(c.x + 1.0, y + 0.95, c.z + 1.5), Vector3(c.x + 1.0, y, c.z), 2); await above("goods_d", Vector3(c.x + 5.0, y + 0.95, c.z + 1.5), Vector3(c.x + 5.0, y, c.z), 2)

func v_smoke() -> void:
	var m := factory(); time_of(10.5); await live(3.0); a.advance(60.0); await live(1.0); smoke()
	await above("smoke", at(-1, 14) + Vector3(0, m.cup.y + 6.0, 0), at(-5, 2) + Vector3(0, m.cup.y + 4.5, 0), 45)
	a.damage(m.press, m.press.max_hp * 0.7); a.ignite(m.press); await live(0.3); smoke(4.0)
	await above("fire", at(3, 6) + Vector3(0, m.press.y + 2.5, 0), at(-1, 0) + Vector3(0, m.press.y + 2.2, 0), 45)

## the whole works from the air, by day and by night
func v_hero() -> void:
	var m := factory(); time_of(10.5); await live(3.0); a.advance(60.0); await live(2.0); smoke()
	await above("hero_day", at(6, 12) + Vector3(0, m.cup.y + 11.0, 0), at(-1, 0) + Vector3(0, m.cup.y + 0.5, 0), 4)
	time_of(20.4); await live(4.0); smoke()
	await above("hero_night", at(-9, 7) + Vector3(0, m.cup.y + 3.2, 0), at(-3, 0) + Vector3(0, m.cup.y + 2.0, 0), 4)
