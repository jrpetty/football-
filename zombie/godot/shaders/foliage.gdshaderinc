// Trees, saplings and bushes: trunk and limbs in tiling bark, foliage on cards baked from scanned branches.
// Vertex colour: r openness, g how far out on its limb, b a number per limb, a 1 = leaf card / 0 = wood. UV2: x moss.
#include "res://shaders/nature_common.gdshaderinc"

uniform sampler2D card_a : source_color, filter_linear_mipmap_anisotropic, repeat_disable;
uniform sampler2D card_n : hint_default_white, filter_linear_mipmap, repeat_disable;
uniform sampler2D bark_a : source_color, filter_linear_mipmap_anisotropic, repeat_enable;      // rgb, a height
uniform sampler2D bark_n : filter_linear_mipmap_anisotropic, repeat_enable;                    // normal x y, roughness, openness
uniform vec3 leaf_tint = vec3(1.0);
uniform vec3 bark_tint = vec3(1.0);
uniform vec3 through = vec3(0.35, 0.45, 0.12);  // light that comes through a leaf
uniform float bark_depth = 1.0;
uniform float tall = 20.0;                      // height at which the trunk bends one unit of wind
uniform vec2 lod_in = vec2(-2.0, -1.0);         // comes in between these distances
uniform vec2 lod_out = vec2(100000.0, 100001.0);// and goes between these
uniform float autumn = 0.0;
uniform float bare = 0.0;

#if defined(GROUNDED)
uniform sampler2D splat : filter_linear_mipmap, repeat_disable;
uniform sampler2D splat0 : filter_linear_mipmap, repeat_disable;      // before anybody built here
#endif

#if defined(CUT)
uniform vec2 root = vec2(0.0);                  // where it grew: it keeps its looks wherever it ends up
uniform float cut_at = 0.5;                     // metres up the trunk
uniform float part = 1.0;                       // 1 what is above the cut, -1 what is below
varying float v_h;
varying flat vec3 v_axis;
varying flat vec3 v_side;
varying flat vec3 v_mid;                        // the middle of the cut
#endif

varying vec4 v_c;
varying float v_moss;
varying flat vec4 v_id;       // two numbers per plant, fade in, fade out
varying vec3 v_w;

void vertex() {
	vec3 org = MODEL_MATRIX[3].xyz;
	float d = distance(MAIN_CAM_INV_VIEW_MATRIX[3].xyz, org);
#if defined(CUT)
	v_axis = normalize(MODEL_MATRIX[1].xyz); v_side = normalize(MODEL_MATRIX[0].xyz); v_mid = org + v_axis * cut_at; v_h = dot(VERTEX - org, v_axis);
#endif
#if defined(CUT)
	v_id = vec4(hash22(root * 3.7), smoothstep(lod_in.x, lod_in.y, d), smoothstep(lod_out.x, lod_out.y, d));
#else
	v_id = vec4(hash22(org.xz * 3.7), smoothstep(lod_in.x, lod_in.y, d), smoothstep(lod_out.x, lod_out.y, d));
#endif
#if defined(GROUNDED)
	vec2 suv = (org.xz + 400.0) / 800.0;
	if (textureLod(splat, suv, 0.0).g > textureLod(splat0, suv, 0.0).g + 0.25) { v_id.w = 1.0; }
#endif
#if !defined(BAKE) && !defined(SHADOW)
	if (v_id.z <= 0.0 || v_id.w >= 1.0) {
		VERTEX = vec3(0.0, -9999.0, 0.0);
	} else
#endif
	{
#if !defined(BAKE)
		float h = VERTEX.y - org.y;
		vec3 w = wind_at(org.xz);
		float k = max(h, 0.0) / tall; k = k * k;
		float ph = v_id.x * 6.283;
		float t = TIME;
		vec2 push = w.xy * (1.0 + 0.35 * sin(t * 1.15 + ph) + 0.15 * sin(t * 2.3 + ph * 2.0)) * k;
		vec3 off = vec3(push.x, -dot(push, push) * 0.12, push.y) * 1.15;
		// limbs bob, each in its own time; leaves shiver
		float g = COLOR.g; float lp = COLOR.b * 6.283 + ph;
		float gust = 0.25 + w.z;
		float s = wind * 0.75 + 0.06;
		off.y += (sin(t * 1.5 + lp) * 0.10 + sin(t * 2.9 + lp * 1.7) * 0.045) * g * g * s * gust;
		off.xz += vec2(sin(t * 1.9 + lp * 1.3), cos(t * 1.6 + lp)) * 0.075 * g * g * s * gust + w.xy * g * g * 0.22;
		off += (vec3(sin(t * 7.1 + VERTEX.x * 5.0 + lp), sin(t * 8.3 + VERTEX.y * 6.0), cos(t * 6.7 + VERTEX.z * 5.0)) * 0.011) * COLOR.a * g * s * (0.4 + gust);
		VERTEX += off;
#endif
	}
#if defined(BAKE)
	v_id = vec4(0.5, 0.5, 1.0, 0.0);
#endif
	v_c = COLOR; v_moss = UV2.x;
	v_w = VERTEX;
}

// a normal map without stored tangents: the frame comes from how the picture lies on the surface
void frame_of(vec3 p, vec2 uv, out vec3 T, out vec3 B) {
	vec3 px = dFdx(p); vec3 py = dFdy(p); vec2 ux = dFdx(uv); vec2 uy = dFdy(uv);
	float det = ux.x * uy.y - ux.y * uy.x; float s = det < 0.0 ? -1.0 : 1.0;
	T = normalize((px * uy.y - py * ux.y) * s + 1e-7);
	B = -normalize((py * ux.x - px * uy.x) * s + 1e-7);      // up the picture
}
