extends RefCounted
## The industry's tables: every machine, what it stands on, where goods go in and out, what of it is solid, how loud it
## is, what it can make, and the five steps that open it all up. Costs, times and power come from the web game's numbers
## (data/factory.json) unless a machine carries its own here; auto numbers are kW.
##
## Local space of a machine: x right, y up, z forward (the way goods come out), origin on the ground at its middle.
## `size` is in 2 m tiles (across, along). `in` / `out` are tile columns on the back / front edge.
## `solid` boxes are [x0, y0, z0, x1, y1, z1] and follow the model; whatever starts at 0 goes on down to the ground.

const PORT_H := 0.78                  # where goods ride: above a machine's own floor, and above the ground on a line
const TICK := 0.1

const TYPES := {
	"rig": {"web": "miner", "name": "Drop-Hammer Rig", "group": "dig", "size": [3, 3], "out": [1], "step": 0, "noise": 52.0, "loop": "rig", "wire": [-1.25, 2.3, -2.5], "wear": 1.0,
		"cost": {"scrap_metal": 12, "electronics": 3, "nails": 20, "plank": 6}, "rate": 0.5, "smoke": [1.09, 3.42, -1.93],
		"desc": "Lifts half a ton of steel and lets it fall, all day long. Stands over a deposit and breaks it out of the ground.",
		"solid": [[-1.72, 0, -1.6, 1.72, 1.12, 1.72], [-1.55, 0, -2.86, 1.55, 1.55, -1.6], [-0.5, 0, 1.72, 0.5, 0.95, 2.98], [-1.75, 1.1, -1.75, -1.35, 6.2, -1.35], [1.35, 1.1, -1.75, 1.75, 6.2, -1.35], [-1.75, 1.1, 1.35, -1.35, 6.2, 1.75], [1.35, 1.1, 1.35, 1.75, 6.2, 1.75]]},
	"beam_rig": {"web": "miner2", "name": "Walking-Beam Rig", "group": "dig", "size": [3, 3], "out": [1], "step": 4, "noise": 68.0, "loop": "beam", "wire": [-1.9, 2.6, -2.5], "wear": 1.0, "rate": 1.0, "smoke": [1.58, 3.38, -2.08],
		"desc": "The old way of sinking wells, built big: a timber beam rocks on its post and drops a ton of drill string through the rock. Twice the ore of a drop hammer.",
		"solid": [[-2.4, 0, -2.9, 2.4, 1.75, -1.3], [-1.75, 0, -1.3, 1.75, 1.12, 1.72], [-0.5, 0, 1.72, 0.5, 0.95, 2.98], [-0.45, 1.1, -1.3, 0.45, 5.4, -0.5]]},
	"cupola": {"web": "smelter", "more": ["foundry"], "name": "Cupola Furnace", "group": "make", "size": [3, 3], "in": [1], "out": [1], "step": 1, "noise": 24.0, "loop": "furnace", "wire": [2.05, 1.7, -0.5], "wear": 0.8, "smoke": [0.0, 6.4, -0.35], "recipe": "smelt_iron",
		"desc": "Brick, an oil drum and a blower. Ore goes in at the back, metal runs out into the moulds at the front.",
		"solid": [[-1.05, 0, -1.4, 1.05, 5.3, 0.7], [1.05, 0, -1.3, 2.5, 1.5, 0.35], [-2.5, 0, -1.7, -1.05, 1.0, 0.4], [-0.95, 0, 0.7, 0.95, 0.85, 2.98], [-0.5, 0, -2.98, 0.5, 1.15, -1.4]]},
	"press": {"web": "constructor", "name": "Stamping Press", "group": "make", "size": [3, 3], "in": [1], "out": [1], "step": 2, "noise": 38.0, "loop": "press", "wire": [1.75, 2.9, -1.0], "wear": 1.0, "recipe": "iron_plate",
		"desc": "One flywheel, one ram, a rack of dies. Plate, rod, bolts, nails, wire, sheet and concrete block, one kind at a time.",
		"solid": [[-1.15, 0, -1.3, 1.15, 3.55, 1.05], [1.15, 0, -1.5, 2.45, 1.5, 0.5], [-2.45, 0, -1.4, -1.15, 1.75, 0.9], [-0.5, 0, 1.05, 0.5, 0.95, 2.98], [-0.5, 0, -2.98, 0.5, 0.95, -1.3]]},
	"bench": {"web": "assembler", "more": ["lab"], "name": "Assembly Bench", "group": "make", "size": [3, 3], "in": [0, 2], "out": [1], "step": 3, "draw": 10.0, "noise": 17.0, "loop": "bench", "wire": [-2.35, 2.75, -1.0], "wear": 0.7, "recipe": "reinforced_plate",
		"desc": "Two feeds, a turntable and a pair of arms off a car plant. Riveted plate, rotors, circuits, ammunition, medicine.",
		"solid": [[-2.7, 0, -1.7, 2.7, 1.0, 1.35], [-2.5, 1.0, -1.7, 2.5, 2.8, -1.2], [-0.5, 0, 1.35, 0.5, 0.95, 2.98], [-2.5, 0, -2.98, -1.5, 0.95, -1.7], [1.5, 0, -2.98, 2.5, 0.95, -1.7]]},
	"belt": {"web": "belt", "name": "Conveyor", "group": "move", "size": [1, 1], "in": [0], "out": [0], "step": 1, "speed": 0.5,
		"desc": "Farm and quarry rollers on timber legs. Click where it starts, click where it ends; it follows the ground. Sixty things a minute."},
	"belt2": {"web": "belt2", "name": "Fast Conveyor", "group": "move", "size": [1, 1], "in": [0], "out": [0], "step": 4, "speed": 1.0,
		"desc": "The same line with a steel bed and a geared drum: a hundred and twenty a minute."},
	"splitter": {"web": "splitter", "name": "Splitter Table", "group": "move", "size": [1, 1], "in": [0], "out": [0], "step": 2,
		"desc": "A turntable that sends goods ahead, left and right in turn.", "solid": [[-0.72, 0, -0.72, 0.72, 0.95, 0.72]]},
	"merger": {"web": "merger", "name": "Joining Table", "group": "move", "size": [1, 1], "in": [0], "out": [0], "step": 2,
		"desc": "Takes goods from behind and both sides and sends them on down one line.", "solid": [[-0.72, 0, -0.72, 0.72, 0.95, 0.72]]},
	"bin": {"web": "storage", "name": "Hopper Bin", "group": "move", "size": [1, 1], "in": [0], "out": [0], "step": 0, "store": 200.0,
		"desc": "Holds 200 kg. Fill it by hand or by belt; it feeds whatever line leaves its front.", "solid": [[-0.86, 0, -0.86, 0.86, 1.95, 0.86]]},
	"depot": {"web": "", "name": "Town Hoist", "group": "move", "size": [1, 1], "in": [0], "out": [], "step": 3, "hp": 400.0, "cost": {"plank": 8, "scrap_metal": 8, "rope": 1, "nails": 12},
		"desc": "Whatever a belt brings here is carted off to the settlement's sheds and crates. Stand it within reach of the hall.", "solid": [[-0.86, 0, -0.86, 0.86, 1.3, 0.86], [-0.76, 1.3, -0.74, -0.48, 3.6, -0.46]]},
	"generator": {"web": "", "name": "Petrol Generator", "group": "power", "size": [1, 1], "step": 0, "supply": 8.0, "hp": 250.0, "noise": 34.0, "loop": "petrol", "fuels": ["gas_can"], "store": 30.0, "wire": [-0.42, 0.98, 0.3], "smoke": [0.66, 0.70, 0.28], "wear": 0.5,
		"cost": {"scrap_metal": 10, "electronics": 4, "wire": 6}, "desc": "8 kW. A can of petrol lasts most of a day. Loud: the dead hear it.",
		"solid": [[-0.66, 0, -0.46, 0.66, 0.98, 0.46]]},
	"boiler": {"web": "coal_gen", "name": "Steam Engine", "group": "power", "size": [3, 3], "in": [1], "out": [], "step": 2, "supply": 30.0, "hp": 900.0, "noise": 40.0, "loop": "steam", "fuels": ["log", "plank", "leaves", "coal", "charcoal"], "store": 80.0, "wire": [2.2, 2.2, 1.6], "smoke": [0.0, 6.0, 1.55], "wear": 0.8,
		"cost": {"scrap_metal": 16, "stone": 10, "iron_ingot": 12, "copper_ingot": 6}, "desc": "30 kW from a farm boiler. Burns wood or coal, by hand or by belt at the back.",
		"solid": [[-0.85, 0, -1.75, 0.85, 2.55, 2.1], [0.85, 0, -1.2, 2.7, 1.75, 2.3], [-0.5, 0, -2.98, 0.5, 1.05, -1.75]]},
	"windmill": {"web": "", "name": "Alternator Windmill", "group": "power", "size": [1, 1], "step": 3, "supply": 9.0, "hp": 300.0, "noise": 0.0, "loop": "wind", "wire": [0.25, 2.6, 0.0], "wear": 0.4,
		"cost": {"scrap_metal": 12, "plank": 8, "wire": 12, "rotor": 1}, "desc": "Up to 9 kW when it blows. Three hand-cut blades and an alternator off a truck. Silent as such things go.",
		"solid": [[-0.62, 0, -0.62, 0.62, 2.2, 0.62]]},
	"solar": {"web": "solar", "name": "Salvaged Solar", "group": "power", "size": [2, 2], "step": 3, "supply": 8.0, "noise": 0.0, "wire": [1.5, 0.9, -1.3], "wear": 0.0,
		"desc": "Up to 8 kW by day, less under cloud, nothing at night. Panels off a farmhouse roof.", "solid": [[-1.75, 0, -1.35, 1.75, 2.1, 1.35]]},
	"battery": {"web": "battery", "name": "Battery Bank", "group": "power", "size": [1, 1], "step": 3, "noise": 0.0, "wire": [0.0, 1.75, -0.3], "cap": 4000.0, "wear": 0.0,
		"cost": {"iron_plate": 8, "wire": 30, "cable": 6}, "desc": "Two shelves of truck batteries. Takes what is spare and gives it back when the lights would dim.", "solid": [[-0.78, 0, -0.5, 0.78, 2.1, 0.5]]},
	"pole": {"web": "power_pole", "name": "Power Pole", "group": "power", "size": [1, 1], "step": 0, "noise": 0.0, "wire": [0.0, 5.75, 0.0],
		"desc": "Strings wire to machines within 10 m and to other poles within 16 m. Nothing runs without one.", "solid": [[-0.17, 0, -0.17, 0.17, 6.0, 0.17]]},
	"floodlight": {"web": "floodlight", "name": "Floodlight", "group": "defend", "size": [1, 1], "step": 0, "draw": 1.0, "noise": 0.0, "wire": [0.0, 4.9, 0.0], "wear": 0.0,
		"desc": "Work light on a mast. Comes on by itself at dusk; you see them coming.", "solid": [[-0.3, 0, -0.3, 0.3, 4.6, 0.3]]},
	"fence": {"web": "electric_fence", "name": "Electric Fence", "group": "defend", "size": [1, 1], "step": 2, "draw": 0.4, "noise": 0.0, "wire": [0.95, 1.95, 0.0], "wear": 0.0,
		"desc": "Bare wire on insulators. Whatever leans on it regrets it, for as long as there is power.", "solid": [[-1.0, 0, -0.1, 1.0, 1.95, 0.1]]},
	"turret": {"web": "turret", "name": "Sentry Rifle", "group": "defend", "size": [1, 1], "in": [0], "out": [], "step": 3, "draw": 1.5, "noise": 0.0, "store": 30.0, "wire": [0.35, 1.0, -0.35], "wear": 0.3,
		"cost": {"rifle": 1, "iron_plate": 8, "wire": 10, "electronics": 4}, "desc": "A hunting rifle on a powered swivel. Finds its own targets within 28 m. Feed it rounds by hand or belt. Very loud.",
		"solid": [[-0.62, 0, -0.62, 0.62, 1.3, 0.62]]},
}
const ORDER := ["rig", "beam_rig", "cupola", "press", "bench", "belt", "belt2", "splitter", "merger", "bin", "depot", "generator", "boiler", "windmill", "solar", "battery", "pole", "floodlight", "fence", "turret"]
const GROUPS := [["dig", "Dig"], ["make", "Make"], ["move", "Move"], ["power", "Power"], ["defend", "Defend"]]

## the way up: each step asks for a thing done, not a pile handed in. [name, what to do, counter, how many, what it opens]
const STEPS := [
	["Broken ground", "Find a deposit and set a drop hammer on it, with a generator and a pole to run it.", "ore", 20, "Cupola Furnace · Conveyor"],
	["First pour", "Feed the ore to a cupola furnace.", "metal", 25, "Stamping Press · Steam Engine · Splitters · Electric Fence"],
	["Under the hammer", "Press the metal into plate, rod, bolts and wire.", "parts", 60, "Assembly Bench · Sentry Rifle · Solar, Wind and Batteries · Town Hoist"],
	["Put together", "Build riveted plate and rotors at an assembly bench.", "built", 8, "Walking-Beam Rig · Fast Conveyor · Steel"],
	["A working valley", "Send goods to the settlement down a town hoist.", "sent", 200, ""],
]
## recipes held back until a later step than their machine
const RECIPE_STEP := {"steel": 4, "steel_ingot2": 4, "steel_beam": 4, "steel_pipe": 4, "smelt_gold": 2, "smelt_glass": 2, "smelt_glass_silica": 2, "ammo_rifle_a": 4, "stator": 4, "motor": 4, "modular_frame": 3}
const RECIPES := {
	"cupola": ["smelt_iron", "smelt_copper", "smelt_scrap", "steel", "steel_ingot2", "smelt_glass", "smelt_gold"],
	"press": ["iron_plate", "iron_rod", "nails_c", "screws", "wire", "cable", "sheet_metal_c", "concrete", "sand_c", "steel_beam", "steel_pipe"],
	"bench": ["reinforced_plate", "rotor", "circuit", "modular_frame", "gunpowder", "ammo_9mm_a", "ammo_shells_a", "ammo_rifle_a", "antibiotics", "bandage_lab", "radio_parts_a", "fertilizer_a", "stator", "motor"],
}

const ORE_NAMES := {"iron_ore": "iron", "copper_ore": "copper", "coal": "coal", "stone": "building stone", "sulfur": "sulfur", "quartz": "quartz", "gold_ore": "gold", "bauxite": "bauxite"}
const ORE_SIGNS := {"iron_ore": "rust-red bands in grey rock", "copper_ore": "green stains weeping down the rock", "coal": "black glassy seams", "stone": "clean, square-breaking granite", "sulfur": "yellow crust and a smell of matches",
	"quartz": "white veins as thick as an arm", "gold_ore": "quartz with a glint in it", "bauxite": "red clay full of pebbles"}
const RICH := {0.5: "poor", 1.0: "fair", 2.0: "rich"}

## how each thing looks on a line: [model, tint or black for its own colours]
static func shape_of(id: String) -> String:
	match id:
		"iron_ore", "copper_ore", "coal", "stone", "sulfur", "quartz", "gold_ore", "bauxite", "sand": return "ore"
		"iron_ingot", "copper_ingot", "steel_ingot", "gold_ingot", "alumina": return "ingot"
		"iron_plate", "sheet_metal", "reinforced_plate", "glass", "circuit": return "plate"
		"iron_rod", "steel_beam", "steel_pipe", "log", "plank": return "rod"
		"wire", "cable", "rotor", "stator", "motor", "rope": return "coil"
		"concrete": return "block"
	return "crate"

const TINTS := {"iron_ore": Color(0.56, 0.34, 0.24), "copper_ore": Color(0.36, 0.52, 0.44), "coal": Color(0.13, 0.13, 0.14), "stone": Color(0.55, 0.54, 0.52), "sulfur": Color(0.80, 0.72, 0.34), "quartz": Color(0.80, 0.78, 0.75), "gold_ore": Color(0.80, 0.66, 0.38), "bauxite": Color(0.60, 0.40, 0.30), "sand": Color(0.66, 0.58, 0.45),
	"iron_ingot": Color(0.47, 0.46, 0.46), "copper_ingot": Color(0.70, 0.52, 0.43), "steel_ingot": Color(0.62, 0.63, 0.65), "gold_ingot": Color(0.90, 0.78, 0.52), "iron_plate": Color(0.52, 0.52, 0.53), "sheet_metal": Color(0.68, 0.69, 0.70), "reinforced_plate": Color(0.45, 0.46, 0.49), "glass": Color(0.58, 0.68, 0.64), "circuit": Color(0.23, 0.35, 0.26),
	"iron_rod": Color(0.50, 0.49, 0.49), "steel_beam": Color(0.52, 0.38, 0.31), "steel_pipe": Color(0.62, 0.63, 0.64), "log": Color(0.40, 0.31, 0.23), "plank": Color(0.60, 0.48, 0.35), "wire": Color(0.68, 0.51, 0.41), "cable": Color(0.16, 0.16, 0.17), "rotor": Color(0.56, 0.56, 0.57), "stator": Color(0.62, 0.44, 0.32), "motor": Color(0.34, 0.42, 0.48), "rope": Color(0.62, 0.54, 0.40),
	"concrete": Color(0.64, 0.63, 0.60)}

static var _tints: Dictionary = {}
static func tint_of(id: String) -> Color:
	if not _tints.has(id): _tints[id] = (TINTS.get(id, Color(0.42, 0.33, 0.22)) as Color).srgb_to_linear()      # shaders count in linear light
	return _tints[id]

# ------------------------------------------------------------------ built from the tables, once
static var _defs: Dictionary = {}
static var _recipes: Dictionary = {}

static func defs() -> Dictionary:
	if _defs.is_empty(): _build()
	return _defs

static func recipes() -> Dictionary:
	if _recipes.is_empty(): _build()
	return _recipes

static func _build() -> void:
	var f = World.read_json("res://data/factory.json")
	if not (f is Dictionary): return
	for id in TYPES:
		var d: Dictionary = TYPES[id].duplicate(true)
		var w: Dictionary = f.machines.get(String(d.web), {})
		d["id"] = id
		if not d.has("cost"): d["cost"] = w.get("cost", {})
		var cost := {}
		for k in d.cost: cost[String(k)] = int(d.cost[k])
		d["cost"] = cost
		if not d.has("hp"): d["hp"] = float(w.get("hp", 200.0))
		if not d.has("supply"): d["supply"] = 0.0
		if not d.has("draw"): d["draw"] = maxf(0.0, float(w.get("power", 0.0)))
		for k in ["in", "out", "solid"]:
			if not d.has(k): d[k] = []
		for k in ["wear", "noise"]:
			if not d.has(k): d[k] = 0.0
		d["heat"] = float(w.get("heat", 1.0 if d.supply > 0.0 and d.noise > 0.0 else 0.0))
		_defs[id] = d
	for r in f.recipes:
		var inp := {}
		for k in r.inp: inp[String(k)] = int(r.inp[k])
		_recipes[String(r.id)] = {"id": String(r.id), "inp": inp, "out": String(r.out[0]), "n": int(r.out[1]), "time": float(r.time)}

# ------------------------------------------------------------------ geometry on the grid
## a local point turned to a machine's facing
static func turn(x: float, z: float, rot: int) -> Vector2:
	match rot & 3:
		1: return Vector2(z, -x)
		2: return Vector2(-x, -z)
		3: return Vector2(-z, x)
	return Vector2(x, z)

static func dir_of(rot: int) -> Vector2i:
	match rot & 3:
		1: return Vector2i(1, 0)
		2: return Vector2i(0, -1)
		3: return Vector2i(-1, 0)
	return Vector2i(0, 1)

static func rot_of(d: Vector2i) -> int:
	return 0 if d.y > 0 else (2 if d.y < 0 else (1 if d.x > 0 else 3))

static func tile(x: float, z: float) -> Vector2i:
	return Vector2i(int(floor(x * 0.5)), int(floor(z * 0.5)))

static func mid(t: Vector2i) -> Vector2:
	return Vector2(t.x * 2.0 + 1.0, t.y * 2.0 + 1.0)

## half extents of the footprint in the world's axes
static func half(id: String, rot: int) -> Vector2:
	var s: Array = TYPES[id].size
	return Vector2(float(s[1]), float(s[0])) if rot & 1 else Vector2(float(s[0]), float(s[1]))

static func centre_for(id: String, p: Vector3, rot: int) -> Vector2:
	if id == "fence":                     # stands on the line between two tiles, as walls do
		if rot & 1: return Vector2(round(p.x / 2.0) * 2.0, (floor(p.z / 2.0) + 0.5) * 2.0)
		return Vector2((floor(p.x / 2.0) + 0.5) * 2.0, round(p.z / 2.0) * 2.0)
	var h := half(id, rot)
	return Vector2((floor(p.x / 2.0) + 0.5) * 2.0 if int(h.x) % 2 == 1 else round(p.x / 2.0) * 2.0, (floor(p.z / 2.0) + 0.5) * 2.0 if int(h.y) % 2 == 1 else round(p.z / 2.0) * 2.0)

static func tiles_of(id: String, c: Vector2, rot: int) -> Array:
	if id == "fence": return []
	var h := half(id, rot); var out: Array = []
	for i in int(h.x):
		for j in int(h.y): out.append(tile(c.x - h.x + 1.0 + i * 2.0, c.y - h.y + 1.0 + j * 2.0))
	return out

## the tile of the machine that a port opens from (front row for `out`, back row for `in`)
static func port_tile(id: String, c: Vector2, rot: int, col: int, front: bool) -> Vector2i:
	var s: Array = TYPES[id].size
	var q := turn((col - (int(s[0]) - 1) * 0.5) * 2.0, (int(s[1]) - 1.0) * (1.0 if front else -1.0), rot)
	return tile(c.x + q.x, c.y + q.y)
