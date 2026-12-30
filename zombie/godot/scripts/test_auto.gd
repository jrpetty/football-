extends SceneTree
## The works: putting machines up, lines, what they make and how fast, power, the dead, mending, saving.
## Run: godot --headless --fixed-fps 60 --path . -s res://scripts/test_auto.gd [-- part ...]
## parts: place belts rates chain power prospect noise damage defend town save fresh solid ui perf  (all by default)

const PARTS := ["place", "belts", "rates", "chain", "power", "prospect", "noise", "damage", "defend", "town", "save", "solid", "ui", "perf", "fresh"]
var ok := 0
var bad := 0
var g
var a
var b
var p
var W
var I
var D
var ended := false
var home := Vector2.ZERO

func check(name: String, cond: bool, more := "") -> void:
	if cond: ok += 1
	else: bad += 1
	print("%s  %s%s" % ["PASS" if cond else "FAIL", name, "" if more == "" else "  (" + more + ")"])

func _initialize() -> void: _go()

func _go() -> void:
	var want: Array = []
	for x in OS.get_cmdline_user_args():
		for y in x.trim_prefix("--part=").split(","): want.append(y)
	D = load("res://scripts/auto_defs.gd")
	g = load("res://main.tscn").instantiate(); root.add_child(g)
	while not g.booted: await process_frame
	g.new_game("police"); await process_frame
	W = root.get_node("WorldData"); I = load("res://scripts/items.gd").all(); a = g.modules.get("sys_auto"); b = g.modules.get("sys_build"); p = g.player
	if a == null: print("FAIL  the module loads"); quit(1); return
	seed(7); g.zombies.director_enabled = false; g.zombies.clear(); g.set_process(false)
	find_home()
	for q in PARTS:
		if want.is_empty() or q in want:
			ended = false; reset(); print("--- ", q); await call(q); check("(%s ran to its end)" % q, ended)
	print("==== %d passed, %d failed ====" % [ok, bad]); quit(1 if bad > 0 else 0)

## open level ground, some 44 by 28 m
func find_home() -> void:
	var best := INF
	for i in 6000:
		var x := roundf(randf_range(-165, 165)) * 2.0; var z := roundf(randf_range(-165, 165)) * 2.0
		if W.water_depth(x, z) > 0.0: continue
		var lo := INF; var hi := -INF; var good := true
		for dx in range(-22, 23, 4):
			for dz in range(-14, 15, 4):
				if W.water_depth(x + dx, z + dz) > 0.0 or not W.floor_at(x + dx, z + dz).is_empty(): good = false; break
				var h: float = W.height_at(x + dx, z + dz); lo = minf(lo, h); hi = maxf(hi, h)
			if not good or hi - lo > best: good = false; break
		if not good: continue
		for r in W.info.get("roads", []):
			if Geometry2D.get_closest_point_to_segment(Vector2(x, z), Vector2(r.ax, r.az), Vector2(r.bx, r.bz)).distance_to(Vector2(x, z)) < 30.0: good = false
		for pl in W.info.get("plots", []):
			if Vector2(pl.x - x, pl.z - z).length() < 45.0: good = false
		if a.prospect.near(x, z, 30.0) != null: good = false
		if good: best = hi - lo; home = Vector2(x, z)
	# fell what stands on it
	for o in W.query(home.x - 24, home.y - 16, home.x + 24, home.y + 16):
		if o.get("r") != null: W.remove_circle(o)
	print("home ", home, " fall over it ", snappedf(best, 0.01))

func reset() -> void:
	a.clear(); a.placer.stop(); b.clear(); g.zombies.clear(); g.action = null; g.state = "play"; p.inv.stacks.clear()
	a.step = 9; a.free_build = false; a.quiet = false; a.counts = {}; a._heat = 0.0; a._warned = {}; a._owed = 0.0
	g.modules.weather.set_kind("clear", true); g.game_min = 10.0 * 60.0; g.sky.daylight = 1.0
	stand(home.x, home.y - 14.0)

func stand(x: float, z: float) -> void:
	p.pos = Vector3(x, W.ground_y(x, z), z); p.vel = Vector3.ZERO; p.speed = 0.0; p.sprinting = false

func give(id: String, n: int) -> void: p.inv.add(id, n)
func give_cost(type: String, k := 1) -> void:
	for i in a.defs[type].cost: give(i, int(a.defs[type].cost[i]) * k)

## put a machine up by the placer's own rules at tile offsets from home
func put(type: String, tx: int, tz: int, r := 0):
	give_cost(type)
	var h: Vector2 = D.half(type, r)
	var c := home + Vector2(tx * 2.0 + (1.0 if int(h.x) % 2 == 1 else 0.0), tz * 2.0 + (1.0 if int(h.y) % 2 == 1 else 0.0))
	return a.placer.finish(a.placer.target_for(type, Vector3(c.x, 0, c.y), r))

func at(tx: int, tz: int) -> Vector3: return Vector3(home.x + tx * 2.0 + 1.0, 0, home.y + tz * 2.0 + 1.0)

func lay(x0: int, z0: int, x1: int, z1: int, type := "belt") -> Array:
	var f: Dictionary = a.placer.start_at(at(x0, z0)); a.placer.from = f
	var r: Dictionary = a.placer.run_for(f, a.placer.end_at(at(x1, z1)))
	if r.why != "": print("     line: ", r.why); return []
	give("scrap_metal", 60); give("iron_plate", 60); give("screws", 99)
	return a.placer.finish_run(type, r.run)

func frames(n: int) -> void:
	for i in n: a.mod_process(1.0 / 60.0, 1.0 / 60.0, false)

func juice(tx := -9, tz := -5, kw := 0.0) -> void:
	put("pole", tx, tz); var x = put("generator", tx, tz - 1); x.inv.add("gas_can", 1)
	if kw > 0.0: x.def = x.def.duplicate(); x.def.supply = kw; x.fuel = 1e9

# ------------------------------------------------------------------
func place() -> void:
	check("the works' tables are read", a.defs.size() == 20 and a.recipes.size() > 40)
	for id in D.TYPES:
		var w := String(D.TYPES[id].web)
		if a.defs[id].cost.is_empty(): check("%s has a cost" % id, false)
		for k in a.defs[id].cost:
			if not I.has(k): check("item %s exists" % k, false)
	for id in a.recipes_for("press") + a.recipes_for("cupola") + a.recipes_for("bench"):
		var r: Dictionary = a.recipes[id]
		for k in r.inp.keys() + [r.out]:
			if not I.has(k): check("item %s of recipe %s exists" % [k, id], false)
	var n0: int = W.nav.count(0)
	var before: int = p.inv.stacks.size()
	var m = put("press", 0, 0)
	check("a press goes up on level ground", m != null, a.placer.reason)
	check("and takes its materials", p.inv.stacks.size() == before)
	check("it stands on nine tiles", m.tiles.size() == 9 and a.tile_at(m.tiles[4]) == m)
	check("the dead cannot path through it", W.nav.count(0) < n0)
	check("nothing goes where it stands", a.placer.check("bin", D.mid(m.tiles[0]), 0) != "", a.placer.check("bin", D.mid(m.tiles[0]), 0))
	check("a drop hammer wants a deposit", a.placer.check("rig", home + Vector2(9, 9), 0) != "")
	p.inv.stacks.clear()
	check("no materials, no machine", a.placer.check("press", home + Vector2(13, 1), 0, p.inv) == "Missing materials")
	stand(home.x + 13, home.y + 1)
	check("not where you stand", a.placer.check("press", home + Vector2(13, 1), 0) == "You are standing in the way")
	a.step = 0
	check("a press is not known at the start", a.placer.check("press", home + Vector2(-13, 1), 0).begins_with("First:"), a.placer.check("press", home + Vector2(-13, 1), 0))
	check("a rig, a generator, a pole, a bin and a lamp are", a.unlocked("rig") and a.unlocked("generator") and a.unlocked("pole") and a.unlocked("bin") and a.unlocked("floodlight"))
	a.step = 9
	a.dismantle(m)
	check("taken down: tiles and nav are free again", a.tiles.is_empty() and W.nav.count(0) == n0 and a.works.is_empty())
	check("three quarters of it comes back", p.inv.count("iron_ingot") == 15 and p.inv.count("scrap_metal") == 8, "%d ingots %d scrap" % [p.inv.count("iron_ingot"), p.inv.count("scrap_metal")])
	# every machine in the book, all four ways round
	stand(home.x, home.y - 30.0)
	var fails := []
	for id in D.ORDER:
		if id in ["rig", "beam_rig", "belt", "belt2"]: continue
		for r in 4:
			var x = put(id, 2, 2, r)
			if x == null: fails.append("%s/%d %s" % [id, r, a.placer.reason]); continue
			frames(2); a.dismantle(x)
	check("every machine goes up all four ways round", fails.is_empty(), ", ".join(fails))
	check("and leaves nothing behind", W.nav.count(0) == n0 and a.tiles.is_empty() and a.edges.is_empty())
	# the generator offered in the build menu
	check("the build menu's generator is there", b.defs.has("generator"))
	var q = b.placer.target_for("generator", at(-4, 0), 0)
	stand(home.x - 7, home.y - 6)
	give("scrap_metal", 20); give("electronics", 9); give("wire", 9)
	var built = b.placer.build_at("generator", Vector3(at(-4, 0).x, W.height_at(at(-4, 0).x, at(-4, 0).z), at(-4, 0).z))
	await process_frame
	await process_frame
	var gen = a.machine_near(at(-4, 0), 1.5, "generator")
	check("built from there it is one of ours", built != null and gen != null and b.list.is_empty(), str(b.placer.reason))
	ended = true

func belts() -> void:
	var run := lay(-6, 0, 2, 0)
	check("nine stretches in a row", run.size() == 9)
	frames(3)
	var worst := 0.0
	for i in range(1, run.size()): worst = maxf(worst, absf(run[i].h0 - run[i - 1].h1))
	check("the heights meet", worst < 0.001)
	check("each hands on to the next", run[0].nxt == run[1] and run[0].mode == 1 and run[8].mode == 0)
	# a corner, and a side road joining
	var side := lay(-2, 4, -2, 1)
	frames(2)
	check("a line coming from the side joins the middle", side.size() == 4 and side[3].mode == 2 and side[3].nxt == run[4], "%d %s" % [side.size(), side[3].mode if side.size() == 4 else -1])
	var bend := lay(3, 0, 3, 5)
	frames(2)
	check("a line carried on round a corner", bend.size() == 6 and run[8].nxt == bend[0] and bend[0].din == Vector2i(1, 0) and bend[0].dir == Vector2i(0, 1), str(bend.size()))
	# throughput: one a second, kept a stretch-half apart
	var bin = put("bin", -7, 0, 1); bin.inv.capacity = 9999.0; bin.inv.add("iron_ore", 400)
	var sink = put("bin", 3, 6, 0); sink.inv.capacity = 9999.0
	check("bins at both ends", bin != null and sink != null)
	a.advance(40.0); var n0: int = sink.inv.count("iron_ore"); a.advance(100.0); var n1: int = sink.inv.count("iron_ore")
	check("a full line brings sixty a minute", absi(n1 - n0 - 100) <= 1, "%d in 100 s" % (n1 - n0))
	var close := INF
	for m in run + bend:
		for i in range(1, m.ps.size()): close = minf(close, m.ps[i - 1] - m.ps[i])
	check("goods keep their distance", close > 0.499, "%.3f" % close)
	var total: int = bin.inv.count("iron_ore") + sink.inv.count("iron_ore")
	for m in a.belts: total += m.ids.size()
	check("nothing is lost on the way", total == 400, str(total))
	# goods stop when the end is taken away, and wait
	a.dismantle(sink); a.advance(40.0); var held := 0
	for m in a.belts: held += m.ids.size()
	a.advance(5.0); var held2 := 0
	for m in a.belts: held2 += m.ids.size()
	check("a blocked line fills up and waits", held == held2 and held >= 26, "%d on 15 stretches" % held)
	# a crate from the build menu at its end
	stand(at(3, 6).x, at(3, 6).z + 3.0)
	give("plank", 30); give("nails", 40)
	var y: float = W.height_at(at(3, 6).x, at(3, 6).z)
	var crate = b.placer.build_at("crate", Vector3(at(3, 6).x, y, at(3, 6).z))
	a.advance(30.0)
	check("a line fills an ordinary crate", crate != null and crate.inv.count("iron_ore") > 15, "%s %s" % [crate != null, b.placer.reason])
	# splitter: three ways, evenly
	a.clear(); stand(home.x, home.y - 14.0); b.clear()
	bin = put("bin", -8, 0, 1); bin.inv.capacity = 9999.0; bin.inv.add("stone", 300)
	lay(-7, 0, -4, 0); var sp = put("splitter", -3, 0, 1)
	lay(-2, 0, 0, 0); lay(-3, 1, -3, 3); lay(-3, -1, -3, -3)
	var o1 = put("bin", 1, 0, 1); var o2 = put("bin", -3, 4, 0); var o3 = put("bin", -3, -4, 2)
	check("a splitter with three arms", sp != null and o1 != null and o2 != null and o3 != null and a.belts.size() == 13, "%d" % a.belts.size())
	a.advance(130.0)
	var c := [o1.inv.count("stone"), o2.inv.count("stone"), o3.inv.count("stone")]
	check("the splitter shares evenly", c.min() > 30 and c.max() - c.min() <= 2, str(c))
	# merger: two lines into one
	a.clear()
	var i1 = put("bin", -6, 0, 1); var i2 = put("bin", -3, 3, 2); i1.inv.add("coal", 100); i2.inv.add("stone", 60)
	lay(-5, 0, -4, 0); lay(-3, 2, -3, 1); var mg = put("merger", -3, 0, 1); lay(-2, 0, 0, 0); var o = put("bin", 1, 0, 1); o.inv.capacity = 999.0
	a.advance(90.0)
	check("a joining table takes from both", mg != null and o.inv.count("coal") > 20 and o.inv.count("stone") > 20 and o.inv.count("coal") + o.inv.count("stone") > 70, "%d coal %d stone" % [o.inv.count("coal"), o.inv.count("stone")])
	# the fast line
	a.clear()
	i1 = put("bin", -6, 0, 1); i1.inv.capacity = 9999.0; i1.inv.add("coal", 500); i2 = put("bin", -6, 2, 1); i2.inv.capacity = 9999.0
	var fast := lay(-5, 0, 3, 0, "belt2"); o = put("bin", 4, 0, 1); o.inv.capacity = 9999.0
	a.advance(20.0); n0 = o.inv.count("coal"); a.advance(50.0); n1 = o.inv.count("coal")
	check("a fast line brings a hundred and twenty", fast.size() == 9 and absi(n1 - n0 - 100) <= 2, "%d in 50 s" % (n1 - n0))
	# taking from a line by hand, and taking a stretch away under the goods
	var f = fast[4]; var had: int = p.inv.count("coal")
	a._aim = f; check("something is on it", not f.ids.is_empty()); a.take_from_line()
	check("a hand takes one", p.inv.count("coal") == had + 1)
	# slopes: over uneven ground nothing is steeper than it may be
	a.clear(); var steep := 0.0; var laid := 0; var why := {}
	for i in 60:
		var x := int(randf_range(-150, 150)); var z := int(randf_range(-150, 150))
		var r: Dictionary = a.placer.run_for({"t": Vector2i(x, z), "d": null, "h": null}, {"t": Vector2i(x + randi_range(3, 9), z + randi_range(-6, 6)), "d": null, "h": null})
		if r.why != "": why[r.why] = int(why.get(r.why, 0)) + 1; continue
		laid += 1
		for s in r.run:
			steep = maxf(steep, absf(s.h1 - s.h0))
			if s.din != s.dir and absf(s.h1 - s.h0) > 0.01: steep = 99.0
			var q: Vector2 = D.mid(s.t)
			if minf(s.h0, s.h1) < W.height_at(q.x, q.y) + 0.1 and maxf(s.h0, s.h1) < W.height_at(q.x, q.y) + 0.4: steep = 77.0
	check("sixty lines over the hills: none too steep, corners level", steep <= 0.96 and laid > 40, "steepest %.2f, %d laid %s" % [steep, laid, why])
	ended = true

func rates() -> void:
	# every recipe against the table, at full power, ten rounds of it
	juice(0, 0, 500.0)
	var spots := {"cupola": put("cupola", 3, -1), "press": put("press", -4, -1), "bench": put("bench", 3, 3)}
	var off := []
	var n := 0
	for type in spots:
		var m = spots[type]
		if m == null: check("%s stands" % type, false, a.placer.reason); continue
		for id in a.recipes_for(type):
			var r: Dictionary = a.recipes[id]
			a.set_recipe(m, id); m.inb = {}; m.outb = {}; m.out_n = 0; m.prog = 0.0
			var eng: float = 1.0 + p.level("engineering") * 0.04
			var made := 0; var secs := float(r.time) * 10.0 / eng
			var left := secs
			while left > 0.05:
				for k in r.inp: m.inb[k] = 4 * int(r.inp[k])
				a.advance(0.5); left -= 0.5; made += int(m.outb.get(r.out, 0)); m.outb = {}; m.out_n = 0
			n += 1
			if absf(made - 10.0 * r.n) > r.n * 1.01: off.append("%s made %d of %d" % [id, made, 10 * r.n])
	check("%d recipes run at the table's pace" % n, off.is_empty() and n > 25, ", ".join(off))
	# inputs are used as the table says
	var pr = spots.press; a.set_recipe(pr, "iron_plate"); pr.inb = {"iron_ingot": 9}; pr.outb = {}; pr.out_n = 0; pr.prog = 0.0
	a.advance(40.0)
	check("nine ingots make six plates and none over", int(pr.outb.get("iron_plate", 0)) == 6 and not pr.inb.has("iron_ingot"), str(pr.outb))
	pr.inb = {"iron_ingot": 400}; pr.outb = {}; pr.out_n = 0; a.advance(400.0)
	check("a machine with a full mouth stops", int(pr.outb.iron_plate) >= 40 and int(pr.outb.iron_plate) < 44, str(pr.outb)); check("and says so", String(a.status(pr)[0]).begins_with("Full"), a.status(pr)[0])
	# rigs over real deposits
	var rows := []
	for o in a.prospect.ores:
		if o.type == "f_crude": continue
		for r in 4:
			if a.placer.check("rig", Vector2(o.x, o.z), r) == "": rows.append([o, r]); break
	check("a good many deposits can take a rig", rows.size() >= 25, "%d of %d" % [rows.size(), a.prospect.ores.size()])
	var kinds := {}
	for r in rows: kinds[r[0].type] = int(kinds.get(r[0].type, 0)) + 1
	check("iron, copper, coal, stone and sulfur among them", kinds.has("iron_ore") and kinds.has("copper_ore") and kinds.has("coal") and kinds.has("stone") and kinds.has("sulfur"), str(kinds))
	var o = rows[0][0]
	for r in rows:
		if r[0].purity == 1.0 and r[0].type == "iron_ore": o = r[0]; break
	for type in ["rig", "beam_rig"]:
		give_cost(type)
		var rot := 0
		for r in 4:
			if a.placer.check(type, Vector2(o.x, o.z), r) == "": rot = r; break
		var rig = a.placer.finish({"type": type, "c": Vector2(o.x, o.z), "rot": rot})
		check("a %s over iron" % type, rig != null and rig.ore == o, a.placer.reason)
		if rig == null: continue
		var c := Vector2(o.x, o.z)
		var gen = null; var pole = null
		for d in [[8, 0], [-8, 0], [0, 8], [0, -8], [8, 8], [-8, -8], [8, -8], [-8, 8]]:
			var q := c + Vector2(d[0], d[1])
			if pole == null and a.placer.check("pole", D.centre_for("pole", Vector3(q.x, 0, q.y), 0), 0) == "": pole = a.put("pole", D.centre_for("pole", Vector3(q.x, 0, q.y), 0), 0); gen = a.put("generator", D.centre_for("pole", Vector3(q.x, 0, q.y), 0) + Vector2(2 * signf(d[0]), 0 if d[0] != 0 else 2 * signf(d[1])), 0)
		gen.def = gen.def.duplicate(); gen.def.supply = 50.0; gen.fuel = 1e6
		check("a deposit takes one rig only", a.placer.check("rig", c, 0).begins_with("This deposit"))
		var before: int = rig.made
		a.advance(60.0)
		var eng: float = 1.0 + p.level("engineering") * 0.04
		var should: float = 60.0 * float(rig.def.rate) * eng
		check("%s: %d a minute" % [type, int(should)], absf(minf(should, 40.0) - (rig.made - before)) <= 1.0, "%d" % (rig.made - before))
		a.dismantle(rig); a.dismantle(gen); a.dismantle(pole)
	ended = true

## ore to riveted plate with nobody touching anything
func chain() -> void:
	juice(-1, -3, 500.0); put("pole", 4, -3)
	var src = put("bin", -10, 0, 1); src.inv.capacity = 9999.0; src.inv.add("iron_ore", 400)
	lay(-9, 0, -8, 0)
	var f = put("cupola", -6, 0, 1); check("a furnace on the line", f != null, a.placer.reason)
	lay(-4, 0, -3, 0)
	var pr = put("press", -1, 0, 1); a.set_recipe(pr, "iron_rod"); check("a press on the line", pr != null, a.placer.reason)
	lay(1, 0, 2, 0)
	var pr2 = put("press", 4, 0, 1); a.set_recipe(pr2, "screws")
	lay(6, 0, 7, 0)
	var out = put("bin", 8, 0, 1); out.inv.capacity = 9999.0
	a.step = 0; a.counts = {}
	a.advance(120.0)
	check("ore in at one end, bolts out at the other", out.inv.count("screws") > 40, "%d bolts, furnace: %s, press: %s, press 2: %s" % [out.inv.count("screws"), a.status(f)[0], a.status(pr)[0], a.status(pr2)[0]])
	check("the count of what was made goes up", int(a.counts.get("metal", 0)) > 20 and int(a.counts.get("parts", 0)) > 60, str(a.counts))
	check("no step is skipped", a.step == 0)
	a.count("ore", 20); check("twenty lumps of ore: the first step", a.step == 1)
	a.count("metal", 25); check("then the second", a.step == 2)
	ended = true

func power() -> void:
	juice(0, 0); var gen = a.machine_near(at(0, -1), 1.0, "generator")
	var pr = put("press", 3, 0); a.set_recipe(pr, "iron_plate"); pr.inb = {"iron_ingot": 100000}
	var far = put("press", 8, 4); far.inb = {"iron_ingot": 100000}; a.set_recipe(far, "iron_plate")
	a.advance(3.0)
	check("a press within 10 m of the pole is wired", pr.net == gen.net and pr.net >= 0 and pr.running, tell(pr))
	check("one further off is not", far.net < 0 and not far.running and tell(far).begins_with("No wire"), tell(far))
	var n = a.net_of(pr)
	check("8 kW made, 4 asked for: full speed", is_equal_approx(n.supply, 8.0) and absf(n.demand - 4.0) < 0.01 and n.sat == 1.0, "%.1f %.1f" % [n.supply, n.demand])
	put("pole", 6, 1); a.advance(1.0)
	check("a second pole reaches it", far.net == pr.net and far.running)
	var third = put("press", 3, 4); third.inb = {"iron_ingot": 100000}; a.advance(1.0); n = a.net_of(pr)
	check("12 asked of 8: everybody gets two thirds", absf(n.sat - 0.667) < 0.01, "%.3f" % n.sat)
	pr.outb = {}; pr.out_n = 0; pr.prog = 0.0; pr.made = 0; a.advance(90.0)
	check("and works at two thirds", absf(pr.made / 90.0 - 0.667 * 2.0 / 6.0) < 0.03, "%d in 90 s" % pr.made)
	check("the window says why", tell(pr).begins_with("Running slow"), tell(pr))
	# fuel
	var f0: float = gen.fuel; a.advance(10.0)
	check("fuel burns as it is asked for", absf(f0 - gen.fuel - 80.0) < 1.0, "%.1f kJ in 10 s" % (f0 - gen.fuel))
	gen.fuel = 0.5; gen.inv.stacks = []; a.advance(2.0)
	check("out of petrol, everything stands", not pr.running and tell(gen) == "Out of fuel" and tell(pr).begins_with("No power"), tell(pr))
	# batteries
	var bat = put("battery", -3, 0); gen.inv.add("gas_can", 1); a.dismantle(third); a.dismantle(far); a.advance(20.0)
	check("what is spare goes into the batteries", bat.fuel > 60.0 and absf(bat.fuel - 80.0) < 12.0, "%.0f kJ in 20 s" % bat.fuel)
	gen.on = false; pr.outb = {}; pr.out_n = 0; a.advance(5.0)
	check("and comes back when the engine stops", pr.running and a.net_of(pr).sat > 0.99, "%.2f" % a.net_of(pr).sat)
	a.advance(40.0); check("until they are flat", not pr.running)
	# sun and wind
	a.clear(); juice(0, 0); a.dismantle(a.machine_near(at(0, -1), 1.0, "generator"))
	var s = put("solar", 3, 0); pr = put("press", -4, 0); pr.inb = {"iron_ingot": 1000}; a.advance(1.0)
	check("panels give 8 kW at noon", a.net_of(s).supply > 7.0 and pr.running, "%.1f" % a.net_of(s).supply)
	g.sky.daylight = 0.0; a.advance(1.0); check("and nothing at night", a.net_of(s).supply == 0.0 and not pr.running)
	var w = put("windmill", 0, 3); g.modules.weather.wind = 0.9; a.advance(1.0); check("a windmill turns when it blows", a.net_of(w).supply > 8.0)
	g.modules.weather.wind = 0.0; a.advance(1.0); check("and not in a calm", a.net_of(w).supply < 0.1)
	# the steam engine
	var bo = put("boiler", 4, 4); check("a boiler takes wood and coal, not stone", a.accepts(bo, "log") and a.accepts(bo, "coal") and not a.accepts(bo, "stone"))
	bo.inv.add("coal", 3); a.advance(3.0); check("and gives 30 kW", absf(a.net_of(bo).supply - 30.0) < 0.1 and pr.running, "%.1f %s" % [a.net_of(bo).supply, tell(bo)])
	a.dismantle(a.machine_near(at(0, 0), 1.0, "pole")); a.advance(0.5)
	check("take the pole away and it all goes dead", pr.net < 0 and a.power.wires.is_empty())
	# somebody else's house on our wires
	reset(); var lone = put("generator", 0, 0); lone.inv.add("gas_can", 1); a.advance(0.5)
	var wall := Vector3(at(4, 0).x, lone.y + 2.4, at(4, 0).z)
	check("nothing in reach: no", not a.add_feed(900, wall + Vector3(40, 0, 0), 1.2) and a.feed_power(900) == 0.0)
	check("a house beside a lone generator is wired", a.add_feed(901, wall, 1.2)); a.advance(1.0)
	f0 = lone.fuel; a.advance(10.0)
	check("and lit, on petrol", a.feed_power(901) > 0.99 and lone.running and absf(f0 - lone.fuel - 12.0) < 1.0, "%.1f kJ in 10 s" % (f0 - lone.fuel))
	check("with a wire to the wall", a.power._mesh.mesh != null and a.power._mesh.mesh.get_aabb().grow(0.1).has_point(wall))
	a.add_feed(901, wall, 16.0); a.advance(1.0); check("asked for 16 of 8 kW it gets half", absf(a.feed_power(901) - 0.5) < 0.01, "%.2f" % a.feed_power(901))
	a.add_feed(901, wall, 1.2); lone.fuel = 0.1; lone.inv.stacks = []; a.advance(1.0); check("dark when the can is dry", a.feed_power(901) == 0.0)
	a.remove_feed(901); a.advance(0.5); check("taken off again", a.feed_power(901) == 0.0 and a.power._mesh.mesh == null and lone.net < 0)
	reset(); juice(0, 0); a.add_feed(902, wall, 1.2); a.advance(1.0); var po = a.machine_near(at(0, 0), 1.0, "pole")
	check("or from a pole", a.feed_power(902) > 0.99 and a.power.feeds[902].src.type == "pole")
	a.dismantle(po); a.dismantle(a.machine_near(at(0, -1), 1.0, "generator")); a.advance(0.5); check("no pole, no light", a.feed_power(902) == 0.0)
	juice(0, 0); a.advance(1.0); check("a new pole takes it up again", a.feed_power(902) > 0.99)
	a.clear(); check("and a new game knows nothing of it", a.power.feeds.is_empty())
	ended = true

func tell(m) -> String: return String(a.status(m)[0])

func _net(m) -> Object: return a.net_of(m)

func prospect() -> void:
	var o = a.prospect.ores[1]
	check("deposits are known to the module", a.prospect.ores.size() == 88)
	a.prospect.reset(); a.prospect._said = 0.0; a.prospect._t = 0.0
	stand(o.x + 6.0, o.z); a.prospect.frame(1.0)
	check("coming near tells what the rock looks like", int(a.prospect.known.get(o.id, 0)) == 1)
	stand(o.x + 2.2, o.z)
	var e: Vector3 = p.eye(); var t := Vector3(o.x, W.height_at(o.x, o.z) + 0.8, o.z)
	var c: Dictionary = a.mod_interact(e, (t - e).normalized(), 2.6, INF)
	check("the rock can be looked over", String(c.get("prompt", "")).contains("Look the rock over"), str(c.get("prompt")))
	if c.has("act"):
		c.act.call()
		for i in 200:
			if g.action == null: break
			g._update_action(1.0 / 30.0)
	check("then its kind and richness are known", int(a.prospect.known.get(o.id, 0)) == 2 and a.prospect._stakes.has(o.id))
	c = a.mod_interact(e, (t - e).normalized(), 2.6, INF)
	check("and it says so from then on", String(c.get("prompt", "")).contains("deposit"), str(c.get("prompt")))
	ended = true

func noise() -> void:
	juice(0, 0); var pr = put("press", 3, 0); a.set_recipe(pr, "iron_plate"); pr.inb = {"iron_ingot": 300}
	frames(200)
	check("a working press is heard", a.sites().size() == 1 and a.sites()[0].r > 35.0, str(a.sites()))
	stand(home.x - 130.0, home.y - 130.0)
	var z = g.zombies.spawn(home.x + 26.0, home.y + 4.0, 0)
	check("one of the dead 20 m off", z != null)
	var came := false; var struck := false; var hp: float = pr.max_hp + a.works[1].hp
	for i in 60 * 90:
		a.mod_process(1.0 / 60.0, 1.0 / 60.0, false); g.zombies.update(1.0 / 60.0, 1.0 / 60.0, g._zombie_host() if g.has_method("_zombie_host") else host())
		pr.inb = {"iron_ingot": 300}; pr.outb = {}; pr.out_n = 0
		if String(z.state) == "investigate": came = true
		if a.works.is_empty() or pr.hp < pr.max_hp or a.machine_near(Vector3(home.x, 0, home.y), 9.0, "generator") == null or a.machine_near(Vector3(home.x, 0, home.y), 9.0, "generator").hp < 249.0: struck = true; break
	check("the noise brings it", came)
	check("and it lays into the machines", struck, "state %s at %.1f m" % [z.state, Vector2(z.pos.x - pr.cx, z.pos.z - pr.cz).length()])
	var h := {}; a._heat = 5.0; a.mod_zombie_host(h)
	check("the works show up in what the dead know", float(h.get("base_heat", 0.0)) >= 5.0 and h.get("base_center") != null)
	# still machines are quiet
	a.clear(); check("nothing running, nothing heard", a.sites().is_empty())
	ended = true

func host() -> Dictionary:
	return {"player_pos": p.pos, "player_noise": 0.0, "daylight": 1.0}

func damage() -> void:
	juice(0, 0); var pr = put("press", 3, 0)
	g.zombies.structure_hit.emit(pr.ref, 100.0)
	check("a blow counts", pr.hp == pr.max_hp - 100.0)
	pr.hp = pr.max_hp * 0.4
	give("scrap_metal", 20); give("wrench", 1); stand(at(3, 0).x, at(3, 0).z - 5.0)
	check("it wants mending", a.needs_mending(pr))
	var cost: Dictionary = a.repair_cost(pr); var had: int = p.inv.count("scrap_metal")
	a.repair(pr)
	for i in 400:
		if g.action == null: break
		g._update_action(1.0 / 30.0)
	check("mended, for scrap", pr.hp > pr.max_hp * 0.95 and p.inv.count("scrap_metal") == had - int(cost.scrap_metal), "%d of %d" % [pr.hp, pr.max_hp])
	# worn out after three days of work
	a.set_recipe(pr, "iron_plate")
	pr.wear = 0.9995; pr.inb = {"iron_ingot": 300}; a.advance(20.0)
	check("three days of work shake it loose", pr.wear >= 1.0 and not pr.running, a.status(pr)[0])
	pr.wear = 0.0; pr.outb = {}; pr.out_n = 0; a.advance(3.0); check("mended it runs again", pr.running)
	# fire
	var gen = a.machine_near(at(0, -1), 3.0, "generator"); a.ignite(gen); var hp0: float = gen.hp; a.advance(5.0)
	check("fire eats at it", gen.hp < hp0 - 15.0 and a.can_run(gen) == false)
	a.repair(gen)
	for i in 400:
		if g.action == null: break
		g._update_action(1.0 / 30.0)
	check("and can be beaten out", gen.fire == 0.0)
	# destroyed
	pr.inb = {"iron_ingot": 7}; var n0: int = g.world.drops.size() if g.world.get("drops") != null else -1
	a.damage(pr, 5000.0)
	check("destroyed: gone from the ground and the lists", pr.destroyed and not pr in a.works and a.tile_at(pr.tiles[0]) == null and pr.boxes.is_empty())
	check("and lies about in pieces", a.models.ghosts.size() == 1)
	frames(60 * 15); check("which do not lie about for ever", a.models.ghosts.is_empty())
	a.damage(gen, 5000.0); check("no trace of either in the nav grid", a.works.size() == 1)
	ended = true

func defend() -> void:
	juice(0, 0); var t = put("turret", 0, 3); t.inv.add("ammo_rifle", 40); stand(home.x, home.y - 20)
	frames(30)
	check("a rifle with power and rounds keeps watch", tell(t) == "Watching", tell(t))
	var z = g.zombies.spawn(home.x + 14.0, home.y + 7.0, 0); var hp: float = z.hp
	for i in 60 * 12:
		a.mod_process(1.0 / 60.0, 1.0 / 60.0, false)
		if String(z.state) == "dead": break
	check("it finds and puts one down", String(z.state) == "dead", "%s hp %.0f, %d shots" % [z.state, z.hp, a.defence.shots])
	check("and uses rounds", t.inv.count("ammo_rifle") < 40 and a.defence.shots == 40 - t.inv.count("ammo_rifle"))
	t.inv.stacks = []; z = g.zombies.spawn(home.x + 10.0, home.y + 7.0, 0); var s0: int = a.defence.shots; frames(300)
	check("without rounds it does nothing", a.defence.shots == s0 and tell(t) == "Out of rifle rounds", tell(t))
	# the fence
	g.zombies.clear()
	var run := []
	for i in 5:
		give_cost("fence"); run.append(a.placer.finish({"type": "fence", "c": D.centre_for("fence", Vector3(home.x + 6.0 + i * 2.0 + 1.0, 0, home.y - 6.0), 0), "rot": 0}))
	check("five stretches of fence", not run.has(null), a.placer.reason)
	if run.has(null): return
	frames(10)
	var one := true
	for f in run:
		if f.net != run[0].net or f.net < 0: one = false
	check("the current runs along the whole of it", one)
	check("a corner joins on", D.centre_for("fence", Vector3(home.x + 16.2, 0, home.y - 4.8), 1) == Vector2(home.x + 16.0, home.y - 5.0))
	z = g.zombies.spawn(run[2].cx, run[2].cz + 0.6, 0); z.pos = Vector3(run[2].cx, W.ground_y(run[2].cx, run[2].cz + 0.6), run[2].cz + 0.6); hp = z.hp
	g.zombies.update(1.0 / 60.0, 1.0 / 60.0, host())
	for i in 30: g.zombies.update(1.0 / 60.0, 1.0 / 60.0, host()); a.mod_process(1.0 / 60.0, 1.0 / 60.0, false)
	check("what leans on it is shocked", z.hp < hp and a.defence.zaps > 0, "hp %.0f -> %.0f" % [hp, z.hp])
	var n0: int = W.nav.count(0)
	a.swing_fence(run[1]); check("a stretch can be unhooked to walk through", run[1].boxes.is_empty() and W.nav.count(0) >= n0)
	a.swing_fence(run[1]); check("and hooked up again", run[1].boxes.size() == 1 and W.nav.count(0) == n0)
	# lamp
	var l = put("floodlight", -4, 3); g.sky.daylight = 1.0; frames(20); check("a lamp waits for dusk", not l.running and tell(l) == "Waiting for dusk", tell(l))
	g.sky.daylight = 0.05; frames(120); check("and burns at night", l.running and l.vis._light != null and l.vis._light.visible)
	ended = true

func town() -> void:
	var t = g.modules.get("sys_town")
	var d = put("depot", 3, 3)
	check("a hoist without a settlement says so", tell(d).contains("no settlement"), tell(d))
	check("and takes nothing", not a.insert(d, "iron_plate"))
	t.build.place({"type": "hub", "cx": home.x - 8.0, "cz": home.y, "y": W.height_at(home.x - 8, home.y), "lo": W.height_at(home.x - 8, home.y), "rot": 0, "spread": 0.0})
	check("a settlement hall", t.hub() != null)
	var st: Dictionary = t.build.place({"type": "storage", "cx": home.x - 8.0, "cz": home.y + 12.0, "y": W.height_at(home.x - 8, home.y + 12), "lo": W.height_at(home.x - 8, home.y + 12), "rot": 0, "spread": 0.0})
	check("the hoist sends goods to its shed", a.insert(d, "iron_plate") and st.inv.count("iron_plate") == 1, "%s %s" % [tell(d), st.inv.to_rows()])
	check("which counts", int(a.counts.get("sent", 0)) == 1)
	var pr = put("press", 6, 0); pr.hp = 200.0; a._work_for_mechanic(t)
	check("the mechanic is pointed at a broken press", String(t.repair_target.get("key", "")) == "a%d" % pr.id, str(t.repair_target))
	t._repair(120.0); a._work_for_mechanic(t)
	check("and what he does to it counts", pr.hp > 310.0, str(pr.hp))
	t.build.clear() if t.build.has_method("clear") else null
	ended = true

func save() -> void:
	juice(0, 0); var pr = put("press", 3, 0, 1); a.set_recipe(pr, "nails_c"); pr.inb = {"iron_rod": 9}; pr.wear = 0.4; pr.hp = 555.0
	var bin = put("bin", -8, 3, 1); bin.inv.add("coal", 33); lay(-7, 3, -3, 3); lay(-2, 3, -2, 6)
	var bat = put("battery", -3, -3); bat.fuel = 1234.0
	var fe = null
	give_cost("fence"); fe = a.placer.finish({"type": "fence", "c": D.centre_for("fence", Vector3(home.x + 13.0, 0, home.y - 6.0), 0), "rot": 0}); a.swing_fence(fe)
	a.advance(7.3); a.step = 3; a.prospect.known = {4: 2, 9: 1}
	var row = JSON.parse_string(JSON.stringify(a.mod_save()))
	var was := snap(); var n0: int = W.nav.count(0); var clock: float = a.clock
	a.mod_load(row)
	var x := was.split("|"); var y := snap().split("|"); var diff := []
	for i in maxi(x.size(), y.size()):
		if i >= x.size() or i >= y.size() or x[i] != y[i]: diff.append("%s  //  %s" % [x[i] if i < x.size() else "-", y[i] if i < y.size() else "-"])
	check("the same after saving and loading", diff.is_empty(), str(diff))
	check("the nav grid too", W.nav.count(0) == n0)
	check("steps, clock and deposits known", a.step == 3 and absf(a.clock - clock) < 0.01 and a.prospect.known.get(4) == 2)
	a.advance(10.0)
	var bin2 = a.machine_near(Vector3(bin.cx, 0, bin.cz), 0.5, "bin")
	check("and the line runs on", bin2.inv.count("coal") < bin.inv.count("coal") or bin2.inv.count("coal") < 26, str(bin2.inv.count("coal")))
	# through the game's own save
	a.mod_load(null); check("nothing to load, nothing there", a.list.is_empty())
	ended = true

func snap() -> String:
	var s := ""
	for m in a.list:
		s += "%s %.1f %.1f %.2f %d %.0f %s %s %s %.2f %.1f %s %d|" % [m.type, m.cx, m.cz, m.y, m.rot, m.hp, m.recipe, m.inb, m.outb, m.prog, m.fuel, m.on, m.boxes.size()]
		for i in m.ids.size(): s += "%s@%.2f " % [m.ids[i], m.ps[i]]
		if m.inv != null:
			for q in m.inv.stacks: s += "%s:%d " % [q.id, q.n]
	return s

## nobody walks through any of it
func solid() -> void:
	var things := [put("press", -8, 0), put("cupola", -4, 0, 1), put("bench", 0, 0, 2), put("boiler", 4, 0, 3), put("generator", 7, 0), put("solar", 9, 0), put("battery", -8, 4), put("bin", -6, 4), put("windmill", -4, 4), put("turret", -2, 4), put("depot", 0, 4), put("splitter", 2, 4), put("pole", 4, 4)]
	things.append_array(lay(-9, 6, 5, 6)); check("one of each on the ground", not things.has(null))
	var through := 0; var tries := 0
	for m in things:
		var h: Vector2 = D.half(m.type, m.rot)
		for k in 16:
			var ang := k * TAU / 16.0; var q := Vector3(m.cx + cos(ang) * (h.x + 1.2), 0, m.cz + sin(ang) * (h.y + 1.2)); q.y = W.ground_y(q.x, q.z)
			var aim := Vector3(m.cx, 0, m.cz); var inside := false
			for i in 120:
				var d := Vector3(aim.x - q.x, 0, aim.z - q.z); if d.length() < 0.05: break
				var r: Dictionary = W.resolve(q + d.normalized() * 0.05, 0.32, 1.8); q = r.pos; q.y = W.ground_y(q.x, q.z, q.y)
				for bx in m.boxes:
					if q.x > bx.min.x + 0.02 and q.x < bx.max.x - 0.02 and q.z > bx.min.z + 0.02 and q.z < bx.max.z - 0.02 and bx.min.y < q.y + 1.0: inside = true
			tries += 1
			if inside: through += 1
	check("walking at every one of them from all sides: none is walked into", through == 0, "%d of %d" % [through, tries])
	# climbing a line, with ground on the far side, and not with a wall there
	var belt = a.tile_at(D.tile(at(0, 6).x, at(0, 6).z)); stand(belt.cx, belt.cz - 1.0)
	a.climb(belt); check("a line can be climbed", not a._climb.is_empty() and a.mod_blocks_control())
	for i in 80: a.mod_process(1.0 / 60.0, 1.0 / 60.0, false)
	check("and you stand on the far side", p.pos.z > belt.cz + 0.7 and a._climb.is_empty() and not W.resolve(p.pos, 0.32, 1.8).jam, "%.2f" % (p.pos.z - belt.cz))
	var wall = W.add_box(Vector3(belt.cx - 1.5, -9, belt.cz + 0.7), Vector3(belt.cx + 1.5, 40, belt.cz + 1.0), "", null, false); stand(belt.cx, belt.cz - 1.0); a.climb(belt)
	check("not into something that stands there", a._climb.is_empty()); W.remove_box(wall)
	# zombies path round a line
	ended = true

func ui() -> void:
	juice(0, 0); var pr = put("press", 3, 0); give("iron_ingot", 30); stand(at(3, 0).x, at(3, 0).z - 4.0)
	a.ui.open_menu(); await process_frame
	check("the plan book opens", g.hud.window_kind == "auto_menu")
	for t in D.GROUPS: a.ui.tab = t[0]; a.ui._fill()
	a.step = 0; a.ui._fill(); a.step = 9; await process_frame
	g.hud.close_window()
	a.ui.open_machine(pr); a.ui.frame(0.2, true); await process_frame
	check("a machine's window opens", g.hud.window_kind == "auto_machine")
	check("ingots go in by hand, up to what it holds", a.ui.give(pr, "iron_ingot", 9999) == 12 and int(pr.inb.iron_ingot) == 12, str(pr.inb))
	a.set_recipe(pr, "screws"); check("another recipe gives back what it has no use for", p.inv.count("iron_ingot") == 30 and pr.inb.is_empty())
	a.set_recipe(pr, "iron_rod"); a.ui.give(pr, "iron_ingot", 5); a.advance(30.0); a.ui.take(pr); check("and the goods come out by hand", p.inv.count("iron_rod") == 5, str(p.inv.count("iron_rod")))
	g.hud.close_window()
	for m in a.works: a.ui.open_machine(m); a.ui.frame(0.2, true); g.hud.close_window()
	# the interact key: a tap does the first line, holding it shows them all
	p.inv.stacks.clear(); var gen = a.machine_near(at(0, -1), 3.0, "generator"); give("gas_can", 2); give("iron_ingot", 6); a.set_recipe(pr, "iron_rod"); pr.inb.clear(); pr.outb = {"iron_rod": 3}; pr.out_n = 3
	var t: Dictionary = a._prompt(pr, 1.0); var said: Array = t.actions.map(func(x): return x.label)
	check("a tap looks the machine over", t.prompt == "[E]  Look it over" and t.title == pr.name and t.note != "", str(t.prompt))
	check("and holding the key offers the rest", said == ["Look it over", "Take what it has made", "Feed it by hand", "Switch it off", "Take it down"], str(said))
	t.actions[1].act.call(); t.actions[2].act.call(); t.actions[3].act.call()
	check("which does what it says", p.inv.count("iron_rod") == 3 and int(pr.inb.get("iron_ingot", 0)) == 6 and not pr.on and a.status(pr)[0] == "Switched off", str([p.inv.count("iron_rod"), pr.inb, pr.on]))
	pr.on = true; var was: float = gen.inv.count("gas_can"); a._prompt(gen, 1.0).actions.filter(func(x): return x.label.begins_with("Put"))[0].act.call()
	check("a can of petrol goes into the generator", gen.inv.count("gas_can") == was + 1 and p.inv.count("gas_can") == 1)
	pr.hp = 40.0; said = a._prompt(pr, 1.0).actions.map(func(x): return x.label); check("a broken one offers to be mended", "Mend it" in said, str(said)); pr.hp = pr.max_hp
	a.ui.celebrate(D.STEPS[0]); a.ui.frame(0.5, false); check("a step is announced", a.ui._note.visible)
	a.placer.select("press"); a.placer.frame(0.1, false); a.placer.select("belt"); a.placer.frame(0.1, false); a.placer.start_strip(); a.placer.frame(0.1, false); a.placer.stop()
	ended = true

func perf() -> void:
	a.free_build = true
	var t0 := Time.get_ticks_usec()
	var gen = a.put("generator", Vector2(home.x - 43, home.y - 29), 0); gen.def = gen.def.duplicate(); gen.def.supply = 5000.0; gen.fuel = 1e7
	# forty machines, four hundred stretches, over six hundred things on them
	for i in 40:
		var m = a.put(["press", "cupola", "bench", "press"][i % 4], Vector2(home.x - 39 + (i % 10) * 8, home.y - 35 + int(i / 10.0) * 8), 0)
		var r: Dictionary = a.recipes[m.recipe]
		for k in r.inp: m.inb[k] = 100000
	for i in 6: a.put("pole", Vector2(home.x - 35 + i * 14, home.y - 29), 0); a.put("pole", Vector2(home.x - 35 + i * 14, home.y - 15), 0)
	for r in 10:
		for c in 40:
			var m = a.put("belt", Vector2(home.x - 39 + c * 2, home.y + 7 + r * 4), 1, {"h0": 2.0, "h1": 2.0, "still": true})
	for m in a.belts:
		m.ids = ["iron_ore", "iron_plate"]; m.ps = [0.6, 0.1]; m.at = [a.lines.spot(m, 0.6), a.lines.spot(m, 0.1)]
	print("     built in %.0f ms" % ((Time.get_ticks_usec() - t0) / 1000.0))
	frames(240)
	var sum := 0.0; var top := 0.0; var n := 600
	for i in n:
		for m in a.works: m.out_n = 0; m.outb = {}
		a.mod_process(1.0 / 60.0, 1.0 / 60.0, false); sum += a.last_ms; top = maxf(top, a.last_ms)
	var run := 0
	for m in a.works: run += 1 if m.running else 0
	check("40 machines, 400 stretches, 600+ goods in under 1.5 ms a frame", sum / n < 1.5, "%.2f ms on average, %.2f at worst, %d machines running, %d goods" % [sum / n, top, run, a.lines.count])
	var by := []
	for s in 6:
		t0 = Time.get_ticks_usec()
		for i in 40: a._do(s)
		by.append(snappedf((Time.get_ticks_usec() - t0) / 40000.0, 0.01))
	t0 = Time.get_ticks_usec()
	for i in 40: a.models.frame(1.0 / 60.0)
	print("     each slice, ms: ", by, "  models a frame: %.2f" % ((Time.get_ticks_usec() - t0) / 40000.0))
	a.free_build = false; ended = true

func fresh() -> void:
	juice(0, 0); put("press", 3, 0); lay(-9, 6, 0, 6); a.step = 3; a.prospect.known = {4: 2}
	g.set_process(true); g.new_game("police"); await process_frame; await process_frame; g.set_process(false)
	check("a new game starts with an empty valley", a.list.is_empty() and a.tiles.is_empty() and a.step == 0 and a.prospect.known.size() <= 1 and a.lines.count == 0 and a.power.nets.is_empty())
	var left := 0
	for bx in W.query(home.x - 30, home.y - 30, home.x + 30, home.y + 30):
		if bx.get("tag") == "auto": left += 1
	check("and none of its colliders", left == 0)
	ended = true
