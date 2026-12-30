extends SceneTree
## The radio, the television's voice and people talking.  godot --headless --path . --fixed-fps 60 -s res://scripts/test_radio.gd
var game; var ok := 0; var bad := 0
func _initialize() -> void: _run.call_deferred()
func check(what: String, v: bool, more = "") -> void:
	if v: ok += 1
	else: bad += 1
	print("  ok    " if v else "  FAIL  ", what, "" if v and str(more) == "" else "   " + str(more))
func wait(n: int) -> void: for i in n: await process_frame
func secs(s: float) -> void: await wait(int(s * 60.0))
func at(day: int, hour: float) -> void: game.game_min = (day - 1) * 1440.0 + hour * 60.0
func _run() -> void:
	game = load("res://main.tscn").instantiate(); root.add_child(game); root.disable_3d = true
	while not game.booted: await process_frame
	game.new_game("police"); await wait(5)
	for z in game.zombies.list.duplicate(): game.zombies.remove(z) if game.zombies.has_method("remove") else null
	var rad = game.modules.sys_radio; var v = game.modules.voices; var p = game.player;
	print("- the pocket radio")
	var c = null; for q in game.world.containers: if Vector2(q.pos[0] - p.pos.x, q.pos[2] - p.pos.z).length() < 14.0 and (q.get("stacks", []) as Array).any(func(s) -> bool: return s.id == "radio"): c = q
	check("one waits in the cabin", c != null, c.kind_id if c != null else "")
	check("the voices are there", v.has_air(rad.T.LOOP.intro[0]), v._at.keys())
	p.inv.add("radio", 1, {"dur": 100.0, "freq": 87.9, "vol": 0.7}); rad.open(); await wait(3)
	check("the face opens", game.hud.window_kind == "radio"); game.hud.close_window(); await wait(2)
	at(2, 10.0); check("the loop is on the air by day, Walt is not", rad.on_air("loop") and not rad.on_air("walt"))
	rad.toggle(); await secs(2.0); check("switched on at 87.9 a voice speaks", v.speaking() == 1 and rad.line != "", [rad.line, rad._prog.size(), rad._i, rad._t, rad._station, v.speaking(), rad.playing()])
	check("with only a breath of hiss", rad._hiss.playing and rad._hiss.volume_db < -18.0, rad._hiss.volume_db)
	rad.tune(94.0); await secs(0.6); check("between stations there is only hiss", v.speaking() == 0 and rad._hiss.volume_db > -10.0, rad._hiss.volume_db)
	rad.tune(98.5); var tune := false
	for i in 40:
		await secs(1.0)
		if rad._tune.playing: tune = true; break
	check("98.5 plays a tune", tune); check("and is pencilled on the dial", rad.known.has("gold"))
	var w = game.modules.weather; var good := 0
	for i in 60:
		var said: String = w.ahead(); var now: String = w.kind; var turn: float = w.next_change
		game.game_min = turn + 0.1; await process_frame
		if said == w.kind or said == now: good += 1
	check("the forecast is true", good >= 58, "%d of 60" % good)
	at(4, 9.5); game.modules.sys_loot.drop = null; game.modules.sys_loot.next_drop = 3 * 1440.0 + 720.0
	check("the relief flight is announced on the day", rad.flight_text() == "flight_today"); at(3, 9.5); check("and the day before", rad.flight_text() == "flight_tomorrow")
	at(1, 18.5); check("Walt talks in the evening", rad.on_air("walt")); at(14, 18.5); check("Ines has the news", rad._walt()[0][0] == "ines")
	at(12, 18.5); check("two evenings of silence", not rad.on_air("walt")); at(11, 18.5); rad.tune(91.3)
	for i in 80:
		await secs(1.0)
		if rad.heard_last: break
	check("the last broadcast is heard to the end", rad.heard_last)
	at(12, 8.0); await wait(5); var box = rad._box_near(Vector3(-180, 0, 180), ["toolbox", "dresser", "counter", "desk", "wardrobe"], 14.0)
	check("he left what he promised", rad.paid and box != null and (box.stacks as Array).any(func(s) -> bool: return s.id == "walts_note"), box.kind_id if box != null else "no box there")
	var s = rad.radio(); s["dur"] = 0.02; rad.tune(98.5); at(12, 9.0)
	for i in 1200: await process_frame; if not rad.playing(): break
	check("the battery runs out", not rad.playing() and rad._station == ""); p.inv.add("battery", 1); rad.fresh_battery(); check("and is replaced", float(s.dur) == 100.0 and p.inv.count("battery") >= 0)
	print("- the car's")
	var veh = game.modules.sys_vehicles; var car = null; s["on"] = false; await wait(3)
	for x in veh.cars: if not x.wreck() and (car == null or x.pos.distance_to(p.pos) < car.pos.distance_to(p.pos)): car = x
	car.parts.charge = 0.8; if not car.parts.has("battery"): car.parts.q["battery"] = 80.0
	p.pos = car.pos + Vector3(2.0, 0, 0); veh.enter(car); await wait(5); check("sitting in it", veh.driving == car); at(6, 12.0); rad.car_dial(car, 1); await secs(2.0)
	check("the wheel turns it on", rad.playing() and rad.the_one() == car.radio and v.speaking() == 1, car.radio)
	rad.car_dial(car, 1); await secs(1.0); check("and on to the next station", absf(float(car.radio.freq) - 98.5) < 0.1 or absf(float(car.radio.freq) - 91.3) < 0.1, car.radio.freq)
	for i in 4: if car.radio.on: rad.car_dial(car, 1)
	await wait(4); check("and off past the last", not car.radio.on and not rad.playing()); car.parts.charge = 0.0; rad.car_dial(car, 1); check("a dead battery keeps it dark", not car.radio.on); car.parts.charge = 0.6; veh.leave()
	print("- people")
	var town = game.modules.sys_town; var P = load("res://scripts/people.gd"); var ppl = town.people; at(5, 12.0); town.attack_t = 0.0
	for r in ppl.list: r.hidden = true
	var men := {}
	for n in ["Sam", "Marcus", "Elena", "Priya", "Tom", "Ruth", "Owen", "June", "Jack", "Rosa", "Grace"]: men[v.voice_of({"first": n, "last": "Reed", "age": 30, "look": {"sex": P.sex_of(n)}})] = true
	check("eleven people do not sound like one", men.size() >= 4, men.keys())
	var rng := RandomNumberGenerator.new(); rng.seed = 4
	var A = P.make(rng, [], 5); var B = P.make(rng, [A.first], 5); A.first = "Marcus"; B.first = "Tom"; A.traits = []; B.traits = []
	var q: Vector3 = p.pos + Basis(Vector3.UP, p.yaw) * Vector3(-0.8, 0, -3.0); var a = ppl.spawn(q, true, A); var b = ppl.spawn(q + Vector3(1.5, 0, 0), true, B)
	a.fixed = true; b.fixed = true; a.chat = {"with": b.id, "t": 9.0, "lead": true}; b.chat = {"with": a.id, "t": 9.0, "lead": false}; a.greet_t = 999.0; b.greet_t = 999.0
	var said := []; var last := {a: "", b: ""}; var both := 0; var moved := 0.0; var spoke := 0
	for i in 60 * 45:
		await process_frame
		for r in [a, b]:
			if r.say_t > 0.0 and r.say != last[r]: last[r] = r.say; said.append([r.p.first, r.say])
		if v.speaking() > 0: spoke += 1
		if v.speaking() > 1: both += 1
		moved = maxf(moved, game.zombies.bodies.get_body(a.body).mouth)
		if a.chat.is_empty(): break
	for l in said: print("        ", l[0], ": ", l[1])
	check("a conversation goes to and fro", said.size() >= 4 and said[0][0] != said[1][0] and said[1][0] != said[2][0])
	var t: Array = P.Talk.TALKS.filter(func(x) -> bool: return said.size() > 1 and x[1] == said[0][1])
	check("and each answers the other", not t.is_empty() and said.size() == t[0].size() - 1, "%d lines" % said.size())
	check("nobody talks over anybody", both == 0, both); check("it is heard", spoke > 100, "%d frames" % spoke); check("the lips move", moved > 0.5, moved)
	check("and close again", game.zombies.bodies.get_body(a.body).mouth == 0.0)
	a.chat_cd = 999.0; b.chat_cd = 999.0
	p.stats.guts = 1.0; check("they notice the state of you", ppl._remark(a) == "you_reek"); p.stats.guts = 0.0; p.bloody = 1.0; check("and blood on you", ppl._remark(a) == "you_bloody"); p.bloody = 0.0
	ppl.say(a, P.lines("fight")[0], 2.0); await wait(3); var pl = null
	for e in v._on: if e.r == a: pl = e
	check("a voice comes from the mouth", pl != null and pl.p.global_position.distance_to(a.pos + Vector3(0, 1.58, 0)) < 0.3)
	if pl != null: pl.blocked = true; v._loud(pl); check("through a wall it is a murmur", pl.p.bus == "Muffled")
	var lost := []; var L = JSON.parse_string(FileAccess.get_file_as_string("res://assets/voice/index.json"))
	for k in P.SAY.keys() + P.Talk.SAY.keys():
		for x in P.lines(k): if k != "radio_town" and not (x in L.lines): lost.append(x)
	for x in P.Talk.TALKS: for i in range(1, x.size()): if not (x[i] in L.lines): lost.append(x[i])
	check("every line people can say has been given to the voices", lost.is_empty(), lost.slice(0, 4))
	var gaps := {}
	for k in L.at: gaps[k] = L.at[k].filter(func(e) -> bool: return e.is_empty()).size()
	print("        not recorded yet: ", gaps)
	print("%d ok, %d bad" % [ok, bad]); quit(1 if bad > 0 else 0)
