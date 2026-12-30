extends "res://scripts/test_remains_shots.gd"
## Pictures of traps, the radio and people talking:  -s res://scripts/test_live_shots.gd -- --out=DIR --views=snare,box,fish,radio,talk

func _snare() -> void:
	var tr = game.modules.sys_trap; var at := open(1); stand(at + Vector3(0, 0, 1.35), at.y); aim(at); p.inv.add("snare", 1); await frames(20); tr.mod_use(p.inv.find("snare"), {"trap": "snare"}); await snap("ghost", 20); tr._stop()
	var t: Dictionary = tr._put("snare", at, 0.3); t.set = true; await snap("snare", 30); tr._hold(t, "rabbit"); t.set = false; t.at = game.game_min; await snap("snared", 30)

func _box() -> void:
	var tr = game.modules.sys_trap; var at := open(2); stand(at + Vector3(0.7, 0, 1.3), at.y); aim(at + Vector3(0, 0.15, 0)); var t: Dictionary = tr._put("box", at, 0.5); t.set = true; t.bait = "carrot"; tr._door(t); await snap("box", 30)
	t.set = false; t.at = game.game_min; tr._hold(t, "live"); await snap("box_live", 30)

func _fish() -> void:
	rem = game.modules.sys_remains; hour(11); var tr = game.modules.sys_trap; var lk: Dictionary = W.lake; var w := Vector3.ZERO
	for i in 400:
		var a := 2.2 + i * 0.05; var r: float = lk.r - i * 0.03; var q := Vector3(lk.x + cos(a) * r, 0, lk.z + sin(a) * r); q.y = W.height_at(q.x, q.z)
		if tr.fits("fish", q) == "" and W.water_depth(q.x, q.z) < 0.45: w = q; break
	var out := Vector3(w.x - lk.x, 0, w.z - lk.z).normalized(); var t: Dictionary = tr._put("fish", w, 0.6); t.set = true; t.n = 2; tr._hold(t, "fish"); stand(w + out * 1.5, w.y); aim(w + Vector3(0, 0.15, 0)); await snap("fish", 40)

func _radio() -> void:
	var at := open(3); stand(at, at.y); aim(at + Vector3(0, 1.0, -4.0)); game.game_min = 3 * 1440.0 + 18.6 * 60.0; var rad = game.modules.sys_radio; p.inv.add("radio", 1); var s = rad.radio(); s["dur"] = 64.0; s["freq"] = 91.3; s["vol"] = 0.7; rad.known = {"loop": true, "gold": true, "walt": true}
	rad.toggle(); rad.open(); await frames(150); await snap("radio", 6); rad.tune(91.6); await frames(100); await snap("radio_weak", 6); game.hud.close_window(); rad.tune(91.3); await frames(120); await snap("radio_air", 6)

func _talk() -> void:
	var at := open(0); var P = load("res://scripts/people.gd"); var rng := RandomNumberGenerator.new(); rng.seed = 11; var ppl = game.modules.sys_town.people; var A = P.make(rng, [], 5); var B = P.make(rng, [A.first], 5)
	var a = ppl.spawn(at + Vector3(-0.8, 0, 0), true, A); var b = ppl.spawn(at + Vector3(0.75, 0, 0.1), true, B); a.fixed = true; b.fixed = true; a.greet_t = 999.0; b.greet_t = 999.0; stand(at + Vector3(0.1, 0, 2.3), at.y); aim(at + Vector3(0, 1.45, 0)); await frames(20)
	a.chat = {"with": b.id, "t": 30.0, "lead": true}; b.chat = {"with": a.id, "t": 30.0, "lead": false}; await frames(100); await snap("talk", 4); stand(b.pos + Vector3(-0.55, 0, 0.75), at.y); aim(b.pos + Vector3(0, 1.55, 0)); b.fixed = true
	game.zombies.bodies.set_mouth(b.body, 0.0); await snap("lips_shut", 2)
	for i in 3:
		game.modules.voices.say(b, P.lines("greet")[i]); await frames(14 + i * 9); await snap("lips_%d" % i, 1)

## the dead at arm's length: with bare hands, with a knife; a quiet kill; one on the ground
func _put(type: int, ahead: float, turn: float):
	var at: Vector3 = p.pos + p.forward() * ahead; var z = game.zombies.spawn(at.x, at.z, type); z.pos.y = W.height_at(at.x, at.z); z.decay = 0.35; z.crawler = false; z.arm_loss_l = false; z.arm_loss_r = false; z.lying = false
	z.yaw = atan2(p.pos.x - at.x, p.pos.z - at.z) + turn; return z

func _grab() -> void:
	var at := open(0); var f = game.modules.sys_fight; f.told = true; stand(at, at.y); aim(at + Vector3(0, 1.5, -3)); await frames(20)
	var z = _put(0, 0.8, 0.0); await frames(6); f.take(z); await frames(40); f.push = 0.5; f.bite = 0.3; await snap("grab_0", 1); f.push = 0.4; f.bite = 0.2; await frames(14); f.push = 0.7; await snap("grab_1", 1)
	p.inv.add("knife", 1); p.equipped = int(p.inv.find("knife").uid); f.push = 0.4; f.bite = 0.2; await frames(12); f.push = 0.4; f.bite = 0.2; await frames(12); f.bite = 0.2; await snap("grab_knife", 1); f.push = 0.3; f.stab(); await frames(15); await snap("grab_stab", 1)
	f.held = null; z.pos = Vector3(380, 0, 380); f._drop(); stand(at, at.y); aim(at + Vector3(0, 1.5, -3)); z = _put(0, 1.2, PI); z.state = &"idle"; z.pause = 99.0; f.begin(z, "take"); await frames(24); await snap("quiet_0", 1); await frames(16); await snap("quiet_1", 1)
	await frames(80); z.pos = Vector3(380, 0, 380); stand(at, at.y); aim(at + Vector3(0, 0.2, -1.2)); z = _put(0, 1.1, 0.0); game.zombies._knock_down(z, 1, &"chase"); await frames(40); f.begin(z, "finish"); await frames(26); await snap("finish_0", 1); await frames(12); await snap("finish_1", 1)

func _mouth() -> void:
	var at := open(0); var P = load("res://scripts/people.gd"); var rng := RandomNumberGenerator.new(); var ppl = game.modules.sys_town.people
	for k in 2:
		rng.seed = 21 + k * 5; var r = ppl.spawn(at + Vector3(k * 3.0, 0, 0), true, P.make(rng, [], 5)); r.fixed = true; r.greet_t = 999.0; r.yaw = 0.0; await frames(30)
		stand(r.pos + Vector3(0.12, 0, 0.62), at.y); aim(r.pos + Vector3(0, 1.62, 0))
		for m in [0.0, 0.5, 1.0]: game.zombies.bodies.set_mouth(r.body, m); await snap("mouth_%d_%d" % [k, int(m * 10)], 3)

## the fire on the hill: piled, lit, with some of what it calls; and the title
func _beacon() -> void:
	var at := open(0); var st = game.modules.sys_story; st.step = 6; game.objective = 3; st.shown = 2; st._place(at); st.wood = 24; st._restack(); hour(17); stand(at + Vector3(1.4, 0, 5.2), at.y); aim(at + Vector3(0, 1.2, 0)); await snap("beacon_day", 30)
	hour(21); await frames(20); st.light(); await frames(120); await snap("beacon_lit", 2)
	for i in 7:
		var z = _put(0, 3.0, 0.0); z.pos = at + Vector3(-4.5 + i * 1.4, 0, -3.0 - (i % 3) * 1.3); z.pos.y = W.height_at(z.pos.x, z.pos.z); z.state = &"idle"; z.pause = 99.0; z.yaw = atan2(at.x - z.pos.x, at.z - z.pos.z)
	stand(at + Vector3(5.5, 0, 8.0), at.y); aim(at + Vector3(0, 1.5, 0)); await snap("beacon_dead", 10); st._show("REKINDLED", "The valley has a light in it", "Day 23   ·   14 people under one bell   ·   212 of the dead put down", 11.0); await frames(110); await snap("card", 1)

## bare pictures to paint the ones on people's walls from
func _walls() -> void:
	game.hud.visible = false; game.vm.visible = false; hour(16.5); var lk = W.lake
	for k in [["lake", Vector3(lk.x - lk.r - 9.0, 0, lk.z + 14.0), Vector3(lk.x + 20.0, lk.level + 7.0, lk.z - 20.0), 1.8], ["cabin", Vector3(-176 + 14.0, 0, -206 + 15.0), Vector3(-176, W.height_at(-176, -206) + 2.6, -206), 1.7], ["barn", Vector3(128 - 26.0, 0, -262 + 24.0), Vector3(128, W.height_at(128, -262) + 4.0, -262), 2.2], ["wood", Vector3(-150, 0, -120), Vector3(-190, W.height_at(-150, -120) + 7.0, -170), 1.7]]:
		var q: Vector3 = k[1]; stand(Vector3(q.x, W.height_at(q.x, q.z), q.z), W.height_at(q.x, q.z)); aim(k[2]); await snap("w_" + k[0], 40)
	var at := open(0); var P = load("res://scripts/people.gd"); var rng := RandomNumberGenerator.new(); var ppl = game.modules.sys_town.people; var on: Array = []
	for k in 6:
		rng.seed = 21 + k * 5; var r = ppl.spawn(at + Vector3(k * 3.0, 0, 0), true, P.make(rng, [], 5)); r.fixed = true; r.greet_t = 999.0; r.yaw = 0.0; on.append(r); await frames(30)
		stand(r.pos + Vector3(0.10, 0, 1.15), at.y); aim(r.pos + Vector3(0, 1.52, 0)); await snap("w_face%d" % k, 20)
	for k in 5: on[k + 1].pos = on[0].pos + Vector3([0.62, -0.6, 0.3, -0.3, 0.95][k], 0, [0.0, 0.05, -0.55, -0.5, -0.45][k])
	await frames(30); stand(on[0].pos + Vector3(0.1, 0, 2.5), at.y); aim(on[0].pos + Vector3(0.1, 1.35, 0)); await snap("w_group", 20)

## why the hills glow at night: the same view with one thing after another put out
func _night() -> void:
	var at := open(0); game.modules.sys_story._card.t = 0.0; hour(23); stand(at + Vector3(1.4, 0, 5.2), at.y); aim(at + Vector3(0, 1.6, 0)); var e: Environment = game.sky.env
	await snap("night_all", 40); e.volumetric_fog_enabled = e.volumetric_fog_enabled

## the opening as it plays, and a lesson
func _opening() -> void:
	game._new_from_setup({"occupation": "police"}); var st = game.modules.sys_start; var i := 0
	for at in [2.4, 11.2, 13.4, 16.2, 18.0, 21.2]:
		st._t = at - 0.1; for k in ["wind", "dog", "far", "breath", "creak", "scream", "breath2", "floor"]: st._did[k] = true
		await frames(5)
		await snap("open_%d" % i, 1); i += 1
	p = game.player; st.finish(); await frames(40); await snap("open_up", 1); game.modules.sys_story._card.t = 0.0; st._gap = 0.0; await frames(40); await snap("open_lesson", 1)

## the herd on the road from a house's corner; a car screaming; a camp from far off and near
func snap(name: String, n := 14) -> void:
	game.modules.sys_story._card.modulate.a = 0.0 if name != "card" else 1.0
	if settle > 0:                                          # the light and the mist remember what was drawn before: let them forget
		await frames(n); n = 0; root.disable_3d = false; RenderingServer.render_loop_enabled = true
		for i in settle: await process_frame
	await super(name, n)
var settle := 0

func _events() -> void:
	var ev = game.modules.sys_events; hour(17); settle = 24; game.zombies.clear(); ev.start_herd(0, 38); ev.herd.u = 262.0
	stand(Vector3(-84, 0, 4.0), W.ground_y(-84, 4.0)); await frames(30)
	for m in ev.herd.z: m[0].frozen = true
	await frames(60)
	for m in ev.herd.z: m[0].frozen = false; if not game.zombies._active.has(m[0]): game.zombies._active.append(m[0])
	await frames(40); var c := Vector3.ZERO; var k := 0
	for m in ev.herd.z: if m[0].state != &"dead": c += m[0].pos; k += 1
	c /= maxf(1.0, k); print("HERD at ", c, " n ", k, " player ", p.pos); aim(c + Vector3(0, 1.2, 0)); await snap("herd", 1); await frames(60); await snap("herd_near", 1)
	ev.herd = null; ev._murmur.stop(); game.zombies.clear(); hour(12); var at := open(0); ev.make_camp(at, "dead"); ev._smoke.restart(); await frames(30)
	stand(at + Vector3(3.0, 0, 3.6), at.y); aim(at + Vector3(0, 0.5, 0)); await snap("camp", 20)
	for z in game.zombies.list.duplicate(): game.zombies.remove(z)
	stand(at + Vector3(75, 0, 30), W.ground_y(at.x + 75, at.z + 30)); aim(at + Vector3(0, 24, 0)); await snap("camp_far", 10)
	ev._strike_camp(); hour(22); var car = null
	for q in game.modules.sys_vehicles.cars:
		if ev.armed(q): car = q; break
	var f := Vector3(sin(car.yaw), 0, cos(car.yaw)); var q: Vector3 = car.pos + f * 5.2 + Vector3(f.z, 0, -f.x) * 2.2; stand(q, W.ground_y(q.x, q.z)); aim(car.pos + Vector3(0, 0.7, 0)); settle = 40; await snap("alarm_off", 60); settle = 0; ev.sound_alarm(car, true); await frames(5)
	while fmod(ev._t, 0.9) > 0.1: await process_frame
	await snap("alarm", 1); print("ALARM on ", ev.alarm != null, " lamp ", ev._lamp.visible, " head ", car.model._head, " ok ", car.model._lamp_ok, " t ", fmod(ev._t, 0.9)); ev.stop_alarm()
