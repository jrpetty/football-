extends Node
## The works on screen: the plan book (every machine, what it costs, what the next step asks for), the window of a single
## machine (what it makes, what lies in it, its power), and the readout in the corner of the eye when a net is short.

const U := preload("res://scripts/sys_util.gd")
const D := preload("res://scripts/auto_defs.gd")
const KEY := KEY_K

var auto                               # sys_auto.gd
var tab := "dig"
var m = null
var _host: VBoxContainer
var _sig := ""
var _t := 0.0
var _live: Array = []                  # callables that refresh a label or a bar in place
var _note: PanelContainer
var _note_t := 0.0
var _note_box: VBoxContainer

func _ready() -> void:
	var layer := CanvasLayer.new(); layer.layer = 5; add_child(layer)
	_note = PanelContainer.new(); _note.anchor_left = 0.5; _note.anchor_right = 0.5; _note.anchor_top = 0.16; _note.anchor_bottom = 0.16
	_note.grow_horizontal = Control.GROW_DIRECTION_BOTH; _note.mouse_filter = Control.MOUSE_FILTER_IGNORE; _note.visible = false
	_note_box = VBoxContainer.new(); _note_box.mouse_filter = Control.MOUSE_FILTER_IGNORE; _note_box.add_theme_constant_override("separation", 2)
	_note.add_child(_note_box); layer.add_child(_note)

func key_name() -> String: return Settings.key_name("machines") if Settings.binds.has("machines") else "K"

func _is_key(ev: InputEvent) -> bool:
	if Settings.binds.has("machines"): return Settings.is_action(ev, "machines")
	return ev is InputEventKey and ev.physical_keycode == KEY

func input(ev: InputEvent) -> bool:
	if auto.game.state != "play" or not ((ev is InputEventKey or ev is InputEventMouseButton) and ev.pressed and not ev.is_echo()): return false
	var hud = auto.game.hud
	if hud.is_open():
		if hud.window_kind in ["auto_menu", "auto_machine"] and (_is_key(ev) or (Settings.is_action(ev, "interact") and not ev is InputEventMouseButton)):
			U.close(auto.game); return true
		return false
	if _is_key(ev):
		open_menu(); return true
	if Settings.is_action(ev, "reload") and auto._aim != null and auto._aim.belt: return auto.take_from_line()
	return false

func frame(dt: float, ui_open: bool) -> void:
	if _note_t > 0.0:
		_note_t -= dt
		_note.modulate.a = clampf(_note_t * 1.5, 0.0, 1.0) * clampf((7.0 - _note_t) * 3.0, 0.0, 1.0)
		_note.visible = _note_t > 0.0 and not ui_open
	if not ui_open or not auto.game.hud.window_kind in ["auto_menu", "auto_machine"]:
		_host = null; m = null; return
	if _host == null or not is_instance_valid(_host): return
	if auto.game.hud.window_kind == "auto_machine" and (m == null or m.destroyed or m.centre().distance_to(auto.game.player.pos) > 7.5):
		U.close(auto.game); return
	_t -= dt
	if _t > 0.0: return
	_t = 0.15
	if _signature() != _sig: _fill()
	else:
		for c in _live: c.call()

func _signature() -> String:
	var inv = auto.game.player.inv
	var s := "%d|%d|%d" % [auto.step, int(inv.weight() * 20.0), inv.stacks.size()]
	if auto.game.hud.window_kind == "auto_menu": return s + tab
	if m == null: return s
	s += "|%d%s%s%s%d" % [m.id, m.recipe, m.on, m.fire > 0.0, m.net]
	for k in m.inb: s += k
	for k in m.outb: s += k
	if m.inv != null: s += "|%d" % int(m.inv.weight() * 10.0)
	return s + str(auto.needs_mending(m))

func _fill() -> void:
	if _host == null: return
	_sig = _signature(); _live.clear()
	for c in _host.get_children():
		_host.remove_child(c); c.queue_free()
	if auto.game.hud.window_kind == "auto_menu": _menu()
	else: _machine()

# ------------------------------------------------------------------ the plan book
func open_menu(group := "") -> void:
	if group != "": tab = group
	auto.placer.stop()
	_host = U.open(auto.game, "auto_menu", 1160.0, 720.0, "Works", auto.game.hud.window_kind != "auto_menu")
	_fill()

func _menu() -> void:
	var hud = auto.game.hud
	_host.add_child(_progress())
	var tabs := HBoxContainer.new(); tabs.add_theme_constant_override("separation", 6)
	for g in D.GROUPS:
		var id := String(g[0])
		tabs.add_child(U.tab_button(hud, String(g[1]), id == tab, func() -> void:
			tab = id; Sfx.play("ui_click"); _fill(), 116))
	tabs.add_child(UiKit.spacer(0, 0, true))
	tabs.add_child(U.tab_button(hud, "Take down…", false, func() -> void:
		U.close(auto.game, false); Sfx.play("ui_click"); auto.placer.start_strip(), 130))
	_host.add_child(tabs)
	var sc := ScrollContainer.new(); sc.size_flags_vertical = Control.SIZE_EXPAND_FILL; sc.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	var grid := GridContainer.new(); grid.columns = 2; grid.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	grid.add_theme_constant_override("h_separation", 10); grid.add_theme_constant_override("v_separation", 10)
	sc.add_child(grid); _host.add_child(sc)
	for id in D.ORDER:
		if String(auto.defs[id].group) == tab: grid.add_child(_card(id))
	_host.add_child(UiKit.caption("Pick a plan and carry it out   ·   %s build   ·   %s rotate   ·   %s take down   ·   %s closes this" % [Settings.key_name("attack"), Settings.key_name("rotate"), Settings.key_name("dismantle"), key_name()]))

func _progress() -> Control:
	var row := HBoxContainer.new(); row.add_theme_constant_override("separation", 14)
	if auto.step >= D.STEPS.size():
		row.add_child(UiKit.body("Everything there is to know about this trade, you know.", 15, UiTheme.DIM)); return row
	var s: Array = D.STEPS[auto.step]; var p: Vector2i = auto.step_progress()
	var v := VBoxContainer.new(); v.size_flags_horizontal = Control.SIZE_EXPAND_FILL; v.add_theme_constant_override("separation", 2)
	v.add_child(UiKit.heading(String(s[0]), 18, UiTheme.ACCENT2))
	v.add_child(UiKit.body(String(s[1]) + ("" if String(s[4]) == "" else "   Then:  " + String(s[4])), 14, UiTheme.DIM))
	row.add_child(v)
	var r := VBoxContainer.new(); r.alignment = BoxContainer.ALIGNMENT_CENTER
	var l := UiKit.caption("%d / %d" % [p.x, p.y], UiTheme.INK, 14); l.horizontal_alignment = HORIZONTAL_ALIGNMENT_RIGHT
	var bar := UiKit.Meter.new(220.0, 7.0, UiTheme.ACCENT); bar.set_value(float(p.x) / maxf(1.0, p.y))
	r.add_child(l); r.add_child(bar); row.add_child(r)
	_live.append(func() -> void:
		var q: Vector2i = auto.step_progress(); l.text = "%d / %d" % [q.x, q.y]; bar.set_value(float(q.x) / maxf(1.0, q.y)))
	return row

func _card(id: String) -> Control:
	var hud = auto.game.hud
	var def: Dictionary = auto.defs[id]; var inv: Inventory = auto.game.player.inv
	var open: bool = auto.unlocked(id); var afford: bool = auto.free_build or U.has_all(inv, def.cost)
	var b: Button = U.row_button(hud, 138.0); b.custom_minimum_size = Vector2(540, 138); b.disabled = not open
	var row := HBoxContainer.new(); row.set_anchors_preset(Control.PRESET_FULL_RECT); row.mouse_filter = Control.MOUSE_FILTER_IGNORE
	row.offset_left = 8; row.offset_right = -12; row.offset_top = 6; row.offset_bottom = -6; row.add_theme_constant_override("separation", 14)
	var pic := TextureRect.new(); pic.texture = auto.models.thumb(id); pic.custom_minimum_size = Vector2(126, 126); pic.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	pic.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED; pic.mouse_filter = Control.MOUSE_FILTER_IGNORE; pic.modulate = Color(1, 1, 1, 1.0 if open else 0.28)
	row.add_child(pic)
	var box := VBoxContainer.new(); box.mouse_filter = Control.MOUSE_FILTER_IGNORE; box.size_flags_horizontal = Control.SIZE_EXPAND_FILL; box.add_theme_constant_override("separation", 4)
	var head := HBoxContainer.new(); head.mouse_filter = Control.MOUSE_FILTER_IGNORE
	head.add_child(hud.label(String(def.name), 17, Hud.INK if open else Hud.DIM)); head.add_child(UiKit.spacer(0, 0, true))
	var kw := ""
	if float(def.supply) > 0.0: kw = "+%d kW" % int(def.supply)
	elif float(def.draw) >= 1.0: kw = "%s kW" % String.num(float(def.draw), 1).trim_suffix(".0")
	elif float(def.draw) > 0.0: kw = "%d W" % int(float(def.draw) * 1000.0)
	head.add_child(hud.label(kw, 14, Hud.GOOD if float(def.supply) > 0.0 else Hud.ACCENT)); box.add_child(head)
	var desc: Label = hud.label(String(def.desc), 13, Hud.DIM); desc.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART; desc.custom_minimum_size = Vector2(360, 54); desc.max_lines_visible = 3
	box.add_child(desc)
	if open:
		box.add_child(U.cost_row(hud, inv, def.cost, 14))
		if float(def.noise) >= 30.0: box.add_child(hud.label("Heard %d m off" % int(def.noise), 12, Hud.DIM))
	else: box.add_child(hud.label(auto.placer.locked_text(id), 12, Hud.ACCENT))
	row.add_child(box); b.add_child(row)
	if open and not afford: b.modulate = Color(1, 1, 1, 0.75)
	if not open: desc.modulate = Color(1, 1, 1, 0.55)
	b.pressed.connect(func() -> void:
		U.close(auto.game, false); Sfx.play("ui_click"); auto.placer.select(id))
	return b

# ------------------------------------------------------------------ one machine
func open_machine(what) -> void:
	if what.type == "bin":
		auto.game._open_inventory({"label": what.name, "inv": what.inv, "ref": what.ref}); return
	m = what
	var tall: bool = m.type in ["cupola", "press", "bench"]
	_host = U.open(auto.game, "auto_machine", 860.0, 640.0 if tall else 440.0, m.name)
	_fill()

func _machine() -> void:
	var hud = auto.game.hud
	var def: Dictionary = m.def
	# how it is doing, and what it hangs on
	var top := HBoxContainer.new(); top.add_theme_constant_override("separation", 16)
	var pic := TextureRect.new(); pic.texture = auto.models.thumb(m.type); pic.custom_minimum_size = Vector2(104, 104); pic.expand_mode = TextureRect.EXPAND_IGNORE_SIZE; pic.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	if pic.texture != null: top.add_child(pic)
	var v := VBoxContainer.new(); v.size_flags_horizontal = Control.SIZE_EXPAND_FILL; v.add_theme_constant_override("separation", 6)
	var st := UiKit.heading("", 18); v.add_child(st)
	var sub := UiKit.body("", 14, UiTheme.DIM); v.add_child(sub)
	var bars := HBoxContainer.new(); bars.add_theme_constant_override("separation", 22)
	var p_bar = _meter(bars, "Power"); var c_bar = _meter(bars, "Condition")
	var w_bar = _meter(bars, "This piece" if def.has("recipe") else ("Next lump" if def.has("rate") else "Fuel")) if def.has("recipe") or def.has("rate") or def.has("fuels") else null
	v.add_child(bars); top.add_child(v); _host.add_child(top)
	var live := func() -> void:
		if m == null or m.destroyed: return
		var s: Array = auto.status(m)
		st.text = String(s[0]); st.add_theme_color_override("font_color", {"good": UiTheme.GOOD, "bad": UiTheme.bad()}.get(s[1], UiTheme.INK))
		var n = auto.net_of(m)
		sub.text = "Not on any wire" if n == null else "The net makes %.1f kW, is asked for %.1f%s" % [n.supply, n.demand, "" if n.cap <= 0.0 else ", batteries %d%%" % int(100.0 * n.charge / n.cap)]
		p_bar.set_value(0.0 if n == null else n.sat, UiTheme.GOOD if n != null and n.sat > 0.97 else UiTheme.WARN)
		var c: float = auto.condition(m); c_bar.set_value(c, UiTheme.GOOD if c > 0.6 else (UiTheme.WARN if c > 0.3 else UiTheme.BAD))
		if w_bar != null: w_bar.set_value(clampf(m.fuel / (60.0 * auto.FUEL_KJ), 0.0, 1.0) if def.has("fuels") else clampf(m.prog, 0.0, 1.0), UiTheme.ACCENT)
	_live.append(live); live.call()
	if def.has("recipe"): _recipes()
	if def.has("rate"): _host.add_child(UiKit.body("%s deposit. At full power: %d a minute." % [auto.prospect.title(m.ore), int(60.0 * float(def.rate) * m.ore.purity)] if m.ore != null else "", 15))
	if def.has("fuels") or m.type == "turret": _feed()
	elif not def.has("recipe") and not def.has("rate"): _host.add_child(UiKit.body(String(def.desc), 15, UiTheme.DIM, true))
	if def.has("recipe") or def.has("rate"): _hoppers()
	_host.add_child(UiKit.spacer(0, 0, true))
	var foot := HBoxContainer.new(); foot.add_theme_constant_override("separation", 8)
	if float(def.draw) > 0.0 or def.has("fuels"):
		foot.add_child(hud.button("Switch off" if m.on else "Switch on", func() -> void:
			auto.switch(m); _fill()))
	if auto.needs_mending(m):
		foot.add_child(hud.button("Beat out the fire" if m.fire > 0.0 else "Mend  ·  " + U.cost_text(auto.repair_cost(m)), func() -> void:
			var x = m; U.close(auto.game, false); auto.repair(x)))
	foot.add_child(UiKit.spacer(0, 0, true))
	foot.add_child(hud.button("Take down", func() -> void:
		var x = m; U.close(auto.game, false)
		auto.game.start_action("Taking down the %s…" % x.name.to_lower(), 0.8 + x.max_hp / 700.0, func() -> void: auto.dismantle(x), true)))
	_host.add_child(foot)

func _meter(row: HBoxContainer, what: String):
	var v := VBoxContainer.new(); v.add_theme_constant_override("separation", 3)
	v.add_child(UiKit.caption(what)); var b := UiKit.Meter.new(170.0, 7.0); v.add_child(b); row.add_child(v)
	return b

func _recipes() -> void:
	_host.add_child(UiKit.caption("What it makes", UiTheme.ACCENT))
	var sc := ScrollContainer.new(); sc.custom_minimum_size = Vector2(0, 246); sc.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	var grid := GridContainer.new(); grid.columns = 2; grid.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	grid.add_theme_constant_override("h_separation", 6); grid.add_theme_constant_override("v_separation", 6); sc.add_child(grid); _host.add_child(sc)
	var hud = auto.game.hud
	for id in auto.recipes_for(m.type):
		var r: Dictionary = auto.recipes[id]; var open: bool = auto.recipe_open(id); var on: bool = id == m.recipe
		var b: Button = U.row_button(hud, 46.0); b.custom_minimum_size = Vector2(396, 46); b.disabled = not open
		if on: b.add_theme_stylebox_override("normal", Hud.box(Color(Hud.ACCENT, 0.2), 2, Hud.ACCENT, 1))
		var row := HBoxContainer.new(); row.set_anchors_preset(Control.PRESET_FULL_RECT); row.offset_left = 8; row.offset_right = -8; row.mouse_filter = Control.MOUSE_FILTER_IGNORE; row.add_theme_constant_override("separation", 5)
		for k in r.inp:
			row.add_child(U.item_icon(hud, k, 30)); row.add_child(hud.label(str(r.inp[k]), 14, Hud.DIM))
		row.add_child(hud.label("›", 18, Hud.ACCENT)); row.add_child(U.item_icon(hud, r.out, 32))
		row.add_child(hud.label(("%d × " % r.n if r.n > 1 else "") + String(Items.def(r.out).name), 15, Hud.INK if open else Hud.DIM))
		row.add_child(UiKit.spacer(0, 0, true))
		row.add_child(hud.label("%s / min" % String.num(60.0 / r.time * r.n, 1).trim_suffix(".0") if open else "Later", 13, Hud.DIM))
		for c in row.get_children(): c.mouse_filter = Control.MOUSE_FILTER_IGNORE; if c is Label: c.size_flags_vertical = Control.SIZE_SHRINK_CENTER
		row.alignment = BoxContainer.ALIGNMENT_BEGIN; b.add_child(row)
		b.pressed.connect(func() -> void:
			auto.set_recipe(m, id); Sfx.play("ui_click"); _fill())
		grid.add_child(b)

## what waits in it, by hand in and by hand out
func _hoppers() -> void:
	var hud = auto.game.hud
	var row := HBoxContainer.new(); row.add_theme_constant_override("separation", 30)
	if m.def.has("recipe"):
		var a := HBoxContainer.new(); a.add_theme_constant_override("separation", 8); a.add_child(_mid(UiKit.caption("In", UiTheme.ACCENT)))
		for k in auto.recipes[m.recipe].inp:
			a.add_child(U.item_icon(hud, k, 34)); var id: String = k
			var l: Label = hud.label("", 15); l.custom_minimum_size = Vector2(26, 0); a.add_child(l)
			_live.append(func() -> void: l.text = str(int(m.inb.get(id, 0))) if m != null else "")
			var have: int = auto.game.player.inv.count(k)
			var b: Button = hud.button("Put in" if have > 0 else "None on you", func() -> void: give(m, id, 9999)); b.disabled = have == 0
			a.add_child(b)
		row.add_child(a)
	row.add_child(UiKit.spacer(0, 0, true))
	var o := HBoxContainer.new(); o.add_theme_constant_override("separation", 8); o.add_child(_mid(UiKit.caption("Out", UiTheme.ACCENT)))
	var what: Array = m.outb.keys()
	if what.is_empty(): o.add_child(hud.label("nothing yet", 14, Hud.DIM))
	for k in what:
		o.add_child(U.item_icon(hud, k, 34)); var id: String = k
		var l: Label = hud.label("", 15); o.add_child(l); _live.append(func() -> void: l.text = str(int(m.outb.get(id, 0))) if m != null else "")
	if not what.is_empty(): o.add_child(hud.button("Take", func() -> void: take(m)))
	row.add_child(o); _host.add_child(row)
	for c in _live: c.call()

static func _mid(l: Control) -> Control:
	l.size_flags_vertical = Control.SIZE_SHRINK_CENTER
	return l

## fuel for engines, rounds for the rifle
func _feed() -> void:
	var hud = auto.game.hud
	var list: Array = m.def.fuels if m.def.has("fuels") else ["ammo_rifle"]
	var inside := ""
	for s in m.inv.stacks: inside += ("  ·  " if inside != "" else "") + "%d %s" % [int(s.n), String(Items.def(s.id).name)]
	_host.add_child(UiKit.body("In it: " + (inside if inside != "" else "nothing"), 15))
	var row := HBoxContainer.new(); row.add_theme_constant_override("separation", 10); var any := false
	for k in list:
		var have: int = auto.game.player.inv.count(k)
		if have <= 0: continue
		any = true; var id: String = k
		var b: Button = U.row_button(hud, 48.0); b.custom_minimum_size = Vector2(178, 48); b.size_flags_horizontal = Control.SIZE_SHRINK_BEGIN
		var r := HBoxContainer.new(); r.set_anchors_preset(Control.PRESET_FULL_RECT); r.offset_left = 8; r.mouse_filter = Control.MOUSE_FILTER_IGNORE; r.add_theme_constant_override("separation", 8)
		r.add_child(U.item_icon(hud, k, 34)); r.add_child(_mid(hud.label("Put in %s  (%d)" % [String(Items.def(k).name).to_lower(), have], 14))); b.add_child(r)
		b.pressed.connect(func() -> void: give(m, id, 1 if id == "gas_can" else 9999))
		row.add_child(b)
	if not any:
		var names: Array = []
		for k in list: names.append(String(Items.def(k).name).to_lower())
		row.add_child(hud.label("You carry nothing it takes (%s)." % ", ".join(names), 14, Hud.DIM))
	if not m.inv.stacks.is_empty():
		row.add_child(UiKit.spacer(0, 0, true))
		row.add_child(hud.button("Empty it", func() -> void:
			for s in m.inv.stacks: auto.game.player.inv.add_stack(s)
			m.inv.stacks = []; Sfx.play("pickup"); _fill()))
	_host.add_child(row)

## hand over up to n of something; how many it took
func give(to, id: String, n: int) -> int:
	var pi: Inventory = auto.game.player.inv
	var k := 0
	while k < n and pi.count(id) > 0 and auto.accepts(to, id):
		pi.remove(id, 1); auto.insert(to, id); k += 1
	if k > 0:
		Sfx.play("pour" if id == "gas_can" and Sfx.index.has("pour") else "drop", {"pos": to.centre() + Vector3(0, 1, 0)})
		if auto.game.hud.window_kind != "auto_machine": auto.game.hud.notify("Put %d %s in the %s." % [k, String(Items.def(id).name).to_lower(), to.name.to_lower()], "")
	else:
		Sfx.play("ui_error")
		if pi.count(id) > 0: auto.game.hud.notify("It will not hold any more.", "")
	if _host != null: _fill()
	return k

func take(of) -> void:
	for k in of.outb:
		auto.game.player.inv.add(k, int(of.outb[k]))
		auto.game.hud.notify("+%d %s" % [int(of.outb[k]), String(Items.def(k).name)], "")
	of.outb = {}; of.out_n = 0; Sfx.play("pickup")
	if _host != null: _fill()

# ------------------------------------------------------------------ a step taken
func celebrate(s: Array) -> void:
	for c in _note_box.get_children(): c.queue_free()
	var a := UiKit.heading(String(s[0]), 24, UiTheme.ACCENT2); a.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; _note_box.add_child(a)
	if String(s[4]) != "":
		var b := UiKit.body("You can now build:  " + String(s[4]), 15); b.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; _note_box.add_child(b)
	if auto.step < D.STEPS.size():
		var c := UiKit.body(String(D.STEPS[auto.step][1]) + "   [%s]" % key_name(), 14, UiTheme.DIM); c.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; _note_box.add_child(c)
	_note_t = 7.0; Sfx.play("level_up" if Sfx.index.has("level_up") else "ui_open")
