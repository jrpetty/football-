extends Node
## What a car sounds like: an engine whose note follows the revs, tyres that roll and squeal, a horn. The loops are
## made here (the generator loop of the game's own effects lies under the engine to give it some grit).
##   engine(on), frame(dt, car, inside, loud), horn(on), hush()

const RATE := 22050

static var _made: Dictionary = {}

var _p: Dictionary = {}               # name -> AudioStreamPlayer
var _vol: Dictionary = {}
var running := false

func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS
	_make()
	for k in ["engine", "grit", "roll", "skid", "horn"]:
		var p := AudioStreamPlayer.new()
		p.bus = "SFX"; p.volume_db = -80.0
		p.stream = _made[k]
		add_child(p)
		_p[k] = p; _vol[k] = 0.0

static func _wave(s: PackedFloat32Array) -> AudioStreamWAV:
	var peak := 0.001
	for v in s: peak = maxf(peak, absf(v))
	var b := PackedByteArray(); b.resize(s.size() * 2)
	for i in s.size(): b.encode_s16(i * 2, int(s[i] / peak * 30000.0))
	var w := AudioStreamWAV.new()
	w.format = AudioStreamWAV.FORMAT_16_BITS; w.mix_rate = RATE; w.data = b
	w.loop_mode = AudioStreamWAV.LOOP_FORWARD; w.loop_begin = 0; w.loop_end = s.size()
	return w

## noise through a one-pole pair, its ends blended so that it loops without a click
static func _noise(n: int, lo: float, hi: float, seed_v: int) -> PackedFloat32Array:
	var r := RandomNumberGenerator.new(); r.seed = seed_v
	var over := 1600
	var a := PackedFloat32Array(); a.resize(n + over)
	var l1 := 0.0; var l2 := 0.0
	for i in n + over:
		var w := r.randf_range(-1.0, 1.0)
		l1 += (w - l1) * hi; l2 += (l1 - l2) * lo
		a[i] = l1 - l2
	var out := a.slice(0, n)
	for i in over:
		var t := float(i) / over
		out[i] = a[i] * sqrt(t) + a[n + i] * sqrt(1.0 - t)
	return out

static func _make() -> void:
	if not _made.is_empty():
		return
	# engine: four cylinders firing at 44 a second, none quite like the next; a little breath in each
	var n := RATE
	var nz := _noise(n, 0.02, 0.35, 3)
	var amp := [1.0, 0.86, 0.95, 0.8]
	var one := PackedFloat32Array(); one.resize(n)
	var per := RATE / 44.0
	for i in n:
		var c := i / per
		var k := int(c) % 4; var t := c - floorf(c)
		var pulse := exp(-t * 5.0) * sin(TAU * t * 2.6) + 0.55 * exp(-t * 3.0) * sin(TAU * t * 5.0 + 0.6) + 0.25 * exp(-t * 7.0) * sin(TAU * t * 11.0)
		one[i] = pulse * float(amp[k]) * minf(1.0, t * 14.0) + nz[i] * 0.5 * exp(-t * 2.5) + 0.25 * sin(TAU * 22.0 * i / RATE)
	_made["engine"] = _wave(one)
	_made["roll"] = _wave(_noise(n * 2, 0.004, 0.09, 11))
	# tyres: a rough, wavering howl
	var sk := _noise(n, 0.12, 0.55, 23)
	for i in n:
		var ph := TAU * i / RATE
		var wob := sin(ph * 7.0) * 1.3 + sin(ph * 13.0) * 0.7
		sk[i] = sk[i] * 0.55 + sin(ph * 870.0 + wob) * 0.34 + sin(ph * 1310.0 + wob * 1.6) * 0.17 + sin(ph * 2180.0 + wob * 2.1) * 0.07
	_made["skid"] = _wave(sk)
	var h := PackedFloat32Array(); h.resize(n / 2)
	for i in h.size():
		var ph := TAU * i / RATE
		var v := 0.0
		for q in 6:
			v += (sin(ph * 420.0 * (q + 1)) + sin(ph * 526.0 * (q + 1))) / (1.0 + q * 0.9)
		h[i] = v
	_made["horn"] = _wave(h)
	var g = load("res://assets/sfx/loop_generator.wav") if ResourceLoader.exists("res://assets/sfx/loop_generator.wav") else null
	if g is AudioStreamWAV:
		g = g.duplicate()
		g.loop_mode = AudioStreamWAV.LOOP_FORWARD; g.loop_begin = 0; g.loop_end = int(g.get_length() * g.mix_rate)
		_made["grit"] = g
	else:
		_made["grit"] = _made["roll"]

func engine(on: bool) -> void:
	running = on

func _mix(k: String, v: float, pitch: float, dt: float, rate := 9.0) -> void:
	_vol[k] = lerpf(_vol[k], v, 1.0 - exp(-dt * rate))
	var p: AudioStreamPlayer = _p[k]
	if _vol[k] < 0.004 and v <= 0.0:
		if p.playing: p.stop()
		return
	if not p.playing: p.play(randf() * 0.4)
	p.volume_db = linear_to_db(maxf(0.0001, _vol[k] * float(Settings.v("sfx_vol"))))
	p.pitch_scale = clampf(pitch, 0.1, 4.0)

func frame(dt: float, car, inside: bool, horn_on: bool) -> void:
	var sp: float = absf(car.speed)
	var muf := 0.62 if inside else 1.0
	var on := 1.0 if running else 0.0
	var load_v: float = 0.55 + 0.45 * absf(car.throttle)
	var big: float = {"van": 0.86, "pickup": 0.84, "police": 1.0, "hatchback": 1.12}.get(car.variant, 1.0)
	var loud: float = car.parts.loud_k; muf *= lerpf(1.0, 1.35, loud - 1.0)
	_mix("engine", on * 0.34 * load_v * muf, (0.62 + car.rpm * 1.75) * big, dt)
	_mix("grit", on * (0.2 + 0.3 * (loud - 1.0)) * load_v * muf, (0.7 + car.rpm * 0.9) * big, dt)
	var soft: bool = car.surface != "road"
	_mix("roll", clampf(sp / 26.0, 0.0, 1.0) * (0.42 if soft else 0.3) * (0.8 if inside else 1.0) * (0.0 if car.airborne else 1.0), (0.55 if soft else 0.85) + sp * 0.016, dt)
	_mix("skid", 0.0 if soft else clampf(car.skid - 0.15, 0.0, 1.0) * clampf(sp / 6.0, 0.0, 1.0) * 0.26, 0.82 + sp * 0.008, dt, 14.0)
	_mix("horn", 0.3 if horn_on else 0.0, 1.0 / big, dt, 40.0)

## silence, at once (the pause menu, the end of the ride)
func hush() -> void:
	for k in _p:
		_vol[k] = 0.0
		if _p[k].playing: _p[k].stop()
