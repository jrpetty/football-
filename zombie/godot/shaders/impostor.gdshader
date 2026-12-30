// A far tree: one of sixteen pictures of it, taken all round and from two heights, on a card that turns to you.
// They were taken of the near model with its own shader, so colour, light and height carry straight on.
shader_type spatial;
render_mode cull_disabled, world_vertex_coords;
#include "res://shaders/nature_common.gdshaderinc"

uniform sampler2DArray pic_a : source_color, filter_linear_mipmap, repeat_disable;
uniform sampler2DArray pic_n : hint_default_white, filter_linear_mipmap, repeat_disable;       // normal x y, openness, leaf
uniform vec2 span[16];                     // width, height of each kind's frame in metres
uniform vec4 thru[16];                     // light through the leaves per kind, w: turns in autumn
uniform vec2 lod_in = vec2(-2.0, -1.0);
uniform vec2 lod_out = vec2(100000.0, 100001.0);
uniform float autumn = 0.0;
uniform float bare = 0.0;
uniform float yaws = 16.0;
uniform vec2 pitches = vec2(0.0, 0.5236);

varying flat vec4 v_id;
varying flat vec3 v_f;       // picture number (whole and next), layer
varying flat float v_row;
varying vec2 v_uv;
varying vec3 v_r;
varying vec3 v_u;
varying vec3 v_z;

void vertex() {
	vec3 org = MODEL_MATRIX[3].xyz; float s = length(MODEL_MATRIX[1].xyz); int k = int(INSTANCE_CUSTOM.x + 0.5);
	vec3 cam = MAIN_CAM_INV_VIEW_MATRIX[3].xyz; float d = distance(cam, org);
	v_id = vec4(hash22(org.xz * 3.7), smoothstep(lod_in.x, lod_in.y, d), smoothstep(lod_out.x, lod_out.y, d));
	if (v_id.z <= 0.0 || v_id.w >= 1.0 || s < 0.01) {
		VERTEX = vec3(0.0, -9999.0, 0.0);
	} else {
		vec2 sp = span[k] * s; vec3 mid = org + vec3(0.0, sp.y * 0.5 - 0.35 * s, 0.0);
		vec3 to = cam - mid; vec2 h = normalize(to.xz + vec2(1e-5, 0.0));
		float el = atan(to.y, length(to.xz)); v_row = el > pitches.y * 0.5 + (v_id.x - 0.5) * 0.12 ? 1.0 : 0.0; float p = v_row > 0.5 ? pitches.y : pitches.x;
		// where the camera is in the tree's own frame picks the picture
		vec3 bx = MODEL_MATRIX[0].xyz / s; vec3 bz = MODEL_MATRIX[2].xyz / s;
		float a = atan(dot(vec3(h.x, 0.0, h.y), bx), dot(vec3(h.x, 0.0, h.y), bz)) / 6.2831853 * yaws;
		a = mod(a + yaws, yaws); v_f = vec3(floor(a), fract(a), float(k));
		v_r = vec3(h.y, 0.0, -h.x); v_u = vec3(-h.x * sin(p), cos(p), -h.y * sin(p)); v_z = cross(v_r, v_u);
		vec2 q = UV - 0.5;
		VERTEX = mid + v_r * q.x * sp.x - v_u * q.y * sp.y;
		float ht = max(0.0, 0.5 - q.y) * sp.y; vec3 w = wind_at(org.xz); ht = ht / 20.0; ht *= ht;
		VERTEX.xz += w.xy * ht * 1.1;
		v_uv = UV;
		NORMAL = v_z;
	}
}

void fragment() {
	float dn = ign(FRAGCOORD.xy);
	if (dn >= v_id.z || dn < v_id.w) { discard; }
	float f = v_f.x + (hash12(floor(FRAGCOORD.xy) + 0.5) < v_f.y ? 1.0 : 0.0); f = f >= yaws ? 0.0 : f;
	vec2 uv = vec2((f + v_uv.x) / yaws, (v_row + v_uv.y) * 0.5);
	vec2 gx = dFdx(v_uv) * vec2(1.0 / yaws, 0.5); vec2 gy = dFdy(v_uv) * vec2(1.0 / yaws, 0.5);
	vec4 t = textureGrad(pic_a, vec3(uv, v_f.z), gx, gy); vec4 m = textureGrad(pic_n, vec3(uv, v_f.z), gx, gy);
	ALPHA = t.a * 1.15; ALPHA_SCISSOR_THRESHOLD = 0.5;
	vec2 q = m.xy * 2.0 - 1.0; vec3 n = v_r * q.x + v_u * q.y + v_z * sqrt(max(0.02, 1.0 - dot(q, q)));
	float leaf = m.a; vec3 c = t.rgb * mix(vec3(0.88 + 0.24 * v_id.y), vary(v_id.xy), leaf);
	vec4 th = thru[int(v_f.z + 0.5)];
	float gone = th.w * clamp(autumn * 1.6 - v_id.y * 0.5 - 0.12, 0.0, 1.0) * leaf;
	c = mix(c, dot(c, vec3(0.35, 0.55, 0.1)) * mix(vec3(2.6, 1.5, 0.22), vec3(2.4, 0.75, 0.16), v_id.x), gone);
	// leaves come down; a haze of twigs is left of the crown
	float drop = th.w * bare * step(0.5, leaf); if (hash12(floor(uv * vec2(1400.0, 340.0)) + v_id.x) < drop * 0.74) { discard; }
	c = mix(c, vec3(0.105, 0.092, 0.078) * (0.7 + 0.6 * v_id.y), drop); leaf *= 1.0 - drop;
	c *= mix(1.0, 0.72, wet);
	float sn = snow_on(normalize(n).y * 0.8 + 0.2, hash12(floor(uv * 900.0)) * 0.6 + 0.4 * m.b);
	c = mix(c, vec3(0.80, 0.84, 0.90), sn); leaf *= 1.0 - sn;
	ALBEDO = c;
	NORMAL = normalize((VIEW_MATRIX * vec4(n, 0.0)).xyz);
	AO = m.b; AO_LIGHT_AFFECT = 0.55;
	ROUGHNESS = mix(0.8, 0.5, wet); SPECULAR = 0.3;
	BACKLIGHT = th.rgb * leaf * m.b * c * 6.0;
#if CURRENT_RENDERER == RENDERER_COMPATIBILITY
	BACKLIGHT *= 0.08; ALBEDO *= 0.62;          // no shadow reaches out here in this renderer: the crowns have to be dark of themselves
#endif
}
