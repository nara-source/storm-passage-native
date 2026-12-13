// Storm Passage — bagian bersama shader, diadaptasi dari src/render/common.glsl web (MIT, Heldeneye).
precision highp float;
uniform float uTime, uFlash, uStorm;
uniform vec3 uLight, uBolt, uCamPos;
uniform vec3 uSearch, uForward;
const vec3 whiteFlash = vec3(.69, .82, 1.);
const vec3 searchColor = vec3(1., .576, .235);
const vec3 incandescent = vec3(1., .316, .041);
float sat(float x) { return clamp(x, 0., 1.); }
float sq(float x) { return x * x; }
float fifth(float x) { return x * x * x * x * x; }
float glint(vec3 ray, vec3 source, float width) {
  vec3 d = ray - source;
  return exp(-dot(d, d) * width);
}
float lightPath(vec3 ray, vec3 source) {
  return max(0., dot(normalize(ray.xz + vec2(.0001)), normalize(source.xz)));
}
vec3 mist(vec3 ray) {
  float cloud = pow(lightPath(ray, uLight), 12.);
  return vec3(.036, .06, .096) + cloud * vec3(.089, .117, .158)
       + uFlash * whiteFlash * (.054 + pow(lightPath(ray, uBolt), 50.) * .189);
}
// Kabut sorot lampu kapal (beamMist dari common.glsl web; cameraPosition -> uCamPos).
vec3 beamMist(vec3 ray, float distanceToSurface) {
  vec3 origin = uCamPos - uSearch;
  float b = dot(ray, uForward);
  float f = dot(origin, uForward);
  float r = dot(origin, ray);
  float denom = max(.001, 1. - b * b);
  float axial = clamp((f - b * r) / denom, 0., 34.);
  float t = axial * b - r;
  float radius = .19 + axial * .17;
  float span = min(7., radius * inversesqrt(denom));
  if (t < -span || t > distanceToSurface + span) return vec3(0.);
  vec3 delta = origin + ray * t - uForward * axial;
  float column = exp(-1.18 * dot(delta, delta) / (radius * radius));
  float fraction = smoothstep(-span, span, distanceToSurface - t)
                 - smoothstep(-span, span, -t);
  float energy = .0075 * span * fraction * (1. + 2.8 * pow(sat(-b), 8.));
  return searchColor * (column * energy * (1. - smoothstep(16., 34., axial))
                        / (1. + .006 * axial * axial));
}
vec3 air(vec3 color, vec3 ray, float d) {
  return mix(color, mist(ray),
             1. - exp(-max(0., d - 13.) * (.0026 + .001 * uStorm)))
       + beamMist(ray, d);
}
vec3 tonemap(vec3 c) {
  c = max(c, vec3(0.));
  c = c * (2.51 * c + .03) / (c * (2.43 * c + .59) + .14);
  return pow(clamp(c, 0., 1.), vec3(.82));
}
float hash12(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * .1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}
