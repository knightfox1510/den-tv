package com.gathin.tvhome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Date;

/**
 * Big & simple Home (DenSimple): a big clock and date, up to six huge tiles with one word each, a thick white ring
 * on the chosen one, and one line saying what OK does. With the voice on, the chosen tile's name is read out. Menu
 * shows the full Home until the TV next sleeps; Home brings this back for the same person.
 */
public final class DenSimpleActivity extends Activity {
    private TextView clock, date, hint;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            Date now = new Date();
            clock.setText(DateFormat.getTimeFormat(DenSimpleActivity.this).format(now));
            date.setText(DateFormat.format("EEEE, d MMMM", now));
            clock.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000);
        }
    };
    private long lastSpoken;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        build();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!DenSimple.on(this)) { finish(); return; }   // someone else is watching now, or Menu asked for the full Home
        tick.run();
    }

    @Override protected void onPause() {
        clock.removeCallbacks(tick);
        super.onPause();
    }

    private float sp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics()); }
    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xff0a1a26);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(48), dp(32), dp(48), dp(28));
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        clock = text(52, Color.WHITE, true);
        date = text(22, 0xffcfe6f0, false);
        col.addView(clock);
        col.addView(date);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        glp.topMargin = dp(20);
        col.addView(grid, glp);

        hint = text(20, Color.WHITE, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(12);
        col.addView(hint, hlp);

        JSONArray tiles = DenSimple.tiles(this);
        if (tiles.length() == 0) {
            hint.setText("Add tiles from the phone: People → this person → Big & simple. Press Menu for the full Home.");
        }
        int w = (getResources().getDisplayMetrics().widthPixels - dp(96) - dp(16) * 2) / 3;
        for (int i = 0; i < tiles.length(); i++) {
            JSONObject t = tiles.optJSONObject(i);
            TextView tile = text(30, Color.WHITE, true);
            tile.setText(t.optString("label"));
            tile.setGravity(Gravity.CENTER);
            tile.setFocusable(true);
            tile.setContentDescription(t.optString("label"));
            int colour = DenSimple.COLOURS[i % DenSimple.COLOURS.length];
            tile.setBackground(shape(colour, false));
            tile.setOnFocusChangeListener((v, has) -> {
                v.setBackground(shape(colour, has));
                v.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(150).start();
                if (has) chosen(t.optString("label"));
            });
            tile.setOnClickListener(v -> open(t));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = w;
            lp.height = dp(170);
            lp.setMargins(i % 3 == 0 ? 0 : dp(8), dp(8), i % 3 == 2 ? 0 : dp(8), dp(8));
            grid.addView(tile, lp);
        }
        setContentView(root);
        if (grid.getChildCount() > 0) {
            grid.getChildAt(0).requestFocus();
            hint.setText(tiles.optJSONObject(0).optString("label") + " is chosen. Press the middle button (OK) to open it.");
        }
    }

    private void chosen(String label) {
        hint.setText(label + " is chosen. Press the middle button (OK) to open it.");
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastSpoken > 700) DenVoice.say(this, label, "", "tile");
        lastSpoken = now;
    }

    private void open(JSONObject t) {
        Intent i = DenSimple.intent(this, t);
        try {
            if (i == null) throw new IllegalStateException();
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, t.optString("label") + " isn't on this TV", Toast.LENGTH_LONG).show();
        }
    }

    private GradientDrawable shape(int colour, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(colour);
        d.setCornerRadius(dp(22));
        if (focused) d.setStroke(dp(6), Color.WHITE);
        return d;
    }

    private TextView text(float size, int colour, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(colour);
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setShadowLayer(sp(3), 0, sp(1), 0x99000000);
        return t;
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {   // the full Home, until the TV sleeps
            DenSimple.showFullHome();
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) return true;   // this is Home: Back stays here
        return super.onKeyDown(keyCode, event);
    }
}
