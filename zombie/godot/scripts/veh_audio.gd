extends Node
## What a car sounds like: an engine whose note follows the revs, tyres that roll and squeal, a horn. The loops are
## recordings (zombie/scripts/sfx/recorded.py): a car engine just over idle, firing 33 times a second, with a rougher
## motor under it that comes up as the exhaust goes.
##   engine(on), frame(dt, car, inside, loud), horn(on), hush()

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

static func _make() -> void:
	if not _made.is_empty():
		return
	for k in ["engine", "grit", "roll", "skid", "horn"]:
		var st: AudioStreamWAV = load("res://assets/sfx/veh_%s.wav" % k)
		st.loop_mode = AudioStreamWAV.LOOP_FORWARD; st.loop_begin = 0; st.loop_end = int(st.get_length() * st.mix_rate)
		_made[k] = st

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
	_mix("engine", on * 0.34 * load_v * muf, (0.86 + car.rpm * 2.0) * big, dt)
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
