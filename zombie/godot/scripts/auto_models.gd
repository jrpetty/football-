extends Node3D
## What the works look and sound like: the models (assets/auto/*.glb, made by scripts/blender/auto), their one material
## (photographed metal, rust, paint, timber, brick in texture arrays), the smoke, the sound loops, ore on its way down a
## chute, and what is left when a machine comes down. A machine's body is one mesh whose vertices know which part they
## belong to; auto_vis.gd moves the parts in the shader when it is put up, taken down or blown apart.

const D := preload("res://scripts/auto_defs.gd")
const Vis := preload("res://scripts/auto_vis.gd")
const DIR := "res://assets/auto/"

var auto                               # sys_auto.gd
var ghosts: Array = []                 # bodies without a machine: coming apart, or wreckage
var all: Array = []
var _scenes: Dictionary = {}
var _info: Dictionary = {}             # type -> {parts: [[cx, cy, cz, size]...], moving: {...}}
var _mats: Dictionary = {}
var _goods: Dictionary = {}
var _snd: Dictionary = {}
var _pool: Array = []
var _pi := 0
var _loops: Dictionary = {}
var _tumble: Array = []                # bits of ore rolling down a chute: {at, vel, id, t, y, rot, spin}
var _tumble_mm: MultiMeshInstance3D
var _slam_t := 0.0
var _boom_t := 0.0                    # until the next part may land with its whole weight
var _bit := 0
var _step := 0

func _ready() -> void:
	var f := FileAccess.open(DIR + "parts.json", FileAccess.READ)
	if f != null:
		var o = JSON.parse_string(f.get_as_text())
		if o is Dictionary: _info = o
	for i in 12:
		var p := AudioStreamPlayer3D.new()
		p.attenuation_model = AudioStreamPlayer3D.ATTENUATION_INVERSE_DISTANCE; p.unit_size = 7.0; p.max_distance = 120.0; p.panning_strength = 1.1; p.bus = "SFX"
		add_child(p); _pool.append(p)

func reset() -> void:
	for v in ghosts: v.queue_free()
	ghosts.clear(); all.clear(); _tumble.clear()
	if _tumble_mm != null: _tumble_mm.multimesh.visible_instance_count = 0

# ------------------------------------------------------------------ assets
## "body": machines; "build": the same while its parts are on the move; "goods", "line": the MultiMeshes
func material(kind: String) -> ShaderMaterial:
	if not _mats.has(kind):
		var m := ShaderMaterial.new()
		m.shader = load("res://scripts/auto_%s.gdshader" % kind)
		for t in ["a", "n"]:
			var path := DIR + "worn_%s.webp" % t
			if ResourceLoader.exists(path): m.set_shader_parameter("worn_" + t, load(path))
		_mats[kind] = m
	return _mats[kind]

func info(type: String) -> Dictionary:
	if not _info.has(type) or not _info[type].has("parts"): scene(type)
	return _info.get(type, {"parts": []})

func scene(type: String) -> PackedScene:
	if not _scenes.has(type):
		var path := DIR + type + ".glb"
		_scenes[type] = load(path) if ResourceLoader.exists(path) else _stand_in(type)
	return _scenes[type]

func thumb(type: String) -> Texture2D:
	var path := DIR + "icons/%s.webp" % type
	return load(path) if ResourceLoader.exists(path) else null

## a plain copy for the placer's ghost and for windows
func dummy(type: String) -> Node3D:
	var n: Node3D = scene(type).instantiate()
	_dress(n, material("body"))
	return n

func _dress(n: Node, mat: Material) -> void:
	if n is MeshInstance3D and n.mesh != null:
		for i in n.mesh.get_surface_count(): n.set_surface_override_material(i, mat)
	for c in n.get_children(): _dress(c, mat)

## boxes where the solid parts are, for a machine without a model
func _stand_in(type: String) -> PackedScene:
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	var parts: Array = []
	var solids: Array = D.TYPES[type].get("solid", [])
	if solids.is_empty(): solids = [[-0.5, 0, -1, 0.5, 0.75, 1]]
	for i in solids.size():
		var s: Array = solids[i]
		var mn := Vector3(s[0], s[1], s[2]); var mx := Vector3(s[3], s[4], s[5])
		_box(st, mn, mx, i)
		var c := (mn + mx) * 0.5
		parts.append([c.x, c.y, c.z, (mx - mn).length()])
	var mi := MeshInstance3D.new(); mi.name = "body"; mi.mesh = st.commit()
	var root := Node3D.new(); root.name = type; root.add_child(mi); mi.owner = root
	var ps := PackedScene.new(); ps.pack(root); root.free()
	_info[type] = {"parts": parts}
	return ps

static func _box(st: SurfaceTool, mn: Vector3, mx: Vector3, part: int, layer := 0) -> void:
	for a in 3:
		for s in 2:
			var n := Vector3.ZERO; n[a] = 1.0 if s else -1.0
			var u := (a + 1) % 3; var v := (a + 2) % 3
			var q: Array = []
			for k in [[0, 0], [1, 0], [1, 1], [0, 1]]:
				var p := Vector3.ZERO
				p[a] = mx[a] if s else mn[a]; p[u] = mx[u] if k[0] else mn[u]; p[v] = mx[v] if k[1] else mn[v]
				q.append(p)
			for i in ([0, 2, 1, 0, 3, 2] if s else [0, 1, 2, 0, 2, 3]):
				st.set_normal(n); st.set_uv(Vector2(q[i][u], q[i][v])); st.set_uv2(Vector2(layer * 16.0, part)); st.set_color(Color(1, 0.3, 0.2, 0))
				st.set_tangent(Plane(Vector3.RIGHT if a != 0 else Vector3.BACK, 1.0))
				st.add_vertex(q[i])

## meshes of goods.glb: ore, ingot, plate, rod, coil, block, crate, line, bend_l, bend_r, line2, bend_l2, bend_r2, trestle
func goods(shape: String) -> Mesh:
	if _goods.is_empty() and ResourceLoader.exists(DIR + "goods.glb"):
		var n: Node = load(DIR + "goods.glb").instantiate()
		for c in n.find_children("*", "MeshInstance3D", true, false): _goods[String(c.name)] = c.mesh
		n.free()
	if not _goods.has(shape):
		var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
		var b := {"ore": [-0.17, 0, -0.17, 0.17, 0.26, 0.17], "ingot": [-0.1, 0, -0.26, 0.1, 0.12, 0.26], "plate": [-0.26, 0, -0.26, 0.26, 0.05, 0.26], "rod": [-0.1, 0, -0.4, 0.1, 0.1, 0.4], "trestle": [-0.4, 0, -0.05, 0.4, 1, 0.05],
			"line": [-0.42, -0.14, -1, 0.42, 0, 1], "bend_l": [-0.9, -0.14, -0.9, 0.9, 0, 0.9], "bend_r": [-0.9, -0.14, -0.9, 0.9, 0, 0.9]}
		var s: Array = b.get(shape.trim_suffix("2"), [-0.2, 0, -0.2, 0.2, 0.28, 0.2])
		_box(st, Vector3(s[0], s[1], s[2]), Vector3(s[3], s[4], s[5]), 0)
		_goods[shape] = st.commit()
	return _goods[shape]

# ------------------------------------------------------------------ sound
func stream(name_: String) -> AudioStream:
	if not _snd.has(name_):
		var path := "res://assets/sfx/auto/%s.wav" % name_
		_snd[name_] = load(path) if ResourceLoader.exists(path) else null
	return _snd[name_]

func sound(name_: String, pos: Vector3, vol := 1.0, pitch := 1.0) -> void:
	var st: AudioStream = null
	for k in 4:
		st = stream("%s_%d" % [name_, randi() % 3])
		if st != null: break
	if st == null: st = stream(name_)
	if st == null: return
	if auto.game.player != null and pos.distance_squared_to(auto.game.player.pos) > 14400.0: return
	var p: AudioStreamPlayer3D = _pool[_pi]; _pi = (_pi + 1) % _pool.size()
	p.stream = st; p.volume_db = linear_to_db(clampf(vol * float(Settings.v("sfx_vol")), 0.0001, 3.0)) + 4.0
	p.pitch_scale = pitch * randf_range(0.93, 1.07); p.global_position = pos
	p.play()

func loop(name_: String) -> AudioStream:
	if not _loops.has(name_):
		var st = stream("loop_" + name_)
		if st is AudioStreamWAV:
			st.loop_mode = AudioStreamWAV.LOOP_FORWARD; st.loop_begin = 0
			st.loop_end = int(st.get_length() * st.mix_rate)
		_loops[name_] = st
	return _loops[name_]

# ------------------------------------------------------------------ machines
func added(m, still: bool) -> void:
	var v := Vis.new()
	v.models = self; v.auto = auto; v.m = m; v.name = "%s_%d" % [m.type, m.id]
	add_child(v); v.setup(m.type, still)
	m.vis = v; all.append(v)

func gone(m, _silent: bool) -> void:
	if m.vis == null: return
	all.erase(m.vis); m.vis.queue_free(); m.vis = null

## its body flies apart and lies about for a while
func wreck(m, blast: bool) -> void:
	if m.vis == null: return
	var v = _ghost(m); v.burst(blast)
	var at: Vector3 = m.centre() + Vector3(0, 1.0, 0)
	shake(at, 0.5 if blast else 0.25, 30.0)
	sound("crash", at, 1.4)
	if blast: Sfx.play("explosion", {"pos": at})

## unbolted piece by piece
func taken_down(m) -> void:
	if m.belt:
		landed(Vector3(m.cx, m.h1, m.cz)); return
	if m.vis != null: _ghost(m).unbolt()

func _ghost(m) -> Node3D:
	var v := Vis.new()
	v.models = self; v.auto = auto; v.name = "Ghost"
	add_child(v); v.stand(m); v.setup(m.type, true)
	ghosts.append(v)
	return v

func frame(dt: float) -> void:
	_step += 1
	_slam_t = maxf(0.0, _slam_t - dt); _boom_t = maxf(0.0, _boom_t - dt)
	var cam: Vector3 = auto.game.player.pos if auto.game.player != null else Vector3.ZERO
	for v in all: v.frame(dt, cam, _step)
	for i in range(ghosts.size() - 1, -1, -1):
		ghosts[i].frame(dt, cam, _step)
		if ghosts[i].done:
			ghosts[i].queue_free(); ghosts.remove_at(i)
	_roll(dt)

# ------------------------------------------------------------------ small events
func shake(at: Vector3, k: float, reach: float) -> void:
	var p = auto.game.player
	if p == null: return
	var d: float = at.distance_to(p.pos)
	if d < reach: p.cam_shake = maxf(p.cam_shake, k * (1.0 - d / reach))

## a part of a machine slams home
func slam(at: Vector3, big: float, heavy := true) -> void:
	var fx = auto.game.get("fx")
	if fx != null:
		if heavy and randf() < 0.8: fx.sparks(at, Vector3(randf() - 0.5, 0.8, randf() - 0.5))
		if big > 0.8 or not heavy: fx.dust(at)
	if _slam_t <= 0.0:
		# (one part comes down hard, those close behind it clank and bolt on: twenty slams in two seconds are an explosion)
		_slam_t = 0.07; var tone := clampf(1.35 - big * 0.2, 0.65, 1.4)
		if heavy and _boom_t <= 0.0: _boom_t = 0.7; sound("slam", at, 0.4 + big * 0.25, tone)
		else: _bit += 1; sound(["clank", "rivet", "knock"][_bit % 3], at, 0.35 + big * 0.2, tone)
	shake(at, clampf(0.06 + big * 0.07, 0.05, 0.3), 16.0)

func landed(at: Vector3) -> void: slam(at, 0.5, randf() < 0.5)

# ------------------------------------------------------------------ ore on its way down a chute
func tumble(at: Vector3, vel: Vector3, id: String, life: float, rest: float) -> void:
	if _tumble.size() < 48: _tumble.append({"p": at, "v": vel, "id": id, "t": 0.0, "life": life, "y": rest, "r": Vector3(randf(), randf(), randf()) * TAU, "w": Vector3(randf_range(4, 9), randf_range(-4, 4), randf_range(-3, 3)), "s": randf_range(0.7, 1.0)})

func _roll(dt: float) -> void:
	if _tumble.is_empty() and _tumble_mm == null: return
	if _tumble_mm == null:
		var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_colors = true; mm.use_custom_data = true; mm.mesh = goods("ore"); mm.instance_count = 48
		_tumble_mm = MultiMeshInstance3D.new(); _tumble_mm.multimesh = mm; _tumble_mm.material_override = material("goods")
		_tumble_mm.custom_aabb = AABB(Vector3(-420, -40, -420), Vector3(840, 160, 840)); add_child(_tumble_mm)
	var mm: MultiMesh = _tumble_mm.multimesh
	for i in range(_tumble.size() - 1, -1, -1):
		var c: Dictionary = _tumble[i]
		c.t += dt; c.v.y -= 9.8 * dt
		c.p += c.v * dt
		var floor_y: float = c.y
		if c.p.y < floor_y:
			c.p.y = floor_y
			if c.v.y < -1.0: c.v.y *= -0.28
			else: c.v.y = 0.0
		c.r += c.w * dt
		if c.t > c.life: _tumble.remove_at(i)
	var n := _tumble.size()
	for i in n:
		var c: Dictionary = _tumble[i]
		var k: float = c.s * clampf((c.life - c.t) * 6.0, 0.0, 1.0)
		mm.set_instance_transform(i, Transform3D(Basis.from_euler(c.r).scaled(Vector3(k, k, k)), c.p + Vector3(0, 0.1, 0)))
		mm.set_instance_color(i, D.tint_of(c.id)); mm.set_instance_custom_data(i, Color(0, 0, 0, 0))
	mm.visible_instance_count = n

# ------------------------------------------------------------------ smoke and flame
var _sm: Dictionary = {}

func smoke_quad(dark: bool) -> Mesh:
	var key := "smoke%s" % dark
	if not _sm.has(key):
		var q := QuadMesh.new(); q.size = Vector2.ONE
		var mat := ShaderMaterial.new(); mat.shader = load("res://scripts/auto_smoke.gdshader")
		mat.set_shader_parameter("tex", _cloud()); mat.set_shader_parameter("tone", Color(0.07, 0.065, 0.06) if dark else Color(0.33, 0.32, 0.31))
		mat.set_shader_parameter("day", float(auto.game.sky.daylight)); q.material = mat; _sm[key] = q; _sm[key + "m"] = mat
	return _sm[key]

func _cloud() -> Texture2D:
	if not _sm.has("tex"):
		var n := 128; var img := Image.create(n, n, false, Image.FORMAT_RGBA8)
		var a := FastNoiseLite.new(); a.seed = 11; a.frequency = 0.022; a.fractal_octaves = 5
		for y in n:
			for x in n:
				var q := Vector2(x + 0.5 - n * 0.5, y + 0.5 - n * 0.5) / (n * 0.5)
				var h := a.get_noise_2d(x, y) * 1.1
				var d := q.length()
				var v := clampf((1.0 - d) * 1.5 + h * 0.9 - 0.12, 0.0, 1.0) * smoothstep(1.0, 0.7, d)
				var hx := a.get_noise_2d(x + 2, y) * 1.1 - h; var hy := a.get_noise_2d(x, y + 2) * 1.1 - h
				img.set_pixel(x, y, Color(clampf(0.5 + q.x * 0.4 - hx * 2.5, 0, 1), clampf(0.5 - q.y * 0.4 + hy * 2.5, 0, 1), clampf(0.5 + h, 0, 1), v))
		img.generate_mipmaps(); _sm["tex"] = ImageTexture.create_from_image(img)
	return _sm["tex"]

func smoke_process(tall: bool) -> ParticleProcessMaterial:
	var key := "proc%s" % tall
	if not _sm.has(key):
		var p := ParticleProcessMaterial.new()
		p.emission_shape = ParticleProcessMaterial.EMISSION_SHAPE_SPHERE; p.emission_sphere_radius = 0.12 if tall else 0.03
		p.direction = Vector3.UP; p.spread = 9.0 if tall else 16.0
		p.initial_velocity_min = 2.2 if tall else 0.9; p.initial_velocity_max = 3.4 if tall else 1.5
		p.gravity = Vector3(0.35, 0.12, 0.18); p.damping_min = 0.25; p.damping_max = 0.5
		p.scale_min = 1.9 if tall else 0.6; p.scale_max = 3.0 if tall else 1.0
		var c := Curve.new(); c.add_point(Vector2(0, 0.14)); c.add_point(Vector2(0.35, 0.55)); c.add_point(Vector2(1, 1.0))
		var ct := CurveTexture.new(); ct.curve = c; p.scale_curve = ct
		p.angle_min = 0.0; p.angle_max = 360.0; p.angular_velocity_min = -14.0; p.angular_velocity_max = 14.0
		var g := Gradient.new(); g.offsets = PackedFloat32Array([0.0, 0.08, 0.5, 1.0]); g.colors = PackedColorArray([Color(1, 1, 1, 0), Color(1, 1, 1, 0.85), Color(1, 1, 1, 0.5), Color(1, 1, 1, 0)])
		var gt := GradientTexture1D.new(); gt.gradient = g; p.color_ramp = gt
		p.turbulence_enabled = tall; p.turbulence_noise_strength = 0.8; p.turbulence_noise_scale = 3.0; p.turbulence_influence_min = 0.02; p.turbulence_influence_max = 0.09
		_sm[key] = p
	return _sm[key]

func fire_process(half: Vector2) -> ParticleProcessMaterial:
	var p := ParticleProcessMaterial.new()
	p.emission_shape = ParticleProcessMaterial.EMISSION_SHAPE_BOX; p.emission_box_extents = Vector3(half.x * 0.35, 0.4, half.y * 0.35)
	p.direction = Vector3.UP; p.spread = 12.0; p.initial_velocity_min = 1.2; p.initial_velocity_max = 2.4; p.gravity = Vector3(0.2, 1.2, 0.1)
	p.scale_min = 0.5; p.scale_max = 1.15
	var c := Curve.new(); c.add_point(Vector2(0, 0.5)); c.add_point(Vector2(0.25, 1.0)); c.add_point(Vector2(1, 0.1)); var ct := CurveTexture.new(); ct.curve = c; p.scale_curve = ct
	p.angle_min = 0.0; p.angle_max = 360.0
	return p

func fire_quad() -> Mesh:
	if not _sm.has("fire"):
		var q := QuadMesh.new(); q.size = Vector2.ONE
		var mat := ShaderMaterial.new(); mat.shader = load("res://scripts/auto_flame.gdshader")
		mat.set_shader_parameter("tex", _cloud())
		q.material = mat; _sm["fire"] = q
	return _sm["fire"]

var _day := -1.0
func light_smoke(day: float) -> void:
	if absf(day - _day) < 0.02 or _sm.is_empty(): return
	_day = day
	for k in ["smoketruem", "smokefalsem"]:
		if _sm.has(k): _sm[k].set_shader_parameter("day", day)
