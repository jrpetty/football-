// What every animal shader shares: the baked skeleton (animal_bodies.gd says what is in the instance data).
//   INSTANCE_CUSTOM  x: clip A + 64 * clip B   y: phase of A   z: phase of B   w: how much of B is left (1 -> 0)
//   COLOR            r: brightness of the coat   g: warmth, -1..1   b: head turned to its left (radians)   a: blood 0..1
//   CUSTOM0 bones    CUSTOM1 weights    CUSTOM2 painted colour (sRGB) + how much of the coat's own tint it takes
//   UV fur length, gloss      UV2 x: how far along the neck (turns with the head)
uniform sampler2D rig_tex : filter_nearest, repeat_disable;
uniform vec4 clip_info[24];          // first row, frames, loops, -
uniform vec3 neck_pivot = vec3(0.0, 0.9, 0.4);

varying vec3 v_rest;
varying vec4 v_paint;
varying vec2 v_coat;
varying vec4 v_inst;

float clip_row(int c, float p) {
	vec4 k = clip_info[c];
	return k.x + clamp(p, 0.0, 1.0) * (k.z > 0.5 ? k.y : k.y - 1.0);
}
void bone_rows(int b, float row, out vec4 r0, out vec4 r1, out vec4 r2) {
	int y = int(row); float f = row - float(y); int x = b * 3;
	r0 = mix(texelFetch(rig_tex, ivec2(x, y), 0), texelFetch(rig_tex, ivec2(x, y + 1), 0), f);
	r1 = mix(texelFetch(rig_tex, ivec2(x + 1, y), 0), texelFetch(rig_tex, ivec2(x + 1, y + 1), 0), f);
	r2 = mix(texelFetch(rig_tex, ivec2(x + 2, y), 0), texelFetch(rig_tex, ivec2(x + 2, y + 1), 0), f);
}
void pose(inout vec3 p, inout vec3 n, vec4 inst, vec4 look, vec4 bones, vec4 wts, float neck) {
	// the head and neck turn first, in the rest pose
	float a = look.b * neck;
	float c = cos(a), s = sin(a);
	p -= neck_pivot; p = vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z) + neck_pivot;
	n = vec3(c * n.x + s * n.z, n.y, -s * n.x + c * n.z);
	int ab = int(inst.x + 0.5); int ca = ab & 63; int cb = ab >> 6;
	float ra = clip_row(ca, inst.y); float rb = clip_row(cb, inst.z);
	vec4 m0 = vec4(0.0), m1 = vec4(0.0), m2 = vec4(0.0);
	for (int i = 0; i < 3; i++) {
		float w = wts[i];
		if (w > 0.001) {
			vec4 r0; vec4 r1; vec4 r2;
			int b = int(bones[i] + 0.5);
			bone_rows(b, ra, r0, r1, r2);
			m0 += r0 * w * (1.0 - inst.w); m1 += r1 * w * (1.0 - inst.w); m2 += r2 * w * (1.0 - inst.w);
			if (inst.w > 0.002) {
				bone_rows(b, rb, r0, r1, r2);
				m0 += r0 * w * inst.w; m1 += r1 * w * inst.w; m2 += r2 * w * inst.w;
			}
		}
	}
	vec4 q = vec4(p, 1.0);
	p = vec3(dot(m0, q), dot(m1, q), dot(m2, q));
	n = normalize(vec3(dot(m0.xyz, n), dot(m1.xyz, n), dot(m2.xyz, n)) + vec3(0.0, 1e-5, 0.0));
}

vec3 linear_of(vec3 c) { return mix(pow((c + 0.055) / 1.055, vec3(2.4)), c / 12.92, step(c, vec3(0.04045))); }
float hash3(vec3 p) { p = fract(p * vec3(0.1031, 0.1130, 0.0973)); p += dot(p, p.yzx + 33.33); return fract((p.x + p.y) * p.z); }
float noise3(vec3 p) {
	vec3 i = floor(p); vec3 f = fract(p); f = f * f * (3.0 - 2.0 * f);
	return mix(mix(mix(hash3(i), hash3(i + vec3(1, 0, 0)), f.x), mix(hash3(i + vec3(0, 1, 0)), hash3(i + vec3(1, 1, 0)), f.x), f.y),
		mix(mix(hash3(i + vec3(0, 0, 1)), hash3(i + vec3(1, 0, 1)), f.x), mix(hash3(i + vec3(0, 1, 1)), hash3(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
vec3 coat_colour(vec4 paint, vec4 inst) {
	vec3 c = linear_of(paint.rgb);
	vec3 t = vec3(1.0 + 0.10 * inst.g, 1.0, 1.0 - 0.14 * inst.g) * inst.r;
	return c * mix(vec3(1.0), t, paint.a);
}
