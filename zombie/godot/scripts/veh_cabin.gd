extends Node3D
## The inside of a car as the driver sees it: dashboard, dials that work, door linings, floor, wheel and arms.
## Only there while looking out from the seat.

## belt line, foot of the windscreen, half width inside, floor
const FIT := {"sedan": [0.955, 0.80, 0.83, 0.36], "hatchback": [0.955, 0.78, 0.80, 0.36], "pickup": [1.175, 0.98, 0.91, 0.54], "van": [1.175, 1.86, 0.96, 0.46]}

var _speed: Node3D
var _fuel: Node3D
var _dials: StandardMaterial3D
var _lit := -1
var _sky: OmniLight3D               # what daylight finds its way in

static var _face: Dictionary = {}

static func _mat(c: Color, rough := 0.85, metal := 0.0) -> StandardMaterial3D:
	var m := StandardMaterial3D.new(); m.albedo_color = c; m.roughness = rough; m.metallic = metal; m.cull_mode = BaseMaterial3D.CULL_DISABLED
	return m

func _box(size: Vector3, at: Vector3, m: Material, rot := Vector3.ZERO, to: Node3D = null) -> MeshInstance3D:
	var i := MeshInstance3D.new(); var b := BoxMesh.new(); b.size = size; i.mesh = b; i.material_override = m; i.position = at; i.rotation = rot
	i.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	(to if to != null else self).add_child(i)
	return i

## a dial face: ticks round three quarters of a circle
static func _dial(ticks: int, red_from: int) -> Texture2D:
	var key := ticks * 100 + red_from
	if _face.has(key): return _face[key]
	const S := 128
	var img := Image.create(S, S, true, Image.FORMAT_RGBA8)
	for y in S:
		for x in S:
			var v := Vector2(x - S * 0.5 + 0.5, y - S * 0.5 + 0.5) / (S * 0.5); var r := v.length()
			var c := Color(0.06, 0.06, 0.065, 1.0 if r < 0.98 else 0.0)
			if r > 0.9 and r < 0.98: c = Color(0.3, 0.3, 0.3)
			var a := fposmod(atan2(v.x, -v.y) + PI * 0.75, TAU) / (PI * 1.5) * ticks       # 0 .. ticks along the scale
			if a < ticks + 0.1 or a > ticks * 4.0 / 3.0 - 0.1:
				var k := roundf(a) if a < ticks + 0.1 else 0.0
				var off := absf(a - k) * PI * 1.5 / ticks * r if a < ticks + 0.1 else absf(a - ticks * 4.0 / 3.0) * PI * 1.5 / ticks * r
				var big := int(k) % 2 == 0
				if off < (0.04 if big else 0.02) and r > (0.64 if big else 0.72) and r < 0.84: c = Color(0.95, 0.3, 0.16) if int(k) >= red_from else Color(0.92, 0.88, 0.78)
			img.set_pixel(x, y, c)
	img.generate_mipmaps()
	_face[key] = ImageTexture.create_from_image(img)
	return _face[key]

func _gauge(at: Vector3, r: float, tex: Texture2D) -> Node3D:
	var hold := Node3D.new(); hold.position = at; hold.rotation = Vector3(-0.32, PI, 0); add_child(hold)       # faces the driver, tipped up
	var q := QuadMesh.new(); q.size = Vector2(r * 2.0, r * 2.0)
	var f := MeshInstance3D.new(); f.mesh = q; f.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	var m := _dials.duplicate(); m.albedo_texture = tex; m.emission_texture = tex; f.material_override = m; hold.add_child(f); f.set_meta("dial", m)
	var n := Node3D.new(); n.position.z = 0.004; hold.add_child(n)
	var red := _mat(Color(0.95, 0.25, 0.08), 0.6); red.emission_enabled = true; red.emission = Color(1.0, 0.25, 0.08); red.emission_energy_multiplier = 0.5
	_box(Vector3(0.0045, r * 0.8, 0.002), Vector3(0, r * 0.32, 0), red, Vector3.ZERO, n)
	_box(Vector3(0.014, 0.014, 0.005), Vector3.ZERO, _mat(Color(0.05, 0.05, 0.05)), Vector3.ZERO, n)
	return n

func setup(base: String, eye: Vector3, helm: Vector3) -> void:
	var f: Array = FIT[base]; var b: float = f[0]; var w: float = f[1]; var h: float = f[2]; var fl: float = f[3]
	var hide := _mat(Color(0.17, 0.165, 0.155), 0.9); var trim := _mat(Color(0.27, 0.24, 0.2), 0.95); var steel := _mat(Color(0.33, 0.33, 0.34), 0.45, 0.7); var mat := _mat(Color(0.085, 0.08, 0.077), 1.0)
	var back := helm.z + 0.035                         # the dash comes to just behind the wheel
	# ---- the dashboard: a padded profile run across the car
	var prof := [Vector2(w + 0.02, b - 0.035), Vector2(back + 0.12, b + 0.0), Vector2(back + 0.05, b - 0.012), Vector2(back + 0.025, b - 0.045), Vector2(back + 0.05, b - 0.17), Vector2(back + 0.09, b - 0.3), Vector2(back + 0.22, fl + 0.12), Vector2(w + 0.02, fl + 0.05)]
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	for i in prof.size() - 1:
		var p: Vector2 = prof[i]; var q: Vector2 = prof[i + 1]
		st.set_smooth_group(0 if i < 4 else i)
		for v in [Vector3(-h, p.y, p.x), Vector3(h, p.y, p.x), Vector3(h, q.y, q.x), Vector3(-h, p.y, p.x), Vector3(h, q.y, q.x), Vector3(-h, q.y, q.x)]: st.add_vertex(v)
	st.index(); st.generate_normals()
	var d := MeshInstance3D.new(); d.mesh = st.commit(); d.material_override = hide; d.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; add_child(d)
	_sky = OmniLight3D.new(); _sky.omni_range = 1.9; _sky.light_color = Color(0.86, 0.93, 1.0); _sky.light_specular = 0.1; _sky.position = eye + Vector3(-eye.x, 0.12, 0.1); add_child(_sky)
	# ---- binnacle and dials
	var gy := b + 0.0; var gz := back + 0.01
	_box(Vector3(0.40, 0.018, 0.15), Vector3(helm.x, gy + 0.092, gz + 0.045), hide, Vector3(0.12, 0, 0))
	for s in [-1.0, 1.0]: _box(Vector3(0.018, 0.17, 0.13), Vector3(helm.x + s * 0.195, gy + 0.01, gz + 0.05), hide)
	_box(Vector3(0.39, 0.17, 0.01), Vector3(helm.x, gy + 0.008, gz + 0.032), mat, Vector3(0.32, 0, 0))
	_dials = StandardMaterial3D.new(); _dials.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA_SCISSOR; _dials.roughness = 0.4; _dials.emission_enabled = true; _dials.emission_energy_multiplier = 0.12
	_speed = _gauge(Vector3(helm.x + 0.085, gy + 0.012, gz + 0.012), 0.07, _dial(12, 99))
	_fuel = _gauge(Vector3(helm.x - 0.085, gy + 0.012, gz + 0.012), 0.055, _dial(4, 99))
	# ---- the middle: vents, a radio, two knobs
	# (the van keeps the maker's own shelf in front of the pad: there they sit on its upright and its slope)
	var van := base == "van"
	var lean := Vector3(0.785, 0, 0) if van else Vector3(-0.2, 0, 0); var up := Vector3.ZERO if van else Vector3(-0.2, 0, 0)
	var panel := func(size: Vector3, x: float, dy: float, out: float, m: Material, slope := false) -> void:      # out = how proud its middle stands
		var turn := Basis.from_euler(lean if slope else up)
		var base_at := (Vector3(x, 1.125, 1.445) if slope else Vector3(x, 1.05, 1.42)) if van else Vector3(x, b - (0.082 if slope else 0.135), back + (0.0324 if slope else 0.043))
		_box(size, base_at + turn * Vector3(0, dy, -out), m, lean if slope else up)
	for x in [-0.24, -0.06]:
		panel.call(Vector3(0.15, 0.046, 0.012), x, 0.0, 0.003, mat, true)
		for k in 3: panel.call(Vector3(0.142, 0.003, 0.014), x, (k - 1) * 0.013, 0.006, steel, true)
	var face := _mat(Color(0.11, 0.11, 0.115), 0.5); var brass := _mat(Color(0.5, 0.48, 0.44), 0.5)
	var glow := _mat(Color(0.75, 0.42, 0.12), 0.6); glow.emission_enabled = true; glow.emission = Color(1.0, 0.5, 0.12); glow.emission_energy_multiplier = 0.25
	panel.call(Vector3(0.226, 0.062, 0.012), -0.15, 0.0, 0.003, brass)
	panel.call(Vector3(0.214, 0.050, 0.012), -0.15, 0.0, 0.005, face)
	panel.call(Vector3(0.112, 0.014, 0.012), -0.15, 0.010, 0.006, glow)
	for k in 5: panel.call(Vector3(0.017, 0.009, 0.012), -0.15 + (k - 2) * 0.023, -0.012, 0.008, brass)
	for x in [-0.235, -0.065]: panel.call(Vector3(0.021, 0.021, 0.018), x, 0.0, 0.012, brass)
	panel.call(Vector3(0.34, 0.088 if van else 0.11, 0.012), -h * 0.6, 0.0 if van else 0.012, 0.003, trim)      # glove box
	panel.call(Vector3(0.05, 0.010, 0.012), -h * 0.6, 0.028 if van else 0.045, 0.012, steel)
	# ---- linings, sills, floor
	var z0 := eye.z - 0.62; var zl := w + 0.02 - z0
	for s in [-1.0, 1.0]:
		_box(Vector3(0.035, b - fl, zl), Vector3(s * h, (b + fl) * 0.5, z0 + zl * 0.5), trim)
		_box(Vector3(0.06, 0.03, zl), Vector3(s * (h - 0.005), b - 0.005, z0 + zl * 0.5), hide)
		_box(Vector3(0.075, 0.05, 0.42), Vector3(s * (h - 0.05), b - 0.24, eye.z + 0.13), hide)
		_box(Vector3(0.02, 0.022, 0.1), Vector3(s * (h - 0.03), b - 0.1, eye.z + 0.3), steel)
	_box(Vector3(h * 2.0, 0.03, zl), Vector3(0, fl, z0 + zl * 0.5), mat)
	_box(Vector3(0.24, 0.16, zl * 0.8), Vector3(0, fl + 0.08, z0 + zl * 0.4), hide)
	var lever := CylinderMesh.new(); lever.top_radius = 0.008; lever.bottom_radius = 0.01; lever.height = 0.26
	var l := MeshInstance3D.new(); l.mesh = lever; l.material_override = steel; l.position = Vector3(0, fl + 0.27, eye.z + 0.34); l.rotation.x = -0.25; add_child(l)
	var knob := SphereMesh.new(); knob.radius = 0.024; knob.height = 0.048
	var kn := MeshInstance3D.new(); kn.mesh = knob; kn.material_override = hide; kn.position = l.position + Vector3(0, 0.13, -0.034); add_child(kn)
	var col := CylinderMesh.new(); col.top_radius = 0.028; col.bottom_radius = 0.034; col.height = 0.2
	var cm := MeshInstance3D.new(); cm.mesh = col; cm.material_override = hide; cm.position = helm + Vector3(0, -0.03, 0.09); cm.rotation.x = -PI * 0.5 + 0.35; add_child(cm)

func frame(car, lit: bool, day: float) -> void:
	_sky.light_energy = 0.75 * day; _sky.visible = day > 0.02
	_speed.rotation.z = PI * 0.75 - clampf(absf(car.speed) * 3.6 / 120.0, 0.0, 1.0) * PI * 1.5
	_fuel.rotation.z = PI * 0.75 - clampf(car.fuel, 0.0, 1.0) * PI * 1.5
	if _lit != int(lit):
		_lit = int(lit)
		for g in [_speed, _fuel]:
			var m: StandardMaterial3D = g.get_parent().get_child(0).get_meta("dial")
			m.emission_energy_multiplier = 0.9 if lit else 0.3
