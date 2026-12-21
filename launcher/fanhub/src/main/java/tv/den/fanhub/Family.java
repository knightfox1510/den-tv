package tv.den.fanhub;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Family-safe: the people marked as children (phone: TV → Family-safe). While one of them is watching, Jarvis won't
 * play or find titles rated for adults (Gemini's search finds the rating), and with reading the screen allowed, a
 * streaming app's page that shows an adult rating goes Back with a word from Jarvis. "How much time is left?" answers
 * from the kids timer.
 */
final class Family {
    private Family() {}

    private static SharedPreferences prefs(Context ctx) { return ctx.getSharedPreferences("family", Context.MODE_PRIVATE); }

    static boolean on(Context ctx) { return prefs(ctx).getBoolean("on", false); }

    static JSONArray kids(Context ctx) {
        try { return new JSONArray(prefs(ctx).getString("kids", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    static JSONObject settings(Context ctx) throws JSONException {
        return new JSONObject().put("on", on(ctx)).put("kids", kids(ctx));
    }

    static void set(Context ctx, JSONObject in) {
        SharedPreferences.Editor e = prefs(ctx).edit();
        if (in.has("on")) e.putBoolean("on", in.optBoolean("on"));
        if (in.optJSONArray("kids") != null) e.putString("kids", in.optJSONArray("kids").toString());
        e.apply();
    }

    /** A child is watching now (family-safe on, and Home's person is marked as one). */
    static boolean kidNow(Context ctx) {
        if (!on(ctx)) return false;
        People.P p = People.who(ctx);
        if (p == null) return false;
        JSONArray k = kids(ctx);
        for (int i = 0; i < k.length(); i++) if (p.id.equals(k.optString(i))) return true;
        return false;
    }

    /** Ratings for adults: India's A and 18+, and the American R, NC-17 and TV-MA. Pure, for tests. */
    static boolean adult(String rating) {
        String r = rating == null ? "" : rating.trim().toUpperCase(Locale.ROOT).replace(" ", "");
        return r.equals("A") || r.equals("(A)") || r.contains("18+") || r.equals("R") || r.equals("NC-17") || r.equals("TV-MA") || r.equals("X");
    }

    /** An adult rating among the words on screen ("18+", "A", "TV-MA"), as a page shows it. Pure, for tests. */
    static boolean adultOnScreen(List<String> words) {
        for (String w : words) {
            String t = w == null ? "" : w.trim();
            if (t.matches("(?i)(A|\\(A\\)|18\\+|TV-MA|NC-17|R|A\\s*18\\+|Adult)") || t.matches("(?i).*\\b(18\\+|TV-MA|NC-17)\\b.*")) return true;
        }
        return false;
    }

    /** "no:..." when a title is rated for adults and a child is watching; "" when it's fine (or unknown). */
    static String check(Context ctx, String title) {
        if (!kidNow(ctx) || title == null || title.isEmpty()) return "";
        String key = Store.geminiKey(ctx);
        if (key.isEmpty()) return "";
        try {
            JSONObject r = WebFind.ask(key, Store.geminiModel(ctx), "Search the web: what is the age rating in India (CBFC or the streaming service's) of \"" + title
                    + "\"? Reply ONLY with JSON {\"rating\": e.g. \"U\", \"UA 13+\", \"A\", \"18+\", \"TV-MA\", or \"\" if unknown}.");
            return adult(r.optString("rating")) ? "no:That one's for grown-ups. Let's find something else." : "";
        } catch (IOException | JSONException | RuntimeException e) { return ""; }
    }

    /** "How much time is left?": the kids timer's minutes today. */
    static String timeLeft(Context ctx) {
        int left = Timers.kidsLeft(ctx);
        if (left < 0) return "say:There's no time limit set today.";
        return "say:" + (left == 0 ? "That's all the time for today." : left + (left == 1 ? " minute" : " minutes") + " left today.");
    }
}
