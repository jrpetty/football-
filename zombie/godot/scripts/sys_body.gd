extends Node3D
## The body and what is on it, and how both are looked after: clothes in layers that get wet, dirty, bloody and torn;
## washing and mending them; wounds treated in steps with one's own hands; eating and drinking as much as one needs
## out of a tin or a bottle; reading, smoking, coffee; colds whose cough gives you away; the smell of the dead.
##
## The numbers live in stats.gd. This module feeds them from the world and turns them into things that happen.
## Others may call:
##   treatments(part, i) -> Array      what can be done for a wound now: {id, label, sub, off, act}
##   garment_state(stack) -> String    "wet, two holes"
##   item_acts(stack, slot) -> Array   more to do with a thing in the pack or worn: {label, act, off}
##   wash_acts(litres, draw) -> Array  what soap and water can do, for a tap or a bath
##   hit_clothes(part, spot, type) -> Dictionary   {stopped, by}: teeth or nails meet what is worn there

const U := preload("res://scripts/sys_util.gd")
const GROUPS := [["back", "outer", "vest", "torso", "base"], ["legs", "under"], ["feet", "socks"], ["head"], ["face"], ["hands"]]
const DRY := {"wool": 0.7}
## what the valley's cupboards hold besides: container kind -> [item, chance, most]
const EXTRA := {
	"wardrobe": [["tshirt", 0.3, 2], ["flannel_shirt", 0.16, 1], ["sweater", 0.12, 1], ["denim_jacket", 0.08, 1], ["hunting_jacket", 0.05, 1], ["scarf", 0.09, 1], ["rubber_boots", 0.05, 1], ["sewing_kit", 0.04, 1]],
	"dresser": [["radio", 0.05, 1], ["earphones", 0.05, 1], ["tshirt", 0.3, 2], ["wool_socks", 0.26, 2], ["long_johns", 0.13, 1], ["thermal_top", 0.12, 1], ["bandana", 0.1, 1], ["scarf", 0.07, 1], ["novel", 0.08, 1], ["playing_cards", 0.05, 1], ["cigarettes", 0.06, 1], ["sewing_kit", 0.06, 1]],
	"medicine": [["plaster", 0.5, 8], ["tweezers", 0.28, 1], ["soap", 0.4, 1], ["burn_cream", 0.18, 1], ["vitamins", 0.22, 1], ["toilet_paper", 0.2, 2]],
	"counter": [["can_opener", 0.3, 1], ["rice", 0.2, 1], ["pasta", 0.2, 2], ["oats", 0.12, 1], ["cereal", 0.16, 1], ["crackers", 0.16, 2], ["peanut_butter", 0.1, 1], ["canned_tuna", 0.2, 2], ["canned_peaches", 0.14, 2], ["canned_corn", 0.17, 2], ["sugar", 0.16, 1], ["salt", 0.24, 1], ["instant_coffee", 0.14, 1], ["bourbon", 0.06, 1], ["dog_food", 0.08, 3], ["soap", 0.1, 1]],
	"fridge": [["milk", 0.25, 1], ["cheese", 0.25, 1]],
	"desk": [["radio", 0.07, 1], ["earphones", 0.1, 1], ["magazine", 0.2, 2], ["cigarettes", 0.1, 1], ["plaster", 0.08, 3], ["novel", 0.08, 1], ["bourbon", 0.05, 1], ["playing_cards", 0.05, 1]],
	"bookshelf": [["novel", 0.55, 3], ["magazine", 0.3, 2]],
	"shop_shelf": [["rice", 0.1, 3], ["pasta", 0.12, 3], ["canned_tuna", 0.12, 4], ["canned_peaches", 0.1, 3], ["canned_corn", 0.1, 3], ["dog_food", 0.12, 5], ["crackers", 0.1, 3], ["cereal", 0.08, 2], ["soap", 0.1, 3], ["toilet_paper", 0.1, 6], ["cigarettes", 0.07, 3], ["magazine", 0.08, 3], ["instant_coffee", 0.07, 2], ["can_opener", 0.08, 2], ["sugar", 0.08, 2], ["salt", 0.08, 3]],
	"garage": [["box_trap", 0.12, 1], ["snare", 0.2, 3], ["fish_trap", 0.12, 1], ["radio", 0.08, 1], ["shovel", 0.34, 1], ["dust_mask", 0.3, 3], ["rubber_boots", 0.12, 1], ["magazine", 0.06, 1], ["car_battery", 0.1, 1], ["spark_plugs", 0.13, 1], ["fan_belt", 0.12, 1], ["car_tire", 0.14, 1], ["brake_pads", 0.08, 1], ["headlight", 0.09, 1], ["muffler", 0.05, 1], ["radiator", 0.04, 1], ["coolant", 0.14, 1], ["motor_oil", 0.2, 2], ["car_jack", 0.13, 1], ["tire_pump", 0.16, 1], ["patch_kit", 0.13, 1], ["jumper_cables", 0.12, 1]],
	"toolbox": [["dust_mask", 0.15, 2], ["tweezers", 0.06, 1], ["spark_plugs", 0.09, 1], ["fan_belt", 0.07, 1], ["patch_kit", 0.1, 1]],
	"hospital": [["plaster", 0.4, 12], ["tweezers", 0.3, 1], ["burn_cream", 0.3, 2], ["vitamins", 0.22, 1], ["dust_mask", 0.5, 4], ["soap", 0.3, 2]],
	"pharmacy": [["plaster", 0.4, 12], ["burn_cream", 0.25, 2], ["vitamins", 0.35, 2], ["dust_mask", 0.3, 3], ["soap", 0.25, 2], ["tweezers", 0.2, 1]],
	"car_trunk": [["snare", 0.05, 2], ["car_tire", 0.34, 1], ["car_jack", 0.3, 1], ["jumper_cables", 0.12, 1], ["tire_pump", 0.07, 1], ["motor_oil", 0.1, 1], ["coolant", 0.07, 1], ["cigarettes", 0.06, 1], ["denim_jacket", 0.05, 1], ["magazine", 0.05, 1]], "gun_locker": [["hunting_jacket", 0.15, 1], ["bourbon", 0.08, 1]], "corpse": [["cigarettes", 0.1, 1], ["bandana", 0.05, 1], ["plaster", 0.05, 2]],
}

var game
var rng := RandomNumberGenerator.new()
var _t := 0.0
var _smell_t := 0.0
var _barefoot := 0.0
var _jolt := 0.0
var _jolt_dir := Vector2.ZERO
var _sway := 0.0
var _last_bloody := 0.0
var _shiver := 0.0
var _smoke_t := 0.0

func mod_started(new_game: bool) -> void:
	rng.randomize(); _jolt = 0.0; _shiver = 0.0; _smoke_t = 0.0; _barefoot = 0.0
	_stock()
	var p = game.player; _last_bloody = p.bloody
	if new_game:
		var st: Stats = p.stats
		if p.traits.has("obese"): st.kg = 108.0
		elif p.traits.has("athletic"): st.kg = 80.0
		elif p.traits.has("weak"): st.kg = 68.0
		if p.traits.has("smoker"):
			p.inv.add("cigarettes", 1)
			if p.inv.count("lighter") == 0: p.inv.add("lighter", 1)

## the extra things lie in the cupboards from the start, the same ones for the same cupboard every time
func _stock() -> void:
	var r := RandomNumberGenerator.new(); var fresh := false; var by := {}; var out := {}
	for c in game.world.containers:
		if c.has("xtra") or not EXTRA.has(String(c.get("kind_id", ""))): continue
		fresh = true; if not by.has(String(c.kind_id)): by[String(c.kind_id)] = []
		by[String(c.kind_id)].append(c)
		c["xtra"] = true; r.seed = hash([int(c.id), "extra"])         # (seeds in a row give first throws in a row)
		var rows: Array = (c.get("stacks", []) as Array).duplicate()
		for e in EXTRA[String(c.kind_id)]:
			if r.randf() < float(e[1]):
				var row := {"id": e[0], "n": r.randi_range(1, int(e[2]))}
				if Items.def(e[0]).has("spoilDays"): row["age"] = r.randf_range(0.0, 2.0)
				if Items.def(e[0]).get("car", false): row["dur"] = r.randf_range(30.0, 100.0)
				rows.append(row); out[e[0]] = true
				if c.has("inv") and not c.get("searched", false):
					var keep: float = c.inv.capacity; c.inv.capacity = INF; c.inv.add(String(row.id), int(row.n), row); c.inv.capacity = keep
		c["stacks"] = rows
	# whatever the dice gave to nobody is still somewhere, once
	if not fresh: return
	for k in by:
		for e in EXTRA[k]:
			if out.has(e[0]): continue
			out[e[0]] = true; var c: Dictionary = by[k][absi(hash([e[0], k])) % by[k].size()]; var row := {"id": e[0], "n": 1}
			if Items.def(e[0]).get("car", false): row["dur"] = 60.0
			var l: Array = c.stacks; l.append(row)
			if c.has("inv") and not c.get("searched", false):
				var keep: float = c.inv.capacity; c.inv.capacity = INF; c.inv.add(e[0], 1, row); c.inv.capacity = keep

# ------------------------------------------------------------------ every frame
func mod_process(dt: float, dt_min: float, _ui_open: bool) -> void:
	var p = game.player
	_t += dt; _smell_t -= dt
	_jolt = maxf(0.0, _jolt - dt * 2.6); _smoke_t = maxf(0.0, _smoke_t - dt)
	if p.bloody > _last_bloody + 0.01: _splash(p.bloody - _last_bloody)
	_last_bloody = p.bloody
	if _t >= 0.5:
		_clothes(_t, dt_min / maxf(dt, 1e-5) * _t / 60.0); _t = 0.0
	if _smell_t <= 0.0:
		_smell_t = 1.0; _smell()

func _clothes(secs: float, dt_h: float) -> void:
	var p = game.player; var st: Stats = p.stats
	var out: bool = not game._sheltered(); var rain: float = game.modules.weather.rain_on_player() if game.modules.has("weather") else 0.0
	var fire: bool = game._near_fire(); var deep := WorldData.water_depth(p.pos.x, p.pos.z)
	var dry := dt_h * (1.8 if fire else (0.4 if not out else 0.25)) * (1.0 + clampf((game.ambient_temp() - 12.0) / 20.0, -0.5, 0.8))
	var wet_sum := 0.0; var ins := 0.0; var dirt := 0.0; var blood := 0.0; var n := 0
	for g in GROUPS:
		var pour := rain * dt_h * 2.2 if out and rain > 0.03 else 0.0
		var sunk: bool = deep > 0.4 and (g[0] == "feet" or (g[0] == "legs" and deep > 0.45) or (deep > 1.1 and g[0] == "back"))
		for slot in g:
			var s = p.worn.get(slot)
			if s == null: continue
			var cl: Dictionary = Items.def(s.id).get("cloth", {}); var w := float(s.get("wet", 0.0)); var proof := Player.garment(s, "rain")
			if sunk and proof < 0.9: w = minf(1.0, w + secs * 0.25)
			elif pour > 0.0:
				var got := pour * (1.0 - proof); w = minf(1.0, w + got); pour = got * (0.7 if w > 0.6 else 0.25)
			else: w = maxf(0.0, w - dry * (float(DRY.wool) if cl.get("wool", false) else 1.0))
			s["wet"] = snappedf(w, 0.0001)
			s["dirt"] = minf(1.0, float(s.get("dirt", 0.0)) + dt_h * (0.022 if out else 0.008) * (1.6 if slot in ["legs", "feet"] else 1.0) * (1.5 if p.crouch else 1.0))
			var iv := maxf(0.05, float(cl.get("insul", 0.0))); wet_sum += w * iv; ins += iv
			if slot != "back": dirt += float(s.dirt); blood += float(s.get("blood", 0.0)); n += 1
	st.clothes_wet = wet_sum / ins if ins > 0.0 else 0.0
	var grime: float = game.modules.arms.grime if game.modules.has("arms") else 0.0
	st.filth = clampf(grime * 0.55 + p.bloody * 0.35 + (dirt / n * 0.5 + blood / n * 0.4 if n > 0 else 0.0), 0.0, 1.0)
	# a stone in the wrong place: walking about with nothing on the feet
	st.bare_feet = p.worn.feet == null
	if st.bare_feet and p.moving:
		_barefoot += secs * (1.0 if out else 0.35) * (1.8 if p.sprinting else 1.0)
		if _barefoot > 45.0:
			_barefoot = rng.randf_range(0.0, 20.0)
			if rng.randf() < 0.6:
				var glass := rng.randf() < 0.35
				st.add_wound("legL" if rng.randf() < 0.5 else "legR", "scratch", 2.5, "foot", "glass" if glass else "")
				game.hud.notify("You tread on glass. It goes in." if glass else "Something sharp underfoot. You need shoes.", "bad"); Sfx.play("player_hurt", {"volume": 0.4})

## the dead lying about: how many, how near, and what is tied over the nose
func _smell() -> void:
	var p = game.player; var st: Stats = p.stats; var sum := 0.0
	if game.zombies != null:
		for z in game.zombies.list:
			if String(z.state) != "dead": continue
			var d: float = z.pos.distance_to(p.pos)
			if d < 9.0 and z.charred < 0.6: sum += (1.0 - d / 9.0) * (0.35 + 0.65 * clampf(float(z.decay), 0.0, 1.0)) * clampf(float(z.state_t) / 60.0, 0.05, 1.0)
	var mask := 0.0
	if p.worn.face != null: mask = float(Items.def(p.worn.face.id).get("cloth", {}).get("filter", 0.0))
	var goal := (1.0 - exp(-sum * 0.38)) * (1.0 - mask)
	st.stink = move_toward(st.stink, goal, 0.25)
	if st.stink > 0.5 and st.sickness < 45.0: st.sickness += (st.stink - 0.4) * 0.06

## blood on the hands is blood on the sleeves
func _splash(k: float) -> void:
	for slot in ["hands", "outer", "torso", "legs"]:
		var s = game.player.worn.get(slot)
		if s == null: continue
		s["blood"] = minf(1.0, float(s.get("blood", 0.0)) + k * (0.8 if slot == "hands" else 0.35))
		if slot == "outer": return

func mod_melee(_eye, _flat, _reach, _dmg, _w) -> bool: return false

## the arms pay for every swing: called by game.gd as one starts
func swung(w) -> void:
	var st: Stats = game.player.stats
	st.strain_arms = minf(100.0, st.strain_arms + (0.35 + float(w.stamina) * 0.075 if w != null else 0.3) * (1.0 - game.player.level("strength") * 0.06))

## what the body did by itself this frame (events from stats.gd)
func body_event(e: String) -> void:
	var p = game.player; var st: Stats = p.stats
	match e:
		"cold": game.hud.notify("Your throat is raw and your nose is running. You have caught a cold.", "bad")
		"cold_over": game.hud.notify("You can breathe through your nose again.", "good")
		"cough", "sneeze":
			var muffle := 1.0
			if p.worn.face != null: muffle = 1.0 - 0.6 * float(Items.def(p.worn.face.id).get("cloth", {}).get("filter", 0.0)) - 0.15
			if p.crouch: muffle *= 0.75
			var r := (15.0 if e == "sneeze" else 10.0) * muffle
			_jolt = 1.0; _jolt_dir = Vector2(rng.randf_range(-0.3, 0.3), 1.0 if e == "sneeze" else 0.6)
			Sfx.play(e, {"volume": 0.45 + 0.5 * muffle, "pitch": rng.randf_range(0.94, 1.06)}); game.make_noise(p.pos, r)
			if game.modules.has("arms") and game.modules.arms.has_method("cover_mouth"): game.modules.arms.cover_mouth()

func mod_camera(cam: Camera3D, dt: float) -> bool:
	var st: Stats = game.player.stats; _sway += dt
	var k := (0.4 if Settings.v("reduce_flash") else 1.0) * float(Settings.v("cam_shake"))
	if _jolt > 0.0:
		var j := sin(_jolt * PI) * k; cam.rotation.x -= _jolt_dir.y * 0.055 * j; cam.rotation.z += _jolt_dir.x * 0.05 * j
	if st.drunk > 0.12:
		var d := (st.drunk - 0.12) * k
		cam.rotation.z += sin(_sway * 0.9) * 0.07 * d + sin(_sway * 0.37) * 0.05 * d; cam.rotation.y += sin(_sway * 0.61) * 0.05 * d; cam.rotation.x += sin(_sway * 0.77) * 0.03 * d
	# teeth chattering
	if st.body_temp < 35.4: cam.rotation.x += sin(_sway * 61.0) * 0.0016 * clampf(35.4 - st.body_temp, 0.0, 1.0) * k * (1.0 if fmod(_sway, 3.4) < 1.5 else 0.1)
	return false

# ------------------------------------------------------------------ teeth against cloth
func hit_clothes(part: String, spot: String, type: String) -> Dictionary:
	var p = game.player; var key := "bite" if type == "bite" else "scratch"
	for q in p.cover(part, spot):
		var s: Dictionary = q[1]; var stop: bool = rng.randf() < Player.garment(s, key)
		if rng.randf() < (0.5 if stop else 0.75) * (0.35 if float(Items.def(s.id).cloth.get("bite", 0.0)) > 0.5 else 1.0): s["holes"] = mini(9, int(s.get("holes", 0)) + 1)
		if stop: return {"stopped": true, "by": String(Items.def(s.id).name).to_lower()}
	return {"stopped": false}

func garment_state(s: Dictionary) -> String:
	var out: Array = []; var w := float(s.get("wet", 0.0)); var h := maxi(0, int(s.get("holes", 0)) - int(s.get("patch", 0)))
	if w > 0.7: out.append("soaked")
	elif w > 0.3: out.append("wet")
	elif w > 0.08: out.append("damp")
	if float(s.get("blood", 0.0)) > 0.25: out.append("bloodstained")
	if float(s.get("dirt", 0.0)) > 0.75: out.append("filthy")
	elif float(s.get("dirt", 0.0)) > 0.35: out.append("dirty")
	if h > 0: out.append("a hole in it" if h == 1 else "%d holes" % h)
	if int(s.get("patch", 0)) > 0: out.append("patched")
	return ", ".join(out)

# ------------------------------------------------------------------ doing things
func _busy(label: String, secs: float, done: Callable, still := true) -> void:
	game.start_action(label, secs, done, still)

func _slow() -> float:
	var st: Stats = game.player.stats
	return (1.0 - game.player.level("firstaid") * 0.06) * (1.0 + st.panic / 200.0) * (1.25 if not st.wounds_at("armR", "hand").is_empty() else 1.0)

## takes one thing out of a stack, however many lie in it
func _take_one(uid: int): return game.player.inv.remove_uid(uid, 1)

func _opener() -> Array:
	var inv: Inventory = game.player.inv
	if inv.has_tool("canopener"): return ["", 1.2, 1.0, 0.0]
	if inv.has_tool("knife"): return ["with a knife", 2.5, 1.0, 0.04]
	if inv.has_tool("screwdriver") or inv.has_tool("axe"): return ["the hard way", 4.0, 0.85, 0.10]
	return ["against a stone", 7.0, 0.6, 0.18]

## eats or drinks up to `share` of what is left of a thing (1 = all of it); by default only as much as the body wants
func consume(uid: int, share := -1.0) -> void:
	var p = game.player; var st: Stats = p.stats; var s = p.inv.by_uid(uid)
	if s == null or game.action != null: return
	var d := Items.def(s.id); var left := float(s.get("left", 1.0)); var drink: bool = String(d.cat) == "drink"
	var want := share
	if want < 0.0:
		var gain := float(d.get("thirst" if drink else "hunger", 0.0)); var lack := 100.0 - (st.thirst if drink else st.hunger)
		want = 1.0 if gain <= 12.0 else clampf(lack / gain, 0.34, 1.0)
		if d.has("alcohol"): want = 1.0 / float(d.get("sips", 6))
	want = minf(want, left)
	if left - want < 0.12: want = left
	if d.get("can", false) and not s.has("left"):
		var o := _opener()
		if o[1] > 1.3: Sfx.play("hit_metal", {"volume": 0.3})
		_busy("Opening the %s%s…" % [String(d.name).to_lower(), (" " + o[0]) if o[0] != "" else ""], o[1], func() -> void:
			var one = _take_one(uid)
			if one == null: return
			one["left"] = float(o[2]); one["opened"] = game.game_min; p.inv.stacks.append(one)
			if rng.randf() < float(o[3]): game.hurt_player("armL", "scratch", 3.0, null, "The lid slips and opens your hand.", "hand")
			if float(o[2]) < 0.9: game.make_noise(p.pos, 11.0); game.hud.notify("You get it open. A good part of it is on the ground.", "")
			_next.call_deferred(int(one.uid), share))
		return
	var secs := (1.0 + 1.4 * want) if drink else (1.4 + 2.6 * want)
	Sfx.play("drink" if drink else "eat"); game.vm.use(secs)
	_busy("%s %s…" % ["Drinking" if drink else "Eating", String(d.name)], secs, func() -> void: _swallow(uid, want), false)

func _next(uid: int, share: float) -> void: consume(uid, share)

func spoiled(s: Dictionary) -> bool:
	var d := Items.def(s.id)
	return (d.has("spoilDays") and float(s.get("age", 0.0)) > float(d.spoilDays)) or (d.get("can", false) and s.has("opened") and game.game_min - float(s.opened) > 2160.0)

func _swallow(uid: int, want: float) -> void:
	var p = game.player; var st: Stats = p.stats; var s = _take_one(uid)
	if s == null: return
	var d := Items.def(s.id); var left := float(s.get("left", 1.0)); want = minf(want, left)
	var off := spoiled(s); var raw: bool = d.get("dry", false)
	st.hunger = clampf(st.hunger + float(d.get("hunger", 0.0)) * want * (0.5 if off else 1.0), 0.0, 100.0)
	st.thirst = clampf(st.thirst + float(d.get("thirst", 0.0)) * want, 0.0, 100.0)
	var cheer := st.digest(d, want * (0.5 if raw else 1.0)); var mood := float(d.get("mood", 0.0)) * want
	if off: st.feel("Ate something rotten", 15.0 * want)
	elif raw: st.feel("Ate it dry out of the packet", 5.0 * want)
	elif mood > 0.0: st.feel("A cup of coffee" if String(s.id) == "coffee" else ("A drink" if d.has("alcohol") else ("%s, again" % String(d.name) if cheer < 1.0 else String(d.name))), -mood * cheer)
	elif mood < 0.0: st.feel(String(d.name), -mood)
	var sick := (float(d.get("sick", 0.0)) + (0.6 if off else 0.0)) * sqrt(want)
	if sick > 0.0 and rng.randf() < sick * (0.35 if p.traits.has("iron_gut") else 1.0):
		st.food_poison = minf(1.0, st.food_poison + 0.45); game.hud.notify("Your stomach turns…", "bad")
	if left - want > 0.02:
		s["left"] = left - want
		if d.get("can", false) and not s.has("opened"): s["opened"] = game.game_min
		p.inv.stacks.append(s); _rehome(uid, int(s.uid))
	elif d.has("empties"): p.inv.add(String(d.empties))
	game.hud.refresh()

## the hotbar keeps pointing at the bottle one is drinking from
func _rehome(old: int, now: int) -> void:
	var p = game.player
	if p.inv.by_uid(old) != null: return
	for i in p.hotbar.size():
		if p.hotbar[i] != null and int(p.hotbar[i]) == old: p.hotbar[i] = now

func mod_use(s: Dictionary, d: Dictionary) -> bool:
	var p = game.player; var st: Stats = p.stats; var uid := int(s.uid); var id := String(s.id)
	if d.has("cloth"):
		var slot := String(d.cloth.slot); var old = p.worn.get(slot); var on = p.inv.remove_uid(uid, 1)
		if on == null: return true
		p.worn[slot] = on
		if old != null: p.inv.stacks.append(old)
		Sfx.play("zipper", {"volume": 0.5}); return true
	if String(d.cat) == "food" or String(d.cat) == "drink": consume(uid); return true
	if d.has("leisure"):
		var good := float(d.leisure) * (0.35 if s.get("read", false) else 1.0)
		_busy("Reading %s…" % String(d.name) if String(d.cat) == "book" else "Playing patience…", 9.0, func() -> void:
			st.bored = maxf(0.0, st.bored - good)
			if not d.get("keep", false):
				var one = _take_one(uid)
				if one != null: one["read"] = true; one["left"] = 1.0; p.inv.stacks.append(one)
			st.feel("Lost in a book" if id == "novel" else ("An old magazine" if id == "magazine" else "A hand of cards"), -good * 0.14); st.panic = maxf(0.0, st.panic - 10.0); game.hud.refresh(), true)
		return true
	if d.get("smoke", false):
		if not p.inv.has_tool("fire") and not game._near_fire(): game.hud.notify("You have nothing to light it with.", ""); return true
		Sfx.play("fire_ignite", {"volume": 0.25}); _smoke_t = 6.0
		_busy("Smoking…", 5.0, func() -> void:
			if not p.inv.remove("cigarettes", 1): return
			st.panic = maxf(0.0, st.panic - 25.0)
			if p.traits.has("smoker"): st.craving = 0.0; st.feel("A cigarette", -7.0)
			else: st.sickness = minf(100.0, st.sickness + 4.0); st.feel("A cigarette", -1.0)
			if st.cold > 0.2: body_event("cough")
			game.hud.refresh(), false)
		return true
	if String(d.get("med", "")) == "vitamin":
		_busy("Taking vitamins…", 1.5, func() -> void: p.inv.remove(id, 1); st.vit = minf(100.0, st.vit + 45.0); game.hud.notify("One a day.", ""); game.hud.refresh(), false)
		return true
	if id == "soap": game.hud.notify("Use it at a tap, a bath or by the water.", ""); return true
	if id == "sewing_kit":
		var worst = _torn()
		if worst != null: mend(worst)
		else:
			var w := _worst("suture")
			if w[0] != "": treat(w[0], w[1], "stitch")
			else: game.hud.notify("Nothing you own has a hole in it. Yet.", "")
		return true
	var med := String(d.get("med", ""))
	if med in ["extract", "plaster", "burncream"]:
		var w2 := _worst(med)
		if w2[0] == "": game.hud.notify("No wound needs that right now. (%s for the health panel)" % Settings.key_name("health"), "")
		else: treat(w2[0], w2[1], {"extract": "extract", "plaster": "plaster", "burncream": "cream"}[med])
		return true
	return false

func _torn():
	var worst = null; var n := 0
	for s in game.player.worn.values() + game.player.inv.stacks:
		if s == null: continue
		var h := int(s.get("holes", 0)) - int(s.get("patch", 0))
		if h > n: n = h; worst = s
	return worst

func mend(s: Dictionary) -> void:
	var p = game.player; var cloth := "rag" if p.inv.count("rag") > 0 else "cloth"; var tough: bool = float(Items.def(s.id).get("cloth", {}).get("scratch", 0.0)) > 0.55
	if not p.inv.has_tool("needle"): game.hud.notify("Mending takes a needle and thread.", ""); return
	if p.inv.count(cloth) < 1: game.hud.notify("You need a rag for the patch.", ""); return
	_busy("Mending the %s…" % String(Items.def(s.id).name).to_lower(), 7.0 if tough else 5.0, func() -> void:
		if not p.inv.remove(cloth, 1): return
		p.inv.remove("sewing_kit", 1); s["patch"] = int(s.get("patch", 0)) + 1; p.gain_xp("firstaid", 2.0, game.game_min)
		p.stats.feel("Made something whole again", -2.0); game.hud.notify("A patch. It will hold.", "good"); game.hud.refresh())

## what else can be done with a thing, for the inventory window
func item_acts(s: Dictionary, slot := "") -> Array:
	var d := Items.def(s.id); var out: Array = []; var p = game.player; var uid := int(s.uid)
	if (String(d.cat) == "food" or String(d.cat) == "drink") and float(s.get("left", 1.0)) > 0.3 and not d.has("alcohol"):
		out.append({"label": ("Finish it" if s.has("left") else ("Drink it all" if String(d.cat) == "drink" else "Eat it all")), "act": func() -> void: consume(uid, 1.0)})
		if String(d.cat) == "drink": out.append({"label": "Take a sip", "act": func() -> void: consume(uid, 0.2)})
		else: out.append({"label": "Eat some", "act": func() -> void: consume(uid, 0.34)})
	if String(d.cat) == "drink" and d.has("empties"):
		out.append({"label": "Pour it out", "act": func() -> void:
			var one = _take_one(uid)
			if one != null and d.has("empties"): p.inv.add(String(d.empties))
			Sfx.play("splash", {"volume": 0.3}); game.hud.refresh()})
	if d.has("cloth"):
		var holes := int(s.get("holes", 0)) - int(s.get("patch", 0))
		if holes > 0: out.append({"label": "Mend", "off": "Needs a needle and thread" if not p.inv.has_tool("needle") else ("Needs a rag" if p.inv.count("rag") + p.inv.count("cloth") < 1 else ""), "act": func() -> void: mend(s)})
		if float(s.get("wet", 0.0)) > 0.4: out.append({"label": "Wring it out", "act": func() -> void:
			_busy("Wringing it out…", 3.0, func() -> void: s["wet"] = minf(float(s.get("wet", 0.0)), 0.35); Sfx.play("splash", {"volume": 0.3}); game.hud.refresh())})
	return out

# ------------------------------------------------------------------ soap and water
func wash_acts(have: float, draw: Callable, run := Callable(), raw := false) -> Array:
	var p = game.player; var out: Array = []; var soap: bool = p.inv.count("soap") > 0
	var dirty: Array = []; var worst := 0.0
	for slot in Player.WEAR:
		var s = p.worn.get(slot)
		if s != null and slot != "back" and float(s.get("dirt", 0.0)) + float(s.get("blood", 0.0)) > 0.2: dirty.append(s); worst = maxf(worst, maxf(float(s.get("dirt", 0.0)), float(s.get("blood", 0.0))))
	for s in p.inv.stacks:
		if Items.def(s.id).has("cloth") and float(s.get("dirt", 0.0)) + float(s.get("blood", 0.0)) > 0.2: dirty.append(s)
	if not dirty.is_empty():
		out.append({"label": "Wash your clothes", "sub": "%d %s, with %s  ·  they will be wet" % [dirty.size(), "piece" if dirty.size() == 1 else "pieces", "soap" if soap else "no soap: blood will not all come out"], "off": "There is not enough water" if have < 6.0 else "", "act": func() -> void:
			if run.is_valid(): run.call(6.0)
			_busy("Washing your clothes…", 5.0 + dirty.size() * 0.8, func() -> void:
				if float(draw.call(6.0)) < 3.0: return
				if soap: p.inv.remove("soap", 1)
				for s in dirty:
					s["dirt"] = float(s.get("dirt", 0.0)) * (0.03 if soap else 0.25); s["blood"] = float(s.get("blood", 0.0)) * (0.05 if soap else 0.45); s["wet"] = 0.8
				p.stats.feel("Clean clothes", -4.0); Sfx.play("splash"); game.hud.notify("Clean. Wet, but clean. Get near a fire.", "good"); game.hud.refresh())})
	var open: Array = []
	for part in Stats.PARTS:
		for w in p.stats.parts[part[0]].wounds:
			if w.type != "fracture" and not w.bandaged and float(w.get("dirt", 0.0)) > 0.12: open.append(w)
	if not open.is_empty():
		out.append({"label": "Wash your wounds", "sub": "Lake water. Better than leaving the dirt in" if raw else "Clean before you cover  ·  it stings", "off": "There is no water" if have < 1.0 else "", "act": func() -> void:
			if run.is_valid(): run.call(4.0)
			_busy("Washing the wounds…", 4.0, func() -> void:
				draw.call(1.0)
				for w in open: w["dirt"] = maxf(float(w.get("dirt", 0.0)) * (0.12 if soap else 0.3), 0.3 if raw and not soap else 0.0); w["clean"] = true
				if soap: p.inv.remove("soap", 1)
				p.stats.pain = minf(100.0, p.stats.pain + 6.0); p.gain_xp("firstaid", 2.0, game.game_min); game.hud.refresh())})
	return out

## at the water's edge
func mod_actions(t: Dictionary, list: Array) -> void:
	if String(t.get("kind", "")) != "water": return
	var p = game.player; var n := mini(p.inv.count("empty_bottle"), 6)
	if n > 0: list.append({"label": "Fill %s" % ("a bottle" if n == 1 else "%d bottles" % n), "sub": "Boil it before you drink it", "act": func() -> void:
		Sfx.play("splash", {"volume": 0.4})
		_busy("Filling bottles…", 1.0 + n * 0.8, func() -> void:
			if p.inv.remove("empty_bottle", n): game.give_or_drop("dirty_water", n)
			game.hud.refresh())})
	if p.bloody > 0.02 or st_grime() > 0.15: list.append({"label": "Wash your hands and face", "sub": "Cold, but it gets the blood off", "act": func() -> void:
		Sfx.play("splash", {"volume": 0.4})
		_busy("Washing…", 3.0, func() -> void:
			var soap: bool = p.inv.count("soap") > 0 and p.inv.remove("soap", 1)
			p.bloody = maxf(0.0, p.bloody - (1.0 if soap else 0.7)); st_clean(1.0 if soap else 0.6); p.stats.feel("Clean hands and face", -3.0))})
	list.append_array(wash_acts(INF, func(l: float) -> float: return l, Callable(), true))

func st_grime() -> float: return game.modules.arms.grime if game.modules.has("arms") else 0.0
func st_clean(k: float) -> void:
	if game.modules.has("arms"): game.modules.arms.clean(k)
	if game.modules.has("sys_remains"): game.modules.sys_remains.guts = maxf(0.0, game.modules.sys_remains.guts - k)

# ------------------------------------------------------------------ wounds
const STITCHABLE := ["laceration", "bite", "bullet"]
func _need(kind: String, w: Dictionary) -> float:
	var inside := String(w.get("inside", "")) != ""
	match kind:
		"bandage", "rag": return (float(w.bleed) + 0.1 + (0.5 if w.dirty else 0.0)) if (not w.bandaged or w.dirty) and w.type != "fracture" else 0.0
		"disinfect": return maxf(float(w.infection) + 0.2 if float(w.infection) > 0.0 else 0.0, 0.05 + float(w.get("dirt", 0.0)) * 0.3 if not w.bandaged and w.type != "fracture" and float(w.get("dirt", 0.3)) > 0.05 else 0.0)
		"splint": return 1.0 if w.type == "fracture" and not w.splinted else 0.0
		"suture": return 0.8 + float(w.bleed) if w.type in STITCHABLE and not w.stitched and not inside else 0.0
		"extract": return 1.0 if inside else 0.0
		"plaster": return 0.4 + float(w.bleed) if w.type == "scratch" and not w.bandaged and not inside else 0.0
		"burncream": return 1.0 if w.type == "burn" and not w.get("cream", false) else 0.0
	return 0.0

func _worst(kind: String) -> Array:
	var best := ["", 0]; var score := 0.0; var st: Stats = game.player.stats
	for part in Stats.PARTS:
		var ws: Array = st.parts[part[0]].wounds
		for i in ws.size():
			var k := _need(kind, ws[i])
			if k > score: score = k; best = [String(part[0]), i]
	return best

## everything that could be done for this wound, in the order a nurse would do it
func treatments(part: String, i: int) -> Array:
	var st: Stats = game.player.stats; var inv: Inventory = game.player.inv
	if i >= st.parts[part].wounds.size(): return []
	var w: Dictionary = st.parts[part].wounds[i]; var out: Array = []; var inside := String(w.get("inside", "")); var broken: bool = w.type == "fracture"
	var add := func(id: String, label: String, sub: String, off := "") -> void: out.append({"id": id, "label": label, "sub": sub, "off": off, "act": func() -> void: treat(part, i, id)})
	if w.bandaged and (w.dirty or inside != "" or float(w.infection) > 0.0): add.call("unwrap", "Take the dressing off", "To get at the wound underneath")
	if inside != "" and not w.bandaged:
		var tw := inv.count("tweezers") > 0; var kn := inv.has_tool("knife")
		add.call("extract", "Get the %s out" % inside, "With tweezers" if tw else ("With the point of a knife. This will hurt" if inside == "bullet" else "With your fingernails. This will hurt"), "Needs tweezers or a knife" if inside == "bullet" and not tw and not kn else "")
	if not broken and not w.bandaged and float(w.get("dirt", 0.0)) > 0.12: add.call("rinse", "Rinse it clean", "A mouthful of clean water", "Needs clean water" if inv.count("water_bottle") < 1 else "")
	if not broken and (float(w.infection) > 0.0 or (not w.bandaged and not w.get("clean2", false))):
		var by := "disinfectant" if inv.count("disinfectant") > 0 else ("poultice" if inv.count("poultice") > 0 else ("bourbon" if inv.count("bourbon") > 0 else ""))
		add.call("disinfect", "Disinfect", String(Items.def(by).name) + ("  ·  a waste, but it works" if by == "bourbon" else "") if by != "" else "Kills what is in it", "Needs disinfectant, a poultice or strong drink" if by == "" else "")
	if w.type == "burn" and not w.get("cream", false): add.call("cream", "Burn cream", "Takes the fire out of it", "Needs burn cream" if inv.count("burn_cream") < 1 else "")
	if _need("suture", w) > 0.0:
		var kit := inv.count("suture_kit") > 0; var sew := inv.count("sewing_kit") > 0
		add.call("stitch", "Stitch it", "Suture kit  ·  heals three times as fast" if kit or not sew else "Sewing thread. Not what it is for", "Needs a suture or sewing kit" if not kit and not sew else "")
	if broken and not w.splinted: add.call("splint", "Splint it", "It cannot mend without", "Needs a splint" if inv.count("splint") < 1 else "")
	if w.type == "scratch" and not w.bandaged and inside == "": add.call("plaster", "Sticking plaster", "Enough for a scratch", "Needs plasters" if inv.count("plaster") < 1 else "")
	if not broken and not w.bandaged:
		var b := inv.count("bandage") > 0; var r := inv.count("rag") > 0
		add.call("bandage" if b or not r else "rag", "Bandage" if b or not r else "Bind it with a rag", "Stops the bleeding" if b or not r else "Stops the bleeding. Not clean", "Needs a bandage or a rag" if not b and not r else "")
	return out

func _item_of(kind: String) -> String:
	var inv: Inventory = game.player.inv
	match kind:
		"disinfect":
			for q in ["disinfectant", "poultice", "bourbon"]:
				if inv.count(q) > 0: return q
		"stitch": return "suture_kit" if inv.count("suture_kit") > 0 else ("sewing_kit" if inv.count("sewing_kit") > 0 else "")
		"splint", "bandage", "rag", "plaster": return kind if inv.count(kind) > 0 else ""
		"cream": return "burn_cream" if inv.count("burn_cream") > 0 else ""
		"rinse": return "water_bottle" if inv.count("water_bottle") > 0 else ""
	return ""

## `kind`: one of the ids above, or the item to use ("bandage", "suture_kit"…)
func treat(part: String, i: int, kind: String) -> void:
	var p = game.player; var st: Stats = p.stats; var ws: Array = st.parts[part].wounds
	if game.action != null or i >= ws.size(): return
	var w: Dictionary = ws[i]; var use := ""
	var med := String(Items.def(kind).get("med", "")) if Items.exists(kind) else ""
	if med != "":
		use = kind; kind = {"bandage": "bandage", "rag": "rag", "disinfect": "disinfect", "splint": "splint", "suture": "stitch", "extract": "extract", "plaster": "plaster", "burncream": "cream"}.get(med, "")
		if p.inv.count(use) < 1: return
	elif kind in ["disinfect", "stitch", "splint", "bandage", "rag", "plaster", "cream", "rinse"]:
		use = _item_of(kind)
		if use == "": return
	var where := Stats.place(part, String(w.get("spot", ""))) if w.has("spot") else ""
	var inside := String(w.get("inside", "")); var secs: float = {"extract": 6.0, "rinse": 2.5, "disinfect": 3.0, "stitch": 6.0, "splint": 5.0, "bandage": 3.0, "rag": 3.0, "plaster": 1.6, "cream": 2.2, "unwrap": 1.6}.get(kind, 0.0)
	if secs <= 0.0: return
	var label: String = {"extract": "Picking the %s out of your %s…" % [inside, where], "rinse": "Rinsing the wound…", "stitch": "Stitching your %s…" % where, "unwrap": "Unwrapping your %s…" % where}.get(kind, "Applying %s…" % String(Items.def(use).name))
	var tw: bool = p.inv.count("tweezers") > 0
	if kind == "extract" and not tw: secs *= 1.5
	if kind == "stitch" and use == "sewing_kit": secs *= 1.4
	Sfx.play("bandage"); game.vm.use(secs * _slow())
	_busy(label, secs * _slow(), func() -> void: _treated(part, w, kind, use, tw))

func _hurt(k: float) -> void:
	var st: Stats = game.player.stats
	st.pain = minf(100.0, st.pain + k * (0.3 if st.painkiller_hrs > 0.0 else 1.0) * (1.0 - st.drunk * 0.5))

func _treated(part: String, w: Dictionary, kind: String, use: String, tweezers: bool) -> void:
	var p = game.player; var st: Stats = p.stats; var xp := 5.0
	if not st.parts[part].wounds.any(func(q) -> bool: return is_same(q, w)): return
	match kind:
		"extract":
			var hard: bool = String(w.inside) == "bullet"
			_hurt((22.0 if hard else 9.0) * (1.0 if tweezers else 1.6))
			if rng.randf() < (0.95 if tweezers else 0.68) + p.level("firstaid") * 0.03 - (0.12 if hard else 0.0):
				game.hud.notify("Got it. The %s drops to the floor." % String(w.inside), "good"); w["inside"] = ""; xp = 12.0 if hard else 7.0; w.bleed = float(w.bleed) + (0.9 if hard else 0.3)
			else: game.hud.notify("It slips. You will have to go in again.", "bad"); w.bleed = float(w.bleed) + 0.25; xp = 2.0
			if not tweezers: w["dirt"] = minf(1.0, float(w.get("dirt", 0.0)) + 0.2)
		"rinse":
			w["dirt"] = float(w.get("dirt", 0.0)) * 0.3; w["clean"] = true; xp = 2.0; _hurt(4.0)
			var b = p.inv.find("water_bottle")
			if b != null:
				var one = p.inv.remove_uid(int(b.uid), 1); one["left"] = float(one.get("left", 1.0)) - 0.25
				if float(one.left) > 0.05: p.inv.stacks.append(one)
				else: p.inv.add("empty_bottle")
		"disinfect":
			if use == "bourbon":
				w.infection = maxf(0.0, float(w.infection) - 0.35); _hurt(14.0); _sip(p.inv.find("bourbon"))
			else:
				if not p.inv.remove(use, 1): return
				w.infection = 0.0; _hurt(9.0 if use == "disinfectant" else 3.0)
			w["dirt"] = 0.02; w["clean2"] = true; w.dirty = false
		"stitch":
			if not p.inv.remove(use, 1): return
			w.stitched = true; w.bleed = float(w.bleed) * 0.2; _hurt(16.0); xp = 9.0
			if use == "sewing_kit": w["dirt"] = minf(1.0, float(w.get("dirt", 0.0)) + 0.15)
		"splint":
			if not p.inv.remove(use, 1): return
			w.splinted = true; _hurt(8.0)
		"bandage", "rag", "plaster":
			if not p.inv.remove(use, 1): return
			w.bandaged = true; w.dirty = kind == "rag"; w.bandageAge = 0.0; w["soak"] = 0.0; w["with"] = use
			if kind != "rag": w.infection = maxf(0.0, float(w.infection) - 0.05)
			if kind == "plaster": xp = 2.0
			if String(w.get("inside", "")) != "": game.hud.notify("There is still %s in there." % ("a bullet" if String(w.inside) == "bullet" else "glass"), "bad")
		"cream":
			if not p.inv.remove(use, 1): return
			w["cream"] = true; w["dirt"] = 0.05; st.pain = maxf(0.0, st.pain - 8.0)
		"unwrap":
			w.bandaged = false; xp = 0.5; w["clean2"] = false
			if w.dirty and String(w.get("with", "bandage")) != "plaster": p.inv.add("rag", 1); w.dirty = false
	p.gain_xp("firstaid", xp, game.game_min); game.hud.refresh()

func _sip(s) -> void:
	if s == null: return
	var p = game.player; var one = p.inv.remove_uid(int(s.uid), 1); one["left"] = float(one.get("left", 1.0)) - 1.0 / 6.0
	if float(one.left) > 0.05: p.inv.stacks.append(one)
	else: p.inv.add("empty_bottle")
