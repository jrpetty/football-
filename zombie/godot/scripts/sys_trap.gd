extends Node3D
## Traps: snares on rabbit runs, box traps that catch alive, fish traps in the shallows. They work while nobody is about.
## What decides is what would decide: whether rabbits live here, dawn and dusk, bait, and how much the place smells of
## you. The caught one is taken out of the wild; a snared rabbit screams, and that carries.
##   list                       {id, kind, pos, yaw, set, bait, scent, got, n, at, node, animal, body, food}
##   placing                    the trap in hand on its way to the ground, or null
##   chore(r)                   a townsperson's round of the traps (town_goals)

const U := preload("res://scripts/sys_util.gd")
const People := preload("res://scripts/people.gd")
const NAME := {"snare": "Snare", "box": "Box trap", "fish": "Fish trap"}
const ITEM := {"snare": "snare", "box": "box_trap", "fish": "fish_trap"}
const GREENS := {"carrot": 1.7, "cabbage": 1.6, "apple": 1.6, "corn": 1.3, "berries": 1.4, "wheat": 1.1, "bread": 1.1, "crackers": 1.0, "cereal": 1.0, "oats": 1.2, "potato": 0.9}
const FISH_BAIT := {"raw_meat": 1.7, "rotten_food": 1.6, "bread": 1.3, "berries": 1.0, "corn": 1.3, "dog_food": 1.6, "cheese": 1.4, "crackers": 1.0, "canned_tuna": 1.5}
const ROUND := 20.0                     # game minutes between two throws of the dice
const SPOIL := 30.0 * 60.0
const WARY := 24.0                      # nothing comes while you stand this near

var game
var list: Array = []
var placing = null                      # {kind, uid, yaw, node, ok, why, at}
var rng := RandomNumberGenerator.new()
var _id := 1
var _t := 0.0
var _zt := 0.0
var _aim = null
var _red: StandardMaterial3D
var _was_ok := true

func _ready() -> void:
	rng.randomize()
	_red = StandardMaterial3D.new(); _red.albedo_color = Color(0.9, 0.16, 0.1, 0.38); _red.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; _red.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED

func _animals(): return game.modules.get("sys_animals")

# ------------------------------------------------------------------ saving
func mod_started(new_game: bool) -> void:
	_stop()
	if new_game: _wipe()
func _wipe() -> void:
	for t in list: _bare(t)
	list.clear()
func mod_save() -> Variant:
	return list.map(func(t) -> Array: return [t.id, t.kind, snappedf(t.pos.x, 0.01), snappedf(t.pos.y, 0.01), snappedf(t.pos.z, 0.01), snappedf(t.yaw, 0.01), 1 if t.set else 0, t.bait, snappedf(t.scent, 0.01), t.got, t.n, snappedf(t.at, 0.1)])
func mod_load(d) -> void:
	_wipe()
	if not d is Array: return
	for q in d:
		if not q is Array or q.size() < 12 or not NAME.has(String(q[1])): continue
		var t := _put(String(q[1]), Vector3(q[2], q[3], q[4]), float(q[5]), int(q[0]))
		t.set = int(q[6]) == 1; t.bait = String(q[7]); t.scent = float(q[8]); t.n = int(q[10]); t.at = float(q[11])
		_hold(t, String(q[9]))

# ------------------------------------------------------------------ setting one down
func mod_use(s: Dictionary, d: Dictionary) -> bool:
	if not d.has("trap"): return false
	_stop()
	if game.hud.is_open(): game.hud.close_window()
	var kind := String(d.trap); placing = {"kind": kind, "uid": int(s.uid), "yaw": 0.0, "node": _model(kind), "ok": false, "why": "", "at": Vector3.ZERO}
	add_child(placing.node); _was_ok = true
	return true

func _stop() -> void:
	if placing != null: placing.node.queue_free(); placing = null

func mod_blocks_attack() -> bool: return placing != null
func mod_input(ev: InputEvent) -> bool:
	if placing == null or game.hud.is_open(): return false
	if ev is InputEventMouseButton and ev.pressed:
		match ev.button_index:
			MOUSE_BUTTON_WHEEL_UP: placing.yaw += PI / 12.0
			MOUSE_BUTTON_WHEEL_DOWN: placing.yaw -= PI / 12.0
			MOUSE_BUTTON_LEFT: place()
			MOUSE_BUTTON_RIGHT: _stop()
			_: return false
		return true
	if Settings.is_action(ev, "interact") and ev.is_pressed() and not ev.is_echo(): place(); return true
	return false

## "" where this kind can work
func fits(kind: String, at: Vector3) -> String:
	var w := WorldData.water_depth(at.x, at.z)
	if kind == "fish":
		if w < 0.28: return "It wants water, knee deep"
		if w > 1.35: return "Too deep to reach"
	else:
		if w > 0.02: return "Not in the water"
		if not WorldData.floor_at(at.x, at.z).is_empty(): return "Nothing runs through here but you"
		if game._on_road(at): return "Rabbits do not use the road"
		if WorldData.slope_at(at.x, at.z) > 0.55: return "Too steep"
	for t in list:
		if t.pos.distance_squared_to(at) < (9.0 if t.kind == kind else 1.0): return "Too close to the other one"
	for o in WorldData.query(at.x - 0.4, at.z - 0.4, at.x + 0.4, at.z + 0.4):
		if o is WorldData.Box:
			if o.solid and o.max.y > at.y + 0.1 and o.min.y < at.y + 0.6: return "Something is in the way"
		elif Vector2(o.x - at.x, o.z - at.z).length() < o.r + 0.12: return "Something is in the way"
	return ""

func place() -> void:
	if placing == null or game.action != null: return
	if not placing.ok: game.hud.notify(placing.why, "bad"); Sfx.play("ui_error"); return
	var pl = placing; var uid := int(pl.uid); var kind := String(pl.kind)
	game.start_action({"snare": "Setting the snare…", "box": "Setting the trap…", "fish": "Laying the trap…"}[kind], {"snare": 4.0, "box": 3.5, "fish": 3.0}[kind], func() -> void:
		if game.player.inv.remove_uid(uid, 1) == null: _stop(); return
		var t := _put(kind, pl.at, pl.node.rotation.y); t.set = true; t.scent = _you_smell(); t.at = game.game_min
		_stop(); Sfx.play("splash" if kind == "fish" else "build_place", {"pos": t.pos, "volume": 0.4}); game.player.gain_xp("foraging", 4.0, game.game_min); game.hud.refresh()
		if kind != "snare": game.hud.notify("Set. Something to eat inside would help.", ""), true)

func _you_smell() -> float:
	var st = game.player.stats
	var dirt: float = game.modules.sys_body.st_grime() if game.modules.has("sys_body") else 0.3
	return clampf(0.7 + 0.35 * dirt - 0.35 * float(st.guts), 0.4, 1.0)

func _put(kind: String, at: Vector3, yaw: float, id := 0) -> Dictionary:
	var t := {"id": id if id > 0 else _id, "kind": kind, "pos": at, "yaw": yaw, "set": false, "bait": "", "scent": 0.0, "got": "", "n": 0, "at": 0.0, "node": _model(kind), "animal": null, "body": null, "food": null, "door": null}
	_id = maxi(_id, int(t.id) + 1); list.append(t); add_child(t.node); t.node.global_transform = _stand(kind, at, yaw)
	t.door = t.node.find_child("door", true, false)
	return t

func _stand(kind: String, at: Vector3, yaw: float) -> Transform3D:
	var up: Vector3 = Vector3.UP if kind == "fish" else WorldData.normal_at(at.x, at.z); var f := Basis(Vector3.UP, yaw) * Vector3.BACK
	var x := up.cross(f).normalized(); return Transform3D(Basis(x, up, x.cross(up)), at)

func _bare(t: Dictionary) -> void:
	_let(t); t.node.queue_free()

## drop what it holds without a word (the animal goes back to being nobody's)
func _let(t: Dictionary) -> void:
	if t.body != null and _animals() != null: _animals().bodies.remove(t.body)
	if t.food != null: t.food.queue_free()
	t.body = null; t.food = null; t.animal = null; t.got = ""

# ------------------------------------------------------------------ what is in it
func _hold(t: Dictionary, got: String) -> void:
	_let(t); t.got = got; var an = _animals()
	match got:
		"rabbit":                                          # dead in the noose; from here on it is an animal like any other
			if an != null: t.animal = an.lay("rabbit", t.pos + Basis(Vector3.UP, t.yaw) * Vector3(0, 0, 0.22), t.yaw + 0.5)
		"live":
			if an != null:
				t.body = an.bodies.add("rabbit", {"scale": 0.95, "bright": 1.0, "warm": 0.1}); an.bodies.play(t.body, "idle", 0.0)
				an.bodies.place(t.body, t.pos + Vector3(0, 0.03, 0), t.yaw + PI)
		"fish":
			t.food = Node3D.new(); t.node.add_child(t.food); var sc: PackedScene = load("res://assets/models/items/raw_fish.glb") if ResourceLoader.exists("res://assets/models/items/raw_fish.glb") else null
			for i in (mini(t.n, 4) if sc != null else 0):
				var m: Node3D = sc.instantiate(); Mats.apply(m); t.food.add_child(m); m.position = Vector3(-0.06 + 0.05 * i, 0.05 + 0.045 * (i % 2), -0.1 + 0.07 * i); m.rotation = Vector3(0, 1.4 + 0.5 * i, 0.2)
	_door(t)

func _door(t: Dictionary) -> void:
	if t.door != null: t.door.rotation.x = -1.35 if t.set and t.got == "" else 0.0

# ------------------------------------------------------------------ odds
## how likely it is that something gets caught in the next hour
func odds(t: Dictionary) -> float:
	if not t.set: return 0.0
	var h: float = game.hours(); var dusk := (h >= 4.5 and h < 8.0) or (h >= 17.5 and h < 21.5); var w = game.modules.get("weather"); var bad: bool = w != null and w.kind in ["storm", "blizzard"]
	if t.kind == "fish":
		if t.n >= 4: return 0.0
		var k: float = 0.07 * float(FISH_BAIT.get(t.bait, 0.4 if t.bait == "" else 0.8)) * (1.6 if dusk else 1.0) * (1.25 if WorldData.water_depth(t.pos.x, t.pos.z) > 0.55 else 1.0)
		return clampf(k * (0.7 if game.season() == 3 else 1.0) * (1.3 if w != null and w.rain > 0.1 else 1.0), 0.0, 0.5)
	if t.got != "": return 0.0
	var near := rabbits(t.pos); var k := 0.009 + 0.0135 * minf(near, 5.0)
	k *= 2.1 if dusk else (1.0 if h < 4.5 or h >= 21.5 else 0.45)
	k *= 1.0 - 0.82 * float(t.scent)
	if t.kind == "box": k *= float(GREENS.get(t.bait, 0.7)) * (1.4 if game.season() == 3 else 1.0) if t.bait != "" else 0.12
	else: k *= 1.25 if _cover(t.pos) else 0.8
	return clampf(k * (0.4 if bad else 1.0), 0.0, 0.6)

func rabbits(at: Vector3) -> int:
	var an = _animals(); var n := 0
	if an != null:
		for a in an.list: if a.kind == "rabbit" and not a.dead and Vector2(a.pos.x - at.x, a.pos.z - at.z).length() < 75.0: n += 1
	return n

func _cover(at: Vector3) -> bool:
	var n := 0
	for o in WorldData.query(at.x - 7.0, at.z - 7.0, at.x + 7.0, at.z + 7.0): if not (o is WorldData.Box): n += 1
	return n >= 2

func mod_process(dt: float, dt_min: float, _ui: bool) -> void:
	var p = game.player
	if placing != null: _ghost()
	_t -= dt; _zt -= dt
	var an = _animals(); var tick := _zt <= 0.0
	if tick: _zt = 0.3
	for t in list:
		var d2: float = p.pos.distance_squared_to(t.pos)
		if t.animal != null:                                # it lies in the noose until somebody takes it, or it is no use any more
			if not (t.animal in an.list): t.animal = null; t.got = ""
			elif t.animal.butchered: t.animal = null; t.got = ""
			else: t.animal.dead_t = clampf(t.animal.dead_t, 1.5, 60.0)
		if t.body != null and d2 < 3600.0: an.bodies.step(t.body, dt, 0.0); an.bodies.place(t.body, t.pos + Vector3(0, 0.03, 0), t.yaw + PI)
		var wet: float = game.modules.weather.rain if game.modules.has("weather") else 0.0
		t.scent = maxf(0.0, float(t.scent) - dt_min / (60.0 * 14.0) * (1.0 + 5.0 * wet))
		if d2 < 9.0: t.scent = minf(1.0, float(t.scent) + dt_min / 90.0 * _you_smell())
		if t.got == "rabbit" and game.game_min - float(t.at) > SPOIL and d2 > 900.0:
			if t.animal != null: an.remove(t.animal)
			t.animal = null; t.got = ""                      # a fox was here
		if t.set and t.kind == "snare" and t.got == "" and tick and d2 < 8100.0: _trip(t)
		if game.game_min - float(t.get("rolled", -1.0)) >= ROUND: _roll(t, d2)

func _roll(t: Dictionary, d2: float) -> void:
	var last := float(t.get("rolled", -1.0)); t["rolled"] = game.game_min
	if last < 0.0 or not t.set or (t.kind != "fish" and d2 < WARY * WARY): return
	var hours := clampf((game.game_min - last) / 60.0, 0.0, 2.0); var k := 1.0 - pow(1.0 - odds(t), hours)
	if rng.randf() < k: spring(t)
	elif t.bait != "" and rng.randf() < 0.012 * hours: t.bait = ""        # mice

## it goes off
func spring(t: Dictionary) -> void:
	var an = _animals(); t.at = game.game_min; var d: float = game.player.pos.distance_to(t.pos)
	if t.kind == "fish":
		t.n = int(t.n) + 1
		if rng.randf() < 0.45: t.bait = ""
		_hold(t, "fish"); return
	# the nearest wild one is the one that is caught, unless you would see it vanish
	if an != null:
		var best = null; var bd := 75.0 * 75.0
		for a in an.list:
			if a.kind != "rabbit" or a.dead: continue
			var q: float = a.pos.distance_squared_to(t.pos)
			if q < bd and a.pos.distance_to(game.player.pos) > 45.0: bd = q; best = a
		if best != null: an.remove(best)
	t.set = false; t.bait = ""
	if t.kind == "snare":
		_hold(t, "rabbit"); Sfx.play("rabbit_squeal", {"pos": t.pos + Vector3(0, 0.2, 0)}); game.make_noise(t.pos, 26.0)
		if d < 85.0: game.hud.notify("Something small screams, not far off.", "")
	else:
		_hold(t, "live"); Sfx.play("trap_snap", {"pos": t.pos}); game.make_noise(t.pos, 9.0)
		if d < 40.0: game.hud.notify("A wooden clap, somewhere near.", "")

## the dead do not look where they put their feet
func _trip(t: Dictionary) -> void:
	for z in game.zombies.list:
		if z.speed < 0.3 or z.crawler or z.state in [&"dead", &"down", &"rise"] or z.pos.distance_squared_to(t.pos) > 0.16: continue
		t.set = false; Sfx.play("trap_snap", {"pos": t.pos, "pitch": 1.4, "volume": 0.6})
		if rng.randf() < 0.75: game.zombies._knock_down(z, -1, &"chase")
		if rng.randf() < 0.4: _gone(t)
		return

func _gone(t: Dictionary) -> void:
	_bare(t); list.erase(t)

# ------------------------------------------------------------------ the thing in your hand, over the ground
func _ghost() -> void:
	if not game.player.inv.stacks.any(func(s) -> bool: return int(s.uid) == int(placing.uid)): _stop(); return
	var eye: Vector3 = game.player.eye(); var f: Vector3 = -game.cam.global_basis.z; var reach := 2.7
	var t := WorldData.ray_ground(eye, f, reach + 1.2); var at: Vector3 = eye + f * (t if t >= 0.0 and t < reach + 1.2 else reach)
	var flat := Vector2(at.x - eye.x, at.z - eye.z)
	if flat.length() > reach: flat = flat.normalized() * reach
	elif flat.length() < 0.7: flat = Vector2(f.x, f.z).normalized() * 0.7
	at = Vector3(eye.x + flat.x, 0, eye.z + flat.y); at.y = WorldData.height_at(at.x, at.z)
	placing.at = at; placing.why = fits(placing.kind, at); placing.ok = placing.why == ""
	placing.node.global_transform = _stand(placing.kind, at, game.player.yaw + float(placing.yaw))
	if placing.ok != _was_ok:
		_was_ok = placing.ok
		for m in placing.node.find_children("*", "MeshInstance3D", true, false): m.material_overlay = null if placing.ok else _red

# ------------------------------------------------------------------ looking after it
func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	if placing != null:
		var runs := ""
		if placing.kind != "fish": var n := rabbits(placing.at); runs = "  ·  droppings everywhere" if n >= 3 else ("  ·  a few tracks" if n >= 1 else "  ·  no sign of rabbits here")
		return {"t": 0.0, "key": "trapghost", "title": NAME[placing.kind], "note": placing.why if not placing.ok else "Wheel turns it  ·  right button puts it away" + runs, "prompt": "[%s]  Set it here" % Settings.key_name("interact"), "act": place}
	var best = null; var bt := minf(reach + 0.5, wall_t + 0.6)
	for t in list:
		if t.pos.distance_squared_to(eye) > 16.0: continue
		var half := Vector3(0.22, 0.24, 0.22) if t.kind == "snare" else Vector3(0.34, 0.24, 0.4)
		var a := U.ray_box(eye, fwd, t.pos + Vector3(-half.x, -0.05, -half.z), t.pos + Vector3(half.x, half.y * 2.0, half.z), bt)
		if a < bt: bt = a; best = t
	_aim = best
	if best == null: return {}
	var acts := acts_of(best)
	return {"t": bt, "key": "trap%d" % best.id, "title": NAME[best.kind], "note": state_of(best), "actions": acts, "prompt": "[%s]  %s" % [Settings.key_name("interact"), acts[0].label], "act": acts[0].act}

func state_of(t: Dictionary) -> String:
	if t.kind == "fish": return ("%d fish in it" % t.n if t.n > 1 else "A fish in it") if t.n > 0 else ("Baited" if t.bait != "" else "Empty, no bait")
	match t.got:
		"rabbit": return "A rabbit, dead" if game.game_min - float(t.at) < 14.0 * 60.0 else "A rabbit, some time dead"
		"live": return "Something is breathing in there"
	if not t.set: return "Sprung, and nothing in it"
	var s := "Set" if t.kind == "snare" else ("Set and baited with %s" % String(Items.def(t.bait).name).to_lower() if t.bait != "" else "Set, but nothing to draw anything in")
	return s + ("  ·  reeks of people" if t.scent > 0.6 else ("  ·  smells of you" if t.scent > 0.25 else "  ·  the smell of you has gone"))

func bait_in_pack(kind: String) -> String:
	var tab: Dictionary = FISH_BAIT if kind == "fish" else GREENS; var best := ""
	for s in game.player.inv.stacks: if tab.has(String(s.id)) and (best == "" or tab[s.id] > tab[best]): best = String(s.id)
	return best

func acts_of(t: Dictionary) -> Array:
	var out: Array = []; var inv: Inventory = game.player.inv
	match t.got:
		"rabbit":
			out.append({"label": "Take the rabbit out", "sub": "It can be butchered where it lies", "act": func() -> void:
				game.start_action("Taking it out of the noose…", 1.6, func() -> void:
					if t.animal != null: t.animal.dead_t = 2.0
					t.animal = null; t.got = ""; t.scent = minf(1.0, t.scent + 0.3); Sfx.play("trap_rattle", {"pos": t.pos, "volume": 0.4}); game.player.gain_xp("foraging", 8.0, game.game_min), true)})
		"live":
			out.append({"label": "Kill it quickly", "act": func() -> void: _live(t, true)})
			out.append({"label": "Let it go", "sub": "It has done nothing to you", "act": func() -> void: _live(t, false)})
	if t.kind == "fish" and t.n > 0:
		out.append({"label": "Empty it", "act": func() -> void:
			game.start_action("Pulling up the trap…", 2.2, func() -> void:
				if t.n < 1: return
				var n := int(t.n); t.n = 0; _hold(t, ""); game.give_or_drop("raw_fish", n); game.player.gain_xp("foraging", 5.0 * n, game.game_min); Sfx.play("splash", {"pos": t.pos, "volume": 0.6}), true)})
	if t.got == "" and not t.set:
		out.append({"label": "Set it again", "act": func() -> void:
			game.start_action("Setting the snare…" if t.kind == "snare" else "Setting the trap…", 2.5, func() -> void: t.set = true; t.scent = maxf(t.scent, _you_smell() * 0.8); t["rolled"] = game.game_min; _door(t); Sfx.play("trap_rattle", {"pos": t.pos, "volume": 0.4}), true)})
	if t.kind != "snare" and t.bait == "" and t.got in ["", "fish"]:
		var b := bait_in_pack(t.kind)
		out.append({"label": "Bait it" if b == "" else "Bait it with %s" % String(Items.def(b).name).to_lower(), "off": ("Needs meat, bread or something rotten" if t.kind == "fish" else "Needs something a rabbit would eat") if b == "" else "", "act": func() -> void:
			if inv.count(b) < 1: return
			inv.remove(b, 1); t.bait = b; t.scent = minf(1.0, t.scent + 0.15); Sfx.play("pickup"); game.hud.refresh()})
	if t.got == "":
		out.append({"label": "Take it with you", "act": func() -> void:
			if t.bait != "": game.give_or_drop(t.bait, 1)
			game.give_or_drop(ITEM[t.kind], 1); Sfx.play("trap_rattle", {"pos": t.pos, "volume": 0.4}); _gone(t); game.hud.refresh()})
	return out

func _live(t: Dictionary, kill: bool) -> void:
	game.start_action("Reaching in…", 1.8, func() -> void:
		if t.got != "live": return
		var an = _animals(); var out: Vector3 = t.pos + Basis(Vector3.UP, t.yaw) * Vector3(0, 0, 0.75); _let(t); t.scent = minf(1.0, t.scent + 0.3); var st: Stats = game.player.stats
		if kill:
			if an != null: an.lay("rabbit", out, t.yaw + 1.2)
			Sfx.play("rabbit_squeal", {"pos": t.pos, "volume": 0.5}); st.feel("Killed something with your hands", 3.0); game.player.gain_xp("foraging", 8.0, game.game_min); game.make_noise(t.pos, 8.0)
		else:
			if an != null:
				var a = null
				for i in 14:                                       # beside the trap, or the nearest clear ground: it never just vanishes
					var w := Vector3.ZERO if i == 0 else Basis(Vector3.UP, i * 2.4) * Vector3(0, 0, 2.0 + i * 0.8)
					a = an.spawn("rabbit", out.x + w.x, out.z + w.z)
					if a != null: break
				if a != null: an._bolt(a, game.player.pos)
			st.feel("Let something live", -8.0); game.player.gain_xp("foraging", 4.0, game.game_min); Sfx.play("trap_rattle", {"pos": t.pos}), true)

# ------------------------------------------------------------------ the town goes round them
func chore(r) -> Dictionary:
	var now: float = game.game_min; var town = game.modules.sys_town; var goals = town.goals; var h: float = game.hours()
	if r.task.get("kind") != "traps":
		if r.job != "idle" or h < 6.5 or h > 19.0 or town.attack_t > 0.0 or r.task.get("kind") == "haul": return {}
		var best = null; var bd := 150.0 * 150.0
		for t in list:
			if goals.bad("trap%d" % t.id) or t.get("by") != null and t.by != r or not town.near_town(t.pos.x, t.pos.z, 90.0): continue
			if t.got == "" and t.set or t.kind == "fish" and t.n < 1: continue
			var d: float = t.pos.distance_squared_to(r.pos)
			if d < bd: bd = d; best = t
		if best == null: return {}
		best["by"] = r; r.task = {"kind": "traps", "id": best.id, "t": 0.0}
	var t = null
	for q in list: if q.id == r.task.id: t = q
	if t == null or (t.got == "" and t.set) or (t.kind == "fish" and t.n < 1): r.task = {}; return {}
	var at: Vector3 = t.pos
	if t.kind == "fish":                                    # from the bank
		var c := Vector2(WorldData.lake.x, WorldData.lake.z); var o := (Vector2(t.pos.x, t.pos.z) - c).normalized()
		for i in 14:
			var q := Vector2(t.pos.x, t.pos.z) + o * i * 0.5
			if WorldData.water_depth(q.x, q.y) < 0.12: at = Vector3(q.x, WorldData.height_at(q.x, q.y), q.y); break
	if Vector2(r.pos.x - at.x, r.pos.z - at.z).length() < 1.5:
		if float(r.task.t) == 0.0: r.task.t = now + 5.0
		elif now > float(r.task.t): _round(t, r, town)
	return {"pos": at, "want": 1.6, "arrive": 0.9, "look_at": t.pos, "clip": &"tend", "doing": "Going round the traps", "key": "trap%d" % t.id}

func _round(t: Dictionary, r, town) -> void:
	var got := t.got as String; t["by"] = null; r.task = {}
	if t.kind == "fish": var n := int(t.n); t.n = 0; _hold(t, ""); town.deposit("raw_fish", n)
	else:
		if t.animal != null: _animals().remove(t.animal)
		_let(t)
		if got != "": town.deposit("raw_meat", 1); if int(t.id) % 2 == 0: town.deposit("hide", 1)
		t.set = true; t.scent = 0.7; _door(t)
	if t.kind != "snare": t.bait = town.take(town.stores(), func(id: String) -> bool: return (FISH_BAIT if t.kind == "fish" else GREENS).has(id) and id != "raw_meat")
	t["rolled"] = game.game_min
	if got != "": People.think(r.p, game.game_min, "traps", "Brought in something from the traps", 4, 10); People.gain(r.p, "scavenging", 6.0)

# ------------------------------------------------------------------ what they look like (until the modelled ones are there)
func _model(kind: String) -> Node3D:
	var path := "res://assets/models/items/%s.glb" % ITEM[kind]
	if ResourceLoader.exists(path):
		var g: Node3D = (load(path) as PackedScene).instantiate(); Mats.apply(g); return g
	var n := Node3D.new(); var wood := StandardMaterial3D.new(); wood.albedo_color = Color(0.36, 0.26, 0.16); wood.roughness = 0.9; var steel := StandardMaterial3D.new(); steel.albedo_color = Color(0.55, 0.45, 0.3); steel.metallic = 0.8; steel.roughness = 0.45
	var add := func(m: Mesh, mat: Material, at: Vector3, rot := Vector3.ZERO, to: Node3D = n) -> void:
		var i := MeshInstance3D.new(); i.mesh = m; i.material_override = mat; i.position = at; i.rotation = rot; to.add_child(i)
	var box := func(s: Vector3) -> BoxMesh: var b := BoxMesh.new(); b.size = s; return b
	match kind:
		"snare":
			var c := CylinderMesh.new(); c.top_radius = 0.012; c.bottom_radius = 0.016; c.height = 0.36; add.call(c, wood, Vector3(0.14, 0.12, 0), Vector3(0, 0, 0.12))
			var o := TorusMesh.new(); o.inner_radius = 0.074; o.outer_radius = 0.0775; add.call(o, steel, Vector3(0, 0.15, 0), Vector3(PI / 2, 0, 0)); add.call(box.call(Vector3(0.09, 0.003, 0.003)), steel, Vector3(0.1, 0.22, 0))
		"box":
			for s in [-1.0, 1.0]: add.call(box.call(Vector3(0.018, 0.32, 0.7)), wood, Vector3(0.165 * s, 0.17, 0))
			add.call(box.call(Vector3(0.35, 0.018, 0.7)), wood, Vector3(0, 0.01, 0)); add.call(box.call(Vector3(0.35, 0.018, 0.36)), wood, Vector3(0, 0.335, -0.17)); add.call(box.call(Vector3(0.31, 0.32, 0.018)), wood, Vector3(0, 0.17, -0.34))
			for i in 6: add.call(box.call(Vector3(0.004, 0.004, 0.34)), steel, Vector3(-0.14 + i * 0.056, 0.335, 0.17))
			var d := Node3D.new(); d.name = "door"; d.position = Vector3(0, 0.33, 0.34); n.add_child(d); add.call(box.call(Vector3(0.31, 0.31, 0.016)), wood, Vector3(0, -0.155, 0), Vector3.ZERO, d)
		"fish":
			for i in 5: var o := TorusMesh.new(); o.inner_radius = 0.168; o.outer_radius = 0.174; add.call(o, steel, Vector3(0, 0.175, -0.38 + i * 0.19), Vector3(PI / 2, 0, 0))
			for i in 16: var a := i * TAU / 16.0; add.call(box.call(Vector3(0.003, 0.003, 0.78)), steel, Vector3(cos(a) * 0.171, 0.175 + sin(a) * 0.171, 0))
	return n
