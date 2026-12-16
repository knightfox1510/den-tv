package tv.den.fanhub;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.PowerManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Calendar;
import java.util.Iterator;

/**
 * Welcome home: a paired phone that has been away from the home Wi-Fi for a while comes back in the evening, the TV
 * is asleep, and it wakes, quietly, to say "Welcome home" (as that phone's person) and the brief. Off unless switched
 * on (phone: TV → Paired phones), and then only for the phones marked for it.
 *
 * <p>How a phone is seen: the address it last used for the phone app, asked every couple of minutes with a ping and
 * a knock on the port iPhones keep open. Phones that change address, or sleep very deeply, may be missed or seen
 * late. Nothing leaves the home network.
 */
final class Presence {
    static final String PREFS = "presence";
    static final long AWAY = 20 * 60_000L, OFF_FOR = 20 * 60_000L, EVERY = 2 * 60_000L, LEAD = 45 * 60_000L;

    private Presence() {}

    static SharedPreferences prefs(Context ctx) { return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    private static SharedPreferences phonePrefs(Context ctx) { return ctx.getSharedPreferences("phones", Context.MODE_PRIVATE); }

    static boolean on(Context ctx) { return prefs(ctx).getBoolean("on", false); }
    static String from(Context ctx) { return prefs(ctx).getString("from", "17:00"); }
    static String to(Context ctx) { return prefs(ctx).getString("to", "23:00"); }

    static JSONObject settings(Context ctx) throws JSONException {
        return new JSONObject().put("on", on(ctx)).put("from", from(ctx)).put("to", to(ctx));
    }

    static void set(Context ctx, JSONObject in) {
        SharedPreferences.Editor e = prefs(ctx).edit();
        if (in.has("on")) e.putBoolean("on", in.optBoolean("on"));
        if (in.optString("from").matches("\\d{1,2}:\\d{2}")) e.putString("from", in.optString("from"));
        if (in.optString("to").matches("\\d{1,2}:\\d{2}")) e.putString("to", in.optString("to"));
        e.apply();
        PresenceAlarm.schedule(ctx);
    }

    // ---- each phone: its person, whether to welcome it, its address -------------------------------------------------

    private static synchronized JSONObject phones(Context ctx) {
        try { return new JSONObject(phonePrefs(ctx).getString("phones", "{}")); } catch (JSONException e) { return new JSONObject(); }
    }

    /** A phone's person and welcome flag, by its token. */
    static synchronized void setPhone(Context ctx, String token, String person, Boolean welcome) throws JSONException {
        JSONObject all = phones(ctx), p = all.optJSONObject(token);
        if (p == null) return;
        if (person != null) p.put("person", person);
        if (welcome != null) p.put("welcome", welcome.booleanValue());
        phonePrefs(ctx).edit().putString("phones", all.toString()).apply();
        PresenceAlarm.schedule(ctx);
    }

    /** The phone's own person id ("" when it isn't anyone's). */
    static String personOf(Context ctx, String token) {
        JSONObject p = token == null ? null : phones(ctx).optJSONObject(token);
        return p == null ? "" : p.optString("person", "");
    }

    /** A paired phone just used the phone app from this address: it's home. */
    static void seen(Context ctx, String token, String ip) {
        long now = System.currentTimeMillis();
        JSONObject s = state(ctx, token);
        try {
            boolean changed = !ip.equals(s.optString("ip"));
            s.put("ip", ip).put("seen", now).put("away", 0);
            if (changed || now - s.optLong("saved", 0) > 10 * 60_000L) { s.put("saved", now); saveState(ctx, token, s); }
        } catch (JSONException ignored) { }
    }

    private static JSONObject state(Context ctx, String token) {
        try { return new JSONObject(prefs(ctx).getString("s_" + token, "{}")); } catch (JSONException e) { return new JSONObject(); }
    }

    private static void saveState(Context ctx, String token, JSONObject s) { prefs(ctx).edit().putString("s_" + token, s.toString()).apply(); }

    static boolean anyWelcome(Context ctx) {
        if (!on(ctx)) return false;
        JSONObject all = phones(ctx);
        for (Iterator<String> it = all.keys(); it.hasNext(); ) {
            JSONObject p = all.optJSONObject(it.next());
            if (p != null && p.optBoolean("welcome")) return true;
        }
        return false;
    }

    /** Whether each phone was seen at home at the last look: {token: true/false}. */
    static boolean home(Context ctx, String token) { return state(ctx, token).optLong("away", 0) == 0 && state(ctx, token).optLong("seen", 0) > 0; }

    // ---- the look, every couple of minutes ---------------------------------------------------------------------------

    /** A phone answers at this address: a ping, or the port iPhones keep open (even "refused" means it's there). */
    static boolean reachable(String ip) {
        if (ip == null || ip.isEmpty()) return false;
        try {
            InetAddress a = InetAddress.getByName(ip);
            if (!(a.isSiteLocalAddress() || a.isLinkLocalAddress())) return false;
            if (a.isReachable(900)) return true;
            try (Socket s = new Socket()) { s.connect(new InetSocketAddress(a, 62078), 900); return true; }
            catch (ConnectException refused) { return true; }
            catch (IOException e) { return false; }
        } catch (IOException e) { return false; }
    }

    /** Minutes from midnight for "HH:MM". */
    static int minutes(String hhmm) {
        try { String[] p = hhmm.split(":"); return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]); } catch (RuntimeException e) { return 0; }
    }

    /** Whether a time of day (minutes) is in the window, which may pass midnight. */
    static boolean inWindow(int now, int from, int to) { return from <= to ? now >= from && now < to : now >= from || now < to; }

    /** Whether to welcome: in the window, the TV asleep for a while, not already welcomed today, away long enough. */
    static boolean shouldWelcome(int minuteOfDay, int from, int to, boolean screenOn, long now, long lastOn, long awaySince, String welcomedDay, String today) {
        return inWindow(minuteOfDay, from, to) && !screenOn && now - lastOn >= OFF_FOR && awaySince > 0 && now - awaySince >= AWAY && !today.equals(welcomedDay);
    }

    /** One look at every phone to welcome (from PresenceAlarm). */
    static void check(Context ctx, long now) {
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        boolean screen = pm != null && pm.isInteractive();
        SharedPreferences p = prefs(ctx);
        if (screen) p.edit().putLong("last_on", now).apply();
        if (!on(ctx)) return;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int mod = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        String today = Memory.day(now);
        JSONObject all = phones(ctx);
        for (Iterator<String> it = all.keys(); it.hasNext(); ) {
            String token = it.next();
            JSONObject phone = all.optJSONObject(token);
            if (phone == null || !phone.optBoolean("welcome")) continue;
            JSONObject s = state(ctx, token);
            boolean there = reachable(s.optString("ip"));
            try {
                if (!there) {
                    if (s.optLong("away", 0) == 0) { s.put("away", now); saveState(ctx, token, s); }
                    continue;
                }
                long away = s.optLong("away", 0);
                boolean welcome = shouldWelcome(mod, minutes(from(ctx)), minutes(to(ctx)), screen, now, p.getLong("last_on", 0), away, s.optString("welcomed"), today);
                s.put("away", 0).put("seen", now);
                if (welcome) s.put("welcomed", today);
                saveState(ctx, token, s);
                if (welcome) { welcome(ctx, phone.optString("person")); screen = true; }
            } catch (JSONException ignored) { }
        }
    }

    /** Switches Home to the person, tells it to say welcome home, wakes the screen and brings Home up. */
    @SuppressWarnings("deprecation")
    static void welcome(Context ctx, String person) {
        if (person != null && !person.isEmpty()) People.use(ctx, person);
        try { ctx.getContentResolver().call(Uri.parse("content://tv.den.launcher.looks"), "welcome", person, null); } catch (RuntimeException ignored) { }
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            PowerManager.WakeLock w = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "den:welcome");
            w.acquire(6000);
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (!Helper.home()) Timers.open(ctx, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }, 1500);
    }
}
