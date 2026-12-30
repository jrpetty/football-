extends "res://scripts/test_film_life.gd"
## what one outdoor frame costs with this or that turned down (software drawing): --views=cost
func _cost() -> void:
	var R = rig(); R.prepare(); game.zombies.clear(); var at := open(0); hour(18.6); R.stand(at); R.face(at + Vector3(0, 1.4, -8)); await R.frames(20)
	var S2 = R.S; var vp := root
	root.disable_3d = false; RenderingServer.render_loop_enabled = true
	for c in [["lod 1", {}, 1.0], ["lod 3", {}, 3.0], ["lod 6", {}, 6.0], ["lod 3 sh 2", {"shadow_quality": 2.0}, 3.0], ["lod 3 sh 2 fsr .85", {"shadow_quality": 2.0, "render_scale": 0.85, "upscaler": "fsr"}, 3.0]]:
		S2.apply_preset("high"); S2.values["ssao"] = false
		for k in c[1]: S2.values[k] = c[1][k]
		S2.apply_all(); vp.mesh_lod_threshold = c[2]
		for i in 2: await process_frame; await RenderingServer.frame_post_draw
		var t := Time.get_ticks_msec()
		for i in 2: await process_frame; await RenderingServer.frame_post_draw
		print("COST ", c[0], " ", (Time.get_ticks_msec() - t) / 2, " ms  prims ", RenderingServer.get_rendering_info(RenderingServer.RENDERING_INFO_TOTAL_PRIMITIVES_IN_FRAME), " calls ", RenderingServer.get_rendering_info(RenderingServer.RENDERING_INFO_TOTAL_DRAW_CALLS_IN_FRAME))
		vp.get_texture().get_image().save_png("%s/cost_%s.png" % [out, String(c[0]).replace(" ", "_")])
