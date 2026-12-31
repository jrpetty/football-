extends SceneTree
## Every sound the game asks for is there and can be heard: names, takes, loops, walls, the ceiling, other people's feet.
##   godot --headless --fixed-fps 60 --path zombie/godot -s res://scripts/test_sound.gd

var good := 0
var bad := 0
var sfx: Node

func ok(c: bool, what: String) -> void:
	if c: good += 1
	else: bad += 1; print("  FAIL  ", what)

func _initialize() -> void: _run.call_deferred()

func _run() -> void:
	sfx = root.get_node("Sfx")
	var main = load("res://main.tscn").instantiate(); root.add_child(main); root.disable_3d = true
	while not main.booted: await process_frame
	# ---- names
	var re := RegEx.new(); re.compile("Sfx\\.play\\(\"([a-z_]+)\"")
	var asked := {}
	for f in DirAccess.get_files_at("res://scripts"):
		if f.ends_with(".gd") and not f.begins_with("test_"):
			for m in re.search_all(FileAccess.get_file_as_string("res://scripts/" + f)): asked[m.get_string(1)] = f
	for n in asked: ok(sfx.index.has(n), "%s asks for %s, which is not in the index" % [asked[n], n])
	print("  %d names asked for by the code" % asked.size())
	var takes := 0; var worst := 0.0
	for n in sfx.index:
		var d: Dictionary = sfx.index[n]
		if not d.get("vars"): continue
		for i in int(d.vars):
			var st: AudioStream = sfx._stream(n, i); takes += 1
			ok(st != null and st.get_length() > 0.03, "%s, take %d: missing or empty" % [n, i])
			if st != null: worst = maxf(worst, st.get_length())
		ok(sfx._stream(n, int(d.vars)) == null, "%s has more takes than the index says" % n)
	print("  %d takes, the longest %.1f s" % [takes, worst])
	for l in ["loop_campfire", "loop_tap", "loop_radio", "loop_flies", "loop_alarm", "loop_plane", "veh_engine", "veh_grit", "veh_roll", "veh_skid", "veh_horn"]:
		ok(ResourceLoader.exists("res://assets/sfx/%s.wav" % l), l + " is missing")
	for l in ["wind", "rain", "roof", "night", "day", "room", "dread"]:
		ok(ResourceLoader.exists("res://assets/sfx/amb_%s.ogg" % l), "amb_%s is missing" % l)
	# ---- far things carry as far as they are placed (music.gd puts them up to 60 m off)
	for n in ["amb_bird", "amb_owl", "amb_dog", "amb_creak", "amb_scream", "amb_horde", "amb_gunshot"]:
		ok(float(sfx.index[n].maxDist) * 1.5 >= 90.0, "%s dies out before it reaches anybody" % n)
	# ---- the ceiling
	var lim := false
	for i in AudioServer.get_bus_effect_count(0): lim = lim or AudioServer.get_bus_effect(0, i) is AudioEffectHardLimiter
	ok(lim, "nothing keeps the sum under the ceiling")
	# ---- in the game
	main.new_game("police")
	for i in 90: await process_frame
	ok(main.state == "play", "the game did not start (%s)" % main.state)
	ok(main.modules.has("steps"), "nobody listens for steps")
	var last := -1; var twice := 0
	for i in 60:
		sfx.play("footstep_wood"); var t: int = sfx._last.footstep_wood
		if t == last: twice += 1
		last = t
	ok(twice == 0, "the same take came twice running %d times" % twice)
	var ears: Vector3 = sfx.ears; sfx.set_process(false)
	sfx.wall = func(_a, _b) -> bool: return true
	sfx.play("hit_wood", {"pos": ears + Vector3(8, 0, 0)}); ok(_newest().bus == &"Walls", "a blow behind a wall is not muffled")
	sfx.wall = func(_a, _b) -> bool: return false
	sfx.play("hit_wood", {"pos": ears + Vector3(8, 0, 0)}); ok(_newest().bus == &"SFX", "a blow in the open is muffled")
	sfx._duck = 0.0; sfx.play("gunshot_rifle"); ok(sfx._duck > 0.5, "a shot does not drown the wind"); sfx.set_process(true)
	# somebody walks past
	var steps = main.modules.steps; var z = null
	for q in main.zombies.list: if q.hp > 0.0 and not q.crawler: z = q; break
	ok(z != null, "no zombie to listen to")
	if z != null:
		steps.set_process(false); sfx._last.clear(); var seen := {}; var p0: Vector3 = main.player.pos + Vector3(4, 0, 0); var n := 0
		for i in 60:
			steps._due.clear(); steps._walk("test", p0 + Vector3(0, 0, i * 0.12), seen, 0.62, 0.3, 0.84); steps._at = seen; n += steps._due.size()
		ok(n >= 5 and n <= 12, "7 m at 1.2 m/s made %d steps" % n); print("  7 m of shuffling: %d steps" % n)
		# the queue plays them, and a crowd on the move stays a shuffle
		steps._due.clear(); steps._t = 0.0; steps._due.append({"on": "footstep_road", "pos": p0, "vol": 0.3, "pitch": 1.0, "at": 0.03}); var was: int = sfx._si
		steps.mod_process(0.02, 0.0, false); ok(sfx._si == was, "a step came before its moment"); steps.mod_process(0.02, 0.0, false); ok(sfx._si != was, "a step due was not heard")
		var near: Array = []; var most := 0; var heard := 0
		for q in main.zombies.list: if q.hp > 0.0 and not q.crawler and near.size() < 20: near.append(q)
		for i in 30:
			for k in near.size(): near[k].pos = p0 + Vector3(k * 0.4, 0, i * 0.35)
			steps._t = 0.0; steps.mod_process(0.1, 0.0, false); most = maxi(most, steps._due.size()); heard += steps._due.size()
		ok(near.size() >= 10 and most <= steps.MOST and heard > 20, "%d running made %d steps, %d at once" % [near.size(), heard, most]); print("  a crowd of %d: %d steps in 3 s, never more than %d in a tenth" % [near.size(), heard, most])
	ok(main.modules.music.beds.size() == 7, "beds: %d" % main.modules.music.beds.size())
	for b in main.modules.music.beds: ok(main.modules.music.beds[b].stream != null and main.modules.music.beds[b].stream.loop, "bed %s does not loop" % b)
	print("==== SOUND: %d ok, %d bad" % [good, bad])
	quit(0 if bad == 0 else 1)

func _newest() -> AudioStreamPlayer3D: return sfx._spatial[posmod(sfx._si - 1, sfx._spatial.size())]
