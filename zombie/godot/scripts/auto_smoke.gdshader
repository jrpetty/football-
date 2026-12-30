shader_type spatial;
// A billow of smoke, lit as if it were round: rg of the picture = which way it faces, a = cover.
render_mode unshaded, blend_mix, depth_draw_never, cull_disabled, shadows_disabled;
uniform sampler2D tex : filter_linear_mipmap, repeat_disable;
uniform vec4 tone : source_color = vec4(0.3, 0.3, 0.3, 1.0);
uniform float day = 1.0;
varying float turn;
void vertex() {
	float s = length(MODEL_MATRIX[0].xyz); turn = INSTANCE_CUSTOM.x;
	float c = cos(turn); float n = sin(turn);
	VERTEX = vec3(vec2(VERTEX.x * c - VERTEX.y * n, VERTEX.x * n + VERTEX.y * c) * s, 0.0);
	MODELVIEW_MATRIX = VIEW_MATRIX * mat4(INV_VIEW_MATRIX[0], INV_VIEW_MATRIX[1], INV_VIEW_MATRIX[2], MODEL_MATRIX[3]);
}
void fragment() {
	vec4 t = texture(tex, UV);
	vec2 n = (t.rg - 0.5) * 2.0;
	float c = cos(turn); float s = sin(turn);
	n = vec2(n.x * c - n.y * s, n.x * s + n.y * c);
	float lit = clamp(0.62 + n.y * 0.5 + n.x * 0.12, 0.1, 1.2);
	ALBEDO = tone.rgb * mix(vec3(0.10, 0.11, 0.14), vec3(1.0, 0.98, 0.95), day) * lit * 1.35;
	ALPHA = t.a * COLOR.a;
}
