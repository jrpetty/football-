extends Node3D
## Setting down a town building: the ghost that follows your aim on the 2 m grid, whether it may stand there and why
## not, the click that builds it, and the bar that says all this. The bigger sister of sys_placer.gd (walls, stations).

const U := preload("res://scripts/sys_util.gd")
const Defs := preload("res://scripts/town_defs.gd")
const REACH := 15.0

var game
var town                           # sys_town.gd
var build                          # town_build.gd
var active := false
var selected := ""
var rot := 0
var valid := false
var reason := ""
var target: Dictionary = {}

var _ghost: Node3D = null
var _ghost_ok := true
var _ok: StandardMaterial3D
var _bad: StandardMaterial3D
var _pending := {}
var _hammer := 0.0
var _check_t := 0.0
var _sig := ""
var _bar: PanelContainer
var _box: VBoxContainer
var _bar_sig := ""

func _ready() -> void:
	_ok = _mat(Color(0.3, 0.82, 1.0, 0.38)); _bad = _mat(Color(1.0, 0.25, 0.25, 0.38))
	var layer := CanvasLayer.new(); layer.layer = 4
	add_child(layer)
	_bar = PanelContainer.new()
	_bar.anchor_left = 0.5; _bar.anchor_right = 0.5; _bar.anchor_top = 1.0; _bar.anchor_bottom = 1.0
	_bar.offset_left = 0; _bar.offset_right = 0; _bar.offset_top = -88; _bar.offset_bottom = -88
	_bar.grow_horizontal = Control.GROW_DIRECTION_BOTH; _bar.grow_vertical = Control.GROW_DIRECTION_BEGIN
	_bar.mouse_filter = Control.MOUSE_FILTER_IGNORE; _bar.visible = false
	_box = VBoxContainer.new(); _box.add_theme_constant_override("separation", 4); _box.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_bar.add_child(_box); layer.add_child(_bar)

static func _mat(c: Color) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.albedo_color = c; m.cull_mode = BaseMaterial3D.CULL_DISABLED
	return m

func _process(_dt: float) -> void:
	var show: bool = active and game != null and game.state == "play" and not game.hud.is_open()
	if _bar.visible != show: _bar.visible = show
	if not show and _ghost != null and _ghost.visible: _ghost.visible = false

func select(type: String) -> void:
	var sb = U.mod(game, "sys_build")
	if sb != null: sb.placer.set_active(false)
	_clear()
	selected = type; active = true; _bar_sig = ""; _check_t = 0.0; _sig = ""
	_ghost = build.make_model(type); _ghost_ok = true
	_paint(_ghost, _ok)
	_ghost.visible = false
	add_child(_ghost)

func stop() -> void:
	if not active: return
	active = false
	_clear()
	if not _pending.is_empty() and game.action != null: game.cancel_action()
	_pending = {}

func _clear() -> void:
	if _ghost != null: _ghost.queue_free()
	_ghost = null; target = {}; valid = false; reason = ""

func _paint(n: Node, mat: Material) -> void:
	if n is MeshInstance3D:
		n.material_override = mat; n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	for c in n.get_children(): _paint(c, mat)

func input(ev: InputEvent) -> bool:
	if not active or game.state != "play" or game.hud.is_open(): return false
	if not ((ev is InputEventKey or ev is InputEventMouseButton) and ev.pressed and not ev.is_echo()): return false
	if Settings.is_action(ev, "rotate"):
		rot = (rot + 1) % 4; _check_t = 0.0; Sfx.play("ui_click"); return true
	if (ev is InputEventKey and ev.physical_keycode == KEY_ESCAPE) or Settings.is_action(ev, "pause"):
		stop(); Sfx.play("ui_close"); return true
	if Input.mouse_mode == Input.MOUSE_MODE_CAPTURED:
		if Settings.is_action(ev, "attack"):
			click(); return true
		if Settings.is_action(ev, "aim"):
			stop(); Sfx.play("ui_close"); return true
	return false

func frame(dt: float, ui_open: bool) -> void:
	if not active: return
	var sb = U.mod(game, "sys_build")
	if sb != null and sb.placer.active:
		stop(); return
	if not _pending.is_empty():
		if game.action == null: _pending = {}
		else:
			_hammer -= dt
			if _hammer <= 0.0:
				_hammer = 0.5
				Sfx.play("build_hammer", {"pos": Vector3(float(_pending.cx), float(_pending.y) + 1.0, float(_pending.cz)), "volume": 0.8})
	if ui_open or game.player.sleeping: return
	if _pending.is_empty(): _aim(dt, sb)
	_update_bar()

func _aim(dt: float, sb) -> void:
	var p = sb.placer.aim_point(game.player.eye(), game.player.forward(), REACH) if sb != null else null
	if p == null:
		_ghost.visible = false; valid = false; target = {}
		return
	# the middle of a big building goes a little beyond the point aimed at, so its near edge is there
	var h := Defs.half(selected, rot)
	var flat := Vector3(p.x - game.player.pos.x, 0, p.z - game.player.pos.z)
	if flat.length() > 0.1: p += flat.normalized() * maxf(0.0, minf(h.x, h.y) - 1.0)
	_check_t -= dt
	var cell := "%d %d %d" % [int(floor(p.x)), int(floor(p.z)), rot]
	if cell != _sig or _check_t <= 0.0:
		_sig = cell; _check_t = 0.2
		target = build.target_for(selected, p, rot)
		reason = build.check(target, game.player.inv)
		valid = reason == ""
		_ghost.position = Vector3(float(target.cx), float(target.y), float(target.cz))
		_ghost.rotation.y = rot * PI / 2.0
		if valid != _ghost_ok:
			_ghost_ok = valid; _paint(_ghost, _ok if valid else _bad)
	_ghost.visible = true

func click() -> void:
	if game.action != null or target.is_empty(): return
	reason = build.check(target, game.player.inv); valid = reason == ""
	if not valid:
		Sfx.play("ui_error"); game.hud.notify(reason + ".", "bad")
		return
	var t := target.duplicate()
	_pending = t; _hammer = 0.0
	var secs: float = (2.5 + float(Defs.TYPES[selected].hp) / 400.0) * (1.0 - game.player.level("carpentry") * 0.05)
	game.start_action("Building the %s…" % String(Defs.TYPES[selected].name), secs, func() -> void: finish(t), true)

## checks once more, takes the materials and puts it up; null (with `reason`) if it will not go
func finish(t: Dictionary):
	_pending = {}
	reason = build.check(t, game.player.inv)
	if reason != "":
		Sfx.play("ui_error"); game.hud.notify(reason + ".", "bad")
		return null
	if not U.take_all(game.player.inv, U.cost_of(Defs.TYPES[t.type].cost)): return null
	var b: Dictionary = build.place(t)
	var pos := Vector3(float(t.cx), float(t.y), float(t.cz))
	Sfx.play("machine_place", {"pos": pos + Vector3(0, 1, 0)})
	game.make_noise(game.player.pos, 16.0)
	game.player.gain_xp("carpentry", 12.0, game.game_min)
	if game.get("fx") != null:
		for i in 4: game.fx.dust(pos + Vector3([-1.5, 1.5, 0.0, 0.0][i], 0.2, [0.0, 0.0, -1.5, 1.5][i]))
	_bar_sig = ""; _check_t = 0.0
	if active and (t.type == "hub" or not U.has_all(game.player.inv, U.cost_of(Defs.TYPES[t.type].cost))): stop()
	return b

func build_at(type: String, at: Vector3, r := 0):
	return finish(build.target_for(type, at, r))

func _update_bar() -> void:
	var inv: Inventory = game.player.inv
	var def: Dictionary = Defs.TYPES[selected]
	var sig := "%s|%s|%s|%s" % [selected, valid, reason, target.is_empty()]
	for k in def.cost: sig += "|%d" % inv.count(String(k))
	if sig == _bar_sig: return
	_bar_sig = sig
	for c in _box.get_children(): c.queue_free()
	var hud = game.hud
	_box.add_child(_mid(hud.label(String(def.name), 17)))
	var cc := CenterContainer.new(); cc.mouse_filter = Control.MOUSE_FILTER_IGNORE
	cc.add_child(U.cost_row(hud, inv, U.cost_of(def.cost), 14, true))
	_box.add_child(cc)
	var state: String = "Aim at the ground within reach" if target.is_empty() else (Settings.key_name("attack") + " build" if valid else reason)
	_box.add_child(_mid(hud.label(state, 14, Hud.DIM if target.is_empty() else (Hud.GOOD if valid else Hud.BAD))))
	_box.add_child(_mid(hud.label("%s rotate   ·   %s / Esc leave" % [Settings.key_name("rotate"), Settings.key_name("aim")], 12, Hud.DIM)))

static func _mid(l: Label) -> Label:
	l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	return l
