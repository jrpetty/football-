extends Node3D
## Fire and blast: flames drawn as upright sheets with a moving noise in them, smoke, embers, light, scorched
## ground, flying dirt. Nothing here decides anything; sys_throw.gd does.

const VFx := preload("res://scripts/veh_fx.gd")

static var _shader: Shader = null
static var _scorch: Texture2D = null
static var _scorch_sh: Shader = null
var _burns: Array = []                 # scorch marks on the ground
var _bodies: MultiMeshInstance3D       # flames on whoever is alight
var _blasts: Array = []                # [node, light, age, flash strength, fire material]

static func flame_shader() -> Shader:
	if _shader == null:
		_shader = Shader.new()
		_shader.code = """shader_type spatial;
render_mode unshaded, blend_premul_alpha, cull_disabled, depth_draw_never, shadows_disabled, fog_disabled;
uniform float power = 1.0;
uniform float time = 0.0;
uniform float ball = 0.0;       // 1 = a rolling ball of fire that turns to smoke; `power` is then its heat, `fade` its body
uniform float fade = 1.0;
uniform float day = 1.0;
varying float seed;
varying float strength;
float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float noise(vec2 p) {
	vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
	return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}
float fbm(vec2 p) { return noise(p) * 0.55 + noise(p * 2.1 + 7.3) * 0.3 + noise(p * 4.3 + 3.1) * 0.15; }
void vertex() {
	seed = INSTANCE_CUSTOM.x * 61.0; strength = INSTANCE_CUSTOM.y;
	// stands upright, turned to the camera
	vec3 at = MODEL_MATRIX[3].xyz; vec3 to = CAMERA_POSITION_WORLD - at; to.y = 0.0;
	vec3 z = normalize(to + vec3(0.0001, 0.0, 0.0)); vec3 x = normalize(cross(vec3(0.0, 1.0, 0.0), z));
	float sx = length(MODEL_MATRIX[0].xyz); float sy = length(MODEL_MATRIX[1].xyz) * mix(0.25, 1.0, power);
	vec3 w = at + x * VERTEX.x * sx + vec3(0.0, 1.0, 0.0) * (VERTEX.y + 0.5) * sy + z * 0.12 * sx;
	w.y += dot(INSTANCE_CUSTOM.zw, w.xz - at.xz);          // its foot follows the slope
	vec4 v = VIEW_MATRIX * vec4(w, 1.0);
	if (ball > 0.5) { v = VIEW_MATRIX * vec4(at, 1.0); v.xy += VERTEX.xy * sx; }
	POSITION = PROJECTION_MATRIX * v;
}
vec3 heat(float f) {
	vec3 c = mix(vec3(0.62, 0.06, 0.006), vec3(1.15, 0.33, 0.035), smoothstep(0.02, 0.35, f));
	return mix(c, vec3(1.7, 0.95, 0.27), smoothstep(0.4, 0.9, f));
}
void fragment() {
	vec2 uv = vec2(UV.x - 0.5, 1.0 - UV.y);
	float t = time * 1.5 + seed;
	if (ball > 0.5) {
		vec2 q = UV - 0.5; float r = length(q) * 2.0; float sp = seed + time * 0.25;
		vec2 turn = vec2(q.x * cos(sp) - q.y * sin(sp), q.x * sin(sp) + q.y * cos(sp));
		float b = fbm(turn * 3.4 + seed); float s = fbm(turn * 7.0 - seed + time * 0.5);
		float d = 1.0 - smoothstep(0.45, 0.95, r + (b - 0.5) * 0.9);
		float h = clamp(power * 1.7 - r * 0.45 - (s * 0.75 + b * 0.5) + 0.12, 0.0, 1.0);
		vec3 soot = vec3(0.26, 0.24, 0.222) * (0.12 + b * 1.7 - q.y * 0.7) * (0.12 + day);
		float al = d * fade * strength;
		ALBEDO = mix(soot, heat(h) * 1.25, smoothstep(0.0, 0.16, h)) * al; ALPHA = al * 0.92;
	} else {
	// a sheet of fire: rising noise, eaten away with height and toward the sides, so that it breaks into tongues
	float n = fbm(vec2(uv.x * 3.4 + seed, uv.y * 1.5 - t * 1.15));
	float n2 = fbm(vec2(uv.x * 7.5 - seed + (n - 0.5) * 1.2, uv.y * 3.0 - t * 1.9));
	float side = 1.0 - smoothstep(0.12, 0.47, abs(uv.x) + (n2 - 0.5) * 0.12 + uv.y * 0.12);
	float f = (n * 0.95 + n2 * 0.65 + 0.12 - pow(uv.y, 0.85) * 1.18) * side - 0.13;
	f *= smoothstep(0.0, 0.26, uv.y - uv.x * uv.x * 1.1 + (n2 - 0.5) * 0.10);           // the foot of it is round, never a line on the ground
	f = clamp(f, 0.0, 1.0) * strength * smoothstep(0.0, 0.25, power);
	float a = smoothstep(0.0, 0.34, f);
	// sheets behind one another settle on the colour of the nearest instead of adding up to white
	float thick = a * mix(0.34, 0.74, smoothstep(0.1, 0.7, f));
	ALBEDO = heat(f) * thick;
	ALPHA = thick;
	}
}
"""
	return _shader

static func _flame_mesh(n: int, mat: ShaderMaterial) -> MultiMesh:
	var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_custom_data = true
	var q := QuadMesh.new(); q.size = Vector2.ONE
	mat.render_priority = 2          # after everything painted on the ground: scorch, blood, ash
	q.material = mat; mm.mesh = q; mm.instance_count = n
	return mm

static func scorch_texture() -> Texture2D:
	if _scorch == null:
		const N := 144
		var img := Image.create(N, N, true, Image.FORMAT_L8)
		var ns := FastNoiseLite.new(); ns.seed = 5; ns.frequency = 0.03; ns.fractal_octaves = 4
		for y in N:
			for x in N:
				var v := Vector2(x + 0.5, y + 0.5) / (N * 0.5) - Vector2.ONE; var l := v.length()
				# black in the middle, licked outward in streaks, and nothing at all by the edge of the picture
				var r := l + ns.get_noise_2d(x, y) * 0.30 + ns.get_noise_2d(cos(v.angle()) * 90.0 + 400.0, sin(v.angle()) * 90.0) * 0.26 * smoothstep(0.2, 0.8, l)
				var k := (1.0 - smoothstep(0.34, 0.90, r)) * (1.0 - smoothstep(0.82, 0.99, l)) * (0.86 + ns.get_noise_2d(x * 3.0, y * 3.0) * 0.4)
				img.set_pixel(x, y, Color(clampf(k, 0.0, 1.0), 0, 0))
		img.generate_mipmaps()
		_scorch = ImageTexture.create_from_image(img)
	return _scorch

## it blackens what is there and leaves the grain of it
static func scorch_shader() -> Shader:
	if _scorch_sh == null:
		_scorch_sh = Shader.new(); _scorch_sh.code = """shader_type spatial;
render_mode blend_mul, unshaded, fog_disabled, shadows_disabled, depth_draw_never, cull_disabled;
uniform sampler2D burn : filter_linear_mipmap_anisotropic, repeat_disable;
varying float far;
void vertex() { far = -(MODELVIEW_MATRIX * vec4(VERTEX, 1.0)).z; }
void fragment() {
	float k = texture(burn, UV).r * (1.0 - smoothstep(60.0, 110.0, far));
	vec3 c = mix(mix(vec3(1.0), vec3(0.42, 0.38, 0.34), smoothstep(0.0, 0.3, k)), vec3(0.070, 0.066, 0.063), smoothstep(0.2, 0.85, k));
	if (OUTPUT_IS_SRGB) { c = pow(c, vec3(1.0 / 2.2)); }
	ALBEDO = c;
}
"""
	return _scorch_sh

func _ready() -> void:
	var m := ShaderMaterial.new(); m.shader = flame_shader(); m.set_shader_parameter("power", 1.0)
	_bodies = MultiMeshInstance3D.new(); _bodies.multimesh = _flame_mesh(72, m); _bodies.multimesh.visible_instance_count = 0
	_bodies.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; _bodies.custom_aabb = AABB(Vector3(-400, -50, -400), Vector3(800, 200, 800))
	_bodies.visible = false
	add_child(_bodies)
	scorch_texture()                        # made now, not in the middle of a fight

func clear() -> void:
	for b in _burns: b.queue_free()
	_burns.clear()
	for b in _blasts: b[0].queue_free()
	_blasts.clear()
	_bodies.visible = false

## a mark burnt into the ground, following it
func scorch(at: Vector3, r: float) -> void:
	const N := 10
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	var turn := randf() * TAU
	var pt := func(i: int, j: int) -> Vector3:
		var v := Vector2((float(i) / N - 0.5) * 2.0 * r, (float(j) / N - 0.5) * 2.0 * r).rotated(turn)
		var y := WorldData.ground_y(at.x + v.x, at.z + v.y, at.y + 0.1)
		return Vector3(v.x, clampf(y - at.y, -0.8, 0.5) + 0.035, v.y)
	for i in N + 1:
		for j in N + 1:
			st.set_uv(Vector2(float(i) / N, float(j) / N)); st.set_normal(Vector3.UP); st.add_vertex(pt.call(i, j))
	for i in N:
		for j in N:
			var a := i * (N + 1) + j; var b := a + N + 1
			for k in [a, b, b + 1, a, b + 1, a + 1]: st.add_index(k)
	var mi := MeshInstance3D.new(); mi.mesh = st.commit()
	var m := ShaderMaterial.new(); m.shader = scorch_shader(); m.set_shader_parameter("burn", scorch_texture())
	mi.material_override = m; mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(mi); mi.global_position = at
	_burns.append(mi)
	if _burns.size() > 40:
		_burns[0].queue_free(); _burns.remove_at(0)

# ------------------------------------------------------------------ a burning patch
## points: where flames may stand (world positions). Returns the node; fire_power() drives it.
func patch(at: Vector3, r: float, points: Array) -> Node3D:
	var n := Node3D.new(); add_child(n); n.global_position = at
	var mat := ShaderMaterial.new(); mat.shader = flame_shader(); mat.set_shader_parameter("power", 0.0)
	var mm := _flame_mesh(points.size(), mat)
	for i in points.size():
		var d: Vector3 = points[i] - at
		var k := 1.0 - 0.45 * clampf(Vector2(d.x, d.z).length() / r, 0.0, 1.0)
		var w := randf_range(1.0, 1.7) * (0.75 + 0.5 * k); var h := randf_range(1.1, 2.9) * k + 0.3
		mm.set_instance_transform(i, Transform3D(Basis.from_scale(Vector3(w, h, w)), d - Vector3(0, 0.05 + h * 0.07, 0)))
		var up := WorldData.normal_at(points[i].x, points[i].z) if WorldData.floor_at(points[i].x, points[i].z).is_empty() else Vector3.UP
		mm.set_instance_custom_data(i, Color(randf(), randf_range(0.8, 1.0), clampf(-up.x / maxf(up.y, 0.3), -1.0, 1.0), clampf(-up.z / maxf(up.y, 0.3), -1.0, 1.0)))
	var mi := MultiMeshInstance3D.new(); mi.multimesh = mm; mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; mi.name = "flames"
	n.add_child(mi)
	var smoke := VFx.puff(30, 3.2, r * 0.55, 0.9, 3.4, Color(0.09, 0.085, 0.08, 0.5), 1.4); smoke.position.y = 1.5
	smoke.initial_velocity_min = 0.8; smoke.initial_velocity_max = 1.8; smoke.spread = 18.0; smoke.name = "smoke"; n.add_child(smoke)
	var em := CPUParticles3D.new(); em.name = "embers"
	em.amount = 34; em.lifetime = 1.8; em.local_coords = false; em.emission_shape = CPUParticles3D.EMISSION_SHAPE_SPHERE; em.emission_sphere_radius = r * 0.7
	em.direction = Vector3.UP; em.spread = 30.0; em.initial_velocity_min = 1.0; em.initial_velocity_max = 3.4; em.gravity = Vector3(0.3, 0.8, 0)
	em.scale_amount_min = 0.5; em.scale_amount_max = 1.0
	var g := Gradient.new(); g.set_color(0, Color(1.0, 0.72, 0.3)); g.set_color(1, Color(0.9, 0.15, 0.02, 0.0)); em.color_ramp = g
	var q := QuadMesh.new(); q.size = Vector2(0.035, 0.035)
	var m := StandardMaterial3D.new(); m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; m.vertex_color_use_as_albedo = true; m.albedo_color = Color(3, 2.4, 2)
	m.billboard_mode = BaseMaterial3D.BILLBOARD_PARTICLES; m.billboard_keep_scale = true; m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; m.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	q.material = m; em.mesh = q; em.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	n.add_child(em)
	var l := OmniLight3D.new(); l.name = "light"; l.light_color = Color(1.0, 0.52, 0.18); l.omni_range = 16.0; l.omni_attenuation = 1.0; l.position.y = 2.0; l.shadow_enabled = true; l.light_energy = 0.0
	n.add_child(l)
	smoke.emitting = true; em.emitting = true
	return n

## 0 out … 1 full
func fire_power(n: Node3D, k: float, t: float) -> void:
	var mat: ShaderMaterial = (n.get_node("flames") as MultiMeshInstance3D).multimesh.mesh.surface_get_material(0)
	mat.set_shader_parameter("power", k); mat.set_shader_parameter("time", t)
	(n.get_node("light") as OmniLight3D).light_energy = k * (4.6 + sin(t * 17.0) * 0.5 + sin(t * 29.0 + 1.0) * 0.4 + sin(t * 7.3) * 0.5)
	if k < 0.35:
		(n.get_node("embers") as CPUParticles3D).emitting = false

## flames on burning bodies: [[position, how strongly], ...]
func bodies(list: Array, t: float) -> void:
	var mm := _bodies.multimesh
	var n := mini(list.size(), 24)
	_bodies.visible = n > 0
	mm.visible_instance_count = n * 3
	if n == 0: return
	(mm.mesh.surface_get_material(0) as ShaderMaterial).set_shader_parameter("time", t)
	for i in n:
		var p: Vector3 = list[i][0]; var k: float = list[i][1]; var low: bool = list[i][2]
		for j in 3:
			var o := Vector3(sin(i * 2.1 + j * 2.4) * 0.2, 0.1 + (0.12 if low else 0.55) * j, cos(i * 1.7 + j * 2.9) * 0.2)
			if low: o = Vector3(o.x * 2.5, 0.05, o.z * 2.5)
			mm.set_instance_transform(i * 3 + j, Transform3D(Basis.from_scale(Vector3(0.85, 1.05, 0.85) * (0.5 + 0.5 * k)), p + o))
			mm.set_instance_custom_data(i * 3 + j, Color(fmod(i * 0.37 + j * 0.29, 1.0), 0.95 * k, 0, 0))

# ------------------------------------------------------------------ an explosion
func explode(at: Vector3, r: float, calm: bool, day := 1.0) -> void:
	var n := Node3D.new(); add_child(n); n.global_position = at
	# the fireball: puffs of burning gas thrown outward, which cool to soot and thin out
	var mat := ShaderMaterial.new(); mat.shader = flame_shader(); mat.set_shader_parameter("power", 1.2); mat.set_shader_parameter("ball", 1.0); mat.set_shader_parameter("day", day)
	var mm := _flame_mesh(34, mat)
	for i in 34:
		var v := Vector3(randf_range(-1, 1), randf_range(-0.12, 1.0), randf_range(-1, 1)).normalized() * sqrt(randf()) * r * 0.3
		var s := randf_range(1.5, 2.9) * (1.2 - v.length() / r)
		mm.set_instance_transform(i, Transform3D(Basis.from_scale(Vector3(s, s, s)), v + Vector3(0, 0.75, 0)))
		mm.set_instance_custom_data(i, Color(randf(), randf_range(0.75, 1.0), 0, 0))
	var mi := MultiMeshInstance3D.new(); mi.multimesh = mm; mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; mi.name = "flames"; mi.scale = Vector3.ONE * 0.4
	n.add_child(mi)
	var shot := func(p: CPUParticles3D) -> void:
		p.one_shot = true; p.explosiveness = 0.92; n.add_child(p); p.emitting = true
	var smoke := VFx.puff(26, 4.2, 0.9, 1.3, 5.2, Color(0.2, 0.185, 0.17, 0.62), 0.9); smoke.position.y = 0.8
	smoke.initial_velocity_min = 1.2; smoke.initial_velocity_max = 4.6; smoke.spread = 75.0; smoke.damping_min = 1.6; smoke.damping_max = 2.6
	shot.call(smoke)
	var ring := VFx.puff(34, 2.3, 0.5, 0.8, 3.2, Color(0.42, 0.37, 0.3, 0.5), 0.15); ring.position.y = 0.3
	ring.direction = Vector3(1, 0.06, 0); ring.spread = 180.0; ring.flatness = 0.93; ring.initial_velocity_min = 5.0; ring.initial_velocity_max = 9.5; ring.damping_min = 5.0; ring.damping_max = 7.5
	shot.call(ring)
	# clods and splinters
	var bits := CPUParticles3D.new(); bits.amount = 46; bits.lifetime = 1.6; bits.local_coords = false
	bits.direction = Vector3.UP; bits.spread = 62.0; bits.initial_velocity_min = 5.0; bits.initial_velocity_max = 15.0; bits.gravity = Vector3(0, -15.0, 0)
	bits.angular_velocity_min = -400.0; bits.angular_velocity_max = 400.0; bits.angle_max = 360.0; bits.scale_amount_min = 0.4; bits.scale_amount_max = 1.5
	var bm := BoxMesh.new(); bm.size = Vector3(0.09, 0.05, 0.065); var bmat := StandardMaterial3D.new(); bmat.albedo_color = Color(0.13, 0.1, 0.075); bmat.roughness = 1.0; bm.material = bmat; bits.mesh = bm
	shot.call(bits)
	var sp := CPUParticles3D.new(); sp.amount = 60; sp.lifetime = 0.75; sp.local_coords = false
	sp.direction = Vector3.UP; sp.spread = 88.0; sp.initial_velocity_min = 7.0; sp.initial_velocity_max = 21.0; sp.gravity = Vector3(0, -12, 0); sp.damping_min = 4.0; sp.damping_max = 9.0
	sp.particle_flag_align_y = true
	var qm := QuadMesh.new(); qm.size = Vector2(0.025, 0.32); var sm := StandardMaterial3D.new(); sm.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; sm.albedo_color = Color(3.4, 2.0, 0.8)
	sm.blend_mode = BaseMaterial3D.BLEND_MODE_ADD; sm.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; sm.cull_mode = BaseMaterial3D.CULL_DISABLED; sm.vertex_color_use_as_albedo = true; qm.material = sm; sp.mesh = qm
	var g := Gradient.new(); g.set_color(0, Color(1, 1, 1, 1)); g.set_color(1, Color(1, 0.4, 0.1, 0)); sp.color_ramp = g
	shot.call(sp)
	for p in [bits, sp]: p.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	var l := OmniLight3D.new(); l.light_color = Color(1.0, 0.66, 0.34); l.omni_range = 34.0; l.position.y = 1.4; l.light_energy = 6.0 if calm else 26.0
	n.add_child(l)
	_blasts.append([n, l, 0.0, l.light_energy, mat])
	scorch(at, r * 0.42)

func tick(dt: float) -> void:
	for i in range(_blasts.size() - 1, -1, -1):
		var b: Array = _blasts[i]
		b[2] += dt
		var t: float = b[2]
		b[1].light_energy = b[3] * exp(-t * 7.0) + (1.5 * maxf(0.0, 1.0 - t * 1.6)); b[1].visible = t < 0.9
		var mi: Node3D = b[0].get_node("flames")
		mi.scale = Vector3.ONE * (lerpf(0.35, 1.2, 1.0 - exp(-t * 12.0)) + t * 0.28); mi.position.y = t * 1.5
		b[4].set_shader_parameter("time", 3.0 + t * 1.2); b[4].set_shader_parameter("power", 1.15 - t * 1.55); b[4].set_shader_parameter("fade", clampf(1.0 - (t - 0.35) / 1.5, 0.0, 1.0))
		mi.visible = t < 1.85
		if t > 6.5:
			b[0].queue_free(); _blasts.remove_at(i)
