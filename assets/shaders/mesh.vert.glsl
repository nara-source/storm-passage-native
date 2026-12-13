#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec4 aAlbedo;
layout(location = 3) in float aMetal;
layout(location = 4) in float aLit;
uniform mat4 uMVP, uModel;
out vec3 vTint, vNormal, vWorld, vLocal, vAxis;
out vec3 vFinish;
void main() {
  vTint = aAlbedo.rgb;
  vFinish = vec3(aAlbedo.a, aMetal, aLit * .01);
  vNormal = mat3(uModel) * aNormal;
  vAxis = aNormal;
  vec4 world = uModel * vec4(aPos, 1.);
  vWorld = world.xyz;
  vLocal = aPos;
  gl_Position = uMVP * vec4(aPos, 1.);
}
