package tv.den.fanhub;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Smaller pieces of Jarvis: the cricket and football companion ("who's batting?"), the weekly report, a link from
 * the phone played on the TV, the phone's inbox ("send that to my phone"), and the TV's health.
 */
final class More {
    private More() {}

    // ---- the match companion -----------------------------------------------------------------------------------------

    /** The live match of one of your teams now, as its line ("India 182/4 v Australia · 2nd T20I"), or "". */
    static String liveMatch(Context ctx) {
        long now = System.currentTimeMillis();
        for (Map.Entry<String, List<FanHub.Turn>> e : Store.bySource(ctx).entrySet()) {
            if (!e.getKey().startsWith("team:")) continue;
            for (FanHub.Turn t : e.getValue()) if (now >= t.start && now < t.end) return t.topLine;
        }
        return "";
    }

    /** "Who's batting?", "what's the run rate?", "who scored?": answered from a search, about the match on now. */
    static String matchQuestion(Context ctx, String q) {
        String key = Store.geminiKey(ctx);
        String live = liveMatch(ctx);
        if (key.isEmpty()) return live.isEmpty() ? "no:Add a Gemini key for questions about the match." : "say:" + live.replace(" v ", " versus ") + ".";
        try {
            JSONObject r = WebFind.ask(key, Store.geminiModel(ctx), "Search the web for the very latest, then answer a sports fan in India in one or two short spoken sentences. "
                    + (live.isEmpty() ? "" : "The match on now: " + live + ". ") + "Question: " + q + ". Reply ONLY with JSON {\"say\": the answer}.");
            String say = r.optString("say").trim();
            return say.isEmpty() ? "no:I couldn't find that just now." : "say:" + (say.length() > 300 ? say.substring(0, 300) : say);
        } catch (IOException | JSONException e) { return "no:I couldn't look that up: " + e.getMessage(); }
    }

    // ---- the weekly report -------------------------------------------------------------------------------------------

    /** The last seven days: minutes in all, per app (most first), per person and per day. */
    static JSONObject week(Context ctx, long now) throws JSONException {
        JSONObject apps = new JSONObject(), people = new JSONObject();
        JSONArray days = new JSONArray();
        long total = 0;
        for (int d = 6; d >= 0; d--) {
            String day = Memory.day(now - d * 86_400_000L);
            long dayMin = 0;
            for (Object[] x : Memory.watched(ctx, day, "")) {
                apps.put((String) x[0], apps.optInt((String) x[0]) + (int) x[1]);
                dayMin += (int) x[1];
            }
            for (People.P p : People.all(ctx)) {
                if (p.guest) continue;
                int m = 0;
                for (Object[] x : Memory.watched(ctx, day, "", p.id)) m += (int) x[1];
                if (m > 0) people.put(p.name, people.optInt(p.name) + m);
            }
            total += dayMin;
            days.put(new JSONObject().put("day", android.text.format.DateFormat.format("EEE", now - d * 86_400_000L).toString()).put("minutes", dayMin));
        }
        JSONArray appList = new JSONArray();
        java.util.List<String> keys = new java.util.ArrayList<>();
        for (Iterator<String> it = apps.keys(); it.hasNext(); ) keys.add(it.next());
        keys.sort((a, b) -> Integer.compare(apps.optInt(b), apps.optInt(a)));
        for (String k : keys) appList.put(new JSONObject().put("pkg", k).put("label", Jarvis.labelOf(ctx, k)).put("minutes", apps.optInt(k)));
        JSONArray peopleList = new JSONArray();
        for (Iterator<String> it = people.keys(); it.hasNext(); ) { String n = it.next(); peopleList.put(new JSONObject().put("name", n).put("minutes", people.optInt(n))); }
        return new JSONObject().put("minutes", total).put("apps", appList).put("people", peopleList).put("days", days);
    }

    /** "14 hours this week: Netflix 6 hours, YouTube 5 hours." */
    static String weekLine(JSONObject w) {
        long m = w.optLong("minutes");
        if (m < 30) return "";
        StringBuilder b = new StringBuilder(hours(m)).append(" of TV this week");
        JSONArray a = w.optJSONArray("apps");
        for (int i = 0; a != null && i < Math.min(2, a.length()); i++) b.append(i == 0 ? ": " : ", ").append(a.optJSONObject(i).optString("label")).append(' ').append(hours(a.optJSONObject(i).optLong("minutes")));
        return b.append('.').toString();
    }

    static String hours(long m) { return m >= 90 ? Math.round(m / 60.0) + " hours" : m >= 60 ? "an hour" : m + " minutes"; }

    // ---- a link from the phone ---------------------------------------------------------------------------------------

    /** A YouTube video's id from any of its links (watch, youtu.be, shorts, live), or null. Pure, for tests. */
    static String youtubeId(String url) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:youtube\\.com/(?:watch\\?(?:.*&)?v=|shorts/|live/|embed/)|youtu\\.be/)([A-Za-z0-9_-]{11})").matcher(url == null ? "" : url);
        return m.find() ? m.group(1) : null;
    }

    /** Plays a link on the TV: YouTube in the YouTube app, Netflix, Prime, Hotstar and Spotify in theirs, else whatever opens it. */
    static String cast(Context ctx, String url) {
        String u = url == null ? "" : url.trim();
        if (!u.matches("(?i)https?://\\S+")) return "no:That isn't a link. Copy the whole address, starting https://.";
        String id = youtubeId(u);
        Intent i;
        if (id != null) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + id)).setPackage(Voice.YOUTUBE);
            if (ctx.getPackageManager().resolveActivity(i, 0) == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:" + id));
        } else {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
            String host = Uri.parse(u).getHost() == null ? "" : Uri.parse(u).getHost().toLowerCase(Locale.ROOT);
            String pkg = host.contains("netflix") ? "com.netflix.ninja" : host.contains("primevideo") || host.contains("amazon") ? "com.amazon.amazonvideo.livingroom"
                    : host.contains("spotify") ? "com.spotify.tv.android" : null;
            if (pkg != null && ctx.getPackageManager().getLaunchIntentForPackage(pkg) != null) i.setPackage(pkg);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (ctx.getPackageManager().resolveActivity(i, 0) == null) return "no:Nothing on this TV opens that kind of link.";
        return Timers.open(ctx, i) ? "say:" : "no:Couldn't open it on the TV.";
    }

    // ---- the phone's inbox -------------------------------------------------------------------------------------------

    private static SharedPreferences inbox(Context ctx) { return ctx.getSharedPreferences("inbox", Context.MODE_PRIVATE); }

    /** Something for the phone to show (the last ten): text, and a link if there is one. */
    static synchronized void send(Context ctx, String text, String link) {
        try {
            JSONArray a = new JSONArray(inbox(ctx).getString("all", "[]"));
            a.put(new JSONObject().put("text", text).put("link", link == null ? "" : link).put("at", System.currentTimeMillis()));
            while (a.length() > 10) a.remove(0);
            inbox(ctx).edit().putString("all", a.toString()).apply();
        } catch (JSONException ignored) { }
    }

    static synchronized JSONArray inbox(Context ctx, boolean clear) {
        try {
            JSONArray a = new JSONArray(inbox(ctx).getString("all", "[]"));
            if (clear) inbox(ctx).edit().remove("all").apply();
            return a;
        } catch (JSONException e) { return new JSONArray(); }
    }

    // ---- the TV's health ---------------------------------------------------------------------------------------------

    /** {thermal, memory free/total MB, storage free GB, up (hours), wifi signal 0..4, denMB}: and a line to say. */
    static JSONObject health(Context ctx) throws JSONException {
        JSONObject h = new JSONObject();
        android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        int th = pm != null && android.os.Build.VERSION.SDK_INT >= 29 ? pm.getCurrentThermalStatus() : -1;
        String[] heat = {"cool", "a little warm", "warm", "hot", "very hot", "too hot", "shutting down"};
        h.put("thermal", th < 0 ? "unknown" : heat[Math.min(th, heat.length - 1)]);
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        h.put("memFree", mi.availMem / 1_048_576).put("memTotal", mi.totalMem / 1_048_576).put("lowMemory", mi.lowMemory);
        StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
        h.put("storageFree", Math.round(fs.getAvailableBytes() / 1e8) / 10.0).put("storageTotal", Math.round(fs.getTotalBytes() / 1e8) / 10.0);
        h.put("up", Math.round(SystemClock.elapsedRealtime() / 360_000.0) / 10.0);
        android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        int rssi = wm == null ? -127 : wm.getConnectionInfo().getRssi();
        h.put("wifi", rssi <= -126 ? -1 : android.net.wifi.WifiManager.calculateSignalLevel(rssi, 5));
        ownMemory(h);
        long freePct = mi.totalMem == 0 ? 0 : mi.availMem * 100 / mi.totalMem;
        String say = "The TV is " + h.optString("thermal").replace("unknown", "fine") + ". " + freePct + " percent of memory is free"
                + (mi.lowMemory ? ", which is low: say \"free up memory\"" : "") + ", " + h.optDouble("storageFree") + " gigabytes of storage free, and it's been on "
                + (h.optDouble("up") < 1 ? "under an hour" : Math.round(h.optDouble("up")) + " hours") + "."
                + (h.optInt("wifi") >= 0 && h.optInt("wifi") <= 1 ? " The Wi-Fi signal is weak." : "");
        return h.put("say", say);
    }

    private static void ownMemory(JSONObject h) throws JSONException {
        android.os.Debug.MemoryInfo m = new android.os.Debug.MemoryInfo();
        android.os.Debug.getMemoryInfo(m);
        h.put("denMB", m.getTotalPss() / 1024);
    }
}
