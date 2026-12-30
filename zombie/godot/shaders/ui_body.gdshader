shader_type canvas_item;
// The figure of the health window: a cast of a person, each part washed with the colour of the state it is in.
uniform sampler2D mask_a : filter_linear; // head, torso, left arm
uniform sampler2D mask_b : filter_linear; // right arm, left leg, right leg
uniform vec4 part[6];                     // rgb = colour, a = how strongly
uniform float glow[6];                    // 0..1 the part under the pointer
void fragment() {
	vec4 c = texture(TEXTURE, UV);
	vec3 a = texture(mask_a, UV).rgb, b = texture(mask_b, UV).rgb;
	float w[6] = {a.r, a.g, a.b, b.r, b.g, b.b};
	vec3 tint = vec3(0.0); float amt = 0.0, sum = 0.0, lit = 0.0;
	for (int i = 0; i < 6; i++) { float k = pow(w[i], 2.2); tint += part[i].rgb * k; amt += part[i].a * k; lit += glow[i] * k; sum += k; }
	sum = max(sum, 0.001); tint /= sum; amt /= sum; lit /= sum;
	float l = dot(c.rgb, vec3(0.3, 0.59, 0.11)); l = smoothstep(0.02, 1.05, l);
	vec3 cast = mix(vec3(0.030, 0.034, 0.032), vec3(0.62, 0.61, 0.56), l * l * 0.85 + l * 0.12);
	vec3 wash = mix(tint * 0.10, tint * 1.05, l);
	COLOR = vec4(mix(cast, wash, clamp(amt, 0.0, 1.0)) * (1.0 + lit * 0.35), c.a);
}
