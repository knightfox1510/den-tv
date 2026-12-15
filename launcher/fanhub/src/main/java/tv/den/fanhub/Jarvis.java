package tv.den.fanhub;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The voice assistant's brain (phone: Remote → Ask): a sentence typed or said into the phone becomes actions on the
 * TV, and an answer Home says out loud (the launcher's DenVoice, through its provider's "say").
 *
 * Common commands are understood here without a key, in English and everyday Hindi or Hinglish: arrows and OK
 * ("down 3"), Back, Home, volume ("volume 12", "awaaz kam"), play and pause, opening an app, searching YouTube or
 * the TV, a sleep timer, goodnight, the score and the time. Anything else goes to Gemini with the TV's apps and
 * looks, which answers with the same actions as JSON, in the language it was asked in.
 */
final class Jarvis {
    static final String L = "content://tv.den.launcher.looks/";
    private static final Uri VOICE = Uri.parse(L + "voice"), LOOKS_URI = Uri.parse(L + "looks"), CURRENT = Uri.parse(L + "current");
    static final List<String> KEYS = List.of("up", "down", "left", "right", "ok", "back", "home");
    static final List<String> MEDIA = List.of("play_pause", "play", "pause", "next", "previous", "rewind", "forward");

    private Jarvis() {}

    // ---- understanding, without a key ---------------------------------------------------------------------------

    /** The sentence cleaned: lower case, no accents or punctuation, no "hey jarvis, please". */
    static String clean(String text, String name) {
        String t = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).trim();
        t = t.replaceAll("[\\p{Punct}&&[^:'-]]+", " ").replaceAll("\\s+", " ").trim();
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT).trim();
        for (int i = 0; i < 3; i++) {
            t = t.replaceAll("^(hey|hi|ok|okay|hello|please|can you|could you|would you|kindly|zara|jara)\\s+", "");
            if (!n.isEmpty() && t.startsWith(n + " ")) t = t.substring(n.length() + 1);
            if (t.startsWith("jarvis ")) t = t.substring(7);
        }
        return t.replaceAll("\\s+(please|plz|na|naa)$", "").trim();
    }

    private static final Pattern NUM = Pattern.compile("(\\d{1,3})");
    private static final Pattern MINUTES = Pattern.compile("(\\d{1,3})\\s*(min|mins|minute|minutes|minat|minute mein)");

    private static int number(String t, int fallback) {
        Matcher m = NUM.matcher(t);
        if (m.find()) return Integer.parseInt(m.group(1));
        String[][] words = {{"one", "1"}, {"two", "2"}, {"three", "3"}, {"four", "4"}, {"five", "5"}, {"six", "6"}, {"seven", "7"}, {"eight", "8"},
                {"nine", "9"}, {"ten", "10"}, {"ek", "1"}, {"do", "2"}, {"teen", "3"}, {"char", "4"}, {"paanch", "5"}, {"twice", "2"}, {"thrice", "3"}};
        for (String[] w : words) if ((" " + t + " ").contains(" " + w[0] + " ")) return Integer.parseInt(w[1]);
        return fallback;
    }

    private static boolean has(String t, String... words) {
        String s = " " + t + " ";
        for (String w : words) if (s.contains(" " + w + " ")) return true;
        return false;
    }

    private static JSONObject act(String what) throws JSONException { return new JSONObject().put("do", what); }

    /** A plan {say, actions, lang} from the rules, or null when the sentence needs Gemini. */
    static JSONObject rules(String raw, String name) throws JSONException {
        String t = clean(raw, name);
        if (t.isEmpty()) return null;
        boolean hindi = has(t, "kholo", "chalao", "lagao", "badhao", "kam", "karo", "band", "dikhao", "awaaz", "aawaz", "awaz", "peeche", "piche", "upar", "neeche", "niche", "shubh", "ratri", "kitna", "kya", "baje", "bajaa", "pe", "par");
        String lang = hindi ? "hi-IN" : "";
        JSONArray a = new JSONArray();
        String say = "";
        int n = number(t, 1);

        if (t.matches("(good ?night|shubh ratri|shubhratri|so jao|sleep well)( .*)?")) {
            a.put(act("goodnight"));
        } else if (MINUTES.matcher(t).find() && has(t, "sleep", "off", "turn", "switch", "band", "timer", "bandh")) {
            Matcher m = MINUTES.matcher(t);
            m.find();
            a.put(act("timer").put("minutes", Math.min(240, Integer.parseInt(m.group(1)))));
        } else if (t.matches("(go to )?sleep|(turn|switch) (the )?(tv )?off|(turn|switch) off( the)?( tv)?|(tv )?band karo|tv bandh karo|power off")) {
            a.put(act("sleep"));
        } else if (has(t, "volume", "awaaz", "aawaz", "awaz", "sound", "louder", "quieter", "mute", "unmute", "chup")) {
            if (has(t, "mute", "unmute", "chup", "silent")) a.put(act("volume").put("how", "mute"));
            else if (t.matches(".*(volume|awaaz|aawaz|awaz|sound)( to| at| ko| set to| pe| par)? \\d{1,3}.*") && !has(t, "up", "down", "badhao", "kam")) a.put(act("volume").put("how", "set").put("value", n));
            else if (has(t, "down", "lower", "less", "decrease", "kam", "quieter", "dheere", "dheema", "reduce")) a.put(act("volume").put("how", "down").put("steps", Math.min(20, n == 1 ? 2 : n)));
            else a.put(act("volume").put("how", "up").put("steps", Math.min(20, n == 1 ? 2 : n)));
        } else if (t.matches("(go |move |press |scroll )?(up|down|left|right|upar|neeche|niche|daaye|baaye|dayen|bayen)( \\w+)*") && t.split(" ").length <= 5
                && !has(t, "volume", "open", "search")) {
            String dir = has(t, "up", "upar") ? "up" : has(t, "down", "neeche", "niche") ? "down" : has(t, "left", "baaye", "bayen") ? "left" : "right";
            a.put(act("key").put("key", dir).put("times", Math.min(20, n)));
        } else if (t.matches("(press |hit )?(ok|okay|select|enter|choose|click)( it| this| that)?")) {
            a.put(act("key").put("key", "ok"));
        } else if (t.matches("(go )?back|peeche|piche|wapas|vapas|go back|back jao|peeche jao")) {
            a.put(act("key").put("key", "back"));
        } else if (t.matches("(go )?(to )?home( screen)?|home jao|home par jao|go home")) {
            a.put(act("key").put("key", "home"));
        } else if (t.matches("(pause|resume|play|stop|ruko|roko|chalu karo)( it| this| the video| the show| video)?")) {
            a.put(act("media").put("key", t.startsWith("pause") || t.startsWith("stop") || t.startsWith("ruko") || t.startsWith("roko") ? "pause" : "play"));
        } else if (t.matches("(next|skip)( episode| video| song| one)?")) {
            a.put(act("media").put("key", "next"));
        } else if (t.matches("(previous|last)( episode| video| song| one)?")) {
            a.put(act("media").put("key", "previous"));
        } else if (t.matches("(rewind|go back \\d+ seconds|back \\d+ seconds)( .*)?")) {
            a.put(act("media").put("key", "rewind"));
        } else if (t.matches("(fast forward|forward|skip ahead)( .*)?")) {
            a.put(act("media").put("key", "forward"));
        } else if (has(t, "score", "scores", "kitna hua", "kya score")) {
            a.put(act("score"));
        } else if (t.matches("what('s| is) the time|time kya hai|kitne baje( hai)?|what time is it|time")) {
            a.put(act("time"));
        } else {
            JSONObject s = search(t);
            if (s != null) a.put(s);
            else {
                Matcher open = Pattern.compile("^(open|launch|start|play|put on|go to|switch to)\\s+(.+)$").matcher(t);
                Matcher hin = Pattern.compile("^(.+?)\\s+(kholo|chalao|lagao|khol do|chala do|laga do|dikhao)$").matcher(t);
                if (open.find()) {
                    String what = open.group(2).replaceAll("^(the|my)\\s+", "").replaceAll("\\s+(app|look|theme)$", "").trim();
                    if (open.group(2).endsWith(" look") || open.group(2).endsWith(" theme")) a.put(act("look").put("name", what));
                    else a.put(act("open").put("app", what));
                } else if (hin.find()) {
                    a.put(act("open").put("app", hin.group(1).replaceAll("\\s+(app|ko)$", "").trim()));
                } else return null;
            }
        }
        return new JSONObject().put("say", say).put("actions", a).put("lang", lang).put("by", "rules");
    }

    /** "search X on youtube", "youtube pe X lagao", "play X on netflix", "find X": a search, or null. */
    static JSONObject search(String t) throws JSONException {
        String[] apps = {"youtube", "netflix", "prime video", "prime", "hotstar", "jiohotstar", "jiocinema", "spotify"};
        Matcher m = Pattern.compile("^(search( for)?|find|look for|play|show me|put on)\\s+(.+?)\\s+(on|in)\\s+(youtube|netflix|prime video|prime|hotstar|jiohotstar|jiocinema|spotify)$").matcher(t);
        if (m.find()) return act("search").put("q", m.group(3)).put("where", where(m.group(5)));
        m = Pattern.compile("^(youtube|netflix|prime|hotstar|spotify)\\s+(pe|par|me|mein)\\s+(.+?)(\\s+(lagao|chalao|dikhao|search karo|dhundo|bajao))?$").matcher(t);
        if (m.find()) return act("search").put("q", m.group(3)).put("where", where(m.group(1)));
        m = Pattern.compile("^(search( for)?|find|look for|google)\\s+(.+)$").matcher(t);
        if (m.find()) {
            String q = m.group(3);
            for (String a : apps) if (q.endsWith(" on " + a) || q.endsWith(" in " + a)) return act("search").put("q", q.substring(0, q.length() - a.length() - 4)).put("where", where(a));
            return act("search").put("q", q).put("where", "tv");
        }
        return null;
    }

    private static String where(String app) {
        switch (app) {
            case "prime": case "prime video": return "prime";
            case "hotstar": case "jiohotstar": case "jiocinema": return "hotstar";
            default: return app;
        }
    }

    // ---- understanding, with Gemini -----------------------------------------------------------------------------

    static String prompt(String text, String name, JSONArray apps, JSONArray looks) {
        return "You are " + (name == null || name.isEmpty() ? "the TV's voice assistant" : name) + ", a witty, polite voice assistant on an Android TV in India. "
                + "Turn the request into actions. Reply ONLY with JSON: {\"say\": short spoken answer (max 20 words, in the language and script "
                + "of the request; Hinglish requests get Hindi in Devanagari), \"lang\": BCP-47 tag of say (e.g. en-IN, hi-IN), \"actions\": [ ... ]}. "
                + "Actions (use only these): {\"do\":\"key\",\"key\":\"up|down|left|right|ok|back|home\",\"times\":n}, "
                + "{\"do\":\"volume\",\"how\":\"up|down|mute|set\",\"steps\":n,\"value\":n}, {\"do\":\"media\",\"key\":\"play|pause|next|previous|rewind|forward\"}, "
                + "{\"do\":\"open\",\"app\":name from the app list}, {\"do\":\"search\",\"q\":text,\"where\":\"youtube|netflix|prime|hotstar|tv\"}, "
                + "{\"do\":\"look\",\"name\":name from the look list}, {\"do\":\"timer\",\"minutes\":n}, {\"do\":\"sleep\"}, {\"do\":\"goodnight\"}, "
                + "{\"do\":\"score\"}, {\"do\":\"time\"}. No actions for small talk: just say something kind and brief. "
                + "Never invent facts like live scores; use {\"do\":\"score\"} for those.\nApps: " + apps + "\nLooks: " + looks + "\nRequest: " + text;
    }

    static JSONObject gemini(String key, String model, String text, String name, JSONArray apps, JSONArray looks) throws IOException, JSONException {
        JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", prompt(text, name, apps, looks))))))
                .put("generationConfig", new JSONObject().put("responseMimeType", "application/json").put("temperature", 0.6));
        JSONObject r = Gemini.post("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent", body.toString(), key, 30_000);
        JSONObject plan = new JSONObject(answer(r));
        return checked(plan).put("by", "gemini");
    }

    static String answer(JSONObject r) {
        JSONArray cands = r.optJSONArray("candidates");
        JSONObject content = cands == null || cands.length() == 0 ? null : cands.optJSONObject(0).optJSONObject("content");
        JSONArray ps = content == null ? null : content.optJSONArray("parts");
        String s = ps == null || ps.length() == 0 ? "" : ps.optJSONObject(0).optString("text");
        return s.trim().replaceAll("^```(json)?|```$", "").trim();
    }

    /** Keeps only actions den-tv knows, with sane numbers; a plan from anywhere goes through this. */
    static JSONObject checked(JSONObject plan) throws JSONException {
        JSONArray out = new JSONArray(), in = plan.optJSONArray("actions");
        for (int i = 0; in != null && i < in.length() && out.length() < 6; i++) {
            JSONObject x = in.optJSONObject(i);
            if (x == null) continue;
            String d = x.optString("do");
            switch (d) {
                case "key": if (KEYS.contains(x.optString("key"))) out.put(act(d).put("key", x.optString("key")).put("times", clamp(x.optInt("times", 1), 1, 20))); break;
                case "volume": {
                    String how = x.optString("how");
                    if (List.of("up", "down", "mute", "set").contains(how)) out.put(act(d).put("how", how).put("steps", clamp(x.optInt("steps", 2), 1, 20)).put("value", clamp(x.optInt("value", 10), 0, 100)));
                    break;
                }
                case "media": if (MEDIA.contains(x.optString("key"))) out.put(act(d).put("key", x.optString("key"))); break;
                case "open": if (!x.optString("app").trim().isEmpty()) out.put(act(d).put("app", cut(x.optString("app"), 60))); break;
                case "search": if (!x.optString("q").trim().isEmpty()) out.put(act(d).put("q", cut(x.optString("q"), 200)).put("where", List.of("youtube", "netflix", "prime", "hotstar", "spotify", "tv").contains(x.optString("where")) ? x.optString("where") : "tv")); break;
                case "look": if (!x.optString("name").trim().isEmpty()) out.put(act(d).put("name", cut(x.optString("name"), 60))); break;
                case "timer": out.put(act(d).put("minutes", clamp(x.optInt("minutes", 30), 1, 240))); break;
                case "sleep": case "goodnight": case "score": case "time": out.put(act(d)); break;
                default: break;
            }
        }
        String lang = plan.optString("lang", "");
        return new JSONObject().put("say", cut(plan.optString("say", ""), 240)).put("lang", lang.matches("[a-z]{2}(-[A-Z]{2})?") ? lang : "").put("actions", out);
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    private static String cut(String s, int max) { String t = s == null ? "" : s.trim(); return t.length() > max ? t.substring(0, max) : t; }

    // ---- doing it -----------------------------------------------------------------------------------------------

    /** Understands and runs a sentence; the phone gets what was done and said. */
    static JSONObject ask(Context ctx, String text) throws JSONException {
        String name = voice(ctx).optString("name", "");
        JSONObject plan = rules(text, name);
        String note = "";
        if (plan == null) {
            String key = Store.geminiKey(ctx);
            if (key.isEmpty()) {
                return new JSONObject().put("ok", false).put("error", "I know arrows, volume, open, search, play/pause, sleep, goodnight, score and time without a key. "
                        + "Add a Gemini key (TV → Keys and live data) for anything else.");
            }
            try { plan = gemini(key, Store.geminiModel(ctx), text, name, appNames(ctx), lookNames(ctx)); }
            catch (IOException | JSONException e) { return new JSONObject().put("ok", false).put("error", "Gemini didn't answer: " + e.getMessage()); }
        }
        JSONArray did = new JSONArray();
        StringBuilder said = new StringBuilder(plan.optString("say", ""));
        boolean hindi = plan.optString("lang", "").startsWith("hi");
        JSONArray actions = plan.optJSONArray("actions");
        for (int i = 0; actions != null && i < actions.length(); i++) {
            JSONObject a = actions.getJSONObject(i);
            String r = run(ctx, a, hindi);
            did.put(new JSONObject().put("do", a.optString("do")).put("result", r));
            if (r.startsWith("say:")) { if (said.length() > 0) said.append(' '); said.append(r.substring(4)); }
            else if (r.startsWith("no:") && plan.optString("say").isEmpty()) { if (said.length() > 0) said.append(' '); said.append(r.substring(3)); }
        }
        String speak = said.toString().trim();
        if (speak.isEmpty() && "rules".equals(plan.optString("by")) && actions != null && actions.length() > 0) speak = "";   // plain commands just happen
        if (!speak.isEmpty()) say(ctx, speak, plan.optString("lang", ""));
        return new JSONObject().put("ok", true).put("said", speak).put("did", did).put("by", plan.optString("by", "gemini")).put("note", note);
    }

    /** Runs one action: "" when done quietly, "say:..." with something to say, "no:..." when it couldn't. */
    static String run(Context ctx, JSONObject a, boolean hindi) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        switch (a.optString("do")) {
            case "key": {
                String k = a.optString("key");
                if (!Helper.on()) return "no:" + (hindi ? "पहले TV पर den-tv helper चालू कीजिए।" : "Turn on the den-tv helper on the TV first.");
                if ("back".equals(k)) return Helper.back() ? "" : "no:Couldn't go back.";
                if ("home".equals(k)) return Helper.home() ? "" : "no:Couldn't go Home.";
                int times = Math.max(1, a.optInt("times", 1));
                for (int i = 0; i < times; i++) {
                    if (!Helper.dpad(k)) return i == 0 ? "no:" + (hindi ? "उधर नहीं जा सकते।" : "Can't move that way here.") : "";
                    if (times > 1) SystemClock.sleep(180);
                }
                return "";
            }
            case "volume": {
                if (am == null) return "no:No volume here.";
                switch (a.optString("how")) {
                    case "mute": am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI); return "";
                    case "set": {
                        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), v = clamp(a.optInt("value"), 0, max);
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, v, AudioManager.FLAG_SHOW_UI);
                        return a.optInt("value") > max ? "say:" + (hindi ? "सबसे ज़्यादा " + max + " है।" : "The most it goes is " + max + ".") : "";
                    }
                    default: {
                        int dir = "down".equals(a.optString("how")) ? AudioManager.ADJUST_LOWER : AudioManager.ADJUST_RAISE;
                        for (int i = 0; i < a.optInt("steps", 2); i++) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, i == 0 ? AudioManager.FLAG_SHOW_UI : 0);
                        return "";
                    }
                }
            }
            case "media": {
                int key;
                switch (a.optString("key")) {
                    case "play": key = KeyEvent.KEYCODE_MEDIA_PLAY; break;
                    case "pause": key = KeyEvent.KEYCODE_MEDIA_PAUSE; break;
                    case "next": key = KeyEvent.KEYCODE_MEDIA_NEXT; break;
                    case "previous": key = KeyEvent.KEYCODE_MEDIA_PREVIOUS; break;
                    case "rewind": key = KeyEvent.KEYCODE_MEDIA_REWIND; break;
                    case "forward": key = KeyEvent.KEYCODE_MEDIA_FAST_FORWARD; break;
                    default: key = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
                }
                long t = SystemClock.uptimeMillis();
                am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0));
                am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, key, 0));
                return "";
            }
            case "open": {
                ResolveInfo app = findApp(ctx, a.optString("app"));
                if (app == null) return "no:" + (hindi ? a.optString("app") + " इस TV पर नहीं है।" : "I can't find " + a.optString("app") + " on this TV.");
                Intent i = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(app.activityInfo.packageName);
                if (i == null) i = ctx.getPackageManager().getLaunchIntentForPackage(app.activityInfo.packageName);
                return i != null && Timers.open(ctx, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) ? "" : "no:Couldn't open it.";
            }
            case "search": {
                String where = a.optString("where", "tv"), q = a.optString("q");
                if ("youtube".equals(where)) return Voice.search(ctx, q, "youtube") != null ? "" : "no:YouTube isn't on the TV.";
                Intent deep = deepSearch(where, q);
                if (deep != null && ctx.getPackageManager().resolveActivity(deep, 0) != null && Timers.open(ctx, deep)) return "";
                return Voice.search(ctx, q, "tv") != null ? "" : "no:Nothing on the TV takes a search.";
            }
            case "look": {
                String[] pick = matchLook(ctx, a.optString("name"));
                if (pick == null) return "no:" + (hindi ? "वह लुक नहीं मिला।" : "I don't know that look.");
                ContentValues v = new ContentValues();
                v.put("look", pick[0]);
                try { ctx.getContentResolver().update(CURRENT, v, null, null); } catch (RuntimeException e) { return "no:Couldn't change the look."; }
                return "say:" + (hindi ? pick[1] + " लगा दिया।" : pick[1] + ", as you wish.");
            }
            case "timer": {
                try { Timers.set(ctx, new JSONObject().put("sleepIn", a.optInt("minutes", 30))); } catch (JSONException ignored) { }
                return "say:" + (hindi ? a.optInt("minutes", 30) + " मिनट में TV बंद हो जाएगा।" : "The TV will sleep in " + a.optInt("minutes", 30) + " minutes.");
            }
            case "sleep": return Helper.sleep() ? "" : "no:" + (hindi ? "पहले TV पर den-tv helper चालू कीजिए।" : "Turn on the den-tv helper on the TV first.");
            case "goodnight": return goodnight(ctx) ? "" : "no:Turn on the den-tv helper on the TV first.";
            case "score": return "say:" + score(ctx, hindi);
            case "time": {
                Calendar c = Calendar.getInstance();
                int h = c.get(Calendar.HOUR_OF_DAY), m = c.get(Calendar.MINUTE);
                String s = (h % 12 == 0 ? 12 : h % 12) + ":" + String.format(Locale.ROOT, "%02d", m) + (h < 12 ? " AM" : " PM");
                return "say:" + (hindi ? "अभी " + s + " बजे हैं।" : "It's " + s + ".");
            }
            default: return "no:";
        }
    }

    /** An app's own search where it takes one by address; null to use the TV's search. */
    static Intent deepSearch(String where, String q) {
        switch (where) {
            case "netflix": return new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.netflix.com/search?q=" + Uri.encode(q))).setPackage("com.netflix.ninja").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            case "spotify": return new Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(q))).setPackage("com.spotify.tv.android").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            default: return null;
        }
    }

    /** Says goodnight on Home, then sends the TV to sleep once it has finished. */
    static boolean goodnight(Context ctx) {
        long ms = 0;
        try {
            Bundle b = ctx.getContentResolver().call(Uri.parse(L), "goodnight", null, null);
            if (b != null) ms = b.getLong("ms", 0);
        } catch (RuntimeException ignored) { }
        if (!Helper.on()) return false;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> { if (!Helper.sleep()) Helper.home(); }, Math.min(12_000, Math.max(300, ms)));
        return true;
    }

    /** Asks Home to say something out loud. */
    static void say(Context ctx, String text, String lang) {
        try {
            Bundle extras = new Bundle();
            extras.putString("lang", lang == null ? "" : lang);
            extras.putString("kind", "reply");
            ctx.getContentResolver().call(Uri.parse(L), "say", text, extras);
        } catch (RuntimeException ignored) { }
    }

    /** The match or episode the Fan Hub follows, as a sentence. */
    static String score(Context ctx, boolean hindi) {
        try (Cursor c = ctx.getContentResolver().query(Uri.parse("content://tv.den.fanhub.games/turns"), null, null, null, null)) {
            long now = System.currentTimeMillis();
            while (c != null && c.moveToNext()) {
                String top = c.getString(c.getColumnIndex("top_line"));
                long start = c.getLong(c.getColumnIndex("start_ms")), end = c.getLong(c.getColumnIndex("end_ms"));
                if (end <= now || top == null || top.isEmpty()) continue;
                String what = top.replace(" v ", " versus ");
                if (now >= start) return hindi ? what + "।" : what + ".";
                long mins = (start - now) / 60_000;
                return hindi ? what + " अभी शुरू नहीं हुआ।" : what + " hasn't started yet; " + (mins < 60 ? "it starts in " + Math.max(1, mins) + " minutes." : "it starts in about " + Math.round(mins / 60.0) + " hours.");
            }
        } catch (RuntimeException ignored) { }
        return hindi ? "अभी कोई मैच नहीं चल रहा।" : "No match on right now. Add your teams on the phone and I'll keep an eye out.";
    }

    static ResolveInfo findApp(Context ctx, String name) {
        PackageManager pm = ctx.getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0);
        String want = simple(name);
        if (want.isEmpty()) return null;
        ResolveInfo best = null;
        int bestScore = 0;
        for (ResolveInfo ri : apps) {
            int s = appScore(want, simple(String.valueOf(ri.loadLabel(pm))), ri.activityInfo.packageName);
            if (s > bestScore) { bestScore = s; best = ri; }
        }
        return best;
    }

    /** How well a spoken name matches an app's name (0 none): exact, starts with, contains, a near spelling. */
    static int appScore(String want, String label, String pkg) {
        if (label.equals(want)) return 100;
        if (label.startsWith(want) || want.startsWith(label)) return 80;
        if (label.contains(want) || want.contains(label)) return 60;
        if (pkg.toLowerCase(Locale.ROOT).contains(want.replace(" ", ""))) return 50;
        if (Gemini.near(want, label)) return 40;
        return 0;
    }

    static String simple(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", "").replaceAll("\\s+", " ").trim();
    }

    private static String[] matchLook(Context ctx, String name) {
        String want = simple(name);
        try (Cursor c = ctx.getContentResolver().query(LOOKS_URI, null, null, null, null)) {
            String[] best = null;
            int bestScore = 0;
            while (c != null && c.moveToNext()) {
                String id = c.getString(0), label = c.getString(1);
                int s = appScore(want, simple(label), id);
                if (s > bestScore) { bestScore = s; best = new String[]{id, label}; }
            }
            return best;
        } catch (RuntimeException e) { return null; }
    }

    private static JSONArray appNames(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        JSONArray out = new JSONArray();
        for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            String l = String.valueOf(ri.loadLabel(pm));
            if (out.length() < 80) out.put(l);
        }
        return out;
    }

    private static JSONArray lookNames(Context ctx) {
        JSONArray out = new JSONArray();
        try (Cursor c = ctx.getContentResolver().query(LOOKS_URI, null, null, null, null)) {
            while (c != null && c.moveToNext() && out.length() < 120) out.put(c.getString(1));
        } catch (RuntimeException ignored) { }
        return out;
    }

    // ---- the voice's settings (kept by Home) and fresh lines ------------------------------------------------------

    /** Home's voice settings as JSON, or {} when this den-tv can't speak yet. */
    static JSONObject voice(Context ctx) {
        JSONObject o = new JSONObject();
        try (Cursor c = ctx.getContentResolver().query(VOICE, null, null, null, null)) {
            while (c != null && c.moveToNext()) o.put(c.getString(0), c.getString(1));
        } catch (RuntimeException | JSONException ignored) { }
        return o;
    }

    static boolean saveVoice(Context ctx, JSONObject in) {
        ContentValues v = new ContentValues();
        for (String k : new String[]{"on", "name", "chat", "vol_day", "vol_night", "night_from", "night_to", "night_mode", "lang"}) {
            if (!in.has(k)) continue;
            Object x = in.opt(k);
            v.put(k, x instanceof Boolean ? ((Boolean) x ? "1" : "0") : String.valueOf(x));
        }
        if (in.optJSONObject("person") != null) v.put("person", in.optJSONObject("person").toString());
        try { return ctx.getContentResolver().update(VOICE, v, null, null) > 0; } catch (RuntimeException e) { return false; }
    }

    private static final String PREFS = "jarvis";

    /** Once a day, with a key and the voice on: fresh lines from Gemini for Home (DenVoice) to mix in. */
    static void tick(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (now - p.getLong("lines_at", 0) < 20 * 3600_000L) return;
        String key = Store.geminiKey(ctx);
        JSONObject v = voice(ctx);
        if (key.isEmpty() || !"1".equals(v.optString("on"))) return;
        p.edit().putLong("lines_at", now).apply();
        try {
            JSONObject lines = freshLines(key, Store.geminiModel(ctx), v.optString("name", ""));
            ContentValues cv = new ContentValues();
            cv.put("lines", lines.toString());
            ctx.getContentResolver().update(VOICE, cv, null, null);
        } catch (IOException | JSONException | RuntimeException ignored) { }
    }

    static String linesPrompt(String name) {
        return "Write fresh, original one-line remarks for " + (name.isEmpty() ? "a TV's voice assistant" : "a TV voice assistant called " + name)
                + ": a dry, witty, warm butler. Each under 14 words, family friendly, no quotes from films. Use these placeholders where useful: "
                + "{greet} (Good morning etc.), {name} (the viewer), {,addr} (adds \", sir\" or nothing; put it before the final full stop), {app} (app name), "
                + "{mins} (how long they watched, e.g. \"two hours\"), {time}. Reply ONLY with JSON: {\"wake\":[8 greetings for when the TV switches on], "
                + "\"open\":[8 remarks when an app opens, using {app}], \"back\":[6 for coming back to Home, may use {app} and {mins}], "
                + "\"back_quick\":[4 for coming back within minutes], \"back_long\":[4 for coming back after hours, using {mins}], \"night\":[5 goodnights]}.";
    }

    static JSONObject freshLines(String key, String model, String name) throws IOException, JSONException {
        JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", linesPrompt(name))))))
                .put("generationConfig", new JSONObject().put("responseMimeType", "application/json").put("temperature", 1.0));
        JSONObject r = Gemini.post("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent", body.toString(), key, 40_000);
        return cleanLines(new JSONObject(answer(r)));
    }

    /** Keeps short plain lines only, for the moments Home knows. */
    static JSONObject cleanLines(JSONObject in) throws JSONException {
        JSONObject out = new JSONObject();
        for (String k : new String[]{"wake", "open", "back", "back_quick", "back_long", "night"}) {
            JSONArray a = in.optJSONArray(k), keep = new JSONArray();
            for (int i = 0; a != null && i < a.length() && keep.length() < 12; i++) {
                String s = a.optString(i, "").trim();
                if (s.isEmpty() || s.length() > 120 || s.contains("<") || s.contains("http")) continue;
                if (k.equals("open") && !s.contains("{app}")) continue;
                keep.put(s);
            }
            out.put(k, keep);
        }
        return out;
    }

    static List<String> placeholders(String s) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("\\{[^}]*\\}").matcher(s);
        while (m.find()) out.add(m.group());
        return out;
    }
}
