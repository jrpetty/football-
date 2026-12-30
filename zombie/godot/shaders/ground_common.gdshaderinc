// What the ground and the grass on it agree on: the height of the land, where things grow, and the colour of a meadow.
uniform sampler2D height_tex : filter_nearest, repeat_disable;
uniform sampler2D splat : filter_linear_mipmap, repeat_disable;             // R road, G dirt, B forest floor, A sand: painted on by players' building
uniform sampler2D ground_mask : filter_linear_mipmap, repeat_disable;       // R grass, G needle litter, B damp, A broad tone
uniform float height_n = 321.0;
uniform float season_dry = 0.35;       // 0 spring .. 1 late autumn
uniform float water_level = -0.8;
uniform vec3 lake = vec3(0.0);         // where it lies: x, z, how far its water can reach (there is lower ground elsewhere, and it is dry)

// 1 under the lake and at its brim, 0 from `band` metres above it
float shore_at(vec2 p, float y, float band) { return (1.0 - smoothstep(0.02, band, y - water_level)) * (1.0 - smoothstep(lake.z, lake.z + 4.0, distance(p, lake.xy))); }

float h_at(vec2 p) {
	vec2 f = clamp((p + 400.0) / 2.5, vec2(0.0), vec2(319.999)); vec2 i = floor(f); vec2 u = f - i;
	float h00 = textureLod(height_tex, (i + 0.5) / height_n, 0.0).r; float h10 = textureLod(height_tex, (i + vec2(1.5, 0.5)) / height_n, 0.0).r;
	float h01 = textureLod(height_tex, (i + vec2(0.5, 1.5)) / height_n, 0.0).r; float h11 = textureLod(height_tex, (i + 1.5) / height_n, 0.0).r;
	if (u.x + u.y < 1.0) { return h00 + (h10 - h00) * u.x + (h01 - h00) * u.y; }
	return h11 + (h01 - h11) * (1.0 - u.x) + (h10 - h11) * (1.0 - u.y);
}

// where on the painted maps a place lies: nudged about a little, for nothing out here ends along a ruler
vec2 map_uv(vec2 p) {
	vec2 w = vec2(vnoise(p * 0.75 + 41.0), vnoise(p * 0.75 + 87.0)) - 0.5 + (vec2(vnoise(p * 2.9 + 13.0), vnoise(p * 2.9 + 59.0)) - 0.5) * 0.45;
	return (p + w * 1.25 + 400.0) / 800.0;
}

// a meadow is never one green: strips where it has dried to straw, damp hollows that stay lush
vec3 meadow(vec2 p, vec4 m) {
	float n = vnoise(p * 0.21) * 0.5 + vnoise(p * 0.067 + 7.3) * 0.5;
	float dry = smoothstep(0.30, 0.85, m.a * 0.55 + n * 0.55 - m.b * 0.25 + season_dry * 0.35);
	return mix(vec3(0.80, 0.98, 0.80), vec3(1.42, 1.14, 0.80), dry) * mix(0.86, 1.12, vnoise(p * 0.5 + 3.1));
}
