extends Node3D
## The living: every resident of the town and every stranger holed up in the valley. This file is their bodies — how they
## walk (paths, doors, never through anything or anyone), what they notice, fight and flee, talk, get bitten, sicken,
## turn, die. What a resident ought to be doing right now is decided in town_goals.gd; who they are is people.gd.
## Ported from src/ai/survivors.ts, with solid movement of its own: every step is checked against the real colliders, the
## other people, the player and the dead, and a step that would end inside anything is not taken.

const P := preload("res://scripts/people.gd")
const Pathing := preload("res://scripts/pathing.gd")
const Bodies := preload("res://characters/bodies.gd")
const TOOL := {"none": 0, "gun": 1, "axe": 2, "hoe": 3, "wrench": 4, "bat": 5, "medbag": 6, "ladle": 7}
const JOB_TOOL := {"idle": 0, "farmer": 3, "cook": 7, "guard": 1, "lumberjack": 2, "mechanic": 4, "medic": 6}
const JOB_MELEE := {"idle": 0.0, "farmer": 5.0, "cook": 2.0, "guard": 4.0, "lumberjack": 12.0, "mechanic": 6.0, "medic": 0.0}
const R := 0.3
const H := 1.7
const STEP := 0.45
const GAP := 0.52                  # nobody's middle comes closer to another's than this
const GAP_PLAYER := 0.62
const GAP_ZOMBIE := 0.58

class Person:
	var id := 0
	var p: Dictionary = {}
	var pos := Vector3.ZERO
	var yaw := 0.0
	var speed := 0.0
	var hp := 100.0
	var recruited := false
	var order := "wait"             # follow | guard | scavenge | wait | work
	var role := "brawler"           # shooter | brawler | scavenger
	var ammo := 0
	var hungry := 0
	var thirsty := 0
	var away := 0.0
	var anchor := Vector3.ZERO
	var target = null
	var fire_t := 0.0
	var sense_t := 0.0
	var dead := false
	var job := "idle"
	var home := -1
	var work := -1
	var happy := 60.0
	var meal := false
	var job_lock := false
	var doing := "Keeping their head down"
	var say := ""
	var say_t := 0.0
	var greet_t := 0.0
	var trust := 0
	var mode := "routine"           # routine | fight | flee
	var goal: Dictionary = {}
	var infect := 0.0
	var antibio := 0.0
	var body_t := 0.0
	var will_turn := false
	var chat: Dictionary = {}
	var chat_cd := 0.0
	var task: Dictionary = {}
	var place: Dictionary = {}      # the spot picked for sitting, standing about, lying down
	var night := false
	var threat := 0
	# ---- body
	var body := -1
	var prey = null
	var hidden := false             # indoors: not drawn, not there for anyone
	var clip := &""
	var tool := -1
	var sick := -1.0
	var strike_t := 0.0             # a one-shot (a swing, a flinch) is playing
	var lying := false
	var fixed := false              # sitting, lying, at a bench, up a post: does not give way
	var look := 0.0
	# ---- getting about
	var path := PackedVector3Array()
	var path_i := 0
	var path_to := Vector3.INF
	var path_t := 0.0
	var no_way := 0.0               # game seconds before asking again for a way there was none of
	var stuck := 0
	var best_d := INF
	var best_t := 0.0
	var side := Vector3.INF         # a step aside to let things sort themselves out
	var side_t := 0.0
	var wait_t := 0.0
	var arrived := false
	var slot = null                 # the spot in a building being used
	var stage := ""                 # "" | enter | in | leave
	var slot_i := 0
	var climb := 0.0
	var near: Array = []            # solid things about
	var near_v := -1
	var near_at := Vector3.INF
	var mates: Array = []           # people about
	var dead_near: Array = []       # the dead about
	var mates_t := 0.0
	var from := Vector3.ZERO        # where this step began, and how far from there it may end
	var lim := 1.0
	var debt := 0.0                 # time owed while far from the player
	var step_t := 0.0
	var tick := 0
	var load_node: Node3D = null    # what they carry in their arms
	var load_kind := ""

signal levelled(r, skill, level)

var game
var town                            # sys_town.gd
var goals                           # town_goals.gd
var ways                            # pathing.gd
var list: Array = []
var claims: Dictionary = {}         # "what" -> person id: spots by the fire, benches, trees
var rng := RandomNumberGenerator.new()
var trace := false                  # tests: note why people get stuck
var stuck_log: Array = []
var attend = null                   # whoever the player has a window open with
var _next := 1
var _held: Array = []               # doors people opened: [door, person, seconds]
var _held_t := 0.0
var _paths := 0                     # path searches left this frame
var _frame := 0
var _wired := false
var _by: Dictionary = {}

func _ready() -> void:
	rng.randomize()

func _exit_tree() -> void:
	clear()

func now() -> float: return game.game_min

# ------------------------------------------------------------------ coming and going
func clear() -> void:
	for r in list.duplicate(): _drop(r)
	list.clear(); claims.clear(); _held.clear(); _by.clear(); _next = 1

func _drop(r: Person) -> void:
	_free_slot(r)
	if game != null and is_instance_valid(game) and game.zombies != null and is_instance_valid(game.zombies):
		if r.prey != null: game.zombies.remove_prey(r.prey)
		if r.body >= 0 and is_instance_valid(game.zombies.bodies) and game.zombies.bodies.has_body(r.body): game.zombies.bodies.remove_body(r.body)
	r.prey = null; r.body = -1
	if r.load_node != null and is_instance_valid(r.load_node): r.load_node.queue_free()
	r.load_node = null; r.load_kind = ""

func forget(r: Person) -> void:
	_drop(r); release(r); list.erase(r); _by.erase(r.id)

func by_id(id: int): return _by.get(id)

func spawn(at: Vector3, recruited := false, persona := {}, id := 0) -> Person:
	var r := Person.new()
	var taken: Array = []
	for o in list:
		if not o.dead: taken.append(o.p.first)
	r.p = persona if not persona.is_empty() else P.make(rng, taken, game.day())
	r.id = id if id > 0 else _next
	_next = maxi(_next, r.id + 1)
	r.pos = Vector3(at.x, WorldData.ground_y(at.x, at.z, at.y + 0.1), at.z)
	r.yaw = rng.randf_range(-PI, PI)
	r.role = "shooter" if P.lvl(r.p, "shooting") >= 3 else ("brawler" if P.lvl(r.p, "melee") >= 3 else ("scavenger" if P.lvl(r.p, "scavenging") >= 3 else P.pick(rng, ["shooter", "brawler", "scavenger"])))
	r.ammo = 18 + P.lvl(r.p, "shooting") * 3 if r.role == "shooter" else 0
	r.hp = P.max_hp(r.p)
	r.recruited = recruited; r.order = "work" if recruited else "wait"
	r.anchor = r.pos; r.sense_t = rng.randf() * 0.5; r.chat_cd = rng.randf_range(20.0, 90.0)
	r.tick = rng.randi() % 8
	list.append(r); _by[r.id] = r
	_embody(r)
	return r

func _embody(r: Person) -> void:
	var zs = game.zombies
	if zs == null: return
	if not _wired:
		_wired = true
		zs.human_attacked.connect(_on_attacked)
	var look: Dictionary = r.p.look.duplicate()
	if not look.has("outfit"): look["outfit"] = 0
	if not look.has("sex"): look["sex"] = P.sex_of(String(r.p.first)); look["age"] = int(r.p.get("age", 30))
	if not look.has("gear"): look["gear"] = 0
	var sd := fmod(r.id * 13.37 + float(r.p.age), 97.0)
	r.body = zs.bodies.add_body(Bodies.KIND_HUMAN, sd, look)
	r.prey = zs.add_prey(r, String(r.p.first), r.body)
	r.prey.seed = sd; r.prey.look = look
	r.clip = &""; r.tool = -1; r.sick = -1.0
	_pose(r, &"idle", 0)
	_place(r)

func _place(r: Person) -> void:
	if r.body >= 0:
		game.zombies.bodies.set_pose(r.body, r.pos if not r.hidden else Vector3(r.pos.x, -300.0, r.pos.z), r.yaw)
	if r.prey != null:
		r.prey.pos = r.pos; r.prey.yaw = r.yaw
		r.prey.visible = not r.hidden; r.prey.alive = not r.dead and not r.hidden
		r.prey.move = 0.0 if r.speed < 0.2 else (1.0 if r.speed < 3.4 else 2.0)
	var what := ""
	if (r.clip == &"walk_carry" or r.clip == &"carry") and not r.hidden: what = "logs" if r.job == "lumberjack" or String(r.task.get("id", "")) == "log" else ("planks" if String(r.task.get("id", "")) == "plank" else "crate")
	if what != r.load_kind: _load_up(r, what)
	if r.load_node != null:
		var k := float(r.p.look.get("height", 1.0))
		r.load_node.position = r.pos + Vector3(sin(r.yaw), 0, cos(r.yaw)) * 0.36 * k + Vector3(0, 1.08 * k + (sin(game.time * 9.0) * 0.012 if r.speed > 0.3 else 0.0), 0)
		r.load_node.rotation.y = r.yaw

## something to see in the arms of whoever is carrying: logs, planks or a crate of goods
func _load_up(r: Person, what: String) -> void:
	r.load_kind = what
	if r.load_node != null: r.load_node.queue_free(); r.load_node = null
	if what == "": return
	var n := Node3D.new()
	match what:
		"logs":
			for q in [[-0.02, 0.0, 0.085], [0.13, 0.02, 0.075], [0.05, 0.13, 0.07]]:
				var cm := CylinderMesh.new(); cm.top_radius = q[2]; cm.bottom_radius = q[2] * 1.08; cm.height = 0.95; cm.radial_segments = 10; cm.rings = 1
				_part_of(n, cm, "bark", Vector3(0.02 * q[0], q[1], q[0]), Vector3(0, 0, PI / 2))
				for side in [-1.0, 1.0]:
					var em := CylinderMesh.new(); em.top_radius = q[2] * 0.96; em.bottom_radius = q[2] * 0.96; em.height = 0.006; em.radial_segments = 10; em.rings = 1
					_part_of(n, em, "wood", Vector3(0.02 * q[0] + side * 0.477, q[1], q[0]), Vector3(0, 0, PI / 2))
		"planks":
			for i in 4:
				var bm := BoxMesh.new(); bm.size = Vector3(1.25, 0.03, 0.17)
				_part_of(n, bm, "wood", Vector3((i % 2) * 0.05 - 0.02, i * 0.033 - 0.03, 0.03 + (i % 3) * 0.012), Vector3.ZERO)
		_:
			var bm := BoxMesh.new(); bm.size = Vector3(0.42, 0.24, 0.3)
			_part_of(n, bm, "wood", Vector3(0, 0.05, 0.05), Vector3.ZERO)
			for y in [-0.05, 0.15]:
				var lm := BoxMesh.new(); lm.size = Vector3(0.45, 0.045, 0.33)
				_part_of(n, lm, "woodDark", Vector3(0, y, 0.05), Vector3.ZERO)
	add_child(n); r.load_node = n

static func _part_of(n: Node3D, mesh: Mesh, mat: String, at: Vector3, rot: Vector3) -> void:
	var mi := MeshInstance3D.new(); mi.mesh = mesh; mi.position = at; mi.rotation = rot
	var m: Material = Mats.get_mat(mat)
	if m == null:
		var sm := StandardMaterial3D.new(); sm.albedo_color = Color(0.24, 0.17, 0.11) if mat == "bark" else Color(0.55, 0.41, 0.26); sm.roughness = 0.9; m = sm
	mi.material_override = m; n.add_child(mi)

func _pose(r: Person, clip: StringName, tool := 0, speed := 1.0, opts := {}) -> void:
	if r.body < 0: return
	var bodies = game.zombies.bodies
	if tool != r.tool:
		r.tool = tool; bodies.set_state(r.body, {"tool": tool})
	if r.strike_t > 0.0 and not opts.get("restart", false): return
	if r.clip == clip and clip in [&"idle", &"sit", &"lie", &"cower", &"talk", &"tend", &"stir", &"eat", &"swing", &"aim"]: return
	r.clip = clip
	var o := {"speed": speed}
	o.merge(opts)
	bodies.set_anim(r.body, clip, o)

func _strike(r: Person, clip: StringName, secs: float, tool := -1) -> void:
	_pose(r, clip, r.tool if tool < 0 else tool, 1.0, {"restart": true, "fade": 0.1})
	r.strike_t = secs; r.clip = &"-"

func claim(r: Person, key: String) -> bool:
	var o = claims.get(key)
	if o != null and int(o) != r.id and _by.has(int(o)) and not _by[int(o)].dead: return false
	if o == null or int(o) != r.id:
		release(r); claims[key] = r.id
	return true

func release(r: Person) -> void:
	for k in claims.keys():
		if int(claims[k]) == r.id: claims.erase(k)

func residents() -> Array:
	var out: Array = []
	for r in list:
		if r.recruited and not r.dead: out.append(r)
	return out

func folk() -> Array:
	var out: Array = []
	for r in list:
		if r.recruited and not r.dead and (r.order == "work" or r.order == "guard"): out.append(r)
	return out

func present(r: Person) -> bool:
	return not r.dead and not r.hidden and r.away <= 0.0

func anyone_in(mn: Vector3, mx: Vector3) -> bool:
	for r in list:
		if r.hidden or r.away > 0.0 or (r.dead and r.body_t <= 0.0): continue
		var qx := clampf(r.pos.x, mn.x, mx.x); var qz := clampf(r.pos.z, mn.z, mx.z)
		if Vector2(r.pos.x - qx, r.pos.z - qz).length() < (0.9 if r.lying else 0.4): return true
	return false

# ------------------------------------------------------------------ talk
var _told: Array = []                  # conversations had lately, so nobody repeats them
func speak(r: Person, kind: String, secs := 3.6) -> void:
	# nobody makes small talk while the bell is ringing
	if town.attack_t > 0.0 and r.recruited and (kind.begins_with("greet") or kind in ["chat", "argue", "hungry", "thirsty", "homeless", "levelup"] or JOB_TOOL.has(kind)): kind = "alarm"
	say(r, P.line(rng, kind, r.p), secs)

## `spoken` is what the voice says when the words on screen hold something nobody could have recorded
func say(r: Person, text: String, secs := 3.6, spoken := "") -> void:
	r.say = text; r.say_t = secs
	if game.modules.has("voices"): r.say_t = maxf(minf(secs, 3.2) if spoken == "" else secs, game.modules.voices.say(r, spoken if spoken != "" else text) + 0.7)

## what the state of you, the sky or the yard makes them say instead of hello; "" when nothing does
func _remark(r: Person) -> String:
	var p = game.player; var st = p.stats
	if st.health() < 38.0 or st.bleeding() > 0.0: return "you_hurt"
	if st.guts > 0.3: return "you_reek"
	if p.bloody > 0.55: return "you_bloody"
	if rng.randf() < 0.5: return ""
	for z in game.zombies.list:
		if z.state == Zombies.S_DEAD and z.pos.distance_squared_to(r.pos) < 36.0: return "corpse"
	var w = game.modules.get("weather")
	if w != null and w.rain > 0.3: return "storm" if w.kind == "storm" else ("snow" if w.cold else "rain")
	if w != null and w.snow > 0.5 and rng.randf() < 0.4: return "snow"
	if game.modules.has("sys_auto") and rng.randf() < 0.6 and game.modules.sys_auto.machine_near(r.pos, 9.0) != null: return "works"
	return ""

## two people talking: a written conversation, line by line, each answering the other
func _converse(r: Person, o: Person, dt: float) -> void:
	r.chat.gap = float(r.chat.get("gap", 0.5)) - dt
	if r.say_t > 0.35 or o.say_t > 0.35 or float(r.chat.gap) > 0.0: return
	var foes := bond_of(r, o) < -30.0
	if foes or town.attack_t > 0.0:
		speak(r if rng.randf() < 0.5 else o, "argue", 3.4); r.chat.gap = rng.randf_range(1.0, 3.0); return
	if not r.chat.has("talk"):
		var fit: Array = []
		var h: float = game.hours(); var w = game.modules.get("weather")
		for i in P.Talk.TALKS.size():
			if i in _told: continue
			var when: String = P.Talk.TALKS[i][0]; var night := h >= 21.0 or h < 5.0
			if when == "" or (when == "night" and night) or (when == "day" and not night) or (when == "winter" and game.season() == 3) or (when == "wolves" and h < 11.0 and h > 5.0) or (when == "rain" and w != null and w.rain > 0.2 and not w.cold):
				fit.append(i)
				if when != "" and when != "day": fit.append(i); fit.append(i)
		var k: int = P.pick(rng, fit); _told.append(k)
		if _told.size() > 14: _told.pop_front()
		r.chat.talk = k; r.chat.line = 1; r.chat.first = rng.randf() < 0.5
	var q: Array = P.Talk.TALKS[int(r.chat.talk)]; var i := int(r.chat.line)
	if i >= q.size(): r.chat.t = minf(float(r.chat.t), 0.8); o.chat.t = r.chat.t; return
	say(r if (i % 2 == 1) == bool(r.chat.first) else o, q[i], 3.0)
	r.chat.line = i + 1; r.chat.gap = rng.randf_range(0.0, 0.5)
	r.chat.t = maxf(float(r.chat.t), 7.0); o.chat.t = maxf(float(o.chat.t), 7.0)

func bond(a: Person, b: Person, d: float) -> void:
	a.p.bonds[str(b.id)] = clampf(float(a.p.bonds.get(str(b.id), 0.0)) + d, -100.0, 100.0)
	b.p.bonds[str(a.id)] = clampf(float(b.p.bonds.get(str(a.id), 0.0)) + d, -100.0, 100.0)

static func bond_of(a: Person, b: Person) -> float:
	return float(a.p.bonds.get(str(b.id), 0.0))

func xp(r: Person, skill: String, amount: float) -> void:
	var before := P.level(r.p)
	var up := P.gain(r.p, skill, amount)
	if up > 0:
		var nm: String = P.skill(skill).name
		if r.recruited: game.hud.notify("%s is now %s %d." % [r.p.first, nm, up], "xp")
		if present(r) and r.say_t <= 0.0: speak(r, "levelup")
		P.think(r.p, now(), "learned", "Getting better at %s" % nm.to_lower(), 4, 12)
		levelled.emit(r, skill, up)
	var after := P.level(r.p)
	if after > before:
		r.hp = minf(P.max_hp(r.p), r.hp + 10.0)
		if r.recruited: game.hud.notify("%s reached level %d: %s." % [r.p.first, after, P.rank(after)], "good")
		levelled.emit(r, "", after)

# ------------------------------------------------------------------ harm
func _on_attacked(prey, z, dmg) -> void:
	if prey != null and prey.owner is Person: attacked(prey.owner, z, float(dmg))

func attacked(r: Person, z, dmg: float) -> void:
	if r.dead or r.hidden: return
	var tough := P.has(r.p, "tough")
	r.hp -= dmg * (0.75 if tough else 1.0); r.p.wounds = int(r.p.wounds) + 1
	Sfx.play("player_hurt", {"pos": r.pos + Vector3(0, 1.4, 0), "pitch": 1.15 + (r.id % 5) * 0.04, "volume": 0.7})
	if game.get("fx") != null and z != null:
		game.fx.blood(r.pos + Vector3(0, 1.2, 0), (r.pos - z.pos).normalized())
	if not r.fixed: _strike(r, &"hit", 0.35)
	if rng.randf() < 0.3: speak(r, "hurt", 2.2)
	P.think(r.p, now(), "hurt", "Was mauled by the dead", -6, 18)
	if r.infect <= 0.0 and z != null and rng.randf() < (0.34 if int(z.type) == 2 else 0.22) * (0.5 if tough else 1.0): bite(r)
	r.sense_t = minf(r.sense_t, 0.05)
	if r.hp <= 0.0: die(r, true)

func bite(r: Person) -> void:
	r.infect = 0.02
	if r.recruited:
		game.hud.notify("%s has been bitten. Antiviral serum will save them; antibiotics only buy time." % r.p.first, "bad")
		speak(r, "bitten", 5.0)
	P.think(r.p, now(), "bitten", "Bitten. Knows what that means", -18, 72)

func die(r: Person, by_dead: bool) -> void:
	if r.dead: return
	_leave_slot_now(r)
	release(r)
	r.dead = true; r.hp = 0.0; r.target = null; r.chat = {}; r.speed = 0.0; r.hidden = false; r.say_t = 0.0
	r.will_turn = by_dead or r.infect > 0.0
	r.body_t = rng.randf_range(45.0, 100.0) if r.will_turn else 240.0
	r.lying = true; r.fixed = true; r.strike_t = 0.0
	_pose(r, &"lie", 0, 1.0, {"fade": 0.55})
	if r.prey != null: r.prey.corpse = true; r.prey.quiet = true
	_place(r)
	if game.get("fx") != null: game.fx.blood_pool(r.pos, 1.1)
	if r.recruited:
		game.hud.notify("%s %s is dead.%s" % [r.p.first, r.p.last, " They will not stay down for long. Lay them to rest before they rise." if r.will_turn else ""], "bad")
	mourn(r, false)

## the fever wins
func turn(r: Person) -> void:
	if not r.dead:
		_leave_slot_now(r)
		r.dead = true; r.hp = 0.0; r.hidden = false; r.lying = true
		if r.recruited: game.hud.notify("%s %s has turned." % [r.p.first, r.p.last], "bad")
		mourn(r, true)
	elif r.recruited:
		game.hud.notify("%s's body is getting back up." % r.p.first, "bad")
	r.body_t = 0.0
	_place(r)
	if r.prey != null: game.zombies.spawn_turned(r.prey)
	Sfx.play("zombie_alert", {"pos": r.pos + Vector3(0, 1, 0)})
	forget(r)

## put a body beyond the reach of the fever
func lay_to_rest(r: Person) -> bool:
	if not r.dead or r.body_t <= 0.0: return false
	for o in residents(): P.think(o.p, now(), "rest%d" % r.id, "%s was laid to rest properly" % r.p.first, 3, 36)
	if town != null: town.add_grave(r)
	forget(r)
	return true

func mourn(r: Person, turned: bool) -> void:
	if not r.recruited: return
	for o in residents():
		if o == r: continue
		var b := bond_of(o, r)
		var v := -(5.0 + maxf(0.0, b) / 7.0) * (1.3 if P.has(o.p, "gloomy") else 1.0) + (4.0 if b < -30.0 else 0.0)
		P.think(o.p, now(), "death%d" % r.id, ("Lost a friend: %s%s" % [r.p.first, " turned" if turned else ""]) if b > 40.0 else "%s %s" % [r.p.first, "turned" if turned else "died"], round(v), 60)
		if b > 40.0 and present(o) and o.pos.distance_squared_to(r.pos) < 900.0: speak(o, "grief", 5.0)

func cure(r: Person) -> bool:
	var was := r.infect > 0.0
	r.infect = 0.0; r.antibio = 0.0
	for i in range(r.p.thoughts.size() - 1, -1, -1):
		if r.p.thoughts[i].id in ["bitten", "fever"]: r.p.thoughts.remove_at(i)
	if was: P.think(r.p, now(), "cured", "Was pulled back from the fever", 14, 72)
	return was

# ------------------------------------------------------------------ every frame
func update(dt: float, dt_min: float) -> void:
	_frame += 1
	ways.update(dt)
	_paths = 2
	var pp: Vector3 = game.player.pos
	for i in range(list.size() - 1, -1, -1):
		if i >= list.size(): continue
		var r: Person = list[i]
		# far away, people are moved less often in longer strides (each stride still checked in short steps)
		var d2 := (r.pos.x - pp.x) * (r.pos.x - pp.x) + (r.pos.z - pp.z) * (r.pos.z - pp.z)
		var every := 1 if d2 < 3600.0 else (3 if d2 < 19600.0 else 6)
		r.debt += dt; r.step_t += dt_min
		if (_frame + r.tick) % every != 0: continue
		var e := minf(r.debt, 0.2); var em := r.step_t
		r.debt = 0.0; r.step_t = 0.0
		_live(r, e, em, pp)
	_held_t += dt
	if _held_t > 0.2:
		_mind_doors(_held_t); _held_t = 0.0

func _live(r: Person, dt: float, dt_min: float, pp: Vector3) -> void:
	if r.dead:
		if r.body_t > 0.0:
			r.body_t -= dt
			if r.body_t <= 0.0:
				if r.will_turn: turn(r)
				else: forget(r)
		return
	if r.away > 0.0:
		r.away -= dt_min; r.doing = "Out scavenging"
		if r.away <= 0.0: town.back_from_run(r)
		_place(r)
		return
	r.say_t = maxf(0.0, r.say_t - dt); r.greet_t = maxf(0.0, r.greet_t - dt); r.chat_cd = maxf(0.0, r.chat_cd - dt)
	r.strike_t = maxf(0.0, r.strike_t - dt); r.no_way = maxf(0.0, r.no_way - dt)
	if r.strike_t <= 0.0 and r.clip == &"-": r.clip = &""
	if r.infect > 0.0:
		var was := r.infect
		r.infect += dt_min / (60.0 * (52.0 if P.has(r.p, "resistant") else 30.0)) * (0.3 if r.antibio > 0.0 else 1.0)
		r.antibio = maxf(0.0, r.antibio - dt_min / 60.0)
		if was < 0.35 and r.infect >= 0.35:
			P.think(r.p, now(), "fever", "Burning with fever", -12, 60)
			if r.recruited: game.hud.notify("%s is running a fever. The bite is taking hold; serum can still save them." % r.p.first, "bad")
			speak(r, "fever", 5.0)
		if was < 0.75 and r.infect >= 0.75 and r.recruited: game.hud.notify("%s is fading fast. They will turn within hours." % r.p.first, "bad")
		if r.infect >= 1.0:
			if r.hidden: _step_out_now(r)
			turn(r)
			return
	var sick := clampf((r.infect - 0.3) / 0.5, 0.15, 1.0) if r.infect > 0.3 else 0.0
	if absf(sick - r.sick) > 0.04:
		r.sick = sick
		game.zombies.bodies.set_state(r.body, {"sick": sick})
	var mh := P.max_hp(r.p)
	if r.hp < mh: r.hp = minf(mh, r.hp + dt_min * (0.15 if r.hidden else (0.12 if r.fixed else 0.04)))
	r.sense_t -= dt
	if r.sense_t <= 0.0:
		r.sense_t = rng.randf_range(0.3, 0.5)
		P.prune(r.p, now())
		_think(r, pp)
		if r.dead: return
	r.from = r.pos; r.lim = 0.1 + 6.0 * dt
	_act(r, dt, pp, mh)
	_place(r)

## indoors when the fever or the walls give out: they are found at the door
func _step_out_now(r: Person) -> void:
	if r.slot != null:
		var pt: Vector3 = r.slot.pts[r.slot.pts.size() - 1]
		r.pos = Vector3(pt.x, WorldData.ground_y(pt.x, pt.z, pt.y + 0.6), pt.z)
		if r.hidden: r.slot.b.inside = maxi(0, int(r.slot.b.inside) - 1)
	r.hidden = false

# ------------------------------------------------------------------ what they do with the moment
func _armed(r: Person) -> bool: return (r.role == "shooter" or r.job == "guard") and r.ammo > 0

func _act(r: Person, dt: float, pp: Vector3, mh: float) -> void:
	var g := r.goal
	var clip := &"idle"; var tool := 0
	var dest := Vector3.INF; var want := 0.0; var arrive := 0.6; var face = null
	var perched: bool = r.stage == "in" and r.slot != null and r.slot.kind == "perch"
	r.fixed = false; r.lying = false
	# ---- the fight comes first
	var z = r.target
	r.fire_t -= dt
	if r.mode == "fight" and z != null and z.state != &"dead" and not z.gone and (r.stage == "" or perched):
		var dx: float = z.pos.x - r.pos.x; var dz: float = z.pos.z - r.pos.z
		var d := sqrt(dx * dx + dz * dz); var to := atan2(dx, dz)
		tool = _melee_tool(r)
		if _armed(r) and (d > 2.2 or perched):
			tool = TOOL.gun; clip = &"aim"
			r.yaw = rotate_toward(r.yaw, to, dt * 7.0)
			if r.fire_t <= 0.0 and absf(angle_difference(r.yaw, to)) < 0.25: _shoot(r, z, d)
			if d < 4.5 and not perched:
				# keep them at arm's length, if there is room behind
				var back := r.pos - Vector3(dx, 0, dz).normalized() * 1.6
				if not is_nan(Pathing.walk(r.pos, back, 0.34, false)): _walk_line(r, back, 2.4, dt, false)
				else: _halt(r, dt)
				if r.speed > 0.4: clip = &"walk_aim"
			else: _halt(r, dt)
			_show(r, clip, tool, true)
			return
		if perched:
			_halt(r, dt); _show(r, &"aim", TOOL.gun, true)
			return
		if d < 1.7:
			r.yaw = rotate_toward(r.yaw, to, dt * 9.0)
			_halt(r, dt)
			if r.fire_t <= 0.0 and absf(angle_difference(r.yaw, to)) < 0.6: _swing(r, z, tool)
			_show(r, &"idle", tool, true)
			return
		dest = z.pos; want = 3.6; arrive = 1.35
	elif r.stage != "":
		_use_slot(r, dt)
		return
	elif g.has("pos") or (g.has("slot") and _slot_ok(g.slot)):
		if g.has("slot") and _slot_ok(g.slot):
			var s: Dictionary = g.slot
			var p0: Vector3 = s.pts[0]
			var free := (int(s.by) == 0 or int(s.by) == r.id) and _lane_free(r, s)
			dest = p0; want = float(g.want); arrive = 0.3 if free else 1.5
			if free and _flat(r.pos, p0) < 0.34:
				s.by = r.id; r.slot = s; r.stage = "enter"; r.slot_i = 1; r.path = PackedVector3Array(); r.stuck = 0; r.best_d = INF; r.climb = 0.0
				_use_slot(r, dt)
				return
			tool = int(g.get("tool", 0)) if g.get("carry_tool", false) else 0
		else:
			dest = g.pos; want = float(g.want); arrive = float(g.get("arrive", 0.6))
			tool = int(g.get("tool", 0))
			if _flat(r.pos, dest) <= arrive or (r.arrived and _flat(r.pos, dest) <= arrive + 0.5):
				dest = Vector3.INF
				clip = g.get("clip", &"idle"); face = g.get("face")
				if g.has("look_at"): face = atan2(g.look_at.x - r.pos.x, g.look_at.z - r.pos.z)
	# ---- a conversation: stand close, face each other, take turns
	if not r.chat.is_empty():
		if r.mode != "routine": r.chat = {}
		else:
			var o = by_id(int(r.chat.with))
			if o == null or not present(o) or o.chat.is_empty() or int(o.chat.with) != r.id or o.stage != "": r.chat = {}; r.chat_cd = 20.0
			else:
				var d := _flat(o.pos, r.pos)
				r.chat.t = float(r.chat.t) - dt
				if d > 1.75:
					dest = o.pos; want = 1.6; arrive = 1.45
				else:
					dest = Vector3.INF; face = atan2(o.pos.x - r.pos.x, o.pos.z - r.pos.z)
					clip = &"talk" if r.say_t > 0.0 or (o.say_t <= 0.0 and int(game.time * 0.4 + r.id) % 3 == 0) else &"idle"
					tool = 0; r.doing = "Talking with %s" % o.p.first
					if r.chat.lead: _converse(r, o, dt)
				if float(r.chat.t) <= 0.0:
					if r.chat.lead and d <= 2.2: _end_chat(r, o)
					r.chat = {}; r.chat_cd = rng.randf_range(50.0, 160.0)
	# ---- the player is talking to them
	if attend == r and r.mode == "routine" and r.chat.is_empty():
		dest = Vector3.INF; clip = &"talk" if r.say_t > 0.0 else &"idle"; tool = 0
		face = atan2(pp.x - r.pos.x, pp.z - r.pos.z)
	# ---- glance at the player, and a word in passing
	var pd := _flat(pp, r.pos)
	if pd < 3.4 and r.mode == "routine" and r.chat.is_empty():
		var ty := atan2(pp.x - r.pos.x, pp.z - r.pos.z)
		r.look = clampf(angle_difference(r.yaw, ty), -1.0, 1.0)
		if r.greet_t <= 0.0 and r.say_t <= 0.0 and absf(angle_difference(r.yaw, ty)) < 1.4 and absf(pp.y - r.pos.y) < 1.5:
			r.greet_t = rng.randf_range(70.0, 160.0)
			var h: float = game.hours()
			var note := _remark(r) if r.recruited else ""
			speak(r, note if note != "" else "stranger" if not r.recruited else ("hungry" if r.hungry > 0 else ("thirsty" if r.thirsty > 0 else ("homeless" if r.order == "work" and r.home < 0 else ("fever" if r.infect > 0.35 else ("greet_night" if h >= 22.0 or h < 5.0 else (r.job if rng.randf() < 0.45 and r.order == "work" else "greet")))))), 4.0)
	else: r.look = 0.0
	# ---- asked to step aside
	if r.side != Vector3.INF and r.mode == "routine" and dest == Vector3.INF:
		r.side_t -= dt
		if r.side_t <= 0.0 or _flat(r.pos, r.side) < 0.15: r.side = Vector3.INF
		else:
			r.arrived = false
			_walk_line(r, r.side, 1.5, dt, true); _show(r, &"idle", tool)
			return
	# ---- go, or be there
	if dest != Vector3.INF and want > 0.0:
		var slow := (1.0 - maxf(r.sick, 0.0) * 0.45) * (0.9 if P.has(r.p, "frail") else 1.0) * (0.92 if int(r.p.age) > 62 else 1.0) * (0.8 if r.hp < mh * 0.35 else 1.0)
		r.arrived = false
		var there := _travel(r, dest, want * slow, arrive, dt)
		if there: r.arrived = true
		var carry: bool = g.get("carry", false) and r.mode == "routine" and r.chat.is_empty()
		_show(r, &"carry" if carry else (&"cower" if r.mode == "flee" and r.speed < 0.2 and r.threat > 0 else &"idle"), tool)
		return
	r.arrived = true
	_halt(r, dt)
	if r.mode == "flee": clip = &"cower"; tool = 0
	if face != null: r.yaw = rotate_toward(r.yaw, float(face), dt * 3.0)
	if clip in [&"sit", &"lie"] and r.speed < 0.1:
		r.fixed = true; r.lying = clip == &"lie"
	_show(r, clip, tool)
	if clip == &"swing" and r.speed < 0.2: _work_noise(r, dt, tool)

func _melee_tool(r: Person) -> int:
	return TOOL.bat if r.role == "brawler" or r.job in ["guard", "idle"] else int(JOB_TOOL[r.job])

func _work_noise(r: Person, dt: float, tool: int) -> void:
	r.side_t -= dt
	if r.side_t <= 0.0:
		r.side_t = 1.25
		if r.pos.distance_squared_to(game.player.pos) < 1600.0:
			Sfx.play("chop" if tool == TOOL.axe else "build_hammer", {"pos": r.pos + Vector3(0, 1, 0), "volume": 0.5})

func _halt(r: Person, dt: float) -> void:
	r.speed = move_toward(r.speed, 0.0, dt * 9.0)
	if r.speed < 0.02: r.speed = 0.0
	_settle(r, dt)

## standing still: make room for others, keep the feet on the ground
func _settle(r: Person, dt: float) -> void:
	if r.stage == "in": return
	r.mates_t -= dt
	if r.mates_t <= 0.0: _look_about(r)
	if not r.fixed: _part(r)
	else: _hold_player(r)
	_feet(r, dt)

## what the body shows
func _show(r: Person, clip: StringName, tool := 0, fighting := false) -> void:
	var c := clip; var sp := 1.0
	if r.speed > 0.25:
		sp = r.speed
		if fighting and tool == TOOL.gun: c = &"walk_aim"
		elif r.speed > 3.3: c = &"run"
		elif clip == &"carry": c = &"walk_carry"
		else: c = &"walk"
	elif clip == &"carry": c = &"carry"
	if r.prey != null: r.prey.quiet = c in [&"cower", &"sit", &"lie"]
	_pose(r, c, tool, sp, {"fade": 0.45} if c in [&"sit", &"lie", &"cower"] or r.clip in [&"sit", &"lie", &"cower"] else {})
	game.zombies.bodies.set_look(r.body, r.look)

func _shoot(r: Person, z, d: float) -> void:
	var from := r.pos + Vector3(0, 1.4, 0); var at: Vector3 = z.pos + Vector3(0, 1.2, 0)
	var dir := (at - from).normalized()
	# not through a friend
	if _in_line(game.player.pos, r.pos, z.pos): r.fire_t = 0.3; return
	for o in r.mates:
		if o != r and present(o) and absf(o.pos.y - r.pos.y) < 1.4 and _in_line(o.pos, r.pos, z.pos): r.fire_t = 0.3; return
	if WorldData.blocked(from, at) and r.stage != "in": r.fire_t = 0.4; return
	var sk := P.lvl(r.p, "shooting")
	r.fire_t = maxf(0.45, 1.1 - sk * 0.05) * rng.randf_range(0.85, 1.15); r.ammo -= 1
	var dark: float = (1.0 - float(game.sky.daylight)) * (0.03 if P.has(r.p, "nightowl") else 0.16)
	var hit := clampf(0.36 + sk * 0.055 + (0.12 if P.has(r.p, "deadeye") else 0.0) - d * 0.007 - dark - maxf(r.sick, 0.0) * 0.2, 0.08, 0.96)
	if rng.randf() < hit:
		var killed: bool = game.zombies.damage(z, 48.0, dir, {"head": rng.randf() < 0.08 + sk * 0.03, "knock": 0.6, "by_player": false})
		game.fx.blood(z.pos + Vector3(0, 1.3, 0), dir)
		xp(r, "shooting", 12.0 if killed else 3.0)
		if killed: _scored(r)
	else: xp(r, "shooting", 0.6)
	game.fx.sparks(from + dir * 0.75, dir)
	Sfx.play("gunshot_pistol", {"pos": from, "volume": 0.8})
	game.zombies.noise(r.pos, 55.0)
	if town != null: town.heat_event(1.5)
	if r.ammo == 0:
		speak(r, "noammo", 3.0)
		if r.recruited: game.hud.notify("%s: \"%s\"" % [r.p.first, r.say], "bad")

static func _in_line(p: Vector3, a: Vector3, b: Vector3) -> bool:
	var ab := Vector2(b.x - a.x, b.z - a.z); var ap := Vector2(p.x - a.x, p.z - a.z)
	var t := ap.dot(ab) / maxf(ab.length_squared(), 0.01)
	return t > 0.02 and t < 0.98 and (ap - ab * t).length() < 0.55

func _swing(r: Person, z, tool: int) -> void:
	var sk := P.lvl(r.p, "melee")
	r.fire_t = maxf(0.55, 1.0 - sk * 0.035)
	_strike(r, &"melee", 0.5, tool)
	var dir: Vector3 = (z.pos - r.pos).normalized()
	var dmg := (16.0 + sk * 4.0 + (10.0 if r.role == "brawler" else 0.0) + float(JOB_MELEE[r.job])) * (1.0 - maxf(r.sick, 0.0) * 0.4)
	var killed: bool = game.zombies.damage(z, dmg, dir, {"head": rng.randf() < 0.1 + sk * 0.02, "knock": 1.1 + sk * 0.05, "by_player": false})
	Sfx.play("hit_flesh", {"pos": z.pos + Vector3(0, 1, 0)})
	xp(r, "melee", 12.0 if killed else 4.0)
	if killed: _scored(r)

func _scored(r: Person) -> void:
	r.p.kills = int(r.p.kills) + 1; r.p.bonus_xp = float(r.p.bonus_xp) + 6.0
	if town != null: town.heat_event(1.5)
	if r.say_t <= 0.0 and rng.randf() < 0.4: speak(r, "kill", 2.5)
	var co := P.has(r.p, "coward")
	P.think(r.p, now(), "kill", "Had to kill one. Still shaking" if co else "Put one of the dead down", -3 if co else (5 if P.has(r.p, "brave") else 2), 10)
	if int(r.p.kills) == 10: P.think(r.p, now(), "blooded", "Ten kills. Not afraid of them any more", 6, 720)

func _end_chat(a: Person, b: Person) -> void:
	var d := 3.0 + rng.randf_range(-3.0, 4.0)
	for q in [a, b]:
		if P.has(q.p, "cheerful") or P.has(q.p, "sociable"): d += 1.2
		if P.has(q.p, "gloomy"): d -= 1.0
		if P.has(q.p, "loner"): d -= 0.8
	if a.p.bg == b.p.bg: d += 1.0
	if absf(float(a.p.age) - float(b.p.age)) < 8.0: d += 0.5
	if a.home >= 0 and a.home == b.home: d += 0.5
	var before := bond_of(a, b)
	bond(a, b, d)
	for w in [[a, b], [b, a]]:
		if d > 0.0: P.think(w[0].p, now(), "chat", "Good talk with %s" % w[1].p.first, 5 if P.has(w[0].p, "sociable") else (1 if P.has(w[0].p, "loner") else 3), 8)
		else: P.think(w[0].p, now(), "row", "Argued with %s" % w[1].p.first, -3, 8)
		if P.has(w[1].p, "cheerful") and d > 0.0: P.think(w[0].p, now(), "cheered", "%s cheered them up" % w[1].p.first, 3, 10)
		if before < 40.0 and bond_of(a, b) >= 40.0: P.think(w[0].p, now(), "friend", "Made a friend", 6, 48)

# ------------------------------------------------------------------ thinking (a few times a second)
func _think(r: Person, pp: Vector3) -> void:
	var p := r.p; var mh := P.max_hp(p)
	var armed := _armed(r)
	var perched: bool = r.stage == "in" and r.slot != null and r.slot.kind == "perch"
	var reach := (36.0 if perched else 22.0) if armed else 15.0
	var best = null; var bd := reach * reach; var close := 0; var cd := INF; var cz = null
	if not r.hidden:
		var rays := 4
		for z in game.zombies._active:
			if z.state == &"dead" or z.frozen or z.gone or z.state == &"dormant": continue
			var dx: float = z.pos.x - r.pos.x; var dz: float = z.pos.z - r.pos.z
			var d := dx * dx + dz * dz
			if d > 1400.0: continue
			if d < 100.0: close += 1
			if d < cd: cd = d; cz = z
			if d < bd and rays > 0:
				rays -= 1
				if d < 4.0 or perched or not WorldData.blocked(r.pos + Vector3(0, 1.5, 0), z.pos + Vector3(0, 1.4, 0)): bd = d; best = z
	cd = sqrt(cd)
	r.target = best; r.threat = close
	var allies := 0
	if best != null:
		for o in list:
			if o != r and o.recruited and present(o) and o.pos.distance_squared_to(r.pos) < 100.0: allies += 1
		if pp.distance_squared_to(r.pos) < 144.0: allies += 1
	var brave := P.has(p, "brave"); var coward := P.has(p, "coward")
	var nerve := 0.5 + (0.4 if brave else 0.0) - (0.45 if coward else 0.0) + P.lvl(p, "melee") * 0.03 + P.level(p) * 0.01 + (0.2 if armed else 0.0) + allies * 0.06 \
		- maxf(0.0, close - 1.0) * 0.09 - (1.0 - r.hp / mh) * 0.35 + (0.15 if r.order == "follow" else 0.0) + (0.25 if r.job == "guard" else 0.0) + (0.1 if int(p.kills) >= 10 else 0.0) - (0.2 if r.infect > 0.35 else 0.0)
	var was := r.mode
	if best == null or r.hidden: r.mode = "flee" if cd < 6.0 and nerve < 0.3 and not r.hidden else "routine"
	else:
		var d := sqrt(bd)
		if not r.recruited: r.mode = "fight" if d < 1.9 and nerve > 0.5 else ("flee" if d < 9.0 else "routine")
		elif perched: r.mode = "fight" if armed else "routine"
		elif r.hp < mh * 0.3 and not brave: r.mode = "flee"
		elif nerve < 0.32: r.mode = "flee" if d < 13.0 else "routine"
		elif armed or d < 8.0 or brave or r.order == "follow" or r.job == "guard": r.mode = "fight"
		else: r.mode = "fight" if d < 5.0 else "routine"
	# nowhere left to run
	if r.mode == "flee" and best != null and bd < 2.9 and r.stage == "" and r.speed < 0.6 and (r.best_t > 0.4 or r.path.is_empty()): r.mode = "fight"
	if was == "routine" and r.mode != "routine":
		if r.say_t <= 0.0: speak(r, ("alarm" if coward or rng.randf() < 0.5 else "flee") if r.mode == "flee" else "fight", 3.0)
		if r.recruited and r.order != "follow" and best != null and town != null: town.alarm(best.pos)
		r.chat = {}; r.path = PackedVector3Array(); r.path_t = 0.0; r.stuck = 0
		if r.mode == "flee": P.think(p, now(), "scare", "Ran for their life", -3 if coward else -5, 6)
	elif was != "routine" and r.mode == "routine":
		r.path = PackedVector3Array(); r.path_t = 0.0
	# someone in the middle of using a door or a ladder finishes that first; at a bench they drop everything
	if r.mode != "routine" and r.stage == "in" and not perched and not r.hidden: r.stage = "leave"; r.slot_i = r.slot.pts.size() - 2
	if r.mode == "flee":
		var safe: Dictionary = {}
		if r.recruited and r.order != "follow": safe = goals.shelter(r)
		elif r.recruited:
			var yw: float = game.player.yaw
			safe = {"pos": pp + Vector3(sin(yw), 0, cos(yw)) * 2.0, "want": 5.4, "arrive": 0.9, "doing": "Hiding behind you"}
		if safe.is_empty() and cz != null: safe = _run_from(r, cz)
		if not safe.is_empty(): _set_goal(r, safe)
		return
	if r.mode == "fight":
		r.doing = "Shooting" if armed else "Fighting"
		return
	if r.recruited and (r.order == "work" or r.order == "guard"):
		var g: Dictionary = goals.goal(r)
		_set_goal(r, g)
		if g.get("social", false) and r.chat.is_empty() and r.chat_cd <= 0.0 and r.stage == "":
			for o in list:
				if o == r or not o.recruited or not present(o) or not o.chat.is_empty() or o.chat_cd > 0.0 or o.mode != "routine" or o.stage != "" or not o.goal.get("social", false) or o.fixed != r.fixed: continue
				if o.pos.distance_squared_to(r.pos) > (9.0 if r.fixed else 100.0): continue
				var secs := rng.randf_range(14.0, 30.0)
				r.chat = {"with": o.id, "t": secs, "lead": true}; o.chat = {"with": r.id, "t": secs, "lead": false}
				break
	elif r.recruited and r.order == "scavenge": _set_goal(r, goals.leave_for_run(r))
	elif r.recruited and r.order == "follow":
		var i := 0
		for o in list:
			if o == r: break
			if o.recruited and not o.dead and o.order == "follow": i += 1
		var side := (1.0 if i % 2 == 1 else -1.0) * (1.2 + int(i / 2) * 0.9); var back := 2.0 + int(i / 2) * 1.2
		var yw: float = game.player.yaw
		var slot := pp + Vector3(cos(yw), 0, -sin(yw)) * side + Vector3(sin(yw), 0, cos(yw)) * back
		if is_nan(Pathing.walk(pp, slot, R + 0.03, false)): slot = pp
		var d := r.pos.distance_to(pp)
		# close enough already: no need to shuffle after every turn of the head
		if d < 3.4 and r.arrived: slot = r.pos
		_set_goal(r, {"pos": slot, "want": 6.0 if d > 11.0 else (4.2 if d > 5.0 else 2.6), "arrive": 1.3, "tool": TOOL.gun if armed else (TOOL.bat if r.role == "brawler" else 0), "doing": "Following you"})
	else:
		if r.task.get("kind") != "loiter" or float(r.task.t) < now():
			var spot := r.anchor
			for _k in 5:
				var a := rng.randf_range(0.0, TAU); var q := r.anchor + Vector3(cos(a), 0, sin(a)) * rng.randf_range(0.0, 1.5 if r.recruited else 2.6)
				if not is_nan(Pathing.walk(r.pos, q, R + 0.04, false)): spot = q; break
			r.task = {"kind": "loiter", "pos": spot, "t": now() + rng.randf_range(20.0, 90.0), "sit": rng.randf() < 0.4 and _room_to_sit(spot, 0.0)}
		_set_goal(r, {"pos": r.task.pos, "want": 1.3, "arrive": 0.45, "clip": &"sit" if r.task.sit else &"idle", "doing": "Waiting" if r.recruited else "Holed up"})

func _run_from(r: Person, z) -> Dictionary:
	var away := atan2(r.pos.x - z.pos.x, r.pos.z - z.pos.z)
	for k in [0.0, 0.5, -0.5, 1.0, -1.0, 1.6, -1.6]:
		var q := r.pos + Vector3(sin(away + k), 0, cos(away + k)) * 8.0
		if not is_nan(Pathing.walk(r.pos, q, 0.33, false)): return {"pos": q, "want": 5.0, "arrive": 0.6, "doing": "Running away"}
	return {"pos": r.pos, "want": 0.0, "arrive": 1.0, "clip": &"cower", "doing": "Hiding"}

## is there space on the ground for someone sitting or lying here?
func _room_to_sit(at: Vector3, yaw: float) -> bool:
	return not is_nan(Pathing.walk(at, at + Vector3(sin(yaw), 0, cos(yaw)) * 0.7, 0.25, false))

func _set_goal(r: Person, g: Dictionary) -> void:
	r.doing = String(g.get("doing", "Wandering about"))
	r.goal = g
	if r.stage == "in" and not is_same(g.get("slot"), r.slot) and _lane_free(r, r.slot): r.stage = "leave"; r.slot_i = r.slot.pts.size() - 1

# ------------------------------------------------------------------ doors, benches, the ladder
func _slot_ok(s) -> bool:
	return s is Dictionary and s.has("b") and not s.b.destroyed

## the lumber yard has one narrow way in for both its benches: one at a time
func _lane_free(r: Person, s: Dictionary) -> bool:
	if s.b.type != "lumber_yard": return true
	for o in list:
		if o != r and o.slot != null and (o.stage == "enter" or o.stage == "leave") and is_same(o.slot.b, s.b): return false
	return true

func _free_slot(r: Person) -> void:
	if r.slot != null and int(r.slot.by) == r.id: r.slot.by = 0
	if r.slot != null and r.hidden and r.slot.has("b"): r.slot.b.inside = maxi(0, int(r.slot.b.inside) - 1)
	r.slot = null; r.stage = ""; r.climb = 0.0

## out of whatever they were using, this instant (killed, the building gone)
func _leave_slot_now(r: Person) -> void:
	if r.slot == null: return
	if r.hidden: _step_out_now(r)
	elif r.climb > 0.0:
		var pt: Vector3 = r.slot.pts[r.slot.pts.size() - 1]
		r.pos = Vector3(pt.x, WorldData.ground_y(pt.x, pt.z, pt.y + 0.6), pt.z)
	_free_slot(r)
	r.path = PackedVector3Array(); r.path_t = 0.0

func building_gone(b: Dictionary) -> void:
	for r in list:
		if r.slot != null and is_same(r.slot.b, b):
			var was_in = r.hidden
			_leave_slot_now(r)
			if was_in and not r.dead:
				r.hp = maxf(5.0, r.hp - 20.0)
				P.think(r.p, now(), "collapse", "The roof came down on them", -8, 24)
			_unpile(r)

## several people in one doorway (a house came down round them): spread them over free ground, each spot reachable
func _unpile(r: Person) -> void:
	for ring in 8:
		for k in 10:
			var q := r.pos + Vector3(cos(k * 0.628), 0, sin(k * 0.628)) * ring * 0.45
			if is_nan(Pathing.walk(r.pos, q, R + 0.02, false)) or not _spot_free(q, r, 0.62): continue
			r.pos = Vector3(q.x, WorldData.ground_y(q.x, q.z, r.pos.y + 0.6), q.z)
			return

func _spot_free(q: Vector3, me, gap := 0.7) -> bool:
	if _flat(game.player.pos, q) < gap and absf(game.player.pos.y - q.y) < 1.6: return false
	for o in list:
		if o == me or o.hidden or o.away > 0.0: continue
		if _flat(_nearest_of(o, q), q) < gap and absf(o.pos.y - q.y) < 1.6: return false
	for i in range(-1, 2):
		for j in range(-1, 2):
			for z in game.zombies._grid.get((int(floor(q.x)) + 1000 + i) * 4096 + int(floor(q.z)) + 1000 + j, []):
				if not z.gone and z.state != &"dead" and _flat(z.pos, q) < gap: return false
	return true

func _use_slot(r: Person, dt: float) -> void:
	var s: Dictionary = r.slot
	if s == null or not _slot_ok(s):
		_leave_slot_now(r); return
	var last: int = s.pts.size() - 1
	var wanted: bool = is_same(r.goal.get("slot"), s)
	match r.stage:
		"enter":
			if not wanted:
				r.stage = "leave"; r.slot_i = maxi(0, r.slot_i - 1); return
			if r.slot_i <= last:
				var pt: Vector3 = s.pts[r.slot_i]
				var end := r.slot_i == last
				if end and s.kind == "door" and _flat(r.pos, pt) < 0.12 or _flat(r.pos, pt) < (0.05 if end else 0.16):
					r.slot_i += 1; r.best_d = INF; r.best_t = 0.0; r.stuck = 0
				else:
					var walk := minf(float(r.goal.want), 1.5 if r.mode != "flee" else 4.0)
					if end: walk = minf(walk, 0.35 + _flat(r.pos, pt) * 2.2)
					_walk_line(r, pt, walk, dt, true)
					if _no_progress(r, pt, dt, 2.5):
						r.stuck += 1; _shoo(r, pt)
						if r.stuck > 2: r.stage = "leave"; r.slot_i = maxi(0, r.slot_i - 1); r.no_way = 6.0; r.stuck = 0; _note(r, "slot")
				_show(r, &"carry" if r.goal.get("carry", false) else &"idle", 0)
				return
			# there
			if s.kind == "door":
				if absf(angle_difference(r.yaw, s.yaw)) > 0.5 and r.climb < 0.4:
					r.yaw = rotate_toward(r.yaw, s.yaw, dt * 8.0); r.climb += dt; _halt(r, dt); _show(r, &"idle")
					return
				r.hidden = true; r.stage = "in"; r.climb = 0.0; r.speed = 0.0; s.by = 0; r.chat = {}
				s.b.inside = int(s.b.inside) + 1
				if r.pos.distance_squared_to(game.player.pos) < 900.0: Sfx.play("door_close", {"pos": r.pos + Vector3(0, 1.2, 0), "volume": 0.5})
				return
			if s.kind == "perch":
				var base: float = WorldData.ground_y(s.pts[last].x, s.pts[last].z, s.pts[last].y + 0.6)
				var span: float = float(s.top) - base
				r.yaw = rotate_toward(r.yaw, s.yaw, dt * 6.0)
				r.climb += dt * 1.3
				var in_t := clampf((r.climb - span) / 1.2, 0.0, 1.0)
				var mid := Vector3(float(s.b.cx), float(s.top), float(s.b.cz))
				var foot: Vector3 = s.pts[last]
				r.pos = Vector3(lerpf(foot.x, mid.x, in_t), base + minf(r.climb, span), lerpf(foot.z, mid.z, in_t))
				r.speed = 0.0
				_pose(r, &"walk", 0, 1.2)
				if in_t >= 1.0: r.stage = "in"
				return
			r.stage = "in"
		"in":
			r.speed = 0.0; r.arrived = true
			if r.hidden: return
			r.fixed = true
			_hold_player(r)
			var g := r.goal
			var yw: float = s.yaw
			if s.kind == "perch": yw = float(g.get("face", s.yaw)) + sin(now() * 0.05 + r.id) * 0.9
			r.yaw = rotate_toward(r.yaw, yw, dt * (1.5 if s.kind == "perch" else 5.0))
			var clip: StringName = g.get("clip", &"idle")
			r.look = 0.0
			_show(r, clip, int(g.get("tool", 0)))
			if clip == &"swing": _work_noise(r, dt, int(g.get("tool", 0)))
			if not wanted and _lane_free(r, s): r.stage = "leave"; r.slot_i = last
		"leave":
			if r.hidden:
				# not out into someone's face: wait until the step is clear and nobody is on it
				var pt: Vector3 = s.pts[last]
				if (int(s.by) != 0 and int(s.by) != r.id) or not _spot_free(pt, r, 0.72):
					if wanted: r.stage = "in"
					return
				s.by = r.id; r.hidden = false; s.b.inside = maxi(0, int(s.b.inside) - 1)
				r.pos = Vector3(pt.x, WorldData.ground_y(pt.x, pt.z, pt.y + 0.7), pt.z)
				r.pos.y = maxf(r.pos.y, _low_top(r.pos))
				r.yaw = wrapf(float(s.yaw) + PI, -PI, PI); r.near_v = -1; r.mates_t = 0.0; r.slot_i = last - 1; r.stuck = 0; r.best_d = INF
				if r.pos.distance_squared_to(game.player.pos) < 900.0: Sfx.play("door_open", {"pos": r.pos + Vector3(0, 1.2, 0), "volume": 0.5})
				_show(r, &"idle")
				return
			if s.kind == "perch" and r.climb > 0.0:
				var base: float = WorldData.ground_y(s.pts[last].x, s.pts[last].z, s.pts[last].y + 0.6)
				var span: float = float(s.top) - base
				r.climb = minf(r.climb, span + 1.2) - dt * 1.5
				if r.climb <= 0.0 and not _spot_free(s.pts[last], r, 0.6): r.climb = 0.05      # someone at the foot of the ladder
				var in_t := clampf((r.climb - span) / 1.2, 0.0, 1.0)
				var mid := Vector3(float(s.b.cx), float(s.top), float(s.b.cz)); var foot: Vector3 = s.pts[last]
				r.pos = Vector3(lerpf(foot.x, mid.x, in_t), base + clampf(r.climb, 0.0, span), lerpf(foot.z, mid.z, in_t))
				r.yaw = rotate_toward(r.yaw, s.yaw, dt * 6.0)
				r.speed = 0.0; r.near_v = -1; r.slot_i = last - 1
				_pose(r, &"walk", 0, 1.2)
				return
			if wanted and s.kind != "perch" and r.slot_i >= 0:
				r.stage = "enter"; r.slot_i = clampi(r.slot_i + 1, 1, last); r.stuck = 0; r.best_d = INF      # changed their mind: back in
				return
			if r.slot_i < 0:
				_free_slot(r); r.path_t = 0.0; r.best_d = INF
				return
			var pt: Vector3 = s.pts[mini(r.slot_i, last)]
			if _flat(r.pos, pt) < 0.22: r.slot_i -= 1; r.best_d = INF; r.stuck = 0
			else:
				_walk_line(r, pt, 1.7 if r.mode == "routine" else 3.6, dt, true)
				if _no_progress(r, pt, dt, 3.0):
					# someone is standing in the way out: that is as far as the lane goes
					r.stuck += 1; _note(r, "leaving"); _shoo(r, pt)
					if r.stuck > 2: _free_slot(r); r.path_t = 0.0; r.stuck = 0; r.best_d = INF
			_show(r, &"idle")

## the top of a low box (a porch, a deck) under this spot
static func _low_top(p: Vector3) -> float:
	var y := -INF
	for o in WorldData.query(p.x - 0.05, p.z - 0.05, p.x + 0.05, p.z + 0.05):
		if o is WorldData.Box and o.tag != "foundation" and o.max.y - p.y < 0.75: y = maxf(y, o.max.y)
	return y

# ------------------------------------------------------------------ getting from here to there
static func _flat(a: Vector3, b: Vector3) -> float:
	return sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z))

func _note(r: Person, why: String) -> void:
	if not trace: return
	var about: Array = []
	for o in r.mates:
		if _flat(o.pos, r.pos) < 1.2: about.append("%s %.2f %s%s" % [o.p.first, _flat(o.pos, r.pos), o.clip, " " + o.stage])
	for o in r.near:
		if o is WorldData.Box and r.pos.x > o.min.x - 0.6 and r.pos.x < o.max.x + 0.6 and r.pos.z > o.min.z - 0.6 and r.pos.z < o.max.z + 0.6: about.append("%s %s..%s" % [o.tag, o.min, o.max])
		elif o is WorldData.Circle and _flat(Vector3(o.x, 0, o.z), r.pos) < 0.8 + o.r: about.append(o.kind)
	stuck_log.append("%s#%d %s h%.2f at %s doing '%s' goal %s way %s [%s] mode %s near %s" % [r.p.first, r.id, why, game.hours(), r.pos, r.doing, r.goal.get("pos", r.goal.slot.pts[0] if r.goal.has("slot") else null), r.path_i, r.path, r.mode, about])

## has it got nearer to `to` lately? true when it has not for `secs`
func _no_progress(r: Person, to: Vector3, dt: float, secs: float) -> bool:
	var d := _flat(r.pos, to)
	if d < r.best_d - 0.12: r.best_d = d; r.best_t = 0.0
	else: r.best_t += dt
	if r.best_t > secs:
		r.best_t = 0.0; r.best_d = INF
		return true
	return false

## walk towards `to` by the best way there is; true once within `arrive`
func _travel(r: Person, to: Vector3, want: float, arrive: float, dt: float) -> bool:
	if _flat(r.pos, to) <= arrive and absf(to.y - r.pos.y) < 2.2:
		_halt(r, dt)
		return true
	# somebody is standing on the very spot: next to them will do
	if arrive < 1.0 and _flat(r.pos, to) < 1.35 and not r.goal.has("slot") and r.speed < 0.35 and r.best_t > 0.5:
		var taken := _flat(game.player.pos, to) < 0.75
		for o in r.mates:
			if not taken and not o.hidden and _flat(o.pos, to) < 0.65: taken = true
		if taken:
			_halt(r, dt)
			return true
	# a step aside, to let a knot of people untie
	if r.side_t > 0.0 and r.side != Vector3.INF:
		r.side_t -= dt
		if _flat(r.pos, r.side) < 0.15 or r.side_t <= 0.0: r.side = Vector3.INF; r.path_t = 0.0
		else:
			_walk_line(r, r.side, minf(want, 1.6), dt, true)
			return false
	r.path_t -= dt
	var moved := _flat(to, r.path_to) if r.path_to != Vector3.INF else INF
	var stale := r.path_t <= 0.0 and (moved > 1.2 or (moved > 0.3 and _flat(r.pos, to) < 3.0))
	if (r.path.is_empty() or r.path_i >= r.path.size() or stale or r.path_t < -9.0) and r.no_way <= 0.0:
		if _paths > 0:
			_paths -= 1
			r.path = ways.find(r.pos, to); r.path_i = 0; r.path_to = to; r.path_t = 0.5
			r.best_d = INF; r.best_t = 0.0
			if r.path.is_empty() and ways.ready:
				r.no_way = 4.0; r.stuck += 1; _note(r, "no way")
				if goals != null: goals.unreachable(r)
	if r.path.is_empty() or r.path_i >= r.path.size():
		_halt(r, dt)
		return false
	var wp := r.path[r.path_i]
	var last := r.path_i == r.path.size() - 1
	if _flat(r.pos, wp) < (0.12 if last else 0.22):
		r.path_i += 1; r.best_d = INF; r.best_t = 0.0
		if not last: wp = r.path[r.path_i]
		else:
			r.stuck = 0
			_halt(r, dt)
			if _flat(r.pos, to) <= arrive + 0.8: return true
			r.no_way = 1.5
			return false
	var v := want
	if last and arrive < 0.7: v = minf(want, 0.4 + _flat(r.pos, wp) * 2.0)
	_walk_line(r, wp, v, dt, true)
	if r.wait_t > 0.0: r.best_t = 0.0
	elif _no_progress(r, wp, dt, 1.3): _unstick(r, wp)
	return false

## people standing about in someone's way finish their chat and make room
func _shoo(r: Person, wp: Vector3) -> void:
	var dir := Vector3(wp.x - r.pos.x, 0, wp.z - r.pos.z).normalized()
	for o in r.mates:
		if o.hidden or o.dead or o.fixed or o.stage != "" or o.side != Vector3.INF or _flat(o.pos, r.pos) > 1.3 or (o.pos - r.pos).dot(dir) < 0.0: continue
		if not o.chat.is_empty(): o.chat = {}; o.chat_cd = 15.0
		var left := 1.0 if dir.x * (o.pos.z - r.pos.z) - dir.z * (o.pos.x - r.pos.x) > 0.0 else -1.0
		for k in [left, -left]:
			var q: Vector3 = o.pos + Vector3(-dir.z, 0, dir.x) * k * 1.0 + dir * 0.3
			if not is_nan(Pathing.walk(o.pos, q, R + 0.02, false)) and _spot_free(q, o, 0.62):
				o.side = q; o.side_t = 2.0
				break

func _unstick(r: Person, wp: Vector3) -> void:
	r.stuck += 1
	_shoo(r, wp)
	_note(r, "stuck %d" % r.stuck)
	if r.stuck % 3 != 0:
		# somebody or something is in the way: give ground, then look for the way again
		var base := atan2(wp.x - r.pos.x, wp.z - r.pos.z)
		for k in 8:
			var a := base + (1.2 + rng.randf_range(0.0, 1.9)) * (1.0 if (k + r.id) % 2 == 0 else -1.0)
			var q := r.pos + Vector3(sin(a), 0, cos(a)) * rng.randf_range(0.5, 1.3)
			if not is_nan(Pathing.walk(r.pos, q, R + 0.02, false)) and _spot_free(q, r, 0.62):
				r.side = q; r.side_t = 1.3
				break
		r.path = PackedVector3Array(); r.path_t = 0.0
	else:
		var mid := r.pos + (wp - r.pos).normalized() * 0.7
		ways.shun(mid, 12.0)
		r.path = PackedVector3Array(); r.path_t = 0.0
	if r.stuck >= 7:
		r.stuck = 0; r.no_way = 5.0
		if goals != null: goals.unreachable(r)

## one stretch in a straight line at `want` m/s: turn, open what is shut, step round people, never into anything
func _walk_line(r: Person, to: Vector3, want: float, dt: float, face_way: bool) -> void:
	r.mates_t -= dt
	if r.mates_t <= 0.0: _look_about(r)
	var dx := to.x - r.pos.x; var dz := to.z - r.pos.z
	var l := sqrt(dx * dx + dz * dz)
	if l < 0.001:
		_halt(r, dt); return
	dx /= l; dz /= l
	if r.wait_t > 0.0:
		r.wait_t -= dt; r.speed = move_toward(r.speed, 0.0, dt * 9.0)
		_part(r); _feet(r, dt)
		return
	_refresh_near(r)
	var door = _door_ahead(r, dx, dz, l)
	if door != null:
		if Pathing.usable(door):
			_open(door, r); r.wait_t = 0.42
		else: r.best_t += 1.0
		return
	# keep right of whoever comes the other way; slow down behind whoever is just ahead
	var sx := 0.0; var sz := 0.0; var k := 1.0
	for o in r.mates:
		if o.hidden: continue
		var q = _nearest_of(o, r.pos) if o.lying else o.pos
		var ox = q.x - r.pos.x; var oz = q.z - r.pos.z
		var od := sqrt(ox * ox + oz * oz)
		if od > 1.5 or od < 0.001 or od > l + 0.5: continue
		var fwd = (ox * dx + oz * dz) / od
		if fwd < 0.35: continue
		var f = (1.5 - od) * 1.1 * fwd
		# who comes towards you is passed on your right; who stands still, on the side with more room
		var cross = dx * oz - dz * ox             # > 0: they are on the right-hand side
		var turn_to := 1.0
		if cross > (0.0 if o.fixed or o.speed < 0.2 else 0.45 * od): turn_to = -1.0
		sx += -dz * turn_to * f; sz += dx * turn_to * f
		if od < 0.75 and fwd > 0.8: k = minf(k, 0.55)
	var pp: Vector3 = game.player.pos
	var px := pp.x - r.pos.x; var pz := pp.z - r.pos.z; var pd := sqrt(px * px + pz * pz)
	if pd < 1.5 and pd > 0.001 and pd < l + 0.6 and absf(pp.y - r.pos.y) < 1.5:
		var fw := (px * dx + pz * dz) / pd
		if fw > 0.3:
			var side := -1.0 if dx * pz - dz * px > 0.0 else 1.0
			sx += -dz * side * (1.5 - pd) * 1.3 * fw; sz += dx * side * (1.5 - pd) * 1.3 * fw
	var hx := dx + clampf(sx, -1.1, 1.1); var hz := dz + clampf(sz, -1.1, 1.1)
	var hl := sqrt(hx * hx + hz * hz)
	if hl < 0.05: hx = dx; hz = dz; hl = 1.0
	hx /= hl; hz /= hl
	var way := atan2(hx, hz)
	if face_way:
		var turn := angle_difference(r.yaw, way)
		r.yaw = rotate_toward(r.yaw, way, dt * (9.0 if absf(turn) > 1.0 else 6.5))
		k *= maxf(0.12, cos(minf(absf(turn), 1.5)))
	r.speed += (want * k - r.speed) * minf(1.0, dt * 7.0)
	var go := minf(r.speed * dt, l)
	_advance(r, hx * go, hz * go)
	_feet(r, dt)

## the people and the dead near enough to matter, looked up a few times a second
func _look_about(r: Person) -> void:
	r.mates_t = 0.16 + (r.id % 5) * 0.01
	r.mates.clear(); r.dead_near.clear()
	for o in list:
		if o == r or o.hidden or o.away > 0.0: continue
		var dx: float = o.pos.x - r.pos.x; var dz: float = o.pos.z - r.pos.z
		if dx * dx + dz * dz < 12.0 and absf(o.pos.y - r.pos.y) < 1.8: r.mates.append(o)
	var cx := int(floor(r.pos.x)) + 1000; var cz := int(floor(r.pos.z)) + 1000
	var grid: Dictionary = game.zombies._grid
	if grid.is_empty(): return
	for i in range(-2, 3):
		for j in range(-2, 3):
			var c = grid.get((cx + i) * 4096 + cz + j)
			if c != null:
				for z in c:
					if z.state != &"dead" and not z.gone and not z.lying: r.dead_near.append(z)

func _refresh_near(r: Person) -> void:
	if r.near_v == WorldData.version and absf(r.pos.x - r.near_at.x) < 0.7 and absf(r.pos.z - r.near_at.z) < 0.7: return
	r.near_v = WorldData.version; r.near_at = r.pos
	r.near = WorldData.query(r.pos.x - 1.9, r.pos.z - 1.9, r.pos.x + 1.9, r.pos.z + 1.9)

## a shut door on the stretch just ahead
func _door_ahead(r: Person, dx: float, dz: float, l: float):
	var far := minf(1.15, l + 0.35)
	for o in r.near:
		if o is WorldData.Box and (o.tag == "door" or o.tag == "pdoor") and o.solid and o.ref is Dictionary:
			if o.min.y > r.pos.y + 1.6 or o.max.y < r.pos.y + 0.3: continue
			for k in 4:
				var t := far * (k + 1) * 0.25
				var x := r.pos.x + dx * t; var z := r.pos.z + dz * t
				if x > o.min.x - 0.26 and x < o.max.x + 0.26 and z > o.min.z - 0.26 and z < o.max.z + 0.26: return o.ref
	return null

func _open(d: Dictionary, r: Person) -> void:
	if d.get("open", false): return
	if d.has("door_box"): game.modules.sys_build.set_door(d, true)
	else:
		game.world.set_door(d, true)
		if not game.moving_doors.has(d): game.moving_doors.append(d)
	var c: Vector3 = _door_mid(d)
	if c.distance_squared_to(game.player.pos) < 1600.0: Sfx.play("door_open", {"pos": c, "volume": 0.6})
	for h in _held:
		if is_same(h[0], d): h[1] = r; h[2] = 0.0; return
	_held.append([d, r, 0.0])

static func _door_mid(d: Dictionary) -> Vector3:
	var b = d.get("door_box", d.get("box"))
	return (b.min + b.max) * 0.5

## people shut the doors they opened, once everyone is clear of the leaf
func _mind_doors(dt: float) -> void:
	for i in range(_held.size() - 1, -1, -1):
		var h: Array = _held[i]
		var d: Dictionary = h[0]
		h[2] = float(h[2]) + dt
		if not d.get("open", false) or d.get("destroyed", false) or float(d.get("hp", 1.0)) <= 0.0:
			_held.remove_at(i); continue
		if h[2] < 1.2: continue
		var c := _door_mid(d)
		var clear := _flat(game.player.pos, c) > 1.5
		if clear:
			for o in list:
				if o.hidden or o.away > 0.0: continue
				var od := _flat(o.pos, c)
				if od < 1.35 or (od < 3.0 and o.speed > 0.3 and _headed_through(o, c)): clear = false; break
		if clear:
			for z in game.zombies._active:
				if z.state != &"dead" and _flat(z.pos, c) < 1.4: clear = false; break
		if not clear: continue
		_held.remove_at(i)
		if d.has("door_box"): game.modules.sys_build.set_door(d, false)
		else:
			game.world.set_door(d, false)
			if not game.moving_doors.has(d): game.moving_doors.append(d)
		if c.distance_squared_to(game.player.pos) < 1600.0: Sfx.play("door_close", {"pos": c, "volume": 0.5})

func _headed_through(o: Person, c: Vector3) -> bool:
	for k in range(o.path_i, mini(o.path.size(), o.path_i + 2)):
		if _flat(o.path[k], c) < 1.0: return true
	return false

# ------------------------------------------------------------------ solid
## the part of a person nearest to q: someone lying down is as long as they are tall
static func _nearest_of(o: Person, q: Vector3) -> Vector3:
	if not o.lying: return o.pos
	var ax := sin(o.yaw); var az := cos(o.yaw)
	var t := clampf((q.x - o.pos.x) * ax + (q.z - o.pos.z) * az, -0.6, 0.6)
	return Vector3(o.pos.x + ax * t, o.pos.y, o.pos.z + az * t)

var _cx := 0.0
var _cz := 0.0
var _low := -INF
## push (x, z) out of everything solid; false if a body does not fit there. _low = top of what it stands on
func _collide(r: Person, x: float, z: float) -> bool:
	var i := WorldData.nav_index(x, z)
	_low = -INF
	if i < 0: return false
	if WorldData.solid_map[i] & 1 == 0:
		_cx = x; _cz = z
		return true
	_refresh_near(r)
	var y := r.pos.y
	for it in 5:
		var moved := false
		for o in r.near:
			if o is WorldData.Box:
				if not o.solid or y + H <= o.min.y: continue
				var up: float = o.max.y - y
				if up <= (0.56 if o.tag == "foundation" else STEP):
					if it == 0 and up > -0.6 and o.tag != "foundation" and o.max.y > _low and x > o.min.x and x < o.max.x and z > o.min.z and z < o.max.z: _low = o.max.y
					continue
				var qx := clampf(x, o.min.x, o.max.x); var qz := clampf(z, o.min.z, o.max.z)
				var dx := x - qx; var dz := z - qz
				var d2 := dx * dx + dz * dz
				if d2 >= R * R: continue
				if d2 < 1e-8: return false                  # its middle is inside: not a step to take at all
				var d := sqrt(d2)
				x += dx / d * (R - d + 0.001); z += dz / d * (R - d + 0.001); moved = true
			else:
				if y > o.y1 or y + H < o.y0: continue
				var ex: float = x - o.x; var ez: float = z - o.z
				var rr: float = R + o.r; var e2 := ex * ex + ez * ez
				if e2 >= rr * rr: continue
				if e2 < 1e-8: return false
				var e := sqrt(e2)
				x += ex / e * (rr - e + 0.001); z += ez / e * (rr - e + 0.001); moved = true
		if not moved:
			_cx = x; _cz = z
			if it > 0:
				# pushed: what is underfoot may have changed
				for o in r.near:
					if o is WorldData.Box and o.solid and o.tag != "foundation" and o.max.y - y <= STEP and o.max.y - y > -0.6 and o.max.y > _low and x > o.min.x and x < o.max.x and z > o.min.z and z < o.max.z: _low = o.max.y
			return true
	return false

func _floor(x: float, z: float, y: float) -> float:
	return maxf(WorldData.ground_y(x, z, y), _low)

## move by (dx, dz) in short steps, each of which must end somewhere a body can be
func _advance(r: Person, dx: float, dz: float) -> void:
	var l := sqrt(dx * dx + dz * dz)
	if l < 1e-5:
		_part(r); return
	var n := maxi(1, int(ceil(l / 0.14)))
	for _k in n:
		var ox := r.pos.x; var oz := r.pos.z
		if not _try(r, ox + dx / n, oz + dz / n):
			# along one axis or the other, if the slant will not go
			if not (absf(dx) > 0.2 * l and _try(r, ox + dx / n, oz)) and not (absf(dz) > 0.2 * l and _try(r, ox, oz + dz / n)):
				r.speed *= 0.7
				break

func _try(r: Person, x: float, z: float) -> bool:
	if not _collide(r, x, z): return false
	x = _cx; z = _cz
	# round the people, the player and the dead
	var pushed := false
	for _it in 2:
		var any := false
		for o in r.mates:
			if o.hidden or o.dead and o.body_t <= 0.0: continue
			var q: Vector3 = _nearest_of(o, Vector3(x, 0, z)) if o.lying else o.pos
			var ex := x - q.x; var ez := z - q.z; var e2 := ex * ex + ez * ez
			if e2 < GAP * GAP and e2 > 1e-8 and absf(o.pos.y - r.pos.y) < 1.5:
				var e := sqrt(e2); x += ex / e * (GAP + 0.005 - e); z += ez / e * (GAP + 0.005 - e); any = true
		for q in r.dead_near:
			if q.gone or q.state == &"dead" or q.lying: continue
			var ex: float = x - q.pos.x; var ez: float = z - q.pos.z; var e2 := ex * ex + ez * ez
			if e2 < GAP_ZOMBIE * GAP_ZOMBIE and e2 > 1e-8 and absf(q.pos.y - r.pos.y) < 1.5:
				var e := sqrt(e2); x += ex / e * (GAP_ZOMBIE + 0.005 - e); z += ez / e * (GAP_ZOMBIE + 0.005 - e); any = true
		var pp: Vector3 = game.player.pos
		var px := x - pp.x; var pz := z - pp.z; var p2 := px * px + pz * pz
		if p2 < GAP_PLAYER * GAP_PLAYER and p2 > 1e-8 and absf(pp.y - r.pos.y) < 1.6:
			var pd := sqrt(p2); x += px / pd * (GAP_PLAYER + 0.005 - pd); z += pz / pd * (GAP_PLAYER + 0.005 - pd); any = true
		if not any: break
		pushed = true
		if not _collide(r, x, z): return false
		x = _cx; z = _cz
	if pushed:
		# shoved, but never thrown: the rest of the way comes with the next steps
		var mx := x - r.pos.x; var mz := z - r.pos.z; var ml := sqrt(mx * mx + mz * mz)
		if ml > 0.16:
			if not _collide(r, r.pos.x + mx * 0.16 / ml, r.pos.z + mz * 0.16 / ml): return false
			x = _cx; z = _cz
		if not _clear_of(r, x, z): return false
	# all the shoves of one step together: still a stagger, not a jump
	var tx := x - r.from.x; var tz := z - r.from.z; var tl := sqrt(tx * tx + tz * tz)
	if tl > r.lim:
		if not _collide(r, r.from.x + tx * r.lim / tl, r.from.z + tz * r.lim / tl): return false
		x = _cx; z = _cz
		if not _clear_of(r, x, z) or Vector2(x - r.from.x, z - r.from.z).length() > r.lim + 0.02: return false
	var g := _floor(x, z, r.pos.y)
	if g - r.pos.y > 0.56 or r.pos.y - g > 1.3 or WorldData.water_depth(x, z) > 0.5: return false
	r.pos.x = x; r.pos.z = z
	return true

## no closer to anybody than allowed — or, if it was too close already, no closer than it was
func _clear_of(r: Person, x: float, z: float) -> bool:
	var here := Vector3(x, r.pos.y, z)
	for o in r.mates:
		if o.hidden: continue
		var q := _nearest_of(o, here)
		var d := _flat(q, here)
		if d < GAP - 0.02 and absf(o.pos.y - r.pos.y) < 1.5 and d < _flat(_nearest_of(o, r.pos), r.pos) - 0.0005: return false
	for q in r.dead_near:
		if q.gone or q.state == &"dead" or q.lying: continue
		var d := _flat(q.pos, here)
		if d < GAP_ZOMBIE - 0.03 and d < _flat(q.pos, r.pos) - 0.0005 and absf(q.pos.y - r.pos.y) < 1.5: return false
	var pd := _flat(game.player.pos, here)
	return pd >= GAP_PLAYER - 0.02 or pd >= _flat(game.player.pos, r.pos) - 0.0005 or absf(game.player.pos.y - r.pos.y) > 1.6

## standing where others want to be: give way as far as the walls allow
func _part(r: Person) -> void:
	var x := r.pos.x; var z := r.pos.z; var any := false
	for o in r.mates:
		if o.hidden or absf(o.pos.y - r.pos.y) > 1.5: continue
		var q: Vector3 = _nearest_of(o, r.pos) if o.lying else o.pos
		var ex := x - q.x; var ez := z - q.z; var e2 := ex * ex + ez * ez
		if e2 < GAP * GAP and e2 > 1e-8:
			var e := sqrt(e2); var share := 1.0 if o.fixed else 0.6
			x += ex / e * (GAP + 0.005 - e) * share; z += ez / e * (GAP + 0.005 - e) * share; any = true
	for q in r.dead_near:
		if q.gone or q.state == &"dead" or q.lying or absf(q.pos.y - r.pos.y) > 1.5: continue
		var ex: float = x - q.pos.x; var ez: float = z - q.pos.z; var e2 := ex * ex + ez * ez
		if e2 < GAP_ZOMBIE * GAP_ZOMBIE and e2 > 1e-8:
			var e := sqrt(e2); x += ex / e * (GAP_ZOMBIE + 0.005 - e); z += ez / e * (GAP_ZOMBIE + 0.005 - e); any = true
	var pp: Vector3 = game.player.pos
	if absf(pp.y - r.pos.y) < 1.6:
		var px := x - pp.x; var pz := z - pp.z; var p2 := px * px + pz * pz
		if p2 < GAP_PLAYER * GAP_PLAYER:
			var pd := sqrt(p2)
			if pd < 1e-4: px = sin(r.yaw); pz = cos(r.yaw); pd = 1.0; x = pp.x; z = pp.z
			x += px / pd * (GAP_PLAYER + 0.005 - pd); z += pz / pd * (GAP_PLAYER + 0.005 - pd); any = true
	if any:
		# firmly, but not in a jump
		var mx := x - r.pos.x; var mz := z - r.pos.z; var ml := sqrt(mx * mx + mz * mz)
		if ml > 0.1: mx *= 0.1 / ml; mz *= 0.1 / ml
		_try(r, r.pos.x + mx, r.pos.z + mz)
	_hold_player(r)

## whatever a person cannot give, the player does not get: they are solid
func _hold_player(r: Person) -> void:
	var pl = game.player
	if absf(pl.pos.y - r.pos.y) > 1.5: return
	var q := _nearest_of(r, pl.pos) if r.lying else r.pos
	var dx: float = pl.pos.x - q.x; var dz: float = pl.pos.z - q.z
	var d2 := dx * dx + dz * dz
	var gap := GAP_PLAYER - 0.02 if not r.lying else 0.45
	if d2 >= gap * gap: return
	var d := sqrt(d2)
	if d < 1e-4: dx = sin(r.yaw); dz = cos(r.yaw); d = 1.0
	var at: Vector3 = pl.pos + Vector3(dx / d, 0, dz / d) * (gap - d)
	var rs: Dictionary = WorldData.resolve(at, 0.32, 1.7, STEP)
	if not rs.jam and not WorldData.blocked(pl.pos + Vector3(0, 0.9, 0), rs.pos + Vector3(0, 0.9, 0)):
		pl.pos.x = rs.pos.x; pl.pos.z = rs.pos.z

func _feet(r: Person, dt: float) -> void:
	var i := WorldData.nav_index(r.pos.x, r.pos.z)
	if i < 0: return
	if WorldData.solid_map[i] == 0:
		r.pos.y = move_toward(r.pos.y, WorldData.height_at(r.pos.x, r.pos.z), dt * 7.0)
		return
	_refresh_near(r)
	_low = -INF
	for o in r.near:
		if o is WorldData.Box and o.solid and o.tag != "foundation" and o.max.y - r.pos.y <= STEP and o.max.y - r.pos.y > -1.4 and o.max.y > _low and r.pos.x > o.min.x and r.pos.x < o.max.x and r.pos.z > o.min.z and r.pos.z < o.max.z: _low = o.max.y
	r.pos.y = move_toward(r.pos.y, _floor(r.pos.x, r.pos.z, r.pos.y), dt * 5.0)

# ------------------------------------------------------------------ save
func to_rows() -> Array:
	var rows: Array = []
	for r in list:
		if r.dead: continue
		var at = r.pos
		if r.slot != null and (r.hidden or r.climb > 0.0 or r.stage != ""): at = r.slot.pts[0]
		rows.append({"id": r.id, "role": r.role, "x": at.x, "y": at.y, "z": at.z, "yaw": r.yaw, "hp": r.hp, "recruited": r.recruited, "order": r.order, "ammo": r.ammo, "hungry": r.hungry,
			"thirsty": r.thirsty, "away": r.away, "ax": r.anchor.x, "ay": r.anchor.y, "az": r.anchor.z, "job": r.job, "home": r.home, "work": r.work, "happy": r.happy, "lock": r.job_lock, "p": r.p,
			"infect": r.infect, "antibio": r.antibio, "night": r.night, "trust": r.trust})
	return rows

func load_rows(rows: Array) -> void:
	clear()
	for o in rows:
		var p: Dictionary = o.p
		for k in P.SKILLS:
			if not p.xp.has(k.id): p.xp[k.id] = 0.0
		var r := spawn(Vector3(float(o.x), float(o.y), float(o.z)), bool(o.recruited), p, int(o.id))
		r.pos.y = WorldData.ground_y(r.pos.x, r.pos.z, float(o.y) + 0.3)
		r.yaw = float(o.yaw); r.role = String(o.role); r.hp = float(o.hp); r.order = String(o.order); r.ammo = int(o.ammo); r.hungry = int(o.hungry); r.thirsty = int(o.thirsty)
		r.away = float(o.away); r.anchor = Vector3(float(o.ax), float(o.ay), float(o.az)); r.job = String(o.job); r.home = int(o.home); r.work = int(o.work); r.happy = float(o.happy)
		r.job_lock = bool(o.lock); r.infect = float(o.infect); r.antibio = float(o.antibio); r.night = bool(o.night); r.trust = int(o.get("trust", 0))
		if r.away > 0.0: r.hidden = true
		_unpile(r)
		_place(r)
