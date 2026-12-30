extends Node
## Working on a car with your own hands: what the eye rests on is the part you work on. A child of sys_vehicles.gd.
##   look(c, eye, fwd, reach) -> {} or a target for the crosshair with its list of things to do
##   job(...)                    one line of such a list, with what it needs and why it cannot be done
##   sheet                       the window with the whole car on it (ui_car.gd)

const Parts := preload("res://scripts/veh_parts.gd")
const Model := preload("res://scripts/veh_model.gd")
const Sheet := preload("res://scripts/ui_car.gd")
const U := preload("res://scripts/sys_util.gd")
## where the filler cap is: along the car, height
const FLAP := {"sedan": Vector2(-1.72, 0.76), "hatchback": Vector2(-1.62, 0.76), "pickup": Vector2(-0.92, 0.98), "van": Vector2(-1.10, 0.93)}
const TOOLS := {"wrench": "a wrench", "jack": "a jack", "screwdriver": "a screwdriver", "pump": "a hand pump", "jumper": "jumper cables", "hammer": "a hammer", "saw": "a saw"}
const SCRAP := [["scrap_metal", 1.0, 2, 5], ["sheet_metal", 0.7, 1, 2], ["screws", 0.8, 4, 12], ["wire", 0.5, 2, 5], ["rubber", 0.4, 1, 2], ["electronics", 0.25, 1, 2], ["glass", 0.15, 1, 1], ["steel_pipe", 0.2, 1, 1]]
const GLOVES := [["cigarettes", 0.16, 1], ["lighter", 0.12, 1], ["battery", 0.16, 2], ["painkillers", 0.1, 1], ["chocolate", 0.12, 1], ["car_keys", 0.14, 1], ["flashlight", 0.07, 1], ["pistol", 0.03, 1], ["ammo_9mm", 0.06, 8], ["screwdriver", 0.07, 1], ["magazine", 0.12, 1], ["rag", 0.18, 2], ["garden_gloves", 0.05, 1], ["plaster", 0.12, 3]]

var game
var V
var _snd := ""; var _snd_every := 0.6; var _snd_t := 0.0; var _snd_vol := 0.8; var _for = null

# ------------------------------------------------------------------ what is looked at
static func frame_of(c) -> Transform3D:
	return Transform3D(Basis(Vector3.UP, c.yaw) * Basis(Vector3.RIGHT, -c.pitch) * Basis(Vector3.BACK, c.roll), c.pos)

## [distance, zone, number] of what the ray meets first, in the car's own coordinates
func zone(c, eye: Vector3, fwd: Vector3, reach: float) -> Array:
	var inv := frame_of(c).affine_inverse(); var o := inv * eye; var d := (inv.basis * fwd).normalized()
	var h: Dictionary = c.hull; var base := Model.base_of(c.variant); var w: Dictionary = Model.WHEELS[base]
	var pt = c.parts
	if c.wreck(): return [c.ray(eye, fwd, reach), "wreck", 0]
	# under the open hood: whatever is nearest the middle of the view
	if pt.hood:
		var best := ""; var bd := 0.17; var bt := 0.0; var bay := bay_points(c)
		for k in bay:
			var v: Vector3 = bay[k] - o; var a := v.dot(d)
			if a < 0.2 or a > reach + 0.4: continue
			var off := (v - d * a).length()
			if off < bd: bd = off; best = k; bt = a
		if best != "": return [bt - 0.35, "bay", best]
	# wheels
	var bw := INF; var wi := -1
	for i in 4:
		var s := 1.0 if i % 2 == 0 else -1.0
		if d.x * s > -0.05 or o.x * s < float(w.track) * 0.5: continue
		var t := (s * (float(w.track) * 0.5 + 0.1) - o.x) / d.x
		if t < 0.0 or t > reach: continue
		var q := o + d * t
		if Vector2(q.y - float(w.r), q.z - float(w.z[i / 2])).length() < float(w.r) + 0.05 and t < bw: bw = t; wi = i
	if wi >= 0: return [bw, "wheel", wi]
	var t0: float = c.ray(eye, fwd, reach)
	if t0 == INF: return [INF, "", 0]
	var p := o + d * t0
	var lp: Vector3 = Model.LAMPS[base]
	for i in 2:
		var l := Vector3(lp.x * (1.0 if i == 0 else -1.0), lp.y, lp.z); var v2 := l - o; var a2 := v2.dot(d)
		if d.z < -0.25 and (v2 - d * a2).length() < 0.17: return [t0, "lamp", i]
	var fl: Vector2 = FLAP[base]
	if d.x < 0.0 and o.x > 0.0 and Vector2(p.z - fl.x, p.y - fl.y).length() < 0.24: return [t0, "flap", 0]
	if p.z > float(h.c1) + 0.05: return [t0, "hood", 0]
	if p.z < float(h.z0) + 0.25 or (p.z < float(h.c0) and p.y > float(h.low) - 0.12):
		if d.z > 0.0 and p.y < 0.45: return [0.1 if t0 <= reach else INF, "muffler", 0]      # (before the trunk, whose box is all of the back)
		return [0.1, "rear", 0] if t0 <= reach and p.y > float(h.low) - 0.05 and pt.panes.has("rear") and not pt.good("pane_rear") else [INF, "", 0]
	var side := 0 if o.x > 0.0 else 1
	var back: bool = pt.panes.has("rl") and p.z < lerpf(float(h.c0), float(h.c1), 0.42)
	return [t0, "back" if back else "door", side]

func bay_points(c) -> Dictionary:
	var h: Dictionary = c.hull; var base := Model.base_of(c.variant); var given: Dictionary = Model.points(base)
	var z := float(h.z1); var y := float(h.low) - 0.12
	var out := {"battery": Vector3(0.5, y, z - 0.72), "radiator": Vector3(0, y - 0.02, z - 0.34), "oil": Vector3(-0.2, y + 0.02, z - 0.85), "plugs": Vector3(0.08, y + 0.02, z - 0.98), "belt": Vector3(-0.05, y - 0.12, z - 0.55), "engine": Vector3(-0.42, y - 0.05, z - 0.98)}
	for k in given:
		if out.has(k): out[k] = given[k]
	return out

func look(c, eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	var z := zone(c, eye, fwd, reach)
	# (its own collider stands a little proud of it: that hides nothing)
	var by = game.look_hit.get("obj"); var mine: bool = by is WorldData.Box and is_same(by.ref, c.ref)
	if float(z[0]) == INF or float(z[0]) > reach or (not mine and float(z[0]) > wall_t + 0.5): return {}
	var acts: Array = []; var name_: String = V.NAMES[c.variant]; var what := ""; var note := ""; var pt = c.parts; var i = z[2]
	match String(z[1]):
		"wreck": acts = _wreck(c); note = "Cut up already: nothing left worth having" if pt.scrap <= 0 else "Good for scrap"
		"wheel": what = "%s wheel" % ["front left", "front right", "rear left", "rear right"][i]; acts = _wheel(c, i); note = _say(c, "tire%d" % i)
		"lamp": what = "headlight"; acts = _swap(c, "lamp_l" if i == 0 else "lamp_r", "headlight", 5.0); note = _say(c, "lamp_l" if i == 0 else "lamp_r")
		"flap": what = "fuel tank"; acts = _fuel(c); note = "Fuel %d%%" % int(round(c.fuel * 100.0)) if pt.looked or c == V.driving else "You can hear how much is in it by rocking the car"
		"muffler": what = "exhaust"; acts = _muffler(c); note = _say(c, "muffler")
		"rear":
			what = "rear window"; acts = _pane(c, "pane_rear"); note = _say(c, "pane_rear")
		"hood":
			what = "hood"; note = "Steam comes from under it" if pt.temp > Parts.BOIL else ("Warm" if pt.temp > 0.5 else "")
			acts = [_plain("Shut the hood" if pt.hood else "Open the hood", _hood.bind(c))]
			if pt.good("pane_front") == false: acts.append_array(_pane(c, "pane_front"))
		"bay": what = String({"oil": "oil", "engine": "engine"}.get(i, Parts.INFO.get(i, [""])[0])).to_lower(); acts = _bay(c, String(i)); note = _bay_note(c, String(i)); acts.append(_plain("Shut the hood", _hood.bind(c)))
		"back": what = "rear door"; acts = [_plain("Get in", V.enter.bind(c))]; acts.append_array(_pane(c, "pane_rl" if i == 0 else "pane_rr"))
		_:
			acts = [_plain("Get in", V.enter.bind(c))]
			note = "Keys in the ignition" if c.keys else ("Hotwired" if c.hotwired else "No keys in it")
			if pt.looked: note += "   ·   fuel %d%%   ·   engine %s" % [int(round(c.fuel * 100.0)), Parts.word(c.condition)]
			acts.append_array(_pane(c, "pane_fl" if i == 0 else "pane_fr"))
			if i == 1: acts.append({"label": "Search the glove box", "sub": "", "off": "You have been through it" if pt.glovebox else "", "act": _glovebox.bind(c)})
	if not c.wreck(): acts.append({"label": "Look the car over", "sub": "Every part, and what shape it is in", "off": "", "act": _over.bind(c)})
	return {"t": maxf(0.01, float(z[0])), "key": "car%d%s%s" % [c.id, z[1], str(i)], "title": name_ if what == "" else "%s – %s" % [name_, what], "note": note, "actions": acts,
		"prompt": ("[E]  " if String(acts[0].get("off", "")) == "" else "[E]  ") + String(acts[0].label), "act": acts[0].act, "car": c, "zone": z}

func _say(c, part: String) -> String:
	var s: Array = c.parts.state(part, c.condition); var t := String(s[0])
	if part.begins_with("tire") and c.parts.jack[int(part.substr(4))]: t += "   ·   on the jack"
	return t.left(1).to_upper() + t.substr(1)

# ------------------------------------------------------------------ jobs
func _plain(label: String, act: Callable) -> Dictionary: return {"label": label, "sub": "", "off": "", "act": act}

func lack(need: Dictionary) -> String:
	var inv: Inventory = game.player.inv
	if String(need.get("why", "")) != "": return need.why
	for t in need.get("tool", []):
		if not inv.has_tool(t): return "You need %s for that." % TOOLS.get(t, t)
	for id in need.get("item", {}):
		var have := inv.uses_left(id) if Items.def(id).has("uses") else inv.count(id)
		if have < int(need.item[id]):
			var nm := String(Items.def(id).name).to_lower()
			return "You need %s." % (("%d %s" % [int(need.item[id]), nm]) if int(need.item[id]) > 1 else (nm if nm.ends_with("s") else ("an " if nm[0] in "aeiou" else "a ") + nm))
	if game.player.level("engineering") < int(need.get("skill", 0)): return "That is beyond you: it takes Engineering %d." % int(need.skill)
	return ""

func _needs(need: Dictionary) -> String:
	var bits: Array = []
	for t in need.get("tool", []): bits.append(String(TOOLS.get(t, t)).trim_prefix("a "))
	for id in need.get("item", {}):
		if int(need.item[id]) > 1 and not Items.def(id).has("uses"): bits.append("%d %s" % [int(need.item[id]), String(Items.def(id).name).to_lower()])
		else: bits.append(String(Items.def(id).name).to_lower())
	return "" if bits.is_empty() else "Takes " + ", ".join(bits)

## need: {tool: [...], item: {id: n}, skill: n, why: "..."}; snd: what is heard meanwhile
func job(c, label: String, doing: String, secs: float, need: Dictionary, done: Callable, snd := "ratchet", xp := 5.0) -> Dictionary:
	return {"label": label, "sub": _needs(need), "off": lack(need), "act": func() -> void:
		if game.action != null: return
		var why := lack(need)
		if why != "": game.hud.notify(why, "bad"); return
		_hear(c, snd)
		game.start_action(doing, secs * (1.0 - 0.05 * game.player.level("engineering")), func() -> void:
			if not V._still_there(c): return
			if lack(need) != "": return
			var used: Dictionary = need.get("item", {})
			for id in used:
				if not Items.def(id).get("car", false): game.player.inv.remove(id, int(used[id]))
			done.call()
			game.player.gain_xp("engineering", xp, game.game_min)
			c.parts._sum(); V.own(c); game._many_for = null
			game._noise(c.pos, 9.0), true)}

func _hear(c, snd: String) -> void:
	_snd = snd; _for = c; _snd_t = 0.0
	_snd_every = {"ratchet": 1.25, "air_pump": 1.0, "pour": 2.5, "build_hammer": 0.7, "hiss": 2.4, "search": 0.9, "bandage": 1.2}.get(snd, 1.2)

## the best one of a kind out of the pack
func take(id: String) -> Dictionary:
	var best = null
	for s in game.player.inv.stacks:
		if s.id == id and (best == null or float(s.get("dur", 100.0)) - (60.0 if s.get("flat", false) else 0.0) > float(best.get("dur", 100.0)) - (60.0 if best.get("flat", false) else 0.0)): best = s
	if best == null: return {}
	return game.player.inv.remove_uid(int(best.uid), 1)

func hand(id: String, proto := {}) -> void:
	game.player.inv.add(id, 1, proto); Sfx.play("pickup", {"volume": 0.6})

func _clumsy(v: float) -> float:       # what a part loses when someone who does not know how takes it off
	var l: int = game.player.level("engineering")
	return maxf(1.0, v - (0.0 if l >= 4 else game.rng.randf() * (14.0 - 3.5 * l)))

# ---- a part out, another one in
func _swap(c, part: String, noun: String, secs: float, tool := "") -> Array:
	var pt = c.parts; var info: Array = Parts.INFO[part]; var out: Array = []; var t: String = tool if tool != "" else String(info[2]); var id := String(info[1])
	var fit := job(c, "Put %s in" % _a(id), "Fitting %s…" % _a(id), secs, {"tool": [t], "item": {id: 1}}, func() -> void:
		var s := take(id)
		if s.is_empty(): return
		if float(pt.q[part]) > 8.0: _give_part(c, part)
		pt.q[part] = float(s.get("dur", 100.0))
		if part == "battery": pt.charge = float(s.get("chg", 1.0))
		Sfx.play("craft", {"volume": 0.6}); game.hud.notify("%s: %s." % [info[0], Parts.word(pt.q[part])], "good"), "ratchet" if t == "wrench" else "search", 8.0)
	var off := job(c, "Take the %s out" % noun, "Unbolting the %s…" % noun, secs * 0.8, {"tool": [t]}, func() -> void:
		if float(pt.q[part]) > 0.0: _give_part(c, part)
		else: game.hud.notify("Broken. You throw it aside.", "")
		pt.q[part] = -1.0; if part == "radiator": pt.coolant = 0.0, "ratchet" if t == "wrench" else "search", 4.0)
	if pt.has(part):
		if game.player.inv.count(id) > 0: fit.label = "Swap in another one"; out.append(fit)
		out.append(off)
	else: out.append(fit)
	return out

func _give_part(c, part: String) -> void:
	var proto := {"dur": _clumsy(float(c.parts.q[part]))}
	if part == "battery": proto["chg"] = snappedf(c.parts.charge, 0.01)
	hand(String(Parts.INFO[part][1]), proto)

func _a(id: String) -> String:
	var n := String(Items.def(id).name).to_lower()
	return n if n.ends_with("s") else ("an " if n[0] in "aeiou" else "a ") + n

# ---- wheels
func _wheel(c, i: int) -> Array:
	var pt = c.parts; var out: Array = []; var k := "tire%d" % i; var up: bool = pt.jack[i]; var tools: Array = ["wrench"] if up else ["wrench", "jack"]
	if pt.has(k):
		var hole: bool = pt.hole[i]; var a := float(pt.air[i])
		if hole: out.append(job(c, "Patch the hole", "Patching the tire…", 8.0, {"item": {"patch_kit": 1}}, func() -> void:
			pt.hole[i] = false; pt.q[k] = maxf(6.0, float(pt.q[k]) - 4.0); game.hud.notify("Patched. Now it wants air.", "good"), "search", 6.0))
		out.append(job(c, "Pump it up", "Pumping up the tire…", 6.0, {"tool": ["pump"], "why": "It goes out again as fast as you pump. Patch the hole first." if hole else ("It is as hard as it should be." if a > 0.93 else "")}, func() -> void:
			pt.air[i] = minf(1.0, a + 0.5); game.hud.notify("Hard enough." if pt.air[i] > 0.9 else "Better. It could take more.", "good"), "air_pump", 2.0))
		out.append(job(c, "Take the wheel off", "Unbolting the wheel…", 9.0, {"tool": tools}, func() -> void:
			if not up: game.player.inv.remove("car_jack", 1); pt.jack[i] = true
			hand("car_tire", {"dur": float(pt.q[k]), "flat": hole}); pt.q[k] = -1.0
			game.hud.notify("The wheel is off. The jack stays under the car.", ""), "ratchet", 6.0))
	else:
		out.append(job(c, "Put a wheel on", "Bolting the wheel on…", 9.0, {"tool": tools, "item": {"car_tire": 1}}, func() -> void:
			var s := take("car_tire")
			if s.is_empty(): return
			pt.q[k] = float(s.get("dur", 100.0)); pt.hole[i] = bool(s.get("flat", false)); pt.air[i] = 0.0 if pt.hole[i] else 0.9
			if up: hand("car_jack")
			pt.jack[i] = false; Sfx.play("machine_place", {"pos": c.pos, "volume": 0.5}); game.hud.notify("It stands on its own again." if not pt.hole[i] else "On, but it is flat.", "good"), "ratchet", 8.0))
		if up: out.append_array(_swap(c, "brakes", "brake pads", 8.0))
	if up: out.append(job(c, "Let it down and take the jack", "Letting it down…", 3.0, {}, func() -> void:
		pt.jack[i] = false; hand("car_jack"), "ratchet", 0.0))
	return out

# ---- glass
func _pane(c, part: String) -> Array:
	var pt = c.parts
	if not pt.q.has(part): return []
	if pt.good(part):
		var acts: Array = [job(c, "Take the glass out", "Working the glass loose…", 9.0, {"tool": ["screwdriver"]}, func() -> void:
			_give_part(c, part); pt.q[part] = -1.0, "search", 5.0)]
		return acts
	return [job(c, "Fit a new pane", "Fitting the glass…", 9.0, {"tool": ["screwdriver"], "item": {"car_window": 1}}, func() -> void:
			var s := take("car_window")
			if s.is_empty(): return
			pt.q[part] = float(s.get("dur", 100.0)); game.hud.notify("Tight. It will keep hands out.", "good"), "search", 8.0),
		job(c, "Tape plastic over it", "Taping it over…", 5.0, {"item": {"plastic": 1, "duct_tape": 1}}, func() -> void:
			pt.q[part] = 14.0; game.hud.notify("It keeps the wind out, and not much else.", ""), "bandage", 2.0)]

# ---- under the back
func _muffler(c) -> Array:
	var pt = c.parts; var out := _swap(c, "muffler", "muffler", 8.0)
	if pt.has("muffler") and float(pt.q.muffler) < 45.0:
		out.push_front(job(c, "Bind it up with sheet metal", "Mending the exhaust…", 7.0, {"item": {"sheet_metal": 1, "wire": 2}}, func() -> void:
			pt.q.muffler = 48.0; game.hud.notify("Quieter.", "good"), "build_hammer", 5.0))
	return out

func _fuel(c) -> Array:
	return [{"label": "Pour in a gas can", "sub": "Half a tank", "off": "The tank is full." if c.fuel >= 0.98 else ("" if game.player.inv.count("gas_can") > 0 else "You have no gas can with anything in it."), "act": V._refuel.bind(c)},
		{"label": "Siphon it out", "sub": "Into an empty gas can", "off": "There is hardly a drop in the tank." if c.fuel <= 0.1 else ("" if game.player.inv.count("gas_can_empty") > 0 else "You need an empty gas can."), "act": V._siphon.bind(c)}]

# ---- under the hood
func _hood(c) -> void:
	c.parts.hood = not c.parts.hood; V.own(c)
	Sfx.play("hood_open" if c.parts.hood else "hood_shut", {"pos": c.to_world(Vector3(0, 1, c.hull.z1 - 0.6))})
	if game.modules.has("arms") and game.modules.arms.has_method("touch"): game.modules.arms.touch(c.to_world(Vector3(0, c.hull.low, c.hull.z1 - 0.25)))
	game._noise(c.pos, 7.0 if c.parts.hood else 14.0)
	if c.parts.hood and c.parts.temp > Parts.BOIL: Sfx.play("hiss", {"pos": c.pos})

func _bay_note(c, i: String) -> String:
	var pt = c.parts
	match i:
		"oil": return "Oil: " + String(pt.state("oil")[0])
		"radiator": return ("Boiling hot   ·   " if pt.temp > 0.8 else "") + "%s   ·   water %s%s" % [_say(c, "radiator"), pt.state("coolant")[0], "   ·   it leaks" if pt.leaks() else ""]
		"engine": return "%s   ·   %d%%" % [_cap(Parts.word(c.condition)), int(round(c.condition))]
	return _say(c, i)

func _cap(t: String) -> String: return t.left(1).to_upper() + t.substr(1)

func _bay(c, i: String) -> Array:
	var pt = c.parts; var out: Array = []; var inv: Inventory = game.player.inv
	match i:
		"battery":
			out = _swap(c, "battery", "battery", 5.0)
			if pt.has("battery") and pt.charge < 0.6:
				var o = donor(c)
				out.push_front(job(c, "Jump it from another car", "Hooking up the cables…", 7.0, {"tool": ["jumper"], "why": "There is no car with a good battery close enough: drive one up beside it." if o == null else ""}, func() -> void:
					var from = donor(c)
					if from == null: return
					from.parts.charge = maxf(0.0, from.parts.charge - 0.12); pt.charge = maxf(pt.charge, 0.34)
					game.fx.sparks(c.to_world(bay_points(c).battery), Vector3.UP); Sfx.play("zap", {"volume": 0.35, "pos": c.pos}); game.hud.notify("That should turn it over. Drive a while to charge it.", "good"), "search", 6.0))
		"plugs":
			out = _swap(c, "plugs", "spark plugs", 6.0)
			if pt.good("plugs") and float(pt.q.plugs) < 45.0:
				out.push_front(job(c, "Clean them", "Cleaning the plugs…", 8.0, {"tool": ["wrench"], "item": {"rag": 1}}, func() -> void:
					pt.q.plugs = minf(52.0, float(pt.q.plugs) + 26.0); game.hud.notify("The gaps are clean again.", "good"), "search", 5.0))
		"belt":
			out = _swap(c, "belt", "belt", 5.0)
			if not pt.has("belt") or float(pt.q.belt) < 10.0:
				out.append(job(c, "Make do with a rope", "Splicing a belt…", 9.0, {"item": {"rope": 1}}, func() -> void:
					pt.q.belt = 20.0; game.hud.notify("It turns the pump. Do not count on it.", ""), "bandage", 5.0))
		"radiator":
			if pt.has("radiator"):
				var full: String = "It is full." if pt.coolant > 0.95 else ""
				if inv.uses_left("coolant") > 0: out.append(job(c, "Top it up with coolant", "Pouring in coolant…", 3.5, {"item": {"coolant": 1}, "why": full}, _fill.bind(c, 0.4), "pour", 1.0))
				var wid := "dirty_water" if inv.count("dirty_water") > 0 else "water_bottle"
				out.append(job(c, "Top it up with water", "Pouring in water…", 3.5, {"item": {wid: 1}, "why": full}, func() -> void:
					game.player.inv.add("empty_bottle"); _fill(c, 0.3), "pour", 1.0))
				if pt.leaks(): out.append(job(c, "Tape up the leak", "Taping up the leak…", 6.0, {"item": {"duct_tape": 2, "rubber": 1}}, func() -> void:
					pt.q.radiator = 46.0; game.hud.notify("It holds, more or less.", "good"), "bandage", 5.0))
			out.append_array(_swap(c, "radiator", "radiator", 14.0))
		"oil":
			out = [job(c, "Pour in oil", "Pouring in oil…", 3.5, {"item": {"motor_oil": 1}, "why": "It is full." if pt.oil > 0.95 else ""}, func() -> void:
				pt.oil = minf(1.0, pt.oil + 0.5); game.hud.notify("Oil: %s." % pt.state("oil")[0], "good"), "pour", 1.0)]
		"engine":
			var top: float = 35.0 + 9.0 * game.player.level("engineering")
			out = [job(c, "Rebuild it with a repair kit", "Repairing the engine…", 8.0, {"item": {"repair_kit": 1}, "why": "There is nothing to repair." if c.condition >= 99.0 else ""}, V.mended.bind(c, 50.0), "ratchet", 8.0),
				job(c, "Patch it with what you have", "Repairing the engine…", 11.0, {"tool": ["wrench"], "item": {"scrap_metal": 2, "duct_tape": 1}, "skill": 1, "why": "That is as good as you can make it without proper parts." if c.condition >= top else ""}, func() -> void:
					V.mended(c, minf(14.0, top - c.condition)), "ratchet", 9.0)]
	return out

func _fill(c, amt: float) -> void:
	var pt = c.parts
	if pt.temp > 0.8:
		Sfx.play("hiss", {"pos": c.pos, "volume": 1.0})
		game.fx.dust(c.to_world(bay_points(c).radiator))
		game.hurt_player("armR", "burn", 7.0, null, "You open the cap and boiling water spits over your hand.", "hand")
	pt.coolant = minf(1.0, pt.coolant + amt); pt.temp *= 0.7
	game.hud.notify("Radiator %d%% full." % int(round(pt.coolant * 100.0)), "good" if not pt.leaks() else "")

## a car close by with a battery that has something to give
func donor(c):
	for o in V.cars:
		if o == c or o.wreck() or not o.parts.good("battery") or o.parts.charge < 0.3: continue
		if Vector2(o.pos.x - c.pos.x, o.pos.z - c.pos.z).length() < 6.5: return o
	return null

# ---- wrecks
func _wreck(c) -> Array:
	return [job(c, "Cut it up for scrap", "Taking the wreck apart…", 14.0, {"tool": ["saw"], "why": "There is nothing left on it." if c.parts.scrap <= 0 else ""}, func() -> void:
		c.parts.scrap -= 1; var got := {}
		for e in SCRAP:
			if game.rng.randf() < float(e[1]): got[e[0]] = game.rng.randi_range(int(e[2]), int(e[3]))
		for id in got: game.give_or_drop(id, got[id])
		Sfx.play("deconstruct"); game._noise(c.pos, 26.0); game.hud.notify("You get %s." % U.cost_text(got).to_lower(), "good"), "build_hammer", 6.0)]

# ---- the rest
func _glovebox(c) -> void:
	if c.parts.glovebox: return
	Sfx.play("search")
	game.start_action("Searching the glove box…", 2.0, func() -> void:
		if not V._still_there(c): return
		c.parts.glovebox = true
		var r := RandomNumberGenerator.new(); r.seed = c.id * 7717 + 5; var got := {}
		if not c.keys and r.randf() < 0.16: c.keys = true; game.hud.notify("The keys to this very car. Someone meant to come back.", "good"); Sfx.play("pickup")
		for e in GLOVES:
			if r.randf() < float(e[1]) and Items.exists(e[0]): got[e[0]] = r.randi_range(1, int(e[2]))
		for id in got:
			var d := Items.def(id); game.give_or_drop(id, got[id])
		game.hud.notify("The manual, some napkins%s." % (", " + U.cost_text(got).to_lower() if not got.is_empty() else " and an old parking ticket"), "good" if not got.is_empty() else ""), true)

func _over(c) -> void:
	if c.parts.looked: Sheet.open(game, c); return
	_hear(c, "search")
	game.start_action("Looking it over…", 3.0 * (1.0 - 0.08 * game.player.level("engineering")), func() -> void:
		if not V._still_there(c): return
		c.parts.looked = true; game.player.gain_xp("engineering", 3.0, game.game_min); Sheet.open(game, c), true)

func tick(dt: float) -> void:
	if _snd != "":
		if game.action == null: _snd = ""
		else:
			_snd_t -= dt
			if _snd_t <= 0.0: _snd_t = _snd_every; Sfx.play(_snd, {"volume": 0.7})
