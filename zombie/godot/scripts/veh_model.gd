extends Node3D
## A car that moves: the same meshes and paint as the parked ones, taken apart so that the wheels roll and steer,
## the steering wheel turns, the body leans on its springs and the lamps light up.
##   setup(statics, variant, tint)   build it
##   pose(car, dt)                   put it where the car is
##   set_lights(head, brake, night)  lamps; flash(t) for a police bar
##   sync(parts, dt)                 what is missing, open, flat or on the jack (veh_parts.gd); true while something moves

const WHEELS := {
	"sedan": {"r": 0.32, "z": [1.42, -1.33], "track": 1.52}, "hatchback": {"r": 0.31, "z": [1.3, -1.2], "track": 1.48},
	"pickup": {"r": 0.39, "z": [1.75, -1.65], "track": 1.66}, "van": {"r": 0.36, "z": [1.75, -1.75], "track": 1.7}}
## the steering wheel's centre
const HELM := {"sedan": Vector3(0.3, 1.0, 0.4), "hatchback": Vector3(0.2775, 1.0, 0.38), "pickup": Vector3(0.35625, 1.22, 0.57), "van": Vector3(0.45, 1.27, 1.44)}
const Cabin := preload("res://scripts/veh_cabin.gd")
const LAMPS := {"sedan": Vector3(0.555, 0.622, 2.33), "hatchback": Vector3(0.535, 0.612, 2.03), "pickup": Vector3(0.70, 0.838, 2.67), "van": Vector3(0.645, 0.803, 2.61)}
const TAILS := {"sedan": Vector3(0.65, 0.77, -2.36), "hatchback": Vector3(0.68, 0.78, -2.08), "pickup": Vector3(0.88, 0.87, -2.72), "van": Vector3(0.91, 0.95, -2.7)}

static var _cut: Dictionary = {}          # variant -> [[mesh, material, group, paint, which part], ...]
static var _beam_mesh: Mesh = null

var base := "sedan"
var spec: Dictionary
var body: Node3D
var wheels: Array = []                    # front left, front right, rear left, rear right: [steer node, spin node]
var helm: Node3D = null
var glass: Array = []
var lenses: Array = []
var tails: Array = []
var bar_red: MeshInstance3D = null
var bar_blue: MeshInstance3D = null
var heads: Array = []                     # SpotLight3D
var tail_light: OmniLight3D
var bar_light: OmniLight3D = null
var beam: MeshInstance3D
var _lens_on: StandardMaterial3D
var _tail_on: StandardMaterial3D
var _head := false
var _brake := -1
var hinges: Dictionary = {}               # hood, boot, door_fl … -> {node, axis, open (radians), now, want}
var panes: Dictionary = {}                # front, fl … -> its MeshInstance3D
var _h := [0.0, 0.0, 0.0, 0.0]            # how far each corner stands above or below where it should
var _lamp_ok := [true, true]
var _lamp_was := [true, true]
var _bay: Node3D = null
var _hubs := [null, null, null, null]
var _jacks := [null, null, null, null]
var _tilt := Vector3.ZERO                 # heave, pitch and roll from the corners

static var _index: Dictionary = {}
## the points and hinges the model says it has (assets/models/cars/index.json, "parts")
static func points(b: String) -> Dictionary:
	if _index.is_empty():
		var f := FileAccess.open("res://assets/models/cars/index.json", FileAccess.READ)
		var j = JSON.parse_string(f.get_as_text()) if f != null else null
		_index = {"parts": j.get("parts", {}) if j is Dictionary else {}}
	var out := {}; var p: Dictionary = _index.parts.get(b, {})
	for k in p:
		if p[k] is Array and p[k].size() == 3: out[k] = _v(p[k])
		elif p[k] is Dictionary: out[k] = p[k]
	return out

static func _v(a) -> Vector3: return Vector3(float(a[0]), float(a[1]), float(a[2]))

static func base_of(variant: String) -> String:
	return "sedan" if variant == "police" or variant == "wreck" else variant

func setup(statics, variant: String, tint: Color) -> void:
	base = base_of(variant)
	spec = WHEELS[base]
	body = Node3D.new(); body.name = "Body"; add_child(body)
	for i in 4:
		var side := 1.0 if i % 2 == 0 else -1.0
		var st := Node3D.new(); st.position = Vector3(side * float(spec.track) * 0.5, float(spec.r), float(spec.z[i / 2]))
		var sp := Node3D.new(); st.add_child(sp); add_child(st)
		wheels.append([st, sp])
	helm = Node3D.new(); helm.position = HELM[base]; body.add_child(helm)
	var paint: Material = null
	var pts := points(base)
	for k in pts:
		if pts[k] is Dictionary and pts[k].has("at"):
			var hn := Node3D.new(); hn.position = _v(pts[k].at); body.add_child(hn)
			hinges[k] = {"node": hn, "axis": _v(pts[k].get("axis", [1, 0, 0])).normalized(), "open": deg_to_rad(float(pts[k].get("open", 60.0))), "now": 0.0, "want": 0.0}
	for part in _parts(statics, variant):
		var mat: Material = part[1]
		if part[3]:
			if paint == null: paint = _paint(mat, tint)
			mat = paint
		var mi := MeshInstance3D.new(); mi.mesh = part[0]; mi.material_override = mat
		var g := int(part[2])
		var pn := String(part[4]); var on_hinge: String = pn if hinges.has(pn) else (pn.replace("glass_", "door_") if pn.begins_with("glass_") and hinges.has(pn.replace("glass_", "door_")) else (String(pts.get(pn, {}).get("on", "")) if hinges.has(String(pts.get(pn, {}).get("on", ""))) else ""))
		if on_hinge != "": hinges[on_hinge].node.add_child(mi); mi.position = -hinges[on_hinge].node.position
		elif g == -1: body.add_child(mi)
		elif g == 4: helm.add_child(mi)
		else: wheels[g][1].add_child(mi)
		match String(part[4]):
			"glass", "glass_front", "glass_rear", "glass_rear2", "glass_fl", "glass_fr", "glass_rl", "glass_rr":
				mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; glass.append(mi); panes[pn.trim_prefix("glass").trim_prefix("_")] = mi
			"lens", "lens_l", "lens_r":
				mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; lenses.append(mi)
				if pn != "lens": mi.set_meta("side", 0 if pn == "lens_l" else 1)
			"tail": tails.append(mi)
			"inside": _seats = mi
			"red": bar_red = mi
			"blue": bar_blue = mi
	_lens_on = StandardMaterial3D.new(); _lens_on.albedo_color = Color(1, 0.96, 0.86); _lens_on.emission_enabled = true
	_lens_on.emission = Color(1.0, 0.93, 0.78); _lens_on.emission_energy_multiplier = 6.0
	_tail_on = StandardMaterial3D.new(); _tail_on.albedo_color = Color(0.5, 0.03, 0.02); _tail_on.emission_enabled = true
	_tail_on.emission = Color(1.0, 0.07, 0.03); _tail_on.emission_energy_multiplier = 1.6
	var lp: Vector3 = LAMPS[base]
	for s in [1.0, -1.0]:
		var l := SpotLight3D.new()
		l.position = Vector3(lp.x * s, lp.y, lp.z + 0.06)
		l.rotation = Vector3(deg_to_rad(-3.2), PI + deg_to_rad(2.5) * s, 0.0)
		l.light_color = Color(1.0, 0.93, 0.8); l.light_energy = 0.0
		l.spot_range = 62.0; l.spot_angle = 27.0; l.spot_attenuation = 0.85; l.spot_angle_attenuation = 0.75
		l.shadow_enabled = s > 0.0; l.shadow_bias = 0.06; l.visible = false
		body.add_child(l); heads.append(l)
	tail_light = OmniLight3D.new(); tail_light.light_color = Color(1.0, 0.12, 0.06); tail_light.omni_range = 4.5; tail_light.light_energy = 0.0
	tail_light.position = Vector3(0, TAILS[base].y - 0.25, TAILS[base].z - 0.75); tail_light.visible = false
	body.add_child(tail_light)
	if bar_red != null:
		bar_light = OmniLight3D.new(); bar_light.omni_range = 16.0; bar_light.light_energy = 0.0; bar_light.visible = false
		bar_light.position = Vector3(0, 1.8, -0.35); body.add_child(bar_light)
		bar_red.material_override = bar_red.material_override.duplicate(); bar_blue.material_override = bar_blue.material_override.duplicate()
	_beams(lp)

func helm_at() -> Vector3:
	return HELM[base]

## the inside, for the one looking out from the seat; the panes are clearer from there than from outside
var _cabin: Node3D = null
var _seats: MeshInstance3D = null         # the seats and dash seen from outside: the driver's own view has better ones
var _clear: Array = []
func cockpit(on: bool, car, lit: bool, day := 1.0) -> void:
	if on and _cabin == null:
		_cabin = Cabin.new(); body.add_child(_cabin); _cabin.setup(base, car.hull.eye, helm_at())
		for g in glass:
			var m = g.material_override
			if m is BaseMaterial3D:
				var c: BaseMaterial3D = m.duplicate(); c.albedo_color.a *= 0.3; _clear.append([g, m, c])
	if _cabin == null: return
	if _cabin.visible != on or not _cabin.has_meta("set"):
		_cabin.visible = on; _cabin.set_meta("set", true)
		for q in _clear: q[0].material_override = q[2] if on else q[1]
		if _seats != null: _seats.visible = not on
	if on: _cabin.frame(car, lit, day)

## the light you see in the air in front of the lamps: two soft cones, faded out along their length
func _beams(lp: Vector3) -> void:
	if _beam_mesh == null:
		var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
		for s in [1.0, -1.0]:
			for k in 24:
				var a0 := TAU * k / 24.0; var a1 := TAU * (k + 1) / 24.0
				var near0 := Vector3(cos(a0) * 0.12, sin(a0) * 0.05, 0.0); var near1 := Vector3(cos(a1) * 0.12, sin(a1) * 0.05, 0.0)
				var far0 := Vector3(cos(a0) * 2.3, sin(a0) * 0.75 - 0.25, 9.0); var far1 := Vector3(cos(a1) * 2.3, sin(a1) * 0.75 - 0.25, 9.0)
				var o := Vector3(s, 0, 0)          # (scaled out to the lamp's place below)
				for v in [[near0, 0.0], [far0, 1.0], [near1, 0.0], [near1, 0.0], [far0, 1.0], [far1, 1.0]]:
					st.set_uv(Vector2(0.5, v[1])); st.set_uv2(Vector2(o.x, 0.0)); st.set_normal(Vector3(v[0].x, v[0].y, 0.0).normalized())
					st.add_vertex(v[0])
		_beam_mesh = st.commit()
	beam = MeshInstance3D.new(); beam.mesh = _beam_mesh
	var m := ShaderMaterial.new(); m.shader = _beam_shader()
	m.set_shader_parameter("lamp_x", lp.x)
	beam.material_override = m; beam.position = Vector3(0, lp.y, lp.z)
	beam.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; beam.visible = false
	beam.custom_aabb = AABB(Vector3(-4, -2, 0), Vector3(8, 4, 10))
	body.add_child(beam)

static var _bsh: Shader = null
static func _beam_shader() -> Shader:
	if _bsh == null:
		_bsh = Shader.new()
		_bsh.code = """shader_type spatial;
render_mode unshaded, blend_add, cull_disabled, depth_draw_never, shadows_disabled, fog_disabled;
uniform float lamp_x = 0.6;
varying float along;
void vertex() { VERTEX.x += UV2.x * lamp_x; along = UV.y; }
void fragment() {
	float edge = abs(dot(normalize(NORMAL), normalize(VIEW)));
	ALBEDO = vec3(1.0, 0.93, 0.8);
	ALPHA = 0.05 * pow(1.0 - along, 1.7) * smoothstep(0.0, 0.75, edge);
}
"""
	return _bsh

static func _paint(mat: Material, tint: Color) -> Material:
	# the parked cars take their colour from the instance, a driven one from here: the same shader
	var m := mat.duplicate()
	if m is ShaderMaterial: m.set_shader_parameter("paint", Vector3(tint.r, tint.g, tint.b))
	return m

# ------------------------------------------------------------------ taking the model apart
## [mesh, material, group, paint, part]: group -1 the body, 0-3 a wheel, 4 the steering wheel. The library keeps a car in
## parts (see scripts/blender/objects/cars.py): only the four wheels come as one mesh, and are told apart by where they are.
static func _parts(statics, variant: String) -> Array:
	if _cut.has(variant):
		return _cut[variant]
	var out: Array = []
	var b := base_of(variant)
	var w: Dictionary = WHEELS[b]
	for sub in statics.templates["car_" + variant]:
		var src := statics.lib.get_node_or_null(String(sub.mesh)) as MeshInstance3D
		if src == null or src.mesh == null:
			continue
		var mat := src.mesh.surface_get_material(0)
		var tint := bool(sub.tint)
		var part := String(sub.get("part", "body"))
		if part != "wheels" and part != "helm":
			out.append([src.mesh, mat, -1, tint, part])
			continue
		var arr := src.mesh.surface_get_arrays(0)
		var vs: PackedVector3Array = arr[Mesh.ARRAY_VERTEX]; var ns: PackedVector3Array = arr[Mesh.ARRAY_NORMAL]; var us: PackedVector2Array = arr[Mesh.ARRAY_TEX_UV]
		var ix: PackedInt32Array = arr[Mesh.ARRAY_INDEX]
		var groups := {}
		for k in range(0, ix.size(), 3):
			var g := 4
			if part == "wheels":
				var mid := vs[ix[k]]
				g = (0 if mid.z > 0.0 else 2) + (0 if mid.x > 0.0 else 1)
			if not groups.has(g): groups[g] = PackedInt32Array()
			for q in 3: groups[g].append(ix[k + q])
		for g in groups:
			var off: Vector3 = HELM[b] if g == 4 else Vector3((1.0 if g % 2 == 0 else -1.0) * float(w.track) * 0.5, float(w.r), float(w.z[g / 2]))
			var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
			for i in groups[g]:
				st.set_normal(ns[i]); st.set_uv(us[i]); st.add_vertex(vs[i] - off)
			st.index()
			st.generate_tangents()
			out.append([st.commit(), mat, g, tint, part])
	_cut[variant] = out
	return out

# ------------------------------------------------------------------ every frame
func pose(car) -> void:
	_lean()
	transform = Transform3D(Basis(Vector3.UP, car.yaw) * Basis(Vector3.RIGHT, -car.pitch) * Basis(Vector3.BACK, car.roll), car.pos)
	body.transform = Transform3D(Basis(Vector3.RIGHT, -car.body_pitch - _tilt.y) * Basis(Vector3.BACK, car.body_roll + _tilt.z), Vector3(0, car.heave + car.shudder + _tilt.x, 0))
	for i in 4:
		var w: Array = wheels[i]
		w[0].position.y = float(spec.r) + car.wheel_y[i] + float(_h[i])
		if i < 2: w[0].rotation.y = car.steer
		w[1].rotation.x = car.spin_f if i < 2 else car.spin_r
	if helm != null:
		var ax := Vector3(0, sin(0.35), cos(0.35))
		helm.basis = Basis(ax, -car.steer * 5.0)

func set_lights(on: bool, brake: bool) -> void:
	if on != _head or _lamp_ok != _lamp_was:
		_head = on; _lamp_was = _lamp_ok.duplicate()
		for m in lenses: m.material_override = _lens_on if on and _lamp_ok[int(m.get_meta("side", 0))] else m.mesh.surface_get_material(0)
		beam.visible = on and (_lamp_ok[0] or _lamp_ok[1])
		for i in heads.size():
			heads[i].visible = on and _lamp_ok[i]; heads[i].light_energy = 20.0 if on else 0.0
	var b := (2 if brake else (1 if on else 0))
	if b != _brake:
		_brake = b
		for m in tails: m.material_override = _tail_on if b > 0 else m.mesh.surface_get_material(0)
		_tail_on.emission_energy_multiplier = 4.5 if b == 2 else 1.4
		tail_light.visible = b > 0
		tail_light.light_energy = 1.3 if b == 2 else 0.3

## The corners sink on a flat or a bare hub and rise on the jack: the body leans with them.
func _lean() -> void:
	var zf := float(spec.z[0]); var zr := float(spec.z[1]); var tr := float(spec.track)
	var f := (float(_h[0]) + float(_h[1])) * 0.5; var r := (float(_h[2]) + float(_h[3])) * 0.5
	_tilt = Vector3(lerpf(r, f, -zr / (zf - zr)), atan2(f - r, zf - zr), atan2(float(_h[0]) + float(_h[2]) - float(_h[1]) - float(_h[3]), tr * 2.0))

func open(part: String, how := 1.0) -> void:
	if hinges.has(part): hinges[part].want = how
	if part == "boot" and hinges.has("boot2"): hinges.boot2.want = how          # the van's second rear door

func sync(parts, dt: float, at_once := false) -> bool:
	var moving := false
	# ---- wheels
	for i in 4:
		var on: bool = parts.has("tire%d" % i); var up: bool = parts.jack[i]
		wheels[i][1].visible = on
		if not on and _hubs[i] == null:
			_hubs[i] = _extra("hub")
			if _hubs[i] == null: _hubs[i] = Node3D.new()
			_hubs[i].scale.x = 1.0 if i % 2 == 0 else -1.0; wheels[i][0].add_child(_hubs[i])
		if _hubs[i] != null: _hubs[i].visible = not on
		if up and _jacks[i] == null:
			_jacks[i] = _jack(); add_child(_jacks[i])
			_jacks[i].position = Vector3((float(spec.track) * 0.5 - 0.06) * (1.0 if i % 2 == 0 else -1.0), 0.0, float(spec.z[i / 2]) - 0.42 * (1.0 if i < 2 else -1.0))
		if _jacks[i] != null: _jacks[i].visible = up
		var want: float = 0.055 if up else ((-(float(spec.r) - 0.15) if not on else -0.065 * (1.0 - smoothstep(0.0, 0.5, float(parts.air[i])))))
		var was: float = _h[i]; _h[i] = want if at_once else move_toward(was, want, dt * (0.35 if want < was and not on else 0.12))
		if _h[i] != was: moving = true
	# ---- glass and lamps
	for k in panes:
		if k == "": panes[k].visible = parts.shell() > 0.0 or parts.good("pane_rear")
		else: panes[k].visible = parts.good("pane_" + k.trim_suffix("2"))
	_lamp_ok = [parts.lamp(0), parts.lamp(1)]
	for m in lenses:
		if m.has_meta("side"): m.visible = parts.has("lamp_l" if int(m.get_meta("side")) == 0 else "lamp_r")
	# ---- what opens
	if hinges.has("hood"): hinges.hood.want = 1.0 if parts.hood else 0.0
	if parts.hood and _bay == null: _open_bay()
	for k in hinges:
		var h: Dictionary = hinges[k]
		if float(h.now) == float(h.want): continue
		moving = true
		h.now = float(h.want) if at_once else move_toward(float(h.now), float(h.want), dt * 2.1)
		h.node.basis = Basis(h.axis, float(h.open) * smoothstep(0.0, 1.0, float(h.now)))
	if _bay != null:
		_bay.visible = parts.hood or (hinges.has("hood") and float(hinges.hood.now) > 0.0)
		var bt := _bay.find_child("battery", true, false)
		if bt is Node3D: bt.visible = parts.has("battery")
	return moving

## things a car only shows once it is opened up: the engine bay, a bare hub
static var _loose: Dictionary = {}
func _extra(which: String) -> Node3D:
	if not _loose.has(base):
		var path := "res://assets/models/cars/%s.glb" % base
		_loose[base] = load(path).instantiate() if ResourceLoader.exists(path) else null
	var src = _loose[base]
	var n = src.find_child(which, true, false) if src != null else null
	if n == null: return null
	var d: Node3D = n.duplicate(); d.visible = true
	if d is MeshInstance3D or d.get_child_count() > 0: Mats.apply(d)
	return d

func _open_bay() -> void:
	_bay = _extra("bay")
	if _bay == null: return
	if _bay.find_child("battery", true, false) == null:
		var b := _extra("battery")
		if b != null: b.name = "battery"; _bay.add_child(b)
	body.add_child(_bay)

func _jack() -> Node3D:
	if ResourceLoader.exists("res://assets/models/cars/jack.glb"):
		var j: Node3D = load("res://assets/models/cars/jack.glb").instantiate(); Mats.apply(j); return j
	var n := Node3D.new(); var red := StandardMaterial3D.new(); red.albedo_color = Color(0.35, 0.06, 0.04); red.metallic = 0.5; red.roughness = 0.55
	for q in [[Vector3(0.2, 0.02, 0.11), Vector3(0, 0.01, 0), 0.0], [Vector3(0.03, 0.02, 0.17), Vector3(0, 0.08, 0.05), 0.95], [Vector3(0.03, 0.02, 0.17), Vector3(0, 0.08, -0.05), -0.95], [Vector3(0.1, 0.02, 0.06), Vector3(0, 0.155, 0), 0.0]]:
		var m := MeshInstance3D.new(); var bx := BoxMesh.new(); bx.size = q[0]; m.mesh = bx; m.material_override = red; m.position = q[1]; m.rotation.x = q[2]; n.add_child(m)
	return n

## the police bar: alternating lamps
func flash(t: float, on: bool) -> void:
	if bar_light == null:
		return
	var red := fmod(t, 0.5) < 0.25
	var beat := fmod(t, 0.125) < 0.08
	for i in 2:
		var m: StandardMaterial3D = (bar_red if i == 0 else bar_blue).material_override
		var lit := on and beat and (red == (i == 0))
		m.emission_enabled = lit
		m.emission = Color(1.0, 0.05, 0.04) if i == 0 else Color(0.08, 0.2, 1.0)
		m.emission_energy_multiplier = 7.0
	bar_light.visible = on and beat
	bar_light.light_energy = 5.0
	bar_light.light_color = Color(1.0, 0.1, 0.08) if red else Color(0.15, 0.3, 1.0)

# ------------------------------------------------------------------ whoever is at the wheel, seen from outside
var _driver: Node3D = null

func empty_seat() -> void:
	if _driver != null: _driver.visible = false
	cockpit(false, null, false)

## `whole`: seen from outside; otherwise just the arms, for the one who is sitting there
var _whole := -1
func show_driver(whole: bool, eye: Vector3) -> void:
	if _driver == null:
		_driver = Node3D.new(); body.add_child(_driver)
		var cloth := StandardMaterial3D.new(); cloth.albedo_color = Color(0.13, 0.14, 0.15); cloth.roughness = 0.95
		var skin := StandardMaterial3D.new(); skin.albedo_color = Color(0.52, 0.38, 0.3); skin.roughness = 0.75
		var hair := StandardMaterial3D.new(); hair.albedo_color = Color(0.07, 0.055, 0.045); hair.roughness = 0.9
		var arm := [false]
		var put := func(mesh: Mesh, mat: Material, xf: Transform3D) -> void:
			var m := MeshInstance3D.new(); m.mesh = mesh; m.material_override = mat; m.transform = xf; _driver.add_child(m); m.set_meta("arm", arm[0])
		var head := SphereMesh.new(); head.radius = 0.1; head.height = 0.25; head.radial_segments = 20; head.rings = 12
		put.call(head, skin, Transform3D(Basis(), eye + Vector3(0, -0.02, -0.07)))
		var cap := SphereMesh.new(); cap.radius = 0.112; cap.height = 0.235; cap.radial_segments = 20; cap.rings = 12
		put.call(cap, hair, Transform3D(Basis(), eye + Vector3(0, 0.02, -0.1)))
		var neck := CylinderMesh.new(); neck.top_radius = 0.05; neck.bottom_radius = 0.065; neck.height = 0.14
		put.call(neck, skin, Transform3D(Basis(), eye + Vector3(0, -0.17, -0.09)))
		var torso := CapsuleMesh.new(); torso.radius = 0.16; torso.height = 0.62; torso.radial_segments = 20
		put.call(torso, cloth, Transform3D(Basis(Vector3.RIGHT, -0.14) * Basis.from_scale(Vector3(1.18, 1, 0.82)), eye + Vector3(0, -0.5, -0.13)))
		arm[0] = true
		for s in [1.0, -1.0]:
			var sh: Vector3 = eye + Vector3(0.19 * s, -0.3, -0.1)
			var el := sh + Vector3(0.05 * s, -0.24, 0.16)
			var hd := helm_at() + Vector3(0.18 * s, 0.03, -0.035)
			for seg in [[sh, el, 0.058], [el, hd, 0.045]]:
				var a: Vector3 = seg[0]; var b: Vector3 = seg[1]
				var c := CapsuleMesh.new(); c.radius = seg[2]; c.height = a.distance_to(b) + 0.07; c.radial_segments = 12
				var y := (b - a).normalized(); var x := y.cross(Vector3.BACK).normalized()
				put.call(c, cloth, Transform3D(Basis(x, y, x.cross(y)), (a + b) * 0.5))
			var hm := SphereMesh.new(); hm.radius = 0.048; hm.height = 0.1; hm.radial_segments = 12; hm.rings = 8
			put.call(hm, skin, Transform3D(Basis(), hd))
	_driver.visible = true
	if _whole != int(whole):
		_whole = int(whole)
		for m in _driver.get_children(): m.visible = whole or m.get_meta("arm")
