extends Node3D
## Deposits. What the rock holds is there to be read: a line about what you see when you first come near, the kind and how
## rich it is once you have looked it over or put a pick to it. A surveyed deposit gets a stake with a rag on it.

const D := preload("res://scripts/auto_defs.gd")
const NEAR := 13.0

var auto                               # sys_auto.gd
var ores: Array = []                   # {id, type, x, z, purity, rig?}
var known: Dictionary = {}             # id -> 1 seen, 2 surveyed
var _t := 0.0
var _said := 0.0
var _stakes: Dictionary = {}           # id -> Node3D

func _ready() -> void:
	var list = World.read_json("res://assets/world/ores.json")
	if list is Dictionary: list = list.get("ores", [])
	if list is Array:
		for o in list: ores.append({"id": int(o.id), "type": String(o.type), "x": float(o.x), "z": float(o.z), "purity": float(o.purity)})

func reset() -> void:
	known.clear()
	for k in _stakes: _stakes[k].queue_free()
	_stakes.clear()

func start() -> void:
	for id in known:
		if int(known[id]) == 2: _stake(id, false)

func to_rows() -> Array:
	var out: Array = []
	for k in known: out.append([k, known[k]])
	return out

func load_rows(rows: Array) -> void:
	reset()
	for r in rows: known[int(r[0])] = int(r[1])

func at(x: float, z: float):
	for o in ores:
		if absf(o.x - x) < 1.0 and absf(o.z - z) < 1.0: return o
	return null

func near(x: float, z: float, r: float):
	var best = null; var bd := r * r
	for o in ores:
		var d: float = (o.x - x) * (o.x - x) + (o.z - z) * (o.z - z)
		if d < bd: bd = d; best = o
	return best

func by_id(id: int):
	for o in ores:
		if o.id == id: return o
	return null

static func workable(o) -> bool: return D.ORE_NAMES.has(o.type)

static func title(o) -> String:
	return "%s, %s" % [String(D.ORE_NAMES.get(o.type, "tar")).capitalize(), D.RICH.get(o.purity, "fair")]

func frame(dt: float) -> void:
	_t -= dt; _said -= dt
	if _t > 0.0 or auto.game.player == null: return
	_t = 0.7
	var p: Vector3 = auto.game.player.pos
	var o = near(p.x, p.z, NEAR)
	if o == null or known.has(o.id) or _said > 0.0 or auto.game.state != "play" or auto.game.player.sleeping: return
	known[o.id] = 1; _said = 20.0
	if workable(o): auto.game.hud.notify("An outcrop: %s." % D.ORE_SIGNS[o.type], "")
	else: auto.game.hud.notify("Black tar seeps out of the ground here.", "")

func interact(eye: Vector3, fwd: Vector3, reach: float, _wall_t: float) -> Dictionary:
	var hit: Dictionary = WorldData.raycast(eye, fwd, reach + 0.4)
	if not (hit.obj is WorldData.Circle) or String(hit.obj.kind) != "ore" or float(hit.t) >= reach + 0.4: return {}
	var o = by_id(int(hit.obj.ref))
	if o == null: return {}
	var t := minf(float(hit.t), reach - 0.01)
	if int(known.get(o.id, 0)) < 2: return {"t": t, "prompt": "[E]  Look the rock over", "act": func() -> void: survey(o)}
	if not workable(o): return {"t": t, "prompt": "A tar seep  ·  nothing here for a hammer", "act": func() -> void: pass}
	return {"t": t, "prompt": "%s deposit  ·  a drop hammer would bring up %d a minute" % [title(o), int(30.0 * o.purity)], "act": func() -> void: auto.ui.open_menu("dig")}

func survey(o) -> void:
	auto.game.start_action("Chipping at the rock…", 1.8, func() -> void: learn(o), true)

func learn(o) -> void:
	if int(known.get(o.id, 0)) == 2: return
	known[o.id] = 2
	if workable(o):
		auto.game.hud.notify("%s. %s" % [title(o), {0.5: "It will do, slowly.", 1.0: "Worth setting a rig on.", 2.0: "You will not find better in this valley."}.get(o.purity, "")], "good")
		auto.game.player.gain_xp("engineering", 4.0, auto.game.game_min)
	_stake(o.id, true)

## a pick in the rock tells you as much as your eyes do; the game's own mining goes on as ever
func struck(eye: Vector3, flat: Vector3, reach: float, _dmg: float, _w) -> bool:
	var hit: Dictionary = WorldData.raycast(eye - Vector3(0, 0.45, 0), flat, reach + 0.6)
	if hit.obj is WorldData.Circle and String(hit.obj.kind) == "ore":
		var o = by_id(int(hit.obj.ref))
		if o != null: learn(o)
	return false

func _stake(id: int, fresh: bool) -> void:
	var o = by_id(id)
	if o == null or _stakes.has(id) or not workable(o): return
	var n := MeshInstance3D.new(); n.mesh = auto.models.goods("stake_" + ("rich" if o.purity >= 2.0 else ("poor" if o.purity < 1.0 else "fair")))
	n.material_override = auto.models.material("body")
	var best := Vector3.ZERO; var bs := INF
	for k in 8:
		var a := k * TAU / 8.0
		var q := Vector3(o.x + cos(a) * 3.9, 0, o.z + sin(a) * 3.9); q.y = WorldData.ground_y(q.x, q.z)
		var s := absf(q.y - WorldData.ground_y(o.x, o.z)) + (0.0 if auto.tiles.get(D.tile(q.x, q.z)) == null else 50.0) + absf(angle_difference(a, 0.6)) * 0.05
		if s < bs: bs = s; best = q
	n.position = best; n.rotation = Vector3(0.07, id * 1.3, 0.05); n.visibility_range_end = 160.0
	add_child(n); _stakes[id] = n
	if fresh: auto.models.slam(best + Vector3(0, 0.8, 0), 0.4, false)
