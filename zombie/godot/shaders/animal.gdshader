// The skin and short coat of every animal: posed from the baked skeleton, hair drawn as fine streaks lying the way
// the coat grows, a soft sheen along the outline, wet noses and eyes, and blood once it has been hurt.
shader_type spatial;
render_mode cull_back;
#include "res://shaders/animal_skin.gdshaderinc"

uniform float gain = 1.85;
uniform float day = 1.0;
uniform float fill = 0.20;          // a little light that never leaves the shaded side

void vertex() {
	v_rest = VERTEX; v_paint = CUSTOM2; v_coat = UV; v_inst = COLOR;
	vec3 p = VERTEX; vec3 n = NORMAL;
	pose(p, n, INSTANCE_CUSTOM, COLOR, CUSTOM0, CUSTOM1, UV2.x);
	VERTEX = p; NORMAL = n;
}

void fragment() {
	float dist = length(VERTEX);
	float fur = smoothstep(0.0, 0.012, v_coat.x);
	vec3 c = coat_colour(v_paint, v_inst);
	// hair lies back and a little down: the streaks are long that way and fine across it
	float leg = smoothstep(0.010, 0.004, v_coat.x);
	vec3 r = v_rest;
	vec3 q = mix(vec3(r.x * 150.0, (r.y + r.z * 0.35) * 150.0, (r.z - r.y * 0.35) * 26.0), vec3(r.x * 190.0, r.y * 45.0, r.z * 190.0), leg);
	float near = 1.0 - smoothstep(3.0, 11.0, dist);
	float h = noise3(q) * 0.6 + noise3(q * vec3(2.3, 2.3, 1.7)) * 0.4;
	float tuft = noise3(r * vec3(22.0, 22.0, 13.0));
	c *= 1.0 + fur * ((h - 0.5) * 0.75 * near + (tuft - 0.5) * 0.28);
	vec3 nn = NORMAL;
	nn += (vec3(noise3(q + 7.3), noise3(q + 19.1), noise3(q + 31.7)) - 0.5) * 0.55 * fur * near;
	NORMAL = normalize(nn);
	float rim = pow(1.0 - clamp(dot(normalize(NORMAL), VIEW), 0.0, 1.0), 3.0);
	c = mix(c, c * 1.5 + vec3(0.012), rim * fur * 0.6);
	// blood
	float b = v_inst.a;
	if (b > 0.01) {
		float s = noise3(r * 9.0 + 3.0) * 0.65 + noise3(r * 27.0) * 0.35;
		float w = smoothstep(1.02 - b * 0.62, 1.10 - b * 0.62, s + 0.12);
		c = mix(c, vec3(0.085, 0.004, 0.003), w * 0.92);
		ROUGHNESS = mix(0.9, 0.35, w);
	} else {
		ROUGHNESS = 0.92;
	}
	ROUGHNESS = mix(ROUGHNESS, 0.08, v_coat.y * v_coat.y);
	SPECULAR = mix(0.12, 0.7, v_coat.y);
	ALBEDO = c * gain;
	EMISSION = c * fill * day;
	if (!FRONT_FACING) { NORMAL = -NORMAL; }
}
