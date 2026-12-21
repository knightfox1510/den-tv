package tv.den.fanhub;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Fan Hub as a command centre: everything on it can be picked with the remote. Matches and episodes (OK puts it
 * on), your widgets (OK fetches them again), quick actions (ask Jarvis, looks, sleep timers, what to watch, my list, TV health, free up memory, speed up,
 * voice and mic tests, updates, Wi-Fi, pairing a phone) and the TV's health along the bottom. Laid out on a
 * 1920x1080 stage, scaled to the screen.
 */
final class CommandCentre {
    interface Host {
        void showClassic();
        Bitmap qr();
        String address();
        String code();
        int paired();
    }

    private final Activity a;
    private final Host host;
    private final int accent;
    private final FrameLayout root, stage;
    private final LinearLayout matches, widgets, status, system;
    private final TextView clock, date;
    private final Typeface bold, light;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            Date now = new Date();
            clock.setText(DateFormat.getTimeFormat(a).format(now));
            date.setText(DateFormat.format("EEEE, d MMMM", now));
            main.postDelayed(this, 30_000);
        }
    };

    CommandCentre(Activity a, Host host, int accent) {
        this.a = a;
        this.host = host;
        this.accent = accent;
        bold = font(a, 700);
        light = font(a, 300);
        root = new FrameLayout(a);
        root.setBackgroundColor(0xff030a12);
        root.addView(new Backdrop(a, accent), new FrameLayout.LayoutParams(-1, -1));
        stage = new FrameLayout(a);
        stage.setClipChildren(false);
        root.addView(stage, new FrameLayout.LayoutParams(1920, 1080));
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            float s = (r - l) / 1920f;
            stage.setPivotX(0);
            stage.setPivotY(0);
            stage.setScaleX(s);
            stage.setScaleY(s);
        });

        // Header.
        TextView title = text("COMMAND CENTRE", 34, Color.WHITE, bold);
        title.setLetterSpacing(0.18f);
        place(title, 70, 46, 900, 60);
        TextView sub = text("Everything here can be picked: arrows to move, OK to do it. Hold OK for den-tv's setup.", 18, 0xb3ffffff, light);
        place(sub, 72, 100, 1000, 30);
        clock = text("", 54, Color.WHITE, light);
        clock.setGravity(Gravity.END);
        place(clock, 1450, 34, 400, 70);
        date = text("", 18, 0xccffffff, light);
        date.setGravity(Gravity.END);
        place(date, 1350, 104, 500, 30);
        status = row();
        place(status, 70, 140, 1780, 44);

        // Three columns.
        heading("MATCHES & SHOWS", 70, 210);
        matches = column();
        place(matches, 70, 250, 590, 680);
        heading("YOUR WIDGETS", 700, 210);
        widgets = column();
        place(widgets, 700, 250, 520, 680);
        heading("QUICK ACTIONS", 1260, 210);
        LinearLayout actions = column();
        place(actions, 1260, 250, 600, 680);
        String[][] acts = {
                {"Ask Jarvis", "Type or say a command"}, {"Looks", "Change the look on Home"},
                {"Sleep in 30 min", "Then the TV switches off"}, {"Sleep in 60 min", "Then the TV switches off"},
                {"Free up memory", "Close apps in the background"}, {"Speed up this TV", "Switch off background apps"},
                {"What to watch?", "Ideas for right now"}, {"My list", "Watchlist and news"},
                {"Updates", "Check, or install one waiting"}, {"TV health", "Heat, memory, storage, Wi-Fi"},
                {"Pair a phone", "QR code and pairing code"}, {"Classic view", "The Fan Hub's dashboard"}};
        for (int i = 0; i < acts.length; i += 2) {
            LinearLayout pair = new LinearLayout(a);
            pair.setOrientation(LinearLayout.HORIZONTAL);
            for (int k = 0; k < 2; k++) {
                String name = acts[i + k][0];
                View b = card(name, acts[i + k][1], 290, 96, false);
                b.setOnClickListener(v -> action(name));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(290, 96);
                lp.rightMargin = k == 0 ? 20 : 0;
                lp.bottomMargin = 16;
                pair.addView(b, lp);
            }
            actions.addView(pair);
        }
        system = row();
        place(system, 70, 975, 1780, 60);
    }

    View view() { return root; }

    private static Typeface font(Context ctx, int weight) {   // the Fan Hub's Outfit, as HubView loads it
        try { return new Typeface.Builder(ctx.getAssets(), "fonts/outfit.ttf").setFontVariationSettings("'wght' " + weight).setWeight(weight).build(); }
        catch (RuntimeException e) { return Typeface.create(Typeface.SANS_SERIF, weight >= 600 ? Typeface.BOLD : Typeface.NORMAL); }
    }

    void start() { tick.run(); }
    void stop() { main.removeCallbacks(tick); }

    /** Fills the columns and the status line from what the Fan Hub has now. */
    void update() {
        boolean hadFocus = matches.hasFocus() || widgets.hasFocus();
        int focusedIndex = -1;
        View f = a.getCurrentFocus();
        if (f != null && f.getParent() == matches) focusedIndex = matches.indexOfChild(f);
        // Matches and shows, live first.
        matches.removeAllViews();
        long now = System.currentTimeMillis();
        List<Object[]> items = new ArrayList<>();   // {turn, source}
        for (Map.Entry<String, List<FanHub.Turn>> e : Store.bySource(a).entrySet()) {
            if (!e.getKey().startsWith("team:") && !e.getKey().startsWith("show:")) continue;
            for (FanHub.Turn t : e.getValue()) if (t.end > now) items.add(new Object[]{t, e.getKey()});
        }
        items.sort((x, y) -> {
            FanHub.Turn p = (FanHub.Turn) x[0], q = (FanHub.Turn) y[0];
            boolean pl = now >= p.start, ql = now >= q.start;
            return pl != ql ? (pl ? -1 : 1) : Long.compare(p.start, q.start);
        });
        for (int i = 0; i < Math.min(5, items.size()); i++) {
            FanHub.Turn t = (FanHub.Turn) items.get(i)[0];
            String source = (String) items.get(i)[1];
            boolean on = now >= t.start;
            String when = on ? (t.live ? "● LIVE · OK puts it on" : "On now · OK puts it on") : "In " + until(t.start - now) + " · " + DateFormat.getTimeFormat(a).format(new Date(t.start));
            View c = card(t.topLine, when, 590, 112, on && t.live);
            c.setOnClickListener(v -> {
                Intent app = Watch.appFor(a, Watch.sportOf(a, source));
                if (app == null || !Timers.open(a, app)) toast("None of the apps for it is on this TV.");
            });
            add(matches, c, 112);
        }
        if (items.isEmpty()) add(matches, card("Nothing coming up", "Add your teams and shows on the phone: Tweak → Fan Hub", 590, 112, false), 112);
        // Widgets.
        widgets.removeAllViews();
        List<String[]> lines = Widgets.lines(a, "hub", now);
        for (int i = 0; i < Math.min(6, lines.size()); i++) {
            View c = card(lines.get(i)[0], lines.get(i)[1], 520, 96, false);
            c.setOnClickListener(v -> { Store.worker().post(() -> Widgets.tick(a)); Store.refresh(a, true); toast("Fetching again…"); });
            add(widgets, c, 96);
        }
        if (lines.isEmpty()) add(widgets, card("No widgets yet", "Markets, crypto, weather, fixtures… Phone: Tweak → Your widgets", 520, 96, false), 96);
        if (hadFocus && focusedIndex >= 0 && focusedIndex < matches.getChildCount()) matches.getChildAt(focusedIndex).requestFocus();
        // Status chips and the TV's health.
        JSONObject v = Jarvis.voice(a);
        status.removeAllViews();
        chip(status, online() ? "● ONLINE" : "● OFFLINE", online() ? 0xff5ee08a : 0xffff5a5a);
        chip(status, "VOICE " + ("1".equals(v.optString("on")) ? "ON" + (v.optString("name").isEmpty() ? "" : " · " + v.optString("name").toUpperCase(Locale.ROOT)) : "OFF"), accent);
        chip(status, "HELPER " + (Helper.on() ? "ON" : "OFF"), Helper.on() ? accent : 0xffffb547);
        String use = GeminiUse.summary();
        chip(status, "GEMINI " + (Store.geminiKey(a).isEmpty() ? "NO KEY" : use.isEmpty() ? "READY" : "· " + use.toUpperCase(Locale.ROOT)), use.contains("limit") ? 0xffffb547 : accent);
        chip(status, host.paired() + (host.paired() == 1 ? " PHONE" : " PHONES"), accent);
        String waiting = Updater.waiting(a);
        if (!waiting.isEmpty()) chip(status, "UPDATE READY: " + waiting.toUpperCase(Locale.ROOT), 0xffffd36e);
        system.removeAllViews();
        ActivityManager am = (ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(mi);
        StatFs fs = new StatFs(a.getFilesDir().getAbsolutePath());
        stat(system, "MEMORY", gb(mi.availMem) + " free of " + gb(mi.totalMem));
        stat(system, "STORAGE", gb(fs.getAvailableBytes()) + " free");
        stat(system, "WI-FI", wifi());
        stat(system, "PHONE", host.address() == null ? "Not on Wi-Fi" : host.address() + " · code " + host.code());
    }

    // ---- actions ---------------------------------------------------------------------------------------------------

    private void action(String name) {
        switch (name) {
            case "Ask Jarvis": ask(); break;
            case "What to watch?": case "My list": {
                String q = name.equals("My list") ? "what's on my list" : "what should i watch";
                new Thread(() -> { try { Jarvis.ask(a, q); } catch (Exception ignored) { } }).start();
                break;
            }
            case "Looks": open(new Intent().setClassName("tv.den.launcher", "com.gathin.tvhome.DenLooksActivity")); break;
            case "Sleep in 30 min": case "Sleep in 60 min": {
                int m = name.contains("30") ? 30 : 60;
                try { Timers.set(a, new JSONObject().put("sleepIn", m)); } catch (Exception ignored) { }
                Jarvis.say(a, "The TV will sleep in " + m + " minutes.", "");
                toast("The TV sleeps in " + m + " minutes.");
                break;
            }
            case "Free up memory": {
                ActivityManager am = (ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo before = new ActivityManager.MemoryInfo(), after = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(before);
                for (android.content.pm.ResolveInfo ri : a.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
                    String pkg = ri.activityInfo.packageName;
                    if (!pkg.equals(a.getPackageName()) && !pkg.equals("tv.den.launcher")) am.killBackgroundProcesses(pkg);
                }
                am.getMemoryInfo(after);
                toast("Freed " + gb(Math.max(0, after.availMem - before.availMem)) + ". " + gb(after.availMem) + " free now.");
                update();
                break;
            }
            case "Speed up this TV": open(new Intent(a, HomeSetupActivity.class).putExtra(HomeSetupActivity.EXTRA_SPEED, true)); break;
            case "Test the voice": Jarvis.tryVoice(a, "", "", "Hello. All systems are ready."); toast("Listen to the TV."); break;
            case "Mic test": open(new Intent(a, MicAskActivity.class)); break;
            case "Updates": {
                if (!Updater.waiting(a).isEmpty()) { Updater.installNow(a, true); toast("Installing…"); break; }
                toast("Checking for updates…");
                Store.worker().post(() -> {
                    Updater.check(a, true, true);
                    main.post(() -> { toast(Updater.waiting(a).isEmpty() ? "den-tv is up to date." : "Update ready: OK on Updates installs it."); update(); });
                });
                break;
            }
            case "TV health": {
                try {
                    org.json.JSONObject h = More.health(a);
                    String[] bars = {"none", "weak", "fair", "good", "strong"};
                    String body = "Temperature: " + h.optString("thermal") + "\nMemory: " + h.optLong("memFree") + " MB free of " + h.optLong("memTotal") + " MB"
                            + (h.optBoolean("lowMemory") ? " (low)" : "") + "\nStorage: " + h.optDouble("storageFree") + " GB free of " + h.optDouble("storageTotal") + " GB"
                            + "\nOn for: " + h.optDouble("up") + " hours\nWi-Fi signal: " + (h.optInt("wifi") < 0 ? "wired or off" : bars[Math.min(4, h.optInt("wifi"))])
                            + "\nden-tv's Fan Hub uses: " + h.optLong("denMB") + " MB";
                    new AlertDialog.Builder(a).setTitle("TV health").setMessage(body).setPositiveButton("OK", null)
                            .setNeutralButton("Wi-Fi settings", (d, w) -> open(new Intent(Settings.ACTION_WIFI_SETTINGS)))
                            .setNegativeButton("Free up memory", (d, w) -> action("Free up memory")).show();
                } catch (org.json.JSONException e) { toast("Couldn't read the TV's health."); }
                break;
            }
            case "Pair a phone": pair(); break;
            case "Classic view": host.showClassic(); break;
            default: break;
        }
    }

    private void open(Intent i) {
        try { a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException e) { toast("That isn't on this TV."); }
    }

    /** A box for a command: the TV's keyboard (and its mic, where it has one); Jarvis answers here and out loud. */
    private void ask() {
        EditText box = new EditText(a);
        box.setHint("e.g. put the match on, volume 12, search Arijit Singh on YouTube");
        box.setInputType(InputType.TYPE_CLASS_TEXT);
        box.setSingleLine(true);
        new AlertDialog.Builder(a).setTitle("Ask Jarvis").setView(box)
                .setPositiveButton("Ask", (d, w) -> {
                    String q = box.getText().toString().trim();
                    if (q.isEmpty()) return;
                    new Thread(() -> {
                        String said;
                        try {
                            JSONObject r = Jarvis.ask(a, q);
                            said = r.optBoolean("ok") ? (r.optString("said").isEmpty() ? "Done." : r.optString("said")) : r.optString("error");
                        } catch (Exception e) { said = "Couldn't do that."; }
                        String s = said;
                        main.post(() -> toast(s));
                    }).start();
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void pair() {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(40, 30, 40, 10);
        Bitmap qr = host.qr();
        if (qr != null) {
            ImageView img = new ImageView(a);
            img.setImageBitmap(qr);
            box.addView(img, new LinearLayout.LayoutParams(420, 420));
        }
        TextView t = new TextView(a);
        t.setText(host.address() == null ? "Connect the TV to Wi-Fi first." : "Scan with your phone's camera, or open " + host.address() + " and enter " + host.code());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        new AlertDialog.Builder(a).setTitle("Pair a phone").setView(box).setPositiveButton("Done", null).show();
    }

    // ---- building blocks --------------------------------------------------------------------------------------------

    private void place(View v, int x, int y, int w, int h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.leftMargin = x;
        lp.topMargin = y;
        stage.addView(v, lp);
    }

    private void heading(String s, int x, int y) {
        TextView t = text(s, 16, accent, Typeface.MONOSPACE);
        t.setLetterSpacing(0.3f);
        place(t, x, y, 600, 30);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setClipChildren(false);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private static void add(LinearLayout col, View c, int h) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, h);
        lp.bottomMargin = 16;
        col.addView(c, lp);
    }

    private TextView text(String s, float px, int colour, Typeface face) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        t.setTextColor(colour);
        t.setTypeface(face);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** A glass card that lights up and grows a little when picked. */
    private View card(String title, String line, int w, int h, boolean live) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(26, 0, 22, 0);
        c.setFocusable(true);
        c.setClickable(true);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, glass(0xcc0d2236, 0xffffffff, 3));
        bg.addState(new int[]{}, glass(0x99081420, live ? 0xffff5a5a : (accent & 0x00ffffff) | 0x66000000, 2));
        c.setBackground(bg);
        TextView t = text(title == null ? "" : title, h > 100 ? 30 : 26, Color.WHITE, bold);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(t);
        TextView l = text(line == null ? "" : line, 19, live ? 0xffff8a8a : 0xccffffff, light);
        l.setMaxLines(h > 100 ? 2 : 1);
        l.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l.setPadding(0, 8, 0, 0);
        c.addView(l);
        c.setOnFocusChangeListener((v, has) -> v.animate().scaleX(has ? 1.03f : 1f).scaleY(has ? 1.03f : 1f).setDuration(140).start());
        return c;
    }

    private GradientDrawable glass(int fill, int stroke, int width) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(18);
        d.setStroke(width, stroke);
        return d;
    }

    private void chip(LinearLayout row, String s, int colour) {
        TextView t = text(s, 16, colour, Typeface.MONOSPACE);
        t.setLetterSpacing(0.15f);
        t.setPadding(18, 8, 18, 8);
        t.setBackground(glass(0x66081420, (colour & 0x00ffffff) | 0x88000000, 2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = 14;
        row.addView(t, lp);
    }

    private void stat(LinearLayout row, String label, String value) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView l = text(label, 14, accent, Typeface.MONOSPACE);
        l.setLetterSpacing(0.25f);
        box.addView(l);
        TextView v = text(value, 22, Color.WHITE, light);
        v.setPadding(0, 6, 0, 0);
        box.addView(v);
        row.addView(box, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_LONG).show(); }

    private boolean online() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.NetworkCapabilities nc = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (RuntimeException e) { return false; }
    }

    private String wifi() {
        try {
            WifiManager wm = (WifiManager) a.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            int rssi = wm == null ? -127 : wm.getConnectionInfo().getRssi();
            if (rssi <= -127) return "Wired or off";
            int bars = WifiManager.calculateSignalLevel(rssi, 5);
            return new String[]{"Very weak", "Weak", "Fair", "Good", "Excellent"}[Math.max(0, Math.min(4, bars))] + " (" + rssi + " dBm)";
        } catch (RuntimeException e) { return "—"; }
    }

    static String gb(long bytes) { return bytes >= 1_000_000_000L ? String.format(Locale.ROOT, "%.1f GB", bytes / 1e9) : Math.round(bytes / 1e6) + " MB"; }

    static String until(long ms) {
        long m = Math.max(1, ms / 60_000), h = m / 60, d = h / 24;
        return d >= 2 ? d + " days" : h >= 1 ? h + " h " + (m % 60) + " min" : m + " min";
    }

    /** The stage's background: the dark room, a glow, and the floor grid to the horizon. */
    private static final class Backdrop extends View {
        private final int accent;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Backdrop(Context ctx, int accent) { super(ctx); this.accent = accent; }
        @Override protected void onDraw(Canvas c) {
            float s = getWidth() / 1920f;
            c.save();
            c.scale(s, s);
            p.setShader(new LinearGradient(0, 0, 0, 1080, new int[]{0xff020810, 0xff06182a, 0xff010409}, null, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 1920, 1080, p);
            p.setShader(new android.graphics.RadialGradient(1500, 150, 900, (accent & 0x00ffffff) | 0x30000000, 0, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 1920, 1080, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            float hz = 940;
            p.setColor((accent & 0x00ffffff) | 0x55000000);
            p.setStrokeWidth(2);
            c.drawLine(0, hz, 1920, hz, p);
            p.setStrokeWidth(1);
            p.setColor((accent & 0x00ffffff) | 0x22000000);
            for (int i = -16; i <= 16; i++) c.drawLine(960 + i * 30, hz, 960 + i * 220, 1080, p);
            for (int i = 1; i < 5; i++) { float y = hz + (1080 - hz) * (i / 5f) * (i / 5f); c.drawLine(0, y, 1920, y, p); }
            p.setStyle(Paint.Style.FILL);
            c.restore();
        }
    }
}
