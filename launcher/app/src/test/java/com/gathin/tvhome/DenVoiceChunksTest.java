package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/** Gemini's voice is asked for a line in parts: the first sentence alone, so it starts speaking quickly. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DenVoiceChunksTest {
    @Test public void firstSentenceAloneThenPiecesUnder200() {
        String brief = "Good morning, Goku. In Thane it's 24 degrees and clear. Air quality is unhealthy, at 171. "
                + "A new episode of The Bear is out on JioHotstar. Barça versus Real Sociedad starts at 1:30 am on Saturday. "
                + "Sensex is down 1.27 percent, Nifty 50 down 1.02 percent. Have a good day.";
        List<String> parts = DenVoice.chunks(brief);
        assertEquals("Good morning, Goku.", parts.get(0));
        assertTrue(parts.size() >= 3);
        for (int i = 1; i < parts.size(); i++) assertTrue(parts.get(i), parts.get(i).length() <= 200);
        assertEquals(brief, String.join(" ", parts));
        assertEquals(List.of("Volume 10."), DenVoice.chunks("Volume 10."));
        assertEquals(List.of("नमस्ते।", "आज मौसम साफ़ है।"), DenVoice.chunks("नमस्ते। आज मौसम साफ़ है।"));
    }

    /** Back on Home: a video app is stopped, music apps keep playing. */
    @Test public void musicKeepsPlaying() {
        assertTrue(DenQuiet.musicApp("com.spotify.tv.android"));
        assertTrue(DenQuiet.musicApp("com.google.android.youtube.tvmusic"));
        assertTrue(DenQuiet.musicApp("com.jio.media.jiobeats"   .replace("jiobeats", "saavn")));
        assertTrue(!DenQuiet.musicApp("com.amazon.amazonvideo.livingroom"));
        assertTrue(!DenQuiet.musicApp("com.google.android.youtube.tv"));
        assertTrue(!DenQuiet.musicApp(null));
    }

    /** Muted (or at 0), Jarvis stays quiet and leaves the volume alone; it never unmutes the TV. */
    @Test public void mutedStaysMuted() {
        android.content.Context ctx = org.robolectric.RuntimeEnvironment.getApplication();
        android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(android.content.Context.AUDIO_SERVICE);
        DenVoice.prefs(ctx).edit().putBoolean(DenVoice.ON, true).apply();
        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 0, 0);
        assertTrue(DenVoice.muted(ctx));
        DenVoice.say(ctx, "Welcome back.", "", "wake");
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals(0, am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC));
        assertEquals("Welcome back.", DenVoice.lastLine());
        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 6, 0);
        assertTrue(!DenVoice.muted(ctx));
    }
}
