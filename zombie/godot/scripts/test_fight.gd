extends SceneTree
## Close quarters.  godot --headless --path . --fixed-fps 60 -s res://scripts/test_fight.gd
var game; var W; var ok := 0; var bad := 0; var f; var p; var zs
func _initialize() -> void: _run.call_deferred()
func check(what: String, v: bool, more = "") -> void:
	if v: ok += 1
	else: bad += 1
	print("  ok    " if v else "  FAIL  ", what, "" if v and str(more) == "" else "   " + str(more))
func wait(n: int) -> void: for i in n: await process_frame
func clear() -> void:
	for z in zs.list.duplicate(): z.pos = Vector3(380, 0, 380)
	f._drop(); f.told = true; p.stats.stamina = 100.0; p.pitch = 0.0; p.vel = Vector3.ZERO
## one of them, `ahead` metres before the player, turned `turn` from facing them
func put(ahead: float, turn := 0.0, type := 0):
	var at: Vector3 = p.pos + p.forward() * ahead; var z = zs.spawn(at.x, at.z, type); z.pos.y = p.pos.y; z.decay = 0.3; z.crawler = false; z.arm_loss_l = false; z.arm_loss_r = false; z.lying = false
	z.yaw = atan2(p.pos.x - at.x, p.pos.z - at.z) + turn; return z
func hold(id: String):
	for s in p.inv.stacks.duplicate(): if Items.def(s.id).has("weapon"): p.inv.remove_uid(int(s.uid), 1)
	if id == "": p.equipped = null; return
	p.inv.add(id, 1); p.equipped = int(p.inv.find(id).uid)
func _run() -> void:
	game = load("res://main.tscn").instantiate(); root.add_child(game); root.disable_3d = true
	while not game.booted: await process_frame
	W = root.get_node("WorldData"); game.new_game("police"); await wait(5); f = game.modules.sys_fight; p = game.player; zs = game.zombies; game.modules.sys_animals.debug_calm = true
	p.pos = Vector3(-170, 0, 150)
	for r in 60:
		var q := Vector3(-170 + (r % 8) * 5.0, 0, 130 + (r / 8) * 5.0)
		if W.query(q.x - 4, q.z - 4, q.x + 4, q.z + 4).is_empty(): p.pos = q; break
	p.pos.y = W.height_at(p.pos.x, p.pos.z); p.yaw = 0.0; await wait(20); clear(); hold("")
	print("- taken hold of")
	var z = put(0.8); f.take(z); await wait(20); check("it has hold", f.held == z and String(z.state) == "grab" and String(z.anim) == "grab"); check("the player cannot walk off", f.mod_blocks_control())
	var before: Vector3 = p.pos; var near := 9.0; var far := 0.0
	for i in 60: await process_frame; var d: float = Vector2(z.pos.x - p.pos.x, z.pos.z - p.pos.z).length(); near = minf(near, d); far = maxf(far, d)
	check("stays at arm's length", near > 0.55 and far < 0.95, "%.2f to %.2f m" % [near, far]); check("they stagger, no more", before.distance_to(p.pos) < 1.0, "%.2f m" % before.distance_to(p.pos))
	var hd: Dictionary = f.hands(); check("both hands are on it", hd.free and hd.l.distance_to(z.pos) < 1.6 and hd.l.distance_to(hd.r) < 0.3)
	var n := 0
	while f.held != null and n < 60: f.shove(); n += 1; await wait(8)
	check("pushed off by tapping", f.held == null and n >= 5 and n < 20, "%d pushes" % n); check("and on its back", String(z.state) in ["down", "stagger"], z.state); await wait(150)
	check("no second hold at once", not f.try_grab(z, true))
	print("- too slow")
	clear(); var body = game.modules.sys_body; var w0: int = p.stats.wounds().size() if p.stats.has_method("wounds") else -1; var h0: float = p.stats.health(); z = put(0.8); f.take(z); n = 0
	while f.bites == 0 and n < 600: await process_frame; n += 1
	check("it bites when nothing is done", f.bites == 1 and n > 120 and n < 260, "after %.1f s" % (n / 60.0)); check("that hurts, or the clothes took it", p.stats.health() < h0 or w0 == -1, "%.0f to %.0f" % [h0, p.stats.health()])
	print("- a knife"); clear(); hold("knife"); z = put(0.8); z.hp = 30.0; f.take(z); await wait(10); f.stab(); n = 0
	while f.held != null and n < 400:
		await process_frame; n += 1
		if n % 45 == 0: f.stab()
	check("the knife ends it", String(z.state) == "dead" and n < 260, "%.1f s" % (n / 60.0))
	print("- quietly"); clear(); z = put(1.3, PI); z.pause = 99.0; z.idle_act = &""; await wait(2); z.state = &"idle"; z.prey = null; z.alerted = 0.0
	check("its back is turned", f.can_take(z)); var t: Dictionary = f.mod_interact(p.eye(), p.forward(), 2.2, 9.0); check("and it is offered", t.get("prompt", "") == "Kill it quietly", t.get("prompt", ""))
	hold(""); check("not with bare hands", f.mod_interact(p.eye(), p.forward(), 2.2, 9.0).is_empty()); hold("knife"); var o = put(9.0, PI); o.pos.x += 4.0; o.state = &"idle"; o.pause = 99.0
	if not t.is_empty(): t.act.call(); await wait(30); check("a hand goes round it", not f.hands().is_empty()); await wait(60)
	check("dead", String(z.state) == "dead", z.state); check("nothing left behind", not f.busy() and not f.mod_blocks_control())
	clear(); z = put(1.3, 0.0); z.state = &"idle"; check("not from the front", not f.can_take(z))
	print("- on the ground"); clear(); hold("crowbar"); z = put(1.0); z.hp = 60.0; z.max_hp = 60.0; zs._knock_down(z, 1, &"chase"); await wait(20); p.pitch = -0.9
	t = f.mod_interact(p.eye(), p.forward(), 2.2, 9.0); check("one that lies can be finished", t.get("prompt", "") == "Finish it", "%s %s" % [z.state, z.pos.distance_to(p.pos)])
	if not t.is_empty(): t.act.call(); await wait(80)
	check("and is", String(z.state) == "dead", z.state); clear(); hold(""); z = put(1.0); z.hp = 60.0; z.max_hp = 60.0; zs._knock_down(z, 1, &"chase"); await wait(20); f.begin(z, "finish"); await wait(80); check("boots do it too", String(z.state) == "dead", z.state)
	print("- how often"); clear(); n = 0
	for i in 400:
		f._cd = 0.0; z = zs.list[-1]; z.pos = p.pos + p.forward(); z.state = &"chase"; z.crawler = false
		if f.try_grab(z, true): n += 1; f._drop(); zs.let_go(z)
	check("a hit in four or so becomes a hold", n > 60 and n < 150, "%d of 400" % n)
	var b = put(1.0, 0.0, 2); check("the big ones do not", not f.try_grab(b, true))
	print("fight: %d ok, %d bad" % [ok, bad]); quit(1 if bad else 0)
