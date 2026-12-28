extends RefCounted
## The street furniture and parked cars are drawn as part of the town's props: one MultiMesh per library mesh and
## map cell (World.build_multimeshes). This finds the instances that belong to one entry of props.json, so that a
## car that is driven off — or a fence that is driven through — can be taken out of the picture and put back.
## The order the MultiMeshes were built in is replayed from the same file, so nothing is read back from the GPU.

const CELL := 96.0
const GONE := Transform3D(Basis(Vector3(0.0001, 0, 0), Vector3(0, 0.0001, 0), Vector3(0, 0, 0.0001)), Vector3(0, -500, 0))

var entries: Array = []            # props.json entries, as they are
var templates: Dictionary = {}
var lib: Node = null
var _inst: Dictionary = {}         # entry index -> [[MultiMesh, instance, its transform], ...]
var _hidden: Dictionary = {}

func setup(world: Node) -> bool:
	var node: Node = world.get_node_or_null("Props")
	if node == null:
		return false
	lib = node.get_node_or_null("__lib")
	var data = World.read_json("res://assets/world/props.json")
	if lib == null or not (data is Dictionary) or not data.has("entries"):
		return false
	entries = data.entries; templates = data.templates
	# mesh name -> [entry index, ...] in the order world.gd listed them
	var by_mesh: Dictionary = {}
	for i in entries.size():
		for sub in templates[entries[i].t]:
			var k := String(sub.mesh)
			if not by_mesh.has(k): by_mesh[k] = []
			by_mesh[k].append(i)
	var mmis: Array = []
	for c in node.get_children():
		if c is MultiMeshInstance3D: mmis.append(c)
	var xf: Array = []; xf.resize(entries.size())
	for i in entries.size(): xf[i] = World.xform(entries[i].m)
	var at := 0
	for mesh_name in by_mesh:
		var src := lib.get_node_or_null(String(mesh_name)) as MeshInstance3D
		if src == null or src.mesh == null:
			continue
		var cells: Dictionary = {}
		for i in by_mesh[mesh_name]:
			var t: Transform3D = xf[i] * src.transform
			var key := Vector2i(int(floor(t.origin.x / CELL)), int(floor(t.origin.z / CELL)))
			if not cells.has(key): cells[key] = []
			cells[key].append([i, t])
		for key in cells:
			var list: Array = cells[key]
			if at >= mmis.size() or mmis[at].multimesh.instance_count != list.size():
				_inst.clear()
				return false               # world.gd builds them some other way now: leave the picture alone
			var mmi: MultiMeshInstance3D = mmis[at]; at += 1
			for n in list.size():
				var t2: Transform3D = list[n][1]
				t2.origin -= mmi.position
				var ei: int = list[n][0]
				if not _inst.has(ei): _inst[ei] = []
				_inst[ei].append([mmi.multimesh, n, t2])
	return true

func has(entry: int) -> bool:
	return _inst.has(entry)

func set_shown(entry: int, on: bool) -> void:
	if not _inst.has(entry) or on == not _hidden.has(entry):
		return
	if on: _hidden.erase(entry)
	else: _hidden[entry] = true
	for r in _inst[entry]:
		r[0].set_instance_transform(int(r[1]), r[2] if on else GONE)

func is_shown(entry: int) -> bool:
	return not _hidden.has(entry)

func show_all() -> void:
	for e in _hidden.keys():
		set_shown(e, true)

func origin(entry: int) -> Vector3:
	var m: Array = entries[entry].m
	return Vector3(m[12], m[13], m[14])

func tint(entry: int) -> Color:
	var c = entries[entry].get("c")
	return Color.WHITE if c == null else Color(c[0], c[1], c[2])

## a loose copy of an entry's model (for debris), centred where the entry stands
func copy(entry: int) -> Node3D:
	var n := Node3D.new()
	for sub in templates[entries[entry].t]:
		var src := lib.get_node_or_null(String(sub.mesh)) as MeshInstance3D
		if src == null: continue
		var mi := MeshInstance3D.new()
		mi.mesh = src.mesh; mi.transform = src.transform
		n.add_child(mi)
	return n
