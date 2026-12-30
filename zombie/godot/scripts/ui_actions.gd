class_name UiActions
extends Control
## What can be done with the thing in front of you. Hold the interact key and the list opens beside the crosshair;
## the mouse or the wheel moves through it, letting go of the key does the marked line. The world does not stop.

const ROW := 32.0
const SUB := 46.0
const WIDE := 400.0

var title := ""
var note := ""
var list: Array = []
var sel := 0
var _open := false
var _a := 0.0
var _slide := 0.0                  # mouse travel not yet turned into a step
var _y := 0.0                      # where the marker is drawn (it glides)

func _init() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	modulate.a = 0.0; visible = false

func is_open() -> bool:
	return _open

func open(t: String, n: String, entries: Array) -> void:
	title = t; note = n; list = entries; sel = 0; _slide = 0.0; _open = true; visible = true
	_y = _row_y(0)
	Sfx.play("ui_hover")
	queue_redraw()

## shuts the list and hands back the marked entry (null if it was not open)
func close():
	if not _open:
		return null
	_open = false
	queue_redraw()
	return list[sel] if sel >= 0 and sel < list.size() else null

func move(d: int) -> void:
	if list.is_empty(): return
	var was := sel
	sel = clampi(sel + d, 0, list.size() - 1)
	if sel != was: Sfx.play("ui_hover")
	queue_redraw()

## true when the event was used up here
func input(ev: InputEvent) -> bool:
	if ev is InputEventMouseMotion:
		_slide += ev.relative.y
		while absf(_slide) > 26.0:
			move(1 if _slide > 0.0 else -1)
			_slide -= signf(_slide) * 26.0
		return true
	if ev is InputEventMouseButton and ev.pressed:
		match ev.button_index:
			MOUSE_BUTTON_WHEEL_DOWN: move(1)
			MOUSE_BUTTON_WHEEL_UP: move(-1)
			MOUSE_BUTTON_RIGHT: _cancel()
		return true
	if ev is InputEventKey and ev.pressed and not ev.echo:
		if ev.physical_keycode == KEY_ESCAPE: _cancel(); return true
		if ev.physical_keycode == KEY_DOWN: move(1); return true
		if ev.physical_keycode == KEY_UP: move(-1); return true
	return false

func _cancel() -> void:
	sel = -1; close()

func tick(dt: float) -> void:
	var want := 1.0 if _open else 0.0
	if _a != want:
		_a = move_toward(_a, want, dt * 10.0); modulate.a = _a
		if _a <= 0.0: visible = false
	if _open:
		var y := _row_y(maxi(sel, 0))
		if absf(y - _y) > 0.2:
			_y = lerpf(_y, y, 1.0 - exp(-dt * 24.0)); queue_redraw()

func _tall(i: int) -> float:
	return SUB if _small(i) != "" else ROW

func _small(i: int) -> String:
	var off := String(list[i].get("off", ""))
	return off if off != "" else String(list[i].get("sub", ""))

func _head() -> float:
	return 20.0 + (28.0 if title != "" else 0.0) + (22.0 if note != "" else 0.0)

func _row_y(i: int) -> float:
	var y := _head()
	for k in i: y += _tall(k)
	return y

func _draw() -> void:
	if list.is_empty(): return
	var tall := _row_y(list.size()) + 34.0
	var x := 56.0; var top := -minf(tall * 0.42, 210.0)
	# a dark slab that thins out to the right, with one warm edge
	var k := Color(0.03, 0.032, 0.03, 0.86); var z := Color(0.03, 0.032, 0.03, 0.0)
	draw_polygon(PackedVector2Array([Vector2(x, top), Vector2(x + WIDE * 0.62, top), Vector2(x + WIDE * 0.62, top + tall), Vector2(x, top + tall)]), PackedColorArray([k, k, k, k]))
	draw_polygon(PackedVector2Array([Vector2(x + WIDE * 0.62, top), Vector2(x + WIDE, top), Vector2(x + WIDE, top + tall), Vector2(x + WIDE * 0.62, top + tall)]), PackedColorArray([k, z, z, k]))
	draw_rect(Rect2(x, top, 2, tall), UiTheme.ACCENT)
	var y := top + 14.0
	if title != "":
		UiKit.text(self, "head", Vector2(x + 18, y - 2), title.to_upper(), 19, UiTheme.INK); y += 28.0
	if note != "":
		UiKit.text(self, "body", Vector2(x + 18, y - 2), UiKit.fit("body", note, 13, WIDE - 36.0), 13, UiTheme.ACCENT2); y += 22.0
	if sel >= 0:
		var h := _tall(sel)
		var c0 := Color(UiTheme.ACCENT, 0.24); var c1 := Color(UiTheme.ACCENT, 0.0)
		var my := top + _y - 3.0
		draw_polygon(PackedVector2Array([Vector2(x + 2, my), Vector2(x + WIDE, my), Vector2(x + WIDE, my + h - 2), Vector2(x + 2, my + h - 2)]), PackedColorArray([c0, c1, c1, c0]))
		draw_rect(Rect2(x + 2, my, 3, h - 2), UiTheme.ACCENT)
	for i in list.size():
		var e: Dictionary = list[i]
		var off := String(e.get("off", "")) != ""
		var ry := top + _row_y(i)
		var col := UiTheme.FAINT if off else (UiTheme.INK if i == sel else UiTheme.DIM)
		UiKit.text(self, "body", Vector2(x + 20, ry + 2), UiKit.fit("body", String(e.label), 17, WIDE - 44.0), 17, col)
		var s := _small(i)
		if s != "":
			UiKit.text(self, "body", Vector2(x + 20, ry + 23), UiKit.fit("body", s, 12, WIDE - 44.0), 12, Color(UiTheme.bad(), 0.9) if off else UiTheme.FAINT)
	var by := top + tall - 24.0
	UiKit.text(self, "cap", Vector2(x + 20, by), "LET GO TO CHOOSE", 10, UiTheme.FAINT)
