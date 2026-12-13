#version 300 es
// Spray: mask tekstur spray asli (assets/textures/spray.jpg) seperti src/atmosphere/spindrift.frag.glsl web.
precision highp float;
uniform float uMode;
uniform sampler2D uSpray;
in float vAlpha;
in float vSeed;
out vec4 fragColor;
void main() {
  vec2 p = vec2(gl_PointCoord.x, 1. - gl_PointCoord.y) - .5;
  float a;
  if (uMode < .5) {
    // Hujan: coretan miring angin.
    a = smoothstep(.5, .08, abs(p.x + p.y * .35)) * smoothstep(.5, .2, abs(p.y));
    fragColor = vec4(vec3(.75, .83, .92), a * vAlpha);
  } else {
    // Spray haluan: mask plume dari tekstur spray asli, diputar per partikel.
    float ang = vSeed * 6.2831;
    mat2 rot = mat2(cos(ang), sin(ang), -sin(ang), cos(ang));
    vec2 uv = rot * p + .5;
    float mask = texture(uSpray, uv, -.65).r;
    mask *= .29 + 4.21 * mask;
    a = min(.88, vAlpha * mask * .9 * (1. - smoothstep(.39, .5, length(p))));
    fragColor = vec4(vec3(.82, .88, .95), a);
  }
}
