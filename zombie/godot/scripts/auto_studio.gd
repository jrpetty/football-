extends SceneTree
## Looks at the works' models in their own shader, without the game: --script res://scripts/auto_studio.gd -- <out folder> <view set> <types...>
## view sets: turn (three sides), icon (one, for the windows), night

const D := preload("res://scripts/auto_defs.gd")
var args: PackedStringArray
var root3: Node3D
var cam: Camera3D
var env: Environment
var sun: DirectionalLight3D

func _initialize() -> void:
	args = OS.get_cmdline_user_args()
	_go.call_deferred()

func _mat(kind: String) -> ShaderMaterial:
	var m := ShaderMaterial.new(); m.shader = load("res://scripts/auto_%s.gdshader" % kind)
	for t in ["a", "n"]: m.set_shader_parameter("worn_" + t, load("res://assets/auto/worn_%s.webp" % t))
	return m

func _go() -> void:
	root3 = Node3D.new(); root.add_child(root3)
	env = Environment.new()
	var sky := Sky.new(); var ps := ProceduralSkyMaterial.new()
	ps.sky_top_color = Color(0.30, 0.42, 0.58); ps.sky_horizon_color = Color(0.72, 0.76, 0.78); ps.ground_bottom_color = Color(0.36, 0.33, 0.28); ps.ground_horizon_color = Color(0.62, 0.62, 0.6); ps.ground_curve = 0.3
	sky.sky_material = ps; env.sky = sky; env.background_mode = Environment.BG_SKY; env.ambient_light_source = Environment.AMBIENT_SOURCE_SKY; env.ambient_light_energy = 1.0
	env.tonemap_mode = Environment.TONE_MAPPER_ACES; env.tonemap_exposure = 1.0; env.glow_enabled = true
	var we := WorldEnvironment.new(); we.environment = env; root3.add_child(we)
	sun = DirectionalLight3D.new(); sun.light_energy = 1.5; sun.light_color = Color(1.0, 0.94, 0.84); sun.shadow_enabled = true; sun.rotation = Vector3(-0.75, 0.65, 0); sun.directional_shadow_max_distance = 40.0
	root3.add_child(sun)
	var night := args[1] == "night"
	if night: sun.light_energy = 0.04; env.ambient_light_energy = 0.05; ps.sky_top_color = Color(0.01, 0.015, 0.03); ps.sky_horizon_color = Color(0.02, 0.025, 0.04)
	var g := MeshInstance3D.new(); var pm := PlaneMesh.new(); pm.size = Vector2(80, 80); g.mesh = pm
	var gm := StandardMaterial3D.new(); gm.albedo_color = Color(0.23, 0.20, 0.15); gm.roughness = 1.0; g.material_override = gm; root3.add_child(g)
	if args[1] == "icon":
		root.transparent_bg = true; env.background_mode = Environment.BG_CLEAR_COLOR; g.visible = false; env.glow_enabled = false; sun.light_energy = 2.1; env.ambient_light_energy = 1.7
	cam = Camera3D.new(); cam.fov = 24.0 if args[1] == "icon" else 38.0; root3.add_child(cam); cam.make_current()
	var body := _mat("body"); var goods := _mat("goods"); var line := _mat("line")
	if args[1] == "icon":                                       # cut off at the ground
		for m in [body, line]:
			var sh := Shader.new(); sh.code = m.shader.code.replace("\"auto_worn", "\"res://scripts/auto_worn").replace("varying flat int id;", "varying flat int id; varying float above;").replace("void fragment() {", "void fragment() {\n	if (above < 0.0) discard;")
			var i := sh.code.rfind("}", sh.code.find("void fragment()")); sh.code = sh.code.insert(i, "\n	above = (MODEL_MATRIX * vec4(VERTEX, 1.0)).y;\n"); m.shader = sh
	body.set_shader_parameter("glow", 1.0 if night else 0.75); body.set_shader_parameter("pool", 0.9); line.set_shader_parameter("now", 1000.0)
	for i in range(2, args.size()):
		var t := args[i]; var bits := t.split("+")          # rig, or a goods.glb mesh: g:line, or rig@fore for a close look
		var at := bits[0].split("@"); var type := at[0]
		var n := Node3D.new()
		if type in ["belt", "belt2"]:
			var src: Node = load("res://assets/auto/goods.glb").instantiate(); var two := "2" if type == "belt2" else ""
			for k in 3:
				for q in [["line" + two, 0.8], ["trestle", 0.0]]:
					var mi := MeshInstance3D.new(); mi.mesh = (src.find_child(q[0], true, false) as MeshInstance3D).mesh; mi.position = Vector3(0, q[1], (k - 1) * 2.0); mi.material_override = line; mi.scale.y = 0.67 if q[1] == 0.0 else 1.0; n.add_child(mi)
		elif type.begins_with("g:"):
			var src: Node = load("res://assets/auto/goods.glb").instantiate(); var x := 0.0
			for nm in type.substr(2).split(","):
				var mi := MeshInstance3D.new(); mi.mesh = (src.find_child(nm, true, false) as MeshInstance3D).mesh; mi.position = Vector3(x, 0.8, 0)
				mi.material_override = line if (nm.begins_with("line") or nm.begins_with("bend") or nm.begins_with("tres")) else goods; n.add_child(mi); x += mi.mesh.get_aabb().size.x + 0.4
		else:
			n.add_child(load("res://assets/auto/%s.glb" % type).instantiate()); _dress(n, body)
		root3.add_child(n)
		var box := _box(n); box = box.intersection(AABB(Vector3(-50, 0, -50), Vector3(100, 100, 100)))
		var c := box.get_center(); var r := box.size.length() * 0.5
		var sets: Array = [[0.62, 0.30, 1.0], [-2.2, 0.34, 1.0], [1.9, 0.12, 0.62]]
		if args[1] == "icon": sets = [[0.62, 0.36, 1.0]]
		if at.size() > 1:
			var f := at[1].split(","); c = Vector3(float(f[0]), float(f[1]), float(f[2])); r = float(f[3]); sets = [[float(f[4]), float(f[5]), 1.0]]
		var k := 0
		for s in sets:
			var dir := Vector3(sin(s[0]) * cos(s[1]), sin(s[1]), cos(s[0]) * cos(s[1]))
			cam.position = c + dir * (r / sin(deg_to_rad(cam.fov * 0.5)) * 0.86 * s[2]); cam.look_at(c)
			for q in 3: await process_frame
			await RenderingServer.frame_post_draw
			var img := root.get_texture().get_image()
			img.save_png("%s/%s_%s%d.png" % [args[0], t.replace(":", "_").replace(",", "_").replace("@", "_").left(40), "n" if night else "", k]); k += 1
		n.queue_free(); await process_frame
	quit()

func _dress(n: Node, mat: Material) -> void:
	if n is MeshInstance3D:
		for i in n.mesh.get_surface_count(): n.set_surface_override_material(i, mat)
	for c in n.get_children(): _dress(c, mat)

func _box(n: Node) -> AABB:
	var out := AABB(); var first := true
	for mi in n.find_children("*", "MeshInstance3D", true, false):
		var b: AABB = mi.global_transform * mi.get_aabb()
		out = b if first else out.merge(b); first = false
	return out
