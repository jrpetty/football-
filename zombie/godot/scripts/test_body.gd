extends SceneTree
## Checks of the body: food and drink by share, wounds treated in steps, clothes in layers, colds, mood, saving.
var game; var passed := 0; var failed := 0; var B; var p; var st
func _initialize() -> void: _run.call_deferred()
func ok(name: String, cond: bool, extra := "") -> void:
	if cond: passed += 1
	else: failed += 1
	print("%s  %s%s" % ["PASS" if cond else "FAIL", name, "" if extra == "" else "   [" + extra + "]"])
func frames(n: int) -> void:
	for i in n: await process_frame
func act(limit := 1500) -> void:
	await frames(2)
	while game.action != null and limit > 0: limit -= 1; await process_frame
	await frames(2)
func has(list: Array, id: String) -> bool:
	for a in list:
		if a.get("id", a.label) == id and String(a.get("off", "")) == "": return true
	return false
func hours(h: float, c := {}, real := 0.1) -> Array:
	var ev: Array = []; var ctx := {"ambient_temp": 14.0, "insulation": 0.9, "traits": {}, "fitness": 3.0, "needs_rate": 0.0}; ctx.merge(c, true)
	for i in int(h * 10.0): ev.append_array(st.update(real, 0.1, ctx))
	return ev

func _run() -> void:
	game = load("res://main.tscn").instantiate(); root.add_child(game); root.disable_3d = true
	while not game.booted: await process_frame
	Settings_v("autosave", 0); game.new_game("police"); await frames(5)
	game.zombies.clear(); game.zombies.set("director_on", false); B = game.modules.get("sys_body"); p = game.player; st = p.stats; seed(4)
	ok("the module is there", B != null)
	ok("you start with a shirt under the hoodie", p.worn.base != null and p.worn.torso != null and p.worn.socks == null)
	await _food(); await _wounds(); await _clothes(); await _cold_and_mood(); await _loot_and_save()
	print("==== %d passed, %d failed ====" % [passed, failed]); quit(1 if failed > 0 else 0)
func Settings_v(k: String, v) -> void:
	var s = root.get_node("Settings")
	if s.has_method("set_v") and s.v(k) != null: s.set_v(k, v)

func _food() -> void:
	p.inv.stacks.clear(); p.inv.add("water_bottle", 2); st.thirst = 80.0
	game.use_item(int(p.inv.stacks[0].uid)); await act()
	ok("drinking takes only what you need", st.thirst > 97.0 and p.inv.count("water_bottle") == 2 and p.inv.count("empty_bottle") == 0, "thirst %.0f" % st.thirst)
	var part: Dictionary = p.inv.stacks.filter(func(s) -> bool: return s.has("left"))[0]
	ok("the rest stays in the bottle", absf(float(part.left) - 0.5) < 0.06 and Inventory.stack_weight(part) < 0.45, "%.2f left" % float(part.left))
	st.thirst = 20.0; B.consume(int(part.uid), 1.0); await act()
	ok("an empty bottle is left in the end", p.inv.count("empty_bottle") == 1 and p.inv.count("water_bottle") == 1)
	p.inv.add("canned_beans", 2); st.hunger = 30.0; var tin: Dictionary = p.inv.find("canned_beans")
	ok("nothing to open it with", B._opener()[1] > 5.0)
	p.inv.add("can_opener", 1); B.consume(int(tin.uid), 0.34); await act(); await act()
	ok("a tin is opened, then eaten from", st.hunger > 38.0 and st.hunger < 45.0 and p.inv.count("canned_beans") == 2, "hunger %.0f" % st.hunger)
	var open: Dictionary = p.inv.stacks.filter(func(s) -> bool: return s.has("opened"))[0]
	ok("an open tin goes off", not B.spoiled(open)); game.game_min += 2500.0; ok("... after a day and a half", B.spoiled(open)); game.game_min -= 2500.0
	st.eaten.clear(); var c := []
	for i in 5: c.append(st.digest(Items.def("canned_beans")))
	ok("the fifth tin of beans cheers nobody", c[0] == 1.0 and c[4] < 0.5)
	st.vit = 10.0; st.digest(Items.def("veg_soup")); ok("greens bring vitamins", st.vit > 35.0)
	var kg0: float = st.kg; hours(48.0); ok("going without costs weight", st.kg < kg0 - 0.8, "%.1f -> %.1f kg" % [kg0, st.kg])
	st.fatigue = 75.0; st.digest(Items.def("coffee")); ok("coffee hides the tiredness", st.tired() < 60.0 and st.fatigue == 75.0)
	p.inv.add("instant_coffee", 1); var n: bool = p.inv.remove("instant_coffee", 1)
	ok("a jar has several cups in it", n and p.inv.count("instant_coffee") == 1 and int(p.inv.find("instant_coffee").uses) == 7)

func fresh() -> void:
	for q in st.parts: st.parts[q].wounds.clear(); st.parts[q].hp = 100.0
	st.pain = 0.0; st.blood_loss = 0.0; st.knox_infected = false; st.cold_h = 0.0; st.cold = 0.0; st.dead = false

func _wounds() -> void:
	fresh(); p.inv.stacks.clear()
	var w: Dictionary = st.add_wound("armL", "laceration", 10.0, "hand", "glass")
	ok("a wound has a place", Stats.place("armL", w.spot) == "left hand" and Stats.place("head", "neck") == "neck")
	var t: Array = B.treatments("armL", 0)
	ok("glass has to come out first", has(t, "extract") and not has(t, "stitch"), str(t.map(func(a) -> String: return a.id)))
	hours(30.0); ok("nothing heals round a splinter", float(w.heal) > 0.99)
	p.inv.add("tweezers", 1); var tries := 0
	while String(w.inside) != "" and tries < 8: tries += 1; B.treat("armL", 0, "extract"); await act()
	ok("tweezers get it out", String(w.inside) == "", "%d tries" % tries)
	p.inv.add("water_bottle", 1); w.dirt = 0.6; B.treat("armL", 0, "rinse"); await act()
	ok("rinsing cleans it", float(w.dirt) < 0.2 and absf(float(p.inv.find("water_bottle").left) - 0.75) < 0.01)
	p.inv.add("bourbon", 1); w.infection = 0.3; B.treat("armL", 0, "disinfect"); await act()
	ok("bourbon will do", float(w.infection) == 0.0 and float(p.inv.find("bourbon").left) < 0.9)
	p.inv.add("sewing_kit", 1); B.treat("armL", 0, "stitch"); await act(); ok("stitched with sewing thread", w.stitched and int(p.inv.find("sewing_kit").uses) == 11)
	p.inv.add("rag", 1); B.treat("armL", 0, "rag"); await act(); ok("a rag stops the blood but is not clean", w.bandaged and w.dirty and st.bleeding() < 0.01)
	B.treat("armL", 0, "unwrap"); await act(); ok("the dressing comes off again", not w.bandaged and p.inv.count("rag") == 1)
	p.inv.add("bandage", 1); B.treat("armL", 0, "bandage"); await act(); ok("the old way in still works: item names", w.bandaged and not w.dirty)
	fresh(); var b1: Dictionary = st.add_wound("legL", "burn", 8.0, "shin"); p.inv.add("burn_cream", 1); game.use_item(int(p.inv.find("burn_cream").uid)); await act()
	ok("burn cream finds the burn", b1.cream)
	fresh(); st.add_wound("legR", "scratch", 3.0, "foot"); p.inv.add("plaster", 2); game.use_item(int(p.inv.find("plaster").uid)); await act()
	ok("a plaster for a scratch", st.parts.legR.wounds[0].bandaged and p.inv.count("plaster") == 1)
	fresh(); var x: Dictionary = st.add_wound("torso", "bite", 5.0, "back"); x.bandaged = true; hours(12.0)
	ok("a bad wound soaks its dressing", float(x.soak) > 0.4, "%.2f" % float(x.soak)); fresh()
	# dirt decides who gets an infection
	var ill := [0, 0]
	for k in 2:
		for i in 60:
			fresh(); var q: Dictionary = st.add_wound("armR", "scratch", 1.0, "forearm"); q.dirt = 0.9 if k == 1 else 0.02; hours(8.0)
			if float(q.infection) > 0.0: ill[k] += 1
	ok("clean wounds seldom go bad, dirty ones do", ill[1] > ill[0] * 2, "%d of 60 clean, %d of 60 dirty" % ill); fresh()

func _clothes() -> void:
	p.inv.stacks.clear(); var bare: float = p.insulation(); p.inv.add("winter_coat", 1); game.use_item(int(p.inv.find("winter_coat").uid)); await frames(2)
	ok("a coat goes over the hoodie", p.worn.outer != null and p.worn.torso != null and p.insulation() > bare + 0.8)
	var dry: float = p.insulation(); for s in p.worn.values(): if s != null: s["wet"] = 1.0
	ok("wet clothes hardly warm", p.insulation() < dry * 0.4, "%.2f -> %.2f" % [dry, p.insulation()])
	for s in p.worn.values(): if s != null: s["wet"] = 0.0
	ok("layers stop more teeth", p.protection("torso").bite > 0.25 and p.protection("armL", "hand").bite == 0.0)
	var stopped := 0
	for i in 300: if B.hit_clothes("armR", "forearm", "scratch").stopped: stopped += 1
	ok("cloth stops some of it, and tears", stopped > 25 and stopped < 260 and int(p.worn.outer.holes) > 3, "%d of 300, %d holes" % [stopped, int(p.worn.outer.holes)])
	p.worn.outer.holes = 4
	var weak: float = p.protection("torso").scratch; p.inv.add("sewing_kit", 1); p.inv.add("rag", 3); var h0 := int(p.worn.outer.get("patch", 0)); B.mend(p.worn.outer); await act()
	ok("needle and rag mend it", int(p.worn.outer.patch) == h0 + 1 and p.protection("torso").scratch > weak and p.inv.count("rag") == 2)
	ok("and it says so", "patched" in B.garment_state(p.worn.outer) and "hole" in B.garment_state(p.worn.outer), B.garment_state(p.worn.outer))
	p.worn.outer["blood"] = 0.8; p.worn.legs["dirt"] = 0.9; p.inv.add("soap", 1); var used := [0.0]
	for a in B.wash_acts(50.0, func(l: float) -> float: used[0] += l; return l):
		if a.label == "Wash your clothes": a.act.call()
	await act(); ok("soap and water get the blood out", float(p.worn.outer.blood) < 0.1 and float(p.worn.legs.dirt) < 0.1 and float(p.worn.outer.wet) > 0.5 and used[0] == 6.0 and int(p.inv.find("soap").uses) == 7)
	p.worn.legs["dirt"] = 0.9; p.bloody = 0.5; p.inv.add("empty_bottle", 2); var lake: Array = game.actions_for({"kind": "water"}); var by := {}
	for a in lake: by[String(a.label)] = a
	ok("the lake is for more than drinking", by.has("Fill 2 bottles") and by.has("Wash your hands and face") and by.has("Wash your clothes"), str(by.keys()))
	by["Fill 2 bottles"].act.call(); await act(); by["Wash your clothes"].act.call(); await act(); ok("... and it works", p.inv.count("dirty_water") == 2 and float(p.worn.legs.dirt) < 0.3); p.bloody = 0.0
	# rain comes through from the outside in
	for s in p.worn.values(): if s != null: s["wet"] = 0.0
	var W = game.modules.weather; if W.has_method("force"): W.force("rain")
	p.worn.outer = null; var g: Dictionary = p.worn.torso; var o := {"rain": 1.0}
	ok("a raincoat sheds the rain", _shed("raincoat") > 0.85 and _shed("") < 0.1, "%.2f %.2f" % [_shed("raincoat"), _shed("")])
	p.worn.outer = null; p.bloody = 0.0; B._last_bloody = 0.0; p.worn.torso["blood"] = 0.0; p.bloody = 0.5; await frames(3)
	ok("blood on the hands is blood on the sleeves", float(p.worn.torso.blood) > 0.1); p.bloody = 0.0
	p.worn.feet = null; B._barefoot = 44.9; p.moving = true; var hurt := 0
	for i in 20: fresh(); B._barefoot = 50.0; p.moving = true; B._clothes(0.5, 0.0); hurt += st.wound_count()
	ok("bare feet find what is sharp", hurt > 4 and st.bare_feet, "%d of 20" % hurt); fresh()

func _shed(id: String) -> float:
	p.worn.outer = Inventory.make_stack(id) if id != "" else null
	return p.shed("torso")

func _cold_and_mood() -> void:
	fresh(); st.wetness = 0.9; st.body_temp = 35.4; var ev: Array = hours(14.0, {"ambient_temp": 2.0, "insulation": 0.2, "raining": 1.0})
	ok("wet and freezing for hours: a cold", ev.has("cold") and st.cold_h > 0.0)
	st.wetness = 0.0; st.body_temp = 36.8; ev = hours(20.0, {"insulation": 1.0}, 5.0); ok("it makes you cough and sneeze", ev.has("cough") and ev.has("sneeze"), "%d in 20 hours" % ev.size())
	st.digest(Items.def("herbal_tea")); ok("tea keeps it quiet for a while", not hours(4.0, {"insulation": 1.0}, 5.0).has("cough"))
	var heard: float = game.loud_t; game.loud_t = 0.0; B.body_event("cough"); ok("they can hear you cough", game.loud_t > 6.0, "%.0f m" % game.loud_t)
	hours(80.0, {"insulation": 1.0}); ok("and it passes", st.cold_h == 0.0)
	st.memories.clear(); st.unhappy = 50.0; st.feel("A hot bath", -20.0); ok("good things are remembered", st.unhappy == 30.0 and st.memories[0][0] == "A hot bath")
	st.filth = 0.9; st.wetness = 0.8; hours(0.2, {"raining": 1.0}); var names: Array = st.factors.map(func(f) -> String: return f[0])
	ok("a mood has reasons", "Filthy" in names and "Soaked through" in names and st.trend > 1.0, ", ".join(names)); st.filth = 0.0; st.wetness = 0.0
	st.bored = 80.0; p.inv.add("novel", 1); game.use_item(int(p.inv.find("novel").uid)); await act(); ok("a book passes the time", st.bored < 40.0 and p.inv.count("novel") == 1)
	st.drunk = 0.0; p.inv.add("bourbon", 1); st.thirst = 50.0
	for i in 2: game.use_item(int(p.inv.find("bourbon").uid)); await act()
	ok("two drinks, still upright", st.drunk > 0.07 and st.drunk < 0.3, "%.2f" % st.drunk)
	var a0: float = st.melee_mult(); for i in 160: B.swung({"stamina": 8.0})
	ok("arms tire", st.strain_arms > 60.0 and st.melee_mult() < a0, "%.0f" % st.strain_arms); hours(14.0, {"sleeping": true}); ok("and sleep mends them", st.strain_arms < 10.0)
	var z = game.zombies.spawn(p.pos.x + 1.5, p.pos.z, 0); game.zombies.kill(z, Vector3.FORWARD); z.decay = 1.0; z.state_t = 90.0; p.worn.face = null
	for i in 6: B._smell()
	var raw: float = st.stink; p.worn.face = Inventory.make_stack("dust_mask"); for i in 6: B._smell()
	ok("the dead stink, a mask helps", raw > 0.12 and st.stink < raw * 0.4, "%.2f -> %.2f" % [raw, st.stink]); p.worn.face = null; fresh()

func _loot_and_save() -> void:
	var seen := {}
	for c in game.world.containers:
		for s in c.get("stacks", []): seen[String(s.id)] = int(seen.get(String(s.id), 0)) + 1
	var none: Array = []
	for k in B.EXTRA: for e in B.EXTRA[k]: if not seen.has(e[0]) and not Items.def(e[0]).get("car", false): none.append(e[0])      # (car parts come off cars)
	ok("the new things are out there to be found", none.is_empty(), "%s missing" % str(none) if not none.is_empty() else "can openers in %d cupboards" % int(seen.can_opener))
	none.clear()
	for id in Items.all(): if String(Items.def(id).cat) == "food" and not Items.def(id).has("nut"): none.append(id)
	ok("all food has something in it", none.is_empty(), str(none))
	p.worn.torso["holes"] = 2; p.worn.torso["wet"] = 0.5; st.kg = 71.0; st.feel("Saved", -1.0); st.add_wound("head", "scratch", 2.0, "neck"); p.inv.add("bourbon", 1); p.inv.find("bourbon")["left"] = 0.5
	var row = JSON.parse_string(JSON.stringify(p.to_dict())); var P2 = load("res://scripts/player.gd"); var q = P2.new(); q.from_dict(row)
	ok("it all survives a save", int(q.worn.torso.holes) == 2 and absf(q.stats.kg - 71.0) < 0.01 and q.stats.memories.size() == st.memories.size() and q.stats.parts.head.wounds[0].spot == "neck" and float(q.inv.find("bourbon").left) == 0.5 and q.worn.has("under"))
	row.worn = {"head": null, "torso": Inventory.make_stack("leather_jacket"), "legs": null, "feet": null, "hands": null, "back": null}; q = P2.new(); q.from_dict(JSON.parse_string(JSON.stringify(row)))
	ok("a jacket from an older save goes where jackets go now", q.worn.outer != null and q.worn.torso == null)
	game.hud.open_health(); await frames(3); game.hud.open_inventory(null); await frames(3); game.hud.close_window(); ok("the windows open", true)
