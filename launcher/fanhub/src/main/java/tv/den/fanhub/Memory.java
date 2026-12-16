package tv.den.fanhub;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Jarvis's short-term memory: the last command and the last thing said (for "again" and "say that again"), and what
 * was watched each day for a week, by app and by part of the day (for "what did I watch last night?" and for
 * suggestions), for each person (who's watching on Home; a guest's watching is nobody's). Kept on the TV only.
 */
final class Memory {
    private static final String PREFS = "jarvis_memory";

    private Memory() {}

    private static SharedPreferences prefs(Context ctx) { return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static void command(Context ctx, String text) { prefs(ctx).edit().putString("last_command", text).apply(); }
    static String lastCommand(Context ctx) { return prefs(ctx).getString("last_command", ""); }
    static void said(Context ctx, String text) { if (text != null && !text.isEmpty()) prefs(ctx).edit().putString("last_said", text).apply(); }
    static String lastSaid(Context ctx) { return prefs(ctx).getString("last_said", ""); }

    /** The last title found ("add this to my list"): the TMDB hit as JSON, or "". */
    static void found(Context ctx, JSONObject hit) { prefs(ctx).edit().putString("last_found", hit.toString()).putLong("last_found_at", System.currentTimeMillis()).apply(); }
    static JSONObject lastFound(Context ctx) {
        if (System.currentTimeMillis() - prefs(ctx).getLong("last_found_at", 0) > 3 * 3600_000L) return null;
        try { return new JSONObject(prefs(ctx).getString("last_found", "")); } catch (JSONException e) { return null; }
    }

    static String day(long ms) { return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(ms)); }

    /** "night" (from 6 pm), "afternoon" or "morning". */
    static String part(int hour) { return hour >= 18 || hour < 4 ? "night" : hour >= 12 ? "afternoon" : "morning"; }

    /** Every half minute while an app is in front: half a minute more for it, today, in this part of the day. */
    static void tick(Context ctx, String pkg, long now) { tick(ctx, pkg, now, ""); }

    /** person: whose habit it is ("" for nobody in particular). */
    static synchronized void tick(Context ctx, String pkg, long now, String person) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(HomeSetup.LAUNCHER) || pkg.equals(HomeSetup.FANHUB)) return;
        try {
            JSONObject all = new JSONObject(prefs(ctx).getString("watched", "{}"));
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(now);
            String key = day(now) + "|" + part(c.get(java.util.Calendar.HOUR_OF_DAY)) + (person == null || person.isEmpty() ? "" : "|" + person);
            JSONObject d = all.optJSONObject(key) == null ? new JSONObject() : all.getJSONObject(key);
            d.put(pkg, d.optDouble(pkg, 0) + 0.5);
            all.put(key, d);
            String cut = day(now - 8 * 86_400_000L);   // a week, then forgotten
            List<String> old = new ArrayList<>();
            for (Iterator<String> it = all.keys(); it.hasNext(); ) { String k = it.next(); if (k.compareTo(cut) < 0) old.add(k); }
            for (String k : old) all.remove(k);
            prefs(ctx).edit().putString("watched", all.toString()).apply();
        } catch (JSONException ignored) { }
    }

    /** Minutes per app for a day ("yyyy-MM-dd") and part ("" for the whole day), most first: {pkg, minutes}. */
    static List<Object[]> watched(Context ctx, String day, String part) { return watched(ctx, day, part, ""); }

    /** As above, for one person ("" for everyone). */
    static List<Object[]> watched(Context ctx, String day, String part, String person) {
        List<Object[]> out = new ArrayList<>();
        try {
            JSONObject all = new JSONObject(prefs(ctx).getString("watched", "{}"));
            JSONObject sum = new JSONObject();
            for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                String k = it.next();
                String[] kp = k.split("\\|");
                if (kp.length < 2 || !kp[0].equals(day) || !part.isEmpty() && !kp[1].equals(part)) continue;
                if (person != null && !person.isEmpty() && !(kp.length > 2 && kp[2].equals(person))) continue;
                JSONObject d = all.getJSONObject(k);
                for (Iterator<String> p = d.keys(); p.hasNext(); ) { String pkg = p.next(); sum.put(pkg, sum.optDouble(pkg, 0) + d.optDouble(pkg)); }
            }
            for (Iterator<String> p = sum.keys(); p.hasNext(); ) { String pkg = p.next(); out.add(new Object[]{pkg, (int) Math.round(sum.optDouble(pkg))}); }
        } catch (JSONException ignored) { }
        out.sort((x, y) -> Integer.compare((int) y[1], (int) x[1]));
        return out;
    }

    /** The apps watched most this week at this part of the day: for suggestions. */
    static List<Object[]> habits(Context ctx, String part, long now) { return habits(ctx, part, now, ""); }

    /** One person's habits; everyone's when they have none of their own yet. */
    static List<Object[]> habits(Context ctx, String part, long now, String person) {
        if (person != null && !person.isEmpty()) {
            List<Object[]> own = habitsOf(ctx, part, now, person);
            if (!own.isEmpty()) return own;
        }
        return habitsOf(ctx, part, now, "");
    }

    private static List<Object[]> habitsOf(Context ctx, String part, long now, String person) {
        JSONObject sum = new JSONObject();
        for (int d = 0; d < 7; d++) {
            for (Object[] x : watched(ctx, day(now - d * 86_400_000L), part, person)) {
                try { sum.put((String) x[0], sum.optInt((String) x[0], 0) + (int) x[1]); } catch (JSONException ignored) { }
            }
        }
        List<Object[]> out = new ArrayList<>();
        for (Iterator<String> p = sum.keys(); p.hasNext(); ) { String pkg = p.next(); out.add(new Object[]{pkg, sum.optInt(pkg)}); }
        out.sort((x, y) -> Integer.compare((int) y[1], (int) x[1]));
        return out;
    }
}
