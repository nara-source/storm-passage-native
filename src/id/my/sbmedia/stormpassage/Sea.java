package id.my.sbmedia.stormpassage;

/**
 * Laut FFT tiga pita (swell/chop/ripple) + gelombang raksasa — port dari
 * src/ocean/spectrum.ts dan src/ocean/rogue.ts versi web. CPU dan renderer
 * berbagi grid displacement yang sama: data[] per sel [h, dx, dz, white].
 */
public final class Sea {
    public static final int N = 128;
    private static final int MASK = N - 1;
    private static final int CELLS = N * N;
    private static final int[] REV = new int[N];
    private static final float[] TWIDDLE = new float[N * 2];

    static {
        for (int i = 0; i < N; i++) {
            for (int k = 1; k < N; k <<= 1) REV[i] = REV[i] * 2 + ((i & k) != 0 ? 1 : 0);
            TWIDDLE[i * 2] = (float) Math.cos(Rules.TAU * i / N);
            TWIDDLE[i * 2 + 1] = (float) Math.sin(Rules.TAU * i / N);
        }
    }

    /** Dua transformasi kompleks paralel; input sudah bit-reversed. */
    private static void inverseFFT(float[] a, int stride, int step) {
        for (int half = 1; half < N; half *= 2) {
            int width = half * stride;
            for (int j = 0; j < half; j++) {
                float cos = TWIDDLE[(j * N) / half];
                float sin = TWIDDLE[(j * N) / half + 1];
                for (int block = j * stride; block < N * stride; block += width * 2) {
                    for (int i = block; i < block + step * N; i += step) {
                        int k = i + width;
                        float r = a[k] * cos - a[k + 1] * sin;
                        float q = a[k] * sin + a[k + 1] * cos;
                        float u = a[k + 2] * cos - a[k + 3] * sin;
                        float v = a[k + 2] * sin + a[k + 3] * cos;
                        a[k] = a[i] - r;
                        a[k + 1] = a[i + 1] - q;
                        a[k + 2] = a[i + 2] - u;
                        a[k + 3] = a[i + 3] - v;
                        a[i] += r;
                        a[i + 1] += q;
                        a[i + 2] += u;
                        a[i + 3] += v;
                    }
                }
            }
        }
    }

    public static final class WaveBand {
        public final double span;
        private final double breaking, life;
        public final float[] data = new float[CELLS * 4];
        public final float[] white = new float[CELLS];
        private final float[] modes;
        private final double[] weights = new double[8];

        WaveBand(double span, double minLength, double maxLength, double rms,
                 double chop, double breaking, double life, double peak, int seed) {
            this.span = span;
            this.breaking = breaking;
            this.life = life;
            modes = modesFor(span, minLength, maxLength, rms, chop, peak, seed);
        }

        private static float[] modesFor(double span, double minLength, double maxLength,
                                        double rms, double chop, double peak, int seed) {
            Rules.Rand rand = new Rules.Rand(seed);
            java.util.ArrayList<Float> waves = new java.util.ArrayList<>();
            double dk = Rules.TAU / span;
            double wp = Math.sqrt(9.81 * Rules.TAU / peak);
            double variance = 0;
            for (int j = 0; j < N / 2; j++) {
                for (int i = j != 0 ? -N / 2 + 1 : 1; i < N / 2; i++) {
                    double k = Math.hypot(i, j) * dk;
                    double wavelength = Rules.TAU / k;
                    if (wavelength < minLength || wavelength > maxLength) continue;
                    double omega = Math.sqrt(9.81 * k);
                    double sigma = omega <= wp ? 0.07 : 0.09;
                    double r = Math.exp(-0.5 * Math.pow((omega - wp) / (sigma * wp), 2));
                    double spectrum = Math.pow(omega, -5)
                            * Math.exp(-1.25 * Math.pow(wp / omega, 4)) * Math.pow(3.2, r);
                    double weight = ((spectrum * 0.5 * omega) / (k * k))
                            * Rules.smooth(minLength, minLength * 1.38, wavelength)
                            * (1 - Rules.smooth(maxLength * 0.76, maxLength, wavelength));
                    double x = (i * dk) / k;
                    double z = (j * dk) / k;
                    double ap = Math.sqrt(-Math.log(1 - rand.next()) * weight
                            * directional(span, x, z));
                    double an = Math.sqrt(-Math.log(1 - rand.next()) * weight
                            * directional(span, -x, -z));
                    double p = rand.next() * Rules.TAU;
                    double n = rand.next() * Rules.TAU;
                    variance += 2 * (ap * ap + an * an);
                    waves.add((float) ((REV[i & MASK] + REV[j] * N) * 4));
                    waves.add((float) ((REV[-i & MASK] + REV[-j & MASK] * N) * 4));
                    waves.add((float) omega);
                    waves.add((float) (x * chop));
                    waves.add((float) (z * chop));
                    waves.add((float) (k * chop));
                    waves.add((float) (ap * Math.cos(p)));
                    waves.add((float) (ap * Math.sin(p)));
                    waves.add((float) (an * Math.cos(n)));
                    waves.add((float) (an * Math.sin(n)));
                }
            }
            double scale = rms / Math.sqrt(variance);
            float[] out = new float[waves.size()];
            for (int w = 0; w < out.length; w++) out[w] = waves.get(w);
            for (int w = 0; w < out.length; w += 10)
                for (int c = 6; c < 10; c++) out[w + c] *= (float) scale;
            return out;
        }

        private static double directional(double span, double x, double z) {
            double along = Math.max(0, z * 0.935 - x * 0.355);
            double cross = Math.max(0, z * 0.46 + x * 0.888);
            return Math.pow(along, span > 100 ? 6 : 3.7) + 0.23 * Math.pow(cross, 5) + 0.012;
        }

        public void update(double time, double dt, double scale) {
            float[] m = modes;
            float[] a = data;
            java.util.Arrays.fill(a, 0f);
            for (int q = 0; q < m.length; q += 10) {
                int p = (int) m[q];
                int n = (int) m[q + 1];
                double angle = time * m[q + 2];
                double c = Math.cos(angle) * scale;
                double s = Math.sin(angle) * scale;
                double hr = (m[q + 6] + m[q + 8]) * c + (m[q + 7] + m[q + 9]) * s;
                double hi = (m[q + 7] - m[q + 9]) * c + (m[q + 8] - m[q + 6]) * s;
                double x = m[q + 3];
                double z = m[q + 4];
                double compress = m[q + 5];
                a[p] = (float) (hr * (1 - x));
                a[p + 1] = (float) (hi * (1 - x));
                a[n] = (float) (hr * (1 + x));
                a[n + 1] = (float) (-hi * (1 + x));
                a[p + 2] = (float) (-hi * (z + compress));
                a[p + 3] = (float) (hr * (z + compress));
                a[n + 2] = (float) (-hi * (z - compress));
                a[n + 3] = (float) (-hr * (z - compress));
            }
            inverseFFT(a, 4, N * 4);
            inverseFFT(a, N * 4, 4);
            double decay = Math.exp(-dt / life);
            for (int i = 0; i < CELLS; i++) {
                int k = i * 4 + 3;
                double live = Rules.clamp((a[k] - breaking) * 3.6, 0, 1);
                white[i] = (float) Math.max(white[i] * decay, live);
                a[k] = white[i];
            }
        }

        public double height(double x, double z, int iterations) {
            double scale = N / span;
            float[] a = data;
            double x0 = x * scale, z0 = z * scale;
            double u = x0, v = z0;
            for (int i = 0; ; i++) {
                int ix = (int) Math.floor(u), iz = (int) Math.floor(v);
                double fx = u - ix, fz = v - iz;
                int x1 = (ix & MASK) * 4, x2 = ((ix + 1) & MASK) * 4;
                int z1 = (iz & MASK) * N * 4, z2 = ((iz + 1) & MASK) * N * 4;
                int p = z1 + x1, q = z1 + x2, r = z2 + x1, s = z2 + x2;
                double w = (1 - fx) * (1 - fz), b = fx * (1 - fz);
                double c = (1 - fx) * fz, d = fx * fz;
                if (i == iterations) return a[p] * w + a[q] * b + a[r] * c + a[s] * d;
                u = x0 - scale * (a[p + 1] * w + a[q + 1] * b + a[r + 1] * c + a[s + 1] * d);
                v = z0 - scale * (a[p + 2] * w + a[q + 2] * b + a[r + 2] * c + a[s + 2] * d);
            }
        }

        public double smoothHeight(double x, double z) {
            int iterations = 3;
            double scale = N / span;
            double x0 = x * scale, z0 = z * scale;
            float[] a = data;
            double u = x0, v = z0;
            for (int i = 0; ; i++) {
                int ix = (int) Math.floor(u), iz = (int) Math.floor(v);
                cubicBasis(u - ix, weights, 0);
                cubicBasis(v - iz, weights, 4);
                double dx = 0, dz = 0, h = 0;
                for (int j = 0; j < 4; j++) {
                    int row = ((iz + j - 1) & MASK) * N;
                    double wz = weights[4 + j];
                    for (int k = 0; k < 4; k++) {
                        int p = (row + ((ix + k - 1) & MASK)) * 4;
                        double w = wz * weights[k];
                        if (i == iterations) h += w * a[p];
                        else {
                            dx += w * a[p + 1];
                            dz += w * a[p + 2];
                        }
                    }
                }
                if (i == iterations) return h;
                u = x0 - scale * dx;
                v = z0 - scale * dz;
            }
        }

        private static void cubicBasis(double t, double[] out, int offset) {
            double s = 1 - t;
            out[offset] = (s * s * s) / 6;
            out[offset + 1] = (4 - 6 * t * t + 3 * t * t * t) / 6;
            out[offset + 2] = (4 - 6 * s * s + 3 * s * s * s) / 6;
            out[offset + 3] = (t * t * t) / 6;
        }
    }

    /** Gelombang raksasa: port RogueWave web. */
    public static final class RogueWave {
        public double x = 0, z = 0, nx = 0, nz = -1;
        public double distance = 0, amplitude = 0, phase = 0;
        private double spacing = 6350;
        private int seed = 0;
        private double leading = 0;
        private double current = Double.NaN;
        private double peak = 0, offset = 0;

        public void setWeather(int seed) {
            Rules.Rand rand = new Rules.Rand(seed);
            double angle = rand.next() * Rules.TAU;
            nx = Math.sin(angle);
            nz = -Math.cos(angle);
            x = rand.next() * 800 - 400;
            z = rand.next() * 800 - 400;
            spacing = 4800 + rand.next() * 3450;
            leading = spacing * (0.24 + 0.52 * rand.next());
            this.seed = seed;
            current = Double.NaN;
        }

        public double update(double t, double px, double pz) {
            double along = (px - x) * nx + (pz - z) * nz;
            double lead = leading - 29 * t;
            double id = Math.round((along - lead) / spacing);
            if (id != current) {
                Rules.Rand rand = new Rules.Rand(seed ^ ((int) id * 0x51d7348d));
                peak = 121 + 23 * rand.next();
                offset = spacing * (rand.next() - 0.5) * 0.28;
                current = id;
            }
            distance = lead + id * spacing + offset;
            phase = t * 0.41;
            double d = along - distance;
            amplitude = peak * (1 - Rules.smooth(710, 1220, Math.abs(d)));
            return 0.13 * (1 - Rules.smooth(175, 550, Math.abs(d)))
                    + 0.87 * Math.exp(-Math.pow(d + 31, 2) / 15600);
        }

        public double bend(double s) {
            return 12 * Math.sin(0.018 * s + phase * 0.4) + 3.6 * Math.sin(0.063 * s - phase);
        }

        public double height(double px, double pz) {
            if (amplitude == 0) return 0;
            double dx = px - x, dz = pz - z;
            double s = dz * nx - dx * nz;
            double d = dx * nx + dz * nz - distance + bend(s);
            if (d < -360 || d > 570) return 0;
            double ridge = 0.96 + 0.092 * Math.sin(s * 0.025 - phase * 0.55)
                    + 0.029 * Math.sin(s * 0.088 + phase);
            double a = d / (d < 0 ? 78 : 136);
            double b = (d + 129) / 59;
            double c = (d - 212) / 87;
            return amplitude * (ridge * Math.exp(-a * a)
                    - 0.122 * Math.exp(-b * b) - 0.054 * Math.exp(-c * c));
        }
    }

    public final RogueWave rogue = new RogueWave();
    public final WaveBand swell = new WaveBand(318, 7.7, 198, 1.98, 0.84, 0.324, 1.75, 79, 4185);
    public final WaveBand chop = new WaveBand(43.7, 1.07, 10.8, 0.132, 1.23, 0.35, 0.81, 53, 5667);
    public final WaveBand ripple = new WaveBand(5.97, 0.148, 1.6, 0.015, 1.08, 0.36, 0.26, 19, 77);
    public double surge = 0;
    public double stormBoost = 1;

    private int frameCount = 0;

    public void update(double t, double dt) {
        frameCount++;
        surge = Rules.smooth(-0.83, 0.95,
                Math.cos(t * 0.177 + 0.7) * 0.84 + Math.cos(t * 0.318 - 0.24) * 0.34);
        swell.update(t, dt, (0.68 + surge * 0.73) * stormBoost);
        chop.update(t, dt, (0.95 + surge * 0.18) * (0.7 + stormBoost * 0.3));
        // Ripple kecil: perbarui selang-seling (fase berbasis waktu, tanpa drift).
        if ((frameCount & 1) == 0) ripple.update(t, dt * 2, 0.94 + surge * 0.12);
    }

    public double height(double x, double z) {
        return swell.smoothHeight(x, z) + chop.height(x, z, 1) + rogue.height(x, z);
    }
}
