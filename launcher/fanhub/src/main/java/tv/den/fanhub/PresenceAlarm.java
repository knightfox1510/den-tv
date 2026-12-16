package tv.den.fanhub;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;

import java.util.Calendar;

/**
 * Wakes the Fan Hub every two minutes around the welcome-home hours (from 45 minutes before, so a phone already home
 * isn't mistaken for one arriving), even while the TV sleeps, to look for phones (Presence). Nothing runs when
 * welcome home is off.
 */
public final class PresenceAlarm extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        Context ctx = context.getApplicationContext();
        PendingResult done = goAsync();
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock lock = pm == null ? null : pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "den:presence");
        if (lock != null) lock.acquire(25_000);
        new Thread(() -> {
            try { Presence.check(ctx, System.currentTimeMillis()); }
            catch (RuntimeException ignored) { }
            finally {
                schedule(ctx);
                if (lock != null && lock.isHeld()) lock.release();
                done.finish();
            }
        }).start();
    }

    /** When to look next: two minutes from now inside the hours (and the lead-in), else when the lead-in starts. */
    static long next(long now, int from, int to) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int mod = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        int lead = (from - (int) (Presence.LEAD / 60_000) + 1440) % 1440;
        if (Presence.inWindow(mod, lead, to)) return now + Presence.EVERY;
        int wait = (lead - mod + 1440) % 1440;
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis() + wait * 60_000L;
    }

    static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 7, new Intent(ctx, PresenceAlarm.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (!Presence.anyWelcome(ctx)) { am.cancel(pi); return; }
        long at = next(System.currentTimeMillis(), Presence.minutes(Presence.from(ctx)), Presence.minutes(Presence.to(ctx)));
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); }
    }
}
