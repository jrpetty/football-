extends Node3D
## Building you can watch. Every piece in the catalogue is made of loose boards, sheets, posts and nails; this module
## takes the models apart into those and moves each one by itself:
##
##   going up      the timber lands in a heap, board after board swings up and slams home, nails are driven, sheets are
##                 welded, and the finished piece settles with a thud that shakes the ground
##   being hit     the boards jump; under two thirds health some hang loose, under one third some are gone
##   breaking      it bursts: the same boards tumble away from the blow, bounce, and lie there for a while
##   taken down    it comes apart from the top and the boards go back into the pack
##
## A game module (see MODULES in game.gd). It only watches sys_build (its signals and the placer's pending job), never
## changes a piece: nothing here matters to saving, navigation or collision.

const MAX_DEBRIS := 220
const STRIKE := 0.57                  # one hammer blow; the arms and the hammer's sound keep the same time

class Part extends RefCounted:
	var mesh: ArrayMesh
	var centre := Vector3.ZERO        # in the model's space
	var size := Vector3.ONE
	var nail := false
	var order := 0.0
	var home := -1                    # for a nail: the board it goes through

class Fly extends RefCounted:         # one part on its way to where it belongs
	var node: MeshInstance3D
	var part: Part
	var rest: Transform3D
	var from: Transform3D
	var start := 0.0                  # when it lifts off, in seconds
	var dur := 0.4
	var drop := 0.0                   # when it lands in the heap
	var landed := false
	var spin := 0.0
	var out := Vector3.ZERO           # the side it comes in from

class Job extends RefCounted:
	var id := ""
	var flies: Array = []
	var t := 0.0
	var dur := 1.0
	var style := "wood"
	var piece = null                  # set when the piece is already standing (put up by somebody else): it is hidden meanwhile
	var at := Vector3.ZERO
	var strike := 0.0

class Bit extends RefCounted:         # a loose board lying or tumbling about
	var node: MeshInstance3D
	var v := Vector3.ZERO
	var w := Vector3.ZERO
	var half := Vector3.ONE * 0.05
	var life := 9.0
	var still := false
	var knocks := 0

var game
var build
var _split: Dictionary = {}           # def id -> parts
var _job: Job = null                  # what the player is putting up
var _others: Array = []               # what others have put up a moment ago
var _taking: Array = []               # boards on their way back into a pack: {node, from, t, dur, delay}
var _bits: Array = []
var _look_t := 0.0
var _clock := 0.0
var _hush := 1.0                      # after loading, pieces appear without a show
var _chips: Array = []
var _chip_i := 0
var _weld: OmniLight3D
var _weld_t := 0.0
var _rng := RandomNumberGenerator.new()

func mod_started(_new_game: bool) -> void:
	build = game.modules.get("sys_build")
	_clear(); _hush = 0.5
	if build == null: return
	for s in [["piece_placed", _placed], ["piece_removed", _removed], ["piece_hit", _hit]]:
		if build.has_signal(s[0]) and not build.is_connected(s[0], s[1]): build.connect(s[0], s[1])

func _ready() -> void:
	_rng.seed = 11
	_weld = OmniLight3D.new(); _weld.light_color = Color(0.72, 0.84, 1.0); _weld.omni_range = 4.5; _weld.light_energy = 0.0; _weld.visible = false; add_child(_weld)
	for i in 5:
		var p := CPUParticles3D.new(); p.emitting = false; p.one_shot = true; p.explosiveness = 0.97; p.amount = 26; p.lifetime = 1.1
		p.direction = Vector3.UP; p.spread = 70.0; p.initial_velocity_min = 1.0; p.initial_velocity_max = 4.2; p.gravity = Vector3(0, -9.8, 0)
		p.angular_velocity_min = -720.0; p.angular_velocity_max = 720.0; p.scale_amount_min = 0.4; p.scale_amount_max = 1.5; p.particle_flag_rotate_y = true
		p.emission_shape = CPUParticles3D.EMISSION_SHAPE_BOX; p.emission_box_extents = Vector3(0.12, 0.12, 0.12)
		var m := BoxMesh.new(); m.size = Vector3(0.055, 0.006, 0.013); var mat := StandardMaterial3D.new(); mat.albedo_color = Color(0.55, 0.40, 0.25); mat.roughness = 0.95; mat.vertex_color_use_as_albedo = true
		m.material = mat; p.mesh = m; p.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; add_child(p); _chips.append(p)

func _clear() -> void:
	for j in ([_job] if _job != null else []) + _others: _drop_job(j)
	_job = null; _others = []
	for b in _bits: b.node.queue_free()
	_bits = []
	for t in _taking: t.node.queue_free()
	_taking = []

func _drop_job(j: Job) -> void:
	for f in j.flies: f.node.queue_free()
	j.flies = []
	if j.piece != null and not j.piece.destroyed and is_instance_valid(j.piece.node): j.piece.node.visible = true

# ------------------------------------------------------------------ taking models apart
static func style_of(id: String) -> String:
	return "metal" if id.begins_with("metal") or "scrap" in id else ("stone" if id.begins_with("concrete") or id.begins_with("stone") else "wood")

func parts_of(id: String) -> Array:
	if not _split.has(id):
		var m: Node3D = build.make_model(id)
		_split[id] = split(m); m.free()
	return _split[id]

## every connected lump of a model as a mesh of its own, with its origin in its middle
static func split(model: Node3D) -> Array:
	var out: Array = []
	_split_node(model, Transform3D.IDENTITY, out, true)
	# nails belong to the board they are driven into
	for i in out.size():
		if not out[i].nail: continue
		var best := INF
		for k in out.size():
			if out[k].nail: continue
			var d: Vector3 = ((out[i].centre - out[k].centre).abs() - out[k].size * 0.5).max(Vector3.ZERO)
			if d.length_squared() < best: best = d.length_squared(); out[i].home = k
	return out

static func _split_node(n: Node, t: Transform3D, out: Array, top := false) -> void:
	if n is Node3D and not top: t = t * n.transform
	if n is MeshInstance3D and n.mesh != null:
		for s in n.mesh.get_surface_count():
			_split_surface(n.mesh.surface_get_arrays(s), n.get_active_material(s), t, out)
	for c in n.get_children(): _split_node(c, t, out)

static func _split_surface(a: Array, mat: Material, t: Transform3D, out: Array) -> void:
	var v: PackedVector3Array = t * (a[Mesh.ARRAY_VERTEX] as PackedVector3Array); var ix = a[Mesh.ARRAY_INDEX]
	if ix == null or ix.is_empty():
		ix = PackedInt32Array(); ix.resize(v.size())
		for i in v.size(): ix[i] = i
	# beams that only meet at their corners stay separate: a box comes as 24 corners in a row, eight different ones
	var boxes := v.size() % 24 == 0
	for i in range(0, v.size() if boxes else 0, 24):
		var eight := {}
		for k in 24: eight[Vector3i((v[i + k] * 2000.0).round())] = true
		if eight.size() != 8: boxes = false; break
	var par := PackedInt32Array(); par.resize(v.size()); var seen := {}
	for i in v.size():
		if boxes and i % 24 == 0: seen.clear()
		var k := Vector3i((v[i] * 2000.0).round())
		if seen.has(k): par[i] = seen[k]
		else: seen[k] = i; par[i] = i
	for i in range(0, ix.size(), 3):
		var r := _root(par, ix[i])
		for e in 2:
			var q := _root(par, ix[i + e + 1])
			if q != r: par[q] = r
	var groups := {}
	for i in range(0, ix.size(), 3):
		var r2 := _root(par, ix[i])
		if not groups.has(r2): groups[r2] = PackedInt32Array()
		groups[r2].append(ix[i]); groups[r2].append(ix[i + 1]); groups[r2].append(ix[i + 2])
	var nb := t.basis.inverse().transposed(); var tan = a[Mesh.ARRAY_TANGENT]
	for g in groups:
		var idx: PackedInt32Array = groups[g]; var map := {}; var gi := PackedInt32Array(); var keep := PackedInt32Array()
		for i in idx:
			if not map.has(i): map[i] = keep.size(); keep.append(i)
			gi.append(map[i])
		var mn := Vector3.INF; var mx := -Vector3.INF
		for i in keep: mn = mn.min(v[i]); mx = mx.max(v[i])
		var c := (mn + mx) * 0.5; var arr := []; arr.resize(Mesh.ARRAY_MAX)
		var gv := PackedVector3Array(); var gn := PackedVector3Array(); var gt := PackedFloat32Array()
		for i in keep:
			gv.append(v[i] - c)
			if a[Mesh.ARRAY_NORMAL] != null: gn.append((nb * a[Mesh.ARRAY_NORMAL][i]).normalized())
			if tan != null:
				var tv := (t.basis * Vector3(tan[i * 4], tan[i * 4 + 1], tan[i * 4 + 2])).normalized(); gt.append_array([tv.x, tv.y, tv.z, tan[i * 4 + 3]])
		arr[Mesh.ARRAY_VERTEX] = gv; arr[Mesh.ARRAY_INDEX] = gi
		if not gn.is_empty(): arr[Mesh.ARRAY_NORMAL] = gn
		if not gt.is_empty(): arr[Mesh.ARRAY_TANGENT] = gt
		for ch in [Mesh.ARRAY_TEX_UV, Mesh.ARRAY_TEX_UV2]:
			if a[ch] != null:
				var u := PackedVector2Array()
				for i in keep: u.append(a[ch][i])
				arr[ch] = u
		if a[Mesh.ARRAY_COLOR] != null:
			var cl := PackedColorArray()
			for i in keep: cl.append(a[Mesh.ARRAY_COLOR][i])
			arr[Mesh.ARRAY_COLOR] = cl
		var p := Part.new(); p.mesh = ArrayMesh.new(); p.mesh.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arr); p.mesh.surface_set_material(0, mat)
		p.centre = c; p.size = mx - mn; p.nail = maxf(p.size.x, maxf(p.size.y, p.size.z)) < 0.09
		out.append(p)

static func _root(par: PackedInt32Array, i: int) -> int:
	while par[i] != i: i = par[i]
	return i

func _show(p: Part, t: Transform3D, shadow := true) -> MeshInstance3D:
	var mi := MeshInstance3D.new(); mi.mesh = p.mesh; mi.transform = t
	if not shadow or p.nail: mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(mi); return mi

# ------------------------------------------------------------------ going up
## boards for `id` standing at `at` (the model's own transform), put together in `dur` seconds, seen from `eye`
func start(id: String, at: Transform3D, dur: float, eye: Vector3) -> Job:
	var j := Job.new(); j.id = id; j.dur = dur; j.style = style_of(id); j.at = at.origin
	var parts := parts_of(id); var boards: Array = []; var flat := true
	for p in parts:
		if not p.nail: boards.append(p)
		if p.centre.y > 1.0: flat = false
	if boards.is_empty(): return j
	# from the ground up, uprights before what is nailed across them; a floor goes down in a wave from the near side
	var near := at.affine_inverse() * eye; near.y = 0.0
	for p in boards:
		var upright: bool = p.size.y > 1.4 and p.size.y > p.size.x and p.size.y > p.size.z
		p.order = (p.centre.distance_to(near) + p.centre.y * 3.0) if flat else ((p.centre.y - p.size.y * 0.5) * (0.25 if upright else 1.0) + (0.0 if upright else 1.2) + p.centre.x * 0.06)
	boards.sort_custom(func(a, b) -> bool: return a.order < b.order)
	# the heap lies on the ground between the builder and the piece
	var to := Vector3(eye.x - at.origin.x, 0, eye.z - at.origin.z); to = to.normalized() if to.length() > 0.2 else at.basis.z
	var side := to.cross(Vector3.UP); var heap := at.origin + to * 1.05 + side * 0.55; heap.y = WorldData.ground_y(heap.x, heap.z, at.origin.y + 0.7)
	var span := maxf(0.15, dur * 0.86 - 0.42); var index := {}
	for i in boards.size():
		var p: Part = boards[i]; var f := Fly.new(); f.part = p; index[p] = f
		f.rest = at * Transform3D(Basis.IDENTITY, p.centre)
		# lying on its flattest side, along the piece
		var lie := _lying(p.size); var layer := i / 5; var col := i % 5
		var yaw := atan2(side.x, side.z) + PI / 2.0 + _rng.randf_range(-0.10, 0.10)
		var pt := Transform3D(Basis(Vector3.UP, yaw) * lie, heap + side * ((col - 2) * 0.13) + Vector3(0, 0.035 + layer * 0.05, 0) + to * _rng.randf_range(-0.05, 0.05))
		f.from = pt; f.drop = 0.10 * float(i) / boards.size()
		f.start = 0.16 + span * float(i) / boards.size(); f.dur = clampf(0.30 + 0.05 * p.size.length(), 0.32, 0.46); f.spin = (1.0 if i % 2 == 0 else -1.0) * (TAU if i % 4 == 0 else 0.0)
		f.out = to if to.dot(f.rest.origin - at.origin) > -0.3 else -to
		if flat: f.out = Vector3.UP
		f.node = _show(p, pt); j.flies.append(f)
	# nails and bolts follow their board, two blows each
	for p in parts:
		if not p.nail: continue
		var f := Fly.new(); f.part = p; f.rest = at * Transform3D(Basis.IDENTITY, p.centre)
		var b: Fly = index.get(parts[p.home]) if p.home >= 0 else null
		f.start = (b.start + b.dur + 0.04) if b != null else dur * 0.8; f.dur = 0.22
		var thin: int = p.size.min_axis_index(); var ax := Vector3.ZERO; ax[thin] = 1.0
		var o: Vector3 = at.basis * ax
		if b != null and o.dot(f.rest.origin - b.rest.origin) < 0.0: o = -o
		f.out = o; f.from = f.rest; f.node = _show(p, f.rest); f.node.visible = false; j.flies.append(f)
	return j

## a turn that lays a board of this size down flat, its length along x
static func _lying(s: Vector3) -> Basis:
	var lo := s.min_axis_index(); var hi := s.max_axis_index()
	if hi == lo: hi = (lo + 1) % 3
	# rows of the turn: where the long side, the thin side and the third one end up
	var r := [Vector3.ZERO, Vector3.ZERO]; r[0][hi] = 1.0; r[1][lo] = 1.0
	return Basis(r[0], r[1], r[0].cross(r[1])).transposed()

func _run(j: Job) -> void:
	for f in j.flies:
		if f.part.nail:
			var u: float = clampf((j.t - f.start) / f.dur, 0.0, 1.0)
			f.node.visible = u > 0.0
			var away: float = 0.045 * (1.0 - (0.55 * smoothstep(0.1, 0.3, u) + 0.45 * smoothstep(0.7, 0.9, u)))
			f.node.transform = Transform3D(f.rest.basis, f.rest.origin + f.out * away)
			if u >= 1.0 and not f.landed: f.landed = true
			continue
		if j.t < f.start:
			# falls into the heap, then waits its turn
			var k: float = clampf((j.t - f.drop) / 0.16, 0.0, 1.0)
			f.node.visible = j.t >= f.drop
			f.node.transform = Transform3D(f.from.basis, f.from.origin + Vector3(0, 0.7 * (1.0 - k * k), 0)); continue
		f.node.visible = true
		var u2: float = clampf((j.t - f.start) / f.dur, 0.0, 1.0)
		if u2 < 1.0:
			# up in an arc to just off its place, a turn on the way, then slammed in
			var a := smoothstep(0.0, 0.74, u2); var slam := pow(clampf((u2 - 0.74) / 0.26, 0.0, 1.0), 2.4)
			var hover: Vector3 = f.rest.origin + f.out * 0.22 * (1.0 - slam)
			var pos: Vector3 = f.from.origin.lerp(hover, a) + Vector3(0, sin(a * PI) * (0.45 + 0.25 * f.part.size.length()), 0)
			var q: Quaternion = f.from.basis.orthonormalized().get_rotation_quaternion().slerp(f.rest.basis.orthonormalized().get_rotation_quaternion(), smoothstep(0.05, 0.85, u2))
			var ax := Vector3.ZERO; ax[f.part.size.max_axis_index()] = 1.0
			var b := Basis(q) * Basis(ax, f.spin * (1.0 - smoothstep(0.0, 0.7, u2))) * Basis(Vector3(0, 0, 1), 0.16 * (1.0 - slam) * (1.0 if f.spin >= 0.0 else -1.0))
			f.node.transform = Transform3D(b, pos)
		else:
			if not f.landed: f.landed = true; _land(j, f)
			# it rings for a moment
			var s: float = j.t - f.start - f.dur; var ring := exp(-s * 13.0) * sin(s * 85.0) * 0.012
			f.node.transform = Transform3D(f.rest.basis * Basis(Vector3(0, 0, 1), ring * 0.8), f.rest.origin + f.out * absf(ring))

func _land(j: Job, f: Fly) -> void:
	var at: Vector3 = f.rest.origin; var heavy: float = clampf(f.part.size.length() / 2.2, 0.2, 1.4)
	var fx = game.get("fx"); var ends: Vector3 = f.rest.basis * (Vector3(f.part.size.x, 0, 0) * 0.45)
	match j.style:
		"metal":
			if fx != null: fx.sparks(at + ends, f.out + Vector3(0, 0.5, 0))
			_weld.position = at + ends + f.out * 0.25; _weld_t = 0.16
			if f.part.size.length() > 0.6: Sfx.play("hit_metal", {"pos": at, "volume": 0.35, "pitch": _rng.randf_range(0.7, 1.1)})
		"stone":
			if fx != null: fx.dust(at)
			Sfx.play("hit_wood", {"pos": at, "volume": 0.6, "pitch": 0.6})
		_:
			_chip(at + ends * _rng.randf_range(-1.0, 1.0), f.out, Color(0.58, 0.43, 0.27), 0.5)
			if fx != null and heavy > 0.7: fx.dust(at - Vector3(0, f.part.size.y * 0.4, 0))
			if f.part.size.length() > 0.5: Sfx.play("hit_wood", {"pos": at, "volume": 0.35 + 0.25 * heavy, "pitch": _rng.randf_range(0.8, 1.2)})
	_shake(at, 0.05 * heavy)

func _finish(at: Transform3D, p: Dictionary) -> void:
	# the whole thing takes its own weight: a small drop, a thud, dust from under it
	var fx = game.get("fx"); var c := at.origin
	if fx != null:
		for i in 5:
			var q := c + at.basis * Vector3((i - 2) * 0.45, 0, 0.2 if i % 2 == 0 else -0.2)
			fx.dust(Vector3(q.x, WorldData.ground_y(q.x, q.z, c.y + 0.5) + 0.08, q.z))
	_shake(c, 0.30)
	if is_instance_valid(p.node):
		var n: Node3D = p.node; n.position.y = 0.05
		var tw := n.create_tween(); tw.tween_property(n, "position:y", -0.012, 0.07).set_ease(Tween.EASE_IN); tw.tween_property(n, "position:y", 0.0, 0.16).set_trans(Tween.TRANS_ELASTIC).set_ease(Tween.EASE_OUT)

func _shake(at: Vector3, k: float) -> void:
	var p = game.get("player")
	if p == null: return
	var d: float = p.pos.distance_to(at)
	if d < 14.0: p.cam_shake = maxf(p.cam_shake, k * (1.0 - d / 14.0))

func _chip(at: Vector3, dir: Vector3, col: Color, k := 1.0) -> void:
	var p: CPUParticles3D = _chips[_chip_i]; _chip_i = (_chip_i + 1) % _chips.size()
	p.position = at; p.direction = (dir + Vector3(0, 0.6, 0)).normalized(); p.color = col
	p.initial_velocity_max = 1.6 + 3.4 * k; p.restart(); p.emitting = true

# ------------------------------------------------------------------ signals from sys_build
func _placed(p: Dictionary) -> void:
	if _hush > 0.0 or p.node == null: return
	p.node.set_meta("up", _clock)
	var at: Transform3D = p.model.global_transform
	if _job != null and _job.id == String(p.def_id) and _job.at.distance_to(at.origin) < 0.3:
		_drop_job(_job); _job = null; _finish(at, p); return
	# somebody else's work (or a piece put up at once): the show runs with the piece hidden until it is whole
	if game.player == null or game.player.pos.distance_squared_to(at.origin) > 3600.0 or _others.size() > 5: return
	var away: Vector3 = at.origin + at.basis.z * 2.5
	var j := start(String(p.def_id), at, 1.3, away if game.player.pos.distance_to(at.origin) > 8.0 else game.player.pos)
	if j.flies.is_empty(): return
	j.piece = p; p.node.visible = false; _others.append(j)

func _removed(p: Dictionary) -> void:
	for j in _others.duplicate():
		if is_same(j.piece, p): _drop_job(j); _others.erase(j)
	if _hush > 0.0 or p.node == null or not is_instance_valid(p.node) or game.player == null: return
	if _clock - float(p.node.get_meta("up", -9.0)) < 0.3 and float(p.hp) > 0.0: return          # handed over to another module as it went up
	var model: Node3D = p.model; var at := model.global_transform; var c := at.origin
	if game.player.pos.distance_squared_to(c) > 4900.0: return
	var parts := parts_of(String(p.def_id)); var style := style_of(String(p.def_id))
	if float(p.hp) <= 0.0:
		_burst(parts, at, _blow(c + Vector3(0, 1, 0)), style); return
	# taken down: from the top, one after another, back into the pack
	var boards: Array = parts.filter(func(q) -> bool: return not q.nail)
	boards.sort_custom(func(a, b) -> bool: return a.centre.y > b.centre.y)
	for i in boards.size():
		var t := at * Transform3D(Basis.IDENTITY, boards[i].centre)
		_taking.append({"node": _show(boards[i], t), "from": t, "t": 0.0, "dur": 0.42, "delay": 0.7 * i / boards.size(), "out": at.basis.z * (1.0 if at.basis.z.dot(game.player.pos - c) > 0.0 else -1.0), "gone": false, "style": style})

## where the blow came from: the nearest of the dead, or nowhere in particular
func _blow(at: Vector3) -> Vector3:
	var zs = game.get("zombies"); var best := 9.0; var dir := Vector3.ZERO
	if zs != null:
		for z in zs.list:
			var d: float = z.pos.distance_squared_to(at)
			if String(z.state) != "dead" and d < best: best = d; dir = at - z.pos
	dir.y = 0.0
	return dir.normalized() if dir.length() > 0.1 else Vector3(_rng.randf_range(-1, 1), 0, _rng.randf_range(-1, 1)).normalized()

func _burst(parts: Array, at: Transform3D, dir: Vector3, style: String) -> void:
	var fx = game.get("fx")
	if style == "stone":
		for p in parts:
			if p.nail: continue
			for c in _rubble(p):
				_loose(c, at * Transform3D(Basis.IDENTITY, c.centre), dir * _rng.randf_range(0.2, 1.7) * (0.4 + c.centre.y * 0.4) + Vector3(_rng.randf_range(-0.5, 0.5), _rng.randf_range(-0.4, 0.7), _rng.randf_range(-0.5, 0.5)), Vector3(_rng.randf_range(-3, 3), _rng.randf_range(-2, 2), _rng.randf_range(-3, 3)))
		for i in 9:
			if fx != null: fx.dust(at * Vector3(_rng.randf_range(-1, 1), 0.15 + (i % 3) * 0.7, _rng.randf_range(-0.4, 0.4)))
		_shake(at.origin, 1.0); return
	for p in parts:
		if p.nail: continue
		var t := at * Transform3D(Basis.IDENTITY, p.centre)
		_loose(p, t, dir * _rng.randf_range(0.8, 3.8) + Vector3(_rng.randf_range(-1.2, 1.2), _rng.randf_range(0.4, 3.0), _rng.randf_range(-1.2, 1.2)), Vector3(_rng.randf_range(-7, 7), _rng.randf_range(-5, 5), _rng.randf_range(-7, 7)))
	for i in 4:
		var q := at * Vector3(_rng.randf_range(-0.8, 0.8), 0.4 + i * 0.6, 0)
		if style == "wood": _chip(q, dir, Color(0.62, 0.47, 0.30), 1.0)
		elif fx != null and style == "metal": fx.sparks(q, dir)
		if fx != null: fx.dust(q)
	_shake(at.origin, 0.9)

var _crumbs: Dictionary = {}
## a slab broken into rough lumps: a jittered grid over its face, each cell a crooked block
func _rubble(p: Part) -> Array:
	if _crumbs.has(p): return _crumbs[p]
	var thin := p.size.min_axis_index(); var u := (thin + 1) % 3; var w := (thin + 2) % 3
	var out: Array = []
	if p.size[u] < 0.3 and p.size[w] < 0.3 or p.size[u] * p.size[w] < 0.12: out.append(p)
	else:
		var nu := clampi(int(round(p.size[u] / 0.42)), 1, 6); var nw := clampi(int(round(p.size[w] / 0.42)), 1, 6); var r := RandomNumberGenerator.new(); r.seed = 3 + int(p.size.length() * 100.0)
		var grid: Array = []
		for i in nu + 1:
			for k in nw + 1:
				var j := Vector2(0.0 if i == 0 or i == nu else r.randf_range(-0.3, 0.3), 0.0 if k == 0 or k == nw else r.randf_range(-0.3, 0.3))
				grid.append(Vector2(((i + j.x) / nu - 0.5) * p.size[u], ((k + j.y) / nw - 0.5) * p.size[w]))
		var mat := p.mesh.surface_get_material(0)
		for i in nu:
			for k in nw:
				var c4 := [grid[i * (nw + 1) + k], grid[(i + 1) * (nw + 1) + k], grid[(i + 1) * (nw + 1) + k + 1], grid[i * (nw + 1) + k + 1]]
				var mid: Vector2 = (c4[0] + c4[1] + c4[2] + c4[3]) * 0.25; var q := Part.new(); var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
				var lo := []; var hi := []
				for e in 4:
					# the break is not square to the face: one side a little smaller than the other
					var a3 := Vector3.ZERO; var b3 := Vector3.ZERO; var d: Vector2 = c4[e] - mid; var sh := r.randf_range(0.72, 0.98)
					a3[u] = d.x; a3[w] = d.y; a3[thin] = -p.size[thin] * 0.5; b3[u] = d.x * sh; b3[w] = d.y * sh; b3[thin] = p.size[thin] * 0.5
					lo.append(a3); hi.append(b3)
				var quads := [[lo[3], lo[2], lo[1], lo[0]], [hi[0], hi[1], hi[2], hi[3]]]
				for e in 4: quads.append([lo[e], lo[(e + 1) % 4], hi[(e + 1) % 4], hi[e]])
				for f in quads:
					var n: Vector3 = (f[2] - f[0]).cross(f[1] - f[0]).normalized(); var fc: Vector3 = (f[0] + f[1] + f[2] + f[3]) * 0.25
					var o: Array = f if n.dot(fc) >= 0.0 else [f[3], f[2], f[1], f[0]]; n = n if n.dot(fc) >= 0.0 else -n
					var tx := (o[1] - o[0] as Vector3).normalized(); var ty := n.cross(tx)
					for x in [0, 1, 2, 0, 2, 3]:
						st.set_normal(n); st.set_tangent(Plane(tx, 1.0)); st.set_uv(Vector2(o[x].dot(tx), o[x].dot(ty)) * 0.5); st.add_vertex(o[x])
				q.mesh = st.commit(); q.mesh.surface_set_material(0, mat); q.size = Vector3.ZERO; q.size[thin] = p.size[thin]
				q.size[u] = maxf(absf(c4[0].x - c4[2].x), absf(c4[1].x - c4[3].x)); q.size[w] = maxf(absf(c4[0].y - c4[2].y), absf(c4[1].y - c4[3].y))
				q.centre = p.centre; q.centre[u] += mid.x; q.centre[w] += mid.y; out.append(q)
	_crumbs[p] = out
	return out

func _loose(p: Part, t: Transform3D, v: Vector3, w: Vector3) -> void:
	var b := Bit.new(); b.node = _show(p, t); b.v = v; b.w = w; b.half = p.size * 0.5; b.life = _rng.randf_range(9.0, 16.0)
	_bits.append(b)
	while _bits.size() > MAX_DEBRIS: _bits[0].node.queue_free(); _bits.remove_at(0)

func _hit(p: Dictionary, dmg: float) -> void:
	if p.node == null or not is_instance_valid(p.node) or game.player == null or p.model == null: return
	var c: Vector3 = p.model.global_transform.origin + Vector3(0, 1.1, 0)
	if game.player.pos.distance_squared_to(c) > 1600.0: return
	var dir := _blow(c); var at := c - dir * 0.12 + Vector3(0, _rng.randf_range(-0.5, 0.6), 0) + dir.cross(Vector3.UP) * _rng.randf_range(-0.7, 0.7)
	if style_of(String(p.def_id)) == "wood": _chip(at, -dir, Color(0.62, 0.47, 0.30), clampf(dmg / 30.0, 0.3, 1.0))
	elif game.get("fx") != null: game.fx.sparks(at, -dir)
	_shake(c, 0.12)
	_dress(p)

# ------------------------------------------------------------------ standing damage
func _level(p: Dictionary) -> int:
	var k: float = float(p.hp) / maxf(1.0, float(p.max_hp))
	return 2 if k < 0.34 else (1 if k < 0.67 else 0)

## Shows a piece as battered as it is: the same boards knocked askew, and some of them gone.
func _dress(p: Dictionary) -> void:
	if p.destroyed or p.node == null or not is_instance_valid(p.node) or p.model == null: return
	var lv := _level(p); var was: int = int(p.node.get_meta("worn", 0))
	if lv == was: return
	p.node.set_meta("worn", lv)
	var old := (p.node as Node3D).get_node_or_null("Worn")
	if old != null: old.name = "Gone"; old.queue_free()
	p.model.visible = lv == 0
	if lv == 0: return
	var parts := parts_of(String(p.def_id)); var r := RandomNumberGenerator.new(); r.seed = int(p.id) * 97 + 5
	var by := {}; var live: bool = was < lv and _hush <= 0.0; var gone := {}; var knock := {}
	for i in parts.size():
		var q: Part = parts[i]
		if q.nail: continue
		var tough: bool = q.size.y > 1.4 or q.size.length() < 0.25; var x := r.randf(); var t := Transform3D(Basis.IDENTITY, q.centre)
		var ax := Vector3.ZERO; ax[q.size.min_axis_index()] = 1.0
		var a := r.randf_range(-1.0, 1.0); var end := r.randf() < 0.5
		if not tough and lv == 2 and x < 0.2:
			gone[i] = true
			if live: _loose(q, p.model.global_transform * t, _blow(p.model.global_position) * r.randf_range(0.5, 2.0) + Vector3(0, 1.0, 0), Vector3(r.randf_range(-6, 6), 0, r.randf_range(-6, 6)))
			continue
		if x < (0.30 if lv == 1 else 0.62):
			# swings on the nails still holding one end
			var hinge := Vector3.ZERO; var lng := q.size.max_axis_index(); hinge[lng] = q.size[lng] * (0.42 if end else -0.42)
			var turn := Basis(ax, a * (0.025 if tough else (0.07 if lv == 1 else 0.24))) * Basis(Vector3(0, 1, 0), (0.0 if tough else r.randf_range(-0.05, 0.05) * lv))
			t = Transform3D(turn, q.centre + hinge - turn * hinge + ax * (0.0 if tough else r.randf_range(0.0, 0.03)))
			knock[i] = t
		var m := q.mesh.surface_get_material(0)
		if not by.has(m): by[m] = SurfaceTool.new()
		by[m].append_from(q.mesh, 0, t)
	for q2 in parts:
		if not q2.nail or gone.has(q2.home): continue
		var t2 := Transform3D(Basis.IDENTITY, q2.centre)
		if knock.has(q2.home): t2 = knock[q2.home] * Transform3D(Basis.IDENTITY, q2.centre - parts[q2.home].centre)
		var m2: Material = q2.mesh.surface_get_material(0)
		if not by.has(m2): by[m2] = SurfaceTool.new()
		by[m2].append_from(q2.mesh, 0, t2)
	var worn := Node3D.new(); worn.name = "Worn"; worn.transform = p.model.transform; p.node.add_child(worn)
	for m3 in by:
		var mi := MeshInstance3D.new(); mi.mesh = by[m3].commit(); mi.material_override = m3; worn.add_child(mi)

# ------------------------------------------------------------------ every frame
func mod_process(dt: float, _dt_min: float, _ui_open: bool) -> void:
	_hush = maxf(0.0, _hush - dt); _clock += dt
	if build == null: return
	_watch_placer()
	if _job != null:
		_job.t = float(game.action.t) if game.action != null else _job.t + dt
		_run(_job)
	for j in _others.duplicate():
		j.t += dt; _run(j)
		if j.t >= j.dur + 0.1:
			var p = j.piece; _drop_job(j); _others.erase(j)
			if p != null and not p.destroyed: _finish(p.model.global_transform, p)
	_fetch(dt); _tumble(dt)
	_weld_t = maxf(0.0, _weld_t - dt); _weld.visible = _weld_t > 0.0
	if _weld.visible: _weld.light_energy = _rng.randf_range(1.5, 7.0) * (0.3 if Settings.v("reduce_flash") else 1.0)
	_look_t -= dt
	if _look_t <= 0.0:
		_look_t = 0.5
		for p in build.list:
			if p.node != null and is_instance_valid(p.node) and _level(p) != int(p.node.get_meta("worn", 0)) and game.player.pos.distance_squared_to(p.node.global_position + Vector3(float(p.cx), float(p.y), float(p.cz))) < 6400.0: _dress(p)

## a job begins when the placer starts hammering, and falls apart when it is given up
func _watch_placer() -> void:
	var pl = build.placer; var pend = pl._pending if pl != null else null
	if _job == null and pend != null and game.action != null:
		var kind := String(build.defs[pend.id].kind); var edge: bool = build.EDGE_KINDS.has(kind)
		var b := Basis(Vector3.UP, (PI / 2.0 if int(pend.axis) == 1 else 0.0) if edge else int(pend.rot) * PI / 2.0)
		_job = start(String(pend.id), Transform3D(b, Vector3(float(pend.cx), float(pend.y), float(pend.cz))), float(game.action.dur), game.player.pos)
		if pl._ghost != null: pl._paint(pl._ghost, _faint())
	elif _job != null and (pend == null or game.action == null):
		for f in _job.flies:
			if f.part.nail or not f.node.visible: f.node.queue_free(); continue
			var bit := Bit.new(); bit.node = f.node; bit.half = f.part.size * 0.5; bit.v = Vector3(_rng.randf_range(-0.6, 0.6), 0.4, _rng.randf_range(-0.6, 0.6)); bit.w = Vector3(_rng.randf_range(-3, 3), 0, _rng.randf_range(-3, 3)); bit.life = 1.6; _bits.append(bit)
		_job.flies = []; _job = null
		if pl != null and pl._ghost != null: pl._ghost_ok = not pl.valid          # its usual colour again

var _faint_mat: StandardMaterial3D
func _faint() -> Material:
	if _faint_mat == null:
		_faint_mat = StandardMaterial3D.new(); _faint_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; _faint_mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; _faint_mat.albedo_color = Color(0.45, 0.82, 1.0, 0.07)
	return _faint_mat

func _fetch(dt: float) -> void:
	if _taking.is_empty(): return
	var to: Vector3 = game.player.pos + Vector3(0, 0.95, 0)
	for i in range(_taking.size() - 1, -1, -1):
		var q: Dictionary = _taking[i]; q.t += dt
		var u: float = clampf((q.t - q.delay) / q.dur, 0.0, 1.0)
		if u <= 0.0: continue
		if not q.gone:
			q.gone = true
			if q.style == "wood": _chip(q.from.origin, q.out, Color(0.58, 0.43, 0.27), 0.3)
			elif game.get("fx") != null: game.fx.sparks(q.from.origin, q.out)
			if i % 4 == 0: Sfx.play("hit_wood", {"pos": q.from.origin, "volume": 0.4, "pitch": _rng.randf_range(0.9, 1.4)})
		var a := smoothstep(0.15, 1.0, u)
		q.node.transform = Transform3D(Basis(Vector3(0.3, 1, 0.2).normalized(), a * 4.0) * q.from.basis * Basis.from_scale(Vector3.ONE * lerpf(1.0, 0.10, sqrt(a))), q.from.origin.lerp(to, a) + q.out * 0.3 * sin(u * PI) + Vector3(0, 0.22 * sin(a * PI), 0))
		if u >= 1.0: q.node.queue_free(); _taking.remove_at(i)

func _tumble(dt: float) -> void:
	for i in range(_bits.size() - 1, -1, -1):
		var b: Bit = _bits[i]; b.life -= dt
		if b.life <= 0.0:
			# sinks away once nobody has touched it for a while
			b.node.position.y -= dt * 0.25
			if b.life < -1.0: b.node.queue_free(); _bits.remove_at(i)
			continue
		if b.still: continue
		b.v.y -= 9.8 * dt; var p := b.node.position + b.v * dt
		var bs := b.node.basis
		if b.w.length_squared() > 1e-6: bs = (Basis(b.w.normalized(), b.w.length() * dt) * bs).orthonormalized()
		# how far its lowest corner hangs below its middle
		var low := absf(bs.x.y) * b.half.x + absf(bs.y.y) * b.half.y + absf(bs.z.y) * b.half.z
		var g := WorldData.ground_y(p.x, p.z, p.y + 0.4) + low
		if p.y < g and b.v.y < 0.0:
			p.y = g
			if b.v.y < -1.6 and b.knocks < 3: Sfx.play("hit_wood", {"pos": p, "volume": clampf(-b.v.y * 0.06, 0.05, 0.4), "pitch": _rng.randf_range(0.7, 1.3)})
			b.knocks += 1; b.v = Vector3(b.v.x * 0.55, -b.v.y * 0.24, b.v.z * 0.55); b.w *= 0.5
			# it falls over onto its flat side
			var flat := b.half.min_axis_index(); var up: Vector3 = bs[flat] * (1.0 if bs[flat].y >= 0.0 else -1.0); var tip := up.cross(Vector3.UP)
			if tip.length() > 0.02: b.w += tip * 5.0
			if b.v.length() < 0.35 and tip.length() < 0.12:
				bs = (Basis(Quaternion(up, Vector3.UP)) * bs).orthonormalized(); p.y = WorldData.ground_y(p.x, p.z, p.y + 0.4) + b.half[flat]; b.still = true
			elif b.knocks > 30: b.still = true
		b.node.transform = Transform3D(bs, p)
