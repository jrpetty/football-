shader_type spatial;
// Overhead wire. NORMAL points out from the middle of the line, UV = (along, sag), UV2 = (when it was strung, radius).
// It is paid out from one end when new, bounces, then hangs; far off it never gets thinner than a pixel, only fainter.
render_mode cull_disabled, shadows_disabled;
uniform float now = 0.0;
varying float fade;
varying float along;
void vertex() {
	float age = now - UV2.x;
	float t = UV.x;
	float hang = 4.0 * t * (1.0 - t);
	vec3 w = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	w.y -= hang * UV.y * 2.2 * exp(-max(age, 0.0) * 2.6) * cos(max(age, 0.0) * 11.0);
	float gust = sin(now * 1.3 + w.x * 0.11 + w.z * 0.07) + 0.5 * sin(now * 2.9 + w.x * 0.23);
	w.xz += vec2(0.05, 0.03) * hang * gust * min(UV.y, 0.8);
	float dist = distance(w, CAMERA_POSITION_WORLD);
	float px = dist * 2.0 / (PROJECTION_MATRIX[1][1] * VIEWPORT_SIZE.y);
	float r = max(UV2.y, px * 0.75);
	fade = clamp(UV2.y / (px * 0.75), 0.0, 1.0);
	along = (t - clamp(age / 0.55, 0.0, 1.0)) * 1.0;
	VERTEX = (VIEW_MATRIX * vec4(w + NORMAL * r, 1.0)).xyz;
	NORMAL = normalize((VIEW_MATRIX * vec4(NORMAL, 0.0)).xyz);
	POSITION = PROJECTION_MATRIX * vec4(VERTEX, 1.0);
}
void fragment() {
	if (along > 0.001) discard;
	ALBEDO = vec3(0.022, 0.021, 0.02);
	ROUGHNESS = 0.8; SPECULAR = 0.12;
	ALPHA = mix(0.72, 1.0, fade);
}
