extends Node3D
## Things that happen in the valley whether you are there or not. Every one of them is seen or heard from a long way
## off, and can be used, avoided, or walked towards:
##   the herd     thirty or forty of the dead come in at one end of a road and go out at the other
##   the alarm    a parked car that still has a battery: strike it, and it calls everything within a hundred metres.
##                Now and then one goes off by itself. Pull the battery lead and it stops
##   the camp     smoke over the trees. Somebody is there, or was
## (The supply plane is sys_loot's.) One thing at a time; hours between them.

const Audio := preload("res://scripts/veh_audio.gd")
const FIRST := 9.0                        # hours into the game before the first
const GAP := [9.0, 21.0]                  # hours from the end of one to the start of the next
const PACE := 1.05                        # the herd, metres a second
const ROUTES := [[Vector2(-372, 0), Vector2(372, 0)], [Vector2(372, 0), Vector2(-372, 0)], [Vector2(-60, -340), Vector2(-60, 340)], [Vector2(60, 340), Vector2(60, -340)]]
const ALARM_SECS := 95.0
const ALARM_R := 105.0
const CAMP := [["canned_beans", 1], ["canned_soup", 1], ["instant_coffee", 1], ["bandage", 1], ["rope", 1], ["knife", 1], ["water_bottle", 1], ["jerky", 2], ["lighter", 1], ["ammo_rifle", 5], ["antibiotics", 1], ["hiking_bag", 1], ["thermal_top", 1], ["novel", 1], ["snare", 1], ["disinfectant", 1]]

var game
var next_at := 0.0                        # game minutes
var last := ""
var herd = null                           # {route, u, len, z: Array, n, told, seen}
var alarm = null                          # {car, t, by}
var camp = null                           # {at, yaw, what, until, inv, found, who}
var _t := 0.0; var _step := 0.0; var _cry := 0.0; var _noise := 0.0
var _murmur: AudioStreamPlayer3D; var _siren: AudioStreamPlayer3D; var _lamp: OmniLight3D; var _node: Node3D; var _smoke: GPUParticles3D; var _ember: OmniLight3D
static var _wave: AudioStreamWAV = null

func _ready() -> void:
	_murmur = AudioStreamPlayer3D.new(); _murmur.bus = "SFX"; _murmur.unit_size = 24.0; _murmur.max_distance = 210.0; add_child(_murmur)
	_siren = AudioStreamPlayer3D.new(); _siren.bus = "SFX"; _siren.unit_size = 26.0; _siren.max_distance = 420.0; add_child(_siren)
	_lamp = OmniLight3D.new(); _lamp.light_color = Color(1.0, 0.55, 0.12); _lamp.omni_range = 7.0; _lamp.visible = false; add_child(_lamp)

func mod_started(new_game: bool) -> void:
	stop_alarm(); herd = null; _strike_camp()
	if new_game: next_at = game.game_min + FIRST * 60.0; last = ""

func mod_save() -> Dictionary:
	var o := {"next": next_at, "last": last}
	if camp != null: o["camp"] = {"at": [camp.at.x, camp.at.y, camp.at.z], "yaw": camp.yaw, "what": camp.what, "until": camp.until, "found": camp.found, "inv": camp.inv.to_rows()}
	return o
func mod_load(o) -> void:
	if not o is Dictionary: return
	next_at = float(o.get("next", game.game_min + 600.0)); last = String(o.get("last", ""))
	var c = o.get("camp")
	if c is Dictionary:
		var inv := Inventory.new(60.0); inv.load_rows(c.inv); camp = {"at": Vector3(c.at[0], c.at[1], c.at[2]), "yaw": float(c.yaw), "what": String(c.what), "until": float(c.until), "found": bool(c.found), "inv": inv, "who": null}; _pitch_camp()

func busy() -> bool: return herd != null or alarm != null or (camp != null and not camp.found)

# ------------------------------------------------------------------ what comes next
func mod_process(dt: float, _min: float, _ui: bool) -> void:
	_t += dt
	if game.game_min >= next_at and not busy():
		var ok := false; var kinds: Array = ["camp", "herd", "alarm"] if game.day() > 2 else ["camp", "alarm"]
		kinds.erase(last if kinds.size() > 1 else "")
		var k: String = kinds[game.rng.randi() % kinds.size()]
		match k:
			"herd": ok = start_herd()
			"alarm": ok = sound_alarm(_any_car())
			"camp": ok = make_camp()
		if ok: last = k; next_at = game.game_min + game.rng.randf_range(GAP[0], GAP[1]) * 60.0
		else: next_at = game.game_min + 45.0
	if herd != null: _drive(dt)
	if alarm != null: _wail(dt)
	if camp != null: _tend(dt)

# ------------------------------------------------------------------ the herd
func start_herd(route := -1, n := 0) -> bool:
	var zs = game.zombies; var alive := 0
	for z in zs.list: alive += 1 if z.state != &"dead" else 0
	var count: int = n if n > 0 else int(game.rng.randi_range(26, 42) * clampf(float(Settings.v("zombie_count")), 0.4, 1.6))
	if alive + count > 540: return false
	var r: Array = ROUTES[route if route >= 0 else game.rng.randi() % ROUTES.size()]
	var a: Vector2 = r[0]; var b: Vector2 = r[1]; var way := (b - a).normalized(); var side := Vector2(-way.y, way.x)
	if a.distance_to(Vector2(game.player.pos.x, game.player.pos.z)) < 110.0: return false
	herd = {"a": a, "way": way, "len": a.distance_to(b), "u": 0.0, "z": [], "n": count, "told": false, "near": 1e9, "id": 0}
	var h = zs.Horde.new(); h.id = zs._next_horde; zs._next_horde += 1; h.target = Vector3(b.x, 0, b.y); zs.hordes.append(h); herd.id = h.id
	for i in count:
		# a long, loose column: a few well ahead, the slow ones strung out behind
		var back: float = pow(game.rng.randf(), 1.2) * (14.0 + count * 0.55); var off: float = game.rng.randf_range(-1.0, 1.0) * (3.2 + back * 0.05); var q := a - way * back + side * off
		var z = zs.spawn(clampf(q.x, -388.0, 388.0), clampf(q.y, -388.0, 388.0), zs.pick_type(game.day()), h.id)
		if z != null: h.members += 1; herd.z.append([z, -back, off])
	return true

## where one of them ought to be: its own place in the column
func _place(m: Array) -> Vector3:
	var p: Vector2 = herd.a + herd.way * minf(herd.u + float(m[1]) + 9.0, herd.len) + Vector2(-herd.way.y, herd.way.x) * float(m[2]); return Vector3(p.x, 0, p.y)

func _drive(dt: float) -> void:
	herd.u += PACE * dt; _step -= dt; var p: Vector3 = game.player.pos
	if _step <= 0.0:
		_step = 0.8; var near := 1e9; var at := Vector3.ZERO; var left: Array = []
		for m in herd.z:
			var z = m[0]
			if z.state == &"dead" or not z in game.zombies.list: continue
			# too far off for the dead to think for themselves: they are walked along
			if z.frozen: var q: Vector2 = herd.a + herd.way * clampf(herd.u + float(m[1]), 0.0, herd.len) + Vector2(-herd.way.y, herd.way.x) * float(m[2]); z.pos = Vector3(q.x, WorldData.ground_y(q.x, q.y), q.y); z.yaw = atan2(herd.way.x, herd.way.y)
			var d: float = z.pos.distance_to(p)
			# through: gone over the edge of the valley, when nobody is there to see it go
			if herd.u + float(m[1]) > herd.len and d > 90.0: game.zombies.remove(z); continue
			left.append(m)
			if d < near: near = d; at = z.pos
			# whatever has not found something to chase keeps to the road
			if z.state in [&"idle", &"wander", &"investigate", &"search"]:
				var to := _place(m); z.target = to; z.state = &"investigate" if Vector2(to.x - z.pos.x, to.z - z.pos.z).length() > 2.5 else &"idle"
		herd.z = left; herd.near = near
		if at != Vector3.ZERO: _murmur.global_position = at + Vector3(0, 1.4, 0)
		if near < 125.0 and not herd.told:
			herd.told = true; game.hud.notify("A great many feet, to the %s. Something is coming along the road." % _dir(at), "bad"); game.player.stats.panic = maxf(game.player.stats.panic, 25.0)
			var town = game.modules.get("sys_town")
			if town != null and town.build.hub() != null and town.near_town(at.x, at.z, 90.0): town.note("A herd is going by on the road. Lights out, and nobody shoots.", "bad"); _hush(town, at)
		if left.size() < 3 or herd.u > herd.len + 220.0: herd = null; _murmur.stop(); return
	_cry -= dt
	if _cry <= 0.0 and herd.near < 200.0:
		_cry = game.rng.randf_range(2.4, 4.6); _murmur.stream = Sfx._stream("amb_horde", game.rng.randi() % 2); _murmur.pitch_scale = game.rng.randf_range(0.82, 1.05)
		_murmur.volume_db = linear_to_db(maxf(0.001, float(Settings.v("sfx_vol")) * 0.9)); _murmur.play()

## those of the town who are near enough pass the word, one after another
func _hush(town, at: Vector3) -> void:
	var l: Array = town.people.P.lines("herd"); var i := 0
	for r in town.people.folk():
		if i >= 4 or r.pos.distance_to(at) > 140.0: continue
		var k := i; i += 1; var who = r; get_tree().create_timer(0.6 + 2.6 * k).timeout.connect(func() -> void: if not who.dead: town.people.say(who, l[(k + int(who.id)) % l.size()], 3.5))

func _dir(at: Vector3) -> String:
	var d: Vector3 = at - game.player.pos; var names := ["north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"]
	return names[int(round(fposmod(atan2(d.x, -d.z), TAU) / (TAU / 8.0))) % 8]

# ------------------------------------------------------------------ the alarm
## one car in four was locked by somebody careful, and its battery has outlived them
func armed(c) -> bool:
	return c != null and not c.wreck() and not c.moved and not c.started and c.parts.has("battery") and c.parts.charge > 0.12 and (c.variant == "police" or (int(c.id) * 7919 + 13) % 4 == 0) and not c.get_meta("quiet", false)

func _any_car():
	var v = game.modules.get("sys_vehicles"); var best = null; var bd := 1e9
	if v == null: return null
	for c in v.cars:
		var d: float = c.pos.distance_to(game.player.pos)
		if armed(c) and d > 45.0 and absf(d - 110.0) < bd: bd = absf(d - 110.0); best = c
	return best

func sound_alarm(c, struck := false) -> bool:
	if c == null or alarm != null: return false
	alarm = {"car": c, "t": ALARM_SECS, "told": false}; _noise = 0.0
	if _wave == null: _wave = _make_siren()
	_siren.stream = _wave; _siren.global_position = c.pos + Vector3(0, 1.0, 0); _siren.volume_db = linear_to_db(maxf(0.001, float(Settings.v("sfx_vol")) * 0.8)); _siren.play()
	if struck: game.hud.notify("The alarm! Pull the battery lead, or run.", "bad"); alarm.told = true; game.player.stats.panic = maxf(game.player.stats.panic, 45.0)
	return true

func stop_alarm() -> void:
	if alarm != null and alarm.car != null:
		_blink(alarm.car, false)
		if game.modules.has("sys_vehicles"): game.modules.sys_vehicles.own(alarm.car)
	alarm = null
	if _siren != null: _siren.stop(); _lamp.visible = false

func _blink(c, on: bool) -> void:
	_lamp.visible = on
	# a parked car is drawn with the street: it becomes itself for as long as its lamps have something to say
	var v = game.modules.get("sys_vehicles")
	if v != null and on and not c.own: c.own = true; v._show(c)
	if c.model != null and is_instance_valid(c.model): c.model.set_lights(on, on)

func _wail(dt: float) -> void:
	var c = alarm.car; alarm.t -= dt; _noise -= dt
	if alarm.t <= 0.0 or not c.parts.has("battery") or c.parts.charge <= 0.02:
		c.set_meta("quiet", true); stop_alarm(); return
	c.parts.charge = maxf(0.0, c.parts.charge - dt * 0.0012); _siren.global_position = c.pos + Vector3(0, 1.0, 0); _lamp.global_position = c.pos + Vector3(0, 1.2, 0); _lamp.light_energy = 2.4
	_blink(c, fmod(_t, 0.9) < 0.45)
	if _noise <= 0.0:
		_noise = 3.0; game.zombies.noise(c.pos, ALARM_R)
		if not alarm.told and c.pos.distance_to(game.player.pos) < 260.0: alarm.told = true; game.hud.notify("A car alarm, to the %s. Every one of them in earshot will be going there." % _dir(c.pos), "")

## two notes, a rising yelp and a rest: worked out once
static func _make_siren() -> AudioStreamWAV:
	var rate: int = Audio.RATE; var n := int(rate * 1.8); var s := PackedFloat32Array(); s.resize(n); var ph := 0.0; var ph2 := 0.0
	for i in n:
		var t := float(i) / rate; var f := 0.0; var a := 0.0
		if t < 0.9: f = 780.0 if fmod(t, 0.45) < 0.225 else 610.0; a = 1.0 - 0.6 * smoothstep(0.205, 0.225, fmod(t, 0.225))
		elif t < 1.7: var u := fmod(t - 0.9, 0.2) / 0.2; f = lerpf(620.0, 1180.0, u); a = sin(PI * minf(1.0, u * 1.05)) * 0.5 + 0.5
		ph += TAU * f / rate; ph2 += TAU * f * 1.012 / rate
		s[i] = a * (sin(ph) * 0.7 + sin(ph * 3.0) * 0.26 + sin(ph * 5.0) * 0.12 + sin(ph2) * 0.35)
	return Audio._wave(s)

## a blow or a bullet that a car takes: told by what struck it
func car_struck(c) -> void:
	if armed(c) and alarm == null and game.rng.randf() < 0.75: sound_alarm(c, c.pos.distance_to(game.player.pos) < 14.0)

func mod_actions(target: Dictionary, list: Array) -> void:
	if alarm == null or not String(target.get("key", "")).begins_with("car"): return
	if alarm.car.pos.distance_to(game.player.pos) > 4.5: return
	list.push_front({"label": "Pull the battery lead", "sub": "Under the hood. It stops the alarm", "act": func() -> void: game.start_action("Pulling the lead…", 2.2, func() -> void: _quiet(), true)})

func _quiet() -> void:
	if alarm == null: return
	alarm.car.set_meta("quiet", true); stop_alarm(); Sfx.play("switch", {"volume": 0.7}); game.player.gain_xp("engineering", 8.0, game.game_min); game.hud.notify("Quiet. Too quiet: how many heard it?", "good")

# ------------------------------------------------------------------ smoke over the trees
func make_camp(at = null, what := "") -> bool:
	var lo = game.modules.get("sys_loot"); var p: Vector3 = Vector3.INF
	if at is Vector3: p = at
	elif lo != null:
		for i in 14:
			var q: Vector3 = lo._find_clearing(game.player.pos, 95.0, 190.0)
			if q == Vector3.INF or not _wild(q): continue
			p = q; break
	if p == Vector3.INF: return false
	_strike_camp(); var rng: RandomNumberGenerator = game.rng; var inv := Inventory.new(60.0)
	for i in rng.randi_range(4, 7): var g: Array = CAMP[rng.randi() % CAMP.size()]; if Items.exists(g[0]): inv.add(g[0], g[1])
	var kinds := ["hurt", "gone", "dead", "dead"]; var w: String = what if what != "" else kinds[rng.randi() % kinds.size()]
	camp = {"at": p, "yaw": rng.randf() * TAU, "what": w, "until": game.game_min + 60.0 * rng.randf_range(9.0, 15.0), "found": false, "inv": inv, "who": null}
	_pitch_camp()
	match w:
		"hurt":
			# somebody who cannot walk away from what the smoke has brought
			var town = game.modules.get("sys_town")
			if town != null and town._stranger_count() < 6:
				var r = town.people.spawn(p + _off(1.3, 0.6)); r.hp *= 0.45; r.p["hideout"] = "camp"; r.p["where"] = [p.x, p.z]; camp.who = r
			for i in 3: _dead_at(p + _off(17.0 + 5.0 * i, 1.4 * i), p)
		"dead":
			for i in rng.randi_range(2, 4): var z = _dead_at(p + _off(1.6 + 0.6 * i, 1.9 * i), p); if z != null: z.state = &"idle"
	return true

func _wild(q: Vector3) -> bool:
	var t: Dictionary = WorldData.info.town
	if q.x > float(t.x0) - 25.0 and q.x < float(t.x1) + 25.0 and q.z > float(t.z0) - 25.0 and q.z < float(t.z1) + 25.0: return false
	for r in WorldData.info.roads:
		var a := Vector2(r.ax, r.az); var b := Vector2(r.bx, r.bz)
		if Geometry2D.get_closest_point_to_segment(Vector2(q.x, q.z), a, b).distance_to(Vector2(q.x, q.z)) < 22.0: return false
	for id in game.world.buildings:
		var d: Dictionary = game.world.buildings[id].data
		if Vector2(float(d.x) - q.x, float(d.z) - q.z).length() < 32.0: return false
	return absf(WorldData.height_at(q.x + 2.0, q.z) - q.y) < 0.6 and absf(WorldData.height_at(q.x, q.z + 2.0) - q.y) < 0.6

func _off(r: float, a: float) -> Vector3: return Vector3(cos(camp.yaw + a) * r, 0, sin(camp.yaw + a) * r)
func _dead_at(q: Vector3, to: Vector3):
	var z = game.zombies.spawn(q.x, q.z, 0)
	if z != null: z.state = &"investigate"; z.target = to
	return z

func _pitch_camp() -> void:
	_node = Node3D.new(); add_child(_node); var p: Vector3 = camp.at
	for e in [["campfire", 0.0, 0.0, 0.0], ["sleeping_bag", 1.9, 2.5, 0.4], ["crate", 1.7, 4.4, 0.8]]:
		var path := "res://assets/models/props/%s.glb" % e[0]
		if not ResourceLoader.exists(path): continue
		var n: Node3D = load(path).instantiate(); Mats.apply(n); _node.add_child(n); var o := _off(e[1], e[2]); var q := p + o; q.y = WorldData.height_at(q.x, q.z)
		n.global_position = q; n.rotation.y = camp.yaw + float(e[3])
		if e[0] == "crate": n.scale = Vector3.ONE * 0.62; camp["box"] = q
	var auto = game.modules.get("sys_auto")
	# a thread at the fire, a column over the trees: it widens as it climbs and is gone by sixty metres
	_smoke = GPUParticles3D.new(); _smoke.amount = 150; _smoke.lifetime = 26.0; _smoke.preprocess = 24.0; _smoke.visibility_aabb = AABB(Vector3(-40, -4, -40), Vector3(80, 110, 80)); _smoke.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	if auto != null and auto.get("models") != null:
		var pm: ParticleProcessMaterial = auto.models.smoke_process(true).duplicate(); pm.turbulence_enabled = false; pm.emission_sphere_radius = 0.10; pm.spread = 4.0; pm.initial_velocity_min = 2.1; pm.initial_velocity_max = 2.6; pm.damping_min = 0.0; pm.damping_max = 0.03
		pm.gravity = Vector3(0.05, 0.01, 0.03); pm.scale_min = 6.5; pm.scale_max = 10.0
		var c := Curve.new(); c.add_point(Vector2(0, 0.035)); c.add_point(Vector2(0.10, 0.10)); c.add_point(Vector2(0.45, 0.46)); c.add_point(Vector2(1, 1)); var ct := CurveTexture.new(); ct.curve = c; pm.scale_curve = ct
		var g := Gradient.new(); g.offsets = PackedFloat32Array([0.0, 0.015, 0.25, 0.6, 1.0]); g.colors = PackedColorArray([Color(1, 1, 1, 0), Color(1, 1, 1, 0.34), Color(1, 1, 1, 0.42), Color(1, 1, 1, 0.26), Color(1, 1, 1, 0)])
		var gt := GradientTexture1D.new(); gt.gradient = g; pm.color_ramp = gt; _smoke.process_material = pm; _smoke.draw_pass_1 = auto.models.smoke_quad(false)
	_node.add_child(_smoke); _smoke.global_position = p + Vector3(0, 0.5, 0)
	_ember = OmniLight3D.new(); _ember.light_color = Color(1.0, 0.5, 0.2); _ember.omni_range = 9.0; _node.add_child(_ember); _ember.global_position = p + Vector3(0, 0.5, 0)

func _strike_camp() -> void:
	if _node != null and is_instance_valid(_node): _node.queue_free()
	_node = null; camp = null

func _tend(_dt: float) -> void:
	var d: float = camp.at.distance_to(game.player.pos); var burn := clampf((camp.until - game.game_min) / 60.0, 0.0, 1.0)
	_smoke.emitting = burn > 0.0; _ember.light_energy = burn * (1.5 + 0.4 * sin(_t * 11.0) * sin(_t * 7.3)); _ember.visible = burn > 0.0
	if not camp.get("told", false) and d < 230.0 and game.sky.daylight > 0.4 and burn > 0.0 and not game.player.inside: camp["told"] = true; game.hud.notify("Smoke over the trees, to the %s. Somebody has a fire going." % _dir(camp.at), "")
	if not camp.found and d < 9.0:
		camp.found = true; game.player.gain_xp("scavenging", 15.0, game.game_min)
		var say := {"hurt": "Somebody is still here. They will not be for long, if you leave them.", "dead": "You are too late for whoever lit this.", "gone": "A bag, a warm fire, nobody. They left in a hurry."}
		game.hud.notify(say[camp.what], "")
	if camp.found and d > 120.0 and burn <= 0.0: _strike_camp()

func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	if camp == null or not camp.has("box"): return {}
	var c: Vector3 = camp.box + Vector3(0, 0.3, 0); var t := (c - eye).dot(fwd)
	if t < 0.0 or t > reach + 0.3 or t > wall_t + 0.4 or (eye + fwd * t).distance_to(c) > 0.55: return {}
	return {"t": t, "key": "camp", "title": "Pack and crate", "prompt": "Go through their things", "act": func() -> void: game._open_inventory({"label": "Their things", "inv": camp.inv, "ref": {"kind": "camp"}})}
