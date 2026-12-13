package id.my.sbmedia.stormpassage;

/**
 * Aturan misi murni + telegraph — port dari src/mission/rules.ts dan
 * src/simulation/math.ts versi web. Bearing kompas: 0 = utara (-Z),
 * 90 = timur (+X). Tanpa dependensi Android; diuji di JVM.
 */
public final class Rules {
    private Rules() {}

    public static final double TAU = Math.PI * 2;

    public static double clamp(double x, double lo, double hi) {
        return Math.max(lo, Math.min(hi, x));
    }
    public static float clampF(float x, float lo, float hi) {
        return Math.max(lo, Math.min(hi, x));
    }
    public static double damp(double x, double target, double rate, double dt) {
        return x + (target - x) * (1 - Math.exp(-rate * dt));
    }
    public static double smooth(double a, double b, double x) {
        double t = clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Stream acak deterministik yang sama dengan randomStream() web. */
    public static final class Rand {
        private int seed;
        public Rand(int seed) { this.seed = seed; }
        public double next() {
            seed = seed + 0x6d2b79f5;
            int t = (seed ^ (seed >>> 15)) * (1 | seed);
            t = (t + ((t ^ (t >>> 7)) * (61 | t))) ^ t;
            return ((t ^ (t >>> 14)) & 0xffffffffL) / 4294967296.0;
        }
    }

    public static double wrapAngle(double a) {
        double r = a % TAU;
        if (r > Math.PI) r -= TAU;
        if (r < -Math.PI) r += TAU;
        return r;
    }

    public static double bearingDeg(double fromX, double fromZ, double toX, double toZ) {
        double deg = Math.atan2(toX - fromX, -(toZ - fromZ)) * 180 / Math.PI;
        return (deg + 360) % 360;
    }

    public static double headingDeg(double heading) {
        return (((heading * 180 / Math.PI) % 360) + 360) % 360;
    }

    public static double relativeBearingDeg(double heading, double fromX, double fromZ,
                                            double toX, double toZ) {
        double target = Math.atan2(toX - fromX, -(toZ - fromZ));
        return wrapAngle(target - heading) * 180 / Math.PI;
    }

    public static String distanceCategory(double distance) {
        if (distance > 600) return "sangat jauh";
        if (distance > 300) return "jauh";
        if (distance > 120) return "mendekat";
        return "dekat";
    }

    public static String relativeDirection(double relDeg) {
        double a = Math.abs(relDeg);
        String side = relDeg >= 0 ? "kanan" : "kiri";
        if (a < 18) return "lurus di depan";
        if (a < 55) return "depan " + side;
        if (a < 110) return "samping " + side;
        if (a < 155) return "belakang " + side;
        return "di belakang";
    }

    public static final class Difficulty {
        public final String id, label;
        public final double leakRate, fuel, pulseInterval, hypothermia;
        public final double[] stormBoost;
        Difficulty(String id, String label, double leak, double fuel, double pulse,
                   double hypo, double[] boost) {
            this.id = id; this.label = label; leakRate = leak; this.fuel = fuel;
            pulseInterval = pulse; hypothermia = hypo; stormBoost = boost;
        }
    }

    public static final Difficulty BADAI = new Difficulty("badai", "Badai",
            0.055, 100, 12, 11 * 60, new double[]{1, 1.12, 1.25, 1.4});
    public static final Difficulty TOPAN = new Difficulty("topan", "Topan",
            0.08, 86, 16, 10 * 60, new double[]{1.1, 1.22, 1.36, 1.52});

    public static double netLeakPerSecond(double leakRate, double speed, double pumpFactor) {
        double pump = speed < 8 ? 0.65
                : speed < 14 ? 0.65 - ((speed - 8) / 6) * 0.5
                : 0.15 - Math.min(0.15, (speed - 14) * 0.03);
        return leakRate * pumpFactor * (1 - Math.max(0, pump));
    }

    public static double slamDamagePerSecond(double impact, double speed) {
        double excess = Math.max(0, impact - 0.5);
        if (excess == 0 || speed < 9) return 0;
        return excess * excess * speed * 0.34;
    }

    public static double rollDamagePerSecond(double roll) {
        return Math.max(0, Math.abs(roll) - 0.58) * 1.6;
    }

    public static double fuelBurnPerSecond(double throttle) {
        double ahead = Math.max(0, throttle);
        double astern = Math.max(0, -throttle);
        return 0.012 + 0.5 * Math.pow(ahead, 2.2) + 0.12 * astern;
    }

    public static double heatDeltaPerSecond(double throttle, boolean overheated) {
        if (throttle > 0.72) return (throttle - 0.72) * 26;
        if (throttle > 0.55) return (throttle - 0.55) * 3 - 0.6;
        return overheated ? -3.2 : -4.5;
    }

    public static double thrustCap(double fuel, boolean overheated) {
        if (fuel <= 0) return 0;
        return overheated ? 0.42 : 1;
    }

    // RescueState: 0 far, 1 approach, 2 holding, 3 tooFast, 4 collision
    public static int rescueState(double distance, double speed) {
        double v = Math.abs(speed);
        if (distance <= 14 && v > 8) return 4;
        if (distance <= 18 && v <= 5) return 2;
        if (distance <= 18) return 3;
        if (distance <= 60) return 1;
        return 0;
    }

    public static double rogueDamage(double alignment, double amplitudeScale) {
        double a = clamp(alignment, -1, 1);
        double base = a > 0.7 ? 1.2 : a > 0.35 ? 3.5 : a > -0.35 ? 9 : 6;
        return base * clamp(amplitudeScale, 0.5, 1.4);
    }

    public static double reefDamage(double speed) {
        return 2.5 + Math.abs(speed) * 0.55;
    }

    public static final class Score {
        public final int score; public final String rank;
        Score(int s, String r) { score = s; rank = r; }
    }

    public static Score scoreRun(boolean won, int rescued, double hull, double fuel,
                                 double seconds, double hypothermia) {
        if (!won) return new Score((int) Math.round(rescued * 400 + Math.max(0, hull) * 2), "—");
        double timeBonus = Math.max(0, hypothermia - seconds) * 1.5;
        int score = (int) Math.round(3000 + hull * 22 + fuel * 14 + timeBonus);
        String rank = score >= 5600 ? "S" : score >= 4800 ? "A" : score >= 4000 ? "B" : "C";
        return new Score(score, rank);
    }

    public static double headingDiffDeg(double a, double b) {
        double d = Math.abs(((a - b) % 360 + 360) % 360);
        return d > 180 ? 360 - d : d;
    }

    // ScanState: 0 far, 1 approach, 2 scanning, 3 tooFast
    public static int scanState(double distance, double speed, double radius) {
        double v = Math.abs(speed);
        if (distance <= radius && v <= 4.5) return 2;
        if (distance <= radius) return 3;
        if (distance <= radius * 3) return 1;
        return 0;
    }

    // DockState: 0 far, 1 approach, 2 docking, 3 tooFast, 4 misaligned
    public static int dockState(double distance, double speed, double headingDiff, double radius) {
        double v = Math.abs(speed);
        if (distance > radius) return distance <= radius * 3 ? 1 : 0;
        if (v > 4) return 3;
        if (headingDiff > 38) return 4;
        return 2;
    }

    public static double towTension(double distance, double restLength, double relativeSpeed,
                                    double acceleration, double roll, double towPower) {
        double stretch = Math.max(0, distance - restLength) / restLength;
        double raw = stretch * 2.4
                + Math.max(0, Math.abs(relativeSpeed) - 3) * 0.09
                + Math.max(0, Math.abs(acceleration) - 1.2) * 0.16
                + Math.max(0, Math.abs(roll) - 0.45) * 0.9;
        return raw / Math.max(0.3, towPower);
    }

    public static double cargoDamagePerSecond(double impact, double speed, double roll) {
        double slam = Math.pow(Math.max(0, impact - 0.45), 2) * Math.abs(speed) * 0.55;
        double rollDmg = Math.max(0, Math.abs(roll) - 0.5) * 2.2;
        double speedDmg = Math.max(0, Math.abs(speed) - 13) * 0.06;
        return slam + rollDmg + speedDmg;
    }

    public static boolean gatePassed(double distance, double radius) {
        return distance <= radius;
    }

    public static boolean salvageCollected(double distance, double speed) {
        return distance <= 13 && Math.abs(speed) <= 16;
    }

    public static String rankFromFraction(double fraction) {
        return fraction >= 0.85 ? "S" : fraction >= 0.68 ? "A" : fraction >= 0.48 ? "B" : "C";
    }

    // --- Telegraph gas menetap 8 tingkat, sama seperti web ---
    public static final String[] TELEGRAPH_LABEL = {
        "Mundur Penuh", "Mundur Setengah", "Mundur Pelan", "Stop",
        "Maju Sangat Pelan", "Maju Pelan", "Maju Setengah", "Maju Penuh",
    };
    public static final String[] TELEGRAPH_SHORT = {
        "M.PENUH", "M.SETENGAH", "M.PELAN", "STOP",
        "S.PELAN", "PELAN", "SETENGAH", "PENUH",
    };
    public static final double[] TELEGRAPH_THRUST = {-1, -0.55, -0.28, 0, 0.18, 0.38, 0.62, 1};
    public static final int TELEGRAPH_STOP = 3;
    public static final int TELEGRAPH_START = 5; // Maju Pelan

    public static int telegraphStep(int index, int direction) {
        return (int) clamp(index + Integer.signum(direction), 0, TELEGRAPH_THRUST.length - 1);
    }

    /** Posisi tuas tunggal 0 (bawah/Mundur Penuh) .. 1 (atas/Maju Penuh) -> detent snap. */
    public static int telegraphIndexForFrac(double frac) {
        return (int) Math.round(clamp(frac, 0, 1) * (TELEGRAPH_THRUST.length - 1));
    }

    public static double telegraphThrust(int index) {
        return TELEGRAPH_THRUST[(int) clamp(index, 0, TELEGRAPH_THRUST.length - 1)];
    }
}
