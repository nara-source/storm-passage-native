#version 300 es
layout(location = 0) in vec2 aPos;
uniform mat4 uInvViewProj;
uniform vec3 uCamPos;
out vec3 vRay;
void main() {
  vec4 world = uInvViewProj * vec4(aPos, 1., 1.);
  vRay = world.xyz / world.w - uCamPos;
  gl_Position = vec4(aPos, 1., 1.);
}
