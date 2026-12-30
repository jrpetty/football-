extends Node3D
## What a car throws up and leaves behind: dust from the wheels, tyre smoke, rubber on the road, smoke from a
## dying engine, and the pieces of a fence it went through.

const MARKS := 260

var _dust: CPUParticles3D
var _smoke: CPUParticles3D
var _marks: MultiMeshInstance3D
var _mi := 0
var _last := [Vector3.INF, Vector3.INF]
var _bits: Array = []                  # [node, velocity, spin, age]

static func soft_dot() -> Texture2D:
	var g := Gradient.new(); g.set_color(0, Color(1, 1, 1, 1)); g.set_color(1, Color(1, 1, 1, 0)); g.add_point(0.45, Color(1, 1, 1, 0.45))
	var t := GradientTexture2D.new(); t.gradient = g; t.width = 64; t.height = 64
	t.fill = GradientTexture2D.FILL_RADIAL; t.fill_from = Vector2(0.5, 0.5); t.fill_to = Vector2(0.5, 0.0)
	return t

static func puff(amount: int, life: float, radius: float, s0: float, s1: float, col: Color, up: float) -> CPUParticles3D:
	var c := CPUParticles3D.new()
	c.amount = amount; c.lifetime = life; c.emitting = false; c.local_coords = false
	c.emission_shape = CPUParticles3D.EMISSION_SHAPE_SPHERE; c.emission_sphere_radius = radius
	c.direction = Vector3.UP; c.spread = 50.0; c.gravity = Vector3(0, up, 0)
	c.initial_velocity_min = 0.3; c.initial_velocity_max = 1.4
	c.angle_min = 0.0; c.angle_max = 360.0; c.angular_velocity_min = -30.0; c.angular_velocity_max = 30.0
	c.damping_min = 0.6; c.damping_max = 1.2
	c.scale_amount_min = s1 * 0.6; c.scale_amount_max = s1
	var cu := Curve.new(); cu.add_point(Vector2(0, s0 / s1)); cu.add_point(Vector2(1, 1)); c.scale_amount_curve = cu
	var g := Gradient.new(); g.set_color(0, Color(col, 0.0)); g.set_color(1, Color(col, 0.0)); g.add_point(0.12, col); g.add_point(0.45, Color(col, col.a * 0.6))
	c.color_ramp = g
	var q := QuadMesh.new(); q.size = Vector2.ONE
	var m := StandardMaterial3D.new()
	m.albedo_texture = soft_dot(); m.vertex_color_use_as_albedo = true
	m.shading_mode = BaseMaterial3D.SHADING_MODE_PER_VERTEX
	m.billboard_mode = BaseMaterial3D.BILLBOARD_PARTICLES; m.billboard_keep_scale = true; m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.disable_receive_shadows = true
	q.material = m; c.mesh = q
	c.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	return c

func _ready() -> void:
	_dust = puff(70, 1.5, 0.5, 0.35, 2.1, Color(0.47, 0.42, 0.34, 0.34), 0.25); add_child(_dust)
	_smoke = puff(36, 2.4, 0.25, 0.3, 1.9, Color(0.16, 0.16, 0.17, 0.55), 1.1); add_child(_smoke)
	_smoke.initial_velocity_max = 0.8
	var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_colors = true
	var q := PlaneMesh.new(); q.size = Vector2(0.19, 1.0)
	var mat := StandardMaterial3D.new(); mat.albedo_color = Color(0.02, 0.02, 0.022); mat.vertex_color_use_as_albedo = true
	mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; mat.roughness = 0.75; mat.render_priority = 1
	q.material = mat; mm.mesh = q; mm.instance_count = MARKS
	for i in MARKS:
		mm.set_instance_transform(i, Transform3D(Basis.from_scale(Vector3.ONE * 0.001), Vector3(0, -400, 0)))
		mm.set_instance_color(i, Color(1, 1, 1, 0))
	_marks = MultiMeshInstance3D.new(); _marks.multimesh = mm; _marks.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	_marks.custom_aabb = AABB(Vector3(-400, -20, -400), Vector3(800, 120, 800))
	add_child(_marks)

func clear() -> void:
	stop()
	for i in MARKS: _marks.multimesh.set_instance_transform(i, Transform3D(Basis.from_scale(Vector3.ONE * 0.001), Vector3(0, -400, 0)))
	for b in _bits: b[0].queue_free()
	_bits.clear()

func stop() -> void:
	_dust.emitting = false; _smoke.emitting = false; _last = [Vector3.INF, Vector3.INF]

func frame(dt: float, car, w: Dictionary, wet: float) -> void:
	var sp: float = absf(car.speed)
	var rear: Vector3 = car.to_world(Vector3(0, 0.12, float(w.z[1]) - 0.2))
	var loose: bool = car.surface != "road"
	var sm: bool = not loose and car.skid > 0.45 and sp > 4.0
	_dust.emitting = not car.airborne and ((loose and sp > 4.5 and wet < 0.5) or sm)
	if _dust.emitting:
		_dust.global_position = rear
		_dust.emission_sphere_radius = 0.75
		var c := Color(0.62, 0.62, 0.62, 0.3) if sm else (Color(0.47, 0.42, 0.34, 0.34) if car.surface == "dirt" else Color(0.4, 0.39, 0.31, 0.2))
		_dust.color = c / Color(0.47, 0.42, 0.34, 0.34)
		_dust.speed_scale = 1.0
	var boil: float = clampf((car.parts.temp - 1.12) / 0.35, 0.0, 1.0)
	_smoke.emitting = (car.condition < 30.0 and car.running()) or boil > 0.0
	if _smoke.emitting:
		_smoke.global_position = car.to_world(Vector3(0, float(car.hull.low) + 0.05, float(car.hull.z1) - 0.7))
		_smoke.color = Color(5.2, 5.2, 5.2, 0.35 + 0.5 * boil) if boil > 0.0 else Color(1, 1, 1, 1.0 if car.condition < 12.0 else 0.55)
	# rubber
	if not loose and car.skid > 0.35 and not car.airborne and sp > 2.0:
		for i in 2:
			var p: Vector3 = car.to_world(Vector3((0.5 - i) * float(w.track), 0.0, float(w.z[1])))
			p.y = WorldData.height_at(p.x, p.z)
			var q: Vector3 = _last[i]
			if q == Vector3.INF or q.distance_to(p) > 2.5: _last[i] = p
			elif q.distance_to(p) > 0.4:
				var d := p - q
				var n := WorldData.normal_at(p.x, p.z)
				var zv := d.normalized(); var xv := n.cross(zv).normalized(); var yv := zv.cross(xv)
				_marks.multimesh.set_instance_transform(_mi, Transform3D(Basis(xv, yv, zv * (d.length() + 0.05)), (p + q) * 0.5 + yv * 0.022))
				_marks.multimesh.set_instance_color(_mi, Color(1, 1, 1, clampf(car.skid, 0.0, 1.0) * 0.62))
				_mi = (_mi + 1) % MARKS
				_last[i] = p
	else:
		_last = [Vector3.INF, Vector3.INF]

## something light was hit: a copy of it goes flying
func fling(node: Node3D, xf: Transform3D, vel: Vector3) -> void:
	add_child(node); node.global_transform = xf
	_bits.append([node, vel, Vector3(randf_range(-5, 5), randf_range(-3, 3), randf_range(-5, 5)), 0.0, xf.origin.y])
	if _bits.size() > 16:
		_bits[0][0].queue_free(); _bits.remove_at(0)

func tick(dt: float) -> void:
	for i in range(_bits.size() - 1, -1, -1):
		var b: Array = _bits[i]
		var n: Node3D = b[0]
		b[3] += dt
		if b[3] > 14.0:
			n.scale = n.scale * exp(-dt * 6.0)
			if b[3] > 15.0:
				n.queue_free(); _bits.remove_at(i)
			continue
		var v: Vector3 = b[1]
		if v == Vector3.ZERO: continue
		v.y -= 11.0 * dt
		var p := n.global_position; var step := v * dt; var l := step.length()
		if l > 0.001:
			var h := WorldData.raycast(p + Vector3(0, 0.3, 0), step / l, l + 0.3)
			if h.t < l + 0.3 and h.normal.y == 0.0:
				v = (v - h.normal * v.dot(h.normal) * 1.3) * 0.5; step = Vector3(0, step.y, 0)
		p += step
		var s: Vector3 = b[2]
		if s.length() > 0.01: n.global_basis = Basis(s.normalized(), s.length() * dt) * n.global_basis
		var g := WorldData.height_at(p.x, p.z) + 0.08
		if p.y <= g and v.y < 0.0:
			p.y = g
			v = Vector3(v.x * 0.45, -v.y * 0.25, v.z * 0.45); b[2] = s * 0.35
			if v.length() < 0.9: v = Vector3.ZERO
		b[1] = v; n.global_position = p
