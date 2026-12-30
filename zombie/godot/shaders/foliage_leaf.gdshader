// foliage.gdshader for plants that turn and drop their leaves.
shader_type spatial;
render_mode cull_disabled, world_vertex_coords, alpha_to_coverage;
#define DECIDUOUS
#include "res://shaders/foliage_frag.gdshaderinc"
