shader_type spatial;
// What rides the lines. INSTANCE_CUSTOM.xyz = metres a second since the last tick, `age` = seconds since then.
// The instance's colour is the stuff's own; the vertex colour under it is only shade.
#include "auto_worn.gdshaderinc"
uniform float age = 0.0;
varying flat int id;
varying flat float lump;
void vertex() {
	id = int(UV2.x + 0.5); lump = fract(float(INSTANCE_ID) * 0.377);
	mat3 m = mat3(MODEL_MATRIX);
	VERTEX += inverse(m) * (INSTANCE_CUSTOM.xyz * age);
}
void fragment() {
	int layer = id / 16;
	vec4 a = texture(worn_a, vec3(UV / SIZE[layer], float(layer))); vec3 n = texture(worn_n, vec3(UV / SIZE[layer], float(layer))).rgb;
	float l = dot(a.rgb, vec3(0.3, 0.5, 0.2));
	if (layer == 4) { ALBEDO = a.rgb * mix(vec3(1.0), COLOR.rgb * 2.2, 0.55); }
	else if (layer == 10) {
		// the mineral runs through plain grey rock in bands and blotches; stone and sand are the same all through
		float m = texture(worn_n, vec3(UV * 1.9 + lump, 1.0)).b * 0.6 + texture(worn_n, vec3(vec2(UV.x * 0.8 + UV.y, UV.y * 3.1) + lump, 0.0)).b * 0.4;
		vec3 host = mix(vec3(0.115, 0.108, 0.10), COLOR.rgb, 0.18);
		ALBEDO = mix(host, COLOR.rgb, smoothstep(0.40, 0.62, m) * 0.7) * (0.35 + l * 2.3);
	}
	else { ALBEDO = COLOR.rgb * (0.45 + l * 1.5); }
	// a little of the light the ore is named for: flecks of clean metal and crystal in the rock
	float fleck = layer == 10 ? smoothstep(0.62, 0.8, n.b) : 0.0;
	ALBEDO = mix(ALBEDO, ALBEDO * 2.3, fleck);
	ROUGHNESS = mix(a.a, 0.35, fleck); METALLIC = METAL[layer] * 0.85; NORMAL_MAP = vec3(n.rg, 1.0);
}
