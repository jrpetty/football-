extends "res://scripts/test_town_shots.gd"
## The film's takes of the settlement. See test_film_rig.gd.
const Rig := preload("res://scripts/test_film_rig.gd")
var _rig = null
func rig():
	if _rig == null: _rig = Rig.new(self, game, out)
	return _rig

## a walk between the houses at mid-morning, everybody at it
func v_walk() -> void:
	var R = rig(); at_hour(9.6); await live(30.0); R.prepare(); R.clear_hands(); var a: Vector3 = hub_at + Vector3(4.0, 0, 15); R.stand(a); R.face(hub_at + Vector3(-1, 1.6, 0)); await R.frames(30)
	R.soft = 0.8; await R.roll("walk"); await R.go([a + Vector3(-2.0, 0, -6.5)], func() -> Vector3: return hub_at + Vector3(-1, 1.7, -1), 4.5); R.cut()
	await R.fly("air", hub_at + Vector3(16, 13, 30), hub_at, hub_at + Vector3(4, 11, 26), hub_at + Vector3(0, 0, 1), 3.8, 55.0)

func v_jobs2() -> void:
	var R = rig(); at_hour(10.4); await live(14.0); R.prepare(); R.clear_hands()
	for j in ["cook"]:
		at_work(j, 3.4); var r = null
		for q in people.residents(): if q.job == j and people.present(q) and (r == null or q.pos.distance_to(p.pos) < r.pos.distance_to(p.pos)): r = q
		if r == null: continue
		var e: Vector3 = p.eye(); var s: Vector3 = (r.pos - e).cross(Vector3.UP).normalized(); await R.fly("job_" + j, e, r.pos + Vector3(0, 1.1, 0), e + s * 0.7, r.pos + Vector3(0, 1.15, 0), 2.5, 48.0)

## fourteen of them at the wire after dark
func v_raid2() -> void:
	var R = rig(); at_hour(19.2); await live(10.0); R.prepare(); R.clear_hands(); p.inv.add("ammo_shells", 40); R.equip("shotgun"); p.inv.find("shotgun")["ammo"] = 6; var post = build.of("guard_post")[0]
	var dir := Vector3(float(post.cx) - hub_at.x, 0, float(post.cz) - hub_at.z).normalized(); R.stand(hub_at + dir * 13.0 + dir.cross(Vector3.UP) * 3.0); R.face(hub_at + dir * 30.0 + Vector3(0, 1.3, 0)); var them: Array = []
	for i in 12: them.append(R.dead_at(hub_at + dir * (24.0 + (i % 4) * 2.2) + dir.cross(Vector3.UP) * ((i % 6) * 2.0 - 5.0)))
	R.soft = 0.15; await R.roll("raid"); await R.shoot(them, 7.0, 0.8); await R.sec(0.4); R.cut()
