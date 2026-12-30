extends Node3D
## What makes a house somebody's: a lamp on the dresser, a kettle and a pan on the stove, a microwave, a wireless,
## paintings and photographs, the calendar somebody stopped crossing off, rugs, sockets. What stands on furniture goes
## where the furniture goes. Lamps, wirelesses and microwaves work while there is power.

const U := preload("res://scripts/sys_util.gd")
const SEE := 25.0
## kind -> [half width, height, name, may be used]
const GEAR := {"table_lamp": [0.15, 0.51, "Lamp", true], "radio": [0.17, 0.25, "Wireless", true], "microwave": [0.25, 0.29, "Microwave", true], "kettle": [0.14, 0.22, "", false], "cooking_pot": [0.15, 0.18, "", false], "frying_pan": [0.16, 0.07, "", false]}
## furniture -> places on it: [chance, [kinds], x, z, height, turn]
const SPOTS := {
	"dresser": [[0.55, ["table_lamp"], -0.40, -0.02, 0.848, 0.0], [0.22, ["radio"], 0.34, -0.06, 0.848, -0.25]],
	"counter": [[0.42, ["microwave"], 0.31, -0.08, 0.92, 0.0], [0.30, ["cooking_pot", "radio", "kettle"], -0.38, -0.08, 0.92, 0.5]],
	"stove": [[0.62, ["kettle"], -0.18, 0.14, 0.932, 2.5], [0.40, ["cooking_pot"], 0.19, -0.13, 0.932, 0.4], [0.45, ["frying_pan"], 0.19, 0.14, 0.93, -1.2]],
	"desk": [[0.75, ["table_lamp"], 0.48, -0.17, 0.762, 0.0]],
	"tv_stand": [[0.30, ["table_lamp"], 0.54, 0.0, 0.58, 0.0]],
}
## on the wall over which furniture, at what height, which pictures: 0-2 paintings, 3-4 photographs, 5 the sampler, 6 calendar, 7 drawing
const OVER := {"sofa": [0.85, 1.62, [0, 1, 2, 0, 1, 2, 5]], "bed": [0.62, 1.62, [3, 4, 5, 2, 4]], "dresser": [0.55, 1.62, [4, 3, 5, 1]], "desk": [0.6, 1.5, [6, 6, 7, 4]], "counter": [0.45, 1.52, [6, 7, 6, 5]], "table": [0.4, 1.6, [7, 2, 4, 5]], "armchair": [0.5, 1.6, [1, 3, 4, 0]], "stove": [0.0, 0.0, []], "tv_stand": [0.35, 1.72, [2, 0, 5]]}
## how big each picture is, and whether it is framed
const PICS := [[1.12, 0.84, true], [1.0, 0.75, true], [0.92, 0.69, true], [0.33, 0.44, true], [0.33, 0.44, true], [0.52, 0.39, true], [0.30, 0.40, false], [0.32, 0.24, false]]

class Gear extends RefCounted:
	var k := ""
	var l := Transform3D.IDENTITY       # on its furniture
	var f = null                        # the furniture
	var id := ""                        # "row of the furniture:place", as it was from the start
	var node: Node3D = null
	var lamp := -1                      # row of lights.lamps
	var on := false
	var t := 0.0; var line := 0; var prog: Array = []
	func at() -> Vector3: return f.pos + f.basis * l.origin

var home; var game; var lights
var gear: Array = []
var by_fix: Dictionary = {}             # Fix -> [Gear]
var gone: Dictionary = {}               # id -> true: taken to pieces
var walls: Array = []                   # [Vector3, half width, half height, normal]
var rugs: Array = []
var _packed: Dictionary = {}
var _glow: ShaderMaterial
var _frames: Array = []
var _pic: StandardMaterial3D
var _rug_mat: StandardMaterial3D
var _cache: Dictionary = {}

const SHADE := "shader_type spatial;
render_mode unshaded, blend_add, depth_draw_never, cull_disabled, shadows_disabled;
uniform float flick = 1.0;
varying float h;
void vertex() { h = VERTEX.y; }
void fragment() {
	float k = smoothstep(0.255, 0.30, h) * (1.0 - smoothstep(0.482, 0.49, h));
	float mid = 1.0 - abs(h - 0.36) * 4.2;
	ALBEDO = vec3(1.0, 0.60, 0.27) * k * (0.45 + 0.75 * clamp(mid, 0.0, 1.0)) * flick; ALPHA = 1.0;
}"

func setup() -> void:
	_glow = ShaderMaterial.new(); _glow.shader = Shader.new(); _glow.shader.code = SHADE
	var kinds := {}
	for id in game.world.buildings: kinds[int(id)] = String(game.world.buildings[id].data.kind)
	var had := {}                       # one microwave and one wireless to a house
	for f in home.fixtures.duplicate():
		if f.b <= 0 or f.i < 0 or not String(kinds.get(f.b, "")) in ["house", "house_l", "cabin", "clinic", "police"]: continue
		var rows: Array = SPOTS.get(f.kind, [])
		for n in rows.size():
			var r: Array = rows[n]
			if lights.hash1(f.i * 2.71 + n * 7.7 + 1.3) > float(r[0]): continue
			var k: String = r[1][int(lights.hash1(f.i * 5.13 + n) * r[1].size()) % r[1].size()]
			if k in ["microwave", "radio"]:
				if had.has("%d%s" % [f.b, k]): continue
				had["%d%s" % [f.b, k]] = true
			var yaw: float = float(r[5]) + (lights.hash1(f.i * 1.9 + n * 3.1) - 0.5) * 0.35
			_add(f, k, Transform3D(Basis(Vector3.UP, yaw), Vector3(r[2], r[4], r[3])), "%d:%d" % [f.i, n])
	for f in home.fixtures: _wall_over(f, String(kinds.get(f.b, "")))
	for f in home.fixtures: _lay_rug(f, String(kinds.get(f.b, "")))

func _add(f, k: String, l: Transform3D, id: String) -> Gear:
	var g := Gear.new(); g.f = f; g.k = k; g.l = l; g.id = id; gear.append(g)
	if not by_fix.has(f): by_fix[f] = []
	by_fix[f].append(g); g.node = model(k); add_child(g.node); g.node.transform = Transform3D(f.basis, f.pos) * l
	return g

## the lamps on furniture, put with those on the ceiling so that switches, power and saves know them
func lamps_into(list: Array) -> void:
	for g in gear:
		if g.k != "table_lamp": continue
		g.lamp = list.size()
		list.append({"b": g.f.b, "pos": g.at() + Vector3(0, 0.66, 0), "on": lights.hash1(g.f.i * 4.77 + 0.1) < 0.22, "sw": g.at() + Vector3(0, 0.27, 0), "n": Vector3.ZERO, "win": [], "table": g, "e": 1.15, "r": 5.2})

func model(k: String) -> Node3D:
	if not _packed.has(k): _packed[k] = load("res://assets/models/props/%s.glb" % k)
	var n: Node3D = _packed[k].instantiate(); Mats.apply(n); _far(n, k == "table_lamp" or k == "microwave"); return n

func _far(n: Node, shadow: bool) -> void:
	if n is GeometryInstance3D:
		n.visibility_range_end = SEE; n.visibility_range_end_margin = 1.0
		n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_ON if shadow else GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	for c in n.get_children(): _far(c, shadow)

func lit(g: Gear, on: bool) -> void:
	if not is_instance_valid(g.node): return
	for m in g.node.find_children("*", "MeshInstance3D", true, false): m.material_overlay = _glow if on else null

# ------------------------------------------------------------------ furniture that is moved
func rows(f) -> Array:
	return by_fix.get(f, []).map(func(g) -> Array: return [g.k, g.id, g.l.origin.x, g.l.origin.y, g.l.origin.z, g.l.basis.get_euler().y, g.lamp])

## its furniture has gone from here
func detach(f, broken := false) -> void:
	for g in by_fix.get(f, []):
		if broken:
			gone[g.id] = true
			if g.k in ["table_lamp", "microwave"]: Sfx.play("glass_break", {"pos": g.at(), "volume": 0.6})
			else: Sfx.play("hit_metal", {"pos": g.at(), "volume": 0.4})
		if g.on: _quiet(g)
		if g.lamp >= 0: lights.lamps[g.lamp].sw = Vector3.ZERO; lights.lamps[g.lamp].b = 0; lights.lamps[g.lamp].pos = Vector3(0, -300, 0)
		g.node.queue_free(); gear.erase(g)
	by_fix.erase(f); lights.changed()

## onto what is being carried, to look at
func ride(list: Array, n: Node3D) -> void:
	for r in list:
		var m := model(String(r[0])); n.add_child(m); m.transform = Transform3D(Basis(Vector3.UP, float(r[5])), Vector3(r[2], r[3], r[4]))

## and set down with it
func attach(f, list: Array) -> void:
	for r in list:
		var g := _add(f, String(r[0]), Transform3D(Basis(Vector3.UP, float(r[5])), Vector3(r[2], r[3], r[4])), String(r[1])); g.lamp = int(r[6])
		if g.lamp >= 0 and g.lamp < lights.lamps.size():
			var l: Dictionary = lights.lamps[g.lamp]; l.b = f.b; l.pos = g.at() + Vector3(0, 0.66, 0); l.sw = g.at() + Vector3(0, 0.27, 0); l.table = g
	lights.changed()

## the room that is taken up on a piece of furniture: (x, radius, z, height)
func taken(f) -> Array:
	return by_fix.get(f, []).map(func(g) -> Vector4: var a: Vector3 = g.at(); return Vector4(a.x, float(GEAR[g.k][0]), a.z, a.y))

func in_way(mid: Vector3, h: Vector3, f) -> bool:
	for g in by_fix.get(f, []):
		var a: Vector3 = g.at(); var r: float = GEAR[g.k][0]
		if absf(a.x - mid.x) < r + h.x * 0.8 and absf(a.z - mid.z) < r + h.z * 0.8 and mid.y - h.y < a.y + float(GEAR[g.k][1]): return true
	return false

func save() -> Array: return gone.keys()
func restore(o) -> void:
	if not (o is Array): return
	for id in o:
		gone[String(id)] = true
		for g in gear.duplicate():
			if g.id == String(id): _remove(g)

func _remove(g: Gear) -> void:
	if g.on: _quiet(g)
	if g.lamp >= 0: lights.lamps[g.lamp].sw = Vector3.ZERO; lights.lamps[g.lamp].b = 0; lights.lamps[g.lamp].pos = Vector3(0, -300, 0)
	g.node.queue_free(); gear.erase(g); by_fix[g.f].erase(g)

# ------------------------------------------------------------------ looked at
func hit(eye: Vector3, fwd: Vector3, reach: float) -> Array:
	var p: Vector3 = game.player.pos; var best := reach; var out: Array = []
	for f in home.near(p, 3.2):
		for g in by_fix.get(f, []):
			if g.lamp >= 0 or not GEAR[g.k][3]: continue
			var r: float = GEAR[g.k][0]; var a: Vector3 = g.at(); var t := U.ray_box(eye, fwd, a - Vector3(r, 0, r) * 0.85, a + Vector3(r * 0.85, GEAR[g.k][1], r * 0.85), best)
			if t < best: best = t; out = [t, g]
	return out

func acts(g: Gear) -> Array:
	var out: Array = []; var live: bool = home.powered(g.f.b)
	if g.k == "radio":
		out.append({"label": "Turn it off" if g.on else "Turn it on", "off": "" if live or g.on else "No power", "act": func() -> void:
			Sfx.play("switch", {"pos": g.at()})
			if g.on: _quiet(g)
			else: g.on = true; g.t = 0.6; g.prog = []; g.line = 0})
	out.append({"label": "Take it to pieces", "sub": "Electronics, wire", "off": "" if home._tool(["screwdriver"]) else "Needs a screwdriver", "act": func() -> void:
		home._busy("Unscrewing the back…", 5.0, func() -> void:
			if not gear.has(g): return
			gone[g.id] = true; _remove(g); game.player.gain_xp("engineering", 9.0, game.game_min)
			game.hud.notify("Salvaged %s." % home.give({"electronics": 2 if g.k == "microwave" else 1, "wire": 1, "scrap_metal": 1} if g.k == "microwave" else {"radio_parts": 1, "wire": 1}), "good"), "search")})
	return out

func _quiet(g: Gear) -> void:
	g.on = false
	if game.modules.has("voices"): game.modules.voices.stop(g)

## a wireless that is on: the emergency loop, for as long as there is current. It is heard, and not only by you
func update(dt: float) -> void:
	_glow.set_shader_parameter("flick", home.grid_level())
	for g in gear:
		if not g.on: continue
		if not home.powered(g.f.b): _quiet(g); continue
		g.t -= dt
		if g.t > 0.0: continue
		var rad = game.modules.get("sys_radio")
		if rad == null: g.t = 30.0; continue
		if g.line >= g.prog.size(): g.prog = rad.programme("loop"); g.line = 0
		var text: String = String(g.prog[g.line][1]); g.line += 1
		g.t = maxf(3.0 + text.length() * 0.05, game.modules.voices.air(g, text, g.at() + Vector3(0, 0.15, 0), 0.7) + 0.7 if game.modules.has("voices") else 0.0)
		if g.line >= g.prog.size(): g.t += 6.0
		game.make_noise(g.at(), 9.0)
		if game.player.pos.distance_squared_to(g.at()) < 36.0 and not game.hud.is_open(): home.caption(text, g.t - 0.6, g.at())

# ------------------------------------------------------------------ on the walls
## the face of a bare stretch of wall behind something, or nothing
func _bare(from: Vector3, dir: Vector3, far: float, half: Vector2) -> Vector3:
	var h: Dictionary = WorldData.raycast(from, dir, far)
	if h.obj == null or not (h.obj is WorldData.Box) or String(h.obj.tag) != "wall": return Vector3.INF
	var at: Vector3 = from + dir * float(h.t); var along := Vector3(dir.z, 0, dir.x).abs(); var o = h.obj; var a := at.dot(along)
	if a - half.x - 0.05 < o.min.dot(along) or a + half.x + 0.05 > o.max.dot(along) or o.min.y > at.y - half.y - 0.03 or o.max.y < at.y + half.y + 0.03: return Vector3.INF
	# nothing across it: a crossing wall, a tall cupboard, a window's curtain, a switch, another picture
	for s in [-1.0, 1.0]:
		if WorldData.blocked(from + along * s * (half.x + 0.04) - dir * 0.0, at + along * s * (half.x + 0.04) - dir * 0.06): return Vector3.INF
	for f in home.near(at, 1.6):
		if f.mx.y < at.y - half.y or f.pos.y > at.y: continue
		if f.mn.dot(along) < a + half.x and f.mx.dot(along) > a - half.x and absf((f.pos - at).dot(dir)) < 0.75: return Vector3.INF
	for c in lights.curtains:
		if absf(c.at.y - 0.6 - at.y) < 1.2 and Vector2(c.at.x - at.x, c.at.z - at.z).length() < 0.80 + half.x: return Vector3.INF
	for l in lights.lamps:
		if l.sw != Vector3.ZERO and absf(l.sw.y - at.y) < half.y + 0.08 and Vector2(l.sw.x - at.x, l.sw.z - at.z).length() < half.x + 0.08: return Vector3.INF
	for w in walls:
		if absf(w[0].y - at.y) < w[2] + half.y and w[3].dot(dir) < -0.5 and Vector2(w[0].x - at.x, w[0].z - at.z).length() < w[1] + half.x + 0.12: return Vector3.INF
	return at

func _wall_over(f, kind: String) -> void:
	if f.b <= 0 or f.i < 0 or not OVER.has(f.kind) or not kind in ["house", "house_l", "cabin"]: return
	var r: Array = OVER[f.kind]; var h: float = lights.hash1(f.i * 3.77 + 2.0)
	if h > float(r[0]) or r[2].is_empty(): return
	var k: int = r[2][int(lights.hash1(f.i * 6.31 + 0.4) * r[2].size()) % r[2].size()]; var pc: Array = PICS[k]; var size := Vector2(pc[0], pc[1]); var y := float(r[1])
	var back: Vector3 = -f.basis.z.normalized()
	for side in ([0.0] if k < 3 else [0.0, 0.28, -0.28]):
		var from: Vector3 = Vector3(f.pos.x, f.pos.y + y, f.pos.z) + f.basis.x.normalized() * float(side)
		var at := _bare(from, back, f.size.z * 0.5 + 0.55, size * 0.5)
		if at == Vector3.INF: continue
		hang(k, at, -back, f.i, f.pos.y)
		# photographs come in threes, climbing
		if k in [3, 4] and lights.hash1(f.i * 1.17) < 0.55:
			for q in [[0.45, -0.05, 7 - k], [-0.45, 0.06, k]]:
				var a2 := _bare(from + f.basis.x.normalized() * float(q[0]) + Vector3(0, q[1], 0), back, f.size.z * 0.5 + 0.55, size * 0.5)
				if a2 != Vector3.INF: hang(int(q[2]), a2, -back, f.i + int(q[0] * 10.0) * 77, f.pos.y)
		return

func hang(k: int, at: Vector3, n: Vector3, seed_: int, floor_y: float) -> void:
	var pc: Array = PICS[k]; var m := MeshInstance3D.new(); m.mesh = _picture(k, int(lights.hash1(seed_ * 2.3) * 3.0) % 3); add_child(m)
	var tilt: float = (lights.hash1(seed_ * 9.1) - 0.5) * 0.09; var luck: float = lights.hash1(seed_ * 4.9 + 1.0); var b := Basis(Vector3.UP.cross(n), Vector3.UP, n)
	if luck < 0.07 and pc[2]:                      # off its nail, standing against the wall
		m.transform = Transform3D(b * Basis(Vector3.RIGHT, -0.22), Vector3(at.x, floor_y + pc[1] * 0.5 * cos(0.22) + 0.02, at.z) + n * (pc[1] * 0.5 * sin(0.22) + 0.03))
		# not where furniture stands
		for f in home.near(m.position, 1.4):
			if m.position.x > f.mn.x - 0.1 and m.position.x < f.mx.x + 0.1 and m.position.z > f.mn.z - 0.1 and m.position.z < f.mx.z + 0.1 and f.pos.y < m.position.y: m.transform = Transform3D(b * Basis(Vector3.BACK, tilt), at + n * 0.004); break
	else:
		if luck > 0.93: tilt = 0.20 * signf(tilt)     # hanging on by one side
		m.transform = Transform3D(b * Basis(Vector3.BACK, tilt), at + n * 0.004)
	_far(m, false); walls.append([at, pc[0] * 0.5, pc[1] * 0.5, n])

func _mat_frames() -> void:
	var wood = Mats.tex("obj/planks_a.webp"); var wn = Mats.tex("obj/planks_n.webp")
	for c in [[Color(0.34, 0.22, 0.14), 0.5, 0.0], [Color(0.78, 0.58, 0.28), 0.42, 0.55], [Color(0.10, 0.09, 0.085), 0.45, 0.0]]:
		var m := StandardMaterial3D.new(); m.albedo_color = c[0]; m.roughness = c[1]; m.metallic = c[2]
		if wood != null and c[2] == 0.0: m.albedo_texture = wood; m.normal_enabled = true; m.normal_texture = wn; m.normal_scale = 0.4; m.albedo_color = Color(c[0].r * 2.0, c[0].g * 2.0, c[0].b * 2.0)
		_frames.append(m)
	_pic = StandardMaterial3D.new(); _pic.albedo_texture = load("res://assets/home/pictures_a.webp"); _pic.roughness = 0.62; _pic.albedo_color = Color(0.92, 0.90, 0.86)

## a picture facing +z, its back on z 0; the frame is a moulding with a raised lip
func _picture(k: int, fr: int) -> ArrayMesh:
	var key := k * 10 + fr
	if _cache.has(key): return _cache[key]
	if _frames.is_empty(): _mat_frames()
	var pc: Array = PICS[k]; var w: float = pc[0] * 0.5; var h: float = pc[1] * 0.5; var mesh := ArrayMesh.new(); var wide := 0.05 if pc[0] > 0.5 else 0.028; var framed: bool = pc[2]
	var iw := w - (wide if framed else 0.0); var ih := h - (wide if framed else 0.0); var z := 0.010 if framed else 0.003
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES); var u0 := (k % 4) * 0.25; var v0 := (k / 4) * 0.5
	var nx := 1 if framed else 6; var ny := nx                # loose paper curls at the corners
	for j in ny:
		for i in nx:
			var q: Array = []
			for c in [Vector2(i, j), Vector2(i + 1, j), Vector2(i + 1, j + 1), Vector2(i, j + 1)]:
				var s := Vector2(c.x / nx * 2.0 - 1.0, c.y / ny * 2.0 - 1.0); var lift := 0.0 if framed else 0.018 * pow(maxf(0.0, -s.y), 3.0) * pow(absf(s.x), 2.0)
				q.append([Vector3(s.x * iw, s.y * ih, z + lift), Vector2(u0 + (0.004 + (s.x * 0.5 + 0.5) * 0.992) * 0.25, v0 + (0.004 + (0.5 - s.y * 0.5) * 0.992) * 0.5)])
			for t in [0, 2, 1, 0, 3, 2]: st.set_uv(q[t][1]); st.add_vertex(q[t][0])
	st.generate_normals(); st.commit(mesh); mesh.surface_set_material(0, _pic)
	if framed:
		var prof := [[0.0, 0.0], [0.0, 0.016], [0.22, 0.026], [0.55, 0.022], [0.78, 0.016], [1.0, 0.017], [1.0, 0.009]]        # across the moulding: outside in
		st = SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES); var cs := [Vector2(-1, -1), Vector2(1, -1), Vector2(1, 1), Vector2(-1, 1)]
		for e in 4:
			var a: Vector2 = cs[e]; var b: Vector2 = cs[(e + 1) % 4]; var long: float = pc[0] if e % 2 == 0 else pc[1]
			for n in prof.size() - 1:
				var q: Array = []
				for c in [[a, n], [b, n], [b, n + 1], [a, n + 1]]:
					var pr: Array = prof[c[1]]; var ins: float = pr[0] * wide; q.append([Vector3(c[0].x * (w - ins), c[0].y * (h - ins), pr[1]), Vector2((0.0 if c[0] == a else long) * 1.6, n * 0.02 + e * 0.23)])
				for t in [0, 2, 1, 0, 3, 2]: st.set_uv(q[t][1]); st.add_vertex(q[t][0])
		st.set_smooth_group(-1); st.generate_normals(); st.generate_tangents(); st.commit(mesh); mesh.surface_set_material(1, _frames[fr])
	_cache[key] = mesh; return mesh

# ------------------------------------------------------------------ on the floor
func _lay_rug(f, kind: String) -> void:
	if f.b <= 0 or f.i < 0 or not kind in ["house", "house_l", "cabin"] or not f.kind in ["sofa", "bed"]: return
	var h: float = lights.hash1(f.i * 7.13 + 0.9); var tries: Array = []
	if f.kind == "sofa": if h < 0.8: tries = [[Vector3(0, 0, f.size.z * 0.5 + 0.75), 0.0]]
	elif h < 0.5: tries = [[Vector3(f.size.x * 0.5 + 0.55, 0, 0.1), PI / 2.0], [Vector3(-f.size.x * 0.5 - 0.55, 0, 0.1), PI / 2.0]]
	for t in tries:
		var size := Vector2(2.3, 1.44) if f.kind == "sofa" else Vector2(1.45, 0.90); var c: Vector3 = f.at(t[0]); var b: Basis = f.basis.orthonormalized() * Basis(Vector3.UP, float(t[1]) + (lights.hash1(f.i * 3.3) - 0.5) * 0.12); var ok := true
		for o in rugs: if o.distance_squared_to(c) < 4.0: ok = false
		for q in [Vector2(1, 1), Vector2(-1, 1), Vector2(1, -1), Vector2(-1, -1)]:
			var e: Vector3 = c + b * Vector3(q.x * size.x * 0.5, 0, q.y * size.y * 0.5)
			if home.building_at(e) != f.b: ok = false
			for wl in WorldData.query(e.x - 0.05, e.z - 0.05, e.x + 0.05, e.z + 0.05):
				if wl is WorldData.Box and String(wl.tag) in ["wall", "door"] and wl.min.y < f.pos.y + 1.0: ok = false
		var mid_wall: Dictionary = WorldData.raycast(f.pos + Vector3(0, 1.2, 0), (c - f.pos).normalized(), f.pos.distance_to(c) + size.y * 0.5)
		if mid_wall.obj is WorldData.Box and String(mid_wall.obj.tag) == "wall": ok = false
		if not ok: continue
		var m := MeshInstance3D.new(); m.mesh = _rug(int(lights.hash1(f.i * 1.77) * 3.0) % 3, size, f.i); add_child(m); m.transform = Transform3D(b, c + Vector3(0, 0.002, 0)); _far(m, false); rugs.append(c); return

func _rug(k: int, size: Vector2, seed_: int) -> ArrayMesh:
	if _rug_mat == null:
		_rug_mat = StandardMaterial3D.new(); _rug_mat.albedo_texture = load("res://assets/home/rugs_a.webp"); _rug_mat.normal_enabled = true; _rug_mat.normal_texture = load("res://assets/home/rugs_n.webp"); _rug_mat.normal_scale = 0.8
		_rug_mat.roughness = 0.97; _rug_mat.metallic_specular = 0.15; _rug_mat.cull_mode = BaseMaterial3D.CULL_DISABLED
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES); var nx := 26; var nz := 16; var n := FastNoiseLite.new(); n.seed = seed_; n.frequency = 1.1
	var up := func(x: float, z: float) -> float:
		var e := minf(1.0 - absf(x) / (size.x * 0.5), 1.0 - absf(z) / (size.y * 0.5)); return 0.008 + maxf(0.0, n.get_noise_2d(x, z) - 0.12) * 0.05 * smoothstep(0.0, 0.2, e)
	for j in nz + 1:
		for i in nx + 1:
			var x := (float(i) / nx - 0.5) * size.x; var z := (float(j) / nz - 0.5) * size.y; st.set_uv(Vector2(float(i) / nx, (k + 0.003 + float(j) / nz * 0.994) / 3.0)); st.add_vertex(Vector3(x, up.call(x, z), z))
	for j in nz:
		for i in nx:
			var a := j * (nx + 1) + i
			for t in [a, a + 1, a + nx + 1, a + 1, a + nx + 2, a + nx + 1]: st.add_index(t)
	# the edge down to the boards, and a fringe at the short ends
	var c := (nx + 1) * (nz + 1); var rim: Array = []
	for i in nx: rim.append([Vector2(i, 0), Vector2(i + 1, 0)]); rim.append([Vector2(i + 1, nz), Vector2(i, nz)])
	for j in nz: rim.append([Vector2(0, j + 1), Vector2(0, j)]); rim.append([Vector2(nx, j), Vector2(nx, j + 1)])
	for r in rim:
		for q in [r[0], r[1]]:
			var x2: float = (q.x / nx - 0.5) * size.x; var z2: float = (q.y / nz - 0.5) * size.y
			for y in [0.008, -0.001]: st.set_uv(Vector2(clampf(q.x / nx, 0.004, 0.996), (k + clampf(q.y / nz, 0.01, 0.99)) / 3.0)); st.add_vertex(Vector3(x2, y, z2))
		for t in [0, 1, 2, 2, 1, 3]: st.add_index(c + t)
		c += 4
	for s in [-1.0, 1.0]:
		var z3 := -size.y * 0.5 + 0.01
		while z3 < size.y * 0.5 - 0.015:
			var len: float = 0.035 + 0.03 * lights.hash1(z3 * 71.0 + s); var sk: float = (lights.hash1(z3 * 33.0 + s * 2.0) - 0.5) * 0.02
			for v in [Vector3(size.x * 0.5 * s, 0.008, z3), Vector3(size.x * 0.5 * s, 0.008, z3 + 0.009), Vector3((size.x * 0.5 + len) * s, 0.002, z3 + 0.004 + sk)]: st.set_uv(Vector2(0.5 if k == 2 else 0.021, (k + 0.40) / 3.0)); st.add_vertex(v)
			for t in ([0, 1, 2] if s < 0.0 else [0, 2, 1]): st.add_index(c + t)
			c += 3; z3 += 0.017
	st.generate_normals(); st.generate_tangents(); var out := st.commit(); out.surface_set_material(0, _rug_mat); return out
