#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uViewProj;
uniform sampler2D uSw, uCh, uRi;
uniform vec3 uCamPos;
uniform vec2 uCamRight;
uniform vec4 uWave, uRidge;
uniform vec3 uHull;
uniform vec4 uAxis;
out vec3 vWorld;
out vec2 vXZ;
out float vWhite, vChopH;
out vec4 vRogue;
const float SPAN0 = 318., SPAN1 = 43.7, SPAN2 = 5.97;
float rogueH(vec2 point) {
  vRogue = vec4(0.);
  if (uRidge.y <= 0.) return 0.;
  vec2 n = uWave.zw, across = vec2(-n.y, n.x);
  vec2 p = point - uWave.xy;
  float s = dot(p, across);
  float t = uRidge.z;
  vec4 a = vec4(.018 * s + .4 * t, .063 * s - t, .025 * s - .55 * t, .088 * s + t);
  vec4 f = sin(a), g = cos(a);
  float d = dot(p, n) - uRidge.x + 12. * f.x + 3.6 * f.y;
  float bend = .216 * g.x + .2268 * g.y;
  float ridge = .96 + .092 * f.z + .029 * f.w;
  float width = d < 0. ? 78. : 136.;
  vec3 pos = vec3(d, d + 129., d - 212.);
  vec3 inv = 1. / vec3(width, 59., 87.);
  vec3 w = exp(-pos * pos * inv * inv) * uRidge.y;
  vec3 terms = w * vec3(ridge, -.122, -.054);
  float slope = -2. * dot(terms, pos * inv * inv);
  float crossSlope = slope * bend + w.x * (.0023 * g.z + .002552 * g.w);
  vRogue = vec4(-n * slope - across * crossSlope, terms.x, d);
  return dot(terms, vec3(1.));
}
vec4 displace(sampler2D field, vec2 uv) {
  return texture(field, uv + .5 / 128.);
}
vec4 swell(vec2 uv) {
  vec2 grid = uv * 128.;
  vec2 t = fract(grid), s = 1. - t;
  vec2 a = s * s * s / 6., d = t * t * t / 6.;
  vec2 b = (4. - 6. * t * t + 3. * t * t * t) / 6.;
  vec2 w = a + b;
  vec2 first = (floor(grid) - a / w + .5) / 128.;
  vec2 last = (floor(grid) + d / (1. - w) + 1.5) / 128.;
  vec4 lo = mix(texture(uSw, vec2(last.x, first.y)), texture(uSw, first), w.x);
  vec4 hi = mix(texture(uSw, last), texture(uSw, vec2(first.x, last.y)), w.x);
  return mix(hi, lo, w.y);
}
void main() {
  vec2 right = uCamRight;
  vec2 p = uCamPos.xz + mat2(right, vec2(-right.y, right.x)) * aPos.xz;
  float dist = length(aPos.xz);
  vec4 large = swell(p / SPAN0);
  vec2 q = p + large.yz;
  vec4 chop = displace(uCh, q / SPAN1) * (1. - smoothstep(68., 270., dist));
  vec2 fine = q + chop.yz;
  vec4 rip = displace(uRi, fine / SPAN2) * (1. - smoothstep(5., 33., dist));
  vec3 world = vec3(p.x, 0., p.y)
      + vec3(large.y, large.x, large.z)
      + vec3(chop.y, chop.x, chop.z)
      + vec3(rip.y, rip.x, rip.z);
  vec2 off = world.xz - uHull.xz;
  vec2 local = vec2(dot(off, uAxis.xy), dot(off, vec2(-uAxis.y, uAxis.x)));
  float speed = smoothstep(0., 9., abs(uAxis.z));
  float ridge = abs(local.x) - (2.0 - smoothstep(2., 6.65, -local.y) * 2.);
  float bow = exp(-pow((local.y + 3.45) * .35, 2.) - pow((ridge - .26) * 1.57, 2.));
  float recess = (1. - smoothstep(-.4, .19, ridge))
               * (1. - smoothstep(6., 6.65, abs(local.y)));
  world.y += bow * .39 * speed - recess * .1 + rogueH(world.xz);
  vWorld = world;
  vXZ = p;
  vWhite = large.w * .9 + chop.w * .7;
  vChopH = chop.x;
  gl_Position = uViewProj * vec4(world, 1.);
}
