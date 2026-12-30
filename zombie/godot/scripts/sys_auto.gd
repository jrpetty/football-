extends Node3D
## Industry: drop hammers over the ore, conveyors, furnaces, presses, benches, the power that turns them, the lights,
## fences and rifles that guard them, and what all that noise brings down on you. A grounded take on the web game's
## factory (src/factory/factory.ts): scrap-built machines, kilowatts, brown-outs instead of fuses.
##
## Pieces: auto_defs.gd (tables), auto_power.gd (nets and wires), auto_belts.gd (lines, items and how they are drawn),
## auto_models.gd (models, movement, assembly, smoke, light, sound), auto_defence.gd (lamp, fence, rifle),
## auto_prospect.gd (deposits), auto_placer.gd (setting things down), ui_auto.gd (windows).
##
## A machine is an M; its boxes carry M.ref, a dictionary of kind "auto" without `built`, so the dead take it for
## something to break and sys_build leaves it alone. The nav grid is shared through sys_build's bookkeeping.
##
## The works run on a fixed 10 Hz tick cut into six slices, one per frame at 60 fps: power, half the machines, the other
## half, the lines, the picture of what rides them, and the slow things (noise, wear, fire). While the player sleeps the
## missed time is made up in whole ticks.
##
## For other systems:  list, tile_at(Vector2i), net_of(m), machine_near(pos, r), power_supply(), heat(),
##   placed(m) / removed(m) / stepped_up(step) signals, damage(m, dmg), repair_some(m, hp)

signal placed(m)
signal removed(m)
signal stepped_up(step)

const U := preload("res://scripts/sys_util.gd")
const D := preload("res://scripts/auto_defs.gd")
const NAV_COST := 40
const NAV_BELT := 34
const NAV_FENCE := 60
const FUEL_KJ := 120.0                 # what one point of an item's fuel gives, in kW seconds (four times the web's: a log is minutes, not seconds)
const BUF_OUT := 40                    # a machine stops when this much waits at its mouth
const SERVICE := 4320.0                # seconds of work before a machine shakes itself to a stop: three days
const NOISE_EVERY := 9.0
const FAR := 130.0

class M extends RefCounted:
	var id := 0
	var ref: Dictionary = {}           # what its boxes carry: {kind "auto", id, name, boxes, destroyed, hp, max_hp, cx, cz}
	var type := ""
	var name := ""
	var def: Dictionary
	var cx := 0.0
	var cz := 0.0
	var y := 0.0
	var lo := 0.0                      # lowest ground under it
	var rot := 0
	var dir := Vector2i(0, 1)
	var tiles: Array = []
	var hp := 1.0
	var max_hp := 1.0
	var destroyed := false
	var boxes: Array = []
	var vis = null                     # what auto_models made of it
	var recipe := ""
	var inb: Dictionary = {}
	var outb: Dictionary = {}
	var out_n := 0
	var prog := 0.0
	var inv = null
	var fuel := 0.0
	var on := true
	var want := false                  # has something to do, if only there is power
	var running := false
	var work := 0.0                    # how fast it goes this tick, 0..1 and a bit
	var state := ""
	var net := -1
	var wear := 0.0
	var fire := 0.0                    # > 0: burning
	var ore = null
	var rr := 0
	var held := ""
	var last := Vector2i.ZERO          # which side a joining table served last
	var waits: Dictionary = {}         # and which are waiting: direction -> when
	var made := 0
	# ---- a stretch of line
	var belt := false
	var speed := 0.0
	var din := Vector2i(0, 1)          # which way goods are going as they come on
	var h0 := 0.0
	var h1 := 0.0
	var ids: Array = []
	var ps: Array = []
	var at: Array = []                 # where each was drawn last
	var nxt = null
	var mode := 0                      # 0 nowhere, 1 the back of a line, 2 its side, 3 a machine, 4 somebody else's box
	var gives := 0.0                   # power it is putting out now
	func centre() -> Vector3: return Vector3(cx, y, cz)

var game
var build                              # sys_build.gd
var defs: Dictionary = {}
var recipes: Dictionary = {}
var list: Array = []                   # every M
var belts: Array = []
var works: Array = []                  # everything that is not a line
var tiles: Dictionary = {}             # Vector2i -> M
var edges: Dictionary = {}             # Vector2i of its middle in whole metres -> M, for fences
var step := 0
var counts := {}                       # ore dug, metal poured, parts pressed, built, sent
var free_build := false
var quiet := false                     # tests: no noise
var power
var lines
var models
var defence
var prospect
var placer
var ui
var clock := 0.0                       # seconds of work since the start
var last_ms := 0.0
var _by_id: Dictionary = {}
var _next := 1
var _acc := 0.0
var _slice := 0
var _owed := 0.0
var _links := false
var _wired := false
var _noise_t := 3.0
var _nudge := 0
var _svc_t := 0.0
var _climb := {}
var _aim = null
var _heat := 0.0
var _bang := 0.0
var _warned := {}

func _ready() -> void:
	defs = D.defs(); recipes = D.recipes()
	build = U.mod(game, "sys_build")
	power = preload("res://scripts/auto_power.gd").new(); power.auto = self; power.name = "Power"; add_child(power)
	models = preload("res://scripts/auto_models.gd").new(); models.auto = self; models.name = "Models"; add_child(models)
	lines = preload("res://scripts/auto_belts.gd").new(); lines.auto = self; lines.name = "Lines"; add_child(lines)
	defence = preload("res://scripts/auto_defence.gd").new(); defence.auto = self; defence.name = "Defence"; add_child(defence)
	prospect = preload("res://scripts/auto_prospect.gd").new(); prospect.auto = self; prospect.name = "Prospect"; add_child(prospect)
	placer = preload("res://scripts/auto_placer.gd").new(); placer.auto = self; placer.name = "Placer"; add_child(placer)
	ui = preload("res://scripts/ui_auto.gd").new(); ui.auto = self; ui.name = "AutoUi"; add_child(ui)
	_offer_generator()

func _exit_tree() -> void:
	clear()

# ------------------------------------------------------------------ module hooks
func mod_started(new_game: bool) -> void:
	if not _wired and game.zombies != null:
		_wired = true
		game.zombies.structure_hit.connect(func(ref, dmg) -> void:
			if ref is Dictionary and String(ref.get("kind", "")) == "auto":
				var m = _by_id.get(int(ref.id))
				if m != null: damage(m, float(dmg)))
	placer.stop()
	_climb = {}; _acc = 0.0; _owed = 0.0; _warned = {}; _bang = 0.0
	if new_game:
		clear()
		step = 0; counts = {}; clock = 0.0
		prospect.reset()
	prospect.start()

func mod_input(ev: InputEvent) -> bool:
	if placer.input(ev): return true
	return ui.input(ev)

func mod_blocks_attack() -> bool: return placer.active
func mod_blocks_control() -> bool: return not _climb.is_empty()

func mod_process(dt: float, dt_min: float, ui_open: bool) -> void:
	var t0 := Time.get_ticks_usec()
	_run(dt, dt_min)
	models.frame(dt); models.light_smoke(float(game.sky.daylight))
	lines.frame(dt)
	defence.frame(dt)
	prospect.frame(dt)
	last_ms = (Time.get_ticks_usec() - t0) / 1000.0
	placer.frame(dt, ui_open)
	ui.frame(dt, ui_open)
	if not _climb.is_empty(): _climbing(dt)
	_bang = maxf(0.0, _bang - dt)

func mod_save() -> Variant:
	var rows: Array = []
	for m in list:
		var r := {"t": m.type, "x": m.cx, "z": m.cz, "y": m.y, "rot": m.rot, "hp": m.hp}
		if m.belt:
			r["h"] = [m.h0, m.h1]; r["d"] = [m.din.x, m.din.y]; r["ids"] = m.ids.duplicate(); r["ps"] = m.ps.duplicate()
		else:
			r["lo"] = m.lo
			if m.recipe != "": r["rec"] = m.recipe
			if not m.inb.is_empty(): r["in"] = m.inb.duplicate()
			if not m.outb.is_empty(): r["out"] = m.outb.duplicate()
			if m.inv != null: r["inv"] = m.inv.to_rows()
			r["s"] = [m.prog, m.fuel, m.on, m.wear, m.fire, m.held, m.made, m.rr]
		rows.append(r)
	return {"v": 1, "step": step, "counts": counts.duplicate(), "clock": clock, "machines": rows, "known": prospect.to_rows()}

func mod_load(o) -> void:
	clear()
	if not (o is Dictionary): return
	step = int(o.get("step", 0)); clock = float(o.get("clock", 0.0)); counts = {}
	var c: Dictionary = o.get("counts", {})
	for k in c: counts[String(k)] = int(c[k])
	prospect.load_rows(o.get("known", []))
	for r in o.get("machines", []):
		if not defs.has(String(r.t)): continue
		var opt := {"y": float(r.y), "hp": float(r.hp), "still": true}
		if r.has("h"):
			opt["h0"] = float(r.h[0]); opt["h1"] = float(r.h[1]); opt["din"] = Vector2i(int(r.d[0]), int(r.d[1]))
		else: opt["lo"] = float(r.get("lo", r.y))
		var m: M = put(String(r.t), Vector2(float(r.x), float(r.z)), int(r.rot), opt)
		if m.belt:
			for i in r.ids.size():
				m.ids.append(String(r.ids[i])); m.ps.append(float(r.ps[i])); m.at.append(lines.spot(m, float(r.ps[i])))
			continue
		if r.has("rec") and recipes.has(String(r.rec)): m.recipe = String(r.rec)
		for k in r.get("in", {}): m.inb[String(k)] = int(r["in"][k])
		for k in r.get("out", {}): m.outb[String(k)] = int(r["out"][k]); m.out_n += int(r["out"][k])
		if r.has("inv") and m.inv != null: m.inv.load_rows(r.inv)
		var s: Array = r.s
		if m.type == "fence" and not bool(s[2]): swing_fence(m)
		m.prog = float(s[0]); m.fuel = float(s[1]); m.on = bool(s[2]); m.wear = float(s[3]); m.fire = float(s[4]); m.held = String(s[5]); m.made = int(s[6]); m.rr = int(s[7])
	_relink(); power.rebuild(); power.settle()

func clear() -> void:
	for m in list.duplicate(): remove(m, true)
	list.clear(); belts.clear(); works.clear(); tiles.clear(); edges.clear(); _by_id.clear(); _next = 1
	_links = false
	if power != null: power.reset()
	if lines != null: lines.reset()
	if models != null: models.reset()

## what the dead know of a works without a town round it
func mod_zombie_host(host: Dictionary) -> void:
	if _heat <= 0.0 or works.is_empty(): return
	host["base_heat"] = float(host.get("base_heat", 0.0)) + _heat
	if host.get("base_center") == null:
		var c := Vector3.ZERO; var w := 0.0
		for m in works:
			if m.running and float(m.def.noise) > 0.0:
				c += m.centre() * float(m.def.noise); w += float(m.def.noise)
		if w > 0.0: host["base_center"] = c / w

# ------------------------------------------------------------------ the petrol generator in the build plan
## sys_build keeps a place for it ("generator"): the card is there, and choosing it hands over to this module
func _offer_generator() -> void:
	if build == null: return
	var f = World.read_json("res://data/factory.json")
	if not (f is Dictionary) or not f.pieces.has("generator") or build.defs.has("generator"): return
	var d: Dictionary = f.pieces.generator.duplicate(true)
	d["name"] = String(defs.generator.name); d["desc"] = String(defs.generator.desc); d["cost"] = defs.generator.cost; d["prop"] = "auto_generator"; d.erase("skill")
	build.defs["generator"] = d
	build.prop_sizes["auto_generator"] = {"size": [1.32, 1.0, 0.92]}
	build._scenes["props/auto_generator"] = models.scene("generator")
	build.piece_placed.connect(func(p: Dictionary) -> void:
		if String(p.def_id) == "generator": _adopt.call_deferred(p))

## one put up through sys_build (a script, an old save) becomes one of ours
func _adopt(p: Dictionary) -> void:
	if p.destroyed: return
	var at := Vector2(float(p.cx), float(p.cz)); var rot := int(p.rot); var y := float(p.y)
	build.remove(p)
	if not tiles.has(D.tile(at.x, at.y)): put("generator", at, rot, {"y": y})

# ------------------------------------------------------------------ up and down
## Set a machine down. No checks, no cost: that is the placer's business (see check). opts: y, lo, hp, h0, h1, din, still
func put(type: String, c: Vector2, rot: int, opts := {}) -> M:
	var def: Dictionary = defs[type]
	var m := M.new()
	m.id = _next; _next += 1
	m.type = type; m.name = String(def.name); m.def = def; m.cx = c.x; m.cz = c.y; m.rot = rot & 3; m.dir = D.dir_of(rot); m.din = m.dir
	m.max_hp = float(def.hp); m.hp = float(opts.get("hp", m.max_hp))
	m.tiles = D.tiles_of(type, c, rot)
	m.belt = def.has("speed")
	var g := ground(type, c, rot)
	m.lo = float(opts.get("lo", g.x)); m.y = float(opts.get("y", g.y))
	for t in m.tiles: tiles[t] = m
	if type == "fence": edges[Vector2i(roundi(c.x), roundi(c.y))] = m
	m.ref = {"kind": "auto", "id": m.id, "name": m.name, "boxes": m.boxes, "destroyed": false, "hp": m.hp, "max_hp": m.max_hp, "cx": m.cx, "cz": m.cz}
	list.append(m); _by_id[m.id] = m
	if m.belt:
		m.speed = float(def.speed); m.din = opts.get("din", m.dir)
		m.h0 = float(opts.get("h0", m.y + D.PORT_H)); m.h1 = float(opts.get("h1", m.y + D.PORT_H))
		belts.append(m); _belt_boxes(m)
		lines.added(m, bool(opts.get("still", false)))
	else:
		works.append(m)
		if def.has("store"): m.inv = Inventory.new(float(def.store))
		if def.has("recipe"): m.recipe = String(def.recipe)
		if type in ["rig", "beam_rig"]:
			m.ore = prospect.at(c.x, c.y)
			if m.ore != null: m.ore["rig"] = m.id
		_boxes(m)
		models.added(m, bool(opts.get("still", false)))
		defence.added(m)
	_links = true; power.dirty = true
	placed.emit(m)
	return m

## lowest and highest ground under a footprint, floors the player has laid included
func ground(type: String, c: Vector2, rot: int) -> Vector2:
	var h := D.half(type, rot); var lo := INF; var hi := -INF
	if type == "fence":
		var d := Vector2(0.0, 1.0) if rot & 1 else Vector2(1.0, 0.0)
		for k in 5:
			var g := WorldData.ground_y(c.x + d.x * (k * 0.5 - 1.0), c.y + d.y * (k * 0.5 - 1.0))
			lo = minf(lo, g); hi = maxf(hi, g)
		return Vector2(lo, (lo + hi) * 0.5)
	if type in ["pole", "floodlight", "windmill", "turret"]:
		var g := WorldData.ground_y(c.x, c.y)
		for q in [[-0.5, 0.0], [0.5, 0.0], [0.0, -0.5], [0.0, 0.5]]:
			lo = minf(lo, WorldData.ground_y(c.x + q[0] * h.x * 1.8, c.y + q[1] * h.y * 1.8))
		return Vector2(minf(lo, g), g)
	var n := 6 if h.x > 1.5 else 4
	for i in n + 1:
		for j in n + 1:
			var g := WorldData.ground_y(c.x + (i * 2.0 / n - 1.0) * h.x * 0.93, c.y + (j * 2.0 / n - 1.0) * h.y * 0.93)
			lo = minf(lo, g); hi = maxf(hi, g)
	# a rig sets its deck over the rock it breaks: uphill ground may come up under the deck, but no further
	if type in ["rig", "beam_rig"]: return Vector2(lo, maxf(WorldData.height_at(c.x, c.y), hi - 0.75))
	return Vector2(lo, hi)

func _boxes(m: M) -> void:
	for s in m.def.solid:
		var a := D.turn(float(s[0]), float(s[2]), m.rot); var b := D.turn(float(s[3]), float(s[5]), m.rot)
		var y0: float = m.lo - 0.3 if float(s[1]) <= 0.01 else m.y + float(s[1])
		_solid(m, Vector3(m.cx + minf(a.x, b.x), y0, m.cz + minf(a.y, b.y)), Vector3(m.cx + maxf(a.x, b.x), m.y + float(s[4]), m.cz + maxf(a.y, b.y)), NAV_FENCE if m.type == "fence" else NAV_COST)

## a stretch of line: solid from the ground to just over the rollers, in pieces where it climbs so that nothing unseen stands above it
func _belt_boxes(m: M) -> void:
	var n := 1 if absf(m.h1 - m.h0) < 0.22 else (2 if absf(m.h1 - m.h0) < 0.6 else 4)
	var ax: bool = m.dir.x != 0
	if m.din != m.dir:
		_solid(m, Vector3(m.cx - 0.98, m.lo - 0.3, m.cz - 0.98), Vector3(m.cx + 0.98, m.h1 + 0.12, m.cz + 0.98), NAV_BELT)
		return
	for i in n:
		var s0 := -1.0 + 2.0 * i / n; var s1 := s0 + 2.0 / n
		var sg := float(m.dir.x + m.dir.y)
		var a := minf(s0 * sg, s1 * sg); var b := maxf(s0 * sg, s1 * sg)
		var top := maxf(lerpf(m.h0, m.h1, float(i) / n), lerpf(m.h0, m.h1, float(i + 1) / n)) + 0.12
		if ax: _solid(m, Vector3(m.cx + a, m.lo - 0.3, m.cz - 0.47), Vector3(m.cx + b, top, m.cz + 0.47), NAV_BELT)
		else: _solid(m, Vector3(m.cx - 0.47, m.lo - 0.3, m.cz + a), Vector3(m.cx + 0.47, top, m.cz + b), NAV_BELT)

func _solid(m: M, mn: Vector3, mx: Vector3, cost: int) -> void:
	var box: WorldData.Box = WorldData.add_box(mn, mx, "auto", m.ref, false)
	m.boxes.append(box)
	if build != null and is_instance_valid(build) and build._at_ground(mn, mx): build._raster(box, cost, m.ref)

func remove(m: M, silent := false) -> void:
	if m.destroyed: return
	m.destroyed = true; m.ref.destroyed = true
	for b in m.boxes:
		if build != null and is_instance_valid(build): build._remove_box(b)
		else: WorldData.remove_box(b)
	m.boxes.clear()
	for t in m.tiles:
		if tiles.get(t) == m: tiles.erase(t)
	if m.type == "fence": edges.erase(Vector2i(roundi(m.cx), roundi(m.cz)))
	if m.ore != null: m.ore.erase("rig")
	list.erase(m); _by_id.erase(m.id)
	if m.belt:
		belts.erase(m); lines.gone(m)
	else:
		works.erase(m); defence.gone(m); models.gone(m, silent)
	_links = true; power.dirty = true
	if _aim == m: _aim = null
	removed.emit(m)

func by_id(id: int): return _by_id.get(id)
func tile_at(t: Vector2i): return tiles.get(t)

func machine_near(pos: Vector3, r: float, type := ""):
	var best = null; var bd := r * r
	for m in works:
		if type != "" and m.type != type: continue
		var d := Vector2(m.cx - pos.x, m.cz - pos.z).length_squared()
		if d < bd: bd = d; best = m
	return best

## A house, or anything else that is not a machine, on our wires: it hangs on the nearest pole or engine within 12 m and
## draws kw as long as there is any. Not saved: whoever asked for it asks again after loading.
func add_feed(id: int, at: Vector3, kw: float) -> bool: return power.add_feed(id, at, kw)
func remove_feed(id: int) -> void: power.remove_feed(id)
## 0..1: how much of what it asks for it is getting
func feed_power(id: int) -> float: return power.feed_power(id)

func net_of(m: M): return power.nets[m.net] if m.net >= 0 and m.net < power.nets.size() else null

func power_supply() -> float:
	var s := 0.0
	for n in power.nets: s += n.supply
	return s

func heat() -> float: return _heat

# ------------------------------------------------------------------ steps
func unlocked(type: String) -> bool: return free_build or int(defs[type].step) <= step

func recipes_for(type: String) -> Array:
	var out: Array = []
	for id in D.RECIPES.get(type, []):
		if recipes.has(id): out.append(id)
	return out

func recipe_open(id: String) -> bool: return free_build or int(D.RECIPE_STEP.get(id, 0)) <= step

func count(what: String, n: int) -> void:
	counts[what] = int(counts.get(what, 0)) + n
	if step >= D.STEPS.size(): return
	var s: Array = D.STEPS[step]
	if String(s[2]) != what or int(counts[what]) < int(s[3]): return
	step += 1
	stepped_up.emit(step)
	if game.state == "play": ui.celebrate(s)

func step_progress() -> Vector2i:
	if step >= D.STEPS.size(): return Vector2i(1, 1)
	return Vector2i(mini(int(counts.get(String(D.STEPS[step][2]), 0)), int(D.STEPS[step][3])), int(D.STEPS[step][3]))

# ------------------------------------------------------------------ the tick
func _run(dt: float, dt_min: float) -> void:
	if _links: _relink()
	if power.dirty: power.rebuild()
	# time that passed on the clock but not on the screen (sleep) is owed to the machines
	var by_clock: float = dt_min * float(game.day_len) / 24.0
	if by_clock > dt * 2.0: _owed = minf(_owed + by_clock - dt, 4000.0)
	if _owed >= D.TICK:
		var until := Time.get_ticks_usec() + 9000
		while _owed >= D.TICK and Time.get_ticks_usec() < until:
			_owed -= D.TICK
			for i in 6:
				if i != 4: _do(i)
		lines.settle()
	_acc = minf(_acc + dt, 0.1)
	while _acc >= 1.0 / 60.0 - 1e-6:
		_acc -= 1.0 / 60.0
		_do(_slice)
		_slice = (_slice + 1) % 6

## unhook the wires of a stretch of fence, or hook them up again
func swing_fence(m: M) -> bool:
	if m.on:
		m.on = false
		for b in m.boxes: build._remove_box(b)
		m.boxes.clear()
	else:
		var h := Vector2(0.12, 1.0) if m.rot & 1 else Vector2(1.0, 0.12)
		if placer.someone_in(Vector3(m.cx - h.x, m.lo, m.cz - h.y), Vector3(m.cx + h.x, m.y + 2.0, m.cz + h.y)) != "":
			game.hud.notify("Somebody is standing in it.", "bad"); return false
		m.on = true; _boxes(m)
	Sfx.play("ui_click"); models.sound("knock", m.centre() + Vector3(0, 1, 0), 0.6)
	return true

## for tests and for whoever wants the works to run on their own: whole ticks, nothing drawn
func advance(seconds: float) -> void:
	if _links: _relink()
	if power.dirty: power.rebuild()
	for k in int(round(seconds / D.TICK)):
		for i in 6: _do(i)

func _do(slice: int) -> void:
	match slice:
		0:
			clock += D.TICK
			power.tick(D.TICK)
		1: _works(0)
		2: _works(1)
		3: lines.tick()
		4: lines.draw()
		5: _slow(D.TICK)

func _works(half: int) -> void:
	var eng: float = 1.0 + (game.player.level("engineering") if game.player != null else 0) * 0.04
	for i in range(half, works.size(), 2):
		var m: M = works[i]
		if float(m.def.draw) > 0.0 or m.type in ["splitter", "merger", "bin", "depot"]: _work(m, D.TICK, eng)

func can_run(m: M) -> bool:
	if not m.on or m.wear >= 1.0 or m.fire > 0.0: return false
	match m.type:
		"rig", "beam_rig": return m.ore != null and m.out_n < BUF_OUT
		"cupola", "press", "bench":
			var r = recipes.get(m.recipe)
			if r == null or int(m.outb.get(r.out, 0)) >= maxi(BUF_OUT, int(r.n) * 3): return false
			for k in r.inp:
				if int(m.inb.get(k, 0)) < int(r.inp[k]): return false
			return true
		"floodlight": return float(game.sky.daylight) < 0.5
		"fence", "turret": return true
	return false

func _work(m: M, dt: float, eng: float) -> void:
	match m.type:
		"splitter", "merger":
			if m.held != "":
				var dirs: Array = [m.dir, Vector2i(-m.dir.y, m.dir.x), Vector2i(m.dir.y, -m.dir.x)] if m.type == "splitter" else [m.dir]
				for k in dirs.size():
					var d: Vector2i = dirs[(m.rr + k) % dirs.size()]
					if push(m, m.held, m.tiles[0], d, 0.0):
						m.held = ""; m.rr = (m.rr + k + 1) % dirs.size()
						if m.vis != null: m.vis.pulse(d)
						break
			m.running = m.held == ""
			return
		"bin":
			if not m.inv.stacks.is_empty():
				var s: Dictionary = m.inv.stacks[0]
				if push(m, String(s.id), m.tiles[0], m.dir, 0.0): m.inv.remove_uid(int(s.uid), 1)
			return
		"depot":
			return
	var ready := can_run(m)
	m.want = ready
	var sat := 0.0
	if m.net >= 0: sat = power.nets[m.net].sat
	m.work = 0.0; m.running = false
	if ready and sat > 0.02:
		var k: float = sat * (0.8 if m.hp < m.max_hp * 0.5 else 1.0) * (0.85 if m.wear > 0.75 else 1.0)
		m.running = true; m.work = k
		if m.def.has("rate"):
			m.prog += dt * float(m.def.rate) * float(m.ore.purity) * k * eng
			while m.prog >= 1.0:
				m.prog -= 1.0; _made(m, String(m.ore.type), 1); count("ore", 1)
		elif m.recipe != "":
			var r: Dictionary = recipes[m.recipe]
			m.prog += dt * k * eng / float(r.time)
			if m.prog >= 1.0:
				m.prog -= 1.0
				for i in r.inp: _use(m, i, int(r.inp[i]))
				_made(m, String(r.out), int(r.n))
				count({"cupola": "metal", "press": "parts", "bench": "built"}[m.type], int(r.n) if m.type != "bench" or r.id in ["reinforced_plate", "rotor", "modular_frame", "circuit", "motor"] else 0)
	elif not ready and m.recipe != "" and m.prog > 0.0 and not _has_inputs(m): m.prog = 0.0
	if m.out_n > 0 and not m.def.out.is_empty(): _put_out(m)

func _has_inputs(m: M) -> bool:
	var r = recipes.get(m.recipe)
	if r == null: return false
	for k in r.inp:
		if int(m.inb.get(k, 0)) < int(r.inp[k]): return false
	return true

func _use(m: M, id: String, n: int) -> void:
	var left := int(m.inb.get(id, 0)) - n
	if left > 0: m.inb[id] = left
	else: m.inb.erase(id)

func _made(m: M, id: String, n: int) -> void:
	m.outb[id] = int(m.outb.get(id, 0)) + n; m.out_n += n; m.made += n
	if m.vis != null: m.vis.made(id, n)

func _put_out(m: M) -> void:
	for col in m.def.out:
		var keys: Array = m.outb.keys()
		if keys.is_empty(): return
		var id: String = keys[m.rr % keys.size()]
		m.rr += 1
		if push(m, id, D.port_tile(m.type, Vector2(m.cx, m.cz), m.rot, int(col), true), m.dir, 0.0):
			m.out_n -= 1
			var left := int(m.outb[id]) - 1
			if left > 0: m.outb[id] = left
			else: m.outb.erase(id)

## hand one thing on from tile `t` in direction `d`; false when there is nowhere for it
func push(m: M, id: String, t: Vector2i, d: Vector2i, over: float) -> bool:
	var to := t + d
	var b = tiles.get(to)
	if b == null: return _into_box(to, id)
	if b == m: return false
	if b.belt:
		if b.dir == -d: return false
		return lines.board(b, id, over, b.din != d)
	return feeds(b, t, d) and take_in(b, id, d)

## a joining table serves its sides in turn, as long as there is something waiting on the other
func take_in(m: M, id: String, d: Vector2i) -> bool:
	if m.type != "merger": return insert(m, id)
	m.waits[d] = clock
	if m.held != "": return false
	if d == m.last:
		for o in m.waits:
			if o != d and float(m.waits[o]) > clock - 0.25: return false
	m.held = id; m.last = d; m.waits.erase(d)
	return true

## may something leaving tile `t` going `d` enter machine b there?
func feeds(b: M, t: Vector2i, d: Vector2i) -> bool:
	if b.type == "splitter": return d == b.dir
	if b.type == "merger": return d != -b.dir
	if d != b.dir: return false
	for col in b.def["in"]:
		if D.port_tile(b.type, Vector2(b.cx, b.cz), b.rot, int(col), false) == t + d: return true
	return false

func accepts(m: M, id: String) -> bool:
	match m.type:
		"splitter", "merger": return m.held == ""
		"bin": return m.inv.weight() + float(Items.def(id).weight) <= m.inv.capacity
		"depot": return defence.town_room(m, id)
		"turret": return id == "ammo_rifle" and m.inv.count(id) < 200
		"boiler", "generator": return id in m.def.fuels and m.inv.weight() + float(Items.def(id).weight) <= m.inv.capacity and (m.type == "generator" or m.inv.weight() < 60.0)
	var r = recipes.get(m.recipe)
	if r == null or not r.inp.has(id): return false
	return int(m.inb.get(id, 0)) < maxi(int(r.inp[id]) * 4, 8)

func insert(m: M, id: String, n := 1) -> bool:
	if not accepts(m, id): return false
	match m.type:
		"splitter", "merger": m.held = id
		"depot":
			defence.send(m, id); count("sent", 1)
		"bin", "turret", "boiler", "generator": m.inv.add(id, n)
		_: m.inb[id] = int(m.inb.get(id, 0)) + n
	return true

## a line that ends at one of your crates, or at the settlement's shed, fills it
func _into_box(t: Vector2i, id: String) -> bool:
	var inv = box_at(t)
	return inv != null and inv.add(id, 1) == 0

func box_at(t: Vector2i):
	if build != null:
		for p in build.tile_pieces(t.x, t.y):
			if p.has("inv") and String(p.station) == "crate": return p.inv
	var town = U.mod(game, "sys_town")
	if town != null and not town.build.list.is_empty():
		var c := D.mid(t)
		for b in town.build.list:
			if b.type == "storage" and absf(float(b.cx) - c.x) < 1.0 and absf(float(b.cz) - c.y) < 1.0: return b.inv
	return null

func set_recipe(m: M, id: String) -> void:
	if m.recipe == id: return
	m.recipe = id; m.prog = 0.0
	# what the new work has no use for goes back to whoever is standing there
	var r: Dictionary = recipes[id]
	for k in m.inb.keys():
		if not r.inp.has(k):
			game.player.inv.add(k, int(m.inb[k])); m.inb.erase(k)

## why it stands idle, or what it is doing: [words, kind]
func status(m: M) -> Array:
	if m.fire > 0.0: return ["On fire", "bad"]
	if m.wear >= 1.0: return ["Shaken loose — needs mending", "bad"]
	if not m.on: return ["Switched off", ""]
	var d: Dictionary = m.def
	if float(d.supply) > 0.0:
		if d.has("fuels") and m.fuel <= 0.0 and not _has_fuel(m): return ["Out of fuel", "bad"]
		if m.net < 0: return ["Not wired to anything", "bad"]
		return ["Giving %.1f of %d kW" % [m.gives, int(d.supply)], "good"] if m.gives > 0.05 else ["Turning over, nothing asks for power" if d.has("fuels") else "Nothing to give just now", ""]
	if m.type == "battery":
		var n = net_of(m)
		return ["Not wired to anything", "bad"] if n == null else ["%d%% charged" % int(round(100.0 * n.charge / maxf(1.0, n.cap))), "good" if n.charge > n.cap * 0.2 else ""]
	if float(d.draw) > 0.0:
		var n = net_of(m)
		if n == null: return ["No wire reaches it — set a power pole within 10 m", "bad"]
		if n.sat < 0.02 and (can_run(m) or n.supply <= 0.0): return ["No power on the wire", "bad"]
		if m.type == "floodlight" and not m.running: return ["Waiting for dusk", ""]
		if m.type == "turret": return ["Out of rifle rounds", "bad"] if m.inv.count("ammo_rifle") == 0 else ["Watching", "good"]
		if m.type == "fence": return ["Live" if n.sat > 0.3 else "Barely tingling", "good" if n.sat > 0.3 else "bad"]
		if m.out_n >= BUF_OUT: return ["Full — nothing takes its goods away", "bad"]
		if m.recipe != "" and not _has_inputs(m):
			var need: Array = []
			for k in recipes[m.recipe].inp:
				if int(m.inb.get(k, 0)) < int(recipes[m.recipe].inp[k]): need.append(String(Items.def(k).name).to_lower())
			return ["Waiting for " + " and ".join(need), ""]
		if n.sat < 0.98: return ["Running slow: %d%% of the power it wants" % int(n.sat * 100.0), "bad"]
		return ["Working", "good"] if m.running else ["Idle", ""]
	if m.type == "depot": return defence.depot_state(m)
	if m.type == "bin": return ["%d of %d kg" % [int(round(m.inv.weight())), int(m.inv.capacity)], ""]
	if m.type == "pole":
		var n = net_of(m)
		return ["Dead wire", "bad"] if n == null or n.supply <= 0.0 else ["%.1f kW made  ·  %.1f kW wanted" % [n.supply, n.demand], "good" if n.sat >= 0.98 else "bad"]
	return ["", ""]

func _has_fuel(m: M) -> bool:
	for s in m.inv.stacks:
		if String(s.id) in m.def.fuels: return true
	return false

## burn the next thing in the box; false when it is empty
func refuel(m: M) -> bool:
	for s in m.inv.stacks:
		if String(s.id) in m.def.fuels:
			var id := String(s.id)
			m.inv.remove_uid(int(s.uid), 1)
			m.fuel += float(Items.def(id).get("fuel", 4.0)) * FUEL_KJ
			if id == "gas_can":
				var keep: float = m.inv.capacity; m.inv.capacity = INF; m.inv.add("gas_can_empty", 1); m.inv.capacity = keep
			return true
	return false

# ------------------------------------------------------------------ noise, wear, fire, the dead
func _slow(dt: float) -> void:
	_svc_t += dt
	var h := 0.0
	var rain: float = build.raining() if build != null else 0.0
	for m in works:
		if m.running or m.gives > 0.05:
			h += float(m.def.heat)
			if float(m.def.wear) > 0.0 and m.wear < 1.0:
				m.wear += dt * float(m.def.wear) / SERVICE
				if m.wear >= 1.0:
					m.wear = 1.0
					models.sound("clank", m.centre() + Vector3(0, 1, 0))
					if m.vis != null: m.vis.seize()
					_tell("worn%d" % m.id, "The %s has shaken itself loose. It wants mending." % m.name.to_lower(), "bad")
		if m.fire > 0.0: _burn(m, dt, rain)
	_heat += (h - _heat) * minf(1.0, dt * 0.25)
	if _svc_t >= 1.0:
		_svc_t = 0.0; _each_second()

func _burn(m: M, dt: float, rain: float) -> void:
	m.fire -= dt * (1.0 + rain * 5.0)
	m.hp -= dt * 5.0
	if m.hp <= 0.0: _wreck(m)
	elif m.fire <= 0.0: m.fire = 0.0

func _each_second() -> void:
	var zs = game.zombies
	if zs == null: return
	_noise_t -= 1.0
	if _noise_t <= 0.0 and not quiet:
		_noise_t = NOISE_EVERY
		for s in sites(): zs.noise(s.at, s.r)
	# the dead that have come for the noise lay into whatever is making it
	for k in mini(8, works.size()):
		_nudge = (_nudge + 1) % works.size()
		var m: M = works[_nudge]
		if (m.running or m.gives > 0.05) and float(m.def.noise) > 0.0: _set_upon(m)
	var town = U.mod(game, "sys_town")
	if town != null and town.hub() != null:
		var near := 0.0
		for m in works:
			if (m.running or m.gives > 0.05) and town.near_town(m.cx, m.cz): near += float(m.def.heat)
		if near > 0.0: town.combat_heat = maxf(town.combat_heat, minf(45.0, near))
		_work_for_mechanic(town)

## running machines within 14 m of each other are heard as one place
func sites() -> Array:
	var out: Array = []
	for m in works:
		var r := float(m.def.noise)
		if r <= 0.0 or not (m.running or m.gives > 0.05): continue
		r *= lerpf(0.6, 1.0, clampf(m.work if m.running else m.gives / maxf(1.0, float(m.def.supply)), 0.0, 1.0))
		var into = null
		for s in out:
			if s.at.distance_squared_to(m.centre()) < 196.0: into = s; break
		if into == null: out.append({"at": m.centre(), "r": r})
		else:
			var a: float = maxf(into.r, r); var b: float = minf(into.r, r)
			if r > into.r: into.at = m.centre()
			into.r = minf(110.0, a + b * 0.22)
	return out

func _set_upon(m: M) -> void:
	var zs = game.zombies
	var h := D.half(m.type, m.rot) + Vector2(1.1, 1.1)
	for ix in range(int(floor(m.cx - h.x)), int(floor(m.cx + h.x)) + 1):
		for iz in range(int(floor(m.cz - h.y)), int(floor(m.cz + h.y)) + 1):
			var cell = zs._grid.get((ix + 1000) * 4096 + iz + 1000)
			if cell == null: continue
			for z in cell:
				var s := String(z.state)
				if s in ["investigate", "search", "idle", "wander"] and absf(z.pos.y - m.y) < 2.5:
					zs._set_state(z, zs.S_BASH); z.bash_ref = m.ref; z.after = zs.S_INVESTIGATE
					z.target = m.centre()

## the settlement's mechanic sees to machines when nothing of the town's own is worse off. What he mends goes into
## M.ref.hp, which stands for the machine's condition as a whole (damage and wear both).
func condition(m: M) -> float: return minf(m.hp / m.max_hp, 1.0 - m.wear * 0.9)

func _work_for_mechanic(town) -> void:
	var held = town._repair_ref
	if held is Dictionary and String(held.get("kind", "")) == "auto" and not held.destroyed:
		var m = _by_id.get(int(held.id))
		if m != null:
			var gain: float = float(held.hp) / m.max_hp - float(held.get("was", held.hp)) / m.max_hp
			if gain > 0.0:
				m.wear = maxf(0.0, m.wear - gain); repair_some(m, gain * m.max_hp)
	if not town.repair_target.is_empty() and not String(town.repair_target.key).begins_with("a"): return
	var worst := 0.75; var pick = null
	for m in works:
		var k := condition(m)
		if k < worst and m.fire <= 0.0 and town.near_town(m.cx, m.cz) and not town.goals.bad("a%d" % m.id): worst = k; pick = m
	if pick == null:
		if String(town.repair_target.get("key", "")).begins_with("a"): town.repair_target = {}; town._repair_ref = null
		return
	var h := D.half(pick.type, pick.rot); var r := maxf(h.x, h.y)
	pick.ref.hp = condition(pick) * pick.max_hp; pick.ref["was"] = pick.ref.hp
	town._repair_ref = pick.ref
	town.repair_target = {"key": "a%d" % pick.id, "at": pick.centre(), "what": pick.name.to_lower(), "reach": [r + 0.4, r + 1.0, r + 1.6]}

func damage(m: M, dmg: float) -> void:
	if m.destroyed or dmg <= 0.0: return
	var before := m.hp
	m.hp -= dmg
	var pos := m.centre() + Vector3(0, 1.0, 0)
	if _bang <= 0.0 and game.player != null and pos.distance_squared_to(game.player.pos) < 3600.0:
		_bang = 0.12
		Sfx.play("hit_metal" if not m.belt else "hit_wood", {"pos": pos})
	if m.vis != null: m.vis.hurt()
	if before >= m.max_hp * 0.5 and m.hp < m.max_hp * 0.5 and m.hp > 0.0: _tell("half%d" % m.id, "The dead are at the %s." % m.name.to_lower(), "bad")
	# hot things catch: a petrol tank, a firebox, a furnace
	if m.hp > 0.0 and m.hp < m.max_hp * 0.4 and m.fire <= 0.0 and m.type in ["generator", "boiler", "cupola"] and randf() < 0.25: ignite(m)
	if m.hp <= 0.0: _wreck(m)

func ignite(m: M) -> void:
	if m.fire > 0.0 or m.destroyed: return
	m.fire = 45.0
	Sfx.play("fire_ignite", {"pos": m.centre() + Vector3(0, 1, 0)})
	_tell("fire%d" % m.id, "The %s has caught fire." % m.name.to_lower(), "bad")

func _wreck(m: M) -> void:
	var pos := m.centre()
	var had := contents(m)
	var blast: bool = m.type in ["generator", "boiler"] and (m.fuel > 0.0 or m.fire > 0.0)
	# a third of what it was built from lies about in the wreckage
	for k in m.def.cost:
		var n := int(int(m.def.cost[k]) / 3.0)
		if n > 0 and k != "rifle": had.add(String(k), n)
	models.wreck(m, blast)
	remove(m)
	if not had.stacks.is_empty(): game.world.drop_items(pos + Vector3(0, 0.1, 0), had, "Wreckage")
	if blast:
		game.make_noise(pos, 70.0)
		var d: float = pos.distance_to(game.player.pos)
		if d < 6.0: game.hurt_player("torso", "burn", (1.0 - d / 6.0) * 30.0 + 4.0, pos, "The %s goes up." % m.name.to_lower())
		if game.zombies != null:
			for z in game.zombies._active.duplicate():
				if String(z.state) != "dead" and z.pos.distance_squared_to(pos) < 30.0: game.zombies.damage(z, 90.0, z.pos - pos, {"knock": 3.5, "by_player": false})
	if game.state == "play": game.hud.notify("The %s has been destroyed." % m.name.to_lower(), "bad")

func _tell(key: String, text: String, kind := "") -> void:
	if game.state != "play" or float(_warned.get(key, -999.0)) > clock - 40.0: return
	_warned[key] = clock
	game.hud.notify(text, kind)

## everything a machine holds
func contents(m: M) -> Inventory:
	var out := Inventory.new()
	for k in m.inb: out.add(k, int(m.inb[k]))
	for k in m.outb: out.add(k, int(m.outb[k]))
	if m.held != "": out.add(m.held, 1)
	for id in m.ids: out.add(String(id), 1)
	if m.inv != null:
		for s in m.inv.stacks: out.stacks.append(s)
		m.inv.stacks = []
	m.inb = {}; m.outb = {}; m.out_n = 0; m.held = ""; m.ids = []; m.ps = []; m.at = []
	return out

# ------------------------------------------------------------------ mending and taking down
func refund_of(m: M) -> Dictionary:
	var out := {}
	for k in m.def.cost:
		var n := int(ceil(int(m.def.cost[k]) * 0.75 * clampf(m.hp / m.max_hp, 0.3, 1.0)))
		if n > 0: out[k] = n
	return out

func dismantle(m: M) -> bool:
	if m.destroyed: return false
	var spill := contents(m)
	var pl = game.player
	var got := {} if free_build else refund_of(m)
	for k in got:
		var n := int(got[k])
		var take := clampi(int(floor((pl.capacity() * 1.8 - pl.weight()) / maxf(0.001, float(Items.def(k).weight)))), 0, n)
		if take > 0: pl.inv.add(k, take)
		if take < n: spill.add(k, n - take)
	var pos := m.centre()
	var nm := m.name.to_lower()
	models.taken_down(m)
	remove(m)
	Sfx.play("deconstruct", {"pos": pos + Vector3(0, 1, 0)})
	if not spill.stacks.is_empty(): game.world.drop_items(pos + Vector3(0, 0.05, 0), spill, m.name)
	if not m.belt: game.hud.notify("Took down the %s.%s%s" % [nm, " Recovered " + U.cost_text(got) + "." if not got.is_empty() else "", " The rest is on the ground." if not spill.stacks.is_empty() else ""], "")
	return true

func needs_mending(m: M) -> bool: return m.hp < m.max_hp - 1.0 or m.wear > 0.35 or m.fire > 0.0

func repair_cost(m: M) -> Dictionary:
	var bad := maxf(1.0 - m.hp / m.max_hp, m.wear * 0.5)
	return {"scrap_metal": maxi(1, int(ceil(bad * (6.0 if m.max_hp > 450.0 else 3.0))))} if not m.belt else {"nails": 2}

func repair(m: M) -> void:
	if m.fire > 0.0:
		game.start_action("Beating the fire out…", 2.2, func() -> void:
			if m.destroyed: return
			m.fire = 0.0; Sfx.play("splash", {"pos": m.centre(), "volume": 0.5})
			game.hud.notify("The fire is out.", "good"), true)
		return
	var cost := repair_cost(m)
	if not free_build and not U.has_all(game.player.inv, cost):
		game.hud.notify("Mending it needs %s." % U.cost_text(cost), "bad"); Sfx.play("ui_error")
		return
	var pos: Vector3 = game.player.pos + game.player.forward() * 1.1 + Vector3(0, 1, 0)
	Sfx.play("hit_metal", {"pos": pos, "volume": 0.6})
	var quick := 0.6 if game.player.inv.has_tool("wrench") or game.player.inv.count("wrench") > 0 else 1.0
	game.start_action("Mending the %s…" % m.name.to_lower(), 4.0 * quick * (1.0 - game.player.level("engineering") * 0.05), func() -> void:
		if m.destroyed or (not free_build and not U.take_all(game.player.inv, cost)): return
		repair_some(m, m.max_hp * 0.6); m.wear = 0.0
		models.sound("clank", pos)
		if game.get("fx") != null: game.fx.sparks(pos, Vector3.UP)
		game.make_noise(game.player.pos, 12.0)
		game.player.gain_xp("engineering", 6.0, game.game_min), true)

func repair_some(m: M, hp: float) -> void:
	m.hp = minf(m.max_hp, m.hp + hp)
	if m.vis != null: m.vis.mended()

# ------------------------------------------------------------------ which line runs into what
func _relink() -> void:
	_links = false
	var fed := {}                       # tile -> directions things arrive from
	for b in belts:
		var to: Vector2i = b.tiles[0] + b.dir
		if not fed.has(to): fed[to] = []
		fed[to].append(b.dir)
	for m in works:
		if m.type in ["splitter", "merger"]:
			for d in ([m.dir, Vector2i(-m.dir.y, m.dir.x), Vector2i(m.dir.y, -m.dir.x)] if m.type == "splitter" else [m.dir]):
				var t: Vector2i = m.tiles[0] + d
				if not fed.has(t): fed[t] = []
				fed[t].append(d)
		else:
			for col in m.def.out:
				var t: Vector2i = D.port_tile(m.type, Vector2(m.cx, m.cz), m.rot, int(col), true) + m.dir
				if not fed.has(t): fed[t] = []
				fed[t].append(m.dir)
	for b in belts:
		var was: Vector2i = b.din
		var by: Array = fed.get(b.tiles[0], [])
		var want: Vector2i = b.dir
		if not b.dir in by:
			var sides := by.filter(func(d) -> bool: return d != -b.dir)
			if not sides.is_empty() and absf(b.h1 - b.h0) < 0.13: want = sides[0] if not was in sides else was
		if want != was:
			b.din = want
			for x in b.boxes:
				if build != null: build._remove_box(x)
			b.boxes.clear(); _belt_boxes(b)
	lines.relink()

# ------------------------------------------------------------------ looking at things
func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	_aim = null
	if placer.active: return {}
	var hit: Dictionary = WorldData.raycast(eye, fwd, reach + 0.5)
	if hit.obj is WorldData.Box and hit.obj.ref is Dictionary and String(hit.obj.ref.get("kind", "")) == "auto" and float(hit.t) < reach:
		_aim = _by_id.get(int(hit.obj.ref.id))
		if _aim != null: return _prompt(_aim, float(hit.t))
	for m in works:                       # a stretch of fence that hangs open has nothing solid to look at
		if m.type == "fence" and not m.on:
			var q := Vector2(m.cx - eye.x, m.cz - eye.z)
			if q.length_squared() < 5.0 and q.normalized().dot(Vector2(fwd.x, fwd.z).normalized()) > 0.8:
				var f: M = m
				return {"t": minf(reach - 0.05, q.length()), "prompt": "[E]  Hook the wires back up", "act": func() -> void: swing_fence(f)}
	return prospect.interact(eye, fwd, reach, wall_t)

func _prompt(m: M, t: float) -> Dictionary:
	if m.destroyed: return {}
	var st := status(m)
	var out := {"t": t, "title": m.name, "note": String(st[0]), "key": "auto%d" % m.id}
	var acts := _acts(m)
	if m.belt and not m.ids.is_empty(): out.note = "[%s]  take from it" % Settings.key_name("reload")
	out["prompt"] = "[E]  " + String(acts[0].label) if not acts[0].has("none") else m.name; out["act"] = acts[0].act
	if acts.size() > 1: out["actions"] = acts
	return out

## what can be done with a machine, the plain thing first
func _acts(m: M) -> Array:
	var tool = game.player.equipped_stack()
	var tl = Items.def(String(tool.id)).get("tools") if tool != null else null
	var handy: bool = tl != null and ("hammer" in tl or "wrench" in tl)
	var inv: Inventory = game.player.inv
	var out: Array = []
	if m.fire > 0.0: out.append({"label": "Beat out the fire", "act": func() -> void: repair(m)})
	var mend := {}
	if m.fire <= 0.0 and needs_mending(m):
		var cost := repair_cost(m)
		mend = {"label": "Mend it", "sub": "%d%% sound  ·  %s" % [int(round(minf(m.hp / m.max_hp, 1.0 - m.wear) * 100.0)), U.cost_text(cost)], "off": "" if free_build or U.has_all(inv, cost) else "Needs %s" % U.cost_text(cost), "act": func() -> void: repair(m)}
		if handy or m.wear >= 1.0: out.append(mend); mend = {}
	if m.belt:
		out.append({"label": "Climb over", "act": func() -> void: climb(m)})
		if not m.ids.is_empty(): out.append({"label": "Take %s off the line" % String(Items.def(String(m.ids[0])).name).to_lower(), "act": func() -> void: _aim = m; take_from_line()})
	elif m.type == "fence":
		out.append({"label": "Unhook the wires" if m.on else "Hook the wires back up", "act": func() -> void: swing_fence(m)})
	elif m.type in ["splitter", "merger"]:
		if out.is_empty(): out.append({"label": "Leave it be", "none": true, "act": func() -> void: pass})
	else:
		out.append({"label": "Look it over", "act": func() -> void: ui.open_machine(m)})
		if m.out_n > 0: out.append({"label": "Take what it has made", "sub": _tally(m.outb), "act": func() -> void: ui.take(m)})
		if m.def.has("fuels"):
			for id in m.def.fuels:
				var n := inv.count(id)
				if n > 0: out.append({"label": "Put %s in" % String(Items.def(id).name).to_lower(), "sub": "You carry %d" % n, "act": func() -> void: ui.give(m, id, 1 if id == "gas_can" else n)}); break
		if m.type == "turret" and inv.count("ammo_rifle") > 0: out.append({"label": "Load it", "sub": "You carry %d rounds" % inv.count("ammo_rifle"), "act": func() -> void: ui.give(m, "ammo_rifle", inv.count("ammo_rifle"))})
		if m.recipe != "":
			var got := {}
			for k in recipes[m.recipe].inp:
				if inv.count(k) > 0 and accepts(m, k): got[k] = inv.count(k)
			if not got.is_empty(): out.append({"label": "Feed it by hand", "sub": _tally(got), "act": func() -> void:
				for k in got: ui.give(m, k, int(got[k]))})
		if float(m.def.draw) > 0.0 or m.def.has("fuels") or m.type in ["rig", "beam_rig"]:
			out.append({"label": "Switch it off" if m.on else "Switch it on", "act": func() -> void: switch(m)})
	if not mend.is_empty(): out.append(mend)
	if not m.belt: out.append({"label": "Take it down", "sub": "Gives back " + U.cost_text(refund_of(m)), "act": func() -> void: _ask_down(m)})
	return out

func _tally(d: Dictionary) -> String:
	var a: Array = []
	for k in d: a.append("%d %s" % [int(d[k]), String(Items.def(k).name).to_lower()])
	return ", ".join(a)

func switch(m: M) -> void:
	m.on = not m.on; Sfx.play("power_on" if m.on else "power_off", {"pos": m.centre()})

func _ask_down(m: M) -> void:
	game.start_action("Taking down the %s…" % m.name.to_lower(), 2.0, func() -> void: dismantle(m), true)

## the first thing within reach on the line in front of you
func take_from_line() -> bool:
	if _aim == null or _aim.destroyed or not _aim.belt or _aim.ids.is_empty(): return false
	var id := String(_aim.ids[0])
	_aim.ids.remove_at(0); _aim.ps.remove_at(0); _aim.at.remove_at(0)
	game.player.inv.add(id, 1)
	Sfx.play("pickup", {"volume": 0.6})
	game.hud.notify("+1 %s" % String(Items.def(id).name), "")
	return true

## over a waist-high line: a hand on the rail and across, if there is ground to land on
func climb(m: M) -> void:
	if not _climb.is_empty() or m.destroyed: return
	var p: Vector3 = game.player.pos
	var along := Vector3(m.dir.x, 0, m.dir.y); var side := Vector3(-along.z, 0, along.x)
	if m.din != m.dir:
		var f: Vector3 = game.player.forward(); f.y = 0.0
		side = Vector3(signf(f.x), 0, 0) if absf(f.x) > absf(f.z) else Vector3(0, 0, signf(f.z))
	var rel := p - Vector3(m.cx, p.y, m.cz)
	var s := -1.0 if rel.dot(side) > 0.0 else 1.0
	for off in [0.0, 0.45, -0.45]:
		var to := Vector3(m.cx, 0, m.cz) + side * s * ((0.47 if m.din == m.dir else 0.98) + 0.36) + (along * clampf(rel.dot(along) + off, -1.0, 1.0) if m.din == m.dir else Vector3.ZERO)
		to.y = WorldData.ground_y(to.x, to.z, maxf(m.h0, m.h1) + 0.1)
		var r: Dictionary = WorldData.resolve(to, 0.32, 1.8)
		if r.jam or Vector2(r.pos.x - to.x, r.pos.z - to.z).length() > 0.12 or absf(to.y - p.y) > 1.6 or WorldData.water_depth(to.x, to.z) > 0.3: continue
		_climb = {"a": p, "b": Vector3(r.pos.x, to.y, r.pos.z), "t": 0.0, "top": maxf(m.h0, m.h1) + 0.12}
		Sfx.play("footstep_wood", {"volume": 0.8})
		return
	game.hud.notify("There is no room to land on the other side.", "")

func _climbing(dt: float) -> void:
	_climb.t = minf(1.0, float(_climb.t) + dt / 0.75)
	var t: float = _climb.t
	var a: Vector3 = _climb.a; var b: Vector3 = _climb.b
	var q := a.lerp(b, smoothstep(0.1, 0.95, t))
	var base := lerpf(a.y, b.y, t)
	q.y = lerpf(base, maxf(base, float(_climb.top)), sin(PI * smoothstep(0.0, 1.0, t)) )
	var p = game.player
	p.pos = q; p.vel = Vector3.ZERO; p.fall_vel = 0.0; p.on_ground = true
	game.cam.position = p.eye()
	if t >= 1.0:
		p.pos = b; p._stand_y = b.y; _climb = {}
		Sfx.play("footstep_grass")

func mod_melee(eye: Vector3, flat: Vector3, reach: float, dmg: float, w) -> bool:
	return prospect.struck(eye, flat, reach, dmg, w)

func mod_use(stack: Dictionary, def: Dictionary) -> bool:
	# fuel or rounds used from the hotbar on the machine in front of you
	if _aim == null or _aim.destroyed or _aim.belt: return false
	if String(stack.id) == "gas_can" and _aim.type == "generator":
		ui.give(_aim, "gas_can", 1); return true
	return false
