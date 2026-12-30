// Boulders, stones, stumps and fallen trunks: scanned surfaces with moss on what faces the sky, and in boulders the
// ore they carry. INSTANCE_CUSTOM.x: which ore (0 none), y: how rich.
shader_type spatial;
render_mode world_vertex_coords;
#include "res://shaders/nature_common.gdshaderinc"

uniform sampler2D tex_a : source_color, filter_linear_mipmap_anisotropic, repeat_enable;     // colour, openness
uniform sampler2D tex_n : filter_linear_mipmap_anisotropic, repeat_enable;                   // normal x y, roughness
uniform float mossy = 0.6;
uniform vec2 lod_in = vec2(-2.0, -1.0);
uniform vec2 lod_out = vec2(100000.0, 100001.0);
uniform float cut = 0.0;                        // 1: a stump or a log, whose tone is wood

varying vec3 v_p;            // on the rock itself, in metres
varying vec3 v_w;
varying flat vec4 v_id;
varying flat vec2 v_ore;
varying float v_open;

void vertex() {
	vec3 org = MODEL_MATRIX[3].xyz; float d = distance(MAIN_CAM_INV_VIEW_MATRIX[3].xyz, org);
	v_id = vec4(hash22(org.xz * 3.7), smoothstep(lod_in.x, lod_in.y, d), smoothstep(lod_out.x, lod_out.y, d));
	v_p = transpose(mat3(normalize(MODEL_MATRIX[0].xyz), normalize(MODEL_MATRIX[1].xyz), normalize(MODEL_MATRIX[2].xyz))) * (VERTEX - org) + v_id.x * 7.0;
	v_w = VERTEX; v_ore = INSTANCE_CUSTOM.xy; v_open = COLOR.r;
	if (v_id.z <= 0.0 || v_id.w >= 1.0) { VERTEX = vec3(0.0, -9999.0, 0.0); }
}

float vn3(vec3 p) { float a = vnoise(p.xy + p.z * 0.71); float b = vnoise(p.yz * 1.03 + p.x * 0.53 + 17.0); return (a + b) * 0.5; }

void ore(int k, float rich, vec3 p, inout vec3 c, inout float r, inout float m, float h, float relief) {
	float n = vn3(p * 2.1); float f = vn3(p * 6.7 + 3.0); float g = vn3(p * 21.0) * 0.6 + vn3(p * 57.0) * 0.4; float w = n + (f - 0.5) * 0.40 + (g - 0.5) * 0.16 + (relief - 0.5) * 0.30;
	float vein = smoothstep(0.060 * rich, 0.0, abs(w - 0.5)) * smoothstep(0.30, 0.55, vn3(p * 3.3 + 9.0) + (g - 0.5) * 0.5); float blot = smoothstep(0.62 - rich * 0.10, 0.44 - rich * 0.05, w + (g - 0.5) * 0.25);
	float lum = dot(c, vec3(0.3, 0.6, 0.1)) * 9.0;
	if (k == 1) {          // iron: rust, and dark bands with a dull shine
		c = mix(c, mix(vec3(0.115, 0.050, 0.024), vec3(0.17, 0.062, 0.018), g) * lum, 0.25 + 0.60 * blot); c = mix(c, vec3(0.060, 0.050, 0.048) * (0.6 + 0.8 * g), vein * 0.9); m = vein * 0.25; r = mix(r, 0.42, vein);
	} else if (k == 2) {   // copper: green crust, blue spots, brassy threads
		c = mix(c, vec3(0.048, 0.128, 0.094) * lum, blot * 0.80); c = mix(c, vec3(0.030, 0.066, 0.125), smoothstep(0.62, 0.70, f) * blot * 0.8); c = mix(c, vec3(0.55, 0.30, 0.10), vein * 0.8); m = vein * 0.85; r = mix(r, 0.35, vein);
	} else if (k == 3) {   // coal
		float s = clamp(0.35 + blot, 0.0, 1.0); c = mix(c, vec3(0.011, 0.011, 0.012) * (0.6 + g), s); r = mix(r, mix(0.72, 0.40, smoothstep(0.45, 0.6, g)), s);
	} else if (k == 4) {   // sulphur
		c = mix(c, vec3(0.60, 0.47, 0.035) * (0.55 + 0.6 * g), clamp(blot * 0.9 + vein * 0.5, 0.0, 1.0)); r = mix(r, 0.6, blot);
	} else if (k == 5) {   // quartz
		float s = clamp(vein * 1.4 + smoothstep(0.55, 0.40, w) * 0.45, 0.0, 1.0); c = mix(c, vec3(0.62, 0.59, 0.57) * (0.75 + 0.4 * g), s); r = mix(r, 0.16, s);
	} else if (k == 6) {   // gold in quartz
		float s = clamp(vein * 1.5, 0.0, 1.0); c = mix(c, vec3(0.55, 0.50, 0.45), s); r = mix(r, 0.22, s); float q = s * smoothstep(0.52, 0.60, g) + smoothstep(0.70, 0.74, vn3(p * 13.0)) * blot; q = clamp(q, 0.0, 1.0); c = mix(c, vec3(0.95, 0.62, 0.17), q); m = q; r = mix(r, 0.28, q);
	} else if (k == 7) {   // bauxite
		c = mix(c, mix(vec3(0.30, 0.095, 0.036), vec3(0.42, 0.24, 0.12), smoothstep(0.5, 0.62, g)) * mix(0.7, 1.2, f), 0.88); r = mix(r, 0.85, 0.8);
	} else if (k == 9) {   // crude oil weeping out
		float s = smoothstep(0.75, 0.25, h + (n - 0.5) * 0.7); c = mix(c, vec3(0.008, 0.007, 0.006), s); r = mix(r, 0.12, s);
	}
}

void fragment() {
	float dn = ign(FRAGCOORD.xy); if (dn >= v_id.z || dn < v_id.w) { discard; }
	vec4 a = texture(tex_a, UV); vec3 t = texture(tex_n, UV).xyz;
	vec3 px = dFdx(VERTEX); vec3 py = dFdy(VERTEX); vec2 ux = dFdx(UV); vec2 uy = dFdy(UV); float det = ux.x * uy.y - ux.y * uy.x; float s = det < 0.0 ? -1.0 : 1.0;
	vec3 T = normalize((px * uy.y - py * ux.y) * s + 1e-7); vec3 B = -normalize((py * ux.x - px * uy.x) * s + 1e-7); vec3 N = normalize(NORMAL);
	vec2 q = (t.xy * 2.0 - 1.0) * 1.15; vec3 n = normalize(T * q.x + B * q.y + N * sqrt(max(0.05, 1.0 - dot(q, q))));
	vec3 wn = (INV_VIEW_MATRIX * vec4(n, 0.0)).xyz; vec3 gn = (INV_VIEW_MATRIX * vec4(N, 0.0)).xyz;
	vec3 c = a.rgb * mix(0.82, 1.18, v_id.y); float r = t.z; float m = 0.0; float ao = a.a * mix(0.35, 1.0, v_open);
	// grain finer than the picture, for when you stand against it
	float fine = vn3(v_p * 46.0) * 0.5 + vn3(v_p * 110.0) * 0.5; c *= mix(1.0, 0.72 + 0.56 * fine, 1.0 - smoothstep(1.5, 7.0, length(VERTEX)));
	int k = int(v_ore.x + 0.5);
	if (k > 0) { ore(k, v_ore.y, v_p, c, r, m, v_open, clamp(dot(a.rgb, vec3(0.33)) * 4.0, 0.0, 1.0)); }
	float ms = smoothstep(0.52, 0.80, wn.y * 0.55 + vn3(v_p * 2.6) * 0.55 + (fine - 0.5) * 0.25 - (1.0 - mossy) * 0.5) * (k > 0 ? 0.25 : 1.0);
	c = mix(c, vec3(0.040, 0.050, 0.014) * (0.45 + 1.1 * fine), ms * 0.9); r = mix(r, 0.95, ms); m *= 1.0 - ms;
	// earth thrown up on its foot
	float foot = smoothstep(0.30, 0.0, v_open - 0.52 + (vn3(v_p * 5.0) - 0.5) * 0.25); c = mix(c, vec3(0.050, 0.040, 0.028), foot * 0.6);
	c *= mix(1.0, 0.60, wet); r = mix(r, r * 0.42, wet);
	float sn = snow_on(wn.y * 0.6 + gn.y * 0.4, vnoise(v_w.xz * 3.1)); c = mix(c, vec3(0.80, 0.84, 0.90), sn); r = mix(r, 0.75, sn); m *= 1.0 - sn;
	ALBEDO = c; NORMAL = n; ROUGHNESS = clamp(r, 0.05, 1.0); METALLIC = m; SPECULAR = 0.42; AO = ao; AO_LIGHT_AFFECT = 0.4;
}
