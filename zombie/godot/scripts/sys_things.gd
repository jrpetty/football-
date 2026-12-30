extends Node3D
## Things that lie about. Whatever leaves the pack is a thing in the world: it falls, bounces, rolls over and lies
## there; it can be set down exactly where one wants it, on a table, a shelf or the ground, turned and laid on its
## side; thrown to draw the dead away; shot off a wall; and looked at closely in both hands. The houses are full of
## what people left lying on their tables and shelves.
##   things                     every loose thing (Thing)
##   toss(stack, from, vel)     a thing leaves the hand
##   drop(stack) -> bool        out of the pack, at one's feet
##   place(stack, back)         carry it in front, to set down with care
##   inspect(stack)             turn it over in the hands
## Works through game.gd: mod_interact, mod_input, mod_shot, mod_blast, mod_blocks_*, mod_save.

const U := preload("res://scripts/sys_util.gd")
const CELL := 4.0
const SEE := 26.0                       # metres at which things are drawn
const GLASS := ["jar", "bourbon", "milk", "berry_jam", "preserved_veg", "instant_coffee", "coffee", "herbal_tea", "glass", "molotov"]
const TINNY := ["part", "ammo", "tool", "weapon"]

## what lies where: kind of furniture -> [chance of each piece, how many at most, {item: weight}]
const LAID := {
	"table": [0.5, 3, {"empty_bottle": 4, "novel": 2, "magazine": 4, "playing_cards": 2, "cigarettes": 2, "lighter": 1, "bread": 2, "apple": 3, "cereal": 3, "coffee": 2, "instant_coffee": 1, "canned_beans": 2, "jar": 2, "soda": 3, "bourbon": 1, "car_keys": 1, "salt": 1, "battery": 1}],
	"counter": [0.5, 2, {"jar": 3, "salt": 3, "sugar": 2, "bread": 2, "canned_soup": 2, "canned_corn": 1, "canned_tuna": 2, "pasta": 2, "rice": 2, "oats": 1, "crackers": 2, "can_opener": 1, "knife": 1, "empty_bottle": 3, "instant_coffee": 2, "peanut_butter": 1, "tomato": 1, "dog_food": 1, "rag": 2, "water_bottle": 1}],
	"dresser": [0.4, 2, {"novel": 3, "wool_socks": 2, "bandana": 1, "scarf": 1, "beanie": 1, "painkillers": 1, "vitamins": 1, "car_keys": 1, "cigarettes": 1, "battery": 1, "playing_cards": 1, "flashlight": 0.4, "magazine": 2}],
	"tv_stand": [0.3, 1, {"battery": 3, "magazine": 4, "playing_cards": 2, "soda": 3, "chips": 2, "novel": 2, "empty_bottle": 3}],
	"desk": [0.75, 3, {"novel": 2, "magazine": 3, "battery": 2, "radio_parts": 1, "coffee": 2, "electronics": 1, "book_engineering": 0.4, "book_firstaid": 0.4, "book_carpentry": 0.4, "cigarettes": 1, "lighter": 1, "duct_tape": 1, "painkillers": 1}],
	"bookshelf": [0.7, 4, {"novel": 10, "magazine": 5, "jar": 1, "playing_cards": 1, "book_carpentry": 0.3, "book_scavenging": 0.3, "book_engineering": 0.3}],
	"shop_shelf": [0.8, 5, {"chips": 3, "crackers": 2, "canned_beans": 2, "canned_corn": 2, "canned_peaches": 2, "dog_food": 4, "soap": 3, "toilet_paper": 4, "soda": 2, "cereal": 2, "salt": 2, "chocolate": 1, "water_bottle": 1}],
	"checkout": [0.8, 3, {"cigarettes": 3, "lighter": 3, "chocolate": 3, "magazine": 4, "battery": 1, "soda": 1}],
	"workbench": [0.9, 4, {"nails": 3, "screws": 3, "screwdriver": 2, "hammer": 1, "duct_tape": 2, "wire": 2, "scrap_metal": 2, "saw": 1, "wrench": 1, "rag": 3, "gas_can_empty": 1}],
	"hospital_bed": [0.3, 1, {"bandage": 2, "rag": 3, "plaster": 3, "book_firstaid": 0.5}],
	"filing_cabinet": [0.6, 1, {"magazine": 2, "coffee": 3, "novel": 1, "battery": 1}],
	"barrel": [0.5, 1, {"empty_bottle": 3, "scrap_metal": 2, "rag": 1}],
	"wood_crate_storage": [0.4, 2, {"rope": 2, "nails": 2, "rag": 2, "empty_bottle": 2, "gloves": 1}],
}
## the police station, clinic and hardware store keep their own things on their counters
const LAID_AT := {
	"police": {"ammo_9mm": 3, "ammo_shells": 2, "coffee": 4, "magazine": 3, "battery": 2, "bandage": 1, "flashlight": 1},
	"clinic": {"bandage": 3, "plaster": 4, "painkillers": 3, "disinfectant": 2, "vitamins": 2, "tweezers": 1, "rag": 2, "burn_cream": 1, "book_firstaid": 0.5},
	"hardware": {"nails": 4, "screws": 4, "duct_tape": 3, "rope": 2, "wire": 2, "screwdriver": 2, "hammer": 1, "saw": 1, "battery": 2, "lighter": 1, "sheet_metal": 1},
	"gas_station": {"soda": 3, "chips": 3, "chocolate": 2, "cigarettes": 3, "lighter": 3, "magazine": 2, "gas_can_empty": 1, "battery": 1},
	"barn": {"rope": 3, "nails": 2, "empty_bottle": 2, "seeds_corn": 1, "seeds_potato": 1, "gloves": 1, "fertilizer": 1},
	"warehouse_small": {"duct_tape": 2, "rope": 2, "screws": 2, "electronics": 2, "gloves": 2, "scrap_metal": 3},
}

class Thing extends RefCounted:
	var s: Dictionary = {}              # the stack it is
	var pos := Vector3.ZERO             # where its underside rests
	var b := Basis.IDENTITY
	var node: Node3D = null
	var seed := ""                      # which of the things that were there from the start, "" for a later one
	var rest := true
	var vel := Vector3.ZERO
	var spin := Vector3.ZERO
	var since := 0.0                    # game minutes up to which it has aged
	var on := false                     # a torch left burning
	var lamp: SpotLight3D = null
	var goal := Quaternion.IDENTITY
	var turn := 1.0                     # 0..1 rolling over into its last position
	var cell := Vector2i.ZERO

var game
var things: Array = []
var cells: Dictionary = {}
var taken: Dictionary = {}              # key of a thing that was there from the start -> true once it has been moved
var seed_n := 0
var put = null                          # being set down: {s, node, yaw, tip, ok, at, why, back: Callable}
var look = null                         # being looked at: {s, node, rot, t, back}
var _moving: Array = []
var _laid: Dictionary = {}              # fixtures whose things are out
var _slow := 0.0
var _wait: Array = []
var _red: StandardMaterial3D
var _card: PanelContainer
var _card_t: Label
var _card_s: Label
var _light: OmniLight3D

func _ready() -> void:
	_red = StandardMaterial3D.new(); _red.albedo_color = Color(0.9, 0.16, 0.1, 0.42); _red.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; _red.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	seed_n = randi() & 0xffffff
	var layer := CanvasLayer.new(); layer.layer = 3; add_child(layer)
	_card = PanelContainer.new(); _card.add_theme_stylebox_override("panel", UiTheme.flat_m(Color(0.04, 0.04, 0.04, 0.82), Color(UiTheme.ACCENT, 0.35), 1, 22, 14)); _card.visible = false
	_card.set_anchors_and_offsets_preset(Control.PRESET_CENTER_BOTTOM); _card.grow_horizontal = Control.GROW_DIRECTION_BOTH; _card.grow_vertical = Control.GROW_DIRECTION_BEGIN; _card.offset_bottom = -92.0; _card.offset_top = -92.0; _card.theme = UiTheme.theme(); layer.add_child(_card)
	var v := VBoxContainer.new(); v.add_theme_constant_override("separation", 5); _card.add_child(v)
	_card_t = Label.new(); _card_t.add_theme_font_override("font", UiTheme.font("head")); _card_t.add_theme_font_size_override("font_size", 21); _card_t.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; v.add_child(_card_t)
	_card_s = Label.new(); _card_s.custom_minimum_size = Vector2(430, 0); _card_s.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART; _card_s.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; _card_s.add_theme_font_size_override("font_size", 15); _card_s.add_theme_color_override("font_color", UiTheme.DIM); v.add_child(_card_s)

func home(): return game.modules.get("sys_home")

func mod_started(_new: bool) -> void:
	if home() != null: PropShape.prepare(home().sizes.keys())
	_slow = 0.0

# ------------------------------------------------------------------ being there
static func _key(p: Vector3) -> Vector2i: return Vector2i(int(floor(p.x / CELL)), int(floor(p.z / CELL)))

func add(s: Dictionary, pos: Vector3, b := Basis.IDENTITY, seed := "") -> Thing:
	var t := Thing.new(); t.s = s; t.pos = pos; t.b = b; t.seed = seed; t.since = game.game_min
	things.append(t); _file(t); return t

func _file(t: Thing) -> void:
	t.cell = _key(t.pos)
	if not cells.has(t.cell): cells[t.cell] = []
	cells[t.cell].append(t)

func _move_cell(t: Thing) -> void:
	if _key(t.pos) == t.cell: return
	cells[t.cell].erase(t); _file(t)

func remove(t: Thing) -> void:
	things.erase(t); _moving.erase(t)
	if cells.has(t.cell): cells[t.cell].erase(t)
	if t.seed != "": taken[t.seed] = true
	if t.node != null: t.node.queue_free(); t.node = null

func near(p: Vector3, r: float) -> Array:
	var out: Array = []; var a := _key(p - Vector3(r, 0, r)); var c := _key(p + Vector3(r, 0, r))
	for i in range(a.x, c.x + 1):
		for j in range(a.y, c.y + 1):
			for t in cells.get(Vector2i(i, j), []):
				if t.pos.distance_squared_to(p) < r * r: out.append(t)
	return out

## how far its box reaches from its middle, as it lies now
func _half(id: String, b: Basis) -> Vector3:
	var z := ItemModel.size(id) * 0.5
	return Vector3(absf(b.x.x) * z.x + absf(b.y.x) * z.y + absf(b.z.x) * z.z, absf(b.x.y) * z.x + absf(b.y.y) * z.y + absf(b.z.y) * z.z, absf(b.x.z) * z.x + absf(b.y.z) * z.y + absf(b.z.z) * z.z)

func middle(t: Thing) -> Vector3: return t.pos + Vector3(0, _half(t.s.id, t.b).y, 0)

func _pose(t: Thing) -> void:
	if t.node != null: t.node.transform = stood(String(t.s.id), t.pos, t.b)

func stood(id: String, pos: Vector3, b: Basis) -> Transform3D:
	return Transform3D(b, pos + Vector3(0, _half(id, b).y, 0) - b * Vector3(0, ItemModel.size(id).y * 0.5, 0))

func _show(t: Thing) -> void:
	if t.node != null: return
	_age(t); t.node = _model(t.s); add_child(t.node)
	var z := ItemModel.size(t.s.id); var big := maxf(z.x, maxf(z.y, z.z))
	ItemModel.far(t.node, clampf(big * 110.0, 12.0, SEE + 6.0), big > 0.07)
	_pose(t)
	if t.on: _light_up(t)

## one piece, or a small heap of them
func _model(s: Dictionary) -> Node3D:
	var id := String(s.id); var n := ItemModel.make(id, s); var k := mini(int(s.n), 6)
	if k > 1:
		var z := ItemModel.size(id); var long_x := z.x >= z.z; var step := (z.z if long_x else z.x) * 1.04
		for i in range(1, k):
			var c := ItemModel.make(id, s); var row := 0 if i < 3 else (1 if i < 5 else 2); var col: float = [0, 1, -1, 0.5, -0.5, 0][i]
			c.position = (Vector3(0, 0, step) if long_x else Vector3(step, 0, 0)) * col + Vector3(0, z.y * row, 0); c.rotation.y = 0.05 * (i % 3 - 1); n.add_child(c)
	return n

## food goes on turning where it lies
func _age(t: Thing) -> void:
	var now: float = game.game_min
	if t.s.has("age"): t.s.age = float(t.s.age) + (now - t.since) / 1440.0
	t.since = now

func title(s: Dictionary) -> String:
	var n := String(Items.def(s.id).name)
	return n if int(s.n) == 1 else "%s ×%d" % [n, int(s.n)]

## what one sees at a glance
func note(s: Dictionary) -> String:
	var d := Items.def(s.id); var out: Array = []
	if s.has("left"):
		var l := float(s.left)
		out.append("nearly empty" if l < 0.3 else ("half full" if l < 0.7 else "nearly full") if String(d.cat) == "drink" else ("nearly finished" if l < 0.3 else ("half eaten" if l < 0.7 else "barely touched")))
	if d.has("spoilDays") and s.has("age"):
		var k := float(s.age) / float(d.spoilDays)
		if k > 1.0: out.append("gone off")
		elif k > 0.6: out.append("not fresh any more")
	if s.has("dur") and d.has("weapon"): out.append("%d%% sound" % int(100.0 * float(s.dur) / float(d.weapon.durability)))
	if s.has("dur") and d.get("light", false): out.append("battery %d%%" % int(s.dur))
	if s.has("uses") and int(s.uses) < int(d.get("uses", 1)): out.append("%d uses left" % int(s.uses))
	if float(s.get("blood", 0.0)) > 0.25: out.append("bloodstained")
	elif float(s.get("dirt", 0.0)) > 0.3: out.append("dirty")
	if float(s.get("wet", 0.0)) > 0.3: out.append("wet")
	if int(s.get("holes", 0)) > 0: out.append("torn")
	var line := ", ".join(out)
	return line.left(1).to_upper() + line.substr(1)

# ------------------------------------------------------------------ what was there from the start
func _lay_out(f) -> void:
	var row = LAID.get(f.kind)
	if row == null: return
	var sh := PropShape.of(f.kind)
	if sh == null: _laid.erase(f.i); return
	var rng := RandomNumberGenerator.new(); rng.seed = hash([seed_n, f.i, "laid"])
	var table: Dictionary = row[2]; var kind := _building(f.b)
	if LAID_AT.has(kind) and f.kind != "bookshelf": table = LAID_AT[kind]
	var here: Array = home().dress.taken(f)
	for k in int(row[1]):
		if rng.randf() > float(row[0]): continue
		var id := _pick(rng, table); var yaw := rng.randf() * TAU; var tip := rng.randf(); var fill := rng.randf()
		var key := "%d:%d" % [f.i, k]
		if id == "" or not Items.exists(id): continue
		var z := ItemModel.size(id); var b := Basis(Vector3.UP, yaw)
		if z.y > 1.4 * maxf(z.x, z.z) and tip < (0.45 if id == "empty_bottle" else 0.08): b = b * Basis(Vector3.RIGHT, PI / 2.0)
		var h := _half(id, b); var got: Array = sh.spots(rng, Vector2(h.x, h.z), h.y * 2.0 + 0.01, 1)
		if got.is_empty() or taken.has(key): continue
		var at: Vector3 = f.at(got[0]); var free := true
		for o in here:
			if Vector2(o.x - at.x, o.z - at.z).length() < o.y + maxf(h.x, h.z) and absf(o.w - at.y) < 0.12: free = false
		if not free: continue
		here.append(Vector4(at.x, maxf(h.x, h.z), at.z, at.y))
		var s := Inventory.make_stack(id)
		var d := Items.def(id)
		if s.has("age"): s.age = float(d.spoilDays) * lerpf(0.35, 1.3, fill)
		if String(d.cat) == "drink" and fill < 0.4: s["left"] = 0.25 + fill
		if s.has("dur"): s.dur = float(s.dur) * lerpf(0.25, 0.9, fill)
		if String(d.cat) == "ammo": s.n = 3 + int(fill * 9.0)
		elif id in ["nails", "screws"]: s.n = 4 + int(fill * 14.0)
		elif String(d.cat) == "clothing": s["dirt"] = fill * 0.6
		var t := add(s, at, f.basis.orthonormalized() * b, key); t.since = 510.0

static func _pick(rng: RandomNumberGenerator, table: Dictionary) -> String:
	var all := 0.0
	for k in table: all += float(table[k])
	var r := rng.randf() * all
	for k in table:
		r -= float(table[k])
		if r <= 0.0: return k
	return ""

var _kinds: Dictionary = {}
func _building(b: int) -> String:
	if _kinds.is_empty():
		var t = World.read_json("res://assets/world/town.json")
		for x in t.buildings: _kinds[int(x.id)] = String(x.kind)
	return _kinds.get(b, "")

# ------------------------------------------------------------------ surfaces
func _fixes(p: Vector3, r: float) -> Array:
	var h = home()
	return h.near(p, r) if h != null else []

## does a collider belong to a piece of furniture whose true shape is known?
func _shaped(o, fixes: Array) -> bool:
	if o is WorldData.Box and not String(o.tag) in ["furniture", "prop"]: return false
	if o is WorldData.Circle and String(o.get("kind")) != "prop": return false
	var x: float = (o.min.x + o.max.x) * 0.5 if o is WorldData.Box else o.x; var z: float = (o.min.z + o.max.z) * 0.5 if o is WorldData.Box else o.z
	for f in fixes:
		if x > f.mn.x - 0.1 and x < f.mx.x + 0.1 and z > f.mn.z - 0.1 and z < f.mx.z + 0.1 and PropShape.of(f.kind) != null: return true
	return false

## the level surface under a point: ground, floor, the top of a wall or a table. Returns [height, furniture or null]
func under(p: Vector3, fixes: Array) -> Array:
	var y := WorldData.ground_y(p.x, p.z, p.y); var on = null
	for f in fixes:
		if p.x < f.mn.x or p.x > f.mx.x or p.z < f.mn.z or p.z > f.mx.z or p.y < f.mn.y: continue
		var sh := PropShape.of(f.kind)
		if sh == null: continue
		var l: Vector3 = f.basis.inverse() * (p - f.pos); var h := sh.top_below(l.x, l.z, l.y)
		if h > -INF and f.pos.y + h * f.basis.y.y > y: y = f.pos.y + h * f.basis.y.y; on = f
	for o in WorldData.query(p.x - 0.05, p.z - 0.05, p.x + 0.05, p.z + 0.05):
		if o is WorldData.Box and o.solid and o.max.y <= p.y + 0.02 and o.max.y > y and p.x > o.min.x and p.x < o.max.x and p.z > o.min.z and p.z < o.max.z and not _shaped(o, fixes): y = o.max.y; on = null
	return [y, on]

## what the eye rests on: {t, pos, flat, fix}
func cast(eye: Vector3, dir: Vector3, reach: float) -> Dictionary:
	var fixes := _fixes(eye + dir * reach * 0.5, reach * 0.5 + 1.6); var wall := reach; var n := Vector3.ZERO; var hit := false
	var end := eye + dir * reach
	for o in WorldData.query(minf(eye.x, end.x), minf(eye.z, end.z), maxf(eye.x, end.x), maxf(eye.z, end.z)):
		if o is WorldData.Box:
			if not o.solid or _shaped(o, fixes): continue
			var t := U.ray_box(eye, dir, o.min, o.max, wall)
			if t < wall and t > 0.0:
				wall = t; hit = true; var q := eye + dir * t; n = Vector3.UP if absf(q.y - o.max.y) < 0.004 else Vector3.ZERO
		elif not _shaped(o, fixes):
			var c: Dictionary = WorldData.raycast(eye, dir, wall)
			if c.obj == o and c.t < wall: wall = c.t; hit = true; n = Vector3.ZERO
	var t2 := 0.15
	while t2 < wall:
		var q := eye + dir * t2
		var g := WorldData.ground_y(q.x, q.z, q.y + 0.12)
		if q.y <= g: return {"t": t2, "pos": Vector3(q.x, g, q.z), "flat": true, "fix": null}
		for f in fixes:
			if q.x < f.mn.x or q.x > f.mx.x or q.z < f.mn.z or q.z > f.mx.z or q.y < f.mn.y or q.y > f.mx.y + 0.05: continue
			var sh := PropShape.of(f.kind)
			if sh == null: continue
			var l: Vector3 = f.basis.inverse() * (q - f.pos)
			if not sh.solid(l): continue
			var h := sh.top_below(l.x, l.z, l.y + 0.07)
			if h > l.y - 0.07: return {"t": t2, "pos": Vector3(q.x, f.pos.y + h * f.basis.y.y, q.z), "flat": true, "fix": f}
			return {"t": t2, "pos": q, "flat": false, "fix": f}
		t2 += 0.02
	return {"t": wall, "pos": eye + dir * wall, "flat": hit and n.y > 0.5, "fix": null} if hit else {}

## "" when a thing of this shape can lie here; the height it then has is in _stand_y
var _stand_y := 0.0
func _fits(id: String, at: Vector3, b: Basis, fix, except: Thing = null) -> String:
	var h := _half(id, b); _stand_y = at.y
	if fix != null:
		var sh := PropShape.of(fix.kind); var l: Vector3 = fix.basis.inverse() * (at - fix.pos); var turned := _half(id, fix.basis.inverse() * b)
		var y := sh.stand(l.x, l.z, l.y + 0.02, Vector2(turned.x, turned.z) * 0.9, h.y * 2.0)
		if y == -INF: return "It will not stand there"
		_stand_y = fix.pos.y + y * fix.basis.y.y
		if home().dress.in_way(Vector3(at.x, _stand_y + h.y, at.z), h, fix): return "Something is in the way"
	else:
		var lo := INF; var hi := -INF; var fixes := _fixes(at, 2.0)
		for c in [Vector3(h.x, 0, h.z), Vector3(-h.x, 0, h.z), Vector3(h.x, 0, -h.z), Vector3(-h.x, 0, -h.z), Vector3.ZERO]:
			var y: float = under(at + c * 0.9 + Vector3(0, 0.06, 0), fixes)[0]; lo = minf(lo, y); hi = maxf(hi, y)
		if hi - lo > maxf(0.05, maxf(h.x, h.z) * 0.5): return "It will not stand there"
		if WorldData.water_depth(at.x, at.z) > 0.05: return "Not in the water"
		_stand_y = at.y
	var mid := Vector3(at.x, _stand_y + h.y, at.z)
	for t in near(mid, 1.4):
		if t == except: continue
		var o := middle(t); var oh := _half(t.s.id, t.b)
		if absf(o.x - mid.x) < (oh.x + h.x) * 0.86 and absf(o.z - mid.z) < (oh.z + h.z) * 0.86 and absf(o.y - mid.y) < (oh.y + h.y) * 0.9: return "Something is in the way"
	return ""

# ------------------------------------------------------------------ falling
func toss(s: Dictionary, from: Vector3, vel: Vector3, spin := Vector3.INF) -> Thing:
	var t := add(s, from, Basis(Vector3.UP, game.player.yaw + randf_range(-0.6, 0.6)))
	_show(t); _let_go(t, vel, spin); return t

func _let_go(t: Thing, vel: Vector3, spin := Vector3.INF) -> void:
	if t.seed != "": taken[t.seed] = true; t.seed = ""
	t.rest = false; t.vel = vel; t.turn = 1.0
	t.spin = Vector3(randf_range(-1, 1), randf_range(-1, 1), randf_range(-1, 1)) * (2.0 + vel.length() * 1.1) if spin == Vector3.INF else spin
	if not _moving.has(t): _moving.append(t)

func _fall(t: Thing, dt: float) -> void:
	var id := String(t.s.id)
	if t.turn < 1.0:
		# rolling over on to the side it comes to lie on
		t.turn = minf(1.0, t.turn + dt * 7.0); t.b = Basis(t.b.get_rotation_quaternion().slerp(t.goal, t.turn))
		if t.turn >= 1.0: t.b = Basis(t.goal); t.rest = true; _moving.erase(t); _move_cell(t)
		_pose(t); return
	t.vel.y -= 9.8 * dt
	var step := t.vel * dt; var l := step.length(); var fixes := _fixes(t.pos, 2.2)
	if Vector2(step.x, step.z).length() > 0.0005:
		var flat := Vector3(step.x, 0, step.z); var fl := flat.length(); var r := maxf(0.03, _half(id, t.b).x)
		var c: Dictionary = WorldData.raycast(t.pos + Vector3(0, 0.05, 0), flat / fl, fl + r)
		var stop: bool = c.obj != null and not _shaped(c.obj, fixes) and (not c.obj is WorldData.Box or c.obj.solid); var nn: Vector3 = c.normal
		if not stop:
			for f in fixes:
				var sh := PropShape.of(f.kind)
				if sh != null and sh.solid(f.basis.inverse() * (t.pos + flat + Vector3(0, 0.05, 0) - f.pos)) and not sh.solid(f.basis.inverse() * (t.pos + Vector3(0, 0.05, 0) - f.pos)): stop = true; nn = -flat / fl; break
		if stop:
			if t.vel.length() > 4.0: _knock(t, t.vel.length())
			if t.node == null: return
			nn.y = 0.0; nn = nn.normalized() if nn.length() > 0.1 else -flat / fl
			var v := Vector3(t.vel.x, 0, t.vel.z); v = (v - 2.0 * nn * v.dot(nn)) * 0.32; t.vel = Vector3(v.x, t.vel.y, v.z); step = Vector3(0, step.y, 0)
	var np := t.pos + step
	var y: float = under(Vector3(np.x, t.pos.y + 0.03, np.z), fixes)[0]
	if np.y <= y and t.vel.y <= 0.0:
		np.y = y; var hit := -t.vel.y
		if WorldData.water_depth(np.x, np.z) > 0.15:
			if hit > 0.6: Sfx.play("splash", {"pos": np, "volume": 0.5})
			t.vel = Vector3.ZERO
		elif hit > 1.1:
			t.pos = np; _knock(t, t.vel.length())
			if t.node == null: return
			t.vel = Vector3(t.vel.x * 0.62, hit * 0.27, t.vel.z * 0.62); t.spin *= 0.6
		else:
			t.vel = Vector3(t.vel.x, 0, t.vel.z) * exp(-dt * 7.0)
	t.pos = np; t.b = (Basis(t.spin.normalized(), t.spin.length() * dt) * t.b).orthonormalized() if t.spin.length() > 0.01 else t.b
	if np.y <= y + 0.002 and t.vel.length() < 0.45: _settle(t)
	_pose(t)
	if t.pos.y < -80.0: remove(t)

func _settle(t: Thing) -> void:
	# upright if it is broad enough, else on its side; and turned the way it was turning
	var z := ItemModel.size(t.s.id); var yaw := t.b.get_euler().y; var q := Basis(Vector3.UP, yaw)
	if z.y > 1.25 * minf(z.x, z.z) and (z.y > 1.9 * minf(z.x, z.z) or randf() < 0.5): q = q * (Basis(Vector3.RIGHT, PI / 2.0) if z.z <= z.x else Basis(Vector3.BACK, PI / 2.0))
	t.goal = q.get_rotation_quaternion(); t.turn = 0.0; t.vel = Vector3.ZERO

## it strikes something: how it sounds, who hears it, and whether it breaks
func _knock(t: Thing, v: float) -> void:
	var id := String(t.s.id); var d := Items.def(id); var kg := Inventory.stack_weight(t.s); var at := middle(t)
	if id in GLASS and v > 5.2: _shatter(t); return
	var k := clampf(v / 6.0, 0.15, 1.0)
	if id in GLASS or String(d.cat) in TINNY or id.begins_with("canned"): Sfx.play("m_clank" if kg < 0.6 else "hit_metal", {"pos": at, "volume": 0.35 * k + 0.05, "pitch": 1.5 if kg < 0.6 else 1.0})
	elif String(d.cat) in ["clothing", "seed", "book"]: Sfx.play("drop", {"pos": at, "volume": 0.4 * k})
	else: Sfx.play("drop", {"pos": at, "volume": 0.5 * k + 0.1, "pitch": clampf(1.3 - kg * 0.05, 0.7, 1.3)})
	if v > 2.5: game.make_noise(at, clampf(2.0 + v * 1.1 + kg * 1.5, 2.0, 24.0) * (0.4 if String(d.cat) == "clothing" else 1.0))

func _shatter(t: Thing) -> void:
	var at := middle(t); Sfx.play("glass_break", {"pos": at, "volume": 0.6, "pitch": 1.25}); game.make_noise(at, 20.0)
	var c := CPUParticles3D.new(); c.one_shot = true; c.explosiveness = 1.0; c.amount = 26; c.lifetime = 0.9; c.position = at; c.direction = Vector3.UP; c.spread = 75.0; c.initial_velocity_min = 0.6; c.initial_velocity_max = 2.4; c.scale_amount_min = 0.4; c.scale_amount_max = 1.2; c.angle_max = 360.0
	var pr := PrismMesh.new(); pr.size = Vector3(0.016, 0.02, 0.002); var m := StandardMaterial3D.new(); m.albedo_color = Color(0.6, 0.72, 0.66, 0.6); m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; m.roughness = 0.05; pr.material = m; c.mesh = pr
	add_child(c); c.emitting = true; get_tree().create_timer(1.6).timeout.connect(c.queue_free)
	remove(t)

## what stood on a table that is no longer there
func unsettle(mn: Vector3, mx: Vector3, push := Vector3.ZERO) -> void:
	for t in near((mn + mx) * 0.5, (mx - mn).length()):
		if t.rest and t.pos.x > mn.x - 0.05 and t.pos.x < mx.x + 0.05 and t.pos.z > mn.z - 0.05 and t.pos.z < mx.z + 0.05 and t.pos.y > mn.y + 0.05 and t.pos.y < mx.y + 0.15:
			_show(t); _let_go(t, push + Vector3(randf_range(-0.4, 0.4), 0.2, randf_range(-0.4, 0.4)))

func mod_blast(at: Vector3, radius: float, _dmg: float) -> void:
	for t in near(at, radius):
		var d := middle(t) - at
		if WorldData.blocked(at + Vector3(0, 0.35, 0), middle(t)): continue
		var k := 1.0 - d.length() / radius
		_show(t)
		if String(t.s.id) in GLASS and k > 0.2: _shatter(t); continue
		_let_go(t, (d.normalized() + Vector3(0, 0.7, 0)) * (3.0 + 9.0 * k) / (0.6 + Inventory.stack_weight(t.s) * 0.4))

## a bullet
func mod_shot(eye: Vector3, dir: Vector3, max_t: float) -> Dictionary:
	var best: Thing = null; var bt := max_t
	var r := minf(max_t, 40.0)
	for t in near(eye + dir * r * 0.5, r * 0.5 + 1.0):
		var c := middle(t) - eye; var a := c.dot(dir)
		if a < 0.2 or a >= bt: continue
		var h := _half(t.s.id, t.b)
		if (c - dir * a).length() < maxf(0.03, (h.x + h.y + h.z) / 3.0): best = t; bt = a
	if best == null: return {}
	return {"t": bt, "hit": func(_dmg: float, d: Vector3) -> bool:
		_show(best)
		if String(best.s.id) in GLASS: _shatter(best)
		else:
			var v := (d + Vector3(randf_range(-0.2, 0.2), 0.45, randf_range(-0.2, 0.2))) * 4.0 / (0.7 + Inventory.stack_weight(best.s))
			if best.s.has("dur"): best.s.dur = maxf(0.0, float(best.s.dur) * 0.8)
			_let_go(best, v); game.fx.dust(middle(best))
		return false}

# ------------------------------------------------------------------ out of the pack
## at one's feet: a few pieces each on their own, many as a heap
func drop(s: Dictionary) -> bool:
	if Inventory.stack_weight(s) > 60.0 or int(s.n) > 200: return false
	var p = game.player; var f: Vector3 = p.forward(); f.y = 0.0; f = f.normalized(); var side := f.cross(Vector3.UP)
	var n := int(s.n); var parts := n if n <= 4 else 1
	for i in parts:
		var one := s if parts == 1 else s.duplicate()
		if parts > 1: one.n = 1; one["uid"] = Inventory.new_uid()
		toss(one, p.eye() + f * 0.32 - Vector3(0, 0.42, 0) + side * (0.12 if i % 2 == 0 else -0.12), f * randf_range(0.8, 1.3) + side * randf_range(-0.35, 0.35) + Vector3(p.vel.x, 0, p.vel.z) * 0.7)
	return true

func place(s: Dictionary, back: Callable) -> void:
	if put != null: cancel_place()
	var n := _model(s); add_child(n); ItemModel.far(n, 0.0, true)
	put = {"s": s, "node": n, "yaw": 0.0, "tip": 0, "ok": false, "at": Vector3.ZERO, "b": Basis.IDENTITY, "why": "", "back": back, "shown": true, "first": true}

func place_from_pack(uid: int) -> void:
	var p = game.player; var held = p.inv.by_uid(uid)
	if held == null: return
	var n: int = 1 if int(held.n) <= 12 else int(held.n)
	var s = p.inv.remove_uid(uid, n); _emptied(uid)
	place(s, func() -> void: p.inv.add_stack(s))

func _emptied(uid: int) -> void:
	var p = game.player
	if p.equipped != null and int(p.equipped) == uid and p.inv.by_uid(uid) == null: p.equipped = null

func cancel_place() -> void:
	if put == null: return
	var h = put; put = null; h.node.queue_free(); h.back.call(); game.hud.refresh()

func set_down() -> void:
	if put == null: return
	if not put.ok: game.hud.notify(put.why, "bad"); Sfx.play("ui_error"); return
	var h = put; put = null; h.node.queue_free()
	var t := add(h.s, h.at, h.b); _show(t)
	Sfx.play("drop", {"pos": h.at, "volume": 0.25, "pitch": 1.2}); game.make_noise(h.at, 1.5)
	if game.modules.has("arms"): game.modules.arms.touch(middle(t), "grab", 0.45)
	# the next one of the same kind comes to hand
	var more = game.player.inv.find(String(h.s.id))
	if more != null and int(more.n) >= 1 and h.has("again"): place_from_pack(int(more.uid)); put["yaw"] = h.yaw; put["tip"] = h.tip; put["again"] = true
	game.hud.refresh()

func throw() -> void:
	if put == null: return
	var h = put; put = null; h.node.queue_free(); var p = game.player
	var kg: float = Inventory.stack_weight(h.s); var v: float = lerpf(15.0, 4.5, clampf(sqrt(kg / 14.0), 0.0, 1.0)) * (1.0 + 0.03 * p.level("strength"))
	toss(h.s, p.eye() + p.forward() * 0.4 + Vector3(0, -0.05, 0), p.forward() * v + Vector3(0, 1.6, 0)); p.stats.stamina = maxf(0.0, p.stats.stamina - 3.0 - kg)
	Sfx.play("swing", {"volume": 0.6}); game.vm.swing_t = maxf(game.vm.swing_t, 0.0); game.hud.refresh()

func _step_place(_dt: float) -> void:
	var p = game.player; var eye: Vector3 = p.eye(); var dir: Vector3 = p.forward(); var c := cast(eye, dir, 2.4); var id := String(put.s.id); var z := ItemModel.size(id)
	var b := Basis(Vector3.UP, p.yaw + float(put.yaw))
	if int(put.tip) == 1: b = b * (Basis(Vector3.RIGHT, PI / 2.0) if z.z <= z.x or z.y > z.x else Basis(Vector3.BACK, PI / 2.0))
	elif int(put.tip) == 2: b = b * Basis(Vector3.RIGHT, PI)
	put.b = b; put.why = ""
	if c.is_empty() or not c.flat: put.why = "Nowhere to put it"; put.at = (c.pos if not c.is_empty() else eye + dir * 1.1) - Vector3(0, _half(id, b).y, 0) - dir * 0.08
	else: put.why = _fits(id, c.pos, b, c.fix); put.at = Vector3(c.pos.x, _stand_y if put.why == "" else c.pos.y, c.pos.z)
	put.ok = put.why == ""
	put.node.transform = stood(id, put.at, b)
	if bool(put.ok) != bool(put.shown) or put.first:
		put.shown = put.ok; put.first = false
		for m in put.node.find_children("*", "GeometryInstance3D", true, false): m.material_overlay = null if put.ok else _red

# ------------------------------------------------------------------ in both hands
func inspect(s: Dictionary, done := Callable()) -> void:
	if look != null: end_look()
	if game.hud.is_open(): game.hud.close_window(); Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	var id := String(s.id); var z := ItemModel.size(id); var piv := Node3D.new(); game.cam.add_child(piv)
	var one := s.duplicate(); one.n = 1; var n := ItemModel.make(id, one); piv.add_child(n); n.position = -Vector3(0, z.y * 0.5, 0); ItemModel.far(n, 0.0, false)
	var big := maxf(z.x, maxf(z.y, z.z)); var d := clampf(0.13 + big * 1.35, 0.24, 1.15)
	_light = OmniLight3D.new(); _light.omni_range = 1.6; _light.light_energy = 0.22; _light.light_color = Color(1.0, 0.95, 0.88); _light.position = Vector3(-0.35, 0.4, -0.05); game.cam.add_child(_light)
	look = {"s": s, "node": piv, "rot": Vector2(0.35, 0.45), "t": 0.0, "d": d, "zoom": 1.0, "big": big, "done": done}
	var def := Items.def(id); var nt := note(s); _card_t.text = title(s).to_upper()
	_card_s.text = String(def.get("desc", "")) + ("\n" + nt if nt != "" else "") + "\n%.2f kg" % Inventory.stack_weight(s); _card.visible = true; _card.modulate.a = 0.0; _card.reset_size()
	Sfx.play("pickup", {"volume": 0.3})

func end_look() -> void:
	if look == null: return
	var l = look; look = null; l.node.queue_free(); _light.queue_free(); _card.visible = false
	if l.done.is_valid(): l.done.call()

func _step_look(dt: float) -> void:
	game.vm.use_t = maxf(game.vm.use_t, 0.12)          # whatever was in hand is lowered
	look.t = float(look.t) + dt; var e := smoothstep(0.0, 0.3, float(look.t)); _card.modulate.a = e
	var n: Node3D = look.node
	n.position = Vector3(0.10, -0.32, -0.30).lerp(Vector3(0, 0.0 + sin(float(look.t) * 1.4) * 0.002, -float(look.d) * float(look.zoom)), e)
	n.basis = Basis(Vector3.RIGHT, float(look.rot.y)) * Basis(Vector3.UP, float(look.rot.x) - (1.0 - e) * 1.2)

## where the hands go while something is looked at: half its width, its distance, how far it is turned
func offer():
	return null if look == null else {"w": float(look.big) * 0.5, "d": float(look.d) * float(look.zoom), "t": float(look.t), "turn": look.rot}

# ------------------------------------------------------------------ taking it up again
func _take(t: Thing, quiet := false) -> bool:
	var p = game.player; _age(t)
	if p.inv.weight() + Inventory.stack_weight(t.s) > p.capacity() * 1.8: game.hud.notify("You can't carry any more.", "bad"); return false
	var s := t.s; var at := middle(t)
	if game.modules.has("arms") and not quiet: game.modules.arms.touch(at, "grab", 0.42)
	if t.node != null and not quiet:
		# it comes to the hand before it is gone
		var n := t.node; t.node = null; var tw := create_tween(); var c: Camera3D = game.cam
		tw.tween_interval(0.12); tw.tween_property(n, "global_position", c.global_position + c.global_basis * Vector3(0.16, -0.34, -0.35), 0.16).set_trans(Tween.TRANS_QUAD).set_ease(Tween.EASE_IN)
		tw.parallel().tween_property(n, "scale", Vector3.ONE * 0.6, 0.16); tw.tween_callback(n.queue_free)
	remove(t); var keep: float = p.inv.capacity; p.inv.capacity = INF; p.inv.add_stack(s); p.inv.capacity = keep
	if not quiet: Sfx.play("pickup", {"volume": 0.45}); game.hud.notify("+%d %s" % [int(s.n), String(Items.def(s.id).name)], "")
	var d := Items.def(s.id)
	if d.has("weapon") or String(s.id) == "flashlight":
		var mine = p.inv.by_uid(s.uid)
		if mine != null and not p.hotbar.has(int(s.uid)):
			for i in 8:
				if p.hotbar[i] == null or p.inv.by_uid(p.hotbar[i]) == null: p.hotbar[i] = int(s.uid); break
	game.hud.refresh(); return true

func acts_for(t: Thing) -> Array:
	var id := String(t.s.id); var d := Items.def(id); var nm := String(d.name); var out: Array = []
	var many := int(t.s.n)
	out.append({"label": "Take the %s" % nm if many == 1 else "Take %d %s" % [many, nm], "sub": note(t.s), "act": func() -> void: _take(t)})
	if String(d.cat) in ["food", "drink"] and game.modules.has("sys_body"):
		out.append({"label": "Drink it" if String(d.cat) == "drink" else "Eat it", "sub": "Where you stand", "act": func() -> void:
			if _take(t, true): game.modules.sys_body.consume(int(_mine(t.s)))})
	if d.has("cloth"): out.append({"label": "Put it on", "act": func() -> void:
		if _take(t, true): game.use_item(int(_mine(t.s)))})
	if id == "flashlight": out.append({"label": "Switch it off" if t.on else "Switch it on", "off": "" if float(t.s.get("dur", 0.0)) > 0.0 else "The battery is flat", "act": func() -> void: t.on = not t.on; Sfx.play("ui_click"); _light_up(t)})
	out.append({"label": "Look at it closely", "act": func() -> void: _look_at(t)})
	out.append({"label": "Move it", "sub": "Set it down exactly where you want it, or throw it", "act": func() -> void:
		_age(t); var s := t.s; var at := t.pos; var b := t.b; var key := t.seed; remove(t); place(s, func() -> void:
			if key != "": taken.erase(key)
			_show(add(s, at, b, key)))})
	return out

func _mine(s: Dictionary) -> int:
	if game.player.inv.by_uid(s.uid) != null: return int(s.uid)
	var o = game.player.inv.find(String(s.id)); return int(o.uid) if o != null else -1

func _look_at(t: Thing) -> void:
	_age(t)
	if t.node != null: t.node.visible = false
	inspect(t.s, func() -> void:
		if t.node != null: t.node.visible = true)

func _light_up(t: Thing) -> void:
	if t.lamp != null: t.lamp.queue_free(); t.lamp = null
	if not t.on or t.node == null: return
	t.lamp = SpotLight3D.new(); t.lamp.spot_range = 18.0; t.lamp.spot_angle = 32.0; t.lamp.light_energy = 4.0; t.lamp.spot_attenuation = 0.6; t.lamp.light_color = Color(1.0, 0.96, 0.88); t.lamp.shadow_enabled = true; t.lamp.position = Vector3(0, 0, -0.15)
	t.node.get_node("body").add_child(t.lamp)

## more to do with something in the pack
func item_acts(s: Dictionary, slot := "") -> Array:
	if slot != "": return []
	return [{"label": "Look at it", "act": func() -> void: inspect(s)},
		{"label": "Set it down", "act": func() -> void:
			game.hud.close_window(); Input.mouse_mode = Input.MOUSE_MODE_CAPTURED; place_from_pack(int(s.uid))
			if put != null: put["again"] = true}]

# ------------------------------------------------------------------ hooks
func mod_interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	if look != null: return {}
	if put != null:
		return {"t": 0.0, "key": "put", "title": title(put.s), "note": put.why if not put.ok else "Wheel turns  ·  %s tips  ·  %s throws" % [Settings.key_name("rotate"), Settings.key_name("flashlight")], "prompt": "[E]  Set it down" if put.ok else put.why, "act": set_down}
	var best: Thing = null; var bt := reach; var bd := INF
	var walled: bool = game.look_hit.get("obj") is WorldData.Box and String(game.look_hit.obj.tag) in ["wall", "door", "window"]
	for t in near(eye + fwd * 1.2, 2.0):
		if not t.rest: continue
		var c := middle(t) - eye; var a := c.dot(fwd)
		if a < 0.15 or a > reach or (walled and a > wall_t + 0.05): continue
		var h := _half(t.s.id, t.b); var off := (c - fwd * a).length() - (h.x + h.y + h.z) / 3.0
		if off > 0.035: continue
		var score := off + a * 0.01
		if score < bd: bd = score; best = t; bt = a
	if best == null or not _seen(eye, middle(best), best): return {}
	var acts := acts_for(best); var t0 := maxf(0.01, minf(bt, wall_t) - 0.7)
	return {"t": t0, "key": "thing%d" % best.get_instance_id(), "title": title(best.s), "note": note(best.s), "actions": acts, "prompt": "[E]  " + String(acts[0].label), "act": acts[0].act, "thing": best}

## nothing of the furniture stands between the eye and it
func _seen(eye: Vector3, at: Vector3, t: Thing) -> bool:
	var d := at - eye; var l := d.length(); d /= l; var fixes := _fixes((eye + at) * 0.5, l * 0.5 + 1.2); var stop := l - _half(t.s.id, t.b).length() - 0.03
	var k := 0.2
	while k < stop:
		var q := eye + d * k
		for f in fixes:
			if q.x < f.mn.x or q.x > f.mx.x or q.z < f.mn.z or q.z > f.mx.z or q.y < f.mn.y or q.y > f.mx.y: continue
			var sh := PropShape.of(f.kind)
			if sh != null and sh.solid(f.basis.inverse() * (q - f.pos)): return false
		k += 0.04
	return true

func mod_input(ev: InputEvent) -> bool:
	if look != null:
		if ev is InputEventMouseMotion:
			look.rot = Vector2(float(look.rot.x) + ev.relative.x * 0.008, clampf(float(look.rot.y) + ev.relative.y * 0.008, -2.2, 2.2)); return true
		if ev is InputEventMouseButton and ev.pressed:
			match ev.button_index:
				MOUSE_BUTTON_WHEEL_UP: look.zoom = maxf(0.6, float(look.zoom) * 0.92)
				MOUSE_BUTTON_WHEEL_DOWN: look.zoom = minf(1.6, float(look.zoom) * 1.08)
				_: end_look()
			return true
		if ev is InputEventKey and ev.pressed and not ev.echo and float(look.t) > 0.15: end_look(); return true
		if ev is InputEventJoypadButton and ev.pressed: end_look(); return true
		return false
	if put == null: return false
	if ev is InputEventMouseButton and ev.pressed:
		match ev.button_index:
			MOUSE_BUTTON_WHEEL_UP: put.yaw = float(put.yaw) + PI / 12.0
			MOUSE_BUTTON_WHEEL_DOWN: put.yaw = float(put.yaw) - PI / 12.0
			MOUSE_BUTTON_LEFT: set_down()
			MOUSE_BUTTON_RIGHT: cancel_place()
			_: return false
		return true
	if ev.is_pressed() and not ev.is_echo():
		if Settings.is_action(ev, "rotate"): put.tip = (int(put.tip) + 1) % 3; return true
		if Settings.is_action(ev, "flashlight"): throw(); return true
		if Settings.is_action(ev, "pause"): cancel_place(); return true
	return false

func mod_blocks_control() -> bool: return look != null
func mod_blocks_target() -> bool: return look != null
func mod_blocks_attack() -> bool: return look != null or put != null

func mod_process(dt: float, _dt_min: float, _ui_open: bool) -> void:
	for t in _moving.duplicate():
		var left := minf(dt, 0.1)
		while left > 0.0 and _moving.has(t): _fall(t, minf(left, 1.0 / 60.0)); left -= 1.0 / 60.0
	if put != null: _step_place(dt)
	if look != null: _step_look(dt)
	_slow -= dt
	if _slow > 0.0: return
	_slow = 0.35
	var P: Vector3 = game.player.pos; var h = home()
	if h != null:
		for f in h.near(P, SEE + 4.0):
			if f.i >= 0 and not _laid.has(f.i) and LAID.has(f.kind): _laid[f.i] = true; _lay_out(f)
	var made := 0
	for t in things:
		var d: float = t.pos.distance_squared_to(P)
		if t.node == null and d < SEE * SEE and made < 14: _show(t); made += 1
		elif t.node != null and d > (SEE + 8.0) * (SEE + 8.0) and t.rest: t.node.queue_free(); t.node = null; t.lamp = null
		if t.on:
			t.s.dur = maxf(0.0, float(t.s.dur) - 0.35 * 0.12)
			if float(t.s.dur) <= 0.0: t.on = false; _light_up(t)
	if made >= 14: _slow = 0.03

func mod_save() -> Variant:
	if put != null: cancel_place()
	var rows: Array = []
	for t in things:
		if t.seed != "" and not t.on: continue
		var q: Quaternion = t.goal if not t.rest and t.turn < 1.0 else t.b.get_rotation_quaternion()
		var y: float = t.pos.y if t.rest else WorldData.ground_y(t.pos.x, t.pos.z, t.pos.y + 0.1)
		rows.append({"s": t.s.duplicate(true), "p": [t.pos.x, y, t.pos.z], "q": [q.x, q.y, q.z, q.w], "t": t.since, "o": t.on, "k": t.seed})
	return {"seed": seed_n, "taken": taken.keys(), "list": rows}

func mod_load(o) -> void:
	for t in things.duplicate(): remove(t)
	things = []; cells = {}; taken = {}; _laid = {}; _moving = []
	if not o is Dictionary: return
	seed_n = int(o.get("seed", seed_n))
	for k in o.get("taken", []): taken[String(k)] = true
	for r in o.get("list", []):
		var s: Dictionary = r.s.duplicate(); s.n = int(s.n); s["uid"] = int(s.get("uid", Inventory.new_uid())); Inventory.bump_uid(s.uid)
		if not Items.exists(s.id): continue
		if String(r.get("k", "")) != "": taken[String(r.k)] = true
		var t := add(s, Vector3(r.p[0], r.p[1], r.p[2]), Basis(Quaternion(r.q[0], r.q[1], r.q[2], r.q[3]).normalized())); t.since = float(r.t); t.on = bool(r.get("o", false))
