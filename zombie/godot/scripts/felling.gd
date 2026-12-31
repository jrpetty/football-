extends Node3D
## How a tree comes down. Every stroke opens the notch; the last one lets it go: it creaks, leans, breaks at the notch,
## gathers way and hits the ground, on whoever stands there, then slides off its stump. It lies for a while and is cut up;
## the stump stays until somebody chops it out.
##   world.felling.cut(i, at, from, share)      a stroke landed at `at`, coming from `from`; share 0..1 of the way through
##   world.felling.fell(i, dir, done)           down it goes; done.call(where the logs lie) when it has been cut up
const LIES := 5.0            # seconds on the ground before it is cut up
const GONE := 1.4
var world
var _down: Array = []        # those on their way: {node, mat, dir, h, r, th, om, end, t, lain, base, done, posts}
var _cuts: Dictionary = {}   # vegetation index -> Decal
var _at: Dictionary = {}     # vegetation index -> how high up it is being cut
var _stumps: Dictionary = {} # vegetation index -> [node, x, z, collider or null]
static var _butts: Dictionary = {}      # tree model -> only the foot of it, for stumps
const LOW := 0.42            # where townsfolk cut, and the lowest a stump can be
var _look := 0.0
static var _pale: ImageTexture

## an axe's notch: a low wide mouth, pale wood on its floor, the roof of it in shadow, a dark line where they meet
static func _cut_tex() -> Texture2D:
	if _pale == null:
		var w := 128; var h := 64; var im := Image.create(w, h, true, Image.FORMAT_RGBA8); var n := FastNoiseLite.new(); n.frequency = 0.09; n.seed = 5
		for y in h:
			for x in w:
				var u := (x + 0.5) / w * 2.0 - 1.0; var v := (y + 0.5) / h * 2.0 - 1.0
				var half := 0.80 * (1.0 - pow(absf(u), 2.4)) + n.get_noise_2d(x * 0.9, 40.0 if v < 0.0 else 90.0) * 0.16; var in_ := half - absf(v)
				var grain := n.get_noise_2d(x * 0.5, y * 3.2) * 0.5 + 0.5; var bed := -0.12 + n.get_noise_2d(x * 0.6, 7.0) * 0.10
				var c := Color(0.60, 0.485, 0.335).lerp(Color(0.47, 0.355, 0.225), grain) if v > bed else Color(0.33, 0.25, 0.165).lerp(Color(0.23, 0.165, 0.105), grain)
				c = c.lerp(Color(0.075, 0.05, 0.035), 1.0 - smoothstep(0.02, 0.15, absf(v - bed))); c = c.lerp(Color(0.12, 0.085, 0.06), 1.0 - smoothstep(0.02, 0.10, in_)); c.a = smoothstep(0.0, 0.035, in_); im.set_pixel(x, y, c)
		im.generate_mipmaps(); _pale = ImageTexture.create_from_image(im)
	return _pale

func cut(i: int, at: Vector3, from: Vector3, share: float) -> void:
	var c: Decal = _cuts.get(i); var out := Vector3(from.x - at.x, 0.0, from.z - at.z).normalized()
	if c == null:
		_at[i] = clampf(at.y - world.veg_pos(i).y, LOW, 1.3); at.y = world.veg_pos(i).y + _at[i]
		c = Decal.new(); c.texture_albedo = _cut_tex(); c.upper_fade = 0.05; c.lower_fade = 0.05; c.cull_mask = 1; add_child(c); _cuts[i] = c
		var x := Vector3.UP.cross(out).normalized(); c.global_transform = Transform3D(Basis(x, out, x.cross(out)), at); c.normal_fade = 0.25; c.distance_fade_enabled = true; c.distance_fade_begin = 30.0
	var k := clampf(share, 0.1, 1.0); c.size = Vector3(0.20 + 0.34 * k, 0.6, 0.06 + 0.15 * k)

func fell(i: int, dir: Vector3, done := Callable(), who := "player") -> void:
	var c = world.veg_circle.get(i); var r: float = c.r if c != null else 0.3; var base: Vector3 = world.veg_pos(i); var got: Array = world.nature.lift(i) if world.nature != null else []; var up: float = _at.get(i, LOW)
	if _cuts.has(i): _cuts[i].queue_free(); _cuts.erase(i)
	world.kill_veg(i); world.felled[i] = up
	if got.is_empty():
		if done.is_valid(): done.call(base + dir * 2.0)
		return
	var h: float = got[2]; var mat: ShaderMaterial = _cut_mat(got[3], base, up, 1.0); dir = _clear_way(base, dir, h)
	# it turns on the last wood that holds it: the far edge of the cut
	var hinge := dir * r * 0.75 + Vector3.UP * up; var piv := Node3D.new(); add_child(piv); piv.global_position = base + hinge
	var mi := MeshInstance3D.new(); mi.mesh = got[0]; mi.material_override = mat; mi.transform = Transform3D((got[1] as Transform3D).basis, -hinge); piv.add_child(mi)
	stump(i, up, r)
	Sfx.play("wood_break", {"pos": base + Vector3(0, 0.8, 0), "pitch": 0.8}); Sfx.play("amb_creak", {"pos": base + Vector3(0, 2.0, 0), "pitch": 0.7, "volume": 1.0})
	_down.append({"i": i, "node": piv, "mesh": mi, "mat": mat, "dir": dir, "h": h - up, "r": r, "th": 0.012, "om": 0.05, "end": _rest(base + hinge, dir, h - up), "hit": false, "slip": -0.22, "from": base + hinge, "lain": 0.0, "base": base, "done": done, "posts": [], "cells": [], "who": who})

## the same tree, cut through
func _cut_mat(m: ShaderMaterial, base: Vector3, up: float, part: float) -> ShaderMaterial:
	m.shader = preload("res://shaders/foliage_cut_leaf.gdshader") if m.shader.resource_path.ends_with("foliage_leaf.gdshader") else preload("res://shaders/foliage_cut.gdshader"); m.set_shader_parameter("root", Vector2(base.x, base.z)); m.set_shader_parameter("cut_at", up); m.set_shader_parameter("part", part)
	return m

## down where there is room for it: straight away from the axe if it can be, a little to either side otherwise
func _clear_way(base: Vector3, dir: Vector3, h: float) -> Vector3:
	dir.y = 0.0; dir = dir.normalized() if dir.length() > 0.01 else Vector3(1, 0, 0)
	for a in [0.0, 0.35, -0.35, 0.7, -0.7, 1.1, -1.1]:
		var d := dir.rotated(Vector3.UP, a); var hit: Dictionary = WorldData.raycast(base + Vector3(0, 1.6, 0) + d * 0.8, d, h * 0.8)
		if (hit.obj == null or not hit.obj is WorldData.Box) and not _somebody(base, d, h): return d
	return dir

## the living who are about: [[position, resident or null], ...]
func _living() -> Array:
	var game = world.get_parent(); var out: Array = []
	if game.get("player") != null: out.append([game.player.pos, null])
	var town = game.get("modules").get("sys_town") if game.get("modules") != null else null
	if town != null and town.people != null:
		for r in town.people.list:
			if not r.dead and not r.hidden: out.append([r.pos, r])
	return out

## is one of them standing where it would come down?
func _somebody(base: Vector3, d: Vector3, h: float) -> bool:
	for l in _living():
		var v := Vector2(l[0].x - base.x, l[0].z - base.z); var a := v.dot(Vector2(d.x, d.z))
		if a > 0.0 and a < h and absf(v.x * d.z - v.y * d.x) < 1.6: return true
	return false

## how far over it goes: to the lie of the land, or until it leans on a wall
func _rest(base: Vector3, dir: Vector3, h: float) -> float:
	var up := -1.2
	for k in [0.25, 0.45, 0.65, 0.85]:
		var q := base + dir * h * float(k); up = maxf(up, atan2(WorldData.height_at(q.x, q.z) + 0.25 - base.y, h * float(k)))
	var hit: Dictionary = WorldData.raycast(base + Vector3(0, 1.6, 0) + dir * 0.8, dir, h * 0.75)
	if hit.obj is WorldData.Box: up = maxf(up, atan2(float(hit.obj.max.y) - base.y, float(hit.t) + 0.8))
	return clampf(PI * 0.5 - up, 0.5, 2.0)

func _process(dt: float) -> void:
	_look -= dt
	if _look <= 0.0:                          # somebody may have laid a floor over a stump
		_look = 2.0
		for s in _stumps.values(): s[0].visible = WorldData.floor_at(s[1], s[2]).is_empty()
	for f in _down.duplicate(): _step(f, dt)

func _step(f: Dictionary, dt: float) -> void:
	var piv: Node3D = f.node; var ax := Vector3.UP.cross(f.dir).normalized()
	if f.th < f.end or absf(f.om) > 0.02:
		var n := maxi(1, ceili(dt / 0.008)); var h := dt / n
		for k in n:
			f.om += 1.5 * 9.81 / float(f.h) * sin(f.th) * h - f.om * absf(f.om) * 0.10 * h; f.th += f.om * h          # a falling pole, its crown held back by the air
			if f.th >= f.end:
				if not f.hit: f.hit = true; _landed(f)
				f.th = f.end; f.om = -f.om * 0.13 if f.om > 0.25 else 0.0
				if f.om == 0.0: break
		piv.basis = Basis(ax, f.th)
	if f.hit and f.slip < 1.0:                # off the stump and onto the ground
		var was: float = f.slip; f.slip = minf(1.0, f.slip + dt / 0.55)
		if f.slip > 0.0:
			if was <= 0.0:
				var to: Vector3 = f.base + f.dir * (float(f.r) * 1.6 + 0.30); to.y = WorldData.height_at(to.x, to.z) + 0.02; f.to = to; f.th0 = f.end; f.end = _rest(to, f.dir, f.h)
			var k: float = f.slip; piv.global_position = Vector3(lerpf(f.from.x, f.to.x, minf(1.0, k * 1.5)), lerpf(f.from.y, f.to.y, k * k), lerpf(f.from.z, f.to.z, minf(1.0, k * 1.5))); f.th = lerpf(f.th0, f.end, k * k); f.om = 0.0; piv.basis = Basis(ax, f.th)
			if k >= 1.0:
				Sfx.play("hit_wood", {"pos": f.to, "pitch": 0.5, "volume": 1.0})
				var g = world.get_parent()
				if g.get("fx") != null: g.fx.dust(f.to + Vector3(0, 0.2, 0))
	if f.hit:
		f.lain += dt; var k: float = clampf((f.lain - LIES) / GONE, 0.0, 1.0)
		if k > 0.0:
			var cam := get_viewport().get_camera_3d(); var d: float = cam.global_position.distance_to(f.mesh.global_position) if cam != null else 10.0; f.mat.set_shader_parameter("lod_out", Vector2(d - k, d - k + 1.0))
			if f.has("done") and f.done.is_valid(): f.done.call(f.base + f.dir * minf(f.h * 0.3, 3.0)); f.done = Callable()
		if k >= 1.0:
			for c in f.posts: WorldData.remove_circle(c)
			for at in f.cells: if WorldData.nav[at] == 255: WorldData.nav[at] = 0
			piv.queue_free(); _down.erase(f)

func _landed(f: Dictionary) -> void:
	var game = world.get_parent(); var far: float = f.h * 0.85; var mid: Vector3 = f.base + f.dir * f.h * 0.5
	Sfx.play("wood_break", {"pos": mid, "pitch": 0.62}); Sfx.play("zombie_bang", {"pos": mid, "pitch": 0.55, "volume": 1.0})
	if game.get("fx") != null:
		var a: Vector3 = f.base; var b: Vector3 = f.base + f.dir * far; a.y = WorldData.height_at(a.x, a.z) + 0.2; b.y = WorldData.height_at(b.x, b.z) + 0.2; game.fx.thump((a + b) * 0.5, b - a, far)
	var p = game.get("player")
	if p != null: p.cam_shake = maxf(p.cam_shake, 0.55 * clampf(1.0 - mid.distance_to(p.pos) / 30.0, 0.0, 1.0))
	if game.has_method("_noise"): game._noise(mid, 38.0)
	# under it
	var zs = game.get("zombies")
	if zs != null:
		for z in zs.list.duplicate():
			if String(z.state) == "dead": continue
			var v := Vector2(z.pos.x - f.base.x, z.pos.z - f.base.z); var d := Vector2(f.dir.x, f.dir.z); var a := v.dot(d)
			if a > 0.7 and a < far and absf(v.x * d.y - v.y * d.x) < 0.55 + f.r and absf(z.pos.y - f.base.y) < 3.0: zs.damage(z, 500.0, f.dir, {"head": false, "knock": 3.0, "by_player": f.who == "player"})
	# nobody walks through it while it lies there: whoever stands at it already is left room, whoever was on their way finds another
	var s: float = float(f.r) + 0.6; var who := _living(); var long := minf(far * 0.7, 12.0)
	while s < long:
		var q: Vector3 = f.base + f.dir * s; s += 0.42
		if who.any(func(l) -> bool: return Vector2(l[0].x - q.x, l[0].z - q.z).length() < 0.75): continue
		var c = WorldData.add_circle(q.x, q.z, 0.24, 0.6, null, false); c.kind = ""; f.posts.append(c)
		var at := clampi(int(floor(q.z + WorldData.HALF)), 0, WorldData.NAV_N - 1) * WorldData.NAV_N + clampi(int(floor(q.x + WorldData.HALF)), 0, WorldData.NAV_N - 1)
		if WorldData.nav[at] == 0: WorldData.nav[at] = 255; f.cells.append(at)
	var town = game.get("modules").get("sys_town") if game.get("modules") != null else null
	if town != null and town.ways != null and town.ways.ready:
		town.ways.finish_sync(); var mid2: Vector3 = f.base + f.dir * long * 0.5
		for l in who: if l[1] != null and Vector2(l[0].x - mid2.x, l[0].z - mid2.z).length() < long * 0.5 + 14.0: l[1].path = PackedVector3Array(); l[1].path_t = 0.0

## what is left of tree i, `up` high: its own foot, with the wood showing. Too high to step over, and it is in the way
func stump(i: int, up: float, r: float) -> void:
	if world.veg_kind(i) != "tree" or up <= 0.0 or _stumps.has(i) or world.nature == null: return
	var got: Array = world.nature.lift(i)
	if got.is_empty(): return
	var p: Vector3 = world.veg_pos(i); var m := MeshInstance3D.new(); m.mesh = _butt(got[0]); m.material_override = _cut_mat(got[3], p, up, -1.0); m.visibility_range_end = 90.0; add_child(m); m.global_transform = got[1]
	if world.nature.mats.size() < 400: world.nature.mats.append(m.material_override)          # rain and snow fall on it too
	var c = null
	if up > 0.5: c = WorldData.add_circle(p.x, p.z, r, up, i); c.kind = "stump"; c.y1 = p.y + up
	_stumps[i] = [m, p.x, p.z, c]

## chopped out, roots and all
func grub(i: int) -> void:
	var s = _stumps.get(i)
	if s == null: return
	if s[3] != null: WorldData.remove_circle(s[3])
	world.nature.mats.erase(s[0].material_override); s[0].queue_free(); _stumps.erase(i); world.felled[i] = 0.0

## the bottom couple of metres of a tree
static func _butt(mesh: Mesh) -> Mesh:
	if _butts.has(mesh): return _butts[mesh]
	var out := ArrayMesh.new()
	for s in mesh.get_surface_count():
		var a := mesh.surface_get_arrays(s); var v: PackedVector3Array = a[Mesh.ARRAY_VERTEX]; var ix: PackedInt32Array = a[Mesh.ARRAY_INDEX]; var map := {}; var keep := PackedInt32Array(); var ni := PackedInt32Array()
		for t in range(0, ix.size(), 3):
			if minf(v[ix[t]].y, minf(v[ix[t + 1]].y, v[ix[t + 2]].y)) > 2.2: continue
			for k in 3:
				var o := ix[t + k]
				if not map.has(o): map[o] = keep.size(); keep.append(o)
				ni.append(map[o])
		if ni.is_empty(): continue
		var b := []; b.resize(Mesh.ARRAY_MAX); b[Mesh.ARRAY_INDEX] = ni
		var pv := PackedVector3Array(); var pn := PackedVector3Array(); var pc := PackedColorArray(); var u1 := PackedVector2Array(); var u2 := PackedVector2Array()
		for o in keep:
			pv.append(v[o]); pn.append(a[Mesh.ARRAY_NORMAL][o]); pc.append(a[Mesh.ARRAY_COLOR][o]); u1.append(a[Mesh.ARRAY_TEX_UV][o]); u2.append(a[Mesh.ARRAY_TEX_UV2][o])
		b[Mesh.ARRAY_VERTEX] = pv; b[Mesh.ARRAY_NORMAL] = pn; b[Mesh.ARRAY_COLOR] = pc; b[Mesh.ARRAY_TEX_UV] = u1; b[Mesh.ARRAY_TEX_UV2] = u2
		out.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, b)
	_butts[mesh] = out; return out
