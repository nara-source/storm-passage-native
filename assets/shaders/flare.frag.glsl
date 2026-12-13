#version 300 es
precision highp float;
uniform vec3 uColor;
uniform float uOpacity;
in vec2 vUv;
out vec4 fragColor;
void main() {
  float d = length(vUv);
  float core = exp(-d * d * 9.);
  float halo = exp(-d * d * 2.2) * .45;
  float a = (core + halo) * uOpacity;
  fragColor = vec4(uColor * a, a);
}
