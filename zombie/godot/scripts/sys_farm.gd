extends Node
## Farm plots, the chicken coop and fishing.
##
## Plots and coops are ordinary building pieces: they go up from the build plan (B, Survival tab) with its grid, ghost and
## rules, and come down or burn like any other piece. This module looks after what lives in them.
##   In play: look at a plot, E does whatever it needs most (plant, harvest, weed, water, feed); R turns to another
##   packet of seed; seeds, fertilizer from the hotbar also work on the plot you look at.
##
## For other systems:
##   plots                                 [{pos, crop, growth 0..1, water 0..1, fert days, weeds 0..1, health 0..1, dead}, ...]
##   plant(plot, crop) -> bool             sow it (takes nothing from anyone's pack)
##   tend(plot)                            weed it and water it
##   harvest(plot) -> {item: n}            what it gave; the plot is empty after
##   water_area(at, radius)                a sprinkler: every plot in reach is soaked
##   plot_at(pos)                          the plot at a point, or null

const U := preload("res://scripts/sys_util.gd")
const Crops := preload("res://scripts/farm_crops.gd")
const Coops := preload("res://scripts/farm_coop.gd")
const Fishing := preload("res://scripts/farm_fishing.gd")

const SOIL_Y := 0.345
const TOP := 0.33
const STAGE_AT := [0.0, 0.18, 0.52, 1.0]
const SEE := 95.0

signal harvested(plot, items)

var game
var build
var plots: Array = []
var defs: Dictionary = {}             # data/crops.json
var coops
var fishing
var rng := RandomNumberGenerator.new()
var _tiles: Dictionary = {}           # Vector2i -> plot
var _last_min := -1.0
var _trample_t := 0.0
var _draw_i := 0
var _warned := -999.0
var _seed := ""                       # the packet in hand
var _aim = null
var _hist: Array = []
var _saved: Array = []

func _ready() -> void:
	rng.randomize()
	var c = World.read_json("res://data/crops.json")
	if c is Dictionary: defs = c
	build = U.mod(game, "sys_build")
	coops = Coops.new(); coops.name = "Coops"; coops.farm = self; add_child(coops)
	fishing = Fishing.new(); fishing.name = "Fishing"; fishing.farm = self; add_child(fishing)
	if build == null: return
	# the build plan leaves these two out until there is something to run them: that is here
	var f = World.read_json("res://data/factory.json")
	if f is Dictionary:
		for id in ["farm_plot", "chicken_coop"]:
			if not build.defs.has(id) and f.get("pieces", {}).has(id):
				build.defs[id] = f.pieces[id]
	coops.register(build)
	build.piece_placed.connect(_on_placed)
	build.piece_removed.connect(_on_removed)

# ------------------------------------------------------------------ game hooks
func mod_started(new_game: bool) -> void:
	if new_game:
		for p in plots.duplicate(): _drop(p)
		_seed = ""
	fishing.stop()
	_last_min = game.game_min; _saved = []; _warned = -999.0
	for p in plots: _show(p, true)

func mod_process(dt: float, _dt_min: float, ui_open: bool) -> void:
	if _last_min < 0.0 or game.game_min < _last_min: _last_min = game.game_min
	var h: float = (game.game_min - _last_min) / 60.0
	if h >= 0.05:
		_last_min = game.game_min
		while h > 0.0:
			grow(minf(h, 0.5)); h -= 0.5
	_trample_t -= dt
	if _trample_t <= 0.0:
		_trample_t = 0.4; _trample()
	# one plot's looks a frame
	if not plots.is_empty():
		_draw_i = (_draw_i + 1) % plots.size(); _show(plots[_draw_i])
	coops.tick(dt)
	fishing.tick(dt, ui_open)

func mod_save() -> Variant:
	var rows: Array = []
	for p in plots:
		rows.append([p.tx, p.tz, p.crop, p.growth, p.water, p.fert, p.weeds, p.health, p.dead])
	return {"plots": rows, "seed": _seed}

## the building module has put the pieces back already: fill them
func mod_load(d) -> void:
	if not (d is Dictionary): return
	_seed = String(d.get("seed", ""))
	for r in d.get("plots", []):
		var p = _tiles.get(Vector2i(int(r[0]), int(r[1])))
		if p == null: continue
		p.crop = String(r[2]) if defs.has(String(r[2])) else ""
		p.growth = float(r[3]); p.water = float(r[4]); p.fert = float(r[5]); p.weeds = float(r[6]); p.health = float(r[7]); p.dead = bool(r[8])
		_show(p, true)

func mod_blocks_attack() -> bool: return fishing.busy()
func mod_blocks_control() -> bool: return false

func mod_input(ev: InputEvent) -> bool:
	if fishing.input(ev): return true
	if not (ev is InputEventKey or ev is InputEventMouseButton) or not ev.pressed or ev.is_echo(): return false
	if game.hud.is_open() or (build != null and build.placer.active): return false
	if Settings.is_action(ev, "rotate") and _aim != null and _aim.crop == "":
		var s := _seeds()
		if s.size() > 1:
			_seed = String(s[(s.find(_seed) + 1) % s.size()]); Sfx.play("ui_hover")
			return true
	return false

## seeds or fertilizer used from the hotbar or the pack on the plot in front of you
func mod_use(stack: Dictionary, def: Dictionary) -> bool:
	if def.has("tools") and "fishing" in def.tools:           # the rod goes in the hand, like a torch
		if fishing.busy(): fishing.stop()
		var p = game.player
		p.equipped = null if (p.equipped != null and int(p.equipped) == int(stack.uid)) else int(stack.uid)
		return true
	if _aim == null or game.action != null: return false
	if def.has("crop") and _aim.crop == "":
		_seed = String(stack.id); _do_plant(_aim); return true
	if String(stack.id) == "fertilizer" and _aim.crop != "" and not _aim.dead and _aim.growth < 1.0 and _aim.fert <= 0.0:
		_do_feed(_aim); return true
	return false

# ------------------------------------------------------------------ the pieces
func _on_placed(p: Dictionary) -> void:
	if String(p.station) == "coop": coops.add(p); build._paint_dirt(float(p.cx), float(p.cz), 1.8)
	if String(p.station) != "farm": return
	var at := Vector3(float(p.cx), float(p.y) + SOIL_Y, float(p.cz))
	build._add_floor(p, at.x - 0.98, at.z - 0.98, at.x + 0.98, at.z + 0.98, float(p.y) + TOP)
	# on a slope the frame goes on down to the lower ground
	var lo := float(p.y)
	for s in [[-0.95, -0.95], [0.95, -0.95], [-0.95, 0.95], [0.95, 0.95]]: lo = minf(lo, WorldData.ground_y(at.x + s[0], at.z + s[1], float(p.y) + 0.1))
	if float(p.y) - lo > 0.03:
		var hh := float(p.y) - lo + 0.12
		build._support(p.node, "farm_plot", Vector3(1.88, hh, 1.88), Vector3(at.x, float(p.y) - hh / 2.0 + 0.04, at.z))
	build._paint_dirt(at.x, at.z, 1.5)                    # no grass through the beds
	for m in p.model.find_children("*", "MeshInstance3D", true, false):       # our own earth and plants take the place of the model's
		var mat: Material = m.mesh.surface_get_material(0)
		if mat != null and (mat.resource_name.contains("soil") or mat.resource_name.contains("rock")): m.visible = false
	var q := {"id": int(p.id), "tx": int(p.tx), "tz": int(p.tz), "pos": at, "crop": "", "growth": 0.0, "water": 0.5, "fert": 0.0, "weeds": 0.0, "health": 1.0, "dead": false,
		"piece": p, "covered": false, "node": Node3D.new(), "turn": rng.randi() % 4, "stage": -1, "sig": ""}
	q.node.position = at; p.node.add_child(q.node)
	q["soil"] = _part(q.node, Crops.soil(), "res://shaders/crop_soil.gdshader", 95.0, false)
	q["plant"] = _part(q.node, null, "res://shaders/crop.gdshader", 95.0, true)
	q["weed"] = _part(q.node, Crops.weeds(), "res://shaders/crop.gdshader", 45.0, false)
	q.plant.material_override.set_shader_parameter("phase", float(q.id % 97))
	q.plant.rotation.y = q.turn * PI / 2.0; q.weed.rotation.y = q.turn * 1.7; q.weed.visible = false
	plots.append(q); _tiles[Vector2i(q.tx, q.tz)] = q
	_show(q, true)

func _part(holder: Node3D, mesh: Mesh, shader: String, far: float, shadow: bool) -> MeshInstance3D:
	var mi := MeshInstance3D.new(); mi.mesh = mesh
	var m := ShaderMaterial.new(); m.shader = load(shader); mi.material_override = m
	mi.visibility_range_end = far; mi.visibility_range_end_margin = 4.0
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_ON if shadow else GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	holder.add_child(mi)
	return mi

func _on_removed(p: Dictionary) -> void:
	if String(p.station) == "coop": coops.drop(p)
	for q in plots:
		if int(q.id) == int(p.id): _drop(q); return

func _drop(q: Dictionary) -> void:
	for i in range(plots.size() - 1, -1, -1):
		if is_same(plots[i], q): plots.remove_at(i)
	_tiles.erase(Vector2i(int(q.tx), int(q.tz)))
	if _aim != null and is_same(_aim, q): _aim = null
	q.piece = null

func plot_at(at: Vector3):
	var q = _tiles.get(Vector2i(int(floor(at.x / 2.0)), int(floor(at.z / 2.0))))
	return q if q != null and absf(at.y - q.pos.y) < 1.5 else null

# ------------------------------------------------------------------ growing
func _covered(q: Dictionary) -> bool:
	return build.under_roof(q.pos) or _indoors(q.pos)

func _indoors(at: Vector3) -> bool:
	for f in WorldData.floors:
		if int(f[5]) >= 0 and at.x > f[0] and at.x < f[2] and at.z > f[1] and at.z < f[3]: return true
	return false

func in_season(crop: String, covered := false) -> bool:
	if covered: return true
	for s in defs[crop].seasons:
		if int(s) == game.season(): return true
	return false

func warm(crop: String) -> bool: return crop == "cabbage" or game.ambient_temp() > 3.0

## h game hours go by for every plot
func grow(h: float) -> void:
	var rain: float = build.raining() if build != null else 0.0
	var skill: int = game.player.level("farming")
	var winter: bool = game.season() == 1
	for q in plots:
		q.covered = _covered(q)
		q.water = clampf(q.water + h * ((0.0 if q.covered else rain * 0.5) - 0.02), 0.0, 1.0)
		if not winter: q.weeds = minf(1.0, q.weeds + h / 24.0 * (0.05 + 0.22 * q.water) * (0.35 if q.crop == "" else 1.0))
		if q.crop == "" or q.dead: continue
		var awake: bool = in_season(q.crop, q.covered) and warm(q.crop)
		if q.water <= 0.05:
			if not awake: continue               # asleep in the ground until its season: that needs no water
			# no water: it stops, hangs its leaves, and in two days it is dead
			q.health -= h / 48.0
			if q.health <= 0.0: _die(q)
			continue
		q.health = minf(1.0, q.health + h / 30.0)
		if q.growth < 1.0 and awake:
			q.growth = minf(1.0, q.growth + h / (float(defs[q.crop].days) * 24.0) * (1.5 if q.fert > 0.0 else 1.0) * (1.0 + skill * 0.05) * (1.0 - 0.5 * smoothstep(0.35, 1.0, q.weeds)))
			if q.fert > 0.0: q.fert = maxf(0.0, q.fert - h / 24.0)

func _die(q: Dictionary) -> void:
	q.dead = true; q.health = 0.0
	if q.pos.distance_to(game.player.pos) < 60.0: game.hud.notify("The %s have died." % _name(q.crop).to_lower() if _many(q.crop) else "The %s has died." % _name(q.crop).to_lower(), "bad")

func _trample() -> void:
	if plots.is_empty() or game.zombies == null: return
	for z in game.zombies.list:
		if String(z.state) == "dead": continue
		var q = _tiles.get(Vector2i(int(floor(z.pos.x / 2.0)), int(floor(z.pos.z / 2.0))))
		if q != null: _tread(q, z.pos, 0.11, true)
	var P = game.player
	if P.sprinting and P.speed > 3.5:
		var q2 = plot_at(P.pos)
		if q2 != null: _tread(q2, P.pos, 0.05, false)

func _tread(q: Dictionary, at: Vector3, dmg: float, dead_feet: bool) -> void:
	if q.crop == "" or q.dead or absf(at.y - q.pos.y) > 0.8 or maxf(absf(at.x - q.pos.x), absf(at.z - q.pos.z)) > 0.95: return
	var tough := 1.6 if q.growth < 0.2 else 1.0
	q.health -= dmg * tough
	var near: float = game.player.pos.distance_to(q.pos)
	if near < 25.0: Sfx.play("footstep_grass", {"pos": q.pos, "pitch": 0.8})
	if q.health <= 0.0:
		q.dead = true; q.health = 0.0
		if near < 90.0: game.hud.notify("The %s in your plot were trampled flat." % _plural(q.crop), "bad")
	elif dead_feet and near < 90.0 and game.game_min - _warned > 60.0:
		_warned = game.game_min; game.hud.notify("The dead are walking through your crops!", "bad")

# ------------------------------------------------------------------ for the town, and for the player's own hands
func plant(q: Dictionary, crop: String) -> bool:
	if q.crop != "" or not defs.has(crop): return false
	q.crop = crop; q.growth = 0.0; q.health = 1.0; q.dead = false; q.weeds = minf(q.weeds, 0.15)
	_show(q, true)
	return true

func tend(q: Dictionary) -> void:
	q.weeds = 0.0; q.water = 1.0
	if q.dead: _clear(q)
	_show(q, true)

func harvest(q: Dictionary) -> Dictionary:
	if q.crop == "" or q.dead or q.growth < 1.0: return {}
	var c: Dictionary = defs[q.crop]; var out := {}
	var n := roundf(rng.randi_range(int(c.yield[0]), int(c.yield[1])) * (1.0 + game.player.level("farming") * 0.06) * (1.5 if q.fert > 0.0 else 1.0) * (0.5 + 0.5 * q.health))
	out[q.crop] = maxi(1, int(n))
	if rng.randf() < float(c.seedBack): out["seeds_" + q.crop] = rng.randi_range(1, 3)
	q.fert = 0.0
	_clear(q)
	harvested.emit(q, out)
	return out

func _clear(q: Dictionary) -> void:
	q.crop = ""; q.growth = 0.0; q.health = 1.0; q.dead = false
	_show(q, true)

func water_area(at: Vector3, r: float) -> void:
	for q in plots:
		if Vector2(q.pos.x - at.x, q.pos.z - at.z).length() < r: q.water = 1.0

# ------------------------------------------------------------------ what you see
func _show(q: Dictionary, now := false) -> void:
	if not is_instance_valid(q.node): return
	if not now and q.pos.distance_squared_to(game.player.pos) > SEE * SEE: return
	var st := -1
	if q.crop != "":
		st = 0
		for i in range(1, 4):
			if q.growth >= STAGE_AT[i] - 0.0001: st = i
	var part := 1.0
	if st >= 0 and st < 3: part = clampf((q.growth - STAGE_AT[st]) / (STAGE_AT[st + 1] - STAGE_AT[st]), 0.0, 1.0)
	var wilt: float = 1.0 if q.dead else (0.0 if q.health > 0.98 else (1.0 - q.health) * 0.75)
	var sig := "%s%d %d %d %d %d %d" % [q.crop, st, int(part * 25.0), int(wilt * 25.0), int(q.water * 25.0), int(q.weeds * 25.0), int(ceil(q.fert))]
	if sig == q.sig: return
	q.sig = sig
	q.plant.visible = st >= 0
	if st >= 0:
		q.plant.mesh = Crops.mesh(q.crop, st)
		var m: ShaderMaterial = q.plant.material_override
		m.set_shader_parameter("grow", lerpf(0.6, 1.0, part) if st < 3 else 1.0)
		m.set_shader_parameter("wilt", wilt)
		m.set_shader_parameter("dry", 0.0 if q.dead else smoothstep(0.22, 0.03, q.water))
	q.soil.material_override.set_shader_parameter("wet", q.water)
	q.soil.material_override.set_shader_parameter("rich", 1.0 if q.fert > 0.0 else 0.0)
	q.weed.visible = q.weeds > 0.2
	if q.weed.visible: q.weed.material_override.set_shader_parameter("grow", smoothstep(0.1, 1.0, q.weeds) * 1.1 + 0.1)

# ------------------------------------------------------------------ looking at a plot
func _name(crop: String) -> String: return String(Items.def(crop).name)
func _many(crop: String) -> bool: return crop in ["carrot", "potato", "tomato", "cabbage", "pumpkin"]
func _plural(crop: String) -> String:
	return {"carrot": "carrots", "potato": "potatoes", "tomato": "tomatoes", "cabbage": "cabbages", "pumpkin": "pumpkins"}.get(crop, _name(crop).to_lower())
func _title(crop: String) -> String: return _plural(crop).capitalize()

func _seeds() -> Array:
	var out: Array = []
	for s in game.player.inv.stacks:
		if Items.def(String(s.id)).has("crop") and not out.has(String(s.id)): out.append(String(s.id))
	return out

func _wet_word(w: float) -> String:
	return "bone dry" if w <= 0.05 else ("dry" if w < 0.3 else ("moist" if w < 0.75 else "wet"))

## "Carrots  ·  62%  ·  dry"
func status(q: Dictionary) -> String:
	if q.crop == "": return "Farm plot  ·  empty  ·  " + _wet_word(q.water)
	if q.dead: return _title(q.crop) + "  ·  dead"
	var s := "%s  ·  %s" % [_title(q.crop), "ripe" if q.growth >= 1.0 else "%d%%" % int(q.growth * 100.0)]
	if q.health < 0.6: s += "  ·  wilting" if q.water <= 0.05 else "  ·  trampled"
	if q.growth < 1.0:
		s += "  ·  " + _wet_word(q.water)
		if not in_season(q.crop, q.covered): s += "  ·  waiting for %s" % _next_season(q.crop)
		elif not warm(q.crop): s += "  ·  too cold to grow"
		elif q.fert > 0.0: s += "  ·  fed"
	return s

func _next_season(crop: String) -> String:
	for i in range(1, 4):
		var s: int = (game.season() + i) % 4
		for k in defs[crop].seasons:
			if int(k) == s: return ["autumn", "winter", "spring", "summer"][s]
	return "its season"

## where the water would come from: a bottle, or a rain collector close by
func _water_source(q: Dictionary):
	for id in ["dirty_water", "water_bottle"]:
		if game.player.inv.count(id) > 0: return id
	if build != null:
		var c = build.station_near(q.pos, 10.0, "rain")
		if c != null and not c.is_empty() and float(c.get("rain", 0.0)) >= 1.0: return c
	return null

func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	_aim = null
	var c: Dictionary = fishing.interact(eye, fwd, reach, wall_t)
	var c2: Dictionary = coops.interact(eye, fwd, reach, wall_t)
	if not c2.is_empty() and (c.is_empty() or float(c2.t) < float(c.t)): c = c2
	var P: Vector3 = game.player.pos; var tx := int(floor(P.x / 2.0)); var tz := int(floor(P.z / 2.0)); var bt := reach; var best = null
	for i in range(tx - 2, tx + 3):
		for j in range(tz - 2, tz + 3):
			var q = _tiles.get(Vector2i(i, j))
			if q == null: continue
			var tall: float = 0.12 if q.crop == "" else 0.25 + 0.55 * q.growth
			var t := U.ray_box(eye, fwd, q.pos - Vector3(0.98, SOIL_Y, 0.98), q.pos + Vector3(0.98, tall, 0.98), reach)
			if t < bt and t <= wall_t + 0.3: bt = t; best = q
	if best == null or (not c.is_empty() and float(c.t) < bt): return c
	if build != null and build._hammer_in_hand() and best.piece != null and float(best.piece.hp) < float(best.piece.max_hp) - 1.0: return c
	_aim = best
	var it := _offer(best); it["t"] = bt
	return it

func _offer(q: Dictionary) -> Dictionary:
	var inv = game.player.inv
	if q.crop == "":
		var s := _seeds()
		if s.is_empty():
			if q.weeds > 0.45: return {"prompt": "[E]  Pull the weeds  ·  " + status(q), "act": func() -> void: _do_weed(q)}
			return {"prompt": status(q) + "  ·  no seeds", "act": func() -> void: game.hud.notify("You have no seeds. Look in garages, sheds and stores.", "")}
		var es = game.player.equipped_stack()
		if es != null and Items.def(String(es.id)).has("crop"): _seed = String(es.id)
		if not s.has(_seed): _seed = String(s[0])
		var crop := String(Items.def(_seed).crop)
		var tip := "" if in_season(crop, q.covered) else "  ·  will wait for %s" % _next_season(crop)
		if s.size() > 1: tip += "  ·  %s for another seed" % Settings.key_name("rotate")
		return {"prompt": "[E]  Plant %s  ·  %d seeds%s" % [_plural(crop), inv.count(_seed), tip], "act": func() -> void: _do_plant(q)}
	if q.dead: return {"prompt": "[E]  Clear the plot  ·  " + status(q), "act": func() -> void: _do_clear(q)}
	if q.growth >= 1.0: return {"prompt": "[E]  Harvest  ·  " + status(q), "act": func() -> void: _do_harvest(q)}
	if q.weeds > 0.45: return {"prompt": "[E]  Pull the weeds  ·  " + status(q), "act": func() -> void: _do_weed(q)}
	var src = _water_source(q)
	if q.water < 0.3 and src != null: return {"prompt": "[E]  Water  ·  " + status(q), "act": func() -> void: _do_water(q)}
	if q.fert <= 0.0 and inv.count("fertilizer") > 0: return {"prompt": "[E]  Fertilise  ·  " + status(q), "act": func() -> void: _do_feed(q)}
	if q.water < 0.85 and src != null: return {"prompt": "[E]  Water  ·  " + status(q), "act": func() -> void: _do_water(q)}
	return {"prompt": status(q), "act": func() -> void: game.hud.notify("Growing. Rain waters it — or bring a bottle of water." if q.water < 0.85 else "Growing. Nothing to do here but wait.", "")}

func _still(q: Dictionary) -> bool: return q.piece != null and not q.piece.destroyed

func _do_plant(q: Dictionary) -> void:
	if game.action != null: return
	var sd := _seed; var crop := String(Items.def(sd).crop)
	game.start_action("Planting %s…" % _plural(crop), 2.0, func() -> void:
		if not _still(q) or q.crop != "" or game.player.inv.count(sd) < 1: return
		game.player.inv.remove(sd, 1); plant(q, crop); Sfx.play("search", {"pos": q.pos})
		game.player.gain_xp("farming", 2.0, game.game_min)
		if not in_season(crop, q.covered): game.hud.notify("%s won't grow outdoors in %s. The seed will wait for its season." % [_title(crop), String(game.season_name()).to_lower()], ""), true)

func _do_harvest(q: Dictionary) -> void:
	if game.action != null: return
	Sfx.play("search", {"pos": q.pos})
	game.start_action("Harvesting…", 2.0, func() -> void:
		if not _still(q): return
		var got := harvest(q)
		for id in got: game.give_or_drop(String(id), int(got[id]))
		if not got.is_empty(): game.player.gain_xp("farming", 8.0, game.game_min); Sfx.play("pickup"), true)

func _do_weed(q: Dictionary) -> void:
	if game.action != null: return
	Sfx.play("search", {"pos": q.pos, "pitch": 1.1})
	game.start_action("Pulling weeds…", 1.6, func() -> void:
		if not _still(q): return
		q.weeds = 0.0; _show(q, true); game.player.gain_xp("farming", 1.0, game.game_min)
		if rng.randf() < 0.5: game.give_or_drop("leaves", 1), true)

func _do_clear(q: Dictionary) -> void:
	if game.action != null: return
	Sfx.play("search", {"pos": q.pos, "pitch": 0.9})
	game.start_action("Clearing the plot…", 1.6, func() -> void:
		if not _still(q) or not q.dead: return
		_clear(q); q.weeds = 0.0; _show(q, true); game.give_or_drop("leaves", 2), true)

func _do_feed(q: Dictionary) -> void:
	if game.player.inv.count("fertilizer") < 1: return
	game.player.inv.remove("fertilizer", 1); q.fert = 3.0; _show(q, true)
	Sfx.play("search", {"pos": q.pos}); game.player.gain_xp("farming", 2.0, game.game_min)
	game.hud.notify("Fertilised: faster growth and a bigger harvest.", "good"); game.hud.refresh()

func _do_water(q: Dictionary) -> void:
	var src = _water_source(q)
	if src == null: return
	if src is Dictionary: src.rain = float(src.rain) - 1.0
	else:
		game.player.inv.remove(String(src), 1); game.player.inv.add("empty_bottle", 1)
	q.water = 1.0; _show(q, true)
	Sfx.play("splash", {"pos": q.pos, "volume": 0.6, "pitch": 1.2})
	game.hud.notify("Watered the plot from the rain collector." if src is Dictionary else "Watered the plot.", ""); game.hud.refresh()
