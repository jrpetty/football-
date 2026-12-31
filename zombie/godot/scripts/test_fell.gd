extends SceneTree
## Cutting down a tree.  godot --headless --path . --fixed-fps 60 -s res://scripts/test_fell.gd
var game; var W; var ok := 0; var bad := 0
func _initialize() -> void: _run.call_deferred()
func check(what: String, v: bool, more = "") -> void:
	if v: ok += 1
	else: bad += 1
	print("  ok    " if v else "  FAIL  ", what, "" if v and str(more) == "" else "   " + str(more))
func wait(n: int) -> void: for i in n: await process_frame
func _run() -> void:
	game = load("res://main.tscn").instantiate(); root.add_child(game); root.disable_3d = true
	while not game.booted: await process_frame
	W = root.get_node("WorldData"); game.new_game("police"); await wait(5); var p = game.player; var zs = game.zombies; game.modules.sys_animals.debug_calm = true; zs.clear(); var w = game.world
	var tree = null
	for c in W.query(-260, 60, -120, 200):
		if c.get("kind") == "tree" and w.nature._of.has(int(c.ref)) and W.query(c.x - 9, c.z - 9, c.x + 9, c.z + 9).filter(func(o) -> bool: return not "kind" in o).is_empty(): tree = c; break
	check("there is a tree", tree != null)
	if tree == null: quit(1); return
	var i := int(tree.ref); var base: Vector3 = w.veg_pos(i); for s in p.inv.stacks.duplicate(): p.inv.remove_uid(int(s.uid), int(s.n))
	p.inv.add("axe", 1); p.equipped = int(p.inv.find("axe").uid); p.stats.stamina = 100.0
	p.pos = base + Vector3(float(tree.r) + 1.0, 0, 0); p.pos.y = W.height_at(p.pos.x, p.pos.z); p.yaw = PI * 0.5; p.pitch = -0.1; await wait(50)
	var strokes := 0; var cut0 := Vector3.ZERO; var grew := false
	while not w.veg_dead.has(i) and strokes < 12:
		p.stats.stamina = 100.0; p.pos = base + Vector3(float(tree.r) + 1.0, 0, 0); p.pos.y = W.height_at(p.pos.x, p.pos.z); game._start_swing(p.equipped_stack()); strokes += 1; await wait(90)
		var d = w.felling._cuts.get(i)
		if d != null: grew = grew or (cut0 != Vector3.ZERO and d.size.x > cut0.x); cut0 = d.size
	check("a handful of strokes", strokes >= 4 and strokes <= 6, "%d" % strokes); check("each leaves its cut", grew, cut0); check("it does not just vanish", w.felling._down.size() == 1)
	var f: Dictionary = w.felling._down[0] if w.felling._down.size() > 0 else {}
	if f.is_empty(): print("==== FELL: %d ok, %d bad" % [ok, bad + 1]); quit(1); return
	var st = w.felling._stumps.get(i); check("it breaks where it was cut", st != null and st[3] != null and absf(float(w.felled[i]) - 1.2) < 0.45 and absf(f.node.global_position.y - base.y - float(w.felled[i])) < 0.1, w.felled.get(i)); check("the stump is only the foot of it", st[0].mesh.get_aabb().size.y < 6.0 and st[0].mesh.get_surface_count() > 0, st[0].mesh.get_aabb().size); check("it falls away from the axe", f.dir.dot(Vector3(-1, 0, 0)) > 0.4, f.dir); var at: Vector3 = f.base + f.dir * 4.0; var z = zs.spawn(at.x, at.z, 0); z.pos = Vector3(at.x, W.ground_y(at.x, at.z), at.z); z.pause = 99.0; z.idle_act = &""; z.state = &"idle"
	var side: Vector3 = at + f.dir.rotated(Vector3.UP, PI * 0.5) * 5.0; var y = zs.spawn(side.x, side.z, 0); y.pos = Vector3(side.x, W.ground_y(side.x, side.z), side.z); y.pause = 99.0; y.state = &"idle"
	var n := 0; var drops: int = w.drops.size(); var th := 0.0; var back := false
	while not f.hit and n < 900: await process_frame; n += 1; z.pos = Vector3(at.x, z.pos.y, at.z); y.pos = Vector3(side.x, y.pos.y, side.z); back = back or f.th < th - 0.001; th = f.th
	check("takes its time, then comes", n > 60 and n < 420 and not back, "%.1f s, %.0f m tall" % [n / 60.0, f.h]); check("lies down", f.end > 1.1 and f.end < 1.9, "%.2f rad" % f.end); await wait(3)
	check("whoever stood under it is dead", String(z.state) == "dead", z.state); check("whoever stood beside it is not", String(y.state) != "dead", y.state); check("there is a stump", w.felling._stumps.size() == 1)
	var mid: Vector3 = f.base + f.dir * (float(f.r) + 1.4); check("nobody walks through the trunk", W.query(mid.x - 0.3, mid.z - 0.3, mid.x + 0.3, mid.z + 0.3).any(func(o) -> bool: return o in f.posts))
	await wait(70); check("off the stump, on the ground", absf(f.node.global_position.y - W.height_at(f.node.global_position.x, f.node.global_position.z)) < 0.1 and f.end > 1.1, "%.2f rad" % f.end)
	n = 0
	while w.felling._down.size() > 0 and n < 900: await process_frame; n += 1
	var pile = null; for d in w.drops: if d.label == "Felled timber": pile = d
	check("cut up in the end", w.felling._down.is_empty() and n < 600); check("and the logs are there", w.drops.size() == drops + 1 and pile != null and pile.inv.count("log") >= 2 and pile.node.get_child_count() >= 2, pile.inv.count("log") if pile != null else -1); check("nothing left in the way", W.query(mid.x - 0.3, mid.z - 0.3, mid.x + 0.3, mid.z + 0.3).filter(func(o) -> bool: return o in f.posts).is_empty())
	# saved, and there again
	game.save_game(false); var kept: Array = JSON.parse_string(JSON.stringify(w.felled.keys().map(func(k) -> Array: return [k, w.felled[k]]))); check("the stump is remembered", kept.size() == 1 and int(kept[0][0]) == i)
	# chopped out
	var c0 = st[3]; strokes = 0
	while w.felling._stumps.has(i) and strokes < 8:
		p.stats.stamina = 100.0; p.pos = base + Vector3(float(tree.r) + 0.95, 0, 0); p.pos.y = W.height_at(p.pos.x, p.pos.z); p.yaw = PI * 0.5; p.pitch = -0.45; game._start_swing(p.equipped_stack()); strokes += 1; await wait(90)
	check("the stump can be chopped out", strokes >= 3 and strokes <= 4 and not W._circles.has(c0.id), strokes)
	# a porch post is not a plant
	var post = null
	for q in W._circles.values(): if q.kind == "post": post = q; break
	for id in ["axe", "bat"]:
		if p.inv.find(id) == null: p.inv.add(id, 1)
		p.equipped = int(p.inv.find(id).uid); p.stats.stamina = 100.0; p.pos = Vector3(post.x + 0.9, post.y0 + 0.3, post.z); p.yaw = PI * 0.5; p.pitch = 0.0; await wait(40); game._start_swing(p.equipped_stack()); await wait(70)
	print("==== FELL: %d ok, %d bad" % [ok, bad]); quit(1 if bad else 0)
