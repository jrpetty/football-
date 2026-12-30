extends Node
## The settlement on screen: the Settlement window (overview, building, residents, jobs, stores), the conversation with a
## stranger, and the names and speech that float over people in the world.

const U := preload("res://scripts/sys_util.gd")
const P := preload("res://scripts/people.gd")
const Defs := preload("res://scripts/town_defs.gd")
const Studio := preload("res://scripts/town_studio.gd")
const PAGES := [["overview", "Overview"], ["build", "Buildings"], ["people", "Residents"], ["jobs", "Jobs"], ["stores", "Stores"]]
const ORDER_NAMES := {"work": "Living in town", "follow": "With you", "wait": "Waiting", "guard": "Standing guard", "scavenge": "Scavenging"}

var game
var town
var page := "overview"
var picked = null                 # the resident whose card is open
var building := "hub"             # the building looked at
var stranger = null
var _host: VBoxContainer = null
var _sig := ""
var _t := 0.0
var _studio = null
var _tags: Tags
var _scroll_at := {}
var _scrolls: Array = []

func _ready() -> void:
	var layer := CanvasLayer.new(); layer.layer = 1; layer.name = "TagLayer"
	add_child(layer)
	_tags = Tags.new(); _tags.ui = self; _tags.set_anchors_preset(Control.PRESET_FULL_RECT); _tags.mouse_filter = Control.MOUSE_FILTER_IGNORE
	layer.add_child(_tags)
	_studio = Studio.new(); add_child(_studio)

func frame(dt: float, ui_open: bool) -> void:
	_tags.step(dt, ui_open)
	if not ui_open or not game.hud.window_kind in ["town", "stranger"]:
		if _host != null: _closed()
		return
	if _host == null or not is_instance_valid(_host): return
	if game.hud.window_kind == "stranger":
		var r = stranger
		if r == null or r.dead or r.hidden or r.mode != "routine" or r.pos.distance_to(game.player.pos) > 5.0 or not r in town.people.list:
			close(); return
	_t -= dt
	if _t <= 0.0:
		_t = 0.6
		var s := _signature()
		if s != _sig: _fill()

func _closed() -> void:
	_host = null; stranger = null; town.people.attend = null
	_studio.rest()

func close() -> void:
	U.close(game); _closed()

func open(which := "town") -> void:
	if which == "people": page = "people"
	elif not which in ["town", ""]: page = which
	if town.hub() == null and page != "build" : page = "overview"
	town.compute()
	town.placer.stop()
	var fresh: bool = game.hud.window_kind != "town"
	_host = U.open(game, "town", 1240, 720, "Settlement", fresh)
	_host.add_theme_constant_override("separation", 14)
	_fill()

func open_window() -> void:
	open("town")

func person(r) -> void:
	picked = r; page = "people"
	open("people")
	if town.people.present(r) and r.pos.distance_to(game.player.pos) < 4.0: town.people.attend = r

func _keep_scroll() -> void:
	for sc in _scrolls:
		if is_instance_valid(sc): _scroll_at[sc.get_meta("key")] = sc.scroll_vertical
	_scrolls.clear()

func _scroller(key: String, w := 0.0) -> Array:
	var sc := ScrollContainer.new(); sc.size_flags_vertical = Control.SIZE_EXPAND_FILL
	sc.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	if w > 0.0: sc.custom_minimum_size = Vector2(w, 0)
	else: sc.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	var v := VBoxContainer.new(); v.size_flags_horizontal = Control.SIZE_EXPAND_FILL; v.add_theme_constant_override("separation", 5)
	sc.add_child(v); sc.set_meta("key", key); _scrolls.append(sc)
	var at := int(_scroll_at.get(key, 0))
	if at > 0: sc.ready.connect(func() -> void:
		await get_tree().process_frame
		if is_instance_valid(sc): sc.scroll_vertical = at)
	return [sc, v]

func _signature() -> String:
	if game.hud.window_kind == "stranger":
		return "%d|%s|%s|%d" % [stranger.trust, stranger.say if stranger.say_t > 0.0 else "", town.invite_blocked(stranger), game.player.inv.stacks.size()]
	var st: Dictionary = town.stats
	var s := "%s|%d|%d|%d|%d|%d|%d|%d|%d|%s" % [page, town.level, st.residents, st.beds, st.food, int(st.water), st.defence, int(st.happiness), town.build.list.size(), town.attack_t > 0.0]
	if page == "people" or page == "jobs":
		for r in town.people.residents(): s += "|%d%s%s%s%d%d%d%d" % [r.id, r.job, r.order, r.doing, int(r.happy), int(r.hp / 4.0), r.ammo, int(r.infect * 20.0)]
		if picked != null: s += str(picked.p.thoughts.size()) + str(int(P.total_xp(picked.p) / 5.0))
	if page == "stores" or page == "build" or page == "overview":
		s += "|%d|%d" % [int(game.player.inv.weight() * 10.0), game.player.inv.stacks.size()]
		for inv in town.stores(): s += "|%d" % int(inv.weight() * 10.0)
		for b in town.build.list: s += "|%d%s" % [int(b.hp), b.staffed]
	return s

func _fill() -> void:
	if _host == null or not is_instance_valid(_host): return
	_sig = _signature(); _keep_scroll()
	for c in _host.get_children():
		_host.remove_child(c); c.queue_free()
	if game.hud.window_kind == "stranger":
		_talk_page(); return
	var tabs := HBoxContainer.new(); tabs.add_theme_constant_override("separation", 6)
	for q in PAGES:
		var id: String = q[0]
		var name_ := String(q[1])
		if id == "people": name_ += "  %d" % int(town.stats.residents)
		var b := U.tab_button(game.hud, name_, id == page, func() -> void:
			game.hud.click(); page = id; _fill(), 128)
		b.disabled = town.hub() == null and not id in ["overview", "build"]
		tabs.add_child(b)
	tabs.add_child(UiKit.spacer(0, 0, true))
	if town.attack_t > 0.0: tabs.add_child(_mid(UiKit.heading("THE TOWN IS UNDER ATTACK", 15, UiTheme.bad())))
	else: tabs.add_child(_mid(UiKit.caption("Day %d   ·   %s" % [game.day(), Defs.LEVEL_NAMES[town.level]], UiTheme.DIM, 13)))
	_host.add_child(tabs)
	match page:
		"build": _build_page()
		"people": _people_page()
		"jobs": _jobs_page()
		"stores": _stores_page()
		_: _overview()

static func _mid(c: Control) -> Control:
	c.size_flags_vertical = Control.SIZE_SHRINK_CENTER
	return c

static func _panel(c: Control, pad := 14.0, expand := true) -> PanelContainer:
	var p := PanelContainer.new(); p.add_theme_stylebox_override("panel", UiTheme.flat(UiTheme.RAISED, 2, UiTheme.LINE, 1, pad))
	if expand: p.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	p.add_child(c)
	return p

static func _col(gap := 8.0) -> VBoxContainer:
	var v := VBoxContainer.new(); v.add_theme_constant_override("separation", int(gap)); v.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	return v

static func _row(gap := 10.0) -> HBoxContainer:
	var h := HBoxContainer.new(); h.add_theme_constant_override("separation", int(gap)); h.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	return h

func _icon(key: String, px: float) -> TextureRect:
	var t := TextureRect.new(); t.texture = game.hud.icon(key); t.custom_minimum_size = Vector2(px, px); t.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	t.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED; t.mouse_filter = Control.MOUSE_FILTER_IGNORE; t.size_flags_vertical = Control.SIZE_SHRINK_CENTER
	return t

func _btn(text: String, cb: Callable, w := 150.0, why := "") -> Button:
	var b: Button = game.hud.button(text, cb, w)
	if why != "": b.disabled = true; b.tooltip_text = why
	return b

static func _mood(v: float) -> Color:
	return UiTheme.good() if v >= 60.0 else (UiTheme.warn() if v >= 35.0 else UiTheme.bad())

# ------------------------------------------------------------------ overview
func _overview() -> void:
	if town.hub() == null:
		_no_town(); return
	var st: Dictionary = town.stats
	var tiles := _row(8)
	var need := int(st.residents)
	for q in [["Residents", str(st.residents), "%d beds" % int(st.beds), UiTheme.INK if int(st.beds) >= need else UiTheme.bad()],
		["Food", str(st.food), "%.1f days" % (float(st.food) / need) if need > 0 else "in store", UiTheme.INK if int(st.food) >= need * 2 else UiTheme.bad()],
		["Water", str(int(st.water)), "rations" if need == 0 else "%.1f days" % (float(st.water) / need), UiTheme.INK if float(st.water) >= need else UiTheme.bad()],
		["Defence", str(st.defence), "posts and towers", UiTheme.INK if int(st.defence) >= int(ceil(need / 3.0)) else UiTheme.warn()],
		["Happiness", "%d%%" % int(st.happiness) if need > 0 else "—", "across the town", _mood(float(st.happiness)) if need > 0 else UiTheme.DIM],
		["Noise", ["Quiet", "Noticed", "Loud"][0 if town.heat() <= 10.0 else (1 if town.heat() < 22.0 else 2)], "draws hordes" if town.heat() > 10.0 else "draws nothing", UiTheme.INK if town.heat() <= 10.0 else UiTheme.warn()]]:
		var v := _col(1)
		v.add_child(UiKit.caption(q[0])); v.add_child(UiKit.heading(q[1], 27, q[3])); v.add_child(UiKit.body(q[2], 13, UiTheme.DIM))
		tiles.add_child(_panel(v, 12))
	_host.add_child(tiles)
	# ---- the road ahead
	var road := _row(4)
	for i in Defs.LEVEL_NAMES.size():
		var c := _col(4)
		var bar := ColorRect.new(); bar.custom_minimum_size = Vector2(0, 4); bar.color = UiTheme.ACCENT if i <= town.level else Color(1, 1, 1, 0.1); bar.mouse_filter = Control.MOUSE_FILTER_IGNORE
		c.add_child(bar); c.add_child(UiKit.caption(Defs.LEVEL_NAMES[i], UiTheme.ACCENT2 if i == town.level else (UiTheme.DIM if i < town.level else UiTheme.FAINT), 11))
		road.add_child(c)
	_host.add_child(road)
	var cols := _row(14); cols.size_flags_vertical = Control.SIZE_EXPAND_FILL
	_host.add_child(cols)
	var left := _col(8)
	var m: Dictionary = town.next_level()
	if m.is_empty():
		left.add_child(UiKit.heading("The valley has a city again", 22, UiTheme.ACCENT2))
		left.add_child(UiKit.body("Every level is reached. Keep the walls standing and the kitchen warm.", 15, UiTheme.DIM, true))
	else:
		left.add_child(UiKit.heading("Next: %s" % m.name, 22, UiTheme.ACCENT2))
		left.add_child(UiKit.body(m.desc, 15, UiTheme.DIM, true))
		var reqs := _col(5)
		for r in town.requirements():
			var line := _row(8)
			line.add_child(_mid(UiKit.Glyph.new("check" if r[3] else "dot", 13, UiTheme.good() if r[3] else UiTheme.FAINT)))
			var nm := UiKit.body(r[0], 15); nm.size_flags_horizontal = Control.SIZE_EXPAND_FILL
			line.add_child(nm)
			var pc := "%" if r[0] == "Happiness" else ""
			line.add_child(UiKit.heading("%d%s / %d%s" % [int(r[1]), pc, int(r[2]), pc], 16, UiTheme.good() if r[3] else UiTheme.warn()))
			reqs.add_child(line)
		left.add_child(reqs)
		left.add_child(UiKit.caption("Supplies to bring"))
		var goods := GridContainer.new(); goods.columns = 2; goods.add_theme_constant_override("h_separation", 26); goods.add_theme_constant_override("v_separation", 5)
		var have := 0
		for id in m.cost:
			var g := _row(7)
			var got := int(town.given.get(id, 0)); var full: bool = got >= int(m.cost[id])
			g.add_child(U.item_icon(game.hud, id, 24))
			var gn := UiKit.body(String(Items.def(id).name), 15); gn.size_flags_horizontal = Control.SIZE_EXPAND_FILL; gn.custom_minimum_size = Vector2(130, 0)
			g.add_child(gn); g.add_child(UiKit.heading("%d / %d" % [got, int(m.cost[id])], 16, UiTheme.good() if full else UiTheme.INK))
			goods.add_child(g)
			if not full:
				have += game.player.inv.count(id)
				for inv in town.stores(): have += inv.count(id)
		left.add_child(goods)
		left.add_child(UiKit.spacer(2))
		var acts := _row(10)
		if town.goods_left().is_empty(): acts.add_child(_btn("Become a %s" % m.name, func() -> void:
			if town.advance(): _fill(), 250, "" if town.ready_to_advance() else "The town does not meet every requirement yet."))
		else: acts.add_child(_btn("Hand over supplies", func() -> void:
			town.bring_supplies(); _fill(), 250, "" if have > 0 else "Nothing that is needed is in your pack or the town's stores."))
		var gift := UiKit.body("Brings: " + ", ".join(m.gift.keys().map(func(id): return "%d %s" % [int(m.gift[id]), String(Items.def(id).name).to_lower()])), 13, UiTheme.DIM, true)
		gift.size_flags_horizontal = Control.SIZE_EXPAND_FILL; gift.size_flags_vertical = Control.SIZE_SHRINK_CENTER
		acts.add_child(gift)
		left.add_child(acts)
	var lp := _panel(left, 16); lp.size_flags_stretch_ratio = 1.25
	cols.add_child(lp)
	# ---- what has been going on
	var right := _col(8); right.add_child(UiKit.caption("Town log"))
	var sc := _scroller("log")
	if town.log_lines.is_empty(): sc[1].add_child(UiKit.body("Nothing to tell yet.", 14, UiTheme.DIM))
	for l in town.log_lines:
		var e := _row(10)
		var when := UiKit.caption("D%d %02d:%02d" % [int(l[0]), int(l[1]), int(fmod(float(l[1]), 1.0) * 60.0)], UiTheme.FAINT, 11); when.custom_minimum_size = Vector2(76, 0); when.size_flags_vertical = Control.SIZE_SHRINK_BEGIN
		e.add_child(when)
		var tx := UiKit.body(String(l[2]), 14, {"good": UiTheme.good(), "bad": UiTheme.bad()}.get(l[3], UiTheme.INK), true); tx.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		e.add_child(tx); sc[1].add_child(e)
	right.add_child(sc[0])
	cols.add_child(_panel(right, 16))

func _no_town() -> void:
	var v := _col(12); v.size_flags_vertical = Control.SIZE_EXPAND_FILL; v.alignment = BoxContainer.ALIGNMENT_CENTER
	v.add_child(UiKit.heading("Found a settlement", 30, UiTheme.ACCENT2))
	v.add_child(UiKit.body("You are not the only one left. People are holed up across the valley, hungry and alone. Raise a Settlement Hall on open ground, build a house, share your food with whoever you find, and they will come and live there: guard, farm, cook, mend and heal.", 17, UiTheme.INK, true))
	v.add_child(U.cost_row(game.hud, game.player.inv, U.cost_of(Defs.TYPES.hub.cost), 16, true))
	v.add_child(UiKit.body("Planks come from sawing logs or prising apart furniture, nails and scrap from garages and toolboxes.", 14, UiTheme.DIM, true))
	var can: bool = U.has_all(game.player.inv, U.cost_of(Defs.TYPES.hub.cost))
	var h := _row(10); h.add_child(_btn("Choose the ground", func() -> void: _place("hub"), 240, "" if can else "You are short of materials.")); v.add_child(h)
	_host.add_child(UiKit.margin(v, 120, 0, 120, 60)); _host.get_child(-1).size_flags_vertical = Control.SIZE_EXPAND_FILL

# ------------------------------------------------------------------ buildings
func _place(type: String) -> void:
	close()
	town.placer.select(type)

func why_not(type: String) -> String:
	var def: Dictionary = Defs.TYPES[type]
	if type != "hub" and town.hub() == null: return "Raise the Settlement Hall first."
	if type == "hub" and town.hub() != null: return "Your town already has its hall."
	if int(def.level) > town.level: return "Unlocks when the town is a %s." % Defs.LEVEL_NAMES[int(def.level)]
	if not U.has_all(game.player.inv, U.cost_of(def.cost)): return "You are short of materials."
	return ""

func _build_page() -> void:
	var cols := _row(14); cols.size_flags_vertical = Control.SIZE_EXPAND_FILL
	_host.add_child(cols)
	var sc := _scroller("build", 470)
	for type in Defs.ORDER:
		var def: Dictionary = Defs.TYPES[type]; var locked: bool = int(def.level) > town.level
		var n: int = town.build.of(type).size()
		var b := U.row_button(game.hud, 44)
		if type == building: b.add_theme_stylebox_override("normal", Hud.box(Color(Hud.ACCENT, 0.16), 2, Hud.ACCENT, 1))
		var h := _row(10); h.set_anchors_preset(Control.PRESET_FULL_RECT); h.offset_left = 12; h.offset_right = -12; h.mouse_filter = Control.MOUSE_FILTER_IGNORE
		if locked: h.add_child(_icon("ui_lock", 18))
		var nm := UiKit.body(def.name, 16, UiTheme.FAINT if locked else UiTheme.INK); nm.size_flags_horizontal = Control.SIZE_EXPAND_FILL; _mid(nm)
		h.add_child(nm)
		var note := ""
		if locked: note = Defs.LEVEL_NAMES[int(def.level)]
		elif n > 0: note = "%d standing" % n
		h.add_child(_mid(UiKit.caption(note, UiTheme.FAINT if locked else UiTheme.good(), 12)))
		if not locked and U.has_all(game.player.inv, U.cost_of(def.cost)) and not (type == "hub" and n > 0): h.add_child(_mid(UiKit.Glyph.new("check", 12, UiTheme.good())))
		b.add_child(h)
		b.pressed.connect(func() -> void:
			game.hud.click(); building = type; _fill())
		sc[1].add_child(b)
	cols.add_child(sc[0])
	var def: Dictionary = Defs.TYPES[building]
	var v := _col(9)
	var view: Control = _studio.show_building(town.build, building); view.custom_minimum_size = Vector2(0, 250); view.size_flags_vertical = Control.SIZE_EXPAND_FILL
	v.add_child(view)
	v.add_child(UiKit.heading(def.name, 23, UiTheme.ACCENT2))
	v.add_child(UiKit.body(def.desc, 15, UiTheme.INK, true))
	var facts: Array = ["%d × %d m" % [int(def.foot[0]) * 2, int(def.foot[1]) * 2], "%d hit points" % int(def.hp)]
	if def.has("beds"): facts.append("%d beds" % int(def.beds))
	if def.has("job"): facts.append("work for %d %s%s" % [int(def.posts), String(Defs.JOB_INFO[def.job].name).to_lower(), "s" if int(def.posts) > 1 else ""])
	if def.has("store"): facts.append("holds %d kg" % int(def.store))
	if float(def.get("amenity", 0.0)) > 0.0: facts.append("+%d happiness" % int(def.amenity))
	v.add_child(UiKit.body("   ·   ".join(facts), 14, UiTheme.DIM, true))
	v.add_child(U.cost_row(game.hud, game.player.inv, U.cost_of(def.cost), 15, true))
	var why := why_not(building)
	var h2 := _row(12); h2.add_child(_btn("Choose the ground", func() -> void: _place(building), 220, why))
	if why != "": h2.add_child(_mid(UiKit.body(why, 14, UiTheme.DIM)))
	v.add_child(h2)
	var mine: Array = town.build.of(building)
	if not mine.is_empty():
		var near = null; var nd := INF
		for b in mine:
			var d := Vector2(float(b.cx) - game.player.pos.x, float(b.cz) - game.player.pos.z).length()
			if d < nd: nd = d; near = b
		var back: Dictionary = town.build.refund_of(near)
		var h3 := _row(12)
		h3.add_child(_btn("Take the nearest down", func() -> void:
			var b = near
			close()
			game.start_action("Taking down the %s…" % b.name, 4.0, func() -> void: town.build.dismantle(b), true), 220, "" if nd < 9.0 else "Stand next to it to take it down."))
		h3.add_child(_mid(UiKit.body("%d m away, %d%% sound. Gives back %s." % [int(nd), int(float(near.hp) / float(near.max_hp) * 100.0), U.cost_text(back).replace(" · ", ", ").to_lower()] if not back.is_empty() else "%d m away." % int(nd), 13, UiTheme.DIM, true)))
		h3.get_child(1).size_flags_horizontal = Control.SIZE_EXPAND_FILL
		v.add_child(h3)
	cols.add_child(_panel(v, 16))

# ------------------------------------------------------------------ residents
func _people_page() -> void:
	var folk: Array = town.people.residents()
	if folk.is_empty():
		var v := _col(10); v.alignment = BoxContainer.ALIGNMENT_CENTER; v.size_flags_vertical = Control.SIZE_EXPAND_FILL
		v.add_child(UiKit.heading("Nobody lives here yet", 26, UiTheme.ACCENT2))
		v.add_child(UiKit.body("There are people hiding in the valley's houses and stores. Take food with you, share it, and invite them home. Once somebody lives here and there is food and a free bed, more will come by themselves in the mornings.", 16, UiTheme.INK, true))
		_host.add_child(UiKit.margin(v, 160, 0, 160, 80)); _host.get_child(-1).size_flags_vertical = Control.SIZE_EXPAND_FILL
		return
	if picked == null or not picked in folk: picked = folk[0]
	folk.sort_custom(func(a, b) -> bool: return a.id < b.id)
	var cols := _row(14); cols.size_flags_vertical = Control.SIZE_EXPAND_FILL
	_host.add_child(cols)
	var sc := _scroller("people", 440)
	for r in folk:
		var b := U.row_button(game.hud, 56)
		if r == picked: b.add_theme_stylebox_override("normal", Hud.box(Color(Hud.ACCENT, 0.16), 2, Hud.ACCENT, 1))
		var h := _row(11); h.set_anchors_preset(Control.PRESET_FULL_RECT); h.offset_left = 12; h.offset_right = -12; h.mouse_filter = Control.MOUSE_FILTER_IGNORE
		h.add_child(_icon(Defs.JOB_INFO[r.job].icon, 28))
		var tx := _col(0); tx.mouse_filter = Control.MOUSE_FILTER_IGNORE; _mid(tx)
		tx.add_child(UiKit.body("%s %s" % [r.p.first, r.p.last], 16))
		tx.add_child(UiKit.body(UiKit.fit("body", r.doing, 13, 230), 13, UiTheme.DIM))
		h.add_child(tx)
		if r.infect > 0.0: h.add_child(_icon("m_infection", 20))
		elif r.hp < P.max_hp(r.p) * 0.5: h.add_child(_icon("m_injured", 20))
		var side := _col(5); side.size_flags_horizontal = Control.SIZE_SHRINK_END; _mid(side); side.mouse_filter = Control.MOUSE_FILTER_IGNORE
		var lv := UiKit.caption("Level %d" % P.level(r.p), UiTheme.DIM, 11); lv.horizontal_alignment = HORIZONTAL_ALIGNMENT_RIGHT
		var mt := UiKit.Meter.new(74, 4); mt.set_value(r.happy / 100.0, _mood(r.happy))
		side.add_child(lv); side.add_child(mt); h.add_child(side)
		b.add_child(h)
		b.pressed.connect(func() -> void:
			game.hud.click(); picked = r; town.people.attend = null; _fill())
		sc[1].add_child(b)
	cols.add_child(sc[0])
	cols.add_child(_panel(_card(picked), 16))

func _card(r) -> Control:
	var out := _col(10); out.size_flags_vertical = Control.SIZE_EXPAND_FILL
	var top := _row(16)
	var pic: Control = _studio.show_person(r); pic.custom_minimum_size = Vector2(150, 176)
	top.add_child(pic)
	var who := _col(4)
	who.add_child(UiKit.heading("%s %s" % [r.p.first, r.p.last], 25, UiTheme.ACCENT2))
	var L := P.level(r.p)
	var bg: Dictionary = P.background(r.p.bg)
	who.add_child(UiKit.body("%d, once %s   ·   Level %d %s" % [int(r.p.age), _a(String(bg.name).to_lower()), L, P.rank(L).to_lower()], 14, UiTheme.DIM))
	who.add_child(UiKit.body(P.bio(r.p).split(". ", true, 1)[1] if ". " in P.bio(r.p) else P.bio(r.p), 14, UiTheme.INK, true))
	var tr := HFlowContainer.new(); tr.add_theme_constant_override("h_separation", 6); tr.add_theme_constant_override("v_separation", 5)
	for t in r.p.traits: tr.add_child(_chip(P.trait_of(t).name, P.trait_of(t).desc))
	who.add_child(tr)
	who.add_child(UiKit.spacer(1))
	who.add_child(_stat("Health", r.hp / P.max_hp(r.p), UiTheme.good() if r.hp > P.max_hp(r.p) * 0.5 else UiTheme.bad(), "%d / %d" % [int(r.hp), int(P.max_hp(r.p))]))
	who.add_child(_stat("Mood", r.happy / 100.0, _mood(r.happy), "%d%%" % int(r.happy)))
	if r.infect > 0.0: who.add_child(_stat("Infection", r.infect, UiTheme.bad(), ("held back by antibiotics" if r.antibio > 0.0 else ("fading fast" if r.infect > 0.75 else ("feverish" if r.infect > 0.35 else "bitten")))))
	top.add_child(who)
	out.add_child(top)
	var home := "No bed"
	if r.home >= 0 and town.build.by_id(r.home) != null: home = "Sleeps in the %s" % String(town.build.by_id(r.home).name)
	elif r.home <= -100: home = "Sleeps on a bedroll"
	out.add_child(UiKit.body("%s   ·   %s   ·   %s%s" % ["Out scavenging, back in about %d hours" % int(ceil(r.away / 60.0)) if r.away > 0.0 else r.doing, ORDER_NAMES.get(r.order, r.order), home, "   ·   %d rounds" % r.ammo if r.ammo > 0 or r.job == "guard" else ""], 14, UiTheme.INK, true))
	# ---- orders
	var o := _row(8); var away: bool = r.away > 0.0
	for q in [["follow", "Follow me"], ["work", "Live in town"], ["wait", "Stay here"], ["scavenge", "Scavenge"]]:
		var id: String = q[0]
		var bt := U.tab_button(game.hud, q[1], r.order == id, func() -> void:
			game.hud.click()
			if r.order != id: town.order(r, id)
			_fill(), 118)
		bt.disabled = away; o.add_child(bt)
	o.add_child(UiKit.spacer(0, 0, true))
	if r.infect > 0.0: o.add_child(_btn("Give serum", func() -> void:
		town.give_serum(r); _fill(), 120, "" if game.player.inv.count("serum") > 0 and not away else "You have no serum on you."))
	o.add_child(_btn("Give rounds", func() -> void:
		town.give_ammo(r); _fill(), 120, "" if game.player.inv.count("ammo_9mm") + game.player.inv.count("ammo_rifle") > 0 and not away else "You have no 9mm or rifle rounds on you."))
	out.add_child(o)
	var j := _row(8); j.add_child(_mid(UiKit.caption("Job")))
	for id in Defs.JOBS:
		var q2 := U.tab_button(game.hud, Defs.JOB_INFO[id].name, r.job == id, func() -> void:
			game.hud.click(); _set_job(r, id); _fill(), 82)
		q2.add_theme_font_size_override("font_size", 13); q2.disabled = away
		q2.tooltip_text = Defs.JOB_INFO[id].desc
		j.add_child(q2)
	out.add_child(j)
	# ---- skills on one side, what is on their mind on the other
	var low := _row(22); low.size_flags_vertical = Control.SIZE_EXPAND_FILL
	var sk := _col(4)
	sk.add_child(UiKit.caption("Skills"))
	for s in P.SKILLS:
		var line := _row(8); line.tooltip_text = s.desc; line.mouse_filter = Control.MOUSE_FILTER_PASS
		var nm := UiKit.body(s.name, 14, UiTheme.ACCENT2 if s.id in r.p.loves else UiTheme.INK); nm.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		line.add_child(nm)
		var xp := float(r.p.xp.get(s.id, 0.0))
		line.add_child(UiKit.Pips.new(P.skill_level(xp), P.skill_progress(xp), 130, 7))
		var n := UiKit.heading(str(P.skill_level(xp)), 14, UiTheme.DIM); n.custom_minimum_size = Vector2(20, 0); n.horizontal_alignment = HORIZONTAL_ALIGNMENT_RIGHT; line.add_child(n)
		sk.add_child(line)
	low.add_child(sk)
	var mind := _col(4); mind.add_child(UiKit.caption("On their mind"))
	var ms := _scroller("mind%d" % r.id)
	var th: Array = r.p.thoughts.duplicate(); th.sort_custom(func(a, b) -> bool: return absf(float(a.v)) > absf(float(b.v)))
	if th.is_empty(): ms[1].add_child(UiKit.body("Nothing much.", 14, UiTheme.DIM))
	for t in th.slice(0, 7):
		var l2 := _row(8); var tt := UiKit.body(t.text, 14, UiTheme.INK, true); tt.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		l2.add_child(tt); l2.add_child(UiKit.heading("%+d" % int(t.v), 14, UiTheme.good() if float(t.v) >= 0.0 else UiTheme.bad())); ms[1].add_child(l2)
	var ties: Array = []
	for x in town.people.residents():
		var bv: float = town.people.bond_of(r, x)
		if x != r and absf(bv) > 25.0: ties.append([bv, x])
	ties.sort_custom(func(a, b) -> bool: return absf(a[0]) > absf(b[0]))
	for t in ties.slice(0, 3): ms[1].add_child(UiKit.body("%s %s" % ["Close to" if t[0] > 60.0 else ("Friends with" if t[0] > 0.0 else "Cannot stand"), t[1].p.first], 14, UiTheme.BLUE if t[0] > 0.0 else UiTheme.warn()))
	var done: Array = []
	for q in [["kills", "put down %d"], ["meals", "cooked %d"], ["harvests", "%d harvests"], ["repairs", "%d repairs"], ["healed", "healed %d"], ["runs", "%d runs"]]:
		if int(r.p.get(q[0], 0)) > 0: done.append(q[1] % int(r.p[q[0]]))
	if not done.is_empty(): ms[1].add_child(UiKit.body("In %d days here: %s." % [maxi(1, int(r.p.days_here)), ", ".join(done)], 13, UiTheme.DIM, true))
	mind.add_child(ms[0]); low.add_child(mind)
	out.add_child(low)
	return out

static func _a(w: String) -> String:
	return ("an " if w.substr(0, 1) in ["a", "e", "i", "o", "u"] else "a ") + w

func _chip(text: String, tip: String) -> Control:
	var p := PanelContainer.new(); p.add_theme_stylebox_override("panel", UiTheme.flat_m(Color(UiTheme.ACCENT, 0.08), UiTheme.LINE2, 1, 8, 2)); p.tooltip_text = tip
	p.add_child(UiKit.body(text, 13, UiTheme.INK))
	return p

func _stat(nm: String, v: float, col: Color, text: String) -> Control:
	var h := _row(10); var c := UiKit.caption(nm); c.custom_minimum_size = Vector2(76, 0); h.add_child(_mid(c))
	var m := UiKit.Meter.new(190, 6, col); m.set_value(clampf(v, 0.0, 1.0)); h.add_child(m)
	h.add_child(UiKit.body(text, 13, UiTheme.DIM))
	return h

func _set_job(r, id: String) -> void:
	town.set_job(r, id)
	if r.work < 0 and id != "idle" and id != "farmer":
		var need := ""
		for t in Defs.ORDER:
			if String(Defs.TYPES[t].get("job", "")) == id: need = Defs.TYPES[t].name
		game.hud.notify("%s has no free post: it takes a %s." % [r.p.first, need], "")

# ------------------------------------------------------------------ jobs
func _jobs_page() -> void:
	var sc := _scroller("jobs"); _host.add_child(sc[0]); sc[1].add_theme_constant_override("separation", 8)
	var folk: Array = town.people.residents()
	for id in Defs.JOBS:
		var info: Dictionary = Defs.JOB_INFO[id]; var who: Array = []; var posts := 0
		for r in folk:
			if r.job == id: who.append(r)
		for b in town.build.list:
			if String(b.def.get("job", "")) == id: posts += int(b.def.posts)
		var h := _row(14)
		h.add_child(_icon(info.icon, 34))
		var tx := _col(3); tx.custom_minimum_size = Vector2(330, 0); tx.size_flags_horizontal = Control.SIZE_FILL
		var need := ""
		for t in Defs.ORDER:
			if String(Defs.TYPES[t].get("job", "")) == id: need = Defs.TYPES[t].name
		tx.add_child(UiKit.heading(info.name + ("" if need == "" else "   %d / %d" % [who.size(), posts]), 17, UiTheme.INK))
		tx.add_child(UiKit.body(info.desc, 13, UiTheme.DIM, true)); h.add_child(tx)
		var names := HFlowContainer.new(); names.size_flags_horizontal = Control.SIZE_EXPAND_FILL; names.add_theme_constant_override("h_separation", 6); names.add_theme_constant_override("v_separation", 6); _mid(names)
		for r in who:
			var b := Button.new(); b.focus_mode = Control.FOCUS_NONE; b.text = "%s  %d%s" % [r.p.first, P.lvl(r.p, P.JOB_SKILL[id]), "  night" if r.night else ""]; b.custom_minimum_size = Vector2(0, 30)
			b.tooltip_text = "%s %s, %s %d. Click for their card." % [r.p.first, r.p.last, P.skill(P.JOB_SKILL[id]).name, P.lvl(r.p, P.JOB_SKILL[id])]
			b.pressed.connect(func() -> void:
				game.hud.click(); picked = r; page = "people"; _fill())
			names.add_child(b)
		var no_field: bool = id == "farmer" and town.farm_module() and town.plots().is_empty()
		if who.is_empty(): names.add_child(UiKit.body("Needs farm plots near the hall" if no_field else ("Nobody" if posts > 0 or need == "" else "Needs a %s" % need), 14, UiTheme.FAINT))
		h.add_child(names)
		# the best person for it who is not doing it
		var best = null; var bv := -INF
		for r in folk:
			if r.job != id and r.away <= 0.0 and (r.job == "idle" or id == "idle") and P.job_score(r.p, id) > bv: bv = P.job_score(r.p, id); best = r
		if id != "idle" and not no_field and best != null and (who.size() < posts or (id == "farmer" and need == "")):
			h.add_child(_mid(_btn("Assign %s" % best.p.first, func() -> void:
				town.set_job(best, id); _fill(), 170)))
		sc[1].add_child(_panel(h, 11))
	sc[1].add_child(UiKit.body("People without orders find the post that suits them best. A job you give them by hand is theirs until you change it.", 14, UiTheme.DIM, true))

# ------------------------------------------------------------------ stores
func _stores_page() -> void:
	var cols := _row(14); cols.size_flags_vertical = Control.SIZE_EXPAND_FILL; _host.add_child(cols)
	var tot := {}
	for inv in town.stores():
		for s in inv.stacks: tot[s.id] = int(tot.get(s.id, 0)) + int(s.n)
	var groups := {"Food and drink": [], "Medicine": [], "Weapons and rounds": [], "Materials and the rest": []}
	for id in tot:
		var c := String(Items.def(id).cat)
		groups["Food and drink" if c in ["food", "drink"] else ("Medicine" if c == "medical" else ("Weapons and rounds" if c in ["weapon", "ammo"] else "Materials and the rest"))].append(id)
	var sc := _scroller("stores"); sc[1].add_theme_constant_override("separation", 10)
	if tot.is_empty(): sc[1].add_child(UiKit.body("The stores are empty. Put food in a storage shed, a crate near the hall or the mess hall and people will eat from it.", 15, UiTheme.DIM, true))
	for g in groups:
		if groups[g].is_empty(): continue
		sc[1].add_child(UiKit.caption(g, UiTheme.ACCENT))
		var gr := GridContainer.new(); gr.columns = 3; gr.add_theme_constant_override("h_separation", 16); gr.add_theme_constant_override("v_separation", 6)
		groups[g].sort_custom(func(a, b) -> bool: return tot[a] > tot[b])
		for id in groups[g]:
			var h := _row(8); h.custom_minimum_size = Vector2(200, 0); h.add_child(U.item_icon(game.hud, id, 26))
			var nm := UiKit.body(UiKit.fit("body", String(Items.def(id).name), 14, 118), 14); nm.size_flags_horizontal = Control.SIZE_EXPAND_FILL; h.add_child(_mid(nm)); h.add_child(_mid(UiKit.heading(str(tot[id]), 15, UiTheme.ACCENT2))); gr.add_child(h)
		sc[1].add_child(gr)
	cols.add_child(_panel(sc[0], 16)); cols.get_child(-1).size_flags_stretch_ratio = 1.5
	var sc2 := _scroller("where"); sc2[1].add_theme_constant_override("separation", 10)
	sc2[1].add_child(UiKit.caption("Where it is kept"))
	for b in town.build.list:
		if b.has("water"): sc2[1].add_child(_stat_wide(b.name, float(b.water) / Defs.TOWER_MAX, "%d / %d litres" % [int(b.water), int(Defs.TOWER_MAX)], UiTheme.BLUE))
		if b.has("inv"): sc2[1].add_child(_stat_wide(b.name, b.inv.weight() / b.inv.capacity, "%d / %d kg" % [int(b.inv.weight()), int(b.inv.capacity)], UiTheme.ACCENT))
	for p in town._pieces():
		if p.has("inv") and String(p.station) == "crate" and town.near_town(float(p.cx), float(p.cz)): sc2[1].add_child(_stat_wide(p.name, p.inv.weight() / p.inv.capacity, "%d / %d kg" % [int(p.inv.weight()), int(p.inv.capacity)], UiTheme.ACCENT))
	sc2[1].add_child(UiKit.body("Each resident eats once and drinks one ration every evening. A cook turns raw food into meals that lift everyone's mood.", 14, UiTheme.DIM, true))
	cols.add_child(_panel(sc2[0], 16))

func _stat_wide(nm: String, v: float, text: String, col: Color) -> Control:
	var c := _col(4); var h := _row(8); var n := UiKit.body(nm, 15); n.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	h.add_child(n); h.add_child(UiKit.body(text, 13, UiTheme.DIM)); c.add_child(h)
	var m := UiKit.Meter.new(100, 5, col); m.size_flags_horizontal = Control.SIZE_EXPAND_FILL; m.set_value(clampf(v, 0.0, 1.0)); c.add_child(m)
	return c

# ------------------------------------------------------------------ a stranger
func talk(r) -> void:
	stranger = r; town.people.attend = r
	_host = U.open(game, "stranger", 860, 470, "%s %s" % [r.p.first, r.p.last])
	if r.say_t <= 0.0: town.people.speak(r, "stranger" if r.trust < 1 else "greet", 6.0)
	_fill()

func _talk_page() -> void:
	var r = stranger
	var top := _row(20); top.size_flags_vertical = Control.SIZE_EXPAND_FILL
	var pic: Control = _studio.show_person(r); pic.custom_minimum_size = Vector2(210, 260); top.add_child(pic)
	var v := _col(9)
	v.add_child(UiKit.body(P.bio(r.p), 16, UiTheme.INK, true))
	var tr := HFlowContainer.new(); tr.add_theme_constant_override("h_separation", 6); tr.add_theme_constant_override("v_separation", 5)
	for t in r.p.traits: tr.add_child(_chip(P.trait_of(t).name, P.trait_of(t).desc))
	v.add_child(tr)
	var best: Array = P.SKILLS.duplicate(); best.sort_custom(func(a, b) -> bool: return P.lvl(r.p, a.id) > P.lvl(r.p, b.id))
	for s in best.slice(0, 3):
		var h := _row(10); var nm := UiKit.body(s.name, 14); nm.custom_minimum_size = Vector2(130, 0); h.add_child(nm)
		h.add_child(UiKit.Pips.new(P.lvl(r.p, s.id), P.skill_progress(float(r.p.xp.get(s.id, 0.0))), 170, 8)); v.add_child(h)
	v.add_child(UiKit.spacer(4))
	var q := UiKit.body("\"%s\"" % r.say if r.say_t > 0.0 else "They watch you, waiting.", 18, UiTheme.ACCENT2 if r.say_t > 0.0 else UiTheme.DIM, true); v.add_child(q)
	top.add_child(v); _host.add_child(top)
	var why: String = town.invite_blocked(r)
	if why != "": _host.add_child(UiKit.body(why, 14, UiTheme.DIM, true))
	var has := false
	for s in game.player.inv.stacks:
		if town.is_food(String(s.id)): has = true
	var acts := _row(10)
	acts.add_child(_btn("Share some food", func() -> void:
		town.feed(r); _fill(), 180, "" if has else "You have nothing fit to eat on you."))
	acts.add_child(_btn("Trade a word", func() -> void:
		var word: String = town.rumour(r); town.people.say(r, word, 9.0, P.pick(town.people.rng, P.lines("holed_up")) if word.begins_with("Someone's holed up") else ""); _fill(), 160))
	acts.add_child(_btn("Invite them to town", func() -> void:
		if town.recruit(r): close()
		else: _fill(), 210, why))
	acts.add_child(UiKit.spacer(0, 0, true))
	acts.add_child(_btn("Leave", close, 110))
	_host.add_child(acts)

# ------------------------------------------------------------------ names and speech over people's heads
class Tags extends Control:
	var ui
	var items: Array = []           # {r, at, d, a, say, name, col, sub}
	var _fade := {}
	var _t := 0.0
	var _seen := {}

	func step(dt: float, ui_open: bool) -> void:
		items.clear()
		var game = ui.game
		if game.state != "play" or ui_open or game.player.sleeping or game.cam == null:
			if visible: visible = false
			return
		visible = true
		_t -= dt
		var check := _t <= 0.0
		if check: _t = 0.12
		var cam: Camera3D = game.cam; var eye := cam.global_position; var fwd := -cam.global_basis.z
		for r in ui.town.people.list:
			var id: int = r.id
			var talking: bool = r.say_t > 0.0 and r.say != ""
			var d: float = eye.distance_to(r.pos)
			var want := 0.0
			if not r.hidden and not r.dead and r.away <= 0.0 and d < (17.0 if talking else 8.0) and (r.pos - eye).dot(fwd) > 0.0:
				if check: _seen[id] = d < 3.0 or not WorldData.blocked(eye, r.pos + Vector3(0, 1.6, 0))
				if _seen.get(id, false): want = 1.0
			var a := move_toward(float(_fade.get(id, 0.0)), want, dt * (6.0 if want > 0.0 else 4.0))
			_fade[id] = a
			if a <= 0.01: continue
			var h := 1.0 if r.clip in [&"sit", &"cower"] else (0.55 if r.lying else 1.92 * float(r.p.look.get("height", 1.0)))
			var top: Vector3 = r.pos + Vector3(0, h, 0)
			if cam.is_position_behind(top): continue
			items.append({"r": r, "at": cam.unproject_position(top) * (size / get_viewport_rect().size), "d": d, "a": a * clampf(1.35 - d / (17.0 if talking else 8.0), 0.0, 1.0), "talk": talking})
		if check and _fade.size() > 80: _fade.clear()
		items.sort_custom(func(x, y) -> bool: return x.d < y.d)
		queue_redraw()

	func _wrap(s: String, fs: int, w: float) -> PackedStringArray:
		var out := PackedStringArray(); var line := ""; var f := UiTheme.font("body")
		for word in s.split(" "):
			var t := word if line == "" else line + " " + word
			if f.get_string_size(t, HORIZONTAL_ALIGNMENT_LEFT, -1, fs).x > w and line != "": out.append(line); line = word
			else: line = t
		if line != "": out.append(line)
		return out

	func _draw() -> void:
		var used: Array = []; var n := 0
		var k := clampf(size.y / 1080.0, 0.7, 1.6)
		for it in items:
			if n >= 9: return
			var r = it.r; var y: float = it.at.y - 10.0 * k; var a: float = it.a
			var fs := int(round((16.0 if it.d < 6.0 else 14.0) * k))
			var box := Rect2()
			if it.talk:
				var f := UiTheme.font("body"); var lines := _wrap(r.say, fs, 250.0 * k); var w := 0.0; var lh := f.get_height(fs)
				for l in lines: w = maxf(w, f.get_string_size(l, HORIZONTAL_ALIGNMENT_LEFT, -1, fs).x)
				var pad := Vector2(11, 7) * k; var nh := 19.0 * k
				box = Rect2(it.at.x - w * 0.5 - pad.x, y - lh * lines.size() - pad.y * 2.0 - nh, w + pad.x * 2.0, lh * lines.size() + pad.y * 2.0 + nh)
				box.position.x = clampf(box.position.x, 8.0, maxf(8.0, size.x - box.size.x - 8.0))
				var lifted := _lift(box, used)
				if lifted.position.y < 60.0 * k or _on_hud(lifted): continue
				box = lifted
				draw_rect(box, Color(0.035, 0.037, 0.033, 0.84 * a)); draw_rect(Rect2(box.position, Vector2(2.0 * k, box.size.y)), Color(_col(r), a))
				var tip := Vector2(clampf(it.at.x, box.position.x + 10, box.end.x - 10), box.end.y)
				draw_colored_polygon(PackedVector2Array([tip + Vector2(-6, 0) * k, tip + Vector2(6, 0) * k, tip + Vector2(0, 7) * k]), Color(0.035, 0.037, 0.033, 0.84 * a))
				UiKit.text(self, "cap", box.position + Vector2(pad.x, pad.y + 9.0 * k), String(r.p.first).to_upper(), int(11 * k), Color(_col(r), a), HORIZONTAL_ALIGNMENT_LEFT, -1.0, false)
				for i in lines.size():
					draw_string(f, box.position + Vector2(pad.x, pad.y + nh + f.get_ascent(fs) + i * lh), lines[i], HORIZONTAL_ALIGNMENT_LEFT, -1, fs, Color(UiTheme.INK, a))
			else:
				var nm := "%s %s" % [r.p.first, r.p.last]; var sub := "stranger" if not r.recruited else ("feverish" if r.infect > 0.35 else ("bitten" if r.infect > 0.0 else ""))
				var f := UiTheme.font("head"); var w := maxf(f.get_string_size(nm, HORIZONTAL_ALIGNMENT_LEFT, -1, fs).x, 40.0)
				box = Rect2(it.at.x - w * 0.5, y - (30.0 if sub != "" else 18.0) * k, w, (30.0 if sub != "" else 18.0) * k)
				var clash := false
				for u in used:
					if u.intersects(box.grow(3)): clash = true; break
				if clash: continue
				UiKit.text(self, "head", Vector2(it.at.x - w * 0.5, box.position.y + 14.0 * k), nm, fs, Color(UiTheme.INK, a))
				if sub != "":
					var sw := UiTheme.font("cap").get_string_size(sub.to_upper(), HORIZONTAL_ALIGNMENT_LEFT, -1, int(11 * k)).x
					UiKit.text(self, "cap", Vector2(it.at.x - sw * 0.5, box.position.y + 28.0 * k), sub.to_upper(), int(11 * k), Color(_col(r), a))
			used.append(box); n += 1

	## the clock, the map with the objective, your own condition and the belt keep their places
	func _on_hud(b: Rect2) -> bool:
		if b.intersects(Rect2(0, size.y * 0.74, size.x * 0.2, size.y * 0.26)) or b.intersects(Rect2(size.x * 0.34, size.y * 0.88, size.x * 0.32, size.y * 0.12)): return true
		return b.intersects(Rect2(0, 0, size.x * 0.17, size.y * 0.13)) or b.intersects(Rect2(size.x * 0.85, 0, size.x * 0.15, size.y * 0.36))

	func _lift(box: Rect2, used: Array) -> Rect2:
		for _i in 6:
			var hit := false
			for u in used:
				if u.intersects(box.grow(4)): box.position.y = u.position.y - box.size.y - 9.0; hit = true
			if not hit: break
		return box

	func _col(r) -> Color:
		if r.infect > 0.0: return UiTheme.bad()
		return UiTheme.ACCENT if r.recruited else UiTheme.BLUE
