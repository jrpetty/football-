extends "res://scripts/test_home.gd"
## Headless test of the things that lie about: the shapes of furniture, falling, setting down, throwing, taking,
## looking closely, bullets, blasts and saves.
##   godot --headless --fixed-fps 60 --path zombie/godot -s res://scripts/test_things.gd

var th
var Inv

func still(t, limit := 6.0) -> void:
	await wait(limit, func() -> bool: return t.rest or not th.things.has(t)); await frames(2)

func _run() -> void:
	W = root.get_node("WorldData")
	game = load("res://main.tscn").instantiate(); root.add_child(game)
	for i in 4000:
		await process_frame
		if game.state == "menu": break
	game.new_game("unemployed", {}); await frames(5); Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	game.player.inv.capacity = INF
	home = game.modules.sys_home; th = game.modules.sys_things; p = game.player
	Inv = load("res://scripts/inventory.gd"); calm(); var PS = load("res://scripts/prop_shape.gd"); PS.finish()
	# ---- shapes
	var table = PS.of("table"); ok("a table has a top", table != null and table.tops.size() > 0)
	var h: float = table.top_below(0.0, 0.0, 2.0); ok("... at table height", h > 0.65 and h < 0.95, "%.3f" % h)
	ok("... and air above it", table.room(0.0, 0.0, h) > 1.0)
	ok("a shelf has several levels", _levels(PS.of("bookshelf")) >= 3, str(_levels(PS.of("bookshelf"))))
	# ---- what lies in the houses
	var f = null
	for x in home.fixtures:
		if x.kind == "table" and x.b > 0: f = x; break
	await face(f, Vector3(0, h, 0)); await wait(1.5); calm()
	var laid: Array = th.things.filter(func(t) -> bool: return t.seed != "")
	ok("people left things lying about", laid.size() > 3, str(laid.size()))
	var bad := 0
	for t in laid:
		var u: Array = th.under(t.pos + Vector3(0, 0.03, 0), th._fixes(t.pos, 2.0))
		if absf(float(u[0]) - t.pos.y) > 0.045: bad += 1
	ok("... all of them on something", bad == 0, "%d of %d float" % [bad, laid.size()])
	# ---- dropping
	for t in th.near(f.pos, 3.0): th.remove(t)
	var n0: int = th.things.size(); p.inv.add("canned_beans", 3)
	var s = p.inv.find("canned_beans"); game.drop_stack(int(s.uid), 2); await frames(1)
	ok("two tins leave the hand as two things", th.things.size() == n0 + 2 and p.inv.count("canned_beans") >= 1)
	var a = th.things[-1]; await still(a); var y: Array = th.under(a.pos + Vector3(0, 0.04, 0), th._fixes(a.pos, 2.0))
	ok("... and come to rest on the floor or the furniture", a.rest and absf(a.pos.y - float(y[0])) < 0.05, "%.3f on %.3f" % [a.pos.y, y[0]])
	# ---- picking up
	await _see(a); ok("looking at it finds it", game.target != null and game.target.get("thing") == a, str(game.target.get("title", "?")) if game.target != null else "nothing")
	var c0: int = p.inv.count("canned_beans"); act("Take").act.call(); await frames(3); ok("taking it", p.inv.count("canned_beans") == c0 + 1 and not th.things.has(a))
	# ---- setting down on the table
	await face(f, Vector3(0, h, 0)); th.place_from_pack(int(p.inv.find("canned_beans").uid)); var found := false
	for i in 24:
		aim(f.at(Vector3(randf_range(-0.6, 0.6), h, randf_range(-0.3, 0.3)))); await frames(2); th._step_place(0.016)
		if th.put.ok and th.put.at.y > f.pos.y + 0.5: found = true; break
	ok("a clear spot on the table", found, str(th.put.why)); var nt: int = th.things.size(); th.set_down(); await frames(2)
	var b = th.things[-1]; ok("it stands there", th.things.size() == nt + 1 and absf(b.pos.y - f.pos.y - h) < 0.06, "%.3f" % (b.pos.y - f.pos.y))
	# ---- on something else that is there already
	p.inv.add("canned_beans", 1); th.place_from_pack(int(p.inv.find("canned_beans").uid)); aim(th.middle(b)); await frames(2)
	ok("not through another thing", th._fits("canned_beans", b.pos, Basis.IDENTITY, f) != ""); var before: int = p.inv.count("canned_beans"); th.cancel_place(); ok("thinking better of it", p.inv.count("canned_beans") == before + 1)
	# ---- the table goes
	home.remove_fix(f, false); await still(b); ok("take the table away and it falls", b.pos.y < f.pos.y + 0.2, "%.3f" % (b.pos.y - f.pos.y))
	# ---- glass
	p.inv.add("jar", 2); var g = th.toss(p.inv.remove_uid(int(p.inv.find("jar").uid), 1), p.eye(), Vector3(0, -7.0, 0)); await wait(1.0); ok("a jar thrown down breaks", not th.things.has(g))
	# ---- throwing, and who hears it
	p.pos = Vector3(-168, 0, -186); p.pos.y = W.height_at(-168, -186); p.pitch = 0.1; await frames(3)
	p.inv.add("stone", 1); th.place_from_pack(int(p.inv.find("stone").uid)); await frames(1); th.throw(); await frames(1); var st = th.things[-1]; var from: Vector3 = st.pos; await still(st, 9.0)
	ok("a stone flies a good way and lies on the ground", from.distance_to(st.pos) > 6.0 and absf(st.pos.y - W.ground_y(st.pos.x, st.pos.z, st.pos.y + 0.2)) < 0.06, "%.1f m" % from.distance_to(st.pos))
	# ---- bullets
	var tin = th.add(Inv.make_stack("canned_soup"), p.pos + Vector3(0, 0, -4)); tin.pos.y = W.ground_y(tin.pos.x, tin.pos.z); var d: Vector3 = (th.middle(tin) - p.eye()).normalized()
	var sh: Dictionary = th.mod_shot(p.eye(), d, 30.0); ok("a bullet finds a tin", not sh.is_empty()); 
	if not sh.is_empty(): sh.hit.call(20.0, d); await still(tin); ok("... and knocks it away", tin.pos.distance_to(p.pos) > 4.3, "%.1f" % tin.pos.distance_to(p.pos))
	# ---- a torch left burning
	p.inv.add("flashlight", 1); var fl: Dictionary = p.inv.remove_uid(int(p.inv.find("flashlight").uid), 1); var tl = th.add(fl, p.pos + Vector3(1, 0, 0)); th._show(tl)
	for q in th.acts_for(tl):
		if String(q.label).begins_with("Switch it on"): q.act.call()
	ok("a torch shines where it lies", tl.on and tl.lamp != null)
	# ---- a closer look
	th.inspect(p.inv.find("canned_beans")); await frames(20); ok("both hands hold it up", th.look != null and th.offer() != null and th.mod_blocks_control()); var ev := InputEventMouseButton.new(); ev.button_index = MOUSE_BUTTON_LEFT; ev.pressed = true; th.mod_input(ev); ok("... and put it away", th.look == null)
	# ---- food where it lies
	var ap: Dictionary = Inv.make_stack("apple"); ap.age = 0.0; var at = th.add(ap, p.pos + Vector3(-1, 0, 0)); game.game_min += 2880.0; th._age(at); ok("food goes on turning", absf(float(at.s.age) - 2.0) < 0.01)
	# ---- a save
	var data = JSON.parse_string(JSON.stringify(th.mod_save())); var n1: int = th.things.filter(func(t) -> bool: return t.seed == "").size(); var tk: int = th.taken.size(); var where: Vector3 = tl.pos
	th.mod_load(data); ok("a save keeps them", th.things.size() == n1 and th.taken.size() == tk, "%d of %d" % [th.things.size(), n1])
	var again = th.things.filter(func(t) -> bool: return t.on); ok("... the torch still burning in its place", again.size() == 1 and again[0].pos.distance_to(where) < 0.01)
	# ---- cost
	var t0 := Time.get_ticks_usec()
	for i in 60: th.mod_interact(p.eye(), p.forward(), 2.6, 2.6)
	print("mod_interact %.3f ms" % ((Time.get_ticks_usec() - t0) / 60000.0)); t0 = Time.get_ticks_usec()
	for i in 60: th.cast(p.eye(), p.forward(), 2.4)
	print("cast %.3f ms   shapes %d" % [(Time.get_ticks_usec() - t0) / 60000.0, PS._all.size()])
	print("==== %d passed, %d failed ====" % [passes, fails]); quit(1 if fails > 0 else 0)

func _levels(s) -> int:
	var seen := {}
	for l in s.tops:
		for y in l: seen[int(y * 10.0)] = seen.get(int(y * 10.0), 0) + 1
	return seen.values().filter(func(n: int) -> bool: return n > 20).size()

func _see(t) -> void:
	for a in 8:
		var d := Vector3(sin(a * TAU / 8.0), 0, cos(a * TAU / 8.0)) * 0.9; var at: Vector3 = t.pos + d; var free: Vector3 = W.resolve_cylinder(at + Vector3(0, 0.05, 0), 0.32, 1.6)
		p.pos = Vector3(free.x, W.ground_y(free.x, free.z, t.pos.y + 0.4), free.z); p.vel = Vector3.ZERO; await frames(2); aim(th.middle(t)); await look()
		if game.target != null and game.target.get("thing") == t: return
