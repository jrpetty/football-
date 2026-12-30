// eyelids: two curved edges that meet, soft and a little red where the light comes through them
shader_type canvas_item;
uniform float open = 0.0;
uniform float aspect = 1.78;

void fragment() {
	float o = pow(clamp(open, 0.0, 1.0), 0.85);
	float x = UV.x * 2.0 - 1.0;
	float bow = 0.30 * o * (1.0 - pow(abs(x), 2.2));
	float edge = 0.55 * o + bow;                       // half the gap, in screen heights
	float d = abs(UV.y - 0.52) - edge;                 // below 0: open
	float soft = 0.02 + 0.20 * smoothstep(0.0, 0.5, o);
	float a = smoothstep(-soft, 0.0, d);
	a = max(a, 1.0 - smoothstep(0.0, 0.03, o));
	a *= 1.0 - smoothstep(0.93, 1.0, o);
	// lashes blur the rest of the view a shade darker until the eyes are wide
	a = max(a, (1.0 - smoothstep(0.35, 1.0, o)) * 0.35);
	COLOR = vec4(vec3(0.030, 0.008, 0.006) * (1.0 - a) * 2.0 + vec3(0.004, 0.002, 0.002), a);
}
