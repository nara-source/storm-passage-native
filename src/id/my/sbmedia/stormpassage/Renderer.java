package id.my.sbmedia.stormpassage;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.HashMap;
import java.util.Map;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Renderer OpenGL ES 3.0: shader dimuat dari file assets/shaders/*.glsl
 * (adaptasi GLSL ES 3.0 dari shader web asli) dan tekstur asli web
 * dibundel sebagai file di assets/textures/ lalu disampling sungguhan:
 * sky.jpg (langit), foam.jpg (busa laut), metal.jpg (finish baja kapal),
 * spray.jpg (mask spray haluan). Laut FFT swell/chop/ripple + gelombang
 * raksasa analitik, mesh Yard asli dari assets/geo/*.spg, hujan + spray
 * partikel, flare penanda, sorot mercusuar, tali tunda.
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
    // Tekstur asli web dari assets/textures/*.jpg (decode -> GL texture).
    private int texSky = 0, texFoam = 0, texSteel = 0, texSpray = 0;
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

    // ---------- shader + tekstur dari file aset ----------
    /** Baca file teks dari assets (shader .glsl apa adanya di APK). */
    private String readAssetText(String path) {
        try (InputStream in = ctx.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("Gagal membaca aset " + path, e);
        }
    }

    /** Muat shader dari assets/shaders/; baris "@include common.glsl" diganti isi common.glsl. */
    private String shaderSource(String file) {
        String src = readAssetText("shaders/" + file);
        if (src.contains("// @include common.glsl")) {
            src = src.replace("// @include common.glsl",
                    readAssetText("shaders/common.glsl"));
        }
        return src;
    }

    private int programFromFiles(String vertFile, String fragFile) {
        return program(shaderSource(vertFile), shaderSource(fragFile));
    }

    /**
     * Decode file gambar asli dari assets/textures/ menjadi tekstur GL
     * (mipmap + anisotropi bila tersedia, seperti loadMaps() web).
     */
    private int loadTextureAsset(String path, boolean repeat) {
        Bitmap bmp;
        try (InputStream in = ctx.getAssets().open(path)) {
            bmp = BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            throw new RuntimeException("Gagal decode tekstur aset " + path, e);
        }
        if (bmp == null) throw new RuntimeException("Tekstur aset kosong: " + path);
        int[] ids = new int[1];
        GLES30.glGenTextures(1, ids, 0);
        int tex = ids[0];
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex);
        int wrap = repeat ? GLES30.GL_REPEAT : GLES30.GL_CLAMP_TO_EDGE;
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER,
                GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER,
                GLES30.GL_LINEAR);
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0);
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
        bmp.recycle();
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
        return tex;
    }

    /** Ikat tekstur hasil decode file aset ke unit + uniform sampler shader. */
    private void bindTexture(int program, String sampler, int unit, int tex) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex);
        GLES30.glUniform1i(loc(program, sampler), unit);
    }

    // ---------- GL setup ----------
    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES30.glClearColor(0.02f, 0.035f, 0.06f, 1f);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glDepthFunc(GLES30.GL_LEQUAL);

        meshProgram = programFromFiles("mesh.vert.glsl", "mesh.frag.glsl");
        oceanProgram = programFromFiles("ocean.vert.glsl", "ocean.frag.glsl");
        skyProgram = programFromFiles("sky.vert.glsl", "sky.frag.glsl");
        pointProgram = programFromFiles("point.vert.glsl", "point.frag.glsl");
        flareProgram = programFromFiles("flare.vert.glsl", "flare.frag.glsl");
        simpleProgram = programFromFiles("simple.vert.glsl", "simple.frag.glsl");

        // Tekstur asli web apa adanya (file JPEG di assets/textures/):
        // foam + metal repeat (seperti loadMaps web), sky + spray clamp.
        texFoam = loadTextureAsset("textures/foam.jpg", true);
        texSteel = loadTextureAsset("textures/metal.jpg", true);
        texSky = loadTextureAsset("textures/sky.jpg", false);
        texSpray = loadTextureAsset("textures/spray.jpg", false);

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
        searchUniforms(skyProgram);
        bindTexture(skyProgram, "uSky", 0, texSky);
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
        bindTexture(oceanProgram, "uFoam", 3, texFoam);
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
        bindTexture(meshProgram, "uSteel", 0, texSteel);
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
        bindTexture(pointProgram, "uSpray", 0, texSpray);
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
