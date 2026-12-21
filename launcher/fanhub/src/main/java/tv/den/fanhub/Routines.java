package tv.den.fanhub;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Routines: a name you say ("movie night") and the commands it runs, one after another, as if you'd said each
 * ("volume 12", "open Netflix", "sleep in 3 hours"). Made on the phone (Remote → Routines). Two to start with until
 * you change them: movie night, and "I'm done" (goodnight).
 */
final class Routines {
    static final int MAX = 12, STEPS = 10;
    private static final ThreadLocal<Boolean> RUNNING = new ThreadLocal<>();

    private Routines() {}

    private static SharedPreferences prefs(Context ctx) { return ctx.getSharedPreferences("routines", Context.MODE_PRIVATE); }

    static JSONArray all(Context ctx) {
        String saved = prefs(ctx).getString("all", null);
        try {
            if (saved != null) return new JSONArray(saved);
            return new JSONArray()
                    .put(new JSONObject().put("name", "movie night").put("say", "Movie night. Enjoy.").put("steps", new JSONArray().put("volume 12").put("open Netflix")))
                    .put(new JSONObject().put("name", "I'm done").put("say", "").put("steps", new JSONArray().put("goodnight")));
        } catch (JSONException e) { return new JSONArray(); }
    }

    /** Saves the list: names and steps cleaned, at most MAX routines of STEPS steps. */
    static JSONArray save(Context ctx, JSONArray in) throws JSONException {
        JSONArray out = new JSONArray();
        for (int i = 0; in != null && i < in.length() && out.length() < MAX; i++) {
            JSONObject r = in.optJSONObject(i);
            if (r == null || r.optString("name").trim().isEmpty()) continue;
            JSONArray steps = new JSONArray(), s = r.optJSONArray("steps");
            for (int k = 0; s != null && k < s.length() && steps.length() < STEPS; k++) {
                String step = s.optString(k).trim();
                if (!step.isEmpty()) steps.put(step.length() > 120 ? step.substring(0, 120) : step);
            }
            if (steps.length() == 0) continue;
            String name = r.optString("name").trim();
            out.put(new JSONObject().put("name", name.length() > 40 ? name.substring(0, 40) : name).put("say", r.optString("say").trim()).put("steps", steps));
        }
        prefs(ctx).edit().putString("all", out.toString()).apply();
        return out;
    }

    /** The routine a sentence names: "movie night", "start movie night", "movie night mode". Pure on the list. */
    static JSONObject match(JSONArray all, String said) {
        String t = Tmdb.simple(said).replaceAll("^(hey |ok )?(jarvis |den )?", "").replaceAll("^(start|run|do|begin|time for|it's|its|lets do|let's do) ", "")
                .replaceAll(" (mode|time|routine)$", "").trim();
        for (int i = 0; i < all.length(); i++) {
            JSONObject r = all.optJSONObject(i);
            if (r != null && Tmdb.simple(r.optString("name")).equals(t)) return r;
        }
        return null;
    }

    static boolean running() { return Boolean.TRUE.equals(RUNNING.get()); }

    /** Runs a routine's steps in turn (each as if said), on a thread of its own; what to say first. */
    static String run(Context ctx, JSONObject r) {
        JSONArray steps = r.optJSONArray("steps");
        new Thread(() -> {
            RUNNING.set(true);
            for (int i = 0; steps != null && i < steps.length(); i++) {
                try { Jarvis.ask(ctx, steps.optString(i)); } catch (Exception ignored) { }
                android.os.SystemClock.sleep(1200);
            }
            RUNNING.remove();
        }).start();
        String say = r.optString("say");
        return "say:" + (say.isEmpty() ? "" : say);
    }
}
