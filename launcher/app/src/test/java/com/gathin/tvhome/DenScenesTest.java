package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/** The screensavers' own logic: the word clock, Hindi time, the rotation, the moon, the match, the board. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DenScenesTest {
    private static String said(int h, int m) {
        boolean[][] on = DenScenes.lit(h, m);
        StringBuilder b = new StringBuilder();
        for (int r = 0; r < on.length; r++) {
            StringBuilder word = new StringBuilder();
            for (int i = 0; i < 11; i++) {
                if (on[r][i]) word.append(DenScenes.GRID[r].charAt(i));
                else if (word.length() > 0) { b.append(word).append(' '); word.setLength(0); }
            }
            if (word.length() > 0) b.append(word).append(' ');
        }
        return b.toString().trim();
    }

    @Test public void wordClock() {
        assertEquals("IT IS QUARTER PAST NINE", said(9, 15));
        assertEquals("IT IS TWENTYFIVE TO TEN", said(21, 35));   // TWENTY and FIVE sit side by side in the grid
        assertEquals("IT IS HALF PAST SIX", said(6, 31));
        assertEquals("IT IS TWELVE OCLOCK", said(11, 58));
        assertEquals("IT IS FIVE PAST ONE", said(13, 4));
        assertEquals("IT IS TEN TO TEN", said(9, 50));
    }

    @Test public void hindiTime() {
        assertEquals("नौ बजे", DenScenes.hindi(9, 1));
        assertEquals("सवा नौ", DenScenes.hindi(21, 15));
        assertEquals("साढ़े नौ", DenScenes.hindi(9, 30));
        assertEquals("ढाई बजे", DenScenes.hindi(14, 29));
        assertEquals("पौने दस", DenScenes.hindi(9, 45));
        assertEquals("नौ बजकर बीस मिनट", DenScenes.hindi(9, 20));
    }

    @Test public void rotationByTheHour() {
        long now = 1_000_000_000_000L;
        assertEquals("glance", DenScenes.byHour(8, null, now));
        assertEquals("jarvis", DenScenes.byHour(14, null, now));
        assertEquals("aurora", DenScenes.byHour(20, null, now));
        assertEquals("sky", DenScenes.byHour(2, null, now));
        DenScenes.Turn soon = new DenScenes.Turn("India v Australia · 2nd T20I", "First ball", now + 3600_000L, now + 5 * 3600_000L, 0);
        assertEquals("match", DenScenes.byHour(14, soon, now));
        DenScenes.Turn later = new DenScenes.Turn("India v Australia", "First ball", now + 5 * 3600_000L, now + 8 * 3600_000L, 0);
        assertEquals("jarvis", DenScenes.byHour(14, later, now));
    }

    @Test public void moonAndMatch() {
        assertEquals("New moon", DenScenes.moonName(DenScenes.moonAge(947_182_440_000L + 3600_000L)));
        assertEquals("Full moon", DenScenes.moonName(14.8));
        assertArrayEquals(new String[]{"India", "Australia", "2nd T20I"}, DenScenes.sides("India v Australia · 2nd T20I"));
        assertNull(DenScenes.sides("The Bear"));
        assertEquals("RS", DenScenes.initials("Real Sociedad"));
        assertEquals(DenScenes.sideColour("India"), DenScenes.sideColour("india"));
    }

    @Test public void boardShowsEachThingOnce() {
        List<String[]> widgets = List.of(new String[]{"WEATHER", "Thane 27°"}, new String[]{"AIR QUALITY", "Thane air 174"}, new String[]{"MARKETS", "SENSEX 82,966"});
        List<String[]> brief = List.of(new String[]{"WEATHER", "Thane 27°"}, new String[]{"ON YOUR LIST", "Season 5 of Panchayat is out."});
        List<DenScenes.Card> cards = DenScenes.cards(widgets, brief, "Barcelona v Real Sociedad · in 4 h");
        assertEquals(5, cards.size());
        assertEquals("WEATHER", cards.get(0).label);
        assertEquals("aqi", cards.get(1).kind);
        assertTrue(cards.stream().anyMatch(c -> c.label.equals("UP NEXT")));
        assertTrue(DenScenes.boardHeight(cards, 22) < 1000);
    }

    @Test public void photoCaptions() {
        java.util.Calendar a = java.util.Calendar.getInstance(), b = java.util.Calendar.getInstance();
        a.set(2025, java.util.Calendar.DECEMBER, 19, 10, 0);
        b.set(2026, java.util.Calendar.DECEMBER, 19, 22, 0);
        assertTrue(DenScenes.caption(a.getTimeInMillis(), b.getTimeInMillis()).startsWith("On this day"));
        b.set(2026, java.util.Calendar.DECEMBER, 20, 22, 0);
        assertEquals("19 December 2025", DenScenes.caption(a.getTimeInMillis(), b.getTimeInMillis()));
    }
}
