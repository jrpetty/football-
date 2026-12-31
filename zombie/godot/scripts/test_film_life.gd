extends "res://scripts/test_live_shots.gd"
## The film's takes of the woods, the streets and the houses. See test_film_rig.gd.
const Rig := preload("res://scripts/test_film_rig.gd")
var _rig = null
func rig(): 
	if _rig == null: _rig = Rig.new(self, game, out)
	return _rig

## a house with a sofa, a lamp on something with drawers and a front door that can be walked to it from the street
func pick_house():
	var R = rig(); var pick = null
	for g in home.dress.gear:
		if g.k != "table_lamp" or g.f.cont == null or g.f.b == 0: continue
		var sofa = home.fix_named("sofa", g.f.b); if sofa == null or sofa.pos.distance_to(g.f.pos) > 6.5 or W.blocked(sofa.pos + Vector3(0, 1.5, 0), g.f.pos + Vector3(0, 1.5, 0)): continue
		var spot: Vector3 = g.f.pos + g.f.basis.z.normalized() * (g.f.size.z * 0.5 + 0.62)
		for d in game.world.doors.values():
			if int(d.data.building) != g.f.b or d.locked: continue
			var n := Vector3(0, 0, 1) if d.data.axis == "x" else Vector3(1, 0, 0); var c := Vector3(d.data.cx, d.data.y, d.data.cz)
			for s in [1.0, -1.0]:
				var o: Vector3 = c + n * s * 7.5; var y: float = W.ground_y(o.x, o.z, c.y + 0.5); o.y = y
				if not W.floor_at(o.x, o.z).is_empty() or W.floor_at(c.x - n.x * s, c.z - n.z * s).is_empty(): continue
				var l: Array = R.way(o, spot, 0.3)
				if l.is_empty(): continue
				var len: float = R.length(l); var score := absf(len - 13.0) + (4.0 if g.f.kind != "dresser" else 0.0)
				if pick == null or score < pick.score: pick = {"score": score, "g": g, "sofa": sofa, "door": d, "c": c, "n": n * s, "o": o, "way": l, "spot": spot, "len": len}
	return pick

## dusk, a house, a torch, a dresser, and somebody at the door
func _house() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(20.1); var pick = pick_house()
	if pick == null: print("no house for it"); return
	print("HOUSE ", pick.g.f.b, " on foot %.1f m, %s" % [pick.len, pick.g.f.kind]); var k: Dictionary = pick; var f = k.g.f
	for l in home.lights.lamps: if l.b == f.b: l.on = false
	home.lights.changed(); home.lights.breakers[f.b].off = false; home.grid_on = true
	var box: Inventory = game.world.container_inv(f.cont); box.stacks.clear(); f.cont["searched"] = false
	for e in [["canned_beans", 2], ["bandage", 3], ["ammo_9mm", 14], ["painkillers", 1], ["wool_socks", 1]]: box.add(e[0], e[1])
	p.inv.stacks.clear(); R.equip("bat"); for e in [["flashlight", 1], ["battery", 2], ["water_bottle", 1], ["rag", 3]]: p.inv.add(e[0], e[1])
	stand(k.o, k.o.y); p.yaw = atan2(k.n.x, k.n.z); p.pitch = -0.03; p.stats.stamina = 100.0
	await R.frames(60)
	var porch: Vector3 = k.c + k.n * 1.05; var inside: Array = R.way(porch, k.spot, 0.3)
	await R.roll("house", true); await R.sec(0.4)
	await R.go(R.way(k.o, porch, 0.25)); R.aim_at = k.c + Vector3(0, 1.15, 0); await R.sec(0.45); await R.tap("interact"); await R.sec(0.55)
	await R.tap("flashlight"); await R.sec(0.35)
	# in, and a look round the room
	var stop := 0; for i in inside.size(): if inside[i].distance_to(k.sofa.pos) > 2.4 and not W.floor_at(inside[i].x, inside[i].z).is_empty() and not W.blocked(inside[i] + Vector3(0, 1.5, 0), k.sofa.pos + Vector3(0, 1.2, 0)): stop = i; break
	R.soft = 0.42; await R.go(inside.slice(0, stop + 1)); R.aim_at = k.sofa.at(Vector3(0, 1.25, 0)); await R.sec(1.7)
	await R.go(inside.slice(stop)); R.soft = 0.3
	R.aim_at = f.at(k.g.l.origin + Vector3(0, 0.25, 0)) if f.has_method("at") else f.pos + Vector3(0, 1.0, 0); await R.sec(0.9); print("   target ", game.target.get("title", game.target.get("label", "")) if game.target != null else "none"); await R.tap("interact"); await R.sec(0.8)
	R.aim_at = f.at(Vector3(0, f.size.y * 0.55, f.size.z * 0.5)); await R.sec(0.7); print("   target ", game.target.get("title", game.target.get("label", "")) if game.target != null else "none"); await R.tap("interact"); await R.sec(1.9)
	print("   window ", game.hud.is_open()); await R.sec(0.9); await R.tap("take_all"); await R.sec(0.6)
	# meanwhile
	var from: Vector3 = porch; for i in inside: if i.distance_to(k.spot) > 3.4: from = i
	var z = game.zombies.spawn(from.x, from.z, 0); z.pos = from; z.decay = 0.3; z.crawler = false; z.alerted = 20.0; z.last_seen = p.pos; game.zombies._set_state(z, &"chase")
	root.get_node("Sfx").play("zombie_alert", {"pos": from + Vector3(0, 1.5, 0)})
	if game.hud.is_open(): await R.tap("inventory")
	await R.sec(0.25); R.soft = 0.2; await R.fight(z, 9.0); await R.sec(1.6); R.cut()


## walking out of the trees to the water, first light
func _lake() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(7.1); R.clear_hands(); var lk: Dictionary = W.lake; var a := Vector3(-181, 0, 164)
	var to := Vector3(lk.x, 0, lk.z) - a; to.y = 0.0; to = to.normalized(); R.stand(a); var look := a + to * 60.0; look.y = p.eye().y - 1.5; R.face(look); await R.frames(40)
	R.soft = 0.8; await R.roll("lake"); await R.go([a + to * 7.0], func() -> Vector3: return look, 2.6); await R.sec(0.9); R.cut()

## down the street at the end of the afternoon, some of them already out
func _street() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(18.4); R.clear_hands(); R.equip("axe"); var a := Vector3(-128, 0, 1.6); R.stand(a, 3.5); var look := Vector3(-60, p.eye().y - 0.5, 0.0); R.face(look)
	for q in [Vector3(-103, 3.5, 3.0), Vector3(-97, 3.5, -2.4), Vector3(-88, 3.5, 1.2), Vector3(-84, 3.5, -5.0), Vector3(-80, 3.5, 4.4), Vector3(-108, 3.5, -5.5)]: var z = R.dead_at(q, 0, false); z.yaw = q.x * 1.7
	await R.frames(60); R.soft = 0.8; await R.roll("street"); await R.go([a + Vector3(14.0, 0, 0)], func() -> Vector3: return look, 3.3); R.cut()

## an axe, a wood at dusk and three of them
func _brawl() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(18.6); var at := open(0); hour(18.6); R.clear_hands(); R.equip("axe"); p.stats.stamina = 100.0; R.stand(at); R.face(at + Vector3(0, 1.4, -8)); await R.frames(20)
	var them: Array = []; for q in [Vector3(0.3, 0, -4.2), Vector3(-1.9, 0, -6.6), Vector3(1.6, 0, -8.4)]: them.append(R.dead_at(at + q))
	R.soft = 0.16; await R.roll("brawl"); await R.brawl(them, 4.0); await R.sec(0.2); R.cut()

## a bat and four of them in the middle of the day
func _bats() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(14.0); R.clear_hands(); R.equip("bat"); p.stats.stamina = 100.0; var at := Vector3(-100, 3.5, 0.6); R.stand(at, 3.5); R.face(at + Vector3(8, 1.4, 0)); await R.frames(20)
	var them: Array = []; for q in [Vector3(3.2, 0, 0.3), Vector3(6.4, 0, -1.6), Vector3(9.2, 0, 1.4)]: them.append(R.dead_at(at + q))
	R.soft = 0.16; await R.roll("bats"); await R.sec(0.5); await R.brawl(them, 9.0, true); await R.sec(0.8); R.cut()

## one after another, each with something else in the hand: a sledgehammer, a machete, an axe, and nothing
func _arsenal() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(16.2); R.clear_hands(); p.stats.stamina = 100.0; var at := Vector3(-100, 3.5, 0.6); R.stand(at, 3.5); R.face(at + Vector3(8, 1.4, 0)); await R.frames(20); R.soft = 0.16; var first := true
	for id in ["sledgehammer", "machete", "axe", ""]:
		if id == "": R.clear_hands()
		else: R.equip(id)
		p.stats.stamina = 100.0; p.bloody = 0.0; game.zombies.clear(); R.stand(at, 3.5); var them: Array = [R.dead_at(at + Vector3(2.7, 0, 0.1))]
		if id != "sledgehammer": them.append(R.dead_at(at + Vector3(4.6, 0, -0.5)))
		for z in them: z.hp = z.max_hp * (1.0 if id != "" else 0.6)
		R.aim_at = null; R.face(them[0].pos + Vector3(0, 1.4, 0)); await R.frames(14 if first else 8)
		await R.roll("arsenal_" + (id if id != "" else "fists")); await R.sec(0.25); await R.brawl(them, 3.4); await R.sec(0.3); R.cut(); first = false

## the broken ends of a tree: a stump, the butt of the trunk, both at once
func _butt() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(15.0); R.clear_hands(); var at := open(0); var tree = null
	for c in W.query(at.x - 40, at.z - 40, at.x + 40, at.z + 40): if c is WorldData.Circle and String(c.kind) == "tree" and (tree == null or Vector2(c.x - at.x, c.z - at.z).length() < Vector2(tree.x - at.x, tree.z - at.z).length()): tree = c
	var i := int(tree.ref); var t: Vector3 = game.world.veg_pos(i); var d: Vector3 = at - t; d.y = 0.0; d = d.normalized(); var side := d.cross(Vector3.UP)
	game.world.felling.cut(i, t + d * float(tree.r) + Vector3(0, 1.1, 0), t + d * 3.0, 1.0); game.world.felling.fell(i, -d); R.stand(t + d * 2.2); await R.frames(170)
	R.face(t + Vector3(0, 0.9, 0)); await R.roll("butt"); await R.sec(0.14); R.stand(t + side * 3.4 + d * 0.4); R.face(t + Vector3(0, 0.6, 0) - d * 0.8); await R.sec(0.14); R.stand(t + side * 1.6 + d * 0.9); R.face(t - d * 1.4 + Vector3(0, 0.3, 0)); await R.sec(0.14); R.cut()

## how blood looks on a weapon and on the hands, under the open sky
func _stained() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(14.0); R.clear_hands(); R.equip("bat"); var at := Vector3(-100, 3.5, 0.6); R.stand(at, 3.5); R.face(at + Vector3(8, 1.0, 0)); await R.frames(20); await R.roll("stained")
	for k in [0.2, 0.5, 1.0]: p.inv.find("bat")["gore"] = k; p.bloody = k; await R.sec(0.2)
	R.cut()

## the sledgehammer: slow, so it has to start before they are there
func _sledge() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(16.2); R.clear_hands(); R.equip("sledgehammer"); p.stats.stamina = 100.0; var at := Vector3(-100, 3.5, 0.6); R.stand(at, 3.5); R.face(at + Vector3(8, 1.4, 0)); await R.frames(20); R.soft = 0.16
	var them: Array = [R.dead_at(at + Vector3(3.4, 0, 0.1)), R.dead_at(at + Vector3(6.2, 0, -0.6))]; await R.roll("sledge"); await R.sec(0.2); await R.brawl(them, 4.4, false, 2.15); await R.sec(0.3); R.cut()

## a tree cut down
func _fell() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(15.0); R.clear_hands(); p.stats.stamina = 100.0; var at := open(0); var tree = null
	for c in W.query(at.x - 40, at.z - 40, at.x + 40, at.z + 40): if c is WorldData.Circle and String(c.kind) == "tree" and (tree == null or Vector2(c.x - at.x, c.z - at.z).length() < Vector2(tree.x - at.x, tree.z - at.z).length()): tree = c
	if tree == null: print("   nobody grew a tree here"); return
	R.equip("axe"); var t := Vector3(tree.x, 0, tree.z); var d: Vector3 = (at - t); d.y = 0.0; R.stand(t + d.normalized() * (float(tree.r) + 1.0)); t.y = p.pos.y; R.face(t + Vector3(0, 1.25, 0)); game.world.veg_hp[int(tree.ref)] = 60.0; await R.frames(20)
	await R.roll("fell"); await R.sec(0.3); R.key("attack", true); var n := 0
	while not game.world.veg_dead.has(int(tree.ref)) and n < 260: await R.step(); n += 1
	R.key("attack", false); R.soft = 0.5; await R.sec(0.5); R.aim_at = t + Vector3(0, 9.0, 0) - d.normalized() * 3.0; await R.sec(1.6); R.aim_at = t - d.normalized() * 9.0 + Vector3(0, 1.6, 0); await R.sec(3.6); R.aim_at = t - d.normalized() * 1.2 + Vector3(0, 0.5, 0); await R.sec(1.8); R.cut()

## an axe in a tree, a crowbar on a wall
func _tools() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(14.0); R.clear_hands(); p.stats.stamina = 100.0; var at := open(0); var tree = null
	for c in W.query(at.x - 25, at.z - 25, at.x + 25, at.z + 25): if c is WorldData.Circle and String(c.kind) == "tree" and (tree == null or Vector2(c.x - at.x, c.z - at.z).length() < Vector2(tree.x - at.x, tree.z - at.z).length()): tree = c
	if tree == null: print("   nobody grew a tree here"); return
	R.equip("axe"); var t := Vector3(tree.x, 0, tree.z); var d: Vector3 = (at - t); d.y = 0.0; R.stand(t + d.normalized() * (float(tree.r) + 1.0)); t.y = p.pos.y; R.face(t + Vector3(0, 1.2, 0)); await R.frames(20)
	await R.roll("tools"); await R.sec(0.3); R.key("attack", true); await R.sec(3.4); R.key("attack", false); await R.sec(0.4)
	R.equip("crowbar"); await R.sec(0.7); R.key("attack", true); await R.sec(2.2); R.key("attack", false); await R.sec(0.4)
	R.equip("knife"); await R.sec(0.6); R.key("attack", true); await R.sec(1.4); R.key("attack", false); R.key("sprint", true); R.cut()

## a pistol in a dark street
func _guns() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(21.4); R.clear_hands(); p.inv.add("ammo_9mm", 90); p.inv.add("flashlight", 1); p.inv.add("battery", 2); R.equip("pistol"); p.inv.find("pistol")["ammo"] = 15
	var a := Vector3(-100, 3.5, 0.6); R.stand(a, 3.5); R.face(a + Vector3(12, 1.4, 0)); await R.frames(20); await R.tap("flashlight"); var them: Array = []
	for q in [Vector3(8.5, 0, 0.4), Vector3(11.0, 0, -1.8), Vector3(12.5, 0, 2.2), Vector3(15.0, 0, -0.4), Vector3(17, 0, 1.4), Vector3(19, 0, -2.6), Vector3(21, 0, 0.6)]: them.append(R.dead_at(a + q))
	R.soft = 0.09; await R.roll("guns"); await R.shoot(them, 7.0 if R.with_hud else 4.0); await R.sec(0.3); R.cut()

## it has you by the coat
func _seized() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); var at := open(0); hour(19.0); R.clear_hands(); R.equip("knife"); var f = game.modules.sys_fight; f.told = true; R.stand(at); R.face(at + Vector3(0, 1.45, -4)); await R.frames(20)
	var z = R.dead_at(at + Vector3(0.1, 0, -1.7)); R.aim_at = func() -> Vector3: return R._head(z) + Vector3(0, 0.08, 0)
	await R.roll("seized"); await R.sec(0.35)
	if f.held == null: f.take(z)
	R.tick = func(dt: float) -> void: if f.held != null: f.push = minf(f.push + dt * 0.10, 0.9); f.bite = minf(f.bite, 0.35 + 0.1 * sin(R._t * 5.0))
	await R.sec(2.3); R.tick = Callable(); print("   held ", f.held != null, " push ", f.push); f.push = 0.99; for i in 8: await R.tap("attack", 0.06)
	await R.sec(1.2); R.cut()

## forty of them on the road
func _herd() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(18.3); R.clear_hands(); var ev = game.modules.sys_events; ev.start_herd(0, 40); ev.herd.u = 262.0
	R.stand(Vector3(-84, 0, 5.0), 3.5); await R.frames(40)
	for m in ev.herd.z: if not game.zombies._active.has(m[0]): game.zombies._active.append(m[0])
	await R.frames(20); var c := Vector3.ZERO; for m in ev.herd.z: c += m[0].pos
	c /= ev.herd.z.size(); c.y = W.ground_y(c.x, c.z, 4.0); print("   herd ", c, " u ", ev.herd.u)
	await R.fly("herd", c + Vector3(20.0, 0.9, 2.6), c + Vector3(0, 1.3, 0), c + Vector3(18.5, 1.5, -0.6), c + Vector3(3, 1.4, 0), 2.8, 40.0); ev.herd = null; ev._murmur.stop()

## deer at the edge of the trees
func _deer() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(7.6); var A = game.modules.sys_animals; var at := open(0); hour(7.6); R.clear_hands(); A.clear(); A.spawn_herd(at.x, at.z); R.stand(at + Vector3(0, 0, 44)); await R.frames(120)
	var c := Vector3.ZERO; var n := 0
	for a in A.list: c += a.pos; n += 1
	c /= maxf(1.0, n); print("   deer ", n, " at ", c); var d := (p.pos - c).normalized() as Vector3
	await R.fly("deer", c + d * 9.5 + Vector3(0, 1.7, 0), c + Vector3(0, 0.8, 0), c + d * 8.0 + d.cross(Vector3.UP) * 1.5 + Vector3(0, 1.6, 0), c + Vector3(0, 0.9, 0), 2.6, 38.0)

## the fire on the hill, and what comes to it
func _pyre() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); var at := open(0); var st = game.modules.sys_story; st.step = 6; game.objective = 3; st.shown = 2; st._place(at); st.wood = 24; st._restack(); hour(20.9); R.clear_hands(); R.stand(at + Vector3(5.5, 0, 8.0)); await R.frames(20); st.light(); await R.frames(60)
	for i in 9: var z = R.dead_at(at + Vector3(-5.5 + i * 1.4, 0, -3.4 - (i % 3) * 1.4), 0, false); z.state = &"idle"; z.pause = 99.0; z.yaw = atan2(at.x - z.pos.x, at.z - z.pos.z)
	root.disable_3d = false; RenderingServer.render_loop_enabled = true; await R.frames(10)
	await R.fly("pyre", at + Vector3(4.0, 1.7, 7.0), at + Vector3(0, 1.9, 0), at + Vector3(8.5, 4.2, 14.0), at + Vector3(0, 3.6, -2.0), 5.7, 58.0)

## aiming down the pistol, a row of tries
func _ads() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); var at := open(0); hour(11.0); R.clear_hands(); p.inv.add("ammo_9mm", 90); R.equip("pistol"); p.inv.find("pistol")["ammo"] = 15; R.stand(at); R.face(at + Vector3(0, 1.4, -8)); root.disable_3d = false
	for i in 20: await process_frame
	R.key("aim", true)
	for i in 4:
		game.vm.aim_out = [0.32, 0.42, 0.52, 0.60][i]
		root.disable_3d = true
		for q in 40: await process_frame
		root.disable_3d = false
		for q in 4: await process_frame
		await RenderingServer.frame_post_draw; root.get_texture().get_image().save_jpg("%s/ads_%d.jpg" % [out, i])
	R.key("aim", false)

## in through the door by torchlight
func _torch() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); hour(20.1); var k: Dictionary = pick_house()
	for l in home.lights.lamps: if l.b == k.g.f.b: l.on = false
	home.lights.changed(); R.clear_hands(); R.equip("bat"); p.inv.add("flashlight", 1); p.inv.add("battery", 2); var inside: Array = R.way(k.c + k.n * 1.05, k.spot, 0.3); game.world.set_door(k.door, true); game.world.apply_door(k.door)
	R.stand(k.c + k.n * 1.5, k.c.y); R.face(k.c - k.n * 3.0 + Vector3(0, 1.4, 0)); await R.tap("flashlight"); await R.frames(20); var stop := 0
	for i in inside.size(): if inside[i].distance_to(k.sofa.pos) > 2.4 and not W.floor_at(inside[i].x, inside[i].z).is_empty() and not W.blocked(inside[i] + Vector3(0, 1.5, 0), k.sofa.pos + Vector3(0, 1.2, 0)): stop = i; break
	R.soft = 0.55; await R.roll("torch"); await R.go(inside.slice(0, stop + 1), null, 3.0); R.aim_at = k.sofa.at(Vector3(0, 1.25, 0)); await R.sec(1.6); R.cut()

## what is in the hands goes away while they search, and comes back
func _rummage() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); var at := open(0); hour(11.0); R.clear_hands(); R.equip("bat"); R.stand(at); R.face(at + Vector3(0, 1.0, -4)); await R.frames(30); game.start_action("Searching a dresser", 1.0, func() -> void: pass)
	for i in 48:
		root.disable_3d = i % 4 != 0
		await process_frame
		if i % 4 == 0: await RenderingServer.frame_post_draw; root.get_texture().get_image().save_jpg("%s/rum_%02d.jpg" % [out, i])
