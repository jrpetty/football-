extends RefCounted
## Films the game: a player made of real key presses, eased looks and found paths, recorded by the engine's own movie writer.
## Used by the test_film_*.gd scripts:
##   <godot> --path . --write-movie DIR/x.png --fixed-fps 30 -s res://scripts/test_film_life.gd -- --out=DIR --views=house
##   without --write-movie and with --peek=12 only every 12th frame is drawn and saved: a quick look at the staging
## Prints  TAKE <name> <first frame> <last frame>  for the cutting.
var tree: SceneTree
var game
var p
var W
var out := "/tmp"
var cam: Camera3D = null          # the film's own camera; null: the player's eyes
var tick := Callable()            # called with dt every frame of a take
var fps := 30.0
var peek := 0
var with_hud := false              # --hud: every take with the game's own display on, its name ending in _h
var live := false
var count := 0
var take := ""
var first := 0
var S
var aim_at = null                 # Vector3, or a Callable giving one; null: look where the path goes
var soft := 0.28                  # seconds the view takes to get there
var path: Array = []
var run := false
var _down := {}
var _vy := 0.0
var _vp := 0.0
var _t := 0.0

func _init(t: SceneTree, g, dir: String) -> void:
	tree = t; game = g; p = g.player; out = dir; W = t.root.get_node("WorldData"); S = t.root.get_node("Settings"); S.persist = false
	for a in OS.get_cmdline_user_args(): 
		if a.begins_with("--peek="): peek = int(a.substr(7))
		if a == "--hud": with_hud = true
	DirAccess.make_dir_recursive_absolute(out)

## time passes undrawn
func frames(n: int) -> void:
	tree.root.disable_3d = true
	for i in n: await tree.process_frame

## the picture settings of the film: "high" but for the soft shading in corners, half the work of a frame for a processor and hardly to be seen outdoors
func prepare() -> void:
	S.apply_preset("high"); S.values["music_vol"] = 0.0; S.values["ssao"] = false; S.values["shadow_quality"] = 2.0; S.values["render_scale"] = 0.85; S.values["upscaler"] = "fsr"; S.apply_all()
	game.zombies.director_enabled = false
	var st = game.modules.get("sys_start"); if st != null: st.set("_gap", 1e9)
	game.modules.sys_events.next_at = 1e12; game.autosave_at = 1e12; RenderingServer.render_loop_enabled = true; tree.root.disable_3d = true
	for n in game.hud.notes.get_children(): n.queue_free()
	hush()

func hush() -> void:
	game.modules.sys_story._card.t = 0.0; game.modules.sys_story._card.modulate.a = 0.0

# ------------------------------------------------------------------ time
func step() -> void:
	var dt := 1.0 / fps; _t += dt; _steer(dt)
	if tick.is_valid(): tick.call(dt)
	if cam != null: cam.current = true
	if live:
		hush(); tree.root.disable_3d = peek > 0 and count % peek != 0
	var shown: bool = live and peek > 0 and count % peek == 0; count += 1
	await tree.process_frame
	if shown:
		await RenderingServer.frame_post_draw
		if take != "": var im := tree.root.get_texture().get_image(); im.save_jpg("%s/%s_%03d.jpg" % [out, take, (count - 1 - first) / peek])

func sec(t: float) -> void: for i in int(t * fps): await step()

func roll(name: String, hud := false, warm := 14) -> void:
	if with_hud: hud = true; name += "_h"
	game.hud.visible = hud; var tags = tree.root.find_child("TagLayer", true, false)
	if tags != null: tags.visible = hud
	RenderingServer.render_loop_enabled = true; tree.root.disable_3d = false; live = true; count = 0
	for i in (warm if peek == 0 else 6): await tree.process_frame
	count = 0; take = name; first = 0; print("ROLL ", name, " ", Engine.get_process_frames())

func cut() -> void:
	print("TAKE ", take, " ", Engine.get_process_frames() - count, " ", Engine.get_process_frames(), "  %.1f s" % (count / fps)); take = ""; live = false; tree.root.disable_3d = true
	for k in _down.keys(): key(k, false)
	path = []; aim_at = null; tick = Callable()
	if cam != null: cam.queue_free(); cam = null; game.cam.current = true

# ------------------------------------------------------------------ hands on the keys
func key(action: String, on: bool) -> void:
	if bool(_down.get(action, false)) == on: return
	_down[action] = on; var code: int = S.binding(action)[0]; var ev: InputEvent
	if code < 0: ev = InputEventMouseButton.new(); ev.button_index = -code; ev.position = tree.root.size / 2
	else: ev = InputEventKey.new(); ev.physical_keycode = code; ev.keycode = code
	ev.pressed = on; Input.parse_input_event(ev); Input.flush_buffered_events()

func tap(action: String, held := 0.1) -> void:
	key(action, true); await sec(held); key(action, false); await step()

# ------------------------------------------------------------------ the view and the feet
static func ease_to(cur: float, to: float, vel: float, time: float, dt: float) -> Array:
	var w := 2.0 / maxf(0.0001, time); var x := w * dt; var e := 1.0 / (1.0 + x + 0.48 * x * x + 0.235 * x * x * x)
	var d := cur - to; var tmp := (vel + w * d) * dt; return [to + (d + tmp) * e, (vel - w * tmp) * e]

func _steer(dt: float) -> void:
	if p == null: return
	var to = aim_at.call() if aim_at is Callable else aim_at
	while path.size() > 0 and Vector2(path[0].x - p.pos.x, path[0].z - p.pos.z).length() < (0.42 if path.size() > 1 else 0.16): path.pop_front()
	if to == null and path.size() > 0:
		var q: Vector3 = path[0]; var far := 0.0
		for i in path.size():
			q = path[i]; far = Vector2(q.x - p.pos.x, q.z - p.pos.z).length()
			if far > 1.6: break
		if far > 0.5: to = Vector3(q.x, p.eye().y - 0.10 * far, q.z)
	if to != null:
		var d: Vector3 = to - p.eye(); var yaw := p.yaw + wrapf(atan2(-d.x, -d.z) - p.yaw, -PI, PI) as float; var pit := atan2(d.y, Vector2(d.x, d.z).length())
		yaw += sin(_t * 1.1) * 0.006 + sin(_t * 2.3) * 0.003; pit += sin(_t * 1.7 + 1.0) * 0.004
		var a := ease_to(p.yaw, yaw, _vy, soft, dt); p.yaw = a[0]; _vy = a[1]
		var b := ease_to(p.pitch, clampf(pit, -1.2, 1.2), _vp, soft, dt); p.pitch = b[0]; _vp = b[1]
	else: _vy = 0.0; _vp = 0.0
	var want := {}
	if path.size() > 0:
		var d := Vector2(path[0].x - p.pos.x, path[0].z - p.pos.z); var rel := wrapf(atan2(-d.x, -d.y) - p.yaw, -PI, PI)      # 0 ahead, + left
		if absf(rel) < 1.18: want["forward"] = true
		if absf(rel) > 1.96: want["back"] = true
		if rel > 0.39 and rel < 2.75: want["left"] = true
		if rel < -0.39 and rel > -2.75: want["right"] = true
		if run and absf(rel) < 0.6: want["sprint"] = true
	for k in ["forward", "back", "left", "right", "sprint"]: key(k, want.has(k))

func go(points: Array, look = null, most := 12.0) -> void:
	path = points.duplicate(); aim_at = look; var t := 0.0
	while path.size() > 0 and t < most: await step(); t += 1.0 / fps
	if path.size() > 0: print("   (stopped short by %.2f m)" % Vector2(path[0].x - p.pos.x, path[0].z - p.pos.z).length())
	path = []

## a way on foot from a to b, doors taken as open: points a hand's breadth clear of everything
func way(a: Vector3, b: Vector3, reach := 0.2) -> Array:
	var c := 0.25; var o := Vector2(minf(a.x, b.x) - 9.0, minf(a.z, b.z) - 9.0); var nx := int((absf(a.x - b.x) + 18.0) / c); var nz := int((absf(a.z - b.z) + 18.0) / c)
	var shut: Array = []
	for d in game.world.doors.values(): if not d.open and d.box != null and Vector2(d.data.cx - a.x, d.data.cz - a.z).length() < 40.0: shut.append(d); W.set_solid(d.box, false, 30)
	var at := func(i: int) -> Vector2: return o + Vector2(i % nx, i / nx) * c
	var s := int((a.x - o.x) / c + 0.5) + int((a.z - o.y) / c + 0.5) * nx; var from := {s: -1}; var ys := {s: a.y}; var q: Array = [s]; var h := 0; var end := -1
	while h < q.size():
		var i: int = q[h]; h += 1; var w: Vector2 = at.call(i)
		if w.distance_to(Vector2(b.x, b.z)) <= maxf(reach, c * 0.75): end = i; break
		for n in [1, -1, nx, -nx, nx + 1, nx - 1, -nx + 1, -nx - 1]:
			var j: int = i + n
			if j < 0 or j >= nx * nz or from.has(j) or absi(j % nx - i % nx) > 1: continue
			var v: Vector2 = at.call(j); var y: float = W.ground_y(v.x, v.y, ys[i] + 0.5)
			if absf(y - ys[i]) > 0.45: continue
			var r: Vector3 = W.resolve_cylinder(Vector3(v.x, y + 0.05, v.y), 0.36, 1.7)
			if Vector2(r.x - v.x, r.z - v.y).length() > 0.03: continue
			from[j] = i; ys[j] = y; q.append(j)
	for d in shut: W.set_solid(d.box, true, 30)
	if end < 0: return []
	var out_: Array = []
	while end >= 0: var v: Vector2 = at.call(end); out_.push_front(Vector3(v.x, ys[end], v.y)); end = from[end]
	# straighten: drop points while the straight line stays clear
	var line: Array = [out_[0]]; var i := 0
	while i < out_.size() - 1:
		var j := mini(out_.size() - 1, i + 24)
		while j > i + 1 and not _clear(out_[i], out_[j], shut): j -= 1
		line.append(out_[j]); i = j
	return line

func _clear(a: Vector3, b: Vector3, shut: Array) -> bool:
	var n := int(a.distance_to(b) / 0.12) + 1
	for d in shut: W.set_solid(d.box, false, 30)
	var good := true
	for i in n:
		var v := a.lerp(b, float(i) / n); var y: float = W.ground_y(v.x, v.z, v.y + 0.5); var r: Vector3 = W.resolve_cylinder(Vector3(v.x, y + 0.05, v.z), 0.36, 1.7)
		if Vector2(r.x - v.x, r.z - v.z).length() > 0.03 or absf(y - v.y) > 0.5: good = false; break
	for d in shut: W.set_solid(d.box, true, 30)
	return good

static func length(l: Array) -> float:
	var n := 0.0
	for i in range(1, l.size()): n += l[i].distance_to(l[i - 1])
	return n

func equip(id: String) -> void:
	if p.inv.count(id) == 0: p.inv.add(id, 1)
	p.equipped = int(p.inv.find(id).uid)


## the film's own camera, gliding from one place to another while it looks from one point to the next
func fly(name: String, a: Vector3, la: Vector3, b: Vector3, lb: Vector3, secs: float, fov := 60.0) -> void:
	cam = Camera3D.new(); tree.root.add_child(cam); cam.fov = fov; cam.far = 2500.0; cam.near = 0.05; cam.cull_mask = 0xFFFFF & ~Torch.ARMS; cam.attributes = game.cam.attributes; cam.look_at_from_position(a, la); cam.current = true
	await roll(name); var n := int(secs * fps)
	for i in n:
		var u := float(i) / n; u = lerpf(u, smoothstep(0.0, 1.0, u), 0.6); cam.look_at_from_position(a.lerp(b, u), la.lerp(lb, u)); await step()
	cut()

func stand(at: Vector3, y := INF) -> void:
	p.pos = Vector3(at.x, W.ground_y(at.x, at.z, (y if y < INF else W.height_at(at.x, at.z)) + 0.4), at.z); p.vel = Vector3.ZERO; p.fall_vel = 0.0
func face(to: Vector3) -> void:
	var d: Vector3 = to - p.eye(); p.yaw = atan2(-d.x, -d.z); p.pitch = atan2(d.y, Vector2(d.x, d.z).length())

func clear_hands() -> void: p.inv.stacks.clear(); p.equipped = -1
func hour(h: float, kind := "clear") -> void:
	game.game_min = h * 60.0
	if game.modules.has("weather"): game.modules.weather.set_kind(kind, true)

func dead_at(at: Vector3, type := 0, chase := true):
	var z = game.zombies.spawn(at.x, at.z, type); z.pos = Vector3(at.x, W.ground_y(at.x, at.z, at.y + 0.5), at.z); z.decay = randf_range(0.1, 0.6); z.crawler = false
	z.yaw = atan2(p.pos.x - at.x, p.pos.z - at.z)
	if chase: z.alerted = 30.0; z.last_seen = p.pos; game.zombies._set_state(z, &"chase")
	return z

## strike whenever it is near enough, step back when it is too near
func fight(z, most: float) -> void:
	aim_at = func() -> Vector3: return z.pos + Vector3(0, 1.45 if not z.state in [&"down", &"dead"] else 0.25, 0)
	var t := 0.0; var next := 0.0
	while t < most and z.state != &"dead":
		var d := Vector2(z.pos.x - p.pos.x, z.pos.z - p.pos.z).length()
		if d < 1.75 and t >= next and game.swing_timer <= 0.0: key("attack", true); next = t + 0.62
		elif _down.get("attack", false): key("attack", false)
		await step(); t += 1.0 / fps
	key("attack", false); print("   fight ", z.state, " after %.1f s, health %.0f" % [t, p.stats.health() if p.stats.has_method("health") else -1.0])

func _head(z) -> Vector3: return z.pos + Vector3(0, 1.52 if not z.state in [&"down", &"dead"] else 0.25, 0)

## shoot the nearest of them, one aimed round at a time
const PACE := [0.62, 0.4, 0.88, 0.58, 0.72, 0.42, 0.95, 0.6]          # nobody shoots like a clock
func shoot(them: Array, most: float) -> void:
	var t := 0.0; var next := 0.7; var held := false; var shots := 0; key("aim", true)
	var near := func():
		var best = null
		for z in them: if z.state != &"dead" and (best == null or z.pos.distance_to(p.pos) < best.pos.distance_to(p.pos)): best = z
		return best
	while t < most:
		var z = near.call()
		if z == null: break
		aim_at = _head(z); var d: Vector3 = _head(z) - p.eye(); var off: float = (-game.cam.global_basis.z).angle_to(d)
		if held: key("attack", false); held = false
		elif t >= next and off < 0.012 + 0.16 / maxf(1.0, d.length()): key("attack", true); held = true; next = t + float(PACE[shots % PACE.size()]); shots += 1
		await step(); t += 1.0 / fps
	key("attack", false); key("aim", false); var n := 0
	for z in them: n += int(z.state == &"dead")
	print("   shot %d of %d" % [n, them.size()])

## club whoever is nearest until all are down
func brawl(them: Array, most: float, after := false, near := 1.85) -> void:
	var t := 0.0
	while t < most:
		var best = null
		for z in them: if z.state != &"dead" and (best == null or z.pos.distance_to(p.pos) < best.pos.distance_to(p.pos)): best = z
		if best == null: break
		aim_at = best.pos + Vector3(0, 1.42 if best.state != &"down" else 0.25, 0); var d := Vector2(best.pos.x - p.pos.x, best.pos.z - p.pos.z).length()
		if after: key("forward", d > 1.6 and not best.state in [&"chase", &"attack"])
		key("attack", d < near and game.swing_timer <= 0.0 and not _down.get("attack", false)); await step(); t += 1.0 / fps
	key("attack", false)
	if after: key("forward", false)
