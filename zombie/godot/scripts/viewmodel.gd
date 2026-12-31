class_name ViewModel
extends Node3D
## What you hold in first person: the weapon model, with sway, bob, swings, recoil, reload dips and aiming.
## The blows themselves are paths in swings.gd. game.gd picks one (next_move), starts it (swing) and says what it met
## (struck); arms.gd puts the hands on whatever this holds.

const Gore := preload("res://scripts/gore.gd")
const Swings := preload("res://scripts/swings.gd")

var holder: Node3D
var model: Node3D
var current := ""
var swing_t := 0.0
var swing_dur := 0.0
var recoil_k := 0.0
var reload_t := 0.0
var reload_dur := 0.0
var use_t := 0.0
var ads := 0.0
var want_ads := false
var raise := 0.0
var _sway := Vector2.ZERO
var _bob := 0.0
var muzzle := Vector3.ZERO
var flash: OmniLight3D
var flash_mesh: MeshInstance3D
var _anchors: Dictionary = {}
var _muzzle_local := Vector3(0, 0.06, -0.3)
var _aim := Vector3(0, 0.085, 0)          # the sight line of the model in hand: brought to the eye when aiming
var _rest := Vector3.ZERO                 # how far from the usual place it is carried
var _cache: Dictionary = {}
var two_handed := false
var aim_out := 0.32                         # how far out a gun is held when aimed
var carry := Vector3(-0.55, 0.3, 0.12)      # how a tool or a club leans at rest
var _flash_t := 0.0
var firearm := false

var mid := ""                               # the model in hand
var holds := ""                             # how it is held: two, one, knife, spear, light; "" = no weapon
var move := ""                              # the blow being struck, or the last one
var combo := 0
var chain := false                          # the button is still down: this blow runs on into the next
var on_guard := 0.0                            # 0 carried at ease .. 1 held up, the dead are near (arms.gd says)
var running := false
var wall := INF                             # how far off whatever is straight ahead is
var view := Vector3.ZERO                    # what the head does with it all: pitch, yaw, roll
var twist := 0.0                            # how far the shoulders are turned
var slide := 0.0                            # how far up the haft the right hand has slid
var _pose: Array = []                       # [grip, shaft, face] now, and as the blow began
var _from: Array = []
var _keys: Array = []                       # the blow being struck, from start to finish
var _all: Array = []; var _after: Array = []     # the same with the way home, and what is left of it after it met something
var _keep := 0.0
var _round := 0.0
var _linked := false                        # the last blow ran on: the hands are where the next one starts
var _low := false; var _wood := false
var _run := 0.0
var _cut := ""                              # what stopped it, if anything did
var _since := 9.0
var _lent := false
var _tuck := 0.0
var gore := -1.0                        # how much blood is on it, as shown
var punch := 2                          # which of the three is thrown, bare-handed
var _air := false
var _t := 0.0
var _kp := Vector3.ZERO; var _kpv := Vector3.ZERO      # springs: the hand is knocked, turned, and the head with it
var _kr := Vector3.ZERO; var _krv := Vector3.ZERO
var _vwv := Vector3.ZERO
var _smear: MeshInstance3D
var _smear_mat: StandardMaterial3D
var _reach := Vector2(0.2, 0.7)              # the part of the shaft that blurs

func _ready() -> void:
	holder = Node3D.new(); add_child(holder)
	flash = OmniLight3D.new(); flash.light_color = Color(1.0, 0.72, 0.35); flash.omni_range = 14.0; flash.light_energy = 0.0
	add_child(flash)
	# the flash itself: two crossed additive quads at the muzzle, shown for a frame or two
	flash_mesh = MeshInstance3D.new()
	var q := QuadMesh.new(); q.size = Vector2(0.22, 0.22)
	var fm := StandardMaterial3D.new()
	fm.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; fm.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	fm.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; fm.cull_mode = BaseMaterial3D.CULL_DISABLED
	var g := GradientTexture2D.new(); g.fill = GradientTexture2D.FILL_RADIAL; g.fill_from = Vector2(0.5, 0.5); g.fill_to = Vector2(0.5, 0.0)
	var gr := Gradient.new(); gr.set_color(0, Color(1.0, 0.92, 0.7, 1.0)); gr.set_color(1, Color(1.0, 0.5, 0.1, 0.0)); g.gradient = gr
	fm.albedo_texture = g; fm.albedo_color = Color(3.0, 2.4, 1.6)
	q.material = fm
	flash_mesh.mesh = q; flash_mesh.visible = false; flash_mesh.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	holder.add_child(flash_mesh)
	# what the eye keeps of a fast blow: the shaft drawn out along its way
	_smear = MeshInstance3D.new(); _smear.mesh = ImmediateMesh.new(); _smear.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; _smear.layers = Torch.ARMS; _smear.visible = false; add_child(_smear)
	_smear_mat = StandardMaterial3D.new(); _smear_mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; _smear_mat.vertex_color_use_as_albedo = true; _smear_mat.cull_mode = BaseMaterial3D.CULL_DISABLED; _smear_mat.roughness = 1.0; _smear_mat.metallic_specular = 0.0
	var idx = World.read_json("res://assets/models/held/index.json")
	if idx is Dictionary: _anchors = idx

func set_item(id: String) -> void:
	if id == current:
		return
	current = id
	if move != "throw": swing_t = 0.0                           # (what was thrown has left the hand: the arm goes on)
	if model != null:
		model.queue_free(); model = null
	raise = 0.0; _cut = ""; _pose = []; _all = []; mid = ""; holds = ""; combo = 0; _keep = 0.0
	firearm = false; two_handed = false
	if id == "":
		return
	var d := Items.def(id)
	mid = "generic"
	if d.has("weapon"):
		mid = String(d.weapon.model); firearm = String(d.weapon.kind) == "firearm"; two_handed = bool(d.weapon.get("twoHanded", false))
	elif id == "flashlight":
		mid = "flashlight"
	if id == "spear": mid = "spear"
	if (d.has("weapon") and not firearm and mid != "generic") or mid == "flashlight": holds = Swings.holds(mid, two_handed)
	var path := ("res://assets/models/held/%s.glb" if mid != "spear" else "res://assets/models/items/%s.glb") % mid
	if not _cache.has(path):
		_cache[path] = load(path) if ResourceLoader.exists(path) else null
	if _cache[path] == null:
		return
	# a long one stands up by the shoulder, clear of what is being looked at
	aim_out = 0.52 if mid == "pistol" else 0.32                # a pistol at arm's length, a stock against the shoulder
	carry = Vector3(-0.68, 0.02, -0.24) if two_handed else Vector3(-0.56, 0.14, -0.02)
	model = _cache[path].instantiate()
	if mid == "spear":                                          # it lies along x in the world; in the hand it points up the shaft, held behind its middle
		var lying := model; model = Node3D.new(); model.add_child(lying); lying.rotation = Vector3(0, 0, PI * 0.5); lying.position = Vector3(0.02, 0.24, 0)
	Mats.apply(model)
	_no_shadows(model)
	holder.add_child(model)
	var marks: Dictionary = _anchors.get(mid, {}).get("anchors", {})
	_muzzle_local = _mark(marks, "muzzle", Vector3(0, 0.06, -0.3))
	_aim = _mark(marks, "aim", Vector3(0, 0.085, 0)); _rest = _mark(marks, "rest", Vector3.ZERO)
	_reach = Vector2(0.10, 0.24) if mid == "flashlight" else Gore.reach(mid)
	gore = -1.0
	_smear_mat.albedo_color = {"bat": Color(0.30, 0.17, 0.09), "bat_nails": Color(0.30, 0.17, 0.09)}.get(mid, Color(0.30, 0.29, 0.28))

static func _mark(marks: Dictionary, k: String, other: Vector3) -> Vector3:
	var a = marks.get(k)
	return other if a == null else Vector3(a[0], a[1], a[2])

func _no_shadows(n: Node) -> void:
	if n is GeometryInstance3D:
		n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; n.layers = Torch.ARMS
	for c in n.get_children():
		_no_shadows(c)

var stowed := false            # let go of for a moment: both hands are needed
var busy := false              # both hands are at some job, with nothing of this in them
var away := 0.0                # 0 in hand .. 1 slung out of sight

## which blow comes next. `low`: what is being hit lies on the ground, `wood`: it is a tree
func next_move(low := false, wood := false) -> String:
	if _since > 0.7: combo = 0
	_low = low; _wood = wood
	if holds == "": return ""
	var m := Swings.pick(mid, combo, low, wood)
	if m in ["back", "slash_back"] and not (_linked and _since < 0.08): combo += 1; m = Swings.pick(mid, combo, low, wood)        # nobody winds up on the wrong side from a standstill
	return Swings.pick(mid, 0) if m in ["back", "slash_back"] and not (_linked and _since < 0.08) else m

func swing(dur: float, kind := "") -> void:
	if kind == "" and punching(): punch = 0 if _since > 0.6 else (punch + 1) % 3; _vwv -= (Swings.PUNCH[punch] as Vector3) * 5.0; _all = []
	swing_dur = dur; swing_t = dur; _cut = ""; _round = 0.0; _lent = false; _since = 0.0
	if kind == "shove" and not (two_handed and not firearm): kind = "shove1"
	move = kind
	if _pose.is_empty() or not Swings.MOVES.has(kind): return
	_from = _pose.duplicate(true); combo += 1
	_keys = [[0.0, _from[0], _from[1], _from[2]]]
	# a blow that follows straight on another starts from where that one left the hands: no second wind-up
	var first: Array = Swings.MOVES[kind].keys
	for k in first: _keys.append(k)
	_plan()
	_vwv -= (Swings.MOVES[kind].lean as Vector3) * 5.0        # drawn back first

## the blood of whoever it hit
func show_gore(k: float) -> void:
	if model == null or firearm or holds == "" or absf(k - gore) < 0.004: return
	gore = k; Gore.show(model, k, _reach, Vector3(0, 0, -1) if mid == "flashlight" else Vector3.UP)

## nothing in the hands to hit with but themselves
func punching() -> bool: return holds == "" and not firearm and (mid == "" or model == null)

## what the blow met: "flesh" it goes through, "hard" it springs back, "stick" it bites and has to be pulled out
func struck(how: String) -> void:
	if _all.is_empty():
		if punching() and swinging(): _vwv += Vector3(0.22, 0.0, 0.30 if punch == 1 else -0.30)
		return
	var way := _way(Swings.HIT); _vwv += Vector3(-way.y, way.x, way.x) * 0.5
	_round = 0.0
	match how:
		"flesh": _kpv -= way * 0.55; _krv += Vector3(way.y, -way.x, 0.0) * 1.6
		"hard": _cut = how; _kpv -= way * 0.9 - Vector3(0, 0, 0.7); _krv += Vector3(randf_range(-3, 3), randf_range(-3, 3), randf_range(-5, 5)); _vwv += Vector3(0.35, 0.0, randf_range(-0.3, 0.3))
		"stick": _cut = how; _krv += Vector3(randf_range(-2, 2), randf_range(-2, 2), 0.0); _vwv += Vector3(0.25, 0.0, 0.0)

## which way the shaft's end is going at u, as a unit vector
func _way(u: float) -> Vector3:
	var a := _at(u - 0.02); var b := _at(u); var l := _reach.y
	var v: Vector3 = (b[0] + b[1].normalized() * l) - (a[0] + a[1].normalized() * l); return v.normalized() if v.length() > 1e-4 else Vector3(0, 0, -1)

## which way the weapon is going as it lands, seen from the eye; nothing for bare hands
func blow() -> Vector3: return Vector3.ZERO if _all.is_empty() or not swinging() or move == "" else _way(Swings.HIT)

func swinging() -> bool: return swing_dur > 0.0 and swing_t > 0.0

## the whole of the blow as it now stands, worked out once a frame
func _plan() -> void:
	_all = _keys + _end(_keys[-1]); _after = []
	if _cut == "": return
	var c: Array = Swings.along(_all, Swings.HIT); var w: Array = Swings.along(_all, Swings.HIT - 0.055); var ks: Array
	if _cut == "hard":
		var b: Array = Swings.blend(c, w, 0.9); var b2: Array = Swings.blend(c, w, 0.6)
		ks = [[Swings.HIT] + c, [0.50, b[0] + Vector3(0, 0.01, 0.05), b[1], b[2]], [0.64, b2[0] + Vector3(0.01, -0.03, 0.07), b2[1], b2[2]]]
	else:
		var s: Array = Swings.blend(c, w, 0.12)
		ks = [[Swings.HIT] + c, [0.56] + c, [0.62, s[0] + Vector3(0.0, 0.012, 0.012), s[1], s[2]], [0.68, c[0] + Vector3(0.01, 0.0, 0.05), s[1], s[2]]]
	_after = ks + _end(ks[-1])

## [grip, shaft, face] at u of the blow being struck
func _at(u: float) -> Array: return Swings.along(_all if _after.is_empty() or u <= Swings.HIT else _after, u)

## the way home from the last of the keys, or to where the next blow starts
func _end(last: Array) -> Array:
	var h := _home()
	if _keep > 0.0 and Swings.MOVES.has(move):
		var nx := Swings.pick(mid, combo, _low, _wood) if holds != "" else ""
		if Swings.MOVES.has(nx): var k: Array = Swings.MOVES[nx].keys[0]; h = Swings.blend(h, [k[1], k[2], k[3]], _keep)
	var a: Vector3 = last[2].normalized(); var b: Vector3 = h[1].normalized(); var far := a.angle_to(b)
	var fa := -Swings.frame(a, last[3]).z; var fb := -Swings.frame(b, h[2]).z
	# a long way round: up in front, not through the body, and the wrists turn evenly all the way
	var m := (a + b + Vector3(0.0, 0.8, -0.9) * clampf(far - 0.8, 0.0, 1.4)).normalized() * (1.0 + 0.4 * clampf(far - 0.8, 0.0, 1.0)); var s := a; var f := fa; var way: Array = []
	const N := 6
	for i in N:
		var t := (i + 1) / float(N); var n := (a * (1.0 - t) * (1.0 - t) + m * 2.0 * t * (1.0 - t) + b * t * t).normalized()
		if s.angle_to(n) > 0.001: f = Quaternion(s, n) * f
		s = n; way.append([n, f])
	var left := f.signed_angle_to(fb, b)
	if _round != 0.0 and absf(left - _round) > PI: left += TAU * signf(_round)          # once begun, it goes on turning the same way
	_round = left; if far < 1.0 and absf(left) < 1.0: return [[1.0] + h]
	var out: Array = []; var u0: float = last[0]
	for i in N - 1:
		var t := (i + 1) / float(N); out.append([lerpf(u0, 1.0, 0.10 + 0.80 * t), last[1].lerp(h[0], t) + Vector3(0.0, -0.012, 0.015), way[i][0], (way[i][1] as Vector3).rotated(way[i][0], left * t)])
	out.append([1.0] + h); return out

## where it is carried: at ease, held ready, or on the run
func _home() -> Array:
	if holds == "":
		var b := Basis.from_euler(carry); return [Vector3(0.24, -0.27, -0.5) + _rest, b.y, -b.z]
	var h: Array = Swings.blend(Swings.REST[holds], Swings.READY[holds], on_guard)
	return Swings.blend(h, Swings.RUN[holds], _run)

func _spring(x: Vector3, v: Vector3, k: float, c: float, dt: float) -> Array:
	var n := maxi(1, ceili(dt * 120.0)); var h := dt / n
	for i in n: v += (-x * k - v * c) * h; x += v * h
	return [x, v]

func recoil(k: float) -> void:
	recoil_k = minf(1.5, recoil_k + k)
	var soft: bool = Settings.v("reduce_flash")          # the option that tames sudden bright flashes
	flash.light_energy = 1.0 if soft else 6.0
	flash_mesh.position = _muzzle_local + Vector3(0, 0, -0.06)
	flash_mesh.rotation.z = randf() * TAU
	flash_mesh.scale = Vector3.ONE * randf_range(0.8, 1.3)
	_flash_t = 0.0 if soft else 0.045

func reload(dur: float) -> void:
	reload_dur = dur; reload_t = dur

func use(dur: float) -> void:
	use_t = dur

func update(dt: float, mouse: Vector2, speed: float, on_ground: bool) -> void:
	raise = minf(1.0, raise + dt * 5.0)
	_sway = _sway.lerp(Vector2(clampf(-mouse.x * 0.0006, -0.05, 0.05), clampf(mouse.y * 0.0006, -0.05, 0.05)), 1.0 - exp(-dt * 10.0))
	_bob += dt * speed * 2.0
	var amp := minf(1.0, speed / 5.0) * (1.0 if on_ground else 0.3)
	ads = lerpf(ads, 1.0 if (want_ads and firearm and reload_t <= 0.0) else 0.0, 1.0 - exp(-dt * 14.0))
	swing_t = maxf(0.0, swing_t - dt); reload_t = maxf(0.0, reload_t - dt); use_t = maxf(0.0, use_t - dt)
	recoil_k = lerpf(recoil_k, 0.0, 1.0 - exp(-dt * 12.0))
	flash.light_energy = lerpf(flash.light_energy, 0.0, 1.0 - exp(-dt * 40.0))
	_t += dt; _since = _since + dt if swing_t <= 0.0 else 0.0
	_run = move_toward(_run, 1.0 if running and speed > 3.0 and swing_t <= 0.0 else 0.0, dt * 4.5)
	# landing, the whole weight of it goes down and comes up again
	if on_ground and _air: _kpv.y -= 0.55; _krv.x -= 0.9
	_air = not on_ground
	var a := _spring(_kp, _kpv, 210.0, 20.0, dt); _kp = a[0]; _kpv = a[1]
	a = _spring(_kr, _krv, 170.0, 15.0, dt); _kr = a[0]; _krv = a[1]
	a = _spring(view, _vwv, 95.0, 15.0, dt); view = a[0]; _vwv = a[1]
	# too close to a wall for its length: drawn in and up
	var long := 0.95 if holds == "" and not firearm else (absf(_muzzle_local.z) + 0.62 if firearm else 0.45 + _reach.y * 0.75)
	_tuck = lerpf(_tuck, clampf((long - wall) / 0.5, 0.0, 1.0) if swing_t <= 0.0 else 0.0, 1.0 - exp(-dt * 11.0))
	var p: Vector3; var turn: Basis
	var sway := Vector3(_sway.y * 1.5, _sway.x * 2.0, _sway.x * 1.5)
	var step := Vector3(sin(_bob) * (0.012 + 0.010 * _run), absf(cos(_bob)) * -(0.014 + 0.012 * _run), 0.0) * amp * (1.0 - ads * 0.8)
	twist = lerpf(twist, 0.0, 1.0 - exp(-dt * 9.0)); slide = 0.0; _smear.visible = false
	if firearm:
		# rest pose: low right; aimed: centred
		p = (Vector3(0.2, -0.17, -0.5) + _rest).lerp(Vector3(-_aim.x, -_aim.y, -aim_out - _aim.z), ads)
		var low := _run * (1.0 - ads)
		var r := Vector3(0.03, 0.1, -0.03).lerp(Vector3.ZERO, ads) + Vector3(-0.30, 0.62, 0.16) * low + Vector3(0.95, 0.12, 0.10) * _tuck
		p += Vector3(-0.05, -0.07, 0.07) * low + Vector3(-0.02, -0.07, 0.20 + maxf(0.0, _reach_back())) * _tuck
		if swinging(): var push := sin(clampf((1.0 - swing_t / swing_dur) / 0.8, 0.0, 1.0) * PI); p += Vector3(-0.05, 0.03, -0.13) * push; r += Vector3(0.10, 0.35, 0.30) * push
		r += sway + _kr
		if reload_dur > 0.0 and reload_t > 0.0:
			# drawn in and rolled over, in plain view: the magazine goes in where the player can see it
			var dip := sin((1.0 - reload_t / reload_dur) * PI); p += Vector3(-0.09, 0.02, 0.07) * dip; r.x += 0.38 * dip; r.z += 0.42 * dip
		p.z += recoil_k * 0.07; r.x += recoil_k * 0.16
		turn = Basis.from_euler(r)
	else:
		if swinging() and Swings.MOVES.has(move) and not _keys.is_empty():
			var u := 1.0 - swing_t / swing_dur; var mv: Dictionary = Swings.MOVES[move]; var lean: Vector3 = mv.lean
			if not _lent and u >= 0.30: _lent = true; _vwv += lean * 22.0
			_keep = move_toward(_keep, 1.0 if chain and String(mv.next) != "" and u > 0.5 and holds != "" else 0.0, dt * 4.0) if u > 0.5 else 0.0
			_plan(); _pose = _at(u)
			twist = lerpf(twist, clampf(-(_pose[0].x - 0.10) * 1.9, -0.5, 0.45), 1.0 - exp(-dt * 24.0))
			slide = float(mv.get("slide", 0.0)) * smoothstep(0.04, 0.24, u) * (1.0 - smoothstep(0.34, 0.45, u))
			_draw_smear(u)
		else:
			if swinging() and move == "" and punching():
				var u := 1.0 - swing_t / swing_dur
				if not _lent and u >= 0.26: _lent = true; _vwv += (Swings.PUNCH[punch] as Vector3) * 24.0
				twist = lerpf(twist, float(Swings.TURN[punch]) * Swings.drive(u), 1.0 - exp(-dt * 34.0))
			if _keep > 0.0: _linked = _keep > 0.5
			elif _since > 0.08: _linked = false
			_keep = 0.0
			if not (_linked and chain and _since < 0.05): _pose = _home() if _pose.is_empty() else Swings.blend(_pose, _home(), 1.0 - exp(-dt * 10.0))
		p = _pose[0]; turn = Swings.frame(_pose[1], _pose[2])
		if _tuck > 0.001: p += Vector3(0.0, -0.03, 0.12) * _tuck; turn = Basis(Vector3.RIGHT, 0.55 * _tuck) * turn
		if holds == "light": turn = turn * Basis(Vector3.RIGHT, PI * 0.5)
		turn = Basis.from_euler(sway + _kr + Vector3(sin(_t * 1.5) * 0.004, 0.0, sin(_bob) * 0.02 * _run)) * turn
	p += step + Vector3(_sway.x, _sway.y, 0.0) + _kp + Vector3(0.0, sin(_t * 1.5) * 0.0022 * (1.0 - ads), 0.0)
	var down := (1.0 - raise) * (1.0 - raise); p.y -= down * 0.38; turn = Basis(Vector3.RIGHT, -0.5 * down) * turn
	# put by while the hands do something else, and taken up again after
	away = move_toward(away, 1.0 if busy or stowed or use_t > 0.0 else 0.0, dt * (7.0 if busy or stowed or use_t > 0.0 else 4.0))
	var sunk := away * away * (3.0 - 2.0 * away); p += Vector3(0.16, -0.85, 0.12) * sunk; turn = Basis(Vector3.BACK, -0.5 * sunk) * turn
	holder.transform = Transform3D(turn.orthonormalized(), p)
	flash.position = p + Vector3(0.0, 0.05, -0.5)
	_flash_t -= dt
	flash_mesh.visible = _flash_t > 0.0
	holder.visible = model != null and away < 0.99

func _reach_back() -> float: return clampf(absf(_muzzle_local.z) - 0.5, 0.0, 0.25)

## the shaft drawn out along the way it came in the last fortieth of a second, thinning toward where it was
func _draw_smear(u: float) -> void:
	var back := 0.026 / maxf(swing_dur, 0.05); var u0 := maxf(0.0, u - back)
	if u < 0.30 or u0 > 0.62 or holds == "" or _cut != "" and u > Swings.HIT: return
	var im: ImmediateMesh = _smear.mesh; im.clear_surfaces(); const N := 10; var pts: Array = []; var way := 0.0
	for i in N + 1:
		var q := _at(lerpf(u, u0, i / float(N))); var d: Vector3 = q[1].normalized(); pts.append([q[0] + d * _reach.x, q[0] + d * _reach.y])
		if i > 0: way += (pts[i][1] - pts[i - 1][1]).length()
	var a := clampf((way - 0.10) / 0.45, 0.0, 1.0) * 0.55
	if a < 0.02: return
	im.surface_begin(Mesh.PRIMITIVE_TRIANGLE_STRIP, _smear_mat)
	for i in N + 1:
		var f := 1.0 - i / float(N)
		for k in 2:
			im.surface_set_normal(Vector3(0, 0.3, 0.95)); im.surface_set_color(Color(1, 1, 1, a * f * f * (0.25 if k == 0 else 1.0))); im.surface_add_vertex(pts[i][k])
	im.surface_end(); _smear.visible = true
