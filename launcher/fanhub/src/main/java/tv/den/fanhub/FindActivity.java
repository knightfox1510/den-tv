package tv.den.fanhub;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Jarvis's answer panel, over whatever is on: "Find anything" (a title, its poster and the services that have it,
 * each button opening it in that app on this TV) and "What should I watch?" (a few suggestions, each with a button).
 * extras: "json" {heading, items: [{title, line, poster, actions: [{label, pkg, q, find, list_add, list_remove, select}]}]}. Back closes it.
 */
public final class FindActivity extends Activity {
    static final String EXTRA_JSON = "json";
    private float dp;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        dp = getResources().getDisplayMetrics().density;
        JSONObject in;
        try { in = new JSONObject(getIntent().getStringExtra(EXTRA_JSON)); } catch (Exception e) { finish(); return; }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xcc010409);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(px(36), px(28), px(36), px(28));
        panel.setBackground(glass(0xf206101c, 0xff38d8ff, 2));
        TextView head = text(in.optString("heading", "JARVIS"), 13, 0xff38d8ff, true);
        head.setLetterSpacing(0.3f);
        panel.addView(head);
        JSONArray items = in.optJSONArray("items");
        View firstButton = null;
        for (int i = 0; items != null && i < items.length() && i < 3; i++) {
            JSONObject it = items.optJSONObject(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, px(16), 0, 0);
            if (!it.optString("poster").isEmpty()) {
                ImageView img = new ImageView(this);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                img.setBackgroundColor(0x33ffffff);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(px(items.length() == 1 ? 150 : 90), px(items.length() == 1 ? 225 : 135));
                ip.rightMargin = px(20);
                row.addView(img, ip);
                String url = it.optString("poster");
                new Thread(() -> { Bitmap b = load(url); if (b != null) runOnUiThread(() -> img.setImageBitmap(b)); }).start();
            }
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(it.optString("title"), items.length() == 1 ? 28 : 22, Color.WHITE, true));
            TextView line = text(it.optString("line"), 15, 0xccffffff, false);
            line.setMaxLines(items.length() == 1 ? 4 : 2);
            line.setEllipsize(TextUtils.TruncateAt.END);
            line.setPadding(0, px(4), 0, px(8));
            col.addView(line);
            LinearLayout buttons = new LinearLayout(this);
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            JSONArray acts = it.optJSONArray("actions");
            for (int k = 0; acts != null && k < acts.length() && k < 4; k++) {
                JSONObject a = acts.optJSONObject(k);
                boolean on = !a.optString("pkg").isEmpty() || !a.optString("find").isEmpty() || !a.optString("q").isEmpty()
                        || !a.optString("list_add").isEmpty() || !a.optString("list_remove").isEmpty() || !a.optString("select").isEmpty();
                Button b = button(a.optString("label"), on);
                b.setEnabled(on);
                b.setOnClickListener(v -> act(a));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(44));
                bp.rightMargin = px(10);
                buttons.addView(b, bp);
                if (firstButton == null && on) firstButton = b;
            }
            col.addView(buttons);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            panel.addView(row);
        }
        TextView note = text(in.optString("note"), 12, 0x99ffffff, false);
        note.setPadding(0, px(14), 0, 0);
        panel.addView(note);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(px(720), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(panel, lp);
        setContentView(root);
        if (firstButton != null) firstButton.requestFocus();
    }

    private void act(JSONObject a) {
        String pkg = a.optString("pkg"), q = a.optString("q"), find = a.optString("find"), add = a.optString("list_add"), remove = a.optString("list_remove");
        new Thread(() -> {
            boolean ok;
            try {
                if (!add.isEmpty()) {
                    JSONObject hit = new JSONObject(add);
                    String r = Watchlist.add(this, hit, People.current(this), "web".equals(hit.optString("type")) ? WebFind.services(hit) : null) ? "Added " + hit.optString("title") + " to the list. I'll keep an eye on it."
                            : hit.optString("title") + " is already on the list.";
                    Jarvis.say(this, r, "");
                    runOnUiThread(() -> Toast.makeText(this, r, Toast.LENGTH_LONG).show());
                    new Thread(() -> Watchlist.check(this, System.currentTimeMillis(), true)).start();   // note where it stands now
                    ok = true;
                }
                else if (!remove.isEmpty()) { ok = !Watchlist.remove(this, remove).isEmpty(); }
                else if (!a.optString("select").isEmpty()) {   // on the app's own screen, once this panel is gone
                    runOnUiThread(this::finish);
                    android.os.SystemClock.sleep(700);
                    ok = !Screen.select(this, a.optString("select"), 2500).startsWith("no:");
                }
                else if (!find.isEmpty()) { Jarvis.ask(this, "find " + find); ok = true; }
                else if (!pkg.isEmpty()) ok = Tmdb.open(this, pkg, q);
                else ok = Voice.search(this, q, "tv") != null;
            } catch (Exception e) { ok = false; }
            boolean done = ok;
            runOnUiThread(() -> { if (!done) Toast.makeText(this, "Couldn't open it on this TV.", Toast.LENGTH_LONG).show(); finish(); });
        }).start();
    }

    static Bitmap load(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            try (InputStream in = c.getInputStream()) { return BitmapFactory.decodeStream(in); } finally { c.disconnect(); }
        } catch (Exception e) { return null; }
    }

    private int px(float v) { return Math.round(v * dp); }

    private TextView text(String s, float sp, int colour, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s == null ? "" : s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return t;
    }

    private GradientDrawable glass(int fill, int stroke, int w) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(18 * dp);
        d.setStroke(px(w), stroke);
        return d;
    }

    private Button button(String s, boolean on) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTextColor(on ? Color.WHITE : 0x66ffffff);
        b.setPadding(px(18), 0, px(18), 0);
        StateListDrawable st = new StateListDrawable();
        GradientDrawable f = glass(0xff38d8ff, 0xffffffff, 3), n = glass(on ? 0x3338d8ff : 0x11ffffff, on ? 0x8838d8ff : 0x33ffffff, 1);
        f.setCornerRadius(22 * dp); n.setCornerRadius(22 * dp);
        st.addState(new int[]{android.R.attr.state_focused}, f);
        st.addState(new int[]{}, n);
        b.setBackground(st);
        return b;
    }
}
