extends SceneTree
## Development: pictures of everything that can be held, in the player's own hands. Not exported.
##   <godot> --path zombie/godot -s res://scripts/obj_hand.gd -- --out=/dir [--items=pistol,axe] [--poses=rest,aim,swing] [--hour=11.5] [--at=x,z,yaw]
var out := "/tmp"
var items: Array = ["pistol", "rifle", "shotgun", "axe", "hammer", "sledgehammer", "crowbar", "knife", "machete", "pipe", "bat", "bat_nails", "pickaxe", "flashlight"]
var poses: Array = ["rest"]
var hour := 11.5
var at := [-6.0, -70.0, PI]
func _initialize() -> void:
	var s = root.get_node_or_null("Settings")
	if s != null: s.persist = false
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--out="): out = a.substr(6)
		elif a.begins_with("--items="): items = Array(a.substr(8).split(","))
		elif a.begins_with("--poses="): poses = Array(a.substr(8).split(","))
		elif a.begins_with("--hour="): hour = float(a.substr(7))
		elif a.begins_with("--at="): at = Array(a.substr(5).split_floats(","))
	DirAccess.make_dir_recursive_absolute(out)
	run.call_deferred()
func run() -> void:
	var game = load("res://main.tscn").instantiate(); root.add_child(game); root.disable_3d = true
	while not game.booted: await process_frame
	game.new_game("police"); game.zombies.director_enabled = false; game.zombies.clear()
	for n in ["Grass", "Vegetation"]:
		var q = game.world.get_node_or_null(n)
		if q != null: q.visible = false
	var p = game.player
	Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	for it in items:
		if p.inv.find(it) == null: p.inv.add(it, 1)
		var st = p.inv.find(it)
		if st == null: print("no item ", it); continue
		for pose in poses:
			root.disable_3d = true
			game.game_min = hour * 60.0; game.autosave_at = INF
			if game.modules.has("weather"): game.modules.weather.set_kind("clear", true)
			p.pos = Vector3(at[0], 0, at[1]); p.pos.y = root.get_node("WorldData").ground_y(at[0], at[1]); p.yaw = at[2]; p.pitch = -0.03; p.vel = Vector3.ZERO
			p.equipped = int(st.uid)
			for i in 30:
				await process_frame
				p.pos.x = at[0]; p.pos.z = at[1]
			game.hud.root.visible = false
			var vm = game.vm
			if pose == "aim": vm.want_ads = true; vm.ads = 1.0
			root.disable_3d = false
			if pose == "aim": game.set_process(false)          # frames are slow here: it would lower the gun again at once
			for i in 3:
				if pose == "aim": vm.want_ads = true; vm.ads = 1.0; vm.update(0.001, Vector2.ZERO, 0.0, true)
				if pose == "swing": if vm.move == "": vm.swing(0.6, vm.next_move())
				if pose == "swing": vm.swing_t = 0.37
				await process_frame
			await RenderingServer.frame_post_draw
			root.get_texture().get_image().save_png("%s/%s_%s.png" % [out, it, pose]); vm.want_ads = false; vm.ads = 0.0; game.set_process(true)
	quit()
