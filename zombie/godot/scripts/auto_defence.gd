extends Node3D
## What the power is for once it is dark: the electric fence and the sentry rifle. And the hoist that sends goods on to
## the settlement, since that too is a matter of what goes where outside the works.

const D := preload("res://scripts/auto_defs.gd")
const U := preload("res://scripts/sys_util.gd")
const RANGE := 28.0
const SHOT := 95.0
const EVERY := 1.1

var auto                               # sys_auto.gd
var guns: Dictionary = {}              # M -> {yaw, pitch, want, cd, z, kick, look}
var fences: Array = []
var shots := 0
var zaps := 0
var _t := 0.0
var _k := 0
var _shock := 0.0
var _flash: OmniLight3D
var _flash_t := 0.0
var _trace: MeshInstance3D
var _bolts: Array = []
var _bolt_mesh: MeshInstance3D

func _ready() -> void:
	_flash = OmniLight3D.new(); _flash.light_color = Color(1.0, 0.75, 0.4); _flash.omni_range = 9.0; _flash.visible = false; add_child(_flash)
	var mat := StandardMaterial3D.new(); mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; mat.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	mat.albedo_color = Color(1.0, 0.8, 0.45, 0.5); mat.cull_mode = BaseMaterial3D.CULL_DISABLED
	_trace = MeshInstance3D.new(); var b := BoxMesh.new(); b.size = Vector3(0.018, 0.018, 1.0); _trace.mesh = b; _trace.material_override = mat; _trace.visible = false
	_trace.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; add_child(_trace)
	var bm: StandardMaterial3D = mat.duplicate(); bm.albedo_color = Color(0.55, 0.75, 1.0, 1.0); bm.vertex_color_use_as_albedo = true
	_bolt_mesh = MeshInstance3D.new(); _bolt_mesh.mesh = ImmediateMesh.new(); _bolt_mesh.material_override = bm; add_child(_bolt_mesh)

func added(m) -> void:
	if m.type == "turret": guns[m] = {"yaw": m.rot * PI / 2.0, "pitch": 0.0, "cd": 0.5, "z": null, "kick": 0.0, "look": 0.0}
	elif m.type == "fence": fences.append(m)

func gone(m) -> void:
	guns.erase(m); fences.erase(m)

func frame(dt: float) -> void:
	_t += dt; _shock = maxf(0.0, _shock - dt)
	_flash_t -= dt
	if _flash_t <= 0.0: _flash.visible = false; _trace.visible = false
	for m in guns: _gun(m, guns[m], dt)
	if not fences.is_empty(): _fence(dt)
	if not _bolts.is_empty() or (_bolt_mesh.mesh as ImmediateMesh).get_surface_count() > 0: _arcs(dt)

# ------------------------------------------------------------------ the rifle
func muzzle(m, g: Dictionary) -> Vector3:
	var d := Vector3(sin(g.yaw) * cos(g.pitch), sin(g.pitch), cos(g.yaw) * cos(g.pitch))
	return Vector3(m.cx, m.y + 1.52, m.cz) + d * 0.85

func _gun(m, g: Dictionary, dt: float) -> void:
	g.cd = maxf(0.0, g.cd - dt); g.kick = maxf(0.0, g.kick - dt * 5.0); g.look -= dt
	var sat: float = auto.power.nets[m.net].sat if m.net >= 0 and m.net < auto.power.nets.size() else 0.0
	if sat < 0.15 or m.wear >= 1.0 or m.fire > 0.0 or not m.on:
		g.z = null; g.pitch = move_toward(g.pitch, -0.35, dt * 0.6)        # the head droops when the power goes
		return
	var zs = auto.game.zombies
	if zs == null: return
	if m.inv.count("ammo_rifle") <= 0:
		g.z = null; g.yaw += sin(_t * 0.6 + m.id) * dt * 0.3; return
	var z = g.z
	if z != null and (String(z.state) == "dead" or z.pos.distance_squared_to(Vector3(m.cx, z.pos.y, m.cz)) > RANGE * RANGE): z = null; g.z = null
	if g.look <= 0.0:
		g.look = 0.25
		z = _pick(m, z); g.z = z
	if z == null:
		g.yaw = lerp_angle(g.yaw, m.rot * PI / 2.0 + sin(_t * 0.35 + m.id * 1.7) * 1.1, minf(1.0, dt * 0.9)); g.pitch = move_toward(g.pitch, -0.03, dt * 0.4)
		return
	var from := Vector3(m.cx, m.y + 1.52, m.cz)
	var at := _chest(z)
	var d := at - from
	var yaw := atan2(d.x, d.z); var pitch := atan2(d.y, Vector2(d.x, d.z).length())
	var rate: float = 3.4 * clampf(sat, 0.3, 1.0) * dt
	var off := wrapf(yaw - g.yaw, -PI, PI)
	g.yaw += clampf(off, -rate, rate); g.pitch = move_toward(g.pitch, pitch, rate)
	if absf(off) < 0.05 and absf(pitch - g.pitch) < 0.05 and g.cd <= 0.0: _shoot(m, g, z, sat)

static func _chest(z) -> Vector3:
	return z.pos + Vector3(0, 0.35 if z.crawler or String(z.state) in ["down", "rise"] else 1.15 * float(z.scale), 0)

func _pick(m, keep):
	var best = null; var bd := RANGE * RANGE
	var from := Vector3(m.cx, m.y + 1.52, m.cz)
	for z in auto.game.zombies._active:
		if String(z.state) in ["dead", "dormant"]: continue
		var d2: float = from.distance_squared_to(z.pos)
		if d2 < 1.2 or d2 > bd: continue
		if z == keep: d2 *= 0.6
		if d2 < bd and _sees(m, from, _chest(z)): bd = d2; best = z
	return best

func _sees(m, from: Vector3, to: Vector3) -> bool:
	var d := to - from; var l := d.length()
	var q := from + d / l * 0.95
	var h: Dictionary = WorldData.raycast(q, d / l, l - 0.95)
	if h.obj != null and float(h.t) < l - 1.35 and not (h.obj is WorldData.Box and h.obj.ref is Dictionary and int(h.obj.ref.get("id", -1)) == m.id and String(h.obj.ref.get("kind", "")) == "auto"): return false
	return WorldData.ray_ground(from, d / l, l) > l - 0.6

func _shoot(m, g: Dictionary, z, sat: float) -> void:
	g.cd = EVERY / clampf(sat, 0.4, 1.0); g.kick = 1.0; shots += 1
	m.inv.remove("ammo_rifle", 1)
	var from := muzzle(m, g); var to := _chest(z)
	var hit := randf() < clampf(1.05 - from.distance_to(to) * 0.012, 0.6, 0.97)
	var d := (to - from).normalized()
	if not hit: to += Vector3(randf_range(-0.8, 0.8), randf_range(0.1, 0.7), randf_range(-0.8, 0.8))
	Sfx.play("gunshot_rifle", {"pos": from, "volume": 0.9})
	_flash.position = from; _flash.visible = true; _flash.light_energy = 4.0; _flash_t = 0.05
	_trace.visible = true; _trace.position = (from + to) * 0.5
	_trace.basis = Basis.looking_at((to - from).normalized(), Vector3.UP) * Basis.from_scale(Vector3(1, 1, from.distance_to(to)))
	if not auto.quiet: auto.game.zombies.noise(Vector3(m.cx, m.y, m.cz), 55.0)
	if hit: auto.game.zombies.damage(z, SHOT, d, {"head": randf() < 0.22, "knock": 1.0, "by_player": false})

## the model follows: called by its Vis
func pose(v) -> void:
	var g = guns.get(v.m)
	if g == null: return
	var y: Node3D = v.node("yaw"); var p: Node3D = v.node("pitch"); var k: Node3D = v.node("gun")
	if y != null: y.basis = Basis(Vector3.UP, g.yaw - v.rotation.y)
	if p != null: p.basis = Basis(Vector3.RIGHT, -g.pitch)
	if k != null: k.position = v._rest["gun"].origin + Vector3(0, 0, -0.09 * g.kick * g.kick)

# ------------------------------------------------------------------ the fence
func _fence(_dt: float) -> void:
	var zs = auto.game.zombies
	# a sixth of the run each frame: every stretch looks about ten times a second
	for i in range(_k % 6, fences.size(), 6):
		var m = fences[i]
		if not m.on or m.net < 0 or m.net >= auto.power.nets.size(): continue
		var sat: float = auto.power.nets[m.net].sat
		if sat < 0.3: continue
		var ax: bool = (m.rot & 1) == 0
		if zs != null:
			for c in 3:
				var qx: float = m.cx + (float(c - 1) if ax else 0.0); var qz: float = m.cz + (0.0 if ax else float(c - 1))
				for ox in range(-1, 2):
					for oz in range(-1, 2):
						var cell = zs._grid.get((int(floor(qx)) + ox + 1000) * 4096 + int(floor(qz)) + oz + 1000)
						if cell == null: continue
						for z in cell:
							if String(z.state) in ["dead", "dormant"] or _t < float(z.get_meta("zap", -9.0)) + 0.75: continue
							var along: float = (z.pos.x - m.cx) if ax else (z.pos.z - m.cz); var away: float = (z.pos.z - m.cz) if ax else (z.pos.x - m.cx)
							if absf(along) > 1.15 or absf(away) > 0.78 or absf(z.pos.y - m.y) > 1.6: continue
							_zap(m, z, sat, ax, along, away)
		var p = auto.game.player
		if p != null and _shock <= 0.0 and auto.game.state == "play":
			var along: float = (p.pos.x - m.cx) if ax else (p.pos.z - m.cz); var away: float = (p.pos.z - m.cz) if ax else (p.pos.x - m.cx)
			if absf(along) < 1.0 and absf(away) < 0.47 and absf(p.pos.y - m.y) < 1.5 and Vector2(p.vel.x, p.vel.z).length() > 0.3:
				_shock = 1.6
				_arc(Vector3(p.pos.x, m.y + 1.1, p.pos.z), Vector3(m.cx if not ax else p.pos.x, m.y + 1.1, m.cz if ax else p.pos.z))
				Sfx.play("zap", {"pos": p.pos + Vector3(0, 1, 0)})
				auto.game.hurt_player("armR", "burn", 5.0 * sat, null, "You touch the live wire.")
				p.cam_shake = maxf(p.cam_shake, 0.4)
	_k += 1

func _zap(m, z, sat: float, ax: bool, along: float, away: float) -> void:
	z.set_meta("zap", _t); zaps += 1
	var on := Vector3(m.cx + along, m.y + 1.05, m.cz) if ax else Vector3(m.cx, m.y + 1.05, m.cz + along)
	_arc(on, z.pos + Vector3(0, 1.0, 0)); _arc(on + Vector3(0, 0.5, 0), z.pos + Vector3(0, 1.35, 0))
	Sfx.play("zap", {"pos": on, "volume": 0.8})
	var fx = auto.game.get("fx")
	if fx != null: fx.sparks(on, Vector3(0, 0.6, signf(away)) if ax else Vector3(signf(away), 0.6, 0))
	auto.game.zombies.damage(z, 25.0 * sat, Vector3(0, 0, signf(away)) if ax else Vector3(signf(away), 0, 0), {"knock": 1.6, "by_player": false})

func _arc(a: Vector3, b: Vector3) -> void:
	if _bolts.size() < 24: _bolts.append([a, b, 0.13])

func _arcs(dt: float) -> void:
	var im: ImmediateMesh = _bolt_mesh.mesh
	im.clear_surfaces()
	for i in range(_bolts.size() - 1, -1, -1):
		_bolts[i][2] -= dt
		if _bolts[i][2] <= 0.0: _bolts.remove_at(i)
	if _bolts.is_empty(): return
	var cam: Vector3 = auto.game.cam.global_position if auto.game.get("cam") != null else Vector3.ZERO
	im.surface_begin(Mesh.PRIMITIVE_TRIANGLES)
	for b in _bolts:
		var prev: Vector3 = b[0]
		for k in range(1, 8):
			var q: Vector3 = b[0].lerp(b[1], k / 7.0)
			if k < 7: q += Vector3(randf() - 0.5, randf() - 0.5, randf() - 0.5) * 0.16
			var w := (q - prev).cross(cam - q).normalized() * 0.011
			for v in [prev - w, prev + w, q + w, prev - w, q + w, q - w]:
				im.surface_set_color(Color(1.6, 1.8, 2.4, 1.0)); im.surface_add_vertex(v)
			prev = q
	im.surface_end()

# ------------------------------------------------------------------ the town hoist
func _town(m):
	var t = U.mod(auto.game, "sys_town")
	return t if t != null and t.hub() != null and t.near_town(m.cx, m.cz) else null

func town_room(m, id: String) -> bool:
	var t = _town(m)
	if t == null: return false
	var w := float(Items.def(id).weight)
	for inv in t.stores():
		if inv.weight() + w <= inv.capacity: return true
	return false

func send(m, id: String) -> void:
	var t = _town(m)
	if t != null: t.deposit(id, 1)
	m.made += 1
	if m.vis != null: m.vis.pulse(m.dir)

func depot_state(m) -> Array:
	var t = U.mod(auto.game, "sys_town")
	if t == null or t.hub() == null: return ["There is no settlement to send it to", "bad"]
	if _town(m) == null: return ["Too far from the settlement hall", "bad"]
	return ["%d sent to the settlement" % m.made, "good"]
