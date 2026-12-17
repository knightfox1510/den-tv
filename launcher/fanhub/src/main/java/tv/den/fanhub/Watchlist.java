package tv.den.fanhub;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The household's watchlist ("add The Bear to my list"): films and shows from TMDB, each with who added it. Every few
 * hours it asks TMDB what's new: a new episode or season of a show, or a film (or show) arriving on a streaming
 * service in India. News is said once while the TV is on, goes in the brief, and comes first in "What should I
 * watch?". Kept on the TV only; with the TMDB key, or without it through Gemini's search (WebFind).
 */
final class Watchlist {
    static final int MAX = 40;
    private static final String PREFS = "watchlist";
    private static final long ITEM_EVERY = 12 * 3600_000L, RUN_EVERY = 4 * 3600_000L, NEWS_FOR = 7 * 86_400_000L;

    private Watchlist() {}

    private static SharedPreferences prefs(Context ctx) { return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** Newest first: [{id, type, title, year, poster, by, byName, added, ep, providers, news, newsAt, checked}]. */
    static synchronized JSONArray all(Context ctx) {
        try { return new JSONArray(prefs(ctx).getString("items", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    private static void save(Context ctx, JSONArray a) { prefs(ctx).edit().putString("items", a.toString()).apply(); }

    static String key(JSONObject x) { return x.optString("type") + ":" + x.optLong("id"); }

    /** Adds a TMDB hit ({id, type, title, year, poster}) for someone; false when it's already there. */
    static synchronized boolean add(Context ctx, JSONObject hit, People.P by, List<String> providers) throws JSONException {
        JSONArray a = all(ctx);
        for (int i = 0; i < a.length(); i++) if (key(a.getJSONObject(i)).equals(key(hit))) return false;
        JSONObject x = new JSONObject().put("id", hit.optLong("id")).put("type", hit.optString("type")).put("title", hit.optString("title"))
                .put("year", hit.optString("year")).put("poster", hit.optString("poster")).put("added", System.currentTimeMillis())
                .put("by", People.key(by)).put("byName", by == null || by.guest ? "" : by.name)
                .put("providers", new JSONArray(providers == null ? new ArrayList<String>() : providers)).put("ep", "").put("news", "").put("newsAt", 0).put("checked", 0);
        if ("web".equals(hit.optString("type"))) {   // found with Gemini's search: where things stand now is known already
            x.put("kind", hit.optString("kind", "movie")).put("ep", hit.optString("latest")).put("checked", System.currentTimeMillis());
        }
        JSONArray out = new JSONArray().put(x);
        for (int i = 0; i < a.length() && out.length() < MAX; i++) out.put(a.get(i));
        save(ctx, out);
        return true;
    }

    /** Removes by "type:id" or by title as said; the title removed, or "". */
    static synchronized String remove(Context ctx, String what) throws JSONException {
        JSONArray a = all(ctx), out = new JSONArray();
        JSONObject hit = find(a, what);
        String gone = "";
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.getJSONObject(i);
            if (hit != null && key(x).equals(key(hit))) { gone = x.optString("title"); continue; }
            out.put(x);
        }
        if (!gone.isEmpty()) save(ctx, out);
        return gone;
    }

    /** An item by "type:id" or by title (exact, then the start, then within). */
    static JSONObject find(JSONArray a, String what) {
        String w = Tmdb.simple(what);
        if (w.isEmpty()) return null;
        for (int pass = 0; pass < 4; pass++) {
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.optJSONObject(i);
                if (x == null) continue;
                String t = Tmdb.simple(x.optString("title"));
                boolean ok = pass == 0 ? key(x).equals(what) : pass == 1 ? t.equals(w) : pass == 2 ? t.startsWith(w) : t.contains(w) || w.contains(t);
                if (ok) return x;
            }
        }
        return null;
    }

    // ---- what's new -------------------------------------------------------------------------------------------------

    /**
     * What's new for an item, from TMDB's details and where it streams now; "" when nothing (and always "" on the
     * first look, which only notes where things stand). Pure, for tests.
     */
    static String newsFor(JSONObject item, JSONObject detail, List<String> providers, long now) {
        String title = item.optString("title");
        boolean first = item.optLong("checked", 0) == 0;
        List<String> before = new ArrayList<>();
        JSONArray b = item.optJSONArray("providers");
        for (int i = 0; b != null && i < b.length(); i++) before.add(b.optString(i));
        String on = providers.isEmpty() ? "" : " on " + providers.get(0);
        if (("tv".equals(item.optString("type")) || "tv".equals(item.optString("kind"))) && detail != null) {
            JSONObject last = detail.optJSONObject("last_episode_to_air");
            if (last != null && !first) {
                String ep = ep(last);
                long aired = date(last.optString("air_date"));
                if (!ep.equals(item.optString("ep")) && aired > 0 && now - aired < NEWS_FOR && now >= aired) {
                    return last.optInt("episode_number") == 1 ? "Season " + last.optInt("season_number") + " of " + title + " is out" + on + "."
                            : "A new episode of " + title + " is out" + on + ".";
                }
            }
        }
        if (!first) {
            for (String p : providers) {
                if (!before.contains(p)) return title + (before.isEmpty() ? " is now streaming on " : " is now also on ") + p + ".";
            }
        }
        return "";
    }

    static String ep(JSONObject e) { return e == null ? "" : "S" + e.optInt("season_number") + "E" + e.optInt("episode_number"); }

    /** "2026-12-15" as ms (midnight UTC, close enough for a week); 0 when it isn't a date. */
    static long date(String d) {
        if (d == null || d.length() < 10) return 0;
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        try { return f.parse(d.substring(0, 10)).getTime(); } catch (ParseException e) { return 0; }
    }

    /**
     * Every few hours (from Jarvis.tick): asks TMDB about each item at most twice a day. Returns the news found now,
     * to be said if the TV is on.
     */
    static List<String> check(Context ctx, long now, boolean force) {
        List<String> news = new ArrayList<>();
        String key = Keys.key(ctx, "tmdb");
        SharedPreferences p = prefs(ctx);
        if (!force && now - p.getLong("ran", 0) < RUN_EVERY) return news;
        p.edit().putLong("ran", now).apply();
        JSONArray a = all(ctx);
        checkWeb(ctx, now, force, news);
        if (key.isEmpty()) return news;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null || "web".equals(x.optString("type")) || !force && now - x.optLong("checked", 0) < ITEM_EVERY) continue;
            try {
                JSONObject detail = "tv".equals(x.optString("type")) ? Tmdb.get(key, "tv/" + x.optLong("id") + "?language=en-IN") : null;
                List<String> providers = Tmdb.providers(key, x.optString("type"), x.optLong("id"), "IN");
                String n = newsFor(x, detail, providers, now);
                synchronized (Watchlist.class) {
                    JSONArray fresh = all(ctx);
                    JSONObject y = find(fresh, key(x));
                    if (y == null) continue;   // removed meanwhile
                    if (detail != null && detail.optJSONObject("last_episode_to_air") != null) y.put("ep", ep(detail.optJSONObject("last_episode_to_air")));
                    if (detail != null && detail.optJSONObject("next_episode_to_air") != null) y.put("next", detail.optJSONObject("next_episode_to_air").optString("air_date"));
                    else y.remove("next");
                    y.put("providers", new JSONArray(providers)).put("checked", now);
                    if (!n.isEmpty()) { y.put("news", n).put("newsAt", now).put("said", false); news.add(n); }
                    save(ctx, fresh);
                }
            } catch (IOException | JSONException | RuntimeException ignored) { }
        }
        return news;
    }

    /** Titles found with Gemini's search: once a day, all of them in one question (it allows few a day). */
    private static void checkWeb(Context ctx, long now, boolean force, List<String> news) {
        String key = Store.geminiKey(ctx);
        SharedPreferences p = prefs(ctx);
        if (key.isEmpty() || !force && now - p.getLong("web_ran", 0) < 20 * 3600_000L) return;
        List<JSONObject> web = new ArrayList<>();
        JSONArray a = all(ctx);
        for (int i = 0; i < a.length() && web.size() < 15; i++) if (a.optJSONObject(i) != null && "web".equals(a.optJSONObject(i).optString("type"))) web.add(a.optJSONObject(i));
        if (web.isEmpty()) return;
        p.edit().putLong("web_ran", now).apply();
        try {
            JSONObject answers = WebFind.news(key, Store.geminiModel(ctx), web);
            synchronized (Watchlist.class) {
                JSONArray fresh = all(ctx);
                for (int i = 0; i < fresh.length(); i++) {
                    JSONObject y = fresh.getJSONObject(i);
                    JSONObject ans = "web".equals(y.optString("type")) ? answers.optJSONObject(Tmdb.simple(y.optString("title"))) : null;
                    if (ans == null) continue;
                    JSONObject ep = WebFind.episode(ans.optString("latest"), ans.optString("latest_date"));
                    JSONObject detail = ep == null ? null : new JSONObject().put("last_episode_to_air", ep);
                    String n = newsFor(y, detail, WebFind.services(ans), now);
                    if (ep != null) y.put("ep", ans.optString("latest"));
                    y.put("providers", ans.optJSONArray("services") == null ? new JSONArray() : ans.optJSONArray("services")).put("checked", now);
                    if (!n.isEmpty()) { y.put("news", n).put("newsAt", now).put("said", false); news.add(n); }
                }
                save(ctx, fresh);
            }
        } catch (IOException | JSONException | RuntimeException ignored) { }
    }

    /** Says what's new, once, while the TV is on (the rest waits for the brief). */
    static void sayNews(Context ctx) {
        android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        if (pm == null || !pm.isInteractive()) return;
        List<String> lines = new ArrayList<>();
        synchronized (Watchlist.class) {
            JSONArray a = all(ctx);
            boolean changed = false;
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.optJSONObject(i);
                if (x == null || x.optString("news").isEmpty() || x.optBoolean("said", true)) continue;
                try { x.put("said", true); } catch (JSONException ignored) { }
                changed = true;
                lines.add(x.optString("news"));
            }
            if (changed) save(ctx, a);
        }
        if (!lines.isEmpty()) Jarvis.alert(ctx, (lines.size() == 1 ? "From your list: " : "From your list. ") + String.join(" ", lines.subList(0, Math.min(2, lines.size()))));
    }

    /** News of the last few days, newest first, for the brief and for suggestions. */
    static List<JSONObject> news(Context ctx, long now, long within) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = all(ctx);
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null && !x.optString("news").isEmpty() && now - x.optLong("newsAt") < within) out.add(x);
        }
        out.sort((x, y) -> Long.compare(y.optLong("newsAt"), x.optLong("newsAt")));
        return out;
    }

    /** The list for someone: theirs first (news first), then everyone else's. */
    static List<JSONObject> forPerson(Context ctx, String person, long now) {
        List<JSONObject> mine = new ArrayList<>(), rest = new ArrayList<>();
        JSONArray a = all(ctx);
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            (person != null && !person.isEmpty() && person.equals(x.optString("by")) ? mine : rest).add(x);
        }
        java.util.Comparator<JSONObject> newsFirst = (x, y) -> Boolean.compare(fresh(y, now), fresh(x, now));
        mine.sort(newsFirst);
        rest.sort(newsFirst);
        mine.addAll(rest);
        return mine;
    }

    static boolean fresh(JSONObject x, long now) { return !x.optString("news").isEmpty() && now - x.optLong("newsAt") < NEWS_FOR; }

    /** Buttons for an item on the TV's panel: open in each service on this TV, then remove. */
    static JSONArray actions(Context ctx, JSONObject x, boolean remove) throws JSONException {
        JSONArray acts = new JSONArray();
        JSONArray pv = x.optJSONArray("providers");
        for (int i = 0; pv != null && i < pv.length() && acts.length() < 2; i++) {
            ResolveInfo app = Tmdb.appFor(ctx, pv.optString(i));
            if (app != null) acts.put(new JSONObject().put("label", "Open in " + Jarvis.labelOf(ctx, app.activityInfo.packageName)).put("pkg", app.activityInfo.packageName).put("q", x.optString("title")));
        }
        if (acts.length() == 0) acts.put(new JSONObject().put("label", "Search the TV").put("q", x.optString("title")));
        if (remove) acts.put(new JSONObject().put("label", "Remove from list").put("list_remove", key(x)));
        return acts;
    }

    /** One line for an item: its news, else where it streams, and who added it. */
    static String line(JSONObject x, long now) {
        JSONArray pv = x.optJSONArray("providers");
        String where = pv == null || pv.length() == 0 ? ("tv".equals(x.optString("type")) ? "Not streaming in India yet" : "Not streaming in India yet: I'll say when it is")
                : "On " + pv.optString(0) + (pv.length() > 1 ? " and " + (pv.length() - 1) + " more" : "");
        String next = x.optString("next");
        String by = x.optString("byName").isEmpty() ? "" : " · " + x.optString("byName") + "'s";
        return (fresh(x, now) ? "NEW · " + x.optString("news") : where + (next.isEmpty() ? "" : " · next episode " + next)) + by;
    }
}
