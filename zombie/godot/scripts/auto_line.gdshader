shader_type spatial;
// Stretches of conveyor and their trestles. INSTANCE_CUSTOM = (when it was laid, speed, -, -). UV2.y marks what turns:
// 1 rollers of a straight, 2 / 3 rollers of a left / right bend.
#include "auto_worn.gdshaderinc"
uniform float now = 0.0;
varying flat int id;
vec3 turned(vec3 p, vec3 ax, float a) { float c = cos(a); float s = sin(a); return p * c + cross(ax, p) * s + ax * dot(ax, p) * (1.0 - c); }
void vertex() {
	id = int(UV2.x + 0.5);
	int k = int(UV2.y + 0.5);
	float a = now * INSTANCE_CUSTOM.y * 25.0;
	if (k == 1) {
		vec3 c = vec3(0.0, -0.04, (floor((VERTEX.z + 1.0) * 5.0) + 0.5) * 0.2 - 1.0);
		vec3 d = VERTEX - c; float x = d.x; d.x = 0.0;
		d = turned(d, vec3(1.0, 0.0, 0.0), a); NORMAL = turned(NORMAL, vec3(1.0, 0.0, 0.0), a); TANGENT = turned(TANGENT, vec3(1.0, 0.0, 0.0), a); BINORMAL = turned(BINORMAL, vec3(1.0, 0.0, 0.0), a);
		VERTEX = c + d + vec3(x, 0.0, 0.0);
	} else if (k > 1) {
		float s = k == 2 ? -1.0 : 1.0;
		vec2 p = vec2(s, 1.0);
		vec2 q = VERTEX.xz - p;
		float g = atan(-q.y, -s * q.x);
		g = (floor(g / 0.19635) + 0.5) * 0.19635;
		vec3 ax = vec3(-s * cos(g), 0.0, -sin(g));
		vec3 c = vec3(p.x, -0.04, p.y) + ax * dot(vec3(q.x, 0.0, q.y), ax);
		float w = -s * a;
		VERTEX = c + turned(VERTEX - c, ax, w); NORMAL = turned(NORMAL, ax, w); TANGENT = turned(TANGENT, ax, w); BINORMAL = turned(BINORMAL, ax, w);
	}
	// new: comes down out of the air and lands with a bounce
	float t = (now - INSTANCE_CUSTOM.x) / 0.32;
	if (t < 0.0) VERTEX *= 0.0;
	else if (t < 1.8) {
		float f = t < 1.0 ? 1.0 - t * t : 0.0;
		float b = t >= 1.0 ? sin((t - 1.0) / 0.8 * 3.1416) * 0.035 : 0.0;
		VERTEX = turned(VERTEX, vec3(0.0, 0.0, 1.0), f * 0.9) + vec3(0.0, f * 1.9 + b, 0.0);
	}
}
void fragment() {
	Worn w = worn(UV, id, COLOR, vec3(1.0));
	ALBEDO = w.col; ROUGHNESS = w.rough; METALLIC = w.metal; NORMAL_MAP = w.nrm; AO = w.ao; AO_LIGHT_AFFECT = 0.25;
}
