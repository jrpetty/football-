class_name ItemModel
## Every item as a thing: its model (assets/models/items/<id>.glb, or the weapon of that name), its real size, how it
## comes to rest on a table, and how its state shows — a half-drunk bottle, an open tin, food that has turned.

const Gore := preload("res://scripts/gore.gd")
const ITEMS := "res://assets/models/items/"
const HELD := "res://assets/models/held/"

static var _index: Dictionary = {}
static var _read := false
static var _packed: Dictionary = {}
static var _box: Dictionary = {}         # id -> AABB of the model as it is made here

static func info(id: String) -> Dictionary:
	if not _read:
		_read = true; var d = World.read_json(ITEMS + "index.json")
		if d is Dictionary: _index = d
	return _index.get(id, {})

static func path(id: String) -> String:
	var p := ITEMS + id + ".glb"
	if ResourceLoader.exists(p): return p
	var use := String(info(id).get("use", ""))
	if use == "":
		var d := Items.def(id)
		use = "held/" + String(d.weapon.model) if d.has("weapon") else ("held/" + id if ResourceLoader.exists(HELD + id + ".glb") else "")
	p = "res://assets/models/%s.glb" % use
	return p if use != "" and use != "held/generic" and ResourceLoader.exists(p) else ""

static func hold(id: String) -> String:
	var h := String(info(id).get("hold", ""))
	if h != "": return h
	match String(Items.def(id).get("cat", "")):
		"weapon", "tool": return "long"
		"drink": return "bottle"
		"clothing": return "cloth"
		"book": return "flat"
	return "small"

## the thing itself, lying as it would on a table: origin on the underside, in the middle
static func make(id: String, s: Dictionary = {}) -> Node3D:
	var root := Node3D.new(); var p := path(id); var body: Node3D
	if p != "":
		if not _packed.has(p): _packed[p] = load(p)
		body = _packed[p].instantiate(); Mats.apply(body)
		if p.begins_with(HELD): _lay(body)
	else: body = _parcel(id)
	body.name = "body"; root.add_child(body)
	if not _box.has(id): _box[id] = bounds(body, Transform3D.IDENTITY)
	if not s.is_empty(): show_state(root, id, s)
	return root

static func size(id: String) -> Vector3:
	if not _box.has(id):
		var n := make(id); n.free()
	return _box[id].size

## weapons are modelled as held: on a table they lie on their flat side
static func _lay(n: Node3D) -> void:
	var b := bounds(n, Transform3D.IDENTITY); var t := Transform3D.IDENTITY
	if b.size.y > b.size.x: t = Transform3D(Basis(Vector3(0, 0, 1), PI / 2.0), Vector3.ZERO)
	if (t.basis * b.size).abs().z > (t.basis * b.size).abs().x: t = Transform3D(Basis(Vector3.UP, PI / 2.0), Vector3.ZERO) * t
	var q := t * b
	n.transform = Transform3D(Basis.IDENTITY, -Vector3(q.position.x + q.size.x * 0.5, q.position.y, q.position.z + q.size.z * 0.5)) * t * n.transform

## until something has a model of its own: a taped cardboard parcel of about the right size
static func _parcel(id: String) -> Node3D:
	var n := Node3D.new(); var w := clampf(pow(float(Items.def(id).get("weight", 0.3)) / 260.0, 1.0 / 3.0), 0.035, 0.3)
	var m := MeshInstance3D.new(); var b := BoxMesh.new(); b.size = Vector3(w * 1.25, w * 0.75, w); m.mesh = b; m.position.y = w * 0.375
	var c := StandardMaterial3D.new(); c.albedo_color = Color(0.36, 0.27, 0.18); c.roughness = 0.95; m.material_override = c; n.add_child(m)
	return n

static func bounds(n: Node, t: Transform3D) -> AABB:
	var out := AABB()
	if n is Node3D: t = t * n.transform
	if n is MeshInstance3D and n.mesh != null: out = t * n.mesh.get_aabb()
	for c in n.get_children():
		var b := bounds(c, t)
		if b.size != Vector3.ZERO: out = b if out.size == Vector3.ZERO else out.merge(b)
	return out

static func _named(n: Node, what: String) -> Node3D:
	var r := n.find_child(what, true, false)
	return r as Node3D

## how full, whether open, how fresh
static func show_state(n: Node3D, id: String, s: Dictionary) -> void:
	var d := Items.def(id); var left := float(s.get("left", 1.0)); var opened := s.has("left") or bool(s.get("open", false))
	var liq := _named(n, "liquid"); var lid := _named(n, "lid")
	if liq != null:
		liq.visible = left > 0.02
		if String(d.get("cat", "")) == "drink" or String(info(id).get("hold", "")) in ["bottle", "jug"]: liq.scale.y = maxf(0.02, left)
		else: liq.position.y -= (1.0 - left) * size(id).y * 0.6
	if lid != null and opened:
		if hold(id) == "can": lid.rotation.x = -1.9
		else: lid.visible = false
	var turned := 0.0
	if d.has("spoilDays") and s.has("age"): turned = smoothstep(0.75, 1.5, float(s.age) / float(d.spoilDays))
	if float(s.get("gore", 0.0)) > 0.01 and d.has("weapon"):
		var body: Node3D = n.get_node_or_null("body"); var mid := "spear" if id == "spear" else String(d.weapon.model)
		if body != null: Gore.show(body, float(s.gore), Gore.reach(mid) if mid != "spear" else Vector2(0.35, 0.73), Vector3.UP if mid != "spear" else Vector3.RIGHT)
	if turned > 0.05: _tint(n, Color(0.36, 0.33, 0.20).lerp(Color.WHITE, 1.0 - turned * 0.85))
	if float(s.get("dirt", 0.0)) > 0.2 or float(s.get("blood", 0.0)) > 0.2: _tint(n, Color.WHITE.lerp(Color(0.42, 0.27, 0.2), clampf(maxf(float(s.get("dirt", 0.0)), float(s.get("blood", 0.0))) * 0.7, 0.0, 0.7)))

static func _tint(n: Node, c: Color) -> void:
	if n is MeshInstance3D:
		for i in n.mesh.get_surface_count():
			var m = n.get_active_material(i)
			if m is BaseMaterial3D: m = m.duplicate(); m.albedo_color *= c; n.set_surface_override_material(i, m)
	for k in n.get_children(): _tint(k, c)

static func far(n: Node, reach: float, shadow: bool) -> void:
	if n is GeometryInstance3D:
		n.visibility_range_end = reach; n.visibility_range_end_margin = 1.5
		n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_ON if shadow else GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	for c in n.get_children(): far(c, reach, shadow)
