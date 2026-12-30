// Shared by everything that grows: wind, the dithered hand-over between levels of detail, snow, wet.
uniform float wind = 0.3;
uniform float wet = 0.0;
uniform float snow = 0.0;

float hash12(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
vec2 hash22(vec2 p) { vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973)); q += dot(q, q.yzx + 33.33); return fract((q.xx + q.yz) * q.zy); }
float ign(vec2 px) { return fract(52.9829189 * fract(dot(px, vec2(0.06711056, 0.00583715)))); }
float vnoise(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(hash12(i), hash12(i + vec2(1.0, 0.0)), f.x), mix(hash12(i + vec2(0.0, 1.0)), hash12(i + vec2(1.0, 1.0)), f.x), f.y); }

// the wind at a place: a steady push with gusts that travel across the valley. xy: metres of push at full bend, z: gust 0..1
vec3 wind_at(vec2 p) {
	vec2 dir = normalize(vec2(1.0, 0.45));
	float t = TIME;
	float along = dot(p, dir);
	float g = sin(along * 0.045 - t * 0.9) * 0.5 + sin(along * 0.11 - t * 1.7 + p.y * 0.05) * 0.3 + sin(dot(p, vec2(-0.07, 0.09)) + t * 0.6) * 0.2;
	g = clamp(g * 0.5 + 0.5, 0.0, 1.0);
	float k = wind * wind * 0.85 + wind * 0.15;
	return vec3(dir * k * (0.35 + 0.9 * g), g);
}

// how much snow lies on a surface whose normal points this much up
float snow_on(float up, float n) { return snow <= 0.0 ? 0.0 : smoothstep(0.62 - snow * 0.55, 0.92 - snow * 0.55, up + (n - 0.5) * 0.45) * smoothstep(0.0, 0.25, snow); }

// no two plants quite the same green: a multiplier from two random numbers
vec3 vary(vec2 id) { return mix(vec3(0.86, 0.98, 0.98), vec3(1.16, 1.03, 0.80), id.x) * (0.80 + 0.36 * id.y); }
