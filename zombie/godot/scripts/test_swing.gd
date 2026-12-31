extends SceneTree
## Every blow, frame by frame, without the world: pictures (--out=DIR --views=bat:sweep,axe:chop,bat:*) or, with
## --check, the numbers: does the end of it go through the middle of the view when it lands, does anything pass through
## the eye, do the hands stay on, does it move without a jump, does one blow run on into the next.
const Swings := preload("res://scripts/swings.gd")
class Stub extends RefCounted:
	var vm; var player; var state := "play"; var action = null; var zombies = null
class Body extends RefCounted:
	var worn := {"torso": {"id": "flannel"}, "hands": null}; var speed := 0.0; var bloody := 0.0; var moving := false; var stats = null; var pos := Vector3.ZERO
class Stat extends RefCounted:
	var wetness := 0.0; var body_temp := 37.0; var parts := {"armL": {"wounds": []}, "armR": {"wounds": []}}
const ALL := {"bat": 1.15, "bat_nails": 1.05, "crowbar": 1.2, "pipe": 1.15, "sledgehammer": 0.55, "knife": 2.0, "machete": 1.3, "axe": 0.85, "hammer": 1.5, "pickaxe": 0.8, "shovel": 0.85, "flashlight": 1.6, "spear": 1.2}
var out := ""; var views: Array = ["bat:sweep"]; var g; var arms; var vm; var cam: Camera3D; var step := 1.0 / 30.0; var check := false; var met := ""; var gore: PackedFloat64Array = []; var _seen := 0; var sheet := "swing"; var dummy: Node3D; var from := 0.0; var upto := 1.0; var bad := 0; var ok := 0; var cols := 6

func _initialize() -> void:
	g = Stub.new(); g.player = Body.new(); g.player.stats = Stat.new()
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--out="): out = a.substr(6)
		if a.begins_with("--views="): views = Array(a.substr(8).split(","))
		if a.begins_with("--fps="): step = 1.0 / float(a.substr(6))
		if a.begins_with("--met="): met = a.substr(6)
		if a.begins_with("--sheet="): sheet = a.substr(8)
		if a.begins_with("--from="): from = float(a.substr(7))
		if a.begins_with("--to="): upto = float(a.substr(5))
		if a.begins_with("--cols="): cols = int(a.substr(7))
		if a == "--check": check = true
		if a.begins_with("--gore="): gore = a.substr(7).split_floats("/")
	_run.call_deferred()

func _box(sz: Vector3, at: Vector3, col: Color, p: Node3D, ball := false) -> void:
	var m := MeshInstance3D.new(); var b: PrimitiveMesh
	if ball: b = SphereMesh.new(); b.radius = sz.x; b.height = sz.y * 2.0
	else: b = BoxMesh.new(); b.size = sz
	var k := StandardMaterial3D.new(); k.albedo_color = col; k.roughness = 0.9; b.material = k; m.mesh = b; m.position = at; p.add_child(m)

func _stage() -> void:
	var w := Node3D.new(); root.add_child(w)
	var env := WorldEnvironment.new(); var e := Environment.new(); e.background_mode = Environment.BG_COLOR; e.background_color = Color(0.16, 0.18, 0.19); e.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR; e.ambient_light_color = Color(0.75, 0.8, 0.9); e.ambient_light_energy = 0.55; e.tonemap_mode = Environment.TONE_MAPPER_ACES; env.environment = e; w.add_child(env)
	var sun := DirectionalLight3D.new(); sun.rotation = Vector3(-0.8, 0.7, 0); sun.light_energy = 1.7; sun.light_color = Color(1.0, 0.94, 0.84); w.add_child(sun)
	_box(Vector3(12, 0.1, 12), Vector3(0, -0.05, 0), Color(0.25, 0.22, 0.18), w); _box(Vector3(12, 4, 0.1), Vector3(0, 2, -4.0), Color(0.36, 0.38, 0.36), w)
	dummy = Node3D.new(); dummy.position = Vector3(0, 0, -1.45); w.add_child(dummy)
	_box(Vector3(0.10, 0.13, 0.1), Vector3(0, 1.66, 0), Color(0.45, 0.42, 0.36), dummy, true); _box(Vector3(0.42, 0.58, 0.22), Vector3(0, 1.22, 0), Color(0.30, 0.26, 0.18), dummy); _box(Vector3(0.34, 0.9, 0.2), Vector3(0, 0.47, 0), Color(0.12, 0.15, 0.2), dummy)
	cam = Camera3D.new(); cam.fov = 75.0; cam.near = 0.03; cam.position = Vector3(0, 1.66, 0); w.add_child(cam); cam.current = true
	vm = load("res://scripts/viewmodel.gd").new(); cam.add_child(vm); g.vm = vm
	arms = load("res://scripts/arms.gd").new(); arms.game = g; w.add_child(arms); arms.set_process(false)

func _frame(dt: float) -> void:
	vm.update(dt, Vector2.ZERO, g.player.speed, true); arms._process(dt); arms.set_process(false); cam.rotation = vm.view

func _ready_with(id: String) -> void:
	vm.set_item(""); vm.set_item(id); vm.combo = 0; vm.chain = false; vm.swing_t = 0.0; vm.wall = INF; arms._alert = 99.0; arms._guard = 1.0; g.player.speed = 0.0; vm.running = false
	for i in 50: _frame(1.0 / 60.0)

func _tip() -> Vector3: return vm.holder.transform * (Vector3(0, vm._reach.y, 0) if vm.holds != "light" else Vector3(0, 0, -vm._reach.y))

func _snap(pics: Array) -> void:
	for i in 2: await process_frame
	await RenderingServer.frame_post_draw
	pics.append(root.get_texture().get_image())

func _run() -> void:
	_stage()
	if check: _check(); print("==== SWING: %d ok, %d bad" % [ok, bad]); quit(1 if bad > 0 or ok == 0 else 0); return
	var pics: Array = []
	for v in views:
		var q := String(v).split(":"); var id := q[0]; var what := q[1] if q.size() > 1 else "rest"; _ready_with(id)
		if not gore.is_empty(): vm.show_gore(gore[_seen % gore.size()]); _seen += 1
		if what in ["rest", "ready", "run", "wall"]:
			if what == "rest": arms._alert = 0.0; arms._guard = 0.0
			if what == "run": vm.running = true; g.player.speed = 6.0; arms._alert = 0.0; arms._guard = 0.0
			if what == "wall": vm.wall = 0.45
			for i in 60: arms._alert = 0.0 if what != "ready" else 99.0; _frame(1.0 / 60.0)
			await _snap(pics); continue
		var dur: float = 1.0 / float(ALL.get(id, 1.2)); var list: Array = [what]
		if what == "*": list = [vm.next_move()]; vm.chain = true
		if what.begins_with("shove"): dur = 0.35
		var bare: bool = id == "" and what == "punch"
		if bare: dur = 0.45; list = [""]; vm._since = 9.0
		var n := 3 if what == "*" or bare else 1
		for k in n:
			var mv: String = "" if bare else (vm.next_move() if what == "*" else what); vm.swing(dur, mv); var t := 0.0; var hit := false
			while vm.swing_t > 0.0:
				for i in 4: _frame(step / 4.0)
				t += step; var u := t / dur
				if met != "" and not hit and u >= Swings.HIT: hit = true; vm.struck(met)
				if u >= from and u <= upto + 0.02: await _snap(pics)
	var W0: int = pics[0].get_width(); var H0: int = pics[0].get_height(); var n2 := pics.size(); var c := mini(cols, n2); var im := Image.create(W0 * c, H0 * ceili(float(n2) / c), false, Image.FORMAT_RGB8)
	for i in n2: pics[i].convert(Image.FORMAT_RGB8); im.blit_rect(pics[i], Rect2i(0, 0, W0, H0), Vector2i((i % c) * W0, (i / c) * H0))
	DirAccess.make_dir_recursive_absolute(out); im.save_jpg("%s/%s.jpg" % [out, sheet], 0.9); print("SAVED ", n2); quit()

func _ok(what: String, good: bool, more := "") -> void:
	if good: ok += 1
	else: bad += 1; print("  BAD  ", what, "  ", more)

func _check() -> void:
	for id in ALL:
		var style: Array = Swings.STYLE[id]; var dur: float = 1.0 / float(ALL[id]); _ready_with(id)
		_ok("%s has a way to be held" % id, vm.holds != "" and vm.model != null)
		vm.chain = true; var seen: Array = []
		for k in style.size() + 1:
			var mv: String = vm.next_move(); seen.append(mv); vm.swing(dur, mv); var lab := "%s %s" % [id, mv]; var t := 0.0; var last := _tip(); var lb: Basis = vm.holder.basis; var fastest := 0.0; var when := 0.0; var jump := 0.0; var jump_u := 0.0; var near := INF; var slip := 0.0; var far := 0.0; var at_hit := Vector3.ZERO; var side := 0.0; var h := 1.0 / 240.0
			while vm.swing_t > 0.0:
				_frame(h); t += h; var u := t / dur; var tip := _tip(); var sp := (tip - last).length() / h; var turn: float = lb.get_rotation_quaternion().angle_to(vm.holder.basis.get_rotation_quaternion()) / h
				if sp > fastest: fastest = sp; when = u
				if turn * dur > jump: jump = turn * dur; jump_u = u
				for i in 9: near = minf(near, _off_eye(vm.holder.transform * (Vector3(0, lerpf(-0.09, vm._reach.y, i / 8.0), 0) if vm.holds != "light" else Vector3(0, 0, lerpf(0.1, -vm._reach.y, i / 8.0)))))
				# the hand is where the grip is
				var hold: Vector3 = arms._r.origin - vm.holder.transform.origin; slip = maxf(slip, hold.length() - float(vm.slide))
				far = maxf(far, (arms._r.origin - Basis(Vector3.UP, vm.twist) * arms.shoulder_r).length())
				if absf(u - Swings.HIT) < h / dur * 0.6: at_hit = tip; side = (vm.holder.transform.origin).x
				last = tip; lb = vm.holder.basis
			var sx := at_hit.x / -at_hit.z; var sy := at_hit.y / -at_hit.z
			_ok(lab + ": lands in the middle of the view", at_hit.z < -0.55 and absf(sx) < 0.28 and absf(sy) < 0.32, "%s -> %.2f %.2f" % [at_hit, sx, sy])
			_ok(lab + ": fastest as it lands", absf(when - Swings.HIT) < 0.09, "at %.2f, %.1f m/s" % [when, fastest])
			_ok(lab + ": nothing goes through the eye", near > 0.0, "%.2f" % near)
			_ok(lab + ": no jump", jump < 62.0, "%.1f rad a blow at %.3f" % [jump, jump_u])
			_ok(lab + ": the hand stays on", slip < 0.16, "%.2f" % slip)
			_ok(lab + ": within an arm's reach", far < 0.72, "%.2f" % far)
		_ok("%s: all its blows come round" % id, style.all(func(m): return m in seen), str(seen))
		# what it hits stops it, and it comes home again
		for how in ["flesh", "hard", "stick"]:
			_ready_with(id); var home: Transform3D = vm.holder.transform; vm.swing(dur, style[0]); var t2 := 0.0; var done := false; var worst := 0.0; var l2: Transform3D = vm.holder.transform
			while t2 < dur + 0.9:
				_frame(1.0 / 120.0); t2 += 1.0 / 120.0
				if not done and t2 / dur >= Swings.HIT: done = true; vm.struck(how)
				worst = maxf(worst, (vm.holder.transform.origin - l2.origin).length() * 120.0); l2 = vm.holder.transform
			_ok("%s: home again after %s" % [id, how], home.origin.distance_to(vm.holder.transform.origin) < 0.02 and home.basis.y.angle_to(vm.holder.basis.y) < 0.06, "%.3f" % home.origin.distance_to(vm.holder.transform.origin))
			_ok("%s: no jump on %s" % [id, how], worst < 9.0, "%.1f m/s" % worst)

## how far a point is from the space right in front of the eye: below zero it is in the way of seeing
func _off_eye(p: Vector3) -> float: return Vector3(p.x, p.y, maxf(p.z, 0.0) if p.z > 0.0 else p.z * 0.6).length() - 0.085
