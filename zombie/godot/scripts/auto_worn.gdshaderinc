// The one material of the works. UV is in metres on the surface. UV2.x = layer * 16 + palette, UV2.y = which part of the
// machine the vertex belongs to. COLOR = (shade, edge, grime, heat): worked out per vertex when the model was made.
// worn_a: colour, roughness in alpha. worn_n: normal in rg, height in b.
uniform sampler2DArray worn_a : source_color, filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2DArray worn_n : filter_linear_mipmap_anisotropic, repeat_enable;
uniform float glow = 0.0;
uniform float pool = 0.0;
uniform float scroll = 0.0;
uniform float soot = 0.0;

// steel rust paint zinc | timber brick concrete rubber | brass cast rock panel | rope earth melt lamp
const float SIZE[16] = float[](1.1, 1.3, 1.6, 1.4, 1.1, 1.05, 1.6, 0.5, 0.7, 0.9, 1.4, 1.0, 0.12, 1.2, 0.8, 1.0);
const float METAL[16] = float[](0.7, 0.10, 0.0, 0.75, 0.0, 0.0, 0.0, 0.0, 0.95, 0.65, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
const float RUSTS[16] = float[](0.75, 0.0, 1.0, 0.55, 0.0, 0.0, 0.0, 0.0, 0.0, 0.6, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
// none, green, red, ochre | blue, cream, dark grey, primer | black, pale grey, brown, olive | white, amber, sky, dun
const vec3 PAL[16] = vec3[](vec3(1.0), vec3(0.16, 0.25, 0.17), vec3(0.36, 0.075, 0.05), vec3(0.62, 0.38, 0.08), vec3(0.11, 0.19, 0.27), vec3(0.62, 0.57, 0.45), vec3(0.13, 0.135, 0.14), vec3(0.42, 0.15, 0.07),
	vec3(0.035, 0.035, 0.037), vec3(0.42, 0.43, 0.42), vec3(0.24, 0.16, 0.1), vec3(0.2, 0.2, 0.11), vec3(0.8, 0.8, 0.77), vec3(1.0, 0.6, 0.2), vec3(0.6, 0.8, 1.0), vec3(0.45, 0.38, 0.27));

vec3 ember(float t) {
	t = clamp(t, 0.0, 1.4);
	return vec3(1.0, 0.0, 0.0) * smoothstep(0.05, 0.45, t) * 1.1 + vec3(0.0, 0.42, 0.0) * smoothstep(0.25, 0.95, t) + vec3(0.0, 0.0, 0.22) * smoothstep(0.7, 1.35, t);
}

struct Worn { vec3 col; float rough; float metal; vec3 nrm; float ao; vec3 glow; };

Worn worn(vec2 uv, int id, vec4 v, vec3 tint) {
	int layer = id / 16; int pal = id - layer * 16;
	Worn o;
	vec2 q = uv / SIZE[layer];
	if (layer == 7) q.y += scroll;
	vec4 a = texture(worn_a, vec3(q, float(layer)));
	vec3 n = texture(worn_n, vec3(q, float(layer))).rgb;
	vec3 c = a.rgb * PAL[pal] * tint;
	if (layer == 2) c = PAL[pal] * tint * (a.r * 1.9);
	float rough = a.a; float metal = METAL[layer];
	float big = texture(worn_n, vec3(uv * 0.23 + 0.37, 1.0)).b;
	float r = RUSTS[layer];
	if (r > 0.0) {
		float fine = texture(worn_n, vec3(uv * 1.7, 1.0)).b;
		vec4 ru = texture(worn_a, vec3(uv / SIZE[1] + 0.13, 1.0)); vec3 rn = texture(worn_n, vec3(uv / SIZE[1] + 0.13, 1.0)).rgb;
		if (layer == 2) {
			// paint: chipped to bright steel along the edges, rust creeping out from the chips
			float chip = smoothstep(0.60, 0.70, v.g * 0.72 + (fine - 0.5) * 0.75 + (big - 0.5) * 0.35 + 0.08);
			vec4 st = texture(worn_a, vec3(uv / SIZE[0], 0.0));
			c = mix(c, st.rgb * 0.8, chip); rough = mix(rough, st.a, chip); metal = mix(metal, 0.85, chip);
		}
		float k = smoothstep(0.52, 0.78, v.g * 0.42 + v.b * 0.34 + (big - 0.5) * 1.15 + (fine - 0.5) * 0.45 + 0.26) * r;
		c = mix(c, ru.rgb, k); rough = mix(rough, ru.a, k); metal = mix(metal, 0.08, k); n = mix(n, rn, k);
	}
	// dirt where dirt gathers
	float g = clamp(v.b * 1.15 * (0.55 + big) - 0.12, 0.0, 0.85);
	c = mix(c, vec3(0.115, 0.092, 0.068) * (0.6 + a.r * 0.7), g * 0.72); rough = mix(rough, 0.95, g * 0.8); metal *= 1.0 - g * 0.85;
	c = mix(c, vec3(0.018), soot * clamp(big * 1.5, 0.3, 1.0)); rough = mix(rough, 0.96, soot); metal *= 1.0 - soot;
	o.ao = v.r;
	c *= mix(0.55, 1.12, v.r);
	o.glow = vec3(0.0);
	if (layer == 14) {
		float h = pal == 0 ? glow : pool;
		o.glow = ember(h * (0.62 + n.b * 0.75)) * h * 5.0; c *= 0.25;
	} else if (layer == 15) {
		o.glow = PAL[pal] * glow * 7.0; c = PAL[pal] * 0.55; rough = 0.25;
	} else if (v.a > 0.004) o.glow = ember(v.a * glow) * v.a * glow * 2.6;
	if (layer == 11) { rough = 0.08; metal = 0.1; }
	o.col = c; o.rough = clamp(rough, 0.05, 1.0); o.metal = metal;
	o.nrm = vec3(n.rg, 1.0);
	return o;
}
