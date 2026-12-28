extends SceneTree
## Farm plots, crops, hens and fishing. Run: godot --headless --fixed-fps 60 --path . -s res://scripts/test_farm.gd [-- part]
## part = plots | grow | coop | fish (all by default)

var ok := 0
var bad := 0
var g
var m
var b
var p
var W
var I
var ended := false

func check(name: String, cond: bool, more := "") -> void:
	if cond: ok += 1
	else: bad += 1
	print("%s  %s%s" % ["PASS" if cond else "FAIL", name, "" if more == "" else "  (" + more + ")"])

func _initialize() -> void: _go()

func _go() -> void:
	var part := ""
	for a in OS.get_cmdline_user_args(): part = a
	g = load("res://main.tscn").instantiate(); root.add_child(g)
	while not g.booted: await process_frame
	g.new_game("police"); await process_frame
	W = root.get_node("WorldData"); I = root.get_node("Items"); m = g.modules.get("sys_farm"); b = g.modules.get("sys_build"); p = g.player
	if m == null: print("FAIL  the module loads"); quit(1); return
	m.rng.seed = 5; seed(5); g.zombies.director_enabled = false; g.zombies.clear(); g.set_process(false)
	for q in ["plots", "grow", "coop", "fish"]:
		if part in ["", q]: ended = false; reset(); call(q); check("(%s ran to its end)" % q, ended)
	print("==== %d passed, %d failed ====" % [ok, bad]); quit(1 if bad > 0 else 0)

var home := Vector2.ZERO
func reset() -> void:
	b.clear(); g.zombies.clear(); g.action = null; p.inv.stacks.clear(); g.modules.weather.set_kind("clear", true); g.game_min = 8.0 * 60.0; m._last_min = g.game_min
	# a level piece of open ground, 12 m across
	if home == Vector2.ZERO:
		for i in 4000:
			var x := roundf(randf_range(-150, 150)) * 2.0; var z := roundf(randf_range(-150, 150)) * 2.0; var good := true
			if W.water_depth(x, z) > 0.0 or W.near_water(x, z) or not W.query(x - 7, z - 7, x + 7, z + 7).is_empty(): continue
			for dx in range(-6, 7, 2):
				for dz in range(-6, 7, 2):
					if absf(W.height_at(x + dx, z + dz) - W.height_at(x, z)) > 0.25 or W.water_depth(x + dx, z + dz) > 0.0 or not W.floor_at(x + dx, z + dz).is_empty(): good = false
			if good and not (absf(x) < 160 and absf(z) < 130): home = Vector2(x, z); break
	stand(home.x, home.y - 6.0)

func stand(x: float, z: float) -> void:
	p.pos = Vector3(x, W.ground_y(x, z), z); p.vel = Vector3.ZERO; p.speed = 0.0; p.sprinting = false

func give(id: String, n: int) -> void: p.inv.add(id, n)

func put(id: String, dx: float, dz: float, r := 0):
	return b.placer.build_at(id, Vector3(home.x + dx, W.height_at(home.x + dx, home.y + dz), home.y + dz), r)

## game hours pass
func hours(h: float, step := 0.25) -> void:
	var left := h
	while left > 0.001:
		var s := minf(step, left); g.game_min += s * 60.0; m.mod_process(1.0 / 60.0, s * 60.0, false); left -= s

func look(at: Vector3) -> Dictionary:
	var e: Vector3 = p.eye(); return m.mod_interact(e, (at - e).normalized(), 2.6, INF)

## do what the prompt offers and wait for it
func act(c: Dictionary) -> void:
	c.act.call()
	for i in 600:
		if g.action == null: break
		g._update_action(1.0 / 30.0)

func day_of(season: int) -> void: g.game_min = (season * 7 * 24 + 8) * 60.0; m._last_min = g.game_min

# ------------------------------------------------------------------ the piece
func plots() -> void:
	check("the build plan has farm plots and the coop", b.defs.has("farm_plot") and b.defs.has("chicken_coop"))
	check("none without the wood for it", put("farm_plot", 1, 1) == null)
	give("plank", 40); give("nails", 60); give("rope", 4)
	var q = put("farm_plot", 1, 1)
	check("a plot goes up for two planks and two nails", q != null and p.inv.count("plank") == 38 and p.inv.count("nails") == 58 and m.plots.size() == 1)
	check("not two on one tile", put("farm_plot", 1.2, 0.8) == null and m.plots.size() == 1)
	var at: Vector3 = m.plots[0].pos
	var top: float = W.ground_y(at.x, at.z, at.y)
	check("you can step onto it, and it holds you", absf(top - at.y) < 0.05 and top > W.height_at(at.x, at.z) + 0.2, "%.2f over the ground" % (top - W.height_at(at.x, at.z)))
	var walk := Vector3(at.x, W.height_at(at.x, at.z - 2.0), at.z - 2.0); var worst := 0.0
	for i in 80:
		var r: Dictionary = W.resolve(walk + Vector3(0, 0, 0.05), 0.32, 1.8); var y: float = W.ground_y(r.pos.x, r.pos.z, walk.y); worst = maxf(worst, absf(y - walk.y)); walk = Vector3(r.pos.x, y, r.pos.z)
	check("walking across: up, over and down again", walk.z > at.z + 1.5 and worst < 0.55, "%.2f m steps" % worst)
	check("the settlement can find it", m.plot_at(at) != null and m.plots[0].has("pos") and m.plots[0].has("crop") and m.plots[0].has("growth"))
	# through a save
	m.plant(m.plots[0], "corn"); m.plots[0].growth = 0.61; m.plots[0].water = 0.33; m.plots[0].weeds = 0.4; m.plots[0].fert = 1.5
	put("farm_plot", 3, 1); m._seed = "seeds_corn"
	var sb = JSON.parse_string(JSON.stringify(b.mod_save())); var sf = JSON.parse_string(JSON.stringify(m.mod_save())); var floors: int = W.floors.size()
	b.clear(); check("cleared away, floors and all", m.plots.is_empty() and W.floors.size() == floors - 2)
	b.mod_load(sb); m.mod_load(sf); m.mod_started(false)
	var c = m.plot_at(at)
	check("saved and loaded", m.plots.size() == 2 and c != null and c.crop == "corn" and is_equal_approx(c.growth, 0.61) and absf(c.water - 0.33) < 0.001 and absf(c.fert - 1.5) < 0.001 and W.floors.size() == floors, str(m.plots.size()))
	b.dismantle(c.piece)
	check("dismantled: plot, floor and the planks' share", m.plots.size() == 1 and W.floors.size() == floors - 1 and absf(W.ground_y(at.x, at.z, at.y) - W.height_at(at.x, at.z)) < 0.001)
	b.damage(m.plots[0].piece, 9999.0); check("smashed to bits", m.plots.is_empty())
	m.mod_started(true); check("a new game starts bare", m.plots.is_empty() and m._tiles.is_empty())
	ended = true

# ------------------------------------------------------------------ seed to harvest
func grow() -> void:
	give("plank", 40); give("nails", 60)
	var crops: Array = m.defs.keys(); check("eight crops", crops.size() == 8)
	var i := 0
	for id in crops: put("farm_plot", -5.0 + 2.0 * (i % 4), 1.0 + 4.0 * (i / 4)); i += 1
	check("eight plots", m.plots.size() == 8)
	for id in crops:
		for s in 4:
			var me: ArrayMesh = m.Crops.mesh(id, s)
			if me.get_surface_count() < 1: check("a model for %s %d" % [id, s], false)
	# by hand: plant, water, feed, weed, harvest, all from the prompts
	day_of(3)
	var q: Dictionary = m.plots[0]; stand(q.pos.x, q.pos.z - 1.7); var t := look(q.pos)
	check("empty and no seeds: it says so", String(t.get("prompt", "")).contains("no seeds"), str(t.get("prompt")))
	give("seeds_tomato", 2); give("seeds_carrot", 5); t = look(q.pos)
	check("E plants", String(t.get("prompt", "")).begins_with("[E]  Plant tomatoes"), str(t.get("prompt")))
	var ev := InputEventKey.new(); ev.physical_keycode = KEY_R; ev.keycode = KEY_R; ev.pressed = true
	m.mod_input(ev); t = look(q.pos); check("R turns to the next packet", String(t.prompt).contains("carrots"), t.prompt)
	var xp0: float = p.skills.farming.xp if "skills" in p and p.skills is Dictionary and p.skills.has("farming") and p.skills.farming is Dictionary else 0.0
	act(t); check("planted, one seed fewer", q.crop == "carrot" and p.inv.count("seeds_carrot") == 4)
	q.water = 0.2; give("dirty_water", 1); t = look(q.pos); check("dry: E waters", String(t.prompt).begins_with("[E]  Water") and String(t.prompt).contains("dry"), t.prompt)
	act(t); check("...and gives the bottle back", q.water == 1.0 and p.inv.count("empty_bottle") == 1 and p.inv.count("dirty_water") == 0)
	give("fertilizer", 1); t = look(q.pos); act(t); check("fertiliser goes on", q.fert == 3.0 and p.inv.count("fertilizer") == 0, t.prompt)
	q.weeds = 0.7; t = look(q.pos); act(t); check("weeds come out", q.weeds == 0.0, t.prompt)
	var h := 0.0; var stages := {}
	while q.growth < 1.0 and h < 400.0: hours(1.0); h += 1.0; m._show(q, true); stages[int(q.stage) if q.stage >= 0 else q.plant.mesh.get_instance_id()] = true; q.water = maxf(q.water, 0.5)
	check("fed and watered carrots are ripe in two days", h > 40.0 and h < 56.0, "%d h" % int(h)); check("...through four looks", stages.size() == 4, str(stages.size()))
	t = look(q.pos); check("ripe: E harvests", String(t.prompt).begins_with("[E]  Harvest"), t.prompt)
	var n0: int = p.inv.count("carrot"); act(t); check("a harvest in the pack, the plot empty", p.inv.count("carrot") - n0 >= 4 and q.crop == "", "%d carrots" % (p.inv.count("carrot") - n0))
	# the web's days for each, watered, in season, bare ground and no weeds
	var off := ""; var seeds := 0; var worst := 9
	day_of(3); i = 0
	for id in crops:
		var c: Dictionary = m.plots[i]; i += 1; m._clear(c); m.plant(c, id); c.fert = 0.0
	var done := {}
	for k in 24 * 12:
		if int(g.game_min / 1440.0) % 28 >= 27: day_of(3)
		for c in m.plots: c.water = 0.9; c.weeds = 0.0
		if g.day() >= 28: day_of(3)
		hours(1.0)
		for c in m.plots:
			if c.growth >= 1.0 and not done.has(c.crop): done[c.crop] = (k + 1) / 24.0
	for id in crops:
		if not 3 in m.defs[id].seasons.map(func(v): return int(v)): continue
		if absf(float(done.get(id, 99.0)) - float(m.defs[id].days)) > 0.25: off += " %s %.1f/%d" % [id, float(done.get(id, 99.0)), int(m.defs[id].days)]
	check("each in the days its packet says", off == "", off)
	# harvests within their yields over many plots
	for id in crops:
		for k in 40:
			var c: Dictionary = m.plots[0]; m._clear(c); m.plant(c, id); c.growth = 1.0; c.fert = 0.0; var got: Dictionary = m.harvest(c); worst = mini(worst, int(got.get(id, 0)))
			if got.has("seeds_" + String(id)): seeds += 1
			if int(got[id]) < int(m.defs[id].yield[0]) or int(got[id]) > int(m.defs[id].yield[1]): off += " %s:%d" % [id, got[id]]
	check("yields as written, and seed comes back", off == "" and seeds > 150 and seeds < 260, "%s seeds %d of 320" % [off, seeds])
	# no water
	day_of(3); q = m.plots[0]; m._clear(q); m.plant(q, "corn"); q.water = 0.3; q.growth = 0.3; hours(20.0); var g1: float = q.growth; hours(20.0)
	check("without water it stops and hangs its leaves", q.growth <= g1 + 0.03 and not q.dead and q.health < 0.75, "health %.2f" % q.health)
	t = look(q.pos); check("...and says so", String(t.get("prompt", "")).contains("bone dry"), str(t.get("prompt")))
	q.water = 1.0; hours(24.0); check("a bottle in time saves it", not q.dead and q.health > 0.95 and q.growth > g1)
	q.water = 0.0; hours(60.0); check("two days dry and it is dead", q.dead); t = look(q.pos); act(t); check("cleared by hand", q.crop == "" and not q.dead, t.prompt)
	# out of season, cold, under a roof
	day_of(1); m.plant(q, "corn"); q.water = 1.0; hours(140.0); check("corn waits out the winter, dry or not", q.growth == 0.0 and not q.dead and q.health > 0.95)
	t = look(q.pos); check("...it says for what", String(t.prompt).contains("waiting for spring"), t.prompt)
	var cab: Dictionary = m.plots[1]; m._clear(cab); m.plant(cab, "cabbage"); cab.water = 1.0; day_of(1); hours(48.0); check("cabbage does not mind the snow", cab.growth > 0.4, "%.2f" % cab.growth)
	# rain
	day_of(2); m._clear(q); m.plant(q, "carrot"); q.water = 0.1; g.modules.weather.rain = 0.8; hours(1.0); g.modules.weather.rain = 0.0; check("rain waters the plots", q.water > 0.4, "%.2f" % q.water)
	# a week asleep in one go
	m._clear(q); m.plant(q, "wheat"); q.water = 1.0; g.game_min += 24.0 * 60.0; m.mod_process(0.016, 0.1, false); check("a day that passes all at once still counts", q.growth > 0.15 and q.water < 0.6, "%.2f" % q.growth)
	# zombies walk through
	day_of(2); m.tend(m.plots[4]); m._clear(m.plots[4]); m.plant(m.plots[4], "wheat"); m._clear(q); m.plant(q, "wheat"); q.growth = 0.6; q.water = 1.0; stand(home.x, home.y - 9.0)
	var z = g.zombies.spawn(q.pos.x, q.pos.z, 0); z.pos = Vector3(q.pos.x, q.pos.y, q.pos.z)
	for k in 60: m.mod_process(1.0 / 60.0, 0.0, false)
	var h1: float = q.health; check("a zombie in the wheat treads it down", h1 < 0.85 and h1 > 0.5, "%.2f" % h1)
	for k in 300: m.mod_process(1.0 / 60.0, 0.0, false)
	check("...until nothing is left", q.dead); var other: Dictionary = m.plots[4]; check("...and only there", not other.dead)
	g.zombies.clear()
	# the town's hands
	m.tend(q); check("tend clears and waters", q.crop == "" and q.water == 1.0 and q.weeds == 0.0); check("plant and harvest for the town", m.plant(q, "potato") and m.harvest(q).is_empty()); q.growth = 1.0; check("...gives {item: n}", int(m.harvest(q).get("potato", 0)) >= 4)
	for c in m.plots: c.water = 0.1
	m.water_area(m.plots[0].pos, 7.0); check("a sprinkler reaches seven metres", m.plots[0].water == 1.0)
	# what it costs
	for c in m.plots: m._clear(c); m.plant(c, "wheat")
	var t0 := Time.get_ticks_usec()
	for k in 600: g.game_min += 0.5; m.mod_process(1.0 / 60.0, 0.5, false)
	var ms := (Time.get_ticks_usec() - t0) / 600.0 / 1000.0; check("costs next to nothing", ms < 0.3, "%.3f ms a frame" % ms)
	ended = true

# ------------------------------------------------------------------ hens
func coop() -> void:
	give("plank", 20); give("nails", 24); give("rope", 4)
	day_of(2); g.game_min += 120.0; g.sky.set_time(10.0); m._last_min = g.game_min
	var c = put("chicken_coop", 1, 1); check("a coop goes up, three hens in it", c != null and m.coops.list.size() == 1 and m.coops.list[0].hens.size() == 3)
	if c == null: return
	put("farm_plot", 3, 3); put("workbench", -1, 3)
	var k = m.coops.list[0]; var wr := ""; var out := 0; var far := 0.0; var jump := 0.0; stand(home.x - 6.0, home.y - 6.0); var last := {}; var clips := {}
	for i in 60 * 90:
		if i == 60 * 40: stand(k.hens[0].pos.x + 0.6, k.hens[0].pos.z); p.speed = 4.0
		if i == 60 * 43: p.speed = 0.0
		m.coops.tick(1.0 / 60.0)
		for h in k.hens:
			clips[h.body.clip] = true
			if last.has(h): jump = maxf(jump, last[h].distance_to(h.pos))
			last[h] = h.pos
			if h.state in ["out", "flee"]:
				out += 1; far = maxf(far, Vector2(h.pos.x - k.at.x, h.pos.z - k.at.z).length()); var gy: float = W.ground_y(h.pos.x, h.pos.z, h.pos.y - 0.2)
				if absf(gy - h.pos.y) > 0.12: wr = "off the ground %.2f" % (h.pos.y - gy)
				for o in W.query(h.pos.x - 0.15, h.pos.z - 0.15, h.pos.x + 0.15, h.pos.z + 0.15):
					if "min" in o and o.solid and o.min.y < h.pos.y + 0.3 and o.max.y > h.pos.y + 0.22:
						var d := Vector2(h.pos.x - clampf(h.pos.x, o.min.x, o.max.x), h.pos.z - clampf(h.pos.z, o.min.z, o.max.z)).length()
						if d < 0.12: wr = "in a %s" % o.tag
	check("out in the morning, and about", out > 60 * 100 and clips.has("walk") and clips.has("peck"), str(clips.keys()))
	check("90 s: never in a wall, always on the ground", wr == "", wr); check("...no jumps", jump < 0.25, "%.2f m" % jump); check("...they run from you, and not off into the woods", clips.has("run") and far < 14.0, "%.1f m" % far)
	c.inv.add("wheat", 4); m.coops._lay(k, 12.5); check("three measures of wheat: four eggs", c.inv.count("egg") == 4 and c.inv.count("wheat") == 1, "%d" % c.inv.count("egg"))
	c.inv.stacks.clear(); m.coops._lay(k, 24.0); check("no feed, no eggs", c.inv.count("egg") == 0)
	c.inv.add("egg", 3); c.inv.add("corn", 2); stand(k.at.x + k.fwd.x * 1.9, k.at.z + k.fwd.z * 1.9); var e: Vector3 = p.eye(); var t: Dictionary = m.mod_interact(e, (k.at + Vector3(0, 0.8, 0) - e).normalized(), 2.6, INF)
	check("E takes the eggs", String(t.get("prompt", "")).contains("Take 3 eggs"), str(t.get("prompt"))); act(t); check("...into the pack", p.inv.count("egg") == 3 and c.inv.count("egg") == 0)
	stand(home.x - 6.0, home.y - 6.0); g.sky.set_time(23.0)
	for i in 60 * 80: m.coops.tick(1.0 / 60.0)
	check("at night they are all indoors", k.hens.all(func(h) -> bool: return h.state == "in"), str(k.hens.map(func(h): return h.state)))
	var sb = JSON.parse_string(JSON.stringify(b.mod_save())); b.clear(); check("gone with the coop", m.coops.list.is_empty())
	b.mod_load(sb); check("saved with its feed", m.coops.list.size() == 1 and m.coops.list[0].p.inv.count("corn") == 2)
	g.sky.set_time(10.0); ended = true

# ------------------------------------------------------------------ the lake
func fish() -> void:
	var f = m.fishing; var L: Dictionary = W.lake; var at := Vector2.ZERO; var yaw := 0.0
	for i in 72:
		var a := i * TAU / 72.0
		for r in range(int(L.r) + 12, int(L.r) - 14, -1):
			var x: float = L.x + cos(a) * r; var z: float = L.z + sin(a) * r
			if W.water_depth(x, z) > 0.0:
				if at == Vector2.ZERO and W.query(x + cos(a) * 2 - 1, z + sin(a) * 2 - 1, x + cos(a) * 2 + 1, z + sin(a) * 2 + 1).is_empty(): at = Vector2(x + cos(a) * 1.5, z + sin(a) * 1.5); yaw = atan2(cos(a), sin(a))
				break
	stand(at.x, at.y); p.yaw = yaw; p.pitch = -0.12
	var t: Dictionary = m.mod_interact(p.eye(), p.forward(), 2.6, INF); check("no rod, no fishing", t.is_empty())
	give("fishing_rod", 1); t = m.mod_interact(p.eye(), p.forward(), 2.6, INF); check("with a rod: cast", String(t.get("prompt", "")).contains("Cast"), str(t.get("prompt")))
	if t.is_empty(): return
	var step := func(n: int) -> void:
		for i in n: g.vm.update(1.0 / 60.0, Vector2.ZERO, 0.0, true); m.mod_process(1.0 / 60.0, 0.0, false)
	t.act.call(); check("the rod is in the hand and the hands are taken", f.busy() and m.mod_blocks_attack() and f.in_hand())
	step.call(90); check("the float is on the water", f.phase == "wait" and W.water_depth(f.bobber.x, f.bobber.z) > 0.4 and absf(f.bobber.y - L.level) < 0.2, f.phase)
	f.auto_hold = false; var n := 0
	while f.phase == "wait" and n < 60 * 25: step.call(1); n += 1
	check("a bite within twenty seconds", f.phase == "bite", "%.1f s" % (n / 60.0)); step.call(100); check("miss it and it is gone", f.phase == "wait")
	n = 0
	while f.phase == "wait" and n < 60 * 25: step.call(1); n += 1
	f._press(); check("strike", f.phase == "reel"); n = 0
	while f.phase == "reel" and n < 60 * 60: f.auto_hold = f.tension < 0.62; step.call(1); n += 1
	check("played with care the fish comes in", f.phase == "land", "%s after %.1f s" % [f.phase, n / 60.0]); step.call(120)
	check("a fish in the pack, the line put away", p.inv.count("raw_fish") >= 1 and not f.busy() and not m.mod_blocks_attack())
	var lost := 0; var won := 0
	for k in 12:
		f.cast(f.spot(p.eye(), p.forward())); step.call(70); f.phase = "bite"; f._press(); f.auto_hold = true; n = 0
		while f.phase == "reel" and n < 60 * 60: step.call(1); n += 1
		if f.phase == "land": won += 1; f.stop()
		else: lost += 1
	check("hauled in without a thought the line parts", lost >= 9, "%d of 12 lost" % lost)
	f.cast(f.spot(p.eye(), p.forward())); step.call(80); p.pos += Vector3(2, 0, 0); step.call(2); check("walking off ends it", not f.busy())
	f.auto_hold = null; stand(home.x, home.y); check("no casting on dry land", f.spot(p.eye(), p.forward()) == Vector3.INF)
	ended = true
