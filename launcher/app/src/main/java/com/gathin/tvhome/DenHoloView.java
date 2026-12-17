package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.util.Calendar;
import java.util.Locale;
import java.util.Random;

/**
 * The Holo Home (Reactor looks, "holo": true): Home's clock block gives way to a big reactor holding the time, with
 * the greeting above it and the date below; glass panels on the right show what's next from the Fan Hub and what the
 * voice said last. Light pulses run down the grid floor, a scan line drifts over, specks rise, and the reactor glows
 * with the voice. It sits behind Home's own content (the pills and the app row stay on top and work as always) and
 * takes no focus. Still, apart from the clock ticking, when motion is off or Calm.
 */
final class DenHoloView extends FrameLayout {
    private static final Uri TURNS = Uri.parse("content://tv.den.fanhub.games/turns");
    private static final float RX = 430, RY = 340, RR = 280;   // the reactor's centre and size on the 1920x1080 grid

    private final int accent;
    private final boolean moving;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float[][] specks = new float[42][3];
    private final float[][] comets = new float[10][3];   // {line -7..7, phase, ms per run}
    private final long start = SystemClock.uptimeMillis();
    private final Typeface mono, light, bold;
    private java.util.List<String[]> turns = new java.util.ArrayList<>();   // {title, when, live}
    long frozenAt = -1;   // tests draw one moment

    private final Runnable read = new Runnable() {
        @Override public void run() {
            Context ctx = getContext();
            new Thread(() -> {
                java.util.List<String[]> n = next(ctx, System.currentTimeMillis());
                post(() -> { turns = n; invalidate(); });
            }).start();
            postDelayed(this, 60_000);
        }
    };

    /** Puts the Holo Home behind Home's content and hides Home's own clock block; null when it can't. */
    static DenHoloView attach(Activity a, DenLooks.Look look, boolean motion) {
        ViewGroup root = a.findViewById(R.id.root);
        View block = a.findViewById(R.id.leftBlock);
        if (root == null || block == null) return null;
        int index = root.getChildCount();
        for (int i = 0; i < root.getChildCount(); i++) if (contains(root.getChildAt(i), block)) { index = i; break; }
        int accent;
        try { accent = Color.parseColor(look.accent); } catch (RuntimeException e) { accent = 0xff38d8ff; }
        DenHoloView v = new DenHoloView(a, look.clock, accent, motion && !DenSettings.calm(a));
        v.homeBox = index < root.getChildCount() ? root.getChildAt(index) : null;   // Home's own content, dimmed when idle
        v.glassBand = a.findViewById(R.id.glass);
        root.addView(v, index, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        poke();
        block.setAlpha(0f);   // see-through, not gone: it keeps its room, so the row stays where it was (Home sets its visibility itself)
        // Home's title shelf (the match panel over the row) would sit on the reactor: the glass panel shows it instead.
        for (int id : new int[]{R.id.hero, R.id.heroScrim}) { View h = a.findViewById(id); if (h != null) h.setVisibility(View.GONE); }
        return v;
    }

    private static boolean contains(View parent, View child) {
        for (View v = child; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) if (v == parent) return true;
        return false;
    }

    DenHoloView(Context ctx, String clock, int accent, boolean moving) {
        super(ctx);
        this.accent = accent;
        this.moving = moving;
        calm = DenSettings.prefs(ctx).getBoolean(CALM, false);
        setWillNotDraw(false);
        setFocusable(false);
        setClipChildren(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        mono = Typeface.MONOSPACE;
        Typeface outfit;
        try { outfit = ctx.getResources().getFont(R.font.outfit); } catch (Exception e) { outfit = Typeface.SANS_SERIF; }
        light = android.os.Build.VERSION.SDK_INT >= 28 ? Typeface.create(outfit, 300, false) : outfit;
        bold = android.os.Build.VERSION.SDK_INT >= 28 ? Typeface.create(outfit, 700, false) : Typeface.DEFAULT_BOLD;
        Random random = new Random(7);
        for (float[] s : specks) { s[0] = random.nextFloat() * 1920; s[1] = random.nextFloat() * 1080; s[2] = 0.3f + random.nextFloat() * 0.7f; }
        Random r2 = new Random(11);
        for (float[] cm : comets) { cm[0] = r2.nextInt(15) - 7; cm[1] = r2.nextFloat(); cm[2] = 2600 + r2.nextFloat() * 1800; }
    }

    /** The calm background (phone: Tweak → Motion): no comets on the floor, a much darker background. */
    static final String CALM = "holo_calm";
    private final boolean calm;

    /** A Holo Home is on screen. */
    static volatile boolean live;

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        live = true;
        read.run();
    }

    @Override protected void onDetachedFromWindow() {
        live = false;
        cover = 0;
        removeCallbacks(read);
        super.onDetachedFromWindow();
    }

    private static int a(int colour, float alpha) { return (Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24) | (colour & 0xffffff); }

    @Override protected void onDraw(Canvas c) {
        float s = getWidth() / 1920f;
        long el = frozenAt >= 0 ? frozenAt : SystemClock.uptimeMillis() - start;
        float glow = DenVoice.glow();
        c.save();
        c.scale(s, s);
        if (calm) c.drawColor(0xb8000000);   // calm: the wallpaper's floor and glow mostly dimmed away
        comets(c, el);
        // Specks rising (calm: fewer, fainter and still).
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < specks.length; i += calm ? 3 : 1) {
            float[] sp = specks[i];
            float y = ((sp[1] - (moving && !calm ? el * 0.018f * sp[2] : 0)) % 1080 + 1080) % 1080;
            p.setColor(a(Color.WHITE, (calm ? 0.4f : 1f) * (0.08f + 0.25f * sp[2])));
            c.drawCircle(sp[0], y, 1.2f + sp[2] * 1.6f, p);
        }
        // The reactor: turning, quicker while it's lit.
        spin += moving ? (frameGap(el) / 1000f) * (14 + glow * 90) : 0;
        Context ctx = getContext();
        String vname = DenVoice.prefs(ctx).getString(DenVoice.NAME, "");
        String status = !DenVoice.on(ctx) ? "STANDBY" : DenVoice.level() > 0 ? "SPEAKING" : glow > 0 ? "LISTENING" : "ONLINE";
        DenReactor.draw(c, p, t, RX, RY, RR, accent, spin, glow, 1, DenReactor.dotted(vname.isEmpty() ? "den" : vname), status, light, mono);
        texts(c);
        Object[] up = DenVoice.brief();
        briefK = briefForTest ? 1 : up != null ? Math.min(1, briefK + 0.06f) : Math.max(0, briefK - 0.08f);
        if (briefK < 1) {   // Up next and the voice give way to the brief
            int layer = briefK > 0 ? c.saveLayerAlpha(0, 0, 1920, 1080, Math.round((1 - briefK) * 255)) : -1;
            panels(c);
            if (layer >= 0) c.restoreToCount(layer);
        }
        brief(c, el);
        idle(c, el);
        c.restore();
        if (moving) postInvalidateDelayed(glow > 0 ? 33 : 40);
        else postInvalidateDelayed(30_000);
    }

    private float spin;
    private long lastFrame = -1;

    // ---- the idle command centre ----------------------------------------------------------------------------------

    static final long IDLE_MS = 3 * 60_000L;
    private static volatile long lastInput = SystemClock.uptimeMillis();
    private float idleK;   // 0 Home as usual .. 1 the command centre fully up
    boolean idleForTest;
    private View homeBox, glassBand;

    /** Any key on Home: back from the command centre. */
    static void poke() { lastInput = SystemClock.uptimeMillis(); }

    /** The brief's panels in the right-hand column (0..1 while they're up), in place of Up next and the voice. */
    private float briefK;

    /**
     * The brief, said when the TV wakes: its items stacked in the right-hand column, so the app row stays as it is
     * (you're likely about to pick something).
     */
    private void brief(Canvas c, long el) {
        Object[] brief = DenVoice.brief();
        if (briefK <= 0 || brief == null && !briefForTest) return;
        String[][] items = brief == null ? new String[0][] : (String[][]) brief[1];
        float x = 1110, w = 700, y0 = 250 + (1 - briefK) * 30;
        t.setTypeface(mono);
        t.setLetterSpacing(0.3f);
        t.setTextSize(20);
        t.setColor(a(accent, briefK));
        c.drawText(brief == null ? "" : (String) brief[0], x + 4, y0 - 14, t);
        t.setLetterSpacing(0);
        int n = Math.min(4, items.length);
        float gap = 10, h = n <= 2 ? 120 : n == 3 ? 104 : 80;
        int lit = n == 0 ? 0 : (int) ((el / 2500) % n);
        for (int i = 0; i < n; i++) {
            float y = y0 + i * (h + gap);
            glass(c, x, y, w, h);
            if (i == lit) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(a(accent, 0.8f * briefK)); r.set(x, y, x + w, y + h); c.drawRoundRect(r, 18, 18, p); }
            label(c, items[i][0], x + 26, y + 32, a(accent, briefK));
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})").matcher(items[i][1]);
            boolean gauge = items[i][0].toUpperCase(Locale.ROOT).contains("AIR") && m.find();
            t.setTypeface(light);
            t.setTextSize(h >= 100 ? 28 : 25);
            t.setColor(a(Color.WHITE, briefK));
            float tw = w - 52 - (gauge ? 90 : 0);
            String[] two = wrap(items[i][1], tw, h >= 100 ? 2 : 1);
            for (int k = 0; k < two.length; k++) c.drawText(two[k], x + 26, y + (h >= 100 ? 70 : 64) + k * 34, t);
            if (gauge) dial(c, Integer.parseInt(m.group(1)), x + w - 60, y + h / 2 + 6, 32, briefK);
        }
    }

    /** Text in up to n lines of a width; the last cut with an ellipsis. */
    private String[] wrap(String text, float width, int n) {
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String tryLine = line.length() == 0 ? word : line + " " + word;
            if (t.measureText(tryLine) > width && line.length() > 0) {
                if (out.size() == n - 1) { line.append(" ").append(word); break; }
                out.add(line.toString());
                line = new StringBuilder(word);
            } else line = new StringBuilder(tryLine);
        }
        if (line.length() > 0 && out.size() < n) out.add(fit(line.toString(), width, t));
        return out.toArray(new String[0]);
    }

    /** Air quality as a dial: 0 good to 300 very poor. */
    private void dial(Canvas c, int aqi, float gx, float gy, float gr, float k) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(gr > 40 ? 10 : 7);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(a(0xffffffff, 0.15f * k));
        r.set(gx - gr, gy - gr, gx + gr, gy + gr);
        c.drawArc(r, 150, 240, false, p);
        int col = aqi <= 50 ? 0xff5ee08a : aqi <= 100 ? 0xffffd36e : aqi <= 150 ? 0xffffa040 : 0xffff5a5a;
        p.setColor(a(col, k));
        c.drawArc(r, 150, 240 * Math.min(1, aqi / 300f) * Math.min(1, k * 1.5f), false, p);
        t.setTypeface(light);
        t.setTextAlign(Paint.Align.CENTER);
        t.setTextSize(gr > 40 ? 30 : 22);
        t.setColor(a(col, k));
        c.drawText(String.valueOf(aqi), gx, gy + (gr > 40 ? 10 : 8), t);
        t.setTextAlign(Paint.Align.LEFT);
    }

    boolean briefForTest;

    /** How far the brief's or the idle panels are up (0..1): the line along the bottom hides meanwhile, no repeats. */
    static volatile float cover;

    private void idle(Canvas c, long el) {
        boolean want = moving && hasWindowFocus() && SystemClock.uptimeMillis() - lastInput > IDLE_MS;
        idleK = idleForTest ? 1 : want ? Math.min(1, idleK + 0.02f) : 0;   // up slowly, back at once
        // Idle: the row and everything under it fade right out, so the panels have the space to themselves.
        float homeAlpha = 1 - idleK;
        if (homeBox != null && Math.abs(homeBox.getAlpha() - homeAlpha) > 0.01f) homeBox.setAlpha(homeAlpha);
        if (glassBand != null && Math.abs(glassBand.getAlpha() - homeAlpha) > 0.01f) glassBand.setAlpha(homeAlpha);
        DenHoloFocus brackets = DenHoloFocus.current.get();   // the brackets go with the row
        if (brackets != null && Math.abs(brackets.getAlpha() - homeAlpha) > 0.01f) brackets.setAlpha(homeAlpha);
        cover = Math.max(idleK, briefK);   // Home's line along the bottom steps aside for the panels (DenFactsView)
        if (idleK <= 0) return;
        java.util.List<String[]> cards = new java.util.ArrayList<>();
        for (String[] l : DenWidgets.now(getContext())) if (cards.size() < 3) cards.add(l);
        if (cards.isEmpty()) cards.add(new String[]{"YOUR WIDGETS", "Add markets, weather and more on the phone: Tweak → Your widgets"});
        t.setTypeface(mono);
        t.setLetterSpacing(0.3f);
        t.setTextSize(20);
        t.setColor(a(accent, idleK));
        c.drawText("COMMAND CENTRE", 110, 790, t);
        t.setLetterSpacing(0);
        float w = (1700 - (cards.size() - 1) * 30f) / cards.size();
        int lit = (int) ((el / 2500) % cards.size());   // a scan light moves across the panels
        for (int i = 0; i < cards.size(); i++) {
            float x = 110 + i * (w + 30), y = 815 + (1 - idleK) * 60;
            glass(c, x, y, w, 190);
            if (i == lit) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2);
                p.setColor(a(accent, 0.8f * idleK));
                r.set(x, y, x + w, y + 190);
                c.drawRoundRect(r, 18, 18, p);
            }
            label(c, cards.get(i)[0], x + 26, y + 44, a(accent, idleK));
            String text = cards.get(i)[1];
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})").matcher(text);
            boolean gauge = cards.get(i)[0].toUpperCase(Locale.ROOT).contains("AIR") && m.find();
            float tw = w - 52 - (gauge ? 130 : 0);
            t.setTypeface(light);
            t.setTextSize(28);
            t.setColor(a(Color.WHITE, idleK));
            String[] words = text.split(" ");   // up to three lines
            StringBuilder line = new StringBuilder();
            float ly = y + 92;
            int lines3 = 0;
            for (String word : words) {
                String tryLine = line.length() == 0 ? word : line + " " + word;
                if (t.measureText(tryLine) > tw && line.length() > 0) {
                    c.drawText(lines3 == 2 ? fit(line + "…", tw, t) : line.toString(), x + 26, ly, t);
                    ly += 36; line = new StringBuilder(word);
                    if (++lines3 == 3) break;
                } else line = new StringBuilder(tryLine);
            }
            if (lines3 < 3 && line.length() > 0) c.drawText(fit(line.toString(), tw, t), x + 26, ly, t);
            if (gauge) dial(c, Integer.parseInt(m.group(1)), x + w - 90, y + 110, 52, idleK);
        }
    }

    private long frameGap(long el) {
        long gap = lastFrame < 0 ? 0 : Math.min(200, el - lastFrame);
        lastFrame = el;
        return gap;
    }

    /**
     * Light comets running along the floor grid from the horizon towards you, faster as they come near, each with a
     * fading tail; the horizon itself breathes.
     */
    private void comets(Canvas c, long el) {
        float vx = 960, hz = 640, H = 1080;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        float breathe = moving ? 0.45f + 0.15f * (float) Math.sin(el / 1400.0) : 0.5f;
        p.setStrokeWidth(2);
        p.setColor(a(accent, breathe));
        c.drawLine(0, hz, 1920, hz, p);
        if (!moving || calm) return;
        for (float[] cm : comets) {
            float f = ((el / cm[2]) + cm[1]) % 1f;
            float head = f * f, tail = Math.max(0, f - 0.12f);
            tail = tail * tail;
            float bx = vx + cm[0] * 300;
            float x1 = vx + (bx - vx) * tail, y1 = hz + (H - hz) * tail, x2 = vx + (bx - vx) * head, y2 = hz + (H - hz) * head;
            // The tail in three steps of light, brightest at the head (no gradient to make every frame).
            p.setStrokeWidth(1.5f + head * 4);
            for (int k = 0; k < 3; k++) {
                float s0 = k / 3f, s1 = (k + 1) / 3f;
                p.setColor(a(accent, 0.9f * (1 - f * 0.4f) * (0.25f + 0.375f * k)));
                c.drawLine(x1 + (x2 - x1) * s0, y1 + (y2 - y1) * s0, x1 + (x2 - x1) * s1, y1 + (y2 - y1) * s1, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(a(0xffffffff, 0.8f * (1 - f * 0.5f)));
            c.drawCircle(x2, y2, 1.5f + head * 3.5f, p);
            p.setStyle(Paint.Style.STROKE);
        }
    }

    /** The greeting over the reactor; the time and date under it. */
    private void texts(Canvas c) {
        Context ctx = getContext();
        DenPeople.Person who = DenPeople.current(ctx);
        String name = who != null && !who.guest && !who.name.isEmpty() && !"Me".equals(who.name) ? who.name : DenSettings.prefs(ctx).getString(DenSettings.NAME, "");
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greet = (h < 5 ? "GOOD EVENING" : h < 12 ? "GOOD MORNING" : h < 17 ? "GOOD AFTERNOON" : "GOOD EVENING") + (name.isEmpty() ? "" : ", " + name.toUpperCase(Locale.ROOT));
        t.setTypeface(mono);
        t.setTextAlign(Paint.Align.CENTER);
        t.setLetterSpacing(0.25f);
        t.setTextSize(22);
        t.setColor(a(accent, 0.9f));
        t.setShadowLayer(8, 0, 0, 0xcc000000);
        c.drawText(greet, RX, 40, t);
        // The time, big and thin, with the date beside it.
        String time = DateFormat.getTimeFormat(ctx).format(new java.util.Date()).replace(" AM", "").replace(" PM", "").replace(" am", "").replace(" pm", "");
        String date = DateFormat.format("EEEE  ·  d MMMM", System.currentTimeMillis()).toString().toUpperCase(Locale.ROOT);
        t.setTypeface(light);
        t.setLetterSpacing(0.02f);
        t.setTextSize(64);
        float tw = t.measureText(time);
        t.setLetterSpacing(0.16f);
        t.setTextSize(22);
        float dw = t.measureText(date);
        float x0 = RX - (tw + 28 + dw) / 2;
        t.setTextAlign(Paint.Align.LEFT);
        t.setLetterSpacing(0.02f);
        t.setTextSize(64);
        t.setColor(0xf2ffffff);
        t.setShadowLayer(14, 0, 0, a(accent, 0.7f));
        c.drawText(time, x0, 712, t);
        t.setShadowLayer(8, 0, 0, 0xcc000000);
        t.setLetterSpacing(0.16f);
        t.setTextSize(22);
        t.setColor(0xd9ffffff);
        c.drawText(date, x0 + tw + 28, 700, t);
        t.setLetterSpacing(0);
        t.clearShadowLayer();
    }

    /** The glass panels: what's next (taking turns every 8 seconds when there's more than one), and the voice. */
    private void panels(Canvas c) {
        Context ctx = getContext();
        float x = 1110, w = 700;
        long el = frozenAt >= 0 ? frozenAt : SystemClock.uptimeMillis() - start;
        String[] now = turns.isEmpty() ? null : turns.get((int) ((el / 8000) % turns.size()));
        boolean live = now != null && "1".equals(now[2]);
        glass(c, x, 250, w, 150);
        label(c, live ? "● LIVE" : "UP NEXT", x + 28, 290, live ? 0xffff5a5a : accent);
        if (turns.size() > 1) {   // which of them, as dots
            p.setStyle(Paint.Style.FILL);
            int at = (int) ((el / 8000) % turns.size());
            for (int i = 0; i < turns.size(); i++) {
                p.setColor(i == at ? accent : 0x55ffffff);
                c.drawCircle(x + w - 40 - (turns.size() - 1 - i) * 18, 283, 5, p);
            }
        }
        t.setTypeface(bold);
        t.setTextSize(38);
        t.setColor(Color.WHITE);
        c.drawText(fit(now == null ? "Nothing on today" : now[0], w - 56, t), x + 28, 340, t);
        t.setTypeface(light);
        t.setTextSize(24);
        t.setColor(0xccffffff);
        c.drawText(fit(now == null ? "Add your teams and shows on the phone" : now[1], w - 56, t), x + 28, 378, t);

        boolean on = DenVoice.on(ctx);
        String vname = DenVoice.prefs(ctx).getString(DenVoice.NAME, "");
        glass(c, x, 420, w, 128);
        label(c, (vname.isEmpty() ? "VOICE" : vname.toUpperCase(Locale.ROOT)) + (on ? " · ONLINE" : " · OFF"), x + 28, 460, on ? accent : 0x99ffffff);
        if (on) {   // a little level meter that moves with the voice
            float level = DenVoice.level();
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 12; i++) {
                float bh = 6 + (level > 0 ? (float) Math.abs(Math.sin(i * 1.3 + SystemClock.uptimeMillis() / 90.0)) * 26 * level : 0);
                p.setColor(a(accent, 0.8f));
                c.drawRect(x + w - 200 + i * 14, 470 - bh, x + w - 192 + i * 14, 470, p);
            }
        }
        String[] cap = DenVoice.caption();
        if (cap != null) {   // what was just heard, then what was done
            t.setTypeface(light);
            t.setTextSize(22);
            t.setColor(a(accent, 0.95f));
            c.drawText(fit("HEARD  ›  " + (cap[0].isEmpty() ? "…" : "“" + cap[0] + "”"), w - 56, t), x + 28, 496, t);
            t.setTextSize(26);
            t.setColor(cap[1].startsWith("✗") ? 0xffffb547 : 0xeeffffff);
            c.drawText(fit(cap[1].isEmpty() ? "Working on it…" : cap[1], w - 56, t), x + 28, 530, t);
        } else {
            String said = DenVoice.lastLine();
            t.setTypeface(light);
            t.setTextSize(26);
            t.setColor(0xeeffffff);
            c.drawText(fit(said.isEmpty() ? (on ? "Ask from your phone: Remote → Ask your TV" : "Switch the voice on: phone → Remote → Voice assistant") : "“" + said + "”", w - 56, t), x + 28, 510, t);
        }
    }

    private void glass(Canvas c, float x, float y, float w, float h) {
        r.set(x, y, x + w, y + h);
        p.setStyle(Paint.Style.FILL);
        p.setShader(glassShader(x, y, w, h));
        c.drawRoundRect(r, 18, 18, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f);
        p.setColor(a(accent, 0.35f));
        c.drawRoundRect(r, 18, 18, p);
        // Corner brackets.
        p.setStrokeWidth(3);
        p.setColor(a(accent, 0.9f));
        float b = 22;
        c.drawLine(x, y + b, x, y, p); c.drawLine(x, y, x + b, y, p);
        c.drawLine(x + w - b, y + h, x + w, y + h, p); c.drawLine(x + w, y + h, x + w, y + h - b, p);
    }

    private final java.util.Map<String, LinearGradient> glassShaders = new java.util.HashMap<>();

    /** A panel's glass gradient, kept per size and place (the panels don't move, so it's made once). */
    private LinearGradient glassShader(float x, float y, float w, float h) {
        String k = Math.round(x) + "," + Math.round(y) + "," + Math.round(w) + "," + Math.round(h);
        LinearGradient g = glassShaders.get(k);
        if (g == null) {
            if (glassShaders.size() > 24) glassShaders.clear();
            g = new LinearGradient(x, y, x + w, y + h, 0x8c08121e, 0x5c08121e, Shader.TileMode.CLAMP);
            glassShaders.put(k, g);
        }
        return g;
    }

    private void label(Canvas c, String text, float x, float y, int colour) {
        t.setTypeface(mono);
        t.setTextSize(20);
        t.setLetterSpacing(0.22f);
        t.setColor(colour);
        c.drawText(text, x, y, t);
        t.setLetterSpacing(0);
    }

    private static String fit(String s, float max, Paint t) {
        if (t.measureText(s) <= max) return s;
        String out = s;
        while (out.length() > 1 && t.measureText(out + "…") > max) out = out.substring(0, out.length() - 1);
        return out + "…";
    }

    /**
     * The matches and episodes still to come or on now, live ones first: {title, line, live "1"/"0"}. The title is the
     * fixture ("India v Sri Lanka · ODI") where the Fan Hub gives one, and the line the score or when it starts.
     */
    static java.util.List<String[]> next(Context ctx, long now) {
        java.util.List<String[]> live = new java.util.ArrayList<>(), later = new java.util.ArrayList<>();
        try (Cursor c = ctx.getContentResolver().query(TURNS, null, null, null, null)) {
            if (c == null) return live;
            int top = c.getColumnIndex("top_line"), word = c.getColumnIndex("word"), start = c.getColumnIndex("start_ms"),
                    end = c.getColumnIndex("end_ms"), liveCol = c.getColumnIndex("live"), cal = c.getColumnIndex("calendar");
            while (c.moveToNext()) {
                String line = c.getString(top), fixture = cal < 0 ? "" : c.getString(cal);
                long st = c.getLong(start), en = c.getLong(end);
                if (line == null || line.isEmpty() || en <= now) continue;
                String w = word < 0 ? "" : c.getString(word);
                boolean isLive = GameDay.live(w, st, en, liveCol < 0 ? -1 : c.getInt(liveCol), now);
                String when = isLive ? line : now < st ? GameDay.in(st - now).replace("in ", "In ") + "  ·  " + DateFormat.getTimeFormat(ctx).format(new java.util.Date(st))
                        : "Started " + DateFormat.getTimeFormat(ctx).format(new java.util.Date(st));
                boolean hasFixture = fixture != null && !fixture.trim().isEmpty();
                String title = hasFixture ? fixture.trim() : line;
                if (!hasFixture && !isLive && now >= st) when = w == null || w.isEmpty() ? when : w;
                (isLive ? live : later).add(new String[]{title, hasFixture || !isLive ? when : "Live now", isLive ? "1" : "0"});
                if (live.size() + later.size() >= 5) break;
            }
        } catch (RuntimeException ignored) { }
        live.addAll(later);
        return live;
    }
}
