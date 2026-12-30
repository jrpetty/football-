// The lake. What you see is three things: the bed through brown-green water that takes the light away as it deepens,
// the far shore and the sky mirrored in it, and the wind and the rain on its skin.
shader_type spatial;
render_mode blend_mix, depth_draw_opaque, cull_back, specular_schlick_ggx;
#include "res://shaders/nature_common.gdshaderinc"
#include "res://shaders/ground_common.gdshaderinc"

uniform sampler2D normal_tex : filter_linear_mipmap_anisotropic, repeat_enable;
#if CURRENT_RENDERER != RENDERER_COMPATIBILITY
uniform sampler2D depth_tex : hint_depth_texture, filter_nearest, repeat_disable;
uniform sampler2D screen_tex : hint_screen_texture, filter_linear_mipmap, repeat_disable;
#endif
uniform float radius = 76.0;
uniform float rain = 0.0;
uniform vec3 silt = vec3(0.020, 0.027, 0.020);              // what comes back out of deep water
uniform vec3 drink = vec3(0.62, 0.30, 0.46);                // how fast red, green and blue are lost, per metre

varying vec3 wpos;

void vertex() { wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz; }

#if CURRENT_RENDERER != RENDERER_COMPATIBILITY
float behind(vec2 uv, mat4 inv) {          // distance along the view of what the depth buffer holds
	vec4 v = inv * vec4(uv * 2.0 - 1.0, textureLod(depth_tex, uv, 0.0).r, 1.0);
	float z = -v.z / v.w; return (z < 0.0 || z > 4000.0) ? 4000.0 : z;          // the sky lies at no distance: call it far
}
#endif

vec2 slopes(vec2 p, float dist) {
	vec2 dir = normalize(vec2(1.0, 0.45)); float t = TIME * (0.45 + wind * 0.9);
	vec2 a = texture(normal_tex, p * 0.045 + dir * t * 0.020).xy; vec2 b = texture(normal_tex, vec2(p.y, -p.x) * 0.083 - dir.yx * t * 0.026).xy;
	vec2 c = texture(normal_tex, p * 0.27 + dir * t * 0.075).xy; vec2 d = texture(normal_tex, vec2(-p.y, p.x) * 0.71 + dir.yx * t * 0.11).xy;
	// gusts darken the lake in patches, calm lanes stay a mirror
	float g = wind_at(p).z; float calm = smoothstep(0.30, 0.75, vnoise(p * 0.028 + TIME * 0.01) * 0.6 + g * 0.4);
	float k = (0.18 + wind * 3.4) * mix(0.30, 1.0, calm);
	vec2 s = ((a + b - 1.0) * 0.75 + (c - 0.5) * 0.75 + (d - 0.5) * 0.55 * (1.0 - smoothstep(12.0, 45.0, dist))) * k;
	if (rain > 0.02 && dist < 34.0) {
		vec2 rip = vec2(0.0);
		for (int i = 0; i < 3; i++) {
			vec2 q = p * (2.2 + float(i) * 0.9) + float(i) * 5.3; vec2 id = floor(q); vec2 h = hash22(id + float(i) * 17.0); float ph = fract(TIME * (0.9 + 0.3 * h.y) + h.x * 7.0);
			vec2 o = fract(q) - 0.3 - 0.4 * h; float l = length(o); float e = l - ph * 0.42; rip += o / max(l, 0.01) * sin(e * 70.0) * smoothstep(0.07, 0.0, abs(e)) * (1.0 - ph) * step(h.y, 0.25 + rain * 0.75);
		}
		s += rip * 0.42 * (1.0 - smoothstep(14.0, 34.0, dist));
	}
	return s;
}

void fragment() {
	float dist = length(VERTEX); vec2 s = slopes(wpos.xz, dist);
	vec3 wn = normalize(vec3(-s.x, 1.0, -s.y)); vec3 n = normalize((VIEW_MATRIX * vec4(wn, 0.0)).xyz);
#if CURRENT_RENDERER == RENDERER_COMPATIBILITY
	float straight = 4000.0;
#else
	float straight = behind(SCREEN_UV, INV_PROJECTION_MATRIX) + VERTEX.z;                     // water along the line of sight
#endif
	float slant = max(0.08, abs((INV_VIEW_MATRIX * vec4(VIEW, 0.0)).y));
	float deep = straight * slant;                                                              // and straight down
	bool blind = straight > 3000.0;                                                             // (no depth to be had, as in the Compatibility renderer: ask the land instead)
	if (blind) { deep = max(0.0, wpos.y - h_at(wpos.xz)); straight = deep / slant; }
	float edge = smoothstep(0.0, 0.05, deep) * smoothstep(radius, radius - 4.0, length(wpos.xz - NODE_POSITION_WORLD.xz));

	float cosv = clamp(dot(n, VIEW), 0.0, 1.0); float F = 0.02 + 0.98 * pow(1.0 - cosv, 5.0);
	F *= mix(1.0, 0.72, smoothstep(0.05, 0.5, wind));                                           // a rough lake never quite mirrors at the horizon

	// foam: a thin line that breathes along the shore, and flecks in a storm
	float fl = texture(normal_tex, wpos.xz * 0.31 + TIME * 0.013).r * 0.6 + texture(normal_tex, wpos.zx * 0.83 - TIME * 0.02).g * 0.4;
	float lap = 0.010 + 0.007 * sin(TIME * 0.9 + vnoise(wpos.xz * 0.35) * 9.0) + wind * 0.022;
	float foam = smoothstep(lap + 0.018, lap, deep) * smoothstep(0.46, 0.64, fl) * 0.42;
	foam += smoothstep(0.62, 0.95, wind) * smoothstep(0.60, 0.72, fl) * smoothstep(0.55, 0.8, vnoise(wpos.xz * vec2(0.22, 0.6) + TIME * 0.3)) * 0.5;

	vec3 trans = exp(-drink * max(straight, 0.0) * 0.55 - drink * deep * 0.5);
#if CURRENT_RENDERER == RENDERER_COMPATIBILITY
	float veil = clamp(1.0 - dot(trans, vec3(0.3, 0.5, 0.2)), 0.0, 1.0);
	// no picture to mirror here: where the ray would meet the wooded slopes round the valley, it is dark; above them, the sky
	vec3 up = reflect(-(INV_VIEW_MATRIX * vec4(VIEW, 0.0)).xyz, normalize(mix(vec3(0.0, 1.0, 0.0), wn, 0.55))); float rim = 0.34 + 0.10 * vnoise(up.xz / max(length(up.xz), 0.01) * 5.0 + 3.0);
	float slope = smoothstep(rim + 0.05, rim - 0.05, up.y);
	ALBEDO = mix(silt * 1.6 + vec3(0.050, 0.066, 0.052) * F * slope, vec3(0.62, 0.65, 0.63), foam);
	ALPHA = clamp(max(veil, F) + foam, 0.0, 1.0) * edge;
	SPECULAR = 0.5 * (1.0 - 0.88 * slope);
#else
	// the bed, bent by the ripples; nothing that stands in front of the water may be drawn into it
	vec2 bend = SCREEN_UV + n.xy * vec2(1.0, -1.0) * 0.0; bend += (n.xy - normalize(NORMAL).xy) * vec2(0.11, -0.11) * clamp(straight, 0.0, 2.0) / max(1.0, dist * 0.25);
	float there = blind ? straight : behind(bend, INV_PROJECTION_MATRIX) + VERTEX.z; if (there <= 0.02) { bend = SCREEN_UV; there = straight; }
	trans = exp(-drink * max(there, 0.0) * (0.55 + 0.5 * slant));
	vec3 bed = textureLod(screen_tex, bend, 0.0).rgb;
	// the mirror: follow the reflected ray through the picture, and fall back on the sky
	vec3 rn = normalize(mix(normalize((VIEW_MATRIX * vec4(0.0, 1.0, 0.0, 0.0)).xyz), n, 0.55)); vec3 r = reflect(-VIEW, rn);
	vec3 seen = vec3(0.0); float hit = 0.0;
	if (F > 0.022) {
		bool over = false;
		float t = 0.6 + dist * 0.02; float last = 0.0; float jit = ign(FRAGCOORD.xy);
		t *= 0.7 + jit * 0.6;
		for (int i = 0; i < 26; i++) {
			vec3 p = VERTEX + r * t; if (p.z > -0.1) { break; }
			vec4 c = PROJECTION_MATRIX * vec4(p, 1.0); vec2 uv = c.xy / c.w * 0.5 + 0.5; if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) { break; }
			if (blind) { break; }
			float gap = -p.z - behind(uv, INV_PROJECTION_MATRIX);
			if (gap > 0.0) {
				if (gap < (t - last) * 1.6 + 1.5) {
					float a = last; float b = t;
					for (int k = 0; k < 5; k++) { float m = (a + b) * 0.5; vec3 q = VERTEX + r * m; vec4 cq = PROJECTION_MATRIX * vec4(q, 1.0); uv = cq.xy / cq.w * 0.5 + 0.5; if (-q.z - behind(uv, INV_PROJECTION_MATRIX) > 0.0) { b = m; } else { a = m; } }
					seen = textureLod(screen_tex, uv, clamp(wind * 3.0, 0.0, 3.0)).rgb; hit = 1.0; over = true;
				}
				break;
			}
			last = t; t *= 1.26; t += 0.15;
		}
		if (!over) {          // nothing met: what lies that way across the valley, the far slope or the sky
			vec3 p = VERTEX + r * 260.0; vec4 c = PROJECTION_MATRIX * vec4(p, 1.0); vec2 raw = c.xy / c.w * 0.5 + 0.5; vec2 uv = clamp(raw, vec2(0.03, 0.02), vec2(0.97, 0.98)); float off = length(raw - uv);
			if (p.z < -1.0 && off < 1.2) { hit = 1.0 - smoothstep(0.5, 1.2, off); bool near = !blind && behind(uv, INV_PROJECTION_MATRIX) < 50.0; seen = textureLod(screen_tex, uv, near ? 5.5 : clamp(1.0 + wind * 3.0 + off * 14.0, 0.0, 5.0)).rgb; }          // something close stands before it: its rough colour will do
		}
	}
	hit *= smoothstep(0.022, 0.07, F);
	ALBEDO = mix(silt * (1.0 - trans) * 1.3, vec3(0.62, 0.65, 0.63), foam);
	EMISSION = (bed * trans * (1.0 - F) + min(seen, vec3(4.0)) * F * hit) * (1.0 - foam);
	SPECULAR = 0.5 * (1.0 - hit * 0.95);
	ALPHA = edge;
#endif
	NORMAL = n; METALLIC = 0.0;
	ROUGHNESS = mix(mix(0.05, 0.22, smoothstep(10.0, 90.0, dist) * (0.4 + wind)), 0.7, clamp(foam, 0.0, 1.0));
}
