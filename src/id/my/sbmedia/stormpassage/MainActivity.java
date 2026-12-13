package id.my.sbmedia.stormpassage;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Storm Passage native: Dashboard Kapten (Views Android asli, landscape,
 * navigasi Misi/Galangan/Profil), briefing, permainan OpenGL ES 3.0,
 * jeda, dan layar akhir. Bukan WebView.
 */
public final class MainActivity extends Activity {
    private Profile profile;
    private Engine engine;
    private AudioEngine audio;
    private String screen = "dashboard"; // dashboard|briefing|game
    private String dashTab = "misi";
    private Catalog.Mission briefingMission = null;
    private GLSurfaceView glView = null;
    private HudView hudView = null;
    private FrameLayout gameRoot = null;
    private AlertDialog pauseDialog = null;
    private boolean endShown = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable audioTicker = null;

    private static final int BG = Color.rgb(7, 15, 24);
    private static final int PANEL = Color.rgb(13, 27, 42);
    private static final int PANEL2 = Color.rgb(17, 36, 54);
    private static final int INK = Color.rgb(235, 244, 252);
    private static final int MUTED = Color.rgb(158, 182, 205);
    private static final int ACCENT = Color.rgb(255, 176, 66);
    private static final int TEAL = Color.rgb(64, 216, 178);
    private static final int DANGER = Color.rgb(240, 110, 90);

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private int dpi(float v) { return Math.round(dp(v)); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        profile = new Profile(this);
        engine = new Engine(new SecureRandom().nextInt());
        engine.quality = profile.quality;
        engine.soundOn = profile.sound;
        engine.lightningOn = profile.lightning;
        audio = new AudioEngine();
        engine.thunderListener = (delay, strength) -> {
            if (profile.sound) audio.thunder(delay, strength);
        };
        engine.endListener = result -> runOnUiThread(() -> onMissionEnd(result));
        applyImmersive();
        showDashboard();
    }

    private void applyImmersive() {
        getWindow().getDecorView().setOnApplyWindowInsetsListener((v, insets) -> {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
            return insets;
        });
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(lp);
    }

    // ---------- helpers UI ----------
    private GradientDrawable rounded(int color, float radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dpi(1), strokeColor);
        return g;
    }

    private TextView text(String s, float sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(2), 1f);
        return t;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.rgb(26, 18, 4) : INK);
        b.setBackground(rounded(primary ? ACCENT : PANEL2, 12,
                primary ? 0 : Color.rgb(52, 84, 112)));
        b.setMinHeight(dpi(48));
        b.setPadding(dpi(18), dpi(10), dpi(18), dpi(10));
        return b;
    }

    private LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    private LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p,
                                              int l, int t, int r, int b) {
        p.setMargins(dpi(l), dpi(t), dpi(r), dpi(b));
        return p;
    }

    // ---------- dashboard ----------
    private void showDashboard() {
        screen = "dashboard";
        stopGameAudio();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (glView != null) {
            glView.onPause();
            glView = null;
            hudView = null;
            gameRoot = null;
        }
        engine.paused = false;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        ImageView cover = new ImageView(this);
        cover.setImageResource(R.drawable.cover);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setAlpha(0.34f);
        root.addView(cover, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View shade = new View(this);
        GradientDrawable grad = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.argb(235, 5, 12, 20), Color.argb(150, 5, 12, 20),
                        Color.argb(215, 5, 12, 20)});
        shade.setBackground(grad);
        root.addView(shade, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dpi(28), dpi(18), dpi(28), dpi(16));
        root.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.addView(text("STORM PASSAGE", 30, INK, true));
        titleBox.addView(text("Dashboard Kapten — badai tidak menunggu siapa pun.",
                13.5f, MUTED, false));
        header.addView(titleBox, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView coinPill = text("Koin  " + profile.coins, 16, ACCENT, true);
        coinPill.setBackground(rounded(Color.argb(200, 13, 27, 42), 999,
                Color.rgb(120, 88, 34)));
        coinPill.setPadding(dpi(18), dpi(9), dpi(18), dpi(9));
        header.addView(coinPill, margins(lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 12, 0));
        Catalog.Ship selected = Catalog.shipById(profile.selected);
        TextView shipPill = text(selected.name, 14.5f, TEAL, true);
        shipPill.setBackground(rounded(Color.argb(200, 13, 27, 42), 999,
                Color.rgb(36, 96, 84)));
        shipPill.setPadding(dpi(18), dpi(9), dpi(18), dpi(9));
        header.addView(shipPill);
        column.addView(header);

        // Body: nav rail + content
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        column.addView(body, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1), 0, 16, 0, 0));

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.VERTICAL);
        String[][] tabs = {{"misi", "Misi"}, {"galangan", "Galangan Kapal"},
                {"profil", "Profil & Pengaturan"}};
        for (String[] tab : tabs) {
            Button b = button(tab[1], dashTab.equals(tab[0]));
            b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            b.setOnClickListener(v -> {
                dashTab = tab[0];
                showDashboard();
            });
            nav.addView(b, margins(lp(dpi(196), dpi(56), 0), 0, 0, 0, 12));
        }
        TextView hint = text("Joystick hanya belok.\nTelegraph gas menetap.\nSeret untuk menoleh,\npinch untuk zoom.",
                12, MUTED, false);
        nav.addView(hint, margins(lp(dpi(196), ViewGroup.LayoutParams.WRAP_CONTENT, 0),
                4, 10, 0, 0));
        body.addView(nav);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dpi(18), 0, dpi(4), dpi(8));
        scroll.addView(content);
        body.addView(scroll, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        if (dashTab.equals("misi")) buildMissionCards(content);
        else if (dashTab.equals("galangan")) buildShipCards(content);
        else buildProfile(content);

        setContentView(root);
        applyInsetsPadding(column);
    }

    private void applyInsetsPadding(View view) {
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(Math.max(dpi(28), bars.left + dpi(12)),
                    Math.max(dpi(18), bars.top + dpi(8)),
                    Math.max(dpi(28), bars.right + dpi(12)),
                    Math.max(dpi(16), bars.bottom + dpi(8)));
            return insets;
        });
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(Color.argb(225, 13, 27, 42), 16,
                Color.rgb(38, 66, 92)));
        card.setPadding(dpi(18), dpi(14), dpi(18), dpi(14));
        return card;
    }

    private void addCardRow(LinearLayout content, LinearLayout left, LinearLayout right) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(left, margins(lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, 0, 14, 14));
        if (right != null)
            row.addView(right, margins(lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, 0, 0, 14));
        else
            row.addView(new View(this), lp(0, 1, 1));
        content.addView(row);
    }

    private void buildMissionCards(LinearLayout content) {
        LinearLayout pending = null;
        for (Catalog.Mission m : Catalog.MISSIONS) {
            LinearLayout card = card();
            boolean unlocked = profile.missionUnlocked(m);
            card.addView(text(m.tagline.toUpperCase(Locale.ROOT), 10.5f,
                    unlocked ? TEAL : DANGER, true));
            card.addView(text(m.name, 19, INK, true));
            TextView desc = text(m.desc, 13, MUTED, false);
            card.addView(desc, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 4, 0, 8));
            card.addView(text(m.difficulty + "  ·  " + m.duration + "  ·  " + m.rewardText,
                    12.5f, INK, true));
            Integer record = profile.recordScore.get(m.id);
            int done = profile.completed.getOrDefault(m.id, 0);
            if (record != null) {
                card.addView(text("Rekor " + record + " poin · peringkat "
                                + profile.recordRank.getOrDefault(m.id, "—")
                                + (done > 0 ? " · selesai " + done + "x" : ""),
                        12, ACCENT, false));
            } else if (done > 0) {
                card.addView(text("Selesai " + done + "x", 12, ACCENT, false));
            }
            if (!unlocked) {
                card.addView(text(profile.lockReason(m), 12.5f, DANGER, true));
            }
            Button start = button(unlocked ? "Briefing & Berangkat" : "Terkunci", unlocked);
            start.setEnabled(unlocked);
            if (!unlocked) start.setAlpha(0.45f);
            start.setOnClickListener(v -> showBriefing(m));
            card.addView(start, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT, dpi(50), 0),
                    0, 12, 0, 0));
            if (pending == null) pending = card;
            else {
                addCardRow(content, pending, card);
                pending = null;
            }
        }
        if (pending != null) addCardRow(content, pending, null);
    }

    private void statBar(LinearLayout parent, String label, int value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView lab = text(label, 11.5f, MUTED, false);
        row.addView(lab, lp(dpi(86), ViewGroup.LayoutParams.WRAP_CONTENT, 0));
        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(rounded(Color.rgb(24, 44, 64), 999, 0));
        View fill = new View(this);
        fill.setBackground(rounded(TEAL, 999, 0));
        track.addView(fill, lp(0, dpi(8), value));
        track.addView(new View(this), lp(0, dpi(8), Math.max(1, 100 - value)));
        row.addView(track, lp(0, dpi(8), 1));
        TextView val = text(String.valueOf(value), 11.5f, INK, true);
        val.setGravity(Gravity.END);
        row.addView(val, lp(dpi(34), ViewGroup.LayoutParams.WRAP_CONTENT, 0));
        parent.addView(row, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 2, 0, 2));
    }

    private void buildShipCards(LinearLayout content) {
        LinearLayout pending = null;
        for (Catalog.Ship s : Catalog.SHIPS) {
            LinearLayout card = card();
            boolean owned = profile.owned.contains(s.id);
            boolean selected = profile.selected.equals(s.id);
            card.addView(text((s.classLabel + (selected ? " · TERPILIH"
                            : owned ? " · DIMILIKI" : "")).toUpperCase(Locale.ROOT),
                    10.5f, selected ? ACCENT : TEAL, true));
            card.addView(text(s.name, 19, INK, true));
            card.addView(text(s.desc, 13, MUTED, false),
                    margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 4, 0, 8));
            statBar(card, "Kecepatan", s.barSpeed);
            statBar(card, "Kelincahan", s.barAgility);
            statBar(card, "Lambung", s.barHull);
            statBar(card, "Bahan bakar", s.barFuel);
            statBar(card, "Sensor", s.barSensor);
            String label;
            boolean primary;
            boolean enabled;
            if (selected) {
                label = "Sedang Dipakai";
                primary = false;
                enabled = false;
            } else if (owned) {
                label = "Pakai Kapal Ini";
                primary = true;
                enabled = true;
            } else if (profile.coins >= s.price) {
                label = "Beli — " + s.price + " koin";
                primary = true;
                enabled = true;
            } else {
                label = s.price + " koin (kurang " + (s.price - profile.coins) + ")";
                primary = false;
                enabled = false;
            }
            Button action = button(label, primary);
            action.setEnabled(enabled);
            if (!enabled) action.setAlpha(0.5f);
            action.setOnClickListener(v -> {
                if (owned) {
                    profile.selectShip(s.id);
                    toast(s.name + " terpilih.");
                } else {
                    String err = profile.buyShip(s.id);
                    toast(err == null ? s.name + " terbeli dan terpilih." : err);
                }
                showDashboard();
            });
            card.addView(action, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT, dpi(50), 0),
                    0, 12, 0, 0));
            if (pending == null) pending = card;
            else {
                addCardRow(content, pending, card);
                pending = null;
            }
        }
        if (pending != null) addCardRow(content, pending, null);
    }

    private LinearLayout segmented(String label, String[] values, String[] labels,
                                   String current, java.util.function.Consumer<String> onPick) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(text(label, 13.5f, MUTED, true));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < values.length; i++) {
            final String value = values[i];
            Button b = button(labels[i], value.equals(current));
            b.setOnClickListener(v -> {
                onPick.accept(value);
                showDashboard();
            });
            row.addView(b, margins(lp(0, dpi(50), 1), 0, 8, i == values.length - 1 ? 0 : 10, 0));
        }
        box.addView(row);
        return box;
    }

    private void buildProfile(LinearLayout content) {
        LinearLayout card = card();
        card.addView(text("PENGATURAN KAPTEN", 11, TEAL, true));
        card.addView(text("Profil & Pengaturan", 20, INK, true));
        card.addView(text("Saldo " + profile.coins + " koin · kapal terpilih "
                + Catalog.shipById(profile.selected).name, 13.5f, MUTED, false),
                margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 4, 0, 14));
        card.addView(segmented("Kualitas grafis",
                new String[]{"auto", "high", "medium", "low"},
                new String[]{"Otomatis", "Tinggi", "Sedang", "Rendah"},
                profile.quality, v -> {
                    profile.quality = v;
                    engine.quality = v;
                    profile.save();
                }));
        card.addView(segmented("Kamera awal misi",
                new String[]{"chase", "bridge"},
                new String[]{"Luar kapal", "Ruang nakhoda (lebar)"},
                profile.camera, v -> {
                    profile.camera = v;
                    profile.save();
                }), margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 14, 0, 0));
        card.addView(segmented("Kesulitan Operasi Mercusuar Mati",
                new String[]{"badai", "topan"},
                new String[]{"Badai", "Topan (hadiah 1,4x)"},
                profile.difficulty, v -> {
                    profile.difficulty = v;
                    profile.save();
                }), margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 14, 0, 0));
        card.addView(segmented("Suara badai & mesin",
                new String[]{"on", "off"}, new String[]{"Hidup", "Mati"},
                profile.sound ? "on" : "off", v -> {
                    profile.sound = v.equals("on");
                    engine.soundOn = profile.sound;
                    profile.save();
                }), margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 14, 0, 0));
        card.addView(segmented("Petir",
                new String[]{"on", "off"}, new String[]{"Hidup", "Mati"},
                profile.lightning ? "on" : "off", v -> {
                    profile.lightning = v.equals("on");
                    engine.lightningOn = profile.lightning;
                    profile.save();
                }), margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 14, 0, 0));
        content.addView(card, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 0, 14));

        LinearLayout records = card();
        records.addView(text("REKOR MISI", 11, TEAL, true));
        for (Catalog.Mission m : Catalog.MISSIONS) {
            Integer score = profile.recordScore.get(m.id);
            int done = profile.completed.getOrDefault(m.id, 0);
            String line = m.name + " — " + (score == null
                    ? (done > 0 ? "selesai " + done + "x" : "belum selesai")
                    : score + " poin · peringkat "
                            + profile.recordRank.getOrDefault(m.id, "—")
                            + " · selesai " + done + "x");
            records.addView(text(line, 13.5f, INK, false),
                    margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 5, 0, 0));
        }
        content.addView(records, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 0, 14));

        LinearLayout about = card();
        about.addView(text("TENTANG", 11, TEAL, true));
        about.addView(text("Storm Passage native Android (Java + OpenGL ES 3.0), "
                + "bukan WebView. Geometri kapal, laut FFT, dan aturan misi memakai "
                + "ulang karya asli Storm Passage oleh Heldeneye (lisensi MIT).",
                13, MUTED, false));
        Button reset = button("Reset Profil (koin & kapal kembali awal)", false);
        reset.setTextColor(DANGER);
        reset.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Reset profil?")
                .setMessage("Koin, kapal terbeli, dan rekor akan dihapus. "
                        + "Koin awal 200 dan Kapal Patroli kembali.")
                .setPositiveButton("Reset", (d, w) -> {
                    profile.reset();
                    engine.quality = profile.quality;
                    toast("Profil direset.");
                    showDashboard();
                })
                .setNegativeButton("Batal", null)
                .show());
        about.addView(reset, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT, dpi(50), 0),
                0, 14, 0, 0));
        content.addView(about);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ---------- briefing ----------
    private void showBriefing(Catalog.Mission mission) {
        screen = "briefing";
        briefingMission = mission;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        ImageView cover = new ImageView(this);
        cover.setImageResource(R.drawable.cover);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setAlpha(0.3f);
        root.addView(cover, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView scroll = new ScrollView(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dpi(36), dpi(24), dpi(36), dpi(24));
        scroll.addView(column);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        column.addView(text(mission.tagline.toUpperCase(Locale.ROOT), 12, TEAL, true));
        column.addView(text(mission.name, 32, INK, true));
        column.addView(text(mission.desc, 15, MUTED, false),
                margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 6, 0, 14));
        for (String line : mission.briefing) {
            column.addView(text("•  " + line, 14.5f, INK, false),
                    margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 3, 0, 3));
        }
        column.addView(text("•  Telegraph gas menetap di Maju Pelan saat berangkat: "
                        + "geser tuas kanan untuk naik/turun tingkat. Joystick kiri hanya "
                        + "untuk berbelok. Tombol POV Kabin untuk pandangan ruang nakhoda lebar.",
                14.5f, INK, false),
                margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 3, 0, 14));

        Catalog.Ship ship = Catalog.shipById(profile.selected);
        String info = "Kapal: " + ship.name + "  ·  Hadiah: " + mission.rewardText
                + "  ·  POV awal: " + (profile.camera.equals("bridge")
                ? "ruang nakhoda" : "luar kapal");
        if (mission.recommendedShip != null
                && !profile.selected.equals(mission.recommendedShip)) {
            info += "  ·  Dianjurkan: " + Catalog.shipById(mission.recommendedShip).name;
        }
        Integer record = profile.recordScore.get(mission.id);
        if (record != null) {
            info += "\nRekor terbaik: " + record + " poin · peringkat "
                    + profile.recordRank.getOrDefault(mission.id, "—");
        }
        column.addView(text(info, 14, ACCENT, true),
                margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 0, 16));

        if (mission.id.equals("rescue")) {
            LinearLayout diffRow = new LinearLayout(this);
            diffRow.setOrientation(LinearLayout.HORIZONTAL);
            for (Rules.Difficulty diff : new Rules.Difficulty[]{Rules.BADAI, Rules.TOPAN}) {
                Button b = button("Kesulitan: " + diff.label,
                        profile.difficulty.equals(diff.id));
                b.setOnClickListener(v -> {
                    profile.difficulty = diff.id;
                    profile.save();
                    showBriefing(mission);
                });
                diffRow.addView(b, margins(lp(0, dpi(52), 1), 0, 0, 12, 0));
            }
            column.addView(diffRow, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 0, 14));
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button back = button("Kembali ke Dashboard", false);
        back.setOnClickListener(v -> showDashboard());
        actions.addView(back, margins(lp(0, dpi(56), 1), 0, 0, 12, 0));
        Button start = button("Berangkat", true);
        start.setOnClickListener(v -> startGame(mission));
        actions.addView(start, lp(0, dpi(56), 2));
        column.addView(actions);

        setContentView(root);
        applyInsetsPadding(column);
    }

    // ---------- game ----------
    private void startGame(Catalog.Mission mission) {
        screen = "game";
        endShown = false;
        engine.quality = profile.quality;
        engine.soundOn = profile.sound;
        engine.lightningOn = profile.lightning;
        Rules.Difficulty diff = profile.difficulty.equals("topan")
                ? Rules.TOPAN : Rules.BADAI;
        engine.startMission(mission.id, Catalog.shipById(profile.selected), diff,
                profile.camera.equals("bridge"));

        gameRoot = new FrameLayout(this);
        gameRoot.setBackgroundColor(Color.BLACK);
        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(3);
        glView.setPreserveEGLContextOnPause(true);
        Renderer renderer = new Renderer(this, engine);
        TextView loading = text("Memuat kapal dan laut badai…", 17, INK, true);
        loading.setGravity(Gravity.CENTER);
        renderer.onFirstFrame = () -> runOnUiThread(() -> {
            if (loading.getParent() != null)
                ((ViewGroup) loading.getParent()).removeView(loading);
        });
        glView.setRenderer(renderer);
        // Skala resolusi render menurut kualitas (HUD tetap resolusi penuh).
        double scale = profile.quality.equals("high") ? 1.0
                : profile.quality.equals("medium") ? 0.8
                : profile.quality.equals("low") ? 0.62 : 0.9;
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int rw = Math.max(640, (int) (Math.max(dm.widthPixels, dm.heightPixels) * scale));
        int rh = Math.max(360, (int) (Math.min(dm.widthPixels, dm.heightPixels) * scale));
        glView.getHolder().setFixedSize(rw, rh);
        gameRoot.addView(glView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        hudView = new HudView(this, engine);
        hudView.onPause = this::showPause;
        gameRoot.addView(hudView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        hudView.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        gameRoot.addView(loading, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(gameRoot);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        startGameAudio();
    }

    private void startGameAudio() {
        stopGameAudio();
        if (!profile.sound) return;
        audio.enabled = true;
        audio.start();
        audioTicker = new Runnable() {
            @Override
            public void run() {
                audio.throttle = engine.sim.vessel.throttle;
                audio.speed = engine.sim.vessel.speed;
                audio.storm = engine.sea.stormBoost - 1;
                handler.postDelayed(this, 200);
            }
        };
        handler.post(audioTicker);
    }

    private void stopGameAudio() {
        if (audioTicker != null) {
            handler.removeCallbacks(audioTicker);
            audioTicker = null;
        }
        if (audio != null) audio.stop();
    }

    private void showPause() {
        if (!screen.equals("game") || engine.sim.mode.equals("ended")) return;
        if (pauseDialog != null && pauseDialog.isShowing()) return;
        engine.paused = true;
        stopGameAudio();
        pauseDialog = new AlertDialog.Builder(this)
                .setTitle("Jeda — " + engine.sim.mission.name)
                .setMessage("Badai menunggu. Telegraph tetap di "
                        + Rules.TELEGRAPH_LABEL[engine.telegraph] + ".")
                .setPositiveButton("Lanjut Berlayar", (d, w) -> {
                    engine.paused = false;
                    startGameAudio();
                })
                .setNeutralButton("Ulangi Misi", (d, w) -> {
                    engine.paused = false;
                    startGame(engine.sim.mission);
                })
                .setNegativeButton("Ke Dashboard", (d, w) -> {
                    engine.sim.abandon();
                    engine.paused = false;
                    showDashboard();
                })
                .setOnCancelListener(d -> {
                    engine.paused = false;
                    startGameAudio();
                })
                .create();
        pauseDialog.show();
    }

    private void onMissionEnd(MissionSim.EndResult result) {
        if (endShown || !screen.equals("game")) return;
        endShown = true;
        profile.awardMission(engine.sim.mission.id, result.coins, result.score,
                result.rank, result.countsAsWin);
        MissionSim sim = engine.sim;
        StringBuilder stats = new StringBuilder();
        stats.append(result.cause).append("\n\n");
        stats.append("Kapal: ").append(sim.ship.name).append("\n");
        stats.append("Progres: ").append(sim.progressLabel).append("\n");
        int s = (int) sim.elapsed;
        stats.append(String.format(Locale.US, "Waktu: %d:%02d\n", s / 60, s % 60));
        stats.append("Lambung tersisa: ")
                .append(Math.max(0, Math.round(sim.hull))).append("%\n");
        stats.append("Bahan bakar tersisa: ").append(Math.round(sim.fuel)).append("\n");
        if (sim.mission.id.equals("cargo"))
            stats.append("Integritas kargo: ").append(Math.round(sim.cargo)).append("%\n");
        if (sim.mission.id.equals("free"))
            stats.append("Peti salvage: ").append(sim.salvage).append("\n");
        stats.append("Skor: ").append(result.score);
        if (!result.rank.equals("—")) stats.append(" · Peringkat ").append(result.rank);
        stats.append("\nKoin didapat: +").append(result.coins)
                .append(" koin (saldo ").append(profile.coins).append(")");
        new AlertDialog.Builder(this)
                .setTitle((result.won ? "MISI BERHASIL — " : "MISI GAGAL — ") + result.kicker)
                .setMessage(stats.toString())
                .setPositiveButton("Ke Dashboard", (d, w) -> showDashboard())
                .setNegativeButton("Main Lagi", (d, w) -> startGame(sim.mission))
                .setCancelable(false)
                .show();
    }

    @Override
    public void onBackPressed() {
        if (screen.equals("game")) {
            if (engine.sim.mode.equals("ended")) showDashboard();
            else showPause();
        } else if (screen.equals("briefing")) {
            showDashboard();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (screen.equals("game")) {
            engine.paused = true;
            stopGameAudio();
            if (glView != null) glView.onPause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyImmersive();
        if (screen.equals("game") && glView != null) {
            glView.onResume();
            if (engine.sim.mode.equals("running")
                    && (pauseDialog == null || !pauseDialog.isShowing())) {
                showPause();
            }
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (screen.equals("game") && engine.sim.mode.equals("running")) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_W:
                    engine.telegraph = Rules.telegraphStep(engine.telegraph, 1);
                    return true;
                case KeyEvent.KEYCODE_S:
                    engine.telegraph = Rules.telegraphStep(engine.telegraph, -1);
                    return true;
                case KeyEvent.KEYCODE_X:
                    engine.telegraph = Rules.TELEGRAPH_STOP;
                    return true;
                case KeyEvent.KEYCODE_A:
                    engine.rudderInput = -1;
                    return true;
                case KeyEvent.KEYCODE_D:
                    engine.rudderInput = 1;
                    return true;
                case KeyEvent.KEYCODE_C:
                case KeyEvent.KEYCODE_V:
                    engine.togglePov();
                    return true;
                case KeyEvent.KEYCODE_Q:
                    engine.sim.action(engine.time);
                    return true;
                case KeyEvent.KEYCODE_SPACE:
                case KeyEvent.KEYCODE_ESCAPE:
                    showPause();
                    return true;
                default:
                    break;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (screen.equals("game")
                && (keyCode == KeyEvent.KEYCODE_A || keyCode == KeyEvent.KEYCODE_D)) {
            engine.rudderInput = 0;
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }
}
