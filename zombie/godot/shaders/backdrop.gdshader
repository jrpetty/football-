// The mountains beyond the map: wooded slopes seen through a lot of air.
shader_type spatial;
render_mode cull_disabled, shadows_disabled;
#include "res://shaders/nature_common.gdshaderinc"
uniform float season_dry = 0.35;
varying vec3 wp;
varying vec3 wn;
void vertex() { wp = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz; wn = NORMAL; }
float canopy(vec2 p) { return vnoise(p * 0.16) * 0.5 + vnoise(p * 0.41 + 5.0) * 0.3 + vnoise(p * 0.93 + 9.0) * 0.2; }
void fragment() {
	vec2 p = wp.xz + wp.y * 0.55; float h = canopy(p); float e = 1.6; vec2 g = vec2(canopy(p + vec2(e, 0.0)) - h, canopy(p + vec2(0.0, e)) - h) / e;
	float up = normalize(wn).y; float rock = smoothstep(0.70, 0.52, up + (vnoise(wp.xz * 0.03) - 0.5) * 0.35); float open_ = smoothstep(0.62, 0.72, vnoise(wp.xz * 0.012 + 3.0)) * (1.0 - rock);
	vec3 c = mix(vec3(0.020, 0.030, 0.016), vec3(0.042, 0.052, 0.024), h); c = mix(c, vec3(0.10, 0.050, 0.014), smoothstep(0.66, 0.74, vnoise(wp.xz * 0.09)) * smoothstep(0.3, 0.7, season_dry) * 0.6);
	c = mix(c, vec3(0.085, 0.080, 0.045), open_ * 0.7); c = mix(c, vec3(0.085, 0.085, 0.082) * (0.6 + 0.7 * vnoise(p * 0.22)), rock * 0.85);
	float sn = snow * smoothstep(0.35, 0.65, up * 0.6 + h * 0.4); c = mix(c, vec3(0.72, 0.76, 0.82), sn * 0.8);
	ALBEDO = c; ROUGHNESS = 0.95; SPECULAR = 0.1;
	NORMAL = normalize((VIEW_MATRIX * vec4(normalize(normalize(wn) - vec3(g.x, 0.0, g.y) * 4.0 * (1.0 - open_)), 0.0)).xyz);
}
