extends Node
## Cars. Every car parked in the valley that is not a burnt-out wreck can be got into, started (with keys, or by
## hotwiring), refuelled, siphoned, driven and left standing somewhere else — with its trunk. It is made of parts that
## wear, break, come off and are swapped by hand: veh_parts.gd (what they are and do), veh_work.gd (working on them).
##
## A standing car is a row of upright boxes that follow its outline (tag "car", ref.kind = "vehicle") and a patch of
## closed nav cells. A car on the move is in neither: veh_car.gd sweeps it through the world instead, and this file
## keeps the dead, the living and the animals out of its body. Stopped with someone at the wheel, it is solid
## again but leaves the nav open, so that the dead crowd round it.
##   cars, driving                       the cars (veh_car.gd), and the one being driven or null
##   nearest(pos, r)                     the car nearest to a point
##   blast(pos, radius)                  an explosion near cars
##   drive_override                      {thr, steer, hand}: tests and scripts drive with this instead of the keys

const Car := preload("res://scripts/veh_car.gd")
const Model := preload("res://scripts/veh_model.gd")
const Statics := preload("res://scripts/veh_statics.gd")
const Audio := preload("res://scripts/veh_audio.gd")
const Dash := preload("res://scripts/veh_hud.gd")
const VFx := preload("res://scripts/veh_fx.gd")
const Work := preload("res://scripts/veh_work.gd")
const Parts := preload("res://scripts/veh_parts.gd")
const U := preload("res://scripts/sys_util.gd")

const NAMES := {"sedan": "Sedan", "hatchback": "Hatchback", "pickup": "Pickup", "van": "Van", "police": "Police cruiser", "wreck": "Burnt-out wreck"}
## things light enough to drive through: [speed it takes, share of the speed kept, condition it costs, sound]
const LIGHT := {"p_fence_wood": [5.0, 0.86, 1.6, "wood_break"], "p_mailbox": [2.0, 0.96, 0.4, "hit_metal"], "p_trash_bags": [1.2, 0.95, 0.0, "drop"], "p_traffic_cone": [0.6, 0.99, 0.0, "drop"], "p_cardboard_boxes": [1.0, 0.97, 0.0, "drop"]}
const EXIT_SPEED := 4.0
const N := WorldData.NAV_N

var game
var cars: Array = []
var driving = null
var view := "chase"
var drive_override = null
var ready_ok := false

var statics
var audio
var dash
var vfx
var splat := PackedByteArray()

var _export: Dictionary = {}            # car id -> the exporter's box, switched off while this module runs
var _orig: Dictionary = {}              # nav cells under those boxes, as they were: idx -> [value, ref]
var _claims: Dictionary = {}            # nav idx -> [count, value beneath, ref beneath]
var _light_box: Dictionary = {}         # collider id -> props entry
var _light_col: Dictionary = {}         # props entry -> collider
var _loose: Dictionary = {}             # 4 m cell -> [entry, ...] light things nothing else collides with
var _broken: Dictionary = {}            # entry -> nav cells as they were ([[idx, value, ref], ...])
var _containers: Dictionary = {}        # container id -> container
var _houses: Array = []                 # [min, max] of the buildings, for the camera
var work                                # veh_work.gd
var _busy: Dictionary = {}              # cars standing about whose hood, wheels or lean are on the move -> seconds left
var _look_t := 0.0
var _crank: Dictionary = {}             # {t, ok}: the starter is turning
var _crank_wait := 0.0
var _boiled := false
var _held = null                        # what was in hand before getting in
var _zhit: Dictionary = {}              # zombie id -> when the car last struck it
var _t := 0.0
var _noise_t := 0.0
var _still_t := 0.0
var _solid := false                     # driven, but standing: its boxes are in the world
var _wired := false
var _swapped := false
var _loaded := false
var _lights = null                      # null = by the light of day, else what the player chose
var _lit := false
var _view_was := false
var _yaw_was := 0.0
var _cam_d := 6.0
var _look_idle := 0.0
var _said_dry := false
var _said_dead := false
var _bang_t := 0.0
var _scrape_t := 0.0
var _wetness := 0.0
var _beating := 0
var _beside_at: Dictionary = {}         # person -> where they last stood clear of the car
var _horn_t := 0.0
var _seat := Vector3.ZERO

# ------------------------------------------------------------------ taking the town's cars over
func _ready() -> void:
	statics = Statics.new()
	ready_ok = statics.setup(game.world)
	if FileAccess.file_exists("res://data/splat.bin"): splat = FileAccess.get_file_as_bytes("res://data/splat.bin")
	audio = Audio.new(); add_child(audio)
	vfx = VFx.new(); add_child(vfx)
	work = Work.new(); work.game = game; work.V = self; add_child(work)
	dash = Dash.new(); dash.visible = false
	Hud.place(dash, 1, 1, -Hud.EDGE - 300.0, -Hud.EDGE - 122.0, 300.0, 128.0)
	game.hud.play.add_child(dash)
	for c in game.world.containers: _containers[int(c.id)] = c
	var entries: Dictionary = {}
	if ready_ok:
		for i in statics.entries.size():
			if String(statics.entries[i].t).begins_with("car_"):
				var o: Vector3 = statics.origin(i)
				entries["%d,%d" % [int(round(o.x * 4.0)), int(round(o.z * 4.0))]] = i
	for d in game.world.town_data.get("cars", []):
		var c := Car.new()
		c.id = int(d.id); c.setup(String(d.variant))
		var p := Vector3(d.pos[0], d.pos[1], d.pos[2])
		c.home = {"pos": p, "yaw": float(d.yaw), "fuel": float(d.fuel), "condition": float(d.condition), "keys": bool(d.keys)}
		c.entry = entries.get("%d,%d" % [int(round(p.x * 4.0)), int(round(p.z * 4.0))], -1)
		c.container = _containers.get(int(d.get("container", -1)))
		c.ref = {"kind": "vehicle", "built": false, "destroyed": false, "name": NAMES[c.variant], "id": c.id, "boxes": []}
		c.breaks = _breaks
		cars.append(c)
		var b = WorldData.export_box.get(int(d.box))
		if b != null: _export[c.id] = b
	_take_over()
	for c in cars: _home(c)
	_find_light()
	for id in game.world.buildings:
		var bd: Dictionary = game.world.buildings[id].data
		var hx := float(bd.w) * 0.5 + 0.45; var hz := float(bd.d) * 0.5 + 0.45
		_houses.append([Vector3(float(bd.x) - hx, float(bd.floorY) - 1.0, float(bd.z) - hz), Vector3(float(bd.x) + hx, float(bd.get("ceilY", float(bd.floorY) + 2.9)) + 2.6, float(bd.z) + hz)])

func _exit_tree() -> void:
	# WorldData outlives the scene: give the town back as it was
	if driving != null: _drop_boxes(driving)
	for c in cars: _lift(c)
	_mend_all()
	for id in _export: _export[id].solid = true
	WorldData.version += 1
	for idx in _orig: _base_set(idx, int(_orig[idx][0]), _orig[idx][1])

func _take_over() -> void:
	for id in _export:
		var b: WorldData.Box = _export[id]
		b.solid = false
		for idx in _cells(b.min.x, b.min.z, b.max.x, b.max.z):
			if not _orig.has(idx): _orig[idx] = [WorldData.nav[idx], WorldData.nav_ref.get(idx)]
	WorldData.version += 1
	for idx in _orig:
		if not blocked_by_others(idx): _base_set(idx, WorldData.NAV_FREE, null)

func _home(c) -> void:
	_lift(c)
	c.fuel = c.home.fuel; c.condition = c.home.condition; c.keys = c.home.keys
	c.hotwired = false; c.moved = false; c.started = false; c.ref.destroyed = false
	c.parts.seed_(Model.base_of(c.variant), c.id, c.condition, c.keys)
	c.own = not c.wreck() and c.parts.odd()
	c.put(c.home.pos, c.home.yaw)
	_show(c)
	_stand(c)

# ------------------------------------------------------------------ the nav grid
static func _cells(x0: float, z0: float, x1: float, z1: float) -> PackedInt32Array:
	var out := PackedInt32Array()
	for z in range(maxi(0, int(floor(z0 + WorldData.HALF))), mini(N - 1, int(floor(z1 - 0.001 + WorldData.HALF))) + 1):
		for x in range(maxi(0, int(floor(x0 + WorldData.HALF))), mini(N - 1, int(floor(x1 - 0.001 + WorldData.HALF))) + 1):
			out.append(z * N + x)
	return out

func _builder():
	return game.modules.get("sys_build")

## what the grid holds under whatever the player has built there
func _base_get(idx: int) -> Array:
	var b = _builder()
	if b != null and b._under.has(idx): return b._under[idx]
	return [WorldData.nav[idx], WorldData.nav_ref.get(idx)]

func _base_set(idx: int, v: int, ref) -> void:
	var b = _builder()
	if b != null and b._under.has(idx):
		b._under[idx] = [v, ref]
		if v != WorldData.NAV_SOLID:
			b._apply_cell(idx)
			return
	WorldData.nav[idx] = v
	if ref != null and v != WorldData.NAV_SOLID: WorldData.nav_ref[idx] = ref
	else: WorldData.nav_ref.erase(idx)

## is a cell closed by something other than a car or a built piece? (the same test WorldData uses to fill the grid)
func blocked_by_others(idx: int) -> bool:
	var x0 := float(idx % N) - WorldData.HALF; var z0 := float(idx / N) - WorldData.HALF
	for o in WorldData.query(x0, z0, x0 + 1.0, z0 + 1.0):
		if o is WorldData.Box:
			if o.tag == "car" or o.tag == "foundation" or o.tag == "door" or o.tag == "window" or o.tag == "window_broken": continue
			if o.ref is Dictionary and o.ref.get("built", false): continue
			var gy := WorldData.height_at((o.min.x + o.max.x) * 0.5, (o.min.z + o.max.z) * 0.5)
			if o.max.y > gy + 0.6 and o.min.y < gy + 1.6: return true
		elif o.r > 0.25 and o.x + o.r * 0.7 >= x0 and o.x - o.r * 0.7 < x0 + 1.0 and o.z + o.r * 0.7 >= z0 and o.z - o.r * 0.7 < z0 + 1.0:
			return true
	return false

func _claim(idx: int) -> void:
	if _claims.has(idx):
		_claims[idx][0] += 1
		return
	var u := _base_get(idx)
	_claims[idx] = [1, u[0], u[1]]
	_base_set(idx, WorldData.NAV_SOLID, null)

func _release(idx: int) -> void:
	if not _claims.has(idx): return
	_claims[idx][0] -= 1
	if _claims[idx][0] > 0: return
	var u: Array = _claims[idx]
	_claims.erase(idx)
	var v := int(u[1])
	# a tree felled beside the car while it stood there no longer closes the cell
	if v == WorldData.NAV_SOLID and not game.world.veg_dead.is_empty() and not blocked_by_others(idx):
		var x := float(idx % N) - WorldData.HALF + 0.5; var z := float(idx / N) - WorldData.HALF + 0.5
		for i in game.world.veg_dead:
			var p: Vector3 = game.world.veg_pos(int(i))
			if absf(p.x - x) < 2.0 and absf(p.z - z) < 2.0: v = WorldData.NAV_FREE
	_base_set(idx, v, u[2])

# ------------------------------------------------------------------ a car standing, a car gone
func _put_boxes(c) -> void:
	for b in c.bands():
		c.boxes.append(WorldData.add_box(b[0], b[1], "car", c.ref, false))
	c.ref.boxes = c.boxes

func _drop_boxes(c) -> void:
	for b in c.boxes:
		# (WorldData opens every nav cell under a box it takes away: put back what stands there)
		var cells := _cells(b.min.x, b.min.z, b.max.x, b.max.z)
		var keep: Array = []
		for idx in cells: keep.append([WorldData.nav[idx], WorldData.nav_ref.get(idx)])
		WorldData.remove_box(b)
		for i in cells.size():
			WorldData.nav[cells[i]] = keep[i][0]
			if keep[i][1] != null: WorldData.nav_ref[cells[i]] = keep[i][1]
		b.ref = null
	c.boxes = []; c.ref.boxes = c.boxes

## the car stands here now: colliders, nav, the trunk, its place on the map
func _stand(c) -> void:
	if not c.boxes.is_empty() or not c.cells.is_empty(): _lift(c)
	_put_boxes(c)
	var r: float = c.hl() + c.hull.hw + 1.0
	for idx in _cells(c.pos.x - r, c.pos.z - r, c.pos.x + r, c.pos.z + r):
		if c.gap(float(idx % N) - WorldData.HALF + 0.5, float(idx / N) - WorldData.HALF + 0.5) < 0.3:
			_claim(idx); c.cells.append(idx)
	_sync_trunk(c)

func _lift(c) -> void:
	_drop_boxes(c)
	for idx in c.cells: _release(idx)
	c.cells = PackedInt32Array()

func _sync_trunk(c) -> void:
	if c.container != null:
		var back: Vector3 = c.pos - c.f() * (float(c.hull.z1) - float(c.hull.z0)) * 0.45
		c.container.pos_v = Vector3(back.x, WorldData.height_at(back.x, back.z) + 0.8, back.z)
	if c.id < UiMap.cars.size():
		var quad := PackedVector2Array()
		for k in [[-1.0, c.hull.z0], [1.0, c.hull.z0], [1.0, c.hull.z1], [-1.0, c.hull.z1]]:
			quad.append(Vector2(c.pos.x + c.l().x * k[0] * c.hull.hw + c.f().x * k[1], c.pos.z + c.l().z * k[0] * c.hull.hw + c.f().z * k[1]))
		UiMap.cars[c.id] = quad

## Drawn as part of the street while it is where the town left it; as itself once it has been moved, or while something
## about it can be seen to be wrong or open and someone is close enough to see it.
const NEAR := 70.0
func _show(c) -> void:
	if c.entry < 0: return
	var near: bool = c.own and game.player != null and Vector2(c.pos.x - game.player.pos.x, c.pos.z - game.player.pos.z).length() < NEAR + (8.0 if c.model != null else 0.0)
	if c.moved or c == driving or near:
		if c.model == null:
			c.model = Model.new(); add_child(c.model)
			c.model.setup(statics, c.variant, statics.tint(c.entry))
			if not c.wreck(): c.model.sync(c.parts, 0.0, true)
		c.model.visible = true
		c.model.pose(c)
		statics.set_shown(c.entry, false)
	else:
		if c.model != null:
			c.model.queue_free(); c.model = null
		statics.set_shown(c.entry, true)

## something about the car has changed: it is drawn as itself, and what moves on it moves
func own(c) -> void:
	c.own = not c.wreck() and c.parts.odd()
	_busy[c.id] = 1.2
	if c.own or c.model != null: _show(c)

func _tick_models(dt: float) -> void:
	for id in _busy.keys():
		var c = _by_id(int(id))
		if c == null or c.model == null: _busy.erase(id); continue
		var moving: bool = c.model.sync(c.parts, dt)
		if c != driving: c.model.pose(c)
		_busy[id] = 0.4 if moving else float(_busy[id]) - dt
		if float(_busy[id]) <= 0.0:
			_busy.erase(id)
			if not c.own and c != driving: _show(c)
	_look_t -= dt
	if _look_t > 0.0: return
	_look_t = 0.5
	for c in cars:
		if c.parts.temp > 0.0 and c != driving: c.parts.heat(0.5, false)
		if c.own and c != driving and not _busy.has(c.id): _show(c)

func _by_id(id: int):
	for c in cars:
		if c.id == id: return c
	return null

# ------------------------------------------------------------------ light things a car goes through
func _find_light() -> void:
	if not ready_ok: return
	for i in statics.entries.size():
		var t := String(statics.entries[i].t)
		if not LIGHT.has(t): continue
		var o: Vector3 = statics.origin(i)
		var best = null; var bd := 0.35
		for q in WorldData.query(o.x - 0.4, o.z - 0.4, o.x + 0.4, o.z + 0.4):
			if not (q is WorldData.Box) or not (q.tag == "fence" or q.tag == "prop") or _light_box.has(q.id): continue
			var d := Vector2((q.min.x + q.max.x) * 0.5 - o.x, (q.min.z + q.max.z) * 0.5 - o.z).length()
			if d < bd: bd = d; best = q
		if best != null:
			_light_box[best.id] = i; _light_col[i] = best
		elif not (t == "p_fence_wood" or t == "p_trash_bags" or t == "p_cardboard_boxes"):
			var k := Vector2i(int(floor(o.x / 4.0)), int(floor(o.z / 4.0)))
			if not _loose.has(k): _loose[k] = []
			_loose[k].append(i)

func _breaks(o, into: float) -> bool:
	if not (o is WorldData.Box) or not _light_box.has(o.id): return false
	var i: int = _light_box[o.id]
	if into < float(LIGHT[String(statics.entries[i].t)][0]): return false
	_smash(i, false)
	return true

func _smash(i: int, quiet: bool) -> void:
	if _broken.has(i): return
	var cells: Array = []
	statics.set_shown(i, false)
	var b = _light_col.get(i)
	if b != null:
		b.solid = false; WorldData.version += 1
		for idx in _cells(b.min.x, b.min.z, b.max.x, b.max.z):
			var u := _base_get(idx)
			if _claims.has(idx): u = [_claims[idx][1], _claims[idx][2]]
			cells.append([idx, u[0], u[1]])
			if not blocked_by_others(idx):
				if _claims.has(idx): _claims[idx][1] = 0; _claims[idx][2] = null
				else: _base_set(idx, WorldData.NAV_FREE, null)
	_broken[i] = cells
	if quiet or driving == null: return
	var o: Vector3 = statics.origin(i)
	var L: Array = LIGHT[String(statics.entries[i].t)]
	var v := Vector3(driving.vel.x, 0.0, driving.vel.y)
	vfx.fling(statics.copy(i), World.xform(statics.entries[i].m), v * randf_range(0.55, 0.9) + Vector3(randf_range(-1, 1), 1.2 + v.length() * 0.16, randf_range(-1, 1)))
	Sfx.play(L[3], {"pos": o + Vector3(0, 0.5, 0)})
	if float(L[2]) > 0.0: _wear(driving, float(L[2]))
	game.player.cam_shake = maxf(game.player.cam_shake, 0.25 if float(L[2]) > 1.0 else 0.08)
	driving.heave_v += 0.25 if float(L[2]) > 1.0 else 0.05

## every broken fence and post back up
func _mend_all() -> void:
	var keys: Array = _broken.keys(); keys.reverse()
	for i in keys:
		var b = _light_col.get(i)
		if b != null: b.solid = true
		for r in _broken[i]:
			if _claims.has(r[0]): _claims[r[0]][1] = r[1]; _claims[r[0]][2] = r[2]
			else: _base_set(r[0], r[1], r[2])
	_broken.clear()
	WorldData.version += 1
	if statics != null and ready_ok:
		for i in _light_col: statics.set_shown(i, true)
		for k in _loose:
			for i in _loose[k]: statics.set_shown(i, true)

func _loose_hits(c) -> void:
	var sp: float = c.vel.length()
	if sp < 0.6 or _loose.is_empty(): return
	var kx := int(floor(c.pos.x / 4.0)); var kz := int(floor(c.pos.z / 4.0))
	for ax in range(kx - 1, kx + 2):
		for az in range(kz - 1, kz + 2):
			var a = _loose.get(Vector2i(ax, az))
			if a == null: continue
			for i in a:
				if _broken.has(i): continue
				var o: Vector3 = statics.origin(i)
				if c.gap(o.x, o.z) < 0.16: _smash(i, false)

# ------------------------------------------------------------------ module interface
func mod_started(new_game: bool) -> void:
	if new_game or not _loaded:
		if driving != null: _get_out()
		for c in cars: _home(c)
		_mend_all(); vfx.clear()
		_lights = null
	_loaded = false
	_zhit.clear()
	if not _wired and game.zombies != null:
		game.zombies.structure_hit.connect(_structure_hit)
		_wired = true
	if driving != null: _take_wheel()

func mod_save() -> Variant:
	var rows: Array = []
	for c in cars:
		if c.wreck() and c.parts.scrap >= 3: continue
		rows.append([c.id, c.pos.x, c.pos.z, c.yaw, c.fuel, c.condition, c.keys, c.hotwired, c.glass, c.moved, c.parts.save(), c.started])
	var held = null
	if driving != null: held = _held
	return {"v": 1, "cars": rows, "driving": driving.id if driving != null else -1, "broken": _broken.keys(), "view": view, "lights": _lights, "held": held}

func mod_load(d) -> void:
	_loaded = false
	if not (d is Dictionary): return
	if driving != null: _get_out()
	_mend_all(); vfx.clear()
	for i in d.get("broken", []):
		if ready_ok and int(i) < statics.entries.size(): _smash(int(i), true)
	var by := {}
	for c in cars: by[c.id] = c; _home(c)
	for r in d.get("cars", []):
		var c = by.get(int(r[0]))
		if c == null: continue
		if c.wreck():
			if r.size() > 10: c.parts.load_(r[10])
			continue
		_lift(c)
		c.moved = bool(r[9]) and ready_ok
		if c.moved: c.put(Vector3(float(r[1]), 0.0, float(r[2])), float(r[3]))
		c.fuel = float(r[4]); c.condition = float(r[5]); c.keys = bool(r[6]); c.hotwired = bool(r[7])
		if r.size() > 10: c.parts.load_(r[10]); c.started = bool(r[11])
		else: c.parts.fresh(); c.glass = float(r[8])          # saved before cars had parts
		c.own = c.parts.odd()
	for c in cars:
		_show(c); _stand(c)
	view = String(d.get("view", "chase")); _lights = d.get("lights")
	var dc = by.get(int(d.get("driving", -1)))
	if dc != null and ready_ok and not dc.wreck():
		_lift(dc)
		driving = dc; _show(dc)
		_held = null if d.get("held") == null else int(d.held)
	_loaded = true

func mod_blocks_control() -> bool: return driving != null
func mod_blocks_attack() -> bool: return driving != null
func mod_hides_arms() -> bool: return driving != null

func _alt_name() -> String: return Settings.key_name("reload")

func _is_view(ev: InputEvent) -> bool:
	if Settings.key_name("vehicle_view") != "" and Settings.is_action(ev, "vehicle_view"): return true
	return Settings.is_action(ev, "aim") or (ev is InputEventKey and ev.physical_keycode == KEY_V)

func mod_input(ev: InputEvent) -> bool:
	if not (ev is InputEventKey or ev is InputEventMouseButton) or not ev.pressed or ev.is_echo() or game.state != "play" or game.hud.is_open():
		return false
	if driving == null: return false
	var S := Settings
	if ev is InputEventMouseButton and Input.mouse_mode != Input.MOUSE_MODE_CAPTURED: return false
	if S.is_action(ev, "interact"): leave(); return true
	if ev is InputEventMouseButton and ev.pressed and ev.button_index in [MOUSE_BUTTON_WHEEL_UP, MOUSE_BUTTON_WHEEL_DOWN] and not driving.wreck() and game.modules.has("sys_radio"):
		game.modules.sys_radio.car_dial(driving, 1 if ev.button_index == MOUSE_BUTTON_WHEEL_UP else -1); return true
	if S.is_action(ev, "flashlight"):
		_lights = not _lit; Sfx.play("ui_click"); return true
	if S.is_action(ev, "reload"):
		if not driving.keys and not driving.hotwired: hotwire(driving)
		elif driving.started: engine_off()
		else: crank()
		return true
	if _is_view(ev):
		view = "seat" if view == "chase" else "chase"; _view_was = false; return true
	for a in ["crouch", "jump", "attack", "build", "sprint", "forward", "back", "left", "right"]:
		if S.is_action(ev, a): return true
	return S.hotbar_index(ev) >= 0

func mod_use(stack: Dictionary, _def: Dictionary) -> bool:
	var id := String(stack.id)
	if Items.def(id).get("car", false) or id in ["coolant", "motor_oil", "car_jack", "tire_pump", "patch_kit", "jumper_cables"]:
		game.hud.notify("Hold %s on the part of a car it belongs to%s." % [Settings.key_name("interact"), "" if id in ["car_tire", "brake_pads", "headlight", "car_window", "muffler", "car_jack", "tire_pump", "patch_kit"] else ", under the open hood"], ""); return true
	if not id in ["gas_can", "gas_can_empty", "repair_kit"]: return false
	if driving != null:
		game.hud.notify("Get out first.", ""); return true
	var c = nearest(game.player.pos, 4.0)
	if c == null or c.wreck():
		if id == "repair_kit" or id == "gas_can_empty":
			game.hud.notify("Use it beside a car.", ""); return true
		return false                            # (a gas can has other uses)
	match id:
		"repair_kit": _repair(c)
		"gas_can": _refuel(c)
		"gas_can_empty": _siphon(c)
	return true

func nearest(p: Vector3, r: float):
	var best = null
	for c in cars:
		if absf(c.pos.x - p.x) > r + 3.0 or absf(c.pos.z - p.z) > r + 3.0 or absf(c.pos.y - p.y) > 4.0: continue
		var g: float = c.gap(p.x, p.z)
		if g < r: r = g; best = c
	return best

# ------------------------------------------------------------------ on foot, beside a car
func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	if driving != null:
		if absf(driving.speed) > EXIT_SPEED or game.action != null: return {"t": 0.0, "prompt": "", "act": Callable()}
		return {"t": 0.0, "key": "getout", "prompt": "[E]  Get out", "act": leave}
	if not ready_ok: return {}
	var best := {}
	for c in cars:
		if absf(c.pos.x - eye.x) > 6.0 or absf(c.pos.z - eye.z) > 6.0: continue
		var t: Dictionary = work.look(c, eye, fwd, reach, wall_t)
		if not t.is_empty() and (best.is_empty() or float(t.t) < float(best.t)): best = t
	return best

func _still_there(c) -> bool:
	return c == driving or c.gap(game.player.pos.x, game.player.pos.z) < 4.5

func _refuel(c) -> void:
	if c.fuel >= 0.98:
		game.hud.notify("The tank is full.", ""); return
	Sfx.play("pour", {"volume": 0.8, "pitch": 0.8})
	game.start_action("Refuelling…", 3.0, func() -> void:
		if not _still_there(c) or not game.player.inv.remove("gas_can", 1): return
		c.fuel = minf(1.0, c.fuel + 0.5); game.player.inv.add("gas_can_empty")
		_said_dry = false
		Sfx.play("splash", {"volume": 0.5}); game.hud.notify("Fuel %d%%." % int(round(c.fuel * 100.0)), "good"), true)

func _siphon(c) -> void:
	if c.fuel <= 0.1:
		game.hud.notify("There is hardly a drop in the tank.", ""); return
	game.start_action("Siphoning… it tastes awful", 5.0, func() -> void:
		if not _still_there(c) or not game.player.inv.remove("gas_can_empty", 1): return
		var take: float = minf(0.5, c.fuel); c.fuel -= take
		game.player.inv.add("gas_can" if take >= 0.45 else "gas_can_empty")
		Sfx.play("splash", {"volume": 0.5})
		game.hud.notify("Filled a gas can." if take >= 0.45 else "Not enough fuel left to fill the can.", "good" if take >= 0.45 else ""), true)

func _repair(c) -> void:
	if c.condition >= 99.0:
		game.hud.notify("There is nothing to repair.", ""); return
	Sfx.play("build_hammer", {"volume": 0.6})
	game.start_action("Repairing the %s…" % String(NAMES[c.variant]).to_lower(), 8.0 * (1.0 - game.player.level("engineering") * 0.05), func() -> void:
		if not _still_there(c) or not game.player.inv.remove("repair_kit", 1): return
		game.player.gain_xp("engineering", 8.0, game.game_min)
		mended(c, 50.0), true)

func mended(c, amt: float) -> void:
	c.condition = minf(100.0, c.condition + amt); _said_dead = false
	Sfx.play("craft"); game.hud.notify("Engine %d%%." % int(round(c.condition)), "good")

func hotwire(c) -> void:
	var p: Player = game.player
	if game.action != null: return
	if not p.inv.has_tool("screwdriver") or p.level("engineering") < 1:
		game.hud.notify("Hotwiring needs a screwdriver and Engineering 1.", "bad"); return
	Sfx.play("search")
	game.start_action("Hotwiring…", 6.0 * (1.0 - p.level("engineering") * 0.06), func() -> void:
		if not _still_there(c): return
		if game.rng.randf() < 0.75 + p.level("engineering") * 0.05:
			c.hotwired = true; p.gain_xp("engineering", 10.0, game.game_min)
			game.hud.notify("Hotwired." if c.can_start() else "Hotwired. " + c.why_not(), "good")
			if c == driving: crank()
		else:
			game.hud.notify("Sparks, but it didn't take. Try again.", "bad")
			game.fx.sparks(c.to_world(c.hull.eye + Vector3(0, -0.3, 0.3)), Vector3.UP); Sfx.play("zap", {"volume": 0.4})
		game._noise(p.pos, 10.0), c != driving)

# ------------------------------------------------------------------ in and out
func enter(c) -> void:
	if driving != null or c.wreck() or game.action != null or not ready_ok: return
	var p: Player = game.player
	if not c.keys and not c.hotwired and p.inv.count("car_keys") > 0 and game.rng.randf() < 0.4:
		p.inv.remove("car_keys", 1); c.keys = true
		game.hud.notify("One of your keys fits!", "good")
	_held = p.equipped; p.equipped = null; p.flashlight_on = false; p.crouch = false; p.sprinting = false
	_lift(c)
	driving = c
	c.put(c.pos, c.yaw)
	_show(c)
	p.yaw = c.yaw + PI; p.pitch = -0.1
	Sfx.play("door_close", {"pos": c.pos + Vector3(0, 1, 0)})
	_take_wheel()
	if c.can_start(): crank()
	else:
		if c.keys or c.hotwired: Sfx.play("starter_click")
		game.hud.notify(c.why_not() + ("" if c.keys or c.hotwired or c.condition <= 0.0 or c.fuel <= 0.0 else " Hotwire it with a screwdriver (%s), or find the keys." % _alt_name()), "bad")

## the key is turned: the starter works against the engine for a moment, and it catches or it does not
func crank() -> void:
	var c = driving
	if c == null or c.started or not _crank.is_empty() or _t < _crank_wait: return
	if not c.can_start():
		_crank_wait = _t + 1.2
		if c.keys or c.hotwired: Sfx.play("starter_click")
		game.hud.notify(c.why_not(), "bad"); return
	var weak: bool = c.parts.charge < 0.25
	var chance: float = c.parts.catch_chance(c.condition, inverse_lerp(4.0, -10.0, game.ambient_temp()) if c.parts.temp < 0.2 else 0.0)
	_crank = {"t": 2.0 if weak else lerpf(1.35, 0.7, clampf(chance, 0.0, 1.0)), "ok": game.rng.randf() < chance}
	c.parts.charge = maxf(0.0, c.parts.charge - (0.05 if weak else 0.012))
	Sfx.play("starter_weak" if weak else "starter", {"volume": 0.8})
	game._noise(c.pos, 14.0)

func _cranking(dt: float) -> void:
	if _crank.is_empty(): return
	_crank.t = float(_crank.t) - dt
	driving.shudder += (randf() - 0.5) * 0.006
	if float(_crank.t) > 0.0: return
	var ok: bool = _crank.ok; _crank = {}
	if ok and driving.can_start(): _ignition()
	else:
		_crank_wait = _t + 0.6
		game.hud.notify("It turns over, but it will not catch. %s tries again." % Settings.key_name("reload"), "bad")

func _ignition() -> void:
	Sfx.play("engine_catch", {"volume": 0.7})
	driving.started = true
	audio.engine(true); driving.rpm = 0.75
	game._noise(driving.pos, 24.0 * driving.parts.loud_k)

## a warm engine warms whoever sits behind it, less so with a window out
func cabin_temp(outside: float) -> float:
	if driving == null: return outside
	var k: float = clampf(driving.parts.temp, 0.0, 1.0) * (0.75 if driving.glass > 0.0 else 0.25) if driving.running() else 0.0
	return lerpf(outside, 21.0, k) if outside < 21.0 else outside

func engine_off() -> void:
	if driving == null or not driving.started: return
	driving.started = false; audio.engine(false); Sfx.play("power_off", {"volume": 0.35, "pitch": 0.8})

func _take_wheel() -> void:
	var c = driving
	_yaw_was = c.yaw; _solid = false; _still_t = 0.0; _noise_t = 0.0; _view_was = false; _look_idle = 10.0
	_said_dry = c.fuel <= 0.0; _said_dead = c.condition <= 0.0
	_crank = {}; _crank_wait = 0.0; _boiled = false
	audio.engine(c.running())
	var S := Settings
	dash.open(NAMES[c.variant], [["%s %s" % [S.key_name("forward"), S.key_name("back")], "Drive, reverse"], ["%s %s" % [S.key_name("left"), S.key_name("right")], "Steer"], [S.key_name("jump"), "Handbrake"],
		[S.key_name("attack"), "Horn"], [S.key_name("reload"), "Engine on, off"], ["V", "View"], [S.key_name("flashlight"), "Lights"], [S.key_name("interact"), "Get out"]])
	_seat_player()
	# blows meant for the driver land on the car first
	if game.zombies != null and not _swapped and game.zombies.player_attacked.is_connected(game._player_attacked):
		game.zombies.player_attacked.disconnect(game._player_attacked)
		game.zombies.player_attacked.connect(_struck)
		_swapped = true

func leave() -> bool:
	if driving == null or game.action != null: return false
	var c = driving
	if absf(c.speed) > EXIT_SPEED or absf(c.slide) > EXIT_SPEED or c.airborne:
		game.hud.notify("Slow down first.", ""); return false
	c.put(c.pos, c.yaw)
	if _solid: _drop_boxes(c); _solid = false
	c.moved = c.moved or Vector2(c.pos.x - c.home.pos.x, c.pos.z - c.home.pos.z).length() > 0.02 or absf(wrapf(c.yaw - float(c.home.yaw), -PI, PI)) > 0.002
	_stand(c)
	var at = exit_spot(c)
	if at == null:
		_lift(c); game.hud.notify("There is no room to get out here.", "bad"); return false
	var y: float = c.yaw
	_get_out()
	_show(c)
	var p: Player = game.player
	p.pos = at; p.vel = Vector3.ZERO; p.fall_vel = 0.0; p.on_ground = true; p._stand_y = at.y
	p.yaw = y + PI; p.pitch = 0.0
	Sfx.play("door_open", {"pos": c.pos + Vector3(0, 1, 0)})
	return true

## hands off the wheel (the car stays where it is)
func _get_out() -> void:
	var c = driving
	if c == null: return
	if _solid: _drop_boxes(c); _solid = false
	driving = null
	c.started = false; _crank = {}; _beside_at.clear()
	audio.engine(false); audio.hush(); vfx.stop()
	dash.visible = false
	if c.model != null:
		c.model.set_lights(false, false); c.model.flash(0.0, false); c.model.empty_seat()
	game.player.equipped = _held if _held != null and game.player.inv.by_uid(_held) != null else null
	_held = null
	if _swapped:
		game.zombies.player_attacked.disconnect(_struck)
		game.zombies.player_attacked.connect(game._player_attacked)
		_swapped = false

func _seat_player() -> void:
	var p: Player = game.player; var c = driving
	var e: Vector3 = c.hull.eye
	var s: Vector3 = c.pos + c.l() * e.x + c.f() * e.z
	p.pos = Vector3(s.x, c.pos.y + maxf(0.0, e.y - 1.62), s.z); p.vel = Vector3.ZERO; p.fall_vel = 0.0; p.on_ground = true; p._stand_y = p.pos.y
	p.stepped = false; p.moving = false; p.landed = 0.0
	_seat = p.pos

## where someone getting out can stand: beside a door, else round the car, clear of everything, with a way to go
func exit_spot(c):
	var hw: float = c.hull.hw + 0.62
	var tries: Array = []
	var ez: float = c.hull.eye.z
	for z in [ez, ez - 0.8, ez + 0.8, c.hull.z0 * 0.7, c.hull.z1 * 0.7]:
		tries.append(Vector2(hw, z)); tries.append(Vector2(-hw, z))
	for x in [0.0, 0.7, -0.7]:
		tries.append(Vector2(x, c.hull.z0 - 0.6)); tries.append(Vector2(x, c.hull.z1 + 0.6))
	for r in [1.1, 1.7, 2.4]:
		for k in 16:
			var a := TAU * k / 16.0
			tries.append(Vector2(sin(a) * (c.hull.hw + r), c.zc() + cos(a) * (c.hl() + r)))
	var second = null
	for t in tries:
		var p: Vector3 = c.pos + c.l() * t.x + c.f() * t.y
		var at = _room(p, c.pos.y)
		if at == null or not _in_the_open(at, c): continue
		var crowd := false
		if game.zombies != null:
			for z in game.zombies._active:
				if absf(z.pos.x - at.x) < 0.9 and absf(z.pos.z - at.z) < 0.9 and z.state != &"dead": crowd = true
		if not crowd: return at
		if second == null: second = at
	return second

## can a person stand here? the feet's place, or null
func _room(p: Vector3, near_y: float):
	if not WorldData.in_bounds(p.x, p.z) or WorldData.water_depth(p.x, p.z) > 0.5: return null
	var y := WorldData.ground_y(p.x, p.z, near_y + 0.3)
	if absf(y - near_y) > 1.3: return null
	var r := WorldData.resolve(Vector3(p.x, y, p.z), 0.36, 1.8)
	if r.hit or r.jam or r.ground_y > y + 0.02: return null
	return Vector3(p.x, y, p.z)

## not a pocket between the car and a wall, nor the far side of a wall from the car: from here one can walk away
func _in_the_open(at: Vector3, c) -> bool:
	var from: Vector3 = c.pos + Vector3(0, 0.9, 0)
	# a wall between the car and the spot
	var d := at + Vector3(0, 0.9, 0) - from; var l := d.length()
	var skip := 0.0
	while skip < l:
		var h := WorldData.raycast(from + d / l * skip, d / l, l - skip)
		if h.obj == null or h.t >= l - skip: break
		if not (h.obj is WorldData.Box and c.boxes.has(h.obj)): return false
		skip += h.t + 0.02
	const S := 0.4
	var seen := {Vector2i.ZERO: true}
	var stack: Array = [[Vector2i.ZERO, at.y]]
	var n := 0
	while not stack.is_empty() and n < 260:
		var bi := stack.size() - 1; var bd := -1.0
		for i in range(maxi(0, stack.size() - 8), stack.size()):
			var q: Vector2i = stack[i][0]
			if float(q.length_squared()) > bd: bd = q.length_squared(); bi = i
		var e: Array = stack[bi]; stack.remove_at(bi)
		var k: Vector2i = e[0]
		if Vector2(k).length() * S > 4.6: return true
		for o in [Vector2i(1, 0), Vector2i(-1, 0), Vector2i(0, 1), Vector2i(0, -1)]:
			var q: Vector2i = k + o
			if seen.has(q): continue
			seen[q] = true; n += 1
			var r = _room(Vector3(at.x + q.x * S, 0.0, at.z + q.y * S), e[1])
			if r != null and absf(r.y - e[1]) < 0.5: stack.append([q, r.y])
	return false

# ------------------------------------------------------------------ every frame
func _process(_dt: float) -> void:
	# (runs in the pause menu and after death too, when the modules are not called)
	if driving == null: return
	if game.state != "play" or game.paused:
		audio.hush()
		dash.visible = game.state == "play"

func mod_process(dt: float, _dt_min: float, ui_open: bool) -> void:
	_t += dt
	vfx.tick(dt); work.tick(dt); _tick_models(dt)
	if driving == null: return
	var c = driving; var p: Player = game.player
	var b = _builder()
	if b != null and b.placer.active: b.placer.set_active(false)
	if game.hud.is_open() and game.hud.window_kind == "build": U.close(game, false)
	p.crouch = false; p.equipped = null
	dash.visible = true
	# ---- the controls
	var thr := 0.0; var st := 0.0; var hand := false; var horn := false
	if drive_override != null:
		thr = float(drive_override.get("thr", 0.0)); st = float(drive_override.get("steer", 0.0)); hand = bool(drive_override.get("hand", false))
	elif not ui_open and game.action == null:
		var S := Settings
		thr = (1.0 if S.key_down("forward") else 0.0) - (1.0 if S.key_down("back") else 0.0)
		st = (1.0 if S.key_down("left") else 0.0) - (1.0 if S.key_down("right") else 0.0)
		hand = S.key_down("jump"); horn = S.key_down("attack")
	_wetness = game.modules.weather.wet if game.modules.has("weather") else 0.0
	c.surface = surface_at(c.pos.x, c.pos.z, _wetness)
	# ---- standing still it is as solid as any other; moving, it is out of the world
	_cranking(dt)
	if thr != 0.0 and not c.started and c.can_start(): crank()
	var idle: bool = thr == 0.0 or not c.running()
	if c.vel.length() < 0.05 and idle and not c.airborne: _still_t += dt
	else: _still_t = 0.0
	if _solid and _still_t <= 0.0:
		_drop_boxes(c); _solid = false
	elif not _solid and _still_t > 0.4:
		_put_boxes(c); _solid = true
	var was: Vector3 = c.pos; var was_yaw: float = c.yaw
	if not _solid or st != 0.0:
		c.drive(dt, thr, st, hand, _wetness)
		if _solid: c.pos = was
	else:
		c.throttle = 0.0; c.skid = 0.0
		c.drive(dt, 0.0, 0.0, false, _wetness)
	if c.impact > 1.2: _crash(c)
	_loose_hits(c)
	if not _solid or c.pos != was: _sync_trunk(c)
	_run_over(dt)
	_others(was, was_yaw)
	# ---- the engine draws them
	if c.started and not c.can_start(): c.started = false
	var on: bool = c.running()
	audio.running = on
	_noise_t -= dt
	if _noise_t <= 0.0:
		# (a sound makes the dead look up from what they are beating on: with a crowd at the doors, seldom)
		_noise_t = 0.6 if _beating == 0 or c.vel.length() > 2.5 else 3.0
		if on: game._noise(c.pos, (22.0 + absf(c.speed) * 1.6) * c.parts.loud_k)
	horn = horn and c.parts.has("battery") and c.parts.charge > 0.03
	if horn:
		_horn_t -= dt
		if _horn_t <= 0.0: _horn_t = 0.5; game._noise(c.pos, 70.0)
		game.loud_t = maxf(game.loud_t, 20.0)
	_wear_parts(c, dt, on)
	if c.fuel <= 0.0 and not _said_dry:
		_said_dry = true; game.hud.notify("The tank is empty. It coasts to a stop.", "bad"); Sfx.play("power_off", {"volume": 0.5})
	# ---- lights
	var lit: bool = (_lights if _lights != null else game.sky.daylight < 0.38) and c.parts.has("battery") and c.parts.charge > 0.02
	_lit = lit
	c.model.sync(c.parts, dt)
	c.model.pose(c)
	var ev = game.modules.get("sys_events")
	if ev != null and ev.alarm != null and ev.alarm.car == c: pass          # its own alarm is blinking them
	else: c.model.set_lights(lit, c.braking and (on or lit))
	if c.variant == "police": c.model.flash(_t, horn or (lit and on and _lights == true and game.sky.daylight < 0.38 and horn))
	audio.frame(dt, c, view == "seat", horn)
	vfx.frame(dt, c, c.model.spec, _wetness)
	# ---- whoever is inside
	_seat_player()
	p.noise = 0.0
	p.visibility = 1.0 if lit or on else 0.55
	var dy := wrapf(c.yaw - _yaw_was, -PI, PI); _yaw_was = c.yaw
	if view == "seat": p.yaw += dy
	dash.frame(dt, c, _note(c), lit, _t)

func _note(c) -> String:
	if not c.keys and not c.hotwired: return "No keys   ·   %s  Hotwire" % _alt_name()
	if c.condition <= 0.0: return "Engine dead"
	if c.fuel <= 0.0: return "Out of fuel"
	if not c.parts.on_wheels(): return "A wheel is off"
	if not c.started: return "Starting…" if not _crank.is_empty() else (c.parts.why().trim_suffix(".") if c.parts.why() != "" else "Engine off   ·   %s  Start" % _alt_name())
	if c.parts.temp > Parts.BOIL: return "It is boiling over"
	for i in 4:
		if c.parts.flat(i): return "Flat tire"
	if c.glass <= 0.0: return "A window is out"
	if c.fuel < 0.1: return "Fuel low"
	return ""

func surface_at(x: float, z: float, wet: float) -> String:
	if splat.is_empty(): return "road" if game._on_road(Vector3(x, 0, z)) else "grass"
	var i := clampi(int((x + WorldData.HALF) / WorldData.SIZE * 1024.0), 0, 1023); var j := clampi(int((z + WorldData.HALF) / WorldData.SIZE * 1024.0), 0, 1023)
	var k := (j * 1024 + i) * 4
	if splat[k] > 100: return "road"
	if splat[k + 1] > 120: return "mud" if wet > 0.55 else "dirt"
	return "mud" if wet > 0.8 and WorldData.near_water(x, z) else "grass"

# ------------------------------------------------------------------ knocks
func _wear(c, amt: float) -> void:
	if amt <= 0.0 or c.condition <= 0.0: return
	c.condition = maxf(0.0, c.condition - amt)
	if c.condition <= 0.0 and c == driving and not _said_dead:
		_said_dead = true
		game.hud.notify("The engine dies in a cloud of steam.", "bad"); Sfx.play("power_off", {"volume": 0.8, "pitch": 0.7})

## wear, heat, leaks and bursts while it is driven
func _wear_parts(c, dt: float, on: bool) -> void:
	var pt = c.parts; var hurt: float = pt.tick(dt, c, on, _lit)
	if hurt > 0.0: _wear(c, hurt)
	if pt.burst >= 0:
		Sfx.play("tire_burst", {"pos": c.pos}); game._noise(c.pos, 45.0)
		game.player.cam_shake = maxf(game.player.cam_shake, 0.5); c.body_roll_v += 0.5 if pt.burst % 2 == 1 else -0.5; c.yaw_v += (0.35 if pt.burst % 2 == 0 else -0.35) * clampf(absf(c.speed) / 12.0, 0.0, 1.0)
		game.hud.notify("A tire blows out!", "bad")
	if pt.temp > Parts.BOIL and not _boiled:
		_boiled = true; Sfx.play("hiss"); game.hud.notify("It is boiling over. Stop and let it cool, then look under the hood.", "bad")
	elif pt.temp < 1.02: _boiled = false
	if pt.temp > 1.62 and c.started:
		engine_off(); _wear(c, 12.0); Sfx.play("hiss", {"volume": 1.2}); game.hud.notify("The engine cuts out in a cloud of steam.", "bad")

func _crash(c) -> void:
	var v: float = c.impact
	var p: Player = game.player
	var tree: bool = c.hit_box is WorldData.Circle
	if v < 3.0:
		if _t > _scrape_t:
			_scrape_t = _t + 0.35; Sfx.play("hit_metal", {"pos": c.hit_at, "volume": 0.3 + v * 0.1, "pitch": 0.8})
		p.cam_shake = maxf(p.cam_shake, v * 0.05)
		return
	p.cam_shake = maxf(p.cam_shake, clampf(v * 0.07, 0.2, 1.1))
	Sfx.play("hit_metal", {"pos": c.hit_at, "volume": clampf(v * 0.12, 0.5, 1.6), "pitch": 0.7})
	if v > 7.0: Sfx.play("wood_break" if tree else "machine_place", {"pos": c.hit_at, "volume": clampf(v * 0.08, 0.4, 1.2), "pitch": 0.75})
	game.fx.sparks(c.hit_at, Vector3(c.hit_n.x, 0.4, c.hit_n.y)); game.fx.dust(c.hit_at)
	c.body_pitch_v -= clampf(v * 0.06, 0.0, 1.0) * signf(-(c.hit_n.x * c.f().x + c.hit_n.y * c.f().z)); c.heave_v += minf(0.8, v * 0.05)
	game._noise(c.pos, 20.0 + v * 2.5)
	if v > 5.0: _wear(c, (v - 5.0) * 1.6)
	if v > 3.6:
		var broke: Array = c.parts.knock(work.frame_of(c).affine_inverse() * c.hit_at, v, c.hull)
		for b in broke:
			if String(b).begins_with("pane_"): _pane_gone(c, b)
			elif String(b).begins_with("lamp_"): Sfx.play("glass_break", {"pos": c.hit_at, "volume": 0.5}); game.hud.notify("A headlight is out.", "bad")
			elif b == "radiator": Sfx.play("hiss", {"pos": c.hit_at}); game.hud.notify("The radiator is split open.", "bad")
	# what was struck gives, if it is the kind that can
	var ref = c.hit_ref
	if ref is Dictionary and v > 4.0 and game.zombies != null:
		var k := String(ref.get("kind", ""))
		if k == "vehicle":
			for o in cars:
				if o.ref == ref and not o.wreck(): _wear(o, (v - 4.0) * 1.2)
		elif ref.get("built", false) or k == "door" or k == "window":
			game.zombies.last_striker = null
			game.zombies._hit_structure(ref, (v - 3.0) * 9.0 * float(c.hull.mass))
	if v > 12.0: game.hurt_player("head", "laceration" if v > 18.0 else "scratch", (v - 12.0) * 2.5, null, "You slam into the wheel!", "face")

## blows on the glass: the pane nearest to `at` takes it, or the weakest of those in front of the driver
func _glass(c, amt: float, at = null) -> void:
	var pick := ""; var h: Dictionary = c.hull
	if at is Vector3:
		var q: Vector3 = work.frame_of(c).affine_inverse() * at
		if q.z > float(h.c1): pick = "pane_front"
		elif q.z < float(h.c0): pick = "pane_rear"
		else:
			pick = "pane_%s%s" % ["r" if c.parts.q.has("pane_rl") and q.z < lerpf(float(h.c0), float(h.c1), 0.42) else "f", "l" if q.x > 0.0 else "r"]
	else:
		for k in ["pane_front", "pane_fl", "pane_fr"]:
			if pick == "" or float(c.parts.q[k]) < float(c.parts.q[pick]): pick = k
	if not c.parts.good(pick): return
	c.parts.q[pick] = maxf(0.0, float(c.parts.q[pick]) - amt)
	if float(c.parts.q[pick]) <= 0.0: _pane_gone(c, pick)

func _pane_gone(c, part: String) -> void:
	own(c)
	Sfx.play("glass_break", {"pos": c.pos + Vector3(0, 1.2, 0)})
	if c == driving: game.hud.notify("%s is gone." % ("The " + String(Parts.INFO[part][0]).to_lower()), "bad")

## an explosion (sys_throw.gd): cars near it suffer
## struck by hand or by a bullet: glass above the doors, metal below
func mod_struck(ref: Dictionary, at: Vector3, dmg: float, bullet: bool) -> void:
	if String(ref.get("kind", "")) != "vehicle": return
	var c = null
	for o in cars:
		if is_same(o.ref, ref): c = o; break
	if c == null: return
	var high: bool = at.y > c.pos.y + 0.92
	if high and c.glass > 0.0: _glass(c, dmg * (1.6 if bullet else 1.0), at)
	if not high or bullet: game.fx.sparks(at, (at - c.pos).normalized() + Vector3.UP * 0.4)
	Sfx.play("hit_metal", {"pos": at, "volume": 0.9, "pitch": 0.75 if not high else 1.05}); game._noise(at, 24.0)
	if not c.wreck(): c.condition = maxf(0.0, c.condition - (0.6 if bullet else 0.25))
	var ev = game.modules.get("sys_events")
	if ev != null: ev.car_struck(c)

func mod_blast(at: Vector3, radius: float, _dmg: float) -> void:
	blast(at, radius)

func blast(at: Vector3, radius: float) -> void:
	for c in cars:
		if c.wreck() or absf(c.pos.x - at.x) > radius + 3.0 or absf(c.pos.z - at.z) > radius + 3.0: continue
		var g: float = maxf(0.0, c.gap(at.x, at.z))
		if g >= radius or absf(c.pos.y - at.y) > radius: continue
		var k: float = 1.0 - g / radius
		_wear(c, 70.0 * k)
		var smashed := false
		for part in c.parts.q.keys():
			var pn := String(part); var amt: float = (160.0 if pn.begins_with("pane_") or pn.begins_with("lamp_") else 40.0) * k
			if not c.parts.good(pn): continue
			c.parts.q[pn] = maxf(0.0, float(c.parts.q[pn]) - amt)
			if pn.begins_with("pane_") and not c.parts.good(pn): smashed = true
		for i in 4:
			if game.rng.randf() < k * 0.8 - 0.2: c.parts.puncture(i)
		c.parts._sum()
		if smashed: Sfx.play("glass_break", {"pos": c.pos + Vector3(0, 1.2, 0)})
		own(c)

# ------------------------------------------------------------------ the dead round a car
func _heavy(z) -> bool:
	return int(z.type) == 2 or int(z.type) == 5

## bodies in the way of the driven car are struck, thrown, or stand aside. Nothing upright is ever inside it.
func _run_over(dt: float) -> void:
	if game.zombies == null: return
	var c = driving; var zs = game.zombies
	var sp: float = c.vel.length()
	var act: Array = zs._active
	var reach: float = c.hl() + 1.6
	for z in act.duplicate() if sp > 3.0 else act:
		var dx: float = z.pos.x - c.pos.x; var dz: float = z.pos.z - c.pos.z
		if absf(dx) > reach or absf(dz) > reach or absf(z.pos.y - c.pos.y) > 1.8 or z.state == &"dead": continue
		var r: float = 0.3 * z.scale
		var g: float = c.gap(z.pos.x, z.pos.z)
		if g > r + 0.08: continue
		if z.crawler or zs._flat(z):
			# under the wheels
			if g < -0.15 and sp > 2.0 and _t - float(_zhit.get(z.id, -9.0)) > 0.7:
				_zhit[z.id] = _t
				zs.damage(z, 14.0 + sp * 4.0, Vector3(c.vel.x, 0, c.vel.y) / maxf(sp, 0.1), {"knock": 0.4, "by_player": true, "part": 1})
				c.heave_v += 0.7; c.body_roll_v += randf_range(-0.5, 0.5); c.speed *= 0.95; c.vel *= 0.95
				Sfx.play("bone_crack", {"pos": z.pos, "volume": 0.8}); game.fx.blood(z.pos + Vector3(0, 0.2, 0), Vector3.UP)
			continue
		# is it coming at them, or are they leaning on it?
		var toward: float = (c.vel.x * dx + c.vel.y * dz) / maxf(0.1, sqrt(dx * dx + dz * dz))
		if sp > 3.0 and toward > sp * 0.25 and _t - float(_zhit.get(z.id, -9.0)) > 0.45:
			_strike(c, z, sp)
			if z.state == &"dead": continue
	_push_out(false)

func _strike(c, z, sp: float) -> void:
	var zs = game.zombies
	_zhit[z.id] = _t
	var heavy := _heavy(z)
	var dir := Vector3(c.vel.x, 0, c.vel.y).normalized()
	var side: float = (z.pos.x - c.pos.x) * c.l().x + (z.pos.z - c.pos.z) * c.l().z
	dir = (dir + c.l() * clampf(side, -1.0, 1.0) * 0.5).normalized()
	var killed: bool = zs.damage(z, sp * 9.0, dir, {"head": false, "knock": minf(6.0, sp * 0.4), "by_player": true, "part": 1})
	_wear(c, (4.0 if heavy else 0.8) * sp / 10.0)
	var keep := 0.55 if heavy else 0.955
	c.vel *= keep; c.speed *= keep
	Sfx.play("hit_flesh", {"pos": z.pos + Vector3(0, 1, 0), "volume": 1.2, "pitch": 0.8}); Sfx.play("hit_metal", {"pos": z.pos + Vector3(0, 0.8, 0), "volume": 0.35 + sp * 0.03, "pitch": 0.7})
	game.fx.blood(z.pos + Vector3(0, 1.1, 0), dir)
	if killed and game.rng.randf() < 0.6: game.fx.blood_pool(z.pos + dir * 0.6, 0.9)
	game.player.cam_shake = maxf(game.player.cam_shake, 0.8 if heavy else 0.22)
	c.body_pitch_v -= 0.5 if heavy else 0.18
	game.hud.hitmark(killed)

## animals are struck like the dead are. People get out of the way, are clipped if it comes too fast, and where
## one cannot give way (at a bench, against a wall) the car stops short of them
func _others(was: Vector3, was_yaw: float) -> void:
	var c = driving
	var sp: float = c.vel.length()
	var reach: float = c.hl() + 2.0
	var wild = game.modules.get("sys_animals")
	if wild != null:
		for a in wild.list:
			if absf(a.pos.x - c.pos.x) > reach or absf(a.pos.z - c.pos.z) > reach or absf(a.pos.y - c.pos.y) > 1.8 or a.dead: continue
			var r: float = minf(0.3, float(a.spec.r) * a.scale)
			if c.gap(a.pos.x, a.pos.z) > r + 0.1: continue
			var out := _outward(c, a.pos)
			if sp > 2.5 and _t - float(_zhit.get(a, -9.0)) > 0.5:
				_zhit[a] = _t
				wild.damage(a, sp * 9.0, Vector3(c.vel.x, 0, c.vel.y) / sp, "player", c.pos)
				var big: bool = a.spec.r > 0.3
				if big: _wear(c, 0.8 * sp / 10.0); c.vel *= 0.93; c.speed *= 0.93; c.body_pitch_v -= 0.2
				Sfx.play("hit_metal", {"pos": a.pos, "volume": 0.6 if big else 0.2, "pitch": 0.7})
				game.player.cam_shake = maxf(game.player.cam_shake, 0.3 if big else 0.08)
			if not a.dead:
				for i in 6:
					if c.gap(a.pos.x, a.pos.z) >= r: break
					wild._nudge(a, Vector2(out.x, out.z) * 0.06)
	var town = game.modules.get("sys_town")
	if town == null or town.get("people") == null: return
	for q in town.people.list:
		if absf(q.pos.x - c.pos.x) > reach or absf(q.pos.z - c.pos.z) > reach or absf(q.pos.y - c.pos.y) > 1.8 or not town.people.present(q): continue
		var r := 0.3
		if c.gap(q.pos.x, q.pos.z) >= r: _beside_at[q] = q.pos; continue
		if sp > 5.0 and _t - float(_zhit.get(q, -9.0)) > 1.0:
			_zhit[q] = _t
			q.hp = maxf(8.0, q.hp - sp * 2.5)
			game.fx.blood(q.pos + Vector3(0, 0.9, 0), Vector3(c.vel.x, 0, c.vel.y) / sp); Sfx.play("hit_flesh", {"pos": q.pos})
			if not q.fixed: town.people._strike(q, &"hit", 0.35)
			town.people.say(q, "Watch where you're driving!", 4.0)
		var to: Vector3 = _clear_of(c, q.pos, r) if not q.fixed else Vector3.INF
		if to == Vector3.INF and not q.fixed and _beside_at.has(q):
			var b: Vector3 = _beside_at[q]                 # they walked into it: back to where they were
			if c.gap(b.x, b.z) >= 0.12 and b.distance_to(q.pos) < 1.5: to = b
		if to != Vector3.INF:
			q.pos = to; town.people._place(q)
		else:
			c.pos = was; c.yaw = was_yaw; c.vel = Vector2.ZERO; c.speed = 0.0; c.yaw_v = 0.0
			return

## the way out from under a car, from a point inside it
func _outward(c, p: Vector3) -> Vector3:
	var to: Vector3 = _spots(c, p, 0.0)[0] - p
	to.y = 0.0
	return to.normalized()

## the two nearest points beside a car, `r` off its sides: the nearer first
func _spots(c, p: Vector3, r: float) -> Array:
	var fx: float = sin(c.yaw); var fz: float = cos(c.yaw)
	var dx: float = p.x - c.pos.x; var dz: float = p.z - c.pos.z
	var a: float = dx * fx + dz * fz - c.zc(); var b: float = dx * fz - dz * fx
	var sa := signf(a) if a != 0.0 else 1.0; var sb := signf(b) if b != 0.0 else 1.0
	var at := func(m: float, n: float) -> Vector3: return Vector3(c.pos.x + fx * (m + c.zc()) + fz * n, p.y, c.pos.z + fz * (m + c.zc()) - fx * n)
	var side: Vector3 = at.call(a, sb * (c.hull.hw + r + 0.01)); var end: Vector3 = at.call(sa * (c.hl() + r + 0.01), b)
	return [side, end] if c.hull.hw - absf(b) <= c.hl() - absf(a) else [end, side]

func _clear_of(c, p: Vector3, r: float) -> Vector3:
	for s in _spots(c, p, r):
		var q := _free_at(p, s, r)
		if q != Vector3.INF: return q
	# something stands just there: anywhere close by that is out of the car
	for rad in [0.35, 0.7, 1.1]:
		for k in 12:
			var s2 := p + Vector3(cos(k * TAU / 12.0), 0, sin(k * TAU / 12.0)) * float(rad)
			if c.gap(s2.x, s2.z) < r: continue
			var q2 := _free_at(p, s2, r)
			if q2 != Vector3.INF: return q2
	return Vector3.INF

func _free_at(p: Vector3, s: Vector3, r: float) -> Vector3:
	if WorldData.blocked(p + Vector3(0, 0.9, 0), s + Vector3(0, 0.9, 0)): return Vector3.INF
	var res := WorldData.resolve(s, r, 1.7)
	var gy: float = maxf(res.ground_y, WorldData.height_at(s.x, s.z))      # (no box underfoot: the earth itself)
	if Vector2(res.pos.x - s.x, res.pos.z - s.z).length() > 0.02 or absf(gy - p.y) > 0.6: return Vector3.INF
	return Vector3(s.x, gy, s.z)

## whoever still overlaps the car is set beside it (and drawn there), as far as the walls behind allow
func _push_out(redraw: bool) -> void:
	var c = driving; var zs = game.zombies
	var reach: float = c.hl() + 1.6
	for z in zs._active:
		var dx: float = z.pos.x - c.pos.x; var dz: float = z.pos.z - c.pos.z
		if absf(dx) > reach or absf(dz) > reach or z.state == &"dead" or absf(z.pos.y - c.pos.y) > 1.8: continue
		if z.crawler or zs._flat(z): continue
		var r: float = 0.3 * z.scale
		if c.gap(z.pos.x, z.pos.z) >= r - 0.005: continue
		var x0: float = z.pos.x; var z0: float = z.pos.z
		_beside(c, z, r)
		if redraw and z.body >= 0 and (x0 != z.pos.x or z0 != z.pos.z): zs.bodies.set_pose(z.body, z.pos, z.yaw)

func _beside(c, z, r: float) -> void:
	var zs = game.zombies
	var fx: float = sin(c.yaw); var fz: float = cos(c.yaw)
	var dx: float = z.pos.x - c.pos.x; var dz: float = z.pos.z - c.pos.z
	var a: float = dx * fx + dz * fz - c.zc(); var b: float = dx * fz - dz * fx
	var pa: float = c.hl() + r - absf(a); var pb: float = c.hull.hw + r - absf(b)
	var start: Vector3 = z.pos
	for turn in 2:
		var na := a; var nb := b
		if (pb <= pa) == (turn == 0): nb = (1.0 if b >= 0.0 else -1.0) * (c.hull.hw + r + 0.01)
		else: na = (1.0 if a >= 0.0 else -1.0) * (c.hl() + r + 0.01)
		na += c.zc()
		z.pos.x = c.pos.x + fx * na + fz * nb; z.pos.z = c.pos.z + fz * na - fx * nb
		var tx: float = z.pos.x; var tz: float = z.pos.z
		if WorldData.blocked(start + Vector3(0, 0.9, 0), z.pos + Vector3(0, 0.9, 0)):
			z.pos = start; continue
		zs._collide(z)
		if c.gap(z.pos.x, z.pos.z) > r - 0.12:
			z.pos.y = WorldData.ground_y(z.pos.x, z.pos.z, z.pos.y + 0.2)
			return
		if Vector2(z.pos.x - tx, z.pos.z - tz).length() < 0.001: return
		z.pos = start
	# crushed against something: it goes down
	z.pos = start
	if _t - float(_zhit.get(z.id, -9.0)) > 0.4:
		_zhit[z.id] = _t
		zs.damage(z, 35.0, Vector3(dx, 0, dz), {"knock": 3.0, "by_player": true, "part": 1})
		if _heavy(z) and z.state != &"dead": zs._knock_down(z, 1, &"chase")

func mod_zombie_host(host: Dictionary) -> void:
	if driving == null: return
	var c = driving
	host.player_inside = false; host.player_bleeding = false
	if game.zombies == null or c.vel.length() > 2.5: return
	# they beat on the part of the car they have reached, if the seat is out of reach
	_beating = 0
	for z in game.zombies._active:
		if z.state == &"bash" and is_same(z.bash_ref, c.ref): _beating += 1
		if z.prey != null or not (z.state == &"chase" or z.state == &"attack" or z.state == &"investigate"): continue
		if absf(z.pos.x - c.pos.x) > 5.0 or absf(z.pos.z - c.pos.z) > 5.0: continue
		if c.gap(z.pos.x, z.pos.z) < 0.3 * z.scale + 0.35 and Vector2(z.pos.x - _seat.x, z.pos.z - _seat.z).length() > 1.36 * z.scale:
			if c.boxes.is_empty(): continue
			_beating += 1
			game.zombies._set_state(z, &"bash"); z.bash_ref = c.ref; z.after = &"chase"

func _bang(z, hard: float) -> void:
	var c = driving
	_wear(c, 0.8 * hard)
	if _t > _bang_t:
		_bang_t = _t + 0.12
		Sfx.play("zombie_bang", {"pos": z.pos + Vector3(0, 1.0, 0) if z != null else c.pos + Vector3(0, 1, 0)})
	game.player.cam_shake = maxf(game.player.cam_shake, 0.18)
	c.body_roll_v += randf_range(-0.35, 0.35); c.heave_v += 0.12
	if c.vel.length() < 2.5: _glass(c, 5.0 * hard, z.pos if z != null else null)

func _structure_hit(ref, _dmg) -> void:
	if driving != null and ref is Dictionary and is_same(ref, driving.ref):
		var z = game.zombies.last_striker
		if z != null and driving.glass <= 0.0 and Vector2(z.pos.x - _seat.x, z.pos.z - _seat.z).length() < 1.95 and game.rng.randf() < 0.3: _struck(z, _dmg)
		else: _bang(z, 2.0 if z != null and _heavy(z) else 1.0)

## a blow aimed at the driver: metal and glass take it, until the glass is gone
func _struck(z, dmg := 0.0) -> void:
	if driving == null:
		game._player_attacked(z, dmg); return
	var c = driving
	if c.glass <= 0.0 and c.vel.length() < 2.5 and game.rng.randf() < 0.42:
		game._player_attacked(z, dmg)
		game.player.vel = Vector3.ZERO
		return
	_bang(z, 2.0 if _heavy(z) else 1.0)

# ------------------------------------------------------------------ the camera
func mod_camera(cam: Camera3D, dt: float) -> bool:
	if driving == null: return false
	_push_out(true)
	var c = driving; var p: Player = game.player
	if game._mouse.length() > 0.5: _look_idle = 0.0
	else: _look_idle += dt
	var sh: Vector3 = Vector3(randf_range(-1, 1), randf_range(-1, 1), 0.0) * p.cam_shake * 0.05 * float(Settings.v("cam_shake"))
	var fast := clampf(absf(c.speed) / 26.0, 0.0, 1.0)
	var fov := float(Settings.v("fov"))
	c.model.show_driver(view != "seat", c.hull.eye)
	c.model.cockpit(view == "seat", c, _lit, game.sky.daylight)
	if view == "seat":
		p.yaw = c.yaw + PI + clampf(wrapf(p.yaw - c.yaw - PI, -PI, PI), -2.5, 2.5)
		var t: Transform3D = c.model.transform * c.model.body.transform
		cam.global_transform = Transform3D(t.basis.orthonormalized() * Basis(Vector3.UP, p.yaw - c.yaw) * Basis(Vector3.RIGHT, p.pitch), t * (Vector3(c.hull.eye) + sh * 0.4))
		cam.fov = fov + fast * 5.0
		return true
	# behind and above, drifting back in line when the mouse is left alone
	if _look_idle > 1.1:
		var tgt: float = c.yaw + PI + (PI if c.speed < -3.0 else 0.0)
		var k := 1.0 - exp(-dt * (1.2 + absf(c.speed) * 0.22)) if absf(c.speed) > 0.8 else 0.0
		p.yaw += wrapf(tgt - p.yaw, -PI, PI) * k
		p.pitch = lerpf(p.pitch, -0.17 + c.pitch * 0.6 * cos(wrapf(tgt - p.yaw, -PI, PI)), k)
	p.pitch = clampf(p.pitch, -1.1, 0.45)
	if not _view_was:
		_view_was = true; _cam_d = 3.0
	var len: float = c.hull.z1 - c.hull.z0
	var pivot: Vector3 = c.pos + Vector3(0, float(c.hull.h) + 0.55, 0) + c.f() * c.zc()
	var back := -Vector3(-sin(p.yaw) * cos(p.pitch), sin(p.pitch), -cos(p.yaw) * cos(p.pitch))
	var free := cam_free(pivot, back, len * 0.95 + 2.6 + fast * 1.3)
	_cam_d = minf(free, lerpf(_cam_d, free, 1.0 - exp(-dt * 4.0)))
	var at := pivot + back * _cam_d
	at.y = maxf(at.y, WorldData.height_at(at.x, at.z) + 0.45)
	if WorldData.water_depth(at.x, at.z) > 0.0: at.y = maxf(at.y, float(WorldData.lake.level) + 0.4)
	cam.global_position = at
	var look := pivot + Vector3(0, -0.25, 0) - back * 2.0
	if at.distance_to(look) > 0.3: cam.look_at(look + sh, Vector3.UP)
	cam.fov = fov + fast * 9.0
	return true

## how far back from the pivot the camera may go: nothing solid, no roof and no ground between or just beside
func cam_free(o: Vector3, d: Vector3, want: float) -> float:
	var best := want
	var right := d.cross(Vector3.UP).normalized(); var up := right.cross(d)
	for k in [[0.0, 0.0], [0.28, 0.16], [-0.28, 0.16], [0.28, -0.16], [-0.28, -0.16]]:
		var q: Vector3 = o + right * k[0] + up * k[1]
		best = minf(best, float(WorldData.raycast(q, d, best).t) - 0.2)
		for h in _houses:
			if h[0].x > o.x + want or h[1].x < o.x - want or h[0].z > o.z + want or h[1].z < o.z - want: continue
			var t := U.ray_box(q, d, h[0], h[1], best)
			if t > 0.0: best = minf(best, t - 0.2)
	best = minf(best, WorldData.ray_ground(o, d, best) - 0.3)
	return maxf(0.3, best)
