shader_type spatial;
// Glass, clear plastic and liquids of the items: almost nothing face on, colour and light at the rim, highlights at full strength.
render_mode blend_premul_alpha, cull_disabled, depth_draw_opaque, specular_schlick_ggx;
uniform vec3 tint = vec3(0.7, 0.8, 0.8);
uniform float body = 0.06;
uniform float rim = 0.6;
uniform float rough = 0.05;
uniform float glow = 0.0;
uniform float spec = 0.5;	// low for a liquid: its wall touches the glass and does not mirror a second time
void fragment() {
	float f = pow(1.0 - clamp(abs(dot(NORMAL, VIEW)), 0.0, 1.0), 2.4);
	float a = mix(body, rim, f);
	ALBEDO = tint * mix(1.0, 0.72, f) * a;		// premultiplied here, so that the highlights keep their full strength
	ROUGHNESS = rough; METALLIC = 0.0; SPECULAR = FRONT_FACING ? spec : 0.0;	// the far wall would only add haze
	EMISSION = tint * glow * a;
	ALPHA = a;
}
