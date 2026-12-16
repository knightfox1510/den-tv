package com.gathin.tvhome;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Holo Home's start-up, over Home. Two kinds, as the TV has two:
 * <ul>
 * <li><b>Start-up</b> (the TV was switched on from off, so Home started fresh a minute or so after boot, about 5 s):
 * the reactor builds ring by ring in the middle of a dark screen while a systems check types out (display, network,
 * Fan Hub, voice, who's watching), "ALL SYSTEMS ONLINE", then it glides to its place on Home as the screen fades in.</li>
 * <li><b>Wake</b> (back from sleep, about 1.7 s): a flash of the reactor and a ring of light sweeping out from it,
 * "WELCOME BACK".</li>
 * </ul>
 * Gone when done; it takes no focus or keys, and Home is never hidden behind it for longer than it lasts.
 */
final class DenBootView extends View {
    static final long COLD_MS = 5200, WARM_MS = 1700;
    private static boolean coldUsed;

    private final boolean cold;
    private final int accent;
    private final String name;
    private final List<String[]> checks = new ArrayList<>();   // {label, result}
    private final long start = SystemClock.uptimeMillis();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface mono, light;
    long frozenAt = -1;   // tests draw one moment

    /**
     * Whether this is the first wake since the TV booted (Home starting within six minutes of power-on); true once.
     * A wake from sleep, or Home restarting later, is not.
     */
    static boolean coldStart() {
        boolean cold = !coldUsed && SystemClock.elapsedRealtime() < 6 * 60_000L;
        coldUsed = true;
        return cold;
    }

    /** Plays over Home; the reactor ends up where the Holo Home draws it. */
    static void play(ViewGroup content, boolean cold, int accent, String name) {
        DenBootView v = new DenBootView(content.getContext(), cold, accent, name);
        content.addView(v, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    DenBootView(Context ctx, boolean cold, int accent, String name) {
        super(ctx);
        this.cold = cold;
        this.accent = accent;
        this.name = DenReactor.dotted(name);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        mono = Typeface.MONOSPACE;
        Typeface outfit;
        try { outfit = ctx.getResources().getFont(R.font.outfit); } catch (Exception e) { outfit = Typeface.SANS_SERIF; }
        light = android.os.Build.VERSION.SDK_INT >= 28 ? Typeface.create(outfit, 300, false) : outfit;
        if (cold) {
            checks.add(new String[]{"POWER", "OK"});
            checks.add(new String[]{"DISPLAY", "OK"});
            checks.add(new String[]{"NETWORK", online(ctx) ? "ONLINE" : "OFFLINE"});
            checks.add(new String[]{"FAN HUB", installed(ctx, "tv.den.fanhub") ? "LINKED" : "NOT FOUND"});
            checks.add(new String[]{"VOICE", DenVoice.on(ctx) ? "READY" : "STANDBY"});
            DenPeople.Person who = DenPeople.current(ctx);
            checks.add(new String[]{"PROFILE", who == null || who.guest ? "GUEST" : who.name.toUpperCase(Locale.ROOT)});
        }
    }

    private static boolean online(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkCapabilities nc = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (RuntimeException e) { return false; }
    }

    private static boolean installed(Context ctx, String pkg) {
        try { ctx.getPackageManager().getPackageInfo(pkg, 0); return true; } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }
    private static float ease(float v) { v = clamp(v); return v * v * (3 - 2 * v); }

    @Override protected void onDraw(Canvas c) {
        long el = frozenAt >= 0 ? frozenAt : SystemClock.uptimeMillis() - start;
        long length = cold ? COLD_MS : WARM_MS;
        if (el >= length) {
            ViewGroup parent = (ViewGroup) getParent();
            if (parent != null) parent.post(() -> parent.removeView(this));
            return;
        }
        float s = getWidth() / 1920f;
        c.save();
        c.scale(s, s);
        if (cold) cold(c, el); else warm(c, el);
        c.restore();
        postInvalidateOnAnimation();
    }

    private void cold(Canvas c, long el) {
        float fadeOut = ease((el - 4300) / 900f);   // the dark lifts at the end
        p.setStyle(Paint.Style.FILL);
        p.setColor(DenReactor.a(0xff010409, 1 - fadeOut));
        c.drawRect(0, 0, 1920, 1080, p);
        // The reactor builds in the middle, then glides to its place on Home (430, 340, size 280).
        float build = clamp((el - 300) / 2300f);
        float move = ease((el - 3900) / 1300f);
        float cx = 960 + (430 - 960) * move, cy = 470 + (340 - 470) * move, r = 300 + (280 - 300) * move;
        float glow = el > 3200 && el < 4300 ? 1 : el > 2600 ? 0.5f : 0.2f;
        String status = el < 3200 ? "INITIALISING" : "ONLINE";
        if (el < 300) {   // a spark first
            p.setColor(DenReactor.a(accent, el / 300f));
            c.drawCircle(960, 470, 4 + el / 30f, p);
        } else {
            DenReactor.draw(c, p, t, cx, cy, r, accent, el / 1000f * 40, glow, build, name, status, light, mono);
        }
        // The systems check, a line every 330 ms, bottom left.
        t.setTypeface(mono);
        t.setTextSize(24);
        t.setLetterSpacing(0.12f);
        t.setTextAlign(Paint.Align.LEFT);
        float textAlpha = 1 - ease((el - 3700) / 500f);
        for (int i = 0; i < checks.size(); i++) {
            long at = 700 + i * 330L;
            if (el < at) break;
            float k = clamp((el - at) / 200f) * textAlpha;
            String[] row = checks.get(i);
            String dots = " ................ ".substring(0, Math.max(3, 15 - row[0].length()));
            boolean bad = row[1].equals("OFFLINE") || row[1].equals("NOT FOUND");
            t.setColor(DenReactor.a(accent, 0.85f * k));
            c.drawText(row[0] + dots, 120, 780 + i * 40, t);
            t.setColor(DenReactor.a(bad ? 0xffffb547 : Color.WHITE, k));
            c.drawText(row[1], 120 + t.measureText(row[0] + dots), 780 + i * 40, t);
        }
        if (el > 3200) {
            float k = clamp((el - 3200) / 300f) * textAlpha;
            t.setTextAlign(Paint.Align.CENTER);
            t.setTextSize(30);
            t.setLetterSpacing(0.35f);
            t.setColor(DenReactor.a(Color.WHITE, k));
            t.setShadowLayer(16, 0, 0, DenReactor.a(accent, k));
            c.drawText("ALL SYSTEMS ONLINE", 960, 860, t);
            t.clearShadowLayer();
            t.setTextAlign(Paint.Align.LEFT);
        }
        t.setLetterSpacing(0);
    }

    private void warm(Canvas c, long el) {
        float dark = 1 - ease((el - 250) / 900f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(DenReactor.a(0xff010409, dark));
        c.drawRect(0, 0, 1920, 1080, p);
        // The reactor flashes up where it lives, and a ring of light sweeps out across the screen.
        float glow = 1 - clamp((el - 600) / 1100f);
        DenReactor.draw(c, p, t, 430, 340, 280, accent, el / 1000f * 120, glow, clamp(el / 350f), name, "ONLINE", light, mono);
        float f = clamp(el / 1300f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(10 * (1 - f) + 2);
        p.setColor(DenReactor.a(accent, 0.8f * (1 - f)));
        c.drawCircle(430, 340, 160 + f * 1500, p);
        float k = clamp((el - 200) / 250f) * (1 - clamp((el - 1200) / 400f));
        t.setTypeface(mono);
        t.setTextAlign(Paint.Align.CENTER);
        t.setTextSize(28);
        t.setLetterSpacing(0.4f);
        t.setColor(DenReactor.a(Color.WHITE, k));
        t.setShadowLayer(14, 0, 0, DenReactor.a(accent, k));
        c.drawText("WELCOME BACK", 430, 690, t);
        t.clearShadowLayer();
        t.setLetterSpacing(0);
        t.setTextAlign(Paint.Align.LEFT);
    }
}
