package id.my.sbmedia.stormpassage;

/** Matriks 4x4 column-major untuk OpenGL ES 3.0. */
public final class Mat {
    private Mat() {}

    public static float[] identity() {
        float[] m = new float[16];
        m[0] = m[5] = m[10] = m[15] = 1;
        return m;
    }

    public static float[] multiply(float[] a, float[] b) {
        float[] r = new float[16];
        for (int c = 0; c < 4; c++)
            for (int row = 0; row < 4; row++) {
                float s = 0;
                for (int k = 0; k < 4; k++) s += a[k * 4 + row] * b[c * 4 + k];
                r[c * 4 + row] = s;
            }
        return r;
    }

    public static float[] perspective(double fovDeg, double aspect, double near, double far) {
        float[] m = new float[16];
        double f = 1.0 / Math.tan(Math.toRadians(fovDeg) / 2);
        m[0] = (float) (f / aspect);
        m[5] = (float) f;
        m[10] = (float) ((far + near) / (near - far));
        m[11] = -1;
        m[14] = (float) (2 * far * near / (near - far));
        return m;
    }

    public static float[] lookAt(double ex, double ey, double ez,
                                 double tx, double ty, double tz,
                                 double ux, double uy, double uz) {
        double zx = ex - tx, zy = ey - ty, zz = ez - tz;
        double zl = Math.sqrt(zx * zx + zy * zy + zz * zz);
        zx /= zl; zy /= zl; zz /= zl;
        double xx = uy * zz - uz * zy, xy = uz * zx - ux * zz, xz = ux * zy - uy * zx;
        double xl = Math.sqrt(xx * xx + xy * xy + xz * xz);
        if (xl < 1e-6) { xx = 1; xy = 0; xz = 0; xl = 1; }
        xx /= xl; xy /= xl; xz /= xl;
        double yx = zy * xz - zz * xy, yy = zz * xx - zx * xz, yz = zx * xy - zy * xx;
        float[] m = identity();
        m[0] = (float) xx; m[4] = (float) xy; m[8] = (float) xz;
        m[1] = (float) yx; m[5] = (float) yy; m[9] = (float) yz;
        m[2] = (float) zx; m[6] = (float) zy; m[10] = (float) zz;
        m[12] = (float) -(xx * ex + xy * ey + xz * ez);
        m[13] = (float) -(yx * ex + yy * ey + yz * ez);
        m[14] = (float) -(zx * ex + zy * ey + zz * ez);
        return m;
    }

    public static float[] translate(double x, double y, double z) {
        float[] m = identity();
        m[12] = (float) x; m[13] = (float) y; m[14] = (float) z;
        return m;
    }

    public static float[] scale(double x, double y, double z) {
        float[] m = identity();
        m[0] = (float) x; m[5] = (float) y; m[10] = (float) z;
        return m;
    }

    public static float[] rotateX(double a) {
        float[] m = identity();
        double c = Math.cos(a), s = Math.sin(a);
        m[5] = (float) c; m[6] = (float) s; m[9] = (float) -s; m[10] = (float) c;
        return m;
    }

    public static float[] rotateY(double a) {
        float[] m = identity();
        double c = Math.cos(a), s = Math.sin(a);
        m[0] = (float) c; m[2] = (float) -s; m[8] = (float) s; m[10] = (float) c;
        return m;
    }

    public static float[] rotateZ(double a) {
        float[] m = identity();
        double c = Math.cos(a), s = Math.sin(a);
        m[0] = (float) c; m[1] = (float) s; m[4] = (float) -s; m[5] = (float) c;
        return m;
    }

    /** Euler YXZ seperti Three.js: R = Ry(yaw) * Rx(pitch) * Rz(roll). */
    public static float[] eulerYXZ(double pitch, double yaw, double roll) {
        return multiply(rotateY(yaw), multiply(rotateX(pitch), rotateZ(roll)));
    }

    /** Model kapal/prop: translasi * eulerYXZ(pitch, -heading, roll) [* skala]. */
    public static float[] model(double x, double y, double z,
                                double pitch, double heading, double roll) {
        return multiply(translate(x, y, z), eulerYXZ(pitch, -heading, roll));
    }

    public static double[] transformPoint(float[] m, double x, double y, double z) {
        return new double[]{
            m[0] * x + m[4] * y + m[8] * z + m[12],
            m[1] * x + m[5] * y + m[9] * z + m[13],
            m[2] * x + m[6] * y + m[10] * z + m[14],
        };
    }

    public static double[] transformDir(float[] m, double x, double y, double z) {
        return new double[]{
            m[0] * x + m[4] * y + m[8] * z,
            m[1] * x + m[5] * y + m[9] * z,
            m[2] * x + m[6] * y + m[10] * z,
        };
    }
}
