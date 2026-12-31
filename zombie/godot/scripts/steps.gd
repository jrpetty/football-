extends Node
## Other feet than yours: the dead shuffle and run, people walk, each at the length of their own stride, on whatever
## they are walking on. Only those close enough to hear are listened to.

const REACH := 22.0
const EVERY := 0.1

var game
var _t := 0.0
var _at: Dictionary = {}              # who -> [where they were, how far since the last step, left or right]

func mod_started(_new: bool) -> void: _at.clear()

func mod_process(dt: float, _dt_min: float, _ui: bool) -> void:
	_t += dt
	if _t < EVERY: return
	_t = 0.0
	var me: Vector3 = game.player.pos; var seen := {}
	if game.zombies != null:
		for z in game.zombies.list:
			if z.hp > 0.0 and z.pos.distance_squared_to(me) < REACH * REACH and not z.crawler:
				_walk("z%d" % z.id, z.pos, seen, 0.62, 0.66, 0.84)
	var town = game.modules.get("sys_town")
	if town != null and town.people != null:
		for r in town.people.list:
			if not r.dead and not r.hidden and r.pos.distance_squared_to(me) < REACH * REACH:
				_walk("p%d" % r.id, r.pos, seen, 0.7, 0.5, 1.0)
	_at = seen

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
	Sfx.play(on, {"pos": pos + Vector3(0, 0.1, 0), "volume": vol * clampf(0.6 + pace * 0.18, 0.6, 1.4), "pitch": pitch * (0.97 if a[2] == 0 else 1.03)})
