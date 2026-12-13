package id.my.sbmedia.stormpassage;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Profil kapten persisten (SharedPreferences) — padanan profile.ts web. */
public final class Profile {
    private final SharedPreferences prefs;
    public int coins = Catalog.STARTING_COINS;
    public final Set<String> owned = new HashSet<>();
    public String selected = "patrol";
    public final Map<String, Integer> completed = new HashMap<>();
    public final Map<String, Integer> recordScore = new HashMap<>();
    public final Map<String, String> recordRank = new HashMap<>();
    public String quality = "auto";   // auto|high|medium|low
    public String camera = "chase";   // chase|bridge
    public boolean sound = true;
    public boolean lightning = true;
    public String difficulty = "badai";

    public Profile(Context ctx) {
        prefs = ctx.getSharedPreferences("storm-passage.profile", Context.MODE_PRIVATE);
        load();
    }

    private void load() {
        coins = prefs.getInt("coins", Catalog.STARTING_COINS);
        owned.clear();
        owned.addAll(prefs.getStringSet("owned", new HashSet<>()));
        owned.add("patrol");
        selected = prefs.getString("selected", "patrol");
        if (!owned.contains(selected)) selected = "patrol";
        quality = prefs.getString("quality", "auto");
        camera = prefs.getString("camera", "chase");
        sound = prefs.getBoolean("sound", true);
        lightning = prefs.getBoolean("lightning", true);
        difficulty = prefs.getString("difficulty", "badai");
        for (Catalog.Mission m : Catalog.MISSIONS) {
            int done = prefs.getInt("completed." + m.id, 0);
            if (done > 0) completed.put(m.id, done);
            int score = prefs.getInt("record." + m.id, -1);
            if (score >= 0) {
                recordScore.put(m.id, score);
                recordRank.put(m.id, prefs.getString("rank." + m.id, "—"));
            }
        }
    }

    public void save() {
        SharedPreferences.Editor e = prefs.edit();
        e.putInt("coins", coins);
        e.putStringSet("owned", new HashSet<>(owned));
        e.putString("selected", selected);
        e.putString("quality", quality);
        e.putString("camera", camera);
        e.putBoolean("sound", sound);
        e.putBoolean("lightning", lightning);
        e.putString("difficulty", difficulty);
        for (Catalog.Mission m : Catalog.MISSIONS) {
            e.putInt("completed." + m.id, completed.getOrDefault(m.id, 0));
            if (recordScore.containsKey(m.id)) {
                e.putInt("record." + m.id, recordScore.get(m.id));
                e.putString("rank." + m.id, recordRank.getOrDefault(m.id, "—"));
            }
        }
        e.apply();
    }

    public void reset() {
        prefs.edit().clear().apply();
        coins = Catalog.STARTING_COINS;
        owned.clear();
        owned.add("patrol");
        selected = "patrol";
        completed.clear();
        recordScore.clear();
        recordRank.clear();
        quality = "auto";
        camera = "chase";
        sound = true;
        lightning = true;
        difficulty = "badai";
        save();
    }

    /** @return null bila berhasil, atau alasan gagal. */
    public String buyShip(String id) {
        Catalog.Ship ship = Catalog.shipById(id);
        if (owned.contains(id)) return "Sudah dimiliki";
        if (coins < ship.price) return "Kurang " + (ship.price - coins) + " koin";
        coins -= ship.price;
        owned.add(id);
        selected = id;
        save();
        return null;
    }

    public void selectShip(String id) {
        if (!owned.contains(id)) return;
        selected = id;
        save();
    }

    public boolean missionUnlocked(Catalog.Mission m) {
        if (m.requiredShip == null) return true;
        return owned.contains(m.requiredShip) && selected.equals(m.requiredShip);
    }

    public String lockReason(Catalog.Mission m) {
        if (m.requiredShip == null) return "";
        Catalog.Ship ship = Catalog.shipById(m.requiredShip);
        if (!owned.contains(m.requiredShip))
            return "Butuh " + ship.name + " — beli di Galangan Kapal (" + ship.price + " koin)";
        if (!selected.equals(m.requiredShip))
            return "Pakai " + ship.name + " dulu di Galangan Kapal";
        return "";
    }

    public void awardMission(String missionId, int coinsEarned, int score,
                             String rank, boolean won) {
        coins += Math.max(0, coinsEarned);
        if (won) {
            completed.put(missionId, completed.getOrDefault(missionId, 0) + 1);
            Integer current = recordScore.get(missionId);
            if (current == null || score > current) {
                recordScore.put(missionId, score);
                recordRank.put(missionId, rank);
            }
        }
        save();
    }
}
