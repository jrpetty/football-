class_name Fx
extends Node3D
## Small one-shot particle bursts: blood, dust, sparks. Emitters are pooled and reused.

var _pools: Dictionary = {}
var _next: Dictionary = {}

func _ready() -> void:
	# everything a first hit needs is made while the game loads, so the first kill does not stutter
	for k in ["blood", "mist", "dust", "sparks"]: _pool(k)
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

func _make(col_a: Color, col_b: Color, size: float, speed: float, grav: float, life: float, n: int, spread: float, soft := false, lit := false) -> CPUParticles3D:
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
	if lit:         # dust is as bright as the light it hangs in: grey at noon, nothing you would notice at night
		m.shading_mode = BaseMaterial3D.SHADING_MODE_PER_VERTEX; m.metallic_specular = 0.0; m.roughness = 1.0; m.backlight_enabled = true; m.backlight = Color(0.55, 0.52, 0.46)
	q.material = m; p.mesh = q
	p.angle_min = 0.0; p.angle_max = 360.0
	if soft:
		var grow := Curve.new(); grow.max_value = 1.0; grow.add_point(Vector2(0, 0.35)); grow.add_point(Vector2(1, 1.0)); p.scale_amount_curve = grow
		p.damping_min = 1.0; p.damping_max = 2.0
	p.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(p)
	return p

## wet drops: real little bodies, drawn out along their flight and lit by whatever light there is
func _drops() -> CPUParticles3D:
	var p := CPUParticles3D.new(); p.emitting = false; p.one_shot = true; p.explosiveness = 0.9; p.amount = 90; p.lifetime = 0.75; p.spread = 30.0; p.particle_flag_align_y = true
	p.initial_velocity_min = 0.6; p.initial_velocity_max = 4.6; p.gravity = Vector3(0, -9.8, 0); p.scale_amount_min = 0.35; p.scale_amount_max = 1.5; p.emission_shape = CPUParticles3D.EMISSION_SHAPE_SPHERE; p.emission_sphere_radius = 0.05
	var thin := Curve.new(); thin.max_value = 1.0; thin.add_point(Vector2(0, 1.0)); thin.add_point(Vector2(0.7, 0.8)); thin.add_point(Vector2(1, 0.0)); p.scale_amount_curve = thin
	var s := SphereMesh.new(); s.radius = 0.0026; s.height = 0.0125; s.radial_segments = 6; s.rings = 3
	var m := StandardMaterial3D.new(); m.albedo_color = Color(0.145, 0.004, 0.003); m.roughness = 0.42; m.metallic_specular = 0.22        # wet, but it must not take the colour of the sky
	s.material = m; p.mesh = s; p.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; add_child(p); return p

## chips of wood, grit and splinters of stone: little solid pieces that tumble
func _bits(col: Color, size: Vector3, n: int, speed: float) -> CPUParticles3D:
	var p := CPUParticles3D.new(); p.emitting = false; p.one_shot = true; p.explosiveness = 0.95; p.amount = n; p.lifetime = 0.9; p.spread = 42.0
	p.initial_velocity_min = speed * 0.35; p.initial_velocity_max = speed; p.gravity = Vector3(0, -9.8, 0); p.scale_amount_min = 0.35; p.scale_amount_max = 1.3; p.emission_shape = CPUParticles3D.EMISSION_SHAPE_SPHERE; p.emission_sphere_radius = 0.04
	p.particle_flag_rotate_y = true; p.angle_min = 0.0; p.angle_max = 360.0; p.angular_velocity_min = -720.0; p.angular_velocity_max = 720.0; p.hue_variation_min = -0.02; p.hue_variation_max = 0.02
	var thin := Curve.new(); thin.max_value = 1.0; thin.add_point(Vector2(0, 1.0)); thin.add_point(Vector2(0.8, 1.0)); thin.add_point(Vector2(1, 0.0)); p.scale_amount_curve = thin
	var b := BoxMesh.new(); b.size = size; var m := StandardMaterial3D.new(); m.albedo_color = col; m.roughness = 0.95; m.metallic_specular = 0.2; b.material = m
	p.mesh = b; p.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; add_child(p); return p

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
				"blood": list.append(_drops())
				"chips": list.append(_bits(Color(0.56, 0.38, 0.20), Vector3(0.030, 0.006, 0.014), 16, 3.4))
				"bark": list.append(_bits(Color(0.20, 0.145, 0.10), Vector3(0.022, 0.006, 0.016), 9, 2.2))
				"grit": list.append(_bits(Color(0.36, 0.35, 0.33), Vector3(0.012, 0.010, 0.012), 14, 3.6))
				"mist": list.append(_make(Color(0.055, 0.004, 0.004, 0.42), Color(0.03, 0.002, 0.002), 0.30, 1.3, 1.6, 0.42, 6, 38.0, true))
				"dust": list.append(_make(Color(0.5, 0.46, 0.38, 0.35), Color(0.5, 0.46, 0.38), 0.7, 1.1, 0.4, 1.1, 9, 60.0, true, true))
				_: list.append(_make(Color(1.0, 0.8, 0.4), Color(1.0, 0.4, 0.1), 0.03, 5.0, 9.0, 0.35, 10, 50.0))
		_pools[kind] = list; _next[kind] = 0

func blood(at: Vector3, dir: Vector3) -> void:
	_emit("blood", at, dir + Vector3(0, 0.4, 0)); _emit("mist", at, dir + Vector3(0, 0.2, 0))
	if randf() < 0.75: stains.spray(at, dir, randf_range(0.7, 1.15))
func chips(at: Vector3, dir: Vector3, fresh := true) -> void:
	_emit("bark", at, dir)
	if fresh: _emit("chips", at, dir)
func grit(at: Vector3, dir: Vector3) -> void: _emit("grit", at, dir)
## something long and heavy lands: dust all along it, and what it shakes loose
func thump(mid: Vector3, along: Vector3, length: float) -> void:
	var b := Basis(along.normalized(), Vector3.UP, along.normalized().cross(Vector3.UP).normalized()).orthonormalized()
	var d := _make(Color(0.46, 0.42, 0.34, 0.34), Color(0.46, 0.42, 0.34), 2.6, 2.4, -0.05, 2.6, 60, 75.0, true, true); d.damping_min = 1.2; d.damping_max = 2.2
	var c := _bits(Color(0.22, 0.17, 0.11), Vector3(0.05, 0.008, 0.02), 90, 3.6); c.spread = 70.0; c.lifetime = 1.3
	for p in [d, c]:
		p.emission_shape = CPUParticles3D.EMISSION_SHAPE_BOX; p.emission_box_extents = Vector3(length * 0.5, 0.1, 0.45); p.global_transform = Transform3D(b, mid); p.emitting = true
		get_tree().create_timer(3.2).timeout.connect(p.queue_free)
func dust(at: Vector3) -> void: _emit("dust", at, Vector3.UP)
func sparks(at: Vector3, dir: Vector3) -> void: _emit("sparks", at, dir)

# ------------------------------------------------------------------ what stays
var stains: Stains

## a dark pool where something bled out (Stains keeps it)
func blood_pool(at: Vector3, size := 1.0) -> void: stains.pool(at, size)
