#version 300 es
layout(location = 0) in vec2 aCorner;
uniform mat4 uViewProj;
uniform vec3 uCenter, uRight, uUp;
uniform float uScale;
out vec2 vUv;
void main() {
  vUv = aCorner;
  vec3 world = uCenter + (uRight * aCorner.x + uUp * aCorner.y) * uScale;
  gl_Position = uViewProj * vec4(world, 1.);
}
