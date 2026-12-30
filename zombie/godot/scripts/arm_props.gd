class_name ArmProps
## The things a job puts in the player's hands: a can, a bottle, a book, a roll of bandage. If the item itself has a
## model (assets/models/items/<id>.glb) that is used; otherwise a plain one is made here, right in size and material.
## Every one stands along +y with its middle where the hand closes.

const ITEMS := "res://assets/models/items/"

static func make(kind: String, label: String) -> Node3D:
	var n := Node3D.new()
	var real := _item(label)
	if real != "" and kind in ["can", "bottle"]:
		var s: Node3D = load(ITEMS + real + ".glb").instantiate(); Mats.apply(s); n.add_child(s)
		var box := _bounds(s, Transform3D.IDENTITY); s.position -= box.get_center()
		_quiet(n); return n
	var held := {"hammer": "hammer", "bar": "crowbar", "knife": "knife"}
	if held.has(kind) and ResourceLoader.exists("res://assets/models/held/%s.glb" % held[kind]):
		var h: Node3D = load("res://assets/models/held/%s.glb" % held[kind]).instantiate(); Mats.apply(h); n.add_child(h); _quiet(n); return n
	match kind:
		"can":
			_cyl(n, 0.0365, 0.104, Vector3.ZERO, _m(Color(0.55, 0.13, 0.08), 0.55, 0.0)); _cyl(n, 0.0372, 0.004, Vector3(0, 0.052, 0), _m(Color(0.72, 0.72, 0.7), 0.3, 0.95)); _cyl(n, 0.0372, 0.004, Vector3(0, -0.052, 0), _m(Color(0.72, 0.72, 0.7), 0.3, 0.95))
			_cyl(n, 0.034, 0.002, Vector3(0, 0.0545, 0), _m(Color(0.6, 0.6, 0.58), 0.35, 0.95))
		"bottle":
			var glass := _m(Color(0.62, 0.74, 0.78, 0.38), 0.08, 0.0); glass.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
			var prof := PackedVector2Array([Vector2(0.0, -0.10), Vector2(0.029, -0.10), Vector2(0.0325, -0.094), Vector2(0.0325, 0.045), Vector2(0.030, 0.062), Vector2(0.018, 0.088), Vector2(0.0135, 0.098), Vector2(0.0135, 0.118)])
			_lathe(n, prof, glass); _cyl(n, 0.0300, 0.12, Vector3(0, -0.036, 0), _m(Color(0.75, 0.85, 0.88, 0.25), 0.05, 0.0, true)); _cyl(n, 0.0332, 0.05, Vector3(0, -0.012, 0), _m(Color(0.16, 0.33, 0.5), 0.5, 0.0))
		"roll": _cyl(n, 0.024, 0.05, Vector3.ZERO, _m(Color(0.80, 0.77, 0.70), 0.95, 0.0), Vector3(PI / 2, 0, 0)); _cyl(n, 0.007, 0.0505, Vector3.ZERO, _m(Color(0.12, 0.11, 0.1), 0.9, 0.0), Vector3(PI / 2, 0, 0))
		"syringe": _cyl(n, 0.0062, 0.07, Vector3.ZERO, _m(Color(0.8, 0.86, 0.88, 0.5), 0.1, 0.0, true)); _cyl(n, 0.0005, 0.036, Vector3(0, 0.053, 0), _m(Color(0.7, 0.7, 0.72), 0.2, 1.0)); _cyl(n, 0.004, 0.045, Vector3(0, -0.055, 0), _m(Color(0.85, 0.85, 0.85), 0.5, 0.0)); _cyl(n, 0.010, 0.002, Vector3(0, -0.078, 0), _m(Color(0.85, 0.85, 0.85), 0.5, 0.0))
		"cigarette":
			# the filter at -y, towards the lips; the coal at the far end, with its thread of smoke
			_cyl(n, 0.0039, 0.056, Vector3(0, 0.012, 0), _m(Color(0.84, 0.82, 0.77), 0.95, 0.0)); _cyl(n, 0.00395, 0.022, Vector3(0, -0.027, 0), _m(Color(0.62, 0.40, 0.20), 0.9, 0.0))
			var coal := _m(Color(0.20, 0.17, 0.16), 1.0, 0.0); coal.emission_enabled = true; coal.emission = Color(1.0, 0.28, 0.06); coal.emission_energy_multiplier = 0.9; _cyl(n, 0.0037, 0.006, Vector3(0, 0.043, 0), coal)
			var g := Gradient.new(); g.colors = PackedColorArray([Color(1, 1, 1, 1), Color(1, 1, 1, 0)]); var gt := GradientTexture2D.new(); gt.gradient = g; gt.fill = GradientTexture2D.FILL_RADIAL; gt.fill_from = Vector2(0.5, 0.5); gt.fill_to = Vector2(0.5, 0.0); gt.width = 32; gt.height = 32
			var q := QuadMesh.new(); q.size = Vector2(0.018, 0.018); var qm := _m(Color(0.62, 0.62, 0.64, 0.10), 1.0, 0.0, true); qm.billboard_mode = BaseMaterial3D.BILLBOARD_PARTICLES; qm.albedo_texture = gt; qm.vertex_color_use_as_albedo = true; q.material = qm
			var sm := CPUParticles3D.new(); sm.mesh = q; sm.amount = 40; sm.lifetime = 1.8; sm.local_coords = false; sm.position = Vector3(0, 0.047, 0); sm.direction = Vector3.UP; sm.spread = 4.0; sm.gravity = Vector3(0, 0.02, 0); sm.initial_velocity_min = 0.045; sm.initial_velocity_max = 0.06
			sm.scale_amount_min = 0.5; sm.scale_amount_max = 1.2; var fade := Gradient.new(); fade.colors = PackedColorArray([Color(1, 1, 1, 1), Color(1, 1, 1, 0)]); sm.color_ramp = fade; n.add_child(sm)
		"needle":
			_cyl(n, 0.0006, 0.045, Vector3(0, 0.022, 0), _m(Color(0.75, 0.75, 0.77), 0.25, 1.0))
			_cyl(n, 0.0004, 1.0, Vector3.ZERO, _m(Color(0.05, 0.05, 0.06), 0.8, 0.0)); n.get_child(-1).name = "thread"
		"driver", "pick":
			var steel := _m(Color(0.62, 0.62, 0.63), 0.28, 1.0)
			if kind == "driver": _cyl(n, 0.0115, 0.085, Vector3(0, -0.03, 0), _m(Color(0.62, 0.10, 0.05), 0.35, 0.0)); _cyl(n, 0.003, 0.10, Vector3(0, 0.06, 0), steel)
			else: _cyl(n, 0.0016, 0.11, Vector3(0, 0.03, 0), steel)
		"wrench":
			var w := _m(Color(0.52, 0.53, 0.55), 0.34, 1.0); _box(n, Vector3(0.019, 0.20, 0.0075), Vector3(0, 0.05, 0), w); _box(n, Vector3(0.014, 0.036, 0.009), Vector3(-0.014, 0.165, 0), w); _box(n, Vector3(0.014, 0.036, 0.009), Vector3(0.014, 0.165, 0), w); _box(n, Vector3(0.042, 0.014, 0.009), Vector3(0, 0.146, 0), w)
		"book":
			# open at the middle: two leaning covers, a wad of pages on each side
			var cover := _m(Color(0.16, 0.22, 0.20), 0.7, 0.0); var page := _m(Color(0.80, 0.76, 0.66), 0.95, 0.0); var ink := _m(Color(0.32, 0.30, 0.27), 0.95, 0.0)
			for s2 in [-1.0, 1.0]:
				var half := Node3D.new(); half.rotation.z = 0.16 * s2; n.add_child(half)
				_box(half, Vector3(0.132, 0.003, 0.20), Vector3(0.066 * s2, 0, 0), cover); _box(half, Vector3(0.126, 0.012, 0.19), Vector3(0.063 * s2, 0.0075, 0), page)
				for i in 15: _box(half, Vector3(0.098 if (i * 7) % 5 != 0 else 0.055, 0.0002, 0.0022), Vector3((0.062 if (i * 7) % 5 != 0 else 0.0405) * s2, 0.0137, -0.078 + i * 0.0108), ink)
	_quiet(n)
	return n

## the item an action's label names, when it has a model of its own
static func _item(label: String) -> String:
	var s := label.trim_suffix("…").to_lower()
	for id in Items.all():
		if s.ends_with(String(Items.def(id).get("name", "?")).to_lower()) and ResourceLoader.exists(ITEMS + String(id) + ".glb"): return String(id)
	return ""

static func _bounds(n: Node, t: Transform3D) -> AABB:
	var out := AABB()
	if n is Node3D: t = t * n.transform
	if n is MeshInstance3D and n.mesh != null: out = t * n.mesh.get_aabb()
	for c in n.get_children():
		var b := _bounds(c, t)
		if b.size != Vector3.ZERO: out = b if out.size == Vector3.ZERO else out.merge(b)
	return out

static func _quiet(n: Node) -> void:
	if n is GeometryInstance3D: n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	for c in n.get_children(): _quiet(c)

static func _m(c: Color, rough: float, metal: float, clear := false) -> StandardMaterial3D:
	var m := StandardMaterial3D.new(); m.albedo_color = c; m.roughness = rough; m.metallic = metal
	if clear: m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	return m

static func _put(n: Node3D, mesh: Mesh, at: Vector3, m: Material, rot := Vector3.ZERO) -> void:
	var mi := MeshInstance3D.new(); mi.mesh = mesh; mi.material_override = m; mi.position = at; mi.rotation = rot; n.add_child(mi)

static func _cyl(n: Node3D, r: float, h: float, at: Vector3, m: Material, rot := Vector3.ZERO) -> void:
	var c := CylinderMesh.new(); c.top_radius = r; c.bottom_radius = r; c.height = h; c.radial_segments = 28; c.rings = 1; _put(n, c, at, m, rot)

static func _box(n: Node3D, s: Vector3, at: Vector3, m: Material) -> void:
	var b := BoxMesh.new(); b.size = s; _put(n, b, at, m)

## a turned shape from its outline
static func _lathe(n: Node3D, prof: PackedVector2Array, m: Material) -> void:
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES); var seg := 28; st.set_smooth_group(0)
	for i in prof.size() - 1:
		for k in seg:
			var a := TAU * k / seg; var b := TAU * (k + 1) / seg
			var q := [Vector3(cos(a) * prof[i].x, prof[i].y, sin(a) * prof[i].x), Vector3(cos(b) * prof[i].x, prof[i].y, sin(b) * prof[i].x), Vector3(cos(b) * prof[i + 1].x, prof[i + 1].y, sin(b) * prof[i + 1].x), Vector3(cos(a) * prof[i + 1].x, prof[i + 1].y, sin(a) * prof[i + 1].x)]
			for j in [0, 1, 2, 0, 2, 3]: st.add_vertex(q[j])
	st.generate_normals(); _put(n, st.commit(), Vector3.ZERO, m)
