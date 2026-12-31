extends Node
## Sfx (autoload): plays the sound effects (assets/sfx/*.wav, cut from recordings by zombie/scripts/sfx/recorded.py).
## Sfx.play("door_open", {"pos": Vector3, "volume": 1.0, "pitch": 1.0})
## What happens behind a wall is heard through it; a shot close by drowns the wind and the music for a moment; and
## whatever happens at once, the sum never runs into the ceiling.

var index: Dictionary = {}
var _streams: Dictionary = {}
var _flat: Array = []
var _spatial: Array = []
var _fi := 0
var _si := 0
var master := 0.9
var _reverb: AudioEffectReverb
var indoor := false
var wall: Callable                    # (from, to) -> bool: something solid between; the game fills it in
var ears := Vector3.ZERO
var _last: Dictionary = {}            # name -> the take played last, so that none comes twice running
var _duck := 0.0
const LOUD := {"gunshot_pistol": 0.75, "gunshot_rifle": 0.85, "gunshot_shotgun": 0.9, "explosion": 1.0, "turret_fire": 0.35}

func _process(dt: float) -> void:
	master = float(Settings.v("sfx_vol"))
	AudioServer.set_bus_volume_db(0, linear_to_db(clampf(float(Settings.v("master_vol")), 0.0001, 1.5)))
	if _reverb != null:
		_reverb.wet = move_toward(_reverb.wet, 0.22 if indoor else 0.0, dt * 0.8)
	if _duck > 0.0:
		_duck = maxf(0.0, _duck - dt * 0.75)
		for b in ["Ambience", "Music"]: AudioServer.set_bus_volume_db(AudioServer.get_bus_index(b), -11.0 * smoothstep(0.0, 1.0, _duck))

func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS
	for b in ["Music", "SFX", "Ambience"]:
		if AudioServer.get_bus_index(b) < 0:
			AudioServer.add_bus()
			AudioServer.set_bus_name(AudioServer.bus_count - 1, b)
			AudioServer.set_bus_send(AudioServer.bus_count - 1, "Master")
	# rooms answer back: a short reverb on effects, mixed in only while indoors
	_reverb = AudioEffectReverb.new()
	_reverb.room_size = 0.28; _reverb.damping = 0.75; _reverb.wet = 0.0; _reverb.dry = 1.0; _reverb.spread = 0.8; _reverb.hipass = 0.12
	_reverb.predelay_msec = 20.0; _reverb.predelay_feedback = 0.0      # (left alone it is a slap echo 150 ms late, as in a gym)
	AudioServer.add_bus_effect(AudioServer.get_bus_index("SFX"), _reverb)
	AudioServer.add_bus(); var wb := AudioServer.bus_count - 1
	AudioServer.set_bus_name(wb, "Walls"); AudioServer.set_bus_send(wb, "SFX")
	var lp := AudioEffectLowPassFilter.new(); lp.cutoff_hz = 850.0; lp.resonance = 0.4; AudioServer.add_bus_effect(wb, lp)
	var top := AudioEffectHardLimiter.new(); top.ceiling_db = -0.6; top.release = 0.06; AudioServer.add_bus_effect(0, top)
	var f := FileAccess.open("res://assets/sfx/index.json", FileAccess.READ)
	if f != null:
		index = JSON.parse_string(f.get_as_text())
	for i in 10:
		var p := AudioStreamPlayer.new(); p.bus = "SFX"; add_child(p); _flat.append(p)
	for i in 32:
		var p3 := AudioStreamPlayer3D.new()
		p3.attenuation_model = AudioStreamPlayer3D.ATTENUATION_INVERSE_DISTANCE
		p3.unit_size = 4.0; p3.max_distance = 80.0; p3.panning_strength = 1.2
		p3.bus = "SFX"
		add_child(p3); _spatial.append(p3)

func _stream(name: String, v: int) -> AudioStream:
	var key := "%s_%d" % [name, v]
	if not _streams.has(key):
		var path := "res://assets/sfx/%s.wav" % key
		_streams[key] = load(path) if ResourceLoader.exists(path) else null
	return _streams[key]

func play(name: String, opts: Dictionary = {}) -> void:
	var def = index.get(name)
	if def == null:
		return
	var n := maxi(1, int(def.get("vars", 1))); var take := randi() % n
	if n > 1 and take == int(_last.get(name, -1)): take = (take + 1 + randi() % (n - 1)) % n
	_last[name] = take
	var st := _stream(name, take)
	if st == null:
		return
	# interface clicks and the sounds of the world at large have their own volume sliders
	var chan := master
	if name.begins_with("ui_"): chan = float(Settings.v("ui_vol"))
	elif name.begins_with("amb_") or name == "thunder": chan = float(Settings.v("ambience_vol"))
	var vol: float = float(def.get("vol", 1.0)) * float(opts.get("volume", 1.0)) * chan
	var jitter := float(def.get("jitter", 0.0))
	var pitch: float = float(opts.get("pitch", 1.0)) * (1.0 + randf_range(-jitter, jitter))
	var db := linear_to_db(clampf(vol, 0.0001, 4.0)) + 6.0
	if LOUD.has(name):
		var near := 1.0 if not opts.has("pos") else clampf(1.0 - ears.distance_to(opts.pos) / 45.0, 0.0, 1.0)
		_duck = maxf(_duck, float(LOUD[name]) * near)
	if opts.has("pos"):
		var p3: AudioStreamPlayer3D = _spatial[_si]; _si = (_si + 1) % _spatial.size()
		p3.stream = st; p3.volume_db = db + 4.0; p3.pitch_scale = pitch
		p3.max_distance = maxf(12.0, float(def.get("maxDist", 40.0)) * 1.5)
		p3.unit_size = clampf(float(def.get("maxDist", 40.0)) * 0.12, 2.0, 30.0)
		p3.global_position = opts.pos
		# a wall between: the ray stops short of the sound, so that a blow on a door is not behind that door
		var gap: Vector3 = opts.pos - ears; var far := gap.length()
		var shut: bool = far > 2.0 and wall.is_valid() and not name.begins_with("amb_") and wall.call(ears, ears + gap * ((far - 0.7) / far))
		p3.bus = "Walls" if shut else "SFX"
		p3.play()
	else:
		var p: AudioStreamPlayer = _flat[_fi]; _fi = (_fi + 1) % _flat.size()
		p.stream = st; p.volume_db = db; p.pitch_scale = pitch
		p.play()
