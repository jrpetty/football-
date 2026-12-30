// What has soaked into open ground: blood, soot. It does not cover the ground, it stains it: whatever is there already, every
// stone and needle of it, is darkened and coloured. Same quads and the same INSTANCE_CUSTOM as stain.gdshader, which lays the
// wet shine over it.
shader_type spatial;
render_mode blend_mul, unshaded, fog_disabled, shadows_disabled, depth_draw_never, cull_back;

uniform sampler2D atlas : filter_linear_mipmap_anisotropic, repeat_disable;
varying flat vec4 what;
varying vec2 wp;
varying float far;

void vertex() {
	what = INSTANCE_CUSTOM; wp = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xz;
	vec4 v = MODELVIEW_MATRIX * vec4(VERTEX, 1.0); far = -v.z;
	POSITION = PROJECTION_MATRIX * vec4(v.xyz * 0.9965, 1.0);
}

float hash(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float vn(vec2 p) { vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y); }

void fragment() {
	int cell = int(what.x + 0.5) % 32; vec2 uv = UV;
	if (cell >= 16) { cell -= 16; uv.x = 1.0 - uv.x; }
	// the edge creeps along the grain of the ground
	vec2 warp = (vec2(vn(wp * 14.0), vn(wp * 14.0 + 31.0)) - 0.5) * 0.035 + (vec2(vn(wp * 55.0), vn(wp * 55.0 + 17.0)) - 0.5) * 0.014;
	if (cell < 4 || cell == 14) { uv = (uv - 0.5) * 1.10 + 0.5 + warp; }
	vec2 edge = smoothstep(vec2(0.0), vec2(0.03), uv) * smoothstep(vec2(1.0), vec2(0.97), uv);
	vec4 t = texture(atlas, (vec2(float(cell % 4), float(cell / 4)) + clamp(uv, 0.004, 0.996)) * 0.25); float thick = t.r; float left = what.z;
	float a = t.a * edge.x * edge.y * smoothstep(1.0 - left, 1.45 - left, 0.45 + thick * 0.55);
	if (cell == 9) a *= smoothstep(0.02, 0.34, uv.y) * smoothstep(0.98, 0.66, uv.y);
	float grain = vn(wp * 38.0) * 0.6 + vn(wp * 90.0) * 0.4; vec3 c;
	if (what.w < 0.5) {
		float deep = smoothstep(0.02, 0.42, thick) * mix(0.72, 1.0, grain); float wet = what.y;
		vec3 fresh = mix(vec3(0.50, 0.115, 0.095), vec3(0.150, 0.016, 0.015), deep);
		vec3 dry = mix(vec3(0.60, 0.36, 0.29), vec3(0.230, 0.110, 0.088), deep);
		c = mix(dry, fresh, smoothstep(0.0, 0.8, wet));
		a *= mix(0.72, 1.0, max(deep, wet));
	} else { c = mix(vec3(0.30, 0.285, 0.27), vec3(0.075, 0.072, 0.070), smoothstep(0.1, 0.7, thick) * mix(0.6, 1.0, grain)); }
	c = mix(vec3(1.0), c, clamp(a, 0.0, 1.0) * (1.0 - smoothstep(45.0, 80.0, far)));
	if (OUTPUT_IS_SRGB) { c = pow(c, vec3(1.0 / 2.2)); }
	ALBEDO = c;
}
