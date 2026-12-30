extends SceneTree
## The long road, from the first night to the people on foot.  godot --headless --path . --fixed-fps 60 -s res://scripts/test_story.gd
var game; var W; var ok := 0; var bad := 0; var s; var p; var town
func _initialize() -> void: _run.call_deferred()
func check(what: String, v: bool, more = "") -> void:
	if v: ok += 1
	else: bad += 1
	print("  ok    " if v else "  FAIL  ", what, "" if v and str(more) == "" else "   " + str(more))
func wait(n: int) -> void: for i in n: await process_frame
func at(day: int, hour: float) -> void: game.game_min = (day - 1) * 1440.0 + hour * 60.0
func clear() -> void:
	for z in game.zombies.list.duplicate(): game.zombies.remove(z)
func act() -> bool:
	p.pos = s.site + Vector3(0, 0, 2.3); p.pos.y = W.height_at(p.pos.x, p.pos.z); p.yaw = 0.0; p.pitch = -0.2; await wait(2)
	var t: Dictionary = s.mod_interact(p.eye(), p.forward(), 2.4, 9.0)
	if t.is_empty() or String(t.actions[0].off) != "": print("      ", t.get("actions", "nothing there")); return false
	t.act.call()
	for i in 900:
		await process_frame
		if game.action == null: return true
	return false
func _run() -> void:
	game = load("res://main.tscn").instantiate(); root.add_child(game); root.disable_3d = true
	while not game.booted: await process_frame
	W = root.get_node("WorldData"); game.new_game("police"); await wait(5); s = game.modules.sys_story; p = game.player; town = game.modules.sys_town; game.modules.sys_animals.debug_calm = true
	print("- alone"); check("it opens with a title", s._card.t > 0.0 and s._card.b == "Alone", s._card.b); check("the first aims are the old ones", game.objective_text().begins_with("Search the cabin"))
	game.objective = 3; await wait(3); check("then the night", game.objective_text().begins_with("Live through the night"), game.objective_text()); at(2, 6.0); await wait(3); check("lived through", s.id() == "voice", s.id())
	game.modules.sys_radio.known["loop"] = true; await wait(3); check("a voice was found", s.id() == "stranger" and s._card.b == "Company", s.id())
	print("- company"); clear()
	var h = null; var c := Vector3(-110, 0, 40)
	for i in 900:
		var q := Vector3(-110 + cos(i * 2.4) * i * 0.13, 0, 40 + sin(i * 2.4) * i * 0.13); q.y = W.height_at(q.x, q.z)
		if W.slope_at(q.x, q.z) > 0.15 or not W.query(q.x - 7, q.z - 7, q.x + 7, q.z + 7).is_empty(): continue
		var t: Dictionary = town.build.target_for("hub", q, 0)
		if town.build.check(t) == "": h = town.build.place(t, {}); c = q; break
	p.pos = c + Vector3(0, 0, 9); p.pos.y = W.height_at(p.pos.x, p.pos.z); await wait(3)
	town.level = 2
	for i in 900:
		var q := c + Vector3(cos(i * 2.4) * (9.0 + i * 0.05), 0, sin(i * 2.4) * (9.0 + i * 0.05)); var t: Dictionary = town.build.target_for("storage", q, 0)
		if t.is_empty(): continue
		if i % 300 == 0: print("      store: ", town.build.check(t))
		if town.build.check(t) == "":
			town.build.place(t, {})
			break
	check("a hall stands", h != null and town.hub() != null)
	var ppl: Array = []
	for i in 3: ppl.append(town.people.spawn(c + Vector3(6 + i, 0, 5), true))
	await wait(4); check("one, a hall and three at the table are all noticed at once", s.id() == "ask", s.id()); check("part three", s._card.b == "Something they can see")
	print("- the trucks"); check("the trucks ask", s.on_air("convoy").size() == 3 and game.modules.sys_radio._convoy().size() == 3); s.heard("convoy"); await wait(3)
	check("heard, and a place is found", s.id() == "fire" and s.site != Vector3.INF, s.site); check("near the hall, on open ground", s.site.distance_to(Vector3(c.x, s.site.y, c.z)) < 62.0 and W.slope_at(s.site.x, s.site.z) < 0.3)
	print("- the pile"); at(5, 12.0); p.inv.add("log", 10); check("logs are piled", await act() and s.wood == 10 and s._logs.size() == 10, s.wood); check("not lit yet", not await act()); town.deposit("log", 30)
	for r in ppl: r.job = "idle"; r.task = {}
	at(5, 9.0)
	for i in 60 * 170:
		await process_frame
		if s.wood >= 24: break
		if i % 600 == 0: at(5, 9.0)
		if i % 1800 == 0: print("      ", s._store_logs(), " in store, ", ppl.map(func(r): return r.job), " ", s.wood, " logs, ", ppl.map(func(r): return [r.task.get("kind", "-"), int(r.pos.distance_to(s.site))]))
	check("the town carries the rest", s.wood == 24, s.wood); check("not by day", s._why_not() != ""); at(5, 20.0); p.inv.add("lighter", 1)
	print("- three nights")
	for n in 3:
		clear(); s.wood = 24; at(5 + n, 20.0); p.inv.add("lighter", 1) if p.inv.count("lighter") < 1 else null
		check("lit, night %d" % (n + 1), await act() and s.left > 0.0 and s._fire != null, s.left); var before: int = game.zombies.list.size(); at(5 + n, 20.6); s.burnt = 20.0; await wait(5); check("they come", game.zombies.list.size() >= before + 8, game.zombies.list.size() - before)
		if n == 0:
			var o: Dictionary = game.modules.sys_story.mod_save(); s.mod_load(o); check("it burns on after a load", s.left > 0.0 and s._fire != null and s.site != Vector3.INF and s.wood == 0); clear()
			var l0: float = s.left; await wait(60); var slow: float = l0 - s.left; for i in 4: var z = game.zombies.spawn(s.site.x + 2.2, s.site.z + i * 0.7 - 1.0, 0); z.state = &"idle"; z.pause = 99.0
			l0 = s.left; await wait(60); check("trampled, it goes down faster", l0 - s.left > slow * 1.7, "%.2f against %.2f a second" % [l0 - s.left, slow])
		clear(); s.burnt = 239.0; s._sent = 2; await wait(90); check("it counts", s.nights == n + 1, s.nights)
		s.left = 0.5; await wait(60); check("and burns out", s.left <= 0.0 and s._fire == null)
		if n < 2: check("the trucks saw it", s.on_air("convoy").size() == 3 and s.on_air("walt").size() == 2); check("once a night", s._why_not() == "Once a night is enough", s._why_not())
	check("then the morning", s.id() == "dawn", s.id()); var was: int = town.people.residents().size(); at(9, 7.0); await wait(300)
	check("they walk in", town.people.residents().size() == was + 6, town.people.residents().size() - was); var walt = town.people.residents().filter(func(r): return r.p.first == "Walt"); check("Walt is an old man", walt.size() == 1 and walt[0].p.look.sex == "m" and int(walt[0].p.age) == 71)
	check("the title", s._card.a == "REKINDLED", s._card.c); await wait(120); check("and the town goes on", s.id() == "after" and s.text().begins_with("Make it a"), s.text())
	var tins := 0
	for st in town.stores(): tins += st.count("canned_peaches")
	check("they brought the tins", tins > 0, tins)
	print("story: %d ok, %d bad" % [ok, bad]); quit(1 if bad else 0)
