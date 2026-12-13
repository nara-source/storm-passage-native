import id.my.sbmedia.stormpassage.Catalog;
import id.my.sbmedia.stormpassage.Engine;
import id.my.sbmedia.stormpassage.MissionSim;
import id.my.sbmedia.stormpassage.Rules;
import id.my.sbmedia.stormpassage.Sea;
import id.my.sbmedia.stormpassage.Vessel;

/**
 * Unit test logika murni di JVM (tanpa Android): telegraph, ekonomi,
 * aturan misi, laut FFT, fisika kapal, dan simulasi misi ujung-ke-ujung
 * dengan autopilot sederhana untuk misi kurir/bebas.
 * Jalankan: bash test.sh
 */
public final class LogicTest {
    private static int passed = 0, failed = 0;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; }
        else { failed++; System.out.println("GAGAL: " + name); }
    }

    private static void near(String name, double actual, double expected, double eps) {
        check(name + " (" + actual + " ~ " + expected + ")",
                Math.abs(actual - expected) <= eps);
    }

    public static void main(String[] args) {
        // Telegraph 8 tingkat menetap
        check("telegraph 8 tingkat", Rules.TELEGRAPH_THRUST.length == 8);
        near("telegraph stop", Rules.telegraphThrust(Rules.TELEGRAPH_STOP), 0, 1e-9);
        near("telegraph start Maju Pelan", Rules.telegraphThrust(Rules.TELEGRAPH_START), 0.38, 1e-9);
        check("telegraph step clamp atas", Rules.telegraphStep(7, 1) == 7);
        check("telegraph step clamp bawah", Rules.telegraphStep(0, -1) == 0);
        check("telegraph step naik", Rules.telegraphStep(3, 1) == 4);

        // Katalog & ekonomi sama dengan web
        check("6 kapal", Catalog.SHIPS.length == 6);
        check("harga kapal", Catalog.SHIPS[0].price == 0 && Catalog.SHIPS[1].price == 450
                && Catalog.SHIPS[2].price == 950 && Catalog.SHIPS[3].price == 1700
                && Catalog.SHIPS[4].price == 3200 && Catalog.SHIPS[5].price == 5200);
        check("6 misi", Catalog.MISSIONS.length == 6);
        check("koin awal 200", Catalog.STARTING_COINS == 200);
        check("cargo wajib kontainer",
                "container".equals(Catalog.missionById("cargo").requiredShip));
        check("tow wajib tunda", "tug".equals(Catalog.missionById("tow").requiredShip));
        check("reward rescue S badai",
                Catalog.missionReward("rescue", true, "S", 3, 400, false, 100, 1, 0) == 480);
        check("reward rescue S topan 1.4x",
                Catalog.missionReward("rescue", true, "S", 3, 400, true, 100, 1, 0) == 672);
        check("reward explore menang",
                Catalog.missionReward("explore", true, "A", 5, 400, false, 100, 1, 0) == 660);
        check("reward cargo utuh tepat waktu",
                Catalog.missionReward("cargo", true, "B", 2, 200, false, 100, 1.15, 0) == 797);
        check("reward tow menang",
                Catalog.missionReward("tow", true, "C", 2, 300, false, 100, 1, 0) == 440);
        check("reward courier menang",
                Catalog.missionReward("courier", true, "", 8, 200, false, 100, 1, 0) == 300);
        check("reward salvage 12/peti",
                Catalog.missionReward("free", false, "", 0, 60, false, 100, 1, 7) == 84);
        check("reward kalah cepat tidak bisa farming",
                Catalog.missionReward("rescue", false, "", 0, 10, false, 100, 1, 0) == 0);

        // Aturan misi
        check("rescue holding", Rules.rescueState(15, 4) == 2);
        check("rescue collision", Rules.rescueState(10, 9) == 4);
        check("rescue tooFast", Rules.rescueState(15, 7) == 3);
        check("scan scanning", Rules.scanState(20, 3, 28) == 2);
        check("dock docking", Rules.dockState(20, 3, 10, 38) == 2);
        check("dock misaligned", Rules.dockState(20, 3, 60, 38) == 4);
        check("gate passed", Rules.gatePassed(18, 19) && !Rules.gatePassed(20, 19));
        check("salvage collected", Rules.salvageCollected(10, 12)
                && !Rules.salvageCollected(10, 20));
        near("bearing utara", Rules.bearingDeg(0, 0, 0, -100), 0, 1e-6);
        near("bearing timur", Rules.bearingDeg(0, 0, 100, 0), 90, 1e-6);
        check("kategori jarak", Rules.distanceCategory(700).equals("sangat jauh")
                && Rules.distanceCategory(50).equals("dekat"));
        check("rogue beam-on lebih sakit dari haluan",
                Rules.rogueDamage(0, 1) > Rules.rogueDamage(0.9, 1));
        check("tow tension naik karena regangan",
                Rules.towTension(70, 46, 0, 0, 0, 1.6) > Rules.towTension(46, 46, 0, 0, 0, 1.6));
        check("thrust cap overheat", Rules.thrustCap(50, true) == 0.42
                && Rules.thrustCap(0, false) == 0);
        Rules.Score win = Rules.scoreRun(true, 3, 90, 60, 300, 660);
        check("skor rescue menang peringkat", win.score > 4800 && win.rank.length() == 1);

        // Stream acak deterministik sama seperti web
        Rules.Rand r1 = new Rules.Rand(42), r2 = new Rules.Rand(42);
        boolean same = true;
        for (int i = 0; i < 100; i++) if (r1.next() != r2.next()) same = false;
        check("randomStream deterministik", same);

        // Laut FFT: tinggi terbatas, berubah terhadap waktu, rogue terpasang
        Sea sea = new Sea();
        sea.rogue.setWeather(1234);
        sea.update(10, 1.0 / 60);
        double h1 = sea.height(0, 0);
        check("tinggi laut terbatas", Math.abs(h1) < 30);
        sea.update(20, 1.0 / 60);
        double h2 = sea.height(0, 0);
        check("laut bergerak", h1 != h2);
        double maxAbs = 0;
        for (int x = -200; x <= 200; x += 25)
            for (int z = -200; z <= 200; z += 25)
                maxAbs = Math.max(maxAbs, Math.abs(sea.swell.smoothHeight(x, z)));
        check("swell tidak meledak (max " + maxAbs + ")", maxAbs < 15);

        // Fisika kapal: gas penuh mempercepat, kemudi memutar, tetap terapung
        Vessel v = new Vessel();
        v.reset(0, 0, 0, 0);
        for (int i = 0; i < 60 * 20; i++) {
            sea.rogue.update(i / 60.0, v.x, v.z);
            sea.update(i / 60.0, 1.0 / 60);
            v.step(1.0 / 60, sea, 1, 0);
        }
        check("kapal melaju gas penuh (speed " + v.speed + ")", v.speed > 8);
        check("kapal terapung (y " + v.y + ")", Math.abs(v.y) < 25);
        double headingBefore = v.heading;
        for (int i = 0; i < 60 * 5; i++) {
            sea.update(20 + i / 60.0, 1.0 / 60);
            v.step(1.0 / 60, sea, 0.62, 1);
        }
        check("kemudi memutar kapal", Math.abs(Rules.wrapAngle(v.heading - headingBefore)) > 0.2);

        // Simulasi misi: layout terbentuk untuk keenam misi
        for (Catalog.Mission m : Catalog.MISSIONS) {
            Engine engine = new Engine(777);
            Catalog.Ship ship = m.requiredShip != null
                    ? Catalog.shipById(m.requiredShip) : Catalog.SHIPS[0];
            engine.startMission(m.id, ship, Rules.BADAI, false);
            check("misi " + m.id + " berjalan", engine.sim.mode.equals("running"));
            check("misi " + m.id + " punya props", !engine.sim.props.isEmpty());
            for (int i = 0; i < 60 * 10; i++) engine.step(1.0 / 60);
            check("misi " + m.id + " 10 detik tanpa NaN",
                    !Double.isNaN(engine.sim.vessel.x + engine.sim.vessel.y
                            + engine.sim.hull + engine.sim.fuel));
        }
        Engine rescue = new Engine(777);
        rescue.startMission("rescue", Catalog.SHIPS[0], Rules.BADAI, false);
        check("rescue 3 sekoci", rescue.sim.targets.size() == 3);
        check("rescue ada karang + mercusuar",
                !rescue.sim.rocks.isEmpty() && rescue.sim.hasLighthouse);
        Engine courier = new Engine(777);
        courier.startMission("courier", Catalog.shipById("sar"), Rules.BADAI, false);
        check("courier 8 gerbang", courier.sim.gates.size() == 8);
        Engine explore = new Engine(777);
        explore.startMission("explore", Catalog.SHIPS[0], Rules.BADAI, false);
        check("explore 5 anomali", explore.sim.targets.size() == 5);
        explore.sim.action(explore.time);
        check("sonar memberi snapshot", explore.sim.pulseText.startsWith("Sonar")
                && explore.sim.sonarCooldown > 0);

        // Autopilot sederhana: berlayar bebas mengumpulkan salvage tidak crash,
        // dan keluar memberi akhir misi.
        Engine free = new Engine(99);
        free.startMission("free", Catalog.SHIPS[0], Rules.BADAI, true);
        check("POV kabin awal", free.bridgePov && free.blend == 1);
        free.telegraph = 7;
        for (int i = 0; i < 60 * 30; i++) free.step(1.0 / 60);
        free.sim.action(free.time);
        check("berlayar bebas selesai via Keluar",
                free.sim.mode.equals("ended") && free.sim.end != null);

        // Kamera POV nakhoda kembali semula: FOV rasa awal ±52°
        Engine cam = new Engine(5);
        cam.startMission("rescue", Catalog.SHIPS[0], Rules.BADAI, true);
        Engine.CameraPose pose = cam.cameraPose(
                ShipLayoutEye.eye(), 2.1);
        check("FOV kabin semula 50-54 (" + pose.fov + ")",
                pose.fov >= 50 && pose.fov <= 54);
        check("bridgeFov default 52", cam.bridgeFov == Engine.BRIDGE_FOV
                && Engine.BRIDGE_FOV == 52);
        cam.zoom(-0.5);
        check("pinch zoom teropong menyempit", cam.bridgeFov < 52);
        cam.zoom(2);
        check("zoom kabin clamp <=64", cam.bridgeFov <= 64);
        cam.togglePov();
        cam.togglePov();
        check("reset POV mengembalikan FOV 52 + arah pandang",
                cam.bridgeFov == 52 && cam.lookYaw == 0);

        // Tuas gas tunggal: fraksi posisi -> detent snap, STOP di tengah
        check("tuas bawah = Mundur Penuh", Rules.telegraphIndexForFrac(0) == 0);
        check("tuas atas = Maju Penuh", Rules.telegraphIndexForFrac(1) == 7);
        check("tuas tengah = Stop", Rules.telegraphIndexForFrac(3.0 / 7)
                == Rules.TELEGRAPH_STOP);
        check("tuas snap detent terdekat", Rules.telegraphIndexForFrac(0.8) == 6
                && Rules.telegraphIndexForFrac(0.72) == 5);
        check("tuas fraksi di luar rentang ter-clamp",
                Rules.telegraphIndexForFrac(-1) == 0
                        && Rules.telegraphIndexForFrac(2) == 7);

        System.out.println("LogicTest: " + passed + " lolos, " + failed + " gagal");
        if (failed > 0) System.exit(1);
    }

    /** Titik mata patrol tanpa dependensi Android (ShipLayout murni). */
    private static final class ShipLayoutEye {
        static double[] eye() {
            return id.my.sbmedia.stormpassage.ShipLayout.forShip("patrol").eye;
        }
    }
}
