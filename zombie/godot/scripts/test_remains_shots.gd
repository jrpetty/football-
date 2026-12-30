extends "res://scripts/test_home_shots.gd"
## Pictures of what stays behind:  -s res://scripts/test_remains_shots.gd -- --out=DIR --views=yard,drag,fire,grave,room,snow
var rem

func corpse(at: Vector3, style: int, seed: float, yaw := 0.0, decay := 0.3, days := 0.0):
	var z = game.zombies.spawn(at.x, at.z, 0, 0, {"seed": seed, "decay": decay}); z.yaw = yaw; game.zombies.kill(z, Vector3(0, 0, 1)); z.death_style = style; z.anim = StringName("death_%d" % style); z.anim_v = 1.0; z.state_t = 9.0
	z.died_at -= days * 1440.0; z.corpse_age = days * 1440.0
	if z.body >= 0: game.zombies.bodies.remove_body(z.body); z.body = -1
	return z

func open(k := 0) -> Vector3:
	rem = game.modules.sys_remains; hour(11); var sl = game.modules.sys_loot; var n := 0
	for i in 900:
		var a := i * 2.4; var r := 40.0 + i * 0.35; var x := -150.0 + cos(a) * r; var z := -180.0 + sin(a) * r
		if sl.clearing(x, z, 6.0) and not game._on_road(Vector3(x, 0, z)):
			if n == k: return Vector3(x, W.height_at(x, z), z)
			n += 1
	return Vector3.ZERO

func road() -> Vector3:
	rem = game.modules.sys_remains; hour(11)
	for i in 4000:
		var a := i * 2.4; var r := 4.0 + i * 0.05; var x := -168.0 + cos(a) * r; var z := -186.0 + sin(a) * r
		if game._on_road(Vector3(x, 0, z)) and game._on_road(Vector3(x + 2, 0, z)) and game._on_road(Vector3(x - 2, 0, z)) and W.query(x - 5, z - 5, x + 5, z + 5).is_empty(): return Vector3(x, W.height_at(x, z), z)
	return open()

## three dead in the road, blood under and round them, and somebody walked through it
func _yard() -> void:
	var at := road(); var st = rem.stains; stand(at + Vector3(0, 0, 3.4), at.y); var l: Array = [corpse(at + Vector3(-1.4, 0, 0.3), 0, 5.0, 0.6), corpse(at + Vector3(0.6, 0, -0.8), 1, 9.0, 2.2), corpse(at + Vector3(2.0, 0, 0.8), 2, 14.0, 1.0)]
	await frames(20)
	for z in l: st.pool(rem._mid(z), 1.2, 0.0)
	for i in 5: st.spray(at + Vector3(0.6, 1.4, -0.8), Vector3(randf_range(-1, 1), -0.2, randf_range(-1, 1)), 1.0)
	for i in 9: rem._foot = -rem._foot; st.floor_put(10, at + Vector3(-0.6 + 0.10 * rem._foot, 0, 1.0 - i * 0.55), Vector2(0.325, 0.325), Vector3(0, 0, -1), 0.0, 0.7, pow(0.86, i), rem._foot < 0)
	aim(at + Vector3(0.2, 0.0, 0)); await snap("yard", 30); aim(rem._mid(l[1])); stand(rem._mid(l[1]) + Vector3(0.4, 0, 1.4), at.y); aim(rem._mid(l[1])); await snap("yard_near", 10)

func _drag() -> void:
	var at := open(1); var z = corpse(at, 1, 9.0, 0.0); stand(at + Vector3(0, 0, 1.0), at.y); aim(at); await frames(30); rem.lift(z); rem.drag = z; await frames(60)
	for i in 160: p.pos.z += 0.02; p.pos.y = W.height_at(p.pos.x, p.pos.z); await frames(1)
	aim(rem._mid(z)); p.pitch = -0.72; await snap("drag", 30); p.pitch = -0.35; await snap("drag_level", 6); rem.let_go(); await frames(50); stand(z.pos + Vector3(1.6, 0, 0.2), at.y); aim(rem._mid(z)); await snap("laid", 40)
	var f = corpse(at + Vector3(4, 0, 0), 0, 20.0, 0.0); stand(at + Vector3(4, 0, -1.6), at.y); await frames(20); rem.lift(f); rem.drag = f; await frames(60)
	for i in 100: p.pos.z -= 0.02; p.pos.y = W.height_at(p.pos.x, p.pos.z); await frames(1)
	aim(rem._mid(f)); p.pitch = -0.72; await snap("drag_front", 20); rem.let_go()

func _fire() -> void:
	var at := open(2); for i in 4: corpse(at + Vector3(i * 0.55 - 0.8, 0, (i % 2) * 0.5), [0, 1, 4, 3][i], 11.0 + i, i * 1.3)
	stand(at + Vector3(0.0, 0, 4.0), at.y); aim(at + Vector3(0, 0.4, 0)); await frames(20); rem.burn_at(at); await frames(420); await snap("fire", 30); await frames(840); await snap("fire_late", 10); stand(at + Vector3(0.0, 0, 2.2), at.y); aim(at); await frames(700)
	var n := 0
	while not rem._fires.is_empty() and n < 3000: await frames(10); n += 10
	await snap("ash", 20)

func _ashes() -> void:
	var at := open(2); stand(at + Vector3(0.0, 0, 2.2), at.y); aim(at); rem.char_ground(at, 1.9)
	for o in [Vector3(-0.5, 0, 0), Vector3(0.6, 0, 0.3), Vector3(0.1, 0, -0.6)]: rem.stains.floor_put(rem.stains.ASH, at + o, Vector2(1.9, 1.9), Vector3.ZERO, rem.stains.CINDER, 0.0, 1.0)
	rem.stains.pool(at + Vector3(2.0, 0, 0.2), 1.0, 0.0); await snap("ashes", 40)

func _grave() -> void:
	var at := open(3); stand(at + Vector3(0.6, 0, 2.2), at.y); rem._grave(at, 0.5); rem._grave(at + Vector3(-1.6, 0, -0.4), 0.3); aim(at); await snap("grave", 30)

func _room() -> void:
	rem = game.modules.sys_remains; hour(13); var f = _with("sofa"); front(f, 1.2); aim(f.at(Vector3(0, 0.8, 0))); var st = rem.stains; await frames(20); var back := Vector3.ZERO
	var dir: Vector3 = -f.basis.z.normalized(); var o: Vector3 = p.pos + Vector3(0, 1.35, 0) + dir * 0.4
	for i in 7: st.spray(o + f.basis.x.normalized() * randf_range(-0.4, 0.4), dir + Vector3(randf_range(-0.2, 0.2), 0.05, 0), 1.2)
	var h: Dictionary = W.raycast(o, dir, 5.0); st.on_wall(12, o + dir * h.t + f.basis.x.normalized() * 0.9, h.normal, Vector2(0.27, 0.27), Vector3(0.2, 1, 0), 0.0, 0.5); st.on_wall(13, o + dir * h.t + f.basis.x.normalized() * 1.25, h.normal, Vector2(0.27, 0.27), Vector3(-0.1, 1, 0), 0.0, 0.5)
	st.pool(p.pos + dir * 0.7, 0.8, 0.0); await snap("room", 30); p.pitch = -0.9; await snap("room_floor", 6)

func _old() -> void:
	var at := open(4); var z = corpse(at, 1, 9.0, 0.4, 0.9, 3.0); corpse(at + Vector3(1.5, 0, 0.3), 0, 23.0, 0.9, 0.6, 1.0); stand(at + Vector3(0.2, 0, 1.9), at.y); aim(rem._mid(z)); await snap("old", 90)
