package tv.den.fanhub;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Party mode: a code on the TV that guests scan to add songs, with no pairing: a YouTube link plays itself, a song's
 * name opens YouTube's search for it. The next one plays when the last has stopped for a few seconds (for links), or
 * on "next song". Only while party mode is on, only from the home network, a song per guest every few seconds, at
 * most 30 waiting. Off when the TV sleeps or "party mode off". Nothing is kept afterwards.
 */
final class Party {
    static final int MAX = 30;
    private static volatile boolean on;
    private static final List<JSONObject> queue = new ArrayList<>();
    private static JSONObject playing;
    private static long playingAt, quietSince;
    private static final Map<String, Long> lastFrom = new HashMap<>();
    private static Handler loop;

    private Party() {}

    static boolean on() { return on; }

    static synchronized JSONObject state() throws JSONException {
        JSONArray q = new JSONArray();
        for (JSONObject x : queue) q.put(new JSONObject().put("title", x.optString("title")).put("by", x.optString("by")));
        return new JSONObject().put("on", on).put("queue", q).put("playing", playing == null ? "" : playing.optString("title"));
    }

    /** Starts party mode and shows its code on the TV. */
    static synchronized String start(Context ctx) {
        on = true;
        if (loop == null) {
            HandlerThread th = new HandlerThread("den-party");
            th.start();
            loop = new Handler(th.getLooper());
            Context app = ctx.getApplicationContext();
            loop.post(new Runnable() { @Override public void run() { if (on) { tick(app); loop.postDelayed(this, 2000); } else stopLoop(); } });
        }
        Timers.open(ctx, new Intent(ctx, PartyActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return "say:Party mode on. Scan the code to add songs.";
    }

    private static synchronized void stopLoop() { if (loop != null) { loop.getLooper().quitSafely(); loop = null; } }

    static synchronized String stop() {
        on = false;
        queue.clear();
        playing = null;
        lastFrom.clear();
        return "say:Party's over. Goodnight, everyone.";
    }

    /** A YouTube link or a song's name, from a guest (by IP for the rate limit); "" when added, else why not. */
    static synchronized String add(String what, String by, String from) throws JSONException {
        if (!on) return "Party mode is off.";
        String w = what == null ? "" : what.trim();
        if (w.isEmpty() || w.length() > 300) return "Send a YouTube link or a song's name.";
        if (queue.size() >= MAX) return "The queue is full. Try again in a bit.";
        Long last = lastFrom.get(from);
        if (last != null && SystemClock.uptimeMillis() - last < 8000) return "One song at a time: try again in a few seconds.";
        lastFrom.put(from, SystemClock.uptimeMillis());
        String id = More.youtubeId(w);
        String name = by == null ? "" : by.trim().replaceAll("[<>]", "");
        queue.add(new JSONObject().put("title", id != null ? "YouTube video" : w).put("id", id == null ? "" : id).put("q", id == null ? w : "")
                .put("by", name.length() > 20 ? name.substring(0, 20) : name));
        return "";
    }

    /** "Next song": plays the next one now. */
    static synchronized String next(Context ctx) {
        if (queue.isEmpty()) { playing = null; return "say:The queue is empty. Scan the code on the TV to add songs."; }
        JSONObject x = queue.remove(0);
        playing = x;
        playingAt = SystemClock.uptimeMillis();
        quietSince = 0;
        Intent i = x.optString("id").isEmpty()
                ? null
                : new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + x.optString("id"))).setPackage(Voice.YOUTUBE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (i != null && ctx.getPackageManager().resolveActivity(i, 0) != null) Timers.open(ctx, i);
        else Voice.search(ctx, x.optString("q", x.optString("title")), "youtube");
        String by = x.optString("by");
        return "say:" + (by.isEmpty() ? "Next up." : "Next up, from " + by + ".");
    }

    /** Every two seconds: a link that's stopped playing for six seconds moves on to the next. */
    static void tick(Context ctx) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        if (pm != null && !pm.isInteractive()) { stop(); return; }
        boolean auto;
        synchronized (Party.class) {
            if (playing == null) { if (!queue.isEmpty()) next(ctx); return; }
            auto = !playing.optString("id").isEmpty() && SystemClock.uptimeMillis() - playingAt > 20_000;
        }
        if (!auto || am == null) return;
        if (am.isMusicActive()) { quietSince = 0; return; }
        if (quietSince == 0) quietSince = SystemClock.uptimeMillis();
        else if (SystemClock.uptimeMillis() - quietSince > 6000) { synchronized (Party.class) { if (!queue.isEmpty()) next(ctx); else playing = null; } }
    }

    /** The guests' page: a box for a link or a song's name, and the queue. Served without pairing, while party mode is on. */
    static String page() {
        return "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>Party · den-tv</title>"
                + "<style>body{margin:0;background:#0b0f16;color:#eef2f7;font:17px system-ui,sans-serif;padding:24px 18px}h1{font-size:28px;margin:0 0 6px}"
                + "p{color:#9aa7b8}input,button{font:inherit;width:100%;box-sizing:border-box;padding:14px;border-radius:12px;border:1px solid #2a3442;background:#141b26;color:#fff;margin:6px 0}"
                + "button{background:#38d8ff;color:#03141c;border:0;font-weight:700}li{margin:6px 0}small{color:#9aa7b8}#m{min-height:1.4em;color:#7ff0b8}</style></head><body>"
                + "<h1>Add a song</h1><p>Paste a YouTube link, or type a song's name. It plays on the TV in turn.</p>"
                + "<input id=w placeholder='YouTube link or song name' autocomplete=off><input id=n placeholder='Your name (optional)' maxlength=20>"
                + "<button id=g>Add to the queue</button><div id=m role=status></div><h2>Up next</h2><ol id=q></ol>"
                + "<script>const $=i=>document.getElementById(i);try{$('n').value=localStorage.getItem('n')||''}catch(e){}"
                + "async function load(){const r=await(await fetch('/party/state')).json();$('q').innerHTML='';(r.queue||[]).forEach(x=>{const li=document.createElement('li');"
                + "li.textContent=x.title+(x.by?' · '+x.by:'');$('q').appendChild(li)});if(!r.on)$('m').textContent='The party is over.'}"
                + "$('g').onclick=async()=>{const w=$('w').value.trim();if(!w)return;try{localStorage.setItem('n',$('n').value)}catch(e){}"
                + "const r=await(await fetch('/party/add',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({what:w,by:$('n').value})})).json();"
                + "$('m').textContent=r.ok?'Added.':(r.error||'Couldn\\'t add it.');if(r.ok)$('w').value='';load()};load();setInterval(load,8000)</script></body></html>";
    }
}
