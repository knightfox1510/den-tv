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
    private static final float RX = 430, RY = 372;   // the reactor's centre on the 1920x1080 grid

    private final int accent;
    private final boolean moving;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float[][] specks = new float[42][3];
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
        root.addView(v, index, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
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
        float scale = 1.28f;
        DenClockView reactor = new DenClockView(ctx, clock.startsWith("reactor") ? clock : "reactor", String.format("#%06X", accent & 0xffffff), scale);
        reactor.setTag("holo-clock");
        addView(reactor, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override protected void onLayout(boolean changed, int l, int top, int right, int bottom) {
        float s = getWidth() / 1920f;
        View c = getChildAt(0);
        if (c != null) {
            int w = c.getMeasuredWidth(), h = c.getMeasuredHeight();
            int x = Math.round(RX * s - w / 2f), y = Math.round(RY * s - h / 2f);
            c.layout(x, y, x + w, y + h);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        read.run();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(read);
        super.onDetachedFromWindow();
    }

    private static int a(int colour, float alpha) { return (Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24) | (colour & 0xffffff); }

    @Override protected void onDraw(Canvas c) {
        float s = getWidth() / 1920f;
        long el = frozenAt >= 0 ? frozenAt : SystemClock.uptimeMillis() - start;
        float level = DenVoice.level();
        c.save();
        c.scale(s, s);
        p.setStyle(Paint.Style.FILL);
        // Glow behind the reactor, brighter while the voice speaks.
        p.setShader(new RadialGradient(RX, RY, 420, a(accent, 0.22f + level * 0.25f), 0, Shader.TileMode.CLAMP));
        c.drawRect(RX - 420, RY - 420, RX + 420, RY + 420, p);
        p.setShader(null);
        floor(c, el);
        // A ring of ticks round the reactor, turning slowly the other way.
        p.setStyle(Paint.Style.STROKE);
        float turn = moving ? -(el % 90_000) / 90_000f * 360f : 0;
        c.save();
        c.rotate(turn, RX, RY);
        for (int i = 0; i < 90; i++) {
            double an = Math.toRadians(i * 4);
            boolean major = i % 5 == 0;
            p.setStrokeWidth(major ? 3 : 1.5f);
            p.setColor(a(accent, major ? 0.55f : 0.25f));
            float r0 = major ? 300 : 308;
            c.drawLine(RX + (float) Math.cos(an) * r0, RY + (float) Math.sin(an) * r0, RX + (float) Math.cos(an) * 318, RY + (float) Math.sin(an) * 318, p);
        }
        c.restore();
        // Specks rising.
        p.setStyle(Paint.Style.FILL);
        for (float[] sp : specks) {
            float y = ((sp[1] - (moving ? el * 0.018f * sp[2] : 0)) % 1080 + 1080) % 1080;
            p.setColor(a(Color.WHITE, 0.08f + 0.25f * sp[2]));
            c.drawCircle(sp[0], y, 1.2f + sp[2] * 1.6f, p);
        }
        texts(c);
        panels(c);
        // The scan line.
        if (moving) {
            float y = (el % 7000) / 7000f * 1180 - 50;
            p.setShader(new LinearGradient(0, y - 40, 0, y + 40, new int[]{0, a(accent, 0.07f), 0}, null, Shader.TileMode.CLAMP));
            c.drawRect(0, y - 40, 1920, y + 40, p);
            p.setShader(null);
        }
        c.restore();
        if (moving) postInvalidateDelayed(level > 0 ? 33 : 40);
        else postInvalidateDelayed(30_000);
    }

    /** Pulses of light running down the floor grid from the horizon, nearer ones faster, like the floor moving under you. */
    private void floor(Canvas c, long el) {
        float hz = 640, H = 1080;
        p.setStyle(Paint.Style.STROKE);
        for (int k = 0; k < 4; k++) {
            float f = moving ? ((el / 2400f) + k / 4f) % 1f : k / 4f;
            float y = hz + (H - hz) * f * f;
            p.setStrokeWidth(1 + f * 3);
            p.setColor(a(accent, 0.35f * (1 - f) + 0.08f));
            c.drawLine(0, y, 1920, y, p);
        }
        p.setStrokeWidth(2);
        p.setColor(a(accent, 0.55f));
        c.drawLine(0, hz, 1920, hz, p);
    }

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
        c.drawText(greet, RX, 58, t);
        t.setTypeface(light);
        t.setLetterSpacing(0.18f);
        t.setTextSize(26);
        t.setColor(0xe6ffffff);
        c.drawText(DateFormat.format("EEEE  ·  d MMMM", System.currentTimeMillis()).toString().toUpperCase(Locale.ROOT), RX, 708, t);
        t.setLetterSpacing(0);
        t.clearShadowLayer();
        t.setTextAlign(Paint.Align.LEFT);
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
        String said = DenVoice.lastLine();
        t.setTypeface(light);
        t.setTextSize(26);
        t.setColor(0xeeffffff);
        c.drawText(fit(said.isEmpty() ? (on ? "Ask from your phone: Remote → Ask your TV" : "Switch the voice on: phone → Remote → Voice assistant") : "“" + said + "”", w - 56, t), x + 28, 510, t);
    }

    private void glass(Canvas c, float x, float y, float w, float h) {
        r.set(x, y, x + w, y + h);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(x, y, x + w, y + h, 0x8c08121e, 0x5c08121e, Shader.TileMode.CLAMP));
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
