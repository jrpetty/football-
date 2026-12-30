class_name Stains
extends Node3D
## Everything that has been spilt, trodden and burnt into floors and walls: pools that spread and dry, spatter on the wall
## behind whoever was hit, the drops a wounded man leaves, prints of the boots that walked through it, the long smear of a
## body dragged away. One draw for all of them; the oldest and faintest make room. Rain takes what lies in the open.
##
##   pool(at, size)            something bled out here            spray(at, dir, k)   a blow or a shot, seen from where it left
##   put(cell, at, n, …)       any one of them                   wet_at(p)           how wet the blood under a foot is (0..1)
##   scrub(at, r)              cleaned away                       rows() / load_rows()

const MAX := 900
const POOL := 0; const SPRAY := 4; const DROPS := 7; const DRIP := 8; const SMEAR := 9; const BOOT := 10; const BARE := 11
const HAND := 12; const HAND_DRAG := 13; const SCORCH := 14; const ASH := 15
const BLOOD := 0.0; const SOOT := 1.0; const CINDER := 2.0; const SNOW := 3.0; const ROT := 4.0

class Stain:
	var cell := 0; var at := Vector3.ZERO; var n := Vector3.UP; var x := Vector3.RIGHT
	var w := 1.0; var h := 1.0; var wet := 1.0; var left := 1.0; var kind := 0.0; var out := false
	var grow := 0.0; var grow_t := 0.0       # a pool still spreading: seconds it takes, seconds so far

var list: Array = []                 # Stain, by its place in the MultiMesh; null where none is
var game = null
var _mm: MultiMesh
var _soak: MultiMesh                 # the same places again, for what has gone into open ground
var _free: Array = []
var _hash: Dictionary = {}           # square metre -> [index, ...] of the pools and smears a boot can get wet in
var _growing: Array = []
var _scan := 0
var _late := 0.0
var _rng := RandomNumberGenerator.new()

func _ready() -> void:
	_rng.randomize()
	_mm = MultiMesh.new(); _mm.transform_format = MultiMesh.TRANSFORM_3D; _mm.use_custom_data = true
	var q := PlaneMesh.new(); q.size = Vector2.ONE; _mm.mesh = q; _mm.instance_count = MAX; _mm.visible_instance_count = 0
	var m := ShaderMaterial.new(); m.shader = load("res://shaders/stain.gdshader"); m.set_shader_parameter("atlas", load("res://assets/tex/fx/stains.png")); m.render_priority = 1
	var mi := MultiMeshInstance3D.new(); mi.multimesh = _mm; mi.material_override = m; mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	mi.custom_aabb = AABB(Vector3(-420, -60, -420), Vector3(840, 240, 840)); add_child(mi)
	_soak = MultiMesh.new(); _soak.transform_format = MultiMesh.TRANSFORM_3D; _soak.use_custom_data = true; _soak.mesh = q; _soak.instance_count = MAX; _soak.visible_instance_count = 0
	var m2 := ShaderMaterial.new(); m2.shader = load("res://shaders/soak.gdshader"); m2.set_shader_parameter("atlas", m.get_shader_parameter("atlas")); m2.render_priority = 0
	var mi2 := MultiMeshInstance3D.new(); mi2.multimesh = _soak; mi2.material_override = m2; mi2.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; mi2.custom_aabb = mi.custom_aabb; add_child(mi2)

func count() -> int: return list.size() - _free.size()

func clear() -> void:
	list.clear(); _free.clear(); _hash.clear(); _growing.clear(); _mm.visible_instance_count = 0; _soak.visible_instance_count = 0

# ------------------------------------------------------------------ putting them down
## `up` is the way the top of the picture points (the way it flew, the way the foot went); any if zero
func put(cell: int, at: Vector3, n: Vector3, size: Vector2, up := Vector3.ZERO, kind := BLOOD, wet := 1.0, left := 1.0, mirror := false) -> int:
	var s := Stain.new(); s.cell = cell + (16 if mirror else 0); s.at = at; s.n = n.normalized(); s.w = size.x; s.h = size.y; s.kind = kind; s.wet = wet; s.left = left
	if up == Vector3.ZERO: up = Vector3(cos(_rng.randf() * TAU), _rng.randf() - 0.5, sin(_rng.randf() * TAU))
	var z := -(up - s.n * up.dot(s.n))                     # (the top of the picture is -z of the plane)
	if z.length_squared() < 1e-5: z = s.n.cross(Vector3(0.7, 0.1, 0.7))
	s.x = s.n.cross(z.normalized()).normalized()
	s.out = WorldData.floor_at(at.x, at.z).is_empty()
	return _store(s)

func _store(s: Stain) -> int:
	var i := -1
	if not _free.is_empty(): i = _free.pop_back()
	elif list.size() < MAX: i = list.size(); list.append(null); _mm.visible_instance_count = list.size(); _soak.visible_instance_count = list.size()
	else:
		# room is made by the faintest of a few taken at random
		var worst := INF
		for k in 24:
			var j := _rng.randi() % list.size(); var o: Stain = list[j]
			var v := o.left * (0.4 + o.wet) * (2.0 if o.cell % 16 < 4 else 1.0)
			if v < worst: worst = v; i = j
		_drop(i); _free.erase(i)
	list[i] = s
	if s.cell % 16 < SPRAY or s.cell % 16 == SMEAR and s.kind == BLOOD:
		for c in _cells(s):
			if not _hash.has(c): _hash[c] = []
			_hash[c].append(i)
	_show(i); return i

func _cells(s: Stain) -> Array:
	var out: Array = []; var r := maxf(s.w, s.h) * 0.4
	for x in range(int(floor(s.at.x - r)), int(floor(s.at.x + r)) + 1):
		for z in range(int(floor(s.at.z - r)), int(floor(s.at.z + r)) + 1): out.append(Vector2i(x, z))
	return out

func _drop(i: int) -> void:
	var s: Stain = list[i]
	if s == null: return
	for c in _cells(s):
		if _hash.has(c):
			_hash[c].erase(i)
			if _hash[c].is_empty(): _hash.erase(c)
	_growing.erase(i); list[i] = null; _free.append(i)
	_mm.set_instance_transform(i, NOWHERE); _soak.set_instance_transform(i, NOWHERE)

const NOWHERE := Transform3D(Vector3(0.0001, 0, 0), Vector3(0, 0.0001, 0), Vector3(0, 0, 0.0001), Vector3(0, -500, 0))
func _show(i: int) -> void:
	var s: Stain = list[i]
	var in_ground: bool = s.out and s.n.y > 0.5 and (s.kind == BLOOD or s.kind == SOOT); var t := xform(s)
	var over: bool = not in_ground or s.kind == BLOOD and s.wet > 0.3 and s.cell % 16 < SPRAY        # (only a pool has any shine left to lay over it)
	_mm.set_instance_transform(i, t if over else NOWHERE); _soak.set_instance_transform(i, t if in_ground else NOWHERE)
	var d := Color(s.cell + (32 if in_ground else 0), s.wet, s.left, s.kind); _mm.set_instance_custom_data(i, d); _soak.set_instance_custom_data(i, d)

## how one lies in the world: x along the picture, y out of the surface, -z to the top of the picture
static func xform(s: Stain) -> Transform3D:
	var k := 1.0
	if s.grow > 0.0: k = lerpf(0.22, 1.0, 1.0 - pow(1.0 - clampf(s.grow_t / s.grow, 0.0, 1.0), 2.2))
	var z := s.x.cross(s.n)
	return Transform3D(Basis(s.x * s.w * k, s.n, z * s.h * k), s.at + s.n * 0.004)

# ------------------------------------------------------------------ on the floor
## the plane under a spot, as far as a flat thing `r` wide can lie on it: [height, normal, how much of r fits]
func _bed(at: Vector3, r: float) -> Array:
	var y := WorldData.ground_y(at.x, at.z, at.y + 0.6); var open := absf(y - WorldData.height_at(at.x, at.z)) < 0.05
	if open and WorldData.floor_at(at.x, at.z).is_empty(): return [y + 0.012, WorldData.normal_at(at.x, at.z), 1.0]
	for k in [1.0, 0.7, 0.45, 0.25]:
		var ok := true
		for a in 6:
			var q := at + Vector3(cos(a * TAU / 6.0), 0, sin(a * TAU / 6.0)) * r * float(k)
			if absf(WorldData.ground_y(q.x, q.z, y + 0.5) - y) > 0.03: ok = false; break
		if ok: return [y, Vector3.UP, k]
	return [y, Vector3.UP, 0.15]

func floor_put(cell: int, at: Vector3, size: Vector2, up := Vector3.ZERO, kind := BLOOD, wet := 1.0, left := 1.0, mirror := false) -> int:
	if WorldData.water_depth(at.x, at.z) > 0.03 and absf(WorldData.height_at(at.x, at.z) - at.y) < 1.0: return -1
	var b := _bed(at, maxf(size.x, size.y) * 0.42)
	if float(b[2]) < 0.2: return -1
	return put(cell, Vector3(at.x, float(b[0]), at.z), b[1], size * float(b[2]), up, kind, wet, left, mirror)

## a dark pool where something bled out; it takes its time to spread
func pool(at: Vector3, size := 1.0, secs := 7.0) -> void:
	# more into one that is there already makes it bigger, not two of them
	for i in _hash.get(Vector2i(int(floor(at.x)), int(floor(at.z))), []):
		var o: Stain = list[i]
		if o.cell % 16 < SPRAY and o.kind == BLOOD and o.at.distance_to(at) < o.w * 0.3 and o.wet > 0.5:
			o.w = minf(o.w * 1.12, 2.1); o.h = o.w; o.wet = 1.0; _show(i); return
	var s := size * _rng.randf_range(1.0, 1.7); var j := floor_put(POOL + _rng.randi() % 4, at, Vector2(s, s))
	if j < 0: return
	if secs > 0.0:
		list[j].grow = secs * _rng.randf_range(0.7, 1.3); _growing.append(j); _show(j)

## flung off by a blow or carried through by a bullet: on the wall behind, if there is one near, and on the floor
func spray(at: Vector3, dir: Vector3, k := 1.0) -> void:
	var d := dir.normalized() if dir.length_squared() > 0.001 else Vector3.DOWN
	var side := d + Vector3(_rng.randf_range(-0.12, 0.12), _rng.randf_range(-0.1, 0.1), _rng.randf_range(-0.12, 0.12)); side = side.normalized()
	var hit := WorldData.raycast(at, side, 2.6)
	if hit.t < 2.6 and hit.obj is WorldData.Box and not String(hit.obj.tag) in ["door", "glass", "window", "hidden"]:
		var s: float = _rng.randf_range(0.45, 0.8) * k * (0.7 + float(hit.t) * 0.25); var up := Vector3(side.x, side.y + 0.35, side.z)
		on_wall(SPRAY + _rng.randi() % 3, at + side * float(hit.t), hit.normal, Vector2(s, s), up - hit.normal * up.dot(hit.normal) + Vector3(0, 0.25, 0))
	var f := at + Vector3(d.x, 0, d.z) * _rng.randf_range(0.5, 1.2); var s2 := _rng.randf_range(0.6, 1.1) * k
	if not WorldData.blocked(at, f + Vector3(0, 0.3, 0)):
		floor_put(SPRAY + _rng.randi() % 3 if _rng.randf() < 0.65 else DROPS, f, Vector2(s2, s2), Vector3(d.x, 0, d.z))

## flat on a wall, and only as big as the wall is there
func on_wall(cell: int, at: Vector3, n: Vector3, size: Vector2, up := Vector3.UP, kind := BLOOD, wet := 1.0, mirror := false) -> int:
	var t := n.cross(Vector3.UP).normalized() if absf(n.y) < 0.9 else Vector3.RIGHT; var v := t.cross(n)
	for k in [1.0, 0.65, 0.4]:
		var ok := true
		for c in [Vector2(-1, -1), Vector2(1, -1), Vector2(-1, 1), Vector2(1, 1)]:
			var q: Vector3 = at + t * c.x * size.x * 0.45 * float(k) + v * c.y * size.y * 0.45 * float(k) + n * 0.12
			var h := WorldData.raycast(q, -n, 0.3)
			if absf(float(h.t) - 0.12) > 0.02: ok = false; break
		if ok: return put(cell, at, n, size * float(k), up, kind, wet, 1.0, mirror)
	return -1

## how wet the blood is that a foot comes down in
func wet_at(p: Vector3) -> float:
	var best := 0.0
	for i in _hash.get(Vector2i(int(floor(p.x)), int(floor(p.z))), []):
		var s: Stain = list[i]
		if s == null or s.wet < 0.12 or absf(s.at.y - p.y) > 0.4: continue
		var d := Vector2(p.x - s.at.x, p.z - s.at.z).length()
		if d < maxf(s.w, s.h) * (0.32 if s.cell % 16 < SPRAY else 0.4): best = maxf(best, s.wet * s.left)
	return best

## what lies within r of a spot: how many, for whoever has a rag in hand
func near(at: Vector3, r: float, on_walls := true) -> Array:
	var out: Array = []
	for i in list.size():
		var s: Stain = list[i]
		if s != null and s.kind != SNOW and s.at.distance_squared_to(at) < r * r and (on_walls or s.n.y > 0.7): out.append(i)
	return out

func scrub(at: Vector3, r: float) -> int:
	var l := near(at, r)
	for i in l: _drop(i)
	return l.size()

# ------------------------------------------------------------------ time and weather
func tick(dt: float, dt_min: float, rain: float, snowing: bool) -> void:
	for k in range(_growing.size() - 1, -1, -1):
		var i: int = _growing[k]; var g: Stain = list[i]; g.grow_t += dt; _show(i)
		if g.grow_t >= g.grow: g.grow = 0.0; _growing.remove_at(k)
	_late += dt_min
	if list.is_empty(): return
	# a slice at a time: each comes round every couple of seconds, and gets what it missed
	var n := mini(24, list.size())
	for _i in n:
		_scan += 1
		if _scan >= list.size(): _scan = 0; _due = _late; _late = 0.0
		var s: Stain = list[_scan]
		if s == null or _due <= 0.0: continue
		var was := s.wet; var l := s.left; var hrs := _due / 60.0
		s.wet = maxf(0.0, s.wet - hrs * (0.55 if s.cell % 16 < SPRAY else 1.6) * (0.6 if s.out and rain > 0.05 else 1.0))
		if s.out:
			if s.kind == SNOW: s.left -= hrs * (3.0 if snowing else 0.12)
			elif snowing: s.left -= hrs * 0.8 * rain
			elif rain > 0.03: s.left -= hrs * rain * (0.28 if s.kind == BLOOD else 0.1)
			else: s.left -= hrs * 0.004
		if s.kind == BLOOD and s.wet <= 0.0: s.left -= hrs * 0.0015
		if s.left <= 0.04: _drop(_scan)
		elif absf(was - s.wet) > 0.004 or absf(l - s.left) > 0.004: _show(_scan)
var _due := 0.0

# ------------------------------------------------------------------ saved
func rows() -> Array:
	var out: Array = []
	for s in list:
		if s == null or s.kind == SNOW: continue
		out.append([s.cell, snappedf(s.at.x, 0.01), snappedf(s.at.y, 0.001), snappedf(s.at.z, 0.01), snappedf(s.n.x, 0.01), snappedf(s.n.y, 0.01), snappedf(s.n.z, 0.01), snappedf(s.x.x, 0.01), snappedf(s.x.y, 0.01), snappedf(s.x.z, 0.01), snappedf(s.w, 0.01), snappedf(s.h, 0.01), snappedf(s.wet, 0.01), snappedf(s.left, 0.01), s.kind])
	return out

func load_rows(a: Array) -> void:
	clear()
	for r in a:
		if not (r is Array) or r.size() < 15 or list.size() >= MAX: continue
		var s := Stain.new(); s.cell = int(r[0]); s.at = Vector3(r[1], r[2], r[3]); s.n = Vector3(r[4], r[5], r[6]).normalized()
		s.x = Vector3(r[7], r[8], r[9]); s.x = (s.x - s.n * s.x.dot(s.n)).normalized(); s.w = float(r[10]); s.h = float(r[11]); s.wet = float(r[12]); s.left = float(r[13]); s.kind = float(r[14])
		if s.n.length_squared() < 0.5 or s.x.length_squared() < 0.5: continue
		s.out = WorldData.floor_at(s.at.x, s.at.z).is_empty(); _store(s)
