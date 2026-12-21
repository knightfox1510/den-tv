package tv.den.fanhub;

import android.content.Context;
import android.text.format.DateFormat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The morning and evening brief: what's worth knowing now, from what the Fan Hub already has. The weather and air
 * (your widgets), today's matches for your teams and new episodes, birthdays and countdowns in the next week, and
 * in the morning the markets. Spoken by Home when the TV first wakes in the morning or evening, or on "brief me",
 * with the same things as panels on the Holo Home. No key needed.
 */
final class Brief {
    private Brief() {}

    /** {say, items: [{label, text}], evening}. */
    static JSONObject make(Context ctx, long now) throws JSONException {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        boolean evening = cal.get(Calendar.HOUR_OF_DAY) >= 16;
        JSONArray items = new JSONArray();
        StringBuilder say = new StringBuilder();
        List<String[]> lines = Widgets.lines(ctx, "hub", now);
        String weather = first(lines, "WEATHER"), air = first(lines, "AIR QUALITY");
        if (!weather.isEmpty()) { items.put(item("WEATHER", weather)); say.append(spokenWeather(weather)); }
        if (!air.isEmpty()) {
            items.put(item("AIR QUALITY", air));
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})").matcher(air);
            if (m.find()) {
                int aqi = Integer.parseInt(m.group(1));
                say.append(" Air quality is ").append(aqi <= 50 ? "good" : aqi <= 100 ? "moderate" : aqi <= 150 ? "poor" : "unhealthy").append(", at ").append(aqi).append('.');
            }
        }
        // Today's matches for your teams, and new episodes.
        long until = now + (evening ? 10 : 16) * 3600_000L;
        for (Map.Entry<String, List<FanHub.Turn>> e : Store.bySource(ctx).entrySet()) {
            for (FanHub.Turn t : e.getValue()) {
                boolean show = e.getKey().startsWith("show:");
                boolean on = now >= t.start && now < t.end;
                if (t.end <= now || t.start > until) continue;
                String at = DateFormat.getTimeFormat(ctx).format(new Date(t.start));
                String text = show ? (on ? "New episode out now: " : "New episode at " + at + ": ") + t.topLine : t.topLine + (on ? (t.live ? " · live now" : " · on now") : " · " + at);
                items.put(item(show ? "NEW EPISODE" : "TODAY", text));
                say.append(' ').append(show ? (on ? "A new episode of " + t.topLine + " is out." : "A new episode of " + t.topLine + " comes out at " + at + ".")
                        : on ? t.topLine.replace(" v ", " versus ") + (t.live ? " is live now." : " is on now.") : t.topLine.replace(" v ", " versus ") + " starts at " + at + ".");
            }
        }
        // News from the watchlist in the last day and a half: a new episode, a film that just arrived.
        int n = 0;
        for (JSONObject x : Watchlist.news(ctx, now, 36 * 3600_000L)) {
            if (n++ >= 2) break;
            items.put(item("ON YOUR LIST", x.optString("news")));
            say.append(' ').append(x.optString("news"));
        }
        // Birthdays and countdowns within the week.
        for (String[] l : lines) {
            if (!(l[0].equals("COMING UP") || l[0].equals("COUNTDOWN"))) continue;
            String txt = l[1].toLowerCase(Locale.ROOT);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("in (\\d+) days?").matcher(txt);
            boolean soon = txt.contains("today") || txt.contains("tomorrow") || m.find() && Integer.parseInt(m.group(1)) <= 7;
            if (!soon) continue;
            items.put(item(l[0], l[1]));
            say.append(' ').append(l[1].replace("·", ",").trim()).append(l[1].trim().endsWith(".") ? "" : ".");
        }
        if (evening && cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {   // Sunday evening: the week's watching
            String week = More.weekLine(More.week(ctx, now));
            if (!week.isEmpty()) { items.put(item("THIS WEEK", week)); say.append(' ').append(week); }
        }
        if (!evening) {
            String markets = first(lines, "MARKETS");
            if (!markets.isEmpty()) items.put(item("MARKETS", markets));
        }
        if (items.length() == 0) say.append(evening ? " A quiet evening: nothing on my list." : " Nothing on my list today. Add your teams, shows and widgets on the phone and I'll keep you posted.");
        return new JSONObject().put("say", say.toString().trim()).put("items", items).put("evening", evening);
    }

    private static JSONObject item(String label, String text) throws JSONException { return new JSONObject().put("label", label).put("text", text); }

    private static String first(List<String[]> lines, String label) {
        for (String[] l : lines) if (l[0].equals(label)) return l[1];
        return "";
    }

    /** "Thane  31°  Partly cloudy  ·  33° / 26°" as "In Thane it's 31 degrees and partly cloudy." */
    static String spokenWeather(String w) {
        String main = w.split("·")[0].trim().replaceAll("\\s{2,}", "  ");
        String[] parts = main.split("  ");
        if (parts.length >= 3) return "In " + parts[0].trim() + " it's " + parts[1].replace("°", "").trim() + " degrees and " + parts[2].trim().toLowerCase(Locale.ROOT) + ".";
        return main.replace("°", " degrees") + ".";
    }
}
