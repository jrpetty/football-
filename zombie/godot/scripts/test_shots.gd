extends SceneTree
## Development: pictures of the running game from set places. Not exported.
##   <godot> --path zombie/godot -s res://scripts/test_shots.gd -- --out=/dir [--views=a,b] [--frames=5] [--hud] [--set=gi:true,ssao:false]
const VIEWS := {
	# name: [x, z, yaw, pitch, hour, weather, extra]
	"spawn": [-168.0, -196.0, 2.356, -0.05, 8.5, "clear", ""],
	"street": [-6.0, -70.0, PI, -0.03, 11.5, "clear", "gun"],
	"main": [-100.0, 3.0, -PI / 2, 0.0, 16.5, "cloudy", ""],
	"lake": [-178.0, 162.0, 2.21, -0.08, 18.6, "clear", ""],
	"rain": [-30.0, 4.0, -PI / 2, 0.0, 14.0, "rain", ""],
	"dusk": [-62.0, -40.0, 1.9, 0.04, 19.4, "cloudy", ""],
	"night": [-6.0, -40.0, PI, 0.0, 23.0, "clear", "light"],
	"moon": [-6.0, -40.0, PI, 0.0, 23.0, "clear", ""],
	"forest": [-250.0, -60.0, 0.6, 0.02, 9.5, "clear", ""],
	"valley": [120.0, 190.0, 0.5, -0.02, 17.2, "clear", ""],
	"inside": [0.0, 0.0, 0.0, -0.1, 12.0, "clear", "inside"],
	"inside_night": [0.0, 0.0, 0.0, -0.1, 22.5, "clear", "inside light"],
	"face": [-6.0, -70.0, PI, -0.02, 11.0, "clear", "zombie"],
	"horde": [-6.0, -30.0, PI, -0.02, 17.6, "clear", "horde"],
	"fist": [-6.0, -70.0, PI, -0.03, 11.5, "clear", "fist"],
	"bat": [-6.0, -70.0, PI, -0.03, 11.5, "clear", "bat"],
	"rifle": [-6.0, -70.0, PI, -0.03, 16.0, "clear", "rifle"],
	"fog": [-6.0, -70.0, PI, -0.03, 7.4, "fog", ""],
	"snow": [-6.0, -70.0, PI, -0.03, 11.0, "snow", "winter"],
}
var out := "/tmp"
var game

func _initialize() -> void:
	var want: Array = VIEWS.keys(); var frames := 5; var hud := false
	Settings_persist()
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--out="): out = a.substr(6)
		elif a.begins_with("--views="): want = Array(a.substr(8).split(","))
		elif a.begins_with("--frames="): frames = int(a.substr(9))
		elif a == "--hud": hud = true
		elif a.begins_with("--set="):
			for kv in a.substr(6).split(","):
				var p := kv.split(":"); var v = str_to_var(p[1]); root.get_node("Settings").values[p[0]] = v if v != null else p[1]
	DirAccess.make_dir_recursive_absolute(out)
	run.call_deferred(want, frames, hud)

func Settings_persist() -> void:
	var s = root.get_node_or_null("Settings")
	if s != null: s.persist = false

func run(want: Array, frames: int, hud: bool) -> void:
	game = load("res://main.tscn").instantiate()
	root.add_child(game)
	root.disable_3d = true
	while not game.booted: await process_frame
	game.new_game("police")
	var p = game.player
	p.inv.add("rifle", 1); p.inv.add("bat", 1); p.inv.add("ammo_9mm", 30)
	var home: Array = game.zombies.list.duplicate()
	for n in want:
		var v: Array = VIEWS[n]; var ex := String(v[6])
		var t0 := Time.get_ticks_msec()
		root.disable_3d = true
		game.game_min = (1440.0 * 8 if ex.contains("winter") else 0.0) + float(v[4]) * 60.0
		game.autosave_at = INF
		var at := Vector3(v[0], 0, v[1]); var yaw: float = v[2]
		if ex.contains("inside"):
			var b: Dictionary = {}
			for id in game.world.buildings:
				var d: Dictionary = game.world.buildings[id].data
				if String(d.kind).contains("house") and absf(float(d.x) + 60) < 60: b = d; break
			if b.is_empty(): b = game.world.buildings.values()[3].data
			at = Vector3(float(b.x) + float(b.w) * 0.2, 0, float(b.z) + float(b.d) * 0.2); yaw = 0.7
		at.y = root.get_node("WorldData").ground_y(at.x, at.z)
		p.pos = at; p.yaw = yaw; p.pitch = v[3]; p.vel = Vector3.ZERO
		if game.modules.has("weather"): game.modules.weather.set_kind(String(v[5]), true)
		p.flashlight_on = ex.contains("light")
		p.equipped = null
		for w in [["gun", "pistol"], ["bat", "bat"], ["rifle", "rifle"]]:
			if ex.contains(w[0]): p.equipped = int(p.inv.find(w[1]).uid)
		var fwd := Vector3(-sin(yaw), 0, -cos(yaw)); var side := Vector3(fwd.z, 0, -fwd.x)
		var made: Array = []
		if ex.contains("zombie"):
			for i in 4:
				var q := at + fwd * (1.9 + (i % 2) * 0.7) + side * (i - 1.5) * 0.85
				var z = game.zombies.spawn(q.x, q.z, [0, 1, 0, 2][i], 0, {"seed": 11.0 + i * 7, "decay": [0.05, 0.3, 0.7, 0.4][i]}); if z: z.yaw = yaw; made.append(z)
		if ex.contains("horde"):
			for i in 40:
				var q := at + fwd * (7.0 + (i / 8) * 1.7) + side * ((i % 8) - 3.5) * 1.3
				var z = game.zombies.spawn(q.x, q.z, 0); if z: made.append(z)
		Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
		for i in 25:
			await process_frame          # the sim settles with the 3D view off
			p.pos.x = at.x; p.pos.z = at.z; for k in p.stats.parts: p.stats.parts[k].hp = 100.0
		game.hud.root.visible = hud
		root.disable_3d = false
		for i in frames: await process_frame
		await RenderingServer.frame_post_draw
		root.get_texture().get_image().save_png("%s/%s.png" % [out, n])
		print("shot %s %d ms, last frame %d ms" % [n, Time.get_ticks_msec() - t0, int(Performance.get_monitor(Performance.TIME_PROCESS) * 1000.0)])
		for z in made: game.zombies.remove(z)
	quit()
