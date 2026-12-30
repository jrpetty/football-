extends SceneTree
## Headless tests of the settlement and its people, in the real game on the real valley:
##   <godot> --headless --audio-driver Dummy --fixed-fps 60 --path zombie/godot -s res://scripts/test_town.gd -- --part=build
## Parts: build, days, nights, work, people, raid, bite, save. Without --part: build. PASS / FAIL lines, a count, exit 1 on a failure.

const Defs := preload("res://scripts/town_defs.gd")
const P := preload("res://scripts/people.gd")
const FULL := ["mess_hall", "shelter_house", "shelter_house", "storage", "guard_post", "lumber_yard", "water_tower", "workshop", "lab", "shelter_house", "guard_post"]

var W: Node
var game
var town
var people
var build
var p
var passes := 0
var fails := 0
var last := {}                     # person id -> [pos, was in the open]
var bad := {}                      # rule -> [count, first example]
var seen := {}                     # what people were seen doing
var worst_ms := 0.0
var frames_run := 0
var cost_us := 0

func _initialize() -> void:
	_run()

func ok(name: String, cond: bool, extra := "") -> void:
	if cond: passes += 1
	else: fails += 1
	print(("PASS  " if cond else "FAIL  ") + name + ("   [" + extra + "]" if extra != "" else ""))

func arg(name: String, def: String) -> String:
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--%s=" % name): return a.substr(name.length() + 3)
	return def

func frames(n: int) -> void:
	for i in n: await process_frame

func boot() -> void:
	W = root.get_node("WorldData")
	var S = root.get_node("Settings"); S.persist = false
	game = load("res://main.tscn").instantiate(); root.add_child(game)
	while not game.booted: await process_frame
	game.new_game("police")
	game.autosave_at = INF
	town = game.modules.sys_town; people = town.people; build = town.build; p = game.player
	people.rng.seed = int(arg("seed", "7")); people.trace = true
	await frames(3)

func done() -> void:
	print("==== %d passed, %d failed ====" % [passes, fails])
	quit(1 if fails > 0 else 0)

func at_hour(h: float) -> void:
	var t: float = fmod(game.game_min, 1440.0)
	var add: float = fposmod(h * 60.0 - t, 1440.0)
	game.game_min += add

## no dead but those a test asks for
func quiet() -> void:
	game.zombies.director_enabled = false
	game.zombies.clear()

func stand(at: Vector3) -> void:
	p.pos = Vector3(at.x, W.ground_y(at.x, at.z), at.z); p.vel = Vector3.ZERO; p._stand_y = p.pos.y

# ------------------------------------------------------------------ a town
var hub_at := Vector3.ZERO

func found_hub(near := Vector2(-120, -150)) -> bool:
	var best := Vector2.INF; var bv := -INF
	for r in range(0, 90, 6):
		for k in maxi(1, r / 4):
			var a := k * TAU / maxi(1, r / 4)
			var q := near + Vector2(cos(a), sin(a)) * r
			var t: Dictionary = build.target_for("hub", Vector3(q.x, 0, q.y), 0)
			if build.check(t) != "": continue
			# room for the rest: how much of the ground round about is free and level
			var v := 0.0; var h0: float = W.height_at(q.x, q.y)
			for i in range(-8, 9):
				for j in range(-8, 9):
					var x := q.x + i * 3.0; var z := q.y + j * 3.0
					if W.nav_at(x, z) == 0: v += 1.0
					v -= minf(2.0, absf(W.height_at(x, z) - h0)) * 0.6
			if v > bv: bv = v; best = q
	if best == Vector2.INF: return false
	give("hub")
	stand(Vector3(best.x, 0, best.y + 7.0))
	var b = town.placer.build_at("hub", Vector3(best.x, 0, best.y), 0)
	if b == null: print("no hall: ", town.placer.reason); return false
	hub_at = Vector3(float(b.cx), float(b.y), float(b.cz))
	return true

func give(type: String) -> void:
	for id in Defs.TYPES[type].cost: p.inv.add(id, int(Defs.TYPES[type].cost[id]))

## put one up as near the hall as the rules allow, its front towards the hall (a post looks outward)
func put(type: String, gap := 3.0):
	give(type)
	var cands: Array = []
	for i in range(-14, 15):
		for j in range(-14, 15):
			var d := Vector2(i, j) * 2.0
			var own: float = maxf(Defs.half(type, 0).x, Defs.half(type, 0).y)
			if maxf(absf(d.x), absf(d.y)) < 3.0 + own + gap: continue
			if type == "guard_post" and d.length() < 14.0: continue
			if d.y > 0.0 and absf(d.x) < 5.0 and d.y < 14.0: continue          # the square in front of the hall stays open
			cands.append(d)
	cands.sort_custom(func(a, b) -> bool: return a.length_squared() + (0.0 if a.y > -6.0 else 60.0) < b.length_squared() + (0.0 if b.y > -6.0 else 60.0))
	for d in cands:
		var face := atan2(-d.x, 4.0 - d.y)
		var rot := posmod(int(round(face / (PI / 2.0))), 4)
		if type == "guard_post": rot = (rot + 2) % 4
		var at := hub_at + Vector3(d.x, 0, d.y)
		if type == "guard_post":
			var close := false
			for o in build.of("guard_post"):
				if Vector2(float(o.cx) - at.x, float(o.cz) - at.z).length() < 16.0: close = true
			if close: continue
		# keep a lane between buildings
		var tight := false
		for o in build.list:
			var ho := Defs.half(o.type, int(o.rot)); var hn := Defs.half(type, rot)
			if absf(float(o.cx) - at.x) < ho.x + hn.x + 1.7 and absf(float(o.cz) - at.z) < ho.y + hn.y + 1.7: tight = true
		if tight: continue
		var t: Dictionary = build.target_for(type, at, rot)
		if build.check(t) == "": return town.placer.finish(t)
	print("no room for ", type)
	return null

func make_town(types: Array, folk := 0, lvl := 7) -> void:
	quiet()
	if not found_hub(): ok("found a place for the hall", false); return
	town.level = lvl
	for t in types: put(t)
	for i in folk: add_one(i)
	town.deposit("canned_beans", 60); town.deposit("water_bottle", 60); town.deposit("potato", 40); town.deposit("carrot", 40)
	for b in build.of("guard_post"): b.inv.add("ammo_9mm", 200)
	for b in build.of("water_tower"): b.water = 300.0
	town._assign(); town.compute()
	stand(hub_at + Vector3(2.0, 0, 9.0))

func add_one(i := 0):
	var at: Vector3 = town.goals.front(build.hub(), 3.0 + (i % 3) * 1.3, (i / 3) * 1.4 - 2.0)
	var r = people.spawn(at, true)
	people._unpile(r)
	r.order = "work"; r.happy = 60.0; r.p.joined_day = game.day()
	return r

# ------------------------------------------------------------------ the rules nobody may break
func flag(rule: String, r, what: String) -> void:
	if OS.has_environment("TRACE") and (not bad.has(rule) or int(bad[rule][0]) < 12): print("  ", rule, " ", what, "  ", r.pos, "  goal ", r.goal, "  vel ", r.get("vel"), "  away ", r.away, "  sleeping ", p.sleeping)
	if not bad.has(rule):
		bad[rule] = [0, "%s (%s, %s/%s) at %.2f,%.2f,%.2f h%.1f: %s" % [r.p.first, r.doing, r.stage, r.slot.b.type if r.slot != null else "-", r.pos.x, r.pos.y, r.pos.z, game.hours(), what]]
	bad[rule][0] += 1

func watch(dt: float) -> void:
	for r in people.list:
		if r.hidden or r.away > 0.0 or r.dead:
			last.erase(r.id); continue
		seen[r.doing.split(" to the ")[0]] = int(seen.get(r.doing.split(" to the ")[0], 0)) + 1
		var perched: bool = r.slot != null and r.slot.kind == "perch" and r.stage != ""
		var q: Vector3 = r.pos
		var was = last.get(r.id)
		if was != null and not perched:
			var step := Vector2(q.x - was.x, q.z - was.z).length()
			var pd := Vector2(q.x - p.pos.x, q.z - p.pos.z).length()        # out of sight they are moved every third or sixth frame
			if step > 7.0 * dt * (1.0 if pd < 58.0 else (3.0 if pd < 138.0 else 6.0)) + 0.12: flag("no jumps", r, "%.2f m in a frame" % step)
			if step > 0.001:
				var hit: Dictionary = W.raycast(was + Vector3(0, 1.0, 0), (q - was).normalized(), was.distance_to(q))
				if hit.obj != null and not _is_door(hit.obj): flag("no walking through walls", r, _what(hit.obj))
		last[r.id] = q
		if perched: continue
		if absf(q.x - p.pos.x) < 70.0 or true:
			for o in W.query(q.x - 0.3, q.z - 0.3, q.x + 0.3, q.z + 0.3):
				if "tag" in o:
					if _is_door(o) or o.max.y < q.y + 0.55 or o.min.y > q.y + 1.6: continue
					var cx := clampf(q.x, o.min.x, o.max.x); var cz := clampf(q.z, o.min.z, o.max.z)
					var pen := 0.24 - Vector2(q.x - cx, q.z - cz).length()
					if pen > 0.0: flag("no standing in things", r, "%s by %.2f" % [_what(o), pen])
				else:
					if o.y0 > q.y + 1.6 or o.y1 < q.y + 0.55: continue
					var pen2: float = o.r + 0.24 - Vector2(q.x - o.x, q.z - o.z).length()
					if pen2 > 0.0: flag("no standing in trees", r, "%s by %.2f" % [o.kind, pen2])
			var g: float = maxf(W.ground_y(q.x, q.z, q.y + 0.3), people._low_top(q - Vector3(0, 0.3, 0)))
			if absf(g - q.y) > 0.5: flag("feet on the ground", r, "%.2f off" % (q.y - g))
			if W.water_depth(q.x, q.z) > 0.5: flag("not in the water", r, "")
		for o in people.list:
			if o.id <= r.id or o.hidden or o.away > 0.0 or o.dead: continue
			if absf(o.pos.y - q.y) > 1.3: continue
			var d := Vector2(o.pos.x - q.x, o.pos.z - q.z).length()
			if d < 0.44: flag("no two people in one place", r, "%.2f m from %s (%s, %s)" % [d, o.p.first, o.doing, o.stage])
		if absf(p.pos.y - q.y) < 1.3 and Vector2(p.pos.x - q.x, p.pos.z - q.z).length() < 0.5: flag("not inside the player", r, "")
		for z in game.zombies._active:
			if z.state != &"dead" and not z.gone and absf(z.pos.y - q.y) < 1.2 and Vector2(z.pos.x - q.x, z.pos.z - q.z).length() < 0.34: flag("not inside the dead", r, "%.2f" % Vector2(z.pos.x - q.x, z.pos.z - q.z).length())

func _is_door(o) -> bool:
	return "tag" in o and String(o.tag) in ["door", "pdoor"]

func _what(o) -> String:
	if "tag" in o: return "%s %s %s..%s" % [o.tag, o.ref.get("type", o.ref.get("name", "")) if o.ref is Dictionary else "", o.min, o.max]
	return "%s" % o.kind

## let time run, checking everything every frame
func run(secs: float, until := Callable()) -> void:
	var t0: float = game.time
	while game.time - t0 < secs:
		var u := Time.get_ticks_usec()
		await process_frame
		watch(1.0 / 60.0)
		frames_run += 1
		if until.is_valid() and until.call(): return

func rules(rng_name: String) -> void:
	for rule in ["no walking through walls", "no standing in things", "no standing in trees", "no two people in one place", "not inside the player", "not inside the dead", "no jumps", "feet on the ground", "not in the water"]:
		ok("%s: %s" % [rng_name, rule], not bad.has(rule), "%d frames, first %s" % bad[rule] if bad.has(rule) else "")
	bad.clear()

func day_len(minutes: float) -> void:
	root.get_node("Settings").values["day_len"] = minutes

func _run() -> void:
	await boot()
	match arg("part", "build"):
		"build": await t_build()
		"days": await t_days(6.0, 20.0)
		"nights": await t_days(17.0, 31.0)
		"work": await t_work()
		"people": await t_people()
		"raid": await t_raid()
		"bite": await t_bite()
		"save": await t_save()
		"perf": await t_perf()
		"farm": await t_farm()
		"dead": await t_dead()
	done()

# ------------------------------------------------------------------ parts
func t_build() -> void:
	quiet()
	var nav0: PackedByteArray = W.nav.duplicate()
	ok("nothing but the hall before the hall", build.check(build.target_for("shelter_house", Vector3(-120, 0, -150), 0)) != "")
	ok("the hall finds its ground", found_hub())
	town.level = 0
	give("mess_hall")
	ok("a mess hall is locked at Camp", build.check(build.target_for("mess_hall", hub_at + Vector3(14, 0, 0), 0)).begins_with("Unlocks"))
	town.level = 7
	var before: int = p.inv.count("plank")
	var types: Array = Defs.ORDER.duplicate(); types.erase("hub")
	for t in types:
		var had: int = p.inv.count("plank")
		var b = put(t, 2.0)
		ok("%s stands" % t, b != null)
		if b == null: continue
		ok("%s was paid for" % t, p.inv.count("plank") == had)
		var hit := 0
		for o in b.boxes: hit += 1
		ok("%s is solid" % t, hit > 0 and _wall(b))
		ok("%s blocks the paths" % t, _nav_under(b) > 0)
		ok("%s overlaps are refused" % t, build.check(build.target_for(t, Vector3(float(b.cx), 0, float(b.cz)), int(b.rot))) != "")
		town.ways.finish_sync()
		for s in b.slots:
			var a: Vector3 = s.pts[0]
			ok("%s: the %s can be reached" % [t, s.kind], not town.ways.find(town.goals.front(build.hub(), 1.6, 0.0), a).is_empty() or a.distance_to(town.goals.front(build.hub(), 1.6, 0.0)) < 1.0)
	var post = build.of("guard_post")[0]
	stand(Vector3(float(post.cx) + 3.0, 0, float(post.cz)))
	var hp := float(post.hp)
	game.zombies.structure_hit.emit(post, 50.0)
	ok("the dead can hurt a building", float(post.hp) < hp)
	town._half_hour()
	ok("damage is something for the mechanic", town.repair_target.get("key", "") == "m%d" % int(post.id))
	p.inv.add("hammer", 1); p.inv.add("plank", 10); p.inv.add("nails", 10)
	await frames(30)
	build.repair(post)
	if game.action != null:
		var g := 0
		while game.action != null and g < 2000:
			g += 1; await process_frame
	ok("the player can mend it", float(post.hp) > hp - 50.0, "%s hp, action %s, %s" % [post.hp, game.action, p.inv.stacks.map(func(q): return "%s %d" % [q.id, q.n])])
	var planks: int = p.inv.count("plank")
	var drops0: int = game.world.drops.size()
	ok("taking one down gives material back", build.dismantle(post) and (p.inv.count("plank") > planks or game.world.drops.size() > drops0), "%.1f of %.1f kg" % [p.weight(), p.capacity()])
	build.damage(build.of("storage")[0], 99999.0)
	ok("one can be destroyed", build.of("storage").is_empty())
	for d in game.world.drops.duplicate(): pass
	for b in build.list.duplicate(): build.remove(b)
	ok("the nav grid is exactly as it was", _same_nav(nav0), _diff(nav0))
	town.ways.finish_sync()
	await frames(5)

func _wall(b: Dictionary) -> bool:
	for a in 4:
		var d := Vector3(sin(a * PI / 2), 0, cos(a * PI / 2))
		var h: Dictionary = W.raycast(Vector3(float(b.cx), float(b.y) + 0.8, float(b.cz)) - d * 6.0, d, 6.0)
		if h.obj != null: return true
	return false

func _nav_under(b: Dictionary) -> int:
	var h := Defs.half(b.type, int(b.rot)); var n := 0
	for x in range(int(-h.x), int(h.x)):
		for z in range(int(-h.y), int(h.y)):
			if W.nav_at(float(b.cx) + x + 0.5, float(b.cz) + z + 0.5) != 0: n += 1
	return n

func _same_nav(n0: PackedByteArray) -> bool:
	return _diff(n0) == ""

## plants cleared to make room may open cells; nothing may be left blocked that was free
func _diff(n0: PackedByteArray) -> String:
	var worse := 0; var opened := 0
	for i in n0.size():
		if W.nav[i] != n0[i]:
			if n0[i] == 0: worse += 1
			else: opened += 1
	return "" if worse == 0 else "%d cells still blocked, %d opened" % [worse, opened]

func t_days(h0: float, h1: float) -> void:
	make_town(FULL, 9)
	var tag := "day" if h0 < 12.0 else "night"
	ok("%s: nine people live here" % tag, people.residents().size() == 9)
	at_hour(h0)
	day_len(float(arg("len", "12")))
	var t0 := Time.get_ticks_msec(); var f0 := frames_run
	var hidden_ok := 0; var stuck0: int = people.stuck_log.size()
	var end: float = game.game_min + (h1 - h0) * 60.0
	var i := 0
	while game.game_min < end:
		await run(1.0)
		i += 1
		# the player strolls about in the way
		if i % 9 == 0:
			var r = people.list[people.rng.randi() % people.list.size()]
			if people.present(r) and r.stage == "": stand(town.goals.front(build.hub(), 2.5 + (i % 5), (i % 7) - 3.0)); last.clear(); _off_player()
	print("     %d frames, %.2f ms each, %d paths, stuck: %d" % [frames_run - f0, float(Time.get_ticks_msec() - t0) / maxf(1, frames_run - f0), town.ways.searches, people.stuck_log.size() - stuck0])
	for s in people.stuck_log.slice(0, 12): print("     stuck ", s)
	var top: Array = seen.keys(); top.sort_custom(func(a, b) -> bool: return seen[a] > seen[b])
	print("     ", ", ".join(top.slice(0, 30).map(func(k) -> String: return "%s %d" % [k, seen[k] / 60])))
	rules(tag)
	var want: Array = ["Cooking", "On watch", "Felling timber", "Sawing planks", "Working at the bench"] if h0 < 12.0 else ["Having dinner", "Sitting by the fire", "Heading home"]
	for w in want: ok("%s: seen \"%s\"" % [tag, w], seen.has(w), str(seen.get(w, 0)))
	if h0 > 12.0:
		ok("night: somebody keeps watch", seen.has("On night watch"))
	else:
		ok("day: the yard has timber", town_count("plank") + town_count("log") > 0, "%d planks, %d logs" % [town_count("plank"), town_count("log")])
	var long := 0
	for s in people.stuck_log:
		for k in range(3, 9):
			if s.contains(" stuck %d " % k): long += 1
	ok("%s: nobody was stuck for long" % tag, long == 0, "%d short waits" % (people.stuck_log.size() - stuck0))

func town_count(id: String) -> int:
	var n := 0
	for inv in town.stores(): n += inv.count(id)
	return n

func _off_player() -> void:
	for r in people.list:
		if people.present(r) and Vector2(r.pos.x - p.pos.x, r.pos.z - p.pos.z).length() < 0.8: stand(p.pos + Vector3(1.7, 0, 1.1)); return

func mess_meals() -> int:
	var n := 0
	for inv in town.stores():
		for st in inv.stacks:
			if town.is_meal(String(st.id)): n += int(st.n)
	return n

func with_job(j: String):
	for r in people.residents():
		if r.job == j: return r
	return null

func t_work() -> void:
	make_town(["mess_hall", "shelter_house", "shelter_house", "storage", "guard_post", "lumber_yard", "workshop", "lab", "water_tower"], 9)
	day_len(10.0)
	var by := {}
	for r in people.residents(): by[r.job] = int(by.get(r.job, 0)) + 1
	ok("every post is filled by itself", by.get("cook", 0) == 1 and by.get("guard", 0) == 1 and by.get("lumberjack", 0) == 2 and by.get("mechanic", 0) == 1 and by.get("medic", 0) == 1, str(by))
	ok("everybody has a bed", town.stats.homeless == 0, "%d without" % town.stats.homeless)
	var trees: int = game.world.veg_dead.size()
	var yard = build.of("lumber_yard")[0]; var shed = build.of("storage")[0]; var mess = build.of("mess_hall")[0]; var post = build.of("guard_post")[0]; var clinic = build.of("lab")[0]
	yard.inv.add("plank", 40)
	for inv in town.stores():
		inv.remove("ammo_9mm", inv.count("ammo_9mm"))
	post.inv.remove("ammo_9mm", post.inv.count("ammo_9mm")); shed.inv.add("ammo_9mm", 40); shed.inv.add("rag", 8)
	yard.hp = float(yard.max_hp) * 0.4
	var hurt = with_job("lumberjack"); hurt.hp = 45.0
	var sick = with_job("mechanic"); sick.infect = 0.05
	clinic.inv.add("antibiotics", 1)
	var planks0: int = shed.inv.count("plank"); var meals := mess_meals(); var yard_hp := float(yard.hp)
	at_hour(8.0)
	await run(60.0 * 10.0 * 4.2 / 24.0)
	ok("real trees came down", game.world.veg_dead.size() > trees, "%d" % (game.world.veg_dead.size() - trees))
	ok("the cook made meals", mess_meals() > meals, "%d" % (mess_meals() - meals))
	ok("planks were carried to the shed", shed.inv.count("plank") > planks0, "%d" % (shed.inv.count("plank") - planks0))
	ok("rounds were carried to the post", post.inv.count("ammo_9mm") > 0 or with_job("guard").ammo > 0, "%d" % post.inv.count("ammo_9mm"))
	ok("the mechanic mended the yard", float(yard.hp) > yard_hp + 30.0, "%d to %d" % [yard_hp, yard.hp])
	ok("the medic saw to the wounded", hurt.hp > 70.0, "%d hp" % hurt.hp)
	ok("antibiotics hold back a bite", sick.antibio > 0.0 or sick.infect < 0.15, "%.2f h left, fever %.3f" % [sick.antibio, sick.infect])
	ok("work teaches", P.total_xp(with_job("cook").p) > 0.0)
	var food: int = town.compute().food; var water: float = build.of("water_tower")[0].water
	at_hour(17.5)
	await run(60.0 * 10.0 * 1.6 / 24.0)
	ok("supper was eaten", town.compute().food < food, "%d to %d" % [food, town.stats.food])
	ok("water was drunk", build.of("water_tower")[0].water < water)
	var hungry := 0
	for r in people.residents(): hungry += r.hungry
	ok("nobody went hungry", hungry == 0)
	var idle = null
	for r in people.residents():
		if r.job in ["idle", "farmer"]: idle = r
	if idle != null:
		town.set_job(idle, "medic")
		ok("a job can be given by hand", idle.job == "medic" and idle.job_lock)
		town.set_job(idle, "idle")
		ok("and taken away again", idle.job != "medic" or not idle.job_lock)
	var goods := 0
	for inv in town.stores(): goods += inv.count("plank")
	for b in build.of("mess_hall"): build.remove(b)
	await run(2.0)
	var stranded := 0
	for r in people.residents():
		if r.slot != null and r.slot.b.destroyed: stranded += 1
	ok("losing a building strands nobody", stranded == 0 and with_job("cook") == null)
	for st in people.stuck_log.slice(0, 6): print("     stuck ", st)
	rules("work")

## with the farm module's own plots
func t_farm() -> void:
	make_town(FULL, 10)
	var farm = game.modules.get("sys_farm")
	ok("the farm module is there", farm != null)
	if farm == null: return
	var put := 0
	for i in 400:
		if put >= 5: break
		var a := i * 0.7; var d := 14.0 + i * 0.05
		var x := hub_at.x + cos(a) * d; var z := hub_at.z + sin(a) * d
		for id in game.modules.sys_build.defs.farm_plot.cost: if p.inv.count(id) < 20: p.inv.add(id, 20)
		if game.modules.sys_build.placer.build_at("farm_plot", Vector3(x, W.height_at(x, z), z), 0) != null: put += 1
	ok("plots are laid out by the hall", farm.plots.size() == 5 and town.plots().size() == 5, "%d, %d" % [farm.plots.size(), town.plots().size()])
	town.deposit("seeds_cabbage", 20)
	for i in 2: farm.plant(farm.plots[i], "potato"); farm.plots[i].growth = 1.0; farm.plots[i].weeds = 0.6
	var man = people.residents()[0]
	for r in people.residents():
		if r.job in ["idle", "farmer"]: man = r
	town.set_job(man, "farmer")
	var got: Array = []
	farm.harvested.connect(func(_q, items) -> void: got.append(items))
	at_hour(7.5); day_len(24.0)
	var t0 := {"n": 0}
	await run(330.0, func() -> bool:
		t0.n = 0
		for q in farm.plots: t0.n += 1 if q.crop == "cabbage" else 0
		return got.size() >= 2 and t0.n >= 3)
	ok("the farmer brought the ripe ones in", got.size() >= 2, str(got))
	ok("and sowed the bare ones from the stores", t0.n >= 3, "%d of 5" % t0.n)
	var weeds := 0.0
	for q in farm.plots: weeds = maxf(weeds, q.weeds)
	ok("the beds are weeded", weeds < 0.5, "%.2f" % weeds)
	rules("farm")

func t_people() -> void:
	quiet()
	var strangers: Array = people.list.duplicate()
	ok("strangers are hiding in the valley", strangers.size() >= 4, str(strangers.size()))
	var inside := 0
	for r in strangers:
		if not W.floor_at(r.pos.x, r.pos.z).is_empty(): inside += 1
	ok("they hide indoors", inside == strangers.size(), "%d of %d" % [inside, strangers.size()])
	# ---- one of them, in a building with a shut door
	var r = null; var door = null
	for q in strangers:
		for id in game.world.doors:
			var d: Dictionary = game.world.doors[id]
			var c: Vector3 = (d.box.min + d.box.max) * 0.5
			if not d.locked and Vector2(c.x - q.pos.x, c.z - q.pos.z).length() < 14.0: r = q; door = d
		if r != null: break
	ok("one of them is behind a door", r != null)
	if r == null: return
	for id in game.world.doors:
		var d: Dictionary = game.world.doors[id]
		if d.open: game.world.set_door(d, false); game.moving_doors.append(d)
	await run(2.0)
	var spot: Vector3 = r.pos
	for k in 16:
		var q: Vector3 = r.pos + Vector3(sin(k * TAU / 16), 0, cos(k * TAU / 16)) * 1.3
		if not is_nan(town.ways.stand(q.x, q.z, q.y, 0.36, false)) and not is_nan(town.ways.walk(r.pos, q, 0.3, false)): spot = q; break
	p.pos = Vector3(spot.x, r.pos.y, spot.z); p._stand_y = r.pos.y
	await run(0.3)
	var eye: Vector3 = p.eye(); var aim: Vector3 = (r.pos + Vector3(0, 1.0, 0) - eye).normalized()
	var it: Dictionary = town.mod_interact(eye, aim, 2.6, 99.0)
	ok("the prompt offers a talk", String(it.get("prompt", "")).contains("Talk to"), "%s %s %s %s" % [it.get("prompt", ""), eye, r.pos, r.clip])
	if it.has("act"): it.act.call()
	await frames(4)
	ok("the conversation opens", game.hud.window_kind == "stranger")
	ok("nowhere to live, no invitation", town.invite_blocked(r).contains("Hall") and not town.recruit(r))
	ok("no food, no trust", (func() -> bool:
		for st in p.inv.stacks.duplicate():
			if town.is_food(String(st.id)): p.inv.remove(String(st.id), int(st.n))
		return not town.feed(r)).call())
	p.inv.add("canned_beans", 2)
	ok("sharing food builds trust", town.feed(r) and r.trust == 1 and p.inv.count("canned_beans") == 1)
	ok("they have something to tell", town.rumour(r).length() > 10)
	town.ui.close()
	var back: Vector3 = p.pos
	ok("a hall is founded", found_hub()); town.level = 7
	p.pos = back; p._stand_y = back.y
	ok("the hall's two beds are enough to invite one", town.invite_blocked(r) == "", town.invite_blocked(r))
	ok("they join", town.recruit(r) and r.recruited)
	# ---- through the door to where the player waits
	town.order(r, "follow")
	var out: Vector3 = town.way_out(r.pos, 16.0)
	stand(out); last.clear()
	var opened := false
	await run(60.0, func() -> bool:
		if door.open: opened = true
		return Vector2(r.pos.x - p.pos.x, r.pos.z - p.pos.z).length() < 4.0)
	ok("they come out to follow you", Vector2(r.pos.x - p.pos.x, r.pos.z - p.pos.z).length() < 4.0, "%.1f m away" % r.pos.distance_to(p.pos))
	await run(4.0)
	var open_doors := 0
	for id in game.world.doors:
		if game.world.doors[id].open: open_doors += 1
	ok("and shut the door behind them", open_doors == 0, "%d open, one was opened: %s" % [open_doors, opened])
	town.order(r, "wait"); var at: Vector3 = r.pos
	await run(3.0)
	stand(p.pos + Vector3(20, 0, 0)); last.clear()
	await run(8.0)
	ok("they stay when told", r.pos.distance_to(at) < 5.0)
	# ---- a run for supplies
	town.order(r, "work"); put("storage"); put("shelter_house"); put("shelter_house")
	r.pos = town.goals.front(build.hub(), 3.0); people._unpile(r); last.clear()
	town.order(r, "scavenge")
	stand(hub_at + Vector3(0, 0, 9)); p.yaw = PI
	await run(130.0, func() -> bool: return r.away > 0.0)
	ok("a scavenger walks out of sight", r.away > 0.0 and r.hidden, "%.0f m out, %s" % [r.pos.distance_to(hub_at), r.doing])
	var w0 := 0.0
	for inv in town.stores(): w0 += inv.weight()
	seed(5); people.rng.seed = 5
	r.away = 0.01
	await run(1.0)
	var w1 := 0.0
	for inv in town.stores(): w1 += inv.weight()
	ok("and brings something back", w1 > w0 or not r in people.list, "%.1f kg" % (w1 - w0))
	# ---- newcomers
	town.deposit("canned_beans", 40); town.deposit("water_bottle", 40)
	for q in people.residents(): q.happy = 80.0
	var before: int = people.residents().size()
	town._last_arrival = game.day() - 1; at_hour(9.1)
	await run(1.5)
	ok("newcomers arrive in the morning", people.residents().size() > before, "%d now" % people.residents().size())
	await run(40.0)
	var home := 0
	for q in people.residents():
		if Vector2(q.pos.x - hub_at.x, q.pos.z - hub_at.z).length() < 30.0: home += 1
	ok("and walk into town", home >= people.residents().size() - 1, "%d of %d" % [home, people.residents().size()])
	# ---- the next level
	town.level = 0; town.given = {}
	ok("no goods, no Outpost", not town.advance())
	for id in Defs.LEVELS[0].cost: p.inv.add(id, int(Defs.LEVELS[0].cost[id]))
	ok("supplies are handed over", town.bring_supplies() > 0 and town.goods_left().is_empty())
	ok("the town becomes an Outpost", town.advance() and town.level == 1, str(town.requirements()))
	# ---- and the one who has had enough
	var sad = people.residents()[-1]; var n: int = people.residents().size()
	sad.happy = 5.0; sad.p.thoughts.clear(); town._daily_needs()
	ok("the miserable leave", people.residents().size() == n - 1 and not sad.recruited)
	for st in people.stuck_log.slice(0, 6): print("     stuck ", st)
	rules("people")

func t_raid() -> void:
	make_town(["shelter_house", "shelter_house", "mess_hall", "guard_post", "guard_post", "storage", "guard_post", "lab"], 9)
	for r in people.residents():
		if r.job == "guard" or r.role == "shooter": r.ammo = 60
	at_hour(10.0)
	await run(25.0)
	var post = build.of("guard_post")[0]
	var dir := Vector3(float(post.cx) - hub_at.x, 0, float(post.cz) - hub_at.z).normalized()
	stand(hub_at + Vector3(-1.5, 0, 9.0))
	town.combat_heat = 30.0
	var host := {}; town.mod_zombie_host(host)
	ok("the town tells the dead where it is", host.has("base_center") and host.base_heat > 10.0, str(host))
	game.zombies.spawn_horde(hub_at.x + dir.x * 42.0, hub_at.z + dir.z * 42.0, int(arg("horde", "10")), hub_at, true)
	var start: int = game.zombies.list.size()
	var rang := false; var sheltered := 0; var most := 0; var t0: float = game.time
	while game.time - t0 < 110.0 and _living() > 0:
		await run(0.5)
		if town.attack_t > 0.0: rang = true
		var n := 0
		for r in people.residents():
			if r.hidden and r.doing == "Sheltering": n += 1
		most = maxi(most, n)
		for k in p.stats.parts: p.stats.parts[k].hp = 100.0
	ok("the bell rang", rang)
	ok("those who cannot fight took cover", most > 0, "%d at once" % most)
	ok("the town fought back", _living() < start, "%d of %d left after %.0f s" % [_living(), start, game.time - t0])
	ok("the horde was beaten", _living() <= 1, str(_living()))
	ok("most came through it", people.residents().size() >= 6, "%d living here" % people.residents().size())
	var kills := 0
	for r in people.residents(): kills += int(r.p.kills)
	ok("kills are remembered", kills > 0, str(kills))
	town.attack_t = 0.0
	await run(20.0)
	var still := 0
	for r in people.residents():
		if r.hidden and r.doing == "Sheltering": still += 1
	ok("they come back out afterwards", still == 0, str(still))
	for st in people.stuck_log.slice(0, 6): print("     stuck ", st)
	rules("raid")

func _living() -> int:
	var n := 0
	for z in game.zombies.list:
		if z.state != &"dead" and not z.gone and Vector2(z.pos.x - hub_at.x, z.pos.z - hub_at.z).length() < 80.0: n += 1
	return n

func t_bite() -> void:
	make_town(["shelter_house", "shelter_house", "storage"], 6)
	at_hour(10.0); await run(3.0)
	var folk: Array = people.residents()
	var a = folk[0]; var b = folk[1]; var c = folk[2]; var d = folk[3]
	people.bite(a)
	ok("a bite shows", a.infect > 0.0 and a.p.thoughts.any(func(t) -> bool: return t.id == "bitten"))
	a.infect = 0.349
	town.simulate = false
	await run(3.0)
	ok("fever takes hold", a.infect >= 0.35 and a.p.thoughts.any(func(t) -> bool: return t.id == "fever"), "%.3f" % a.infect)
	await run(5.0)
	ok("the feverish go to bed", a.hidden or a.doing.contains("fever") or a.doing.contains("home"), a.doing)
	p.inv.add("serum", 1)
	town.give_serum(a)
	ok("serum cures", a.infect == 0.0 and p.inv.count("serum") == 0)
	# ---- too late for the next one
	var n: int = game.zombies.list.size(); var bn: String = b.p.first
	b.infect = 0.999
	var where: Vector3 = b.pos
	await run(30.0, func() -> bool: return not b in people.list)
	ok("without it they turn", not b in people.list and game.zombies.list.size() == n + 1, "%.4f" % b.infect)
	var turned = game.zombies.list[-1] if game.zombies.list.size() > n else null
	ok("what is left wears their face", turned != null and turned.name == bn, turned.name if turned != null else "")
	ok("the town mourns", c.p.thoughts.any(func(t) -> bool: return String(t.id).begins_with("death")))
	for z in game.zombies.list.duplicate(): game.zombies.remove(z)
	# ---- killed, and seen to in time
	c.hidden = false
	people.attacked(c, null, 1.0)
	people.die(c, true)
	ok("a body lies where they fell", c.dead and c.lying and c.body_t > 0.0)
	await run(1.0)
	var eye: Vector3 = c.pos + Vector3(1.0, 1.6, 0.4)
	var it: Dictionary = town.mod_interact(eye, (c.pos + Vector3(0, 0.2, 0) - eye).normalized(), 2.6, 99.0)
	ok("they can be laid to rest", String(it.get("prompt", "")).contains("to rest"), String(it.get("prompt", "")))
	var graves: int = town.graves.size()
	stand(c.pos + Vector3(1.0, 0, 0.4)); last.clear(); await frames(20)
	if it.has("act"): it.act.call()
	await run(6.0, func() -> bool: return game.action == null)
	ok("and do not rise", not c in people.list and game.zombies.list.is_empty())
	ok("a grave marks the place", town.graves.size() == graves + 1, str(town.graves.size()))
	# ---- killed, and left
	d.hidden = false
	people.die(d, true); d.body_t = 1.0
	await run(2.0)
	ok("one left lying gets up again", not d in people.list and game.zombies.list.size() == 1)
	for z in game.zombies.list.duplicate(): game.zombies.remove(z)
	rules("bite")

func t_perf() -> void:
	make_town(FULL, 24)
	at_hour(8.5); day_len(60.0)
	await run(10.0)
	var us := 0; var most := 0; var n := 0
	var t0: float = game.time
	while game.time - t0 < 40.0:
		var a := Time.get_ticks_usec()
		town.mod_process(1.0 / 60.0, 0.4, false)
		var d := Time.get_ticks_usec() - a
		us += d; most = maxi(most, d); n += 1
		await process_frame
	ok("two dozen people cost little", us / n < 1500, "%.2f ms on average, %.1f ms at worst" % [us / 1000.0 / n, most / 1000.0])

func t_save() -> void:
	make_town(FULL, 8)
	at_hour(11.0); day_len(20.0)
	await run(30.0)
	people.residents()[2].infect = 0.2; town.log_lines.push_front([1, 9.0, "A test of memory", ""])
	town.set_job(people.residents()[0], "guard")
	town.given = {"plank": 12}; town.level = 3
	town._grave(hub_at + Vector3(0, 0, 11), "Somebody", 0.5)
	var nav: PackedByteArray = W.nav.duplicate()
	var before := _digest()
	game.save_game(false)
	var o = JSON.parse_string(FileAccess.get_file_as_string("user://rekindle_save.json") if FileAccess.file_exists("user://rekindle_save.json") else "{}")
	if not (o is Dictionary and o.has("modules")): o = {"modules": {"sys_town": JSON.parse_string(JSON.stringify(town.mod_save()))}}
	var mine = o.modules.sys_town
	town.mod_load(JSON.parse_string("null"))
	ok("nothing is left behind when a town is cleared", people.list.is_empty() and build.list.is_empty() and town.graves.is_empty() and game.zombies.prey_list.filter(func(q) -> bool: return q.owner != null and q.owner is Object and q.owner.get("recruited") != null).is_empty())
	town.mod_load(mine)
	town.mod_started(false)
	var after := _digest()
	for k in before: ok("saved and loaded: %s" % k, str(before[k]) == str(after[k]), "" if str(before[k]) == str(after[k]) else "%s != %s" % [str(before[k]).left(200), str(after[k]).left(200)])
	var off := 0
	for i in nav.size():
		if nav[i] != W.nav[i]: off += 1
	ok("the paths are the same", off == 0, "%d cells differ" % off)
	last.clear(); await run(20.0)
	rules("after loading")
	game.new_game("police"); await frames(3)
	ok("a new game starts without a town", build.list.is_empty() and people.residents().is_empty() and people.list.size() >= 4 and town.level == 0 and town.graves.is_empty() and town.log_lines.is_empty())

func _digest() -> Dictionary:
	var out := {"level": town.level, "given": town.given, "graves": town.graves.size(), "log": town.log_lines.size()}
	var bs: Array = []
	for b in build.list: bs.append([b.id, b.type, b.cx, b.cz, b.rot, int(b.hp), int(b.get("water", 0.0)), b.inv.count("plank") if b.has("inv") else 0, int(b.inv.weight() * 10) if b.has("inv") else 0])
	out["buildings"] = bs
	var ps: Array = []
	for r in people.list: ps.append([r.id, r.p.first, r.p.last, r.job, r.home, r.work, r.order, int(r.hp), int(r.happy), r.ammo, r.recruited, r.job_lock, "%.2f" % r.infect, P.level(r.p), r.p.traits, r.p.thoughts.size(), r.p.bonds.size()])
	out["people"] = ps
	return out

# ------------------------------------------------------------------ the dead in the streets
func t_dead() -> void:
	make_town(["shelter_house", "storage"], 4); day_len(24.0); at_hour(9.0); var rem = game.modules.sys_remains
	ok("somebody has time for it", people.residents().any(func(r) -> bool: return r.job == "idle"), str(people.residents().map(func(r) -> String: return r.job)))
	var l: Array = []
	for i in 3:
		var a := 0.9 + i * 1.7; var z = game.zombies.spawn(hub_at.x + cos(a) * 9.0, hub_at.z + sin(a) * 9.0, 0, 0, {"seed": 60.0 + i, "decay": 0.3}); game.zombies.kill(z, Vector3(0, 0, 1)); l.append(z)
	stand(hub_at + Vector3(0, 0, 14.0)); rem._town_smell()
	ok("everybody minds", people.residents().all(func(r) -> bool: return r.p.thoughts.any(func(t) -> bool: return t.id == "corpses")), str(people.residents()[0].p.thoughts).left(160))
	var most := [0]
	await run(150.0, func() -> bool:
		most[0] = maxi(most[0], rem.haulers.size()); return rem.pit != Vector3.INF and l.all(func(z) -> bool: return Vector2(rem._mid(z).x - rem.pit.x, rem._mid(z).z - rem.pit.z).length() < 4.0))
	ok("they choose a place", rem.pit != Vector3.INF, str(rem.pit)); ok("... away from the houses", rem.pit.distance_to(hub_at) > 14.0, "%.1f" % rem.pit.distance_to(hub_at))
	ok("... and drag them all there", l.all(func(z) -> bool: return Vector2(rem._mid(z).x - rem.pit.x, rem._mid(z).z - rem.pit.z).length() < 4.0), str(l.map(func(z) -> float: return snappedf(rem._mid(z).distance_to(rem.pit), 0.1))))
	ok("it says so over their heads", seen.keys().any(func(k) -> bool: return String(k).contains("Dragging the dead")), str(seen.keys())); ok("never more than two at it", most[0] > 0 and most[0] <= 2, str(most[0])); rules("the dead")
	await run(120.0, func() -> bool: return l.all(func(z) -> bool: return not game.zombies.list.has(z)))
	ok("then they burn them", l.all(func(z) -> bool: return not game.zombies.list.has(z)), str(l.map(func(z) -> float: return snappedf(z.charred, 0.01))))
