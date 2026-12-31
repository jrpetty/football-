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
	print("- the swing in the hand and the one that counts"); clear(); hold("bat"); p.pitch = 0.0; await wait(50); var vm = game.vm; var moves: Array = []; var late := 0.0; var air := 0.0
	for i in 3:
		z = put(1.2); z.hp = 500.0; z.max_hp = 500.0; p.stats.stamina = 100.0; game._start_swing(p.equipped_stack()); moves.append(String(vm.move)); var blown := -1.0; var hp0: float = z.hp; var u := -1.0; n = 0
		while game.swing_timer > 0.0 and n < 200:
			await process_frame; n += 1; z.pos = p.pos + p.forward() * 1.2
			if blown < 0.0 and game._whoosh == "": blown = game.swing_timer - game.swing_hit_at
			if u < 0.0 and z.hp < hp0: u = 1.0 - vm.swing_t / vm.swing_dur
		late = maxf(late, absf(u - 0.42)); air = maxf(air, absf(blown - 0.09)); await wait(2)
	check("three blows, three different ones", moves[0] != moves[1] and moves[1] != moves[2], moves); check("it hurts when it arrives", late < 0.05, "%.3f of a blow off" % late); check("the air is heard just before", air < 0.03, "%.3f s off" % air)
	await wait(60); clear(); hold("bat"); await wait(50); game.vm._since = 9.0; z = put(1.2); z.hp = 900.0; z.max_hp = 900.0; game._start_swing(p.equipped_stack()); var bl: Vector3 = game.vm.blow(); check("the first comes from the right", bl.x < -0.5, "%s %s" % [game.vm.move, bl])
	while not game.swing_hit_done: await process_frame
	await wait(12); var off: Vector3 = Basis(Vector3.UP, -p.yaw) * (z.pos - p.pos); check("and sends them to the left", off.x < -0.02, "%.2f m" % off.x); await wait(60)
	check("and the bat is home again", not vm.swinging()); clear(); p.pitch = -0.95; p.stats.stamina = 100.0; game._start_swing(p.equipped_stack()); check("looking down it comes from above", String(vm.move) in ["chop", "slam"], vm.move)
	await wait(80); p.pitch = 0.0; hold("bat"); await wait(50); game._shove(); check("a shove is a shove", String(vm.move).begins_with("shove"), vm.move); await wait(60)
	for id in ["axe", "sledgehammer", "pickaxe", "shovel", "knife", "machete", "hammer", "crowbar", "pipe", "bat_nails", "flashlight", "spear", "steel_axe"]:
		hold(id); await wait(40); z = put(1.2); z.hp = 900.0; z.max_hp = 900.0; p.stats.stamina = 100.0; game._start_swing(p.equipped_stack()); var hp1: float = z.hp; n = 0
		while game.swing_timer > 0.0 and n < 240: await process_frame; n += 1; z.pos = p.pos + p.forward() * 1.2
		check("%s lands" % id, z.hp < hp1, vm.move); clear()
	print("- what it leaves on them"); hold("bat"); await wait(40); z = put(1.2); z.hp = 900.0; z.max_hp = 900.0; p.stats.stamina = 100.0; game._start_swing(p.equipped_stack()); await wait(70)
	var bat: Dictionary = p.equipped_stack(); var red: float = float(bat.get("gore", 0.0)); check("a bat that hit somebody is bloody", red > 0.1 and vm.gore > 0.1, "%.2f" % red)
	var again := Inventory.new(); again.load_rows(JSON.parse_string(JSON.stringify(p.inv.to_rows()))); check("and still is after a save", absf(float(again.find("bat").get("gore", 0.0)) - red) < 0.001); clear()
	p.bloody = 0.0; await wait(3); check("until it is washed", float(bat.get("gore", 0.0)) < red); hold(""); await wait(40); var threw: Array = []
	for i in 4: p.stats.stamina = 100.0; game._start_swing(null); threw.append(int(vm.punch)); await wait(32)
	check("left, right, and round the side", threw == [0, 1, 2, 0], threw)
	print("- where it goes in"); clear(); z = put(1.2); p.pitch = 0.0; var w1: Vector3 = game._wound_at(z, p.eye(), p.forward(), true, false); check("the head is at the head", w1.y - z.pos.y > 1.4 and w1.y - z.pos.y < 1.7 and Vector2(w1.x - z.pos.x, w1.z - z.pos.z).length() < 0.3, w1 - z.pos)
	p.pitch = -0.9; w1 = game._wound_at(z, p.eye(), p.forward(), false, true); check("one that lies bleeds on the ground", w1.y - z.pos.y < 0.3 and Vector2(w1.x - p.pos.x, w1.z - p.pos.z).length() < 1.8, w1 - p.pos); p.pitch = 0.0
	z.state = &"chase"; z.hp = 100.0; p.stats.stamina = 100.0; game.shove_cd = 0.0; var hp2: float = z.hp; game._shove(); check("a shove is not felt at once", z.hp == hp2); await wait(16); check("but when the hands are there", z.hp < hp2); await wait(40)
	print("- what is dropped"); hold(""); var pile := Inventory.new(); pile.add("log", 4); pile.add("canned_beans", 2); pile.add("hammer", 1); var dr: Dictionary = game.world.drop_items(p.pos + Vector3(0, 0, 2), pile, "Bag"); await wait(2)
	check("is seen as what it is", dr.node.get_child_count() == 6, "%d things" % dr.node.get_child_count()); dr.inv.remove("log", 4); game.world.lay_out(dr); await wait(2); check("and what is taken is gone", dr.node.get_child_count() == 3, "%d things" % dr.node.get_child_count())
	game.world.remove_drop(dr)
	print("fight: %d ok, %d bad" % [ok, bad]); quit(1 if bad else 0)
