extends Node
## A controller. Sticks and buttons become the keys and the mouse the player has bound (Settings), so whatever works
## with those works with this, windows and all: in a window the left stick moves the pointer and A clicks.
## It lives under Settings. The game tells it where the player is (`game`), and it shakes when something hits.
##
##   using      the last thing touched was the controller: prompts then name its buttons
##   move       the left stick, for walking slower than flat out
##   rumble(weak, strong, secs)
const DEAD := 0.22
const PLAY := {JOY_BUTTON_A: ["jump"], JOY_BUTTON_B: ["crouch"], JOY_BUTTON_X: ["interact"], JOY_BUTTON_Y: ["reload", "rotate"], JOY_BUTTON_RIGHT_STICK: ["flashlight"], JOY_BUTTON_START: ["pause"], JOY_BUTTON_BACK: ["inventory"],
	JOY_BUTTON_LEFT_SHOULDER: [-4], JOY_BUTTON_RIGHT_SHOULDER: [-5], JOY_BUTTON_DPAD_UP: ["map"], JOY_BUTTON_DPAD_DOWN: ["bandage"], JOY_BUTTON_DPAD_LEFT: ["build"], JOY_BUTTON_DPAD_RIGHT: ["health"]}
const BUILD := {JOY_BUTTON_RIGHT_STICK: ["dismantle"], JOY_BUTTON_B: ["pause"]}
const DRIVE := {JOY_BUTTON_RIGHT_STICK: ["vehicle_view"], JOY_BUTTON_B: ["flashlight"]}
const MENU := {JOY_BUTTON_A: [-1], JOY_BUTTON_X: [-2], JOY_BUTTON_B: ["pause"], JOY_BUTTON_START: ["pause"], JOY_BUTTON_Y: ["take_all"], JOY_BUTTON_BACK: ["inventory"], JOY_BUTTON_DPAD_UP: [-4], JOY_BUTTON_DPAD_DOWN: [-5]}
const NAMES := {JOY_BUTTON_A: "A", JOY_BUTTON_B: "B", JOY_BUTTON_X: "X", JOY_BUTTON_Y: "Y", JOY_BUTTON_LEFT_STICK: "L3", JOY_BUTTON_RIGHT_STICK: "R3", JOY_BUTTON_START: "Menu", JOY_BUTTON_BACK: "View", JOY_BUTTON_LEFT_SHOULDER: "LB", JOY_BUTTON_RIGHT_SHOULDER: "RB",
	JOY_BUTTON_DPAD_UP: "D-pad up", JOY_BUTTON_DPAD_DOWN: "D-pad down", JOY_BUTTON_DPAD_LEFT: "D-pad left", JOY_BUTTON_DPAD_RIGHT: "D-pad right"}
const SONY := {"A": "Cross", "B": "Circle", "X": "Square", "Y": "Triangle", "LB": "L1", "RB": "R1", "LT": "L2", "RT": "R2", "Menu": "Options", "View": "Create"}

var game = null
var using := false
var move := Vector2.ZERO
var sony := false
var force = null                          # a test can say that the mouse is held (true) or free (false)
var _ax := {}; var _down := {}; var _sprint := false; var _at := Vector2.INF; var _wheel := 0.0; var _busy := false; var _was := ""; var _shook := 0.0

func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS; process_priority = -100
	Input.joy_connection_changed.connect(func(id: int, on: bool) -> void:
		if on: sony = _is_sony(Input.get_joy_name(id))
		else: _let_go(); using = false)
	for id in Input.get_connected_joypads(): sony = _is_sony(Input.get_joy_name(id))

static func _is_sony(n: String) -> bool: return n.to_lower().contains("ps") or n.to_lower().contains("sony") or n.to_lower().contains("dualsense") or n.to_lower().contains("dualshock")

func rumble(weak: float, strong: float, secs: float) -> void:
	if using and bool(Settings.v("pad_rumble")): for id in Input.get_connected_joypads(): Input.start_joy_vibration(id, weak, strong, secs)

func held() -> bool: return Input.mouse_mode == Input.MOUSE_MODE_CAPTURED if force == null else bool(force)
## what the hands are at: "menu" "drive" "build" or "play"
func where() -> String:
	if not held(): return "menu"
	if game != null:
		var v = game.modules.get("sys_vehicles")
		if v != null and v.driving != null: return "drive"
		for m in ["sys_build", "sys_town", "sys_auto"]:
			var x = game.modules.get(m)
			if x != null and x.has_method("mod_blocks_attack") and x.mod_blocks_attack(): return "build"
	return "play"

func _map(w: String, b: int) -> Array:
	if w == "menu": return MENU.get(b, [])
	if w == "drive" and DRIVE.has(b): return DRIVE[b]
	if w == "build" and BUILD.has(b): return BUILD[b]
	return PLAY.get(b, [])

## the name to print for an action while the controller is in hand; "" when there is no button for it
func name_of(action: String) -> String:
	var n := ""
	if action == "attack": n = "RT"
	elif action == "aim": n = "LT"
	elif action in ["forward", "back", "left", "right"]: n = "Left stick"
	else:
		if action == "sprint": n = "L3"
		for w in [BUILD if action == "dismantle" else {}, DRIVE if action == "vehicle_view" else {}, MENU if action == "take_all" else {}, PLAY]:
			for b in w: if n == "" and action in w[b]: n = NAMES[b]
	return String(SONY.get(n, n)) if sony else n

# ------------------------------------------------------------------ events in
func _input(ev: InputEvent) -> void:
	if _busy: return
	if ev is InputEventJoypadButton:
		using = true; get_viewport().set_input_as_handled()
		if ev.button_index == JOY_BUTTON_LEFT_STICK and ev.pressed: _sprint = not _sprint
		_press("b%d" % ev.button_index, _map(where(), ev.button_index), ev.pressed)
		if where() == "menu" and ev.pressed and ev.button_index in [JOY_BUTTON_LEFT_SHOULDER, JOY_BUTTON_RIGHT_SHOULDER] and game != null and game.hud.has_method("step_tab"): game.hud.step_tab(-1 if ev.button_index == JOY_BUTTON_LEFT_SHOULDER else 1)
	elif ev is InputEventJoypadMotion:
		if absf(ev.axis_value) > 0.35: using = true
		_ax[ev.axis] = ev.axis_value
	elif using and (ev is InputEventKey or ev is InputEventMouseButton or (ev is InputEventMouseMotion and ev.relative.length() > 6.0)) and not ev.has_meta("pad"):
		using = false

func stick(x: int, y: int) -> Vector2:
	var v := Vector2(float(_ax.get(x, 0.0)), float(_ax.get(y, 0.0))); var l := v.length()
	return Vector2.ZERO if l < DEAD else v / l * clampf((l - DEAD) / (0.96 - DEAD), 0.0, 1.0)

func _code(a) -> int:
	if a is int: return a
	var b: Array = Settings.binding(String(a)); return int(b[0]) if int(b[0]) != 0 else int(b[1])

## press or let go of what a button stands for; what was pressed is remembered, so that it is that which is let go
func _press(key: String, acts: Array, on: bool) -> void:
	if on == _down.has(key): return
	if on:
		var codes: Array = []
		for a in acts:
			var c := _code(a)
			if c != 0 and not c in codes: codes.append(c)
		_down[key] = codes
		for c in codes: _send(c, true)
	else:
		for c in _down[key]: _send(c, false)
		_down.erase(key)

func _send(code: int, on: bool) -> void:
	var ev: InputEvent
	if code > 0:
		var k := InputEventKey.new(); k.physical_keycode = code as Key; k.keycode = code as Key; k.pressed = on; ev = k
	else:
		var m := InputEventMouseButton.new(); m.button_index = -code as MouseButton; m.pressed = on; m.factor = 1.0; m.position = _pointer(); m.global_position = m.position
		m.button_mask = MOUSE_BUTTON_MASK_LEFT if on and code == -1 else (MOUSE_BUTTON_MASK_RIGHT if on and code == -2 else 0); ev = m
	ev.set_meta("pad", true); _busy = true; Input.parse_input_event(ev); Input.flush_buffered_events(); _busy = false

func _let_go() -> void:
	for k in _down.keys(): _press(k, [], false)
	_ax.clear(); move = Vector2.ZERO

func _pointer() -> Vector2: return _at if _at != Vector2.INF else get_viewport().get_visible_rect().size * 0.5

# ------------------------------------------------------------------ every frame
func _process(dt: float) -> void:
	if game != null and game.get("player") != null and game.player != null:
		var shake: float = game.player.cam_shake
		if shake > _shook + 0.05: rumble(clampf(shake * 0.7, 0.0, 0.6), clampf(shake * 1.7, 0.0, 1.0), 0.10 + 0.25 * shake)
		_shook = shake
	if not using: move = Vector2.ZERO; return
	var w := where(); dt = minf(dt, 0.05)
	if (w == "menu") != (_was == "menu"):
		# into a window or out of it: nothing stays pressed across that
		for k in _down.keys(): _press(k, [], false)
		_at = Vector2.INF
	_was = w
	var l := stick(JOY_AXIS_LEFT_X, JOY_AXIS_LEFT_Y); var r := stick(JOY_AXIS_RIGHT_X, JOY_AXIS_RIGHT_Y); var lt := float(_ax.get(JOY_AXIS_TRIGGER_LEFT, 0.0)) > (0.25 if _down.has("lt") else 0.45); var rt := float(_ax.get(JOY_AXIS_TRIGGER_RIGHT, 0.0)) > (0.25 if _down.has("rt") else 0.45)
	if w == "menu":
		move = Vector2.ZERO; for k in ["up", "dn", "lf", "rg", "lt", "rt"]: _press(k, [], false)
		_cursor(l, r, dt); return
	move = l
	if l.y > -0.3: _sprint = false
	_press("sprint", ["sprint"], _sprint)
	var drive := w == "drive"
	_press("up", ["forward"], l.y < -0.3 and not drive); _press("dn", ["back"], l.y > 0.3 and not drive); _press("lf", ["left"], l.x < -0.3); _press("rg", ["right"], l.x > 0.3)
	_press("rt", ["forward" if drive else "attack"], rt); _press("lt", ["back" if drive else "aim"], lt)
	if r != Vector2.ZERO:
		# finer near the middle, quicker at the edge
		var k := r * (0.35 + 0.65 * r.length()) * 1450.0 * float(Settings.v("pad_sens")) * dt; var m := InputEventMouseMotion.new(); m.relative = Vector2(k.x, k.y * 0.72); m.position = _pointer(); m.set_meta("pad", true)
		_busy = true; Input.parse_input_event(m); Input.flush_buffered_events(); _busy = false

func _cursor(l: Vector2, r: Vector2, dt: float) -> void:
	var size := get_viewport().get_visible_rect().size
	if _at == Vector2.INF: _at = size * 0.5
	if l != Vector2.ZERO:
		var was := _at; _at = (_at + l * l.length() * size.y * 1.05 * dt).clamp(Vector2(2, 2), size - Vector2(2, 2))
		var m := InputEventMouseMotion.new(); m.position = _at; m.global_position = _at; m.relative = _at - was; m.button_mask = MOUSE_BUTTON_MASK_LEFT if Input.is_mouse_button_pressed(MOUSE_BUTTON_LEFT) else 0; m.set_meta("pad", true)
		_busy = true; if DisplayServer.get_name() != "headless": get_viewport().warp_mouse(_at)
		Input.parse_input_event(m); Input.flush_buffered_events(); _busy = false
	_wheel += r.y * dt * 14.0
	while absf(_wheel) >= 1.0:
		var s := signf(_wheel); _wheel -= s; _send(-5 if s > 0.0 else -4, true); _send(-5 if s > 0.0 else -4, false)
