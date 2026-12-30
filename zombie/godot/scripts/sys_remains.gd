extends Node3D
## What is left behind, and what has to be done about it. Blood drips from whoever bleeds and is carried about on boots;
## the dead lie where they fell for days, rot, draw flies and stink. They can be searched, cut out of their clothes,
## dragged off by the ankles, buried or burnt in a heap; the townsfolk clear their own streets. The living leave a scent the
## dead can follow, and whoever has the stomach for it can cover it with theirs.
##
##   drag                      the corpse held by the ankles, or null        burn_at(at)   sets fire to every body lying there
##   guts                      how thickly the player is smeared with the dead (0..1); washes and wears off
##   chore(r)                  what a resident should do about the dead lying in town ({} = nothing)

const U := preload("res://scripts/sys_util.gd")
const People := preload("res://scripts/people.gd")
const HEAP := 2.7                    # bodies within this of a fire burn in it
const BURN_T := 44.0

var game
var stains: Stains
var drag = null
var guts := 0.0
var graves: Array = []               # [Vector3, yaw]
var burnt: Array = []                # [Vector3, how wide]: ground that a fire went over
var pit := Vector3.INF               # where the town burns its dead
var haulers: Dictionary = {}         # corpse id -> resident
var scent: Array = []
var _t := 0.0
var _soles := 0.0
var _foot := 1
var _drip_d := 0.0
var _drip_t := 0.0
var _last := Vector3.ZERO
var _scent_from := Vector3.INF
var _scent_t := 0.0
var _smear_from := Vector3.INF
var _drag_v := 0.0
var _pit_t := 0.0
var _town_t := 0.0
var _fires: Array = []               # {at, t, dead: [corpse], look}
var _rows: Array = []
var _flies: MultiMeshInstance3D
var _buzz: AudioStreamPlayer3D
var _fly_t := 0.0
var _fly_on: Array = []
var _nodes: Array = []
var _mound: Mesh
var _glide: Array = []               # bodies being lifted or let down
var _dip := 0.0
var _press_t := 0.0
var _pressed := -1

# ------------------------------------------------------------------ a game begins, a game is kept
func mod_started(new_game: bool) -> void:
	stains = game.fx.stains; stains.game = game
	drag = null; _glide.clear(); haulers.clear(); scent.clear(); _fires.clear(); _fly_on.clear(); _soles = 0.0; _last = game.player.pos; _scent_from = Vector3.INF; _t = 0.0
	if new_game:
		stains.clear(); guts = 0.0; pit = Vector3.INF; burnt.clear(); _set_graves([])
	else:
		for b in burnt: _blacken(b[0], b[1])
	if not new_game and not _rows.is_empty() and game.zombies != null:
		for row in _rows:
			var z = game.zombies.lay_out(row)
			if z == null: continue
			if row.has("loot"):
				var inv := Inventory.new(20.0); inv.load_rows(row.loot); z.loot = inv; z.set_meta("searched", true)
			if row.has("cut"): z.set_meta("cut", true)
		var sl = U.mod(game, "sys_loot")
		if sl != null: sl._sweep()
	_rows = []
	if not game.zombies.structure_hit.is_connected(_on_struck): game.zombies.structure_hit.connect(_on_struck)

func mod_save() -> Dictionary:
	var out: Array = []
	if game.zombies != null:
		for z in game.zombies.list:
			if String(z.state) != "dead": continue
			var row: Dictionary = game.zombies.corpse_row(z)
			if z.loot is Inventory and z.get_meta("searched", false): row["loot"] = z.loot.to_rows()
			if z.get_meta("cut", false): row["cut"] = 1
			out.append(row)
	var gr: Array = []
	for g in graves: gr.append([snappedf(g[0].x, 0.01), snappedf(g[0].y, 0.01), snappedf(g[0].z, 0.01), snappedf(g[1], 0.01)])
	return {"corpses": out, "stains": stains.rows(), "graves": gr, "burnt": burnt.map(func(b) -> Array: return [snappedf(b[0].x, 0.01), snappedf(b[0].y, 0.01), snappedf(b[0].z, 0.01), snappedf(b[1], 0.01)]), "guts": snappedf(guts, 0.01), "pit": [pit.x, pit.y, pit.z] if pit != Vector3.INF else []}

func mod_load(d: Dictionary) -> void:
	_rows = d.get("corpses", []); game.fx.stains.load_rows(d.get("stains", [])); guts = float(d.get("guts", 0.0))
	var q: Array = d.get("pit", []); pit = Vector3(q[0], q[1], q[2]) if q.size() == 3 else Vector3.INF
	_set_graves(d.get("graves", [])); burnt.clear()
	for b in d.get("burnt", []): burnt.append([Vector3(b[0], b[1], b[2]), float(b[3])])

func _set_graves(rows: Array) -> void:
	for n in _nodes: n.queue_free()
	_nodes.clear(); graves.clear()
	for g in rows: _grave(Vector3(g[0], g[1], g[2]), float(g[3]))

# ------------------------------------------------------------------ every frame
func mod_process(dt: float, dt_min: float, ui_open: bool) -> void:
	_t += dt
	var p = game.player; var w = game.modules.get("weather"); var rain: float = w.rain if w != null else 0.0; var white: bool = w != null and w.cold
	stains.tick(dt, dt_min, rain, white and rain > 0.05)
	for i in range(_glide.size() - 1, -1, -1):
		var g: Dictionary = _glide[i]; g.t += dt; var k := smoothstep(0.0, 1.0, float(g.t) / float(g.secs)); var gz = g.z
		if not gz.gone and gz.body >= 0 or k >= 1.0:
			gz.pos = (g.from as Vector3).lerp(g.to, k); gz.yaw = lerp_angle(float(g.yaw[0]), float(g.yaw[1]), k); game.zombies.bodies.set_pose(gz.body, gz.pos, gz.yaw) if gz.body >= 0 else null
		if k >= 1.0: _glide.remove_at(i)
	if drag != null: _pull(dt, ui_open)
	_tread(p, w); _bleed(p, dt); _leave_scent(p, dt, rain if not game._sheltered() and not white else 0.0)
	_last = p.pos
	if guts > 0.0:
		guts = maxf(0.0, guts - dt_min / 200.0 - (rain * dt_min / 22.0 if not game._sheltered() and not white else 0.0) - (dt * 0.4 if WorldData.water_depth(p.pos.x, p.pos.z) > 0.8 else 0.0))
		if guts <= 0.0: game.hud.notify("The smell of them has worn off you. They will know you again.", "bad")
	for i in range(_fires.size() - 1, -1, -1):
		if not _burning(_fires[i], dt): _fires.remove_at(i)
	p.stats.guts = guts
	_press_t -= dt
	if _press_t <= 0.0: _press_t = 0.12 if drag != null else 0.5; _press(p.pos)
	_buzzing(dt)
	_town_t -= dt
	if _town_t <= 0.0: _town_t = 3.0; _town_smell()

## the grass under the dead lies flat, and none grows on turned earth
func _press(at: Vector3) -> void:
	var n = game.world.nature if game.world != null else null
	if n == null or game.zombies == null: return
	var l: Array = []; var town = U.mod(game, "sys_town")
	for z in game.zombies.list:
		if String(z.state) == "dead" and not z.raised and z.pos.distance_squared_to(at) < 1300.0:
			var b: Dictionary = game.zombies.lie_of(z); l.append([z.pos.distance_squared_to(at), Vector4(b.feet.x, b.feet.z, b.head.x, b.head.z), 0.34 * z.scale, 0.0])
	for g in graves:
		if g[0].distance_squared_to(at) < 1300.0: var u := Vector3(sin(g[1]), 0, cos(g[1])) * 0.62; l.append([g[0].distance_squared_to(at), Vector4(g[0].x - u.x, g[0].z - u.z, g[0].x + u.x, g[0].z + u.z), 0.62, 1.0])
	if town != null:
		for g in town.graves:
			var q := Vector3(g.x, g.y, g.z)
			if q.distance_squared_to(at) < 1300.0: var u := Vector3(sin(float(g.yaw)), 0, cos(float(g.yaw))) * 0.7; l.append([q.distance_squared_to(at), Vector4(q.x - u.x, q.z - u.z, q.x + u.x, q.z + u.z), 0.5, 1.0])
	if l.is_empty() and _pressed == 0: return
	l.sort_custom(func(a, b) -> bool: return a[0] < b[0]); _pressed = l.size()
	n.press_grass(l.slice(0, 24).map(func(e) -> Array: return [e[1], e[2], e[3]]))

## fire has gone over this: black ground, nothing green on it, and the blood that lay there is gone with it
func char_ground(at: Vector3, r: float) -> void:
	for b in burnt:
		if b[0].distance_to(at) < 1.2 and r <= float(b[1]) + 0.2: return
	burnt.append([at, r]); _blacken(at, r)
	if burnt.size() > 40: burnt.remove_at(0)

func _blacken(at: Vector3, r: float) -> void:
	var th = U.mod(game, "sys_throw"); var b = U.mod(game, "sys_build")
	if th != null: th.fx.scorch(at, r * 1.25)
	if b != null and WorldData.floor_at(at.x, at.z).is_empty() and absf(at.y - WorldData.height_at(at.x, at.z)) < 0.6: b._paint_dirt(at.x, at.z, r * 1.2)
	if stains != null: stains.scrub(at, r * 0.8)

# ------------------------------------------------------------------ boots and blood
func _tread(p, w) -> void:
	if not p.stepped: return
	_foot = -_foot
	var wet := stains.wet_at(p.pos)
	if wet > 0.2: _soles = maxf(_soles, wet)
	var way: Vector3 = p.pos - _last; way.y = 0.0
	var fwd := Vector3(-sin(p.yaw), 0, -cos(p.yaw)); var up: Vector3 = way.normalized() if way.length() > 0.004 and way.normalized().dot(fwd) > -0.3 else fwd
	var side := up.cross(Vector3.UP) * 0.095 * _foot; var bare: bool = p.worn.feet == null
	var cell := Stains.BARE if bare else Stains.BOOT; var size := Vector2(0.29, 0.29) if bare else Vector2(0.325, 0.325)
	if _soles > 0.07:
		stains.floor_put(cell, p.pos + side, size, up, Stains.BLOOD, minf(0.7, _soles), clampf(_soles * 1.1, 0.12, 1.0), _foot < 0); _soles *= 0.87
	elif w != null and w.snow > 0.3 and WorldData.floor_at(p.pos.x, p.pos.z).is_empty() and p.pos.y < WorldData.height_at(p.pos.x, p.pos.z) + 0.06:
		stains.floor_put(cell, p.pos + side, size, up, Stains.SNOW, 0.0, 0.95, _foot < 0)

## whoever bleeds leaves drops, closer together the worse it is, and a pool where they stop
func _bleed(p, dt: float) -> void:
	var b: float = p.stats.bleeding()
	if b < 0.25 or p.sleeping: return
	var v = U.mod(game, "sys_vehicles")
	if v != null and v.driving != null: return
	_drip_d += Vector2(p.pos.x - _last.x, p.pos.z - _last.z).length(); _drip_t += dt
	var every := clampf(2.6 - b * 0.5, 0.55, 2.4)
	if _drip_d > every:
		_drip_d = 0.0; _drip_t = 0.0; var s := randf_range(0.28, 0.42) + minf(b, 4.0) * 0.05
		stains.floor_put(Stains.DRIP if b < 1.6 else Stains.DROPS, p.pos + Vector3(randf_range(-0.12, 0.12), 0, randf_range(-0.12, 0.12)), Vector2(s, s))
	elif _drip_t > 7.0 / maxf(b, 0.4):
		_drip_t = 0.0; stains.pool(p.pos + Vector3(randf_range(-0.1, 0.1), 0, randf_range(-0.1, 0.1)), 0.16 + minf(b, 4.0) * 0.06, 4.0)

## a hand slapped on a wall leaves its mark
func _on_struck(_ref, _dmg: float) -> void:
	var z = game.zombies.last_striker
	if z == null or randf() > 0.3 or z.pos.distance_squared_to(game.player.pos) > 900.0: return
	var d := Vector3(sin(z.yaw + randf_range(-0.25, 0.25)), 0, cos(z.yaw)).normalized(); var o: Vector3 = z.pos + Vector3(0, randf_range(1.0, 1.5) * z.scale, 0); var h := WorldData.raycast(o, d, 1.6)
	if h.t >= 1.6 or not (h.obj is WorldData.Box) or String(h.obj.tag) in ["door", "glass", "window"] or absf(h.normal.y) > 0.3: return
	stains.on_wall(Stains.HAND if randf() < 0.45 else Stains.HAND_DRAG, o + d * float(h.t), h.normal, Vector2(0.27, 0.27), Vector3(randf_range(-0.25, 0.25), 1, randf_range(-0.25, 0.25)), Stains.BLOOD if randf() < 0.6 else Stains.ROT, 0.5, randf() < 0.5)

# ------------------------------------------------------------------ the trail one leaves in the air
## 0 clean .. about 1.3 bloody, filthy and unwashed; nothing at all under a coat of the dead
func smell() -> float:
	var st = game.player.stats
	var k: float = 0.1 + st.filth * 0.62 + (0.55 if st.bleeding() > 0.3 else 0.0) + game.player.bloody * 0.12
	return k * (1.0 - minf(1.0, guts * 1.3)) * (1.0 - 0.4 * st.wetness)

func _leave_scent(p, dt: float, rain: float) -> void:
	_scent_t += dt
	while not scent.is_empty() and (_t - float(scent[0][2]) > game.zombies.SCENT_LIFE or scent.size() > 70): scent.remove_at(0)
	if rain > 0.05:
		for s in scent: s[1] = float(s[1]) * (1.0 - minf(0.5, rain * dt * 0.03))
	if _scent_from == Vector3.INF or p.pos.distance_to(_scent_from) > 2.6 or _scent_t > 9.0:
		_scent_from = p.pos; _scent_t = 0.0; scent.append([p.pos, smell(), _t])

func mod_zombie_host(host: Dictionary) -> void:
	var w = game.modules.get("weather"); var k: float = clampf(w.wind * 1.25, 0.0, 1.0) if w != null else 0.0
	host["player_smell"] = smell(); host["wind"] = Vector2(0.912, 0.410) * k; host["scent"] = scent; host["scent_now"] = _t
	if guts > 0.08:
		var p = game.player; var calm: bool = not p.sprinting and game.swing_timer <= 0.0 and game.loud_t < 6.0
		if calm: host["player_visibility"] = float(host.player_visibility) * (1.0 - 0.86 * clampf(guts * 1.6, 0.0, 1.0)) - 0.42 * clampf(guts * 1.6, 0.0, 1.0)
		host["player_bleeding"] = false

# ------------------------------------------------------------------ what can be done with a body
func mod_actions(t: Dictionary, out: Array) -> void:
	var z = t.get("corpse")
	if z == null: return
	var p = game.player; var knife: bool = p.inv.has_tool("knife")
	out.append({"label": "Drag it by the ankles", "sub": "Slow. Both hands", "act": take.bind(z)})
	if z.charred <= 0.0:
		if not z.get_meta("cut", false): out.append({"label": "Cut the clothes off", "sub": "For rags", "act": func() -> void:
			Sfx.play("zipper", {"pos": z.pos}); game.start_action("Cutting the clothes off…", 2.5 if knife else 5.0, func() -> void:
				z.set_meta("cut", true); game.give_or_drop("rag", game.rng.randi_range(1, 3)); _handled(z), true)})
		out.append({"label": "Smear yourself with it", "sub": "The dead will take you for one of them, as long as you keep calm", "off": "You are covered in it already" if guts > 0.85 else "", "act": _smear.bind(z)})
	var soft := _soft(z)
	out.append({"label": "Bury it", "sub": "A shallow grave", "off": "You need a shovel" if p.inv.count("shovel") == 0 else soft, "act": bury.bind(z)})
	var can: bool = p.inv.count("gas_can") > 0; var logs: bool = p.inv.count("log") >= 2 and p.inv.count("rag") >= 1
	var n := heap(_mid(z)).size()
	out.append({"label": "Burn it" if n < 2 else "Burn all %d" % n, "sub": "Takes a gas can" if can else "Takes two logs and a rag", "off": "You have nothing to light it with" if not p.inv.has_tool("fire") else ("You need a gas can, or two logs and a rag" if not can and not logs else ("Not in here" if not WorldData.floor_at(z.pos.x, z.pos.z).is_empty() else "")), "act": _light.bind(z, can)})

func _mid(z) -> Vector3: return game.zombies.lie_of(z).mid
## the way a body lies: from the ankles to the head
func _along(z) -> Vector3: return game.zombies.lie_of(z).dir

## bare hands in what is rotting: one brings something home
func _handled(z) -> void:
	var p = game.player; p.bloody = minf(1.0, p.bloody + 0.2); Sfx.play("squelch", {"pos": z.pos})
	if p.worn.hands == null and z.decay > 0.5:
		p.stats.sickness = minf(60.0, p.stats.sickness + 3.0)
		if game.rng.randf() < 0.3: game.hud.notify("You should wear gloves for this.", "")

func _smear(z) -> void:
	game.start_action("Smearing it on…", 5.5, func() -> void:
		var p = game.player; guts = 1.0; p.bloody = 1.0; Sfx.play("squelch", {"pos": z.pos})
		for slot in ["outer", "torso", "legs", "hands"]:
			var s = p.worn.get(slot)
			if s != null: s["blood"] = 1.0; s["dirt"] = maxf(0.7, float(s.get("dirt", 0.0)))
		p.stats.feel("Covered in the dead", 14.0); p.stats.sickness = minf(60.0, p.stats.sickness + 8.0)
		for k in p.stats.parts:
			for w in p.stats.parts[k].wounds:
				if not w.bandaged and game.rng.randf() < 0.45: w.infection = maxf(float(w.infection), 0.12); w.dirty = true
		stains.pool(z.pos, 0.6, 2.0)
		game.hud.notify("You smell like them now. Walk. Do not run, do not swing, and wash before you eat.", ""), true)

# ------------------------------------------------------------------ dragging
func take(z) -> void:
	game.start_action("Getting hold of it…", 1.0, func() -> void:
		if z.gone or String(z.state) != "dead": return
		haulers.erase(z.id); lift(z); drag = z; _smear_from = _mid(z); _drag_v = 0.0; _handled(z); game.player.equipped = null
		game.hud.notify("%s lets go." % Settings.key_name("interact"), ""), true)

## its legs come up, or go down again. The ankles stay where they are meanwhile
func lift(z, held := true) -> void:
	var g: Dictionary = game.zombies.hold(z, held, 0.55 if held else 0.35)
	if not g.is_empty(): g["z"] = z; _glide.append(g)

func let_go() -> void:
	if drag == null: return
	Sfx.play("drop", {"pos": drag.pos, "volume": 0.6}); lift(drag, false); drag = null; _dip = maxf(_dip, 0.01); game.player.load_slow = 1.0

func mod_camera(cam: Camera3D, dt: float) -> bool:
	# bent over it
	_dip = move_toward(_dip, 0.24 if drag != null else 0.0, dt * 0.7)
	if _dip > 0.0: cam.position.y -= smoothstep(0.0, 0.24, _dip) * 0.24
	return false

func mod_blocks_target() -> bool: return drag != null
func mod_blocks_attack() -> bool: return drag != null

func mod_input(ev: InputEvent) -> bool:
	if drag == null: return false
	if Settings.is_action(ev, "interact") and not ev.is_echo(): let_go(); return true
	for a in ["attack", "aim", "reload", "hotbar1", "hotbar2", "hotbar3", "hotbar4", "hotbar5", "hotbar6", "hotbar7", "hotbar8"]:
		if Settings.is_action(ev, a): return true
	return false

## where the two ankles are, in the world (the hands go there), and which way the shins point
func grips() -> Array:
	var side: Vector3 = _along(drag).cross(Vector3.UP) * 0.1 * drag.scale; var at: Vector3 = drag.pos + Vector3(0, (0.71 if drag.down_face >= 0 else 0.64) * drag.scale, 0)
	var k: float = 0.73 if drag.down_face >= 0 else 1.15       # how steep the shins stand
	return [at + side, at - side, -_along(drag) * cos(k) + Vector3(0, sin(k), 0)]

func _pull(dt: float, _ui: bool) -> void:
	var z = drag; var p = game.player
	if z.gone or String(z.state) != "dead" or p.sleeping or p.pos.distance_to(z.pos) > 2.6: let_go(); return
	p.load_slow = 0.44 + p.level("strength") * 0.025 - (0.1 if int(z.type) in [2, 5] else 0.0)
	var moved := Vector2(p.pos.x - _last.x, p.pos.z - _last.z).length()
	p.stats.stamina = maxf(0.0, p.stats.stamina - moved * 0.9)
	trail(z, p.pos, 0.31)
	_drag_v += moved
	if _drag_v > 1.3:
		_drag_v = 0.0; Sfx.play("drag", {"pos": z.pos, "volume": 0.8}); game.make_noise(p.pos, 5.0); p.gain_xp("strength", 0.4, game.game_min)

## Whoever stands at `who` holds the ankles `arm` in front; the rest comes after like a chain, over the ground and round
## corners, whichever way they go. Leaves a smear if it is not long dead.
func trail(z, who: Vector3, arm: float) -> void:
	for g in _glide:
		if g.z == z: return
	var l: float = 1.37 * z.scale; var u := _along(z); var head: Vector3 = z.pos + u * l
	var to := head - who; to.y = 0.0; to = who + (to.normalized() if to.length() > 0.2 else u) * arm
	var foot := WorldData.resolve(Vector3(to.x, z.pos.y, to.z), 0.16, 0.4).pos as Vector3
	var a := head - foot; a.y = 0.0
	if a.length() < 0.05: a = u
	head = foot + a.normalized() * l
	var r := WorldData.resolve(Vector3(head.x, z.pos.y, head.z), 0.2, 0.4); a = r.pos - foot; a.y = 0.0
	if a.length() < 0.3: a = u
	a = a.normalized(); head = foot + a * l
	foot.y = WorldData.ground_y(foot.x, foot.z, z.pos.y + 0.5); head.y = WorldData.ground_y(head.x, head.z, z.pos.y + 0.5)
	var m := foot + a * l * 0.5; var my := WorldData.ground_y(m.x, m.z, z.pos.y + 0.5)
	var rise := clampf((head.y - foot.y) / l, -0.7, 0.7)
	if my > (head.y + foot.y) * 0.5 + 0.05: foot.y = maxf(foot.y, my - 0.12); rise = clampf((head.y - foot.y) / l, -0.7, 0.7)
	var along := Vector3(a.x, rise, a.z).normalized(); var side := a.cross(Vector3.UP); var n := side.cross(along).normalized()
	game.zombies.lay_along(z, foot, a, n if n.y > 0.0 else -n)
	if z.charred <= 0.0 and z.corpse_age < 60.0 * 14.0 and (_smear_from == Vector3.INF or _smear_from.distance_to(m) > 0.5):
		var from := _smear_from; _smear_from = m
		if from != Vector3.INF and from.distance_to(m) < 1.6:
			var k := clampf(1.0 - z.corpse_age / (60.0 * 14.0), 0.15, 1.0) * randf_range(0.45, 0.9)
			stains.floor_put(Stains.SMEAR, (m + from) * 0.5, Vector2(randf_range(0.5, 0.66), 1.12), m - from, Stains.BLOOD, 0.8 * k, k, randf() < 0.5)

# ------------------------------------------------------------------ under the ground
func _soft(z) -> String:
	var m := _mid(z)
	if not WorldData.floor_at(m.x, m.z).is_empty() or WorldData.ground_y(m.x, m.z, m.y + 0.6) > WorldData.height_at(m.x, m.z) + 0.08: return "Not through a floor"
	if game._on_road(m): return "Not through tarmac"
	if WorldData.water_depth(m.x, m.z) > 0.0: return "Not in the water"
	if WorldData.normal_at(m.x, m.z).y < 0.8: return "Too steep here"
	for g in graves:
		if Vector2(g[0].x - m.x, g[0].z - m.z).length() < 1.1: return "Something is buried here already"
	return ""

func bury(z) -> void:
	var p = game.player; var k: float = 1.0 - 0.04 * p.level("strength")
	for i in 6: get_tree().create_timer(0.4 + i * 2.2 * k).timeout.connect(func() -> void:
		if game.action != null and String(game.action.label).begins_with("Digging"): Sfx.play("dig", {"pos": z.pos}); game.fx.dust(z.pos); game.make_noise(p.pos, 7.0))
	game.start_action("Digging a grave…", 14.0 * k, func() -> void:
		if z.gone or String(z.state) != "dead": return
		var m := _mid(z); var a := _along(z); var who := String(z.name)
		_drop_corpse(z); _grave(Vector3(m.x, WorldData.height_at(m.x, m.z), m.z), atan2(a.x, a.z))
		stains.scrub(m, 1.1); p.stats.stamina = maxf(0.0, p.stats.stamina - 35.0); p.gain_xp("strength", 8.0, game.game_min)
		p.stats.feel("Buried %s" % who if who != "" else "Gave one of them a grave", -5.0 if who != "" else -2.0)
		_town_t = 0.0, true)

func _drop_corpse(z) -> void:
	haulers.erase(z.id)
	if drag == z: let_go()
	var sl = U.mod(game, "sys_loot")
	if sl != null: sl.bodies.erase(z)
	z.gone = true; game.zombies.remove(z)

func _grave(at: Vector3, yaw: float) -> void:
	if _mound == null: _mound = heap_mesh()
	var mi := MeshInstance3D.new(); mi.mesh = _mound; mi.position = at
	var n := WorldData.normal_at(at.x, at.z); mi.quaternion = Quaternion(Vector3.UP, n) * Quaternion(Vector3.UP, yaw); add_child(mi); _nodes.append(mi); graves.append([at, yaw])
	var b = U.mod(game, "sys_build")
	if b != null: b._paint_dirt(at.x, at.z, 1.8, 0.3)

## a low heap of turned earth, two metres long, lumpy, with clods round it
static func heap_mesh() -> Mesh:
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES); var ns := FastNoiseLite.new(); ns.frequency = 1.6; ns.seed = 9; ns.fractal_octaves = 4
	var nx := 18; var nz := 34
	for j in nz + 1:
		for i in nx + 1:
			var u := float(i) / nx * 2.0 - 1.0; var v := float(j) / nz * 2.0 - 1.0; var e := pow(absf(u), 2.6) + pow(absf(v), 3.4)
			var h := 0.21 * sqrt(maxf(0.0, 1.0 - e)) * (1.0 + 0.5 * ns.get_noise_2d(u * 1.4, v * 3.2)) + 0.05 * ns.get_noise_2d(u * 6.0, v * 14.0) - 0.05
			st.set_uv(Vector2(u * 0.55, v * 1.15)); st.add_vertex(Vector3(u * 0.56, h, v * 1.1))
	for j in nz:
		for i in nx:
			var a := j * (nx + 1) + i
			for k in [a, a + 1, a + nx + 1, a + 1, a + nx + 2, a + nx + 1]: st.add_index(k)
	st.generate_normals(); st.generate_tangents()
	var m := StandardMaterial3D.new(); m.albedo_color = Color(0.36, 0.28, 0.21); m.roughness = 1.0; m.uv1_scale = Vector3(1.3, 1.3, 1)
	st.set_material(Mats.get_mat("pc_soil") if Mats.obj_defs().has("pc_soil") else m)
	return st.commit()

# ------------------------------------------------------------------ fire
func heap(at: Vector3) -> Array:
	var out: Array = []
	if game.zombies != null:
		for z in game.zombies.list:
			if String(z.state) == "dead" and z.charred < 0.5 and absf(z.pos.y - at.y) < 1.5 and Vector2(_mid(z).x - at.x, _mid(z).z - at.z).length() < HEAP: out.append(z)
	return out

func _light(z, can: bool) -> void:
	game.start_action("Soaking them…" if can else "Stacking the wood…", 3.0 if can else 5.0, func() -> void:
		var p = game.player
		if can:
			if not p.inv.remove("gas_can", 1): return
			game.give_or_drop("gas_can_empty", 1)
		elif not (p.inv.remove("log", 2) and p.inv.remove("rag", 1)): return
		game.hud.refresh(); game.hud.notify("Stand back.", ""); burn_at(_mid(z)), true)

func burn_at(at: Vector3) -> void:
	var th = U.mod(game, "sys_throw"); at.y = WorldData.ground_y(at.x, at.z, at.y + 0.6)
	var l := heap(at); var wide := 1.0
	if not l.is_empty():
		var c := Vector3.ZERO
		for z in l: c += _mid(z)
		c /= l.size(); at = Vector3(c.x, WorldData.ground_y(c.x, c.z, at.y + 0.6), c.z)
	for z in l: var m := _mid(z); wide = maxf(wide, Vector2(m.x - at.x, m.z - at.z).length() + 0.75)
	if th != null: th.ignite(at, BURN_T, minf(wide, 3.2)); Sfx.play("fire_ignite", {"pos": at, "volume": 1.4})
	_fires.append({"at": at, "t": 0.0, "dead": l, "look": 0.0})
	for z in _fires[-1].dead: haulers.erase(z.id)

func _burning(f: Dictionary, dt: float) -> bool:
	f.t += dt; f.look -= dt
	if f.look <= 0.0:
		f.look = 0.25
		for z in f.dead:
			if z.gone: continue
			z.charred = clampf((float(f.t) - 3.0) / (BURN_T * 0.7), 0.001, 1.0); game.zombies.look_dead(z)
	if f.t < BURN_T: return true
	var n := 0
	for z in f.dead:
		if z.gone: continue
		var m := _mid(z); _drop_corpse(z); n += 1
		stains.floor_put(Stains.ASH, m, Vector2(1.9, 1.9), Vector3.ZERO, Stains.CINDER, 0.0, 1.0)
	if n > 0 and game.player.pos.distance_to(f.at) < 25.0: game.player.stats.feel("Burnt the dead", -3.0); _town_t = 0.0
	return false

# ------------------------------------------------------------------ flies
func _buzzing(dt: float) -> void:
	if _flies == null:
		var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; var q := QuadMesh.new(); q.size = Vector2(0.011, 0.007); mm.mesh = q; mm.instance_count = 60; mm.visible_instance_count = 0
		var m := StandardMaterial3D.new(); m.albedo_color = Color(0.012, 0.012, 0.014); m.roughness = 0.5; m.billboard_mode = BaseMaterial3D.BILLBOARD_ENABLED; m.billboard_keep_scale = true; q.material = m
		_flies = MultiMeshInstance3D.new(); _flies.multimesh = mm; _flies.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; _flies.custom_aabb = AABB(Vector3(-420, -60, -420), Vector3(840, 240, 840)); add_child(_flies)
		_buzz = AudioStreamPlayer3D.new(); _buzz.bus = "SFX"; _buzz.unit_size = 1.6; _buzz.max_distance = 14.0
		if ResourceLoader.exists("res://assets/sfx/loop_flies.wav"):
			var s = load("res://assets/sfx/loop_flies.wav")
			if s is AudioStreamWAV: s = s.duplicate(); s.loop_mode = AudioStreamWAV.LOOP_FORWARD; s.loop_end = int(s.get_length() * s.mix_rate); _buzz.stream = s
		add_child(_buzz)
	_fly_t -= dt
	if _fly_t <= 0.0:
		_fly_t = 0.7; _fly_on.clear(); var p: Vector3 = game.player.pos; var near: Array = []
		if game.zombies != null and game.sky.daylight > 0.12 and game.ambient_temp() > 5.0 and float(game.modules.weather.rain if game.modules.has("weather") else 0.0) < 0.3:
			for z in game.zombies.list:
				if String(z.state) != "dead" or z.charred > 0.0 or z.corpse_age < 50.0: continue
				var d2: float = z.pos.distance_squared_to(p)
				if d2 < 200.0: near.append([d2, z])
		near.sort_custom(func(a, b) -> bool: return a[0] < b[0])
		for i in mini(3, near.size()): _fly_on.append(near[i][1])
		if _buzz.stream != null:
			if _fly_on.is_empty(): _buzz.stop()
			else:
				_buzz.global_position = _mid(_fly_on[0]) + Vector3(0, 0.4, 0); _buzz.volume_db = linear_to_db(maxf(0.001, float(Settings.v("sfx_vol")) * 0.5 * clampf(_fly_on[0].corpse_age / 400.0, 0.25, 1.0)))
				if not _buzz.playing: _buzz.play(randf() * 3.0)
	var mm2 := _flies.multimesh; var n := 0
	for z in _fly_on:
		if z.gone: continue
		var c := _mid(z); var many := int(clampf(z.corpse_age / 40.0, 5.0, 20.0)); var a := _along(z)
		for i in many:
			# each on its own crooked round, with stops on the body
			var s := float(z.id * 31 + i * 17); var t := _t * (0.8 + fmod(s * 0.37, 0.7)) + s; var rest := smoothstep(0.55, 0.8, sin(t * 0.31 + s * 2.0))
			var o := a * sin(t * 1.13 + s) * 0.75 + Vector3(sin(t * 2.3 + s * 1.7) * 0.42, 0.42 + 0.3 * sin(t * 1.9 + s * 0.7), cos(t * 2.7 + s * 2.3) * 0.42) + Vector3(sin(t * 11.0 + s), cos(t * 13.0 + s * 3.0), sin(t * 9.0 + s * 5.0)) * 0.05
			var on := a * (fmod(s * 0.713, 1.3) - 0.65) + Vector3(sin(s) * 0.12, 0.19, cos(s) * 0.12)
			mm2.set_instance_transform(n, Transform3D(Basis.IDENTITY, c + o.lerp(on, rest))); n += 1
	mm2.visible_instance_count = n

# ------------------------------------------------------------------ the town and its dead
func _in_town() -> Array:
	var town = U.mod(game, "sys_town"); var out: Array = []
	if town == null or town.build.hub() == null: return out
	for z in game.zombies.list:
		if String(z.state) == "dead" and not z.gone and z.charred <= 0.0 and town.near_town(z.pos.x, z.pos.z, 34.0): out.append(z)
	return out

func _town_smell() -> void:
	var town = U.mod(game, "sys_town")
	if town == null or game.zombies == null: return
	var dead := _in_town(); var bad := 0.0
	for z in dead: bad += 0.4 + 0.6 * clampf(z.corpse_age / 1440.0, 0.0, 1.0)
	if bad > 0.6:
		var say := "There is a body lying in the street" if dead.size() == 1 else "The dead are lying in the streets"
		for r in town.people.list:
			if r.recruited and not r.dead: People.think(r.p, game.game_min, "corpses", say, -minf(16.0, 2.0 + bad * 2.0), 2.0)
	# the heap is lit once nobody is on the way to it any more
	if pit != Vector3.INF and haulers.is_empty() and game.game_min - _pit_t > 25.0 and not heap(pit).is_empty() and _fires.is_empty() and _townsfolk(town) > 0 and pit.distance_to(game.player.pos) > 5.0 and town.people.list.all(func(r) -> bool: return r.pos.distance_to(pit) > 5.0): burn_at(pit)

func _townsfolk(town) -> int:
	var n := 0
	for r in town.people.list:
		if r.recruited and not r.dead: n += 1
	return n

## a level, open place a little way out where the smoke bothers nobody
func _find_pit() -> void:
	var town = U.mod(game, "sys_town"); var h = town.build.hub(); var sl = U.mod(game, "sys_loot")
	if sl == null: return
	for rad in [21.0, 26.0, 32.0, 17.0]:
		for k in 16:
			var a := k * 2.4; var x: float = float(h.cx) + cos(a) * rad; var z: float = float(h.cz) + sin(a) * rad
			if not sl.clearing(x, z, 4.0) or WorldData.nav_at(x, z) != 0 or game._on_road(Vector3(x, 0, z)): continue
			var near := false
			for o in WorldData.query(x - 5.0, z - 5.0, x + 5.0, z + 5.0):
				if o is WorldData.Box: near = true; break
			if near: continue
			pit = Vector3(x, WorldData.height_at(x, z), z); return

func by_id(id: int):
	for z in game.zombies.list:
		if z.id == id: return z if String(z.state) == "dead" and not z.gone else null
	return null

func chore(r) -> Dictionary:
	var now: float = game.game_min; var h: float = game.hours(); var town = U.mod(game, "sys_town"); var goals = town.goals
	if r.task.get("kind") != "body":
		if r.job != "idle" or h < 7.0 or h > 20.0 or town.attack_t > 0.0 or haulers.size() >= 2 or r.task.get("kind") == "haul": return {}
		var best = null; var bd := INF
		for z in _in_town():
			if z == drag or haulers.has(z.id) or goals.bad("dead%d" % z.id) or not WorldData.floor_at(z.pos.x, z.pos.z).is_empty(): continue
			if pit != Vector3.INF and Vector2(_mid(z).x - pit.x, _mid(z).z - pit.z).length() < HEAP: continue
			var d: float = z.pos.distance_squared_to(r.pos)
			if d < bd: bd = d; best = z
		if best == null: return {}
		if pit == Vector3.INF: _find_pit()
		if pit == Vector3.INF: return {}
		r.task = {"kind": "body", "id": best.id, "phase": 0, "t": 0.0}; haulers[best.id] = r
	var z = by_id(int(r.task.id))
	if z == null or haulers.get(int(r.task.id)) != r or z == drag:
		haulers.erase(int(r.task.id)); r.task = {}; return {}
	if int(r.task.phase) == 0:
		var at: Vector3 = z.pos - _along(z) * 0.55
		if Vector2(r.pos.x - at.x, r.pos.z - at.z).length() < 1.2 and r.stage == "":
			if float(r.task.t) == 0.0: r.task.t = now + 3.0
			elif now > float(r.task.t): r.task.phase = 1
		return {"pos": at, "want": 1.7, "arrive": 0.7, "look_at": z.pos, "clip": &"tend", "doing": "Getting hold of one of the dead", "key": "dead%d" % z.id}
	if Vector2(r.pos.x - pit.x, r.pos.z - pit.z).length() < 1.5:
		haulers.erase(z.id); lift(z, false); r.task = {}; _pit_t = now; People.think(r.p, now, "hauled", "Dragged the dead out of the streets", -2.0, 5.0)
		return {}
	return {"pos": pit, "want": 0.95, "arrive": 1.2, "doing": "Dragging the dead to the pit", "key": "deadpit"}

func _process(dt: float) -> void:
	if game == null or haulers.is_empty() or game.state != "play" or game.paused: return
	for id in haulers.keys():
		var r = haulers[id]; var z = by_id(int(id))
		if z == null or r.dead or r.task.get("kind") != "body" or int(r.task.id) != int(id):
			haulers.erase(id)
			if z != null and String(z.anim).begins_with("drag_") and z != drag: lift(z, false)
			continue
		if int(r.task.phase) == 1 and r.pos.distance_to(z.pos) < 3.5: lift(z) if z.anim != &"drag_back" and z.anim != &"drag_front" else trail(z, r.pos, 0.34)

# ------------------------------------------------------------------ blood in one's own rooms
func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	# with a rag about one, what is on the floor or wall in front can be scrubbed off
	if drag != null or game.action != null or wall_t > reach + 0.6: return {}
	var p = game.player
	if p.inv.count("rag") == 0 and p.inv.count("cloth") == 0: return {}
	var at := eye + fwd * wall_t; var l := stains.near(at, 0.5)
	if fwd.y < -0.25 and l.is_empty():
		var k: float = (eye.y - p.pos.y) / -fwd.y
		if k > reach: return {}
		at = eye + fwd * k; l = stains.near(at, 0.5)
	if l.is_empty() or WorldData.floor_at(at.x, at.z).is_empty(): return {}
	var water := ""
	for id in ["dirty_water", "water_bottle"]:
		if p.inv.count(id) > 0: water = id; break
	return {"t": minf(reach, eye.distance_to(at)) + 0.35, "key": "stain", "title": "Blood", "note": "", "prompt": "[%s]  Scrub it off" % Settings.key_name("interact"), "actions": [{"label": "Scrub it off", "sub": "With a rag and some water", "off": "" if water != "" else "You need water for that", "act": func() -> void:
		game.start_action("Scrubbing…", 4.0, func() -> void:
			if p.inv.remove(water, 1):
				game.give_or_drop("empty_bottle", 1)
				stains.scrub(at, 1.0); p.stats.feel("A clean floor", -1.5); Sfx.play("splash", {"volume": 0.3}); game.hud.refresh(), true)}], "act": func() -> void: pass}
