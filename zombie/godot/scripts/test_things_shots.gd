extends "res://scripts/test_home_shots.gd"
## Pictures of loose things:  -s res://scripts/test_things_shots.gd -- --out=DIR --views=laid,place,look,heap [--items=a,b]
var th

func _go(kind := "table") -> Object:
	th = game.modules.sys_things; load("res://scripts/prop_shape.gd").finish(); hour(13)
	var f = _with(kind); front(f, 0.45); aim(f.at(Vector3(0, 0.75, 0.1)))
	for l in home.lights.lamps: if l.b == f.b: l.on = true
	home.lights.changed(); await frames(60); return f

func _items(d: String) -> Array:
	for a in OS.get_cmdline_user_args(): if a.begins_with("--items="): return a.substr(8).split(",")
	return d.split(",")

## a kitchen table with a good many things on it
func _laid() -> void:
	var f = await _go(); var Inv = load("res://scripts/inventory.gd"); var sh = load("res://scripts/prop_shape.gd").of(f.kind); var rng := RandomNumberGenerator.new(); rng.seed = 4
	for id in _items("canned_beans,apple,novel,bourbon,bread,pistol,cereal,knife,soda,magazine,jar"):
		var b := Basis(Vector3.UP, rng.randf_range(-0.7, 0.7)); var h: Vector3 = th._half(id, b)
		for g in sh.spots(rng, Vector2(h.x, h.z), h.y * 2.0, 30, 0.6):
			if g.z > -0.2 and th._fits(id, f.at(g), b, f) == "": th._show(th.add(Inv.make_stack(id), f.at(g), b)); break
	aim(f.at(Vector3(0, 0.72, 0.15))); await snap("laid", 20)
	stand(f.pos + f.basis.z * 0.9, f.pos.y); p.pitch -= 0.1; await snap("laid2", 6)

func _shelf() -> void:
	var f = await _go("bookshelf"); aim(f.at(Vector3(0, 1.2, 0))); await snap("shelf", 30)
	f = await _go("shop_shelf"); front(f, 0.8); aim(f.at(Vector3(0, 1.0, 0))); await snap("shop", 30)

func _place() -> void:
	var f = await _go(); p.inv.add("canned_beans", 2); th.place_from_pack(int(p.inv.find("canned_beans").uid)); aim(f.at(Vector3(0.1, 0.77, 0.2))); await snap("place", 20); th.set_down(); await snap("placed_thing", 12)

func _look() -> void:
	await _go()
	for id in _items("canned_beans,pistol,axe,novel"):
		p.inv.add(id, 1); var s = p.inv.find(id); th.inspect(s); await frames(40); th.look.rot = Vector2(0.45, 0.35); await snap("look_" + id, 6); th.end_look(); await frames(20)

func _heap() -> void:
	await _go(); stand(Vector3(-168, 0, -186), W.height_at(-168, -186)); p.pitch = -0.7
	for id in _items("plank,log,nails,hoodie,duffel,iron_ingot"):
		p.inv.add(id, 6); var s = p.inv.find(id); game.drop_stack(int(s.uid), 6); await frames(70)
	await snap("heap", 60)
