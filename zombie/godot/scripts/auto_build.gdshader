shader_type spatial;
// The body while its parts are on the move: part_c = where a part's middle is and how big it is, part_o = how far it is
// from its place and how far turned. auto_vis.gd sets both every frame.
#include "auto_worn.gdshaderinc"
uniform vec4 part_c[64];
uniform vec4 part_o[64];
varying flat int id;
vec3 turned(vec3 p, vec3 ax, float a) { float c = cos(a); float s = sin(a); return p * c + cross(ax, p) * s + ax * dot(ax, p) * (1.0 - c); }
void vertex() {
	id = int(UV2.x + 0.5);
	int k = clamp(int(UV2.y + 0.5), 0, 63);
	vec4 c = part_c[k]; vec4 o = part_o[k];
	vec3 ax = normalize(vec3(sin(float(k) * 2.4), 0.35, cos(float(k) * 2.4)));
	VERTEX = c.xyz + turned(VERTEX - c.xyz, ax, o.w) * c.w + o.xyz;
	NORMAL = turned(NORMAL, ax, o.w); TANGENT = turned(TANGENT, ax, o.w); BINORMAL = turned(BINORMAL, ax, o.w);
}
void fragment() {
	Worn w = worn(UV, id, COLOR, vec3(1.0));
	ALBEDO = w.col; ROUGHNESS = w.rough; METALLIC = w.metal; NORMAL_MAP = w.nrm;
	AO = w.ao; AO_LIGHT_AFFECT = 0.25; EMISSION = w.glow;
}
