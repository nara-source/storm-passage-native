package id.my.sbmedia.stormpassage;

/**
 * Katalog kapal, misi, dan ekonomi — port persis dari src/game/catalog.ts
 * versi web (harga, statistik, hadiah sama). Tanpa dependensi Android agar
 * bisa diuji di JVM biasa (test/LogicTest.java).
 */
public final class Catalog {
    private Catalog() {}

    public static final class Ship {
        public final String id, name, classLabel, desc;
        public final int price;
        public final int barSpeed, barAgility, barHull, barFuel, barSensor;
        public final float thrustScale, turnScale, damageScale, fuelCapacity,
                fuelBurnScale, heatScale, rollLimit, sensorScale, pulseScale,
                scanScale, cameraRange, radius, towPower;

        Ship(String id, String name, String classLabel, int price, String desc,
             int[] bars, float[] sim) {
            this.id = id; this.name = name; this.classLabel = classLabel;
            this.price = price; this.desc = desc;
            barSpeed = bars[0]; barAgility = bars[1]; barHull = bars[2];
            barFuel = bars[3]; barSensor = bars[4];
            thrustScale = sim[0]; turnScale = sim[1]; damageScale = sim[2];
            fuelCapacity = sim[3]; fuelBurnScale = sim[4]; heatScale = sim[5];
            rollLimit = sim[6]; sensorScale = sim[7]; pulseScale = sim[8];
            scanScale = sim[9]; cameraRange = sim[10]; radius = sim[11];
            towPower = sim[12];
        }
    }

    public static final Ship[] SHIPS = {
        new Ship("patrol", "Kapal Patroli", "Patroli serbaguna", 0,
            "Kapal bawaanmu. Seimbang di segala cuaca — tidak tercepat, tidak terkuat, tapi selalu pulang.",
            new int[]{62, 60, 60, 60, 55},
            new float[]{1f, 1f, 1f, 100f, 1f, 1f, 0.82f, 1f, 1f, 1f, 18.65f, 4.5f, 0.7f}),
        new Ship("trawler", "Trawler Nelayan", "Penangkap ikan", 450,
            "Lambung gemuk, tiang dan drum jaring di buritan. Lambat, tapi stabil, irit, dan lambungnya bandel dihantam ombak.",
            new int[]{42, 48, 78, 74, 45},
            new float[]{0.78f, 0.85f, 0.72f, 115f, 0.72f, 0.8f, 0.9f, 0.9f, 1.05f, 0.9f, 20f, 5f, 0.85f}),
        new Ship("sar", "Speedboat SAR", "Penyelamat cepat", 950,
            "Twin outboard dan light bar. Sangat cepat dan lincah untuk kurir medis — tapi lambungnya rapuh, boros, dan mesinnya cepat panas.",
            new int[]{96, 92, 34, 40, 62},
            new float[]{1.32f, 1.3f, 1.35f, 80f, 1.45f, 1.5f, 0.74f, 1.05f, 0.95f, 1f, 17f, 4f, 0.45f}),
        new Ship("tug", "Kapal Tunda", "Tunda pelabuhan", 1700,
            "Pendek, gemuk, fender ban berderet, torsi raksasa. Lambat tanpa beban, tapi satu-satunya yang sanggup menarik kapal mati pulang.",
            new int[]{38, 55, 95, 82, 48},
            new float[]{0.82f, 1.05f, 0.5f, 130f, 0.9f, 0.75f, 0.95f, 0.95f, 1f, 0.9f, 20f, 5.5f, 1.6f}),
        new Ship("container", "Kapal Kontainer", "Pengangkut muatan", 3200,
            "Raksasa 30 meter bertumpuk kontainer. Putarannya lebar dan lambat, bahan bakarnya danau — wajib untuk misi antar barang.",
            new int[]{45, 22, 85, 100, 50},
            new float[]{0.62f, 0.48f, 0.55f, 220f, 1.25f, 0.7f, 0.88f, 0.95f, 1f, 0.8f, 46f, 13f, 1.1f}),
        new Ship("research", "Kapal Riset Pemecah Es", "Riset & sensor", 5200,
            "Haluan pemecah es, kubah radar, sonar kelas militer. Sinyal datang lebih sering, pemindaian lebih cepat, lambung sekuat baja kutub.",
            new int[]{58, 50, 88, 90, 100},
            new float[]{0.95f, 0.8f, 0.62f, 160f, 0.85f, 0.8f, 0.92f, 1.6f, 0.65f, 1.7f, 27f, 6.5f, 1f}),
    };

    public static Ship shipById(String id) {
        for (Ship s : SHIPS) if (s.id.equals(id)) return s;
        return SHIPS[0];
    }

    public static final class Mission {
        public final String id, name, tagline, desc, difficulty, duration, rewardText;
        public final String requiredShip, recommendedShip;
        public final String[] briefing;

        Mission(String id, String name, String tagline, String desc, String difficulty,
                String duration, String rewardText, String requiredShip,
                String recommendedShip, String[] briefing) {
            this.id = id; this.name = name; this.tagline = tagline; this.desc = desc;
            this.difficulty = difficulty; this.duration = duration;
            this.rewardText = rewardText; this.requiredShip = requiredShip;
            this.recommendedShip = recommendedShip; this.briefing = briefing;
        }
    }

    public static final Mission[] MISSIONS = {
        new Mission("rescue", "Operasi Mercusuar Mati",
            "Selamatkan 3 sekoci, terobos celah karang",
            "Kapal nelayan karam, mercusuar mati, lambungmu bocor. Cari sekoci dari denyut sinyal, merapatlah pelan, lalu pulang lewat celah karang.",
            "Menantang", "±10 menit", "±340–620 koin", null, null,
            new String[]{
                "Tidak ada panah penunjuk. Sinyal distress berdenyut sesekali: arah kompas + jarak kasar. Sekoci hanyut, catatan lama cepat basi.",
                "Lambung bocor terus; pompa hanya menahan bila kau pelan. Gas penuh membakar bahan bakar dan memasak mesin.",
                "Merapat di bawah 5 m/s dan tahan posisi 6 detik. Masuk terlalu cepat = menabrak sekoci.",
                "Gelombang raksasa: putar haluan menghadapnya. Kena lambung samping bisa terbalik.",
                "Tiap sekoci terselamatkan badai naik tingkat. Fase akhir: celah karang menuju gerbang pelabuhan.",
            }),
        new Mission("explore", "Peta Reruntuhan",
            "Petakan 5 anomali dengan sonar",
            "Reruntuhan, paus, ubur-ubur, lonceng karam, dan bangkai kapal menunggu dipetakan. Sonar hanya memberi snapshot — navigasi tetap di tanganmu.",
            "Menantang", "±9 menit", "70 koin/temuan + bonus 220", null, "research",
            new String[]{
                "Tekan tombol Sonar untuk ping: snapshot arah + jarak kasar anomali terdekat, lalu cooldown. Bukan penunjuk live.",
                "Untuk memindai, merapatlah pelan ke penanda sonar dan tahan posisi selama pemindaian berjalan.",
                "Tiap temuan badai naik tingkat dan bahan bakar terus terbakar. Rencanakan rute, jangan asal gas.",
                "Kapal Riset memindai jauh lebih cepat dan ping lebih sering.",
            }),
        new Mission("cargo", "Muatan Samudra",
            "Antar kontainer ke platform lepas pantai",
            "Muat kontainer di dermaga pelabuhan, lewati alur karang sempit dan lalu lintas kapal, lalu sandar di platform dengan muatan utuh.",
            "Berat", "±8 menit", "±450–750 koin", "container", null,
            new String[]{
                "Sandar di dermaga: kecepatan rendah, haluan sejajar dermaga, tahan posisi untuk memuat.",
                "Integritas kargo turun bila menghantam ombak keras, miring ekstrem, atau ngebut di alur karang.",
                "Kapal NPC melintasi alur. Tabrakan merusak lambung dan kargo — beri jalan atau atur waktu.",
                "Bayaran = tarif dasar × kondisi kargo × ketepatan waktu. Sandar di platform untuk bongkar.",
            }),
        new Mission("tow", "Tarik Pulang",
            "Tunda kapal nelayan mati mesin",
            "Kapal nelayan mati mesin di tengah badai. Kait talinya, tarik pulang ke pelabuhan tanpa memutus tali atau menenggelamkannya.",
            "Berat", "±8 menit", "±420–640 koin", "tug", null,
            new String[]{
                "Merapat pelan ke kapal mati untuk mengait tali tunda.",
                "Tegangan tali naik bila akselerasi mendadak, belok tajam, atau gelombang menghantam. Tegangan berlebih memutus tali.",
                "Kecepatan aman terbatas dan belokan lebar — kapal di belakangmu punya momentumnya sendiri.",
                "Antar sampai gerbang pelabuhan. Tali putus bukan akhir, tapi membuang waktu dan bahan bakar.",
            }),
        new Mission("courier", "Serum Terakhir",
            "Slalom gerbang pelampung melawan waktu",
            "Serum harus sampai sebelum rusak. Lewati gerbang pelampung berurutan di tengah badai — cepat, tapi membaca ombak tetap wajib.",
            "Cepat & kejam", "±4 menit", "±300–520 koin", null, "sar",
            new String[]{
                "Hanya gerbang aktif yang menyala. Lewati berurutan; gerbang berikutnya baru menyala sesudahnya.",
                "Menabrak pelampung atau karang merusak lambung dan membuang waktu.",
                "Gas penuh terus = overheat dan lambung hancur oleh slam. Cepat itu soal garis dan ritme ombak.",
                "Speedboat SAR dianjurkan. Kapal lain boleh mencoba — dan akan menyesal.",
            }),
        new Mission("free", "Berlayar Bebas",
            "Jelajahi badai, kumpulkan salvage",
            "Tanpa misi, tanpa kalah. Coba kapal barumu, kejar peti salvage terapung untuk koin kecil, keluar kapan saja.",
            "Santai", "Sesukamu", "12 koin/peti salvage", null, null,
            new String[]{
                "Tidak ada timer dan tidak ada kekalahan. Lambung dan bahan bakar tidak mengancam.",
                "Peti salvage terapung memberi 12 koin. Denyut sinyal menunjuk peti terdekat.",
                "Tekan tombol Keluar untuk kembali ke dashboard dengan koinmu.",
            }),
    };

    public static Mission missionById(String id) {
        for (Mission m : MISSIONS) if (m.id.equals(id)) return m;
        return MISSIONS[0];
    }

    public static final int STARTING_COINS = 200;

    private static int rankBonus(String rank) {
        if ("S".equals(rank)) return 140;
        if ("A".equals(rank)) return 90;
        if ("B".equals(rank)) return 50;
        if ("C".equals(rank)) return 20;
        return 0;
    }

    /** Hadiah koin — sama persis dengan missionReward() di web. */
    public static int missionReward(String id, boolean won, String rank, int progress,
                                    double elapsed, boolean hard, double cargo,
                                    double timeFactor, int salvage) {
        int r = rankBonus(rank == null ? "" : rank);
        int p = Math.max(0, progress);
        switch (id) {
            case "rescue":
                if (won) return (int) Math.round((340 + r) * (hard ? 1.4 : 1));
                return elapsed >= 90 ? Math.min(120, p * 45) : p * 20;
            case "explore":
                if (won) return 5 * 70 + 220 + r;
                return elapsed >= 60 ? Math.min(280, p * 55) : p * 20;
            case "cargo": {
                if (!won) return elapsed >= 90 ? Math.min(150, p * 60) : 0;
                double c = Math.max(0, Math.min(100, cargo)) / 100.0;
                double tf = Math.max(0.7, Math.min(1.15, timeFactor));
                return (int) Math.round(650 * c * tf) + r;
            }
            case "tow":
                if (won) return 420 + r;
                return elapsed >= 90 ? Math.min(120, p * 50) : 0;
            case "courier":
                if (won) return 300 + r;
                return elapsed >= 45 ? Math.min(100, p * 12) : 0;
            case "free":
                return Math.max(0, salvage) * 12;
            default:
                return 0;
        }
    }
}
