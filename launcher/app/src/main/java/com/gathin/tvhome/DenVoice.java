package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * The voice (phone: Remote → Voice assistant). Home speaks with Android's own text-to-speech: a greeting when the TV
 * wakes, a line when you open an app or come back to Home, and goodnight; the Fan Hub hands it answers to say
 * (DenLooksProvider "say"). Off until it is switched on from the phone.
 *
 * It speaks at its own volume (day and night levels) and puts yours back after; at night it can stay silent. How
 * often it talks is the chattiness: quiet (wake and goodnight only), balanced (about one app in three, coming back
 * after 20 minutes or more) or full. Lines come from a pool here, plus fresh ones the Fan Hub writes with Gemini;
 * a line isn't said again within a week while others are left.
 */
final class DenVoice {
    static final String ON = "voice_on", NAME = "voice_name", CHAT = "voice_chat", VOL_DAY = "voice_vol_day", VOL_NIGHT = "voice_vol_night",
            NIGHT_FROM = "voice_night_from", NIGHT_TO = "voice_night_to", NIGHT_MODE = "voice_night_mode", LANG = "voice_lang",
            PEOPLE = "voice_people", LINES = "voice_lines", USED = "voice_used", VOICE = "voice_voice", BRIEF = "voice_brief";
    /** The brief in Gemini's own voice (its best, most natural), even when Google Cloud's voices do the rest. */
    static final String BRIEF_HD = "voice_brief_hd";
    private static volatile boolean hdNext;
    static final List<String> CHATS = List.of("quiet", "balanced", "full");
    static final int DEFAULT_DAY = 12, DEFAULT_NIGHT = 5;
    private static final long WEEK = 7L * 24 * 3600_000;
    private static final Uri TURNS = Uri.parse("content://tv.den.fanhub.games/turns");

    private static TextToSpeech tts;
    private static boolean ready;
    private static final List<String[]> waiting = new ArrayList<>();   // text, language, kind: said once the engine is up
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Random random = new Random();
    private static volatile boolean speaking;
    private static volatile long wordAt;
    private static long lastLineAt;
    private static int restoreTo = -1, setTo = -1;
    private static AudioFocusRequest focus;

    private DenVoice() {}

    static SharedPreferences prefs(Context ctx) { return DenSettings.prefs(ctx); }
    static boolean on(Context ctx) { return prefs(ctx).getBoolean(ON, false); }

    /** 0 when quiet, up to 1 just after each word while speaking: the reactor clock swells with it. */
    private static volatile long heardAt;

    /** A command just came in from the phone (or, later, the mic): the reactor lights up for a couple of seconds. */
    static void heard() { heardAt = SystemClock.uptimeMillis(); }

    private static volatile String heardText = "", doneText = "";
    private static volatile long doneAt;

    /** A command came in, with what was heard (shown on the Holo Home's card for a few seconds). */
    static void heard(String text) {
        heard();
        heardText = text == null ? "" : text.trim();
        doneText = "";
        doneAt = 0;
    }

    /** What came of it ("✓ Volume 10"). */
    static void done(String text) { doneText = text == null ? "" : text.trim(); doneAt = SystemClock.uptimeMillis(); }

    /** {heard, done} while they're fresh (heard for 10 s, done for 8 s after it), else null. */
    static String[] caption() {
        long now = SystemClock.uptimeMillis();
        boolean fresh = heardAt > 0 && now - heardAt < 10_000 || doneAt > 0 && now - doneAt < 8_000;
        if (!fresh || heardText.isEmpty() && doneText.isEmpty()) return null;
        return new String[]{heardText, doneText};
    }

    /** How bright the reactor is: speaking, or just after a command (0 when idle, up to 1). */
    static float glow() {
        float h = (SystemClock.uptimeMillis() - heardAt) / 2500f;
        return Math.max(level(), heardAt == 0 || h >= 1 ? 0 : 0.9f * (1 - h));
    }

    static float level() {
        if (!speaking) return 0;
        float since = (SystemClock.uptimeMillis() - wordAt) / 260f;
        return 0.35f + 0.65f * Math.max(0, 1 - since);
    }

    // ---- events from Home ---------------------------------------------------------------------------------------

    /** The TV woke up: a greeting a moment later, when Home is on screen. */
    private static long wokeAt = -1;

    /** The screen really came on: the next wake greets even if one was said a minute ago. */
    static void screenOn() { wokeAt = -1; }

    private static volatile long welcomeAt;

    /**
     * Welcome home (the Fan Hub saw a phone come back to the Wi-Fi in the evening and woke the TV): the next wake, in
     * the next two minutes, says "Welcome home" and the brief, even if it was said earlier today.
     */
    static void welcome() { welcomeAt = SystemClock.elapsedRealtime(); }

    static boolean welcoming() { return welcomeAt > 0 && SystemClock.elapsedRealtime() - welcomeAt < 120_000L; }

    static void wake(Context ctx) { wake(ctx, false); }

    /** cold: the TV was switched on from off (its start-up plays, about 5 s), so the greeting waits for it. */
    static void wake(Context ctx, boolean cold) {
        if (!on(ctx)) return;
        long now = SystemClock.elapsedRealtime();
        if (wokeAt >= 0 && now - wokeAt < 10 * 60_000L) return;   // Home rebuilt (a change from the phone), not a real wake
        wokeAt = now;
        Context app = ctx.getApplicationContext();
        long sayAt = SystemClock.uptimeMillis() + (cold ? 4200 : 1800);   // when the start-up or wake animation is done
        // The line is put together, and Gemini starts making its sound, straight away, while the animation plays.
        new Thread(() -> {
            String match = matchLine(app, System.currentTimeMillis());
            boolean home = welcoming();
            welcomeAt = 0;
            String greeting = fill(pick(app, home ? "welcome" : cold ? "boot" : "wake"), app, "", 0);
            String brief = briefNow(app, home);   // the first wake of the morning or evening: the brief instead of the match line
            String line = greeting + (!brief.isEmpty() ? " " + brief : match.isEmpty() ? "" : " " + match);
            boolean hd = !brief.isEmpty() && prefs(app).getBoolean(BRIEF_HD, false);
            if (!hd) prepare(app, line);
            main.postAtTime(() -> { hdNext = hd; say(app, line, "", "wake"); }, Math.max(SystemClock.uptimeMillis(), sayAt));
        }).start();
    }

    private static String openLabel = "";
    private static long openAt;

    // ---- the morning and evening brief -------------------------------------------------------------------------------

    private static volatile String[][] briefItems = new String[0][];
    private static volatile long briefUntil;
    private static volatile boolean briefEvening;

    /** The brief's panels for the Holo Home, for 40 seconds: {label, text}. */
    static void showBrief(String itemsJson) {
        try {
            JSONArray a = new JSONArray(itemsJson);
            String[][] out = new String[Math.min(4, a.length())][];
            for (int i = 0; i < out.length; i++) out[i] = new String[]{a.getJSONObject(i).optString("label"), a.getJSONObject(i).optString("text")};
            briefItems = out;
            briefEvening = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) >= 16;
            briefUntil = SystemClock.uptimeMillis() + 40_000;
        } catch (JSONException ignored) { }
    }

    /** {title, items} while the brief is up, else null. */
    static Object[] brief() {
        if (SystemClock.uptimeMillis() > briefUntil || briefItems.length == 0) return null;
        return new Object[]{briefEvening ? "EVENING BRIEF" : "MORNING BRIEF", briefItems};
    }

    /**
     * The brief to say on this wake, or "": the first wake of the morning (5 to 12) or of the evening (from 4 pm), as
     * set on the phone (both, morning, evening or off). The Fan Hub puts it together; Home shows its panels.
     */
    static String briefNow(Context app) { return briefNow(app, false); }

    /** again: welcome home, when the brief is said even if it was said earlier (still only when it is on for now). */
    static String briefNow(Context app, boolean again) {
        SharedPreferences p = prefs(app);
        String when = p.getString(BRIEF, "both");
        Calendar c = Calendar.getInstance();
        int h = c.get(Calendar.HOUR_OF_DAY);
        String slot = h >= 5 && h < 12 ? "morning" : h >= 16 && h < 23 ? "evening" : "";
        if (slot.isEmpty() || when.equals("off") || !when.equals("both") && !when.equals(slot)) return "";
        String key = "brief_" + slot, today = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(c.getTime());
        if (!again && today.equals(p.getString(key, ""))) return "";
        try {
            Bundle r = app.getContentResolver().call(FANHUB_VOICE, "brief", null, null);
            if (r == null || r.getString("json") == null) return "";
            JSONObject b = new JSONObject(r.getString("json"));
            p.edit().putString(key, today).apply();
            JSONArray items = b.optJSONArray("items");
            if (items != null) showBrief(items.toString());
            return b.optString("say");
        } catch (RuntimeException | JSONException e) { return ""; }
    }

    /** An app was opened from Home. */
    private static volatile String openPkg = "";

    /** The app opened from Home last ("" before any). */
    static String lastOpened() { return openPkg; }

    /** Jarvis is speaking now (Home's own sound, not an app's). */
    static boolean speakingNow() { return speaking; }

    static void opened(Context ctx, String pkg, String label) {
        openPkg = pkg == null ? "" : pkg;
        openLabel = label == null ? "" : label;
        openAt = SystemClock.elapsedRealtime();
        if (!on(ctx) || !chatty(chat(ctx), "open", 0, random.nextFloat(), SystemClock.uptimeMillis() - lastLineAt)) return;
        say(ctx, fill(pick(ctx, poolFor(pkg)), ctx, label, 0), "", "open");
    }

    /** Home is in front again (not a wake): a line about the app it opened, if it opened one in the last 6 hours. */
    static void cameBack(Context ctx) {
        if (openAt == 0) return;
        long ms = SystemClock.elapsedRealtime() - openAt;
        openAt = 0;
        if (ms < 15_000 || ms > 6 * 3600_000L) return;
        back(ctx, openLabel, ms / 60_000);
    }

    /** The TV woke: whatever was opened before it slept doesn't count as coming back. */
    static void forget() { openAt = 0; }

    /** Home is back after an app: minutes is how long the app was open. */
    static void back(Context ctx, String label, long minutes) {
        if (!on(ctx) || !chatty(chat(ctx), "back", minutes, random.nextFloat(), SystemClock.uptimeMillis() - lastLineAt)) return;
        Context app = ctx.getApplicationContext();
        new Thread(() -> {
            String match = matchLine(app, System.currentTimeMillis());
            String pool = minutes >= 90 ? "back_long" : minutes < 5 ? "back_quick" : "back";
            String line = fill(pick(app, pool), app, label, minutes) + (match.isEmpty() || !match.contains("live") ? "" : " " + match);
            main.post(() -> say(app, line, "", "back"));
        }).start();
    }

    /** Goodnight (a remote button, the phone or "goodnight"): returns about how long it will take, in ms. */
    static long goodnight(Context ctx) {
        if (!on(ctx)) return 0;
        String line = fill(pick(ctx, "night"), ctx, "", 0);
        say(ctx, line, "", "night");
        return 1200 + line.length() * 70L;
    }

    // ---- choosing what to say -----------------------------------------------------------------------------------

    static String chat(Context ctx) {
        String c = prefs(ctx).getString(CHAT, "balanced");
        return CHATS.contains(c) ? c : "balanced";
    }

    /**
     * Whether to speak for an app opened or Home coming back. roll is 0..1 (random), sinceLast how long since the last
     * line in ms: never two lines within 20 seconds.
     */
    static boolean chatty(String chat, String event, long minutes, float roll, long sinceLast) {
        if (sinceLast < 20_000) return false;
        switch (chat) {
            case "full": return !"back".equals(event) || minutes >= 1;
            case "quiet": return false;
            default: return "open".equals(event) ? roll < 0.34f : minutes >= 20;
        }
    }

    /** How the voice calls the person watching: "sir", "ma'am", their name, or nothing (""). */
    static String address(Context ctx) {
        DenPeople.Person p = DenPeople.current(ctx);
        JSONObject me = person(ctx, p == null ? "" : p.id);
        String a = me.optString("address", "");
        if ("name".equals(a)) return p == null ? "" : p.name;
        return a;
    }

    /** The person's own voice settings (address, lang, simple, tiles) by their id; "" is the TV's. */
    static JSONObject person(Context ctx, String id) {
        try {
            JSONObject o = new JSONObject(prefs(ctx).getString(PEOPLE, "{}")).optJSONObject(id == null ? "" : id);
            return o == null ? new JSONObject() : o;
        } catch (JSONException e) { return new JSONObject(); }
    }

    static String lang(Context ctx) {
        DenPeople.Person p = DenPeople.current(ctx);
        String own = person(ctx, p == null ? "" : p.id).optString("lang", "");
        return own.isEmpty() ? prefs(ctx).getString(LANG, "en-IN") : own;
    }

    private static String poolFor(String pkg) {
        String p = pkg == null ? "" : pkg;
        if (p.contains("youtube")) return "open_youtube";
        if (p.contains("netflix")) return "open_netflix";
        if (p.contains("hotstar") || p.contains("jiocinema") || p.contains("fancode") || p.contains("sonyliv")) return "open_sport";
        if (p.contains("spotify") || p.contains("music") || p.contains("gaana") || p.contains("saavn")) return "open_music";
        if (p.contains("amazon") || p.contains("primevideo")) return "open_prime";
        if (p.contains("settings")) return "open_settings";
        return "open";
    }

    /** A line from the pool (the Fan Hub's fresh ones first in the mix), not one said in the last week if any is left. */
    static String pick(Context ctx, String pool) {
        boolean hindi = lang(ctx).startsWith("hi");
        List<String> all = new ArrayList<>(DenVoiceLines.get(hindi ? pool + "_hi" : pool));
        if (all.isEmpty() && hindi && pool.startsWith("open_")) all.addAll(DenVoiceLines.get("open_hi"));
        if (all.isEmpty()) all.addAll(DenVoiceLines.get(pool));
        if (!hindi) {
            try {
                JSONObject fresh = new JSONObject(prefs(ctx).getString(LINES, "{}"));
                if (System.currentTimeMillis() - fresh.optLong("at", 0) < 3L * 24 * 3600_000) {
                    JSONArray a = fresh.optJSONArray(pool.startsWith("open_") ? "open" : pool);
                    for (int i = 0; a != null && i < a.length(); i++) if (!a.optString(i).isEmpty()) all.add(a.optString(i));
                }
            } catch (JSONException ignored) { }
        }
        if (all.isEmpty()) all.addAll(DenVoiceLines.get("open"));
        JSONObject used;
        try { used = new JSONObject(prefs(ctx).getString(USED, "{}")); } catch (JSONException e) { used = new JSONObject(); }
        String line = choose(all, used, System.currentTimeMillis(), random);
        try {
            used.put(String.valueOf(line.hashCode()), System.currentTimeMillis());
            if (used.length() > 400) used = trim(used, System.currentTimeMillis());
            prefs(ctx).edit().putString(USED, used.toString()).apply();
        } catch (JSONException ignored) { }
        return line;
    }

    /** One of the lines not said within a week (by their hash in used), else the one said longest ago. */
    static String choose(List<String> lines, JSONObject used, long now, Random r) {
        List<String> fresh = new ArrayList<>();
        String oldest = lines.get(0);
        long oldestAt = Long.MAX_VALUE;
        for (String l : lines) {
            long at = used.optLong(String.valueOf(l.hashCode()), 0);
            if (now - at > WEEK) fresh.add(l);
            if (at < oldestAt) { oldestAt = at; oldest = l; }
        }
        return fresh.isEmpty() ? oldest : fresh.get(r.nextInt(fresh.size()));
    }

    private static JSONObject trim(JSONObject used, long now) throws JSONException {
        JSONObject out = new JSONObject();
        for (java.util.Iterator<String> it = used.keys(); it.hasNext(); ) {
            String k = it.next();
            if (now - used.optLong(k) < WEEK) out.put(k, used.optLong(k));
        }
        return out;
    }

    /** Fills a line: {name}, {addr}, {,addr} (", sir" or nothing), {greet}, {app}, {time} and {mins}. */
    static String fill(String line, Context ctx, String app, long minutes) {
        DenPeople.Person p = DenPeople.current(ctx);
        String name = p != null && !p.guest && !p.name.isEmpty() ? p.name : DenSettings.prefs(ctx).getString(DenSettings.NAME, "");
        Calendar now = Calendar.getInstance();
        line = line.replace("{day}", new java.text.SimpleDateFormat("EEEE", Locale.ENGLISH).format(now.getTime()));
        return fill(line, name, address(ctx), app, minutes, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), lang(ctx).startsWith("hi"));
    }

    static String fill(String line, String name, String addr, String app, long minutes, int hour, int minute, boolean hindi) {
        String a = addr == null ? "" : addr.trim();
        String greet = hindi ? (hour < 12 ? "सुप्रभात" : hour < 17 ? "नमस्ते" : "शुभ संध्या")
                : hour < 5 ? "Good evening" : hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening";
        String time = (hour % 12 == 0 ? 12 : hour % 12) + (minute == 0 ? "" : ":" + String.format(Locale.ROOT, "%02d", minute)) + (hour < 12 ? " AM" : " PM");
        String s = line.replace("{,addr}", a.isEmpty() ? "" : ", " + a).replace("{addr}", a)
                .replace("{name}", name == null || name.isEmpty() ? a : name).replace("{greet}", greet)
                .replace("{app}", app == null || app.isEmpty() ? (hindi ? "यह ऐप" : "that") : app)
                .replace("{time}", time).replace("{mins}", duration(minutes, hindi));
        return s.replace(" ,", ",").replace("  ", " ").replace(", .", ".").replace(", !", "!").replace(", ?", "?").trim();
    }

    static String duration(long minutes, boolean hindi) {
        long h = minutes / 60, m = minutes % 60;
        if (hindi) return (h > 0 ? h + " घंटे " : "") + (m > 0 || h == 0 ? m + " मिनट" : "").trim();
        String hs = h == 1 ? "an hour" : h + " hours", ms = m == 1 ? "a minute" : m + " minutes";
        if (h == 0) return ms;
        return m == 0 ? hs : hs + " and " + ms;
    }

    /** The next match or episode from the Fan Hub, as a sentence: live now, or starting within six hours. */
    static String matchLine(Context ctx, long now) {
        try (Cursor c = ctx.getContentResolver().query(TURNS, null, null, null, null)) {
            if (c == null) return "";
            int top = c.getColumnIndex("top_line"), word = c.getColumnIndex("word"), start = c.getColumnIndex("start_ms"),
                    end = c.getColumnIndex("end_ms"), live = c.getColumnIndex("live");
            boolean hindi = lang(ctx).startsWith("hi");
            while (c.moveToNext()) {
                String l = matchSentence(c.getString(top), word < 0 ? "" : c.getString(word), c.getLong(start), c.getLong(end),
                        live < 0 ? -1 : c.getInt(live), now, hindi);
                if (!l.isEmpty()) return l;
            }
        } catch (RuntimeException ignored) { }
        return "";
    }

    static String matchSentence(String top, String word, long start, long end, int live, long now, boolean hindi) {
        if (top == null || top.isEmpty() || end <= now) return "";
        String what = spoken(top);
        if (GameDay.live(word, start, end, live, now)) {
            boolean score = top.matches(".*\\d+/\\d+.*");
            return hindi ? what + (score ? "।" : " अभी लाइव है।") : score ? "Live score: " + what + "." : what + " is live right now.";
        }
        if ("New episode".equals(word) && now >= start) return hindi ? top + " का नया एपिसोड आ गया है।" : "A new episode of " + top + " is out.";
        if (now < start && start - now < 6 * 3600_000L && (GameDay.match(word) || word == null || word.isEmpty())) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(start);
            int h = c.get(Calendar.HOUR_OF_DAY), m = c.get(Calendar.MINUTE);
            String at = (h % 12 == 0 ? 12 : h % 12) + (m == 0 ? "" : ":" + String.format(Locale.ROOT, "%02d", m)) + (h < 12 ? " AM" : " PM");
            long mins = (start - now) / 60_000;
            return hindi ? what + " " + at + " बजे शुरू होगा।" : mins < 60 ? what + " starts in " + Math.max(1, mins) + " minutes." : what + " starts at " + at + ".";
        }
        return "";
    }

    /** A Fan Hub line as it sounds: "v" as versus, "144/3 (30)" as "144 for 3 after 30 overs". */
    static String spoken(String top) {
        return top.replace(" v ", " versus ").replace(" vs ", " versus ")
                .replaceAll("(\\d+)/(\\d+)", "$1 for $2").replaceAll("\\((\\d+(\\.\\d)?)\\)", "after $1 overs").replaceAll("\\s{2,}", " ").trim();
    }

    // ---- night and volume ---------------------------------------------------------------------------------------

    /** Minutes since midnight from "HH:MM" (or the fallback). */
    static int minutes(String hhmm, int fallback) {
        try {
            String[] p = hhmm.split(":");
            int h = Integer.parseInt(p[0].trim()), m = Integer.parseInt(p[1].trim());
            return h >= 0 && h < 24 && m >= 0 && m < 60 ? h * 60 + m : fallback;
        } catch (RuntimeException e) { return fallback; }
    }

    /** Whether now (minutes since midnight) is in the night window, which may run past midnight. */
    static boolean night(int now, int from, int to) {
        if (from == to) return false;
        return from < to ? now >= from && now < to : now >= from || now < to;
    }

    static boolean nightNow(Context ctx) {
        Calendar c = Calendar.getInstance();
        SharedPreferences p = prefs(ctx);
        return night(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE), minutes(p.getString(NIGHT_FROM, "23:00"), 23 * 60), minutes(p.getString(NIGHT_TO, "07:00"), 7 * 60));
    }

    /** The volume step to speak at, out of max: the day or night level, never above the TV's maximum. */
    static int level(int wanted, int max) { return Math.max(1, Math.min(max, wanted)); }

    // ---- speaking -----------------------------------------------------------------------------------------------

    /** kind: wake, open, back, night, reply or test. At night with "silent", only replies and tests are said. */
    static void say(Context ctx, String raw, String language, String kind) { say(ctx, raw, language, kind, null); }

    /** voice: a voice's name to try it out ("" or null: the chosen one). */
    static void say(Context ctx, String raw, String language, String kind, String voice) {
        // Never read a placeholder out ("{name}"): whatever wasn't filled in is dropped.
        final String text = raw == null ? null : raw.replaceAll("\\{[^}]{0,12}\\}", "").replaceAll(" +([,.!?])", "$1").replaceAll("\\s{2,}", " ").replaceAll("^[,. ]+", "").trim();
        if (text == null || text.isEmpty()) return;
        Context app = ctx.getApplicationContext();
        boolean asked = "reply".equals(kind) || "test".equals(kind);
        if (!asked && !on(app)) return;
        // Muted (or turned right down) on purpose: Jarvis doesn't unmute the TV. The words show on Home instead, and
        // a reply shows on the phone that asked; only the phone's "Hear it" test still plays.
        if (!"test".equals(kind) && muted(app)) {
            lastLine = text;
            if (!asked) done("🔇 " + text);
            return;
        }
        if (!asked && nightNow(app) && "silent".equals(prefs(app).getString(NIGHT_MODE, "quiet"))) return;
        String lang = language == null || language.isEmpty() ? lang(app) : language;
        String want = voice != null && !voice.isEmpty() ? voice : prefs(app).getString(VOICE, "");
        if (want.startsWith("gemini:")) {   // Gemini's voice doesn't need the TV's speech engine: no waiting for it to start
            main.post(() -> { lastLineAt = SystemClock.uptimeMillis(); lastLine = text; speakGemini(app, text, lang, want.substring(7)); });
            return;
        }
        main.post(() -> {
            lastLineAt = SystemClock.uptimeMillis();
            if (tts == null) {
                waiting.add(new String[]{text, lang, kind, voice});
                startEngine(app);
                return;
            }
            if (!ready) { waiting.add(new String[]{text, lang, kind, voice}); return; }
            speakNow(app, text, lang, voice);
        });
    }

    /**
     * The TV's voices for a language, as JSON {starting, engine, voices: [{name, label, network, installed}]}. The
     * first call starts the engine and says "starting"; ask again a moment later.
     */
    static String voices(Context ctx, String lang) {
        Context app = ctx.getApplicationContext();
        if (tts == null || !ready) {
            if (tts == null) main.post(() -> startEngine(app));
            return "{\"starting\":true,\"voices\":[]}";
        }
        try {
            Locale want = Locale.forLanguageTag(lang == null || lang.isEmpty() ? lang(app) : lang);
            JSONArray out = new JSONArray();
            List<android.speech.tts.Voice> list = new ArrayList<>(tts.getVoices());
            list.sort((a, b) -> a.getName().compareTo(b.getName()));
            int n = 0;
            for (android.speech.tts.Voice v : list) {
                Locale l = v.getLocale();
                if (!l.getLanguage().equals(want.getLanguage()) || !want.getCountry().isEmpty() && !l.getCountry().equals(want.getCountry())) continue;
                boolean installed = v.getFeatures() == null || !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
                String gender = v.getFeatures() == null ? "" : v.getFeatures().contains("male") ? "male" : v.getFeatures().contains("female") ? "female" : "";
                n++;
                out.put(new JSONObject().put("name", v.getName()).put("label", "Voice " + n + (gender.isEmpty() ? "" : " (" + gender + ")")
                        + (v.isNetworkConnectionRequired() ? " · online" : "")).put("installed", installed).put("network", v.isNetworkConnectionRequired()));
            }
            return new JSONObject().put("starting", false).put("engine", tts.getDefaultEngine()).put("voices", out).put("chosen", prefs(app).getString(VOICE, "")).toString();
        } catch (JSONException | RuntimeException e) {
            return "{\"starting\":false,\"voices\":[]}";
        }
    }

    private static void startEngine(Context app) {
        if (tts != null) return;
        tts = new TextToSpeech(app, status -> main.post(() -> {
            ready = status == TextToSpeech.SUCCESS;
            if (!ready) { tts = null; waiting.clear(); return; }
            tts.setOnUtteranceProgressListener(progress(app));
            for (String[] w : waiting) if (w[0] != null) speakNow(app, w[0], w[1], w[3]);
            waiting.clear();
        }));
    }

    /** Whether the TV can speak (false until the engine has started once and when it is missing). */
    static boolean engineOk() { return tts != null && ready; }

    private static volatile String lastLine = "";

    /** What the voice said last (the Holo Home shows it). */
    static String lastLine() { return lastLine; }

    private static void speakNow(Context app, String text, String lang, String tryVoice) {
        lastLine = text;
        Locale loc = Locale.forLanguageTag(lang);
        int ok = tts.isLanguageAvailable(loc);
        tts.setLanguage(ok >= TextToSpeech.LANG_AVAILABLE ? loc : Locale.forLanguageTag("en-IN"));
        // The chosen voice (or the one being tried), when it speaks this line's language.
        String want = tryVoice != null && !tryVoice.isEmpty() ? tryVoice : prefs(app).getString(VOICE, "");
        if (want.startsWith("gemini:")) { speakGemini(app, text, lang, want.substring(7)); return; }
        if (!want.isEmpty()) {
            try {
                for (android.speech.tts.Voice v : tts.getVoices()) {
                    if (v.getName().equals(want) && v.getLocale().getLanguage().equals(loc.getLanguage())) { tts.setVoice(v); break; }
                }
            } catch (RuntimeException ignored) { }   // some engines throw while listing
        }
        DenPeople.Person p = DenPeople.current(app);
        boolean simple = person(app, p == null ? "" : p.id).optBoolean("simple", false);
        tts.setSpeechRate(simple ? 0.85f : 1f);
        tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
        volumeUp(app);
        Bundle b = new Bundle();
        b.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC);
        tts.speak(text, TextToSpeech.QUEUE_ADD, b, "den-" + SystemClock.uptimeMillis());
    }

    // ---- Gemini's voices (through the Fan Hub, which holds the key) ------------------------------------------------

    private static final Uri FANHUB_VOICE = Uri.parse("content://tv.den.fanhub.voice");
    private static final java.util.concurrent.ExecutorService geminiLine = java.util.concurrent.Executors.newSingleThreadExecutor();

    /**
     * Says a line in one of Gemini's voices: the Fan Hub makes the sound (cached here, so a line said again plays at
     * once), Home plays it at the voice's volume, and the reactor glows with how loud it is. With no key, no internet
     * or an old Fan Hub, the TV's own voice says it instead.
     */
    private static void speakGemini(Context app, String text, String lang, String voice) {
        geminiLine.execute(() -> {
            // Google Cloud's voices: sentence by sentence, the first back quickly and playing while the rest is made.
            // Gemini's: the whole line in one go (it allows only a few a minute). Gemini resting after its limit, or
            // no key: the TV's own voice, at once.
            String engine = engine(app);
            boolean hd = hdNext;
            hdNext = false;
            List<String> parts = "cloud".equals(engine) && !hd ? chunks(text) : List.of(text);
            List<java.util.concurrent.Future<byte[]>> sounds = new ArrayList<>();
            boolean cachedAll = true;
            for (String part : parts) cachedAll &= cacheFile(app, part, voice, lang).isFile();
            if (!cachedAll && !"cloud".equals(engine) && !"gemini".equals(engine)) parts = List.of(text);
            else for (String part : parts) sounds.add(fetch(app, part, voice, lang, hd));
            int failedAt = sounds.isEmpty() ? 0 : play(app, sounds);
            List<String> said = parts;
            if (failedAt < 0) return;
            String rest = String.join(" ", said.subList(failedAt, said.size()));   // the TV's own voice for what wasn't made
            main.post(() -> {
                if (tts == null) { waiting.add(new String[]{rest, lang, "reply", "own"}); startEngine(app); return; }
                if (ready) { setOwnVoice(lang); speakPlain(app, rest); }
            });
        });
    }

    /** Starts making a line's sound now (Gemini's voice only), so saying it a moment later is quick. */
    static void prepare(Context app, String raw) {
        String want = prefs(app).getString(VOICE, "");
        if (raw == null || !want.startsWith("gemini:") || !on(app)) return;
        String text = raw.replaceAll("\\{[^}]{0,12}\\}", "").replaceAll(" +([,.!?])", "$1").replaceAll("\\s{2,}", " ").replaceAll("^[,. ]+", "").trim();
        String engine = engine(app);
        if ("cloud".equals(engine)) for (String part : chunks(text)) fetch(app, part, want.substring(7), lang(app));
        else if ("gemini".equals(engine)) fetch(app, text, want.substring(7), lang(app));
    }

    private static volatile String engine = "";
    private static volatile long engineAt;

    /** Which voice the Fan Hub will use: "cloud", "gemini", "resting" or "none"; asked at most every 20 seconds. */
    static String engine(Context app) {
        long now = SystemClock.uptimeMillis();
        if (!engine.isEmpty() && now - engineAt < 20_000) return engine;
        String e = "gemini";   // an older Fan Hub doesn't say
        try {
            Bundle r = app.getContentResolver().call(FANHUB_VOICE, "engine", null, null);
            if (r != null && r.getString("engine") != null) e = r.getString("engine");
        } catch (RuntimeException ignored) { }
        engine = e;
        engineAt = now;
        return e;
    }

    /** A line in parts: the first sentence on its own (quick to make), then the rest in pieces of about 200 letters. */
    static List<String> chunks(String text) {
        List<String> out = new ArrayList<>();
        String[] sentences = text.trim().split("(?<=[.!?\u0964])\\s+");
        StringBuilder cur = new StringBuilder();
        for (String sn : sentences) {
            if (sn.isEmpty()) continue;
            if (out.isEmpty() && cur.length() == 0) { out.add(sn); continue; }
            // Each part under about 200 letters: about 13 seconds of sound, well inside what one call between apps can carry.
            if (cur.length() > 0 && cur.length() + sn.length() > 200) { out.add(cur.toString()); cur = new StringBuilder(); }
            if (cur.length() > 0) cur.append(' ');
            cur.append(sn);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static final java.util.concurrent.ExecutorService fetchers = java.util.concurrent.Executors.newFixedThreadPool(3);
    private static final java.util.Map<String, java.util.concurrent.Future<byte[]>> making = new java.util.concurrent.ConcurrentHashMap<>();

    /** A part's sound: from the cache, from one already being made, or made now by the Fan Hub. Null inside when it can't. */
    private static java.util.concurrent.Future<byte[]> fetch(Context app, String text, String voice, String lang) { return fetch(app, text, voice, lang, false); }

    /** hd: Gemini's own voice first (the brief, when chosen), Google Cloud's after. */
    private static java.util.concurrent.Future<byte[]> fetch(Context app, String text, String voice, String lang, boolean hd) {
        String k = voice + "|" + lang + "|" + text + (hd ? "|hd" : "");
        return making.computeIfAbsent(k, kk -> fetchers.submit(() -> {
            try {
                byte[] pcm = cached(app, text, voice, lang);
                if (pcm != null) return pcm;
                Bundle extras = new Bundle();
                extras.putString("voice", voice);
                extras.putString("lang", lang);
                if (hd) extras.putBoolean("hd", true);
                Bundle r = app.getContentResolver().call(FANHUB_VOICE, "tts", text, extras);
                if (r == null) return null;
                if ("resting".equals(r.getString("error"))) { engine = "resting"; engineAt = SystemClock.uptimeMillis(); }
                pcm = r.getByteArray("pcm");
                android.os.ParcelFileDescriptor pipe = r.getParcelable("pipe");
                if (pcm == null && pipe != null) {   // a long line comes through a pipe
                    try (java.io.InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(pipe)) {
                        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream(Math.max(0, r.getInt("length", 0)));
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                        pcm = b.toByteArray();
                    } catch (java.io.IOException e) { pcm = null; }
                }
                if (pcm == null || pcm.length == 0) {
                    if (r.getString("error") != null && r.getString("error").contains("429")) { engine = "resting"; engineAt = SystemClock.uptimeMillis(); }
                    return null;
                }
                store(app, text, voice, lang, pcm);
                return pcm;
            } catch (RuntimeException e) {
                return null;
            } finally {
                main.postDelayed(() -> making.remove(kk), 30_000);
            }
        }));
    }

    private static void setOwnVoice(String lang) {
        Locale loc = Locale.forLanguageTag(lang);
        tts.setLanguage(tts.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE ? loc : Locale.forLanguageTag("en-IN"));
    }

    private static void speakPlain(Context app, String text) {
        volumeUp(app);
        Bundle b = new Bundle();
        b.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC);
        tts.speak(text, TextToSpeech.QUEUE_ADD, b, "den-" + SystemClock.uptimeMillis());
    }

    private static java.io.File cacheFile(Context app, String text, String voice, String lang) {
        java.io.File dir = new java.io.File(app.getCacheDir(), "voice");
        if (!dir.isDirectory()) dir.mkdirs();
        return new java.io.File(dir, Integer.toHexString((voice + "|" + lang + "|" + text).hashCode()) + ".pcm");
    }

    private static byte[] cached(Context app, String text, String voice, String lang) {
        java.io.File f = cacheFile(app, text, voice, lang);
        if (!f.isFile()) return null;
        try { f.setLastModified(System.currentTimeMillis()); return java.nio.file.Files.readAllBytes(f.toPath()); }
        catch (java.io.IOException | RuntimeException e) { return null; }
    }

    /** Keeps the newest 300 lines. */
    private static void store(Context app, String text, String voice, String lang, byte[] pcm) {
        try {
            java.nio.file.Files.write(cacheFile(app, text, voice, lang).toPath(), pcm);
            java.io.File[] all = new java.io.File(app.getCacheDir(), "voice").listFiles();
            if (all != null && all.length > 300) {
                java.util.Arrays.sort(all, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
                for (int i = 0; i < all.length - 300; i++) all[i].delete();
            }
        } catch (java.io.IOException | RuntimeException ignored) { }
    }

    /**
     * Plays the parts (16-bit mono PCM at 24 kHz) one after another on one track, each as soon as it is ready, a
     * twentieth of a second at a time, glowing with the loudness. Returns -1, or the part that couldn't be made.
     */
    private static int play(Context app, List<java.util.concurrent.Future<byte[]>> parts) {
        int rate = 24_000, failed = -1;
        android.media.AudioTrack track = null;
        try {
            for (int k = 0; k < parts.size(); k++) {
                byte[] pcm;
                try { pcm = parts.get(k).get(25, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception e) { pcm = null; }
                if (pcm == null) { failed = k; break; }
                if (track == null) { main.post(() -> volumeUp(app)); track = open(rate); track.play(); speaking = true; }
                write(track, pcm, rate);
            }
            if (track != null) SystemClock.sleep(250);   // the last of it out of the buffer
        } catch (RuntimeException ignored) {
        } finally {
            if (track != null) {
                try { track.stop(); } catch (RuntimeException ignored) { }
                track.release();
                speaking = false;
                main.post(() -> volumeBack(app));
            }
        }
        return failed;
    }

    private static android.media.AudioTrack open(int rate) {
        int min = android.media.AudioTrack.getMinBufferSize(rate, android.media.AudioFormat.CHANNEL_OUT_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT);
        return new android.media.AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new android.media.AudioFormat.Builder().setSampleRate(rate).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Math.max(min, rate / 5)).setTransferMode(android.media.AudioTrack.MODE_STREAM).build();
    }

    private static void write(android.media.AudioTrack track, byte[] pcm, int rate) {
        int chunk = rate / 20 * 2;
        for (int off = 0; off < pcm.length; off += chunk) {
            int n = Math.min(chunk, pcm.length - off) & ~1;
            if (n <= 0) break;
            double sum = 0;
            for (int i = off; i + 1 < off + n; i += 2) { int v = (short) ((pcm[i] & 0xff) | (pcm[i + 1] << 8)); sum += (double) v * v; }
            if (Math.sqrt(sum / (n / 2.0)) > 1200) wordAt = SystemClock.uptimeMillis();
            track.write(pcm, off, n);
        }
    }

    private static UtteranceProgressListener progress(Context app) {
        return new UtteranceProgressListener() {
            @Override public void onStart(String id) { speaking = true; wordAt = SystemClock.uptimeMillis(); }
            @Override public void onRangeStart(String id, int start, int end, int frame) { wordAt = SystemClock.uptimeMillis(); }
            @Override public void onDone(String id) { finished(app); }
            @Override public void onError(String id) { finished(app); }
            @Override public void onStop(String id, boolean interrupted) { finished(app); }
        };
    }

    private static void finished(Context app) {
        main.postDelayed(() -> {
            if (tts != null && tts.isSpeaking()) return;
            speaking = false;
            volumeBack(app);
        }, 300);
    }

    /** Sets the TV to the voice's level for the line (keeping what it was), and ducks whatever is playing. */
    /** The TV is muted, or its volume is at 0: someone wants quiet. */
    static boolean muted(Context app) {
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        try { return am.isStreamMute(AudioManager.STREAM_MUSIC) || am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0; }
        catch (RuntimeException e) { return false; }
    }

    private static void volumeUp(Context app) {
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        if (focus == null && android.os.Build.VERSION.SDK_INT >= 26) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build()).build();
            am.requestAudioFocus(focus);
        }
        if (am.isVolumeFixed() || restoreTo >= 0 || muted(app)) return;   // never unmute: setting a volume would
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            SharedPreferences p = prefs(app);
            int want = level(nightNow(app) ? p.getInt(VOL_NIGHT, DEFAULT_NIGHT) : p.getInt(VOL_DAY, DEFAULT_DAY), max);
            int now = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (now == want) return;
            restoreTo = now;
            setTo = want;
            am.setStreamVolume(AudioManager.STREAM_MUSIC, want, 0);
        } catch (SecurityException ignored) { }
    }

    /** Puts your volume back, unless someone changed it while the voice spoke. */
    private static void volumeBack(Context app) {
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        if (focus != null && android.os.Build.VERSION.SDK_INT >= 26) { am.abandonAudioFocusRequest(focus); focus = null; }
        if (restoreTo < 0) return;
        try {
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == setTo) am.setStreamVolume(AudioManager.STREAM_MUSIC, restoreTo, 0);
        } catch (SecurityException ignored) { }
        restoreTo = -1;
        setTo = -1;
    }
}
