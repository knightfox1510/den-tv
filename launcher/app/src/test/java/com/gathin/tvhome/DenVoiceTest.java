package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;
import java.util.Map;
import java.util.Random;

/** DenVoice: when it talks, at what volume, what it says, and Big & simple's tiles. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DenVoiceTest {
    @Test public void chattiness() {
        assertFalse(DenVoice.chatty("full", "open", 0, 0.9f, 5_000));   // never two lines within 20 seconds
        assertTrue(DenVoice.chatty("full", "open", 0, 0.9f, 60_000));
        assertFalse(DenVoice.chatty("quiet", "open", 0, 0f, 60_000));
        assertTrue(DenVoice.chatty("balanced", "open", 0, 0.2f, 60_000));
        assertFalse(DenVoice.chatty("balanced", "open", 0, 0.5f, 60_000));
        assertFalse(DenVoice.chatty("balanced", "back", 10, 0f, 60_000));
        assertTrue(DenVoice.chatty("balanced", "back", 25, 0f, 60_000));
    }

    @Test public void nightWindowRunsPastMidnight() {
        int from = DenVoice.minutes("23:00", 0), to = DenVoice.minutes("07:00", 0);
        assertTrue(DenVoice.night(23 * 60 + 30, from, to));
        assertTrue(DenVoice.night(3 * 60, from, to));
        assertFalse(DenVoice.night(12 * 60, from, to));
        assertTrue(DenVoice.night(14 * 60, 13 * 60, 15 * 60));
        assertFalse(DenVoice.night(14 * 60, 15 * 60, 15 * 60));
        assertEquals(-1, DenVoice.minutes("25:99", -1));
    }

    @Test public void volumeNeverPastTheTvsMax() {
        assertEquals(15, DenVoice.level(40, 15));
        assertEquals(1, DenVoice.level(0, 15));
        assertEquals(10, DenVoice.level(10, 100));
    }

    @Test public void fillsLines() {
        assertEquals("Good evening, sir. It's 7:04 PM.", DenVoice.fill("{greet}{,addr}. It's {time}.", "Gaurav", "sir", "", 0, 19, 4, false));
        assertEquals("Good morning. It's 9 AM.", DenVoice.fill("{greet}{,addr}. It's {time}.", "", "", "", 0, 9, 0, false));
        assertEquals("2 hours and 11 minutes on YouTube.", DenVoice.fill("{mins} on {app}.", "", "", "YouTube", 131, 20, 0, false));
        assertEquals("Ah, Gaurav.", DenVoice.fill("Ah, {name}.", "Gaurav", "", "", 0, 9, 0, false));
        assertEquals("an hour", DenVoice.duration(60, false));
        assertEquals("a minute", DenVoice.duration(1, false));
    }

    @Test public void noLineTwiceInAWeek() throws Exception {
        List<String> lines = List.of("a", "b", "c");
        long now = 10L * 24 * 3600_000;
        JSONObject used = new JSONObject().put(String.valueOf("a".hashCode()), now - 1000).put(String.valueOf("b".hashCode()), now - 2000);
        assertEquals("c", DenVoice.choose(lines, used, now, new Random(1)));
        used.put(String.valueOf("c".hashCode()), now - 500);
        assertEquals("b", DenVoice.choose(lines, used, now, new Random(1)));   // all used: the oldest
    }

    @Test public void matchSentences() {
        long now = 1_000_000_000_000L;
        assertEquals("India versus New Zealand is live right now.", DenVoice.matchSentence("India v New Zealand", "First ball", now - 60_000, now + 3_600_000, 1, now, false));
        assertTrue(DenVoice.matchSentence("India v New Zealand", "First ball", now + 26 * 60_000, now + 9 * 3_600_000, 0, now, false).endsWith("starts in 26 minutes."));
        assertEquals("", DenVoice.matchSentence("India v New Zealand", "First ball", now + 9 * 3_600_000, now + 18 * 3_600_000, 0, now, false));
        assertEquals("", DenVoice.matchSentence("Old match", "Kick-off", now - 9_000_000, now - 1, 0, now, false));
    }

    @Test public void scoresAreSpokenPlainly() {
        assertEquals("JAK 144 for 3 after 30 overs", DenVoice.spoken("JAK 144/3 (30)"));
        assertEquals("India versus Sri Lanka · ODI", DenVoice.spoken("India v Sri Lanka · ODI"));
        long now = 1_000_000_000_000L;
        assertEquals("Live score: JAK 144 for 3 after 30 overs.", DenVoice.matchSentence("JAK 144/3 (30)", "First ball", now - 60_000, now + 3_600_000, 1, now, false));
    }

    @Test public void everyPoolHasLinesAndKnownPlaceholders() {
        for (Map.Entry<String, List<String>> e : DenVoiceLines.POOLS.entrySet()) {
            assertFalse(e.getKey(), e.getValue().isEmpty());
            for (String l : e.getValue()) {
                String rest = l.replaceAll("\\{(greet|name|addr|,addr|app|mins|time|day)\\}", "");
                assertFalse(e.getKey() + ": " + l, rest.contains("{"));
            }
        }
    }

    @Test public void simpleTilesAreCleaned() throws Exception {
        JSONArray in = new JSONArray()
                .put(new JSONObject().put("label", "YouTube").put("kind", "app").put("target", "com.google.android.youtube.tv"))
                .put(new JSONObject().put("label", "Bhajans").put("kind", "youtube").put("target", "bhajan"))
                .put(new JSONObject().put("label", "Bad").put("kind", "url").put("target", "javascript:alert(1)"))
                .put(new JSONObject().put("label", "").put("kind", "app").put("target", "x"))
                .put(new JSONObject().put("label", "News").put("kind", "shell").put("target", "x"));
        for (int i = 0; i < 8; i++) in.put(new JSONObject().put("label", "T" + i).put("kind", "youtube").put("target", "q"));
        JSONArray out = DenSimple.cleanTiles(in);
        assertEquals(DenSimple.MAX, out.length());
        assertEquals("Bhajans", out.getJSONObject(1).getString("label"));
    }
}
