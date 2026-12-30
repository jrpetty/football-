#include "res://shaders/foliage.gdshaderinc"

void fragment() {
#if !defined(BAKE)
	float dn = ign(FRAGCOORD.xy);
	if (dn >= v_id.z || dn < v_id.w) { discard; }
#endif
	vec3 T; vec3 B; frame_of(VERTEX, UV, T, B);
	vec3 Ns = normalize(NORMAL);
	vec3 c; vec3 n; float ao; float rough; float leaf = 0.0;
	if (v_c.a > 0.5) {
		vec4 t = texture(card_a, UV); vec4 m = texture(card_n, UV);
		// smaller mips lose thin needles: give their coverage back
		vec2 sz = vec2(textureSize(card_a, 0)); vec2 dx = dFdx(UV) * sz; vec2 dy = dFdy(UV) * sz;
		float mip = max(0.0, 0.5 * log2(max(dot(dx, dx), dot(dy, dy)) + 1e-6));
		float a = texture(card_a, UV, -1.0).a * (1.0 + clamp(mip - 1.0, 0.0, 5.0) * 0.15);
		leaf = 1.0 - smoothstep(0.35, 0.65, m.a);
#if defined(DECIDUOUS)
		a = mix(a, a * step(bare * 1.05, fract(v_c.b * 7.3 + UV.x * 13.0)), leaf);
#endif
		ALPHA = clamp(a, 0.0, 1.0);
		ALPHA_SCISSOR_THRESHOLD = 0.5;
#if !defined(BAKE)
		ALPHA_ANTIALIASING_EDGE = 0.45; ALPHA_TEXTURE_COORDINATE = vec2(0.0);
#endif
		vec3 G = normalize(cross(dFdy(VERTEX), dFdx(VERTEX))); if (dot(G, VERTEX) > 0.0) { G = -G; }     // towards the viewer
		vec2 q = m.xy * 2.0 - 1.0;
		// seen from behind, a leaf is still lit by the side of the crown it is on
		if (dot(Ns, G) < 0.0) { Ns = normalize(Ns - G * dot(Ns, G) * 1.25); }
		n = normalize(Ns + (T * q.x + B * q.y) * 0.65 + G * 0.12);
		c = t.rgb;
		vec3 lc = c * leaf_tint * mix(vec3(0.93, 0.98, 1.0), vec3(1.10, 1.03, 0.90), v_c.b);
#if defined(GROUNDED)
		lc.r = max(lc.r, lc.g * 0.74); lc.b *= 0.80;          // the scans' deep green turns to teal under a blue sky
#endif
#if defined(DECIDUOUS)
		float gone = clamp(autumn * 1.6 - v_id.y * 0.5 - v_c.b * 0.25, 0.0, 1.0);
		float lum = dot(c, vec3(0.35, 0.55, 0.1));
		lc = mix(lc, lum * mix(vec3(2.6, 1.5, 0.22), vec3(2.4, 0.75, 0.16), v_id.x), gone);
#endif
		c = mix(c * bark_tint * 0.75, lc, leaf);
		ao = v_c.r * mix(0.30, 1.0, m.b);
		rough = mix(0.92, 0.62, leaf);
	} else {
		ALPHA = 1.0; ALPHA_SCISSOR_THRESHOLD = 0.5;
#if !defined(BAKE)
		ALPHA_ANTIALIASING_EDGE = 0.45; ALPHA_TEXTURE_COORDINATE = vec2(0.0);
#endif
		vec4 t = texture(bark_a, UV); vec4 m = texture(bark_n, UV);
		vec2 q = (m.xy * 2.0 - 1.0) * bark_depth; float z = sqrt(max(0.05, 1.0 - dot(q, q)));
		n = normalize(T * q.x + B * q.y + Ns * z);
		c = t.rgb * bark_tint;
		// moss climbs from the ground and sits in the furrows first
		float ms = smoothstep(0.30, 0.75, v_moss * 0.95 - t.a * 0.40 + (vnoise(UV * 4.0 + v_id.xy * 9.0) - 0.5) * 0.75 + (vnoise(UV * 23.0) - 0.5) * 0.25);
		c = mix(c, vec3(0.036, 0.043, 0.014) * (0.45 + 1.1 * t.a) * (0.7 + 0.6 * vnoise(UV * 70.0)), ms * 0.85);
		n = normalize(mix(n, Ns, ms * 0.35));
		ao = v_c.r * m.a; rough = mix(m.b, 0.95, ms);
	}
#if !defined(BAKE)
	c *= mix(vec3(0.88 + 0.24 * v_id.y), vary(v_id.xy), leaf);
#endif
	vec3 wn = (INV_VIEW_MATRIX * vec4(n, 0.0)).xyz;
	c *= mix(1.0, 0.62 + 0.12 * leaf, wet); rough = mix(rough, rough * 0.55, wet);
#if !defined(BAKE)
	float sn = snow_on(wn.y * 0.8 + 0.2 * v_c.a, vnoise(v_w.xz * 2.7 + v_w.y * 1.9) * 0.6 + 0.4 * ao);
	c = mix(c, vec3(0.80, 0.84, 0.90), sn); rough = mix(rough, 0.75, sn); leaf *= 1.0 - sn;
	ALBEDO = c;
	NORMAL = n;
	AO = ao; AO_LIGHT_AFFECT = 0.55;
	ROUGHNESS = rough; SPECULAR = mix(0.3, 0.38, leaf);
	BACKLIGHT = through * leaf * ao * c * 6.0;
#if CURRENT_RENDERER == RENDERER_COMPATIBILITY
	BACKLIGHT *= 0.4;          // this renderer adds it without the shadow on it
#endif
#else
	ALBEDO = bake_mode == 0 ? c : (bake_mode == 1 ? n * 0.5 + 0.5 : vec3(ao, leaf, 0.0));
#endif
}
