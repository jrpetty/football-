extends SceneTree
## Writes down every line that is spoken in the game, for make.py:
##   godot --headless --path zombie/godot -s <abs path>/lines.gd -- --out=lines.json
const SHOUT := ["alarm", "flee", "fight", "hurt", "noammo", "shot_at", "run_over"]
const SOFT := ["greet_night", "fever", "grief", "bitten", "bedtime", "pit", "corpse", "healed", "herd"]
func _init() -> void:
	var out := ""
	for a in OS.get_cmdline_user_args(): if a.begins_with("--out="): out = a.trim_prefix("--out=")
	var P = load("res://scripts/people.gd"); var K = load("res://scripts/people_talk.gd"); var R = load("res://scripts/radio_text.gd"); var H = load("res://scripts/home_text.gd")
	var people := {}; var air := {}; var kinds := {}
	for d in [P.SAY, K.SAY]: for k in d: kinds[k] = true
	for k in kinds:
		var style := "shout" if k in SHOUT else ("soft" if k in SOFT else "")
		for t in P.lines(k): people[t] = style
	for q in K.TALKS:
		for i in range(1, q.size()): if not people.has(q[i]): people[q[i]] = "soft" if q[0] == "night" else ""
	var fx := {}
	for s in R.STATIONS: fx[s.id] = s.fx
	for k in R.LOOP: for t in R.LOOP[k]: air[t] = [R.WHO.auto, fx.loop]
	for t in R.GOLD: air[t] = [R.WHO.dj, fx.gold]
	for t in K.SAY.radio_town: air["town:" + t] = [R.WHO.town, fx.town]
	for pack in [[R.WALT, "walt", "ham"], [R.CONVOY, "lead", "cb"]]:
		for day in pack[0]:
			for l in day:
				var who: String = l[0] if l is Array else pack[1]; var t: String = l[1] if l is Array else l
				if t != "…": air[t] = [R.WHO[who], pack[2]]
	for k in [[R.BRAVO, "cb"], [R.RIDGE, "ham"]]:
		for part in k[0].values():
			for l in part: air[l[1]] = [R.WHO[l[0]], k[1]]
	for c in H.CHANNELS.size():
		var days: Array = H.CHANNELS[c].days
		for d in days.size():
			for t in days[d]:
				var v: String = ["af_sarah" if d < 2 else "am_liam", "bf_emma", "am_echo", ""][c]
				if v == "" or t.begins_with("An empty studio") or t.begins_with("The chair") or t.begins_with("A test card"): continue
				air[t] = [v, "tv" if c != 2 else "machine"]
	var f := FileAccess.open(out, FileAccess.WRITE); f.store_string(JSON.stringify({"people": people, "air": air}, "\t", false)); f.close()
	print(people.size(), " said by people, ", air.size(), " on the air"); quit()
