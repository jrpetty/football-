extends SceneTree
## Every model in the game has its materials: none is missing, none is left plain white.
##   godot --headless --path zombie/godot -s res://scripts/test_models.gd
func _initialize() -> void: _go.call_deferred()
func _go() -> void:
	var M = load("res://scripts/mats.gd"); var bad := 0; var n := 0
	for sub in ["items", "held", "cars", "props", "pieces", "town"]:
		for f in DirAccess.get_files_at("res://assets/models/" + sub):
			if not f.ends_with(".glb"): continue
			var ps = load("res://assets/models/%s/%s" % [sub, f])
			if ps == null: print("BAD no scene ", sub, "/", f); bad += 1; continue
			var r: Node = ps.instantiate(); M.apply(r); n += 1; var q: Array = [r]; var seen := {}
			while not q.is_empty():
				var x = q.pop_back()
				if x is MeshInstance3D and x.mesh != null:
					for i in x.mesh.get_surface_count():
						var m = x.get_surface_override_material(i); if m == null: m = x.mesh.surface_get_material(i)
						if m == null: seen["(none)"] = 1
						elif m is BaseMaterial3D and m.albedo_texture == null and m.albedo_color.r > 0.97 and m.albedo_color.g > 0.97 and m.albedo_color.b > 0.97 and not m.vertex_color_use_as_albedo: seen[m.resource_name] = 1
				q.append_array(x.get_children())
			if not seen.is_empty(): bad += 1; print("BAD ", sub, "/", f, " ", seen.keys())
			r.free()
	print("MODELS ", n, " white ", bad); quit(1 if bad > 0 else 0)
