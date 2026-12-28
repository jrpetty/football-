extends RefCounted
## What the settlement is made of: the town buildings (what they cost, what they do, where they are solid and where
## people stand in and around them) and the road from Camp to City. Numbers are the web game's (src/town/town.ts,
## src/factory/defs.ts) except where they asked for factory goods nothing in this version can make — those costs
## and requirements are marked "(port)" and use what can be looted, felled, mined or crafted.

const TILE := 2.0

## Local frames: origin at the middle of the footprint on the ground, the front faces +Z, metres.
##   foot    tiles (2 m) along x and z                       parts  solid boxes [x0, y0, z0, x1, y1, z1]
##   slots   places people use. kind: "door" (they go inside), "work", "eat", "perch" (up a ladder)
##           way = the points walked from the approach point (first) to the spot (last); yaw = which way they face
##   keep    points in front that must stay clear for the building to be of use
const TYPES := {
	"hub": {"name": "Settlement Hall", "model": "town/hub", "foot": [3, 3], "level": 0, "hp": 1500.0, "height": 5.0, "beds": 2, "heat": 0.0, "deck": 0.0,
		"cost": {"plank": 10, "nails": 20, "scrap_metal": 8},
		"desc": "The heart of your town. Found the settlement here, bring supplies to grow it, and see to everyone who lives in it. Sleeps two.",
		"parts": [[-2.4, 0, -2.9, 2.4, 5.0, 0.46], [2.3, 0, -2.12, 2.95, 5.0, -1.28], [-2.32, 0, 0.46, 2.32, 0.5, 1.62],
			[-0.7, 0, 1.62, 0.7, 0.5, 1.88], [-0.7, 0, 1.88, 0.7, 0.335, 2.13], [-0.7, 0, 2.13, 0.7, 0.17, 2.38],
			[-2.32, 0.5, 1.42, -0.68, 1.46, 1.58], [0.68, 0.5, 1.42, 2.32, 1.46, 1.58], [-2.3, 0.5, 0.46, -2.2, 1.46, 1.5], [2.2, 0.5, 0.46, 2.3, 1.46, 1.5],
			[-0.83, 0.5, 1.42, -0.67, 2.7, 1.58], [0.67, 0.5, 1.42, 0.83, 2.7, 1.58],
			[-2.1, 0.5, 0.55, -0.9, 0.98, 0.93], [1.5, 0.5, 0.5, 2.0, 0.94, 1.0],
			[-1.78, 0, 1.99, -0.92, 0.5, 2.85], [0.64, 0, 2.42, 1.76, 2.0, 2.78], [-2.72, 0, 0.95, -2.52, 2.6, 1.15], [2.42, 0, 2.42, 2.78, 6.5, 2.78]],
		"slots": [{"kind": "door", "way": [[0.0, 3.5], [0.0, 2.3], [0.0, 0.84]], "yaw": PI}], "fire": [-1.35, 0.12, 2.42]},
	"shelter_house": {"name": "Shelter House", "model": "town/shelter_house", "foot": [2, 2], "level": 0, "hp": 700.0, "height": 4.0, "beds": 4, "heat": 0.0, "deck": 0.0,
		"cost": {"plank": 16, "nails": 24, "scrap_metal": 4},
		"desc": "A patched-together home for 4 residents. People without a bed are miserable, and nobody new moves in without one.",
		"parts": [[-1.6, 0, -1.82, 1.6, 3.6, 1.08], [-1.92, 0, -1.55, -1.58, 0.75, 0.6], [1.46, 0, 0.48, 1.94, 1.0, 0.96], [-1.56, 0, 1.08, 1.56, 0.42, 1.77],
			[-1.05, 0, 1.77, -0.05, 0.24, 1.95], [-1.26, 0.42, 1.6, -1.14, 2.3, 1.72], [0.06, 0.42, 1.6, 0.18, 2.3, 1.72]],
		"slots": [{"kind": "door", "way": [[-0.55, 2.5], [-0.55, 1.42]], "yaw": PI}]},
	"bunkhouse": {"name": "Bunkhouse", "model": "town/bunkhouse", "foot": [3, 3], "level": 3, "hp": 1600.0, "height": 6.0, "beds": 10, "heat": 0.0, "deck": 0.0,
		"cost": {"plank": 40, "nails": 60, "stone": 40, "sheet_metal": 8},        # (port) was concrete 30, iron plate 16, plank 20, glass 6
		"desc": "A two-storey dormitory for 10 residents.",
		"parts": [[-2.9, 0, -2.95, 1.85, 5.7, 1.62], [1.85, 0, -2.6, 2.92, 3.6, 2.88], [-2.75, 0, 1.62, -1.25, 0.95, 2.02], [0.45, 0, 1.62, 0.6, 2.4, 1.8], [1.55, 0, 1.62, 1.7, 2.4, 1.8],
			[-2.67, 0, 2.48, 1.13, 2.0, 2.62]],
		"slots": [{"kind": "door", "way": [[1.49, 3.45], [1.49, 2.16], [-0.22, 2.16], [-0.22, 1.98]], "yaw": PI}]},
	"mess_hall": {"name": "Mess Hall", "model": "town/mess_hall", "foot": [3, 3], "level": 1, "hp": 900.0, "height": 4.0, "job": "cook", "posts": 1, "amenity": 8, "heat": 1.0, "deck": 0.24, "store": 300.0,
		"cost": {"plank": 24, "nails": 30, "stone": 12, "scrap_metal": 6},
		"desc": "A cook turns the ingredients in your stores into hot meals. Everyone eats here in the evening; hot food keeps them happy.",
		"parts": [[-2.8, 0, -2.78, 2.8, 0.3, 1.93], [-2.72, 0.3, -2.9, 2.72, 2.9, -2.62], [-2.74, 0.3, -2.62, -2.52, 1.3, -0.45], [2.52, 0.3, -2.62, 2.74, 1.3, -0.45],
			[-2.64, 0.3, -0.49, -2.46, 2.75, -0.31], [2.46, 0.3, -0.49, 2.64, 2.75, -0.31], [-2.64, 0.3, 1.71, -2.46, 2.75, 1.89], [2.46, 0.3, 1.71, 2.64, 2.75, 1.89],
			[-2.5, 0.3, -2.67, -1.0, 1.35, -1.77], [-0.85, 0.3, -2.64, 1.25, 1.25, -2.02], [1.42, 0.3, -2.6, 2.5, 1.15, -1.15], [-2.5, 0.3, -1.65, -1.95, 0.8, -1.18],
			[-1.46, 0.3, -1.45, -0.64, 1.1, 1.3], [0.84, 0.3, -1.45, 1.66, 1.1, 1.3],
			[-1.88, 0.3, -1.4, -1.58, 0.78, 1.3], [-0.52, 0.3, -1.4, -0.22, 0.78, 1.3], [0.42, 0.3, -1.4, 0.72, 0.78, 1.3], [1.78, 0.3, -1.4, 2.08, 0.78, 1.3],
			[-2.36, 0, 2.74, -2.24, 2.3, 2.86], [2.24, 0, 2.74, 2.36, 2.3, 2.86]],
		"slots": [{"kind": "work", "way": [[0.1, 3.5], [0.1, 2.3], [0.1, 1.6], [0.1, -1.7]], "yaw": PI},
			{"kind": "eat", "way": [[-1.05, 3.5], [-1.05, 2.3], [-1.05, 1.62]], "yaw": PI}, {"kind": "eat", "way": [[1.25, 3.5], [1.25, 2.3], [1.25, 1.62]], "yaw": PI},
			{"kind": "eat", "way": [[-1.9, 3.5], [-1.9, 2.3], [-1.9, 1.62]], "yaw": PI}, {"kind": "eat", "way": [[2.0, 3.5], [1.95, 2.3], [2.05, 1.62]], "yaw": PI}]},
	"water_tower": {"name": "Water Tower", "model": "town/water_tower", "foot": [2, 2], "level": 1, "hp": 800.0, "height": 7.0, "amenity": 4, "heat": 0.0, "deck": 0.0,
		"cost": {"plank": 20, "nails": 20, "scrap_metal": 10, "rope": 2},
		"desc": "Holds 400 litres and fills from the rain. Each resident drinks 4 a day; fill your own bottles at the tap.",
		"parts": [[-1.8, 0, -1.8, 1.8, 7.0, 1.9]], "slots": []},
	"guard_post": {"name": "Guard Post", "model": "town/guard_post", "foot": [1, 1], "level": 0, "hp": 600.0, "height": 4.5, "job": "guard", "posts": 1, "heat": 0.0, "deck": 0.0, "store": 25.0,
		"cost": {"plank": 8, "nails": 10, "rag": 4},
		"desc": "A sandbagged lookout. A resident stands watch up here and shoots what comes near. Keep 9mm or rifle rounds inside. The ladder is at the back.",
		"parts": [[-0.95, 0, -0.95, 0.95, 2.85, 0.95]],
		"slots": [{"kind": "perch", "way": [[0.0, -1.9], [0.0, -1.3]], "top": 2.2, "yaw": 0.0}]},
	"lumber_yard": {"name": "Lumber Yard", "model": "town/lumber_yard", "foot": [3, 3], "level": 1, "hp": 700.0, "height": 4.0, "job": "lumberjack", "posts": 2, "heat": 1.0, "deck": 0.0, "store": 300.0,
		"cost": {"plank": 10, "nails": 12, "scrap_metal": 6},
		"desc": "Two lumberjacks fell the trees around town and saw them into planks. Logs and planks pile up inside.",
		"parts": [[-2.86, 0, -2.92, 0.95, 1.5, -2.7], [-2.86, 0, -0.38, -2.7, 3.1, -0.22], [-1.03, 0, -0.38, -0.87, 3.1, -0.22], [0.87, 0, -0.38, 1.03, 3.1, -0.22], [2.7, 0, -0.38, 2.86, 3.1, -0.22],
			[2.7, 0, -2.86, 2.86, 2.5, -2.7], [-1.7, 0, -1.95, 1.0, 1.05, -0.96], [1.35, 0, -2.7, 2.66, 0.65, -0.42], [0.62, 0, 1.45, 2.9, 0.5, 2.47],
			[-2.93, 0, 0.83, -0.42, 0.95, 2.47], [0.06, 0, 1.27, 0.64, 0.5, 1.84], [0.82, 0, 0.2, 2.68, 1.1, 0.88]],
		"slots": [{"kind": "work", "way": [[-3.5, 0.3], [-0.35, 0.3], [-0.35, -0.58]], "yaw": PI}, {"kind": "work", "way": [[-3.5, 0.3], [0.3, 0.3], [0.32, 0.78]], "yaw": 0.0}]},
	"workshop": {"name": "Repair Shop", "model": "town/workshop", "foot": [3, 3], "level": 2, "hp": 900.0, "height": 4.0, "job": "mechanic", "posts": 1, "amenity": 2, "heat": 1.0, "deck": 0.08,
		"cost": {"plank": 12, "nails": 20, "sheet_metal": 3, "scrap_metal": 10},       # (port) was iron plate 10, plank 12, scrap 10
		"desc": "A mechanic patches up damaged walls, doors and buildings around town.",
		"parts": [[-2.93, 0, -2.93, 2.93, 0.12, 2.93], [-2.95, 0.12, -2.93, -2.68, 3.2, 1.45], [2.68, 0.12, -2.93, 2.95, 3.2, 1.45], [-2.9, 0.12, -2.93, 2.9, 2.8, -2.68],
			[-2.42, 0.12, -2.72, 0.65, 1.12, -2.02], [0.85, 0.12, -2.7, 1.6, 1.6, -2.3], [1.75, 0.12, -2.6, 2.45, 0.85, -1.75], [-1.62, 0.12, -0.92, -0.94, 1.1, -0.28],
			[0.88, 0.12, -1.1, 1.72, 0.96, -0.4], [-2.75, 0.12, 1.5, -1.85, 0.8, 2.4], [-1.88, 0.12, 1.92, -1.32, 0.98, 2.48], [1.0, 0.12, 1.48, 2.85, 0.95, 2.78]],
		"slots": [{"kind": "work", "way": [[-0.1, 3.5], [-0.1, 0.6], [-0.1, -1.66]], "yaw": PI}]},
	"lab": {"name": "Clinic", "model": "machines/lab", "foot": [3, 3], "level": 2, "hp": 800.0, "height": 4.5, "job": "medic", "posts": 1, "amenity": 6, "heat": 1.0, "deck": 0.0, "store": 40.0,
		"cost": {"plank": 16, "nails": 24, "sheet_metal": 4, "electronics": 6, "rag": 8},       # (port) was modular frame 6, circuit 20, steel 20
		"desc": "A medic heals residents here and boils rags into bandages. With antibiotics and infected tissue in the cabinet, a good one can brew the serum that stops a bite.",
		"parts": [[-2.97, 0, -2.97, 2.97, 4.0, 2.97]],
		"slots": [{"kind": "door", "way": [[-3.9, 0.75], [-3.4, 0.75]], "yaw": PI / 2.0}, {"kind": "work", "way": [[-0.6, 3.9], [-1.1, 3.42]], "yaw": PI}]},
	"storage": {"name": "Storage Shed", "model": "machines/storage", "foot": [1, 1], "level": 1, "hp": 500.0, "height": 2.0, "heat": 0.0, "deck": 0.0, "store": 200.0,
		"cost": {"scrap_metal": 6, "plank": 4},
		"desc": "Holds 200 kg. Residents eat from it, haulers fill it.",
		"parts": [[-0.97, 0, -0.98, 0.97, 2.3, 0.98]], "slots": []},
	"radio_tower": {"name": "Radio Tower", "model": "machines/radio_tower", "foot": [2, 2], "level": 4, "hp": 800.0, "height": 25.0, "amenity": 2, "heat": 1.0, "deck": 0.0,
		"cost": {"scrap_metal": 30, "sheet_metal": 10, "electronics": 12, "rope": 4},       # (port) was reinforced plate 10, circuit 10, cable 20, radio parts 2
		"desc": "Calls out across the valley: more people find their way to you every morning.",
		"parts": [[-1.95, 0, -1.95, 1.95, 12.0, 1.95]], "slots": []},
}
const ORDER := ["hub", "shelter_house", "guard_post", "storage", "mess_hall", "water_tower", "lumber_yard", "workshop", "lab", "bunkhouse", "radio_tower"]

const TOWER_MAX := 400.0

const LEVEL_NAMES := ["Camp", "Outpost", "Settlement", "Village", "Town", "Stronghold", "Beacon", "City"]
## What each next level asks for and what it brings. Requirements are the web game's; power and the town grid are
## not part of this version, so (port) the water and defence asked for grow instead, and the supplies are things
## that can be had here.
const LEVELS := [
	{"name": "Outpost", "desc": "Get people under a roof. Win a survivor over with food, and give them a bed.",
		"req": {"residents": 1, "beds": 4}, "cost": {"plank": 30, "nails": 60, "scrap_metal": 20, "electronics": 6},
		"gift": {"canned_beans": 6, "water_bottle": 8, "ammo_9mm": 24}, "gift_text": "neighbours from down the valley left a crate of food, water and rounds"},
	{"name": "Settlement", "desc": "Feed people properly. Newcomers arrive each morning when there are free beds and food in store.",
		"req": {"residents": 3, "beds": 6, "food": 20}, "cost": {"log": 20, "stone": 40, "scrap_metal": 30, "sheet_metal": 4},
		"gift": {"bandage": 6, "antibiotics": 2, "ammo_9mm": 30}, "gift_text": "a travelling medic traded you dressings, antibiotics and rounds"},
	{"name": "Village", "desc": "Defend what you have built. Guards and watchtowers let people sleep at night.",
		"req": {"residents": 6, "defence": 4, "happiness": 50}, "cost": {"plank": 80, "nails": 120, "stone": 60, "sheet_metal": 10},
		"gift": {"ammo_9mm": 60, "ammo_rifle": 20, "serum": 1}, "gift_text": "an army cache turned up: rounds, and one dose of serum"},
	{"name": "Town", "desc": "Clean water for everyone, and room to grow. Then reach out by radio to bring more people in.",
		"req": {"residents": 10, "water": 20, "happiness": 55}, "cost": {"plank": 120, "stone": 100, "sheet_metal": 14, "electronics": 16, "rope": 10},
		"gift": {"canned_soup": 20, "ammo_9mm": 60, "serum": 1}, "gift_text": "a convoy stopped to trade: tinned food, rounds and a dose of serum"},
	{"name": "Stronghold", "desc": "Full stores and a strong watch. Lay in what a long siege would take.",
		"req": {"residents": 14, "food": 60, "defence": 6}, "cost": {"log": 60, "iron_ore": 60, "coal": 40, "sheet_metal": 20},
		"gift": {"ammo_rifle": 60, "ammo_9mm": 90, "antibiotics": 4}, "gift_text": "word of your walls brought traders with rounds and antibiotics"},
	{"name": "Beacon", "desc": "Light the valley up. Let everyone still out there see that somebody made it.",
		"req": {"residents": 17, "happiness": 60, "defence": 8}, "cost": {"electronics": 40, "scrap_metal": 80, "battery": 12, "plank": 60},
		"gift": {"serum": 3, "ammo_9mm": 120}, "gift_text": "a doctor from over the ridge sent three doses of serum"},
	{"name": "City", "desc": "Twenty souls, full stores and walls that hold. The valley has a city again. Now keep it alive.",
		"req": {"residents": 20, "food": 80, "water": 40, "happiness": 65, "defence": 10}, "cost": {"stone": 200, "plank": 200, "sheet_metal": 40, "rag": 60},
		"gift": {"serum": 5, "ammo_rifle": 120}, "gift_text": "every camp in the valley sent something to mark the day"},
]

const JOB_INFO := {
	"idle": {"name": "Hauler", "icon": "ui_hand", "desc": "Carries goods between the hall, the yard and the stores, and helps where they can."},
	"farmer": {"name": "Farmer", "icon": "skill_farming", "desc": "Tends the farm plots: waters, harvests and replants. Crops go to storage."},
	"cook": {"name": "Cook", "icon": "skill_cooking", "desc": "Cooks hot meals at the mess hall from the ingredients in your stores."},
	"guard": {"name": "Guard", "icon": "skill_firearms", "desc": "Mans a guard post and shoots the dead. Keep ammunition in the post."},
	"lumberjack": {"name": "Lumberjack", "icon": "item_axe", "desc": "Fells trees and saws planks at the lumber yard."},
	"mechanic": {"name": "Mechanic", "icon": "skill_engineering", "desc": "Repairs damaged walls, doors and buildings around town."},
	"medic": {"name": "Medic", "icon": "skill_firstaid", "desc": "Treats the sick and wounded at the clinic; makes bandages from rags."},
}
const JOBS := ["idle", "farmer", "cook", "guard", "lumberjack", "mechanic", "medic"]

## a point or box of a building's own frame in the world, for a building turned `rot` quarter turns
static func turn(x: float, z: float, rot: int) -> Vector2:
	match rot & 3:
		1: return Vector2(z, -x)
		2: return Vector2(-x, -z)
		3: return Vector2(-z, x)
	return Vector2(x, z)

static func half(type: String, rot: int) -> Vector2:
	var f: Array = TYPES[type].foot
	return Vector2(float(f[0]), float(f[1])) if rot % 2 == 0 else Vector2(float(f[1]), float(f[0]))
