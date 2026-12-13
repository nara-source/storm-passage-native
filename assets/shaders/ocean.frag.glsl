#version 300 es
// Busa laut: tekstur foam asli (assets/textures/foam.jpg) disampling seperti src/ocean/surface.frag.glsl web.
// @include common.glsl
uniform sampler2D uSw, uCh, uRi, uFoam;
uniform vec3 uHull;
uniform vec4 uAxis, uWave;
in vec3 vWorld;
in vec2 vXZ;
in float vWhite, vChopH;
in vec4 vRogue;
out vec4 fragColor;
const float SPAN0 = 318., SPAN1 = 43.7, SPAN2 = 5.97;
vec3 reflectedSky(vec3 r) {
  float t = max(.0, r.y);
  float h = smoothstep(-.16, .13, r.y);
  float s = lightPath(r, uLight);
  float front = pow(s, 18.);
  float bolt = pow(lightPath(r, uBolt), 60.);
  vec3 base = vec3(.026, .052, .094) + vec3(.139, .179, .228) * exp(-t * 6.);
  base += vec3(.24, .32, .44) * front * exp(-abs(t - .18) * 3.4);
  base += vec3(.44, .58, .74) * glint(r, uLight, 58.);
  base += whiteFlash * uFlash * (.094 + bolt * .74 + glint(r, uBolt, 126.) * 2.1);
  vec3 bounce = vec3(.0085, .025, .039) + vec3(.024, .031, .041) * front;
  return mix(bounce * (1. + uFlash * .8), base, h);
}
float heightAt(vec2 xz) {
  return texture(uSw, xz / SPAN0 + .5 / 128.).x
       + texture(uCh, xz / SPAN1 + .5 / 128.).x;
}
void main() {
  vec3 toEye = uCamPos - vWorld;
  float dist = length(toEye);
  vec3 eye = toEye / dist;
  float e = clamp(dist * .012, .6, 6.);
  float hx = heightAt(vXZ + vec2(e, 0.)) - heightAt(vXZ - vec2(e, 0.));
  float hz = heightAt(vXZ + vec2(0., e)) - heightAt(vXZ - vec2(0., e));
  vec2 slope = vec2(-hx, -hz) / (2. * e);
  float ripH = texture(uRi, vWorld.xz / SPAN2 + uTime * vec2(.01, .006)).x;
  slope += vec2(ripH) * .35;
  slope += vRogue.xy;
  vec3 normal = normalize(vec3(slope.x, 1., slope.y));
  float noV = sat(dot(normal, eye));
  vec3 refl = reflect(-eye, normal);
  float top = smoothstep(-2.8, 4.3, vWorld.y);
  float curl = smoothstep(.34, .89, vWhite);
  float shadow = sat(.4 + .6 * top);
  float back = pow(sat(dot(-eye, normalize(uLight + vec3(0., -.15, 0.)))), 5.);
  float sun = glint(refl, uLight, 305.) * 3.8 + glint(refl, uLight, 1180.) * 7.;
  float strike = glint(refl, uBolt, 420.) * 14. * uFlash;
  vec3 scatter = vec3(.0021, .009, .017) + vec3(.002, .018, .024) * top;
  scatter += vec3(.001, .071, .068) * (curl * (.39 + .61 * top) + .22 * top)
           * (.47 + 1.5 * back);
  scatter *= (.42 + .69 * shadow) * (1. + uFlash * (.72 + 2.15 * curl));
  float fresnel = .023 + .92 * fifth(1. - noV);
  vec3 mirror = reflectedSky(refl);
  vec3 water = mix(scatter, mirror, fresnel)
             + whiteFlash * (sun + strike) * (.09 + fresnel);
  // Busa: tekstur foam asli disampling pola surface.frag.glsl web
  // (lace/detail/spume/network), digerakkan arus + waktu.
  vec2 foamUV = vWorld.xz + vec2(.34, -.79) * uTime * .35;
  vec2 streak = vec2(.87 * foamUV.x + .49 * foamUV.y,
                     -.49 * foamUV.x + .87 * foamUV.y);
  float lace = texture(uFoam, streak * vec2(.046, .082)).r;
  float detail = texture(uFoam, vWorld.zx * .182 + vec2(-.2, .08) * uTime).r;
  float spume = texture(uFoam, foamUV.yx * .043).r;
  float network = sat(lace * 1.02 + detail * .28 + spume * .19);
  float foam = sat(smoothstep(.5, 1.05, vWhite + network * .42) * (.35 + .85 * network));
  vec2 off = vWorld.xz - uHull.xz;
  vec2 local = vec2(dot(off, uAxis.xy), dot(off, vec2(-uAxis.y, uAxis.x)));
  float speed = smoothstep(.3, 9., abs(uAxis.z));
  float rim = abs(local.x) - (2.02 - 2. * smoothstep(2., 6.65, -local.y));
  float along = 1. - smoothstep(5.8, 6.9, abs(local.y));
  float churn = exp(-sq((rim - .33) * .84)) * along * (.23 + .77 * speed);
  float shipShadow = (1. - smoothstep(0., 2.3, rim))
                   * (1. - smoothstep(5.8, 8.5, abs(local.y)));
  float stream = texture(uFoam, vec2(foamUV.x * .124, foamUV.y * .064)).r;
  foam = max(foam, sat(churn * (.19 + 1.24 * stream + .48 * network)));
  float wall = smoothstep(5., 58., vRogue.z) * (1. - smoothstep(8., 93., vRogue.w));
  foam = max(foam, wall * (.3 + .7 * network));
  water *= (.55 + .5 * shadow) * (1. - .72 * shipShadow);
  // Sorot lampu kapal di air.
  vec3 delta = vWorld - uSearch;
  float t = dot(delta, uForward);
  if (t > .02 && t < 44.) {
    vec3 radial = delta - uForward * t;
    float q = dot(radial, radial) / sq(.235 + t * .187);
    float beam = exp(-q * 1.36) * (1. - smoothstep(23., 44., t));
    water += searchColor * beam * .16 * (.4 + network);
  }
  vec3 foamColor = vec3(.32, .38, .44) * (.6 + .4 * top)
                 + uFlash * whiteFlash * .35;
  vec3 color = mix(water, foamColor, foam * .8);
  color = air(color, -eye, dist);
  fragColor = vec4(tonemap(color * 1.5), 1.);
}
