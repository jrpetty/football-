extends Node3D
## One machine as it is seen and heard: its moving parts, how it winds up and runs down, smoke and sparks, its light and
## its noise, and how it goes together, comes apart or flies to pieces. Built by auto_models.gd.

const D := preload("res://scripts/auto_defs.gd")
const MAX_PARTS := 64

var models                             # auto_models.gd
var auto
var m = null                           # the machine, or null for a body on its own
var type := ""
var done := false
var rev := 0.0                         # 0 standing, 1 at full speed
var ph := 0.0                          # turns of the main shaft
var hot := 0.0
var cen := PackedVector4Array()        # parts: centre, scale
var off := PackedVector4Array()        # parts: shift, turn
var _n := {}                           # moving nodes by name (without mv_)
var _rest := {}                        # their resting transforms
var _body: Array = []                  # static MeshInstance3Ds
var _mat: ShaderMaterial
var _mode := ""                        # "", build, unbolt, burst
var _t := 0.0
var _total := 0.0
var _parts: Array = []                 # {at, size, t0, from, turn, hit}
var _smoke: GPUParticles3D
var _fire: GPUParticles3D
var _loop: AudioStreamPlayer3D
var _light: Light3D
var _shudder := 0.0
var _glow_was := -1.0
var _strike := 0.0
var _flags := 0
var _pulse := 0.0
var _aim := 0.0
var _turn := 0.0
var _ev := 0.0
var _near := true
var _cold := 0.0

func stand(q) -> void:
	position = Vector3(q.cx, q.y, q.cz); rotation.y = q.rot * PI / 2.0

func setup(t: String, still: bool) -> void:
	type = t
	if m != null: stand(m)
	var s: Node3D = models.scene(type).instantiate(); add_child(s)
	_mat = models.material("body").duplicate()
	for x in s.find_children("*", "MeshInstance3D", true, false):
		for i in x.mesh.get_surface_count(): x.set_surface_override_material(i, _mat)
		x.visibility_range_end = 280.0
	_walk(s, false)
	if not still: _begin("build")

func _walk(n: Node, moving: bool) -> void:
	var nm := String(n.name)
	if nm.begins_with("mv_"):
		_n[nm.substr(3)] = n; _rest[nm.substr(3)] = n.transform; moving = true
	elif n is MeshInstance3D and not moving: _body.append(n)
	for c in n.get_children(): _walk(c, moving)

func world(p: Vector3) -> Vector3: return global_transform * p

# ------------------------------------------------------------------ going together, coming apart
func _begin(mode: String) -> void:
	_mode = mode; _t = 0.0; _parts.clear()
	var rows: Array = models.info(type).get("parts", [])
	var top := 0.1
	for r in rows: top = maxf(top, float(r[1]))
	var rng := RandomNumberGenerator.new(); rng.seed = hash(type) + (m.id if m != null else 1)
	var n := mini(rows.size(), MAX_PARTS)
	_total = clampf(1.0 + n * 0.075, 1.3, 3.0)
	for i in n:
		var r: Array = rows[i]
		var at := Vector3(float(r[0]), float(r[1]), float(r[2])); var size := float(r[3])
		var out := Vector3(at.x, 0, at.z)
		out = out.normalized() if out.length() > 0.25 else Vector3(rng.randf_range(-1, 1), 0, rng.randf_range(-1, 1)).normalized()
		var p := {"at": at, "size": size, "hit": false}
		match mode:
			"build":
				p["t0"] = (at.y / top * 0.78 + rng.randf() * 0.16) * (_total - 0.5)
				if rng.randf() < 0.45: p["from"] = Vector3(out.x * 0.4, 3.4 + rng.randf() * 1.6, out.z * 0.4)
				else: p["from"] = out * (2.6 + rng.randf() * 1.2) + Vector3(0, 1.5 + rng.randf(), 0)
				p["turn"] = rng.randf_range(0.8, 2.2) * (1.0 if rng.randf() < 0.5 else -1.0)
			"unbolt":
				p["t0"] = (1.0 - at.y / top) * 0.55 + rng.randf() * 0.12
				p["from"] = out * 1.2 + Vector3(0, 1.4 + rng.randf(), 0); p["turn"] = rng.randf_range(-1.6, 1.6)
			"burst":
				p["v"] = out * rng.randf_range(1.0, 3.2) + Vector3(0, rng.randf_range(1.0, 3.4), 0); p["turn"] = rng.randf_range(-5.0, 5.0)
				p["rest"] = -at.y + size * 0.16
		_parts.append(p)
	if mode == "unbolt": _total = 1.05
	if mode == "burst": _total = 14.0
	cen.resize(MAX_PARTS); off.resize(MAX_PARTS)
	for i in MAX_PARTS: cen[i] = Vector4(0, 0, 0, 1); off[i] = Vector4.ZERO
	var bm: ShaderMaterial = models.material("build").duplicate()
	for x in _body:
		for i in x.mesh.get_surface_count(): x.set_surface_override_material(i, bm)
	_mat = bm
	_place_parts(0.0)

func unbolt() -> void: _begin("unbolt")

func burst(blast: bool) -> void:
	_begin("burst")
	if blast:
		for p in _parts: p.v = p.v * 2.1 + Vector3(0, 2.0, 0)
	_mat.set_shader_parameter("soot", 0.85)
	var fx = auto.game.get("fx")
	if fx != null:
		for i in 5:
			var a := i * TAU / 5.0
			fx.dust(world(Vector3(cos(a), 0.5, sin(a)))); fx.sparks(world(Vector3(0, 1.2, 0)), Vector3(cos(a), 0.8, sin(a)))
	_smoke_on(0.8, true)

static func _land(k: float) -> float:
	# in fast, a hair past, back: 1 at the end
	if k >= 1.0: return 1.0
	var e := 1.0 - pow(1.0 - k, 2.4)
	return e + sin(k * PI) * 0.035

func _place_parts(dt: float) -> void:
	_t += dt
	var over := true
	for i in _parts.size():
		var p: Dictionary = _parts[i]
		match _mode:
			"build":
				var k := clampf((_t - float(p.t0)) / 0.42, 0.0, 1.0)
				if k < 1.0: over = false
				elif not p.hit:
					p.hit = true
					models.slam(world(p.at), clampf(float(p.size) * 0.5, 0.2, 2.0), true); _shudder = maxf(_shudder, 0.5)
				var e := 0.0 if k <= 0.0 else pow(k, 2.0)          # comes in gathering speed and stops dead
				var far := 1.0 - e
				var f: Vector3 = p.from * far
				cen[i] = Vector4(p.at.x, p.at.y, p.at.z, 0.0 if k <= 0.0 else minf(1.0, 0.55 + k))
				off[i] = Vector4(f.x, f.y, f.z, float(p.turn) * far)
			"unbolt":
				var k := clampf((_t - float(p.t0)) / 0.36, 0.0, 1.0)
				if k < 1.0: over = false
				elif not p.hit: p.hit = true
				if k > 0.0 and not p.has("snd"):
					p["snd"] = true
					if i % 3 == 0: models.slam(world(p.at), 0.25, true)
				var f: Vector3 = p.from * k * k
				cen[i] = Vector4(p.at.x, p.at.y, p.at.z, 1.0 - k * k)
				off[i] = Vector4(f.x, f.y, f.z, float(p.turn) * k)
			"burst":
				over = _t >= _total
				var fall: Vector3 = p.v * _t + Vector3(0, -4.9 * _t * _t, 0)
				var stop := false
				if fall.y < float(p.rest):
					stop = true
					if not p.has("down"):
						p["down"] = _t
						if i % 4 == 0: models.slam(world(p.at + fall), 0.8, false)
				var tt: float = float(p.get("down", _t))
				if stop: fall = Vector3(p.v.x * tt, float(p.rest), p.v.z * tt)
				var sink := smoothstep(_total - 3.0, _total, _t)
				cen[i] = Vector4(p.at.x, p.at.y, p.at.z, 1.0)
				off[i] = Vector4(fall.x, fall.y - sink * (0.6 + float(p.size) * 0.5), fall.z, float(p.turn) * minf(tt, _t))
	_mat.set_shader_parameter("part_c", cen); _mat.set_shader_parameter("part_o", off)
	# moving parts come last, and go first
	var j := 0
	for nm in _n:
		var node: Node3D = _n[nm]
		if not (node.get_parent() is Node3D) or String(node.get_parent().name).begins_with("mv_"): continue
		j += 1
		match _mode:
			"build":
				var k := clampf((_t - _total * 0.55 - j * 0.09) / 0.35, 0.0, 1.0)
				if k < 1.0: over = false
				node.visible = k > 0.0
				node.position = _rest[nm].origin + Vector3(0, 2.4, 0) * (1.0 - k * k)
				if k >= 1.0 and not node.has_meta("in"):
					node.set_meta("in", true); models.slam(world(node.position), 0.6, true); _shudder = 0.6
			_: node.visible = false
	if over: _finish()

func _finish() -> void:
	if _mode == "build":
		_mode = ""
		_mat = models.material("body").duplicate()
		for x in _body:
			for i in x.mesh.get_surface_count(): x.set_surface_override_material(i, _mat)
		_glow_was = -1.0
		models.sound("clank", world(Vector3(0, 1, 0)), 0.8)
	else: done = true

# ------------------------------------------------------------------ what the works tell it
func made(id: String, n: int) -> void:
	_pulse = 1.0
	if type == "cupola": _ev = 1.1
	elif type in ["rig", "beam_rig"] and _near:
		for i in mini(n + 1, 3): models.tumble(world(Vector3(randf_range(-0.3, 0.3), 1.35, 1.35 + randf() * 0.2)), global_transform.basis * Vector3(randf_range(-0.2, 0.2), 0.3, 1.5), id, 0.95, world(Vector3(0, D.PORT_H, 0)).y)

func pulse(d: Vector2i) -> void:
	_aim = lerp_angle(_aim, atan2(d.x, d.y) - rotation.y, 1.0); _pulse = 1.0

func seize() -> void:
	_shudder = 1.5; rev *= 0.2

func hurt() -> void:
	_shudder = maxf(_shudder, 0.7)
	_soot()

func mended() -> void: _soot()

func _soot() -> void:
	if m != null: _mat.set_shader_parameter("soot", clampf(0.75 - m.hp / m.max_hp, 0.0, 0.75))

# ------------------------------------------------------------------ every frame
func frame(dt: float, cam: Vector3, step: int) -> void:
	if _mode != "":
		_place_parts(dt)
		if m == null or _mode == "": return
	if m == null: return
	var d2 := global_position.distance_squared_to(cam)
	_near = d2 < 4900.0
	var want: float = m.work if m.running else 0.0
	if type in ["windmill", "solar"]: want = m.work
	rev = move_toward(rev, want, dt * (0.55 if want > rev else 0.38))
	_shudder = maxf(0.0, _shudder - dt * 1.6)
	_pulse = maxf(0.0, _pulse - dt * 1.4)
	hot = move_toward(hot, want, dt * (0.16 if want > hot else 0.05))
	if d2 > 22500.0:                                             # out of sight of anything that small
		if _loop != null and _loop.playing: _loop.stop()
		return
	if d2 > 4900.0 and (step + m.id) % 3 != 0: return
	if d2 > 4900.0: dt *= 3.0
	_move(dt)
	_trim(dt, d2)

func node(nm: String) -> Node3D: return _n.get(nm)

func _spin(nm: String, axis: Vector3, a: float) -> void:
	var x: Node3D = _n.get(nm)
	if x != null: x.basis = Basis(axis, fposmod(a, TAU)) * _rest[nm].basis

func _shift(nm: String, d: Vector3) -> void:
	var x: Node3D = _n.get(nm)
	if x != null: x.position = _rest[nm].origin + d

## a rod from a to b, modelled lying along +y from its own origin, one metre long or as long as it is
func _rod(nm: String, a: Vector3, b: Vector3, stretch := false) -> void:
	var x: Node3D = _n.get(nm)
	if x == null: return
	var y := (b - a); var l := y.length()
	if l < 0.001: return
	y /= l
	var z := Vector3.RIGHT.cross(y).normalized(); var xx := y.cross(z)
	x.transform = Transform3D(Basis(xx, y * (l if stretch else 1.0), z), a)

func _move(dt: float) -> void:
	var was := ph
	match type:
		"rig":
			ph += dt * rev * 0.5
			var c := fposmod(ph, 1.0)
			# hauled up over three quarters of the turn, hangs, falls, bounces
			var lift: float
			if c < 0.74: lift = smoothstep(0.0, 1.0, c / 0.74) * 1.45
			elif c < 0.8: lift = 1.45
			elif c < 0.9: lift = 1.45 * (1.0 - pow((c - 0.8) / 0.1, 2.0))
			else: lift = absf(sin((c - 0.9) / 0.1 * PI)) * 0.07
			if fposmod(was, 1.0) < 0.9 and c >= 0.9 or (fposmod(was, 1.0) < 0.9 and c < fposmod(was, 1.0)): _hit(1.0)
			_shift("hammer", Vector3(0, lift, 0))
			var sheave := _anchor("sheave")
			var top := _anchor("hammer") + Vector3(0, lift, 0)
			_rod("cable", top, Vector3(top.x, sheave.y, top.z), true)
			_spin("sheave", Vector3.RIGHT, -lift * 4.0); _spin("drum", Vector3.RIGHT, -lift * 5.0)
			_spin("fly", Vector3.RIGHT, ph * TAU * 6.0); _spin("pulley", Vector3.RIGHT, ph * TAU * 2.0)
			_mat.set_shader_parameter("scroll", ph * 5.0)
		"beam_rig":
			ph += dt * rev * 0.6
			var a := ph * TAU
			var crank := _anchor("wheel"); var tilt := 0.39 * sin(a)
			var piv := _anchor("beam")
			_spin("wheel", Vector3.RIGHT, a)
			_spin("beam", Vector3.RIGHT, tilt)
			var tail := piv + Vector3(0, 0, -1.10).rotated(Vector3.RIGHT, tilt); var pin := crank + Vector3(0, sin(a) * 0.42, -cos(a) * 0.42)
			_rod("pitman", pin, tail, true)
			var nose := Vector3(0, 0, _anchor("bit").z - piv.z).rotated(Vector3.RIGHT, tilt)
			_shift("bit", Vector3(0, nose.y, nose.z + piv.z - _anchor("bit").z))
			_spin("fly", Vector3.RIGHT, ph * TAU * 5.0)
			_mat.set_shader_parameter("scroll", ph * 6.0)
			if _crossed(was, ph, 0.25): _hit(1.4)
		"cupola":
			ph += dt * rev * 0.12
			_ev = maxf(0.0, _ev - dt)
			_spin("fan", Vector3.RIGHT, _turn); _turn += dt * rev * 26.0
			var c := fposmod(ph, 1.0)
			# the skip: up the rails, tips at the throat, back down
			var up := smoothstep(0.05, 0.42, c) * (1.0 - smoothstep(0.6, 0.92, c))
			var x: Node3D = node("skip")
			if x != null:
				x.position = _rest["skip"].origin + Vector3(0, 3.75, 0.95) * up
				x.basis = Basis(Vector3.RIGHT, smoothstep(0.42, 0.5, c) * (1.0 - smoothstep(0.52, 0.6, c)) * 1.5) * _rest["skip"].basis
			if _crossed(was, ph, 0.48) and _near:
				_fx("sparks", Vector3(0, 5.35, -0.55), Vector3.UP); models.sound("rattle", world(Vector3(0, 4.8, -0.4)), 0.8)
			x = node("pour")
			if x != null:
				x.visible = _ev > 0.15 and hot > 0.2
				x.scale = Vector3(1, 1, 1) * (0.8 + 0.2 * sin(_t * 40.0)); _t += dt
			if _ev > 0.0 and _ev + dt >= 1.05 and _near: models.sound("pour", world(Vector3(0, 0.8, 1.2)), 0.7)
			if _ev > 0.3 and randf() < dt * 9.0 and _near: _fx("sparks", Vector3(0, 0.86, 1.32), Vector3(randf() - 0.5, 1.0, 0.8))
			_cold = maxf(_ev, _cold - dt * 0.25)
			_mat.set_shader_parameter("pool", clampf(_cold, 0.0, 1.0) * minf(1.0, hot * 3.0))
		"press":
			ph += dt * rev * 0.85
			_spin("fly", Vector3.RIGHT, ph * TAU); _spin("motor", Vector3.RIGHT, ph * TAU * 5.0)
			_spin("roll_a", Vector3.RIGHT, ph * 9.0); _spin("roll_b", Vector3.RIGHT, ph * 9.0)
			_shift("ram", Vector3(0, -0.17 + 0.17 * cos(ph * TAU), 0))
			_rod("rod", _anchor("ram") + Vector3(0, -0.17 + 0.17 * cos(ph * TAU) + 0.32, 0), Vector3(0, _anchor("crank").y + 0.17 * cos(ph * TAU), 0.17 * sin(ph * TAU) + _anchor("crank").z), true)
			_spin("crank", Vector3.RIGHT, ph * TAU)
			_mat.set_shader_parameter("scroll", ph * 4.0)
			if _crossed(was, ph, 0.5) and _near:
				models.sound("stroke", world(Vector3(0, 1.1, 0)), 0.8); models.shake(world(Vector3(0, 1, 0)), 0.06, 9.0); _shudder = maxf(_shudder, 0.35)
				if randf() < 0.35: _fx("sparks", Vector3(0, 1.05, 0.35), Vector3(randf() - 0.5, 0.3, 1.0))
		"bench":
			ph += dt * rev * 0.3
			var c := fposmod(ph, 1.0); var turn := floorf(ph) + smoothstep(0.0, 0.22, c)
			_spin("table", Vector3.UP, turn * TAU / 4.0)
			var reach_a := smoothstep(0.25, 0.42, c) * (1.0 - smoothstep(0.62, 0.8, c)); var reach_b := smoothstep(0.4, 0.55, c) * (1.0 - smoothstep(0.78, 0.95, c))
			var sw := reach_a * (1.0 + 0.04 * sin(c * 190.0))
			_spin("arm_a", Vector3.UP, 0.9 - 0.9 * sw); _spin("fore_a", Vector3.BACK, -0.5 * reach_a)
			_spin("arm_b", Vector3.UP, -0.9 + 0.9 * reach_b); _spin("fore_b", Vector3.BACK, 0.5 * reach_b)
			_shift("quill", Vector3(0, -0.2 * reach_b * absf(sin(c * 60.0)), 0))
			if reach_a > 0.95 and _near:
				_strike = 0.06
				if randf() < dt * 16.0: _fx("sparks", Vector3(-0.45, 1.22, 0.12), Vector3(randf() - 0.5, 1.0, randf() - 0.5))
				if _crossed(was, ph, 0.46): models.sound("weld", world(Vector3(0, 1.3, 0)), 0.55)
			if _crossed(was, ph, 0.6) and _near: models.sound("rivet", world(Vector3(0, 1.3, 0)), 0.7)
		"generator":
			ph += dt * rev * 9.0
			_spin("fan", Vector3.RIGHT, ph * TAU); _spin("flap", Vector3.RIGHT, -0.5 * rev * (0.7 + 0.3 * sin(ph * 31.0)))
		"boiler":
			ph += dt * rev * 1.6
			var a := ph * TAU
			_spin("fly", Vector3.RIGHT, a)
			var w := _anchor("fly"); var pin := w + Vector3(0, -sin(a) * 0.24, cos(a) * 0.24); pin.x = _anchor("cross").x
			var cz := pin.z - sqrt(maxf(0.01, 1.05 * 1.05 - pow(pin.y - w.y, 2.0)))
			var x: Node3D = node("cross")
			if x != null:
				x.position = Vector3(_rest["cross"].origin.x, w.y, cz)
				_rod("rod", x.position, pin, true)
			_spin("gov", Vector3.UP, a * 2.0)
			_mat.set_shader_parameter("scroll", ph * 4.0)
			if (_crossed(was, ph, 0.0) or _crossed(was, ph, 0.5)) and _near and rev > 0.1: models.sound("chuff", world(Vector3(1.6, 1.4, 0.4)), 0.35 * rev, 0.8 + rev * 0.3)
		"windmill":
			ph += dt * rev * 1.5
			_spin("rotor", Vector3.BACK, ph * TAU)
			var w = auto.game.modules.get("weather")
			var dir := 0.7 + sin(auto.clock * 0.013) * 0.6 + sin(auto.clock * 0.21) * 0.06 * rev
			if w != null and w.get("wind_dir") != null: dir = float(w.wind_dir)
			_aim = lerp_angle(_aim, dir - rotation.y, minf(1.0, dt * 0.5))
			_spin("head", Vector3.UP, _aim)
		"splitter", "merger":
			_turn = lerp_angle(_turn, _aim, minf(1.0, dt * 9.0))
			_spin("table", Vector3.UP, _turn)
		"bin":
			var x: Node3D = node("fill")
			if x != null and m.inv != null and (Engine.get_process_frames() + m.id) % 15 == 0:
				var k: float = clampf(m.inv.weight() / m.inv.capacity, 0.0, 1.0)
				x.visible = k > 0.01; x.position.y = _rest["fill"].origin.y + (k - 1.0) * 0.8
			_spin("gate", Vector3.RIGHT, -0.7 * _pulse)
		"depot":
			_turn = move_toward(_turn, 1.0 if _pulse > 0.0 else 0.0, dt * 0.8)
			_shift("basket", Vector3(0, sin(_turn * PI) * 1.1, 0)); _spin("wheel", Vector3.RIGHT, _turn * 9.0)
		"turret": auto.defence.pose(self)
	# engines rock on their mounts, a blow goes through everything
	var j := _shudder * 0.02 + rev * float({"rig": 0.004, "generator": 0.005, "beam_rig": 0.004, "press": 0.002}.get(type, 0.0))
	if m.hp < m.max_hp * 0.5 and rev > 0.05: j += 0.006
	if j > 0.0005:
		var s: Node3D = get_child(0); s.position = Vector3(randf() - 0.5, (randf() - 0.5) * 0.6, randf() - 0.5) * j * 2.0; _flags = 1
	elif _flags == 1:
		get_child(0).position = Vector3.ZERO; _flags = 0

func _anchor(nm: String) -> Vector3: return _rest[nm].origin if _rest.has(nm) else Vector3.ZERO

static func _crossed(a: float, b: float, at: float) -> bool: return floorf(b - at) > floorf(a - at)

func _fx(what: String, p: Vector3, dir: Vector3) -> void:
	var fx = auto.game.get("fx")
	if fx == null: return
	if what == "sparks": fx.sparks(world(p), global_transform.basis * dir)
	else: fx.dust(world(p))

## half a ton comes down on the rock
func _hit(k: float) -> void:
	if not _near or rev < 0.05: return
	var at := world(Vector3(0, 1.1, 0))
	models.sound("thud", at, 1.1 * k); models.shake(at, 0.2 * k, 17.0); _shudder = maxf(_shudder, 0.5)
	_fx("dust", Vector3(randf_range(-0.5, 0.5), 0.9, 0.5), Vector3.UP); _fx("dust", Vector3(-0.4, 1.0, -0.3), Vector3.UP)
	if randf() < 0.6: _fx("sparks", Vector3(0, 1.0, 0.1), Vector3(randf() - 0.5, 0.7, randf() - 0.5))

# ------------------------------------------------------------------ glow, light, smoke, fire, sound
func _trim(dt: float, d2: float) -> void:
	_strike = maxf(0.0, _strike - dt)
	var glow := 0.0
	match type:
		"cupola", "boiler": glow = hot * (0.86 + 0.14 * sin(ph * 40.0 + _turn))
		"floodlight": glow = rev * (1.0 if rev > 0.9 else 0.75 + 0.25 * signf(sin(Time.get_ticks_msec() * 0.021)))
		"bench": glow = 1.0 if _strike > 0.0 and randf() < 0.6 else 0.0
		"battery":
			var n = auto.net_of(m); glow = 0.0 if n == null else 0.25 + 0.75 * n.charge / maxf(1.0, n.cap)
		_: glow = rev
	if absf(glow - _glow_was) > 0.01:
		_glow_was = glow; _mat.set_shader_parameter("glow", glow)
	_lamp(glow)
	var hurt_k: float = 1.0 - m.hp / m.max_hp
	if m.def.has("smoke") or hurt_k > 0.5 or _smoke != null: _smoke_on(maxf(hot if type in ["cupola", "boiler"] else rev, clampf((hurt_k - 0.45) * 2.0, 0.0, 1.0)), hurt_k > 0.5 or type == "boiler")
	if m.fire > 0.0 or _fire != null: _flames(m.fire > 0.0)
	if m.def.has("loop"):
		var on := rev > 0.03 and d2 < 3600.0
		if on and _loop == null:
			var st = models.loop(String(m.def.loop))
			if st != null:
				_loop = AudioStreamPlayer3D.new(); _loop.stream = st; _loop.bus = "SFX"; _loop.position = Vector3(0, 1.2, 0)
				_loop.attenuation_model = AudioStreamPlayer3D.ATTENUATION_INVERSE_DISTANCE; _loop.unit_size = 5.0; _loop.max_distance = 75.0
				add_child(_loop)
		if _loop != null:
			if on:
				if not _loop.playing: _loop.play(randf() * _loop.stream.get_length())
				_loop.pitch_scale = 0.5 + 0.5 * rev
				_loop.volume_db = linear_to_db(clampf(rev * 1.3, 0.001, 1.0) * float(Settings.v("sfx_vol")))
			elif _loop.playing: _loop.stop()

func _lamp(glow: float) -> void:
	if not type in ["cupola", "floodlight", "bench"]: return
	if _light == null:
		if glow <= 0.02: return
		if type == "floodlight":
			var s := SpotLight3D.new(); s.spot_range = 34.0; s.spot_angle = 54.0; s.spot_angle_attenuation = 0.55; s.spot_attenuation = 0.8; s.light_color = Color(1.0, 0.93, 0.8)
			s.position = Vector3(0, 4.55, 0.35); s.rotation = Vector3(deg_to_rad(-24.0), PI, 0); s.shadow_enabled = true; s.distance_fade_shadow = 30.0; _light = s
		else:
			var o := OmniLight3D.new(); o.omni_range = 8.5 if type == "cupola" else 5.0
			o.light_color = Color(1.0, 0.45, 0.14) if type == "cupola" else Color(0.65, 0.8, 1.0)
			o.position = Vector3(0, 1.35, 1.35) if type == "cupola" else Vector3(0, 1.6, 0.3); _light = o
		_light.distance_fade_enabled = true; _light.distance_fade_begin = 70.0; _light.distance_fade_length = 25.0
		_light.light_specular = 0.6
		add_child(_light)
	_light.visible = glow > 0.02
	_light.light_energy = glow * float({"cupola": 2.6 + _ev * 3.0, "floodlight": 9.0, "bench": 3.0}[type])

func _smoke_on(k: float, dark: bool) -> void:
	if _smoke == null:
		if k < 0.04: return
		_smoke = GPUParticles3D.new(); _smoke.amount = 48 if type in ["cupola", "boiler", ""] else 22; _smoke.lifetime = 7.0 if type in ["cupola", "boiler"] else 3.2
		_smoke.process_material = models.smoke_process(type in ["cupola", "boiler"]); _smoke.draw_pass_1 = models.smoke_quad(dark)
		_smoke.visibility_aabb = AABB(Vector3(-12, -1, -12), Vector3(24, 24, 24)); _smoke.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		var at: Array = D.TYPES[type].get("smoke", [0.0, 1.4, 0.0])
		_smoke.position = Vector3(at[0], at[1], at[2]); _smoke.visibility_range_end = 220.0
		add_child(_smoke)
	_smoke.emitting = k > 0.04
	_smoke.amount_ratio = clampf(k, 0.05, 1.0)

func _flames(on: bool) -> void:
	if _fire == null:
		_fire = GPUParticles3D.new(); _fire.amount = 40; _fire.lifetime = 0.85
		_fire.process_material = models.fire_process(D.half(type, 0)); _fire.draw_pass_1 = models.fire_quad()
		_fire.position = Vector3(0, 0.5, 0); add_child(_fire)
	_fire.emitting = on
