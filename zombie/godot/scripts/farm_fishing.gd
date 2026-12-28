extends Node3D
## Fishing: with a rod, look out over the lake and cast (E, or the attack button with the rod in hand). Watch the float.
## Small dips are only nibbles; when it goes under, strike. Then hold the attack button to bring the fish in and let go
## when the line sings: too much strain and it parts, too much slack and the fish shakes the hook. Owned by sys_farm.gd.

const U := preload("res://scripts/sys_util.gd")
const TILT := 0.34                    # how far the rod leans out of the fist

var farm
var phase := ""                       # "", cast, wait, bite, reel, land
var t := 0.0
var bite_in := 0.0
var nib_in := 0.0
var nib := 0.0
var tension := 0.0
var progress := 0.0
var fight := 0.0                      # how hard the fish pulls just now
var strength := 1.0
var bobber := Vector3.ZERO
var bend := 0.0
var auto_hold = null                  # tests: true / false in place of the button
var _to := Vector3.ZERO
var _from := Vector3.ZERO
var _home := Vector3.ZERO
var _fight_t := 0.0
var _own := false                     # the rod was put in the hand by us
var _was_eq = null
var _rod: Node3D
var _rod_mat: ShaderMaterial
var _float: Node3D
var _line: MeshInstance3D
var _fish: MeshInstance3D
var _bar: Control
var _rings: Array = []
var _sing := 0.0

func busy() -> bool: return phase != ""

func has_rod() -> bool: return farm.game.player.inv.has_tool("fishing")

func _rod_stack():
	for s in farm.game.player.inv.stacks:
		var tl = Items.def(String(s.id)).get("tools")
		if tl != null and "fishing" in tl: return s
	return null

func in_hand() -> bool:
	var es = farm.game.player.equipped_stack()
	if es == null: return false
	var tl = Items.def(String(es.id)).get("tools")
	return tl != null and "fishing" in tl

## where a line cast along the look would come down on the lake, or INF
func spot(eye: Vector3, fwd: Vector3) -> Vector3:
	var P: Vector3 = farm.game.player.pos
	if farm.game.player.inside or Vector2(P.x - WorldData.lake.x, P.z - WorldData.lake.z).length() > WorldData.lake.r + 14.0: return Vector3.INF
	if WorldData.water_depth(P.x, P.z) > 0.6: return Vector3.INF
	var lv: float = WorldData.lake.level; var flat := Vector2(fwd.x, fwd.z)
	if flat.length() < 0.2 or fwd.y > 0.25: return Vector3.INF
	flat = flat.normalized(); var aim := 8.0
	if fwd.y < -0.02: aim = clampf((eye.y - lv) / -fwd.y * Vector2(fwd.x, fwd.z).length(), 4.5, 11.0)
	for d in [aim, aim + 1.5, aim - 1.5, 7.0, 9.0, 11.0, 5.5, 13.0]:
		var x: float = eye.x + flat.x * d; var z: float = eye.z + flat.y * d
		if WorldData.water_depth(x, z) < 0.45: continue
		var at := Vector3(x, lv, z); var dir := (at + Vector3(0, 0.3, 0) - eye)
		if float(WorldData.raycast(eye, dir.normalized(), dir.length()).t) < dir.length() - 0.2: continue
		return at
	return Vector3.INF

func interact(eye: Vector3, fwd: Vector3, reach: float, wall_t: float) -> Dictionary:
	if busy(): return {"t": 0.0, "prompt": "", "act": func() -> void: _press()}
	if not has_rod() or wall_t < reach or farm.game.action != null: return {}
	if fwd.y < -0.55: return {}                       # looking down at your feet: that is a drink
	var at := spot(eye, fwd)
	if at == Vector3.INF: return {}
	return {"t": reach - 0.01, "prompt": "[E]  Cast a line", "act": func() -> void: cast(at)}

func cast(at: Vector3) -> void:
	var g = farm.game; var s = _rod_stack()
	if s == null: return
	_was_eq = g.player.equipped; _own = not in_hand(); g.player.equipped = int(s.uid); g.hud.refresh()
	phase = "cast"; t = 0.0; _to = at; _home = g.player.pos; tension = 0.0; progress = 0.0; nib = 0.0
	Sfx.play("swing", {"pitch": 1.35, "volume": 0.6})
	g.vm.set_item("fishing_rod")

## back to how things were; `why` tells the player
func stop(why := "", kind := "") -> void:
	if phase == "": return
	phase = ""; tension = 0.0; bend = 0.0
	if _own and _was_eq != null and farm.game.player.inv.by_uid(int(_was_eq)) != null: farm.game.player.equipped = _was_eq
	_own = false
	for n in [_float, _line, _fish, _bar]:
		if n != null: n.visible = false
	if why != "": farm.game.hud.notify(why, kind)
	farm.game.hud.refresh()

func input(ev: InputEvent) -> bool:
	if not ((ev is InputEventKey or ev is InputEventMouseButton) and ev.pressed and not ev.is_echo()): return false
	var g = farm.game
	if g.hud.is_open(): return false
	if busy():
		if Settings.is_action(ev, "attack") or Settings.is_action(ev, "interact"): _press(); return true
		if Settings.is_action(ev, "aim"): stop("You reel the line back in."); return true
		return false
	if Settings.is_action(ev, "attack") and Input.mouse_mode == Input.MOUSE_MODE_CAPTURED and in_hand() and g.action == null and not (farm.build != null and farm.build.placer.active):
		var at := spot(g.player.eye(), g.player.forward())
		if at != Vector3.INF: cast(at); return true
	return false

func _press() -> void:
	match phase:
		"bite":
			phase = "reel"; t = 0.0; tension = 0.35; progress = 0.12; _fight_t = 0.0; strength = randf_range(0.65, 1.25)
			Sfx.play("splash", {"pos": bobber, "volume": 0.7, "pitch": 1.3})
		"wait":
			if t > 0.5: stop("Too soon. You reel the line back in." if nib > 0.0 else "You reel the line back in.")

func _wait_time() -> float:
	var g = farm.game; var k := 1.0; var hr: float = g.hours()
	if (hr > 5.0 and hr < 8.5) or (hr > 17.5 and hr < 21.0): k *= 0.65
	if farm.build != null and farm.build.raining() > 0.1: k *= 0.8
	return randf_range(8.0, 18.0) * k

func tick(dt: float, ui: bool) -> void:
	_dress(dt)
	for i in range(_rings.size() - 1, -1, -1):
		var r = _rings[i]; r.t += dt; var u: float = r.t / 1.6; r.n.scale = Vector3.ONE * lerpf(0.15, r.s, u); r.n.transparency = u
		if u >= 1.0: r.n.queue_free(); _rings.remove_at(i)
	if phase == "": return
	var g = farm.game; var p = g.player
	if p.sleeping or g.state != "play" or not has_rod(): stop(); return
	if Vector2(p.pos.x - _home.x, p.pos.z - _home.z).length() > 1.6 or (p.speed > 2.6 and phase != "land"): stop("You moved, and pulled the line in with you."); return
	if ui: return
	_build(); t += dt
	var lv: float = WorldData.lake.level
	match phase:
		"cast":
			if t < 0.28: _from = tip()
			var u := clampf((t - 0.28) / 0.75, 0.0, 1.0)
			bobber = _from.lerp(_to, u) + Vector3(0, sin(u * PI) * 2.2, 0)
			if u >= 1.0:
				phase = "wait"; t = 0.0; bite_in = _wait_time(); nib_in = randf_range(2.5, 6.0); Sfx.play("splash", {"pos": _to, "volume": 0.35, "pitch": 1.7}); _ring(_to, 1.3)
		"wait":
			nib = maxf(0.0, nib - dt); nib_in -= dt; bite_in -= dt
			if nib_in <= 0.0 and bite_in > 1.2: nib = 0.45; nib_in = randf_range(1.5, 5.0); _ring(_to, 0.6); Sfx.play("splash", {"pos": _to, "volume": 0.12, "pitch": 2.2})
			bobber = _to + Vector3(sin(t * 0.7) * 0.05, 0.02 + sin(t * 2.1) * 0.012 - 0.05 * sin(minf(1.0, nib / 0.45) * PI) * float(nib > 0.0), cos(t * 0.5) * 0.05)
			if bite_in <= 0.0:
				phase = "bite"; t = 0.0; _ring(_to, 1.6); Sfx.play("splash", {"pos": _to, "volume": 0.6, "pitch": 1.15})
		"bite":
			bobber = _to + Vector3(sin(t * 9.0) * 0.06, -0.20 - 0.05 * sin(t * 17.0), 0)
			if t > 1.25:
				phase = "wait"; t = 0.0; bite_in = _wait_time() * 0.8; nib_in = randf_range(2.0, 5.0); g.hud.notify("It let go. Strike when the float goes under.", "")
		"reel":
			_fight_t -= dt
			if _fight_t <= 0.0: _fight_t = randf_range(0.5, 1.5); _sing = randf_range(0.6, 1.0) if randf() < 0.5 else randf_range(0.0, 0.3)
			fight = move_toward(fight, _sing * strength, dt * 2.5)
			var hold: bool = Settings.key_down("attack") if auto_hold == null else auto_hold
			tension = clampf(tension + ((0.36 + 0.62 * fight) if hold else -0.85) * dt, 0.0, 1.0)
			progress = clampf(progress + (0.20 * (1.0 - 0.45 * fight) if hold else -0.055 * (0.4 + fight)) * dt, 0.0, 1.0)
			var near: Vector3 = p.pos + (_to - p.pos).normalized() * 3.2
			bobber = _to.lerp(Vector3(near.x, lv, near.z), progress) + Vector3(sin(t * 2.3), 0, cos(t * 1.9)) * 0.55 * fight * (1.0 - progress * 0.6); bobber.y = lv - 0.10 + 0.05 * sin(t * 11.0)
			if int(t * 5.0) != int((t - dt) * 5.0) and fight > 0.3: _ring(bobber, 0.8)
			if hold and int(t * 7.0) != int((t - dt) * 7.0): Sfx.play("ui_hover", {"volume": 0.5, "pitch": 1.4 + tension * 0.5})
			if tension >= 1.0: Sfx.play("swing", {"pitch": 2.0, "volume": 0.6}); stop("The line parted. Ease off when it strains.", "bad"); return
			if progress <= 0.0: stop("It shook the hook.", "bad"); return
			if progress >= 1.0:
				phase = "land"; t = 0.0; _from = bobber; Sfx.play("splash", {"pos": bobber, "volume": 0.9}); _ring(bobber, 2.0)
				_fish.scale = Vector3.ONE * lerpf(0.85, 1.35, (strength - 0.65) / 0.6)
		"land":
			var u2 := clampf(t / 0.7, 0.0, 1.0); var fw: Vector3 = p.forward(); var hang: Vector3 = p.eye() + Vector3(fw.x, 0, fw.z).normalized() * 1.15 + Vector3(-fw.z, 0, fw.x) * -0.12 + Vector3(0, 0.10, 0)
			bobber = _from.lerp(hang, smoothstep(0.0, 1.0, u2)) + Vector3(0, sin(u2 * PI) * 0.4, 0)
			if t > 1.7:
				var n := 2 if strength > 1.08 else 1
				g.give_or_drop("raw_fish", n); g.player.gain_xp("foraging", 5.0, g.game_min); Sfx.play("pickup")
				stop("A big one!" if n > 1 else "A nice trout.", "good"); return
	bend = lerpf(bend, {"cast": sin(clampf(t / 0.35, 0, 1) * PI) * -0.5, "wait": 0.03 + nib * 0.12, "bite": 0.32, "reel": 0.25 + tension * 0.75, "land": 0.35}[phase], minf(1.0, dt * 10.0))
	_draw_line()
	_bar.show_state(self)

# ------------------------------------------------------------------ what you see
func _dress(_dt: float) -> void:
	var vm = farm.game.vm
	if vm == null or vm.current != "fishing_rod" or vm.model == null: _rod = null; return
	if vm.model != _rod:
		vm.model.queue_free()
		_rod = _make_rod(); vm.model = _rod; vm.holder.add_child(_rod); vm._no_shadows(_rod)
	_rod_mat.set_shader_parameter("bend", bend)
	var lean := 0.0
	if phase == "cast": lean = -1.1 * sin(clampf(t / 0.28, 0, 1) * PI * 0.5) if t < 0.28 else -1.1 + 1.5 * smoothstep(0.28, 0.45, t) - 0.4 * smoothstep(0.5, 0.9, t)
	elif phase == "reel": lean = -0.30 - 0.25 * tension
	elif phase == "land": lean = -0.32 * smoothstep(0.0, 0.5, t)
	_rod.rotation = Vector3(-(TILT + lean), 0.0, 0.0)

const ROD := 1.75
## the rod in its own space: up along Y, bending toward -Z
func _curve(y: float) -> Vector3:
	var u := clampf(y / ROD, 0.0, 1.0)
	return Vector3(0, y - 0.35 * absf(bend) * u * u * u, -bend * 0.75 * u * u)

func tip() -> Vector3:
	return _rod.global_transform * _curve(ROD) if _rod != null and is_instance_valid(_rod) and _rod.is_inside_tree() else farm.game.player.eye() + farm.game.player.forward() * 1.2

func _tube(st: SurfaceTool, a: float, b: float, ra: float, rb: float, col: Color, n := 4, seg := 8, off := Vector3.ZERO) -> void:
	for k in n:
		var y0 := lerpf(a, b, k / float(n)); var y1 := lerpf(a, b, (k + 1) / float(n)); var r0 := lerpf(ra, rb, k / float(n)); var r1 := lerpf(ra, rb, (k + 1) / float(n))
		for q in seg:
			var w0 := TAU * q / seg; var w1 := TAU * (q + 1) / seg; var c0 := Vector3(cos(w0), 0, sin(w0)); var c1 := Vector3(cos(w1), 0, sin(w1))
			for v in [[c0, r0, y0], [c0, r1, y1], [c1, r1, y1], [c0, r0, y0], [c1, r1, y1], [c1, r0, y0]]:
				st.set_color(col); st.set_normal(v[0]); st.add_vertex(off + v[0] * v[1] + Vector3(0, v[2], 0))

func _make_rod() -> Node3D:
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	var cork := Color(0.62, 0.44, 0.27); var dark := Color(0.09, 0.085, 0.08); var cane := Color(0.30, 0.15, 0.06); var steel := Color(0.55, 0.56, 0.58)
	_tube(st, -0.20, -0.185, 0.0145, 0.016, dark); _tube(st, -0.185, 0.115, 0.0150, 0.0135, cork, 6); _tube(st, 0.115, 0.145, 0.0125, 0.009, dark)
	_tube(st, 0.14, ROD, 0.0072, 0.0016, cane, 26, 6)
	for y in [0.42, 0.72, 0.98, 1.20, 1.40, 1.58, 1.735]:
		_tube(st, y - 0.012, y + 0.012, 0.0072, 0.0068, Color(0.45, 0.10, 0.07), 1, 6); _tube(st, y - 0.002, y + 0.002, 0.007, 0.007, steel, 1, 8, Vector3(0, 0, -0.014))
	# the reel hangs under the grip
	for q in 14:
		var w := TAU * q / 14.0; var c := Vector3(0, 0.155 + sin(w) * 0.026, -0.046 + cos(w) * 0.026); _tube(st, -0.006, 0.006, 0.0075, 0.0075, steel, 1, 6, c + Vector3(0.012, 0, 0)); _tube(st, -0.006, 0.006, 0.0075, 0.0075, steel, 1, 6, c - Vector3(0.012, 0, 0)); _tube(st, -0.005, 0.005, 0.008, 0.008, dark, 1, 6, Vector3(0, 0.155 + sin(w) * 0.014, -0.046 + cos(w) * 0.014))
	_tube(st, 0.12, 0.19, 0.005, 0.005, dark, 1, 6, Vector3(0, 0, -0.014)); _tube(st, 0.150, 0.160, 0.007, 0.007, dark, 1, 6, Vector3(0.030, 0, -0.046)); _tube(st, 0.130, 0.156, 0.005, 0.006, cork, 1, 6, Vector3(0.036, 0, -0.030))
	var mi := MeshInstance3D.new(); mi.mesh = st.commit()
	if _rod_mat == null:
		var sh := Shader.new()
		sh.code = "shader_type spatial;\nuniform float bend = 0.0;\nvoid vertex() { float u = clamp(VERTEX.y / %s, 0.0, 1.0); VERTEX.z -= bend * 0.75 * u * u; VERTEX.y -= 0.35 * abs(bend) * u * u * u; }\nvoid fragment() { ALBEDO = pow(COLOR.rgb, vec3(1.6)); float m = step(0.52, COLOR.b); METALLIC = m * 0.8; ROUGHNESS = mix(0.55, 0.3, m); }" % str(ROD)
		_rod_mat = ShaderMaterial.new(); _rod_mat.shader = sh
	mi.material_override = _rod_mat
	var h := Node3D.new(); h.add_child(mi)
	return h

func _build() -> void:
	if _float != null:
		return
	var host: Node = farm.game.world if farm.game.world is Node3D else self
	_float = Node3D.new(); host.add_child(_float)
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	_tube(st, -0.06, -0.01, 0.004, 0.022, Color(0.92, 0.90, 0.84), 5, 10); _tube(st, -0.01, 0.045, 0.026, 0.010, Color(0.85, 0.10, 0.05), 5, 10); _tube(st, 0.045, 0.10, 0.004, 0.003, Color(0.95, 0.75, 0.15), 1, 6)
	var mi := MeshInstance3D.new(); mi.mesh = st.commit(); var m := StandardMaterial3D.new(); m.vertex_color_use_as_albedo = true; m.vertex_color_is_srgb = true; m.roughness = 0.35; mi.material_override = m; _float.add_child(mi); mi.scale = Vector3.ONE * 2.3
	_line = MeshInstance3D.new(); _line.mesh = ImmediateMesh.new(); _line.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; host.add_child(_line)
	var lm := StandardMaterial3D.new(); lm.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; lm.albedo_color = Color(0.85, 0.88, 0.88, 0.55); lm.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; _line.material_override = lm
	_fish = MeshInstance3D.new(); _fish.mesh = _trout(); var fm := StandardMaterial3D.new(); fm.vertex_color_use_as_albedo = true; fm.vertex_color_is_srgb = true; fm.roughness = 0.22; fm.metallic = 0.15; fm.cull_mode = BaseMaterial3D.CULL_DISABLED; _fish.material_override = fm; host.add_child(_fish); _fish.visible = false
	_bar = Bar.new(); farm.game.hud.add_child(_bar)

## a trout, nose at the origin and its tail straight down
func _trout() -> ArrayMesh:
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	var prof := [[0.0, 0.004, 0.004], [0.02, 0.013, 0.010], [0.05, 0.024, 0.016], [0.10, 0.036, 0.021], [0.16, 0.041, 0.023], [0.22, 0.036, 0.020], [0.28, 0.024, 0.013], [0.33, 0.014, 0.007], [0.36, 0.012, 0.005]]; var seg := 14
	var pt := func(k: int, q: int) -> Array:
		var w := TAU * q / seg; var pr = prof[k]; var n := Vector3(sin(w) * pr[1], 0, cos(w) * pr[2]); var up := sin(w); var c := Color(0.80, 0.78, 0.68).lerp(Color(0.55, 0.46, 0.24), smoothstep(-0.5, 0.2, up)).lerp(Color(0.20, 0.22, 0.12), smoothstep(0.25, 0.8, up))
		if absf(up - 0.05) < 0.25: c = c.lerp(Color(0.80, 0.36, 0.30), 0.45)
		if fposmod(sin(k * 91.7 + q * 47.3) * 437.5, 1.0) < 0.28 and up > 0.0: c = Color(0.10, 0.09, 0.06)
		return [n + Vector3(0, -pr[0], 0), Vector3(n.x / maxf(pr[1] * pr[1], 1e-6), 0, n.z / maxf(pr[2] * pr[2], 1e-6)).normalized(), c]
	for k in prof.size() - 1:
		for q in seg:
			for v in [[k, q], [k, q + 1], [k + 1, q + 1], [k, q], [k + 1, q + 1], [k + 1, q]]:
				var a: Array = pt.call(v[0], v[1]); st.set_color(a[2]); st.set_normal(a[1]); st.add_vertex(a[0])
	var fin := func(pts: Array, c: Color) -> void:
		for v in pts: st.set_color(c); st.set_normal(Vector3(0, 0, 1)); st.add_vertex(v)
	var fc := Color(0.42, 0.34, 0.18)
	fin.call([Vector3(0.0, -0.35, 0), Vector3(0.050, -0.425, 0.004), Vector3(0.0, -0.40, 0)], fc); fin.call([Vector3(0.0, -0.35, 0), Vector3(-0.050, -0.425, -0.004), Vector3(0.0, -0.40, 0)], fc)
	fin.call([Vector3(0.036, -0.13, 0), Vector3(0.066, -0.175, 0), Vector3(0.034, -0.20, 0)], fc); fin.call([Vector3(-0.030, -0.22, 0), Vector3(-0.055, -0.265, 0), Vector3(-0.020, -0.27, 0)], fc); fin.call([Vector3(-0.022, -0.065, 0.014), Vector3(-0.045, -0.110, 0.030), Vector3(-0.030, -0.085, 0.014)], fc); fin.call([Vector3(-0.022, -0.065, -0.014), Vector3(-0.045, -0.110, -0.030), Vector3(-0.030, -0.085, -0.014)], fc)
	return st.commit()

func _ring(at: Vector3, s: float) -> void:
	if _rings.size() > 7: return
	var mi := MeshInstance3D.new(); var tm := TorusMesh.new(); tm.inner_radius = 0.47; tm.outer_radius = 0.5; tm.rings = 28; tm.ring_segments = 3; mi.mesh = tm; mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	var m := StandardMaterial3D.new(); m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; m.albedo_color = Color(0.78, 0.86, 0.88, 0.40) * Color(1, 1, 1, 1); mi.material_override = m
	mi.scale = Vector3.ONE * 0.15
	(farm.game.world if farm.game.world is Node3D else self).add_child(mi); mi.global_position = Vector3(at.x, WorldData.lake.level + 0.02, at.z)
	_rings.append({"n": mi, "t": 0.0, "s": s})

func _draw_line() -> void:
	var a := tip(); var b := bobber + Vector3(0, 0.12, 0); var im: ImmediateMesh = _line.mesh; im.clear_surfaces()
	var slack: float = {"cast": 0.25, "wait": 0.55, "bite": 0.12, "reel": 0.35 * (1.0 - tension), "land": 0.0}[phase]
	im.surface_begin(Mesh.PRIMITIVE_LINE_STRIP)
	for i in 25:
		var u := i / 24.0; im.surface_add_vertex(a.lerp(b, u) - Vector3(0, sin(u * PI) * slack, 0))
	im.surface_end()
	_line.visible = true; _float.visible = phase != "land"; _float.position = bobber; _float.rotation = Vector3(0.22 * sin(t * 1.7) + (0.5 if phase == "reel" else 0.0), 0, 0.2 * cos(t * 1.3))
	_fish.visible = phase == "land"
	if _fish.visible:
		_fish.position = bobber + Vector3(0, 0.12, 0); var y: float = farm.game.player.yaw; _fish.rotation = Vector3(0, y, sin(t * 21.0) * 0.28 * exp(-t * 0.8))

class Bar extends Control:
	var f
	func _init() -> void:
		mouse_filter = Control.MOUSE_FILTER_IGNORE; set_anchors_preset(Control.PRESET_FULL_RECT); visible = false
	func show_state(host) -> void:
		f = host; visible = host.phase in ["wait", "bite", "reel"]; queue_redraw()
	func _draw() -> void:
		if f == null: return
		var c := Vector2(size.x / 2.0, size.y * 0.72); var key := Settings.key_name("attack"); var say := ""; var keyed := true
		match String(f.phase):
			"wait": say = "Reel in" if f.t > 1.0 else ""
			"bite": say = "Strike!"
			"reel": say = "Hold to reel, let go when it strains"
		if f.phase == "wait":
			UiKit.text(self, "body", Vector2(0, c.y - 34.0), "Watch the float", 17, Color(UiTheme.INK, 0.85), HORIZONTAL_ALIGNMENT_CENTER, size.x)
		if f.phase == "reel":
			var w := 280.0; var r := Rect2(c.x - w / 2.0, c.y - 40.0, w, 8.0); var ten: float = f.tension
			UiKit.text(self, "cap", Vector2(r.position.x, r.position.y - 19.0), "LINE", 12, UiTheme.DIM); UiKit.text(self, "cap", Vector2(r.position.x, r.position.y - 19.0), "%d M" % int(round(lerpf(12.0, 0.0, f.progress))), 12, UiTheme.INK, HORIZONTAL_ALIGNMENT_RIGHT, w)
			UiKit.bar(self, r, ten, UiTheme.bad() if ten > 0.78 else (UiTheme.warn() if ten > 0.55 else UiTheme.good()))
			draw_rect(Rect2(r.position.x + w * 0.78, r.position.y - 3.0, 1.5, 14.0), UiTheme.bad())
			UiKit.bar(self, Rect2(r.position + Vector2(0, 13.0), Vector2(w, 3.0)), f.progress, UiTheme.ACCENT)
		if say != "":
			var fs := 22 if f.phase == "bite" else 16; var kw := UiKit.keycap_size(key, 13).x; var tw := UiKit.text_w("body", say, fs); var x := c.x - (kw + 9.0 + tw) / 2.0
			UiKit.keycap(self, Vector2(x, c.y), key, 13, true); UiKit.text(self, "body", Vector2(x + kw + 9.0, c.y - (4.0 if fs > 20 else 0.0)), say, fs, UiTheme.ACCENT2 if f.phase == "bite" else UiTheme.INK)
