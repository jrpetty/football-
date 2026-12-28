extends RefCounted
## The two things there are to throw, built here: a bottle with a rag in its neck and a capped length of pipe with
## a fuse. Held upright at the grip (the origin), as the held weapons are.

static var _mats: Dictionary = {}

static func _mat(name: String) -> Material:
	if _mats.has(name): return _mats[name]
	var m := StandardMaterial3D.new()
	match name:
		"glass":
			m.albedo_color = Color(0.16, 0.27, 0.1, 0.62); m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; m.roughness = 0.08; m.metallic_specular = 0.8
			m.rim_enabled = true; m.rim = 0.4; m.cull_mode = BaseMaterial3D.CULL_DISABLED
		"fuel": m.albedo_color = Color(0.42, 0.24, 0.05); m.roughness = 0.25
		"label": m.albedo_color = Color(0.62, 0.56, 0.43); m.roughness = 0.95
		"rag": m.albedo_color = Color(0.56, 0.52, 0.45); m.roughness = 1.0
		"char": m.albedo_color = Color(0.06, 0.05, 0.045); m.roughness = 1.0
		"pipe": m.albedo_color = Color(0.33, 0.33, 0.34); m.metallic = 0.75; m.roughness = 0.5
		"cap": m.albedo_color = Color(0.2, 0.2, 0.21); m.metallic = 0.8; m.roughness = 0.42
		"tape": m.albedo_color = Color(0.07, 0.07, 0.075); m.roughness = 0.6
		"fuse": m.albedo_color = Color(0.66, 0.55, 0.36); m.roughness = 1.0
	_mats[name] = m
	return m

## a solid of revolution: [[radius, height], ...] from the bottom up
static func _lathe(p: Array, seg := 20) -> ArrayMesh:
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	for i in p.size() - 1:
		for k in seg:
			var a0 := TAU * k / seg; var a1 := TAU * (k + 1) / seg
			var v := []
			for c in [[i, a0], [i, a1], [i + 1, a1], [i + 1, a0]]: v.append(Vector3(cos(c[1]) * p[c[0]][0], p[c[0]][1], sin(c[1]) * p[c[0]][0]))
			for t in [0, 2, 1, 0, 3, 2]: st.set_smooth_group(1 if i % 2 == 0 else 2); st.add_vertex(v[t])
	st.index(); st.generate_normals()
	return st.commit()

static func _add(n: Node3D, mesh: Mesh, mat: String, at := Vector3.ZERO, rot := Vector3.ZERO) -> MeshInstance3D:
	var m := MeshInstance3D.new(); m.mesh = mesh; m.material_override = _mat(mat); m.position = at; m.rotation = rot
	n.add_child(m)
	return m

static func _tube(r: float, h: float) -> CylinderMesh:
	var c := CylinderMesh.new(); c.top_radius = r; c.bottom_radius = r; c.height = h; c.radial_segments = 18; c.rings = 1
	return c

static func molotov() -> Node3D:
	var n := Node3D.new()
	_add(n, _lathe([[0.0, -0.105], [0.034, -0.105], [0.037, -0.098], [0.037, 0.045], [0.033, 0.066], [0.0165, 0.094], [0.0135, 0.104], [0.0135, 0.142], [0.0165, 0.144], [0.0165, 0.153], [0.012, 0.155]]), "glass")
	_add(n, _lathe([[0.0, -0.1], [0.034, -0.1], [0.034, 0.02], [0.0, 0.021]]), "fuel")
	_add(n, _tube(0.0376, 0.06), "label", Vector3(0, -0.035, 0))
	_add(n, _tube(0.011, 0.07), "rag", Vector3(0, 0.145, 0))
	_add(n, _lathe([[0.011, 0.0], [0.021, 0.014], [0.018, 0.04], [0.005, 0.066]], 9), "rag", Vector3(0.002, 0.165, 0), Vector3(0.12, 0, -0.3))
	_add(n, _lathe([[0.0165, 0.0], [0.014, 0.016], [0.003, 0.034]], 9), "char", Vector3(0.012, 0.202, 0.004), Vector3(0.12, 0, -0.35))
	return n

static func pipe_bomb() -> Node3D:
	var n := Node3D.new()
	_add(n, _tube(0.024, 0.2), "pipe", Vector3(0, 0.005, 0))
	for s in [-1.0, 1.0]:
		var c := _add(n, _tube(0.0315, 0.036), "cap", Vector3(0, 0.005 + 0.098 * s, 0))
		(c.mesh as CylinderMesh).radial_segments = 8
	for y in [-0.04, 0.05]: _add(n, _tube(0.0252, 0.022), "tape", Vector3(0, y, 0))
	_add(n, _tube(0.0028, 0.05), "fuse", Vector3(0.004, 0.146, 0), Vector3(0, 0, -0.18))
	_add(n, _tube(0.0028, 0.034), "fuse", Vector3(0.017, 0.182, 0.004), Vector3(0.2, 0, -0.75))
	return n

static func make(id: String) -> Node3D:
	return molotov() if id == "molotov" else pipe_bomb()

## where the flame or the spark sits
static func tip(id: String) -> Vector3:
	return Vector3(0.022, 0.225, 0.008) if id == "molotov" else Vector3(0.028, 0.195, 0.008)
