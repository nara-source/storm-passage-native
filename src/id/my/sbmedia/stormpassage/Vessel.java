package id.my.sbmedia.stormpassage;

/**
 * Fisika kapal — port dari src/simulation/vessel.ts versi web:
 * probe buoyancy 24 titik, pitch/roll/heave teredam, slam, drift.
 * Haluan -Z, heading kompas radian (course x = sin(h), z = -cos(h)).
 */
public final class Vessel {
    public static final double SPEED_SCALE = 1.75;

    private static final double[][] PROBES = buildProbes();
    private static final double AREA, MOMENT_X, MOMENT_Z;

    static {
        double area = 0, mx = 0, mz = 0;
        for (double[] p : PROBES) {
            area += p[2];
            mx += p[2] * p[0] * p[0];
            mz += p[2] * p[1] * p[1];
        }
        AREA = area; MOMENT_X = mx; MOMENT_Z = mz;
    }

    private static double[][] buildProbes() {
        double[][] stations = {
            {5.55, 1.7, 0.94}, {3.42, 1.86, 1.06}, {1.18, 1.9, 1.1},
            {-1.18, 1.8, 1.1}, {-3.42, 1.52, 1.06}, {-5.55, 0.78, 0.94},
        };
        double[] ratios = {-1, -0.39, 0.39, 1};
        double[][] probes = new double[stations.length * ratios.length][3];
        int i = 0;
        for (double[] st : stations)
            for (double ratio : ratios)
                probes[i++] = new double[]{st[1] * ratio, st[0], st[2]};
        return probes;
    }

    public double x = 0, y = 0, z = 0;
    public double speed = 8.6 * SPEED_SCALE;
    public double throttle = 0.54;
    public double rudder = 0;
    public double heading = 0;
    public double yawRate = 0;
    public double pitch = 0, roll = 0;
    public double heaveVelocity = 0;
    private double pitchRate = 0, rollRate = 0;
    private double drift = 0, level = 0, bowWater = 0, previousDepth = 0, carrier = 0;
    private boolean initialized = false;
    private boolean autoCruise = true;
    public double impact = 0, slam = 0, bowContact = 0;
    public double courseX = 0, courseZ = 0;

    public void reset(double px, double pz, double headingRad, double startSpeed) {
        x = px; z = pz;
        heading = headingRad;
        speed = startSpeed;
        throttle = 0;
        rudder = 0;
        yawRate = 0;
        initialized = false;
        autoCruise = false;
        impact = 0; slam = 0;
    }

    private void advance(double dt, double thrust, double turn) {
        if (thrust != 0) autoCruise = false;
        double command = autoCruise ? 0.54 : thrust;
        throttle = Rules.damp(throttle, command, command < throttle ? 3.8 : 2.4, dt);
        rudder = Rules.damp(rudder, turn, 4.8, dt);
        double throttleForce = throttle * (throttle < 0 ? 3.7 : 6.9);
        double entryDrag = speed > 0
                ? 0.47 * Rules.smooth(0.18, 0.48, pitch) + impact * 0.24 * bowContact : 0;
        double pace = speed / SPEED_SCALE;
        double drag = entryDrag + (pace < 0 ? 0.108 : 0.034) * Math.abs(pace) + 0.132;
        pace += (throttleForce
                - pace * (drag + Math.abs(rudder) * 0.069)
                - pitch * Math.min(4, Math.abs(pace) * 0.64)) * dt;
        speed = pace * SPEED_SCALE;
        double steer = Rules.clamp(Math.abs(pace) / 7, 0.155, 1.15);
        yawRate = Rules.damp(yawRate, rudder * steer * 0.48 * (pace < -0.28 ? -1 : 1), 2.6, dt);
        heading += yawRate * dt;
        drift = Rules.damp(drift, -pace * yawRate * 0.24 - roll * 1.72, 1.6, dt);
        double sine = Math.sin(heading), cosine = Math.cos(heading);
        courseX = (pace * sine + drift * cosine - 0.23) * SPEED_SCALE;
        courseZ = (-pace * cosine + drift * sine + 0.47) * SPEED_SCALE;
        x += courseX * dt;
        z += courseZ * dt;
    }

    private void followWave(Sea sea) {
        double c = sea.rogue.height(x, z);
        double change = c - carrier;
        carrier = c;
        y += change;
        level += change;
        bowWater += change;
    }

    public void step(double dt, Sea sea, double thrust, double turn) {
        advance(dt, thrust, turn);
        followWave(sea);
        double sn = Math.sin(heading), cs = Math.cos(heading);
        double steep = Rules.smooth(0, 18, Math.abs(carrier));
        double mean = 0, xx = 0, zz = 0, bow = 0;
        for (double[] probe : PROBES) {
            double px = probe[0], pz = probe[1], weight = probe[2];
            double h = sea.height(x + cs * px - sn * pz, z + sn * px + cs * pz);
            mean += weight * h;
            xx += weight * px * h;
            zz += weight * pz * h;
            if (pz < -5) bow += h * 0.25;
        }
        double water = mean / AREA;
        double planing = Rules.smooth(3, 12, speed / SPEED_SCALE);
        double targetLevel = water - 0.153 + planing * 0.082;
        double targetPitch = Rules.clamp(
                Math.atan(-zz / MOMENT_Z) * 0.94 + planing * 0.058,
                -0.52 - 0.49 * steep, 0.55 + 0.5 * steep);
        double targetRoll = Rules.clamp(
                Math.atan(xx / MOMENT_X) * 0.76 - ((yawRate * speed) / SPEED_SCALE) * 0.037,
                -0.72 - 0.24 * steep, 0.72 + 0.24 * steep);
        if (!initialized) {
            y = level = targetLevel;
            pitch = targetPitch;
            roll = targetRoll;
            bowWater = bow;
            previousDepth = bow - y - 5.55 * Math.sin(pitch);
            initialized = true;
        }
        double dtSafe = Math.max(0.001, dt);
        double rise = Rules.clamp((targetLevel - level) / dtSafe, -9, 9);
        double slammingSpeed = (bow - bowWater) / dtSafe - heaveVelocity - 5.55 * pitchRate;
        bowWater = bow;
        level = targetLevel;
        int steps = Math.max(1, (int) Math.ceil(dt * 100));
        double h = dt / steps;
        for (int i = 0; i < steps; i++) {
            double submerged = targetLevel - y;
            double lift = submerged * 88 + (rise * 0.69 - heaveVelocity) * 12.7;
            heaveVelocity += Rules.clamp(lift,
                    -9.81 - 13 * Rules.smooth(0.1, 1.2, -submerged), 38) * h;
            heaveVelocity = Rules.clamp(heaveVelocity, -10.5, 8.5);
            y += heaveVelocity * h;
            double deflection = targetPitch - pitch;
            pitchRate += (deflection * 77 - pitchRate * 11.45) * h;
            rollRate += ((targetRoll - roll) * 34 - rollRate * 6.1) * h;
            pitch += pitchRate * h;
            roll += rollRate * h;
        }
        double separation = y - targetLevel;
        if (separation > 0.54) {
            double excess = separation - 0.54;
            double tension = 1 - Math.exp(-12 * dt * excess);
            y -= excess * tension;
            heaveVelocity = Rules.damp(heaveVelocity, Math.min(rise, 0), tension * 22, dt);
        }
        if (y < targetLevel - 0.67) {
            y = targetLevel - 0.67;
            heaveVelocity = Math.max(heaveVelocity, Math.min(4, rise * 0.55));
        }
        double depth = bow - y - 5.55 * Math.sin(pitch);
        double reentry = Rules.smooth(-0.97, 0.12, depth);
        bowContact = Rules.smooth(-1.4, -0.25, depth);
        slam = Math.max(0, Rules.smooth(1.9, 10, slammingSpeed) * reentry
                * Rules.smooth(0, 0.3, depth - previousDepth + 0.16));
        impact = Math.max(slam, impact * Math.exp(-dt * 3.1));
        previousDepth = depth;
    }

    /** Titik lokal kapal (haluan -Z) ke dunia, euler YXZ (pitch, -heading, roll). */
    public double[] local(double lx, double ly, double lz) {
        // R = Ry(-heading) * Rx(pitch) * Rz(roll)
        double cx = Math.cos(pitch), sx = Math.sin(pitch);
        double cy = Math.cos(-heading), sy = Math.sin(-heading);
        double cz = Math.cos(roll), sz = Math.sin(roll);
        double x1 = cz * lx - sz * ly;
        double y1 = sz * lx + cz * ly;
        double z1 = lz;
        double x2 = x1;
        double y2 = cx * y1 - sx * z1;
        double z2 = sx * y1 + cx * z1;
        double x3 = cy * x2 + sy * z2;
        double y3 = y2;
        double z3 = -sy * x2 + cy * z2;
        return new double[]{x + x3, y + y3, z + z3};
    }
}
