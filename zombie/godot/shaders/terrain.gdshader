// The ground. Ten scanned surfaces in one texture array, laid over each other by height: litter collects between
// clods, gravel shows through thin grass, water stands in the hollows of the road.
shader_type spatial;
render_mode cull_back;
#include "res://shaders/nature_common.gdshaderinc"
#include "res://shaders/ground_common.gdshaderinc"

uniform sampler2DArray tile_a : source_color, filter_linear_mipmap_anisotropic, repeat_enable;     // colour, height
uniform sampler2DArray tile_n : filter_linear_mipmap_anisotropic, repeat_enable;                   // normal x y, roughness
uniform float bright = 1.0;

const float GRASS = 0.0; const float NEEDLES = 1.0; const float MOSS = 2.0; const float DIRT = 3.0; const float SHORE = 4.0;
const float ROCK = 5.0; const float ASPHALT = 6.0; const float GRAVEL = 7.0; const float SNOW = 8.0; const float CLIFF = 9.0;

varying vec3 wpos;
varying vec3 wnor;

void vertex() {
	wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	wnor = normalize(mat3(MODEL_MATRIX) * NORMAL);
}

// one tile, laid down twice, turned, so that no grid shows
void tile(float layer, vec2 u, vec2 gx, vec2 gy, float pick, out vec4 a, out vec3 n) {
	const mat2 R = mat2(vec2(0.7986, 0.6018), vec2(-0.6018, 0.7986));        // 37 degrees
	float k = smoothstep(0.42, 0.58, pick); a = vec4(0.0); n = vec3(0.0);
	if (k < 0.999) { a = textureGrad(tile_a, vec3(u, layer), gx, gy); n = textureGrad(tile_n, vec3(u, layer), gx, gy).xyz; }
	if (k > 0.001) {
		vec2 v = R * u * 0.87 + 0.37; vec4 a2 = textureGrad(tile_a, vec3(v, layer), R * gx * 0.87, R * gy * 0.87); vec3 n2 = textureGrad(tile_n, vec3(v, layer), R * gx * 0.87, R * gy * 0.87).xyz;
		vec2 q = n2.xy * 2.0 - 1.0; q = transpose(R) * vec2(q.x, -q.y); n2.xy = vec2(q.x, -q.y) * 0.5 + 0.5;
		if (k > 0.999) { a = a2; n = n2; } else { a = mix(a, a2, k); n = mix(n, n2, k); }
	}
}

// one surface on top of what lies there already (a: colour + height, n: slope + roughness). Further off the same scan is
// used at three times the size, where its small repeats would add up to a pattern
void lay(float layer, float size, float w, vec2 p, vec2 px, vec2 py, float pick, float far, vec3 tone, inout vec4 acc, inout vec3 nacc, inout float top) {
	if (w <= 0.004) { return; }
	vec4 a = vec4(0.0); vec3 n = vec3(0.0); vec2 u = p / size; vec2 gx = px * 0.8 / size; vec2 gy = py * 0.8 / size;
	if (far < 0.999) { tile(layer, u, gx, gy, pick, a, n); }
	if (far > 0.001) { vec4 a2; vec3 n2; tile(layer, u * 0.31 + 0.21, gx * 0.31, gy * 0.31, 1.0 - pick, a2, n2); a = mix(a, a2, far); n = mix(n, n2, far); }
	a.rgb *= tone;
	float h = w * 1.15 + a.a * 0.55 * min(1.0, w * 3.0);
	float b = smoothstep(-0.16, 0.16, h - top);
	b = min(b, smoothstep(0.0, 0.12, w));
	acc = mix(acc, a, b); nacc = mix(nacc, n, b); top = mix(top, h, b);
}

void fragment() {
	vec2 p = wpos.xz; vec2 px = dFdx(p); vec2 py = dFdy(p);
	vec2 suv = map_uv(p);
	vec4 sp = texture(splat, suv); sp.r = texture(splat, mix((p + 400.0) / 800.0, suv, 0.28)).r;          // (tarmac was laid straight)
	 vec4 mk = texture(ground_mask, suv);
	vec3 N = normalize(wnor);
	float dist = length(VERTEX);
	float n1 = vnoise(p * 0.9); float n2 = vnoise(p * 0.23 + 11.0); float n3 = vnoise(p * 3.1); float n4 = vnoise(p * 0.035 + 3.0);
	float pick = vnoise(p * 0.37 + 5.0) * 0.7 + n3 * 0.3;
	float far = smoothstep(16.0, 42.0, dist);
	float slope = 1.0 - N.y;
	float rough_edge = (n1 - 0.5) * 0.30 + (n3 - 0.5) * 0.22;

	float road = smoothstep(0.42, 0.62, sp.r + rough_edge * 0.55);
	float gravel = smoothstep(0.10, 0.45, sp.r + sp.g * 0.45 + rough_edge) * (1.0 - smoothstep(0.62, 0.95, sp.g));
	float dirt = smoothstep(0.30, 0.75, sp.g + rough_edge * 0.9);
	float shore = smoothstep(0.25, 0.75, sp.a + rough_edge * 0.6);
	float litter = smoothstep(0.22, 0.70, mk.g + rough_edge * 0.8) * (1.0 - shore);
	float moss = smoothstep(0.42, 0.74, mk.b * 0.55 + n2 * 0.55 + (n1 - 0.5) * 0.40 + (n3 - 0.5) * 0.15 - 0.10) * litter;
	float bald = smoothstep(0.62, 0.80, n2 * 0.6 + n1 * 0.4 + mk.a * 0.12 - mk.r * 0.28) * (1.0 - litter) * 0.8;       // trodden, thin patches in the grass
	float rock = smoothstep(0.24, 0.40, slope + (n2 - 0.5) * 0.12 + (n1 - 0.5) * 0.06);
	rock = max(rock, smoothstep(0.10, 0.16, slope + (n2 - 0.5) * 0.10) * smoothstep(0.66, 0.78, n2) * 0.8);             // outcrops

	vec4 a = vec4(0.05, 0.05, 0.04, 0.0); vec3 n = vec3(0.5, 0.5, 0.9); float top = -1.0;
	vec3 tint = meadow(p, mk);
	{
		vec4 g = vec4(0.0); vec3 gn = vec3(0.5, 0.5, 0.9); float t = -1.0;
		lay(GRASS, 2.3, 1.0 - max(max(litter, dirt), max(road, shore)) * 0.98, p, px, py, pick, far, vec3(1.0), g, gn, t);
		g.rgb *= tint; a = g; n = gn; top = t;
	}
	lay(NEEDLES, 2.1, litter, p, px, py, pick, far, vec3(0.84, 0.97, 0.92) * mix(0.78, 1.12, n2), a, n, top);
	lay(MOSS, 1.9, moss, p, px, py, 1.0 - pick, far, vec3(0.72, 1.12, 0.72), a, n, top);
	lay(DIRT, 2.4, max(dirt, bald), p, px, py, pick, far, vec3(1.0), a, n, top);
	lay(GRAVEL, 2.2, max(gravel, 0.0) * (1.0 - litter * 0.5), p, px, py, pick, far, vec3(1.0, 0.98, 0.94), a, n, top);
	lay(SHORE, 2.6, shore, p, px, py, pick, far, vec3(1.0), a, n, top);

	// rock takes its picture from the side it faces
	vec3 wn = normalize(N + vec3(n.x * 2.0 - 1.0, 0.0, -(n.y * 2.0 - 1.0)) * mix(0.9, 0.5, smoothstep(20.0, 80.0, dist)));
	if (rock > 0.004) {
		vec3 an = abs(N); vec2 q; vec3 tx; vec3 ty;
		if (an.y > 0.62) { q = p; tx = vec3(1.0, 0.0, 0.0); ty = vec3(0.0, 0.0, -1.0); }
		else if (an.x > an.z) { q = vec2(wpos.z, -wpos.y); tx = vec3(0.0, 0.0, 1.0); ty = vec3(0.0, 1.0, 0.0); }
		else { q = vec2(wpos.x, -wpos.y); tx = vec3(1.0, 0.0, 0.0); ty = vec3(0.0, 1.0, 0.0); }
		vec2 qx = dFdx(wpos.xz) + dFdx(wpos.y) * 0.7; vec2 qy = dFdy(wpos.xz) + dFdy(wpos.y) * 0.7;
		vec4 ra = textureGrad(tile_a, vec3(q / 4.2, ROCK), qx / 4.2, qy / 4.2); vec3 rn = textureGrad(tile_n, vec3(q / 4.2, ROCK), qx / 4.2, qy / 4.2).xyz;
		vec4 ca = textureGrad(tile_a, vec3(q / 34.0, CLIFF), qx / 34.0, qy / 34.0); vec3 cn = textureGrad(tile_n, vec3(q / 34.0, CLIFF), qx / 34.0, qy / 34.0).xyz;
		float away = smoothstep(12.0, 90.0, dist);
		vec3 rc = mix(ra.rgb * (0.55 + ca.rgb * 5.0), ca.rgb * 1.05, away);
		vec2 rq = mix(rn.xy * 2.0 - 1.0 + (cn.xy * 2.0 - 1.0) * 0.6, (cn.xy * 2.0 - 1.0) * 1.2, away);
		float lie = smoothstep(0.25, 0.75, vnoise(q * 0.8) * 0.5 + n2 * 0.5) * smoothstep(0.55, 0.85, N.y);          // moss and earth on the ledges
		rc = mix(rc, vec3(0.045, 0.055, 0.022) * (0.6 + ra.a), lie * 0.75);
		float b = smoothstep(-0.12, 0.12, rock * 1.2 + ra.a * 0.5 - max(top, 0.0) * 0.62 - 0.12) * smoothstep(0.0, 0.1, rock);
		a = mix(a, vec4(rc, ra.a), b); n.z = mix(n.z, mix(rn.z, 0.92, lie), b);
		wn = normalize(mix(wn, normalize(N + (tx * rq.x + ty * rq.y) * 0.95), b)); top = mix(top, 1.0, b);
	}
	if (road > 0.004) {
		vec4 ra = vec4(0.0); vec3 rn = vec3(0.5, 0.5, 0.9); float t = -1.0;
		lay(ASPHALT, 3.4, 1.0, p, px, py, n2 * 0.6 + n4 * 0.4, far, vec3(1.0), ra, rn, t);
		ra.rgb *= mix(0.80, 1.18, n4) * mix(0.92, 1.06, n1);
		float worn = smoothstep(0.55, 0.80, n2 * 0.75 + n3 * 0.25 + (1.0 - road) * 0.3);                              // patches where the binder has gone
		ra.rgb = mix(ra.rgb, ra.rgb * 1.35 + 0.012, worn * 0.6);
		float b = smoothstep(-0.12, 0.12, road * 1.25 + (1.0 - a.a) * 0.35 - 0.55 + (sp.r - 0.6) * 0.8);
		a = mix(a, ra, b); n.z = mix(n.z, rn.z, b); wn = normalize(mix(wn, normalize(N + vec3(rn.x * 2.0 - 1.0, 0.0, -(rn.y * 2.0 - 1.0)) * 0.7), b));
		road *= b;
	} else { road = 0.0; }

	vec3 c = a.rgb * mix(0.84, 1.14, mk.a) * mix(0.93, 1.07, n4);
	float r = n.z; float sheen = 0.35;
	// ---- wet ground is darker and smoother, and hollows fill
	float lakeside = shore_at(p, wpos.y + (n1 - 0.5) * 0.12, 0.30);
	float soak = max(wet * mix(0.85, 1.0, mk.b), lakeside);
	c *= mix(1.0, 0.56, soak * (1.0 - rock * 0.35)); r = mix(r, r * 0.55, soak);
	float pud = smoothstep(0.93, 0.99, N.y) * max(road, max(dirt, gravel * 0.8) * 0.9 + litter * 0.15 * mk.b) * smoothstep(0.35, 0.95, wet);
	pud *= smoothstep(0.61, 0.70, n2 * 0.62 + vnoise(p * 0.11 + 9.0) * 0.55 - a.a * 0.16 + (wet - 0.7) * 0.10);
	if (pud > 0.002) {
		c = mix(c, c * 0.42, pud); r = mix(r, 0.05, pud); sheen = mix(sheen, 0.55, pud);
		vec2 rip = vec2(0.0);
		float rain = smoothstep(0.80, 1.0, wet) * (1.0 - smoothstep(7.0, 18.0, dist));
		if (rain > 0.0) {
			for (int i = 0; i < 2; i++) {
				vec2 g = p * (3.4 + float(i) * 1.3) + float(i) * 3.7; vec2 id = floor(g); vec2 h = hash22(id + float(i) * 17.0); float t = fract(TIME * 1.1 + h.x * 7.0);
				vec2 o = fract(g) - 0.3 - 0.4 * h; float l = length(o); rip += o / max(l, 0.01) * sin((l - t * 0.5) * 60.0) * smoothstep(0.06, 0.0, abs(l - t * 0.5)) * (1.0 - t);
			}
		}
		wn = normalize(mix(wn, normalize(N + vec3(rip.x, 0.0, rip.y) * 0.10 * rain), pud));
	}
	// ---- snow lies where it is flat, and thins on the road
	if (snow > 0.0) {
		float sn = smoothstep(0.62 - snow * 0.62, 0.95 - snow * 0.62, wn.y * 0.55 + N.y * 0.35 + (n1 - 0.5) * 0.3 + (n3 - 0.5) * 0.12 - road * 0.18 * (1.0 - snow) - a.a * 0.12) * smoothstep(0.0, 0.2, snow) * (1.0 - lakeside);
		vec4 s = textureGrad(tile_a, vec3(p / 2.8, SNOW), px / 2.8, py / 2.8); vec3 q = textureGrad(tile_n, vec3(p / 2.8, SNOW), px / 2.8, py / 2.8).xyz;
		c = mix(c, s.rgb * vec3(1.18, 1.22, 1.28), sn); r = mix(r, 0.72, sn); wn = normalize(mix(wn, normalize(N + vec3(q.x * 2.0 - 1.0, 0.0, 1.0 - q.y * 2.0) * 0.7), sn * 0.85));
	}
	// far off, the floor of the woods is what you see between the crowns
	ALBEDO = c * bright;
	ROUGHNESS = clamp(r, 0.04, 1.0); SPECULAR = sheen; METALLIC = 0.0;
	AO = mix(0.62, 1.0, smoothstep(0.0, 0.45, a.a)); AO_LIGHT_AFFECT = 0.25;
	NORMAL = normalize((VIEW_MATRIX * vec4(wn, 0.0)).xyz);
}
