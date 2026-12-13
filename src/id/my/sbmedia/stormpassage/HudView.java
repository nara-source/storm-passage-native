package id.my.sbmedia.stormpassage;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * HUD minimal + kontrol sentuh native di atas GLSurfaceView.
 *
 * Gas = SATU tuas kapal asli di rel ramping kanan: handle+stem digeser
 * naik-turun, menetap (snap) di detent telegraph 8 tingkat, STOP terasa
 * di tengah, TANPA daftar label tingkat — label aktif hanya pill kecil
 * di samping tuas saat digeser lalu memudar. Tombol jeda/POV/sonar ikon
 * bulat kecil berjajar di tepi atas (keluar lewat menu jeda). Gauge
 * bar tipis kecil tanpa blok latar, objektif satu baris memudar,
 * timer/kecepatan/progres/kompas satu baris kecil tepi atas, joystick
 * kecil hanya belok, peringatan/toast pill kecil memudar.
 * Seret layar menoleh, pinch zoom.
 */
public final class HudView extends View {
    private final Engine engine;
    public Runnable onPause = null;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final Map<Integer, String> pointerRoles = new HashMap<>();
    private final Map<Integer, float[]> pointerPos = new HashMap<>();

    // Zona kontrol (dihitung layoutZones dari ukuran + safe-area).
    private float joyCx, joyCy, joyR;
    private float railX, railTop, railBottom;
    private float btnPauseX, btnPauseY, btnPovX, btnPovY, btnActionX, btnActionY;
    private static final float BTN_R = 20f; // dp, ikon bulat kecil

    // Keadaan tuas tunggal.
    private boolean leverDragging = false;
    private float leverDragY = -1;
    private float leverDisplayY = -1;
    private int lastTelegraph = -1;
    private long leverLabelUntilMs = 0;

    // Objektif memudar sesudah berubah.
    private String lastObjective = "";
    private double objectiveChangedAt = 0;

    private double pinchDist = 0;

    public HudView(Context ctx, Engine engine) {
        super(ctx);
        this.engine = engine;
        dp = ctx.getResources().getDisplayMetrics().density;
        setFocusable(true);
    }

    private float d(float v) { return v * dp; }

    private void layoutZones() {
        float w = getWidth(), h = getHeight();
        float pl = getPaddingLeft(), pt = getPaddingTop();
        float pr = getPaddingRight(), pb = getPaddingBottom();
        joyR = d(44);
        joyCx = pl + d(64);
        joyCy = h - pb - d(58);
        railX = w - pr - d(30);
        railTop = pt + d(66);
        railBottom = h - pb - d(30);
        btnPauseY = btnPovY = btnActionY = pt + d(28);
        btnPauseX = w - pr - d(28);
        btnPovX = btnPauseX - d(50);
        btnActionX = btnPovX - d(50);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutZones();
        leverDisplayY = -1;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        postInvalidateOnAnimation();
    }

    private void text(Canvas c, String s, float x, float y, float sizeSp, int color,
                      Paint.Align align, boolean bold) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(d(sizeSp));
        paint.setTextAlign(align);
        paint.setFakeBoldText(bold);
        paint.setShadowLayer(d(3), 0, d(1), Color.argb(200, 0, 0, 0));
        c.drawText(s, x, y, paint);
        paint.clearShadowLayer();
        paint.setFakeBoldText(false);
    }

    private float textWidth(String s, float sizeSp, boolean bold) {
        paint.setTextSize(d(sizeSp));
        paint.setFakeBoldText(bold);
        float w = paint.measureText(s);
        paint.setFakeBoldText(false);
        return w;
    }

    /** Pill kecil memudar di tengah (peringatan / toast). */
    private void pill(Canvas c, String s, float cx, float cy, int bgColor,
                      int fgColor, float alpha) {
        float tw = textWidth(s, 11.5f, true);
        float pw = tw + d(26), ph = d(26);
        int bgA = (int) (Color.alpha(bgColor) * alpha);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(bgA, Color.red(bgColor),
                Color.green(bgColor), Color.blue(bgColor)));
        c.drawRoundRect(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2,
                ph / 2, ph / 2, paint);
        int fgA = (int) (255 * alpha);
        text(c, s, cx, cy + d(4), 11.5f,
                Color.argb(fgA, Color.red(fgColor), Color.green(fgColor),
                        Color.blue(fgColor)),
                Paint.Align.CENTER, true);
    }

    /** Gauge bar tipis: label mungil + nilai, tanpa blok latar. */
    private void gauge(Canvas c, String label, double frac, boolean danger,
                       float x, float y) {
        text(c, label, x, y + d(3.5f), 9, Color.argb(225, 200, 222, 240),
                Paint.Align.LEFT, false);
        float bx = x + d(66), bw = d(48);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(110, 16, 34, 52));
        c.drawRoundRect(bx, y - d(3), bx + bw, y + d(3), d(3), d(3), paint);
        paint.setColor(danger ? Color.argb(235, 240, 84, 64)
                : Color.argb(220, 64, 216, 178));
        float fw = (float) (bw * Rules.clamp(frac, 0, 1));
        if (fw > d(3))
            c.drawRoundRect(bx, y - d(3), bx + fw, y + d(3), d(3), d(3), paint);
    }

    private String fmtTime(double seconds) {
        int s = Math.max(0, (int) Math.ceil(seconds));
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        layoutZones();
        MissionSim sim = engine.sim;
        float w = getWidth(), h = getHeight();
        float pl = getPaddingLeft(), pt = getPaddingTop(), pb = getPaddingBottom();

        if (!sim.objective.equals(lastObjective)) {
            lastObjective = sim.objective;
            objectiveChangedAt = engine.time;
        }
        if (engine.telegraph != lastTelegraph) {
            if (lastTelegraph >= 0)
                leverLabelUntilMs = System.currentTimeMillis() + 1600;
            lastTelegraph = engine.telegraph;
        }

        // Objektif satu baris kecil kiri atas, memudar; denyut sinyal di bawahnya.
        double objAge = engine.time - objectiveChangedAt;
        int objAlpha = (int) (255 * Rules.clamp(1 - objAge / 14.0, 0.4, 1));
        String objective = sim.objective;
        float maxObjW = w * 0.30f;
        while (objective.length() > 8 && textWidth(objective, 11, true) > maxObjW)
            objective = objective.substring(0, objective.length() - 2);
        if (!objective.equals(sim.objective)) objective = objective.trim() + "…";
        text(c, objective, pl + d(14), pt + d(20), 11,
                Color.argb(objAlpha, 240, 248, 255), Paint.Align.LEFT, true);
        double pulseFade = Rules.clamp(1 - sim.pulseAge / 12.0, 0.35, 1);
        text(c, sim.pulseText, pl + d(14), pt + d(37), 10,
                Color.argb((int) (255 * pulseFade), 140, 230, 255),
                Paint.Align.LEFT, false);

        // Satu baris kecil tepi atas: timer · progres · kompas · kecepatan.
        String timer = sim.timeLimit > 0 ? fmtTime(sim.timeLimit - sim.elapsed)
                : fmtTime(sim.elapsed);
        boolean timerDanger = sim.timeLimit > 0 && sim.timeLimit - sim.elapsed < 120;
        double hdg = Rules.headingDeg(sim.vessel.heading);
        String status = timer + "  ·  " + sim.progressLabel + "  ·  "
                + String.format(Locale.US, "%03.0f°  %.1f m/s", hdg,
                        Math.abs(sim.vessel.speed));
        text(c, status, w / 2, pt + d(20), 11.5f,
                timerDanger ? Color.rgb(255, 120, 100) : Color.argb(235, 240, 248, 255),
                Paint.Align.CENTER, true);

        // Peringatan gelombang: pill kecil, arah terbaca di teksnya.
        if (!sim.warning.isEmpty()) {
            pill(c, sim.warning, w / 2, pt + d(58),
                    Color.argb(185, 130, 26, 16), Color.WHITE, 1f);
        }

        // Toast/notifikasi: pill kecil memudar di akhir umurnya.
        if (engine.time < sim.noticeUntil && !sim.notice.isEmpty()) {
            double remain = sim.noticeUntil - engine.time;
            float alpha = (float) Rules.clamp(remain / 0.7, 0, 1);
            String notice = sim.notice;
            while (notice.length() > 8 && textWidth(notice, 11.5f, true) > w * 0.66f)
                notice = notice.substring(0, notice.length() - 2);
            if (!notice.equals(sim.notice)) notice = notice.trim() + "…";
            pill(c, notice, w / 2, h * 0.20f,
                    Color.argb(180, 10, 26, 42), Color.WHITE, alpha);
        }

        // Gauge tipis kiri, di atas joystick, tanpa blok latar.
        float gx = pl + d(14);
        float gy = joyCy - joyR - d(46);
        gauge(c, "Lambung " + Math.max(0, Math.round(sim.hull)) + "%",
                sim.hull / 100, sim.hull < 30, gx, gy);
        gauge(c, sim.invulnerable ? "Bensin ∞" : "Bensin " + Math.round(sim.fuel),
                sim.fuelMax > 0 ? sim.fuel / sim.fuelMax : 0,
                sim.fuel < sim.fuelMax * 0.22, gx, gy + d(15));
        gauge(c, sim.overheated ? "OVERHEAT" : "Mesin " + Math.round(sim.heat) + "°",
                sim.heat / 100, sim.heat > 78, gx, gy + d(30));
        if (sim.extraValue >= 0) {
            String extraShort = sim.extraLabel.contains("kargo") ? "Kargo"
                    : sim.extraLabel.contains("Tegangan") ? "Tali" : sim.extraLabel;
            gauge(c, extraShort + " " + Math.round(sim.extraValue) + "%",
                    sim.extraValue / 100, sim.extraDanger, gx, gy + d(45));
        }

        drawIconButtons(c, sim);
        drawJoystick(c);
        drawLever(c);

        // Progress rescue/scan/sandar: bar ramping bawah tengah.
        if (sim.holdVisible) {
            float hw = Math.min(w * 0.36f, d(320));
            float hx = (w - hw) / 2, hy = h - pb - d(30);
            text(c, sim.holdLabel, w / 2, hy - d(6), 10.5f,
                    Color.argb(240, 240, 248, 255), Paint.Align.CENTER, true);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(120, 16, 34, 52));
            c.drawRoundRect(hx, hy, hx + hw, hy + d(5), d(2.5f), d(2.5f), paint);
            paint.setColor(Color.rgb(64, 216, 178));
            float fw = (float) (hw * Rules.clamp(sim.holdProgress, 0, 1));
            if (fw > d(3))
                c.drawRoundRect(hx, hy, hx + fw, hy + d(5), d(2.5f), d(2.5f), paint);
        }

        if (getVisibility() == VISIBLE) postInvalidateOnAnimation();
    }

    private void iconCircle(Canvas c, float cx, float cy, boolean active) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(135, 8, 20, 34));
        c.drawCircle(cx, cy, d(BTN_R), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d(1.4f));
        paint.setColor(active ? Color.argb(230, 255, 176, 66)
                : Color.argb(170, 150, 200, 230));
        c.drawCircle(cx, cy, d(BTN_R), paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawIconButtons(Canvas c, MissionSim sim) {
        // Jeda (keluar lewat menu jeda).
        iconCircle(c, btnPauseX, btnPauseY, false);
        paint.setColor(Color.argb(240, 240, 248, 255));
        c.drawRect(btnPauseX - d(6), btnPauseY - d(7),
                btnPauseX - d(1.5f), btnPauseY + d(7), paint);
        c.drawRect(btnPauseX + d(1.5f), btnPauseY - d(7),
                btnPauseX + d(6), btnPauseY + d(7), paint);

        // POV kabin/luar: ikon mata.
        iconCircle(c, btnPovX, btnPovY, engine.bridgePov);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d(1.8f));
        paint.setColor(Color.argb(240, 240, 248, 255));
        RectF eye = new RectF(btnPovX - d(10), btnPovY - d(6),
                btnPovX + d(10), btnPovY + d(6));
        c.drawOval(eye, paint);
        paint.setStyle(Paint.Style.FILL);
        c.drawCircle(btnPovX, btnPovY, d(3.2f), paint);

        // Aksi misi: sonar (explore) / keluar (free). Misi lain: tidak ada.
        if (sim.mission.id.equals("explore")) {
            iconCircle(c, btnActionX, btnActionY, sim.sonarCooldown <= 0);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(d(1.8f));
            paint.setColor(Color.argb(240, 140, 230, 255));
            for (float r : new float[]{4.5f, 8f, 11.5f}) {
                RectF arc = new RectF(btnActionX - d(r), btnActionY - d(r),
                        btnActionX + d(r), btnActionY + d(r));
                c.drawArc(arc, -55, 110, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(btnActionX - d(6), btnActionY, d(2.4f), paint);
            if (sim.sonarCooldown > 0) {
                text(c, String.valueOf((int) Math.ceil(sim.sonarCooldown)),
                        btnActionX, btnActionY + d(BTN_R + 12), 9,
                        Color.argb(220, 200, 222, 240), Paint.Align.CENTER, true);
            }
        } else if (sim.mission.id.equals("free")) {
            iconCircle(c, btnActionX, btnActionY, false);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(d(2.2f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Color.argb(240, 240, 248, 255));
            c.drawLine(btnActionX - d(6), btnActionY - d(6),
                    btnActionX + d(6), btnActionY + d(6), paint);
            c.drawLine(btnActionX + d(6), btnActionY - d(6),
                    btnActionX - d(6), btnActionY + d(6), paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawJoystick(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(70, 8, 20, 34));
        c.drawCircle(joyCx, joyCy, joyR, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d(1.6f));
        paint.setColor(Color.argb(150, 150, 200, 230));
        c.drawCircle(joyCx, joyCy, joyR, paint);
        c.drawLine(joyCx - joyR + d(9), joyCy, joyCx + joyR - d(9), joyCy, paint);
        paint.setStyle(Paint.Style.FILL);
        text(c, "◀", joyCx - joyR + d(11), joyCy + d(4), 10,
                Color.argb(180, 200, 230, 250), Paint.Align.CENTER, true);
        text(c, "▶", joyCx + joyR - d(11), joyCy + d(4), 10,
                Color.argb(180, 200, 230, 250), Paint.Align.CENTER, true);
        float knobX = joyCx + (float) engine.rudderInput * joyR * 0.7f;
        paint.setColor(Color.argb(235, 240, 248, 255));
        c.drawCircle(knobX, joyCy, d(17), paint);
        paint.setColor(Color.rgb(16, 42, 66));
        c.drawCircle(knobX, joyCy, d(10), paint);
    }

    private float leverYForIndex(int i) {
        // Indeks 7 (Maju Penuh) di atas, 0 (Mundur Penuh) di bawah.
        return railBottom - (railBottom - railTop) * i / 7f;
    }

    private void drawLever(Canvas c) {
        // Rel ramping + takik detent kecil (tanpa label tingkat).
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(90, 8, 20, 34));
        c.drawRoundRect(railX - d(7), railTop - d(14), railX + d(7),
                railBottom + d(14), d(7), d(7), paint);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d(4));
        paint.setColor(Color.argb(190, 110, 150, 180));
        c.drawLine(railX, railTop, railX, railBottom, paint);
        for (int i = 0; i < 8; i++) {
            float y = leverYForIndex(i);
            boolean stop = i == Rules.TELEGRAPH_STOP;
            paint.setStrokeWidth(stop ? d(3) : d(2));
            paint.setColor(stop ? Color.argb(235, 255, 176, 66)
                    : Color.argb(170, 180, 210, 235));
            float len = stop ? d(11) : d(6);
            c.drawLine(railX - len, y, railX + d(2), y, paint);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStyle(Paint.Style.FILL);

        // Handle+stem: mengikuti jari saat digeser, snap halus ke detent.
        float targetY = leverDragging && leverDragY >= 0
                ? leverDragY : leverYForIndex(engine.telegraph);
        if (leverDisplayY < 0) leverDisplayY = targetY;
        leverDisplayY += (targetY - leverDisplayY) * (leverDragging ? 0.65f : 0.35f);
        if (Math.abs(targetY - leverDisplayY) < 0.5f) leverDisplayY = targetY;
        float hy = leverDisplayY;
        paint.setColor(Color.argb(235, 210, 225, 240));
        c.drawRoundRect(railX - d(24), hy - d(3), railX + d(2), hy + d(3),
                d(3), d(3), paint);
        paint.setColor(Color.rgb(255, 176, 66));
        c.drawCircle(railX - d(26), hy, d(14), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d(2));
        paint.setColor(Color.argb(220, 90, 58, 10));
        c.drawCircle(railX - d(26), hy, d(14), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(70, 44, 8));
        c.drawCircle(railX - d(26), hy, d(5.5f), paint);

        // Label aktif: pill kecil samping tuas, muncul saat digeser lalu memudar.
        long remainMs = leverLabelUntilMs - System.currentTimeMillis();
        if (leverDragging || remainMs > 0) {
            float alpha = leverDragging ? 1f
                    : (float) Rules.clamp(remainMs / 600.0, 0, 1);
            String label = Rules.TELEGRAPH_LABEL[engine.telegraph];
            float tw = textWidth(label, 11, true);
            float pw = tw + d(20), ph = d(24);
            float px = railX - d(46) - pw;
            paint.setColor(Color.argb((int) (190 * alpha), 10, 26, 42));
            c.drawRoundRect(px, hy - ph / 2, px + pw, hy + ph / 2,
                    ph / 2, ph / 2, paint);
            text(c, label, px + pw / 2, hy + d(4), 11,
                    Color.argb((int) (255 * alpha), 255, 205, 120),
                    Paint.Align.CENTER, true);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        layoutZones();
        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        int id = e.getPointerId(idx);
        float x = e.getX(idx), y = e.getY(idx);
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                String role = classify(x, y);
                if (role.equals("pause")) {
                    if (onPause != null) onPause.run();
                    return true;
                }
                if (role.equals("pov")) {
                    engine.togglePov();
                    return true;
                }
                if (role.equals("action")) {
                    engine.sim.action(engine.time);
                    return true;
                }
                pointerRoles.put(id, role);
                pointerPos.put(id, new float[]{x, y});
                if (role.equals("joystick")) updateJoystick(x);
                if (role.equals("lever")) {
                    leverDragging = true;
                    updateLever(y);
                }
                updatePinch(e);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                for (int i = 0; i < e.getPointerCount(); i++) {
                    int pid = e.getPointerId(i);
                    String role = pointerRoles.get(pid);
                    float px = e.getX(i), py = e.getY(i);
                    float[] prev = pointerPos.get(pid);
                    if (role == null || prev == null) continue;
                    if (role.equals("joystick")) updateJoystick(px);
                    else if (role.equals("lever")) updateLever(py);
                    else if (role.equals("look")) {
                        if (countRole("look") < 2) engine.pan(px - prev[0], py - prev[1]);
                    }
                    prev[0] = px; prev[1] = py;
                }
                if (countRole("look") >= 2) {
                    double dist = lookDistance(e);
                    if (pinchDist > 0 && dist > 0)
                        engine.zoom(-Math.log(dist / pinchDist));
                    pinchDist = dist;
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL: {
                String role = pointerRoles.remove(id);
                pointerPos.remove(id);
                if ("joystick".equals(role)) engine.rudderInput = 0;
                if ("lever".equals(role)) {
                    leverDragging = false;
                    leverDragY = -1;
                    leverLabelUntilMs = System.currentTimeMillis() + 1600;
                }
                if (countRole("look") < 2) pinchDist = 0;
                return true;
            }
            default:
                return true;
        }
    }

    private int countRole(String role) {
        int n = 0;
        for (String r : pointerRoles.values()) if (role.equals(r)) n++;
        return n;
    }

    private void updatePinch(MotionEvent e) {
        if (countRole("look") >= 2) pinchDist = lookDistance(e);
    }

    private double lookDistance(MotionEvent e) {
        float[] a = null, b = null;
        for (int i = 0; i < e.getPointerCount(); i++) {
            int pid = e.getPointerId(i);
            if ("look".equals(pointerRoles.get(pid))) {
                if (a == null) a = new float[]{e.getX(i), e.getY(i)};
                else b = new float[]{e.getX(i), e.getY(i)};
            }
        }
        if (a == null || b == null) return 0;
        return Math.hypot(a[0] - b[0], a[1] - b[1]);
    }

    private boolean nearButton(float x, float y, float cx, float cy) {
        return Math.hypot(x - cx, y - cy) <= d(BTN_R + 7);
    }

    private String classify(float x, float y) {
        if (nearButton(x, y, btnPauseX, btnPauseY)) return "pause";
        if (nearButton(x, y, btnPovX, btnPovY)) return "pov";
        boolean actionVisible = engine.sim.mission.id.equals("free")
                || engine.sim.mission.id.equals("explore");
        if (actionVisible && nearButton(x, y, btnActionX, btnActionY)) return "action";
        if (Math.hypot(x - joyCx, y - joyCy) < joyR * 1.35) return "joystick";
        if (x > railX - d(52) && y > railTop - d(30) && y < railBottom + d(30))
            return "lever";
        return "look";
    }

    private void updateJoystick(float x) {
        engine.rudderInput = Rules.clamp((x - joyCx) / (joyR * 0.85), -1, 1);
    }

    private void updateLever(float y) {
        leverDragY = (float) Rules.clamp(y, railTop, railBottom);
        double frac = Rules.clamp((railBottom - leverDragY) / (railBottom - railTop), 0, 1);
        engine.telegraph = Rules.telegraphIndexForFrac(frac);
        leverLabelUntilMs = System.currentTimeMillis() + 1600;
    }
}
