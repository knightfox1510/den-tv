package tv.den.fanhub;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Find anything without TMDB: Gemini with Google Search answers where a film or show streams in India, and (once a
 * day, for the whole list in one question) what's new on the watchlist. Used when there's no TMDB key, or TMDB can't
 * be reached (some Indian internet providers block it). Needs only the Gemini key; no posters.
 */
final class WebFind {
    private WebFind() {}

    /** Gemini, searching Google first; its answer's JSON object. */
    static JSONObject ask(String key, String model, String prompt) throws IOException, JSONException {
        IOException last = null;
        List<String> models = new ArrayList<>(List.of(Jarvis.FAST));
        if (!models.contains(model)) models.add(model);
        for (String m : models) {
            for (boolean noThinking : new boolean[]{true, false}) {
                JSONObject cfg = new JSONObject().put("temperature", 0.2).put("maxOutputTokens", 900);
                if (noThinking) cfg.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
                JSONObject body = new JSONObject()
                        .put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", prompt)))))
                        .put("tools", new JSONArray().put(new JSONObject().put("google_search", new JSONObject())))
                        .put("generationConfig", cfg);
                try {
                    JSONObject r = Gemini.post("https://generativelanguage.googleapis.com/v1beta/models/" + m + ":generateContent", body.toString(), key, 25_000);
                    return object(text(r));
                } catch (IOException e) {
                    last = e;
                    String msg = String.valueOf(e.getMessage());
                    if (msg.contains("HTTP 400") && noThinking) continue;
                    if (msg.contains("404") || msg.contains("HTTP 400")) break;
                    throw e;
                }
            }
        }
        throw last == null ? new IOException("no model answered") : last;
    }

    /** Every text part of the answer, joined (a searched answer can come in several). */
    static String text(JSONObject r) {
        JSONArray cands = r.optJSONArray("candidates");
        JSONObject content = cands == null || cands.length() == 0 ? null : cands.optJSONObject(0).optJSONObject("content");
        JSONArray ps = content == null ? null : content.optJSONArray("parts");
        StringBuilder b = new StringBuilder();
        for (int i = 0; ps != null && i < ps.length(); i++) b.append(ps.optJSONObject(i) == null ? "" : ps.optJSONObject(i).optString("text"));
        return b.toString();
    }

    /** The first {...} in a reply that may have words or code fences round it. */
    static JSONObject object(String s) throws JSONException {
        int a = s.indexOf('{'), z = s.lastIndexOf('}');
        if (a < 0 || z <= a) throw new JSONException("no JSON in the answer");
        return new JSONObject(s.substring(a, z + 1));
    }

    static String findPrompt(String q) {
        return "Search the web, then answer about the film or TV show \"" + q + "\": where can it be streamed in India right now? "
                + "Reply ONLY with JSON: {\"found\": true or false, \"title\": its proper title, \"year\": \"YYYY\", \"type\": \"movie\" or \"tv\", "
                + "\"overview\": one sentence, \"services\": [streaming services in India that have it now, by their usual names, e.g. "
                + "\"Netflix\", \"Amazon Prime Video\", \"JioHotstar\", \"SonyLIV\", \"ZEE5\", \"YouTube\"], "
                + "\"latest\": for a show its latest aired episode as \"S2E5\" (else \"\"), \"latest_date\": \"YYYY-MM-DD\" or \"\"}.";
    }

    /** A title as a watchlist hit {id, type "web", kind, title, year, overview, poster "", services, latest...}, or null. */
    static JSONObject find(String key, String model, String q) throws IOException, JSONException {
        JSONObject r = ask(key, model, findPrompt(q));
        if (!r.optBoolean("found", true) || r.optString("title").trim().isEmpty()) return null;
        return hit(r);
    }

    static JSONObject hit(JSONObject r) throws JSONException {
        String title = r.optString("title").trim();
        JSONArray sv = new JSONArray();
        JSONArray in = r.optJSONArray("services");
        for (int i = 0; in != null && i < in.length() && sv.length() < 6; i++) {
            String s = in.optString(i).trim();
            if (!s.isEmpty() && s.length() < 40) sv.put(s);
        }
        return new JSONObject().put("id", Math.abs((long) title.toLowerCase(Locale.ROOT).hashCode())).put("type", "web")
                .put("kind", "tv".equals(r.optString("type")) ? "tv" : "movie").put("title", title)
                .put("year", r.optString("year").replaceAll("[^0-9]", "").length() == 4 ? r.optString("year").replaceAll("[^0-9]", "") : "")
                .put("overview", r.optString("overview")).put("poster", "").put("services", sv)
                .put("latest", r.optString("latest").matches("S\\d+E\\d+") ? r.optString("latest") : "")
                .put("latest_date", r.optString("latest_date").matches("\\d{4}-\\d{2}-\\d{2}") ? r.optString("latest_date") : "");
    }

    static List<String> services(JSONObject hit) {
        List<String> out = new ArrayList<>();
        JSONArray a = hit.optJSONArray("services");
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    /** "S2E5" as TMDB's {season_number, episode_number, air_date}, for Watchlist.newsFor; null when there's none. */
    static JSONObject episode(String latest, String date) throws JSONException {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("S(\\d+)E(\\d+)").matcher(latest == null ? "" : latest);
        if (!m.matches()) return null;
        return new JSONObject().put("season_number", Integer.parseInt(m.group(1))).put("episode_number", Integer.parseInt(m.group(2))).put("air_date", date == null ? "" : date);
    }

    /** One question for every web item on the list: {title: answer}, answers shaped as findPrompt's. */
    static JSONObject news(String key, String model, List<JSONObject> items) throws IOException, JSONException {
        StringBuilder list = new StringBuilder();
        for (JSONObject x : items) list.append("- ").append(x.optString("title")).append(x.optString("year").isEmpty() ? "" : " (" + x.optString("year") + ")")
                .append(", ").append("tv".equals(x.optString("kind")) ? "TV show" : "film").append('\n');
        String prompt = "Search the web for each of these, as of today, for a viewer in India:\n" + list
                + "Reply ONLY with JSON: {\"items\": [{\"title\": as given, \"services\": [streaming services in India that have it now], "
                + "\"latest\": for a show its latest aired episode as \"S2E5\" (else \"\"), \"latest_date\": \"YYYY-MM-DD\" or \"\"}]}.";
        JSONObject r = ask(key, model, prompt);
        JSONObject out = new JSONObject();
        JSONArray a = r.optJSONArray("items");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null && !x.optString("title").isEmpty()) out.put(Tmdb.simple(x.optString("title")), hit(x));
        }
        return out;
    }
}
