extends Node
## A small photo studio of its own: one viewport with its own light, in which a person stands for the portrait on their
## card or a building turns slowly in the build list. It draws only while a window shows it.

const Bodies := preload("res://characters/bodies.gd")

var _vp: SubViewport = null
var _cam: Camera3D
var _bodies = null
var _body := -1
var _body_of := -1
var _model: Node3D = null
var _model_type := ""
var _view: View = null

class View extends TextureRect:
	func _init() -> void:
		expand_mode = TextureRect.EXPAND_IGNORE_SIZE; stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_COVERED; mouse_filter = Control.MOUSE_FILTER_IGNORE; clip_contents = true
	func _draw() -> void:
		draw_rect(Rect2(Vector2.ZERO, size), UiTheme.LINE2, false, 1.0)

func _setup() -> void:
	if _vp != null: return
	_vp = SubViewport.new(); _vp.own_world_3d = true; _vp.size = Vector2i(420, 500); _vp.msaa_3d = Viewport.MSAA_4X; _vp.render_target_update_mode = SubViewport.UPDATE_DISABLED
	add_child(_vp)
	var env := Environment.new(); env.background_mode = Environment.BG_COLOR; env.background_color = Color(0.075, 0.08, 0.075)
	env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR; env.ambient_light_color = Color(0.62, 0.68, 0.78); env.ambient_light_energy = 0.55; env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
	var we := WorldEnvironment.new(); we.environment = env; _vp.add_child(we)
	var key := DirectionalLight3D.new(); key.light_color = Color(1.0, 0.9, 0.76); key.light_energy = 1.3; key.rotation_degrees = Vector3(-34, 38, 0); key.shadow_enabled = true; key.directional_shadow_max_distance = 30.0; _vp.add_child(key)
	var rim := DirectionalLight3D.new(); rim.light_color = Color(0.62, 0.76, 1.0); rim.light_energy = 0.9; rim.rotation_degrees = Vector3(-24, 205, 0); _vp.add_child(rim)
	_cam = Camera3D.new(); _cam.near = 0.1; _cam.far = 80.0; _vp.add_child(_cam)
	_cam.current = true

func _new_view() -> Control:
	_view = View.new(); _view.texture = _vp.get_texture()
	_vp.render_target_update_mode = SubViewport.UPDATE_ALWAYS
	return _view

func show_person(r) -> Control:
	_setup()
	if _model != null: _model.queue_free(); _model = null; _model_type = ""
	if _bodies == null:
		_bodies = Bodies.new(); _bodies.max_bodies = 2
		_vp.add_child(_bodies)
	if _body_of != r.id or _body < 0:
		if _body >= 0: _bodies.remove_body(_body)
		_body = _bodies.add_body(Bodies.KIND_HUMAN, r.prey.seed if r.prey != null else float(r.id), r.prey.look if r.prey != null else r.p.look); _body_of = r.id
		_bodies.set_anim(_body, &"idle", {"speed": 1.0})
	_bodies.set_state(_body, {"sick": clampf((r.infect - 0.3) / 0.5, 0.0, 1.0)})
	_bodies.set_pose(_body, Vector3.ZERO, 0.28)
	var h := 1.62 * float(r.p.look.get("height", 1.0))
	_vp.size = Vector2i(420, 500)
	_cam.fov = 26.0; _cam.position = Vector3(0.0, h + 0.02, 1.75); _cam.look_at(Vector3(0, h - 0.14, 0))
	return _new_view()

func show_building(build, type: String) -> Control:
	_setup()
	if _body >= 0: _bodies.remove_body(_body); _body = -1; _body_of = -1
	if _model_type != type:
		if _model != null: _model.queue_free()
		_model = build.make_model(type); _model_type = type; _vp.add_child(_model)
	var def: Dictionary = build.Defs.TYPES[type]
	var tall := minf(float(def.height), 14.0); var wide := maxf(float(def.foot[0]), float(def.foot[1])) * 2.0
	var far := maxf(tall * 1.55, wide * 1.45) + 2.2
	_vp.size = Vector2i(1040, 440)
	_cam.fov = 32.0; _cam.position = Vector3(0, tall * 0.55 + far * 0.3, far * 1.12); _cam.look_at(Vector3(0, tall * 0.42, 0))
	return _new_view()

func rest() -> void:
	if _vp == null: return
	_vp.render_target_update_mode = SubViewport.UPDATE_DISABLED
	if _body >= 0: _bodies.remove_body(_body); _body = -1; _body_of = -1
	if _model != null: _model.queue_free(); _model = null; _model_type = ""

func _process(dt: float) -> void:
	if _model != null: _model.rotation.y += dt * 0.35
