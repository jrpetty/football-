extends Node3D
## Every object in every house does something. Taps run, baths fill, toilets flush, sofas can be sat on and searched
## down the back of, beds stripped, letters read, televisions watched until the grid goes; anything can be taken apart
## with the right tool or carried off and put somewhere else.
##   fixtures              every prop of the town as a Fix (kind, place, box, building, state)
##   powered(b)            does this building have electricity: the valley's grid, while it lasts, or its own
##   water_in(b)           litres a tap will still give (INF while the mains run)
## The valley's power fails one evening in the first week and the water follows some days later. A house wired to the
## player's own power, or plumbed to a rain collector, comes back to life.
## Works through game.gd: mod_interact (parts of things: the tap, the screen, a switch) and mod_actions (the list
## behind a container, bed, door or window).

const U := preload("res://scripts/sys_util.gd")
const T := preload("res://scripts/home_text.gd")
const CELL := 4.0
const SEATS := {"sofa": 0.48, "armchair": 0.48, "chair": 0.5, "bench": 0.48}
const WEIGH := {1: "light", 2: "awkward", 3: "heavy"}
const FRIDGE_COLD := 0.12               # how fast food turns in a running fridge

class Fix extends RefCounted:
	var i := 0                          # row of props.json, or -1 - n for something the player has set down
	var kind := ""
	var pos := Vector3.ZERO
	var basis := Basis.IDENTITY
	var size := Vector3.ONE
	var mn := Vector3.ZERO
	var mx := Vector3.ZERO
	var b := 0                          # the building it stands in, 0 outdoors
	var gone := false
	var st: Dictionary = {}
	var cont = null                     # its container, when it holds things
	var node: Node3D = null
	var box = null                      # colliders of its own, when the player set it down
	func at(local: Vector3) -> Vector3: return pos + basis * local

var game
var fixtures: Array = []
var cells: Dictionary = {}
var by_cont: Dictionary = {}            # container id -> Fix
var sizes: Dictionary = {}
var lights
var tv
var carry
var dress
var grid_on := true
var mains_on := true
var grid_off_at := INF                  # game minutes
var mains_off_at := INF
var wired: Array = []                   # buildings fed by the player's own power
var plumbed: Dictionary = {}            # building -> true: taps draw on a rain collector near by
var tanks: Dictionary = {}              # building -> litres left in its pipes and boiler
var cleared: Dictionary = {}            # window id -> true: the glass is knocked out of the frame
var sit: Dictionary = {}
var climb: Dictionary = {}
var rng := RandomNumberGenerator.new()
var _brown := 0.0                       # the last seconds of the grid
var _slow := 0.0
var _call := 0.0
var _placed_n := 0
var _loops: Dictionary = {}
var _layer: CanvasLayer
var _cap: Label
var _cap_t := 0.0; var _cap_at = null        # where the voice is: walk away from it and the words go too
var _taps: Array = []                   # water running now: {node, t, sound}
var _bath_mat: StandardMaterial3D
var _wired_ok: Dictionary = {}

func _ready() -> void:
	rng.randomize()
	sizes = World.read_json("res://assets/models/props/index.json")
	_index()
	lights = preload("res://scripts/home_lights.gd").new(); lights.home = self; lights.game = game; lights.name = "Lights"
	dress = preload("res://scripts/home_dress.gd").new(); dress.home = self; dress.game = game; dress.lights = lights; dress.name = "Dress"; add_child(dress)
	add_child(lights); lights.setup()
	tv = preload("res://scripts/home_tv.gd").new(); tv.home = self; tv.game = game; tv.name = "TV"; add_child(tv)
	carry = preload("res://scripts/home_carry.gd").new(); carry.home = self; carry.game = game; carry.name = "Carry"; add_child(carry)
	_layer = CanvasLayer.new(); _layer.layer = 3; add_child(_layer)
	_cap = Label.new(); _cap.set_anchors_and_offsets_preset(Control.PRESET_BOTTOM_WIDE); _cap.offset_top = -210.0; _cap.offset_bottom = -150.0; _cap.offset_left = 260.0; _cap.offset_right = -260.0
	_cap.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; _cap.vertical_alignment = VERTICAL_ALIGNMENT_BOTTOM; _cap.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_cap.add_theme_font_size_override("font_size", 18); _cap.add_theme_color_override("font_color", UiTheme.INK)
	_cap.add_theme_constant_override("outline_size", 6); _cap.add_theme_color_override("font_outline_color", Color(0, 0, 0, 0.7)); _cap.mouse_filter = Control.MOUSE_FILTER_IGNORE; _cap.modulate.a = 0.0
	_layer.add_child(_cap)
	_bath_mat = StandardMaterial3D.new(); _bath_mat.albedo_color = Color(0.2, 0.3, 0.3, 0.55); _bath_mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; _bath_mat.roughness = 0.04; _bath_mat.metallic_specular = 0.8

## a line of speech or sound, low on the screen
func caption(text: String, secs := 5.0, from = null) -> void:
	_cap.text = text; _cap_t = secs; _cap_at = from

# ------------------------------------------------------------------ what there is
func _index() -> void:
	var data = World.read_json("res://assets/world/props.json")
	if not (data is Dictionary): return
	for i in data.entries.size():
		var e: Dictionary = data.entries[i]
		if not String(e.t).begins_with("p_"): continue
		_add(i, String(e.t).substr(2), World.xform(e.m))
	for c in game.world.containers:
		var best: Fix = null; var bd := 0.7
		for f in near(c.pos_v, 1.6):
			var d := Vector2(f.pos.x - c.pos_v.x, f.pos.z - c.pos_v.z).length()
			if d < bd and absf(f.pos.y - c.pos_v.y) < 2.0: bd = d; best = f
		if best != null and best.cont == null:
			best.cont = c; by_cont[int(c.id)] = best

func _add(i: int, kind: String, t: Transform3D) -> Fix:
	var f := Fix.new(); f.i = i; f.kind = kind; f.pos = t.origin; f.basis = t.basis
	var sz: Array = sizes.get(kind, {}).get("size", [0.5, 0.5, 0.5])
	f.size = Vector3(sz[0], sz[1], sz[2])
	var hx := (absf(t.basis.x.x) * f.size.x + absf(t.basis.z.x) * f.size.z) * 0.5; var hz := (absf(t.basis.x.z) * f.size.x + absf(t.basis.z.z) * f.size.z) * 0.5
	f.mn = Vector3(f.pos.x - hx, f.pos.y, f.pos.z - hz); f.mx = Vector3(f.pos.x + hx, f.pos.y + f.size.y * t.basis.y.length(), f.pos.z + hz)
	f.b = building_at(f.pos)
	fixtures.append(f)
	var k := Vector2i(int(floor(f.pos.x / CELL)), int(floor(f.pos.z / CELL)))
	if not cells.has(k): cells[k] = []
	cells[k].append(f)
	return f

func _drop_fix(f: Fix) -> void:
	f.gone = true
	var k := Vector2i(int(floor(f.pos.x / CELL)), int(floor(f.pos.z / CELL)))
	if cells.has(k): cells[k].erase(f)
	fixtures.erase(f)

func near(p: Vector3, r: float) -> Array:
	var out: Array = []
	for i in range(int(floor((p.x - r) / CELL)), int(floor((p.x + r) / CELL)) + 1):
		for j in range(int(floor((p.z - r) / CELL)), int(floor((p.z + r) / CELL)) + 1):
			for f in cells.get(Vector2i(i, j), []):
				if absf(f.pos.x - p.x) < r and absf(f.pos.z - p.z) < r: out.append(f)
	return out

func building_at(p: Vector3) -> int:
	for fl in WorldData.floors:
		if p.x > fl[0] and p.x < fl[2] and p.z > fl[1] and p.z < fl[3] and absf(float(fl[4]) - p.y) < 1.4: return maxi(0, int(fl[5]))
	return 0

func fix_named(kind: String, b := -1) -> Fix:
	for f in fixtures:
		if f.kind == kind and (b < 0 or f.b == b): return f
	return null

# ------------------------------------------------------------------ power and water
func powered(b: int) -> bool:
	if lights != null and lights.breakers.has(b) and lights.breakers[b].off: return false
	return grid_on or bool(_wired_ok.get(b, false))

## brightness of everything that hangs on the grid this moment, for flicker
func grid_level() -> float:
	if not grid_on: return 1.0
	var left: float = grid_off_at - game.game_min
	if _brown > 0.0: return clampf(_brown / 2.4, 0.0, 1.0) * (0.55 + 0.45 * absf(sin(game.time * 21.0) * sin(game.time * 7.3)))
	if left > 300.0: return 1.0
	# the evening it goes, the lights know first
	var t: float = game.time
	var dip := sin(t * 0.7) + sin(t * 1.93 + 2.0) + sin(t * 0.31)
	return 0.35 + 0.65 * absf(sin(t * 29.0)) if dip > lerpf(1.7, 2.6, clampf(left / 300.0, 0.0, 1.0)) else 1.0

func _own_power(b: int) -> bool:
	if not b in wired: return false
	var a = U.mod(game, "sys_auto")
	if a == null or not game.world.buildings.has(b): return false
	if a.has_method("feed_power"):
		if not _feeds.has(b) and lights.breakers.has(b): _feeds[b] = a.add_feed(b, lights.breakers[b].pos + Vector3(0, 1.0, 0), 1.2)
		var k: float = a.feed_power(b)
		if k <= 0.0: _feeds.erase(b)               # ask again next time: a pole may have been put back
		return k > 0.3
	if not a.has_method("machine_near"): return false
	var m = _source_near(_house_at(b), _house_reach(b))
	if m == null: return false
	var n = a.net_of(m)
	if n == null: return float(m.def.supply) > 0.0 and m.on and m.inv != null and a._has_fuel(m)
	return float(n.supply) > 0.0 and float(n.sat) > 0.3

var _feeds: Dictionary = {}

func _house_at(b: int) -> Vector3:
	var d: Dictionary = game.world.buildings[b].data
	return lights.breakers[b].pos if lights.breakers.has(b) else Vector3(float(d.x), float(d.floorY), float(d.z))

func _house_reach(_b: int) -> float: return 12.0

## the nearest pole or generator of the player's own network
func _source_near(p: Vector3, r: float):
	var a = U.mod(game, "sys_auto")
	if a == null or not a.has_method("machine_near"): return null
	for type in ["pole", "generator", "battery", "windmill", "solar"]:
		var m = a.machine_near(p, r, type)
		if m != null: return m
	return null

func water_in(b: int) -> float:
	if mains_on: return INF
	if plumbed.has(b) and _collector_near(b) != null: return maxf(float(_collector_near(b).rain), 0.0) + _tank(b)
	return _tank(b)

func _tank(b: int) -> float:
	if not tanks.has(b): tanks[b] = round(8.0 + lights.hash1(float(b) * 0.77) * 34.0)
	return float(tanks[b])

func draw_water(b: int, litres: float) -> float:
	if mains_on: return litres
	var got := minf(litres, _tank(b)); tanks[b] = _tank(b) - got
	if got < litres and plumbed.has(b):
		var c = _collector_near(b)
		if c != null:
			var more := minf(litres - got, float(c.rain)); c.rain = float(c.rain) - more; got += more
	return got

func _collector_near(b: int):
	var build = U.mod(game, "sys_build")
	if build == null or not game.world.buildings.has(b): return null
	var d: Dictionary = game.world.buildings[b].data
	for p in build.list:
		if String(p.get("station", "")) == "rain" and Vector2(float(p.cx) - float(d.x), float(p.cz) - float(d.z)).length() < maxf(float(d.w), float(d.d)) * 0.5 + 6.0: return p
	return null

func _water_note(b: int) -> String:
	if mains_on: return "The mains are still running"
	var w := water_in(b)
	if w < 0.5: return "Dry. Not a drop left in the pipes"
	return "Mains off  ·  %d litres left in the pipes" % int(w) if not plumbed.has(b) else "Fed by your rain collector  ·  %d litres" % int(w)

func _utilities(dt: float) -> void:
	if grid_on and game.game_min >= grid_off_at and _brown <= 0.0: _brown = 2.4
	if _brown > 0.0:
		_brown -= dt
		if _brown <= 0.0:
			grid_on = false; lights.changed(); tv.power_changed()
			Sfx.play("power_off"); Sfx.play("amb_drop", {"volume": 0.8})
			if not game.player.sleeping: game.hud.notify("Every light in the valley goes out at once.", "bad")
	if mains_on and game.game_min >= mains_off_at:
		mains_on = false
		if not game.player.sleeping and game.player.inside: game.hud.notify("The pipes knock, cough, and go quiet. The water is off.", "bad")

# ------------------------------------------------------------------ small tools
func _busy(label: String, secs: float, done: Callable, sound := "", noise := 0.0) -> void:
	if sound != "": Sfx.play(sound)
	if noise > 0.0: game.make_noise(game.player.pos, noise)
	game.start_action(label, secs, done, true)

func _tool(tags: Array) -> bool:
	if tags.is_empty(): return true
	for t in tags:
		if game.player.inv.has_tool(String(t)): return true
	return false

func _tool_text(tags: Array) -> String:
	var names: Array = []
	for t in tags: names.append(String(T.TOOL_NAMES.get(t, t)))
	if names.size() > 1:
		var last: String = names.pop_back()
		return "Needs a %s or %s" % [", ".join(names), last]
	return "Needs a %s" % names[0]

func give(items: Dictionary) -> String:
	var bits: Array = []
	for id in items:
		var n := int(items[id])
		if n <= 0: continue
		game.give_or_drop(String(id), n); bits.append("%d %s" % [n, String(Items.def(String(id)).name).to_lower()])
	return ", ".join(bits)

func _draw_lot(table: Array) -> Array:
	var sum := 0.0
	for e in table: sum += float(e[2])
	var x := rng.randf() * sum
	for e in table:
		x -= float(e[2])
		if x <= 0.0: return e
	return table[-1]

func loop(key: String, sound: String, at: Vector3, vol := 0.0, dist := 16.0) -> AudioStreamPlayer3D:
	if _loops.has(key): return _loops[key]
	var path := "res://assets/sfx/%s.wav" % sound
	if not ResourceLoader.exists(path): return null
	var st = load(path).duplicate()
	if st is AudioStreamWAV:
		st.loop_mode = AudioStreamWAV.LOOP_FORWARD; st.loop_begin = 0; st.loop_end = int(st.get_length() * st.mix_rate)
	var p := AudioStreamPlayer3D.new(); p.stream = st; p.bus = "SFX"; p.volume_db = vol; p.max_distance = dist; p.unit_size = 2.0
	p.position = at; add_child(p); p.play(); _loops[key] = p
	return p

func stop_loop(key: String) -> void:
	if _loops.has(key):
		_loops[key].queue_free(); _loops.erase(key)

# ------------------------------------------------------------------ water that you can see
func _tap_at(f: Fix) -> Array:           # where the spout is and where the water lands
	match f.kind:
		"sink_counter": return [f.at(Vector3(0.0, 1.06, -0.06)), f.pos.y + 0.8]
		"bathtub": return [f.at(Vector3(-0.66, 0.66, 0.0)), f.pos.y + maxf(0.16, _bath_level(f))]
	return [f.at(Vector3(0, 0.8, 0)), f.pos.y + 0.4]

func run_tap(f: Fix, secs: float) -> void:
	var a := _tap_at(f); var top: Vector3 = a[0]; var h: float = maxf(0.05, top.y - float(a[1]))
	var m := CylinderMesh.new(); m.top_radius = 0.007; m.bottom_radius = 0.011; m.height = h; m.radial_segments = 8; m.rings = 1
	var mat := StandardMaterial3D.new(); mat.albedo_color = Color(0.75, 0.86, 0.9, 0.5); mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; mat.roughness = 0.02; mat.metallic_specular = 0.9
	m.material = mat
	var n := MeshInstance3D.new(); n.mesh = m; n.position = top - Vector3(0, h * 0.5, 0); n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; add_child(n)
	var c := CPUParticles3D.new(); c.amount = 14; c.lifetime = 0.35; c.position = Vector3(0, -h * 0.5, 0); c.direction = Vector3.UP; c.spread = 65.0
	c.initial_velocity_min = 0.3; c.initial_velocity_max = 0.8; c.scale_amount_min = 0.006; c.scale_amount_max = 0.014; c.gravity = Vector3(0, -6, 0)
	var q := SphereMesh.new(); q.radius = 0.5; q.height = 1.0; q.radial_segments = 6; q.rings = 3; q.material = mat; c.mesh = q; n.add_child(c)
	var key := "tap%d" % f.i
	loop(key, "loop_tap", top, -4.0, 14.0)
	_taps.append({"n": n, "t": secs, "key": key})

func _stop_taps(all := false, dt := 0.0) -> void:
	for i in range(_taps.size() - 1, -1, -1):
		var r: Dictionary = _taps[i]; r.t = float(r.t) - dt
		if all or r.t <= 0.0 or game.action == null:
			r.n.queue_free(); stop_loop(r.key); _taps.remove_at(i)

func _bath_level(f: Fix) -> float:
	return 0.17 + 0.34 * clampf(float(f.st.get("water", 0.0)) / 120.0, 0.0, 1.0)

func _show_bath(f: Fix) -> void:
	var w := float(f.st.get("water", 0.0))
	var n: MeshInstance3D = f.st.get("_mesh")
	if w <= 0.5:
		if n != null: n.queue_free(); f.st.erase("_mesh")
		return
	if n == null:
		n = MeshInstance3D.new(); var q := PlaneMesh.new(); q.size = Vector2(1.5, 0.56); q.material = _bath_mat; n.mesh = q; n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		add_child(n); f.st["_mesh"] = n; n.basis = f.basis.orthonormalized()
	n.position = f.pos + Vector3(0, _bath_level(f), 0)

# ------------------------------------------------------------------ actions: water
## the lines every source of water shares. `have` litres; `take` draws some; `raw`: must be boiled
func _water_acts(have: float, take: Callable, f: Fix, from: String, raw := false) -> Array:
	var p = game.player; var out: Array = []
	var dry := "" if have >= 0.5 else "There is no water"
	out.append({"label": "Drink", "sub": "%s" % ("It has been standing. Boil it to be safe" if raw else "Clean"), "off": dry if dry != "" else ("You are not thirsty" if p.stats.thirst > 97.0 else ""), "act": func() -> void:
		if f.kind != "toilet" and not raw: run_tap(f, 2.2)
		_busy("Drinking…", 2.0, func() -> void:
			var got: float = take.call(0.5)
			p.stats.thirst = minf(100.0, p.stats.thirst + 34.0 * got / 0.5); Sfx.play("drink")
			if raw and rng.randf() < 0.3:
				p.stats.food_poison = minf(1.0, p.stats.food_poison + 0.25); game.hud.notify("It tastes flat and faintly of pennies.", "bad"))})
	var empties: int = p.inv.count("empty_bottle")
	if empties > 0:
		var n := mini(empties, int(floorf(minf(have, 99.0))))
		out.append({"label": "Fill %s" % ("a bottle" if n <= 1 else "%d bottles" % n), "sub": "A litre each", "off": dry if n < 1 else "", "act": func() -> void:
			var secs := 1.0 + n * 1.1
			if f.kind != "toilet" and not raw: run_tap(f, secs + 0.2)
			_busy("Filling %s…" % from, secs, func() -> void:
				var got := int(floorf(float(take.call(float(n))) + 0.01))
				got = mini(got, p.inv.count("empty_bottle"))
				if got < 1: return
				p.inv.remove("empty_bottle", got); game.give_or_drop("dirty_water" if raw else "water_bottle", got)
				game.hud.notify("Filled %d %s." % [got, "bottle" if got == 1 else "bottles"], "good"))})
	return out

func _sink_acts(f: Fix) -> Array:
	var have := water_in(f.b)
	var out := _water_acts(have, func(l: float) -> float: return draw_water(f.b, l), f, "bottles")
	var p = game.player
	out.append({"label": "Wash your hands and face", "sub": "Gets the blood off. 2 litres" if p.bloody > 0.02 else "2 litres", "off": "There is no water" if have < 2.0 else "", "act": func() -> void:
		run_tap(f, 3.2)
		_busy("Washing…", 3.0, func() -> void:
			draw_water(f.b, 2.0)
			var soap: bool = p.inv.remove("soap", 1) if p.inv.count("soap") > 0 else false
			clean(1.0 if soap else 0.85, 5.0 if soap else 3.0))})
	if game.modules.has("sys_body"): out.append_array(game.modules.sys_body.wash_acts(have, func(l: float) -> float: return draw_water(f.b, l), func(secs: float) -> void: run_tap(f, secs)))
	if not mains_on and not plumbed.has(f.b):
		var c = _collector_near(f.b)
		out.append({"label": "Plumb in a rain collector", "sub": "Taps will run from it  ·  2 steel pipe, 1 rubber", "off": "Set up a rain collector beside the house first" if c == null else ("Needs a wrench" if not _tool(["wrench"]) else ("Needs 2 steel pipe and 1 rubber" if not U.has_all(p.inv, {"steel_pipe": 2, "rubber": 1}) else "")), "act": func() -> void:
			_busy("Fitting pipe…", 7.0, func() -> void:
				if not U.take_all(p.inv, {"steel_pipe": 2, "rubber": 1}): return
				plumbed[f.b] = true; p.gain_xp("engineering", 25.0, game.game_min); Sfx.play("machine_place"); game.hud.notify("The tap spits, coughs, and runs clear.", "good"), "hit_metal", 8.0)})
	return out

func clean(amount: float, cheer: float) -> void:
	var p = game.player
	var was: float = p.bloody
	if game.modules.has("sys_body"): game.modules.sys_body.st_clean(amount)
	p.bloody = maxf(0.0, p.bloody - amount); p.stats.feel("Clean hands and face", -cheer)
	game.hud.notify("The water runs pink, then clear." if was > 0.3 else "You feel a little more like a person.", "good")

func _bath_acts(f: Fix) -> Array:
	var out: Array = []; var w := float(f.st.get("water", 0.0)); var p = game.player
	var have := water_in(f.b)
	if w >= 40.0:
		var hot := powered(f.b)
		out.append({"label": "Take a hot bath" if hot else "Take a cold bath", "sub": "Clean, warm and calm" if hot else "Clean, at least", "act": func() -> void:
			Sfx.play("splash"); _busy("Soaking…", 9.0 if hot else 4.0, func() -> void:
				p.bloody = 0.0; p.stats.feel("A hot bath" if hot else "A cold bath", -26.0 if hot else -7.0); p.stats.strain_arms *= 0.4 if hot else 0.85; p.stats.strain_legs *= 0.4 if hot else 0.85; p.stats.panic = 0.0; p.stats.wetness = 0.3; p.stats.pain = maxf(0.0, p.stats.pain - (12.0 if hot else 0.0))
				p.stats.body_temp = maxf(p.stats.body_temp, 37.1) if hot else p.stats.body_temp - 0.5
				f.st["used"] = true
				for part in p.stats.parts:
					for wd in p.stats.parts[part].wounds:
						# clean water for the open ones; a dressing that has been in the bath wants changing
						if wd.bandaged: wd.dirty = true
						else: wd.dirt = float(wd.get("dirt", 0.0)) * 0.3
				if game.modules.has("sys_body"): game.modules.sys_body.st_clean(1.0)
				game.hud.notify("For ten minutes there was nothing wrong with the world." if hot else "It takes your breath away. You are clean.", "good"))})
	if w < 118.0:
		out.append({"label": "Fill the bath", "sub": "120 litres to fall back on when the water stops", "off": "There is no water" if have < 2.0 else "", "act": func() -> void:
			run_tap(f, 7.0)
			_busy("Running the bath…", 6.5, func() -> void:
				f.st["water"] = minf(120.0, w + draw_water(f.b, 120.0 - w)); f.st["since"] = game.game_min; _show_bath(f)
				game.hud.notify("%d litres in the bath." % int(f.st.water), "good"))})
	if w >= 1.0:
		var raw: bool = bool(f.st.get("used", false)) or game.game_min - float(f.st.get("since", 0.0)) > 2880.0
		var more := _water_acts(w, func(l: float) -> float:
			var got := minf(l, float(f.st.water)); f.st.water = float(f.st.water) - got; _show_bath(f); return got, f, "bottles", raw)
		out.append_array(more)
		if game.modules.has("sys_body"): out.append_array(game.modules.sys_body.wash_acts(w, func(l: float) -> float:
			var got := minf(l, float(f.st.water)); f.st.water = float(f.st.water) - got; f.st["used"] = true; _show_bath(f); return got))
		out.append({"label": "Pull the plug", "act": func() -> void: f.st.water = 0.0; f.st.erase("used"); _show_bath(f); Sfx.play("splash", {"pos": f.pos})})
	return out

func _toilet_acts(f: Fix) -> Array:
	var full: bool = bool(f.st.get("full", true))
	var out: Array = []
	out.append({"label": "Flush", "off": "The cistern is empty" if not full else "", "act": func() -> void:
		f.st["full"] = mains_on or draw_water(f.b, 6.0) >= 6.0
		Sfx.play("flush", {"pos": f.pos + Vector3(0, 0.5, 0)}); game.make_noise(f.pos, 9.0)})
	var take := func(l: float) -> float:
		if mains_on: return l
		var left := float(f.st.get("cistern", 6.0)); var got := minf(l, left); f.st["cistern"] = left - got
		if left - got < 0.5: f.st["full"] = false
		return got
	var acts := _water_acts((INF if mains_on else float(f.st.get("cistern", 6.0))) if full else 0.0, take, f, "bottles from the cistern")
	acts[0].label = "Drink from the cistern"; acts[0].sub = "It's the clean end. Nobody has to know"
	out.append_array(acts)
	return out

# ------------------------------------------------------------------ actions: the rest of the house
func _once(f: Fix, key: String, label: String, sub: String, doing: String, secs: float, table: Array, sound: String, after := Callable()) -> Dictionary:
	return {"label": label, "sub": sub, "off": "You have already looked" if f.st.has(key) else "", "act": func() -> void:
		_busy(doing, secs, func() -> void:
			f.st[key] = true
			var e := _draw_lot(table)
			game.player.gain_xp("scavenging", 3.0, game.game_min)
			if String(e[0]) == "": game.hud.notify("Nothing but dust.", "")
			else: game.hud.notify("Found %s." % give({e[0]: e[1]}), "good")
			if after.is_valid(): after.call(), sound)}

func acts_for(f: Fix) -> Array:
	var out: Array = []; var p = game.player
	match f.kind:
		"sink_counter": out.append_array(_sink_acts(f))
		"bathtub": out.append_array(_bath_acts(f))
		"toilet": out.append_array(_toilet_acts(f))
		"tv_stand": out.append_array(tv.acts(f))
		"stove":
			var on := powered(f.b)
			out.append({"label": "Cook", "sub": "The rings still work" if on else "", "off": "" if on else "No power. Cook on a fire, or wire the house", "act": func() -> void: _cook(f)})
		"mailbox":
			out.append({"label": "Read the post", "off": "The box is empty" if f.st.has("read") else "", "act": func() -> void: _read_post(f)})
		"trash_bags":
			out.append(_once(f, "searched", "Go through the rubbish", "Filthy work. You might cut yourself", "Rummaging…", 3.0, T.RUBBISH, "search", func() -> void:
				if p.worn.hands == null and rng.randf() < 0.12:
					game.hurt_player("armR", "scratch", 3.0, null, "Broken glass in the bag. You've cut your hand.", "hand", "glass" if rng.randf() < 0.5 else "")
				else: p.stats.feel("Someone else's letters", 2.0)))
		"medical_cabinet":
			out.append({"label": "Look at yourself in the mirror", "sub": "Check your wounds", "act": func() -> void:
				Input.mouse_mode = Input.MOUSE_MODE_VISIBLE; game.hud.open_health()})
		"bookshelf":
			var again: bool = game.game_min - float(f.st.get("read", -9999.0)) < 1440.0
			out.append({"label": "Leaf through a book", "sub": "A few quiet minutes", "off": "You've read enough for one day" if again else "", "act": func() -> void:
				_busy("Reading…", 6.0, func() -> void:
					f.st["read"] = game.game_min; p.stats.feel("Words from somewhere kinder", -12.0); p.stats.panic = maxf(0.0, p.stats.panic - 20.0)
					game.hud.notify("Somebody has written notes in the margins. It helps.", "good"), "paper")})
		"gas_pump":
			var left := float(f.st.get("fuel", 60.0 + lights.hash1(f.i * 1.3) * 140.0))
			var why := "" if powered(f.b) or grid_on else "The pump needs power"
			if left < 10.0: why = "The tank under the forecourt is dry"
			elif p.inv.count("gas_can_empty") < 1: why = "You need an empty petrol can"
			out.append({"label": "Fill a petrol can", "sub": "About %d litres left below" % int(left), "off": why, "act": func() -> void:
				_busy("Pumping petrol…", 5.0, func() -> void:
					if p.inv.remove("gas_can_empty", 1): f.st["fuel"] = left - 10.0; game.give_or_drop("gas_can", 1); Sfx.play("pickup"), "splash", 12.0)})
	if SEATS.has(f.kind):
		out.append({"label": "Sit down", "sub": "Catch your breath", "act": func() -> void: _sit(f)})
	if f.kind in ["sofa", "armchair"]:
		out.append(_once(f, "searched", "Feel down the back of the cushions", "", "Feeling about…", 2.4, T.SOFA, "search"))
	if f.kind in ["bed", "hospital_bed"]:
		if f.kind == "bed": out.append(_once(f, "under", "Look under the bed", "", "Looking…", 1.8, T.UNDER_BED, "search"))
		out.append({"label": "Strip the sheets", "sub": "2 cloth", "off": "It has been stripped" if f.st.has("bare") else "", "act": func() -> void:
			_busy("Pulling off the sheets…", 2.5, func() -> void: f.st["bare"] = true; game.hud.notify("Got %s." % give({"cloth": 2}), "good"), "search")})
	return out

## carrying it off and taking it to pieces: the last two lines of every list
func _tail(f: Fix) -> Array:
	var out: Array = []
	var a = T.APART.get(f.kind)
	if a == null: return out
	var name: String = String(a.name).to_lower()
	if int(a.heavy) > 0:
		var why := ""
		if f.cont != null and f.cont.has("inv") and f.cont.inv.weight() > 12.0: why = "Too heavy with everything in it. Empty it first"
		elif f.kind in ["sink_counter", "toilet", "bathtub"] and not _tool(["wrench"]): why = "Plumbed in. Needs a wrench"
		out.append({"label": "Pick it up and move it", "sub": "%s to carry" % String(WEIGH[int(a.heavy)]).capitalize(), "off": why, "act": func() -> void: carry.lift(f)})
	var bits: Array = []
	for id in a.get: bits.append("%d %s" % [int(a.get[id]), String(Items.def(String(id)).name).to_lower()])
	out.append({"label": "Take the %s apart" % name, "sub": "Up to " + ", ".join(bits), "off": "" if _tool(a.tools) else _tool_text(a.tools), "act": func() -> void: take_apart(f)})
	return out

func take_apart(f: Fix) -> void:
	var a: Dictionary = T.APART[f.kind]; var p = game.player
	var lvl: int = p.level(String(a.skill))
	var secs := float(a.secs) * (1.0 - lvl * 0.05)
	var metal := String(a.skill) == "engineering"
	_knocks(secs, "hit_metal" if metal else "build_hammer", f.pos + Vector3(0, 0.6, 0), float(a.noise))
	_busy("Taking the %s apart…" % String(a.name).to_lower(), secs, func() -> void:
		var got := {}
		for id in a.get:
			var n := 0
			for k in int(a.get[id]):
				if rng.randf() < 0.62 + lvl * 0.04: n += 1
			if n > 0: got[id] = n
		if got.is_empty(): got[a.get.keys()[0]] = 1
		p.gain_xp(String(a.skill), 4.0 + float(a.secs) * 1.6, game.game_min)
		Sfx.play("hit_metal" if metal else "wood_break", {"pos": f.pos}); game.make_noise(f.pos, float(a.noise))
		_dust(f)
		remove_fix(f, true)
		game.hud.notify("Salvaged %s." % give(got), "good"))

var _knock_list: Array = []
func _knocks(secs: float, sound: String, at: Vector3, noise: float) -> void:
	var t := 0.25
	while t < secs - 0.2:
		_knock_list.append({"t": t, "s": sound, "at": at, "n": noise}); t += rng.randf_range(0.42, 0.85)

## out of the world: picture, collision, way-finding and whatever was inside it
func remove_fix(f: Fix, spill: bool) -> void:
	if f.gone: return
	if game.modules.has("sys_things"): game.modules.sys_things.unsettle(f.mn, f.mx)
	if f.kind == "tv_stand": tv.off(f)
	dress.detach(f, spill)
	if f.st.has("_mesh"): f.st._mesh.queue_free(); f.st.erase("_mesh")
	if f.node != null: f.node.queue_free(); f.node = null
	elif f.i >= 0: game.world.show_prop(f.i, false)
	if f.box != null:
		for b in f.box:
			if b is WorldData.Circle: WorldData.remove_circle(b)
			else: WorldData.clear_box(b)
		f.box = null
	else:
		for b in WorldData.query(f.pos.x - 0.1, f.pos.z - 0.1, f.pos.x + 0.1, f.pos.z + 0.1):
			if b is WorldData.Box and String(b.tag) in ["furniture", "prop", "fence"] and b.min.x <= f.pos.x and b.max.x >= f.pos.x and b.min.z <= f.pos.z and b.max.z >= f.pos.z and absf(b.min.y - f.pos.y) < 0.8:
				WorldData.clear_box(b); break
			elif b is WorldData.Circle and String(b.get("kind")) == "prop" and Vector2(b.x - f.pos.x, b.z - f.pos.z).length() < maxf(f.size.x, f.size.z) * 0.6:
				WorldData.remove_circle(b)
	if f.cont != null:
		game.world.containers.erase(f.cont)
		if spill:
			var inv: Inventory = game.world.container_inv(f.cont)
			if not inv.stacks.is_empty(): game.world.drop_items(f.pos + Vector3(0, 0.05, 0), inv, "Spilled things")
	if f.kind in ["bed", "hospital_bed"]:
		var sl = U.mod(game, "sys_sleep")
		if sl != null:
			for k in sl.beds:
				for i in range(sl.beds[k].size() - 1, -1, -1):
					var c: Vector3 = (sl.beds[k][i].min + sl.beds[k][i].max) * 0.5
					if Vector2(c.x - f.pos.x, c.z - f.pos.z).length() < 0.4: sl.beds[k].remove_at(i)
	if f.i >= 0: gone.append(f.i)
	_drop_fix(f)

var gone: Array = []

func _dust(f: Fix) -> void:
	var c := CPUParticles3D.new(); c.one_shot = true; c.explosiveness = 0.9; c.amount = 34; c.lifetime = 1.6; c.position = f.pos + Vector3(0, f.size.y * 0.4, 0)
	c.emission_shape = CPUParticles3D.EMISSION_SHAPE_BOX; c.emission_box_extents = f.size * 0.45; c.direction = Vector3.UP; c.spread = 80.0
	c.initial_velocity_min = 0.2; c.initial_velocity_max = 0.9; c.gravity = Vector3(0, -0.15, 0); c.scale_amount_min = 0.2; c.scale_amount_max = 0.6; c.damping_min = 0.6; c.damping_max = 1.2
	var g := Gradient.new(); g.set_color(0, Color(0.6, 0.55, 0.46, 0.22)); g.set_color(1, Color(0.6, 0.55, 0.46, 0.0)); c.color_ramp = g
	var ck = U.mod(game, "sys_cook")
	if ck != null: c.mesh = ck._quad(false)
	add_child(c); c.emitting = true
	get_tree().create_timer(2.5).timeout.connect(c.queue_free)

## a ring on the electric stove: the cooking window, with the house's power for a fire
func _cook(f: Fix) -> void:
	var ck = U.mod(game, "sys_cook")
	if ck == null: return
	if not f.st.has("_piece"):
		f.st["_piece"] = {"station": "stove", "electric": true, "name": "Electric stove", "cx": f.pos.x, "cz": f.pos.z, "y": f.pos.y, "rot": 0, "fire": {"lit": true, "fuel": 9999.0, "pos": f.pos + Vector3(0, 0.95, 0)}}
	f.st._piece.fire.lit = powered(f.b); f.st._piece.fire.fuel = 9999.0
	ck.open(f.st._piece)

func _read_post(f: Fix) -> void:
	f.st["read"] = true
	var l: Dictionary = T.LETTERS[int(lights.hash1(f.i * 3.31 + 0.7) * T.LETTERS.size()) % T.LETTERS.size()]
	Sfx.play("paper")
	var v: VBoxContainer = U.open(game, "letter", 600.0, 0.0, String(l.who), false)
	var body = load("res://scripts/home_paper.gd").new(); body.setup(String(l.who), String(l.body), lights.hash1(f.i * 1.7 + 3.0), 560.0); v.add_child(body)
	match String(l.get("does", "")):
		"key":
			var best = null; var bd := 30.0
			for id in game.world.doors:
				var d: Dictionary = game.world.doors[id]
				var q := Vector2(float(d.data.cx) - f.pos.x, float(d.data.cz) - f.pos.z).length()
				if d.locked and q < bd: bd = q; best = d
			if best != null:
				var b := int(best.data.building)
				for id in game.world.doors:
					if int(game.world.doors[id].data.building) == b: game.world.doors[id].locked = false
				body.add_line("You find the key where they said it would be. The house is open to you.")
		"seeds": body.add_line("You keep the packet: %s." % give({"seeds_potato": 4, "seeds_pumpkin": 2}))
		"battery": body.add_line("There is a small torch taped inside the card, for reading under the covers. You take the batteries: %s." % give({"battery": 2}))

# ------------------------------------------------------------------ sitting
func _sit(f: Fix) -> void:
	var slots := 1 if f.size.x < 1.3 else (2 if f.size.x < 1.9 else 3)
	var best := Vector3.ZERO; var bd := INF
	for i in slots:
		var s := f.at(Vector3((i - (slots - 1) * 0.5) * 0.62, 0, 0.05))
		var d: float = s.distance_squared_to(game.player.pos)
		if d < bd: bd = d; best = s
	var front := f.basis.z.normalized()
	sit = {"f": f, "eye": best + Vector3(0, float(SEATS[f.kind]) + 0.72, 0) + front * 0.06, "t": 0.0, "out": false}
	game.player.yaw = atan2(-front.x, -front.z); game.player.pitch = -0.05
	Sfx.play("zipper", {"volume": 0.25, "pitch": 0.6})
	game.hud.notify("Move to get up.", "")

func stand_up() -> void:
	if not sit.is_empty(): sit.out = true

# ------------------------------------------------------------------ doors and windows
func _behind(d: Dictionary) -> Array:       # [building, living dead inside near the door, somebody alive]
	var b := int(d.data.building); var z_in := 0; var folk = null
	var bd: Dictionary = game.world.buildings[b].data if game.world.buildings.has(b) else {}
	if bd.is_empty(): return [b, 0, null]
	var inside := func(p: Vector3) -> bool: return absf(p.x - float(bd.x)) < float(bd.w) * 0.5 and absf(p.z - float(bd.z)) < float(bd.d) * 0.5
	if game.zombies != null:
		for z in game.zombies.list:
			if String(z.state) != "dead" and inside.call(z.pos): z_in += 1
	var town = U.mod(game, "sys_town")
	if town != null and town.get("people") != null:
		for r in town.people.list:
			if not r.dead and not r.recruited and inside.call(r.pos): folk = r
	return [b, z_in, folk]

func _door_acts(d: Dictionary, out: Array) -> void:
	var p = game.player
	var at := Vector3(float(d.data.cx), float(d.data.y) + 1.2, float(d.data.cz))
	if not d.open:
		out.append({"label": "Knock", "sub": "See who, or what, answers", "act": func() -> void:
			Sfx.play("knock", {"pos": at}); game.make_noise(at, 11.0)
			var w := _behind(d)
			get_tree().create_timer(1.3).timeout.connect(func() -> void:
				if game.state != "play": return
				if w[2] != null: caption("“Go away! …Wait. You can talk?”", 5.0)
				elif int(w[1]) > 0: Sfx.play("zombie_bang", {"pos": at}); caption(T.KNOCK_DEAD[rng.randi() % T.KNOCK_DEAD.size()], 4.0)
				else: caption(T.KNOCK_EMPTY[rng.randi() % T.KNOCK_EMPTY.size()], 3.5))})
		out.append({"label": "Listen at the door", "sub": "Takes a moment. Makes no sound", "act": func() -> void:
			_busy("Listening…", 2.6, func() -> void:
				var w := _behind(d); var n := int(w[1])
				if w[2] != null: caption("Breathing. Quick and shallow, and trying not to be heard.", 5.0)
				elif n == 0: caption("Nothing moves in there.", 4.0)
				elif n == 1: caption("One set of feet, dragging.", 4.0)
				elif n < 4: caption("Two of them. Three, maybe.", 4.0)
				else: caption("The whole room is moving.", 4.0))})
		if d.locked:
			var why := ""
			if not _tool(["screwdriver"]): why = "Needs a screwdriver and a bit of wire"
			elif p.inv.count("wire") < 1: why = "Needs a bit of wire"
			var chance: float = clampf(0.4 + p.level("engineering") * 0.07 + p.level("scavenging") * 0.04, 0.0, 0.95)
			out.append({"label": "Pick the lock", "sub": "Quiet  ·  %d%%  ·  the wire may snap" % int(chance * 100.0), "off": why, "act": func() -> void:
				_busy("Feeling for the pins…", 5.0, func() -> void:
					p.gain_xp("engineering", 6.0, game.game_min)
					if rng.randf() < chance: d.locked = false; Sfx.play("lock_click", {"pos": at}); game.hud.notify("The last pin lifts. It's open.", "good")
					else: p.inv.remove("wire", 1); Sfx.play("ui_error"); game.hud.notify("The wire snaps off in the lock.", "bad"), "", 2.0)})
		elif p.inside:
			out.append({"label": "Lock it", "act": func() -> void: d.locked = true; Sfx.play("lock_click", {"pos": at}); game.hud.notify("Locked.", "")})
	if d.locked and not d.open and p.inside and not out.is_empty():
		# from the inside a lock is only a latch
		out[0] = {"label": "Unlock and open", "act": func() -> void: d.locked = false; Sfx.play("lock_click", {"pos": at}); game._interact()}

func _window_acts(w: Dictionary, out: Array) -> void:
	var p = game.player; var id := int(w.id); var barred: bool = float(w.get("barricade", 0.0)) > 0.0
	var ci: int = lights.by_window.get(id, -1)
	var at := Vector3(float(w.data.cx), float(w.data.y) + 0.6, float(w.data.cz))
	var climb_act := {"label": "Climb through", "sub": "" if cleared.has(id) else "Glass in the frame. You will cut yourself without gloves", "off": "Boarded up" if barred else "", "act": func() -> void: _climb(w)}
	var curt: Array = []
	if ci >= 0 and not lights.curtains[ci].gone and p.inside:
		var shut: bool = lights.curtains[ci].want > 0.5
		curt.append({"label": "Open the curtains" if shut else "Draw the curtains", "sub": "" if shut else "Keeps the light in, and eyes out", "act": func() -> void:
			lights.draw_curtain(ci, not shut); Sfx.play("curtain", {"pos": at})})
		curt.append({"label": "Pull the curtains down", "sub": "2 cloth", "act": func() -> void:
			_busy("Pulling them down…", 1.6, func() -> void: lights.pull_down(ci); game.hud.notify("Got %s." % give({"cloth": 2}), "good"), "curtain")})
	if w.broken:
		out.append(climb_act)
		if not cleared.has(id):
			out.append({"label": "Knock out the rest of the glass", "off": "Boarded up" if barred else "", "act": func() -> void:
				_busy("Clearing the frame…", 2.2, func() -> void:
					cleared[id] = true
					if rng.randf() < 0.4: give({"glass": 1})
					game.hud.notify("The frame is clean.", ""), "hit_wood", 7.0)})
		out.append_array(curt)
	else:
		if p.inside: out.append_array(curt)
		out.append({"label": "Smash the window", "sub": "Everything in the street will hear it", "off": "Boarded up" if barred else "", "act": func() -> void: game._break_window(w)})

func _climb(w: Dictionary) -> void:
	var p = game.player; var id := int(w.id)
	var n := Vector3(0, 0, 1) if String(w.data.axis) == "x" else Vector3(1, 0, 0)
	var c := Vector3(float(w.data.cx), 0.0, float(w.data.cz))
	var side := signf((p.pos - c).dot(n)); if side == 0.0: side = 1.0
	var to := c - n * side * 0.72
	to.y = WorldData.ground_y(to.x, to.z, p.pos.y + 0.8)
	var free: Vector3 = WorldData.resolve_cylinder(to + Vector3(0, 0.02, 0), 0.3, 1.2)
	if Vector2(free.x - to.x, free.z - to.z).length() > 0.45:
		game.hud.notify("Something is in the way on the other side.", "bad"); return
	climb = {"from": p.pos, "to": Vector3(free.x, to.y, free.z), "sill": float(w.data.y), "t": 0.0, "secs": 1.1 - p.level("fitness") * 0.05}
	Sfx.play("footstep_wood"); game.make_noise(p.pos, 5.0)
	if not cleared.has(id) and p.worn.hands == null and rng.randf() < 0.45:
		game.hurt_player("armL" if rng.randf() < 0.5 else "legR", "scratch", 5.0, null, "The glass in the frame catches you.", "", "glass" if rng.randf() < 0.4 else "")

func _step_climb(dt: float) -> void:
	climb.t = minf(1.0, float(climb.t) + dt / float(climb.secs))
	var k: float = smoothstep(0.0, 1.0, climb.t); var p = game.player
	var a: Vector3 = climb.from; var b: Vector3 = climb.to
	var at := a.lerp(b, k)
	at.y = lerpf(a.y, b.y, k) + sin(PI * k) * maxf(0.55, float(climb.sill) - minf(a.y, b.y) - 0.15)
	p.pos = at; p._stand_y = at.y; p.vel = Vector3.ZERO; p.fall_vel = 0.0; p.crouch_t = maxf(p.crouch_t, sin(PI * k))
	if climb.t >= 1.0:
		p.pos = b; p._stand_y = b.y; climb = {}; Sfx.play("footstep_wood")

# ------------------------------------------------------------------ switches and breaker boxes
func _switch_hit(eye: Vector3, fwd: Vector3, reach: float) -> Array:
	var p: Vector3 = game.player.pos; var best := reach; var hit: Array = []
	for i in lights.lamps.size():
		var l: Dictionary = lights.lamps[i]
		if l.sw == Vector3.ZERO or absf(l.sw.x - p.x) > 3.0 or absf(l.sw.z - p.z) > 3.0: continue
		var h := Vector3(0.09, 0.11, 0.09) if not l.has("table") else Vector3(0.14, 0.25, 0.14)
		var t := U.ray_box(eye, fwd, l.sw - h, l.sw + h, best)
		if t < best: best = t; hit = [t, "sw", i]
	for b in lights.breakers:
		var q: Dictionary = lights.breakers[b]
		if absf(q.pos.x - p.x) > 3.0 or absf(q.pos.z - p.z) > 3.0: continue
		var h2 := Vector3(0.2, 0.26, 0.2)
		var t2 := U.ray_box(eye, fwd, q.pos - h2, q.pos + h2, best)
		if t2 < best: best = t2; hit = [t2, "br", b]
	var g: Array = dress.hit(eye, fwd, best)
	return hit if g.is_empty() else [g[0], "gear", g[1]]

func _breaker_acts(b: int) -> Array:
	var q: Dictionary = lights.breakers[b]; var p = game.player; var out: Array = []
	out.append({"label": "Throw the main switch  ·  %s" % ("back on" if q.off else "off"), "sub": "" if q.off else "Every light and motor in the house", "act": func() -> void:
		q.off = not q.off; lights.changed(); tv.power_changed(); Sfx.play("power_off" if q.off else "power_on", {"pos": q.pos})})
	if b in wired:
		out.append({"label": "Wired to your own power", "sub": "Running" if _wired_ok.get(b, false) else "Nothing coming down the wire", "act": func() -> void: pass})
	else:
		var need := {"wire": 4, "electronics": 1}
		var why := ""
		if _source_near(_house_at(b), _house_reach(b)) == null: why = "Bring a generator or a power pole within 12 m first"
		elif not _tool(["screwdriver"]): why = "Needs a screwdriver"
		elif not U.has_all(p.inv, need): why = "Needs 4 wire and 1 electronics"
		out.append({"label": "Wire the house to your own power", "sub": "4 wire, 1 electronics", "off": why, "act": func() -> void:
			_busy("Stripping wire…", 6.0, func() -> void:
				if not U.take_all(p.inv, need): return
				wired.append(b); p.gain_xp("engineering", 30.0, game.game_min); _check_wired(); lights.changed()
				Sfx.play("power_on", {"pos": q.pos}); game.hud.notify("The house hums." if _wired_ok.get(b, false) else "Wired. Now it needs something to feed it.", "good"))})
	out.append({"label": "Strip it for parts", "sub": "Up to 3 wire, 2 electronics. The house will never have power again", "off": "" if _tool(["screwdriver"]) else "Needs a screwdriver", "act": func() -> void:
		_busy("Unscrewing the panel…", 5.0, func() -> void:
			if grid_on and not q.off and rng.randf() < 0.55 - p.level("engineering") * 0.06:
				Sfx.play("zap"); game.hurt_player("armR", "burn", 12.0, null, "It was live. It was very live.", "hand"); return
			q.off = true; q["dead"] = true; lights.changed(); tv.power_changed(); game.hud.notify("Got %s." % give({"wire": rng.randi_range(1, 3), "electronics": rng.randi_range(1, 2)}), "good"), "search")})
	if q.get("dead", false): out = [{"label": "Gutted. There is nothing left in it", "act": func() -> void: pass}]
	return out

func _check_wired() -> void:
	var was := str(_wired_ok)
	for b in wired: _wired_ok[b] = _own_power(int(b))
	if str(_wired_ok) != was: lights.changed(); tv.power_changed()

# ------------------------------------------------------------------ module interface
func mod_started(new_game: bool) -> void:
	if new_game or grid_off_at == INF:
		# an evening in the first week, a little after dark; the pumps run down one to three days later
		var night: int = game.day() - 1 + rng.randi_range(2, 4)
		grid_off_at = 1440.0 * night + rng.randf_range(20.4, 22.8) * 60.0
		mains_off_at = grid_off_at + 1440.0 * rng.randf_range(0.8, 3.0)
	_check_wired(); lights.changed()

func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	if carry.busy(): return carry.target()
	if not sit.is_empty() and not tv_ahead(eye, fwd): return {}
	var sw := _switch_hit(eye, fwd, minf(reach, wall_t + 0.2))
	if not sw.is_empty():
		var acts: Array = []; var title := "Light switch"; var note := ""; var key := ""
		if String(sw[1]) == "sw":
			var i: int = sw[2]; var l: Dictionary = lights.lamps[i]; key = "sw%d" % i
			if l.has("table"): title = "Lamp"
			note = "" if powered(int(l.b)) else "No power"
			acts = [{"label": "Switch the light %s" % ("off" if l.on else "on"), "act": func() -> void: lights.toggle(i); Sfx.play("switch", {"pos": l.sw})}]
		elif String(sw[1]) == "gear":
			var g = sw[2]; key = "gear" + g.id; title = dress.GEAR[g.k][2]; acts = dress.acts(g); note = "" if powered(g.f.b) else "No power"
		else:
			key = "br%d" % int(sw[2]); title = "Breaker box"; acts = _breaker_acts(int(sw[2]))
			note = "Live" if powered(int(sw[2])) else "Dead"
		return _cand(float(sw[0]) - 0.05, key, title, note, acts)
	var best: Fix = null; var bt := reach
	var walled: bool = game.look_hit.get("obj") is WorldData.Box and String(game.look_hit.obj.tag) in ["wall", "door", "window"]
	for f in near(game.player.pos, 3.8):
		if f.kind in ["bed", "hospital_bed", "streetlight", "utility_pole", "sandbags"]: continue
		var mx: Vector3 = f.mx
		var t := U.ray_box(eye, fwd, f.mn - Vector3(0.03, 0, 0.03), mx + Vector3(0.03, 0.03, 0.03), bt)
		if t >= bt or t > wall_t + (0.02 if walled else 0.3): continue
		if f.cont != null:
			# the container itself answers for the body of the thing; only its working part is ours
			if f.kind != "sink_counter": continue
			var c: Vector3 = f.at(Vector3(0, 1.02, -0.04)); var h := Vector3(0.2, 0.16, 0.2)
			t = U.ray_box(eye, fwd, c - h, c + h, bt)
			if t >= bt: continue
			t -= 0.35
		bt = t; best = f
	if best == null: return {}
	var a := acts_for(best)
	if best.cont != null: return _cand(bt, "tap%d" % best.i, "Tap", _water_note(best.b), a)
	a.append_array(_tail(best))
	if a.is_empty(): return {}
	var note := ""
	if best.kind == "bathtub": note = "%d litres in it  ·  %s" % [int(best.st.water), "clean" if not best.st.has("used") else "used"] if float(best.st.get("water", 0.0)) > 0.5 else _water_note(best.b)
	elif best.kind == "toilet": note = _water_note(best.b)
	elif best.kind == "tv_stand": note = tv.note(best)
	return _cand(bt, "f%d" % best.i, String(T.APART[best.kind].name) if T.APART.has(best.kind) else best.kind.capitalize().replace("_", " "), note, a)

func tv_ahead(_eye: Vector3, _fwd: Vector3) -> bool: return false

func _cand(t: float, key: String, title: String, note: String, acts: Array) -> Dictionary:
	if acts.is_empty(): return {}
	# the plain press does the first thing that can be done
	var first: Dictionary = acts[0]
	for a in acts:
		if String(a.get("off", "")) == "": first = a; break
	if first != acts[0]:
		acts.erase(first); acts.push_front(first)
	var ok := String(first.get("off", "")) == ""
	return {"t": t, "key": key, "title": title, "note": note, "actions": acts, "prompt": ("[E]  " + String(first.label)) if ok else String(first.off),
		"act": first.act if ok else func() -> void: game.hud.notify(String(first.off), "bad")}

func mod_actions(t: Dictionary, out: Array) -> void:
	match String(t.get("kind", "")):
		"door": _door_acts(t, out)
		"window": _window_acts(t, out)
		"container":
			var f = by_cont.get(int(t.get("id", -1)))
			if f == null or f.gone: return
			_name_container(t, f)
			out.append_array(acts_for(f)); out.append_array(_tail(f))
		"module":
			if t.has("bed_at"):
				for f in near(t.bed_at, 1.2):
					if f.kind in ["bed", "hospital_bed"]:
						if not String(t.prompt).begins_with("["): out[0]["off"] = String(t.prompt); out[0]["label"] = "Sleep"
						out.append_array(acts_for(f)); out.append_array(_tail(f)); return

func _name_container(t: Dictionary, f: Fix) -> void:
	if f.kind == "fridge": t["note"] = "Cold" if powered(f.b) else ("Warm, and it smells" if not grid_on else "")
	elif f.kind == "sink_counter": t["note"] = _water_note(f.b)

## food goes on turning while nobody looks: a container ages when it is opened, slowly while its fridge ran
func mod_opened(c: Dictionary) -> void:
	if not c.has("inv"): return
	var f = by_cont.get(int(c.get("id", -1)))
	var last := float(c.get("aged", 510.0)); var now: float = game.game_min
	if now - last < 10.0: return
	c["aged"] = now
	var days := (now - last) / 1440.0
	if f != null and f.kind == "fridge":
		var cold: float = clampf((now if powered(f.b) else minf(now, grid_off_at)) - last, 0.0, now - last) if not lights.breakers.get(f.b, {}).get("off", false) else 0.0
		days = (cold * FRIDGE_COLD + (now - last - cold)) / 1440.0
	for s in c.inv.stacks:
		if s.has("age"): s.age = float(s.age) + days

func mod_process(dt: float, dt_min: float, ui_open: bool) -> void:
	_utilities(dt)
	lights.update(dt); dress.update(dt); tv.update(dt); carry.update(dt, ui_open)
	_stop_taps(false, dt)
	if not climb.is_empty(): _step_climb(dt)
	for i in range(_knock_list.size() - 1, -1, -1):
		var k: Dictionary = _knock_list[i]; k.t = float(k.t) - dt
		if game.action == null: _knock_list.clear(); break
		if k.t <= 0.0:
			Sfx.play(k.s, {"pos": k.at, "volume": 0.8}); game.make_noise(k.at, float(k.n)); game.player.cam_shake = maxf(game.player.cam_shake, 0.12); _knock_list.remove_at(i)
	if _cap_t > 0.0:
		_cap_t -= dt; _cap.modulate.a = move_toward(_cap.modulate.a, 1.0, dt * 6.0)
		if _cap_at != null and game.player.pos.distance_squared_to(_cap_at) > 81.0: _cap_t = 0.0
	else: _cap.modulate.a = move_toward(_cap.modulate.a, 0.0, dt * 2.5)
	if not sit.is_empty(): _step_sit(dt, dt_min, ui_open)
	_slow += dt
	if _slow > 0.5:
		_slow = 0.0; _check_wired()
		var dark: bool = game.sky.daylight < 0.3
		game.player.lit = lights.light_at(game.player.eye()) if dark else 0.0
		_light_draws(dark)

## a lit window with the curtains open is an invitation after dark
func _light_draws(dark: bool) -> void:
	_call -= 0.5
	if not dark or _call > 0.0 or not game.player.inside: return
	_call = rng.randf_range(18.0, 34.0)
	var b := building_at(game.player.pos)
	for c in lights.curtains:
		if int(c.b) == b and (c.gone or c.want < 0.5) and int(c.lamp) >= 0 and lights.lamp_lit(int(c.lamp)) and float(c.w.get("barricade", 0.0)) <= 0.0:
			if game.zombies != null: game.zombies.noise(c.at, 30.0)
			return

func _step_sit(dt: float, dt_min: float, ui_open: bool) -> void:
	var p = game.player; var st = p.stats
	sit.t = clampf(float(sit.t) + (dt * 2.4 if not sit.out else -dt * 3.0), 0.0, 1.0)
	if sit.out and sit.t <= 0.0: sit = {}; return
	st.stamina = minf(st.max_stamina, st.stamina + dt * 9.0); st.fatigue = maxf(0.0, st.fatigue - dt_min / 60.0 * 2.0)
	st.unhappy = maxf(0.0, st.unhappy - dt_min / 60.0 * 3.0); st.bored = maxf(0.0, st.bored - dt_min / 60.0 * 8.0); st.panic = maxf(0.0, st.panic - dt * 1.5)
	if sit.f.gone: sit.out = true
	if not ui_open:
		for a in ["forward", "back", "left", "right", "jump"]:
			if Settings.key_down(a): sit.out = true

func mod_blocks_control() -> bool: return not sit.is_empty() or not climb.is_empty()
func mod_blocks_attack() -> bool: return not sit.is_empty() or not climb.is_empty() or carry.busy()
func mod_hides_arms() -> bool: return not sit.is_empty() or not climb.is_empty() or carry.busy()
func mod_input(ev: InputEvent) -> bool: return carry.input(ev)

func mod_camera(cam: Camera3D, _dt: float) -> bool:
	if sit.is_empty(): return false
	cam.position = cam.position.lerp(sit.eye, smoothstep(0.0, 1.0, float(sit.t)))
	return false

## the lights that are neither lamps nor streetlights
func extra_lights() -> Array: return tv.lights()

func mod_save() -> Variant:
	var st := {}
	for f in fixtures:
		if f.i < 0 or f.st.is_empty(): continue
		var o := {}
		for k in f.st:
			if not String(k).begins_with("_"): o[k] = f.st[k]
		if not o.is_empty(): st[str(f.i)] = o
	var aged := {}
	for c in game.world.containers:
		if c.has("aged"): aged[str(int(c.id))] = c.aged
	var dead: Array = []
	for b in lights.breakers:
		if lights.breakers[b].get("dead", false): dead.append(b)
	var tk := {}
	for b in tanks: tk[str(b)] = tanks[b]
	return {"grid": grid_on, "mains": mains_on, "grid_at": grid_off_at, "mains_at": mains_off_at, "wired": wired, "plumbed": plumbed.keys(), "tanks": tk, "cleared": cleared.keys(),
		"fix": st, "gone": gone, "placed": carry.save(), "aged": aged, "lights": lights.save(), "gutted": dead, "dress": dress.save()}

func mod_load(o) -> void:
	if not (o is Dictionary): return
	grid_on = bool(o.get("grid", true)); mains_on = bool(o.get("mains", true))
	grid_off_at = float(o.get("grid_at", INF)) if o.get("grid_at") != null else INF
	mains_off_at = float(o.get("mains_at", INF)) if o.get("mains_at") != null else INF
	wired = []; plumbed = {}; tanks = {}; cleared = {}
	for b in o.get("wired", []): wired.append(int(b))
	for b in o.get("plumbed", []): plumbed[int(b)] = true
	for b in o.get("tanks", {}): tanks[int(b)] = float(o.tanks[b])
	for w in o.get("cleared", []): cleared[int(w)] = true
	var by_i := {}
	for f in fixtures: by_i[f.i] = f
	for k in o.get("fix", {}):
		var f = by_i.get(int(k))
		if f != null:
			f.st = o.fix[k].duplicate()
			if f.kind == "bathtub": _show_bath(f)
	dress.restore(o.get("dress", []))
	gone = []
	for i in o.get("gone", []):
		if by_i.has(int(i)): remove_fix(by_i[int(i)], false)
	carry.restore(o.get("placed", []))
	var aged: Dictionary = o.get("aged", {})
	for c in game.world.containers:
		if aged.has(str(int(c.id))): c["aged"] = float(aged[str(int(c.id))])
	for b in o.get("gutted", []):
		if lights.breakers.has(int(b)): lights.breakers[int(b)]["dead"] = true
	lights.restore(o.get("lights", {})); tv.power_changed()
