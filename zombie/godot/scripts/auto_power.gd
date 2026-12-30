extends Node3D
## Who is wired to whom, and how much there is to go round. Poles string themselves to the nearest poles within 16.5 m
## and to machines within 10 m; every connected lot is one Net. A net that is asked for more than it has gives everybody
## the same share: machines slow down and lamps go dim, nothing trips. The wires are one mesh, drawn by wire.gdshader.

const D := preload("res://scripts/auto_defs.gd")
const POLE_POLE := 16.5
const POLE_MACHINE := 10.0
const FEED := 12.0                    # how far a house may be from the pole or engine that feeds it
const BAT_RATE := 6.0                  # kW a battery bank takes or gives

class Net extends RefCounted:
	var all: Array = []
	var loads: Array = []
	var free: Array = []               # sun and wind
	var fired: Array = []              # burns something
	var bats: Array = []
	var feeds: Array = []              # houses and the like that are not ours: {id, at, kw, src}
	var supply := 0.0                  # what it can make now, batteries aside
	var demand := 0.0
	var sat := 0.0
	var charge := 0.0
	var cap := 0.0
	var flow := 0.0                    # into the batteries (+) or out of them (-)

var auto                               # sys_auto.gd
var nets: Array = []
var dirty := false
var wires: Array = []                  # [from M, to M]
var feeds: Dictionary = {}             # id -> {id, at, kw, src, net}
var _mesh: MeshInstance3D
var _mat: ShaderMaterial
var _born: Dictionary = {}             # "a-b" -> when it was strung
var _now := 0.0

func _ready() -> void:
	_mat = ShaderMaterial.new(); _mat.shader = load("res://scripts/auto_wire.gdshader")
	_mesh = MeshInstance3D.new(); _mesh.material_override = _mat; _mesh.name = "Wires"
	_mesh.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(_mesh)

func _process(dt: float) -> void:
	_now += dt
	if _mesh.visible: _mat.set_shader_parameter("now", _now)

func reset() -> void:
	nets.clear(); wires.clear(); feeds.clear(); _born.clear(); dirty = false; _mesh.mesh = null

# ------------------------------------------------------------------ customers outside: a house on our wires
## the pole or engine nearest to a point on somebody's wall, or null
func source_for(at: Vector3):
	var best = null; var bd := FEED
	for m in auto.works:
		if m.type != "pole" and float(m.def.supply) <= 0.0 and not m.def.has("cap"): continue
		var d := Vector2(m.cx - at.x, m.cz - at.z).length()
		if d <= bd: bd = d; best = m
	return best

func add_feed(id: int, at: Vector3, kw: float) -> bool:
	if feeds.has(id) and feeds[id].at.distance_squared_to(at) < 0.01 and feeds[id].src != null and not dirty:
		feeds[id].kw = kw; return true
	if source_for(at) == null: return false
	feeds[id] = {"id": id, "at": at, "kw": kw, "src": null, "net": -1}; dirty = true
	return true

func remove_feed(id: int) -> void:
	if feeds.erase(id): dirty = true

func feed_power(id: int) -> float:
	if not feeds.has(id): return 0.0
	if dirty: rebuild()
	var i: int = feeds[id].net
	return nets[i].sat if i >= 0 and i < nets.size() else 0.0

## after loading: the wires have hung there all along
func settle() -> void:
	for k in _born: _born[k] = -100.0
	_draw()

static func hook(m) -> Vector3:
	if not m.def.has("wire"): return Vector3(m.cx, m.y + 1.0, m.cz)
	var w: Array = m.def.wire
	var q := D.turn(float(w[0]), float(w[2]), m.rot)
	return Vector3(m.cx + q.x, m.y + float(w[1]), m.cz + q.y)

static func wants_wire(m) -> bool:
	return not m.belt and m.type != "pole" and (float(m.def.draw) > 0.0 or float(m.def.supply) > 0.0 or m.def.has("cap"))

func rebuild() -> void:
	dirty = false
	var poles: Array = []; var ends: Array = []
	for m in auto.works:
		m.net = -1
		if m.type == "pole": poles.append(m)
		elif wants_wire(m): ends.append(m)
	var root := {}
	for m in poles: root[m.id] = m.id
	for m in ends: root[m.id] = m.id
	var find := func(i: int) -> int:
		while int(root[i]) != i:
			root[i] = root[root[i]]; i = root[i]
		return i
	wires = []
	# poles: shortest spans first, and no more of them than it takes
	var spans: Array = []
	for i in poles.size():
		for j in range(i + 1, poles.size()):
			var a = poles[i]; var b = poles[j]
			var d := hook(a).distance_to(hook(b))
			if d <= POLE_POLE: spans.append([d, a, b])
	spans.sort_custom(func(a, b) -> bool: return a[0] < b[0])
	for s in spans:
		var ra: int = find.call(s[1].id); var rb: int = find.call(s[2].id)
		if ra != rb:
			root[ra] = rb; wires.append([s[1], s[2]])
	var drops: Array = []
	for m in ends:
		var p = pole_for(m.cx, m.cz, m.type, m.rot, poles)
		if p == null: continue
		if m.type == "fence": drops.append([hook(p).distance_to(hook(m)), p, m]); continue
		root[find.call(m.id)] = find.call(p.id); wires.append([p, m])
	# a run of electric fence passes the current along itself
	var posts := {}
	for m in ends:
		if m.type != "fence": continue
		var d := Vector2i(0, 1) if m.rot & 1 else Vector2i(1, 0)
		for s in [-1, 1]:
			var c: Vector2i = Vector2i(roundi(m.cx), roundi(m.cz)) + d * s
			if posts.has(c): root[find.call(m.id)] = find.call(posts[c].id)
			else: posts[c] = m
	drops.sort_custom(func(a, b) -> bool: return a[0] < b[0])
	for s in drops:                       # one wire feeds the whole run
		var ra: int = find.call(s[1].id); var rb: int = find.call(s[2].id)
		if ra != rb:
			root[ra] = rb; wires.append([s[1], s[2]])
	var by := {}
	var old := nets
	nets = []
	for m in poles + ends:
		var r: int = find.call(m.id)
		if not by.has(r):
			by[r] = nets.size(); nets.append(Net.new())
		var n: Net = nets[by[r]]
		n.all.append(m)
	for id in feeds:
		var f: Dictionary = feeds[id]
		f.src = source_for(f.at); f.net = -1
		if f.src != null: nets[by[find.call(f.src.id)]].feeds.append(f)
	for i in range(nets.size() - 1, -1, -1):
		if nets[i].all.size() < 2 and nets[i].feeds.is_empty(): nets.remove_at(i)          # on its own is not a net
	for i in nets.size():
		var n: Net = nets[i]
		for f in n.feeds: f.net = i
		for m in n.all:
			m.net = i
			if m.def.has("cap"): n.bats.append(m); n.cap += float(m.def.cap)
			elif float(m.def.supply) > 0.0: (n.fired if m.def.has("fuels") else n.free).append(m)
			elif float(m.def.draw) > 0.0: n.loads.append(m)
	old.clear()
	tick(0.0)
	_draw()

func pole_for(cx: float, cz: float, type: String, rot: int, poles := []):
	if poles.is_empty():
		for m in auto.works:
			if m.type == "pole": poles.append(m)
	var best = null; var bd := INF
	var h := D.half(type, rot)
	for p in poles:
		# to the nearest side of it, as the web game does for its big machines
		var d := Vector2(maxf(0.0, absf(p.cx - cx) - h.x), maxf(0.0, absf(p.cz - cz) - h.y)).length()
		if d <= POLE_MACHINE and d < bd: bd = d; best = p
	return best

func wind() -> float:
	var w = auto.game.modules.get("weather")
	return 0.45 if w == null else clampf(float(w.wind), 0.0, 1.0)

func sun() -> float:
	var w = auto.game.modules.get("weather")
	var cover: float = 0.0 if w == null else clampf(float(w.cover), 0.0, 1.0)
	return clampf(float(auto.game.sky.daylight), 0.0, 1.0) * (1.0 - 0.78 * cover)

func can_give(m) -> float:
	if not m.on or m.fire > 0.0 or m.wear >= 1.0: return 0.0
	var full := float(m.def.supply) * (0.7 if m.hp < m.max_hp * 0.4 else 1.0)
	match m.type:
		"solar": return full * sun()
		"windmill": return full * smoothstep(0.04, 0.75, wind())
	if m.fuel <= 0.0 and not auto._has_fuel(m): return 0.0
	return full

func tick(dt: float) -> void:
	for m in auto.works:
		if m.net < 0 and float(m.def.supply) > 0.0: m.gives = 0.0; m.running = false
	for n in nets:
		var need := 0.0
		for m in n.loads: need += float(m.def.draw) * (1.0 if m.want else 0.05)
		for f in n.feeds: need += f.kw
		var free := 0.0
		for m in n.free:
			m.gives = can_give(m); free += m.gives
		var fired := 0.0
		for m in n.fired:
			m.gives = can_give(m); fired += m.gives
		n.demand = need; n.supply = free + fired
		var gap: float = maxf(0.0, need - free)
		var spare: float = maxf(0.0, n.supply - need)
		n.charge = 0.0; n.flow = 0.0
		for b in n.bats: n.charge += b.fuel
		var take := 0.0
		if n.bats.size() > 0:
			if n.supply < need: n.flow = -minf(minf(need - n.supply, BAT_RATE * n.bats.size()), n.charge / maxf(dt, 0.1))
			elif n.charge < n.cap: take = minf(minf(spare, BAT_RATE * n.bats.size()), (n.cap - n.charge) / maxf(dt, 0.1)); n.flow = take
			for b in n.bats:
				b.gives = maxf(0.0, -n.flow / n.bats.size()); b.running = absf(n.flow) > 0.05
				b.fuel = clampf(b.fuel + (n.flow * dt / n.bats.size()), 0.0, float(b.def.cap))
		var got: float = n.supply - minf(0.0, n.flow)
		n.sat = 1.0 if need <= 0.001 and got > 0.0 else clampf(got / maxf(need, 0.001), 0.0, 1.0)
		if got <= 0.001: n.sat = 0.0
		# what is burned is what is asked for, and a little to keep turning over
		var from_fire: float = minf(fired, gap + maxf(0.0, take - maxf(0.0, free - need)))
		for m in n.fired:
			var can: float = m.gives
			m.gives = from_fire * can / fired if fired > 0.0 else 0.0
			m.running = can > 0.0
			m.work = m.gives / float(m.def.supply)
			if dt > 0.0 and can > 0.0:
				if m.fuel <= 0.0 and not auto.refuel(m): m.running = false; m.gives = 0.0; continue
				m.fuel = maxf(0.0, m.fuel - dt * maxf(m.gives, 0.1 * float(m.def.supply)))
		for m in n.free:
			m.running = m.gives > 0.05; m.work = m.gives / float(m.def.supply)
			var used: float = minf(free, need + take)
			if free > 0.0: m.gives *= used / free

# ------------------------------------------------------------------ the wires
func _draw() -> void:
	var fed := 0
	for id in feeds:
		if feeds[id].src != null: fed += 1
	if wires.is_empty() and fed == 0:
		_mesh.mesh = null; return
	var v := PackedVector3Array(); var nrm := PackedVector3Array(); var uv := PackedVector2Array(); var uv2 := PackedVector2Array(); var ix := PackedInt32Array()
	var alive := {}
	for w in wires:
		var a = w[0]; var b = w[1]
		var key := "%d-%d" % [a.id, b.id]
		if not _born.has(key): _born[key] = _now + (0.0 if auto.game.state == "play" else -100.0)
		alive[key] = true
		var born := float(_born[key])
		if b.type == "pole":
			# two lines between the arms, paired so that they do not cross
			var pa := _arms(a); var pb := _arms(b)
			if pa[0].distance_to(pb[0]) + pa[1].distance_to(pb[1]) > pa[0].distance_to(pb[1]) + pa[1].distance_to(pb[0]): pb = [pb[1], pb[0]]
			_line(v, nrm, uv, uv2, ix, pa[0], pb[0], 0.045, born); _line(v, nrm, uv, uv2, ix, pa[1], pb[1], 0.052, born + 0.12)
		else:
			_line(v, nrm, uv, uv2, ix, hook(a) - Vector3(0, 0.45, 0), hook(b), 0.06, born)
	for id in feeds:
		var f: Dictionary = feeds[id]
		if f.src == null: continue
		var key := "f%d-%d" % [f.src.id, id]
		if not _born.has(key): _born[key] = _now + (0.0 if auto.game.state == "play" else -100.0)
		alive[key] = true
		_line(v, nrm, uv, uv2, ix, hook(f.src) - Vector3(0, 0.45 if f.src.type == "pole" else 0.0, 0), f.at, 0.055, float(_born[key]))
	for k in _born.keys():
		if not alive.has(k): _born.erase(k)
	var arr := []; arr.resize(Mesh.ARRAY_MAX)
	arr[Mesh.ARRAY_VERTEX] = v; arr[Mesh.ARRAY_NORMAL] = nrm; arr[Mesh.ARRAY_TEX_UV] = uv; arr[Mesh.ARRAY_TEX_UV2] = uv2; arr[Mesh.ARRAY_INDEX] = ix
	var am := ArrayMesh.new(); am.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arr)
	_mesh.mesh = am
	_mesh.custom_aabb = am.get_aabb().grow(2.0)

func _arms(m) -> Array:
	var h := hook(m); var q := D.turn(0.62, 0.0, m.rot)
	return [h + Vector3(q.x, 0, q.y), h - Vector3(q.x, 0, q.y)]

## a sagging line as a three-sided tube; NORMAL is the way out from its middle, UV = (along, sag in m), UV2 = (birth, radius)
func _line(v: PackedVector3Array, nrm: PackedVector3Array, uv: PackedVector2Array, uv2: PackedVector2Array, ix: PackedInt32Array, a: Vector3, b: Vector3, sag: float, born: float) -> void:
	var n := 12
	var drop := a.distance_to(b) * sag
	var d := (b - a); var side := Vector3(-d.z, 0, d.x)
	side = side.normalized() if side.length() > 0.05 else Vector3.RIGHT
	var up := side.cross(d.normalized()).normalized()
	if up.y < 0.0: up = -up
	var base := v.size()
	for i in n + 1:
		var t := float(i) / n
		var p := a.lerp(b, t) - Vector3(0, drop * 4.0 * t * (1.0 - t), 0)
		for k in 3:
			var g := TAU * k / 3.0 + 0.5
			v.append(p); nrm.append(side * cos(g) + up * sin(g)); uv.append(Vector2(t, drop)); uv2.append(Vector2(born, 0.011))
		if i < n:
			for k in 3:
				var q := base + i * 3; var k2 := (k + 1) % 3
				ix.append_array([q + k, q + k + 3, q + k2, q + k2, q + k + 3, q + k2 + 3])
