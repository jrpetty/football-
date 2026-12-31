extends Node3D
## What grows: the trees and bushes of data/veg.bin, drawn at three levels of detail (a full tree near by, a lighter
## one further off, and a picture of it out to the hills) with a hand-over that dithers instead of popping.
##
## The near two levels are lists that follow the camera: only the plants in view and in range are handed to the
## graphics card, so a level is one draw call per kind of tree however many there are. Shadows are cast by separate,
## lighter meshes, laid out in map cells so that every shadow split only draws its own.

const NEAR := 42.0           # metres to which the full tree is drawn (times the vegetation distance setting)
const MID := 125.0           # and the lighter one; from there on the picture
const BUSH_NEAR := 26.0
const BUSH_END := 150.0
const FADE := 0.10           # share of a distance over which one level dissolves into the next
const CELL := 32.0
const LAYERS := 11           # kinds of tree in the picture atlas (variants 0..10 of veg.json)

## colour of each material: how its baked branches are tinted to the trees of this valley
const LOOK := {
	"fir": {"bark": "fir", "cards": "fir", "leaf": Vector3(0.62, 0.60, 0.42), "bark_tint": Vector3(1, 1, 1), "thru": Vector3(0.20, 0.26, 0.09), "tall": 22.0},
	"pine": {"bark": "pine", "cards": "pine", "leaf": Vector3(1.0, 1.0, 0.76), "bark_tint": Vector3(1, 1, 1), "thru": Vector3(0.22, 0.26, 0.08), "tall": 21.0},
	"leaf": {"bark": "leaf", "cards": "leaf", "leaf": Vector3(0.78, 0.66, 0.46), "bark_tint": Vector3(1, 1, 1), "thru": Vector3(0.42, 0.50, 0.12), "tall": 14.0},
	"under": {"bark": "dead", "cards": "under", "leaf": Vector3(0.62, 0.62, 0.55), "bark_tint": Vector3(1, 1, 1), "thru": Vector3(0.34, 0.42, 0.10), "tall": 5.0},
	"dead": {"bark": "dead", "cards": "fir", "leaf": Vector3(1, 1, 1), "bark_tint": Vector3(1, 1, 1), "thru": Vector3.ZERO, "tall": 34.0},
}

var world
var mats: Array[ShaderMaterial] = []      # everything that wants wind, wet and snow
var kinds: Array = []                     # one per variant that is drawn here
var _k := 1.0
var _last := Transform3D(Basis.IDENTITY, Vector3(0, 1e9, 0))
var _last_fov := 0.0
var _dirty := true
var _of: Dictionary = {}                  # vegetation index -> [kind, slot]
var _impostor: ShaderMaterial
var _imp_mm: MultiMesh
var _shadow_cells: Array = []             # [MultiMeshInstance3D, base range]

static func _tex(n: String) -> Texture:
	return load("res://assets/nature/" + n)

static func plant_material(kind: String, shader := "") -> ShaderMaterial:
	var l: Dictionary = LOOK[kind]
	var m := ShaderMaterial.new()
	m.shader = load("res://shaders/%s.gdshader" % (shader if shader != "" else ("foliage_leaf" if kind == "leaf" else "foliage")))
	m.set_shader_parameter("card_a", _tex(l.cards + "_a.webp")); m.set_shader_parameter("card_n", _tex(l.cards + "_n.webp"))
	m.set_shader_parameter("bark_a", _tex("bark_%s_a.webp" % l.bark)); m.set_shader_parameter("bark_n", _tex("bark_%s_n.webp" % l.bark))
	m.set_shader_parameter("leaf_tint", l.leaf); m.set_shader_parameter("bark_tint", l.bark_tint)
	m.set_shader_parameter("through", l.thru); m.set_shader_parameter("tall", l.tall)
	return m

## the meshes of trees.glb by name
static func meshes(file := "trees") -> Dictionary:
	var out := {}
	var scene: PackedScene = load("res://assets/nature/%s.glb" % file)
	if scene == null:
		return out
	var n := scene.instantiate()
	for c in n.find_children("*", "MeshInstance3D", true, false):
		out[String(c.name)] = c.mesh
	n.free()
	return out

static func _dressed(mesh: Mesh, mat: Material) -> Mesh:
	var m: Mesh = mesh.duplicate()
	for s: int in m.get_surface_count():
		m.surface_set_material(s, mat)
	return m

func build(w, trees: Dictionary) -> void:
	world = w
	process_priority = 1000          # after whatever moves the camera
	var lib := meshes()
	_rim_trees(trees)
	for v in trees:
		var mat: String = lib_mat(v)
		var tree: bool = v < LAYERS
		_add_kind(lib["v%d_l0" % v], lib["v%d_l1" % v], mat, trees[v], NEAR if tree else BUSH_NEAR, MID if tree else BUSH_END, tree)
	_build_impostors(trees)
	_shadow_far(lib, trees)
	_build_backdrop()
	set_distance(_k)

## the scanned surfaces of solids.glb
static func solid_material(kind: String) -> ShaderMaterial:
	var m := ShaderMaterial.new(); m.shader = load("res://shaders/solid.gdshader")
	m.set_shader_parameter("tex_a", _tex("solid_%s_a.webp" % kind)); m.set_shader_parameter("tex_n", _tex("solid_%s_n.webp" % kind))
	m.set_shader_parameter("mossy", {"rock": 0.72, "stone": 0.55, "stump": 0.75, "log": 0.70, "trunk": 0.62}.get(kind, 0.6))
	return m

## nobody can walk the last thirty metres before the edge of the map: the woods close in there
func _rim_trees(trees: Dictionary) -> void:
	var r := RandomNumberGenerator.new(); r.seed = 4711
	for i in 5200:
		var x := r.randf_range(-398, 398); var z := r.randf_range(-398, 398); var pick := r.randf(); var s := r.randf_range(0.6, 1.15); var a := r.randf() * TAU
		if maxf(absf(x), absf(z)) < 373.0: 
			# spend the throw on the rim instead
			if r.randf() < 0.5: x = signf(x) * r.randf_range(373, 398)
			else: z = signf(z) * r.randf_range(373, 398)
		if absf(z) < 11.0: continue                      # the highway
		var y := WorldData.height_at(x, z)
		if WorldData.slope_at(x, z) > 0.42 or y < 1.0: continue
		var v: int = [3, 4, 5, 1, 0, 3, 5, 4, 2, 7][int(pick * 10.0)]
		if not trees.has(v): trees[v] = []
		trees[v].append([Transform3D(Basis(Vector3.UP, a).scaled(Vector3.ONE * s), Vector3(x, y - 0.1, z)), -1])

## ranges beyond the map's edge, so that the valley lies among mountains and not on a plate
func _build_backdrop() -> void:
	var seg := 144; var rows := 16; var noise := FastNoiseLite.new(); noise.seed = 9; noise.frequency = 0.0022; noise.fractal_octaves = 5
	var pos := PackedVector3Array(); var idx := PackedInt32Array(); var at := func(j: int, i: int) -> Vector3:
		var a := float(i % seg) / seg * TAU; var d := Vector2(cos(a), sin(a)); var sq := 399.0 / maxf(absf(d.x), absf(d.y)); var t := float(j) / (rows - 1); var p := d * (sq + pow(t, 1.35) * 500.0)
		var e := d * (sq - 2.0); var edge := WorldData.height_at(e.x, e.y)
		var n := noise.get_noise_2d(p.x, p.y) * 0.5 + 0.5; var ridge := 1.0 - absf(noise.get_noise_2d(p.x * 1.7 + 900.0, p.y * 1.7)) * 1.6
		var up := smoothstep(0.0, 0.75, t); var h := lerpf(edge, 95.0 + n * 190.0 + maxf(0.0, ridge) * 150.0, up)
		return Vector3(p.x, h - (0.6 if j == 0 else 0.0), p.y)
	for j in rows:
		for i in seg + 1: pos.append(at.call(j, i))
	for j in rows - 1:
		for i in seg:
			var a := j * (seg + 1) + i; idx.append_array(PackedInt32Array([a, a + 1, a + seg + 1, a + 1, a + seg + 2, a + seg + 1]))
	var nor := PackedVector3Array(); nor.resize(pos.size())
	for k in range(0, idx.size(), 3):
		var n := (pos[idx[k + 1]] - pos[idx[k]]).cross(pos[idx[k + 2]] - pos[idx[k]]); if n.y < 0: n = -n
		for q in 3: nor[idx[k + q]] += n
	for j in rows: 
		var s := nor[j * (seg + 1)] + nor[j * (seg + 1) + seg]; nor[j * (seg + 1)] = s; nor[j * (seg + 1) + seg] = s
	for i in nor.size(): nor[i] = nor[i].normalized()
	var arr := []; arr.resize(Mesh.ARRAY_MAX); arr[Mesh.ARRAY_VERTEX] = pos; arr[Mesh.ARRAY_NORMAL] = nor; arr[Mesh.ARRAY_INDEX] = idx
	var mesh := ArrayMesh.new(); mesh.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arr)
	var m := ShaderMaterial.new(); m.shader = load("res://shaders/backdrop.gdshader"); mats.append(m); _backdrop = m; mesh.surface_set_material(0, m)
	var mi := MeshInstance3D.new(); mi.name = "Backdrop"; mi.mesh = mesh; mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; add_child(mi)
	if _impostor == null: return
	# and the trees that stand on them
	var r := RandomNumberGenerator.new(); r.seed = 815; var list: Array = []
	for i in 4200:
		var j := int(pow(r.randf(), 0.8) * (rows - 4)); var k := r.randi_range(0, seg - 1); var u := r.randf(); var v := r.randf(); var a := j * (seg + 1) + k
		var c0 := pos[a]; var c1 := pos[a + 1]; var c2 := pos[a + seg + 1]; var c3 := pos[a + seg + 2]
		var p := c0 + (c1 - c0) * u + (c2 - c0) * v if u + v < 1.0 else c3 + (c2 - c3) * (1.0 - u) + (c1 - c3) * (1.0 - v)          # on the triangle that is drawn
		if absf(p.z) < 14.0 and absf(p.x) < 440.0: continue
		list.append([Transform3D(Basis(Vector3.UP, r.randf() * TAU).scaled(Vector3.ONE * r.randf_range(0.8, 1.5)), p - Vector3.UP * 1.0), [3, 4, 5, 1, 0][r.randi_range(0, 4)]])
	var q := QuadMesh.new(); q.size = Vector2.ONE; var im: ShaderMaterial = _impostor.duplicate(); im.set_shader_parameter("lod_in", Vector2(-2, -1)); mats.append(im); q.material = im
	var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_custom_data = true; mm.mesh = q; mm.instance_count = list.size(); mm.custom_aabb = AABB(Vector3(-1500, -60, -1500), Vector3(3000, 700, 3000))
	for i in list.size(): mm.set_instance_transform(i, list[i][0]); mm.set_instance_custom_data(i, Color(float(list[i][1]), 0, 0, 0))
	var tr := MultiMeshInstance3D.new(); tr.name = "BackdropTrees"; tr.multimesh = mm; tr.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; add_child(tr)

var _backdrop: ShaderMaterial

# ------------------------------------------------------------------ rocks, logs and ore
const ORES := {"iron_ore": 1, "copper_ore": 2, "coal": 3, "sulfur": 4, "quartz": 5, "gold_ore": 6, "bauxite": 7, "stone": 0, "f_crude": 9}
const SOLIDS := {14: ["rock0", "rock"], 16: ["rock1", "rock"], 18: ["rock2", "rock"], 20: ["rock3", "rock"], 22: ["log0", "log"], 23: ["log1", "trunk"]}

## list: variant -> [[transform, vegetation index, ore name], ...]
func build_solids(things: Dictionary, deposits: Array) -> void:
	var lib := meshes("solids"); var by := {}
	for v in things:
		var e: Array = SOLIDS.get(v, SOLIDS[14])
		if not by.has(e): by[e] = []
		for it in things[v]: by[e].append([it[0], it[1], Color(float(ORES.get(it[2], 0)), 1.0, 0, 0)])
	var r := RandomNumberGenerator.new()
	for d in deposits:
		# an outcrop: one big rock where the collision is, broken stuff round it
		r.seed = int(d.id) * 97 + 5; var o := Vector3(d.x, d.y, d.z); var k := float(ORES.get(String(d.type), 0)); var rich := clampf(0.75 + float(d.purity) * 0.35, 0.8, 1.5)
		var big: Array = SOLIDS[[14, 16, 18, 20][r.randi_range(0, 3)]]
		var put := func(e: Array, p: Vector3, s: float) -> void:
			if not by.has(e): by[e] = []
			var e8 := 0.62 * s; p.y = minf(WorldData.height_at(p.x, p.z), 0.12 * s + minf(minf(WorldData.height_at(p.x - e8, p.z), WorldData.height_at(p.x + e8, p.z)), minf(WorldData.height_at(p.x, p.z - e8), WorldData.height_at(p.x, p.z + e8)))) - 0.06 * s; by[e].append([Transform3D(Basis.from_euler(Vector3(r.randf_range(-0.12, 0.12), r.randf() * TAU, r.randf_range(-0.12, 0.12))).scaled(Vector3.ONE * s), p), -1, Color(k, rich, 0, 0)])
		put.call(big, o, 1.28)
		for i in 3: var a := r.randf() * TAU; put.call([["rock0", "rock"], ["rock2", "rock"]][i % 2], o + Vector3(cos(a), 0, sin(a)) * r.randf_range(1.0, 1.45), r.randf_range(0.30, 0.55))
		for i in 9: var a := r.randf() * TAU; put.call([["stone0", "stone"], ["stone1", "stone"], ["stone2", "stone"]][i % 3], o + Vector3(cos(a), 0, sin(a)) * r.randf_range(1.2, 2.6), r.randf_range(0.5, 1.2))
	for e in by:
		var n := String(e[0]); var g := _add_kind(lib[n + "_l0"], lib[n + "_l1"], e[1], by[e], 11.0 if n.begins_with("stone") else 28.0, 90.0 if n.begins_with("stone") else 300.0, false, true)
		for l in ["l0", "l1", "sh"]: g[l].add_to_group("solids")
	set_distance(_k)

static func lib_mat(v: int) -> String:
	return ["pine", "fir", "pine", "fir", "fir", "fir", "leaf", "leaf", "leaf", "dead", "dead", "leaf", "leaf", "fir"][v]

func _layer(mesh: Mesh, cap: int, shadow_only := false, custom := false) -> MultiMeshInstance3D:
	var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_custom_data = custom; mm.mesh = mesh; mm.instance_count = cap; mm.visible_instance_count = 0
	mm.custom_aabb = AABB(Vector3(-450, -60, -450), Vector3(900, 260, 900))
	var mi := MultiMeshInstance3D.new(); mi.multimesh = mm
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_SHADOWS_ONLY if shadow_only else GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(mi)
	return mi

## list: [[transform, vegetation index or -1, custom data if any], ...]
func _add_kind(l0: Mesh, l1: Mesh, mat: String, list: Array, near: float, far: float, tree: bool, solid := false) -> Dictionary:
	var m0 := solid_material(mat) if solid else plant_material(mat); var m1 := solid_material(mat) if solid else plant_material(mat); var ms := solid_material(mat) if solid else plant_material(mat, "foliage_shadow")
	mats.append(m0); mats.append(m1); mats.append(ms)
	var n := list.size(); var st := 16 if solid else 12
	var k := {"near": near, "far": far, "tree": tree, "m0": m0, "m1": m1, "ms": ms, "n": n, "dead": {}, "cells": {},
		"stride": st,
		"l0": _layer(_dressed(l0, m0), mini(n, 160), false, solid), "l1": _layer(_dressed(l1, m1), mini(n, 400), false, solid), "sh": _layer(_dressed(l1, ms), mini(n, 160), true, solid),
		"buf": PackedFloat32Array(), "pos": PackedVector3Array(), "rad": (l0.get_aabb().size.y * 0.5) * 1.1, "h": l0.get_aabb().size.y * 0.5}
	var buf := PackedFloat32Array(); buf.resize(n * st); var pos := PackedVector3Array(); pos.resize(n)
	for i in n:
		var t: Transform3D = list[i][0]
		var b := t.basis; var o := i * st
		buf[o] = b.x.x; buf[o + 1] = b.y.x; buf[o + 2] = b.z.x; buf[o + 3] = t.origin.x
		buf[o + 4] = b.x.y; buf[o + 5] = b.y.y; buf[o + 6] = b.z.y; buf[o + 7] = t.origin.y
		buf[o + 8] = b.x.z; buf[o + 9] = b.y.z; buf[o + 10] = b.z.z; buf[o + 11] = t.origin.z
		if solid:
			var c: Color = list[i][2]; buf[o + 12] = c.r; buf[o + 13] = c.g; buf[o + 14] = c.b; buf[o + 15] = c.a
		pos[i] = t.origin
		var key := Vector2i(int(floor(t.origin.x / CELL)), int(floor(t.origin.z / CELL)))
		if not k.cells.has(key):
			k.cells[key] = PackedInt32Array()
		k.cells[key].append(i)
		if int(list[i][1]) >= 0:
			_of[int(list[i][1])] = [k, i]
			if not world.veg_map.has(int(list[i][1])): world.veg_map[int(list[i][1])] = []
	k.buf = buf; k.pos = pos
	kinds.append(k)
	return k

func _build_impostors(trees: Dictionary) -> void:
	if not ResourceLoader.exists("res://assets/nature/far_a.%d.webp" % LAYERS):
		return
	var info: Dictionary = world.read_json("res://assets/nature/far.json")
	var spans: Array = []; var thru: Array = []
	for v in 16:
		spans.append(Vector2(info.span[v][0], info.span[v][1]) if v < LAYERS else Vector2.ONE)
		var l: Dictionary = LOOK[lib_mat(v)] if v < LAYERS else LOOK.fir
		thru.append(Vector4(l.thru.x, l.thru.y, l.thru.z, 1.0 if v < LAYERS and lib_mat(v) == "leaf" else 0.0))
	var m := ShaderMaterial.new(); m.shader = load("res://shaders/impostor.gdshader"); _impostor = m; mats.append(m)
	m.set_shader_parameter("pic_a", _tex("far_a.%d.webp" % LAYERS)); m.set_shader_parameter("pic_n", _tex("far_n.%d.webp" % LAYERS))
	m.set_shader_parameter("span", spans); m.set_shader_parameter("thru", thru)
	var q := QuadMesh.new(); q.size = Vector2.ONE; q.material = m
	var list: Array = []
	for v in trees:
		if v < LAYERS:
			for it in trees[v]: list.append([it[0], v, it[1]])
	var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_custom_data = true; mm.mesh = q; mm.instance_count = list.size()
	mm.custom_aabb = AABB(Vector3(-450, -60, -450), Vector3(900, 260, 900))
	for i in list.size():
		mm.set_instance_transform(i, list[i][0]); mm.set_instance_custom_data(i, Color(float(list[i][1]), 0, 0, 0))
		_note(int(list[i][2]), mm, i)
	_imp_mm = mm
	var mi := MultiMeshInstance3D.new(); mi.name = "FarTrees"; mi.multimesh = mm; mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; add_child(mi)

func _note(veg: int, mm: MultiMesh, i: int) -> void:
	if veg < 0: return
	if not world.veg_map.has(veg):
		world.veg_map[veg] = []
	world.veg_map[veg].append([mm, i])

## shadows of trees beyond the near ones: one light mesh per sort, stretched to each kind's size, in map cells
func _shadow_far(lib: Dictionary, trees: Dictionary) -> void:
	const C := 64.0
	var by := {}
	for v in trees:
		if v >= LAYERS: continue
		var mat := lib_mat(v)
		var src: Mesh = lib.get("shadow_" + mat)
		if src == null: continue
		var a: Vector3 = lib["v%d_l1" % v].get_aabb().size; var b := src.get_aabb().size
		var fit := Vector3(a.x / b.x, a.y / b.y, a.z / b.z)
		for it in trees[v]:
			var t: Transform3D = it[0]
			var key := [mat, int(floor(t.origin.x / C)), int(floor(t.origin.z / C))]
			if not by.has(key): by[key] = []
			by[key].append([Transform3D(t.basis * Basis.from_scale(fit), t.origin), it[1]])
	var ms := {}
	for key in by:
		var mat: String = key[0]
		if not ms.has(mat):
			var m := plant_material(mat, "foliage_shadow"); mats.append(m); ms[mat] = [m, _dressed(lib["shadow_" + mat], m)]
		var c := Vector3((key[1] + 0.5) * C, 0, (key[2] + 0.5) * C); c.y = WorldData.height_at(clampf(c.x, -390, 390), clampf(c.z, -390, 390))
		var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.mesh = ms[mat][1]; mm.instance_count = by[key].size()
		for i in by[key].size():
			var t: Transform3D = by[key][i][0]; t.origin -= c; mm.set_instance_transform(i, t); _note(int(by[key][i][1]), mm, i)
		var mi := MultiMeshInstance3D.new(); mi.multimesh = mm; mi.position = c; mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_SHADOWS_ONLY
		mi.visibility_range_end = 300.0; add_child(mi)
	_far_shadow = ms

var _far_shadow := {}

func set_distance(k: float) -> void:
	_k = k; _dirty = true
	_grass_reach()
	for g in _under:
		var a: float = UNDER_NEAR * k; var b: float = (UNDER_BIG if g.big else UNDER_FAR) * k
		g.m0.set_shader_parameter("lod_out", Vector2(a * 0.85, a)); g.m1.set_shader_parameter("lod_in", Vector2(a * 0.85, a)); g.m1.set_shader_parameter("lod_out", Vector2(b * 0.78, b))
	for g in kinds:
		var a: float = g.near * k; var b: float = g.far * k
		var fa := Vector2(a * (1.0 - FADE), a); var fb := Vector2(b * (1.0 - FADE), b)
		g.m0.set_shader_parameter("lod_out", fa); g.m1.set_shader_parameter("lod_in", fa); g.m1.set_shader_parameter("lod_out", fb)
	if _impostor != null:
		var b := MID * k; _impostor.set_shader_parameter("lod_in", Vector2(b * (1.0 - FADE), b))

## the tree itself, to be laid down by hand: [mesh, its transform, height, a surface of its own], or nothing
func lift(veg: int) -> Array:
	var e = _of.get(veg)
	if e == null: return []
	var g: Dictionary = e[0]; var b: PackedFloat32Array = g.buf; var o: int = int(e[1]) * int(g.stride)
	var t := Transform3D(Basis(Vector3(b[o], b[o + 4], b[o + 8]), Vector3(b[o + 1], b[o + 5], b[o + 9]), Vector3(b[o + 2], b[o + 6], b[o + 10])), Vector3(b[o + 3], b[o + 7], b[o + 11]))
	var m: ShaderMaterial = g.m0.duplicate(); m.set_shader_parameter("lod_in", Vector2(-2.0, -1.0)); m.set_shader_parameter("lod_out", Vector2(100000.0, 100001.0))
	return [g.l0.multimesh.mesh, t, float(g.h) * 2.0 * t.basis.y.length(), m]

func kill(veg: int) -> void:
	var e = _of.get(veg)
	if e != null:
		e[0].dead[e[1]] = true; _dirty = true

func set_weather(wind: float, wet: float, snow: float) -> void:
	_season()
	var w = world.get_parent().get("weather") if world.get_parent() != null else null          # rain itself, not the wet it leaves
	if world.water_mat != null: world.water_mat.set_shader_parameter("rain", (float(w.rain) if snow <= 0.0 else 0.0) if w != null else smoothstep(0.85, 1.0, wet))
	var herbs := snow < 0.3 and (_season_key < 0.0 or _season_key >= 0.1)          # the little herbs die back in winter and vanish under snow
	for u in _under:
		if u.name in ["sorrel", "dock", "dandelion", "celandine"]: u.l0.visible = herbs; u.l1.visible = herbs
	for m in mats:
		m.set_shader_parameter("wind", wind); m.set_shader_parameter("wet", wet); m.set_shader_parameter("snow", snow)

## 0 summer .. 1 every leaf turned; bare 0 .. 1 how many have fallen
func set_autumn(turned: float, bare: float) -> void:
	for m in mats:
		m.set_shader_parameter("autumn", turned); m.set_shader_parameter("bare", bare)

func _process(_dt: float) -> void:
	var cam := get_viewport().get_camera_3d()
	if cam == null:
		return
	var t := cam.global_transform
	# the two lists are refilled in turn, never both in one frame; what is drawn reaches a little beyond the view's edge
	if _under_due: _under_due = false; refill_under(cam)
	if not _dirty and absf(cam.fov - _last_fov) < 1.0 and t.origin.distance_squared_to(_last.origin) < 0.8 and t.basis.z.dot(_last.basis.z) > 0.9975:
		return
	var jumped := t.origin.distance_squared_to(_last.origin) > 60.0
	_dirty = false; _last = t; _last_fov = cam.fov
	refill(cam)
	if jumped: refill_under(cam)
	else: _under_due = true
	place_grass(cam.global_position)

var _under_due := false

func refill(cam: Camera3D) -> void:
	var c := cam.global_position
	# the four side planes of the view, opened a little so that a quick turn never shows a gap
	var vs := get_viewport().get_visible_rect().size; var asp := vs.x / maxf(1.0, vs.y)
	var hv := minf(deg_to_rad(cam.fov) * 0.5 + 0.10, 1.45); var hh := minf(atan(tan(deg_to_rad(cam.fov) * 0.5) * asp) + 0.14, 1.5)
	var b := cam.global_transform.basis.orthonormalized(); var f := -b.z
	var pl := b.x * cos(hh) + f * sin(hh); var pr := -b.x * cos(hh) + f * sin(hh)
	var pu := b.y * cos(hv) + f * sin(hv); var pd := -b.y * cos(hv) + f * sin(hv)
	for g in kinds:
		var near: float = g.near * _k + 1.0; var far: float = g.far * _k + 1.0; var fade: float = g.near * _k * (1.0 - FADE) - 1.0
		var sh: float = (55.0 if g.tree else 26.0) * minf(_k, 1.0); var rad: float = g.rad; var h: float = g.h
		var a0 := PackedFloat32Array(); var a1 := PackedFloat32Array(); var a2 := PackedFloat32Array()
		var pos: PackedVector3Array = g.pos; var buf: PackedFloat32Array = g.buf; var dead: Dictionary = g.dead; var st: int = g.stride
		var x0 := int(floor((c.x - far) / CELL)); var x1 := int(floor((c.x + far) / CELL)); var z0 := int(floor((c.z - far) / CELL)); var z1 := int(floor((c.z + far) / CELL))
		for cz in range(z0, z1 + 1):
			for cx in range(x0, x1 + 1):
				var key := Vector2i(cx, cz)
				if not g.cells.has(key): continue
				# a whole cell behind the view and too far for its shadow
				var mid := Vector3((cx + 0.5) * CELL, 0, (cz + 0.5) * CELL); var flat := Vector3(mid.x - c.x, 0, mid.z - c.z); var fd := flat.length()
				if fd > far + 23.0 or (fd > sh + 23.0 and (flat.dot(pl) < -60.0 or flat.dot(pr) < -60.0)): continue
				for i in g.cells[key]:
					if not dead.is_empty() and dead.has(i): continue
					var p := pos[i]; var o := p - c; var d := o.length()
					if d >= far: continue
					var s: int = i * st
					if d < sh: a2.append_array(buf.slice(s, s + st))
					o.y += h
					if o.dot(pl) < -rad or o.dot(pr) < -rad or o.dot(pu) < -rad or o.dot(pd) < -rad: continue
					if d < near: a0.append_array(buf.slice(s, s + st))
					if d > fade: a1.append_array(buf.slice(s, s + st))
		_fill(g.l0, a0, st); _fill(g.l1, a1, st); _fill(g.sh, a2, st)

static func _fill(mi: MultiMeshInstance3D, a: PackedFloat32Array, st := 12) -> void:
	var mm := mi.multimesh; var cap := mm.instance_count * st; var n := mini(a.size(), cap) / st
	mi.visible = n > 0
	if n == 0: return
	a.resize(cap)
	mm.buffer = a; mm.visible_instance_count = n

# ------------------------------------------------------------------ the ground's shared pictures
## height, splat and growth maps: what the terrain, the grass and the small plants all read
static func ground_params(m: ShaderMaterial, splat: Texture2D, height: Texture2D) -> void:
	m.set_shader_parameter("height_tex", height); m.set_shader_parameter("splat", splat); m.set_shader_parameter("ground_mask", _tex("ground_mask.png"))
	m.set_shader_parameter("height_n", float(WorldData.hn)); m.set_shader_parameter("water_level", float(WorldData.lake.level)); m.set_shader_parameter("lake", Vector3(WorldData.lake.x, WorldData.lake.z, WorldData.lake.r + 14.0))

var _season_key := -1.0
## the game tells the grass how many flowers there are, which gives the season away: autumn .3, winter 0, spring 1, summer .75
func _season() -> void:
	if world == null or world.grass_mat == null:
		return
	var v = world.grass_mat.get_shader_parameter("flowers"); var f: float = v if v != null else 0.3
	if is_equal_approx(f, _season_key):
		return
	_season_key = f
	var dry := 0.15; var turned := 0.0; var bare := 0.0
	if f < 0.1: dry = 0.95; turned = 1.0; bare = 1.0
	elif f < 0.5: dry = 0.60; turned = 0.62; bare = 0.10
	elif f < 0.9: dry = 0.55
	set_autumn(turned, bare)
	for m in [world.terrain_mat, world.grass_mat, grass_far_mat, _backdrop]:
		if m != null: m.set_shader_parameter("season_dry", dry)

# ------------------------------------------------------------------ grass
const G_CELL := 10.0         # metres a side of a node's patch of grass
const G_CELL2 := 20.0
const G_NEAR := 34.0
const G_FAR := 82.0
const G_COUNT := 1300        # clumps a patch: thirteen a square metre
const G_COUNT2 := 900

var grass_mat: ShaderMaterial
var grass_far_mat: ShaderMaterial
var _grass: Array = []       # [nodes, cell size, half count, last centre]

static func _grass_clump(cards: int, rows: int, lean: float) -> ArrayMesh:
	var pos := PackedVector3Array(); var nor := PackedVector3Array(); var uv := PackedVector2Array(); var uv2 := PackedVector2Array(); var idx := PackedInt32Array()
	for c in cards:
		var a := c * PI / cards + 0.3; var r := Vector3(cos(a), 0, sin(a)); var o := Vector3(-sin(a), 0, cos(a)) * (1.0 if c % 2 == 0 else -1.0); var b := pos.size()
		for j in rows + 1:
			var t := float(j) / rows
			for i in 2:
				pos.append(r * (i - 0.5 + [0.16, -0.21, 0.07][c % 3]) + o * (0.17 + lean * t) + Vector3.UP * t); nor.append(Vector3.UP); uv.append(Vector2(i, 1.0 - t)); uv2.append(Vector2(o.x, o.z) * lean)          # (not through one middle: that makes stars)
		for j in rows: idx.append_array(PackedInt32Array([b + j * 2, b + j * 2 + 1, b + j * 2 + 2, b + j * 2 + 1, b + j * 2 + 3, b + j * 2 + 2]))
	var arr := []; arr.resize(Mesh.ARRAY_MAX); arr[Mesh.ARRAY_VERTEX] = pos; arr[Mesh.ARRAY_NORMAL] = nor; arr[Mesh.ARRAY_TEX_UV] = uv; arr[Mesh.ARRAY_TEX_UV2] = uv2; arr[Mesh.ARRAY_INDEX] = idx
	var m := ArrayMesh.new(); m.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arr); return m

func _grass_layer(mesh: Mesh, mat: ShaderMaterial, cell: float, count: int, reach: float) -> MultiMeshInstance3D:
	mesh.surface_set_material(0, mat)
	var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_custom_data = true; mm.mesh = mesh; mm.instance_count = count
	var r := RandomNumberGenerator.new(); r.seed = 77
	for i in count:
		mm.set_instance_transform(i, Transform3D.IDENTITY); mm.set_instance_custom_data(i, Color(r.randf(), r.randf(), r.randf(), r.randf()))
	mm.custom_aabb = AABB(Vector3(-cell * 0.5 - 1.0, -cell * 1.6, -cell * 0.5 - 1.0), Vector3(cell + 2.0, cell * 3.2, cell + 2.0))
	var n := int(ceil(reach / cell)); var nodes: Array = []; var first: MultiMeshInstance3D = null
	for i in (2 * n + 1) * (2 * n + 1):
		var mi := MultiMeshInstance3D.new(); mi.multimesh = mm; mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; mi.position = Vector3(0, -900, 0); add_child(mi); nodes.append(mi)
		if first == null: first = mi
	_grass.append([nodes, cell, n, Vector2i(99999, 0)])
	return first

## returns the node whose MultiMesh the game thins with the "grass" setting
func build_grass(splat: Texture2D, height: Texture2D) -> MultiMeshInstance3D:
	var info: Dictionary = JSON.parse_string(FileAccess.get_file_as_string("res://assets/nature/under_cards.json"))
	var rects: Array = []; var sizes: Array = []; var gains: Array = []
	for i in 4:
		var e: Dictionary = info["grass%d" % i]; rects.append(Vector4(e.rect[0], e.rect[1], e.rect[2], e.rect[3])); sizes.append(Vector2(e.size[0], e.size[1])); gains.append(float(e.gain))
	for i in 2:
		var m := ShaderMaterial.new(); m.shader = load("res://shaders/grass.gdshader"); ground_params(m, splat, height)
		m.set_shader_parameter("card_a", _tex("under_a.webp")); m.set_shader_parameter("card_n", _tex("under_n.webp"))
		m.set_shader_parameter("rect", rects); m.set_shader_parameter("size", sizes); m.set_shader_parameter("gain", gains)
		mats.append(m)
		if i == 0: grass_mat = m
		else: grass_far_mat = m
	grass_far_mat.set_shader_parameter("cell", G_CELL2); grass_far_mat.set_shader_parameter("wide", 1.9); grass_mat.set_shader_parameter("wide", 0.74)
	var first := _grass_layer(_grass_clump(3, 2, 0.20), grass_mat, G_CELL, G_COUNT, G_NEAR); first.name = "Grass"
	_grass_layer(_grass_clump(2, 1, 0.12), grass_far_mat, G_CELL2, G_COUNT2, G_FAR)
	return first

func _grass_reach() -> void:
	if grass_mat == null: return
	var k := clampf(_k, 0.4, 1.0); var a := G_NEAR * k; var b := G_FAR * k
	grass_mat.set_shader_parameter("range", Vector4(-2, -1, a * 0.62, a)); grass_far_mat.set_shader_parameter("range", Vector4(a * 0.62, a * 0.95, b * 0.55, b))
	# the far layer thins with the same setting as the near one
	var near: MultiMesh = _grass[0][0][0].multimesh; var far: MultiMesh = _grass[1][0][0].multimesh; var v := near.visible_instance_count
	far.visible_instance_count = far.instance_count if v < 0 else int(far.instance_count * float(v) / near.instance_count)
	for g in _grass: g[3] = Vector2i(99999, 0)

## the grass lies flat under these, or is gone: up to 24 of [Vector4(x, z, x, z) from end to end, radius, 0 flat .. 1 gone]
func press_grass(l: Array) -> void:
	if grass_mat == null: return
	var a: Array = []; var k: Array = []
	for i in 24:
		a.append(l[i][0] if i < l.size() else Vector4()); k.append(Vector2(l[i][1], l[i][2]) if i < l.size() else Vector2.ZERO)
	for m in [grass_mat, grass_far_mat]:
		m.set_shader_parameter("press", a); m.set_shader_parameter("press_k", k); m.set_shader_parameter("press_n", mini(24, l.size()))

func place_grass(c: Vector3) -> void:
	for li in _grass.size():
		var g: Array = _grass[li]; var cell: float = g[1]; var n: int = g[2]; var at := Vector2i(int(floor(c.x / cell)), int(floor(c.z / cell)))
		if at == g[3]: continue
		g[3] = at
		var reach := (G_NEAR if li == 0 else G_FAR) * clampf(_k, 0.4, 1.0) + cell * 0.75; var i := 0; var w := 2 * n + 1
		for z in range(at.y - n, at.y + n + 1):
			for x in range(at.x - n, at.x + n + 1):
				# each node keeps the cells that are its own modulo the ring's width, so few move at a time
				var mi: MultiMeshInstance3D = g[0][posmod(z, w) * w + posmod(x, w)]; i += 1
				var p := Vector3((x + 0.5) * cell, 0, (z + 0.5) * cell); var inside := absf(p.x) < 400.0 and absf(p.z) < 400.0 and Vector2(p.x - c.x, p.z - c.z).length() < reach
				mi.visible = inside
				if inside: p.y = WorldData.height_at(p.x, p.z); mi.position = p

# ------------------------------------------------------------------ ferns, nettles, saplings, fallen branches
const UNDER_NEAR := 15.0
const UNDER_FAR := 52.0
const UNDER_BIG := 85.0      # saplings
const UNDER_SOLID := {"stump0": "stump", "log2": "log", "stone0": "stone", "stone1": "stone", "stone2": "stone"}
const UNDER_MAT := {"sapling0": "fir", "sapling1": "fir", "sapling2": "fir", "branch0": "dead", "branch1": "dead", "branch2": "dead"}

var _under: Array = []
var _under_data := PackedFloat32Array()
var _under_index := PackedInt32Array()
var _under_cell := 12.5
var _under_k := 64

func build_under(splat: Texture2D) -> void:
	var path := "res://assets/nature/under"
	if not FileAccess.file_exists(path + ".bin"): return
	var info: Dictionary = JSON.parse_string(FileAccess.get_file_as_string(path + ".json"))
	_under_data = FileAccess.get_file_as_bytes(path + ".bin").to_float32_array(); _under_index = FileAccess.get_file_as_bytes(path + "_index.bin").to_int32_array()
	_under_cell = float(info.cell); _under_k = int(info.k)
	var was: Image = splat.get_image(); var first := ImageTexture.create_from_image(was)          # the ground as it was before anyone dug or built
	var lib := meshes("under"); lib.merge(meshes("solids")); var i := 0; var shared := {}
	for n in info.kinds:
		var solid := UNDER_SOLID.has(n); var big: bool = String(n).begins_with("sapling") or n == "stump0" or n == "log2"
		var mat := String(UNDER_SOLID.get(n, UNDER_MAT.get(n, "under"))); var key := mat + ("+" if big else "")
		if not shared.has(key):
			var pair: Array = []
			for l in 2:
				var m := solid_material(mat) if solid else plant_material(mat, "foliage_ground"); m.set_shader_parameter("tall", 4.0); m.set_shader_parameter("splat", splat); m.set_shader_parameter("splat0", first); mats.append(m); pair.append(m)
			shared[key] = pair
		var e := {"name": String(n), "m0": shared[key][0], "m1": shared[key][1], "base": i * (_under_k * _under_k + 1), "big": big,
			"l0": _layer(_dressed(lib[n + "_l0"], shared[key][0]), 700), "l1": _layer(_dressed(lib[n + "_l1"], shared[key][1]), 3500)}
		if not n in ["sorrel", "celandine", "dock", "dandelion"]: e.l0.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_ON
		_under.append(e); i += 1

func refill_under(cam: Camera3D) -> void:
	var c := cam.global_position; var cs := _under_cell; var kk := _under_k; var half := WorldData.HALF
	# the two sides of the view, on the map
	var f := -cam.global_transform.basis.z; var flat := Vector2(f.x, f.z); var steep := flat.length() < 0.5
	flat = flat.normalized(); var vs := get_viewport().get_visible_rect().size
	var hh := minf(atan(tan(deg_to_rad(cam.fov) * 0.5) * vs.x / maxf(1.0, vs.y)) + 0.22 + absf(f.y) * 0.5, 1.5); var pl := flat.rotated(hh - PI / 2); var pr := flat.rotated(-hh + PI / 2)
	for g in _under:
		var a0 := PackedFloat32Array(); var a1 := PackedFloat32Array(); var near := UNDER_NEAR * _k; var far: float = (UNDER_BIG if g.big else UNDER_FAR) * _k
		var z0 := maxi(0, int(floor((c.z - far + half) / cs))); var z1 := mini(kk - 1, int(floor((c.z + far + half) / cs)))
		for z in range(z0, z1 + 1):
			var mz := (z + 0.5) * cs - half - c.z; var dz := maxf(0.0, absf(mz) - cs * 0.5)
			for lod in 2:
				var r: float = near if lod == 0 else far
				if dz >= r: continue
				var w := sqrt(r * r - dz * dz); var x0 := maxi(0, int(floor((c.x - w + half) / cs))); var x1 := mini(kk - 1, int(floor((c.x + w + half) / cs)))
				if not steep:
					# drop the ends of the row that lie outside the view
					while x0 <= x1:
						var q := Vector2((x0 + 0.5) * cs - half - c.x, mz)
						if q.dot(pl) > -cs * 0.72 and q.dot(pr) > -cs * 0.72: break
						x0 += 1
					while x1 >= x0:
						var q := Vector2((x1 + 0.5) * cs - half - c.x, mz)
						if q.dot(pl) > -cs * 0.72 and q.dot(pr) > -cs * 0.72: break
						x1 -= 1
				if x0 > x1: continue
				var s := _under_index[g.base + z * kk + x0]; var e := _under_index[g.base + z * kk + x1 + 1]
				if e <= s: continue
				if lod == 0: a0.append_array(_under_data.slice(s * 12, e * 12))
				else: a1.append_array(_under_data.slice(s * 12, e * 12))
		_fill(g.l0, a0); _fill(g.l1, a1)
