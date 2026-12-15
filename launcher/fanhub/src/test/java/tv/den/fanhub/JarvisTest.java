package tv.den.fanhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Jarvis: everyday commands understood without a key, and anything from Gemini kept to den-tv's own actions. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class JarvisTest {
    private static JSONObject first(String text) throws Exception {
        JSONObject plan = Jarvis.rules(text, "Jarvis");
        if (plan == null) return null;
        JSONArray a = plan.getJSONArray("actions");
        return a.length() == 0 ? null : a.getJSONObject(0);
    }

    @Test public void cleansTheWakeWordAndPoliteness() {
        assertEquals("volume up", Jarvis.clean("Hey Jarvis, volume up please!", "Jarvis"));
        assertEquals("open youtube", Jarvis.clean("Friday open YouTube", "Friday"));
    }

    @Test public void volume() throws Exception {
        JSONObject a = first("Jarvis, volume 12");
        assertEquals("set", a.getString("how"));
        assertEquals(12, a.getInt("value"));
        assertEquals("up", first("louder").getString("how"));
        assertEquals("down", first("volume down 4").getString("how"));
        assertEquals(4, first("volume down 4").getInt("steps"));
        assertEquals("mute", first("mute").getString("how"));
        assertEquals("down", first("awaaz kam karo").getString("how"));
        assertEquals("hi-IN", Jarvis.rules("awaaz kam karo", "").getString("lang"));
    }

    @Test public void arrowsOkBackHome() throws Exception {
        JSONObject d = first("down 3");
        assertEquals("down", d.getString("key"));
        assertEquals(3, d.getInt("times"));
        assertEquals("up", first("go up").getString("key"));
        assertEquals("ok", first("select").getString("key"));
        assertEquals("back", first("go back").getString("key"));
        assertEquals("home", first("go home").getString("key"));
        assertEquals("down", first("neeche").getString("key"));
    }

    @Test public void mediaSleepAndGoodnight() throws Exception {
        assertEquals("pause", first("pause").getString("key"));
        assertEquals("play", first("resume").getString("key"));
        assertEquals("next", first("next episode").getString("key"));
        assertEquals("timer", first("sleep in 30 minutes").getString("do"));
        assertEquals(30, first("turn off in 30 minutes").getInt("minutes"));
        assertEquals("sleep", first("turn off the tv").getString("do"));
        assertEquals("goodnight", first("Good night Jarvis").getString("do"));
        assertEquals("goodnight", first("shubh ratri").getString("do"));
    }

    @Test public void openAndSearch() throws Exception {
        assertEquals("youtube", first("open YouTube").getString("app"));
        assertEquals("netflix", first("netflix kholo").getString("app"));
        JSONObject s = first("search Arijit Singh on YouTube");
        assertEquals("search", s.getString("do"));
        assertEquals("arijit singh", s.getString("q"));
        assertEquals("youtube", s.getString("where"));
        JSONObject h = first("youtube pe hanuman chalisa lagao");
        assertEquals("hanuman chalisa", h.getString("q"));
        assertEquals("youtube", h.getString("where"));
        assertEquals("netflix", first("play stranger things on netflix").getString("where"));
        assertEquals("tv", first("search the bear").getString("where"));
        assertEquals("look", first("switch to cyan core look").getString("do"));
        assertEquals("score", first("what's the score").getString("do"));
    }

    @Test public void leavesTheRestToGemini() throws Exception {
        assertNull(Jarvis.rules("tell me a joke about cricket", ""));
        assertNull(Jarvis.rules("", ""));
    }

    @Test public void geminiPlansAreKeptToKnownActions() throws Exception {
        JSONObject plan = new JSONObject().put("say", "Done.").put("lang", "en-IN").put("actions", new JSONArray()
                .put(new JSONObject().put("do", "key").put("key", "down").put("times", 99))
                .put(new JSONObject().put("do", "rm -rf"))
                .put(new JSONObject().put("do", "search").put("q", "news").put("where", "somewhere"))
                .put(new JSONObject().put("do", "volume").put("how", "set").put("value", 500)));
        JSONObject c = Jarvis.checked(plan);
        JSONArray a = c.getJSONArray("actions");
        assertEquals(3, a.length());
        assertEquals(20, a.getJSONObject(0).getInt("times"));
        assertEquals("tv", a.getJSONObject(1).getString("where"));
        assertEquals(100, a.getJSONObject(2).getInt("value"));
        assertEquals("", Jarvis.checked(new JSONObject().put("lang", "<script>")).getString("lang"));
    }

    @Test public void appNamesMatchLoosely() {
        assertTrue(Jarvis.appScore("youtube", "youtube", "com.google.android.youtube.tv") > Jarvis.appScore("youtube", "youtube kids", "x"));
        assertTrue(Jarvis.appScore("hotstar", "jiohotstar", "in.startv.hotstar") > 0);
        assertEquals(0, Jarvis.appScore("netflix", "spotify", "com.spotify.tv.android"));
    }

    @Test public void freshLinesAreCleaned() throws Exception {
        JSONObject in = new JSONObject().put("open", new JSONArray().put("{app}. Lovely.").put("No placeholder here.").put("<b>{app}</b>"))
                .put("wake", new JSONArray().put("{greet}{,addr}.").put("x".repeat(200)));
        JSONObject out = Jarvis.cleanLines(in);
        assertEquals(1, out.getJSONArray("open").length());
        assertEquals(1, out.getJSONArray("wake").length());
        assertEquals(0, out.getJSONArray("night").length());
    }

    @Test public void micLevels() {
        assertEquals(0, MicTest.level(0));
        assertEquals(100, MicTest.level(32768.0 * 32768));
        assertTrue(MicTest.verdict(100).startsWith("Silence"));
        assertTrue(MicTest.verdict(20000).startsWith("Good"));
    }
}
