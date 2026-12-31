extends SceneTree
## The first-person arms on their own, without the world: quick pictures of every hold and every job.
##   -s res://scripts/test_arms.gd -- --out=DIR --views=bare,axe,pistol,pistol_aim,rifle,job:Washing…@1.2,… [--torso=hoodie] [--gloves=gloves] [--blood=0.6] [--sheet=NAME]
class Stub extends RefCounted:
	var vm; var player; var state := "play"; var action = null; var zombies = null
class Body extends RefCounted:
	var worn := {"torso": null, "hands": null}; var speed := 0.0; var bloody := 0.0; var moving := false; var stats = null; var pos := Vector3.ZERO
class Stat extends RefCounted:
	var wetness := 0.0; var body_temp := 37.0; var parts := {"armL": {"wounds": []}, "armR": {"wounds": []}}

var out := ""; var views: Array = ["bare"]; var g; var arms; var vm; var sheet := "arms"; var cols := 3
func _initialize() -> void:
	g = Stub.new(); g.player = Body.new(); g.player.stats = Stat.new(); g.player.worn.torso = {"id": "hoodie"}
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--out="): out = a.substr(6)
		if a.begins_with("--views="): views = Array(a.substr(8).split(","))
		if a.begins_with("--torso="): g.player.worn.torso = null if a.substr(8) == "" else {"id": a.substr(8)}
		if a.begins_with("--gloves="): g.player.worn.hands = {"id": a.substr(9)}
		# --wounds=armL.hand.bite,armR.forearm.laceration.stitched,armL.forearm.scratch.bandaged.0.6
		if a.begins_with("--wounds="):
			for q in a.substr(9).split(","):
				var e := String(q).split("."); var fl := Array(e)
				g.player.stats.parts[e[0]].wounds.append({"type": e[2], "spot": e[1], "bandaged": fl.has("bandaged") or fl.has("rag"), "stitched": fl.has("stitched"), "splinted": false, "with": "rag" if fl.has("rag") else "bandage", "soak": float(fl[-1]) / 10.0 if String(fl[-1]).is_valid_int() else 0.0, "bandageAge": 2.0})
		if a.begins_with("--blood="): g.player.bloody = float(a.substr(8))
		if a.begins_with("--sheet="): sheet = a.substr(8)
		if a.begins_with("--cols="): cols = int(a.substr(7))
	_run.call_deferred()

func _run() -> void:
	var w := Node3D.new(); root.add_child(w)
	var env := WorldEnvironment.new(); var e := Environment.new(); e.background_mode = Environment.BG_SKY; var sky := Sky.new(); var psm := ProceduralSkyMaterial.new()
	psm.sky_top_color = Color(0.42, 0.52, 0.62); psm.sky_horizon_color = Color(0.70, 0.72, 0.72); psm.ground_bottom_color = Color(0.16, 0.15, 0.12); psm.ground_horizon_color = Color(0.42, 0.42, 0.38); sky.sky_material = psm; e.sky = sky; e.ambient_light_source = Environment.AMBIENT_SOURCE_SKY; e.tonemap_mode = Environment.TONE_MAPPER_AGX; e.background_energy_multiplier = 0.55
	env.environment = e; w.add_child(env)
	var sun := DirectionalLight3D.new(); sun.rotation = Vector3(-0.8, 0.7, 0); sun.light_energy = 1.7; sun.light_color = Color(1.0, 0.94, 0.84); w.add_child(sun)
	var cam := Camera3D.new(); cam.fov = 75.0; cam.near = 0.03; cam.position = Vector3(0, 1.7, 0); w.add_child(cam); cam.current = true
	vm = load("res://scripts/viewmodel.gd").new(); cam.add_child(vm); g.vm = vm
	arms = load("res://scripts/arms.gd").new(); arms.game = g; w.add_child(arms)
	var pics: Array = []
	for v in views:
		var s := String(v); g.action = null; vm.want_ads = false; vm.swing_t = 0.0; vm.swing_dur = 0.0; vm.reload_t = 0.0; arms._alert = 0.0; arms._guard = 0.0; arms._touch = {}; g.player.speed = 0.0; vm.set_item("")
		var hold := 40; var part := s.split("_")
		if s.begins_with("job:"):
			var q := s.substr(4).split("@"); g.action = {"label": q[0], "t": float(q[1]) if q.size() > 1 else 1.0, "dur": 4.0}
		elif s.begins_with("touch:"): pass
		elif s == "guard": arms._alert = 99.0
		elif s == "cough": pass
		elif s == "punch": arms._alert = 99.0; vm.swing(0.5)
		elif s == "shove": vm.swing(0.35, "shove")
		elif s != "bare": vm.set_item(part[0]); vm.want_ads = "aim" in s
		for i in hold:
			if s == "cough" and i == 14: arms.cover_mouth()
			if s.begins_with("touch:") and i == 20: arms.touch(cam.global_transform * Vector3(-0.05, -0.05, -0.9), s.substr(6), 0.8)
			if s == "punch" or s == "shove" or "swing" in s:
				if i == 20: vm.swing(0.6 if s != "shove" else 0.35, "shove" if s == "shove" else vm.next_move())
			if "reload" in s and i == 10: vm.reload(2.0)
			vm.update(1.0 / 60.0, Vector2.ZERO, 0.0, true); arms._process(1.0 / 60.0)
			if s.begins_with("touch:") and i == 20 + 23: break
			if (s == "punch" or "swing" in s) and i == 20 + 14: break
			if s == "shove" and i == 20 + 7: break
		if "reload" in s:
			var u := float(part[-1]) / 100.0; vm.reload_t = 2.0 * (1.0 - u)
			for i in 30: vm.reload_t = 2.0 * (1.0 - u) + 1.0 / 60.0; vm.update(1.0 / 60.0, Vector2.ZERO, 0.0, true); arms._process(1.0 / 60.0)
		arms.set_process(false)
		for i in 3: await process_frame
		await RenderingServer.frame_post_draw
		pics.append(root.get_texture().get_image()); arms.set_process(false)
	var W0: int = pics[0].get_width(); var H0: int = pics[0].get_height(); var n := pics.size(); var c := mini(cols, n)
	var im := Image.create(W0 * c, H0 * ceili(float(n) / c), false, Image.FORMAT_RGB8)
	for i in n: pics[i].convert(Image.FORMAT_RGB8); im.blit_rect(pics[i], Rect2i(0, 0, W0, H0), Vector2i((i % c) * W0, (i / c) * H0))
	DirAccess.make_dir_recursive_absolute(out); im.save_jpg("%s/%s.jpg" % [out, sheet], 0.9); print("SAVED ", n); quit()
