extends Node3D
## A car that moves: the same meshes and paint as the parked ones, taken apart so that the wheels roll and steer,
## the steering wheel turns, the body leans on its springs and the lamps light up.
##   setup(statics, variant, tint)   build it
##   pose(car, dt)                   put it where the car is
##   set_lights(head, brake, night)  lamps; set_glass(ok) for the windows; flash(t) for a police bar

const WHEELS := {
	"sedan": {"r": 0.32, "z": [1.42, -1.33], "track": 1.52}, "hatchback": {"r": 0.31, "z": [1.3, -1.2], "track": 1.48},
	"pickup": {"r": 0.39, "z": [1.75, -1.65], "track": 1.66}, "van": {"r": 0.36, "z": [1.75, -1.75], "track": 1.7}}
## the steering wheel's centre (none in the van's cab)
const HELM := {"sedan": Vector3(0.3, 1.0, 0.4), "hatchback": Vector3(0.2775, 1.0, 0.38), "pickup": Vector3(0.35625, 1.22, 0.57)}
const VAN_HELM := Vector3(0.45, 1.27, 1.44)          # ours
const Cabin := preload("res://scripts/veh_cabin.gd")
const LAMPS := {"sedan": Vector3(0.63, 0.66, 2.38), "hatchback": Vector3(0.6, 0.66, 2.08), "pickup": Vector3(0.705, 0.85, 2.73), "van": Vector3(0.73, 0.8, 2.68)}
const TAILS := {"sedan": Vector3(0.68, 0.82, -2.36), "hatchback": Vector3(0.65, 0.82, -2.1), "pickup": Vector3(0.755, 0.95, -0.7), "van": Vector3(0.92, 1.1, -2.7)}

static var _cut: Dictionary = {}          # variant -> [[mesh, material or null (paint), group], ...]
static var _beam_mesh: Mesh = null

var base := "sedan"
var spec: Dictionary
var body: Node3D
var wheels: Array = []                    # front left, front right, rear left, rear right: [steer node, spin node]
var helm: Node3D = null
var glass: Array = []
var lenses: Array = []
var tails: Array = []
var bar_red: MeshInstance3D = null
var bar_blue: MeshInstance3D = null
var heads: Array = []                     # SpotLight3D
var tail_light: OmniLight3D
var bar_light: OmniLight3D = null
var beam: MeshInstance3D
var _lens_on: StandardMaterial3D
var _tail_on: StandardMaterial3D
var _head := false
var _brake := -1

static func base_of(variant: String) -> String:
	return "sedan" if variant == "police" or variant == "wreck" else variant

func setup(statics, variant: String, tint: Color) -> void:
	base = base_of(variant)
	spec = WHEELS[base]
	body = Node3D.new(); body.name = "Body"; add_child(body)
	for i in 4:
		var side := 1.0 if i % 2 == 0 else -1.0
		var st := Node3D.new(); st.position = Vector3(side * float(spec.track) * 0.5, float(spec.r), float(spec.z[i / 2]))
		var sp := Node3D.new(); st.add_child(sp); add_child(st)
		wheels.append([st, sp])
	if HELM.has(base):
		helm = Node3D.new(); helm.position = HELM[base]
		body.add_child(helm)
	elif base == "van": _van_helm()
	var paint: Material = null
	for part in _parts(statics, variant):
		var mat: Material = part[1]
		var id := mat.resource_name if mat != null else ""
		if part[3]:
			if paint == null: paint = _paint(mat, tint)
			mat = paint
		var mi := MeshInstance3D.new(); mi.mesh = part[0]; mi.material_override = mat
		var g := int(part[2])
		if g == -1:
			body.add_child(mi)
			if part[3]: _shell = mi
		elif g == 4: helm.add_child(mi)
		else: wheels[g][1].add_child(mi)
		if id.contains("glassDirty"):
			mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
			glass.append(mi)
		elif id.ends_with("_glass"):
			mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
			lenses.append(mi)
		elif id.contains("8a1410"): tails.append(mi)
		elif id.contains("8a1010"): bar_red = mi
		elif id.contains("10306a"): bar_blue = mi
	_lens_on = StandardMaterial3D.new(); _lens_on.albedo_color = Color(1, 0.96, 0.86); _lens_on.emission_enabled = true
	_lens_on.emission = Color(1.0, 0.93, 0.78); _lens_on.emission_energy_multiplier = 6.0
	_tail_on = StandardMaterial3D.new(); _tail_on.albedo_color = Color(0.5, 0.03, 0.02); _tail_on.emission_enabled = true
	_tail_on.emission = Color(1.0, 0.07, 0.03); _tail_on.emission_energy_multiplier = 1.6
	var lp: Vector3 = LAMPS[base]
	for s in [1.0, -1.0]:
		var l := SpotLight3D.new()
		l.position = Vector3(lp.x * s, lp.y, lp.z + 0.06)
		l.rotation = Vector3(deg_to_rad(-3.2), PI + deg_to_rad(2.5) * s, 0.0)
		l.light_color = Color(1.0, 0.93, 0.8); l.light_energy = 0.0
		l.spot_range = 62.0; l.spot_angle = 27.0; l.spot_attenuation = 0.85; l.spot_angle_attenuation = 0.75
		l.shadow_enabled = s > 0.0; l.shadow_bias = 0.06; l.visible = false
		body.add_child(l); heads.append(l)
	tail_light = OmniLight3D.new(); tail_light.light_color = Color(1.0, 0.12, 0.06); tail_light.omni_range = 4.5; tail_light.light_energy = 0.0
	tail_light.position = Vector3(0, TAILS[base].y - 0.25, TAILS[base].z - 0.75); tail_light.visible = false
	body.add_child(tail_light)
	if bar_red != null:
		bar_light = OmniLight3D.new(); bar_light.omni_range = 16.0; bar_light.light_energy = 0.0; bar_light.visible = false
		bar_light.position = Vector3(0, 1.95, -0.35); body.add_child(bar_light)
		bar_red.material_override = bar_red.material_override.duplicate(); bar_blue.material_override = bar_blue.material_override.duplicate()
	_beams(lp)

func helm_at() -> Vector3:
	return HELM.get(base, VAN_HELM)

func _van_helm() -> void:
	helm = Node3D.new(); helm.position = VAN_HELM; body.add_child(helm)
	var m := StandardMaterial3D.new(); m.albedo_color = Color(0.05, 0.05, 0.05); m.roughness = 0.8
	var tilt := Basis(Vector3.RIGHT, PI * 0.5 - 0.35)
	var add := func(mesh: Mesh, b: Basis, at := Vector3.ZERO) -> void:
		var i := MeshInstance3D.new(); i.mesh = mesh; i.material_override = m; i.transform = Transform3D(b, at); helm.add_child(i)
	var rim := TorusMesh.new(); rim.inner_radius = 0.182; rim.outer_radius = 0.21; rim.rings = 40; rim.ring_segments = 10
	add.call(rim, tilt)
	for a in [0.0, 2.2, -2.2]:
		var sp := BoxMesh.new(); sp.size = Vector3(0.026, 0.01, 0.19)
		var turn := tilt * Basis(Vector3.UP, a)
		add.call(sp, turn, turn * Vector3(0, 0, 0.095))
	var hub := CylinderMesh.new(); hub.top_radius = 0.045; hub.bottom_radius = 0.045; hub.height = 0.03
	add.call(hub, tilt)

## the inside, for the one looking out from the seat; the panes are clearer from there than from outside
var _cabin: Node3D = null
var _shell: MeshInstance3D = null         # the painted body, and the same without the lid the model has at window height
var _whole_shell: Mesh = null
static var _open_shell: Dictionary = {}
func _opened(mesh: Mesh) -> Mesh:
	if _open_shell.has(base): return _open_shell[base]
	var belt: float = Cabin.FIT[base][0]; var front: float = Cabin.FIT[base][1]
	var arr := mesh.surface_get_arrays(0)
	var vs: PackedVector3Array = arr[Mesh.ARRAY_VERTEX]; var ns: PackedVector3Array = arr[Mesh.ARRAY_NORMAL]
	var ix = arr[Mesh.ARRAY_INDEX]
	if ix == null or ix.is_empty(): ix = PackedInt32Array(range(vs.size()))
	var keep := PackedInt32Array()
	for k in range(0, ix.size(), 3):
		var a := vs[ix[k]]; var b := vs[ix[k + 1]]; var c := vs[ix[k + 2]]
		var lo := a.min(b).min(c); var hi := a.max(b).max(c)
		if ns[ix[k]].y > 0.9 and hi.x - lo.x > 1.2 and lo.y > belt - 0.05 and hi.y < belt + 0.06 and lo.z < front - 0.3: continue
		keep.append_array([ix[k], ix[k + 1], ix[k + 2]])
	arr[Mesh.ARRAY_INDEX] = keep
	var out := ArrayMesh.new(); out.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arr)
	_open_shell[base] = out
	return out

var _clear: Array = []
func cockpit(on: bool, car, lit: bool, day := 1.0) -> void:
	if on and _cabin == null:
		_cabin = Cabin.new(); body.add_child(_cabin); _cabin.setup(base, car.hull.eye, helm_at())
		for g in glass:
			var m = g.material_override
			if m is BaseMaterial3D:
				var c: BaseMaterial3D = m.duplicate(); c.albedo_color.a *= 0.3; _clear.append([g, m, c])
	if _cabin == null: return
	if _cabin.visible != on or not _cabin.has_meta("set"):
		_cabin.visible = on; _cabin.set_meta("set", true)
		for q in _clear: q[0].material_override = q[2] if on else q[1]
		if _shell != null:
			if _whole_shell == null: _whole_shell = _shell.mesh
			_shell.mesh = _opened(_whole_shell) if on else _whole_shell
	if on: _cabin.frame(car, lit, day)

## the light you see in the air in front of the lamps: two soft cones, faded out along their length
func _beams(lp: Vector3) -> void:
	if _beam_mesh == null:
		var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
		for s in [1.0, -1.0]:
			for k in 24:
				var a0 := TAU * k / 24.0; var a1 := TAU * (k + 1) / 24.0
				var near0 := Vector3(cos(a0) * 0.12, sin(a0) * 0.05, 0.0); var near1 := Vector3(cos(a1) * 0.12, sin(a1) * 0.05, 0.0)
				var far0 := Vector3(cos(a0) * 2.3, sin(a0) * 0.75 - 0.25, 9.0); var far1 := Vector3(cos(a1) * 2.3, sin(a1) * 0.75 - 0.25, 9.0)
				var o := Vector3(s, 0, 0)          # (scaled out to the lamp's place below)
				for v in [[near0, 0.0], [far0, 1.0], [near1, 0.0], [near1, 0.0], [far0, 1.0], [far1, 1.0]]:
					st.set_uv(Vector2(0.5, v[1])); st.set_uv2(Vector2(o.x, 0.0)); st.set_normal(Vector3(v[0].x, v[0].y, 0.0).normalized())
					st.add_vertex(v[0])
		_beam_mesh = st.commit()
	beam = MeshInstance3D.new(); beam.mesh = _beam_mesh
	var m := ShaderMaterial.new(); m.shader = _beam_shader()
	m.set_shader_parameter("lamp_x", lp.x)
	beam.material_override = m; beam.position = Vector3(0, lp.y, lp.z)
	beam.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; beam.visible = false
	beam.custom_aabb = AABB(Vector3(-4, -2, 0), Vector3(8, 4, 10))
	body.add_child(beam)

static var _bsh: Shader = null
static func _beam_shader() -> Shader:
	if _bsh == null:
		_bsh = Shader.new()
		_bsh.code = """shader_type spatial;
render_mode unshaded, blend_add, cull_disabled, depth_draw_never, shadows_disabled, fog_disabled;
uniform float lamp_x = 0.6;
varying float along;
void vertex() { VERTEX.x += UV2.x * lamp_x; along = UV.y; }
void fragment() {
	float edge = abs(dot(normalize(NORMAL), normalize(VIEW)));
	ALBEDO = vec3(1.0, 0.93, 0.8);
	ALPHA = 0.05 * pow(1.0 - along, 1.7) * smoothstep(0.0, 0.75, edge);
}
"""
	return _bsh

static func _paint(mat: Material, tint: Color) -> Material:
	# the parked cars multiply the paint by a per-instance colour in linear space: the same sum, once
	var m := mat.duplicate() as StandardMaterial3D
	var lin := m.albedo_color.srgb_to_linear() * tint
	m.albedo_color = Color(lin.r, lin.g, lin.b).linear_to_srgb()
	m.vertex_color_use_as_albedo = false
	return m

# ------------------------------------------------------------------ taking the model apart
## [mesh, material, group, paint]: group -1 the body, 0-3 a wheel, 4 the steering wheel
static func _parts(statics, variant: String) -> Array:
	if _cut.has(variant):
		return _cut[variant]
	var out: Array = []
	var b := base_of(variant)
	var w: Dictionary = WHEELS[b]
	for sub in statics.templates["car_" + variant]:
		var src := statics.lib.get_node_or_null(String(sub.mesh)) as MeshInstance3D
		if src == null or src.mesh == null:
			continue
		var mat := src.mesh.surface_get_material(0)
		var id := mat.resource_name if mat != null else ""
		var tint := bool(sub.tint)
		var wheely := id.contains("rubber") or id.contains("a8a8a6") or id.contains("2a2a2a") or id.ends_with("_metalDark")
		var trim := id.contains("1e1e1e") and HELM.has(b)
		if not (wheely or trim):
			out.append([src.mesh, mat, -1, tint])
			continue
		var arr := src.mesh.surface_get_arrays(0)
		if arr.is_empty() or arr[Mesh.ARRAY_VERTEX] == null:
			out.append([src.mesh, mat, -1, tint])
			continue
		var groups := {}
		var vs: PackedVector3Array = arr[Mesh.ARRAY_VERTEX]; var ns: PackedVector3Array = arr[Mesh.ARRAY_NORMAL]; var us: PackedVector2Array = arr[Mesh.ARRAY_TEX_UV]
		var ix = arr[Mesh.ARRAY_INDEX]
		var n: int = ix.size() if ix != null and ix.size() > 0 else vs.size()
		var k := 0
		while k < n:
			var a: int = ix[k] if ix != null and ix.size() > 0 else k
			var c: int = ix[k + 1] if ix != null and ix.size() > 0 else k + 1
			var d: int = ix[k + 2] if ix != null and ix.size() > 0 else k + 2
			k += 3
			var mid := (vs[a] + vs[c] + vs[d]) / 3.0
			var g := -1
			if wheely:
				if mid.y < 0.95 and absf(mid.x) > 0.5:
					g = (0 if mid.z > 0.0 else 2) + (0 if mid.x > 0.0 else 1)
			else:
				var h: Vector3 = HELM[b]
				var q := mid - h
				# the rim lies in a plane tipped back by 0.35 rad
				if absf(q.dot(Vector3(0, sin(0.35), cos(0.35)))) < 0.03 and absf(q.length() - 0.18) < 0.03: g = 4
			if not groups.has(g): groups[g] = []
			groups[g].append_array([a, c, d])
		for g in groups:
			var off := Vector3.ZERO
			if g == 4: off = HELM[b]
			elif g >= 0: off = Vector3((1.0 if g % 2 == 0 else -1.0) * float(w.track) * 0.5, float(w.r), float(w.z[g / 2]))
			var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
			for i in groups[g]:
				st.set_normal(ns[i]); st.set_uv(us[i]); st.add_vertex(vs[i] - off)
			st.index()
			st.generate_tangents()
			out.append([st.commit(), mat, g, tint])
	_cut[variant] = out
	return out

# ------------------------------------------------------------------ every frame
func pose(car) -> void:
	transform = Transform3D(Basis(Vector3.UP, car.yaw) * Basis(Vector3.RIGHT, -car.pitch) * Basis(Vector3.BACK, car.roll), car.pos)
	body.transform = Transform3D(Basis(Vector3.RIGHT, -car.body_pitch) * Basis(Vector3.BACK, car.body_roll), Vector3(0, car.heave + car.shudder, 0))
	for i in 4:
		var w: Array = wheels[i]
		w[0].position.y = float(spec.r) + car.wheel_y[i]
		if i < 2: w[0].rotation.y = car.steer
		w[1].rotation.x = car.spin_f if i < 2 else car.spin_r
	if helm != null:
		var ax := Vector3(0, sin(0.35), cos(0.35))
		helm.basis = Basis(ax, -car.steer * 5.0)

func set_lights(on: bool, brake: bool) -> void:
	if on != _head:
		_head = on
		for m in lenses: m.material_override = _lens_on if on else m.mesh.surface_get_material(0)
		beam.visible = on
		for l in heads:
			l.visible = on; l.light_energy = 20.0 if on else 0.0
	var b := (2 if brake else (1 if on else 0))
	if b != _brake:
		_brake = b
		for m in tails: m.material_override = _tail_on if b > 0 else m.mesh.surface_get_material(0)
		_tail_on.emission_energy_multiplier = 4.5 if b == 2 else 1.4
		tail_light.visible = b > 0
		tail_light.light_energy = 1.3 if b == 2 else 0.3

func set_glass(ok: bool) -> void:
	for m in glass: m.visible = ok

## the police bar: alternating lamps
func flash(t: float, on: bool) -> void:
	if bar_light == null:
		return
	var red := fmod(t, 0.5) < 0.25
	var beat := fmod(t, 0.125) < 0.08
	for i in 2:
		var m: StandardMaterial3D = (bar_red if i == 0 else bar_blue).material_override
		var lit := on and beat and (red == (i == 0))
		m.emission_enabled = lit
		m.emission = Color(1.0, 0.05, 0.04) if i == 0 else Color(0.08, 0.2, 1.0)
		m.emission_energy_multiplier = 7.0
	bar_light.visible = on and beat
	bar_light.light_energy = 5.0
	bar_light.light_color = Color(1.0, 0.1, 0.08) if red else Color(0.15, 0.3, 1.0)

# ------------------------------------------------------------------ whoever is at the wheel, seen from outside
var _driver: Node3D = null

func empty_seat() -> void:
	if _driver != null: _driver.visible = false
	cockpit(false, null, false)

## `whole`: seen from outside; otherwise just the arms, for the one who is sitting there
var _whole := -1
func show_driver(whole: bool, eye: Vector3) -> void:
	if _driver == null:
		_driver = Node3D.new(); body.add_child(_driver)
		var cloth := StandardMaterial3D.new(); cloth.albedo_color = Color(0.13, 0.14, 0.15); cloth.roughness = 0.95
		var skin := StandardMaterial3D.new(); skin.albedo_color = Color(0.52, 0.38, 0.3); skin.roughness = 0.75
		var hair := StandardMaterial3D.new(); hair.albedo_color = Color(0.07, 0.055, 0.045); hair.roughness = 0.9
		var arm := [false]
		var put := func(mesh: Mesh, mat: Material, xf: Transform3D) -> void:
			var m := MeshInstance3D.new(); m.mesh = mesh; m.material_override = mat; m.transform = xf; _driver.add_child(m); m.set_meta("arm", arm[0])
		var head := SphereMesh.new(); head.radius = 0.1; head.height = 0.25; head.radial_segments = 20; head.rings = 12
		put.call(head, skin, Transform3D(Basis(), eye + Vector3(0, -0.02, -0.07)))
		var cap := SphereMesh.new(); cap.radius = 0.112; cap.height = 0.235; cap.radial_segments = 20; cap.rings = 12
		put.call(cap, hair, Transform3D(Basis(), eye + Vector3(0, 0.02, -0.1)))
		var neck := CylinderMesh.new(); neck.top_radius = 0.05; neck.bottom_radius = 0.065; neck.height = 0.14
		put.call(neck, skin, Transform3D(Basis(), eye + Vector3(0, -0.17, -0.09)))
		var torso := CapsuleMesh.new(); torso.radius = 0.16; torso.height = 0.62; torso.radial_segments = 20
		put.call(torso, cloth, Transform3D(Basis(Vector3.RIGHT, -0.14) * Basis.from_scale(Vector3(1.18, 1, 0.82)), eye + Vector3(0, -0.5, -0.13)))
		arm[0] = true
		for s in [1.0, -1.0]:
			var sh: Vector3 = eye + Vector3(0.19 * s, -0.3, -0.1)
			var el := sh + Vector3(0.05 * s, -0.24, 0.16)
			var hd := helm_at() + Vector3(0.18 * s, 0.03, -0.035)
			for seg in [[sh, el, 0.058], [el, hd, 0.045]]:
				var a: Vector3 = seg[0]; var b: Vector3 = seg[1]
				var c := CapsuleMesh.new(); c.radius = seg[2]; c.height = a.distance_to(b) + 0.07; c.radial_segments = 12
				var y := (b - a).normalized(); var x := y.cross(Vector3.BACK).normalized()
				put.call(c, cloth, Transform3D(Basis(x, y, x.cross(y)), (a + b) * 0.5))
			var hm := SphereMesh.new(); hm.radius = 0.048; hm.height = 0.1; hm.radial_segments = 12; hm.rings = 8
			put.call(hm, skin, Transform3D(Basis(), hd))
	_driver.visible = true
	if _whole != int(whole):
		_whole = int(whole)
		for m in _driver.get_children(): m.visible = whole or m.get_meta("arm")
