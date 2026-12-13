package id.my.sbmedia.stormpassage;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Simulasi 6 misi — port aturan inti src/mission/mission.ts versi web
 * (layout acak berantai, denyut sinyal, tahan posisi, karang, gelombang
 * raksasa, skor/hadiah sama). Renderer membaca props/targets/flare dari sini.
 */
public final class MissionSim {
    public static final double START_X = -57, START_Z = -9.12;

    /** Objek dunia yang digambar renderer. mesh = nama aset geo tanpa .spg. */
    public static final class Prop {
        public String mesh;
        public double x, z, heading, lift, phase, y, pitch, roll;
        public boolean floater = true, visible = true;
        Prop(String mesh, double x, double z, double heading, double lift) {
            this.mesh = mesh; this.x = x; this.z = z;
            this.heading = heading; this.lift = lift;
            this.phase = (x * 0.37 + z * 0.53) % 6.28;
        }
    }

    public static final class Target {
        public double x, z, driftX, driftZ;
        public boolean done = false;
        public String name;
        public Prop prop;
        public int flareColor;
        public double flareY;
    }

    public static final class Rock {
        public double x, z, r, y, rot;
        Rock(double x, double z, double r, double y, double rot) {
            this.x = x; this.z = z; this.r = r; this.y = y; this.rot = rot;
        }
    }

    public static final class EndResult {
        public boolean won, countsAsWin;
        public String kicker, cause, rank;
        public int score, coins;
    }

    public final Vessel vessel = new Vessel();
    public Catalog.Ship ship = Catalog.SHIPS[0];
    public Catalog.Mission mission = Catalog.MISSIONS[0];
    public Rules.Difficulty difficulty = Rules.BADAI;

    public String mode = "idle"; // idle | running | ended
    public String phase = "";
    public final List<Prop> props = new ArrayList<>();
    public final List<Target> targets = new ArrayList<>();
    public final List<Rock> rocks = new ArrayList<>();
    public final List<double[]> gates = new ArrayList<>(); // x,z
    public final List<Target> crates = new ArrayList<>();

    public double hull = 100, fuel = 100, fuelMax = 100, heat = 20;
    public boolean overheated = false, invulnerable = false;
    public double elapsed = 0, timeLimit = 0;
    public String timerLabel = "";
    public String objective = "", pulseText = "", progressLabel = "";
    public double pulseAge = 99;
    public String warning = "";
    public String notice = "";
    public double noticeUntil = 0;
    public boolean holdVisible = false;
    public String holdLabel = "";
    public double holdProgress = 0;
    public String extraLabel = "";
    public double extraValue = -1;
    public boolean extraDanger = false;
    public int doneCount = 0, salvage = 0;
    public double cargo = 100;
    public double sonarCooldown = 0;
    public EndResult end = null;

    // Flare aktif untuk renderer (billboard aditif).
    public boolean flareVisible = false;
    public double flareX, flareY, flareZ, flareScale = 15, flareOpacity = 0;
    public int flareColor = 0xff8c3a;

    public boolean hasLighthouse = false;
    public double lighthouseX, lighthouseZ, beamAngle = 0;
    // Kapal NPC (cargo) dan kapal tunda.
    public Prop npcProp = null, towedProp = null;
    public boolean towHooked = false;
    public double towX, towZ, towHeading = 0, towTension = 0;
    public double harborX, harborZ, dockX, dockZ;

    private final int seed;
    private int runCount = 0;
    private double leakRate = 0, pumpFactor = 1;
    private double pulseTimer = 0, pulseInterval = 12;
    private double collisionCooldown = 0, reefCooldown = 0;
    private double capsizeTimer = 0, fuelEmptyTimer = 0;
    private double prevSpeed = 6, lastCommand = 0;
    private boolean justStarted = false, awarded = false;
    private final Set<String> warned = new HashSet<>();
    private double prevRogueD = 0;
    private boolean rogueWarned = false;
    private int frame = 0;
    // NPC state
    private double npcX, npcZ, npcVx, npcVz, npcT, npcAxisX, npcAxisZ;
    // Towed state
    private double towVx, towVz, towOverload = 0;

    public MissionSim(int seed) { this.seed = seed; }

    public void notify(String text, double durationMs, double nowSec) {
        notice = text;
        noticeUntil = nowSec + durationMs / 1000.0;
    }

    private void warnOnce(String key, String text, double durationMs, double now) {
        if (warned.contains(key)) return;
        warned.add(key);
        notify(text, durationMs, now);
    }

    private Prop prop(String kind, double x, double z, double heading, double lift) {
        Prop p = new Prop("prop_" + kind, x, z, heading, lift);
        props.add(p);
        return p;
    }

    private Prop shipProp(String shipId, double x, double z, double heading) {
        Prop p = new Prop("ship_" + shipId + "_full", x, z, heading, 0);
        props.add(p);
        return p;
    }

    private Target target(String kind, double x, double z, String name,
                          double driftX, double driftZ, int flareColor, double flareY) {
        Target t = new Target();
        t.x = x; t.z = z; t.driftX = driftX; t.driftZ = driftZ; t.name = name;
        t.flareColor = flareColor; t.flareY = flareY;
        t.prop = prop(kind, x, z, Math.atan2(driftX, -driftZ), 0.25);
        return t;
    }

    private void buildReef(double cx, double cz, double axisX, double axisZ,
                           double gapHalf, Rules.Rand rand, double span) {
        double perpX = -axisZ, perpZ = axisX;
        double gapOffset = (rand.next() - 0.5) * 150;
        double[][] rows = {{0, 15, 5}, {95, 26, 4}};
        for (double[] row : rows) {
            double along = row[0], step = row[1], baseR = row[2];
            for (double t = -span; t <= span; t += step + rand.next() * 9) {
                if (Math.abs(t - gapOffset) < gapHalf + (along != 0 ? 16 : 0)) continue;
                double jitter = (rand.next() - 0.5) * 42;
                double r = baseR + rand.next() * 6;
                double rx = cx + perpX * t + axisX * (along + jitter);
                double rz = cz + perpZ * t + axisZ * (along + jitter);
                rocks.add(new Rock(rx, rz, r, -r * 0.28, rand.next() * 3));
            }
        }
    }

    private void buildLighthouse(double x, double z) {
        Prop p = prop("lighthouse", x, z, 0, -1);
        p.floater = false;
        hasLighthouse = true;
        lighthouseX = x; lighthouseZ = z;
    }

    private void gateBuoys(double x, double z, double axisX, double axisZ, double halfGap) {
        double perpX = -axisZ, perpZ = axisX;
        prop("buoyRed", x - perpX * halfGap, z - perpZ * halfGap, 0, 0.2);
        prop("buoyGreen", x + perpX * halfGap, z + perpZ * halfGap, 0, 0.2);
    }

    public void start(String missionId, Catalog.Ship shipDef, Rules.Difficulty diff, double now) {
        mission = Catalog.missionById(missionId);
        ship = shipDef;
        difficulty = diff;
        runCount++;
        Rules.Rand rand = new Rules.Rand(seed ^ (runCount * 2654435761L == 0 ? 0
                : (int) (runCount * 2654435761L)) ^ 0x5eed);
        props.clear(); targets.clear(); rocks.clear(); gates.clear(); crates.clear();
        npcProp = null; towedProp = null; towHooked = false;
        hasLighthouse = false;
        doneCount = 0; holdProgress = 0; salvage = 0; cargo = 100;
        hull = 100; heat = 20; overheated = false; elapsed = 0;
        pumpFactor = 1;
        invulnerable = missionId.equals("free");
        awarded = false;
        warned.clear();
        collisionCooldown = 0; reefCooldown = 0; capsizeTimer = 0; fuelEmptyTimer = 0;
        pulseAge = 99; pulseTimer = 2.5; sonarCooldown = 0; extraValue = -1;
        warning = ""; flareVisible = false; end = null;
        fuelMax = ship.fuelCapacity * (missionId.equals("rescue") ? difficulty.fuel / 100 : 1);
        fuel = fuelMax;
        leakRate = missionId.equals("rescue") ? difficulty.leakRate
                : missionId.equals("free") ? 0 : 0.016;
        timeLimit = missionId.equals("rescue") ? difficulty.hypothermia
                : missionId.equals("explore") ? 9 * 60
                : missionId.equals("cargo") || missionId.equals("tow") ? 8 * 60
                : missionId.equals("courier") ? 270 : 0;
        pulseInterval = (missionId.equals("rescue") ? difficulty.pulseInterval
                : missionId.equals("courier") ? 6 : 10) * ship.pulseScale;
        timerLabel = missionId.equals("rescue") ? "Sebelum hipotermia"
                : missionId.equals("courier") ? "Serum rusak dalam"
                : missionId.equals("free") ? "Berlayar bebas" : "Sisa waktu misi";
        vessel.reset(START_X, START_Z, 0, 6);
        prevSpeed = 6;

        switch (missionId) {
            case "rescue": buildRescue(rand, now); break;
            case "explore": buildExplore(rand, now); break;
            case "cargo": buildCargo(rand, now); break;
            case "tow": buildTow(rand, now); break;
            case "courier": buildCourier(rand, now); break;
            default: buildFree(rand, now); break;
        }
        mode = "running";
        justStarted = true;
    }

    private List<double[]> chain(Rules.Rand rand, double[] legs, Double startAngle) {
        double angle = startAngle != null ? startAngle : rand.next() * Math.PI * 2;
        double x = START_X, z = START_Z;
        List<double[]> points = new ArrayList<>();
        for (double leg : legs) {
            angle += (rand.next() - 0.5) * 2.0;
            double dist = leg * (0.9 + rand.next() * 0.25);
            x += Math.sin(angle) * dist;
            z += -Math.cos(angle) * dist;
            points.add(new double[]{x, z, angle});
        }
        return points;
    }

    private void buildRescue(Rules.Rand rand, double now) {
        List<double[]> points = chain(rand, new double[]{880, 980, 1080}, null);
        for (int i = 0; i < points.size(); i++) {
            double[] p = points.get(i);
            double driftAngle = rand.next() * Math.PI * 2;
            double driftSpeed = 0.35 + rand.next() * 0.3;
            targets.add(target("lifeboat", p[0], p[1], "Sekoci " + (i + 1),
                    Math.sin(driftAngle) * driftSpeed - 0.18,
                    -Math.cos(driftAngle) * driftSpeed + 0.34, 0xff8c3a, 4));
        }
        double[] last = points.get(points.size() - 1);
        double angle = last[2] + (rand.next() - 0.5) * 1.6;
        double axisX = Math.sin(angle), axisZ = -Math.cos(angle);
        double dist = 980 * (0.9 + rand.next() * 0.25);
        harborX = last[0] + axisX * dist;
        harborZ = last[1] + axisZ * dist;
        buildReef(harborX - axisX * 270, harborZ - axisZ * 270, axisX, axisZ, 36, rand, 350);
        gateBuoys(harborX, harborZ, axisX, axisZ, 27);
        buildLighthouse(harborX + axisX * 110 - axisZ * 85, harborZ + axisZ * 110 + axisX * 85);
        phase = "rescue";
        progressLabel = "Sekoci 0/3";
        objective = "Sekoci 1 dari 3 — dengarkan denyut sinyal distress, lalu bernavigasilah dengan kompas";
        pulseText = "Menunggu denyut sinyal distress…";
        notify("Mesin hidup. Lambung bocor — jangan buang waktu.", 4200, now);
    }

    private void buildExplore(Rules.Rand rand, double now) {
        String[] names = {"Reruntuhan kuno", "Paus biru", "Gerombolan ubur-ubur",
                "Lonceng karam", "Bangkai kapal"};
        List<double[]> points = chain(rand, new double[]{680, 760, 820, 760, 840}, null);
        for (int i = 0; i < points.size(); i++)
            targets.add(target("anomaly", points.get(i)[0], points.get(i)[1], names[i],
                    0, 0, 0x39d5e8, 3.2));
        phase = "explore";
        progressLabel = "Anomali 0/5";
        objective = "Petakan 5 anomali — ping sonar, lalu merapat pelan untuk memindai";
        pulseText = "Sonar siap. Tekan tombol Sonar untuk ping pertama.";
        notify("Sonar hanya memberi snapshot. Sisanya navigasi dan keberanianmu.", 4200, now);
    }

    private void buildCargo(Rules.Rand rand, double now) {
        dockX = START_X + 85;
        dockZ = START_Z - 55;
        Prop dock = prop("dock", dockX + 26, dockZ, 0, -0.4);
        dock.floater = false;
        double angle = rand.next() * Math.PI * 2;
        double axisX = Math.sin(angle), axisZ = -Math.cos(angle);
        double dist = 1550;
        harborX = dockX + axisX * dist;
        harborZ = dockZ + axisZ * dist;
        Prop platform = prop("platform", harborX + axisX * 34, harborZ + axisZ * 34, angle, -0.5);
        platform.floater = false;
        double reefX = dockX + axisX * dist * 0.55;
        double reefZ = dockZ + axisZ * dist * 0.55;
        buildReef(reefX, reefZ, axisX, axisZ, 52, rand, 420);
        gateBuoys(reefX, reefZ, axisX, axisZ, 46);
        double perpX = -axisZ, perpZ = axisX;
        npcX = reefX - perpX * 260;
        npcZ = reefZ - perpZ * 260;
        npcProp = shipProp("trawler", npcX, npcZ, Math.atan2(perpX, -perpZ));
        npcVx = perpX * 7.5; npcVz = perpZ * 7.5;
        npcAxisX = perpX; npcAxisZ = perpZ; npcT = -260;
        phase = "load";
        progressLabel = "Muatan: belum dimuat";
        extraLabel = "Integritas kargo";
        extraValue = 100;
        objective = "Sandar di dermaga pelabuhan — pelan, haluan sejajar, tahan posisi untuk memuat kontainer";
        pulseText = "Dermaga di timur laut titik awal. Ikuti denyut arah.";
        notify("Kapal kontainer tidak bisa berputar seperti speedboat. Rencanakan setiap belokan.", 4600, now);
    }

    private void buildTow(Rules.Rand rand, double now) {
        List<double[]> points = chain(rand, new double[]{720}, null);
        double[] p = points.get(0);
        towX = p[0]; towZ = p[1];
        towHeading = rand.next() * Math.PI * 2;
        towedProp = shipProp("trawler", towX, towZ, towHeading);
        towVx = -0.15; towVz = 0.3; towHooked = false; towTension = 0; towOverload = 0;
        double angle = p[2] + (rand.next() - 0.5) * 1.4;
        double axisX = Math.sin(angle), axisZ = -Math.cos(angle);
        harborX = p[0] + axisX * 1050;
        harborZ = p[1] + axisZ * 1050;
        gateBuoys(harborX, harborZ, axisX, axisZ, 34);
        buildLighthouse(harborX + axisX * 100 - axisZ * 80, harborZ + axisZ * 100 + axisX * 80);
        phase = "hook";
        progressLabel = "Tali: belum dikait";
        extraLabel = "Tegangan tali";
        extraValue = 0;
        objective = "Cari kapal nelayan mati mesin — merapat pelan untuk mengait tali tunda";
        pulseText = "Menunggu denyut sinyal kapal mati…";
        notify("Tarik pulang, Kapten. Tali yang putus tidak menolong siapa pun.", 4200, now);
    }

    private void buildCourier(Rules.Rand rand, double now) {
        List<double[]> points = chain(rand,
                new double[]{430, 460, 440, 470, 450, 460, 440, 470}, 0.0);
        for (double[] p : points) {
            double perpX = Math.cos(p[2]), perpZ = Math.sin(p[2]);
            prop("buoyRed", p[0] - perpX * 20, p[1] - perpZ * 20, 0, 0.2);
            prop("buoyGreen", p[0] + perpX * 20, p[1] + perpZ * 20, 0, 0.2);
            gates.add(new double[]{p[0], p[1]});
        }
        for (double[] p : points) {
            for (int i = 0; i < 3; i++) {
                double rx = p[0] + (rand.next() - 0.5) * 190;
                double rz = p[1] + (rand.next() - 0.5) * 190;
                if (Math.hypot(rx - p[0], rz - p[1]) < 42) continue;
                double r = 4 + rand.next() * 5;
                rocks.add(new Rock(rx, rz, r, -r * 0.3, rand.next() * 3));
            }
        }
        phase = "courier";
        progressLabel = "Gerbang 0/8";
        objective = "Lewati gerbang menyala berurutan — serum tidak menunggu";
        pulseText = "Gerbang 1 menyala. Denyut arah menyusul.";
        notify("Cepat, tapi baca ombaknya. Lambung yang hancur tidak mengantar serum.", 4200, now);
    }

    private void buildFree(Rules.Rand rand, double now) {
        for (int i = 0; i < 7; i++) spawnCrate(rand);
        phase = "free";
        progressLabel = "Salvage 0 peti";
        objective = "Berlayar bebas — kumpulkan peti salvage, keluar kapan saja";
        pulseText = "Denyut salvage menyusul…";
        notify("Tidak ada yang mengejarmu malam ini. Nikmati badaimu.", 3600, now);
    }

    private void spawnCrate(Rules.Rand rand) {
        double angle = rand.next() * Math.PI * 2;
        double dist = 260 + rand.next() * 620;
        double x = vessel.x + Math.sin(angle) * dist;
        double z = vessel.z - Math.cos(angle) * dist;
        crates.add(target("crate", x, z, "Peti salvage", -0.1, 0.18, 0xffd166, 2.4));
    }

    /** Helm terbatas statistik kapal + keadaan mesin; hasil {thrust, turn}. */
    public double[] limitHelm(double thrust, double turn) {
        if (!mode.equals("running")) return new double[]{0, 0};
        if (justStarted) {
            justStarted = false;
            return new double[]{0.01, 0};
        }
        double cap = invulnerable ? 1 : Rules.thrustCap(fuel, overheated);
        double command = Rules.clamp(thrust, -1, cap);
        lastCommand = command;
        double towDrag = towHooked ? 0.78 : 1;
        return new double[]{command * ship.thrustScale * towDrag,
                Rules.clamp(turn, -1, 1) * ship.turnScale};
    }

    /** Tombol aksi: Sonar (explore) atau Keluar (free). */
    public void action(double now) {
        if (!mode.equals("running")) return;
        if (mission.id.equals("free")) { finishFree(); return; }
        if (!mission.id.equals("explore") || sonarCooldown > 0) return;
        if (doneCount >= targets.size()) return;
        Target target = targets.get(doneCount);
        sonarCooldown = ship.id.equals("research") ? 5.5 : 9;
        double dist = Math.hypot(vessel.x - target.x, vessel.z - target.z);
        pulseAge = 0;
        double rel = Rules.relativeBearingDeg(vessel.heading, vessel.x, vessel.z, target.x, target.z);
        long abs = Math.round((Rules.headingDeg(vessel.heading) + rel + 360) % 360);
        pulseText = String.format("Sonar · %s arah %03d° (%s) · %s",
                target.name, abs, Rules.relativeDirection(rel), Rules.distanceCategory(dist));
    }

    private void damage(double amount) {
        if (invulnerable) return;
        hull -= amount * ship.damageScale;
    }

    public void update(double dt, Sea sea, double time, double now) {
        if (hasLighthouse) beamAngle = time * 0.45;
        if (!mode.equals("running") || dt <= 0) return;
        frame++;
        elapsed += dt;
        collisionCooldown = Math.max(0, collisionCooldown - dt);
        reefCooldown = Math.max(0, reefCooldown - dt);
        sonarCooldown = Math.max(0, sonarCooldown - dt);
        double speed = vessel.speed;
        double accel = (speed - prevSpeed) / dt;
        prevSpeed = speed;

        sea.stormBoost = mission.id.equals("rescue")
                ? difficulty.stormBoost[Math.min(3, doneCount)]
                : 1 + Math.min(0.45, doneCount * 0.11) + (phase.equals("deliver") ? 0.12 : 0);

        if (!invulnerable) {
            hull -= Rules.netLeakPerSecond(leakRate, Math.abs(speed), pumpFactor) * dt;
            damage(Rules.slamDamagePerSecond(vessel.impact, Math.abs(speed)) * dt);
            damage(Rules.rollDamagePerSecond(vessel.roll) * dt);
            if (hull < 45) warnOnce("hull45", "Lambung di bawah 45%. Pelankan kapal dan baca ombaknya.", 3600, now);
            if (hull < 22) warnOnce("hull22", "LAMBUNG KRITIS. Satu hantaman keras lagi bisa menenggelamkan kapal.", 4500, now);
        }
        if (!invulnerable && fuel > 0) {
            fuel = Math.max(0, fuel - Rules.fuelBurnPerSecond(lastCommand) * ship.fuelBurnScale * dt);
            if (fuel < fuelMax * 0.25)
                warnOnce("fuel25", "Bahan bakar di bawah 25%. Gas penuh akan menghabisinya.", 3600, now);
            if (fuel <= 0) notify("BAHAN BAKAR HABIS. Mesin mati — kapal hanyut.", 5000, now);
        }
        heat = Rules.clamp(heat + Rules.heatDeltaPerSecond(lastCommand, overheated)
                * ship.heatScale * dt, 0, 100);
        if (!overheated && heat >= 100) {
            overheated = true;
            notify("MESIN OVERHEAT. Tenaga dipotong sampai mesin dingin — kurangi gas.", 4500, now);
        } else if (overheated && heat <= 38) {
            overheated = false;
            notify("Mesin dingin. Tenaga penuh kembali.", 2400, now);
        }
        if (!invulnerable && Math.abs(vessel.roll) > ship.rollLimit) {
            capsizeTimer += dt;
            if (capsizeTimer > 2.4) {
                finish(false, "Kapal terbalik dihantam gelombang dari samping.");
                return;
            }
        } else {
            capsizeTimer = Math.max(0, capsizeTimer - dt * 1.5);
        }

        updateRogue(sea, now);
        updateFloaters(sea, time);
        updateRocks(now);

        switch (mission.id) {
            case "rescue": updateRescue(dt, time, now); break;
            case "explore": updateExplore(dt, time, now); break;
            case "cargo": updateCargo(dt, now); break;
            case "tow": updateTow(dt, accel, now); break;
            case "courier": updateCourier(dt, time, now); break;
            default: updateFree(dt, time); break;
        }
        if (!mode.equals("running")) return;

        if (!invulnerable && hull <= 0) {
            finish(false, "Lambung jebol. Kapal tenggelam di tengah badai.");
            return;
        }
        if (timeLimit > 0 && elapsed >= timeLimit) {
            finish(false, timeoutCause());
            return;
        }
        if (!invulnerable && fuel <= 0 && Math.abs(speed) < 2) {
            fuelEmptyTimer += dt;
            if (fuelEmptyTimer > 20)
                finish(false, "Bahan bakar habis dan kapal hanyut tanpa daya di tengah badai.");
        } else fuelEmptyTimer = 0;
    }

    private String timeoutCause() {
        switch (mission.id) {
            case "rescue": return "Waktu habis. Para penyintas tidak bertahan dari hipotermia.";
            case "courier": return "Serum rusak sebelum sampai. Gerbang berikutnya tidak berarti apa-apa lagi.";
            case "explore": return "Bahan bakar dan waktu habis. Peta reruntuhan tetap belum lengkap.";
            case "cargo": return "Jendela pasang platform tertutup. Muatan tidak bisa dibongkar malam ini.";
            case "tow": return "Badai menguat melewati batas aman. Kapal tunda harus melepaskan tarikan.";
            default: return "Waktu habis.";
        }
    }

    private void updateFloaters(Sea sea, double time) {
        for (int i = 0; i < props.size(); i++) {
            Prop p = props.get(i);
            double dx = vessel.x - p.x, dz = vessel.z - p.z;
            double dist2 = dx * dx + dz * dz;
            if (dist2 > 700.0 * 700) { p.visible = false; continue; }
            p.visible = true;
            if (!p.floater) { p.y = p.lift; p.pitch = 0; p.roll = 0; continue; }
            if (dist2 > 260.0 * 260 && (frame + i) % 6 != 0) continue;
            p.y = sea.height(p.x, p.z) + p.lift;
            p.pitch = Math.sin(time * 0.7 + p.phase) * 0.09;
            p.roll = Math.cos(time * 0.55 + p.phase) * 0.11;
        }
    }

    private void updateRocks(double now) {
        if (reefCooldown > 0 || invulnerable) return;
        double radius = ship.radius;
        for (Rock rock : rocks) {
            double dx = vessel.x - rock.x, dz = vessel.z - rock.z;
            double rr = rock.r + radius;
            if (dx * dx + dz * dz > rr * rr) continue;
            double d = Math.sqrt(dx * dx + dz * dz);
            reefCooldown = 1.4;
            double dmg = Rules.reefDamage(vessel.speed);
            damage(dmg);
            if (mission.id.equals("cargo") && phase.equals("deliver")) cargo -= dmg * 1.6;
            if (d > 0.01) {
                double push = rr + 2.5 - d;
                vessel.x += (dx / d) * push;
                vessel.z += (dz / d) * push;
            }
            vessel.speed *= 0.32;
            notify("MENGHANTAM KARANG! Lambung rusak. Cari celah di antara batu gelap.", 4200, now);
            break;
        }
    }

    private void updateRogue(Sea sea, double now) {
        Sea.RogueWave rogue = sea.rogue;
        if (rogue.amplitude < 25 || invulnerable) {
            warning = "";
            prevRogueD = 0;
            rogueWarned = false;
            return;
        }
        double along = (vessel.x - rogue.x) * rogue.nx + (vessel.z - rogue.z) * rogue.nz;
        double d = along - rogue.distance;
        if (d < -40 && d > -430) {
            double crestX = vessel.x - rogue.nx * d;
            double crestZ = vessel.z - rogue.nz * d;
            double rel = Rules.relativeBearingDeg(vessel.heading, vessel.x, vessel.z, crestX, crestZ);
            warning = "GELOMBANG RAKSASA dari " + Rules.relativeDirection(rel)
                    + " — arahkan haluan menghadapnya!";
            if (!rogueWarned && d > -300) {
                rogueWarned = true;
                notify("Dinding air mendekat. Putar haluan menghadap gelombang — jangan biarkan menghantam lambung samping.", 4200, now);
            }
        } else warning = "";
        if (prevRogueD < 0 && d >= 0 && elapsed > 5) {
            double alignment = Math.sin(vessel.heading) * rogue.nx
                    - Math.cos(vessel.heading) * rogue.nz;
            double dmg = Rules.rogueDamage(alignment, rogue.amplitude / 130);
            damage(dmg);
            if (mission.id.equals("cargo") && phase.equals("deliver") && alignment < 0.35)
                cargo -= dmg * 1.2;
            notify(alignment > 0.7
                    ? "Gelombang raksasa diterobos haluan. Kerja bagus, Kapten."
                    : alignment > 0.35
                    ? "Gelombang menghantam miring. Lambung dan muatan ikut menanggungnya."
                    : "GELOMBANG MENGHANTAM LAMBUNG SAMPING! Kapal nyaris terbalik.", 4600, now);
            rogueWarned = false;
        }
        if (d > 120) rogueWarned = false;
        prevRogueD = d;
    }

    private void updatePulse(double x, double z, String label, double dt) {
        pulseTimer -= dt;
        pulseAge += dt;
        if (pulseTimer <= 0) {
            pulseTimer = pulseInterval;
            pulseAge = 0;
            double dist = Math.hypot(vessel.x - x, vessel.z - z);
            double rel = Rules.relativeBearingDeg(vessel.heading, vessel.x, vessel.z, x, z);
            long abs = Math.round((Rules.headingDeg(vessel.heading) + rel + 360) % 360);
            pulseText = String.format("%s · arah %03d° (%s) · %s",
                    label, abs, Rules.relativeDirection(rel), Rules.distanceCategory(dist));
        }
    }

    private double updateFlare(Target t, double time, double range) {
        double dist = Math.hypot(vessel.x - t.x, vessel.z - t.z);
        double blink = Math.pow(Math.max(0, Math.sin(time * 2.6 + t.x)), 6);
        boolean visible = dist < range * ship.sensorScale && !t.done;
        flareVisible = visible;
        flareX = t.x;
        flareY = t.prop.y + t.flareY;
        flareZ = t.z;
        flareColor = t.flareColor;
        flareOpacity = visible ? blink : 0;
        flareScale = 11 + blink * 9;
        return dist;
    }

    private void showHold(String label, double progress, boolean visible) {
        holdVisible = visible;
        holdLabel = label;
        holdProgress = Rules.clamp(progress, 0, 1);
    }

    private void updateRescue(double dt, double time, double now) {
        for (Target boat : targets) {
            if (boat.done) continue;
            boat.x += boat.driftX * dt;
            boat.z += boat.driftZ * dt;
            boat.prop.x = boat.x;
            boat.prop.z = boat.z;
        }
        if (doneCount >= targets.size()) {
            flareVisible = false;
            showHold("", 0, false);
            double distGate = Math.hypot(vessel.x - harborX, vessel.z - harborZ);
            if (distGate < 30)
                finish(true, "Gerbang pelabuhan terlewati. Tiga sekoci penyintas selamat, kapal bocor itu masih mengapung. Mercusuar menyala lagi malam ini — karena kau.");
            return;
        }
        Target active = targets.get(doneCount);
        double dist = updateFlare(active, time, 170);
        updatePulse(active.x, active.z, "Sinyal distress", dt);
        int state = Rules.rescueState(dist, vessel.speed);
        if (state == 4 && collisionCooldown <= 0) {
            collisionCooldown = 3;
            holdProgress = 0;
            damage(6);
            double away = Math.atan2(active.x - vessel.x, -(active.z - vessel.z));
            active.x += Math.sin(away) * 46;
            active.z += -Math.cos(away) * 46;
            active.prop.x = active.x;
            active.prop.z = active.z;
            vessel.speed *= 0.45;
            notify("KAU MENABRAK SEKOCI! Lambung rusak, sekoci terpental. Dekati perlahan — di bawah 5 m/s.", 5000, now);
        } else if (state == 2) {
            holdProgress = Math.min(1, holdProgress + dt / 6);
            if (holdProgress >= 1) { completeRescue(active, now); return; }
        } else if (state == 3) {
            warnOnce("rescueFast", "Terlalu cepat untuk merapat. Turunkan kecepatan di bawah 5 m/s dan tahan posisi.", 3600, now);
            holdProgress = Math.max(0, holdProgress - dt * 0.25);
        } else {
            holdProgress = Math.max(0, holdProgress - dt * 0.12);
        }
        showHold(state == 2 ? "Mengangkat penyintas — tahan posisi…"
                        : state == 3 ? "Terlalu cepat! Pelankan di bawah 5 m/s"
                        : "Rapat ke sekoci, lalu tahan kecepatan rendah",
                holdProgress, dist < 70 || holdProgress > 0);
    }

    private void completeRescue(Target boat, double now) {
        boat.done = true;
        boat.prop.visible = false;
        doneCount++;
        holdProgress = 0;
        fuel = Math.min(fuelMax, fuel + 7);
        pumpFactor *= 0.72;
        progressLabel = "Sekoci " + doneCount + "/3";
        showHold("", 0, false);
        if (doneCount >= 3) {
            objective = "Semua penyintas aboard — terobos celah karang menuju gerbang pelabuhan berlampu";
            pulseText = "Ikuti sorot mercusuar. Karang gelap di depan — cari celahnya.";
            notify("Ketiga sekoci selamat. Sekarang bagian tersulit: celah karang menuju pelabuhan, badai menguat.", 5500, now);
        } else {
            pulseTimer = Math.min(pulseTimer, 3);
            objective = "Sekoci " + (doneCount + 1) + " dari 3 — sinyal berikutnya akan berdenyut";
            notify("Penyintas sekoci " + doneCount + " aboard. Bahan bakar darurat +7, pompa membaik. Tapi badai naik tingkat.", 5000, now);
        }
    }

    private void updateExplore(double dt, double time, double now) {
        if (doneCount >= targets.size()) return;
        Target active = targets.get(doneCount);
        double dist = updateFlare(active, time, 230);
        pulseAge += dt;
        int state = Rules.scanState(dist, vessel.speed, 28);
        if (state == 2) {
            holdProgress = Math.min(1, holdProgress + (dt / 7) * ship.scanScale);
            if (holdProgress >= 1) {
                active.done = true;
                active.prop.visible = false;
                doneCount++;
                holdProgress = 0;
                progressLabel = "Anomali " + doneCount + "/5";
                showHold("", 0, false);
                if (doneCount >= 5) {
                    finish(true, "Peta reruntuhan lengkap. Lima anomali tercatat, dan laut menyimpan sisanya untuk kapten berikutnya.");
                    return;
                }
                objective = "Anomali berikutnya: " + targets.get(doneCount).name + " — ping sonar lagi";
                notify(active.name + " terpetakan (+70 koin). Badai naik tingkat.", 4200, now);
                return;
            }
        } else if (state == 3) {
            warnOnce("scanFast", "Terlalu cepat untuk memindai. Tahan di bawah 4,5 m/s di dekat penanda sonar.", 3600, now);
            holdProgress = Math.max(0, holdProgress - dt * 0.3);
        } else {
            holdProgress = Math.max(0, holdProgress - dt * 0.15);
        }
        showHold(state == 2 ? "Memindai " + active.name + " — tahan posisi…"
                        : state == 3 ? "Terlalu cepat! Pelankan untuk memindai"
                        : "Rapat ke penanda sonar cyan, lalu tahan kecepatan rendah",
                holdProgress, dist < 90 || holdProgress > 0);
    }

    private void updateCargo(double dt, double now) {
        if (npcProp != null) {
            npcT += 7.5 * dt * Math.signum(npcVx * npcAxisX + npcVz * npcAxisZ == 0
                    ? 1 : npcVx * npcAxisX + npcVz * npcAxisZ);
            if (npcT > 300 || npcT < -300) {
                npcVx *= -1; npcVz *= -1;
                npcT = Rules.clamp(npcT, -300, 300);
                npcProp.heading = Math.atan2(npcVx, -npcVz);
            }
            npcX += npcVx * dt;
            npcZ += npcVz * dt;
            npcProp.x = npcX;
            npcProp.z = npcZ;
            double dNpc = Math.hypot(vessel.x - npcX, vessel.z - npcZ);
            if (dNpc < 21 && collisionCooldown <= 0) {
                collisionCooldown = 3;
                damage(7);
                if (phase.equals("deliver")) cargo -= 9;
                vessel.speed *= 0.4;
                notify("TABRAKAN DENGAN KAPAL NELAYAN di alur! Lambung dan kargo rusak.", 4800, now);
            } else if (dNpc < 90) {
                warnOnce("npcNear", "Kapal nelayan melintasi alur di depanmu. Atur kecepatan — kapal kontainer tidak bisa mengerem mendadak.", 3600, now);
            }
        }
        if (phase.equals("deliver")) {
            cargo = Rules.clamp(cargo
                    - Rules.cargoDamagePerSecond(vessel.impact, vessel.speed, vessel.roll) * dt, 0, 100);
            extraValue = cargo;
            extraDanger = cargo < 45;
            if (cargo <= 5) {
                finish(false, "Muatan hancur di perjalanan. Platform menolak kontainer yang isinya sudah jadi bubur.");
                return;
            }
        }
        double tx = phase.equals("load") ? dockX : harborX;
        double tz = phase.equals("load") ? dockZ : harborZ;
        double dist = Math.hypot(vessel.x - tx, vessel.z - tz);
        updatePulse(tx, tz, phase.equals("load") ? "Dermaga" : "Platform", dt);
        double headingDiff = Math.min(
                Rules.headingDiffDeg(Rules.headingDeg(vessel.heading), 0),
                Rules.headingDiffDeg(Rules.headingDeg(vessel.heading), 180));
        int state = Rules.dockState(dist, vessel.speed, headingDiff,
                phase.equals("load") ? 38 : 46);
        double holdTime = phase.equals("load") ? 6 : 7;
        if (state == 2) {
            holdProgress = Math.min(1, holdProgress + dt / holdTime);
            if (holdProgress >= 1) {
                holdProgress = 0;
                showHold("", 0, false);
                if (phase.equals("load")) {
                    phase = "deliver";
                    progressLabel = "Muatan: di kapal";
                    objective = "Antar ke platform lepas pantai — lewati alur karang, jaga integritas kargo";
                    pulseTimer = 1;
                    notify("Kontainer termuat. Sekarang bawa raksasa ini melewati alur karang. Pelan di celah, waspada kapal melintas.", 5200, now);
                } else {
                    finish(true, "Kontainer terbongkar di platform. Muatan selamat, kapal raksasa itu masih utuh — kerja kapten sungguhan.");
                }
                return;
            }
        } else if (state == 3) {
            warnOnce("dockFast", "Terlalu cepat untuk sandar. Di bawah 4 m/s, haluan sejajar dermaga.", 3600, now);
            holdProgress = Math.max(0, holdProgress - dt * 0.3);
        } else if (state == 4) {
            warnOnce("dockAlign", "Haluan belum sejajar dermaga. Putar kapal sampai sejajar, baru tahan posisi.", 3600, now);
            holdProgress = Math.max(0, holdProgress - dt * 0.3);
        } else {
            holdProgress = Math.max(0, holdProgress - dt * 0.15);
        }
        showHold(state == 2
                        ? phase.equals("load") ? "Memuat kontainer — tahan posisi…" : "Membongkar kontainer — tahan posisi…"
                        : state == 3 ? "Terlalu cepat! Pelankan di bawah 4 m/s"
                        : state == 4 ? "Sejajarkan haluan dengan dermaga"
                        : phase.equals("load") ? "Rapat ke dermaga untuk memuat" : "Rapat ke platform untuk bongkar",
                holdProgress, dist < 110 || holdProgress > 0);
    }

    private void updateTow(double dt, double accel, double now) {
        if (towedProp == null) return;
        if (!towHooked) {
            towX += -0.15 * dt;
            towZ += 0.3 * dt;
            double dist = Math.hypot(vessel.x - towX, vessel.z - towZ);
            updatePulse(towX, towZ, "Kapal mati", dt);
            if (dist <= 24 && Math.abs(vessel.speed) <= 5) {
                holdProgress = Math.min(1, holdProgress + dt / 4);
                if (holdProgress >= 1) {
                    towHooked = true;
                    holdProgress = 0;
                    phase = "tow";
                    progressLabel = "Tali: terkait";
                    objective = "Tarik ke gerbang pelabuhan — jaga tegangan tali, belok lebar, jangan akselerasi mendadak";
                    pulseTimer = 1;
                    notify("Tali terkait. Sekarang kau menarik dua kapal dengan satu mesin. Gas perlahan, Kapten.", 4800, now);
                }
            } else if (dist <= 16 && Math.abs(vessel.speed) > 8 && collisionCooldown <= 0) {
                collisionCooldown = 3;
                damage(5);
                vessel.speed *= 0.45;
                notify("Menabrak kapal yang mau kau tolong. Merapatlah pelan.", 4200, now);
            } else {
                holdProgress = Math.max(0, holdProgress - dt * 0.2);
            }
            showHold("Mengait tali tunda — tahan posisi…", holdProgress,
                    dist < 80 || holdProgress > 0);
        } else {
            double rest = 46;
            double dx = vessel.x - towX, dz = vessel.z - towZ;
            double dist = Math.max(0.001, Math.hypot(dx, dz));
            double stretch = Math.max(0, dist - rest);
            double pull = stretch * 0.055 * ship.towPower;
            towVx += (dx / dist) * pull * dt * 10;
            towVz += (dz / dist) * pull * dt * 10;
            double dragK = Math.exp(-dt * 0.55);
            towVx *= dragK;
            towVz *= dragK;
            towX += towVx * dt;
            towZ += towVz * dt;
            double towSpeed = Math.hypot(towVx, towVz);
            if (towSpeed > 0.6) {
                double targetHeading = Math.atan2(towVx, -towVz);
                double diff = Rules.wrapAngle(targetHeading - towHeading);
                towHeading += diff * Math.min(1, dt * 0.7);
            }
            double relSpeed = Math.abs(vessel.speed - towSpeed);
            towTension = Rules.towTension(dist, rest, relSpeed, accel, vessel.roll, ship.towPower);
            extraValue = Rules.clamp(towTension * 100, 0, 100);
            extraDanger = towTension > 0.75;
            if (towTension > 1) {
                towOverload += dt;
                warnOnce("tensionHigh", "TEGANGAN TALI BERLEBIH! Kurangi gas sekarang atau tali putus.", 3000, now);
                if (towOverload > 2.2) {
                    towHooked = false;
                    towOverload = 0;
                    phase = "hook";
                    progressLabel = "Tali: PUTUS";
                    extraValue = 0;
                    objective = "Tali putus! Merapat lagi pelan-pelan dan kait ulang";
                    notify("TALI PUTUS! Kapal nelayan hanyut lagi. Kait ulang — dan kali ini gas seperti orang sabar.", 5200, now);
                    warned.remove("tensionHigh");
                }
            } else {
                towOverload = Math.max(0, towOverload - dt);
            }
            updatePulse(harborX, harborZ, "Gerbang pelabuhan", dt);
            double distGate = Math.hypot(vessel.x - harborX, vessel.z - harborZ);
            if (distGate < 36) {
                finish(true, "Kapal nelayan masuk gerbang pelabuhan dengan talimu masih utuh. Besok mereka melaut lagi — karena kau.");
                return;
            }
            showHold(towTension > 0.75 ? "Tegangan tali berbahaya — kurangi gas!"
                            : "Menarik… jaga kecepatan aman",
                    Rules.clamp(towTension, 0, 1), true);
        }
        towedProp.x = towX;
        towedProp.z = towZ;
        towedProp.heading = towHeading;
    }

    private void updateCourier(double dt, double time, double now) {
        if (doneCount >= gates.size()) { flareVisible = false; return; }
        double[] gate = gates.get(doneCount);
        double blink = 0.55 + 0.45 * Math.sin(time * 4);
        flareVisible = true;
        flareX = gate[0]; flareY = 5; flareZ = gate[1];
        flareColor = 0x2ee66b;
        flareOpacity = blink;
        flareScale = 20 + blink * 8;
        double dist = Math.hypot(vessel.x - gate[0], vessel.z - gate[1]);
        updatePulse(gate[0], gate[1], "Gerbang " + (doneCount + 1), dt);
        if (Rules.gatePassed(dist, 19)) {
            doneCount++;
            progressLabel = "Gerbang " + doneCount + "/8";
            if (doneCount >= 8) {
                finish(true, "Serum sampai sebelum rusak. Delapan gerbang, satu badai, nol alasan.");
                return;
            }
            pulseTimer = Math.min(pulseTimer, 1.5);
            objective = "Gerbang " + (doneCount + 1) + " dari 8 menyala — kejar garisnya, baca ombaknya";
            notify("Gerbang " + doneCount + " terlewati. Berikutnya sudah menyala.", 2200, now);
        }
        if (dist < 26 && dist > 19 && collisionCooldown <= 0 && Math.abs(vessel.speed) > 9) {
            double perpDist = Math.abs(dist - 20);
            if (perpDist < 4) {
                collisionCooldown = 2.5;
                damage(3.5);
                vessel.speed *= 0.6;
                notify("Menghantam pelampung gerbang! Lambung rusak, waktu hilang.", 3600, now);
            }
        }
    }

    private void updateFree(double dt, double time) {
        Target nearest = null;
        double nearestDist = Double.POSITIVE_INFINITY;
        // Salin karena spawnCrate menambah saat iterasi.
        for (Target crate : new ArrayList<>(crates)) {
            if (crate.done) continue;
            crate.x += crate.driftX * dt;
            crate.z += crate.driftZ * dt;
            crate.prop.x = crate.x;
            crate.prop.z = crate.z;
            double d = Math.hypot(vessel.x - crate.x, vessel.z - crate.z);
            if (d < nearestDist) { nearestDist = d; nearest = crate; }
            if (Rules.salvageCollected(d, vessel.speed)) {
                crate.done = true;
                crate.prop.visible = false;
                salvage++;
                progressLabel = "Salvage " + salvage + " peti";
                notify("Peti salvage aboard (+12 koin). Total " + salvage + " peti.", 2600, time);
                spawnCrate(new Rules.Rand((int) (time * 1000) ^ (salvage * 7919)));
            }
        }
        if (nearest != null && !nearest.done) {
            updateFlare(nearest, time, 260);
            updatePulse(nearest.x, nearest.z, "Salvage terdekat", dt);
        }
    }

    public void finishFree() {
        if (!mode.equals("running")) return;
        int coins = Catalog.missionReward("free", false, "", 0, elapsed, false, 100, 1, salvage);
        int score = salvage * 100;
        String rank = salvage >= 10 ? "S" : salvage >= 6 ? "A" : salvage >= 3 ? "B" : "C";
        showEnd(salvage > 0, "Berlayar bebas selesai",
                salvage > 0 ? "Pulang dengan peti salvage dan kapal utuh. Badai yang baik."
                        : "Pulang tanpa salvage. Badainya tetap bagus.",
                score, rank, coins, false);
    }

    /** Keluar paksa dari misi (pause -> dashboard): tanpa hadiah. */
    public void abandon() {
        mode = "idle";
        warning = "";
        flareVisible = false;
        holdVisible = false;
    }

    private void finish(boolean won, String cause) {
        if (!mode.equals("running") || awarded) return;
        String id = mission.id;
        int score = 0, coins = 0;
        String rank = "—";
        double hullLeft = Math.max(0, hull);
        switch (id) {
            case "rescue": {
                Rules.Score s = Rules.scoreRun(won, doneCount, hullLeft, fuel, elapsed,
                        difficulty.hypothermia);
                score = s.score; rank = s.rank;
                coins = Catalog.missionReward(id, won, rank, doneCount, elapsed,
                        difficulty.id.equals("topan"), 100, 1, 0);
                break;
            }
            case "explore": {
                double fraction = won ? Rules.clamp(0.35 + hullLeft / 200
                        + Math.max(0, timeLimit - elapsed) / timeLimit / 3, 0, 1) : 0;
                rank = won ? Rules.rankFromFraction(fraction) : "—";
                score = doneCount * 600 + (won ? (int) Math.round(hullLeft * 12) : 0);
                coins = Catalog.missionReward(id, won, rank, doneCount, elapsed, false, 100, 1, 0);
                break;
            }
            case "cargo": {
                double timeFactor = Rules.clamp(
                        0.7 + (Math.max(0, timeLimit - elapsed) / timeLimit) * 0.6, 0.7, 1.15);
                double fraction = won ? Rules.clamp((cargo / 100) * 0.65
                        + (timeFactor - 0.7) + hullLeft / 400, 0, 1) : 0;
                rank = won ? Rules.rankFromFraction(fraction) : "—";
                score = (int) Math.round(cargo * 30 + hullLeft * 10);
                coins = Catalog.missionReward(id, won, rank,
                        phase.equals("deliver") ? 2 : 1, elapsed, false, cargo, timeFactor, 0);
                break;
            }
            case "tow": {
                double fraction = won ? Rules.clamp(0.4 + hullLeft / 220
                        + Math.max(0, timeLimit - elapsed) / timeLimit / 3, 0, 1) : 0;
                rank = won ? Rules.rankFromFraction(fraction) : "—";
                score = (won ? 2600 : 600) + (int) Math.round(hullLeft * 12);
                coins = Catalog.missionReward(id, won, rank,
                        phase.equals("tow") ? 2 : 1, elapsed, false, 100, 1, 0);
                break;
            }
            case "courier": {
                double fraction = won ? Rules.clamp(0.3
                        + Math.max(0, timeLimit - elapsed) / timeLimit + hullLeft / 300, 0, 1) : 0;
                rank = won ? Rules.rankFromFraction(fraction) : "—";
                score = doneCount * 450
                        + (won ? (int) Math.round(Math.max(0, timeLimit - elapsed) * 6) : 0);
                coins = Catalog.missionReward(id, won, rank, doneCount, elapsed, false, 100, 1, 0);
                break;
            }
            default:
                break;
        }
        showEnd(won, mission.name, cause, score, rank, coins, won);
    }

    private void showEnd(boolean won, String kicker, String cause, int score,
                         String rank, int coins, boolean countsAsWin) {
        mode = "ended";
        awarded = true;
        EndResult r = new EndResult();
        r.won = won; r.kicker = kicker; r.cause = cause;
        r.score = score; r.rank = rank; r.coins = coins; r.countsAsWin = countsAsWin;
        end = r;
        warning = "";
        holdVisible = false;
    }
}
