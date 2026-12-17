package tv.den.fanhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.robolectric.RuntimeEnvironment;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.List;

/** The watchlist, welcome home and different people. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class WatchlistTest {
    private static final long DAY = 86_400_000L;

    private static JSONObject first(String text) throws Exception {
        JSONObject plan = Jarvis.rules(text, "Jarvis");
        return plan == null ? null : plan.getJSONArray("actions").getJSONObject(0);
    }

    @Test public void listAndPeopleCommands() throws Exception {
        JSONObject a = first("Jarvis, add The Bear to my list");
        assertEquals("list_add", a.getString("do"));
        assertEquals("the bear", a.getString("q"));
        assertEquals("this", first("add this to my watchlist").getString("q"));
        assertEquals("dune part three", first("remind me when Dune Part Three is out").getString("q"));
        assertEquals("list_remove", first("take The Bear off my list").getString("do"));
        assertEquals("list_show", first("what's on my list").getString("do"));
        assertEquals("list_show", first("anything new").getString("do"));
        assertEquals("riya", first("I'm Riya").getString("name"));
        assertEquals("riya", first("Riya is watching").getString("name"));
        assertEquals("person", first("main riya hoon").getString("do"));
        assertEquals("who", first("who's watching").getString("do"));
        assertEquals("suggest", first("I'm bored").getString("do"));   // not someone called Bored
    }

    @Test public void geminiMayUseTheListToo() throws Exception {
        JSONObject plan = new JSONObject().put("actions", new JSONArray()
                .put(new JSONObject().put("do", "list_add").put("q", "Panchayat"))
                .put(new JSONObject().put("do", "person").put("name", "Riya"))
                .put(new JSONObject().put("do", "list_add")));   // no title: dropped
        JSONArray out = Jarvis.checked(plan).getJSONArray("actions");
        assertEquals(2, out.length());
    }

    private static JSONObject show(String ep, long checked, String... providers) throws Exception {
        return new JSONObject().put("type", "tv").put("id", 1).put("title", "The Bear").put("ep", ep).put("checked", checked)
                .put("providers", new JSONArray(List.of(providers)));
    }

    private static JSONObject detail(int season, int episode, String air) throws Exception {
        return new JSONObject().put("last_episode_to_air", new JSONObject().put("season_number", season).put("episode_number", episode).put("air_date", air));
    }

    @Test public void newEpisodesAndSeasons() throws Exception {
        long now = Watchlist.date("2026-12-16") + 10 * 3600_000L;
        // The first look only notes where things stand.
        assertEquals("", Watchlist.newsFor(show("", 0), detail(3, 4, "2026-12-15"), List.of("JioHotstar"), now));
        assertEquals("A new episode of The Bear is out on JioHotstar.", Watchlist.newsFor(show("S3E3", 1, "JioHotstar"), detail(3, 4, "2026-12-15"), List.of("JioHotstar"), now));
        assertEquals("Season 4 of The Bear is out on JioHotstar.", Watchlist.newsFor(show("S3E10", 1, "JioHotstar"), detail(4, 1, "2026-12-16"), List.of("JioHotstar"), now));
        assertEquals("", Watchlist.newsFor(show("S3E4", 1, "JioHotstar"), detail(3, 4, "2026-12-15"), List.of("JioHotstar"), now));   // seen it
        assertEquals("", Watchlist.newsFor(show("S2E1", 1, "JioHotstar"), detail(3, 4, "2026-10-01"), List.of("JioHotstar"), now));   // old news
    }

    @Test public void filmsArrivingOnAService() throws Exception {
        JSONObject film = new JSONObject().put("type", "movie").put("id", 2).put("title", "Dune").put("checked", 1).put("providers", new JSONArray());
        assertEquals("Dune is now streaming on Netflix.", Watchlist.newsFor(film, null, List.of("Netflix"), 0));
        film.put("providers", new JSONArray().put("Netflix"));
        assertEquals("Dune is now also on Amazon Prime Video.", Watchlist.newsFor(film, null, List.of("Netflix", "Amazon Prime Video"), 0));
        assertEquals("", Watchlist.newsFor(film, null, List.of("Netflix"), 0));
    }

    @Test public void geminiSearchAnswers() throws Exception {
        JSONObject r = WebFind.object("Here you go:\n```json\n{\"found\": true, \"title\": \"Panchayat\", \"year\": \"2020\", \"type\": \"tv\", "
                + "\"services\": [\"Amazon Prime Video\"], \"latest\": \"S4E8\", \"latest_date\": \"2025-06-24\"}\n```");
        JSONObject hit = WebFind.hit(r);
        assertEquals("web", hit.getString("type"));
        assertEquals("tv", hit.getString("kind"));
        assertEquals(List.of("Amazon Prime Video"), WebFind.services(hit));
        assertEquals(4, WebFind.episode("S4E8", "2025-06-24").getInt("season_number"));
        assertNull(WebFind.episode("", ""));
        // A show found by search: a new season is news, like TMDB's.
        JSONObject item = new JSONObject().put("type", "web").put("kind", "tv").put("title", "Panchayat").put("ep", "S4E8").put("checked", 1)
                .put("providers", new JSONArray().put("Amazon Prime Video"));
        JSONObject detail = new JSONObject().put("last_episode_to_air", WebFind.episode("S5E1", "2026-12-15"));
        assertEquals("Season 5 of Panchayat is out on Amazon Prime Video.", Watchlist.newsFor(item, detail, List.of("Amazon Prime Video"), Watchlist.date("2026-12-16")));
    }

    @Test public void listKeepsWhoAddedIt() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        People.P riya = new People.P("p1", "Riya", false, false, true);
        JSONObject hit = new JSONObject().put("id", 7).put("type", "tv").put("title", "Panchayat").put("year", "2020").put("poster", "");
        assertTrue(Watchlist.add(ctx, hit, riya, List.of("Amazon Prime Video")));
        assertFalse(Watchlist.add(ctx, hit, riya, null));   // already there
        assertTrue(Watchlist.add(ctx, new JSONObject().put("id", 8).put("type", "movie").put("title", "Dune").put("year", "2021"), null, null));
        List<JSONObject> forRiya = Watchlist.forPerson(ctx, "p1", 0);
        assertEquals("Panchayat", forRiya.get(0).optString("title"));
        assertTrue(Watchlist.line(forRiya.get(0), 0).contains("Riya's"));
        assertEquals("Panchayat", Watchlist.remove(ctx, "panch"));
        assertEquals(1, Watchlist.all(ctx).length());
        assertNull(Watchlist.find(Watchlist.all(ctx), "panchayat"));
    }

    @Test public void peopleByName() {
        List<People.P> all = List.of(new People.P("me", "Gaurav", false, false, true), new People.P("p1", "Riya Sharma", false, false, false),
                new People.P("p2", "Rohan", false, false, false));
        assertEquals("p1", People.byName(all, "riya").id);
        assertEquals("me", People.byName(all, "Gaurav").id);
        assertNull(People.byName(all, "r"));   // Riya or Rohan
        assertNull(People.byName(all, "sam"));
    }

    @Test public void welcomeHomeOnlyWhenItShould() {
        int from = Presence.minutes("17:00"), to = Presence.minutes("23:00");
        long now = 100 * DAY;
        long away = now - 40 * 60_000L, off = now - 60 * 60_000L;
        assertTrue(Presence.shouldWelcome(19 * 60, from, to, false, now, off, away, "", "2026-12-16"));
        assertFalse(Presence.shouldWelcome(14 * 60, from, to, false, now, off, away, "", "2026-12-16"));          // afternoon
        assertFalse(Presence.shouldWelcome(19 * 60, from, to, true, now, off, away, "", "2026-12-16"));           // TV already on
        assertFalse(Presence.shouldWelcome(19 * 60, from, to, false, now, now - 5 * 60_000L, away, "", "2026-12-16"));   // just switched off
        assertFalse(Presence.shouldWelcome(19 * 60, from, to, false, now, off, now - 5 * 60_000L, "", "2026-12-16"));    // only a blip away
        assertFalse(Presence.shouldWelcome(19 * 60, from, to, false, now, off, 0, "", "2026-12-16"));            // never seen away
        assertFalse(Presence.shouldWelcome(19 * 60, from, to, false, now, off, away, "2026-12-16", "2026-12-16")); // once an evening
        assertTrue(Presence.inWindow(30, Presence.minutes("22:00"), Presence.minutes("01:00")));   // past midnight
    }

    @Test public void looksEveryTwoMinutesAroundTheHours() {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, 16, 12, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        long noon = c.getTimeInMillis();
        long next = PresenceAlarm.next(noon, 17 * 60, 23 * 60);
        assertEquals(noon + (4 * 60 + 15) * 60_000L, next);   // 16:15, the lead-in
        c.set(Calendar.HOUR_OF_DAY, 18);
        assertEquals(c.getTimeInMillis() + Presence.EVERY, PresenceAlarm.next(c.getTimeInMillis(), 17 * 60, 23 * 60));
    }

    @Test public void habitsArePerPerson() {
        Context ctx = RuntimeEnvironment.getApplication();
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, 16, 21, 0, 0);
        long t = c.getTimeInMillis();
        for (int i = 0; i < 4; i++) Memory.tick(ctx, "com.netflix.ninja", t, "p1");
        for (int i = 0; i < 2; i++) Memory.tick(ctx, "com.google.android.youtube.tv", t, "me");
        String day = Memory.day(t);
        assertEquals(1, Memory.watched(ctx, day, "night", "p1").size());
        assertEquals("com.netflix.ninja", Memory.watched(ctx, day, "night", "p1").get(0)[0]);
        assertEquals(2, Memory.watched(ctx, day, "night").size());   // everyone
        assertEquals("com.google.android.youtube.tv", Memory.habits(ctx, "night", t, "me").get(0)[0]);
        assertEquals("com.netflix.ninja", Memory.habits(ctx, "night", t, "nobody").get(0)[0]);   // no habits of their own: everyone's
    }
}
