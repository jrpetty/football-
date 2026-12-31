## Blood on a weapon: how much of it there is lives with the thing itself (stack["gore"], 0..1), so it is still there when
## it is put away, dropped and picked up again. See shaders/gore.gdshader.
const SHADER := preload("res://shaders/gore.gdshader")
## the part of each that does the hitting, along the shaft from the hand
const REACH := {"knife": Vector2(0.06, 0.23), "hammer": Vector2(0.12, 0.27), "machete": Vector2(0.10, 0.57), "crowbar": Vector2(0.14, 0.44), "pipe": Vector2(0.16, 0.52), "axe": Vector2(0.24, 0.67), "bat": Vector2(0.24, 0.74), "bat_nails": Vector2(0.24, 0.74), "sledgehammer": Vector2(0.34, 0.87), "pickaxe": Vector2(0.34, 0.86), "shovel": Vector2(0.36, 1.02), "spear": Vector2(0.3, 0.95)}
static func reach(mid: String) -> Vector2: return REACH.get(mid, Vector2(0.05, 0.1))

static func show(root: Node3D, amount: float, span: Vector2, axis := Vector3.UP) -> void:
	_on(root, root, Transform3D.IDENTITY, amount, span, axis)

static func _on(root: Node3D, n: Node, t: Transform3D, amount: float, span: Vector2, axis: Vector3) -> void:
	if n != root and n is Node3D: t = t * n.transform
	if n is MeshInstance3D:
		var m: ShaderMaterial = n.material_overlay as ShaderMaterial
		if amount <= 0.01:
			if m != null and m.shader == SHADER: n.material_overlay = null
		else:
			if m == null or m.shader != SHADER: m = ShaderMaterial.new(); m.shader = SHADER; n.material_overlay = m
			m.set_shader_parameter("to_root", Projection(t)); m.set_shader_parameter("span", span); m.set_shader_parameter("axis", axis); m.set_shader_parameter("amount", amount)
	for c in n.get_children(): _on(root, c, t, amount, span, axis)
