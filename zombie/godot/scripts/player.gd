class_name Player
extends RefCounted
## First-person movement and collision, inventory and equipment, survival stats, skills and traits.

const XP_SKILLS := ["fitness", "strength", "sprinting", "lightfoot", "blunt", "blade", "firearms", "carpentry", "engineering", "firstaid", "scavenging", "cooking", "farming"]

var pos := Vector3.ZERO
var vel := Vector3.ZERO
var yaw := 0.0
var pitch := 0.0
var on_ground := true
var crouch := false
var crouch_t := 0.0
var sprinting := false
var moving := false
var speed := 0.0
var inv := Inventory.new()
var equipped = null                 # uid of the stack in hand
var hotbar: Array = [null, null, null, null, null, null, null, null]
## what is worn, inside out on the body: base, torso, vest, outer; under, legs; socks, feet; head, face, hands, back
const WEAR := ["head", "face", "base", "torso", "vest", "outer", "hands", "under", "legs", "socks", "feet", "back"]
var worn := {"head": null, "face": null, "base": null, "torso": null, "vest": null, "outer": null, "hands": null, "under": null, "legs": null, "socks": null, "feet": null, "back": null}
var stats := Stats.new()
var xp := {}
var bonus := {}
var book_until := {}
var traits := {}
var occupation := "unemployed"
var name := "Survivor"
var flashlight_on := false
var noise := 0.0                    # how far away movement can be heard
var visibility := 0.5
var head_bob := Vector3.ZERO
var fall_vel := 0.0
var sleeping := false
var kills := 0
var inside := false
var bloody := 0.0
var recoil_pitch := 0.0
var cam_shake := 0.0
var landed := 0.0
var jumped := false
var stepped := false
var load_slow := 1.0                 # what is being carried in both arms slows the walk (1 = nothing)
var lit := 0.0                       # standing in lamplight after dark, 0..1
var step_surface := "grass"
var _step_dist := 0.0
var _stand_y := INF
var _was := Vector3.INF              # where the last update left the body
## scripted walking (tests, cut-scenes): a world-space direction used instead of the keys while it is not zero
var auto_dir := Vector3.ZERO
var auto_sprint := false
var _bob := 0.0
signal level_up(skill: String, level: int)

func _init() -> void:
	for s in XP_SKILLS:
		xp[s] = 0.0; bonus[s] = 0

static func xp_for_level(l: int) -> float:
	return 75.0 * l * (l + 1)

func raw_level(id: String) -> int:
	var l := 0
	while l < 10 and float(xp.get(id, 0.0)) >= xp_for_level(l + 1):
		l += 1
	return l

func level(id: String) -> int:
	return mini(10, raw_level(id) + int(bonus.get(id, 0)))

func skill_progress(id: String) -> float:
	var l := raw_level(id)
	if l >= 10:
		return 1.0
	return (float(xp[id]) - xp_for_level(l)) / (xp_for_level(l + 1) - xp_for_level(l))

func gain_xp(id: String, amt: float, now: float) -> void:
	var before := level(id)
	var mult := 3.0 if float(book_until.get(id, 0.0)) > now else 1.0
	xp[id] = float(xp.get(id, 0.0)) + amt * mult
	var after := level(id)
	if after > before:
		level_up.emit(id, after)

func eye() -> Vector3:
	return Vector3(pos.x, pos.y + (1.62 - crouch_t * 0.6), pos.z)

func forward() -> Vector3:
	return Vector3(-sin(yaw) * cos(pitch), sin(pitch), -cos(yaw) * cos(pitch))

func capacity() -> float:
	var c := 18.0 + level("strength") * 1.6
	if traits.has("strong"): c += 3.0
	if traits.has("weak"): c -= 3.0
	for s in worn.values():
		if s != null:
			var cl = Items.def(s.id).get("cloth")
			if cl != null:
				c += float(cl.get("capacity", 0.0))
	return c

func weight() -> float:
	var w := inv.weight()
	for s in worn.values():
		if s != null:
			w += float(Items.def(s.id).weight) * 0.3
	return w

func weight_ratio() -> float:
	return weight() / maxf(1.0, capacity())

func equipped_stack():
	return inv.by_uid(equipped)

## how much a garment is worth now: wet cloth hardly warms (wool still does), holes let the wind in
static func garment(s: Dictionary, key: String) -> float:
	var cl: Dictionary = Items.def(s.id).get("cloth", {}); var v := float(cl.get(key, 0.0)); var holes := maxi(0, int(s.get("holes", 0)) - int(s.get("patch", 0)))
	if key == "insul": return v * (1.0 - float(s.get("wet", 0.0)) * (0.3 if cl.get("wool", false) else 0.75)) * maxf(0.3, 1.0 - holes * 0.12)
	return v * maxf(0.25, 1.0 - holes * 0.14)

func insulation() -> float:
	var i := 0.0
	for s in worn.values():
		if s != null: i += garment(s, "insul")
	return clampf(i, 0.0, 2.2)

## the garments that lie over a spot of the body, from the outside in: [slot, stack]
func cover(part: String, spot := "") -> Array:
	var slots: Array = []
	if part == "head": slots = ["face"] if spot in ["face", "neck"] else ["head"]
	elif part == "torso": slots = ["outer", "vest", "torso", "base"]
	elif part.begins_with("arm"): slots = ["hands"] if spot == "hand" else ["outer", "torso", "base"]
	elif part.begins_with("leg"): slots = ["feet", "socks"] if spot == "foot" else ["legs", "under"]
	var out: Array = []
	for q in slots:
		if worn.get(q) != null and not (q == "base" and part.begins_with("arm") and spot != "upper arm" and String(worn[q].id) == "tshirt"): out.append([q, worn[q]])
	# a helmet's strap and rim are no help at the throat, but it does shield the face a little
	if part == "head" and spot == "face" and worn.get("head") != null and String(worn.head.id) == "helmet": out.append(["head", worn.head])
	return out

## the chance that what is worn stops it, layer by layer. Takes a body part ("armL"), or a slot as before ("torso", "legs").
func protection(slot: String, spot := "") -> Dictionary:
	var part := {"legs": "legL", "feet": "legL", "hands": "armL"}.get(slot, slot) as String
	if slot == "feet": spot = "foot"
	elif slot == "hands": spot = "hand"
	elif slot == "head" and spot == "": spot = "scalp"
	var b := 1.0; var c := 1.0
	for q in cover(part, spot):
		b *= 1.0 - garment(q[1], "bite"); c *= 1.0 - garment(q[1], "scratch")
	return {"bite": 1.0 - b, "scratch": 1.0 - c}

## how dry the outer clothes keep a spot: 0 soaks at once, 1 never
func shed(part := "torso") -> float:
	var k := 1.0
	for q in cover(part, "foot" if part == "feet" else ("scalp" if part == "head" else "")): k *= 1.0 - garment(q[1], "rain")
	return 1.0 - k

## Is a movement action held? Asks Settings (which knows the player's own key bindings, and whether sprint is a
## toggle); until Settings can answer, the default physical key.
static func _pad_move() -> Vector2:
	var tree := Engine.get_main_loop() as SceneTree; var s = tree.root.get_node_or_null("Settings") if tree != null else null
	return s.pad.move if s != null and s.get("pad") != null and s.pad.using else Vector2.ZERO

static func key_down(action: String, fallback: Key) -> bool:
	var st = Engine.get_main_loop().root.get_node_or_null("Settings") if Engine.get_main_loop() is SceneTree else null
	if st != null and st.has_method("key_down"):
		return bool(st.key_down(action))
	return Input.is_physical_key_pressed(fallback)

static func damp(a: float, b: float, k: float, dt: float) -> float:
	return lerpf(a, b, 1.0 - exp(-k * dt))

func update(dt: float, control: bool, now: float) -> void:
	var st := stats
	var wr := weight_ratio()
	landed = 0.0; jumped = false; stepped = false
	# put somewhere else since the last frame (out of a car, off a ladder, through a window): the ground there is
	# what counts, or a raised floor would be taken for a wall and throw the body out of the house
	if not _was.is_finite() or pos.distance_squared_to(_was) > 0.16: _stand_y = pos.y
	pitch += recoil_pitch * dt * 12.0
	recoil_pitch = damp(recoil_pitch, 0.0, 10.0, dt)
	pitch = clampf(pitch, -1.5, 1.5)
	var fx := 0.0; var fz := 0.0
	if control and not sleeping:
		if key_down("forward", KEY_W): fz -= 1.0
		if key_down("back", KEY_S): fz += 1.0
		if key_down("left", KEY_A): fx -= 1.0
		if key_down("right", KEY_D): fx += 1.0
	var l := sqrt(fx * fx + fz * fz); var share := 1.0
	if l > 0.0:
		fx /= l; fz /= l
		var st2 := _pad_move()
		if st2.length() > 0.05: share = clampf(st2.length() * 1.05, 0.3, 1.0); var q := st2.normalized(); fx = q.x; fz = q.y        # a stick goes any way, at any pace
	var want_sprint := control and key_down("sprint", KEY_SHIFT) and fz < 0.0 and not crouch and st.can_sprint(wr) and load_slow > 0.9
	var scripted := auto_dir.x != 0.0 or auto_dir.z != 0.0
	if scripted:
		l = 1.0; want_sprint = auto_sprint and not crouch
	sprinting = want_sprint and l > 0.0
	var base := 1.6 if crouch else (6.0 + level("sprinting") * 0.12 + (0.4 if traits.has("athletic") else 0.0) if sprinting else 3.3)
	if traits.has("obese"): base *= 0.93
	base *= st.speed_mult(wr) * load_slow * (1.0 if sprinting else share)
	var cs := cos(yaw); var sn := sin(yaw)
	var wx := fx * cs + fz * sn; var wz := -fx * sn + fz * cs
	if scripted:
		var al := sqrt(auto_dir.x * auto_dir.x + auto_dir.z * auto_dir.z)
		wx = auto_dir.x / al; wz = auto_dir.z / al
	var accel := 12.0 if on_ground else 2.0
	vel.x = damp(vel.x, wx * base, accel, dt)
	vel.z = damp(vel.z, wz * base, accel, dt)
	fall_vel -= 16.0 * dt
	var prev := pos
	pos.y += fall_vel * dt
	var h := 1.8 - crouch_t * 0.6
	# a long step is taken in pieces, each one collided, so that a thin wall is never jumped at a low frame rate
	var mvx := vel.x * dt; var mvz := vel.z * dt
	var pieces := maxi(1, int(ceil(sqrt(mvx * mvx + mvz * mvz) / 0.2)))
	var top := -INF
	# what is a wall and what is a step is judged from the ground the player stands on (or last stood on): a jump
	# does not turn a waist-high wall into something to walk onto
	var feet := minf(pos.y, _stand_y)
	for _i in pieces:
		var bx := pos.x; var bz := pos.z
		pos.x = clampf(pos.x + mvx / pieces, -380.0, 380.0); pos.z = clampf(pos.z + mvz / pieces, -380.0, 380.0)
		var res := WorldData.resolve(Vector3(pos.x, feet, pos.z), 0.32, h + pos.y - feet, 0.45)
		if res.jam:
			# a gap narrower than the body: it does not go in
			pos.x = bx; pos.z = bz; vel.x = 0.0; vel.z = 0.0
			break
		pos.x = res.pos.x; pos.z = res.pos.z
		top = float(res.ground_y)
	var gy := WorldData.ground_y(pos.x, pos.z, pos.y)
	if top > gy:
		gy = top
	var wd := WorldData.water_depth(pos.x, pos.z)
	if wd > 0.4:
		vel *= exp(-dt * 3.0)
		gy = maxf(gy, WorldData.height_at(pos.x, pos.z))
	if pos.y <= gy + 0.02:
		if not on_ground and fall_vel < -9.0:
			var dmg := (-fall_vel - 9.0) * 6.0
			stats.add_wound("legL" if randf() < 0.5 else "legR", "fracture" if dmg > 25.0 else "scratch", dmg)
			cam_shake = 0.5
		if not on_ground and fall_vel < -3.0:
			landed = -fall_vel; stepped = true
		# up a step (a doorstep, a porch, a crate) the view rises quickly instead of jumping
		# (only a step: a hillside, however steep, is followed exactly)
		pos.y = gy if (gy - pos.y < 0.1 or gy <= WorldData.height_at(pos.x, pos.z) + 0.001) else minf(gy, pos.y + 6.0 * dt)
		fall_vel = maxf(0.0, fall_vel); on_ground = true
		_stand_y = gy
	elif pos.y > gy + 0.35:
		on_ground = false
	elif fall_vel <= 0.0:
		pos.y = damp(pos.y, gy, 20.0, dt); on_ground = true; fall_vel = 0.0
		_stand_y = gy
	var moved := Vector2(pos.x - prev.x, pos.z - prev.z).length()
	speed = moved / maxf(dt, 1e-4)
	moving = speed > 0.3
	crouch_t = damp(crouch_t, 1.0 if crouch else 0.0, 10.0, dt)
	if on_ground and moving:
		_step_dist += moved
		var stride := 1.9 if sprinting else (0.9 if crouch else 1.45)
		if _step_dist > stride:
			_step_dist = 0.0; stepped = true
	var n := 0.0
	if moving:
		n = 16.0 if sprinting else (2.0 if crouch else 6.5)
	n *= 1.0 - level("lightfoot") * 0.06
	if traits.has("clumsy"): n *= 1.5
	noise = n
	visibility = clampf((0.45 if crouch else 0.85) + (0.6 if flashlight_on else 0.0) + (0.2 if sprinting else 0.0) + lit * 0.35, 0.0, 1.4)
	_was = pos
	_bob += moved * (1.6 if sprinting else 2.2)
	var amp := minf(1.0, speed / 5.0) * (1.0 if on_ground else 0.0)
	head_bob = Vector3(sin(_bob) * 0.03 * amp, absf(cos(_bob)) * 0.05 * amp, 0.0)
	cam_shake = maxf(0.0, cam_shake - dt * 2.0)
	# indoors: on the floor of a building of the town (floors the player has laid carry a negative id: a bare
	# foundation is not a room)
	inside = false
	for fl in WorldData.floors:
		if pos.x > fl[0] and pos.x < fl[2] and pos.z > fl[1] and pos.z < fl[3] and absf(float(fl[4]) - pos.y) < 1.0 and (fl.size() < 6 or int(fl[5]) >= 0):
			inside = true; break
	step_surface = "wood" if inside else "grass"
	if sprinting:
		gain_xp("sprinting", dt * 0.8, now); gain_xp("fitness", dt * 0.5, now)
	if crouch and moving: gain_xp("lightfoot", dt * 0.5, now)
	if wr > 1.0 and moving: gain_xp("strength", dt * 0.3, now)

func jump() -> void:
	if on_ground and stats.stamina > 8.0 and not crouch and not sleeping:
		fall_vel = 4.4; on_ground = false; stats.stamina -= 6.0; jumped = true

func to_dict() -> Dictionary:
	return {"pos": [pos.x, pos.y, pos.z], "yaw": yaw, "pitch": pitch, "inv": inv.to_rows(), "equipped": equipped, "hotbar": hotbar, "worn": worn.duplicate(true), "stats": stats.to_dict(), "xp": xp, "bonus": bonus, "books": book_until, "traits": traits.keys(), "occupation": occupation, "name": name, "kills": kills}

func from_dict(o: Dictionary) -> void:
	pos = Vector3(o.pos[0], o.pos[1], o.pos[2]); yaw = float(o.yaw); pitch = float(o.pitch)
	inv.load_rows(o.inv)
	equipped = null if o.equipped == null else int(o.equipped)
	hotbar = []
	for h in o.hotbar:
		hotbar.append(null if h == null else int(h))
	for k in worn: worn[k] = null
	for k in o.worn:
		var g = o.worn[k]
		if g == null: continue
		g = (g as Dictionary).duplicate(true); g["uid"] = int(g.get("uid", Inventory.new_uid())); g["n"] = 1; Inventory.bump_uid(g.uid)
		var at := String(Items.def(g.id).get("cloth", {}).get("slot", k))      # an older save knew six places, not twelve
		if worn.get(at) == null: worn[at] = g
		else: inv.stacks.append(g)
	stats.from_dict(o.stats)
	for k in o.xp: xp[k] = float(o.xp[k])
	for k in o.bonus: bonus[k] = int(o.bonus[k])
	book_until = o.get("books", {})
	traits = {}
	for t in o.traits: traits[t] = true
	occupation = String(o.occupation); name = String(o.name); kills = int(o.get("kills", 0))
