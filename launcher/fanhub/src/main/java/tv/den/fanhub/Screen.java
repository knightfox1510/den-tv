package tv.den.fanhub;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Base64;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Jarvis and the screen. Two ways to know what's on it: the words an app gives screen readers (read through the
 * den-tv helper, instantly, offline), and a picture of the screen for Gemini (Android 11 and later; apps playing
 * protected video come out black). Off until switched on (phone: Remote → Voice assistant → The screen), except the
 * screen check, which runs only when asked from the phone and shows what each way gets in the app in front.
 * Nothing seen is kept; a picture goes to Gemini only with "Pictures to Gemini" on.
 */
final class Screen {
    private static final String PREFS = "screen";

    /** One thing on screen: its words, whether it can be picked, whether it's selected now, and where it is. */
    static final class Item {
        final String text;
        final boolean pickable, focused;
        final Rect bounds;
        final AccessibilityNodeInfo node;
        Item(String text, boolean pickable, boolean focused, Rect bounds, AccessibilityNodeInfo node) {
            this.text = text; this.pickable = pickable; this.focused = focused; this.bounds = bounds; this.node = node;
        }
    }

    private Screen() {}

    private static SharedPreferences prefs(Context ctx) { return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** Jarvis may read the screen for commands ("select Stranger Things", "play the second one", "what's on screen"). */
    static boolean allowed(Context ctx) { return prefs(ctx).getBoolean("read", false); }

    /** A picture of the screen may go to Gemini when an app gives screen readers too little. */
    static boolean pictures(Context ctx) { return prefs(ctx).getBoolean("pictures", false); }

    static JSONObject settings(Context ctx) throws JSONException {
        return new JSONObject().put("read", allowed(ctx)).put("pictures", pictures(ctx)).put("auto_skip", autoSkip(ctx)).put("helper", Helper.on());
    }

    static void set(Context ctx, JSONObject in) {
        SharedPreferences.Editor e = prefs(ctx).edit();
        if (in.has("read")) e.putBoolean("read", in.optBoolean("read"));
        if (in.has("pictures")) e.putBoolean("pictures", in.optBoolean("pictures"));
        if (in.has("auto_skip")) e.putBoolean("auto_skip", in.optBoolean("auto_skip"));
        e.apply();
    }

    // ---- the screen check ------------------------------------------------------------------------------------------

    /**
     * What Jarvis can get from the app in front, both ways: {app, label, items (the words, up to 60), readable,
     * pickable, picture: "works" | "black" (the app blocks it) | "unsupported" | "failed", thumb (a small JPEG, data
     * URL, shown on the phone only), verdict}.
     */
    static JSONObject check(Context ctx) throws JSONException {
        JSONObject out = new JSONObject().put("ok", true).put("helper", Helper.on());
        if (!Helper.on()) return out.put("verdict", "Switch on the den-tv helper first (TV: Settings → Accessibility → den-tv helper).");
        String pkg = Helper.front() == null ? "" : Helper.front();
        out.put("app", pkg).put("label", label(ctx, pkg));
        List<Item> items = Helper.items();
        JSONArray words = new JSONArray();
        int pickable = 0;
        for (Item i : items) {
            if (i.pickable) pickable++;
            if (words.length() < 60) words.put(new JSONObject().put("text", cut(i.text, 80)).put("pick", i.pickable).put("focused", i.focused));
        }
        out.put("items", words).put("readable", items.size()).put("pickable", pickable);
        String picture;
        Bitmap shot = Helper.screenshot(3000);
        if (android.os.Build.VERSION.SDK_INT < 30) picture = "unsupported";
        else if (shot == null) picture = "failed";
        else {
            picture = blank(shot) ? "black" : "works";
            Bitmap small = Bitmap.createScaledBitmap(shot, 480, Math.max(1, 480 * shot.getHeight() / Math.max(1, shot.getWidth())), true);
            out.put("thumb", "data:image/jpeg;base64," + Base64.encodeToString(jpeg(small, 60), Base64.NO_WRAP));
            small.recycle();
            shot.recycle();
        }
        out.put("picture", picture);
        out.put("verdict", verdict(items.size(), pickable, picture));
        return out;
    }

    /** In words: how well Jarvis can work with this app. */
    static String verdict(int readable, int pickable, String picture) {
        String words = readable >= 8 && pickable >= 3 ? "Good: this app tells Jarvis what's on screen, so \"select …\" and \"play the second one\" will work here."
                : readable > 0 ? "Some: this app tells Jarvis a little (" + readable + " things). Picking by name may work, rows may not."
                : "None: this app draws its own screen and tells Jarvis nothing.";
        String pic = picture.equals("works") ? " A picture of the screen works, so with Pictures to Gemini on, Gemini can read it."
                : picture.equals("black") ? " A picture comes out black here: the app protects its screen."
                : picture.equals("unsupported") ? " This Android is too old for pictures of the screen." : " A picture of the screen didn't work just now.";
        return words + pic;
    }

    /** Mostly black: the app protects its screen (or nothing is showing). */
    static boolean blank(Bitmap b) {
        int dark = 0, n = 0;
        for (int y = 0; y < b.getHeight(); y += Math.max(1, b.getHeight() / 24)) {
            for (int x = 0; x < b.getWidth(); x += Math.max(1, b.getWidth() / 40)) {
                int c = b.getPixel(x, y);
                int lum = ((c >> 16) & 0xff) + ((c >> 8) & 0xff) + (c & 0xff);
                if (lum < 24) dark++;
                n++;
            }
        }
        return n > 0 && dark > n * 0.97;
    }

    static byte[] jpeg(Bitmap b, int quality) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, quality, o);
        return o.toByteArray();
    }

    // ---- finding and picking things ---------------------------------------------------------------------------------

    /** How well an item's words match what was said: 0 none, up to 100 exact. Pure, for tests. */
    static int score(String said, String words) {
        String a = Tmdb.simple(said), b = Tmdb.simple(words);
        if (a.isEmpty() || b.isEmpty()) return 0;
        if (a.equals(b)) return 100;
        if (b.startsWith(a)) return 85;
        if (b.contains(a)) return 70;
        if (a.contains(b) && b.length() >= 4) return 55;
        String[] w = a.split(" ");
        int hit = 0;
        for (String x : w) if (x.length() > 2 && (" " + b + " ").contains(" " + x + " ")) hit++;
        return w.length == 0 ? 0 : Math.round(45f * hit / w.length);
    }

    /** The item that best matches what was said (pickable ones first), or null. */
    static Item best(List<Item> items, String said) {
        Item best = null;
        int top = 39;
        for (Item i : items) {
            int s = score(said, i.text) + (i.pickable ? 5 : 0);
            if (s > top) { top = s; best = i; }
        }
        return best;
    }

    /** "the second one" as 2, "the last one" as -1; 0 when it isn't an ordinal. */
    static int ordinal(String s) {
        String t = s == null ? "" : s.toLowerCase(Locale.ROOT);
        String[][] w = {{"first", "1"}, {"second", "2"}, {"third", "3"}, {"fourth", "4"}, {"fifth", "5"}, {"sixth", "6"}, {"last", "-1"},
                {"pehla", "1"}, {"pehli", "1"}, {"dusra", "2"}, {"doosra", "2"}, {"dusri", "2"}, {"teesra", "3"}, {"tisra", "3"}};
        for (String[] x : w) if (t.matches(".*\\b" + x[0] + "\\b.*")) return Integer.parseInt(x[1]);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(?:number |no\\.? )?(\\d)(?:st|nd|rd|th)?\\b").matcher(t);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /** The nth thing in the row that's selected now (or the first row of things that can be picked). */
    static Item nth(List<Item> items, int n) {
        List<Item> pick = new ArrayList<>();
        for (Item i : items) if (i.pickable && i.bounds.width() > 40 && i.bounds.height() > 40) pick.add(i);
        if (pick.isEmpty()) return null;
        Item anchor = null;
        for (Item i : pick) if (i.focused) { anchor = i; break; }
        if (anchor == null) anchor = pick.get(0);
        List<Item> row = new ArrayList<>();
        for (Item i : pick) if (Math.abs(i.bounds.centerY() - anchor.bounds.centerY()) < anchor.bounds.height() / 2) row.add(i);
        row.sort((x, y) -> Integer.compare(x.bounds.left, y.bounds.left));
        // One thing per spot: an app can name a tile and its picture separately.
        List<Item> spots = new ArrayList<>();
        for (Item i : row) if (spots.isEmpty() || i.bounds.left >= spots.get(spots.size() - 1).bounds.right - 10) spots.add(i);
        if (spots.isEmpty()) return null;
        int k = n < 0 ? spots.size() - 1 : n - 1;
        return k >= 0 && k < spots.size() ? spots.get(k) : null;
    }

    /** "select Stranger Things", "play the second one": finds it on screen and picks it, waiting up to waitMs for it. */
    static String select(Context ctx, String what, long waitMs) {
        if (!Helper.on()) return "no:Switch on the den-tv helper on the TV first.";
        if (!allowed(ctx)) return "no:Let me read the screen first: on the phone, Remote, Voice assistant, The screen.";
        long until = SystemClock.uptimeMillis() + waitMs;
        int n = ordinal(what);
        do {
            List<Item> items = Helper.items();
            Item it = n != 0 ? nth(items, n) : best(items, what);
            if (it != null && Helper.pick(it.node)) return n != 0 ? "" : "say:" + cut(it.text, 60) + ".";
            SystemClock.sleep(500);
        } while (SystemClock.uptimeMillis() < until);
        return "no:I can't see " + what + " on the screen" + (pictures(ctx) ? "." : ". This app may not say what's on it.");
    }

    /** "what's on screen?": the words, or (pictures allowed, little to read) Gemini's look at a picture. */
    static String describe(Context ctx) {
        if (!Helper.on()) return "no:Switch on the den-tv helper on the TV first.";
        if (!allowed(ctx)) return "no:Let me read the screen first: on the phone, Remote, Voice assistant, The screen.";
        List<Item> items = Helper.items();
        List<String> seen = new ArrayList<>();
        String focused = "";
        for (Item i : items) {
            if (i.focused && focused.isEmpty() && i.text.length() < 60) focused = i.text;
            if (i.text.length() >= 2 && i.text.length() < 40 && !seen.contains(i.text) && seen.size() < 8) seen.add(i.text);
        }
        if (seen.size() >= 3) return "say:" + (focused.isEmpty() ? "" : focused + " is selected. ") + "I can see " + String.join(", ", seen) + ".";
        String key = Store.geminiKey(ctx);
        if (pictures(ctx) && !key.isEmpty()) {
            Bitmap shot = Helper.screenshot(3000);
            if (shot != null && !blank(shot)) {
                Bitmap small = Bitmap.createScaledBitmap(shot, 960, Math.max(1, 960 * shot.getHeight() / Math.max(1, shot.getWidth())), true);
                byte[] jpg = jpeg(small, 70);
                small.recycle();
                shot.recycle();
                try { return "say:" + look(key, jpg); } catch (IOException | JSONException e) { return "no:Gemini didn't answer: " + e.getMessage(); }
            }
            return "no:This app hides its screen, even from a picture.";
        }
        return seen.isEmpty() ? "no:This app doesn't say what's on its screen." : "say:I can see " + String.join(", ", seen) + ".";
    }

    /** Gemini's short description of a picture of the TV screen. */
    static String look(String key, byte[] jpg) throws IOException, JSONException {
        JSONObject body = new JSONObject().put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray()
                        .put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(jpg, Base64.NO_WRAP))))
                        .put(new JSONObject().put("text", "This is a TV screen. In one or two short spoken sentences, say what's on it: the app, what's selected, "
                                + "and the titles a viewer could pick. No preamble.")))))
                .put("generationConfig", new JSONObject().put("maxOutputTokens", 120).put("thinkingConfig", new JSONObject().put("thinkingBudget", 0)));
        JSONObject r = Gemini.post("https://generativelanguage.googleapis.com/v1beta/models/" + Jarvis.FAST[1] + ":generateContent", body.toString(), key, 20_000);
        return cut(WebFind.text(r).trim(), 300);
    }

    // ---- the selected thing, and buttons by name ---------------------------------------------------------------------

    /** The words of what's selected now ("" when nothing, or the app doesn't say). */
    static String focusedText() {
        List<Item> items = Helper.items();
        Item f = null;
        for (Item i : items) if (i.focused) { f = i; break; }
        if (f == null) return "";
        // A selected tile often has no words of its own: the words inside its box.
        if (f.text.length() >= 2) return f.text;
        for (Item i : items) if (f.bounds.contains(i.bounds) && i.text.length() >= 2) return i.text;
        return "";
    }

    /** A title from a tile's words: "Stranger Things, Season 4, 2022" as "Stranger Things". Pure, for tests. */
    static String title(String words) {
        String w = words == null ? "" : words.trim();
        w = w.split("\\s*[,|•·\\n]\\s*")[0];
        w = w.replaceAll("(?i)\\s*[-:]\\s*(season|series|episode|ep\\.?|s\\d+|part)\\b.*$", "");
        w = w.replaceAll("(?i)\\b(watch now|play|resume|new episode|new season|top 10|trailer)\\b", "").trim();
        return w;
    }

    /** Picks the first button found among these names, in this order; the name picked, or null. Waits up to waitMs. */
    static String pickAny(List<String> names, long waitMs) {
        long until = SystemClock.uptimeMillis() + waitMs;
        do {
            List<Item> items = Helper.items();
            for (String want : names) {
                String w = Tmdb.simple(want);
                for (Item i : items) {
                    String t = Tmdb.simple(i.text);
                    if (!t.isEmpty() && (t.equals(w) || t.startsWith(w + " ")) && Helper.pick(i.node)) return want;
                }
            }
            SystemClock.sleep(400);
        } while (SystemClock.uptimeMillis() < until);
        return null;
    }

    private static String needs(Context ctx) {
        if (!Helper.on()) return "no:Switch on the den-tv helper on the TV first.";
        if (!allowed(ctx)) return "no:Let me read the screen first: on the phone, Remote, Voice assistant, The screen.";
        return null;
    }

    static final List<String> SKIPS = List.of("Skip intro", "Skip recap", "Skip ad", "Skip ads", "Skip credits", "Skip opening", "Skip", "Next episode", "Next Episode");

    /** "skip" / "skip intro": presses the player's own Skip button, when it shows one. */
    static String skip(Context ctx, String what) {
        String n = needs(ctx);
        if (n != null) return n;
        List<String> order = new ArrayList<>();
        if (what != null && !what.isEmpty()) for (String s : SKIPS) if (Tmdb.simple(s).contains(Tmdb.simple(what))) order.add(s);
        order.addAll(SKIPS);
        String got = pickAny(order, 1500);
        return got == null ? "no:I don't see a Skip button right now." : "";
    }

    /**
     * Subtitles and audio: opens the player's language menu and picks the language (or Off). Players differ; this
     * works where the player names its menu and its choices.
     */
    static String subtitles(Context ctx, String kind, String lang, boolean on) {
        String n = needs(ctx);
        if (n != null) return n;
        String menu = pickAny(List.of("Audio & Subtitles", "Audio and subtitles", "Audio & subtitles", "Subtitles", "Captions", "Subtitles/CC", "CC", "Languages", "Language", "Audio"), 1500);
        if (menu == null) return "no:I can't find the player's subtitles menu. Press OK once to bring up the player, then ask again.";
        SystemClock.sleep(900);
        String want = !on ? "Off" : lang == null || lang.isEmpty() ? "English" : Character.toUpperCase(lang.charAt(0)) + lang.substring(1);
        List<String> names = new ArrayList<>(List.of(want));
        if (!on) names.addAll(List.of("None", "Subtitles off", "Captions off"));
        else if ("subtitles".equals(kind)) { names.add(want + " [CC]"); names.add(want + " (CC)"); names.add(want + " subtitles"); }
        String got = pickAny(names, 2500);
        if (got == null) return "no:I opened the menu, but I don't see " + want + " in it.";
        return "say:" + ("audio".equals(kind) ? want + " audio." : on ? want + " subtitles on." : "Subtitles off.");
    }

    /** "continue The Bear": plays it, then presses Resume (or Continue, or Play) on its page. */
    static String resume(Context ctx, String q, boolean hindi) throws JSONException {
        String r = play(ctx, q, hindi);
        if (r.startsWith("no:") || !allowed(ctx) || !Helper.on()) return r;
        new Thread(() -> {
            SystemClock.sleep(3500);   // the title's page opens
            String got = pickAny(List.of("Resume", "Continue watching", "Continue Watching", "Continue", "Resume episode", "Play", "Watch now", "Watch Now"), 7000);
            if (got != null) Jarvis.done(ctx, "✓ " + got + " · " + q);
        }).start();
        return r;
    }

    /** "what's this?": what the selected title is, who's in it, and whether it's worth it, from Gemini's search. */
    static String about(Context ctx) {
        String n = needs(ctx);
        if (n != null) return n;
        String t = title(focusedText());
        if (t.isEmpty()) return "no:I can't tell what's selected here. Move onto a title and ask again.";
        String key = Store.geminiKey(ctx);
        if (key.isEmpty()) return "say:That's " + t + ". Add a Gemini key and I'll tell you more about it.";
        try {
            JSONObject r = WebFind.ask(key, Store.geminiModel(ctx), "Search the web, then tell a TV viewer in India about \"" + t + "\" (the film or show selected on their TV"
                    + (Helper.front() == null ? "" : ", in " + label(ctx, Helper.front())) + "). Reply ONLY with JSON {\"say\": at most 3 short spoken sentences: what it is, "
                    + "two of its stars, and how it's rated (IMDb or Rotten Tomatoes); no spoilers}.");
            String say = r.optString("say").trim();
            Memory.found(ctx, new JSONObject().put("title", t).put("type", "web").put("id", Math.abs((long) t.toLowerCase(Locale.ROOT).hashCode())).put("services", new JSONArray()));
            return say.isEmpty() ? "say:That's " + t + "." : "say:" + cut(say, 400);
        } catch (IOException | JSONException e) {
            return "say:That's " + t + ".";
        }
    }

    /** "remember this": the selected title, for My list. */
    static String selectedTitle(Context ctx) { return allowed(ctx) && Helper.on() ? title(focusedText()) : ""; }

    /** The words on screen a viewer could pick (titles, rows), for suggestions: up to n, short ones. */
    static List<String> titles(int n) {
        List<String> out = new ArrayList<>();
        for (Item i : Helper.items()) {
            String t = title(i.text);
            if (!i.pickable || t.length() < 2 || t.length() > 50 || out.contains(t)) continue;
            out.add(t);
            if (out.size() >= n) break;
        }
        return out;
    }

    // ---- about what's playing ---------------------------------------------------------------------------------------

    /** The words on screen, for Gemini to make sense of (up to 50, short ones). */
    static String words() {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (Item i : Helper.items()) {
            if (i.text.length() < 2 || i.text.length() > 90) continue;
            b.append(i.text.replace('\n', ' ')).append(" | ");
            if (++n >= 50) break;
        }
        return b.toString();
    }

    /** One searched question about what's on screen ("who's in this", "what song is this"), with a picture when words are few. */
    private static String askAbout(Context ctx, String question) {
        String n = needs(ctx);
        if (n != null) return n;
        String key = Store.geminiKey(ctx);
        if (key.isEmpty()) return "no:That needs a Gemini key.";
        String w = words();
        String app = Helper.front() == null ? "" : label(ctx, Helper.front());
        try {
            if (w.length() < 40 && pictures(ctx)) {   // the app says little: a picture instead
                Bitmap shot = Helper.screenshot(3000);
                if (shot != null && !blank(shot)) {
                    Bitmap small = Bitmap.createScaledBitmap(shot, 960, Math.max(1, 960 * shot.getHeight() / Math.max(1, shot.getWidth())), true);
                    byte[] jpg = jpeg(small, 70);
                    small.recycle();
                    shot.recycle();
                    JSONObject body = new JSONObject().put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray()
                                    .put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(jpg, Base64.NO_WRAP))))
                                    .put(new JSONObject().put("text", "This is a TV screen in " + app + ". " + question + " Answer in one or two short spoken sentences; "
                                            + "if you can't tell, say so. Don't identify people from their faces; use any names or titles shown.")))))
                            .put("generationConfig", new JSONObject().put("maxOutputTokens", 160).put("thinkingConfig", new JSONObject().put("thinkingBudget", 0)));
                    return "say:" + cut(WebFind.text(Gemini.post("https://generativelanguage.googleapis.com/v1beta/models/" + Jarvis.FAST[1] + ":generateContent",
                            body.toString(), key, 20_000)).trim(), 320);
                }
            }
            if (w.isEmpty()) return "no:This app doesn't say what's on its screen.";
            JSONObject r = WebFind.ask(key, Store.geminiModel(ctx), "These are the words on a TV screen in " + app + " (a player or a title's page): " + w
                    + "\nWork out what's being watched, search the web, then answer: " + question
                    + " Reply ONLY with JSON {\"say\": one or two short spoken sentences, or say you can't tell}.");
            String say = r.optString("say").trim();
            return say.isEmpty() ? "no:I can't tell from the screen." : "say:" + cut(say, 320);
        } catch (IOException | JSONException e) { return "no:I couldn't look that up: " + e.getMessage(); }
    }

    /** "Who's that?", "who's in this?": the main cast and who they play. */
    static String cast(Context ctx) { return askAbout(ctx, "Who's in it? Name the main cast and who they play."); }

    /** "What song is this?": its name and singer, from the player's words (YouTube shows them) or a picture. */
    static String song(Context ctx) { return askAbout(ctx, "What song is this? Give its name and the singer or band."); }

    /** "What did he just say?": back ten seconds with subtitles on, then subtitles off again. */
    static String replay(Context ctx) throws JSONException {
        Jarvis.run(ctx, new JSONObject().put("do", "seek").put("dir", "back").put("seconds", 10), false);
        if (!allowed(ctx) || !Helper.on()) return "say:Back ten seconds.";
        new Thread(() -> {
            String on = subtitles(ctx, "subtitles", "english", true);
            if (on.startsWith("no:")) return;
            SystemClock.sleep(16_000);
            subtitles(ctx, "subtitles", "", false);
        }).start();
        return "say:Back ten seconds, with subtitles.";
    }

    // ---- sign-in codes ----------------------------------------------------------------------------------------------

    /** Where each app's TV sign-in code is typed, when the screen doesn't say. */
    static String signInLink(String pkg) {
        String a = app(pkg);
        if ("netflix".equals(a)) return "https://www.netflix.com/tv8";
        if ("youtube".equals(a)) return "https://www.youtube.com/activate";
        if ("prime".equals(a)) return "https://www.primevideo.com/mytv";
        if ("hotstar".equals(a)) return "https://www.hotstar.com/in/activate";
        if ("spotify".equals(a)) return "https://www.spotify.com/pair";
        return "";
    }

    /** A sign-in code among the words on screen ("ABCD-EFGH", "XK7 9QP", "48213075"), or "". Pure, for tests. */
    static String code(List<String> words) {
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("\\b([A-Z0-9]{3,5}[- ][A-Z0-9]{3,5}([- ][A-Z0-9]{3,5})?|[A-Z0-9]{6,10})\\b");
        for (String w : words) {
            java.util.regex.Matcher m = p.matcher(w == null ? "" : w.trim());
            while (m.find()) {
                String c = m.group(1);
                boolean digits = c.matches(".*\\d.*"), letters = c.matches(".*[A-Z].*");
                if (c.replaceAll("[- ]", "").length() >= 6 && (digits || letters && c.contains("-")) && !c.matches("\\d{1,2}[- ]\\d{1,2}.*")) return c;
            }
        }
        return "";
    }

    /** A web address on screen ("netflix.com/tv8"), or "". */
    static String link(List<String> words) {
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("((https?://)?([a-z0-9-]+\\.)+(com|tv|in|net|org)(/[A-Za-z0-9/_-]*)?)");
        for (String w : words) {
            java.util.regex.Matcher m = p.matcher(w == null ? "" : w.toLowerCase(Locale.ROOT));
            if (m.find()) return m.group(1).startsWith("http") ? m.group(1) : "https://" + m.group(1);
        }
        return "";
    }

    /** "help me sign in": the code and where to type it, said and sent to the phone (as {say, link, code}). */
    static JSONObject signIn(Context ctx) throws JSONException {
        JSONObject out = new JSONObject();
        String n = needs(ctx);
        if (n != null) return out.put("no", n.substring(3));
        List<String> words = new ArrayList<>();
        for (Item i : Helper.items()) words.add(i.text);
        String code = code(words), link = link(words);
        if (link.isEmpty()) link = signInLink(Helper.front());
        if (code.isEmpty() && pictures(ctx) && !Store.geminiKey(ctx).isEmpty()) {
            Bitmap shot = Helper.screenshot(3000);
            if (shot != null && !blank(shot)) {
                try {
                    JSONObject body = new JSONObject().put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray()
                                    .put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(jpeg(shot, 80), Base64.NO_WRAP))))
                                    .put(new JSONObject().put("text", "This TV screen shows a sign-in code. Reply ONLY with JSON {\"code\": the code exactly as shown, \"link\": the web address to enter it at, or \"\"}.")))))
                            .put("generationConfig", new JSONObject().put("responseMimeType", "application/json").put("thinkingConfig", new JSONObject().put("thinkingBudget", 0)));
                    JSONObject r = WebFind.object(WebFind.text(Gemini.post("https://generativelanguage.googleapis.com/v1beta/models/" + Jarvis.FAST[1] + ":generateContent",
                            body.toString(), Store.geminiKey(ctx), 20_000)));
                    code = r.optString("code").trim();
                    if (!r.optString("link").isEmpty()) link = r.optString("link").startsWith("http") ? r.optString("link") : "https://" + r.optString("link");
                } catch (IOException | JSONException ignored) { }
                shot.recycle();
            }
        }
        if (code.isEmpty()) return out.put("no", "I don't see a sign-in code on the screen.").put("link", link);
        String spoken = code.replaceAll("[- ]", " ").replace("", " ").replaceAll("\\s+", " ").trim();
        return out.put("say", "The code is " + spoken + "." + (link.isEmpty() ? "" : " It's on your phone, with the link.")).put("code", code).put("link", link);
    }

    // ---- skipping by itself ------------------------------------------------------------------------------------------

    private static android.os.Handler skipper;
    private static long skippedAt, guardedAt;

    /** "Skip intros for me": while a video app is in front, presses Skip intro / Skip recap / Skip ad when it shows. */
    static boolean autoSkip(Context ctx) { return prefs(ctx).getBoolean("auto_skip", false); }

    static synchronized void startAutoSkip(Context ctx) {
        if (skipper != null) return;
        android.os.HandlerThread th = new android.os.HandlerThread("den-skip");
        th.start();
        skipper = new android.os.Handler(th.getLooper());
        Context app = ctx.getApplicationContext();
        skipper.post(new Runnable() {
            @Override public void run() {
                long wait = 15_000;
                try {
                    android.os.PowerManager pm = (android.os.PowerManager) app.getSystemService(Context.POWER_SERVICE);
                    boolean kid = Family.kidNow(app);
                    if ((autoSkip(app) || kid) && allowed(app) && Helper.on() && pm != null && pm.isInteractive() && app(Helper.front()) != null) {
                        wait = 2500;   // a video app in front: look every couple of seconds
                        if (kid && SystemClock.uptimeMillis() - guardedAt > 15_000) {   // a child on a page rated for adults: back out
                            List<String> words = new ArrayList<>();
                            for (Item i : Helper.items()) words.add(i.text);
                            if (Family.adultOnScreen(words)) { guardedAt = SystemClock.uptimeMillis(); Helper.back(); Jarvis.alert(app, "That one's for grown-ups. Let's find something else."); }
                        }
                        if (autoSkip(app) && SystemClock.uptimeMillis() - skippedAt > 20_000) {
                            String got = pickAny(List.of("Skip intro", "Skip Intro", "Skip recap", "Skip Recap", "Skip ad", "Skip Ad", "Skip ads", "Skip Ads"), 0);
                            if (got != null) { skippedAt = SystemClock.uptimeMillis(); Jarvis.done(app, "✓ " + got); }
                        }
                    }
                } catch (RuntimeException ignored) { }
                skipper.postDelayed(this, wait);
            }
        });
    }

    // ---- play a title in the app that's open ------------------------------------------------------------------------

    /** The streaming app a package is, for its own search: "netflix", "prime", "youtube", "hotstar", "spotify", or null. */
    static String app(String pkg) {
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        if (p.contains("netflix")) return "netflix";
        if (p.contains("amazonvideo") || p.contains("primevideo")) return "prime";
        if (p.contains("youtube") && !p.contains("music")) return "youtube";
        if (p.contains("hotstar") || p.contains("jiocinema")) return "hotstar";
        if (p.contains("spotify")) return "spotify";
        return null;
    }

    /**
     * "play Stranger Things": in Netflix, its title page straight away when Gemini can find it; in any app, that
     * app's own search, and then (reading the screen allowed) the matching result picked. Outside an app: where it
     * streams, opened there.
     */
    static String play(Context ctx, String q, boolean hindi) throws JSONException {
        String grownUps = Family.check(ctx, q);   // a child watching: not a title rated for adults
        if (!grownUps.isEmpty()) return grownUps;
        String front = Helper.front() == null ? "" : Helper.front();
        String where = app(front);
        if (where == null) {
            String found = Jarvis.find(ctx, q, hindi);   // where it streams: the panel, a button per app
            return found;
        }
        String label = label(ctx, front);
        if (where.equals("netflix") && !Store.geminiKey(ctx).isEmpty()) {
            String url = netflixUrl(Store.geminiKey(ctx), Store.geminiModel(ctx), q);
            if (url != null) {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(front).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (ctx.getPackageManager().resolveActivity(i, 0) != null && Timers.open(ctx, i)) return "say:" + (hindi ? q + " खोल रहा हूँ।" : "Opening " + q + ".");
            }
        }
        String r = Jarvis.run(ctx, new JSONObject().put("do", "search").put("q", q).put("where", where), hindi);
        if (r.startsWith("no:")) return r;
        if (allowed(ctx) && Helper.on()) {
            new Thread(() -> {
                SystemClock.sleep(2500);   // the results load
                String picked = select(ctx, q, 6000);
                if (!picked.startsWith("no:")) Jarvis.done(ctx, "✓ " + q);
            }).start();
            return "say:" + (hindi ? label + " में " + q + " ढूँढ रहा हूँ।" : "Finding " + q + " in " + label + ".");
        }
        return "say:" + (hindi ? label + " में " + q + " खोजा। OK से चुनिए।" : "Here's " + q + " in " + label + ". Pick it with OK.");
    }

    /** A title's Netflix page, found by Gemini's Google search, or null. */
    static String netflixUrl(String key, String model, String q) {
        try {
            JSONObject r = WebFind.ask(key, model, "Search the web for the Netflix India page of the film or show \"" + q + "\". "
                    + "Reply ONLY with JSON {\"url\": \"https://www.netflix.com/title/<digits>\" or \"\"}.");
            String url = r.optString("url");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("netflix\\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?title/(\\d{5,12})").matcher(url);
            return m.find() ? "https://www.netflix.com/title/" + m.group(1) : null;
        } catch (IOException | JSONException | RuntimeException e) { return null; }
    }

    private static String label(Context ctx, String pkg) {
        try { return String.valueOf(ctx.getPackageManager().getApplicationInfo(pkg, 0).loadLabel(ctx.getPackageManager())); }
        catch (PackageManager.NameNotFoundException | RuntimeException e) { return pkg.isEmpty() ? "the app" : pkg; }
    }

    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 1) + "…"; }
}
