extends Node
## Close quarters. The dead take hold of you, and then it is hands against hands: push them off (tap the shove
## button, or hold it with "Hold to struggle"), or use what is in the hand. One that has not noticed you can be put
## down quietly from behind, and one on the ground can be finished before it is up again.
##
##   try_grab(z, facing) -> bool    a blow that landed: does it become a hold instead?
##   held        the one that has hold of the player, or null
##   hands()     where the hands are in all this, in the world: {l, r, palm, w}; {} when they are free (arms.gd)
const HOLD := &"grab"
const NOT_AWARE := ["idle", "wander", "feed", "dormant", "search", "investigate"]
const BITE_AT := 3.1                     # seconds until the teeth arrive
const REST := 14.0                       # and until another of them gets a grip

var game
var held = null
var push := 0.0                          # 0..1: how far off it is
var bite := 0.0                          # 0..1: how near the teeth are
var bites := 0
var _cd := 0.0; var _t := 0.0; var _jolt := 0.0; var _stab := -1.0
var _mark = null; var _do := ""; var _left := 0.0; var _len := 1.0; var _done := false          # a quiet kill, or the finishing of one that lies
var _face: Control; var _roll := 0.0
var told := false

func mod_started(_new_game: bool) -> void:
	_drop()
	if _face == null:
		_face = Ring.new(); _face.sys = self; _face.mouse_filter = Control.MOUSE_FILTER_IGNORE; game.hud.add_child(_face); _face.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)

func mod_save() -> Dictionary: return {"told": told}
func mod_load(d) -> void:
	if d is Dictionary: told = bool(d.get("told", false))

func _drop() -> void:
	held = null; _mark = null; _do = ""; push = 0.0; bite = 0.0; bites = 0; _stab = -1.0; _cd = 0.0

func busy() -> bool: return held != null or _mark != null
func mod_blocks_control() -> bool: return busy()
func mod_blocks_attack() -> bool: return busy()
func mod_blocks_target() -> bool: return busy()

# ------------------------------------------------------------------ taken hold of
func try_grab(z, facing: bool) -> bool:
	var p = game.player
	if held != null or _mark != null or _cd > 0.0 or z.crawler or int(z.type) in [2, 4, 5] or (z.arm_loss_l and z.arm_loss_r) or p.sleeping: return false
	for mk in game.modules:
		if mk != "sys_fight" and game.modules[mk].has_method("mod_blocks_control") and game.modules[mk].mod_blocks_control(): return false
	var c: float = (0.26 if facing else 0.45) + (0.12 if p.stats.stamina < 15.0 else 0.0) - 0.012 * p.level("strength")
	if z.arm_loss_l or z.arm_loss_r: c *= 0.4
	if game.rng.randf() > c: return false
	take(z); return true

func take(z) -> void:
	var p = game.player
	held = z; push = 0.18; bite = 0.0; bites = 0; _t = 0.0; _jolt = 1.0; _stab = -1.0
	game.zombies.grab(z); game.cancel_action("It has hold of you!"); p.sprinting = false; p.vel = Vector3.ZERO; p.cam_shake = maxf(p.cam_shake, 0.5)
	if game.reloading > 0.0: game._cancel_reload()
	Sfx.play("zombie_attack", {"pos": z.pos + Vector3(0, 1.5, 0), "pitch": 0.9}); Sfx.play("player_hurt", {"volume": 0.5})
	p.stats.feel("Something dead had hold of me", 5.0)
	if not told:
		told = true; game.hud.notify("Push it off you before it bites.", "bad")

## how hard one push is
func _strength() -> float:
	var p = game.player
	return (0.115 + 0.007 * p.level("strength")) * (0.55 if p.stats.stamina < 8.0 else 1.0) * (0.85 if p.stats.parts.armL.hp < 40.0 or p.stats.parts.armR.hp < 40.0 else 1.0)

func shove() -> void:
	if held == null: return
	push += _strength(); _jolt = 1.0; game.player.stats.stamina = maxf(0.0, game.player.stats.stamina - 1.6)
	Sfx.play("swing", {"volume": 0.18, "pitch": 0.8})

## what is in the hand, put to use at this distance: a blade goes in, a pistol goes off, the rest only helps to push
func stab() -> void:
	if held == null or _stab >= 0.0: return
	var st = game.player.equipped_stack(); var w = game._weapon(st)
	if w == null or bool(w.get("twoHanded", false)) or (String(w.kind) == "firearm" and String(w.model) != "pistol"): shove(); return
	_stab = 0.0
	if String(w.kind) != "firearm": game.vm.swing(0.55, "kill")

func _stabbed() -> void:
	var p = game.player; var st = p.equipped_stack(); var w = game._weapon(st); var z = held
	if w == null: return
	if String(w.kind) == "firearm": game._fire(st); return
	var blade := String(w.kind) == "blade"; var skill := "blade" if blade else "blunt"
	var dir := _to(z); var hard: float = float(w.damage) * (1.0 + p.level(skill) * 0.08) * (1.5 if blade else 0.8)
	Sfx.play("hit_flesh", {"pos": z.pos + Vector3(0, 1.4, 0)}); game.fx.blood(z.pos + Vector3(0, 1.5, 0), dir); p.bloody = minf(1.0, p.bloody + 0.15); game.stain_weapon(st, 0.3); game._wear(st, 1.0)
	p.gain_xp(skill, 4.0, game.game_min); push += 0.28
	game.hud.hitmark(game.zombies.damage(z, hard, dir, {"head": game.rng.randf() < (0.55 if blade else 0.25), "knock": 0.0, "by_player": true}))

func _to(z) -> Vector3:
	var d := Vector3(z.pos.x - game.player.pos.x, 0.0, z.pos.z - game.player.pos.z)
	return d.normalized() if d.length() > 0.01 else game.player.forward()

func _off() -> void:
	var z = held; held = null; _cd = REST; push = 0.0
	Sfx.play("swing_heavy", {"volume": 0.6}); Sfx.play("breath", {"volume": 0.8}); game.player.cam_shake = 0.3; game.vm.swing(0.42, "shove")
	game.zombies.let_go(z); game.zombies.damage(z, 3.0, _to(z), {"head": false, "knock": 3.4, "by_player": true}); game.player.gain_xp("strength", 6.0, game.game_min); game._noise(game.player.pos, 9.0)

func mod_input(ev: InputEvent) -> bool:
	if not busy() or game.hud.is_open(): return false
	if held != null and ev.is_pressed() and not ev.is_echo():
		if Settings.is_action(ev, "aim") or Settings.is_action(ev, "interact") or Settings.is_action(ev, "jump"): shove(); return true
		if Settings.is_action(ev, "attack"): stab(); return true
	return false

# ------------------------------------------------------------------ quietly, and on the ground
func _armed() -> bool:
	var w = game._weapon(game.player.equipped_stack()); return w != null and String(w.kind) == "blade" and not bool(w.get("twoHanded", false))

func can_take(z) -> bool:
	if not String(z.state) in NOT_AWARE or z.crawler or z.lying or int(z.type) in [2, 5] or z.prey != null: return false
	var p: Vector3 = game.player.pos
	if absf(z.pos.y - p.y) > 0.8 or z.pos.distance_to(p) > 1.75: return false
	return absf(wrapf(atan2(p.x - z.pos.x, p.z - z.pos.z) - z.yaw, -PI, PI)) > 1.75

func can_finish(z) -> bool:
	var s := String(z.state)
	if not (s == "down" or (s == "rise" and z.down_stage < 2) or (s == "dormant" and z.lying)) or int(z.type) in [2, 5]: return false
	return absf(z.pos.y - game.player.pos.y) < 0.8 and z.pos.distance_to(game.player.pos) < 1.8

func mod_interact(eye: Vector3, fwd: Vector3, _reach: float, wall_t: float) -> Dictionary:
	if busy() or game.zombies == null or game.player.stats.stamina < 6.0: return {}
	var flat := Vector3(fwd.x, 0, fwd.z).normalized(); var best = null; var bd := 1.9; var what := ""
	for z in game.zombies.list:
		if absf(z.pos.x - eye.x) > 2.0 or absf(z.pos.z - eye.z) > 2.0 or String(z.state) == "dead": continue
		var d := Vector3(z.pos.x - eye.x, 0, z.pos.z - eye.z); var l := d.length()
		if l >= bd or l > wall_t + 0.3: continue
		if _armed() and d.normalized().dot(flat) > 0.72 and can_take(z): best = z; bd = l; what = "take"
		elif (l < 0.5 or d.normalized().dot(flat) > 0.45) and fwd.y < -0.3 and can_finish(z): best = z; bd = l; what = "finish"
	if best == null: return {}
	return {"t": minf(bd, 0.9), "key": "fight%d" % best.id, "title": "The dead", "prompt": "Kill it quietly" if what == "take" else "Finish it", "act": func() -> void: begin(best, what)}

func begin(z, what: String) -> void:
	if busy() or String(z.state) == "dead": return
	_mark = z; _do = what; _done = false; _len = 1.15 if what == "take" else 0.85; _left = _len; game.player.vel = Vector3.ZERO; game.player.stats.stamina -= 5.0 if what == "take" else 8.0
	if what == "take": game.zombies.grab(z, true); Sfx.play("swing", {"volume": 0.12})
	else: game.zombies.pin(z, 1.2)

func _blow() -> void:
	var p = game.player; var z = _mark; var st = p.equipped_stack(); var w = game._weapon(st); var at: Vector3 = z.pos + Vector3(0, 0.25 if _do == "finish" else 1.55, 0); var dir := _to(z)
	var skill := "blade" if w != null and String(w.kind) == "blade" else "blunt"
	Sfx.play("hit_flesh", {"pos": at, "volume": 0.5 if _do == "take" else 0.9}); Sfx.play("bone_crack", {"pos": at, "volume": 0.35 if _do == "take" else 0.8}); game.fx.blood(at, dir if _do == "take" else Vector3.UP); p.bloody = minf(1.0, p.bloody + 0.12); game.stain_weapon(st, 0.3)
	if _do == "finish": game.fx.blood_pool(at, 0.9)
	if w != null and String(w.kind) != "firearm": game._wear(st, 1.0)
	# a boot may need a second go; anything made for it does not
	var dmg: float = 9999.0 if _do == "take" or (w != null and String(w.kind) != "firearm" and float(w.damage) >= 18.0) else 26.0 * (1.6 + 0.1 * p.level("blunt"))
	game.zombies.let_go(z); game.hud.hitmark(game.zombies.damage(z, dmg, dir, {"head": true, "knock": 0.0, "by_player": true}))
	p.gain_xp(skill, 12.0 if _do == "take" else 6.0, game.game_min); game._noise(p.pos, 2.0 if _do == "take" else 6.0); game._hitstop = 0.05; p.cam_shake = maxf(p.cam_shake, 0.2)

# ------------------------------------------------------------------ the frame
func mod_process(dt: float, _min: float, _ui: bool) -> void:
	_cd = maxf(0.0, _cd - dt); _jolt = maxf(0.0, _jolt - dt * 4.0); _t += dt
	if held != null: _wrestle(dt)
	elif _mark != null: _work(dt)
	else: _roll = lerpf(_roll, 0.0, 1.0 - exp(-dt * 8.0))
	if _face != null: _face.visible = held != null; if held != null: _face.queue_redraw()

func _wrestle(dt: float) -> void:
	var p = game.player; var z = held
	if String(z.state) != "grab" or game.state != "play" or p.pos.distance_to(z.pos) > 1.7:
		held = null; _cd = REST * 0.5; push = 0.0; game.zombies.let_go(z); return
	if Settings.v("hold_struggle") and (Settings.key_down("aim") or Settings.key_down("interact")):
		push += _strength() * 5.0 * dt; p.stats.stamina = maxf(0.0, p.stats.stamina - 8.0 * dt); _jolt = maxf(_jolt, 0.4)
	push = maxf(0.0, push - dt * (0.27 + (0.10 if int(z.type) == 1 else 0.0)) * (1.0 - 0.35 * z.decay))
	bite += dt / BITE_AT * float(clampf(1.25 - push * 0.7, 0.4, 1.25))
	if _stab >= 0.0:
		var was := _stab; _stab += dt
		if was < 0.24 and _stab >= 0.24: _stabbed()
		if _stab > 0.6: _stab = -1.0
		if held == null or String(z.state) == "dead": held = null; _cd = REST * 0.6; return
	if push >= 1.0: _off(); return
	if bite >= 1.0:
		bites += 1; bite = 0.25; push *= 0.5; _jolt = 1.0; game.wound_by(z, "bite", String(game._weighted([["armL", 30], ["armR", 30], ["torso", 24], ["head", 16]])))
		if game.state != "play": held = null; return
	# face to face: it is dragged about, and so are you
	var to := _to(z); var yaw := atan2(-to.x, -to.z); var sway := sin(_t * 2.3) * 0.5 + sin(_t * 3.7) * 0.3
	p.yaw = lerp_angle(p.yaw, yaw + sway * 0.10, 1.0 - exp(-dt * 9.0)); p.pitch = lerpf(p.pitch, -0.30 + 0.05 * sin(_t * 2.9) + 0.06 * push, 1.0 - exp(-dt * 7.0))        # eye to eye
	_roll = lerpf(_roll, sway * 0.07, 1.0 - exp(-dt * 6.0)); p.vel = Vector3(to.z, 0, -to.x) * sway * 0.45 - to * (0.25 - 0.5 * _jolt); p.noise = maxf(p.noise, 9.0)
	var want: Vector3 = p.pos + to * (0.62 + 0.18 * push + 0.05 * _jolt); game.zombies.hold_at(z, Vector3(want.x, z.pos.y, want.z), dt)
	if z.body >= 0: game.zombies.bodies.set_look(z.body, 0.10 * sin(_t * 5.3), 0.75 + 0.12 * sin(_t * 7.1))        # the face comes up at yours, snapping
	p.cam_shake = maxf(p.cam_shake, 0.06 + 0.10 * bite)

func _work(dt: float) -> void:
	var z = _mark; var p = game.player; _left -= dt
	if String(z.state) == "dead" and not _done: _mark = null; return
	var u := 1.0 - _left / _len
	if not _done:
		var to := _to(z); p.yaw = lerp_angle(p.yaw, atan2(-to.x, -to.z), 1.0 - exp(-dt * 10.0)); p.vel = Vector3.ZERO
		p.pitch = lerpf(p.pitch, (-0.05 if u < 0.3 else 0.13) if _do == "take" else -0.95, 1.0 - exp(-dt * 8.0))         # the blade goes in below the middle of the view: that is where the neck has to be
		if _do == "take" and absf(z.pos.distance_to(p.pos) - 0.84) > 0.02: p.pos = p.pos.lerp(Vector3(z.pos.x, p.pos.y, z.pos.z) - to * 0.84, 1.0 - exp(-dt * 7.0))
	if u > 0.32 and game.vm.swing_t <= 0.0 and not _done and _stab < 0.0: _stab = 0.0; game.vm.swing(_len * 0.62, "kill" if _do == "take" or game.vm.holds in ["knife", "light", ""] else game.vm.next_move(true))
	if u >= 0.62 and not _done: _done = true; _blow()
	if _left <= 0.0: _mark = null; _stab = -1.0

func mod_camera(cam: Camera3D, dt: float) -> bool:
	if held != null: cam.fov = lerpf(cam.fov, float(Settings.v("fov")) * (0.80 - 0.08 * bite), 1.0 - exp(-dt * 12.0))
	if absf(_roll) > 0.0005: cam.rotation.z += _roll
	if _mark != null and _do == "finish": cam.position.y -= 0.22 * sin(PI * clampf(1.0 - _left / _len, 0.0, 1.0))
	return false

# ------------------------------------------------------------------ hands
func hands() -> Dictionary:
	var z = held if held != null else (_mark if _do == "take" and not _done else null)
	if z == null: return {}
	var to := _to(z); var side := Vector3(-to.z, 0, to.x); var s: float = z.scale
	if held != null:
		# heels of the hands against its collarbones, arms bending and straightening with the fight
		var at: Vector3 = z.pos + Vector3(0, 1.30 * s, 0) - to * 0.13 + side * sin(_t * 5.0) * 0.012
		return {"l": at - side * 0.115, "r": at + side * 0.115 + Vector3(0, 0.03, 0), "palm": to, "free": not _armed_hand()}
	# one hand round its forehead from behind
	return {"l": z.pos + Vector3(0, 1.64 * s, 0) - to * 0.02 - side * 0.02, "r": Vector3.ZERO, "palm": (to * 0.5 + side).normalized(), "free": false}

func _armed_hand() -> bool:
	var w = game._weapon(game.player.equipped_stack()); return w != null and not bool(w.get("twoHanded", false)) and (String(w.kind) != "firearm" or String(w.model) == "pistol")

## how far off it is and how near the teeth are
class Ring extends Control:
	var sys
	func _draw() -> void:
		if sys == null or sys.held == null: return
		var c := Vector2(size.x * 0.5, size.y * 0.76); var f := get_theme_default_font(); var u := size.y / 720.0; var r: float = (34.0 + 3.0 * sys._jolt) * u; var red := Color(0.86, 0.22, 0.16)
		if Settings.v("colorblind"): red = Color(0.95, 0.55, 0.1)
		draw_circle(c, r + 7.0 * u, Color(0.03, 0.03, 0.03, 0.62)); draw_arc(c, r, 0, TAU, 48, Color(1, 1, 1, 0.13), 5.0 * u, true)
		draw_arc(c, r, -PI / 2, -PI / 2 + TAU * clampf(sys.push, 0.0, 1.0), 48, Color(1.0, 0.72, 0.32), 5.0 * u, true)
		draw_arc(c, r + 7.0 * u, -PI / 2, -PI / 2 + TAU * clampf(sys.bite, 0.0, 1.0), 48, red, 2.5 * u, true)
		var k: String = Settings.key_name("aim"); var w := f.get_string_size(k, HORIZONTAL_ALIGNMENT_LEFT, -1, int(17 * u)).x
		draw_string(f, c + Vector2(-w * 0.5, 6 * u), k, HORIZONTAL_ALIGNMENT_LEFT, -1, int(17 * u), Color(1, 0.96, 0.88))
		var line := "Hold to push it off" if Settings.v("hold_struggle") else "Tap to push it off"
		if sys._armed_hand(): line += "     %s  %s" % [Settings.key_name("attack"), "shoot" if game_gun() else "strike"]
		var lw := f.get_string_size(line, HORIZONTAL_ALIGNMENT_LEFT, -1, int(15 * u)).x; var o := c + Vector2(-lw * 0.5, r + 30 * u)
		draw_string_outline(f, o, line, HORIZONTAL_ALIGNMENT_LEFT, -1, int(15 * u), 5, Color(0, 0, 0, 0.75)); draw_string(f, o, line, HORIZONTAL_ALIGNMENT_LEFT, -1, int(15 * u), Color(1, 0.96, 0.88))
	func game_gun() -> bool:
		var w = sys.game._weapon(sys.game.player.equipped_stack()); return w != null and String(w.kind) == "firearm"
