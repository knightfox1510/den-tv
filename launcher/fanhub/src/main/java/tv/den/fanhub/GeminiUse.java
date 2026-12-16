package tv.den.fanhub;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * How much Gemini was asked today (commands, lines, looks, speech), and when today's free limit ran out, for the
 * Command Centre and the phone's Keys. Counts only; nothing of what was asked is kept.
 */
final class GeminiUse {
    private static volatile Context app;

    private GeminiUse() {}

    /** Any of the Fan Hub's entry points hands its context over once. */
    static void init(Context ctx) { if (app == null && ctx != null) app = ctx.getApplicationContext(); }

    private static SharedPreferences prefs() { return app.getSharedPreferences("gemini_use", Context.MODE_PRIVATE); }
    private static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()); }

    /** One request: kind is "text" or "speech"; limited when Gemini said the day's limit is used up (HTTP 429). */
    static synchronized void add(String kind, boolean limited) {
        if (app == null) return;
        SharedPreferences p = prefs();
        SharedPreferences.Editor e = p.edit();
        if (!today().equals(p.getString("day", ""))) e.clear().putString("day", today());
        e.putInt(kind, (today().equals(p.getString("day", "")) ? p.getInt(kind, 0) : 0) + 1);
        if (limited) e.putLong("limited_at", System.currentTimeMillis());
        e.apply();
    }

    /** "12 today (3 speech)", and when the limit was hit, or "" when unused. */
    static String summary() {
        if (app == null) return "";
        SharedPreferences p = prefs();
        if (!today().equals(p.getString("day", ""))) return "";
        int text = p.getInt("text", 0), speech = p.getInt("speech", 0);
        if (text + speech == 0) return "";
        long lim = p.getLong("limited_at", 0);
        return (text + speech) + " today" + (speech > 0 ? " (" + speech + " speech)" : "")
                + (lim > 0 ? " · limit reached " + new SimpleDateFormat("h:mm a", Locale.ENGLISH).format(new Date(lim)) : "");
    }
}
