extends Node
## The first minutes, and everything learnt after them.
##
## The opening: you come round in the cabin's bed. It only plays for a new life begun from the menu (`begin()`), and any
## key gets you up at once.
##
## The lessons: a short card the first time something matters (blood, the dark, a smell on the wind, a car), never
## before it does and never twice in one life. "Hints" in Settings turns them off. {name} in a text is drawn as the
## key, or the button, that action has now.

const LINES := [["Three weeks since the sirens stopped.", 0.8, 4.2], ["Yesterday the town went quiet.", 4.7, 8.0]]
const BLACK := 8.4                        # seconds before the eyes open
const BED := Vector3(-174.71, 0.99, -208.11)
const UP := Vector3(-176.35, 0.99, -207.65)
## seconds after the eyes open: where the head is, yaw, pitch, roll
const PATH := [
	[0.0, Vector3(-174.72, 1.80, -208.78), PI + 0.10, 1.16, 0.10],
	[2.6, Vector3(-174.72, 1.80, -208.78), PI - 0.02, 1.08, 0.06],
	[4.4, Vector3(-174.74, 1.83, -208.74), PI + 0.62, 0.42, -0.10],
	[6.2, Vector3(-174.80, 1.86, -208.70), PI + 0.50, 0.36, -0.06],
	[7.8, Vector3(-174.98, 2.20, -208.22), PI + 0.10, -0.16, 0.05],
	[9.4, Vector3(-175.42, 2.16, -208.02), PI * 1.5 - 0.35, -0.62, 0.02],
	[11.2, Vector3(-175.52, 2.14, -207.98), PI * 1.5 - 0.30, -0.55, 0.0],
	[13.0, Vector3(-176.20, 2.58, -207.70), PI + 0.42, -0.06, -0.02],
	[14.0, Vector3(-176.35, 2.61, -207.65), PI + 0.35, -0.04, 0.0],
]
## [id, title, what to do about it]
const LESSONS := {
	"walk": ["Getting about", "{move} to walk, {sprint} to run, {crouch} to go quietly."],
	"use": ["Things to use", "Tap {interact} for the first thing named. Hold it for everything else that can be done."],
	"search": ["Searching", "Click to take, {take_all} for all of it. Weight slows you down; a bag helps."],
	"arm": ["Something in your hands", "{attack} swings. {aim} shoves them back. Only the head ends it."],
	"gun": ["Loud", "Hold {aim} to look along the sights, {reload} to load. A shot is heard streets away, and it brings them."],
	"near": ["It has not noticed you", "They see, hear and smell. Go low with {crouch}, stay downwind, and come from behind with a blade."],
	"chase": ["Seen", "Shut a door between you. Break the line of sight, then be quiet: they search where they last saw you."],
	"down": ["It is on the ground", "Finish it while it lies there. {attack} from above."],
	"bleed": ["You are bleeding", "{bandage} dresses the worst of it. Later look closer with {health}: a wound that was never cleaned goes bad."],
	"bite": ["Bitten", "That is the grey fever. It takes days. Rest, eat, and find out who knows about serum."],
	"hungry": ["Hungry", "Open your pack with {inventory} and eat. Meat, bread and greens each do a different job."],
	"thirsty": ["Thirsty", "Taps run while the mains last. Boil what comes out of the river."],
	"tired": ["Worn out", "Sleep in a bed or on a bedroll, behind a shut door."],
	"dark": ["Night", "They see less in the dark, and so do you. {flashlight} for a light; it is seen from far off too."],
	"wet": ["Soaked through", "Wet clothes chill you. Get under a roof, by a fire, or change."],
	"heavy": ["Too much to carry", "Put it down, make two trips, or use a cart or a car."],
	"dirty": ["Filthy", "Dirt gets into wounds and the dead can smell you. Wash at a tap or in the river."],
	"stink": ["The smell", "What you kill stays where it falls and rots. Drag it away, bury it or burn it."],
	"car": ["A car", "All of it is real: battery, plugs, belts, tyres, petrol. Open the hood before you trust it."],
	"person": ["Somebody alive", "Talk to them. Hold {interact} for more than hello. People remember how they were treated."],
	"build": ["Building", "{build} opens what you can put up. Walls first, then a door that shuts."],
	"works": ["Works", "{machines} for bores, furnaces, presses and the wire between them. The ground here has iron in it."],
	"grid": ["The power is out", "It will not be back. Fridges warm up, pumps stop. A generator can run a house, or a whole street."],
}
const SECS := 9.0

var game
var on := false                           # the opening is playing
var seen := {}
var _t := 0.0; var _lids: Lids; var _card: Lesson; var _tick := 0.0; var _gap := 0.0; var _queue: Array = []; var _hold := 0.0; var _did := {}

func _ready() -> void: pass

func mod_started(new_game: bool) -> void:
	if new_game: seen = {}
	_queue = []; _gap = 6.0
	if _lids == null:
		_lids = Lids.new(); _lids.mouse_filter = Control.MOUSE_FILTER_IGNORE; game.hud.root.add_child(_lids); _lids.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT); _lids.visible = false
		_card = Lesson.new(); _card.mouse_filter = Control.MOUSE_FILTER_IGNORE; game.hud.play.add_child(_card); _card.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT); _card.visible = false
	_card.stop()

func mod_save() -> Dictionary: return {"seen": seen.keys()}
func mod_load(o) -> void:
	seen = {}
	if o is Dictionary:
		for k in o.get("seen", []): seen[String(k)] = true

# ------------------------------------------------------------------ the opening
func begin() -> void:
	on = true; _t = 0.0; _did = {}; _hold = 0.0
	var p = game.player; p.pos = UP; p.yaw = PI + 0.35; p.pitch = -0.04; p.vel = Vector3.ZERO
	game.hud.play.modulate.a = 0.0; _lids.visible = true; _lids.open = 0.0; _lids.line = ""; _lids.queue_redraw()

func finish() -> void:
	if not on: return
	on = false; var p = game.player; p.pos = UP; p.yaw = PI + 0.35; p.pitch = -0.04
	_lids.leave = 0.35 if _lids.open < 0.9 else 0.01
	var tw := create_tween(); tw.tween_property(game.hud.play, "modulate:a", 1.0, 0.8)
	var st = game.modules.get("sys_story")
	if st != null: st._show("DAY 1", "The cabin above the valley", "", 5.5)
	_gap = 7.0; tell("walk")

func _path(t: float) -> Array:
	var i := 0
	while i < PATH.size() - 2 and t > float(PATH[i + 1][0]): i += 1
	var a: Array = PATH[i]; var b: Array = PATH[i + 1]; var k := smoothstep(0.0, 1.0, clampf((t - float(a[0])) / (float(b[0]) - float(a[0])), 0.0, 1.0))
	var pa: Vector3 = a[1]; var pb: Vector3 = b[1]
	return [pa.lerp(pb, k), lerpf(a[2], b[2], k), lerpf(a[3], b[3], k), lerpf(a[4], b[4], k)]

func _once(k: String, at: float, t: float) -> bool:
	if t < at or _did.has(k): return false
	_did[k] = true; return true

func _opening(dt: float) -> void:
	_t += dt; var line := ""; var la := 0.0
	for l in LINES:
		if _t >= float(l[1]) and _t <= float(l[2]):
			line = l[0]; la = smoothstep(0.0, 0.7, _t - float(l[1])) * smoothstep(0.0, 0.6, float(l[2]) - _t)
	_lids.line = line; _lids.line_a = la; _lids.skip = clampf(_t - 1.2, 0.0, 1.0) * (1.0 - smoothstep(16.0, 18.0, _t))
	if _once("wind", 0.3, _t): Sfx.play("amb_creak", {"volume": 0.5})
	if _once("dog", 3.1, _t): Sfx.play("amb_dog", {"volume": 0.22, "pitch": 0.9})
	if _once("far", 6.4, _t): Sfx.play("amb_horde", {"volume": 0.25})
	var u := _t - BLACK
	if _once("breath", 0.0, u): Sfx.play("breath", {"volume": 0.5})
	if _once("creak", 5.4, u): Sfx.play("amb_creak", {"volume": 0.7})
	if _once("scream", 3.4, u): Sfx.play("amb_scream", {"volume": 0.16, "pitch": 0.9})
	if _once("breath2", 7.0, u): Sfx.play("breath", {"volume": 0.45, "pitch": 0.92})
	if _once("floor", 12.2, u): Sfx.play("amb_creak", {"volume": 0.6, "pitch": 1.15})
	# the lids: a flutter, shut again, then open with a blink or two
	var o := 0.0
	if u > 0.0:
		o = 0.34 * smoothstep(0.0, 0.5, u) * (1.0 - smoothstep(0.6, 0.9, u))
		o = maxf(o, 0.62 * smoothstep(1.3, 2.0, u) * (1.0 - smoothstep(2.2, 2.45, u)))
		o = maxf(o, smoothstep(2.6, 3.8, u))
		for b in [5.3, 5.7, 10.2]: o *= 1.0 - (1.0 - smoothstep(0.0, 0.11, absf(u - float(b)))) * 0.95
	_lids.open = o; _lids.queue_redraw()
	if u >= float(PATH[-1][0]): finish()

func mod_input(ev: InputEvent) -> bool:
	if not on: return false
	if _t > 0.6 and (ev is InputEventKey or ev is InputEventMouseButton) and ev.pressed and not ev.is_echo(): finish()
	return true
func mod_blocks_control() -> bool: return on
func mod_blocks_target() -> bool: return on
func mod_blocks_attack() -> bool: return on
func mod_hides_arms() -> bool: return on
func mod_camera(cam: Camera3D, _dt: float) -> bool:
	if not on: return false
	var c := _path(_t - BLACK); var at: Vector3 = c[0]; var b := sin(_t * 1.5)
	cam.position = at + Vector3(0, 0.006 * b, 0); cam.rotation = Vector3(float(c[2]) + 0.006 * b, float(c[1]) + 0.004 * sin(_t * 0.7), float(c[3])); return true

# ------------------------------------------------------------------ the lessons
func tell(k: String) -> void:
	if seen.has(k) or not LESSONS.has(k): return
	seen[k] = true
	if bool(Settings.v("tips")): _queue.append(k)

func mod_process(dt: float, _dt_min: float, _ui: bool) -> void:
	if on: _opening(dt); return
	if _lids != null and _lids.visible and _lids.leave <= 0.0: _lids.visible = false
	_gap = maxf(0.0, _gap - dt)
	if not _queue.is_empty() and _gap <= 0.0 and _card.t <= 0.0 and not game.hud.is_open():
		_card.show_it(LESSONS[_queue[0]][0], LESSONS[_queue[0]][1], SECS); _queue.remove_at(0); _gap = SECS + 5.0
	_tick -= dt
	if _tick <= 0.0: _tick = 0.45; _look()

func mod_opened(_c) -> void: tell("search")

func _look() -> void:
	var p = game.player; var s = p.stats; var hud = game.hud
	if s.dead or p.sleeping: return
	if game.target != null and not hud.is_open(): tell("use")
	var es = p.equipped_stack()
	if es != null and Items.def(es.id).has("weapon"): tell("gun" if Items.def(es.id).weapon.has("ammo") else "arm")
	if s.bleeding() > 0.08: tell("bleed")
	if s.knox_infected: tell("bite")
	if s.hunger < 45.0: tell("hungry")
	if s.thirst < 45.0: tell("thirsty")
	if s.fatigue > 65.0: tell("tired")
	if s.wetness > 0.45 or s.clothes_wet > 0.55: tell("wet")
	if s.filth > 0.55: tell("dirty")
	if s.stink > 0.35: tell("stink")
	if p.weight_ratio() > 0.95: tell("heavy")
	var h: float = game.hours()
	if (h > 19.7 or h < 4.5) and not p.inside: tell("dark")
	if p.inv.count("hammer") > 0 and p.inv.count("plank") + p.inv.count("log") > 7: tell("build")
	if p.inv.count("iron_ore") + p.inv.count("scrap_metal") > 7: tell("works")
	var near := 1e9; var how := ""
	for z in game.zombies.list:
		if z.state == &"dead": continue
		var d: float = z.pos.distance_to(p.pos)
		if d < near: near = d; how = String(z.state)
	if near < 22.0 and how in ["idle", "wander", "feed"]: tell("near")
	if near < 14.0 and how in ["chase", "attack"]: tell("chase")
	if near < 3.5 and how == "down": tell("down")
	var v = game.modules.get("sys_vehicles")
	if v != null:
		for c in v.cars:
			if Vector2(c.pos.x - p.pos.x, c.pos.z - p.pos.z).length() < 5.0: tell("car"); break
	var t = game.modules.get("sys_town")
	if t != null and t.people != null:
		for r in t.people.list:
			if r.pos.distance_to(p.pos) < 7.0: tell("person"); break
	var home = game.modules.get("sys_home")
	if home != null and not home.grid_on: tell("grid")

# ------------------------------------------------------------------ what is drawn
## eyelids: two dark curves that meet, soft at the edge, and lines on the dark behind them
class Lids extends Control:
	var open := 0.0; var line := ""; var line_a := 0.0; var skip := 0.0; var leave := 0.0
	func _process(dt: float) -> void:
		if leave > 0.0: leave -= dt; open = move_toward(open, 1.0, dt * 3.5); line_a = 0.0; skip = 0.0; queue_redraw()
	func _draw() -> void:
		var w := size.x; var h := size.y; var u := h / 720.0; var o := pow(clampf(open, 0.0, 1.0), 0.85)
		if o < 0.995:
			var bow := h * 0.30 * o; var mid := h * 0.52; var gap := h * 0.86 * o
			for side in [-1.0, 1.0]:
				# soft: a few layers, each a little further into the opening and fainter
				for k in 9:
					var push := (float(k) - 1.0) * 13.0 * u * clampf(o * 6.0, 0.0, 1.0); var pts := PackedVector2Array(); var n := 28
					for i in n + 1:
						var x := float(i) / n; var c := 1.0 - pow(absf(x * 2.0 - 1.0), 2.2)
						pts.append(Vector2(x * w, mid + side * (gap * 0.62 + bow * c - push)))
					pts.append(Vector2(w, h * 0.5 + side * h)); pts.append(Vector2(0, h * 0.5 + side * h))
					draw_colored_polygon(pts, Color(0.012, 0.006, 0.006, 1.0 if k == 0 or o < 0.004 else 0.26))
		if line_a > 0.0: UiKit.text(self, "body", Vector2(0, h * 0.47), line, int(25 * u), Color(0.86, 0.83, 0.76, line_a), HORIZONTAL_ALIGNMENT_CENTER, w)
		if skip > 0.0: UiKit.text(self, "body", Vector2(0, h - 44 * u), "Any key to get up", int(14 * u), Color(0.6, 0.58, 0.53, 0.7 * skip), HORIZONTAL_ALIGNMENT_RIGHT, w - 36 * u)

## one lesson: a rule, a title, and a line or two with the keys drawn as keys
class Lesson extends Control:
	var a := ""; var b := ""; var t := 0.0; var n := 0.0
	func show_it(x: String, y: String, secs: float) -> void: a = x; b = y; t = secs; n = secs; visible = true; Sfx.play("ui_hover", {"volume": 0.5})
	func stop() -> void: t = 0.0; visible = false
	func _process(dt: float) -> void:
		if t <= 0.0: visible = false; return
		if not get_tree().paused: t -= dt
		queue_redraw()
	static func key_of(act: String) -> String:
		if act == "move":
			if Settings.pad != null and Settings.pad.using: return "Left stick"
			return Settings.key_name("forward") + Settings.key_name("left") + Settings.key_name("back") + Settings.key_name("right")
		return Settings.key_name(act)
	## words and keys laid out in lines no wider than `wide`: [{y, items: [[is_key, text, x]], w}]
	static func lay(s: String, fs: int, wide: float) -> Array:
		var sp := UiKit.text_w("body", " ", fs) + 1.0; var out: Array = [{"items": [], "w": 0.0}]
		for word in s.split(" "):
			var key := word.begins_with("{"); var txt := String(word); var tail := ""
			if key: var e := txt.find("}"); tail = txt.substr(e + 1); txt = key_of(txt.substr(1, e - 1))
			var w := UiKit.keycap_size(txt, fs - 3).x if key else UiKit.text_w("body", txt, fs)
			var tw := UiKit.text_w("body", tail, fs) if tail != "" else 0.0; var l: Dictionary = out[-1]
			if l.w > 0.0 and l.w + sp + w + tw > wide: l = {"items": [], "w": 0.0}; out.append(l)
			var x: float = l.w + (sp if l.w > 0.0 else 0.0); l.items.append([key, txt, x]); l.w = x + w
			if tail != "": l.items.append([false, tail, l.w + 1.0]); l.w += tw + 1.0
		return out
	func _draw() -> void:
		var u := maxf(size.y / 720.0, 0.8); var k := smoothstep(0.0, 0.45, n - t) * smoothstep(0.0, 0.6, t); var fs := int(16 * u)
		var lines := lay(b, fs, 500.0 * u); var lh := 27.0 * u; var h := 44.0 * u + lh * lines.size(); var w := UiKit.text_w("head", a.to_upper(), int(14 * u))
		for l in lines: w = maxf(w, l.w)
		w += 44.0 * u; var o := Vector2((size.x - w) * 0.5, size.y - 128.0 * u - h + (1.0 - k) * 10.0 * u)
		draw_rect(Rect2(o, Vector2(w, h)), Color(0.03, 0.03, 0.028, 0.74 * k)); draw_rect(Rect2(o, Vector2(2.0 * u, h)), Color(UiTheme.ACCENT, k)); draw_rect(Rect2(o + Vector2(0, h - 1.5 * u), Vector2(w * clampf(t / n, 0.0, 1.0), 1.5 * u)), Color(UiTheme.ACCENT, 0.55 * k))
		UiKit.text(self, "head", o + Vector2(22 * u, 9 * u), a.to_upper(), int(14 * u), Color(UiTheme.ACCENT2, k)); var y := o.y + 33.0 * u
		draw_set_transform(Vector2.ZERO)
		for l in lines:
			for it in l.items:
				if it[0]:
					if k > 0.4: UiKit.keycap(self, Vector2(o.x + 22 * u + float(it[2]), y - 1.0 * u), it[1], fs - 3)
				else: UiKit.text(self, "body", Vector2(o.x + 22 * u + float(it[2]), y), it[1], fs, Color(UiTheme.INK, k))
			y += lh
