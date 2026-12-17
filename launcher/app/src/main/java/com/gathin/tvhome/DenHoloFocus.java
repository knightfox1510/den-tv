package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * The Holo Home's picked tile, made holographic: it swings in from a slight 3D tilt, corner brackets lock onto it,
 * and a glint of light sweeps across it once. Drawn over Home (it takes no focus or keys); still when motion is off.
 */
final class DenHoloFocus extends View {
    private final int accent;
    private final boolean moving;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tile = new RectF();
    private long at = -1;

    DenHoloFocus(Context ctx, int accent, boolean moving) {
        super(ctx);
        this.accent = accent;
        this.moving = moving;
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        current = new java.lang.ref.WeakReference<>(this);
    }

    /** A tile was picked: tilt it in, and lock the brackets on. */
    private View last;

    void onFocus(View v) {
        if (v == null || v.getWidth() == 0) return;
        boolean again = v == last && SystemClock.uptimeMillis() - at < 1500;   // the row settled: just follow it
        last = v;
        measure(v);
        if (again) { invalidate(); return; }
        at = SystemClock.uptimeMillis();
        if (moving) {
            v.setCameraDistance(8000 * getResources().getDisplayMetrics().density);
            v.setRotationY(16);
            v.animate().rotationY(0).setDuration(520).setInterpolator(new OvershootInterpolator(2.2f)).start();
        }
        invalidate();
    }

    /**
     * Where the tile is drawn now, as it looks: its place on screen with its scale (it grows when picked, after the
     * brackets first lock on, so this is measured again every frame while anything moves).
     */
    private void measure(View v) {
        // Home's own highlight (the glow frame on the picked tile) is where the eye goes: the brackets close on it.
        View g = glass;
        if (g != null && g.getVisibility() == VISIBLE && g.getWidth() > 0 && g.isAttachedToWindow()) {
            onScreen(g, tile);
            float inset = 6 * getResources().getDisplayMetrics().density * g.getScaleX();   // the glow's own margin (GlassView)
            tile.inset(inset, inset);
            return;
        }
        onScreen(v, tile);
    }

    private final RectF me = new RectF();

    /** A view's rectangle as drawn, in this overlay's coordinates: every scale, lift and move on the way up counted. */
    private void onScreen(View v, RectF out) {
        out.set(0, 0, v.getWidth(), v.getHeight());
        toRoot(v, out);
        me.set(0, 0, 0, 0);
        toRoot(this, me);
        out.offset(-me.left, -me.top);
    }

    private static void toRoot(View v, RectF r) {
        for (View x = v; x != null; ) {
            if (!x.getMatrix().isIdentity()) x.getMatrix().mapRect(r);
            r.offset(x.getLeft(), x.getTop());
            if (!(x.getParent() instanceof View)) break;
            View parent = (View) x.getParent();
            r.offset(-parent.getScrollX(), -parent.getScrollY());
            x = parent;
        }
    }

    private final android.graphics.Path bend = new android.graphics.Path();
    private final RectF arc = new RectF();

    /**
     * One bracket at a corner (x, y) of the box: an arm down (or up) the side, a quarter circle of radius rad round the
     * corner, and an arm along the top (or bottom). sx, sy: which way is inwards (+1 right or down, -1 left or up).
     */
    private void corner(Canvas c, float x, float y, float arm, float rad, int sx, int sy) {
        bend.reset();
        bend.moveTo(x, y + sy * arm);
        bend.lineTo(x, y + sy * rad);
        float cx = x + sx * rad, cy = y + sy * rad;
        arc.set(cx - rad, cy - rad, cx + rad, cy + rad);
        bend.arcTo(arc, sx > 0 ? 180 : 0, sx * sy > 0 ? 90 : -90, false);
        bend.lineTo(x + sx * arm, y);
        c.drawPath(bend, p);
    }

    /** Home's highlight frame (R.id.glass), when it has one. */
    View glass;

    /** The one on Home now, so the Holo Home can fade it with the row. */
    static java.lang.ref.WeakReference<DenHoloFocus> current = new java.lang.ref.WeakReference<>(null);

    @Override protected void onDraw(Canvas c) {
        if (at < 0) return;
        View v = last;
        boolean growing = false;
        if (v != null && v.isAttachedToWindow() && v.getWidth() > 0) {
            float bw = tile.width(), bl = tile.left, bt = tile.top;
            measure(v);
            growing = Math.abs(tile.width() - bw) > 0.5f || Math.abs(tile.left - bl) > 0.5f || Math.abs(tile.top - bt) > 0.5f;   // zooming or gliding
            if (!v.isFocused() && !v.hasFocus()) return;   // the row moved on to something that isn't a tile
        }
        float el = moving ? SystemClock.uptimeMillis() - at : 10_000;
        float lock = Math.min(1, el / 280f);   // the brackets close in
        float pad = 34 - 22 * lock, arm = Math.min(tile.width(), tile.height()) * 0.22f;
        float l = tile.left - pad, t = tile.top - pad, r = tile.right + pad, b = tile.bottom + pad;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.SQUARE);
        p.setStrokeWidth(4);
        p.setColor(DenReactor.a(accent, 0.5f + 0.5f * lock));
        p.setShadowLayer(10, 0, 0, DenReactor.a(accent, 0.8f));
        // Rounded like the tiles: each bracket bends round its corner instead of meeting it square.
        float tileRad = glass instanceof GlassView ? ((GlassView) glass).radius() : 16 * getResources().getDisplayMetrics().density;
        float rad = Math.min(arm * 0.8f, tileRad + pad);   // the tile's own corner, plus the gap to the bracket
        p.setStrokeCap(Paint.Cap.ROUND);
        corner(c, l, t, arm, rad, 1, 1);
        corner(c, r, t, arm, rad, -1, 1);
        corner(c, r, b, arm, rad, -1, -1);
        corner(c, l, b, arm, rad, 1, -1);
        p.clearShadowLayer();
        // A glint sweeping across once, just after the lock.
        float g = (el - 200) / 650f;
        if (moving && g > 0 && g < 1) {
            float x = tile.left - tile.width() * 0.3f + (tile.width() * 1.6f) * g;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(x - 60, tile.top, x + 60, tile.bottom, new int[]{0, 0x55ffffff, 0}, null, Shader.TileMode.CLAMP));
            c.save();
            c.clipRect(tile);
            c.rotate(18, x, tile.centerY());
            c.drawRect(x - 60, tile.top - tile.height(), x + 60, tile.bottom + tile.height(), p);
            c.restore();
            p.setShader(null);
        }
        if (SystemClock.uptimeMillis() - at < 1000 || growing) postInvalidateOnAnimation();   // the tile's zoom takes about a quarter second
    }
}
