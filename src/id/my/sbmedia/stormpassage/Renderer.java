package id.my.sbmedia.stormpassage;

import android.content.Context;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.HashMap;
import java.util.Map;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Renderer OpenGL ES 3.0: langit badai prosedural, laut FFT (tekstur
 * displacement swell/chop/ripple + gelombang raksasa analitik, diadaptasi
 * dari surface.vert/frag web), mesh Yard asli dengan shader finish yang
 * disederhanakan (tanpa tekstur baja/shadow map web), hujan + spray partikel,
 * flare penanda, sorot mercusuar, tali tunda.
 */
public final class Renderer implements GLSurfaceView.Renderer {
    private final Context ctx;
    private final Engine engine;
    public Runnable onFirstFrame = null;
    private boolean firstFrame = true;

    private int width = 1, height = 1;
    private final Map<String, Mesh> meshes = new HashMap<>();
    private int meshProgram, oceanProgram, skyProgram, pointProgram, flareProgram, simpleProgram;
    private int[] bandTex = new int[3];
    private final short[] halfBuf = new short[Sea.N * Sea.N * 4];
    private ShortBuffer halfDirect = null;
    private int oceanVao = 0, oceanVbo = 0, oceanIbo = 0, oceanIndexCount = 0;
    private String builtQuality = "";
    private int rainVao = 0, rainCount = 0, sprayVao = 0;
    private static final int SPRAY_COUNT = 700;
    private int quadVao = 0, beamVao = 0, beamCount = 0, ropeVao = 0, ropeVbo = 0;
    private Mesh rockMesh = null;
    private long lastNanos = 0;
    public double fps = 60;

    public Renderer(Context ctx, Engine engine) {
        this.ctx = ctx.getApplicationContext();
        this.engine = engine;
    }

    // ---------- shader sources (GLSL ES 3.00) ----------
    private static final String COMMON = """
            precision highp float;
            uniform float uTime, uFlash, uStorm;
            uniform vec3 uLight, uBolt, uCamPos;
            const vec3 whiteFlash = vec3(.69, .82, 1.);
            const vec3 searchColor = vec3(1., .576, .235);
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
            vec3 air(vec3 color, vec3 ray, float d) {
              return mix(color, mist(ray),
                     1. - exp(-max(0., d - 13.) * (.0026 + .001 * uStorm)));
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
            """;

    private static final String MESH_VERT = """
            #version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec4 aAlbedo;
            layout(location = 3) in float aMetal;
            layout(location = 4) in float aLit;
            uniform mat4 uMVP, uModel;
            out vec3 vTint, vNormal, vWorld, vLocal;
            out vec3 vFinish;
            void main() {
              vTint = aAlbedo.rgb;
              vFinish = vec3(aAlbedo.a, aMetal, aLit * .01);
              vNormal = mat3(uModel) * aNormal;
              vec4 world = uModel * vec4(aPos, 1.);
              vWorld = world.xyz;
              vLocal = aPos;
              gl_Position = uMVP * vec4(aPos, 1.);
            }
            """;

    private static final String MESH_FRAG = "#version 300 es\n" + COMMON + """
            uniform vec3 uSearch, uForward;
            uniform float uInterior;
            in vec3 vTint, vNormal, vWorld, vLocal;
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
              float rough = clamp(vFinish.x, .12, .95);
              float metal = vFinish.y;
              float lit = vFinish.z;
              // Patina prosedural pengganti tekstur baja web.
              float patina = hash12(floor(vLocal.xy * 7.) + floor(vLocal.z * 3.));
              patina = .55 + .45 * patina;
              vec3 base = vTint * (.55 + patina * .8);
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
                color *= .55;
                color += vec3(1., .383, .067) * pow(-lit, 1.6) * (1. - edge) * 1.1;
                color += env * (.2 + edge * .65);
              }
              color += max(0., lit) * vTint;
              float dist = length(uCamPos - vWorld);
              color = air(color, -view, dist * (1. - uInterior * .92));
              fragColor = vec4(tonemap(color * 1.35), 1.);
            }
            """;

    private static final String OCEAN_VERT = """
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
            """;

    private static final String OCEAN_FRAG = "#version 300 es\n" + COMMON + """
            uniform sampler2D uSw, uCh, uRi;
            uniform vec3 uSearch, uForward, uHull;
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
              // Busa: white channel + noise prosedural (pengganti tekstur foam).
              float lace = hash12(floor(vWorld.xz * 2.2 + vec2(uTime * .7, -uTime * .5)));
              float foam = sat(smoothstep(.55, 1.05, vWhite + lace * .28) * .85);
              vec2 off = vWorld.xz - uHull.xz;
              vec2 local = vec2(dot(off, uAxis.xy), dot(off, vec2(-uAxis.y, uAxis.x)));
              float speed = smoothstep(.3, 9., abs(uAxis.z));
              float rim = abs(local.x) - (2.02 - 2. * smoothstep(2., 6.65, -local.y));
              float along = 1. - smoothstep(5.8, 6.9, abs(local.y));
              float churn = exp(-sq((rim - .33) * .84)) * along * (.23 + .77 * speed);
              float shipShadow = (1. - smoothstep(0., 2.3, rim))
                               * (1. - smoothstep(5.8, 8.5, abs(local.y)));
              foam = max(foam, sat(churn * (.35 + .65 * lace)));
              float wall = smoothstep(5., 58., vRogue.z) * (1. - smoothstep(8., 93., vRogue.w));
              foam = max(foam, wall * (.4 + .6 * lace));
              water *= (.55 + .5 * shadow) * (1. - .72 * shipShadow);
              // Sorot lampu kapal di air.
              vec3 delta = vWorld - uSearch;
              float t = dot(delta, uForward);
              if (t > .02 && t < 44.) {
                vec3 radial = delta - uForward * t;
                float q = dot(radial, radial) / sq(.235 + t * .187);
                float beam = exp(-q * 1.36) * (1. - smoothstep(23., 44., t));
                water += searchColor * beam * .16 * (.4 + lace);
              }
              vec3 foamColor = vec3(.32, .38, .44) * (.6 + .4 * top)
                             + uFlash * whiteFlash * .35;
              vec3 color = mix(water, foamColor, foam * .8);
              color = air(color, -eye, dist);
              fragColor = vec4(tonemap(color * 1.5), 1.);
            }
            """;

    private static final String SKY_VERT = """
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
            """;

    private static final String SKY_FRAG = "#version 300 es\n" + COMMON + """
            in vec3 vRay;
            out vec4 fragColor;
            float noise(vec2 p) {
              vec2 i = floor(p), f = fract(p);
              f = f * f * (3. - 2. * f);
              return mix(mix(hash12(i), hash12(i + vec2(1, 0)), f.x),
                         mix(hash12(i + vec2(0, 1)), hash12(i + vec2(1, 1)), f.x), f.y);
            }
            float fbm(vec2 p) {
              float v = 0., a = .55;
              for (int i = 0; i < 5; i++) {
                v += a * noise(p);
                p = p * 2.03 + vec2(17.3, 9.1);
                a *= .52;
              }
              return v;
            }
            void main() {
              vec3 ray = normalize(vRay);
              float h = ray.y;
              vec3 horizon = mist(ray);
              vec3 zenith = vec3(.012, .02, .038);
              vec3 color = mix(horizon, zenith, smoothstep(-.02, .55, h));
              if (h > -.08) {
                vec2 uv = ray.xz / max(.12, h + .18);
                float cloud = fbm(uv * 1.4 + vec2(uTime * .016, uTime * .006));
                float cloud2 = fbm(uv * 3.7 - vec2(uTime * .03, 0.));
                float cover = smoothstep(.32, .78, cloud * .75 + cloud2 * .35);
                vec3 cloudColor = mix(vec3(.05, .07, .105), vec3(.008, .012, .024), cover);
                float breakGlow = pow(lightPath(ray, uLight), 7.)
                                * exp(-abs(h - .16) * 4.5);
                cloudColor += vec3(.13, .17, .23) * breakGlow * (1. - cover * .7);
                cloudColor += uFlash * whiteFlash
                            * (.1 + pow(lightPath(ray, uBolt), 24.) * .8) * (1.2 - cover * .6);
                color = mix(color, cloudColor, smoothstep(-.03, .14, h) * .92);
              }
              color += uFlash * whiteFlash * pow(lightPath(ray, uBolt), 90.) * .7;
              fragColor = vec4(tonemap(color * 1.5), 1.);
            }
            """;

    private static final String POINT_VERT = """
            #version 300 es
            layout(location = 0) in vec4 aSeed;
            uniform vec3 uCamPos, uOrigin;
            uniform float uTime, uMode, uStrength, uPixelRatio;
            out float vAlpha;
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
              gl_Position = uMVP_PLACEHOLDER * vec4(pos, 1.);
              gl_PointSize = size;
            }
            """;

    private static final String POINT_FRAG = """
            #version 300 es
            precision highp float;
            uniform float uMode;
            in float vAlpha;
            out vec4 fragColor;
            void main() {
              vec2 c = gl_PointCoord - .5;
              float a;
              if (uMode < .5) {
                a = smoothstep(.5, .08, abs(c.x + c.y * .35)) * smoothstep(.5, .2, abs(c.y));
              } else {
                a = smoothstep(.5, .05, length(c));
              }
              fragColor = vec4(vec3(.75, .83, .92), a * vAlpha);
            }
            """;

    private static final String FLARE_VERT = """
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
            """;

    private static final String FLARE_FRAG = """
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
            """;

    private static final String SIMPLE_VERT = """
            #version 300 es
            layout(location = 0) in vec3 aPos;
            uniform mat4 uMVP;
            void main() { gl_Position = uMVP * vec4(aPos, 1.); }
            """;

    private static final String SIMPLE_FRAG = """
            #version 300 es
            precision highp float;
            uniform vec4 uColor;
            out vec4 fragColor;
            void main() { fragColor = uColor; }
            """;

    // ---------- GL setup ----------
    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES30.glClearColor(0.02f, 0.035f, 0.06f, 1f);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glDepthFunc(GLES30.GL_LEQUAL);

        meshProgram = program(MESH_VERT, MESH_FRAG);
        oceanProgram = program(OCEAN_VERT, OCEAN_FRAG);
        skyProgram = program(SKY_VERT, SKY_FRAG);
        pointProgram = program(POINT_VERT.replace("uMVP_PLACEHOLDER", "uViewProj")
                .replace("uniform vec3 uCamPos, uOrigin;",
                        "uniform mat4 uViewProj;\nuniform vec3 uCamPos, uOrigin;"),
                POINT_FRAG);
        flareProgram = program(FLARE_VERT, FLARE_FRAG);
        simpleProgram = program(SIMPLE_VERT, SIMPLE_FRAG);

        meshes.clear();
        uniformCache.clear();
        String[] ships = {"patrol", "trawler", "sar", "tug", "container", "research"};
        for (String id : ships) {
            meshes.put("ship_" + id + "_hull", Mesh.load(ctx, "ship_" + id + "_hull"));
            meshes.put("ship_" + id + "_cabin", Mesh.load(ctx, "ship_" + id + "_cabin"));
            meshes.put("interior_" + id, Mesh.load(ctx, "interior_" + id));
        }
        for (String name : new String[]{"wheel", "lever", "needle", "wiper", "radar",
                "prop_lifeboat", "prop_buoyRed", "prop_buoyGreen", "prop_lighthouse",
                "prop_dock", "prop_platform", "prop_crate", "prop_anomaly"}) {
            meshes.put(name, Mesh.load(ctx, name));
        }
        rockMesh = buildRockMesh();

        for (int i = 0; i < 3; i++) {
            int[] ids = new int[1];
            GLES30.glGenTextures(1, ids, 0);
            bandTex[i] = ids[0];
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bandTex[i]);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT);
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F,
                    Sea.N, Sea.N, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null);
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);

        buildParticles();
        buildQuadBeamRope();
        builtQuality = "";
        lastNanos = System.nanoTime();
        firstFrame = true;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int w, int h) {
        width = Math.max(1, w);
        height = Math.max(1, h);
        GLES30.glViewport(0, 0, width, height);
    }

    private int program(String vert, String frag) {
        int vs = shader(GLES30.GL_VERTEX_SHADER, vert);
        int fs = shader(GLES30.GL_FRAGMENT_SHADER, frag);
        int p = GLES30.glCreateProgram();
        GLES30.glAttachShader(p, vs);
        GLES30.glAttachShader(p, fs);
        GLES30.glLinkProgram(p);
        int[] status = new int[1];
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, status, 0);
        if (status[0] == 0) {
            String log = GLES30.glGetProgramInfoLog(p);
            throw new RuntimeException("Shader link gagal: " + log);
        }
        GLES30.glDeleteShader(vs);
        GLES30.glDeleteShader(fs);
        return p;
    }

    private int shader(int type, String src) {
        int s = GLES30.glCreateShader(type);
        GLES30.glShaderSource(s, src);
        GLES30.glCompileShader(s);
        int[] status = new int[1];
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            String log = GLES30.glGetShaderInfoLog(s);
            throw new RuntimeException("Shader compile gagal: " + log + "\n" + src);
        }
        return s;
    }

    private void buildParticles() {
        // Hujan: seed acak tetap.
        rainCount = 2600;
        float[] seeds = new float[rainCount * 4];
        Rules.Rand rand = new Rules.Rand(12345);
        for (int i = 0; i < seeds.length; i++) seeds[i] = (float) rand.next();
        rainVao = seedVao(seeds);
        float[] spray = new float[SPRAY_COUNT * 4];
        for (int i = 0; i < spray.length; i++) spray[i] = (float) rand.next();
        sprayVao = seedVao(spray);
    }

    private int seedVao(float[] seeds) {
        int[] ids = new int[1];
        GLES30.glGenVertexArrays(1, ids, 0);
        int vao = ids[0];
        GLES30.glBindVertexArray(vao);
        GLES30.glGenBuffers(1, ids, 0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0]);
        FloatBuffer fb = ByteBuffer.allocateDirect(seeds.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(seeds).position(0);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, seeds.length * 4, fb, GLES30.GL_STATIC_DRAW);
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 4, GLES30.GL_FLOAT, false, 16, 0);
        GLES30.glBindVertexArray(0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
        return vao;
    }

    private void buildQuadBeamRope() {
        int[] ids = new int[1];
        // Quad fullscreen + flare (corner -1..1)
        float[] quad = {-1, -1, 1, -1, -1, 1, 1, 1};
        GLES30.glGenVertexArrays(1, ids, 0);
        quadVao = ids[0];
        GLES30.glBindVertexArray(quadVao);
        GLES30.glGenBuffers(1, ids, 0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0]);
        FloatBuffer fb = ByteBuffer.allocateDirect(quad.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(quad).position(0);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.length * 4, fb, GLES30.GL_STATIC_DRAW);
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0);
        GLES30.glBindVertexArray(0);

        // Kerucut sorot mercusuar sepanjang +X, panjang 260, radius 9.
        int seg = 16;
        float[] cone = new float[seg * 6 * 3];
        int k = 0;
        for (int i = 0; i < seg; i++) {
            double a0 = i * Rules.TAU / seg, a1 = (i + 1) * Rules.TAU / seg;
            cone[k++] = 0; cone[k++] = 0; cone[k++] = 0;
            cone[k++] = 260; cone[k++] = (float) (Math.cos(a0) * 9); cone[k++] = (float) (Math.sin(a0) * 9);
            cone[k++] = 260; cone[k++] = (float) (Math.cos(a1) * 9); cone[k++] = (float) (Math.sin(a1) * 9);
        }
        beamCount = seg * 3;
        GLES30.glGenVertexArrays(1, ids, 0);
        beamVao = ids[0];
        GLES30.glBindVertexArray(beamVao);
        GLES30.glGenBuffers(1, ids, 0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0]);
        FloatBuffer cb = ByteBuffer.allocateDirect(cone.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        cb.put(cone).position(0);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, cone.length * 4, cb, GLES30.GL_STATIC_DRAW);
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0);
        GLES30.glBindVertexArray(0);

        // Tali tunda: 2 titik dinamis.
        GLES30.glGenVertexArrays(1, ids, 0);
        ropeVao = ids[0];
        GLES30.glBindVertexArray(ropeVao);
        GLES30.glGenBuffers(1, ids, 0);
        ropeVbo = ids[0];
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ropeVbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 24, null, GLES30.GL_DYNAMIC_DRAW);
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0);
        GLES30.glBindVertexArray(0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
    }

    /** Karang blob ikosahedron seperti Yard.blob web, format SPG1 sama. */
    private Mesh buildRockMesh() {
        double t = (1 + Math.sqrt(5)) / 2;
        double[][] v = {
            {-1, t, 0}, {1, t, 0}, {-1, -t, 0}, {1, -t, 0},
            {0, -1, t}, {0, 1, t}, {0, -1, -t}, {0, 1, -t},
            {t, 0, -1}, {t, 0, 1}, {-t, 0, -1}, {-t, 0, 1},
        };
        int[][] faces = {
            {0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11},
            {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
            {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9},
            {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1},
        };
        // Jitter radial deterministik per vertex (hash posisi, seperti web).
        double[][] jittered = new double[12][3];
        for (int i = 0; i < 12; i++) {
            double len = Math.sqrt(v[i][0] * v[i][0] + v[i][1] * v[i][1] + v[i][2] * v[i][2]);
            int h = 7 ^ 0x9e3779b9;
            for (int c = 0; c < 3; c++) {
                int q = (int) Math.round((v[i][c] / len + 2) * 4096);
                h = (h ^ q) * (c == 0 ? 0x85ebca6b : c == 1 ? 0xc2b2ae35 : 0x27d4eb2f);
            }
            h ^= h >>> 15;
            double rand = (h & 0xffffffffL) / 4294967296.0;
            double scale = (0.72 + rand * 0.52) / len;
            jittered[i] = new double[]{v[i][0] * scale, v[i][1] * scale, v[i][2] * scale};
        }
        int vertCount = faces.length * 3;
        ByteBuffer buf = ByteBuffer.allocate(12 + vertCount * 24 + vertCount * 4)
                .order(ByteOrder.LITTLE_ENDIAN);
        buf.put((byte) 'S'); buf.put((byte) 'P'); buf.put((byte) 'G'); buf.put((byte) '1');
        buf.putInt(vertCount);
        buf.putInt(vertCount);
        int vi = 0;
        for (int[] face : faces) {
            double[] a = jittered[face[0]], b = jittered[face[1]], c = jittered[face[2]];
            double[] u = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
            double[] w = {c[0] - a[0], c[1] - a[1], c[2] - a[2]};
            double[] n = {u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2],
                    u[0] * w[1] - u[1] * w[0]};
            double nl = Math.max(1e-9, Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]));
            for (int idx : face) {
                double[] p = jittered[idx];
                int o = 12 + vi * 24;
                buf.putFloat(o, (float) p[0]);
                buf.putFloat(o + 4, (float) p[1]);
                buf.putFloat(o + 8, (float) p[2]);
                buf.put(o + 12, (byte) Math.round(n[0] / nl * 127));
                buf.put(o + 13, (byte) Math.round(n[1] / nl * 127));
                buf.put(o + 14, (byte) Math.round(n[2] / nl * 127));
                // rockFinish web 0x141c24, rough .82, metal .05
                buf.put(o + 16, (byte) 0x14);
                buf.put(o + 17, (byte) 0x1c);
                buf.put(o + 18, (byte) 0x24);
                buf.put(o + 19, (byte) Math.round(0.82 * 255));
                buf.put(o + 20, (byte) Math.round(0.05 * 255));
                buf.putShort(o + 22, (short) 0);
                vi++;
            }
        }
        int io = 12 + vertCount * 24;
        for (int i = 0; i < vertCount; i++) buf.putInt(io + i * 4, i);
        return Mesh.fromBytes("rock", buf.array());
    }

    private void buildOceanGrid(String quality) {
        int slices, rings;
        switch (quality) {
            case "high": slices = 192; rings = 110; break;
            case "medium": slices = 128; rings = 72; break;
            case "low": slices = 96; rings = 54; break;
            default: slices = 160; rings = 90; break; // auto
        }
        float[] coords = new float[(slices + 1) * (rings + 1) * 3];
        int[] indices = new int[slices * rings * 6];
        int ci = 0, ii = 0;
        for (int j = 0; j <= rings; j++) {
            double t = (double) j / rings;
            double r = 29 * t + 47 * t * t + 1420 * Math.pow(t, 9);
            for (int i = 0; i <= slices; i++) {
                double u = (2.0 * i) / slices - 1;
                double theta = u * (1.59 + (Math.PI - 1.59) * Math.pow(u, 6));
                coords[ci++] = (float) (r * Math.sin(theta));
                coords[ci++] = 0;
                coords[ci++] = (float) (-r * Math.cos(theta));
                if (i < slices && j < rings) {
                    int a = (slices + 1) * j + i;
                    int b = a + slices + 1;
                    indices[ii++] = a; indices[ii++] = a + 1; indices[ii++] = b;
                    indices[ii++] = a + 1; indices[ii++] = b + 1; indices[ii++] = b;
                }
            }
        }
        oceanIndexCount = ii;
        int[] ids = new int[1];
        if (oceanVao == 0) {
            GLES30.glGenVertexArrays(1, ids, 0);
            oceanVao = ids[0];
            GLES30.glGenBuffers(1, ids, 0);
            oceanVbo = ids[0];
            GLES30.glGenBuffers(1, ids, 0);
            oceanIbo = ids[0];
        }
        GLES30.glBindVertexArray(oceanVao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, oceanVbo);
        FloatBuffer fb = ByteBuffer.allocateDirect(coords.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(coords).position(0);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, coords.length * 4, fb, GLES30.GL_STATIC_DRAW);
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0);
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, oceanIbo);
        ByteBuffer ib = ByteBuffer.allocateDirect(indices.length * 4)
                .order(ByteOrder.nativeOrder());
        ib.asIntBuffer().put(indices).position(0);
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.length * 4, ib,
                GLES30.GL_STATIC_DRAW);
        GLES30.glBindVertexArray(0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0);
        builtQuality = quality;
    }

    private static short floatToHalf(float f) {
        int bits = Float.floatToIntBits(f);
        int sign = (bits >>> 16) & 0x8000;
        int exp = ((bits >>> 23) & 0xff) - 112;
        int frac = bits & 0x7fffff;
        if (exp >= 31) return (short) (sign | 0x7c00);
        if (exp <= 0) {
            if (exp < -10) return (short) sign;
            frac |= 0x800000;
            int shift = 14 - exp;
            int half = frac >>> shift;
            if ((frac >>> (shift - 1) & 1) != 0 && (half & 1) != 0) half++;
            return (short) (sign | half);
        }
        int half = sign | (exp << 10) | (frac >>> 13);
        if ((frac & 0x1000) != 0 && (half & 1) != 0) half++;
        return (short) half;
    }

    private void uploadBand(int unit, Sea.WaveBand band) {
        float[] data = band.data;
        for (int i = 0; i < data.length; i++) halfBuf[i] = floatToHalf(data[i]);
        if (halfDirect == null) {
            halfDirect = ByteBuffer.allocateDirect(halfBuf.length * 2)
                    .order(ByteOrder.nativeOrder()).asShortBuffer();
        }
        ShortBuffer sb = halfDirect;
        sb.position(0);
        sb.put(halfBuf).position(0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bandTex[unit]);
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, Sea.N, Sea.N,
                GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, sb);
    }

    private final Map<String, Integer> uniformCache = new HashMap<>();

    private int loc(int program, String name) {
        String key = program + ":" + name;
        Integer cached = uniformCache.get(key);
        if (cached != null) return cached;
        int location = GLES30.glGetUniformLocation(program, name);
        uniformCache.put(key, location);
        return location;
    }

    private void commonUniforms(int program, Engine.CameraPose pose) {
        GLES30.glUniform1f(loc(program, "uTime"), (float) engine.time);
        GLES30.glUniform1f(loc(program, "uFlash"), (float) engine.flash);
        GLES30.glUniform1f(loc(program, "uStorm"), (float) (engine.sea.stormBoost - 1));
        double ll = Math.sqrt(0.18 * 0.18 + 0.21 * 0.21 + 1);
        GLES30.glUniform3f(loc(program, "uLight"), (float) (-0.18 / ll),
                (float) (0.21 / ll), (float) (-1 / ll));
        GLES30.glUniform3f(loc(program, "uBolt"), (float) engine.boltX,
                (float) engine.boltY, (float) engine.boltZ);
        GLES30.glUniform3f(loc(program, "uCamPos"), (float) pose.ex,
                (float) pose.ey, (float) pose.ez);
    }

    private void searchUniforms(int program) {
        Vessel v = engine.sim.vessel;
        ShipLayout layout = ShipLayout.forShip(engine.sim.ship.id);
        double[] search = v.local(layout.eye[0], layout.eye[1] + 0.95, layout.eye[2] - 1.0);
        GLES30.glUniform3f(loc(program, "uSearch"), (float) search[0],
                (float) search[1], (float) search[2]);
        double fx = Math.sin(v.heading), fz = -Math.cos(v.heading);
        double fl = Math.sqrt(fx * fx + 0.227 * 0.227 + fz * fz);
        GLES30.glUniform3f(loc(program, "uForward"), (float) (fx / fl),
                (float) (-0.227 / fl), (float) (fz / fl));
    }

    private void drawMesh(String name, float[] model, float[] viewProj, float interior) {
        Mesh mesh = meshes.get(name);
        if (mesh == null) return;
        float[] mvp = Mat.multiply(viewProj, model);
        GLES30.glUniformMatrix4fv(loc(meshProgram, "uMVP"), 1, false, mvp, 0);
        GLES30.glUniformMatrix4fv(loc(meshProgram, "uModel"), 1, false, model, 0);
        GLES30.glUniform1f(loc(meshProgram, "uInterior"), interior);
        mesh.draw();
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - lastNanos) / 1e9);
        lastNanos = now;
        if (dt > 0) fps = fps * 0.92 + (1.0 / dt) * 0.08;
        engine.step(dt);

        if (!builtQuality.equals(engine.quality)) buildOceanGrid(engine.quality);

        double aspect = (double) width / height;
        ShipLayout layout = ShipLayout.forShip(engine.sim.ship.id);
        Engine.CameraPose pose = engine.cameraPose(layout.eye, aspect);
        float[] proj = Mat.perspective(pose.fov, aspect, 0.05, 2400);
        float[] view = Mat.lookAt(pose.ex, pose.ey, pose.ez,
                pose.tx, pose.ty, pose.tz, pose.ux, pose.uy, pose.uz);
        float[] viewProj = Mat.multiply(proj, view);

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);

        // --- langit ---
        GLES30.glDisable(GLES30.GL_DEPTH_TEST);
        GLES30.glDepthMask(false);
        GLES30.glUseProgram(skyProgram);
        commonUniforms(skyProgram, pose);
        float[] invVP = invert(viewProj);
        GLES30.glUniformMatrix4fv(loc(skyProgram, "uInvViewProj"), 1, false, invVP, 0);
        GLES30.glBindVertexArray(quadVao);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
        GLES30.glBindVertexArray(0);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glDepthMask(true);

        // --- laut ---
        uploadBand(0, engine.sea.swell);
        uploadBand(1, engine.sea.chop);
        uploadBand(2, engine.sea.ripple);
        GLES30.glUseProgram(oceanProgram);
        commonUniforms(oceanProgram, pose);
        searchUniforms(oceanProgram);
        GLES30.glUniformMatrix4fv(loc(oceanProgram, "uViewProj"), 1, false, viewProj, 0);
        GLES30.glUniform1i(loc(oceanProgram, "uSw"), 0);
        GLES30.glUniform1i(loc(oceanProgram, "uCh"), 1);
        GLES30.glUniform1i(loc(oceanProgram, "uRi"), 2);
        double rx = view[0], rz = view[8];
        double rl = Math.max(1e-6, Math.hypot(rx, rz));
        GLES30.glUniform2f(loc(oceanProgram, "uCamRight"), (float) (rx / rl), (float) (rz / rl));
        Sea.RogueWave rogue = engine.sea.rogue;
        GLES30.glUniform4f(loc(oceanProgram, "uWave"), (float) rogue.x, (float) rogue.z,
                (float) rogue.nx, (float) rogue.nz);
        GLES30.glUniform4f(loc(oceanProgram, "uRidge"), (float) rogue.distance,
                (float) rogue.amplitude, (float) rogue.phase, 0);
        Vessel v = engine.sim.vessel;
        GLES30.glUniform3f(loc(oceanProgram, "uHull"), (float) v.x, (float) v.y, (float) v.z);
        GLES30.glUniform4f(loc(oceanProgram, "uAxis"), (float) Math.cos(v.heading),
                (float) Math.sin(v.heading), (float) v.speed, (float) v.impact);
        GLES30.glBindVertexArray(oceanVao);
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, oceanIndexCount,
                GLES30.GL_UNSIGNED_INT, 0);
        GLES30.glBindVertexArray(0);

        // --- mesh: props, karang, kapal pemain, interior ---
        GLES30.glUseProgram(meshProgram);
        commonUniforms(meshProgram, pose);
        searchUniforms(meshProgram);
        MissionSim sim = engine.sim;
        for (MissionSim.Prop p : sim.props) {
            if (!p.visible) continue;
            float[] model = Mat.model(p.x, p.y, p.z, p.pitch, p.heading, p.roll);
            if (p.mesh.endsWith("_full")) {
                String base = p.mesh.substring(0, p.mesh.length() - 5);
                drawMesh(base + "_hull", model, viewProj, 0);
                drawMesh(base + "_cabin", model, viewProj, 0);
            } else {
                drawMesh(p.mesh, model, viewProj, 0);
            }
        }
        for (MissionSim.Rock rock : sim.rocks) {
            double dx = v.x - rock.x, dz = v.z - rock.z;
            if (dx * dx + dz * dz > 850.0 * 850) continue;
            float[] model = Mat.multiply(
                    Mat.translate(rock.x, rock.y, rock.z),
                    Mat.multiply(Mat.eulerYXZ(rock.rot, rock.rot * 1.7, 0),
                            Mat.scale(rock.r, rock.r * 0.9, rock.r)));
            float[] mvp = Mat.multiply(viewProj, model);
            GLES30.glUniformMatrix4fv(loc(meshProgram, "uMVP"), 1, false, mvp, 0);
            GLES30.glUniformMatrix4fv(loc(meshProgram, "uModel"), 1, false, model, 0);
            GLES30.glUniform1f(loc(meshProgram, "uInterior"), 0);
            rockMesh.draw();
        }

        float[] shipModel = Mat.model(v.x, v.y, v.z, v.pitch, v.heading, v.roll);
        boolean bridge = engine.blend > 0.5;
        drawMesh("ship_" + sim.ship.id + "_hull", shipModel, viewProj, 0);
        if (!bridge) {
            drawMesh("ship_" + sim.ship.id + "_cabin", shipModel, viewProj, 0);
            if (layout.radar != null) {
                float[] radarModel = Mat.multiply(shipModel, Mat.multiply(
                        Mat.translate(layout.radar[0], layout.radar[1], layout.radar[2]),
                        Mat.rotateY(engine.time * 2.2)));
                drawMesh("radar", radarModel, viewProj, 0);
            }
        } else {
            drawMesh("interior_" + sim.ship.id, shipModel, viewProj, 1);
            // Roda kemudi berputar mengikuti rudder.
            float[] wheelModel = Mat.multiply(shipModel, Mat.multiply(
                    Mat.translate(layout.wheel[0], layout.wheel[1], layout.wheel[2]),
                    Mat.multiply(Mat.rotateX(ShipLayout.WHEEL_TILT),
                            Mat.rotateZ(-v.rudder * 2.0))));
            drawMesh("wheel", wheelModel, viewProj, 1);
            // Tuas telegraph mengikuti tingkat gas.
            double leverAngle = -Rules.telegraphThrust(engine.telegraph) * 0.62;
            float[] leverModel = Mat.multiply(shipModel, Mat.multiply(
                    Mat.translate(layout.lever[0], layout.lever[1], layout.lever[2]),
                    Mat.rotateX(leverAngle)));
            drawMesh("lever", leverModel, viewProj, 1);
            // Jarum kecepatan & RPM.
            double speedAngle = 2.2 - Rules.clamp(Math.abs(v.speed) / 24, 0, 1) * 4.4;
            float[] needle1 = Mat.multiply(shipModel, Mat.multiply(
                    Mat.translate(layout.speedNeedle[0], layout.speedNeedle[1], layout.speedNeedle[2]),
                    Mat.multiply(Mat.rotateX(-ShipLayout.PANEL_TILT), Mat.rotateZ(speedAngle))));
            drawMesh("needle", needle1, viewProj, 1);
            double rpmAngle = 2.2 - Rules.clamp(Math.abs(v.throttle), 0, 1) * 4.4;
            float[] needle2 = Mat.multiply(shipModel, Mat.multiply(
                    Mat.translate(layout.rpmNeedle[0], layout.rpmNeedle[1], layout.rpmNeedle[2]),
                    Mat.multiply(Mat.rotateX(-ShipLayout.PANEL_TILT), Mat.rotateZ(rpmAngle))));
            drawMesh("needle", needle2, viewProj, 1);
            if (layout.wiper != null) {
                float[] wiperModel = Mat.multiply(shipModel, Mat.multiply(
                        Mat.translate(layout.wiper[0], layout.wiper[1], layout.wiper[2]),
                        Mat.rotateZ(Math.sin(engine.time * 4.24) * 0.38)));
                drawMesh("wiper", wiperModel, viewProj, 1);
            }
        }

        // --- sorot mercusuar ---
        if (sim.hasLighthouse) {
            GLES30.glEnable(GLES30.GL_BLEND);
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE);
            GLES30.glDepthMask(false);
            GLES30.glUseProgram(simpleProgram);
            float[] beamModel = Mat.multiply(
                    Mat.translate(sim.lighthouseX, 33.5, sim.lighthouseZ),
                    Mat.rotateY(-sim.beamAngle));
            float[] mvp = Mat.multiply(viewProj, beamModel);
            GLES30.glUniformMatrix4fv(loc(simpleProgram, "uMVP"), 1, false, mvp, 0);
            GLES30.glUniform4f(loc(simpleProgram, "uColor"), 1f, 0.85f, 0.54f, 0.10f);
            GLES30.glBindVertexArray(beamVao);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, beamCount);
            GLES30.glBindVertexArray(0);
            GLES30.glDepthMask(true);
            GLES30.glDisable(GLES30.GL_BLEND);
        }

        // --- tali tunda ---
        if (sim.towHooked && sim.towedProp != null) {
            double[] stern = v.local(0, 1.2, 6.2);
            float[] pts = {(float) stern[0], (float) stern[1], (float) stern[2],
                    (float) sim.towX, (float) (sim.towedProp.y + 1.6), (float) sim.towZ};
            FloatBuffer fb = ByteBuffer.allocateDirect(24)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            fb.put(pts).position(0);
            GLES30.glUseProgram(simpleProgram);
            GLES30.glUniformMatrix4fv(loc(simpleProgram, "uMVP"), 1, false, viewProj, 0);
            float danger = (float) Rules.clamp(sim.towTension, 0, 1);
            GLES30.glUniform4f(loc(simpleProgram, "uColor"),
                    0.75f + danger * 0.25f, 0.72f - danger * 0.45f, 0.6f - danger * 0.45f, 1f);
            GLES30.glBindVertexArray(ropeVao);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ropeVbo);
            GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, 24, fb);
            GLES30.glLineWidth(3f);
            GLES30.glDrawArrays(GLES30.GL_LINES, 0, 2);
            GLES30.glBindVertexArray(0);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
        }

        // --- flare penanda ---
        if (sim.flareVisible && sim.flareOpacity > 0.01) {
            GLES30.glEnable(GLES30.GL_BLEND);
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE);
            GLES30.glDepthMask(false);
            GLES30.glUseProgram(flareProgram);
            GLES30.glUniformMatrix4fv(loc(flareProgram, "uViewProj"), 1, false, viewProj, 0);
            GLES30.glUniform3f(loc(flareProgram, "uCenter"), (float) sim.flareX,
                    (float) sim.flareY, (float) sim.flareZ);
            GLES30.glUniform3f(loc(flareProgram, "uRight"), view[0], view[4], view[8]);
            GLES30.glUniform3f(loc(flareProgram, "uUp"), view[1], view[5], view[9]);
            GLES30.glUniform1f(loc(flareProgram, "uScale"), (float) sim.flareScale);
            int c = sim.flareColor;
            GLES30.glUniform3f(loc(flareProgram, "uColor"),
                    ((c >> 16) & 0xff) / 255f, ((c >> 8) & 0xff) / 255f, (c & 0xff) / 255f);
            GLES30.glUniform1f(loc(flareProgram, "uOpacity"), (float) sim.flareOpacity);
            GLES30.glBindVertexArray(quadVao);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
            GLES30.glBindVertexArray(0);
            GLES30.glDepthMask(true);
            GLES30.glDisable(GLES30.GL_BLEND);
        }

        // --- hujan + spray ---
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GLES30.glDepthMask(false);
        GLES30.glUseProgram(pointProgram);
        GLES30.glUniformMatrix4fv(loc(pointProgram, "uViewProj"), 1, false, viewProj, 0);
        GLES30.glUniform3f(loc(pointProgram, "uCamPos"), (float) pose.ex,
                (float) pose.ey, (float) pose.ez);
        GLES30.glUniform1f(loc(pointProgram, "uTime"), (float) engine.time);
        GLES30.glUniform1f(loc(pointProgram, "uPixelRatio"),
                Math.max(1f, height / 720f));
        int rainDraw = engine.quality.equals("low") ? 800
                : engine.quality.equals("medium") ? 1600
                : engine.quality.equals("high") ? rainCount : 2000;
        GLES30.glUniform1f(loc(pointProgram, "uMode"), 0);
        GLES30.glUniform1f(loc(pointProgram, "uStrength"), 1);
        GLES30.glUniform3f(loc(pointProgram, "uOrigin"), 0, 0, 0);
        GLES30.glBindVertexArray(rainVao);
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, rainDraw);
        double sprayStrength = Rules.clamp(
                v.impact * 1.2 + Rules.smooth(9, 20, Math.abs(v.speed)) * 0.45, 0, 1);
        if (sprayStrength > 0.03) {
            double[] bow = v.local(0, 0.7, -5.6);
            GLES30.glUniform1f(loc(pointProgram, "uMode"), 1);
            GLES30.glUniform1f(loc(pointProgram, "uStrength"), (float) sprayStrength);
            GLES30.glUniform3f(loc(pointProgram, "uOrigin"), (float) bow[0],
                    (float) bow[1], (float) bow[2]);
            GLES30.glBindVertexArray(sprayVao);
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, SPRAY_COUNT);
        }
        GLES30.glBindVertexArray(0);
        GLES30.glDepthMask(true);
        GLES30.glDisable(GLES30.GL_BLEND);

        if (firstFrame) {
            firstFrame = false;
            if (onFirstFrame != null) onFirstFrame.run();
        }
    }

    /** Invers matriks 4x4 umum (untuk ray langit). */
    private static float[] invert(float[] m) {
        double[] a = new double[16];
        for (int i = 0; i < 16; i++) a[i] = m[i];
        double[] inv = new double[16];
        inv[0] = a[5] * a[10] * a[15] - a[5] * a[11] * a[14] - a[9] * a[6] * a[15]
                + a[9] * a[7] * a[14] + a[13] * a[6] * a[11] - a[13] * a[7] * a[10];
        inv[4] = -a[4] * a[10] * a[15] + a[4] * a[11] * a[14] + a[8] * a[6] * a[15]
                - a[8] * a[7] * a[14] - a[12] * a[6] * a[11] + a[12] * a[7] * a[10];
        inv[8] = a[4] * a[9] * a[15] - a[4] * a[11] * a[13] - a[8] * a[5] * a[15]
                + a[8] * a[7] * a[13] + a[12] * a[5] * a[11] - a[12] * a[7] * a[9];
        inv[12] = -a[4] * a[9] * a[14] + a[4] * a[10] * a[13] + a[8] * a[5] * a[14]
                - a[8] * a[6] * a[13] - a[12] * a[5] * a[10] + a[12] * a[6] * a[9];
        inv[1] = -a[1] * a[10] * a[15] + a[1] * a[11] * a[14] + a[9] * a[2] * a[15]
                - a[9] * a[3] * a[14] - a[13] * a[2] * a[11] + a[13] * a[3] * a[10];
        inv[5] = a[0] * a[10] * a[15] - a[0] * a[11] * a[14] - a[8] * a[2] * a[15]
                + a[8] * a[3] * a[14] + a[12] * a[2] * a[11] - a[12] * a[3] * a[10];
        inv[9] = -a[0] * a[9] * a[15] + a[0] * a[11] * a[13] + a[8] * a[1] * a[15]
                - a[8] * a[3] * a[13] - a[12] * a[1] * a[11] + a[12] * a[3] * a[9];
        inv[13] = a[0] * a[9] * a[14] - a[0] * a[10] * a[13] - a[8] * a[1] * a[14]
                + a[8] * a[2] * a[13] + a[12] * a[1] * a[10] - a[12] * a[2] * a[9];
        inv[2] = a[1] * a[6] * a[15] - a[1] * a[7] * a[14] - a[5] * a[2] * a[15]
                + a[5] * a[3] * a[14] + a[13] * a[2] * a[7] - a[13] * a[3] * a[6];
        inv[6] = -a[0] * a[6] * a[15] + a[0] * a[7] * a[14] + a[4] * a[2] * a[15]
                - a[4] * a[3] * a[14] - a[12] * a[2] * a[7] + a[12] * a[3] * a[6];
        inv[10] = a[0] * a[5] * a[15] - a[0] * a[7] * a[13] - a[4] * a[1] * a[15]
                + a[4] * a[3] * a[13] + a[12] * a[1] * a[7] - a[12] * a[3] * a[5];
        inv[14] = -a[0] * a[5] * a[14] + a[0] * a[6] * a[13] + a[4] * a[1] * a[14]
                - a[4] * a[2] * a[13] - a[12] * a[1] * a[6] + a[12] * a[2] * a[5];
        inv[3] = -a[1] * a[6] * a[11] + a[1] * a[7] * a[10] + a[5] * a[2] * a[11]
                - a[5] * a[3] * a[10] - a[9] * a[2] * a[7] + a[9] * a[3] * a[6];
        inv[7] = a[0] * a[6] * a[11] - a[0] * a[7] * a[10] - a[4] * a[2] * a[11]
                + a[4] * a[3] * a[10] + a[8] * a[2] * a[7] - a[8] * a[3] * a[6];
        inv[11] = -a[0] * a[5] * a[11] + a[0] * a[7] * a[9] + a[4] * a[1] * a[11]
                - a[4] * a[3] * a[9] - a[8] * a[1] * a[7] + a[8] * a[3] * a[5];
        inv[15] = a[0] * a[5] * a[10] - a[0] * a[6] * a[9] - a[4] * a[1] * a[10]
                + a[4] * a[2] * a[9] + a[8] * a[1] * a[6] - a[8] * a[2] * a[5];
        double det = a[0] * inv[0] + a[1] * inv[1] + a[2] * inv[2] + a[3] * inv[3];
        float[] out = new float[16];
        if (det == 0) return Mat.identity();
        det = 1.0 / det;
        for (int i = 0; i < 16; i++) out[i] = (float) (inv[i] * det);
        return out;
    }
}
