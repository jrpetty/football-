extends SceneTree
## Development: pictures of plants, rocks, ground and water. Not exported.
##   studio:  -s res://scripts/test_nature.gd -- --out=/dir --studio=v3_l0,v3_l1;v0_l0 [--from=9] [--hour=11] [--file=trees]     one picture per group
##   rules:   ... --check        (works headless) every plant is drawn where it is solid, and is gone once it is felled
##   game:    ... --out=/dir --at=name,x,z,yaw,pitch,hour,weather[,height above ground[,season day]];...
var out := "/tmp"

func _initialize() -> void:
	var opt := {}
	for a in OS.get_cmdline_user_args():
		var p := a.trim_prefix("--").split("=", true, 1); opt[p[0]] = p[1] if p.size() > 1 else ""
	out = opt.get("out", out); DirAccess.make_dir_recursive_absolute(out)
	if opt.has("check"): check.call_deferred()
	elif opt.has("studio"): studio.call_deferred(opt)
	else: game.call_deferred(opt)

func snap(n: String) -> void:
	await RenderingServer.frame_post_draw
	root.get_texture().get_image().save_png("%s/%s.png" % [out, n])
	print("shot %s  tris %d draws %d" % [n, int(RenderingServer.get_rendering_info(RenderingServer.RENDERING_INFO_TOTAL_PRIMITIVES_IN_FRAME)), int(RenderingServer.get_rendering_info(RenderingServer.RENDERING_INFO_TOTAL_DRAW_CALLS_IN_FRAME))])

var bad := 0
func expect(what: String, ok: bool) -> void:
	print(("ok    " if ok else "WRONG ") + what); if not ok: bad += 1

func check() -> void:
	var Nature = load("res://scripts/nature.gd"); var W = load("res://scripts/world.gd"); var WD = root.get_node("WorldData")
	var w = W.new(); root.add_child(w); w.build(); var n = w.nature
	var lib: Dictionary = Nature.meshes(); var thick := true; var low := true
	for v in 11:
		# what the trunk measures a man's height above the ground, against the circle one bumps into
		var m: ArrayMesh = lib["v%d_l0" % v]; var a: Array = m.surface_get_arrays(0); var p: PackedVector3Array = a[Mesh.ARRAY_VERTEX]; var c: PackedColorArray = a[Mesh.ARRAY_COLOR]; var rs: Array[float] = []
		for i in p.size():
			if c[i].a < 0.5 and c[i].g < 0.02 and p[i].y > 0.6 and p[i].y < 1.5 and Vector2(p[i].x, p[i].z).length() < 0.9: rs.append(Vector2(p[i].x, p[i].z).length())
		rs.sort(); var r: float = rs[rs.size() / 2] if not rs.is_empty() else 0.0          # (the middle one: low limbs start here too)
		var want := [0.42, 0.5, 0.32, 0.4, 0.3, 0.48, 0.17, 0.14, 0.2, 0.28, 0.4][v] as float
		if r < want * 0.6 or r > want * 1.5: thick = false; print("      variant %d: trunk %.2f, circle %.2f" % [v, r, want])
		if m.get_aabb().position.y > -0.1: low = false
	expect("trunks are as thick as their collision", thick); expect("trunks reach into the ground", low)
	var count := int(w.veg_data.count); var listed := 0; var float_ := 0
	for i in count:
		if w.veg_map.has(i): listed += 1
		if absf(w.veg_inst[i * 6 + 1] - WD.height_at(w.veg_inst[i * 6], w.veg_inst[i * 6 + 2])) > 0.6: float_ += 1
	expect("all %d plants, rocks and logs are known to the game (%d)" % [count, listed], listed == count); expect("none stands off the ground (%d)" % float_, float_ == 0)
	var cam := Camera3D.new(); cam.fov = 75.0; root.add_child(cam); cam.current = true
	var tree := -1
	for i in count:
		if int(w.veg_inst[i * 6 + 5]) == 3 and absf(w.veg_inst[i * 6]) < 300.0: tree = i; break
	var o := Vector3(w.veg_inst[tree * 6], w.veg_inst[tree * 6 + 1], w.veg_inst[tree * 6 + 2]); cam.position = o + Vector3(0, 1.7, 12); cam.look_at(o + Vector3(0, 2, 0))
	var slot: Array = n._of[tree]; var before: int
	n._dirty = true; n._process(0.0); before = slot[0].l0.multimesh.visible_instance_count
	w.kill_veg(tree); n._process(0.0)
	expect("a felled tree is no longer drawn", slot[0].l0.multimesh.visible_instance_count == before - 1)
	var gone: bool = not w.veg_map[tree].is_empty()
	for e in w.veg_map[tree]:
		if e[0].get_instance_transform(int(e[1])).origin.y > -400.0: gone = false
	if DisplayServer.get_name() != "headless": expect("nor its picture far off, nor its shadow", gone)          # (the headless renderer keeps no transforms)
	expect("and one can walk there", not WD._circles.values().any(func(c): return c.kind == "tree" and Vector2(c.x - o.x, c.z - o.z).length() < 0.05))
	var rock := -1
	for i in count:
		if w.veg_ore(i) == "iron_ore": rock = i; break
	expect("a rock with ore in it is known", rock >= 0 and n._of.has(rock)); w.kill_veg(rock); expect("and goes when it is mined", n._of[rock][0].dead[n._of[rock][1]])
	print("%d wrong" % bad); OS.kill(OS.get_process_id()) if bad == 0 else quit(1)

func studio(opt: Dictionary) -> void:
	var Nature = load("res://scripts/nature.gd")
	var sky = load("res://scripts/sky.gd").new(); root.add_child(sky)
	root.msaa_3d = Viewport.MSAA_2X
	sky.set_time(float(opt.get("hour", "11")))
	var ground := MeshInstance3D.new(); var pm := PlaneMesh.new(); pm.size = Vector2(400, 400); ground.mesh = pm
	var gm := StandardMaterial3D.new(); gm.albedo_color = Color(0.30, 0.32, 0.24); gm.roughness = 1.0; pm.material = gm; root.add_child(ground)
	var cam := Camera3D.new(); cam.fov = 50; root.add_child(cam); cam.current = true
	var file := String(opt.get("file", "trees")); var lib: Dictionary = Nature.meshes(file); var mats := {}
	var from := float(opt.get("from", "14")); var gap := float(opt.get("gap", "7")); var h := float(opt.get("height", "1.7")); var look := float(opt.get("look", "6"))
	var idx := 0
	for grp in String(opt.studio).split(";", false):
		var names := grp.split(",", false); var made: Array = []
		for i in names.size():
			var mi := MeshInstance3D.new(); mi.mesh = lib[names[i]]
			for s in mi.mesh.get_surface_count():
				var mn: String = mi.mesh.surface_get_material(s).resource_name
				if not mats.has(mn): mats[mn] = Nature.plant_material(mn) if file != "solids" else Nature.solid_material(mn)
				mi.set_surface_override_material(s, mats[mn])
			mi.position = Vector3((i - (names.size() - 1) * 0.5) * gap, 0, 0); root.add_child(mi); made.append(mi)
		var man := MeshInstance3D.new(); var cm := CapsuleMesh.new(); cm.height = 1.75; cm.radius = 0.22; man.mesh = cm; man.position = Vector3(-names.size() * gap * 0.5 + 1.0, 0.87, from * 0.25); root.add_child(man); made.append(man)
		cam.position = Vector3(0, h, from); cam.look_at(Vector3(0, look, 0))
		for i in 6: await process_frame
		await snap("studio%d" % idx); idx += 1
		for m in made: m.queue_free()
	OS.kill(OS.get_process_id())       # freeing the whole world takes the software renderer minutes

func game(opt: Dictionary) -> void:
	await process_frame          # (the settings are not there yet when a script starts)
	var s = root.get_node_or_null("Settings")
	if s != null:
		s.persist = false
		for kv in String(opt.get("set", "")).split(",", false):
			var p := kv.split(":"); var v = str_to_var(p[1]); s.values[p[0]] = v if v != null else p[1]
	var g = load("res://main.tscn").instantiate(); root.add_child(g); root.disable_3d = true
	while not g.booted: await process_frame
	g.new_game("police")
	var p = g.player; var cam: Camera3D = null
	for v in String(opt.at).split(";", false):
		var e := v.split(",")
		root.disable_3d = true
		g.game_min = (1440.0 * float(e[8]) if e.size() > 8 else 0.0) + float(e[5]) * 60.0; g.autosave_at = INF
		var at := Vector3(float(e[1]), 0, float(e[2])); at.y = root.get_node("WorldData").ground_y(at.x, at.z)
		p.pos = at; p.yaw = float(e[3]); p.pitch = float(e[4]); p.vel = Vector3.ZERO; p.equipped = null
		if g.modules.has("weather"): g.modules.weather.set_kind(e[6], true)
		for z in g.zombies.list.duplicate(): g.zombies.remove(z)
		Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
		for i in 25:
			await process_frame
			p.pos.x = at.x; p.pos.z = at.z; for k in p.stats.parts: p.stats.parts[k].hp = 100.0
		g.hud.root.visible = false
		if e.size() > 7 and float(e[7]) != 0.0:
			if cam == null: cam = Camera3D.new(); root.add_child(cam)
			var gc: Camera3D = p.cam if "cam" in p else root.get_camera_3d()
			cam.fov = gc.fov; cam.far = gc.far; cam.near = 0.05
			cam.position = at + Vector3(0, float(e[7]), 0); cam.rotation = Vector3(float(e[4]), float(e[3]), 0); cam.current = true
		elif cam != null: cam.current = false
		for kv in String(opt.get("env", "")).split(",", false): root.get_viewport().get_camera_3d().get_world_3d().environment.set(kv.split(":")[0], str_to_var(kv.split(":")[1]))
		root.disable_3d = false
		for i in int(opt.get("frames", "5")): await process_frame
		await snap(e[0])
		if String(opt.get("prof", "-")) == e[0]:
			var w = g.world; var n = w.nature
			var under: Array = []; for u in n._under: under.append_array([u.l0, u.l1])
			var t0: Array = []; var t1: Array = []; var ts: Array = []; for k in n.kinds: t0.append(k.l0); t1.append(k.l1); ts.append(k.sh)
			var cells: Array = n.get_children().filter(func(c): return c is MultiMeshInstance3D and c.cast_shadow == GeometryInstance3D.SHADOW_CASTING_SETTING_SHADOWS_ONLY and not ts.has(c))
			var groups := {"terrain": [w.get_node("Terrain")], "town": [w.town_root, w.get_node_or_null("Props")], "ores": [w.get_node_or_null("Ores")], "grass near": n._grass[0][0], "grass far": n._grass[1][0], "under": under, "trees near": t0, "trees mid": t1, "tree shadows near": ts, "tree shadows far": cells, "impostors": [n.get_node_or_null("FarTrees")], "rocks": n.get_tree().get_nodes_in_group("solids")}
			var info := func() -> Array: return [int(RenderingServer.get_rendering_info(RenderingServer.RENDERING_INFO_TOTAL_PRIMITIVES_IN_FRAME)), int(RenderingServer.get_rendering_info(RenderingServer.RENDERING_INFO_TOTAL_DRAW_CALLS_IN_FRAME))]
			for q in groups:
				var on: Array = []
				for c in groups[q]:
					if c != null and c.visible: on.append(c); c.visible = false
				n.set_process(false)
				for i in 2: await process_frame
				await RenderingServer.frame_post_draw
				var a: Array = info.call()
				for c in on: c.visible = true
				for i in 2: await process_frame
				await RenderingServer.frame_post_draw
				var b: Array = info.call(); print("   %-18s %8d tris %5d draws" % [q, b[0] - a[0], b[1] - a[1]])
			n.set_process(true)
	OS.kill(OS.get_process_id())       # freeing the whole world takes the software renderer minutes
