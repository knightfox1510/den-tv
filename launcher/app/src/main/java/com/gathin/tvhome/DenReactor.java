package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Locale;

/**
 * The voice assistant's reactor (Holo Home and its start-up), drawn in code: rings of ticks, dashes and small
 * segments round a bright ring, a meter that fills with the voice, and the assistant's name in the middle
 * ("J.A.R.V.I.S"). glow (0..1) brightens it while a command comes in or the voice speaks; build (0..1) draws it ring
 * by ring, for the start-up. Original artwork in den-tv's own style.
 */
final class DenReactor {
    private DenReactor() {}

    private static final RectF box = new RectF();

    static int a(int colour, float alpha) { return (Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24) | (colour & 0xffffff); }

    /** "Jarvis" as "J.A.R.V.I.S"; a longer name stays as it is, in capitals. */
    static String dotted(String name) {
        String n = name == null ? "" : name.trim().toUpperCase(Locale.ROOT);
        if (n.isEmpty()) return "D.E.N";
        if (n.length() > 8 || n.contains(" ")) return n;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.length(); i++) { if (i > 0) b.append('.'); b.append(n.charAt(i)); }
        return b.toString();
    }

    // The halo's gradient, made again only when its place, size or brightness (in steps) changes: not every frame.
    private static RadialGradient haloShader;
    private static DashPathEffect dash;
    private static float dashR;
    private static float hx, hy, hr;
    private static int hc;

    private static RadialGradient halo(float cx, float cy, float r, int colour) {
        int stepped = (colour & 0x00ffffff) | (((colour >>> 24) & 0xf8) << 24);
        if (haloShader == null || cx != hx || cy != hy || r != hr || stepped != hc) {
            haloShader = new RadialGradient(cx, cy, r, stepped, 0, Shader.TileMode.CLAMP);
            hx = cx; hy = cy; hr = r; hc = stepped;
        }
        return haloShader;
    }

    private static float part(float build, int ring) { return Math.max(0, Math.min(1, (build - ring * 0.09f) * 3.2f)); }

    static void draw(Canvas c, Paint p, Paint t, float cx, float cy, float R, int accent, float turn, float glow, float build,
                     String name, String status, Typeface light, Typeface mono) {
        p.setPathEffect(null);
        p.setShader(null);
        // A halo, brighter with the voice.
        p.setStyle(Paint.Style.FILL);
        p.setShader(halo(cx, cy, R * 1.45f, a(accent, (0.2f + glow * 0.35f) * part(build, 0))));
        c.drawCircle(cx, cy, R * 1.45f, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        float lit = 0.6f + glow * 0.4f;

        // 1. The outer hairline, with two bright arcs turning slowly.
        float k = part(build, 1);
        if (k > 0) {
            p.setStrokeWidth(R * 0.006f + 1);
            p.setColor(a(accent, 0.35f * k));
            c.drawCircle(cx, cy, R, p);
            p.setStrokeWidth(R * 0.028f);
            p.setColor(a(accent, lit * k));
            box.set(cx - R, cy - R, cx + R, cy + R);
            c.drawArc(box, -70 + turn * 0.4f, 46 * k, false, p);
            c.drawArc(box, 115 + turn * 0.4f, 30 * k, false, p);
            p.setColor(a(0xffffffff, 0.75f * k));
            p.setStrokeWidth(R * 0.012f);
            c.drawArc(box, 168 + turn * 0.4f, 14 * k, false, p);
        }
        // 2. A ring of ticks.
        k = part(build, 2);
        if (k > 0) {
            float r0 = R * 0.9f;
            for (int i = 0; i < 120 * k; i++) {
                double an = Math.toRadians(i * 3 - 90);
                boolean major = i % 10 == 0;
                p.setStrokeWidth(major ? R * 0.01f : R * 0.005f);
                p.setColor(a(accent, (major ? 0.7f : 0.35f) * k));
                float in = major ? r0 - R * 0.06f : r0 - R * 0.03f;
                c.drawLine(cx + (float) Math.cos(an) * in, cy + (float) Math.sin(an) * in, cx + (float) Math.cos(an) * r0, cy + (float) Math.sin(an) * r0, p);
            }
        }
        // 3. A dashed ring turning the other way.
        k = part(build, 3);
        if (k > 0) {
            float r3 = R * 0.8f;
            p.setStrokeWidth(R * 0.012f);
            p.setColor(a(accent, 0.55f * k * lit));
            if (dash == null || dashR != R) { dash = new DashPathEffect(new float[]{R * 0.05f, R * 0.035f}, 0); dashR = R; }
            p.setPathEffect(dash);
            box.set(cx - r3, cy - r3, cx + r3, cy + r3);
            c.drawArc(box, -turn * 0.8f, 360 * k, false, p);
            p.setPathEffect(null);
        }
        // 4. Two arcs of small segments.
        k = part(build, 4);
        if (k > 0) {
            float r4 = R * 0.71f, w = R * 0.034f, h = R * 0.018f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(R * 0.006f + 0.5f);
            for (float an = 200; an < 340; an += 5.5f) segment(c, p, cx, cy, r4, an + turn * 0.15f, w, h, a(accent, 0.7f * k));
            for (float an = 20; an < 160; an += 5.5f) segment(c, p, cx, cy, r4, an + turn * 0.15f, w, h, a(accent, 0.45f * k));
        }
        // 5. A meter on the left that fills with the voice.
        k = part(build, 5);
        if (k > 0) {
            float r5 = R * 0.62f;
            int bars = 11, on = Math.round(3 + glow * (bars - 3));
            for (int i = 0; i < bars; i++) {
                double an = Math.toRadians(150 + i * 6);
                float len = R * (0.05f + (i < on ? 0.03f : 0));
                p.setStrokeWidth(R * 0.022f);
                p.setStrokeCap(Paint.Cap.BUTT);
                p.setColor(a(i < on ? 0xffffffff : accent, (i < on ? 0.85f : 0.25f) * k));
                c.drawLine(cx + (float) Math.cos(an) * r5, cy + (float) Math.sin(an) * r5, cx + (float) Math.cos(an) * (r5 + len), cy + (float) Math.sin(an) * (r5 + len), p);
            }
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        // 6. The bright ring, glowing.
        k = part(build, 6);
        if (k > 0) {
            float r6 = R * 0.52f;
            p.setStrokeWidth(R * (0.03f + glow * 0.015f));
            p.setColor(a(accent, (0.75f + glow * 0.25f) * k));
            p.setShadowLayer(R * (0.06f + glow * 0.12f), 0, 0, a(accent, 0.9f * k));
            box.set(cx - r6, cy - r6, cx + r6, cy + r6);
            c.drawArc(box, -90, 360 * k, false, p);
            p.clearShadowLayer();
            p.setStrokeWidth(R * 0.006f + 0.5f);
            p.setColor(a(0xffffffff, 0.35f * k));
            c.drawCircle(cx, cy, R * 0.46f, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(a(0xff02070d, 0.8f * k));
            c.drawCircle(cx, cy, R * 0.455f, p);
        }
        // The name, and what it's doing.
        k = part(build, 7);
        if (k > 0) {
            t.setTypeface(light);
            t.setTextAlign(Paint.Align.CENTER);
            t.setLetterSpacing(0.12f);
            t.setTextSize(R * (name.length() > 9 ? 0.1f : 0.13f));
            t.setColor(a(0xffffffff, k));
            t.setShadowLayer(R * (0.04f + glow * 0.08f), 0, 0, a(accent, 0.95f));
            c.drawText(name, cx, cy + R * 0.04f, t);
            t.clearShadowLayer();
            t.setTypeface(mono);
            t.setLetterSpacing(0.3f);
            t.setTextSize(R * 0.05f);
            t.setColor(a(accent, 0.9f * k));
            c.drawText(status, cx, cy + R * 0.16f, t);
            t.setLetterSpacing(0);
            t.setTextAlign(Paint.Align.LEFT);
        }
    }

    private static void segment(Canvas c, Paint p, float cx, float cy, float r, float deg, float w, float h, int colour) {
        c.save();
        c.rotate(deg, cx, cy);
        box.set(cx + r - h / 2, cy - w / 2, cx + r + h / 2, cy + w / 2);
        p.setColor(colour);
        c.drawRoundRect(box, h / 2, h / 2, p);
        c.restore();
    }
}
