package id.my.sbmedia.stormpassage;

/**
 * Keadaan permainan yang dibagi renderer GL, HUD sentuh, dan Activity:
 * simulasi misi, laut, input kemudi/telegraph, kamera, petir.
 * Tanpa dependensi Android/GL agar logikanya jelas dan bisa diuji.
 */
public final class Engine {
    public final Sea sea = new Sea();
    public final MissionSim sim;
    public final int seed;

    // Input
    public int telegraph = Rules.TELEGRAPH_START;
    public double rudderInput = 0; // -1..1, hanya belok
    public boolean paused = false;
    public boolean soundOn = true;
    public boolean lightningOn = true;

    // Kamera
    public boolean bridgePov = false;
    public double lookYaw = 0, lookPitch = -0.02;
    public double chaseYaw = 0.623, chaseTilt = 0.093, chaseRange = 18.65;
    /** FOV vertikal POV nakhoda: rasa awal ±52° (pelebaran 78° dibatalkan user). */
    public static final double BRIDGE_FOV = 52;
    public double bridgeFov = BRIDGE_FOV;
    public double blend = 0; // 0 chase, 1 bridge
    private double curLookYaw = 0, curLookPitch = -0.02;
    private double curChaseYaw = 0.623, curChaseTilt = 0.093, curChaseRange = 18.65;
    private double trackHeading = 0, camHeight = 0, camLift = 0;
    private boolean camStarted = false;

    public double time = 0;
    public String quality = "auto";

    // Petir
    public double flash = 0;
    public double boltX = 0.3, boltY = 0.45, boltZ = -0.84;
    private double nextStrike = 3.5;
    private double strikeStart = -10;
    private final Rules.Rand lightningRand;
    public interface ThunderListener { void onThunder(double delaySec, double strength); }
    public ThunderListener thunderListener = null;

    public interface EndListener { void onMissionEnd(MissionSim.EndResult result); }
    public EndListener endListener = null;
    private boolean endDelivered = false;

    public Engine(int seed) {
        this.seed = seed;
        sim = new MissionSim(seed);
        sea.rogue.setWeather(seed);
        lightningRand = new Rules.Rand(seed ^ 0x243f6a88);
    }

    public void startMission(String missionId, Catalog.Ship ship,
                             Rules.Difficulty diff, boolean startBridge) {
        sim.start(missionId, ship, diff, time);
        telegraph = Rules.TELEGRAPH_START;
        rudderInput = 0;
        paused = false;
        endDelivered = false;
        bridgePov = startBridge;
        blend = startBridge ? 1 : 0;
        lookYaw = 0; lookPitch = -0.02;
        curLookYaw = 0; curLookPitch = -0.02;
        bridgeFov = BRIDGE_FOV;
        chaseYaw = 0.623; chaseTilt = 0.093; chaseRange = 18.65;
        curChaseYaw = chaseYaw; curChaseTilt = chaseTilt; curChaseRange = chaseRange;
        trackHeading = sim.vessel.heading;
        camStarted = false;
        sea.stormBoost = 1;
    }

    public void togglePov() {
        bridgePov = !bridgePov;
        if (bridgePov) { lookYaw = 0; lookPitch = -0.02; bridgeFov = BRIDGE_FOV; }
    }

    public void pan(double dx, double dy) {
        if (bridgePov) {
            lookYaw = Rules.clamp(lookYaw - dx * 0.0038, -2.25, 2.25);
            lookPitch = Rules.clamp(lookPitch - dy * 0.0032, -0.58, 0.62);
        } else {
            chaseYaw -= dx * 0.0047;
            chaseTilt = Rules.clamp(chaseTilt + dy * 0.0038, -0.179, 1.31);
        }
    }

    /** delta > 0 = zoom out (pinch menyempit / scroll turun). */
    public void zoom(double delta) {
        if (bridgePov) {
            bridgeFov = Rules.clamp(bridgeFov * Math.exp(Rules.clamp(delta, -1, 1) * 0.55), 30, 64);
        } else {
            chaseRange = Rules.clamp(chaseRange * Math.exp(Rules.clamp(delta, -1, 1)), 8.8, 55);
        }
    }

    public void step(double dtRaw) {
        if (paused) return;
        double dt = Math.min(dtRaw, 0.05);
        if (dt <= 0) return;
        time += dt;
        sea.rogue.update(time, sim.vessel.x, sim.vessel.z);
        sea.update(time, dt);
        if (sim.mode.equals("running")) {
            double[] helm = sim.limitHelm(Rules.telegraphThrust(telegraph), rudderInput);
            sim.vessel.step(dt, sea, helm[0], helm[1]);
            sim.update(dt, sea, time, time);
            if (sim.mode.equals("ended") && sim.end != null && !endDelivered) {
                endDelivered = true;
                if (endListener != null) endListener.onMissionEnd(sim.end);
            }
        } else {
            // Dashboard/akhir: laut tetap hidup di belakang.
            sim.vessel.step(dt, sea, 0.38 * sim.ship.thrustScale, 0);
        }
        updateLightning(dt);
        // Kamera halus
        blend = Rules.damp(blend, bridgePov ? 1 : 0, 4.6, dt);
        curLookYaw = Rules.damp(curLookYaw, lookYaw, 14, dt);
        curLookPitch = Rules.damp(curLookPitch, lookPitch, 14, dt);
        curChaseYaw = Rules.damp(curChaseYaw, chaseYaw, 19, dt);
        curChaseTilt = Rules.damp(curChaseTilt, chaseTilt, 18, dt);
        curChaseRange = Rules.damp(curChaseRange, chaseRange, 11, dt);
        trackHeading = dampAngle(trackHeading, sim.vessel.heading, 4.8, dt);
    }

    private static double dampAngle(double x, double target, double rate, double dt) {
        return x + Rules.wrapAngle(target - x) * (1 - Math.exp(-rate * dt));
    }

    private void updateLightning(double dt) {
        if (!lightningOn) { flash = 0; return; }
        if (time >= nextStrike) {
            strikeStart = time;
            double azimuth = lightningRand.next() * Rules.TAU;
            boltX = Math.sin(azimuth) * 0.88;
            boltZ = -Math.cos(azimuth) * 0.88;
            boltY = 0.35 + lightningRand.next() * 0.3;
            double len = Math.sqrt(boltX * boltX + boltY * boltY + boltZ * boltZ);
            boltX /= len; boltY /= len; boltZ /= len;
            nextStrike = time + 4 + lightningRand.next() * 8;
            if (thunderListener != null && soundOn)
                thunderListener.onThunder(0.4 + lightningRand.next() * 1.6,
                        0.5 + lightningRand.next() * 0.5);
        }
        double t = time - strikeStart;
        // Envelope kedip ganda seperti petir sungguhan.
        flash = Math.exp(-t * 22) + 0.75 * Math.exp(-Math.pow(t - 0.13, 2) / 0.0012)
                + 0.4 * Math.exp(-Math.pow(t - 0.31, 2) / 0.004);
        if (t > 1.2) flash = 0;
        flash = Rules.clamp(flash, 0, 1.15);
    }

    public static final class CameraPose {
        public double ex, ey, ez, tx, ty, tz, ux, uy, uz, fov;
    }

    /**
     * Pose kamera: chase luar + POV nakhoda ±52°, dibaur halus.
     * eye = titik mata kapal terpilih (layout interior asli).
     */
    public CameraPose cameraPose(double[] eye, double aspect) {
        Vessel v = sim.vessel;
        double baseFov = Rules.clamp(52 + (1.45 - aspect) * 20, 52, 68);
        // --- chase (port camera.ts) ---
        double a = curChaseYaw - trackHeading;
        double baseRange = sim.ship.cameraRange;
        double d = curChaseRange * (baseRange / 18.65)
                * Rules.clamp(0.52 / Math.max(0.4, aspect), 1, 1.5);
        double dist = d * Math.cos(curChaseTilt);
        double cx = v.x + dist * Math.sin(a);
        double cz = v.z + dist * Math.cos(a);
        double carrier = sea.rogue.height(v.x, v.z);
        double base = v.y - carrier;
        if (!camStarted) { camHeight = base; camStarted = true; }
        camHeight = Rules.damp(camHeight, base, 5.7, 1.0 / 60);
        double targetY = carrier + 2.53 + 0.55 * camHeight + 0.45 * base;
        double cameraY = carrier + 2.53 + camHeight * 0.81 + d * Math.sin(curChaseTilt);
        double floor = sea.height(cx, cz) + 1.04;
        double safety = floor;
        for (int i = 1; i <= 6; i++) {
            double t = i * 0.103;
            double hill = sea.height(cx + (v.x - cx) * t, cz + (v.z - cz) * t);
            double clearance = (hill + 0.65 - t * targetY) / (1 - t);
            safety = Math.max(safety, clearance);
        }
        double extra = Math.max(0, safety - cameraY);
        camLift = Rules.damp(camLift, extra, extra > camLift ? 11 : 2.7, 1.0 / 60);
        double chaseEy = Math.max(floor, cameraY + camLift);

        CameraPose pose = new CameraPose();
        double b = blend * blend * (3 - 2 * blend);
        if (b < 0.001) {
            pose.ex = cx; pose.ey = chaseEy; pose.ez = cz;
            pose.tx = v.x; pose.ty = targetY; pose.tz = v.z;
            pose.ux = 0; pose.uy = 1; pose.uz = 0;
            pose.fov = baseFov;
            return pose;
        }
        // --- bridge: titik mata/konsol seperti semula sebelum pelebaran,
        // FOV nakhoda ±52° (pinch zoom 30-64°, reset saat masuk POV). ---
        double[] eyeWorld = v.local(eye[0], eye[1], eye[2]);
        double shake = v.impact * 0.035;
        if (shake > 0.002) {
            eyeWorld[1] += Math.sin(time * 47) * shake;
            eyeWorld[0] += Math.cos(time * 39) * shake * 0.6;
        }
        float[] rot = Mat.eulerYXZ(v.pitch * 0.68 + curLookPitch,
                -v.heading + curLookYaw, v.roll * 0.65);
        double[] fwd = Mat.transformDir(rot, 0, 0, -1);
        double[] up = Mat.transformDir(rot, 0, 1, 0);
        double bx = eyeWorld[0], by = eyeWorld[1], bz = eyeWorld[2];
        pose.ex = cx + (bx - cx) * b;
        pose.ey = chaseEy + (by - chaseEy) * b;
        pose.ez = cz + (bz - cz) * b;
        double chaseTx = v.x, chaseTy = targetY, chaseTz = v.z;
        double bridgeTx = bx + fwd[0] * 30, bridgeTy = by + fwd[1] * 30, bridgeTz = bz + fwd[2] * 30;
        pose.tx = chaseTx + (bridgeTx - chaseTx) * b;
        pose.ty = chaseTy + (bridgeTy - chaseTy) * b;
        pose.tz = chaseTz + (bridgeTz - chaseTz) * b;
        pose.ux = up[0] * b;
        pose.uy = 1 + (up[1] - 1) * b;
        pose.uz = up[2] * b;
        pose.fov = baseFov + (bridgeFov - baseFov) * b;
        return pose;
    }
}
