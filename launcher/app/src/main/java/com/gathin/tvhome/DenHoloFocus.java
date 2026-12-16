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
    private final int[] where = new int[2], mine = new int[2];

    DenHoloFocus(Context ctx, int accent, boolean moving) {
        super(ctx);
        this.accent = accent;
        this.moving = moving;
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** A tile was picked: tilt it in, and lock the brackets on. */
    private View last;

    void onFocus(View v) {
        if (v == null || v.getWidth() == 0) return;
        boolean again = v == last && SystemClock.uptimeMillis() - at < 1500;   // the row settled: just follow it
        last = v;
        v.getLocationOnScreen(where);
        getLocationOnScreen(mine);
        float sx = v.getScaleX(), sy = v.getScaleY();
        float w = v.getWidth() * Math.max(1, sx), h = v.getHeight() * Math.max(1, sy);
        float cx = where[0] - mine[0] + v.getWidth() * sx / 2f, cy = where[1] - mine[1] + v.getHeight() * sy / 2f;
        tile.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        if (again) { invalidate(); return; }
        at = SystemClock.uptimeMillis();
        if (moving) {
            v.setCameraDistance(8000 * getResources().getDisplayMetrics().density);
            v.setRotationY(16);
            v.animate().rotationY(0).setDuration(520).setInterpolator(new OvershootInterpolator(2.2f)).start();
        }
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (at < 0) return;
        float el = moving ? SystemClock.uptimeMillis() - at : 10_000;
        float lock = Math.min(1, el / 280f);   // the brackets close in
        float pad = 34 - 22 * lock, arm = Math.min(tile.width(), tile.height()) * 0.22f;
        float l = tile.left - pad, t = tile.top - pad, r = tile.right + pad, b = tile.bottom + pad;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.SQUARE);
        p.setStrokeWidth(4);
        p.setColor(DenReactor.a(accent, 0.5f + 0.5f * lock));
        p.setShadowLayer(10, 0, 0, DenReactor.a(accent, 0.8f));
        c.drawLine(l, t, l + arm, t, p); c.drawLine(l, t, l, t + arm, p);
        c.drawLine(r, t, r - arm, t, p); c.drawLine(r, t, r, t + arm, p);
        c.drawLine(l, b, l + arm, b, p); c.drawLine(l, b, l, b - arm, p);
        c.drawLine(r, b, r - arm, b, p); c.drawLine(r, b, r, b - arm, p);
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
        if (moving && el < 1000) postInvalidateOnAnimation();
    }
}
