#version 300 es
// Finish kapal: tekstur baja asli (assets/textures/metal.jpg) disampling seperti src/boat/finish.glsl web.
// @include common.glsl
uniform sampler2D uSteel;
uniform float uInterior;
in vec3 vTint, vNormal, vWorld, vLocal, vAxis;
in vec3 vFinish;
out vec4 fragColor;
float searchlight(vec3 pos) {
  vec3 delta = pos - uSearch;
  float t = dot(delta, uForward);
  if (t < .02 || t > 44.) return 0.;
  vec3 radial = delta - uForward * t;
  float q = dot(radial, radial) / sq(.235 + t * .187);
  return (exp(-q * 1.36) + .084 * exp(-q * .177))
       * (1. - smoothstep(23., 44., t)) / (1. + .0095 * t * t);
}
void main() {
  vec3 n = normalize(vNormal);
  vec3 view = normalize(uCamPos - vWorld);
  float metal = vFinish.y;
  float lit = vFinish.z;
  // Tekstur baja asli disampling persis pola finish.glsl web:
  // patina/bead/drips/streak/pool dari metal.jpg menurut sumbu permukaan.
  vec3 axis = abs(normalize(vAxis));
  vec2 uv = axis.x > axis.z ? vLocal.zy : vLocal.xy;
  if (axis.y > .67) uv = vLocal.xz;
  float patina = texture(uSteel, uv * .355).r;
  float bead = texture(uSteel, uv * 1.33).r;
  float weathering = sat((.69 - patina) * 6. + (.64 - bead) * 1.6);
  float drips = texture(uSteel, uv * vec2(.68, .272)).r;
  float run = smoothstep(.51, .74, drips);
  float streak = texture(uSteel, uv * vec2(1.131, .124)).r;
  float chips = smoothstep(.678, .729, patina - .37 * (drips - .65));
  float rust = (1. - smoothstep(.575, .631, streak)) * (1. - axis.y);
  float paint = (1. - smoothstep(.34, .64, metal)) * (1. - axis.y);
  float plate = step(.86, axis.y) * smoothstep(.94, 1.21, vLocal.y)
              * (1. - smoothstep(1.62, 2.3, vLocal.y));
  float pool = texture(uSteel, uv * vec2(.113, .14) + .273).r;
  float pooled = smoothstep(.614, .673, pool * .46 + patina * .54
                 + .31 * (bead - .64)) * plate;
  float rough = clamp(vFinish.x * .77 + weathering * .2 + (bead - .62) * .43,
                      .145, .91);
  rough = mix(rough, .19, pooled);
  vec3 base = vTint * (.39 + patina * 1.12) * (.71 + .31 * run)
            * (1. - weathering * .75);
  base += vec3(.093, .051, .022) * smoothstep(.58, 1., weathering)
        * (.38 + .45 * metal);
  base *= 1. - .55 * pooled;
  base = mix(base, vec3(.245, .237, .183) * (.51 + patina), .64 * paint * chips);
  base = mix(base, vec3(.126, .041, .012), paint * rust * .712);
  base += vec3(.11, .157, .182) * smoothstep(.658, .713, drips) * paint;
  vec3 diff = base * (1. - metal * .72);
  vec3 f0 = mix(vec3(.045), base * .8, metal);
  float ambient = .22 + .78 * sat(n.y * .52 + .52);
  ambient = mix(ambient, .85, uInterior * .55);
  float edge = fifth(1. - sat(dot(n, view)));
  vec3 reflectRay = reflect(-view, n);
  vec3 env = vec3(.014, .024, .043)
           + smoothstep(-.23, .55, reflectRay.y) * vec3(.11, .16, .21);
  env += glint(reflectRay, uLight, 10.) * vec3(.4, .5, .64);
  vec3 spec = vec3(0.);
  vec3 hSky = normalize(uLight + view);
  float shininess = mix(90., 7., rough);
  spec += vec3(.84, 1., 1.33) * pow(sat(dot(n, hSky)), shininess)
        * sat(dot(n, uLight));
  vec3 color = diff * vec3(.272, .361, .494) * ambient * 1.6;
  color += diff * vec3(.5, .58, .72) * sat(dot(n, uLight)) * .55;
  color += env * mix(f0, vec3(.85), edge) * (1. - rough * .45);
  color += spec * mix(f0, vec3(1.), edge) * (1. - rough * .55);
  vec3 hFlash = normalize(uBolt + view);
  color += uFlash * whiteFlash * (diff * ambient * .8
        + pow(sat(dot(n, hFlash)), shininess) * sat(dot(n, uBolt)) * 1.6
        + env * .3);
  float beam = searchlight(vWorld);
  if (beam > .001 && uInterior < .5) {
    vec3 toLamp = normalize(uSearch - vWorld);
    vec3 hBeam = normalize(toLamp + view);
    color += searchColor * beam * (diff * 1.9
          + pow(sat(dot(n, hBeam)), shininess) * sat(dot(n, toLamp)) * 1.4);
  }
  // Cahaya hangat interior: konsol terbaca jelas di POV nakhoda.
  color += uInterior * diff * vec3(.55, .38, .22) * ambient;
  if (lit < -.001) {
    // Kaca basah: tetesan dari tekstur baja yang sama (finish.glsl web).
    float drops = texture(uSteel, uv * vec2(.73, .92)
                          + vec2(0., uTime * .022), -.83).r;
    color *= .45 + .35 * drops;
    color += vec3(1., .383, .067) * pow(-lit, 1.6) * (1. - edge) * 1.1;
    color += env * (.2 + edge * .65);
  }
  color += max(0., lit) * vTint;
  float dist = length(uCamPos - vWorld);
  color = air(color, -view, dist * (1. - uInterior * .92));
  fragColor = vec4(tonemap(color * 1.35), 1.);
}
