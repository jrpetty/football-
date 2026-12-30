shader_type spatial;
// A tongue of fire. INSTANCE_CUSTOM.y = how far through its life it is.
render_mode unshaded, blend_add, depth_draw_never, cull_disabled, shadows_disabled;
uniform sampler2D tex : filter_linear_mipmap, repeat_disable;
varying float life;
void vertex() {
	float s = length(MODEL_MATRIX[0].xyz); life = INSTANCE_CUSTOM.y;
	float c = cos(INSTANCE_CUSTOM.x); float n = sin(INSTANCE_CUSTOM.x);
	VERTEX = vec3(vec2(VERTEX.x * c - VERTEX.y * n, VERTEX.x * n + VERTEX.y * c) * s, 0.0);
	MODELVIEW_MATRIX = VIEW_MATRIX * mat4(INV_VIEW_MATRIX[0], INV_VIEW_MATRIX[1], INV_VIEW_MATRIX[2], MODEL_MATRIX[3]);
}
void fragment() {
	float h = clamp(texture(tex, UV).a * 1.7 - life * 0.75, 0.0, 1.0);
	ALBEDO = (vec3(1.5, 0.42, 0.07) * h * h + vec3(0.8, 0.55, 0.2) * pow(h, 5.0)) * (1.0 - life * 0.6); ALPHA = 1.0;
}
