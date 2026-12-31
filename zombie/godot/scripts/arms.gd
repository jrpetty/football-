extends Node3D
## The player's own two arms: on whatever is held, up in a guard when the dead are close, hanging loose otherwise, and
## doing with their hands whatever the player is doing: opening, knocking, washing, eating, bandaging, reading, building.
##
## A game module (see MODULES in game.gd): `game` is set by the loader; everything else is found from it. The arms
## themselves (scanned hands, folded sleeves, finger poses) are ArmRig; this file only decides where they go.
##
## Others may call:
##   touch(at, how, secs)   the right hand goes out to a point in the world and back. how: "press" "push" "grab" "knock" "turn"
##   show                   false hides them
## Everything a timed action is called decides what the hands do meanwhile: see JOBS.

const G := Basis(Vector3(-1, 0, 0), Vector3(0, 0, 1), Vector3(0, 1, 0))      # a hand closed round something upright in front: fingers forward, thumb up, palm inward (either hand)
const SKINS := [Vector3(1.0, 1.0, 1.0), Vector3(1.12, 1.06, 1.02), Vector3(0.62, 0.52, 0.47), Vector3(0.40, 0.31, 0.27), Vector3(0.86, 0.8, 0.72)]
# first word (or part) of an action's label -> what the hands do
const JOBS := {
	"soaking them": "pour", "wash": "wash", "soaking": "wash", "running the bath": "turn", "drinking": "drink", "eating": "eat", "taking pain": "pill", "taking anti": "pill", "injecting": "inject",
	"applying": "bandage", "reading": "read", "listening": "listen", "searching": "rummage", "harvesting": "rummage", "planting": "rummage", "pulling weeds": "rummage", "clearing": "rummage",
	"butchering": "cut", "stripping": "tinker", "unscrewing": "tinker", "feeling for": "pick", "hotwiring": "tinker", "fitting": "tinker", "repairing": "wrench", "mending": "tinker", "picking": "pick", "stitching": "stitch", "unwrapping": "bandage", "rinsing": "wash", "wringing": "wash", "opening the": "tinker", "smoking": "smoke", "playing": "read",
	"building": "hammer", "barricading": "hammer", "putting up": "hammer", "laying": "rummage", "taking": "pry", "forcing": "pry", "prying": "pry", "pulling": "haul", "getting a grip": "haul",
	"unbolting": "wrench", "bolting": "wrench", "letting": "wrench", "cleaning the plugs": "tinker", "patching": "tinker", "taping": "tinker", "splicing": "tinker", "hooking": "tinker", "working the glass": "pry",
	"smearing": "wash", "setting the": "tinker", "reaching in": "rummage", "pulling up the": "haul", "digging": "haul", "scrubbing": "wash", "cutting the clothes": "tinker", "getting hold": "haul",
	"pouring": "pour", "pumping": "haul", "filling": "pour", "refuelling": "pour", "siphoning": "pour", "beating": "haul", "chipping": "hammer",
}

var game
var show := true
var skin := 0
var shoulder_r := Vector3(0.20, -0.34, 0.03)
var shoulder_l := Vector3(-0.20, -0.34, 0.03)
var R: ArmRig
var L: ArmRig
var grime := 0.0                     # 0 clean .. 1 filthy; washed off with the blood

var _t := 0.0
var _walk := 0.0
var _guard := 0.0                    # 0 hands hanging, 1 fists up
var _alert := 0.0                    # seconds the guard stays up
var _near_t := 0.0
var _near := false
var _mode := ""                      # what the hands are on: when it changes they glide over
var _blend := 1.0
var _r := Transform3D.IDENTITY; var _l := Transform3D.IDENTITY      # wrists as last drawn
var _have := false
var _punch_side := 1.0
var _worn := "?"
var _wound_t := 0.0
var _cough := 0.0
var _touch: Dictionary = {}
var _grips: Dictionary = {}
var _trig := 0.0
var _mag: MeshInstance3D             # the magazine, or the shell, on its way into the gun
var _prop: Node3D                    # what a job has in its hands: a can, a bottle, a book
var _prop_key := ""
var _wetness := 0.0

func _ready() -> void: set_process(true)

func mod_started(_new_game: bool) -> void:
	_worn = "?"; _touch = {}; _have = false

func mod_save() -> Dictionary: return {"grime": grime, "skin": skin}
func mod_load(d: Dictionary) -> void: grime = float(d.get("grime", 0.0)); skin = int(d.get("skin", 0))

func mod_melee(_eye, _flat, _reach, _dmg, _w) -> bool: _alert = 5.0; return false

## the right hand reaches for something: `at` in the world
func touch(at: Vector3, how := "press", secs := 0.55) -> void:
	_touch = {"at": at, "how": how, "dur": secs, "t": 0.0}

## a cough: the left fist comes up in front of the mouth
func cover_mouth() -> void: _cough = 1.0

func clean(k: float) -> void: grime = maxf(0.0, grime - k); _wetness = 1.0

func _build() -> void:
	R = ArmRig.new(true); L = ArmRig.new(false)
	game.vm.add_child(R); game.vm.add_child(L)
	_mag = MeshInstance3D.new(); _mag.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; game.vm.add_child(_mag); _mag.visible = false

func _relook() -> void:
	var p = game.get("player")
	if p == null or p.get("worn") == null: return
	var torso = _sleeve_of(p); var gl = p.worn.get("hands")
	var key := "%s|%s|%d" % [torso.id if torso != null else "", gl.id if gl != null else "", skin]
	if key == _worn: return
	_worn = key
	for a in [R, L]:
		a.wear(String(torso.id) if torso != null else "", String(gl.id) if gl != null else ""); a.set_skin(SKINS[skin % SKINS.size()])

## the topmost thing worn that has sleeves; a T-shirt or a vest leaves the arms bare
func _sleeve_of(p):
	for slot in ["outer", "torso", "vest", "base"]:
		var s = p.worn.get(slot)
		if s != null and ArmRig.SLEEVES.has(String(s.id)) and not (slot == "vest" and String(s.id) == "police_vest"): return s
	return null

## blood, dirt, water and cold, as the body has them
func _state(dt: float) -> void:
	var p = game.get("player")
	if p == null or p.get("stats") == null: return
	var rain := 0.0
	_wetness = maxf(clampf(float(p.stats.wetness) if p.stats.get("wetness") != null else 0.0, 0.0, 1.0), _wetness - dt * 0.05)
	grime = clampf(grime + dt * (0.00025 if p.get("moving") else 0.00008), 0.0, 1.0)
	var chill := clampf((36.4 - float(p.stats.body_temp)) / 2.0, 0.0, 1.0) if p.stats.get("body_temp") != null else 0.0
	for a in [R, L]: a.set_state(clampf(float(p.bloody), 0.0, 1.0), grime, maxf(_wetness, rain), chill)
	var sl = _sleeve_of(p)
	if sl != null and sl.has("dirt"):
		for a in [R, L]: a.set_cloth(float(sl.get("blood", 0.0)), float(sl.get("dirt", 0.0)), float(sl.get("wet", 0.0)))
	_wound_t -= dt
	if _wound_t <= 0.0 and p.stats.get("parts") != null:
		_wound_t = 0.4; R.set_wounds(p.stats.parts.armR.wounds); L.set_wounds(p.stats.parts.armL.wounds)

func _process(dt: float) -> void:
	if game == null or game.get("vm") == null or game.vm == null: return
	if R == null: _build()
	var vm = game.vm
	var playing: bool = String(game.get("state")) == "play" if game.get("state") != null else true
	var on: bool = show and playing
	R.visible = on; L.visible = on
	if not on:
		_have = false; _mag.visible = false; _set_prop("", ""); return
	dt = minf(dt, 0.1); _t += dt
	_relook(); _state(dt)
	var speed: float = float(game.player.speed) if game.get("player") != null and game.player.get("speed") != null else 0.0
	_walk += dt * speed * 1.9
	_look_out(dt)
	_mag.visible = false
	R.pose_speed = 16.0; L.pose_speed = 16.0
	var job := _job(); var things = game.modules.get("sys_things") if game.get("modules") != null else null
	var shown = things.offer() if things != null else null
	var mode := ""
	var rt := Transform3D(); var lt := Transform3D()
	if shown != null:
		var both0: Array = _offer(shown); rt = both0[0]; lt = both0[1]; mode = "offer"
	elif not _fight().is_empty():
		var both5: Array = _brace(vm, dt); rt = both5[0]; lt = both5[1]; mode = "fight"
	elif _hauled() != null and job == "":
		var both4: Array = _ankles(_hauled()); rt = both4[0]; lt = both4[1]; mode = "haul"
	elif job != "":
		var both: Array = _do_job(job, dt); rt = both[0]; lt = both[1]; mode = "job " + job
	elif vm.model != null and vm.use_t <= 0.0:
		var both2: Array = _hold(vm, dt); rt = both2[0]; lt = both2[1]; mode = vm.current + ("2" if both2[2] else "1")
	else:
		var both3: Array = _empty(vm, speed); rt = both3[0]; lt = both3[1]; mode = "empty"
	vm.busy = mode == "offer" or mode == "haul" or mode.begins_with("job")
	if job == "": _set_prop("", "")
	if mode != _mode or not _have:
		_blend = 0.0 if _have else 1.0; _mode = mode
	if not _have: _r = rt; _l = lt; _have = true
	# glide from one hold to the next, then stay exactly on it: a hand must never swim on a moving weapon
	_blend = minf(1.0, _blend + dt * 3.6)
	var k := 1.0 if _blend >= 1.0 else 1.0 - pow(1.0 - _blend, 2.0) * exp(-dt * 10.0)
	_r = _ease(_r, rt, k); _l = _ease(_l, lt, k)
	if _cough > 0.0:
		_cough = maxf(0.0, _cough - dt * 1.1); var up := smoothstep(0.0, 0.25, _cough) * smoothstep(1.0, 0.72, _cough); var jerk := sin(_cough * 38.0) * 0.012 * up
		L.goal = ArmRig.named("fist")
		_l = _ease(_l, Transform3D(_aimed(Vector3(0.82, 0.45, -0.25), Vector3(0.1, 0.1, 1.0), false), Vector3(-0.055, -0.135 + jerk, -0.225)), up)
	var ro := _r
	if not _touch.is_empty(): ro = _reaching(_r, dt)
	# the shoulders turn with a blow, and the elbows come up into it
	var tw := Basis(Vector3.UP, float(vm.twist)); var up_k := absf(float(vm.twist)) * 1.1
	R.reach_to(ro.origin, ro.basis, tw * shoulder_r, Vector3(0.55 + 0.3 * up_k, -0.8 + 0.6 * up_k, 0.25), dt)
	L.reach_to(_l.origin, _l.basis, tw * shoulder_l, Vector3(-0.55 - 0.3 * up_k, -0.8 + 0.6 * up_k, 0.25), dt)

static func _ease(a: Transform3D, b: Transform3D, k: float) -> Transform3D:
	if k >= 0.999: return b
	return Transform3D(Basis(a.basis.orthonormalized().get_rotation_quaternion().slerp(b.basis.orthonormalized().get_rotation_quaternion(), k)), a.origin.lerp(b.origin, k))

## a right hand's frame, for the left one
static func _mir(b: Basis) -> Basis: return Basis(Vector3(b.x.x, -b.x.y, -b.x.z), Vector3(-b.y.x, b.y.y, b.y.z), Vector3(-b.z.x, b.z.y, b.z.z))
static func _mirt(t: Transform3D) -> Transform3D: return Transform3D(_mir(t.basis), Vector3(-t.origin.x, t.origin.y, t.origin.z))
static func _rot(x: float, y: float, z: float) -> Basis: return Basis(Vector3(0, 1, 0), y) * Basis(Vector3(1, 0, 0), x) * Basis(Vector3(0, 0, 1), z)
## a hand's frame from where its fingers point and which way its palm looks (both in view space)
static func _aimed(fingers: Vector3, palm: Vector3, right: bool) -> Basis:
	var y := -fingers.normalized(); var x := (palm - y * palm.dot(y)).normalized() * (1.0 if right else -1.0)
	return Basis(x, y, x.cross(y))

# ------------------------------------------------------------------ empty hands
## are the dead close enough to put one's fists up?
func _look_out(dt: float) -> void:
	_alert = maxf(0.0, _alert - dt); _near_t -= dt
	if _near_t <= 0.0:
		_near_t = 0.3; _near = false
		var zs = game.get("zombies"); var p = game.get("player")
		if zs != null and p != null and zs.get("list") != null:
			for z in zs.list:
				if String(z.state) in ["chase", "attack", "alert"] and z.pos.distance_squared_to(p.pos) < 49.0: _near = true; break
	_guard = move_toward(_guard, 1.0 if (_near or _alert > 0.0) else 0.0, dt * 3.5)
	game.vm.on_guard = smoothstep(0.0, 1.0, _guard)

func _empty(vm, speed: float) -> Array:
	var sw := 0.0; var shove: bool = vm.swing_dur > 0.0 and String(vm.move).begins_with("shove")
	var hook := false; var live: bool = vm.swing_dur > 0.0 and vm.swing_t > 0.0
	if live:
		_alert = 5.0; _punch_side = 1.0 if int(vm.punch) == 1 else -1.0; hook = not shove and int(vm.punch) == 2
		var u: float = 1.0 - vm.swing_t / vm.swing_dur
		sw = vm.Swings.drive(u) if not shove else sin(clampf(u / 0.4, 0.0, 1.0) * PI * 0.5) * (1.0 - smoothstep(0.45, 1.0, u))
	# hanging: low at the edges of the view, swinging with the step
	var amp := clampf(speed / 5.0, 0.0, 1.0); var st := sin(_walk); var br := sin(_t * 1.6) * 0.004
	var run := smoothstep(3.6, 5.2, speed)
	var hang := Transform3D(_rot(-0.55 - 0.3 * run, 0.18, 0.35) * G, Vector3(0.235, -0.40 + 0.06 * run + br, -0.27 - 0.10 * amp * st - 0.05 * run))
	var hang_l := _mirt(Transform3D(_rot(-0.55 - 0.3 * run, 0.18, 0.35) * G, Vector3(0.235, -0.40 + 0.06 * run - br, -0.27 + 0.10 * amp * st - 0.05 * run)))
	# the guard: fists up in front of the chin, the left one leading
	var jr := sw if (shove or _punch_side > 0.0) else -0.2 * sw; var jl := sw if (shove or _punch_side < 0.0) else -0.2 * sw
	var bob := sin(_t * 2.3) * 0.006
	var gr := Transform3D(_rot(0.35 - 0.3 * jr, 0.32 - 0.25 * jr, 0.35 + 0.95 * jr) * G, Vector3(0.155 - 0.09 * jr, -0.245 + 0.11 * jr + bob, -0.30 - 0.36 * jr))
	var gl := _mirt(Transform3D(_rot(0.35 - 0.3 * jl, 0.32 - 0.25 * jl, 0.35 + 0.95 * jl) * G, Vector3(0.145 - 0.08 * jl, -0.215 + 0.09 * jl - bob, -0.36 - 0.32 * jl)))
	if hook:
		# out to the side and round, the elbow up behind it, the back of the hand outwards
		var k := clampf(sw, 0.0, 1.0); var a: Vector3 = Vector3(0.145, -0.215, -0.36); var b := Vector3(0.40, -0.15, -0.46); var c := Vector3(-0.03, -0.10, -0.56)
		var at := a * (1.0 - k) * (1.0 - k) + b * 2.0 * k * (1.0 - k) + c * k * k + Vector3(0.10, 0.0, 0.05) * maxf(0.0, -sw) * 2.0
		gl = _mirt(_ease(_mirt(gl), Transform3D(_aimed(Vector3(-0.88, 0.10, -0.46), Vector3(-0.46, 0.0, 0.88), true), at), smoothstep(0.0, 0.55, k))); gl.origin = Vector3(-at.x, at.y, at.z)
	if shove:
		var s := Transform3D(_aimed(Vector3(-0.18, 0.93, -0.32), Vector3(-0.1, 0.1, -1.0), true), Vector3(0.13, -0.20 + 0.03 * sw, -0.26 - 0.32 * sw))
		gr = s; gl = _mirt(s)
	if vm.swinging() and String(vm.move) == "throw":
		# it has left the hand: the arm goes on over and down across the body
		var SW = vm.Swings; var u2: float = 1.0 - vm.swing_t / vm.swing_dur; var end := [1.0, hang.origin, Vector3(0.1, 0.9, -0.4), Vector3(0.0, -0.4, -0.9)]
		var q: Array = SW.along([[0.0, Vector3(0.24, -0.06, -0.30), Vector3(0.2, 0.8, 0.5), Vector3(-0.1, 0.5, -0.8)]] + SW.MOVES["throw"].keys + [end], u2)
		var thr := Transform3D(SW.frame(q[1], q[2]) * G, q[0]); R.goal = ArmRig.named("open"); L.goal = ArmRig.named("rest"); return [_ease(thr, hang, smoothstep(0.6, 1.0, u2)), hang_l, false]
	var g := smoothstep(0.0, 1.0, maxf(_guard, 1.0 if live else 0.0))
	var po := ArmRig.named("flat" if shove else "fist")
	R.goal = ArmRig.mix(ArmRig.named("rest"), po, g); L.goal = R.goal
	return [_ease(hang, gr, g), _ease(hang_l, gl, g), false]

# ------------------------------------------------------------------ holding something
## How thick the thing is where the hand closes, and where its middle is: measured once from the model itself.
func _grip_of(vm) -> Dictionary:
	if _grips.has(vm.current): return _grips[vm.current]
	var firearm: bool = vm.firearm; var along := 2 if vm.current == "flashlight" else 1
	var out := {"r": 0.0165, "c": Vector3.ZERO, "r2": 0.0165, "c2": Vector3.ZERO, "low": -0.2}
	if not firearm:
		var tris: Array = []; _faces(vm.model, Transform3D.IDENTITY, tris)
		var lo := INF
		for f in tris:
			for v in f: lo = minf(lo, v[along])
		out.low = lo
		for w in [["r", "c", 0.02], ["r2", "c2", -0.10]]:
			var mn := Vector2(INF, INF); var mx := Vector2(-INF, -INF); var h: float = w[2]
			for f in tris:
				for i in range(0, f.size(), 3):
					for e in 3:
						var a: Vector3 = f[i + e]; var b: Vector3 = f[i + (e + 1) % 3]
						if (a[along] - h) * (b[along] - h) >= 0.0: continue
						var q := a.lerp(b, (h - a[along]) / (b[along] - a[along])); var s := Vector2(q.x, q.z if along == 1 else q.y)
						if s.length() < 0.06: mn = mn.min(s); mx = mx.max(s)
			if mx.x > mn.x:
				var c := (mn + mx) * 0.5; var sz := mx - mn
				out[w[0]] = clampf((sz.x + sz.y) * 0.25, 0.007, 0.026); out[w[1]] = Vector3(c.x, 0.0, c.y) if along == 1 else Vector3(c.x, c.y, 0.0)
	_grips[vm.current] = out
	return out

func _faces(n: Node, t: Transform3D, out: Array) -> void:
	if n is Node3D: t = t * n.transform
	if n is MeshInstance3D and n.mesh != null: out.append(t * n.mesh.get_faces())
	for c in n.get_children(): _faces(c, t, out)

## A hand on a shaft, turned so that its wrist is not broken: it rolls round the shaft toward where the forearm comes
## from, and past that the shaft lies slantwise through the palm, as it does in a real one.
func _eased_wrist(b: Basis, shaft: Vector3, at: Vector3, sh: Vector3, side: float) -> Basis:
	var fore := (at - (sh + Vector3(0.13 * side, -0.06, -0.08))).normalized(); var fingers := -b.y
	var a := fingers - shaft * fingers.dot(shaft); var f := fore - shaft * fore.dot(shaft)
	if f.length() > 0.08 and a.length() > 0.1:
		var th := a.normalized().signed_angle_to(f.normalized(), shaft); var over := maxf(0.0, absf(th) - 0.55) * smoothstep(0.08, 0.35, f.length())
		b = Basis(shaft, signf(th) * over) * b
	fingers = -b.y; var ax := fingers.cross(fore); var ph := fingers.angle_to(fore)
	if ax.length() > 0.05: b = Basis(ax.normalized(), clampf(ph - 0.7, 0.0, 0.42)) * b
	return b

func _hold(vm, dt: float) -> Array:
	var H: Transform3D = vm.holder.transform; var hb := H.basis.orthonormalized()
	var gi := _grip_of(vm); var rb: Basis; var lb: Basis; var rw: Vector3; var lw: Vector3; var two := false
	# the free hand hangs low, just in view when one looks down
	var free := _mirt(Transform3D(_rot(-0.5, 0.2, 0.35) * G, Vector3(0.25, -0.43 + sin(_t * 1.3) * 0.004, -0.27 - 0.05 * sin(_walk) * clampf(float(game.player.speed) / 5.0, 0.0, 1.0))))
	L.goal = ArmRig.named("rest")
	if vm.firearm:
		var pistol: bool = vm.current == "pistol" or String(Items.def(vm.current).weapon.get("model", "")) == "pistol"
		var reload: float = 1.0 - vm.reload_t / vm.reload_dur if vm.reload_dur > 0.0 and vm.reload_t > 0.0 else -1.0
		# the grip behind the trigger: raked back, deeper than it is wide
		var gr := 0.0185
		rb = hb * Basis(Vector3(1, 0, 0), -0.28) * Basis(Vector3(0, 1, 0), 0.06) * G
		var at := Vector3(0.0, -0.028, 0.018) if pistol else Vector3(0.0, -0.045, 0.045)
		rw = R.wrist_for(H * at, rb, gr)
		_trig = move_toward(_trig, 1.0 if vm.recoil_k > 0.25 else (0.55 if vm.ads > 0.4 else 0.0), dt * (18.0 if vm.recoil_k > 0.25 else 5.0))
		R.goal = ArmRig.trigger(ArmRig.rod(gr), _trig); R.pose_speed = 40.0
		if pistol:
			two = vm.ads > 0.35 or reload >= 0.0
			# the left hand wrapped round the right one's fingers
			lb = hb * Basis(Vector3(1, 0, 0), -0.18) * Basis(Vector3(0, 0, 1), 0.10) * Basis(Vector3(0, 1, 0), -0.38) * G
			lw = L.wrist_for(H * Vector3(-0.006, -0.050, 0.004), lb, 0.030)
			if two: L.goal = ArmRig.rod(0.030, false)
		else:
			two = true
			var an = vm._anchors.get(String(Items.def(vm.current).weapon.model), {}).get("anchors", {}).get("foreGrip")
			var f := Vector3(an[0], an[1], an[2]) if an != null else Vector3(0, -0.02, -0.3)
			# under the fore-end: palm up, fingers round it from below, thumb along the barrel, the wrist behind and outside
			lb = hb * Basis(Vector3(0, 0, 1), 0.42) * Basis(Vector3(0, 1, 0), 0.62) * Basis(Vector3(0, -1, 0), Vector3(-1, 0, 0), Vector3(0, 0, -1))
			lw = L.wrist_for(H * (f + Vector3(0, 0.012, 0.02)), lb, 0.020)
			L.goal = ArmRig.named("support")
		if reload >= 0.0:
			var q := _reload(H, hb, reload, pistol, Transform3D(lb, lw)); lb = q.basis; lw = q.origin
		if two: free = Transform3D(lb, lw)
	else:
		if vm.current == "flashlight":
			# a barrel lying forward in the fist, held from below and outside
			rb = hb * Basis(Vector3(0, 0, 1), -0.75) * Basis(Vector3(0, 1, 0), -0.5) * Basis(Vector3(0, 1, 0), Vector3(1, 0, 0), Vector3(0, 0, -1))
			rw = R.wrist_for(H * (Vector3(0, 0, 0.03) + gi.c), rb, gi.r)
			R.goal = ArmRig.rod(gi.r, false)
		else:
			# a handle standing up through the fist, lying a little across the palm as it does in a real one
			var tw := Basis(Vector3.UP, float(vm.twist))
			rb = _eased_wrist(hb * G * Basis(Vector3(1, 0, 0), 0.20), hb.y, H.origin, tw * shoulder_r, 1.0)
			rw = R.wrist_for(H * (Vector3(0, 0.02 + float(vm.slide), 0) + gi.c), rb, gi.r)
			R.goal = ArmRig.rod(gi.r)
			if vm.two_handed and vm.model != null:
				two = true
				var drop := clampf(gi.low + 0.055, -0.16, -0.088)          # the second fist right below the first, or lower on a long haft
				if vm.holds == "spear": drop = 0.34                         # well forward on a spear
				lb = _eased_wrist(hb * G * Basis(Vector3(1, 0, 0), 0.20), hb.y, H * Vector3(0, drop, 0), tw * shoulder_l, -1.0)
				lw = L.wrist_for(H * (Vector3(0, drop, 0) + gi.c2), lb, gi.r2); L.goal = ArmRig.rod(gi.r2)
				free = Transform3D(lb, lw)
		if not two and vm.holds != "":
			# the other hand is up as well when the dead are near, and shoves when it has to
			var g := smoothstep(0.0, 1.0, _guard); var u: float = 1.0 - vm.swing_t / vm.swing_dur if vm.swinging() else 1.0
			var bal := sin(clampf(u / 0.8, 0.0, 1.0) * PI) if vm.swinging() else 0.0
			var up := _mirt(Transform3D(_rot(0.15, 0.42, 0.45) * G, Vector3(0.175 + 0.03 * bal, -0.262 + sin(_t * 2.1) * 0.005 - 0.03 * bal, -0.345 + 0.06 * bal)))
			free = _ease(free, up, g * 0.9); L.goal = ArmRig.mix(ArmRig.named("rest"), ArmRig.named("fist"), g * 0.8)
			if vm.swinging() and String(vm.move) == "shove1":
				var k := smoothstep(0.0, 0.36, u) * (1.0 - smoothstep(0.5, 1.0, u))
				free = _ease(free, _mirt(Transform3D(_aimed(Vector3(-0.18, 0.93, -0.32), Vector3(-0.1, 0.1, -1.0), true), Vector3(0.05, -0.17 + 0.03 * k, -0.26 - 0.34 * k))), smoothstep(0.0, 0.2, u) * (1.0 - smoothstep(0.6, 1.0, u))); L.goal = ArmRig.named("flat")
	return [Transform3D(rb, rw), free, two]

## Changing a magazine (or thumbing in shells): the left hand drops the old one, goes to the belt, brings the new one
## up into the gun, and then pulls the slide or bolt back.
func _reload(H: Transform3D, hb: Basis, u: float, pistol: bool, home: Transform3D) -> Transform3D:
	var belt := Transform3D(_mir(_aimed(Vector3(-0.15, -0.95, -0.2), Vector3(-1, 0, 0.2), true)), Vector3(-0.16, -0.52, -0.22))
	var shells: bool = String(vm_model()) == "shotgun"
	var well := Vector3(0, -0.105, 0.035) if pistol else (Vector3(0.0, -0.02, -0.08) if shells else Vector3(0.0, -0.075, -0.085))
	var in_b := hb * _mir(_aimed(Vector3(0.25, 0.9, -0.3), Vector3(0.75, 0.0, -0.6) * Vector3(-1, 1, 1), true)); var in_w: Vector3 = H * well - in_b * Vector3(-0.045, -0.125, 0.0)
	var into := Transform3D(in_b, in_w)
	var rack_at := Vector3(0.0, 0.052, 0.03) if pistol else (Vector3(0.0, -0.015, -0.42) if shells else Vector3(0.028, 0.03, -0.02))
	var rk_b := hb * _mir(_aimed(Vector3(-0.75, 0.1, -0.65), Vector3(-0.1, -1.0, 0.0), true)); var pull := 0.0
	var res := home; var carry := false
	if shells:
		# one after another, as many as there is time for
		var n := 4.0; var w := fposmod(u * n, 1.0)
		res = _ease(belt, into, smoothstep(0.15, 0.62, w) * (1.0 - smoothstep(0.78, 1.0, w))); carry = w > 0.12 and w < 0.72
		if u > 0.96: res = _ease(res, home, (u - 0.96) / 0.04)
	elif u < 0.30: res = _ease(home, belt, smoothstep(0.05, 0.28, u))
	elif u < 0.62: res = _ease(belt, into, smoothstep(0.32, 0.56, u)); carry = true
	elif u < 0.68: res = into
	else:
		pull = smoothstep(0.78, 0.85, u) * (1.0 - smoothstep(0.86, 0.89, u))
		var rack := Transform3D(rk_b, H * (rack_at + Vector3(0, 0, 0.045 * pull)) - rk_b * Vector3(-0.022, -0.115, 0.0))
		res = _ease(into, rack, smoothstep(0.68, 0.77, u)) if u < 0.88 else _ease(rack, home, smoothstep(0.88, 1.0, u))
	L.goal = ArmRig.named("pinch") if u < 0.68 or shells else ArmRig.named("cup")
	if carry:
		if _mag.mesh == null or bool(_mag.get_meta("shell", false)) != shells: _mag_mesh(shells)
		_mag.visible = true; _mag.transform = Transform3D(hb * Basis(Vector3(1, 0, 0), -0.28 if pistol else 0.0), res.origin + res.basis * Vector3(-0.045, -0.125, 0.0))
	return res

func vm_model() -> String: return String(Items.def(game.vm.current).get("weapon", {}).get("model", ""))

func _mag_mesh(shell: bool) -> void:
	var m := StandardMaterial3D.new()
	if shell:
		var c := CylinderMesh.new(); c.top_radius = 0.0101; c.bottom_radius = 0.0101; c.height = 0.066; c.radial_segments = 20; _mag.mesh = c
		m.albedo_color = Color(0.42, 0.05, 0.04); m.roughness = 0.45
	else:
		var b := BoxMesh.new(); b.size = Vector3(0.021, 0.11, 0.031); _mag.mesh = b
		m.albedo_color = Color(0.03, 0.032, 0.035); m.metallic = 0.85; m.roughness = 0.38
	_mag.material_override = m; _mag.set_meta("shell", shell)

# ------------------------------------------------------------------ reaching out
func _reaching(from: Transform3D, dt: float) -> Transform3D:
	_touch.t = float(_touch.t) + dt
	var u: float = float(_touch.t) / float(_touch.dur)
	if u >= 1.0: _touch = {}; return from
	var at: Vector3 = game.vm.global_transform.affine_inverse() * (_touch.at as Vector3)
	var s := shoulder_r; var d := at - s; var far := d.length()
	at = s + d / maxf(far, 0.01) * minf(far, 0.56)           # an arm is only so long: it goes toward what is farther off
	at.y = maxf(at.y, -0.34)
	var dir := (at - Vector3(0.12, -0.30, -0.05)).normalized(); var how := String(_touch.how)
	var b: Basis; var tip := Vector3(0.0, -0.175, 0.012); var k := smoothstep(0.0, 0.38, u) * (1.0 - smoothstep(0.62, 1.0, u)); var po := "point"
	match how:
		"push": b = _aimed(Vector3(-0.1, 0.8, -0.45), dir, true); tip = Vector3(0.022, -0.07, 0.0); po = "flat"; at += dir * 0.05 * smoothstep(0.35, 0.6, u)
		"grab": b = _aimed(dir, Vector3(-0.75, -0.6, 0.0), true); tip = Vector3(0.04, -0.12, 0.02); po = "cup" if u < 0.4 else "pinch"
		"turn": b = _aimed(dir, Vector3(-0.2, -1.0, 0.0), true); tip = Vector3(0.045, -0.105, 0.0); po = "cup"; b = b * Basis(Vector3(0, 1, 0), 0.7 * smoothstep(0.4, 0.62, u))
		"knock":
			b = _aimed(Vector3(-0.1, 0.72, -0.6), Vector3(-0.35, -0.2, 0.9), true); tip = Vector3(-0.012, -0.10, 0.0); po = "fist"
			at -= dir * 0.075 * absf(cos(clampf((u - 0.25) / 0.5, 0.0, 1.0) * PI * 3.0)); k = smoothstep(0.0, 0.22, u) * (1.0 - smoothstep(0.78, 1.0, u))
		_: b = _aimed(dir + Vector3(0, 0.12, 0), Vector3(-0.35, -0.9, 0.0), true)
	if k > 0.15: R.goal = ArmRig.named(po)
	return _ease(from, Transform3D(b, at - b * tip), k)

## something held up between the fingertips of both hands, turned this way and that
func _offer(o: Dictionary) -> Array:
	var w := clampf(float(o.w), 0.018, 0.30); var e := smoothstep(0.0, 0.3, float(o.t)); var a := sin(float(o.turn.x)); var v := sin(float(o.turn.y))
	var c := Vector3(0.10, -0.42, -0.30).lerp(Vector3(0, 0, -float(o.d)), e); var tip := Vector3(0.048, -0.125, 0.012); var low := 0.35 * w
	var rb := _aimed(Vector3(-0.52 - 0.10 * a, 0.62, -0.42 + 0.14 * v), Vector3(-0.80, -0.30, -0.35 + 0.2 * a), true); var lb := _aimed(Vector3(0.52 - 0.10 * a, 0.62, -0.42 - 0.14 * v), Vector3(0.80, -0.30, -0.35 - 0.2 * a), false)
	R.goal = ArmRig.mix(ArmRig.named("pinch"), ArmRig.named("cup"), smoothstep(0.03, 0.10, w)); L.goal = R.goal
	return [Transform3D(rb, c + Vector3(w * 0.92, -low, 0.012 * a) - rb * tip), Transform3D(lb, c + Vector3(-w * 0.92, -low, -0.012 * a) - lb * Vector3(-tip.x, tip.y, tip.z))]

## the body held by its ankles, if any
func _hauled():
	var rem = game.modules.get("sys_remains") if game.get("modules") != null else null
	return rem if rem != null and rem.drag != null else null

## a hand closed round each shin, just above the foot
func _fight() -> Dictionary:
	var f = game.modules.get("sys_fight") if game.get("modules") != null else null
	var h: Dictionary = f.hands() if f != null else {}
	if game.vm.get("stowed") != null: game.vm.stowed = bool(h.get("free", false))
	return h

## palms on one of the dead: both of them, or the left while the right does what is in it
func _brace(vm, dt: float) -> Array:
	var h := _fight(); var inv: Transform3D = vm.global_transform.affine_inverse(); var palm: Vector3 = (inv.basis * (h.palm as Vector3)).normalized(); var out: Array = []
	var both: Array = [] if h.free or vm.model == null else _hold(vm, dt)
	for right in [true, false]:
		if right and not both.is_empty(): out.append(both[0]); continue
		var rig: ArmRig = R if right else L; var s := shoulder_r if right else shoulder_l; var at: Vector3
		if right and h.r == Vector3.ZERO: out.append(Transform3D(_rot(-0.5, -0.2, -0.35) * G, Vector3(0.25, -0.40, -0.27))); R.goal = ArmRig.named("fist"); continue
		at = inv * (h.r if right else h.l); var d := at - s; at = s + d.normalized() * minf(d.length(), 0.60)
		var bs := _aimed(Vector3(-0.30 if right else 0.30, 1.0, -0.25), palm, right); out.append(Transform3D(bs, rig.wrist_for(at, bs, 0.012))); rig.goal = ArmRig.named("flat")
	return out

func _ankles(rem) -> Array:
	var inv: Transform3D = game.vm.global_transform.affine_inverse(); var g: Array = rem.grips(); var a: Vector3 = inv * (g[0] as Vector3); var b: Vector3 = inv * (g[1] as Vector3)
	if a.x < b.x: var c := a; a = b; b = c
	# along the shin, from the knee to the ankle
	var way: Vector3 = (inv.basis * (g[2] as Vector3)).normalized(); var out: Array = []; var pull := sin(_walk * 2.0) * 0.008
	for right in [true, false]:
		var at: Vector3 = (a if right else b) - way * 0.055 + Vector3(0, pull, 0); var s := shoulder_r if right else shoulder_l; var d := at - s; at = s + d.normalized() * minf(d.length(), 0.60)
		var bs := Basis(Quaternion(Vector3.UP, way)) * _rot(0.0, 0.35 if right else -0.35, 0.0) * G; var rig: ArmRig = R if right else L
		out.append(Transform3D(bs, rig.wrist_for(at, bs, 0.045)))
	R.goal = ArmRig.rod(0.042, false); L.goal = R.goal
	return out

# ------------------------------------------------------------------ jobs
func _job() -> String:
	var a = game.get("action")
	if a == null or not a is Dictionary: return ""
	var s := String(a.label).to_lower()
	for k in JOBS:
		if s.begins_with(k): return JOBS[k]
	return "tinker"

## both hands for what is being done. Returns [right, left] in view space.
func _do_job(job: String, dt: float) -> Array:
	var a: Dictionary = game.action; var t: float = a.t; var left: float = float(a.dur) - t
	var into := smoothstep(0.0, 0.35, t); var out := smoothstep(0.0, 0.3, left)
	var w := sin(t * 6.0); var w2 := sin(t * 3.7 + 1.0)
	var r := Transform3D(); var l := Transform3D(); var held := ""
	R.goal = ArmRig.named("cup"); L.goal = R.goal
	match job:
		"wash":
			# one hand over the other, turning, under the water
			var c := Vector3(0.0, -0.20 + 0.01 * w2, -0.40); var f := t * 5.2; _wetness = 1.0
			r = Transform3D(_aimed(Vector3(-0.85, 0.05 + 0.18 * sin(f), -0.45), Vector3(0.1, -0.8, 0.5 + 0.3 * cos(f)), true), c + Vector3(0.10, 0.025 + 0.012 * cos(f), 0.05) + Vector3(0.03 * sin(f), 0, 0))
			l = Transform3D(_aimed(Vector3(0.85, 0.05 - 0.18 * sin(f), -0.45), Vector3(-0.1, 0.85, -0.45 - 0.3 * cos(f)), false), c + Vector3(-0.10, -0.022 - 0.012 * cos(f), 0.04) - Vector3(0.03 * sin(f), 0, 0))
			R.goal = ArmRig.mix(ArmRig.named("cup"), ArmRig.named("open"), 0.5 + 0.4 * sin(f * 0.7)); L.goal = ArmRig.mix(ArmRig.named("cup"), ArmRig.named("open"), 0.5 - 0.4 * sin(f * 0.7))
		"drink", "eat", "pill":
			# up to the mouth, a few times; the other hand steadies a can or stays down
			var n := maxf(1.0, roundf(float(a.dur) / 1.7)) if job == "eat" else 1.0
			var u := fposmod(t / float(a.dur) * n, 1.0); var up := smoothstep(0.1, 0.42, u) * (1.0 - smoothstep(0.72, 1.0, u))
			held = "bottle" if job == "drink" else ("" if job == "pill" else "can")
			var tip := (0.95 if job == "drink" else 0.35) * smoothstep(0.35, 0.6, u) * (1.0 - smoothstep(0.7, 0.9, u))
			var b := Basis(Vector3(1, 0, 0), 0.15 + tip) * Basis(Vector3(0, 0, 1), 0.18) * G
			var low := Vector3(0.12, -0.24, -0.42); var high := Vector3(0.015, -0.135, -0.215)
			if job == "pill": b = _aimed(Vector3(-0.35, 0.75, 0.25), Vector3(-0.3, 0.5, 0.9), true); R.goal = ArmRig.named("cup"); r = Transform3D(b, low.lerp(Vector3(0.05, -0.26, -0.20), up))
			else: R.goal = ArmRig.rod(0.030, false); r = Transform3D(b, R.wrist_for(low.lerp(high, up), b, 0.032))
			l = _mirt(Transform3D(_rot(-0.45, 0.2, 0.35) * G, Vector3(0.22, -0.40, -0.28))); L.goal = ArmRig.named("rest")
		"smoke":
			# between two fingers: up for a long draw, down again while the smoke goes
			var us := fposmod(t / 2.5, 1.0); var ups := smoothstep(0.05, 0.30, us) * (1.0 - smoothstep(0.55, 0.80, us)); held = "cigarette"
			r = Transform3D(_aimed(Vector3(-0.62, 0.72, 0.05), Vector3(-0.35, -0.15, 0.95), true), Vector3(0.17, -0.27, -0.40).lerp(Vector3(0.095, -0.19, -0.235), ups)); R.goal = ArmRig.mix(ArmRig.named("open"), ArmRig.named("rest"), 0.35)
			l = _mirt(Transform3D(_rot(-0.45, 0.2, 0.35) * G, Vector3(0.22, -0.40, -0.28))); L.goal = ArmRig.named("rest")
		"stitch":
			# the left arm laid across; the right draws the thread through and up, over and over
			var fs := Vector3(-0.02, -0.125, -0.41); var sb := _aimed(Vector3(0.93, 0.25, -0.18), Vector3(0.05, -0.55, 0.75), false); l = Transform3D(sb, fs + Vector3(0.05, 0.0, 0.0)); L.goal = ArmRig.mix(ArmRig.named("rest"), ArmRig.named("fist"), 0.7)
			var q := fposmod(t * 0.62, 1.0); var draw := smoothstep(0.25, 0.75, q) * (1.0 - smoothstep(0.86, 1.0, q)); held = "needle"
			r = Transform3D(_aimed(Vector3(-0.75, -0.35 + 0.35 * draw, -0.5), Vector3(-0.3, -0.85, 0.25), true), l.origin + sb.y.normalized() * (0.10 + 0.02 * floorf(fposmod(t * 0.62, 3.0))) + Vector3(0.105, 0.075 + 0.11 * draw, 0.085 + 0.03 * draw)); R.goal = ArmRig.named("pinch")
		"bandage", "inject":
			# the left forearm held across the view, the right hand winding round it
			var fa := Vector3(-0.02, -0.115, -0.42); var ang := t * 4.4
			var lb := _aimed(Vector3(0.93, 0.25, -0.18), Vector3(0.05, -0.25, 0.9), false); l = Transform3D(lb, fa + Vector3(0.05, 0.0, 0.0)); L.goal = ArmRig.mix(ArmRig.named("rest"), ArmRig.named("fist"), 0.55)
			var ax := lb.y.normalized(); var at := l.origin + ax * (0.115 + 0.03 * sin(t * 0.9)); held = "roll" if job == "bandage" else "syringe"
			if job == "bandage":
				var o := Basis(ax, ang) * (Vector3(0, 1, 0) - ax * ax.y).normalized() * 0.075
				r = Transform3D(_aimed(Vector3(-0.6, 0.35, -0.55), Vector3(-0.5, -0.7, 0.2), true), at + o + Vector3(0.09, -0.07, 0.10))
				R.goal = ArmRig.named("pinch")
			else:
				var push := smoothstep(0.3, 0.45, t / float(a.dur))
				r = Transform3D(_aimed(Vector3(-0.75, -0.25, -0.5), Vector3(-0.3, -0.9, 0.2), true), at + Vector3(0.13, 0.12 - 0.05 * push, 0.09)); R.goal = ArmRig.named("pinch")
		"read":
			held = "book"
			var c2 := Vector3(0.0, -0.20 + 0.004 * sin(t * 1.5), -0.40); var turn := fposmod(t, 3.2); var tk := sin(clampf((turn - 2.4) / 0.8, 0.0, 1.0) * PI)
			r = Transform3D(_aimed(Vector3(-0.25, 0.55, -0.6), Vector3(-0.55, 0.55, 0.45), true), c2 + Vector3(0.150 - 0.12 * tk, -0.088 + 0.11 * tk, 0.035 + 0.05 * tk)); l = Transform3D(_aimed(Vector3(0.30, 0.55, -0.6), Vector3(0.45, 0.62, 0.45), false), c2 + Vector3(-0.150, -0.088, 0.035))
			L.goal = ArmRig.mix(ArmRig.named("flat"), ArmRig.named("open"), 0.5); R.goal = ArmRig.mix(L.goal, ArmRig.named("pinch"), tk)
		"listen":
			l = Transform3D(_aimed(Vector3(0.15, 0.95, -0.1), Vector3(0.05, 0.1, -1.0), false), Vector3(-0.20, -0.17, -0.40)); L.goal = ArmRig.named("flat")
			r = Transform3D(_rot(-0.45, 0.2, 0.35) * G, Vector3(0.23, -0.40, -0.28)); R.goal = ArmRig.named("rest")
		"rummage":
			var s1 := sin(t * 5.1); var s2 := sin(t * 4.3 + 1.7)
			r = Transform3D(_aimed(Vector3(-0.25, -0.35 + 0.15 * s1, -0.9), Vector3(-0.55, -0.8, 0.1), true), Vector3(0.115 + 0.05 * s2, -0.205 + 0.025 * s1, -0.36 - 0.07 * s1))
			l = Transform3D(_aimed(Vector3(0.25, -0.35 - 0.15 * s2, -0.9), Vector3(0.55, -0.8, 0.1), false), Vector3(-0.115 - 0.05 * s1, -0.205 - 0.025 * s2, -0.36 + 0.07 * s2))
			R.goal = ArmRig.mix(ArmRig.named("open"), ArmRig.named("pinch"), 0.5 + 0.5 * sin(t * 7.0)); L.goal = ArmRig.mix(ArmRig.named("open"), ArmRig.named("pinch"), 0.5 + 0.5 * sin(t * 6.1 + 2.0))
		"pick", "tinker":
			var c3 := Vector3(0.0, -0.16, -0.44); var tw := 0.35 * w if job == "tinker" else 0.10 * sin(t * 11.0)
			r = Transform3D(_aimed(Vector3(-0.45, 0.15, -0.85), Vector3(-0.5, -0.8, 0.1), true) * Basis(Vector3(0, 1, 0), tw), c3 + Vector3(0.095, -0.045, 0.14) + Vector3(0, 0, -0.006 * w2)); l = Transform3D(_aimed(Vector3(0.5, 0.15, -0.8), Vector3(0.5, -0.8, 0.1), false), c3 + Vector3(-0.10, -0.055, 0.13)); held = "driver" if job == "tinker" else "pick"
			R.goal = ArmRig.named("pinch"); L.goal = R.goal
		"hammer", "wrench":
			# the left hand steadies the work; the right strikes, and comes back slower than it goes down
			var hz := fposmod(t * 1.75, 1.0); var hit := smoothstep(0.0, 0.62, hz) * (1.0 - smoothstep(0.62, 0.74, hz)); held = "hammer" if job == "hammer" else "wrench"
			var ab := _rot(-0.55 + 1.15 * hit, 0.35, 0.15) * G; r = Transform3D(ab, R.wrist_for(Vector3(0.17, -0.26 + 0.17 * hit, -0.42 + 0.09 * hit), ab, 0.0145)); R.goal = ArmRig.rod(0.0145)
			if job == "wrench": ab = _rot(0.35 + 0.5 * w2, 0.5, 0.5) * G; r = Transform3D(ab, R.wrist_for(Vector3(0.13, -0.19 + 0.03 * w2, -0.42), ab, 0.0145))
			l = Transform3D(_aimed(Vector3(0.45, 0.35, -0.85), Vector3(0.35, -0.9, -0.1), false), Vector3(-0.17, -0.23, -0.36)); L.goal = ArmRig.named("pinch")
		"pry":
			var p := 0.5 + 0.5 * sin(t * 3.0); held = "bar"
			var pb := _rot(0.25 - 0.55 * p, 0.25, 0.55) * G; r = Transform3D(pb, R.wrist_for(Vector3(0.13, -0.22 - 0.05 * p, -0.38 + 0.07 * p), pb, 0.012)); l = Transform3D(pb, L.wrist_for(Vector3(0.13, -0.22 - 0.05 * p, -0.38 + 0.07 * p) + pb.z * 0.13, pb, 0.012))
			R.goal = ArmRig.rod(0.012); L.goal = R.goal
		"haul":
			var h := 0.5 + 0.5 * sin(t * 4.0); var b3 := _aimed(Vector3(-0.15, 0.15, -0.95), Vector3(-0.8, -0.35, 0.0), true)
			r = Transform3D(b3, Vector3(0.16, -0.24 - 0.07 * h, -0.42 + 0.12 * h)); l = _mirt(Transform3D(b3, Vector3(0.16, -0.24 - 0.07 * (1.0 - h * 0.6), -0.42 + 0.10 * h))); R.goal = ArmRig.rod(0.016); L.goal = R.goal
		"turn", "pour":
			var b4 := _aimed(Vector3(-0.25, 0.1, -0.95), Vector3(-0.3, -0.95, 0.0), true) * Basis(Vector3(0, 1, 0), (0.55 * w2 if job == "turn" else 0.25 + 0.05 * w2))
			r = Transform3D(b4, Vector3(0.12, -0.20, -0.36)); held = "" if job == "turn" else "bottle"
			if job == "pour": var b5 := _rot(-0.2 + 0.03 * w2, 0.2, 0.9) * G; r = Transform3D(b5, R.wrist_for(Vector3(0.08, -0.19, -0.42), b5, 0.032)); R.goal = ArmRig.rod(0.030, false)
			l = _mirt(Transform3D(_rot(-0.45, 0.2, 0.35) * G, Vector3(0.22, -0.40, -0.28))); L.goal = ArmRig.named("rest")
		"cut":
			held = "knife"; var c4 := 0.5 + 0.5 * sin(t * 5.0)
			var kb := _rot(-0.95, 0.35, 0.3) * G; r = Transform3D(kb, R.wrist_for(Vector3(0.10, -0.25, -0.38 + 0.08 * c4), kb, 0.0125)); R.goal = ArmRig.rod(0.0125)
			l = Transform3D(_aimed(Vector3(0.35, -0.3, -0.9), Vector3(0.3, -0.9, 0.0), false), Vector3(-0.13, -0.27, -0.36))
	var rest_r := Transform3D(_rot(-0.5, 0.2, 0.35) * G, Vector3(0.25, -0.46, -0.27))
	var e := into * out
	r = _ease(rest_r, r, e); l = _ease(_mirt(rest_r), l, e)
	_set_prop(held, String(a.label)); _carry_prop(held, r, l, t)
	return [r, l]

# ------------------------------------------------------------------ what a job has in its hands
func _set_prop(kind: String, label: String) -> void:
	var key := kind + (label if kind in ["can", "bottle"] else "")
	if key == _prop_key: return
	_prop_key = key
	if _prop != null: _prop.queue_free(); _prop = null
	if kind == "": return
	_prop = ArmProps.make(kind, label); game.vm.add_child(_prop)

func _carry_prop(kind: String, r: Transform3D, l: Transform3D, t: float) -> void:
	if _prop == null: return
	var hold := func(rr: float) -> Transform3D: return Transform3D(r.basis * G.inverse(), r.origin + r.basis * Vector3(ArmRig.PALM_X + rr, ArmRig.ROD_Y, 0.0))
	match kind:
		"bottle", "can": _prop.transform = hold.call(0.032)
		"hammer", "wrench": _prop.transform = hold.call(0.0145)
		"knife", "bar": _prop.transform = hold.call(0.0125)
		"book": _prop.transform = Transform3D(Basis(Vector3(1, 0, 0), 0.95), (r.origin + l.origin) * 0.5 * Vector3(0, 1, 1) + Vector3(0, 0.085, -0.075))
		"cigarette": _prop.transform = r * Transform3D(Basis(Vector3(0, 0, 1), PI * 0.5) * Basis(Vector3(1, 0, 0), 0.12), Vector3(-0.012, -0.142, 0.010))
		"roll", "syringe", "driver", "pick", "needle": _prop.transform = Transform3D(r.basis * Basis(Vector3(1, 0, 0), PI) if kind != "roll" else r.basis, r.origin + r.basis * Vector3(0.048, -0.125, 0.012))
	if kind == "needle":
		# the thread, from the eye of the needle to the last stitch
		var th: Node3D = _prop.get_node("thread"); var eye := _prop.transform * Vector3.ZERO; var last := l.origin + l.basis * Vector3(-0.030, 0.085, 0.012); var way := last - eye
		var up2 := way.normalized(); var side := up2.cross(Vector3(0, 0, 1)).normalized(); th.transform = _prop.transform.affine_inverse() * Transform3D(Basis(side, up2 * way.length(), side.cross(up2)), (eye + last) * 0.5)
	if kind == "roll": _prop.rotate_object_local(Vector3(0, 0, 1), t * 3.0)
