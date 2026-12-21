package tv.den.fanhub;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Jarvis speaking first: "India start in 10 minutes. Put it on?" A small card in the corner over whatever is on, with
 * Watch now (picked, so OK does it) and Not now; it goes by itself after 25 seconds. Opened by Jarvis.tick.
 */
public final class MatchPromptActivity extends Activity {
    static final String EXTRA_TITLE = "title", EXTRA_LINE = "line", EXTRA_SPORT = "sport";
    /** A habit's card (Habits): the app to open, and whether it opens by itself in ten seconds. */
    static final String EXTRA_PKG = "pkg", EXTRA_AUTO = "auto";
    private boolean decided;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        float dp = getResources().getDisplayMetrics().density;
        FrameLayout root = new FrameLayout(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Math.round(28 * dp), Math.round(22 * dp), Math.round(28 * dp), Math.round(22 * dp));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xee06101c);
        bg.setCornerRadius(18 * dp);
        bg.setStroke(Math.round(2 * dp), 0xff38d8ff);
        card.setBackground(bg);
        TextView label = text("JARVIS · UP NEXT", 13, 0xff38d8ff, true);
        label.setLetterSpacing(0.25f);
        card.addView(label);
        card.addView(text(getIntent().getStringExtra(EXTRA_TITLE), 24, Color.WHITE, true));
        card.addView(text(getIntent().getStringExtra(EXTRA_LINE), 16, 0xccffffff, false));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Math.round(14 * dp), 0, 0);
        String pkg = getIntent().getStringExtra(EXTRA_PKG);
        Button watch = button(pkg != null ? "Open" : "Watch now", true), later = button("Not now", false);
        Runnable go = () -> {
            if (decided) return;
            decided = true;
            if (pkg != null) {
                Habits.yes(this, pkg);
                Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
                if (i == null) i = getPackageManager().getLaunchIntentForPackage(pkg);
                if (i != null) Timers.open(this, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else {
                Intent i = Watch.appFor(this, getIntent().getStringExtra(EXTRA_SPORT));
                if (i != null) Timers.open(this, i);
            }
            finish();
        };
        watch.setOnClickListener(v -> go.run());
        later.setOnClickListener(v -> { decided = true; if (pkg != null) Habits.no(this, pkg); finish(); });
        if (pkg != null && getIntent().getBooleanExtra(EXTRA_AUTO, false)) watch.postDelayed(go, 10_000);
        row.addView(watch);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = Math.round(12 * dp);
        row.addView(later, gap);
        card.addView(row);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(460 * dp), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.BOTTOM);
        lp.setMargins(0, 0, Math.round(40 * dp), Math.round(40 * dp));
        root.addView(card, lp);
        setContentView(root);
        watch.requestFocus();
        root.postDelayed(this::finish, 25_000);
    }

    private TextView text(String s, float size, int colour, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s == null ? "" : s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(colour);
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return t;
    }

    private Button button(String s, boolean primary) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(primary ? 0xff03141c : Color.WHITE);
        float dp = getResources().getDisplayMetrics().density;
        android.graphics.drawable.StateListDrawable st = new android.graphics.drawable.StateListDrawable();
        GradientDrawable on = new GradientDrawable(), off = new GradientDrawable();
        on.setCornerRadius(24 * dp); off.setCornerRadius(24 * dp);
        on.setColor(primary ? 0xff7fe8ff : 0x55ffffff);
        on.setStroke(Math.round(3 * dp), Color.WHITE);
        off.setColor(primary ? 0xff38d8ff : 0x22ffffff);
        st.addState(new int[]{android.R.attr.state_focused}, on);
        st.addState(new int[]{}, off);
        b.setBackground(st);
        b.setPadding(Math.round(22 * dp), 0, Math.round(22 * dp), 0);
        return b;
    }

    @Override public void onBackPressed() { finish(); }
}
