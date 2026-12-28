extends "res://scripts/test_town.gd"
## Development: pictures of a settlement at work.
##   <godot> --path zombie/godot -s res://scripts/test_town_shots.gd -- --out=/dir [--views=day,work,chat,people,town,build,jobs,stores,talk,night,raid]

var out := "/tmp"

func _initialize() -> void:
	_shots()

func _shots() -> void:
	out = arg("out", "/tmp")
	DirAccess.make_dir_recursive_absolute(out)
	var views := arg("views", "day,yard,chat,people,town,build,jobs,stores,talk,night,raid").split(",")
	await boot()
	make_town(FULL, int(arg("folk", "10")))
	for r in people.residents(): r.p.joined_day = 1; r.happy = 72.0
	day_len(60.0)
	for v in views:
		await call("v_" + v)
	quit()

## let the town live for a while without drawing it
func live(secs: float) -> void:
	# nothing is drawn while time passes: many times faster without a graphics card. Needs --fixed-fps 60, and drawn
	# frames again before a picture (snap, above)
	RenderingServer.render_loop_enabled = false
	await run(secs)
	RenderingServer.render_loop_enabled = true

func look_from(at: Vector3, to: Vector3) -> void:
	stand(at)
	var e := Vector3(at.x, W.ground_y(at.x, at.z) + 1.62, at.z)
	p.yaw = atan2(-(to.x - e.x), -(to.z - e.z)); p.pitch = atan2(to.y - e.y, Vector2(to.x - e.x, to.z - e.z).length())

func snap(name: String, n := 6, hud := true) -> void:
	game.hud.root.visible = hud
	await frames(n)
	await RenderingServer.frame_post_draw
	root.get_texture().get_image().save_png("%s/%s.png" % [out, name])
	print("shot ", name)

func v_day() -> void:
	at_hour(9.3); await live(25.0)
	await above("day_above", 26.0, 15.0)
	look_from(hub_at + Vector3(3, 0, 13), hub_at + Vector3(-1, 1.5, -1)); await live(1.5); await snap("day")

## the whole town from the air
func above(name: String, back: float, up: float) -> void:
	stand(hub_at + Vector3(0, 0, 12))
	var c := Camera3D.new(); root.add_child(c); c.fov = 60.0; c.far = 2000.0
	c.look_at_from_position(hub_at + Vector3(back * 0.5, up, back), hub_at + Vector3(0, 0, 2.0))
	await live(1.0)
	game.hud.root.visible = false; c.current = true
	await frames(5); c.current = true
	await RenderingServer.frame_post_draw
	root.get_texture().get_image().save_png("%s/%s.png" % [out, name]); print("shot ", name)
	c.queue_free(); game.cam.current = true

func at_work(job: String, d := 4.0) -> void:
	for r in people.residents():
		if r.job == job and people.present(r):
			var best := Vector3.INF; var bv := -INF
			for k in 12:
				var a := k * TAU / 12.0
				var q: Vector3 = r.pos + Vector3(sin(a), 0, cos(a)) * d; q.y = W.ground_y(q.x, q.z)
				if W.nav_at(q.x, q.z) != 0 or W.blocked(q + Vector3(0, 1.6, 0), r.pos + Vector3(0, 1.3, 0)): continue
				var v := -absf(angle_difference(a, r.yaw + 0.7))
				if v > bv: bv = v; best = q
			if best != Vector3.INF: look_from(best, r.pos + Vector3(0, 1.1, 0)); return
	print("nobody seen at ", job)

func v_yard() -> void:
	at_hour(10.0); await live(20.0)
	for j in ["lumberjack", "cook", "mechanic", "guard", "farmer", "medic", "idle"]:
		at_work(j); await live(0.3); at_work(j); await snap("job_" + j, 4)

func v_chat() -> void:
	at_hour(19.6); await live(30.0)
	for i in 240:
		await live(0.5)
		for r in people.residents():
			if not people.present(r) or r.clip != &"talk" or r.say_t < 1.5: continue
			var o = null
			for q in r.mates:
				if o == null and people.present(q) and q.pos.distance_to(r.pos) < 2.2 and absf(q.pos.y - r.pos.y) < 0.3: o = q
			if o == null: continue
			var mid: Vector3 = (r.pos + o.pos) * 0.5; var ax: Vector3 = (o.pos - r.pos).normalized()
			for sgn in [1.0, -1.0]:
				var q2: Vector3 = mid + Vector3(ax.z, 0, -ax.x) * 2.9 * sgn
				if W.nav_at(q2.x, q2.z) != 0 or W.blocked(q2 + Vector3(0, 1.6, 0), mid + Vector3(0, 1.4, 0)): continue
				look_from(q2, mid + Vector3(0, 1.45, 0)); await snap("chat", 8)
				return

func v_people() -> void: await _window("people")
func v_town() -> void:
	town.level = 2; town.given = {"plank": 80, "nails": 45}
	town.log_lines = [[2, 9.0, "Newcomers: Noor Santoro (nurse) and Bo Greer (farmhand) heard the bell from the ridge and are moving in.", "good"], [1, 21.4, "The bell is ringing: the dead are in town.", "bad"], [1, 18.0, "Your town is now a Settlement: a travelling medic traded you dressings, antibiotics and rounds.", "good"]]
	await _window("town")
	town.level = 7

## somebody at the timber, somebody bringing it home
func v_timber() -> void:
	at_hour(9.0)
	for want in [["Felling timber", "felling", 3.6], ["Hauling logs", "logs", 3.2], ["Carrying", "crate", 3.2]]:
		for i in 200:
			await live(0.5)
			var hit := false
			for r in people.residents():
				if people.present(r) and r.doing.begins_with(want[0]) and r.stage == "" and (want[0] != "Felling timber" or r.arrived):
					var side: Vector3 = Vector3(cos(r.yaw), 0, -sin(r.yaw)) * 2.4 + Vector3(sin(r.yaw), 0, cos(r.yaw)) * 1.6
					var q: Vector3 = r.pos + side
					if W.blocked(q + Vector3(0, 1.6, 0), r.pos + Vector3(0, 1.2, 0)) or W.nav_at(q.x, q.z) != 0: continue
					look_from(q, r.pos + Vector3(0, 1.0, 0) + Vector3(sin(r.yaw), 0, cos(r.yaw)) * 0.4)
					await snap("job_" + want[1], 3); hit = true; break
			if hit: break

func v_ghost() -> void:
	give("shelter_house")
	town.placer.select("shelter_house"); Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
	var best := Vector3.ZERO
	for i in 80:
		var c := hub_at + Vector3(cos(i * 0.9), 0, sin(i * 0.9)) * (16.0 + i * 0.4)
		if town.build.check(town.build.target_for("shelter_house", c, 0)) == "": best = c; break
	var away := (best - hub_at).normalized()
	look_from(best + away.rotated(Vector3.UP, 0.5) * 7.5, best); await live(1.0)
	await snap("ghost"); town.placer.stop()
func v_build() -> void:
	town.ui.building = "mess_hall"; await _window("build")
func v_jobs() -> void: await _window("jobs")
func v_stores() -> void: await _window("stores")

func _window(id: String) -> void:
	if fmod(game.game_min, 1440.0) > 900.0: at_hour(10.0); await live(5.0)
	town.ui.page = "overview" if id == "town" else id
	town.ui.open(id); await frames(4); await snap("ui_" + id, 6)
	town.ui.close()

func v_talk() -> void:
	for r in people.list:
		if not r.recruited:
			look_from(r.pos + Vector3(1.2, 0, 1.2), r.pos + Vector3(0, 1.3, 0)); await live(0.5)
			town.ui.talk(r); await snap("talk", 6); town.ui.close(); return

func v_night() -> void:
	at_hour(20.6); await live(40.0); await above("night_above", 22.0, 12.0)
	look_from(hub_at + Vector3(2.4, 0, 10.5), hub_at + Vector3(-1.4, 1.5, 0)); await live(1.0); await snap("night")
	at_work("guard", 6.0); await snap("night_guard")

func v_raid() -> void:
	at_hour(18.6); await live(6.0)
	var post = build.of("guard_post")[0]
	var dir := Vector3(float(post.cx) - hub_at.x, 0, float(post.cz) - hub_at.z).normalized()
	game.zombies.spawn_horde(hub_at.x + dir.x * 34.0, hub_at.z + dir.z * 34.0, 14, hub_at, true)
	look_from(hub_at + dir * 9.0 + dir.cross(Vector3.UP) * 3.0, hub_at + dir * 24.0 + Vector3(0, 1.2, 0))
	for i in 3:
		await live(3.0); await snap("raid%d" % i)

## the bursts that go with a fight, close up
func v_fx() -> void:
	at_hour(12.0)
	look_from(hub_at + Vector3(2.4, 0, 10.5), hub_at + Vector3(0, 1.4, 4.0)); await live(1.0)
	var f: Vector3 = -game.cam.global_basis.z; var s: Vector3 = game.cam.global_basis.x
	var at: Vector3 = game.cam.global_position + f * 2.2
	game.fx.sparks(at - s * 0.8, Vector3.UP); game.fx.dust(at); game.fx.blood(at + s * 0.8, Vector3.UP)
	await snap("fx", 6)
