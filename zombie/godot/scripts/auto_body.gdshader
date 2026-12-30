shader_type spatial;
#include "auto_worn.gdshaderinc"
varying flat int id;
void vertex() { id = int(UV2.x + 0.5); }
void fragment() {
	Worn w = worn(UV, id, COLOR, vec3(1.0));
	ALBEDO = w.col; ROUGHNESS = w.rough; METALLIC = w.metal; NORMAL_MAP = w.nrm; NORMAL_MAP_DEPTH = 1.0;
	AO = w.ao; AO_LIGHT_AFFECT = 0.25; EMISSION = w.glow;
}
