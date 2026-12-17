package com.gathin.tvhome;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.util.List;
import java.util.Locale;

/**
 * Coming back to Home from an app that was playing: some apps keep playing behind Home after the Home button. Home
 * takes the sound (audio focus), which tells a well-made app to stop, and if something is still playing a moment
 * later, presses pause for it (the remote's pause key, to whatever is playing). Music apps are left playing, so music
 * can go on while you look round Home. On unless switched off (phone: Tweak → Home).
 */
final class DenQuiet {
    static final String KEY = "stop_on_home";
    /** Apps you'd want to keep playing behind Home: by words in their package names. */
    static final List<String> MUSIC = List.of("spotify", "music", "saavn", "gaana", "wynk", "soundcloud", "audible", "pocketfm", "podcast",
            "radio", "hungama", "tidal", "deezer", "pandora", "shazam");
    private static final Handler main = new Handler(Looper.getMainLooper());

    private DenQuiet() {}

    static boolean musicApp(String pkg) {
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        for (String m : MUSIC) if (p.contains(m)) return true;
        return false;
    }

    /** Home is in front again, back from an app (not a wake). lastPkg: the app opened from Home last, if known. */
    static void cameHome(Context ctx, String lastPkg) {
        Context app = ctx.getApplicationContext();
        if (!DenSettings.prefs(app).getBoolean(KEY, true) || musicApp(lastPkg)) return;
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        main.postDelayed(() -> {
            if (!am.isMusicActive() || DenVoice.speakingNow()) return;   // quiet already, or it's Jarvis talking
            AudioFocusRequest take = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                    .setOnAudioFocusChangeListener(change -> { })
                    .build();
            am.requestAudioFocus(take);
            main.postDelayed(() -> {
                if (am.isMusicActive() && !DenVoice.speakingNow()) {   // an app that ignores focus: pause it as the remote would
                    long t = SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                    am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                }
                main.postDelayed(() -> am.abandonAudioFocusRequest(take), 1500);
            }, 900);
        }, 500);
    }
}
