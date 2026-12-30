class_name PropShape
## The true shape of a piece of furniture, for putting things on it: every level surface of the model, how much room
## there is above it, and which parts of its box are solid. Worked out once per kind from the mesh, on another thread.

const C := 0.04                       # cell size in metres

var mn := Vector3.ZERO
var nx := 0
var ny := 0
var nz := 0
var occ := PackedByteArray()          # solid cells, x + nx * (z + nz * y)
var tops: Array = []                  # per column: heights of level surfaces, highest first (PackedFloat32Array)

static var _all: Dictionary = {}
static var _task := -1
static var _todo: Array = []
static var _lock := Mutex.new()

## Start working the kinds out. The meshes are read here and now (they live with the renderer); the sums are done on
## another thread.
static func prepare(kinds: Array) -> void:
	finish(); _todo = []
	for k in kinds:
		if not _all.has(k): _todo.append([k, faces_of(k)])
	if not _todo.is_empty(): _task = WorkerThreadPool.add_task(_work, false, "furniture shapes")

static func _work() -> void:
	for r in _todo:
		var s := PropShape.new(); s._fill(r[1])
		_lock.lock(); _all[r[0]] = s; _lock.unlock()

static func finish() -> void:
	if _task >= 0: WorkerThreadPool.wait_for_task_completion(_task); _task = -1

## null until it is known
static func of(kind: String) -> PropShape:
	_lock.lock(); var s = _all.get(kind); _lock.unlock()
	return s

static func faces_of(kind: String) -> PackedVector3Array:
	var faces := PackedVector3Array(); var path := "res://assets/models/props/%s.glb" % kind
	if ResourceLoader.exists(path):
		var n: Node = (load(path) as PackedScene).instantiate(); _gather(n, Transform3D.IDENTITY, faces); n.free()
	return faces

static func _gather(n: Node, t: Transform3D, out: PackedVector3Array) -> void:
	if n is Node3D: t = t * n.transform
	if n is MeshInstance3D and n.mesh != null: out.append_array(t * n.mesh.get_faces())
	for c in n.get_children(): _gather(c, t, out)

func _fill(f: PackedVector3Array) -> void:
	if f.is_empty(): return
	mn = f[0]; var mx := f[0]
	for v in f: mn = mn.min(v); mx = mx.max(v)
	nx = int(ceil((mx.x - mn.x) / C)) + 1; ny = int(ceil((mx.y - mn.y) / C)) + 1; nz = int(ceil((mx.z - mn.z) / C)) + 1
	occ.resize(nx * ny * nz); tops.resize(nx * nz)
	for i in tops.size(): tops[i] = PackedFloat32Array()
	for i in range(0, f.size(), 3):
		var a := f[i]; var ab := f[i + 1] - a; var ac := f[i + 2] - a
		var n := ab.cross(ac); var area := n.length()
		if area < 1e-9: continue
		# clockwise is the front of a face here
		var up := -n.y / area
		var ku := maxi(1, int(ceil(ab.length() / (C * 0.8)))); var kv := maxi(1, int(ceil(ac.length() / (C * 0.8))))
		for u in ku + 1:
			for v in kv + 1:
				var fu := u / float(ku); var fv := v / float(kv)
				if fu + fv > 1.0001: continue
				var p := a + ab * fu + ac * fv - mn; var cx := int(p.x / C); var cz := int(p.z / C)
				occ[cx + nx * (cz + nz * int(p.y / C))] = 1
				if up > 0.94: tops[cx + nx * cz] = _add(tops[cx + nx * cz], p.y + mn.y)

func _add(list: PackedFloat32Array, y: float) -> PackedFloat32Array:
	for i in list.size():
		if absf(list[i] - y) < 0.018:
			list[i] = maxf(list[i], y); return list
		if list[i] < y: list.insert(i, y); return list
	list.append(y); return list

func inside(p: Vector3) -> bool:
	var q := p - mn
	return q.x >= 0.0 and q.y >= 0.0 and q.z >= 0.0 and q.x < nx * C and q.y < ny * C and q.z < nz * C

func solid(p: Vector3) -> bool:
	if not inside(p): return false
	var q := p - mn
	return occ[int(q.x / C) + nx * (int(q.z / C) + nz * int(q.y / C))] == 1

## the highest level surface at or below this height, -INF for none
func top_below(x: float, z: float, y: float) -> float:
	var cx := int(floor((x - mn.x) / C)); var cz := int(floor((z - mn.z) / C))
	if cx < 0 or cz < 0 or cx >= nx or cz >= nz: return -INF
	for h in tops[cx + nx * cz]:
		if h <= y: return h
	return -INF

## how much air there is over a surface at this spot
func room(x: float, z: float, y: float) -> float:
	var cx := int(floor((x - mn.x) / C)); var cz := int(floor((z - mn.z) / C))
	if cx < 0 or cz < 0 or cx >= nx or cz >= nz: return INF
	for k in range(int((y - mn.y) / C) + 2, ny):
		if occ[cx + nx * (cz + nz * k)] == 1: return k * C + mn.y - y
	return INF

## Does something this big stand level and free here? Returns the height it stands at, or -INF.
func stand(x: float, z: float, y: float, half: Vector2, tall: float) -> float:
	var h := top_below(x, z, y)
	if h == -INF: return h
	var n := 0; var held := 0
	for i in 3:
		for j in 3:
			var px := x + (i - 1) * half.x; var pz := z + (j - 1) * half.y; n += 1
			var o := top_below(px, pz, h + 0.03)
			if room(px, pz, h) < tall: return -INF
			if o > h - 0.03: held += 1
			h = maxf(h, o)
	return h if held >= 7 else -INF

## Places for loose things: random spots at which something of this size stands. Highest surfaces are the likeliest.
func spots(rng: RandomNumberGenerator, half: Vector2, tall: float, want: int, low := 0.3) -> Array:
	var out: Array = []
	if tops.is_empty(): return out
	for tries in want * 14:
		if out.size() >= want: break
		var cx := rng.randi() % nx; var cz := rng.randi() % nz; var list: PackedFloat32Array = tops[cx + nx * cz]
		if list.is_empty(): continue
		var y := list[0] if rng.randf() < 0.7 else list[rng.randi() % list.size()]
		if y < low: continue
		var x := mn.x + (cx + 0.5) * C; var z := mn.z + (cz + 0.5) * C; var h := stand(x, z, y + 0.001, half, tall)
		if h == -INF or absf(h - y) > 0.03: continue
		out.append(Vector3(x, h, z))
	return out
