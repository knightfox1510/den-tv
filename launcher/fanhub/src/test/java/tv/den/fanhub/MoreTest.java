package tv.den.fanhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

/** Routines, family-safe, habits, links, the weekly line, party mode, and their commands. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MoreTest {
    private static JSONObject first(String text) throws Exception {
        JSONObject plan = Jarvis.rules(text, "Jarvis");
        return plan == null ? null : plan.getJSONArray("actions").getJSONObject(0);
    }

    @Test public void commands() throws Exception {
        assertEquals("cast", first("who's that actor").getString("do"));
        assertEquals("song", first("what song is this").getString("do"));
        assertEquals("replay", first("what did he just say").getString("do"));
        assertEquals("resay", first("what did you say").getString("do"));   // Jarvis's own line, still
        assertEquals("timeleft", first("how much time is left").getString("do"));
        assertEquals("matchq", first("who's batting").getString("do"));
        assertEquals("party", first("party mode").getString("do"));
        assertFalse(first("end the party").getBoolean("on"));
        assertEquals("party_next", first("next song").getString("do"));
        assertEquals("brief", first("send the brief to my phone").getString("what"));
        assertEquals("health", first("how's the TV doing").getString("do"));
        assertEquals("week", first("weekly report").getString("do"));
        assertEquals("smartvol", first("turn on smart volume").getString("do"));
        assertFalse(first("smart volume off").getBoolean("on"));
        assertEquals("home", first("home pe jao").getString("key"));
        assertEquals("subs", first("subtitle band karo").getString("do"));
    }

    @Test public void routines() throws Exception {
        JSONArray all = Routines.all(RuntimeEnvironment.getApplication());
        assertEquals("movie night", Routines.match(all, "Jarvis, start movie night").optString("name"));
        assertEquals("movie night", Routines.match(all, "movie night mode").optString("name"));
        assertEquals("I'm done", Routines.match(all, "I'm done").optString("name"));
        assertNull(Routines.match(all, "open netflix"));
        JSONArray saved = Routines.save(RuntimeEnvironment.getApplication(), new JSONArray()
                .put(new JSONObject().put("name", "cricket time").put("steps", new JSONArray().put("volume 14").put("").put("put the match on")))
                .put(new JSONObject().put("name", "").put("steps", new JSONArray().put("x"))));
        assertEquals(1, saved.length());
        assertEquals(2, saved.getJSONObject(0).getJSONArray("steps").length());
    }

    @Test public void familySafe() {
        assertTrue(Family.adult("A"));
        assertTrue(Family.adult("18+"));
        assertTrue(Family.adult("TV-MA"));
        assertFalse(Family.adult("UA 13+"));
        assertFalse(Family.adult("U"));
        assertFalse(Family.adult(""));
        assertTrue(Family.adultOnScreen(List.of("Squid Game", "2021", "18+", "Season 2")));
        assertFalse(Family.adultOnScreen(List.of("Bluey", "U", "2018", "A family of dogs")));
    }

    @Test public void habits() throws Exception {
        long day = 86_400_000L, now = 1_800_000_000_000L;
        JSONArray log = new JSONArray();
        for (int d = 1; d <= 4; d++) log.put(new JSONObject().put("p", "in.startv.hotstar").put("t", now - d * day + 600_000L));   // 10 min later, 4 days
        log.put(new JSONObject().put("p", "com.netflix.ninja").put("t", now - 2 * day));
        assertEquals("in.startv.hotstar", Habits.usual(log, now));
        log.put(new JSONObject().put("p", "in.startv.hotstar").put("t", now - 60_000L));   // already opened today
        assertNull(Habits.usual(log, now));
    }

    @Test public void linksAndWeek() throws Exception {
        assertEquals("dQw4w9WgXcQ", More.youtubeId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=10"));
        assertEquals("dQw4w9WgXcQ", More.youtubeId("https://youtu.be/dQw4w9WgXcQ"));
        assertEquals("abcdefghijk", More.youtubeId("https://youtube.com/shorts/abcdefghijk?feature=share"));
        assertNull(More.youtubeId("https://www.netflix.com/title/80057281"));
        JSONObject w = new JSONObject().put("minutes", 840).put("apps", new JSONArray()
                .put(new JSONObject().put("label", "Netflix").put("minutes", 360)).put(new JSONObject().put("label", "YouTube").put("minutes", 300)));
        assertEquals("14 hours of TV this week: Netflix 6 hours, YouTube 5 hours.", More.weekLine(w));
        assertEquals("", More.weekLine(new JSONObject().put("minutes", 10)));
    }

    @Test public void party() throws Exception {
        Party.stop();
        assertEquals("Party mode is off.", Party.add("song", "Riya", "10.0.0.2"));
        java.lang.reflect.Field on = Party.class.getDeclaredField("on");
        on.setAccessible(true);
        on.set(null, true);
        assertEquals("", Party.add("https://youtu.be/dQw4w9WgXcQ", "Riya", "10.0.0.2"));
        assertTrue(Party.add("another", "Riya", "10.0.0.2").startsWith("One song at a time"));
        assertEquals("", Party.add("Kesariya", "Aman", "10.0.0.3"));
        assertEquals(2, Party.state().getJSONArray("queue").length());
        Party.stop();
    }

    @Test public void geminiCosts() throws Exception {
        GeminiUse.init(RuntimeEnvironment.getApplication());
        assertEquals("gemini-2.5-flash-lite", GeminiUse.model("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-lite:generateContent"));
        JSONObject answer = new JSONObject().put("usageMetadata", new JSONObject().put("promptTokenCount", 1_000_000).put("candidatesTokenCount", 500_000).put("thoughtsTokenCount", 500_000));
        assertEquals(0.10 + 0.40, GeminiUse.cost("gemini-flash-lite-latest", answer), 1e-9);
        assertEquals(0.30 + 2.50, GeminiUse.cost("gemini-2.5-flash", answer), 1e-9);
        assertEquals(0.50 + 10.0, GeminiUse.cost("gemini-2.5-flash-preview-tts", answer), 1e-9);
        GeminiUse.used("https://x/models/gemini-2.5-flash:generateContent", "{\"tools\":[{\"google_search\":{}}]}",
                new JSONObject().put("usageMetadata", new JSONObject().put("promptTokenCount", 2000).put("candidatesTokenCount", 400)));
        JSONObject c = GeminiUse.costs();
        assertTrue(c.getDouble("month") > 0);
        assertEquals(0.0, c.getDouble("charged"), 0);   // the free tier
        assertEquals(1, c.getInt("searches"));
        assertTrue(GeminiUse.lines().get(1).contains("if billed"));
    }
}
