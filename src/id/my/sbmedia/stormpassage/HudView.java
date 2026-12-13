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
 * HUD + kontrol sentuh native di atas GLSurfaceView:
 * joystick kiri hanya belok, telegraph kanan menetap 8 tingkat,
 * tombol POV/Sonar/Jeda, seret menoleh, pinch zoom. HUD kecil di tepi.
 */
public final class HudView extends View {
    private final Engine engine;
    public Runnable onPause = null;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final Map<Integer, String> pointerRoles = new HashMap<>();
    private final Map<Integer, float[]> pointerPos = new HashMap<>();
    private float joyCx, joyCy, joyR, joyKnobX;
    private float teleX, teleTop, teleBottom, teleW;
    private final RectF btnPov = new RectF(), btnAction = new RectF(), btnPause = new RectF();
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
        float pl = getPaddingLeft(), pr = getPaddingRight();
        float pb = getPaddingBottom();
        joyR = d(62);
        joyCx = pl + d(28) + joyR;
        joyCy = h - pb - d(24) - joyR;
        teleW = d(86);
        teleX = w - pr - d(18) - teleW;
        teleTop = h * 0.30f;
        teleBottom = h - pb - d(24);
        float bw = d(92), bh = d(44), gap = d(10);
        float bx = w - pr - d(18) - bw;
        float by = getPaddingTop() + d(64);
        btnPause.set(bx, by, bx + bw, by + bh);
        btnPov.set(bx, by + bh + gap, bx + bw, by + 2 * bh + gap);
        btnAction.set(bx, by + 2 * (bh + gap), bx + bw, by + 3 * bh + 2 * gap);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutZones();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        postInvalidateOnAnimation();
    }

    private void panel(Canvas c, float x, float y, float w, float h, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(alpha, 8, 16, 26));
        c.drawRoundRect(x, y, x + w, y + h, d(12), d(12), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d(1));
        paint.setColor(Color.argb(90, 140, 190, 220));
        c.drawRoundRect(x, y, x + w, y + h, d(12), d(12), paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void text(Canvas c, String s, float x, float y, float sizeSp, int color,
                      Paint.Align align, boolean bold) {
        paint.setColor(color);
        paint.setTextSize(d(sizeSp));
        paint.setTextAlign(align);
        paint.setFakeBoldText(bold);
        c.drawText(s, x, y, paint);
        paint.setFakeBoldText(false);
    }

    private void bar(Canvas c, String label, double frac, boolean danger,
                     float x, float y, float w) {
        text(c, label, x, y + d(11), 10, Color.argb(220, 190, 215, 235),
                Paint.Align.LEFT, false);
        float bx = x + d(64), bw = w - d(64);
        paint.setColor(Color.argb(120, 30, 48, 66));
        c.drawRoundRect(bx, y, bx + bw, y + d(11), d(5), d(5), paint);
        paint.setColor(danger ? Color.rgb(240, 84, 64) : Color.rgb(64, 196, 168));
        float fw = (float) (bw * Rules.clamp(frac, 0, 1));
        if (fw > d(4)) c.drawRoundRect(bx, y, bx + fw, y + d(11), d(5), d(5), paint);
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
        float pl = getPaddingLeft(), pt = getPaddingTop(), pr = getPaddingRight();

        // Panel tujuan + denyut (kiri atas, kecil di tepi)
        float panelW = Math.min(d(430), w * 0.46f);
        panel(c, pl + d(14), pt + d(12), panelW, d(74), 150);
        drawWrapped(c, sim.objective, pl + d(26), pt + d(34), panelW - d(24), 13,
                Color.WHITE, 2);
        double fade = Rules.clamp(1 - engine.sim.pulseAge / 12.0, 0.35, 1);
        int pulseAlpha = (int) (255 * fade);
        text(c, sim.pulseText, pl + d(26), pt + d(74), 12.5f,
                Color.argb(pulseAlpha, 140, 230, 255), Paint.Align.LEFT, true);

        // Panel status kanan atas: waktu, progres, kompas, kecepatan
        float sw = d(210);
        float sx = w - pr - d(14) - sw;
        panel(c, sx, pt + d(12), sw, d(74), 150);
        String timer = sim.timeLimit > 0 ? fmtTime(sim.timeLimit - sim.elapsed)
                : fmtTime(sim.elapsed);
        boolean timerDanger = sim.timeLimit > 0 && sim.timeLimit - sim.elapsed < 120;
        text(c, sim.timerLabel, sx + d(14), pt + d(32), 10.5f,
                Color.argb(220, 190, 215, 235), Paint.Align.LEFT, false);
        text(c, timer, sx + sw - d(14), pt + d(36), 19,
                timerDanger ? Color.rgb(240, 84, 64) : Color.WHITE, Paint.Align.RIGHT, true);
        text(c, sim.progressLabel, sx + d(14), pt + d(58), 12.5f, Color.WHITE,
                Paint.Align.LEFT, true);
        double hdg = Rules.headingDeg(sim.vessel.heading);
        text(c, String.format(Locale.US, "%03.0f°  %.1f m/s", hdg, Math.abs(sim.vessel.speed)),
                sx + sw - d(14), pt + d(58), 12.5f, Color.rgb(140, 230, 255),
                Paint.Align.RIGHT, true);
        // Strip kompas mini
        float compassY = pt + d(78);
        paint.setColor(Color.argb(160, 140, 190, 220));
        paint.setStrokeWidth(d(1.5f));
        c.drawLine(sx + d(14), compassY, sx + sw - d(14), compassY, paint);
        String[] dirs = {"U", "TL", "T", "TG", "S", "BD", "B", "BL"};
        for (int i = 0; i < 8; i++) {
            double rel = Rules.wrapAngle(Math.toRadians(i * 45 - hdg));
            if (Math.abs(rel) > 1.2) continue;
            float x = sx + sw / 2 + (float) (rel / 1.2) * (sw / 2 - d(16));
            text(c, dirs[i], x, compassY - d(2), 9, Color.argb(230, 200, 225, 245),
                    Paint.Align.CENTER, i % 2 == 0);
        }

        // Peringatan gelombang raksasa
        if (!sim.warning.isEmpty()) {
            paint.setColor(Color.argb(190, 120, 24, 16));
            float ww = Math.min(w * 0.7f, d(640));
            c.drawRoundRect((w - ww) / 2, pt + d(96), (w + ww) / 2, pt + d(132),
                    d(10), d(10), paint);
            text(c, sim.warning, w / 2, pt + d(120), 13.5f, Color.WHITE,
                    Paint.Align.CENTER, true);
        }

        // Notifikasi tengah
        if (engine.time < sim.noticeUntil && !sim.notice.isEmpty()) {
            float ww = Math.min(w * 0.62f, d(560));
            panel(c, (w - ww) / 2, h * 0.20f, ww, d(56), 185);
            drawWrapped(c, sim.notice, w / 2, h * 0.20f + d(24), ww - d(32), 14,
                    Color.WHITE, 2, Paint.Align.CENTER);
        }

        // Bar status kiri bawah di atas joystick
        float barX = pl + d(14);
        float barW = d(230);
        float barY = joyCy - joyR - d(86);
        panel(c, barX, barY - d(8), barW + d(16), sim.extraValue >= 0 ? d(92) : d(72), 140);
        bar(c, "Lambung " + Math.max(0, Math.round(sim.hull)) + "%", sim.hull / 100,
                sim.hull < 30, barX + d(8), barY, barW);
        bar(c, sim.invulnerable ? "Bahan bakar ∞" : "Bahan bakar " + Math.round(sim.fuel),
                sim.fuelMax > 0 ? sim.fuel / sim.fuelMax : 0,
                sim.fuel < sim.fuelMax * 0.22, barX + d(8), barY + d(20), barW);
        bar(c, sim.overheated ? "OVERHEAT" : "Mesin " + Math.round(sim.heat) + "°",
                sim.heat / 100, sim.heat > 78, barX + d(8), barY + d(40), barW);
        if (sim.extraValue >= 0) {
            bar(c, sim.extraLabel + " " + Math.round(sim.extraValue) + "%",
                    sim.extraValue / 100, sim.extraDanger, barX + d(8), barY + d(60), barW);
        }

        // Tombol kanan
        drawButton(c, btnPause, "Jeda");
        drawButton(c, btnPov, engine.bridgePov ? "POV Luar" : "POV Kabin");
        String actionLabel = sim.mission.id.equals("free") ? "Keluar"
                : sim.mission.id.equals("explore")
                ? (sim.sonarCooldown > 0
                        ? "Sonar " + (int) Math.ceil(sim.sonarCooldown) + "d" : "Sonar")
                : null;
        if (actionLabel != null) drawButton(c, btnAction, actionLabel);

        // Joystick kemudi (hanya belok)
        paint.setColor(Color.argb(110, 10, 22, 36));
        c.drawCircle(joyCx, joyCy, joyR, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d(2));
        paint.setColor(Color.argb(170, 140, 200, 235));
        c.drawCircle(joyCx, joyCy, joyR, paint);
        c.drawLine(joyCx - joyR + d(10), joyCy, joyCx + joyR - d(10), joyCy, paint);
        paint.setStyle(Paint.Style.FILL);
        float knobX = joyCx + (float) engine.rudderInput * joyR * 0.72f;
        paint.setColor(Color.argb(235, 240, 248, 255));
        c.drawCircle(knobX, joyCy, d(26), paint);
        paint.setColor(Color.rgb(16, 42, 66));
        c.drawCircle(knobX, joyCy, d(17), paint);
        text(c, "KEMUDI", joyCx, joyCy + joyR + d(16), 10,
                Color.argb(220, 190, 215, 235), Paint.Align.CENTER, true);
        text(c, "◀", joyCx - joyR + d(14), joyCy + d(5), 13,
                Color.argb(200, 200, 230, 250), Paint.Align.CENTER, true);
        text(c, "▶", joyCx + joyR - d(14), joyCy + d(5), 13,
                Color.argb(200, 200, 230, 250), Paint.Align.CENTER, true);

        // Telegraph gas menetap kanan
        panel(c, teleX, teleTop - d(30), teleW, teleBottom - teleTop + d(38), 150);
        text(c, "TELEGRAPH", teleX + teleW / 2, teleTop - d(12), 10,
                Color.argb(220, 190, 215, 235), Paint.Align.CENTER, true);
        float trackX = teleX + d(20);
        paint.setColor(Color.argb(170, 90, 130, 160));
        paint.setStrokeWidth(d(4));
        c.drawLine(trackX, teleTop, trackX, teleBottom, paint);
        for (int i = 0; i < 8; i++) {
            float y = teleYForIndex(i);
            boolean active = i == engine.telegraph;
            paint.setColor(active ? Color.rgb(255, 176, 66)
                    : Color.argb(200, 170, 200, 225));
            c.drawCircle(trackX, y, active ? d(7) : d(4), paint);
            text(c, Rules.TELEGRAPH_SHORT[i], trackX + d(14), y + d(4), 10.5f,
                    active ? Color.rgb(255, 196, 96) : Color.argb(215, 200, 222, 240),
                    Paint.Align.LEFT, active);
        }
        float leverY = teleYForIndex(engine.telegraph);
        paint.setColor(Color.rgb(255, 176, 66));
        c.drawRoundRect(trackX - d(13), leverY - d(10), trackX + d(13), leverY + d(10),
                d(6), d(6), paint);
        text(c, Rules.TELEGRAPH_LABEL[engine.telegraph], teleX + teleW / 2,
                teleBottom + d(20) > h ? teleBottom - d(6) : teleBottom + d(20), 11,
                Color.rgb(255, 196, 96), Paint.Align.CENTER, true);

        // Bar tahan posisi tengah bawah
        if (sim.holdVisible) {
            float hw = Math.min(w * 0.44f, d(460));
            float hx = (w - hw) / 2, hy = h - getPaddingBottom() - d(58);
            panel(c, hx, hy, hw, d(44), 175);
            text(c, sim.holdLabel, w / 2, hy + d(19), 12.5f, Color.WHITE,
                    Paint.Align.CENTER, true);
            paint.setColor(Color.argb(130, 40, 64, 88));
            c.drawRoundRect(hx + d(14), hy + d(27), hx + hw - d(14), hy + d(36),
                    d(4), d(4), paint);
            paint.setColor(Color.rgb(64, 216, 178));
            float fw = (float) ((hw - d(28)) * sim.holdProgress);
            if (fw > d(4)) c.drawRoundRect(hx + d(14), hy + d(27),
                    hx + d(14) + fw, hy + d(36), d(4), d(4), paint);
        }

        if (getVisibility() == VISIBLE) postInvalidateOnAnimation();
    }

    private float teleYForIndex(int i) {
        // Indeks 7 (Maju Penuh) di atas, 0 (Mundur Penuh) di bawah.
        return teleBottom - (teleBottom - teleTop) * i / 7f;
    }

    private void drawButton(Canvas c, RectF r, String label) {
        paint.setColor(Color.argb(165, 10, 24, 40));
        c.drawRoundRect(r, d(12), d(12), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d(1.5f));
        paint.setColor(Color.argb(180, 140, 200, 235));
        c.drawRoundRect(r, d(12), d(12), paint);
        paint.setStyle(Paint.Style.FILL);
        text(c, label, r.centerX(), r.centerY() + d(5), 13, Color.WHITE,
                Paint.Align.CENTER, true);
    }

    private void drawWrapped(Canvas c, String s, float x, float y, float maxW,
                             float sizeSp, int color, int maxLines) {
        drawWrapped(c, s, x, y, maxW, sizeSp, color, maxLines, Paint.Align.LEFT);
    }

    private void drawWrapped(Canvas c, String s, float x, float y, float maxW,
                             float sizeSp, int color, int maxLines, Paint.Align align) {
        paint.setTextSize(d(sizeSp));
        paint.setColor(color);
        paint.setTextAlign(align);
        String[] words = s.split(" ");
        StringBuilder line = new StringBuilder();
        int lines = 0;
        float ly = y;
        for (String word : words) {
            String trial = line.length() == 0 ? word : line + " " + word;
            if (paint.measureText(trial) > maxW && line.length() > 0) {
                c.drawText(line.toString(), x, ly, paint);
                lines++;
                ly += d(sizeSp + 4);
                if (lines >= maxLines) return;
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(trial);
            }
        }
        if (line.length() > 0 && lines < maxLines) c.drawText(line.toString(), x, ly, paint);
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
                if (role.equals("telegraph")) updateTelegraph(y);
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
                    else if (role.equals("telegraph")) updateTelegraph(py);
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

    private String classify(float x, float y) {
        if (btnPause.contains(x, y)) return "pause";
        if (btnPov.contains(x, y)) return "pov";
        boolean actionVisible = engine.sim.mission.id.equals("free")
                || engine.sim.mission.id.equals("explore");
        if (actionVisible && btnAction.contains(x, y)) return "action";
        if (Math.hypot(x - joyCx, y - joyCy) < joyR * 1.45) return "joystick";
        if (x > teleX - d(16) && x < teleX + teleW + d(10)
                && y > teleTop - d(40) && y < teleBottom + d(16)) return "telegraph";
        return "look";
    }

    private void updateJoystick(float x) {
        engine.rudderInput = Rules.clamp((x - joyCx) / (joyR * 0.85), -1, 1);
    }

    private void updateTelegraph(float y) {
        double frac = Rules.clamp((teleBottom - y) / (teleBottom - teleTop), 0, 1);
        engine.telegraph = (int) Math.round(frac * 7);
    }
}
