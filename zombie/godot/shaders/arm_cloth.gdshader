shader_type spatial;
render_mode cull_back;
// A sleeve. UV is metres of cloth (round, along); UV2.y the distance from the cuff; COLOR.r how proud of its folds a spot is.
uniform sampler2D cloth_a : filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D cloth_n : hint_normal, filter_linear_mipmap_anisotropic, repeat_enable;
uniform vec3 tint = vec3(0.3);
uniform float tile = 0.27;          // metres one picture covers
uniform float rough = 0.9;
uniform float bump = 1.0;
uniform float ribs = 0.0;           // a knitted cuff
uniform float fuzz = 0.0;
uniform float blood = 0.0;
uniform float grime = 0.0;
uniform float wet = 0.0;
varying float hem;

float h2(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float vn(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y); }
float fbm(vec2 p) { return vn(p) * 0.5 + vn(p * 2.1 + 7.3) * 0.28 + vn(p * 4.3 + 1.7) * 0.15 + vn(p * 9.1) * 0.07; }

void vertex() { hem = UV2.y; }

void fragment() {
	vec2 uv = UV / tile;
	vec3 a = texture(cloth_a, uv).rgb * 2.0 * tint;
	vec3 n = texture(cloth_n, uv).rgb;
	float r = rough;
	float cav = COLOR.r;
	a *= mix(0.42, 1.12, smoothstep(0.1, 0.85, cav));
	// worn pale along the ridges
	a = mix(a, a * 1.25 + 0.012, smoothstep(0.78, 1.0, cav) * 0.5);
	if (ribs > 0.5) {
		float in_ = smoothstep(0.056, 0.053, hem);
		float w = sin(UV.x * 6.2832 / 0.0047);
		n.x = mix(n.x, 0.5 - 0.32 * cos(UV.x * 6.2832 / 0.0047), in_);
		a *= mix(1.0, 0.66 + 0.4 * smoothstep(-0.8, 0.5, w), in_);
		a *= mix(1.0, 0.5, smoothstep(0.0022, 0.0008, abs(hem - 0.0545)));
	} else {
		// a turned hem: a ridge, and two rows of stitches
		a *= mix(1.0, 0.72, smoothstep(0.0018, 0.0006, abs(hem - 0.0205)));
		float st = smoothstep(0.0009, 0.0004, min(abs(hem - 0.0175), abs(hem - 0.0035))) * step(0.38, fract(UV.x / 0.0042));
		a = mix(a, a * 1.7 + 0.03, st * 0.8);
	}
	float d = fbm(UV * 38.0);
	float dm = clamp(grime * (smoothstep(0.35, 0.8, d) + smoothstep(0.09, 0.0, hem) * 0.6), 0.0, 0.8);
	a = mix(a, a * vec3(0.42, 0.35, 0.27), dm);
	float bm = smoothstep(0.0, 0.12, blood * 0.95 - fbm(UV * 34.0 + 5.0) - smoothstep(0.02, 0.28, hem) * 0.45) * step(0.01, blood);
	a = mix(a, a * vec3(0.30, 0.05, 0.04) + vec3(0.016, 0.001, 0.001), bm * 0.9); r = mix(r, 0.55, bm * 0.6);
	a *= 1.0 - 0.45 * wet; r = mix(r, r * 0.55, wet);
	ALBEDO = a; ROUGHNESS = r; SPECULAR = 0.35;
	NORMAL_MAP = n; NORMAL_MAP_DEPTH = bump;
	AO = mix(0.35, 1.0, smoothstep(0.05, 0.7, cav)); AO_LIGHT_AFFECT = 0.35;
	RIM = fuzz * (1.0 - wet); RIM_TINT = 0.8;
}
