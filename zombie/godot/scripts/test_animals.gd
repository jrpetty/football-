extends SceneTree
## Wildlife: do they keep out of trees, walls and water, keep their feet on the ground, get away, get caught, bite,
## and survive a save. Run: godot --headless --fixed-fps 60 --path . -s res://scripts/test_animals.gd [-- part]
## part = ground | hunt | wolves (all by default)

var ok := 0
var bad := 0
var g
var m
var p
var W
var ended := false

func check(name: String, cond: bool, more := "") -> void:
	if cond: ok += 1
	else: bad += 1
	print("%s  %s%s" % ["PASS" if cond else "FAIL", name, "" if more == "" else "  (" + more + ")"])

func _initialize() -> void: _go()

## what is wrong with where this body is, worked out afresh from the world's own colliders ("" = nothing)
func wrong(a) -> String:
	var s: float = a.scale; var h: float = float(a.spec.h) * s
	if absf(a.pos.y - W.height_at(a.pos.x, a.pos.z)) > 0.02: return "off the ground by %.2f" % (a.pos.y - W.height_at(a.pos.x, a.pos.z))
	if W.ground_y(a.pos.x, a.pos.z, a.pos.y + 0.5) > a.pos.y + 0.06: return "under a floor"
	if W.water_depth(a.pos.x, a.pos.z) > 0.05: return "in the lake"
	for c in a.spec.circles:
		var x: float = a.pos.x + sin(a.yaw) * float(c[0]) * s; var z: float = a.pos.z + cos(a.yaw) * float(c[0]) * s; var r: float = float(c[1]) * s
		for o in W.query(x - r, z - r, x + r, z + r):
			if "min" in o:
				if not o.solid or o.min.y > a.pos.y + h or o.max.y < a.pos.y + 0.15: continue
				var d := Vector2(x - clampf(x, o.min.x, o.max.x), z - clampf(z, o.min.z, o.max.z)).length()
				if d < r - 0.03: return "in a box (%s) by %.2f" % [o.tag, r - d]
			else:
				if a.pos.y > o.y1 or a.pos.y + h < o.y0: continue
				var d2 := Vector2(x - o.x, z - o.z).length()
				if d2 < r + o.r - 0.03: return "in a %s by %.2f" % [o.kind, r + o.r - d2]
	return ""

func quiet_world() -> void:
	g.zombies.director_enabled = false; g.zombies.clear()

## run the wildlife alone, `secs` of it, checking every body on every step
func run(secs: float, each := Callable(), dt := 1.0 / 60.0) -> Dictionary:
	var out := {"wrong": "", "jump": 0.0, "stuck": 0, "worst": 0.0}
	var last := {}; var slow := {}
	var n := int(secs / dt)
	for i in n:
		if each.is_valid(): each.call(i * dt)
		m.mod_process(dt, dt * 0.5, false)
		for a in m.list:
			if a.pos.distance_squared_to(p.pos) > 46000.0: last.erase(a.id); continue
			var q := wrong(a)
			if q != "" and out.wrong == "": out.wrong = "%s %d %s in state %s at %.1f, %.1f" % [a.kind, a.id, q, a.state, a.pos.x, a.pos.z]
			if last.has(a.id): out.jump = maxf(out.jump, last[a.id].distance_to(a.pos) - (0.02 if a.pos.distance_to(p.pos) < 60.0 else 2.4))
			last[a.id] = a.pos
			if not a.dead and a.want > 0.5 and a.act == "":
				var w = slow.get(a.id, [a.pos, 0.0])
				if w[0].distance_to(a.pos) > 0.8: w = [a.pos, 0.0]
				w[1] += dt; slow[a.id] = w
				if w[1] > 9.0: out.stuck += 1; out.worst = maxf(out.worst, w[1]); slow.erase(a.id); print("   stuck: %s %s at %.1f, %.1f  want %.1f speed %.2f yaw %.2f to %.2f by %.2f way %.1f clear %.1f / %.1f" % [a.kind, a.state, a.pos.x, a.pos.z, a.want, a.speed, a.yaw, a.head_yaw, a.steer, a.way_t, m._clear(a, a.yaw, 9.0), m._clear(a, a.steer, 9.0)])
			else: slow.erase(a.id)
	return out

func put_player(x: float, z: float) -> void:
	p.pos = Vector3(x, W.ground_y(x, z), z); p.vel = Vector3.ZERO; p.noise = 0.0; g.loud_t = 0.0

func wipe() -> void:
	m.clear(); m._refill = 1e9; m.birds._new_t = 1e9

func _go() -> void:
	var part := ""
	for a in OS.get_cmdline_user_args(): part = a
	g = load("res://main.tscn").instantiate(); root.add_child(g)
	while not g.booted: await process_frame
	g.new_game("police"); await process_frame
	W = root.get_node("WorldData"); m = g.modules.get("sys_animals"); p = g.player
	if m == null: print("FAIL  the module loads"); quit(1); return
	m.rng.seed = 11; quiet_world(); g.set_process(false)
	for q in ["ground", "hunt", "wolves"]:
		if part in ["", q]: ended = false; call(q); check("(%s ran to its end)" % q, ended)
	print("==== %d passed, %d failed ====" % [ok, bad]); quit(1 if bad > 0 else 0)

# ------------------------------------------------------------------ where they stand and walk
func ground() -> void:
	m.clear(); m.populate()
	check("the valley is stocked", m.list.size() >= 40 and m.count("deer") > 8 and m.count("rabbit") > 8, "%d: %d deer, %d rabbits, %d wolves" % [m.list.size(), m.count("deer"), m.count("rabbit"), m.count("wolf")])
	var w := ""; var town := 0
	for a in m.list:
		if wrong(a) != "": w = wrong(a)
		if m.in_town(a.pos.x, a.pos.z, 20.0): town += 1
	check("everything starts somewhere it fits", w == "" and town == 0, w)
	# a long walk through the woods, setting things off
	var from := Vector2(-168, -196); var to := Vector2(200, 260)
	var r := run(100.0, func(t: float) -> void:
		var q := from.lerp(to, t / 100.0) if t < 100.0 else to
		p.pos = Vector3(q.x, W.ground_y(q.x, q.y), q.y); p.noise = 9.0 if fmod(t, 12.0) < 6.0 else 2.0; p.crouch = fmod(t, 20.0) > 14.0)
	check("100 s across the valley: nobody in a trunk, wall, floor or water", r.wrong == "", r.wrong)
	check("...nobody jumps", r.jump < 0.35, "%.2f m" % r.jump)
	check("...nobody stands running against something", r.stuck <= 1, str(r.stuck))
	# hounded round the houses, in thick forest and along the shore
	p.crouch = false
	for site in [["among the houses", -40.0, 40.0], ["at the lake", -172.0, 205.0], ["in the forest", 300.0, -300.0]]:
		wipe(); put_player(site[1], site[2])
		for i in 14:
			var an := i * 0.9; m.spawn("deer" if i % 3 else ("wolf" if i % 2 else "rabbit"), site[1] + cos(an) * (6 + i), site[2] + sin(an) * (6 + i))
		m.debug_calm = true
		var n0: int = m.list.size()
		var rr := run(24.0, func(t: float) -> void:
			if int(t * 60.0) % 100 == 0:
				for a in m.list: m._bolt(a, a.pos + Vector3(m.rng.randf_range(-6, 6), 0, m.rng.randf_range(-6, 6))); a.wait = 20.0)
		check("driven about %s: %d of them, never inside anything" % [site[0], n0], n0 >= 6 and rr.wrong == "", rr.wrong)
		check("...and none stuck", rr.stuck <= 1, str(rr.stuck))
	m.debug_calm = false
	# something is built on top of a deer: it must come out
	wipe(); put_player(-168, -196)
	var a = m.spawn("deer", 250, 250); put_player(250, 235); m.debug_calm = true
	run(2.0)
	var b = W.add_box(a.pos + Vector3(0.9, -1, -1.5), a.pos + Vector3(1.4, 2, 1.5), "test")
	m._bolt(a, a.pos + Vector3(-3, 0, 0)); var r3 := run(5.0)
	check("a wall put up beside a fleeing deer is gone round", r3.wrong == "" and r3.stuck == 0, r3.wrong)
	W.remove_box(b); m.debug_calm = false
	# crows
	wipe(); put_player(-168, -196)
	var q: Vector2 = m.birds._spot(Vector2(-168, -196), 25, 60)
	var f = m.birds.spawn_flock(q.x, q.y, 5)
	put_player(q.x + 24.0, q.y); run(3.0)
	check("crows feed while you keep away", not f.air and f.list.size() >= 3, str(f.list.size()))
	var low := [INF, 0.0, INF]
	put_player(q.x + 5.0, q.y); var from2 := Vector3(q.x, 0, q.y)
	var each := func(_t: float) -> void:
		for c in f.list:
			low[0] = minf(low[0], c.pos.y - W.height_at(c.pos.x, c.pos.z)); low[1] = maxf(low[1], c.pos.y - W.height_at(c.pos.x, c.pos.z))
	run(4.0, each)
	check("...and lift off when you come near", f.air and low[1] > 8.0, "%.1f m up" % low[1])
	f.leave = false; put_player(q.x + 30.0, q.y); run(30.0, each)
	check("...then settle again, never below the ground", low[0] > -0.02 and not f.air and Vector3(f.at.x, 0, f.at.y).distance_to(from2) > 30.0, "%.2f, in the air %s" % [low[0], f.air])
	# what it costs
	m.clear(); m._refill = 1e9; m.rng.seed = 4; m.populate(); put_player(150, 220)
	var near := 0
	for x in m.list:
		if x.pos.distance_to(p.pos) < 160.0: near += 1
	for i in 12: m.spawn("deer", 150 + cos(i) * 30, 220 + sin(i) * 30)
	var t0 := Time.get_ticks_usec()
	for i in 600: m.mod_process(1.0 / 60.0, 0.01, false)
	var ms := (Time.get_ticks_usec() - t0) / 600000.0
	check("cost with %d animals about" % (near + 12), ms < 1.5, "%.2f ms a frame" % ms)
	ended = true

# ------------------------------------------------------------------ hunting
func hunt() -> void:
	wipe(); put_player(250, 250); m.debug_calm = false; p.crouch = false; p.noise = 1.0
	var herd = m.spawn_herd(250, 212)
	check("a herd stands together", herd.members.size() >= 2, str(herd.members.size()))
	var far0: float = herd.members[0].pos.distance_to(p.pos)
	p.crouch = true; var calm := run(6.0)
	var fled := 0
	for a in herd.members: fled += 1 if a.state == "flee" else 0
	check("crouched at %d m you are not noticed" % int(far0), fled == 0 and calm.wrong == "", calm.wrong)
	p.crouch = false; put_player(250, 224); p.sprinting = true; p.noise = 14.0
	run(9.0); p.sprinting = false
	var near := INF; var spread := 0.0
	for a in herd.members:
		near = minf(near, a.pos.distance_to(p.pos))
		for b in herd.members: spread = maxf(spread, a.pos.distance_to(b.pos))
	check("run at them and the whole herd is off", near > 38.0, "%.0f m away" % near)
	check("...and stays a herd", spread < 40.0, "%.0f m across" % spread)
	# a shot
	wipe(); var d = m.spawn("deer", 250, 236); m.debug_calm = true; put_player(250, 250); run(0.5)
	var eye: Vector3 = p.pos + Vector3(0, 1.6, 0)
	var body: Vector3 = d.pos + Vector3(0, 0.8 * d.scale, 0)
	var hit: Dictionary = m.mod_shot(eye, (body - eye).normalized(), 60.0)
	check("a bullet finds a deer", not hit.is_empty() and absf(float(hit.t) - eye.distance_to(body)) < 0.7)
	check("...and a miss does not", m.mod_shot(eye, (body + Vector3(0, 2.2, 0) - eye).normalized(), 60.0).is_empty())
	hit.hit.call(30.0, (body - eye).normalized())
	check("hurt, it bolts and bleeds", d.state == "flee" and d.bleed > 0.0 and d.hp == 60.0)
	var r := run(3.0)
	check("...bleeding as it goes", d.hp < 59.0 and r.wrong == "", "%.0f" % d.hp)
	d.hp = 20.0; var ko: bool = m.damage(d, 30.0, Vector3(0, 0, -1), "player")
	run(3.0)
	check("a second shot drops it", ko and d.dead and d.body.clip == "die" and d.body.done)
	# butchering
	var side := Vector2(1.4, 0)
	for i in 16:
		var q := Vector2.from_angle(i * TAU / 16.0) * 1.4
		if absf(W.ground_y(d.pos.x + q.x, d.pos.z + q.y) - d.pos.y) < absf(W.ground_y(d.pos.x + side.x, d.pos.z + side.y) - d.pos.y): side = q
	put_player(d.pos.x + side.x, d.pos.z + side.y); eye = p.pos + Vector3(0, 1.6, 0); var f: Vector3 = (d.pos + Vector3(0, 0.2, 0) - eye).normalized()
	for id in ["knife", "machete"]:
		while p.inv.count(id) > 0: p.inv.remove(id, 1)
	var it: Dictionary = m.mod_interact(eye, f, 2.6, INF)
	check("without a knife it says so", not it.is_empty() and String(it.prompt).contains("need a knife"), String(it.get("prompt", "")))
	p.inv.add("knife", 1); it = m.mod_interact(eye, f, 2.6, INF)
	check("with one you can butcher it", String(it.get("prompt", "")).contains("Butcher the deer"), String(it.get("prompt", "")))
	var meat: int = p.inv.count("raw_meat"); var hide: int = p.inv.count("hide")
	it.act.call(); check("it takes a while", g.action != null and float(g.action.dur) == 7.0)
	for i in 72: g._update_action(0.1)
	check("meat and hide", p.inv.count("raw_meat") == meat + 4 and p.inv.count("hide") == hide + 2)
	check("only once", m.mod_interact(eye, f, 2.6, INF).is_empty())
	run(35.0); check("what is left is gone after a while", not (d in m.list))
	# a rabbit, the dead, and wolves after a deer
	wipe(); var rb = m.spawn("rabbit", 250, 246); m.debug_calm = false; put_player(250, 250); run(3.0)
	check("a rabbit is away before you reach it", rb.pos.distance_to(p.pos) > 8.0, "%.0f m" % rb.pos.distance_to(p.pos))
	wipe(); m.debug_calm = true; var d2 = m.spawn("deer", 250, 230); var z = g.zombies.spawn(250, 236, 0)
	run(4.0)
	check("a deer keeps away from the dead", d2.pos.distance_to(z.pos) > 15.0, "%.0f m" % d2.pos.distance_to(z.pos))
	g.zombies.clear(); wipe()
	var pack = m.spawn_pack(250, 215); m.spawn_herd(250, 185); pack.hunger = 0.9; run(75.0)
	var dead := 0
	for a in m.list: dead += 1 if a.dead else 0
	check("a hungry pack runs down a deer or gives up", dead > 0 or pack.hunger < 0.6, "%d killed, %s" % [dead, pack.mode])
	ended = true

# ------------------------------------------------------------------ wolves
func wounds() -> int:
	var n := 0
	for k in p.stats.parts: n += p.stats.parts[k].wounds.size()
	return n

func wolves() -> void:
	wipe(); m.debug_calm = false; put_player(250, 250); p.crouch = false; p.noise = 2.0
	g.game_min = 23.0 * 60.0; g.sky.set_time(23.0); p.stats.knox_infected = false
	var pack = m.spawn_pack(250, 215); pack.hunger = 0.8
	var before := wounds(); var seen := {}; var close := [INF]
	var r := run(60.0, func(_t: float) -> void:
		seen[pack.mode] = true
		for a in pack.members:
			seen[a.state] = true
			for c in a.spec.circles: close[0] = minf(close[0], Vector2(a.pos.x + sin(a.yaw) * c[0] * a.scale - p.pos.x, a.pos.z + cos(a.yaw) * c[0] * a.scale - p.pos.z).length() - c[1] * a.scale)
		p.vel = Vector3.ZERO
		if g.state != "play": g.state = "play")
	check("at night a hungry pack comes for you", seen.has("stalk") and seen.has("attack"), str(seen.keys()))
	check("...circles, runs in, and draws off again", seen.has("circle") and seen.has("lunge") and seen.has("retreat"))
	check("...and bites", wounds() > before, "%d wounds" % (wounds() - before))
	check("a bite does not carry the grey fever", not p.stats.knox_infected)
	check("nobody walks into anything, or into you", r.wrong == "" and close[0] > 0.12, "%s closest %.2f" % [r.wrong, close[0]])
	# hitting back
	wipe(); pack = m.spawn_pack(250, 215); pack.hunger = 0.8; put_player(250, 250)
	var hits := [0]; var cd := [0.0]; var gone := [INF]
	run(120.0, func(t: float) -> void:
		cd[0] -= 1.0 / 60.0
		if cd[0] <= 0.0:
			for a in pack.members:
				if a.dead: continue
				var to: Vector3 = a.pos - p.pos; to.y = 0.0
				if to.length() < 1.9 and m.mod_melee(p.pos + Vector3(0, 1.5, 0), to.normalized(), 1.5, 28.0, null): hits[0] += 1; cd[0] = 0.8; break
		if pack.mode == "flee" and gone[0] == INF: gone[0] = t)
	check("swing at them and they feel it", hits[0] >= 2, str(hits[0]))
	check("...until they have had enough", gone[0] < 120.0 or _alive(pack) == 0, "broke off after %.0f s, %d hits" % [gone[0], hits[0]])
	# by day and fed they warn first
	wipe(); g.game_min = 12.0 * 60.0; g.sky.set_time(12.0); pack = m.spawn_pack(250, 243); pack.hunger = 0.0; put_player(250, 250); seen = {}
	run(6.0, func(_t: float) -> void: seen[pack.mode] = true)
	check("by day, fed, they threaten before they bite", seen.has("warn") and not seen.has("stalk"), str(seen.keys()))
	# a save and back
	wipe(); m.rng.seed = 3; m.populate(); m.damage(m.list[0], 999.0, Vector3.FORWARD, "player"); m.list[3].hp = 7.0
	var rows: Array = []
	for a in m.list: rows.append([a.kind, a.model, Vector2(a.pos.x, a.pos.z), a.dead, a.hp])
	var s = JSON.parse_string(JSON.stringify(m.mod_save())); m.clear()
	m.mod_load(s); m.mod_started(false)
	var same: bool = m.list.size() == rows.size()
	for i in mini(rows.size(), m.list.size()):
		var a = m.list[i]; same = same and a.kind == rows[i][0] and a.model == rows[i][1] and Vector2(a.pos.x, a.pos.z).distance_to(rows[i][2]) < 0.02 and a.dead == rows[i][3] and absf(a.hp - rows[i][4]) < 0.06
	check("saved and loaded, all %d are where they were" % rows.size(), same)
	var rr := run(2.0); check("...and carry on", rr.wrong == "", rr.wrong)
	m.mod_load(null); m.mod_started(false); check("a save from before there were animals gets them", m.list.size() > 30, str(m.list.size()))
	ended = true

func _alive(pk) -> int:
	var n := 0
	for a in pk.members: n += 0 if a.dead else 1
	return n
