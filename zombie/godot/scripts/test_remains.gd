extends "res://scripts/test_home.gd"
## Headless test of what stays behind: blood that spreads, dries and is trodden about, bodies dragged, buried, burnt and
## saved, the smell of the dead worn as a coat, and the scent the dead follow.
##   godot --headless --fixed-fps 60 --path zombie/godot -s res://scripts/test_remains.gd

var rem
var st
var Z

func corpse(at: Vector3, seed := 5.0):
	var z = game.zombies.spawn(at.x, at.z, 0, 0, {"seed": seed, "decay": 0.3}); game.zombies.kill(z, Vector3(0, 0, 1)); return z

## open grass with nothing near it
func meadow(k := 0) -> Vector3:
	var sl = game.modules.sys_loot; var n := 0
	for i in 900:
		var a := i * 2.4; var r := 40.0 + i * 0.35; var x := -150.0 + cos(a) * r; var z := -180.0 + sin(a) * r
		if sl.clearing(x, z, 6.0) and not game._on_road(Vector3(x, 0, z)):
			if n == k: return Vector3(x, W.height_at(x, z), z)
			n += 1
	return Vector3.ZERO

func stand(at: Vector3) -> void:
	p.pos = Vector3(at.x, W.ground_y(at.x, at.z, at.y + 0.5), at.z); p.vel = Vector3.ZERO; p.fall_vel = 0.0; p.crouch = false; p.crouch_t = 0.0

## walk it there: the player set down every frame a little further on, as the legs would
func walk(to: Vector3, v := 1.6, back := false) -> void:
	for i in 3000:
		var d: Vector3 = to - p.pos; d.y = 0.0
		if d.length() < 0.06: return
		p.yaw = atan2(-d.x, -d.z) + (PI if back else 0.0)
		var q: Vector3 = p.pos + d.normalized() * minf(d.length(), v / 60.0); p.pos = Vector3(q.x, W.ground_y(q.x, q.z, p.pos.y + 0.4), q.z)
		p.stepped = i % 24 == 23; rem._tread(p, game.modules.get("weather")); p.stepped = false
		await process_frame

func _run() -> void:
	W = root.get_node("WorldData"); Z = load("res://scripts/zombies.gd")
	game = load("res://main.tscn").instantiate(); root.add_child(game)
	for i in 4000:
		await process_frame
		if game.state == "menu": break
	game.new_game("unemployed", {}); await frames(5); Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	p = game.player; p.inv.capacity = INF; home = game.modules.get("sys_home"); rem = game.modules.get("sys_remains"); ok("the module is there", rem != null)
	if rem == null: _end(); return
	st = rem.stains; calm(); game.zombies.set_process(false)
	for part in ["blood", "body", "fire", "coat", "scent", "save", "town"]:
		if only == "" or only == part: await call("_" + part)
	_end()

# ------------------------------------------------------------------
func _blood() -> void:
	var at := meadow(); stand(at + Vector3(4, 0, 0)); st.clear(); await frames(2)
	st.pool(at, 1.0, 3.0); ok("a pool", st.count() == 1); var s = st.list[0]; await wait(1.0); var early: float = st.xform(s).basis.x.length()
	await wait(4.0); var late: float = st.xform(s).basis.x.length(); ok("... that spreads", late > early * 1.1, "%.2f → %.2f" % [early, late])
	ok("... flat on the ground", absf(s.at.y - W.height_at(at.x, at.z)) < 0.03 and s.n.dot(W.normal_at(at.x, at.z)) > 0.99)
	var b: Basis = st.xform(s).basis; ok("... right way up", b.determinant() > 0.0 and b.y.normalized().dot(s.n) > 0.99)
	ok("it is wet underfoot", st.wet_at(at) > 0.8 and st.wet_at(at + Vector3(3, 0, 0)) == 0.0)
	# ---- trodden about
	var n0: int = st.count(); await walk(at); rem._foot = 1; p.stepped = true; rem._tread(p, null); p.stepped = false; ok("a boot comes up red", rem._soles > 0.5, "%.2f" % rem._soles)
	var from: Vector3 = p.pos; await walk(at + Vector3(0, 0, -9)); var prints: Array = st.list.filter(func(x) -> bool: return x != null and x.cell % 16 == 10)
	ok("... and leaves prints", prints.size() >= 5, str(prints.size()))
	ok("... fainter and fainter", prints.size() > 2 and prints[-1].left < prints[0].left * 0.8)
	ok("... left and right by turns", prints.any(func(x) -> bool: return x.cell >= 16) and prints.any(func(x) -> bool: return x.cell < 16))
	var toe: Vector3 = st.xform(prints[-1]).basis.z * -1.0; ok("... toes first", toe.normalized().dot(Vector3(0, 0, -1)) > 0.8, str(toe.normalized()))
	p.stepped = true; p.pos = at + Vector3(30, 0, 0); rem._last = p.pos; ok("bare feet leave bare prints", _bare(at)); p.stepped = false
	# ---- rain, time, a rag
	n0 = st.count(); st.clear(); st.pool(at, 1.0, 0.0); s = st.list[0]; s.out = true
	for i in 60: st.tick(0.1, 10.0, 0.0, false)
	ok("it dries in hours", s.wet < 0.05, "%.2f" % s.wet); ok("... and stays, in dry weather", st.list[0] != null and s.left > 0.9, "%.2f" % s.left)
	for i in 60: st.tick(0.1, 10.0, 1.0, false)
	ok("rain washes it away", st.count() == 0, "%.2f left" % s.left)
	# ---- indoors: against a wall, under a rag
	var f = null
	for x in home.fixtures:
		if x.kind == "table" and x.b > 0: f = x; break
	await face(f, Vector3(0, 0.7, 0)); st.clear(); var hit := {}; var dir := Vector3.ZERO
	for k in 16:
		dir = Vector3(cos(k * TAU / 16.0), 0, sin(k * TAU / 16.0)); hit = W.raycast(p.pos + Vector3(0, 1.4, 0), dir, 8.0)
		if hit.obj is Object and String(hit.obj.get("tag")) == "wall" and hit.t > 1.2: break
	var back: Vector3 = p.pos + Vector3(0, 1.4, 0) + dir * (hit.t - 1.0); var walls := 0
	for i in 12: st.spray(back, dir, 1.0)
	for q in st.list:
		if q != null and absf(q.n.y) < 0.2: walls += 1
	ok("a blow by a wall marks the wall", walls >= 3, "%d of %d" % [walls, st.count()])
	var off := 0
	for q in st.list:
		if q != null and absf(q.n.y) < 0.2 and absf(float(W.raycast(q.at + q.n * 0.2, -q.n, 0.4).t) - 0.2) > 0.03: off += 1
	ok("... flat against it", off == 0, str(off))
	st.clear(); var fl: Vector3 = p.pos + p.forward() * 0.1; st.pool(p.pos + Vector3(0.0, 0, 0.0), 0.8, 0.0); p.pitch = -1.35; p.inv.add("rag", 1); p.inv.stacks = p.inv.stacks.filter(func(q) -> bool: return not String(q.id) in ["water_bottle", "dirty_water"]); await frames(1); game.target = game._find_interact()
	ok("scrubbing wants water", act_off("Scrub") == "You need water for that", act_off("Scrub"))
	p.inv.add("dirty_water", 1); var a = act("Scrub"); ok("with it, it can be done", a != null and String(a.off) == "")
	if a != null: a.act.call(); await done(); ok("... and the floor is clean", st.count() == 0 and p.inv.count("empty_bottle") > 0, str(st.count()))
	# ---- the wounded
	st.clear(); stand(at); rem._last = p.pos; p.stats.add_wound("armL", "laceration", 4.0); p.stats.parts.armL.wounds[0].bleed = 1.4
	for i in 300:
		p.pos.x += 0.03; rem._bleed(p, 1.0 / 60.0); rem._last = p.pos
	ok("whoever bleeds leaves a trail", st.count() >= 4, str(st.count())); p.stats.parts.armL.wounds.clear(); calm()

func _bare(at: Vector3) -> bool:
	var was = p.worn.feet; p.worn.feet = null; rem._soles = 0.8; rem._tread(p, null); p.worn.feet = was; rem._soles = 0.0
	return st.list.any(func(x) -> bool: return x != null and x.cell % 16 == 11)

# ------------------------------------------------------------------
func _body() -> void:
	var at := meadow(1); calm(); st.clear(); stand(at + Vector3(0, 0, 1.6)); var z = corpse(at); await wait(5.0)
	ok("a dead one lies there", String(z.state) == "dead" and z.body >= 0)
	aim(rem._mid(z) + Vector3(0, 0.12, 0)); await frames(2); game.target = game._find_interact()
	ok("looking at it finds it", game.target != null and game.target.get("corpse") == z, str(game.target.get("title") if game.target != null else null))
	var l: Array = game.actions_for(game.target).map(func(x) -> String: return x.label); ok("search first, and the rest", l.size() >= 5 and String(l[0]).begins_with("Search"), str(l))
	var n0: int = p.inv.count("rag"); act("Cut the clothes").act.call(); await done(); ok("rags off its back", p.inv.count("rag") > n0); aim(rem._mid(z) + Vector3(0, 0.12, 0)); ok("... only once", act("Cut the clothes") == null)
	# ---- by the ankles
	act("Drag").act.call(); await done(); ok("held by the ankles", rem.drag == z); st.clear(); var a0: Vector3 = z.pos
	var way := Vector3(1, 0, 0)
	for i in 9: await walk(at + way * (i + 1.0), 0.9, true);
	ok("it comes along", z.pos.distance_to(p.pos) < 1.2 and z.pos.distance_to(a0) > 6.0, "%.2f" % z.pos.distance_to(p.pos))
	var mid: Vector3 = rem._mid(z); ok("... along the ground behind", rem._along(z).dot(-way) > 0.9 and absf(mid.y - W.height_at(mid.x, mid.z)) < 0.25, "%.2f / %.2f" % [rem._along(z).dot(-way), mid.y - W.height_at(mid.x, mid.z)])
	ok("... leaving a smear", st.list.filter(func(x) -> bool: return x != null and x.cell % 16 == 9).size() >= 6, str(st.count())); ok("... and it is heavy going", p.load_slow < 0.7, "%.2f" % p.load_slow)
	ok("both hands are full", rem.mod_blocks_attack()); var ev := InputEventKey.new(); ev.physical_keycode = KEY_E; ev.keycode = KEY_E; ev.pressed = true; ok("E lets go", rem.mod_input(ev) and rem.drag == null and p.load_slow == 1.0)
	# ---- round a house: never into a wall
	var hz = corpse(Vector3(-168, 0, -186), 9.0); await frames(3); var bad := 0; var worst := 0.0; stand(hz.pos); rem.drag = hz; hz.corpse_age = 100000.0
	var bx = null
	for o in W.query(-190, -210, -140, -160):
		if o is Object and o.get("tag") == "wall": bx = o; break
	if bx != null:
		var c := Vector3((bx.min.x + bx.max.x) * 0.5, 0, (bx.min.z + bx.max.z) * 0.5)
		for i in 400:
			var q := c + Vector3(cos(i * 0.016) * 9.0, 0, sin(i * 0.016) * 9.0); var r: Dictionary = W.resolve(Vector3(lerpf(p.pos.x, q.x, 0.03), p.pos.y, lerpf(p.pos.z, q.z, 0.03)), 0.3, 1.7); p.pos = Vector3(r.pos.x, W.ground_y(r.pos.x, r.pos.z, p.pos.y + 0.4), r.pos.z)
			rem.trail(hz, p.pos, 0.40); var hd: Vector3 = hz.pos + rem._along(hz) * 1.62 * hz.scale; var e: Dictionary = W.resolve(Vector3(hd.x, hz.pos.y + 0.05, hd.z), 0.1, 0.3)
			var push: float = Vector2(e.pos.x - hd.x, e.pos.z - hd.z).length(); worst = maxf(worst, push)
			if push > 0.12: bad += 1
	ok("its head keeps out of the walls", bx != null and bad < 8, "%d of 400, worst %.2f" % [bad, worst]); rem.let_go(); game.zombies.remove(hz)
	# ---- under the ground
	stand(z.pos + Vector3(0, 0, 1.5)); aim(rem._mid(z) + Vector3(0, 0.12, 0)); await frames(2); ok("burying wants a shovel", act_off("Bury") == "You need a shovel", act_off("Bury")); p.inv.add("shovel", 1); ok("... then it can be done", act_off("Bury") == "", act_off("Bury"))
	var g0: int = rem.graves.size(); act("Bury").act.call(); await done(40.0); ok("a grave, and nobody on it", rem.graves.size() == g0 + 1 and not game.zombies.list.has(z))
	ok("the loot of it went too", not game.modules.sys_loot.bodies.has(z))
	# ---- days
	var old = corpse(at + Vector3(0, 0, 6), 7.0); await frames(2); var d0: float = old.decay; stand(at + Vector3(0, 0, 9)); old.died_at -= 1440.0 * 3.0; old.age_at -= 1440.0 * 3.0
	for i in 200: game.zombies._think_corpse(old)
	ok("three days on it is still there, and worse", game.zombies.list.has(old) and old.decay > d0 + 0.5, "%.2f → %.2f" % [d0, old.decay]); old.corpse_age = 200.0; rem._fly_t = 0.0
	var noon: float = game.game_min; game.game_min = floorf(noon / 1440.0) * 1440.0 + 720.0; await frames(4); game.modules.weather.rain = 0.0; rem._fly_t = 0.0; game.sky.daylight = 1.0; rem._buzzing(0.1)
	ok("flies on it", rem._flies.multimesh.visible_instance_count > 4 or game.ambient_temp() <= 5.0, "%d at %.0f°" % [rem._flies.multimesh.visible_instance_count, game.ambient_temp()]); old.died_at -= 1440.0 * 9.0; stand(at + Vector3(0, 0, 60)); old.corpse_age = 1e6
	for i in 200:
		if game.zombies.list.has(old): game.zombies._think_corpse(old)
	await frames(3); ok("after a week the ground has it", not game.zombies.list.has(old))

# ------------------------------------------------------------------
func _fire() -> void:
	var at := meadow(2); calm(); st.clear(); var l: Array = []
	for i in 3: l.append(corpse(at + Vector3(i * 0.7, 0, 0), 11.0 + i))
	stand(at + Vector3(0.7, 0, 2.2)); await wait(4.0); aim(rem._mid(l[1]) + Vector3(0, 0.12, 0)); await frames(2); p.inv.stacks = p.inv.stacks.filter(func(q) -> bool: return not String(q.id) in ["lighter", "gas_can", "log"])
	ok("it takes a light", act_off("Burn").begins_with("You have nothing to light"), act_off("Burn")); p.inv.add("lighter", 1); ok("... and fuel", act_off("Burn").begins_with("You need a gas can"), act_off("Burn")); p.inv.add("gas_can", 1)
	var a = act("Burn"); ok("all three together", a != null and String(a.label) == "Burn all 3", str(a.label if a != null else null)); a.act.call(); await done(); stand(at + Vector3(0, 0, 9)); ok("the can is empty", p.inv.count("gas_can") == 0 and p.inv.count("gas_can_empty") == 1); ok("it burns", rem._fires.size() == 1 and not game.modules.sys_throw.fires.is_empty())
	await wait(20.0); ok("they blacken", l[0].charred > 0.3 and game.zombies.bodies.look_decay(l[0].body) > 1.2 if game.zombies.bodies.has_method("look_decay") else l[0].charred > 0.3, "%.2f" % l[0].charred)
	await wait(32.0); ok("ash is all there is", not game.zombies.list.has(l[0]) and not game.zombies.list.has(l[2]) and rem._fires.is_empty()); ok("... and a black patch", st.list.any(func(x) -> bool: return x != null and x.cell % 16 == 15) and rem.burnt.size() == 1 and rem.burnt[0][0].distance_to(l[1].pos) < 2.0); ok("nothing green is left on it", b_dirt(at + Vector3(0.7, 0, 0)) > 0.6, "%.2f" % b_dirt(at + Vector3(0.7, 0, 0)))

# ------------------------------------------------------------------
func _coat() -> void:
	var at := meadow(3); calm(); stand(at + Vector3(0, 0, 1.5)); var z = corpse(at, 21.0); await wait(3.0); rem.guts = 0.0
	var plain: Dictionary = _host(); aim(rem._mid(z) + Vector3(0, 0.12, 0)); await frames(2); act("Smear").act.call(); await done(); ok("covered in it", rem.guts > 0.95 and p.bloody > 0.9)
	var h := _host(); ok("the dead look past you", float(h.player_visibility) < float(plain.player_visibility) * 0.3 and float(h.player_smell) == 0.0, "%.2f → %.2f" % [plain.player_visibility, h.player_visibility])
	p.sprinting = true; ok("... unless you run", float(_host().player_visibility) == 1.0); p.sprinting = false
	var seen := 0; var seen0 := 0; var heard := 0          # quiet and covered in it; clean; covered in it, but with a cough
	for k in 3:
		rem.guts = 0.0 if k == 1 else 1.0; p.stats.cold = 0.0; p.stats.soothe_hrs = 1.0; game.loud_t = 0.0; game.zombies.clear(); p.crouch = false
		var zs: Array = []
		for i in 6:
			var q = game.zombies.spawn(p.pos.x + cos(i * 1.05) * 6.0, p.pos.z + sin(i * 1.05) * 6.0, 0, 0, {"seed": 30.0 + i, "decay": 0.4}); q.yaw = atan2(p.pos.x - q.pos.x, p.pos.z - q.pos.z); zs.append(q)
		if k == 2: await wait(0.4); game.modules.sys_body.body_event("cough")
		await wait(2.5)
		for q in zs:
			if String(q.state) in ["chase", "attack"]: 
				if k == 0: seen += 1
				elif k == 1: seen0 += 1
			if k == 2 and String(q.state) in ["chase", "attack", "investigate"]: heard += 1
		for k2 in p.stats.parts: p.stats.parts[k2].wounds.clear(); p.stats.parts[k2].hp = 100.0
	ok("among six of them", seen <= 1 and seen0 >= 4, "%d came with it on, %d without" % [seen, seen0]); ok("a cough gives you away", heard >= 4, "%d of 6" % heard); calm(); rem.guts = 0.5
	for i in 3: rem.mod_process(0.016, 40.0, false)
	ok("it wears off", rem.guts == 0.0)

func _host() -> Dictionary:
	var host := {"player_visibility": 1.0, "player_bleeding": true}; rem.mod_zombie_host(host); return host

# ------------------------------------------------------------------
func _scent() -> void:
	calm(); var at := meadow(4); stand(at); rem.guts = 0.0; rem.scent.clear(); rem._scent_from = Vector3.INF; p.stats.filth = 0.9; p.bloody = 1.0; ok("one smells after a week", rem.smell() > 0.6, "%.2f" % rem.smell())
	await walk(at + Vector3(0, 0, -40), 6.0); ok("a trail in the air", rem.scent.size() >= 10, str(rem.scent.size())); p.crouch = true; game.sky.daylight = 0.0
	var z = game.zombies.spawn(at.x, at.z - 3.0, 0, 0, {"seed": 41.0, "decay": 0.5}); z.yaw = PI * 0.5; var d0: float = z.pos.distance_to(p.pos); var got := false; z.scent_at = -1.0
	for i in 60 * 50:
		await process_frame; p.stats.hunger = 90.0
		if not game.zombies.list.has(z): break
		if String(z.state) == "investigate": got = true
		if z.pos.distance_to(p.pos) < 14.0: break
	ok("the dead pick it up", got); ok("... and follow it", z.pos.distance_to(p.pos) < d0 - 14.0, "%.1f → %.1f m, %s" % [d0, z.pos.distance_to(p.pos), z.state])
	p.crouch = false; p.stats.filth = 0.0; p.bloody = 0.0; ok("clean, there is next to nothing", rem.smell() < 0.2, "%.2f" % rem.smell()); calm()
	for i in 40: rem._leave_scent(p, 1.0, 1.0)
	ok("rain takes the trail", rem.scent.is_empty() or float(rem.scent[0][1]) < 0.35, "%s" % [rem.scent[0][1] if not rem.scent.is_empty() else 0])

# ------------------------------------------------------------------
func _save() -> void:
	calm(); st.clear(); var at := meadow(5); stand(at + Vector3(0, 0, 3)); var z = corpse(at, 51.0); await wait(3.0); st.pool(at, 1.0, 0.0); rem._grave(at + Vector3(3, 0, 0), 0.4); rem.guts = 0.4
	game.modules.sys_loot.search(z) if false else null; z.set_meta("cut", true); var n: int = st.count(); var g: int = rem.graves.size(); rem.char_ground(z.pos + Vector3(20, 0, 0), 1.5); n = st.count(); var bn: int = rem.burnt.size(); var pos: Vector3 = z.pos; var al: Vector3 = rem._along(z); var look: int = z.death_style
	var d = JSON.parse_string(JSON.stringify(rem.mod_save())); ok("a save is plain data", d is Dictionary)
	game.zombies.clear(); st.clear(); rem.mod_load(d); rem.mod_started(false); await frames(4)
	var b: Array = game.zombies.list.filter(func(x) -> bool: return String(x.state) == "dead"); ok("the body lies where it lay", b.size() == 1 and b[0].pos.distance_to(pos) < 0.05 and rem._along(b[0]).dot(al) > 0.98 and b[0].death_style == look, "%d" % b.size())
	ok("... and is drawn, and does not get up", b.size() == 1 and b[0].body >= 0 and String(b[0].state) == "dead"); await wait(1.0); ok("... even after a while", b.size() == 1 and String(b[0].state) == "dead" and b[0].pos.distance_to(pos) < 0.05)
	ok("its clothes are still gone", b.size() == 1 and b[0].get_meta("cut", false)); ok("the blood, the grave, the coat", st.count() == n and rem.graves.size() == g and rem.burnt.size() == bn and absf(rem.guts - 0.4) < 0.02, "%d/%d %d/%d %.2f" % [st.count(), n, rem.graves.size(), g, rem.guts]); rem.guts = 0.0
	ok("loot can still find it", game.modules.sys_loot.bodies.has(b[0]) if b.size() == 1 else false)

# ------------------------------------------------------------------
func _town() -> void:
	calm(); st.clear(); var town = game.modules.get("sys_town")
	if town == null: return
	rem.pit = Vector3.INF; ok("nothing to do without a town", rem._in_town().is_empty())

## how bare the ground has been made at a spot
func b_dirt(at: Vector3) -> float:
	var img: Image = game.modules.sys_build._splat_img
	if img == null: return 0.0
	var px: float = WorldData_SIZE / img.get_width(); return img.get_pixel(int((at.x + WorldData_SIZE * 0.5) / px), int((at.z + WorldData_SIZE * 0.5) / px)).g
const WorldData_SIZE := 800.0
