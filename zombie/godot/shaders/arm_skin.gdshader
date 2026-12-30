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
varying float ht;

float h2(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float vn(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y); }
float fbm(vec2 p) { return vn(p) * 0.5 + vn(p * 2.1 + 7.3) * 0.28 + vn(p * 4.3 + 1.7) * 0.15 + vn(p * 9.1) * 0.07; }

void vertex() {
	ht = UV2.y;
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
	float over = blood * 1.02 - bn - smoothstep(-0.12, 0.05, ht) * 0.34 * (1.25 - blood);
	float bm = smoothstep(-0.02, 0.10, over) * step(0.01, blood);
	// fine drops flung past the edge of it
	bm = max(bm, smoothstep(0.80, 0.86, vn(q * 13.0 + 4.0)) * smoothstep(-0.28, -0.02, over) * step(0.01, blood) * 0.9);
	float clot = smoothstep(0.10, 0.34, over);
	a = mix(a, a * vec3(0.43, 0.055, 0.045), bm * 0.93);           // a film the skin shows through
	a = mix(a, vec3(0.040, 0.004, 0.003) * mix(0.7, 1.5, vn(q * 4.0 + 9.0)), clot * 0.8);
	r = mix(r, mix(0.34, 0.5, vn(q * 8.0)), bm);
	r = mix(r, 0.13, wet * (0.55 + 0.45 * vn(q * 3.0))); a *= 1.0 - 0.18 * wet;
	ALBEDO = a; ROUGHNESS = r; SPECULAR = mix(0.42, 0.5, wet);
	NORMAL_MAP = n; NORMAL_MAP_DEPTH = nd * mix(1.0, 0.6, bm);
	AO = mix(orm.r, 1.0, 0.3); AO_LIGHT_AFFECT = 0.25;
	BACKLIGHT = vec3(0.10, 0.022, 0.012) * (1.0 - g) * (1.0 - bm);
}
