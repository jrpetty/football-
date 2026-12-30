extends SceneTree
## Film strips of the building animations, without the world:
##   -s res://scripts/test_build_fx.gd -- --out=DIR --id=wood_wall --mode=up|burst|worn|down [--n=8]
class Placer extends RefCounted:
	var _pending = null; var _ghost = null; var valid := true; var _ghost_ok := true
	func _paint(_a, _b) -> void: pass
class Build extends Node3D:
	signal piece_placed(p); signal piece_removed(p); signal piece_hit(p, d)
	const EDGE_KINDS := ["wall", "window_wall", "doorway", "gate"]
	var defs := {}; var list: Array = []; var placer := Placer.new(); var mats
	func make_model(id: String) -> Node3D:
		var n: Node3D = load("res://assets/models/pieces/%s.glb" % id).instantiate(); mats.apply(n); return n
class Man extends RefCounted:
	var pos := Vector3(0.6, 0, 3.4); var cam_shake := 0.0
class Stub extends RefCounted:
	var modules := {}; var action = null; var player := Man.new(); var fx; var zombies = null

var out := "/tmp"; var id := "wood_wall"; var mode := "up"; var n := 8; var dur := 2.0
func _initialize() -> void:
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--out="): out = a.substr(6)
		if a.begins_with("--id="): id = a.substr(5)
		if a.begins_with("--mode="): mode = a.substr(7)
		if a.begins_with("--n="): n = int(a.substr(4))
	_run.call_deferred()

func _run() -> void:
	var w := Node3D.new(); root.add_child(w)
	var WD = root.get_node("WorldData"); WD.heights.fill(0.0); WD.floors.clear()
	var env := WorldEnvironment.new(); var e := Environment.new(); e.background_mode = Environment.BG_SKY; var sky := Sky.new(); var psm := ProceduralSkyMaterial.new(); psm.ground_bottom_color = Color(0.2, 0.19, 0.15); sky.sky_material = psm; e.sky = sky; e.ambient_light_source = Environment.AMBIENT_SOURCE_SKY; e.tonemap_mode = Environment.TONE_MAPPER_AGX; env.environment = e; w.add_child(env)
	var sun := DirectionalLight3D.new(); sun.rotation = Vector3(-0.9, 0.6, 0); sun.light_energy = 1.6; sun.shadow_enabled = true; w.add_child(sun)
	var fl := MeshInstance3D.new(); var pm := PlaneMesh.new(); pm.size = Vector2(30, 30); fl.mesh = pm; var gm := StandardMaterial3D.new(); gm.albedo_color = Color(0.21, 0.19, 0.13); gm.roughness = 1.0; fl.material_override = gm; w.add_child(fl)
	var cam := Camera3D.new(); cam.fov = 60; cam.position = Vector3(1.7, 1.7, 4.4); w.add_child(cam); cam.look_at(Vector3(0.1, 1.15, 0.2)); cam.current = true
	var g := Stub.new(); g.fx = load("res://scripts/fx.gd").new(); w.add_child(g.fx)
	var b := Build.new(); b.mats = load("res://scripts/mats.gd"); w.add_child(b); g.modules["sys_build"] = b
	b.defs[id] = {"kind": "wall" if "wall" in id or "door" in id else "foundation"}
	var fx = load("res://scripts/build_fx.gd").new(); fx.game = g; w.add_child(fx); fx.mod_started(true); fx._hush = 0.0
	var pics: Array = []; var p := {"id": 7, "def_id": id, "hp": 100.0, "max_hp": 100.0, "destroyed": false, "node": null, "model": null, "cx": 0.0, "cy": 0.0, "y": 0.0, "cz": 0.0}
	if mode == "up":
		b.placer._pending = {"id": id, "axis": 0, "rot": 0, "cx": 0.0, "y": 0.0, "cz": 0.0}; g.action = {"t": 0.0, "dur": dur}
	else: _stand(b, p)
	if mode == "burst": p.hp = 0.0; p.destroyed = true; b.piece_removed.emit(p); p.node.visible = false
	if mode == "down": p.destroyed = true; b.piece_removed.emit(p); p.node.visible = false
	var total := dur + 0.35 if mode == "up" else (2.4 if mode == "burst" else 1.2); var step := 1.0 / 60.0; var t := 0.0; var k := 0
	for i in n:
		if mode == "worn":
			p.hp = [100.0, 55.0, 20.0, 90.0][i % 4]; b.piece_hit.emit(p, 10.0); fx.mod_process(0.5, 0.0, false)
		else:
			var goal := total * (i + 0.6) / n
			while t < goal:
				t += step
				if mode == "up" and g.action != null:
					g.action.t = t
					if t >= dur: b.placer._pending = null; _stand(b, p); g.action = null; b.piece_placed.emit(p)
				fx.mod_process(step, 0.0, false)
		for q in 2: await process_frame
		await RenderingServer.frame_post_draw
		pics.append(root.get_texture().get_image()); k += 1
	var W0: int = pics[0].get_width(); var H0: int = pics[0].get_height(); var c := 4
	var im := Image.create(W0 * c, H0 * ceili(float(n) / c), false, Image.FORMAT_RGB8)
	for i in n: pics[i].convert(Image.FORMAT_RGB8); im.blit_rect(pics[i], Rect2i(0, 0, W0, H0), Vector2i((i % c) * W0, (i / c) * H0))
	DirAccess.make_dir_recursive_absolute(out); im.save_jpg("%s/%s_%s.jpg" % [out, id, mode], 0.9); print("SAVED parts ", fx.parts_of(id).size(), " bits ", fx._bits.size()); quit()

func _stand(b, p: Dictionary) -> void:
	p.model = b.make_model(id); p.node = Node3D.new(); p.node.add_child(p.model); b.add_child(p.node); b.list.append(p)
