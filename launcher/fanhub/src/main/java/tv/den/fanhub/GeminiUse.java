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

    // ---- what it would cost --------------------------------------------------------------------------------------

    /**
     * Google's prices in US dollars per million tokens {input, output}, by model family (ai.google.dev/pricing, paid
     * tier, late 2025). On the free tier nothing is charged; these say what the same use would cost if billed.
     */
    static double[] price(String model) {
        String m = model == null ? "" : model.toLowerCase(Locale.ROOT);
        if (m.contains("tts")) return m.contains("pro") ? new double[]{1.00, 20.00} : new double[]{0.50, 10.00};
        if (m.contains("image")) return new double[]{0.30, 30.00};
        if (m.contains("lite")) return new double[]{0.10, 0.40};
        if (m.contains("pro")) return new double[]{1.25, 10.00};
        return new double[]{0.30, 2.50};   // Flash, and anything unknown
    }

    /** Searching Google costs per search past the free 1,500 a day: $35 per 1,000. */
    static final double SEARCH = 0.035, SEARCH_FREE_A_DAY = 1500;
    /** Google Cloud's Chirp 3 HD voices: $30 per million characters past a million free a month. */
    static final double CLOUD_PER_CHAR = 30.0 / 1_000_000, CLOUD_FREE_A_MONTH = 1_000_000;

    /** The model in a request's address (".../models/gemini-2.5-flash:generateContent"). */
    static String model(String url) {
        int a = url == null ? -1 : url.indexOf("/models/");
        if (a < 0) return "";
        int b = url.indexOf(':', a + 8);
        return url.substring(a + 8, b < 0 ? url.length() : b);
    }

    /** What one answer cost, if billed, in dollars: its tokens at its model's prices (thinking counts as output). */
    static double cost(String model, org.json.JSONObject answer) {
        org.json.JSONObject u = answer == null ? null : answer.optJSONObject("usageMetadata");
        if (u == null) return 0;
        double[] pr = price(model);
        long in = u.optLong("promptTokenCount"), out = u.optLong("candidatesTokenCount") + u.optLong("thoughtsTokenCount");
        return in / 1e6 * pr[0] + out / 1e6 * pr[1];
    }

    private static org.json.JSONObject days() {
        try { return new org.json.JSONObject(prefs().getString("cost_days", "{}")); } catch (org.json.JSONException e) { return new org.json.JSONObject(); }
    }

    /** One answer from Gemini: its tokens and cost go on today's line (searches counted apart). */
    static synchronized void used(String url, String body, org.json.JSONObject answer) {
        if (app == null || answer == null) return;
        try {
            String model = model(url);
            org.json.JSONObject all = days(), d = all.optJSONObject(today());
            if (d == null) d = new org.json.JSONObject();
            org.json.JSONObject u = answer.optJSONObject("usageMetadata");
            d.put("usd", d.optDouble("usd", 0) + cost(model, answer)).put("n", d.optInt("n") + 1)
                    .put("in", d.optLong("in") + (u == null ? 0 : u.optLong("promptTokenCount")))
                    .put("out", d.optLong("out") + (u == null ? 0 : u.optLong("candidatesTokenCount") + u.optLong("thoughtsTokenCount")));
            if (body != null && body.contains("google_search")) d.put("search", d.optInt("search") + 1);
            all.put(today(), d);
            prune(all);
            prefs().edit().putString("cost_days", all.toString()).apply();
        } catch (org.json.JSONException ignored) { }
    }

    /** Characters spoken by Google Cloud's voices. */
    static synchronized void cloud(int chars) {
        if (app == null) return;
        try {
            org.json.JSONObject all = days(), d = all.optJSONObject(today());
            if (d == null) d = new org.json.JSONObject();
            all.put(today(), d.put("chars", d.optLong("chars") + chars));
            prune(all);
            prefs().edit().putString("cost_days", all.toString()).apply();
        } catch (org.json.JSONException ignored) { }
    }

    private static void prune(org.json.JSONObject all) {
        String cut = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(System.currentTimeMillis() - 62L * 86_400_000L));
        java.util.List<String> old = new java.util.ArrayList<>();
        for (java.util.Iterator<String> it = all.keys(); it.hasNext(); ) { String k = it.next(); if (k.compareTo(cut) < 0) old.add(k); }
        for (String k : old) all.remove(k);
    }

    /** Free tier (nothing charged) or paid; and rupees to the dollar. Set on the phone. */
    static boolean paid() { return app != null && "paid".equals(prefs().getString("plan", "free")); }
    static double rate() { return app == null ? 85 : prefs().getFloat("inr", 85f); }

    static void set(org.json.JSONObject in) {
        if (app == null) return;
        SharedPreferences.Editor e = prefs().edit();
        if (in.optString("plan").matches("free|paid")) e.putString("plan", in.optString("plan"));
        if (in.optDouble("inr", 0) > 10 && in.optDouble("inr", 0) < 500) e.putFloat("inr", (float) in.optDouble("inr"));
        e.apply();
    }

    /** Dollars for a day's line: tokens, searches past the day's free ones, (Cloud's voice is per month, below). */
    static double dayUsd(org.json.JSONObject d) {
        return d.optDouble("usd", 0) + Math.max(0, d.optInt("search") - SEARCH_FREE_A_DAY) * SEARCH;
    }

    /** {today, month (₹ if billed), charged (₹ on the plan), requests, searches, tokens, chars, days: [{day, inr}], plan, rate}. */
    static synchronized org.json.JSONObject costs() throws org.json.JSONException {
        org.json.JSONObject all = days(), out = new org.json.JSONObject();
        String today = today(), month = today.substring(0, 7);
        double todayUsd = 0, monthUsd = 0;
        long chars = 0, n = 0, searches = 0, tokens = 0;
        org.json.JSONArray list = new org.json.JSONArray();
        for (int k = 13; k >= 0; k--) {
            String d = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(System.currentTimeMillis() - k * 86_400_000L));
            org.json.JSONObject x = all.optJSONObject(d);
            list.put(new org.json.JSONObject().put("day", d.substring(5)).put("inr", x == null ? 0 : round(dayUsd(x) * rate())));
        }
        for (java.util.Iterator<String> it = all.keys(); it.hasNext(); ) {
            String d = it.next();
            org.json.JSONObject x = all.optJSONObject(d);
            if (x == null || !d.startsWith(month)) continue;
            monthUsd += dayUsd(x);
            chars += x.optLong("chars");
            n += x.optInt("n");
            searches += x.optInt("search");
            tokens += x.optLong("in") + x.optLong("out");
            if (d.equals(today)) todayUsd = dayUsd(x);
        }
        monthUsd += Math.max(0, chars - CLOUD_FREE_A_MONTH) * CLOUD_PER_CHAR;
        double r = rate();
        return out.put("today", round(todayUsd * r)).put("month", round(monthUsd * r)).put("charged", paid() ? round(monthUsd * r) : 0)
                .put("requests", n).put("searches", searches).put("tokens", tokens).put("chars", chars).put("days", list)
                .put("plan", paid() ? "paid" : "free").put("rate", r).put("summary", summary());
    }

    static double round(double v) { return Math.round(v * 100) / 100.0; }

    /** The widget's lines: today and this month, as charged or as it would be if billed. */
    static java.util.List<String> lines() {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            org.json.JSONObject c = costs();
            String ifBilled = paid() ? "" : " if billed (free tier: ₹0)";
            out.add("Today ₹" + money(c.optDouble("today")) + " · " + c.optLong("requests") + " asks this month");
            out.add("This month ₹" + money(c.optDouble("month")) + ifBilled);
        } catch (org.json.JSONException ignored) { }
        return out;
    }

    static String money(double v) { return v < 10 ? String.format(Locale.ROOT, "%.2f", v) : String.format(Locale.ROOT, "%.0f", v); }
}
