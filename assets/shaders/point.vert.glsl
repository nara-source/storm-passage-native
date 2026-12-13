#version 300 es
layout(location = 0) in vec4 aSeed;
uniform mat4 uViewProj;
uniform vec3 uCamPos, uOrigin;
uniform float uTime, uMode, uStrength, uPixelRatio;
out float vAlpha;
out float vSeed;
void main() {
  vec3 pos;
  float size;
  if (uMode < .5) {
    // Hujan: kotak 64x32x64 mengelilingi kamera, jatuh + angin.
    vec3 box = vec3(64., 32., 64.);
    vec3 p = aSeed.xyz * box;
    p.y = mod(p.y - uTime * (17. + aSeed.w * 7.), box.y);
    p.x = mod(p.x + uTime * 6.5, box.x);
    p.z = mod(p.z + uTime * 2.5, box.z);
    pos = uCamPos + p - box * .5;
    pos.y = uCamPos.y + p.y - 10.;
    float d = length(pos - uCamPos);
    size = clamp(90. / max(d, 1.), 3., 26.) * uPixelRatio;
    vAlpha = .34 * smoothstep(34., 12., d);
  } else {
    // Spray haluan: partikel terlontar lalu jatuh.
    float age = fract(uTime * (0.9 + aSeed.w * .8) + aSeed.x * 7.);
    float ang = aSeed.y * 6.2831;
    vec3 vel = vec3(cos(ang) * (1.5 + aSeed.z * 3.),
                    2.5 + aSeed.z * 4.5,
                    sin(ang) * (1.5 + aSeed.z * 3.));
    pos = uOrigin + vel * age * 1.1;
    pos.y += -4.9 * age * age * 1.2;
    float d = length(pos - uCamPos);
    size = clamp(160. / max(d, 1.), 2., 30.) * uPixelRatio * (0.5 + age);
    vAlpha = uStrength * (1. - age) * .55;
  }
  vSeed = aSeed.w;
  gl_Position = uViewProj * vec4(pos, 1.);
  gl_PointSize = size;
}
