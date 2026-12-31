// What is left on a weapon by whoever it hit: thick where it struck, spattered below that, run down towards the hand in
// streaks. Laid over whatever the weapon is made of (material_overlay), so it needs nothing of the weapon's own.
shader_type spatial;
render_mode blend_mix, depth_draw_never, cull_back, specular_schlick_ggx;

uniform mat4 to_root = mat4(1.0);         // from this mesh to the weapon as it is held
uniform vec3 axis = vec3(0.0, 1.0, 0.0);  // the way the shaft runs
uniform vec2 span = vec2(0.2, 0.7);       // the part of it that hits
uniform float amount = 0.0;
varying vec3 at;

void vertex() { at = (to_root * vec4(VERTEX, 1.0)).xyz; }

float hash(vec3 p) { p = fract(p * vec3(0.1031, 0.1030, 0.0973)); p += dot(p, p.yxz + 33.33); return fract((p.x + p.y) * p.z); }
float vn(vec3 p) {
	vec3 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
	return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
		mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

void fragment() {
	float l = dot(at, axis); float u = (l - span.x) / max(0.02, span.y - span.x); vec3 across = at - axis * l;
	float blot = vn(at * 34.0 + 3.0) * 0.55 + vn(at * 83.0) * 0.30 + vn(at * 190.0) * 0.15;
	float run = vn(across * 120.0 + axis * l * 9.0 + 7.0);                     // drawn out along the shaft
	float spot = smoothstep(0.80, 0.84, vn(at * 150.0 + 11.0));
	float top = smoothstep(0.05, 0.75, u); float below = smoothstep(-0.7, 0.35, u) * (1.0 - top);
	float wet = blot + top * 0.42 + (run - 0.5) * 0.35 * below - 0.30 * (1.0 - smoothstep(-0.7, 0.2, u));
	float edge = mix(1.04, 0.70, pow(amount, 0.7));
	float a = smoothstep(edge, edge + 0.05, wet); float deep = smoothstep(edge + 0.04, edge + 0.30, wet);
	a = max(a, spot * smoothstep(0.05, 0.4, amount) * smoothstep(-0.8, 0.2, u) * 0.9);
	// the same blood as on the road: red only where it is thin, nearly black where it is not. It is tacky by the time you
	// look at it, so the sky does not shine in it (that turned it purple)
	ALBEDO = mix(vec3(0.066, 0.0042, 0.0034), vec3(0.017, 0.0009, 0.0009), deep);
	ROUGHNESS = mix(0.62, 0.36, deep); SPECULAR = mix(0.18, 0.30, deep); ALPHA = a * mix(0.80, 0.97, deep);
}
