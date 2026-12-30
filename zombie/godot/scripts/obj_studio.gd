extends SceneTree
## Development: pictures of single models in plain daylight, for judging them up close. Not exported.
##   <godot> --path zombie/godot -s res://scripts/obj_studio.gd -- --out=/dir --files=res://a.glb,/abs/b.gltf
##       [--views=side,quarter,back,top,front] [--fov=30] [--ground] [--hour=noon|dusk|flat] [--at=x,y,z,dist,yaw,pitch] [--node=lib12]
const VIEWS := {"side": [PI / 2, 0.06], "quarter": [0.65, 0.3], "front": [0.0, 0.08], "back": [PI + 0.6, 0.3], "top": [0.4, 1.2], "left": [-PI / 2, 0.06], "low": [0.8, -0.35], "q2": [-0.65, 0.25]}
var out := "/tmp"
var files: Array = []
var views: Array = ["side", "quarter"]
var fov := 28.0
var ground := false
var at: Array = []
var node := ""
var light := "noon"
var cams: Array = []               # --cams=name:x,y,z,tx,ty,tz;...  a whole place seen from given points
var ajar := false                 # --open: a car with everything that opens standing open
var clutter := false              # --props: the furniture of assets/world/props.json as well

func _initialize() -> void:
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--out="): out = a.substr(6)
		elif a.begins_with("--files="): files = Array(a.substr(8).split(","))
		elif a.begins_with("--views="): views = Array(a.substr(8).split(","))
		elif a.begins_with("--fov="): fov = float(a.substr(6))
		elif a == "--ground": ground = true
		elif a.begins_with("--at="): at = Array(a.substr(5).split_floats(","))
		elif a.begins_with("--node="): node = a.substr(7)
		elif a.begins_with("--hour="): light = a.substr(7)
		elif a.begins_with("--cams="): cams = Array(a.substr(7).split(";"))
		elif a == "--props": clutter = true
		elif a == "--open": ajar = true
		elif a == "--nolod": root.mesh_lod_threshold = 0.0
	DirAccess.make_dir_recursive_absolute(out)
	run.call_deferred()

func _bounds(n: Node, xf: Transform3D, box: Array) -> void:
	if n is Node3D: xf = xf * (n as Node3D).transform
	if n is MeshInstance3D and n.mesh != null and n.visible:
		var b: AABB = xf * n.mesh.get_aabb()
		if box.is_empty(): box.append(b)
		else: box[0] = box[0].merge(b)
	for c in n.get_children(): _bounds(c, xf, box)

func _count(n: Node) -> int:
	var t := 0
	if n is MeshInstance3D and n.mesh != null:
		for s in n.mesh.get_surface_count():
			var ix = n.mesh.surface_get_arrays(s)[Mesh.ARRAY_INDEX]
			t += (ix.size() if ix != null else n.mesh.surface_get_arrays(s)[Mesh.ARRAY_VERTEX].size()) / 3
	for c in n.get_children(): t += _count(c)
	return t

func run() -> void:
	var env := Environment.new()
	var sky := Sky.new(); var pm := ProceduralSkyMaterial.new()
	pm.sky_top_color = Color(0.32, 0.45, 0.66); pm.sky_horizon_color = Color(0.72, 0.77, 0.82); pm.ground_bottom_color = Color(0.16, 0.15, 0.13); pm.ground_horizon_color = Color(0.45, 0.45, 0.43)
	sky.sky_material = pm; env.sky = sky; env.background_mode = Environment.BG_COLOR; env.background_color = Color(0.32, 0.34, 0.36)
	env.ambient_light_source = Environment.AMBIENT_SOURCE_SKY; env.reflected_light_source = Environment.REFLECTION_SOURCE_SKY
	env.tonemap_mode = Environment.TONE_MAPPER_FILMIC; env.ssao_enabled = true
	var we := WorldEnvironment.new(); we.environment = env; root.add_child(we)
	var sun := DirectionalLight3D.new(); sun.light_energy = 1.5; sun.light_color = Color(1.0, 0.95, 0.87); sun.rotation = Vector3(-0.85, 0.7, 0); sun.shadow_enabled = true; sun.directional_shadow_max_distance = 40.0; root.add_child(sun)
	if light == "dusk": sun.rotation = Vector3(-0.2, 0.9, 0); sun.light_color = Color(1.0, 0.75, 0.5)
	if light == "flat": sun.visible = false
	var cam := Camera3D.new(); cam.fov = fov; cam.near = 0.01; root.add_child(cam); cam.make_current()
	root.msaa_3d = Viewport.MSAA_4X
	var floor_mi := MeshInstance3D.new(); var pl := PlaneMesh.new(); pl.size = Vector2(60, 60); floor_mi.mesh = pl
	var fm := StandardMaterial3D.new(); fm.albedo_color = Color(0.3, 0.3, 0.3); fm.roughness = 0.95; floor_mi.material_override = fm; floor_mi.visible = ground; root.add_child(floor_mi)
	for f in files:
		var n: Node = null
		if String(f).begins_with("res://"):
			var ps = load(f); n = ps.instantiate(); Mats.apply(n)
		else:
			var doc := GLTFDocument.new(); var st := GLTFState.new()
			if doc.append_from_file(f, st) == OK: n = doc.generate_scene(st)
		if n == null: print("cannot load ", f); continue
		if node != "":
			var want := node.split("+"); var keep := Node3D.new()
			for w in want:
				var q: Node = n.find_child(w, true, false)
				if q != null:
					var c: Node = q.duplicate(); keep.add_child(c)
			n = keep
		root.add_child(n)
		if String(f).contains("/cars/"): _car(n, String(f).get_file().get_basename())
		var bx: Array = []; _bounds(n, Transform3D.IDENTITY, bx)
		if bx.is_empty(): continue
		var b: AABB = bx[0]
		var name := String(f).get_file().get_basename()
		print("%s tris %d box %s .. %s" % [name, _count(n), b.position.snapped(Vector3.ONE * 0.001), b.end.snapped(Vector3.ONE * 0.001)])
		floor_mi.position.y = b.position.y
		if not cams.is_empty():
			await _tour(cam, sun, env, floor_mi); n.queue_free(); await process_frame; continue
		for v in views:
			var e: Array = VIEWS[v]; var c := b.get_center(); var dist := b.size.length() * 0.5 / tan(deg_to_rad(fov) * 0.5) * 0.92
			var yaw: float = e[0]; var pitch: float = e[1]
			if at.size() >= 6: c = Vector3(at[0], at[1], at[2]); dist = at[3]; yaw = at[4]; pitch = at[5]
			cam.position = c + Vector3(sin(yaw) * cos(pitch), sin(pitch), cos(yaw) * cos(pitch)) * dist
			cam.look_at(c)
			if at.size() < 6:          # as close as the whole of it allows
				var fx := tan(deg_to_rad(fov) * 0.5) * root.size.x / root.size.y; var fy := tan(deg_to_rad(fov) * 0.5); var need := 0.0
				for k in 8:
					var q := cam.global_transform.basis.inverse() * (b.get_endpoint(k) - c)
					need = maxf(need, maxf(absf(q.x) / fx, absf(q.y) / fy) * 1.06 + q.z)
				dist = need; cam.position = c + Vector3(sin(yaw) * cos(pitch), sin(pitch), cos(yaw) * cos(pitch)) * dist
			cam.far = dist * 4.0 + 20.0
			for i in 4: await process_frame
			await RenderingServer.frame_post_draw
			root.get_texture().get_image().save_png("%s/%s_%s.png" % [out, name, v])
		n.queue_free(); await process_frame
	quit()

## a car's loose parts put away (a bare hub sits at the origin of the file), and its doors opened if asked for
func _car(n: Node, id: String) -> void:
	var hub := n.find_child("hub", true, false)
	if hub != null: hub.visible = false
	var ps: Dictionary = JSON.parse_string(FileAccess.get_file_as_string("res://assets/models/cars/index.json")).get("parts", {}).get(id, {})
	for k in ps:
		if not (ps[k] is Dictionary and ps[k].has("at")) or not ajar: continue
		var h: Dictionary = ps[k]; var at_ := Vector3(h.at[0], h.at[1], h.at[2]); var t := Transform3D(Basis(Vector3(h.axis[0], h.axis[1], h.axis[2]), deg_to_rad(h.open)), at_) * Transform3D(Basis(), -at_)
		for q in ps:
			if q == k or (ps[q] is Dictionary and ps[q].get("on", "") == k):
				var m := n.find_child(q, true, false)
				if m is Node3D: m.transform = t * m.transform

func _tour(cam: Camera3D, sun: DirectionalLight3D, env: Environment, floor_mi: MeshInstance3D) -> void:
	sun.directional_shadow_max_distance = 90.0; env.background_mode = Environment.BG_SKY; cam.far = 400.0; cam.near = 0.05
	env.ambient_light_sky_contribution = 1.0; env.ssil_enabled = true
	var first := cams[0].split(":")[1].split_floats(",") as PackedFloat64Array
	if clutter:
		var lib: Node = load("res://assets/world/props.glb").instantiate(); Mats.apply(lib); var data: Dictionary = JSON.parse_string(FileAccess.get_file_as_string("res://assets/world/props.json"))
		for e in data.entries:
			var m: Array = e.m; var o := Vector3(m[12], m[13], m[14])
			if Vector2(o.x - first[0], o.z - first[2]).length() > 45.0: continue
			for sub in data.templates[e.t]:
				var src = lib.get_node("__lib").get_node_or_null(String(sub.mesh))
				if src == null: continue
				var mi := MeshInstance3D.new(); mi.mesh = src.mesh; mi.transform = Transform3D(Basis(Vector3(m[0], m[1], m[2]), Vector3(m[4], m[5], m[6]), Vector3(m[8], m[9], m[10])), o) * src.transform; root.add_child(mi)
				if bool(sub.tint) and e.get("c") != null:
					for s in mi.mesh.get_surface_count():
						var mt: Material = mi.mesh.surface_get_material(s).duplicate()
						if mt is ShaderMaterial: mt.set_shader_parameter("paint", Color(e.c[0], e.c[1], e.c[2]))
						elif mt is BaseMaterial3D: mt.albedo_color *= Color(e.c[0], e.c[1], e.c[2])
						mi.set_surface_override_material(s, mt)
	for c in cams:
		var q: PackedStringArray = c.split(":"); var v := q[1].split_floats(",")
		cam.position = Vector3(v[0], v[1], v[2]); cam.look_at(Vector3(v[3], v[4], v[5])); floor_mi.position = Vector3(v[0], (v[6] if v.size() > 6 else 3.06), v[2])
		for i in 5: await process_frame
		await RenderingServer.frame_post_draw
		root.get_texture().get_image().save_png("%s/%s.png" % [out, q[0]])
