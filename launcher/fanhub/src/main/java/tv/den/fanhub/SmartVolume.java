package tv.den.fanhub;

import android.content.Context;
import android.media.audiofx.DynamicsProcessing;
import android.os.Build;

/**
 * Even out loud and quiet (phone: TV → Smart volume): a compressor and limiter on everything the TV plays, so loud ads
 * and explosions come down and quiet dialogue comes up. Uses Android's audio effects on the TV's whole output, which
 * some TVs don't allow: then it says so and does nothing. Off by default.
 */
final class SmartVolume {
    private static DynamicsProcessing dp;

    private SmartVolume() {}

    static boolean on(Context ctx) { return ctx.getSharedPreferences("smart_volume", Context.MODE_PRIVATE).getBoolean("on", false); }

    /** Switches it on or off; false when this TV won't allow it. */
    static synchronized boolean set(Context ctx, boolean want) {
        ctx.getSharedPreferences("smart_volume", Context.MODE_PRIVATE).edit().putBoolean("on", want).apply();
        return apply(ctx);
    }

    /** As set: started (at start-up too, from PhoneService) or released. */
    static synchronized boolean apply(Context ctx) {
        if (!on(ctx)) { release(); return true; }
        if (dp != null) return true;
        if (Build.VERSION.SDK_INT < 28) return false;
        try {
            DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                    false, 0, true, 1, false, 0, true).build();
            DynamicsProcessing.MbcBand band = cfg.getMbcBandByChannelIndex(0, 0);
            band.setThreshold(-28f);
            band.setRatio(3.5f);
            band.setAttackTime(8f);
            band.setReleaseTime(220f);
            band.setPostGain(7f);
            cfg.setMbcBandAllChannelsTo(0, band);
            DynamicsProcessing.Limiter lim = cfg.getLimiterByChannelIndex(0);
            lim.setThreshold(-4f);
            lim.setRatio(10f);
            cfg.setLimiterAllChannelsTo(lim);
            dp = new DynamicsProcessing(0, 0, cfg);   // session 0: everything the TV plays
            dp.setEnabled(true);
            return true;
        } catch (RuntimeException e) {
            release();
            return false;
        }
    }

    private static void release() {
        if (dp != null) { try { dp.release(); } catch (RuntimeException ignored) { } dp = null; }
    }

    static boolean working() { return dp != null; }
}
