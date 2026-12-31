class_name ArmRig
extends Node3D
## One arm as its owner sees it: a scanned hand with every finger joint, and a sleeve over the forearm.
##
## Used by arms.gd for the player's two arms, and by anything else that needs a hand close up. Give it a finger pose
## (a name from `named`, or `rod(r)` for a hand closed round a bar of that radius) and place it with `reach_to`.
##
## The hand's own frame, right hand: wrist at 0, fingers toward -y, palm toward +x, thumb and index side +z. The left
## hand is the mirror image in x. All of it is worked out as a right hand and mirrored at the end.

const DIR := "res://assets/arms/"
const L_UP := 0.29                    # shoulder to elbow
const L_FORE := 0.262                 # elbow to wrist
const PALM_X := 0.0205                # how far the palm's surface lies from the middle of the hand
const ROD_Y := -0.086                 # where across the palm a bar lies
const FINGERS := ["index", "middle", "ring", "little"]
const PAD := [0.0083, 0.0085, 0.0080, 0.0070]     # half a finger's thickness
const FORE_W := 0; const HAND := 1; const FORE_M := 17; const FORE_E := 18; const UPPER := 19
const NP := 26                        # numbers in a pose: 4 fingers x (three joints, spread), 3 thumb directions, thumb roll

# what is worn on the body -> [cloth, colour, metres per picture, roughness, relief, knitted cuff, fuzz]
const SLEEVES := {
	"hoodie": ["melange", 0x5c6670, 0.27, 0.95, 1.0, true, 0.25], "leather_jacket": ["leather", 0x4a2f1f, 0.28, 0.48, 1.3, false, 0.0],
	"police_vest": ["weave", 0x222c42, 0.13, 0.85, 1.4, false, 0.0], "raincoat": ["weave", 0xc79a1e, 0.2, 0.32, 0.35, false, 0.0],
	"flannel": ["plaid", 0x8c2a24, 0.24, 0.93, 1.0, false, 0.15], "jacket": ["weave", 0x4a5240, 0.13, 0.86, 1.5, false, 0.0],
	"flannel_shirt": ["plaid", 0x7d2f2a, 0.24, 0.93, 1.0, false, 0.15], "sweater": ["melange", 0x7a6a4e, 0.22, 0.96, 1.5, true, 0.45], "denim_jacket": ["weave", 0x33475f, 0.10, 0.82, 1.7, false, 0.0],
	"hunting_jacket": ["fleece", 0x4d4a2e, 0.22, 0.92, 1.1, true, 0.3], "thermal_top": ["melange", 0xa9a698, 0.16, 0.95, 0.8, true, 0.2],
	"winter_coat": ["weave", 0x39463c, 0.16, 0.72, 1.2, true, 0.0], "scrap_armor": ["leather", 0x2c2620, 0.28, 0.55, 1.4, false, 0.0],
}
const GLOVES := {"gloves": 0x9a7a4a, "leather_gloves": 0x3a2519}

static var _mesh: Dictionary = {}
static var _skin: Skin
static var _j: Array = []             # five rows of joint positions: four fingers and the thumb
static var _arc: Array = []           # turns each finger bone from where it was scanned to straight down the hand
static var _poses: Dictionary = {}

var right := true
var skel: Skeleton3D
var skin_mat: ShaderMaterial
var cloth_mat: ShaderMaterial
var pose := PackedFloat32Array()      # as it is now
var goal := PackedFloat32Array()      # as it should be
var pose_speed := 16.0
var _hand_full: MeshInstance3D
var _hand_cut: MeshInstance3D
var _sleeve: MeshInstance3D
var _fk_done := PackedFloat32Array()
var _fk: Array = []                   # finger bones in the hand's frame

func _init(is_right := true) -> void:
	right = is_right; name = "ArmR" if right else "ArmL"
	_load()
	skel = Skeleton3D.new(); add_child(skel)
	for i in 20: skel.add_bone("b%d" % i)
	skin_mat = ShaderMaterial.new(); skin_mat.shader = load("res://shaders/arm_skin.gdshader")
	for e in [["albedo_tex", "hand_a"], ["normal_tex", "hand_n"], ["orm_tex", "hand_r"], ["glove_a", "leather_a"], ["glove_n", "leather_n"], ["gauze_n", "weave_n"]]:
		skin_mat.set_shader_parameter(e[0], load(DIR + e[1] + ".webp"))
	cloth_mat = ShaderMaterial.new(); cloth_mat.shader = load("res://shaders/arm_cloth.gdshader")
	var side := "_r" if right else "_l"
	_hand_full = _part(_mesh["full" + side], skin_mat); _hand_cut = _part(_mesh["cut" + side], skin_mat); _sleeve = _part(_mesh["sleeve" + side], cloth_mat)
	goal = named("rest"); pose = goal.duplicate()
	for i in 15: _fk.append(Transform3D.IDENTITY)
	wear("", "")

func _part(m: ArrayMesh, mat: Material) -> MeshInstance3D:
	var mi := MeshInstance3D.new(); mi.mesh = m; mi.skin = _skin; mi.material_override = mat
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF          # no shadow of two floating arms in the world
	mi.layers = Torch.ARMS
	mi.custom_aabb = AABB(Vector3(-2, -2, -2), Vector3(4, 4, 4))
	skel.add_child(mi); mi.skeleton = NodePath("..")
	return mi

# ------------------------------------------------------------------ what it looks like
## `torso` and `gloves`: item ids, or "" for bare
func wear(torso: String, gloves: String) -> void:
	var s = SLEEVES.get(torso)
	var bare: bool = s == null
	_sleeve.visible = not bare; _hand_cut.visible = not bare; _hand_full.visible = bare
	if not bare:
		cloth_mat.set_shader_parameter("cloth_a", load(DIR + s[0] + "_a.webp")); cloth_mat.set_shader_parameter("cloth_n", load(DIR + s[0] + "_n.webp"))
		var c := Color.hex((int(s[1]) << 8) | 0xff).srgb_to_linear()
		for e in [["tint", Vector3(c.r, c.g, c.b)], ["tile", s[2]], ["rough", s[3]], ["bump", s[4]], ["ribs", 1.0 if s[5] else 0.0], ["fuzz", s[6]]]: cloth_mat.set_shader_parameter(e[0], e[1])
	skin_mat.set_shader_parameter("glove", 1.0 if GLOVES.has(gloves) else 0.0)
	if GLOVES.has(gloves):
		var g := Color.hex((int(GLOVES[gloves]) << 8) | 0xff).srgb_to_linear()
		skin_mat.set_shader_parameter("glove_tint", Vector3(g.r, g.g, g.b))

func set_skin(c: Vector3) -> void: skin_mat.set_shader_parameter("tint", c)

func set_state(blood: float, grime: float, wet: float, cold: float) -> void:
	skin_mat.set_shader_parameter("blood", blood); skin_mat.set_shader_parameter("grime", grime); skin_mat.set_shader_parameter("wet", wet)
	skin_mat.set_shader_parameter("cold", cold)
	set_cloth(blood, grime, wet)

func set_cloth(blood: float, dirt: float, wet: float) -> void:
	cloth_mat.set_shader_parameter("blood", blood); cloth_mat.set_shader_parameter("grime", dirt); cloth_mat.set_shader_parameter("wet", wet)

const OPEN := {"scratch": 1.0, "laceration": 2.0, "bullet": 2.0, "bite": 3.0, "burn": 4.0}
## the wounds of this arm, as stats.gd keeps them: what is open shows, what is dressed has a dressing on
func set_wounds(list: Array) -> void:
	var o := {"wrap": Vector2.ZERO, "soak": Vector2.ZERO, "soil": Vector2.ZERO, "hurt": Vector2.ZERO, "sewn": Vector2.ZERO}
	for w in list:
		var spot := String(w.get("spot", "forearm")); var i := 0 if spot == "hand" else (1 if spot == "forearm" else -1)
		if i < 0 or w.type == "fracture" and not w.get("splinted", false): continue
		if w.bandaged or w.type == "fracture":
			o.wrap[i] = 1.0; o.soak[i] = maxf(o.soak[i], float(w.get("soak", 0.0))); o.soil[i] = maxf(o.soil[i], maxf(0.7 if String(w.get("with", "")) == "rag" else 0.0, clampf(float(w.get("bandageAge", 0.0)) / 18.0, 0.0, 1.0)))
		else:
			o.hurt[i] = float(OPEN.get(String(w.type), 0.0))
			if w.get("stitched", false): o.sewn[i] = 1.0
	for k in o: skin_mat.set_shader_parameter(k, o[k])

# ------------------------------------------------------------------ fingers
static func _rx(a: float) -> Basis: return Basis(Vector3(1, 0, 0), a)
static func _rz(a: float) -> Basis: return Basis(Vector3(0, 0, 1), a)

static func _pack(f: Array, t: Array, roll: float) -> PackedFloat32Array:
	var o := PackedFloat32Array()
	for q in f:
		for k in 4: o.append(float(q[k]))
	for d in t:
		var u: Vector3 = d.normalized(); o.append_array([u.x, u.y, u.z])
	o.append(roll)
	return o

## fingers closed round a bar of radius r that lies across the palm (its axis runs along the hand's z)
static func rod(r: float, thumb_over := true) -> PackedFloat32Array:
	_load()
	var key := "rod%d%s" % [int(r * 2000.0), thumb_over]
	if _poses.has(key): return _poses[key]
	var f: Array = []
	for i in 4: f.append(_wrap(i, PALM_X + r, ROD_Y, r) + [[-0.02, 0.0, 0.03, 0.07][i]])
	var k := clampf((r - 0.012) / 0.0045, 0.0, 1.6)            # the thinner the bar, the farther round the thumb goes
	var t := [Vector3(0.62, -0.62, 0.48), Vector3(0.68, -0.62, -0.38).lerp(Vector3(0.72, -0.62, -0.30), k), Vector3(0.30, -0.60, -0.74).lerp(Vector3(0.42, -0.62, -0.66), k)]
	if not thumb_over: t = [Vector3(0.52, -0.66, 0.54), Vector3(0.40, -0.86, 0.30), Vector3(0.30, -0.93, 0.16)]
	_poses[key] = _pack(f, t, 0.5)
	return _poses[key]

static func _wrap(fi: int, cx: float, cy: float, r: float) -> Array:
	var q: Array = _j[fi]; var p := Vector2(q[0].x, q[0].y); var a := 0.0; var res: Array = []
	for j in 3:
		var l: float = (q[j + 1] - q[j]).length(); var v := Vector2(cx, cy) - p; var dd: float = r + PAD[fi] * (1.0 - 0.1 * j)
		var ang := atan2(v.x, -v.y) - asin(minf(1.0, dd / maxf(v.length(), 1e-6)))
		if ang < a - 0.6: ang += TAU
		ang = clampf(ang, a - 0.05, a + [1.6, 1.85, 1.25][j]); res.append(ang - a); a = ang
		p += l * Vector2(sin(a), -cos(a))
	return res

static func named(n: String) -> PackedFloat32Array:
	_load()
	if _poses.has(n): return _poses[n]
	var o: PackedFloat32Array
	match n:
		"fist": o = _pack([[1.45, 1.75, 1.05, -0.01], [1.5, 1.78, 1.05, 0.01], [1.5, 1.78, 1.05, 0.05], [1.5, 1.75, 1.0, 0.10]], [Vector3(0.62, -0.60, 0.5), Vector3(0.62, -0.55, -0.52), Vector3(0.18, -0.42, -0.88)], 0.6)
		"open": o = _pack([[0.10, 0.16, 0.12, -0.03], [0.06, 0.14, 0.12, 0.0], [0.10, 0.16, 0.12, 0.05], [0.18, 0.2, 0.14, 0.12]], [Vector3(0.30, -0.62, 0.72), Vector3(0.24, -0.76, 0.60), Vector3(0.16, -0.88, 0.45)], 0.2)
		"flat": o = _pack([[-0.05, 0.05, 0.04, -0.10], [-0.06, 0.05, 0.04, -0.02], [-0.05, 0.06, 0.05, 0.07], [0.0, 0.1, 0.06, 0.18]], [Vector3(0.16, -0.55, 0.82), Vector3(0.05, -0.72, 0.70), Vector3(0.0, -0.80, 0.60)], 0.1)
		"support": o = _pack([[0.55, 0.85, 0.55, -0.03], [0.6, 0.9, 0.55, 0.0], [0.65, 0.95, 0.6, 0.04], [0.72, 0.95, 0.6, 0.09]], [Vector3(0.42, -0.6, 0.68), Vector3(0.50, -0.76, 0.42), Vector3(0.52, -0.84, 0.18)], 0.35)
		"point": o = _pack([[0.12, 0.18, 0.12, -0.02], [1.1, 1.5, 0.8, 0.0], [1.25, 1.55, 0.85, 0.04], [1.3, 1.5, 0.85, 0.09]], [Vector3(0.62, -0.62, 0.42), Vector3(0.66, -0.66, -0.25), Vector3(0.42, -0.70, -0.55)], 0.5)
		"pinch": o = _pack([[0.75, 0.75, 0.3, 0.0], [0.72, 0.85, 0.35, 0.02], [0.85, 1.0, 0.5, 0.06], [0.95, 1.05, 0.55, 0.11]], [Vector3(0.62, -0.66, 0.42), Vector3(0.62, -0.76, 0.02), Vector3(0.50, -0.86, -0.05)], 0.5)
		"cup": o = _pack([[0.35, 0.5, 0.3, 0.02], [0.35, 0.52, 0.3, 0.0], [0.4, 0.55, 0.32, -0.02], [0.5, 0.55, 0.32, -0.03]], [Vector3(0.45, -0.72, 0.52), Vector3(0.42, -0.84, 0.32), Vector3(0.36, -0.90, 0.2)], 0.3)
		_: o = _pack([[0.35, 0.45, 0.25, -0.02], [0.42, 0.55, 0.3, 0.0], [0.5, 0.6, 0.32, 0.04], [0.58, 0.6, 0.32, 0.09]], [Vector3(0.40, -0.72, 0.57), Vector3(0.44, -0.82, 0.36), Vector3(0.40, -0.88, 0.24)], 0.3)
	_poses[n] = o
	return o

## the same pose with another index finger: along the frame, or on the trigger (k 0..1 how far it is pressed)
static func trigger(base: PackedFloat32Array, k: float) -> PackedFloat32Array:
	var o := base.duplicate()
	for i in 4: o[i] = lerpf([0.22, 0.28, 0.2, 0.02][i], [0.62, 0.95, 0.45, 0.0][i], clampf(k, 0.0, 1.0)) + (0.12 if k > 1.0 and i == 1 else 0.0)
	return o

static func mix(a: PackedFloat32Array, b: PackedFloat32Array, k: float) -> PackedFloat32Array:
	var o := a.duplicate()
	for i in NP: o[i] = lerpf(a[i], b[i], k)
	return o

func _fingers() -> void:
	if pose == _fk_done: return
	_fk_done = pose.duplicate()
	for f in 4:
		var q: Array = _j[f]; var p: Vector3 = q[0]; var a := 0.0; var sp := _rx(pose[f * 4 + 3])
		for j in 3:
			a += pose[f * 4 + j]
			var r: Basis = sp * _rz(a) * _arc[f][j]
			_fk[f * 3 + j] = Transform3D(r, p - r * q[j])
			p += r * (q[j + 1] - q[j])
	var q2: Array = _j[4]; var p2: Vector3 = q2[0]; var prev := Basis.IDENTITY
	for j in 3:
		var t := Vector3(pose[16 + j * 3], pose[17 + j * 3], pose[18 + j * 3]).normalized()
		var cur: Vector3 = (prev * (q2[j + 1] - q2[j])).normalized()
		var r2 := Basis(Quaternion(cur, t)) * prev
		if j == 0: r2 = Basis(t, pose[25]) * r2
		_fk[12 + j] = Transform3D(r2, p2 - r2 * q2[j])
		p2 += r2 * (q2[j + 1] - q2[j]); prev = r2

# ------------------------------------------------------------------ placing it
## The wrist and the hand's axes, a shoulder, and where the elbow should fall. Everything in this node's space.
## `hand`: columns are the palm's side (+x for the right hand, away from it for the left), from fingers to wrist, thumb.
func reach_to(wrist: Vector3, hand: Basis, shoulder: Vector3, pole: Vector3, dt: float) -> void:
	var k := 1.0 - exp(-dt * pose_speed)
	for i in NP: pose[i] = lerpf(pose[i], goal[i], k) if absf(goal[i] - pose[i]) > 0.0005 else goal[i]
	_fingers()
	hand = hand.orthonormalized()
	var to := wrist - shoulder; var d := to.length(); var reach := L_UP + L_FORE - 0.004
	if d > reach:
		# farther than the arm is long: the shoulder goes with it, and when that is not enough the arm comes up from below
		# the view instead, so that its end is never in sight
		var deep := Vector3(0.3 if right else -0.3, -0.95, wrist.z + 0.6)
		shoulder = wrist - (to / d).slerp(-(deep - wrist).normalized(), smoothstep(0.07, 0.24, d - reach)) * reach
		to = wrist - shoulder; d = reach
	if d < 0.12: to = (to if d > 1e-4 else Vector3(0, 0, -1)).normalized() * 0.12; d = 0.12; shoulder = wrist - to
	var dir := to / d
	var a := (L_UP * L_UP - L_FORE * L_FORE + d * d) / (2.0 * d)
	var h := sqrt(maxf(0.0, L_UP * L_UP - a * a))
	var side := pole - dir * pole.dot(dir)
	side = side.normalized() if side.length() > 1e-4 else Vector3.DOWN
	var elbow := shoulder + dir * a + side * h
	var fy := (elbow - wrist).normalized(); var uy := (shoulder - elbow).normalized()
	var hz := hand.z - fy * hand.z.dot(fy)
	hz = hz.normalized() if hz.length() > 0.08 else (hand.x.cross(fy) if right else fy.cross(hand.x)).normalized()
	var fw := _frame(fy, hz)
	# the elbow is a hinge: its own plane sets how the top of the forearm lies, eased toward the hand when the arm is straight
	var bend := (wrist - elbow) - uy * (wrist - elbow).dot(uy)
	var bz := bend - fy * bend.dot(fy)
	bz = bz.normalized() if bz.length() > 1e-3 else hz
	if bz.dot(hz) < -0.2: bz = -bz
	var straight := clampf(1.0 - h / 0.12, 0.0, 1.0)
	var ez := (bz * 0.45 * (1.0 - straight) + hz * (0.55 + 0.45 * straight))
	var fe := _frame(fy, (ez - fy * ez.dot(fy)).normalized())
	var uz := fe.z - uy * fe.z.dot(uy)
	uz = uz.normalized() if uz.length() > 1e-3 else fe.y.cross(uy).normalized()
	var ub := _frame(uy, uz)
	var fm := Basis(fe.get_rotation_quaternion().slerp(fw.get_rotation_quaternion(), 0.5))
	skel.set_bone_pose(FORE_W, Transform3D(fw, wrist)); skel.set_bone_pose(FORE_M, Transform3D(fm, wrist)); skel.set_bone_pose(FORE_E, Transform3D(fe, wrist))
	skel.set_bone_pose(UPPER, Transform3D(ub, elbow - ub * Vector3(0, L_FORE, 0)))
	var ht := Transform3D(hand, wrist)
	skel.set_bone_pose(HAND, ht)
	for i in 15:
		var t: Transform3D = _fk[i]
		if not right: t = Transform3D(Basis(Vector3(t.basis.x.x, -t.basis.x.y, -t.basis.x.z), Vector3(-t.basis.y.x, t.basis.y.y, t.basis.y.z), Vector3(-t.basis.z.x, t.basis.z.y, t.basis.z.z)), Vector3(-t.origin.x, t.origin.y, t.origin.z))
		skel.set_bone_pose(2 + i, ht * t)

static func _frame(y: Vector3, z: Vector3) -> Basis: return Basis(y.cross(z).normalized(), y, z).orthonormalized()

## where the wrist must be for the bar of radius r in this hand to have its middle at `at`
func wrist_for(at: Vector3, hand: Basis, r: float) -> Vector3:
	return at - hand * Vector3((PALM_X + r) * (1.0 if right else -1.0), ROD_Y, 0.0)

# ------------------------------------------------------------------ data
## raw floats as an array of vectors, by way of the engine's own way of writing one down (a loop would take a second)
static func _vecs(raw: PackedByteArray, n: int):
	var h := PackedByteArray(); h.resize(8); h.encode_u32(0, TYPE_PACKED_VECTOR3_ARRAY if n == 3 else TYPE_PACKED_VECTOR2_ARRAY); h.encode_u32(4, raw.size() / (n * 4))
	return bytes_to_var(h + raw)

static func _load() -> void:
	if not _mesh.is_empty(): return
	var meta: Dictionary = JSON.parse_string(FileAccess.get_file_as_string(DIR + "arm.json"))
	var buf := FileAccess.get_file_as_bytes(DIR + "arm.bin")
	for f in FINGERS + ["thumb"]:
		var row: Array = []
		for v in meta.joints[f]: row.append(Vector3(v[0], v[1], v[2]))
		_j.append(row)
	for f in 4:
		var row2: Array = []
		for j in 3: row2.append(Basis(Quaternion((_j[f][j + 1] - _j[f][j]).normalized(), Vector3(0, -1, 0))))
		_arc.append(row2)
	_skin = Skin.new()
	for i in 20: _skin.add_bind(i, Transform3D.IDENTITY)
	for part in ["hand", "sleeve"]:
		var m: Dictionary = meta[part]; var nv := int(m.verts); var at := int(m.at); var d := {}
		for k in [["p", 3], ["n", 3], ["t", 4], ["uv", 2], ["uv2", 2], ["w", 4], ["c", 1], ["b", 4]]:
			var bytes := nv * int(k[1]) * 4
			d[k[0]] = buf.slice(at, at + bytes); at += bytes
		var idx := buf.slice(at, at + int(m.tris) * 12).to_int32_array()
		var pos: PackedVector3Array = _vecs(d.p, 3); var nor: PackedVector3Array = _vecs(d.n, 3); var tan: PackedFloat32Array = d.t.to_float32_array()
		var shade: PackedFloat32Array = d.c.to_float32_array(); var col := PackedColorArray(); col.resize(nv)
		for i in nv: col[i] = Color(shade[i], 1, 1, 1)
		if part == "hand":
			# how much of a spot moves with the thumb: a dressing goes round the hand and leaves the thumb out
			var bi: PackedInt32Array = d.b.to_int32_array(); var bw: PackedFloat32Array = d.w.to_float32_array()
			for i in nv:
				var k := 0.0
				for j in 4: k += bw[i * 4 + j] * (0.55 if bi[i * 4 + j] == 14 else (1.0 if bi[i * 4 + j] in [15, 16] else 0.0))
				col[i].r = k
		for side in ["_r", "_l"]:
			if side == "_l":
				var flip := Transform3D(Basis.from_scale(Vector3(-1, 1, 1)), Vector3.ZERO)
				pos = flip * pos
				for i in nv: nor[i].x = -nor[i].x; tan[i * 4] = -tan[i * 4]; tan[i * 4 + 3] = -tan[i * 4 + 3]
			var arr := []; arr.resize(Mesh.ARRAY_MAX)
			arr[Mesh.ARRAY_VERTEX] = pos; arr[Mesh.ARRAY_NORMAL] = nor; arr[Mesh.ARRAY_TANGENT] = tan; arr[Mesh.ARRAY_COLOR] = col
			arr[Mesh.ARRAY_TEX_UV] = _vecs(d.uv, 2); arr[Mesh.ARRAY_TEX_UV2] = _vecs(d.uv2, 2)
			arr[Mesh.ARRAY_WEIGHTS] = d.w.to_float32_array(); arr[Mesh.ARRAY_BONES] = d.b.to_int32_array()
			for cut in ([false, true] if part == "hand" else [false]):
				var ix := idx.slice(0, int(meta.hand_cut) * 3) if cut else idx.duplicate()
				if side == "_r": ix.reverse()                  # clockwise is the front here; the mirror image already is
				arr[Mesh.ARRAY_INDEX] = ix
				var mesh := ArrayMesh.new(); mesh.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arr)
				_mesh[("sleeve" if part == "sleeve" else ("cut" if cut else "full")) + side] = mesh
