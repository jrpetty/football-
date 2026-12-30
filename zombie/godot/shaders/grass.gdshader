// Grass: clumps of scanned blades on cards. One clump mesh, one MultiMesh, one node for each map cell round the camera;
// where a clump stands, how tall, of which sort and colour, all come from the map in the vertex shader.
shader_type spatial;
render_mode cull_disabled, world_vertex_coords, alpha_to_coverage;
#include "res://shaders/nature_common.gdshaderinc"
#include "res://shaders/ground_common.gdshaderinc"

uniform sampler2D card_a : source_color, filter_linear_mipmap_anisotropic, repeat_disable;
uniform sampler2D card_n : filter_linear_mipmap, repeat_disable;
uniform vec4 rect[4];                       // the four sorts in the atlas: lawn, bunch, tall, short
uniform vec2 size[4];
uniform float gain[4];                      // brings each picture to the ground's own brightness
uniform float cell = 10.0;
uniform vec4 range = vec4(-2.0, -1.0, 26.0, 36.0);      // comes in between the first two distances, thins out between the last two
uniform float wide = 1.0;
uniform float flowers = 0.5;                // set by the game with the season
uniform vec3 player_pos = vec3(0.0);
uniform float bright = 1.0;
// what lies on it or was dug out of it: from xy to zw on the map, how far out, and 0 pressed flat .. 1 nothing grows
uniform int press_n = 0;
uniform vec4 press[24];
uniform vec2 press_k[24];

varying vec3 v_tint;
varying float v_t;
varying flat vec2 v_id;
varying float v_far;

void vertex() {
	vec4 R = INSTANCE_CUSTOM; vec3 org = MODEL_MATRIX[3].xyz; vec3 local = VERTEX - org;
	vec2 cl = floor(org.xz / cell); vec2 h = hash22(cl + 0.37);
	vec2 p = (cl + fract(R.xy + h)) * cell; float r3 = fract(R.z + h.x); float r4 = fract(R.w + h.y);
	vec3 cam = MAIN_CAM_INV_VIEW_MATRIX[3].xyz; float gy = h_at(p); float d = distance(cam, vec3(p.x, gy, p.y));
	vec2 suv = map_uv(p);
	vec4 m = textureLod(ground_mask, suv, 0.0); vec4 sp = textureLod(splat, suv, 0.0);
	float grow = m.r * (1.0 - smoothstep(0.35, 0.6, sp.g)) * (1.0 - smoothstep(0.02, 0.2, sp.r)) * (1.0 - smoothstep(0.1, 0.4, sp.a)) * (1.0 - shore_at(p, gy, 0.2));
	float down = 0.0;
	for (int i = 0; i < press_n; i++) {
		vec2 a = p - press[i].xy, b = press[i].zw - press[i].xy; float e = distance(a, b * clamp(dot(a, b) / max(dot(b, b), 1e-4), 0.0, 1.0));
		float f = 1.0 - smoothstep(press_k[i].x * 0.75, press_k[i].x * 1.25, e); down = max(down, f * 0.86); grow *= 1.0 - f * press_k[i].y;
	}
	float keep = smoothstep(range.x, range.y, d) * (1.0 - smoothstep(range.z, range.w, d));
	if (grow < 0.06 || r3 > (grow * 1.25 + 0.05) * (1.0 - 0.8 * smoothstep(0.2, 0.7, snow)) || r4 > keep) {
		VERTEX = vec3(org.x, -9999.0, org.z);
	} else {
		// long and dry where it is left alone, short at the edges of things
		float n = vnoise(p * 0.16 + 2.0); float lush = clamp(grow * 1.2 - 0.25 + (n - 0.5) * 0.9, 0.0, 1.0); float pickr = fract(r3 * 7.31 + r4 * 3.17);
		int k = pickr < 0.10 + (1.0 - lush) * 0.36 ? 3 : (pickr > 0.97 - lush * 0.28 ? 2 : (pickr > 0.66 ? 1 : 0));
		float s = (0.62 + 0.62 * fract(r4 * 5.7 + r3)) * mix(0.50, 1.12, lush) * (1.0 - 0.75 * smoothstep(0.25, 0.7, snow));
		s *= smoothstep(0.0, 0.25, 1.05 - r4 / max(keep, 0.01));
		float a = fract(r3 * 17.0) * 6.2832; float ca = cos(a); float sa = sin(a);
		vec2 sz = size[k] * s; sz.y *= 1.0 - down; if (k == 3) { sz *= vec2(0.80, 1.45); } float t = 1.0 - UV.y;
		vec3 v = vec3(local.x * sz.x * wide, 0.0, local.z * sz.x * wide); v = vec3(v.x * ca - v.z * sa, 0.0, v.x * sa + v.z * ca);
		vec2 foot = p + v.xz - vec2(UV2.x * ca - UV2.y * sa, UV2.x * sa + UV2.y * ca) * sz.x * wide * t;     // where this blade is rooted
		float base = h_at(foot);
		vec3 w = wind_at(p); float bend = t * t * sz.y;
		vec2 sway = w.xy * (1.0 + 0.45 * sin(TIME * 2.6 + r3 * 6.28 + dot(p, vec2(0.6, 0.4)))) * 0.95 + vec2(sin(TIME * 1.7 + r4 * 6.28), cos(TIME * 1.4 + r3 * 6.28)) * 0.05 + vec2(sin(TIME * 6.3 + p.x * 3.0), cos(TIME * 5.7 + p.y * 3.0)) * 0.035 * (0.2 + wind) * (0.3 + w.z);
		vec2 away = foot - player_pos.xz; float ad = length(away); float tread = smoothstep(0.85, 0.15, ad) * step(abs(player_pos.y - base), 1.6);
		sway += away / max(ad, 0.05) * tread * 1.2;
		vec3 look = vec3(p.x, base, p.y) - cam; look /= max(length(look), 0.05);          // seen from above, blades lie outward and cover the ground instead of showing their edges
		sway += look.xz / max(length(look.xz), 0.08) * smoothstep(0.42, 0.92, -look.y) * 0.80;
		float l = length(sway);
		VERTEX = vec3(p.x + v.x + sway.x * bend, base + t * sz.y * (1.0 - 0.30 * min(l * l, 1.6)) - 0.015, p.y + v.z + sway.y * bend);
		NORMAL = normalize(vec3(0.0, 1.0, 0.0) + vec3(sway.x, 0.0, sway.y) * 0.35 * t + vec3(UV2.x * ca - UV2.y * sa, 0.0, UV2.x * sa + UV2.y * ca) * 0.55);
		vec4 q = rect[k]; UV = mix(q.xy, q.zw, UV);
		v_t = t; v_id = vec2(r3, r4); v_far = smoothstep(10.0, 40.0, d);
		v_tint = meadow(p, m) * gain[k] * mix(0.84, 1.14, m.a) * (0.84 + 0.32 * fract(r4 * 9.1));
		if (k == 2) { v_tint *= vec3(1.12, 1.02, 0.86); }
	}
}

void fragment() {
	vec4 t = texture(card_a, UV); vec4 m = texture(card_n, UV);
	vec2 s = vec2(textureSize(card_a, 0)); vec2 dx = dFdx(UV) * s; vec2 dy = dFdy(UV) * s; float mip = max(0.0, 0.5 * log2(max(dot(dx, dx), dot(dy, dy)) + 1e-6));
	ALPHA = clamp(texture(card_a, UV, -0.7).a * (1.0 + min(mip, 5.0) * 0.24), 0.0, 1.0);
	ALPHA *= step(0.24 * vnoise(vec2(UV.x * 420.0, v_id.x * 90.0)) * (1.0 - v_far), v_t + 0.02);          // blades start at their own height, not along the card's edge
	ALPHA_SCISSOR_THRESHOLD = 0.45; ALPHA_ANTIALIASING_EDGE = 0.4; ALPHA_TEXTURE_COORDINATE = vec2(0.0);
	float ao = mix(0.30, 1.0, smoothstep(0.0, 0.55, v_t)) * mix(0.55, 1.0, m.b); ao = mix(ao, 0.92, v_far * 0.55);
	vec3 c = t.rgb * v_tint;
	c *= mix(1.0, 0.70, wet);
	float sn = snow_on(0.55 + v_t * 0.45, v_id.x); c = mix(c, vec3(0.80, 0.84, 0.90), sn);
	vec3 n = normalize(NORMAL); if (!FRONT_FACING) { n = -n; }           // the engine turns it for back faces; grass is lit from above either way
	vec2 q = (m.xy * 2.0 - 1.0) * 0.35;
	vec3 u = (VIEW_MATRIX * vec4(0.0, 1.0, 0.0, 0.0)).xyz;
	n = normalize(n + vec3(q, 0.0)); if (dot(n, u) < 0.15) { n = normalize(n + u * 0.6); }
	ALBEDO = c * bright; NORMAL = n; ROUGHNESS = mix(0.72, 0.42, wet); SPECULAR = 0.25;
	AO = ao; AO_LIGHT_AFFECT = 0.7;
	BACKLIGHT = c * vec3(0.75, 0.80, 0.35) * v_t * (1.0 - sn);
#if CURRENT_RENDERER == RENDERER_COMPATIBILITY
	BACKLIGHT *= 0.45;
#endif
}
