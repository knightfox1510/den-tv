package com.gathin.tvhome;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * den-tv's screensavers, drawn in code from what the TV already knows (no Gemini requests):
 * <ul>
 * <li>glance (the default): the time, weather, air quality as a dial, today's match, a new episode, birthdays, the
 * markets and news from your list, with Jarvis's reactor on the side;</li>
 * <li>jarvis: the reactor on standby, the time and one status line taking turns;</li>
 * <li>sky: tonight's moon in its phase, stars turning, a city skyline;</li>
 * <li>match: your team's next match, both sides' colours and a countdown, then LIVE;</li>
 * <li>photos: Home's photos (never private ones), panning and zooming;</li>
 * <li>aurora: ribbons of light in the look's colour over near black;</li>
 * <li>words: the time spelt out in a grid of letters (or in Hindi).</li>
 * </ul>
 * "look" keeps the old screensaver (DenSaverView). With "Change with the time of day" (off by default) the scene
 * follows the hour: glance in the morning, jarvis in the day, aurora in the evening, sky at night, and match from two
 * hours before one of your teams plays. Everything drifts a little every minute and the glance board swaps sides
 * every ten minutes, against burn-in. Drawn in 1920x1080 units, scaled to the screen.
 */
final class DenScenes extends View {
    static final String SCENE = "saver_scene", ROTATE = "saver_rotate";
    static final List<String> SCENES = List.of("glance", "jarvis", "sky", "match", "photos", "aurora", "words", "look");
    private static final Uri TURNS = Uri.parse("content://tv.den.fanhub.games/turns");
    private static final Uri FANHUB_VOICE = Uri.parse("content://tv.den.fanhub.voice");
    private static final float W = 1920, H = 1080;

    private final boolean motion;
    private final String chosen;
    private final boolean rotate;
    private final int accent;
    private final String name;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG), img = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private final Typeface light, regular, bold, mono;
    private final long start = SystemClock.uptimeMillis();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final float[][] stars = new float[220][3];
    long frozenAt = -1;   // tests: a fixed moment
    /** Tests: the hour the rotation sees (-1: the real one). */
    int hourForTest = -1;

    // What the scenes show, read off the main thread every minute.
    private volatile List<String[]> widgets = new ArrayList<>();
    private volatile List<String[]> brief = new ArrayList<>();
    private volatile Turn next;
    /** The next match of one of your teams (not an episode), for the match scene. */
    private volatile Turn match;
    private volatile List<File> photos = new ArrayList<>();

    static final class Turn {
        final String top, word; final long start, end; final int live;
        Turn(String top, String word, long start, long end, int live) { this.top = top; this.word = word; this.start = start; this.end = end; this.live = live; }
    }

    static String chosen(Context ctx) {
        String s = DenSettings.prefs(ctx).getString(SCENE, "glance");
        return SCENES.contains(s) ? s : "glance";
    }

    /** The screensaver to show: the old one ("look"), or one of these. Null only when the old one has nothing to show. */
    static View make(Context ctx, boolean motion) {
        if ("look".equals(chosen(ctx)) && !DenSettings.prefs(ctx).getBoolean(ROTATE, false)) return DenSaverView.make(ctx, motion);
        return new DenScenes(ctx, motion);
    }

    DenScenes(Context ctx, boolean motion) {
        super(ctx);
        this.motion = motion;
        this.chosen = chosen(ctx);
        this.rotate = DenSettings.prefs(ctx).getBoolean(ROTATE, false);
        List<DenLooks.Look> looks = DenLooks.load(ctx);
        DenLooks.Look look = looks.isEmpty() ? null : DenLooks.tweaked(ctx, DenLooks.current(ctx, looks));
        int ac;
        try { ac = look == null ? 0xff38d8ff : Color.parseColor(look.accent); } catch (RuntimeException e) { ac = 0xff38d8ff; }
        // A dark accent would vanish on black: the reactor's cyan instead.
        float[] hsv = new float[3];
        Color.colorToHSV(ac, hsv);
        accent = hsv[2] < 0.45f ? 0xff38d8ff : ac;
        String vname = DenVoice.prefs(ctx).getString(DenVoice.NAME, "");
        name = DenReactor.dotted(vname.isEmpty() ? "den" : vname);
        setBackgroundColor(Color.BLACK);
        Typeface outfit;
        try { outfit = ctx.getResources().getFont(R.font.outfit); } catch (RuntimeException e) { outfit = Typeface.SANS_SERIF; }
        light = android.os.Build.VERSION.SDK_INT >= 28 ? Typeface.create(outfit, 250, false) : outfit;
        regular = outfit;
        bold = android.os.Build.VERSION.SDK_INT >= 28 ? Typeface.create(outfit, 600, false) : Typeface.create(outfit, Typeface.BOLD);
        mono = Typeface.MONOSPACE;
        Random rnd = new Random(7);
        for (float[] s : stars) { s[0] = rnd.nextFloat() * 2600 - 340; s[1] = rnd.nextFloat() * 1800 - 700; s[2] = rnd.nextFloat(); }
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            Context app = getContext().getApplicationContext();
            try { io.execute(() -> read(app)); } catch (RuntimeException ignored) { }
            postDelayed(this, 60_000);
        }
    };

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); post(refresh); }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(refresh);
        io.shutdownNow();
        if (shown != null) shown.recycle();
        shown = null;
        super.onDetachedFromWindow();
    }

    /** Reads the widgets, the brief's items, the next match or episode, and the photos. */
    void read(Context app) {
        widgets = DenWidgets.load(app);
        List<String[]> items = new ArrayList<>();
        try {
            Bundle b = app.getContentResolver().call(FANHUB_VOICE, "brief", null, null);
            JSONArray a = b == null || b.getString("json") == null ? null : new JSONObject(b.getString("json")).optJSONArray("items");
            for (int i = 0; a != null && i < a.length(); i++) items.add(new String[]{a.getJSONObject(i).optString("label"), a.getJSONObject(i).optString("text")});
        } catch (Exception ignored) { }
        brief = items;
        Turn found = null, game = null;
        try (Cursor c = app.getContentResolver().query(TURNS, null, null, null, null)) {
            long now = System.currentTimeMillis();
            int top = c == null ? -1 : c.getColumnIndex("top_line"), word = c == null ? -1 : c.getColumnIndex("word"),
                    st = c == null ? -1 : c.getColumnIndex("start_ms"), en = c == null ? -1 : c.getColumnIndex("end_ms"), live = c == null ? -1 : c.getColumnIndex("live");
            while (c != null && c.moveToNext()) {
                if (c.getLong(en) <= now) continue;
                Turn x = new Turn(c.getString(top), word < 0 ? "" : c.getString(word), c.getLong(st), c.getLong(en), live < 0 ? -1 : c.getInt(live));
                if (found == null || x.start < found.start) found = x;
                if (!"New episode".equals(x.word) && sides(x.top) != null && (game == null || x.start < game.start)) game = x;
            }
        } catch (RuntimeException ignored) { }
        next = found;
        match = game;
        List<File> pics = new ArrayList<>();
        for (File f : DenPhotos.list(app)) if (!f.getName().endsWith("-p.jpg")) pics.add(f);   // never a private photo, whoever watches
        photos = pics;
    }

    /** Tests: data to show without the Fan Hub. */
    void use(List<String[]> widgets, List<String[]> brief, Turn next) { this.widgets = widgets; this.brief = brief; this.next = next; this.match = next != null && sides(next.top) != null ? next : null; }

    // ---- which scene now ---------------------------------------------------------------------------------------------

    /** By the hour when the rotation is on: glance 6–11, jarvis 11–18, aurora 18–23, sky 23–6; match near kick-off. */
    static String byHour(int hour, Turn next, long now) {
        if (next != null && next.start - now < 2 * 3600_000L && now < next.end) return "match";
        return hour >= 6 && hour < 11 ? "glance" : hour >= 11 && hour < 18 ? "jarvis" : hour >= 18 && hour < 23 ? "aurora" : "sky";
    }

    String scene(long now) {
        if (rotate) {
            int h = hourForTest >= 0 ? hourForTest : Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            return byHour(h, match, now);
        }
        String s = "look".equals(chosen) ? "glance" : chosen;
        if (s.equals("match") && match == null) return "glance";     // nothing coming up: the board instead
        if (s.equals("photos") && photos.isEmpty() && shown == null) return "glance";
        return s;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override protected void onDraw(Canvas c) {
        long el = frozenAt >= 0 ? frozenAt : SystemClock.uptimeMillis() - start;
        long now = System.currentTimeMillis();
        float s = Math.min(getWidth() / W, getHeight() / H);
        c.drawColor(Color.BLACK);
        c.save();
        c.translate((getWidth() - W * s) / 2, (getHeight() - H * s) / 2);
        c.scale(s, s);
        String scene = scene(now);
        long frame;
        switch (scene) {
            case "jarvis": jarvis(c, el); frame = 50; break;
            case "sky": sky(c, el, now); frame = 66; break;
            case "match": match(c, el, now); frame = 250; break;
            case "photos": photos(c, el); frame = 40; break;
            case "aurora": aurora(c, el); frame = 66; break;
            case "words": words(c, el); frame = 1000; break;
            default: glance(c, el, now); frame = 66;
        }
        c.restore();
        // Nobody has touched the remote for an hour: dimmer, so a TV left on overnight isn't bright.
        if (el > 3_600_000L) c.drawColor(DenReactor.a(Color.BLACK, Math.min(0.6f, (el - 3_600_000L) / 600_000f * 0.6f)));
        if (frozenAt < 0) postInvalidateDelayed(motion ? frame : 30_000);
    }

    /** A slow drift, a few dozen pixels over minutes: nothing stays on the same pixels. */
    private float dx(long el) { return motion ? (float) Math.sin(el / 47_000.0) * 22 : 0; }
    private float dy(long el) { return motion ? (float) Math.cos(el / 61_000.0) * 14 : 0; }

    private String time() {
        String s = DateFormat.getTimeFormat(getContext()).format(new Date());
        return s.replace(" AM", "").replace(" PM", "").replace(" am", "").replace(" pm", "");
    }

    private String date() { return DateFormat.format("EEEE  ·  d MMMM", System.currentTimeMillis()).toString(); }

    private void text(Canvas c, String s, float x, float y, float size, Typeface face, int colour, Paint.Align align) {
        t.setTypeface(face);
        t.setTextSize(size);
        t.setColor(colour);
        t.setTextAlign(align);
        t.setLetterSpacing(0);
        c.drawText(s, x, y, t);
    }

    private String fit(String s, float width) {
        if (t.measureText(s) <= width) return s;
        String out = s;
        while (out.length() > 1 && t.measureText(out + "…") > width) out = out.substring(0, out.length() - 1);
        return out + "…";
    }

    /** Text in up to n lines of a width. */
    private List<String> wrap(String s, float width, int n) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String w : s.split(" ")) {
            String tryLine = line.length() == 0 ? w : line + " " + w;
            if (t.measureText(tryLine) > width && line.length() > 0) {
                if (out.size() == n - 1) { line.append(' ').append(w); break; }
                out.add(line.toString());
                line = new StringBuilder(w);
            } else line = new StringBuilder(tryLine);
        }
        if (line.length() > 0 && out.size() < n) out.add(fit(line.toString(), width));
        return out;
    }

    private static int a(int colour, float alpha) { return DenReactor.a(colour, alpha); }

    /** The reactor, whole, dimmed to a brightness (0..1) that breathes. */
    private void reactor(Canvas c, float x, float y, float rad, long el, float bright, float turnSpeed) {
        int layer = c.saveLayerAlpha(x - rad * 1.6f, y - rad * 1.6f, x + rad * 1.6f, y + rad * 1.6f, Math.round(255 * Math.max(0, Math.min(1, bright))));
        DenReactor.draw(c, p, t, x, y, rad, accent, motion ? el / turnSpeed : 0, 0, 1, name, "STANDBY", light, mono);
        c.restoreToCount(layer);
    }

    // ---- glance (with Jarvis on the side) ----------------------------------------------------------------------------

    /** A card for the board: label, text, and its kind ("aqi" draws a dial; "wide" takes a whole row). */
    static final class Card {
        final String label, text, kind;
        Card(String label, String text, String kind) { this.label = label; this.text = text; this.kind = kind; }
    }

    /** What the board shows, most useful first, each thing once (the brief and the widgets overlap). */
    static List<Card> cards(List<String[]> widgets, List<String[]> brief, String upNext) {
        List<Card> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        String[][] order = {{"WEATHER", "wide"}, {"AIR QUALITY", "aqi"}, {"MARKETS", "half"}, {"TODAY", "wide"}, {"NEW EPISODE", "half"},
                {"ON YOUR LIST", "half"}, {"COMING UP", "half"}, {"COUNTDOWN", "half"}};
        List<String[]> all = new ArrayList<>(brief);
        all.addAll(widgets);
        for (String[] o : order) {
            for (String[] x : all) {
                if (!x[0].equalsIgnoreCase(o[0]) || x[1] == null || x[1].trim().isEmpty() || !seen.add(x[0].toUpperCase(Locale.ROOT) + x[1])) continue;
                if (out.stream().anyMatch(cd -> cd.label.equalsIgnoreCase(o[0]))) continue;   // one of each
                out.add(new Card(o[0], x[1].trim(), o[1]));
            }
        }
        if (upNext != null && !upNext.isEmpty() && out.stream().noneMatch(cd -> cd.label.equals("TODAY")))
            out.add(Math.min(out.size(), 3), new Card("UP NEXT", upNext, "wide"));
        return out;
    }

    private void glance(Canvas c, long el, long now) {
        // Ten minutes one way round, ten the other: the reactor and the board swap sides.
        boolean flip = motion && (el / 600_000) % 2 == 1;
        float ox = dx(el), oy = dy(el);
        float jx = (flip ? 1460 : 420) + ox, cx0 = flip ? 90 : 860;
        // Jarvis's side: the reactor, the time, the date, a status line.
        float breathe = 0.7f + (motion ? 0.15f * (float) Math.sin(el / 1700.0) : 0);
        reactor(c, jx, 330 + oy, 200, el, breathe, 120f);
        text(c, time(), jx, 750 + oy, 170, light, 0xf2ffffff, Paint.Align.CENTER);
        t.setLetterSpacing(0.12f);
        text(c, date().toUpperCase(Locale.ROOT), jx, 820 + oy, 28, regular, 0x99ffffff, Paint.Align.CENTER);
        t.setTypeface(mono);
        t.setTextSize(22);
        t.setLetterSpacing(0.2f);
        t.setTextAlign(Paint.Align.CENTER);
        t.setColor(a(accent, 0.7f));
        c.drawText("ALL SYSTEMS NORMAL", jx, 880 + oy, t);
        t.setLetterSpacing(0);
        Turn n = next;
        String up = n == null ? "" : GameDay.saverLine(n.top, n.word, n.start, n.end, n.live, now, DateFormat.getTimeFormat(getContext()));
        // The board, centred down the screen.
        List<Card> cards = cards(widgets, brief, up);
        if (cards.isEmpty()) cards.add(new Card("YOUR BOARD", "Add weather, air quality and markets on the phone: Tweak → Widgets on Home.", "wide"));
        float x0 = cx0 + ox, w = 970, gap = 22;
        float y = Math.max(60, (H - boardHeight(cards, gap)) / 2) + oy;
        for (int i = 0; i < cards.size() && y < 1000; ) {
            Card cd = cards.get(i);
            boolean wide = cd.kind.equals("wide");
            if (wide) {
                float h = 150;
                if (y + h > 1040) break;
                card(c, x0, y, w, h, cd);
                y += h + gap;
                i++;
            } else {
                Card second = i + 1 < cards.size() && !cards.get(i + 1).kind.equals("wide") ? cards.get(i + 1) : null;
                float h = cd.kind.equals("aqi") || second != null && second.kind.equals("aqi") ? 230 : 170;
                if (y + h > 1040) break;
                float hw = (w - gap) / 2;
                card(c, x0, y, second == null ? w : hw, h, cd);
                if (second != null) card(c, x0 + hw + gap, y, hw, h, second);
                y += h + gap;
                i += second == null ? 1 : 2;
            }
        }
    }

    /** How tall the board's rows come to (as glance lays them out, up to the screen's height). */
    static float boardHeight(List<Card> cards, float gap) {
        float y = 0;
        for (int i = 0; i < cards.size(); ) {
            Card cd = cards.get(i);
            float h;
            if (cd.kind.equals("wide")) { h = 150; i++; }
            else {
                Card second = i + 1 < cards.size() && !cards.get(i + 1).kind.equals("wide") ? cards.get(i + 1) : null;
                h = cd.kind.equals("aqi") || second != null && second.kind.equals("aqi") ? 230 : 170;
                i += second == null ? 1 : 2;
            }
            if (y + h > 950) break;
            y += h + gap;
        }
        return Math.max(0, y - gap);
    }

    private void card(Canvas c, float x, float y, float w, float h, Card cd) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xff0d131c);
        r.set(x, y, x + w, y + h);
        c.drawRoundRect(r, 22, 22, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f);
        p.setColor(a(accent, 0.18f));
        c.drawRoundRect(r, 22, 22, p);
        p.setStyle(Paint.Style.FILL);
        t.setLetterSpacing(0.16f);
        text(c, cd.label.equals("AIR QUALITY") ? "AIR" : cd.label, x + 28, y + 44, 20, bold, a(accent, 0.85f), Paint.Align.LEFT);
        t.setLetterSpacing(0);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})").matcher(cd.text);
        if (cd.kind.equals("aqi") && m.find()) {
            int aqi = Integer.parseInt(m.group(1));
            float gx = x + w / 2, gy = y + 140, gr = 62;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(14);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0x22ffffff);
            r.set(gx - gr, gy - gr, gx + gr, gy + gr);
            c.drawArc(r, 150, 240, false, p);
            int col = aqi <= 50 ? 0xff5ee08a : aqi <= 100 ? 0xffffd36e : aqi <= 150 ? 0xffffa040 : 0xffff6a4a;
            p.setColor(col);
            c.drawArc(r, 150, 240 * Math.min(1, aqi / 300f), false, p);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStyle(Paint.Style.FILL);
            text(c, String.valueOf(aqi), gx, gy + 14, 44, regular, col, Paint.Align.CENTER);
            String word = aqi <= 50 ? "Good" : aqi <= 100 ? "Moderate" : aqi <= 150 ? "Poor" : aqi <= 200 ? "Unhealthy" : "Very poor";
            text(c, word, gx, y + h - 22, 24, regular, 0xb3ffffff, Paint.Align.CENTER);
            return;
        }
        t.setTypeface(light);
        t.setTextSize(cd.kind.equals("wide") ? 38 : 32);
        List<String> lines = wrap(cd.text.replace("  ", " "), w - 56, cd.kind.equals("wide") ? 2 : 3);
        t.setColor(0xf0ffffff);
        t.setTextAlign(Paint.Align.LEFT);
        float ly = y + (cd.kind.equals("wide") ? 96 : 92);
        for (String l : lines) { c.drawText(l, x + 28, ly, t); ly += t.getTextSize() * 1.2f; }
    }

    // ---- jarvis standby ----------------------------------------------------------------------------------------------

    private void jarvis(Canvas c, long el) {
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 90; i++) { float[] s = stars[i]; p.setColor(a(0xffb4dcff, 0.08f + 0.2f * s[2])); c.drawCircle(((s[0] % W) + W) % W, ((s[1] % H) + H) % H, 1.3f, p); }
        float x = 560 + (motion ? (float) Math.sin(el / 23_000.0) * 90 : 0), y = 500 + (motion ? (float) Math.cos(el / 31_000.0) * 50 : 0);
        float breathe = 0.65f + (motion ? 0.2f * (float) Math.sin(el / 1600.0) : 0);
        reactor(c, x, y, 230, el, breathe, 90f);
        // A radar sweep: a thin wedge of light going round.
        if (motion) {
            float sw = (el / 3500f % 1) * 360;
            p.setStyle(Paint.Style.FILL);
            for (int k = 0; k < 6; k++) {
                p.setColor(a(accent, 0.05f * (6 - k) / 6f));
                r.set(x - 230, y - 230, x + 230, y + 230);
                c.drawArc(r, sw - k * 5 - 5, 5, true, p);
            }
        }
        text(c, time(), x + 330, y + 20, 170, light, 0xe6ffffff, Paint.Align.LEFT);
        t.setLetterSpacing(0.14f);
        text(c, date().toUpperCase(Locale.ROOT), x + 338, y + 80, 28, regular, 0x8cffffff, Paint.Align.LEFT);
        // One status line at a time, fading in and out.
        List<String> lines = new ArrayList<>();
        for (String[] b : brief) lines.add(b[0] + "   " + b[1]);
        Turn n = next;
        if (n != null) { String up = GameDay.saverLine(n.top, n.word, n.start, n.end, n.live, System.currentTimeMillis(), DateFormat.getTimeFormat(getContext())); if (up != null) lines.add("UP NEXT   " + up); }
        if (lines.isEmpty()) for (String[] wl : widgets) lines.add(wl[0] + "   " + wl[1]);
        if (lines.isEmpty()) lines.add("ALL SYSTEMS NORMAL");
        int i = (int) ((el / 5000) % lines.size());
        float k = (el % 5000) / 5000f, al = motion ? Math.min(1, Math.min(k, 1 - k) * 8) : 1;
        p.setStrokeWidth(1.5f);
        p.setColor(a(accent, 0.3f));
        c.drawLine(x + 340, y + 112, x + 1240, y + 112, p);
        t.setTypeface(mono);
        t.setTextSize(26);
        t.setLetterSpacing(0.04f);
        t.setTextAlign(Paint.Align.LEFT);
        t.setColor(a(accent, 0.85f * al));
        c.drawText(fit(lines.get(i), 900), x + 340, y + 160, t);
        t.setLetterSpacing(0);
    }

    // ---- night sky ---------------------------------------------------------------------------------------------------

    /** The moon's age in days (0 new, about 14.8 full), from a known new moon. */
    static double moonAge(long ms) {
        double days = (ms - 947_182_440_000L) / 86_400_000.0;   // 6 January 2000, 18:14 UTC
        double age = days % 29.530588853;
        return age < 0 ? age + 29.530588853 : age;
    }

    static String moonName(double age) {
        if (age < 1.85 || age > 27.68) return "New moon";
        if (age < 5.54) return "Waxing crescent";
        if (age < 9.23) return "First quarter";
        if (age < 12.92) return "Waxing gibbous";
        if (age < 16.61) return "Full moon";
        if (age < 20.30) return "Waning gibbous";
        if (age < 23.99) return "Last quarter";
        return "Waning crescent";
    }

    private void sky(Canvas c, long el, long now) {
        p.setShader(new LinearGradient(0, 0, 0, H, new int[]{0xff01030a, 0xff050d24, 0xff0b1838}, new float[]{0, 0.7f, 1}, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, W, H, p);
        p.setShader(null);
        c.save();
        c.rotate(motion ? el / 120_000f : 0, W * 0.5f, -300);
        for (float[] s : stars) {
            float tw = motion ? 0.6f + 0.4f * (float) Math.sin(el / 700.0 + s[2] * 50) : 1;
            p.setColor(a(0xffe6f0ff, (0.2f + 0.6f * s[2]) * tw));
            c.drawCircle(s[0], s[1] + 300, 0.8f + s[2] * 1.8f, p);
        }
        // Orion, for something to find.
        float[][] o = {{820, 360}, {880, 405}, {940, 450}, {1030, 300}, {760, 290}, {980, 610}, {790, 620}};
        int[][] lines = {{0, 1}, {1, 2}, {4, 1}, {2, 3}, {2, 5}, {1, 6}};
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f);
        p.setColor(0x55a0c0ff);
        for (int[] ln : lines) c.drawLine(o[ln[0]][0], o[ln[0]][1], o[ln[1]][0], o[ln[1]][1], p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xffe4ecff);
        for (float[] q : o) c.drawCircle(q[0], q[1], 3.5f, p);
        c.restore();
        // The moon in tonight's phase: lit part from the age.
        double age = moonAge(now);
        float mx = 1460 + dx(el), my = 250 + dy(el), mr = 80;
        p.setShader(new RadialGradient(mx, my, 260, 0x40fff0c8, 0x00000000, Shader.TileMode.CLAMP));
        c.drawCircle(mx, my, 260, p);
        p.setShader(null);
        p.setColor(0xff1a2030);
        c.drawCircle(mx, my, mr, p);
        double f = age / 29.530588853;   // 0..1: waxing, then waning
        boolean waxing = f < 0.5;
        float e = (float) Math.abs(Math.cos(f * 2 * Math.PI)) * mr;   // the shadow line's half-width
        p.setColor(0xfff4ecd6);
        c.drawCircle(mx, my, mr, p);
        p.setColor(0xff141a28);
        r.set(mx - mr, my - mr, mx + mr, my + mr);
        c.drawArc(r, waxing ? 90 : -90, 180, true, p);   // the dark half: the left while waxing, the right while waning
        boolean crescent = waxing ? f < 0.25 : f > 0.75;
        p.setColor(crescent ? 0xff141a28 : 0xfff4ecd6);   // a crescent: more shadow; gibbous: more light
        r.set(mx - e, my - mr, mx + e, my + mr);
        c.drawOval(r, p);
        // The skyline.
        p.setColor(0xff02040a);
        path.reset();
        path.moveTo(0, H);
        Random rr = new Random(3);
        float x = 0;
        List<float[]> windows = new ArrayList<>();
        while (x < W) {
            float bw = 45 + rr.nextFloat() * 100, bh = 90 + rr.nextFloat() * 250;
            path.lineTo(x, H - bh);
            path.lineTo(x + bw, H - bh);
            for (int k = 0; k < 4; k++) windows.add(new float[]{x + 8 + rr.nextFloat() * (bw - 16), H - 20 - rr.nextFloat() * (bh - 30), rr.nextFloat() * 10});
            x += bw;
        }
        path.lineTo(W, H);
        path.close();
        c.drawPath(path, p);
        for (float[] wdw : windows) {
            if (motion && Math.sin(el / 9000.0 + wdw[2]) < 0.1) continue;
            p.setColor(0x59ffc878);
            c.drawRect(wdw[0], wdw[1], wdw[0] + 5, wdw[1] + 6, p);
        }
        text(c, time(), 140 + dx(el), 270 + dy(el), 150, light, 0xd9ffffff, Paint.Align.LEFT);
        text(c, moonName(age) + "  ·  " + DateFormat.format("EEEE d MMMM", now), 148 + dx(el), 330 + dy(el), 30, light, 0x99b4c8f0, Paint.Align.LEFT);
    }

    // ---- match day ---------------------------------------------------------------------------------------------------

    /** "India v Australia · 2nd T20I" as {"India", "Australia", "2nd T20I"}; null when it isn't two sides. */
    static String[] sides(String top) {
        if (top == null) return null;
        String main = top, extra = "";
        int dot = top.indexOf(" · ");
        if (dot > 0) { main = top.substring(0, dot); extra = top.substring(dot + 3); }
        String[] v = main.split(" (v|vs|VS|V) ", 2);
        if (v.length < 2) return null;
        return new String[]{v[0].trim(), v[1].trim(), extra.trim()};
    }

    /** A colour of its own for a side, from its name: the same side always looks the same. */
    static int sideColour(String side) {
        float hue = (Math.abs(side.toLowerCase(Locale.ROOT).hashCode()) % 360);
        return Color.HSVToColor(new float[]{hue, 0.75f, 0.62f});
    }

    private void match(Canvas c, long el, long now) {
        Turn n = match;
        if (n == null) { glance(c, el, now); return; }
        String[] sd = sides(n.top);
        String left = sd == null ? n.top : sd[0], right = sd == null ? "" : sd[1], extra = sd == null ? "" : sd[2];
        int lc = sideColour(left), rc = right.isEmpty() ? 0xff102040 : sideColour(right);
        p.setShader(new LinearGradient(0, 0, W / 2, 0, darker(lc, 0.45f), darker(lc, 0.15f), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W / 2, H, p);
        p.setShader(new LinearGradient(W / 2, 0, W, 0, darker(rc, 0.15f), darker(rc, 0.45f), Shader.TileMode.CLAMP));
        c.drawRect(W / 2, 0, W, H, p);
        p.setShader(null);
        float bob = motion ? (float) Math.sin(el / 1300.0) * 5 : 0;
        shield(c, W * 0.25f + dx(el), 400 + bob, lc, initials(left));
        if (!right.isEmpty()) shield(c, W * 0.75f + dx(el), 400 - bob, rc, initials(right));
        text(c, fitTo(left, 700, 44), W * 0.25f + dx(el), 600, 44, bold, Color.WHITE, Paint.Align.CENTER);
        if (!right.isEmpty()) text(c, fitTo(right, 700, 44), W * 0.75f + dx(el), 600, 44, bold, Color.WHITE, Paint.Align.CENTER);
        t.setLetterSpacing(0.2f);
        text(c, extra.isEmpty() ? (GameDay.match(n.word) ? "MATCH" : n.word == null ? "" : n.word.toUpperCase(Locale.ROOT)) : extra.toUpperCase(Locale.ROOT), W / 2, 120, 28, bold, 0xe6ffd36e, Paint.Align.CENTER);
        t.setLetterSpacing(0);
        boolean live = GameDay.live(n.word, n.start, n.end, n.live, now);
        if (live) {
            float pulse = motion ? 0.6f + 0.4f * (float) Math.sin(el / 400.0) : 1;
            text(c, "● LIVE", W / 2, 820, 72, bold, a(0xffff5a5a, pulse), Paint.Align.CENTER);
            text(c, fitTo(n.top, 1500, 34), W / 2, 890, 34, light, 0xccffffff, Paint.Align.CENTER);
        } else if (now < n.start) {
            long secs = (n.start - now) / 1000;
            String count = secs >= 2 * 86_400 ? (secs / 86_400) + " days" : String.format(Locale.ROOT, "%d:%02d:%02d", secs / 3600, secs / 60 % 60, secs % 60);
            text(c, count, W / 2, 840, 150, light, Color.WHITE, Paint.Align.CENTER);
            text(c, "until it starts  ·  " + DateFormat.format("EEE d MMM", n.start) + ", " + DateFormat.getTimeFormat(getContext()).format(new Date(n.start)),
                    W / 2, 910, 32, light, 0x99ffffff, Paint.Align.CENTER);
        } else {
            text(c, fitTo(n.top, 1500, 40), W / 2, 860, 40, light, 0xccffffff, Paint.Align.CENTER);
        }
        text(c, time(), W - 80, H - 50, 40, light, 0x80ffffff, Paint.Align.RIGHT);
    }

    private String fitTo(String s, float w, float size) { t.setTextSize(size); t.setTypeface(bold); return fit(s, w); }

    private static int darker(int c, float k) { return Color.rgb(Math.round(Color.red(c) * k), Math.round(Color.green(c) * k), Math.round(Color.blue(c) * k)); }

    static String initials(String side) {
        String[] w = side.trim().split("\\s+");
        if (w.length == 1) return w[0].substring(0, Math.min(3, w[0].length())).toUpperCase(Locale.ROOT);
        StringBuilder b = new StringBuilder();
        for (String x : w) if (!x.isEmpty() && b.length() < 3) b.append(Character.toUpperCase(x.charAt(0)));
        return b.toString();
    }

    private void shield(Canvas c, float x, float y, int col, String txt) {
        path.reset();
        path.moveTo(x - 110, y - 125);
        path.lineTo(x + 110, y - 125);
        path.lineTo(x + 110, y + 15);
        path.quadTo(x + 110, y + 110, x, y + 155);
        path.quadTo(x - 110, y + 110, x - 110, y + 15);
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        c.drawPath(path, p);
        c.save();
        c.clipPath(path);
        p.setColor(0x33ffffff);
        for (int i = -3; i < 4; i += 2) c.drawRect(x + i * 31, y - 130, x + i * 31 + 31, y + 160, p);
        c.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(8);
        p.setColor(0xffffd36e);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        text(c, txt, x, y + 22, 56, bold, Color.WHITE, Paint.Align.CENTER);
    }

    // ---- photo frame -------------------------------------------------------------------------------------------------

    private static final long PHOTO_MS = 9000;
    private Bitmap shown;
    private int shownIndex = -1;
    private volatile Bitmap loaded;
    private volatile int loadedIndex = -1;
    private boolean loading;

    private void photos(Canvas c, long el) {
        List<File> list = photos;
        if (list.isEmpty() && shown == null) { glance(c, el, System.currentTimeMillis()); return; }
        int want = list.isEmpty() ? shownIndex : (int) ((el / PHOTO_MS) % list.size());
        if (want != shownIndex && loadedIndex == want && loaded != null) {
            if (shown != null) shown.recycle();
            shown = loaded;
            shownIndex = want;
            loaded = null;
            loadedIndex = -1;
        }
        int upcoming = list.isEmpty() ? -1 : (want == shownIndex ? (want + 1) % list.size() : want);
        if (!loading && upcoming >= 0 && loadedIndex != upcoming) {   // one picture ahead, decoded off the main thread
            loading = true;
            File f = list.get(upcoming);
            int idx = upcoming;
            try {
                io.execute(() -> {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(f.getPath(), o);
                    o.inSampleSize = 1;
                    while (o.outWidth / (o.inSampleSize * 2) >= 1280) o.inSampleSize *= 2;
                    o.inJustDecodeBounds = false;
                    Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
                    post(() -> { if (loaded != null && loaded != shown) loaded.recycle(); loaded = b; loadedIndex = idx; loading = false; });
                });
            } catch (RuntimeException e) { loading = false; }
        }
        Bitmap b = shown;
        if (b == null) { text(c, time(), W / 2, H / 2, 150, light, 0xccffffff, Paint.Align.CENTER); return; }
        float k = (el % PHOTO_MS) / (float) PHOTO_MS;
        float zoom = 1.06f + (motion ? k * 0.08f : 0), pan = motion ? (shownIndex % 2 == 0 ? 1 : -1) * k * 50 : 0;
        float sc = Math.max(W / b.getWidth(), H / b.getHeight()) * zoom, bw = b.getWidth() * sc, bh = b.getHeight() * sc;
        r.set((W - bw) / 2 + pan, (H - bh) / 2, (W + bw) / 2 + pan, (H + bh) / 2);
        img.setAlpha(255);
        c.drawBitmap(b, null, r, img);
        float fade = motion ? (k < 0.08f ? 1 - k / 0.08f : k > 0.92f ? (k - 0.92f) / 0.08f : 0) : 0;
        if (fade > 0) { p.setStyle(Paint.Style.FILL); p.setColor(a(Color.BLACK, fade)); c.drawRect(0, 0, W, H, p); }
        p.setShader(new LinearGradient(0, H * 0.62f, 0, H, 0x00000000, 0xb3000000, Shader.TileMode.CLAMP));
        c.drawRect(0, H * 0.62f, W, H, p);
        p.setShader(null);
        text(c, time(), 90 + dx(el), H - 90, 110, light, Color.WHITE, Paint.Align.LEFT);
        File f = shownIndex >= 0 && shownIndex < list.size() ? list.get(shownIndex) : null;
        if (f != null) text(c, caption(f.lastModified(), System.currentTimeMillis()), W - 90 + dx(el), H - 100, 34, light, 0xd9ffffff, Paint.Align.RIGHT);
    }

    /** "On this day · 19 December 2025" a year or more ago today, else the date it was added. */
    static String caption(long taken, long now) {
        Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
        a.setTimeInMillis(taken);
        b.setTimeInMillis(now);
        String d = DateFormat.format("d MMMM yyyy", taken).toString();
        boolean thisDay = a.get(Calendar.DAY_OF_MONTH) == b.get(Calendar.DAY_OF_MONTH) && a.get(Calendar.MONTH) == b.get(Calendar.MONTH) && a.get(Calendar.YEAR) < b.get(Calendar.YEAR);
        return thisDay ? "On this day  ·  " + d : d;
    }

    // ---- aurora ------------------------------------------------------------------------------------------------------

    private Bitmap ribbon;
    private final Paint add = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();

    private void aurora(Canvas c, long el) {
        if (ribbon == null) {   // one strip of light, faded at both ends, drawn many times over
            ribbon = Bitmap.createBitmap(1, 128, Bitmap.Config.ARGB_8888);
            for (int y = 0; y < 128; y++) { float f = y / 127f; float al = f < 0.8f ? f / 0.8f : (1 - f) / 0.2f; ribbon.setPixel(0, y, Color.argb(Math.round(al * al * 255), 255, 255, 255)); }
            src.set(0, 0, 1, 128);
            add.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        }
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 70; i++) { float[] s = stars[i]; p.setColor(a(0xffdcebff, 0.08f + 0.2f * s[2])); c.drawCircle(((s[0] % W) + W) % W, (((s[1] % H) + H) % H) * 0.5f, 1.2f, p); }
        int[] cols = {accent, 0xff5a78ff, 0xff78ffc8};
        double tt = motion ? el : 20_000;
        for (int b = 0; b < 3; b++) {
            add.setColorFilter(new android.graphics.PorterDuffColorFilter(cols[b], PorterDuff.Mode.SRC_IN));
            add.setAlpha(46);
            for (float x = 0; x <= W; x += 12) {
                float y = (float) (H * 0.45 + Math.sin(x / 330 + tt / (3000 + b * 900) + b * 2) * 130 + Math.sin(x / 135 - tt / 2400 + b) * 45);
                float h = (float) (210 + 120 * Math.sin(x / 450 + tt / 5000 + b));
                r.set(x, y - h, x + 13, y + 30);
                c.drawBitmap(ribbon, src, r, add);
            }
        }
        add.setColorFilter(null);
        text(c, time(), W - 100 + dx(el), H - 90 + dy(el), 80, light, 0xb3ffffff, Paint.Align.RIGHT);
    }

    // ---- word clock --------------------------------------------------------------------------------------------------

    static final String[] GRID = {"ITLISASAMPM", "ACQUARTERDC", "TWENTYFIVEX", "HALFSTENFTO", "PASTERUNINE", "ONESIXTHREE", "FOURFIVETWO", "EIGHTELEVEN", "SEVENTWELVE", "TENSEOCLOCK"};
    /** Where each word is: {row, first column, length}. */
    private static final int[][] HOURS = {{8, 5, 6}, {5, 0, 3}, {6, 8, 3}, {5, 6, 5}, {6, 0, 4}, {6, 4, 4}, {5, 3, 3}, {8, 0, 5}, {7, 0, 5}, {4, 7, 4}, {9, 0, 3}, {7, 5, 6}};
    private static final int[] IT = {0, 0, 2}, IS = {0, 3, 2}, QUARTER = {1, 2, 7}, TWENTY = {2, 0, 6}, FIVE = {2, 6, 4}, HALF = {3, 0, 4},
            TEN = {3, 5, 3}, TO = {3, 9, 2}, PAST = {4, 0, 4}, OCLOCK = {9, 5, 6};

    /** The lit cells for a time, to the nearest five minutes: "IT IS TWENTY FIVE TO TEN". */
    static boolean[][] lit(int hour, int minute) {
        boolean[][] on = new boolean[GRID.length][11];
        int m5 = Math.round(minute / 5f) * 5;
        int h = hour;
        if (m5 == 60) { m5 = 0; h++; }
        List<int[]> words = new ArrayList<>(List.of(IT, IS));
        if (m5 == 0) words.add(OCLOCK);
        else {
            int m = m5 <= 30 ? m5 : 60 - m5;
            if (m == 5) words.add(FIVE);
            else if (m == 10) words.add(TEN);
            else if (m == 15) words.add(QUARTER);
            else if (m == 20) words.add(TWENTY);
            else if (m == 25) { words.add(TWENTY); words.add(FIVE); }
            else words.add(HALF);
            words.add(m5 <= 30 ? PAST : TO);
            if (m5 > 30) h++;
        }
        words.add(HOURS[((h % 12) + 12) % 12]);
        for (int[] w : words) for (int i = 0; i < w[2]; i++) on[w[0]][w[1] + i] = true;
        return on;
    }

    private static final String[] HI_HOURS = {"बारह", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ", "दस", "ग्यारह"};

    /** The time in Hindi, to five minutes: "नौ बजे", "सवा नौ", "साढ़े नौ", "पौने दस", "नौ बजकर बीस मिनट". */
    static String hindi(int hour, int minute) {
        int m5 = Math.round(minute / 5f) * 5, h = hour;
        if (m5 == 60) { m5 = 0; h++; }
        String now = HI_HOURS[((h % 12) + 12) % 12], nxt = HI_HOURS[(((h + 1) % 12) + 12) % 12];
        int h12 = ((h % 12) + 12) % 12;
        switch (m5) {
            case 0: return now + " बजे";
            case 15: return "सवा " + now;
            case 30: return h12 == 1 ? "डेढ़ बजे" : h12 == 2 ? "ढाई बजे" : "साढ़े " + now;
            case 45: return "पौने " + nxt;
            default:
                String[] mins = {"", "पाँच", "दस", "", "बीस", "पच्चीस", "", "पैंतीस", "चालीस", "", "पचास", "पचपन"};
                return now + " बजकर " + mins[m5 / 5] + " मिनट";
        }
    }

    private void words(Canvas c, long el) {
        Calendar cal = Calendar.getInstance();
        int hh = cal.get(Calendar.HOUR_OF_DAY), mm = cal.get(Calendar.MINUTE);
        if (DenVoice.lang(getContext()).startsWith("hi")) {
            text(c, hindi(hh, mm), W / 2 + dx(el), H / 2 + 40 + dy(el), 140, regular, 0xffffe2a0, Paint.Align.CENTER);
            text(c, time(), W / 2 + dx(el), H / 2 + 150 + dy(el), 40, light, 0x66ffffff, Paint.Align.CENTER);
            return;
        }
        boolean[][] on = lit(hh, mm);
        float cw = 120, ch = 92, x0 = (W - cw * 11) / 2 + dx(el), y0 = (H - ch * 10) / 2 + 66 + dy(el);
        t.setTypeface(regular);
        t.setTextSize(56);
        t.setTextAlign(Paint.Align.CENTER);
        for (int row = 0; row < GRID.length; row++) {
            for (int i = 0; i < 11; i++) {
                if (on[row][i]) { t.setColor(0xffffe2a0); t.setShadowLayer(22, 0, 0, 0xccffc86e); }
                else { t.setColor(0x14ffffff); t.clearShadowLayer(); }
                c.drawText(String.valueOf(GRID[row].charAt(i)), x0 + i * cw + cw / 2, y0 + row * ch, t);
            }
        }
        t.clearShadowLayer();
    }
}
