extends RefCounted
## What a car is made of: every part with its own wear, the fluids, the air in the tires — and what all that does to
## how it starts, pulls, stops, holds the road and how far it is heard. The engine itself is car.condition.
##   q[part]            0..100 how good it is, -1 = not there
##   why()              what keeps it from starting, "" = nothing
##   tick(dt, car, on)  wear, heat, charge while someone drives; results in top_k, pull_k, grip_k, brake_k, veer, loud_k
##   knock(car, at, v)  a blow of v m/s at a point in the car's own coordinates; returns what broke

## part -> [name, the item it is, what it takes to swap it]
const INFO := {
	"battery": ["Battery", "car_battery", "wrench"], "plugs": ["Spark plugs", "spark_plugs", "wrench"], "belt": ["Fan belt", "fan_belt", "wrench"],
	"radiator": ["Radiator", "radiator", "wrench"], "brakes": ["Brakes", "brake_pads", "wrench"], "muffler": ["Muffler", "muffler", "wrench"],
	"lamp_l": ["Left headlight", "headlight", "screwdriver"], "lamp_r": ["Right headlight", "headlight", "screwdriver"],
	"tire0": ["Front left wheel", "car_tire", "wrench"], "tire1": ["Front right wheel", "car_tire", "wrench"], "tire2": ["Rear left wheel", "car_tire", "wrench"], "tire3": ["Rear right wheel", "car_tire", "wrench"],
	"pane_front": ["Windshield", "car_window", "screwdriver"], "pane_rear": ["Rear window", "car_window", "screwdriver"],
	"pane_fl": ["Driver's window", "car_window", "screwdriver"], "pane_fr": ["Passenger window", "car_window", "screwdriver"],
	"pane_rl": ["Rear left window", "car_window", "screwdriver"], "pane_rr": ["Rear right window", "car_window", "screwdriver"],
}
const PANES := {"sedan": ["front", "rear", "fl", "fr", "rl", "rr"], "hatchback": ["front", "rear", "fl", "fr", "rl", "rr"], "pickup": ["front", "rear", "fl", "fr"], "van": ["front", "rear", "fl", "fr"]}
## how likely each is to be gone from a car that stood in the street for three weeks
const GONE := {"battery": 0.13, "plugs": 0.06, "belt": 0.05, "radiator": 0.03, "brakes": 0.0, "muffler": 0.06, "lamp": 0.02, "tire": 0.035, "pane": 0.03}
const BOIL := 1.15

var q: Dictionary = {}
var charge := 0.6
var coolant := 0.9
var oil := 0.8
var air: Array = [1.0, 1.0, 1.0, 1.0]
var hole: Array = [false, false, false, false]
var jack: Array = [false, false, false, false]
var temp := 0.0                      # of the engine: 0 cold, 1 as it should be, above BOIL it boils
var looked := false                  # someone has been over it: its state is known
var glovebox := false                # searched
var scrap := 3                       # how often a wreck can still be cut up
var hood := false
var panes: Array = []

# what it comes to on the road
var top_k := 1.0
var pull_k := 1.0
var grip_k := 1.0
var brake_k := 1.0
var veer := 0.0
var loud_k := 1.0
var burst := -1                      # a tire went this frame

static func kind(part: String) -> String:
	return "tire" if part.begins_with("tire") else ("lamp" if part.begins_with("lamp") else ("pane" if part.begins_with("pane") else part))

func seed_(base: String, id: int, condition: float, keyed: bool) -> void:
	var r := RandomNumberGenerator.new(); r.seed = id * 104729 + 11
	panes = PANES[base]
	q.clear()
	for part in INFO:
		if part.begins_with("pane_") and not panes.has(part.substr(5)): continue
		var gone: float = float(GONE[kind(part)]) * (0.35 if keyed else 1.0)
		var roll := r.randf(); var g := r.randfn(0.0, 17.0)
		q[part] = -1.0 if roll < gone else clampf(condition + 6.0 + g, 5.0, 100.0)
	charge = clampf(r.randfn(0.5, 0.24), 0.0, 1.0); coolant = clampf(r.randfn(0.72, 0.25), 0.0, 1.0); oil = clampf(r.randfn(0.62, 0.22), 0.05, 1.0)
	for i in 4:
		air[i] = clampf(r.randfn(0.8, 0.14), 0.3, 1.0); hole[i] = r.randf() < 0.05; jack[i] = false
		if hole[i]: air[i] = 0.0
		if float(q["tire%d" % i]) < 0.0: air[i] = 0.0
	temp = 0.0; looked = false; glovebox = false; scrap = 3; hood = false
	_sum()

## everything new and full
func fresh() -> void:
	for part in q: q[part] = 100.0
	charge = 1.0; coolant = 1.0; oil = 1.0; air = [1.0, 1.0, 1.0, 1.0]; hole = [false, false, false, false]; jack = [false, false, false, false]; temp = 0.0
	_sum()

func has(part: String) -> bool: return float(q.get(part, -1.0)) >= 0.0
func good(part: String) -> bool: return float(q.get(part, -1.0)) > 0.0
func on_wheels() -> bool:
	for i in 4:
		if not has("tire%d" % i): return false
	return true
func flat(i: int) -> bool: return has("tire%d" % i) and float(air[i]) < 0.25
func leaks() -> bool: return has("radiator") and float(q.radiator) < 45.0

func why() -> String:
	if not has("battery"): return "The battery is gone."
	if charge < 0.08 or not good("battery"): return "Click. The battery is flat."
	if not good("plugs"): return "It turns over, but there are no working spark plugs in it."
	return ""

## how surely it catches when the key is turned (it is never a matter of luck with everything in order)
func catch_chance(condition: float, cold: float) -> float:
	return clampf(minf(minf(float(q.plugs) / 45.0, charge / 0.3), condition / 35.0) - clampf(cold, 0.0, 1.0) * 0.25, 0.12, 1.0)

## the glass that keeps their hands out: the weakest pane beside or before the seats. No pane, nothing in the way
func shell() -> float:
	var v := 100.0
	for k in ["pane_front", "pane_fl", "pane_fr"]: v = minf(v, maxf(0.0, float(q.get(k, 100.0))))
	return v

func set_shell(v: float) -> void:
	for k in q:
		if String(k).begins_with("pane_"): q[k] = v

## something about it can be seen from the street: it cannot be drawn as one of the row any more
func odd() -> bool:
	if hood: return true
	for i in 4:
		if not has("tire%d" % i) or float(air[i]) < 0.4 or jack[i]: return true
	for k in q:
		if String(k).begins_with("pane_") and float(q[k]) <= 0.0: return true
	return not has("lamp_l") or not has("lamp_r")

func lamp(i: int) -> bool: return good("lamp_l" if i == 0 else "lamp_r") and has("battery") and charge > 0.02

func _sum() -> void:
	top_k = 1.0; grip_k = 0.0; veer = 0.0
	for i in 4:
		var t := float(q.get("tire%d" % i, 100.0)); var a := float(air[i])
		var g := 0.0 if t < 0.0 else (0.78 + 0.22 * minf(t / 55.0, 1.0)) * (0.55 + 0.45 * smoothstep(0.0, 0.5, a))
		grip_k += g * 0.25
		if t < 0.0 or a < 0.25:
			top_k *= 0.72; veer += (0.05 if i < 2 else 0.018) * (1.0 if i % 2 == 0 else -1.0)
	pull_k = 0.5 + 0.5 * clampf(float(q.plugs) / 50.0, 0.0, 1.0)
	brake_k = 0.22 + 0.78 * clampf(float(q.brakes) / 55.0, 0.0, 1.0)
	loud_k = 2.0 if not has("muffler") else 1.0 + 0.8 * clampf(1.0 - float(q.muffler) / 60.0, 0.0, 1.0)
	top_k *= 0.75 + 0.25 * pull_k

## while someone is at the wheel. Returns how much the engine suffers this frame
func tick(dt: float, car, on: bool, lit: bool) -> float:
	var hurt := 0.0; var sp: float = absf(car.speed); var load_v: float = absf(car.throttle) if on else 0.0
	burst = -1
	heat(dt, on, load_v)
	if on:
		if good("belt"): charge = minf(charge + dt * 0.004, 0.25 + 0.0075 * float(q.battery))
		else: charge = maxf(0.0, charge - dt * 0.0012)
		oil = maxf(0.0, oil - dt * (0.00016 if car.condition > 40.0 else 0.0005))
		if oil < 0.12: hurt += dt * 0.3
		if leaks(): coolant = maxf(0.0, coolant - dt * 0.004 * (45.0 - float(q.radiator)) / 45.0)
		if not has("radiator"): coolant = 0.0
		if temp > BOIL:
			coolant = maxf(0.0, coolant - dt * 0.012); hurt += dt * (temp - BOIL) * 7.0
		q.plugs = maxf(1.0, float(q.plugs) - dt * 0.0035); q.belt = maxf(0.0, float(q.belt) - dt * 0.004) if has("belt") else -1.0
		if has("muffler"): q.muffler = maxf(0.0, float(q.muffler) - dt * 0.003)
	elif lit: charge = maxf(0.0, charge - dt * 0.0011)
	if car.braking and sp > 1.0 and has("brakes"): q.brakes = maxf(0.0, float(q.brakes) - dt * 0.02 * sp / 10.0)
	for i in 4:
		var k := "tire%d" % i
		if not has(k): continue
		var rough: float = 1.0 if car.surface == "road" else 1.9
		q[k] = maxf(0.0, float(q[k]) - dt * (sp * 0.00022 * rough + car.skid * 0.22) * (6.0 if flat(i) and sp > 2.0 else 1.0))
		if hole[i]: air[i] = maxf(0.0, float(air[i]) - dt * (0.006 + sp * 0.002))
		elif sp > 9.0 and float(air[i]) > 0.25 and float(q[k]) < 14.0 and randf() < dt * 0.03 * (1.0 - float(q[k]) / 14.0): puncture(i)
	_sum()
	return hurt

func puncture(i: int) -> void:
	if not has("tire%d" % i) or flat(i): return
	hole[i] = true; air[i] = 0.0; burst = i; _sum()

func heat(dt: float, on: bool, load_v := 0.0) -> void:
	if on:
		var cool := minf(coolant * 2.5, 1.0) * (1.0 if good("belt") else 0.35) * (0.55 + 0.0045 * maxf(0.0, float(q.radiator)) if has("radiator") else 0.0)
		temp = move_toward(temp, 1.0 + 0.8 * clampf(1.0 - cool * 1.25, 0.0, 1.0), dt * (0.014 + 0.018 * load_v))
	else: temp = move_toward(temp, 0.0, dt * 0.005)

## a blow at `at` (the car's own coordinates) with v m/s: what is there takes it
func knock(at: Vector3, v: float, hull: Dictionary) -> Array:
	var broke: Array = []; var hurt := func(part: String, amt: float) -> void:
		if not has(part) or amt <= 0.0: return
		var was := float(q[part]); q[part] = maxf(0.0, was - amt)
		if was > 0.0 and float(q[part]) <= 0.0: broke.append(part)
	if at.z > float(hull.z1) - 0.6:
		hurt.call("lamp_l" if at.x > 0.0 else "lamp_r", (v - 3.5) * 14.0)
		if absf(at.x) < 0.45: hurt.call("lamp_l", (v - 8.0) * 14.0); hurt.call("lamp_r", (v - 8.0) * 14.0)
		hurt.call("radiator", (v - 7.0) * 7.0); hurt.call("belt", (v - 12.0) * 5.0); hurt.call("battery", (v - 14.0) * 4.0)
		hurt.call("pane_front", (v - 10.0) * 16.0)
	elif at.z < float(hull.z0) + 0.6:
		hurt.call("muffler", (v - 4.0) * 8.0); hurt.call("pane_rear", (v - 7.0) * 16.0)
	else:
		var s := "l" if at.x > 0.0 else "r"
		hurt.call("pane_f" + s, (v - 6.0) * 15.0); hurt.call("pane_r" + s, (v - 6.0) * 15.0)
	for i in 4:
		# a wheel driven hard against something lets go of its air
		if v > 9.0 and signf(at.x) == (1.0 if i % 2 == 0 else -1.0) and (at.z > 0.0) == (i < 2) and randf() < (v - 9.0) * 0.045: puncture(i)
	_sum()
	return broke

func save() -> Dictionary:
	var w: Array = []
	for i in 4: w.append([snappedf(air[i], 0.001), hole[i], jack[i]])
	var qq := {}
	for k in q: qq[k] = snappedf(q[k], 0.01)
	return {"q": qq, "ch": snappedf(charge, 0.0001), "cool": snappedf(coolant, 0.0001), "oil": snappedf(oil, 0.0001), "w": w, "t": snappedf(temp, 0.001), "l": looked, "g": glovebox, "s": scrap, "h": hood}

func load_(d: Dictionary) -> void:
	for k in d.get("q", {}):
		if q.has(k): q[k] = float(d.q[k])
	charge = float(d.get("ch", charge)); coolant = float(d.get("cool", coolant)); oil = float(d.get("oil", oil)); temp = float(d.get("t", 0.0))
	looked = bool(d.get("l", false)); glovebox = bool(d.get("g", false)); scrap = int(d.get("s", 3)); hood = bool(d.get("h", false))
	var w: Array = d.get("w", [])
	for i in mini(4, w.size()): air[i] = float(w[i][0]); hole[i] = bool(w[i][1]); jack[i] = bool(w[i][2])
	_sum()

static func word(v: float) -> String:
	if v < 0.0: return "missing"
	if v <= 0.0: return "broken"
	return "as new" if v > 88.0 else ("good" if v > 62.0 else ("worn" if v > 34.0 else ("poor" if v > 12.0 else "about to go")))

## how it is, in words: [text, 0..100 for the colour]
func state(part: String, condition := 0.0) -> Array:
	match part:
		"engine": return [word(condition), condition]
		"oil": return ["full" if oil > 0.75 else ("enough" if oil > 0.35 else ("low" if oil > 0.12 else "dry")), oil * 100.0]
		"coolant": return ["full" if coolant > 0.8 else ("enough" if coolant > 0.4 else ("low" if coolant > 0.05 else "empty")), coolant * 100.0]
	var v := float(q.get(part, -1.0))
	if part == "battery" and v >= 0.0: return ["%s, %s" % [word(v), "charged" if charge > 0.6 else ("half charged" if charge > 0.3 else ("low" if charge > 0.08 else "flat"))], minf(v, charge * 130.0)]
	if part.begins_with("tire") and v >= 0.0:
		var i := int(part.substr(4)); var a := float(air[i])
		return ["%s, %s" % [word(v), "holed" if hole[i] else ("flat" if a < 0.25 else ("soft" if a < 0.65 else "hard"))], minf(v, a * 100.0)]
	return [word(v), maxf(0.0, v)]
