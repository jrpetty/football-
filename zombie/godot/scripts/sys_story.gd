extends Node3D
## The long road: from one person in a cabin to a town that can be seen from the other side of the valley. A few plain
## aims, one after another, each done by playing the game however one likes; what has been done already is not asked for
## again. It ends with a fire on a hill, kept burning three nights with every one of the dead in the valley walking
## towards it, and the people who saw it. After that the town goes on.
##
##   text()               the aim now, "title\nwhat it means", for the panel under the map
##   on_air(station)      what the trucks and the ridge say because of it; heard(station) when it was listened to
##   chore(r)             townsfolk carry logs up to the fire
const T := preload("res://scripts/radio_text.gd")
const P := preload("res://scripts/people.gd")
const Goal := preload("res://scripts/town_goals.gd")
const PARTS := [["PART ONE", "Alone"], ["PART TWO", "Company"], ["PART THREE", "Something they can see"], ["REKINDLED", "The valley has a light in it"]]
const STEPS := [
	["night", 0, "Live through the night", "It is dark by about eight. Shut the doors, cover the windows, and keep any light low."],
	["voice", 0, "Find a voice", "Somewhere in these houses is a radio that still works. Turn the dial until somebody answers."],
	["stranger", 1, "Somebody else", "There are others hiding in the valley. Share a bite with one, and they may come with you."],
	["hall", 1, "Raise a hall", "A roof with a table under it, and a bell. Everything else is built round it."],
	["three", 1, "Three at the table", "Beds, something in the store, and a fire. Get three people living here."],
	["ask", 2, "Listen to the trucks", "There is new talk on 103.1. Turn a radio to it, and hear it to the end."],
	["fire", 2, "Something they can see", ""],
	["dawn", 2, "First light", "They saw it. They are walking in on foot. Be there."],
	["after", 3, "", ""],
]
const NIGHTS := 3; const LOGS := 24; const NEED := 240.0; const BURN := 330.0         # a pile burns this long, in minutes; this much of it counts as a night
const WAVES := [[12, 6], [18, 10], [26, 14]]

var game
var step := 0; var since := 0.0; var shown := -1
var site := Vector3.INF; var wood := 0; var nights := 0; var last_night := -9
var left := 0.0; var burnt := 0.0                                         # minutes of fire left, minutes it has burned tonight
var _sent := 0; var _told := {}; var _fire = null; var _logs: Array = []; var _root: Node3D = null; var _block = null; var _pin = null
var _crowd := 0; var _tick := 0.0; var _light: OmniLight3D = null; var _t := 0.0; var _card: Control = null; var _haul_t := 0.0

func mod_started(new_game: bool) -> void:
	if _card == null: _card = Card.new(); game.hud.add_child(_card); _card.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT); _card.mouse_filter = Control.MOUSE_FILTER_IGNORE
	if new_game: _reset()
	_t = 0.0

func _reset() -> void:
	_clear(); step = 0; since = game.game_min; shown = -1; site = Vector3.INF; wood = 0; nights = 0; last_night = -9; left = 0.0; burnt = 0.0; _sent = 0; _told = {}

func mod_save() -> Dictionary:
	return {"step": step, "since": since, "shown": shown, "site": [site.x, site.y, site.z] if site != Vector3.INF else null, "wood": wood, "nights": nights, "last": last_night, "left": left, "burnt": burnt, "sent": _sent, "told": _told.keys()}

func mod_load(d) -> void:
	_reset()
	if not (d is Dictionary):
		# a game from before there was a road: do not start it at the beginning, nor play the title
		shown = 0; return
	step = clampi(int(d.get("step", 0)), 0, STEPS.size() - 1); since = float(d.get("since", 0)); shown = int(d.get("shown", -1)); wood = int(d.get("wood", 0)); nights = int(d.get("nights", 0)); last_night = int(d.get("last", -9))
	burnt = float(d.get("burnt", 0)); _sent = int(d.get("sent", 0))
	for k in d.get("told", []): _told[String(k)] = true
	var a = d.get("site")
	if a is Array: _place(Vector3(a[0], a[1], a[2]))
	left = float(d.get("left", 0)) if site != Vector3.INF else 0.0                # after the place is set out: that puts any fire out
	if left > 0.0: _flames()

func id() -> String: return String(STEPS[step][0])
func _town(): return game.modules.get("sys_town")
func _people() -> int: return _town().people.residents().size() if _town() != null else 0
func _hall(): return _town().hub() if _town() != null else null

# ------------------------------------------------------------------ the road
func _met(k: String) -> bool:
	match k:
		"night": return game.day() >= 2 and game.hours() >= 5.5
		"voice": return game.modules.has("sys_radio") and not game.modules.sys_radio.known.is_empty() or (_hall() != null and _people() >= 2)
		"stranger": return _people() >= 1
		"hall": return _hall() != null
		"three": return _hall() != null and _people() >= 3
		"ask": return _told.has("ask")
		"fire": return nights >= NIGHTS
		"dawn": return _told.has("came")
	return false

func _advance() -> void:
	while step < STEPS.size() - 1 and _met(id()):
		step += 1; since = game.game_min
		if id() == "fire" and site == Vector3.INF: _place(find_site())
		if id() == "after": break
		Sfx.play("objective", {"volume": 0.7})
	var part: int = STEPS[step][1]
	var waking = game.modules.get("sys_start")
	if waking != null and waking.on: return
	if part != shown and (part == 0 or game.objective >= 3):
		shown = part
		if part > 0 or game.game_min < 9.0 * 60.0: _show(String(PARTS[part][0]), String(PARTS[part][1]))

func _show(a: String, b: String, more := "", secs := 6.5) -> void:
	_card.show_it(a, b, more, secs); Sfx.play("objective")

func text() -> String:
	var s: Array = STEPS[step]
	match id():
		"fire":
			var how := ""
			if left > 0.0: how = "Keep them off it. %s" % ("It has burned long enough to count." if burnt >= NEED else "%d minutes more, and it counts." % int(ceil(NEED - burnt)))
			elif last_night == _night(): how = "That was a night. Rest, and fill it again: %d of %d logs." % [wood, LOGS]
			elif wood < LOGS: how = "Pile logs on the hill: %d of %d. The town will help to carry." % [wood, LOGS]
			else: how = "The pile is ready. Light it after dark, and be ready for what comes to look."
			return "%s\n%s" % ["%s · night %d of %d" % [s[2], mini(nights + 1, NIGHTS), NIGHTS], how]
		"after":
			var town = _town(); var m: Dictionary = town.next_level() if town != null else {}
			if m.is_empty(): return ""
			var want := PackedStringArray()
			for r in town.requirements(): if not r[3]: want.append("%s %d of %d" % [String(r[0]).to_lower(), int(r[1]), int(r[2])])
			return "Make it a %s\n%s" % [String(m.name).to_lower(), String(m.desc) if want.is_empty() else ("Still wanted: " + ", ".join(want) + ".")]
	return "%s\n%s" % [s[2], s[3]]

# ------------------------------------------------------------------ the radio
func on_air(station: String) -> Array:
	var k := ""
	if id() == "ask": k = "ask"
	elif id() == "fire" and nights > 0 and left <= 0.0: k = "one" if nights == 1 else "two"
	elif id() == "dawn": k = "three"
	if k == "": return []
	return (T.BRAVO if station == "convoy" else T.RIDGE).get(k, [])

func heard(station: String) -> void:
	if station == "convoy" and id() == "ask" and not _told.has("ask"):
		_told["ask"] = true; game.hud.notify("Three nights running, on high ground, where the quarry road can see it.", "good")

## the trucks were heard by somebody else, if the player has no set
func _hearsay() -> void:
	if id() != "ask" or _told.has("ask") or game.game_min - since < 1300.0 or _people() == 0: return
	var r = _town().people.residents()[0]; _told["ask"] = true
	game.hud.notify("%s heard trucks on the radio. They are looking for a town. They want a fire on high ground, three nights running." % r.p.first, "good")

# ------------------------------------------------------------------ the place
## open, high ground within sight of the hall: the higher the better
func find_site() -> Vector3:
	var W := WorldData; var h = _hall(); var c: Vector3 = Vector3(float(h.cx), 0, float(h.cz)) if h != null else game.player.pos; var best := Vector3.INF; var bs := -INF
	for i in 420:
		var a := i * 2.39996; var r := 24.0 + 34.0 * sqrt(i / 420.0); var x := c.x + cos(a) * r; var z := c.z + sin(a) * r
		if not W.in_bounds(x, z) or W.water_depth(x, z) > 0.0 or W.slope_at(x, z) > 0.28 or game._on_road(Vector3(x, 0, z)): continue
		if not W.query(x - 3.4, z - 3.4, x + 3.4, z + 3.4).is_empty(): continue
		var s: float = W.height_at(x, z) - r * 0.02
		if s > bs: bs = s; best = Vector3(x, W.height_at(x, z), z)
	if best == Vector3.INF:
		for i in 600:
			var a := i * 2.39996; var r := 12.0 + i * 0.12; var x := c.x + cos(a) * r; var z := c.z + sin(a) * r
			if W.in_bounds(x, z) and W.water_depth(x, z) <= 0.0 and W.query(x - 2.2, z - 2.2, x + 2.2, z + 2.2).is_empty(): return Vector3(x, W.height_at(x, z), z)
	return best

func _place(at: Vector3) -> void:
	if at == Vector3.INF: return
	_clear(); site = at; _root = Node3D.new(); add_child(_root); _root.global_position = at
	if game.modules.has("sys_loot"): game.modules.sys_loot.clearing(at.x, at.z, 2.9)
	_block = WorldData.add_circle(at.x, at.z, 0.95, 2.4, null, true); _pin = {"x": at.x, "z": at.z}; UiMap.markers.append(_pin)
	var stone := _part_of("res://assets/models/items/stone.glb")
	if stone != null:
		var k: float = 0.42 / maxf(0.05, stone.mesh.get_aabb().get_longest_axis_size())
		for i in 15:
			var a := TAU * i / 15.0; var m: MeshInstance3D = stone.duplicate(); _root.add_child(m); var s := k * (0.8 + 0.5 * fmod(i * 0.618, 1.0))
			m.position = Vector3(cos(a) * 1.75, 0.0, sin(a) * 1.75); m.position.y = WorldData.height_at(at.x + m.position.x, at.z + m.position.z) - at.y + 0.06; m.rotation = Vector3(i * 1.3, i * 2.1, i * 0.7); m.scale = Vector3(1.0, 1.3, 1.5) * s
		stone.free()
	_restack()

## one part of a model, dressed in its materials, to be copied
static func _part_of(path: String) -> MeshInstance3D:
	if not ResourceLoader.exists(path): return null
	var n: Node = load(path).instantiate(); Mats.apply(n); var out: MeshInstance3D = null; var q: Array = [n]
	while not q.is_empty():
		var x: Node = q.pop_back()
		if x is MeshInstance3D and x.mesh != null: out = x.duplicate(); break
		q.append_array(x.get_children())
	n.free(); return out

var _log: MeshInstance3D = null
func _exit_tree() -> void:
	if _log != null: _log.free(); _log = null
## six rounds of three laid crosswise, and six long ones leaned over them
static func slot(i: int) -> Transform3D:
	if i < 18:
		var tier := i / 3; var k := i % 3; var cross := tier % 2 == 1; var y := 0.13 + tier * 0.215; var wob := sin(i * 7.3) * 0.05; var off := (k - 1) * 0.58 + wob
		var b := Basis(Vector3.UP, (PI / 2 if cross else 0.0) + wob); return Transform3D(b, Vector3(off if cross else 0.03 * sin(i), y, 0.03 * cos(i) if cross else off))
	var a := TAU * (i - 18) / 6.0 + 0.3; var up := Vector3(-cos(a) * 0.40, 0.92, -sin(a) * 0.40).normalized(); var side := up.cross(Vector3.UP).normalized()
	return Transform3D(Basis(up, side.cross(up).normalized() * -1.0, side).orthonormalized(), Vector3(cos(a) * 0.72, 1.22, sin(a) * 0.72))

func _restack() -> void:
	if _root == null: return
	if _log == null: _log = _part_of("res://assets/models/items/log.glb")
	if _log == null: _log = MeshInstance3D.new(); _log.mesh = CylinderMesh.new()
	var box := _log.mesh.get_aabb(); var n := wood if left <= 0.0 else maxi(4, int(ceil(LOGS * left / BURN)))
	while _logs.size() < n:
		var m: MeshInstance3D = _log.duplicate(); _root.add_child(m); var i := _logs.size(); var t := slot(i); var long := 1.95 if i < 18 else 2.7
		m.transform = Transform3D(t.basis * Basis.from_scale(Vector3(long / box.size.x, 0.225 / box.size.y, 0.225 / box.size.z)), t.origin); _logs.append(m)
	while _logs.size() > n: _logs.pop_back().queue_free()

func _clear() -> void:
	_douse()
	if _root != null: _root.queue_free(); _root = null
	_logs.clear()
	if _block != null: WorldData.remove_circle(_block) if WorldData.has_method("remove_circle") else WorldData.remove(_block); _block = null
	if _pin != null: UiMap.markers.erase(_pin); _pin = null

# ------------------------------------------------------------------ the fire
## which night it is: the small hours belong to the evening before
func _night() -> int: return game.day() - (1 if game.hours() < 12.0 else 0)
func dark() -> bool: return game.hours() >= 19.5 or game.hours() < 2.0

func light() -> void:
	if left > 0.0 or wood < LOGS or site == Vector3.INF: return
	wood = 0; left = BURN; burnt = 0.0; _sent = 0; _flames(); Sfx.play("fire_ignite", {"pos": site, "volume": 1.6}); game.make_noise(site, 40.0)
	if _town() != null:
		for r in _town().people.residents(): P.think(r.p, game.game_min, "beacon", "We lit the fire on the hill", 8, 30)
		_town().note("The fire on the hill is lit. Everything in the valley can see it.", "")

func _flames() -> void:
	_restack()
	var th = game.modules.get("sys_throw"); var pts: Array = []
	for i in 46:
		var a := i * 2.39996; var y := 2.1 * fmod(i * 0.618, 1.0); var r := (1.05 - 0.36 * y) * sqrt(fmod(i * 0.317, 1.0)); pts.append(site + Vector3(cos(a) * r, 0.1 + y, sin(a) * r))
	if th != null:
		var s := AudioStreamPlayer3D.new(); s.stream = th._fire_loop(); s.bus = "SFX"; s.unit_size = 11.0; s.max_distance = 90.0; s.pitch_scale = 0.72; th.add_child(s); s.global_position = site + Vector3(0, 1, 0); s.play()
		_fire = {"pos": site, "t": 0.0, "life": 99999.0, "tick": 0.0, "r": 1.7, "cells": [], "node": th.fx.patch(site, 1.7, pts), "sound": s}; th.fires.append(_fire)
	if game.modules.has("sys_remains"): game.modules.sys_remains.char_ground(site, 2.4)
	_light = OmniLight3D.new(); _light.light_color = Color(1.0, 0.56, 0.24); _light.omni_range = 46.0; _light.omni_attenuation = 1.15; _light.light_energy = 0.0; add_child(_light); _light.global_position = site + Vector3(0, 3.4, 0)

func _douse() -> void:
	if _fire != null: _fire.life = _fire.t + 0.6; _fire = null
	if _light != null: _light.queue_free(); _light = null
	left = 0.0

func _burn(dt: float, dt_min: float) -> void:
	_tick -= dt
	if _tick <= 0.0:
		_tick = 0.5; _crowd = 0
		for z in game.zombies.list: if String(z.state) != "dead" and z.pos.distance_squared_to(site) < 20.0: _crowd += 1
		_restack()
	left -= dt_min * (1.0 + 0.55 * _crowd); var was := burnt; burnt += dt_min
	if _light != null: _light.light_energy = lerpf(_light.light_energy, (5.5 + sin(_t * 9.1) * 0.7 + sin(_t * 23.0) * 0.45) * clampf(left / 60.0, 0.25, 1.0), 1.0 - exp(-dt * 7.0))
	var w: Array = WAVES[mini(nights, 2)]; var many := float(Settings.v("zombie_count"))
	if _sent == 0 and burnt > 16.0: _sent = 1; _call(int(round(w[0] * many)), "They have seen it. They are coming from the %s.")
	elif _sent == 1 and burnt > 120.0: _sent = 2; _call(int(round(w[1] * many)), "More of them, from the %s.")
	if was < NEED and burnt >= NEED:
		nights += 1; last_night = _night(); Sfx.play("objective"); game.hud.notify(["That is one night. Somebody will have seen it.", "Two nights. One more.", "Three nights. They must have seen it."][mini(nights, NIGHTS) - 1], "good")
	if left <= 0.0:
		var ok := burnt >= NEED; _douse(); _restack()
		if not ok: game.hud.notify("The fire is out, too soon to count. They trampled it down." if _crowd > 0 else "The fire is out, too soon to count.", "bad")

func _call(n: int, how: String) -> void:
	var a: float = game.rng.randf_range(0.0, TAU); var at := Vector3.INF
	for i in 24:
		var r := 78.0 + i; var q := site + Vector3(cos(a + i * 0.7) * r, 0, sin(a + i * 0.7) * r)
		if WorldData.in_bounds(q.x, q.z) and WorldData.water_depth(q.x, q.z) <= 0.0 and q.distance_to(game.player.pos) > 42.0: at = q; break
	if at == Vector3.INF: return
	game.zombies.spawn_horde(at.x, at.z, n, site, false); var town = _town()
	game.hud.notify(how % (town.compass(at.x - site.x, at.z - site.z) if town != null else "dark"), "bad"); Sfx.play("amb_horde", {"pos": site + (at - site) * 0.4, "volume": 1.2})
	if town != null: get_tree().create_timer(9.0).timeout.connect(func() -> void: if left > 0.0: town.alarm(site))

# ------------------------------------------------------------------ hands on it
func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	if site == Vector3.INF or id() != "fire" or left > 0.0 or eye.distance_to(site) > reach + 2.6: return {}
	var c := Vector2(site.x - eye.x, site.z - eye.z); var f := Vector2(fwd.x, fwd.z).normalized(); var d := c.length()
	if d > reach + 1.0 or c.normalized().dot(f) < 0.8: return {}
	var have: int = game.player.inv.count("log"); var acts: Array = []; var t := minf(maxf(0.3, d - 1.1), wall_t)
	if wood < LOGS: acts.append({"label": "Pile on logs" if have > 1 else "Pile on a log", "sub": "%d of %d, you carry %d" % [wood, LOGS, have], "off": "" if have > 0 else "You have no logs", "act": func() -> void: _pile()})
	else: acts.append({"label": "Light it", "sub": "It draws everything in the valley", "off": _why_not(), "act": func() -> void: game.start_action("Lighting the fire…", 2.2, func() -> void: light(), true)})
	return {"t": t, "key": "beacon", "title": "The fire on the hill", "note": "Night %d of %d" % [mini(nights + 1, NIGHTS), NIGHTS], "actions": acts, "prompt": acts[0].label, "act": func() -> void:
		if String(acts[0].off) != "": game.hud.notify(acts[0].off + ".", "bad")
		else: acts[0].act.call()}

func _why_not() -> String:
	if last_night == _night(): return "Once a night is enough"
	if not dark(): return "Nobody would see it by day"
	return "" if game.player.inv.count("lighter") > 0 else "You have nothing to light it with"

func _pile() -> void:
	var n := mini(game.player.inv.count("log"), LOGS - wood)
	if n < 1: return
	game.start_action("Piling logs…", 0.5 + 0.28 * n, func() -> void:
		var k := mini(game.player.inv.count("log"), LOGS - wood); game.player.inv.remove("log", k); wood += k; _restack(); Sfx.play("build_place", {"pos": site}), true)

## those with nothing else to do carry logs up from the store, two at a time
func chore(r) -> Dictionary:
	if id() != "fire" or site == Vector3.INF: return {}
	var town = _town(); var on: bool = r.task.get("kind") == "beacon"; var h: float = game.hours()
	if left > 0.0 or wood >= LOGS or h < 6.5 or h > 19.5 or town.attack_t > 0.0 or town.goals.bad("beacon"):
		if on: r.task = {}
		return {}
	if not on:
		if r.job != "idle" or r.task.get("kind") == "haul" or _store_logs() < 1: return {}
		var hall = _hall()
		if hall == null: return {}
		r.task = {"kind": "beacon", "got": 0, "t": 0.0}
	if int(r.task.got) == 0:
		var at := _log_store()
		if at == Vector3.INF: r.task = {}; return {}
		if r.pos.distance_to(at) < 2.2:
			for i in 2: if town.take(town.stores(), func(k: String) -> bool: return k == "log") != "": r.task.got = int(r.task.got) + 1
			if int(r.task.got) == 0: r.task = {}; return {}
		return {"pos": at, "want": 1.6, "arrive": 0.9, "look_at": at, "clip": &"idle", "doing": "Fetching logs for the fire", "key": "beaconstore"}
	if Vector2(r.pos.x - site.x, r.pos.z - site.z).length() < 2.6:
		wood = mini(LOGS, wood + int(r.task.got)); r.task = {}; _restack(); Sfx.play("build_place", {"pos": site, "volume": 0.7}); return {}
	return {"pos": site + (r.pos - site).normalized() * 1.9, "want": 1.4, "arrive": 0.6, "look_at": site, "clip": &"carry", "walk": &"walk_carry", "doing": "Carrying logs up to the fire", "key": "beacon"}

func _log_store() -> Vector3:
	var town = _town()
	for b in town.build.list:
		if b.type in ["storage", "lumber_yard"] and b.inv.count("log") > 0: return town.goals.front(b, 1.0)
	for q in town._pieces():
		if q.has("inv") and String(q.station) == "crate" and town.near_town(float(q.cx), float(q.cz)) and q.inv.count("log") > 0: return Vector3(float(q.cx) + 0.9, float(q.y), float(q.cz))
	return Vector3.INF

func _store_logs() -> int:
	var n := 0
	for s in _town().stores(): n += s.count("log")
	return n

# ------------------------------------------------------------------ the morning after
func _persona(first: String, last: String, age: int, bg: String, sex: String) -> Dictionary:
	var p: Dictionary = P.make(_town().people.rng, [], game.day())
	for i in 60:
		if p.look.sex == sex and p.bg == bg: break
		p = P.make(_town().people.rng, [], game.day())
	p.first = first; p.last = last; p.age = age; p.look.sex = sex; p.look.age = age
	if age > 60: p.look.hair = P.GREY[0]
	return p

const COMING := [["Walt", "Pruitt", 71, "hunter", "m"], ["Ines", "Duarte", 66, "teacher", "f"], ["Marcus", "Hale", 44, "soldier", "m"], ["Dana", "Reyes", 33, "mechanic", "f"], ["Joel", "Finch", 27, "farmhand", "m"], ["Ruth", "Abara", 52, "nurse", "f"]]
func _arrive() -> void:
	var town = _town()
	if town == null or _told.has("came"): return
	_told["came"] = true; var h = _hall(); var c: Vector3 = Vector3(float(h.cx), 0, float(h.cz)) if h != null else site; var at: Vector3 = town.way_out(c, 46.0); var who: Array = []
	for k in COMING:
		var r = town.people.spawn(at, true, _persona(k[0], k[1], k[2], k[3], k[4])); town.people._unpile(r); r.order = "work"; r.happy = 78.0; r.p.joined_day = game.day(); r.p["bravo"] = true
		P.think(r.p, game.game_min, "arrived", "We saw your light, and we walked to it", 16, 200); who.append(r)
	town.people.bond(who[0], who[1], 95.0)
	for i in range(2, who.size()): town.people.bond(who[2], who[i], 60.0)
	for r in town.people.residents(): if not r in who: P.think(r.p, game.game_min, "bravo", "They came. They actually came", 18, 200)
	for g in [["canned_peaches", 31], ["canned_soup", 12], ["ammo_9mm", 60], ["ammo_rifle", 24], ["serum", 2], ["bandage", 8]]: if not Items.def(g[0]).is_empty(): town.deposit(g[0], g[1])
	town._assign(); town.compute(); game.player.stats.feel("Somebody came", -30.0)
	_show("REKINDLED", "The valley has a light in it", "Day %d   ·   %d people under one bell   ·   %d of the dead put down" % [game.day(), _people(), game.player.kills], 11.0); shown = 3
	town.note("Bravo is here, on foot. So are an old man and a woman, with thirty-one tins between them.", "good")

# ------------------------------------------------------------------ the frame
func mod_process(dt: float, dt_min: float, _ui: bool) -> void:
	_t += dt
	if game.objective >= 3 or step > 0 or shown < 0: _advance()
	if left > 0.0: _burn(dt, dt_min)
	_haul_t -= dt
	if _haul_t <= 0.0:
		_haul_t = 2.0; _hearsay()
		if id() == "dawn" and not _told.has("came") and game.hours() >= 6.5 and game.hours() < 18.0 and left <= 0.0: _arrive()
	if site != Vector3.INF and id() == "after" and _pin != null: UiMap.markers.erase(_pin); _pin = null

# ------------------------------------------------------------------ the title
class Card extends Control:
	var a := ""; var b := ""; var c := ""; var t := 0.0; var n := 0.0
	func show_it(x: String, y: String, z: String, secs: float) -> void: a = x; b = y; c = z; t = secs; n = secs; visible = true
	func _process(dt: float) -> void:
		if t <= 0.0:
			visible = false
			if get_parent().get("veil") != null: get_parent().veil = 1.0
			return
		# the rest of the screen steps back for it, unless something is after you
		var hud = get_parent()
		if hud.has_method("is_open") and hud.is_open():        # a window has been opened over it: it waits, and comes in again after
			visible = true; modulate.a = 0.0; hud.veil = 1.0; return
		modulate.a = move_toward(modulate.a, 1.0, dt * 3.0)
		if hud.get("veil") != null: hud.veil = 1.0 - 0.9 * smoothstep(0.0, 1.0, n - t) * smoothstep(0.0, 1.2, t) * (1.0 if hud.game.zombies == null or hud.game.zombies.chasing == 0 else 0.0)
		if not get_tree().paused: t -= dt
		queue_redraw()
	func _line(f: Font, s: String, y: float, px: int, col: Color, gap: float) -> void:
		var w := 0.0
		for ch in s: w += f.get_string_size(ch, HORIZONTAL_ALIGNMENT_LEFT, -1, px).x + gap
		var x := (size.x - w + gap) * 0.5
		for ch in s:
			draw_string_outline(f, Vector2(x, y), ch, HORIZONTAL_ALIGNMENT_LEFT, -1, px, 6, Color(0, 0, 0, col.a * 0.55)); draw_string(f, Vector2(x, y), ch, HORIZONTAL_ALIGNMENT_LEFT, -1, px, col)
			x += f.get_string_size(ch, HORIZONTAL_ALIGNMENT_LEFT, -1, px).x + gap
	func _draw() -> void:
		var k := smoothstep(0.0, 1.1, n - t) * smoothstep(0.0, 1.3, t); var f := get_theme_default_font(); var y := size.y * 0.36; var bar := size.y * 0.085 * k
		draw_rect(Rect2(0, 0, size.x, bar), Color.BLACK); draw_rect(Rect2(0, size.y - bar, size.x, bar), Color.BLACK)
		var u := size.y / 720.0
		_line(f, a, y, int(19 * u), Color(1.0, 0.74, 0.38, k), 7.0 * u); _line(f, b, y + 52 * u, int(44 * u), Color(1, 0.97, 0.91, k), 1.5)
		var w := 150.0 * k * u; draw_rect(Rect2(size.x * 0.5 - w, y + 74 * u, w * 2.0, 1.5 * u), Color(1.0, 0.74, 0.38, k * 0.8))
		if c != "": _line(f, c, y + 108 * u, int(18 * u), Color(1, 0.97, 0.91, k * 0.9), 0.6)
