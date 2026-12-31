extends Node3D
## REKINDLE — the main scene. Builds the world and runs the game: clock, player, interaction, combat,
## item use, the dead, saving.

const SAVE_PATH := "user://rekindle_save.json"
const SEASONS := ["Autumn", "Winter", "Spring", "Summer"]
const SEASON_TEMP := [11.0, -3.0, 12.0, 22.0]
const OBJECTIVES := [
	["Search the cabin", "Loot the containers in the cabin you woke up in. Tab opens your inventory."],
	["Arm yourself", "Put a weapon on the hotbar (1–8) and keep it in hand."],
	["Reach the town", "Follow the road east. The town has food, medicine and tools — and the dead."],
	["Survive", "Eat, drink, treat your wounds, and stay alive."],
]

var world: World
var sky: SkyRig
var cam: Camera3D
var hud: Hud
var player: Player
var vm: ViewModel
var flashlight: SpotLight3D       # (the beam of `torch`)
var torch: Torch
var zombies = null                 # Zombies (scripts/zombies.gd), when present
var state := "menu"                # menu | play | dead
var game_min := 8.0 * 60.0 + 30.0
var day_len := 24.0                # real minutes per game day
var time := 0.0
var rng := RandomNumberGenerator.new()
var action = null                  # {label, dur, t, cancel_on_move, done}
var target = null                  # what E would act on
var swing_timer := 0.0
var swing_hit_at := 0.0
var swing_hit_done := true
var swing_stack = null
var fire_cooldown := 0.0
var reloading := 0.0
var reload_stack = null
var shove_cd := 0.0
var moving_doors: Array = []
var objective := 0
var autosave_at := 0.0
var _mouse := Vector2.ZERO
var _food_tick := 0.0
var loud_t := 0.0
var shots_mode := false
var flat := false                  # interface pictures: the 3D world is never drawn
## Optional systems, each a script in this list if it exists. A module is a Node with `var game` and any of:
##   mod_started(new_game: bool)                      a game began or was loaded
##   mod_input(ev: InputEvent) -> bool                true = consumed (called before the game's own keys)
##   mod_process(dt, dt_game_min, ui_open)            every frame of play
##   mod_interact(eye, fwd, reach, wall_t) -> Dictionary   {} or {t, prompt, act: Callable}
##   mod_blocks_control() -> bool                     true while the player may not move (asleep, placing…)
##   mod_save() -> Variant / mod_load(data)           persisted under the module's file name
##   mod_blocks_target() -> bool                      true while nothing in the world can be reached for
##   mod_blocks_attack() -> bool                      true while left / right mouse mean something else
##   mod_melee(eye, flat, reach, dmg, w) -> bool      a swing that met none of the dead: true = it hit something here
##   mod_shot(eye, dir, max_t) -> Dictionary          {} or {t, hit: Callable(dmg, dir) -> bool killed}: things bullets find
##   mod_struck(ref, at, dmg, bullet)                 a blow or a bullet that something solid took (a car, so far)
##   mod_use(stack, def) -> bool                      an item was used from the pack or hotbar: true = handled
##   mod_fire(stack, weapon) -> bool                  attack with this weapon in hand: true = handled (thrown weapons)
##   mod_camera(cam, dt) -> bool                      true = this module placed the camera (driving, third person)
##   mod_hides_arms() -> bool                         true = no first-person arms or weapon right now
##   mod_zombie_host(host: Dictionary)                edit what the dead know this frame (base_center, base_heat…)
##   mod_actions(target: Dictionary, list: Array)     add to what can be done with the thing looked at. An entry is
##                                                    {label, act: Callable, off?: "why not", sub?: "small print"}; tap E
##                                                    does the first one, holding E shows them all
##   mod_opened(container: Dictionary)                a container is about to be shown
const MODULES := ["sys_build", "build_fx", "sys_auto", "sys_craft", "sys_sleep", "sys_cook", "sys_map", "sys_farm", "sys_town", "sys_vehicles", "sys_animals", "sys_throw", "sys_loot", "sys_remains", "sys_home", "sys_things", "sys_body","voices", "steps", "sys_radio", "sys_trap", "sys_fight", "sys_story", "sys_start", "sys_events", "arms", "music", "weather"]
var modules: Dictionary = {}
var fx: Fx
var post: ColorRect
var post_mat: ShaderMaterial
var _hit_fx := 0.0
var _hitstop := 0.0
var _groan_t := 3.0

func _ready() -> void:
	rng.randomize(); Settings.pad.game = self
	state = "loading"
	sky = SkyRig.new(); add_child(sky)
	cam = Camera3D.new(); cam.far = 1400.0; cam.near = 0.06; cam.fov = 75.0; add_child(cam)
	cam.make_current()
	var pl := CanvasLayer.new(); pl.layer = 1; add_child(pl)
	post = ColorRect.new(); post.set_anchors_preset(Control.PRESET_FULL_RECT); post.mouse_filter = Control.MOUSE_FILTER_IGNORE
	post_mat = ShaderMaterial.new(); post_mat.shader = load("res://shaders/post.gdshader"); post.material = post_mat
	pl.add_child(post)
	# the interface comes first so there is something to look at while the valley is put together
	hud = Hud.new(); hud.game = self; add_child(hud)
	hud.use_item.connect(use_item)
	hud.drop_item.connect(func(uid: int) -> void: drop_stack(uid, 1 << 20))
	hud.move_item.connect(_on_move_item)
	hud.treat_wound.connect(treat)
	hud.menu_action.connect(_on_menu)
	hud.assign_hotbar.connect(_assign_hotbar)
	hud.take_all.connect(_take_all)
	world = World.new(); world.name = "World"; add_child(world)
	var steps := [[0.05, "Raising the valley", world._build_terrain], [0.22, "Sowing the grass", world._build_grass], [0.3, "Filling the lake", world._build_water],
		[0.4, "Building the town", world._build_town], [0.6, "Leaving things where they fell", world._build_props], [0.72, "Growing the forest", world._build_veg], [0.86, "Seaming the rock", world._build_ores]]
	for st in steps:
		if hud.has_method("show_loading"):
			hud.show_loading(float(st[0]), String(st[1]))
			await get_tree().process_frame
			await get_tree().process_frame
		st[2].call()
	if hud.has_method("show_loading"):
		hud.show_loading(0.94, "Waking the dead")
		await get_tree().process_frame
	vm = ViewModel.new(); cam.add_child(vm)
	torch = Torch.new(self); cam.add_child(torch); flashlight = torch.beam
	fx = Fx.new(); add_child(fx)
	player = Player.new()
	player.level_up.connect(func(sk: String, lv: int) -> void: hud.notify("%s is now level %d." % [sk.capitalize(), lv], "xp"); Sfx.play("level_up", {"volume": 0.8}))
	if ResourceLoader.exists("res://scripts/zombies.gd"):
		var zs = load("res://scripts/zombies.gd")
		if zs != null and zs.can_instantiate():
			zombies = zs.new(); zombies.name = "Zombies"; add_child(zombies)
			_wire_zombies()
	for m in MODULES:
		var path := "res://scripts/%s.gd" % m
		if ResourceLoader.exists(path):
			var sc = load(path)
			if sc != null and sc.can_instantiate():
				var node = sc.new(); node.name = m.to_pascal_case()
				node.set("game", self)
				add_child(node); modules[m] = node
	shots_mode = OS.get_cmdline_user_args().has("--shots")
	if hud.has_method("hide_loading"): hud.hide_loading()
	_to_menu()
	booted = true
	if boot_action == "new":
		boot_action = ""
		_new_from_setup.call_deferred(boot_setup)
	if shots_mode:
		_debug_shots()
	if OS.get_cmdline_user_args().has("--selftest"):
		_selftest()

# ------------------------------------------------------------------ clock
func hours() -> float:
	return fmod(game_min / 60.0, 24.0)

func day() -> int:
	return int(game_min / 1440.0) + 1

func season() -> int:
	return int((day() - 1) / 7) % 4

func season_name() -> String:
	return SEASONS[season()]

func ambient_temp() -> float:
	var t: float = SEASON_TEMP[season()] + 5.0 * sin((hours() - 9.0) / 24.0 * TAU) + (modules.weather.temp_offset() if modules.has("weather") else 0.0)
	return modules.sys_vehicles.cabin_temp(t) if modules.has("sys_vehicles") else t

func _sheltered() -> bool:
	return player.inside or (modules.has("sys_vehicles") and modules.sys_vehicles.driving != null) or (modules.has("sys_build") and modules.sys_build.has_method("under_roof") and modules.sys_build.under_roof(player.pos))

func _rain_protect() -> float:
	return player.shed("torso") * 0.8 + player.shed("head") * 0.2

## friendly people close by: who is alone, and who is not
func _company() -> int:
	return int(modules.sys_town.company_near(player.pos, 9.0)) if modules.has("sys_town") and modules.sys_town.has_method("company_near") else 0

func _near_fire() -> bool:
	return modules.has("sys_cook") and modules.sys_cook.has_method("is_near_fire") and modules.sys_cook.is_near_fire(player.pos)

func objective_text() -> String:
	if state != "play" or objective >= OBJECTIVES.size():
		return ""
	if objective >= 3 and modules.has("sys_story"): return modules.sys_story.text()
	return "%s\n%s" % [OBJECTIVES[objective][0], String(OBJECTIVES[objective][1]).replace("Tab opens", Settings.key_name("inventory") + " opens")]

# ------------------------------------------------------------------ menus and game flow
func has_save() -> bool:
	return FileAccess.file_exists(SAVE_PATH)

func _to_menu() -> void:
	state = "menu"
	Input.mouse_mode = Input.MOUSE_MODE_VISIBLE
	hud.set_playing(false)
	hud.show_menu("main")

static var boot_action := ""
static var boot_setup: Dictionary = {}
var _played := false
var booted := false               # true once the world is built and the menu is up
var paused := false

func _new_from_setup(setup: Dictionary) -> void:
	new_game(String(setup.get("occupation", "unemployed")), setup)
	if modules.has("sys_start"): modules.sys_start.begin()

func _on_menu(a: String) -> void:
	match a:
		"new":
			var setup: Dictionary = hud.new_game_setup.duplicate(true) if hud.get("new_game_setup") is Dictionary else {}
			if _played and get_tree().current_scene == self:
				# doors, windows, felled trees and built things belong to the last life: start from a clean world
				boot_action = "new"; boot_setup = setup
				get_tree().reload_current_scene()
			else:
				_new_from_setup(setup)
		"continue": continue_game()
		"quit": get_tree().quit()
		"resume": _resume()
		"save":
			save_game(false); _resume()
		"menu":
			if state == "play": save_game(false)
			get_tree().reload_current_scene()

func _resume() -> void:
	paused = false
	hud.close_window()
	Input.mouse_mode = Input.MOUSE_MODE_CAPTURED

func _mods(method: String, args: Array = []) -> void:
	for k in modules:
		if modules[k].has_method(method):
			modules[k].callv(method, args)

## the first module that answers true to `method`
func _mod_any(method: String, args: Array = []) -> bool:
	for k in modules:
		if modules[k].has_method(method) and modules[k].callv(method, args):
			return true
	return false

func make_noise(pos: Vector3, radius: float) -> void:
	_noise(pos, radius)
	loud_t = maxf(loud_t, radius) if pos.distance_to(player.pos) < 2.0 else loud_t

func _start_play() -> void:
	state = "play"
	if not flat: get_viewport().disable_3d = false
	_played = true
	hud.close_window(); hud.set_playing(true)
	Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	autosave_at = game_min + 180.0

func new_game(occupation := "unemployed", setup: Dictionary = {}) -> void:
	if has_save():
		DirAccess.remove_absolute(ProjectSettings.globalize_path(SAVE_PATH))
	player = Player.new()
	player.level_up.connect(func(sk: String, lv: int) -> void: hud.notify("%s is now level %d." % [sk.capitalize(), lv], "xp"); Sfx.play("level_up", {"volume": 0.8}))
	var p := player
	p.occupation = occupation
	p.name = String(setup.get("name", p.name))
	for t in setup.get("traits", []): p.traits[String(t)] = true
	var occs: Array = World.read_json("res://data/skills.json").occupations
	for o in occs:
		if String(o.id) == occupation:
			for k in o.skills: p.bonus[k] = int(o.skills[k])
			for it in o.items: p.inv.add(String(it[0]), int(it[1]))
	if p.traits.has("athletic"): p.bonus["fitness"] = int(p.bonus.get("fitness", 0)) + 2
	if p.traits.has("unfit"): p.bonus["fitness"] = int(p.bonus.get("fitness", 0)) - 2
	if p.traits.has("strong"): p.bonus["strength"] = int(p.bonus.get("strength", 0)) + 2
	if p.traits.has("weak"): p.bonus["strength"] = int(p.bonus.get("strength", 0)) - 2
	if p.traits.has("handy"):
		p.bonus["carpentry"] = int(p.bonus.get("carpentry", 0)) + 1; p.bonus["engineering"] = int(p.bonus.get("engineering", 0)) + 1
	for k in p.bonus: p.bonus[k] = maxi(0, int(p.bonus[k]))
	p.inv.add("water_bottle", 1); p.inv.add("chips", 1); p.inv.add("flashlight", 1); p.inv.add("battery", 2); p.inv.add("rag", 2)
	for id in ["tshirt", "jeans", "hoodie", "sneakers"]:
		if Items.exists(id) and Items.def(id).has("cloth"):
			p.worn[String(Items.def(id).cloth.slot)] = Inventory.make_stack(id)
	var hi := 0
	for s in p.inv.stacks:
		if hi < 8 and (Items.def(s.id).has("weapon") or s.id == "flashlight"):
			p.hotbar[hi] = int(s.uid); hi += 1
	# a few essentials in the cabin you wake up in
	var cabin: Dictionary = WorldData.info.cabin
	var cab_id := 0
	for id in world.buildings:
		var b: Dictionary = world.buildings[id].data
		if Vector2(float(b.x) - float(cabin.x), float(b.z) - float(cabin.z)).length() < 3.0:
			cab_id = id
	var cs: Array = []
	for c in world.containers:
		if int(c.building) == cab_id and cab_id != 0:
			cs.append(c)
	if not cs.is_empty():
		var r := RandomNumberGenerator.new(); r.seed = 5
		for give in [["bat", 1], ["canned_beans", 2], ["water_bottle", 1], ["saw", 1], ["hammer", 1], ["nails", 24], ["plank", 6], ["lighter", 1], ["apple", 2], ["bandage", 1], ["school_bag", 1], ["can_opener", 1], ["soap", 1], ["plaster", 4], ["wool_socks", 1]]:
			var inv := world.container_inv(cs[r.randi_range(0, cs.size() - 1)])
			var keep := inv.capacity; inv.capacity = INF
			inv.add(String(give[0]), int(give[1])); inv.capacity = keep
	var sp: Dictionary = WorldData.info.spawn
	p.pos = Vector3(sp.x, WorldData.ground_y(sp.x, sp.z) + 0.1, sp.z)
	p.yaw = PI * 0.75
	game_min = 8.0 * 60.0 + 30.0
	objective = 0
	if zombies != null and zombies.has_method("populate"):
		zombies.clear()
		zombies.populate(world.buildings)
		_scale_population(float(Settings.v("zombie_count")))
	_start_play()
	_mods("mod_started", [true])

## the "zombie numbers" difficulty dial: thins the valley's population or thickens it, once, as a game starts
func _scale_population(k: float) -> void:
	if zombies == null or absf(k - 1.0) < 0.02 or not zombies.has_method("remove"):
		return
	var all: Array = zombies.list.duplicate()
	for z in all:
		if k < 1.0:
			if rng.randf() > k: zombies.remove(z)
		elif rng.randf() < k - 1.0:
			zombies.spawn(z.pos.x + rng.randf_range(-1.5, 1.5), z.pos.z + rng.randf_range(-1.5, 1.5), int(z.type), 0, {"y": z.pos.y})

func _die() -> void:
	state = "dead"
	Sfx.play("player_death")
	Input.mouse_mode = Input.MOUSE_MODE_VISIBLE
	var st := player.stats
	hud.show_menu("dead", "%s\nYou lasted %d days and %d hours, and put down %d of the dead." % [st.death_cause, int(st.hours_survived / 24.0), int(fmod(st.hours_survived, 24.0)), player.kills])
	if has_save():
		DirAccess.remove_absolute(ProjectSettings.globalize_path(SAVE_PATH))

# ------------------------------------------------------------------ input
func _unhandled_input(ev: InputEvent) -> void:
	if state != "play":
		return
	if hud.actions != null and hud.actions.is_open() and hud.actions.input(ev):
		return
	if ev is InputEventMouseMotion and Input.mouse_mode == Input.MOUSE_MODE_CAPTURED:
		var sens := 0.0022 * float(Settings.v("mouse_sens")) * lerpf(1.0, float(Settings.v("ads_sens")), vm.ads)
		player.yaw -= ev.relative.x * sens
		player.pitch = clampf(player.pitch - ev.relative.y * sens * (-1.0 if Settings.v("invert_y") else 1.0), -1.5, 1.5)
		_mouse += ev.relative
	for mk in modules:
		if modules[mk].has_method("mod_input") and modules[mk].mod_input(ev):
			return
	# every key here is whatever the player bound it to (Settings); Esc always backs out of a window
	if (ev is InputEventKey or ev is InputEventMouseButton) and ev.pressed and not ev.is_echo():
		var S := Settings
		var esc: bool = ev is InputEventKey and ev.physical_keycode == KEY_ESCAPE
		var slot := S.hotbar_index(ev)
		if hud.is_open():
			if ev is InputEventMouseButton and not esc and not (S.is_action(ev, "inventory") or S.is_action(ev, "health") or S.is_action(ev, "take_all") or slot >= 0):
				pass
			elif esc or S.is_action(ev, "pause") or S.is_action(ev, "inventory") or (S.is_action(ev, "health") and hud.window_kind == "health") or (S.is_action(ev, "interact") and hud.window_kind == "inv" and ev is InputEventKey):
				_resume()
			elif S.is_action(ev, "take_all") and hud.window_kind == "inv" and hud.container != null:
				_take_all()
			elif slot >= 0 and hud.window_kind == "inv" and not hud.hover_in_container:
				_assign_hotbar(hud.hover_uid, slot)
			return
		if ev is InputEventMouseButton and ev.button_index in [MOUSE_BUTTON_WHEEL_UP, MOUSE_BUTTON_WHEEL_DOWN] and action == null and not player.sleeping and (Input.mouse_mode == Input.MOUSE_MODE_CAPTURED or S.pad.force == true):
			cycle_hotbar(-1 if ev.button_index == MOUSE_BUTTON_WHEEL_UP else 1); return
		if esc or S.is_action(ev, "pause"):
			paused = true
			Input.mouse_mode = Input.MOUSE_MODE_VISIBLE; hud.show_menu("pause")
		elif Input.mouse_mode != Input.MOUSE_MODE_CAPTURED and ev is InputEventMouseButton:
			pass                                 # a click that only takes the pointer back
		elif S.is_action(ev, "inventory"): _open_inventory(null)
		elif S.is_action(ev, "health"):
			Input.mouse_mode = Input.MOUSE_MODE_VISIBLE; hud.open_health()
		elif S.is_action(ev, "interact"): _press_interact()
		elif S.is_action(ev, "flashlight"): _toggle_flashlight()
		elif S.is_action(ev, "bandage"): quick_heal()
		elif S.is_action(ev, "reload"): _start_reload()
		elif S.is_action(ev, "crouch"):
			if S.v("toggle_crouch"): player.crouch = not player.crouch
		elif S.is_action(ev, "jump"): player.jump()
		elif S.is_action(ev, "save"): save_game(false)
		elif slot >= 0: select_hotbar(slot)
	if ev is InputEventMouseButton and ev.pressed and Input.mouse_mode != Input.MOUSE_MODE_CAPTURED and not hud.is_open():
		Input.mouse_mode = Input.MOUSE_MODE_CAPTURED

func _open_inventory(cont) -> void:
	if cont is Dictionary and cont.get("ref") is Dictionary: _mods("mod_opened", [cont.ref])
	Input.mouse_mode = Input.MOUSE_MODE_VISIBLE
	hud.open_inventory(cont)

func _assign_hotbar(uid: int, slot: int) -> void:
	var s = player.inv.by_uid(uid)
	if s == null:
		return
	for i in 8:
		if player.hotbar[i] != null and int(player.hotbar[i]) == uid:
			player.hotbar[i] = null
	player.hotbar[slot] = uid
	hud.refresh()

# ------------------------------------------------------------------ frame
func _process(dt: float) -> void:
	# a landed blow holds the world still for a few frames
	if _hitstop > 0.0:
		_hitstop -= dt / maxf(Engine.time_scale, 0.01)
		Engine.time_scale = 0.12 if _hitstop > 0.0 else 1.0
	dt = minf(dt, 0.1)
	time += dt
	if state == "loading":
		return
	if state == "menu":
		_menu_frame(dt)
		return
	if paused and state == "play":
		if not hud.is_open(): paused = false       # the menu was closed some other way
		else:
			hud.update_hud(dt)
			return
	if state == "dead":
		sky.set_time(hours())
		return
	var p := player
	var ui_open := hud.is_open() or Input.mouse_mode != Input.MOUSE_MODE_CAPTURED
	var blocked := false
	for mk in modules:
		if modules[mk].has_method("mod_blocks_control") and modules[mk].mod_blocks_control(): blocked = true
	day_len = float(Settings.v("day_len"))
	var dt_min := dt * 1440.0 / (day_len * 60.0)
	if p.sleeping:
		dt_min *= 40.0
	game_min += dt_min
	if not Settings.v("toggle_crouch"):
		p.crouch = not ui_open and not blocked and Settings.key_down("crouch")       # hold to crouch
	p.update(dt, not ui_open and not blocked, game_min)
	_mods("mod_process", [dt, dt_min, ui_open])
	if p.stepped:
		Sfx.play("footstep_wood" if p.inside else ("footstep_road" if _on_road(p.pos) else "footstep_grass"), {"volume": (0.35 if p.crouch else (1.0 if p.sprinting else 0.65)) * (1.2 if p.landed > 0.0 else 1.0)})
	var exertion := 1.0 if p.sprinting else (0.6 if swing_timer > 0.0 else (0.2 if p.moving else 0.0))
	var seen := 0
	if zombies != null:
		seen = int(zombies.get("seen_count")) if zombies.get("seen_count") != null else 0
	var ev: Array = p.stats.update(dt, dt_min / 60.0, {"moving": p.moving, "sprinting": p.sprinting, "exertion": exertion, "ambient_temp": ambient_temp(), "insulation": p.insulation(), "near_fire": _near_fire(), "indoors": _sheltered(), "raining": (modules.weather.rain_on_player() if modules.has("weather") else 0.0), "rain_protect": _rain_protect(), "sleeping": p.sleeping, "fitness": float(p.level("fitness")), "traits": p.traits, "weight_ratio": p.weight_ratio(), "zombies_seen": seen, "in_light": sky.daylight > 0.4 or _near_fire(), "bloody_hands": p.bloody > 0.5, "needs_rate": float(Settings.v("needs_rate")), "busy": action != null or ui_open, "company": _company()})
	for e in ev:
		if e == "dead":
			_die(); return
		elif e == "cured": hud.notify("The fever has broken. The serum worked.", "good")
		elif e in ["cough", "sneeze", "cold", "cold_over"] and modules.has("sys_body"): modules.sys_body.body_event(e)
		elif String(e).begins_with("healed:"): hud.notify("Your %s has healed." % String(e).substr(7).to_lower(), "good")
	_update_combat(dt, ui_open)
	_update_action(dt)
	_update_doors(dt)
	_age_food(dt_min)
	if not ui_open:
		target = _find_interact() if not _mod_any("mod_blocks_target") else null
		hud.crosshair.visible = target != null or not _mod_any("mod_blocks_target")
		hud.set_prompt(_prompt(target), target != null and _many(target))
	else:
		hud.set_prompt("")
	_update_hold(dt, ui_open)
	if zombies != null:
		loud_t = maxf(0.0, loud_t - dt * 8.0)
		_groan_t -= dt
		if _groan_t <= 0.0:
			_groan_t = rng.randf_range(2.5, 7.0)
			var near: Array = []
			for z in zombies.list:
				if String(z.state) != "dead" and String(z.state) != "dormant" and z.pos.distance_squared_to(p.pos) < 1300.0: near.append(z)
			_groan_t /= 1.0 + 0.3 * mini(near.size(), 10)          # the more of them, the more of it
			if not near.is_empty():
				var gz = near[rng.randi() % near.size()]           # each has its own throat
				Sfx.play("zombie_alert" if String(gz.state) in ["chase", "attack"] else "zombie_groan", {"pos": gz.pos + Vector3(0, 1.5, 0), "pitch": _throat(gz)})
		var host := {"player_pos": p.pos, "player_eye": p.eye(), "player_noise": maxf(p.noise, loud_t), "player_visibility": p.visibility, "player_alive": true, "player_inside": p.inside, "player_bleeding": p.stats.bleeding() > 0.3, "base_center": null, "base_heat": 0.0, "daylight": sky.daylight, "hours": hours(), "day": day(), "luck": 0.0, "camera_pos": cam.global_position}
		_mods("mod_zombie_host", [host])
		zombies.update(dt, dt_min, host)
	# camera
	var shake := Vector3(rng.randf_range(-1, 1), rng.randf_range(-1, 1), 0.0) * p.cam_shake * 0.03 * float(Settings.v("cam_shake"))
	cam.position = p.eye() + (Basis(Vector3.UP, p.yaw) * p.head_bob if Settings.v("head_bob") else Vector3.ZERO) + shake
	cam.rotation = Vector3(p.pitch, p.yaw, 0.0) + vm.view * float(Settings.v("cam_shake"))          # the head goes along with a blow
	cam.fov = lerpf(cam.fov, (float(Settings.v("fov")) + (6.0 if p.sprinting else 0.0)) * (1.0 - 0.22 * vm.ads), 1.0 - exp(-dt * 8.0))
	_mod_any("mod_camera", [cam, dt])
	vm.visible = not _mod_any("mod_hides_arms")
	var es = p.equipped_stack()
	vm.set_item(String(es.id) if es != null else "")
	if es != null and float(es.get("gore", 0.0)) > 0.0:
		if p.bloody < _bloody_was - 0.02: es["gore"] = maxf(0.0, float(es.gore) - (_bloody_was - p.bloody) * 1.2)       # washed along with the hands
		if not p.inside and modules.has("weather") and float(modules.weather.get("rain")) > 0.1: es["gore"] = maxf(0.0, float(es.gore) - dt * 0.006 * float(modules.weather.rain))
	_bloody_was = p.bloody
	vm.show_gore(float(es.get("gore", 0.0)) if es != null else 0.0)
	vm.want_ads = not ui_open and Settings.key_down("aim")
	vm.running = p.sprinting; vm.chain = not ui_open and Settings.key_down("attack"); vm.wall = float(WorldData.raycast(p.eye(), p.forward(), 1.8).t)
	vm.update(dt, _mouse, p.speed, p.on_ground)
	_mouse = Vector2.ZERO
	_update_flashlight(dt)
	Sfx.indoor = p.inside; Sfx.ears = p.eye(); Sfx.wall = WorldData.blocked
	_hit_fx = maxf(0.0, _hit_fx - dt * 1.6)
	post_mat.set_shader_parameter("hit", _hit_fx)
	post_mat.set_shader_parameter("hurt", clampf((45.0 - p.stats.health()) / 45.0, 0.0, 1.0))
	post_mat.set_shader_parameter("night", 1.0 - sky.daylight)
	# colour drains as you weaken
	sky.env.adjustment_saturation = lerpf(1.05, 0.35, clampf((40.0 - p.stats.health()) / 40.0, 0.0, 1.0))
	sky.indoor = move_toward(sky.indoor, 1.0 if p.inside else 0.0, dt * 1.5)
	_apply_view_settings()
	sky.set_time(hours(), [0.0, 1.0, 0.2, -0.3][season()])
	if world.grass_mat != null:
		world.grass_mat.set_shader_parameter("player_pos", p.pos)
		world.grass_mat.set_shader_parameter("flowers", [0.3, 0.0, 1.0, 0.75][season()])
	_objectives()
	hud.update_hud(dt)
	var every := clampf(float(Settings.v("autosave_hours")), 0.5, 24.0) * 60.0
	autosave_at = minf(autosave_at, game_min + every)        # a shorter interval takes effect at once
	if game_min > autosave_at:
		autosave_at = game_min + every
		if Settings.v("autosave"): save_game(true)

var _view_sig := ""
var _keyart := ResourceLoader.exists("res://assets/ui/keyart.png")
## graphics options that live on the viewport rather than in the environment
func _apply_view_settings() -> void:
	var S := Settings
	var sig := "%s|%s|%s|%s|%s|%s|%s|%s|%s" % [S.v("aa"), S.v("render_scale"), S.v("upscaler"), S.v("grass"), S.v("veg_dist"), S.v("view_dist"), S.v("aniso"), S.v("film_grain"), S.v("vignette")]
	if sig == _view_sig:
		return
	_view_sig = sig
	var vp := get_viewport()
	var aa := String(S.v("aa"))
	vp.msaa_3d = Viewport.MSAA_4X if aa == "msaa4" else (Viewport.MSAA_2X if aa == "msaa2" else Viewport.MSAA_DISABLED)
	vp.screen_space_aa = Viewport.SCREEN_SPACE_AA_FXAA if aa == "fxaa" else Viewport.SCREEN_SPACE_AA_DISABLED
	vp.use_taa = aa == "taa"
	var up := String(S.v("upscaler"))
	vp.scaling_3d_mode = Viewport.SCALING_3D_MODE_FSR2 if up == "fsr2" else (Viewport.SCALING_3D_MODE_FSR if up == "fsr" else Viewport.SCALING_3D_MODE_BILINEAR)
	vp.scaling_3d_scale = clampf(float(S.v("render_scale")), 0.5, 1.0)
	var an := int(float(S.v("aniso")))
	vp.anisotropic_filtering_level = Viewport.ANISOTROPY_16X if an >= 16 else (Viewport.ANISOTROPY_8X if an >= 8 else (Viewport.ANISOTROPY_4X if an >= 4 else (Viewport.ANISOTROPY_2X if an >= 2 else Viewport.ANISOTROPY_DISABLED)))
	if world.grass != null:
		var mm: MultiMesh = world.grass.multimesh
		mm.visible_instance_count = int(mm.instance_count * clampf(float(S.v("grass")), 0.0, 1.0))
	world.set_veg_distance(float(S.v("veg_dist")))
	# view distance: the far plane comes in, and haze thickens so the world fades out instead of ending
	var vd := clampf(float(S.v("view_dist")), 0.4, 1.0)
	cam.far = lerpf(420.0, 1400.0, (vd - 0.4) / 0.6)
	sky.view_fog = (1.0 - vd) * 0.006
	post_mat.set_shader_parameter("grain", clampf(float(S.v("film_grain")), 0.0, 1.0) * 0.06)
	post_mat.set_shader_parameter("vignette", clampf(float(S.v("vignette")), 0.0, 1.0) * 0.6)

func _menu_frame(_dt: float) -> void:
	_apply_view_settings()
	# nothing of the valley shows through the key art, so don't spend a graphics card on it
	if not flat: get_viewport().disable_3d = _keyart
	var a := time * 0.03
	var c := Vector3(0.0, 0.0, 0.0); c.y = WorldData.height_at(0.0, 0.0)
	var pos := c + Vector3(cos(a) * 150.0, 46.0, sin(a) * 150.0)
	cam.look_at_from_position(pos, c + Vector3(0, 6, 0), Vector3.UP)
	sky.set_time(17.6)

func _objectives() -> void:
	var p := player
	if objective == 0 and p.inv.count("bat") + p.inv.count("canned_beans") > 0: objective = 1
	elif objective == 1 and p.equipped_stack() != null and Items.def(p.equipped_stack().id).has("weapon"): objective = 2
	elif objective == 2 and p.pos.x > float(WorldData.info.town.x0) - 10.0: objective = 3

## how high a dead one's voice lies: the big ones low, and no two alike
func _throat(z) -> float:
	return (0.74 if int(z.type) in [2, 5] else 1.0) * (0.88 + 0.26 * fposmod(float(z.id) * 0.618, 1.0))

func _on_road(pos: Vector3) -> bool:
	for r in WorldData.info.roads:
		var a := Vector2(float(r.ax), float(r.az)); var b := Vector2(float(r.bx), float(r.bz)); var q := Vector2(pos.x, pos.z)
		var ab := b - a
		var t := clampf((q - a).dot(ab) / maxf(0.001, ab.length_squared()), 0.0, 1.0)
		if q.distance_to(a + ab * t) < float(r.w) * 0.5:
			return true
	return false

func _age_food(dt_min: float) -> void:
	_food_tick += dt_min
	if _food_tick < 30.0:
		return
	var days := _food_tick / 1440.0
	_food_tick = 0.0
	for s in player.inv.stacks:
		if s.has("age"):
			s.age = float(s.age) + days

# ------------------------------------------------------------------ timed actions
func start_action(label: String, dur: float, done: Callable, cancel_on_move := false) -> void:
	action = {"label": label, "dur": dur, "t": 0.0, "cancel_on_move": cancel_on_move, "done": done}

func cancel_action(why := "") -> void:
	if action != null:
		action = null; hud.set_action("", 0.0)
		if why != "": hud.notify(why, "bad")

func _update_action(dt: float) -> void:
	if action == null:
		return
	if action.cancel_on_move and player.moving and player.speed > 1.0:
		cancel_action(); return
	action.t = float(action.t) + dt
	hud.set_action(String(action.label), float(action.t) / float(action.dur))
	if float(action.t) >= float(action.dur):
		var done: Callable = action.done
		action = null; hud.set_action("", 0.0)
		done.call()
		hud.refresh()

# ------------------------------------------------------------------ interaction
func _box_ray(origin: Vector3, dir: Vector3, mn: Vector3, mx: Vector3, max_t: float) -> float:
	var tmin := 0.0; var tmax := max_t
	for a in 3:
		if absf(dir[a]) < 1e-9:
			if origin[a] < mn[a] or origin[a] > mx[a]: return INF
			continue
		var t1 := (mn[a] - origin[a]) / dir[a]; var t2 := (mx[a] - origin[a]) / dir[a]
		if t1 > t2:
			var tt := t1; t1 = t2; t2 = tt
		tmin = maxf(tmin, t1); tmax = minf(tmax, t2)
		if tmin > tmax: return INF
	return tmin

var _frames_near: Array = []
var _frames_t := -1.0
var look_hit: Dictionary = {}       # the ray straight ahead this frame: {t, obj}

func _find_interact():
	var p := player
	var eye := p.eye(); var fwd := p.forward()
	const RANGE := 2.6
	var hit: Dictionary = WorldData.raycast(eye, fwd, RANGE + 0.5)
	var wall_t: float = hit.t
	look_hit = hit
	# furniture may stand a little behind its own box; a wall or a shut door hides whatever is behind it
	var slack := 0.0 if hit.obj != null and hit.obj is WorldData.Box and String(hit.obj.tag) in ["wall", "door", "window"] else 0.6
	var best = null
	var best_t := RANGE
	if hit.obj != null and hit.obj is WorldData.Box and hit.obj.ref is Dictionary and wall_t < RANGE:
		var ref: Dictionary = hit.obj.ref
		if ref.get("kind", "") in ["door", "window"]:
			best = ref; best_t = wall_t
	# open doors have no solid box: test their frame directly
	for id in world.doors:
		var d: Dictionary = world.doors[id]
		if not d.open or d.box == null: continue
		if absf(float(d.data.cx) - p.pos.x) > 4.0 or absf(float(d.data.cz) - p.pos.z) > 4.0: continue
		var t := _box_ray(eye, fwd, d.box.min - Vector3(0.25, 0, 0.25), d.box.max + Vector3(0.25, 0, 0.25), RANGE)
		if t < best_t:
			best = d; best_t = t
	# so is an empty window frame
	if time - _frames_t > 0.4:
		_frames_t = time; _frames_near = []
		for id in world.windows:
			var w: Dictionary = world.windows[id]
			if w.broken and w.box != null and absf(float(w.data.cx) - p.pos.x) < 5.0 and absf(float(w.data.cz) - p.pos.z) < 5.0: _frames_near.append(w)
	for w in _frames_near:
		if w.box.solid: continue                 # boarded up: the boards answer the ray themselves
		var tw := _box_ray(eye, fwd, w.box.min, w.box.max, RANGE)
		if tw < best_t and tw <= wall_t + 0.05:
			best = w; best_t = tw
	for c in world.containers + world.drops:
		var cp: Vector3 = c.pos_v
		if absf(cp.x - p.pos.x) > 3.5 or absf(cp.z - p.pos.z) > 3.5 or absf(cp.y - eye.y) > 2.5: continue
		var h: Vector3 = c.half_v + Vector3(0.12, 0.12, 0.12)
		var t2 := _box_ray(eye, fwd, cp - h, cp + h, RANGE)
		if t2 < best_t and t2 <= wall_t + slack:
			best = c; best_t = t2
	for mk in modules:
		if modules[mk].has_method("mod_interact"):
			var cand: Dictionary = modules[mk].mod_interact(eye, fwd, RANGE, wall_t)
			if not cand.is_empty() and float(cand.get("t", INF)) < best_t:
				best = cand; best["kind"] = "module"; best["prompt"] = String(cand.get("prompt", "")); best_t = float(cand.t)
	if best == null and p.pitch < -0.25 and WorldData.near_water(p.pos.x + fwd.x * 1.5, p.pos.z + fwd.z * 1.5):
		best = {"kind": "water"}
	return best

func _prompt(t) -> String:
	if t == null:
		return ""
	match String(t.get("kind", "")):
		"door":
			if t.locked and not t.open: return "[E]  Force the locked door"
			return "[E]  Close door" if t.open else "[E]  Open door"
		"window": return "" if actions_for(t).is_empty() else "[E]  %s" % String(actions_for(t)[0].label)
		"container":
			return "[E]  Search %s" % String(t.label) if not t.get("searched", false) else "[E]  Open %s" % String(t.label)
		"drop": return "[E]  Pick through the %s" % String(t.label).to_lower()
		"water": return "[E]  Drink from the lake"
		"module": return String(t.prompt)
	return ""

## Everything that can be done with the thing looked at: the plain act first, then what the modules add.
func actions_for(t) -> Array:
	var out: Array = []
	if not (t is Dictionary):
		return out
	if t.has("actions"):
		out = t.actions.duplicate()
	elif String(t.get("kind", "")) != "window":          # a window's own prompt is the first line of this very list
		var label := _prompt(t)
		var cut := label.find("]")
		label = label.substr(cut + 1).strip_edges() if label.begins_with("[") else label
		if label != "": out.append({"label": label, "act": _interact})
	for mk in modules:
		if modules[mk].has_method("mod_actions"): modules[mk].mod_actions(t, out)
	return out

var _held = null                   # what the interact key went down on
var _held_t := 0.0

var _many_for = null
var _many_is := false
var _many_t := 0.0
## is there more than one thing to do with it? (asked anew only when the target changes, or every half second)
func _many(t) -> bool:
	if not _same_target(t, _many_for) or time - _many_t > 0.5:
		_many_for = t; _many_t = time; _many_is = actions_for(t).size() > 1
	return _many_is

func _press_interact() -> void:
	if target == null or action != null:
		return
	if actions_for(target).size() < 2:
		_tap(); return
	_held = target; _held_t = 0.0

func _same_target(a, b) -> bool:
	if a == null or b == null: return false
	if a.has("key") and b.has("key"): return a.key == b.key
	if a.get("kind", "") == "module" and b.get("kind", "") == "module": return a.prompt == b.prompt
	return is_same(a, b)

## tap: the plain act. Hold: the list opens, and letting go does what is chosen in it.
func _update_hold(dt: float, ui_open: bool) -> void:
	if _held == null:
		return
	if ui_open or action != null or not (_same_target(target, _held) or hud.actions.is_open()):
		_held = null; hud.actions.close(); return
	if Settings.key_down("interact"):
		_held_t += dt
		if _held_t > 0.2 and not hud.actions.is_open():
			hud.actions.open(String(_held.get("title", _held.get("label", "Door" if String(_held.get("kind", "")) == "door" else ("Window" if String(_held.get("kind", "")) == "window" else "")))), String(_held.get("note", "")), actions_for(_held))
		return
	var was: bool = hud.actions.is_open()
	var pick = hud.actions.close()
	_held = null
	if not was: _tap()
	elif pick is Dictionary:
		if String(pick.get("off", "")) != "": hud.notify(String(pick.off), "bad")
		elif pick.act is Callable:
			_hand_out(String(pick.get("label", ""))); pick.act.call()

func _tap() -> void:
	if target != null and action == null: _hand_out(_prompt(target))
	_interact()

## the player's hand goes out to what is being used; what it does there follows from the words for it
func _hand_out(label: String) -> void:
	if not modules.has("arms") or vm.swing_t > 0.0 or vm.reload_t > 0.0: return
	var s := label.to_lower(); var how := "press"
	if "knock" in s: how = "knock"
	elif "door" in s: how = "push" if "close" in s or "shut" in s else "turn"
	elif "lock" in s or "tap" in s or "valve" in s or "stove" in s or "oven" in s or "ring" in s: how = "turn"
	elif "push" in s or "climb" in s or "smash" in s or "listen" in s: how = "push"
	elif "search" in s or "open" in s or "take" in s or "pick" in s or "curtain" in s or "loot" in s or "read" in s or "post" in s: how = "grab"
	var d: float = float(look_hit.get("t", 1.4)) if not look_hit.is_empty() else 1.4
	modules.arms.touch(player.eye() + player.forward() * minf(d, 1.6), how, 0.9 if how == "knock" else 0.5)

func _interact() -> void:
	var t = target
	if t == null or action != null:
		return
	if t.get("kind", "") == "window":
		var ws := actions_for(t)
		if not ws.is_empty() and String(ws[0].get("off", "")) == "": ws[0].act.call()
		return
	match String(t.get("kind", "")):
		"module":
			if t.act is Callable: t.act.call()
		"door":
			if t.locked and not t.open:
				var crowbar: bool = player.inv.has_tool("pry") or player.inv.count("crowbar") > 0
				start_action("Forcing the door…", 2.5 if crowbar else 6.0, func() -> void:
					t.locked = false; world.set_door(t, true); moving_doors.append(t); Sfx.play("wood_break", {"volume": 0.7})
					_noise(player.pos, 14.0)
					hud.notify("The lock gives way.", ""), true)
			else:
				world.set_door(t, not t.open)
				Sfx.play("door_open" if t.open else "door_close", {"pos": Vector3(float(t.data.cx), float(t.data.y) + 1.0, float(t.data.cz))})
				if not moving_doors.has(t): moving_doors.append(t)
				_noise(player.pos, 4.0)
		"container":
			var inv := world.container_inv(t)
			if not t.get("searched", false):
				var dur := 1.6 * (1.0 - player.level("scavenging") * 0.06)
				Sfx.play("search")
				start_action("Searching %s…" % String(t.label), dur, func() -> void:
					t["searched"] = true
					player.gain_xp("scavenging", 2.0, game_min)
					_open_inventory({"label": String(t.label), "inv": inv, "ref": t}), true)
			else:
				_open_inventory({"label": String(t.label), "inv": inv, "ref": t})
		"drop":
			_open_inventory({"label": String(t.label), "inv": t.inv, "ref": t})
		"water":
			Sfx.play("drink")
			start_action("Drinking…", 2.5, func() -> void:
				player.stats.thirst = clampf(player.stats.thirst + 35.0, 0.0, 100.0)
				if rng.randf() < 0.25:
					player.stats.food_poison = minf(1.0, player.stats.food_poison + 0.3); hud.notify("The water tastes of mud. Boil it next time.", "bad")
				var eb = player.inv.find("empty_bottle")
				if eb != null:
					player.inv.remove("empty_bottle", 1); player.inv.add("water_bottle", 1); hud.notify("Filled a bottle.", ""), true)

func _update_doors(dt: float) -> void:
	for i in range(moving_doors.size() - 1, -1, -1):
		var d: Dictionary = moving_doors[i]
		d.angle = lerpf(float(d.angle), float(d.target), 1.0 - exp(-dt * 12.0))
		world.apply_door(d)
		if absf(float(d.target) - float(d.angle)) < 0.01:
			moving_doors.remove_at(i)

func _noise(pos: Vector3, radius: float) -> void:
	if zombies != null and zombies.has_method("noise"):
		zombies.noise(pos, radius)

# ------------------------------------------------------------------ inventory actions
func _on_move_item(uid: int, to_container: bool) -> void:
	var cont = hud.container
	if cont == null:
		return
	if to_container: transfer(player.inv, cont.inv, uid, 1 << 20)
	else: transfer(cont.inv, player.inv, uid, 1 << 20)

func _take_all() -> void:
	var cont = hud.container
	if cont == null:
		return
	for s in cont.inv.stacks.duplicate():
		transfer(cont.inv, player.inv, int(s.uid), 1 << 20, true)
	hud.refresh()

func transfer(from: Inventory, to: Inventory, uid: int, n: int, quiet := false) -> bool:
	var s = from.by_uid(uid)
	if s == null:
		return false
	var d := Items.def(s.id)
	n = mini(n, int(s.n))
	var cap := to.capacity
	if to == player.inv:
		cap = player.capacity() * 1.8      # you may overload yourself, at a price
	if cap != INF:
		var free := cap - to.weight()
		n = mini(n, int(floor(free / maxf(0.001, float(d.weight)))))
		if n <= 0:
			if not quiet: hud.notify("Not enough room.", "bad")
			return false
	var part = from.remove_uid(uid, n)
	if part == null:
		return false
	var keep := to.capacity; to.capacity = INF
	to.add_stack(part); to.capacity = keep
	if not quiet: Sfx.play("pickup", {"volume": 0.4})
	if from == player.inv and player.equipped != null and int(player.equipped) == uid and from.by_uid(uid) == null:
		player.equipped = null
	if to == player.inv and (d.has("weapon") or String(s.id) == "flashlight"):
		var free_slot := -1
		for i in 8:
			if player.hotbar[i] == null or player.inv.by_uid(player.hotbar[i]) == null:
				free_slot = i; break
		if free_slot >= 0 and not player.hotbar.has(int(part.uid)):
			player.hotbar[free_slot] = int(part.uid)
	var cont = hud.container
	if cont != null and cont.get("ref") != null and String(cont.ref.get("kind", "")) == "drop" and cont.inv.stacks.is_empty():
		world.remove_drop(cont.ref)
		hud.close_window(); Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
		return true
	if cont != null and cont.get("ref") != null and String(cont.ref.get("kind", "")) == "drop": world.lay_out(cont.ref)
	if not quiet: hud.refresh()
	return true

func drop_stack(uid: int, n: int) -> void:
	var p := player
	var s = p.inv.remove_uid(uid, n)
	if s == null:
		return
	if p.equipped != null and int(p.equipped) == uid and p.inv.by_uid(uid) == null:
		p.equipped = null
	if not (modules.has("sys_things") and modules.sys_things.drop(s)):
		var inv := Inventory.new(); inv.add_stack(s)
		var f := p.forward(); f.y = 0.0
		world.drop_items(p.pos + f.normalized() * 0.8, inv)
		Sfx.play("drop")
	hud.refresh()

func take_off(slot: String) -> void:
	var st = player.worn.get(slot)
	if st == null: return
	player.worn[slot] = null
	player.inv.add_stack(st)
	Sfx.play("zipper")
	hud.refresh()

func give_or_drop(id: String, n: int) -> void:
	player.inv.add(id, n)
	hud.notify("+%d %s" % [n, String(Items.def(id).name)], "")

## the wheel: on to the next thing on the belt that can be held, and to empty hands between the last and the first
func cycle_hotbar(dir: int) -> void:
	var p := player; var uids: Array = [-1]; var at := 0
	for i in 8:
		var s = p.inv.by_uid(p.hotbar[i])
		if s == null or not (Items.def(s.id).has("weapon") or String(s.id) == "flashlight"): continue
		if p.equipped != null and int(p.equipped) == int(s.uid): at = uids.size()
		uids.append(int(s.uid))
	if uids.size() < 2: return
	var u: int = uids[posmod(at + dir, uids.size())]
	p.equipped = null if u < 0 else u
	Sfx.play("zipper", {"volume": 0.3}); _cancel_reload()

func select_hotbar(i: int) -> void:
	var p := player
	var s = p.inv.by_uid(p.hotbar[i])
	if s == null:
		p.hotbar[i] = null
		return
	var d := Items.def(s.id)
	if d.has("weapon") or String(s.id) == "flashlight":
		p.equipped = null if (p.equipped != null and int(p.equipped) == int(s.uid)) else int(s.uid)
		Sfx.play("zipper", {"volume": 0.4})
		_cancel_reload()
	else:
		use_item(int(s.uid))

func use_item(uid: int) -> void:
	var p := player
	var s = p.inv.by_uid(uid)
	if s == null or action != null:
		return
	var d := Items.def(s.id)
	var id := String(s.id)
	if _mod_any("mod_use", [s, d]):
		hud.refresh(); return
	if d.has("weapon") or id == "flashlight":
		p.equipped = null if (p.equipped != null and int(p.equipped) == uid) else uid
		hud.refresh(); return
	if d.has("cloth"):
		var slot := String(d.cloth.slot)
		var old = p.worn.get(slot)
		p.inv.remove_uid(uid, 1); p.worn[slot] = s
		if old != null: p.inv.add_stack(old)
		hud.refresh(); return
	var cat := String(d.cat)
	if cat == "food" or cat == "drink":
		var dur := 2.0 if cat == "drink" else 3.5
		vm.use(dur)
		Sfx.play("drink" if cat == "drink" else "eat")
		start_action("%s %s…" % ["Drinking" if cat == "drink" else "Eating", String(d.name)], dur, func() -> void:
			var st = p.inv.by_uid(uid)
			if st == null: return
			p.inv.remove_uid(uid, 1)
			var spoiled: bool = d.has("spoilDays") and float(st.get("age", 0.0)) > float(d.spoilDays)
			p.stats.hunger = clampf(p.stats.hunger + float(d.get("hunger", 0.0)) * (0.5 if spoiled else 1.0), 0.0, 100.0)
			p.stats.thirst = clampf(p.stats.thirst + float(d.get("thirst", 0.0)), 0.0, 100.0)
			p.stats.unhappy = clampf(p.stats.unhappy - float(d.get("mood", 0.0)) + (15.0 if spoiled else 0.0), 0.0, 100.0)
			var sick := float(d.get("sick", 0.0)) + (0.6 if spoiled else 0.0)
			if sick > 0.0 and rng.randf() < sick * (0.35 if p.traits.has("iron_gut") else 1.0):
				p.stats.food_poison = minf(1.0, p.stats.food_poison + 0.45); hud.notify("Your stomach turns…", "bad")
			if d.has("empties"): p.inv.add(String(d.empties)))
		return
	if d.has("med"):
		var med := String(d.med)
		if med == "painkiller":
			start_action("Taking painkillers…", 1.5, func() -> void: p.inv.remove_uid(uid, 1); p.stats.painkiller_hrs = 4.0); return
		if med == "antibiotic":
			start_action("Taking antibiotics…", 1.5, func() -> void: p.inv.remove_uid(uid, 1); p.stats.antibiotic_hrs = 12.0); return
		if med == "serum":
			start_action("Injecting serum…", 3.0, func() -> void:
				p.inv.remove_uid(uid, 1); p.stats.serum_hrs = 24.0
				if not p.stats.knox_infected: hud.notify("You are not infected. The serum is wasted on you.", "")); return
		var tgt := _auto_wound(med)
		if tgt.is_empty():
			hud.notify("No wound needs that right now. (H for the health panel)", ""); return
		treat(String(tgt[0]), int(tgt[1]), id); return
	if d.has("skillBook"):
		start_action("Reading %s…" % String(d.name), 8.0, func() -> void:
			p.book_until[String(d.skillBook)] = game_min + 1440.0
			p.stats.feel("Learned something", -8.0); p.stats.bored = maxf(0.0, p.stats.bored - 40.0)
			hud.notify("%s XP ×3 for the next day." % String(d.skillBook).capitalize(), "xp"); p.inv.remove_uid(uid, 1), true)
		return
	if id == "battery":
		var fl = p.inv.find("flashlight")
		if fl != null:
			fl.dur = 100.0; p.inv.remove_uid(uid, 1); hud.notify("Fresh batteries in the flashlight.", "good"); hud.refresh()
		return
	if id == "duct_tape":
		var es = p.equipped_stack()
		if es != null and Items.def(es.id).has("weapon") and es.has("dur"):
			var mx := float(Items.def(es.id).weapon.durability)
			es.dur = minf(mx, float(es.dur) + mx * 0.3); p.inv.remove_uid(uid, 1); hud.notify("Repaired your %s." % String(Items.def(es.id).name), "good"); hud.refresh()
		else:
			hud.notify("Equip a weapon to repair it with tape.", "")
		return
	hud.notify("You can't use %s directly." % String(d.name), "")

func _auto_wound(med: String) -> Array:
	var best: Array = []
	var score := 0.0
	for part in Stats.PARTS:
		var ws: Array = player.stats.parts[part[0]].wounds
		for i in ws.size():
			var w: Dictionary = ws[i]
			var s := 0.0
			if (med == "bandage" or med == "rag") and (not w.bandaged or w.dirty): s = float(w.bleed) + 0.1 + (0.5 if w.dirty else 0.0)
			if med == "disinfect" and float(w.infection) > 0.0: s = float(w.infection) + 0.2
			if med == "disinfect" and not w.bandaged and w.type != "fracture": s = maxf(s, 0.05)
			if med == "splint" and w.type == "fracture" and not w.splinted: s = 1.0
			if med == "suture" and w.type in ["laceration", "bite", "bullet"] and not w.stitched: s = 0.8
			if s > score:
				score = s; best = [part[0], i]
	return best

func treat(part: String, wi: int, item_id: String) -> void:
	if modules.has("sys_body"):
		modules.sys_body.treat(part, wi, item_id); return
	var p := player
	var d := Items.def(item_id)
	var ws: Array = p.stats.parts[part].wounds
	if wi >= ws.size() or p.inv.count(item_id) <= 0 or action != null:
		return
	var w: Dictionary = ws[wi]
	var med := String(d.get("med", ""))
	var dur := (6.0 if med == "suture" else (5.0 if med == "splint" else 3.0)) * (1.0 - p.level("firstaid") * 0.06)
	vm.use(dur)
	Sfx.play("bandage")
	start_action("Applying %s…" % String(d.name), dur, func() -> void:
		if not p.inv.remove(item_id, 1): return
		if med == "bandage" or med == "rag":
			w.bandaged = true; w.dirty = med == "rag"; w.bandageAge = 0.0
			if med == "bandage": w.infection = maxf(0.0, float(w.infection) - 0.05)
		if med == "disinfect":
			w.infection = 0.0; w.dirty = false
		if med == "splint": w.splinted = true
		if med == "suture":
			w.stitched = true; w.bleed = float(w.bleed) * 0.2
		p.gain_xp("firstaid", 5.0, game_min), true)

func quick_heal() -> void:
	var p := player
	var id := "bandage" if p.inv.count("bandage") > 0 else ("rag" if p.inv.count("rag") > 0 else "")
	var t := _auto_wound("bandage")
	if id != "" and not t.is_empty() and float(p.stats.parts[t[0]].wounds[t[1]].bleed) > 0.01:
		treat(String(t[0]), int(t[1]), id)
	else:
		hud.notify("Nothing to bandage." if id != "" else "No bandages or rags.", "")

# ------------------------------------------------------------------ light
func _toggle_flashlight() -> void:
	var fl = player.inv.find("flashlight")
	if fl == null:
		hud.notify("You have no flashlight.", ""); return
	if float(fl.get("dur", 0.0)) <= 0.0:
		hud.notify("The flashlight is dead. Use a battery.", "bad"); return
	player.flashlight_on = not player.flashlight_on
	Sfx.play("ui_click")

func _update_flashlight(dt: float) -> void:
	var fl = player.inv.find("flashlight")
	if fl == null or float(fl.get("dur", 0.0)) <= 0.0:
		player.flashlight_on = false
	if player.flashlight_on and fl != null:
		fl.dur = maxf(0.0, float(fl.dur) - dt * 0.12)
	torch.update(dt, player.flashlight_on, float(fl.dur) if fl != null else 0.0, vm != null and vm.current == "flashlight")

# ------------------------------------------------------------------ combat
func _weapon(st):
	if st == null:
		return null
	return Items.def(st.id).get("weapon")

func _update_combat(dt: float, ui_open: bool) -> void:
	var p := player
	fire_cooldown = maxf(0.0, fire_cooldown - dt); shove_cd = maxf(0.0, shove_cd - dt)
	if _shove_in > 0.0:
		_shove_in -= dt
		if _shove_in <= 0.0: _shoved()
	if swing_timer > 0.0:
		swing_timer -= dt
		if _whoosh != "" and swing_timer <= swing_hit_at + (0.18 if _whoosh == "swing_heavy" else 0.09):
			# the air is loudest where the blow is fastest: just before it lands
			Sfx.play(_whoosh, {"volume": 0.8}); _whoosh = ""
		if not swing_hit_done and swing_timer <= swing_hit_at:
			swing_hit_done = true; _melee_hit()
	if reloading > 0.0:
		reloading -= dt
		if reloading <= 0.0: _finish_reload()
	if ui_open or action != null or p.sleeping:
		return
	for mk in modules:
		if modules[mk].has_method("mod_blocks_attack") and modules[mk].mod_blocks_attack():
			_lmb_was = true; _rmb_was = true
			return
	var st = p.equipped_stack()
	var w = _weapon(st)
	var lmb := Settings.key_down("attack")
	var rmb := Settings.key_down("aim")
	if lmb:
		if w != null and String(w.kind) == "firearm":
			if fire_cooldown <= 0.0 and reloading <= 0.0 and (bool(w.get("auto", false)) or not _lmb_was):
				_fire(st)
		elif swing_timer <= 0.0 and fire_cooldown <= 0.0:
			_start_swing(st)
	if rmb and not _rmb_was and (w == null or String(w.kind) != "firearm") and shove_cd <= 0.0:
		_shove()
	_lmb_was = lmb; _rmb_was = rmb
var _whoosh := ""
var _bloody_was := 0.0
var _lmb_was := false
var _rmb_was := false

func _start_swing(st) -> void:
	var p := player
	var w = _weapon(st)
	if st != null and w != null and _mod_any("mod_fire", [st, w]):
		return
	var cost: float = float(w.stamina) if w != null else 2.0
	if p.stats.stamina < cost * 0.5:
		return
	var skill := p.level("blade" if (w != null and String(w.kind) == "blade") else "blunt") if w != null else 0
	var spd: float = (float(w.speed) if w != null else 2.2) * (1.0 + skill * 0.04) * (0.6 if p.stats.stamina < 10.0 else 1.0)
	var dur := 1.0 / spd
	swing_timer = dur; swing_hit_at = dur * 0.58; swing_hit_done = false; swing_stack = st
	p.stats.stamina -= cost
	# what is it aimed at? A tree is cut from the side, what lies on the ground is struck from above
	var met: Dictionary = WorldData.raycast(p.eye(), p.forward(), (float(w.range) if w != null else 1.4) + 0.3)
	vm.swing(dur, vm.next_move(p.pitch < -0.62, met.obj is WorldData.Circle and String(met.obj.kind) == "tree"))
	if modules.has("sys_body"): modules.sys_body.swung(w)
	_whoosh = "swing_heavy" if (w != null and float(w.speed) < 0.9) else "swing"

func zombies_in_arc(origin: Vector3, dir: Vector3, reach: float, min_cos: float) -> Array:
	var out: Array = []
	if zombies == null:
		return out
	for z in zombies.list:
		if String(z.state) == "dead":
			continue
		var v := Vector3(z.pos.x - origin.x, 0.0, z.pos.z - origin.z)
		var dist := v.length()
		if dist > reach + 0.35 or absf(z.pos.y + 1.0 - origin.y) > 1.6:
			continue
		if dist > 0.6 and (v / dist).dot(dir) < min_cos:
			continue
		out.append([dist, z])
	out.sort_custom(func(a, b) -> bool: return a[0] < b[0])
	return out.map(func(e): return e[1])

func _melee_hit() -> void:
	var p := player
	var st = swing_stack
	var w = _weapon(st)
	var eye := p.eye(); var fwd := p.forward()
	var flat := Vector3(fwd.x, 0.0, fwd.z).normalized()
	var reach: float = float(w.range) if w != null else 1.4
	var skill_id := "blade" if (w != null and String(w.kind) == "blade") else "blunt"
	var skill := p.level(skill_id) if w != null else 0
	var targets := zombies_in_arc(eye, flat, reach, 0.55)
	if not targets.is_empty():
		var max_hits := 2 if (w != null and String(w.model) in ["machete", "sledgehammer", "bat", "bat_nails"]) else 1
		for i in mini(max_hits, targets.size()):
			var z = targets[i]
			var ray = zombies.raycast(eye, fwd, reach + 0.6)
			var head: bool = (ray != null and ray.get("zombie") == z and int(ray.get("part", 1)) == 0) or rng.randf() < 0.08 + skill * 0.015
			var dmg: float = (float(w.damage) if w != null else 9.0) * (1.0 + skill * 0.07) * (1.0 + p.level("strength") * 0.04) * p.stats.melee_mult() * rng.randf_range(0.85, 1.15) * (0.5 if i > 0 else 1.0)
			if w != null and String(w.kind) == "blade" and head: dmg *= 1.3
			var dir := Vector3(z.pos.x - p.pos.x, 0.0, z.pos.z - p.pos.z).normalized()
			if w != null:                        # they go the way the blow was going
				var across: Vector3 = Basis(Vector3.UP, p.yaw) * vm.blow(); across.y = 0.0; dir = (dir + across * 0.9).normalized()
			var lay := _lies(z)
			var killed: bool = zombies.damage(z, dmg, dir, {"head": head, "knock": (float(w.knock) if w != null else 0.5) * 1.5, "by_player": true})
			hud.hitmark(killed)
			var at := _wound_at(z, eye, fwd, head, lay)
			_flesh(w, at, head); fx.blood(at, dir if not lay else dir * 0.5 + Vector3.UP)
			_hitstop = (0.07 if killed else 0.045) + (0.03 if w != null and float(w.knock) >= 2.0 else 0.0)
			if i == 0: vm.struck("flesh")
			if rng.randf() < 0.4: fx.blood_pool(z.pos + dir * 0.5, 0.8)
			p.gain_xp(skill_id, 8.0 if killed else 3.0, game_min); p.gain_xp("strength", 1.0, game_min)
			p.bloody = minf(1.0, p.bloody + 0.1); stain_weapon(st, 0.20 if head else 0.13)
		_noise(p.pos, float(w.noise) if w != null else 4.0)
		if st != null and w != null: _wear(st, 1.0)
		p.cam_shake = maxf(p.cam_shake, 0.15)
		return
	var base_dmg: float = (float(w.damage) if w != null else 9.0) * (1.0 + skill * 0.07) * (1.0 + p.level("strength") * 0.04) * p.stats.melee_mult() * rng.randf_range(0.85, 1.15)
	if _mod_any("mod_melee", [eye, flat, reach, base_dmg, w]):
		if st != null and w != null: _wear(st, 1.0)
		_hitstop = 0.045; p.cam_shake = maxf(p.cam_shake, 0.12); vm.struck("flesh")
		return
	var hit: Dictionary = WorldData.raycast(eye, fwd, reach + 0.3)
	if hit.obj != null:
		if hit.obj is WorldData.Circle:
			var c: WorldData.Circle = hit.obj
			var at := eye + fwd * maxf(0.2, float(hit.t)); var back := -flat + Vector3(0, 0.55, 0)
			var grows: bool = c.kind in ["tree", "bush", "rock", "log"]          # (the rest are posts, props and trunks just felled)
			_struck_nature(world.veg_kind(int(c.ref)) if grows else String(c.kind) if c.kind in ["ore", "stump", "post", "prop"] else "log", w, at, back)
			if c.kind == "ore": _hit_ore(int(c.ref), w)
			elif c.kind == "stump": _hit_stump(int(c.ref), w)
			elif grows: _hit_veg(int(c.ref), w, at)
			if st != null and w != null: _wear(st, 1.0)
			var bites: bool = c.kind in ["tree", "stump"] and w != null and w.has("tree"); vm.struck("stick" if bites else "hard"); _hitstop = 0.05 if bites else 0.03; p.cam_shake = maxf(p.cam_shake, 0.10)
			return
		p.cam_shake = maxf(p.cam_shake, 0.12); vm.struck("hard")
		if hit.obj.ref is Dictionary and String(hit.obj.ref.get("kind", "")) == "vehicle":
			_mods("mod_struck", [hit.obj.ref, eye + fwd * float(hit.t), base_dmg, false]); _hitstop = 0.04
			if st != null and w != null: _wear(st, 1.5)
			return
		Sfx.play("hit_wood", {"volume": 0.7}); fx.dust(eye + fwd * float(hit.t)); _hitstop = 0.03
		if w != null and not String(w.model) in ["bat", "generic"]: Sfx.play("hit_metal", {"volume": 0.35}); fx.sparks(eye + fwd * (float(hit.t) - 0.03), -fwd + Vector3(0, 0.4, 0))
		_noise(p.pos, 5.0)
		var ref = hit.obj.ref
		if ref is Dictionary and String(ref.get("kind", "")) == "window" and not ref.broken:
			_break_window(ref)

## what is hit with gets bloody, and stays so until it is washed
func stain_weapon(st, k: float) -> void:
	if st != null and Items.def(st.id).has("weapon") and String(Items.def(st.id).weapon.kind) != "firearm": st["gore"] = minf(1.0, float(st.get("gore", 0.0)) + k)

func _lies(z) -> bool: return String(z.state) in ["down", "dormant"] or bool(z.crawler) or bool(z.lying)

## where on them a blow aimed that way goes in
func _wound_at(z, eye: Vector3, fwd: Vector3, head: bool, lay: bool) -> Vector3:
	var flat := Vector2(z.pos.x - eye.x, z.pos.z - eye.z).length()
	if lay:
		var y: float = z.pos.y + 0.22; var t := clampf((eye.y - y) / maxf(0.05, -fwd.y), 0.4, flat + 0.9); return Vector3(eye.x + fwd.x * t, y, eye.z + fwd.z * t) if fwd.y < -0.3 else z.pos + Vector3(0, 0.22, 0)
	var k := maxf(0.3, flat - 0.16) / maxf(0.2, Vector2(fwd.x, fwd.z).length()); var q := eye + fwd * k; q = q.lerp(Vector3(z.pos.x, q.y, z.pos.z), 0.35)
	q.y = clampf(q.y, z.pos.y + (1.45 if head else 0.5), z.pos.y + (1.68 if head else 1.45)); return q

## a blow that went into somebody: a blade sounds of the cut, the heavy things of what is under it
func _flesh(w, at: Vector3, head: bool) -> void:
	var blade: bool = w != null and String(w.kind) == "blade"
	Sfx.play("headshot" if head else "hit_flesh", {"pos": at, "pitch": 1.12 if blade and not head else 1.0})
	if blade: Sfx.play("squelch", {"pos": at, "volume": 0.7, "pitch": 1.15})
	elif w != null and float(w.knock) >= 2.0: Sfx.play("bone_crack", {"pos": at, "volume": 0.9})

func _break_window(w: Dictionary) -> void:
	if float(w.get("barricade", 0)) > 0.0:
		Sfx.play("hit_wood", {"volume": 0.7}); return
	w.broken = true
	if w.node != null: w.node.visible = false
	if w.box != null: WorldData.set_solid(w.box, false)
	_noise(player.pos, 22.0)
	Sfx.play("glass_break")
	hud.notify("Glass shatters.", "")

## what is heard and what flies off, whether the tool was made for it or not
var _felled: Array = []          # timber still on its way down: saved with the rest
func _struck_nature(kind: String, w, at: Vector3, back: Vector3) -> void:
	var steel: bool = w != null and not String(w.model) in ["bat", "generic"]
	match kind:
		"post", "prop":
			Sfx.play("hit_wood", {"pos": at, "volume": 0.7}); fx.dust(at)
			if steel: Sfx.play("hit_metal", {"pos": at, "volume": 0.35}); fx.sparks(at, back)
		"tree", "log", "stump":
			var bites: bool = w != null and w.has("tree"); fx.chips(at, back, bites)
			if not bites: Sfx.play("hit_wood", {"pos": at, "volume": 0.8, "pitch": 0.85})
			elif kind != "tree": Sfx.play("chop", {"pos": at})
		"rock", "ore":
			fx.grit(at, back)
			if steel: fx.sparks(at, back)
			if w == null or not w.has("mine"): Sfx.play("hit_metal" if steel else "hit_wood", {"pos": at, "volume": 0.7, "pitch": 1.15 if steel else 0.7})
		"bush": Sfx.play("footstep_grass", {"pos": at, "volume": 1.0, "pitch": 0.9})

## a stump is in the way until it is chopped out
func _hit_stump(i: int, w) -> void:
	if w == null or not w.has("tree"): return
	var hp: float = float(world.veg_hp.get(i, 0.0)); hp = (60.0 if hp <= 0.0 else hp) - 20.0 * (1.0 + player.level("strength") * 0.05); _noise(player.pos, 14.0)
	if hp <= 0.0: world.felling.grub(i); give_or_drop("log", 1); fx.dust(world.veg_pos(i) + Vector3(0, 0.3, 0))
	world.veg_hp[i] = maxf(0.0, hp)

func _hit_veg(i: int, w, at := Vector3.INF) -> void:
	var p := player
	var kind := world.veg_kind(i)
	var hp: float = world.veg_hp.get(i, {"tree": 100.0, "bush": 20.0, "rock": 200.0, "log": 60.0}[kind])
	var s := world.veg_inst[i * 6 + 3]
	if kind == "tree":
		if w == null or not w.has("tree"):
			hud.notify("You need an axe to fell trees.", ""); return
		hp -= 20.0 * (1.0 + p.level("strength") * 0.05)
		Sfx.play("chop")
		_noise(p.pos, 14.0)
		if hp <= 0.0:
			var pos := world.veg_pos(i)
			var dir := Vector3(pos.x - p.pos.x, 0.0, pos.z - p.pos.z).normalized()
			var logs := 2 + int(floor(s * 2.0))
			var inv := Inventory.new(); inv.add("log", logs); inv.add("leaves", 6 + rng.randi_range(0, 6))
			var pile := func(where: Vector3) -> void: world.drop_items(where, inv, "Felled timber")
			var row := [pos + dir * 2.0, inv]; _felled.append(row); world.felling.fell(i, dir, func(where: Vector3) -> void: _felled.erase(row); pile.call(where))
			p.gain_xp("strength", 4.0, game_min)
			hud.notify("Timber! %d logs once it is down." % logs, "")
		elif at != Vector3.INF: world.felling.cut(i, at, p.eye(), 1.0 - hp / 100.0)
	elif kind == "bush":
		hp -= 10.0
		if hp <= 0.0:
			world.kill_veg(i); give_or_drop("leaves", 4 + rng.randi_range(0, 4))
			if rng.randf() < 0.25: give_or_drop("apple", 1)
	elif kind == "rock":
		if w == null or not w.has("mine"):
			return
		var mul := int(w.mine)
		Sfx.play("mine_hit")
		var ore := world.veg_ore(i)
		if ore != "":
			give_or_drop(ore, rng.randi_range(1, 2) * mul)
			hp -= 20.0
			if hp <= 0.0:
				world.kill_veg(i); hud.notify("The vein is exhausted.", "")
		else:
			give_or_drop("stone", rng.randi_range(1, 2) * mul)
		p.gain_xp("strength", 1.0, game_min)
	elif kind == "log":
		if w == null or not w.has("tree"): return
		hp -= 25.0
		if hp <= 0.0:
			world.kill_veg(i); give_or_drop("log", 2)
	world.veg_hp[i] = hp

func _hit_ore(id: int, w) -> void:
	var o = null
	for e in WorldData.info.ores:
		pass
	var data = World.read_json("res://assets/world/ores.json") if _ores.is_empty() else null
	if data != null:
		for e in data.ores: _ores[int(e.id)] = e
	o = _ores.get(id)
	if o == null: return
	if String(o.type) == "f_crude":
		hud.notify("Oil seeps from the ground here.", ""); return
	if w == null or not w.has("mine"):
		hud.notify("You need a pickaxe to mine ore.", ""); return
	_noise(player.pos, 12.0)
	Sfx.play("mine_hit")
	var n := maxi(1, int(round((1.0 + (1.0 if rng.randf() < 0.3 + player.level("strength") * 0.03 else 0.0)) * float(w.mine) * maxf(0.5, float(o.purity)))))
	give_or_drop(String(o.type), n)
	player.gain_xp("strength", 1.5, game_min)
var _ores: Dictionary = {}

func _fire(st) -> void:
	var p := player
	var w: Dictionary = Items.def(st.id).weapon
	if _mod_any("mod_fire", [st, w]):
		return
	if int(st.get("ammo", 0)) <= 0:
		fire_cooldown = 0.3
		Sfx.play("empty_click")
		if p.inv.count(String(w.ammo)) > 0: _start_reload()
		else: hud.notify("Out of ammunition.", "bad")
		return
	st.ammo = int(st.ammo) - 1
	fire_cooldown = 1.0 / float(w.speed)
	var eye := p.eye(); var fwd := p.forward()
	var skill := p.level("firearms")
	var ads := 0.35 if vm.ads > 0.5 else 1.0
	var spread: float = float(w.get("spread", 0.02)) * (1.0 - skill * 0.06) * (1.8 if p.speed > 1.0 else 1.0) * ads + p.stats.aim_sway() * 0.6 * ads
	var hit_any := false; var killed_any := false
	for i in int(w.get("pellets", 1)):
		var d := (fwd + Vector3(rng.randf_range(-1, 1), rng.randf_range(-1, 1), rng.randf_range(-1, 1)) * spread).normalized()
		var wh: Dictionary = WorldData.raycast(eye, d, float(w.range))
		var gt := WorldData.ray_ground(eye, d, minf(float(w.range), 120.0))
		var lim := minf(minf(float(w.range), float(wh.t)), gt)
		var zh = zombies.raycast(eye, d, lim) if zombies != null else null
		var other: Dictionary = {}
		var other_t: float = float(zh.t) if (zh != null and zh.get("zombie") != null) else lim
		for mk in modules:
			if modules[mk].has_method("mod_shot"):
				var mh: Dictionary = modules[mk].mod_shot(eye, d, other_t)
				if not mh.is_empty() and float(mh.t) < other_t:
					other = mh; other_t = float(mh.t)
		if not other.is_empty():
			var ko: bool = other.hit.call(float(w.damage) * (1.0 + skill * 0.05) * (clampf(1.2 - other_t / float(w.range), 0.3, 1.0) if w.has("pellets") else 1.0), d)
			hit_any = true; killed_any = killed_any or ko
		elif zh != null and zh.get("zombie") != null:
			var falloff := clampf(1.2 - float(zh.t) / float(w.range), 0.3, 1.0) if w.has("pellets") else 1.0
			var head := int(zh.get("part", 1)) == 0
			var killed: bool = zombies.damage(zh.zombie, float(w.damage) * falloff * (1.0 + skill * 0.05) * rng.randf_range(0.9, 1.1), d, {"head": head, "knock": float(w.knock), "by_player": true})
			hit_any = true; killed_any = killed_any or killed
			fx.blood(eye + d * float(zh.t), d)
			if head and killed: Sfx.play("headshot", {"pos": eye + d * float(zh.t), "volume": 0.8})
			if killed: p.gain_xp("firearms", 6.0, game_min)
		elif wh.obj != null and wh.obj is WorldData.Box and wh.obj.ref is Dictionary and String(wh.obj.ref.get("kind", "")) == "window" and float(wh.t) < lim + 0.01 and not wh.obj.ref.broken:
			_break_window(wh.obj.ref)
		elif wh.obj != null and wh.obj is WorldData.Box and wh.obj.ref is Dictionary and String(wh.obj.ref.get("kind", "")) == "vehicle":
			_mods("mod_struck", [wh.obj.ref, eye + d * float(wh.t), float(w.damage), true])
	if hit_any: hud.hitmark(killed_any)
	p.gain_xp("firearms", 1.0, game_min)
	var rc := float(w.get("recoil", 0.02))
	vm.recoil(rc * 8.0)
	p.recoil_pitch += rc * (1.0 - skill * 0.05) * (0.6 if vm.ads > 0.5 else 1.0)
	p.yaw += rng.randf_range(-0.5, 0.5) * rc * 0.5
	p.cam_shake = maxf(p.cam_shake, rc * 3.0)
	Sfx.play("gunshot_shotgun" if String(w.ammo) == "ammo_shells" else ("gunshot_rifle" if String(w.ammo) == "ammo_rifle" else "gunshot_pistol"))
	_noise(p.pos, float(w.noise)); loud_t = maxf(loud_t, float(w.noise))
	_wear(st, 1.0)

func _start_reload() -> void:
	var st = player.equipped_stack()
	var w = _weapon(st)
	if w == null or String(w.kind) != "firearm" or reloading > 0.0:
		return
	if int(st.get("ammo", 0)) >= int(w.mag): return
	if player.inv.count(String(w.ammo)) <= 0:
		hud.notify("No %s." % String(Items.def(String(w.ammo)).name), "bad"); return
	var t := float(w.reload) * (1.0 - player.level("firearms") * 0.05)
	reloading = t; reload_stack = st; vm.reload(t)
	Sfx.play("reload")

func _finish_reload() -> void:
	var st = reload_stack
	reload_stack = null
	if st == null or player.inv.by_uid(st.uid) == null: return
	var w: Dictionary = Items.def(st.id).weapon
	var k := mini(int(w.mag) - int(st.get("ammo", 0)), player.inv.count(String(w.ammo)))
	player.inv.remove(String(w.ammo), k); st.ammo = int(st.get("ammo", 0)) + k

func _cancel_reload() -> void:
	reloading = 0.0; reload_stack = null

func _shove() -> void:
	var p := player
	if p.stats.stamina < 4.0: return
	shove_cd = 0.6; p.stats.stamina -= 4.0; vm.swing(0.42, "shove")
	Sfx.play("swing", {"volume": 0.4}); _shove_in = 0.42 * 0.40

var _shove_in := 0.0
## the hands arrive
func _shoved() -> void:
	var p := player
	var eye := p.eye(); var fwd := p.forward(); var flat := Vector3(fwd.x, 0.0, fwd.z).normalized()
	var ts := zombies_in_arc(eye, flat, 1.7, 0.4)
	if not ts.is_empty(): Sfx.play("hit_flesh", {"pos": ts[0].pos + Vector3(0, 1.3, 0), "volume": 0.45, "pitch": 0.75}); p.cam_shake = maxf(p.cam_shake, 0.08)
	for i in mini(3, ts.size()):
		var z = ts[i]
		zombies.damage(z, 2.0, Vector3(z.pos.x - p.pos.x, 0.0, z.pos.z - p.pos.z).normalized(), {"head": false, "knock": 0.8 if int(z.type) == 2 else 3.2, "by_player": true})

func _wear(st, amt: float) -> void:
	if not st.has("dur"): return
	if rng.randf() < 0.5: st.dur = float(st.dur) - amt
	if float(st.dur) <= 0.0:
		player.inv.remove_uid(int(st.uid), 1)
		if player.equipped != null and int(player.equipped) == int(st.uid): player.equipped = null
		hud.notify("Your %s broke!" % String(Items.def(st.id).name), "bad"); Sfx.play("wood_break", {"volume": 0.6})

# ------------------------------------------------------------------ the dead
func _wire_zombies() -> void:
	if zombies.has_signal("player_attacked"): zombies.player_attacked.connect(_player_attacked)
	if zombies.has_signal("killed"): zombies.killed.connect(_on_kill)
	if zombies.has_signal("structure_hit"): zombies.structure_hit.connect(_structure_hit)
	if zombies.has_signal("burst"): zombies.burst.connect(_on_burst)
	if zombies.has_signal("howl"): zombies.howl.connect(func(pos: Vector3, _r: float, _z) -> void:
		if state == "play" and pos.distance_to(player.pos) < 90.0: hud.notify("A howl carries across the valley. They are coming.", "bad"))

func _player_attacked(z, _dmg := 0.0) -> void:
	if state != "play": return
	Sfx.play("zombie_attack", {"pos": z.pos + Vector3(0, 1.4, 0), "pitch": _throat(z)})
	var p := player
	var to_z := atan2(z.pos.x - p.pos.x, z.pos.z - p.pos.z)
	var facing := absf(angle_difference(p.yaw + PI, to_z)) < 0.8
	var brute := int(z.type) == 2
	var hit_chance := 0.72 + (0.1 if brute else 0.0) - (0.15 if facing else 0.0) + (-0.2 if p.sprinting else 0.0)
	if swing_timer > 0.0 and facing: hit_chance -= 0.15
	if rng.randf() > hit_chance: return
	if modules.has("sys_fight") and modules.sys_fight.try_grab(z, facing): return
	var parts := [["armL", 22], ["armR", 22], ["torso", 26], ["head", 10], ["legL", 10], ["legR", 10]]
	if wound_by(z, String(_weighted([["scratch", 55], ["laceration", 30], ["bite", 25 if brute else 15]])), String(_weighted(parts))):
		p.vel += Vector3(p.pos.x - z.pos.x, 0.0, p.pos.z - z.pos.z).normalized() * 2.0

## teeth or nails get through to the player, or are stopped by what they wear (false)
func wound_by(z, type: String, part: String) -> bool:
	var p := player; var brute := int(z.type) == 2
	cancel_action("You were attacked!")
	p.sleeping = false
	var spot := Stats.pick_spot(part)
	hud.damage_flash(0.6); p.cam_shake = 0.4
	if hud.has_method("damage_from"): hud.damage_from(z.pos)
	_hit_fx = 0.25 if Settings.v("reduce_flash") else 1.0
	Sfx.play("player_hurt")
	var pname := Stats.place(part, spot)
	var cloth: Dictionary = modules.sys_body.hit_clothes(part, spot, type) if modules.has("sys_body") else {"stopped": false}
	if cloth.stopped or (p.traits.has("thick_skin") and rng.randf() < 0.3):
		p.stats.parts[part].hp = maxf(0.0, float(p.stats.parts[part].hp) - 3.0)
		hud.notify("Your %s stopped a %s to the %s." % [String(cloth.get("by", "skin")), type, pname], ""); return false
	var dmg := rng.randf_range(16, 26) if type == "bite" else (rng.randf_range(10, 18) if type == "laceration" else rng.randf_range(5, 9))
	p.stats.add_wound(part, type, dmg * (1.6 if brute else 1.0) * float(Settings.v("zombie_damage")), spot)
	var infect := 1.0 if type == "bite" else (0.25 if type == "laceration" else 0.07)
	if rng.randf() < infect: p.stats.knox_infected = true
	hud.notify("%s on %s!%s" % ["BITTEN" if type == "bite" else ("Lacerated" if type == "laceration" else "Scratched"), "your " + pname, " That is not good." if type == "bite" else ""], "bad")
	return true

## anything other than a zombie hurting the player: a crash, a wolf, a blast. `from` turns the damage marker.
func hurt_player(part: String, type: String, dmg: float, from = null, msg := "", spot := "", inside := "") -> void:
	if state != "play": return
	player.stats.add_wound(part, type, dmg, spot, inside)
	hud.damage_flash(0.5); player.cam_shake = maxf(player.cam_shake, 0.4); _hit_fx = 1.0
	if from != null and hud.has_method("damage_from"): hud.damage_from(from)
	Sfx.play("player_hurt")
	cancel_action()
	player.sleeping = false
	if msg != "": hud.notify(msg, "bad")

func _weighted(list: Array):
	var total := 0.0
	for e in list: total += float(e[1])
	var r := rng.randf() * total
	for e in list:
		r -= float(e[1])
		if r <= 0.0: return e[0]
	return list[0][0]

func _on_kill(z, _headshot := false) -> void:
	fx.blood_pool(zombies.lie_of(z).mid.lerp(zombies.lie_of(z).head, 0.35), 1.3)
	Sfx.play("zombie_death", {"pos": z.pos + Vector3(0, 1.2, 0), "pitch": 0.7 if int(z.type) in [2, 5] else (1.4 if int(z.type) == 3 else 1.0)})
	var by_player: bool = z.get("by_player") == true
	if by_player: player.kills += 1
	var nm = z.get("name")
	if z.get("turned") and nm != null and String(nm) != "":
		hud.notify(("You put down what was left of %s." if by_player else "What was left of %s has been put down.") % String(nm), "")

func _on_burst(pos: Vector3, radius: float, _z = null) -> void:
	if state != "play": return
	var d := pos.distance_to(player.pos)
	if d < radius:
		player.stats.add_wound("torso" if rng.randf() < 0.5 else "armL", "burn", (8.0 * (1.0 - d / radius) + 4.0) * float(Settings.v("zombie_damage")))
		player.stats.food_poison = minf(1.0, player.stats.food_poison + 0.25)
		hud.damage_flash(0.5); hud.notify("A bloat ruptures over you.", "bad")
		if hud.has_method("damage_from"): hud.damage_from(pos)

func _structure_hit(ref, dmg: float) -> void:
	if not (ref is Dictionary): return
	if ref.get("built", false) or float(ref.get("barricade", 0)) > 0.0: return     # the build system handles its own
	if String(ref.get("kind", "")) == "door" and not ref.open:
		ref.hp = float(ref.hp) - dmg
		if float(ref.hp) <= 0.0:
			ref.locked = false; world.set_door(ref, true); ref.angle = PI / 2.0 * 0.95; world.apply_door(ref)
			if state == "play" and Vector2(float(ref.data.cx) - player.pos.x, float(ref.data.cz) - player.pos.z).length() < 30.0:
				hud.notify("A door gives way nearby.", "bad")
	elif String(ref.get("kind", "")) == "window" and not ref.broken:
		ref.broken = true
		if ref.node != null: ref.node.visible = false
		if ref.box != null: WorldData.set_solid(ref.box, false)

# ------------------------------------------------------------------ saving
func save_game(auto: bool) -> void:
	if state != "play": return
	var door_rows: Array = []
	for id in world.doors:
		var d: Dictionary = world.doors[id]
		door_rows.append([id, d.open, d.locked, d.hp])
	var cont_rows: Array = []
	for c in world.containers:
		if c.has("inv"):
			cont_rows.append([int(c.id), c.get("searched", false), c.inv.to_rows()])
	var drop_rows: Array = []
	for d in world.drops:
		drop_rows.append([[d.pos.x, d.pos.y, d.pos.z], String(d.label), d.inv.to_rows()])
	for f in _felled: drop_rows.append([[f[0].x, f[0].y, f[0].z], "Felled timber", f[1].to_rows()])
	var broken: Array = []
	for id in world.windows:
		if world.windows[id].broken: broken.append(id)
	var o := {"v": 1, "game_min": game_min, "objective": objective, "player": player.to_dict(), "doors": door_rows, "containers": cont_rows, "drops": drop_rows, "windows": broken, "veg_dead": world.veg_dead.keys(), "felled": world.felled.keys().map(func(i) -> Array: return [i, snappedf(float(world.felled[i]), 0.01)]), "veg_hp": world.veg_hp}
	if zombies != null and zombies.has_method("to_rows"): o["zombies"] = zombies.to_rows()
	var md := {}
	for k in modules:
		if modules[k].has_method("mod_save"): md[k] = modules[k].mod_save()
	o["modules"] = md
	var f := FileAccess.open(SAVE_PATH, FileAccess.WRITE)
	if f != null:
		f.store_string(JSON.stringify(o)); f.close()
		hud.notify("Autosaved." if auto else "Game saved.", "")

func continue_game() -> void:
	var f := FileAccess.open(SAVE_PATH, FileAccess.READ)
	if f == null:
		new_game(); return
	var o = JSON.parse_string(f.get_as_text())
	if not (o is Dictionary):
		new_game(); return
	player = Player.new()
	player.level_up.connect(func(sk: String, lv: int) -> void: hud.notify("%s is now level %d." % [sk.capitalize(), lv], "xp"); Sfx.play("level_up", {"volume": 0.8}))
	player.from_dict(o.player)
	game_min = float(o.game_min); objective = int(o.get("objective", 0))
	for r in o.get("doors", []):
		var d = world.doors.get(int(r[0]))
		if d == null: continue
		d.locked = bool(r[2]); d.hp = float(r[3])
		if bool(d.open) != bool(r[1]): world.set_door(d, bool(r[1]))
		d.angle = d.target; world.apply_door(d)
	var by_id := {}
	for c in world.containers: by_id[int(c.id)] = c
	for r in o.get("containers", []):
		var c = by_id.get(int(r[0]))
		if c == null: continue
		c["searched"] = bool(r[1])
		world.container_inv(c).load_rows(r[2])
	for r in o.get("drops", []):
		var inv := Inventory.new(); inv.load_rows(r[2])
		world.drop_items(Vector3(r[0][0], r[0][1], r[0][2]), inv, String(r[1]))
	for id in o.get("windows", []):
		var w = world.windows.get(int(id))
		if w != null: _structure_hit(w, 1.0)
	var thick := {}
	for e in o.get("felled", []): var i := int(e[0]) if e is Array else int(e); var c = world.veg_circle.get(i); thick[i] = [float(e[1]) if e is Array else world.felling.LOW, c.r if c != null else 0.3]
	for i in o.get("veg_dead", []): world.kill_veg(int(i))
	for i in thick: world.felled[i] = thick[i][0]; world.felling.stump(i, thick[i][0], thick[i][1])
	var vh: Dictionary = o.get("veg_hp", {})
	for k in vh: world.veg_hp[int(k)] = float(vh[k])
	if zombies != null and zombies.has_method("load_rows") and o.has("zombies"): zombies.load_rows(o.zombies)
	var md: Dictionary = o.get("modules", {})
	for k in modules:
		if md.has(k) and modules[k].has_method("mod_load"): modules[k].mod_load(md[k])
	_start_play()
	_mods("mod_started", [false])

# ------------------------------------------------------------------ development: screenshots
func _debug_shots() -> void:
	var args := OS.get_cmdline_user_args()
	var only := ""
	for a in args:
		if a.begins_with("--only="): only = a.substr(7)
	await get_tree().process_frame
	if only == "" or only == "menu":
		for i in 24: await get_tree().process_frame
		await RenderingServer.frame_post_draw
		get_viewport().get_texture().get_image().save_png("user://shot_menu.png")
		print("shot menu")
	new_game("police")
	var sp: Dictionary = WorldData.info.spawn
	var views := [
		["spawn", Vector3(sp.x, 0, sp.z), PI * 0.75, -0.05, 8.5, "clear"],
		["town_street", Vector3(-6, 0, -70), PI, -0.03, 11.5, "clear"],
		["town_main", Vector3(-100, 0, 3), -PI / 2.0, 0.0, 16.5, "cloudy"],
		["lake", Vector3(-178, 0, 162), 2.21, -0.08, 18.6, "clear"],
		["rain", Vector3(-30, 0, 4), -PI / 2.0, 0.0, 14.0, "rain"],
		["dusk", Vector3(-62, 0, -40), 1.9, 0.04, 19.4, "cloudy"],
		["night", Vector3(-6, 0, -40), PI, 0.0, 23.0, "clear"],
	]
	for v in views:
		if only != "" and only != String(v[0]): continue
		var pp: Vector3 = v[1]; pp.y = WorldData.ground_y(pp.x, pp.z)
		player.pos = pp; player.yaw = float(v[2]); player.pitch = float(v[3]); player.vel = Vector3.ZERO
		game_min = float(v[4]) * 60.0
		if modules.has("weather"): modules.weather.set_kind(String(v[5]), true)
		player.flashlight_on = String(v[0]) == "night"
		if String(v[0]) == "town_street":
			player.equipped = player.hotbar[0]
		for i in 12:
			await get_tree().process_frame
		await RenderingServer.frame_post_draw
		get_viewport().get_texture().get_image().save_png("user://shot_%s.png" % v[0])
		print("shot ", v[0])
	if only == "" or only == "inv":
		_open_inventory(null)
		for i in 4: await get_tree().process_frame
		await RenderingServer.frame_post_draw
		get_viewport().get_texture().get_image().save_png("user://shot_inv.png")
		print("shot inv")
	get_tree().quit()

# ------------------------------------------------------------------ development: scripted play-through
func _face(tx: float, ty: float, tz: float) -> void:
	var e := player.eye()
	player.yaw = atan2(-(tx - e.x), -(tz - e.z))
	player.pitch = atan2(ty - e.y, Vector2(tx - e.x, tz - e.z).length())

func _frames(n: int) -> void:
	for i in n:
		await get_tree().process_frame

func _selftest() -> void:
	var fails := [0]
	var check := func(name: String, cond: bool, extra := "") -> void:
		print(("PASS " if cond else "FAIL ") + name + ("  " + extra if extra != "" else ""))
		if not cond: fails[0] += 1
	await get_tree().process_frame
	new_game("police")
	Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	await _frames(5)
	var p := player
	check.call("new game", state == "play" and p.inv.count("pistol") == 1 and p.pos.distance_to(Vector3(WorldData.info.spawn.x, p.pos.y, WorldData.info.spawn.z)) < 2.0, "pos %s" % p.pos)
	check.call("world loaded", world.buildings.size() > 40 and world.doors.size() > 100 and world.containers.size() > 400 and world.veg_map.size() > 3000, "%d buildings %d doors %d containers %d plants" % [world.buildings.size(), world.doors.size(), world.containers.size(), world.veg_map.size()])
	# walk: hold W by nudging velocity through the real update
	var start := p.pos
	for i in 60:
		p.vel = Basis(Vector3.UP, p.yaw) * Vector3(0, 0, -3.3)
		await get_tree().process_frame
	check.call("moves over terrain", p.pos.distance_to(start) > 0.5 and absf(p.pos.y - WorldData.ground_y(p.pos.x, p.pos.z, p.pos.y)) < 0.3, "moved %.1f m" % p.pos.distance_to(start))
	# a cabin container
	var cab = null
	for c in world.containers:
		if world.container_inv(c).count("bat") > 0: cab = c
	check.call("cabin kit placed", cab != null)
	if cab != null:
		var cp: Vector3 = cab.pos_v
		var found := false
		for a in 16:
			var ang := a * TAU / 16.0
			var pos := Vector3(cp.x + cos(ang) * 1.3, 0, cp.z + sin(ang) * 1.3)
			pos.y = WorldData.ground_y(pos.x, pos.z, cp.y + 1.0)
			p.pos = pos; p.vel = Vector3.ZERO; _face(cp.x, cp.y, cp.z)
			var t = _find_interact()
			if t != null and t == cab:
				found = true; break
		check.call("container can be targeted", found)
		target = cab
		_interact()
		check.call("search starts", action != null)
		cancel_action()
		cab["searched"] = true
		target = cab
		_interact()
		check.call("container opens", hud.window_kind == "inv" and hud.container != null)
		_take_all()
		check.call("loot taken", p.inv.count("bat") == 1, "carrying %.1f kg" % p.weight())
		_resume()
	# a door
	var door = null
	for id in world.doors:
		var d: Dictionary = world.doors[id]
		if not d.open and not d.locked and d.box != null and d.node != null: door = d; break
	check.call("door found", door != null)
	if door != null:
		var solid_before: bool = door.box.solid
		target = door; _interact()
		await _frames(30)
		check.call("door opens", door.open and not door.box.solid and solid_before and absf(float(door.angle) - PI / 2.0) < 0.2)
	# eating
	var h0 := p.stats.hunger
	var chips0 := p.inv.count("chips")
	use_item(int(p.inv.find("chips").uid))
	for i in 600:
		if action == null: break
		await get_tree().process_frame
	check.call("eating feeds", p.stats.hunger > h0 and p.inv.count("chips") == chips0 - 1, "%.1f -> %.1f" % [h0, p.stats.hunger])
	# wounds and bandage
	p.stats.add_wound("armL", "laceration", 12.0)
	check.call("wound bleeds", p.stats.bleeding() > 0.5)
	quick_heal()
	for i in 600:
		if action == null: break
		await get_tree().process_frame
	check.call("bandage stops bleeding", p.stats.bleeding() < 0.01)
	# the dead
	if zombies != null:
		var n0: int = zombies.list.size()
		check.call("zombies populated", n0 > 20, "%d" % n0)
		var f := p.forward(); f.y = 0.0; f = f.normalized()
		var open_pos := Vector3(-6, 0, -70); open_pos.y = WorldData.ground_y(open_pos.x, open_pos.z)
		p.pos = open_pos; p.yaw = 0.0; p.pitch = 0.0; p.vel = Vector3.ZERO
		var z = zombies.spawn(open_pos.x, open_pos.z - 1.3, 0)
		check.call("zombie spawns", z != null)
		if z != null:
			var hp0: float = z.hp
			for i in 8: p.hotbar[i] = null
			p.equipped = int(p.inv.find("bat").uid)
			await _frames(3)
			_start_swing(p.equipped_stack())
			for i in 120:
				if swing_timer <= 0.0: break
				await get_tree().process_frame
			check.call("melee hurts a zombie", z.hp < hp0 or String(z.state) == "dead", "%.0f -> %.0f" % [hp0, z.hp])
			z = zombies.spawn(open_pos.x, open_pos.z - 6.0, 0)
			p.equipped = int(p.inv.find("pistol").uid)
			p.equipped_stack().ammo = 12
			var kills0 := p.kills
			for shot in 40:
				if String(z.state) == "dead": break
				p.equipped_stack().ammo = 12
				_face(z.pos.x, z.pos.y + (1.2 if shot % 2 == 0 else 0.25), z.pos.z)
				fire_cooldown = 0.0
				_fire(p.equipped_stack())
				await _frames(2)
			check.call("pistol kills a zombie", String(z.state) == "dead" and p.kills > kills0, "state %s kills %d" % [z.state, p.kills])
			var hits := [0]
			var cb := func(_z, _d = 0.0) -> void: hits[0] += 1
			zombies.player_attacked.connect(cb)
			var z2 = zombies.spawn(open_pos.x + 3.0, open_pos.z, 0)
			p.equipped = null
			for i in 900:
				if hits[0] > 0: break
				await get_tree().process_frame
			check.call("a zombie reaches and attacks you", hits[0] > 0, "after spawn 3 m away, state %s" % (z2.state if z2 != null else "?"))
	# save / load
	var carried := p.inv.to_rows().size()
	var gm := game_min
	save_game(false)
	check.call("save written", has_save())
	continue_game()
	await _frames(3)
	check.call("save restores", player.inv.to_rows().size() == carried and absf(game_min - gm) < 2.0 and (door == null or door.open), "%d stacks" % player.inv.to_rows().size())
	var ok: bool = fails[0] == 0
	print("SELFTEST ", "OK" if ok else "FAILED (%d)" % fails[0])
	DirAccess.remove_absolute(ProjectSettings.globalize_path(SAVE_PATH))
	get_tree().quit(0 if ok else 1)
