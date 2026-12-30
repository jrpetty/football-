extends "res://scripts/veh_shots.gd"
## The film's takes behind the wheel. See test_film_rig.gd.
const Rig := preload("res://scripts/test_film_rig.gd")
func _run() -> void:
	await process_frame
	W = root.get_node("WorldData"); game = load("res://main.tscn").instantiate(); root.add_child(game)
	while not game.booted: await process_frame
	game.new_game("mechanic"); await process_frame; V = game.modules.sys_vehicles; var out := "/tmp"; var views := ["road", "ram"]
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--out="): out = a.substr(6)
		if a.begins_with("--views="): views = a.substr(8).split(",")
	var R = Rig.new(self, game, out); R.prepare(); game.zombies.clear()
	if "road" in views:
		var c = swap("pickup"); hour(17.8); put(c, -232, -2.1, PI / 2, 13); V.drive_override = {"thr": 0.8}; V.view = "chase"; await R.frames(20); await R.roll("road"); await R.sec(2.6); print("   at ", c.pos, " ", c.vel.length()); R.cut()
	if "seat" in views:
		var c = swap("sedan"); hour(17.9); put(c, -230, 0.8, PI / 2, 12); V.drive_override = {"thr": 0.6}; V.view = "seat"; await R.frames(20); await R.roll("seat"); await R.sec(3.0); R.cut()
	if "ram" in views:
		var c = swap("sedan"); hour(21.6); put(c, -101, 0.5, PI / 2, 13); V.drive_override = {"thr": 0.7}; V.view = "chase"
		for i in 11: R.dead_at(Vector3(-78.0 + i * 2.6, 3.5, 0.5 + (i % 4 - 1.5) * 1.5))
		await R.roll("ram"); await R.sec(3.4); print("   at ", c.pos, " ", c.vel.length()); R.cut()
	quit()
