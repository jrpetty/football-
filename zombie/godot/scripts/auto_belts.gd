extends Node3D
## The lines: what rides them, how it is handed on, and how all of it is drawn. A line is a chain of 2 m stretches; goods
## keep half a stretch apart and are worked from the far end back, so a full line moves as one. The stretches, their
## trestles and the goods are MultiMeshes; goods move between ticks in the shader (last place + speed x age).

const D := preload("res://scripts/auto_defs.gd")
const GAP := 0.5
const EPS := 0.0005
const SEE := 95.0
const STRIDE := 20

var auto                               # sys_auto.gd
var order: Array = []                  # the stretches, far ends first
var count := 0                         # goods on lines
var _dirty := false                    # stretches to be drawn anew
var _now := 0.0
var _age := 0.0
var _items: Dictionary = {}            # shape -> index into these three
var _kinds: Array = []                 # MultiMesh
var _bufs: Array = []                  # what goes into it: 12 transform, 4 colour, 4 metres a second
var _ns: Array[int] = []
var _look: Dictionary = {}             # item -> [kind, colour, how loosely it lies]
var _none: Array = []
var _item_mat: ShaderMaterial
var _belt_mat: ShaderMaterial
var _bed: Dictionary = {}              # mesh name -> MultiMeshInstance3D
var _falls: Array = []                 # [when, where]: stretches still on their way down
var _phase := 0

func _ready() -> void:
	_item_mat = auto.models.material("goods")
	_belt_mat = auto.models.material("line")

func reset() -> void:
	order.clear(); _falls.clear(); count = 0; _dirty = true
	for mm in _kinds: mm.visible_instance_count = 0

func added(m, still: bool) -> void:
	m.set_meta("born", -100.0 if still else _now)
	_dirty = true
	if not still: _falls.append([_now + 0.32, Vector3(m.cx, m.h1, m.cz)])

## a line laid in one go comes down stretch after stretch
func cascade(ms: Array) -> void:
	_falls.clear()
	for i in ms.size():
		var t := _now + i * 0.07
		ms[i].set_meta("born", t)
		_falls.append([t + 0.32, Vector3(ms[i].cx, ms[i].h1, ms[i].cz)])
	_dirty = true

func gone(_m) -> void:
	_dirty = true

# ------------------------------------------------------------------ where things are
func where(m, p: float) -> Vector3:
	var y := lerpf(m.h0, m.h1, clampf(p, 0.0, 1.0))
	if m.din == m.dir: return Vector3(m.cx + m.dir.x * (2.0 * p - 1.0), y, m.cz + m.dir.y * (2.0 * p - 1.0))
	var a := clampf(p, 0.0, 1.0) * PI * 0.5
	var c := cos(a); var s := sin(a)
	return Vector3(m.cx - m.din.x + m.dir.x - m.dir.x * c + m.din.x * s, y, m.cz - m.din.y + m.dir.y - m.dir.y * c + m.din.y * s)

func spot(m, p: float, seed_ := -1.0) -> Vector4:
	var q := where(m, p)
	return Vector4(q.x, q.y, q.z, randf() if seed_ < 0.0 else seed_)

# ------------------------------------------------------------------ handing on
func relink() -> void:
	order.clear()
	var seen := {}
	for b in auto.belts: _aim(b)
	for b in auto.belts:
		if seen.has(b.id): continue
		var chain: Array = []
		var x = b
		while x != null and not seen.has(x.id):
			seen[x.id] = true; chain.append(x)
			x = x.nxt if x.mode == 1 or x.mode == 2 else null
		chain.reverse()
		order.append_array(chain)
	_dirty = true

func _aim(b) -> void:
	var to: Vector2i = b.tiles[0] + b.dir
	var n = auto.tiles.get(to)
	b.nxt = null; b.mode = 0
	if n == null:
		if auto.box_at(to) != null: b.mode = 4
	elif n.belt:
		if n.dir != -b.dir:
			b.nxt = n; b.mode = 1 if n.din == b.dir else 2
	elif auto.feeds(n, b.tiles[0], b.dir):
		b.nxt = n; b.mode = 3

## put one thing on stretch b; `side`: from its flank, on to the middle of it
func board(b, id: String, over: float, side: bool, at := Vector4(0, 0, 0, -1.0)) -> bool:
	var ps: Array = b.ps
	var n := ps.size()
	var p := over; var k := n
	if side:
		p = 0.5; k = 0
		while k < n and ps[k] > 0.5: k += 1
		if k > 0 and ps[k - 1] < 0.5 + GAP - 0.06: return false
		if k < n and ps[k] > 0.24: return false
	elif n > 0:
		var room: float = ps[n - 1] - GAP
		if room < -EPS: return false
		p = clampf(minf(over, room), 0.0, 1.0)
	b.ids.insert(k, id); ps.insert(k, p)
	b.at.insert(k, spot(b, p) if at.w < 0.0 else at)
	return true

func tick() -> void:
	var total := 0
	for b in order:
		var ps: Array = b.ps
		if ps.is_empty(): continue
		var step: float = b.speed * D.TICK
		var p: float = ps[0] + step
		var lim := 1.0
		var ahead := INF
		match b.mode:
			1:
				var q: Array = b.nxt.ps
				lim = 0.5 + q[q.size() - 1] if not q.is_empty() else INF
				p = minf(p, lim)
				if p >= 1.0 - EPS:
					if board(b.nxt, b.ids[0], maxf(0.0, p - 1.0), false, b.at[0]): ahead = 1.0 + b.nxt.ps[b.nxt.ps.size() - 1]
					else: p = minf(p, 1.0)
			2:
				if p >= 1.0 - EPS:
					if board(b.nxt, b.ids[0], 0.5, true, b.at[0]): ahead = 1.5
					else: p = 1.0
			3:
				if p >= 1.0 - EPS:
					if auto.take_in(b.nxt, b.ids[0], b.dir): ahead = 1.5
					else: p = 1.0
			4:
				if p >= 1.0 - EPS:
					if auto._into_box(b.tiles[0] + b.dir, b.ids[0]): ahead = 1.5
					else: p = 1.0
			_:
				if p > 0.84:
					p = maxf(ps[0], 0.84)
					if (auto.belts.size() + int(auto.clock * 10.0) + b.id) % 11 == 0: _aim(b)
		var i := 0
		if ahead < INF:
			ps.remove_at(0); b.ids.remove_at(0); b.at.remove_at(0)
		else:
			ps[0] = maxf(ps[0], p); ahead = ps[0]; i = 1
		while i < ps.size():
			var w: float = minf(ps[i] + step, ahead - GAP)
			if w > ps[i]: ps[i] = w
			ahead = ps[i]; i += 1
		total += i
	count = total

# ------------------------------------------------------------------ drawing the goods
## [index into _kinds, colour, whether it lies any way round]
func look(id: String) -> Array:
	if not _look.has(id):
		var shape := D.shape_of(id)
		if not _items.has(shape):
			_items[shape] = _kinds.size()
			var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_colors = true; mm.use_custom_data = true
			mm.mesh = auto.models.goods(shape); mm.instance_count = 64; mm.visible_instance_count = 0
			var node := MultiMeshInstance3D.new(); node.multimesh = mm; node.material_override = _item_mat; node.name = "Goods_" + shape
			node.custom_aabb = AABB(Vector3(-420, -40, -420), Vector3(840, 160, 840))
			add_child(node)
			var buf := PackedFloat32Array(); buf.resize(64 * STRIDE)
			_kinds.append(mm); _bufs.append(buf); _ns.append(0)
		_look[id] = [_items[shape], D.tint_of(id), 6.28 if shape == "ore" else 0.34]
	return _look[id]

func draw() -> void:
	_age = 0.0
	_ns.fill(0)
	var cam: Vector3 = auto.game.player.pos if auto.game.player != null else Vector3.ZERO
	var r := 1.0 / D.TICK
	for b in order:
		var ids: Array = b.ids
		var n := ids.size()
		if n == 0: continue
		var ps: Array = b.ps; var ats: Array = b.at
		var bx: float = b.cx; var bz: float = b.cz; var h0: float = b.h0; var rise: float = b.h1 - h0
		var dx := bx - cam.x; var dz := bz - cam.z
		var far := dx * dx + dz * dz > SEE * SEE
		var dir: Vector2 = b.dir; var din: Vector2 = b.din
		var bend := dir != din
		var fx := dir.x; var fz := dir.y; var up := rise * 0.5
		for i in n:
			var p: float = ps[i]
			var was: Vector4 = ats[i]
			var nx: float; var nz: float
			if bend:
				var a := p * PI * 0.5; var ca := cos(a); var sa := sin(a)
				nx = bx - din.x + dir.x - dir.x * ca + din.x * sa; nz = bz - din.y + dir.y - dir.y * ca + din.y * sa
				fx = din.x * ca + dir.x * sa; fz = din.y * ca + dir.y * sa
			else:
				var k := 2.0 * p - 1.0
				nx = bx + fx * k; nz = bz + fz * k
			var ny := h0 + rise * p
			ats[i] = Vector4(nx, ny, nz, was.w)
			if far: continue
			var lk: Array = _look.get(ids[i], _none)
			if lk.is_empty(): lk = look(ids[i])
			var w := was.w
			var kind: int = lk[0]
			var o: int = _ns[kind] * STRIDE; _ns[kind] += 1
			var buf: PackedFloat32Array = _bufs[kind]
			if o >= buf.size():
				buf.resize(buf.size() * 2); _bufs[kind] = buf; _kinds[kind].instance_count = buf.size() / STRIDE
			var g: float = (w - 0.5) * lk[2]
			var cg := cos(g); var sg := sin(g)
			var gx := fx * cg - fz * sg; var gz := fx * sg + fz * cg
			var off := (fposmod(w * 7.3, 1.0) - 0.5) * 0.16
			var c: Color = lk[1]; var v := 0.86 + fposmod(w * 3.7, 1.0) * 0.28
			buf[o] = gz; buf[o + 2] = gx; buf[o + 3] = was.x + fz * off
			buf[o + 5] = 1.0; buf[o + 6] = up; buf[o + 7] = was.y
			buf[o + 8] = -gx; buf[o + 10] = gz; buf[o + 11] = was.z - fx * off
			buf[o + 12] = c.r * v; buf[o + 13] = c.g * v; buf[o + 14] = c.b * v; buf[o + 15] = w
			buf[o + 16] = (nx - was.x) * r; buf[o + 17] = (ny - was.y) * r; buf[o + 18] = (nz - was.z) * r
	for k in _kinds.size():
		if _ns[k] > 0: _kinds[k].buffer = _bufs[k]
		_kinds[k].visible_instance_count = _ns[k]

## time was made up while nobody looked: nothing glides across the valley
func settle() -> void:
	for b in auto.belts:
		for i in b.ids.size(): b.at[i] = spot(b, b.ps[i], b.at[i].w)

func frame(dt: float) -> void:
	_now += dt
	_age = minf(_age + dt, D.TICK)
	_item_mat.set_shader_parameter("age", _age)
	_belt_mat.set_shader_parameter("now", _now)
	if _dirty: _redraw()
	while not _falls.is_empty() and _now >= float(_falls[0][0]):
		var at: Vector3 = _falls.pop_front()[1]
		auto.models.landed(at)

# ------------------------------------------------------------------ drawing the stretches
func _redraw() -> void:
	_dirty = false
	var rows := {}
	for b in auto.belts:
		var born := float(b.get_meta("born", -100.0))
		var r := D.rot_of(b.dir)
		var ax := D.turn(1.0, 0.0, r)
		var slope: float = (b.h1 - b.h0) * 0.5
		var bas := Basis(Vector3(ax.x, 0, ax.y), Vector3.UP, Vector3(b.dir.x, slope, b.dir.y))
		var key: String = "line"
		if b.din != b.dir: key = "bend_l" if Vector2(b.din) == ax else "bend_r"
		if b.type == "belt2": key += "2"
		var mid := Vector3(b.cx, (b.h0 + b.h1) * 0.5, b.cz)
		var v := float((b.id * 37) % 100) / 100.0
		_row(rows, key, Transform3D(bas, mid), Color(0.8 + 0.2 * v, 1, 1, 1), Color(born, b.speed * 2.0, 0, 0))
		# a trestle under the middle, its feet on the ground either side
		var g := minf(WorldData.height_at(b.cx + ax.x * 0.4, b.cz + ax.y * 0.4), WorldData.height_at(b.cx - ax.x * 0.4, b.cz - ax.y * 0.4))
		var flo := WorldData.ground_y(b.cx, b.cz, mid.y - 0.3)
		if flo > g + 0.35: g = flo
		var h := maxf(0.2, mid.y - 0.13 - g + 0.05)
		_row(rows, "trestle", Transform3D(Basis(Vector3(ax.x, 0, ax.y), Vector3(0, h, 0), Vector3(b.dir.x, 0, b.dir.y)), Vector3(b.cx, g - 0.05, b.cz)), Color(0.8 + 0.2 * v, 1, 1, 1), Color(born - 0.12, 0, 0, 0))
	for k in _bed:
		if not rows.has(k): _bed[k].multimesh.visible_instance_count = 0
	for k in rows:
		if not _bed.has(k):
			var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_colors = true; mm.use_custom_data = true
			mm.mesh = auto.models.goods(k)
			var node := MultiMeshInstance3D.new(); node.multimesh = mm; node.material_override = _belt_mat; node.name = k
			node.custom_aabb = AABB(Vector3(-420, -40, -420), Vector3(840, 160, 840))
			add_child(node); _bed[k] = node
		var list: Array = rows[k]
		var m: MultiMesh = _bed[k].multimesh
		if m.instance_count < list.size(): m.instance_count = maxi(64, list.size() * 2)
		for i in list.size():
			m.set_instance_transform(i, list[i][0]); m.set_instance_color(i, list[i][1]); m.set_instance_custom_data(i, list[i][2])
		m.visible_instance_count = list.size()

static func _row(rows: Dictionary, key: String, t: Transform3D, c: Color, d: Color) -> void:
	if not rows.has(key): rows[key] = []
	rows[key].append([t, c, d])
