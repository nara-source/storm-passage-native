shader_type spatial;
render_mode diffuse_burley, specular_schlick_ggx;

// Laut Kepulauan Arus: gelombang Gerstner ringan + busa puncak + fresnel.
// Amplitudo diatur cuaca (uniform wave_amp), warna diatur waktu hari.
uniform float wave_amp : hint_range(0.0, 3.0) = 0.55;
uniform vec3 deep_color : source_color = vec3(0.015, 0.16, 0.30);
uniform vec3 shallow_color : source_color = vec3(0.10, 0.45, 0.55);
uniform vec3 foam_color : source_color = vec3(0.92, 0.97, 0.98);

varying float crest;
varying vec3 world_pos;

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float noise(vec2 p) {
	vec2 i = floor(p); vec2 f = fract(p);
	f = f * f * (3.0 - 2.0 * f);
	return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x),
		mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

void vertex() {
	vec3 wp = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	float t = TIME;
	float h = sin(wp.x * 0.055 + t * 1.15) * 0.55
		+ sin(wp.z * 0.043 - t * 0.9 + wp.x * 0.02) * 0.45
		+ sin((wp.x + wp.z) * 0.11 + t * 1.7) * 0.22;
	VERTEX.y += h * wave_amp;
	crest = h;
	world_pos = wp;
	// Normal analitik kasar agar kilau matahari bergerak
	float dx = cos(wp.x * 0.055 + t * 1.15) * 0.030 + cos((wp.x + wp.z) * 0.11 + t * 1.7) * 0.024;
	float dz = cos(wp.z * 0.043 - t * 0.9 + wp.x * 0.02) * 0.019 + cos((wp.x + wp.z) * 0.11 + t * 1.7) * 0.024;
	NORMAL = normalize(vec3(-dx * wave_amp * 6.0, 1.0, -dz * wave_amp * 6.0));
}

void fragment() {
	float n = noise(world_pos.xz * 0.35 + TIME * 0.55) * 0.6
		+ noise(world_pos.xz * 1.4 - TIME * 0.8) * 0.4;
	vec3 col = mix(deep_color, shallow_color, clamp(crest * 0.45 + 0.45 + n * 0.25, 0.0, 1.0));
	float foam = smoothstep(0.86, 1.12, crest + n * 0.35) * clamp(wave_amp, 0.25, 1.4);
	col = mix(col, foam_color, clamp(foam, 0.0, 0.85));
	float fres = pow(1.0 - clamp(dot(NORMAL, VIEW), 0.0, 1.0), 3.0);
	ALBEDO = col;
	ROUGHNESS = mix(0.16, 0.55, foam);
	SPECULAR = 0.75;
	EMISSION = shallow_color * fres * 0.10;
}
