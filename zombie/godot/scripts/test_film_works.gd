extends "res://scripts/auto_shots.gd"
## The film's takes of the works. See test_film_rig.gd.
const Rig := preload("res://scripts/test_film_rig.gd")
var _film = null
func film():
	if _film == null: _film = Rig.new(self, g, out)
	return _film

func v_line() -> void:
	var R = film(); var m := factory(); R.prepare(); time_of(10.5); R.clear_hands(); await live(2.0); a.advance(60.0); await live(1.5); smoke(); var y: float = m.cup.y
	R.stand(at(3, 7)); await R.fly("line", at(9, 9) + Vector3(0, y + 6.5, 0), at(0, 0) + Vector3(0, y + 1.0, 0), at(-2, 7) + Vector3(0, y + 3.4, 0), at(-4, 0) + Vector3(0, y + 1.6, 0), 3.8, 58.0)
	if "press" in arg("views", ""): R.stand(at(2, -4)); await R.fly("press", at(1, -4) + Vector3(0, y + 1.5, 0), at(-1, 0) + Vector3(0, y + 1.4, 0), at(-1, -3) + Vector3(0, y + 1.5, 0), at(-1, 0) + Vector3(0, y + 1.3, 0), 2.4, 55.0)

func v_raise() -> void:
	var R = film(); reset(); R.prepare(); time_of(16.4); a.quiet = false; R.clear_hands(); var c := at(0, 0); var y: float = W.height_at(c.x, c.z); R.stand(at(2, 2)); R.face(c + Vector3(0, y + 1.7, 0)); await R.frames(30)
	R.tick = func(_dt: float) -> void: if R.count == 9: put("press", 0, 0)
	await R.fly("raise", c + Vector3(3.6, y + 1.5, 4.4), c + Vector3(0, y + 1.5, 0), c + Vector3(4.6, y + 1.9, 3.2), c + Vector3(0, y + 1.7, 0), 3.8, 62.0)

func v_drill() -> void:
	var R = film(); var s := site("beam_rig")
	if s.is_empty(): print("no place for it"); return
	R.prepare(); time_of(17.4); R.clear_hands(); var c: Vector2 = s.c; var r: int = s.r; R.stand(w3(c, r, 6, 9)); a.put("beam_rig", c, r, {"free": true, "still": true})
	a.put("pole", D.centre_for("pole", w3(c, r, -5, -3), 0), 0, {"free": true, "still": true}); var gen = a.put("generator", D.centre_for("generator", w3(c, r, -7, -1), 0), 0, {"free": true, "still": true}); gen.fuel = 1e8
	await live(6.0); smoke(); await R.fly("drill", w3(c, r, 6.5, 8.0, 1.2), w3(c, r, 0, 0, 2.6), w3(c, r, 3.4, 6.6, 1.5), w3(c, r, 0, 0, 2.5), 2.6, 60.0)

func v_guard() -> void:
	var R = film(); reset(); R.prepare(); time_of(19.75); R.clear_hands(); R.stand(at(2, 2)); juice(-3, 4, 40.0)
	for i in range(-5, 6): put("fence", i, -4)
	var t = put("turret", 0, -1, 2); t.inv.add("ammo_rifle", 90); put("floodlight", -2, -1, 2); put("floodlight", 3, -1, 2); a.power.settle(); await live(2.0)
	for i in 10: R.dead_at(at(-4 + i, -7 - (i % 3) * 0.7))
	await R.fly("guard", at(0, 0) + Vector3(1.5, t.y + 1.75, 0.9), at(0, -4) + Vector3(-0.4, t.y + 1.0, 0), at(0, 0) + Vector3(0.9, t.y + 1.6, 0.4), at(0, -4) + Vector3(0, t.y + 0.9, 0), 3.4, 62.0)

## a press bought from the menu, tried this way and that, and put down: every step with its own key
func v_place2() -> void:
	var R = film(); reset(); R.prepare(); time_of(16.2); a.quiet = false; R.clear_hands(); give_cost("press"); put("pole", -4, -2); var c := at(0, 0); var y: float = W.height_at(c.x, c.z)
	R.stand(at(2, 3)); R.face(c + Vector3(3, y + 0.9, 0)); await R.frames(40); R.aim_at = c + Vector3(0, y - 0.35, 0); await R.roll("place", true); await R.sec(0.7); await R.tap("machines"); await R.sec(0.6); a.ui.open_menu("make"); await R.sec(1.0)
	g.hud.close_window(); Input.mouse_mode = Input.MOUSE_MODE_CAPTURED; a.placer.select("press"); await R.sec(0.9); await R.tap("rotate"); await R.sec(0.5); await R.tap("rotate"); await R.sec(0.5)
	print("   ghost ", a.placer.valid, " ", a.placer.reason, " ", a.placer.target.get("c")); await R.tap("attack"); await R.sec(0.4); R.aim_at = c + Vector3(0, y + 1.5, 0); await R.sec(4.6); print("   works ", a.works.size()); R.cut(); a.placer.stop()
