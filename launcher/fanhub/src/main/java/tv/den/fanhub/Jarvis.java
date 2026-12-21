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

    private static final String DIRS = "(up|down|left|right|upar|neeche|niche|daaye|baaye|dayen|bayen|aage|peeche)";

    private static String dir(String w) {
        switch (w) {
            case "up": case "upar": return "up";
            case "down": case "neeche": case "niche": return "down";
            case "left": case "baaye": case "bayen": case "peeche": return "left";
            default: return "right";   // right, daaye, dayen, aage
        }
    }

    private static boolean hindi(String t) {
        return has(t, "kholo", "chalao", "lagao", "badhao", "kam", "karo", "band", "dikhao", "awaaz", "aawaz", "awaz", "peeche", "piche", "upar",
                "neeche", "niche", "shubh", "ratri", "kitna", "kya", "baje", "bajao", "pe", "par", "ruko", "roko", "bas", "jao", "chalo", "daaye", "baaye", "aage", "wapas", "vapas");
    }

    /**
     * A plan {say, actions, lang} from the rules, or null when the sentence needs Gemini. Covers what people say to a
     * TV most: moving (once, n times, or "keep scrolling" until "stop"), OK ("play this", "select that"), Back and Home,
     * volume, play/pause/skip/rewind, opening apps, searching (in the app that's open, or a named one), inputs,
     * Settings, sleep timers, goodnight, the score, the time and what's on.
     */
    static JSONObject rules(String raw, String name) throws JSONException {
        String t = clean(raw, name);
        if (t.isEmpty()) return null;
        String lang = hindi(t) ? "hi-IN" : "";
        JSONArray a = new JSONArray();
        int n = number(t, 1);
        Matcher m;

        JSONObject early = search(t);   // "search the sound of music" is a search, not the volume
        JSONObject mind = memoryAndFind(t);
        if (mind != null) a.put(mind);
        else if (early != null) a.put(early);
        else if (t.matches("(good ?night|shubh ratri|shubhratri|so jao|sleep well)( .*)?")) a.put(act("goodnight"));
        // Stop: a scroll that is running, or what's playing.
        else if (t.matches("(stop|stop it|stop scrolling|ruko|ruk jao|bas|enough|that's enough|hold on|wait)")) a.put(act("stop"));
        else if (t.matches("(cancel|stop|turn off) (the )?(sleep )?timer|timer (cancel|band) karo")) a.put(act("timer").put("minutes", 0));
        else if ((m = Pattern.compile("(\\d{1,3})\\s*(hour|hours|hr|hrs|ghante|ghanta)").matcher(t)).find() && has(t, "sleep", "off", "turn", "switch", "band", "timer", "bandh"))
            a.put(act("timer").put("minutes", Math.min(240, Integer.parseInt(m.group(1)) * 60)));
        else if ((m = MINUTES.matcher(t)).find() && has(t, "sleep", "off", "turn", "switch", "band", "timer", "bandh"))
            a.put(act("timer").put("minutes", Math.min(240, Integer.parseInt(m.group(1)))));
        else if (t.matches("(go to )?sleep|(turn|switch) (the )?(tv |screen )?off|(turn|switch) off( the)?( tv| screen)?|(tv )?band karo|tv bandh karo|power off|screen off"))
            a.put(act("sleep"));
        // Keep scrolling (until "stop"), faster or slower.
        else if ((m = Pattern.compile("^(keep |continue |start )?(scrolling|scroll|going|moving|move|go)( " + DIRS + ")?( slowly| fast| quickly)?$").matcher(t)).find()
                && (m.group(1) != null || t.startsWith("scroll") || t.contains("scrolling")))
            a.put(act("scroll").put("dir", m.group(4) == null ? "right" : dir(m.group(4))).put("ms", t.endsWith("slowly") ? 1200 : t.endsWith("fast") || t.endsWith("quickly") ? 350 : 700));
        else if ((m = Pattern.compile("^(keep )?(scrolling|scroll|going|moving) " + DIRS + "( slowly| fast| quickly)?$").matcher(t)).find())
            a.put(act("scroll").put("dir", dir(m.group(3))).put("ms", t.endsWith("slowly") ? 1200 : t.endsWith("fast") || t.endsWith("quickly") ? 350 : 700));
        else if ((m = Pattern.compile("^" + DIRS + " (chalte raho|karte raho|jaate raho)$").matcher(t)).find())
            a.put(act("scroll").put("dir", dir(m.group(1))).put("ms", 700));
        else if (t.matches("(faster|speed up|quicker|tez)")) a.put(act("scroll_speed").put("ms", 350));
        else if (t.matches("(slower|slow down|dheere|slowly)")) a.put(act("scroll_speed").put("ms", 1200));
        // Volume.
        else if (has(t, "volume", "awaaz", "aawaz", "awaz", "sound", "louder", "quieter", "mute", "unmute", "chup", "silent")) {
            if (has(t, "unmute") || t.matches(".*(sound|awaaz|aawaz|awaz) (on|wapas|chalu).*")) a.put(act("volume").put("how", "unmute"));
            else if (has(t, "mute", "chup", "silent")) a.put(act("volume").put("how", "mute"));
            else if (has(t, "max", "maximum", "full", "poora", "pura")) a.put(act("volume").put("how", "set").put("value", 100));
            else if (has(t, "half", "aadha", "aadhi")) a.put(act("volume").put("how", "half"));
            else if (t.matches(".*(volume|awaaz|aawaz|awaz|sound)( to| at| ko| set to| pe| par)? \\d{1,3}.*") && !has(t, "up", "down", "badhao", "kam", "by", "increase", "decrease"))
                a.put(act("volume").put("how", "set").put("value", n));
            else if (has(t, "down", "lower", "less", "decrease", "kam", "quieter", "dheere", "dheema", "reduce")) a.put(act("volume").put("how", "down").put("steps", Math.min(20, n == 1 ? 2 : n)));
            else a.put(act("volume").put("how", "up").put("steps", Math.min(20, n == 1 ? 2 : n)));
        }
        // OK: "play this", "open that", "select".
        else if (t.matches("(press |hit |click )?(ok|okay|select|enter|choose|click)( it| this| that)?|(play|open|start|watch|choose|select) (this|that|it|this one|that one)|(ise|isko|yeh|ye) (chalao|kholo|lagao|dekho)|ok dabao"))
            a.put(act("key").put("key", "ok"));
        // Back and Home.
        else if (t.matches("(go |take me )?(back )?(to )?(the )?home( screen| page)?|home (jao|par jao|pe jao|screen)|go home|main screen"))
            a.put(act("key").put("key", "home"));
        else if (t.matches("(go )?back( \\w+)?|peeche jao|wapas jao|vapas jao|back jao|wapas|vapas|go back (twice|\\d+ times)|previous screen"))
            a.put(act("key").put("key", "back").put("times", Math.min(5, t.contains("twice") ? 2 : n)));
        // Page up/down, start and end of a row.
        else if (t.matches("page (up|down)|(scroll )?(a )?page (up|down)"))
            a.put(act("key").put("key", t.contains("up") ? "up" : "down").put("times", 5));
        else if (t.matches("(go to )?(the )?(start|beginning|first one)( of the row)?|shuru(aat)? (mein|par) jao"))
            a.put(act("key").put("key", "left").put("times", 20));
        else if (t.matches("(go to )?(the )?(end|last one)( of the row)?|aakhir (mein|par) jao"))
            a.put(act("key").put("key", "right").put("times", 20));
        // A move, n times.
        else if (t.matches("(go |move |press |scroll )?" + DIRS + "( \\w+)*") && t.split(" ").length <= 5 && !has(t, "volume", "open", "search"))
            a.put(act("key").put("key", dir(t.replaceAll("^(go|move|press|scroll) ", "").split(" ")[0])).put("times", Math.min(20, n)));
        // Playing.
        else if (t.matches("(pause|stop the video|stop playing|ruko|roko|rok do)( it| this| the video| the show| video| the movie)?")) a.put(act("media").put("key", "pause"));
        else if (t.matches("(resume|play|continue|chalu karo|chalao|start playing|unpause)( it| the video| the show| video| watching)?")) a.put(act("media").put("key", "play"));
        else if (t.matches("(next|skip)( episode| video| song| one| track)?|agla( episode| gaana)?")) a.put(act("media").put("key", "next"));
        else if (t.matches("(previous|last)( episode| video| song| one| track)|pichla( episode| gaana)?")) a.put(act("media").put("key", "previous"));
        else if ((m = Pattern.compile("^(rewind|go back|back|skip back|peeche karo)( by)? ?(\\d{1,3})? ?(seconds|second|secs|sec|minutes|minute|min)?$").matcher(t)).find() && (t.startsWith("rewind") || m.group(4) != null || t.startsWith("skip back")))
            a.put(act("seek").put("dir", "back").put("seconds", seconds(m.group(3), m.group(4))));
        else if ((m = Pattern.compile("^(fast forward|forward|skip ahead|skip forward|skip|aage karo)( by)? ?(\\d{1,3})? ?(seconds|second|secs|sec|minutes|minute|min)?$").matcher(t)).find())
            a.put(act("seek").put("dir", "forward").put("seconds", seconds(m.group(3), m.group(4))));
        // Answers.
        else if (has(t, "score", "scores", "kitna hua", "kya score", "who is winning", "who's winning", "kaun jeet")) a.put(act("score"));
        else if (t.matches("what('s| is) the time|time kya hai|kitne baje( hai)?|what time is it|time")) a.put(act("time"));
        else if (t.matches("what('s| is) (on|playing)( now)?|what am i watching|kya chal raha hai")) a.put(act("whats_on"));
        // Inputs and Settings.
        else if ((m = Pattern.compile("^(switch to |go to |change to |open )?(hdmi|av|tv input|input|set top box|set-top box|tata play|airtel|dth)\\s*(\\d)?( input)?$").matcher(t)).find())
            a.put(act("input").put("name", m.group(2)).put("n", m.group(3) == null ? 0 : Integer.parseInt(m.group(3))));
        else if ((m = Pattern.compile("^(open )?(wi-?fi|bluetooth|display|picture|sound|apps|network|accessibility)? ?settings$").matcher(t)).find())
            a.put(act("settings").put("which", m.group(2) == null ? "" : m.group(2).replace("-", "")));
        // Back to what you were watching.
        else if (t.matches("(go back to|open|switch to) (the )?(last|previous) app|pichla app( kholo)?|last app"))
            a.put(act("last_app"));
        // Put the match on.
        else if (t.matches("(put|turn) (on )?the (match|game|cricket|football)( on)?|watch the (match|game)|(match|cricket) (lagao|dikhao|chalao)|play the match"))
            a.put(act("match"));
        else {
            {
                Matcher open = Pattern.compile("^(open|launch|start|play|put on|go to|switch to)\\s+(.+)$").matcher(t);
                Matcher hin = Pattern.compile("^(.+?)\\s+(kholo|chalao|lagao|khol do|chala do|laga do|dikhao)$").matcher(t);
                if (open.find()) {
                    String what = open.group(2).replaceAll("^(the|my)\\s+", "").replaceAll("\\s+(app|look|theme)$", "").trim();
                    if (open.group(2).endsWith(" look") || open.group(2).endsWith(" theme")) a.put(act("look").put("name", what));
                    else a.put(act("open").put("app", what).put("or_search", open.group(1).equals("play") || open.group(1).equals("put on")));
                } else if (hin.find()) {
                    a.put(act("open").put("app", hin.group(1).replaceAll("\\s+(app|ko)$", "").trim()).put("or_search", true));
                } else return null;
            }
        }
        return new JSONObject().put("say", "").put("actions", a).put("lang", lang).put("by", "rules");
    }

    /**
     * Find anything, what to watch, the brief, and memory: "find The Bear", "where can I watch Pushpa", "what should I
     * watch", "something funny", "brief me", "again", "say that again", "what did I watch last night". Null otherwise.
     */
    static JSONObject memoryAndFind(String t) throws JSONException {
        Matcher m;
        JSONObject l = listAndPeople(t);
        if (l != null) return l;
        if ((m = Pattern.compile("^(find|find me|where can i (watch|stream|see)|where to watch|which app has|is there|search for where to watch)\\s+(.+?)( streaming| playing| available)?$").matcher(t)).find()
                && !m.group(3).matches("(something|anything)( .*)?"))
            return act("find").put("q", m.group(3));
        if ((m = Pattern.compile("^where('s| is) (.+?) (streaming|available|playing|on)$").matcher(t)).find()) return act("find").put("q", m.group(2));
        if ((m = Pattern.compile("^(.+?) (kahan|kaha) (dekh|dekhu|dekhe|milega|milegi|chal raha|chal rahi).*$").matcher(t)).find()) return act("find").put("q", m.group(1));
        if (t.matches("what should (i|we) watch( tonight| now| today)?|suggest something( to watch)?|recommend (something|a movie|a show|a film)( to watch)?|kya dekhu|kya dekhun|kya dekhe|kuch suggest karo|any suggestions|i'?m bored"))
            return act("suggest").put("mood", "");
        if ((m = Pattern.compile("^(put on|play|show me|suggest|recommend|find) something (\\w+( \\w+)?)( to watch)?$").matcher(t)).find()) return act("suggest").put("mood", m.group(2));
        if (t.matches("brief me|(morning|evening|daily) brief(ing)?|what'?s happening( today)?|what'?s on today|today'?s (brief|update|news)|aaj kya hai|catch me up|give me the brief"))
            return act("brief");
        if (t.matches("again|do that again|once more|one more time|phir se|same again|repeat that command|do it again")) return act("again");
        if (t.matches("say that again|repeat( that)?|what did you say|pardon|come again|sorry what|kya bola|phir se bolo")) return act("resay");
        if ((m = Pattern.compile("^what (did|have) (i|we) (watch|watched|been watching)( last night| yesterday| today| this morning| this afternoon| tonight)?$").matcher(t)).find())
            return act("history").put("when", m.group(4) == null ? " today" : m.group(4)).put("q", "");
        if (t.matches("(go back to|continue|resume) (what i was watching|watching|my show)|where was i|continue watching")) return act("last_app");
        if (t.matches("play the next one|the next one|next please")) return act("media").put("key", "next");
        return null;
    }

    /**
     * The watchlist and who's watching: "add The Bear to my list", "add this to my list" (the last thing found),
     * "remind me when Dune 3 is out", "take X off my list", "what's on my list", "I'm Riya", "Riya is watching",
     * "who's watching". Null otherwise.
     */
    /** "I'm bored" isn't someone called Bored. */
    private static final List<String> NOT_NAMES = List.of("bored", "hungry", "tired", "back", "home", "sleepy", "done", "here", "ready", "sick", "cold", "hot",
            "fine", "ok", "okay", "good", "sad", "happy", "lost", "confused", "leaving", "going", "off", "out", "busy", "awake", "up", "watching", "listening", "sorry");

    static JSONObject listAndPeople(String t) throws JSONException {
        Matcher m;
        // More Hindi for the everyday ones, so they work without Gemini too.
        if (t.matches("home (pe|par) jao|ghar jao|home screen (pe|par) jao|home dikhao|home (pe|par) le chalo")) return act("key").put("key", "home").put("times", 1);
        if (t.matches("subtitles? (chalu|on) karo|subtitles? lagao|english subtitles? (chalu karo|lagao)")) return act("subs").put("kind", "subtitles").put("lang", "english").put("on", true);
        if (t.matches("subtitles? (band karo|hatao|off karo)")) return act("subs").put("kind", "subtitles").put("lang", "").put("on", false);
        if (t.matches("intro (hatao|chhodo|skip karo)|ad (hatao|skip karo)")) return act("skip").put("what", t.startsWith("ad") ? "ad" : "intro");
        // Playing now, the family, the match, the party, the phone, the TV itself.
        if (t.matches("who'?s that( actor| actress| guy| man| woman| girl| boy)?|who is that( actor| actress| guy| man| woman| girl)?|who plays (him|her|this|that)|(the )?cast( of this)?|ye kaun hai"))
            return act("cast");
        if (t.matches("what song is (this|that|playing)|what'?s this song|which song is (this|playing)|(what'?s )?the song'?s name|name this song|ye kaunsa gaana hai|gaane ka naam( kya hai)?"))
            return act("song");
        if (t.matches("what did (he|she|they) (just )?say|i missed that( line)?|say that line again|what was that line|kya bola usne|usne kya kaha"))
            return act("replay");
        if (t.matches("how much time is left|how much (tv )?time (is )?left( today)?|time left|kitna time bacha( hai)?"))
            return act("timeleft");
        if ((m = Pattern.compile("^(turn |switch )?(on|off) (smart volume|night mode audio)$|^(even out|level) the (sound|volume)$|^(smart volume|night mode audio) (on|off)$").matcher(t)).find())
            return act("smartvol").put("on", !(t.contains(" off") || t.startsWith("off")));
        if (t.matches("who'?s (batting|bowling|winning|leading|on strike)( now)?|who is (batting|bowling|winning|leading)( now)?|what'?s the (run rate|required rate|required run rate|target|lead)|how many (runs|balls|overs|wickets) (are )?(left|needed|to go|remaining)|who scored( the goal)?|who got (him|out)|how did (he|they) get out|kaun batting kar raha hai|kitne run chahiye"))
            return act("matchq").put("q", t);
        if (t.matches("party mode( on)?|start (the )?party( mode)?|let'?s party|party shuru karo")) return act("party").put("on", true);
        if (t.matches("party mode off|end the party|stop (the )?party( mode)?|party (khatam|band) karo")) return act("party").put("on", false);
        if (t.matches("next song|skip (this |the )?song|play the next song|agla gaana")) return act("party_next");
        if ((m = Pattern.compile("^(send|text|share) (that|this|it|the brief|what you said|the code) (to|on) my phone$|^say that on my phone$|^(phone pe|mere phone pe) bhejo$").matcher(t)).find())
            return act("tophone").put("what", t.contains("brief") ? "brief" : "");
        if (t.matches("how'?s the tv( doing)?|how is the tv( doing)?|tv health|is the tv (ok|okay|fine|alright)|check (on )?the tv|tv kaisa hai"))
            return act("health");
        if (t.matches("how much (tv )?did (i|we) watch this week|(my |the )?weekly report|this week'?s report|how much tv this week|is hafte kitna dekha"))
            return act("week");
        // The screen: what's this, skipping, subtitles, resuming, signing in, remembering.
        if (t.matches("(what'?s|what is) (this|that)( (show|movie|film|series|one))?( about)?|tell me (more )?about (this|that)( one| show| movie)?|who'?s in (this|that)( one)?|is (this|that) (one )?(any )?good|(ye|yeh) kya hai|(is|iske) baare mein batao"))
            return act("about");
        if ((m = Pattern.compile("^skip( the)?( (intro|recap|ad|ads|credits|opening))?$|^(intro|ad|ads) skip karo$").matcher(t)).find())
            return act("skip").put("what", m.group(3) != null ? m.group(3) : m.group(4) != null ? m.group(4) : "");
        if ((m = Pattern.compile("^(turn on|switch on|show|enable|put on|start) (the )?(english |hindi |tamil |telugu |malayalam |kannada |bengali |marathi )?(subtitles|captions|subs|cc)$").matcher(t)).find())
            return act("subs").put("kind", "subtitles").put("lang", m.group(3) == null ? "english" : m.group(3).trim()).put("on", true);
        if (t.matches("(turn off|switch off|hide|disable|stop|no|remove) (the )?(subtitles|captions|subs|cc)|(subtitles|captions) (off|band karo|hatao)"))
            return act("subs").put("kind", "subtitles").put("lang", "").put("on", false);
        if ((m = Pattern.compile("^(switch|change)( the)? (audio|language|sound) to (\\w+)$|^(english|hindi|tamil|telugu|malayalam|kannada|bengali|marathi|japanese|korean) (audio|dub|dubbed)$|^(hindi|english|tamil|telugu) (mein|me) (sunao|chalao|lagao)$").matcher(t)).find())
            return act("subs").put("kind", "audio").put("lang", m.group(4) != null ? m.group(4) : m.group(5) != null ? m.group(5) : m.group(7)).put("on", true);
        if ((m = Pattern.compile("^(continue|resume|carry on with|pick up|keep watching) (watching )?(.+)$").matcher(t)).find()
                && !m.group(3).matches("(watching|what i was watching|my show|where i left off|it|this|the video|playing)"))
            return act("resume").put("q", m.group(3));
        if (t.matches("(help me )?(sign|log) ?in|(what'?s|read|tell me|show me) the (sign ?in |activation |tv |login )?code|activate( this)?( tv)?|sign ?in code"))
            return act("signin");
        if (t.matches("(remember|save|bookmark|keep) (this|that)( one| show| movie| for later)?|add (this|that)( one)? to (my |the )?(watch ?)?list"))
            return act("list_add").put("q", "this");
        // The screen: what's on it, and picking things on it.
        if (t.matches("(what'?s|what is) on (the )?(screen|tv)( now)?|what (can|do) you see|read (the |my )?screen|screen (pe|par) kya hai|describe (the )?screen"))
            return act("screen");
        if ((m = Pattern.compile("^(select|choose|pick|click( on)?|open|play|go to|watch) (the )?((first|second|third|fourth|fifth|sixth|last|pehla|pehli|dusra|doosra|dusri|teesra)|(number )?\\d(st|nd|rd|th)?)( one| item| result| video| show| movie| episode)?$").matcher(t)).find())
            return act("select").put("q", m.group(4));
        if ((m = Pattern.compile("^(select|choose|pick|click( on)?)\\s+(.+)$").matcher(t)).find()) return act("select").put("q", m.group(3));
        String list = "(my |the |our )?(watch ?list|list)";
        if ((m = Pattern.compile("^(add|put|save) (.+?) (to|on|in) " + list + "$").matcher(t)).find()) return act("list_add").put("q", m.group(2));
        if ((m = Pattern.compile("^(add|save) (it|this|that) to " + list + "$").matcher(t)).find()) return act("list_add").put("q", "this");
        if ((m = Pattern.compile("^(remind me|tell me|let me know) when (.+?) (is out|comes out|is streaming|is on|arrives|releases)$").matcher(t)).find())
            return act("list_add").put("q", m.group(2));
        if ((m = Pattern.compile("^(.+?) (ko )?(meri |my )?list (mein|me) (daalo|dalo|add karo|jodo)$").matcher(t)).find()) return act("list_add").put("q", m.group(1));
        if ((m = Pattern.compile("^(remove|delete|take|drop) (.+?) (from|off) " + list + "$").matcher(t)).find()) return act("list_remove").put("q", m.group(2));
        if (t.matches("(what'?s|what is) on " + list + "|(show|open)( me)? " + list + "|my (watch ?list|list)|anything new( on my list)?|what'?s new on " + list + "|meri list( dikhao)?"))
            return act("list_show");
        if (t.matches("who'?s watching|who is watching( now)?|kaun dekh raha hai")) return act("who");
        if ((m = Pattern.compile("^(i'?m|i am|this is|it'?s) ([a-z]+),? (here|watching|watching now)$").matcher(t)).find()) return act("person").put("name", m.group(2));
        if ((m = Pattern.compile("^(i'?m|i am) ([a-z]+)$").matcher(t)).find() && !NOT_NAMES.contains(m.group(2))) return act("person").put("name", m.group(2));
        if ((m = Pattern.compile("^([a-z]+) is watching( now)?$").matcher(t)).find()) return act("person").put("name", m.group(1));
        if ((m = Pattern.compile("^(switch|change) to ([a-z]+)'?s? profile$|^([a-z]+)'s profile$").matcher(t)).find()) return act("person").put("name", m.group(2) != null ? m.group(2) : m.group(3));
        if ((m = Pattern.compile("^(main|mai|mein) ([a-z]+) (hoon|hu|hun)$").matcher(t)).find()) return act("person").put("name", m.group(2));
        return null;
    }

    /** "30 seconds", "2 minutes", or 10 seconds when not said. */
    private static int seconds(String num, String unit) {
        int v = num == null ? 10 : Integer.parseInt(num);
        return Math.min(600, unit != null && unit.startsWith("min") ? v * 60 : v);
    }

    /** "search X on youtube", "youtube pe X lagao", "play X on netflix", "find X": a search, or null. */
    static JSONObject search(String t) throws JSONException {
        String[] apps = {"youtube", "netflix", "prime video", "prime", "hotstar", "jiohotstar", "jiocinema", "spotify"};
        Matcher m = Pattern.compile("^(search( for)?|look for|play|show me|put on)\\s+(.+?)\\s+(on|in)\\s+(youtube|netflix|prime video|prime|hotstar|jiohotstar|jiocinema|spotify)$").matcher(t);
        if (m.find()) return act("search").put("q", m.group(3)).put("where", where(m.group(5)));
        m = Pattern.compile("^(youtube|netflix|prime|hotstar|spotify)\\s+(pe|par|me|mein)\\s+(.+?)(\\s+(lagao|chalao|dikhao|search karo|dhundo|bajao))?$").matcher(t);
        if (m.find()) return act("search").put("q", m.group(3)).put("where", where(m.group(1)));
        m = Pattern.compile("^(search( for)?|look for|google)\\s+(.+)$").matcher(t);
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
                + "{\"do\":\"score\"}, {\"do\":\"time\"}, {\"do\":\"stop\"} (stops scrolling, else pauses), "
                + "{\"do\":\"scroll\",\"dir\":\"up|down|left|right\",\"ms\":700} (keeps moving until stop), {\"do\":\"seek\",\"dir\":\"forward|back\",\"seconds\":n}, "
                + "{\"do\":\"input\",\"name\":\"hdmi\",\"n\":1}, {\"do\":\"settings\",\"which\":\"wifi|bluetooth|display|sound|\"}, {\"do\":\"last_app\"}, "
                + "{\"do\":\"match\"} (puts the live match on), {\"do\":\"whats_on\"}, {\"do\":\"find\",\"q\":title} (where a film or show streams), "
                + "{\"do\":\"suggest\",\"mood\":word} (what to watch), {\"do\":\"brief\"} (today's brief), {\"do\":\"history\",\"when\":\" last night\"}, {\"do\":\"resay\"}, "
                + "{\"do\":\"list_add\",\"q\":title or \"this\"} (add to the watchlist), {\"do\":\"list_remove\",\"q\":title}, {\"do\":\"list_show\"}, "
                + "{\"do\":\"person\",\"name\":name} (who's watching now), {\"do\":\"who\"}, "
                + "{\"do\":\"play\",\"q\":title} (play a film, show, song or video in the app that's open, else where it streams), "
                + "{\"do\":\"select\",\"q\":words on screen or \"second\"} (pick something on screen), {\"do\":\"screen\"} (say what's on screen), "
                + "{\"do\":\"about\"} (what the selected title is), {\"do\":\"skip\",\"what\":\"intro|recap|ad|\"} (press the player's Skip), "
                + "{\"do\":\"subs\",\"kind\":\"subtitles|audio\",\"lang\":\"english\",\"on\":true}, {\"do\":\"resume\",\"q\":title} (continue a show), "
                + "{\"do\":\"signin\"} (read the TV's sign-in code), {\"do\":\"cast\"} (who's in what's playing), {\"do\":\"song\"} (what song is playing), "
                + "{\"do\":\"replay\"} (missed a line: back 10 s with subtitles), {\"do\":\"timeleft\"} (kids timer), {\"do\":\"smartvol\",\"on\":true}, "
                + "{\"do\":\"matchq\",\"q\":question} (a live match question: who's batting, run rate), {\"do\":\"party\",\"on\":true}, {\"do\":\"party_next\"}, "
                + "{\"do\":\"tophone\",\"what\":\"\"|\"brief\"} (send to the phone), {\"do\":\"health\"} (how the TV is doing), {\"do\":\"week\"} (this week's watching). "
                + "\"play this\" means key ok. No actions for small talk: just say something kind and brief. "
                + "Never invent facts like live scores; use {\"do\":\"score\"} for those.\nApps: " + apps + "\nLooks: " + looks + "\nRequest: " + text;
    }

    /** Models tried for commands, fastest first; then the one chosen on the phone. */
    static final String[] FAST = {"gemini-flash-lite-latest", "gemini-2.5-flash-lite"};

    static JSONObject gemini(String key, String model, String text, String name, JSONArray apps, JSONArray looks) throws IOException, JSONException {
        String prompt = prompt(text, name, apps, looks);
        IOException last = null;
        List<String> models = new ArrayList<>(List.of(FAST));
        if (!models.contains(model)) models.add(model);
        for (String m : models) {
            for (boolean noThinking : new boolean[]{true, false}) {   // a quick answer: thinking off, where the model allows it
                JSONObject cfg = new JSONObject().put("responseMimeType", "application/json").put("temperature", 0.4).put("maxOutputTokens", 400);
                if (noThinking) cfg.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
                JSONObject body = new JSONObject()
                        .put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", prompt)))))
                        .put("generationConfig", cfg);
                try {
                    JSONObject r = Gemini.post("https://generativelanguage.googleapis.com/v1beta/models/" + m + ":generateContent", body.toString(), key, 15_000);
                    return checked(new JSONObject(answer(r))).put("by", "gemini");
                } catch (IOException e) {
                    last = e;
                    String msg = String.valueOf(e.getMessage());
                    if (msg.contains("HTTP 400") && noThinking) continue;   // this model won't turn thinking off: ask again without
                    if (msg.contains("404") || msg.contains("HTTP 400")) break;   // not this model: the next one
                    throw e;   // a timeout, the limit or the key: no point asking another model
                }
            }
        }
        throw last == null ? new IOException("no model answered") : last;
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
                    if (List.of("up", "down", "mute", "unmute", "half", "set").contains(how)) out.put(act(d).put("how", how).put("steps", clamp(x.optInt("steps", 2), 1, 20)).put("value", clamp(x.optInt("value", 10), 0, 100)));
                    break;
                }
                case "media": if (MEDIA.contains(x.optString("key"))) out.put(act(d).put("key", x.optString("key"))); break;
                case "open": if (!x.optString("app").trim().isEmpty()) out.put(act(d).put("app", cut(x.optString("app"), 60)).put("or_search", x.optBoolean("or_search"))); break;
                case "search": if (!x.optString("q").trim().isEmpty()) out.put(act(d).put("q", cut(x.optString("q"), 200)).put("where", List.of("youtube", "netflix", "prime", "hotstar", "spotify", "tv").contains(x.optString("where")) ? x.optString("where") : "tv")); break;
                case "look": if (!x.optString("name").trim().isEmpty()) out.put(act(d).put("name", cut(x.optString("name"), 60))); break;
                case "timer": out.put(act(d).put("minutes", clamp(x.optInt("minutes", 30), 1, 240))); break;
                case "sleep": case "goodnight": case "score": case "time": case "stop": case "whats_on": case "last_app": case "match": case "brief": case "resay": out.put(act(d)); break;
                case "find": if (!x.optString("q").trim().isEmpty()) out.put(act(d).put("q", cut(x.optString("q"), 120))); break;
                case "suggest": out.put(act(d).put("mood", cut(x.optString("mood"), 40))); break;
                case "history": out.put(act(d).put("when", cut(x.optString("when", " today"), 20))); break;
                case "list_add": case "list_remove": if (!x.optString("q").trim().isEmpty()) out.put(act(d).put("q", cut(x.optString("q"), 120))); break;
                case "list_show": case "who": case "screen": case "about": case "signin": case "cast": case "song": case "replay": case "timeleft":
                case "party_next": case "health": case "week": out.put(act(d)); break;
                case "smartvol": case "party": out.put(act(d).put("on", x.optBoolean("on", true))); break;
                case "matchq": if (!x.optString("q").trim().isEmpty()) out.put(act(d).put("q", cut(x.optString("q"), 160))); break;
                case "tophone": out.put(act(d).put("what", "brief".equals(x.optString("what")) ? "brief" : "")); break;
                case "skip": out.put(act(d).put("what", cut(x.optString("what"), 20))); break;
                case "subs": out.put(act(d).put("kind", "audio".equals(x.optString("kind")) ? "audio" : "subtitles").put("lang", cut(x.optString("lang"), 20)).put("on", x.optBoolean("on", true))); break;
                case "resume": if (!x.optString("q").trim().isEmpty()) out.put(act(d).put("q", cut(x.optString("q"), 120))); break;
                case "select": case "play": if (!x.optString("q").trim().isEmpty()) out.put(act(d).put("q", cut(x.optString("q"), 120))); break;
                case "person": if (!x.optString("name").trim().isEmpty()) out.put(act(d).put("name", cut(x.optString("name"), 30))); break;
                case "scroll": if (KEYS.subList(0, 4).contains(x.optString("dir"))) out.put(act(d).put("dir", x.optString("dir")).put("ms", clamp(x.optInt("ms", 700), 250, 2000))); break;
                case "seek": out.put(act(d).put("dir", "back".equals(x.optString("dir")) ? "back" : "forward").put("seconds", clamp(x.optInt("seconds", 10), 5, 600))); break;
                case "input": out.put(act(d).put("name", cut(x.optString("name", "hdmi"), 30)).put("n", clamp(x.optInt("n", 0), 0, 9))); break;
                case "settings": out.put(act(d).put("which", cut(x.optString("which", ""), 20))); break;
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
    /** Tells Home a command came in, so the reactor lights up while it's worked out. */
    static void heard(Context ctx) { heard(ctx, null); }

    /** Tells Home what was heard ("volume 10"), so the reactor's card shows it while it's done. */
    static void heard(Context ctx, String text) {
        try { ctx.getContentResolver().call(Uri.parse(L), "heard", text, null); } catch (RuntimeException ignored) { }
    }

    /** And what came of it ("✓ Volume 10", or what went wrong). */
    static void done(Context ctx, String text) {
        try { ctx.getContentResolver().call(Uri.parse(L), "done", text, null); } catch (RuntimeException ignored) { }
    }

    /** A short caption for what an action did, for the card on Home. */
    static String describe(JSONObject a) {
        switch (a.optString("do")) {
            case "key": {
                String k = a.optString("key");
                int n = a.optInt("times", 1);
                return k.equals("ok") ? "Selected" : k.equals("home") ? "Home" : k.equals("back") ? "Back" + (n > 1 ? " ×" + n : "")
                        : "Moved " + k + (n > 1 ? " ×" + n : "");
            }
            case "scroll": return "Scrolling " + a.optString("dir") + " · say stop";
            case "scroll_speed": return a.optInt("ms") < 700 ? "Faster" : "Slower";
            case "stop": return "Stopped";
            case "volume": {
                String how = a.optString("how");
                return how.equals("set") ? "Volume " + a.optInt("value") : how.equals("mute") ? "Muted" : how.equals("unmute") ? "Sound on"
                        : how.equals("half") ? "Volume halfway" : "Volume " + how;
            }
            case "media": return a.optString("key").substring(0, 1).toUpperCase(Locale.ROOT) + a.optString("key").substring(1).replace("_", "/");
            case "seek": return (a.optString("dir").equals("back") ? "Back " : "Forward ") + a.optInt("seconds") + " s";
            case "open": return "Opening " + a.optString("app");
            case "search": return "Searching \u201C" + a.optString("q") + "\u201D";
            case "look": return "Look: " + a.optString("name");
            case "timer": return a.optInt("minutes") == 0 ? "Sleep timer off" : "Sleep in " + a.optInt("minutes") + " min";
            case "sleep": return "Sleeping";
            case "goodnight": return "Goodnight";
            case "input": return "Input " + a.optString("name").toUpperCase(Locale.ROOT) + (a.optInt("n") > 0 ? " " + a.optInt("n") : "");
            case "settings": return "Settings";
            case "list_add": return "Added to the list";
            case "list_remove": return "Off the list";
            case "list_show": return "Your list";
            case "screen": return "Reading the screen";
            case "about": return "About this";
            case "skip": return "Skip" + (a.optString("what").isEmpty() ? "" : " " + a.optString("what"));
            case "subs": return "audio".equals(a.optString("kind")) ? "Audio: " + a.optString("lang") : a.optBoolean("on", true) ? "Subtitles: " + a.optString("lang") : "Subtitles off";
            case "resume": return "Continuing " + a.optString("q");
            case "signin": return "Sign-in code";
            case "cast": return "Who's in it";
            case "song": return "What song";
            case "replay": return "Back 10 s · subtitles";
            case "timeleft": return "Time left";
            case "smartvol": return a.optBoolean("on", true) ? "Smart volume on" : "Smart volume off";
            case "matchq": return "The match";
            case "party": return a.optBoolean("on", true) ? "Party mode" : "Party over";
            case "party_next": return "Next song";
            case "tophone": return "Sent to your phone";
            case "health": return "TV health";
            case "week": return "This week";
            case "select": return "Selecting " + a.optString("q");
            case "play": return "Playing " + a.optString("q");
            case "person": return "Watching: " + a.optString("name");
            case "last_app": return "Last app";
            case "match": return "The match";
            default: return "";
        }
    }

    /** The TV's voices for a language (Home's DenVoice.voices), as JSON. */
    static JSONObject voices(Context ctx, String lang) throws JSONException {
        try {
            Bundle b = ctx.getContentResolver().call(Uri.parse(L), "voices", lang, null);
            if (b != null && b.getString("json") != null) return new JSONObject(b.getString("json")).put("gemini", geminiVoices(ctx));
        } catch (RuntimeException ignored) { }
        return new JSONObject().put("voices", new JSONArray()).put("error", "Update den-tv to pick a voice.");
    }

    /** Gemini's voices, offered when there's a key: {name "gemini:Charon", label}. */
    static JSONArray geminiVoices(Context ctx) throws JSONException {
        JSONArray out = new JSONArray();
        if (Store.geminiKey(ctx).isEmpty()) return out;
        for (String[] v : GeminiVoice.VOICES) out.put(new JSONObject().put("name", "gemini:" + v[0]).put("label", v[0] + " · " + v[1]).put("installed", true).put("network", true));
        return out;
    }

    /** Says a sample in one voice. */
    static void tryVoice(Context ctx, String voice, String lang, String text) {
        try {
            Bundle extras = new Bundle();
            extras.putString("lang", lang == null ? "" : lang);
            extras.putString("kind", "test");
            extras.putString("voice", voice);
            ctx.getContentResolver().call(Uri.parse(L), "say", text, extras);
        } catch (RuntimeException ignored) { }
    }

    /** More to hand the phone with the answer (a sign-in code and its link), for this request. */
    static final ThreadLocal<JSONObject> extra = new ThreadLocal<>();

    static JSONObject ask(Context ctx, String text) throws JSONException {
        heard(ctx, text);
        String name = voice(ctx).optString("name", "");
        if (!Routines.running()) {   // a routine's name runs its steps (not from inside another routine)
            JSONObject routine = Routines.match(Routines.all(ctx), clean(text, name));
            if (routine != null) {
                Memory.command(ctx, text);
                String r = Routines.run(ctx, routine).substring(4);
                done(ctx, "✓ " + routine.optString("name"));
                if (!r.isEmpty()) { say(ctx, r, ""); Memory.said(ctx, r); }
                return new JSONObject().put("ok", true).put("said", r).put("did", new JSONArray().put(new JSONObject().put("do", "routine").put("result", ""))).put("by", "routine");
            }
        }
        JSONObject plan = rules(text, name);
        // "again": the last command once more (not remembered itself, so "again" twice repeats it twice).
        JSONArray first = plan == null ? null : plan.optJSONArray("actions");
        if (first != null && first.length() == 1 && "again".equals(first.getJSONObject(0).optString("do"))) {
            String last = Memory.lastCommand(ctx);
            if (last.isEmpty()) { done(ctx, "✗ Nothing to do again yet"); return new JSONObject().put("ok", false).put("error", "There's nothing to do again yet."); }
            plan = rules(last, name);
            if (plan == null) return ask(ctx, last);
        } else {
            boolean resay = first != null && first.length() == 1 && "resay".equals(first.getJSONObject(0).optString("do"));
            if (!resay) Memory.command(ctx, text);
        }
        String note = "";
        if (plan == null) {
            String key = Store.geminiKey(ctx);
            if (key.isEmpty()) {
                return new JSONObject().put("ok", false).put("error", "I know arrows, volume, open, search, play/pause, sleep, goodnight, score and time without a key. "
                        + "Add a Gemini key (TV → Keys and live data) for anything else.");
            }
            String front = Helper.front() == null ? "" : Helper.front();
            String inFront = front.isEmpty() || front.equals(HomeSetup.LAUNCHER) ? "Home" : labelOf(ctx, front);
            try { plan = gemini(key, Store.geminiModel(ctx), text + "\n(App in front: " + inFront + ")", name, appNames(ctx), lookNames(ctx)); }
            catch (IOException | JSONException e) { done(ctx, "✗ Gemini didn't answer"); return new JSONObject().put("ok", false).put("error", "Gemini didn't answer: " + e.getMessage()); }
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
        {   // the caption on Home: what was done, or what went wrong
            StringBuilder cap = new StringBuilder();
            boolean failed = false;
            for (int i = 0; actions != null && i < actions.length(); i++) {
                String r = did.getJSONObject(i).optString("result");
                if (r.startsWith("no:")) { failed = true; continue; }
                String d = describe(actions.getJSONObject(i));
                if (!d.isEmpty()) { if (cap.length() > 0) cap.append(" · "); cap.append(d); }
            }
            done(ctx, cap.length() > 0 ? "✓ " + cap : failed ? "✗ " + speak : speak.isEmpty() ? "✓ Done" : "");
        }
        if (speak.isEmpty() && "rules".equals(plan.optString("by")) && actions != null && actions.length() > 0) speak = "";   // plain commands just happen
        if (!speak.isEmpty()) { say(ctx, speak, plan.optString("lang", "")); Memory.said(ctx, speak); }
        JSONObject res = new JSONObject().put("ok", true).put("said", speak).put("did", did).put("by", plan.optString("by", "gemini")).put("note", note);
        JSONObject more = extra.get();
        extra.remove();
        if (more != null) { if (!more.optString("link").isEmpty()) res.put("link", more.optString("link")); if (!more.optString("code").isEmpty()) res.put("code", more.optString("code")); }
        return res;
    }

    /** Runs one action: "" when done quietly, "say:..." with something to say, "no:..." when it couldn't. */
    static String run(Context ctx, JSONObject a, boolean hindi) throws JSONException {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        switch (a.optString("do")) {
            case "key": {
                String k = a.optString("key");
                if (!Helper.on()) return "no:" + (hindi ? "पहले TV पर den-tv helper चालू कीजिए।" : "Turn on the den-tv helper on the TV first.");
                if ("back".equals(k)) {
                    for (int i = 0; i < Math.max(1, a.optInt("times", 1)); i++) { if (!Helper.back()) return i == 0 ? "no:Couldn't go back." : ""; SystemClock.sleep(250); }
                    return "";
                }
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
                    case "mute": am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI); return "";
                    case "unmute": am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI); return "";
                    case "half": am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 2, AudioManager.FLAG_SHOW_UI); return "";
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
                String given = a.optString("pkg", "");
                if (!given.isEmpty()) {
                    Intent i = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(given);
                    if (i == null) i = ctx.getPackageManager().getLaunchIntentForPackage(given);
                    return i != null && Timers.open(ctx, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) ? "" : "no:Couldn't open it.";
                }
                ResolveInfo app = findApp(ctx, a.optString("app"));
                boolean notApp = app == null || appScore(simple(a.optString("app")), simple(String.valueOf(app.loadLabel(ctx.getPackageManager()))), app.activityInfo.packageName) < 50;
                if (notApp && a.optBoolean("or_search")) return Screen.play(ctx, a.optString("app"), hindi);   // "play stranger things": in the app that's open
                if (notApp && Screen.allowed(ctx) && Helper.on()) {   // "open my list": something on the screen, not an app
                    String r = Screen.select(ctx, a.optString("app"), 0);
                    if (!r.startsWith("no:")) return r;
                }
                if (app == null) return "no:" + (hindi ? a.optString("app") + " इस TV पर नहीं है।" : "I can't find " + a.optString("app") + " on this TV.");
                Intent i = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(app.activityInfo.packageName);
                if (i == null) i = ctx.getPackageManager().getLaunchIntentForPackage(app.activityInfo.packageName);
                return i != null && Timers.open(ctx, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) ? "" : "no:Couldn't open it.";
            }
            case "search": {
                String where = a.optString("where", "tv"), q = a.optString("q");
                if ("tv".equals(where) || "here".equals(where)) {   // in the app that's open, when it takes a search
                    String front = Helper.front() == null ? "" : Helper.front();
                    String inApp = Screen.app(front);
                    where = inApp != null ? inApp : "here".equals(where) ? "youtube" : "tv";
                }
                if ("youtube".equals(where)) return Voice.search(ctx, q, "youtube") != null ? "" : "no:YouTube isn't on the TV.";
                Intent deep = deepSearch(where, q);
                if (deep != null && ctx.getPackageManager().resolveActivity(deep, 0) != null && Timers.open(ctx, deep)) return "";
                String front = Helper.front() == null ? "" : Helper.front();
                if (Screen.app(front) != null && where.equals(Screen.app(front))) {   // the open app's own search, where it takes one
                    Intent own = new Intent(Intent.ACTION_SEARCH).setPackage(front).putExtra(android.app.SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (ctx.getPackageManager().resolveActivity(own, 0) != null && Timers.open(ctx, own)) return "";
                }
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
            case "stop": {
                if (stopScroll()) return "";
                return run(ctx, mediaKey("pause"), hindi);   // nothing scrolling: pause what's playing
            }
            case "scroll": {
                if (!Helper.on()) return "no:" + (hindi ? "पहले TV पर den-tv helper चालू कीजिए।" : "Turn on the den-tv helper on the TV first.");
                startScroll(a.optString("dir", "right"), a.optInt("ms", 700));
                return "";
            }
            case "scroll_speed": scrollMs = clamp(a.optInt("ms", 700), 250, 2000); return "";
            case "seek": {
                int presses = clamp((a.optInt("seconds", 10) + 9) / 10, 1, 12);
                int key = "back".equals(a.optString("dir")) ? KeyEvent.KEYCODE_MEDIA_REWIND : KeyEvent.KEYCODE_MEDIA_FAST_FORWARD;
                for (int i = 0; i < presses; i++) {
                    long t = SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0));
                    am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, key, 0));
                    if (presses > 1) SystemClock.sleep(160);
                }
                return "";
            }
            case "whats_on": {
                String pkg = Helper.front();
                if (pkg == null || pkg.isEmpty() || pkg.equals(HomeSetup.LAUNCHER)) return "say:" + (hindi ? "अभी Home खुला है।" : "You're on Home.");
                return "say:" + (hindi ? "अभी " + label(ctx, pkg) + " चल रहा है।" : "You're watching " + label(ctx, pkg) + ".");
            }
            case "input": return input(ctx, a.optString("name"), a.optInt("n")) ? "" : "no:" + (hindi ? "वह इनपुट नहीं मिला।" : "I can't find that input.");
            case "settings": return Timers.open(ctx, new Intent(settingsAction(a.optString("which"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) ? "" : "no:Couldn't open Settings.";
            case "last_app": {
                String pkg = lastApp(ctx);
                if (pkg == null) return "no:" + (hindi ? "पिछला ऐप नहीं मिला।" : "I don't know the last app yet.");
                return run(ctx, new JSONObject().put("do", "open").put("app", label(ctx, pkg)).put("pkg", pkg), hindi);
            }
            case "match": {
                for (String want : new String[]{"hotstar", "fancode", "jiocinema", "sonyliv", "willow"}) {
                    ResolveInfo app = findApp(ctx, want);
                    if (app != null && appScore(want, simple(String.valueOf(app.loadLabel(ctx.getPackageManager()))), app.activityInfo.packageName) >= 50)
                    {
                        String r = run(ctx, new JSONObject().put("do", "open").put("pkg", app.activityInfo.packageName).put("app", want), hindi);
                        return r.isEmpty() ? "say:" + (hindi ? "मैच लगा रहा हूँ।" : "Putting the match on.") : r;
                    }
                }
                return "no:" + (hindi ? "मैच वाला कोई ऐप नहीं मिला।" : "None of the cricket or football apps are on this TV.");
            }
            case "find": return find(ctx, a.optString("q"), hindi);
            case "suggest": return suggest(ctx, a.optString("mood"), hindi);
            case "brief": {
                JSONObject b = Brief.make(ctx, System.currentTimeMillis());
                showBrief(ctx, b);
                return "say:" + b.optString("say");
            }
            case "resay": {
                String last = Memory.lastSaid(ctx);
                return last.isEmpty() ? "no:I haven't said anything yet." : "say:" + last;
            }
            case "history": return "say:" + history(ctx, a.optString("when", " today"));
            case "list_add": return listAdd(ctx, a.optString("q"), hindi);
            case "screen": return Screen.describe(ctx);
            case "cast": return Screen.cast(ctx);
            case "song": return Screen.song(ctx);
            case "replay": return Screen.replay(ctx);
            case "timeleft": return Family.timeLeft(ctx);
            case "smartvol": {
                boolean on = a.optBoolean("on", true);
                if (!SmartVolume.set(ctx, on)) return "no:This TV doesn't let apps even out its sound.";
                return "say:" + (on ? "Smart volume on: loud bits come down, quiet ones come up." : "Smart volume off.");
            }
            case "matchq": return More.matchQuestion(ctx, a.optString("q"));
            case "party": return a.optBoolean("on", true) ? Party.start(ctx) : Party.stop();
            case "party_next": return Party.on() ? Party.next(ctx) : run(ctx, new JSONObject().put("do", "media").put("key", "next"), hindi);
            case "tophone": {
                String what = "brief".equals(a.optString("what")) ? Brief.make(ctx, System.currentTimeMillis()).optString("say") : Memory.lastSaid(ctx);
                if (what.isEmpty()) return "no:There's nothing to send yet.";
                More.send(ctx, what, "");
                return "say:" + (hindi ? "फ़ोन पर भेज दिया।" : "Sent to your phone: open den-tv there.");
            }
            case "health": return "say:" + More.health(ctx).optString("say");
            case "week": {
                String line = More.weekLine(More.week(ctx, System.currentTimeMillis()));
                return "say:" + (line.isEmpty() ? "Hardly any TV this week." : line);
            }
            case "about": return Screen.about(ctx);
            case "skip": {
                String r = Screen.skip(ctx, a.optString("what"));
                // A plain "skip" with no Skip button to press (or no reading the screen): the next track, as before.
                return r.startsWith("no:") && a.optString("what").isEmpty() ? run(ctx, new JSONObject().put("do", "media").put("key", "next"), hindi) : r;
            }
            case "subs": return Screen.subtitles(ctx, a.optString("kind", "subtitles"), a.optString("lang"), a.optBoolean("on", true));
            case "resume": return Screen.resume(ctx, a.optString("q"), hindi);
            case "signin": {
                JSONObject r = Screen.signIn(ctx);
                extra.set(r);
                if (!r.optString("code").isEmpty()) More.send(ctx, "Sign-in code: " + r.optString("code"), r.optString("link"));
                return r.has("no") ? "no:" + r.optString("no") : "say:" + r.optString("say");
            }
            case "select": return Screen.select(ctx, a.optString("q"), 1500);
            case "play": return Screen.play(ctx, a.optString("q"), hindi);
            case "list_remove": {
                String gone = Watchlist.remove(ctx, a.optString("q"));
                return gone.isEmpty() ? "no:" + a.optString("q") + " isn't on the list." : "say:" + (hindi ? gone + " लिस्ट से हटा दिया।" : "Taken " + gone + " off the list.");
            }
            case "list_show": return listShow(ctx, hindi);
            case "person": return person(ctx, a.optString("name"), hindi);
            case "who": {
                People.P p = People.current(ctx);
                if (p == null) return "no:Update the den-tv launcher for people.";
                return "say:" + (p.guest ? (hindi ? "अभी मेहमान देख रहे हैं।" : "A guest is watching.") : hindi ? "अभी " + p.name + " देख रहे हैं।" : p.name + " is watching.");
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

    private static JSONObject mediaKey(String key) {
        try { return new JSONObject().put("do", "media").put("key", key); } catch (JSONException e) { return new JSONObject(); }
    }

    // Keep scrolling: one move every scrollMs until "stop", the end of the list, or two minutes.
    private static android.os.Handler scroller;
    private static volatile String scrollDir;
    static volatile int scrollMs = 700;
    private static int scrollLeft;

    static synchronized void startScroll(String dir, int ms) {
        if (scroller == null) {
            android.os.HandlerThread th = new android.os.HandlerThread("jarvis-scroll");
            th.start();
            scroller = new android.os.Handler(th.getLooper());
        }
        scroller.removeCallbacksAndMessages(null);
        scrollDir = dir;
        scrollMs = clamp(ms, 250, 2000);
        scrollLeft = 120000 / scrollMs;
        scroller.post(new Runnable() {
            @Override public void run() {
                String d = scrollDir;
                if (d == null || scrollLeft-- <= 0 || !Helper.dpad(d)) { scrollDir = null; return; }
                scroller.postDelayed(this, scrollMs);
            }
        });
    }

    /** Stops a scroll; false if none was going. */
    static synchronized boolean stopScroll() {
        boolean was = scrollDir != null;
        scrollDir = null;
        if (scroller != null) scroller.removeCallbacksAndMessages(null);
        return was;
    }

    static boolean scrolling() { return scrollDir != null; }

    static String labelOf(Context ctx, String pkg) { return label(ctx, pkg); }

    private static String label(Context ctx, String pkg) {
        try { return String.valueOf(ctx.getPackageManager().getApplicationInfo(pkg, 0).loadLabel(ctx.getPackageManager())); }
        catch (PackageManager.NameNotFoundException e) { return pkg; }
    }

    /** The app left most recently (not Home, the Fan Hub or the one in front now). */
    static String lastApp(Context ctx) {
        JSONObject last = Timers.lastLeft(ctx);
        String best = null, front = Helper.front() == null ? "" : Helper.front();
        long at = 0;
        for (java.util.Iterator<String> it = last.keys(); it.hasNext(); ) {
            String pkg = it.next();
            if (pkg.equals(front) || pkg.equals(HomeSetup.LAUNCHER) || pkg.equals(HomeSetup.FANHUB) || pkg.contains("launcher")) continue;
            long t = last.optLong(pkg);
            if (t > at) { at = t; best = pkg; }
        }
        return best;
    }

    static String settingsAction(String which) {
        switch (which == null ? "" : which) {
            case "wifi": case "network": return android.provider.Settings.ACTION_WIFI_SETTINGS;
            case "bluetooth": return android.provider.Settings.ACTION_BLUETOOTH_SETTINGS;
            case "display": case "picture": return android.provider.Settings.ACTION_DISPLAY_SETTINGS;
            case "sound": return android.provider.Settings.ACTION_SOUND_SETTINGS;
            case "apps": return android.provider.Settings.ACTION_APPLICATION_SETTINGS;
            case "accessibility": return android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS;
            default: return android.provider.Settings.ACTION_SETTINGS;
        }
    }

    /** Switches to an HDMI (or other) input: "hdmi 2" is the one named HDMI 2, else the second one listed. */
    static boolean input(Context ctx, String name, int n) {
        android.media.tv.TvInputManager tim = (android.media.tv.TvInputManager) ctx.getSystemService(Context.TV_INPUT_SERVICE);
        if (tim == null) return false;
        List<android.media.tv.TvInputInfo> ins = new ArrayList<>();
        for (android.media.tv.TvInputInfo info : tim.getTvInputList()) if (info.isPassthroughInput() && !info.isHidden(ctx)) ins.add(info);
        if (ins.isEmpty()) return false;
        android.media.tv.TvInputInfo pick = null;
        String want = (name == null ? "" : name.toLowerCase(Locale.ROOT)) + (n > 0 ? " " + n : "");
        for (android.media.tv.TvInputInfo info : ins) {
            CharSequence l = info.loadCustomLabel(ctx);
            String label = String.valueOf(l == null ? info.loadLabel(ctx) : l).toLowerCase(Locale.ROOT);
            if (label.replace(" ", "").contains(want.replace(" ", ""))) { pick = info; break; }
        }
        if (pick == null && n > 0 && n <= ins.size()) pick = ins.get(n - 1);
        if (pick == null && n == 0) pick = ins.get(0);
        if (pick == null) return false;
        return Timers.open(ctx, new Intent(Intent.ACTION_VIEW, android.media.tv.TvContract.buildChannelUriForPassthroughInput(pick.getId())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // ---- find anything, what to watch, the brief, what was watched --------------------------------------------------

    /** Where a film or show streams (TMDB), as a panel on the TV with a button per service on this TV. */
    static String find(Context ctx, String q, boolean hindi) throws JSONException {
        String grownUps = Family.check(ctx, q);
        if (!grownUps.isEmpty()) return grownUps;
        JSONObject hit;
        java.util.List<String> services;
        String[] by = new String[1];
        try {
            Object[] r = lookUp(ctx, q, by);
            if (r == null) {
                Voice.search(ctx, q, "tv");
                return "say:" + (hindi ? "TV पर खोज रहा हूँ।" : "I've searched the TV for it. For where it streams, add a Gemini key (or a TMDB key) on the phone: TV, then Keys.");
            }
            hit = (JSONObject) r[0];
            @SuppressWarnings("unchecked") java.util.List<String> sv = (java.util.List<String>) r[1];
            services = sv;
        } catch (IOException e) {
            return "no:" + (hindi ? "जवाब नहीं मिला।" : "I couldn't look it up: " + e.getMessage());
        }
        if (hit.optString("title").isEmpty()) return "no:" + (hindi ? q + " नहीं मिला।" : "I couldn't find " + q + ".");
        String title = hit.optString("title");
        Memory.found(ctx, hit);   // for "add this to my list"
        JSONArray actions = new JSONArray();
        java.util.List<String> here = new ArrayList<>();
        for (String sv : services) {
            ResolveInfo app = Tmdb.appFor(ctx, sv);
            if (app != null) { here.add(label(ctx, app.activityInfo.packageName)); actions.put(new JSONObject().put("label", "Open in " + label(ctx, app.activityInfo.packageName)).put("pkg", app.activityInfo.packageName).put("q", title)); }
        }
        for (String sv : services) if (Tmdb.appFor(ctx, sv) == null && actions.length() < 4) actions.put(new JSONObject().put("label", sv + " · not on this TV"));
        if (Watchlist.find(Watchlist.all(ctx), Watchlist.key(hit)) == null) actions.put(new JSONObject().put("label", "+ My list").put("list_add", hit.toString()));
        else actions.put(new JSONObject().put("label", "Search the TV").put("q", title));
        String line = (services.isEmpty() ? "Not streaming in India right now, as far as TMDB knows. " : "Streams on " + String.join(", ", services) + ". ")
                + hit.optString("overview");
        JSONObject panel = new JSONObject().put("heading", "FIND · WHERE IT STREAMS").put("note", "tmdb".equals(by[0]) ? "Where it streams: TMDB (themoviedb.org)." : "Where it streams: Gemini, from a Google search. Check the app to be sure.")
                .put("items", new JSONArray().put(new JSONObject().put("title", title + (hit.optString("year").isEmpty() ? "" : " (" + hit.optString("year") + ")"))
                        .put("line", line).put("poster", hit.optString("poster")).put("actions", actions)));
        Timers.open(ctx, new Intent(ctx, FindActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(FindActivity.EXTRA_JSON, panel.toString()));
        if (here.isEmpty()) return "say:" + (services.isEmpty() ? title + " isn't streaming in India right now." : title + " is on " + String.join(" and ", services) + ", but that isn't on this TV.");
        return "say:" + title + " is on " + String.join(" and ", here) + ".";
    }

    /**
     * A title and where it streams in India: TMDB when there's a key and it answers (twice: its second address too),
     * else Gemini with a Google search. {hit, services}, or null with neither key. by[0]: "tmdb" or "web".
     */
    static Object[] lookUp(Context ctx, String q, String[] by) throws IOException, JSONException {
        String tmdb = Keys.key(ctx, "tmdb"), gem = Store.geminiKey(ctx);
        IOException failed = null;
        if (!tmdb.isEmpty()) {
            try {
                JSONObject hit = Tmdb.search(tmdb, q);
                by[0] = "tmdb";
                if (hit == null) return new Object[]{new JSONObject(), new ArrayList<String>()};
                return new Object[]{hit, Tmdb.providers(tmdb, hit.getString("type"), hit.getLong("id"), "IN")};
            } catch (IOException e) { failed = e; }
        }
        if (gem.isEmpty()) { if (failed != null) throw failed; return null; }
        JSONObject hit = WebFind.find(gem, Store.geminiModel(ctx), q);
        by[0] = "web";
        if (hit == null) return new Object[]{new JSONObject(), new ArrayList<String>()};
        return new Object[]{hit, WebFind.services(hit)};
    }

    /** Adds a title (or "this": the last one found) to the list, for whoever is asking. */
    static String listAdd(Context ctx, String q, boolean hindi) throws JSONException {
        if (Keys.key(ctx, "tmdb").isEmpty() && Store.geminiKey(ctx).isEmpty())
            return "no:" + (hindi ? "लिस्ट के लिए पहले Gemini key जोड़िए (फ़ोन: TV → Keys)।" : "The list needs the Gemini key (or a TMDB key) first: on the phone, TV, then Keys.");
        String w = q == null ? "" : q.trim();
        String onScreen = w.matches("(?i)this|it|that") ? Screen.selectedTitle(ctx) : "";
        if (!onScreen.isEmpty()) w = onScreen;   // "remember this": the title selected on screen
        JSONObject hit = w.matches("(?i)this|it|that") ? Memory.lastFound(ctx) : null;
        List<String> services = null;
        if (hit != null && "web".equals(hit.optString("type"))) services = WebFind.services(hit);
        if (hit != null && "tmdb".equals(hit.optString("by", "tmdb")) && !"web".equals(hit.optString("type")) && !Keys.key(ctx, "tmdb").isEmpty()) {
            try { services = Tmdb.providers(Keys.key(ctx, "tmdb"), hit.getString("type"), hit.getLong("id"), "IN"); } catch (IOException e) { services = null; }
        }
        if (hit == null) {
            if (w.matches("(?i)this|it|that")) return "no:" + (hindi ? "कौन सा? नाम बताइए।" : "Which one? Say its name, or find it first.");
            try {
                Object[] r = lookUp(ctx, w, new String[1]);
                if (r != null) { hit = (JSONObject) r[0]; @SuppressWarnings("unchecked") List<String> sv = (List<String>) r[1]; services = sv; }
            } catch (IOException e) {
                return "no:" + (hindi ? "जवाब नहीं मिला।" : "I couldn't look it up: " + e.getMessage());
            }
            if (hit == null || hit.optString("title").isEmpty()) return "no:" + (hindi ? w + " नहीं मिला।" : "I couldn't find " + w + ".");
        }
        People.P who = People.who(ctx);
        String title = hit.optString("title");
        if (!Watchlist.add(ctx, hit, who, services)) return "say:" + (hindi ? title + " पहले से लिस्ट में है।" : title + " is already on the list.");
        String whose = who == null || who.guest || People.all(ctx).size() < 2 ? "your" : who.name + "'s";
        String then = "tv".equals(hit.optString("type")) || "tv".equals(hit.optString("kind")) ? "I'll tell you when there's a new episode." : services == null || services.isEmpty()
                ? "I'll tell you when it comes to a streaming service." : "It's on " + services.get(0) + " now.";
        return "say:" + (hindi ? title + " लिस्ट में जोड़ दिया।" : "Added " + title + " to " + whose + " list. " + then);
    }

    /** The list on the TV: news first, then this person's, three at a time. */
    static String listShow(Context ctx, boolean hindi) throws JSONException {
        long now = System.currentTimeMillis();
        People.P who = People.who(ctx);
        List<JSONObject> all = Watchlist.forPerson(ctx, People.key(who), now);
        if (all.isEmpty()) return "say:" + (hindi ? "लिस्ट खाली है। कहिए: The Bear को मेरी list में डालो।" : "Your list is empty. Say: add The Bear to my list.");
        JSONArray items = new JSONArray();
        int fresh = 0;
        for (JSONObject x : all) {
            if (Watchlist.fresh(x, now)) fresh++;
            if (items.length() < 3) items.put(new JSONObject().put("title", x.optString("title") + (x.optString("year").isEmpty() ? "" : " (" + x.optString("year") + ")"))
                    .put("line", Watchlist.line(x, now)).put("poster", x.optString("poster")).put("actions", Watchlist.actions(ctx, x, true)));
        }
        JSONObject panel = new JSONObject().put("heading", "MY LIST · " + all.size() + (fresh > 0 ? " · " + fresh + " NEW" : ""))
                .put("note", all.size() > 3 ? "The whole list is on the phone: TV → My list." : "News from TMDB (themoviedb.org), checked a few times a day.").put("items", items);
        Timers.open(ctx, new Intent(ctx, FindActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(FindActivity.EXTRA_JSON, panel.toString()));
        if (fresh > 0) return "say:" + all.get(0).optString("news");
        return "say:" + (hindi ? "लिस्ट में " + all.size() + " हैं।" : all.size() == 1 ? "One thing on your list." : all.size() + " things on your list. Nothing new yet.");
    }

    /** "I'm Riya": Home switches to them (their look, their name, their habits). */
    static String person(Context ctx, String name, boolean hindi) {
        List<People.P> all = People.all(ctx);
        if (all.isEmpty()) return "no:Update the den-tv launcher for people.";
        People.P p = People.byName(all, name);
        if (p == null) return "no:" + (hindi ? name + " नाम का कोई नहीं है। फ़ोन पर People में जोड़िए।" : "I don't know anyone called " + name + " here. Add them on the phone, under People.");
        if (p.priv) return "no:" + (hindi ? "उसके लिए फ़ोन से PIN चाहिए।" : "That one needs its PIN, from the phone.");
        if (!People.use(ctx, p.id)) return "no:Home didn't switch.";
        return "say:" + (hindi ? "नमस्ते " + p.name + "।" : p.guest ? "Hello. Guest mode is on." : "Hello, " + p.name + ".");
    }

    /** What to watch now: your team live, a new episode, then Gemini's ideas from your week (or your usual apps). */
    static String suggest(Context ctx, String mood, boolean hindi) throws JSONException {
        long now = System.currentTimeMillis();
        java.util.Calendar cal = java.util.Calendar.getInstance();
        String part = Memory.part(cal.get(java.util.Calendar.HOUR_OF_DAY));
        JSONArray items = new JSONArray();
        String first = "";
        for (java.util.Map.Entry<String, List<FanHub.Turn>> e : Store.bySource(ctx).entrySet()) {
            for (FanHub.Turn t : e.getValue()) {
                if (now < t.start || now >= t.end || items.length() >= 2) continue;
                Intent app = Watch.appFor(ctx, Watch.sportOf(ctx, e.getKey()));
                JSONArray acts = new JSONArray();
                if (app != null && app.getComponent() != null) acts.put(new JSONObject().put("label", "Watch now").put("pkg", app.getComponent().getPackageName()).put("q", ""));
                items.put(new JSONObject().put("title", t.topLine).put("line", e.getKey().startsWith("show:") ? "New episode, out now" : t.live ? "Live now" : "On now").put("actions", acts));
                if (first.isEmpty()) first = t.topLine.replace(" v ", " versus ") + " is on now.";
            }
        }
        // Your list: news first (a new episode, a film that just arrived), then something on it that streams here.
        People.P who = People.who(ctx);
        String person = People.key(who);
        StringBuilder listed = new StringBuilder();
        for (JSONObject x : Watchlist.forPerson(ctx, person, now)) {
            if (listed.length() < 300) listed.append(x.optString("title")).append(", ");
            if (items.length() >= 2) continue;
            JSONArray acts = Watchlist.actions(ctx, x, false);
            boolean here = acts.length() > 0 && !acts.getJSONObject(0).optString("pkg").isEmpty();
            if (!Watchlist.fresh(x, now) && (!here || items.length() >= 1)) continue;
            items.put(new JSONObject().put("title", x.optString("title")).put("line", Watchlist.line(x, now)).put("poster", x.optString("poster")).put("actions", acts));
            if (first.isEmpty()) first = Watchlist.fresh(x, now) ? x.optString("news") : "How about " + x.optString("title") + "? It's on your list.";
        }
        String key = Store.geminiKey(ctx);
        List<Object[]> habits = Memory.habits(ctx, part, now, person);
        if (!key.isEmpty()) {
            try {
                StringBuilder used = new StringBuilder();
                for (int i = 0; i < Math.min(5, habits.size()); i++) used.append(label(ctx, (String) habits.get(i)[0])).append(' ').append(habits.get(i)[1]).append(" min; ");
                FanHub.Config cfg = Store.config(ctx);
                StringBuilder follows = new StringBuilder();
                for (FanHub.Team t : cfg.teams) follows.append(t.name).append(", ");
                for (String sh : cfg.shows) follows.append(sh).append(", ");
                // In a streaming app, with reading the screen allowed: what that app is showing now, to choose from.
                String frontPkg = Helper.front() == null ? "" : Helper.front();
                List<String> onScreen = Screen.app(frontPkg) != null && Screen.allowed(ctx) && Helper.on() ? Screen.titles(30) : new ArrayList<>();
                String shown = onScreen.isEmpty() ? "" : " They're in " + label(ctx, frontPkg) + " now, which shows: " + String.join("; ", onScreen)
                        + ". Prefer real titles from that list (exact words), then others.";
                String prompt = "Suggest 3 things to watch right now on an Android TV in India. Part of day: " + part + ", "
                        + new java.text.SimpleDateFormat("EEEE", Locale.ENGLISH).format(new java.util.Date(now)) + ". "
                        + (mood.isEmpty() ? "" : "Mood: " + mood + ". ") + "Apps on the TV: " + appNames(ctx) + ". Their week at this time: " + used
                        + ". They follow: " + follows + ". On their watchlist (don't repeat these): " + listed
                        + (who == null || who.guest || who.name.isEmpty() ? "" : ". Viewer: " + who.name) + ". Prefer well-known titles really available in India on those apps; mix their habits with something new." + shown + " "
                        + "Reply ONLY with JSON {\"say\": one short friendly spoken line suggesting the first, \"items\": [{\"title\", \"app\" (from the app list), \"why\" (under 12 words)}]}.";
                JSONObject r = askJson(key, Store.geminiModel(ctx), prompt);
                JSONArray ideas = r.optJSONArray("items");
                for (int i = 0; ideas != null && i < ideas.length() && items.length() < 3; i++) {
                    JSONObject x = ideas.getJSONObject(i);
                    ResolveInfo app = findApp(ctx, x.optString("app"));
                    JSONArray acts = new JSONArray();
                    for (String sh : onScreen) if (Screen.score(x.optString("title"), sh) >= 70) { acts.put(new JSONObject().put("label", "Select it").put("select", sh)); break; }
                    if (app != null) acts.put(new JSONObject().put("label", "Open in " + label(ctx, app.activityInfo.packageName)).put("pkg", app.activityInfo.packageName).put("q", x.optString("title")));
                    acts.put(new JSONObject().put("label", "Where it streams").put("find", x.optString("title")));
                    items.put(new JSONObject().put("title", cut(x.optString("title"), 80)).put("line", cut(x.optString("why"), 120) + (app == null ? "" : " · " + label(ctx, app.activityInfo.packageName))).put("actions", acts));
                }
                if (first.isEmpty()) first = cut(r.optString("say"), 200);
            } catch (IOException | JSONException e) { /* the usual apps instead */ }
        }
        for (int i = 0; i < habits.size() && items.length() < 3; i++) {
            String pkg = (String) habits.get(i)[0];
            items.put(new JSONObject().put("title", label(ctx, pkg)).put("line", "Your usual at this time: " + habits.get(i)[1] + " min this week")
                    .put("actions", new JSONArray().put(new JSONObject().put("label", "Open").put("pkg", pkg).put("q", ""))));
            if (first.isEmpty()) first = "How about " + label(ctx, pkg) + "? It's your usual at this time.";
        }
        if (items.length() == 0) return "no:" + (hindi ? "अभी कोई सुझाव नहीं।" : "I don't know your taste yet. Watch a little, or add a Gemini key, and ask me again.");
        JSONObject panel = new JSONObject().put("heading", "WHAT TO WATCH" + (who == null || who.guest || People.all(ctx).size() < 2 ? "" : " · " + who.name.toUpperCase(Locale.ROOT))).put("note", key.isEmpty() ? "Add a Gemini key for ideas beyond your usual apps." : "Ideas from Gemini, from what you watch at this time.").put("items", items);
        Timers.open(ctx, new Intent(ctx, FindActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(FindActivity.EXTRA_JSON, panel.toString()));
        return "say:" + first;
    }

    /** Gemini with a JSON answer, quickly (the fast models, thinking off). */
    static JSONObject askJson(String key, String model, String prompt) throws IOException, JSONException {
        IOException last = null;
        List<String> models = new ArrayList<>(List.of(FAST));
        if (!models.contains(model)) models.add(model);
        for (String m : models) {
            for (boolean noThinking : new boolean[]{true, false}) {
                JSONObject cfg = new JSONObject().put("responseMimeType", "application/json").put("temperature", 0.9).put("maxOutputTokens", 600);
                if (noThinking) cfg.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
                JSONObject body = new JSONObject().put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", prompt)))))
                        .put("generationConfig", cfg);
                try { return new JSONObject(answer(Gemini.post("https://generativelanguage.googleapis.com/v1beta/models/" + m + ":generateContent", body.toString(), key, 20_000))); }
                catch (IOException e) {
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

    /** "Last night you watched Netflix for an hour and 20 minutes, and YouTube for 35 minutes." */
    static String history(Context ctx, String when) {
        long now = System.currentTimeMillis();
        String w = when == null ? "" : when.trim();
        boolean yesterday = w.equals("yesterday") || w.equals("last night") && java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 18;
        String day = Memory.day(yesterday ? now - 86_400_000L : now);
        String part = w.contains("night") || w.equals("tonight") ? "night" : w.contains("morning") ? "morning" : w.contains("afternoon") ? "afternoon" : "";
        List<Object[]> list = Memory.watched(ctx, day, part, People.key(People.who(ctx)));
        if (list.isEmpty()) list = Memory.watched(ctx, day, part);
        String lead = w.isEmpty() || w.equals("today") ? "Today" : Character.toUpperCase(w.charAt(0)) + w.substring(1);
        if (list.isEmpty()) return lead + " I don't have anything down for you.";
        StringBuilder b = new StringBuilder(lead).append(" you watched ");
        for (int i = 0; i < Math.min(3, list.size()); i++) {
            if (i > 0) b.append(i == Math.min(3, list.size()) - 1 ? ", and " : ", ");
            int m = (int) list.get(i)[1];
            b.append(label(ctx, (String) list.get(i)[0])).append(" for ").append(m >= 60 ? m / 60 + (m / 60 == 1 ? " hour" : " hours") + (m % 60 > 0 ? " " + m % 60 + " minutes" : "") : m + " minutes");
        }
        return b.append('.').toString();
    }

    /** The brief's panels, shown on the Holo Home while it's said. */
    static void showBrief(Context ctx, JSONObject brief) {
        try { ctx.getContentResolver().call(Uri.parse(L), "brief_panels", brief.optJSONArray("items") == null ? "[]" : brief.optJSONArray("items").toString(), null); }
        catch (RuntimeException ignored) { }
    }

    /** An app's own search where it takes one by address; null to use the TV's search. */
    static Intent deepSearch(String where, String q) {
        switch (where) {
            case "netflix": return new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.netflix.com/search?q=" + Uri.encode(q))).setPackage("com.netflix.ninja").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            case "spotify": return new Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(q))).setPackage("com.spotify.tv.android").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            case "prime": return new Intent(Intent.ACTION_VIEW, Uri.parse("https://app.primevideo.com/search?phrase=" + Uri.encode(q))).setPackage("com.amazon.amazonvideo.livingroom").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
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
        for (String k : new String[]{"on", "name", "chat", "vol_day", "vol_night", "night_from", "night_to", "night_mode", "lang", "voice", "brief", "brief_hd"}) {
            if (!in.has(k)) continue;
            Object x = in.opt(k);
            v.put(k, x instanceof Boolean ? ((Boolean) x ? "1" : "0") : String.valueOf(x));
        }
        if (in.optJSONObject("person") != null) v.put("person", in.optJSONObject("person").toString());
        try { return ctx.getContentResolver().update(VOICE, v, null, null) > 0; } catch (RuntimeException e) { return false; }
    }

    private static final String PREFS = "jarvis";

    /** Says something unasked (an alert), when the voice is on and isn't set to quiet; Home keeps quiet hours. */
    static void alert(Context ctx, String text) {
        JSONObject v = voice(ctx);
        if (!"1".equals(v.optString("on")) || "quiet".equals(v.optString("chat"))) return;
        try {
            Bundle extras = new Bundle();
            extras.putString("kind", "alert");
            ctx.getContentResolver().call(Uri.parse(L), "say", text, extras);
        } catch (RuntimeException ignored) { }
    }

    /**
     * Jarvis speaking first, every half minute from PhoneService: ten minutes before one of your teams plays, while the
     * TV is on and not already in a sports app, a card offers to put it on (and the voice says so); after three hours
     * of one app, a nudge to stretch (once per stretch).
     */
    static void proactive(Context ctx) {
        android.os.PowerManager pmgr = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        if (pmgr == null || !pmgr.isInteractive()) return;
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        String front = Helper.front() == null ? "" : Helper.front();
        for (java.util.Map.Entry<String, List<FanHub.Turn>> e : Store.bySource(ctx).entrySet()) {
            if (!e.getKey().startsWith("team:")) continue;
            for (FanHub.Turn t : e.getValue()) {
                long mins = (t.start - now) / 60_000;
                String key = "prompted_" + e.getKey() + "_" + t.start;
                if (mins < 8 || mins > 11 || p.getBoolean(key, false)) continue;
                p.edit().putBoolean(key, true).apply();
                String sport = Watch.sportOf(ctx, e.getKey());
                Intent app = Watch.appFor(ctx, sport);
                if (app != null && app.getComponent() != null && front.equals(app.getComponent().getPackageName())) continue;   // already watching
                String title = t.topLine.replace(" v ", " versus ");
                Timers.open(ctx, new Intent(ctx, MatchPromptActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(MatchPromptActivity.EXTRA_TITLE, t.topLine).putExtra(MatchPromptActivity.EXTRA_LINE, "Starts in " + Math.max(1, mins) + " minutes")
                        .putExtra(MatchPromptActivity.EXTRA_SPORT, sport));
                alert(ctx, title + " starts in " + Math.max(1, mins) + " minutes. Shall I put it on?");
            }
        }
        // Three hours of one app: a nudge, once.
        long since = Helper.since();
        if (!front.isEmpty() && !front.equals(HomeSetup.LAUNCHER) && since > 0 && now - since > 3 * 3600_000L
                && p.getLong("nudged_since", 0) != since) {
            p.edit().putLong("nudged_since", since).apply();
            JSONObject v = voice(ctx);
            if (!"quiet".equals(v.optString("chat"))) alert(ctx, "You've been watching " + label(ctx, front) + " for three hours. Perhaps time to stretch?");
        }
    }

    /** Once a day, with a key and the voice on: fresh lines from Gemini for Home (DenVoice) to mix in. */
    static void tick(Context ctx) {
        try { proactive(ctx); } catch (RuntimeException ignored) { }
        android.os.PowerManager pmgr = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        if (pmgr != null && pmgr.isInteractive()) Memory.tick(ctx, Helper.front(), System.currentTimeMillis(), People.key(People.current(ctx)));
        try { Watchlist.check(ctx, System.currentTimeMillis(), false); Watchlist.sayNews(ctx); } catch (RuntimeException ignored) { }
        try { Habits.tick(ctx, System.currentTimeMillis()); } catch (RuntimeException ignored) { }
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
