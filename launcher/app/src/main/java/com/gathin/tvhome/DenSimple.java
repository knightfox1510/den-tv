package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Big & simple Home (phone: People → a person → Big & simple): six huge tiles, each an app, a YouTube search (a
 * channel, bhajans, the news) or a web address. The tiles belong to the person; Home hands over to DenSimpleActivity
 * while that person is watching.
 */
final class DenSimple {
    static final int MAX = 6;
    static final int[] COLOURS = {0xffc4302b, 0xff13306b, 0xff5b2a86, 0xff0f5a32, 0xff6b4a12, 0xff0e4f5c};
    private static long fullUntil;   // Menu on the big Home: the full Home until the TV next sleeps (or 2 hours)

    private DenSimple() {}

    /** Whether the person watching has Big & simple on (and nobody asked for the full Home just now). */
    static boolean on(Context ctx) {
        if (SystemClock.elapsedRealtime() < fullUntil) return false;
        DenPeople.Person p = DenPeople.current(ctx);   // nobody set up: the TV's own choice ("")
        return DenVoice.person(ctx, p == null ? "" : p.id).optBoolean("simple", false);
    }

    static void showFullHome() { fullUntil = SystemClock.elapsedRealtime() + 2 * 3600_000L; }
    static void screenOff() { fullUntil = 0; }

    /** The person's tiles; their first apps on Home when they have none set yet. */
    static JSONArray tiles(Context ctx) {
        DenPeople.Person p = DenPeople.current(ctx);
        JSONArray t = DenVoice.person(ctx, p == null ? "" : p.id).optJSONArray("tiles");
        return t == null ? new JSONArray() : t;
    }

    /** Keeps up to six well-formed tiles: {label, kind: app | youtube | url, target}. */
    static JSONArray cleanTiles(JSONArray in) {
        JSONArray out = new JSONArray();
        for (int i = 0; in != null && i < in.length() && out.length() < MAX; i++) {
            JSONObject t = in.optJSONObject(i);
            if (t == null) continue;
            String kind = t.optString("kind"), target = t.optString("target").trim(), label = t.optString("label").trim();
            if (label.isEmpty() || target.isEmpty() || label.length() > 18 || target.length() > 300) continue;
            if (!java.util.List.of("app", "youtube", "url").contains(kind)) continue;
            if ("url".equals(kind) && !(target.startsWith("https://") || target.startsWith("http://"))) continue;
            try { out.put(new JSONObject().put("label", label).put("kind", kind).put("target", target)); } catch (JSONException ignored) { }
        }
        return out;
    }

    /** What a tile opens, or null when the app isn't on this TV. */
    static Intent intent(Context ctx, JSONObject t) {
        String kind = t.optString("kind"), target = t.optString("target");
        switch (kind) {
            case "app": {
                Intent i = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(target);
                if (i == null) i = ctx.getPackageManager().getLaunchIntentForPackage(target);
                return i == null ? null : i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            case "youtube": {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(target)))
                        .setPackage("com.google.android.youtube.tv").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (ctx.getPackageManager().resolveActivity(i, 0) != null) return i;
                return new Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube.tv").putExtra("query", target)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            case "url": return new Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            default: return null;
        }
    }
}
