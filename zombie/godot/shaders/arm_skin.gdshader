shader_type spatial;
render_mode cull_back;
// The player's own hands: a photographed skin that gets bloody, dirty, wet and cold, or a pair of gloves over it.
// UV2: angle round the arm (turns), height along it (metres: wrist 0, fingertips -0.19, elbow 0.26).
uniform sampler2D albedo_tex : source_color, filter_linear_mipmap_anisotropic;
uniform sampler2D normal_tex : hint_normal, filter_linear_mipmap_anisotropic;
uniform sampler2D orm_tex : filter_linear_mipmap;
uniform sampler2D glove_a : filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D glove_n : hint_normal, filter_linear_mipmap_anisotropic, repeat_enable;
uniform vec3 tint = vec3(1.0);
uniform float glove = 0.0;
uniform vec3 glove_tint = vec3(0.2, 0.13, 0.08);
uniform float blood = 0.0;
uniform float grime = 0.0;
uniform float wet = 0.0;
uniform float cold = 0.0;
// what has happened to it: 0..1 a dressing round the hand / the forearm, how far it has soaked through, how dirty it is;
// an open wound there (1 scratches, 2 a gash, 3 a bite, 4 a burn), and whether it is stitched
uniform sampler2D gauze_n : hint_normal, filter_linear_mipmap_anisotropic, repeat_enable;
uniform vec2 wrap = vec2(0.0);
uniform vec2 soak = vec2(0.0);
uniform vec2 soil = vec2(0.0);
uniform vec2 hurt = vec2(0.0);
uniform vec2 sewn = vec2(0.0);
uniform vec2 back = vec2(0.40, 0.33);     // the angle that faces the owner: on the hand, on the forearm
varying float ht;
varying float thumb;                      // COLOR.r: how much of this spot moves with the thumb

float h2(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float vn(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y); }
float fbm(vec2 p) { return vn(p) * 0.5 + vn(p * 2.1 + 7.3) * 0.28 + vn(p * 4.3 + 1.7) * 0.15 + vn(p * 9.1) * 0.07; }

float band(float h, float a) { return smoothstep(a, a + 0.002, h); }
float wrapped(vec2 v) {
	float e = 0.0035 * sin(v.x * 6.2832 + 1.0) + 0.0015 * sin(v.x * 25.0);
	return max(wrap.x * band(v.y + e, -0.082) * band(-v.y + e, 0.012), wrap.y * band(v.y - e, 0.030) * band(-v.y + e, -0.150));
}
float seg(vec2 p, vec2 a, vec2 b) { vec2 q = p - a, d = b - a; float t = clamp(dot(q, d) / dot(d, d), 0.0, 1.0); return length(q - d * t) + 0.0016 * t * t; }

void vertex() {
	ht = UV2.y;
	thumb = COLOR.r;
	VERTEX += NORMAL * 0.0021 * wrapped(UV2) * smoothstep(0.6, 0.4, thumb);
	VERTEX += NORMAL * 0.0013 * glove * smoothstep(0.052, 0.046, UV2.y);
}

void fragment() {
	vec3 orm = texture(orm_tex, UV).rgb;
	vec3 a = texture(albedo_tex, UV).rgb * tint;
	vec3 n = texture(normal_tex, UV).rgb;
	float r = clamp(orm.g * 0.7 + 0.24, 0.42, 0.85);
	a = mix(vec3(dot(a, vec3(0.3, 0.6, 0.1))), a, 0.86);      // the scan is a shade too ruddy for daylight
	float nd = 1.7;
	vec2 q = UV * 11.0;
	// cold blood leaves the skin; the knuckles and fingertips go red first
	a = mix(a, a * vec3(0.86, 0.9, 1.02) + vec3(0.03, 0.0, 0.01) * smoothstep(-0.12, -0.17, ht), cold * 0.7);
	float g = 0.0;
	if (glove > 0.5 && ht < 0.05) {
		vec2 gu = UV * 3.2;
		a = texture(glove_a, gu).rgb * 2.0 * glove_tint; n = texture(glove_n, gu).rgb; r = 0.62;
		// a hem and a line of stitches
		a *= mix(1.0, 0.45, smoothstep(0.0016, 0.0006, abs(ht - 0.041)) * step(0.35, fract(UV2.x * 60.0)));
		a *= mix(0.55, 1.0, smoothstep(0.05, 0.047, ht)); nd = 1.4;
		g = 1.0;
	}
	// dirt: worked into the creases and thickest on the fingers
	float cr = 1.0 - dot(texture(albedo_tex, UV).rgb, vec3(0.6, 0.8, 0.4));
	float dn = fbm(q * 1.3 + 3.0);
	float dm = clamp(grime * (smoothstep(0.35, 0.75, dn) * 0.8 + cr * 0.5 + smoothstep(-0.10, -0.17, ht) * 0.45), 0.0, 0.85);
	a = mix(a, a * vec3(0.33, 0.27, 0.2) + vec3(0.012, 0.009, 0.006), dm); r = mix(r, 0.85, dm);
	// blood: a wet sheet over the fingers and palm that breaks up into spatter toward the wrist
	float bn = fbm(q * vec2(1.3, 1.1)) * 0.8 + 0.2 * vn(q * 6.0) + 0.10 * vn(q * 17.0);
	float over = blood * (1.10 - 0.30 * blood) - bn - smoothstep(-0.12, 0.05, ht) * 0.34 * (1.25 - blood);
	float bm = smoothstep(-0.02, 0.10, over) * step(0.01, blood);
	// fine drops flung past the edge of it
	bm = max(bm, smoothstep(0.80, 0.86, vn(q * 13.0 + 4.0)) * smoothstep(-0.28, -0.02, over) * step(0.01, blood) * 0.9);
	float clot = smoothstep(0.10, 0.34, over);
	a = mix(a, a * vec3(0.20, 0.022, 0.018), bm * 0.92);           // a film the skin shows through
	a = mix(a, vec3(0.022, 0.0016, 0.0013) * mix(0.7, 1.6, vn(q * 4.0 + 9.0)), clot * 0.85);
	r = mix(r, mix(0.46, 0.66, vn(q * 8.0)), bm);
	// open wounds, in metres on the skin round the place
	for (int i = 0; i < 2; i++) {
		float kind = i == 0 ? hurt.x : hurt.y;
		if (kind < 0.5 || g > 0.5 || (i == 0 ? wrap.x : wrap.y) > 0.5) continue;
		float ang = fract(UV2.x - (i == 0 ? back.x : back.y) + 0.5) - 0.5;
		vec2 p = vec2(ang * 0.205, ht - (i == 0 ? -0.048 : 0.078));
		p += (vec2(vn(p * 260.0), vn(p * 260.0 + 9.0)) - 0.5) * 0.0022;
		float d = 1.0, wide = 0.0009;
		if (kind < 1.5) { for (int k = 0; k < 3; k++) { float o = float(k) * 0.0085 - 0.008; d = min(d, seg(p, vec2(o - 0.005, 0.021 - abs(o) * 0.5), vec2(o + 0.006, -0.019 + o * 0.4))); } wide = 0.0007; }
		else if (kind < 2.5) { d = seg(p, vec2(-0.014, 0.016), vec2(0.013, -0.017)); wide = 0.0022; }
		else if (kind < 3.5) { for (int k = 0; k < 10; k++) { float t = float(k) * 0.6283 + 0.15; d = min(d, length((p - vec2(cos(t) * 0.0165, sin(t) * 0.021)) * vec2(1.0, 0.75))); } wide = 0.0024; }
		else { d = max(0.0, length(p * vec2(1.0, 0.7)) - 0.016 + 0.006 * vn(p * 120.0)); wide = 0.004; }
		float core = smoothstep(wide * 1.5, wide * 0.55, d), rim = smoothstep(wide * 4.0, wide * 1.2, d), sore = smoothstep(0.024, 0.002, d);
		a = mix(a, a * vec3(1.05, 0.60, 0.56), sore * 0.75);
		a = mix(a, a * vec3(0.92, 0.42, 0.38), rim * 0.8);
		a = mix(a, kind > 3.5 ? vec3(0.42, 0.13, 0.09) * (0.6 + 0.7 * vn(p * 700.0)) : vec3(0.085, 0.006, 0.005), core);
		r = mix(r, 0.22, core); n.xy = mix(n.xy, vec2(0.5) + (n.xy - vec2(0.5)) * 0.3 + vec2(0.18, 0.1) * (rim - core), rim);
		if ((i == 0 ? sewn.x : sewn.y) > 0.5 && kind > 1.5) {
			vec2 dir = normalize(vec2(0.027, -0.033)); float along = dot(p, dir), off = dot(p, vec2(-dir.y, dir.x));
			float th = smoothstep(0.0008, 0.0004, abs(fract(along / 0.0052) - 0.5) * 0.0052) * step(abs(off), 0.0042) * step(abs(along), 0.021);
			a = mix(a, vec3(0.012, 0.012, 0.018), th); r = mix(r, 0.6, th);
		}
	}
	// the dressing: gauze wound round and round, each turn half over the last
	float dressing = smoothstep(0.35, 0.65, wrapped(UV2) * smoothstep(0.62, 0.42, thumb)) * (1.0 - g * step(-0.05, -abs(ht)));
	if (dressing > 0.0) {
		float up = step(0.02, ht), sk = mix(soak.x, soak.y, up), so = mix(soil.x, soil.y, up);
		float tilt = mix(0.9, 1.0, up) * (abs(fract(UV2.x + 0.1) - 0.5) * 2.0);          // on the hand the turns cross over the back
		float turn = ht / 0.0125 + tilt * mix(1.7, 0.6, up) + 0.12 * sin(UV2.x * 18.85 + ht * 90.0), s1 = fract(turn), id = floor(turn);
		vec2 gu = vec2(UV2.x * 12.0 + id * 0.37, ht * 58.0);
		vec3 gn = texture(gauze_n, gu * 1.5).rgb; float thread = vn(gu * 60.0) * 0.5 + vn(gu * vec2(140.0, 30.0)) * 0.5;
		vec3 c = vec3(0.50, 0.46, 0.385) * (0.80 + 0.28 * h2(vec2(id, 3.0))) * mix(0.80, 1.12, thread) * mix(0.84, 1.10, gn.g);
		c *= mix(0.50, 1.0, smoothstep(0.0, 0.20, s1)) * mix(1.0, 0.80, smoothstep(0.55, 1.0, s1));
		c *= mix(0.8, 1.05, vn(UV2 * vec2(9.0, 40.0)));
		c = mix(c, c * vec3(0.42, 0.32, 0.21), clamp((0.12 + so) * smoothstep(0.25, 0.75, fbm(UV * 24.0)) * 1.3, 0.0, 0.9));
		float ang2 = fract(UV2.x - mix(back.x, back.y, up) + 0.5) - 0.5; vec2 w = vec2(ang2 * 0.205, ht - mix(-0.048, 0.078, up));
		float bl = smoothstep(0.0, 0.012, sk * 0.045 - length(w * vec2(1.0, 0.8)) + (fbm(UV2 * vec2(14.0, 90.0)) - 0.5) * 0.02);
		c = mix(c, c * vec3(0.36, 0.045, 0.03), bl * 0.96); c = mix(c, vec3(0.045, 0.006, 0.004), bl * smoothstep(-0.006, 0.014, sk * 0.030 - length(w) + (vn(UV2 * vec2(30.0, 190.0)) - 0.5) * 0.012) * 0.8);
		a = mix(a, c, dressing); r = mix(r, mix(0.93, 0.5, bl * sk), dressing); n = mix(n, gn, dressing); nd = mix(nd, 1.8, dressing); g = max(g, dressing);
	}
	r = mix(r, 0.13, (1.0 - dressing * 0.7) * wet * (0.55 + 0.45 * vn(q * 3.0))); a *= 1.0 - 0.18 * wet;
	ALBEDO = a; ROUGHNESS = r; SPECULAR = mix(0.42, 0.5, wet);
	NORMAL_MAP = n; NORMAL_MAP_DEPTH = nd * mix(1.0, 0.6, bm);
	AO = mix(orm.r, 1.0, 0.3); AO_LIGHT_AFFECT = 0.25;
	BACKLIGHT = vec3(0.10, 0.022, 0.012) * (1.0 - g) * (1.0 - bm);
}
