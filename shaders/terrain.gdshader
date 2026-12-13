shader_type spatial;
render_mode diffuse_burley, specular_schlick_ggx;

// Terrain pulau: tekstur PBR asli (pasir/rumput/batu Poly Haven CC0)
// dicampur menurut ketinggian & kemiringan dari vertex color.
uniform sampler2D sand_tex : source_color, filter_linear_mipmap, repeat_enable;
uniform sampler2D grass_tex : source_color, filter_linear_mipmap, repeat_enable;
uniform sampler2D rock_tex : source_color, filter_linear_mipmap, repeat_enable;
uniform sampler2D sand_nor : hint_normal, filter_linear_mipmap, repeat_enable;
uniform sampler2D grass_nor : hint_normal, filter_linear_mipmap, repeat_enable;
uniform sampler2D rock_nor : hint_normal, filter_linear_mipmap, repeat_enable;

varying vec3 wp;
varying vec3 blend;

void vertex() {
	wp = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	blend = COLOR.rgb;
}

void fragment() {
	vec2 uv = wp.xz * 0.045;
	vec3 sand = texture(sand_tex, uv).rgb;
	vec3 grass = texture(grass_tex, uv * 1.3).rgb * vec3(0.55, 1.05, 0.5);
	vec3 rock = texture(rock_tex, wp.xz * 0.03 + wp.yy * 0.02).rgb;
	vec3 b = blend / max(blend.r + blend.g + blend.b, 0.001);
	ALBEDO = sand * b.r + grass * b.g + rock * b.b;
	vec3 n = texture(sand_nor, uv).rgb * b.r
		+ texture(grass_nor, uv * 1.3).rgb * b.g
		+ texture(rock_nor, wp.xz * 0.03).rgb * b.b;
	NORMAL_MAP = n;
	NORMAL_MAP_DEPTH = 0.7;
	ROUGHNESS = 0.94;
	SPECULAR = 0.25;
}
