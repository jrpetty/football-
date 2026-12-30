// The photographed people: one textured body per model, posed by the same baked clips and the same per-body data row
// as body.gdshader. What a body wears and how far gone it is comes from its row: cloth, skin and hair are recoloured
// through a region mask, and the infection (dead eyes, rot, blood, wounds) is painted on in rest-pose space, so a
// survivor who turns is still recognisably the same person.
shader_type spatial;

uniform sampler2D clip_tex : filter_linear, repeat_disable;
uniform sampler2D body_tex : filter_nearest, repeat_disable;
uniform sampler2D tex_a : source_color, filter_linear_mipmap_anisotropic, repeat_disable;      // colour, roughness
uniform sampler2D tex_n : filter_linear_mipmap_anisotropic, repeat_disable;                    // normal xy
uniform sampler2D tex_m : filter_linear_mipmap, repeat_disable;                                // skin, top, trousers, hair
uniform float u_time = 0.0;
uniform float night = 0.0;
uniform float albedo_gain = 0.9;
uniform float fill_light = 0.06;
uniform vec4 eyes = vec4(-0.03, 1.65, 0.03, 1.65);
uniform vec2 eye_r = vec2(0.0135, 0.0065);
uniform vec2 mouth = vec2(0.0, 1.58);
uniform vec3 mean_skin = vec3(0.4, 0.25, 0.2);
/** 1 for a model photographed dead: its skin needs less help */
uniform float born_dead = 0.0;
uniform vec2 clip_size = vec2(180.0, 2048.0);
/** 0 near, 1 middle, 2 far: the far ones skip the fine painting */
uniform int detail = 0;

varying vec3 rp;
varying flat int vrow;
varying flat float vjaw;

const vec3 PIV[18] = {vec3(0.0000, 0.9500, 0.0000), vec3(0.0000, 1.0600, -0.0450), vec3(0.0000, 1.2700, -0.0400), vec3(0.0000, 1.5150, -0.0060), vec3(0.0000, 1.6420, -0.0300), vec3(0.1680, 1.4500, 0.0000), vec3(0.1680, 1.1600, 0.0000), vec3(0.1680, 0.9050, 0.0000), vec3(-0.1680, 1.4500, 0.0000), vec3(-0.1680, 1.1600, 0.0000), vec3(-0.1680, 0.9050, 0.0000), vec3(0.0880, 0.9300, 0.0000), vec3(0.0880, 0.5000, 0.0000), vec3(0.0880, 0.0850, 0.0000), vec3(-0.0880, 0.9300, 0.0000), vec3(-0.0880, 0.5000, 0.0000), vec3(-0.0880, 0.0850, 0.0000), vec3(0.0000, 1.1300, 0.0750)};
const int SCALE0 = 10;
const int ANIM0 = 28;
const int CAST0 = 34;      // skin multiplier, top, trousers, hair (each rgb + spare)

vec3 qrot(vec4 q, vec3 v) { return v + 2.0 * cross(q.xyz, cross(q.xyz, v) + q.w * v); }
float sm(float a, float b, float x) { float t = clamp((x - a) / (b - a), 0.0, 1.0); return t * t * (3.0 - 2.0 * t); }
vec3 to_srgb(vec3 c) { c = max(c, vec3(0.0)); return mix(1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, c * 12.92, step(c, vec3(0.0031308))); }
vec4 clip_at(vec2 org, float f, int col) { return textureLod(clip_tex, vec2(org.x + float(col) + 0.5, org.y + f + 0.5) / clip_size, 0.0); }
float clip_frame(vec4 a, vec4 b) { float f = b.y + (u_time - b.x) * a.w; return b.z > 0.5 ? mod(f, a.z) : clamp(f, 0.0, a.z - 1.0); }
void bone_tf(int b, vec4 ca, float fa, vec4 cb, float fb, float wb, out vec4 q, out vec4 p) {
	q = clip_at(ca.xy, fa, b * 2); p = clip_at(ca.xy, fa, b * 2 + 1);
	if (wb > 0.002) {
		vec4 q2 = clip_at(cb.xy, fb, b * 2); vec4 p2 = clip_at(cb.xy, fb, b * 2 + 1);
		if (dot(q, q2) < 0.0) q2 = -q2;
		q = mix(q, q2, wb); p = mix(p, p2, wb);
	}
	q = normalize(q);
}
vec3 rot_x(vec3 v, float a) { float c = cos(a), s = sin(a); return vec3(v.x, c * v.y - s * v.z, s * v.y + c * v.z); }
vec3 rot_y(vec3 v, float a) { float c = cos(a), s = sin(a); return vec3(c * v.x + s * v.z, v.y, -s * v.x + c * v.z); }
vec3 rot_z(vec3 v, float a) { float c = cos(a), s = sin(a); return vec3(c * v.x - s * v.y, s * v.x + c * v.y, v.z); }

void skin_to(int b, int row, int arms, vec3 pos, vec3 nrm, vec3 tan, vec4 ca, float fa, vec4 cb, float fb, float wb, vec4 look, vec4 fit, out vec3 op, out vec3 on, out vec3 ot) {
	vec4 q; vec4 p; bone_tf(b, ca, fa, cb, fb, wb, q, p);
	vec3 s = texelFetch(body_tex, ivec2(SCALE0 + b, row), 0).xyz;
	// a lost forearm: everything below the elbow is drawn in to the joint
	if (((b == 6 || b == 7) && (arms & 1) != 0) || ((b == 9 || b == 10) && (arms & 2) != 0)) {
		bone_tf(b <= 7 ? 6 : 9, ca, fa, cb, fb, wb, q, p); s = vec3(0.02); pos = PIV[b] + vec3(0.0, -0.5, 0.0) * 0.0;
	}
	if (b == 4) {
		// the clips hang the jaw on a head of another size: hinge it on this one
		vec4 q3; vec4 p3; bone_tf(3, ca, fa, cb, fb, wb, q3, p3);
		p.xyz = p3.xyz + qrot(q3, texelFetch(body_tex, ivec2(SCALE0 + 3, row), 0).xyz * (PIV[4] - PIV[3]));
		if (fit.w > 0.01) { pos = PIV[4] + rot_x(pos - PIV[4], fit.w * 0.17); nrm = rot_x(nrm, fit.w * 0.17); }    // speech
	}
	op = qrot(q, s * (pos - PIV[b])) + p.xyz;
	on = qrot(q, nrm / max(s, vec3(0.001))); ot = qrot(q, tan * s);
	if (b >= 5 && b <= 10 && abs(fit.x) > 0.0005) {
		vec4 qc; vec4 pc; bone_tf(2, ca, fa, cb, fb, wb, qc, pc);
		op += qrot(qc, vec3(b <= 7 ? fit.x : -fit.x, 0.0, 0.0));
	} else if (b >= 11 && b <= 16 && abs(fit.y) > 0.0005) {
		vec4 qh; vec4 ph; bone_tf(0, ca, fa, cb, fb, wb, qh, ph);
		op += qrot(qh, vec3(b <= 13 ? fit.y : -fit.y, 0.0, 0.0));
	}
	if ((b == 3 || b == 4) && (abs(look.z) + abs(look.w) + abs(fit.z)) > 0.001) {
		vec3 hp = p.xyz;
		if (b == 4) { vec4 q3; vec4 p3; bone_tf(3, ca, fa, cb, fb, wb, q3, p3); hp = p3.xyz; }
		op = hp + rot_y(rot_x(rot_z(op - hp, fit.z), -0.7 * look.w), 0.8 * look.z);
		on = rot_y(rot_x(rot_z(on, fit.z), -0.7 * look.w), 0.8 * look.z);
		ot = rot_y(rot_x(rot_z(ot, fit.z), -0.7 * look.w), 0.8 * look.z);
	}
}

void vertex() {
	int row = int(INSTANCE_CUSTOM.x + 0.5);
	vec4 ca = texelFetch(body_tex, ivec2(ANIM0, row), 0), ca2 = texelFetch(body_tex, ivec2(ANIM0 + 1, row), 0);
	vec4 cb = texelFetch(body_tex, ivec2(ANIM0 + 2, row), 0), cb2 = texelFetch(body_tex, ivec2(ANIM0 + 3, row), 0);
	vec4 look = texelFetch(body_tex, ivec2(ANIM0 + 4, row), 0);
	vec4 fit = texelFetch(body_tex, ivec2(ANIM0 + 5, row), 0);
	float fa = clip_frame(ca, ca2), fb = clip_frame(cb, cb2);
	float wb = look.y > 0.0001 ? 1.0 - sm(0.0, 1.0, (u_time - look.x) / look.y) : 0.0;
	int bits = int(texelFetch(body_tex, ivec2(0, row), 0).w + 0.5);
	int arms = (((bits >> 6) & 1) == 0 ? 1 : 0) | (((bits >> 7) & 1) == 0 ? 2 : 0);
	float hand = dot(cross(NORMAL, TANGENT), BINORMAL) < 0.0 ? -1.0 : 1.0;
	rp = VERTEX; vrow = row;
	vec3 op; vec3 on; vec3 ot;
	skin_to(int(CUSTOM0.x + 0.5), row, arms, VERTEX, NORMAL, TANGENT, ca, fa, cb, fb, wb, look, fit, op, on, ot);
	if (CUSTOM0.z > 0.001) {
		vec3 op2; vec3 on2; vec3 ot2;
		skin_to(int(CUSTOM0.y + 0.5), row, arms, VERTEX, NORMAL, TANGENT, ca, fa, cb, fb, wb, look, fit, op2, on2, ot2);
		op = mix(op, op2, CUSTOM0.z); on = mix(on, on2, CUSTOM0.z); ot = mix(ot, ot2, CUSTOM0.z);
	}
	vec4 qj; vec4 pj; bone_tf(4, ca, fa, cb, fb, wb, qj, pj); vjaw = max(pj.w, fit.w * 0.75);
	VERTEX = op; NORMAL = normalize(on); TANGENT = normalize(ot - NORMAL * dot(ot, NORMAL)); BINORMAL = cross(NORMAL, TANGENT) * hand;
}

float h3(vec3 p) { p = fract(p * 0.1031); p += dot(p, p.zyx + 31.32); return fract((p.x + p.y) * p.z); }
float zn(vec3 p) {
	vec3 i = floor(p); vec3 f = fract(p); f = f * f * (3.0 - 2.0 * f);
	return mix(mix(mix(h3(i), h3(i + vec3(1, 0, 0)), f.x), mix(h3(i + vec3(0, 1, 0)), h3(i + vec3(1, 1, 0)), f.x), f.y),
		mix(mix(h3(i + vec3(0, 0, 1)), h3(i + vec3(1, 0, 1)), f.x), mix(h3(i + vec3(0, 1, 1)), h3(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
float h1(float n) { return fract(sin(n * 91.3458) * 47453.5453); }
#define ROW(k) texelFetch(body_tex, ivec2(k, vrow), 0)

void fragment() {
	vec4 ta = texture(tex_a, UV); vec4 m = texture(tex_m, UV);
	vec3 c = ta.rgb; float rough = clamp(ta.a, 0.35, 1.0);
	vec3 nm = vec3(texture(tex_n, UV).xy * 2.0 - 1.0, 0.0); nm.z = sqrt(max(0.05, 1.0 - dot(nm.xy, nm.xy)));
	vec4 L0 = ROW(0), L4 = ROW(4), L5 = ROW(5);
	float burnt = clamp(L4.x - 1.0, 0.0, 1.0); float decay = min(L4.x, 1.0), seed = L4.y; float zomb = L4.z < 9.5 ? 1.0 : 0.0;
	vec3 emit = vec3(0.0);
	// ---- whose clothes, whose skin
	c *= mix(vec3(1.0), ROW(CAST0 + 1).rgb, m.g); c *= mix(vec3(1.0), ROW(CAST0 + 2).rgb, m.b); c *= mix(vec3(1.0), ROW(CAST0 + 3).rgb, m.a);
	float front = sm(0.02, 0.05, rp.z);
	vec2 e = vec2(rp.x < 0.5 * (eyes.x + eyes.z) ? rp.x - eyes.x : rp.x - eyes.z, rp.y - (rp.x < 0.5 * (eyes.x + eyes.z) ? eyes.y : eyes.w));
	float eye = (1.0 - sm(0.75, 1.1, length(e / eye_r))) * front;
	float white = eye;                                    // the eyeball keeps its own colour
	vec3 skin = c * ROW(CAST0).rgb;
	if (zomb < 0.5) {
		c = mix(c, skin, m.r * (1.0 - white));
		float shut = max(ROW(ANIM0 + 1).w, step(fract(u_time * 0.27 + seed * 0.731), 0.035));
		// a closed lid: skin over the eye and a line of lashes
		vec3 lid = mean_skin * ROW(CAST0).rgb * 0.62; lid = mix(lid, lid * 0.25, sm(0.35, 0.75, -e.y / eye_r.y) * sm(1.3, 0.8, -e.y / eye_r.y));
		c = mix(c, lid, shut * (1.0 - sm(0.8, 1.25, length(e / (eye_r * vec2(1.05, 1.25))))) * front);
		rough = mix(rough, 0.18, eye * (1.0 - shut));
		// the sick: a sheen of sweat, red rims
		float sick = decay * 4.0;
		c = mix(c, c * vec3(1.15, 0.72, 0.68), sick * 0.5 * exp(-dot(e / (eye_r * 1.7), e / (eye_r * 1.7))) * front);
		rough = mix(rough, 0.32, m.r * sick * 0.5);
	} else {
		// ---- dead skin: the colour drains toward the tint of its decay, keeping every line and pore
		float lum = dot(c, vec3(0.3, 0.59, 0.11)) / max(dot(mean_skin, vec3(0.3, 0.59, 0.11)), 0.02);
		vec3 dead = mix(L0.rgb, vec3(0.3, 0.25, 0.18), sm(0.55, 1.0, decay) * 0.8) * clamp(pow(lum, 1.1), 0.0, 2.2) * 0.72;
		c = mix(c, mix(c, dead, mix(mix(0.62, 0.92, decay), mix(0.15, 0.6, decay), born_dead)), m.r);
		vec3 np = rp + vec3(seed * 1.7, seed * 0.31, seed * 2.9);
		float n1 = zn(np * 9.0), n3 = zn(np * 4.2 + 5.1);
		float n2 = detail < 2 ? zn(np * 70.0) : 0.5;
		// rot blotches and the dark web of veins
		c = mix(c, c * vec3(0.42, 0.38, 0.36), m.r * sm(0.52, 0.8, n3 * 0.7 + n2 * 0.3) * (0.25 + 0.5 * decay));
		if (detail == 0) {
			float v = abs(zn(np * 26.0 + n1 * 3.0) - 0.5) * 2.0;
			c = mix(c, c * vec3(0.45, 0.36, 0.42), m.r * (1.0 - sm(0.0, 0.12, v)) * 0.55 * sm(0.35, 0.6, n1));
		}
		// sunken sockets, clouded eyes
		float sock = exp(-dot(e / vec2(0.021, 0.015), e / vec2(0.021, 0.015))) * front;
		c *= 1.0 - sock * mix(0.62, 0.3, born_dead) * (1.0 - eye);
		float iris = 1.0 - sm(0.0035, 0.0052, length(e));
		c = mix(c, mix(vec3(0.44, 0.42, 0.36), vec3(0.24, 0.25, 0.22), iris), eye * (0.75 + 0.25 * sm(0.0, 0.4, decay)) * (1.0 - born_dead * 0.7));
		rough = mix(rough, 0.2, eye);
		emit += vec3(0.42, 0.4, 0.3) * eye * night * 0.35;
		// ---- filth, heaviest on the legs
		float cloth = max(m.g, m.b); float gq = L5.y * (0.55 + 0.75 * sm(0.75, 0.1, rp.y));
		c = mix(c, c * vec3(0.46, 0.41, 0.33) + vec3(0.008, 0.007, 0.004), clamp(gq * sm(0.35, 0.72, n1 * 0.55 + n3 * 0.45), 0.0, 0.92) * max(cloth, 0.7));
		// ---- blood: what it has done, and what was done to it
		vec3 wq = np + (vec3(n1, n3, n2) - 0.5) * 0.09;
		float bz = zn(wq * 6.3 + 3.7) * 0.6 + (detail == 0 ? zn(wq * 17.0) * 0.27 + zn(np * 48.0) * 0.13 : 0.2);
		float bl = sm(0.0, 0.045, bz - mix(0.78, 0.6, L5.x)) * step(0.12, rp.y);
		// fine spatter round about it
		if (detail == 0) bl = max(bl, sm(0.84, 0.88, zn(np * 150.0)) * sm(0.5, 0.64, bz) * 0.8);
		vec2 mo = vec2(rp.x - mouth.x, rp.y - mouth.y);
		float drip = sm(0.045, 0.012, abs(mo.x) + n1 * 0.012) * sm(0.012, -0.004, mo.y) * sm(-0.13, -0.02, mo.y + n1 * 0.05);
		float maw = max(1.0 - sm(0.5, 1.15, length(mo / vec2(0.034, 0.02)) + (n2 - 0.5) * 0.5), drip * sm(0.3, 0.62, n1 * 0.6 + n2 * 0.4)) * front;
		float hands = sm(0.93, 0.86, rp.y) * sm(0.13, 0.15, abs(rp.x)) * m.r * sm(0.35, 0.65, n1 * 0.7 + n2 * 0.3);
		float bib = sm(1.24, 1.3, rp.y) * sm(1.5, 1.44, rp.y) * sm(0.03, 0.09, rp.z) * sm(0.12, 0.03, abs(rp.x)) * sm(0.5, 0.56, bz + 0.12 * L5.x) * m.g;
		bl = max(bl, clamp((maw * 1.3 + hands + bib) * (0.45 + L5.x), 0.0, 1.0));
		// soaked in: thick blood is nearly black, thin blood lets the weave through
		float weave = clamp(dot(c, vec3(0.33)) * 5.0, 0.35, 1.5);
		vec3 bc = mix(vec3(0.085, 0.006, 0.005), vec3(0.034, 0.010, 0.008), clamp(decay * 0.8 + n2 * 0.25, 0.0, 1.0)) * mix(0.55, 1.15, n2) * weave;
		c = mix(c, bc, bl * 0.9); rough = mix(rough, mix(0.34, 0.75, decay), bl * 0.8);
		// the open mouth: a black hole behind the teeth that widens with the jaw
		float gape = clamp(vjaw, 0.0, 1.0);
		if (gape > 0.03) {
			vec2 g = vec2(mo.x / 0.021, (mo.y + 0.006 * gape) / (0.002 + 0.013 * gape));
			float hole = (1.0 - sm(0.7, 1.0, length(g))) * front;
			float teeth = step(0.45, g.y) * step(0.22, fract(mo.x * 150.0)) * step(abs(g.x), 0.75);
			c = mix(c, mix(vec3(0.012, 0.003, 0.003), vec3(0.3, 0.26, 0.17), teeth * 0.8), hole);
		}
		// ---- wounds: torn cloth and flesh, bone in the old ones
		if (detail < 2) for (int i = 0; i < 3; i++) {
			float fi = float(i) * 7.31 + seed;
			vec3 wp = vec3((h1(fi) - 0.5) * 0.4, 0.45 + h1(fi + 1.7) * 1.0, (h1(fi + 3.1) - 0.3) * 0.22);
			float wr = (0.03 + 0.045 * h1(fi + 5.3)) * L5.w;
			float dq = length((rp - wp) * vec3(1.0, 0.7, 1.0)) + (n2 - 0.5) * 0.02 + (n1 - 0.5) * 0.04;
			float inw = 1.0 - sm(wr * 0.92, wr, dq);
			// strings of meat, dark in the depth of it, a scabbed rim
			float fib = zn(vec3(rp.x * 160.0, rp.y * 38.0, rp.z * 160.0) + fi);
			vec3 flesh = mix(vec3(0.028, 0.004, 0.004), vec3(0.12, 0.016, 0.012), fib) * mix(0.55, 1.1, sm(wr * 0.2, wr * 0.9, dq)) * mix(1.0, 0.6, decay);
			c = mix(c, c * vec3(0.3, 0.13, 0.12), (1.0 - sm(wr, wr * 1.6, dq)) * 0.85); c = mix(c, flesh, inw); rough = mix(rough, mix(0.3, 0.6, decay), inw);
			nm.xy = mix(nm.xy, nm.xy + (vec2(n2, fract(n2 * 7.0)) - 0.5) * 1.2, inw);
		}
		// husks have weathered to one dusty colour
		c = mix(c, vec3(dot(c, vec3(0.33))) * vec3(1.02, 0.94, 0.8), sm(0.7, 1.0, decay) * 0.5);
		if (burnt > 0.0) {
			// fire: it blackens from patches outward, glows in the cracks while it burns, and ends as grey-dusted char
			vec3 bp = rp * 26.0 + seed; float bn = zn(bp) * 0.6 + zn(bp * 3.1) * 0.4; float k = sm(bn - 0.25, bn + 0.05, burnt * 1.3);
			float crack = (1.0 - sm(0.0, 0.055, abs(zn(rp * 15.0 + seed + 4.0) - 0.5))) * sm(0.42, 0.74, zn(rp * 5.0 - seed));
			c = mix(c, mix(vec3(0.012, 0.010, 0.009), vec3(0.05, 0.047, 0.043), sm(0.55, 0.9, bn)), k); rough = mix(rough, 0.92, k);
			emit += vec3(1.5, 0.21, 0.015) * crack * k * 3.2 * burnt * (1.0 - burnt);
		}
	}
	// somebody speaking: the lips part, the upper teeth just show, the tongue lies behind them
	if (zomb < 0.5 && vjaw > 0.02) {
		float gp = clamp(vjaw * 1.34, 0.0, 1.0); vec2 mv = vec2(rp.x - mouth.x, rp.y - mouth.y + 0.0012 * gp);
		vec2 g = vec2(mv.x / mix(0.0225, 0.0185, gp), mv.y / (0.0009 + 0.0066 * gp)); float r2 = length(vec2(g.x * mix(abs(g.x), 1.0, 0.65), g.y));
		float hole = (1.0 - sm(0.72, 1.04, r2)) * step(0.03, rp.z) * sm(0.02, 0.10, vjaw);
		vec3 inside = mix(vec3(0.030, 0.006, 0.006), vec3(0.16, 0.045, 0.04), sm(0.05, -0.75, g.y) * (1.0 - sm(0.4, 0.8, abs(g.x))) * 0.8);
		float tooth = sm(0.16, 0.34, g.y) * (1.0 - sm(0.62, 0.80, abs(g.x))) * (0.82 + 0.18 * sm(0.0, 0.16, abs(fract(mv.x * 128.0) - 0.5)));
		inside = mix(inside, vec3(0.36, 0.31, 0.25) * (1.0 - 0.5 * abs(g.x)), tooth * 0.9);
		c = mix(c, inside, hole); rough = mix(rough, 0.32, hole);
		// the lower lip goes down with the jaw instead of being swallowed by the opening
		float low = sm(0.96, 1.08, r2) * (1.0 - sm(1.35, 1.7, r2)) * sm(0.05, -0.35, g.y) * sm(0.05, 0.3, vjaw) * step(0.03, rp.z);
		c = mix(c, mean_skin * ROW(CAST0).rgb * vec3(0.86, 0.50, 0.50), low * 0.55);
		c *= 1.0 - 0.18 * (1.0 - sm(0.0, 0.5, abs(r2 - 1.05))) * gp * step(0.03, rp.z);          // the lips round it draw taut and a shade deeper
	}
	vec3 al = c * albedo_gain;
	NORMAL_MAP = nm * 0.5 + 0.5; NORMAL_MAP_DEPTH = 1.0;
	// hair is strands, not varnish: a low sun must not glare off the top of a head
	float hair = max(m.a, step(eyes.y + 0.055, rp.y) * (1.0 - m.r)); rough = mix(rough, max(rough, 0.68), hair);
	ALBEDO = al; ROUGHNESS = rough; SPECULAR = mix(mix(0.35, 0.45, m.r), 0.12, hair);
	EMISSION = emit + al * fill_light;
	if (OUTPUT_IS_SRGB) { ALBEDO = to_srgb(ALBEDO); EMISSION = to_srgb(EMISSION); }
}
