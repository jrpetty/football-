// What a tree's shadow is drawn with: the same shape and wind, no surface.
shader_type spatial;
render_mode cull_disabled, world_vertex_coords;
#define SHADOW
#include "res://shaders/foliage.gdshaderinc"

void fragment() {
	ALPHA = v_c.a > 0.5 ? texture(card_a, UV).a * 1.25 : 1.0;
	ALPHA_SCISSOR_THRESHOLD = 0.5;
	ALBEDO = vec3(0.05);
}
