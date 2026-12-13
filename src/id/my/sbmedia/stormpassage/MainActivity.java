package id.my.sbmedia.stormpassage;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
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
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Storm Passage native: dashboard lobi game bergambar (hero kapal terpilih
 * besar dari thumbnail render asli di assets/thumbs/, carousel kapal,
 * kartu misi bergambar), briefing, permainan OpenGL ES 3.0, jeda, dan
 * layar akhir. Bukan WebView.
 */
public final class MainActivity extends Activity {
    private Profile profile;
    private Engine engine;
    private AudioEngine audio;
    private String screen = "dashboard"; // dashboard|briefing|game
    private String dashTab = "misi"; // misi|galangan|profil
    private String focusShipId = null; // kapal yang ditampilkan hero/detail
    private int carouselScrollX = 0;
    private Catalog.Mission briefingMission = null;
    private GLSurfaceView glView = null;
    private HudView hudView = null;
    private FrameLayout gameRoot = null;
    private AlertDialog pauseDialog = null;
    private boolean endShown = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable audioTicker = null;
    private final Map<String, Bitmap> bitmapCache = new HashMap<>();

    private static final int BG = Color.rgb(7, 15, 24);
    private static final int PANEL = Color.argb(215, 11, 24, 38);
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
        focusShipId = profile.selected;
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
        b.setTextSize(13.5f);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.rgb(26, 18, 4) : INK);
        b.setBackground(rounded(primary ? ACCENT : PANEL2, 12,
                primary ? 0 : Color.rgb(52, 84, 112)));
        b.setMinHeight(dpi(44));
        b.setPadding(dpi(16), dpi(8), dpi(16), dpi(8));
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

    /** Bitmap dari file gambar asli di assets (thumbnail/cover/horizon), di-cache. */
    private Bitmap assetBitmap(String path) {
        Bitmap cached = bitmapCache.get(path);
        if (cached != null) return cached;
        try (InputStream in = getAssets().open(path)) {
            Bitmap bmp = BitmapFactory.decodeStream(in);
            if (bmp != null) bitmapCache.put(path, bmp);
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private ImageView assetImage(String path, float radiusDp) {
        ImageView iv = new ImageView(this);
        Bitmap bmp = assetBitmap(path);
        if (bmp != null) iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(Color.rgb(10, 22, 36));
        final float radius = dp(radiusDp);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        iv.setClipToOutline(true);
        return iv;
    }

    private String shipThumb(Catalog.Ship s) { return "thumbs/ship-" + s.id + ".jpg"; }

    private String missionThumb(Catalog.Mission m) {
        return "thumbs/mission-" + m.id + ".jpg";
    }

    private String shipStatus(Catalog.Ship s) {
        if (profile.selected.equals(s.id)) return "TERPILIH";
        if (profile.owned.contains(s.id)) return "DIMILIKI";
        return s.price + " koin";
    }

    // ---------- dashboard lobi ----------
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
        if (focusShipId == null) focusShipId = profile.selected;
        Catalog.Ship focus = Catalog.shipById(focusShipId);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        ImageView bg = assetImage("images/storm-horizon.jpg", 0);
        bg.setAlpha(0.5f);
        root.addView(bg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.argb(190, 5, 12, 20), Color.argb(120, 5, 12, 20),
                        Color.argb(225, 5, 12, 20)}));
        root.addView(shade, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dpi(20), dpi(12), dpi(20), dpi(12));
        root.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top bar ringkas: judul, koin, pengaturan.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("STORM PASSAGE", 19, INK, true);
        header.addView(title, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView coinPill = text("Koin  " + profile.coins, 14, ACCENT, true);
        coinPill.setBackground(rounded(Color.argb(205, 13, 27, 42), 999,
                Color.rgb(120, 88, 34)));
        coinPill.setPadding(dpi(16), dpi(7), dpi(16), dpi(7));
        header.addView(coinPill, margins(lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 10, 0));
        Button settings = button("Pengaturan", dashTab.equals("profil"));
        settings.setMinHeight(dpi(38));
        settings.setOnClickListener(v -> {
            dashTab = dashTab.equals("profil") ? "misi" : "profil";
            showDashboard();
        });
        header.addView(settings, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dpi(38), 0));
        column.addView(header);

        // Body: hero kapal besar (kiri) + panel tab (kanan).
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        column.addView(body, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1),
                0, 10, 0, 10));
        body.addView(buildHero(focus), margins(lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.05f),
                0, 0, 14, 0));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        body.addView(right, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.35f));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        String[][] tabDefs = {{"misi", "Misi"}, {"galangan", "Galangan"},
                {"profil", "Profil"}};
        for (int i = 0; i < tabDefs.length; i++) {
            final String tabId = tabDefs[i][0];
            Button b = button(tabDefs[i][1], dashTab.equals(tabId));
            b.setMinHeight(dpi(40));
            b.setOnClickListener(v -> {
                dashTab = tabId;
                showDashboard();
            });
            tabs.addView(b, margins(lp(0, dpi(40), 1), 0, 0,
                    i == tabDefs.length - 1 ? 0 : 8, 0));
        }
        right.addView(tabs);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dpi(10), dpi(2), dpi(4));
        scroll.addView(content);
        right.addView(scroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        if (dashTab.equals("misi")) buildMissionCards(content);
        else if (dashTab.equals("galangan")) buildShipDetail(content, focus);
        else buildProfile(content);

        // Carousel kapal bergambar di bawah.
        column.addView(buildCarousel(focus));

        setContentView(root);
        applyInsetsPadding(column);
    }

    private void applyInsetsPadding(View view) {
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(Math.max(dpi(20), bars.left + dpi(10)),
                    Math.max(dpi(12), bars.top + dpi(6)),
                    Math.max(dpi(20), bars.right + dpi(10)),
                    Math.max(dpi(12), bars.bottom + dpi(6)));
            return insets;
        });
    }

    /** Hero: gambar kapal fokus BESAR + nama/status + aksi Beli/Pakai. */
    private FrameLayout buildHero(Catalog.Ship ship) {
        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(rounded(PANEL, 18, Color.rgb(44, 78, 108)));
        ImageView img = assetImage(shipThumb(ship), 18);
        hero.addView(img, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.argb(30, 4, 10, 18), Color.argb(0, 4, 10, 18),
                        Color.argb(215, 4, 10, 18)}));
        hero.addView(shade, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView status = text(shipStatus(ship), 12,
                profile.selected.equals(ship.id) ? ACCENT : TEAL, true);
        status.setBackground(rounded(Color.argb(205, 8, 18, 30), 999,
                Color.rgb(70, 105, 135)));
        status.setPadding(dpi(12), dpi(5), dpi(12), dpi(5));
        FrameLayout.LayoutParams statusLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        statusLp.setMargins(0, dpi(12), dpi(12), 0);
        hero.addView(status, statusLp);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dpi(16), dpi(10), dpi(16), dpi(14));
        bottom.addView(text(ship.classLabel.toUpperCase(Locale.ROOT), 10.5f, TEAL, true));
        bottom.addView(text(ship.name, 23, INK, true));
        bottom.addView(text("Kecepatan " + ship.barSpeed + " · Lambung " + ship.barHull
                + " · Sensor " + ship.barSensor, 12, MUTED, false));
        Button action = shipActionButton(ship);
        bottom.addView(action, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT, dpi(50), 0),
                0, 10, 0, 0));
        FrameLayout.LayoutParams bottomLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        hero.addView(bottom, bottomLp);
        return hero;
    }

    private Button shipActionButton(Catalog.Ship s) {
        boolean owned = profile.owned.contains(s.id);
        boolean selected = profile.selected.equals(s.id);
        String label;
        boolean primary, enabled;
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
        action.setTextSize(15);
        action.setEnabled(enabled);
        if (!enabled) action.setAlpha(0.55f);
        action.setOnClickListener(v -> {
            if (owned) {
                profile.selectShip(s.id);
                toast(s.name + " terpilih.");
            } else {
                String err = profile.buyShip(s.id);
                toast(err == null ? s.name + " terbeli dan terpilih." : err);
            }
            focusShipId = s.id;
            showDashboard();
        });
        return action;
    }

    /** Carousel/strip kapal: thumbnail + nama + harga/status, ketuk = fokus. */
    private HorizontalScrollView buildCarousel(Catalog.Ship focus) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (Catalog.Ship s : Catalog.SHIPS) {
            boolean isFocus = s.id.equals(focus.id);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(rounded(isFocus ? Color.argb(235, 24, 44, 64) : PANEL,
                    14, isFocus ? ACCENT : Color.rgb(44, 78, 108)));
            card.setPadding(dpi(6), dpi(6), dpi(6), dpi(7));
            card.addView(assetImage(shipThumb(s), 10),
                    lp(dpi(148), dpi(62), 0));
            TextView name = text(s.name, 12.5f, INK, true);
            name.setMaxLines(1);
            card.addView(name, margins(lp(dpi(148), ViewGroup.LayoutParams.WRAP_CONTENT, 0),
                    2, 5, 0, 0));
            TextView sub = text(shipStatus(s) + " · Spd " + s.barSpeed
                            + " · Hull " + s.barHull, 10.5f,
                    profile.selected.equals(s.id) ? ACCENT : MUTED, false);
            sub.setMaxLines(1);
            card.addView(sub, margins(lp(dpi(148), ViewGroup.LayoutParams.WRAP_CONTENT, 0),
                    2, 1, 0, 0));
            card.setOnClickListener(v -> {
                carouselScrollX = scroll.getScrollX();
                focusShipId = s.id;
                if (dashTab.equals("profil")) dashTab = "galangan";
                showDashboard();
            });
            row.addView(card, margins(lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 10, 0));
        }
        scroll.addView(row);
        scroll.post(() -> scroll.scrollTo(carouselScrollX, 0));
        return scroll;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(PANEL, 16, Color.rgb(38, 66, 92)));
        card.setPadding(dpi(14), dpi(12), dpi(14), dpi(12));
        return card;
    }

    /** Kartu misi bergambar: thumbnail misi + kesulitan/hadiah/syarat kapal. */
    private void buildMissionCards(LinearLayout content) {
        for (Catalog.Mission m : Catalog.MISSIONS) {
            boolean unlocked = profile.missionUnlocked(m);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setBackground(rounded(PANEL, 16, Color.rgb(38, 66, 92)));
            card.setPadding(dpi(10), dpi(10), dpi(12), dpi(10));
            card.addView(assetImage(missionThumb(m), 12), lp(dpi(138), dpi(96), 0));

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(text(m.name, 16.5f, INK, true));
            info.addView(text(m.tagline, 12, MUTED, false));
            info.addView(text(m.difficulty + " · " + m.duration + " · " + m.rewardText,
                    12, TEAL, true), margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 4, 0, 0));
            Integer record = profile.recordScore.get(m.id);
            int done = profile.completed.getOrDefault(m.id, 0);
            if (record != null || done > 0) {
                info.addView(text(record != null
                                ? "Rekor " + record + " poin · " + profile.recordRank
                                        .getOrDefault(m.id, "—") + " · selesai " + done + "x"
                                : "Selesai " + done + "x",
                        11.5f, ACCENT, false));
            }
            // Syarat/dianjurkan kapal: thumbnail kapal kecil + nama.
            String shipRef = m.requiredShip != null ? m.requiredShip : m.recommendedShip;
            if (shipRef != null) {
                Catalog.Ship req = Catalog.shipById(shipRef);
                LinearLayout reqRow = new LinearLayout(this);
                reqRow.setOrientation(LinearLayout.HORIZONTAL);
                reqRow.setGravity(Gravity.CENTER_VERTICAL);
                reqRow.addView(assetImage(shipThumb(req), 6), lp(dpi(46), dpi(29), 0));
                String reqText = (m.requiredShip != null ? "Wajib: " : "Dianjurkan: ")
                        + req.name + (m.requiredShip != null && !unlocked
                        ? " — " + profile.lockReason(m) : "");
                TextView reqLabel = text(reqText, 11.5f,
                        m.requiredShip != null && !unlocked ? DANGER : MUTED,
                        m.requiredShip != null && !unlocked);
                reqRow.addView(reqLabel, margins(lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1),
                        8, 0, 0, 0));
                info.addView(reqRow, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 6, 0, 0));
            }
            Button start = button(unlocked ? "Main" : "Terkunci", unlocked);
            start.setTextSize(15);
            start.setEnabled(unlocked);
            if (!unlocked) start.setAlpha(0.5f);
            start.setOnClickListener(v -> showBriefing(m));
            info.addView(start, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT, dpi(48), 0),
                    0, 9, 0, 0));
            card.addView(info, margins(lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1),
                    12, 0, 0, 0));
            card.setOnClickListener(v -> {
                if (unlocked) {
                    showBriefing(m);
                } else if (m.requiredShip != null) {
                    focusShipId = m.requiredShip;
                    dashTab = "galangan";
                    toast(profile.lockReason(m));
                    showDashboard();
                }
            });
            content.addView(card, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 0, 10));
        }
    }

    private void statBar(LinearLayout parent, String label, int value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text(label, 11.5f, MUTED, false),
                lp(dpi(86), ViewGroup.LayoutParams.WRAP_CONTENT, 0));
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

    /** Detail kapal fokus di tab Galangan (hero + carousel tetap terlihat). */
    private void buildShipDetail(LinearLayout content, Catalog.Ship s) {
        LinearLayout card = card();
        card.addView(text((s.classLabel + " · " + shipStatus(s))
                .toUpperCase(Locale.ROOT), 10.5f, TEAL, true));
        card.addView(text(s.name, 19, INK, true));
        card.addView(text(s.desc, 12.5f, MUTED, false),
                margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 4, 0, 8));
        statBar(card, "Kecepatan", s.barSpeed);
        statBar(card, "Kelincahan", s.barAgility);
        statBar(card, "Lambung", s.barHull);
        statBar(card, "Bahan bakar", s.barFuel);
        statBar(card, "Sensor", s.barSensor);
        card.addView(shipActionButton(s),
                margins(lp(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52), 0), 0, 12, 0, 0));
        card.addView(text("Ketuk kapal di strip bawah untuk melihat kapal lain. "
                        + "Saldo: " + profile.coins + " koin.",
                11.5f, MUTED, false),
                margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 10, 0, 0));
        content.addView(card);
    }

    private LinearLayout segmented(String label, String[] values, String[] labels,
                                   String current, java.util.function.Consumer<String> onPick) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(text(label, 12.5f, MUTED, true));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < values.length; i++) {
            final String value = values[i];
            Button b = button(labels[i], value.equals(current));
            b.setTextSize(12.5f);
            b.setOnClickListener(v -> {
                onPick.accept(value);
                showDashboard();
            });
            row.addView(b, margins(lp(0, dpi(46), 1), 0, 7,
                    i == values.length - 1 ? 0 : 8, 0));
        }
        box.addView(row);
        return box;
    }

    private void buildProfile(LinearLayout content) {
        LinearLayout card = card();
        card.addView(text("PENGATURAN KAPTEN", 10.5f, TEAL, true));
        card.addView(text("Profil & Pengaturan", 18, INK, true));
        card.addView(text("Saldo " + profile.coins + " koin · kapal terpilih "
                + Catalog.shipById(profile.selected).name, 12.5f, MUTED, false),
                margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 4, 0, 12));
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
                new String[]{"Luar kapal", "Ruang nakhoda"},
                profile.camera, v -> {
                    profile.camera = v;
                    profile.save();
                }), margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 12, 0, 0));
        card.addView(segmented("Kesulitan Operasi Mercusuar Mati",
                new String[]{"badai", "topan"},
                new String[]{"Badai", "Topan (hadiah 1,4x)"},
                profile.difficulty, v -> {
                    profile.difficulty = v;
                    profile.save();
                }), margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 12, 0, 0));
        card.addView(segmented("Suara badai & mesin",
                new String[]{"on", "off"}, new String[]{"Hidup", "Mati"},
                profile.sound ? "on" : "off", v -> {
                    profile.sound = v.equals("on");
                    engine.soundOn = profile.sound;
                    profile.save();
                }), margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 12, 0, 0));
        card.addView(segmented("Petir",
                new String[]{"on", "off"}, new String[]{"Hidup", "Mati"},
                profile.lightning ? "on" : "off", v -> {
                    profile.lightning = v.equals("on");
                    engine.lightningOn = profile.lightning;
                    profile.save();
                }), margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 12, 0, 0));
        content.addView(card, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 0, 10));

        LinearLayout records = card();
        records.addView(text("REKOR MISI", 10.5f, TEAL, true));
        for (Catalog.Mission m : Catalog.MISSIONS) {
            Integer score = profile.recordScore.get(m.id);
            int done = profile.completed.getOrDefault(m.id, 0);
            String line = m.name + " — " + (score == null
                    ? (done > 0 ? "selesai " + done + "x" : "belum selesai")
                    : score + " poin · peringkat "
                            + profile.recordRank.getOrDefault(m.id, "—")
                            + " · selesai " + done + "x");
            records.addView(text(line, 12.5f, INK, false),
                    margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 5, 0, 0));
        }
        content.addView(records, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 0, 10));

        LinearLayout about = card();
        about.addView(text("TENTANG", 10.5f, TEAL, true));
        about.addView(text("Storm Passage native Android (Java + OpenGL ES 3.0), "
                + "bukan WebView. Geometri, tekstur, shader, dan aturan misi "
                + "memakai ulang karya asli Storm Passage oleh Heldeneye "
                + "(lisensi MIT).", 12.5f, MUTED, false));
        Button reset = button("Reset Profil (koin & kapal kembali awal)", false);
        reset.setTextColor(DANGER);
        reset.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Reset profil?")
                .setMessage("Koin, kapal terbeli, dan rekor akan dihapus. "
                        + "Koin awal 200 dan Kapal Patroli kembali.")
                .setPositiveButton("Reset", (d, w) -> {
                    profile.reset();
                    focusShipId = profile.selected;
                    engine.quality = profile.quality;
                    toast("Profil direset.");
                    showDashboard();
                })
                .setNegativeButton("Batal", null)
                .show());
        about.addView(reset, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT, dpi(48), 0),
                0, 12, 0, 0));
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
        ImageView bg = assetImage("images/cover.jpg", 0);
        bg.setAlpha(0.32f);
        root.addView(bg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView scroll = new ScrollView(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dpi(28), dpi(18), dpi(28), dpi(18));
        scroll.addView(column);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Hero misi bergambar + judul di atasnya.
        FrameLayout hero = new FrameLayout(this);
        hero.addView(assetImage(missionThumb(mission), 16),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(150)));
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.argb(20, 4, 10, 18), Color.argb(215, 4, 10, 18)}));
        hero.addView(shade, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpi(150)));
        LinearLayout heroText = new LinearLayout(this);
        heroText.setOrientation(LinearLayout.VERTICAL);
        heroText.setPadding(dpi(18), dpi(12), dpi(18), dpi(14));
        heroText.addView(text(mission.tagline.toUpperCase(Locale.ROOT), 11, TEAL, true));
        heroText.addView(text(mission.name, 27, INK, true));
        heroText.addView(text(mission.difficulty + " · " + mission.duration
                + " · " + mission.rewardText, 13, ACCENT, true));
        FrameLayout.LayoutParams heroTextLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        hero.addView(heroText, heroTextLp);
        column.addView(hero, lp(ViewGroup.LayoutParams.MATCH_PARENT, dpi(150), 0));

        column.addView(text(mission.desc, 14, MUTED, false),
                margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 12, 0, 10));
        for (String line : mission.briefing) {
            column.addView(text("•  " + line, 13.5f, INK, false),
                    margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 3, 0, 3));
        }
        column.addView(text("•  Gas satu tuas di kanan: geser naik-turun, tuas menetap "
                        + "di tingkatnya (berangkat Maju Pelan). Joystick kiri hanya "
                        + "berbelok. Ikon mata = POV ruang nakhoda, ikon jeda = menu.",
                13.5f, INK, false),
                margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 3, 0, 12));

        Catalog.Ship ship = Catalog.shipById(profile.selected);
        LinearLayout shipRow = new LinearLayout(this);
        shipRow.setOrientation(LinearLayout.HORIZONTAL);
        shipRow.setGravity(Gravity.CENTER_VERTICAL);
        shipRow.addView(assetImage(shipThumb(ship), 8), lp(dpi(84), dpi(52), 0));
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
        shipRow.addView(text(info, 13.5f, ACCENT, true),
                margins(lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 14, 0, 0, 0));
        column.addView(shipRow, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 0, 14));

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
                diffRow.addView(b, margins(lp(0, dpi(50), 1), 0, 0, 12, 0));
            }
            column.addView(diffRow, margins(lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0), 0, 0, 0, 12));
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button back = button("Kembali ke Dashboard", false);
        back.setOnClickListener(v -> showDashboard());
        actions.addView(back, margins(lp(0, dpi(54), 1), 0, 0, 12, 0));
        Button start = button("Berangkat", true);
        start.setTextSize(16);
        start.setOnClickListener(v -> startGame(mission));
        actions.addView(start, lp(0, dpi(54), 2));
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
        TextView loading = text("Memuat kapal dan laut badai…", 16, INK, true);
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
                .setMessage("Badai menunggu. Tuas gas tetap di "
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
