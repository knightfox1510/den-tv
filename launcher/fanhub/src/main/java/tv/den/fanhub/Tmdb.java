package tv.den.fanhub;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Find anything (TMDB, The Movie Database; a free key on the phone's TV tab → Keys): a film or show by name, and where
 * it streams in India, matched to the apps on this TV. TMDB says which service has it, not a link into the app, so
 * picking one opens that app's own search for it (or the app, where it takes no search). Data from TMDB; den-tv isn't
 * endorsed or certified by TMDB.
 */
final class Tmdb {
    static final String API = "https://api.themoviedb.org/3/";
    static final String IMAGES = "https://image.tmdb.org/t/p/w342";

    private Tmdb() {}

    /** GET from TMDB with either kind of key: a v4 read token (a long one with dots) in a header, or a v3 key in the address. */
    static JSONObject get(String key, String path) throws IOException, JSONException {
        try { return get(API, key, path); }
        catch (IOException e) {
            // Some internet providers in India block themoviedb.org: TMDB's other address for its API often still works.
            if (String.valueOf(e.getMessage()).matches(".*HTTP 4\\d\\d.*")) throw e;
            return get(API2, key, path);
        }
    }

    /** TMDB's second address for the same API. */
    static final String API2 = "https://api.tmdb.org/3/";

    private static JSONObject get(String base, String key, String path) throws IOException, JSONException {
        boolean token = key.length() > 60 && key.contains(".");
        String url = base + path + (token ? "" : (path.contains("?") ? "&" : "?") + "api_key=" + URLEncoder.encode(key, "UTF-8"));
        return token ? FanHub.request(url, null, "Authorization", "Bearer " + key) : FanHub.get(url);
    }

    /** The best match for a title: {id, type movie|tv, title, year, overview, poster url}, or null. */
    static JSONObject search(String key, String q) throws IOException, JSONException {
        JSONObject r = get(key, "search/multi?include_adult=false&language=en-IN&region=IN&query=" + URLEncoder.encode(q, "UTF-8"));
        JSONArray res = r.optJSONArray("results");
        JSONObject best = null;
        double score = -1;
        for (int i = 0; res != null && i < res.length(); i++) {
            JSONObject x = res.getJSONObject(i);
            String type = x.optString("media_type");
            if (!type.equals("movie") && !type.equals("tv")) continue;
            String title = x.optString(type.equals("movie") ? "title" : "name");
            double s = x.optDouble("popularity", 0) + (title.equalsIgnoreCase(q.trim()) ? 1000 : 0) - i * 5;
            if (s > score) { score = s; best = x; }
        }
        if (best == null) return null;
        String type = best.optString("media_type");
        String date = best.optString(type.equals("movie") ? "release_date" : "first_air_date");
        return new JSONObject().put("id", best.optLong("id")).put("type", type).put("title", best.optString(type.equals("movie") ? "title" : "name"))
                .put("year", date.length() >= 4 ? date.substring(0, 4) : "").put("overview", best.optString("overview"))
                .put("poster", best.optString("poster_path").isEmpty() ? "" : IMAGES + best.optString("poster_path"));
    }

    /** Where it streams in a country: the services' names, subscription first, then free and with ads. */
    static List<String> providers(String key, String type, long id, String country) throws IOException, JSONException {
        JSONObject r = get(key, type + "/" + id + "/watch/providers");
        JSONObject in = r.optJSONObject("results") == null ? null : r.optJSONObject("results").optJSONObject(country);
        List<String> out = new ArrayList<>();
        for (String kind : new String[]{"flatrate", "free", "ads"}) {
            JSONArray a = in == null ? null : in.optJSONArray(kind);
            for (int i = 0; a != null && i < a.length(); i++) {
                String name = a.getJSONObject(i).optString("provider_name");
                if (!name.isEmpty() && !out.contains(name)) out.add(name);
            }
        }
        return out;
    }

    /** The app on this TV for a service's name ("Amazon Prime Video" → Prime Video), or null. */
    static ResolveInfo appFor(Context ctx, String service) {
        String s = simple(service).replace("amazon ", "").replace(" with ads", "").replace(" standard", "").replace(" basic", "");
        if (s.contains("hotstar")) s = "hotstar";
        if (s.contains("jiocinema")) s = "jiocinema";
        if (s.contains("sony")) s = "sonyliv";
        if (s.contains("youtube")) s = "youtube";
        PackageManager pm = ctx.getPackageManager();
        for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            String label = simple(String.valueOf(ri.loadLabel(pm)));
            if (label.replace(" ", "").contains(s.replace(" ", "")) || s.replace(" ", "").contains(label.replace(" ", "")) && label.length() >= 4) return ri;
        }
        return null;
    }

    static String simple(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", "").replaceAll("\\s+", " ").trim(); }

    /** Opens a title in an app: its own search where it takes one by link, else the app. */
    static boolean open(Context ctx, String pkg, String title) {
        Intent deep = null;
        if (pkg.contains("netflix")) deep = Jarvis.deepSearch("netflix", title);
        else if (pkg.contains("amazon")) deep = Jarvis.deepSearch("prime", title);
        else if (pkg.contains("youtube")) return Voice.search(ctx, title, "youtube") != null;
        if (deep != null && ctx.getPackageManager().resolveActivity(deep, 0) != null && Timers.open(ctx, deep)) return true;
        Intent i = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        return i != null && Timers.open(ctx, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    static Uri poster(String url) { return Uri.parse(url); }
}
