extends Node
## Crows. A few small flocks pick about on open ground near the player (and gather at carcasses); come close and
## they go up together, clear the trees, and settle somewhere else. Part of sys_animals.gd.

const MAX_FLOCKS := 3
const FAR := 150.0

class Crow:
	var pos := Vector3.ZERO
	var yaw := 0.0
	var pitch := 0.0
	var roll := 0.0
	var vel := Vector3.ZERO
	var state := "ground"             # ground, up, cruise, land
	var t := 0.0
	var wait := 1.0
	var goal := Vector2.ZERO
	var body = null
	var scale := 1.0
	var delay := 0.0
	var flock = null
	var dead := false
	var flap := 0.0

class Flock:
	var at := Vector2.ZERO
	var list: Array = []
	var air := false
	var to := Vector2.ZERO
	var t := 0.0
	var leave := false

var host
var flocks: Array = []
var _new_t := 3.0

func clear() -> void: flocks.clear(); _new_t = 3.0

func birds() -> Array:
	var out: Array = []
	for f in flocks: out.append_array(f.list)
	return out

## open ground with nothing standing within r metres
func _landing(x: float, z: float, r := 3.5) -> bool:
	if not host._open(x, z) or WorldData.slope_at(x, z) > 0.25: return false
	return WorldData.query(x - r, z - r, x + r, z + r).is_empty()

func _spot(from: Vector2, lo: float, hi: float) -> Vector2:
	for i in 14:
		var q: Vector2 = from + Vector2.from_angle(host.rng.randf() * TAU) * host.rng.randf_range(lo, hi)
		if _landing(q.x, q.y): return q
	return Vector2.INF

func spawn_flock(x: float, z: float, n := 0) -> Flock:
	var f := Flock.new(); f.at = Vector2(x, z)
	for i in (n if n > 0 else host.rng.randi_range(3, 6)):
		var c := Crow.new(); c.flock = f; c.scale = host.rng.randf_range(0.94, 1.1)
		var q: Vector2 = Vector2(x, z) + Vector2.from_angle(i * 2.4) * (0.4 + i * 0.35)
		if not _landing(q.x, q.y, 0.4): continue
		c.pos = Vector3(q.x, WorldData.height_at(q.x, q.y), q.y); c.yaw = host.rng.randf() * TAU; c.wait = host.rng.randf_range(0.5, 4.0)
		c.body = host.bodies.add("crow", {"scale": c.scale, "bright": host.rng.randf_range(0.9, 1.15)})
		c.body.phase = host.rng.randf(); f.list.append(c); _draw(c)
	if not f.list.is_empty(): flocks.append(f)
	return f

func _drop(f: Flock) -> void:
	for c in f.list: host.bodies.remove(c.body)
	flocks.erase(f)

func scare(at: Vector3, r: float) -> void:
	for f in flocks:
		if not f.air and Vector2(at.x, at.z).distance_to(f.at) < r: _lift(f, at)

func _lift(f: Flock, from: Vector3) -> void:
	f.air = true; f.t = 0.0
	var here := f.at; var p := Vector2(from.x, from.z)
	f.leave = host.rng.randf() < 0.35
	var best := Vector2.INF; var bs := -1.0
	for i in 5:
		var q := _spot(here, 45.0, 110.0)
		if q == Vector2.INF: continue
		var s := q.distance_to(p) + (q - here).normalized().dot((here - p).normalized()) * 40.0
		if s > bs: bs = s; best = q
	f.to = best if best != Vector2.INF else here + (here - p).normalized() * 200.0
	if best == Vector2.INF: f.leave = true
	for c in f.list: c.delay = host.rng.randf_range(0.0, 0.55)
	Sfx.play("amb_bird", {"pos": Vector3(here.x, WorldData.height_at(here.x, here.y) + 1.0, here.y), "pitch": 0.62, "volume": 0.8})
	for i in 2: Sfx.play("swing", {"pos": Vector3(here.x, WorldData.height_at(here.x, here.y) + 0.6, here.y), "pitch": 1.7 + i * 0.2, "volume": 0.35})

func tick(dt: float, P: Vector3, noise: float) -> void:
	var p2 := Vector2(P.x, P.z)
	_new_t -= dt
	if _new_t <= 0.0:
		_new_t = host.rng.randf_range(6.0, 14.0)
		if flocks.size() < MAX_FLOCKS and host._night < 0.7:
			var q := _spot(p2, 40.0, 95.0)
			for a in host.list:        # a carcass draws them
				if a.dead and a.pos.distance_to(P) > 28.0 and a.pos.distance_to(P) < 120.0 and host.rng.randf() < 0.6:
					var c := _spot(Vector2(a.pos.x, a.pos.z), 1.2, 3.0)
					if c != Vector2.INF: q = c
			if q != Vector2.INF: spawn_flock(q.x, q.y)
	for i in range(flocks.size() - 1, -1, -1):
		var f: Flock = flocks[i]; f.t += dt
		var d := f.at.distance_to(p2)
		if f.list.is_empty() or (d > FAR and not f.air) or (f.air and f.leave and f.t > 8.0 and _all_far(f, P)): _drop(f); continue
		if not f.air:
			var near := 8.0 + (4.0 if noise > 6.0 else 0.0) + (3.0 if noise > 11.0 else 0.0)
			if not host.debug_calm and (d < near + 2.0 and _any_near(f, P, near) or noise > 25.0 and d < noise): _lift(f, P)
			elif host._frame % 23 == i and host.game.zombies != null:
				var z = host.game.zombies.nearest(Vector3(f.at.x, WorldData.height_at(f.at.x, f.at.y), f.at.y), 5.5)
				if z != null: _lift(f, z.pos)
		for c in f.list: _crow(f, c, dt, P)
		if f.air and not f.leave:
			var down := true
			for c in f.list: down = down and c.state == "ground"
			if down and f.t > 2.0: f.air = false; f.at = f.to

func _any_near(f: Flock, P: Vector3, r: float) -> bool:
	for c in f.list:
		if c.pos.distance_squared_to(P) < r * r: return true
	return false

func _all_far(f: Flock, P: Vector3) -> bool:
	for c in f.list:
		if c.pos.distance_to(P) < 130.0: return false
	return true

## the clearest way up: few trunks and no walls on the first stretch
func _way_up(c: Crow, want: float) -> float:
	var near := WorldData.query(c.pos.x - 16, c.pos.z - 16, c.pos.x + 16, c.pos.z + 16)
	var by := want; var bs := 1e9
	for i in 13:
		var y: float = want + (i + 1) / 2 * 0.42 * (1.0 if i % 2 == 0 else -1.0); var s := absf(angle_difference(y, want)) * 1.5
		var d := Vector2(sin(y), cos(y))
		for o in near:
			var q := Vector2(o.x, o.z) if o is WorldData.Circle else Vector2(clampf(c.pos.x, o.min.x, o.max.x), clampf(c.pos.z, o.min.z, o.max.z))
			var r: float = o.r if o is WorldData.Circle else 0.4
			var to := q - Vector2(c.pos.x, c.pos.z); var al := to.dot(d)
			if al < -0.2 or al > 15.0: continue
			var off := absf(to.x * d.y - to.y * d.x)
			if off < r + 1.4: s += (r + 1.6 - off) * (1.6 - al * 0.08) * 3.0
		if s < bs: bs = s; by = y
	return by

func _crow(f: Flock, c: Crow, dt: float, P: Vector3) -> void:
	var B = host.bodies; c.t += dt
	if c.dead:
		if c.pos.y > WorldData.height_at(c.pos.x, c.pos.z) + 0.02:
			c.vel.y -= 9.8 * dt; c.pos += c.vel * dt
			c.pos.y = maxf(c.pos.y, WorldData.height_at(c.pos.x, c.pos.z))
		B.step(c.body, dt, 0.0); c.pitch = 0.0; _draw(c)
		if c.t > 40.0: B.remove(c.body); f.list.erase(c)
		return
	var moved := 0.0
	match c.state:
		"ground":
			if f.air and f.t > c.delay and f.t < 3.0 and c.t > 0.0:
				c.state = "up"; c.t = 0.0; c.wait = _way_up(c, atan2(f.to.x - c.pos.x, f.to.y - c.pos.z) + host.rng.randf_range(-0.3, 0.3))
				B.play(c.body, "flare", 0.10); return
			c.wait -= dt
			var to := c.goal - Vector2(c.pos.x, c.pos.z)
			if c.body.clip in ["walk", "hop"]:
				var hop: bool = c.body.clip == "hop"; var ty := atan2(to.x, to.y); var e := angle_difference(c.yaw, ty)
				c.yaw += clampf(e * 8.0, -6.0, 6.0) * dt
				var sp := (0.75 if hop else 0.32) * (1.0 if absf(e) < 0.8 else 0.3)
				if hop and c.body.phase > 0.5: sp *= 0.05
				var n := c.pos + Vector3(sin(c.yaw), 0, cos(c.yaw)) * sp * dt
				if host._open(n.x, n.z) and WorldData.query(n.x - 0.16, n.z - 0.16, n.x + 0.16, n.z + 0.16).is_empty(): c.pos = Vector3(n.x, WorldData.height_at(n.x, n.z), n.z); moved = sp * dt
				else: c.wait = 0.0
				if hop: moved = 0.0; c.body.phase = fposmod(c.body.phase + dt / 0.42, 1.0)
				if to.length() < 0.12 or c.wait <= 0.0: B.play(c.body, "peck", 0.15); c.wait = host.rng.randf_range(2.0, 5.0)
			elif c.wait <= 0.0:
				var r: float = host.rng.randf()
				if r < 0.45:
					c.goal = f.at + Vector2.from_angle(host.rng.randf() * TAU) * host.rng.randf_range(0.3, 2.6); c.wait = 4.0
					B.play(c.body, "walk" if host.rng.randf() < 0.6 else "hop", 0.12)
				elif r < 0.6: B.play(c.body, "caw", 0.12, 1.0, true); c.wait = 1.7
				else: B.play(c.body, "peck" if r < 0.85 else "idle", 0.2); c.wait = host.rng.randf_range(2.0, 6.0)
			c.pitch = lerpf(c.pitch, 0.0, minf(1.0, dt * 8.0)); c.roll = 0.0
		"up":
			var y := c.wait; c.yaw += clampf(angle_difference(c.yaw, y) * 7.0, -7.0, 7.0) * dt
			var k := minf(1.0, c.t / 0.8)
			c.vel = c.vel.lerp(Vector3(sin(c.yaw) * lerpf(1.5, 6.5, k), lerpf(3.2, 5.2, k), cos(c.yaw) * lerpf(1.5, 6.5, k)), minf(1.0, dt * 6.0))
			_fly(c, dt)
			if c.t > 0.35: B.play(c.body, "fly", 0.2, 1.25)
			if c.pos.y > WorldData.height_at(c.pos.x, c.pos.z) + 17.0: c.state = "cruise"; c.t = 0.0; c.flap = host.rng.randf_range(1.5, 4.0)
		"cruise":
			var to2 := f.to - Vector2(c.pos.x, c.pos.z); var dist := to2.length(); var hd := atan2(to2.x, to2.y) + sin(c.t * 0.9 + c.scale * 40.0) * 0.18
			var turn := clampf(angle_difference(c.yaw, hd) * 2.0, -1.4, 1.4); c.yaw += turn * dt; c.roll = lerpf(c.roll, -turn * 0.45, minf(1.0, dt * 3.0))
			var h := WorldData.height_at(c.pos.x, c.pos.z) + 20.0 + sin(c.scale * 90.0) * 3.0
			c.vel = c.vel.lerp(Vector3(sin(c.yaw) * 10.0, clampf(h - c.pos.y, -3.0, 3.0), cos(c.yaw) * 10.0), minf(1.0, dt * 2.0)); _fly(c, dt)
			c.flap -= dt
			if c.flap <= 0.0: c.flap = host.rng.randf_range(1.2, 3.5); B.play(c.body, "glide" if c.body.clip == "fly" else "fly", 0.25)
			if f.leave:
				if dist < 25.0: f.to += to2.normalized() * 120.0
			elif dist < 16.0: c.state = "land"; c.t = 0.0; c.goal = f.to + Vector2.from_angle(c.scale * 60.0) * host.rng.randf_range(0.3, 2.2)
			elif c.t > 40.0: f.leave = true
		"land":
			var g := Vector3(c.goal.x, WorldData.height_at(c.goal.x, c.goal.y), c.goal.y); var d3 := g - c.pos; var fl := Vector2(d3.x, d3.z).length(); var up := -d3.y
			if not _landing(c.goal.x, c.goal.y, 0.3): c.goal = f.to; if c.t > 12.0: f.leave = true; c.state = "cruise"; return
			var hy := atan2(d3.x, d3.z)
			if fl > 0.3: c.yaw += clampf(angle_difference(c.yaw, hy) * 4.0, -3.0, 3.0) * dt
			c.roll = lerpf(c.roll, 0.0, minf(1.0, dt * 4.0))
			# down in a steep glide over the clear ground, wings back at the last moment
			var fwd := clampf(fl * 1.1, 0.0, 6.0) if absf(angle_difference(c.yaw, hy)) < 1.2 else 1.5
			c.vel = c.vel.lerp(Vector3(d3.x / maxf(fl, 0.01) * fwd, -clampf(up * 0.9, 0.7, 6.0), d3.z / maxf(fl, 0.01) * fwd), minf(1.0, dt * 3.5)); _fly(c, dt)
			B.play(c.body, "flare" if up < 2.6 else "glide", 0.25)
			if up < 0.06 or c.pos.y <= WorldData.height_at(c.pos.x, c.pos.z) + 0.03:
				c.pos.y = WorldData.height_at(c.pos.x, c.pos.z); c.state = "ground"; c.t = 0.0; c.vel = Vector3.ZERO; c.wait = 1.0; c.goal = Vector2(c.pos.x, c.pos.z); B.play(c.body, "idle", 0.18)
	B.step(c.body, dt, moved)
	if c.pos.distance_squared_to(P) < 32400.0: _draw(c)
	elif c.body.shown: B.hide_body(c.body)

func _fly(c: Crow, dt: float) -> void:
	c.pos += c.vel * dt
	c.pos.y = maxf(c.pos.y, WorldData.height_at(c.pos.x, c.pos.z))
	var fl := Vector2(c.vel.x, c.vel.z).length()
	c.pitch = lerpf(c.pitch, clampf(atan2(c.vel.y, maxf(fl, 1.0)), -0.7, 0.6) * 0.7, minf(1.0, dt * 5.0))

func _draw(c: Crow) -> void:
	if c.state == "ground" and not c.dead and absf(c.pitch) < 0.02:
		host.bodies.place(c.body, c.pos, c.yaw); return
	var b := Basis(Vector3.UP, c.yaw) * Basis(Vector3.RIGHT, -c.pitch) * Basis(Vector3.BACK, c.roll)
	host.bodies.place_xf(c.body, Transform3D(b * Basis.from_scale(Vector3.ONE * c.scale), c.pos))

func shot(eye: Vector3, dir: Vector3, max_t: float) -> Dictionary:
	var best: Crow = null; var bt := max_t
	for f in flocks:
		for c in f.list:
			if c.dead: continue
			var m: Vector3 = c.pos + Vector3(0, 0.17, 0); var t: float = host._ray_capsule(eye, dir, m, m + Vector3(0, 0.01, 0), 0.17)
			if t < bt: bt = t; best = c
	if best == null: return {}
	var k := best
	return {"t": bt, "hit": func(_dmg: float, d: Vector3) -> bool:
		k.dead = true; k.t = 0.0; k.vel = k.vel * 0.5 + d * 1.5; k.roll = 0.0
		host.bodies.play(k.body, "die", 0.1, 1.0, true); host.game.fx.blood(k.pos + Vector3(0, 0.15, 0), d)
		if not k.flock.air: _lift(k.flock, host._P)
		return true}
