extends SceneTree
## The opening and the lessons.  godot --headless --path . --fixed-fps 60 -s res://scripts/test_start.gd
var game; var ok := 0; var bad := 0; var p; var st; var S; var W
func _initialize() -> void: _run.call_deferred()
func check(what: String, v: bool, more = "") -> void:
	if v: ok += 1
	else: bad += 1
	print("  ok    " if v else "  FAIL  ", what, "" if v and str(more) == "" else "   " + str(more))
func wait(n: int) -> void: for i in n: await process_frame
func key(k: int) -> void:
	for on in [true, false]:
		var e := InputEventKey.new(); e.physical_keycode = k as Key; e.pressed = on; Input.parse_input_event(e); Input.flush_buffered_events(); await wait(2)
func _run() -> void:
	game = load("res://main.tscn").instantiate(); root.add_child(game); root.disable_3d = true
	while not game.booted: await process_frame
	S = root.get_node("Settings"); S.persist = false; W = root.get_node("WorldData")
	game._new_from_setup({"occupation": "police"}); st = game.modules.sys_start; p = game.player; await wait(3); game.modules.sys_animals.debug_calm = true
	print("- waking up"); check("a new life from the menu starts in bed", st.on and st.mod_blocks_control()); await wait(120); check("in the dark, with a line", st._lids.open < 0.01 and st._lids.line != "", st._lids.line); check("no title over it", game.modules.sys_story._card.t <= 0.0)
	var last: Vector3 = Vector3.INF; var jump := 0.0; var low := 9.0; var blocked := 0
	while st.on:
		await process_frame
		if not st.on: break
		if st._t < st.BLACK: continue
		var c: Vector3 = game.cam.position
		if last != Vector3.INF: jump = maxf(jump, c.distance_to(last))
		last = c; low = minf(low, c.y)
	check("the head moves without a jump", jump < 0.05, jump); check("and stays above the mattress", low > 1.7, low); check("up in under half a minute", st._t < 28.0, st._t)
	await wait(4); check("standing by the bed, in the cabin", p.pos.distance_to(st.UP) < 0.25 and p.inside, [p.pos, p.inside]); check("with the hands back and free to walk", not st.mod_blocks_control() and not st.mod_hides_arms())
	await wait(20); check("the first part is named once up", game.modules.sys_story._card.t > 0.0 and game.modules.sys_story._card.b == "Alone", game.modules.sys_story._card.b); await wait(440); check("the screen is itself again", not st._lids.visible and game.hud.play.modulate.a > 0.98, [st._lids.visible, game.hud.play.modulate.a])
	st.begin(); await wait(60); await key(KEY_W); check("any key gets up at once", not st.on)
	print("- lessons"); st._gap = 0.0; await wait(30); check("walking first", st._card.t > 0.0 and st._card.a == "Getting about", st._card.a); check("seen but once", st.seen.has("walk"))
	st.tell("walk"); check("never twice", st._queue.count("walk") == 0)
	var L = st.Lesson; var wide := 0.0; var rows := 0; var keys := 0
	for k in st.LESSONS:
		for l in L.lay(st.LESSONS[k][1], 16, 500.0):
			wide = maxf(wide, l.w); rows += 1
			for it in l.items: keys += 1 if it[0] else 0; if it[0]: check("%s: key '%s'" % [k, it[1]], it[1] != "" and not String(it[1]).contains("{"))
	check("no line runs over", wide < 505.0, wide); check("keys are drawn as keys", keys > 12, keys)
	st._queue.clear(); st._card.stop(); p.stats.add_wound(p.stats.parts.keys()[0], "laceration", 6.0); await wait(40); check("blood teaches bandages", st.seen.has("bleed"))
	p.stats.hunger = 30.0; p.stats.wetness = 0.8; p.stats.filth = 0.9; p.stats.stink = 0.6; await wait(40); check("hunger and rain too", st.seen.has("hungry") and st.seen.has("wet"), st.seen.keys()); check("one at a time", st._card.t <= 0.0 or st._queue.size() > 0)
	check("nothing about what has not happened", not st.seen.has("bite") and not st.seen.has("grid") and not st.seen.has("person"), st.seen.keys())
	var sv = st.mod_save(); st.seen = {}; st.mod_load(JSON.parse_string(JSON.stringify(sv))); check("remembered in the save", st.seen.has("bleed") and st.seen.has("walk"))
	S.set_value("tips", false); st._queue.clear(); st.tell("dark"); check("silent when hints are off", st._queue.is_empty()); S.set_value("tips", true)
	print("start: %d ok, %d bad" % [ok, bad]); quit(1 if bad else 0)
