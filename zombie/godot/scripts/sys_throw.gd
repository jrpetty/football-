extends Node
## Molotovs and pipe bombs. Hold the attack button to see where the throw would go, let go to throw, and press
## the aim button to think better of it. What is thrown flies a true arc and is swept against walls, ground,
## floors, ceilings and bodies in short steps. A bottle bursts where it first strikes and burns for ten seconds;
## a pipe bomb bounces, rolls and goes off when its fuse runs out.
##   toss(id, from, velocity)            throw one from anywhere
##   blast(at)                           an explosion (sets off everything that listens)
##   ignite(at, seconds, wide)                 a burning patch
## Other modules may listen: mod_blast(at, radius, damage) and mod_burn(at, radius, damage).

const TFx := preload("res://scripts/throw_fx.gd")
const Models := preload("res://scripts/throw_models.gd")

const G := 9.8
const FUSE := 2.3
const BLAST_R := 7.5
const FIRE_R := 3.2
const FIRE_T := 10.0
const RAD := 0.06
const FIRE_COST := 61               # what a burning cell costs the dead in the nav grid (nothing else uses this number)

var game
var fx
var flying: Array = []              # {id, pos, vel, t, node, spin, rest}
var fires: Array = []               # {pos, t, life, node, cells, tick, sound}
var burning: Dictionary = {}        # zombie -> seconds it goes on burning

var _aim_stack = null
var hold_override = null            # tests and pictures: true = the button is held
var _hint: MeshInstance3D
var _hint_mesh: ImmediateMesh
var _ring: MeshInstance3D
var _t := 0.0
var _let_go := false
var _burn_acc := 0.0
var _burn_msg := 0.0
var _held_model: Node3D = null
var _held_flame: MeshInstance3D = null
var _roofs: Array = []              # [x0, z0, x1, z1, ceiling, roof]
var _loop: AudioStream = null

func _ready() -> void:
	fx = TFx.new(); add_child(fx); _fire_loop()
	_hint_mesh = ImmediateMesh.new()
	_hint = MeshInstance3D.new(); _hint.mesh = _hint_mesh; _hint.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; _hint.visible = false
	var m := StandardMaterial3D.new(); m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; m.vertex_color_use_as_albedo = true; m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; m.cull_mode = BaseMaterial3D.CULL_DISABLED
	m.no_depth_test = false; m.disable_fog = true
	_hint.material_override = m; add_child(_hint)
	_ring = MeshInstance3D.new(); var tm := TorusMesh.new(); tm.inner_radius = 0.86; tm.outer_radius = 1.0; tm.rings = 48; tm.ring_segments = 6
	_ring.mesh = tm; _ring.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; _ring.visible = false
	var rm := StandardMaterial3D.new(); rm.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; rm.albedo_color = Color(1.0, 0.78, 0.4, 0.8); rm.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; rm.disable_fog = true
	_ring.material_override = rm; add_child(_ring)
	for id in game.world.buildings:
		var b: Dictionary = game.world.buildings[id].data
		var cy := float(b.get("ceilY", float(b.floorY) + 2.9))
		_roofs.append([float(b.x) - float(b.w) * 0.5, float(b.z) - float(b.d) * 0.5, float(b.x) + float(b.w) * 0.5, float(b.z) + float(b.d) * 0.5, cy, cy + 0.25])

func _exit_tree() -> void:
	clear()

func mod_started(_new_game: bool) -> void:
	clear()

## every flame out, every bottle gone, the grid as it was
func clear() -> void:
	for f in flying: f.node.queue_free()
	flying.clear()
	for f in fires: _quench(f)
	fires.clear(); burning.clear()
	fx.clear(); _stop_aim()

# ------------------------------------------------------------------ in the hand
func mod_fire(stack: Dictionary, _weapon) -> bool:
	if String(stack.id) != "molotov" and String(stack.id) != "pipe_bomb": return false
	if _aim_stack == null and game.fire_cooldown <= 0.0 and not _let_go:
		_aim_stack = stack
	return true

func mod_blocks_attack() -> bool:
	return _aim_stack != null

func _stop_aim() -> void:
	_aim_stack = null; _hint.visible = false; _ring.visible = false

func throw_velocity() -> Vector3:
	var p: Player = game.player
	return p.forward() * 14.0 * (0.6 + clampf((p.pitch + 0.6) / 1.4, 0.0, 1.0) * 0.6 + p.level("strength") * 0.03) + Vector3(0, 3.5, 0)

func throw_start() -> Vector3:
	var p: Player = game.player
	var eye := p.eye(); var f := p.forward()
	var side := Vector3(cos(p.yaw), 0, -sin(p.yaw)) * 0.18
	var o := f * 0.35 + side
	return eye + o if WorldData.raycast(eye, o.normalized(), o.length() + 0.12).t > o.length() + 0.12 else eye

func _aiming(ui_open: bool) -> void:
	var p: Player = game.player
	if ui_open or game.action != null or p.inv.by_uid(_aim_stack.uid) == null or p.equipped == null or int(p.equipped) != int(_aim_stack.uid) or Settings.key_down("aim"):
		_let_go = true                   # the button must come up before another is readied
		_stop_aim(); return
	if Settings.key_down("attack") if hold_override == null else hold_override:
		_draw_hint(); return
	var st = _aim_stack
	_stop_aim()
	throw_item(st)

func throw_item(stack) -> void:
	var p: Player = game.player
	var id := String(stack.id)
	var from := throw_start(); var v := throw_velocity()
	p.inv.remove_uid(int(stack.uid), 1)
	if p.inv.by_uid(int(stack.uid)) == null and p.equipped != null and int(p.equipped) == int(stack.uid): p.equipped = null
	p.stats.stamina = maxf(0.0, p.stats.stamina - 2.0)
	game.fire_cooldown = 0.8
	game.vm.swing(0.45, "throw")
	Sfx.play("swing", {"volume": 0.8, "pitch": 0.85})
	toss(id, from, v)

func toss(id: String, from: Vector3, v: Vector3) -> void:
	var n := Models.make(id); add_child(n); n.global_position = from
	if id == "molotov":
		n.add_child(_small_flame(Models.tip(id), 0.3))
		var l := OmniLight3D.new(); l.light_color = Color(1.0, 0.55, 0.2); l.omni_range = 7.0; l.light_energy = 1.6; l.position = Models.tip(id); n.add_child(l)
	else:
		n.add_child(_fuse_sparks(Models.tip(id)))
	flying.append({"id": id, "pos": from, "vel": v, "t": 0.0, "node": n, "spin": Vector3(v.z, 0, -v.x).normalized() * 9.0, "rest": false, "hiss": 0.0})

func _small_flame(at: Vector3, s: float) -> MeshInstance3D:
	var mi := MeshInstance3D.new(); var q := QuadMesh.new(); q.size = Vector2.ONE; mi.mesh = q
	var m := StandardMaterial3D.new(); m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; m.blend_mode = BaseMaterial3D.BLEND_MODE_ADD; m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.billboard_mode = BaseMaterial3D.BILLBOARD_ENABLED; m.billboard_keep_scale = true; m.albedo_texture = preload("res://scripts/veh_fx.gd").soft_dot(); m.albedo_color = Color(2.6, 1.15, 0.3)
	mi.material_override = m; mi.scale = Vector3(s * 0.6, s, s * 0.6); mi.position = at; mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	return mi

func _fuse_sparks(at: Vector3) -> CPUParticles3D:
	var s := CPUParticles3D.new(); s.amount = 22; s.lifetime = 0.3; s.local_coords = false; s.position = at
	s.direction = Vector3.UP; s.spread = 80.0; s.initial_velocity_min = 0.6; s.initial_velocity_max = 2.2; s.gravity = Vector3(0, -5, 0)
	var q := QuadMesh.new(); q.size = Vector2(0.02, 0.02); var m := StandardMaterial3D.new(); m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; m.albedo_color = Color(4, 2.6, 1.0)
	m.billboard_mode = BaseMaterial3D.BILLBOARD_PARTICLES; m.billboard_keep_scale = true; m.vertex_color_use_as_albedo = true; m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; q.material = m; s.mesh = q
	var g := Gradient.new(); g.set_color(0, Color.WHITE); g.set_color(1, Color(1, 0.4, 0.1, 0)); s.color_ramp = g
	s.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; s.emitting = true
	return s

## the bottle or the pipe in the player's hand, in place of the viewmodel's stand-in
func _dress_hand() -> void:
	var vm = game.vm
	var mine: bool = vm.current == "molotov" or vm.current == "pipe_bomb"
	if not mine or vm.model == null or vm.model == _held_model: return
	vm.model.queue_free()
	_held_model = Models.make(vm.current)
	vm._no_shadows(_held_model)
	vm.model = _held_model; vm.holder.add_child(_held_model)
	_held_flame = null
	if vm.current == "molotov":
		_held_flame = _small_flame(Models.tip("molotov"), 0.12); _held_flame.visible = false; _held_model.add_child(_held_flame)

# ------------------------------------------------------------------ flight
## The next thing along a straight stretch: {t (metres, or INF), n, what: "wall" | "ground" | "body", obj}
func _sweep(p: Vector3, d: Vector3, l: float, bodies: bool) -> Dictionary:
	var best := {"t": INF, "n": Vector3.UP, "what": "", "obj": null}
	var h := WorldData.raycast(p, d, l + RAD)
	if h.t < l + RAD:
		best = {"t": maxf(0.0, h.t - RAD), "n": h.normal if h.normal != Vector3.ZERO else -d, "what": "wall", "obj": h.obj}
	var q := p + d * minf(l, best.t)
	# ground and floors: from above only
	var gy := WorldData.ground_y(q.x, q.z, p.y - 0.4)
	if q.y < gy + RAD and d.y < 0.0:
		var t := clampf((p.y - gy - RAD) / maxf(1e-4, -d.y), 0.0, l)
		if t <= best.t: best = {"t": t, "n": WorldData.normal_at(q.x, q.z) if gy <= WorldData.height_at(q.x, q.z) + 0.01 else Vector3.UP, "what": "ground", "obj": null}
	elif q.y < gy + RAD and best.t > l:
		best = {"t": l, "n": WorldData.normal_at(q.x, q.z), "what": "ground", "obj": null}
	# ceilings from below, roofs from above
	for r in _roofs:
		if q.x < r[0] or q.x > r[2] or q.z < r[1] or q.z > r[3]: continue
		if p.y <= r[4] and q.y > r[4] - RAD and d.y > 0.0:
			var t := clampf((r[4] - RAD - p.y) / d.y, 0.0, l)
			if t < best.t: best = {"t": t, "n": Vector3.DOWN, "what": "wall", "obj": null}
		elif p.y >= r[5] and q.y < r[5] + RAD and d.y < 0.0:
			var t := clampf((p.y - r[5] - RAD) / -d.y, 0.0, l)
			if t < best.t: best = {"t": t, "n": Vector3.UP, "what": "ground", "obj": null}
	if bodies and game.zombies != null:
		var z = game.zombies.raycast(p, d, minf(l, best.t))
		if z != null and not z.is_empty() and z.get("zombie") != null and float(z.t) < best.t: best = {"t": float(z.t), "n": -d, "what": "body", "obj": z.zombie}
	return best

func _fly(f: Dictionary, dt: float) -> bool:
	f.t += dt
	if f.id == "pipe_bomb" and f.t >= FUSE:
		blast(f.pos); return false
	if f.t > 12.0: return false
	if f.rest: return true
	var left := dt
	var guard := 0
	while left > 1e-5 and guard < 40:
		guard += 1
		var h: float = minf(left, 0.14 / maxf(2.0, f.vel.length()))
		var step: Vector3 = f.vel * h - Vector3(0, 0.5 * G * h * h, 0)
		var l := step.length()
		if l < 1e-6: break
		var hit := _sweep(f.pos, step / l, l, f.id == "molotov")
		left -= h
		f.vel.y -= G * h
		if hit.t > l:
			f.pos += step
			f.pos.y = maxf(f.pos.y, WorldData.height_at(f.pos.x, f.pos.z) + 0.01)
			continue
		f.pos += step / l * maxf(0.0, hit.t - 0.002)
		f.pos.y = maxf(f.pos.y, WorldData.height_at(f.pos.x, f.pos.z) + 0.01)
		# glass gives way
		if hit.obj is WorldData.Box and hit.obj.ref is Dictionary and String(hit.obj.ref.get("kind", "")) == "window" and not hit.obj.ref.broken and float(hit.obj.ref.get("barricade", 0)) <= 0.0:
			game._break_window(hit.obj.ref); f.vel *= 0.72
			continue
		if f.id == "molotov":
			if WorldData.water_depth(f.pos.x, f.pos.z) > 0.25 and f.pos.y < float(WorldData.lake.level) + 0.3:
				Sfx.play("splash", {"pos": f.pos}); return false
			_shatter(f.pos, hit.n); return false
		var into: float = -f.vel.dot(hit.n)
		if into > 0.0:
			f.vel += hit.n * into * (1.42 if hit.what == "wall" else 1.36)
			f.vel -= (f.vel - hit.n * f.vel.dot(hit.n)) * 0.24
			f.spin = Vector3(f.vel.z, 0, -f.vel.x) * 3.0
			if into > 1.0: Sfx.play("hit_metal", {"pos": f.pos, "volume": clampf(into * 0.07, 0.08, 0.5), "pitch": 1.7})
			if into > 1.0: game._noise(f.pos, 7.0)
		if hit.what == "ground" and f.vel.length() < 0.55 and hit.n.y > 0.9:
			f.rest = true; break
	var n: Node3D = f.node
	n.global_position = f.pos
	var s: Vector3 = f.spin
	if f.rest: n.global_basis = Basis(Vector3.BACK, PI * 0.5).rotated(Vector3.UP, n.global_basis.get_euler().y)
	elif s.length() > 0.05: n.global_basis = (Basis(s.normalized(), s.length() * dt) * n.global_basis).orthonormalized()
	return true

func _draw_hint() -> void:
	var id := String(_aim_stack.id)
	var p := throw_start(); var v := throw_velocity()
	var pts := PackedVector3Array([p])
	var hit := {}
	for i in 90:
		var h := 0.42 / maxf(4.0, v.length())
		var step := v * h - Vector3(0, 0.5 * G * h * h, 0); var l := step.length()
		var r := _sweep(p, step / l, l, false)
		v.y -= G * h
		if r.t <= l:
			p += step / l * r.t; pts.append(p); hit = r; break
		p += step; pts.append(p)
	_hint_mesh.clear_surfaces()
	_hint_mesh.surface_begin(Mesh.PRIMITIVE_TRIANGLES)
	var eye: Vector3 = game.player.eye()
	for i in range(2, pts.size()):
		if i % 2 == 1: continue                       # dashes
		var a := pts[i - 1]; var b := pts[i]
		var side := (b - a).cross(eye - a).normalized() * clampf(eye.distance_to(a) * 0.0034, 0.006, 0.06)
		var c := Color(1.0, 0.8, 0.42, clampf((i - 1) * 0.07, 0.0, 0.85))
		for q in [a - side, a + side, b + side, a - side, b + side, b - side]:
			_hint_mesh.surface_set_color(c); _hint_mesh.surface_add_vertex(q)
	if pts.size() < 3:
		for q in 3: _hint_mesh.surface_set_color(Color(0, 0, 0, 0)); _hint_mesh.surface_add_vertex(pts[0])
	_hint_mesh.surface_end()
	_hint.visible = true
	_ring.visible = not hit.is_empty()
	if _ring.visible:
		var n: Vector3 = hit.n
		var x := n.cross(Vector3(0.31, 0.2, 0.93)).normalized()
		var s := clampf(eye.distance_to(pts[pts.size() - 1]) * 0.03, 0.28, 0.6)
		_ring.global_transform = Transform3D(Basis(x * s, n * s * 0.5, x.cross(n) * s), pts[pts.size() - 1] + n * 0.03)
	if id == "molotov" and _held_flame != null: _held_flame.visible = true

# ------------------------------------------------------------------ fire
func _shatter(at: Vector3, n: Vector3) -> void:
	Sfx.play("glass_break", {"pos": at, "volume": 0.9, "pitch": 1.2})
	Sfx.play("fire_ignite", {"pos": at, "volume": 1.5, "pitch": 0.8})
	game.fx.sparks(at + n * 0.1, n + Vector3.UP * 0.5)
	# it burns where it falls: below the wall it struck, a step out from it
	var p := at + Vector3(n.x, 0, n.z) * 0.35
	ignite(Vector3(p.x, WorldData.ground_y(p.x, p.z, at.y), p.z))

func ignite(at: Vector3, seconds := FIRE_T, wide := FIRE_R) -> Dictionary:
	var pts: Array = []; var tries := 0; var most := clampi(int(58.0 * wide * wide / (FIRE_R * FIRE_R)), 14, 58)
	while pts.size() < most and tries < 190:
		tries += 1
		var a := tries * 2.39996; var r := sqrt(fmod(tries * 0.618034, 1.0)) * wide
		var q := Vector3(at.x + cos(a) * r, 0, at.z + sin(a) * r)
		q.y = WorldData.ground_y(q.x, q.z, at.y + 0.3)
		if absf(q.y - at.y) > 1.2 or WorldData.water_depth(q.x, q.z) > 0.05 or _walled(at, q): continue
		var res := WorldData.resolve(q, 0.12, 1.0)
		if res.hit: continue
		pts.append(q)
		if tries >= 80 and pts.size() >= most * 0.62: break
	if pts.is_empty(): pts.append(at)
	var f := {"pos": at, "t": 0.0, "life": seconds, "tick": 0.0, "r": wide, "cells": [], "node": fx.patch(at, wide, pts), "sound": null}
	if game.modules.has("sys_remains"): game.modules.sys_remains.char_ground(at, wide)
	else: fx.scorch(at, wide * 1.25)
	# the dead go round it if they can
	for x in range(int(floor(at.x - wide)), int(floor(at.x + wide)) + 1):
		for z in range(int(floor(at.z - wide)), int(floor(at.z + wide)) + 1):
			var c := Vector3(x + 0.5, at.y, z + 0.5)
			if Vector2(c.x - at.x, c.z - at.z).length() > wide + 0.2 or _walled(at, c): continue
			var i := WorldData.nav_index(c.x, c.z)
			if i >= 0 and (WorldData.nav[i] == WorldData.NAV_FREE or WorldData.nav[i] == FIRE_COST):
				WorldData.nav[i] = FIRE_COST; f.cells.append(i)
	var s := AudioStreamPlayer3D.new(); s.stream = _fire_loop(); s.bus = "SFX"; s.unit_size = 6.0; s.max_distance = 50.0; s.pitch_scale = 0.85
	s.volume_db = linear_to_db(maxf(0.001, float(Settings.v("sfx_vol")))) + 4.0
	add_child(s); s.global_position = at + Vector3(0, 0.5, 0); s.play(randf())
	f.sound = s
	fires.append(f)
	game._noise(at, 25.0)
	return f

func _walled(a: Vector3, b: Vector3) -> bool:
	var o := a + Vector3(0, 0.45, 0); var d := Vector3(b.x, b.y + 0.45, b.z) - o; var l := d.length()
	return l > 0.01 and WorldData.raycast(o, d / l, l).t < l

func _fire_loop() -> AudioStream:
	if _loop == null and ResourceLoader.exists("res://assets/sfx/loop_campfire.wav"):
		var st = load("res://assets/sfx/loop_campfire.wav")
		if st is AudioStreamWAV:
			st = st.duplicate(); st.loop_mode = AudioStreamWAV.LOOP_FORWARD; st.loop_begin = 0; st.loop_end = int(st.get_length() * st.mix_rate)
			_loop = st
	return _loop

func _quench(f: Dictionary) -> void:
	var b = game.modules.get("sys_build"); var v = game.modules.get("sys_vehicles")
	for i in f.cells:
		var again := false
		for o in fires:
			if not is_same(o, f) and o.cells.has(i): again = true
		if again: continue
		if WorldData.nav[i] == FIRE_COST: WorldData.nav[i] = WorldData.NAV_FREE
		# something was put down on the burning ground meanwhile: it must not remember the fire
		if b != null and b._under.has(i) and int(b._under[i][0]) == FIRE_COST: b._under[i][0] = WorldData.NAV_FREE
		if v != null and v._claims.has(i) and int(v._claims[i][1]) == FIRE_COST: v._claims[i][1] = WorldData.NAV_FREE
	f.cells = []
	f.node.queue_free()
	if f.sound != null: f.sound.queue_free()

func _burn(f: Dictionary, dt: float) -> bool:
	f.t += dt
	if f.t >= f.life:
		return false
	var k: float = minf(1.0, f.t * 3.5) * clampf((f.life - f.t) / 2.2, 0.0, 1.0)
	fx.fire_power(f.node, k, _t + f.pos.x)
	if f.sound != null: f.sound.volume_db = linear_to_db(maxf(0.0001, k * float(Settings.v("sfx_vol")))) + 4.0
	f.tick -= dt
	if f.tick <= 0.0:
		f.tick = 0.25
		if game.zombies != null:
			for z in game.zombies._active.duplicate():
				if z.state == &"dead" or absf(z.pos.x - f.pos.x) > float(f.r) or absf(z.pos.z - f.pos.z) > float(f.r) or absf(z.pos.y - f.pos.y) > 1.6: continue
				if Vector2(z.pos.x - f.pos.x, z.pos.z - f.pos.z).length() > float(f.r) or _walled(f.pos, z.pos): continue
				burning[z] = 2.5
				game.zombies.damage(z, 7.0, Vector3(z.pos.x - f.pos.x, 0, z.pos.z - f.pos.z), {"knock": 0.0, "by_player": true, "part": 1})
		_others(f.pos, f.pos + Vector3(0, 0.45, 0), float(f.r), 0.0)
		game._mods("mod_burn", [f.pos, float(f.r), 7.0])
	var p: Player = game.player
	if absf(p.pos.y - f.pos.y) < 1.5 and Vector2(p.pos.x - f.pos.x, p.pos.z - f.pos.z).length() < float(f.r) and not _walled(f.pos, p.pos) and not _in_car():
		_burn_acc += dt * 12.0
		if _burn_acc > 6.0:
			_burn_acc = 0.0
			game.hurt_player("legL" if game.rng.randf() < 0.5 else "legR", "burn", 6.0, f.pos, "You are burning!")
	return true

func _in_car() -> bool:
	var v = game.modules.get("sys_vehicles")
	return v != null and v.driving != null

# ------------------------------------------------------------------ the bang
func blast(at: Vector3, radius := BLAST_R, dmg := 260.0) -> void:
	var o := at + Vector3(0, 0.35, 0)
	fx.explode(at, radius, bool(Settings.v("reduce_flash")), float(game.sky.daylight))
	Sfx.play("thunder", {"pos": at, "volume": 2.2, "pitch": 1.5}); Sfx.play("gunshot_shotgun", {"pos": at, "volume": 2.4, "pitch": 0.45}); Sfx.play("wood_break", {"pos": at, "volume": 1.2, "pitch": 0.6})
	game._noise(at, 150.0)
	if game.zombies != null:
		for z in game.zombies.list.duplicate():
			if z.state == &"dead": continue
			var d: float = z.pos.distance_to(at)
			if d >= radius: continue
			var k := (1.0 - d / radius) * (0.25 if WorldData.blocked(o, z.pos + Vector3(0, 0.9, 0)) else 1.0)
			var dir := Vector3(z.pos.x - at.x, 0, z.pos.z - at.z).normalized()
			game.zombies.damage(z, dmg * k, dir, {"knock": 6.0 * k, "by_player": true, "part": 1})
	var p: Player = game.player
	var pd := p.pos.distance_to(at)
	p.cam_shake = maxf(p.cam_shake, clampf(1.6 - pd / 15.0, 0.0, 1.5))
	if pd < radius:
		var k := (1.0 - pd / radius) * (0.25 if WorldData.blocked(o, p.pos + Vector3(0, 1.0, 0)) else 1.0) * (0.35 if _in_car() else 1.0)
		var hurt := 80.0 * k
		if hurt > 2.0:
			var parts := ["torso", "head", "armL", "armR", "legL", "legR"]
			for i in 3:
				game.hurt_player(parts[game.rng.randi() % 6], "laceration" if hurt > 30.0 else "scratch", hurt / 3.0, at, "Caught in the blast!" if i == 0 else "")
	_others(at, o, radius, dmg)
	_break_things(at, o)
	game._mods("mod_blast", [at, radius, dmg])
	# another bomb close by goes too
	for f in flying:
		if f.id == "pipe_bomb" and f.pos.distance_to(at) < radius * 0.5 and f.t < FUSE - 0.12: f.t = FUSE - 0.12

## wildlife and townspeople; dmg 0 = fire, a quarter second of it
func _others(at: Vector3, o: Vector3, radius: float, dmg: float) -> void:
	var wild = game.modules.get("sys_animals")
	if wild != null:
		for a in wild.list.duplicate():
			var d: float = a.pos.distance_to(at)
			if a.dead or d >= radius or WorldData.blocked(o, a.pos + Vector3(0, 0.5, 0)): continue
			wild.damage(a, 200.0 * (1.0 - d / radius) if dmg > 0.0 else 6.25, (a.pos - at).normalized(), "player", at)
	var town = game.modules.get("sys_town")
	if town == null or town.get("people") == null: return
	for r in town.people.list:
		var d: float = r.pos.distance_to(at)
		if d >= radius or not town.people.present(r) or WorldData.blocked(o, r.pos + Vector3(0, 0.9, 0)): continue
		r.hp = maxf(8.0, r.hp - (80.0 * (1.0 - d / radius) if dmg > 0.0 else 3.0))         # hurt, never killed by your hand
		if dmg > 0.0:
			game.fx.blood(r.pos + Vector3(0, 1.0, 0), (r.pos - at).normalized())
			if not r.fixed: town.people._strike(r, &"hit", 0.35)

func _break_things(at: Vector3, o: Vector3) -> void:
	for id in game.world.windows:
		var w: Dictionary = game.world.windows[id]
		if w.broken or w.box == null or float(w.get("barricade", 0)) > 0.0: continue
		var c: Vector3 = (w.box.min + w.box.max) * 0.5
		if absf(c.x - at.x) < 6.5 and absf(c.z - at.z) < 6.5 and c.distance_to(at) < 6.5:
			var d := c - o; var l := d.length()
			var h := WorldData.raycast(o, d / l, l + 0.2)
			if h.obj == null or h.obj == w.box or h.t > l - 0.25:
				game._structure_hit(w, 100.0); Sfx.play("glass_break", {"pos": c})
	for id in game.world.doors:
		var d: Dictionary = game.world.doors[id]
		if d.open or d.box == null: continue
		var c: Vector3 = (d.box.min + d.box.max) * 0.5
		var l := c.distance_to(at)
		if l < 4.0 and game.zombies != null:
			game.zombies.last_striker = null
			game.zombies._hit_structure(d, 160.0 * (1.0 - l / 4.0))

# ------------------------------------------------------------------ every frame
func _process(_dt: float) -> void:
	if _aim_stack != null and game.state != "play": _stop_aim()

func mod_process(dt: float, _dt_min: float, ui_open: bool) -> void:
	_t += dt
	_burn_acc = maxf(0.0, _burn_acc - dt * 3.0) if fires.is_empty() else _burn_acc
	if _let_go and not Settings.key_down("attack"): _let_go = false
	if _aim_stack != null: _aiming(ui_open)
	if not flying.is_empty():
		for i in range(flying.size() - 1, -1, -1):
			var f: Dictionary = flying[i]
			if not _fly(f, dt):
				f.node.queue_free(); flying.erase(f)
	if not fires.is_empty():
		for i in range(fires.size() - 1, -1, -1):
			if not _burn(fires[i], dt):
				_quench(fires[i]); fires.remove_at(i)
	if not burning.is_empty() or fx._bodies.visible: _alight(dt)
	fx.tick(dt)

## the ones that walked out of it still burn for a while
func _alight(dt: float) -> void:
	var rows: Array = []
	for z in burning.keys():
		burning[z] -= dt
		if burning[z] <= 0.0 or z.gone and z.state != &"dead":
			burning.erase(z); continue
		if z.state != &"dead":
			z.hp = maxf(1.0, z.hp - dt * 5.0)
		rows.append([z.pos, clampf(burning[z] / 1.2, 0.0, 1.0), z.state == &"dead" or z.crawler or z.state == &"down"])
	fx.bodies(rows, _t)

func mod_camera(_cam: Camera3D, _dt: float) -> bool:
	_dress_hand()
	if _held_flame != null and is_instance_valid(_held_flame): _held_flame.visible = _aim_stack != null and int(_t * 30.0) % 7 != 0
	return false
