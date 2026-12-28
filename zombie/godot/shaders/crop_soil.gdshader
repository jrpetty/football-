// The dug earth of a farm plot: crumbly, in rows, dark and slightly shiny once it is wet.
shader_type spatial;
uniform float wet = 0.5;
uniform float rich = 0.0;             // fertilised: darker, with bits in it
varying vec3 w;

float hash(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float noise(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y); }
float lumps(vec2 p) { return noise(p * 9.0) * 0.45 + noise(p * 24.0) * 0.33 + noise(p * 61.0) * 0.22; }

void vertex() { w = VERTEX; }
void fragment() {
	float n = lumps(w.xz);
	float e = 0.006;
	vec2 g = vec2(lumps(w.xz + vec2(e, 0.0)) - n, lumps(w.xz + vec2(0.0, e)) - n) / e * 0.016;
	NORMAL = normalize(NORMAL - (VIEW_MATRIX * vec4(g.x, 0.0, g.y, 0.0)).xyz);
	vec3 dry_c = mix(vec3(0.115, 0.074, 0.046), vec3(0.205, 0.143, 0.092), n);
	vec3 wet_c = mix(vec3(0.046, 0.029, 0.018), vec3(0.105, 0.068, 0.043), n);
	float k = smoothstep(0.05, 0.75, wet + (n - 0.5) * 0.35);
	vec3 c = mix(dry_c, wet_c, k);
	c = mix(c, c * vec3(0.62, 0.60, 0.55), rich * smoothstep(0.35, 0.75, noise(w.xz * 13.0 + 7.0)));
	c = mix(c, vec3(0.34, 0.27, 0.16), rich * step(0.955, hash(floor(w.xz * 85.0))) * 0.7);
	ALBEDO = c;
	ROUGHNESS = mix(0.97, 0.74, k * n); SPECULAR = mix(0.12, 0.28, k * n);
	AO = 0.6 + 0.4 * n;
}
