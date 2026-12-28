// The loose outer coat of an animal close by: a few copies of its skin, each a little further out and combed back,
// with only the hair tips left standing. This is what breaks up the outline of a wolf's ruff or a deer's tail.
shader_type spatial;
render_mode cull_disabled, depth_draw_opaque, shadows_disabled;
#include "res://shaders/animal_skin.gdshaderinc"

uniform float gain = 1.85;
uniform float day = 1.0;
uniform float fill = 0.20;          // a little light that never leaves the shaded side
varying float v_t;
varying float v_len;

void vertex() {
	v_rest = VERTEX; v_paint = CUSTOM2; v_coat = UV; v_inst = COLOR;
	v_t = UV2.y;
	vec3 p = VERTEX; vec3 n = NORMAL;
	// combed back and down, more towards the tip
	vec3 flow = vec3(0.0, -0.45, -0.9); flow -= n * dot(flow, n);
	// (the longer coats only: and it thins out with distance)
	float far = length((MODELVIEW_MATRIX * vec4(VERTEX, 1.0)).xyz);
	float len = UV.x * (1.0 - smoothstep(7.0, 12.5, far)); v_len = len;
	p += (n * v_t * (1.0 - 0.25 * v_t) + flow * v_t * v_t * 0.85) * len;
	pose(p, n, INSTANCE_CUSTOM, COLOR, CUSTOM0, CUSTOM1, UV2.x);
	VERTEX = p; NORMAL = n;
}

void fragment() {
	vec3 r = v_rest;
	vec3 flow = vec3(0.0, -0.45, -0.9);
	float strand = noise3(r * 330.0) * 0.62 + noise3(r * 130.0 + 5.0) * 0.38;
	float keep = strand - (0.30 + v_t * 0.42);
	ALPHA = keep > 0.0 && v_len > 0.004 ? 1.0 : 0.0;
	ALPHA_SCISSOR_THRESHOLD = 0.5;
	vec3 c = coat_colour(v_paint, v_inst);
	c *= 0.86 + 0.34 * v_t + (strand - 0.5) * 0.42;
	float b = v_inst.a;
	if (b > 0.01) {
		float s = noise3(r * 9.0 + 3.0) * 0.65 + noise3(r * 27.0) * 0.35;
		c = mix(c, vec3(0.085, 0.004, 0.003), smoothstep(1.02 - b * 0.62, 1.10 - b * 0.62, s + 0.12) * 0.9);
	}
	ALBEDO = c * gain;
	EMISSION = c * fill * day;
	ROUGHNESS = 0.95; SPECULAR = 0.1;
	if (!FRONT_FACING) { NORMAL = -NORMAL; }
}
