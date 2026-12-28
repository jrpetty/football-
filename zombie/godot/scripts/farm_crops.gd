extends RefCounted
## The plants of the farm plots, modelled in code: eight crops, four stages each (sprouting, leafing, full, ripe),
## plus weeds and the raked soil. Everything sits in a plot 1.8 m across with y = 0 at the soil. Meshes are made the
## first time they are wanted and then shared. Material: shaders/crop.gdshader.
##
##   mesh("tomato", 3)   weeds()   soil()

static var _cache: Dictionary = {}

var _v := PackedVector3Array()
var _n := PackedVector3Array()
var _c := PackedColorArray()
var _u := PackedVector2Array()
var _w := PackedVector2Array()
var _i := PackedInt32Array()
var r := RandomNumberGenerator.new()

static func mesh(crop: String, stage: int) -> ArrayMesh:
	var key := "%s%d" % [crop, stage]
	if not _cache.has(key):
		var b = load("res://scripts/farm_crops.gd").new()
		b.r.seed = hash(crop) % 9999 + stage
		b.call("_" + crop, clampi(stage, 0, 3))
		_cache[key] = b._mesh()
	return _cache[key]

static func weeds() -> ArrayMesh:
	if not _cache.has("weeds"):
		var b = load("res://scripts/farm_crops.gd").new(); b.r.seed = 5; b._weeds(); _cache["weeds"] = b._mesh()
	return _cache["weeds"]

## raked into rows, higher in the middle of each
static func soil() -> ArrayMesh:
	if _cache.has("soil"): return _cache["soil"]
	var b = load("res://scripts/farm_crops.gd").new(); b.r.seed = 8
	var n := 36
	var h := func(x: float, z: float) -> float:
		var edge := minf(1.0, (0.92 - maxf(absf(x), absf(z))) * 9.0)
		return (0.045 * (0.5 + 0.5 * cos(x * TAU / 0.45)) + 0.012 * sin(x * 23.0 + z * 31.0) + 0.010 * sin(z * 47.0 - x * 13.0)) * edge - 0.012
	for jj in n + 1:
		for i in n + 1:
			var x := lerpf(-0.92, 0.92, i / float(n)); var z := lerpf(-0.92, 0.92, jj / float(n)); var e := 0.02
			b._v.append(Vector3(x, h.call(x, z), z)); b._n.append(Vector3(h.call(x - e, z) - h.call(x + e, z), 2.0 * e, h.call(x, z - e) - h.call(x, z + e)).normalized())
			b._c.append(Color.WHITE); b._u.append(Vector2(x, z)); b._w.append(Vector2.ZERO)
	for jj in n:
		for i in n:
			var a: int = jj * (n + 1) + i
			b._i.append_array([a, a + 1, a + n + 1, a + 1, a + n + 2, a + n + 1])
	_cache["soil"] = b._mesh(); return _cache["soil"]

func _mesh() -> ArrayMesh:
	var a := []; a.resize(Mesh.ARRAY_MAX)
	a[Mesh.ARRAY_VERTEX] = _v; a[Mesh.ARRAY_NORMAL] = _n; a[Mesh.ARRAY_COLOR] = _c; a[Mesh.ARRAY_TEX_UV] = _u; a[Mesh.ARRAY_TEX_UV2] = _w; a[Mesh.ARRAY_INDEX] = _i
	var m := ArrayMesh.new()
	if not _v.is_empty(): m.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, a)
	return m

# ------------------------------------------------------------------ the parts plants are made of
func _pt(p: Vector3, n: Vector3, c: Color, u: Vector2, shine := 0.15, thin := 1.0, sway := -1.0) -> int:
	_v.append(p); _n.append(n.normalized()); _u.append(u); _w.append(Vector2(shine, thin))
	c.a = clampf(p.y * 1.4 if sway < 0.0 else sway, 0.0, 1.0); _c.append(c)
	return _v.size() - 1

func j(x: float) -> float: return r.randf_range(-x, x)
func tone(c: Color, k := 0.08) -> Color:
	var f := 1.0 + j(k); return Color(c.r * f * (1.0 + j(k * 0.5)), c.g * f, c.b * f)

## a blade: starts at p going along d (rising) and bends over by `bend` radians, folded by `fold` along its rib
func leaf(p: Vector3, d: Vector3, length: float, width: float, bend: float, c: Color, tip := Color(-1, 0, 0), fold := 0.3, seg := 4, shape := 0.0, wave := 0.0, shine := 0.15) -> Vector3:
	if tip.r < 0.0: tip = c
	d = d.normalized()
	var side := d.cross(Vector3.UP)
	side = Vector3.RIGHT if side.length() < 0.01 else side.normalized()
	var at := p; var prev := -1
	for k in seg + 1:
		var t := k / float(seg); var dir := d.rotated(side, -bend * t)
		if k > 0: at += dir * (length / seg)
		var up := side.cross(dir).normalized()
		# shape 0: lance, 1: broad oval, 2: strap that narrows only at the end
		var w := width * 0.5 * (sin(PI * clampf(pow(t, 0.75) * 0.94 + 0.06, 0.0, 1.0)) if shape < 0.5 else (pow(sin(PI * clampf(t * 0.93 + 0.05, 0.0, 1.0)), 0.6) if shape < 1.5 else (minf(1.0, 0.45 + t * 3.0) * (1.0 - pow(t, 4.0)))))
		w = maxf(w, 0.0008); var cc := c.lerp(tip, t); var lift := up * w * fold; var wv := up * w * wave * sin(t * 14.0 + p.x * 30.0)
		var a := _pt(at - side * w + lift + wv, up - side * -fold, cc * 0.96, Vector2(-1, t), shine)
		_pt(at, up, cc, Vector2(0, t), shine); _pt(at + side * w + lift - wv, up - side * fold, cc * 0.96, Vector2(1, t), shine)
		if prev >= 0:
			for s in 2: _i.append_array([prev + s, prev + s + 1, a + s, prev + s + 1, a + s + 1, a + s])
		prev = a
	return at

func stem(a: Vector3, b: Vector3, ra: float, rb: float, c: Color, c2 := Color(-1, 0, 0), seg := 5, bow := Vector3.ZERO, rings := 1) -> void:
	if c2.r < 0.0: c2 = c
	var prev := -1
	for k in rings + 1:
		var t := k / float(rings); var m := a.lerp(b, t) + bow * sin(PI * t); var d := (b - a).normalized()
		var x := d.cross(Vector3.FORWARD if absf(d.z) < 0.9 else Vector3.UP).normalized(); var y := d.cross(x); var first := _v.size()
		for q in seg:
			var w := q / float(seg) * TAU; var n := x * cos(w) + y * sin(w); _pt(m + n * lerpf(ra, rb, t), n, c.lerp(c2, t), Vector2(1, t), 0.1, 0.15)
		if prev >= 0:
			for q in seg: _i.append_array([prev + q, first + q, prev + (q + 1) % seg, prev + (q + 1) % seg, first + q, first + (q + 1) % seg])
		prev = first

func ball(p: Vector3, s: Vector3, c: Color, top := Color(-1, 0, 0), seg := 8, rings := 5, shine := 0.7, ribs := 0, turn := Basis.IDENTITY, thin := 0.0) -> void:
	if top.r < 0.0: top = c
	var first := _v.size()
	for a in rings + 1:
		var f := PI * a / rings
		for q in seg + 1:
			var w := TAU * q / seg; var n := Vector3(sin(f) * cos(w), cos(f), sin(f) * sin(w)); var k := 1.0; var cc := c.lerp(top, pow(clampf(n.y, 0, 1), 2.0))
			if ribs > 0:
				var g := absf(sin(w * ribs * 0.5)); k = 0.86 + 0.14 * sqrt(g); k *= 1.0 - 0.18 * pow(absf(n.y), 6.0); cc = cc * (0.78 + 0.24 * g)
			_pt(p + turn * (n * s * k), turn * (n / s), cc, Vector2(1, a / float(rings)), shine, thin, clampf(p.y * 0.5, 0, 0.6))
	for a in rings:
		for q in seg:
			var o := first + a * (seg + 1) + q
			_i.append_array([o, o + 1, o + seg + 1, o + 1, o + seg + 2, o + seg + 1])

## a leaf made of leaflets either side of a stalk (tomato, potato, carrot tops)
func frond(p: Vector3, d: Vector3, length: float, width: float, bend: float, c: Color, pairs: int, leafw: float, tip := Color(-1, 0, 0)) -> void:
	d = d.normalized(); var side := d.cross(Vector3.UP).normalized(); var at := p; var was := p
	for k in pairs + 1:
		var t := (k + 1) / float(pairs + 1); var dir := d.rotated(side, -bend * t); at += dir * (length / (pairs + 1))
		stem(was, at, 0.0035 * (1.2 - t), 0.0035 * (1.0 - t * 0.7), c * 0.85, Color(-1, 0, 0), 3); was = at
		var ll := width * 0.5 * (0.6 + 0.6 * sin(PI * clampf(t * 0.8 + 0.1, 0, 1)))
		if k == pairs: leaf(at, dir, ll * 1.2, leafw * 1.2, 0.5, tone(c), tip, 0.25, 3, 1.0)
		else:
			for s in [-1.0, 1.0]: leaf(at, (dir * 0.55 + side * s + Vector3.UP * 0.12), ll, leafw, 0.6, tone(c), tip, 0.25, 2, 1.0)

func rows(nx: int, nz: int, wx: float, wz: float, jit := 0.03) -> Array:
	var out: Array = []
	for a in nx:
		for b in nz: out.append(Vector3(lerpf(-wx, wx, a / float(maxi(1, nx - 1))) + j(jit), 0.02, lerpf(-wz, wz, b / float(maxi(1, nz - 1))) + j(jit)))
	return out

## two seed leaves and the first true ones: everything starts like this, each in its own green
func sprout(p: Vector3, c: Color, h: float, w: float, grass := false) -> void:
	var y := j(PI)
	if grass:
		for k in 3: leaf(p, Vector3(cos(y + k * 2.1) * 0.35, 1, sin(y + k * 2.1) * 0.35), h * r.randf_range(0.8, 1.3), w * 0.5, 0.6, tone(c), Color(-1, 0, 0), 0.4, 3, 2.0)
		return
	var top := p + Vector3(j(0.01), h * 0.55, j(0.01)); stem(p, top, 0.004, 0.003, c.lerp(Color(0.75, 0.6, 0.5), 0.35), c, 4)
	for k in 2: leaf(top, Vector3(cos(y + k * PI), 0.45, sin(y + k * PI)), h * 0.75, w, 0.5, tone(c), Color(-1, 0, 0), 0.15, 3, 1.0)
	for k in 2: leaf(top, Vector3(cos(y + 1.57 + k * PI), 1.3, sin(y + 1.57 + k * PI)), h * 0.5, w * 0.6, 0.5, tone(c * 1.1), Color(-1, 0, 0), 0.3, 3, 0.0)

# ------------------------------------------------------------------ the eight
const G_CARROT := Color(0.33, 0.56, 0.20)
func _carrot(s: int) -> void:
	for p: Vector3 in rows(4, 6, 0.68, 0.76):
		if s == 0: sprout(p, G_CARROT, 0.07, 0.016); continue
		var h: float = [0, 0.17, 0.30, 0.36][s] * r.randf_range(0.85, 1.12); var n: int = [0, 4, 6, 7][s]
		for k in n:
			var a := k * 2.4 + j(0.3); var lean := r.randf_range(0.25, 0.75)
			frond(p + Vector3(cos(a), 0, sin(a)) * 0.006, Vector3(cos(a) * lean, 1, sin(a) * lean), h * r.randf_range(0.8, 1.1), h * 0.42, 0.7, tone(G_CARROT), 4 if s > 1 else 3, 0.016 + 0.006 * s, tone(G_CARROT * 1.15))
		if s == 3:
			ball(p + Vector3(0, 0.004, 0), Vector3(0.026, 0.030, 0.026), Color(0.88, 0.42, 0.10), Color(0.70, 0.42, 0.14), 9, 5, 0.35)

const G_POTATO := Color(0.23, 0.42, 0.17)
func _potato(s: int) -> void:
	for p: Vector3 in rows(3, 4, 0.60, 0.68):
		if s == 0: sprout(p, Color(0.30, 0.46, 0.22), 0.09, 0.040); continue
		var h: float = [0, 0.18, 0.36, 0.38][s] * r.randf_range(0.88, 1.1); var old := s == 3
		for k in [0, 6, 11, 11][s]:
			var a: float = k * 2.4 + j(0.4); var lean := r.randf_range(0.15, 1.1); var c := tone(G_POTATO, 0.12)
			if old and r.randf() < 0.45: c = c.lerp(Color(0.66, 0.60, 0.20), r.randf_range(0.3, 0.9))
			var root := p + Vector3(cos(a), 0, sin(a)) * 0.03; var d := Vector3(cos(a) * lean, 1, sin(a) * lean).normalized()
			stem(root, root + d * h * 0.5, 0.007, 0.005, G_POTATO * 0.9, Color(-1, 0, 0), 4)
			frond(root + d * h * 0.45, d + Vector3(cos(a), 0, sin(a)) * 0.5, h * 0.75, h * 0.62, 0.8, c, 2, 0.055 if s > 1 else 0.035)
		if s == 2:
			for k in 5:
				var f: Vector3 = p + Vector3(j(0.10), h * r.randf_range(0.95, 1.15), j(0.10))
				stem(f - Vector3(0, 0.08, 0), f, 0.003, 0.002, G_POTATO, Color(-1, 0, 0), 3)
				for q in 5: leaf(f, Vector3(cos(q * TAU / 5), 0.35, sin(q * TAU / 5)), 0.022, 0.017, 0.2, Color(0.86, 0.82, 0.92), Color(0.93, 0.91, 0.96), 0.1, 2, 1.0)
				ball(f + Vector3(0, 0.006, 0), Vector3(0.005, 0.009, 0.005), Color(0.92, 0.72, 0.15), Color(-1, 0, 0), 5, 3, 0.2)
		if old:
			for k in 4:
				var a2 := j(PI); ball(p + Vector3(cos(a2) * r.randf_range(0.07, 0.15), 0.014, sin(a2) * r.randf_range(0.07, 0.15)), Vector3(0.034, 0.026, 0.045) * r.randf_range(0.75, 1.15), Color(0.62, 0.46, 0.27), Color(0.70, 0.54, 0.34), 8, 5, 0.12, 0, Basis(Vector3.UP, j(PI)))

const G_CORN := Color(0.27, 0.48, 0.16)
func _corn(s: int) -> void:
	for p: Vector3 in rows(3, 4, 0.60, 0.70):
		if s == 0: sprout(p, Color(0.38, 0.60, 0.22), 0.11, 0.026, true); continue
		var h: float = [0, 0.55, 1.35, 1.75][s] * r.randf_range(0.92, 1.08); var ripe := s == 3; var top: Vector3 = p + Vector3(j(0.03), h, j(0.03)); var a0 := j(PI)
		var cs := G_CORN.lerp(Color(0.60, 0.56, 0.26), 0.45 if ripe else 0.12)
		stem(p, top, 0.017 if s > 1 else 0.011, 0.008, cs, Color(-1, 0, 0), 6, Vector3(j(0.02), 0, j(0.02)), 3)
		var n: int = [0, 6, 9, 10][s]
		for k in n:
			var t := 0.10 + 0.82 * k / float(n); var a := a0 + (k % 2) * PI + j(0.35); var c := tone(G_CORN)
			if ripe and k < 3: c = Color(0.62, 0.52, 0.28)
			elif ripe: c = c.lerp(Color(0.60, 0.58, 0.24), r.randf_range(0.1, 0.4))
			leaf(p.lerp(top, t), Vector3(cos(a) * 0.62, 1, sin(a) * 0.62), h * (0.46 if s > 1 else 0.62) * (1.0 - absf(t - 0.5) * 0.5), 0.030 + 0.022 * s, 2.0 + j(0.25), c, c.lerp(Color(0.66, 0.60, 0.26), 0.35), 0.35, 7, 2.0, 0.25)
		if s >= 2:
			for k in 7:                    # the tassel
				var a2 := k * 2.4; leaf(top, Vector3(cos(a2) * 0.35, 1, sin(a2) * 0.35), 0.20 * r.randf_range(0.7, 1.1), 0.011, 0.6, Color(0.78, 0.66, 0.36), Color(0.70, 0.52, 0.28), 0.6, 3, 2.0)
			for k in (2 if ripe else 1):
				var a3 := a0 + k * PI + 0.5; var o := p.lerp(top, 0.42 + k * 0.10); var d := Vector3(cos(a3) * 0.55, 1, sin(a3) * 0.55).normalized(); var L := 0.21 if ripe else 0.13
				var tb := Basis(Quaternion(Vector3.UP, d)); var ec := Vector3(0.024, L * 0.5, 0.024) if ripe else Vector3(0.016, L * 0.5, 0.016)
				if ripe: ball(o + d * L * 0.62, ec, Color(0.93, 0.74, 0.20), Color(0.95, 0.80, 0.32), 9, 7, 0.45, 9, tb)
				for q in 4:                # husks, peeling back once ripe
					var b := q * PI / 2 + a3; leaf(o, d * 1.6 + Vector3(cos(b), 0, sin(b)) * (0.55 if ripe else 0.16), L * (0.82 if ripe else 1.1), 0.052, 0.5 if ripe else -0.25, Color(0.52, 0.62, 0.28), Color(0.70, 0.68, 0.36), -0.45, 4, 1.0)
				for q in 5: leaf(o + d * L * 1.02, d + Vector3(j(0.7), 0, j(0.7)), 0.07, 0.005, 2.2, Color(0.56, 0.30, 0.14), Color(0.36, 0.18, 0.09), 0.2, 3, 2.0)

func _wheat(s: int) -> void:
	var green := Color(0.36, 0.58, 0.22); var gold := Color(0.74, 0.62, 0.36); var c0 := green if s < 3 else gold
	for p: Vector3 in rows(9, 11, 0.82, 0.84, 0.045):
		if s == 0: sprout(p, Color(0.42, 0.66, 0.26), 0.075, 0.014, true); continue
		for q in (2 if s > 1 else 1):
			var h: float = [0, 0.26, 0.66, 0.78][s] * r.randf_range(0.86, 1.12); var o: Vector3 = p + Vector3(j(0.02), 0, j(0.02)); var lean := Vector3(j(0.16), 1, j(0.16)).normalized(); var top := o + lean * h
			var a := j(PI)
			if s == 1:
				for k in 4: leaf(o, Vector3(cos(a + k * 1.7) * 0.4, 1, sin(a + k * 1.7) * 0.4), h * r.randf_range(0.8, 1.2), 0.013, 0.8, tone(green), Color(-1, 0, 0), 0.4, 3, 2.0)
				continue
			stem(o, top, 0.0042, 0.0030, tone(c0), Color(-1, 0, 0), 3)
			for k in 2: leaf(o + lean * h * (0.25 + 0.3 * k), Vector3(cos(a + k * PI) * 0.8, 1, sin(a + k * PI) * 0.8), h * 0.38, 0.012, 1.9, tone(c0 * (0.9 if s == 3 else 1.0)), Color(-1, 0, 0), 0.4, 3, 2.0)
			# the ear, hanging a little when it is heavy, with its beard
			var ed := (lean + Vector3(cos(a), 0, sin(a)) * (0.55 if s == 3 else 0.12)).normalized(); var ec := gold * 1.06 if s == 3 else Color(0.52, 0.66, 0.30)
			ball(top + ed * 0.045, Vector3(0.011, 0.052, 0.011) if s == 3 else Vector3(0.008, 0.045, 0.008), tone(ec), Color(-1, 0, 0), 5, 5, 0.12, 0, Basis(Quaternion(Vector3.UP, ed)), 0.5)
			for k in 4: leaf(top + ed * (0.03 + 0.017 * k), ed * 1.5 + Vector3(cos(a + k * 1.6), 0, sin(a + k * 1.6)) * 0.55, 0.085, 0.0035, 0.1, ec, ec * 1.08, 0.0, 1, 2.0)

const G_TOMATO := Color(0.24, 0.43, 0.17)
func _tomato(s: int) -> void:
	for p: Vector3 in rows(2, 3, 0.44, 0.62):
		if s == 0: sprout(p, G_TOMATO * 1.2, 0.10, 0.026); continue
		var wood := Color(0.52, 0.38, 0.24)
		stem(p + Vector3(0.05, -0.05, 0), p + Vector3(0.05, 1.12, 0.0), 0.011, 0.010, wood, wood * 1.1, 6)
		for q in range(_w.size() - 12, _w.size()): _w[q] = Vector2(0.1, -1.0)          # a stake stands, whatever becomes of the plant
		var h: float = [0, 0.34, 0.88, 1.0][s] * r.randf_range(0.92, 1.06)
		stem(p, p + Vector3(0.03, h, 0), 0.010, 0.006, G_TOMATO, Color(-1, 0, 0), 5, Vector3(0.02, 0, 0.02), 3)
		for y in ([0.32] if s == 1 else [0.3, 0.62, 0.92]):      # tied to the stake
			stem(p + Vector3(0.005, y * minf(h, 1.05), 0.014), p + Vector3(0.066, y * minf(h, 1.05), 0.014), 0.003, 0.003, Color(0.75, 0.66, 0.48), Color(-1, 0, 0), 4)
		var n: int = [0, 7, 17, 18][s]
		for k in n:
			var t := 0.12 + 0.88 * k / float(n); var a := k * 2.4 + j(0.3); var L := (0.30 if s > 1 else 0.19) * (1.12 - 0.45 * t)
			frond(p + Vector3(0.03 * t, h * t, 0), Vector3(cos(a), 0.55, sin(a)), L, L * 0.72, 1.1, tone(G_TOMATO, 0.12), 2, 0.055 if s > 1 else 0.034)
		if s == 2:
			for k in 8:
				var f: Vector3 = p + Vector3(cos(k * 2.4) * 0.13, h * r.randf_range(0.3, 0.92), sin(k * 2.4) * 0.13)
				for q in 5: leaf(f, Vector3(cos(q * TAU / 5), 0.2, sin(q * TAU / 5)), 0.020, 0.010, 0.5, Color(0.93, 0.78, 0.18), Color(-1, 0, 0), 0.1, 2, 0.0)
			for k in 4: ball(p + Vector3(cos(k * 1.9) * 0.12, h * r.randf_range(0.25, 0.6), sin(k * 1.9) * 0.12), Vector3.ONE * r.randf_range(0.016, 0.024), Color(0.46, 0.60, 0.24), Color(0.36, 0.52, 0.20), 8, 5, 0.6)
		if s == 3:
			for k in 12:
				var a2 := k * 2.4 + j(0.4); var q: Vector3 = p + Vector3(cos(a2) * r.randf_range(0.12, 0.19), h * (0.18 + 0.68 * k / 12.0), sin(a2) * r.randf_range(0.12, 0.19)); var R := r.randf_range(0.030, 0.041)
				var red := Color(0.80, 0.13, 0.07) if r.randf() < 0.8 else Color(0.86, 0.42, 0.10)
				ball(q, Vector3(R, R * 0.86, R), red, red * 0.92, 10, 7, 0.95, 5)
				for w in 5: leaf(q + Vector3(0, R * 0.80, 0), Vector3(cos(w * TAU / 5), 0.25, sin(w * TAU / 5)), R * 0.8, 0.008, 0.9, G_TOMATO, Color(-1, 0, 0), 0.1, 2, 0.0)
				stem(q + Vector3(0, R * 0.8, 0), q + Vector3(-cos(a2) * 0.05, R + 0.05, -sin(a2) * 0.05), 0.003, 0.003, G_TOMATO, Color(-1, 0, 0), 3)

func _cabbage(s: int) -> void:
	var blue := Color(0.36, 0.53, 0.38); var pale := Color(0.66, 0.77, 0.46)
	for p: Vector3 in rows(3, 3, 0.56, 0.56):
		if s == 0: sprout(p, blue * 1.1, 0.075, 0.040); continue
		var R: float = [0, 0.13, 0.23, 0.27][s] * r.randf_range(0.93, 1.07); var n: int = [0, 8, 14, 15][s]; var a0 := j(PI)
		for k in n:                        # outer leaves lie open, inner ones stand and cup
			var t := k / float(n); var a := a0 + k * 2.4; var up := lerpf(0.25, 1.9, t); var L := R * lerpf(1.0, 0.72, t); var c := tone(blue.lerp(pale, t * 0.55))
			leaf(p + Vector3(cos(a), 0, sin(a)) * 0.015, Vector3(cos(a), up, sin(a)), L, L * 0.95, lerpf(0.55, -0.85, t), c, c * 1.08, lerpf(0.22, 0.42, t), 5, 1.0, 0.12, 0.35)
		if s >= 2:
			var H := R * (0.36 if s == 2 else 0.50); var m := p + Vector3(0, H * 0.85, 0)
			ball(m, Vector3(H, H * 0.92, H) * 0.93, pale * 0.80, pale * 0.95, 12, 8, 0.3, 0, Basis.IDENTITY, 0.25)
			for k in 7:                    # and the last few wrap the head, one over the other
				_wrap(m, H * (0.99 + 0.012 * k), a0 + k * 2.4, tone(pale.lerp(blue, 0.45 - 0.05 * k), 0.06), 0.35 + 0.12 * (k % 3))

## a leaf lying round a cabbage head, from its foot over the top; its edge stands off a little
func _wrap(m: Vector3, R: float, a: float, c: Color, over: float) -> void:
	var first := _v.size(); var nu := 6; var nv := 6
	for v in nv + 1:
		for u in nu + 1:
			var x := lerpf(-1.0, 1.0, u / float(nu)); var y := v / float(nv); var lat := lerpf(-1.2, 0.75 + over, y); var w := 1.15 * sqrt(maxf(0.0, 1.0 - pow(absf(y * 2.0 - 0.75) * 0.8, 2.0))) * x
			var ax := a + w / maxf(0.35, cos(clampf(lat, -1.2, 1.2))) * 0.8; var n := Vector3(cos(ax) * cos(lat), sin(lat), sin(ax) * cos(lat))
			var off := 1.0 + 0.16 * pow(absf(x), 4.0) + 0.14 * pow(y, 6.0) + 0.012 * sin(x * 9.0 + y * 11.0)
			_pt(m + n * R * off * Vector3(1, 0.94, 1), n, c * (0.92 + 0.16 * absf(x)), Vector2(x, y), 0.3, 1.0, 0.1)
	for v in nv:
		for u in nu:
			var o := first + v * (nu + 1) + u
			_i.append_array([o, o + nu + 1, o + 1, o + 1, o + nu + 1, o + nu + 2])

const G_PUMPKIN := Color(0.25, 0.42, 0.17)
func _pumpkin(s: int) -> void:
	if s == 0:
		for p: Vector3 in rows(2, 2, 0.45, 0.45): sprout(p, G_PUMPKIN * 1.25, 0.12, 0.055)
		return
	var spots := [Vector3(-0.42, 0, -0.36), Vector3(0.38, 0, -0.02), Vector3(-0.24, 0, 0.48)]
	for k in 3:                            # vines run out from three hills across the whole bed
		var o := Vector3(lerpf(-0.5, 0.5, k / 2.0), 0.02, -0.55 + 0.45 * k); var a := k * 2.1 + 0.6; var at := o
		for q in [0, 5, 11, 11][s]:
			a += j(0.55); var nx := at + Vector3(cos(a), 0, sin(a)) * 0.13
			if absf(nx.x) > 0.80 or absf(nx.z) > 0.80: a += PI * 0.7; nx = at + Vector3(cos(a), 0, sin(a)) * 0.13
			stem(at, nx, 0.010, 0.009, G_PUMPKIN, Color(-1, 0, 0), 5, Vector3(0, 0.025, 0)); at = nx
			for w in (1 if s == 1 else 2):
				var b := a + (1.4 if (q + w) % 2 else -1.4) + j(0.4); var h := r.randf_range(0.12, 0.27) * (0.7 if s == 1 else 1.0); var t := at + Vector3(cos(b) * 0.06, h, sin(b) * 0.06); var L := r.randf_range(0.15, 0.24) * (0.7 if s == 1 else 1.0)
				stem(at, t, 0.006, 0.005, G_PUMPKIN * 1.1, Color(-1, 0, 0), 4)
				var c := tone(G_PUMPKIN, 0.13)
				if s == 3 and r.randf() < 0.3: c = c.lerp(Color(0.62, 0.55, 0.22), 0.6)
				for e in 5: leaf(t, Vector3(cos(b + (e - 2) * 0.62), 0.28, sin(b + (e - 2) * 0.62)), L * (1.0 - absf(e - 2) * 0.14), L * 0.62, 0.75, c, c * 0.95, 0.18, 4, 1.0)
	if s == 2:
		for k in 5:
			var f := Vector3(j(0.6), r.randf_range(0.14, 0.24), j(0.6))
			for q in 5: leaf(f, Vector3(cos(q * TAU / 5) * 0.8, 1, sin(q * TAU / 5) * 0.8), 0.075, 0.042, 0.9, Color(0.93, 0.62, 0.12), Color(0.96, 0.74, 0.22), 0.25, 3, 1.0)
	if s >= 2:
		for k in 3:
			var R: float = (0.085 if s == 2 else 0.20) * (1.0 - 0.09 * k); var o2: Vector3 = spots[k] + Vector3(0, R * 0.72, 0); var c := Color(0.44, 0.54, 0.22) if s == 2 else Color(0.84, 0.50, 0.17)
			ball(o2, Vector3(R, R * 0.80, R), c, c * 0.86, 40 if s == 3 else 20, 10, 0.42, 10, Basis(Vector3.UP, k) * Basis(Vector3.RIGHT, 0.10 * k))
			stem(o2 + Vector3(0, R * 0.62, 0), o2 + Vector3(0.025, R * 0.80 + 0.055, 0.01), 0.018, 0.012, Color(0.42, 0.46, 0.22), Color(0.52, 0.48, 0.28), 6)

const G_HEMP := Color(0.25, 0.45, 0.20)
func _hemp(s: int) -> void:
	for p: Vector3 in rows(3, 4, 0.58, 0.68):
		if s == 0: sprout(p, G_HEMP * 1.2, 0.10, 0.022); continue
		var h: float = [0, 0.42, 1.05, 1.42][s] * r.randf_range(0.90, 1.10); var top: Vector3 = p + Vector3(j(0.03), h, j(0.03))
		stem(p, top, 0.011, 0.005, Color(0.38, 0.50, 0.26), G_HEMP, 5, Vector3.ZERO, 2)
		var n: int = [0, 5, 9, 11][s]
		for k in n:                        # pairs of hand-shaped leaves, seven fingers each
			var t := 0.14 + 0.82 * k / float(n); var L := (0.20 if s > 1 else 0.14) * (1.15 - 0.55 * t)
			for w in 2:
				var a := k * 1.57 + w * PI + j(0.2); var o := p.lerp(top, t); var d := Vector3(cos(a), 0.55, sin(a)).normalized(); var e := o + d * L * 0.55; var c := tone(G_HEMP, 0.1); stem(o, e, 0.0035, 0.0025, G_HEMP * 1.1, Color(-1, 0, 0), 3)
				for q in (5 if s == 1 else 7):
					var m := (q - (2 if s == 1 else 3)) * 0.42; var f := Vector3(cos(a + m), 0.10, sin(a + m)); leaf(e, f, L * (1.0 - absf(m) * 0.42), L * 0.18, 0.75, c, c * 1.1, 0.35, 2, 0.0)
		if s >= 2:                         # flower heads, heavy with seed when ripe
			for k in (5 if s == 2 else 9):
				var q2 := top - Vector3(0, k * 0.035, 0) + Vector3(cos(k * 2.4), 0, sin(k * 2.4)) * 0.012 * k; var bud := Color(0.40, 0.52, 0.26) if s == 2 else Color(0.46, 0.45, 0.24)
				ball(q2, Vector3(0.013, 0.022, 0.013) * (1.0 if s == 2 else 1.25), tone(bud), bud * 1.1, 6, 4, 0.1, 0, Basis.IDENTITY, 0.4)
				for w in 5: leaf(q2, Vector3(cos(k + w * 1.26), 0.9, sin(k + w * 1.26)), 0.075, 0.012, 0.4, G_HEMP * 1.1, Color(-1, 0, 0), 0.3, 2, 0.0)

func _weeds() -> void:
	for k in 46:
		var p := Vector3(j(0.84), 0.0, j(0.84)); var c := tone(Color(0.34, 0.47, 0.18), 0.18); var a0 := j(PI)
		if k % 5 == 0:                     # dandelions
			for q in 9: leaf(p, Vector3(cos(q * 0.7 + a0), 0.32, sin(q * 0.7 + a0)), 0.11 + j(0.02), 0.026, 0.6, c, Color(-1, 0, 0), 0.25, 4, 0.0, 0.5)
			var f := p + Vector3(j(0.03), 0.13 + j(0.03), j(0.03)); stem(p, f, 0.003, 0.003, c * 1.2, Color(-1, 0, 0), 4)
			for q in 9: leaf(f, Vector3(cos(q * 0.7), 0.35, sin(q * 0.7)), 0.018, 0.006, 0.3, Color(0.94, 0.78, 0.12), Color(-1, 0, 0), 0.0, 1, 2.0)
		else:
			for q in 6: leaf(p + Vector3(j(0.012), 0, j(0.012)), Vector3(cos(q * 1.05 + a0) * 0.55, 1, sin(q * 1.05 + a0) * 0.55), r.randf_range(0.10, 0.24), 0.009, 1.3, c, c.lerp(Color(0.62, 0.58, 0.30), 0.4), 0.4, 3, 2.0)
