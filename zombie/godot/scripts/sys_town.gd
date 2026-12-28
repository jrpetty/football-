extends Node3D
## The settlement: the hall and the buildings round it, the people who live there, what they eat, where they sleep, the
## work they do, how content they are, the raids they draw, and the long road from Camp to City. Ported from src/town/town.ts
## and the people parts of src/game.ts. The pieces: town_build.gd (buildings), town_placer.gd (setting them down), residents.gd
## (people as bodies), town_goals.gd (what they ought to be doing), pathing.gd, people.gd (who they are), ui_town.gd.

const U := preload("res://scripts/sys_util.gd")
const P := preload("res://scripts/people.gd")
const Defs := preload("res://scripts/town_defs.gd")
const Pathing := preload("res://scripts/pathing.gd")
const RANGE := 70.0
const ARRIVALS := ["saw the smoke from your chimneys", "followed the lights", "were told there was food here", "walked for days to find people", "heard the bell from the ridge", "heard about you from a trader"]
const PRIORITY := {"guard": 3.0, "cook": 2.5, "farmer": 2.5, "medic": 2.0, "lumberjack": 1.0, "mechanic": 1.0}
## what a scavenger may bring home: [item, weight, fewest, most]
const RUN_LOOT := [["canned_beans", 6, 1, 3], ["canned_soup", 6, 1, 3], ["chips", 4, 1, 3], ["water_bottle", 6, 1, 3], ["chocolate", 3, 1, 2], ["scrap_metal", 8, 2, 6], ["nails", 7, 10, 30], ["plank", 5, 2, 7],
	["electronics", 5, 1, 4], ["rope", 3, 1, 1], ["rag", 5, 1, 3], ["bandage", 4, 1, 2], ["painkillers", 3, 1, 1], ["antibiotics", 1.5, 1, 1], ["battery", 3, 1, 3], ["sheet_metal", 2, 1, 2], ["duct_tape", 2, 1, 1],
	["ammo_9mm", 4, 6, 18], ["ammo_rifle", 1, 3, 8], ["seeds_potato", 2, 2, 6], ["seeds_carrot", 2, 2, 6], ["flour", 2, 1, 2], ["leather", 1, 1, 2]]

var game
var build                           # town_build.gd
var placer                          # town_placer.gd
var people                          # residents.gd
var goals                           # town_goals.gd
var ways                            # pathing.gd
var ui                              # ui_town.gd
var level := 0
var given := {}                     # brought towards the next level so far
var stats := {"residents": 0, "beds": 0, "food": 0, "water": 0.0, "defence": 0, "happiness": 0.0, "homeless": 0, "jobs": {}}
var attack_t := 0.0                 # game minutes the alarm still holds
var alarm_at := Vector3.ZERO
var raining := 0.0
var repair_target := {}
var log_lines: Array = []           # [day, hour, text, kind]: what has happened in town
var graves: Array = []              # {x, y, z, name, node, post}
var combat_heat := 0.0
var recipes: Array = []
var simulate := true                # tests stop the clockwork to look at one thing at a time
var _tick := 0.0
var _last_needs := -1
var _last_arrival := -1
var _last_stranger := 1
var _watch_t := 0.0
var _stat_t := 0.0
var _full_told := -1
var _wired := false
var _repair_ref = null
var _changed := false

func _ready() -> void:
	recipes = World.read_json("res://data/recipes.json")
	build = preload("res://scripts/town_build.gd").new(); build.game = game; build.town = self; build.name = "Buildings"; add_child(build)
	ways = Pathing.new(); ways.setup(game); ways.finish_sync()
	goals = preload("res://scripts/town_goals.gd").new(); goals.game = game; goals.town = self; goals.build = build
	people = preload("res://scripts/residents.gd").new(); people.game = game; people.town = self; people.goals = goals; people.ways = ways; people.name = "People"; add_child(people)
	goals.people = people
	placer = preload("res://scripts/town_placer.gd").new(); placer.game = game; placer.town = self; placer.build = build; placer.name = "Placer"; add_child(placer)
	ui = preload("res://scripts/ui_town.gd").new(); ui.game = game; ui.town = self; ui.name = "TownUi"; add_child(ui)
	build.placed.connect(func(_b) -> void: _world_changed())
	build.removed.connect(func(b) -> void:
		people.building_gone(b)
		for r in people.list:
			if r.home == int(b.id): r.home = -1
			if r.work == int(b.id): r.work = -1; r.task = {}
		_world_changed())
	var sb = U.mod(game, "sys_build")
	if sb != null:
		sb.piece_placed.connect(func(_p) -> void: _world_changed())
		sb.piece_removed.connect(func(_p) -> void: _world_changed())

func _exit_tree() -> void:
	_clear_graves()

func _world_changed() -> void:
	for b in build.list: b.erase("counter")
	_stat_t = 0.0; _changed = true

# ------------------------------------------------------------------ module hooks
func _small(n: Node) -> void:
	if n is CPUParticles3D and n.mesh != null and n.mesh.surface_get_material(0) is BaseMaterial3D: n.mesh.surface_get_material(0).billboard_keep_scale = true

func mod_started(new_game: bool) -> void:
	if not _wired and game.zombies != null:
		_wired = true
		game.zombies.structure_hit.connect(func(ref, dmg) -> void:
			if ref is Dictionary and String(ref.get("kind", "")) == "town": build.damage(ref, float(dmg)))
		game.zombies.horde_spawned.connect(_on_horde)
		# fx.gd's particle material lacks billboard_keep_scale: every spark and drop of blood shows as a square a metre
		# wide. Set here as each emitter is made; not needed any more once fx.gd sets it itself
		if game.get("fx") != null:
			for c in game.fx.get_children(): _small(c)
			game.fx.child_entered_tree.connect(_small)
	placer.stop()
	if new_game:
		people.clear(); build.clear(); _clear_graves()
		level = 0; given = {}; attack_t = 0.0; combat_heat = 0.0; log_lines.clear(); repair_target = {}
		_tick = 0.0; _last_needs = -1; _last_arrival = -1; _last_stranger = 1; _full_told = -1
		_strangers(5)
	_assign(); compute()

func mod_input(ev: InputEvent) -> bool:
	if placer.input(ev): return true
	if game.state != "play" or game.player.sleeping: return false
	if not ((ev is InputEventKey or ev is InputEventMouseButton) and ev.pressed and not ev.is_echo()): return false
	if is_town_key(ev):
		if game.hud.is_open():
			if game.hud.window_kind == "town":
				ui.close(); return true
			return false
		if Input.mouse_mode != Input.MOUSE_MODE_CAPTURED and ev is InputEventMouseButton: return false
		ui.open("town"); return true
	return false

## the Settlement window's key: the player's own binding once settings.gd has a "town" action, G until then
func is_town_key(ev: InputEvent) -> bool:
	if Settings.binds.has("town"): return Settings.is_action(ev, "town")
	return ev is InputEventKey and ev.physical_keycode == KEY_G

func town_key_name() -> String:
	return Settings.key_name("town") if Settings.binds.has("town") else "G"

func mod_blocks_attack() -> bool:
	return placer.active

func mod_process(dt: float, dt_min: float, ui_open: bool) -> void:
	var b = U.mod(game, "sys_build")
	raining = float(b.raining()) if b != null else 0.0
	if simulate: _clockwork(dt, dt_min)
	people.update(dt, dt_min)
	build.process(dt)
	placer.frame(dt, ui_open)
	ui.frame(dt, ui_open)

func mod_zombie_host(host: Dictionary) -> void:
	var h = build.hub()
	if h == null: return
	host["base_center"] = Vector3(float(h.cx), float(h.y), float(h.cz)); host["base_heat"] = heat()

func mod_save() -> Variant:
	var gr: Array = []
	for g in graves: gr.append([g.x, g.y, g.z, g.name, g.yaw])
	var loose: Array = []
	for r in people.list:
		if r.task.get("kind") == "haul" and r.task.get("cargo") != null: loose.append(r.task.cargo)
	return {"v": 1, "level": level, "given": given, "buildings": build.to_rows(), "people": people.to_rows(), "graves": gr, "cargo": loose, "log": log_lines, "needs": _last_needs, "arrival": _last_arrival,
		"stranger": _last_stranger, "attack": attack_t, "heat": combat_heat, "tick": _tick}

func mod_load(o) -> void:
	people.clear(); build.clear(); _clear_graves()
	if not (o is Dictionary): return
	level = int(o.get("level", 0)); given = {}
	for k in o.get("given", {}): given[k] = int(o.given[k])
	build.load_rows(o.get("buildings", []))
	ways.finish_sync()
	people.load_rows(o.get("people", []))
	for g in o.get("graves", []): _grave(Vector3(float(g[0]), float(g[1]), float(g[2])), String(g[3]), float(g[4]))
	log_lines = o.get("log", [])
	_last_needs = int(o.get("needs", -1)); _last_arrival = int(o.get("arrival", -1)); _last_stranger = int(o.get("stranger", 1))
	attack_t = float(o.get("attack", 0.0)); combat_heat = float(o.get("heat", 0.0)); _tick = float(o.get("tick", 0.0))
	for s in o.get("cargo", []):
		if s is Dictionary: deposit(String(s.id), int(s.n))
	_find_repair()

# ------------------------------------------------------------------ what the town has
func hub(): return build.hub()

func open_window() -> void:
	ui.open("town")

func near_town(x: float, z: float, r := RANGE) -> bool:
	var h = build.hub()
	return h != null and (x - float(h.cx)) * (x - float(h.cx)) + (z - float(h.cz)) * (z - float(h.cz)) < r * r

func _pieces() -> Array:
	var b = U.mod(game, "sys_build")
	return b.list if b != null else []

func bedroll(id: int):
	var b = U.mod(game, "sys_build")
	var p = b.piece_by_id(id) if b != null else null
	return p if p != null and String(p.station) == "bed" and not p.destroyed else null

## every place in town where goods are kept
func stores() -> Array:
	var out: Array = []
	for b in build.list:
		if b.type in ["storage", "mess_hall", "lumber_yard"]: out.append(b.inv)
	for p in _pieces():
		if p.has("inv") and String(p.station) == "crate" and near_town(float(p.cx), float(p.cz)): out.append(p.inv)
	return out

static func is_food(id: String) -> bool:
	var d := Items.def(id)
	return d.cat == "food" and id != "rotten_food" and not d.has("cookTo") and float(d.get("sick", 0.0)) <= 0.2 and float(d.get("hunger", 0.0)) > 0.0

func is_meal(id: String) -> bool:
	for r in recipes:
		if String(r.get("station", "")) in ["stove", "campfire"] and String(r.out[0]) == id: return is_food(id)
	return false

## remove one of the first thing that will do; its id, or ""
func take(invs: Array, pred: Callable) -> String:
	for inv in invs:
		for s in inv.stacks:
			if pred.call(String(s.id)):
				var id := String(s.id)
				inv.remove_uid(int(s.uid), 1)
				return id
	return ""

## put goods away: the workplace first, then the sheds and crates; what will not fit is left by the hall
func deposit(id: String, n: int, prefer = null) -> void:
	var left := n
	if prefer != null and prefer.has("inv"): left = prefer.inv.add(id, left)
	var food: bool = is_food(id) or Items.def(id).has("cookTo")
	for b in build.list:
		if left <= 0: return
		if b.type == "storage" or (food and b.type == "mess_hall"): left = b.inv.add(id, left)
	for p in _pieces():
		if left <= 0: return
		if p.has("inv") and String(p.station) == "crate" and near_town(float(p.cx), float(p.cz)): left = p.inv.add(id, left)
	if left > 0 and build.hub() != null:
		var inv := Inventory.new(); inv.add(id, left)
		var at: Vector3 = goals.front(build.hub(), 1.6, 2.4)
		game.world.drop_items(at, inv, "Supplies")

func compute() -> Dictionary:
	var folk: Array = people.residents()
	var beds := 0; var food := 0; var water := 0.0; var defence := 0
	for b in build.list:
		beds += int(b.def.get("beds", 0))
		if b.has("water"): water += float(b.water) / 4.0
		if b.type == "guard_post":
			for r in folk:
				if r.work == int(b.id): defence += 1; break
	for inv in stores():
		for s in inv.stacks:
			if is_food(String(s.id)): food += int(s.n)
			elif String(s.id) == "water_bottle": water += int(s.n)
	if build.hub() != null:
		for p in _pieces():
			if String(p.station) == "bed" and near_town(float(p.cx), float(p.cz), 45.0): beds += 1
			elif String(p.pkind) == "tower" and near_town(float(p.cx), float(p.cz)): defence += 1
	var happy := 0.0; var homeless := 0; var jobs := {}
	for r in folk:
		happy += r.happy
		if r.order in ["work", "guard"]:
			if r.home == -1: homeless += 1
			jobs[r.job] = int(jobs.get(r.job, 0)) + 1
	stats = {"residents": folk.size(), "beds": beds, "food": food, "water": water, "defence": defence, "happiness": happy / folk.size() if not folk.is_empty() else 0.0, "homeless": homeless, "jobs": jobs}
	return stats

func heat() -> float:
	var h := combat_heat
	for b in build.list:
		if b.staffed: h += float(b.def.get("heat", 0.0))
		if b.has("pit") and b.pit.fire.lit: h += 1.0
	h += people.residents().size() * 1.2
	return h

func heat_event(v: float) -> void:
	combat_heat = minf(60.0, combat_heat + v)

func note(text: String, kind := "") -> void:
	log_lines.push_front([game.day(), game.hours(), text, kind])
	if log_lines.size() > 40: log_lines.resize(40)
	game.hud.notify(text, kind)

# ------------------------------------------------------------------ the clockwork
func _clockwork(dt: float, dt_min: float) -> void:
	combat_heat = maxf(0.0, combat_heat - dt * 0.5)
	attack_t = maxf(0.0, attack_t - dt_min)
	_stat_t -= dt
	if _changed: _changed = false; _assign(); _find_repair()      # something was built or lost: homes and posts are shared out again
	if _stat_t <= 0.0: _stat_t = 1.0; compute()
	if game.day() >= _last_stranger + 3:
		_last_stranger = game.day()
		if _stranger_count() < 4: _strangers(1)
	if build.hub() == null: return
	_watch_t -= dt
	if _watch_t <= 0.0:
		_watch_t = 1.5
		_keep_watch()
		_evening()
	_tick += dt_min
	if _tick >= 30.0:
		var n := int(_tick / 30.0); _tick -= n * 30.0
		for i in mini(n, 4): _half_hour()
	var h: float = game.hours()
	if h >= 18.0 and game.day() > _last_needs: _last_needs = game.day(); _daily_needs()
	if h >= 9.0 and h < 18.0 and game.day() > _last_arrival: _last_arrival = game.day(); arrivals()

func _keep_watch() -> void:
	var h = build.hub()
	var hx := float(h.cx); var hz := float(h.cz)
	for z in game.zombies._active:
		if z.state == &"dead" or z.state == &"dormant" or z.gone or z.frozen: continue
		if (z.pos.x - hx) * (z.pos.x - hx) + (z.pos.z - hz) * (z.pos.z - hz) < 28.0 * 28.0:
			if people.residents().size() > 0: alarm(z.pos)
			return

func alarm(at: Vector3) -> void:
	var h = build.hub()
	if h == null or not near_town(at.x, at.z, 60.0): return
	if attack_t <= 0.0:
		note("The bell is ringing: the dead are in town.", "bad")
		var bell := Vector3(float(h.cx), float(h.y) + 2.2, float(h.cz))
		for i in 3:
			get_tree().create_timer(0.55 * i).timeout.connect(func() -> void: Sfx.play("hit_metal", {"pos": bell, "pitch": 0.55, "volume": 1.0}))
	alarm_at = at; attack_t = 40.0

func building_hit(b: Dictionary) -> void:
	if people.residents().size() > 0: alarm(Vector3(float(b.cx), float(b.y), float(b.cz)))

func _on_horde(n: int, to_base: bool) -> void:
	if not to_base or build.hub() == null: return
	var h = build.hub()
	var away := Vector2.ZERO
	if not game.zombies.hordes.is_empty():
		for z in game.zombies.list:
			if z.horde == game.zombies.hordes[-1].id: away = Vector2(z.pos.x - float(h.cx), z.pos.z - float(h.cz)); break
	var dir := compass(away.x, away.y)
	note("A horde of about %d is moving on the town from the %s." % [int(round(n / 5.0)) * 5, dir], "bad")

## at dusk someone lights the fire in front of the hall
func _evening() -> void:
	var h = build.hub()
	if not h.has("pit"): return
	var hr: float = game.hours(); var fire: Dictionary = h.pit.fire
	if hr >= 18.2 and hr < 23.0 and not fire.lit and raining < 0.4 and attack_t <= 0.0 and not people.folk().is_empty():
		for r in people.folk():
			if people.present(r) and r.pos.distance_squared_to(fire.pos) < 100.0:
				fire.fuel = maxf(float(fire.fuel), 60.0 * (23.6 - hr)); fire.lit = true
				Sfx.play("fire_ignite", {"pos": fire.pos})
				break

func evening_fire():
	var h = build.hub()
	if h != null and h.has("pit") and h.pit.fire.lit: return Vector3(float(h.pit.cx), float(h.y), float(h.pit.cz))
	for p in _pieces():
		if p.has("fire") and String(p.station) == "campfire" and p.fire.lit and near_town(float(p.cx), float(p.cz), 45.0): return Vector3(float(p.cx), float(p.y), float(p.cz))
	return null

func _half_hour() -> void:
	_assign(); _find_repair()
	var folk: Array = people.folk()
	for b in build.list:
		if b.has("water"): b.water = minf(Defs.TOWER_MAX, float(b.water) + raining * 25.0 + 2.0)      # rain, and a trickle from the old mains
	var h: float = game.hours(); var now: float = game.game_min
	for r in folk:
		r.p.days_here = maxi(0, game.day() - int(r.p.joined_day))
		if goals.asleep(r, h) or r.infect > 0.35 or r.mode != "routine" or attack_t > 0.0: continue
		if ((h >= 12.0 and h < 12.5) or h >= 18.0) and r.job != "guard": continue
		var w = build.by_id(r.work) if r.work >= 0 else null
		var sk: String = P.JOB_SKILL[r.job]
		var rate := P.work_rate(r.p, sk, r.happy)
		if r.job != "idle":
			if sk in r.p.loves: P.think(r.p, now, "calling", "Enjoys the work (%s)" % String(Defs.JOB_INFO[r.job].name).to_lower(), 5, 3)
			if r.p.hates == r.job: P.think(r.p, now, "hatesjob", "Resents being made %s" % String(Defs.JOB_INFO[r.job].name).to_lower(), -7, 3)
		elif P.has(r.p, "hardworker"): P.think(r.p, now, "bored", "Wants proper work to do", -3, 3)
		if w != null and Vector2(r.pos.x - float(w.cx), r.pos.z - float(w.cz)).length() > 34.0 and not r.job in ["mechanic", "medic"]: continue
		match r.job:
			"farmer":
				if plots().is_empty() and not farm_module(): _garden(r, rate)
			"cook":
				if w != null: _cook(r, w, rate)
			"mechanic":
				if not repair_target.is_empty() and Vector2(r.pos.x - repair_target.at.x, r.pos.z - repair_target.at.z).length() < 5.0 and _repair(70.0 * rate): r.p.repairs = int(r.p.repairs) + 1; people.xp(r, "crafting", 7)
				else: people.xp(r, "crafting", 1.5)
			"medic": _medic(r, w, rate)
			"guard":
				if w != null: _load_up(r, w)
				people.xp(r, "shooting", 2.5)
			"idle": people.xp(r, "labour", 1.0)
	# how life in town adds up for each of them
	var st := compute(); var amen := 0.0; var seen := {}
	for b in build.list:
		if not seen.has(b.type): seen[b.type] = true; amen += float(b.def.get("amenity", 0.0))
	amen = minf(12.0, amen)
	for r in folk:
		var p: Dictionary = r.p
		var t := 45.0 + (8.0 if P.has(p, "cheerful") else (-8.0 if P.has(p, "gloomy") else 0.0))
		t += 8.0 if r.home != -1 else -16.0
		t -= r.hungry * 14.0 + r.thirsty * 16.0
		t += amen + (3.0 if evening_fire() != null or h < 18.0 else -2.0)
		t += 5.0 if int(st.defence) >= int(ceil(float(st.residents) / 3.0)) else -5.0
		if attack_t > 0.0: t -= 6.0
		if r.hp < P.max_hp(p) * 0.5: t -= 6.0
		var friends := 0; var rivals := 0
		for o in folk:
			var bd := float(p.bonds.get(str(o.id), 0.0))
			if bd > 40.0: friends += 1
			elif bd < -30.0: rivals += 1
		t += minf(8.0, friends * 3.0) - minf(8.0, rivals * 3.0)
		if P.has(p, "sociable") and int(st.residents) < 4: t -= 5.0
		if P.has(p, "loner") and int(st.residents) > 12: t -= 6.0
		t += P.mood_sum(p)
		r.happy += (clampf(t, 0.0, 100.0) - r.happy) * 0.07

func _load_up(r, post: Dictionary) -> void:
	for id in ["ammo_9mm", "ammo_rifle"]:
		var k := mini(36 - r.ammo, post.inv.count(id))
		if k > 0: post.inv.remove(id, k); r.ammo += k

# ------------------------------------------------------------------ homes and jobs
func _assign() -> void:
	if build.hub() == null:
		for r in people.list: r.home = -1; r.work = -1
		return
	var folk: Array = people.folk()
	# ---- beds
	var homes: Array = []            # [id, beds, is_hub]
	for b in build.list:
		if b.def.has("beds"): homes.append([int(b.id), int(b.def.beds), b.type == "hub"])
	for p in _pieces():
		if String(p.station) == "bed" and near_town(float(p.cx), float(p.cz), 45.0): homes.append([-100 - int(p.id), 1, true])
	var used := {}
	for r in folk:
		var ok := false
		for h in homes:
			if h[0] == r.home and int(used.get(h[0], 0)) < h[1]: ok = true; used[h[0]] = int(used.get(h[0], 0)) + 1; break
		if not ok: r.home = -1
	for r in folk:
		var on_floor: bool = r.home <= -100 or (r.home >= 0 and build.by_id(r.home).type == "hub")
		if r.home != -1 and not on_floor: continue
		var best = null; var bv := -1.0 if r.home == -1 else 1.5       # a proper bed beats the hall floor
		for h in homes:
			if int(used.get(h[0], 0)) >= h[1] or h[0] == r.home: continue
			var v := 1.0 if h[2] else 2.0
			for o in folk:
				if o != r and o.home == h[0] and people.bond_of(r, o) > 40.0: v += 2.0; break
			if on_floor and h[2]: v = 0.0
			if v > bv: bv = v; best = h
		if best != null:
			if r.home != -1: used[r.home] = int(used[r.home]) - 1
			r.home = best[0]; used[best[0]] = int(used.get(best[0], 0)) + 1
	# ---- posts already held
	var taken := {}
	for r in folk:
		if r.job in ["farmer", "idle"]: r.work = -1; continue
		var w = build.by_id(r.work) if r.work >= 0 else null
		if w != null and String(w.def.get("job", "")) == r.job and int(taken.get(r.work, 0)) < int(w.def.posts): taken[r.work] = int(taken.get(r.work, 0)) + 1
		else:
			r.work = -1
			for b in build.list:
				if String(b.def.get("job", "")) == r.job and int(taken.get(int(b.id), 0)) < int(b.def.posts):
					r.work = int(b.id); taken[r.work] = int(taken.get(r.work, 0)) + 1; break
			if r.work == -1 and not r.job_lock: r.job = "idle"
	# ---- open posts go to whoever suits them best
	var pl := plots().size(); var hands := 0
	for r in folk:
		if r.job == "farmer": hands += plots_for(r)
	if farm_module() and pl == 0:
		for r in folk:
			if r.job == "farmer" and not r.job_lock: r.job = "idle"
	var open: Array = []
	for b in build.list:
		if not b.def.has("job"): continue
		for k in range(int(taken.get(int(b.id), 0)), int(b.def.posts)): open.append([String(b.def.job), int(b.id)])
	for k in maxi(0, int(ceil((pl - hands) / 6.0))): open.append(["farmer", -1])
	if not farm_module() and folk.size() >= 3 and farmers() == 0: open.append(["farmer", -1])
	while not open.is_empty():
		var br = null; var bo = null; var bv := -INF
		for r in folk:
			if r.job != "idle" or r.job_lock: continue
			for o in open:
				var v := P.job_score(r.p, o[0]) + float(PRIORITY[o[0]])
				if v > bv: bv = v; br = r; bo = o
		if br == null: break
		br.job = bo[0]; br.work = bo[1]; _drop_work(br)
		open.erase(bo)
	# someone clearly better suited who is kicking their heels takes over the post
	for r in folk:
		if r.job == "idle" or r.job_lock: continue
		var cur := P.job_score(r.p, r.job); var better = null; var best := cur + 5.0
		for o in folk:
			if o.job == "idle" and not o.job_lock and P.job_score(o.p, r.job) >= best: best = P.job_score(o.p, r.job); better = o
		if better != null:
			better.job = r.job; better.work = r.work; _drop_work(better)
			r.job = "idle"; r.work = -1; _drop_work(r)
			break
	# with two guards or more, half of them take the night
	var guards: Array = []
	for r in folk:
		if r.job == "guard": guards.append(r)
		else: r.night = false
	guards.sort_custom(func(a, b) -> bool:
		var ao := P.has(a.p, "nightowl"); var bo := P.has(b.p, "nightowl")
		return a.id < b.id if ao == bo else ao)
	for i in guards.size(): guards[i].night = i % 2 == 0 if guards.size() > 1 else P.has(guards[i].p, "nightowl")
	for b in build.list:
		b.staffed = false
		for r in folk:
			if r.work == int(b.id) or r.home == int(b.id): b.staffed = true; break

func _drop_work(r) -> void:
	if r.task.get("kind") == "haul": put_back(r)
	r.task = {}

func set_job(r, j: String) -> void:
	_drop_work(r)
	r.job = j; r.work = -1; r.job_lock = j != "idle"
	if r.order != "work": order(r, "work")
	_assign(); compute()
	r.sense_t = 0.0

# ------------------------------------------------------------------ farming, by way of sys_farm.gd when it is there
func farm_module() -> bool:
	return game.modules.has("sys_farm")

func plots() -> Array:
	var f = game.modules.get("sys_farm")
	if f == null: return []
	var all = f.get("plots")
	if not (all is Array) or build.hub() == null: return []
	var out: Array = []
	for p in all:
		if p is Dictionary:
			var at := plot_pos(p)
			if near_town(at.x, at.z): out.append(p)
	return out

func plot_pos(p) -> Vector3:
	if p.has("pos") and p.pos is Vector3: return p.pos
	return Vector3(float(p.get("cx", p.get("x", 0.0))), float(p.get("y", 0.0)), float(p.get("cz", p.get("z", 0.0))))

func plots_for(r) -> int:
	return 4 + int(P.lvl(r.p, "farming") / 2) + (1 if P.has(r.p, "greenthumb") else 0)

func farmers() -> int:
	var n := 0
	for r in people.folk():
		if r.job == "farmer": n += 1
	return n

func _sowable(id: String) -> bool:
	if not Items.def(id).has("crop"): return false
	var f = game.modules.get("sys_farm")
	return f != null and (not f.has_method("in_season") or f.in_season(String(Items.def(id).crop)))

## is there anything in the stores that would grow now?
func has_seed() -> bool:
	for inv in stores():
		for st in inv.stacks:
			if _sowable(String(st.id)): return true
	return false

func farm_work(r, plot: Dictionary) -> void:
	var f = game.modules.get("sys_farm")
	if f == null: return
	var got := 1.0
	var crop = plot.get("crop")
	if crop != null and str(crop) != "" and float(plot.get("growth", 0.0)) >= 1.0 and f.has_method("harvest"):
		var res = f.harvest(plot)
		if res is Dictionary:
			var items: Dictionary = res.get("items", res)
			for id in items:
				if (items[id] is int or items[id] is float) and Items.exists(String(id)):
					var n := int(items[id])
					if is_food(String(id)): n = int(round(n * (1.0 + P.lvl(r.p, "farming") * 0.04 + (0.2 if P.has(r.p, "greenthumb") else 0.0))))
					deposit(String(id), n)
		r.p.harvests = int(r.p.harvests) + 1; got += 8.0
	if f.has_method("tend"): f.tend(plot)
	crop = plot.get("crop")
	if (crop == null or str(crop) == "") and f.has_method("plant"):
		var seed := take(stores(), _sowable)
		if seed != "":
			f.plant(plot, String(Items.def(seed).crop)); got += 3.0
	people.xp(r, "farming", got * 0.6)

func _garden(r, rate: float) -> void:
	if people.rng.randf() < 0.4 * rate:
		deposit(P.pick(people.rng, ["potato", "carrot", "cabbage", "tomato"]), 1)
	people.xp(r, "farming", 3)

# ------------------------------------------------------------------ the kitchen, the clinic, repairs
func _cook(r, mess: Dictionary, rate: float) -> void:
	var sk := P.lvl(r.p, "cooking"); var invs: Array = [mess.inv]
	for i in stores():
		if not is_same(i, mess.inv): invs.append(i)
	var have := func(id: String) -> int:
		var n := 0
		for i in invs: n += i.count(id)
		return n
	var tries := maxi(1, int(rate * 1.5) + (1 if people.rng.randf() < fmod(rate * 1.5, 1.0) else 0)); var made := 0
	for _k in tries:
		var best = null; var bv := 0.0
		for q in recipes:
			if not String(q.get("station", "")) in ["stove", "campfire"]: continue
			var out := String(q.out[0])
			var v := float(Items.def(out).get("hunger", 0.0)) * int(q.out[1]) if is_food(out) else (0.5 if out == "water_bottle" else 0.0)
			if v <= bv: continue
			var ok := true
			for id in q.inp:
				if have.call(String(id)) < int(q.inp[id]): ok = false; break
			if ok: bv = v; best = q
		if best == null: break
		for id in best.inp:
			var need := int(best.inp[id])
			for i in invs:
				var t := mini(need, i.count(String(id)))
				if t > 0: i.remove(String(id), t); need -= t
		var n := int(best.out[1]) + (1 if people.rng.randf() < sk * 0.06 else 0)       # a good cook stretches it
		var left: int = mess.inv.add(String(best.out[0]), n)
		if left > 0: deposit(String(best.out[0]), left)
		made += 1
	if made > 0: r.p.meals = int(r.p.meals) + made
	people.xp(r, "cooking", 9.0 * made if made > 0 else 1.0)

func has_medic(patient) -> bool:
	for r in people.folk():
		if r.job == "medic" and r != patient and r.away <= 0.0: return true
	return false

## who needs the medic most
func patient(medic):
	var best = null; var bv := 0.05
	for o in people.folk():
		if o == medic or o.away > 0.0: continue
		var v: float = (1.0 + o.infect if o.infect > 0.0 else 0.0) + maxf(0.0, 0.7 - o.hp / P.max_hp(o.p))
		if v > bv and o.pos.distance_squared_to(medic.pos) < 4900.0: bv = v; best = o
	return best

func _medic(r, clinic, rate: float) -> void:
	var sk := P.lvl(r.p, "medicine"); var got := 1.0; var now: float = game.game_min
	for o in people.residents():
		if o == r or o.away > 0.0: continue
		var mh := P.max_hp(o.p)
		if o.hp < mh:
			o.hp = minf(mh, o.hp + 9.0 * rate * (1.0 + sk * 0.12)); got += 3.0
			if o.hp >= mh: r.p.healed = int(r.p.healed) + 1
			P.think(o.p, now, "tended", "%s is looking after them" % r.p.first, 3, 6)
		if o.infect > 0.0 and clinic != null:
			if clinic.inv.count("serum") > 0:
				clinic.inv.remove("serum", 1); people.cure(o); r.p.healed = int(r.p.healed) + 1; got += 40.0
				note("%s gave %s the serum in time. The fever has broken." % [r.p.first, o.p.first], "good"); people.bond(r, o, 25.0)
			elif o.antibio <= 0.0 and clinic.inv.count("antibiotics") > 0:
				clinic.inv.remove("antibiotics", 1); o.antibio = 18.0 + sk * 2.0; got += 10.0
				note("%s is holding back %s's fever with antibiotics. Only serum will cure a bite." % [r.p.first, o.p.first])
	if clinic != null:
		var inv: Inventory = clinic.inv
		if inv.count("rag") >= 2 and people.rng.randf() < minf(0.9, 0.3 * rate): inv.remove("rag", 2); inv.add("bandage", 1); got += 4.0
		# with infected tissue to study, a trained medic can brew the serum
		if sk >= 3 and inv.count("zombie_tissue") >= 3 and inv.count("antibiotics") >= 1 and people.rng.randf() < 0.12 * rate:
			inv.remove("zombie_tissue", 3); inv.remove("antibiotics", 1); inv.add("serum", 1); got += 30.0
			note("%s has brewed a dose of antiviral serum. It is in the clinic's cabinet." % r.p.first, "good")
	people.xp(r, "medicine", got)

## the most battered thing in town, for the mechanic to see to
func _find_repair() -> void:
	repair_target = {}; _repair_ref = null
	if build.hub() == null: return
	var worst := 0.97
	for p in _pieces():
		if String(p.pkind) in ["roof", "foundation"]: continue
		var k := float(p.hp) / maxf(1.0, float(p.max_hp))
		if k < worst and near_town(float(p.cx), float(p.cz)) and not goals.bad("p%d" % int(p.id)):
			worst = k; _repair_ref = p
			repair_target = {"key": "p%d" % int(p.id), "at": Vector3(float(p.cx), float(p.y), float(p.cz)), "what": String(p.name).to_lower(), "reach": [0.8, 1.2, 1.6]}
	for b in build.list:
		var k := float(b.hp) / float(b.max_hp)
		if k < worst and not goals.bad("m%d" % int(b.id)):
			worst = k; _repair_ref = b
			var h := Defs.half(b.type, int(b.rot)); var m := maxf(h.x, h.y)
			repair_target = {"key": "m%d" % int(b.id), "at": Vector3(float(b.cx), float(b.y), float(b.cz)), "what": String(b.name), "reach": [m + 0.5, m + 1.1, m + 1.7]}

func _repair(hp: float) -> bool:
	if _repair_ref == null or _repair_ref.destroyed: return false
	_repair_ref.hp = minf(float(_repair_ref.max_hp), float(_repair_ref.hp) + hp)
	return true

# ------------------------------------------------------------------ timber and carrying
func find_tree_for(r, yard: Dictionary) -> Dictionary:
	var x := float(yard.cx); var z := float(yard.cz)
	for rad in [16.0, 28.0, 42.0, 58.0, 74.0]:
		var found: Array = []
		for o in WorldData.query(x - rad, z - rad, x + rad, z + rad):
			if o is WorldData.Circle and o.kind == "tree" and not goals.bad("tree%d" % int(o.ref)):
				var c = people.claims.get("tree%d" % int(o.ref))
				if c == null or int(c) == r.id: found.append([(o.x - x) * (o.x - x) + (o.z - z) * (o.z - z), o])
		found.sort_custom(func(a, b) -> bool: return a[0] < b[0])
		for i in mini(8, found.size()):
			var o = found[i][1]
			var to := Vector2(x - o.x, z - o.z).normalized()
			for a in [0.0, 0.7, -0.7, 1.5, -1.5]:
				var d = to.rotated(a) * (o.r + 0.75)
				var q := Vector3(o.x + d.x, 0, o.z + d.y); q.y = WorldData.ground_y(q.x, q.z)
				if WorldData.nav_at(q.x, q.z) != 0 or is_nan(Pathing.stand(q.x, q.z, q.y, 0.36, false)): continue
				if not people.claim(r, "tree%d" % int(o.ref)): break
				return {"ref": int(o.ref), "pos": q, "at": Vector3(o.x, q.y, o.z)}
	return {}

func fell(r, i: int, at: Vector3) -> void:
	game.world.kill_veg(i)
	Sfx.play("wood_break", {"pos": at + Vector3(0, 1.5, 0), "pitch": 0.75})
	if game.get("fx") != null:
		for k in 3: game.fx.dust(at + Vector3(0, 0.4 + k * 0.9, 0))
	people.xp(r, "labour", 6)

func logs_in(r, yard: Dictionary, n: int) -> void:
	var left: int = yard.inv.add("log", n)
	if left > 0 and _full_told != game.day():
		_full_told = game.day()
		note("The lumber yard is full. Build a storage shed and let a hauler clear it, or take what you need.")
	people.xp(r, "labour", 4)

func saw(r, yard: Dictionary) -> void:
	var n := mini(yard.inv.count("log"), 2 + int(P.lvl(r.p, "labour") / 5))
	if n > 0:
		yard.inv.remove("log", n); yard.inv.add("plank", n * 3)
		people.xp(r, "labour", 5)

## the next load worth carrying: {from, to, id, n}
func next_haul(_r) -> Dictionary:
	var sheds: Array = build.of("storage"); var yards: Array = build.of("lumber_yard"); var messes: Array = build.of("mess_hall")
	var src: Array = sheds + yards
	for post in build.of("guard_post"):
		if post.inv.count("ammo_9mm") + post.inv.count("ammo_rifle") < 24:
			for id in ["ammo_9mm", "ammo_rifle"]:
				for s in src:
					if s.inv.count(id) > 0: return {"from": s, "to": post, "id": id, "n": 48}
	for m in messes:
		if m.inv.weight() < 120.0:
			for s in src:
				for st in s.inv.stacks:
					if is_food(String(st.id)) or Items.def(String(st.id)).has("cookTo") or _ingredient(String(st.id)): return {"from": s, "to": m, "id": String(st.id), "n": 10}
	for c in build.of("lab"):
		for id in ["serum", "antibiotics", "zombie_tissue", "rag"]:
			if c.inv.count(id) >= (12 if id == "rag" else 6): continue
			for s in src:
				if s.inv.count(id) > 0: return {"from": s, "to": c, "id": id, "n": 6}
	for y in yards:
		for id in ["plank", "log"]:
			if y.inv.count(id) >= (12 if id == "plank" else 6):
				for s in sheds:
					if s.inv.weight() < s.inv.capacity - 12.0: return {"from": y, "to": s, "id": id, "n": 12 if id == "plank" else 3}
	return {}

func _ingredient(id: String) -> bool:
	if Items.def(id).cat != "food" and id != "flour" and id != "jar": return false
	for q in recipes:
		if String(q.get("station", "")) == "stove" and q.inp.has(id): return true
	return false

func pick_up(r) -> void:
	var t: Dictionary = r.task
	t.have = 0
	for s in t.from.inv.stacks:
		if String(s.id) == String(t.id):
			var c = t.from.inv.remove_uid(int(s.uid), mini(int(t.n), int(s.n)))
			if c != null: t["cargo"] = c; t.have = int(c.n)
			return

func set_down(r) -> void:
	var c = r.task.get("cargo")
	r.task.erase("cargo")
	if c == null: return
	if not r.task.to.inv.add_stack(c): deposit(String(c.id), int(c.n))
	people.xp(r, "labour", 3)
	if r.task.to.type == "guard_post":
		for g in people.folk():
			if g.work == int(r.task.to.id): _load_up(g, r.task.to)

func put_back(r) -> void:
	var c = r.task.get("cargo")
	r.task.erase("cargo")
	if c == null: return
	if r.task.from.destroyed or not r.task.from.inv.add_stack(c): deposit(String(c.id), int(c.n))

# ------------------------------------------------------------------ supper, and who has had enough
func _daily_needs() -> void:
	var folk: Array = people.folk()
	if folk.is_empty(): return
	var now: float = game.game_min; var mess: Array = []; var all: Array = []
	for b in build.of("mess_hall"): mess.append(b.inv)
	all.append_array(mess); all.append_array(stores())
	var cook_lvl := 0
	for r in folk:
		if r.job == "cook": cook_lvl = maxi(cook_lvl, P.lvl(r.p, "cooking"))
	var hungry := 0; var thirsty := 0
	for r in folk:
		if r.away > 0.0: continue
		if not (P.has(r.p, "frugal") and (game.day() + r.id) % 2 == 0 and r.hungry == 0):
			var ate := take(all, is_meal)
			r.meal = ate != ""
			if ate == "": ate = take(all, is_food)
			if ate != "":
				r.hungry = 0
				if r.meal: P.think(r.p, now, "meal", "Ate a superb hot meal" if cook_lvl >= 6 else "Ate a hot meal", 12 if cook_lvl >= 6 else 8, 22)
				else: P.think(r.p, now, "meal", "Cold rations again", -1, 22)
			else: r.hungry += 1; hungry += 1; P.think(r.p, now, "meal", "Went to bed hungry", -6, 22)
			if ate != "" and P.has(r.p, "glutton") and take(all, is_food) == "": P.think(r.p, now, "seconds", "Still hungry after dinner", -4, 22)
		var drank := false
		for b in build.of("water_tower"):
			if float(b.water) >= 4.0: b.water = float(b.water) - 4.0; drank = true; break
		if not drank: drank = take(all, func(id: String) -> bool: return id == "water_bottle" or id == "soda") != ""
		if drank: r.thirsty = 0
		else: r.thirsty += 1; thirsty += 1
		if r.home == -1: P.think(r.p, now, "nobed", "Slept on the ground", -4, 22)
		elif r.home >= 0 and build.by_id(r.home).type == "hub": P.think(r.p, now, "nobed", "Slept on the hall floor", -1, 22)
	if hungry > 0: note("%d resident%s went to bed hungry. Stock food in storage or the mess hall." % [hungry, "s" if hungry > 1 else ""], "bad")
	if thirsty > 0: note("%d resident%s had no clean water. Build a water tower or store bottled water." % [thirsty, "s" if thirsty > 1 else ""], "bad")
	for r in folk:
		if r.hungry >= 3 or r.thirsty >= 3 or r.happy < 18.0: leave(r, "there was no food" if r.hungry >= 3 else ("there was no clean water" if r.thirsty >= 3 else "they were miserable here"))
	compute()

## they pack up and walk out of the valley's sight
func leave(r, why: String) -> void:
	note("%s %s is leaving town: %s." % [r.p.first, r.p.last, why], "bad")
	for o in people.residents():
		if o != r: P.think(o.p, game.game_min, "left%d" % r.id, "%s gave up and left" % r.p.first, -8 if people.bond_of(o, r) > 40.0 else -3, 48)
	_drop_work(r)
	r.recruited = false; r.order = "wait"; r.home = -1; r.work = -1; r.job = "idle"; r.job_lock = false; r.trust = 0; r.hungry = 0; r.thirsty = 0
	r.anchor = way_out(r.pos, 75.0); r.sense_t = 0.0

func arrivals() -> void:
	var st := compute()
	var free := int(st.beds) - int(st.residents)
	if free <= 0 or int(st.residents) < 1: return
	if int(st.food) < maxi(4, int(st.residents) * 2):
		note("Travellers passed by but moved on. Your stores look too empty to feed more mouths."); return
	if int(st.residents) > 2 and float(st.happiness) < 40.0:
		note("Word is your town is a miserable place. Nobody new came today."); return
	var rng: RandomNumberGenerator = people.rng
	var n := mini(free, 1 + (1 if not build.of("radio_tower").is_empty() else 0) + (1 if float(st.happiness) > 70.0 else 0) + (1 if rng.randf() < 0.3 else 0))
	var h = build.hub()
	var at := way_out(Vector3(float(h.cx), 0, float(h.cz)), 52.0)
	var who: Array = []
	for i in n:
		var r = people.spawn(at, true)
		people._unpile(r)
		r.order = "work"; r.happy = 60.0; r.p.joined_day = game.day()
		P.think(r.p, game.game_min, "arrived", "Found people. Found walls", 10, 72)
		who.append(r)
	for i in range(1, who.size()):
		people.bond(who[0], who[i], 45.0 + rng.randf_range(0.0, 25.0))
	if who.size() > 1 and rng.randf() < 0.5:
		for i in range(1, who.size()): who[i].p.last = who[0].p.last
	_assign(); compute()
	var names: Array = []
	for r in who: names.append("%s %s (%s)" % [r.p.first, r.p.last, String(P.background(r.p.bg).name).to_lower()])
	var txt: String = names[0] if names.size() == 1 else ", ".join(names.slice(0, -1)) + " and " + names[-1]
	note("Newcomers: %s %s and %s moving in." % [txt, P.pick(rng, ARRIVALS).replace("were told", "was told") if n == 1 else P.pick(rng, ARRIVALS), "is" if n == 1 else "are"], "good")
	Sfx.play("objective")

# ------------------------------------------------------------------ strangers
func _stranger_count() -> int:
	var n := 0
	for r in people.list:
		if not r.recruited and not r.dead: n += 1
	return n

const HIDEOUTS := {"police": "the police station", "clinic": "the clinic", "barn": "the barn", "gas_station": "the gas station", "hardware": "the hardware store", "supermarket": "the supermarket", "warehouse_small": "the warehouse", "cabin": "a cabin", "house": "a house", "house_l": "a big house"}

func _strangers(n: int) -> void:
	var start: Dictionary = WorldData.info.spawn; var spots: Array = []
	for id in game.world.buildings:
		var b: Dictionary = game.world.buildings[id].data
		if not HIDEOUTS.has(String(b.kind)): continue
		var d := Vector2(float(b.x) - float(start.x), float(b.z) - float(start.z)).length()
		if d < 24.0 or b.get("zombieSpawns", []).is_empty(): continue
		if Vector2(float(b.x) - game.player.pos.x, float(b.z) - game.player.pos.z).length() < 24.0: continue
		var taken := false
		for r in people.list:
			if Vector2(r.pos.x - float(b.x), r.pos.z - float(b.z)).length() < 16.0: taken = true
		if taken: continue
		var special: bool = String(b.kind) in ["police", "clinic", "barn", "cabin", "gas_station", "hardware"]
		spots.append([people.rng.randf() - (0.6 if special else 0.0) - (0.7 if d < 130.0 else 0.0), b])
	spots.sort_custom(func(a, b) -> bool: return a[0] < b[0])
	var made := 0
	for s in spots:
		if made >= n: return
		var b: Dictionary = s[1]
		for sp in b.zombieSpawns:
			var q := Vector3(float(sp[0]), float(sp[1]), float(sp[2])) if sp is Array else Vector3(float(sp.x), float(sp.get("y", b.floorY)), float(sp.z))
			q.y = WorldData.ground_y(q.x, q.z, float(b.floorY) + 0.2)
			if is_nan(Pathing.stand(q.x, q.z, q.y, 0.45, false)): continue
			for z in game.zombies.list.duplicate():
				if z.pos.distance_squared_to(q) < 81.0: game.zombies.remove(z)
			var r = people.spawn(q)
			r.p["hideout"] = String(b.kind)
			r.p["where"] = [float(b.x), float(b.z)]
			made += 1
			break

## share a bite: the first step to trusting somebody
func feed(r) -> bool:
	var best = null; var bv := INF
	for s in game.player.inv.stacks:
		if is_food(String(s.id)) and float(Items.def(String(s.id)).hunger) < bv: bv = float(Items.def(String(s.id)).hunger); best = s
	if best == null: return false
	var nm := String(Items.def(String(best.id)).name)
	game.player.inv.remove_uid(int(best.uid), 1)
	r.trust += 1
	Sfx.play("eat", {"pos": r.pos + Vector3(0, 1.4, 0)})
	people.say(r, P.pick(people.rng, ["You'd share that? …Thank you.", "I'd forgotten people did that.", "Slow down, I tell myself. Slow down.", "You're alright, you know that?"]), 5.0)
	game.hud.notify("%s takes the %s." % [r.p.first, nm.to_lower()], "good")
	return true

## what a stranger has to say: often it is worth walking for
func rumour(r) -> String:
	var rng: RandomNumberGenerator = people.rng
	if r.trust < 1 and rng.randf() < 0.5: return P.line(rng, "stranger", r.p)
	var others: Array = []
	for o in people.list:
		if o != r and not o.recruited and not o.dead and o.p.has("where"): others.append(o)
	if not others.is_empty() and rng.randf() < 0.65:
		var o = P.pick(rng, others); var w: Array = o.p.where
		var d := Vector2(float(w[0]) - r.pos.x, float(w[1]) - r.pos.z)
		return "Someone's holed up in %s, about %d metres %s of here. I saw a light move." % [HIDEOUTS.get(o.p.hideout, "a house"), int(round(d.length() / 10.0)) * 10, compass(d.x, d.y)]
	return P.pick(rng, ["They follow noise. Fire a gun and half the valley comes to look.", "A bite takes a day, maybe a little more. I've watched it. Antiviral serum is the only thing that stops it.",
		"If you've a hall and a bed to spare, people will come. Nobody wants to do this alone.", "Rain fills a tank faster than you'd think.", "The big ones will go through a plank wall. Keep somebody on a post at night.", "Don't leave the dead lying about. Not if they were bitten."])

static func compass(x: float, z: float) -> String:
	return ["north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"][int(round(fposmod(atan2(x, -z), TAU) / (TAU / 8.0))) % 8]

## why they will not come yet ("" when they will)
func invite_blocked(r) -> String:
	if build.hub() == null: return "You have no Settlement Hall for anyone to live in."
	if r.trust < 1: return "%s does not trust you yet. Share some food first." % r.p.first
	compute()
	if int(stats.beds) <= int(stats.residents): return "Every bed in town is taken. Build another house first."
	return ""

func recruit(r) -> bool:
	if r.recruited or r.dead or invite_blocked(r) != "": return false
	r.recruited = true; r.p.joined_day = game.day(); r.happy = 62.0; r.chat = {}; r.task = {}
	P.think(r.p, game.game_min, "arrived", "Someone shared their food", 10, 72)
	r.order = "follow"
	people.speak(r, "joined", 5.0)
	note("%s %s, %s, joins the settlement." % [r.p.first, r.p.last, String(P.background(r.p.bg).name).to_lower()], "good")
	Sfx.play("objective")
	r.order = "work"; r.sense_t = 0.0
	_assign(); compute()
	return true

# ------------------------------------------------------------------ orders
func order(r, o: String) -> void:
	if r.dead or not r.recruited or r.away > 0.0: return
	if o == "work" and build.hub() == null:
		game.hud.notify("Build a Settlement Hall first: they need a town to live in.", "bad"); return
	if o == "scavenge" and (r.infect > 0.35 or r.hp < P.max_hp(r.p) * 0.4):
		game.hud.notify("%s is in no state to go anywhere." % r.p.first, "bad"); return
	_drop_work(r)
	r.order = o; r.chat = {}; r.place = {}; r.sense_t = 0.0; r.path = PackedVector3Array(); r.path_t = 0.0
	match o:
		"scavenge": game.hud.notify("%s sets out to scavenge (skill %d). Expect them back in about six hours." % [r.p.first, P.lvl(r.p, "scavenging")])
		"wait": r.anchor = r.pos; people.speak(r, "wait")
		"follow": people.speak(r, "follow")
		"work":
			_assign()
			people.say(r, "Back to it, then." if r.home != -1 else "Where do I sleep? You'll need another house.", 4.0)
	_assign(); compute()

func give_serum(r) -> void:
	var inv: Inventory = game.player.inv
	if inv.count("serum") < 1 or r.dead: return
	if r.infect <= 0.0:
		game.hud.notify("%s has not been bitten. Keep the serum for someone who has." % r.p.first); return
	inv.remove("serum", 1); people.cure(r)
	note("You give %s the serum. The fever breaks." % r.p.first, "good")
	people.say(r, "I thought that was it. …Thank you.", 6.0)
	Sfx.play("bandage")

func give_ammo(r) -> void:
	var inv: Inventory = game.player.inv
	var id := "ammo_9mm" if inv.count("ammo_9mm") > 0 else "ammo_rifle"
	var k := mini(30, inv.count(id))
	if k < 1 or r.dead: return
	inv.remove(id, k); r.ammo += k
	if r.role != "shooter" and r.job != "guard": r.role = "shooter"
	Sfx.play("reload")
	game.hud.notify("%s now has %d rounds." % [r.p.first, r.ammo])

func gone_scavenging(r) -> void:
	r.p["exit"] = [r.pos.x, r.pos.y, r.pos.z]
	r.away = 360.0; r.hidden = true; r.task = {}; r.goal = {}; r.path = PackedVector3Array()

func back_from_run(r) -> void:
	r.away = 0.0
	var sk := P.lvl(r.p, "scavenging"); var rng: RandomNumberGenerator = people.rng
	if rng.randf() < maxf(0.02, 0.14 - sk * 0.013):
		note("%s %s never came back from the scavenging run." % [r.p.first, r.p.last], "bad")
		people.mourn(r, false); people.forget(r); compute()
		return
	var got := {}; var rolls := rng.randi_range(5, 9) + int(sk * 0.8) + (3 if P.has(r.p, "packrat") else 0); var n := 0
	for _i in rolls:
		var e: Array = []
		var rows: Array = []
		for q in RUN_LOOT: rows.append([q, q[1]])
		e = P.weighted(rng, rows)
		if not Items.exists(e[0]): continue
		var k := rng.randi_range(e[2], e[3]); got[e[0]] = int(got.get(e[0], 0)) + k; n += k
	for id in got: deposit(id, got[id])
	var ex: Array = r.p.get("exit", [r.pos.x, r.pos.y, r.pos.z])
	var at := Vector3(float(ex[0]), float(ex[1]), float(ex[2]))
	if in_view(at) and build.hub() != null: at = way_out(Vector3(float(build.hub().cx), 0, float(build.hub().cz)), 52.0)
	r.pos = Vector3(at.x, WorldData.ground_y(at.x, at.z, at.y + 0.5), at.z); r.hidden = false
	people._unpile(r)
	r.order = "work" if build.hub() != null else "wait"; r.anchor = r.pos; r.sense_t = 0.0
	r.p.runs = int(r.p.runs) + 1
	if rng.randf() < maxf(0.03, 0.16 - sk * 0.012):
		r.hp = maxf(15.0, r.hp - rng.randf_range(20.0, 50.0)); r.p.wounds = int(r.p.wounds) + 1
		P.think(r.p, game.game_min, "hurt", "Came back from a run bleeding", -5, 18)
	note("%s is back from scavenging with %d items for the stores." % [r.p.first, n], "good")
	people.xp(r, "scavenging", 45)

# ------------------------------------------------------------------ places out of sight
func in_view(p: Vector3) -> bool:
	if game.cam == null: return false
	var c: Vector3 = game.cam.global_position
	if c.distance_squared_to(p) > 8100.0: return false
	if c.distance_squared_to(p) < 100.0: return true
	return game.cam.is_position_in_frustum(p + Vector3(0, 1.2, 0)) and not WorldData.blocked(c, p + Vector3(0, 1.5, 0))

## open ground about `d` metres from a place, that can be walked to and from, and that nobody is looking at
func way_out(from: Vector3, d: float, bearing := NAN) -> Vector3:
	ways.finish_sync()
	var start: Vector3 = goals.front(build.hub(), 1.5) if build.hub() != null and Vector2(from.x - float(build.hub().cx), from.z - float(build.hub().cz)).length() < 1.0 else from
	var a0: float = people.rng.randf_range(0.0, TAU); var second := Vector3.INF
	for k in 24:
		var a := a0 + k * 2.4 if is_nan(bearing) else bearing + (k / 2) * 0.12 * (1.0 if k % 2 == 0 else -1.0); var rad: float = d * (1.0 - 0.02 * k)
		var q := Vector3(from.x + cos(a) * rad, 0, from.z + sin(a) * rad)
		if not WorldData.in_bounds(q.x, q.z) or WorldData.nav_at(q.x, q.z) != 0: continue
		q.y = WorldData.ground_y(q.x, q.z)
		if is_nan(Pathing.stand(q.x, q.z, q.y, 0.5, false)) or not WorldData.floor_at(q.x, q.z).is_empty(): continue
		var close := false
		for z in game.zombies._active:
			if z.state != &"dead" and z.pos.distance_squared_to(q) < 144.0: close = true; break
		if close or ways.find(q, start).is_empty(): continue
		if not in_view(q): return q
		if second == Vector3.INF: second = q
	return second if second != Vector3.INF else start

# ------------------------------------------------------------------ the next level
func next_level() -> Dictionary:
	return Defs.LEVELS[level] if level < Defs.LEVELS.size() else {}

## what the town still lacks for the next level, as [text, have, need, met]
func requirements() -> Array:
	var out: Array = []; var m := next_level()
	if m.is_empty(): return out
	var st := compute()
	for k in m.req:
		var need: float = float(m.req[k]); var have: float = float(st[k])
		out.append([{"residents": "Residents", "beds": "Beds", "food": "Food in store", "water": "Water rations in store", "defence": "Manned posts and towers", "happiness": "Happiness"}[k], have, need, have >= need])
	return out

func goods_left() -> Dictionary:
	var out := {}; var m := next_level()
	if m.is_empty(): return out
	for k in m.cost:
		var left := int(m.cost[k]) - int(given.get(k, 0))
		if left > 0: out[k] = left
	return out

func ready_to_advance() -> bool:
	if build.hub() == null or next_level().is_empty() or not goods_left().is_empty(): return false
	for r in requirements():
		if not r[3]: return false
	return true

## hand over whatever is wanted from your pack and the town's stores; how many things changed hands
func bring_supplies() -> int:
	var n := 0; var left := goods_left()
	var invs: Array = [game.player.inv]; invs.append_array(stores())
	for k in left:
		var need := int(left[k])
		for inv in invs:
			var t := mini(need, inv.count(k))
			if t > 0: inv.remove(k, t); need -= t; n += t; given[k] = int(given.get(k, 0)) + t
			if need <= 0: break
	if n > 0: Sfx.play("build_place")
	return n

func advance() -> bool:
	if not ready_to_advance(): return false
	var m := next_level()
	level += 1; given = {}
	for id in m.gift: deposit(id, int(m.gift[id]))
	for r in people.residents(): P.think(r.p, game.game_min, "milestone", "The town is a %s now" % m.name, 10, 72)
	note("Your town is now a %s: %s." % [m.name, m.gift_text], "good")
	var opened: Array = []
	for t in Defs.ORDER:
		if int(Defs.TYPES[t].level) == level: opened.append(String(Defs.TYPES[t].name))
	if not opened.is_empty(): game.hud.notify("You can now build: %s." % ", ".join(opened), "good")
	Sfx.play("milestone")
	compute()
	return true

# ------------------------------------------------------------------ the dead of the town
func add_grave(r) -> void:
	if not WorldData.floor_at(r.pos.x, r.pos.z).is_empty() or goals._in_a_way(r.pos): return
	for b in build.list:
		if absf(r.pos.x - float(b.cx)) < 3.6 and absf(r.pos.z - float(b.cz)) < 3.6: return
	_grave(Vector3(r.pos.x, WorldData.height_at(r.pos.x, r.pos.z), r.pos.z), "%s %s" % [r.p.first, r.p.last], r.yaw)

func _grave(at: Vector3, nm: String, yaw: float) -> void:
	var n := Node3D.new(); n.position = at; n.rotation.y = yaw
	add_child(n)
	var earth := StandardMaterial3D.new(); earth.albedo_color = Color(0.2, 0.15, 0.1); earth.roughness = 1.0
	var mound := MeshInstance3D.new(); var sm := SphereMesh.new(); sm.radius = 0.5; sm.height = 1.0; sm.radial_segments = 14; sm.rings = 7
	mound.mesh = sm; mound.material_override = earth; mound.scale = Vector3(0.8, 0.32, 1.9); mound.position = Vector3(0, -0.03, 0)
	n.add_child(mound)
	var wood: Material = Mats.get_mat("woodDark")
	for part in [[Vector3(0.08, 1.0, 0.06), Vector3(0, 0.42, -1.05)], [Vector3(0.5, 0.08, 0.05), Vector3(0, 0.66, -1.05)]]:
		var mi := MeshInstance3D.new(); var bm := BoxMesh.new(); bm.size = part[0]
		mi.mesh = bm; mi.material_override = wood; mi.position = part[1]
		n.add_child(mi)
	var c := at + Basis(Vector3.UP, yaw) * Vector3(0, 0, -1.05)
	var post = WorldData.add_circle(c.x, c.z, 0.12, 0.95, null, false); post.kind = "post"
	graves.append({"x": at.x, "y": at.y, "z": at.z, "yaw": yaw, "name": nm, "node": n, "post": post})

func _clear_graves() -> void:
	for g in graves:
		WorldData.remove_circle(g.post)
		if is_instance_valid(g.node): g.node.queue_free()
	graves.clear()

# ------------------------------------------------------------------ what the player can do up close
func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	if placer.active: return {}
	var best = null; var bt := minf(reach, wall_t + 0.05)
	for r in people.list:
		if r.hidden or r.away > 0.0 or absf(r.pos.x - eye.x) > 4.0 or absf(r.pos.z - eye.z) > 4.0: continue
		var lo := Vector3(-0.34, 0.0, -0.34); var hi := Vector3(0.34, 1.8, 0.34)
		if r.lying: lo = Vector3(-0.75, -0.05, -0.75); hi = Vector3(0.75, 0.5, 0.75)
		elif r.clip in [&"sit", &"cower"]: hi.y = 1.15
		var t := U.ray_box(eye, fwd, r.pos + lo, r.pos + hi, bt)
		if t < bt: bt = t; best = r
	if best != null:
		var r = best
		if r.dead:
			if r.body_t <= 0.0: return {}
			return {"t": bt, "prompt": "[E]  Lay %s to rest" % r.p.first, "act": func() -> void:
				game.start_action("Laying %s to rest…" % r.p.first, 3.5, func() -> void:
					if r.dead and r.body_t > 0.0 and people.lay_to_rest(r):
						game.hud.notify("%s will not rise. Rest now." % r.p.first); Sfx.play("deconstruct", {"volume": 0.4}), true)}
		if not r.recruited: return {"t": bt, "prompt": "[E]  Talk to %s %s, %s" % [r.p.first, r.p.last, String(P.background(r.p.bg).name).to_lower()], "act": func() -> void: ui.talk(r)}
		return {"t": bt, "prompt": "[E]  %s, %s  ·  %s" % [r.p.first, String(Defs.JOB_INFO[r.job].name).to_lower() if r.order == "work" else {"follow": "with you", "wait": "waiting", "guard": "standing guard", "scavenge": "setting out"}.get(r.order, r.order), r.doing.substr(0, 1).to_lower() + r.doing.substr(1)], "act": func() -> void: ui.person(r)}
	var hit: Dictionary = WorldData.raycast(eye, fwd, reach)
	if hit.obj == null or not (hit.obj is WorldData.Box) or not (hit.obj.ref is Dictionary) or String(hit.obj.ref.get("kind", "")) != "town": return {}
	return _building_interact(hit.obj.ref, float(hit.t), eye + fwd * float(hit.t))

func _building_interact(b: Dictionary, t: float, at: Vector3) -> Dictionary:
	var sb = U.mod(game, "sys_build")
	if float(b.hp) < float(b.max_hp) * 0.99 and sb != null and sb._hammer_in_hand():
		return {"t": t, "prompt": "[E]  Mend the %s  ·  %d%%, needs %s" % [b.name, int(float(b.hp) / float(b.max_hp) * 100.0), U.cost_text(build.repair_cost(b))], "act": func() -> void: build.repair(b)}
	if b.has("pit") and Vector2(at.x - float(b.pit.cx), at.z - float(b.pit.cz)).length() < 0.8:
		var cook = U.mod(game, "sys_cook")
		if cook != null: return {"t": t, "prompt": "[E]  " + String(cook.fire_prompt(b.pit)), "act": func() -> void: cook.open(b.pit)}
	match String(b.type):
		"hub": return {"t": t, "prompt": "[E]  Settlement Hall  ·  %s, %d living here" % [Defs.LEVEL_NAMES[level], int(stats.residents)], "act": func() -> void: ui.open("town")}
		"water_tower": return {"t": t, "prompt": "[E]  %s  ·  %d litres" % ["Fill your bottles" if game.player.inv.count("empty_bottle") > 0 else "Drink from the tap", int(b.water)], "act": func() -> void: _tap(b)}
		"shelter_house", "bunkhouse":
			var n := 0
			for r in people.list:
				if r.home == int(b.id): n += 1
			return {"t": t, "prompt": "[E]  %s  ·  %d of %d beds taken" % [b.name, n, int(b.def.beds)], "act": func() -> void: ui.open("people")}
		"radio_tower": return {"t": t, "prompt": "[E]  Radio Tower  ·  calling across the valley", "act": func() -> void: ui.open("town")}
	if b.has("inv"):
		return {"t": t, "prompt": "[E]  Open the %s" % b.name, "act": func() -> void:
			Input.mouse_mode = Input.MOUSE_MODE_VISIBLE
			Sfx.play("ui_open")
			game.hud.open_inventory({"label": b.name, "inv": b.inv, "ref": b})}
	return {"t": t, "prompt": "[E]  %s" % b.name, "act": func() -> void: ui.open("town")}

func _tap(b: Dictionary) -> void:
	var inv: Inventory = game.player.inv
	if float(b.water) < 1.0:
		game.hud.notify("The tank is dry. Rain fills it.", "bad"); return
	var n := mini(inv.count("empty_bottle"), int(b.water))
	if n > 0:
		inv.remove("empty_bottle", n); inv.add("water_bottle", n); b.water = float(b.water) - n
		game.hud.notify("Filled %d bottle%s." % [n, "s" if n > 1 else ""], "good"); Sfx.play("splash", {"volume": 0.5})
	else:
		b.water = float(b.water) - 0.5
		game.player.stats.thirst = minf(100.0, game.player.stats.thirst + 30.0); Sfx.play("drink")

## the player's bullets find people too: it hurts, and it is not forgotten, but it never kills
func mod_shot(eye: Vector3, dir: Vector3, max_t: float) -> Dictionary:
	var best = null; var bt := max_t
	for r in people.list:
		if r.hidden or r.dead or r.away > 0.0: continue
		var to: Vector3 = r.pos - eye
		if to.dot(dir) < 0.0 or to.length_squared() > max_t * max_t: continue
		var t := U.ray_box(eye, dir, r.pos + Vector3(-0.24, 0.0, -0.24), r.pos + Vector3(0.24, 1.1 if r.clip == &"sit" else 1.75, 0.24), bt)
		if t < bt: bt = t; best = r
	if best == null: return {}
	return {"t": bt, "hit": func(_dmg, d) -> bool:
		best.hp = maxf(8.0, best.hp - 22.0)
		game.fx.blood(best.pos + Vector3(0, 1.2, 0), d if d is Vector3 else dir)
		if not best.fixed: people._strike(best, &"hit", 0.35)
		people.say(best, P.pick(people.rng, ["Hey! HEY! It's me!", "Are you out of your mind?!", "Watch where you're shooting!"]), 4.0)
		P.think(best.p, game.game_min, "shot", "You shot them", -14, 48)
		return false}
