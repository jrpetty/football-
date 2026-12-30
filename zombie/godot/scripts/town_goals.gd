extends RefCounted
## What each resident ought to be doing right now, and exactly where: the daily round of sleep, work, meals, the fire in the
## evening, the watch, the alarm. Ported from Town.goal() in src/town/town.ts, with real spots: a goal is either a
## `slot` in a building (its door, bench, ladder) or a `pos` where a body has been checked to fit.
## goal = {want: m/s, doing, slot} or {want, doing, pos, arrive, face | look_at, clip, tool, carry, social}

const P := preload("res://scripts/people.gd")
const Pathing := preload("res://scripts/pathing.gd")
const Defs := preload("res://scripts/town_defs.gd")

var game
var town                      # sys_town.gd
var people                    # residents.gd
var build                     # town_build.gd
var _bad: Dictionary = {}     # "what" -> game minute until which nobody tries it again

func bad(key: String) -> bool:
	return float(_bad.get(key, 0.0)) > game.game_min

## the way there could not be found: leave it for a while and pick something else
func unreachable(r) -> void:
	var g: Dictionary = r.goal
	if g.has("key"): _bad[String(g.key)] = game.game_min + 90.0
	if g.has("slot"): _bad["b%d" % int(g.slot.b.id)] = game.game_min + 45.0
	if r.task.get("kind", "") in ["chop", "haul", "mend", "farm"]: _drop_task(r)
	r.place = {}
	if _bad.size() > 200: _bad.clear()

func _drop_task(r) -> void:
	if r.task.get("kind") == "haul": town.put_back(r)
	r.task = {}

# ------------------------------------------------------------------ places
## the ground in front of a building, `d` metres out from its footprint
func front(b: Dictionary, d := 0.8, side := 0.0) -> Vector3:
	var f: Array = b.def.foot
	var q := Defs.turn(side, float(f[1]) + d, int(b.rot))
	var x := float(b.cx) + q.x; var z := float(b.cz) + q.y
	return Vector3(x, WorldData.ground_y(x, z, float(b.y) + 0.6), z)

func _slot(b, kind: String, r) -> Dictionary:
	if r.slot != null and is_same(r.slot.b, b) and r.slot.kind == kind: return r.slot
	for s in b.slots:
		if s.kind == kind and (int(s.by) == 0 or int(s.by) == r.id): return s
	return {}

## A free place to stand, sit or lie near `c`: picked once per `what`, claimed, and checked against walls, other people's
## places and the ways into buildings. ring > 0 keeps everyone on a circle (round a fire), facing in.
func spot(r, what: String, c: Vector3, radius: float, ring := false, stretch := 0.0) -> Dictionary:
	if r.place.get("what") == what and people.claims.get(r.place.key) == r.id: return r.place
	var start: int = (r.id * 7 + what.hash()) % 12
	for turn in 2:
		for k in 12:
			var a := (start + k * 5) % 12 * TAU / 12.0
			var rad = radius if ring else radius * (0.35 + 0.65 * (((r.id + k) * 7) % 10) / 10.0) * (1.0 + turn * 0.6)
			if ring: a = ((start + k) % 7) * TAU / 7.0; rad = radius + turn * 1.0
			var q = c + Vector3(cos(a), 0, sin(a)) * rad
			var key := "at%d,%d" % [int(round(q.x / 1.15)), int(round(q.z / 1.15))]
			if bad(key): continue
			var o = people.claims.get(key)
			if o != null and int(o) != r.id: continue
			q.y = WorldData.height_at(q.x, q.z)
			if WorldData.nav_at(q.x, q.z) != 0 or is_nan(Pathing.stand(q.x, q.z, q.y, 0.42, false)): continue
			if _in_a_way(q) or not _roomy(r, q): continue
			var yaw := atan2(c.x - q.x, c.z - q.z)
			if stretch > 0.0 and (is_nan(Pathing.walk(q, q + Vector3(sin(yaw), 0, cos(yaw)) * stretch, 0.28, false)) or is_nan(Pathing.walk(q, q - Vector3(sin(yaw), 0, cos(yaw)) * stretch * 0.6, 0.28, false))): continue
			if not people.claim(r, key): continue
			r.place = {"what": what, "key": key, "pos": q, "yaw": yaw}
			return r.place
	r.place = {"what": what, "key": "none", "pos": r.pos, "yaw": r.yaw}
	people.release(r); people.claims["none%d" % r.id] = r.id
	r.place.key = "none%d" % r.id
	return r.place

## elbow room: nobody else has picked a spot close by, and people can still walk between
func _roomy(r, q: Vector3) -> bool:
	if Vector2(game.player.pos.x - q.x, game.player.pos.z - q.z).length_squared() < 1.7: return false
	for o in people.list:
		if o == r or o.place.is_empty() or o.hidden: continue
		var c: Vector3 = o.place.pos
		if (c.x - q.x) * (c.x - q.x) + (c.z - q.z) * (c.z - q.z) < 1.5 and people.claims.get(o.place.key) == o.id: return false
	return true

## standing here would block a door, a ladder or a workplace
func _in_a_way(q: Vector3) -> bool:
	for b in build.list:
		if absf(q.x - float(b.cx)) > 6.0 or absf(q.z - float(b.cz)) > 6.0: continue
		for s in b.slots:
			for k in mini(2, s.pts.size()):
				if (q.x - s.pts[k].x) * (q.x - s.pts[k].x) + (q.z - s.pts[k].z) * (q.z - s.pts[k].z) < 0.95: return true
	return false

func _at(pl: Dictionary, want: float, doing: String, more := {}) -> Dictionary:
	var g := {"pos": pl.pos, "want": want, "arrive": 0.4, "doing": doing, "key": pl.key}
	g.merge(more)
	return g

func asleep(r, h: float) -> bool:
	if r.night: return h >= 8.0 and h < 15.5
	var wake := float(r.p.wake); var bed := float(r.p.bed)
	if bed >= 24.0: return h >= bed - 24.0 and h < wake
	return h >= bed or h < wake

func fighter(r) -> bool:
	return r.job == "guard" or P.has(r.p, "brave") or (not P.has(r.p, "coward") and (P.lvl(r.p, "melee") >= 4 or (r.role == "shooter" and r.ammo > 0)))

## home, or without a bed a place on the ground by the hall
func go_home(r, doing: String, want := 2.2) -> Dictionary:
	if r.home >= 0:
		var b = build.by_id(r.home)
		if b != null and not bad("b%d" % r.home):
			for s in b.slots:
				if s.kind == "door": return {"slot": s, "want": want, "doing": doing if r.stage == "in" and r.hidden else "Heading home", "clip": &"idle"}
	elif r.home <= -100:
		var pc = town.bedroll(-r.home - 100)
		if pc != null and not bad("bed%d" % -r.home):
			return {"pos": Vector3(float(pc.cx), float(pc.y), float(pc.cz)), "want": want, "arrive": 0.3, "face": int(pc.rot) * PI / 2.0, "clip": &"lie", "doing": doing, "key": "bed%d" % -r.home}
	var h = build.hub()
	if h == null: return {}
	var pl := spot(r, "rough", front(h, 3.6), 4.2, false, 0.9)
	return _at(pl, minf(want, 2.0), "Sleeping rough by the hall" if doing == "Sleeping" else doing, {"clip": &"lie", "face": pl.yaw})

## behind a door, any door: home first, then the nearest that will have them
func shelter(r) -> Dictionary:
	var best = null; var bd := INF
	for b in build.list:
		if float(b.hp) < float(b.max_hp) * 0.15 or bad("b%d" % int(b.id)): continue
		for s in b.slots:
			if s.kind != "door" or b.type == "lab": continue
			var d: float = r.pos.distance_to(s.pts[0]) - (18.0 if int(b.id) == r.home else 0.0)
			if d < bd: bd = d; best = s
	if best != null: return {"slot": best, "want": 5.2, "doing": "Sheltering" if r.hidden else "Running for cover"}
	var h = build.hub()
	if h == null: return {}
	return _at(spot(r, "cower", front(h, 1.6), 2.5), 5.2, "Sheltering", {"clip": &"cower"})

func commons() -> Vector3:
	var m: Array = build.of("mess_hall")
	return front(m[0], 3.2) if not m.is_empty() else front(build.hub(), 3.6)

## off on a scavenging run: they walk out of sight before they are gone
func leave_for_run(r) -> Dictionary:
	if r.task.get("kind") != "run":
		var h = build.hub()
		var from: Vector3 = Vector3(float(h.cx), 0, float(h.cz)) if h != null else r.pos
		var out: Vector3 = town.way_out(from, 58.0)
		r.task = {"kind": "run", "pos": out, "t": game.time + 150.0, "far": 58.0}
	var there: bool = Vector2(r.pos.x - r.task.pos.x, r.pos.z - r.task.pos.z).length() < 1.6
	if (there or game.time > float(r.task.t)) and r.stage == "" and not town.in_view(r.pos):
		town.gone_scavenging(r)
		return {}
	if there and float(r.task.far) < 95.0:
		# you are watching them go: on they walk, until the trees or the distance take them
		var hb = build.hub()
		var c: Vector3 = Vector3(float(hb.cx), 0, float(hb.cz)) if hb != null else r.pos
		r.task.far = float(r.task.far) + 14.0
		r.task.pos = town.way_out(c, float(r.task.far), atan2(r.pos.z - c.z, r.pos.x - c.x))
	return {"pos": r.task.pos, "want": 2.4, "arrive": 1.2, "doing": "Setting out to scavenge"}

# ------------------------------------------------------------------ the day
func goal(r) -> Dictionary:
	var h = build.hub()
	if h == null: return {"pos": r.pos, "want": 0.0, "arrive": 2.0, "doing": "Waiting for a town"}
	var p: Dictionary = r.p
	var hrs: float = game.hours()
	var work = build.by_id(r.work) if r.work >= 0 else null
	var hub_at := Vector3(float(h.cx), float(h.y), float(h.cz))
	# ---- danger
	if town.attack_t > 0.0 and not fighter(r): return shelter(r)
	if r.job == "guard" and work != null and not asleep(r, hrs) and not bad("b%d" % int(work.id)):
		var s := _slot(work, "perch", r)
		if not s.is_empty():
			return {"slot": s, "want": 4.6 if town.attack_t > 0.0 else 2.4, "face": atan2(float(work.cx) - hub_at.x, float(work.cz) - hub_at.z), "tool": 1, "doing": "On night watch" if r.night else "On watch"}
	if town.attack_t > 0.0 and r.hp > P.max_hp(p) * 0.35:
		var to: Vector3 = town.alarm_at
		var off := Vector3(to.x - hub_at.x, 0, to.z - hub_at.z)
		if off.length() > 30.0: off = off.normalized() * 30.0
		var pl := spot(r, "defend%d,%d" % [int(off.x / 8.0), int(off.z / 8.0)], hub_at + off * 0.8, 5.0)
		return _at(pl, 4.4, "Defending the town", {"arrive": 2.0, "tool": 1 if r.role == "shooter" and r.ammo > 0 else 5})
	# ---- sick or hurt
	var clinics: Array = build.of("lab")
	var clinic = clinics[0] if not clinics.is_empty() else null
	if r.infect > 0.75:
		var pl := spot(r, "sick", front(clinic if clinic != null else h, 2.4, 1.2), 2.2, false, 0.9)
		return _at(pl, 1.4, "Delirious with fever", {"clip": &"lie", "face": pl.yaw})
	if r.infect > 0.35 or r.hp < P.max_hp(p) * 0.4:
		if clinic != null and town.has_medic(r):
			var pl := spot(r, "sick", front(clinic, 2.2, 1.2), 2.0, false, 0.5)
			return _at(pl, 1.6, "Waiting for the medic", {"clip": &"sit", "face": pl.yaw})
		return go_home(r, "In bed with a fever" if r.infect > 0.35 else "Resting up")
	# ---- sleep
	if asleep(r, hrs): return go_home(r, "Sleeping")
	var guard_day: bool = r.job == "guard"
	# ---- supper, and the evening
	if hrs >= 18.0 and hrs < 19.3 and not guard_day: return _meal(r, "Having dinner", hrs)
	if hrs >= 19.3 or hrs < float(p.wake):
		if town.raining > 0.45: return go_home(r, "Sheltering from the rain")
		if P.has(p, "loner"):
			var pl := spot(r, "alone", front(h, 7.0, -4.0), 5.0, false, 0.5)
			return _at(pl, 1.4, "Sitting alone", {"clip": &"sit", "face": pl.yaw + PI})
		var fire = town.evening_fire()
		if fire != null:
			var pl := spot(r, "fire", fire, 2.05, true, 0.5)
			return _at(pl, 1.6, "Sitting by the fire", {"clip": &"sit" if (r.id + int(hrs * 2.0)) % 4 != 0 else &"idle", "look_at": fire, "social": true})
		return _at(spot(r, "commons", commons(), 3.4), 1.6, "Relaxing", {"clip": &"sit" if r.id % 2 == 0 else &"idle", "look_at": commons(), "social": true})
	var lunch_end := 13.4 if P.has(p, "lazy") else (12.3 if P.has(p, "hardworker") else 12.75)
	if hrs >= 12.0 and hrs < lunch_end:
		if r.id % 2 == 0: return _meal(r, "On a break", hrs)
		return _at(spot(r, "commons", commons(), 3.6), 1.8, "On a break", {"look_at": commons(), "social": true})
	# ---- work
	match r.job:
		"farmer":
			var g := _farm(r, h)
			if not g.is_empty(): return g
		"lumberjack":
			if work != null: return _timber(r, work)
		"cook":
			if work != null and not bad("b%d" % int(work.id)):
				var s := _slot(work, "work", r)
				if not s.is_empty(): return {"slot": s, "want": 1.8, "clip": &"stir", "tool": 7, "doing": "Cooking"}
		"mechanic":
			var g2 := _mend(r)
			if not g2.is_empty(): return g2
			if work != null and not bad("b%d" % int(work.id)):
				var s := _slot(work, "work", r)
				if not s.is_empty(): return {"slot": s, "want": 1.8, "clip": &"swing" if int(game.game_min / 25.0 + r.id) % 3 != 0 else &"idle", "tool": 4, "doing": "Working at the bench"}
		"medic":
			var pat = town.patient(r)
			if pat != null and people.present(pat) and pat.stage == "":
				return {"pos": pat.pos, "want": 2.6, "arrive": 1.15, "look_at": pat.pos, "clip": &"tend", "tool": 6, "doing": "Treating %s" % pat.p.first}
			if work != null and not bad("b%d" % int(work.id)):
				var s := _slot(work, "work", r)
				if not s.is_empty(): return {"slot": s, "want": 1.8, "clip": &"tend" if int(game.game_min / 20.0 + r.id) % 3 == 0 else &"idle", "tool": 6, "doing": "Minding the clinic"}
	var rem = game.modules.get("sys_remains")
	if rem != null:
		var dead: Dictionary = rem.chore(r)
		if not dead.is_empty(): return dead
	var st = game.modules.get("sys_story")
	if st != null:
		var up: Dictionary = st.chore(r)
		if not up.is_empty(): return up
	var tr = game.modules.get("sys_trap")
	if tr != null:
		var walk: Dictionary = tr.chore(r)
		if not walk.is_empty(): return walk
	return _odd_jobs(r, h)

func _meal(r, doing: String, hrs: float) -> Dictionary:
	for m in build.of("mess_hall"):
		if bad("b%d" % int(m.id)): continue
		if r.slot != null and is_same(r.slot.b, m) and r.slot.kind == "eat": return {"slot": r.slot, "want": 2.0, "clip": &"eat", "doing": doing}
		for s in m.slots:
			if s.kind != "eat" or int(s.by) != 0: continue
			var o = people.claims.get("eat%d,%s" % [int(m.id), str(s.pts[0].x)])
			if o != null and int(o) != r.id: continue
			if people.claim(r, "eat%d,%s" % [int(m.id), str(s.pts[0].x)]): return {"slot": s, "want": 2.0, "clip": &"eat", "doing": doing}
	var pl := spot(r, "commons", commons(), 3.4, false, 0.5)
	return _at(pl, 2.0, doing, {"clip": &"eat" if (r.id + int(hrs * 5.0)) % 3 != 0 else &"sit", "look_at": commons(), "social": true})

# ------------------------------------------------------------------ the trades
func _timber(r, yard: Dictionary) -> Dictionary:
	var now: float = game.game_min
	if r.task.get("kind") != "chop":
		var t: Dictionary = town.find_tree_for(r, yard)
		if t.is_empty(): r.task = {"kind": "chop", "phase": 3, "t": now + 45.0, "logs": 0}
		else: r.task = {"kind": "chop", "phase": 0, "t": 0.0, "tree": t.ref, "pos": t.pos, "at": t.at, "logs": 0}
	var t: Dictionary = r.task
	if int(t.phase) <= 1:
		if game.world.veg_dead.has(int(t.tree)):
			r.task = {}
			return _at({"pos": r.pos, "key": ""}, 0.0, "Looking for good timber", {"arrive": 2.0})
		var close: bool = Vector2(r.pos.x - t.pos.x, r.pos.z - t.pos.z).length() < 0.75
		if int(t.phase) == 0:
			if close:
				t.phase = 1; t.t = now + 26.0 / maxf(0.5, P.work_rate(r.p, "labour", r.happy))
				if people.rng.randf() < 0.3: people.speak(r, "lumberjack", 2.5)
			return {"pos": t.pos, "want": 2.0, "arrive": 0.45, "tool": 2, "doing": "Walking to the timber", "key": "tree%d" % int(t.tree), "look_at": t.at}
		if now > float(t.t) and close:
			town.fell(r, int(t.tree), t.at)
			t.phase = 2; t.logs = 3
		return {"pos": t.pos, "want": 2.0, "arrive": 0.45, "clip": &"swing", "tool": 2, "doing": "Felling timber", "look_at": t.at, "key": "tree%d" % int(t.tree)}
	var s := _slot(yard, "work", r)
	if s.is_empty() or bad("b%d" % int(yard.id)):
		return _at(spot(r, "yard", front(yard, 2.0), 2.0), 1.5, "Waiting for the bench", {"carry": int(t.logs) > 0})
	if int(t.phase) == 2:
		if r.stage == "in": t.phase = 3; t.t = now + 14.0 / maxf(0.5, P.work_rate(r.p, "labour", r.happy)); town.logs_in(r, yard, int(t.logs)); t.logs = 0
		return {"slot": s, "want": 1.5, "carry": true, "clip": &"swing", "tool": 2, "doing": "Hauling logs to the yard"}
	if now > float(t.t):
		if r.stage == "in": town.saw(r, yard)
		r.task = {}
	return {"slot": s, "want": 1.6, "clip": &"swing", "tool": 2, "doing": "Sawing planks"}

func _farm(r, h) -> Dictionary:
	var plots: Array = town.plots()
	if plots.is_empty():
		if town.farm_module(): return {}
		var pl := spot(r, "garden", front(h, 6.5, 5.0), 3.0)
		return _at(pl, 1.7, "Working the kitchen garden", {"clip": &"tend", "tool": 3})
	if r.task.get("kind") != "farm" or float(r.task.t) < game.game_min or bad("plot%d" % int(r.task.i)):
		var mine: Array = []
		# one pair of hands to a bed
		var taken := {}
		for o in people.folk():
			if o != r and o.job == "farmer" and o.task.get("kind") == "farm": taken[int(o.task.i)] = true
		for i in plots.size():
			if not taken.has(i) and not bad("plot%d" % i): mine.append(i)
		if mine.is_empty(): return {}
		# what is ripe first, then what is bare, thirsty or full of weeds, then round and round
		var pick: int = mine[int(game.game_min / 18.0 + r.id * 3) % mine.size()]; var need := 0.35
		var seeds: bool = town.has_seed()
		for i in mine:
			var q = plots[i]; var bare := str(q.get("crop", "")) in ["", "<null>"]
			var w := 3.0 if float(q.get("growth", 0.0)) >= 1.0 else (2.0 if q.get("dead", false) or (bare and seeds) else 0.0)
			w += float(q.get("weeds", 0.0)) + (0.0 if bare else 1.0 - float(q.get("water", 1.0)))
			if w > need: need = w; pick = i
		var at := _beside(town.plot_pos(plots[pick]), 1.38, r, true)
		if at == Vector3.INF:
			_bad["plot%d" % pick] = game.game_min + 60.0
			return {}
		r.task = {"kind": "farm", "i": pick, "pos": at, "t": game.game_min + 60.0, "done": false, "there": false}
	var i: int = int(r.task.i)
	if i >= plots.size():
		r.task = {}
		return {}
	var pc = plots[i]
	var crop = pc.get("crop")
	var ripe: bool = crop != null and String(str(crop)) != "" and float(pc.get("growth", 0.0)) >= 1.0
	var by: bool = r.arrived and Vector2(r.pos.x - r.task.pos.x, r.pos.z - r.task.pos.z).length() < 0.8
	# the clock runs from when they get there
	if by and not r.task.there: r.task.there = true; r.task.t = game.game_min + 18.0
	if by and not r.task.done and float(r.task.t) - game.game_min < 10.0:
		r.task.done = true
		town.farm_work(r, pc)
	return {"pos": r.task.pos, "want": 1.7, "arrive": 0.45, "look_at": town.plot_pos(pc), "clip": &"tend", "tool": 3, "doing": "Harvesting" if ripe else ("Tending the crops" if crop != null and String(str(crop)) != "" else "Sowing"), "key": "plot%d" % i}

## somewhere to stand next to a thing, on the side nearest to whoever is coming
func _beside(at: Vector3, d: float, r, square := false) -> Vector3:
	var best := Vector3.INF; var bd := INF
	for k in 8:
		var q := at + Vector3(sin(k * TAU / 8.0), 0, cos(k * TAU / 8.0)) * d * (sqrt(2.0) if square and k % 2 == 1 else 1.0)
		q.y = WorldData.ground_y(q.x, q.z, at.y + 0.5)
		if is_nan(Pathing.stand(q.x, q.z, q.y, 0.36, false)): continue
		var e: float = q.distance_squared_to(r.pos)
		if e < bd: bd = e; best = q
	return best

func _mend(r) -> Dictionary:
	var t: Dictionary = town.repair_target
	if t.is_empty() or bad(String(t.key)): return {}
	if r.task.get("kind") != "mend" or r.task.key != t.key:
		var at := Vector3.INF
		for d in t.reach:
			at = _beside(t.at, d, r)
			if at != Vector3.INF: break
		if at == Vector3.INF:
			_bad[String(t.key)] = game.game_min + 60.0
			return {}
		r.task = {"kind": "mend", "key": t.key, "pos": at}
	return {"pos": r.task.pos, "want": 2.2, "arrive": 0.5, "look_at": t.at, "clip": &"swing", "tool": 4, "doing": "Mending the %s" % t.what, "key": t.key}

# ------------------------------------------------------------------ odd jobs: goods from where they are to where they are wanted
func _odd_jobs(r, h) -> Dictionary:
	var now: float = game.game_min
	if r.task.get("kind") != "haul" and r.task.get("kind") != "potter":
		var job: Dictionary = town.next_haul(r) if not P.has(r.p, "lazy") or people.rng.randf() < 0.5 else {}
		if job.is_empty(): r.task = {"kind": "potter", "t": now + people.rng.randf_range(18.0, 40.0), "n": people.rng.randi() % 100}
		else: r.task = {"kind": "haul", "phase": 0, "from": job.from, "to": job.to, "id": job.id, "n": job.n, "have": 0, "t": 0.0}
	var t: Dictionary = r.task
	if t.kind == "haul":
		if t.from.destroyed or t.to.destroyed or r.job != "idle" and int(t.phase) == 0:
			_drop_task(r)
			return _at({"pos": r.pos, "key": ""}, 0.0, "Taking stock", {"arrive": 2.0})
		var b: Dictionary = t.from if int(t.phase) == 0 else t.to
		var at := counter(b)
		var near: bool = Vector2(r.pos.x - at.x, r.pos.z - at.z).length() < 1.1
		var nm := String(Items.def(String(t.id)).name).to_lower()
		if near and r.stage == "":
			if float(t.t) == 0.0: t.t = now + 2.5
			elif now > float(t.t):
				t.t = 0.0
				if int(t.phase) == 0:
					town.pick_up(r)
					if int(t.have) <= 0: r.task = {}; return _at({"pos": r.pos, "key": ""}, 0.0, "Taking stock", {"arrive": 2.0})
					t.phase = 1
				else:
					town.set_down(r)
					r.task = {}
			return {"pos": at, "want": 1.6, "arrive": 0.8, "clip": &"tend", "look_at": Vector3(float(b.cx), 0, float(b.cz)), "doing": "Stacking the %s" % nm if int(t.phase) == 1 else "Loading up %s" % nm, "key": "c%d" % int(b.id)}
		if int(t.phase) == 0: return {"pos": at, "want": 1.8, "arrive": 0.7, "doing": "Fetching %s" % nm, "key": "c%d" % int(b.id)}
		return {"pos": at, "want": 1.5, "arrive": 0.7, "carry": true, "doing": "Carrying %s to the %s" % [nm, b.name], "key": "c%d" % int(b.id)}
	if float(t.t) < now: r.task = {}
	var pl := spot(r, "potter%d" % (int(t.n) % 5), front(h, 4.5), 6.5, false, 0.5)
	return _at(pl, 1.4, "Looking for something to do" if r.job == "idle" else "Waiting for work", {"clip": &"tend" if int(t.n) % 3 == 0 else (&"sit" if int(t.n) % 3 == 1 else &"idle"), "social": true, "face": pl.yaw})

## where goods are handed over: a clear spot at the building's front
func counter(b: Dictionary) -> Vector3:
	if b.has("counter"): return b.counter
	var best := front(b, 0.7)
	for q in [[0.7, 0.0], [0.7, -0.9], [0.7, 0.9], [1.2, 0.0], [1.2, -1.8], [1.2, 1.8], [1.8, 0.0], [1.8, -2.5], [1.8, 2.5]]:
		var c := front(b, q[0], q[1])
		if not is_nan(Pathing.stand(c.x, c.z, c.y, 0.4, false)) and WorldData.nav_at(c.x, c.z) == 0 and not _in_a_way(c):
			best = c; break
	b["counter"] = best
	return best
