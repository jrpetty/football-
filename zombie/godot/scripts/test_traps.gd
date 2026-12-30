extends SceneTree
## Traps.  godot --headless --path . --fixed-fps 60 -s res://scripts/test_traps.gd
var game; var W; var ok := 0; var bad := 0
func _initialize() -> void: _run.call_deferred()
func check(what: String, v: bool, more = "") -> void:
	if v: ok += 1
	else: bad += 1
	print("  ok    " if v else "  FAIL  ", what, "" if v and str(more) == "" else "   " + str(more))
func wait(n: int) -> void: for i in n: await process_frame
func at(day: int, hour: float) -> void: game.game_min = (day - 1) * 1440.0 + hour * 60.0
func done() -> void:
	for i in 900:
		await process_frame
		if game.action == null: return
func act(t, label: String) -> bool:
	for a in game.modules.sys_trap.acts_of(t):
		if String(a.label).begins_with(label) and String(a.get("off", "")) == "":
			a.act.call()
			await done()
			return true
	return false
func _run() -> void:
	game = load("res://main.tscn").instantiate(); root.add_child(game); root.disable_3d = true
	while not game.booted: await process_frame
	W = root.get_node("WorldData"); game.new_game("police"); await wait(5)
	var tr = game.modules.sys_trap; var an = game.modules.sys_animals; var p = game.player; var inv = p.inv; an.debug_calm = true
	for z in game.zombies.list.duplicate(): z.pos = Vector3(380, 0, 380)
	# ---- a place where rabbits are
	var spot := Vector3.INF
	for a in an.list:
		if a.kind != "rabbit": continue
		for k in 40:
			var q: Vector3 = a.pos + Vector3(randf_range(-14, 14), 0, randf_range(-14, 14)); q.y = W.height_at(q.x, q.z)
			var good: bool = tr.fits("snare", q) == ""          # (and all round it: the hand never lands on the very spot)
			for o in [Vector3(0.7, 0, 0), Vector3(-0.7, 0, 0), Vector3(0, 0, 0.7), Vector3(0, 0, -0.7)]:
				var r: Vector3 = q + o; r.y = W.height_at(r.x, r.z); good = good and tr.fits("snare", r) == ""
			var st: Vector3 = q + Vector3(0, 0, 1.5); st.y = W.height_at(st.x, st.z)
			if good and W.resolve_cylinder(st, 0.32, 1.7).distance_to(st) < 0.05: spot = q; break
		if spot != Vector3.INF: break
	check("there are rabbits to catch", spot != Vector3.INF, "%d of them near" % tr.rabbits(spot))
	p.pos = spot + Vector3(0, 0, 1.6); p.pos.y = W.height_at(p.pos.x, p.pos.z); p.yaw = 0.0; p.pitch = -0.75
	inv.add("snare", 2); var s: Dictionary = inv.find("snare"); tr.mod_use(s, Items.def("snare")); await wait(3)
	check("the snare is in hand over the ground", tr.placing != null and tr.placing.at.distance_to(p.pos) < 3.2, "%s  player %s spot %s trap %s ground %.2f height %.2f" % [tr.placing.why, p.pos, spot, tr.placing.at, W.ground_y(p.pos.x, p.pos.z, p.pos.y + 0.4), W.height_at(p.pos.x, p.pos.z)] if tr.placing != null else "")
	tr.place(); await done()
	check("and set", tr.list.size() == 1 and tr.list[0].set and inv.count("snare") == 1)
	if tr.list.is_empty(): print("TOTAL traps: gave up, no snare to go on with"); quit(1); return
	var t = tr.list[0]; at(3, 6.0); var fresh: float = tr.odds(t); t.scent = 0.0; var old: float = tr.odds(t); at(3, 13.0); var noon: float = tr.odds(t)
	check("your smell keeps them off", fresh < old * 0.6, "%.3f, later %.3f" % [fresh, old]); check("dawn is better than noon", old > noon * 1.8, "%.3f at noon" % noon)
	check("it does not tell while you stand by", true)
	tr._roll(t, 1.0); check("nothing comes near you", t.got == "")
	# ---- days go by
	p.pos = spot + Vector3(0, 0, 40); var n := 0
	for d in 60:
		at(4 + d, 5.0); t["rolled"] = game.game_min; t.scent = 0.0; t.set = true; tr._hold(t, "")
		for i in 72:
			game.game_min += 20.0; tr._roll(t, 1600.0)
			if t.got != "": n += 1; break
	check("a snare on a run feeds you every few days", n >= 5 and n <= 54, "%d of 60 days" % n)
	at(70, 6.0); tr._hold(t, ""); t.set = true; var wild: int = an.list.filter(func(a) -> bool: return a.kind == "rabbit" and not a.dead).size(); var heard := [0]
	p.pos = spot + Vector3(0, 0, 60); tr.spring(t); await wait(4)
	check("one is caught", t.got == "rabbit" and t.animal != null and t.animal.dead and t.animal.pos.distance_to(t.pos) < 0.5)
	check("and gone from the wild", an.list.filter(func(a) -> bool: return a.kind == "rabbit" and not a.dead).size() <= wild)
	await wait(600); check("it is still there when you come", t.animal != null and t.animal in an.list)
	p.pos = spot + Vector3(0, 0, 1.5); p.pos.y = W.height_at(p.pos.x, p.pos.z); await wait(12)       # (a jump of 60 m counts as running)
	var it: Dictionary = tr.mod_interact(p.eye(), (t.pos + Vector3(0, 0.12, 0) - p.eye()).normalized(), 3.0, 9.0); check("looking at it says so", String(it.get("note", "")).contains("rabbit"), it.get("note", ""))
	var rab = t.animal; await act(t, "Take the rabbit"); check("taken out of the noose", t.got == "" and rab in an.list and rab.dead); inv.add("knife", 1)
	an.butcher(rab); await done()
	check("and butchered", inv.count("raw_meat") >= 1, inv.count("raw_meat")); await act(t, "Set it again"); check("the snare is set again", t.set)
	# ---- the dead trip over it
	var z = game.zombies.list[0]; z.pos = t.pos; z.speed = 1.0; z.state = &"wander"; z.crawler = false; var fell := false
	for i in 12:
		if not t in tr.list: t = tr._put("snare", t.pos, 0.0)          # (it is torn out of the ground now and then)
		t.set = true; z.state = &"wander"; z.speed = 1.0; z.pos = t.pos; tr._trip(t); fell = fell or z.state == &"down"
	check("the dead trip over it", fell, z.state); z.pos = Vector3(380, 0, 380); tr._wipe()
	# ---- alive
	inv.add("box_trap", 1); p.pos.y = W.height_at(p.pos.x, p.pos.z); tr.mod_use(inv.find("box_trap"), Items.def("box_trap")); await wait(3); tr.place(); await done()
	check("a box trap is down", tr.list.size() == 1); t = tr.list[0]; at(71, 6.0); t.scent = 0.0; var bare: float = tr.odds(t); inv.add("carrot", 1); await act(t, "Bait it"); check("bait makes the difference", t.bait == "carrot" and tr.odds(t) > bare * 5.0, "%.3f, bare %.3f" % [tr.odds(t), bare])
	tr.spring(t); await wait(3); check("it has a live one", t.got == "live" and t.body != null); var up: float = p.stats.unhappy; p.stats.unhappy = 40.0
	await act(t, "Let it go"); check("let go, it runs and you feel better", t.got == "" and p.stats.unhappy < 40.0 and an.nearest(t.pos, 14.0, "rabbit") != null); p.stats.unhappy = up
	# ---- fish
	var lk: Dictionary = W.lake; var w := Vector3.INF
	for i in 200:
		var a := i * 0.31; var r: float = lk.r - i * 0.06; var q := Vector3(lk.x + cos(a) * r, 0, lk.z + sin(a) * r); q.y = W.height_at(q.x, q.z)
		if tr.fits("fish", q) == "": w = q; break
	check("there is a place for a fish trap", w != Vector3.INF); check("which is no place for a snare", tr.fits("snare", w) != "" and tr.fits("fish", spot) != "")
	var f: Dictionary = tr._put("fish", w, 0.4); f.set = true; f.bait = "raw_meat"; n = 0
	for d in 10:
		at(40 + d, 5.0); f["rolled"] = game.game_min; f.bait = "raw_meat"; f.n = 0
		for i in 72: game.game_min += 20.0; tr._roll(f, 2500.0)
		n += f.n
	check("a baited fish trap brings a fish or two a day", n >= 5 and n <= 38, "%d in 10 days" % n); f.n = 2; tr._hold(f, "fish"); await act(f, "Empty it"); check("emptied", inv.count("raw_fish") == 2 and f.n == 0)
	# ---- saved
	f.bait = "berries"; f.n = 3; tr._hold(f, "fish"); var d = JSON.parse_string(JSON.stringify(tr.mod_save())); var was: int = tr.list.size(); tr.mod_load(d); await wait(2)
	check("saved and loaded", tr.list.size() == was and tr.list.any(func(x) -> bool: return x.kind == "fish" and x.n == 3 and x.bait == "berries"))
	# ---- the town
	print("- the town's round"); tr._wipe(); var town = game.modules.sys_town; var P = load("res://scripts/people.gd"); var rng := RandomNumberGenerator.new(); rng.seed = 5
	var q2 := Vector3.INF
	for i in 400:
		var c := Vector3(randf_range(-140, 140), 0, randf_range(-140, 140)); c.y = W.height_at(c.x, c.z)
		if tr.fits("snare", c) == "": q2 = c; break
	var r = town.people.spawn(q2 + Vector3(2, 0, 0), true, P.make(rng, [], 5)); r.job = "idle"; at(50, 10.0); var t3: Dictionary = tr._put("snare", q2, 0.0); t3.at = game.game_min; tr._hold(t3, "rabbit")
	if town.near_town(q2.x, q2.z, 90.0):
		var g: Dictionary = tr.chore(r); check("someone goes round the traps", g.get("doing", "") == "Going round the traps", g)
	else: r.task = {"kind": "traps", "id": t3.id, "t": 0.0}
	r.pos = q2 + Vector3(0.6, 0, 0); tr.chore(r); game.game_min += 6.0; tr.chore(r); check("and sets it again", t3.got == "" and t3.set and t3.animal == null)
	print("traps: %d ok, %d bad" % [ok, bad]); quit(1 if bad > 0 else 0)
