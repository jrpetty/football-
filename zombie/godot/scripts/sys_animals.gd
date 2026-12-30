extends Node
## Wildlife: deer in small herds, rabbits, wolf packs, and crows (animal_birds.gd). Bodies and clips are drawn by
## animal_bodies.gd; this file is their minds, their feet and what you can do with them.
##
## Every body is three circles in a row (rump, shoulders, head). A step that would leave any of them inside a wall,
## a trunk or water is not taken, so an animal is always somewhere it fits. Those near the player think and move
## every frame; further out they do both less often, and beyond FROZEN they wait.
##
##   list                                every animal (Animal: kind, pos, yaw, hp, state, dead...)
##   damage(a, amount, dir, by)          by = "player", "zombie", "animal" or "world"; true when it dies
##   in_arc(origin, dir, reach, cos)     the living within a swing
##   nearest(pos, r, kind := "")         the closest living one
##   scare(pos, r)                       everything within r runs from pos
##   spawn(kind, x, z, group := null)    null when there is no room there
##   howl(pos), bitten(part)             signals

signal killed(animal, by)

const Bodies := preload("res://scripts/animal_bodies.gd")
const Birds := preload("res://scripts/animal_birds.gd")

## per kind: circles = [metres ahead of the middle, radius]; shot = body capsule [y, z0, z1, r], head [y, z, r]
const SPEC := {
	"deer": {"hp": 90.0, "walk": 1.3, "trot": 3.9, "run": 9.0, "accel": 7.0, "turn": 3.4, "sense": 32.0, "h": 1.3, "r": 0.5, "meat": 4, "name": "deer", "secs": 7.0,
		"circles": [[-0.44, 0.23], [0.24, 0.23], [0.74, 0.15]], "feet": [0.36, -0.42], "body": [0.80, -0.48, 0.34, 0.23], "head": [1.30, 0.80, 0.14], "low": [0.25, 0.95, 0.14]},
	"rabbit": {"hp": 12.0, "walk": 1.0, "trot": 2.2, "run": 7.0, "accel": 16.0, "turn": 9.0, "sense": 14.0, "h": 0.3, "r": 0.16, "meat": 1, "name": "rabbit", "secs": 3.0,
		"circles": [[-0.08, 0.10], [0.10, 0.09]], "feet": [0.09, -0.06], "body": [0.12, -0.12, 0.17, 0.12], "head": [0.17, 0.17, 0.05], "low": [0.10, 0.17, 0.05]},
	"wolf": {"hp": 110.0, "walk": 1.25, "trot": 3.4, "run": 8.5, "accel": 9.0, "turn": 5.0, "sense": 45.0, "h": 0.9, "r": 0.42, "meat": 2, "name": "wolf", "secs": 7.0,
		"circles": [[-0.36, 0.19], [0.22, 0.19], [0.62, 0.13]], "feet": [0.29, -0.35], "body": [0.60, -0.42, 0.30, 0.19], "head": [0.88, 0.68, 0.13], "low": [0.35, 0.70, 0.13]},
}
const DRAWN := 165.0
const FROZEN := 220.0
const TARGET := 60
const REFILL := 45
const CARCASS := 600.0
const N := WorldData.NAV_N
const TOWN_GAP := 30.0

class Group:
	var id := 0
	var kind := ""
	var members: Array = []
	var home := Vector2.ZERO          # where they mean to be just now
	var move_t := 0.0
	# packs
	var mode := "roam"                # roam rest stalk attack warn hunt feed flee
	var t := 0.0
	var tick := 0.0
	var hunger := 0.4
	var morale := 1.0
	var provoked := 0.0
	var quarry = null                 # the animal they are after
	var lunge_t := 0.0
	var spin := 1.0
	var out_t := 0.0                  # how long they could not get at the player
	var bites := 0

class Animal:
	var id := 0
	var kind := ""
	var model := ""
	var spec: Dictionary
	var pos := Vector3.ZERO
	var yaw := 0.0
	var speed := 0.0
	var hp := 1.0
	var max_hp := 1.0
	var state := "graze"
	var t := 0.0
	var wait := 4.0
	var goal := Vector2.ZERO
	var want := 0.0                   # speed it wants
	var head_yaw := 0.0               # heading it wants
	var steer := 0.0                  # heading it takes to get round things
	var steer_t := 0.0
	var side := 1.0
	var back_t := 0.0
	var way_t := 0.0                  # going round something: this heading, whatever it wants
	var way := 0.0
	var spin := 0.0                   # turning the long way round, because the short way is blocked
	var spin_t := 0.0
	var stuck := 0.0
	var aware := 0.0
	var threat := Vector3.ZERO
	var look := 0.0
	var look_at := INF                # world yaw it looks along, or INF
	var body = null
	var scale := 1.0
	var bright := 1.0
	var warm := 0.0
	var group: Group = null
	var dead := false
	var dead_t := 0.0
	var butchered := false
	var meat_left := 0
	var bleed := 0.0
	var trail := 0.0
	var act := ""                     # a clip that plays out before anything else (bite, hit, howl)
	var bitten := false
	var cool := 0.0
	var prey = null                   # how the dead see it
	var near: Array = []              # colliders around it
	var near_at := Vector2(1e9, 0)
	var near_v := -1
	var near_r := 0.0
	var tick := 0.0
	var skip := 0.0                   # time saved up while it is far away
	var zed_t := 0.0
	var see_t := 0.0
	var seen := false
	var tired := 0.0
	var zig := 0.0
	var gait := ""
	var v_ema := 0.0
	var snd := 0.0

var game
var bodies
var birds
var list: Array = []
var groups: Array = []
var rng := RandomNumberGenerator.new()
var debug_calm := false               # tests: nobody minds the player
var _next := 1
var _gid := 1
var _refill := 20.0
var _prey_t := 0.0
var _started := false
var _P := Vector3.ZERO
var _noise := 0.0
var _night := 0.0
var _aim: Animal = null
var _pub: Array = []
var _fire_at := Vector3.INF
var _wired := false
var _frame := 0
var _you: WorldData.Circle                 # you, as something to walk round

func _ready() -> void:
	bodies = Bodies.new(); bodies.name = "AnimalBodies"
	(game.world if game.get("world") != null and game.world is Node3D else self).add_child(bodies)
	birds = Birds.new(); birds.host = self; add_child(birds)
	rng.randomize()
	_you = WorldData.Circle.new(); _you.r = 0.26

func _exit_tree() -> void:
	if is_instance_valid(bodies): bodies.queue_free()

func _wire() -> void:
	if _wired or game.zombies == null: return
	_wired = true
	game.zombies.human_attacked.connect(_zombie_hits)

# ------------------------------------------------------------------ a game begins, is saved, is loaded
func clear() -> void:
	for a in list:
		if a.prey != null and game.zombies != null: game.zombies.remove_prey(a.prey)
	list.clear(); groups.clear(); bodies.clear(); birds.clear()
	_refill = 20.0; _aim = null; _loaded_ok = false

var _loaded_ok := false
func mod_started(new_game: bool) -> void:
	_wire()
	_P = game.player.pos
	if new_game: clear()
	if new_game or not _loaded_ok: populate()
	_loaded_ok = false; _started = true

func populate() -> void:
	for i in 90:
		if list.size() >= TARGET: break
		var x := rng.randf_range(-360.0, 360.0); var z := rng.randf_range(-360.0, 360.0)
		if not ok_spot(x, z) or Vector2(x + 170.0, z + 200.0).length() < 50.0: continue
		var r := rng.randf()
		if r < 0.42: spawn_herd(x, z)
		elif r < 0.9: spawn("rabbit", x, z)
		elif count("wolf") < 9: spawn_pack(x, z)

func count(kind := "") -> int:
	var n := 0
	for a in list:
		if not a.dead and (kind == "" or a.kind == kind): n += 1
	return n

func ok_spot(x: float, z: float) -> bool:
	if absf(x) > 362.0 or absf(z) > 362.0 or in_town(x, z, TOWN_GAP): return false
	return WorldData.water_depth(x, z) <= 0.0 and WorldData.slope_at(x, z) < 0.35

func in_town(x: float, z: float, gap: float) -> bool:
	var tw: Dictionary = WorldData.info.town
	return x > float(tw.x0) - gap and x < float(tw.x1) + gap and z > float(tw.z0) - gap and z < float(tw.z1) + gap

func spawn_herd(x: float, z: float) -> Group:
	var g := _group("deer"); g.home = Vector2(x, z)
	var n := rng.randi_range(2, 4)
	for k in n: spawn("deer", x + rng.randf_range(-6, 6), z + rng.randf_range(-6, 6), g, "stag" if k == 0 and rng.randf() < 0.65 else "doe")
	if g.members.is_empty(): groups.erase(g)
	return g

func spawn_pack(x: float, z: float) -> Group:
	var g := _group("wolf"); g.home = Vector2(x, z); g.hunger = rng.randf_range(0.2, 0.8)
	for k in 3: spawn("wolf", x + rng.randf_range(-4, 4), z + rng.randf_range(-4, 4), g)
	if g.members.is_empty(): groups.erase(g)
	return g

func _group(kind: String) -> Group:
	var g := Group.new(); g.id = _gid; _gid += 1; g.kind = kind
	g.move_t = rng.randf_range(20, 90); g.spin = 1.0 if rng.randf() < 0.5 else -1.0
	groups.append(g); return g

func spawn(kind: String, x: float, z: float, g: Group = null, model := "") -> Animal:
	var a := Animal.new()
	a.kind = kind; a.spec = SPEC[kind]
	a.model = model if model != "" else ("doe" if kind == "deer" else kind)
	a.scale = rng.randf_range(0.90, 1.0) if a.model == "doe" else rng.randf_range(0.96, 1.10)
	a.yaw = rng.randf() * TAU
	var found := false
	for i in 24:
		var q := Vector2(x, z) + (Vector2.ZERO if i == 0 else Vector2.from_angle(rng.randf() * TAU) * (0.4 + i * 0.25))
		if not _open(q.x, q.y): continue
		a.pos = Vector3(q.x, WorldData.height_at(q.x, q.y), q.y); a.near_v = -1
		if _fits(a, q.x, q.y, a.yaw) and not _crowded(a): found = true; break
	if not found: return null
	a.id = _next; _next += 1
	a.max_hp = float(a.spec.hp); a.hp = a.max_hp
	a.wait = rng.randf_range(2, 12); a.head_yaw = a.yaw; a.steer = a.yaw; a.goal = Vector2(a.pos.x, a.pos.z)
	a.tick = rng.randf() * 0.3; a.zed_t = rng.randf(); a.see_t = rng.randf() * 0.4
	a.bright = rng.randf_range(0.84, 1.14) if kind != "wolf" else rng.randf_range(0.72, 1.20)
	a.warm = rng.randf_range(-0.7, 0.7)
	if g == null: g = _group(kind); g.home = a.goal
	a.group = g; g.members.append(a)
	_enter(a); return a

## a dead one, lying where it was caught
func lay(kind: String, at: Vector3, yaw: float) -> Animal:
	var a := Animal.new(); a.kind = kind; a.spec = SPEC[kind]; a.model = "doe" if kind == "deer" else kind; a.scale = rng.randf_range(0.94, 1.05); a.yaw = yaw
	a.pos = Vector3(at.x, WorldData.height_at(at.x, at.z), at.z); a.near_v = -1; a.id = _next; _next += 1
	a.max_hp = float(a.spec.hp); a.hp = 0.0; a.dead = true; a.state = "dead"; a.dead_t = 1.5; a.meat_left = int(a.spec.meat); a.head_yaw = yaw; a.steer = yaw; a.goal = Vector2(at.x, at.z)
	a.bright = rng.randf_range(0.84, 1.14); a.warm = rng.randf_range(-0.7, 0.7)
	var g := _group(kind); g.home = a.goal; a.group = g; g.members.append(a); _enter(a); a.body.blood = 0.12
	return a

func _crowded(a: Animal) -> bool:
	for o in list:
		if not o.dead and Vector2(o.pos.x - a.pos.x, o.pos.z - a.pos.z).length() < float(o.spec.r) + float(a.spec.r) + 0.3: return true
	return false

func _enter(a: Animal) -> void:
	list.append(a)
	a.body = bodies.add(a.model, {"scale": a.scale, "bright": a.bright, "warm": a.warm})
	a.body.phase = rng.randf()
	if a.dead:
		bodies.play(a.body, "die", 0.0); a.body.phase = 1.0; a.body.done = true; a.body.blood = 1.0 if a.butchered else 0.55
	_draw(a)

func remove(a: Animal) -> void:
	if a.prey != null and game.zombies != null: game.zombies.remove_prey(a.prey); a.prey = null
	bodies.remove(a.body); list.erase(a); _pub.erase(a)
	a.group.members.erase(a)
	if a.group.members.is_empty(): groups.erase(a.group)
	for g in groups:
		if g.quarry == a: g.quarry = null

func mod_save() -> Variant:
	var rows: Array = []; var gs: Array = []
	for g in groups: gs.append([g.id, g.kind, snappedf(g.home.x, 0.1), snappedf(g.home.y, 0.1), snappedf(g.hunger, 0.01)])
	for a in list:
		rows.append([a.kind, a.model, snappedf(a.pos.x, 0.01), snappedf(a.pos.z, 0.01), snappedf(a.yaw, 0.01), snappedf(a.hp, 0.1), a.group.id, snappedf(a.scale, 0.001), snappedf(a.bright, 0.001), snappedf(a.warm, 0.001),
			1 if a.dead else 0, snappedf(a.dead_t, 0.1), 1 if a.butchered else 0, a.meat_left])
	return {"v": 1, "groups": gs, "animals": rows}

func mod_load(d) -> void:
	clear()
	if not (d is Dictionary) or not d.has("animals"): return
	var by := {}
	for q in d.get("groups", []):
		if not (q is Array) or q.size() < 5: continue
		var g := _group(String(q[1])); g.home = Vector2(float(q[2]), float(q[3])); g.hunger = float(q[4]); by[int(q[0])] = g
	for q in d.animals:
		if not (q is Array) or q.size() < 14 or not SPEC.has(String(q[0])): continue
		var a := Animal.new()
		a.id = _next; _next += 1
		a.kind = String(q[0]); a.model = String(q[1]); a.spec = SPEC[a.kind]
		a.pos = Vector3(float(q[2]), WorldData.height_at(float(q[2]), float(q[3])), float(q[3])); a.yaw = float(q[4])
		a.max_hp = float(a.spec.hp); a.hp = float(q[5]); a.scale = float(q[7]); a.bright = float(q[8]); a.warm = float(q[9])
		a.dead = int(q[10]) == 1; a.dead_t = float(q[11]); a.butchered = int(q[12]) == 1; a.meat_left = int(q[13])
		a.head_yaw = a.yaw; a.steer = a.yaw; a.goal = Vector2(a.pos.x, a.pos.z); a.wait = rng.randf_range(2, 10)
		if a.dead: a.state = "dead"
		var g: Group = by.get(int(q[6]))
		if g == null: g = _group(a.kind); g.home = a.goal; by[int(q[6])] = g
		a.group = g; g.members.append(a); _enter(a)
	for g in groups.duplicate():
		if g.members.is_empty(): groups.erase(g)
	_loaded_ok = true

# ------------------------------------------------------------------ room to stand in
func _open(x: float, z: float) -> bool:
	if absf(x) > 365.0 or absf(z) > 365.0: return false
	var lk: Dictionary = WorldData.lake
	if Vector2(x - lk.x, z - lk.z).length_squared() < (lk.r + 14.0) * (lk.r + 14.0) and WorldData.height_at(x, z) < lk.level + 0.10: return false
	if WorldData.solid_map[(int(z + 400.0)) * N + int(x + 400.0)] & 2:
		var h := WorldData.height_at(x, z)
		if WorldData.ground_y(x, z, h + 0.6) > h + 0.04: return false
	return WorldData.slope_at(x, z) < 0.38

func _gather(a: Animal) -> void:
	var c := Vector2(a.pos.x, a.pos.z); var r := 13.0 if a.speed > 3.0 or a.want > 3.0 else 6.5
	if a.near_v == WorldData.version and a.near_r >= r and a.near_at.distance_squared_to(c) < 9.0: return
	a.near = WorldData.query(c.x - r, c.y - r, c.x + r, c.y + r); a.near_at = c; a.near_v = WorldData.version; a.near_r = r

func _wall(o, y: float, h: float) -> bool:
	if o is WorldData.Box: return o.solid and o.min.y < y + h and o.max.y > y + 0.12
	return y < o.y1 + 0.7 and y + h > o.y0 - 0.7          # (the ground may rise or fall within the length of a body)

## the body at (x, z) facing yaw, pushed clear of what it touches: [x, z, fits]
func _place(a: Animal, x: float, z: float, yaw: float, you := false) -> Array:
	var sn := sin(yaw); var cs := cos(yaw); var s := a.scale; var circles: Array = a.spec.circles
	var touch := you
	for c in circles:
		var ix := int(x + sn * float(c[0]) * s + 400.0); var iz := int(z + cs * float(c[0]) * s + 400.0)
		if ix < 0 or iz < 0 or ix >= N or iz >= N: return [x, z, false]
		if WorldData.solid_map[iz * N + ix] & 1: touch = true
	if not touch: return [x, z, true]
	_gather(a)
	var y := WorldData.height_at(x, z); var h := float(a.spec.h) * s; var tight: Array = []
	for o in a.near:
		if o is WorldData.Box:
			if o.max.x < x - 1.8 or o.min.x > x + 1.8 or o.max.z < z - 1.8 or o.min.z > z + 1.8: continue
		elif Vector2(o.x - x, o.z - z).length() > 1.8 + o.r: continue
		if _wall(o, y, h): tight.append(o)
	if you: tight.append(_you)
	for it in 5:
		var worst := 0.0
		for c in circles:
			var r := float(c[1]) * s
			for o in tight:
				var cx := x + sn * float(c[0]) * s; var cz := z + cs * float(c[0]) * s
				var dx: float; var dz: float; var pen: float
				if o is WorldData.Box:
					dx = cx - clampf(cx, o.min.x, o.max.x); dz = cz - clampf(cz, o.min.z, o.max.z)
					var d := sqrt(dx * dx + dz * dz)
					if d >= r: continue
					if d < 1e-5: return [x, z, false]          # its middle is inside a wall: never
					pen = r - d; dx /= d; dz /= d
				else:
					dx = cx - o.x; dz = cz - o.z
					var d2 := sqrt(dx * dx + dz * dz)
					if d2 >= r + o.r: continue
					if d2 < 1e-5: return [x, z, false]
					pen = r + o.r - d2; dx /= d2; dz /= d2
				worst = maxf(worst, pen); x += dx * (pen + 0.001); z += dz * (pen + 0.001)
		if worst < 0.004: return [x, z, true]
	return [x, z, false]

func _fits(a: Animal, x: float, z: float, yaw: float) -> bool:
	var q := _place(a, x, z, yaw)
	return q[2] and Vector2(q[0] - x, q[1] - z).length() < 0.02

## how far a spot is from being ground it may stand on: 0 is fine, water counts by its depth, a floor or the edge fully
func _off(x: float, z: float) -> float:
	if absf(x) > 366.0 or absf(z) > 366.0: return 10.0
	var lk: Dictionary = WorldData.lake; var bad := 0.0
	if Vector2(x - lk.x, z - lk.z).length_squared() < (lk.r + 14.0) * (lk.r + 14.0): bad = maxf(0.0, lk.level + 0.02 - WorldData.height_at(x, z))
	if WorldData.solid_map[(int(z + 400.0)) * N + int(x + 400.0)] & 2:
		var h := WorldData.height_at(x, z)
		if WorldData.ground_y(x, z, h + 0.6) > h + 0.04: bad += 5.0
	return bad

## where the hillside or something newly built has left a body with no room: the nearest step that has
func _free(a: Animal) -> void:
	for r in [0.05, 0.10, 0.16]:
		for i in 12:
			var x: float = a.pos.x + sin(i * TAU / 12.0) * r; var z: float = a.pos.z + cos(i * TAU / 12.0) * r
			var q := _place(a, x, z, a.yaw)
			if q[2] and Vector2(q[0] - x, q[1] - z).length() < 0.12 and _off_body(a, q[0], q[1], a.yaw) <= 0.0:
				a.pos.x = q[0]; a.pos.z = q[1]; return

func _off_body(a: Animal, x: float, z: float, yaw: float) -> float:
	var f := float(a.spec.circles[-1][0]) * a.scale; var r := float(a.spec.circles[0][0]) * a.scale
	return maxf(0.0, WorldData.slope_at(x, z) - 0.44) + _off(x, z) + _off(x + sin(yaw) * f, z + cos(yaw) * f) + _off(x + sin(yaw) * r, z + cos(yaw) * r)

## how far the way is clear along a heading, up to `far` metres
func _clear(a: Animal, yaw: float, far: float) -> float:
	var sn := sin(yaw); var cs := cos(yaw); var x := a.pos.x; var z := a.pos.z
	var w := float(a.spec.circles[0][1]) * a.scale + 0.14; var best := far; var y := a.pos.y; var h := float(a.spec.h) * a.scale
	for o in a.near:
		if o is WorldData.Box:
			# the box grown by half the body's width, against the line
			var t0 := 0.0; var t1 := best
			var ax: float = o.min.x - w - x; var bx: float = o.max.x + w - x
			if absf(sn) < 1e-5:
				if ax > 0.0 or bx < 0.0: continue
			else:
				var p := ax / sn; var q := bx / sn
				t0 = maxf(t0, minf(p, q)); t1 = minf(t1, maxf(p, q))
			var az: float = o.min.z - w - z; var bz: float = o.max.z + w - z
			if absf(cs) < 1e-5:
				if az > 0.0 or bz < 0.0: continue
			else:
				var p2 := az / cs; var q2 := bz / cs
				t0 = maxf(t0, minf(p2, q2)); t1 = minf(t1, maxf(p2, q2))
			if t0 < t1 and t0 < best and _wall(o, y, h): best = t0
		else:
			var dx: float = o.x - x; var dz: float = o.z - z
			var al := dx * sn + dz * cs
			if al < 0.0: continue
			var off := absf(dx * cs - dz * sn); var rr: float = o.r + w
			if off >= rr: continue
			var t := al - sqrt(rr * rr - off * off)
			if t < best and _wall(o, y, h): best = maxf(t, 0.0)
	var s := 1.2
	while s < best:
		if not _open(x + sn * s, z + cs * s): return s - 0.6
		s += 1.6
	if best > 2.0 and not _open(x + sn * best, z + cs * best): best -= 1.0
	return best

## the heading nearest to the wanted one that leads somewhere
func _steer(a: Animal) -> void:
	_gather(a)
	if a.way_t > 0.0: a.head_yaw = a.way
	var far := clampf(absf(a.speed) * 0.95, 1.6 + float(a.spec.r), 9.0)
	var keep := 0.22 if absf(a.speed) > 3.0 else 0.30
	var got := _clear(a, a.head_yaw, far)
	if got >= far - 0.05: a.steer = a.head_yaw; return
	var best := -1.0; var by := a.head_yaw
	for i in range(1, 10):
		for s in [a.side, -a.side]:
			var y: float = a.head_yaw + s * i * keep * (1.0 + i * 0.06)
			var c := _clear(a, y, far)
			if c >= far - 0.05:
				a.side = s; a.steer = y; return
			var score := c / far - i * 0.04
			if score > best: best = score; by = y
	a.steer = by

## walk, trot or run: turn, step, stop at what cannot be passed. Returns [metres gone, radians turned].
func _move(a: Animal, dt: float) -> Array:
	var sp := a.spec
	if a.back_t > 0.0: a.back_t -= dt
	a.way_t -= dt
	var want := a.want if a.back_t <= 0.0 else -0.7
	var turn := 0.0
	if a.want > 0.0 and a.back_t <= 0.0:
		a.steer_t -= dt
		if a.steer_t <= 0.0:
			a.steer_t = 0.09 if a.speed > 3.0 else 0.22
			_steer(a)
		var err := angle_difference(a.yaw, a.steer)
		if a.spin_t > 0.0:
			a.spin_t -= dt
			if absf(err) > 0.4 and signf(err) != a.spin: err = a.spin * 2.0
		var rate := float(sp.turn) * (0.62 if a.speed < 1.8 and a.kind != "rabbit" else 1.0)
		turn = clampf(err * 6.0, -rate, rate) * dt
		if absf(turn) > absf(err): turn = err
		# slow into a tight turn
		if absf(err) > 0.6: want = minf(want, maxf(0.35, want * (1.0 - absf(err) / 2.6)))
	var acc := float(sp.accel) * (1.0 if want > a.speed else 1.4)
	a.speed = move_toward(a.speed, want, acc * dt)
	var gone := 0.0; var spun := 0.0
	if absf(a.speed) < 0.01 and absf(turn) < 0.0005: return [0.0, 0.0]
	# you are in the way as much as a post is, unless you have walked into it yourself
	var you := false
	if Vector2(a.pos.x - _P.x, a.pos.z - _P.z).length_squared() < 9.0 and absf(a.pos.y - _P.y) < 1.6:
		_you.x = _P.x; _you.z = _P.z; you = true
		for c in sp.circles:
			if Vector2(a.pos.x + sin(a.yaw) * float(c[0]) * a.scale - _P.x, a.pos.z + cos(a.yaw) * float(c[0]) * a.scale - _P.z).length() < float(c[1]) * a.scale + _you.r - 0.01: you = false
	var n := maxi(1, maxi(int(ceil(absf(a.speed) * dt / 0.14)), int(ceil(absf(turn) / 0.14))))
	var off := _off_body(a, a.pos.x, a.pos.z, a.yaw)          # (standing at the very edge, it may still go anywhere no worse)
	for i in n:
		var ny := a.yaw + turn / n; var d := a.speed * dt / n
		var ox := a.pos.x; var oz := a.pos.z; var ok := false
		for tr in 3:                     # turn and step; else just step; else just turn
			var yy := ny if tr != 1 else a.yaw; var dd := d if tr != 2 else 0.0
			var q := _place(a, ox + sin(yy) * dd, oz + cos(yy) * dd, yy, you)
			if not q[2] or Vector2(q[0] - ox, q[1] - oz).length() > absf(d) + 0.05: continue
			var o2 := _off_body(a, q[0], q[1], yy)
			if o2 <= 0.0 or o2 <= off + 0.001:
				off = o2
				a.pos.x = q[0]; a.pos.z = q[1]
				spun += angle_difference(a.yaw, yy); a.yaw = yy
				gone += Vector2(q[0] - ox, q[1] - oz).length() * signf(d if d != 0.0 else 1.0)
				ok = tr < 2; break
		if not ok:
			if a.spin_t <= 0.0 and absf(turn) > 0.001: a.spin = -signf(turn); a.spin_t = 1.6
			if not _place(a, a.pos.x, a.pos.z, a.yaw)[2]: _free(a)
			a.speed *= 0.4; break
	a.pos.y = WorldData.height_at(a.pos.x, a.pos.z)
	# not getting anywhere: step back, then try the clearest way
	if absf(a.want) > 0.3 and a.back_t <= 0.0:
		if absf(gone) < maxf(0.12, a.want * 0.12) * dt: a.stuck += dt
		else: a.stuck = maxf(0.0, a.stuck - dt * 2.0)
		if a.stuck > 0.9:
			a.stuck = 0.0; a.back_t = rng.randf_range(0.5, 0.9); a.side = -a.side; a.steer_t = 0.0
			_way_out(a)
			if a.state == "walk": _settle(a)
	return [gone, spun]

## the longest clear way from here, leaning towards where it was going
func _way_out(a: Animal) -> void:
	_gather(a)
	var bs := -1.0
	for i in 16:
		var y := a.head_yaw + i * TAU / 16.0
		var s := _clear(a, y, 6.4) - absf(angle_difference(y, a.head_yaw)) * 0.5 + rng.randf() * 0.4
		if s > bs: bs = s; a.way = y
	a.way_t = rng.randf_range(1.8, 2.8)

## nudge a body (from others standing too close), if there is room for that
func _nudge(a: Animal, d: Vector2) -> void:
	if d.length() > 0.06: d = d.normalized() * 0.06
	var q := _place(a, a.pos.x + d.x, a.pos.z + d.y, a.yaw)
	if q[2] and _off_body(a, q[0], q[1], a.yaw) <= 0.0: a.pos.x = q[0]; a.pos.z = q[1]; a.pos.y = WorldData.height_at(a.pos.x, a.pos.z)

func _apart(a: Animal, dt: float) -> void:
	var p := Vector2(a.pos.x, a.pos.z); var push := Vector2.ZERO; var r := float(a.spec.r) * a.scale
	for o in a.group.members:
		if o == a or o.dead: continue
		var d := p - Vector2(o.pos.x, o.pos.z); var l := d.length(); var m: float = (r + float(o.spec.r) * float(o.scale)) * 0.95
		if l < m: push += (d / l if l > 0.01 else Vector2.from_angle(a.id)) * (m - l)
	if push != Vector2.ZERO: _nudge(a, push * minf(1.0, dt * 9.0))
	# and never into you
	if absf(_P.y - a.pos.y) < 1.5 and p.distance_squared_to(Vector2(_P.x, _P.z)) < 4.0:
		for c in a.spec.circles:
			var dp := Vector2(a.pos.x + sin(a.yaw) * float(c[0]) * a.scale - _P.x, a.pos.z + cos(a.yaw) * float(c[0]) * a.scale - _P.z); var lp := dp.length(); var mp: float = float(c[1]) * a.scale + 0.30
			if lp < mp: _nudge(a, (dp / lp if lp > 0.01 else Vector2.RIGHT) * (mp - lp))

# ------------------------------------------------------------------ every frame
func mod_process(dt: float, dt_min: float, _ui: bool) -> void:
	if not _started: return
	_frame += 1; _wire()
	var p = game.player
	_P = p.pos
	_noise = maxf(float(p.noise), float(game.loud_t))
	_night = 1.0 - clampf(float(game.sky.daylight), 0.0, 1.0)
	bodies_light(1.0 - _night)
	for i in range(list.size() - 1, -1, -1):
		var a: Animal = list[i]
		var d2 := Vector2(a.pos.x - _P.x, a.pos.z - _P.z).length_squared()
		if a.dead: _dead(a, dt, d2); continue
		if d2 > FROZEN * FROZEN:
			if a.body.shown: bodies.hide_body(a.body)
			continue
		a.skip += dt
		var every := 0.0 if d2 < 3600.0 else (0.05 if d2 < 14400.0 else 0.15)
		if a.skip < every: continue
		var step := minf(a.skip, 0.25); a.skip = 0.0
		_think(a, step, sqrt(d2))
		if a.dead: continue
		var m := _move(a, step)
		if d2 < 10000.0: _apart(a, step)
		_animate(a, step, m[0], m[1])
		if d2 < DRAWN * DRAWN: _draw(a)
		elif a.body.shown: bodies.hide_body(a.body)
	for g in groups:
		if g.kind == "wolf": _pack(g, dt, dt_min)
		else: _herd(g, dt)
	birds.tick(dt, _P, _noise)
	bodies.flush(game.cam.global_position if game.cam != null and game.cam.is_inside_tree() else _P)
	_prey_t -= dt
	if _prey_t <= 0.0: _prey_t = 0.7; _publish()
	for a in _pub:
		var q = a.prey
		if q == null: continue
		q.pos = a.pos; q.yaw = a.yaw; q.move = 0.0 if absf(a.speed) < 0.3 else (1.0 if a.speed < 3.0 else 2.0); q.alive = not a.dead; q.corpse = a.dead and not a.butchered
	_refill -= dt * (1.0 if not p.sleeping else 20.0)
	if _refill <= 0.0: _refill = 20.0; _respawn()

var _day_was := -1.0
func bodies_light(day: float) -> void:
	if absf(day - _day_was) < 0.02: return
	_day_was = day
	for n in bodies.kinds:
		var k = bodies.kinds[n]
		k.node.material_override.set_shader_parameter("day", 0.12 + 0.88 * day)
		if k.fur_node != null: k.fur_node.material_override.set_shader_parameter("day", 0.12 + 0.88 * day)

func _respawn() -> void:
	if count() >= REFILL: return
	for i in 6:
		var x := rng.randf_range(-360.0, 360.0); var z := rng.randf_range(-360.0, 360.0)
		if not ok_spot(x, z) or Vector2(x - _P.x, z - _P.z).length() < 150.0: continue
		if rng.randf() < 0.15 + _night * 0.2:
			if count("wolf") < 9: spawn_pack(x, z)
		elif rng.randf() < 0.5: spawn_herd(x, z)
		else: spawn("rabbit", x, z)
		return

## the ones the dead can notice: those close enough to the player to be simulated properly
func _publish() -> void:
	if game.zombies == null: return
	var close: Array = []
	for a in list:
		if a.butchered: continue
		var d: float = a.pos.distance_squared_to(_P)
		if d < 4900.0: close.append([d, a])
	close.sort_custom(func(x, y): return x[0] < y[0])
	var keep: Array = []
	for i in mini(10, close.size()): keep.append(close[i][1])
	for a in _pub:
		if not (a in keep) and a.prey != null: game.zombies.remove_prey(a.prey); a.prey = null
	for a in keep:
		if a.prey == null:
			a.prey = game.zombies.add_prey(a, "the " + String(a.spec.name)); a.prey.pos = a.pos
			a.prey.quiet = a.kind == "rabbit"
	_pub = keep

func _zombie_hits(prey, z, dmg: float) -> void:
	if prey == null or not (prey.owner is Animal) or prey.owner.dead: return
	var a: Animal = prey.owner
	var d: Vector3 = a.pos - z.pos; d.y = 0.0
	if a.kind == "wolf" and a.act == "" and rng.randf() < 0.6:
		_act(a, "bite"); a.yaw = atan2(-d.x, -d.z)
		Sfx.play("wolf_snarl", {"pos": a.pos + Vector3(0, 0.6, 0)})
		game.zombies.damage(z, 24.0, -d.normalized(), {"by_player": false, "knock": 0.8})
	damage(a, maxf(8.0, dmg), d.normalized(), "zombie", z.pos)

# ------------------------------------------------------------------ minds
func _settle(a: Animal) -> void:
	a.want = 0.0; a.t = 0.0
	if a.kind == "wolf": a.state = "stand"; a.wait = rng.randf_range(2, 7)
	else: a.state = "graze" if rng.randf() < 0.72 else "idle"; a.wait = rng.randf_range(5, 16) if a.kind == "deer" else rng.randf_range(2, 9)

func _go(a: Animal, to: Vector2, speed: float) -> void:
	a.goal = to; a.want = speed; a.head_yaw = atan2(to.x - a.pos.x, to.y - a.pos.z)

func _dist(a: Animal, to: Vector2) -> float: return Vector2(a.pos.x - to.x, a.pos.z - to.y).length()

func _sees(a: Animal) -> bool:
	return not WorldData.blocked(a.pos + Vector3(0, float(a.spec.h) * 0.9, 0), Vector3(_P.x, _P.y + (0.9 if game.player.crouch else 1.5), _P.z))

func _feel(a: Animal, dt: float, dp: float) -> void:
	if debug_calm or game.state != "play": a.aware = maxf(0.0, a.aware - dt * 0.2); return
	var p = game.player
	var reach := float(a.spec.sense) * (0.45 if p.crouch else 1.0) * (1.0 + _night if a.kind == "wolf" else 1.0) * lerpf(0.55, 1.0, clampf(float(p.visibility), 0.0, 1.0))
	if a.state == "graze": reach *= 0.8
	a.see_t -= dt
	if a.see_t <= 0.0:
		a.see_t = 0.35
		a.seen = dp < reach and _sees(a)
	if a.seen and dp < reach:
		var k := 1.0 - dp / reach
		var ahead := absf(angle_difference(a.yaw, atan2(_P.x - a.pos.x, _P.z - a.pos.z)))
		a.aware += dt * (0.25 + 2.6 * k * k) * (1.0 if ahead < 2.2 else 0.45) * (1.6 if p.sprinting else 1.0)
		if k > 0.72: a.aware = maxf(a.aware, 1.0)
		a.threat = _P
	elif dp < _noise * 1.5:
		a.aware += dt * (6.0 if dp < _noise * 0.8 else 0.9); a.threat = _P
	else: a.aware -= dt * 0.12
	a.aware = clampf(a.aware, 0.0, 1.5)

func _think(a: Animal, dt: float, dp: float) -> void:
	a.t += dt; a.cool = maxf(0.0, a.cool - dt); a.snd = maxf(0.0, a.snd - dt)
	_feel(a, dt, dp)
	if a.bleed > 0.0:
		a.bleed -= dt; a.hp -= 0.7 * dt
		a.trail -= absf(a.speed) * dt
		if a.trail <= 0.0 and dp < 60.0:
			a.trail = rng.randf_range(1.2, 2.6); game.fx.blood_pool(a.pos, 0.18 if a.kind == "rabbit" else 0.3)
		if a.hp <= 0.0: _die(a, Vector3(sin(a.yaw), 0, cos(a.yaw)), "wounds"); return
	# the dead
	a.zed_t -= dt
	if a.zed_t <= 0.0 and dp < 120.0:
		a.zed_t = 0.5
		var z = game.zombies.nearest(a.pos, 9.0 if a.kind != "wolf" else 4.0) if game.zombies != null else null
		if z != null and (a.kind != "wolf" or a.group.mode in ["roam", "rest", "warn"]): _bolt(a, z.pos)
	if a.act != "":
		if a.act != "bite" or (a.group.mode == "attack" and dp < 1.25): a.want = 0.0
		return
	if a.kind == "wolf": _wolf(a, dt, dp)
	else: _grazer(a, dt, dp)
	a.look_at = atan2(a.threat.x - a.pos.x, a.threat.z - a.pos.z) if a.aware > 0.3 and a.state != "flee" else INF

func _bolt(a: Animal, from: Vector3) -> void:
	a.threat = from; a.aware = maxf(a.aware, 1.0)
	if a.state != "flee":
		if a.kind == "deer" and a.snd <= 0.0 and a.group.members[0] == a: a.snd = 12.0; Sfx.play("deer_snort", {"pos": a.pos + Vector3(0, 1.2, 0)})      # the first of them warns the rest
		a.state = "flee"; a.t = 0.0; a.wait = rng.randf_range(5, 9); a.tired = 0.0; a.zig = 0.0; a.steer_t = 0.0
	var away := atan2(a.pos.x - from.x, a.pos.z - from.z)
	a.head_yaw = away

func _run_speed(a: Animal) -> float:
	var hurt := clampf(a.hp / a.max_hp * 1.5, 0.5, 1.0)
	return float(a.spec.run) * hurt * (1.0 - 0.16 * clampf((a.tired - 7.0) / 6.0, 0.0, 1.0))

func _grazer(a: Animal, dt: float, dp: float) -> void:
	# wolves on the hunt are noticed as well
	if a.kind == "deer" and _frame % 11 == a.id % 11:
		for g in groups:
			if g.kind != "wolf": continue
			for w in g.members:
				if not w.dead and w.pos.distance_squared_to(a.pos) < (400.0 if g.mode == "hunt" and w.speed > 2.0 else 90.0): _bolt(a, w.pos)
	if a.state == "flee":
		a.tired += dt
		var from := Vector2(a.threat.x, a.threat.z); var me := Vector2(a.pos.x, a.pos.z); var d := me.distance_to(from)
		var dir := (me - from).normalized() if d > 0.1 else Vector2(sin(a.yaw), cos(a.yaw))
		if a.kind == "rabbit":
			a.zig -= dt
			if a.zig <= 0.0: a.zig = rng.randf_range(0.45, 0.9); a.side = -a.side
			dir = dir.rotated(a.side * 0.65)
		else:
			# stay with the herd: their middle, and the way most of them run
			var mid := Vector2.ZERO; var way := Vector2.ZERO; var n := 0
			for o in a.group.members:
				if o == a or o.dead or o.state != "flee": continue
				mid += Vector2(o.pos.x, o.pos.z); way += Vector2(sin(o.yaw), cos(o.yaw)); n += 1
			if n > 0:
				var to := mid / n - me
				dir = (dir + way / n * 0.7 + to.limit_length(12.0) / 12.0 * (0.5 if to.length() > 3.0 else -0.4)).normalized()
		# and away from the edge of the valley
		dir += Vector2(-signf(a.pos.x) * smoothstep(320.0, 360.0, absf(a.pos.x)), -signf(a.pos.z) * smoothstep(320.0, 360.0, absf(a.pos.z))) * 1.8
		a.head_yaw = atan2(dir.x, dir.y); a.want = _run_speed(a)
		var safe := 55.0 if a.kind == "deer" else 26.0
		if a.t > a.wait and d > safe or a.t > 22.0:
			a.want = 0.0; a.state = "alert"; a.t = 0.0; a.wait = rng.randf_range(4, 9); a.aware = 0.55
			a.group.home = Vector2(a.pos.x, a.pos.z)
		return
	if a.aware >= 1.0:
		_bolt(a, a.threat)
		if a.kind == "deer":
			for o in a.group.members:
				if o != a and not o.dead and o.state != "flee" and o.pos.distance_squared_to(a.pos) < 900.0:
					o.aware = maxf(o.aware, 0.9 if rng.randf() < 0.3 else 1.0); _bolt(o, a.threat); o.head_yaw = a.head_yaw + rng.randf_range(-0.25, 0.25)
		return
	if a.aware > 0.35:
		if a.state != "alert": a.state = "alert"; a.t = 0.0; a.wait = rng.randf_range(2.5, 5.0); a.want = 0.0
		if a.kind == "deer":
			for o in a.group.members:
				if o != a and not o.dead and o.aware < 0.36 and rng.randf() < dt * 1.5: o.aware = 0.4; o.threat = a.threat
	match a.state:
		"alert":
			a.want = 0.0
			if a.t > a.wait and a.aware < 0.35: _settle(a)
		"walk":
			a.head_yaw = atan2(a.goal.x - a.pos.x, a.goal.y - a.pos.z)
			if _dist(a, a.goal) < (0.9 if a.kind == "deer" else 0.35) or a.t > a.wait: _settle(a)
		_:
			a.want = 0.0
			if a.t > a.wait:
				var c := a.group.home if a.kind == "deer" else Vector2(a.pos.x, a.pos.z)
				for i in 6:
					var q := c + Vector2.from_angle(rng.randf() * TAU) * (rng.randf_range(2, 9) if a.kind == "deer" else rng.randf_range(0.8, 5.0))
					if ok_spot(q.x, q.y) and _open(q.x, q.y):
						var far := _dist(a, q)
						a.state = "walk"; a.t = 0.0; a.wait = 4.0 + far / float(a.spec.walk) * 1.6
						_go(a, q, float(a.spec.walk) if far < 22.0 else float(a.spec.trot)); break

func _herd(g: Group, dt: float) -> void:
	if g.kind != "deer": return
	g.move_t -= dt
	if g.move_t > 0.0: return
	g.move_t = rng.randf_range(60, 150)
	for i in 8:
		var q := g.home + Vector2.from_angle(rng.randf() * TAU) * rng.randf_range(12, 34)
		if ok_spot(q.x, q.y): g.home = q; return

# ------------------------------------------------------------------ wolves
func _player_open() -> bool:
	var p = game.player
	if game.state != "play" or debug_calm: return false
	var v = game.modules.get("sys_vehicles")
	return v == null or v.get("driving") == null

func _mode(g: Group, m: String) -> void:
	if g.mode == m: return
	g.mode = m; g.t = 0.0; g.out_t = 0.0
	for a in g.members:
		if not a.dead and a.state != "flee": a.state = "stand"; a.t = 0.0; a.wait = rng.randf_range(0.0, 0.6)
	if m == "attack": g.lunge_t = rng.randf_range(0.6, 1.4)

func _pack(g: Group, dt: float, dt_min: float) -> void:
	g.hunger = minf(1.0, g.hunger + dt_min / 60.0 * 0.05)
	g.t += dt; g.tick -= dt; g.provoked = maxf(0.0, g.provoked - dt); g.lunge_t -= dt
	if g.tick > 0.0: return
	var ddt := 0.25 - g.tick; g.tick = 0.25
	var alive: Array = []; var near := 1e9; var aware := 0.0; var mid := Vector2.ZERO
	for a in g.members:
		if a.dead: continue
		alive.append(a); near = minf(near, Vector2(a.pos.x - _P.x, a.pos.z - _P.z).length()); aware = maxf(aware, a.aware); mid += Vector2(a.pos.x, a.pos.z)
	if alive.is_empty() or near > FROZEN: return
	mid /= alive.size()
	var p = game.player; var open := _player_open()
	if g.mode in ["roam", "rest"]: g.morale = minf(1.0, g.morale + ddt * 0.02)
	var fire := _fire_near(_P)
	match g.mode:
		"roam", "rest", "warn":
			var fierce := g.hunger * 0.6 + _night * 0.7 + (0.6 if g.provoked > 0.0 else 0.0) + (0.25 if p.stats.bleeding() > 0.0 else 0.0)
			if open and aware >= 1.0 and g.morale > 0.45:
				if fierce > 0.72 and not fire: _mode(g, "stalk"); return
				if near < 9.0 and g.mode != "warn": _mode(g, "warn")
				elif g.mode == "warn" and (near < 4.5 or g.t > 9.0 and near < 8.0): _mode(g, "attack"); return
			if g.mode == "warn":
				if near > 15.0 or not open or g.t > 14.0: _mode(g, "roam")
				return
			g.move_t -= ddt
			if g.move_t <= 0.0:
				g.move_t = rng.randf_range(35, 90)
				if g.mode == "roam" and _night < 0.4 and g.hunger < 0.5 and rng.randf() < 0.6: _mode(g, "rest")
				else:
					_mode(g, "roam")
					for i in 8:
						var q := mid + Vector2.from_angle(rng.randf() * TAU) * rng.randf_range(20, 60)
						if ok_spot(q.x, q.y): g.home = q; break
					if _night > 0.6 and rng.randf() < 0.4 and alive[0].act == "" and absf(alive[0].speed) < 0.3: _act(alive[0], "howl"); Sfx.play("wolf_howl", {"pos": alive[0].pos + Vector3(0, 1, 0)})
			if g.hunger > 0.5 and g.quarry == null:
				var q2 := nearest(Vector3(mid.x, 0, mid.y), 55.0, "deer")
				if q2 != null: g.quarry = q2; _mode(g, "hunt")
		"hunt":
			var h: Animal = g.quarry
			if h == null or g.t > 40.0 or (not h.dead and mid.distance_to(Vector2(h.pos.x, h.pos.z)) > 80.0): g.quarry = null; g.hunger = minf(g.hunger, 0.45); _mode(g, "roam")
			elif h.dead: g.home = Vector2(h.pos.x, h.pos.z); _mode(g, "feed")
			elif open and near < 12.0 and aware >= 1.0: _mode(g, "stalk" if _night > 0.4 else "warn")
		"feed":
			var c: Animal = g.quarry
			g.hunger = maxf(0.0, g.hunger - ddt * 0.025)
			if c == null or c.butchered or g.t > 45.0:
				if c != null: c.meat_left = maxi(0, c.meat_left - 2); c.dead_t = maxf(c.dead_t, CARCASS - 90.0)
				g.quarry = null; g.hunger = 0.0; _mode(g, "roam")
			elif open and near < 10.0 and aware >= 1.0: g.provoked = 20.0; _mode(g, "warn")
		"stalk":
			if not open or near > 85.0 or g.morale < 0.35: _mode(g, "roam")
			elif g.t > 22.0 or near < 9.0 or (g.t > 4.0 and near < 20.0 and p.sprinting): 
				_mode(g, "attack"); _growl(alive[0])
			elif fire: g.morale -= ddt * 0.05
		"attack":
			if fire: g.morale -= ddt * 0.045
			if p.inside: g.out_t += ddt
			if not open or near > 75.0 or g.morale < 0.35 or g.out_t > 20.0 or g.t > 90.0:
				for a in alive: a.aware = 0.0; _bolt(a, _P); a.wait = 9.0
				g.morale = maxf(g.morale, 0.4) if g.morale >= 0.35 else 0.2; g.hunger = minf(g.hunger, 0.55); _mode(g, "flee"); return
			if g.lunge_t <= 0.0 and not fire and not p.inside:
				var n := 0; var pick: Animal = null; var best := 1e9
				for a in alive:
					if a.state in ["lunge", "bite"]: n += 1
					elif a.state == "circle" and a.cool <= 0.0:
						# the one behind you goes first
						var to := (Vector2(a.pos.x - _P.x, a.pos.z - _P.z)).normalized(); var f: Vector3 = p.forward()
						var s := to.dot(Vector2(f.x, f.z)) * 5.0 + _dist(a, Vector2(_P.x, _P.z))
						if s < best: best = s; pick = a
				if pick != null and n < (2 if alive.size() > 2 else 1):
					pick.state = "lunge"; pick.t = 0.0; _growl(pick)
				g.lunge_t = rng.randf_range(1.1, 2.4) + (0.8 if alive.size() == 1 else 0.0)
		"flee":
			if g.t > 14.0: _mode(g, "roam"); g.home = mid; g.move_t = rng.randf_range(10, 30)

func _growl(a: Animal) -> void:
	if a.snd > 0.0: return
	a.snd = 2.5; Sfx.play("wolf_growl", {"pos": a.pos + Vector3(0, 0.7, 0)})

func _fire_near(at: Vector3) -> bool:
	var c = game.modules.get("sys_cook")
	return c != null and c.has_method("is_near_fire") and c.is_near_fire(at)

func _face(a: Animal, at: Vector3) -> void:
	a.head_yaw = atan2(at.x - a.pos.x, at.z - a.pos.z)
	a.want = 0.35 if absf(angle_difference(a.yaw, a.head_yaw)) > 0.35 else 0.0

func _wolf(a: Animal, dt: float, dp: float) -> void:
	var g := a.group; var me := Vector2(a.pos.x, a.pos.z); var P2 := Vector2(_P.x, _P.z)
	if a.state == "flee":
		a.tired += dt
		var dir := (me - Vector2(a.threat.x, a.threat.z)).normalized()
		a.head_yaw = atan2(dir.x, dir.y); a.want = _run_speed(a)
		if a.t > a.wait: _settle(a); a.aware = 0.3
		return
	if a.hp < a.max_hp * 0.3 and g.mode in ["attack", "stalk", "warn"]: _bolt(a, _P); a.wait = 12.0; return
	var slot := g.members.find(a)
	match g.mode:
		"rest":
			a.want = 0.0
			if a.state != "rest" and a.t > a.wait: a.state = "rest"
		"warn": a.state = "threat"; _face(a, _P); _growl_now(a, dt)
		"hunt":
			var h: Animal = g.quarry
			if h == null: return
			var to := Vector2(h.pos.x, h.pos.z); var d := me.distance_to(to)
			a.state = "chase"
			# come in low from different sides, then run it down
			if h.state != "flee" and d > 16.0: _go(a, to + Vector2.from_angle(slot * 2.1) * 8.0, float(a.spec.trot) if d > 30.0 else 1.6)
			else: _go(a, to + Vector2(sin(h.yaw), cos(h.yaw)) * h.speed * minf(1.0, d / 9.0), _run_speed(a) * 1.02)
			if d < 1.5 + float(h.spec.r) and a.cool <= 0.0: _act(a, "bite"); a.cool = 1.2; a.head_yaw = atan2(to.x - me.x, to.y - me.y); a.want = 3.0
		"feed":
			var c: Animal = g.quarry
			if c == null: return
			var at := Vector2(c.pos.x, c.pos.z); var spot := at + Vector2.from_angle(slot * 2.1 + 0.6) * 1.15
			if a.state != "eat":
				_go(a, spot, 1.3)
				if me.distance_to(spot) < 0.5 or a.t > 9.0 and me.distance_to(at) < 2.2: a.state = "eat"
			else: _face(a, c.pos)
		"stalk":
			# spread out around you, low and slow once near
			var ring := P2 + (me - P2).normalized().rotated((slot - 1) * 0.55 * minf(1.0, dt * 40.0)) * maxf(14.0, me.distance_to(P2) - 6.0)
			a.state = "stalk"; _go(a, ring if dp > 15.0 else P2 + (me - P2).normalized().rotated(0.5 * g.spin) * 14.0, float(a.spec.trot) if dp > 34.0 else 1.5)
		"attack": _wolf_attack(a, dt, dp)
		_:
			match a.state:
				"walk":
					a.head_yaw = atan2(a.goal.x - a.pos.x, a.goal.y - a.pos.z)
					if _dist(a, a.goal) < 1.0 or a.t > a.wait: _settle(a)
				_:
					a.want = 0.0
					if a.state != "stand": a.state = "stand"; a.t = 0.0
					if a.t > a.wait:
						var q := g.home + Vector2.from_angle(rng.randf() * TAU) * rng.randf_range(1.5, 6)
						if _open(q.x, q.y):
							var far := _dist(a, q)
							a.state = "walk"; a.t = 0.0; a.wait = 4.0 + far / float(a.spec.walk) * 1.5; _go(a, q, float(a.spec.walk) if far < 25.0 else float(a.spec.trot))

func _growl_now(a: Animal, dt: float) -> void:
	if rng.randf() < dt * 0.4: _growl(a)

func _wolf_attack(a: Animal, _dt: float, dp: float) -> void:
	var me := Vector2(a.pos.x, a.pos.z); var P2 := Vector2(_P.x, _P.z); var g := a.group
	var ring := 8.5 if not _fire_near(_P) else 13.0
	match a.state:
		"lunge":
			var v: Vector3 = game.player.vel
			_go(a, P2 + Vector2(v.x, v.z) * clampf(dp / 9.0, 0.0, 0.5), _run_speed(a))
			if dp < 1.9: a.state = "bite"; a.t = 0.0; _act(a, "bite"); a.want = 2.2
			elif a.t > 6.0: a.state = "retreat"; a.t = 0.0
		"bite": a.state = "retreat"; a.t = 0.0; a.wait = rng.randf_range(0.9, 1.6)
		"retreat":
			var out := (me - P2).normalized().rotated(0.6 * g.spin)
			_go(a, P2 + out * (ring + 3.0), _run_speed(a) * 0.8)
			if a.t > a.wait: a.state = "circle"; a.t = 0.0; a.cool = rng.randf_range(0.6, 2.0)
		_:
			a.state = "circle"
			if dp > ring + 14.0: _go(a, P2, _run_speed(a))
			else:
				var ang := (me - P2).angle() + 0.55 * g.spin
				_go(a, P2 + Vector2.from_angle(ang) * ring, 5.4 if dp > ring + 3.0 or dp < ring - 3.0 else 3.4)
			if a.t > 4.0 and rng.randf() < 0.01: g.spin = -g.spin; a.t = 0.0

func _bite_lands(a: Animal) -> void:
	var ahead := Vector2(sin(a.yaw), cos(a.yaw))
	Sfx.play("wolf_snarl", {"pos": a.pos + Vector3(0, 0.6, 0)})
	if a.group.mode == "hunt" and a.group.quarry != null:
		var h: Animal = a.group.quarry
		if not h.dead and h.pos.distance_to(a.pos) < 2.2 + float(h.spec.r): damage(h, rng.randf_range(24, 38), Vector3(ahead.x, 0, ahead.y), "animal", a.pos)
		return
	if a.group.mode != "attack" or not _player_open(): return
	var to := Vector2(_P.x - a.pos.x, _P.z - a.pos.z)
	if to.length() > 2.1 or absf(_P.y - a.pos.y) > 1.3 or (to.length() > 0.5 and to.normalized().dot(ahead) < 0.5): return
	if WorldData.blocked(a.pos + Vector3(0, 0.6, 0), _P + Vector3(0, 0.7, 0)): return
	wolf_bite(a)

## teeth: most often in a leg. A wolf does not carry the grey fever.
func wolf_bite(a: Animal, sure := false) -> bool:
	var p = game.player
	if not sure and rng.randf() > (0.45 if p.sprinting else 0.7): return false
	var part := "legL"; var r := rng.randf() * 100.0
	for q in [["legL", 30.0], ["legR", 30.0], ["armL", 15.0], ["armR", 15.0], ["torso", 10.0]]:
		r -= q[1]
		if r <= 0.0: part = q[0]; break
	var spot := Stats.pick_spot(part); var pname := Stats.place(part, spot)
	var cloth: Dictionary = game.modules.sys_body.hit_clothes(part, spot, "bite") if game.modules.has("sys_body") and not sure else {"stopped": false}
	if cloth.stopped:
		game.hud.notify("The wolf's teeth catch in your %s." % cloth.by, ""); p.cam_shake = maxf(p.cam_shake, 0.3); return false
	a.group.bites += 1
	game.hurt_player(part, "laceration" if rng.randf() < 0.6 else "scratch", rng.randf_range(8, 15), a.pos, "A wolf mauls your %s." % pname, spot)
	var push := Vector3(p.pos.x - a.pos.x, 0, p.pos.z - a.pos.z).normalized() * 1.6
	p.vel += push
	return true

# ------------------------------------------------------------------ hurting and dying
func damage(a: Animal, amount: float, dir: Vector3, by := "world", from = null) -> bool:
	if a.dead: return false
	a.hp -= amount
	var mid := a.pos + Vector3(0, float(a.spec.body[0]) * a.scale, 0)
	game.fx.blood(mid, dir); Sfx.play("hit_flesh", {"pos": mid, "pitch": 1.3 if a.kind == "rabbit" else 1.05})
	a.body.blood = clampf((1.0 - a.hp / a.max_hp) * 0.75, 0.12, 0.8)
	if a.hp <= 0.0: _die(a, dir, by); return true
	if amount > 6.0: a.bleed = maxf(a.bleed, 25.0)
	var src: Vector3 = from if from != null else (_P if by == "player" else a.pos - dir * 5.0)
	if a.kind == "wolf":
		var g := a.group
		if by == "player":
			g.provoked = 40.0; g.morale -= 0.10 + amount / a.max_hp * 0.35
			for o in g.members: o.aware = maxf(o.aware, 1.0); o.threat = _P
			if not g.mode in ["attack", "flee"]: _mode(g, "attack")
		if a.act != "bite" or amount > 22.0:
			if amount > 9.0: _act(a, "hit"); a.speed *= 0.3; Sfx.play("wolf_yelp", {"pos": mid})
			if a.state in ["lunge", "bite"]: a.state = "retreat"; a.t = 0.0; a.wait = 1.4
		if a.hp < a.max_hp * 0.3: _bolt(a, src); a.wait = 14.0
	else:
		_bolt(a, src)
		for o in a.group.members:
			if o != a and not o.dead and o.pos.distance_squared_to(a.pos) < 1600.0: _bolt(o, src)
	return false

func _die(a: Animal, dir: Vector3, by: String) -> void:
	a.dead = true; a.state = "dead"; a.hp = 0.0; a.dead_t = 0.0; a.act = ""; a.want = 0.0; a.meat_left = int(a.spec.meat)
	a.speed = clampf(a.speed, 0.0, 6.0); a.look_at = INF
	bodies.play(a.body, "die", 0.14, 1.0, true); a.body.blood = maxf(a.body.blood, 0.5)
	Sfx.play("wolf_yelp" if a.kind == "wolf" else "hit_flesh", {"pos": a.pos + Vector3(0, 0.5, 0), "pitch": 0.86 if a.kind == "wolf" else 1.3})
	if a.kind == "wolf":
		a.group.morale -= 0.42
		if a.group.quarry != null and a.group.mode == "feed": a.group.quarry = null
	for o in a.group.members:
		if o != a and not o.dead and a.kind != "wolf" and o.pos.distance_squared_to(a.pos) < 1600.0: _bolt(o, a.pos - dir * 6.0)
	killed.emit(a, by)

func _dead(a: Animal, dt: float, d2: float) -> void:
	a.dead_t += dt
	if a.speed > 0.02:
		a.want = 0.0; a.back_t = 0.0
		var keep := a.speed; _move(a, dt); a.speed = move_toward(keep, 0.0, 9.0 * dt) if a.speed > 0.01 else 0.0
	if not a.body.done:
		bodies.step(a.body, dt, 0.0); a.body.look = move_toward(a.body.look, 0.0, dt * 2.0)
		if a.body.done and d2 < 6400.0: game.fx.blood_pool(a.pos, 0.35 if a.kind == "rabbit" else 0.9)
	var gone := 30.0 if a.butchered else CARCASS
	if a.dead_t > gone + 3.0: remove(a); return
	if d2 > DRAWN * DRAWN:
		if a.body.shown: bodies.hide_body(a.body)
		return
	if not a.body.done or a.body.fade > 0.0 or a.dead_t > gone or not a.body.shown or a.speed > 0.0: _draw(a, maxf(0.0, a.dead_t - gone) * 0.25)

# ------------------------------------------------------------------ how it looks
func _act(a: Animal, clip: String) -> void:
	a.act = clip; a.bitten = false; bodies.play(a.body, clip, 0.10, 1.0, true)

const STILL := {"graze": "graze", "idle": "idle", "alert": "alert", "stand": "idle", "rest": "rest", "threat": "threat", "eat": "eat"}

func _animate(a: Animal, dt: float, gone: float, spun: float) -> void:
	var b = a.body
	if a.act != "":
		bodies.step(b, dt, gone)
		if a.act == "bite" and not a.bitten and b.phase > 0.44: a.bitten = true; _bite_lands(a)
		if b.done or a.dead: a.act = ""
	else:
		var v := absf(gone) / maxf(dt, 0.0001); a.v_ema = lerpf(a.v_ema, v, minf(1.0, dt * 10.0)); v = a.v_ema
		var going := absf(gone) > 0.02 * dt or absf(spun) > 0.05 * dt
		if not going and a.want <= 0.0 and v < 0.12:
			a.gait = ""; var c: String = STILL.get(a.state, "threat" if a.kind == "wolf" and a.group.mode == "attack" else ("alert" if a.aware > 0.35 and a.kind != "wolf" else "idle"))
			if not bodies.has_clip(b, c): c = "idle"
			bodies.play(b, c, 0.45 if c == "rest" or b.clip == "rest" else 0.30)
		else:
			if a.kind == "rabbit":
				var run := 2.6 if a.gait != "run" else 1.9
				a.gait = "run" if v > run else "hop"
			else:
				var wt := 2.35 if a.gait in ["trot", "gallop"] else 2.75
				var tg := 5.0 if a.gait == "gallop" else 5.8
				a.gait = "gallop" if v > tg else ("trot" if v > wt else ("stalk" if a.kind == "wolf" and a.state == "stalk" else "walk"))
			bodies.play(b, a.gait, 0.18)
		# turning on the spot is walked too, so the feet do not swivel
		bodies.step(b, dt, gone + (absf(spun) * float(a.spec.feet[0]) if absf(gone) < absf(spun) * 0.5 else 0.0) if a.gait != "" else 0.0)
	var to := 0.0
	if a.look_at != INF:
		var d := angle_difference(a.yaw, a.look_at)
		to = clampf(d, -1.15, 1.15) if absf(d) < 2.4 else 0.0
	a.look = lerpf(a.look, to, minf(1.0, dt * 4.0)); b.look = a.look

func _draw(a: Animal, sink := 0.0) -> void:
	var sn := sin(a.yaw); var cs := cos(a.yaw); var f: float = float(a.spec.feet[0]) * a.scale; var r: float = float(a.spec.feet[1]) * a.scale
	var hf := WorldData.height_at(a.pos.x + sn * f, a.pos.z + cs * f); var hr := WorldData.height_at(a.pos.x + sn * r, a.pos.z + cs * r)
	var ahead := (hf - hr) / (f - r)
	var hl := WorldData.height_at(a.pos.x + cs * 0.3, a.pos.z - sn * 0.3); var h0 := WorldData.height_at(a.pos.x - cs * 0.3, a.pos.z + sn * 0.3)
	bodies.place(a.body, Vector3(a.pos.x, hr - ahead * r - sink, a.pos.z), a.yaw, ahead, (hl - h0) / 0.6)

# ------------------------------------------------------------------ finding them
func nearest(at: Vector3, r: float, kind := "") -> Animal:
	var best: Animal = null; var bd := r * r
	for a in list:
		if a.dead or (kind != "" and a.kind != kind): continue
		var d := Vector2(a.pos.x - at.x, a.pos.z - at.z).length_squared()
		if d < bd: bd = d; best = a
	return best

func scare(at: Vector3, r: float) -> void:
	for a in list:
		if not a.dead and a.pos.distance_squared_to(at) < r * r: _bolt(a, at)
	birds.scare(at, r)

func in_arc(origin: Vector3, dir: Vector3, reach: float, min_cos := 0.45) -> Array:
	var out: Array = []; var f := Vector2(dir.x, dir.z).normalized()
	for a in list:
		if a.dead: continue
		var hit := false
		for c in a.spec.circles:
			var d := Vector2(a.pos.x + sin(a.yaw) * float(c[0]) * a.scale - origin.x, a.pos.z + cos(a.yaw) * float(c[0]) * a.scale - origin.z)
			var l := d.length()
			if l < reach + float(c[1]) and (l < 0.5 or d.dot(f) / l > min_cos): hit = true
		if hit and absf(a.pos.y + float(a.spec.h) * 0.5 - origin.y) < 2.2: out.append(a)
	out.sort_custom(func(x, y): return x.pos.distance_squared_to(origin) < y.pos.distance_squared_to(origin))
	return out

static func _ray_capsule(o: Vector3, d: Vector3, a: Vector3, b: Vector3, r: float) -> float:
	# the closest approach of the ray and the segment
	var u := b - a; var w := o - a; var uu := u.dot(u); var ud := u.dot(d); var dw := d.dot(w); var uw := u.dot(w)
	var den := uu - ud * ud; var s := 0.0
	if den > 1e-6: s = clampf((uw - ud * dw) / den, 0.0, 1.0)
	elif uu > 1e-9: s = clampf(uw / uu, 0.0, 1.0)
	var q := a + u * s; var oc := o - q; var bb := oc.dot(d); var disc := bb * bb - (oc.length_squared() - r * r)
	if disc < 0.0: return INF
	var t := -bb - sqrt(disc)
	return t if t > 0.0 else INF

## what a shot meets first: {} or {a, t, head}
func raycast(o: Vector3, d: Vector3, max_t: float) -> Dictionary:
	var best := {}; var bt := max_t
	for a in list:
		if a.dead: continue
		var to: Vector3 = a.pos + Vector3(0, float(a.spec.h) * 0.5, 0) - o; var al := to.dot(d)
		if al < -1.5 or al > bt + 1.5 or to.length_squared() - al * al > 2.6: continue
		var s: float = a.scale; var f := Vector3(sin(a.yaw), 0, cos(a.yaw)); var y0 := Vector3(0, -0.10 if a.state == "stalk" else 0.0, 0)
		var B: Array = a.spec.body; var hd: Array = a.spec.low if a.body.clip in ["graze", "eat"] else a.spec.head
		var hp: Vector3 = a.pos + y0 + (Vector3(0, float(hd[0]), 0) + f.rotated(Vector3.UP, a.look) * float(hd[1])) * s
		var sh: Vector3 = a.pos + y0 + (Vector3(0, float(B[0]), 0) + f * float(B[2])) * s
		var t := _ray_capsule(o, d, a.pos + y0 + (Vector3(0, float(B[0]), 0) + f * float(B[1])) * s, sh, float(B[3]) * s)
		var tn := _ray_capsule(o, d, sh, hp, float(hd[2]) * 0.7 * s); var th := _ray_capsule(o, d, hp, hp + Vector3(0, 0.01, 0), float(hd[2]) * s)
		var m := minf(t, minf(tn, th))
		if m < bt: bt = m; best = {"a": a, "t": m, "head": th <= m + 0.03}
	return best

func mod_shot(eye: Vector3, dir: Vector3, max_t: float) -> Dictionary:
	var h := raycast(eye, dir, max_t)
	if h.is_empty(): return birds.shot(eye, dir, max_t)
	var a: Animal = h.a; var head: bool = h.head
	return {"t": h.t, "hit": func(dmg: float, d: Vector3) -> bool: return damage(a, dmg * (2.4 if head else 1.0), d, "player")}

func mod_melee(eye: Vector3, flat: Vector3, reach: float, dmg: float, _w) -> bool:
	for a in in_arc(eye, flat, reach):
		if WorldData.blocked(eye, a.pos + Vector3(0, float(a.spec.h) * 0.6, 0)): continue
		var ko := damage(a, dmg, flat, "player")
		if game.hud.has_method("hitmark"): game.hud.hitmark(ko)
		return true
	return false

# ------------------------------------------------------------------ butchering
func _yield(a: Animal) -> Dictionary:
	var out := {"raw_meat": a.meat_left}
	if a.kind == "deer": out["hide"] = 2
	elif a.kind == "wolf": out["hide"] = 1
	elif a.id % 2 == 0: out["hide"] = 1
	return out

func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	_aim = null
	if game.action != null: return {}
	var best := INF
	for a in list:
		if not a.dead or a.butchered or a.dead_t < 1.0 or a.dead_t > CARCASS: continue
		if Vector2(a.pos.x - eye.x, a.pos.z - eye.z).length() > reach + 0.6: continue
		var f: Vector3 = Vector3(sin(a.yaw), 0, cos(a.yaw)) * float(a.spec.body[2]) * 1.3 * float(a.scale); var c: Vector3 = a.pos + Vector3(0, float(a.spec.circles[0][1]) * 0.7, 0)
		var t := _ray_capsule(eye, fwd, c - f, c + f, maxf(0.30, float(a.spec.circles[0][1]) + 0.16))
		if t < best and t < minf(reach + 0.4, wall_t + 0.2): best = t; _aim = a
	if _aim == null: return {}
	var a := _aim
	if not game.player.inv.has_tool("knife"):
		return {"t": best, "prompt": "Dead %s  ·  you need a knife to butcher it" % a.spec.name, "act": func() -> void: game.hud.notify("You need a knife or a machete to butcher it.", "bad"); Sfx.play("ui_error")}
	var bits: Array = []; var y := _yield(a)
	for k in y:
		if int(y[k]) > 0: bits.append("%d %s" % [y[k], String(Items.def(k).name).to_lower()])
	return {"t": best, "prompt": "[%s]  Butcher the %s  ·  %s" % [Settings.key_name("interact"), a.spec.name, ", ".join(bits) if not bits.is_empty() else "little left"], "act": butcher.bind(a)}

func butcher(a: Animal) -> void:
	Sfx.play("search")
	game.start_action("Butchering the %s..." % a.spec.name, float(a.spec.secs), func() -> void:
		if not is_instance_valid(a) or a.butchered or not a.dead or not (a in list): return
		var y := _yield(a)
		a.butchered = true; a.dead_t = 0.0; a.body.blood = 1.0; _draw(a)
		game.fx.blood_pool(a.pos, 0.5 if a.kind == "rabbit" else 1.2); Sfx.play("hit_flesh", {"pos": a.pos, "pitch": 0.8})
		for k in y:
			if int(y[k]) > 0: game.give_or_drop(k, int(y[k]))
		game.player.gain_xp("scavenging", 6.0 if a.kind == "rabbit" else 14.0, game.game_min)
		if a.prey != null: a.prey.corpse = false
	, true)
