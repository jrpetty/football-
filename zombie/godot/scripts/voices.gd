extends Node
## Speech. Everybody in town keeps one voice for life; the television and the radio have their own. A line comes out of
## the mouth of whoever says it, the lips follow the sound, and a wall or a shut door in between leaves only a murmur.
## The voices are made by zombie/scripts/voice/make.py: one pack per voice (Ogg Vorbis pieces end to end) and one index.
##   say(r, text)                     a person speaks; seconds it takes, 0 when nobody ever recorded that line
##   air(key, text, pos, gain)        something on the air, from a set at pos; key is whatever the set is known by
##   stop(key)   move(key, pos)   hush()

const DIR := "res://assets/voice/"
const FPS := 20.0                       # of the loudness curve the lips follow
const POOL := 10
const SHOUT := ["alarm", "flee", "fight", "hurt"]

var game
var _at := {}                           # voice -> [[offset, length, seconds, curve], ...]
var _line := {}                         # text -> number, of what people say
var _air := {}                          # the same for the air
var _files := {}
var _on: Array = []                     # {p, r, key, t, env, rate, gain, blocked}
var _t := 0.0

func _ready() -> void:
	if AudioServer.get_bus_index("Muffled") < 0:
		AudioServer.add_bus(); var i := AudioServer.bus_count - 1
		AudioServer.set_bus_name(i, "Muffled"); AudioServer.set_bus_send(i, "SFX")
		var lp := AudioEffectLowPassFilter.new(); lp.cutoff_hz = 620.0; lp.resonance = 0.4; AudioServer.add_bus_effect(i, lp)
	for i in POOL:
		var p := AudioStreamPlayer3D.new(); p.attenuation_model = AudioStreamPlayer3D.ATTENUATION_INVERSE_DISTANCE
		p.panning_strength = 1.1; p.bus = "SFX"; add_child(p)
		_on.append({"p": p, "r": null, "key": null, "t": 0.0, "env": "", "rate": 1.0, "gain": 1.0, "blocked": false})
	var f := FileAccess.open(DIR + "index.json", FileAccess.READ)
	if f == null: return
	var d = JSON.parse_string(f.get_as_text())
	if not d is Dictionary: return
	_at = d.at
	for i in d.lines.size(): _line[d.lines[i]] = i
	for i in d.air.size(): _air[d.air[i]] = i

func mod_started(_new: bool) -> void: hush()

## the voice someone has: by who they are, so it is the same after a load
func voice_of(p: Dictionary) -> String:
	var s := "f" if String(p.get("look", {}).get("sex", "m")) == "f" else "m"
	var h := absi(hash(String(p.first) + String(p.get("last", "")))); var old: bool = int(p.get("age", 30)) >= 54
	var k := 3 if old else h % 3
	for i in 4:
		var v := s + str((k + i) % 4)
		if _at.has(v): return v
	return ""

func pitch_of(p: Dictionary) -> float:
	var h := absi(hash(String(p.first) + "'" + String(p.get("last", "")))); return 0.94 + 0.12 * float(h % 101) / 100.0

func say(r, text: String) -> float:
	var v := voice_of(r.p)
	if v == "" or not _line.has(text): return 0.0
	var e: Array = _at[v][int(_line[text])]
	for i in 3:                                                                # (while the voices are still being made)
		if not e.is_empty(): break
		v = v[0] + str((int(v[1]) + 1) % 4)
		if _at.has(v): e = _at[v][int(_line[text])]
	if e.is_empty(): return 0.0
	var rate := pitch_of(r.p)
	for q in _on: if q.r == r: _end(q)
	var secs := float(e[2]) / rate
	if game.player.pos.distance_squared_to(r.pos) > 4900.0: return secs         # out of earshot, but it takes as long
	var q := _free(r.pos); q.r = r; q.rate = rate
	_start(q, v, e, _mouth(r), 1.0)
	return secs

func has_air(text: String) -> bool: return _at.has("air") and _air.has(text)

func air(key, text: String, pos: Vector3, gain := 1.0) -> float:
	stop(key)
	if not has_air(text): return 0.0
	var e: Array = _at.air[int(_air[text])]
	if e.is_empty(): return 0.0
	var q := _free(pos); q.key = key; q.rate = 1.0
	_start(q, "air", e, pos, gain)
	return float(e[2])

func stop(key) -> void:
	for q in _on: if q.key != null and is_same(q.key, key): _end(q)
func move(key, pos: Vector3, gain := -1.0) -> void:
	for q in _on:
		if q.key != null and is_same(q.key, key):
			q.p.global_position = pos
			if gain >= 0.0: q.gain = gain
func hush() -> void:
	for q in _on: _end(q)
## what is being said out loud now (for the tests)
func speaking() -> int:
	return _on.filter(func(q) -> bool: return q.t > 0.0).size()

func _bodies(): return game.zombies.bodies
func _free(pos: Vector3) -> Dictionary:
	var worst: Dictionary = _on[0]; var wd := -1.0; var ear: Vector3 = game.player.pos
	for q in _on:
		if q.t <= 0.0: return q
		var d: float = ear.distance_squared_to(q.p.global_position)
		if d > wd: wd = d; worst = q
	_end(worst)
	return worst

func _start(q: Dictionary, voice: String, e: Array, pos: Vector3, gain: float) -> void:
	if not _files.has(voice): _files[voice] = FileAccess.open(DIR + voice + ".bin", FileAccess.READ)
	var f: FileAccess = _files[voice]
	if f == null: return
	f.seek(int(e[0]))
	var st := AudioStreamOggVorbis.load_from_buffer(f.get_buffer(int(e[1])))
	if st == null: return
	var p: AudioStreamPlayer3D = q.p
	q.t = float(e[2]) / float(q.rate) + 0.05; q.env = String(e[3]) if e.size() > 3 else ""; q.gain = gain; q.len = q.t
	p.stream = st; p.pitch_scale = q.rate; p.global_position = pos
	q.blocked = WorldData.blocked(game.player.eye(), pos)
	_loud(q); p.play()

func _loud(q: Dictionary) -> void:
	var p: AudioStreamPlayer3D = q.p; var loud: bool = q.r != null and q.r.mode in ["fight", "flee"]
	p.bus = "Muffled" if q.blocked else "SFX"
	p.unit_size = 7.0 if loud else 3.2; p.max_distance = 75.0 if loud else 30.0
	p.volume_db = linear_to_db(maxf(0.0001, float(Settings.v("voice_vol")) * float(Settings.v("sfx_vol")) * float(q.gain))) + (5.0 if q.blocked else 8.0)

func _end(q: Dictionary) -> void:
	q.p.stop(); q.t = 0.0; q.key = null
	if q.r != null:
		if _bodies().has_body(q.r.body): _bodies().set_mouth(q.r.body, 0.0)
		q.r = null

func _mouth(r) -> Vector3:
	var h: float = 1.58 * float(r.p.get("look", {}).get("height", 1.0))
	if r.lying: h = 0.45
	elif r.clip in [&"sit", &"cower"]: h = 1.0
	return r.pos + Vector3(sin(r.yaw) * 0.12, h, cos(r.yaw) * 0.12)

func mod_process(dt: float, _dm: float, _ui: bool) -> void:
	_t -= dt; var check := _t <= 0.0
	if check: _t = 0.25
	for q in _on:
		if q.t <= 0.0: continue
		q.t -= dt
		var r = q.r
		if q.t <= 0.0 or (r != null and (r.dead or r.hidden)): _end(q); continue
		if r != null:
			q.p.global_position = _mouth(r)
			var i := int((float(q.len) - float(q.t)) * float(q.rate) * FPS); var s: String = q.env
			if _bodies().has_body(r.body): _bodies().set_mouth(r.body, float(s.substr(i, 1).hex_to_int()) / 15.0 if i >= 0 and i < s.length() else 0.0)
		if check: q.blocked = WorldData.blocked(game.player.eye(), q.p.global_position)
		_loud(q)
