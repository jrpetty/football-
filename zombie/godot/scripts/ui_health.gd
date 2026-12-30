class_name UiHealth
extends RefCounted
## The health window: a figure coloured by the state of each part, and beside it one of four pages: the wounds, each
## with what can be done for it now, in the order a nurse would; the clothes, layer by layer; what the body has in
## store and what it weighs; what pulls the mood up or down. On the right, how you are overall and what you are good
## at. Numbers update in place; a page is rebuilt only when what it shows has changed.

const VITALS := [["health", "Overall health"], ["blood", "Blood loss"], ["pain", "Pain"], ["panic", "Panic"], ["temp", "Temperature"], ["wet", "Wetness"], ["sick", "Sickness"], ["cold", "Cold"], ["arms", "Arms, strain"], ["legs", "Legs, strain"], ["pk", "Painkillers"], ["ab", "Antibiotics"]]
const PAGES := [["wounds", "Wounds"], ["clothes", "Clothes"], ["food", "Food"], ["mood", "Mood"]]
const TIPS := {
	"wounds": "Clean it, take out what is in it, then cover it. A bandage over dirt or glass turns bad. Change dressings that have soaked through.",
	"clothes": "Layers add up. Wet cloth hardly warms; wool still does. Teeth and nails tear holes, and holes let teeth and wind in.",
	"food": "A body needs more than a full stomach. Eat different things, and keep something green on the table.",
	"mood": "Moods have reasons. Take away what weighs on you, and give yourself something good now and then.",
}
const WOUND_NAMES := {"scratch": "Scratch", "laceration": "Laceration", "bite": "Bite", "bullet": "Bullet wound", "fracture": "Fracture", "burn": "Burn"}

var hud: Hud
var _built := false
var figure: Figure = null
var page := "wounds"
var _tabs: Dictionary = {}
var _tip: Label
var _cards: VBoxContainer
var _vals: Dictionary = {}
var _fever: Label
var _fever_box: Control
var _skills: Dictionary = {}
var _sig := ""
var _t := 0.0
var _data: Dictionary = {}

func _init(h: Hud) -> void:
	hud = h

func closed() -> void:
	_built = false
	figure = null

func build(v: VBoxContainer) -> void:
	_built = true
	_sig = "\u0001"; _vals.clear(); _skills.clear(); _t = 0.0
	if _data.is_empty():
		var d = World.read_json("res://data/skills.json")
		if d is Dictionary: _data = d
	var p: Player = hud.game.player
	var cols := HBoxContainer.new(); cols.add_theme_constant_override("separation", 22); cols.size_flags_vertical = Control.SIZE_EXPAND_FILL
	v.add_child(cols)

	# left: the figure
	var left := VBoxContainer.new(); left.custom_minimum_size = Vector2(300, 0); left.add_theme_constant_override("separation", 8)
	left.add_child(UiKit.heading("Body", 17))
	figure = Figure.new(self); left.add_child(figure)
	var key := HBoxContainer.new(); key.alignment = BoxContainer.ALIGNMENT_CENTER; key.add_theme_constant_override("separation", 14)
	for k in [["Sound", UiTheme.good()], ["Hurt", UiTheme.warn()], ["Failing", UiTheme.bad()]]:
		var sw := ColorRect.new(); sw.color = k[1]; sw.custom_minimum_size = Vector2(10, 10); sw.size_flags_vertical = Control.SIZE_SHRINK_CENTER
		var kh := HBoxContainer.new(); kh.add_theme_constant_override("separation", 6)
		kh.add_child(sw); kh.add_child(UiKit.caption(String(k[0]), UiTheme.DIM, 11)); key.add_child(kh)
	left.add_child(key)
	cols.add_child(left)

	# middle: one of the four pages
	var mid := VBoxContainer.new(); mid.size_flags_horizontal = Control.SIZE_EXPAND_FILL; mid.add_theme_constant_override("separation", 8)
	var bar := HBoxContainer.new(); bar.add_theme_constant_override("separation", 2); _tabs.clear()
	for q in PAGES:
		var id0 := String(q[0]); var tb := hud.inventory._pill(String(q[1]), id0 == page)
		tb.add_theme_font_size_override("font_size", 15); tb.pressed.connect(func() -> void: show_page(id0)); _tabs[id0] = tb; bar.add_child(tb)
	mid.add_child(bar)
	var sc := ScrollContainer.new(); sc.size_flags_vertical = Control.SIZE_EXPAND_FILL; sc.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	_cards = VBoxContainer.new(); _cards.size_flags_horizontal = Control.SIZE_EXPAND_FILL; _cards.add_theme_constant_override("separation", 6)
	sc.add_child(_cards); mid.add_child(sc)
	_tip = UiKit.body(String(TIPS[page]), 13, UiTheme.FAINT, true)
	mid.add_child(_tip)
	var foot := HBoxContainer.new(); foot.add_theme_constant_override("separation", 6)
	for hnt in [[Settings.key_name("bandage"), "Bandage the worst wound"], [Settings.key_name("inventory"), "Inventory"], [Settings.key_name("health"), "Close"]]:
		foot.add_child(UiKit.KeyCap.new(String(hnt[0]), 12))
		var hl := UiKit.body(String(hnt[1]), 13, UiTheme.DIM); hl.size_flags_vertical = Control.SIZE_SHRINK_CENTER
		foot.add_child(hl); foot.add_child(UiKit.spacer(0, 8))
	mid.add_child(foot)
	cols.add_child(mid)

	# right: condition and skills
	var right := VBoxContainer.new(); right.custom_minimum_size = Vector2(372, 0); right.add_theme_constant_override("separation", 8)
	right.add_child(UiKit.heading("Condition", 17))
	var grid := GridContainer.new(); grid.columns = 4; grid.add_theme_constant_override("h_separation", 10); grid.add_theme_constant_override("v_separation", 5)
	for row in VITALS:
		var kl := UiKit.body(String(row[1]), 13, UiTheme.DIM); kl.custom_minimum_size = Vector2(112, 0)
		var vl := UiKit.body("", 13, UiTheme.INK); vl.custom_minimum_size = Vector2(54, 0); vl.horizontal_alignment = HORIZONTAL_ALIGNMENT_RIGHT
		vl.add_theme_font_override("font", UiTheme.font("num"))
		grid.add_child(kl); grid.add_child(vl); _vals[row[0]] = vl
	right.add_child(grid)
	var fb := UiKit.Frame.new(Color(UiTheme.bad(), 0.12), 10.0, Color(UiTheme.bad(), 0.6)); fb.marks = false; fb.grain = 0.0
	_fever = UiKit.body("", 13, Color(1.0, 0.78, 0.72), true); _fever.custom_minimum_size = Vector2(330, 0)
	fb.add_child(_fever); fb.visible = false; _fever_box = fb
	right.add_child(fb)
	right.add_child(UiKit.spacer(2))
	right.add_child(UiKit.heading("Skills", 17))
	var ssc := ScrollContainer.new(); ssc.size_flags_vertical = Control.SIZE_EXPAND_FILL; ssc.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	var sv := VBoxContainer.new(); sv.size_flags_horizontal = Control.SIZE_EXPAND_FILL; sv.add_theme_constant_override("separation", 2)
	var group := ""
	for sk in _data.get("skills", []):
		var id := String(sk.id)
		if not p.xp.has(id):
			continue
		if String(sk.group) != group:
			group = String(sk.group)
			if sv.get_child_count() > 0: sv.add_child(UiKit.spacer(3))
			sv.add_child(UiKit.caption(group, UiTheme.FAINT, 11))
		var row2 := HBoxContainer.new(); row2.add_theme_constant_override("separation", 8)
		row2.tooltip_text = String(sk.desc); row2.mouse_filter = Control.MOUSE_FILTER_PASS
		var ic := TextureRect.new(); ic.texture = hud.icon("skill_" + id); ic.custom_minimum_size = Vector2(18, 18)
		ic.expand_mode = TextureRect.EXPAND_IGNORE_SIZE; ic.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED; ic.mouse_filter = Control.MOUSE_FILTER_IGNORE
		var nl := UiKit.body(String(sk.name), 14, UiTheme.INK); nl.custom_minimum_size = Vector2(104, 0)
		var pips := UiKit.Pips.new(0, 0.0, 150.0, 8.0); pips.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		var lv := UiKit.body("0", 14, UiTheme.INK); lv.custom_minimum_size = Vector2(22, 0); lv.horizontal_alignment = HORIZONTAL_ALIGNMENT_RIGHT
		lv.add_theme_font_override("font", UiTheme.font("num"))
		var boost := UiKit.caption("×3", UiTheme.BLUE, 12); boost.custom_minimum_size = Vector2(20, 0); boost.size_flags_vertical = Control.SIZE_SHRINK_CENTER
		row2.add_child(ic); row2.add_child(nl); row2.add_child(pips); row2.add_child(boost); row2.add_child(lv)
		sv.add_child(row2); _skills[id] = [pips, lv, boost]
	ssc.add_child(sv); right.add_child(ssc)
	cols.add_child(right)
	refresh()

func show_page(id: String) -> void:
	page = id; _sig = "\u0001"; _tip.text = String(TIPS[id])
	for k in _tabs: _tabs[k].set_pressed_no_signal(k == id)
	refresh()

func _page() -> void:
	match page:
		"wounds": _wounds()
		"clothes": _clothes()
		"food": _food()
		"mood": _mood()

func refresh() -> void:
	if not _built:
		return
	_page()
	_numbers()
	if figure != null: figure.queue_redraw()

func tick(dt: float) -> void:
	if not _built:
		return
	_t -= dt
	if _t <= 0.0:
		_t = 0.25
		_page(); _numbers()
	if figure != null and figure.bleeding:
		figure.queue_redraw()

func _put(key: String, text: String, col := UiTheme.INK) -> void:
	var l: Label = _vals[key]
	if l.text != text:
		l.text = text
		l.add_theme_color_override("font_color", col)

func _numbers() -> void:
	var p: Player = hud.game.player
	var st := p.stats
	var hp := st.health()
	_put("health", "%d%%" % int(round(hp)), UiTheme.condition(hp))
	_put("blood", "%d%%" % int(round(st.blood_loss)), UiTheme.bad() if st.blood_loss > 30.0 else (UiTheme.warn() if st.blood_loss > 8.0 else UiTheme.INK))
	_put("pain", str(int(round(st.pain))), UiTheme.warn() if st.pain > 35.0 else UiTheme.INK)
	_put("panic", str(int(round(st.panic))), UiTheme.warn() if st.panic > 40.0 else UiTheme.INK)
	_put("temp", UiKit.temp(st.body_temp), UiTheme.BLUE if st.body_temp < 36.2 else (UiTheme.bad() if st.body_temp > 37.6 else UiTheme.INK))
	_put("wet", "%d%%" % int(round(st.wetness * 100.0)))
	_put("sick", str(int(round(st.sickness))), UiTheme.warn() if st.sickness > 15.0 else UiTheme.INK)
	_put("cold", "—" if st.cold < 0.05 else ("%d%%" % int(st.cold * 100.0)), UiTheme.warn() if st.cold > 0.4 else UiTheme.INK)
	_put("arms", "%d%%" % int(st.strain_arms), UiTheme.warn() if st.strain_arms > 55.0 else UiTheme.INK)
	_put("legs", "%d%%" % int(st.strain_legs), UiTheme.warn() if st.strain_legs > 55.0 else UiTheme.INK)
	_put("pk", ("%.1f h" % st.painkiller_hrs) if st.painkiller_hrs > 0.0 else "—")
	_put("ab", ("%.1f h" % st.antibiotic_hrs) if st.antibiotic_hrs > 0.0 else "—")
	var fever := st.knox_infected and st.knox >= 0.15
	if fever != _fever_box.visible: _fever_box.visible = fever
	if fever:
		var txt := "You feel feverish and weak. The bite… it's spreading. %sOnly the Antiviral Serum can stop it." % ("You do not have long. " if st.knox > 0.6 else "")
		if _fever.text != txt: _fever.text = txt
	var now: float = hud.game.game_min
	for id in _skills:
		var e: Array = _skills[id]
		(e[0] as UiKit.Pips).set_level(p.level(id), p.skill_progress(id) if p.level(id) < 10 else 0.0)
		var lt := str(p.level(id))
		if (e[1] as Label).text != lt: (e[1] as Label).text = lt
		var on: bool = float(p.book_until.get(id, 0.0)) > now
		if (e[2] as Label).modulate.a != (1.0 if on else 0.0): (e[2] as Label).modulate.a = 1.0 if on else 0.0

func _changed(sig: String) -> bool:
	if sig == _sig: return false
	_sig = sig
	for c in _cards.get_children(): _cards.remove_child(c); c.queue_free()
	return true

func _card() -> VBoxContainer:
	var card := UiKit.Frame.new(Color(1, 1, 1, 0.025), 10.0); card.marks = false; card.grain = 0.0
	var cv := VBoxContainer.new(); cv.add_theme_constant_override("separation", 6); card.add_child(cv); _cards.add_child(card)
	return cv

func _text(l: Label, w := 0.0, right := false) -> Label:
	if w > 0.0: l.custom_minimum_size = Vector2(w, 0)
	else: l.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	l.size_flags_vertical = Control.SIZE_SHRINK_CENTER
	if right: l.horizontal_alignment = HORIZONTAL_ALIGNMENT_RIGHT
	return l

## what to do about something: the first thing that can be done stands out, what is missing says so
func _step_buttons(cv: VBoxContainer, acts: Array) -> void:
	var flow := HFlowContainer.new(); flow.add_theme_constant_override("h_separation", 6); flow.add_theme_constant_override("v_separation", 6)
	var first := true; var why: Array = []
	for a in acts:
		var off := String(a.get("off", "")); var cb: Callable = a.act
		var b := hud.button(String(a.label), cb, 0.0)
		b.custom_minimum_size = Vector2(0, 30); b.add_theme_font_size_override("font_size", 13); b.disabled = off != ""
		b.tooltip_text = off if off != "" else String(a.get("sub", ""))
		if off == "" and first:
			b.add_theme_stylebox_override("normal", UiTheme.flat_m(Color(UiTheme.ACCENT, 0.12), UiTheme.ACCENT, 1, 12, 5)); b.add_theme_color_override("font_color", UiTheme.ACCENT2)
			first = false
			if String(a.get("sub", "")) != "": why.push_front(String(a.label) + ": " + String(a.sub).to_lower().replace("  ·  ", ". "))
		elif off != "": why.append(off)
		flow.add_child(b)
	cv.add_child(flow)
	if not why.is_empty():
		var t := UiKit.body("  ·  ".join(PackedStringArray(why.slice(0, 3))), 12, UiTheme.FAINT, true); cv.add_child(t)

static func wound_words(w: Dictionary) -> Array:
	var out: Array = []; var inside := String(w.get("inside", ""))
	if inside != "": out.append([("Bullet inside" if inside == "bullet" else "Glass in it"), 2])
	if not w.bandaged and float(w.bleed) > 0.05: out.append(["Bleeding badly" if float(w.bleed) > 1.2 else "Bleeding", 2])
	if float(w.infection) > 0.05: out.append(["Infected %d%%" % int(float(w.infection) * 100.0), 2])
	if w.bandaged: out.append(["Dressing soaked through" if float(w.get("soak", 0.0)) > 0.6 else ("Dirty dressing" if w.dirty else ("Plaster" if String(w.get("with", "")) == "plaster" else "Bandaged")), 1 if w.dirty or float(w.get("soak", 0.0)) > 0.6 else 0])
	elif w.type != "fracture": out.append(["Dirty", 1] if float(w.get("dirt", 0.3)) > 0.35 else ["Clean", 0])
	if w.stitched: out.append(["Stitched", 0])
	if w.splinted: out.append(["Splinted", 0])
	elif w.type == "fracture": out.append(["Not set", 2])
	if w.get("cream", false): out.append(["Cream on it", 0])
	return out

func _chips(rows: Array) -> HFlowContainer:
	var h := HFlowContainer.new(); h.add_theme_constant_override("h_separation", 5); h.add_theme_constant_override("v_separation", 4)
	for r in rows:
		var c: Color = [UiTheme.DIM, UiTheme.warn(), UiTheme.bad()][int(r[1])]
		var f := PanelContainer.new(); f.add_theme_stylebox_override("panel", UiTheme.flat_m(Color(c, 0.12), Color(c, 0.45), 1, 7, 1)); f.mouse_filter = Control.MOUSE_FILTER_IGNORE
		f.add_child(UiKit.body(String(r[0]), 12, c.lerp(UiTheme.INK, 0.35))); h.add_child(f)
	return h

func _wounds() -> void:
	var p: Player = hud.game.player
	var st := p.stats
	var body = hud.game.modules.get("sys_body")
	var sig := ""
	for part in Stats.PARTS:
		var pd: Dictionary = st.parts[part[0]]
		sig += "%d:" % int(float(pd.hp))
		for w in pd.wounds:
			sig += "%s%d%d%d%d%d%d%d%d%s%d;" % [w.type, int(float(w.bleed) > 0.05), int(w.bandaged), int(w.dirty), int(w.stitched), int(w.splinted), int(float(w.infection) * 50.0), int((1.0 - float(w.heal)) * 20.0), int(float(w.get("dirt", 0.0)) * 8.0), String(w.get("inside", "")), int(float(w.get("soak", 0.0)) > 0.6)]
	for id in ["bandage", "rag", "disinfectant", "poultice", "splint", "suture_kit", "sewing_kit", "tweezers", "plaster", "burn_cream", "water_bottle", "bourbon"]:
		sig += "1" if p.inv.count(id) > 0 else "0"
	if not _changed(sig): return
	var sound: Array = []
	for part in Stats.PARTS:
		var pid := String(part[0]); var pd2: Dictionary = st.parts[pid]
		var hp := float(pd2.hp)
		if pd2.wounds.is_empty() and hp > 97.0:
			sound.append(String(part[1]).to_lower()); continue
		var cv := _card()
		var head := HBoxContainer.new(); head.add_theme_constant_override("separation", 10)
		var m := UiKit.Meter.new(120.0, 4.0, UiTheme.condition(hp)); m.value = hp / 100.0; m.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		var hl := UiKit.body(str(int(round(hp))), 14, UiTheme.condition(hp)); hl.add_theme_font_override("font", UiTheme.font("num"))
		head.add_child(_text(UiKit.heading(String(part[1]), 15), 110.0)); head.add_child(m); head.add_child(_text(hl, 30.0, true)); cv.add_child(head)
		var wi := 0
		for w in pd2.wounds:
			var row := HBoxContainer.new(); row.add_theme_constant_override("separation", 8)
			var bad: bool = float(w.infection) > 0.3 or String(w.get("inside", "")) != "" or (float(w.bleed) > 0.05 and not w.bandaged)
			var desc := String(WOUND_NAMES.get(String(w.type), String(w.type).capitalize()))
			if w.has("spot"): desc += ", " + Stats.place(pid, String(w.spot))
			var dot := ColorRect.new(); dot.color = UiTheme.bad() if bad else UiTheme.DIM; dot.custom_minimum_size = Vector2(3, 18); dot.size_flags_vertical = Control.SIZE_SHRINK_CENTER
			row.add_child(dot); row.add_child(_text(UiKit.body(desc, 15, Color(1.0, 0.76, 0.68) if bad else UiTheme.INK)))
			row.add_child(_text(UiKit.body("%d%% healed" % int(round((1.0 - clampf(float(w.heal), 0.0, 1.0)) * 100.0)), 12, UiTheme.FAINT), 84.0, true))
			cv.add_child(row); cv.add_child(_chips(wound_words(w)))
			var acts: Array = body.treatments(pid, wi) if body != null else []
			if not acts.is_empty(): _step_buttons(cv, acts)
			wi += 1
		if pd2.wounds.is_empty(): cv.add_child(UiKit.body("Bruised. It mends by itself.", 13, UiTheme.FAINT))
	if not sound.is_empty():
		var cv2 := _card(); cv2.add_child(UiKit.body("Nothing wrong with your %s." % ", ".join(PackedStringArray(sound)) if sound.size() < Stats.PARTS.size() else "Not a scratch on you.", 14, UiTheme.DIM, true))

func _bar_row(cv: VBoxContainer, title: String, value: float, word: String, col: Color, sub := "") -> void:
	var h := HBoxContainer.new(); h.add_theme_constant_override("separation", 12)
	h.add_child(_text(UiKit.body(title, 14, UiTheme.INK), 128.0))
	var m := UiKit.Meter.new(150.0, 5.0, col); m.value = clampf(value, 0.0, 1.0); m.size_flags_horizontal = Control.SIZE_EXPAND_FILL; h.add_child(m)
	h.add_child(_text(UiKit.body(word, 13, col.lerp(UiTheme.INK, 0.3)), 108.0, true)); cv.add_child(h)
	if sub != "": cv.add_child(UiKit.body(sub, 12, UiTheme.FAINT, true))

func _clothes() -> void:
	var p: Player = hud.game.player; var body = hud.game.modules.get("sys_body"); var sig := "c%d" % int(p.insulation() * 50.0)
	for slot in Player.WEAR:
		var s = p.worn.get(slot)
		if s != null: sig += "%s%s%d%d%d%d%d;" % [slot, s.id, int(float(s.get("wet", 0.0)) * 10.0), int(float(s.get("dirt", 0.0)) * 10.0), int(float(s.get("blood", 0.0)) * 10.0), int(s.get("holes", 0)), int(s.get("patch", 0))]
	sig += "%d%d%d" % [int(p.inv.has_tool("needle")), int(p.inv.count("rag") > 0), int(hud.game.ambient_temp())]
	if not _changed(sig): return
	var ins := p.insulation(); var air: float = hud.game.ambient_temp()
	# how cold it may get before standing about in these clothes chills the body
	var low := 36.5 - 18.0 - ins * 14.0; var cv := _card(); var okay := air >= low - 3.0
	_bar_row(cv, "Warmth", ins / 1.6, "%d%%" % int(round(ins * 100.0)), UiTheme.good() if okay else UiTheme.BLUE)
	cv.add_child(UiKit.body("Good for standing about outside down to %s. It is %s out there." % [UiKit.temp(low - 3.0, 0), UiKit.temp(air, 0)], 13, UiTheme.DIM, true))
	var pr := [p.protection("torso"), p.protection("armL", "forearm"), p.protection("legs")]
	cv.add_child(UiKit.body("Stops a bite: body %d%%, arms %d%%, legs %d%%   ·   a scratch: %d%%, %d%%, %d%%" % [int(pr[0].bite * 100.0), int(pr[1].bite * 100.0), int(pr[2].bite * 100.0), int(pr[0].scratch * 100.0), int(pr[1].scratch * 100.0), int(pr[2].scratch * 100.0)], 13, UiTheme.DIM, true))
	for slot in Player.WEAR:
		var s = p.worn.get(slot)
		if s == null: continue
		var v := _card(); var h := HBoxContainer.new(); h.add_theme_constant_override("separation", 10)
		var ic := TextureRect.new(); ic.texture = hud.icon("item_" + String(s.id)); ic.custom_minimum_size = Vector2(34, 34); ic.expand_mode = TextureRect.EXPAND_IGNORE_SIZE; ic.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
		h.add_child(ic); h.add_child(_text(UiKit.body(String(Items.def(s.id).name), 15)))
		h.add_child(_text(UiKit.caption(String(UiInventory.SLOT_NAME.get(slot, slot)), UiTheme.FAINT, 11), 70.0, true))
		h.add_child(_text(UiKit.body("warmth %d%%" % int(round(Player.garment(s, "insul") * 100.0)), 13, UiTheme.DIM), 92.0, true)); v.add_child(h)
		var chips: Array = []
		if body != null:
			for q in String(body.garment_state(s)).split(", ", false): chips.append([q.substr(0, 1).to_upper() + q.substr(1), 2 if q in ["soaked", "filthy"] else (1 if q in ["wet", "dirty", "bloodstained"] or "hole" in q else 0)])
		if not chips.is_empty(): v.add_child(_chips(chips))
		var acts: Array = body.item_acts(s, slot) if body != null else []
		if not acts.is_empty(): _step_buttons(v, acts)
	if p.worn.feet == null: _card().add_child(UiKit.body("You are walking about with bare feet. Glass and nails will find them.", 14, UiTheme.warn(), true))

func _food() -> void:
	var st: Stats = hud.game.player.stats
	if not _changed("f%d%d%d%d%d%s" % [int(st.carb / 3.0), int(st.prot / 3.0), int(st.fat / 3.0), int(st.vit / 3.0), int(st.kg * 5.0), str(st.eaten)]): return
	var cv := _card(); var h := HBoxContainer.new(); h.add_theme_constant_override("separation", 12); var b := st.build()
	h.add_child(_text(UiKit.heading("%.1f kg" % st.kg, 24), 120.0)); h.add_child(_text(UiKit.body("You look %s." % b if b != "starved" else "There is nothing left of you.", 15, UiTheme.DIM))); cv.add_child(h)
	cv.add_child(UiKit.body({"starved": "Your body is eating itself.", "underweight": "You tire at once, and every blow lands on bone.", "lean": "Quick on your feet, with nothing to spare.", "healthy": "Strong, with something in reserve for a bad week.", "heavy": "The cold bothers you less. Running bothers you more.", "very heavy": "You are out of breath before the fight begins."}[b], 13, UiTheme.FAINT, true))
	var v2 := _card(); v2.add_child(UiKit.heading("What the body has in store", 14))
	for r in [["Energy", st.carb, "Tires quickly", "Bread, rice, potatoes, sugar"], ["Protein", st.prot, "Weak blows, slow healing", "Meat, fish, beans, eggs"], ["Fat", st.fat, "Always cold and hungry", "Oil, nuts, cheese, fatty meat"], ["Vitamins", st.vit, "Wounds and colds linger", "Fruit, greens, vegetables"]]:
		var k := float(r[1]); _bar_row(v2, String(r[0]), k / 100.0, "plenty" if k > 65.0 else ("enough" if k > 35.0 else ("low" if k > 15.0 else "none left")), UiTheme.condition(minf(100.0, k * 1.5)), "%s. Find: %s." % [r[2], String(r[3]).to_lower()] if k < 35.0 else "")
	var v3 := _card(); v3.add_child(UiKit.heading("Lately you ate", 14))
	if st.eaten.is_empty(): v3.add_child(UiKit.body("Nothing yet.", 14, UiTheme.FAINT))
	else:
		var row := HFlowContainer.new(); row.add_theme_constant_override("h_separation", 14); row.add_theme_constant_override("v_separation", 6)
		for id in st.eaten:
			if not Items.exists(String(id)): continue
			var q := HBoxContainer.new(); q.add_theme_constant_override("separation", 6); var ic := TextureRect.new(); ic.texture = hud.icon("item_" + String(id)); ic.custom_minimum_size = Vector2(26, 26); ic.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
			ic.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED; q.add_child(ic); q.add_child(UiKit.body(String(Items.def(String(id)).name), 13, UiTheme.DIM)); row.add_child(q)
		v3.add_child(row)
		if st.eaten.size() >= 5: v3.add_child(UiKit.body("%d different things in your last %d meals. %s" % [st.variety(), st.eaten.size(), "That is a decent table." if st.variety() >= 5 else ("Not much of a change." if st.variety() > 2 else "The same again and again wears you down.")], 13, UiTheme.FAINT, true))

func _mood() -> void:
	var st: Stats = hud.game.player.stats; var sig := "m%d%d" % [int(st.unhappy), int(st.trend * 5.0)]
	for q in st.factors: sig += String(q[0]) + str(int(float(q[1]) * 5.0))
	for q in st.memories: sig += String(q[0]) + str(int(q[1]))
	if not _changed(sig): return
	var good := 100.0 - st.unhappy; var cv := _card()
	var word := "content" if good > 80.0 else ("all right" if good > 62.0 else ("low" if good > 42.0 else ("miserable" if good > 22.0 else "close to giving up")))
	_bar_row(cv, "You feel", good / 100.0, word, UiTheme.condition(good))
	cv.add_child(UiKit.body("Slowly getting worse." if st.trend > 0.4 else ("Sinking fast." if st.trend > 3.0 else ("Slowly getting better." if st.trend < -0.4 else "Holding steady.")), 13, UiTheme.bad() if st.trend > 0.4 else (UiTheme.good() if st.trend < -0.4 else UiTheme.DIM)))
	if st.bored > 40.0: _bar_row(cv, "Boredom", st.bored / 100.0, "restless" if st.bored < 75.0 else "very bored", UiTheme.warn())
	var v2 := _card(); v2.add_child(UiKit.heading("Right now", 14)); var rows: Array = st.factors.duplicate(); rows.sort_custom(func(a, b) -> bool: return absf(float(a[1])) > absf(float(b[1])))
	for q in rows:
		var k := float(q[1]); var n := clampi(int(ceil(absf(k) / 0.7)), 1, 4)
		_line(v2, String(q[0]), ("−" if k > 0.0 else "+").repeat(n), k > 0.0)
	var v3 := _card(); v3.add_child(UiKit.heading("Still on your mind", 14))
	if st.memories.is_empty(): v3.add_child(UiKit.body("Nothing much. An ordinary day, as days go now.", 13, UiTheme.FAINT, true))
	for q in st.memories.slice(0, 9):
		var ago := st.hours_survived - float(q[2])
		_line(v3, String(q[0]), "%+d" % int(-roundf(float(q[1]))) if absf(float(q[1])) >= 0.5 else "·", float(q[1]) > 0.0, "just now" if ago < 0.7 else ("%d h ago" % int(ceil(ago))))

func _line(v: VBoxContainer, text: String, mark: String, bad: bool, when := "") -> void:
	var h := HBoxContainer.new(); h.add_theme_constant_override("separation", 10)
	var m := UiKit.body(mark, 15, UiTheme.bad() if bad else UiTheme.good()); m.add_theme_font_override("font", UiTheme.font("num"))
	h.add_child(_text(m, 44.0)); h.add_child(_text(UiKit.body(text, 14, UiTheme.INK)))
	if when != "": h.add_child(_text(UiKit.body(when, 12, UiTheme.FAINT), 80.0, true))
	v.add_child(h)

# ------------------------------------------------------------------ the figure
## one of the game's people as a cast, seen as in a mirror (left is left); every wound sits where it is
class Figure extends Control:
	const H := 520.0
	const AT := {"scalp": Vector2(0, 38), "face": Vector2(6, 98), "neck": Vector2(4, 146), "chest": Vector2(-34, 235), "belly": Vector2(14, 385), "back": Vector2(40, 300), "shoulder": Vector2(-84, 192),
		"upper arm": Vector2(-101, 262), "forearm": Vector2(-103, 402), "hand": Vector2(-101, 508), "thigh": Vector2(-48, 610), "shin": Vector2(-50, 780), "foot": Vector2(-48, 945)}
	const LABELS := [["head", Vector2(46, 60), false], ["torso", Vector2(0, 330), false], ["armL", Vector2(-140, 330), true], ["armR", Vector2(140, 330), false], ["legL", Vector2(-104, 720), true], ["legR", Vector2(104, 720), false]]
	var ui: UiHealth
	var bleeding := false
	var cast: TextureRect
	var over: Control

	func _init(u: UiHealth) -> void:
		ui = u
		custom_minimum_size = Vector2(300, H + 10.0); mouse_filter = Control.MOUSE_FILTER_IGNORE
		cast = TextureRect.new(); cast.texture = load("res://assets/ui/body.png"); cast.expand_mode = TextureRect.EXPAND_IGNORE_SIZE; cast.mouse_filter = Control.MOUSE_FILTER_IGNORE
		cast.size = Vector2(H * 0.28, H); cast.position = Vector2(150.0 - H * 0.14, 4.0)
		var m := ShaderMaterial.new(); m.shader = load("res://shaders/ui_body.gdshader")
		m.set_shader_parameter("mask_a", load("res://assets/ui/body_mask_a.png")); m.set_shader_parameter("mask_b", load("res://assets/ui/body_mask_b.png")); cast.material = m
		add_child(cast)
		over = Control.new(); over.set_anchors_preset(Control.PRESET_FULL_RECT); over.mouse_filter = Control.MOUSE_FILTER_IGNORE; over.draw.connect(_over); add_child(over)

	func _to(v: Vector2) -> Vector2: return Vector2(150.0, 4.0) + v * H / 1000.0

	func _draw() -> void:
		var st: Stats = ui.hud.game.player.stats; var cols: Array = []; var glow: Array = []
		for id in ["head", "torso", "armL", "armR", "legL", "legR"]:
			var hp := float(st.parts[id].hp)
			var c := UiTheme.good().lerp(UiTheme.warn(), clampf((100.0 - hp) / 45.0, 0.0, 1.0)).lerp(UiTheme.bad(), clampf((60.0 - hp) / 40.0, 0.0, 1.0))
			cols.append(Color(c.r, c.g, c.b, clampf((100.0 - hp) / 45.0, 0.0, 0.85))); glow.append(0.0)
		var m := cast.material as ShaderMaterial; m.set_shader_parameter("part", cols); m.set_shader_parameter("glow", glow)
		# a floor to stand on
		draw_set_transform(_to(Vector2(0, 978)), 0.0, Vector2(1.0, 0.16)); draw_circle(Vector2.ZERO, 92.0, Color(0, 0, 0, 0.35), true, -1.0, true); draw_arc(Vector2.ZERO, 92.0, 0.0, TAU, 60, UiTheme.LINE2, 1.5, true); draw_set_transform(Vector2.ZERO)
		over.queue_redraw()

	func _over() -> void:
		var st: Stats = ui.hud.game.player.stats
		bleeding = false
		var t := Time.get_ticks_msec() * 0.001
		for id in ["legL", "legR", "armL", "armR", "torso", "head"]:
			var seen := {}
			for w in st.parts[id].wounds:
				var spot := String(w.get("spot", {"head": "face", "torso": "chest"}.get(id, "forearm" if String(id).begins_with("arm") else "shin")))
				var v: Vector2 = AT.get(spot, Vector2.ZERO)
				if String(id).ends_with("R") and String(id) != "torso": v.x = -v.x
				var n := int(seen.get(spot, 0)); seen[spot] = n + 1
				var pos := _to(v) + Vector2(12.0 * (n % 2), 12.0 * ceil(n / 2.0))
				if float(w.bleed) > 0.05 and not w.bandaged:
					bleeding = true
					var k := fmod(t * 0.9 + n * 0.3, 1.0)
					over.draw_arc(pos, 5.0 + k * 11.0, 0.0, TAU, 28, Color(UiTheme.bad(), 0.8 * (1.0 - k)), 1.5, true)
					over.draw_circle(pos, 6.0, Color(0, 0, 0, 0.6), true, -1.0, true); over.draw_circle(pos, 4.5, UiTheme.bad(), true, -1.0, true)
				elif w.bandaged:
					var r := Rect2(pos - Vector2(8, 4), Vector2(16, 8)); var cl := Color(0.9, 0.88, 0.82) if not w.dirty and float(w.get("soak", 0.0)) < 0.6 else Color(0.66, 0.42, 0.34)
					over.draw_rect(r.grow(1.0), Color(0, 0, 0, 0.7)); over.draw_rect(r, cl); over.draw_rect(Rect2(pos - Vector2(2.5, 4), Vector2(5, 8)), cl.darkened(0.18))
				else:
					over.draw_circle(pos, 5.5, Color(0, 0, 0, 0.6), true, -1.0, true); over.draw_circle(pos, 3.5, UiTheme.warn(), true, -1.0, true)
				if float(w.infection) > 0.05: over.draw_arc(pos, 10.0, 0.0, TAU, 24, Color(0.66, 0.82, 0.3), 1.8, true)
				if String(w.get("inside", "")) != "": over.draw_line(pos + Vector2(4, -4), pos + Vector2(12, -12), Color(0.9, 0.95, 1.0), 2.0, true)
		# part names with their numbers, out to the sides
		for e in LABELS:
			var hp2 := float(st.parts[e[0]].hp); var nm := ""
			for q in Stats.PARTS:
				if q[0] == e[0]: nm = String(q[1]).to_upper()
			if e[0] == "torso":
				if hp2 > 97.0: continue
				var oc := _to(e[1]) - Vector2(40, 0); UiKit.text(over, "num", oc, str(int(round(hp2))), 16, UiTheme.INK, HORIZONTAL_ALIGNMENT_CENTER, 80); continue
			var o := _to(e[1]) - (Vector2(78, 0) if e[2] else Vector2.ZERO); var al := HORIZONTAL_ALIGNMENT_RIGHT if e[2] else HORIZONTAL_ALIGNMENT_LEFT
			UiKit.text(over, "cap", o, nm.replace("LEFT ", "L. ").replace("RIGHT ", "R. "), 11, UiTheme.DIM, al, 78.0, false)
			UiKit.text(over, "num", o + Vector2(0, 14), str(int(round(hp2))), 17, UiTheme.condition(hp2), al, 78.0, false)
