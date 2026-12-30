extends RefCounted
## Who a person is: past life, temperament, what they are good at, how they look, what is on their mind, and the
## things they say. Data and pure helpers, ported from src/ai/people.ts; how they behave is in residents.gd and
## town_goals.gd. A persona is a plain Dictionary so that it saves as it is.

const SKILLS := [
	{"id": "shooting", "name": "Marksmanship", "icon": "skill_firearms", "desc": "Hit chance and rate of fire on watch and in a fight."},
	{"id": "melee", "name": "Brawling", "icon": "skill_blunt", "desc": "Damage up close, and the nerve to stand their ground."},
	{"id": "farming", "name": "Farming", "icon": "skill_farming", "desc": "Plots tended per day and the size of each harvest."},
	{"id": "cooking", "name": "Cooking", "icon": "skill_cooking", "desc": "Meals cooked per shift; good cooks stretch ingredients further."},
	{"id": "crafting", "name": "Handiwork", "icon": "skill_carpentry", "desc": "How fast walls, doors and buildings get patched up."},
	{"id": "medicine", "name": "Medicine", "icon": "skill_firstaid", "desc": "Healing, making bandages, and holding back a bite."},
	{"id": "scavenging", "name": "Scavenging", "icon": "skill_scavenging", "desc": "What they bring back from a run, and whether they come back at all."},
	{"id": "labour", "name": "Labour", "icon": "item_axe", "desc": "Timber felled, loads hauled and odd jobs done."},
]
const MAX_SKILL := 10
const JOB_SKILL := {"idle": "labour", "farmer": "farming", "cook": "cooking", "guard": "shooting", "lumberjack": "labour", "mechanic": "crafting", "medic": "medicine"}
const RANKS := [[14, "Pillar of the town"], [11, "Stalwart"], [8, "Veteran"], [6, "Regular"], [4, "Hand"], [1, "Newcomer"]]

const TRAITS := [
	{ "id": 'brave', "name": 'Brave', "desc": 'Runs toward the screaming. Joins any fight near them and rarely breaks.', "excl": ['coward'] },
	{ "id": 'coward', "name": 'Skittish', "desc": 'Bolts for home at the first groan, but is usually the first to raise the alarm.', "excl": ['brave'] },
	{ "id": 'hardworker', "name": 'Hard worker', "desc": 'Gets 25% more done in a shift.', "excl": ['lazy'] },
	{ "id": 'lazy', "name": 'Idler', "desc": 'Gets 20% less done, takes long breaks.', "excl": ['hardworker'] },
	{ "id": 'cheerful', "name": 'Cheerful', "desc": 'Happier than most and good company; lifts the mood of people they talk to.', "excl": ['gloomy'] },
	{ "id": 'gloomy', "name": 'Brooding', "desc": 'Sees the worst in things. Harder to keep happy.', "excl": ['cheerful'] },
	{ "id": 'quick', "name": 'Quick study', "desc": 'Learns every skill 40% faster.', "excl": ['slow'] },
	{ "id": 'slow', "name": 'Set in their ways', "desc": 'Learns 25% slower.', "excl": ['quick'] },
	{ "id": 'tough', "name": 'Tough as boots', "desc": 'More health, shrugs off scratches, and bites break skin less often.', "excl": ['frail'] },
	{ "id": 'frail', "name": 'Frail', "desc": 'Less health and slower on their feet.', "excl": ['tough'] },
	{ "id": 'deadeye', "name": 'Steady hands', "desc": 'Markedly better aim.' },
	{ "id": 'greenthumb', "name": 'Green thumb', "desc": 'Bigger harvests from every plot they tend.' },
	{ "id": 'nightowl', "name": 'Night owl', "desc": 'Stays up late, sleeps in, and sees well in the dark. A natural for the night watch.', "excl": ['earlybird'] },
	{ "id": 'earlybird', "name": 'Early riser', "desc": 'Up before dawn and first to work.', "excl": ['nightowl'] },
	{ "id": 'glutton', "name": 'Big appetite', "desc": 'Eats two portions a day.', "excl": ['frugal'] },
	{ "id": 'frugal', "name": 'Small appetite', "desc": 'Skips a meal every other day without complaint.', "excl": ['glutton'] },
	{ "id": 'sociable', "name": 'Sociable', "desc": 'Makes friends fast and gets lonely in a small camp.', "excl": ['loner'] },
	{ "id": 'loner', "name": 'Loner', "desc": 'Prefers their own company; dislikes a crowded town.', "excl": ['sociable'] },
	{ "id": 'resistant', "name": 'Thick blood', "desc": 'A bite takes nearly twice as long to turn them.', "rare": true },
	{ "id": 'packrat', "name": 'Magpie', "desc": 'Always comes back from a scavenging run with something extra.' },
]

const BACKGROUNDS := [
	{ "id": 'nurse', "name": 'Nurse', "bio": 'worked nights on a hospital ward', "skills": { "medicine": 4, "cooking": 1 }, "loves": ['medicine'], "shirt": [0x4f8f8a, 0x6fa3b5] },
	{ "id": 'farmhand', "name": 'Farmhand', "bio": 'grew up on a dairy farm up the valley', "skills": { "farming": 4, "labour": 2 }, "loves": ['farming'], "shirt": [0x7a5a3a, 0x8a3f33], "hat": 0.5 },
	{ "id": 'mechanic', "name": 'Mechanic', "bio": 'ran the garage on the highway', "skills": { "crafting": 4, "labour": 1 }, "loves": ['crafting'], "shirt": [0x34455c, 0x4a4a4a] },
	{ "id": 'cook', "name": 'Line cook', "bio": 'cooked breakfast for truckers for twenty years', "skills": { "cooking": 4, "melee": 1 }, "loves": ['cooking'], "shirt": [0xd8d2c4, 0x3a3a3a] },
	{ "id": 'deputy', "name": 'Deputy', "bio": 'was a county sheriff\'s deputy', "skills": { "shooting": 4, "melee": 2 }, "loves": ['shooting'], "shirt": [0x6b6247, 0x2f3b55] },
	{ "id": 'soldier', "name": 'Reservist', "bio": 'was called up when it started and never stood down', "skills": { "shooting": 3, "melee": 2, "medicine": 1 }, "loves": ['shooting', 'melee'], "shirt": [0x4f5a3a, 0x5c5a45] },
	{ "id": 'carpenter', "name": 'Carpenter', "bio": 'built half the porches in this county', "skills": { "crafting": 3, "labour": 3 }, "loves": ['crafting', 'labour'], "shirt": [0xa3442f, 0x5b6b4a] },
	{ "id": 'logger', "name": 'Logger', "bio": 'worked the timber crews above the lake', "skills": { "labour": 4, "melee": 2 }, "loves": ['labour'], "shirt": [0xa32f2f, 0x2f4a2f], "hat": 0.6 },
	{ "id": 'teacher', "name": 'Teacher', "bio": 'taught fourth grade at the town school', "skills": { "medicine": 1, "cooking": 1, "farming": 1 }, "loves": ['farming', 'cooking'], "shirt": [0x7a6a8a, 0x8a7a5a] },
	{ "id": 'trucker', "name": 'Trucker', "bio": 'was hauling feed through town when the roads closed', "skills": { "scavenging": 3, "crafting": 2 }, "loves": ['scavenging'], "shirt": [0x3f556b, 0x6b4a3a], "hat": 0.6 },
	{ "id": 'hunter', "name": 'Hunter', "bio": 'spent every autumn in a deer blind', "skills": { "shooting": 3, "scavenging": 3 }, "loves": ['shooting', 'scavenging'], "shirt": [0x5a5a35, 0x6b4f2a], "hat": 0.5 },
	{ "id": 'student', "name": 'Student', "bio": 'was home from college for the weekend', "skills": { "scavenging": 1 }, "loves": [], "shirt": [0x8a2f4a, 0x2f5a8a, 0x8a8a8a] },
	{ "id": 'clerk', "name": 'Shop clerk', "bio": 'ran the till at the general store', "skills": { "scavenging": 2, "cooking": 1 }, "loves": ['scavenging'], "shirt": [0x9a8a4a, 0x4a7a5a] },
	{ "id": 'vet', "name": 'Vet', "bio": 'looked after the valley\'s livestock', "skills": { "medicine": 3, "farming": 2 }, "loves": ['medicine', 'farming'], "shirt": [0x5a8a6a, 0x6a7a8a] },
	{ "id": 'lineman', "name": 'Lineman', "bio": 'kept the power lines up through thirty winters', "skills": { "crafting": 3, "labour": 2, "scavenging": 1 }, "loves": ['crafting'], "shirt": [0xb8862f, 0x4a4a55], "hat": 0.4 },
	{ "id": 'drifter', "name": 'Drifter', "bio": 'doesn\'t talk about before', "skills": { "scavenging": 2, "melee": 2 }, "loves": ['melee'], "shirt": [0x4a443a, 0x3a3a3a] },
	{ "id": 'gardener', "name": 'Gardener', "bio": 'kept an allotment that fed half the street', "skills": { "farming": 3, "cooking": 2 }, "loves": ['farming'], "shirt": [0x6a8a4a, 0x8a6a4a], "hat": 0.4 },
	{ "id": 'boxer', "name": 'Boxing coach', "bio": 'ran the gym behind the fire station', "skills": { "melee": 4, "labour": 1 }, "loves": ['melee'], "shirt": [0x8a2f2f, 0x3a3a3a] },
]

## what a past life leaves people wearing: [outfit (1 jacket, 2 vest, 3 rolled sleeves), jacket colours, gear (1 pack, 2 tool belt)]
const DRESS := {
	"mechanic": [3, [], 2], "lineman": [1, [0xb8862f, 0x3a3f2e], 2], "carpenter": [3, [], 2], "deputy": [2, [0x2a2c30, 0x3a3f2e], 0], "soldier": [2, [0x3a3f2e, 0x4a4a3a], 1],
	"hunter": [2, [0x4a3f2a, 0x6a4a2a], 1], "logger": [1, [0x6a2f25, 0x35453a], 0], "trucker": [1, [0x2a3442, 0x4a3828], 0], "drifter": [1, [0x55524a, 0x1f1f22], 1],
	"farmhand": [3, [], 0], "gardener": [3, [], 0], "cook": [3, [], 0], "student": [0, [], 1], "vet": [2, [0x35453a], 0],
}
const SKIN := [0xf0c9a5, 0xe4b48c, 0xd29b72, 0xb97f55, 0x94603c, 0x6f4429, 0x513220]
const HAIR := [0x1c1611, 0x2e2118, 0x4a3220, 0x6b4a2a, 0x8f6a3a, 0xb8925a, 0x7a2f1a]
const GREY := [0x9a9690, 0xc4c0b8, 0x6f6c68]
const PANTS := [0x2f3b55, 0x3a4660, 0x4a4234, 0x2a2a2a, 0x5c5340, 0x39473a, 0x4f4f57]
const SHIRTS := [0x8a3f33, 0x3f6b8a, 0x5b7a4a, 0xb89a4a, 0x7a5a8a, 0x8a8a84, 0x3a5a5a, 0xb86a3a, 0x4a4a6a, 0xa85a6a]
const FIRST := ['Marcus', 'Elena', 'Dwayne', 'Priya', 'Tom', 'Hannah', 'Luis', 'Grace', 'Owen', 'Mei', 'Abdul', 'Rosa', 'Pete', 'June', 'Kofi', 'Ava', 'Walt', 'Nadia', 'Bo', 'Sienna', 'Ray', 'Ingrid', 'Hector', 'Lena', 'Sam', 'Tasha', 'Ivan', 'Maggie', 'Earl', 'Yuki', 'Dev', 'Ruth', 'Cal', 'Fatima', 'Gus', 'Noor', 'Rhys', 'Dolores', 'Theo', 'Bea', 'Jonah', 'Carmen', 'Nils', 'Opal', 'Zeke', 'Wren', 'Arlo', 'Esther', 'Mack', 'Lucia', 'Silas', 'Kim', 'Reggie', 'Ada', 'Booker', 'Tilly', 'Ezra', 'Margo', 'Duke', 'Ines']
const LAST := ['Hale', 'Okafor', 'Brandt', 'Nakamura', 'Reyes', 'Whitlock', 'Mbeki', 'Castellan', 'Dunmore', 'Varga', 'Pruitt', 'Lindqvist', 'Abara', 'Tolliver', 'Marsh', 'Kowalski', 'Delacroix', 'Haines', 'Osei', 'Ferro', 'Blackwood', 'Yilmaz', 'Greer', 'Santoro', 'Voss', 'Akhtar', 'Mercer', 'Quill', 'Rowe', 'Tanaka', 'Underhill', 'Baptiste', 'Crane', 'Easton', 'Fenn', 'Gallo', 'Hoyt', 'Ibarra', 'Jessup', 'Keane']

const Talk := preload("res://scripts/people_talk.gd")
const SAY := {
	"greet": ['Morning.', 'Hey, boss.', 'Still breathing. You?', 'Good to see you in one piece.', 'Need something?', 'Quiet today. I don\'t trust it.'],
	"greet_cheerful": ['Look at this place! We\'re really doing it.', 'Beautiful day to not be eaten!', 'There you are! Sleep alright?'],
	"greet_gloomy": ['Another day. Hooray.', 'It won\'t last, you know. Nothing does.', 'What now.'],
	"greet_night": ['Can\'t sleep either?', 'Keep your voice down. They hear better at night.'],
	"stranger": ['Stay back. …You bitten?', 'I\'ve got nothing worth taking.', 'You got food? Then we can talk.', 'Haven\'t seen a living face in weeks.'],
	"joined": ['Alright. I\'m with you.', 'Lead the way.', 'Better than dying alone.', 'A roof and a meal. That\'s all I ask.'],
	"alarm": ['ZOMBIES! Inside the line!', 'They\'re here! Get to cover!', 'Dead ones — at the edge of town!', 'Ring the bell! RING THE BELL!'],
	"flee": ['Nope. Nope nope nope.', 'I\'m not dying today!', 'Run! RUN!', 'Get me out of here!'],
	"fight": ['Come on then!', 'Hold the line!', 'Not one step further!', 'Stay behind me!', 'Got one in my sights.'],
	"kill": ['That\'s one less.', 'Stay down.', 'Got it!', 'Rest now.'],
	"hurt": ['Agh — it got me!', 'I\'m hit!', 'Get it off me!'],
	"bitten": ['It broke the skin… oh no.', 'It\'s just a scratch. It\'s just a scratch.', 'Don\'t tell the others. Please.'],
	"fever": ['So cold…', 'Head\'s pounding. I just need to lie down.', 'If I turn… you do it. Promise me.'],
	"noammo": ['I\'m out!', 'Empty! Need rounds at the post!'],
	"hungry": ['My stomach thinks my throat\'s been cut.', 'We need food in the stores. Soon.', 'I\'d trade my boots for a hot meal.'],
	"thirsty": ['My mouth\'s like sandpaper.', 'Is there no clean water at all?'],
	"homeless": ['Where am I meant to sleep? The mud?', 'A bed. That\'s all. One bed.'],
	"farmer": ['Soil\'s good here.', 'These\'ll be ready in a few days.', 'Never thought I\'d miss weeding.', 'Rain would help.'],
	"cook": ['Stew\'s on. Don\'t ask what\'s in it.', 'Bring me vegetables and I\'ll work miracles.', 'Hot food changes everything.'],
	"guard": ['Nothing moving. For now.', 'I see everything from up here.', 'Tree line\'s clear.', 'Keep the post stocked and I\'ll keep them off you.'],
	"lumberjack": ['Timber!', 'Good straight pine, this.', 'My back will remember today.', 'Planks by sundown.'],
	"mechanic": ['Held together with spit and wire, this.', 'I can fix that.', 'Who built this wall? …Oh. Sorry.'],
	"medic": ['Keep that wound clean.', 'Let me look at that.', 'Rags boil into bandages. Bring me rags.', 'Bites I can slow. Not stop — not without serum.'],
	"idle": ['Give me something to do.', 'I\'ll tidy up around the hall.', 'Any work going?'],
	"eat": ['Mm. Almost like before.', 'Second helpings?', 'Best meal since… I can\'t remember.'],
	"chat": ['…and that was the last time I saw the sea.', 'You ever think they remember anything?', 'My mother had a recipe for that.', 'When the lights come back, first thing I\'m doing is a hot bath.', 'Did you hear the wolves last night?', 'I used to complain about traffic. Traffic!', 'Deal. But you owe me a favour.', 'Ha! No. No, really?', 'I had a dog. Before.', 'Do you think anywhere else made it?'],
	"chat_reply": ['Mm.', 'Ha!', 'You\'re not wrong.', 'Don\'t start.', 'Tell me about it.', 'Same.', 'I think about that too.'],
	"argue": ['You never listen.', 'Say that again.', 'Unbelievable.', 'I\'m done talking to you.'],
	"levelup": ['I\'m getting the hang of this.', 'Huh. That was easier than last week.', 'Practice. Who knew.'],
	"grief": ['They were my friend.', 'We should have been faster.', 'I can still hear it.'],
	"morning": ['Up and at it.', 'Coffee. I would kill for coffee.', 'Another day above ground.'],
	"bedtime": ['I\'m turning in.', 'Lock the doors.', 'Wake me if the world ends again.'],
	"rain": ['Lovely weather for it.', 'At least the tower\'s filling.'],
	"follow": ['Right behind you.', 'Lead on.', 'Watching your back.'],
	"wait": ['I\'ll hold here.', 'Don\'t be long.'],
}

static func xp_for(l: int) -> float: return 40.0 * l * (l + 1)

static func skill_level(xp: float) -> int:
	var l := 0
	while l < MAX_SKILL and xp >= xp_for(l + 1): l += 1
	return l

static func skill_progress(xp: float) -> float:
	var l := skill_level(xp)
	return 1.0 if l >= MAX_SKILL else (xp - xp_for(l)) / (xp_for(l + 1) - xp_for(l))

static func skill(id: String) -> Dictionary:
	for s in SKILLS:
		if s.id == id: return s
	return SKILLS[0]

static func trait_of(id: String) -> Dictionary:
	for t in TRAITS:
		if t.id == id: return t
	return TRAITS[0]

static func background(id: String) -> Dictionary:
	for b in BACKGROUNDS:
		if b.id == id: return b
	return BACKGROUNDS[15]

static func pick(rng: RandomNumberGenerator, a: Array): return a[rng.randi() % a.size()]
static func chance(rng: RandomNumberGenerator, p: float) -> bool: return rng.randf() < p

static func weighted(rng: RandomNumberGenerator, rows: Array):
	var sum := 0.0
	for r in rows: sum += float(r[1])
	var x := rng.randf() * sum
	for r in rows:
		x -= float(r[1])
		if x <= 0.0: return r[0]
	return rows[0][0]

const WOMEN := ['Elena', 'Priya', 'Hannah', 'Grace', 'Mei', 'Rosa', 'June', 'Ava', 'Nadia', 'Sienna', 'Ingrid', 'Lena', 'Tasha', 'Maggie', 'Yuki', 'Ruth', 'Fatima', 'Noor', 'Dolores', 'Bea', 'Carmen', 'Opal', 'Wren', 'Esther', 'Lucia', 'Kim', 'Ada', 'Tilly', 'Margo', 'Ines']
## which of the photographed people can play somebody of this name
static func sex_of(first: String) -> String:
	return "f" if first in WOMEN else "m"

static func make(rng: RandomNumberGenerator, taken: Array, day := 1) -> Dictionary:
	var bg: Dictionary = pick(rng, BACKGROUNDS)
	var age := rng.randi_range(18, 23) if bg.id == "student" else int(round(21.0 + pow(rng.randf(), 1.3) * 46.0))
	# traits: two, sometimes three, never contradictory
	var traits: Array = []
	var want := 3 if chance(rng, 0.3) else 2
	for _guard in 40:
		if traits.size() >= want: break
		var t: Dictionary = pick(rng, TRAITS)
		if t.id in traits or (t.get("rare", false) and not chance(rng, 0.25)): continue
		var clash := false
		for o in traits:
			if o in t.get("excl", []) or t.id in trait_of(o).get("excl", []): clash = true
		if clash or (age > 58 and t.id == "tough" and chance(rng, 0.6)): continue
		traits.append(t.id)
	# skills: what the old life taught, plus a little of everything else
	var xp := {}
	for s in SKILLS:
		var base := int(bg.skills.get(s.id, 0)) + (rng.randi_range(0, 2) if chance(rng, 0.35) else 0) + (1 if age > 45 and chance(rng, 0.3) else 0)
		xp[s.id] = round(xp_for(mini(8, base)) + rng.randf_range(0.0, 30.0))
	var loves: Array = bg.loves.duplicate()
	if loves.size() < 2 and chance(rng, 0.6):
		var s2: String = pick(rng, SKILLS).id
		if not s2 in loves: loves.append(s2)
	var hates: String = pick(rng, ["farmer", "cook", "guard", "lumberjack", "mechanic", "medic"]) if chance(rng, 0.4) else ""
	if hates != "" and JOB_SKILL[hates] in loves: hates = ""
	if "coward" in traits and chance(rng, 0.6): hates = "guard"
	# looks follow the life
	var hair: int = pick(rng, HAIR)
	if chance(rng, 1.0 if age > 60 else (0.5 if age > 46 else 0.0)): hair = pick(rng, GREY)
	var hair_style: int = weighted(rng, [[0, 5.0], [2, 3.0], [4, 3.0], [5, 2.0], [1, 2.0 if age > 40 else 0.5], [3, 1.0]])
	if chance(rng, float(bg.get("hat", 0.0))): hair_style = 3
	var heavy := 0.12 if "glutton" in traits else (-0.07 if "frugal" in traits else 0.0)
	var look := {
		"skin": pick(rng, SKIN), "hair": hair, "hairStyle": hair_style,
		"shirt": pick(rng, bg.shirt) if chance(rng, 0.7) else pick(rng, SHIRTS), "pants": pick(rng, PANTS),
		"build": clampf(rng.randf_range(0.9, 1.12) + heavy + (0.06 if "tough" in traits else 0.0) - (0.06 if "frail" in traits else 0.0), 0.85, 1.25),
		"height": rng.randf_range(0.92, 1.08) - (0.02 if age > 62 else 0.0)}
	if DRESS.has(bg.id) and chance(rng, 0.75):
		var dress: Array = DRESS[bg.id]
		look.outfit = dress[0]
		if not dress[1].is_empty(): look.jacket = pick(rng, dress[1])
		look.gear = dress[2]
	var owl := "nightowl" in traits; var lark := "earlybird" in traits
	var first: String = pick(rng, FIRST)
	for _i in 30:
		if not first in taken: break
		first = pick(rng, FIRST)
	look.sex = sex_of(first); look.age = age
	return {"first": first, "last": pick(rng, LAST), "age": age, "bg": bg.id, "traits": traits, "loves": loves, "hates": hates, "xp": xp, "bonus_xp": 0.0, "look": look,
		"wake": (7.6 if owl else (5.2 if lark else 6.3)) + rng.randf_range(-0.3, 0.5), "bed": (23.6 if owl else (21.2 if lark else 22.2)) + rng.randf_range(-0.4, 0.4),
		"kills": 0, "days_here": 0, "joined_day": day, "harvests": 0, "meals": 0, "repairs": 0, "healed": 0, "runs": 0, "wounds": 0,
		"thoughts": [], "bonds": {}}

static func has(p: Dictionary, t: String) -> bool: return t in p.traits
static func lvl(p: Dictionary, s: String) -> int: return skill_level(float(p.xp.get(s, 0.0)))
static func total_xp(p: Dictionary) -> float:
	var a := float(p.bonus_xp)
	for k in p.xp: a += float(p.xp[k])
	return a
static func level(p: Dictionary) -> int: return 1 + int(floor(sqrt(maxf(0.0, total_xp(p)) / 150.0)))
static func level_progress(p: Dictionary) -> float:
	var l := level(p); var a := 150.0 * (l - 1) * (l - 1); var b := 150.0 * l * l
	return clampf((total_xp(p) - a) / (b - a), 0.0, 1.0)
static func rank(l: int) -> String:
	for r in RANKS:
		if l >= r[0]: return r[1]
	return "Newcomer"
static func max_hp(p: Dictionary) -> float:
	return round(100.0 + (30.0 if has(p, "tough") else (-20.0 if has(p, "frail") else 0.0)) + (level(p) - 1) * 3.0 - (8.0 if int(p.age) > 62 else 0.0))

## how much gets done in a shift: skill, temperament, mood
static func work_rate(p: Dictionary, s: String, happy: float) -> float:
	return (0.55 + lvl(p, s) * 0.12) * (1.25 if has(p, "hardworker") else (0.8 if has(p, "lazy") else 1.0)) * (0.75 + happy / 200.0) * (1.0 + (level(p) - 1) * 0.01)

## how well a job suits them
static func job_score(p: Dictionary, j: String) -> float:
	var s: String = JOB_SKILL[j]
	var v := lvl(p, s) * 2.0 + (3.0 if s in p.loves else 0.0) - (6.0 if p.hates == j else 0.0)
	if j == "guard": v += (3.0 if has(p, "brave") else 0.0) - (8.0 if has(p, "coward") else 0.0) + (2.0 if has(p, "deadeye") else 0.0) + (1.0 if has(p, "nightowl") else 0.0)
	if j == "farmer" and has(p, "greenthumb"): v += 3.0
	return v

## add experience; returns the new level if the skill went up, else 0
static func gain(p: Dictionary, s: String, amount: float) -> int:
	var before := lvl(p, s)
	p.xp[s] = float(p.xp.get(s, 0.0)) + amount * (1.4 if has(p, "quick") else (0.75 if has(p, "slow") else 1.0)) * (1.5 if s in p.loves else 1.0) * (1.1 if int(p.age) < 26 else (0.9 if int(p.age) > 60 else 1.0))
	var after := lvl(p, s)
	return after if after > before else 0

static func think(p: Dictionary, now: float, id: String, text: String, v: float, hours: float) -> void:
	for t in p.thoughts:
		if t.id == id:
			t.text = text; t.v = v; t.until = now + hours * 60.0
			return
	p.thoughts.append({"id": id, "text": text, "v": v, "until": now + hours * 60.0})

static func prune(p: Dictionary, now: float) -> void:
	for i in range(p.thoughts.size() - 1, -1, -1):
		if float(p.thoughts[i].until) <= now: p.thoughts.remove_at(i)

static func mood_sum(p: Dictionary) -> float:
	var a := 0.0
	for t in p.thoughts: a += float(t.v)
	return a

static func bio(p: Dictionary) -> String:
	var b := background(p.bg)
	return "%d, %s. %s %s." % [int(p.age), String(b.name).to_lower(), p.first, b.bio]

static func line(rng: RandomNumberGenerator, kind: String, p = null) -> String:
	if p is Dictionary:
		for t in p.traits:
			if (SAY.has(kind + "_" + t) or Talk.SAY.has(kind + "_" + t)) and chance(rng, 0.5): return pick(rng, lines(kind + "_" + t))
	var l := lines(kind)
	return pick(rng, l if not l.is_empty() else lines("greet"))

## everything there is to say of one kind
static func lines(kind: String) -> Array:
	return (SAY.get(kind, []) as Array) + (Talk.SAY.get(kind, []) as Array)
