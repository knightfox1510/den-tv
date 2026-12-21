package tv.den.fanhub;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Party mode on the TV: the code guests scan, and what's queued. OK plays the next song; Back hides this (the party
 * goes on: "party mode off" ends it). It hides itself a minute after the music starts, and comes back on "party".
 */
public final class PartyActivity extends Activity {
    private TextView list;
    private float dp;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        dp = getResources().getDisplayMetrics().density;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xe6030610);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(px(36), px(32), px(36), px(32));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xf20a1220);
        bg.setCornerRadius(px(22));
        bg.setStroke(px(2), 0xff38d8ff);
        card.setBackground(bg);
        String url = PhoneServer.address(this);
        ImageView qr = new ImageView(this);
        BitmapDrawable code = url == null ? null : Qr.of(getResources(), url + "/party");
        if (code != null) { code.setFilterBitmap(false); qr.setImageDrawable(code); }
        qr.setBackgroundColor(Color.WHITE);
        qr.setPadding(px(10), px(10), px(10), px(10));
        card.addView(qr, new LinearLayout.LayoutParams(px(230), px(230)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(32), 0, 0, 0);
        col.addView(text("Party mode", 34, Color.WHITE, true));
        col.addView(text("Scan to add a song from your phone (on this Wi-Fi)." + (url == null ? "" : "\n" + url.replace("http://", "") + "/party"), 18, 0xccffffff, false));
        list = text("", 20, 0xff7fe8ff, false);
        list.setPadding(0, px(16), 0, 0);
        col.addView(list);
        col.addView(text("OK: next song · Back: hide · \"party mode off\" ends it", 14, 0x99ffffff, false));
        card.addView(col, new LinearLayout.LayoutParams(px(560), LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(card, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(root);
        refresh.run();
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            try {
                JSONObject s = Party.state();
                if (!s.optBoolean("on")) { finish(); return; }
                StringBuilder b = new StringBuilder(s.optString("playing").isEmpty() ? "" : "Now: " + s.optString("playing") + "\n");
                JSONArray q = s.optJSONArray("queue");
                for (int i = 0; q != null && i < Math.min(6, q.length()); i++)
                    b.append(i + 1).append(". ").append(q.getJSONObject(i).optString("title")).append(q.getJSONObject(i).optString("by").isEmpty() ? "" : "  · " + q.getJSONObject(i).optString("by")).append('\n');
                if (q == null || q.length() == 0) b.append("Nothing queued yet.");
                list.setText(b.toString().trim());
            } catch (Exception ignored) { }
            list.postDelayed(this, 3000);
        }
    };

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            new Thread(() -> { try { Jarvis.say(this, Party.next(this).replace("say:", ""), ""); } catch (Exception ignored) { } }).start();
            return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override protected void onDestroy() { list.removeCallbacks(refresh); super.onDestroy(); }

    private int px(float v) { return Math.round(v * dp); }

    private TextView text(String s, float sp, int colour, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }
}
