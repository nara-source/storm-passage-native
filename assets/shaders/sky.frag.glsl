#version 300 es
// Langit: tekstur sky asli (assets/textures/sky.jpg), pemetaan azimut dari src/atmosphere/sky.glsl web.
// @include common.glsl
uniform sampler2D uSky;
in vec3 vRay;
out vec4 fragColor;
void main() {
  vec3 d = normalize(vRay);
  float h = max(0., d.y);
  float a = atan(d.x, -d.z);
  // Blend the overscan at the back of the sky dome. Its azimuth remains
  // fixed to the world when the boat turns.
  float b = a + .18;
  float u = fract(.737 + b * .15915494 + .146 * sin(b) + .044 * sin(2. * b));
  float lift = min(.95, 2.38 * h / (1. + 1.28 * h));
  vec2 p = vec2(u * .93 + .07, .022 + lift);
  vec2 gust = vec2(sin(a * 6. + lift * 4. + uTime * .071),
                   sin(12. * lift + a * 3. + uTime * .089));
  p += gust * vec2(.0027, .0061)
     + vec2(.017 * sin(uTime * .1), .006 * cos(uTime * .05));
  vec3 clouds = texture(uSky, p).rgb;
  if (u > .928) {
    clouds = mix(clouds, texture(uSky, p - vec2(.93, 0.)).rgb,
                 smoothstep(.928, 1., u));
  }
  // A lower, wind-driven scud layer fills the lee side of the storm.
  vec2 scudUV = vec2(.48, .53) + .237 * vec2(d.x, d.z)
              + .058 * vec2(sin(uTime * .11), cos(uTime * .118));
  scudUV.y += .195 * sin(7.2 * h + .32 * d.z);
  vec3 scud = texture(uSky, scudUV).rgb;
  float lee = smoothstep(-.68, .54, d.z);
  clouds = mix(clouds, scud * .82, (.12 + .39 * lee) * smoothstep(.035, .159, h));
  float y = dot(clouds, vec3(.26, .55, .19));
  vec3 base = mix(clouds, vec3(y), .68) * vec3(.67, .824, 1.00);
  vec3 color = base * base * (.32 + y * y * .93) + vec3(.0014, .0031, .0063);
  float opening = glint(d, uLight, 28.);
  color += (.001 + .045 * opening) * vec3(.63, .77, 1.);
  // The opposite horizon has no direct skylight.
  float away = 1. - smoothstep(.16, .88, dot(d, uLight));
  vec2 bankUV = vec2(.547 + .19 * d.x - .227 * d.z, .104 + lift);
  bankUV += .047 * vec2(sin(.074 * uTime + a * 2. + lift * 5.),
                        sin(a * 6. + uTime * .052));
  float cloud = texture(uSky, bankUV).g;
  float billow = smoothstep(.088, .463, cloud * .79 + scud.b * .21);
  float curtain = texture(uSky, vec2(.51 + .37 * sin(a + .59 + .009 * uTime)
                                     + .12 * h, .042 + .212 * lift)).g;
  float downpour = smoothstep(.078, .252, curtain) * exp(-34. * sq(h - .06));
  color += vec3(.028, .042, .067) * away * billow * (.69 + .31 * scud.b);
  color += vec3(.01, .017, .022) * downpour * (.36 + .64 * away);
  float source = glint(d, uBolt, 34.);
  float core = glint(d, uBolt, 992.);
  color += whiteFlash * uFlash * ((.024 + source * .43) * (.108 + 1.06 * y)
                                  + .71 * core);
  color = mix(mist(d), color,
              smoothstep(-.042, .111 + .036 * away, d.y + .019 * (downpour - .5)));
  fragColor = vec4(tonemap((color + beamMist(d, 1600.)) * 1.5), 1.);
}
