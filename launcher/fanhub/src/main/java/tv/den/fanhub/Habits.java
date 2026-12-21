package tv.den.fanhub;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Jarvis learning your habits: when an app has been opened around this time on three of the last seven days, and
 * Home is in front now, a card offers it ("You usually watch Hotstar around now. Open it?"). Say yes once and from
 * then on it opens by itself, with ten seconds on the card to stop it; "Not now" twice and it stops offering that
 * app. Kept on the TV only.
 */
final class Habits {
    static final long WINDOW = 30 * 60_000L, DAY = 86_400_000L;

    private Habits() {}

    private static SharedPreferences prefs(Context ctx) { return ctx.getSharedPreferences("habits", Context.MODE_PRIVATE); }

    /** An app came to the front: noted, for two weeks. */
    static synchronized void opened(Context ctx, String pkg, long now) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(HomeSetup.LAUNCHER) || pkg.equals(HomeSetup.FANHUB) || pkg.contains("launcher") || pkg.contains("settings")) return;
        try {
            JSONArray log = new JSONArray(prefs(ctx).getString("log", "[]")), out = new JSONArray();
            for (int i = 0; i < log.length(); i++) if (now - log.getJSONObject(i).optLong("t") < 14 * DAY) out.put(log.get(i));
            out.put(new JSONObject().put("p", pkg).put("t", now));
            while (out.length() > 500) out.remove(0);
            prefs(ctx).edit().putString("log", out.toString()).apply();
        } catch (JSONException ignored) { }
    }

    static int minuteOfDay(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    static String day(long t) { return Memory.day(t); }

    /** The app usually opened around now (on 3 of the last 7 days, not yet today), or null. Pure on the log. */
    static String usual(JSONArray log, long now) {
        int m = minuteOfDay(now);
        String today = day(now);
        java.util.Map<String, Set<String>> days = new java.util.HashMap<>();
        Set<String> openedToday = new HashSet<>();
        for (int i = 0; i < log.length(); i++) {
            JSONObject x = log.optJSONObject(i);
            if (x == null) continue;
            long t = x.optLong("t");
            String p = x.optString("p");
            if (now - t > 7 * DAY + WINDOW) continue;
            int d = Math.abs(minuteOfDay(t) - m);
            if (Math.min(d, 1440 - d) > WINDOW / 60_000) continue;
            if (day(t).equals(today)) { openedToday.add(p); continue; }
            days.computeIfAbsent(p, k -> new HashSet<>()).add(day(t));
        }
        String best = null;
        int most = 2;
        for (java.util.Map.Entry<String, Set<String>> e : days.entrySet()) {
            if (openedToday.contains(e.getKey())) continue;
            if (e.getValue().size() > most) { most = e.getValue().size(); best = e.getKey(); }
        }
        return best;
    }

    static boolean auto(Context ctx, String pkg) { return prefs(ctx).getBoolean("auto_" + pkg, false); }

    static void yes(Context ctx, String pkg) { prefs(ctx).edit().putBoolean("auto_" + pkg, true).putInt("no_" + pkg, 0).apply(); }

    static void no(Context ctx, String pkg) {
        SharedPreferences p = prefs(ctx);
        p.edit().putBoolean("auto_" + pkg, false).putInt("no_" + pkg, p.getInt("no_" + pkg, 0) + 1).apply();
    }

    static boolean on(Context ctx) { return prefs(ctx).getBoolean("on", true); }

    static void set(Context ctx, boolean on) { prefs(ctx).edit().putBoolean("on", on).apply(); }

    /** From Jarvis.tick: offers the usual app once a day, while Home is in front and the TV is on. */
    static void tick(Context ctx, long now) {
        if (!on(ctx)) return;
        android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        if (pm == null || !pm.isInteractive() || !HomeSetup.LAUNCHER.equals(Helper.front())) return;
        SharedPreferences p = prefs(ctx);
        String pkg;
        try { pkg = usual(new JSONArray(p.getString("log", "[]")), now); } catch (JSONException e) { return; }
        if (pkg == null || p.getInt("no_" + pkg, 0) >= 2 || day(now).equals(p.getString("offered_" + pkg, ""))) return;
        if (ctx.getPackageManager().getLeanbackLaunchIntentForPackage(pkg) == null && ctx.getPackageManager().getLaunchIntentForPackage(pkg) == null) return;
        p.edit().putString("offered_" + pkg, day(now)).apply();
        String label = Jarvis.labelOf(ctx, pkg);
        boolean auto = auto(ctx, pkg);
        Timers.open(ctx, new Intent(ctx, MatchPromptActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MatchPromptActivity.EXTRA_TITLE, auto ? "Opening " + label + ", as usual" : "You usually watch " + label + " around now")
                .putExtra(MatchPromptActivity.EXTRA_LINE, auto ? "In 10 seconds. Not now stops it." : "Open it? Say yes once and I'll do it myself next time.")
                .putExtra(MatchPromptActivity.EXTRA_PKG, pkg).putExtra(MatchPromptActivity.EXTRA_AUTO, auto));
        Jarvis.alert(ctx, auto ? "Opening " + label + ", as usual." : "You usually watch " + label + " around now. Shall I open it?");
    }

    static List<String> recent(Context ctx) {
        List<String> out = new java.util.ArrayList<>();
        try {
            JSONArray log = new JSONArray(prefs(ctx).getString("log", "[]"));
            for (int i = log.length() - 1; i >= 0 && out.size() < 5; i--) if (!out.contains(log.getJSONObject(i).optString("p"))) out.add(log.getJSONObject(i).optString("p"));
        } catch (JSONException ignored) { }
        return out;
    }
}
