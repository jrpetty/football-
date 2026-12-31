extends RefCounted
## How things are swung: every blow is a path that the grip and the shaft follow, in the space of the view (x right,
## y up, -z ahead). viewmodel.gd plays them; game.gd picks one and lands the blow at HIT.
##
## A key: [when (0..1 of the blow), where the grip is, which way the shaft points, which way its face looks]. The face is
## the edge of an axe, the beak of a pickaxe, the knuckles of the hands: it leads into the blow, so that a blade cuts and
## does not slap. Before the first key it comes from wherever it was, after the last it goes home (or straight on into
## the next blow while the button is held).
##
## lean: how the head goes along with it (pitch, yaw, roll).  twist: how far the shoulders turn.  next: what follows it.

const HIT := 0.42                      # when it lands: the same for all of them, game.gd counts on it

const MOVES := {
	# two hands, flat, from the right shoulder across
	"sweep": {"next": "back", "lean": Vector3(-0.012, 0.050, 0.030), "keys": [
		[0.14, Vector3(0.250, -0.170, -0.330), Vector3(0.62, 0.77, 0.10), Vector3(-0.55, 0.35, -0.75)],
		[0.29, Vector3(0.275, -0.120, -0.265), Vector3(0.74, 0.50, 0.46), Vector3(-0.40, 0.10, -0.90)],
		[0.36, Vector3(0.250, -0.130, -0.350), Vector3(0.88, 0.36, -0.30), Vector3(-0.40, 0.05, -0.90)],
		[HIT, Vector3(0.150, -0.145, -0.430), Vector3(-0.17, 0.24, -0.95), Vector3(-0.97, -0.05, 0.10)],
		[0.48, Vector3(0.010, -0.170, -0.400), Vector3(-0.90, 0.08, -0.42), Vector3(-0.42, -0.10, 0.90)],
		[0.56, Vector3(-0.075, -0.190, -0.335), Vector3(-0.93, 0.02, 0.36), Vector3(0.30, -0.10, 0.95)],
		[0.64, Vector3(-0.070, -0.220, -0.320), Vector3(-0.86, 0.36, 0.36), Vector3(0.30, 0.00, 0.95)]]},
	# and back again from the left
	"back": {"next": "chop", "lean": Vector3(-0.010, -0.050, -0.030), "keys": [
		[0.14, Vector3(-0.030, -0.180, -0.340), Vector3(-0.74, 0.66, 0.08), Vector3(0.45, 0.30, -0.80)],
		[0.29, Vector3(-0.075, -0.130, -0.300), Vector3(-0.80, 0.42, 0.42), Vector3(0.35, 0.10, -0.92)],
		[0.36, Vector3(-0.045, -0.135, -0.370), Vector3(-0.90, 0.32, -0.28), Vector3(0.35, 0.05, -0.93)],
		[HIT, Vector3(0.060, -0.150, -0.430), Vector3(0.02, 0.23, -0.97), Vector3(0.98, -0.05, 0.05)],
		[0.48, Vector3(0.185, -0.170, -0.395), Vector3(0.86, 0.10, -0.50), Vector3(0.48, -0.10, 0.87)],
		[0.56, Vector3(0.265, -0.190, -0.320), Vector3(0.95, 0.06, 0.30), Vector3(-0.28, -0.10, 0.95)],
		[0.64, Vector3(0.265, -0.210, -0.320), Vector3(0.82, 0.48, 0.30), Vector3(-0.30, 0.00, 0.95)]]},
	# two hands, from over the right shoulder down across the body
	"chop": {"next": "sweep", "lean": Vector3(-0.050, 0.022, 0.022), "slide": 0.20, "keys": [
		[0.14, Vector3(0.215, -0.105, -0.330), Vector3(0.38, 0.92, 0.06), Vector3(-0.25, 0.10, -0.96)],
		[0.29, Vector3(0.215, 0.025, -0.270), Vector3(0.42, 0.62, 0.66), Vector3(-0.20, 0.72, -0.66)],
		[0.36, Vector3(0.200, 0.015, -0.370), Vector3(0.40, 0.90, -0.18), Vector3(-0.25, -0.08, -0.96)],
		[HIT, Vector3(0.130, -0.125, -0.440), Vector3(-0.10, 0.24, -0.96), Vector3(-0.42, -0.88, -0.18)],
		[0.48, Vector3(0.050, -0.255, -0.400), Vector3(-0.42, -0.42, -0.80), Vector3(-0.45, -0.68, 0.58)],
		[0.55, Vector3(0.015, -0.270, -0.370), Vector3(-0.58, -0.52, -0.62), Vector3(-0.42, -0.36, 0.83)],
		[0.61, Vector3(0.020, -0.270, -0.370), Vector3(-0.60, -0.42, -0.68), Vector3(-0.42, -0.40, 0.81)]]},
	# the whole weight of it, straight up and straight down
	"slam": {"next": "slam", "lean": Vector3(-0.085, 0.004, 0.012), "slide": 0.30, "keys": [
		[0.13, Vector3(0.190, -0.190, -0.340), Vector3(0.36, 0.86, -0.36), Vector3(-0.10, -0.35, -0.93)],
		[0.25, Vector3(0.150, 0.015, -0.310), Vector3(0.22, 0.90, 0.36), Vector3(-0.05, 0.38, -0.92)],
		[0.33, Vector3(0.130, 0.065, -0.270), Vector3(0.14, 0.60, 0.78), Vector3(-0.03, 0.80, -0.60)],
		[0.38, Vector3(0.115, 0.045, -0.360), Vector3(0.08, 0.99, -0.10), Vector3(-0.05, -0.10, -0.99)],
		[HIT, Vector3(0.090, -0.125, -0.440), Vector3(-0.05, 0.22, -0.97), Vector3(-0.08, -0.97, -0.22)],
		[0.465, Vector3(0.070, -0.285, -0.410), Vector3(-0.10, -0.52, -0.85), Vector3(-0.08, -0.84, 0.53)],
		[0.60, Vector3(0.065, -0.320, -0.385), Vector3(-0.11, -0.60, -0.79), Vector3(-0.08, -0.78, 0.61)]]},
	# one hand, slashing down from the right
	"slash": {"next": "slash_back", "lean": Vector3(-0.024, 0.034, 0.020), "keys": [
		[0.14, Vector3(0.265, -0.120, -0.360), Vector3(0.52, 0.85, 0.06), Vector3(-0.45, 0.20, -0.87)],
		[0.29, Vector3(0.290, -0.005, -0.300), Vector3(0.58, 0.58, 0.57), Vector3(-0.30, 0.78, -0.55)],
		[0.36, Vector3(0.265, -0.025, -0.410), Vector3(0.72, 0.64, -0.26), Vector3(-0.38, 0.05, -0.92)],
		[HIT, Vector3(0.140, -0.130, -0.490), Vector3(-0.16, 0.22, -0.96), Vector3(-0.72, -0.68, -0.05)],
		[0.48, Vector3(0.000, -0.235, -0.440), Vector3(-0.76, -0.30, -0.58), Vector3(-0.50, -0.42, 0.76)],
		[0.56, Vector3(-0.075, -0.255, -0.380), Vector3(-0.88, -0.46, 0.06), Vector3(-0.05, -0.05, 0.99)],
		[0.64, Vector3(-0.060, -0.250, -0.375), Vector3(-0.92, -0.18, 0.10), Vector3(0.05, 0.10, 0.99)]]},
	"slash_back": {"next": "slash", "lean": Vector3(0.014, -0.036, -0.022), "keys": [
		[0.14, Vector3(-0.020, -0.205, -0.370), Vector3(-0.82, 0.52, 0.10), Vector3(0.40, 0.40, -0.82)],
		[0.29, Vector3(-0.055, -0.155, -0.335), Vector3(-0.86, 0.34, 0.38), Vector3(0.35, 0.15, -0.92)],
		[0.36, Vector3(-0.015, -0.155, -0.430), Vector3(-0.90, 0.22, -0.32), Vector3(0.34, 0.05, -0.94)],
		[HIT, Vector3(0.090, -0.140, -0.490), Vector3(0.00, 0.20, -0.98), Vector3(0.97, 0.12, 0.05)],
		[0.48, Vector3(0.215, -0.130, -0.440), Vector3(0.86, 0.22, -0.46), Vector3(0.44, 0.10, 0.89)],
		[0.56, Vector3(0.300, -0.140, -0.360), Vector3(0.92, 0.32, 0.22), Vector3(-0.25, -0.05, 0.97)],
		[0.64, Vector3(0.295, -0.175, -0.355), Vector3(0.74, 0.62, 0.24), Vector3(-0.30, 0.05, 0.95)]]},
	# one hand, straight down: a hammer
	"knock": {"next": "slash", "lean": Vector3(-0.040, 0.010, 0.010), "keys": [
		[0.14, Vector3(0.240, -0.115, -0.370), Vector3(0.26, 0.96, 0.04), Vector3(-0.15, 0.10, -0.98)],
		[0.29, Vector3(0.230, 0.035, -0.310), Vector3(0.22, 0.60, 0.77), Vector3(-0.10, 0.80, -0.59)],
		[0.36, Vector3(0.200, 0.035, -0.420), Vector3(0.16, 0.98, -0.10), Vector3(-0.15, -0.10, -0.98)],
		[HIT, Vector3(0.130, -0.105, -0.500), Vector3(-0.10, 0.30, -0.95), Vector3(-0.15, -0.94, -0.30)],
		[0.48, Vector3(0.085, -0.250, -0.460), Vector3(-0.22, -0.42, -0.88), Vector3(-0.15, -0.88, 0.45)],
		[0.60, Vector3(0.075, -0.295, -0.420), Vector3(-0.26, -0.52, -0.81), Vector3(-0.15, -0.82, 0.55)]]},
	# a short blade, point first
	"stab": {"next": "slice", "lean": Vector3(-0.018, 0.014, 0.010), "keys": [
		[0.14, Vector3(0.235, -0.215, -0.330), Vector3(0.02, 0.50, -0.86), Vector3(-0.15, -0.85, -0.50)],
		[0.29, Vector3(0.245, -0.175, -0.225), Vector3(-0.10, 0.22, -0.97), Vector3(-0.15, -0.96, -0.20)],
		[HIT, Vector3(0.080, -0.125, -0.520), Vector3(-0.12, 0.12, -0.98), Vector3(-0.30, -0.94, -0.08)],
		[0.50, Vector3(0.075, -0.125, -0.525), Vector3(-0.12, 0.12, -0.98), Vector3(-0.45, -0.88, -0.05)],
		[0.62, Vector3(0.170, -0.205, -0.370), Vector3(-0.05, 0.36, -0.93), Vector3(-0.20, -0.92, -0.35)]]},
	"slice": {"next": "stab", "lean": Vector3(-0.010, 0.026, 0.014), "keys": [
		[0.14, Vector3(0.265, -0.150, -0.360), Vector3(0.40, 0.80, -0.44), Vector3(-0.60, -0.15, -0.79)],
		[0.29, Vector3(0.300, -0.090, -0.330), Vector3(0.68, 0.70, 0.10), Vector3(-0.50, 0.40, -0.77)],
		[0.36, Vector3(0.250, -0.095, -0.430), Vector3(0.48, 0.52, -0.70), Vector3(-0.70, -0.20, -0.65)],
		[HIT, Vector3(0.120, -0.135, -0.500), Vector3(-0.22, 0.30, -0.93), Vector3(-0.90, -0.42, 0.08)],
		[0.49, Vector3(-0.030, -0.210, -0.440), Vector3(-0.80, -0.04, -0.60), Vector3(-0.55, -0.40, 0.73)],
		[0.60, Vector3(-0.070, -0.245, -0.380), Vector3(-0.92, 0.02, -0.38), Vector3(-0.36, -0.25, 0.90)]]},
	# a spear: from the hip to arm's length and back
	"thrust": {"next": "thrust", "lean": Vector3(-0.022, 0.010, 0.006), "keys": [
		[0.14, Vector3(0.205, -0.260, -0.250), Vector3(-0.16, 0.16, -0.97), Vector3(0.0, -0.98, -0.16)],
		[0.29, Vector3(0.215, -0.245, -0.120), Vector3(-0.17, 0.17, -0.97), Vector3(0.0, -0.98, -0.17)],
		[HIT, Vector3(0.120, -0.185, -0.500), Vector3(-0.115, 0.150, -0.98), Vector3(0.0, -0.98, -0.15)],
		[0.50, Vector3(0.118, -0.185, -0.505), Vector3(-0.115, 0.145, -0.98), Vector3(0.0, -0.98, -0.15)],
		[0.66, Vector3(0.190, -0.240, -0.260), Vector3(-0.15, 0.16, -0.97), Vector3(0.0, -0.98, -0.16)]]},
	# both hands on it, pushing them off with the shaft
	"shove": {"next": "", "lean": Vector3(0.014, 0.0, 0.0), "hit": 0.34, "keys": [
		[0.15, Vector3(0.200, -0.235, -0.265), Vector3(-0.52, 0.85, -0.02), Vector3(-0.10, -0.05, -0.99)],
		[0.38, Vector3(0.165, -0.185, -0.470), Vector3(-0.74, 0.66, -0.12), Vector3(-0.15, 0.02, -0.98)],
		[0.55, Vector3(0.168, -0.195, -0.455), Vector3(-0.70, 0.70, -0.12), Vector3(-0.15, 0.02, -0.98)]]},
	# one hand full: the other does the pushing, this one keeps out of the way
	"shove1": {"next": "", "lean": Vector3(0.014, -0.012, 0.0), "hit": 0.34, "keys": [
		[0.30, Vector3(0.290, -0.255, -0.300), Vector3(0.50, 0.84, 0.10), Vector3(-0.20, 0.05, -0.97)],
		[0.60, Vector3(0.290, -0.260, -0.300), Vector3(0.48, 0.86, 0.08), Vector3(-0.20, 0.05, -0.97)]]},
	# something thrown, over the shoulder
	"throw": {"next": "", "lean": Vector3(-0.030, 0.020, 0.010), "keys": [
		[0.10, Vector3(0.250, -0.030, -0.300), Vector3(0.20, 0.80, 0.55), Vector3(-0.10, 0.55, -0.82)],
		[0.30, Vector3(0.130, -0.040, -0.540), Vector3(-0.05, 0.70, -0.70), Vector3(-0.15, -0.70, -0.70)],
		[0.50, Vector3(0.020, -0.280, -0.460), Vector3(-0.30, -0.10, -0.95), Vector3(-0.30, -0.93, 0.20)]]},
	# into the neck from behind, or into what lies on the floor
	"kill": {"next": "", "lean": Vector3(-0.020, 0.010, 0.012), "keys": [
		[0.20, Vector3(0.260, -0.050, -0.280), Vector3(-0.10, 0.45, -0.88), Vector3(-0.20, -0.86, -0.46)],
		[HIT, Vector3(0.090, -0.170, -0.520), Vector3(-0.24, -0.06, -0.97), Vector3(-0.35, -0.93, 0.14)],
		[0.70, Vector3(0.090, -0.175, -0.515), Vector3(-0.24, -0.10, -0.96), Vector3(-0.50, -0.85, 0.20)]]},
}

## what each thing in the hand does, in turn
const STYLE := {"bat": ["sweep", "back", "chop"], "bat_nails": ["sweep", "back", "chop"], "shovel": ["sweep", "chop", "back"], "axe": ["chop", "sweep", "chop"], "pickaxe": ["slam"], "sledgehammer": ["slam"],
	"knife": ["stab", "slice"], "machete": ["slash", "slash_back"], "hammer": ["knock", "slash"], "crowbar": ["slash", "slash_back", "knock"], "pipe": ["slash", "slash_back", "knock"], "flashlight": ["slash", "slash_back"], "spear": ["thrust"], "generic": ["throw"]}

## how it is carried: [grip, shaft, face], at ease and (ready) with the dead near
const REST := {
	"two": [Vector3(0.225, -0.295, -0.430), Vector3(0.40, 0.85, -0.35), Vector3(-0.28, -0.40, -0.87)],
	"one": [Vector3(0.245, -0.275, -0.470), Vector3(0.10, 0.84, -0.53), Vector3(-0.30, -0.50, -0.81)],
	"knife": [Vector3(0.225, -0.250, -0.440), Vector3(-0.16, 0.62, -0.77), Vector3(-0.30, -0.76, -0.57)],
	"spear": [Vector3(0.215, -0.285, -0.330), Vector3(-0.17, 0.32, -0.93), Vector3(0.0, -0.94, -0.33)],
	"light": [Vector3(0.235, -0.255, -0.460), Vector3(-0.06, -0.10, -0.99), Vector3(0.0, -0.99, 0.10)],
}
const READY := {
	"two": [Vector3(0.200, -0.235, -0.375), Vector3(0.46, 0.88, -0.10), Vector3(-0.38, 0.10, -0.92)],
	"one": [Vector3(0.235, -0.215, -0.425), Vector3(0.22, 0.95, -0.22), Vector3(-0.35, -0.12, -0.93)],
	"knife": [Vector3(0.195, -0.205, -0.420), Vector3(-0.20, 0.48, -0.85), Vector3(-0.30, -0.84, -0.45)],
	"spear": [Vector3(0.200, -0.255, -0.310), Vector3(-0.16, 0.20, -0.97), Vector3(0.0, -0.98, -0.20)],
	"light": [Vector3(0.225, -0.225, -0.440), Vector3(-0.05, -0.04, -1.0), Vector3(0.0, -1.0, 0.04)],
}
## and running
const RUN := {
	"two": [Vector3(0.150, -0.345, -0.370), Vector3(-0.80, 0.55, -0.24), Vector3(-0.35, -0.10, -0.93)],
	"one": [Vector3(0.265, -0.300, -0.390), Vector3(0.05, 0.92, 0.10), Vector3(-0.25, 0.10, -0.96)],
	"knife": [Vector3(0.270, -0.300, -0.380), Vector3(-0.20, 0.70, -0.60), Vector3(-0.30, -0.60, -0.70)],
	"spear": [Vector3(0.230, -0.330, -0.300), Vector3(-0.55, 0.55, -0.63), Vector3(0.10, -0.70, -0.70)],
	"light": [Vector3(0.250, -0.300, -0.420), Vector3(-0.10, -0.12, -0.99), Vector3(0.0, -0.99, 0.12)],
}

static func holds(model: String, two_handed: bool) -> String:
	match model:
		"knife", "spear": return model
		"flashlight": return "light"
	return "two" if two_handed else "one"

## the n-th blow with this in a row. `low`: what is being hit lies on the ground; `wood`: it is a tree
static func pick(model: String, n: int, low := false, wood := false) -> String:
	var s: Array = STYLE.get(model, ["slash", "slash_back"])
	if wood and model == "axe": return "sweep" if n % 2 == 0 else "chop"
	if low:
		for m in ["slam", "chop", "knock", "stab", "thrust"]:
			if m in s: return m
	return s[n % s.size()]

## bare hands: a jab with the left, the right straight after it, and the left again round the side. How far out the
## fist is at u: drawn back a little, then out faster and faster until it lands, and home at once
const PUNCH := [Vector3(-0.004, -0.016, 0.010), Vector3(-0.010, 0.030, -0.018), Vector3(-0.004, -0.044, 0.030)]
const TURN := [-0.30, 0.48, -0.52]
static func drive(u: float) -> float:
	if u < 0.18: return -0.34 * smoothstep(0.0, 0.18, u)
	if u < HIT: return lerpf(-0.34, 1.0, pow((u - 0.18) / (HIT - 0.18), 1.9))
	return 1.0 - smoothstep(HIT + 0.05, 0.88, u)

static func frame(shaft: Vector3, face: Vector3) -> Basis:
	var y := shaft.normalized(); var z := -(face - y * face.dot(y))
	z = z.normalized() if z.length() > 1e-3 else (Vector3.BACK - y * y.z).normalized()
	return Basis(y.cross(z), y, z)

## along a list of keys, smoothly, with each taken at its own time. Returns [grip, shaft, face]
static func along(keys: Array, u: float) -> Array:
	var n := keys.size(); var i := 0
	while i < n - 2 and u > float(keys[i + 1][0]): i += 1
	var a: Array = keys[i]; var b: Array = keys[i + 1]; var p: Array = keys[maxi(i - 1, 0)]; var q: Array = keys[mini(i + 2, n - 1)]
	var d := maxf(float(b[0]) - float(a[0]), 1e-4); var w := clampf((u - float(a[0])) / d, 0.0, 1.0); var out: Array = []
	for k in [1, 2, 3]:
		# the way through a key follows its neighbours; at either end it starts and stops still
		var va: Vector3 = (b[k] - p[k]) / maxf(float(b[0]) - float(p[0]), 1e-4) * d if i > 0 else Vector3.ZERO
		var vb: Vector3 = (q[k] - a[k]) / maxf(float(q[0]) - float(a[0]), 1e-4) * d if i + 2 < n else Vector3.ZERO
		# never faster through a key than its slower side allows: no overshoot on the way into a pause
		va = va.limit_length(3.0 * minf((b[k] - a[k]).length(), (a[k] - p[k]).length() / maxf(float(a[0]) - float(p[0]), 1e-4) * d)); vb = vb.limit_length(3.0 * minf((b[k] - a[k]).length(), (q[k] - b[k]).length() / maxf(float(q[0]) - float(b[0]), 1e-4) * d))
		var w2 := w * w; var w3 := w2 * w
		out.append(a[k] * (2.0 * w3 - 3.0 * w2 + 1.0) + va * (w3 - 2.0 * w2 + w) + b[k] * (3.0 * w2 - 2.0 * w3) + vb * (w3 - w2))
	return out

static func blend(a: Array, b: Array, k: float) -> Array:
	if k <= 0.0: return a
	return [a[0].lerp(b[0], k), a[1].normalized().slerp(b[1].normalized(), k), a[2].normalized().slerp(b[2].normalized(), k)]
