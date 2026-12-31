// A tree that has been cut through: only what is above the cut (the part that falls) or below it (the stump), with the
// wood showing where it broke. See foliage.gdshaderinc.
shader_type spatial;
render_mode cull_disabled, world_vertex_coords, alpha_to_coverage;
#define CUT
#include "res://shaders/foliage_frag.gdshaderinc"
