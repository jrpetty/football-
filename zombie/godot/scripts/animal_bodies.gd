extends Node3D
## Draws every animal: one MultiMesh per kind, posed in the vertex shader from skeleton frames baked by
## zombie/scripts/godot-export/animal_bake.py (data/animal_bodies.*). Nothing is posed on the CPU; per body and
## frame there is one transform and one small colour to write.
##
##   var b = bodies.add("doe", {"bright": 1.0, "warm": 0.2, "scale": 1.0})
##   bodies.play(b, "walk", 0.25)              # cross-fades from whatever it was doing
##   bodies.step(b, dt, metres_moved)          # gaits turn over with the distance walked, so feet stay put
##   bodies.place(b, pos, yaw, slope_ahead, slope_left)
##   bodies.remove(b)

const DATA := "res://data/animal_bodies"
const SHELLS := 7
const FUR_NEAR := 13.0

class Body:
	var set_i := 0
	var slot := 0
	var model := ""
	var rig: Dictionary
	var clip := ""
	var ci := 0
	var info: Dictionary
	var phase := 0.0
	var ci2 := 0
	var phase2 := 0.0
	var info2: Dictionary
	var fade := 0.0              # 1 just after a change .. 0
	var fade_rate := 4.0
	var rate := 1.0
	var scale := 1.0
	var bright := 1.0
	var warm := 0.0
	var look := 0.0
	var blood := 0.0
	var done := false            # a clip that does not loop has reached its end
	var xf := Transform3D.IDENTITY
	var shown := true
	var fur := -1                # its slot among the furry ones, while it is close

class Kind:
	var name := ""
	var rig: Dictionary
	var mm: MultiMesh
	var node: MultiMeshInstance3D
	var fur_mm: MultiMesh
	var fur_node: MultiMeshInstance3D
	var bodies: Array = []       # slot -> Body or null
	var free: Array[int] = []
	var fur_n := 0
	var size := Vector3.ONE

static var _meta: Dictionary = {}
static var _rig_tex: Dictionary = {}
static var _meshes: Dictionary = {}

var kinds: Dictionary = {}
var fur := true
var cam_pos := Vector3.ZERO

static func meta() -> Dictionary:
	if _meta.is_empty():
		_meta = JSON.parse_string(FileAccess.get_file_as_string(DATA + ".json"))
		for r in _meta.rigs:
			var i := 0
			for c in _meta.rigs[r].clips:
				_meta.rigs[r].clips[c]["i"] = i
				_meta.rigs[r].clips[c]["name"] = c
				i += 1
	return _meta

static func _floats(f: FileAccess, at: int, n: int) -> PackedFloat32Array:
	f.seek(at); return f.get_buffer(n * 4).to_float32_array()

static func _v3(a: PackedFloat32Array) -> PackedVector3Array:
	var o := PackedVector3Array(); o.resize(a.size() / 3)
	for i in o.size(): o[i] = Vector3(a[i * 3], a[i * 3 + 1], a[i * 3 + 2])
	return o

## the mesh, and the shells of its loose coat, for one model
static func meshes(model: String) -> Array:
	if _meshes.has(model):
		return _meshes[model]
	var e: Dictionary = meta().models[model]
	var f := FileAccess.open(DATA + ".bin", FileAccess.READ)
	var nv := int(e.nv)
	var pos := _v3(_floats(f, int(e.pos), nv * 3)); var nrm := _v3(_floats(f, int(e.nrm), nv * 3))
	f.seek(int(e.col)); var col8 := f.get_buffer(nv * 4)
	var col := PackedFloat32Array(); col.resize(nv * 4)
	for i in nv * 4: col[i] = col8[i] / 255.0
	var uv4 := _floats(f, int(e.uv), nv * 4)
	var bone := _floats(f, int(e.bone), nv * 4); var wt := _floats(f, int(e.wt), nv * 4)
	f.seek(int(e.idx)); var idx := f.get_buffer(int(e.nt) * 12).to_int32_array()
	var uv := PackedVector2Array(); var uv2 := PackedVector2Array(); uv.resize(nv); uv2.resize(nv)
	for i in nv:
		uv[i] = Vector2(uv4[i * 4], uv4[i * 4 + 1]); uv2[i] = Vector2(uv4[i * 4 + 2], 0.0)
	var fmt := (Mesh.ARRAY_CUSTOM_RGBA_FLOAT << Mesh.ARRAY_FORMAT_CUSTOM0_SHIFT) | (Mesh.ARRAY_CUSTOM_RGBA_FLOAT << Mesh.ARRAY_FORMAT_CUSTOM1_SHIFT) | (Mesh.ARRAY_CUSTOM_RGBA_FLOAT << Mesh.ARRAY_FORMAT_CUSTOM2_SHIFT)
	var arr := []; arr.resize(Mesh.ARRAY_MAX)
	arr[Mesh.ARRAY_VERTEX] = pos; arr[Mesh.ARRAY_NORMAL] = nrm; arr[Mesh.ARRAY_TEX_UV] = uv; arr[Mesh.ARRAY_TEX_UV2] = uv2
	arr[Mesh.ARRAY_CUSTOM0] = bone; arr[Mesh.ARRAY_CUSTOM1] = wt; arr[Mesh.ARRAY_CUSTOM2] = col; arr[Mesh.ARRAY_INDEX] = idx
	var skin := ArrayMesh.new(); skin.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arr, [], {}, fmt)
	# the coat: only triangles with some length of hair on them, once per shell
	var hairy := PackedInt32Array()
	for t in range(0, idx.size(), 3):
		if maxf(uv[idx[t]].x, maxf(uv[idx[t + 1]].x, uv[idx[t + 2]].x)) > 0.006:
			hairy.append(idx[t]); hairy.append(idx[t + 1]); hairy.append(idx[t + 2])
	var coat: ArrayMesh = null
	if hairy.size() > 60:
		var p2 := PackedVector3Array(); var n2 := PackedVector3Array(); var a2 := PackedVector2Array(); var b2 := PackedVector2Array()
		var c0 := PackedFloat32Array(); var c1 := PackedFloat32Array(); var c2 := PackedFloat32Array(); var i2 := PackedInt32Array()
		for s in SHELLS:
			var t := (s + 1.0) / SHELLS
			var u := uv2.duplicate()
			for i in nv: u[i].y = t
			p2.append_array(pos); n2.append_array(nrm); a2.append_array(uv); b2.append_array(u)
			c0.append_array(bone); c1.append_array(wt); c2.append_array(col)
			for q in hairy: i2.append(q + s * nv)
		var ar := []; ar.resize(Mesh.ARRAY_MAX)
		ar[Mesh.ARRAY_VERTEX] = p2; ar[Mesh.ARRAY_NORMAL] = n2; ar[Mesh.ARRAY_TEX_UV] = a2; ar[Mesh.ARRAY_TEX_UV2] = b2
		ar[Mesh.ARRAY_CUSTOM0] = c0; ar[Mesh.ARRAY_CUSTOM1] = c1; ar[Mesh.ARRAY_CUSTOM2] = c2; ar[Mesh.ARRAY_INDEX] = i2
		coat = ArrayMesh.new(); coat.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, ar, [], {}, fmt)
	_meshes[model] = [skin, coat]
	return _meshes[model]

static func _rig(name: String) -> ImageTexture:
	if not _rig_tex.has(name):
		var r: Dictionary = meta().rigs[name]
		var f := FileAccess.open(DATA + ".bin", FileAccess.READ)
		f.seek(int(r.data))
		_rig_tex[name] = ImageTexture.create_from_image(Image.create_from_data(int(r.w), int(r.h), false, Image.FORMAT_RGBAF, f.get_buffer(int(r.w) * int(r.h) * 16)))
	return _rig_tex[name]

func _material(path: String, rig: String, model: String) -> ShaderMaterial:
	var m := ShaderMaterial.new(); m.shader = load(path)
	m.set_shader_parameter("rig_tex", _rig(rig))
	var info := PackedVector4Array(); info.resize(24)
	var clips: Dictionary = meta().rigs[rig].clips
	for c in clips:
		info[int(clips[c].i)] = Vector4(float(clips[c].row), float(clips[c].n), 1.0 if clips[c].loop else 0.0, 0.0)
	m.set_shader_parameter("clip_info", info)
	var np = meta().models[model].get("neck", [0.0, 0.9, 0.4])
	m.set_shader_parameter("neck_pivot", Vector3(np[0], np[1], np[2]))
	return m

func _new_mm(mesh: Mesh, mat: Material, n: int, shadow: bool) -> Array:
	var mm := MultiMesh.new()
	mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_colors = true; mm.use_custom_data = true
	mm.mesh = mesh; mm.instance_count = n; mm.visible_instance_count = 0
	mm.custom_aabb = AABB(Vector3(-450, -60, -450), Vector3(900, 240, 900))
	var mi := MultiMeshInstance3D.new(); mi.multimesh = mm; mi.material_override = mat
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_ON if shadow else GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(mi)
	return [mm, mi]

func _kind(model: String) -> Kind:
	if kinds.has(model):
		return kinds[model]
	var k := Kind.new(); k.name = model
	var e: Dictionary = meta().models[model]
	k.rig = meta().rigs[String(e.rig)]
	k.size = Vector3(e.size[0], e.size[1], e.size[2])
	var ms := meshes(model)
	var a := _new_mm(ms[0], _material("res://shaders/animal.gdshader", String(e.rig), model), 16, true)
	k.mm = a[0]; k.node = a[1]
	if ms[1] != null:
		var b := _new_mm(ms[1], _material("res://shaders/animal_fur.gdshader", String(e.rig), model), 8, false)
		k.fur_mm = b[0]; k.fur_node = b[1]
	kinds[model] = k
	return k

func add(model: String, opts: Dictionary = {}) -> Body:
	var k := _kind(model)
	var b := Body.new()
	b.model = model; b.rig = k.rig
	b.scale = float(opts.get("scale", 1.0)); b.bright = float(opts.get("bright", 1.0)); b.warm = float(opts.get("warm", 0.0))
	if k.free.is_empty():
		b.slot = k.bodies.size(); k.bodies.append(b)
		if k.bodies.size() > k.mm.instance_count:
			k.mm.instance_count = k.mm.instance_count * 2        # clears the lot: write every one again
			k.mm.visible_instance_count = k.bodies.size()
			for q in k.bodies:
				if q != null and q != b: _write(k, q)
	else:
		b.slot = k.free.pop_back(); k.bodies[b.slot] = b
	k.mm.visible_instance_count = k.bodies.size()
	play(b, String(k.rig.clips.keys()[0]), 0.0)
	_write(k, b)
	return b

func remove(b: Body) -> void:
	var k: Kind = kinds[b.model]
	if b.slot >= k.bodies.size() or k.bodies[b.slot] != b:
		return
	k.mm.set_instance_transform(b.slot, Transform3D(Basis.from_scale(Vector3.ONE * 0.0001), Vector3(0, -500, 0)))
	k.bodies[b.slot] = null; k.free.append(b.slot)

func clear() -> void:
	for n in kinds:
		var k: Kind = kinds[n]
		k.bodies.clear(); k.free.clear(); k.mm.visible_instance_count = 0
		if k.fur_mm != null: k.fur_mm.visible_instance_count = 0

func has_clip(b: Body, clip: String) -> bool:
	return b.rig.clips.has(clip)

func play(b: Body, clip: String, fade := 0.25, rate := 1.0, restart := false, at := -1.0) -> void:
	b.rate = rate
	if b.clip == clip and not restart:
		return
	var inf: Dictionary = b.rig.clips[clip]
	if fade > 0.0 and b.clip != "":
		b.ci2 = b.ci; b.phase2 = b.phase; b.info2 = b.info
		b.fade = 1.0; b.fade_rate = 1.0 / fade
		# from one gait into another the legs carry on where they were
		b.phase = b.phase if float(inf.stride) > 0.0 and float(b.info.stride) > 0.0 else 0.0
	else:
		b.fade = 0.0; b.phase = 0.0
	if at >= 0.0: b.phase = at
	b.clip = clip; b.ci = int(inf.i); b.info = inf; b.done = false

func step(b: Body, dt: float, moved: float) -> void:
	var st := float(b.info.stride)
	if st > 0.0: b.phase = fposmod(b.phase + moved / (st * b.scale), 1.0)
	else:
		b.phase += dt * b.rate / float(b.info.dur)
		if b.info.loop: b.phase = fposmod(b.phase, 1.0)
		elif b.phase >= 1.0: b.phase = 1.0; b.done = true
	if b.fade > 0.0:
		b.fade = maxf(0.0, b.fade - dt * b.fade_rate)
		var s2 := float(b.info2.stride)
		if s2 > 0.0: b.phase2 = fposmod(b.phase2 + moved / (s2 * b.scale), 1.0)
		elif b.info2.loop: b.phase2 = fposmod(b.phase2 + dt / float(b.info2.dur), 1.0)

## stand the body on the ground: the slope runs through it as a shear, so legs stay upright on a hillside
func place(b: Body, pos: Vector3, yaw: float, ahead := 0.0, left := 0.0) -> void:
	var s := b.scale; var sn := sin(yaw) * s; var cs := cos(yaw) * s
	b.xf = Transform3D(Basis(Vector3(cs, left * s, -sn), Vector3(0, s, 0), Vector3(sn, ahead * s, cs)), pos)
	_write(kinds[b.model], b)

func place_xf(b: Body, xf: Transform3D) -> void:
	b.xf = xf; _write(kinds[b.model], b)

func hide_body(b: Body) -> void:
	if b.shown:
		b.shown = false
		kinds[b.model].mm.set_instance_transform(b.slot, Transform3D(Basis.from_scale(Vector3.ONE * 0.0001), Vector3(0, -500, 0)))

func _write(k: Kind, b: Body) -> void:
	b.shown = true
	var f := b.fade * b.fade * (3.0 - 2.0 * b.fade)
	k.mm.set_instance_transform(b.slot, b.xf)
	k.mm.set_instance_custom_data(b.slot, Color(b.ci + 64 * b.ci2, b.phase, b.phase2, f))
	k.mm.set_instance_color(b.slot, Color(b.bright, b.warm, b.look, b.blood))

## once a frame, after every body is placed: the few close by get their loose coat
func flush(cam: Vector3) -> void:
	for n in kinds:
		var k: Kind = kinds[n]
		if k.fur_mm == null: continue
		var c := 0
		if fur:
			for b in k.bodies:
				if b != null and b.shown and c < 8 and b.xf.origin.distance_squared_to(cam) < FUR_NEAR * FUR_NEAR:
					var f: float = b.fade * b.fade * (3.0 - 2.0 * b.fade)
					k.fur_mm.set_instance_transform(c, b.xf)
					k.fur_mm.set_instance_custom_data(c, Color(b.ci + 64 * b.ci2, b.phase, b.phase2, f))
					k.fur_mm.set_instance_color(c, Color(b.bright, b.warm, b.look, b.blood))
					c += 1
		if k.fur_mm.visible_instance_count != c: k.fur_mm.visible_instance_count = c
