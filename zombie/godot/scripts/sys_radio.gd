extends Node3D
## The pocket radio. A dial from 87 to 108 and what is still on the air: the emergency loop (which tells the truth about
## the weather and the relief flights), an old man on the far ridge who talks in the evenings, a music station nobody
## switched off, a convoy, and one day the settlement itself. It eats its batteries and the dead can hear it.
##   on, freq                 what it is doing; the radio is a stack in the pack {id: "radio", dur, freq, on, vol}
##   ahead_text() -> String   the forecast line that is true now

const T := preload("res://scripts/radio_text.gd")
const U := preload("res://scripts/sys_util.gd")
const Face := preload("res://scripts/ui_radio.gd")
const LO := 87.0
const HI := 108.0
const CLEAR := 0.12                     # MHz from the station at which it is clean
const GONE := 0.55                      # and at which there is nothing left of it

var game
var known := {}                         # station id -> true once somebody has been heard on it
var heard_last := false                 # Walt's last broadcast before the walk
var paid := false                       # what he left has been put in the toolbox
var _prog: Array = []                   # what the station is saying: [[who, text], ...]
var _i := 0
var _t := 0.0
var _station := ""
var _day := -1
var _hiss: AudioStreamPlayer3D
var _tune: AudioStreamPlayer3D
var _tunes: Array = []
var _noise_t := 0.0
var _mood_t := 0.0
var _q := 0.0
var _key := RefCounted.new()
var _advice := 0
var _told := false                      # that cars have one

func _ready() -> void:
	_hiss = _loop("res://assets/sfx/loop_radio.wav"); _tune = _loop("")
	for i in 2:
		var p := "res://assets/music/valley_gold_%d.ogg" % i
		if ResourceLoader.exists(p): _tunes.append(load(p))

func _loop(path: String) -> AudioStreamPlayer3D:
	var p := AudioStreamPlayer3D.new(); p.bus = "SFX"; p.unit_size = 1.6; p.max_distance = 18.0; p.panning_strength = 0.4; add_child(p)
	if path != "" and ResourceLoader.exists(path):
		var st = load(path).duplicate()
		if st is AudioStreamWAV: st.loop_mode = AudioStreamWAV.LOOP_FORWARD; st.loop_begin = 0; st.loop_end = int(st.get_length() * st.mix_rate)
		p.stream = st
	return p

func mod_started(new_game: bool) -> void:
	if new_game: _told = false; known = {}; heard_last = false; paid = false
	_cut()
	if new_game:                                                       # one is always waiting in the cabin you wake up in
		var c = _box_near(game.player.pos, ["desk", "dresser", "counter", "toolbox", "wardrobe"])
		if c != null: _slip(c, {"id": "radio", "n": 1, "dur": 70.0, "freq": 89.4, "vol": 0.7})

func mod_save() -> Variant: return {"told": _told, "known": known.keys(), "last": heard_last, "paid": paid}
func mod_load(d) -> void:
	if not d is Dictionary: return
	known = {}
	for k in d.get("known", []): known[String(k)] = true
	_told = bool(d.get("told", false)); heard_last = bool(d.get("last", false)); paid = bool(d.get("paid", false))

## the container of one of these kinds nearest to a place (kinds in order of liking)
func _box_near(at: Vector3, kinds: Array, reach := 11.0):
	var best = null; var bd := INF
	for c in game.world.containers:
		var k := kinds.find(String(c.get("kind_id", "")))
		if k < 0: continue
		var q := Vector2(float(c.pos[0]) - at.x, float(c.pos[2]) - at.z).length()
		if q < reach and q + k * 4.0 < bd: bd = q + k * 4.0; best = c
	return best

func _slip(c: Dictionary, row: Dictionary) -> void:
	var l: Array = (c.get("stacks", []) as Array).duplicate(); l.append(row); c["stacks"] = l
	if c.has("inv"):
		var keep: float = c.inv.capacity; c.inv.capacity = INF; c.inv.add(String(row.id), int(row.n), row); c.inv.capacity = keep

# ------------------------------------------------------------------ the set itself
func radio(): return game.player.inv.find("radio")
## the one that is heard: the car's, when it is on and there is a battery to feed it, or the one in the pocket
func the_one():
	var v = game.modules.get("sys_vehicles"); var c = v.driving if v != null else null
	if c != null and c.radio.on:
		if c.parts.has("battery") and c.parts.charge > 0.03: c.radio["dur"] = 100.0; return c.radio
		c.radio.on = false
	return radio()

## the wheel turned at the dashboard: on to the next station, and off past the last
func car_dial(c, dir: int) -> void:
	if not c.parts.has("battery") or c.parts.charge <= 0.03: Sfx.play("switch", {"volume": 0.5}); game.hud.notify("The radio stays dark. No battery to feed it.", "bad"); return
	var stops: Array = []
	for st in T.STATIONS: if on_air(String(st.id)): stops.append(float(st.freq))
	var r: Dictionary = c.radio
	if not r.on: r.on = true; r.freq = stops[0] if dir > 0 else stops[-1]; Sfx.play("radio_click")
	else:
		var i := -1
		for k in stops.size(): if absf(stops[k] - float(r.freq)) < 0.2: i = k
		i += dir if i >= 0 or dir > 0 else stops.size()
		if i < 0 or i >= stops.size(): r.on = false; _cut(); Sfx.play("radio_click"); game.hud.notify("Radio off.", ""); return
		r.freq = stops[i]; Sfx.play("radio_sweep", {"volume": 0.5})
	var st := station_at(float(r.freq)); game.hud.notify("%.1f  ·  %s" % [float(r.freq), String(st.name) if known.has(st.id) else "somebody"], "")

func playing() -> bool:
	var s = the_one(); return s != null and bool(s.get("on", false)) and float(s.get("dur", 0.0)) > 0.0

func mod_use(s: Dictionary, _d: Dictionary) -> bool:
	if String(s.id) != "radio": return false
	open(); return true

func item_acts(s: Dictionary, _slot := "") -> Array:
	if String(s.id) != "radio": return []
	var out := [{"label": "Switch it off" if playing() else "Switch it on", "off": "" if float(s.get("dur", 0.0)) > 0.0 else "The battery is flat", "act": func() -> void: toggle(); game.hud.refresh()}]
	if game.player.inv.count("battery") > 0 and float(s.get("dur", 0.0)) < 90.0: out.append({"label": "New battery", "act": fresh_battery})
	return out

func toggle() -> void:
	var s = the_one()
	if s == null: return
	if float(s.get("dur", 0.0)) <= 0.0: Sfx.play("switch"); game.hud.notify("The radio is dead. It wants a battery.", "bad"); s["on"] = false; return
	s["on"] = not bool(s.get("on", false)); Sfx.play("radio_click")
	if not s.on: _cut()

func fresh_battery() -> void:
	var s = radio()
	if s == null or game.player.inv.count("battery") < 1: return
	game.player.inv.remove("battery", 1); s["dur"] = 100.0; Sfx.play("lock_click"); game.hud.notify("Fresh battery in the radio.", "good"); game.hud.refresh()

func tune(f: float) -> void:
	var s = radio()
	if s == null: return
	var was := float(s.get("freq", 89.4)); s["freq"] = snappedf(clampf(f, LO, HI), 0.05)
	if absf(float(s.freq) - was) > 0.001 and playing() and randf() < 0.35 and signal_at(float(s.freq)) < 0.7: Sfx.play("radio_sweep", {"volume": 0.5 * float(s.get("vol", 0.7))})

func open() -> void:
	if radio() == null: return
	var v: VBoxContainer = U.open(game, "radio", 640.0, 430.0, "Pocket radio", false)
	var f := Face.new(); f.sys = self; f.game = game; f.size_flags_vertical = Control.SIZE_EXPAND_FILL; f.size_flags_horizontal = Control.SIZE_EXPAND_FILL; v.add_child(f)

## the station the dial is nearest to, whether or not it is on the air
func station_at(f: float) -> Dictionary:
	var best: Dictionary = T.STATIONS[0]
	for s in T.STATIONS: if absf(float(s.freq) - f) < absf(float(best.freq) - f): best = s
	return best

## 0 nothing but hiss .. 1 clean
func signal_at(f: float) -> float:
	var s := station_at(f)
	if not on_air(String(s.id)): return 0.0
	var k := 1.0 - smoothstep(CLEAR, GONE, absf(float(s.freq) - f))
	if game.modules.has("weather") and game.modules.weather.kind in ["storm", "blizzard"]: k *= 0.72 + 0.2 * sin(game.time * 3.1) * sin(game.time * 1.3)
	return k

func on_air(id: String) -> bool:
	match id:
		"walt":
			if _walt().is_empty(): return false
			var h: float = game.hours()
			return (h >= 6.5 and h < 9.0) or (h >= 17.5 and h < 23.0)
		"convoy": return not _convoy().is_empty()
		"town": return game.modules.has("sys_town") and not game.modules.sys_town.build.of("radio_tower").is_empty()
	return true

func _herd() -> bool:
	var e = game.modules.get("sys_events"); return e != null and e.herd != null

func _story(k: String) -> Array:
	var s = game.modules.get("sys_story"); return s.on_air(k) if s != null else []

func _walt() -> Array:
	var now := _story("walt"); if not now.is_empty(): return now
	var d: int = game.day() - 1
	if game.hours() < 9.0: d -= 1                        # mornings he says last night's again
	if d < 0: return []
	var l: Array = T.WALT[mini(d, T.WALT.size() - 1)]
	return [] if l[0] is String and l[0] == "…" else l
func _convoy() -> Array:
	var now := _story("convoy"); if not now.is_empty(): return now
	var d: int = game.day(); var k := 0 if d <= 2 else (1 if d <= 4 else (2 if d <= 6 else (3 if d <= 9 else (4 if d <= 12 else 5))))
	var l: Array = T.CONVOY[k]
	return [] if l[0] is String else l

# ------------------------------------------------------------------ programmes
func _one(l: Array) -> String: return l[randi() % l.size()]

func ahead_text() -> String:
	var w = game.modules.get("weather"); var k := "clear"
	if w != null: k = w.ahead()
	return "wx_" + (k if T.LOOP.has("wx_" + k) else "clear")

func flight_text() -> String:
	var l = game.modules.get("sys_loot")
	if l == null: return ""
	if l.drop != null: return "flight_down" if l.drop.phase == "down" else ""
	var d := int(l.next_drop / 1440.0) - int(game.game_min / 1440.0)
	return "flight_today" if d == 0 else ("flight_tomorrow" if d == 1 else "")

func programme(id: String) -> Array:
	var out: Array = []
	match id:
		"loop":
			out.append(["", _one(T.LOOP.intro)]); out.append(["", _one(T.LOOP[ahead_text()])])
			if _herd(): out.append(["", _one(T.LOOP.herd)])
			var c: float = game.ambient_temp()
			if c < 0.0: out.append(["", T.LOOP.cold[0]])
			elif c > 26.0: out.append(["", T.LOOP.warm[0]])
			var f := flight_text()
			if f != "": out.append(["", T.LOOP[f][0]])
			for i in 2: out.append(["", T.LOOP.advice[_advice % (T.LOOP.advice.size() - 1)]]); _advice += 1
			out.append(["", T.LOOP.advice[-1]])
		"gold":
			var l: Array = T.GOLD.duplicate(); l.shuffle()
			for i in 2: out.append(["", l[i]])
			out.append(["♪", ""])
		"walt":
			if _herd(): out = _lines(T.RIDGE.herd)
			out.append_array(_lines(_walt()))
		"convoy": out = _lines(_convoy())
		"town":
			for x in preload("res://scripts/people_talk.gd").SAY.radio_town: out.append(["", x])
	return out

func _lines(l: Array) -> Array:
	return l.map(func(x) -> Array: return [String(x[0]), String(x[1])] if x is Array else ["", String(x)])

func _cut() -> void:
	if game != null and game.modules.has("voices"): game.modules.voices.stop(_key)
	_prog = []; _i = 0; _t = 0.0; _station = ""
	if _hiss != null: _hiss.stop()
	if _tune != null: _tune.stop()

# ------------------------------------------------------------------ every frame
func mod_process(dt: float, dt_min: float, _ui: bool) -> void:
	if heard_last and not paid: _leave()
	var veh = game.modules.get("sys_vehicles")
	if not _told and veh != null and veh.driving != null and not veh.driving.wreck(): _told = true; game.hud.notify("There is a radio in the dash. The mouse wheel turns it.", "")
	if not playing():
		if _hiss.playing or _station != "": _cut()
		return
	var s = the_one(); var car: bool = s != radio(); var p = game.player; var vol := float(s.get("vol", 0.7)); var f := float(s.get("freq", 89.4))
	if car: game.modules.sys_vehicles.driving.parts.charge = maxf(0.0, game.modules.sys_vehicles.driving.parts.charge - (0.0 if game.modules.sys_vehicles.driving.started else dt_min / 1500.0))
	else: s["dur"] = maxf(0.0, float(s.dur) - dt_min * 100.0 / (60.0 * 30.0) * (0.6 + 0.6 * vol))
	if s.dur <= 0.0: game.hud.notify("The radio dies with a small sigh.", "bad"); s["on"] = false; _cut(); return
	var at: Vector3 = p.pos + Vector3(0, 1.05, 0) + Basis(Vector3.UP, p.yaw) * Vector3(0.22, 0, -0.1)
	if car: at = p.eye() + Basis(Vector3.UP, p.yaw) * Vector3(0.25, -0.35, -0.7)
	var st := station_at(f); _q = signal_at(f)
	# ---- hiss under everything, loud between stations
	var amp := float(Settings.v("voice_vol")) * float(Settings.v("sfx_vol")) * vol
	_hiss.global_position = at; _tune.global_position = at
	if not _hiss.playing and _hiss.stream != null: _hiss.play()
	_hiss.volume_db = linear_to_db(maxf(0.0001, amp * lerpf(0.5, 0.035, _q))) + 2.0
	_tune.volume_db = linear_to_db(maxf(0.0001, amp * _q * 0.9)) + 2.0
	# ---- the dead have ears
	var phones: bool = not car and p.inv.count("earphones") > 0
	_noise_t -= dt
	if _noise_t <= 0.0:
		_noise_t = 4.0
		if not phones and vol > 0.05: game.make_noise(p.pos, 3.0 + 11.0 * vol)
	# ---- the programme
	var id := String(st.id) if _q > 0.05 else ""
	if id != _station or (_station != "" and _day != game.day() and _i >= _prog.size()):
		game.modules.voices.stop(_key); _tune.stop(); _station = id; _day = game.day(); _prog = programme(id) if id != "" else []; _i = 0; _t = 0.5
	if _station == "": return
	game.modules.voices.move(_key, at, _q * vol * 1.15)
	_mood_t -= dt
	if _mood_t <= 0.0 and _q > 0.6:
		_mood_t = 12.0; p.stats.bored = maxf(0.0, p.stats.bored - 4.0)
		p.stats.feel({"walt": "A voice on the radio", "gold": "Music on the radio", "town": "Our own voice on the radio"}.get(_station, "The radio, for company"), -2.0 if _station in ["walt", "gold", "town"] else -0.6)
		if _station in ["gold", "walt"] and not phones and game.modules.has("sys_town"): _company(p)
	_t -= dt
	if _t > 0.0: return
	if _i >= _prog.size():
		if _station in ["convoy", "walt"] and _q > 0.4 and not _prog.is_empty() and game.modules.has("sys_story"): game.modules.sys_story.heard(_station)
		if _station == "walt" and _q > 0.5 and game.day() >= 11 and T.WALT[10] == _walt() and not heard_last:
			heard_last = true; game.hud.notify("South-west of the town, in the trees. You know the place he means.", "good")
			UiMap.markers.append({"x": -180.0, "z": 180.0})
		_prog = programme(_station); _i = 0; _t = {"loop": 6.0, "gold": 1.0, "walt": 26.0, "convoy": 14.0, "town": 18.0}.get(_station, 8.0); return
	var l: Array = _prog[_i]; _i += 1
	if l[0] == "♪":
		if _tunes.is_empty(): _t = 4.0; return
		_tune.stream = _tunes[randi() % _tunes.size()]; _tune.play(); _t = _tune.stream.get_length() + 1.0
		if _q > 0.3: known[_station] = true
		return
	var secs: float = game.modules.voices.air(_key, String(l[1]) if _station != "town" else "town:" + String(l[1]), at, _q * vol * 1.15)
	if secs <= 0.0: secs = 2.0 + String(l[1]).length() * 0.055
	_t = secs + (0.9 if _station in ["walt", "town"] else 0.6)
	if _q > 0.3 and not known.has(_station): known[_station] = true
	_say(through(String(l[1]), _q), secs + 0.4)

func _say(t: String, secs: float) -> void:
	if game.modules.has("sys_home") and not game.hud.is_open(): game.modules.sys_home.caption(t, secs)
	line = t; line_t = secs
var line := ""                          # what the face shows
var line_t := 0.0
func _process(dt: float) -> void: line_t = maxf(0.0, line_t - dt)

## what comes through a bad signal: words go missing
func through(t: String, q: float) -> String:
	if q > 0.82: return t
	var out := PackedStringArray(); var gap := false
	for w in t.split(" "):
		if randf() < q * 1.15: out.append(w); gap = false
		elif not gap: out.append("…"); gap = true
	return " ".join(out)

## people nearby like it
func _company(p) -> void:
	var town = game.modules.sys_town
	for r in town.people.list:
		if r.dead or r.hidden or not r.recruited or r.pos.distance_squared_to(p.pos) > 64.0: continue
		preload("res://scripts/people.gd").think(r.p, game.game_min, "radio", "Listened to the radio with you", 5, 14)

## an old man keeps his word
func _leave() -> void:
	if game.day() < 12 and not (game.day() == 11 and game.hours() >= 23.0): return
	var c = _box_near(Vector3(-180, 0, 180), ["toolbox", "dresser", "counter", "desk", "wardrobe"], 14.0)
	paid = true
	if c == null: return
	for row in [{"id": "walts_note", "n": 1}, {"id": "serum", "n": 1}, {"id": "ammo_rifle", "n": 24}, {"id": "jerky", "n": 6}, {"id": "battery", "n": 6}, {"id": "seeds_tomato", "n": 8}, {"id": "antibiotics", "n": 2}, {"id": "earphones", "n": 1}]: _slip(c, row)
