class_name Mats
## Material library. Meshes come out of the exporter carrying only a material *name*; the look of each name
## (colour, maps, roughness…) is in assets/materials.json, and is turned into one shared Godot material here.

static var _defs: Dictionary = {}
static var _cache: Dictionary = {}
static var _tex: Dictionary = {}
static var _over: Dictionary = {}
static var _over_loaded := false

## photographic replacements for some of the procedural textures: original file -> {map, normal, rough, tint, uv}
static func overrides() -> Dictionary:
	if not _over_loaded:
		_over_loaded = true
		var f := FileAccess.open("res://assets/tex/overrides.json", FileAccess.READ)
		if f != null:
			var o = JSON.parse_string(f.get_as_text())
			if o is Dictionary:
				_over = o
	return _over

static func defs() -> Dictionary:
	if _defs.is_empty():
		var f := FileAccess.open("res://assets/materials.json", FileAccess.READ)
		if f != null:
			_defs = JSON.parse_string(f.get_as_text()).materials
	return _defs

## the scanned and hand-built models bring maps of their own (assets/tex/obj): name -> {maps, color, rough, metal, ...}
static var _obj: Dictionary = {}
static func obj_defs() -> Dictionary:
	if _obj.is_empty():
		var f := FileAccess.open("res://assets/tex/obj/materials.json", FileAccess.READ)
		var d = JSON.parse_string(f.get_as_text()) if f != null else null
		_obj = d if d is Dictionary and not d.is_empty() else {"": {}}
		# the items' maps lie in a folder of their own (assets/tex/items), and their glass has its own shader
		f = FileAccess.open("res://assets/tex/items/materials.json", FileAccess.READ); d = JSON.parse_string(f.get_as_text()) if f != null else null
		if d is Dictionary:
			for k in d:
				if d[k] is Dictionary and not _obj.has(k): _obj[k] = d[k]; _obj[k]["dir"] = "items/"
	return _obj

## car paint: the picture holds what lies on the paint (dirt, rust, bare trim), its alpha how much of the paint shows;
## the paint's own colour is the instance's, or `paint` for a car that drives
static var _paint_sh: Shader = null
static func paint_shader() -> Shader:
	if _paint_sh == null:
		_paint_sh = Shader.new()
		_paint_sh.code = """shader_type spatial;
uniform sampler2D tex_a : source_color, filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D tex_n : hint_normal, filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D tex_r : filter_linear_mipmap_anisotropic, repeat_enable;
uniform vec3 paint = vec3(1.0);
uniform float coat = 0.5;
// The Compatibility renderer works in screen values, the others in linear ones: the sums below are always linear.
vec3 lin(vec3 c) { return OUTPUT_IS_SRGB ? mix(pow((c + 0.055) / 1.055, vec3(2.4)), c / 12.92, lessThan(c, vec3(0.04045))) : c; }
vec3 out_(vec3 c) { return OUTPUT_IS_SRGB ? mix(1.055 * pow(max(c, vec3(0.0)), vec3(1.0 / 2.4)) - 0.055, c * 12.92, lessThan(c, vec3(0.0031308))) : c; }
void fragment() {
	vec4 t = texture(tex_a, UV); t.rgb = lin(t.rgb); vec3 r = texture(tex_r, UV).rgb;
	ALBEDO = out_(t.rgb + t.a * min(COLOR.rgb * paint, vec3(0.78)));
	NORMAL_MAP = texture(tex_n, UV).rgb;
	ROUGHNESS = r.g; METALLIC = r.b; AO = r.r; AO_LIGHT_AFFECT = 0.3;
	CLEARCOAT = t.a * coat; CLEARCOAT_ROUGHNESS = 0.12;
}
"""
	return _paint_sh

## skins of buildings: a tile in metres, the paint's colour from the vertices, and grime by the height up the wall (vertex
## alpha: 0 at the ground, 1 under the eaves), so that no two walls look alike
static var _wall_sh: Shader = null
static func wall_shader() -> Shader:
	if _wall_sh == null:
		_wall_sh = Shader.new()
		_wall_sh.code = """shader_type spatial;
uniform sampler2D tex_a : source_color, filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D tex_n : hint_normal, filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D tex_r : filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D tex_g : filter_linear_mipmap, repeat_enable;
uniform vec2 uvs = vec2(1.0);
uniform float masked = 0.0;
uniform float grime = 1.0;
uniform float bump = 1.0;
uniform vec3 soil = vec3(0.10, 0.082, 0.058);
// The Compatibility renderer works in screen values, the others in linear ones: the sums below are always linear.
vec3 lin(vec3 c) { return OUTPUT_IS_SRGB ? mix(pow((c + 0.055) / 1.055, vec3(2.4)), c / 12.92, lessThan(c, vec3(0.04045))) : c; }
vec3 out_(vec3 c) { return OUTPUT_IS_SRGB ? mix(1.055 * pow(max(c, vec3(0.0)), vec3(1.0 / 2.4)) - 0.055, c * 12.92, lessThan(c, vec3(0.0031308))) : c; }
void fragment() {
	vec2 uv = UV * uvs;
	vec4 t = texture(tex_a, uv); t.rgb = lin(t.rgb); vec3 r = texture(tex_r, uv).rgb;
	vec3 g = texture(tex_g, UV * vec2(0.131, 0.137)).rgb; vec3 g2 = texture(tex_g, UV * vec2(0.61, 0.47)).rgb;
	float run = texture(tex_g, UV * vec2(0.37, 0.071) + 0.31).g;
	vec3 c = mix(t.rgb * COLOR.rgb, t.rgb + t.a * COLOR.rgb, masked);
	float h = COLOR.a; float n = (g2.r - 0.5) * 0.34 + (g.r - 0.5) * 0.30;
	float low = smoothstep(0.34, 0.0, h + n); float high = smoothstep(0.72, 1.10, h + (g2.g - 0.5) * 0.7);
	float cloud = smoothstep(0.42, 0.82, g.r * 0.6 + g2.g * 0.4);
	float rain = smoothstep(0.52, 0.86, run * 0.75 + g2.b * 0.25) * (0.35 + 0.65 * smoothstep(0.1, 0.9, h));
	float d = clamp(low * 0.80 + high * 0.40 + cloud * 0.34 + rain * 0.42, 0.0, 0.92) * grime;
	c = mix(c, c * 0.34 + mix(soil, vec3(0.062, 0.066, 0.040), g.b) * 0.42, d) * (1.0 + (g.b - 0.5) * 0.40 * grime);
	ALBEDO = out_(c);
	NORMAL_MAP = texture(tex_n, uv).rgb; NORMAL_MAP_DEPTH = bump;
	ROUGHNESS = mix(r.g, 0.95, d * 0.8); METALLIC = r.b * (1.0 - d); AO = r.r; AO_LIGHT_AFFECT = 0.35;
}
"""
	return _wall_sh

static func _obj_mat(id: String, d: Dictionary, tint: bool) -> Material:
	if bool(d.get("wall", false)):
		var wm := ShaderMaterial.new(); wm.shader = wall_shader(); wm.resource_name = id
		var w := "obj/" + String(d.maps); var u: Array = d.get("uv", [1, 1])
		wm.set_shader_parameter("tex_a", tex(w + "_a.webp")); wm.set_shader_parameter("tex_n", tex(w + "_n.webp")); wm.set_shader_parameter("tex_r", tex(w + "_r.webp")); wm.set_shader_parameter("tex_g", tex("obj/grime.webp"))
		wm.set_shader_parameter("uvs", Vector2(u[0], u[1])); wm.set_shader_parameter("masked", 1.0 if bool(d.get("masked", false)) else 0.0)
		wm.set_shader_parameter("grime", float(d.get("grime", 1.0))); wm.set_shader_parameter("bump", float(d.get("normal", 1.0)))
		return wm
	if bool(d.get("paint", false)):
		var sm := ShaderMaterial.new(); sm.shader = paint_shader(); sm.resource_name = id
		var b := "obj/" + String(d.maps)
		sm.set_shader_parameter("tex_a", tex(b + "_a.webp")); sm.set_shader_parameter("tex_n", tex(b + "_n.webp")); sm.set_shader_parameter("tex_r", tex(b + "_r.webp"))
		sm.set_shader_parameter("coat", float(d.get("coat", 0.5)))
		return sm
	if d.has("shader"):
		var g := ShaderMaterial.new(); g.shader = load("res://assets/tex/" + String(d.shader)); g.resource_name = id; var ps: Dictionary = d.get("params", {})
		for k in ps: g.set_shader_parameter(k, Color(ps[k][0], ps[k][1], ps[k][2]) if ps[k] is Array else float(ps[k]))
		return g
	var m := StandardMaterial3D.new()
	m.resource_name = id
	var c: Array = d.get("color", [1, 1, 1]); m.albedo_color = Color(c[0], c[1], c[2])
	m.roughness = float(d.get("rough", 1.0)); m.metallic = float(d.get("metal", 0.0))
	if d.has("maps"):
		var base := String(d.get("dir", "obj/")) + String(d.maps)
		m.albedo_texture = tex(base + "_a.webp")
		m.normal_enabled = true; m.normal_texture = tex(base + "_n.webp"); m.normal_scale = float(d.get("normal", 1.0))
		var orm := tex(base + "_r.webp")
		if not d.has("rough"):
			m.roughness_texture = orm; m.roughness_texture_channel = BaseMaterial3D.TEXTURE_CHANNEL_GREEN
		if not d.has("metal"):
			m.metallic = 1.0; m.metallic_texture = orm; m.metallic_texture_channel = BaseMaterial3D.TEXTURE_CHANNEL_BLUE
		m.ao_enabled = true; m.ao_texture = orm; m.ao_texture_channel = BaseMaterial3D.TEXTURE_CHANNEL_RED; m.ao_light_affect = 0.3
	if d.has("uv"):
		var u: Array = d.uv; m.uv1_scale = Vector3(u[0], u[1], 1.0)
	match String(d.get("alpha", "")):
		"scissor": m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA_SCISSOR; m.alpha_scissor_threshold = 0.5; m.alpha_antialiasing_mode = BaseMaterial3D.ALPHA_ANTIALIASING_ALPHA_TO_COVERAGE
		"blend": m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; m.albedo_color.a = float(d.get("opacity", 1.0))
	if bool(d.get("two_sided", false)): m.cull_mode = BaseMaterial3D.CULL_DISABLED
	if d.has("emission"):
		var e: Array = d.emission; m.emission_enabled = true; m.emission = Color(e[0], e[1], e[2]); m.emission_energy_multiplier = float(d.get("energy", 1.0))
	if d.has("clearcoat"): m.clearcoat_enabled = true; m.clearcoat = float(d.clearcoat); m.clearcoat_roughness = float(d.get("coat_rough", 0.2))
	if tint or bool(d.get("vertex", false)): m.vertex_color_use_as_albedo = true
	m.texture_filter = BaseMaterial3D.TEXTURE_FILTER_LINEAR_WITH_MIPMAPS_ANISOTROPIC
	return m

static func tex(file) -> Texture2D:
	if file == null or String(file) == "":
		return null
	if not _tex.has(file):
		_tex[file] = load("res://assets/tex/" + String(file))
	return _tex[file]

## the Godot material for an exported material id; `tint` makes a variant that takes per-instance colour
static func get_mat(id: String, tint := false) -> Material:
	var key := id + ("#t" if tint else "")
	if _cache.has(key):
		return _cache[key]
	if obj_defs().has(id):
		_cache[key] = _obj_mat(id, obj_defs()[id], tint)
		return _cache[key]
	var d = defs().get(id)
	if d == null:
		return null
	var m := StandardMaterial3D.new()
	m.resource_name = id
	m.albedo_color = Color(String(d.color))
	m.roughness = float(d.roughness)
	m.metallic = float(d.metalness)
	var scale := Vector3(float(d.repeat[0]), float(d.repeat[1]), 1.0)
	var ov = overrides().get(d.map) if d.map != null else null
	var map = d.map; var nmap = d.normalMap; var rmap = d.roughnessMap; var amap = d.aoMap
	if ov != null:
		map = ov.map; nmap = ov.normal; rmap = ov.rough; amap = ov.rough
		scale *= float(ov.uv)
		m.albedo_color = m.albedo_color * Color(float(ov.tint[0]), float(ov.tint[1]), float(ov.tint[2]))
	m.uv1_scale = scale
	if map != null:
		m.albedo_texture = tex(map)
	if nmap != null:
		m.normal_enabled = true
		m.normal_texture = tex(nmap)
		m.normal_scale = float(d.normalScale)
	if rmap != null:
		m.roughness_texture = tex(rmap)
		m.roughness_texture_channel = BaseMaterial3D.TEXTURE_CHANNEL_GREEN
		m.roughness = 1.0
	if d.metalnessMap != null:
		m.metallic_texture = tex(d.metalnessMap)
		m.metallic_texture_channel = BaseMaterial3D.TEXTURE_CHANNEL_BLUE
		m.metallic = 1.0
	if amap != null:
		m.ao_enabled = true
		m.ao_texture = tex(amap)
		m.ao_texture_channel = BaseMaterial3D.TEXTURE_CHANNEL_RED
		m.ao_light_affect = 0.25
	var em := Color(String(d.emissive))
	if (em.r + em.g + em.b) > 0.001 and float(d.emissiveIntensity) > 0.0:
		m.emission_enabled = true
		m.emission = em
		m.emission_energy_multiplier = float(d.emissiveIntensity)
		if d.emissiveMap != null:
			m.emission_texture = tex(d.emissiveMap)
	if float(d.alphaTest) > 0.0:
		m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA_SCISSOR
		m.alpha_scissor_threshold = float(d.alphaTest)
	elif bool(d.transparent):
		m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
		m.albedo_color.a = float(d.opacity)
	if int(d.side) == 2:
		m.cull_mode = BaseMaterial3D.CULL_DISABLED
	elif int(d.side) == 1:
		m.cull_mode = BaseMaterial3D.CULL_FRONT
	if bool(d.vertexColors) or tint:
		m.vertex_color_use_as_albedo = true
	if float(d.clearcoat) > 0.0:
		m.clearcoat_enabled = true
		m.clearcoat = float(d.clearcoat)
		m.clearcoat_roughness = 0.45
	m.texture_filter = BaseMaterial3D.TEXTURE_FILTER_LINEAR_WITH_MIPMAPS_ANISOTROPIC
	_cache[key] = m
	return m

## the wind-blown version of a plant material: leaves (alpha-cut) flutter, trunks only lean
static var foliage_mats: Array = []
static func foliage(id: String) -> Material:
	var key := id + "#f"
	if _cache.has(key):
		return _cache[key]
	var d = defs().get(id)
	if d == null:
		return null
	var m := ShaderMaterial.new()
	m.shader = load("res://shaders/foliage.gdshader")
	m.resource_name = id
	var leaf := float(d.alphaTest) > 0.0
	if d.map != null:
		m.set_shader_parameter("albedo_tex", tex(d.map))
	if d.normalMap != null and not leaf:
		m.set_shader_parameter("normal_tex", tex(d.normalMap)); m.set_shader_parameter("use_normal", true)
	var c := Color(String(d.color))
	# needles and leaves were painted for a brighter sky than this one
	m.set_shader_parameter("tint", Color(c.r, c.g, c.b) * (Color(0.74, 0.8, 0.66) if leaf else Color.WHITE))
	m.set_shader_parameter("alpha_cut", float(d.alphaTest) if leaf else 0.0)
	m.set_shader_parameter("leaf", 1.0 if leaf else 0.0)
	m.set_shader_parameter("roughness", 0.8 if leaf else float(d.roughness))
	_cache[key] = m
	foliage_mats.append(m)
	return m

## swap the placeholder materials on every mesh under `root` for the real ones (by name)
static func apply(root: Node) -> void:
	if root is MeshInstance3D and root.mesh != null:
		fix_mesh(root.mesh)
	for c in root.get_children():
		apply(c)

static var _fixed: Dictionary = {}
static func fix_mesh(mesh: Mesh, tint := false) -> void:
	if _fixed.has(mesh):
		return
	_fixed[mesh] = true
	for s in mesh.get_surface_count():
		var cur := mesh.surface_get_material(s)
		if cur == null:
			continue
		var real := get_mat(cur.resource_name, tint)
		if real != null:
			mesh.surface_set_material(s, real)
