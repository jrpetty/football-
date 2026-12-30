// foliage.gdshader for the small plants: they give way where somebody has dug or built.
shader_type spatial;
render_mode cull_disabled, world_vertex_coords, alpha_to_coverage;
#define GROUNDED
#include "res://shaders/foliage_frag.gdshaderinc"
