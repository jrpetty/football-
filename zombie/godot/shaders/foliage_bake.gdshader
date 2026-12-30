// foliage.gdshader without light or wind: scripts/nature_bake.gd takes the pictures of far-off trees with it.
shader_type spatial;
render_mode cull_disabled, world_vertex_coords, unshaded;
#define BAKE
uniform int bake_mode = 0;
#include "res://shaders/foliage_frag.gdshaderinc"
