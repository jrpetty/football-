class_name Fx
extends Node3D
## Small one-shot particle bursts: blood, dust, sparks. Emitters are pooled and reused.

var _pools: Dictionary = {}
var _next: Dictionary = {}

func _ready() -> void:
	# everything a first hit needs is made while the game loads, so the first kill does not stutter
	for k in ["blood", "dust", "sparks"]: _pool(k)
	stains = Stains.new(); add_child(stains)

static var _tex_puff: ImageTexture = null
static var _tex_drop: ImageTexture = null
## a ragged little cloud, and a wet drop with a soft edge
static func _puff() -> ImageTexture:
	if _tex_puff == null:
		var n := 64; var img := Image.create(n, n, false, Image.FORMAT_RGBA8)
		var ns := FastNoiseLite.new(); ns.seed = 4; ns.frequency = 0.06; ns.fractal_octaves = 3
		for y in n:
			for x in n:
				var d := Vector2(x + 0.5 - n * 0.5, y + 0.5 - n * 0.5).length() / (n * 0.5)
				var a := smoothstep(1.0, 0.1, d + ns.get_noise_2d(x, y) * 0.55) * smoothstep(1.0, 0.8, d)
				img.set_pixel(x, y, Color(1, 1, 1, a))
		img.generate_mipmaps(); _tex_puff = ImageTexture.create_from_image(img)
	return _tex_puff

static func _drop() -> ImageTexture:
	if _tex_drop == null:
		var n := 32; var img := Image.create(n, n, false, Image.FORMAT_RGBA8)
		for y in n:
			for x in n:
				var q := Vector2((x + 0.5) / n - 0.5, (y + 0.5) / n - 0.5) * Vector2(3.2, 2.1)
				var a := smoothstep(1.0, 0.6, q.length())
				img.set_pixel(x, y, Color.WHITE * Color(1, 1, 1, a))
		img.generate_mipmaps(); _tex_drop = ImageTexture.create_from_image(img)
	return _tex_drop

func _make(col_a: Color, col_b: Color, size: float, speed: float, grav: float, life: float, n: int, spread: float, soft := false) -> CPUParticles3D:
	var p := CPUParticles3D.new()
	p.emitting = false; p.one_shot = true; p.explosiveness = 0.95; p.amount = n; p.lifetime = life
	p.direction = Vector3.UP; p.spread = spread
	p.initial_velocity_min = speed * 0.4; p.initial_velocity_max = speed
	p.gravity = Vector3(0, -grav, 0)
	p.scale_amount_min = size * 0.5; p.scale_amount_max = size
	var grad := Gradient.new(); grad.set_color(0, col_a); grad.set_color(1, Color(col_b.r, col_b.g, col_b.b, 0.0))
	p.color_ramp = grad
	var q := QuadMesh.new(); q.size = Vector2.ONE
	var m := StandardMaterial3D.new()
	m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; m.vertex_color_use_as_albedo = true
	m.billboard_mode = BaseMaterial3D.BILLBOARD_PARTICLES; m.billboard_keep_scale = true; m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.albedo_texture = _puff() if soft else _drop()
	q.material = m; p.mesh = q
	p.angle_min = 0.0; p.angle_max = 360.0
	if soft:
		var grow := Curve.new(); grow.max_value = 1.0; grow.add_point(Vector2(0, 0.35)); grow.add_point(Vector2(1, 1.0)); p.scale_amount_curve = grow
		p.damping_min = 1.0; p.damping_max = 2.0
	p.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(p)
	return p

func _emit(kind: String, at: Vector3, dir: Vector3) -> void:
	_pool(kind)
	var p: CPUParticles3D = _pools[kind][_next[kind]]
	_next[kind] = (int(_next[kind]) + 1) % 6
	p.global_position = at
	p.direction = dir.normalized() if dir.length() > 0.01 else Vector3.UP
	p.restart(); p.emitting = true

func _pool(kind: String) -> void:
	if not _pools.has(kind):
		var list: Array = []
		for i in 6:
			match kind:
				"blood": list.append(_make(Color(0.3, 0.008, 0.008), Color(0.14, 0.0, 0.0), 0.09, 3.4, 9.0, 0.6, 26, 34.0))
				"dust": list.append(_make(Color(0.5, 0.46, 0.38, 0.35), Color(0.5, 0.46, 0.38), 0.7, 1.1, 0.4, 1.1, 9, 60.0, true))
				_: list.append(_make(Color(1.0, 0.8, 0.4), Color(1.0, 0.4, 0.1), 0.03, 5.0, 9.0, 0.35, 10, 50.0))
		_pools[kind] = list; _next[kind] = 0

func blood(at: Vector3, dir: Vector3) -> void:
	_emit("blood", at, dir + Vector3(0, 0.4, 0))
	if randf() < 0.75: stains.spray(at, dir, randf_range(0.7, 1.15))
func dust(at: Vector3) -> void: _emit("dust", at, Vector3.UP)
func sparks(at: Vector3, dir: Vector3) -> void: _emit("sparks", at, dir)

# ------------------------------------------------------------------ what stays
var stains: Stains

## a dark pool where something bled out (Stains keeps it)
func blood_pool(at: Vector3, size := 1.0) -> void: stains.pool(at, size)
