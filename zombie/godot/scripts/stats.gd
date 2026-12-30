class_name Stats
extends RefCounted
## Survival simulation: needs, body parts and wounds, bleeding, infection, the grey fever, temperature, what has been
## eaten, colds, tired muscles, drink and nicotine, boredom, and a mood with reasons.
## Wounds sit on a spot of a part ("left hand", "neck") and carry what is in them: dirt, glass, a bullet.

const PARTS := [["head", "Head", 0.08], ["torso", "Torso", 0.3], ["armL", "Left Arm", 0.17], ["armR", "Right Arm", 0.17], ["legL", "Left Leg", 0.14], ["legR", "Right Leg", 0.14]]
const HEAL_HOURS := {"scratch": 20.0, "laceration": 60.0, "bite": 90.0, "bullet": 80.0, "fracture": 140.0, "burn": 50.0}
const BLEED := {"scratch": 0.6, "laceration": 1.8, "bite": 2.4, "bullet": 2.2, "fracture": 0.0, "burn": 0.0}
const DIRT := {"scratch": 0.25, "laceration": 0.4, "bite": 0.7, "bullet": 0.45, "fracture": 0.0, "burn": 0.2}
## where on a part: [spot, how likely, how much more it bleeds]
const SPOTS := {
	"head": [["scalp", 30, 1.2], ["face", 40, 0.9], ["neck", 30, 1.7]],
	"torso": [["chest", 30, 0.9], ["belly", 25, 1.1], ["back", 20, 0.9], ["shoulder", 25, 0.9]],
	"arm": [["upper arm", 25, 1.0], ["forearm", 45, 1.0], ["hand", 30, 0.8]],
	"leg": [["thigh", 35, 1.3], ["shin", 40, 0.9], ["foot", 25, 0.8]],
}
## a day's needs; the stores run from 0 to 100
const DAY := {"kcal": 2200.0, "prot": 60.0, "carb": 260.0, "fat": 70.0, "vit": 1.0}

var hunger := 85.0
var thirst := 85.0
var fatigue := 10.0
var stamina := 100.0
var max_stamina := 100.0
var body_temp := 37.0
var wetness := 0.0
var pain := 0.0
var panic := 0.0
var unhappy := 10.0
var sickness := 0.0
var blood_loss := 0.0
var parts := {}
var knox := 0.0
var knox_infected := false
var painkiller_hrs := 0.0
var antibiotic_hrs := 0.0
var serum_hrs := 0.0
var food_poison := 0.0
var dead := false
var death_cause := ""
var hours_survived := 0.0
# ---- food: what the body has in store, and what it weighs
var prot := 70.0
var carb := 70.0
var fat := 70.0
var vit := 70.0
var kg := 78.0
var eaten: Array = []                # the last things eaten, newest first
# ---- colds, muscles, habits
var chill := 0.0                     # how close a cold is: 1 catches it
var cold := 0.0                      # how bad it is, 0..1
var cold_h := 0.0                    # hours since it was caught
var soothe_hrs := 0.0                # tea and honey: the cough stays quiet
var strain_arms := 0.0               # tired muscles, 0..100
var strain_legs := 0.0
var drunk := 0.0
var caffeine_hrs := 0.0
var craving := 0.0                   # only a smoker's
var bored := 0.0
var filth := 0.0                     # hands, face and clothes: told by the body module
var guts := 0.0                      # smeared with the dead: they take one for theirs (sys_remains keeps it)
var stink := 0.0                     # the smell of the dead round about, after the mask
var clothes_wet := 0.0
var bare_feet := false
var factors: Array = []              # what is pulling the mood now: [text, points an hour] (minus is good)
var memories: Array = []             # what has moved it lately: [text, points, hour]
var trend := 0.0                     # where the mood is going, points an hour

func _init() -> void:
	for p in PARTS:
		parts[p[0]] = {"hp": 100.0, "wounds": []}

func health() -> float:
	var h := 0.0
	for p in PARTS:
		h += float(parts[p[0]].hp) * float(p[2])
	h -= blood_loss * 0.6 + sickness * 0.25
	if knox_infected:
		h -= maxf(0.0, knox - 0.6) * 150.0
	return clampf(h, 0.0, 100.0)

func bleeding() -> float:
	var b := 0.0
	for p in PARTS:
		for w in parts[p[0]].wounds:
			if not w.bandaged:
				b += float(w.bleed)
	return b

func has_fracture(part: String) -> bool:
	for w in parts[part].wounds:
		if w.type == "fracture" and not w.splinted:
			return true
	return false

func wound_infection() -> float:
	var m := 0.0
	for p in PARTS:
		for w in parts[p[0]].wounds:
			m = maxf(m, float(w.infection))
	return m

func wound_count() -> int:
	var n := 0
	for p in PARTS:
		n += parts[p[0]].wounds.size()
	return n

static func limb(part: String) -> String:
	return "arm" if part.begins_with("arm") else ("leg" if part.begins_with("leg") else part)

static func pick_spot(part: String) -> String:
	var rows: Array = SPOTS[limb(part)]; var r := randf() * 100.0
	for q in rows:
		r -= float(q[1])
		if r <= 0.0: return String(q[0])
	return String(rows[0][0])

## the spot in words: "left hand", "neck"
static func place(part: String, spot: String) -> String:
	return spot if limb(part) == part else ("left " if part.ends_with("L") else "right ") + spot

func add_wound(part: String, type: String, damage: float, spot := "", what := "") -> Dictionary:
	if spot == "": spot = pick_spot(part)
	var more := 1.0
	for q in SPOTS[limb(part)]:
		if q[0] == spot: more = float(q[2])
	var inside := what if what != "" else ("bullet" if type == "bullet" and randf() < 0.6 else "")
	var w := {"type": type, "heal": 1.0, "bleed": float(BLEED[type]) * (0.7 + randf() * 0.6) * more, "bandaged": false, "dirty": false, "infection": 0.0, "stitched": false, "splinted": false, "bandageAge": 0.0,
		"spot": spot, "dirt": minf(1.0, float(DIRT[type]) + filth * 0.3), "inside": inside, "soak": 0.0, "cream": false, "clean": false}
	parts[part].wounds.append(w)
	parts[part].hp = maxf(0.0, float(parts[part].hp) - damage)
	pain = minf(100.0, pain + damage * 1.5)
	return w

func wounds_at(part: String, spot: String) -> Array:
	return parts[part].wounds.filter(func(w) -> bool: return String(w.get("spot", "")) == spot)

# ------------------------------------------------------------------ mood
## something happened: it moves the mood at once and is remembered for a day
func feel(text: String, amount: float) -> void:
	if absf(amount) < 0.05: return
	unhappy = clampf(unhappy + amount, 0.0, 100.0)
	for m in memories:
		if m[0] == text and hours_survived - float(m[2]) < 6.0:
			m[1] = float(m[1]) + amount; m[2] = hours_survived; return
	memories.push_front([text, amount, hours_survived])
	if memories.size() > 14: memories.pop_back()

# ------------------------------------------------------------------ food
## eats `share` of a thing: its item definition. Returns how much of its cheer is left after having it once too often.
func digest(d: Dictionary, share := 1.0) -> float:
	var n: Dictionary = d.get("nut", {}); var id := String(d.get("id", ""))
	if not n.is_empty():
		prot = minf(100.0, prot + float(n.prot) * share / DAY.prot * 60.0)
		carb = minf(100.0, carb + float(n.carb) * share / DAY.carb * 75.0)
		fat = minf(100.0, fat + float(n.fat) * share / DAY.fat * 55.0)
		vit = minf(100.0, vit + float(n.vit) * share * 38.0)
		kg = minf(140.0, kg + float(n.kcal) * share / 7700.0 * 3.0)
	if d.has("caffeine"): caffeine_hrs = maxf(caffeine_hrs, float(d.caffeine) * share)
	if d.has("alcohol"): drunk = minf(1.0, drunk + float(d.alcohol) * share)
	if d.has("warm"): body_temp = minf(37.0, body_temp + float(d.warm) * share); chill = maxf(0.0, chill - 0.3 * share)
	if id == "herbal_tea": soothe_hrs = maxf(soothe_hrs, 6.0 * share)
	if String(d.get("cat", "")) != "food" or share < 0.4: return 1.0
	var same := eaten.count(id); eaten.push_front(id)
	if eaten.size() > 8: eaten.pop_back()
	return 1.0 if same < 2 else (0.4 if same < 4 else 0.0)

func variety() -> int:
	var u := {}
	for e in eaten: u[e] = true
	return u.size()

func build() -> String:
	return "starved" if kg < 52.0 else ("underweight" if kg < 62.0 else ("lean" if kg < 72.0 else ("healthy" if kg < 88.0 else ("heavy" if kg < 102.0 else "very heavy"))))

func _dmg_all(amt: float) -> void:
	for p in PARTS:
		parts[p[0]].hp = maxf(0.0, float(parts[p[0]].hp) - amt)

## dt_h: game hours elapsed. c: context dictionary (see Player). Returns notable events.
func update(dt_real: float, dt_h: float, c: Dictionary) -> Array:
	var ev: Array = []
	if dead:
		return ev
	var tr: Dictionary = c.get("traits", {})
	var exertion: float = c.get("exertion", 0.0)
	var sleeping: bool = c.get("sleeping", false)
	var indoors: bool = c.get("indoors", false)
	var near_fire: bool = c.get("near_fire", false)
	var fitness: float = c.get("fitness", 0.0)
	hours_survived += dt_h
	var sleep_mul := 0.4 if sleeping else 1.0
	var needs: float = c.get("needs_rate", 1.0)         # the difficulty dial for hunger and thirst
	hunger -= dt_h * 3.2 * needs * sleep_mul * (1.0 + exertion * 0.6)
	thirst -= dt_h * 4.6 * needs * sleep_mul * (1.0 + exertion * 0.8) * (1.5 if body_temp > 37.6 else 1.0)
	if sleeping:
		fatigue -= dt_h * (9.0 if tr.has("insomniac") else 13.0)
	else:
		fatigue += dt_h * (3.0 if tr.has("night_owl") else 3.9) * (1.0 + exertion * 0.5)
	hunger = clampf(hunger, 0.0, 100.0); thirst = clampf(thirst, 0.0, 100.0); fatigue = clampf(fatigue, 0.0, 100.0)

	var max_s := 60.0 + fitness * 6.0
	if tr.has("obese"): max_s *= 0.8
	if tr.has("athletic"): max_s *= 1.1
	max_s *= 1.0 - maxf(0.0, tired() - 60.0) / 100.0
	if kg < 62.0: max_s *= lerpf(0.7, 1.0, clampf((kg - 48.0) / 14.0, 0.0, 1.0))
	elif kg > 98.0: max_s *= lerpf(1.0, 0.75, clampf((kg - 98.0) / 30.0, 0.0, 1.0))
	max_s *= 1.0 - cold * 0.25
	max_stamina = max_s
	var wr: float = c.get("weight_ratio", 0.0)
	var heavy := maxf(0.0, wr - 1.0)
	if c.get("sprinting", false):
		stamina -= dt_real * (9.0 - fitness * 0.35) * (1.0 + heavy)
	else:
		var regen := (5.0 if c.get("moving", false) else 11.0) * (1.0 + fitness * 0.08)
		if tr.has("smoker"): regen *= 0.7
		if hunger < 15.0: regen *= 0.5
		if carb < 20.0: regen *= 0.8
		stamina += dt_real * regen * (0.5 if heavy > 0.0 else 1.0)
	stamina = clampf(stamina, 0.0, max_stamina)

	_metabolism(dt_h, exertion, sleeping)
	var eq: float = (2.0 if kg > 92.0 else (-2.5 if kg < 60.0 else 0.0)) + (3.0 if drunk > 0.3 else 0.0) + float(c.get("ambient_temp", 14.0)) + 18.0 + float(c.get("insulation", 0.0)) * 14.0 + (14.0 if near_fire else 0.0) + (6.0 if indoors else 0.0) + exertion * 6.0 - wetness * 12.0
	if sleeping and indoors: eq += 4.0
	var target := clampf(36.4 + (eq - 37.0) * 0.06, 33.0, 39.5)
	body_temp += (target - body_temp) * clampf(dt_h * 0.6, 0.0, 1.0)
	if knox_infected and knox > 0.3: body_temp = maxf(body_temp, 37.6 + knox * 1.4)
	if wound_infection() > 0.5: body_temp = maxf(body_temp, 38.0)
	var raining: float = c.get("raining", 0.0)
	if raining > 0.05 and not indoors:
		wetness = clampf(wetness + dt_h * raining * 1.6 * (1.0 - float(c.get("rain_protect", 0.0))), 0.0, 1.0)
	else:
		wetness = clampf(wetness - dt_h * (1.5 if near_fire else (0.4 if indoors else 0.2)), 0.0, 1.0)

	var seen: int = c.get("zombies_seen", 0)
	if seen > 0: panic = minf(100.0, panic + dt_real * seen * (1.2 if tr.has("veteran") else 3.5))
	else: panic = maxf(0.0, panic - dt_real * 4.0)
	if tr.has("hemophobic") and (bleeding() > 0.0 or c.get("bloody_hands", false)): panic = minf(100.0, panic + dt_real * 2.0)
	_mind(dt_h, dt_real, c, indoors, sleeping)

	var heal_mul := (1.5 if tr.has("fast_healer") else (0.6 if tr.has("slow_healer") else 1.0)) * (1.0 if hunger > 30.0 and thirst > 30.0 else 0.3) * (2.0 if sleeping else 1.0) * (0.6 if vit < 20.0 else 1.0) * (0.7 if prot < 20.0 else 1.0)
	var pain_target := maxf(0.0, strain_arms - 45.0) * 0.45 + maxf(0.0, strain_legs - 45.0) * 0.35 + cold * 8.0
	for p in PARTS:
		var part: Dictionary = parts[p[0]]
		var ws: Array = part.wounds
		for i in range(ws.size() - 1, -1, -1):
			var w: Dictionary = ws[i]
			if not w.bandaged and float(w.bleed) > 0.0:
				blood_loss = minf(100.0, blood_loss + float(w.bleed) * dt_h * 6.0)
				w.bleed = maxf(0.0, float(w.bleed) - dt_h * 0.08)
			var dirt := float(w.get("dirt", 0.3)); var inside := String(w.get("inside", ""))
			if w.bandaged:
				w.bandageAge = float(w.bandageAge) + dt_h
				# it soaks through: slowly under stitches, fast over an open bite
				w["soak"] = minf(1.0, float(w.get("soak", 0.0)) + float(w.bleed) * dt_h * 0.05)
				w.bleed = maxf(0.0, float(w.bleed) - dt_h * 0.12)
				if float(w.bandageAge) > 18.0 or float(w.soak) > 0.9: w.dirty = true
			else:
				w["dirt"] = minf(1.0, dirt + dt_h * (0.02 + filth * 0.05))
			var exposed: bool = (not w.bandaged) or w.dirty
			var risk := (0.006 + 0.045 * dirt) * (1.0 if exposed else 0.25) + (0.05 if inside != "" else 0.0)
			if w.type != "fracture" and randf() < dt_h * risk * (2.0 if tr.has("prone_ill") else 1.0):
				w.infection = maxf(float(w.infection), 0.05)
			if float(w.infection) > 0.0:
				w.infection = clampf(float(w.infection) + dt_h * (-0.08 if antibiotic_hrs > 0.0 else 0.02 * (1.6 if tr.has("prone_ill") else 1.0)), 0.0, 1.0)
				if float(w.infection) > 0.7: part.hp = maxf(0.0, float(part.hp) - dt_h * 0.6)
			var can_heal: bool = (w.type != "fracture" or w.splinted) and inside == ""
			if can_heal and float(w.infection) < 0.3:
				w.heal = float(w.heal) - dt_h / float(HEAL_HOURS[w.type]) * heal_mul * (3.0 if w.stitched else 1.0) * (1.3 if w.bandaged else 1.0) * (1.6 if w.get("cream", false) else 1.0)
			pain_target += (45.0 if w.type == "fracture" else (25.0 if w.type == "bite" else (18.0 if w.type == "laceration" else 8.0))) * maxf(0.2, float(w.heal)) * (0.6 if w.get("cream", false) else 1.0) + float(w.infection) * 30.0 + (14.0 if inside != "" else 0.0)
			if float(w.heal) <= 0.0:
				ws.remove_at(i); ev.append("healed:" + String(p[1]))
		if ws.is_empty() and hunger > 25.0 and thirst > 25.0:
			part.hp = minf(100.0, float(part.hp) + dt_h * 2.5 * heal_mul)
	if bleeding() < 0.05:
		blood_loss = maxf(0.0, blood_loss - dt_h * (2.5 if hunger > 30.0 and thirst > 30.0 else 0.5))
	if painkiller_hrs > 0.0: pain_target *= 0.25
	pain_target *= 1.0 - drunk * 0.6
	pain += (clampf(pain_target, 0.0, 100.0) - pain) * clampf(dt_h * 2.0, 0.0, 1.0)
	painkiller_hrs = maxf(0.0, painkiller_hrs - dt_h)
	antibiotic_hrs = maxf(0.0, antibiotic_hrs - dt_h)

	if food_poison > 0.0:
		sickness = clampf(sickness + dt_h * food_poison * 6.0, 0.0, 100.0)
		food_poison = maxf(0.0, food_poison - dt_h * (0.3 if antibiotic_hrs > 0.0 else 0.08))
	else:
		sickness = maxf(0.0, sickness - dt_h * (6.0 if antibiotic_hrs > 0.0 else 2.5))

	if knox_infected:
		if serum_hrs > 0.0:
			knox = maxf(0.0, knox - dt_h * 0.05)
			if knox <= 0.0:
				knox_infected = false; ev.append("cured")
		else:
			knox = minf(1.0, knox + dt_h / 60.0)
	serum_hrs = maxf(0.0, serum_hrs - dt_h)

	if hunger <= 0.0: _dmg_all(dt_h * 2.2)
	if thirst <= 0.0: _dmg_all(dt_h * 4.0)
	if kg < 50.0: _dmg_all(dt_h * 0.8)
	_colds(dt_h, dt_real, c, tr, ev)
	if body_temp < 34.5: _dmg_all(dt_h * 3.0 * (34.5 - body_temp))
	if body_temp > 39.8: _dmg_all(dt_h * 2.0)

	if health() <= 0.0:
		dead = true
		if knox_infected and knox > 0.9: death_cause = "Succumbed to the grey fever."
		elif blood_loss > 60.0: death_cause = "Bled out."
		elif thirst <= 0.0: death_cause = "Died of dehydration."
		elif hunger <= 0.0: death_cause = "Starved to death."
		elif body_temp < 34.5: death_cause = "Froze to death."
		elif sickness > 60.0: death_cause = "Died of sickness."
		else: death_cause = "Died of injuries."
		ev.append("dead")
	return ev

## how tired one feels: coffee hides it for a while
func tired() -> float:
	return maxf(0.0, fatigue - minf(20.0, caffeine_hrs * 10.0))

func _metabolism(dt_h: float, exertion: float, sleeping: bool) -> void:
	var burn := 0.65 if sleeping else 1.0 + exertion * 1.4
	kg = maxf(42.0, kg - DAY.kcal / 24.0 * burn * dt_h / 7700.0 * 3.0)
	carb = maxf(0.0, carb - dt_h * 3.1 * burn); prot = maxf(0.0, prot - dt_h * 2.4 * (1.0 + exertion * 0.5))
	fat = maxf(0.0, fat - dt_h * 1.9 * burn); vit = maxf(0.0, vit - dt_h * 1.4)
	var rest := 3.0 if sleeping else 1.0
	strain_arms = maxf(0.0, strain_arms - dt_h * 5.0 * rest); strain_legs = maxf(0.0, strain_legs - dt_h * 5.0 * rest)
	drunk = maxf(0.0, drunk - dt_h * 0.13)
	if caffeine_hrs > 0.0:
		caffeine_hrs = maxf(0.0, caffeine_hrs - dt_h)
		if caffeine_hrs <= 0.0: fatigue = minf(100.0, fatigue + 6.0)

## what a mood is made of: every steady pull on it, named, and the sum of them
func _mind(dt_h: float, dt_real: float, c: Dictionary, indoors: bool, sleeping: bool) -> void:
	var tr: Dictionary = c.get("traits", {}); var f: Array = [["Time heals", -0.2]]
	if wetness > 0.5: f.append(["Soaked through", 1.5])
	elif clothes_wet > 0.45: f.append(["Clammy clothes", 0.7])
	if body_temp < 35.8: f.append(["Cold to the bone", 1.4])
	if filth > 0.55: f.append(["Filthy", (filth - 0.4) * 2.2])
	if stink > 0.15: f.append(["The smell of the dead", stink * 3.0])
	if pain > 30.0: f.append(["In pain", pain / 45.0])
	if hunger < 25.0: f.append(["Hungry", (25.0 - hunger) / 12.0])
	if thirst < 25.0: f.append(["Thirsty", (25.0 - thirst) / 12.0])
	if tired() > 70.0: f.append(["Worn out", (tired() - 65.0) / 25.0])
	if vit < 20.0: f.append(["Nothing fresh to eat", 0.8])
	if eaten.size() >= 6 and variety() <= 2: f.append(["The same food again", 0.9])
	elif eaten.size() >= 6 and variety() >= 6: f.append(["A varied table", -0.5])
	if cold > 0.25: f.append(["A rotten cold", cold * 1.4])
	if tr.has("smoker") and craving > 45.0: f.append(["Dying for a cigarette", (craving - 40.0) / 30.0])
	if bored > 55.0: f.append(["Bored stiff", (bored - 45.0) / 30.0])
	if bare_feet: f.append(["No shoes", 0.5])
	if drunk > 0.15: f.append(["Tipsy", -1.6 * (1.0 - drunk)])
	if indoors and c.get("in_light", false) and not sleeping: f.append(["A roof and a light", -0.5])
	if c.get("near_fire", false): f.append(["By the fire", -0.8])
	var company := int(c.get("company", 0))
	if company > 0: f.append(["Good company", -minf(1.4, 0.35 * company)])
	elif hours_survived > 48.0: f.append(["Alone", 0.35])
	factors = f; trend = 0.0
	for q in f: trend += float(q[1])
	unhappy = clampf(unhappy + dt_h * trend, 0.0, 100.0)
	while not memories.is_empty() and hours_survived - float(memories[-1][2]) > 24.0: memories.pop_back()
	if tr.has("smoker"): craving = minf(100.0, craving + dt_h * 5.0)
	# boredom: sitting about indoors with nothing to do
	if not sleeping:
		var idle: bool = not c.get("moving", false) and int(c.get("zombies_seen", 0)) == 0 and not c.get("busy", false)
		bored = clampf(bored + (dt_h * 6.0 if idle and indoors else (-dt_real * 0.02 if c.get("moving", false) else 0.0)) - (dt_real * 0.6 if int(c.get("zombies_seen", 0)) > 0 else 0.0), 0.0, 100.0)

## a cold comes from being wet and chilled for hours, makes you cough at the worst moments, and passes in two or three days
func _colds(dt_h: float, dt_real: float, c: Dictionary, tr: Dictionary, ev: Array) -> void:
	soothe_hrs = maxf(0.0, soothe_hrs - dt_h)
	if cold_h <= 0.0:
		var wet := maxf(wetness, clothes_wet * 0.7); var low := clampf((36.3 - body_temp) / 1.2, 0.0, 1.0)
		if low > 0.05 and wet > 0.25: chill += dt_h * low * wet * (0.5 if tr.has("prone_ill") else 0.28)
		else: chill = maxf(0.0, chill - dt_h * 0.08)
		if chill >= 1.0: cold_h = 0.01; chill = 0.0; ev.append("cold")
		return
	cold_h += dt_h * (1.5 if c.get("sleeping", false) and body_temp > 36.2 else 1.0) * (1.0 if vit > 25.0 else 0.7)
	cold = clampf(cold_h / 14.0, 0.0, 1.0) if cold_h < 26.0 else clampf(1.0 - (cold_h - 26.0) / 36.0, 0.0, 1.0)
	if cold_h > 26.0 and cold <= 0.0: cold_h = 0.0; cold = 0.0; ev.append("cold_over"); return
	if soothe_hrs <= 0.0 and randf() < dt_real / lerpf(70.0, 24.0, cold): ev.append("sneeze" if randf() < 0.45 else "cough")

func speed_mult(weight_ratio: float) -> float:
	var m := 1.0
	var legs := (float(parts.legL.hp) + float(parts.legR.hp)) / 200.0
	m *= 0.55 + 0.45 * legs
	if has_fracture("legL") or has_fracture("legR"): m *= 0.55
	if tired() > 70.0: m *= 0.85
	if strain_legs > 60.0: m *= 1.0 - (strain_legs - 60.0) / 40.0 * 0.12
	if drunk > 0.4: m *= 0.93
	for q in ["legL", "legR"]:
		for w in parts[q].wounds:
			if String(w.get("spot", "")) == "foot" and String(w.get("inside", "")) != "": m *= 0.85
	if weight_ratio > 1.0: m *= maxf(0.45, 1.0 - (weight_ratio - 1.0) * 0.8)
	if pain > 60.0: m *= 0.85
	return m

func melee_mult() -> float:
	var arms := (float(parts.armL.hp) + float(parts.armR.hp)) / 200.0
	var m := 0.5 + 0.5 * arms
	if has_fracture("armL") or has_fracture("armR"): m *= 0.5
	if tired() > 70.0: m *= 0.8
	if strain_arms > 50.0: m *= 1.0 - (strain_arms - 50.0) / 50.0 * 0.3
	if prot < 15.0: m *= 0.92
	if stamina < 10.0: m *= 0.6
	if hunger < 15.0: m *= 0.85
	return m

func aim_sway() -> float:
	return (panic / 100.0) * 0.03 + (pain / 100.0) * 0.02 + maxf(0.0, tired() - 60.0) / 100.0 * 0.03 + drunk * 0.05 + (0.012 if craving > 70.0 else 0.0) + (0.02 if not wounds_at("armR", "hand").is_empty() else 0.0) + (0.015 if stamina < 20.0 else 0.0) + (100.0 - float(parts.armR.hp)) / 100.0 * 0.02

func can_sprint(weight_ratio: float) -> bool:
	return stamina > 3.0 and weight_ratio < 1.5 and not has_fracture("legL") and not has_fracture("legR")

static func _lvl(v: float, a: float, b: float, c: float, d: float) -> int:
	return 4 if v >= d else (3 if v >= c else (2 if v >= b else (1 if v >= a else 0)))

## the status icons shown beside the screen: [{id, icon, level, bad, label, desc}]
func moodles(weight_ratio: float) -> Array:
	var m: Array = []
	var push := func(id: String, icon: String, level: int, labels: Array, desc: String) -> void:
		if level > 0:
			m.append({"id": id, "icon": icon, "level": level, "bad": true, "label": labels[level - 1], "desc": desc})
	push.call("hunger", "🍽", _lvl(100.0 - hunger, 60, 75, 88, 98), ["Peckish", "Hungry", "Very Hungry", "Starving"], "Eat something. Starvation damages health.")
	push.call("thirst", "💧", _lvl(100.0 - thirst, 55, 72, 86, 98), ["Slightly Thirsty", "Thirsty", "Parched", "Dying of Thirst"], "Drink clean water.")
	push.call("tired", "😴", _lvl(tired(), 55, 70, 85, 96), ["Drowsy", "Tired", "Very Tired", "Exhausted"], "Sleep in a bed.")
	push.call("endurance", "😮", _lvl(100.0 - stamina / maxf(1.0, max_stamina) * 100.0, 50, 70, 85, 96), ["Winded", "Out of Breath", "Exhausted", "Collapsing"], "Rest to recover stamina.")
	push.call("bleeding", "🩸", _lvl(bleeding(), 0.05, 1.2, 2.5, 4), ["Bleeding", "Bleeding Heavily", "Hemorrhaging", "Bleeding Out"], "Bandage your wounds (H).")
	push.call("pain", "⚡", _lvl(pain, 15, 35, 60, 85), ["Minor Pain", "Pain", "Severe Pain", "Agony"], "Painkillers help.")
	push.call("injured", "🤕", _lvl(100.0 - health(), 15, 35, 60, 80), ["Scratched Up", "Injured", "Badly Injured", "Critical"], "Rest, eat and treat wounds.")
	push.call("panic", "😱", _lvl(panic, 15, 40, 65, 88), ["Anxious", "Panicked", "Strong Panic", "Extreme Panic"], "Panic ruins aim.")
	if body_temp < 36.2:
		push.call("cold", "🥶", _lvl(37.0 - body_temp, 0.8, 1.4, 2.1, 2.6), ["Chilly", "Cold", "Freezing", "Hypothermic"], "Get dry, warm clothes, a fire, or shelter.")
	if body_temp > 37.6:
		push.call("hot", "🥵", _lvl(body_temp - 37.0, 0.6, 1.2, 1.8, 2.4), ["Warm", "Feverish", "High Fever", "Burning Up"], "Fever. Infection, perhaps?")
	push.call("wet", "🌧", _lvl(wetness * 100.0, 15, 40, 65, 88), ["Damp", "Wet", "Soaking", "Drenched"], "Being wet chills you.")
	push.call("sick", "🤢", _lvl(maxf(sickness, knox * 100.0 if knox_infected and knox > 0.2 else 0.0), 15, 35, 60, 85), ["Queasy", "Nauseous", "Sick", "Fever"], "Something is wrong with you.")
	push.call("infection", "🦠", _lvl(wound_infection() * 100.0, 5, 30, 55, 80), ["Wound Infected", "Infected", "Badly Infected", "Sepsis"], "Disinfect wounds and take antibiotics.")
	push.call("cough", "🤧", _lvl(cold * 100.0, 10, 40, 70, 95), ["Runny Nose", "Coughing", "Heavy Cold", "Feverish Cold"], "You will cough and sneeze, and they will hear it. Tea, warmth, sleep.")
	push.call("strain", "💪", _lvl(maxf(strain_arms, strain_legs), 45, 62, 80, 94), ["Stiff", "Sore Muscles", "Badly Strained", "Seized Up"], "Rest it. Sleep mends muscles fastest.")
	push.call("dirty", "🧼", _lvl(filth * 100.0, 45, 65, 82, 95), ["Grubby", "Dirty", "Filthy", "Caked in Filth"], "Wash. Dirt gets into wounds.")
	push.call("smell", "🤢", _lvl(stink * 100.0, 15, 40, 65, 90), ["Bad Smell", "Stench", "Overpowering Stench", "Gagging"], "Bury or burn the dead, or cover your nose.")
	if guts > 0.02: m.append({"id": "guts", "icon": "🧟", "level": _lvl(guts * 100.0, 2, 25, 50, 75), "bad": false, "label": ["Smell of Them Fading", "Smelling Like Them", "Smeared With the Dead", "Covered in the Dead"][_lvl(guts * 100.0, 2, 25, 50, 75) - 1], "desc": "They take you for one of theirs while you walk calmly. Rain, washing and time take it off."})
	push.call("unhappy", "😞", _lvl(unhappy, 35, 55, 75, 90), ["Low", "Unhappy", "Miserable", "Despairing"], "See what weighs on you (H).")
	push.call("bored", "🥱", _lvl(bored, 60, 78, 90, 98), ["Restless", "Bored", "Very Bored", "Climbing the Walls"], "Read, watch something, talk, go out.")
	push.call("drunk", "🥴", _lvl(drunk * 100.0, 15, 40, 65, 88), ["Tipsy", "Drunk", "Very Drunk", "Blind Drunk"], "It passes. Do not drive.")
	push.call("craving", "🚬", _lvl(craving, 50, 70, 85, 97), ["Fancying a Smoke", "Craving", "Bad Craving", "Shaking"], "A cigarette would settle it.")
	push.call("thin", "🥀", _lvl(78.0 - kg, 16, 21, 25, 29), ["Losing Weight", "Underweight", "Very Thin", "Wasting Away"], "Eat more, and richer: meat, nuts, oil.")
	push.call("heavy", "🎒", _lvl(weight_ratio * 100.0, 101, 125, 150, 175), ["Heavy Load", "Very Heavy Load", "Overloaded", "Crushing Load"], "Drop items or equip a bag.")
	return m

const MORE := ["prot", "carb", "fat", "vit", "kg", "chill", "cold", "cold_h", "soothe_hrs", "strain_arms", "strain_legs", "drunk", "caffeine_hrs", "craving", "bored", "filth", "eaten", "memories"]
func to_dict() -> Dictionary:
	var o := {}
	for k in ["hunger", "thirst", "fatigue", "stamina", "max_stamina", "body_temp", "wetness", "pain", "panic", "unhappy", "sickness", "blood_loss", "knox", "knox_infected", "painkiller_hrs", "antibiotic_hrs", "serum_hrs", "food_poison", "dead", "death_cause", "hours_survived"] + MORE:
		o[k] = get(k)
	o["parts"] = parts.duplicate(true)
	return o

func from_dict(o: Dictionary) -> void:
	for k in o:
		if k == "parts":
			parts = o.parts.duplicate(true)
		elif k in ["eaten", "memories"]:
			set(k, (o[k] as Array).duplicate(true))
		else:
			set(k, o[k])
