extends RefCounted
## Finding the way for people who use doors: A* over the 1 m nav grid (native AStarGrid2D kept in step with
## WorldData.nav), then straightened with a test that uses the real colliders, so a path never asks anyone to
## squeeze through a gap they do not fit or up a step they cannot take. Closed doors are passable (whoever walks the path
## opens them); locked and boarded ones are not.

const N := 800
const HALF := 400.0
const R := 0.32
const STEP := 0.45
const DOOR_W := 3.0
const HUG_W := 1.7
const BAD_W := 25.0

var game
var ready := false
var searches := 0                     # A* runs since the start (tests, tuning)
var _grid := AStarGrid2D.new()
var _nav := PackedByteArray()         # the nav grid as last read
var _row := 0                         # sweep position
var _seen_version := -1
var _dirty := false
var _init_row := 0
var _doors: Dictionary = {}           # nav index -> door (a town door or a built one), open or shut
var _bad: Dictionary = {}             # nav index -> game time until which the cell is shunned
var _bad_t := 0.0
var _open_cells: Dictionary = {}      # nav index -> rev: known to be part of the big outside
var _rev := 0                         # bumped when anything but a door changes
var _dead_ends: Dictionary = {}       # "from region>to cell" -> [rev, until]
var _flood_cap := 700
var _flood_until := 0.0

func setup(g) -> void:
	game = g
	_grid.region = Rect2i(0, 0, N, N)
	_grid.cell_size = Vector2.ONE
	_grid.diagonal_mode = AStarGrid2D.DIAGONAL_MODE_ONLY_IF_NO_OBSTACLES
	_grid.default_compute_heuristic = AStarGrid2D.HEURISTIC_OCTILE
	_grid.default_estimate_heuristic = AStarGrid2D.HEURISTIC_OCTILE
	_grid.update()
	_nav.resize(N * N); _nav.fill(0)
	_grid.fill_solid_region(Rect2i(0, 0, N, 32)); _grid.fill_solid_region(Rect2i(0, N - 32, N, 32))
	_grid.fill_solid_region(Rect2i(0, 0, 32, N)); _grid.fill_solid_region(Rect2i(N - 32, 0, 32, N))
	# the lake
	var lk: Dictionary = WorldData.lake
	var r := float(lk.r) + 12.0
	for iz in range(int(lk.z - r + HALF), int(lk.z + r + HALF)):
		for ix in range(int(lk.x - r + HALF), int(lk.x + r + HALF)):
			if WorldData.water_depth(ix + 0.5 - HALF, iz + 0.5 - HALF) > 0.35: _grid.set_point_solid(Vector2i(ix, iz))
	for id in game.world.doors: add_door(game.world.doors[id])
	var b = game.modules.get("sys_build")
	if b != null:
		b.piece_placed.connect(func(p: Dictionary) -> void:
			if p.has("door_box"): add_door(p))
		b.piece_removed.connect(func(p: Dictionary) -> void:
			for k in _doors.keys():
				if is_same(_doors[k], p): _doors.erase(k))

func door_box(d: Dictionary):
	return d.get("door_box", d.get("box"))

func add_door(d: Dictionary) -> void:
	var b = door_box(d)
	if b == null: return
	for ix in range(int(floor(b.min.x + HALF)), int(floor(b.max.x - 0.001 + HALF)) + 1):
		for iz in range(int(floor(b.min.z + HALF)), int(floor(b.max.z - 0.001 + HALF)) + 1):
			_doors[iz * N + ix] = d

static func usable(d: Dictionary) -> bool:
	return not d.get("destroyed", false) and (d.get("open", false) or (not d.get("locked", false) and float(d.get("barricade", 0.0)) <= 0.0))

## keep the copy in step with the world: a few rows a frame, native compares, work only where something changed
func update(dt: float, rows := 100) -> void:
	if not ready:
		var stop := mini(N, _init_row + maxi(rows, 160))
		while _init_row < stop:
			_scan_row(_init_row); _init_row += 1
		if _init_row >= N:
			ready = true; _seen_version = WorldData.version; _dirty = true; _row = 0
		return
	if WorldData.version != _seen_version:
		_seen_version = WorldData.version; _dirty = true; _row = 0
	if _dirty:
		var stop := mini(N, _row + rows)
		while _row < stop:
			_scan_row(_row); _row += 1
		if _row >= N: _dirty = false
	_bad_t += dt
	if _bad_t > 5.0:
		_bad_t = 0.0
		for i in _bad.keys():
			if float(_bad[i]) < game.time:
				_bad.erase(i); _weigh(i % N, i / N)

func finish_sync() -> void:
	while not ready: update(0.0, 800)
	if WorldData.version != _seen_version or _dirty: update(0.0, 800)

func _scan_row(z: int) -> void:
	var o := z * N
	var now := WorldData.nav.slice(o, o + N)
	if now == _nav.slice(o, o + N): return
	for x in N:
		var i := o + x
		if now[x] != _nav[i]:
			var a := _passable(_nav[i], i, true); var b := _passable(now[x], i, false)
			_nav[i] = now[x]
			if x < 32 or z < 32 or x >= N - 32 or z >= N - 32: continue
			if a != b:
				_rev += 1
				if WorldData.water_depth(x + 0.5 - HALF, z + 0.5 - HALF) <= 0.35: _grid.set_point_solid(Vector2i(x, z), not b)
				for dz in range(-1, 2):
					for dx in range(-1, 2): _weigh(x + dx, z + dz)
			elif b: _weigh(x, z)

func _passable(v: int, i: int, was: bool) -> bool:
	if v == 0: return true
	if was: return not _grid.is_point_solid(Vector2i(i % N, i / N))
	if v == 255: return false
	var ref = WorldData.nav_ref.get(i)
	return ref is Dictionary and _is_door(ref)

static func _is_door(ref: Dictionary) -> bool:
	return String(ref.get("kind", "")) == "door" or ref.has("door_box")

func _weigh(x: int, z: int) -> void:
	if x < 1 or z < 1 or x >= N - 1 or z >= N - 1: return
	var i := z * N + x
	var w := 1.0
	if _bad.has(i): w = BAD_W
	elif _nav[i] != 0: w = DOOR_W
	elif _nav[i - 1] == 255 or _nav[i + 1] == 255 or _nav[i - N] == 255 or _nav[i + N] == 255: w = HUG_W
	elif _nav[i - 1] != 0 or _nav[i + 1] != 0 or _nav[i - N] != 0 or _nav[i + N] != 0: w = HUG_W
	_grid.set_point_weight_scale(Vector2i(x, z), w)

func shun(p: Vector3, secs := 45.0) -> void:
	var i := WorldData.nav_index(p.x, p.z)
	if i < 0: return
	_bad[i] = game.time + secs
	_weigh(i % N, i / N)

# ------------------------------------------------------------------ does a body fit?
## Ground under a standing body at (x, z), coming from `feet`, or NAN if it does not fit there or cannot step so high.
static func stand(x: float, z: float, feet: float, r := R, doors := true) -> float:
	var g := WorldData.ground_y(x, z, feet)
	var i := WorldData.nav_index(x, z)
	if i < 0: return NAN
	if WorldData.solid_map[i] & 1:
		var list := WorldData.query(x - r, z - r, x + r, z + r)
		for o in list:
			if o is WorldData.Box and o.tag != "foundation" and o.max.y > g and o.max.y - feet <= STEP and o.max.y - feet > -0.6 and x > o.min.x and x < o.max.x and z > o.min.z and z < o.max.z:
				g = o.max.y
		var y := maxf(g, feet - 0.3) if g < feet else feet
		for o in list:
			if o is WorldData.Box:
				if y + 1.7 <= o.min.y: continue
				if o.max.y - maxf(y, g) <= (0.56 if o.tag == "foundation" else STEP): continue
				if doors and (o.tag == "door" or o.tag == "pdoor") and o.ref is Dictionary and usable(o.ref): continue
				var dx: float = x - clampf(x, o.min.x, o.max.x); var dz: float = z - clampf(z, o.min.z, o.max.z)
				if dx * dx + dz * dz < r * r - 1e-4: return NAN
			else:
				if y > o.y1 or y + 1.7 < o.y0: continue
				var ex: float = x - o.x; var ez: float = z - o.z
				if ex * ex + ez * ez < (r + o.r) * (r + o.r) - 1e-4: return NAN
	if g - feet > 0.56: return NAN
	if WorldData.water_depth(x, z) > 0.45: return NAN
	return g

## can someone walk the straight line from a to b? Returns the ground height at b, or NAN
static func walk(a: Vector3, b: Vector3, r := R, doors := true) -> float:
	var dx := b.x - a.x; var dz := b.z - a.z
	var l := sqrt(dx * dx + dz * dz)
	var n := maxi(1, int(ceil(l / 0.28)))
	var y := a.y
	for k in range(1, n + 1):
		var t := float(k) / n
		var x := a.x + dx * t; var z := a.z + dz * t
		var s := stand(x, z, y, r, doors)
		if is_nan(s): return NAN
		y = s
	return y

# ------------------------------------------------------------------ the search
func _cell_free(c: Vector2i) -> bool:
	return c.x > 0 and c.y > 0 and c.x < N and c.y < N and not _grid.is_point_solid(c)

## the free cell nearest a point that a body standing at the point could step to
func _anchor(p: Vector3, need_walk: bool) -> Vector2i:
	var c := Vector2i(int(floor(p.x + HALF)), int(floor(p.z + HALF)))
	if _cell_free(c) and not _bad.has(c.y * N + c.x): return c
	var best := Vector2i(-1, -1); var bd := INF
	for dz in range(-3, 4):
		for dx in range(-3, 4):
			var q := c + Vector2i(dx, dz)
			if not _cell_free(q) or _bad.has(q.y * N + q.x): continue
			var w := Vector3(q.x + 0.5 - HALF, p.y, q.y + 0.5 - HALF)
			var d := Vector2(w.x - p.x, w.z - p.z).length_squared()
			if d >= bd: continue
			if need_walk and is_nan(walk(p, w, 0.29)): continue
			bd = d; best = q
	return best

## is this cell shut in a small space? Floods out until it has seen enough of the world to know that it is not.
func _enclosed(from: Vector2i, other: Vector2i) -> bool:
	var k0 := from.y * N + from.x
	if _open_cells.get(k0, -1) == _rev: return false
	var seen := {k0: true}
	var q := PackedInt32Array([k0]); var head := 0
	var goal := other.y * N + other.x
	while head < q.size():
		var i := q[head]; head += 1
		if i == goal: return false
		if _open_cells.get(i, -1) == _rev or q.size() >= _flood_cap:
			_open_cells[k0] = _rev
			return false
		for d in [1, -1, N, -N]:
			var j: int = i + d
			if not seen.has(j) and not _grid.is_point_solid(Vector2i(j % N, j / N)):
				seen[j] = true; q.append(j)
	return true

## Waypoints from a to b (b last), or empty when there is no way. `why` = "wait" while the grid is being read.
func find(a: Vector3, b: Vector3) -> PackedVector3Array:
	var out := PackedVector3Array()
	if not ready: return out
	var direct := Vector2(b.x - a.x, b.z - a.z).length()
	if direct < 14.0 and not is_nan(walk(a, b, R, false)):
		out.append(b); return out
	if _open_cells.size() > 4000: _open_cells.clear()
	for _try in 4:
		var ca := _anchor(a, true); var cb := _anchor(b, false)
		if ca.x < 0 or cb.x < 0: return PackedVector3Array()
		var memo := "%d,%d>%d" % [ca.x / 4, ca.y / 4, cb.y * N + cb.x]
		var de = _dead_ends.get(memo)
		if de != null and int(de[0]) == _rev and float(de[1]) > game.time: return PackedVector3Array()
		if game.time > _flood_until: _flood_cap = 700
		if ca != cb and (_enclosed(cb, ca) or _enclosed(ca, cb)):
			_dead_ends[memo] = [_rev, game.time + 20.0]
			return PackedVector3Array()
		searches += 1
		var cells := _grid.get_id_path(ca, cb)
		if cells.is_empty():
			if _dead_ends.size() > 300: _dead_ends.clear()
			_dead_ends[memo] = [_rev, game.time + 20.0]
			_flood_cap = 4000; _flood_until = game.time + 90.0; _open_cells.clear()
			return PackedVector3Array()
		var res := _straighten(a, b, cells)
		if not res.is_empty(): return res
	_dead_ends["%d,%d>%d" % [_anchor(a, true).x / 4, _anchor(a, true).y / 4, _anchor(b, false).y * N + _anchor(b, false).x]] = [_rev, game.time + 12.0]
	return PackedVector3Array()

## the two spots either side of a door and its middle, in walking order
func _door_way(d: Dictionary, from: Vector3) -> Array:
	var b = door_box(d)
	var c := Vector3((b.min.x + b.max.x) * 0.5, from.y, (b.min.z + b.max.z) * 0.5)
	var n := Vector3(0, 0, 1) if b.max.x - b.min.x > b.max.z - b.min.z else Vector3(1, 0, 0)
	if (from - c).dot(n) > 0.0: n = -n
	return [c - n * 0.75, c + n * 0.75]

func _straighten(a: Vector3, b: Vector3, cells: Array[Vector2i]) -> PackedVector3Array:
	# the cells as points, with each door on the way taken squarely through its middle
	var pts: Array = [a]; var pin: Array = [true]
	var last_door = null
	for i in range(0, cells.size()):
		var c := cells[i]
		var p := Vector3(c.x + 0.5 - HALF, 0.0, c.y + 0.5 - HALF)
		var d = _doors.get(c.y * N + c.x)
		if d != null:
			if not usable(d):
				shun(p, 30.0); return PackedVector3Array()
			if last_door != null and is_same(last_door, d): continue
			last_door = d
			# only when the path really goes through it, not past it
			var ahead := cells[mini(cells.size() - 1, i + 2)]; var behind: Vector3 = pts[pts.size() - 1]
			var w := _door_way(d, behind)
			var nrm: Vector3 = (w[1] - w[0]).normalized()
			var mid: Vector3 = (w[0] + w[1]) * 0.5
			var end := Vector3(ahead.x + 0.5 - HALF, 0.0, ahead.y + 0.5 - HALF)
			if i + 2 >= cells.size(): end = b
			if (end - mid).dot(nrm) > 0.0:
				pts.append(w[0]); pin.append(true); pts.append(w[1]); pin.append(true)
			continue
		if i == 0: continue
		pts.append(p); pin.append(false)
	if pts.size() > 1 and not pin[pts.size() - 1]:
		pts[pts.size() - 1] = b
	else: pts.append(b)
	if pin.size() < pts.size(): pin.append(true)
	pin[pts.size() - 1] = true
	var out := PackedVector3Array()
	var i := 0; var at: Vector3 = a
	while i < pts.size() - 1:
		# as far ahead as one can walk in a line, but never past a pinned point
		var lim := i + 1
		while lim < pts.size() - 1 and not pin[lim] and lim - i < 26: lim += 1
		var j := lim; var y := NAN
		while true:
			var q: Vector3 = pts[j]
			y = walk(at, Vector3(q.x, at.y, q.z))
			if not is_nan(y) or j <= i + 1: break
			j = i + maxi(1, (j - i) / 2)
		if is_nan(y):
			# the very next cell will not do as it stands: give way a little, or keep off it from now on
			var q: Vector3 = pts[i + 1]
			var fixed := false
			if not pin[i + 1]:
				var rs: Dictionary = WorldData.resolve(Vector3(q.x, at.y, q.z), R + 0.03, 1.7, STEP, "door", "pdoor")
				if rs.hit and not rs.jam:
					y = walk(at, Vector3(rs.pos.x, at.y, rs.pos.z))
					if not is_nan(y):
						q = rs.pos; fixed = true
			elif i + 1 == pts.size() - 1:
				# the goal itself is not a place to stand: stop at the nearest spot that is
				return out if out.size() > 0 and Vector2(at.x - b.x, at.z - b.z).length() < 1.6 else _fail(q, at, out)
			if not fixed: return _fail(q, at, out)
			at = Vector3(q.x, y, q.z); out.append(at); i += 1
			continue
		at = Vector3(pts[j].x, y, pts[j].z); out.append(at); i = j
	return out

func _fail(q: Vector3, at: Vector3, _out: PackedVector3Array) -> PackedVector3Array:
	shun(q)
	if Vector2(q.x - at.x, q.z - at.z).length() > 1.6: shun((q + at) * 0.5)
	return PackedVector3Array()
