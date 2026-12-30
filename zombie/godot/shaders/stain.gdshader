// What is left on floors and walls, one quad each, all in one draw. INSTANCE_CUSTOM: cell of the atlas (+16 mirrored, +32 out on
// open ground, where soak.gdshader does the staining and only the wet shine is left to do here),
// how wet it still is, how much of it is left, and what it is (0 blood, 1 soot, 2 ash, 3 a print in snow, 4 rot).
shader_type spatial;
render_mode blend_mix, depth_draw_never, cull_back;

uniform sampler2D atlas : filter_linear_mipmap_anisotropic, repeat_disable;
varying flat vec4 what;
varying vec2 wp;

void vertex() {
	what = INSTANCE_CUSTOM; wp = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xz;
	// a little toward the eye, so that it lies on the floor and not in it
	vec4 v = MODELVIEW_MATRIX * vec4(VERTEX, 1.0);
	POSITION = PROJECTION_MATRIX * vec4(v.xyz * 0.9965, 1.0);
}

float th(vec2 uv) { return texture(atlas, uv).r; }
vec2 h2(vec2 p) { vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973)); q += dot(q, q.yzx + 33.33); return fract((q.xx + q.yz) * q.zy); }
float hh(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float vn(vec2 p) { vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(hh(i), hh(i + vec2(1.0, 0.0)), f.x), mix(hh(i + vec2(0.0, 1.0)), hh(i + vec2(1.0, 1.0)), f.x), f.y); }
// the stones and clods of the ground: 1 on top of one, 0 between them
float clods(vec2 p) {
	vec2 i = floor(p), f = fract(p); float d = 8.0, r = 0.0;
	for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
		vec2 g = vec2(float(x), float(y)); vec2 o = h2(i + g); vec2 v = g + o - f; float e = dot(v, v);
		if (e < d) { d = e; r = fract(o.x * 7.3 + o.y * 3.1); }
	}
	return r * (1.0 - smoothstep(0.05, 0.42, d));
}

void fragment() {
	int cell = int(what.x + 0.5); vec2 uv = UV;
	float mir = 1.0; float open = 0.0;
	if (cell >= 32) { cell -= 32; open = 1.0; }
	if (cell >= 16) { cell -= 16; uv.x = 1.0 - uv.x; mir = -1.0; }
	if (open > 0.5 && cell < 4) { uv = (uv - 0.5) * 1.10 + 0.5; }
	vec2 o = vec2(float(cell % 4), float(cell / 4));
	vec2 q = (o + clamp(uv, 0.004, 0.996)) * 0.25;
	vec4 t = texture(atlas, q); float thick = t.r; float left = what.z;
	// it goes from the thin places first
	float a = t.a * smoothstep(1.0 - left, 1.45 - left, 0.45 + thick * 0.55);
	// a smear is laid down in lengths that run into each other: no ends to be seen
	if (cell == 9) a *= smoothstep(0.02, 0.34, uv.y) * smoothstep(0.98, 0.66, uv.y);
	float wet = what.y; vec3 c; float rough; float bump = 0.0;
	if (what.w < 0.5) {
		// deep blood is nearly black; only where it is thin does the red of it show
		float deep = smoothstep(0.02, 0.42, thick);
		vec3 fresh = mix(vec3(0.115, 0.005, 0.004), vec3(0.020, 0.0009, 0.0009), deep);
		vec3 dry = mix(vec3(0.060, 0.022, 0.015), vec3(0.020, 0.0075, 0.006), deep);
		c = mix(dry, fresh, wet); rough = mix(0.86 - 0.2 * thick, 0.13, wet * smoothstep(0.1, 0.5, thick)); bump = 0.45 + 0.5 * wet;
		a *= mix(0.80, 0.96, max(wet, thick));
		if (open > 0.5) {
			// what has not soaked in yet stands between the stones and shines
			float st = max(clods(wp * 17.0), 0.8 * clods(wp * 41.0 + 9.0));
			a *= 0.55 * smoothstep(0.35, 1.0, wet) * smoothstep(0.25, 0.6, thick) * (1.0 - smoothstep(0.12, 0.5, st));
			c = vec3(0.012, 0.0006, 0.0006); rough = 0.22; bump *= 0.7;
		}
	} else if (what.w < 1.5) { c = vec3(0.012, 0.011, 0.010); rough = 1.0; a *= 0.9; }
	else if (what.w < 2.5) {
		// ash: grey powder in drifts over the black, fine-grained, with the few slivers that do not burn
		float g1 = vn(wp * 9.0) * 0.5 + vn(wp * 27.0) * 0.3 + vn(wp * 110.0) * 0.2, g2 = vn(wp * 260.0); float d = clamp(thick * 0.9 + (g1 - 0.5) * 1.3, 0.0, 1.0);
		c = mix(vec3(0.026, 0.025, 0.024), vec3(0.150, 0.143, 0.133), d * (0.7 + 0.3 * g2)); c = mix(c, vec3(0.25, 0.225, 0.185), smoothstep(0.86, 0.96, thick));
		rough = 1.0; bump = 0.6; a *= mix(0.30, 0.92, max(d, smoothstep(0.86, 0.96, thick)));
	}
	else if (what.w < 3.5) { c = vec3(0.30, 0.36, 0.45); rough = 0.9; bump = -1.2; a *= 0.62; }
	else { c = mix(vec3(0.085, 0.075, 0.035), vec3(0.03, 0.03, 0.016), thick); rough = mix(0.8, 0.25, wet); bump = 0.8; a *= 0.75; }
	float e = 0.25 / 256.0 * 1.5;
	vec2 g = vec2(th(q + vec2(e, 0.0)) - th(q - vec2(e, 0.0)), th(q + vec2(0.0, e)) - th(q - vec2(0.0, e)));
	g.x *= mir;
	NORMAL = normalize(NORMAL - (TANGENT * g.x + BINORMAL * g.y) * bump);
	ALBEDO = c; ROUGHNESS = rough; SPECULAR = 0.22; ALPHA = a;
}
