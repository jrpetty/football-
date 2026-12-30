class_name ViewModel
extends Node3D
## What you hold in first person: the weapon model, with sway, bob, swings, recoil, reload dips and aiming.

var holder: Node3D
var model: Node3D
var current := ""
var swing_t := 0.0
var swing_dur := 0.0
var recoil_k := 0.0
var reload_t := 0.0
var reload_dur := 0.0
var use_t := 0.0
var ads := 0.0
var want_ads := false
var raise := 0.0
var _sway := Vector2.ZERO
var _bob := 0.0
var muzzle := Vector3.ZERO
var flash: OmniLight3D
var flash_mesh: MeshInstance3D
var _anchors: Dictionary = {}
var _muzzle_local := Vector3(0, 0.06, -0.3)
var _aim := Vector3(0, 0.085, 0)          # the sight line of the model in hand: brought to the eye when aiming
var _rest := Vector3.ZERO                 # how far from the usual place it is carried
var _cache: Dictionary = {}
var two_handed := false
var aim_out := 0.32                         # how far out a gun is held when aimed
var carry := Vector3(-0.55, 0.3, 0.12)      # how a tool or a club leans at rest
var _flash_t := 0.0
var firearm := false

func _ready() -> void:
	holder = Node3D.new(); add_child(holder)
	flash = OmniLight3D.new(); flash.light_color = Color(1.0, 0.72, 0.35); flash.omni_range = 14.0; flash.light_energy = 0.0
	add_child(flash)
	# the flash itself: two crossed additive quads at the muzzle, shown for a frame or two
	flash_mesh = MeshInstance3D.new()
	var q := QuadMesh.new(); q.size = Vector2(0.22, 0.22)
	var fm := StandardMaterial3D.new()
	fm.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; fm.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	fm.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; fm.cull_mode = BaseMaterial3D.CULL_DISABLED
	var g := GradientTexture2D.new(); g.fill = GradientTexture2D.FILL_RADIAL; g.fill_from = Vector2(0.5, 0.5); g.fill_to = Vector2(0.5, 0.0)
	var gr := Gradient.new(); gr.set_color(0, Color(1.0, 0.92, 0.7, 1.0)); gr.set_color(1, Color(1.0, 0.5, 0.1, 0.0)); g.gradient = gr
	fm.albedo_texture = g; fm.albedo_color = Color(3.0, 2.4, 1.6)
	q.material = fm
	flash_mesh.mesh = q; flash_mesh.visible = false; flash_mesh.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	holder.add_child(flash_mesh)
	var idx = World.read_json("res://assets/models/held/index.json")
	if idx is Dictionary: _anchors = idx

func set_item(id: String) -> void:
	if id == current:
		return
	current = id
	if model != null:
		model.queue_free(); model = null
	raise = 0.0
	if id == "":
		return
	var d := Items.def(id)
	var mid := "generic"
	firearm = false; two_handed = false
	if d.has("weapon"):
		mid = String(d.weapon.model); firearm = String(d.weapon.kind) == "firearm"; two_handed = bool(d.weapon.get("twoHanded", false))
	elif id == "flashlight":
		mid = "flashlight"
	var path := "res://assets/models/held/%s.glb" % mid
	if not _cache.has(path):
		_cache[path] = load(path) if ResourceLoader.exists(path) else null
	if _cache[path] == null:
		return
	# a long one stands up by the shoulder, clear of what is being looked at
	aim_out = 0.52 if mid == "pistol" else 0.32                # a pistol at arm's length, a stock against the shoulder
	carry = Vector3(-0.68, 0.02, -0.24) if two_handed else Vector3(-0.56, 0.14, -0.02)
	model = _cache[path].instantiate()
	Mats.apply(model)
	_no_shadows(model)
	holder.add_child(model)
	var marks: Dictionary = _anchors.get(mid, {}).get("anchors", {})
	_muzzle_local = _mark(marks, "muzzle", Vector3(0, 0.06, -0.3))
	_aim = _mark(marks, "aim", Vector3(0, 0.085, 0)); _rest = _mark(marks, "rest", Vector3.ZERO)

static func _mark(marks: Dictionary, k: String, other: Vector3) -> Vector3:
	var a = marks.get(k)
	return other if a == null else Vector3(a[0], a[1], a[2])

func _no_shadows(n: Node) -> void:
	if n is GeometryInstance3D:
		n.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; n.layers = Torch.ARMS
	for c in n.get_children():
		_no_shadows(c)

var stowed := false            # let go of for a moment: both hands are needed
var busy := false              # both hands are at some job, with nothing of this in them
var away := 0.0                # 0 in hand .. 1 slung out of sight

func swing(dur: float) -> void:
	swing_dur = dur; swing_t = dur

func recoil(k: float) -> void:
	recoil_k = minf(1.5, recoil_k + k)
	var soft: bool = Settings.v("reduce_flash")          # the option that tames sudden bright flashes
	flash.light_energy = 1.0 if soft else 6.0
	flash_mesh.position = _muzzle_local + Vector3(0, 0, -0.06)
	flash_mesh.rotation.z = randf() * TAU
	flash_mesh.scale = Vector3.ONE * randf_range(0.8, 1.3)
	_flash_t = 0.0 if soft else 0.045

func reload(dur: float) -> void:
	reload_dur = dur; reload_t = dur

func use(dur: float) -> void:
	use_t = dur

func update(dt: float, mouse: Vector2, speed: float, on_ground: bool) -> void:
	raise = minf(1.0, raise + dt * 5.0)
	_sway = _sway.lerp(Vector2(clampf(-mouse.x * 0.0006, -0.05, 0.05), clampf(mouse.y * 0.0006, -0.05, 0.05)), 1.0 - exp(-dt * 10.0))
	_bob += dt * speed * 2.0
	var amp := minf(1.0, speed / 5.0) * (1.0 if on_ground else 0.3)
	ads = lerpf(ads, 1.0 if (want_ads and firearm and reload_t <= 0.0) else 0.0, 1.0 - exp(-dt * 14.0))
	swing_t = maxf(0.0, swing_t - dt); reload_t = maxf(0.0, reload_t - dt); use_t = maxf(0.0, use_t - dt)
	recoil_k = lerpf(recoil_k, 0.0, 1.0 - exp(-dt * 12.0))
	flash.light_energy = lerpf(flash.light_energy, 0.0, 1.0 - exp(-dt * 40.0))
	# rest pose: low right; aimed: centred
	var rest := Vector3(0.24, -0.27, -0.5) if not firearm else Vector3(0.2, -0.17, -0.5)
	rest += _rest
	var aim := Vector3(-_aim.x, -_aim.y, -aim_out - _aim.z)
	var p := rest.lerp(aim, ads)
	var r := Vector3(0.03, 0.1, -0.03).lerp(Vector3.ZERO, ads) if firearm else carry
	p += Vector3(sin(_bob) * 0.012, absf(cos(_bob)) * -0.014, 0.0) * amp * (1.0 - ads * 0.8)
	p += Vector3(_sway.x, _sway.y, 0.0)
	r += Vector3(_sway.y * 1.5, _sway.x * 2.0, _sway.x * 1.5)
	p.y -= (1.0 - raise) * 0.35
	if swing_dur > 0.0 and swing_t > 0.0:
		var u := 1.0 - swing_t / swing_dur
		var wind := sin(clampf(u / 0.3, 0.0, 1.0) * PI * 0.5)
		var strike := smoothstep(0.3, 0.55, u)
		var back := smoothstep(0.6, 1.0, u)
		r.x += -0.9 * wind + 2.0 * strike - 1.1 * back
		r.z += 0.5 * strike - 0.5 * back
		p += Vector3(-0.16 * strike + 0.16 * back, 0.14 * wind - 0.2 * strike + 0.06 * back, -0.22 * strike + 0.22 * back)
	if reload_dur > 0.0 and reload_t > 0.0:
		var u2 := 1.0 - reload_t / reload_dur
		var dip := sin(u2 * PI)
		# drawn in and rolled over, in plain view: the magazine goes in where the player can see it
		p += Vector3(-0.09, 0.02, 0.07) * dip; r.x += 0.38 * dip; r.z += 0.42 * dip
	# put by while the hands do something else, and taken up again after
	away = move_toward(away, 1.0 if busy or stowed or use_t > 0.0 else 0.0, dt * (7.0 if busy or stowed or use_t > 0.0 else 4.0))
	var sunk := away * away * (3.0 - 2.0 * away); p += Vector3(0.16, -0.85, 0.12) * sunk; r.z -= 0.5 * sunk
	p.z += recoil_k * 0.07; r.x += recoil_k * 0.16
	holder.position = p
	holder.rotation = r
	flash.position = p + Vector3(0.0, 0.05, -0.5)
	_flash_t -= dt
	flash_mesh.visible = _flash_t > 0.0
	holder.visible = model != null and away < 0.99
