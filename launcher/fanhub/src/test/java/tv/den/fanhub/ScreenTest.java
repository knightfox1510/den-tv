package tv.den.fanhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/** Jarvis and the screen: the commands, matching what was said to what's shown, and rows. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ScreenTest {
    private static JSONObject first(String text) throws Exception {
        JSONObject plan = Jarvis.rules(text, "Jarvis");
        return plan == null ? null : plan.getJSONArray("actions").getJSONObject(0);
    }

    @Test public void commands() throws Exception {
        assertEquals("screen", first("what's on screen").getString("do"));
        assertEquals("screen", first("Jarvis, what can you see?").getString("do"));
        JSONObject a = first("play the second one");
        assertEquals("select", a.getString("do"));
        assertEquals(2, Screen.ordinal(a.getString("q")));
        assertEquals("select", first("select Stranger Things").getString("do"));
        assertEquals("stranger things", first("select Stranger Things").getString("q"));
        JSONObject p = first("play Stranger Things");   // an app if there is one by that name, else the title
        assertEquals("open", p.getString("do"));
        assertTrue(p.getBoolean("or_search"));
        assertEquals("media", first("play").getString("do"));
        assertEquals("key", first("play this").getString("do"));
    }

    @Test public void matchingWhatWasSaid() {
        assertEquals(100, Screen.score("stranger things", "Stranger Things"));
        assertTrue(Screen.score("stranger things", "Stranger Things: Season 5") >= 80);
        assertTrue(Screen.score("my list", "My List") > Screen.score("my list", "Continue Watching"));
        assertEquals(0, Screen.score("the bear", "Panchayat"));
        assertEquals(-1, Screen.ordinal("the last one"));
        assertEquals(3, Screen.ordinal("number 3"));
        assertEquals(2, Screen.ordinal("dusra"));
        assertEquals(0, Screen.ordinal("stranger things"));
        assertEquals("netflix", Screen.app("com.netflix.ninja"));
        assertEquals("prime", Screen.app("com.amazon.amazonvideo.livingroom"));
        assertEquals("hotstar", Screen.app("in.startv.hotstar.dplus.tv"));
        assertNull(Screen.app("com.google.android.youtube.tvmusic"));
    }

    private static Screen.Item item(String text, int left, int top, boolean focused) {
        return new Screen.Item(text, true, focused, new Rect(left, top, left + 300, top + 170), null);
    }

    @Test public void rows() {
        // Two rows of posters; the second row's second tile is selected.
        List<Screen.Item> items = List.of(item("Top 10", 100, 100, false), item("Wednesday", 420, 100, false),
                item("The Crown", 100, 400, false), item("Stranger Things", 420, 400, true), item("Squid Game", 740, 400, false));
        assertEquals("The Crown", Screen.nth(items, 1).text);
        assertEquals("Squid Game", Screen.nth(items, -1).text);
        assertNull(Screen.nth(items, 5));
        assertEquals("Stranger Things", Screen.best(items, "stranger things").text);
        assertNull(Screen.best(items, "panchayat"));
    }
}
