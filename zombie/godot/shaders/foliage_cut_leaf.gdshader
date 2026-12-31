// A leafy tree that has been cut through. See foliage_cut.gdshader.
shader_type spatial;
render_mode cull_disabled, world_vertex_coords, alpha_to_coverage;
#define DECIDUOUS
#define CUT
#include "res://shaders/foliage_frag.gdshaderinc"
