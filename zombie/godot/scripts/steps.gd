extends Node
## Other feet than yours: the dead shuffle and run, people walk, each at the length of their own stride, on whatever
## they are walking on. Only those close enough to hear are listened to.

const REACH := 16.0
const EVERY := 0.1
const MOST := 5                       # steps in any tenth of a second: a crowd is a shuffle, not a rattle

var game
var _t := 0.0
var _due: Array = []                  # the steps of this tenth of a second, each at its own moment in it
var _at: Dictionary = {}              # who -> [where they were, how far since the last step, left or right]

func mod_started(_new: bool) -> void: _at.clear(); _due.clear()

func mod_process(dt: float, _dt_min: float, _ui: bool) -> void:
	_t += dt
	while not _due.is_empty() and float(_due[0].at) <= _t:
		var q: Dictionary = _due.pop_front(); Sfx.play(q.on, {"pos": q.pos, "volume": q.vol, "pitch": q.pitch})
	if _t < EVERY: return
	_t = 0.0; _due.clear()
	var me: Vector3 = game.player.pos; var seen := {}
	if game.zombies != null:
		for z in game.zombies.list:
			if z.hp > 0.0 and z.pos.distance_squared_to(me) < REACH * REACH and not z.crawler:
				_walk("z%d" % z.id, z.pos, seen, 0.62, 0.3, 0.84)
	var town = game.modules.get("sys_town")
	if town != null and town.people != null:
		for r in town.people.list:
			if not r.dead and not r.hidden and r.pos.distance_squared_to(me) < REACH * REACH:
				_walk("p%d" % r.id, r.pos, seen, 0.7, 0.26, 1.0)
	_at = seen
	# the nearest are heard, the rest are lost among them
	_due.sort_custom(func(a, b) -> bool: return a.pos.distance_squared_to(me) < b.pos.distance_squared_to(me))
	if _due.size() > MOST: _due.resize(MOST)
	_due.sort_custom(func(a, b) -> bool: return a.at < b.at)

func _walk(k: String, pos: Vector3, seen: Dictionary, stride: float, vol: float, pitch: float) -> void:
	var a: Array = _at.get(k, [pos, randf() * stride, 0]); var d := Vector2(pos.x - a[0].x, pos.z - a[0].z).length()
	seen[k] = a; a[0] = pos
	if d > 2.0: return                    # set down somewhere else, not walked there
	var pace := d / EVERY; var len := stride * clampf(0.75 + pace * 0.28, 0.8, 1.9)
	a[1] += d
	if a[1] < len: return
	a[1] = fmod(a[1], len); a[2] = 1 - int(a[2])
	var on := "footstep_road" if game._on_road(pos) else "footstep_grass"
	if game.modules.has("sys_home") and WorldData.ground_y(pos.x, pos.z, pos.y + 0.5) > WorldData.height_at(pos.x, pos.z) + 0.06: on = "footstep_wood"
	_due.append({"on": on, "pos": pos + Vector3(0, 0.1, 0), "vol": vol * clampf(0.6 + pace * 0.18, 0.6, 1.4), "pitch": pitch * (0.97 if a[2] == 0 else 1.03), "at": randf() * EVERY * 0.8})
