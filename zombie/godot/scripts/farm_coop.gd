extends Node
## The chicken coop: its model, its three hens, and the eggs. Owned by sys_farm.gd.
## Every twelve hours the hens eat up to three measures of grain, seed or cabbage out of the coop and lay as many eggs
## (one more when they had their fill). By day they wander and scratch around it; at dusk they walk up the ramp.

const U := preload("res://scripts/sys_util.gd")
const Bodies := preload("res://scripts/animal_bodies.gd")
const SIZE := Vector3(1.56, 1.62, 1.16)
const FEED := ["wheat", "corn", "seeds_wheat", "seeds_corn", "seeds_carrot", "seeds_hemp", "cabbage"]
const HENS := ["hen_red", "hen_white", "hen_speckled"]
const ROAM := 4.5
const FLOOR_Y := 0.46

class Hen:
	var body
	var pos := Vector3.ZERO
	var yaw := 0.0
	var state := "in"           # in (the coop), ramp_down, ramp_up, out, flee
	var t := 0.0
	var u := 0.0                # 0 at the foot of the ramp .. 1 in the doorway
	var goal := Vector2.ZERO
	var scared := 0.0
	var clip := "idle"
	var delay := 0.0
	var tries := 0

class Coop:
	var p: Dictionary
	var at := Vector3.ZERO
	var fwd := Vector3(0, 0, 1)
	var hens: Array = []
	var threat_t := 0.0

var farm
var list: Array = []
var bodies
var _day := -1.0
var _lay_min := -1.0

func _ready() -> void:
	bodies = Bodies.new(); bodies.name = "Hens"
	add_child(bodies)

func register(build) -> void:
	build.defs["chicken_coop"] = build.defs["chicken_coop"].duplicate()
	build.defs["chicken_coop"]["prop"] = "chicken_coop"
	build.prop_sizes["chicken_coop"] = {"size": [SIZE.x, SIZE.y, SIZE.z]}
	build._scenes["props/chicken_coop"] = scene()

# ------------------------------------------------------------------ the model
static var _scene: PackedScene = null
static func scene() -> PackedScene:
	if _scene != null: return _scene
	var root := Node3D.new(); root.name = "chicken_coop"
	var parts := {}
	var put := func(mat: String, c: Vector3, s: Vector3, rot := Vector3.ZERO, taper := 0.0) -> void:
		if not parts.has(mat): parts[mat] = SurfaceTool.new(); parts[mat].begin(Mesh.PRIMITIVE_TRIANGLES)
		_box(parts[mat], c, s, Basis.from_euler(rot), taper)
	var W := "m110_wood_tint_a07a50"; var L := "m309_wood_tint_b39c80"; var D := "m8_woodDark"; var R := "m373_roofShingle"; var K := "black"; var S := "straw"
	var hx := 0.64; var hz := 0.44; var y0 := FLOOR_Y; var y1 := 1.16; var ridge := 1.50
	for x in [-hx, hx]:
		for z in [-hz, hz]: put.call(D, Vector3(x, y1 / 2.0, z), Vector3(0.075, y1, 0.075))
	put.call(D, Vector3(0, y0 - 0.03, 0), Vector3(1.36, 0.06, 0.96))
	put.call(D, Vector3(0, 0.20, hz), Vector3(1.24, 0.05, 0.035)); put.call(D, Vector3(0, 0.20, -hz), Vector3(1.24, 0.05, 0.035))
	# board and batten walls: every plank its own, a hair apart and never quite alike
	var nb := 9
	for i in nb:
		var x := lerpf(-hx + 0.065, hx - 0.065, i / float(nb - 1)); var w := 1.15 / nb + 0.008; var jig := sin(i * 12.9) * 0.006
		var tall := lerpf(ridge, y1, absf(x) / 0.70) - 0.02
		for s in [-1.0, 1.0]:
			var z: float = s * (hz + 0.012 + jig * 0.5)
			var gap: bool = s > 0.0 and i >= 1 and i <= 2        # the doorway
			if gap: put.call(W, Vector3(x, (y0 + 0.40 + tall) / 2.0, z), Vector3(w, tall - y0 - 0.40, 0.022))
			elif s > 0.0 and i >= 5 and i <= 7: # the window
				put.call(W, Vector3(x, y0 + 0.13, z), Vector3(w, 0.26, 0.022)); put.call(W, Vector3(x, (y0 + 0.56 + tall) / 2.0, z), Vector3(w, tall - y0 - 0.56, 0.022))
			else: put.call(W if i % 3 else L, Vector3(x, (y0 + tall) / 2.0, z), Vector3(w, tall - y0, 0.022))
	for i in 6:
		var z := lerpf(-hz + 0.08, hz - 0.08, i / 5.0)
		for s in [-1.0, 1.0]: put.call(W if (i + int(s)) % 3 else L, Vector3(s * (hx + 0.012), (y0 + y1) / 2.0 - 0.01, z), Vector3(0.022, y1 - y0, 0.152))
	# inside is dark, with straw on the sill
	put.call(K, Vector3(0, 0.82, hz - 0.05), Vector3(1.20, 0.68, 0.01)); put.call(K, Vector3(0, y0 + 0.02, 0.2), Vector3(1.2, 0.02, 0.5))
	var dx := -0.415
	for q in [[dx - 0.165, 0.66, 0.045, 0.44], [dx + 0.165, 0.66, 0.045, 0.44]]: put.call(L, Vector3(q[0], q[1], hz + 0.032), Vector3(q[2], q[3], 0.03))
	put.call(L, Vector3(dx, 0.875, hz + 0.032), Vector3(0.38, 0.05, 0.03))
	put.call(D, Vector3(dx + 0.03, 1.00, hz + 0.045), Vector3(0.30, 0.20, 0.016))                                       # the hatch, slid up
	for k in 11: put.call(S, Vector3(dx + sin(k * 7.1) * 0.12, y0 + 0.012, hz - 0.02 + cos(k * 3.3) * 0.06), Vector3(0.012, 0.008, 0.16), Vector3(sin(k * 2.0) * 0.3, k * 1.3, 0))
	# the window: frame, bars and wire
	var wx := 0.28; var wy := y0 + 0.41
	for s in [-1.0, 1.0]:
		put.call(L, Vector3(wx + s * 0.225, wy, hz + 0.032), Vector3(0.045, 0.36, 0.03)); put.call(L, Vector3(wx, wy + s * 0.165, hz + 0.032), Vector3(0.49, 0.045, 0.03))
	for k in 7: put.call("wire", Vector3(wx - 0.18 + k * 0.06, wy, hz + 0.022), Vector3(0.0035, 0.32, 0.0035))
	for k in 5: put.call("wire", Vector3(wx, wy - 0.12 + k * 0.06, hz + 0.022), Vector3(0.42, 0.0035, 0.0035))
	# nest box on the side, with a sloping lid
	put.call(L, Vector3(hx + 0.115, y0 + 0.16, 0), Vector3(0.19, 0.30, 0.62)); put.call(R, Vector3(hx + 0.125, y0 + 0.345, 0), Vector3(0.27, 0.022, 0.70), Vector3(0, 0, -0.30))
	# roof
	var slope := atan2(ridge - y1, 0.70); var rl := 0.93
	for s in [-1.0, 1.0]:
		var c := Vector3(s * 0.40, (ridge + y1) / 2.0 + 0.055, 0)
		put.call(D, c - Vector3(0, 0.022, 0), Vector3(rl, 0.022, 1.12), Vector3(0, 0, -s * slope))
		for k in 5:                    # courses of shingles, each lying on the one below
			var q := (k - 2) / 5.0 * rl; put.call(R, c + Vector3(cos(slope) * q * s, -sin(slope) * q + 0.006, 0), Vector3(rl / 5.0 + 0.035, 0.012, 1.16), Vector3(0, 0, -s * (slope - 0.045)))
	put.call(D, Vector3(0, ridge + 0.085, 0), Vector3(0.12, 0.028, 1.18))
	# ramp with cleats
	var foot := Vector3(dx, 0.02, hz + 0.72); var head := Vector3(dx, y0 - 0.01, hz + 0.03); var mid := (foot + head) / 2.0; var tilt := atan2(head.y - foot.y, foot.z - head.z)
	put.call(W, mid, Vector3(0.25, 0.022, (foot - head).length()), Vector3(tilt, 0, 0))
	for k in 6: put.call(D, foot.lerp(head, (k + 0.6) / 6.4) + Vector3(0, 0.018, 0), Vector3(0.24, 0.016, 0.022), Vector3(tilt, 0, 0))
	# trough
	put.call(D, Vector3(0.36, 0.055, hz + 0.24), Vector3(0.52, 0.03, 0.15)); put.call(S, Vector3(0.36, 0.085, hz + 0.24), Vector3(0.47, 0.02, 0.10))
	for s in [-1.0, 1.0]: put.call(L, Vector3(0.36, 0.085, hz + 0.24 + s * 0.075), Vector3(0.52, 0.09, 0.018)); put.call(L, Vector3(0.36 + s * 0.255, 0.085, hz + 0.24), Vector3(0.018, 0.09, 0.15))
	var plain := {"black": [Color(0.012, 0.010, 0.008), 1.0, 0.0], "straw": [Color(0.62, 0.50, 0.24), 0.95, 0.0], "wire": [Color(0.45, 0.46, 0.46), 0.5, 0.6]}
	for m in parts:
		var st: SurfaceTool = parts[m]; st.generate_tangents()
		var mesh := st.commit(); var mi := MeshInstance3D.new(); var mat := StandardMaterial3D.new()
		if plain.has(m): mat.albedo_color = plain[m][0]; mat.roughness = plain[m][1]; mat.metallic = plain[m][2]
		else: mat.resource_name = m
		mesh.surface_set_material(0, mat); mi.mesh = mesh; mi.name = "p_" + String(m); root.add_child(mi); mi.owner = root
	_scene = PackedScene.new(); _scene.pack(root); root.free()
	return _scene

static func _box(st: SurfaceTool, c: Vector3, s: Vector3, b: Basis, _taper: float) -> void:
	var off := Vector2(fposmod(c.x * 3.7 + c.y * 1.9, 1.0), fposmod(c.z * 2.3 + c.x * 5.1, 1.0))
	for a in 3:
		for sg in [-1.0, 1.0]:
			var n := Vector3.ZERO; n[a] = sg
			var ua := (a + 1) % 3; var va := (a + 2) % 3
			if s[ua] > s[va]: var q := ua; ua = va; va = q                    # the grain runs along the board
			var u := Vector3.ZERO; u[ua] = s[ua] / 2.0; var v := Vector3.ZERO; v[va] = s[va] / 2.0
			var o := n * s[a] / 2.0; var pts := [o - u - v, o + u - v, o + u + v, o - u + v]; var uv := [Vector2(0, 0), Vector2(s[ua], 0), Vector2(s[ua], s[va]), Vector2(0, s[va])]
			var order := [0, 1, 2, 0, 2, 3]
			if u.cross(v).dot(n) > 0.0: order = [0, 2, 1, 0, 3, 2]
			for i in order:
				st.set_normal(b * n); st.set_uv(uv[i] + off); st.add_vertex(c + b * pts[i])

# ------------------------------------------------------------------ standing coops
func add(p: Dictionary) -> void:
	p["inv"] = Inventory.new(30.0)
	p["proc"] = 0.0
	var c := Coop.new(); c.p = p; c.at = Vector3(float(p.cx), float(p.y), float(p.cz)); c.fwd = Basis(Vector3.UP, int(p.rot) * PI / 2.0) * Vector3(0, 0, 1)
	for i in 3:
		var h := Hen.new(); h.body = bodies.add(HENS[i], {"scale": [1.0, 0.96, 1.04][i]}); h.delay = i * 1.6 + randf()
		h.pos = _ramp(c, 1.0); bodies.hide_body(h.body); c.hens.append(h)
	list.append(c)

func drop(p: Dictionary) -> void:
	for i in range(list.size() - 1, -1, -1):
		if int(list[i].p.id) == int(p.id):
			for h in list[i].hens: bodies.remove(h.body)
			list.remove_at(i)

## a point on the ramp: 0 its foot, 1 the doorway
func _ramp(c: Coop, u: float) -> Vector3:
	var side := Vector3(c.fwd.z, 0, -c.fwd.x); var f := c.at + side * -0.415 + c.fwd * lerpf(1.24, 0.44, u)
	var g := WorldData.ground_y(f.x, f.z, c.at.y + 0.3)
	return Vector3(f.x, lerpf(g, c.at.y + FLOOR_Y, smoothstep(0.05, 1.0, u)), f.z)

func tick(dt: float) -> void:
	var g = farm.game
	if _lay_min < 0.0 or g.game_min < _lay_min: _lay_min = g.game_min
	var h: float = (g.game_min - _lay_min) / 60.0
	if h > 0.2:
		_lay_min = g.game_min
		for c in list: _lay(c, h)
	if list.is_empty(): return
	var day: float = g.sky.daylight
	if absf(day - _day) > 0.02:
		_day = day
		for n in bodies.kinds:
			var k = bodies.kinds[n]
			k.node.material_override.set_shader_parameter("day", 0.12 + 0.88 * day)
			if k.fur_node != null: k.fur_node.material_override.set_shader_parameter("day", 0.12 + 0.88 * day)
	var P: Vector3 = g.player.pos
	for c in list:
		var d2: float = c.at.distance_squared_to(P)
		if d2 > 10000.0:
			for q in c.hens: bodies.hide_body(q.body)
			continue
		if d2 > 3600.0: continue
		_flock(c, dt, day, P)
	if g.get("cam") != null and g.cam != null: bodies.flush(g.cam.global_position)

func _lay(c: Coop, h: float) -> void:
	c.p.proc = float(c.p.proc) + h
	while float(c.p.proc) >= 12.0:
		c.p.proc = float(c.p.proc) - 12.0
		var fed := 0; var inv = c.p.inv
		for id in FEED:
			while fed < 3 and inv.count(id) > 0: inv.remove(id, 1); fed += 1
		if fed > 0: inv.add("egg", fed + (1 if fed == 3 else 0))

func _threat(c: Coop) -> Array:
	var out: Array = []; var g = farm.game
	if g.player.speed > 2.4 or g.loud_t > 0.0: out.append([g.player.pos, 3.4])
	elif g.player.speed > 0.3: out.append([g.player.pos, 1.0])
	if g.zombies != null:
		for z in g.zombies.list:
			if String(z.state) != "dead" and absf(z.pos.x - c.at.x) < 14.0 and absf(z.pos.z - c.at.z) < 14.0: out.append([z.pos, 4.5])
	var an = U.mod(g, "sys_animals")
	if an != null:
		var w = an.nearest(c.at, 14.0, "wolf")
		if w != null: out.append([w.pos, 8.0])
	return out

var _scares: Array = []
func _flock(c: Coop, dt: float, day: float, P: Vector3) -> void:
	var g = farm.game
	c.threat_t -= dt
	if c.threat_t <= 0.0:
		c.threat_t = 0.25; _scares = _threat(c)
		for h in c.hens:
			if h.state != "out" and h.state != "flee": continue
			for s in _scares:
				if h.pos.distance_to(s[0]) < float(s[1]):
					var away: Vector3 = h.pos - s[0]; var a := atan2(away.x, away.z) + randf_range(-0.7, 0.7)
					# rather round the coop than off into the woods
					if Vector2(h.pos.x - c.at.x, h.pos.z - c.at.z).length() > ROAM + 2.5: a = lerp_angle(a, atan2(c.at.x - h.pos.x, c.at.z - h.pos.z), 0.6)
					h.goal = Vector2(h.pos.x + sin(a) * 4.0, h.pos.z + cos(a) * 4.0); h.state = "flee"; h.t = randf_range(0.8, 1.6); h.tries = 0
					if h.scared <= 0.0 and h.pos.distance_to(P) < 25.0: Sfx.play("swing", {"pos": h.pos, "pitch": 1.9, "volume": 0.25})
					h.scared = 3.0; break
	var bed: bool = day < 0.22 or (farm.build != null and farm.build.raining() > 0.45)
	for h in c.hens:
		h.t -= dt; h.scared = maxf(0.0, h.scared - dt); var moved := 0.0; var was: Vector3 = h.pos; var B = bodies
		match h.state:
			"in":
				if bed: h.delay = randf_range(0.5, 6.0); continue
				h.delay -= dt
				if h.delay > 0.0 or _busy(c, h): continue
				h.state = "ramp_down"; h.u = 1.0; h.yaw = atan2(c.fwd.x, c.fwd.z); h.pos = _ramp(c, 1.0); was = h.pos; B.play(h.body, "walk", 0.0)
			"ramp_down", "ramp_up":
				var dn: bool = h.state == "ramp_down"
				h.u = clampf(h.u + (-0.42 if dn else 0.42) * dt, 0.0, 1.0); h.pos = _ramp(c, h.u)
				h.yaw = lerp_angle(h.yaw, atan2(c.fwd.x, c.fwd.z) + (0.0 if dn else PI), minf(1.0, dt * 8.0)); B.play(h.body, "walk", 0.15)
				moved = h.pos.distance_to(was)
				if dn and h.u <= 0.0: h.state = "out"; h.t = 0.0; h.goal = _somewhere(c)
				elif not dn and h.u >= 1.0: h.state = "in"; h.delay = randf_range(0.5, 6.0); B.hide_body(h.body); continue
			"flee":
				moved = _walk(c, h, dt, 2.7)
				B.play(h.body, "run", 0.08)
				if h.t <= 0.0: h.state = "out"; h.t = randf_range(0.4, 1.2); B.play(h.body, "idle", 0.15)
			_:
				if h.clip == "walk":
					if bed: var f := _ramp(c, 0.0); h.goal = Vector2(f.x, f.z)
					moved = _walk(c, h, dt, 0.62 if bed else 0.36)
					B.play(h.body, "walk", 0.2)
					var gap: float = Vector2(h.goal.x - h.pos.x, h.goal.y - h.pos.z).length()
					if bed and gap < 0.16 and not _busy(c, h): h.state = "ramp_up"; h.u = 0.0
					elif not bed and (gap < 0.12 or h.t <= 0.0): _rest(h)
				else:
					B.play(h.body, h.clip, 0.25)
					if h.t <= 0.0:
						if bed or randf() < 0.55: h.clip = "walk"; h.t = 12.0; h.tries = 0; h.goal = _somewhere(c)
						else: _rest(h)
		if h.state == "ramp_up" or h.state == "ramp_down": h.clip = "walk"
		_spread(c, h)
		B.step(h.body, dt, moved)
		B.place(h.body, h.pos, h.yaw)

func _rest(h: Hen) -> void:
	var r := randf(); h.clip = "peck" if r < 0.55 else ("scratch" if r < 0.75 else ("idle" if r < 0.92 else "sit"))
	h.t = randf_range(2.0, 5.0) if h.clip != "sit" else randf_range(6.0, 12.0)

func _busy(c: Coop, me: Hen) -> bool:
	for h in c.hens:
		if h != me and (h.state == "ramp_up" or h.state == "ramp_down"): return true
	return false

func _somewhere(c: Coop) -> Vector2:
	for i in 12:
		var a := atan2(c.fwd.x, c.fwd.z) + randf_range(-2.0, 2.0); var r := randf_range(1.6, ROAM); var x := c.at.x + sin(a) * r; var z := c.at.z + cos(a) * r
		if WorldData.water_depth(x, z) <= 0.0 and WorldData.floor_at(x, z).is_empty() and WorldData.query(x - 0.25, z - 0.25, x + 0.25, z + 0.25).is_empty(): return Vector2(x, z)
	var f := _ramp(c, 0.0)
	return Vector2(f.x, f.z)

## walk toward the goal: nothing gets walked through, no steps too high, no water. Returns how far it got.
func _walk(c: Coop, h: Hen, dt: float, sp: float) -> float:
	var to := h.goal - Vector2(h.pos.x, h.pos.z); var want := atan2(to.x, to.y); var e := angle_difference(h.yaw, want)
	h.yaw += clampf(e * 9.0, -7.0, 7.0) * dt
	var v := sp * (1.0 if absf(e) < 0.7 else 0.25) * minf(1.0, to.length() / 0.12 + 0.2)
	var n := h.pos + Vector3(sin(h.yaw), 0, cos(h.yaw)) * v * dt
	var r: Dictionary = WorldData.resolve(Vector3(n.x, h.pos.y, n.z), 0.15, 0.34, 0.2); var q: Vector3 = r.pos
	var gy := WorldData.ground_y(q.x, q.z, h.pos.y + 0.6); var edge := WorldData.ground_y(q.x + sin(h.yaw) * 0.15, q.z + cos(h.yaw) * 0.15, h.pos.y + 0.6)
	if WorldData.water_depth(q.x, q.z) > 0.0 or absf(gy - h.pos.y) > 0.25 or edge - gy > 0.25 or not WorldData.in_bounds(q.x, q.z): r["hit"] = true; q = h.pos
	else: q.y = lerpf(h.pos.y, gy, minf(1.0, dt * 14.0)) if absf(gy - h.pos.y) > 0.01 else gy
	if bool(r.hit):                  # something in the way: try to go round it, then somewhere else
		h.tries += 1
		if h.tries % 12 == 1:
			var a := h.yaw + (1.3 if (h.tries / 12) % 2 == 0 else -1.3)
			if h.state == "flee" or h.tries < 40: h.goal = Vector2(q.x + sin(a) * 1.2, q.z + cos(a) * 1.2)
			else: h.goal = _somewhere(c); h.tries = 0
	var gone := Vector2(q.x - h.pos.x, q.z - h.pos.z).length()
	h.pos = q
	return gone

func _spread(c: Coop, h: Hen) -> void:
	if h.state != "out" and h.state != "flee": return
	for o in c.hens:
		if o == h or (o.state != "out" and o.state != "flee"): continue
		var d := Vector2(h.pos.x - o.pos.x, h.pos.z - o.pos.z); var l := d.length()
		if l < 0.34:
			d = d / l if l > 0.001 else Vector2(1, 0); var n: Vector3 = h.pos + Vector3(d.x, 0, d.y) * (0.34 - l) * 0.2
			var r: Dictionary = WorldData.resolve(n, 0.15, 0.34, 0.2)
			if not bool(r.hit) and WorldData.water_depth(n.x, n.z) <= 0.0 and absf(WorldData.ground_y(n.x, n.z, h.pos.y + 0.6) - h.pos.y) < 0.12: h.pos.x = n.x; h.pos.z = n.z

# ------------------------------------------------------------------ eggs
func interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	var best: Coop = null; var bt := reach
	for c in list:
		if c.at.distance_squared_to(farm.game.player.pos) > 16.0: continue
		var hf: Vector3 = c.p.half
		var t := U.ray_box(eye, fwd, c.at + Vector3(-hf.x - 0.02, 0, -hf.z - 0.02), c.at + Vector3(hf.x + 0.02, hf.y * 2.0, hf.z + 0.02), reach)
		if t < bt and t <= wall_t + 0.3: bt = t; best = c
	if best == null: return {}
	var p := best.p; var inv = p.inv
	if farm.build._hammer_in_hand() and float(p.hp) < float(p.max_hp) - 1.0: return {}
	var eggs: int = inv.count("egg")
	if eggs > 0:
		return {"t": bt, "prompt": "[E]  Take %d egg%s  ·  %s" % [eggs, "" if eggs == 1 else "s", _feed_text(p)], "act": func() -> void:
			var k: int = inv.count("egg")
			if k > 0: inv.remove("egg", k); farm.game.give_or_drop("egg", k); Sfx.play("pickup"); farm.game.player.gain_xp("farming", 2.0, farm.game.game_min); farm.game.hud.refresh()}
	return {"t": bt, "prompt": "[E]  Open the chicken coop  ·  " + _feed_text(p), "act": func() -> void:
		Input.mouse_mode = Input.MOUSE_MODE_VISIBLE
		farm.game.hud.open_inventory({"label": "Chicken Coop", "inv": inv, "ref": p})}

func _feed_text(p: Dictionary) -> String:
	var n := 0
	for id in FEED: n += p.inv.count(id)
	return "no feed: they want grain or seeds" if n == 0 else "eggs in %.1f h  ·  feed for %s" % [maxf(0.0, 12.0 - float(p.proc)), "%d day%s" % [ceili(n / 6.0), "" if n <= 6 else "s"]]
