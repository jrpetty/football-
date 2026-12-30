extends Node3D
## The electrics of the valley: a lamp in every room and the switch by its door, the breaker box outside, streetlights,
## and the curtains, which show from the street whether a light is burning behind them.
##   lamps[i]   {b, pos, on, sw (switch position), n (the way the switch faces), win: [curtain indices]}
##   curtains[i] {w (the world's window), b, shut 0..1, want, lamp, gone}
## Only a dozen real lights exist; they go to whichever lamps are nearest. The rest glow.

const LAMP_COL := Color(1.0, 0.78, 0.5)
const STREET_COL := Color(1.0, 0.66, 0.34)
const POOL := 11

var home
var game
var lamps: Array = []
var streets: Array = []
var curtains: Array = []
var breakers: Dictionary = {}      # building id -> {pos, n, off}
var by_window: Dictionary = {}     # window id -> curtain index
var _pool: Array = []
var _lamp_mm: MultiMesh
var _street_mm: MultiMesh
var _switch_mm: MultiMesh
var _switch_off: MultiMesh
var _dome: ShaderMaterial
var _curtain_mm: MultiMesh
var _glow: ShaderMaterial
var _street_glow: ShaderMaterial
var _curtain_mat: ShaderMaterial
var _moving: Array = []
var _t := 0.0
var _dark := false
var _dirty := true
var _grid := 1.0

const GLOW := "shader_type spatial;
render_mode diffuse_burley, specular_schlick_ggx;
uniform vec3 body : source_color = vec3(0.82, 0.8, 0.74);
uniform float flick = 1.0;
varying vec4 c;
void vertex() { c = INSTANCE_CUSTOM; }
void fragment() {
	ALBEDO = body; ROUGHNESS = 0.35;
	EMISSION = c.rgb * c.a * flick;
}"

const CLOTH := "shader_type spatial;
render_mode cull_disabled, diffuse_burley, specular_schlick_ggx;
uniform sampler2D weave : source_color, repeat_enable, filter_linear_mipmap_anisotropic;
uniform sampler2D weave_n : hint_normal, repeat_enable, filter_linear_mipmap_anisotropic;
uniform float flick = 1.0;
varying vec4 c;
varying float rod;
varying float fold;
void vertex() {
	c = INSTANCE_CUSTOM;
	rod = COLOR.r;
	float side = sign(VERTEX.x + 0.00001);
	float u = abs(VERTEX.x) * 2.0;                       // 0 in the middle, 1 at the outer end
	float shut = c.r;
	float x_open = side * 0.5 * (1.0 - (1.0 - u) * 0.22);
	float drop = UV.y;                                   // 0 at the rail, 1 at the hem
	float amp = mix(0.045, 0.022, shut) * (0.55 + 0.45 * drop);
	float ph = u * mix(34.0, 30.0, shut) + c.b * 40.0 + side;
	fold = sin(ph);
	if (rod < 0.5) {
		VERTEX.x = mix(x_open, VERTEX.x, shut);
		VERTEX.z += fold * amp + sin(TIME * 0.6 + c.b * 50.0 + VERTEX.x * 3.0) * 0.006 * drop;
		VERTEX.y -= (1.0 - drop) * abs(fold) * 0.012;
		NORMAL = normalize(vec3(-cos(ph) * amp * mix(140.0, 34.0, shut), 0.0, 1.0));
		TANGENT = vec3(1.0, 0.0, 0.0); BINORMAL = vec3(0.0, 1.0, 0.0);
	}
}
void fragment() {
	if (rod > 0.5) { ALBEDO = vec3(0.09, 0.07, 0.05); ROUGHNESS = 0.4; METALLIC = 0.6; }
	else {
		vec2 uv = UV * vec2(2.6, 3.4);
		vec3 w = texture(weave, uv).rgb;
		float k = fract(c.b * 7.31);
		vec3 dye = k < 0.2 ? vec3(0.62, 0.55, 0.42) : (k < 0.4 ? vec3(0.36, 0.42, 0.36) : (k < 0.6 ? vec3(0.45, 0.24, 0.19) : (k < 0.8 ? vec3(0.3, 0.36, 0.46) : vec3(0.72, 0.68, 0.6))));
		float lum = dot(w, vec3(0.333));
		float stain = smoothstep(0.55, 1.0, UV.y + (texture(weave, UV * 0.21 + c.b).g - 0.5) * 0.7);
		ALBEDO = dye * (0.55 + lum * 0.9) * mix(1.0, 0.62, stain) * (0.86 + 0.14 * fold);
		ROUGHNESS = 0.95; SPECULAR = 0.15;
		NORMAL_MAP = texture(weave_n, uv).rgb; NORMAL_MAP_DEPTH = 0.7;
		BACKLIGHT = dye * 0.55;
		// a hole or two where moths and years have been
		float hole = texture(weave, UV * vec2(0.33, 0.27) + c.b * 3.0).r;
		if (c.a > 0.5 && UV.y > 0.3 && hole < 0.1) { discard; }
		vec3 warm = vec3(1.0, 0.62, 0.3) * dye * 1.7;
		EMISSION = warm * c.g * flick * (0.75 + 0.25 * fold) * (0.7 + 0.5 * (1.0 - UV.y));
	}
}"

func setup() -> void:
	_glow = _mat(GLOW); _street_glow = _mat(GLOW); _curtain_mat = _mat(CLOTH)
	var tex := "res://assets/home/linen_a.webp"
	if ResourceLoader.exists(tex):
		_curtain_mat.set_shader_parameter("weave", load(tex)); _curtain_mat.set_shader_parameter("weave_n", load("res://assets/home/linen_n.webp"))
	_find_lamps(); _find_curtains(); _find_streets()
	home.dress.setup(); home.dress.lamps_into(lamps)
	_build()
	for i in POOL:
		var l := OmniLight3D.new(); l.visible = false; l.light_energy = 0.0; l.omni_shadow_mode = OmniLight3D.SHADOW_CUBE
		l.shadow_bias = 0.06; l.distance_fade_enabled = true; l.distance_fade_begin = 42.0; l.distance_fade_length = 20.0
		add_child(l); _pool.append({"l": l, "src": null, "want": 0.0})

func _mat(code: String) -> ShaderMaterial:
	var sh := Shader.new(); sh.code = code
	var m := ShaderMaterial.new(); m.shader = sh
	return m

static func hash1(x: float) -> float:
	return fposmod(sin(x * 12.9898) * 43758.5453, 1.0)

# ------------------------------------------------------------------ where things go
## A bare bit of wall beside a door: `side` picks the hand, `n` the face. Zero when there is a window, a corner or
## another door in the way.
func wall_spot(d: Dictionary, side: float, off: float, n: Vector3, up: float, half := 0.09) -> Vector3:
	var dd: Dictionary = d.data
	var ax := Vector3(1, 0, 0) if String(dd.axis) == "x" else Vector3(0, 0, 1)
	var at := Vector3(float(dd.cx), float(dd.y) + up, float(dd.cz)) + ax * side * (float(dd.width) * 0.5 + off)
	for b in WorldData.query(at.x - 0.3, at.z - 0.3, at.x + 0.3, at.z + 0.3):
		if not (b is WorldData.Box) or String(b.tag) != "wall": continue
		if b.max.y < at.y + 0.25 or b.min.y > at.y - 0.25: continue
		var lo: float = b.min.x if ax.x > 0.5 else b.min.z
		var hi: float = b.max.x if ax.x > 0.5 else b.max.z
		var a: float = at.x if ax.x > 0.5 else at.z
		var wide: float = hi - lo
		var thick: float = (b.max.z - b.min.z) if ax.x > 0.5 else (b.max.x - b.min.x)
		if wide < thick or a - half < lo or a + half > hi: continue
		return at + n * (thick * 0.5)
	return Vector3.ZERO

func _find_lamps() -> void:
	var doors_of := {}
	for id in game.world.doors:
		var d: Dictionary = game.world.doors[id]
		var b := int(d.data.building)
		if not doors_of.has(b): doors_of[b] = []
		doors_of[b].append(d)
	for id in game.world.buildings:
		var bd: Dictionary = game.world.buildings[id].data
		var c := Vector3(float(bd.x), 0.0, float(bd.z))
		for lp in bd.get("lamps", []):
			var pos := Vector3(float(lp[0]), float(bd.ceilY), float(lp[2]))
			var home_like: bool = String(bd.kind) in ["house", "house_l", "cabin"]
			var i := lamps.size()
			var lamp := {"b": int(id), "pos": pos, "on": hash1(i * 1.37 + id) < (0.34 if home_like else 0.8), "sw": Vector3.ZERO, "n": Vector3.ZERO, "win": []}
			if String(bd.kind) == "barn": lamp.on = false
			# the switch: beside the nearest door that has a bare bit of wall facing this room
			var ds: Array = doors_of.get(int(id), []).duplicate()
			ds.sort_custom(func(p, q) -> bool: return Vector2(p.data.cx - pos.x, p.data.cz - pos.z).length_squared() < Vector2(q.data.cx - pos.x, q.data.cz - pos.z).length_squared())
			for d in ds:
				var n := Vector3(0, 0, signf(pos.z - float(d.data.cz))) if String(d.data.axis) == "x" else Vector3(signf(pos.x - float(d.data.cx)), 0, 0)
				for off in [0.24, 0.42]:
					for side in [1.0, -1.0]:
						var at := wall_spot(d, side, off, n, 1.18)
						if at == Vector3.ZERO: continue
						if lamps.any(func(o) -> bool: return o.sw.distance_squared_to(at) < 0.03): continue
						if WorldData.blocked(at + n * 0.2, Vector3(pos.x, at.y, pos.z)): continue
						lamp.sw = at; lamp.n = n; break
					if lamp.sw != Vector3.ZERO: break
				if lamp.sw != Vector3.ZERO: break
			if lamp.sw == Vector3.ZERO: _switch_on_wall(lamp, float(bd.floorY) + 1.18)
			lamps.append(lamp)
		# the breaker box, outside by the front door
		for d in doors_of.get(int(id), []):
			var out := Vector3(0, 0, signf(float(d.data.cz) - c.z)) if String(d.data.axis) == "x" else Vector3(signf(float(d.data.cx) - c.x), 0, 0)
			var edge: float = absf(float(d.data.cz) - c.z) - float(bd.d) * 0.5 if String(d.data.axis) == "x" else absf(float(d.data.cx) - c.x) - float(bd.w) * 0.5
			if absf(edge) > 0.4: continue
			for q in [[1.0, 0.62], [-1.0, 0.62], [1.0, 0.95], [-1.0, 0.95]]:
				var at2 := wall_spot(d, q[0], q[1], out, 1.35, 0.2)
				if at2 != Vector3.ZERO:
					breakers[int(id)] = {"pos": at2, "n": out, "off": false}; break
			if breakers.has(int(id)): break

## a room without a door of its own: the switch goes on the nearest bare wall
func _switch_on_wall(lamp: Dictionary, y: float) -> void:
	var best := INF
	for dir in [Vector3.RIGHT, Vector3.LEFT, Vector3.BACK, Vector3.FORWARD]:
		var along := Vector3(dir.z, 0, dir.x)
		for off in [0.0, 0.7, -0.7, 1.4, -1.4]:
			var from: Vector3 = Vector3(lamp.pos.x, y, lamp.pos.z) + along * off
			var hit: Dictionary = WorldData.raycast(from, dir, 9.0)
			if hit.obj == null or not (hit.obj is WorldData.Box) or String(hit.obj.tag) != "wall" or float(hit.t) >= best or float(hit.t) < 0.4: continue
			var at: Vector3 = from + dir * float(hit.t)
			var o = hit.obj; var a: float = at.dot(along.abs())
			if o.max.y < y + 0.25 or o.min.y > y - 0.25 or a - 0.12 < o.min.dot(along.abs()) or a + 0.12 > o.max.dot(along.abs()): continue
			best = float(hit.t); lamp.sw = at; lamp.n = -dir

func _find_curtains() -> void:
	for id in game.world.windows:
		var w: Dictionary = game.world.windows[id]
		var b := int(w.data.building)
		var bd: Dictionary = game.world.buildings[b].data
		if not (String(bd.kind) in ["house", "house_l", "cabin", "clinic"]) or w.box == null: continue
		var x_axis := String(w.data.axis) == "x"
		var c := Vector3(float(w.data.cx), float(bd.floorY) + 2.3, float(w.data.cz))
		var n := Vector3(0, 0, signf(float(bd.z) - c.z)) if x_axis else Vector3(signf(float(bd.x) - c.x), 0, 0)
		var best := -1; var bd2 := INF
		for i in lamps.size():
			if int(lamps[i].b) != b: continue
			var q := Vector2(lamps[i].pos.x - (c.x + n.x), lamps[i].pos.z - (c.z + n.z)).length_squared()
			if q < bd2: bd2 = q; best = i
		var h := hash1(float(id) * 0.731)
		var shut := 1.0 if h < 0.55 else 0.0
		by_window[int(id)] = curtains.size()
		if best >= 0: lamps[best].win.append(curtains.size())
		curtains.append({"w": w, "b": b, "at": c + n * 0.2, "n": n, "shut": shut, "want": shut, "lamp": best, "hue": hash1(float(b) * 3.17 + floorf(h * 2.0)), "torn": 1.0 if hash1(float(id) * 2.13) < 0.3 else 0.0, "gone": false})

func _find_streets() -> void:
	for f in home.fixtures:
		if f.kind != "streetlight": continue
		var h := hash1(f.i * 0.917)
		streets.append({"pos": f.pos + f.basis * Vector3(0, 7.86, 1.62), "basis": f.basis, "dead": h < 0.22, "bad": h > 0.88, "seed": h * 40.0})

# ------------------------------------------------------------------ meshes
static func boxes(list: Array) -> ArrayMesh:
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	for e in list:
		var c: Vector3 = e[0]; var s: Vector3 = e[1] * 0.5; var col: Color = e[2]
		for f in [[Vector3.RIGHT, Vector3.UP], [Vector3.LEFT, Vector3.UP], [Vector3.UP, Vector3.BACK], [Vector3.DOWN, Vector3.BACK], [Vector3.BACK, Vector3.UP], [Vector3.FORWARD, Vector3.UP]]:
			var n: Vector3 = f[0]; var u: Vector3 = f[1]; var r: Vector3 = u.cross(n)
			var o := c + n * absf(n.dot(s)); var uu := u * absf(u.dot(s)); var rr := r * absf(r.dot(s))
			var q := [o - rr - uu, o + rr - uu, o + rr + uu, o - rr + uu]
			for k in [0, 2, 1, 0, 3, 2]:
				st.set_color(col); st.set_normal(n); st.set_uv(Vector2.ZERO); st.add_vertex(q[k])
	return st.commit()

func _curtain_mesh() -> ArrayMesh:
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	var n := 56; var m := 5; var top := 0.0; var tall := 1.5
	for j in m + 1:
		for i in n + 1:
			var u := float(i) / n; var v := float(j) / m
			st.set_color(Color(0, 0, 0)); st.set_normal(Vector3.BACK); st.set_tangent(Plane(1, 0, 0, 1)); st.set_uv(Vector2(u, v))
			st.add_vertex(Vector3(u - 0.5, top - v * tall, 0.0))
	for j in m:
		for i in n:
			if i == n / 2 - 1 and false: continue
			var a := j * (n + 1) + i
			for k in [a, a + 1, a + n + 1, a + 1, a + n + 2, a + n + 1]: st.add_index(k)
	var out := st.commit()
	# the rail, in the same surface so that a window is one instance
	var rail := boxes([[Vector3(0, 0.02, 0), Vector3(1.12, 0.024, 0.024), Color(1, 0, 0)], [Vector3(-0.57, 0.02, 0), Vector3(0.04, 0.045, 0.045), Color(1, 0, 0)], [Vector3(0.57, 0.02, 0), Vector3(0.04, 0.045, 0.045), Color(1, 0, 0)]])
	var both := SurfaceTool.new()
	both.append_from(out, 0, Transform3D.IDENTITY)
	both.append_from(rail, 0, Transform3D.IDENTITY)
	both.generate_tangents()
	return both.commit()

func _multi(mesh: Mesh, xforms: Array, mat: Material, custom: bool, far: float, shadow := false) -> MultiMesh:
	var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_custom_data = custom
	mm.mesh = mesh; mm.instance_count = xforms.size()
	for i in xforms.size(): mm.set_instance_transform(i, xforms[i])
	var n := MultiMeshInstance3D.new(); n.multimesh = mm
	if mat != null: n.material_override = mat
	n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_ON if shadow else GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(n)
	return mm

static func facing(n: Vector3) -> Basis:
	return Basis(Vector3.UP.cross(n), Vector3.UP, n)

const DOME := "shader_type spatial;
render_mode diffuse_burley, specular_schlick_ggx;
uniform sampler2D tex_a : source_color, filter_linear_mipmap_anisotropic;
uniform sampler2D tex_n : hint_normal, filter_linear_mipmap_anisotropic;
uniform float flick = 1.0;
varying vec4 c;
varying float bowl;
void vertex() { c = INSTANCE_CUSTOM; bowl = smoothstep(-0.045, -0.052, VERTEX.y); }
void fragment() {
	ALBEDO = texture(tex_a, UV).rgb; NORMAL_MAP = texture(tex_n, UV).rgb; ROUGHNESS = 0.34;
	EMISSION = c.rgb * c.a * flick * (bowl * (0.55 + 0.45 * NORMAL.z) + 0.03);
}"

## the one mesh of a small thing, dressed
func _mesh_of(k: String) -> Mesh:
	var n: Node = (load("res://assets/models/props/%s.glb" % k) as PackedScene).instantiate(); Mats.apply(n)
	var m: Mesh = null
	for q in n.find_children("*", "MeshInstance3D", true, false): m = q.mesh; break
	n.free(); return m

const NOWHERE := Transform3D(Basis(Vector3(0.001, 0, 0), Vector3(0, 0.001, 0), Vector3(0, 0, 0.001)), Vector3(0, -200, 0))

func _build() -> void:
	var xs: Array = []
	for l in lamps: xs.append(NOWHERE if l.has("table") else Transform3D(Basis.IDENTITY, l.pos))
	_dome = _mat(DOME); _dome.set_shader_parameter("tex_a", Mats.tex("obj/prop_ceiling_light_a.webp")); _dome.set_shader_parameter("tex_n", Mats.tex("obj/prop_ceiling_light_n.webp"))
	_lamp_mm = _multi(_mesh_of("ceiling_light"), xs, _dome, true, 60.0)
	xs = []
	for l in lamps: xs.append(NOWHERE)
	_switch_mm = _multi(_mesh_of("light_switch_open"), xs, null, false, 18.0); _switch_off = _multi(_mesh_of("light_switch"), xs, null, false, 18.0)
	xs = []
	for l in lamps:
		if l.sw != Vector3.ZERO and not l.has("table") and hash1(l.sw.x * 1.3 + l.sw.z) < 0.7: xs.append(Transform3D(facing(l.n), l.sw - Vector3(0, 0.86, 0)))
	_multi(_mesh_of("wall_socket"), xs, null, false, 14.0)
	xs = []
	for b in breakers: xs.append(Transform3D(facing(breakers[b].n), breakers[b].pos))
	_multi(_mesh_of("breaker_box"), xs, null, false, 40.0, true)
	xs = []
	for s in streets: xs.append(Transform3D(s.basis, s.pos))
	_street_mm = _multi(boxes([[Vector3.ZERO, Vector3(0.2, 0.03, 0.42), Color.WHITE]]), xs, _street_glow, true, 300.0)
	xs = []
	for c in curtains: xs.append(_curtain_xform(c))
	_curtain_mm = _multi(_curtain_mesh(), xs, _curtain_mat, true, 150.0)
	refresh()

func _curtain_xform(c: Dictionary) -> Transform3D:
	if c.gone: return Transform3D(Basis.IDENTITY.scaled(Vector3.ONE * 0.001), Vector3(0, -200, 0))
	return Transform3D(facing(c.n) * Basis.from_scale(Vector3(1.34, 1.0, 1.0)), c.at)

# ------------------------------------------------------------------ state
func lamp_lit(i: int) -> bool:
	return lamps[i].on and home.powered(int(lamps[i].b))

## writes every instance's glow and switch position; called when something changed
func refresh() -> void:
	_dirty = false
	for i in lamps.size():
		var lit := lamp_lit(i)
		_lamp_mm.set_instance_custom_data(i, Color(LAMP_COL.r, LAMP_COL.g, LAMP_COL.b, 5.0 if lit else 0.0))
		var l: Dictionary = lamps[i]
		if l.has("table"): home.dress.lit(l.table, lit)
		elif l.sw != Vector3.ZERO:
			var at := Transform3D(facing(l.n), l.sw)
			_switch_mm.set_instance_transform(i, at if l.on else NOWHERE); _switch_off.set_instance_transform(i, NOWHERE if l.on else at)
	for i in curtains.size(): _curtain(i)
	for i in streets.size():
		var s: Dictionary = streets[i]
		_street_mm.set_instance_custom_data(i, Color(STREET_COL.r, STREET_COL.g, STREET_COL.b, 7.0 if street_lit(s) else 0.0))

func street_lit(s: Dictionary) -> bool:
	return _dark and home.grid_on and not s.dead

func _curtain(i: int) -> void:
	var c: Dictionary = curtains[i]
	var lit := 0.0
	if int(c.lamp) >= 0 and _dark and lamp_lit(int(c.lamp)): lit = 1.0
	_curtain_mm.set_instance_custom_data(i, Color(float(c.shut), lit, float(c.hue), float(c.torn)))

func toggle(i: int) -> void:
	lamps[i].on = not lamps[i].on
	_dirty = true; _t = 1.0

func draw_curtain(i: int, shut: bool) -> void:
	curtains[i].want = 1.0 if shut else 0.0
	if not _moving.has(i): _moving.append(i)

func pull_down(i: int) -> void:
	curtains[i].gone = true; _curtain_mm.set_instance_transform(i, _curtain_xform(curtains[i]))

func changed() -> void: _dirty = true

## how brightly the spot is lit by lamps and streetlights, 0..1: the dead see you standing in the light
func light_at(p: Vector3) -> float:
	var k := 0.0
	for s in _pool:
		if s.src != null and s.l.visible:
			k = maxf(k, (1.0 - p.distance_to(s.l.position) / float(s.l.omni_range)) * (1.0 if s.want > 0.0 else 0.0))
	return clampf(k * 1.6, 0.0, 1.0)

## the lamp of the room the point is in (the nearest one of that building), -1 for none
func lamp_near(b: int, p: Vector3) -> int:
	var best := -1; var d := INF
	for i in lamps.size():
		if int(lamps[i].b) != b: continue
		var q := Vector2(lamps[i].pos.x - p.x, lamps[i].pos.z - p.z).length_squared()
		if q < d: d = q; best = i
	return best

# ------------------------------------------------------------------ frame
func update(dt: float) -> void:
	var dark: bool = game.sky.daylight < 0.3
	if dark != _dark:
		_dark = dark; _dirty = true
	if _dirty: refresh()
	_grid = home.grid_level()
	_glow.set_shader_parameter("flick", _grid); _dome.set_shader_parameter("flick", _grid); _curtain_mat.set_shader_parameter("flick", _grid); _street_glow.set_shader_parameter("flick", _grid)
	for k in range(_moving.size() - 1, -1, -1):
		var c: Dictionary = curtains[_moving[k]]
		c.shut = move_toward(float(c.shut), float(c.want), dt * 1.7)
		_curtain(_moving[k])
		if c.shut == c.want: _moving.remove_at(k)
	_t += dt
	if _t > 0.25:
		_t = 0.0; _assign()
	var now: float = game.time
	for s in _pool:
		var l: OmniLight3D = s.l
		if s.src == null and not l.visible: continue
		var e: float = float(s.want) * (_grid if not s.get("own", false) else 1.0)
		if s.src != null and s.src.get("bad", false):
			e *= 1.0 if sin(now * 13.0 + float(s.src.seed)) + sin(now * 37.0) * 0.6 > -0.4 else 0.12
		l.light_energy = move_toward(l.light_energy, e, dt * 14.0)
		if s.want <= 0.0 and l.light_energy <= 0.01:
			l.visible = false; s.src = null

func _assign() -> void:
	var p: Vector3 = game.player.pos
	var want: Array = []
	for i in lamps.size():
		var l: Dictionary = lamps[i]
		if not l.on: continue
		var d := p.distance_squared_to(l.pos)
		if d < 1100.0 and home.powered(int(l.b)): want.append([d, l, l.pos - Vector3(0, 0.28, 0), LAMP_COL, float(l.get("e", 1.9)), float(l.get("r", 7.5)), false])
	if _dark and home.grid_on:
		for s in streets:
			if s.dead: continue
			var d2 := p.distance_squared_to(s.pos)
			if d2 < 4200.0: want.append([d2 * 0.7, s, s.pos - Vector3(0, 0.3, 0), STREET_COL, 11.0, 21.0, false])
	for x in home.extra_lights(): want.append([p.distance_squared_to(x.pos), x, x.pos, x.col, x.energy, x.range, true])
	want.sort_custom(func(a, b) -> bool: return a[0] < b[0])
	if want.size() > POOL: want.resize(POOL)
	var free: Array = []
	for s in _pool:
		var keep = null
		for w in want:
			if s.src != null and is_same(w[1], s.src): keep = w; break
		if keep != null: want.erase(keep); _aim(s, keep)
		else:
			s.want = 0.0
			if s.src == null or not s.l.visible: free.append(s)
	for w in want:
		if free.is_empty(): break
		var s2: Dictionary = free.pop_back()
		s2.src = w[1]; s2.l.position = w[2]; s2.l.visible = true; s2.l.light_energy = 0.0
		_aim(s2, w)
	# only the lamps close by cast shadows, and only when shadows are set high enough
	var lvl := int(float(Settings.v("shadow_quality")))
	for s in _pool:
		if s.src != null: s.l.shadow_enabled = lvl >= 2 and s.l.position.distance_squared_to(p) < (90.0 if lvl == 2 else 200.0)

func _aim(s: Dictionary, w: Array) -> void:
	s.want = w[4]; s.own = w[6]
	s.l.light_color = w[3]; s.l.omni_range = w[5]; s.l.omni_attenuation = 1.1

func save() -> Dictionary:
	var on: Array = []; var shut: Array = []; var gone: Array = []; var off: Array = []
	for l in lamps: on.append(1 if l.on else 0)
	for i in curtains.size():
		shut.append(int(curtains[i].want))
		if curtains[i].gone: gone.append(i)
	for b in breakers:
		if breakers[b].off: off.append(b)
	return {"on": on, "shut": shut, "gone": gone, "off": off}

func restore(o: Dictionary) -> void:
	var on: Array = o.get("on", []); var shut: Array = o.get("shut", [])
	for i in mini(on.size(), lamps.size()): lamps[i].on = int(on[i]) == 1
	for i in mini(shut.size(), curtains.size()):
		curtains[i].want = float(shut[i]); curtains[i].shut = float(shut[i])
	for i in o.get("gone", []): pull_down(int(i))
	for b in o.get("off", []):
		if breakers.has(int(b)): breakers[int(b)].off = true
	_dirty = true
