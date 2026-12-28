// Growing things on a farm plot. COLOR is the painted colour (sRGB), its alpha how much the wind moves that point.
// UV: x across the leaf (-1..1), y along it. UV2.x: shine, UV2.y: how much light comes through (leaves 1, fruit 0).
shader_type spatial;
render_mode cull_disabled, diffuse_burley;

uniform float wilt = 0.0;             // 0 fresh .. 1 dead: hangs, folds in and goes brown
uniform float dry = 0.0;              // slack for want of water, but alive
uniform float wind = 0.35;
uniform float grow = 1.0;             // size within its stage
uniform float phase = 0.0;

vec3 linear_of(vec3 c) { return mix(pow((c + 0.055) / 1.055, vec3(2.4)), c / 12.92, step(c, vec3(0.04045))); }
float hash(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }

varying float v_id;

void vertex() {
	vec3 p = VERTEX * vec3(mix(0.75, 1.0, grow), grow, mix(0.75, 1.0, grow));
	// each stretch of the bed leans its own way, smoothly from one plant to the next
	v_id = 0.5 + 0.25 * sin(p.x * 9.0 + phase * 1.7) + 0.25 * sin(p.z * 8.0 - p.x * 4.0 + phase * 2.3);
	float limp = clamp(wilt + dry * 0.55, 0.0, 1.0) * mix(0.75, 1.0, clamp(UV2.y, 0.0, 1.0)) * step(-0.5, UV2.y);
	float h = max(p.y, 0.0);
	p.y -= h * limp * (0.50 + 0.22 * v_id);
	float lean = 2.2 * sin(p.x * 2.1 + phase) + 1.9 * cos(p.z * 2.4 + phase * 0.7);
	p.xz += vec2(sin(lean), cos(lean)) * min(h, 0.7) * limp * 0.45;
	float t = TIME * 1.7 + v_id * 6.3;
	vec2 sway = vec2(sin(t) + 0.5 * sin(t * 2.7 + p.x * 3.0), cos(t * 0.83 + p.z * 2.0)) * 0.022 * wind * (1.0 - 0.6 * wilt);
	p.xz += sway * COLOR.a;
	VERTEX = p;
}

void fragment() {
	vec3 c = linear_of(COLOR.rgb);
	float leaf = clamp(UV2.y, 0.0, 1.0);
	// a pale midrib and faint side veins on the leaves
	float rib = smoothstep(0.16, 0.0, abs(UV.x)) * leaf;
	float vein = smoothstep(0.75, 1.0, sin((UV.y * 9.0 - abs(UV.x) * 2.2) * 6.283) * 0.5 + 0.5) * leaf;
	c *= 1.0 + 0.30 * rib + 0.10 * vein;
	c *= 0.86 + 0.28 * v_id;
	vec3 straw = vec3(0.24, 0.165, 0.075) * (0.55 + 0.6 * dot(c, vec3(1.2)));
	c = mix(c, straw, clamp(wilt * 1.15 - (1.0 - abs(UV.x)) * 0.15 * (1.0 - wilt), 0.0, 1.0) * 0.92);
	c = mix(c, c * vec3(1.12, 1.0, 0.72), dry * leaf);
	c = mix(vec3(dot(c, vec3(0.3, 0.6, 0.1))), c, 1.0 - 0.30 * leaf);
	ALBEDO = c * mix(1.0, 1.45, leaf);
	ROUGHNESS = mix(0.86, 0.28, UV2.x * (1.0 - wilt * 0.7));
	SPECULAR = mix(0.25, 0.5, UV2.x);
	BACKLIGHT = c * 0.45 * leaf * (1.0 - wilt * 0.5);
	if (!FRONT_FACING) { NORMAL = -NORMAL; }
}
