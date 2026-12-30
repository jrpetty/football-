extends RefCounted
## One car: what it is (fuel, condition, keys…) and how it drives. The body is a rectangle in plan that is swept
## through WorldData in steps no longer than 0.16 m; it is pushed out of whatever it touches, loses the speed it
## had into it, turns a little about the corner that struck, and goes back to where it was if there is no room —
## so it never ends a frame inside a wall, a trunk or another car, and never on top of one.
## f = forward (sin yaw, cos yaw), l = the car's left (cos yaw, -sin yaw); positions are the ground under the middle.

const G := 9.8
const STEP := 0.16
const Parts := preload("res://scripts/veh_parts.gd")
const MAX_SPEED := {"sedan": 26.0, "hatchback": 24.0, "pickup": 24.0, "van": 20.0, "police": 30.0, "wreck": 0.0}
## the solid part: half width, rear and front, roof height, height of the hood (and boot), the cabin's rear and front
const HULLS := {
	"sedan": {"hw": 0.92, "z0": -2.41, "z1": 2.47, "h": 1.47, "low": 0.98, "c0": -1.75, "c1": 0.95, "acc": 7.4, "mass": 1.0, "eye": Vector3(0.3, 1.2, -0.17)},
	"hatchback": {"hw": 0.89, "z0": -2.14, "z1": 2.17, "h": 1.51, "low": 0.98, "c0": -2.14, "c1": 0.92, "acc": 7.0, "mass": 0.9, "eye": Vector3(0.29, 1.21, -0.17)},
	"pickup": {"hw": 1.0, "z0": -2.77, "z1": 2.82, "h": 1.88, "low": 1.18, "c0": -0.72, "c1": 1.1, "acc": 7.2, "mass": 1.35, "eye": Vector3(0.36, 1.55, 0.02)},
	"van": {"hw": 1.03, "z0": -2.76, "z1": 2.77, "h": 2.09, "low": 1.3, "c0": -2.76, "c1": 1.75, "acc": 5.8, "mass": 1.5, "eye": Vector3(0.45, 1.58, 0.92)},
	"police": {"hw": 0.92, "z0": -2.41, "z1": 2.49, "h": 1.6, "low": 0.98, "c0": -1.75, "c1": 0.95, "acc": 8.2, "mass": 1.05, "eye": Vector3(0.3, 1.2, -0.17)},
	"wreck": {"hw": 0.92, "z0": -2.41, "z1": 2.47, "h": 1.35, "low": 0.95, "c0": -1.75, "c1": 0.95, "acc": 0.0, "mass": 1.0, "eye": Vector3(0.3, 1.2, -0.17)},
}
## what is under the wheels: grip, rolling resistance, share of the top speed
const SURFACES := {"road": [1.0, 0.35, 1.0], "dirt": [0.78, 0.8, 0.8], "grass": [0.64, 1.3, 0.58], "mud": [0.44, 2.2, 0.42]}

var id := 0                          # index in the town's list of cars
var variant := "sedan"
var hull: Dictionary
var fuel := 0.3
var condition := 60.0
var keys := false
var hotwired := false
var radio := {"on": false, "freq": 98.5, "vol": 0.85}
var parts = Parts.new()               # battery, tires, lamps, panes… (veh_parts.gd)
var started := false                 # the engine is running
var glass: float:                    # what keeps their hands out (the weakest pane in front and beside the seats)
	get: return parts.shell()
	set(v): parts.set_shell(v)
var own := false                     # drawn as itself, not as part of the street: opened, or something is off it
var moved := false                   # it has been driven: drawn as itself, not as part of the street
var ref: Dictionary = {}             # what its colliders point at (kind = "vehicle")
var container = null
var home := {}                       # as the town left it
var boxes: Array = []                # its colliders while it stands
var cells: PackedInt32Array = PackedInt32Array()
var model = null
var entry := -1

var pos := Vector3.ZERO
var yaw := 0.0
var vel := Vector2.ZERO              # over the ground, x and z
var yaw_v := 0.0
var steer := 0.0
var speed := 0.0                     # along f
var slide := 0.0                     # along l
var vy := 0.0
var airborne := false
var pitch := 0.0
var roll := 0.0
var surface := "road"
var skid := 0.0                      # 0 rolling … 1 sliding
var spin_f := 0.0
var spin_r := 0.0
var rpm := 0.2
var gear := 1
# springs
var heave := 0.0
var heave_v := 0.0
var body_pitch := 0.0
var body_pitch_v := 0.0
var body_roll := 0.0
var body_roll_v := 0.0
var shudder := 0.0
var wheel_y := PackedFloat32Array([0, 0, 0, 0])
var throttle := 0.0
var braking := false

# what it struck this frame: speed into it, what it was, where
var impact := 0.0
var hit_ref = null
var hit_box = null
var hit_at := Vector3.ZERO
var hit_n := Vector2.ZERO
var stopped_by := ""

# what stands near: boxes [x0, z0, x1, z1, y0, y1, kind], trunks and posts [x, z, r, y0, y1, kind].
# kind 1 = stands well above the ground it is on: in the way however the car is tilted (unless it sails over it);
# 2 = a floor or a foundation: in the way unless its top is level with the ground the car is on; 0 = low
var _nb := PackedFloat32Array()
var _nb_o: Array = []
var _nc := PackedFloat32Array()
var _nc_o: Array = []
var _near := Vector2(1e9, 1e9)
var _near_v := -1
var _near_f := -1
var _pn := Vector2.ZERO
var _po = null
var _last_vy := 0.0
var _surf_t := 0.0
## colliders to leave out: called with the collider, true = the car may break through it at this speed
var breaks := Callable()

func f() -> Vector3: return Vector3(sin(yaw), 0, cos(yaw))
func l() -> Vector3: return Vector3(cos(yaw), 0, -sin(yaw))
func hl() -> float: return (hull.z1 - hull.z0) * 0.5
func zc() -> float: return (hull.z1 + hull.z0) * 0.5

func setup(v: String) -> void:
	variant = v; hull = HULLS[v]

func wreck() -> bool: return variant == "wreck"
func can_start() -> bool: return (keys or hotwired) and fuel > 0.0 and condition > 0.0 and not wreck() and parts.why() == ""
func running() -> bool: return started and can_start()

func why_not() -> String:
	if condition <= 0.0: return "The engine is wrecked. It needs a repair kit."
	if keys or hotwired:
		var w: String = parts.why()
		if w != "": return w
	if fuel <= 0.0: return "Out of fuel. Use a gas can beside it."
	return "No keys."

func top_speed() -> float:
	return MAX_SPEED[variant] * (0.55 + 0.45 * condition / 100.0) * parts.top_k

func put(p: Vector3, y: float) -> void:
	pos = p; yaw = wrapf(y, -PI, PI)
	vel = Vector2.ZERO; yaw_v = 0.0; speed = 0.0; slide = 0.0; steer = 0.0; vy = 0.0; airborne = false; skid = 0.0
	heave = 0.0; heave_v = 0.0; body_pitch = 0.0; body_pitch_v = 0.0; body_roll = 0.0; body_roll_v = 0.0; shudder = 0.0
	throttle = 0.0; braking = false; impact = 0.0
	_near = Vector2(1e9, 1e9)
	settle(true)

# ------------------------------------------------------------------ on its wheels
## the lie of the land under the four wheels. `snap` puts the car on it; otherwise it falls to it
func settle(snap := false, dt := 0.0) -> void:
	var w: Dictionary = preload("res://scripts/veh_model.gd").WHEELS[preload("res://scripts/veh_model.gd").base_of(variant)]
	var ff := f(); var ll := l()
	var ht := float(w.track) * 0.5; var zf := float(w.z[0]); var zr := float(w.z[1])
	var fl := WorldData.height_at(pos.x + ff.x * zf + ll.x * ht, pos.z + ff.z * zf + ll.z * ht)
	var fr := WorldData.height_at(pos.x + ff.x * zf - ll.x * ht, pos.z + ff.z * zf - ll.z * ht)
	var rl := WorldData.height_at(pos.x + ff.x * zr + ll.x * ht, pos.z + ff.z * zr + ll.z * ht)
	var rr := WorldData.height_at(pos.x + ff.x * zr - ll.x * ht, pos.z + ff.z * zr - ll.z * ht)
	var front := (fl + fr) * 0.5; var rear := (rl + rr) * 0.5
	var mid := lerpf(rear, front, -zr / (zf - zr))
	# over a crest the belly would dig in: the middle of the car never lies below the ground there
	mid = maxf(mid, WorldData.height_at(pos.x, pos.z) - 0.12)
	var tp := atan2(front - rear, zf - zr); var tr := atan2((fl + rl) - (fr + rr), ht * 4.0)
	if snap:
		pos.y = mid; pitch = tp; roll = tr; vy = 0.0; airborne = false
		wheel_y.fill(0.0)
		_last_vy = 0.0
		return
	var climb := (mid - pos.y) / maxf(dt, 1e-3)
	if pos.y + vy * dt - 0.5 * 16.0 * dt * dt > mid + 0.05 and vy > climb + 0.6 and absf(speed) > 5.0 or airborne and pos.y > mid + 0.02:
		# the ground fell away faster than the car can
		airborne = true
		vy -= 16.0 * dt
		pos.y = maxf(mid, pos.y + vy * dt)
		if pos.y <= mid + 0.001:
			airborne = false
			heave_v += clampf(vy * 0.35, -1.6, 0.0); vy = climb
	else:
		if airborne:
			airborne = false; heave_v += clampf(vy * 0.35, -1.6, 0.0)
		vy = lerpf(vy, clampf(climb, -12.0, 12.0), 1.0 - exp(-dt * 20.0))
		pos.y = mid
	var k := 1.0 - exp(-dt * (2.0 if airborne else 22.0))
	pitch = lerpf(pitch, tp, k); roll = lerpf(roll, tr, k)
	# each wheel finds its own ground within the travel of its spring
	var drop := 0.09 if airborne else 0.0
	wheel_y[0] = clampf(fl - (pos.y + sin(pitch) * zf + sin(roll) * ht), -0.09, 0.09) if not airborne else -drop
	wheel_y[1] = clampf(fr - (pos.y + sin(pitch) * zf - sin(roll) * ht), -0.09, 0.09) if not airborne else -drop
	wheel_y[2] = clampf(rl - (pos.y + sin(pitch) * zr + sin(roll) * ht), -0.09, 0.09) if not airborne else -drop
	wheel_y[3] = clampf(rr - (pos.y + sin(pitch) * zr - sin(roll) * ht), -0.09, 0.09) if not airborne else -drop

# ------------------------------------------------------------------ driving
## one frame. inp: throttle -1…1, steer -1 (right) … 1 (left), brake (the handbrake). `wet` 0…1
func drive(dt: float, thr: float, st: float, hand: bool, wet: float) -> void:
	impact = 0.0; hit_ref = null; hit_box = null; stopped_by = ""
	var n := maxi(1, int(ceil(dt / 0.0175)))
	for _i in n:
		_tick(dt / n, thr, st, hand, wet)

func _tick(dt: float, thr: float, st: float, hand: bool, wet: float) -> void:
	var on := running()
	var S: Array = SURFACES[surface]
	var mu: float = float(S[0]) * (1.0 - (0.22 if surface == "road" else 0.3) * wet) * parts.grip_k
	var top: float = top_speed() * float(S[2])
	var ff := Vector2(sin(yaw), cos(yaw)); var ll := Vector2(cos(yaw), -sin(yaw))
	speed = vel.dot(ff); slide = vel.dot(ll)
	throttle = thr if on else 0.0
	braking = hand or (thr < 0.0 and speed > 0.5) or (thr > 0.0 and speed < -0.5)
	var grip := 0.0 if airborne else mu * G
	# ---- along
	var a := 0.0
	if on and thr > 0.0 and speed >= -0.5:
		a = minf(float(hull.acc) * parts.pull_k * thr * maxf(0.0, 1.0 - pow(maxf(speed, 0.0) / top, 1.6)), grip * 0.85)
	elif on and thr < 0.0 and speed <= 0.5:
		a = -minf(4.2 * -thr * maxf(0.0, 1.0 - -minf(speed, 0.0) / 7.5), grip * 0.75)
	if airborne: a = 0.0
	a -= G * sin(pitch) * (0.0 if airborne else 1.0)
	speed += a * dt
	var drag := float(S[1]) + 0.0016 * speed * speed + (0.9 if thr == 0.0 or not on else 0.0)
	if speed > top: drag += (speed - top) * 1.6
	if thr != 0.0 and signf(thr) != signf(speed) and absf(speed) > 0.5: drag += minf(12.0, grip * 1.05) * parts.brake_k      # the foot brake (it works with the engine off)
	if hand: drag += grip * 0.62
	if not parts.on_wheels(): drag += 60.0             # on its hubs it goes nowhere
	var wd := WorldData.water_depth(pos.x, pos.z)
	if wd > 0.02: drag += wd * 14.0
	if not airborne: speed = move_toward(speed, 0.0, drag * dt)
	if thr == 0.0 and absf(speed) < 0.35 and absf(sin(pitch)) < mu * 0.8: speed = 0.0          # left in gear
	# ---- across: the tyres scrub off sideways speed as far as their grip goes, less with the wheels locked
	var side_grip := grip * (0.42 if hand and absf(speed) > 3.0 else 1.05)
	var want := -slide * (1.0 - exp(-dt * 16.0))
	slide += clampf(want, -side_grip * dt, side_grip * dt)
	# ---- the wheel turns quicker at a crawl than at speed, and less far
	var sp := absf(speed)
	var lock := lerpf(0.6, 0.075, pow(clampf(sp / 28.0, 0.0, 1.0), 0.62))
	steer += clampf(st * lock - steer, -dt * (2.6 if st != 0.0 else 3.6), dt * (2.6 if st != 0.0 else 3.6))
	var wb := float(hull.z1 - hull.z0) * 0.56
	var turn := speed / wb * tan(steer + parts.veer * clampf(sp / 6.0, 0.0, 1.0))
	if hand and sp > 4.0: turn *= 1.7
	var lim := mu * G * (1.75 if hand else 1.12) / maxf(sp, 2.0)
	turn = clampf(turn, -lim, lim)
	if not airborne:
		yaw_v = lerpf(yaw_v, turn, 1.0 - exp(-dt * (5.0 if hand else 9.0)))
	# ---- how hard it is working the tyres
	var sk := clampf((absf(slide) - 0.9) / 2.5, 0.0, 1.0)
	if hand and sp > 2.5: sk = maxf(sk, 0.7)
	if thr < 0.0 and speed > 9.0: sk = maxf(sk, 0.25)
	if airborne: sk = 0.0
	skid = lerpf(skid, sk, 1.0 - exp(-dt * 12.0))
	vel = ff * speed + ll * slide
	_move(dt)
	# ---- springs: it leans out of a turn, sits back under power, dips under the brakes, takes the bumps
	var lat := speed * yaw_v; var lon := a - (drag * signf(speed) if speed != 0.0 and not airborne else 0.0)
	body_roll_v += (-body_roll * 95.0 - body_roll_v * 8.0 + clampf(-lat * 0.0062, -0.085, 0.085) * 95.0) * dt
	body_pitch_v += (-body_pitch * 95.0 - body_pitch_v * 8.0 + clampf(lon * 0.0052, -0.055, 0.05) * 95.0) * dt
	body_roll += body_roll_v * dt; body_pitch += body_pitch_v * dt
	var ay := clampf((vy - _last_vy) / dt, -40.0, 40.0); _last_vy = vy
	heave_v += (-heave * 150.0 - heave_v * 11.0 - ay * 0.35) * dt
	heave = clampf(heave + heave_v * dt, -0.08, 0.08)
	var rough: float = {"road": 0.002, "dirt": 0.006, "grass": 0.009, "mud": 0.007}[surface]
	shudder = (randf() - 0.5) * rough * minf(1.0, sp / 8.0) * 2.0 + (sin(Time.get_ticks_msec() * 0.09) * 0.0012 if on and sp < 1.0 else 0.0)
	var r := 0.33
	spin_f = fposmod(spin_f + speed / r * dt, TAU)
	spin_r = fposmod(spin_r + (0.0 if hand else speed / r + (6.0 * thr if on and sp < 3.0 and surface != "road" else 0.0)) * dt, TAU)
	# ---- the engine: five gears, so that it sounds like one
	var u := clampf(sp / maxf(1.0, MAX_SPEED[variant]), 0.0, 1.0) * 5.0 if speed >= 0.0 else 0.4 * sp / 7.0
	gear = 0 if speed < -0.3 else clampi(int(u) + 1, 1, 5)
	var tgt := (0.18 + 0.12 * absf(throttle)) if sp < 0.4 else 0.3 + 0.55 * (u - floorf(minf(u, 4.999))) + 0.15 * absf(throttle)
	rpm = lerpf(rpm, tgt, 1.0 - exp(-dt * 7.0))
	if on: fuel = maxf(0.0, fuel - dt * (0.00025 + absf(thr) * 0.0011 * (sp / 20.0 + 0.3)))

# ------------------------------------------------------------------ the sweep
func _move(dt: float) -> void:
	var dist := vel.length() * dt; var dy := yaw_v * dt
	var n := maxi(1, int(ceil((dist + absf(dy) * 2.9) / STEP)))
	refresh()
	for _i in n:
		var p0 := pos; var y0 := yaw
		var pen0 := depth()
		pos.x += vel.x * dt / n; pos.z += vel.y * dt / n
		yaw = wrapf(yaw + yaw_v * dt / n, -PI, PI)
		var stop := false
		for _k in 5:
			var d := _deepest()
			if d <= 0.0005:
				break
			if _po != null and breaks.is_valid() and breaks.call(_po, absf(vel.dot(_pn))):
				refresh(true)
				vel *= 0.86; speed *= 0.86
				continue
			pos.x += _pn.x * (d + 0.0005); pos.z += _pn.y * (d + 0.0005)
			_strike(_pn, _po)
		if n > 1 or dist > 0.0 or dy != 0.0:
			# out of the world, or into deep water
			var ff := f()
			for s in [hull.z1, hull.z0]:
				var ex: float = pos.x + ff.x * s; var ez: float = pos.z + ff.z * s
				if not WorldData.in_bounds(ex, ez): stop = true; stopped_by = "edge"
				elif WorldData.water_depth(ex, ez) > 0.6 and WorldData.water_depth(ex, ez) > WorldData.water_depth(p0.x + sin(y0) * s, p0.z + cos(y0) * s): stop = true; stopped_by = "water"
		var pen := depth()
		if stop or (pen > 0.004 and pen > pen0 + 0.0005):
			# no room: it stays where it was
			pos.x = p0.x; pos.z = p0.z; yaw = y0
			if pen > 0.004 and pen > pen0 + 0.0005: impact = maxf(impact, vel.length())
			vel = Vector2.ZERO; yaw_v = 0.0
			break
	settle(false, dt)
	speed = vel.dot(Vector2(sin(yaw), cos(yaw))); slide = vel.dot(Vector2(cos(yaw), -sin(yaw)))

## it ran into something: lose the speed that went into it, scrape along with the rest, swing about the corner
func _strike(nm: Vector2, o) -> void:
	var into := -vel.dot(nm)
	if into <= 0.0:
		return
	var ff := Vector2(sin(yaw), cos(yaw)); var ll := Vector2(cos(yaw), -sin(yaw))
	var af := nm.dot(ff); var al := nm.dot(ll)
	var rc := ff * (0.0 if absf(af) < 0.05 else -signf(af) * hl()) + ll * (0.0 if absf(al) < 0.05 else -signf(al) * float(hull.hw))
	if into > impact:
		impact = into; hit_ref = o.ref if o != null else null; hit_box = o; hit_n = nm
		hit_at = Vector3(pos.x + rc.x, pos.y + 0.6, pos.z + rc.y)
	vel += nm * into * (1.0 + (0.18 if into > 3.0 else 0.0))
	vel -= (vel - nm * vel.dot(nm)) * minf(0.3, into * 0.03)
	yaw_v = clampf(yaw_v + (rc.y * nm.x - rc.x * nm.y) * into * 0.05, -2.2, 2.2)

## how deep the car is in whatever it is deepest in (0 when it stands clear)
func depth() -> float:
	return maxf(0.0, _deepest())

func _deepest() -> float:
	var sy := sin(yaw); var cy := cos(yaw)
	var fx := sy; var fz := cy; var lx := cy; var lz := -sy
	var h_l := hl(); var hw: float = hull.hw; var off := zc()
	var cx := pos.x + fx * off; var cz := pos.z + fz * off
	var ex := absf(fx) * h_l + absf(lx) * hw; var ez := absf(fz) * h_l + absf(lz) * hw       # its extent on the world's axes
	var tp := tan(pitch); var top: float = hull.h
	var best := 0.0
	_po = null
	var i := 0; var k := 0
	while i < _nb.size():
		var x0 := _nb[i]; var z0 := _nb[i + 1]; var x1 := _nb[i + 2]; var z1 := _nb[i + 3]
		var y0 := _nb[i + 4]; var y1 := _nb[i + 5]; var kind := _nb[i + 6]
		i += 7; k += 1
		var bx := (x0 + x1) * 0.5; var bz := (z0 + z1) * 0.5; var hx := (x1 - x0) * 0.5; var hz := (z1 - z0) * 0.5
		var dx := cx - bx; var dz := cz - bz
		var o1 := ex + hx - absf(dx)
		if o1 <= best: continue
		var o2 := ez + hz - absf(dz)
		if o2 <= best: continue
		var along := dx * fx + dz * fz; var across := dx * lx + dz * lz
		var o3 := h_l + absf(fx) * hx + absf(fz) * hz - absf(along)
		if o3 <= best: continue
		var o4 := hw + absf(lx) * hx + absf(lz) * hz - absf(across)
		if o4 <= best: continue
		# low enough to drive over, or high enough to drive under?
		var base := pos.y + clampf(-along + off, -h_l, h_l) * tp
		if y0 >= base + top or ((airborne and y1 <= pos.y - 0.05) if kind == 1.0 else (y1 <= base + (0.05 if kind > 1.5 else 0.3))): continue
		var m := minf(minf(o1, o2), minf(o3, o4))
		best = m; _po = _nb_o[k - 1]
		if m == o1: _pn = Vector2(1.0 if dx >= 0.0 else -1.0, 0.0)
		elif m == o2: _pn = Vector2(0.0, 1.0 if dz >= 0.0 else -1.0)
		elif m == o3: _pn = Vector2(fx, fz) * (1.0 if along >= 0.0 else -1.0)
		else: _pn = Vector2(lx, lz) * (1.0 if across >= 0.0 else -1.0)
	i = 0; k = 0
	while i < _nc.size():
		var x := _nc[i]; var z := _nc[i + 1]; var r := _nc[i + 2]; var c0 := _nc[i + 3]; var c1 := _nc[i + 4]; var kc := _nc[i + 5]
		i += 6; k += 1
		var dx := x - cx; var dz := z - cz
		var a := dx * fx + dz * fz; var b := dx * lx + dz * lz
		if absf(a) >= h_l + r or absf(b) >= hw + r: continue
		var base := pos.y + clampf(a + off, -h_l, h_l) * tp
		if c0 >= base + top or ((airborne and c1 <= pos.y - 0.05) if kc == 1.0 else (c1 <= base + 0.3)): continue
		var qa := clampf(a, -h_l, h_l); var qb := clampf(b, -hw, hw)
		var ra := a - qa; var rb := b - qb
		var d2 := ra * ra + rb * rb
		if d2 >= r * r: continue
		var m := 0.0
		if d2 > 1e-10:
			var d := sqrt(d2); m = r - d
			if m <= best: continue
			_pn = -(Vector2(fx, fz) * ra + Vector2(lx, lz) * rb) / d
		else:
			var pa := h_l - absf(a); var pb := hw - absf(b)
			m = minf(pa, pb) + r
			if m <= best: continue
			_pn = Vector2(fx, fz) * (-1.0 if a >= 0.0 else 1.0) if pa < pb else Vector2(lx, lz) * (-1.0 if b >= 0.0 else 1.0)
		best = m; _po = _nc_o[k - 1]
	return best

## look up what stands near, once per stretch of road
func refresh(force := false) -> void:
	var here := Vector2(pos.x, pos.z)
	if not force and _near_v == WorldData.version and _near_f == WorldData.floors.size() and here.distance_squared_to(_near) < 9.0:
		return
	_near = here; _near_v = WorldData.version; _near_f = WorldData.floors.size()
	_nb.resize(0); _nc.resize(0); _nb_o.clear(); _nc_o.clear()
	const R := 9.5
	for o in WorldData.query(pos.x - R, pos.z - R, pos.x + R, pos.z + R):
		if o is WorldData.Box:
			if boxes.has(o): continue
			_nb.append(o.min.x); _nb.append(o.min.z); _nb.append(o.max.x); _nb.append(o.max.z); _nb.append(o.min.y); _nb.append(o.max.y)
			_nb.append(2.0 if o.tag == "foundation" else (1.0 if o.max.y > WorldData.height_at((o.min.x + o.max.x) * 0.5, (o.min.z + o.max.z) * 0.5) + 0.4 else 0.0))
			_nb_o.append(o)
		else:
			_nc.append(o.x); _nc.append(o.z); _nc.append(o.r); _nc.append(o.y0); _nc.append(o.y1)
			_nc.append(1.0 if o.y1 > WorldData.height_at(o.x, o.z) + 0.4 else 0.0)
			_nc_o.append(o)
	# floors people have laid: a car does not drive up onto them
	for i in range(WorldData._static_floors, WorldData.floors.size()):
		var fl: Array = WorldData.floors[i]
		if fl[2] < pos.x - R or fl[0] > pos.x + R or fl[3] < pos.z - R or fl[1] > pos.z + R: continue
		_nb.append(fl[0]); _nb.append(fl[1]); _nb.append(fl[2]); _nb.append(fl[3]); _nb.append(float(fl[4]) - 0.35); _nb.append(fl[4]); _nb.append(2.0)
		_nb_o.append(null)

# ------------------------------------------------------------------ geometry others ask about
## a point in the car's frame: x to its left, y up, z forward, from the ground under its middle
func to_world(p: Vector3) -> Vector3:
	return Transform3D(Basis(Vector3.UP, yaw) * Basis(Vector3.RIGHT, -pitch) * Basis(Vector3.BACK, roll), pos) * p

## signed distance in plan from a point to the car's sides (negative inside)
func gap(x: float, z: float) -> float:
	var dx := x - pos.x; var dz := z - pos.z
	var a := absf(dx * sin(yaw) + dz * cos(yaw) - zc()) - hl(); var b := absf(dx * cos(yaw) - dz * sin(yaw)) - float(hull.hw)
	if a > 0.0 and b > 0.0: return sqrt(a * a + b * b)
	return maxf(a, b)

## how far along a ray the car is, INF on a miss
func ray(origin: Vector3, dir: Vector3, max_t: float) -> float:
	var o := origin - pos
	var lo := Vector3(o.x * cos(yaw) - o.z * sin(yaw), o.y, o.x * sin(yaw) + o.z * cos(yaw))
	var ld := Vector3(dir.x * cos(yaw) - dir.z * sin(yaw), dir.y, dir.x * sin(yaw) + dir.z * cos(yaw))
	var hw: float = hull.hw + 0.03
	var t0 := 0.0; var t1 := max_t
	var mn := Vector3(-hw, -0.4, hull.z0); var mx := Vector3(hw, float(hull.h) + 0.1, hull.z1)
	for a in 3:
		if absf(ld[a]) < 1e-9:
			if lo[a] < mn[a] or lo[a] > mx[a]: return INF
			continue
		var u := (mn[a] - lo[a]) / ld[a]; var v := (mx[a] - lo[a]) / ld[a]
		t0 = maxf(t0, minf(u, v)); t1 = minf(t1, maxf(u, v))
		if t0 > t1: return INF
	return t0

## The car standing still as a row of upright boxes [min, max] on the world's axes, thin enough to follow it at
## any angle. They hold the whole of it; the hood and the boot are lower than the cabin.
func bands() -> Array:
	var sy := sin(yaw); var cy := cos(yaw)
	var h_l := hl(); var hw: float = hull.hw; var off := zc()
	var corners: Array = []
	for s in [[1, 1], [1, -1], [-1, -1], [-1, 1]]:
		corners.append(Vector2(pos.x + sy * (off + s[0] * h_l) + cy * s[1] * hw, pos.z + cy * (off + s[0] * h_l) - sy * s[1] * hw))
	# slice across whichever world axis the car lies along
	var along_z := absf(cy) >= absf(sy)
	var lo := INF; var hi := -INF
	for c in corners:
		var v: float = c.y if along_z else c.x
		lo = minf(lo, v); hi = maxf(hi, v)
	var slant := minf(absf(sy), absf(cy)) / maxf(absf(sy), absf(cy))
	var th := clampf(0.11 / maxf(slant, 0.001), 0.3, 1.2)
	# (thinner toward the two ends, where the outline comes to a corner)
	var tip := minf(hw * 2.0 * minf(absf(sy), absf(cy)), (hi - lo) * 0.45)
	var cuts: Array = [lo]
	for part in [[lo, lo + tip, minf(th, 0.2)], [lo + tip, hi - tip, th], [hi - tip, hi, minf(th, 0.2)]]:
		var m := int(ceil((part[1] - part[0]) / part[2] - 0.001))
		for i in m: cuts.append(lerpf(part[0], part[1], float(i + 1) / m))
	var out: Array = []
	for i in cuts.size() - 1:
		var a: float = cuts[i]; var b: float = cuts[i + 1]
		# how far the outline reaches sideways anywhere in this slice
		var u0 := INF; var u1 := -INF
		for k in 4:
			var p: Vector2 = corners[k]; var q: Vector2 = corners[(k + 1) % 4]
			var pv := p.y if along_z else p.x; var qv := q.y if along_z else q.x
			var pu := p.x if along_z else p.y; var qu := q.x if along_z else q.y
			if maxf(pv, qv) < a or minf(pv, qv) > b: continue
			var t0 := 0.0; var t1 := 1.0
			if absf(qv - pv) > 1e-6:
				t0 = clampf((a - pv) / (qv - pv), 0.0, 1.0); t1 = clampf((b - pv) / (qv - pv), 0.0, 1.0)
			for t in [t0, t1]:
				var uu := lerpf(pu, qu, t)
				u0 = minf(u0, uu); u1 = maxf(u1, uu)
		if u1 <= u0: continue
		# its place along the car says how tall it is and how high the ground lies there
		var mu := (u0 + u1) * 0.5; var mv := (a + b) * 0.5
		var mx := mu if along_z else mv; var mz := mv if along_z else mu
		var z := (mx - pos.x) * sy + (mz - pos.z) * cy
		var y := pos.y + z * tan(pitch)
		var top := y + (float(hull.h) if z > float(hull.c0) - th * 0.5 and z < float(hull.c1) + th * 0.5 else float(hull.low))
		if along_z: out.append([Vector3(u0, y - 0.6, a), Vector3(u1, top, b)])
		else: out.append([Vector3(a, y - 0.6, u0), Vector3(b, top, u1)])
	return out
