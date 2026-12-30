extends SceneTree
## The controller.  godot --headless --path . --fixed-fps 60 -s res://scripts/test_pad.gd
var game; var ok := 0; var bad := 0; var pad; var p; var S
func _initialize() -> void: _run.call_deferred()
func check(what: String, v: bool, more = "") -> void:
	if v: ok += 1
	else: bad += 1
	print("  ok    " if v else "  FAIL  ", what, "" if v and str(more) == "" else "   " + str(more))
func wait(n: int) -> void: for i in n: await process_frame
func btn(b: int, on: bool) -> void:
	var e := InputEventJoypadButton.new(); e.button_index = b as JoyButton; e.pressed = on; Input.parse_input_event(e); Input.flush_buffered_events(); await wait(2)
func tap(b: int) -> void: await btn(b, true); await btn(b, false)
func axis(a: int, v: float) -> void:
	var e := InputEventJoypadMotion.new(); e.axis = a as JoyAxis; e.axis_value = v; Input.parse_input_event(e); Input.flush_buffered_events()
func _run() -> void:
	game = load("res://main.tscn").instantiate(); root.add_child(game); root.disable_3d = true
	while not game.booted: await process_frame
	S = root.get_node("Settings"); S.persist = false; pad = S.pad; game.new_game("police"); await wait(10); p = game.player; pad.force = true; game.modules.sys_animals.debug_calm = true
	for z in game.zombies.list.duplicate(): z.pos = Vector3(380, 0, 380)
	print("- walking and looking"); check("the mouse names stand until it is touched", S.key_name("attack") == "LMB", S.key_name("attack"))
	p.pos = Vector3(-150, 0, 150); p.pos.y = root.get_node("WorldData").height_at(-150, 150); axis(JOY_AXIS_LEFT_Y, -1.0); await wait(3)
	check("the stick is the player's own key", Input.is_physical_key_pressed(KEY_W) and S.key_down("forward") and pad.using); check("and prompts name buttons", S.key_name("interact") == "X" and S.key_name("attack") == "RT", S.key_name("interact"))
	axis(JOY_AXIS_LEFT_Y, 0.0); await wait(3); check("let go", not S.key_down("forward"))
	S.set_binding("forward", 0, KEY_UP); axis(JOY_AXIS_LEFT_Y, -1.0); await wait(3); check("a rebound key follows", Input.is_physical_key_pressed(KEY_UP) and S.key_down("forward")); axis(JOY_AXIS_LEFT_Y, 0.0); await wait(3); S.reset_binding("forward")
	await tap(JOY_BUTTON_LEFT_STICK); axis(JOY_AXIS_LEFT_Y, -1.0); await wait(2); await tap(JOY_BUTTON_LEFT_STICK); await wait(2); check("L3 runs", S.key_down("sprint")); axis(JOY_AXIS_LEFT_Y, 0.0); await wait(3); check("until the stick is let go", not S.key_down("sprint"))
	axis(JOY_AXIS_LEFT_Y, -0.55); await wait(2); check("half a stick, half a pace", pad.move.length() > 0.25 and pad.move.length() < 0.65, pad.move.length()); axis(JOY_AXIS_LEFT_Y, 0.0)
	print("- hands"); axis(JOY_AXIS_TRIGGER_RIGHT, 1.0); await wait(3); check("the right trigger strikes", S.key_down("attack")); axis(JOY_AXIS_TRIGGER_RIGHT, 0.0); await wait(3); check("once", not S.key_down("attack"))
	var c0: bool = p.crouch; await tap(JOY_BUTTON_B); check("B crouches", p.crouch != c0); await tap(JOY_BUTTON_B)
	p.inv.add("bat", 1); p.inv.add("knife", 1); p.hotbar[0] = int(p.inv.find("bat").uid); p.hotbar[1] = int(p.inv.find("knife").uid); p.equipped = null; for i in range(2, 8): p.hotbar[i] = null
	var seen: Array = []
	for i in 3: await tap(JOY_BUTTON_RIGHT_SHOULDER); seen.append(String(p.equipped_stack().id) if p.equipped_stack() != null else "-")
	check("the shoulders go along the belt", seen == ["bat", "knife", "-"], seen)
	print("- windows"); await tap(JOY_BUTTON_BACK); await wait(4); check("View opens the pack", game.hud.is_open() and game.hud.window_kind == "inv", game.hud.window_kind); pad.force = false; await wait(3)
	await tap(JOY_BUTTON_RIGHT_SHOULDER); check("the shoulders turn the pages", game.hud.window_kind == "health", game.hud.window_kind); var at: Vector2 = pad._pointer(); axis(JOY_AXIS_LEFT_X, 1.0); await wait(20); axis(JOY_AXIS_LEFT_X, 0.0); await wait(2)
	check("the stick moves the pointer", pad._pointer().x > at.x + 80.0, pad._pointer().x - at.x); check("and nobody walks", not S.key_down("right")); await tap(JOY_BUTTON_B); await wait(4); check("B closes it", not game.hud.is_open()); pad.force = true; await wait(3)
	var e := InputEventKey.new(); e.physical_keycode = KEY_F; e.pressed = true; Input.parse_input_event(e); Input.flush_buffered_events(); await wait(2); check("a key gives the keyboard's names back", S.key_name("attack") == "LMB")
	check("nothing is left pressed", pad._down.is_empty(), pad._down); print("pad: %d ok, %d bad" % [ok, bad]); quit(1 if bad else 0)
