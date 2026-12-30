extends SceneTree
## The torch in the street, across a room and nose to a wall.  -- --out=<dir>
var out := "user://"
func _initialize() -> void:
	for a in OS.get_cmdline_user_args(): if a.begins_with("--out="): out = a.substr(6)
	_run()
func idle(n: int) -> void:
	root.disable_3d = true          # (nothing drawn while it waits)
	for i in n: await process_frame
	root.disable_3d = false
func snap(n: String) -> Image:
	for i in 6: await process_frame
	await RenderingServer.frame_post_draw
	var im := root.get_texture().get_image(); im.save_png(out + "/" + n + ".png"); return im
func edge(im: Image) -> float:
	# the sharpest upright step in the lower middle, averaged over a band
	var best := 0.0; var at := 0; var h := im.get_height(); var w := im.get_width(); var prev := -1.0
	for x in w:
		var s := 0.0
		for y in range(int(h * 0.56), int(h * 0.66), 2): s += im.get_pixel(x, y).get_luminance()
		if prev >= 0.0 and absf(s - prev) > best: best = absf(s - prev); at = x
		prev = s
	print("      step %.2f at x=%d" % [best, at]); return best
func _run() -> void:
	var game = load("res://main.tscn").instantiate(); root.add_child(game)
	for i in 4000:
		root.disable_3d = true
		await process_frame
		if game.state == "menu": break
	game.new_game("police"); for i in 3: await process_frame
	root.disable_3d = false
	var W = root.get_node("WorldData"); var p = game.player; game.zombies.clear()
	game.game_min = 23.0 * 60.0; p.pos = Vector3(-6, W.ground_y(-6, -40), -40); p.yaw = PI; p.pitch = 0.0; game.hud.visible = false
	await idle(60)
	var fl: SpotLight3D = game.flashlight; var cam: Camera3D = root.get_camera_3d()
	print("torch parent ", fl.get_parent().name, " local ", fl.position, " rot ", fl.rotation_degrees, " near ", cam.near, " angle ", fl.spot_angle, " range ", fl.spot_range)
	game.modules.sys_story._card.t = 0.0
	var home = game.modules.sys_home
	for l in home.lights.lamps: l.on = false
	home.lights.changed(); game.modules.sys_story._card.t = 0.0; p.flashlight_on = true
	for s in p.inv.stacks: if s.id == "pistol": p.equipped = int(s.uid)
	# indoors, across a room, and nose to a wall
	var f = null
	for q in home.fixtures: if q.kind == "sofa" and q.b > 0 and W.resolve_cylinder(q.pos + q.basis.z.normalized() * 2.9 + Vector3(0, 0.1, 0), 0.32, 1.6).distance_to(q.pos + q.basis.z.normalized() * 2.9 + Vector3(0, 0.1, 0)) < 0.05: f = q; break
	var at: Vector3 = f.pos + f.basis.z.normalized() * 2.9; p.pos = Vector3(at.x, W.ground_y(at.x, at.z, f.pos.y + 0.4), at.z)
	var d: Vector3 = f.pos - at; p.yaw = atan2(-d.x, -d.z); p.pitch = -0.08
	if (cam.global_basis.z).dot(d) > 0.0: pass
	await idle(40)
	await snap("t_room")
	p.yaw += 0.9; await idle(30)
	await snap("t_room2")
	for i in 60:
		var g := Vector3(-sin(p.yaw), 0, -cos(p.yaw)); p.pos = W.resolve_cylinder(p.pos + g * 0.06, 0.32, 1.7)
	await idle(30)
	var T = game.torch
	for a in [-0.2, 0.0, 0.2]:
		var dir: Vector3 = (-T.global_basis.z).rotated(Vector3.UP, a); var h: Dictionary = W.raycast(T.global_position, dir, 24.0)
		print("torch ray %.1f: %.2f %s ground %.2f" % [a, h.t, "" if h.obj == null else str(h.obj.tag if "tag" in h.obj else h.obj), W.ray_ground(T.global_position, dir, 24.0)])
	print("torch d %.2f near %.3f beam %.2f bounce %.2f" % [T._d, T._near, T.beam.light_energy, T.bounce.light_energy])
	await snap("t_wall");
	quit()
