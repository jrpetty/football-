extends Node3D
## The supply plane, the crate under its parachute, and the crate on the ground. sys_loot.gd says when and where.

const VFx := preload("res://scripts/veh_fx.gd")
const CRATE := Vector3(1.5, 1.05, 1.1)

var plane: Node3D
var crate: Node3D
var chute: Node3D
var smoke: CPUParticles3D
var glow: OmniLight3D
var hum: AudioStreamPlayer3D
var _props: Array = []

static func _m(c: Color, rough := 0.7, metal := 0.0, two := false) -> StandardMaterial3D:
	var m := StandardMaterial3D.new(); m.albedo_color = c; m.roughness = rough; m.metallic = metal
	if two: m.cull_mode = BaseMaterial3D.CULL_DISABLED
	return m

static func _mesh(n: Node3D, mesh: Mesh, m: Material, at := Vector3.ZERO, rot := Vector3.ZERO, sc := Vector3.ONE) -> MeshInstance3D:
	var i := MeshInstance3D.new(); i.mesh = mesh; i.material_override = m; i.position = at; i.rotation = rot; i.scale = sc
	n.add_child(i)
	return i

## a flat-sided wing: a box whose tip is narrower than its root. Points along +X
static func _wing(span: float, root: float, tip: float, thick: float, sweep: float) -> ArrayMesh:
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	var ring := func(x: float, c: float, t: float, off: float) -> Array:
		return [Vector3(x, 0, off + c * 0.5), Vector3(x, t * 0.6, off + c * 0.22), Vector3(x, t * 0.35, off - c * 0.3), Vector3(x, 0, off - c * 0.5), Vector3(x, -t * 0.35, off - c * 0.2), Vector3(x, -t * 0.4, off + c * 0.25)]
	var a: Array = ring.call(0.0, root, thick, 0.0); var b: Array = ring.call(span, tip, thick * 0.5, -sweep)
	for i in 6:
		var j := (i + 1) % 6
		for v in [a[i], b[i], b[j], a[i], b[j], a[j]]: st.add_vertex(v)
	for i in range(1, 5):
		for v in [b[0], b[i + 1], b[i]]: st.add_vertex(v)
	st.generate_normals()
	return st.commit()

static func _body(profile: Array, seg := 18) -> ArrayMesh:
	# [[z, half width, half height, centre y], ...] nose first (+Z)
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES); st.set_smooth_group(0)
	for i in profile.size() - 1:
		for k in seg:
			var v := []
			for q in [[i, k], [i, k + 1], [i + 1, k + 1], [i + 1, k]]:
				var p: Array = profile[q[0]]; var a: float = TAU * q[1] / seg
				v.append(Vector3(cos(a) * p[1], p[3] + sin(a) * p[2], p[0]))
			for t in [0, 1, 2, 0, 2, 3]: st.add_vertex(v[t])
	st.index(); st.generate_normals()
	return st.commit()

func _ready() -> void:
	plane = _build_plane(); plane.visible = false; add_child(plane)
	hum = AudioStreamPlayer3D.new(); hum.bus = "SFX"; hum.unit_size = 60.0; hum.max_distance = 900.0; hum.attenuation_filter_cutoff_hz = 20500
	hum.stream = _drone(); plane.add_child(hum)
	crate = Node3D.new(); crate.visible = false; add_child(crate)
	var wood := _m(Color(0.27, 0.29, 0.18), 0.85); var slat := _m(Color(0.2, 0.215, 0.13), 0.9); var strap := _m(Color(0.72, 0.42, 0.08), 0.8); var steel := _m(Color(0.3, 0.3, 0.31), 0.4, 0.8)
	var bx := func(s: Vector3) -> BoxMesh:
		var b := BoxMesh.new(); b.size = s; return b
	_mesh(crate, bx.call(CRATE - Vector3(0.08, 0.1, 0.08)), wood, Vector3(0, CRATE.y * 0.5 + 0.02, 0))
	for sx in [-1.0, 1.0]:
		for sz in [-1.0, 1.0]: _mesh(crate, bx.call(Vector3(0.09, CRATE.y, 0.09)), slat, Vector3(sx * (CRATE.x * 0.5 - 0.045), CRATE.y * 0.5, sz * (CRATE.z * 0.5 - 0.045)))
		for y in [0.09, CRATE.y - 0.07]:
			_mesh(crate, bx.call(Vector3(0.07, 0.12, CRATE.z - 0.16)), slat, Vector3(sx * (CRATE.x * 0.5 - 0.035), y, 0))
			_mesh(crate, bx.call(Vector3(CRATE.x - 0.16, 0.12, 0.07)), slat, Vector3(0, y, sx * (CRATE.z * 0.5 - 0.035)))
		_mesh(crate, bx.call(Vector3(0.09, CRATE.y + 0.02, CRATE.z + 0.02)), strap, Vector3(sx * 0.38, CRATE.y * 0.5 + 0.005, 0))
		_mesh(crate, bx.call(Vector3(0.11, 0.07, 0.03)), steel, Vector3(sx * 0.38, CRATE.y * 0.62, CRATE.z * 0.5 + 0.02))
	for sz in [-1.0, 1.0]:                        # a red cross on a white field, on the long sides
		_mesh(crate, bx.call(Vector3(0.44, 0.44, 0.012)), _m(Color(0.75, 0.74, 0.7), 0.9), Vector3(0, CRATE.y * 0.5, sz * (CRATE.z * 0.5 - 0.036)))
		_mesh(crate, bx.call(Vector3(0.32, 0.1, 0.016)), _m(Color(0.6, 0.05, 0.04), 0.9), Vector3(0, CRATE.y * 0.5, sz * (CRATE.z * 0.5 - 0.034)))
		_mesh(crate, bx.call(Vector3(0.1, 0.32, 0.016)), _m(Color(0.6, 0.05, 0.04), 0.9), Vector3(0, CRATE.y * 0.5, sz * (CRATE.z * 0.5 - 0.034)))
	smoke = VFx.puff(64, 6.5, 0.15, 0.7, 5.0, Color(0.78, 0.07, 0.05, 0.62), 1.6); smoke.position = Vector3(0.45, CRATE.y + 0.05, 0.3)
	smoke.initial_velocity_min = 1.2; smoke.initial_velocity_max = 2.4; smoke.spread = 9.0; crate.add_child(smoke)
	_mesh(crate, bx.call(Vector3(0.07, 0.16, 0.07)), _m(Color(0.5, 0.06, 0.04)), Vector3(0.45, CRATE.y + 0.08, 0.3))
	glow = OmniLight3D.new(); glow.light_color = Color(1.0, 0.13, 0.07); glow.omni_range = 11.0; glow.light_energy = 0.0; glow.position = Vector3(0.45, CRATE.y + 0.4, 0.3); crate.add_child(glow)
	chute = _build_chute(); crate.add_child(chute)

func _build_plane() -> Node3D:
	var n := Node3D.new()
	var skin := _m(Color(0.3, 0.33, 0.29), 0.55, 0.15); var dark := _m(Color(0.09, 0.1, 0.11), 0.3, 0.2); var blur := _m(Color(0.12, 0.12, 0.12, 0.22), 1.0, 0.0, true)
	blur.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	_mesh(n, _body([[14.6, 0.05, 0.05, -0.5], [14.0, 0.75, 0.7, -0.45], [12.6, 1.5, 1.5, -0.1], [10.8, 2.0, 2.15, 0.1], [8.0, 2.15, 2.3, 0.1], [-4.0, 2.15, 2.3, 0.1], [-9.0, 1.55, 1.45, 0.95], [-13.0, 0.75, 0.7, 1.6], [-15.0, 0.1, 0.2, 1.8]]), skin)
	_mesh(n, _body([[12.35, 0.7, 0.3, 1.15], [11.6, 1.45, 0.62, 1.3], [10.9, 1.62, 0.66, 1.5], [10.6, 0.9, 0.3, 1.7]], 14), dark)
	for s in [1.0, -1.0]:
		var w := _mesh(n, _wing(19.0, 4.9, 2.4, 0.62, 0.4), skin, Vector3(0, 2.25, 2.2)); w.scale.x = s
		var t := _mesh(n, _wing(7.6, 3.2, 1.7, 0.34, 0.7), skin, Vector3(0, 2.0, -13.2)); t.scale.x = s
		for m in [w, t]: (m.material_override as StandardMaterial3D).cull_mode = BaseMaterial3D.CULL_DISABLED
		for x in [5.2, 10.4]:
			_mesh(n, _body([[3.1, 0.12, 0.12, 0.0], [2.7, 0.45, 0.5, 0.0], [1.4, 0.58, 0.68, -0.05], [-1.6, 0.45, 0.42, 0.05], [-3.2, 0.1, 0.1, 0.15]], 12), skin, Vector3(s * x, 1.95, 2.6))
			var disc := CylinderMesh.new(); disc.top_radius = 2.05; disc.bottom_radius = 2.05; disc.height = 0.02; disc.radial_segments = 28
			_mesh(n, disc, blur, Vector3(s * x, 1.95, 5.55), Vector3(PI * 0.5, 0, 0))
			var hub := Node3D.new(); hub.position = Vector3(s * x, 1.95, 5.6); n.add_child(hub); _props.append(hub)
			for b in 4:
				var bm := BoxMesh.new(); bm.size = Vector3(0.2, 1.95, 0.05)
				_mesh(hub, bm, dark, Vector3(-sin(b * PI * 0.5), cos(b * PI * 0.5), 0) * 1.0, Vector3(0, 0, b * PI * 0.5))
		var tip := OmniLight3D.new(); tip.light_color = Color(1, 0.1, 0.05) if s > 0 else Color(0.1, 1, 0.2); tip.omni_range = 5.0; tip.light_energy = 2.0; tip.position = Vector3(s * 19.0, 2.4, 1.8); n.add_child(tip)
		var bulb := SphereMesh.new(); bulb.radius = 0.16; bulb.height = 0.32; var bm2 := _m(tip.light_color); bm2.emission_enabled = true; bm2.emission = tip.light_color; bm2.emission_energy_multiplier = 6.0
		_mesh(n, bulb, bm2, tip.position)
	var fin := _mesh(n, _wing(7.0, 4.6, 2.3, 0.4, 1.7), skin, Vector3(0, 1.9, -12.6), Vector3(0, 0, PI * 0.5)); fin.material_override = skin
	return n

func _build_chute() -> Node3D:
	var n := Node3D.new()
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	const GORES := 16; const RINGS := 8
	var pt := func(i: int, k: float) -> Vector3:
		var v := float(i) / RINGS; var a := TAU * k / GORES
		var puff := 1.0 + 0.055 * absf(sin(PI * k)) * v             # each gore bellies out
		var r := sin(v * PI * 0.53) * 4.1 * puff
		return Vector3(cos(a) * r, 7.4 + cos(v * PI * 0.53) * 2.5 - (0.22 * (1.0 - absf(sin(PI * k))) if i == RINGS else 0.0), sin(a) * r)
	for i in RINGS:
		for k in GORES * 4:
			var g := int(k / 4.0)
			var c := Color(0.78, 0.76, 0.7) if g % 4 != 0 else Color(0.66, 0.2, 0.07)
			var a: Vector3 = pt.call(i, k * 0.25); var b: Vector3 = pt.call(i, (k + 1) * 0.25); var d: Vector3 = pt.call(i + 1, (k + 1) * 0.25); var e: Vector3 = pt.call(i + 1, k * 0.25)
			for q in [a, b, d, a, d, e]: st.set_color(c); st.add_vertex(q)
	st.generate_normals()
	var m := _m(Color.WHITE, 0.9, 0.0, true); m.vertex_color_use_as_albedo = true; m.backlight_enabled = true; m.backlight = Color(0.35, 0.33, 0.3)
	_mesh(n, st.commit(), m)
	var lines := SurfaceTool.new(); lines.begin(Mesh.PRIMITIVE_TRIANGLES)
	for k in GORES:
		var top: Vector3 = pt.call(RINGS, float(k)); var foot := Vector3(signf(cos(TAU * (k + 0.5) / GORES)) * 0.62, CRATE.y, signf(sin(TAU * (k + 0.5) / GORES)) * 0.42)
		for w in [Vector3(0.012, 0, 0), Vector3(0, 0, 0.012)]:
			for q in [foot - w, foot + w, top + w, foot - w, top + w, top - w]: lines.add_vertex(q)
	lines.generate_normals()
	_mesh(n, lines.commit(), _m(Color(0.5, 0.48, 0.42), 1.0, 0.0, true))
	return n

## four big propellers, a little out of step
static func _drone() -> AudioStreamWAV:
	const RATE := 22050; const SECS := 4
	var n := RATE * SECS; var data := PackedByteArray(); data.resize(n * 2)
	var ns := FastNoiseLite.new(); ns.seed = 11; ns.frequency = 0.05
	for i in n:
		var t := float(i) / RATE; var v := 0.0
		for h in [[52.0, 0.34], [52.5, 0.3], [51.75, 0.26], [104.0, 0.16], [105.25, 0.13], [156.25, 0.08], [208.0, 0.045]]: v += sin(TAU * h[0] * t) * h[1]
		var w := float(i) / n
		v += (ns.get_noise_1d(i) * (1.0 - w) + ns.get_noise_1d(i - n) * w) * 0.22
		data.encode_s16(i * 2, int(clampf(v * 0.62, -1.0, 1.0) * 32000.0))
	var s := AudioStreamWAV.new(); s.format = AudioStreamWAV.FORMAT_16_BITS; s.mix_rate = RATE; s.data = data; s.loop_mode = AudioStreamWAV.LOOP_FORWARD; s.loop_end = n
	return s

func spin(dt: float) -> void:
	for p in _props: p.rotation.z += dt * 31.0

func fly(on: bool) -> void:
	plane.visible = on
	if on and not hum.playing: hum.play()
	elif not on: hum.stop()
