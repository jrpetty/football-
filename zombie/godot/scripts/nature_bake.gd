extends SceneTree
## Development: takes the pictures of far trees (assets/nature/far_*.png layers) of the near models with their own
## shader. Forward+.   -s res://scripts/nature_bake.gd -- --out=/dir     then  python nature/pack_far.py /dir
const YAWS := 16
const W := 128
const H := 256
const SS := 4

func _initialize() -> void:
	run.call_deferred()

func run() -> void:
	var out := "/tmp"
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--out="): out = a.substr(6)
	DirAccess.make_dir_recursive_absolute(out)
	var Nature = load("res://scripts/nature.gd"); var lib: Dictionary = Nature.meshes()
	var vp := SubViewport.new(); vp.size = Vector2i(W * SS, H * SS); vp.own_world_3d = true; vp.transparent_bg = true; vp.render_target_update_mode = SubViewport.UPDATE_DISABLED
	root.add_child(vp)
	var env := WorldEnvironment.new(); env.environment = Environment.new(); env.environment.background_mode = Environment.BG_COLOR; env.environment.background_color = Color(0, 0, 0, 0); env.environment.tonemap_mode = Environment.TONE_MAPPER_LINEAR; vp.add_child(env)
	var cam := Camera3D.new(); cam.projection = Camera3D.PROJECTION_ORTHOGONAL; cam.near = 0.1; cam.far = 200.0; cam.keep_aspect = Camera3D.KEEP_HEIGHT; vp.add_child(cam); cam.current = true
	var spans: Array = []
	for v in Nature.LAYERS:
		var mesh: Mesh = lib["v%d_l0" % v]; var mat: ShaderMaterial = Nature.plant_material(Nature.lib_mat(v), "foliage_bake")
		var mi := MeshInstance3D.new(); mi.mesh = mesh; mi.set_surface_override_material(0, mat); vp.add_child(mi)
		var bb := mesh.get_aabb(); var r := 0.0
		for p in mesh.surface_get_arrays(0)[Mesh.ARRAY_VERTEX]: r = maxf(r, Vector2(p.x, p.z).length())
		var hgt := bb.end.y + 0.35 + 0.3; var wid := maxf(r * 2.0 + 0.2, hgt * 0.25)      # the frame starts 0.35 m under the ground
		spans.append([wid, hgt])
		cam.size = hgt; var sheets: Array = []
		for m in 3: sheets.append(Image.create_empty(W * SS * YAWS, H * SS * 2, false, Image.FORMAT_RGBA8))
		for row in 2:
			var pitch := 0.0 if row == 0 else 0.5236
			for y in YAWS:
				var a := float(y) / YAWS * TAU; var h := Vector3(sin(a), 0, cos(a)); var mid := Vector3(0, hgt * 0.5 - 0.35, 0)
				var dir := h * cos(pitch) + Vector3.UP * sin(pitch)
				cam.position = mid + dir * 80.0; cam.look_at(mid, Vector3.UP)
				# the frame is wider or narrower than the picture: stretch the view instead
				cam.size = hgt
				for m in 3:
					mat.set_shader_parameter("bake_mode", m)
					cam.keep_aspect = Camera3D.KEEP_HEIGHT
					vp.size = Vector2i(int(ceil(H * SS * wid / hgt)), H * SS)
					vp.render_target_update_mode = SubViewport.UPDATE_ONCE
					await process_frame; await RenderingServer.frame_post_draw
					var img := vp.get_texture().get_image(); img.convert(Image.FORMAT_RGBA8); img.resize(W * SS, H * SS, Image.INTERPOLATE_NEAREST)
					sheets[m].blit_rect(img, Rect2i(0, 0, W * SS, H * SS), Vector2i(y * W * SS, row * H * SS))
		for m in 3: sheets[m].save_png("%s/far%d_%d.png" % [out, v, m])
		print("kind %d span %s" % [v, spans[-1]]); mi.queue_free(); await process_frame
	while spans.size() < 16: spans.append([1.0, 1.0])
	var f := FileAccess.open(out + "/far.json", FileAccess.WRITE); f.store_string(JSON.stringify({"span": spans})); f.close()
	quit()
