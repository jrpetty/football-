extends Node3D
## The television sets. While the grid holds there are still pictures: a newsroom emptying out, a cookery programme on
## repeat, the emergency authority. What is said shows as a line under the picture when you are near enough to hear.

const T := preload("res://scripts/home_text.gd")
const SCREEN := Vector3(0.0, 0.79, 0.232)
const SCREEN_SIZE := Vector2(0.5, 0.36)

var home
var game
var sets: Dictionary = {}           # Fix -> {ch, line, t, mesh, mat, light, heard}
var _shader: Shader
var learned: Dictionary = {}        # day -> true: one lesson a day

const CODE := "shader_type spatial;
render_mode unshaded;
uniform int ch = 0;
uniform float day = 1.0;
uniform float bright = 1.0;
float h(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
float n(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(h(i), h(i + vec2(1, 0)), f.x), mix(h(i + vec2(0, 1)), h(i + vec2(1, 1)), f.x), f.y); }
float box(vec2 p, vec2 c, vec2 s, float soft) { vec2 d = abs(p - c) - s; return 1.0 - smoothstep(0.0, soft, max(d.x, d.y)); }
float disc(vec2 p, vec2 c, vec2 r) { return 1.0 - smoothstep(0.85, 1.05, length((p - c) / r)); }
void fragment() {
	vec2 u = UV;
	// the tube bulges, and the picture rolls now and then
	vec2 q = u - 0.5; q *= 1.0 + dot(q, q) * 0.16; u = q + 0.5;
	float roll = step(0.985, h(vec2(floor(TIME * 1.7), 3.0)));
	u.y = fract(u.y + roll * fract(TIME * 2.0) * 0.3);
	u.x += (h(vec2(floor(u.y * 120.0), floor(TIME * 24.0))) - 0.5) * 0.006 * (1.0 + roll * 12.0);
	vec3 c = vec3(0.0);
	if (ch == 0) {                                   // the newsroom
		c = mix(vec3(0.05, 0.1, 0.22), vec3(0.12, 0.22, 0.42), 1.0 - u.y);
		c += vec3(0.1, 0.16, 0.24) * box(u, vec2(0.76, 0.3), vec2(0.17, 0.15), 0.01) * (0.6 + 0.4 * n(u * 22.0));
		if (day < 3.0) {
			float sway = sin(TIME * 0.7) * 0.006;
			c = mix(c, vec3(0.1, 0.09, 0.12), disc(u, vec2(0.4 + sway, 0.78), vec2(0.2, 0.26)));
			c = mix(c, vec3(0.62, 0.46, 0.36), disc(u, vec2(0.4 + sway, 0.4), vec2(0.075, 0.115)));
			c = mix(c, vec3(0.16, 0.09, 0.05), disc(u, vec2(0.4 + sway, 0.31), vec2(0.09, 0.075)));
		} else { c = mix(c, vec3(0.08, 0.08, 0.09), box(u, vec2(0.4 + sin(TIME * 0.3) * 0.01, 0.56), vec2(0.07, 0.14), 0.02)); }
		c = mix(c, vec3(0.22, 0.2, 0.2), box(u, vec2(0.45, 0.87), vec2(0.42, 0.11), 0.01));
		c = mix(c, vec3(0.6, 0.08, 0.06), box(u, vec2(0.34, 0.86), vec2(0.28, 0.035), 0.004));
		c += vec3(0.7) * box(u, vec2(0.3, 0.86), vec2(0.2, 0.008), 0.004) * step(0.4, h(floor(u * vec2(70.0, 1.0))));
	} else if (ch == 1) {                            // a warm kitchen
		c = mix(vec3(0.62, 0.46, 0.28), vec3(0.4, 0.26, 0.15), u.y) * (0.85 + 0.15 * step(0.5, fract(u.x * 9.0)));
		c = mix(c, vec3(0.75, 0.85, 0.9), box(u, vec2(0.2, 0.3), vec2(0.11, 0.14), 0.01));
		float busy = sin(TIME * 1.9) * 0.02;
		if (day < 5.0) {
			c = mix(c, vec3(0.32, 0.42, 0.56), disc(u, vec2(0.56, 0.76), vec2(0.16, 0.27)));
			c = mix(c, vec3(0.8, 0.62, 0.5), disc(u, vec2(0.56, 0.4), vec2(0.07, 0.105)));
			c = mix(c, vec3(0.75, 0.73, 0.7), disc(u, vec2(0.56, 0.32), vec2(0.09, 0.07)));
			c = mix(c, vec3(0.8, 0.62, 0.5), disc(u, vec2(0.46 + busy, 0.76), vec2(0.03, 0.045)));
		}
		c = mix(c, vec3(0.86, 0.8, 0.68), box(u, vec2(0.5, 0.92), vec2(0.5, 0.1), 0.01));
		c = mix(c, vec3(0.6, 0.15, 0.1), disc(u, vec2(0.76, 0.8), vec2(0.06, 0.05)));
	} else if (ch == 2) {                            // the emergency authority
		float bar = step(0.72, u.y) + step(u.y, 0.2);
		c = mix(vec3(0.02, 0.03, 0.16), vec3(0.75, 0.6, 0.05) * step(0.5, fract((u.x + u.y) * 7.0 + TIME * 0.12)), clamp(bar, 0.0, 1.0));
		float row = floor(u.y * 16.0);
		c += vec3(0.85) * step(0.35, h(vec2(floor(u.x * 34.0), row))) * box(u, vec2(0.5, 0.46), vec2(0.36, 0.17), 0.004) * step(0.3, fract(u.y * 16.0)) * step(0.2, fract(u.x * 34.0));
	} else { c = vec3(h(floor(u * vec2(180.0, 130.0)) + floor(TIME * 25.0))) * vec3(0.75, 0.82, 0.9); }
	float grain = h(floor(u * vec2(240.0, 180.0)) + floor(TIME * 30.0));
	c = mix(c, vec3(grain), ch == 3 ? 0.0 : 0.07 + roll * 0.4);
	c *= 0.8 + 0.2 * sin(u.y * 420.0);
	c *= smoothstep(0.0, 0.04, u.x) * smoothstep(1.0, 0.96, u.x) * smoothstep(0.0, 0.05, u.y) * smoothstep(1.0, 0.95, u.y);
	ALBEDO = pow(c, vec3(1.7)) * 2.6 * bright;
}"

func _ready() -> void:
	_shader = Shader.new(); _shader.code = CODE

func on(f) -> bool: return sets.has(f)

func note(f) -> String:
	if not home.powered(f.b): return "No power"
	return String(T.CHANNELS[int(sets[f].ch)].name) if on(f) else ""

func acts(f) -> Array:
	if not home.powered(f.b): return [{"label": "Switch it on", "off": "No power", "act": func() -> void: pass}]
	if not on(f): return [{"label": "Switch it on", "sub": "The dead will hear it too", "act": func() -> void: turn_on(f)}]
	return [{"label": "Change the channel", "act": func() -> void:
			var s: Dictionary = sets[f]; s.ch = (int(s.ch) + 1) % T.CHANNELS.size(); s.line = 0; s.t = 1.2
			if game.modules.has("voices"): game.modules.voices.stop(f)
			Sfx.play("switch", {"pos": f.at(SCREEN)}); _picture(f)},
		{"label": "Switch it off", "act": func() -> void: Sfx.play("switch", {"pos": f.at(SCREEN)}); off(f)}]

func turn_on(f) -> void:
	var m := MeshInstance3D.new(); var q := QuadMesh.new(); q.size = SCREEN_SIZE; m.mesh = q
	var mat := ShaderMaterial.new(); mat.shader = _shader; m.material_override = mat; m.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(m); m.transform = Transform3D(f.basis.orthonormalized(), f.at(SCREEN))
	sets[f] = {"ch": int(f.st.get("ch", 0)), "line": 0, "t": 1.0, "mesh": m, "mat": mat, "light": {"pos": f.at(SCREEN + Vector3(0, 0.05, 0.5)), "col": Color(0.62, 0.74, 1.0), "energy": 0.8, "range": 4.5}, "noise": 0.0}
	Sfx.play("switch", {"pos": f.at(SCREEN)}); home.loop("tv%d" % f.i, "loop_tv", f.at(SCREEN), -12.0, 14.0); _picture(f)

func _picture(f) -> void:
	var s: Dictionary = sets[f]; s.mat.set_shader_parameter("ch", int(s.ch)); s.mat.set_shader_parameter("day", float(game.day())); f.st["ch"] = int(s.ch)
	s.light.col = [Color(0.55, 0.68, 1.0), Color(1.0, 0.8, 0.56), Color(0.85, 0.8, 0.6), Color(0.75, 0.82, 0.95)][int(s.ch)]

func off(f) -> void:
	if not sets.has(f): return
	if game.modules.has("voices"): game.modules.voices.stop(f)
	sets[f].mesh.queue_free(); sets.erase(f); home.stop_loop("tv%d" % f.i)

func power_changed() -> void:
	for f in sets.keys():
		if not home.powered(f.b): off(f)

func lines(ch: int) -> Array:
	var d: Array = T.CHANNELS[ch].days
	return d[clampi(game.day() - 1, 0, d.size() - 1)]

func update(dt: float) -> void:
	for f in sets:
		var s: Dictionary = sets[f]; s.t = float(s.t) - dt
		s.light.energy = 0.55 + 0.35 * absf(sin(game.time * 2.3) * sin(game.time * 5.1)) + (0.25 if int(s.ch) == 3 else 0.0) * randf()
		s.mat.set_shader_parameter("bright", home.grid_level())
		s.noise = float(s.noise) - dt
		if s.noise <= 0.0: s.noise = 6.0; game.make_noise(f.pos, 10.0)
		if s.t > 0.0: continue
		var ls := lines(int(s.ch)); var text: String = ls[int(s.line) % ls.size()]
		s.t = maxf(3.2 + text.length() * 0.048, game.modules.voices.air(f, text, f.at(SCREEN), 0.8) + 0.8 if game.modules.has("voices") else 0.0)
		var near: bool = game.player.pos.distance_squared_to(f.pos) < 42.0 and not WorldData.blocked(game.player.eye(), f.at(SCREEN + Vector3(0, 0, 0.3)))
		if near and not game.hud.is_open(): home.caption(text, s.t - 0.5, f.pos)
		if near:
			game.player.stats.feel("Something on the television", -0.8); game.player.stats.bored = maxf(0.0, game.player.stats.bored - 5.0)
			if T.CHANNELS[int(s.ch)].get("skill", false) and int(s.line) == ls.size() - 1: _lesson()
		s.line = int(s.line) + 1
		if int(s.line) % ls.size() == 0: s.t += 5.0

func _lesson() -> void:
	var d: int = game.day()
	if learned.has(d) or d - 1 >= T.LESSONS.size(): return
	learned[d] = true
	var l: Array = T.LESSONS[d - 1]
	game.player.gain_xp(String(l[0]), float(l[1]), game.game_min); game.hud.notify("You pick up a thing or two about %s." % String(l[0]).replace("firstaid", "first aid"), "xp")

func lights() -> Array:
	var out: Array = []
	for f in sets: out.append(sets[f].light)
	return out
